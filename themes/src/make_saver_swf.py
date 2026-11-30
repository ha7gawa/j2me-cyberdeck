# -*- coding: utf-8 -*-
"""
Генератор живой Flash Lite 2.0 (.swf) заставки для темы Aurora Night (Nokia 3109c, 128x160).

Особенности:
- SWF v7 (FWS, без сжатия — 100% совместимость с Flash Lite 2.0 на S40 3rd Ed FP2).
- Каждый DefineShape3 содержит строго НЕПЕРЕСЕКАЮЩИЕСЯ фигуры (без самопересечений
  в растеризаторе Flash!), слои фона разложены по отдельным depth.
- Ноль зависимостей от системных шрифтов: все цифры (крупные часы HH:MM, дата DD.MM.YYYY,
  заряд батареи %) собраны как векторные DefineSprite (по 11 кадров: '0'..'9' и пустой кадр).
- Живое время: сначала пробует fscommand2("GetTimeHours" / "GetTimeMinutes" / "GetTimeSeconds" /
  "GetDateDay" / "GetDateMonth" / "GetDateYear") — родное локальное время Nokia;
  если fscommand2 не поддержан (на ПК / Ruffle), автоматически берёт стандартный new Date().
- Живой индикатор батареи: fscommand2("GetBatteryLevel") и fscommand2("GetMaxBatteryLevel").
  Если телефон возвращает уровень (>= 0 и max > 0), показывает иконку батареи,
  заполнение полосы и проценты; иначе аккуратно скрывает блок батареи.

Запуск:
  python make_saver_swf.py <out.swf> [preview.png]
"""
import math
import random
import struct
import sys

W = 128
H = 160
TWIP = 20

# Чёткие 5x7 пиксельные цифры (1 = зажжён)
FONT_5X7 = {
    0: ["01110", "10001", "10011", "10101", "11001", "10001", "01110"],
    1: ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    2: ["01110", "10001", "00001", "00110", "01000", "10000", "11111"],
    3: ["01110", "10001", "00001", "00110", "00001", "10001", "01110"],
    4: ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    5: ["11111", "10000", "11110", "00001", "00001", "10001", "01110"],
    6: ["01110", "10000", "11110", "10001", "10001", "10001", "01110"],
    7: ["11111", "00001", "00010", "00100", "01000", "01000", "01000"],
    8: ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    9: ["01110", "10001", "10001", "01111", "00001", "00001", "01110"],
}


class BitWriter:
    def __init__(self):
        self.buf = bytearray()
        self.cur = 0
        self.nbits = 0

    def ub(self, val, n):
        for i in range(n - 1, -1, -1):
            self.cur = (self.cur << 1) | ((val >> i) & 1)
            self.nbits += 1
            if self.nbits == 8:
                self.buf.append(self.cur)
                self.cur = 0
                self.nbits = 0

    def sb(self, val, n):
        if val < 0:
            val = (1 << n) + val
        self.ub(val & ((1 << n) - 1), n)

    def align(self):
        if self.nbits > 0:
            self.buf.append(self.cur << (8 - self.nbits))
            self.cur = 0
            self.nbits = 0

    def bytes(self):
        self.align()
        return bytes(self.buf)


def sb_bits(*vals):
    if not vals:
        return 1
    b = 1
    for v in vals:
        while True:
            lo = -(1 << (b - 1))
            hi = (1 << (b - 1)) - 1
            if lo <= v <= hi:
                break
            b += 1
    return b


def ub_bits(val):
    return 0 if val == 0 else val.bit_length()


def swf_rect(xmin, xmax, ymin, ymax):
    n = sb_bits(xmin, xmax, ymin, ymax)
    bw = BitWriter()
    bw.ub(n, 5)
    bw.sb(xmin, n)
    bw.sb(xmax, n)
    bw.sb(ymin, n)
    bw.sb(ymax, n)
    return bw.bytes()


def swf_matrix(tx=0, ty=0):
    bw = BitWriter()
    bw.ub(0, 1)  # HasScale = 0
    bw.ub(0, 1)  # HasRotate = 0
    if tx == 0 and ty == 0:
        bw.ub(0, 5)
    else:
        n = sb_bits(tx, ty)
        bw.ub(n, 5)
        bw.sb(tx, n)
        bw.sb(ty, n)
    return bw.bytes()


def swf_tag(tag_id, data):
    n = len(data)
    if n < 63 and tag_id not in (20, 21, 35, 36):
        hdr = struct.pack("<H", (tag_id << 6) | n)
    else:
        hdr = struct.pack("<HI", (tag_id << 6) | 63, n)
    return hdr + data


