package games.blocks;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Все надписи «Недр». drawString на телефоне стоит ~1,6 мс за строку, поэтому строка рисуется
 * шрифтом телефона ОДИН раз - в картинку с прозрачным фоном (и чёрной обводкой, если нужно),
 * дальше в кадре только drawImage. Кэш - по ссылке на строку (строки-константы и строки,
 * собранные при событии, а не в кадре), с запасом по числу пикселей. Числа - отдельный кэш по
 * значению: строка числа собирается только при первом его появлении.
 * calls - сколько раз на самом деле вызван drawString (самопроверка скорости считает его на кадр).
 */
final class Txt {
    static final int TL = Graphics.TOP | Graphics.LEFT;
    /** Выравнивание: от x вправо, по центру x, влево от x. */
    static final int LEFT = 0, CENTER = 1, RIGHT = 2;
    /** Настоящие вызовы drawString с запуска. */
    static int calls;

    static final Font F = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    static final Font B = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
    static final int FH = F.getHeight();

    private static final int CAP = 96;
    /** Запас пикселей всех картинок кэша (на телефоне ~3 байта на пиксель с прозрачностью). */
    private static final int PIX = 36000;
    private static final String[] ks = new String[CAP];
    private static final int[] kf = new int[CAP];
    private static final Image[] ki = new Image[CAP];
    private static final int[] kp = new int[CAP];
    private static int next, pix;

    private Txt() {
    }

    /**
     * Картинка надписи цветом col; flags: 1 - жирный, 2 - чёрная обводка в 1 px.
     * Сначала ищется та же ссылка на строку, потом равная строка.
     */
    static Image label(String s, int col, int flags) {
        int key = col << 2 | flags;
        for (int i = 0; i < CAP; i++) {
            if (ks[i] == s && kf[i] == key) {
                return ki[i];
            }
        }
        for (int i = 0; i < CAP; i++) {
            if (kf[i] == key && s.equals(ks[i])) {
                ks[i] = s;
                return ki[i];
            }
        }
        Image im = make(s, col, flags);
        int px = im.getWidth() * im.getHeight();
        // освободить место: по кругу, пока не хватит пикселей и есть ячейка
        int guard = 0;
        do {
            if (ks[next] != null) {
                pix -= kp[next];
                ks[next] = null;
                ki[next] = null;
            }
            if (pix + px <= PIX || guard >= CAP) {
                break;
            }
            next = (next + 1) % CAP;
            guard++;
        } while (true);
        ks[next] = s;
        kf[next] = key;
        ki[next] = im;
        kp[next] = px;
        pix += px;
        next = (next + 1) % CAP;
        return im;
    }

    /** Нарисовать надпись (через кэш), вернуть её ширину. */
    static int draw(Graphics g, String s, int x, int y, int align, int col, int flags) {
        Image im = label(s, col, flags);
        int w = im.getWidth();
        int o = (flags & 2) != 0 ? 1 : 0;
        g.drawImage(im, (align == CENTER ? x - w / 2 : align == RIGHT ? x - w + o : x - o), y - o, TL);
        return w - 2 * o;
    }

    /** Ширина надписи без обводки. */
    static int width(String s, int flags) {
        Image im = label(s, 0xFFFFFF, flags & 1);
        return im.getWidth();
    }

    /** Отрисовать строку шрифтом телефона в маску и собрать картинку с прозрачным фоном. */
    private static Image make(String s, int col, int flags) {
        Font f = (flags & 1) != 0 ? B : F;
        int w = f.stringWidth(s);
        if (w < 1) {
            w = 1;
        }
        int h = f.getHeight();
        Image m = Image.createImage(w, h);
        Graphics g = m.getGraphics();
        g.setColor(0);
        g.fillRect(0, 0, w, h);
        g.setColor(0xFFFFFF);
        g.setFont(f);
        g.drawString(s, 0, 0, TL);
        calls++;
        int[] src = new int[w * h];
        m.getRGB(src, 0, w, 0, 0, w, h);
        int o = (flags & 2) != 0 ? 1 : 0;
        int ow = w + 2 * o, oh = h + 2 * o;
        int[] dst = new int[ow * oh];
        int c = 0xFF000000 | col;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (((src[y * w + x] >> 8) & 0xFF) > 0x80) {
                    int k = (y + o) * ow + x + o;
                    dst[k] = c;
                    if (o != 0) {
                        // обводка: чёрное вокруг, где ещё не буква
                        for (int dy = -ow; dy <= ow; dy += ow) {
                            for (int dx = -1; dx <= 1; dx++) {
                                if (dst[k + dy + dx] == 0) {
                                    dst[k + dy + dx] = 0xFF000000;
                                }
                            }
                        }
                    }
                }
            }
        }
        if (o != 0) {
            // буквы, закрашенные обводкой соседей, вернуть цветом
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (((src[y * w + x] >> 8) & 0xFF) > 0x80) {
                        dst[(y + o) * ow + x + o] = c;
                    }
                }
            }
        }
        return Image.createRGBImage(dst, ow, oh, true);
    }

    // ---------------------------------------------------------------- числа

    /** Цвета чисел. */
    static final int WHITE = 0xFFFFFF, YELLOW = 0xF0D060, GREEN = 0xC8F0C8, RED = 0xF09080, GREY = 0x8A9098;
    /** Вид числа: просто n, «a/b», «xN». */
    private static final int PLAIN = 0, FRAC = 1, TIMES = 2;
    private static final int NC = 48;
    private static final int[] na = new int[NC], nb = new int[NC], nc = new int[NC];
    private static final Image[] ni = new Image[NC];
    private static int nn;

    /**
     * Картинка числа из кэша по значениям (а не по строке): строка собирается и рисуется только
     * при первом появлении этого числа, в кадре - ни строк, ни drawString.
     */
    private static Image numImg(int a, int b, int kind, int col, int flags) {
        int kb = b << 4 | kind << 2 | flags;
        for (int i = 0; i < NC; i++) {
            if (na[i] == a && nb[i] == kb && nc[i] == col && ni[i] != null) {
                return ni[i];
            }
        }
        String s = kind == PLAIN ? String.valueOf(a) : kind == FRAC ? a + "/" + b : "x" + a;
        Image im = make(s, col, flags);
        na[nn] = a;
        nb[nn] = kb;
        nc[nn] = col;
        ni[nn] = im;
        nn = (nn + 1) % NC;
        return im;
    }

    private static int put(Graphics g, Image im, int x, int y, boolean right, int flags) {
        int o = (flags & 2) != 0 ? 1 : 0;
        int w = im.getWidth();
        g.drawImage(im, right ? x - w + o : x - o, y - o, TL);
        return w - 2 * o;
    }

    /** Число с чёрной обводкой (на картинке мира и в ячейках); верх строки - y. Ширина. */
    static int num(Graphics g, int n, int x, int y, boolean right, int col) {
        return put(g, numImg(n, 0, PLAIN, col, 2), x, y, right, 2);
    }

    /** Число без обводки (в меню). */
    static int plain(Graphics g, int n, int x, int y, boolean right, int col) {
        return put(g, numImg(n, 0, PLAIN, col, 0), x, y, right, 0);
    }

    /** «xN» (сколько выходит по рецепту), без обводки, правым краем в x. */
    static int times(Graphics g, int n, int x, int y, int col) {
        return put(g, numImg(n, 0, TIMES, col, 0), x, y, true, 0);
    }

    /** «a/b», без обводки. */
    static int frac(Graphics g, int a, int b, int x, int y, boolean right, int col) {
        return put(g, numImg(a, b, FRAC, col, 0), x, y, right, 0);
    }
}
