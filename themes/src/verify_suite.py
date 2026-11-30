# -*- coding: utf-8 -*-
"""
Расширенный верификатор SWF v7 + AVM1 для всего комплекта:
  - saver_analog.swf (Вариант C: стрелки _rotation + цифры + батарея + dirty-guard)
  - saver_big.swf    (Вариант D: 7-seg 2 строки + дата + батарея + dirty-guard)
  - Monitor3109.swf  (виджет: HH:MM:SS + батарея bl/bm + CHG/AKB + сигнал + память KB)
"""
import math
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from verify_swf import BitReader, parse_tags


def run_avm1_ext(code, clips, fsc2_map, date_tuple, env_init=None):
    pc = 0
    stack = []
    env = dict(clips)
    if env_init:
        env.update(env_init)
    n = len(code)
    steps = 0
    goto_req = None
    calls = 0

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
        assert steps < 10000, "Infinite loop!"
        op = code[pc]; pc += 1
        if op == 0x00:
            break
        if op >= 0x80:
            alen = struct.unpack_from("<H", code, pc)[0]; pc += 2
            payload = code[pc:pc + alen]; pc += alen
        else:
            payload = b""

        if op == 0x96:
            p = 0
            while p < len(payload):
                tp = payload[p]; p += 1
                if tp == 0:
                    z = payload.index(0, p)
                    stack.append(payload[p:z].decode("ascii")); p = z + 1
                elif tp == 5:
                    stack.append(payload[p] != 0); p += 1
                elif tp == 7:
                    stack.append(struct.unpack_from("<i", payload, p)[0]); p += 4
                else:
                    raise AssertionError(f"Push type {tp}")
        elif op == 0x17:
            stack.pop()
        elif op == 0x1C:
            stack.append(env.get(stack.pop(), None))
        elif op == 0x1D:
            val = stack.pop(); nm = stack.pop(); env[nm] = val
        elif op == 0x2D:
            na = int(to_num(stack.pop()))
            args = [stack.pop() for _ in range(na)]
            stack.append(fsc2_map.get(args[0], None))
        elif op == 0x4A:
            stack.append(to_num(stack.pop()))
        elif op == 0x18:
            v = to_num(stack.pop())
            stack.append(0 if math.isnan(v) else int(v))
        elif op == 0x47:
            b = stack.pop(); a = stack.pop()
            stack.append(str(a) + str(b) if isinstance(a, str) or isinstance(b, str) else to_num(a) + to_num(b))
        elif op == 0x0B:
            b = to_num(stack.pop()); a = to_num(stack.pop()); stack.append(a - b)
        elif op == 0x0C:
            b = to_num(stack.pop()); a = to_num(stack.pop()); stack.append(a * b)
        elif op == 0x0D:
            b = to_num(stack.pop()); a = to_num(stack.pop())
            stack.append(float("nan") if b == 0 else a / b)
        elif op == 0x3F:
            b = to_num(stack.pop()); a = to_num(stack.pop())
            stack.append(float("nan") if b == 0 else a % b)
        elif op == 0x48:
            b = to_num(stack.pop()); a = to_num(stack.pop())
            stack.append(False if (math.isnan(a) or math.isnan(b)) else (a < b))
        elif op == 0x49:  # ActionEquals2
            b = stack.pop(); a = stack.pop()
            if a is None and b is None:
                stack.append(True)
            elif a is None or b is None:
                stack.append(False)
            else:
                na, nb = to_num(a), to_num(b)
                stack.append(False if (math.isnan(na) or math.isnan(nb)) else (na == nb))
        elif op == 0x12:
            stack.append(not bool(stack.pop()))
        elif op == 0x99:
            pc += struct.unpack_from("<h", payload, 0)[0]
            assert 0 <= pc <= n
        elif op == 0x9D:
            rel = struct.unpack_from("<h", payload, 0)[0]
            if bool(stack.pop()):
                pc += rel; assert 0 <= pc <= n
        elif op == 0x40:
            cname = stack.pop(); na = int(to_num(stack.pop()))
            _ = [stack.pop() for _ in range(na)]
            assert cname == "Date"
            stack.append({"__class__": "Date", "val": date_tuple})
        elif op == 0x52:
            mname = stack.pop(); obj = stack.pop(); na = int(to_num(stack.pop()))
            args = [stack.pop() for _ in range(na)]
            if isinstance(obj, dict) and obj.get("__class__") == "Date":
                hh, mm, ss, dd, mo, yy = obj["val"]
                stack.append({"getHours": hh, "getMinutes": mm, "getSeconds": ss,
                              "getDate": dd, "getMonth": mo - 1, "getFullYear": yy}[mname])
            elif isinstance(obj, dict) and obj.get("__clip__"):
                assert mname == "gotoAndStop" and len(args) == 1
                f = int(to_num(args[0]))
                assert 1 <= f <= obj["frames"], f"{obj['name']} frame {f} out of 1..{obj['frames']}"
                obj["frame"] = f
                calls += 1
                stack.append(None)
            else:
                raise AssertionError(f"Bad CallMethod {mname} on {obj}")
        elif op == 0x4F:
            val = stack.pop(); prop = stack.pop(); obj = stack.pop()
            assert isinstance(obj, dict) and obj.get("__clip__")
            obj[prop] = val
            calls += 1
        elif op == 0x81:
            goto_req = struct.unpack_from("<H", payload, 0)[0]
        elif op == 0x06:
            pass
        else:
            raise AssertionError(f"Unknown opcode 0x{op:02X}")

    assert len(stack) == 0, f"Stack leak: {stack}"
    return goto_req, calls, env