def define_shape3(char_id, shapes):
    """
    shapes: список строго НЕПЕРЕСЕКАЮЩИХСЯ ('rect', x, y, w, h, (r,g,b,a))
            или ('poly', [(x,y),...], (r,g,b,a)) по часовой стрелке.
    """
    fills = []
    fill_map = {}
    items = []
    min_x, max_x = 10**9, -10**9
    min_y, max_y = 10**9, -10**9

    for item in shapes:
        kind = item[0]
        col = item[-1]
        if col not in fill_map:
            fills.append(col)
            fill_map[col] = len(fills)  # 1-based
        fidx = fill_map[col]
        if kind == "rect":
            _, x, y, w, h, _ = item
            x0, y0 = int(round(x * TWIP)), int(round(y * TWIP))
            x1, y1 = int(round((x + w) * TWIP)), int(round((y + h) * TWIP))
            min_x, max_x = min(min_x, x0, x1), max(max_x, x0, x1)
            min_y, max_y = min(min_y, y0, y1), max(max_y, y0, y1)
            items.append(("rect", x0, y0, x1 - x0, y1 - y0, fidx))
        elif kind == "poly":
            _, pts, _ = item
            tpts = [(int(round(px * TWIP)), int(round(py * TWIP))) for px, py in pts]
            for px, py in tpts:
                min_x, max_x = min(min_x, px), max(max_x, px)
                min_y, max_y = min(min_y, py), max(max_y, py)
            items.append(("poly", tpts, fidx))

    if not items:
        min_x = max_x = min_y = max_y = 0

    out = bytearray()
    out += struct.pack("<H", char_id)
    out += swf_rect(min_x, max_x, min_y, max_y)

    if len(fills) < 255:
        out.append(len(fills))
    else:
        out.append(255)
        out += struct.pack("<H", len(fills))
    for r, g, b, a in fills:
        out += bytes([0x00, r, g, b, a])
    out.append(0)  # LineStyleCount = 0

    fbits = ub_bits(len(fills))
    lbits = 0
    bw = BitWriter()
    bw.ub(fbits, 4)
    bw.ub(lbits, 4)

    def emit_move_fill(x, y, fidx):
        bw.ub(0, 1)  # TypeFlag = 0 (StyleChange)
        bw.ub(0, 1)  # StateNewStyles
        bw.ub(0, 1)  # StateLineStyle
        bw.ub(1, 1)  # StateFillStyle1
        bw.ub(0, 1)  # StateFillStyle0
        bw.ub(1, 1)  # StateMoveTo
        mb = sb_bits(x, y) if (x != 0 or y != 0) else 0
        bw.ub(mb, 5)
        if mb > 0:
            bw.sb(x, mb)
            bw.sb(y, mb)
        if fbits > 0:
            bw.ub(fidx, fbits)

    def emit_straight(dx, dy):
        if dx == 0 and dy == 0:
            return
        bw.ub(1, 1)  # Edge
        bw.ub(1, 1)  # Straight
        if dy == 0:
            nb = max(2, sb_bits(dx))
            bw.ub(nb - 2, 4)
            bw.ub(0, 1)  # GeneralLineFlag = 0
            bw.ub(0, 1)  # VertLineFlag = 0 (horiz)
            bw.sb(dx, nb)
        elif dx == 0:
            nb = max(2, sb_bits(dy))
            bw.ub(nb - 2, 4)
            bw.ub(0, 1)  # GeneralLineFlag = 0
            bw.ub(1, 1)  # VertLineFlag = 1 (vert)
            bw.sb(dy, nb)
        else:
            nb = max(2, sb_bits(dx, dy))
            bw.ub(nb - 2, 4)
            bw.ub(1, 1)  # GeneralLineFlag = 1
            bw.sb(dx, nb)
            bw.sb(dy, nb)

    for it in items:
        if it[0] == "rect":
            _, x0, y0, dw, dh, fidx = it
            emit_move_fill(x0, y0, fidx)
            emit_straight(dw, 0)
            emit_straight(0, dh)
            emit_straight(-dw, 0)
            emit_straight(0, -dh)
        elif it[0] == "poly":
            _, tpts, fidx = it
            emit_move_fill(tpts[0][0], tpts[0][1], fidx)
            for k in range(len(tpts)):
                x0, y0 = tpts[k]
                x1, y1 = tpts[(k + 1) % len(tpts)]
                emit_straight(x1 - x0, y1 - y0)

    bw.ub(0, 6)  # EndShapeRecord
    out += bw.bytes()
    return swf_tag(32, bytes(out))


