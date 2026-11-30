package games.factory;

import javax.microedition.lcdui.Image;

import games.Crc;

/**
 * Картинки изометрического вида «Цеха» (проекция 2:1): клетка - ромб 24x12, здание - коробка
 * с высотой. Всё рисуется своими функциями в массивы int, без lcdui, поэтому пиксели на ПК и на
 * телефоне одинаковые - по ним считается отпечаток для самопроверки.
 *
 * Верх коробки - обычная картинка 12x12 «вид сверху» (выходом вверх), перенесённая на ромб:
 * пиксель ромба (px, py) берёт тексель u = (2px + 4py - 21) / 4, v = (4py - 2px + 25) / 4
 * (целое деление вниз). Центры пикселей никогда не попадают на границу ромба, поэтому соседние
 * ромбы со сдвигом (12, 6) ложатся встык без щелей и наложений. Ось u на экране идёт вправо-вниз,
 * ось v - влево-вниз; «вверх» картинки сверху (-v) смотрит вправо-вверх.
 * Стены - под нижними рёбрами верха: левая смотрит в +v, правая в +u, левая светлее.
 */
final class IsoArt {
    static final int TW = 24, TH = 12, T = 12;
    /** Высота коробки в пикселях по типу здания World.B_*. */
    static final int[] HB = {0, 2, 9, 12, 7, 10, 5, 2, 16, 11, 4, 8, 13, 6};
    /** Высота скалы: два вида. */
    static final int[] HR = {6, 10};
    static final int HMAX = 16;

    /** Местность 0..6 по World.T_*, 7 - второй вид земли. */
    static Image[] ground;
    static Image[] rock;
    /** Направление на экране * 2 + кадр. */
    static Image[] belt, drill, furnace, asm;
    static Image[] chest;
    static Image split, cross;
    static Image[] gen, solar, ctrl;
    static Image batt, pole;
    /** Четверти Базы: qv * 2 + qu (по повёрнутым осям). */
    static Image[] hub;
    /** Земляной срез у переднего края карты: под левым и под правым нижним ребром ромба. */
    static Image edgeL, edgeR;
    static final int EDGE = 8;

    private static boolean ready;
    // приёмник картинок: картинки или отпечаток
    private static boolean sink;
    private static int crc, count;

    private IsoArt() {
    }

    static synchronized void init() {
        if (ready) {
            return;
        }
        sink = false;
        buildAll();
        ready = true;
    }

    /** Отпечаток всех изометрических картинок (CRC пикселей ARGB). Image не создаются. */
    static synchronized String fingerprint() {
        sink = true;
        crc = 0xFFFFFFFF;
        count = 0;
        buildAll();
        sink = false;
        return Crc.text(crc, count * 4);
    }

    private static Image out(int[] p, int h) {
        if (sink) {
            crc = Crc.ints(crc, p, 0, p.length);
            count += p.length;
            return null;
        }
        return Image.createRGBImage(p, TW, h, true);
    }

