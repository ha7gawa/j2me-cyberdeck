"""Обработка MIDI для телефона (только файлы, которые даёт сам пользователь).

python -I midiproc.py map  in.mid                    - плотность нот по 10 с (искать кульминацию)
python -I midiproc.py make in.mid out.mid [--from S] [--to S] [--fade S] [--fadein S]
    сводит в одну дорожку (формат 0), выбрасывает лишнее (SysEx, тексты, послекасание,
    частые контроллеры и изгибы высоты), вырезает кусок [from, to] с восстановлением
    инструментов/громкостей на старте и затуханием в конце.
"""
import struct
import sys


def vlq(data, p):
    v = 0
    while True:
        b = data[p]
        p += 1
        v = v << 7 | b & 0x7f
        if not b & 0x80:
            return v, p


def wvlq(v):
    out = [v & 0x7f]
    v >>= 7
    while v:
        out.append(0x80 | v & 0x7f)
        v >>= 7
    return bytes(reversed(out))


def parse(path):
    data = open(path, 'rb').read()
    assert data[:4] == b'MThd', 'не MIDI'
    hl, fmt, ntr, div = struct.unpack('>IHHH', data[4:14])
    assert not div & 0x8000, 'SMPTE-время не поддерживается'
    p = 8 + hl
    events = []           # (tick, порядок, байты события без дельты)
    order = 0
    for _ in range(ntr):
        assert data[p:p + 4] == b'MTrk'
        ln = struct.unpack('>I', data[p + 4:p + 8])[0]
        q, end = p + 8, p + 8 + ln
        tick, run = 0, None
        while q < end:
            d, q = vlq(data, q)
            tick += d
            st = data[q]
            if st == 0xFF:
                typ = data[q + 1]
                ml, q2 = vlq(data, q + 2)
                ev = bytes([0xFF, typ]) + wvlq(ml) + data[q2:q2 + ml]
                q = q2 + ml
            elif st in (0xF0, 0xF7):
                ml, q2 = vlq(data, q + 1)
                ev = data[q:q2 + ml]
                q = q2 + ml
            else:
                if st & 0x80:
                    run = st
                    q += 1
                else:
                    st = run
                n = 1 if st & 0xF0 in (0xC0, 0xD0) else 2
                ev = bytes([st]) + data[q:q + n]
                q += n
            events.append((tick, order, ev))
            order += 1
        p = end
    events.sort(key=lambda e: (e[0], prio(e[2]), e[1]))
    return div, events


def prio(ev):
    s = ev[0]
    if s == 0xFF:
        return 0 if ev[1] != 0x2F else 9
    c = s & 0xF0
    if c in (0xB0, 0xC0, 0xE0):
        return 1
    if c == 0x80 or c == 0x90 and ev[2] == 0:
        return 2                                   # снять ноту раньше, чем взять новую в тот же миг
    return 3


def tempo_map(events):
    tm = [(0, 500000)]
    for t, _, ev in events:
        if ev[0] == 0xFF and ev[1] == 0x51:
            us = int.from_bytes(ev[3:6], 'big')
            if tm[-1][0] == t:
                tm[-1] = (t, us)
            else:
                tm.append((t, us))
    return tm


def make_sec(div, tm):
    def sec(tick):
        s, prev_t, prev_us = 0.0, 0, tm[0][1]
        for t, us in tm[1:]:
            if t >= tick:
                break
            s += (t - prev_t) * prev_us / div / 1e6
            prev_t, prev_us = t, us
        return s + (tick - prev_t) * prev_us / div / 1e6

    def tick_of(seconds):
        lo, hi = 0, 1 << 30
        while lo < hi:
            m = (lo + hi) // 2
            if sec(m) < seconds:
                lo = m + 1
            else:
                hi = m
        return lo
    return sec, tick_of


