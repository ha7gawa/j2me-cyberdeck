package games.racecore;

import java.util.Hashtable;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Всё, что поверх 3D, рисуется прямо в массив кадра (drawString на телефоне стоит ~1.6 мс за
 * строку): цифры - своим шрифтом 5x7 (время, скорость, обороты, отсчёт), надписи - один раз
 * рисуются шрифтом телефона в картинку, превращаются в битовую маску и дальше только копируются.
 * В кадре - ни одного new: ключ кэша - сама строка (без склейки), маска и обводка хранятся вместе.
 * Надписи заезда стоит заготовить заранее (warm), чтобы drawString не случился посреди гонки.
 */
public final class Hud {
    public static final int W = Gfx.W, H = Gfx.H;

    /** Цифры и знаки 5x7: по 7 строк на знак, бит 4 - левый столбец. */
    private static final String GL = "0123456789:.+-/";
    private static final int[] FONT = {
        14, 17, 19, 21, 25, 17, 14,   // 0
        4, 12, 4, 4, 4, 4, 14,        // 1
        14, 17, 1, 2, 4, 8, 31,       // 2
        31, 2, 4, 2, 1, 17, 14,       // 3
        2, 6, 10, 18, 31, 2, 2,       // 4
        31, 16, 30, 1, 1, 17, 14,     // 5
        6, 8, 16, 30, 17, 17, 14,     // 6
        31, 1, 2, 4, 8, 8, 8,         // 7
        14, 17, 17, 14, 17, 17, 14,   // 8
        14, 17, 17, 15, 1, 2, 12,     // 9
        0, 24, 24, 0, 24, 24, 0,      // :
        0, 0, 0, 0, 0, 24, 24,        // .
        0, 4, 4, 31, 4, 4, 0,         // +
        0, 0, 0, 31, 0, 0, 0,         // -
        1, 2, 2, 4, 8, 8, 16,         // /
    };
    /** Ширина знака (у двоеточия и точки - 2). */
    private static int gw(int g) {
        return g == 10 || g == 11 ? 2 : 5;
    }

    final int[] fb;
    /** Кэш надписей по виду шрифта: строка -> {маска, обводка}. */
    private final Hashtable[] cache = {new Hashtable(), new Hashtable(), new Hashtable()};
    private final Font small, bold, big;