    private static void buildAll() {
        Image[] gr = new Image[8];
        for (int t = 0; t < 8; t++) {
            gr[t] = out(box(0, 0, 0, 0, 0, terrainTex(t), T, 0, 0, MODE_TOP), TH);
        }
        Image[] rk = new Image[2];
        for (int k = 0; k < 2; k++) {
            rk[k] = out(box(ROCK, 0, 0, HR[k], 0, rockTex(k), T, 0, 0, MODE_ALL), TH + HR[k]);
        }
        Image[] bl = new Image[8], dr = new Image[8], fu = new Image[8], as = new Image[8], ch = new Image[4];
        for (int d = 0; d < 4; d++) {
            for (int f = 0; f < 2; f++) {
                bl[d * 2 + f] = make(World.B_BELT, d, f);
                dr[d * 2 + f] = make(World.B_DRILL, d, f);
                fu[d * 2 + f] = make(World.B_FURNACE, d, f);
                as[d * 2 + f] = make(World.B_ASM, d, f);
            }
            ch[d] = make(World.B_CHEST, d, 0);
        }
        Image sp = make(World.B_SPLIT, 0, 0);
        Image cr = make(World.B_CROSS, 0, 0);
        int[] roof = hubRoof();
        Image[] hb = new Image[4];
        for (int q = 0; q < 4; q++) {
            int h = HB[World.B_HUB];
            hb[q] = out(box(World.B_HUB, 0, 0, h, 0, roof, T * 2, (q & 1) * T, (q >> 1) * T, MODE_ALL), TH + h);
        }
        Image el = out(box(EDGE_T, 0, 0, EDGE, 0, null, T, 0, 0, MODE_LEFT), TH + EDGE);
        Image er = out(box(EDGE_T, 0, 0, EDGE, 0, null, T, 0, 0, MODE_RIGHT), TH + EDGE);
        if (!sink) {
            ground = gr;
            rock = rk;
            belt = bl;
            drill = dr;
            furnace = fu;
            asm = as;
            chest = ch;
            split = sp;
            cross = cr;
            hub = hb;
            edgeL = el;
            edgeR = er;
            // Новые здания энергосети и контроллера (после отпечатка прежних картинок)
            gen = new Image[2];
            solar = new Image[2];
            for (int f = 0; f < 2; f++) {
                gen[f] = make(World.B_GEN, 0, f);
                solar[f] = make(World.B_SOLAR, 0, f);
            }
            batt = make(World.B_BATT, 0, 0);
            pole = make(World.B_POLE, 0, 0);
            ctrl = new Image[8];
            for (int d = 0; d < 4; d++) {
                for (int f = 0; f < 2; f++) {
                    ctrl[d * 2 + f] = make(World.B_CTRL, d, f);
                }
            }
        }
    }

    /** Картинка здания: dd - направление выхода на экране (после поворота вида), f - кадр. */
    static Image building(int type, int dd, int f) {
        switch (type) {
            case World.B_BELT:
                return belt[dd * 2 + f];
            case World.B_DRILL:
                return drill[dd * 2 + f];
            case World.B_FURNACE:
                return furnace[dd * 2 + f];
            case World.B_ASM:
                return asm[dd * 2 + f];
            case World.B_CHEST:
                return chest[dd];
            case World.B_SPLIT:
                return split;
            case World.B_CROSS:
                return cross;
            case World.B_GEN:
                return gen[f & 1];
            case World.B_SOLAR:
                return solar[f & 1];
            case World.B_BATT:
                return batt;
            case World.B_POLE:
                return pole;
            case World.B_CTRL:
                return ctrl[dd * 2 + (f & 1)];
            default:
                return null;
        }
    }

    private static Image make(int type, int dd, int f) {
        int h = HB[type];
        int inset = type == World.B_BELT || type == World.B_CROSS ? 0 : 1;
        int[] top = rot(buildingTex(type, f), dd);
        return out(box(type, dd, f, h, inset, top, T, 0, 0, MODE_ALL), TH + h);
    }

    // ================= коробка =================

    static final int MODE_ALL = 0, MODE_TOP = 1, MODE_LEFT = 2, MODE_RIGHT = 3;
    private static final int ROCK = 20, EDGE_T = 21;
    /** Свет: левая стена и правая стена (из 256). */
    private static final int LIT_L = 218, LIT_R = 160;