KEEP_CC = {0, 32, 1, 7, 10, 11, 64, 100, 101, 6, 38, 91, 93, 121, 120, 123}
THIN_CC = {1: (3, 0.08), 7: (3, 0.08), 11: (3, 0.08), 10: (16, 0.5)}   # (шаг, секунды)


def clean(events, sec):
    """Выбросить лишнее, проредить частые контроллеры и изгибы высоты."""
    out = []
    last_cc = {}      # (канал, номер) -> (значение, время)
    last_pb = {}
    dropped = {}
    for t, o, ev in events:
        s = ev[0]
        kind = None
        if s == 0xFF:
            if ev[1] in (0x51, 0x58, 0x59, 0x2F, 0x02):
                out.append((t, o, ev))
            else:
                kind = 'текст/мета'
        elif s in (0xF0, 0xF7):
            kind = 'SysEx'
        else:
            c, ch = s & 0xF0, s & 0x0F
            if c in (0xA0, 0xD0):
                kind = 'послекасание'
            elif c == 0xB0:
                num, val = ev[1], ev[2]
                if num not in KEEP_CC:
                    kind = 'контроллер %d' % num
                elif num in THIN_CC:
                    pv = last_cc.get((ch, num))
                    now = sec(t)
                    step, gap = THIN_CC[num]
                    if pv and abs(pv[0] - val) < step and now - pv[1] < gap and val not in (0, 127):
                        kind = 'частый контроллер'
                    else:
                        last_cc[(ch, num)] = (val, now)
                        out.append((t, o, ev))
                else:
                    out.append((t, o, ev))
            elif c == 0xE0:
                val = ev[1] | ev[2] << 7
                pv = last_pb.get(ch)
                now = sec(t)
                if pv and val != 8192 and abs(pv[0] - val) < 256 and now - pv[1] < 0.06:
                    kind = 'частый изгиб высоты'
                else:
                    last_pb[ch] = (val, now)
                    out.append((t, o, ev))
            else:
                out.append((t, o, ev))
        if kind:
            dropped[kind] = dropped.get(kind, 0) + 1
    return out, dropped


