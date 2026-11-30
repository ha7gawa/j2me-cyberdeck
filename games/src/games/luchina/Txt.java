package games.luchina;

import java.util.Hashtable;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Надписи прямо в массив кадра (drawString на телефоне ~1.6 мс за строку): цифры - своим шрифтом
 * 5x7, слова - один раз шрифтом телефона в картинку, оттуда в битовую маску; дальше только копия
 * маски. В бою - ни одного new и ни одного drawString (подписи заготовлены заранее, warm).
 * Устроено как надписи гоночного ядра (racecore.Hud), переписано под «Лучину».
 */
final class Txt {
    static final int W = Rend.W, H = Rend.H;
    static final int SMALL = 0, BOLD = 1, BIG = 2;

    final int[] fb;
    private final Hashtable[] cache = {new Hashtable(), new Hashtable(), new Hashtable()};
    private final Font[] fonts = new Font[3];
    /** Сколько раз надпись рисовалась шрифтом телефона (в бою должно стоять). */
    int drawn;

    Txt(int[] fb) {
        this.fb = fb;
        fonts[SMALL] = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        fonts[BOLD] = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        fonts[BIG] = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_LARGE);
    }

    // ================= цифры 5x7 =================

    private static final String GL = "0123456789/+-:";
    private static final int[] FONT = {
        14, 17, 19, 21, 25, 17, 14, 4, 12, 4, 4, 4, 4, 14, 14, 17, 1, 2, 4, 8, 31, 31, 2, 4, 2, 1, 17, 14,
        2, 6, 10, 18, 31, 2, 2, 31, 16, 30, 1, 1, 17, 14, 6, 8, 16, 30, 17, 17, 14, 31, 1, 2, 4, 8, 8, 8,
        14, 17, 17, 14, 17, 17, 14, 14, 17, 17, 15, 1, 2, 12, 1, 2, 2, 4, 8, 8, 16, 0, 4, 4, 31, 4, 4, 0,
        0, 0, 0, 31, 0, 0, 0, 0, 12, 12, 0, 12, 12, 0,
    };
    private final char[] nb = new char[12];

    /** Число цифрами 5x7 с тёмной обводкой; align: 0 - от x, 2 - до x. Возвращает ширину. */
    int num(int v, int x, int y, int col, int align) {
        int n = 0;
        if (v < 0) {
            nb[n++] = '-';
            v = -v;
        }
        int d = 1;
        while (d * 10 <= v) {
            d *= 10;
        }
        for (; d > 0; d /= 10) {
            nb[n++] = (char) ('0' + v / d % 10);
        }
        return chars(nb, n, x, y, col, align);
    }

    /** Строка из знаков GL (цифры, /, +, -, :). */
    int chars(char[] s, int n, int x, int y, int col, int align) {
        int w = n * 6 - 1;
        if (align == 2) {
            x -= w;
        } else if (align == 1) {
            x -= w / 2;
        }
        for (int pass = 0; pass < 2; pass++) {
            int xx = x;
            for (int i = 0; i < n; i++) {
                int g = GL.indexOf(s[i]);
                if (g >= 0) {
                    glyph(g, xx, y, pass == 0 ? 0x0A0806 : col, pass == 0);
                }
                xx += 6;
            }
        }
        return w;
    }

    /** Обводка знаков: 9 строк по 7 бит (знак, раздутый на пиксель во все стороны). */
    private static final int[] OUT = outlines();

    private static int[] outlines() {
        int n = FONT.length / 7;
        int[] o = new int[n * 9];
        for (int g = 0; g < n; g++) {
            for (int r = 0; r < 7; r++) {
                int b = FONT[g * 7 + r] << 1;
                int wide = b | b << 1 | b >> 1;
                o[g * 9 + r] |= wide;
                o[g * 9 + r + 1] |= wide;
                o[g * 9 + r + 2] |= wide;
            }
        }
        return o;
    }

    /** Знак g: строки битов (старший - левый столбец) шириной bw, высотой rows. */
    private void glyph(int g, int x, int y, int col, boolean outline) {
        int[] f = fb;
        int[] src = outline ? OUT : FONT;
        int rows = outline ? 9 : 7, bw = outline ? 7 : 5;
        int base = g * rows;
        if (outline) {
            x--;
            y--;
        }
        for (int r = 0; r < rows; r++) {
            int bits = src[base + r];
            int yy = y + r;
            if (bits == 0 || yy < 0 || yy >= H) {
                continue;
            }
            int o = yy * W;
            for (int c = 0; c < bw; c++) {
                int xx = x + c;
                if ((bits & (1 << (bw - 1 - c))) != 0 && xx >= 0 && xx < W) {
                    f[o + xx] = col;
                }
            }
        }
    }

    // ================= надписи =================

    /** Маска надписи и обводка: [ширина, высота, слов в строке, биты...]. */
    private int[][] label(String s, int kind) {
        Hashtable c = cache[kind];
        int[][] mo = (int[][]) c.get(s);
        if (mo != null) {
            return mo;
        }
        if (c.size() > 90) {
            c.clear();
        }
        drawn++;
        Font f = fonts[kind];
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

    /** Заготовить надпись заранее. */
    void warm(String s, int kind) {
        label(s, kind);
    }

    /** Надпись цветом col с тёмной обводкой; align: 0 - от x, 1 - по центру, 2 - до x. */
    int text(String s, int kind, int x, int y, int col, int align) {
        int[][] mo = label(s, kind);
        int[] m = mo[0];
        int w = m[0];
        if (align == 1) {
            x -= w / 2;
        } else if (align == 2) {
            x -= w;
        }
        blit(mo[1], x - 1, y - 1, 0x0A0806);
        blit(m, x, y, col);
        return w;
    }

    /** Надпись без обводки (на тёмной плашке). */
    int plain(String s, int kind, int x, int y, int col, int align) {
        int[] m = label(s, kind)[0];
        int w = m[0];
        if (align == 1) {
            x -= w / 2;
        } else if (align == 2) {
            x -= w;
        }
        blit(m, x, y, col);
        return w;
    }

    /** Ширина строки шрифтом телефона (без рисования). */
    int fontWidth(String s, int kind) {
        return fonts[kind].stringWidth(s);
    }

    int width(String s, int kind) {
        return label(s, kind)[0][0];
    }

    int lineH(int kind) {
        return fonts[kind].getHeight();
    }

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
                    for (int dy = 0; dy <= 2; dy++) {
                        for (int dx = 0; dx <= 2; dx++) {
                            int xx = x + dx, yy = y + dy;
                            o[3 + yy * words + (xx >> 5)] |= 1 << (xx & 31);
                        }
                    }
                }
            }
        }
        return o;
    }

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

    // ================= прямоугольники =================

    void fill(int x0, int y0, int w, int h, int c) {
        int[] f = fb;
        int xa = x0 < 0 ? 0 : x0, xb = x0 + w > W ? W : x0 + w;
        int ya = y0 < 0 ? 0 : y0, yb = y0 + h > H ? H : y0 + h;
        for (int y = ya; y < yb; y++) {
            int o = y * W;
            for (int x = xa; x < xb; x++) {
                f[o + x] = c;
            }
        }
    }

    /** Затемнить: каждый канал пополам (или на четверть). */
    void shade(int x0, int y0, int w, int h, boolean deep) {
        int[] f = fb;
        int xa = x0 < 0 ? 0 : x0, xb = x0 + w > W ? W : x0 + w;
        int ya = y0 < 0 ? 0 : y0, yb = y0 + h > H ? H : y0 + h;
        for (int y = ya; y < yb; y++) {
            int o = y * W;
            for (int x = xa; x < xb; x++) {
                int c = f[o + x];
                f[o + x] = deep ? (c >> 2) & 0x3F3F3F : (c >> 1) & 0x7F7F7F;
            }
        }
    }

    /** Рамка в 1 пиксель. */
    void frame(int x, int y, int w, int h, int c) {
        fill(x, y, w, 1, c);
        fill(x, y + h - 1, w, 1, c);
        fill(x, y, 1, h, c);
        fill(x + w - 1, y, 1, h, c);
    }
}