    /**
     * Коробка высотой h: верх (ромб, сжатый на inset текселей с каждой стороны) в строках 0..11,
     * стены под его нижними рёбрами. Верх берёт текстуру tex[(v + ov) * stride + u + ou].
     */
    private static int[] box(int type, int dd, int f, int h, int inset, int[] tex, int stride, int ou, int ov,
                             int mode) {
        int[] p = new int[TW * (TH + h)];
        int[] yb = new int[TW], ub = new int[TW], vb = new int[TW];
        for (int x = 0; x < TW; x++) {
            yb[x] = -1;
        }
        int hi = T - inset;
        for (int py = 0; py < TH; py++) {
            for (int px = 0; px < TW; px++) {
                int u = (2 * px + 4 * py - 21) >> 2, v = (4 * py - 2 * px + 25) >> 2;
                if (u < inset || v < inset || u >= hi || v >= hi) {
                    continue;
                }
                if (mode == MODE_ALL || mode == MODE_TOP) {
                    int c = tex[(v + ov) * stride + u + ou];
                    p[py * TW + px] = 0xFF000000 | c;
                }
                yb[px] = py;
                ub[px] = u;
                vb[px] = v;
            }
        }
        if (h == 0 || mode == MODE_TOP) {
            return p;
        }
        int n = T - 2 * inset;
        for (int px = 0; px < TW; px++) {
            int y0 = yb[px];
            if (y0 < 0) {
                continue;
            }
            boolean left = vb[px] == hi - 1 && (ub[px] != hi - 1 || px < TW / 2);
            if (mode == MODE_LEFT && !left || mode == MODE_RIGHT && left) {
                continue;
            }
            int side = left ? 0 : 1;
            int t = left ? ub[px] - inset : hi - 1 - vb[px];
            boolean outSide = left ? dd == 2 : dd == 1;
            // передний край верха чуть светлее - коробка читается чётче
            if (mode == MODE_ALL && type != ROCK) {
                p[y0 * TW + px] = 0xFF000000 | shade(p[y0 * TW + px], 290);
            }
            for (int k = 0; k < h; k++) {
                int c = wall(type, side, t, k, h, n, outSide, f);
                int m = left ? LIT_L : LIT_R;
                if (k == h - 1 && h > 2) {
                    m = m * 3 / 4;          // тень у земли
                }
                p[(y0 + 1 + k) * TW + px] = 0xFF000000 | shade(c, m);
            }
        }
        return p;
    }