def place_object2(depth, char_id=None, tx=0, ty=0, name=None):
    flags = 0
    if char_id is not None:
        flags |= 0x02
    if tx != 0 or ty != 0:
        flags |= 0x04
    if name is not None:
        flags |= 0x20
    out = bytearray()
    out.append(flags)
    out += struct.pack("<H", depth)
    if char_id is not None:
        out += struct.pack("<H", char_id)
    if tx != 0 or ty != 0:
        out += swf_matrix(int(round(tx * TWIP)), int(round(ty * TWIP)))
    if name is not None:
        out += name.encode("ascii") + b"\x00"
    return swf_tag(26, bytes(out))


def remove_object2(depth):
    return swf_tag(28, struct.pack("<H", depth))


def show_frame():
    return swf_tag(1, b"")


def end_tag():
    return swf_tag(0, b"")


def define_sprite(sprite_id, frame_shape_ids):
    body = bytearray()
    body += struct.pack("<HH", sprite_id, len(frame_shape_ids))
    placed = False
    for idx, cid in enumerate(frame_shape_ids):
        if placed:
            body += remove_object2(1)
            placed = False
        if cid is not None:
            body += place_object2(1, char_id=cid)
            placed = True
        if idx == 0:
            body += swf_tag(12, bytes([0x07, 0x00]))  # ActionStop
        body += show_frame()
    body += end_tag()
    return swf_tag(39, bytes(body))


# ==================== AVM1 Bytecode Assembler ====================

class Asm:
    def __init__(self):
        self.code = bytearray()
        self.labels = {}
        self.fixups = []

    def label(self, name):
        self.labels[name] = len(self.code)

    def op(self, code):
        self.code.append(code)

    def push_str(self, s):
        b = s.encode("ascii") + b"\x00"
        payload = bytes([0x00]) + b
        self.code += struct.pack("<BH", 0x96, len(payload)) + payload

    def push_int(self, v):
        payload = struct.pack("<Bi", 0x07, int(v))
        self.code += struct.pack("<BH", 0x96, len(payload)) + payload

    def push_bool(self, b):
        payload = bytes([0x05, 1 if b else 0])
        self.code += struct.pack("<BH", 0x96, len(payload)) + payload

    def get_var(self, name):
        self.push_str(name)
        self.op(0x1C)

    def set_var_expr(self, name, emit_val):
        self.push_str(name)
        emit_val()
        self.op(0x1D)

    def fscommand2(self, cmd):
        # JPEXS ActionFSCommand2 (0x2D): push command string, push 1 (numArgs), 0x2D
        self.push_str(cmd)
        self.push_int(1)
        self.op(0x2D)
        self.op(0x4A)  # ActionToNumber — защита, если прошивка вернёт строку

    def call_method(self, obj_var, method_name, arg_emitters):
        for fn in reversed(arg_emitters):
            fn()
        self.push_int(len(arg_emitters))
        self.get_var(obj_var)
        self.push_str(method_name)
        self.op(0x52)

    def set_prop(self, obj_var, prop_name, val_emitter):
        self.get_var(obj_var)
        self.push_str(prop_name)
        val_emitter()
        self.op(0x4F)

    def new_object(self, class_name, arg_emitters=()):
        for fn in reversed(arg_emitters):
            fn()
        self.push_int(len(arg_emitters))
        self.push_str(class_name)
        self.op(0x40)

    def jump(self, label_name):
        self.code += struct.pack("<BH", 0x99, 2)
        pos = len(self.code)
        self.code += struct.pack("<h", 0)
        self.fixups.append((pos, len(self.code), label_name))

    def jump_if(self, label_name):
        self.code += struct.pack("<BH", 0x9D, 2)
        pos = len(self.code)
        self.code += struct.pack("<h", 0)
        self.fixups.append((pos, len(self.code), label_name))

    def jump_if_not(self, label_name):
        self.op(0x12)
        self.jump_if(label_name)

    def goto_frame(self, frame_idx_0):
        self.code += struct.pack("<BHH", 0x81, 2, frame_idx_0)

    def finish(self):
        self.op(0x00)
        for pos, base, name in self.fixups:
            rel = self.labels[name] - base
            struct.pack_into("<h", self.code, pos, rel)
        return bytes(self.code)


def emit_set_digit(a, clip_name, val_emitter):
    def arg():
        val_emitter()
        a.op(0x4A)  # ToNumber
        a.push_int(1)
        a.op(0x47)  # Add2 (оба числа -> числовое сложение)
    a.call_method(clip_name, "gotoAndStop", [arg])
    a.op(0x17)