    public Hud(int[] fb) {
        this.fb = fb;
        small = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        bold = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        big = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_LARGE);
    }

    // ================= цифры =================

    private final char[] buf = new char[16];
    private int bn;

    /** Ширина строки цифр в пикселях при масштабе sc. */
    public static int width(char[] s, int n, int sc) {
        int w = 0;
        for (int i = 0; i < n; i++) {
            w += (gw(GL.indexOf(s[i])) + 1) * sc;
        }
        return w - sc;
    }

    /** Нарисовать строку из GL с тенью (тень - тёмная копия на 1 пиксель правее и ниже). */
    /**
     * Маски знаков по масштабам: [масштаб][знак * 2 + обводка] -> строки битов (старший - левый
     * столбец). Обводка - знак, раздутый на 1 пиксель во все стороны (и по диагонали вниз-вправо):
     * надпись с обводкой рисуется в два прохода. Считаются при первом использовании масштаба.
     */
    private final int[][][] masks = new int[5][][];

    private int[] mask(int g, int sc, boolean outline) {
        int[][] m = masks[sc];
        if (m == null) {
            int ng = FONT.length / 7;
            m = new int[ng * 2][];
            for (int k = 0; k < ng; k++) {
                int w0 = gw(k), sh = k == 10 || k == 11 ? 3 : 0;
                int w = w0 * sc, h = 7 * sc;
                int[] base = new int[h];
                for (int r = 0; r < h; r++) {
                    int src = FONT[k * 7 + r / sc] >> sh;
                    int bits = 0;
                    for (int c = 0; c < w0; c++) {
                        if ((src & (1 << (w0 - 1 - c))) != 0) {
                            for (int d = 0; d < sc; d++) {
                                bits |= 1 << (w - 1 - (c * sc + d));
                            }
                        }
                    }
                    base[r] = bits;
                }
                int[] o = new int[h + 2];
                for (int r = 0; r < h; r++) {
                    int b = base[r] << 1;              // в середину маски шириной w+2
                    o[r] |= b;                         // строка выше
                    o[r + 1] |= b | b << 1 | b >> 1;   // своя: влево и вправо
                    o[r + 2] |= b | b >> 1;            // ниже и вниз-вправо
                }
                m[k * 2] = base;
                m[k * 2 + 1] = o;
            }
            masks[sc] = m;
        }
        return m[g * 2 + (outline ? 1 : 0)];
    }

    public void digits(char[] s, int n, int x, int y, int sc, int col) {
        // тёмная обводка со всех сторон - читается и на снегу, и на небе
        glyphs(s, n, x - 1, y - 1, sc, 0x101010, true);
        glyphs(s, n, x, y, sc, col, false);
    }

    private void glyphs(char[] s, int n, int x, int y, int sc, int col, boolean outline) {
        int[] f = fb;
        for (int i = 0; i < n; i++) {
            int g = GL.indexOf(s[i]);
            if (g < 0) {
                x += 4 * sc;
                continue;
            }
            int w0 = gw(g);
            int w = w0 * sc + (outline ? 2 : 0);
            int[] rows = mask(g, sc, outline);
            for (int r = 0; r < rows.length; r++) {
                int bits = rows[r];
                int yy = y + r;
                if (bits == 0 || yy < 0 || yy >= H) {
                    continue;
                }
                int o = yy * W;
                for (int c = 0; c < w; c++) {
                    if ((bits & (1 << (w - 1 - c))) != 0) {
                        int xx = x + c;
                        if (xx >= 0 && xx < W) {
                            f[o + xx] = col;
                        }
                    }
                }
            }
            x += (w0 + 1) * sc;
        }
    }

    /** Время из шагов физики (1/50 с) в buf: «м:сс.сс»; со знаком, если signed. */
    public int time(int steps, boolean signed) {
        bn = 0;
        if (signed) {
            buf[bn++] = steps < 0 ? '-' : '+';
        }
        int cs = Math.abs(steps) * 2;
        int m = cs / 6000;
        int sec = (cs / 100) % 60;
        int c = cs % 100;
        if (m > 0 || !signed) {
            if (m >= 10) {
                buf[bn++] = (char) ('0' + m / 10 % 10);
            }
            buf[bn++] = (char) ('0' + m % 10);
            buf[bn++] = ':';
            buf[bn++] = (char) ('0' + sec / 10);
        } else if (sec >= 10) {
            buf[bn++] = (char) ('0' + sec / 10);
        }
        buf[bn++] = (char) ('0' + sec % 10);
        buf[bn++] = '.';
        buf[bn++] = (char) ('0' + c / 10);
        buf[bn++] = (char) ('0' + c % 10);
        return bn;
    }

    public int number(int v) {
        bn = 0;
        if (v < 0) {
            buf[bn++] = '-';
            v = -v;
        }
        int d = 1;
        while (d * 10 <= v) {
            d *= 10;
        }
        for (; d > 0; d /= 10) {
            buf[bn++] = (char) ('0' + v / d % 10);
        }
        return bn;
    }

    /** Время шагов в точке (x, y); right - выровнять по правому краю x. Возвращает ширину. */
    public int drawTime(int steps, boolean signed, int x, int y, int sc, int col, boolean right) {
        int n = time(steps, signed);
        int w = width(buf, n, sc);
        digits(buf, n, right ? x - w : x, y, sc, col);
        return w;
    }

    /** Секунды с сотыми («0.68») из шагов. */
    public int drawSeconds(int steps, int x, int y, int sc, int col, boolean right) {
        int cs = steps * 2;
        bn = 0;
        int s = cs / 100;
        if (s >= 10) {
            buf[bn++] = (char) ('0' + s / 10 % 10);
        }
        buf[bn++] = (char) ('0' + s % 10);
        buf[bn++] = '.';
        buf[bn++] = (char) ('0' + cs / 10 % 10);
        buf[bn++] = (char) ('0' + cs % 10);
        int w = width(buf, bn, sc);
        digits(buf, bn, right ? x - w : x, y, sc, col);
        return w;
    }

    public int drawNumber(int v, int x, int y, int sc, int col, boolean right) {
        int n = number(v);
        int w = width(buf, n, sc);
        digits(buf, n, right ? x - w : x, y, sc, col);
        return w;
    }

    /** Строка времени текстом (для надписей меню): «1:05.42» или «—». */
    public static String timeText(int steps) {
        if (steps <= 0) {
            return "-:--.--";
        }
        int cs = steps * 2;
        int m = cs / 6000, s = (cs / 100) % 60, c = cs % 100;
        return m + ":" + (s < 10 ? "0" : "") + s + "." + (c < 10 ? "0" : "") + c;
    }

    // ================= надписи =================

    public static final int SMALL = 0, BOLD = 1, BIG = 2;

    /** Сколько раз надпись рисовалась шрифтом телефона (для тестов: в заезде должно быть 0). */
    public int drawn;

    /**
     * Маска надписи и её обводка: {[ширина, высота, слов в строке, биты...], обводка}. Рисуется один
     * раз шрифтом телефона белым по чёрному в картинку, пиксели ярче половины - в биты.
     */
    private int[][] label(String s, int kind) {
        Hashtable c = cache[kind];
        int[][] mo = (int[][]) c.get(s);
        if (mo != null) {
            return mo;
        }
        if (c.size() > 80) {
            c.clear();
        }
        drawn++;
        Font f = kind == BIG ? big : kind == BOLD ? bold : small;
        int w = Math.max(1, f.stringWidth(s)), h = f.getHeight();
        Image im = Image.createImage(w, h);
        Graphics g = im.getGraphics();
        g.setColor(0);
        g.fillRect(0, 0, w, h);
        g.setColor(0xFFFFFF);
        g.setFont(f);
        g.drawString(s, 0, 0, Graphics.TOP | Graphics.LEFT);
        int[] rgb = new int[w];
        int words = (w + 31) >> 5;
        int[] m = new int[3 + words * h];
        m[0] = w;
        m[1] = h;
        m[2] = words;
        for (int y = 0; y < h; y++) {
            im.getRGB(rgb, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                if (((rgb[x] >> 8) & 0xFF) > 0x80) {
                    m[3 + y * words + (x >> 5)] |= 1 << (x & 31);
                }
            }
        }
        mo = new int[][] {m, outline(m)};
        c.put(s, mo);
        return mo;
    }

    /** Заготовить надпись заранее (до заезда): в заезде она только копируется. */
    public void warm(String s, int kind) {
        label(s, kind);
    }

    /** Нарисовать надпись цветом col с тёмной тенью; align: 0 - слева от x, 1 - по центру, 2 - справа. */
    public int text(String s, int kind, int x, int y, int col, int align) {
        int[][] mo = label(s, kind);
        int[] m = mo[0];
        int w = m[0];
        if (align == 1) {
            x -= w / 2;
        } else if (align == 2) {
            x -= w;
        }
        blit(mo[1], x - 1, y - 1, 0x101010);
        blit(m, x, y, col);
        return w;
    }

    /** Обводка надписи (маска шире и выше на 2): своя маска, сдвинутая во все стороны. */
    private static int[] outline(int[] m) {
        int w = m[0] + 2, h = m[1] + 2, words = (w + 31) >> 5;
        int[] o = new int[3 + words * h];
        o[0] = w;
        o[1] = h;
        o[2] = words;
        int mw = m[2];
        for (int y = 0; y < m[1]; y++) {
            for (int x = 0; x < m[0]; x++) {
                if ((m[3 + y * mw + (x >> 5)] & (1 << (x & 31))) != 0) {
                    // точка (x+1, y+1) маски обводки и её соседи
                    for (int k = 0; k < 6; k++) {
                        int xx = x + 1 + ODX[k], yy = y + 1 + ODY[k];
                        o[3 + yy * words + (xx >> 5)] |= 1 << (xx & 31);
                    }
                }
            }
        }
        return o;
    }

    private static final int[] ODX = {0, 1, -1, 0, 0, 1}, ODY = {0, 0, 0, 1, -1, 1};

    private void blit(int[] m, int x0, int y0, int col) {
        int w = m[0], h = m[1], words = m[2];
        int[] f = fb;
        for (int y = 0; y < h; y++) {
            int yy = y0 + y;
            if (yy < 0 || yy >= H) {
                continue;
            }
            int o = yy * W;
            int base = 3 + y * words;
            for (int x = 0; x < w; x++) {
                if ((m[base + (x >> 5)] & (1 << (x & 31))) != 0) {
                    int xx = x0 + x;
                    if (xx >= 0 && xx < W) {
                        f[o + xx] = col;
                    }
                }
            }
        }
    }

    public int textWidth(String s, int kind) {
        return label(s, kind)[0][0];
    }

    public int lineH(int kind) {
        return (kind == BIG ? big : kind == BOLD ? bold : small).getHeight();
    }

    // ================= прямоугольники =================

    public void fill(int x0, int y0, int w, int h, int c) {
        int[] f = fb;
        for (int y = Math.max(0, y0); y < Math.min(H, y0 + h); y++) {
            int o = y * W;
            for (int x = Math.max(0, x0); x < Math.min(W, x0 + w); x++) {
                f[o + x] = c;
            }
        }
    }

    /** Затемнить (цвет пополам) - подложка под надписи. */
    public void shade(int x0, int y0, int w, int h) {
        int[] f = fb;
        for (int y = Math.max(0, y0); y < Math.min(H, y0 + h); y++) {
            int o = y * W;
            for (int x = Math.max(0, x0); x < Math.min(W, x0 + w); x++) {
                f[o + x] = (f[o + x] >> 1) & 0x7F7F7F;
            }
        }
    }

    /** Треугольник-стрелка подсказки штурмана: dir -1 влево, 1 вправо. */
    public void arrow(int cx, int cy, int dir, int col) {
        int[] f = fb;
        for (int k = 0; k < 6; k++) {
            int x = cx + dir * (k - 3);
            for (int y = cy - (5 - k); y <= cy + (5 - k); y++) {
                if (x >= 0 && x < W && y >= 0 && y < H) {
                    f[y * W + x] = col;
                }
            }
        }
        for (int y = cy - 1; y <= cy + 1; y++) {
            for (int x = cx - 7 * dir; dir > 0 ? x <= cx - 3 : x >= cx + 3; x += dir) {
                if (x >= 0 && x < W && y >= 0 && y < H) {
                    f[y * W + x] = col;
                }
            }
        }
    }
}
