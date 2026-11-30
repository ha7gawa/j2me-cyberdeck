"""Технический анализ MIDI-файла для мелодий телефона (без сторонних библиотек).

  python -I midiinfo.py файл.mid

Показывает: формат, дорожки, деление, длительность, число нот,
максимальную полифонию (сколько нот звучит одновременно), каналы и инструменты.
"""
import struct
import sys


def read_var(b, i):
    v = 0
    while True:
        c = b[i]
        i += 1
        v = (v << 7) | (c & 0x7f)
        if not c & 0x80:
            return v, i


def parse(path):
    b = open(path, 'rb').read()
    if b[:4] != b'MThd':
        raise SystemExit('не MIDI')
    hlen, fmt, ntrk, div = struct.unpack('>IHHH', b[4:14])
    i = 8 + hlen
    events = []   # (tick, kind, data)
    tracks = 0
    while i < len(b) and tracks < ntrk:
        if b[i:i + 4] != b'MTrk':
            break
        tlen = struct.unpack('>I', b[i + 4:i + 8])[0]
        j = i + 8
        end = j + tlen
        tick = 0
        status = 0
        while j < end:
            d, j = read_var(b, j)
            tick += d
            c = b[j]
            if c & 0x80:
                status = c
                j += 1
            if status == 0xFF:
                mtype = b[j]
                ln, j = read_var(b, j + 1)
                data = b[j:j + ln]
                j += ln
                if mtype == 0x51:
                    events.append((tick, 'tempo', int.from_bytes(data, 'big')))
                status = 0
            elif status in (0xF0, 0xF7):
                ln, j = read_var(b, j)
                j += ln
                status = 0
            else:
                hi = status & 0xF0
                ch = status & 0x0F
                n = 1 if hi in (0xC0, 0xD0) else 2
                data = b[j:j + n]
                j += n
                if hi == 0x90 and data[1] > 0:
                    events.append((tick, 'on', (ch, data[0])))
                elif hi == 0x80 or (hi == 0x90 and data[1] == 0):
                    events.append((tick, 'off', (ch, data[0])))
                elif hi == 0xC0:
                    events.append((tick, 'prog', (ch, data[0])))
        i = end
        tracks += 1
    return fmt, ntrk, div, events, len(b)


def main():
    fmt, ntrk, div, ev, size = parse(sys.argv[1])
    ev.sort(key=lambda e: (e[0], 0 if e[1] == 'off' else 1))
    # длительность по карте темпа
    tempo = 500000
    last = 0
    sec = 0.0
    active = {}
    poly = 0
    notes = 0
    chans = {}
    progs = {}
    end_tick = 0
    for tick, kind, data in ev:
        sec += (tick - last) * tempo / 1e6 / div
        last = tick
        if kind == 'tempo':
            tempo = data
        elif kind == 'on':
            active[data] = active.get(data, 0) + 1
            notes += 1
            chans[data[0]] = chans.get(data[0], 0) + 1
            poly = max(poly, sum(active.values()))
            end_tick = tick
        elif kind == 'off':
            if active.get(data):
                active[data] -= 1
                if not active[data]:
                    del active[data]
            end_tick = tick
        elif kind == 'prog':
            progs.setdefault(data[0], set()).add(data[1])
    print('файл:', sys.argv[1].replace('\\', '/').split('/')[-1], '| размер', size, 'байт')
    print('формат', fmt, '| дорожек', ntrk, '| делений на четверть', div)
    print('длительность ~ %d:%02d' % (int(sec) // 60, int(sec) % 60), '| нот', notes,
          '| макс. полифония', poly)
    for ch in sorted(chans):
        p = sorted(progs.get(ch, {0}))
        kind = 'ударные' if ch == 9 else 'инструменты GM ' + ','.join(str(x) for x in p)
        print('  канал %2d: %5d нот, %s' % (ch + 1, chans[ch], kind))


if __name__ == '__main__':
    main()