def load_swf(path):
    data = open(path, "rb").read()
    assert data[:3] == b"FWS"
    flen = struct.unpack_from("<I", data, 4)[0]
    assert flen == len(data)
    br = BitReader(data, 8)
    nb = br.ub(5)
    xmin, xmax, ymin, ymax = br.sb(nb), br.sb(nb), br.sb(nb), br.sb(nb)
    br.align()
    fps_raw, fcnt = struct.unpack_from("<HH", data, br.pos)
    tags = parse_tags(data, br.pos + 4, len(data))
    sprites, clips, actions = {}, {}, []
    for tid, payload in tags:
        if tid == 39:
            sid, sfc = struct.unpack_from("<HH", payload, 0)
            stags = parse_tags(payload, 4, len(payload))
            assert sum(1 for t, _ in stags if t == 1) == sfc
            sprites[sid] = sfc
        elif tid == 26:
            flags = payload[0]; p = 3
            cid = struct.unpack_from("<H", payload, p)[0] if (flags & 0x02) else None
            if flags & 0x02: p += 2
            if flags & 0x04:
                mb = BitReader(payload, p)
                if mb.ub(1): sb = mb.ub(5); mb.sb(sb); mb.sb(sb)
                if mb.ub(1): rb = mb.ub(5); mb.sb(rb); mb.sb(rb)
                tb = mb.ub(5); mb.sb(tb); mb.sb(tb)
                mb.align(); p = mb.pos
            if flags & 0x20:
                z = payload.index(0, p)
                name = payload[p:z].decode("ascii")
                clips[name] = {"__clip__": True, "name": name, "frames": sprites[cid],
                               "frame": 1, "_visible": True, "_xscale": 100, "_rotation": 0}
        elif tid == 12:
            actions.append(payload)
    return fps_raw / 256.0, clips, actions


def dig(c, *nms):
    return "".join(" " if c[nm]["frame"] == 11 else str(c[nm]["frame"] - 1) for nm in nms)


dist = r".\dist"

# 1. saver_analog.swf
fps, clips, acts = load_swf(os.path.join(dist, "saver_analog.swf"))
assert fps == 1.0 and len(acts) == 2
c = {k: dict(v) for k, v in clips.items()}
fsc = {"GetTimeHours": 11, "GetTimeMinutes": 42, "GetDateDay": 28, "GetDateMonth": 11,
       "GetDateYear": 2026, "GetBatteryLevel": 100, "GetMaxBatteryLevel": 100}