def emit_set_two_digits(a, tens_clip, ones_clip, var_name):
    def calc_tens():
        a.get_var(var_name)
        a.push_int(10)
        a.op(0x0D)  # Divide
        a.op(0x18)  # ToInteger
    a.set_var_expr("_t", calc_tens)

    def calc_ones():
        a.get_var(var_name)
        a.get_var("_t")
        a.push_int(10)
        a.op(0x0C)  # Multiply
        a.op(0x0B)  # Subtract
        a.op(0x18)  # ToInteger
    a.set_var_expr("_o", calc_ones)

    emit_set_digit(a, tens_clip, lambda: a.get_var("_t"))
    emit_set_digit(a, ones_clip, lambda: a.get_var("_o"))


def build_update_action(loop_to_frame=None):
    a = Asm()

    # 1. Пробуем fscommand2("GetTimeHours") (локальное время Nokia)
    a.set_var_expr("hh", lambda: a.fscommand2("GetTimeHours"))
    # Если hh < 0 или !(hh < 24) (включая NaN!), переходим на new Date()
    a.get_var("hh")
    a.push_int(0)
    a.op(0x48)  # hh < 0
    a.jump_if("use_date")

    a.get_var("hh")
    a.push_int(24)
    a.op(0x48)  # hh < 24 (false для NaN и >= 24)
    a.jump_if_not("use_date")

    # Ветка Flash Lite fscommand2
    a.set_var_expr("mm", lambda: a.fscommand2("GetTimeMinutes"))
    a.set_var_expr("ss", lambda: a.fscommand2("GetTimeSeconds"))
    a.set_var_expr("dd", lambda: a.fscommand2("GetDateDay"))
    a.set_var_expr("mo", lambda: a.fscommand2("GetDateMonth"))
    a.set_var_expr("yy", lambda: a.fscommand2("GetDateYear"))
    a.jump("time_ready")

    # Ветка fallback: new Date()
    a.label("use_date")
    a.set_var_expr("_d", lambda: a.new_object("Date"))
    a.set_var_expr("hh", lambda: a.call_method("_d", "getHours", []))
    a.set_var_expr("mm", lambda: a.call_method("_d", "getMinutes", []))
    a.set_var_expr("ss", lambda: a.call_method("_d", "getSeconds", []))
    a.set_var_expr("dd", lambda: a.call_method("_d", "getDate", []))
    def get_month_1based():
        a.call_method("_d", "getMonth", [])
        a.push_int(1)
        a.op(0x47)
    a.set_var_expr("mo", get_month_1based)
    a.set_var_expr("yy", lambda: a.call_method("_d", "getFullYear", []))

    a.label("time_ready")

    # 2. Крупные часы HH:MM
    emit_set_two_digits(a, "h1", "h2", "hh")
    emit_set_two_digits(a, "m1", "m2", "mm")

    # 3. Мигающее двоеточие (кадр 1 на чётной секунде, кадр 2 на нечётной)
    def calc_col():
        a.get_var("ss")
        a.push_int(2)
        a.op(0x3F)  # ss % 2
        a.op(0x18)  # ToInteger
        a.push_int(1)
        a.op(0x47)
    a.call_method("col", "gotoAndStop", [calc_col])
    a.op(0x17)

    # 4. Полоса прогресса секунд (0..59 -> _xscale 2..100)
    def calc_sec_scale():
        a.get_var("ss")
        a.push_int(98)
        a.op(0x0C)
        a.push_int(59)
        a.op(0x0D)
        a.op(0x18)
        a.push_int(2)
        a.op(0x47)
    a.set_prop("sbar", "_xscale", calc_sec_scale)

    # 5. Дата DD.MM.YYYY
    emit_set_two_digits(a, "d1", "d2", "dd")
    emit_set_two_digits(a, "mo1", "mo2", "mo")

    def calc_yhi():
        a.get_var("yy")
        a.push_int(100)
        a.op(0x0D)
        a.op(0x18)
    a.set_var_expr("yhi", calc_yhi)
    def calc_ylo():
        a.get_var("yy")
        a.get_var("yhi")
        a.push_int(100)
        a.op(0x0C)
        a.op(0x0B)
        a.op(0x18)
    a.set_var_expr("ylo", calc_ylo)
    emit_set_two_digits(a, "y1", "y2", "yhi")
    emit_set_two_digits(a, "y3", "y4", "ylo")

    # 6. Живая батарея: GetBatteryLevel / GetMaxBatteryLevel
    a.set_var_expr("bl", lambda: a.fscommand2("GetBatteryLevel"))
    a.set_var_expr("bm", lambda: a.fscommand2("GetMaxBatteryLevel"))

    # Проверка: bm > 0 && bl >= 0 (включая защиту от NaN!)
    a.push_int(0)
    a.get_var("bm")
    a.op(0x48)  # 0 < bm (false для NaN и <= 0)
    a.jump_if_not("hide_bat")

    a.get_var("bl")
    a.push_int(0)
    a.op(0x48)  # bl < 0
    a.jump_if("hide_bat")

    # Проверка что bl тоже не NaN: !(bl < 10000) -> hide_bat
    a.get_var("bl")
    a.push_int(10000)
    a.op(0x48)
    a.jump_if_not("hide_bat")

    def calc_pct():
        a.get_var("bl")
        a.push_int(100)
        a.op(0x0C)
        a.get_var("bm")
        a.op(0x0D)
        a.op(0x18)
    a.set_var_expr("pct", calc_pct)

    a.push_int(100)
    a.get_var("pct")
    a.op(0x48)  # 100 < pct
    a.jump_if_not("pct_ok")
    a.set_var_expr("pct", lambda: a.push_int(100))
    a.label("pct_ok")

    for nm in ("bico", "bbar", "bp1", "bp2", "bp3", "bpct"):
        a.set_prop(nm, "_visible", lambda: a.push_bool(True))
    a.set_prop("bbar", "_xscale", lambda: a.get_var("pct"))

    # Сотни (1 или пусто = кадр 11)
    def calc_p100():
        a.get_var("pct")
        a.push_int(100)
        a.op(0x0D)
        a.op(0x18)
    a.set_var_expr("p100", calc_p100)
    def calc_prem():
        a.get_var("pct")
        a.get_var("p100")
        a.push_int(100)
        a.op(0x0C)
        a.op(0x0B)
        a.op(0x18)
    a.set_var_expr("prem", calc_prem)

    a.get_var("p100")
    a.push_int(1)
    a.op(0x48)
    a.jump_if("p100_blank")
    emit_set_digit(a, "bp1", lambda: a.get_var("p100"))
    a.jump("p100_done")
    a.label("p100_blank")
    a.call_method("bp1", "gotoAndStop", [lambda: a.push_int(11)])
    a.op(0x17)
    a.label("p100_done")

    # Десятки и единицы (если pct < 10 -> десятки пусто = кадр 11!)
    a.get_var("pct")
    a.push_int(10)
    a.op(0x48)
    a.jump_if("p10_blank")
    emit_set_two_digits(a, "bp2", "bp3", "prem")
    a.jump("bat_done")

    a.label("p10_blank")
    a.call_method("bp2", "gotoAndStop", [lambda: a.push_int(11)])
    a.op(0x17)
    emit_set_digit(a, "bp3", lambda: a.get_var("prem"))
    a.jump("bat_done")

    a.label("hide_bat")
    for nm in ("bico", "bbar", "bp1", "bp2", "bp3", "bpct"):
        a.set_prop(nm, "_visible", lambda: a.push_bool(False))

    a.label("bat_done")

    if loop_to_frame is not None:
        a.goto_frame(loop_to_frame)
        a.op(0x06)  # ActionPlay

    return a.finish()


