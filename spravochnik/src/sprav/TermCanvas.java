package sprav;

import java.io.DataInputStream;
import java.io.InputStream;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

/**
 * Экран терминала: свой пиксельный шрифт (misc-fixed, общественное достояние) с кириллицей
 * и рамками, 256 цветов, поворот как в читалке (0 книжный, 1 влево, 2 вправо).
 * Масштаб 50-300% и «рука»: видимая область двигается по терминалу и по истории, размер
 * терминала для сервера от масштаба не зависит (программы не перерисовываются).
 * Кадр собирается в int[] и выводится одним drawRGB - чётко, без сглаживания.
 */
final class TermCanvas extends Canvas {

    /** Клавиши и размер - хозяину (приложению SSH). */
    interface Host {
        void termKey(int keyCode, int gameAction, boolean repeat);

        void termKeyUp(int keyCode);

        void termSized(int cols, int rows);
    }

    static final String[] FONTS = {"/f4x6.bin", "/f5x8.bin", "/f6x10.bin"};
    static final String[] FONT_NAMES = {"4x6 (мелкий)", "5x8", "6x10 (крупный)"};
    static final int[] ZOOMS = {50, 100, 200, 300};

    // ---------- шрифт ----------
    private static final class Font {
        int w;
        int h;
        char[] codes;
        byte[] bits;
        final int[] ascii = new int[128];
        int bad;

        int index(char c) {
            if (c < 128) {
                return ascii[c];
            }
            int lo = 0;
            int hi = codes.length - 1;
            while (lo <= hi) {
                int m = (lo + hi) >>> 1;
                if (codes[m] < c) {
                    lo = m + 1;
                } else if (codes[m] > c) {
                    hi = m - 1;
                } else {
                    return m;
                }
            }
            return bad;
        }
    }

    private static final Font[] cache = new Font[FONTS.length];

    private static Font font(int i) {
        if (cache[i] == null) {
            try {
                InputStream is = TermCanvas.class.getResourceAsStream(FONTS[i]);
                DataInputStream d = new DataInputStream(is);
                Font f = new Font();
                f.w = d.readUnsignedByte();
                f.h = d.readUnsignedByte();
                d.readUnsignedByte();
                int n = d.readUnsignedShort();
                f.codes = new char[n];
                for (int k = 0; k < n; k++) {
                    f.codes[k] = d.readChar();
                }
                f.bits = new byte[n * f.h];
                d.readFully(f.bits);
                d.close();
                f.bad = 0;
                int q = f.index('?');
                for (int c = 0; c < 128; c++) {
                    f.ascii[c] = q;
                }
                for (int k = 0; k < n && f.codes[k] < 128; k++) {
                    f.ascii[f.codes[k]] = k;
                }
                f.bad = f.index('�') != q ? f.index('�') : q;
                cache[i] = f;
            } catch (Exception e) {
                throw new RuntimeException("шрифт " + FONTS[i] + ": " + e);
            }
        }
        return cache[i];
    }

    /** Есть ли в шрифте символ (для самопроверки). */
    static boolean fontHas(int i, char c) {
        Font f = font(i);
        int k = f.index(c);
        return k < f.codes.length && f.codes[k] == c;
    }

    // ---------- палитра ----------
    private static final int[] PAL = new int[256];

    static {
        int[] base = {0x000000, 0xcd3131, 0x0dbc79, 0xe5e510, 0x3b8eea, 0xbc3fbc, 0x11a8cd, 0xd0d0d0,
                      0x767676, 0xf14c4c, 0x23d18b, 0xf5f543, 0x5ca8ff, 0xd670d6, 0x29b8db, 0xffffff};
        System.arraycopy(base, 0, PAL, 0, 16);
        int[] lv = {0, 95, 135, 175, 215, 255};
        for (int i = 0; i < 216; i++) {
            PAL[16 + i] = lv[i / 36] << 16 | lv[i / 6 % 6] << 8 | lv[i % 6];
        }
        for (int i = 0; i < 24; i++) {
            int v = 8 + 10 * i;
            PAL[232 + i] = v << 16 | v << 8 | v;
        }
    }

