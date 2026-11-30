package games.rpg;

import java.util.Hashtable;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Текст только через готовые картинки. drawString на телефоне стоит ~1,6 мс за строку, поэтому
 * каждая надпись рисуется шрифтом телефона один раз - белым по чёрному в изменяемую картинку,
 * пиксели ярче половины становятся непрозрачными пикселями нужного цвета (с тенью, если надо),
 * - и дальше в каждом кадре только drawImage. Числа собираются из картинок цифр, без строк.
 * Кэш - по «чернилам» (начертание + цвет), у каждых своя таблица строка -> картинка.
 * Когда картинок становится больше BUDGET пикселей, кэш очищается целиком.
 */
final class Txt {
    private Txt() {
    }

    /** Сколько раз на самом деле вызван drawString (для самопроверки скорости). */
    static int calls;
    static final int PLAIN = 0, BOLD = 1, BIG = 2, SHADOW = 4;
    /** Предел пикселей всех картинок кэша (~80 КБ с прозрачностью). */
    static final int BUDGET = 20000;
    static Font f, fb, fl;
    static int lh;

    private static final int INKS = 40;
    private static final int[] inkKey = new int[INKS];
    private static final Hashtable[] inkTab = new Hashtable[INKS];
    private static final Image[][] inkDig = new Image[INKS][];
    private static int inkN, px;
    private static final String[] DIG = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9"};
    private static final int[] nb = new int[12];

    static void init(Font plain, Font bold, Font big) {
        f = plain;
        fb = bold;
        fl = big;
        lh = f.getHeight();
    }

    static Font font(int style) {
        int s = style & 3;
        return s == BIG ? fl : s == BOLD ? fb : f;
    }

    static void clear() {
        for (int i = 0; i < inkN; i++) {
            inkTab[i] = null;
            inkDig[i] = null;
        }
        inkN = 0;
        px = 0;
    }

    private static int ink(int style, int color) {
        int key = (style << 24) | (color & 0xFFFFFF);
        for (int i = 0; i < inkN; i++) {
            if (inkKey[i] == key) {
                return i;
            }
        }
        if (inkN == INKS) {
            clear();
        }
        inkKey[inkN] = key;
        inkTab[inkN] = new Hashtable();
        return inkN++;
    }

    /** Картинка надписи (из кэша или нарисованная сейчас). */
    static Image image(String s, int style, int color) {
        int k = ink(style, color);
        Image im = (Image) inkTab[k].get(s);
        if (im != null) {
            return im;
        }
        im = render(s, style, color);
        int sz = im.getWidth() * im.getHeight();
        if (px + sz > BUDGET) {
            clear();
            k = ink(style, color);
        }
        px += sz;
        inkTab[k].put(s, im);
        return im;
    }

    private static Image render(String s, int style, int color) {
        Font fo = font(style);
        boolean sh = (style & SHADOW) != 0;
        int tw = Math.max(1, fo.stringWidth(s)), th = fo.getHeight();
        Image m = Image.createImage(tw, th);
        Graphics g = m.getGraphics();
        g.setColor(0);
        g.fillRect(0, 0, tw, th);
        g.setColor(0xFFFFFF);
        g.setFont(fo);
        g.drawString(s, 0, 0, Graphics.TOP | Graphics.LEFT);
        calls++;
        int[] src = new int[tw * th];
        m.getRGB(src, 0, tw, 0, 0, tw, th);
        int w = sh ? tw + 1 : tw, h = sh ? th + 1 : th;
        int[] out = new int[w * h];
        int col = 0xFF000000 | color, shc = 0xFF000000 | ((color >> 3) & 0x1F1F1F);
        if (sh) {
            for (int y = 0; y < th; y++) {
                for (int x = 0; x < tw; x++) {
                    if ((src[y * tw + x] & 0x8000) != 0) {
                        out[(y + 1) * w + x + 1] = shc;
                    }
                }
            }
        }
        for (int y = 0; y < th; y++) {
            for (int x = 0; x < tw; x++) {
                if ((src[y * tw + x] & 0x8000) != 0) {
                    out[y * w + x] = col;
                }
            }
        }
        return Image.createRGBImage(out, w, h, true);
    }

    /** Надпись; anchor - Graphics.LEFT/HCENTER/RIGHT (сверху). Возвращает ширину. */
    static int draw(Graphics g, String s, int x, int y, int style, int color, int anchor) {
        if (s == null || s.length() == 0) {
            return 0;
        }
        Image im = image(s, style, color);
        int w = im.getWidth();
        if ((anchor & Graphics.RIGHT) != 0) {
            x -= w;
        } else if ((anchor & Graphics.HCENTER) != 0) {
            x -= w >> 1;
        }
        g.drawImage(im, x, y, Graphics.TOP | Graphics.LEFT);
        return w;
    }

    static int width(String s, int style) {
        return font(style).stringWidth(s);
    }

    private static Image[] digits(int style, int color) {
        int k = ink(style, color);
        Image[] d = inkDig[k];
        if (d == null) {
            d = new Image[10];
            for (int i = 0; i < 10; i++) {
                d[i] = image(DIG[i], style, color);
            }
            k = ink(style, color); // кэш мог очиститься
            inkDig[k] = d;
        }
        return d;
    }

    /**
     * Число v (не меньше 0) с приставкой pre (или null) и подписью post (или null) после: без строк
     * и без drawString. Возвращает ширину.
     */
    static int num(Graphics g, String pre, int v, String post, int x, int y, int style, int color, int anchor) {
        Image[] d = digits(style, color);
        Image a = pre == null ? null : image(pre, style, color);
        Image b = post == null ? null : image(post, style, color);
        if (v < 0) {
            v = 0;
        }
        int n = 0;
        do {
            nb[n++] = v % 10;
            v /= 10;
        } while (v > 0 && n < nb.length);
        int w = (a == null ? 0 : a.getWidth()) + (b == null ? 0 : b.getWidth());
        for (int i = 0; i < n; i++) {
            w += d[nb[i]].getWidth();
        }
        if ((anchor & Graphics.RIGHT) != 0) {
            x -= w;
        } else if ((anchor & Graphics.HCENTER) != 0) {
            x -= w >> 1;
        }
        int x0 = x;
        if (a != null) {
            g.drawImage(a, x, y, Graphics.TOP | Graphics.LEFT);
            x += a.getWidth();
        }
        for (int i = n - 1; i >= 0; i--) {
            Image im = d[nb[i]];
            g.drawImage(im, x, y, Graphics.TOP | Graphics.LEFT);
            x += im.getWidth();
        }
        if (b != null) {
            g.drawImage(b, x, y, Graphics.TOP | Graphics.LEFT);
            x += b.getWidth();
        }
        return x - x0;
    }

    /** Перенос по словам с запоминанием: переносит заново, только если сменился текст или ширина. */
    static final class Wrap {
        final String[] line = new String[16];
        int n;
        private String key;
        private int kw = -1;
        private Font kf;

        int of(Engine e, String s, int w) {
            if (s != key || w != kw || e.font != kf) {
                n = s == null ? 0 : e.wrap(s, line, w);
                key = s;
                kw = w;
                kf = e.font;
            }
            return n;
        }
    }
}