# ==================== Графика (строго непересекающиеся слои!) ====================

def build_bg_layers(dot1_x, dot2_x, date_y, sbar_x, sbar_y):
    """Возвращает список слоёв (каждый слой = отдельный DefineShape3 без пересечений)."""
    layers = []

    # Слой 1: ночное небо (непересекающиеся горизонтальные полосы)
    layers.append([
        ("rect", 0, 0, 128, 32, (8, 14, 28, 255)),
        ("rect", 0, 32, 128, 40, (11, 20, 38, 255)),
        ("rect", 0, 72, 128, 44, (14, 26, 48, 255)),
        ("rect", 0, 116, 128, 44, (10, 18, 34, 255)),
    ])

    # Слой 2: звёзды (гарантированно непересекающиеся через сетку занятости)
    rng = random.Random(41)
    used = set()
    stars = []
    for i in range(60):
        sz = 2 if i % 11 == 0 else 1
        sx = rng.randint(2, W - 4)
        sy = rng.randint(3, 120)
        # не пересекаться с другими звёздами и не мешать цифрам часов
        cells = [(sx + dx, sy + dy) for dx in range(sz) for dy in range(sz)]
        if any(c in used for c in cells):
            continue
        if 10 <= sx <= 118 and 42 <= sy <= 74:
            continue  # оставить небо за часами чистым
        for c in cells:
            used.add(c)
        b = rng.randint(110, 240)
        stars.append(("rect", sx, sy, sz, sz, (b, min(255, b + 15), 255, 220)))
    layers.append(stars)

    # Слой 3: бирюзовая лента северного сияния (1 полигон)
    top1, bot1 = [], []
    for x in range(0, W + 1, 8):
        y0 = 136 + int(5 * math.sin(x / 18.0) + 2 * math.sin(x / 7.0))
        top1.append((x, y0 - 14))
        bot1.append((x, y0 + 2))
    layers.append([("poly", top1 + list(reversed(bot1)), (64, 224, 168, 72))])

    # Слой 4: голубая лента северного сияния (1 полигон)
    top2, bot2 = [], []
    for x in range(0, W + 1, 8):
        y0 = 130 + int(4 * math.sin(x / 15.0 + 1.4))
        top2.append((x, y0 - 10))
        bot2.append((x, y0 + 2))
    layers.append([("poly", top2 + list(reversed(bot2)), (90, 169, 255, 58))])

    # Слой 5: силуэт ночных гор внизу (1 полигон)
    mtn = [(0, 146), (22, 138), (44, 145), (68, 135), (92, 144), (114, 137), (128, 143), (128, 160), (0, 160)]
    layers.append([("poly", mtn, (7, 13, 24, 255))])

    # Слой 6: подложка полосы секунд + точки даты (далеко друг от друга, без пересечений)
    dot_col = (143, 196, 255, 255)
    layers.append([
        ("rect", sbar_x, sbar_y, 92, 2, (28, 48, 82, 255)),
        ("rect", dot1_x, date_y + 5, 2, 2, dot_col),
        ("rect", dot2_x, date_y + 5, 2, 2, dot_col),
    ])
    return layers