    private final Host host;
    private Term term;
    private Font f;
    int fontIdx;
    int orient;
    boolean dark = true;
    boolean wide;                   // терминал 80x24 независимо от экрана
    private int fgDef;
    private int bgDef;

    private int pw;                 // физический экран
    private int ph;
    private int lw;                 // логический (после поворота)
    private int lh;
    private int[] fb;
    private int o;                  // индекс пикселя (0,0) и шаги по x и y - для поворота
    private int dx;
    private int dy;
    private boolean full = true;

    int zoom = 1;                   // индекс в ZOOMS
    private int cw;                 // ячейка на экране при текущем масштабе
    private int ch;
    boolean hand;                   // «рука»: джойстик двигает вид, а не курсор
    int vx;                         // левая колонка вида
    int vy;                         // верхняя строка вида; <0 - строки истории
    String status;                  // строка поверх нижней (ход подключения, подсказка)

    TermCanvas(Host host, int fontIdx, int orient, boolean dark) {
        this.host = host;
        setFullScreenMode(true);
        this.fontIdx = fontIdx;
        this.orient = orient;
        this.dark = dark;
        setup();
    }

    void setTerm(Term t) {
        term = t;
        vx = 0;
        vy = 0;
        hand = false;
        full = true;
    }

    /** Размер терминала для сервера: по экрану при 100% или 80x24 («широкий»). */
    int cols() {
        return wide ? 80 : lw / f.w;
    }

    int rows() {
        return wide ? Math.max(24, lh / f.h) : lh / f.h;
    }

    /** Сколько ячеек видно при текущем масштабе. */
    int viewCols() {
        return Math.max(1, lw / cw);
    }

    int viewRows() {
        return Math.max(1, lh / ch);
    }

    void setFont(int i) {
        fontIdx = i;
        setup();
    }

    void setOrient(int k) {
        orient = k;
        setup();
    }

    void setDark(boolean d) {
        dark = d;
        setup();
    }

    void setWide(boolean w) {
        wide = w;
        setup();
    }

    void setZoom(int z) {
        if (z < 0 || z >= ZOOMS.length || z == zoom) {
            return;
        }
        // середина вида остаётся на месте
        int mx = vx + viewCols() / 2;
        int my = vy + viewRows() / 2;
        zoom = z;
        cells();
        vx = mx - viewCols() / 2;
        vy = my - viewRows() / 2;
        clamp();
        full = true;
    }

    private void cells() {
        int z = ZOOMS[zoom];
        cw = z == 50 ? (f.w + 1) / 2 : f.w * z / 100;
        ch = z == 50 ? (f.h + 1) / 2 : f.h * z / 100;
    }

    private void setup() {
        f = font(fontIdx);
        pw = getWidth();
        ph = getHeight();
        if (pw <= 0 || ph <= 0) {
            pw = 128;
            ph = 160;
        }
        if (orient == 0) {
            lw = pw;
            lh = ph;
            o = 0;
            dx = 1;
            dy = pw;
        } else if (orient == 1) {
            lw = ph;
            lh = pw;
            o = pw - 1;
            dx = pw;
            dy = -1;
        } else {
            lw = ph;
            lh = pw;
            o = (ph - 1) * pw;
            dx = -pw;
            dy = 1;
        }
        cells();
        fgDef = dark ? 0xd0d0d0 : 0x101010;
        bgDef = dark ? 0x000000 : 0xfbfbf3;
        if (fb == null || fb.length != pw * ph) {
            fb = new int[pw * ph];
        }
        full = true;
        if (host != null) {
            host.termSized(cols(), rows());
        }
        clamp();
    }

    protected void sizeChanged(int w, int h) {
        if (w != pw || h != ph) {
            setup();
            repaint();
        }
    }

    private int lastCurRow = -1;          // строка, где курсор был в прошлый раз (стереть его там)