    /** Цвет стены (до освещения): side 0 - левая, 1 - правая; t - вдоль стены 0..n-1, k - сверху вниз. */
    private static int wall(int type, int side, int t, int k, int h, int n, boolean out, int f) {
        int mid = n / 2;
        switch (type) {
            case World.B_BELT:
            case World.B_CROSS:
                return k == 0 ? 0x767C86 : 0x2A2C30;
            case World.B_DRILL:
                if (out && t >= mid - 2 && t < mid + 2 && k >= h - 6 && k < h - 1) {
                    return k == h - 6 ? 0xF0E070 : 0x202226;
                }
                if (k == 2) {
                    return 0x7A5A14;
                }
                return (t & 3) == 1 && k > 2 ? 0xB8861E : 0xD09A28;
            case World.B_FURNACE:
                if (out && t >= mid - 3 && t < mid + 3 && k >= h - 7 && k < h - 1) {
                    if (f == 0) {
                        return 0x2A1410;
                    }
                    return k >= h - 3 ? 0xFFE060 : 0xFF8A20;
                }
                if (k % 3 == 2 || (t + (k / 3) * 3) % 6 == 0) {
                    return 0x5A2418;
                }
                return 0x9A4430;
            case World.B_CHEST:
                if (out && t >= mid - 1 && t < mid + 1 && k >= h - 4 && k < h - 1) {
                    return 0xF0E070;
                }
                if (t == 1 || t == n - 2) {
                    return 0x808080;
                }
                return k % 3 == 0 ? 0x6A4420 : 0x9A6630;
            case World.B_ASM:
                if (out && t >= mid - 2 && t < mid + 2 && k >= h - 5 && k < h - 1) {
                    return k == h - 5 ? 0xF0E070 : 0x202226;
                }
                if (k == 2 && (t == 1 || t == n - 2)) {
                    return f == 1 ? 0x70FF70 : 0x1A3A1A;
                }
                if (k == 0 || t == 0 || t == n - 1) {
                    return 0x5A82BC;
                }
                return 0x4A6EA2;
            case World.B_SPLIT:
                return k == 0 ? 0x9A84CA : 0x6A549A;
            case World.B_GEN:
                if (k >= h - 4 && t >= 2 && t < n - 2) {
                    return f == 1 ? 0xFFB030 : 0x2E1E16;
                }
                return k == 2 ? 0xC87430 : 0x525864;
            case World.B_SOLAR:
                return k == 0 ? 0x8090A4 : 0x3A4858;
            case World.B_BATT:
                if (k >= 2 && k <= h - 3 && t >= 2 && t < n - 2) {
                    return 0x30C860;
                }
                return 0x3A4C46;
            case World.B_POLE:
                return (t == mid || t == mid - 1) ? 0x6A727E : 0x3C424A;
            case World.B_CTRL:
                if (out && t >= mid - 1 && t <= mid && k >= h - 3) {
                    return 0xF0E070;
                }
                return k == 0 ? 0x489878 : 0x244C3C;
            case World.B_HUB:
                if (k >= h - 5 && k < h - 1 && (t == 3 || t == 4 || t == 8 || t == 9)) {
                    return 0x101216;
                }
                if (k == 0) {
                    return 0x7A8696;
                }
                if (k == 3 || k == 4) {
                    return 0xE8B830;  // жёлтая полоса - База видна издалека
                }
                return (t & 1) == 0 ? 0x5C6878 : 0x55606E;
            case ROCK: {
                int hsh = (t * 7 + k * 13 + side * 5) % 11;
                return hsh == 0 ? 0x45433D : hsh == 3 ? 0x7A766C : 0x605C54;
            }
            case EDGE_T:
                if (k == 0) {
                    return 0x6A5030;
                }
                return ((t + k) % 5 == 0) ? 0x4A3420 : 0x5A4026;
            default:
                return 0x808080;
        }
    }

    // ================= текстуры 12x12 «сверху» =================

    private static final int[] ORE_C = {0, 0x8C9CB8, 0xC8743A, 0x1C1C20, 0xA49C8C};
    private static final int[] ORE_L = {0, 0xD0DCEC, 0xF8B070, 0x5A5A66, 0xD4CCC0};

    private static int[] terrainTex(int t) {
        int[] p = new int[T * T];
        switch (t) {
            case World.T_ROCK:
                rect(p, 0x34362F, 0, 0, T, T);
                break;
            case World.T_WATER:
                rect(p, 0x24548E, 0, 0, T, T);
                line(p, 0x4C7EBC, 1, 3, 3, 2);
                line(p, 0x4C7EBC, 3, 2, 5, 3);
                line(p, 0x4C7EBC, 6, 8, 8, 7);
                line(p, 0x4C7EBC, 8, 7, 10, 8);
                break;
            case 0:
            case 7:
                rect(p, 0x3A5A2A, 0, 0, T, T);
                if (t == 0) {
                    dot(p, 0x4A6E36, 2, 3);
                    dot(p, 0x4A6E36, 8, 8);
                    dot(p, 0x2E4A22, 6, 1);
                    dot(p, 0x2E4A22, 3, 9);
                } else {
                    dot(p, 0x4A6E36, 9, 2);
                    dot(p, 0x4A6E36, 3, 6);
                    dot(p, 0x4A6E36, 4, 6);
                    dot(p, 0x2E4A22, 7, 10);
                }
                break;
            default: {
                rect(p, 0x4A4130, 0, 0, T, T);
                int c = ORE_C[t], l = ORE_L[t];
                rect(p, c, 1, 1, 4, 3);
                rect(p, c, 7, 2, 3, 3);
                rect(p, c, 2, 7, 3, 3);
                rect(p, c, 7, 7, 4, 4);
                dot(p, l, 1, 1);
                dot(p, l, 7, 2);
                dot(p, l, 2, 7);
                dot(p, l, 7, 7);
                dot(p, l, 8, 7);
                break;
            }
        }
        // еле заметная сетка по двум задним рёбрам: клетки легко считать
        for (int i = 0; i < T; i++) {
            p[i] = shade(p[i], 226);
            p[i * T] = shade(p[i * T], 226);
        }
        return p;
    }