def digit_shape_rects(digit, cell, core_col, bevel_col=None):
    """Строго непересекающиеся прямоугольники для цифры 0..9 в 5x7 сетке."""
    rows = FONT_5X7[digit]
    rects = []
    for ry, row in enumerate(rows):
        for rx, ch in enumerate(row):
            if ch == "1":
                x = rx * cell
                y = ry * cell
                if bevel_col is not None and cell >= 3:
                    # Ядро (cell-1 x cell-1) + правая и нижняя каёмка — СТРОГО не пересекаются!
                    rects.append(("rect", x, y, cell - 1, cell - 1, core_col))
                    rects.append(("rect", x + cell - 1, y, 1, cell - 1, bevel_col))
                    rects.append(("rect", x, y + cell - 1, cell, 1, bevel_col))
                else:
                    rects.append(("rect", x, y, cell, cell, core_col))
    return rects


def build_battery_icon_rects():
    """Контур батареи 22x9 + плюсовой контакт 2x5 (строго непересекающиеся прямоугольники!)."""
    col = (143, 196, 255, 255)
    bg = (14, 24, 44, 255)
    return [
        ("rect", 0, 0, 22, 1, col),   # верх
        ("rect", 0, 8, 22, 1, col),   # низ
        ("rect", 0, 1, 1, 7, col),    # лево
        ("rect", 21, 1, 1, 7, col),   # право
        ("rect", 1, 1, 20, 7, bg),    # внутренняя полость
        ("rect", 22, 2, 2, 5, col),   # плюсовой вывод
    ]


def build_percent_rects(col):
    pat = ["11001", "11010", "00010", "00100", "01000", "01011", "10011"]
    rects = []
    for ry, row in enumerate(pat):
        for rx, ch in enumerate(row):
            if ch == "1":
                rects.append(("rect", rx, ry, 1, 1, col))
    return rects


