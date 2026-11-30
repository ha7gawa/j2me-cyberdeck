# -*- coding: utf-8 -*-
"""
SwfDiag3109.swf — автономная самопроверка Flash Lite 2.0 для Nokia 3109c (128x160, RGB565, 2 FPS).

Ничего не прячет! Показывает сырые возвращаемые значения ВСЕХ fscommand2 прямо на экране:
  Строка 1 (y=6):   DIAG3109  T:NNN     — счётчик кадров (доказывает, что ActionScript крутится)
  Строка 2 (y=20):  T F/D HH:MM:SS      — время (F = fscommand2, D = fallback new Date())
  Строка 3 (y=36):  BL:sNNN  BM:sNNN    — сырые GetBatteryLevel / GetMaxBatteryLevel (numArgs=1)
  Строка 4 (y=50):  PCT:sNNN PS:sNN     — вычисленный % и сырой GetPowerSource
  Строка 5 (y=64):  SL:sNNN  SM:sNNN    — сырые GetSignalLevel / GetMaxSignalLevel
  Строка 6 (y=78):  MF:NNNN  MT:NNNN    — сырые GetFreePlayerMemory / GetTotalPlayerMemory (KB)
  Строка 7 (y=94):  EQ:1/0  ROT + мини-стрелка — тест ActionEquals2 (0x49) и _rotation
  Строка 8 (y=112): линейка Y112..Y124 + красная Y144 внизу (видно, обрезает ли низ панель софт-кнопок!)

Знаки в sNNN:
  '+' (зелёный) — число >= 0
  '-' (жёлтый)  — отрицательное число (например -1 = не поддерживается)
  'N' (красный) — NaN / undefined (fscommand2 ничего не вернул)
"""
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from make_saver_swf import (
    W, H, TWIP, Asm,
    swf_rect, swf_tag, define_shape3, define_sprite,
    place_object2, show_frame, end_tag,
    emit_set_digit, emit_set_two_digits,
)
from make_swf_suite import c565, text_rects, digit_5x7_rects, write_swf


def emit_fsc2_n(a, cmd, num_args):
    """Вызов ActionFSCommand2 (0x2D) с заданным num_args (1 или 0)."""
    a.push_str(cmd)
    a.push_int(num_args)
    a.op(0x2D)
    a.op(0x4A)  # ToNumber