    /**
     * Обновить на экране только изменившиеся строки терминала. Экран принимает картинку
     * строками: полный кадр 12 мс, полоса в одну строку текста ~1 мс. При повороте строки
     * текста - это столбцы дисплея, тогда обновляем весь экран.
     */
    void repaintDirty() {
        Term t = term;
        if (t == null || orient != 0 || full || t.allDirty || vx != 0 || vy != 0 || zoom != 1 || hand
                || status != null) {
            repaint();
            return;
        }
        int lo = -1;
        int hi = -1;
        synchronized (t) {
            if (t.cy != lastCurRow) {
                if (lastCurRow >= 0 && lastCurRow < t.rows) {
                    t.dirty[lastCurRow] = true;       // стереть курсор на старом месте
                }
                t.dirty[t.cy] = true;
            }
            for (int y = 0; y < t.rows; y++) {
                if (t.dirty[y]) {
                    if (lo < 0) {
                        lo = y;
                    }
                    hi = y;
                }
            }
        }
        if (lo < 0) {
            return;
        }
        repaint(0, lo * ch, pw, (hi - lo + 1) * ch);
    }

    void redrawAll() {
        full = true;
        repaint();
    }

    // ---------- вид: рука и слежение за курсором ----------

    private void clamp() {
        Term t = term;
        if (t == null) {
            return;
        }
        int maxX = Math.max(0, t.cols - viewCols());
        int maxY = Math.max(0, t.rows - viewRows());
        if (vx > maxX) {
            vx = maxX;
        }
        if (vx < 0) {
            vx = 0;
        }
        if (vy > maxY) {
            vy = maxY;
        }
        if (vy < -t.histLen) {
            vy = -t.histLen;
        }
    }

    /** Без «руки» вид держит курсор на экране (видно, что печатаешь). */
    void follow() {
        Term t = term;
        if (hand || t == null) {
            return;
        }
        int ox = vx;
        int oy = vy;
        int vc = viewCols();
        int vr = viewRows();
        if (vy < 0) {
            vy = 0;                             // новый вывод - из истории назад к живому экрану
        }
        if (t.cx < vx) {
            vx = t.cx;
        } else if (t.cx >= vx + vc) {
            vx = t.cx - vc + 1;
        }
        if (t.cy < vy) {
            vy = t.cy;
        } else if (t.cy >= vy + vr) {
            vy = t.cy - vr + 1;
        }
        clamp();
        if (vx != ox || vy != oy) {
            full = true;
        }
    }

    /** Включить «руку»; back > 0 - сразу показать столько строк истории. */
    void startHand(int back) {
        hand = true;
        if (back > 0) {
            vy = -back;
        }
        clamp();
        full = true;
        repaint();
    }

    /**
     * Клавиши в режиме «руки». true - клавиша съедена. Джойстик и 2/4/6/8 двигают вид
     * на полэкрана, * и # - масштаб, 5/центр/правая софт-клавиша - назад к вводу.
     */
    boolean handKey(int k, int ga, boolean repeat) {
        if (!hand) {
            return false;
        }
        if (k == -6) {
            return false;                       // меню - хозяину
        }
        int sx = Math.max(1, viewCols() / 2);
        int sy = Math.max(1, viewRows() / 2);
        if (k == Canvas.KEY_STAR) {
            if (!repeat) {
                setZoom(zoom - 1);
            }
        } else if (k == Canvas.KEY_POUND) {
            if (!repeat) {
                setZoom(zoom + 1);
            }
        } else if (k == Canvas.KEY_NUM5 || k == -7 || k == -5 || (ga == FIRE && k < 0)) {
            hand = false;
            follow();
        } else if (k == Canvas.KEY_NUM2 || ga == UP) {
            vy -= sy;
        } else if (k == Canvas.KEY_NUM8 || ga == DOWN) {
            vy += sy;
        } else if (k == Canvas.KEY_NUM4 || ga == LEFT) {
            vx -= sx;
        } else if (k == Canvas.KEY_NUM6 || ga == RIGHT) {
            vx += sx;
        } else if (k == Canvas.KEY_NUM1) {
            vx = 0;
            vy = -(term != null ? term.histLen : 0);
        } else if (k == Canvas.KEY_NUM7) {
            vx = 0;
            vy = 0;
        } else if (!repeat) {
            hand = false;                       // любая другая - выйти и не отправлять
            follow();
        }
        clamp();
        full = true;
        repaint();
        return true;
    }