    private static int[] rockTex(int k) {
        int[] p = new int[T * T];
        rect(p, 0x6A675E, 0, 0, T, T);
        rect(p, 0x8E8A80, k == 0 ? 2 : 5, k == 0 ? 2 : 1, 5, 3);
        rect(p, 0x7C786E, k == 0 ? 6 : 1, k == 0 ? 7 : 6, 4, 4);
        line(p, 0x45433D, 6, 5, 9, 8);
        line(p, 0x45433D, 3, 9, 5, 6);
        return p;
    }

    /** Верх здания «выходом вверх» (как в Art, только в массив). */
    private static int[] buildingTex(int type, int f) {
        int[] p = new int[T * T];
        switch (type) {
            case World.B_BELT: {
                rect(p, 0x34373C, 0, 0, T, T);
                rect(p, 0x767C86, 0, 0, 1, T);
                rect(p, 0x767C86, T - 1, 0, 1, T);
                rect(p, 0x26282C, 1, 0, 1, T);
                rect(p, 0x26282C, T - 2, 0, 1, T);
                // шевроны потолще: в изометрии тонкая линия превращается в чёрточку
                for (int y = f == 0 ? 3 : 0; y < T + 3; y += 6) {
                    line(p, 0x5C626C, 2, y + 3, 5, y);
                    line(p, 0x5C626C, 6, y, 9, y + 3);
                    line(p, 0xA8AEB8, 2, y + 2, 5, y - 1);
                    line(p, 0xA8AEB8, 6, y - 1, 9, y + 2);
                }
                break;
            }
            case World.B_DRILL:
                rect(p, 0x8A6418, 0, 0, T, T);
                rect(p, 0xD09A28, 2, 2, 8, 8);
                disc(p, 0x404040, 12, 12, 26);
                if (f == 0) {
                    line(p, 0xC8C8C8, 4, 6, 7, 6);
                    line(p, 0xC8C8C8, 6, 4, 6, 7);
                } else {
                    line(p, 0xC8C8C8, 4, 4, 7, 7);
                    line(p, 0xC8C8C8, 4, 7, 7, 4);
                }
                chute(p);
                break;
            case World.B_FURNACE:
                rect(p, 0x8A3A26, 0, 0, T, T);
                rect(p, 0x5A2418, 0, 4, T, 1);
                rect(p, 0x5A2418, 0, 8, T, 1);
                rect(p, 0x5A2418, 5, 1, 1, 3);
                rect(p, 0x5A2418, 2, 5, 1, 3);
                rect(p, 0x5A2418, 8, 5, 1, 3);
                rect(p, 0x5A2418, 5, 9, 1, 3);
                // труба
                rect(p, 0x1E0E0A, 7, 7, 4, 4);
                rect(p, f == 1 ? 0xFF8A20 : 0x3A1A12, 8, 8, 2, 2);
                chute(p);
                break;
            case World.B_CHEST:
                rect(p, 0x5A3A18, 0, 0, T, T);
                rect(p, 0x9A6630, 1, 1, T - 2, T - 2);
                rect(p, 0x6A4420, 1, 6, T - 2, 1);
                rect(p, 0x808080, 3, 1, 1, T - 2);
                rect(p, 0x808080, 8, 1, 1, T - 2);
                chute(p);
                break;
            case World.B_ASM:
                rect(p, 0x2E4A7A, 0, 0, T, T);
                rect(p, 0x4A6EA2, 1, 1, T - 2, T - 2);
                rect(p, 0x24344E, 3, 3, 6, 6);
                dot(p, f == 1 ? 0x70FF70 : 0x1A3A1A, 1, 10);
                dot(p, f == 1 ? 0x70FF70 : 0x1A3A1A, 10, 10);
                chute(p);
                break;
            case World.B_SPLIT:
                rect(p, 0x4A3A6A, 0, 0, T, T);
                rect(p, 0x7A64AA, 1, 1, T - 2, T - 2);
                rect(p, 0xF0E8FF, 5, 1, 2, 10);
                rect(p, 0xF0E8FF, 1, 5, 10, 2);
                rect(p, 0xF0E8FF, 4, 2, 4, 1);
                rect(p, 0xF0E8FF, 4, 9, 4, 1);
                rect(p, 0xF0E8FF, 2, 4, 1, 4);
                rect(p, 0xF0E8FF, 9, 4, 1, 4);
                rect(p, 0x3A2A5A, 5, 5, 2, 2);
                break;
            case World.B_CROSS:
                rect(p, 0x2A2D32, 0, 0, T, T);
                rect(p, 0x34373C, 3, 0, 6, T);
                rect(p, 0x34373C, 0, 3, T, 6);
                rect(p, 0x767C86, 2, 0, 1, 3);
                rect(p, 0x767C86, 9, 0, 1, 3);
                rect(p, 0x767C86, 2, 9, 1, 3);
                rect(p, 0x767C86, 9, 9, 1, 3);
                rect(p, 0x767C86, 0, 2, 3, 1);
                rect(p, 0x767C86, 0, 9, 3, 1);
                rect(p, 0x767C86, 9, 2, 3, 1);
                rect(p, 0x767C86, 9, 9, 3, 1);
                rect(p, 0x5C626C, 4, 4, 4, 4);
                break;
            case World.B_GEN:
                rect(p, 0x3A404A, 0, 0, T, T);
                rect(p, 0x5A606A, 1, 1, 10, 10);
                rect(p, 0xC87430, 2, 2, 8, 4);
                rect(p, f == 1 ? 0xFFE040 : 0x3A2418, 3, 7, 6, 3);
                break;
            case World.B_SOLAR:
                rect(p, 0x707A88, 0, 0, T, T);
                rect(p, f == 1 ? 0x2068C8 : 0x16386A, 1, 1, 10, 10);
                rect(p, f == 1 ? 0x78C0FF : 0x3A5880, 1, 5, 10, 1);
                rect(p, f == 1 ? 0x78C0FF : 0x3A5880, 5, 1, 1, 10);
                break;
            case World.B_BATT:
                rect(p, 0x283630, 0, 0, T, T);
                rect(p, 0x3C524C, 1, 1, 10, 10);
                rect(p, 0xE0C040, 2, 2, 3, 2);
                rect(p, 0x90A0B0, 7, 2, 3, 2);
                rect(p, 0x30C860, 2, 6, 8, 3);
                break;
            case World.B_POLE:
                rect(p, 0x3A404A, 4, 4, 4, 4);
                rect(p, 0x808A96, 2, 5, 8, 2);
                rect(p, 0xF8D848, 2, 5, 2, 2);
                rect(p, 0xF8D848, 8, 5, 2, 2);
                break;
            case World.B_CTRL:
                rect(p, 0x182A24, 0, 0, T, T);
                rect(p, 0x2A5E4A, 1, 1, 10, 10);
                rect(p, 0x101816, 3, 4, 6, 4);
                rect(p, f == 1 ? 0x40FF70 : 0xFF4840, 4, 5, 4, 2);
                chute(p);
                break;
            default:
                break;
        }
        return p;
    }

