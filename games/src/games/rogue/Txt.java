package games.rogue;

import java.util.Hashtable;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Весь текст «Подземелья» - через этот класс. drawString на телефоне стоит ~1,6 мс за строку,
 * поэтому каждая надпись рисуется шрифтом телефона один раз в картинку, превращается в битовую
 * маску и дальше только копируется в кадр (int[]). Числа строки состояния - своим шрифтом 3x5,
 * совсем без drawString. calls - сколько раз на самом деле вызван drawString (для самопроверки).
 */
final class Txt {
    static final int SMALL = 0, BOLD = 1, BIG = 2;
    /** Настоящих вызовов drawString с запуска. */
    static int calls;

    static Font small, bold, big;
    static int fh;
    private static final Hashtable[] CACHE = {new Hashtable(), new Hashtable(), new Hashtable()};

    private Txt() {
    }

    static void init() {
        if (small == null) {
            small = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
            bold = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
            big = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_LARGE);
            fh = small.getHeight();
        }
    }

    static Font font(int kind) {
        return kind == BIG ? big : kind == BOLD ? bold : small;
    }

    static int width(String s, int kind) {
        return font(kind).stringWidth(s);
    }

    /**
     * Маска надписи: [ширина, высота, слов в строке, биты...]. Рисуется один раз белым по
     * чёрному; точки ярче половины - в биты.
     */
    static int[] mask(String s, int kind) {
        Hashtable c = CACHE[kind];
        int[] m = (int[]) c.get(s);
        if (m != null) {
            return m;
        }
        if (c.size() > 100) {
            c.clear();
        }
        Font f = font(kind);
        int w = Math.max(1, f.stringWidth(s)), h = f.getHeight();
        Image im = Image.createImage(w, h);
        Graphics g = im.getGraphics();
        g.setColor(0);
        g.fillRect(0, 0, w, h);
        g.setColor(0xFFFFFF);
        g.setFont(f);
        g.drawString(s, 0, 0, Graphics.TOP | Graphics.LEFT);
        calls++;
        int[] rgb = new int[w];
        int words = (w + 31) >> 5;
        m = new int[3 + words * h];
        m[0] = w;
        m[1] = h;
        m[2] = words;
        for (int y = 0; y < h; y++) {
            im.getRGB(rgb, 0, w, 0, y, w, 1);
            int base = 3 + y * words;
            for (int x = 0; x < w; x++) {
                if (((rgb[x] >> 8) & 0xFF) > 0x80) {
                    m[base + (x >> 5)] |= 1 << (x & 31);
                }
            }
        }
        c.put(s, m);
        return m;
    }

    /**
     * Надпись в кадр fb (ширина W) в пределах строк clipY0..clipY1; align: 0 - x слева,
     * 1 - по центру, 2 - x справа. shadow >= 0 - цвет тени (на 1 точку правее и ниже).
     * Возвращает ширину.
     */
    static int draw(int[] fb, String s, int kind, int x, int y, int col, int align, int shadow) {
        int[] m = mask(s, kind);
        int w = m[0];
        if (align == 1) {
            x -= w >> 1;
        } else if (align == 2) {
            x -= w;
        }
        if (shadow >= 0) {
            blit(fb, m, x + 1, y + 1, shadow);
        }
        blit(fb, m, x, y, col);
        return w;
    }

    static void blit(int[] fb, int[] m, int x0, int y0, int col) {
        int w = m[0], h = m[1], words = m[2];
        int W = View.W, H = View.H;
        col |= 0xFF000000;
        for (int y = 0; y < h; y++) {
            int yy = y0 + y;
            if (yy < clipY0 || yy >= clipY1 || yy >= H) {
                continue;
            }
            int o = yy * W + x0;
            int base = 3 + y * words;
            int bits = 0;
            for (int x = 0; x < w; x++) {
                if ((x & 31) == 0) {
                    bits = m[base + (x >> 5)];
                    if (bits == 0) {
                        x += 31;
                        continue;
                    }
                }
                if ((bits & (1 << (x & 31))) != 0) {
                    int xx = x0 + x;
                    if (xx >= 0 && xx < W) {
                        fb[o + x] = col;
                    }
                }
            }
        }
    }

    /** Строки кадра, в которые можно писать (для панелей поверх карты). */
    static int clipY0, clipY1 = View.H;

    // ================= цифры 3x5 =================

    /** Знаки 0-9 и '/', '+', '-': 5 строк по 3 бита (бит 2 - левый столбец). */
    private static final int[] DIG = {
        7, 5, 5, 5, 7,   2, 6, 2, 2, 7,   7, 1, 7, 4, 7,   7, 1, 3, 1, 7,   5, 5, 7, 1, 1,
        7, 4, 7, 1, 7,   7, 4, 7, 5, 7,   7, 1, 1, 2, 2,   7, 5, 7, 5, 7,   7, 5, 7, 1, 7,
        1, 1, 2, 4, 4,   0, 2, 7, 2, 0,   0, 0, 7, 0, 0,
    };
    private static final char[] DBUF = new char[12];

    /** Ширина числа своим шрифтом при масштабе sc (знак 3 точки + 1 промежуток). */
    static int numWidth(int v, int sc) {
        int n = 1;
        if (v < 0) {
            n++;
            v = -v;
        }
        while (v >= 10) {
            v /= 10;
            n++;
        }
        return (n * 4 - 1) * sc;
    }

    /** Число своим шрифтом 3x5 (масштаб sc) с тёмной обводкой снизу-справа. Возвращает ширину. */
    static int num(int[] fb, int v, int x, int y, int sc, int col, int shadow) {
        int n = 0;
        boolean neg = v < 0;
        if (neg) {
            v = -v;
        }
        do {
            DBUF[n++] = (char) (v % 10);
            v /= 10;
        } while (v > 0);
        if (neg) {
            DBUF[n++] = 12;
        }
        int w = 0;
        for (int i = n - 1; i >= 0; i--) {
            w += glyph(fb, DBUF[i], x + w, y, sc, col, shadow) + sc;
        }
        return w - sc;
    }

    /** Один знак 3x5: 0-9, 10 '/', 11 '+', 12 '-'. */
    static int glyph(int[] fb, int g, int x, int y, int sc, int col, int shadow) {
        col |= 0xFF000000;
        int W = View.W;
        for (int pass = shadow >= 0 ? 0 : 1; pass < 2; pass++) {
            int c = pass == 0 ? shadow | 0xFF000000 : col, ox = pass == 0 ? 1 : 0;
            for (int r = 0; r < 5; r++) {
                int bits = DIG[g * 5 + r];
                for (int cc = 0; cc < 3; cc++) {
                    if ((bits & (4 >> cc)) == 0) {
                        continue;
                    }
                    for (int dy = 0; dy < sc; dy++) {
                        int yy = y + r * sc + dy + ox;
                        if (yy < clipY0 || yy >= clipY1) {
                            continue;
                        }
                        for (int dx = 0; dx < sc; dx++) {
                            int xx = x + cc * sc + dx + ox;
                            if (xx >= 0 && xx < W) {
                                fb[yy * W + xx] = c;
                            }
                        }
                    }
                }
            }
        }
        return 3 * sc;
    }
}