def generate_swf(out_path, preview_path=None):
    tags = bytearray()
    next_id = 1

    def alloc_id():
        nonlocal next_id
        i = next_id
        next_id += 1
        return i

    tags += swf_tag(9, bytes([0x06, 0x0A, 0x14]))

    # Координаты (128x160)
    CLK_Y = 44
    H1_X, H2_X, COL_X, M1_X, M2_X = 13, 36, 62, 72, 95
    SBAR_X, SBAR_Y = 18, 82
    DATE_Y = 93
    D1_X, D2_X, DOT1_X, MO1_X, MO2_X, DOT2_X = 32, 39, 46, 50, 57, 64
    Y1_X, Y2_X, Y3_X, Y4_X = 68, 75, 82, 89
    BAT_Y = 107
    BICO_X = 38
    BBAR_X, BBAR_Y = 40, 109
    BP1_X, BP2_X, BP3_X, BPCT_X = 64, 71, 78, 85

    # 1. Слои фона
    bg_layers = build_bg_layers(DOT1_X, DOT2_X, DATE_Y, SBAR_X, SBAR_Y)
    bg_ids = []
    for layer in bg_layers:
        cid = alloc_id()
        tags += define_shape3(cid, layer)
        bg_ids.append(cid)

    # 2. Крупные цифры 0..9 (20x28 px)
    big_ids = []
    for d in range(10):
        cid = alloc_id()
        rects = digit_shape_rects(d, cell=4, core_col=(218, 236, 255, 255), bevel_col=(74, 152, 255, 255))
        tags += define_shape3(cid, rects)
        big_ids.append(cid)
    big_ids.append(None)
    big_sprite_id = alloc_id()
    tags += define_sprite(big_sprite_id, big_ids)

    # 3. Двоеточие
    col_on_id = alloc_id()
    tags += define_shape3(col_on_id, [
        ("rect", 0, 7, 4, 4, (111, 242, 194, 255)),
        ("rect", 0, 17, 4, 4, (111, 242, 194, 255)),
    ])
    col_off_id = alloc_id()
    tags += define_shape3(col_off_id, [
        ("rect", 0, 7, 4, 4, (32, 62, 102, 255)),
        ("rect", 0, 17, 4, 4, (32, 62, 102, 255)),
    ])
    colon_sprite_id = alloc_id()
    tags += define_sprite(colon_sprite_id, [col_on_id, col_off_id])

    # 4. Полоса секунд
    sbar_shape_id = alloc_id()
    tags += define_shape3(sbar_shape_id, [("rect", 0, 0, 92, 2, (111, 242, 194, 255))])
    sbar_sprite_id = alloc_id()
    tags += define_sprite(sbar_sprite_id, [sbar_shape_id])

    # 5. Мелкие цифры (дата и батарея)
    sm_date_ids = []
    for d in range(10):
        cid = alloc_id()
        tags += define_shape3(cid, digit_shape_rects(d, cell=1, core_col=(200, 214, 236, 255)))
        sm_date_ids.append(cid)
    sm_date_ids.append(None)
    date_digit_sprite_id = alloc_id()
    tags += define_sprite(date_digit_sprite_id, sm_date_ids)

    sm_bat_ids = []
    for d in range(10):
        cid = alloc_id()
        tags += define_shape3(cid, digit_shape_rects(d, cell=1, core_col=(111, 242, 194, 255)))
        sm_bat_ids.append(cid)
    sm_bat_ids.append(None)
    bat_digit_sprite_id = alloc_id()
    tags += define_sprite(bat_digit_sprite_id, sm_bat_ids)

    # 6. Иконка батареи, заливка, '%'
    bico_shape_id = alloc_id()
    tags += define_shape3(bico_shape_id, build_battery_icon_rects())
    bico_sprite_id = alloc_id()
    tags += define_sprite(bico_sprite_id, [bico_shape_id])

    bbar_shape_id = alloc_id()
    tags += define_shape3(bbar_shape_id, [("rect", 0, 0, 18, 5, (80, 232, 160, 255))])
    bbar_sprite_id = alloc_id()
    tags += define_sprite(bbar_sprite_id, [bbar_shape_id])

    bpct_shape_id = alloc_id()
    tags += define_shape3(bpct_shape_id, build_percent_rects((111, 242, 194, 255)))
    bpct_sprite_id = alloc_id()
    tags += define_sprite(bpct_sprite_id, [bpct_shape_id])

    # ==================== Размещение на кадре 1 ====================
    depth = 1
    def place(cid, x, y, name=None):
        nonlocal depth
        tags.extend(place_object2(depth, char_id=cid, tx=x, ty=y, name=name))
        depth += 1

    for cid in bg_ids:
        place(cid, 0, 0)

    place(big_sprite_id, H1_X, CLK_Y, "h1")
    place(big_sprite_id, H2_X, CLK_Y, "h2")
    place(colon_sprite_id, COL_X, CLK_Y, "col")
    place(big_sprite_id, M1_X, CLK_Y, "m1")
    place(big_sprite_id, M2_X, CLK_Y, "m2")
    place(sbar_sprite_id, SBAR_X, SBAR_Y, "sbar")

    place(date_digit_sprite_id, D1_X, DATE_Y, "d1")
    place(date_digit_sprite_id, D2_X, DATE_Y, "d2")
    place(date_digit_sprite_id, MO1_X, DATE_Y, "mo1")
    place(date_digit_sprite_id, MO2_X, DATE_Y, "mo2")
    place(date_digit_sprite_id, Y1_X, DATE_Y, "y1")
    place(date_digit_sprite_id, Y2_X, DATE_Y, "y2")
    place(date_digit_sprite_id, Y3_X, DATE_Y, "y3")
    place(date_digit_sprite_id, Y4_X, DATE_Y, "y4")

    place(bico_sprite_id, BICO_X, BAT_Y, "bico")
    place(bbar_sprite_id, BBAR_X, BBAR_Y, "bbar")
    place(bat_digit_sprite_id, BP1_X, BAT_Y + 1, "bp1")
    place(bat_digit_sprite_id, BP2_X, BAT_Y + 1, "bp2")
    place(bat_digit_sprite_id, BP3_X, BAT_Y + 1, "bp3")
    place(bpct_sprite_id, BPCT_X, BAT_Y + 1, "bpct")

    tags += swf_tag(12, build_update_action(loop_to_frame=None))
    tags += show_frame()
    tags += swf_tag(12, build_update_action(loop_to_frame=None))
    tags += show_frame()
    tags += swf_tag(12, build_update_action(loop_to_frame=1))
    tags += show_frame()
    tags += end_tag()

    frame_rect = swf_rect(0, W * TWIP, 0, H * TWIP)
    fps_fixed = struct.pack("<H", 2 << 8)
    frame_count = struct.pack("<H", 3)
    body = frame_rect + fps_fixed + frame_count + bytes(tags)
    swf = b"FWS" + bytes([7]) + struct.pack("<I", 8 + len(body)) + body

    with open(out_path, "wb") as f:
        f.write(swf)
    print(f"Wrote {out_path} ({len(swf)} bytes, SWF v7, {W}x{H} @ 2 FPS)")

    if preview_path:
        render_preview(preview_path, bg_layers, (CLK_Y, H1_X, H2_X, COL_X, M1_X, M2_X,
                                                 SBAR_X, SBAR_Y, DATE_Y, D1_X, D2_X, MO1_X, MO2_X,
                                                 Y1_X, Y2_X, Y3_X, Y4_X, BAT_Y, BICO_X, BBAR_X, BBAR_Y,
                                                 BP1_X, BP2_X, BP3_X, BPCT_X))