    /** Лоток выхода у верхнего края. */
    private static void chute(int[] p) {
        rect(p, 0x202226, 4, 0, 4, 2);
        rect(p, 0xF0E070, 4, 0, 4, 1);
    }

    /** Крыша Базы 24x24, симметричная при повороте на 90 градусов. */
    private static int[] hubRoof() {
        int s = T * 2;
        int[] p = new int[s * s];
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int ex = Math.min(x, s - 1 - x), ey = Math.min(y, s - 1 - y), e = Math.min(ex, ey);
                int c;
                if (e == 0) {
                    c = 0x1E2228;
                } else if (e < 3) {
                    c = 0x6A7686;
                } else if (e == 3) {
                    c = 0x3C4550;
                } else {
                    c = ((ex + ey) & 3) == 0 ? 0x4A5560 : 0x55606E;
                }
                p[y * s + x] = c;
            }
        }
        // приёмные окна со всех сторон
        for (int k = 0; k < 4; k++) {
            int a = k < 2 ? 4 : 16;
            int b = (k & 1) == 0 ? 0 : s - 2;
            rectS(p, s, 0x101216, a, b, 4, 2);
            rectS(p, s, 0x101216, b, a, 2, 4);
        }
        int c2 = s;  // центр в удвоенных координатах
        discS(p, s, 0x1E2228, c2, c2, 13 * 13);
        discS(p, s, 0xE8B830, c2, c2, 11 * 11);
        discS(p, s, 0xF8D860, c2 - 3, c2 - 3, 3 * 3);
        discS(p, s, 0x7A5A10, c2, c2, 4 * 4);
        return p;
    }

    // ================= рисование в массив =================

    private static void rect(int[] p, int c, int x, int y, int w, int h) {
        rectS(p, T, c, x, y, w, h);
    }

    private static void rectS(int[] p, int s, int c, int x, int y, int w, int h) {
        for (int j = Math.max(0, y); j < Math.min(s, y + h); j++) {
            for (int i = Math.max(0, x); i < Math.min(s, x + w); i++) {
                p[j * s + i] = c;
            }
        }
    }

    private static void dot(int[] p, int c, int x, int y) {
        if (x >= 0 && y >= 0 && x < T && y < T) {
            p[y * T + x] = c;
        }
    }

    /** Отрезок Брезенхэма. */
    private static void line(int[] p, int c, int x0, int y0, int x1, int y1) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        while (true) {
            dot(p, c, x0, y0);
            if (x0 == x1 && y0 == y1) {
                return;
            }
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                x0 += sx;
            }
            if (e2 <= dx) {
                err += dx;
                y0 += sy;
            }
        }
    }

    /** Круг: центр (cx2/2, cy2/2) в удвоенных координатах, r2 - квадрат удвоенного радиуса. */
    private static void disc(int[] p, int c, int cx2, int cy2, int r2) {
        discS(p, T, c, cx2, cy2, r2);
    }

    private static void discS(int[] p, int s, int c, int cx2, int cy2, int r2) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int dx = 2 * x + 1 - cx2, dy = 2 * y + 1 - cy2;
                if (dx * dx + dy * dy <= r2) {
                    p[y * s + x] = c;
                }
            }
        }
    }

    /** Поворот текстуры на 90 градусов по часовой n раз: верх становится правой стороной. */
    static int[] rot(int[] p, int n) {
        for (int k = 0; k < (n & 3); k++) {
            int[] q = new int[T * T];
            for (int y = 0; y < T; y++) {
                for (int x = 0; x < T; x++) {
                    q[x * T + (T - 1 - y)] = p[y * T + x];
                }
            }
            p = q;
        }
        return p;
    }

    /** Яркость цвета: m из 256 (больше 256 - светлее), с насыщением. */
    static int shade(int c, int m) {
        int r = ((c >> 16) & 0xFF) * m >> 8, g = ((c >> 8) & 0xFF) * m >> 8, b = (c & 0xFF) * m >> 8;
        return (r > 255 ? 255 : r) << 16 | (g > 255 ? 255 : g) << 8 | (b > 255 ? 255 : b);
    }
}