    // ---------- рисование ----------

    protected void paint(Graphics g) {
        if (term == null) {
            g.setColor(bgDef);
            g.fillRect(0, 0, pw, ph);
            return;
        }
        synchronized (term) {
            render();
        }
        g.drawRGB(fb, 0, pw, 0, 0, pw, ph, false);
    }

    private void render() {
        Term t = term;
        clamp();
        int vc = viewCols();
        int vr = viewRows();
        boolean all = full || t.allDirty || vy != 0 || vx != 0 || zoom != 1 || status != null || hand;
        if (!all && t.cy != lastCurRow) {
            if (lastCurRow >= 0 && lastCurRow < t.rows) {
                t.dirty[lastCurRow] = true;           // курсор ушёл - перерисовать строку без него
            }
            t.dirty[t.cy] = true;
        }
        lastCurRow = t.cy;
        if (all) {
            // заливка удвоением через arraycopy: на телефоне в ~20 раз быстрее цикла
            fb[0] = bgDef;
            for (int n = 1; n < fb.length; n <<= 1) {
                System.arraycopy(fb, 0, fb, n, Math.min(n, fb.length - n));
            }
        }
        for (int y = 0; y < vr; y++) {
            int line = vy + y;
            if (line >= t.rows) {
                break;
            }
            if (!all && !t.dirty[line]) {
                continue;
            }
            if (line < 0) {
                int k = t.histLen + line;
                drawRow(y, t.historyChars(k), t.historyAttrs(k), 0, vx, vc, -1);
            } else {
                boolean cur = t.cursorOn && t.cy == line;
                drawRow(y, t.ch, t.at, line * t.cols, vx, Math.min(vc, t.cols - vx), cur ? t.cx - vx : -1);
            }
        }
        for (int y = 0; y < t.rows; y++) {
            t.dirty[y] = false;
        }
        bars(t, vc, vr);
        if (status != null) {
            drawStatus(status);
        } else if (hand) {
            drawStatus("рука " + ZOOMS[zoom] + "%: */# масштаб, 5 - ввод"
                    + (vy < 0 ? ", история -" + (-vy) : ""));
        }
        t.allDirty = false;
        full = false;
    }

    /** Полоски по краям: где вид на терминале (если он не влезает целиком). */
    private void bars(Term t, int vc, int vr) {
        int total = t.histLen + t.rows;
        if (vr < total && (hand || vy != 0 || vr < t.rows)) {
            int a = (vy + t.histLen) * lh / total;
            int b = Math.max(a + 3, (vy + t.histLen + vr) * lh / total);
            for (int y = a; y < b && y < lh; y++) {
                px(lw - 2, y, 0x5ca8ff);
                px(lw - 1, y, 0x5ca8ff);
            }
        }
        if (vc < t.cols) {
            int a = vx * lw / t.cols;
            int b = Math.max(a + 3, (vx + vc) * lw / t.cols);
            for (int x = a; x < b && x < lw; x++) {
                px(x, lh - 2, 0x5ca8ff);
                px(x, lh - 1, 0x5ca8ff);
            }
        }
    }

    private void px(int lx, int ly, int c) {
        fb[o + lx * dx + ly * dy] = c;
    }

    private void drawRow(int y, char[] cc, int[] aa, int off, int from, int count, int curX) {
        int n = cc == null ? 0 : cc.length - off;
        for (int x = 0; x < count; x++) {
            int sx = from + x;
            char c = sx < n ? cc[off + sx] : ' ';
            int a = sx < n ? aa[off + sx] : Term.PLAIN;
            int fc = a & 0x1ff;
            int bc = a >> 9 & 0x1ff;
            if ((a & Term.BOLD) != 0 && fc < 8) {
                fc += 8;                    // жирный - ярким цветом
            }
            int fg = fc == Term.DEF ? fgDef : PAL[fc];
            int bg = bc == Term.DEF ? bgDef : PAL[bc];
            if ((a & Term.DIM) != 0) {
                fg = (fg >> 1) & 0x7f7f7f;
            }
            if ((a & Term.REV) != 0) {
                int s = fg;
                fg = bg;
                bg = s;
            }
            if ((a & Term.HIDE) != 0) {
                fg = bg;
            }
            if (x == curX) {
                int s = fg;
                fg = bg;
                bg = s == bg ? fgDef : s;
            }
            cell(x * cw, y * ch, c, fg, bg, (a & Term.UNDER) != 0);
        }
    }