def render_preview(path, bg_layers, coords):
    try:
        from PIL import Image, ImageDraw
    except ImportError:
        print("PIL not installed, skipping PNG preview")
        return

    (CLK_Y, H1_X, H2_X, COL_X, M1_X, M2_X,
     SBAR_X, SBAR_Y, DATE_Y, D1_X, D2_X, MO1_X, MO2_X,
     Y1_X, Y2_X, Y3_X, Y4_X, BAT_Y, BICO_X, BBAR_X, BBAR_Y,
     BP1_X, BP2_X, BP3_X, BPCT_X) = coords

    img = Image.new("RGBA", (W, H), (6, 10, 20, 255))

    def draw_items(items, ox=0, oy=0):
        nonlocal img
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        d = ImageDraw.Draw(layer)
        for it in items:
            if it[0] == "rect":
                _, x, y, w, h, col = it
                d.rectangle([ox + x, oy + y, ox + x + w - 1, oy + y + h - 1], fill=col)
            elif it[0] == "poly":
                _, pts, col = it
                d.polygon([(ox + px, oy + py) for px, py in pts], fill=col)
        img = Image.alpha_composite(img, layer)

    for layer in bg_layers:
        draw_items(layer)
    for dig, x in [(1, H1_X), (1, H2_X), (4, M1_X), (2, M2_X)]:
        draw_items(digit_shape_rects(dig, 4, (218, 236, 255, 255), (74, 152, 255, 255)), x, CLK_Y)
    draw_items([("rect", 0, 7, 4, 4, (111, 242, 194, 255)), ("rect", 0, 17, 4, 4, (111, 242, 194, 255))], COL_X, CLK_Y)
    draw_items([("rect", 0, 0, 62, 2, (111, 242, 194, 255))], SBAR_X, SBAR_Y)

    for dig, x in [(2, D1_X), (8, D2_X), (1, MO1_X), (1, MO2_X), (2, Y1_X), (0, Y2_X), (2, Y3_X), (6, Y4_X)]:
        draw_items(digit_shape_rects(dig, 1, (200, 214, 236, 255)), x, DATE_Y)

    draw_items(build_battery_icon_rects(), BICO_X, BAT_Y)
    draw_items([("rect", 0, 0, 17, 5, (80, 232, 160, 255))], BBAR_X, BBAR_Y)
    for dig, x in [(9, BP2_X), (6, BP3_X)]:
        draw_items(digit_shape_rects(dig, 1, (111, 242, 194, 255)), x, BAT_Y + 1)
    draw_items(build_percent_rects((111, 242, 194, 255)), BPCT_X, BAT_Y + 1)

    img = img.convert("RGB")
    big = img.resize((W * 3, H * 3), Image.NEAREST)
    big.save(path)
    print(f"Wrote preview {path} ({W*3}x{H*3})")


if __name__ == "__main__":
    out_swf = sys.argv[1] if len(sys.argv) > 1 else r".\dist\aurora_saver.swf"
    out_png = sys.argv[2] if len(sys.argv) > 2 else None
    generate_swf(out_swf, out_png)