g, calls1, env = run_avm1_ext(acts[0], c, fsc, (0, 0, 0, 1, 1, 2000))
assert dig(c, "h1", "h2", "m1", "m2") == "1142"
assert dig(c, "d1", "d2", "mo1", "mo2", "y1", "y2", "y3", "y4") == "28112026"
assert dig(c, "bp1", "bp2", "bp3") == "100"
assert c["hand_h"]["_rotation"] == 351 and c["hand_m"]["_rotation"] == 252
# Второй вызов с теми же данными -> dirty-guard обязан сделать 0 вызовов!
g_loop, _, _ = run_avm1_ext(acts[1], c, fsc, (0, 0, 0, 1, 1, 2000), env_init=env)
assert g_loop == 1
g2, calls2, _ = run_avm1_ext(acts[0], c, fsc, (0, 0, 0, 1, 1, 2000), env_init={"_last": env["_last"]})
assert calls2 == 0, f"Dirty guard failed: calls2={calls2}"
print(f"OK saver_analog.swf (1.00 FPS): 11:42 rotH=351 rotM=252 bat=100%, idle_redraws={calls2}")

# 2. saver_big.swf
fps, clips, acts = load_swf(os.path.join(dist, "saver_big.swf"))
assert fps == 1.0 and len(acts) == 2
c = {k: dict(v) for k, v in clips.items()}
g, calls1, env = run_avm1_ext(acts[0], c, fsc, (0, 0, 0, 1, 1, 2000))
assert dig(c, "h1", "h2", "m1", "m2") == "1142" and dig(c, "d1", "d2", "mo1", "mo2") == "2811"
assert dig(c, "bp1", "bp2", "bp3") == "100"
g_loop, _, _ = run_avm1_ext(acts[1], c, fsc, (0, 0, 0, 1, 1, 2000), env_init=env)
assert g_loop == 1
g2, calls2, _ = run_avm1_ext(acts[0], c, fsc, (0, 0, 0, 1, 1, 2000), env_init={"_last": env["_last"]})
assert calls2 == 0
print(f"OK saver_big.swf    (1.00 FPS): 11:42 28.11 bat=100%, idle_redraws={calls2}")

# 3. Monitor3109.swf
fps, clips, acts = load_swf(os.path.join(dist, "Monitor3109.swf"))
assert fps == 1.0 and len(acts) == 2
c = {k: dict(v) for k, v in clips.items()}
fsc_m = {
    "GetTimeHours": 19, "GetTimeMinutes": 22, "GetTimeSeconds": 15,
    "GetDateDay": 28, "GetDateMonth": 11, "GetDateYear": 2026,
    "GetBatteryLevel": 100, "GetMaxBatteryLevel": 100, "GetPowerSource": 0,
    "GetSignalLevel": 100, "GetMaxSignalLevel": 100,
    "GetFreePlayerMemory": 1710, "GetTotalPlayerMemory": 2047,
}
g, _, _ = run_avm1_ext(acts[0], c, fsc_m, (0, 0, 0, 1, 1, 2000))
g_loop, _, _ = run_avm1_ext(acts[1], c, fsc_m, (0, 0, 0, 1, 1, 2000))
assert g_loop == 1
assert dig(c, "h1", "h2", "m1", "m2", "s1", "s2") == "192215"
assert dig(c, "d1", "d2", "mo1", "mo2", "y3", "y4") == "281126"
assert dig(c, "bp1", "bp2", "bp3") == "100" and dig(c, "bl1", "bl2", "bl3") == "100" and dig(c, "bm1", "bm2", "bm3") == "100"
assert c["pwr"]["frame"] == 1  # AKB!
assert dig(c, "sp1", "sp2", "sp3") == "100" and dig(c, "sl1", "sl2", "sl3") == "100" and dig(c, "sm1", "sm2", "sm3") == "100"
assert dig(c, "mf1", "mf2", "mf3", "mf4") == "1710" and dig(c, "mt1", "mt2", "mt3", "mt4") == "2047"
# Fallback без fscommand2
c2 = {k: dict(v) for k, v in clips.items()}
run_avm1_ext(acts[0], c2, {}, (23, 59, 58, 31, 12, 2026))
assert dig(c2, "h1", "h2", "m1", "m2", "s1", "s2") == "235958"
assert c2["pwr"]["frame"] == 3 and c2["bbar"]["_visible"] is False and c2["sbar"]["_visible"] is False
print("OK Monitor3109.swf  (1.00 FPS): 19:22:15 | BAT 100% (100/100 AKB) | SIG 100% | MEM 1710/2047 KB + fallback OK")
print("ALL 3 SWFs VERIFIED!")