    private void cell(int lx, int ly, char c, int fg, int bg, boolean under) {
        int z = ZOOMS[zoom];
        if (z == 50) {
            cellHalf(lx, ly, c, fg, bg, under);
            return;
        }
        int s = z / 100;
        Font ft = f;
        int gi = ft.index(c) * ft.h;
        int w = ft.w;
        int h = ft.h;
        int row = o + lx * dx + ly * dy;
        for (int gy = 0; gy < h; gy++) {
            int bits = ft.bits[gi + gy] & 0xff;
            if (under && gy == h - 1) {
                bits = 0xff;
            }
            for (int ry = 0; ry < s; ry++) {
                int p = row;
                for (int gx = 0; gx < w; gx++) {
                    int col = (bits & 0x80 >> gx) != 0 ? fg : bg;
                    for (int rx = 0; rx < s; rx++) {
                        fb[p] = col;
                        p += dx;
                    }
                }
                row += dy;
            }
        }
    }

    /** 50%: каждый пиксель - среднее квадрата 2x2 глифа (обзор, как карта в читалке). */
    private void cellHalf(int lx, int ly, char c, int fg, int bg, boolean under) {
        Font ft = f;
        int gi = ft.index(c) * ft.h;
        int w2 = (ft.w + 1) / 2;
        int h2 = (ft.h + 1) / 2;
        int row = o + lx * dx + ly * dy;
        for (int oy = 0; oy < h2; oy++) {
            int b0 = ft.bits[gi + 2 * oy] & 0xff;
            int b1 = 2 * oy + 1 < ft.h ? ft.bits[gi + 2 * oy + 1] & 0xff : 0;
            if (under && 2 * oy + 1 >= ft.h - 1) {
                b1 = 0xff;
            }
            int p = row;
            for (int ox = 0; ox < w2; ox++) {
                int m = 0xc0 >> 2 * ox;
                int n = bitCount(b0 & m) + bitCount(b1 & m);
                fb[p] = n == 0 ? bg : n >= 3 ? fg : mix(fg, bg, n);
                p += dx;
            }
            row += dy;
        }
    }

    private static int bitCount(int v) {
        int n = 0;
        while (v != 0) {
            v &= v - 1;
            n++;
        }
        return n;
    }

    private static int mix(int a, int b, int n) {
        // n из 4 пикселей - цвет текста
        int r = ((a >> 16 & 255) * n + (b >> 16 & 255) * (4 - n)) / 4;
        int g = ((a >> 8 & 255) * n + (b >> 8 & 255) * (4 - n)) / 4;
        int bl = ((a & 255) * n + (b & 255) * (4 - n)) / 4;
        return r << 16 | g << 8 | bl;
    }

    /** Строка поверх нижней строки экрана: синяя плашка, всегда шрифтом 100%. */
    private void drawStatus(String s) {
        int z = zoom;
        zoom = 1;
        int cols = lw / f.w;
        int y = lh / f.h - 1;
        if (s.length() > cols) {
            s = s.substring(0, cols - 1) + "…";
        }
        for (int x = 0; x < cols; x++) {
            cell(x * f.w, y * f.h, x < s.length() ? s.charAt(x) : ' ', 0xffffff, 0x1f3f7f, false);
        }
        zoom = z;
    }

    // ---------- клавиши ----------

    protected void keyPressed(int k) {
        host.termKey(k, gameAction(k), false);
    }

    protected void keyRepeated(int k) {
        host.termKey(k, gameAction(k), true);
    }

    protected void keyReleased(int k) {
        host.termKeyUp(k);
    }

    private int gameAction(int k) {
        try {
            return getGameAction(k);
        } catch (Exception e) {
            return 0;
        }
    }
}
