# -*- coding: utf-8 -*-
"""
Независимый парсер SWF v7 + симулятор AVM1 для проверки aurora_saver.swf:
1. Разбирает заголовок, RECT, все теги, DefineSprite, PlaceObject2.
2. Проверяет все переходы и баланс стека байткода DoAction.
3. Исполняет байткод DoAction в 4 сценариях (Nokia fscommand2: обычное время + 100% + 7%,
   и fallback на Date() когда fscommand2 не поддержан) и проверяет точные кадры всех спрайтов!
"""
import math
import struct
import sys


class BitReader:
    def __init__(self, data, pos=0):
        self.data = data
        self.pos = pos
        self.bitpos = 0

    def ub(self, n):
        val = 0
        for _ in range(n):
            b = (self.data[self.pos] >> (7 - self.bitpos)) & 1
            val = (val << 1) | b
            self.bitpos += 1
            if self.bitpos == 8:
                self.bitpos = 0
                self.pos += 1
        return val

    def sb(self, n):
        v = self.ub(n)
        if n > 0 and (v & (1 << (n - 1))):
            v -= 1 << n
        return v

    def align(self):
        if self.bitpos != 0:
            self.bitpos = 0
            self.pos += 1


def parse_tags(data, pos, end):
    tags = []
    while pos < end:
        hdr = struct.unpack_from("<H", data, pos)[0]
        pos += 2
        tid = hdr >> 6
        tlen = hdr & 0x3F
        if tlen == 63:
            tlen = struct.unpack_from("<I", data, pos)[0]
            pos += 4
        payload = data[pos:pos + tlen]
        pos += tlen
        tags.append((tid, payload))
        if tid == 0:
            break
    assert pos == end, f"Trailing bytes: {end - pos}"
    return tags


def run_avm1(code, clips, fsc2_map, date_tuple):
    """Мини-интерпретатор AVM1 (проверяет стек, переходы и вызовы методов)."""
    pc = 0
    stack = []
    env = dict(clips)
    n = len(code)
    steps = 0
    goto_req = None

    def to_num(v):
        if v is None:
            return float("nan")
        if isinstance(v, bool):
            return 1.0 if v else 0.0
        try:
            return float(v)
        except Exception:
            return float("nan")

    while pc < n:
        steps += 1
        assert steps < 5000, "Infinite loop in AVM1!"
        op = code[pc]
        pc += 1
        if op == 0x00:
            break
        if op >= 0x80:
            alen = struct.unpack_from("<H", code, pc)[0]
            pc += 2
            payload = code[pc:pc + alen]
            pc += alen
        else:
            payload = b""

        if op == 0x96:  # Push
            p = 0
            while p < len(payload):
                tp = payload[p]
                p += 1
                if tp == 0:
                    z = payload.index(0, p)
                    stack.append(payload[p:z].decode("ascii"))
                    p = z + 1
                elif tp == 5:
                    stack.append(payload[p] != 0)
                    p += 1
                elif tp == 7:
                    stack.append(struct.unpack_from("<i", payload, p)[0])
                    p += 4
                else:
                    raise AssertionError(f"Unsupported push type {tp}")
        elif op == 0x17:  # Pop
            stack.pop()
        elif op == 0x1C:  # GetVariable
            nm = stack.pop()
            stack.append(env.get(nm, None))
        elif op == 0x1D:  # SetVariable
            val = stack.pop()
            nm = stack.pop()
            env[nm] = val
        elif op == 0x2D:  # FSCommand2
            num_args = int(to_num(stack.pop()))
            args = [stack.pop() for _ in range(num_args)]
            cmd = args[0]
            stack.append(fsc2_map.get(cmd, None))
        elif op == 0x4A:  # ToNumber
            stack.append(to_num(stack.pop()))
        elif op == 0x18:  # ToInteger
            v = to_num(stack.pop())
            stack.append(0 if math.isnan(v) else int(v))
        elif op == 0x47:  # Add2
            b = stack.pop()
            a = stack.pop()
            if isinstance(a, str) or isinstance(b, str):
                stack.append(str(a) + str(b))
            else:
                stack.append(to_num(a) + to_num(b))
        elif op == 0x0B:  # Subtract
            b = to_num(stack.pop())
            a = to_num(stack.pop())
            stack.append(a - b)
        elif op == 0x0C:  # Multiply
            b = to_num(stack.pop())
            a = to_num(stack.pop())
            stack.append(a * b)
        elif op == 0x0D:  # Divide
            b = to_num(stack.pop())
            a = to_num(stack.pop())
            stack.append(float("nan") if b == 0 else a / b)
        elif op == 0x3F:  # Modulo
            b = to_num(stack.pop())
            a = to_num(stack.pop())
            stack.append(float("nan") if b == 0 else a % b)
        elif op == 0x48:  # Less2
            b = to_num(stack.pop())
            a = to_num(stack.pop())
            stack.append(False if (math.isnan(a) or math.isnan(b)) else (a < b))
        elif op == 0x12:  # Not
            v = stack.pop()
            stack.append(not bool(v))
        elif op == 0x99:  # Jump
            rel = struct.unpack_from("<h", payload, 0)[0]
            pc += rel
            assert 0 <= pc <= n, f"Bad Jump target {pc}"
        elif op == 0x9D:  # If
            rel = struct.unpack_from("<h", payload, 0)[0]
            if bool(stack.pop()):
                pc += rel
                assert 0 <= pc <= n, f"Bad If target {pc}"
        elif op == 0x40:  # NewObject
            cname = stack.pop()
            nargs = int(to_num(stack.pop()))
            _ = [stack.pop() for _ in range(nargs)]
            assert cname == "Date"
            stack.append({"__class__": "Date", "val": date_tuple})
        elif op == 0x52:  # CallMethod
            mname = stack.pop()
            obj = stack.pop()
            nargs = int(to_num(stack.pop()))
            args = [stack.pop() for _ in range(nargs)]
            if isinstance(obj, dict) and obj.get("__class__") == "Date":
                hh, mm, ss, dd, mo, yy = obj["val"]
                res = {"getHours": hh, "getMinutes": mm, "getSeconds": ss,
                       "getDate": dd, "getMonth": mo - 1, "getFullYear": yy}[mname]
                stack.append(res)
            elif isinstance(obj, dict) and obj.get("__clip__"):
                assert mname == "gotoAndStop" and len(args) == 1
                f = int(to_num(args[0]))
                assert 1 <= f <= obj["frames"], f"Clip {obj['name']} frame {f} out of 1..{obj['frames']}"
                obj["frame"] = f
                stack.append(None)
            else:
                raise AssertionError(f"Bad CallMethod {mname} on {obj}")
        elif op == 0x4F:  # SetMember
            val = stack.pop()
            prop = stack.pop()
            obj = stack.pop()
            assert isinstance(obj, dict) and obj.get("__clip__")
            obj[prop] = val
        elif op == 0x81:  # GotoFrame
            goto_req = struct.unpack_from("<H", payload, 0)[0]
        elif op == 0x06:  # Play
            pass
        else:
            raise AssertionError(f"Unknown opcode 0x{op:02X} at pc={pc - 1}")

    assert len(stack) == 0, f"Stack leak! remaining={stack}"
    return goto_req