def excerpt(events, t0, t1, fade_ticks_from, tick_of_sec, sec, fadein):
    """Кусок [t0, t1): состояние каналов на t0 восстанавливается, в конце - затухание."""
    state = {}        # ключ -> событие (последнее до t0)
    tempo = None
    out = []
    for t, o, ev in events:
        s = ev[0]
        if t < t0:
            if s == 0xFF and ev[1] == 0x51:
                tempo = ev
            elif s == 0xFF and ev[1] in (0x58, 0x59):
                state[('meta', ev[1])] = ev
            elif s & 0xF0 == 0xC0:
                state[('prog', s & 15)] = ev
            elif s & 0xF0 == 0xB0 and ev[1] not in (120, 121, 123):
                state[('cc', s & 15, ev[1])] = ev
            elif s & 0xF0 == 0xE0:
                state[('pb', s & 15)] = ev
            continue
        if t >= t1:
            continue
        if s == 0xFF and ev[1] == 0x2F:
            continue
        out.append((t - t0, o, ev))
    head = []
    if tempo:
        head.append((0, -3, tempo))
    # порядок важен: банк перед инструментом, RPN перед данными
    for k in sorted(state, key=lambda k: (k[0] != 'meta', k[0] != 'cc', k)):
        head.append((0, -2, state[k]))
    out = head + out
    length = t1 - t0
    # затухание: громкость (CC7) каждого канала к нулю за последние fade секунд
    vols = {}
    for t, o, ev in out:
        if ev[0] & 0xF0 == 0xB0 and ev[1] == 7:
            vols[ev[0] & 15] = ev[2]
    chans = sorted({ev[0] & 15 for _, _, ev in out if ev[0] < 0xF0})
    if fade_ticks_from is not None and fade_ticks_from < length:
        steps = 12
        for i in range(1, steps + 1):
            t = fade_ticks_from + (length - fade_ticks_from) * i // steps
            for ch in chans:
                v = vols.get(ch, 100) * (steps - i) // steps
                out.append((t, 10 ** 9 + i, bytes([0xB0 | ch, 7, v])))
    if fadein:
        steps = 8
        for i in range(steps + 1):
            t = fadein * i // steps
            for ch in chans:
                out.append((t, -1, bytes([0xB0 | ch, 7, vols.get(ch, 100) * i // steps])))
    for ch in chans:
        out.append((length, 10 ** 10, bytes([0xB0 | ch, 123, 0])))
    out.sort(key=lambda e: (e[0], e[1] if e[1] < 0 else prio(e[2]), e[1]))
    return out


def write(path, div, events):
    body = bytearray()
    prev = 0
    for t, _, ev in events:
        body += wvlq(t - prev) + ev        # без «бегущего статуса»: надёжнее для простых синтезаторов
        prev = t
    body += b'\x00\xff\x2f\x00'
    data = b'MThd' + struct.pack('>IHHH', 6, 0, 1, div) + b'MTrk' + struct.pack('>I', len(body)) + body
    open(path, 'wb').write(data)
    return len(data)


def polyphony(events):
    on = {}
    mx = cur = 0
    for _, _, ev in events:
        c = ev[0] & 0xF0
        if ev[0] >= 0xF0:
            continue
        key = (ev[0] & 15, ev[1])
        if c == 0x90 and ev[2] > 0:
            on[key] = on.get(key, 0) + 1
            cur += 1
            mx = max(mx, cur)
        elif c == 0x80 or c == 0x90:
            if on.get(key):
                on[key] -= 1
                cur -= 1
    return mx


def main():
    a = sys.argv[1:]
    cmd, src = a[0], a[1]
    div, events = parse(src)
    tm = tempo_map(events)
    sec, tick_of = make_sec(div, tm)
    total = sec(events[-1][0]) if events else 0
    if cmd == 'map':
        bins = {}
        chans = {}
        for t, _, ev in events:
            if ev[0] & 0xF0 == 0x90 and ev[0] < 0xF0 and ev[2] > 0:
                b = int(sec(t) // 10)
                bins[b] = bins.get(b, 0) + 1
                chans.setdefault(b, set()).add(ev[0] & 15)
        mx = max(bins.values())
        for b in range(int(total // 10) + 1):
            n = bins.get(b, 0)
            print('%3d:%02d %4d нот %2d кан. %s' % (b * 10 // 60, b * 10 % 60, n, len(chans.get(b, ())),
                                                  '#' * (n * 40 // mx)))
        return
    dst = a[2]
    opt = {}
    i = 3
    while i < len(a):
        opt[a[i][2:]] = float(a[i + 1])
        i += 2
    cleaned, dropped = clean(events, sec)
    t0 = tick_of(opt['from']) if 'from' in opt else 0
    t1 = tick_of(opt['to']) if 'to' in opt else cleaned[-1][0] + 1
    fade = opt.get('fade')
    fade_from = (tick_of(sec(t1) - fade) - t0) if fade else None
    fadein = (tick_of(sec(t0) + opt['fadein']) - t0) if 'fadein' in opt else 0
    if 'from' in opt or 'to' in opt or fade:
        res = excerpt(cleaned, t0, t1, fade_from, tick_of, sec, fadein)
    else:
        res = [e for e in cleaned if not (e[2][0] == 0xFF and e[2][1] == 0x2F)]
    size = write(dst, div, res)
    notes = sum(1 for _, _, ev in res if ev[0] & 0xF0 == 0x90 and ev[0] < 0xF0 and ev[2] > 0)
    print('%s: %.1f с -> %s: %.1f с, %d байт, нот %d, полифония %d' % (
        src.split('/')[-1], total, dst.split('/')[-1], sec(t1) - sec(t0), size, notes, polyphony(res)))
    print('  выброшено: ' + ', '.join('%s %d' % kv for kv in sorted(dropped.items(), key=lambda kv: -kv[1])))


if __name__ == '__main__':
    main()
