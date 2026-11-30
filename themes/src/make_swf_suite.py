# -*- coding: utf-8 -*-
"""
Генератор комплекта Flash Lite 2.0 (.swf) для Nokia 3109c (128x160, 65k цветов RGB565):
  1. saver_analog.swf  — Вариант C (Analog + Dig): полярный циферблат со стрелками,
                         цифровые HH:MM, дата, заряд батареи %. Ультра-эко 0.25 FPS + dirty-check.
  2. saver_big.swf     — Вариант D (Big Clock): гигантские 7-сегментные часы в 2 строки,
                         дата DD.MM, заряд батареи %. Ультра-эко 0.25 FPS + dirty-check.
  3. Monitor3109.swf   — Отдельное приложение-виджет для Галереи: точное время с секундами,
                         дата, заряд батареи (% + сырой bl/bm + значок CHG/BAT от GetPowerSource),
                         уровень GSM-сигнала (шкала + % + сырой sl/sm), свободная/общая память Flash (KB).

Все цвета строго квантованы в RGB565 (5-6-5 бит), alpha = 255 (без программного alpha-blending).
"""
import math
import os
import struct
import sys

# Переиспользуем проверенные SWF-примитивы и AVM1-ассемблер из make_saver_swf.py
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from make_saver_swf import (
    W, H, TWIP, FONT_5X7, Asm,
    swf_rect, swf_tag, define_shape3, define_sprite,
    place_object2, show_frame, end_tag,
    emit_set_digit, emit_set_two_digits,
)


def c565(r, g, b):
    """Точное квантование в 16-битный RGB565 (непрозрачный alpha=255)."""
    return ((r >> 3) << 3, (g >> 2) << 2, (b >> 3) << 3, 255)