def emit_show_signed3(a, sgn_clip, d1, d2, d3, var_name, pfx):
    """
    Отображает любое число (включая отрицательные и NaN!) в 4 спрайтах:
      sgn_clip: кадр 1 = '+', кадр 2 = '-', кадр 3 = 'N' (NaN/undef)
      d1..d3:   3 цифры 000..999 (кадр 11 = пусто для NaN)
    Использует ТОЛЬКО базовые опкоды aurora_saver.swf (без ActionEquals2!).
    """
    # Проверка на NaN: если !(v < 1000000) -> NaN (или слишком большое -> кламп?)
    # Точнее: для любого числа (не NaN) верно (v < 0) || (0 <= v), т.е. (v < 0) || (-1 < v)
    # Если (v < 0) -> neg; иначе если !(v < 1000000) -> nan (т.к. NaN < 1000000 == false!)
    a.get_var(var_name); a.push_int(0); a.op(0x48); a.jump_if(pfx + "_neg")
    a.get_var(var_name); a.push_int(1000000); a.op(0x48); a.jump_if_not(pfx + "_nan")

    # Положительное или 0: sgn = '+' (кадр 1), _v = int(var)
    a.call_method(sgn_clip, "gotoAndStop", [lambda: a.push_int(1)]); a.op(0x17)
    def pos_v():
        a.get_var(var_name); a.op(0x18)
    a.set_var_expr("_v", pos_v)
    a.jump(pfx + "_clamp")

    # Отрицательное: sgn = '-' (кадр 2), _v = int(0 - var)
    a.label(pfx + "_neg")
    a.call_method(sgn_clip, "gotoAndStop", [lambda: a.push_int(2)]); a.op(0x17)
    def neg_v():
        a.push_int(0); a.get_var(var_name); a.op(0x0B); a.op(0x18)
    a.set_var_expr("_v", neg_v)

    a.label(pfx + "_clamp")
    a.push_int(999); a.get_var("_v"); a.op(0x48); a.jump_if_not(pfx + "_digs")
    a.set_var_expr("_v", lambda: a.push_int(999))

    a.label(pfx + "_digs")
    def calc_h():
        a.get_var("_v"); a.push_int(100); a.op(0x0D); a.op(0x18)
    a.set_var_expr("_h", calc_h)
    def calc_r():
        a.get_var("_v"); a.get_var("_h"); a.push_int(100); a.op(0x0C); a.op(0x0B); a.op(0x18)
    a.set_var_expr("_r", calc_r)
    emit_set_digit(a, d1, lambda: a.get_var("_h"))
    emit_set_two_digits(a, d2, d3, "_r")
    a.jump(pfx + "_end")

    # NaN / undefined: sgn = 'N' (кадр 3), цифры пустые (кадр 11)
    a.label(pfx + "_nan")
    a.call_method(sgn_clip, "gotoAndStop", [lambda: a.push_int(3)]); a.op(0x17)
    for c in (d1, d2, d3):
        a.call_method(c, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
    a.label(pfx + "_end")


def emit_show_u4(a, d1, d2, d3, d4, var_name, pfx):
    """Отображает неотрицательное число 0..9999 (или пусто если < 0 / NaN)."""
    a.get_var(var_name); a.push_int(0); a.op(0x48); a.jump_if(pfx + "_na")
    a.get_var(var_name); a.push_int(1000000); a.op(0x48); a.jump_if_not(pfx + "_na")
    def to_i():
        a.get_var(var_name); a.op(0x18)
    a.set_var_expr("_v", to_i)
    a.push_int(9999); a.get_var("_v"); a.op(0x48); a.jump_if_not(pfx + "_ok")
    a.set_var_expr("_v", lambda: a.push_int(9999))
    a.label(pfx + "_ok")
    def calc_hi():
        a.get_var("_v"); a.push_int(100); a.op(0x0D); a.op(0x18)
    a.set_var_expr("_hi", calc_hi)
    def calc_lo():
        a.get_var("_v"); a.get_var("_hi"); a.push_int(100); a.op(0x0C); a.op(0x0B); a.op(0x18)
    a.set_var_expr("_lo", calc_lo)
    emit_set_two_digits(a, d1, d2, "_hi")
    emit_set_two_digits(a, d3, d4, "_lo")
    a.jump(pfx + "_end")
    a.label(pfx + "_na")
    for c in (d1, d2, d3, d4):
        a.call_method(c, "gotoAndStop", [lambda: a.push_int(11)]); a.op(0x17)
    a.label(pfx + "_end")


def build_swf_diag(out_path, preview_path=None):
    tags = bytearray()
    nid = [1]
    def alloc():
        i = nid[0]; nid[0] += 1; return i

    bg_col = c565(0, 8, 16)
    hdr_bg = c565(16, 44, 88)
    ice = c565(224, 240, 255)
    blue = c565(128, 184, 255)
    mint = c565(96, 240, 176)
    amber = c565(248, 200, 72)
    red = c565(248, 88, 88)
    dim = c565(40, 72, 112)

    tags += swf_tag(9, bytes([bg_col[0], bg_col[1], bg_col[2]]))

    # Разбиваем статику на НЕБОЛЬШИЕ DefineShape3 (< 700 Б каждый, как в aurora_saver.swf!)
    static_groups = [
        [("rect", 0, 0, 128, 15, hdr_bg), ("rect", 0, 15, 128, 1, blue)],
        text_rects("DIAG3109", 4, 4, 1, ice, gap=1) + text_rects("T:", 82, 4, 1, amber, gap=1),
        text_rects("CLK", 4, 20, 1, blue, gap=1)
        + text_rects(":", 52, 20, 1, mint, gap=0)
        + text_rects(":", 70, 20, 1, mint, gap=0),
        text_rects("BL", 4, 34, 1, blue, gap=1) + text_rects("BM", 66, 34, 1, blue, gap=1),
        text_rects("PC", 4, 48, 1, blue, gap=1) + text_rects("%", 44, 48, 1, mint, gap=0)
        + text_rects("PS", 66, 48, 1, blue, gap=1),
        text_rects("SL", 4, 62, 1, blue, gap=1) + text_rects("SM", 66, 62, 1, blue, gap=1),
        text_rects("MF", 4, 76, 1, blue, gap=1) + text_rects("MT", 66, 76, 1, blue, gap=1),
        text_rects("E2", 4, 94, 1, blue, gap=1) + text_rects("ROT", 44, 94, 1, blue, gap=1),
        # Линейка видимости экрана: Y=124 (над софт-кнопками) и Y=144 (зона софт-кнопок!)
        [("rect", 0, 120, 128, 1, dim)] + text_rects("Y124 OK", 4, 124, 1, mint, gap=1),
        [("rect", 0, 142, 128, 1, red)] + text_rects("Y144", 4, 145, 1, red, gap=1),
    ]
    static_ids = []
    for grp in static_groups:
        cid = alloc()
        tags += define_shape3(cid, grp)
        static_ids.append(cid)

    # Спрайт цифр 0..9 + пусто (кадр 11)
    def make_dig_spr(col):
        ids = []
        for d in range(10):
            cid = alloc()
            tags.extend(define_shape3(cid, digit_5x7_rects(d, 1, col)))
            ids.append(cid)
        ids.append(None)
        sid = alloc()
        tags.extend(define_sprite(sid, ids))
        return sid

    d_ice = make_dig_spr(ice)
    d_mint = make_dig_spr(mint)
    d_amb = make_dig_spr(amber)

    # Спрайт знака: кадр 1 = '+', кадр 2 = '-', кадр 3 = 'N' (NaN/undef)
    s_plus = alloc()
    tags += define_shape3(s_plus, [("rect", 2, 1, 1, 5, mint), ("rect", 0, 3, 2, 1, mint), ("rect", 3, 3, 2, 1, mint)])
    s_minus = alloc()
    tags += define_shape3(s_minus, [("rect", 0, 3, 5, 1, amber)])
    s_nan = alloc()
    tags += define_shape3(s_nan, text_rects("N", 0, 0, 1, red, gap=0))
    sgn_spr = alloc()
    tags += define_sprite(sgn_spr, [s_plus, s_minus, s_nan])

    # Спрайт источника времени: кадр 1 = 'F' (fscommand2), кадр 2 = 'D' (Date)
    f_sh = alloc(); tags += define_shape3(f_sh, text_rects("F", 0, 0, 1, mint, gap=0))
    d_sh = alloc(); tags += define_shape3(d_sh, text_rects("D", 0, 0, 1, amber, gap=0))
    tsrc_spr = alloc(); tags += define_sprite(tsrc_spr, [f_sh, d_sh])

    # Мини-стрелка для теста _rotation (центр (0, 0))
    rot_sh = alloc(); tags += define_shape3(rot_sh, [("rect", -1, -7, 2, 8, mint)])
    rot_spr = alloc(); tags += define_sprite(rot_spr, [rot_sh])

    # Размещение
    depth = [1]
    def place(cid, x, y, name=None):
        tags.extend(place_object2(depth[0], char_id=cid, tx=x, ty=y, name=name))
        depth[0] += 1

    for cid in static_ids:
        place(cid, 0, 0)

    # Строка 1 (y=4): T:NNN
    place(d_amb, 96, 4, "t1"); place(d_amb, 102, 4, "t2"); place(d_amb, 108, 4, "t3")

    # Строка 2 (y=20): CLK F/D HH:MM:SS
    place(tsrc_spr, 26, 20, "tsrc")
    place(d_ice, 38, 20, "h1"); place(d_ice, 44, 20, "h2")
    place(d_ice, 58, 20, "m1"); place(d_ice, 64, 20, "m2")
    place(d_mint, 76, 20, "s1"); place(d_mint, 82, 20, "s2")

    # Строка 3 (y=34): BL sNNN  BM sNNN
    place(sgn_spr, 18, 34, "bls"); place(d_mint, 24, 34, "bl1"); place(d_mint, 30, 34, "bl2"); place(d_mint, 36, 34, "bl3")
    place(sgn_spr, 80, 34, "bms"); place(d_ice, 86, 34, "bm1"); place(d_ice, 92, 34, "bm2"); place(d_ice, 98, 34, "bm3")

    # Строка 4 (y=48): PC sNNN%  PS sNNN
    place(sgn_spr, 18, 48, "pcs"); place(d_mint, 24, 48, "pc1"); place(d_mint, 30, 48, "pc2"); place(d_mint, 36, 48, "pc3")
    place(sgn_spr, 80, 48, "pss"); place(d_amb, 86, 48, "ps1"); place(d_amb, 92, 48, "ps2"); place(d_amb, 98, 48, "ps3")

    # Строка 5 (y=62): SL sNNN  SM sNNN
    place(sgn_spr, 18, 62, "sls"); place(d_mint, 24, 62, "sl1"); place(d_mint, 30, 62, "sl2"); place(d_mint, 36, 62, "sl3")
    place(sgn_spr, 80, 62, "sms"); place(d_ice, 86, 62, "sm1"); place(d_ice, 92, 62, "sm2"); place(d_ice, 98, 62, "sm3")

    # Строка 6 (y=76): MF NNNN  MT NNNN
    place(d_ice, 18, 76, "mf1"); place(d_ice, 24, 76, "mf2"); place(d_ice, 30, 76, "mf3"); place(d_ice, 36, 76, "mf4")
    place(d_ice, 80, 76, "mt1"); place(d_ice, 86, 76, "mt2"); place(d_ice, 92, 76, "mt3"); place(d_ice, 98, 76, "mt4")

    # Строка 7 (y=94): EQ 1/0 + ROT мини-стрелка
    place(d_mint, 20, 94, "eqd")
    place(rot_spr, 74, 98, "rhand")

    def make_act(init_tick=False, loop_to=None):
        a = Asm()
        # 1. Счётчик кадров tick = (tick + 1) % 1000
        if init_tick:
            a.set_var_expr("tick", lambda: a.push_int(1))
        else:
            def inc_t():
                a.get_var("tick"); a.push_int(1); a.op(0x47); a.push_int(1000); a.op(0x3F); a.op(0x18)
            a.set_var_expr("tick", inc_t)
        def t_h():
            a.get_var("tick"); a.push_int(100); a.op(0x0D); a.op(0x18)
        a.set_var_expr("_th", t_h)
        def t_r():
            a.get_var("tick"); a.get_var("_th"); a.push_int(100); a.op(0x0C); a.op(0x0B); a.op(0x18)
        a.set_var_expr("_tr", t_r)
        emit_set_digit(a, "t1", lambda: a.get_var("_th"))
        emit_set_two_digits(a, "t2", "t3", "_tr")

        # 2. Время: fscommand2 vs Date() + индикатор F/D
        a.set_var_expr("hh", lambda: emit_fsc2_n(a, "GetTimeHours", 1))
        a.get_var("hh"); a.push_int(0); a.op(0x48); a.jump_if("use_date")
        a.get_var("hh"); a.push_int(24); a.op(0x48); a.jump_if_not("use_date")
        a.call_method("tsrc", "gotoAndStop", [lambda: a.push_int(1)]); a.op(0x17)
        a.set_var_expr("mm", lambda: emit_fsc2_n(a, "GetTimeMinutes", 1))
        a.set_var_expr("ss", lambda: emit_fsc2_n(a, "GetTimeSeconds", 1))
        a.jump("time_ok")
        a.label("use_date")
        a.call_method("tsrc", "gotoAndStop", [lambda: a.push_int(2)]); a.op(0x17)
        a.set_var_expr("_d", lambda: a.new_object("Date"))
        a.set_var_expr("hh", lambda: a.call_method("_d", "getHours", []))
        a.set_var_expr("mm", lambda: a.call_method("_d", "getMinutes", []))
        a.set_var_expr("ss", lambda: a.call_method("_d", "getSeconds", []))
        a.label("time_ok")
        emit_set_two_digits(a, "h1", "h2", "hh")
        emit_set_two_digits(a, "m1", "m2", "mm")
        emit_set_two_digits(a, "s1", "s2", "ss")

        # 3. Батарея (numArgs=1): сырые bl, bm, pct, ps
        a.set_var_expr("bl", lambda: emit_fsc2_n(a, "GetBatteryLevel", 1))
        a.set_var_expr("bm", lambda: emit_fsc2_n(a, "GetMaxBatteryLevel", 1))
        emit_show_signed3(a, "bls", "bl1", "bl2", "bl3", "bl", "bl")
        emit_show_signed3(a, "bms", "bm1", "bm2", "bm3", "bm", "bm")

        # pct = (bm > 0 && bl >= 0) ? int(bl*100/bm) : -1
        a.push_int(0); a.get_var("bm"); a.op(0x48); a.jump_if_not("pc_na")
        a.get_var("bl"); a.push_int(0); a.op(0x48); a.jump_if("pc_na")
        a.get_var("bl"); a.push_int(10000); a.op(0x48); a.jump_if_not("pc_na")
        def calc_pc():
            a.get_var("bl"); a.push_int(100); a.op(0x0C); a.get_var("bm"); a.op(0x0D); a.op(0x18)
        a.set_var_expr("pct", calc_pc)
        a.jump("pc_sh")
        a.label("pc_na")
        a.set_var_expr("pct", lambda: a.push_int(-1))
        a.label("pc_sh")
        emit_show_signed3(a, "pcs", "pc1", "pc2", "pc3", "pct", "pc")

        a.set_var_expr("ps", lambda: emit_fsc2_n(a, "GetPowerSource", 1))
        emit_show_signed3(a, "pss", "ps1", "ps2", "ps3", "ps", "ps")

        # 4. Сигнал (numArgs=1): сырые sl, sm
        a.set_var_expr("sl", lambda: emit_fsc2_n(a, "GetSignalLevel", 1))
        a.set_var_expr("sm", lambda: emit_fsc2_n(a, "GetMaxSignalLevel", 1))
        emit_show_signed3(a, "sls", "sl1", "sl2", "sl3", "sl", "sl")
        emit_show_signed3(a, "sms", "sm1", "sm2", "sm3", "sm", "sm")

        # 5. Память Flash (numArgs=1): mf, mt
        a.set_var_expr("mf", lambda: emit_fsc2_n(a, "GetFreePlayerMemory", 1))
        a.set_var_expr("mt", lambda: emit_fsc2_n(a, "GetTotalPlayerMemory", 1))
        emit_show_u4(a, "mf1", "mf2", "mf3", "mf4", "mf", "mf")
        emit_show_u4(a, "mt1", "mt2", "mt3", "mt4", "mt", "mt")

        # 6. Тест ActionEquals2 (0x49): (42 == 42) && !(42 == undefined) -> '1', иначе '0'
        a.push_int(42); a.push_int(42); a.op(0x49); a.jump_if_not("eq_fail")
        a.push_int(42); a.get_var("_never_set"); a.op(0x49); a.jump_if("eq_fail")
        emit_set_digit(a, "eqd", lambda: a.push_int(1))
        a.jump("eq_ok")
        a.label("eq_fail")
        emit_set_digit(a, "eqd", lambda: a.push_int(0))
        a.label("eq_ok")

        # 8. Тест _rotation: вращаем мини-стрелку на (tick * 30) % 360
        def calc_rot():
            a.get_var("tick"); a.push_int(30); a.op(0x0C); a.push_int(360); a.op(0x3F)
        a.set_prop("rhand", "_rotation", calc_rot)

        if loop_to is not None:
            a.goto_frame(loop_to)
            a.op(0x06)
        return a.finish()

    # Кадр 1: только инициализация tick = 0 (чтобы не дублировать DoAction 3 раза!)
    a0 = Asm()
    a0.set_var_expr("tick", lambda: a0.push_int(0))
    tags += swf_tag(12, a0.finish())
    tags += show_frame()

    # Кадр 2: единственная копия DoAction диагностики
    tags += swf_tag(12, make_act(init_tick=False, loop_to=None))
    tags += show_frame()

    # Кадр 3: короткий переход обратно на Кадр 2 (индекс 1)
    a2 = Asm()
    a2.goto_frame(1)
    a2.op(0x06)
    tags += swf_tag(12, a2.finish())
    tags += show_frame()
    tags += end_tag()

    sz = write_swf(out_path, 2.0, 3, tags)
    print(f"Wrote {out_path} ({sz} bytes, 2.0 FPS RGB565 SwfDiag3109)")

    if preview_path:
        try:
            from PIL import Image, ImageDraw
        except ImportError:
            return
        im = Image.new("RGB", (W, H), bg_col[:3])
        dr = ImageDraw.Draw(im)
        for grp in static_groups:
            for it in grp:
                _, x, y, w, h, col = it
                dr.rectangle([x, y, x + w - 1, y + h - 1], fill=col[:3])
        im.resize((W * 3, H * 3), Image.NEAREST).save(preview_path)


if __name__ == "__main__":
    dist = r".\dist"
    build_swf_diag(
        os.path.join(dist, "SwfDiag3109.swf"),
        r"previews/swf_diag_preview.png",
    )