def verify(path):
    data = open(path, "rb").read()
    assert data[:3] == b"FWS", "Must be FWS"
    ver = data[3]
    flen = struct.unpack_from("<I", data, 4)[0]
    assert flen == len(data), f"Length mismatch: header {flen} vs actual {len(data)}"

    br = BitReader(data, 8)
    nb = br.ub(5)
    xmin, xmax, ymin, ymax = br.sb(nb), br.sb(nb), br.sb(nb), br.sb(nb)
    br.align()
    fps_raw, fcnt = struct.unpack_from("<HH", data, br.pos)
    pos = br.pos + 4
    print(f"SWF v{ver}, {len(data)} B, rect=({xmin},{ymin})..({xmax},{ymax}) -> {(xmax-xmin)//20}x{(ymax-ymin)//20}, {fps_raw/256:.1f} FPS, {fcnt} frames")
    assert (xmax - xmin) == 128 * 20 and (ymax - ymin) == 160 * 20

    tags = parse_tags(data, pos, len(data))
    sprites = {}
    clips = {}
    actions = []
    shapes = 0
    show_frames = 0

    for tid, payload in tags:
        if tid == 32:
            shapes += 1
        elif tid == 39:
            sid, sfc = struct.unpack_from("<HH", payload, 0)
            stags = parse_tags(payload, 4, len(payload))
            sf = sum(1 for t, _ in stags if t == 1)
            assert sf == sfc, f"Sprite {sid} frame mismatch {sf} vs {sfc}"
            sprites[sid] = sfc
        elif tid == 26:
            flags = payload[0]
            p = 3  # flags + depth
            cid = struct.unpack_from("<H", payload, p)[0] if (flags & 0x02) else None
            if flags & 0x02:
                p += 2
            if flags & 0x04:
                mb = BitReader(payload, p)
                if mb.ub(1):  # scale
                    sb = mb.ub(5); mb.sb(sb); mb.sb(sb)
                if mb.ub(1):  # rot
                    rb = mb.ub(5); mb.sb(rb); mb.sb(rb)
                tb = mb.ub(5); mb.sb(tb); mb.sb(tb)
                mb.align()
                p = mb.pos
            if flags & 0x20:
                z = payload.index(0, p)
                name = payload[p:z].decode("ascii")
                clips[name] = {"__clip__": True, "name": name, "frames": sprites[cid], "frame": 1, "_visible": True, "_xscale": 100}
        elif tid == 12:
            actions.append(payload)
        elif tid == 1:
            show_frames += 1

    assert show_frames == fcnt, f"ShowFrame count {show_frames} != header {fcnt}"
    print(f"Parsed OK: {shapes} DefineShape3, {len(sprites)} DefineSprite, {len(clips)} named clips, {len(actions)} DoAction")

    def fresh_clips():
        return {k: dict(v) for k, v in clips.items()}

    def read_dig(c, nm):
        f = c[nm]["frame"]
        return " " if f == 11 else str(f - 1)

    # Тест 1: Nokia Flash Lite (11:42:37, 28.11.2026, bat 6/7 = 85%)
    c = fresh_clips()
    g = run_avm1(actions[2], c, {
        "GetTimeHours": 11, "GetTimeMinutes": 42, "GetTimeSeconds": 37,
        "GetDateDay": 28, "GetDateMonth": 11, "GetDateYear": 2026,
        "GetBatteryLevel": 6, "GetMaxBatteryLevel": 7,
    }, (0, 0, 0, 1, 1, 2000))
    assert g == 1, f"Expected loop to frame 1, got {g}"
    clk = read_dig(c, "h1") + read_dig(c, "h2") + ":" + read_dig(c, "m1") + read_dig(c, "m2")
    dt = read_dig(c, "d1") + read_dig(c, "d2") + "." + read_dig(c, "mo1") + read_dig(c, "mo2") + "." + read_dig(c, "y1") + read_dig(c, "y2") + read_dig(c, "y3") + read_dig(c, "y4")
    bat = read_dig(c, "bp1") + read_dig(c, "bp2") + read_dig(c, "bp3") + "%"
    assert clk == "11:42" and dt == "28.11.2026" and bat == " 85%" and c["bbar"]["_xscale"] == 85 and c["bico"]["_visible"] is True
    assert c["col"]["frame"] == 2  # odd sec 37
    print(f"TEST 1 (Nokia 6/7):   {clk} | {dt} | bat={bat} bar={c['bbar']['_xscale']}% col={c['col']['frame']} sbar={c['sbar']['_xscale']}% OK")

    # Тест 2: Nokia строковый вывод + 100% + чётная секунда
    c = fresh_clips()
    run_avm1(actions[0], c, {
        "GetTimeHours": "0", "GetTimeMinutes": "5", "GetTimeSeconds": "0",
        "GetDateDay": "1", "GetDateMonth": "1", "GetDateYear": "2026",
        "GetBatteryLevel": "7", "GetMaxBatteryLevel": "7",
    }, (0, 0, 0, 1, 1, 2000))
    clk = read_dig(c, "h1") + read_dig(c, "h2") + ":" + read_dig(c, "m1") + read_dig(c, "m2")
    bat = read_dig(c, "bp1") + read_dig(c, "bp2") + read_dig(c, "bp3") + "%"
    assert clk == "00:05" and bat == "100%" and c["col"]["frame"] == 1
    print(f"TEST 2 (Nokia str):   {clk} | bat={bat} col={c['col']['frame']} OK")

    # Тест 3: Низкая батарея (7%)
    c = fresh_clips()
    run_avm1(actions[0], c, {
        "GetTimeHours": 9, "GetTimeMinutes": 8, "GetTimeSeconds": 59,
        "GetDateDay": 5, "GetDateMonth": 4, "GetDateYear": 2027,
        "GetBatteryLevel": 7, "GetMaxBatteryLevel": 100,
    }, (0, 0, 0, 1, 1, 2000))
    bat = read_dig(c, "bp1") + read_dig(c, "bp2") + read_dig(c, "bp3") + "%"
    assert bat == "  7%" and c["sbar"]["_xscale"] == 100
    print(f"TEST 3 (Low bat 7%):  bat='{bat}' sbar={c['sbar']['_xscale']}% OK")

    # Тест 4: ПК / без fscommand2 -> fallback на new Date() и скрытие батареи
    c = fresh_clips()
    run_avm1(actions[1], c, {}, (23, 59, 44, 31, 12, 2026))
    clk = read_dig(c, "h1") + read_dig(c, "h2") + ":" + read_dig(c, "m1") + read_dig(c, "m2")
    dt = read_dig(c, "d1") + read_dig(c, "d2") + "." + read_dig(c, "mo1") + read_dig(c, "mo2") + "." + read_dig(c, "y1") + read_dig(c, "y2") + read_dig(c, "y3") + read_dig(c, "y4")
    assert clk == "23:59" and dt == "31.12.2026" and c["bico"]["_visible"] is False and c["bpct"]["_visible"] is False
    print(f"TEST 4 (Date fallbk): {clk} | {dt} | bat_visible={c['bico']['_visible']} OK")
    print("ALL SWF VERIFICATION PASSED!")


if __name__ == "__main__":
    verify(sys.argv[1])