# Расширенный 5x7 пиксельный шрифт для статических надписей (A-Z, 0-9, символы)
GLYPHS_5X7 = dict(FONT_5X7)
GLYPHS_5X7.update({
    "A": ["01110", "10001", "10001", "11111", "10001", "10001", "10001"],
    "B": ["11110", "10001", "10001", "11110", "10001", "10001", "11110"],
    "C": ["01110", "10001", "10000", "10000", "10000", "10001", "01110"],
    "D": ["11110", "10001", "10001", "10001", "10001", "10001", "11110"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "F": ["11111", "10000", "10000", "11110", "10000", "10000", "10000"],
    "G": ["01110", "10001", "10000", "10111", "10001", "10001", "01110"],
    "H": ["10001", "10001", "10001", "11111", "10001", "10001", "10001"],
    "I": ["01110", "00100", "00100", "00100", "00100", "00100", "01110"],
    "K": ["10001", "10010", "10100", "11000", "10100", "10010", "10001"],
    "L": ["10000", "10000", "10000", "10000", "10000", "10000", "11111"],
    "M": ["10001", "11011", "10101", "10101", "10001", "10001", "10001"],
    "N": ["10001", "11001", "10101", "10011", "10001", "10001", "10001"],
    "O": ["01110", "10001", "10001", "10001", "10001", "10001", "01110"],
    "P": ["11110", "10001", "10001", "11110", "10000", "10000", "10000"],
    "R": ["11110", "10001", "10001", "11110", "10100", "10010", "10001"],
    "S": ["01111", "10000", "10000", "01110", "00001", "00001", "11110"],
    "T": ["11111", "00100", "00100", "00100", "00100", "00100", "00100"],
    "U": ["10001", "10001", "10001", "10001", "10001", "10001", "01110"],
    "V": ["10001", "10001", "10001", "10001", "10001", "01010", "00100"],
    "W": ["10001", "10001", "10001", "10101", "10101", "11011", "10001"],
    "X": ["10001", "10001", "01010", "00100", "01010", "10001", "10001"],
    "Y": ["10001", "10001", "01010", "00100", "00100", "00100", "00100"],
    "Z": ["11111", "00001", "00010", "00100", "01000", "10000", "11111"],
    "%": ["11001", "11010", "00010", "00100", "01000", "01011", "10011"],
    "/": ["00001", "00010", "00010", "00100", "01000", "01000", "10000"],
    ":": ["00000", "00100", "00100", "00000", "00100", "00100", "00000"],
    ".": ["00000", "00000", "00000", "00000", "00000", "01100", "01100"],
    "-": ["00000", "00000", "00000", "11111", "00000", "00000", "00000"],
    "(": ["00010", "00100", "01000", "01000", "01000", "00100", "00010"],
    ")": ["01000", "00100", "00010", "00010", "00010", "00100", "01000"],
    " ": ["00000"] * 7,
})

SEG7 = {
    0: "abcdef", 1: "bc", 2: "abged", 3: "abcdg", 4: "fgbc",
    5: "afgcd", 6: "afgcde", 7: "abc", 8: "abcdefg", 9: "abcdfg",
}


def text_rects(s, x, y, cell, col, gap=1):
    """Строго непересекающиеся пиксели текста 5x7."""
    rects = []
    cx = x
    for ch in s:
        key = int(ch) if ch.isdigit() else ch.upper()
        pat = GLYPHS_5X7[key]
        for ry, row in enumerate(pat):
            for rx, bit in enumerate(row):
                if bit == "1":
                    rects.append(("rect", cx + rx * cell, y + ry * cell, cell, cell, col))
        cx += 5 * cell + gap
    return rects


def digit_5x7_rects(d, cell, col):
    return text_rects(str(d), 0, 0, cell, col, gap=0)


def digit_7seg_rects(d, w, h, t, on_col, off_col):
    """Строго непересекающиеся 7 сегментов цифры d в координатах (0,0)..(w,h)."""
    segs = SEG7[d]
    mid = h // 2
    g_top = mid - t // 2
    g_bot = g_top + t
    boxes = {
        "a": (t, 0, w - 2 * t, t),
        "d": (t, h - t, w - 2 * t, t),
        "g": (t, g_top, w - 2 * t, t),
        "f": (0, t, t, g_top - t),
        "e": (0, g_bot, t, h - t - g_bot),
        "b": (w - t, t, t, g_top - t),
        "c": (w - t, g_bot, t, h - t - g_bot),
    }
    rects = []
    for k, (bx, by, bw, bh) in boxes.items():
        if bw > 0 and bh > 0:
            rects.append(("rect", bx, by, bw, bh, on_col if k in segs else off_col))
    return rects


def bat_icon_rects(frame_c, bg_c):
    """Контур батареи 22x9 + плюсовой вывод 2x5 (непересекающиеся прямоугольники)."""
    return [
        ("rect", 0, 0, 22, 1, frame_c),
        ("rect", 0, 8, 22, 1, frame_c),
        ("rect", 0, 1, 1, 7, frame_c),
        ("rect", 21, 1, 1, 7, frame_c),
        ("rect", 1, 1, 20, 7, bg_c),
        ("rect", 22, 2, 2, 5, frame_c),
    ]


def circle_poly(cx, cy, r, steps=32):
    """Полигон круга по часовой стрелке в экранных координатах."""
    pts = []
    for i in range(steps):
        ang = 2.0 * math.pi * i / steps
        pts.append((cx + r * math.cos(ang), cy + r * math.sin(ang)))
    return pts


def write_swf(out_path, fps_float, frame_count, tags_bytes):
    frame_rect = swf_rect(0, W * TWIP, 0, H * TWIP)
    fps_fixed = struct.pack("<H", int(round(fps_float * 256)))
    fc = struct.pack("<H", frame_count)
    body = frame_rect + fps_fixed + fc + bytes(tags_bytes)
    swf = b"FWS" + bytes([7]) + struct.pack("<I", 8 + len(body)) + body
    with open(out_path, "wb") as f:
        f.write(swf)
    return len(swf)


# ==================== Общие AVM1-фрагменты ====================

def emit_read_time(a, need_seconds=False, need_year=True):
    """Читает время через fscommand2 с автоматическим fallback на new Date()."""
    a.set_var_expr("hh", lambda: a.fscommand2("GetTimeHours"))
    a.get_var("hh"); a.push_int(0); a.op(0x48); a.jump_if("use_date")
    a.get_var("hh"); a.push_int(24); a.op(0x48); a.jump_if_not("use_date")

    a.set_var_expr("mm", lambda: a.fscommand2("GetTimeMinutes"))
    if need_seconds:
        a.set_var_expr("ss", lambda: a.fscommand2("GetTimeSeconds"))
    a.set_var_expr("dd", lambda: a.fscommand2("GetDateDay"))
    a.set_var_expr("mo", lambda: a.fscommand2("GetDateMonth"))
    if need_year:
        a.set_var_expr("yy", lambda: a.fscommand2("GetDateYear"))
    a.jump("time_ok")

    a.label("use_date")
    a.set_var_expr("_d", lambda: a.new_object("Date"))
    a.set_var_expr("hh", lambda: a.call_method("_d", "getHours", []))
    a.set_var_expr("mm", lambda: a.call_method("_d", "getMinutes", []))
    if need_seconds:
        a.set_var_expr("ss", lambda: a.call_method("_d", "getSeconds", []))
    a.set_var_expr("dd", lambda: a.call_method("_d", "getDate", []))
    def mo1():
        a.call_method("_d", "getMonth", []); a.push_int(1); a.op(0x47)
    a.set_var_expr("mo", mo1)
    if need_year:
        a.set_var_expr("yy", lambda: a.call_method("_d", "getFullYear", []))
    a.label("time_ok")


def emit_read_bat(a):
    """Читает bl, bm и вычисляет pct (-1 если не поддержано)."""
    a.set_var_expr("bl", lambda: a.fscommand2("GetBatteryLevel"))
    a.set_var_expr("bm", lambda: a.fscommand2("GetMaxBatteryLevel"))
    a.push_int(0); a.get_var("bm"); a.op(0x48); a.jump_if_not("bat_na")
    a.get_var("bl"); a.push_int(0); a.op(0x48); a.jump_if("bat_na")
    a.get_var("bl"); a.push_int(10000); a.op(0x48); a.jump_if_not("bat_na")

    def calc_pct():
        a.get_var("bl"); a.push_int(100); a.op(0x0C)
        a.get_var("bm"); a.op(0x0D); a.op(0x18)
    a.set_var_expr("pct", calc_pct)
    a.push_int(100); a.get_var("pct"); a.op(0x48); a.jump_if_not("bat_end")
    a.set_var_expr("pct", lambda: a.push_int(100))
    a.jump("bat_end")

    a.label("bat_na")
    a.set_var_expr("pct", lambda: a.push_int(-1))
    a.label("bat_end")


def emit_set_3dig_right(a, c1, c2, c3, var_name, prefix="p"):
    """Выводит число 0..999 в три спрайта c1, c2, c3 (пустой кадр = 11 для ведущих нулей)."""
    def calc_h():
        a.get_var(var_name); a.push_int(100); a.op(0x0D); a.op(0x18)
    a.set_var_expr("_h", calc_h)
    def calc_rem():
        a.get_var(var_name); a.get_var("_h"); a.push_int(100); a.op(0x0C); a.op(0x0B); a.op(0x18)
    a.set_var_expr("_r", calc_rem)

    a.get_var("_h"); a.push_int(1); a.op(0x48); a.jump_if(prefix + "_h0")
    emit_set_digit(a, c1, lambda: a.get_var("_h"))
    a.jump(prefix + "_hd")
    a.label(prefix + "_h0")
    a.call_method(c1, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
    a.label(prefix + "_hd")

    a.get_var(var_name); a.push_int(10); a.op(0x48); a.jump_if(prefix + "_t0")
    emit_set_two_digits(a, c2, c3, "_r")
    a.jump(prefix + "_td")
    a.label(prefix + "_t0")
    a.call_method(c2, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
    emit_set_digit(a, c3, lambda: a.get_var("_r"))
    a.label(prefix + "_td")


def emit_set_4dig(a, c1, c2, c3, c4, var_name, prefix="k"):
    """Выводит число 0..9999 в 4 спрайта c1..c4 (пустой кадр = 11 для ведущих нулей)."""
    def calc_th():
        a.get_var(var_name); a.push_int(1000); a.op(0x0D); a.op(0x18)
    a.set_var_expr("_th", calc_th)
    def calc_r3():
        a.get_var(var_name); a.get_var("_th"); a.push_int(1000); a.op(0x0C); a.op(0x0B); a.op(0x18)
    a.set_var_expr("_r3", calc_r3)

    a.get_var("_th"); a.push_int(1); a.op(0x48); a.jump_if(prefix + "_th0")
    emit_set_digit(a, c1, lambda: a.get_var("_th"))
    # если есть тысячи, сотни НЕ скрываем (показываем '0' в 1024!)
    def calc_hh():
        a.get_var("_r3"); a.push_int(100); a.op(0x0D); a.op(0x18)
    a.set_var_expr("_hh", calc_hh)
    def calc_r2():
        a.get_var("_r3"); a.get_var("_hh"); a.push_int(100); a.op(0x0C); a.op(0x0B); a.op(0x18)
    a.set_var_expr("_r2", calc_r2)
    emit_set_digit(a, c2, lambda: a.get_var("_hh"))
    emit_set_two_digits(a, c3, c4, "_r2")
    a.jump(prefix + "_done")

    a.label(prefix + "_th0")
    a.call_method(c1, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
    emit_set_3dig_right(a, c2, c3, c4, "_r3", prefix=prefix + "3")
    a.label(prefix + "_done")


def emit_update_bat_ui(a, prefix="ub"):
    """Обновляет иконку, полосу bbar и цифры bp1..bp3 + bpct по pct."""
    a.get_var("pct"); a.push_int(0); a.op(0x48); a.jump_if(prefix + "_hide")
    for nm in ("bico", "bbar", "bp1", "bp2", "bp3", "bpct"):
        a.set_prop(nm, "_visible", lambda: a.push_bool(True))
    a.set_prop("bbar", "_xscale", lambda: a.get_var("pct"))
    emit_set_3dig_right(a, "bp1", "bp2", "bp3", "pct", prefix=prefix + "p")
    a.jump(prefix + "_done")
    a.label(prefix + "_hide")
    for nm in ("bico", "bbar", "bp1", "bp2", "bp3", "bpct"):
        a.set_prop(nm, "_visible", lambda: a.push_bool(False))
    a.label(prefix + "_done")


def emit_dirty_guard(a, key_vars, skip_label):
    """
    Ультра-эко защита от лишней перерисовки:
    собирает составной ключ _k из (hh, mm, pct) и если _k == _last, сразу прыгает на skip_label!
    """
    # _k = hh * 10000 + mm * 200 + (pct + 2)
    def calc_key():
        a.get_var("hh"); a.push_int(10000); a.op(0x0C)
        a.get_var("mm"); a.push_int(200); a.op(0x0C); a.op(0x47)
        a.get_var("pct"); a.push_int(2); a.op(0x47); a.op(0x47)
    a.set_var_expr("_k", calc_key)
    # ActionEquals2 (0x49): if (_k == _last) goto skip_label
    a.get_var("_k")
    a.get_var("_last")
    a.op(0x49)
    a.jump_if(skip_label)
    a.set_var_expr("_last", lambda: a.get_var("_k"))


# ==================== 1. SAVER ANALOG (Вариант C, RGB565, 0.25 FPS) ====================

def build_saver_analog(out_path):
    tags = bytearray()
    nid = [1]
    def alloc():
        i = nid[0]; nid[0] += 1; return i

    tags += swf_tag(9, bytes([0, 0, 0]))  # #000000

    CX, CY, R = 64, 56, 45
    ring_col = c565(40, 88, 152)
    face_col = c565(8, 16, 32)
    mint = c565(112, 240, 192)
    blue = c565(96, 148, 216)
    ice = c565(224, 240, 255)
    cap_col = c565(144, 196, 255)
    fill_bat = c565(80, 232, 160)

    # Слои циферблата (без пересечений внутри одного DefineShape3!)
    ring_id = alloc()
    tags += define_shape3(ring_id, [("poly", circle_poly(CX, CY, R + 1, 32), ring_col)])

    face_id = alloc()
    tags += define_shape3(face_id, [("poly", circle_poly(CX, CY, R - 1, 32), face_col)])

    # 12 меток часов (непересекающиеся полигоны-прямоугольники)
    ticks = []
    for i in range(12):
        ang = math.radians(i * 30 - 90)
        ca, sa = math.cos(ang), math.sin(ang)
        px, py = -sa, ca  # перпендикуляр
        r0 = R - (8 if i % 3 == 0 else 5)
        r1 = R - 2
        hw = 1.2 if i % 3 == 0 else 0.7
        col = mint if i % 3 == 0 else blue
        quad = [
            (CX + r0 * ca - hw * px, CY + r0 * sa - hw * py),
            (CX + r1 * ca - hw * px, CY + r1 * sa - hw * py),
            (CX + r1 * ca + hw * px, CY + r1 * sa + hw * py),
            (CX + r0 * ca + hw * px, CY + r0 * sa + hw * py),
        ]
        # Проверим ориентацию (signed area > 0 в экранных координатах -> по часовой)
        area2 = sum((quad[k][0] * quad[(k + 1) % 4][1] - quad[(k + 1) % 4][0] * quad[k][1]) for k in range(4))
        if area2 < 0:
            quad.reverse()
        ticks.append(("poly", quad, col))
    # Точки даты и двоеточие цифрового дубля (далеко от циферблата!)
    # Цифровой дубль HH:MM на y=111 (cell=2 -> 10x14 px)
    # h1=34, h2=46, ':'=58..64, m1=68, m2=80 -> 34..90 (поля 34 и 38) -> сдвинем +2: 36, 48, col=62, 68, 80
    DIG_Y = 110
    H1_X, H2_X, M1_X, M2_X = 36, 48, 70, 82
    ticks.append(("rect", 62, DIG_Y + 3, 2, 2, mint))
    ticks.append(("rect", 62, DIG_Y + 9, 2, 2, mint))
    # Дата DD.MM.YYYY на y=130 (cell=1 -> 5x7 px)
    DATE_Y = 130
    D1_X, D2_X, MO1_X, MO2_X = 32, 39, 50, 57
    Y1_X, Y2_X, Y3_X, Y4_X = 68, 75, 82, 89
    ticks.append(("rect", 46, DATE_Y + 5, 2, 2, cap_col))
    ticks.append(("rect", 64, DATE_Y + 5, 2, 2, cap_col))
    ticks_id = alloc()
    tags += define_shape3(ticks_id, ticks)

    # Стрелки (центр вращения (0, 0), направлены вверх по -Y!)
    hh_shape = alloc()
    tags += define_shape3(hh_shape, [("rect", -1.5, -24, 3, 28, ice)])
    hh_spr = alloc()
    tags += define_sprite(hh_spr, [hh_shape])

    hm_shape = alloc()
    tags += define_shape3(hm_shape, [("rect", -1, -35, 2, 40, mint)])
    hm_spr = alloc()
    tags += define_sprite(hm_spr, [hm_shape])

    cap_id = alloc()
    tags += define_shape3(cap_id, [("poly", circle_poly(CX, CY, 3, 12), cap_col)])

    # Спрайты цифр: средние (cell=2) для HH:MM, мелкие (cell=1) для даты и батареи
    med_ids = []
    for d in range(10):
        cid = alloc(); tags += define_shape3(cid, digit_5x7_rects(d, 2, ice)); med_ids.append(cid)
    med_ids.append(None)
    med_spr = alloc(); tags += define_sprite(med_spr, med_ids)

    sm_date_ids = []
    for d in range(10):
        cid = alloc(); tags += define_shape3(cid, digit_5x7_rects(d, 1, cap_col)); sm_date_ids.append(cid)
    sm_date_ids.append(None)
    date_spr = alloc(); tags += define_sprite(date_spr, sm_date_ids)

    sm_bat_ids = []
    for d in range(10):
        cid = alloc(); tags += define_shape3(cid, digit_5x7_rects(d, 1, mint)); sm_bat_ids.append(cid)
    sm_bat_ids.append(None)
    bat_spr = alloc(); tags += define_sprite(bat_spr, sm_bat_ids)

    # Батарея (y=144)
    BAT_Y = 144
    bico_sh = alloc(); tags += define_shape3(bico_sh, bat_icon_rects(cap_col, face_col))
    bico_spr = alloc(); tags += define_sprite(bico_spr, [bico_sh])
    bbar_sh = alloc(); tags += define_shape3(bbar_sh, [("rect", 0, 0, 18, 5, fill_bat)])
    bbar_spr = alloc(); tags += define_sprite(bbar_spr, [bbar_sh])
    bpct_sh = alloc(); tags += define_shape3(bpct_sh, text_rects("%", 0, 0, 1, mint, gap=0))
    bpct_spr = alloc(); tags += define_sprite(bpct_spr, [bpct_sh])

    # Размещение
    depth = [1]
    def place(cid, x, y, name=None):
        tags.extend(place_object2(depth[0], char_id=cid, tx=x, ty=y, name=name))
        depth[0] += 1

    place(ring_id, 0, 0)
    place(face_id, 0, 0)
    place(ticks_id, 0, 0)
    place(hh_spr, CX, CY, "hand_h")
    place(hm_spr, CX, CY, "hand_m")
    place(cap_id, 0, 0)

    place(med_spr, H1_X, DIG_Y, "h1")
    place(med_spr, H2_X, DIG_Y, "h2")
    place(med_spr, M1_X, DIG_Y, "m1")
    place(med_spr, M2_X, DIG_Y, "m2")

    place(date_spr, D1_X, DATE_Y, "d1")
    place(date_spr, D2_X, DATE_Y, "d2")
    place(date_spr, MO1_X, DATE_Y, "mo1")
    place(date_spr, MO2_X, DATE_Y, "mo2")
    place(date_spr, Y1_X, DATE_Y, "y1")
    place(date_spr, Y2_X, DATE_Y, "y2")
    place(date_spr, Y3_X, DATE_Y, "y3")
    place(date_spr, Y4_X, DATE_Y, "y4")

    place(bico_spr, 38, BAT_Y, "bico")
    place(bbar_spr, 40, BAT_Y + 2, "bbar")
    place(bat_spr, 64, BAT_Y + 1, "bp1")
    place(bat_spr, 71, BAT_Y + 1, "bp2")
    place(bat_spr, 78, BAT_Y + 1, "bp3")
    place(bpct_spr, 85, BAT_Y + 1, "bpct")

    def make_act(loop_to=None):
        a = Asm()
        emit_read_time(a, need_seconds=False, need_year=True)
        emit_read_bat(a)
        emit_dirty_guard(a, ("hh", "mm", "pct"), "no_change")

        # Стрелки: hand_h._rotation = (hh % 12) * 30 + int(mm / 2)
        def rot_h():
            a.get_var("hh"); a.push_int(12); a.op(0x3F); a.push_int(30); a.op(0x0C)
            a.get_var("mm"); a.push_int(2); a.op(0x0D); a.op(0x18)
            a.op(0x47)
        a.set_prop("hand_h", "_rotation", rot_h)

        # hand_m._rotation = mm * 6
        def rot_m():
            a.get_var("mm"); a.push_int(6); a.op(0x0C)
        a.set_prop("hand_m", "_rotation", rot_m)

        emit_set_two_digits(a, "h1", "h2", "hh")
        emit_set_two_digits(a, "m1", "m2", "mm")
        emit_set_two_digits(a, "d1", "d2", "dd")
        emit_set_two_digits(a, "mo1", "mo2", "mo")

        def yhi():
            a.get_var("yy"); a.push_int(100); a.op(0x0D); a.op(0x18)
        a.set_var_expr("yhi", yhi)
        def ylo():
            a.get_var("yy"); a.get_var("yhi"); a.push_int(100); a.op(0x0C); a.op(0x0B); a.op(0x18)
        a.set_var_expr("ylo", ylo)
        emit_set_two_digits(a, "y1", "y2", "yhi")
        emit_set_two_digits(a, "y3", "y4", "ylo")

        emit_update_bat_ui(a, prefix="anb")
        a.label("no_change")
        if loop_to is not None:
            a.goto_frame(loop_to)
            a.op(0x06)
        return a.finish()

    # Кадр 1: объекты уже размещены, инициализируем пустое действие (как в проверенном SwfDiag3109.swf)
    tags += show_frame()
    # Кадр 2: единственная копия DoAction (без 3x дублирования!)
    tags += swf_tag(12, make_act(None))
    tags += show_frame()
    # Кадр 3: 7-байтный цикл обратно на Кадр 2 (индекс 1)
    aloop = Asm()
    aloop.goto_frame(1)
    aloop.op(0x06)
    tags += swf_tag(12, aloop.finish())
    tags += show_frame()
    tags += end_tag()

    sz = write_swf(out_path, 1.0, 3, tags)
    print(f"Wrote {out_path} ({sz} bytes, 1.0 FPS RGB565 Analog+Dig)")


# ==================== 2. SAVER BIG CLOCK (Вариант D, RGB565, 0.25 FPS) ====================

def build_saver_big(out_path):
    tags = bytearray()
    nid = [1]
    def alloc():
        i = nid[0]; nid[0] += 1; return i

    tags += swf_tag(9, bytes([0, 0, 0]))  # #000000

    ice = c565(232, 244, 255)
    mint = c565(112, 240, 192)
    off = c565(16, 28, 48)
    blue = c565(144, 196, 255)
    bg_bat = c565(8, 16, 32)

    # Статический фон: только точка в DD.MM (x=24, y=147)
    dot_id = alloc()
    tags += define_shape3(dot_id, [("rect", 24, 147, 2, 2, blue)])

    # Гигантские 7-seg цифры 38x50 (t=7): часы ледяные, минуты мятные
    hr_ids = []
    for d in range(10):
        cid = alloc(); tags += define_shape3(cid, digit_7seg_rects(d, 38, 50, 7, ice, off)); hr_ids.append(cid)
    hr_ids.append(None)
    hr_spr = alloc(); tags += define_sprite(hr_spr, hr_ids)

    mn_ids = []
    for d in range(10):
        cid = alloc(); tags += define_shape3(cid, digit_7seg_rects(d, 38, 50, 7, mint, off)); mn_ids.append(cid)
    mn_ids.append(None)
    mn_spr = alloc(); tags += define_sprite(mn_spr, mn_ids)

    sm_date_ids = []
    for d in range(10):
        cid = alloc(); tags += define_shape3(cid, digit_5x7_rects(d, 1, blue)); sm_date_ids.append(cid)
    sm_date_ids.append(None)
    date_spr = alloc(); tags += define_sprite(date_spr, sm_date_ids)

    sm_bat_ids = []
    for d in range(10):
        cid = alloc(); tags += define_shape3(cid, digit_5x7_rects(d, 1, mint)); sm_bat_ids.append(cid)
    sm_bat_ids.append(None)
    bat_spr = alloc(); tags += define_sprite(bat_spr, sm_bat_ids)

    bico_sh = alloc(); tags += define_shape3(bico_sh, bat_icon_rects(blue, bg_bat))
    bico_spr = alloc(); tags += define_sprite(bico_spr, [bico_sh])
    bbar_sh = alloc(); tags += define_shape3(bbar_sh, [("rect", 0, 0, 18, 5, mint)])
    bbar_spr = alloc(); tags += define_sprite(bbar_spr, [bbar_sh])
    bpct_sh = alloc(); tags += define_shape3(bpct_sh, text_rects("%", 0, 0, 1, mint, gap=0))
    bpct_spr = alloc(); tags += define_sprite(bpct_spr, [bpct_sh])

    depth = [1]
    def place(cid, x, y, name=None):
        tags.extend(place_object2(depth[0], char_id=cid, tx=x, ty=y, name=name))
        depth[0] += 1

    place(dot_id, 0, 0)
    place(hr_spr, 20, 16, "h1")
    place(hr_spr, 70, 16, "h2")
    place(mn_spr, 20, 74, "m1")
    place(mn_spr, 70, 74, "m2")

    # Нижняя строка статуса (y=141): DD.MM слева, батарея + 96% справа
    place(date_spr, 10, 142, "d1")
    place(date_spr, 17, 142, "d2")
    place(date_spr, 28, 142, "mo1")
    place(date_spr, 35, 142, "mo2")

    place(bico_spr, 62, 141, "bico")
    place(bbar_spr, 64, 143, "bbar")
    place(bat_spr, 88, 142, "bp1")
    place(bat_spr, 95, 142, "bp2")
    place(bat_spr, 102, 142, "bp3")
    place(bpct_spr, 109, 142, "bpct")

    def make_act(loop_to=None):
        a = Asm()
        emit_read_time(a, need_seconds=False, need_year=False)
        emit_read_bat(a)
        emit_dirty_guard(a, ("hh", "mm", "pct"), "no_change")

        emit_set_two_digits(a, "h1", "h2", "hh")
        emit_set_two_digits(a, "m1", "m2", "mm")
        emit_set_two_digits(a, "d1", "d2", "dd")
        emit_set_two_digits(a, "mo1", "mo2", "mo")
        emit_update_bat_ui(a, prefix="bgb")

        a.label("no_change")
        if loop_to is not None:
            a.goto_frame(loop_to)
            a.op(0x06)
        return a.finish()

    tags += show_frame()
    tags += swf_tag(12, make_act(None))
    tags += show_frame()
    aloop = Asm()
    aloop.goto_frame(1)
    aloop.op(0x06)
    tags += swf_tag(12, aloop.finish())
    tags += show_frame()
    tags += end_tag()

    sz = write_swf(out_path, 1.0, 3, tags)
    print(f"Wrote {out_path} ({sz} bytes, 1.0 FPS RGB565 Big Clock)")


# ==================== 3. MONITOR 3109c (Отдельный виджет-приложение, 1 FPS, RGB565) ====================

def build_monitor3109(out_path, preview_path=None):
    """
    Отдельное Flash Lite 2.0 приложение «Monitor3109.swf» для запуска из Галереи:
      - Шапка: "3109c MONITOR" + живое время HH:MM:SS и дата DD.MM.YYYY
      - Блок БАТАРЕЯ: крупный % (cell=2) + шкала 100px + сырые bl/bm + бейдж АКБ (BAT) / СЕТЬ (CHG)
      - Блок СИГНАЛ GSM: 5-столбцовая шкала + % + сырые sl/sm
      - Блок ПАМЯТЬ FLASH: free / total KB (GetFreePlayerMemory / GetTotalPlayerMemory)
    """
    tags = bytearray()
    nid = [1]
    def alloc():
        i = nid[0]; nid[0] += 1; return i

    bg_col = c565(0, 8, 16)
    panel_bg = c565(8, 20, 40)
    border_c = c565(40, 88, 152)
    hdr_bg = c565(16, 44, 88)
    ice = c565(224, 240, 255)
    blue = c565(136, 192, 255)
    mint = c565(96, 240, 176)
    amber = c565(248, 200, 72)
    dim = c565(24, 48, 80)

    tags += swf_tag(9, bytes([bg_col[0], bg_col[1], bg_col[2]]))

    # Слой 1: панели и рамки (строго непересекающиеся)
    bg_panels = [
        ("rect", 0, 0, 128, 15, hdr_bg),        # шапка
        ("rect", 0, 15, 128, 1, border_c),
        # Карточка 1: Батарея (y=40..84)
        ("rect", 4, 40, 120, 44, panel_bg),
        # Карточка 2: Сигнал (y=88..118)
        ("rect", 4, 88, 120, 30, panel_bg),
        # Карточка 3: Память Flash (y=122..154)
        ("rect", 4, 122, 120, 32, panel_bg),
    ]
    panels_id = alloc(); tags += define_shape3(panels_id, bg_panels)

    # Слой 2: разбиваем статические подписи на 5 компактных DefineShape3 (< 700 Б каждый, как в SwfDiag3109!)
    label_groups = [
        text_rects("3109 MONITOR", 6, 4, 1, ice, gap=1),
        (text_rects(":", 18, 22, 1, mint, gap=0)
         + text_rects(":", 36, 22, 1, mint, gap=0)
         + text_rects(".", 86, 22, 1, blue, gap=0)
         + text_rects(".", 104, 22, 1, blue, gap=0)),
        (text_rects("BAT", 9, 45, 1, blue, gap=1)
         + [("rect", 9, 73, 110, 6, dim)]
         + text_rects("/", 99, 61, 1, blue, gap=0)),
        (text_rects("SIG", 9, 93, 1, blue, gap=1)
         + [("rect", 9, 108, 110, 5, dim)]
         + text_rects("/", 99, 93, 1, blue, gap=0)),
        (text_rects("MEM KB", 9, 127, 1, blue, gap=1)
         + [("rect", 9, 144, 110, 5, dim)]
         + text_rects("/", 77, 127, 1, blue, gap=0)),
    ]
    labels = [it for grp in label_groups for it in grp]
    label_ids = []
    for grp in label_groups:
        cid = alloc(); tags += define_shape3(cid, grp); label_ids.append(cid)

    # Спрайты цифр
    def make_digit_spr(cell, col):
        ids = []
        for d in range(10):
            cid = alloc(); tags.extend(define_shape3(cid, digit_5x7_rects(d, cell, col))); ids.append(cid)
        ids.append(None)
        sid = alloc(); tags.extend(define_sprite(sid, ids))
        return sid

    d_ice1 = make_digit_spr(1, ice)
    d_blue1 = make_digit_spr(1, blue)
    d_mint1 = make_digit_spr(1, mint)
    d_mint2 = make_digit_spr(2, mint)  # крупные проценты батареи 10x14!

    # Знак '%' крупный (cell=2) и мелкий (cell=1)
    pct2_sh = alloc(); tags += define_shape3(pct2_sh, text_rects("%", 0, 0, 2, mint, gap=0))
    pct2_spr = alloc(); tags += define_sprite(pct2_spr, [pct2_sh])
    pct1_sh = alloc(); tags += define_shape3(pct1_sh, text_rects("%", 0, 0, 1, mint, gap=0))
    pct1_spr = alloc(); tags += define_sprite(pct1_spr, [pct1_sh])

    # Бейдж источника питания: кадр 1 = "AKB" (батарея), кадр 2 = "CHG" (зарядка от сети!), кадр 3 = пусто
    pwr_bat_sh = alloc()
    tags += define_shape3(pwr_bat_sh, text_rects("AKB", 0, 0, 1, blue, gap=1))
    pwr_chg_sh = alloc()
    tags += define_shape3(pwr_chg_sh, text_rects("CHG", 0, 0, 1, amber, gap=1))
    pwr_spr = alloc(); tags += define_sprite(pwr_spr, [pwr_bat_sh, pwr_chg_sh, None])

    # Полосы прогресса (ширина 110 px -> масштабируем _xscale 0..100%)
    bbar_sh = alloc(); tags += define_shape3(bbar_sh, [("rect", 0, 0, 110, 6, mint)])
    bbar_spr = alloc(); tags += define_sprite(bbar_spr, [bbar_sh])

    sbar_sh = alloc(); tags += define_shape3(sbar_sh, [("rect", 0, 0, 110, 5, blue)])
    sbar_spr = alloc(); tags += define_sprite(sbar_spr, [sbar_sh])

    mbar_sh = alloc(); tags += define_shape3(mbar_sh, [("rect", 0, 0, 110, 5, amber)])
    mbar_spr = alloc(); tags += define_sprite(mbar_spr, [mbar_sh])

    # Размещение всех объектов
    depth = [1]
    def place(cid, x, y, name=None):
        tags.extend(place_object2(depth[0], char_id=cid, tx=x, ty=y, name=name))
        depth[0] += 1

    place(panels_id, 0, 0)
    for lid in label_ids:
        place(lid, 0, 0)

    # Время HH:MM:SS (y=22)
    place(d_ice1, 6, 22, "h1");  place(d_ice1, 12, 22, "h2")
    place(d_ice1, 24, 22, "m1"); place(d_ice1, 30, 22, "m2")
    place(d_mint1, 42, 22, "s1"); place(d_mint1, 48, 22, "s2")
    # Дата DD.MM.YY (y=22)
    place(d_blue1, 74, 22, "d1");  place(d_blue1, 80, 22, "d2")
    place(d_blue1, 92, 22, "mo1"); place(d_blue1, 98, 22, "mo2")
    place(d_blue1, 110, 22, "y3"); place(d_blue1, 116, 22, "y4")

    # БАТАРЕЯ: крупный % (y=53, x=9..45) + бейдж CHG/AKB (y=45, x=98) + сырой bl/bm (y=61, x=81..116)
    place(d_mint2, 9, 55, "bp1"); place(d_mint2, 21, 55, "bp2"); place(d_mint2, 33, 55, "bp3")
    place(pct2_spr, 46, 55, "bpct")
    place(pwr_spr, 100, 45, "pwr")
    place(d_ice1, 81, 61, "bl1"); place(d_ice1, 87, 61, "bl2"); place(d_ice1, 93, 61, "bl3")
    place(d_blue1, 105, 61, "bm1"); place(d_blue1, 111, 61, "bm2"); place(d_blue1, 117, 61, "bm3")
    place(bbar_spr, 9, 73, "bbar")

    # СИГНАЛ GSM (y=93): % (x=38..62) + сырой sl/sm (x=81..122) + полоса (y=108)
    place(d_mint1, 36, 93, "sp1"); place(d_mint1, 42, 93, "sp2"); place(d_mint1, 48, 93, "sp3")
    place(pct1_spr, 55, 93, "spct")
    place(d_ice1, 81, 93, "sl1"); place(d_ice1, 87, 93, "sl2"); place(d_ice1, 93, 93, "sl3")
    place(d_blue1, 105, 93, "sm1"); place(d_blue1, 111, 93, "sm2"); place(d_blue1, 117, 93, "sm3")
    place(sbar_spr, 9, 108, "sbar")

    # ПАМЯТЬ FLASH KB (y=127): free (x=53..76) / total (x=83..106) + полоса (y=144)
    place(d_ice1, 53, 127, "mf1"); place(d_ice1, 59, 127, "mf2"); place(d_ice1, 65, 127, "mf3"); place(d_ice1, 71, 127, "mf4")
    place(d_blue1, 83, 127, "mt1"); place(d_blue1, 89, 127, "mt2"); place(d_blue1, 95, 127, "mt3"); place(d_blue1, 101, 127, "mt4")
    place(mbar_spr, 9, 144, "mbar")

    def make_act(loop_to=None):
        a = Asm()
        emit_read_time(a, need_seconds=True, need_year=True)

        # Время HH:MM:SS и дата DD.MM.YY
        emit_set_two_digits(a, "h1", "h2", "hh")
        emit_set_two_digits(a, "m1", "m2", "mm")
        emit_set_two_digits(a, "s1", "s2", "ss")
        emit_set_two_digits(a, "d1", "d2", "dd")
        emit_set_two_digits(a, "mo1", "mo2", "mo")
        def ylo():
            a.get_var("yy"); a.push_int(100); a.op(0x3F); a.op(0x18)
        a.set_var_expr("ylo", ylo)
        emit_set_two_digits(a, "y3", "y4", "ylo")

        # 1. Батарея: bl, bm, pct + источник питания ps (0=AKB, 1=CHG)
        emit_read_bat(a)
        a.get_var("pct"); a.push_int(0); a.op(0x48); a.jump_if("mb_na")
        a.set_prop("bbar", "_xscale", lambda: a.get_var("pct"))
        a.set_prop("bbar", "_visible", lambda: a.push_bool(True))
        emit_set_3dig_right(a, "bp1", "bp2", "bp3", "pct", prefix="mbp")
        emit_set_3dig_right(a, "bl1", "bl2", "bl3", "bl", prefix="mbl")
        emit_set_3dig_right(a, "bm1", "bm2", "bm3", "bm", prefix="mbm")
        a.jump("mb_done")
        a.label("mb_na")
        a.set_prop("bbar", "_visible", lambda: a.push_bool(False))
        for nm in ("bp1", "bp2", "bp3", "bl1", "bl2", "bl3", "bm1", "bm2", "bm3"):
            a.call_method(nm, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
        a.label("mb_done")

        # Источник питания: GetPowerSource -> 0=АКБ (кадр 1), 1=Зарядка (кадр 2), иначе пусто (кадр 3)
        a.set_var_expr("ps", lambda: a.fscommand2("GetPowerSource"))
        a.get_var("ps"); a.push_int(0); a.op(0x48); a.jump_if("ps_na")
        a.get_var("ps"); a.push_int(2); a.op(0x48); a.jump_if_not("ps_na")
        emit_set_digit(a, "pwr", lambda: a.get_var("ps"))
        a.jump("ps_done")
        a.label("ps_na")
        a.call_method("pwr", "gotoAndStop", [lambda: a.push_int(3)]); a.op(0x17)
        a.label("ps_done")

        # 2. Сигнал GSM: GetSignalLevel / GetMaxSignalLevel
        a.set_var_expr("sl", lambda: a.fscommand2("GetSignalLevel"))
        a.set_var_expr("sm", lambda: a.fscommand2("GetMaxSignalLevel"))
        a.push_int(0); a.get_var("sm"); a.op(0x48); a.jump_if_not("sg_na")
        a.get_var("sl"); a.push_int(0); a.op(0x48); a.jump_if("sg_na")
        a.get_var("sl"); a.push_int(10000); a.op(0x48); a.jump_if_not("sg_na")

        def calc_sp():
            a.get_var("sl"); a.push_int(100); a.op(0x0C)
            a.get_var("sm"); a.op(0x0D); a.op(0x18)
        a.set_var_expr("sp", calc_sp)
        a.push_int(100); a.get_var("sp"); a.op(0x48); a.jump_if_not("sp_ok")
        a.set_var_expr("sp", lambda: a.push_int(100))
        a.label("sp_ok")
        a.set_prop("sbar", "_visible", lambda: a.push_bool(True))
        a.set_prop("sbar", "_xscale", lambda: a.get_var("sp"))
        emit_set_3dig_right(a, "sp1", "sp2", "sp3", "sp", prefix="sgp")
        emit_set_3dig_right(a, "sl1", "sl2", "sl3", "sl", prefix="sgl")
        emit_set_3dig_right(a, "sm1", "sm2", "sm3", "sm", prefix="sgm")
        a.jump("sg_done")
        a.label("sg_na")
        a.set_prop("sbar", "_visible", lambda: a.push_bool(False))
        for nm in ("sp1", "sp2", "sp3", "sl1", "sl2", "sl3", "sm1", "sm2", "sm3"):
            a.call_method(nm, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
        a.label("sg_done")

        # 3. Память Flash Lite (в КБ): GetFreePlayerMemory / GetTotalPlayerMemory
        a.set_var_expr("mf", lambda: a.fscommand2("GetFreePlayerMemory"))
        a.set_var_expr("mt", lambda: a.fscommand2("GetTotalPlayerMemory"))
        a.push_int(0); a.get_var("mt"); a.op(0x48); a.jump_if_not("mm_na")
        a.get_var("mf"); a.push_int(0); a.op(0x48); a.jump_if("mm_na")
        a.get_var("mf"); a.push_int(999999); a.op(0x48); a.jump_if_not("mm_na")

        def calc_mp():
            a.get_var("mf"); a.push_int(100); a.op(0x0C)
            a.get_var("mt"); a.op(0x0D); a.op(0x18)
        a.set_var_expr("mp", calc_mp)
        a.push_int(100); a.get_var("mp"); a.op(0x48); a.jump_if_not("mp_ok")
        a.set_var_expr("mp", lambda: a.push_int(100))
        a.label("mp_ok")
        # Кламп до 9999 на всякий случай
        a.push_int(9999); a.get_var("mf"); a.op(0x48); a.jump_if_not("mf_ok")
        a.set_var_expr("mf", lambda: a.push_int(9999))
        a.label("mf_ok")
        a.push_int(9999); a.get_var("mt"); a.op(0x48); a.jump_if_not("mt_ok")
        a.set_var_expr("mt", lambda: a.push_int(9999))
        a.label("mt_ok")

        a.set_prop("mbar", "_visible", lambda: a.push_bool(True))
        a.set_prop("mbar", "_xscale", lambda: a.get_var("mp"))
        emit_set_4dig(a, "mf1", "mf2", "mf3", "mf4", "mf", prefix="mmf")
        emit_set_4dig(a, "mt1", "mt2", "mt3", "mt4", "mt", prefix="mmt")
        a.jump("mm_done")
        a.label("mm_na")
        a.set_prop("mbar", "_visible", lambda: a.push_bool(False))
        for nm in ("mf1", "mf2", "mf3", "mf4", "mt1", "mt2", "mt3", "mt4"):
            a.call_method(nm, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
        a.label("mm_done")

        if loop_to is not None:
            a.goto_frame(loop_to)
            a.op(0x06)
        return a.finish()

    tags += show_frame()
    tags += swf_tag(12, make_act(None))
    tags += show_frame()
    aloop = Asm()
    aloop.goto_frame(1)
    aloop.op(0x06)
    tags += swf_tag(12, aloop.finish())
    tags += show_frame()
    tags += end_tag()

    sz = write_swf(out_path, 1.0, 3, tags)
    print(f"Wrote {out_path} ({sz} bytes, 1.0 FPS RGB565 Monitor3109)")

    if preview_path:
        try:
            from PIL import Image, ImageDraw
        except ImportError:
            return
        im = Image.new("RGB", (W, H), bg_col[:3])
        dr = ImageDraw.Draw(im)
        def draw_list(lst, ox=0, oy=0):
            for it in lst:
                _, x, y, w, h, col = it
                dr.rectangle([ox + x, oy + y, ox + x + w - 1, oy + y + h - 1], fill=col[:3])
        draw_list(bg_panels)
        draw_list(labels)
        # Mock values: 12:04:37 | 28.11.26 | BAT 85% (6/7) AKB | SIG 80% (4/5) | MEM 1024/1536 KB
        for s, x, col in [("12", 6, ice), ("04", 24, ice), ("37", 42, mint),
                          ("28", 74, blue), ("11", 92, blue), ("26", 110, blue)]:
            draw_list(text_rects(s, x, 22, 1, col, gap=1))
        draw_list(text_rects(" 85%", 9, 55, 2, mint, gap=2))
        draw_list(text_rects("AKB", 100, 45, 1, blue, gap=1))
        draw_list(text_rects("  6", 81, 61, 1, ice, gap=1))
        draw_list(text_rects("  7", 105, 61, 1, blue, gap=1))
        dr.rectangle([9, 73, 9 + 93, 78], fill=mint[:3])
        draw_list(text_rects(" 80%", 36, 93, 1, mint, gap=1))
        draw_list(text_rects("  4", 81, 93, 1, ice, gap=1))
        draw_list(text_rects("  5", 105, 93, 1, blue, gap=1))
        dr.rectangle([9, 108, 9 + 88, 112], fill=blue[:3])
        draw_list(text_rects("1024", 53, 127, 1, ice, gap=1))
        draw_list(text_rects("1536", 83, 127, 1, blue, gap=1))
        dr.rectangle([9, 144, 9 + 73, 148], fill=amber[:3])
        im.resize((W * 3, H * 3), Image.NEAREST).save(preview_path)
        print(f"Wrote preview {preview_path}")


if __name__ == "__main__":
    dist = r".\dist"
    build_saver_analog(os.path.join(dist, "saver_analog.swf"))
    build_saver_big(os.path.join(dist, "saver_big.swf"))
    build_monitor3109(
        os.path.join(dist, "Monitor3109.swf"),
        r"previews/monitor3109_preview.png",
    )
