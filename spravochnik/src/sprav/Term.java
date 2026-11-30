package sprav;

/**
 * Эмулятор терминала xterm (подмножество, которого хватает bash, nano, less, top, htop, mc, vi):
 * экран cols x rows из символов с атрибутами, разбор UTF-8 и управляющих последовательностей.
 * Только логика - рисует TermCanvas. Ответы терминала (позиция курсора и т. п.) - в reply.
 *
 * Атрибут ячейки (int): биты 0-8 цвет текста (0-255, 256 - обычный), 9-17 цвет фона,
 * 18 жирный, 19 подчёркнутый, 20 инверсия, 21 тусклый, 22 скрытый.
 */
final class Term {

    /** Куда отправлять ответы терминала (они идут на сервер, как нажатия клавиш). */
    interface Reply {
        void send(String s);
    }

    static final int DEF = 256;
    static final int BOLD = 1 << 18;
    static final int UNDER = 1 << 19;
    static final int REV = 1 << 20;
    static final int DIM = 1 << 21;
    static final int HIDE = 1 << 22;
    static final int PLAIN = DEF | DEF << 9;

    int cols;
    int rows;
    char[] ch;                      // rows*cols
    int[] at;
    private char[] altCh;           // второй экран (vi, less, htop) и первый, пока второй открыт
    private int[] altAt;
    boolean altScreen;
    boolean[] dirty;                // какие строки перерисовать
    boolean allDirty = true;

    int cx;                         // курсор
    int cy;
    private boolean wrapNext;       // курсор «за краем»: следующий символ - с новой строки
    private int attr = PLAIN;
    private int top;                // область прокрутки
    private int bot;
    boolean autoWrap = true;
    boolean appCursor;              // стрелки: ESC O A вместо ESC [ A
    boolean cursorOn = true;
    private boolean insert;
    private boolean origin;
    private boolean[] tabs;
    private char lastChar = ' ';

    private int sx;                 // сохранённый курсор (ESC 7)
    private int sy;
    private int sAttr = PLAIN;
    private boolean sG0Line;

    private boolean g0Line;         // G0 - псевдографика (ESC ( 0)
    private boolean g1Line;
    private boolean shiftOut;

    String title = "";
    int bells;

    // прокрутка назад (только основной экран)
    static final int HISTORY = 200;
    private final char[][] histCh = new char[HISTORY][];
    private final int[][] histAt = new int[HISTORY][];
    private int histStart;
    int histLen;

    private Reply reply;

    // разбор
    private static final int GROUND = 0;
    private static final int ESC = 1;
    private static final int CSI = 2;
    private static final int OSC = 3;
    private static final int CHARSET = 4;
    private static final int STRING = 5;        // DCS/PM/APC - пропустить до ST
    private static final int ESC_HASH = 6;
    private int state;
    private final int[] par = new int[16];
    private int np;
    private boolean parSeen;
    private char priv;                          // '?', '>', '=' или 0
    private char inter;                         // промежуточный символ (' ', '!', '"', '$')
    private int charsetTarget;
    private final StringBuffer osc = new StringBuffer();
    private boolean oscEsc;
    // UTF-8
    private int u8need;
    private int u8cp;

    Term(int cols, int rows, Reply reply) {
        this.reply = reply;
        alloc(cols, rows);
        reset();
    }

    private void alloc(int c, int r) {
        cols = c;
        rows = r;
        ch = new char[c * r];
        at = new int[c * r];
        dirty = new boolean[r];
        tabs = new boolean[c];
        for (int i = 8; i < c; i += 8) {
            tabs[i] = true;
        }
        fill(ch, at, 0, c * r);
    }

    private void fill(char[] cc, int[] aa, int from, int to) {
        for (int i = from; i < to; i++) {
            cc[i] = ' ';
            aa[i] = attr & (0x3ffff);    // стирание - текущим фоном, без жирного/инверсии
        }
    }

    void reset() {
        attr = PLAIN;
        top = 0;
        bot = rows - 1;
        cx = 0;
        cy = 0;
        wrapNext = false;
        autoWrap = true;
        appCursor = false;
        cursorOn = true;
        insert = false;
        origin = false;
        g0Line = false;
        g1Line = false;
        shiftOut = false;
        if (altScreen) {
            swapScreen();
        }
        fill(ch, at, 0, ch.length);
        allDirty = true;
        state = GROUND;
    }

    /** Новый размер (поворот, другой шрифт): содержимое - сколько влезет, курсор - в пределах. */
    void resize(int c, int r) {
        if (c == cols && r == rows) {
            return;
        }
        // Открыт второй экран (vi, htop): сохраняем основной, второй начинаем пустым -
        // программа получит новый размер и перерисует его сама.
        boolean wasAlt = altScreen;
        char[] oc = wasAlt ? altCh : ch;
        int[] oa = wasAlt ? altAt : at;
        int ocols = cols;
        int orows = rows;
        int mainY = wasAlt ? sy : cy;
        // если строк стало меньше - верхние уходят в историю, чтобы курсор остался виден
        int shift = 0;
        if (mainY >= r) {
            shift = mainY - r + 1;
        }
        for (int y = 0; y < shift; y++) {
            pushHistory(oc, oa, y * ocols, ocols);
        }
        altCh = null;
        altAt = null;
        altScreen = false;
        alloc(c, r);
        for (int y = 0; y < r && y + shift < orows; y++) {
            for (int x = 0; x < c && x < ocols; x++) {
                ch[y * c + x] = oc[(y + shift) * ocols + x];
                at[y * c + x] = oa[(y + shift) * ocols + x];
            }
        }
        top = 0;
        bot = r - 1;
        wrapNext = false;
        if (wasAlt) {
            sy = Math.max(0, Math.min(sy - shift, r - 1));
            sx = Math.min(sx, c - 1);
            swapScreen();                   // снова второй экран, пустой
            int a = attr;
            attr = PLAIN;
            fill(ch, at, 0, ch.length);
            attr = a;
        } else {
            cy -= shift;
        }
        cx = Math.min(cx, c - 1);
        cy = Math.max(0, Math.min(cy, r - 1));
        allDirty = true;
    }

    // ---------- история ----------

    private void pushHistory(char[] cc, int[] aa, int off, int n) {
        char[] lc = new char[n];
        int[] la = new int[n];
        System.arraycopy(cc, off, lc, 0, n);
        System.arraycopy(aa, off, la, 0, n);
        int i = (histStart + histLen) % HISTORY;
        if (histLen == HISTORY) {
            histStart = (histStart + 1) % HISTORY;
        } else {
            histLen++;
        }
        histCh[i] = lc;
        histAt[i] = la;
    }

    /** Строка истории k (0 - самая старая). */
    char[] historyChars(int k) {
        return histCh[(histStart + k) % HISTORY];
    }

    int[] historyAttrs(int k) {
        return histAt[(histStart + k) % HISTORY];
    }

    // ---------- приём байтов ----------

    void write(byte[] b, int off, int len) {
        for (int i = off; i < off + len; i++) {
            int c = b[i] & 0xff;
            if (u8need > 0) {
                if ((c & 0xc0) == 0x80) {
                    u8cp = u8cp << 6 | c & 0x3f;
                    if (--u8need == 0) {
                        put(u8cp > 0xffff ? 0xfffd : u8cp);
                    }
                    continue;
                }
                u8need = 0;
                put(0xfffd);
            }
            if (c < 0x80) {
                put(c);
            } else if ((c & 0xe0) == 0xc0) {
                u8cp = c & 0x1f;
                u8need = 1;
            } else if ((c & 0xf0) == 0xe0) {
                u8cp = c & 0x0f;
                u8need = 2;
            } else if ((c & 0xf8) == 0xf0) {
                u8cp = c & 0x07;
                u8need = 3;
            } else {
                put(0xfffd);
            }
        }
    }

    void write(String s) {
        byte[] b = Ssh.utf8(s);
        write(b, 0, b.length);
    }

    private void put(int c) {
        switch (state) {
            case GROUND:
                if (c < 0x20 || c == 0x7f) {
                    control(c);
                } else {
                    print(c);
                }
                return;
            case ESC:
                escape(c);
                return;
            case CSI:
                csiByte(c);
                return;
            case OSC:
                if (c == 7 || oscEsc && c == '\\') {
                    oscDone();
                    state = GROUND;
                } else if (c == 0x1b) {
                    oscEsc = true;
                } else {
                    oscEsc = false;
                    if (osc.length() < 200) {
                        osc.append((char) c);
                    }
                }
                return;
            case CHARSET:
                if (charsetTarget == 0) {
                    g0Line = c == '0';
                } else if (charsetTarget == 1) {
                    g1Line = c == '0';
                }
                state = GROUND;
                return;
            case STRING:
                if (c == 7 || oscEsc && c == '\\') {
                    state = GROUND;
                }
                oscEsc = c == 0x1b;
                return;
            case ESC_HASH:
                if (c == '8') {             // DECALN: экран из «E»
                    for (int i = 0; i < ch.length; i++) {
                        ch[i] = 'E';
                    }
                    allDirty = true;
                }
                state = GROUND;
                return;
            default:
                state = GROUND;
        }
    }

    private void control(int c) {
        switch (c) {
            case 7:
                bells++;
                break;
            case 8:
                if (cx > 0) {
                    cx--;
                }
                wrapNext = false;
                break;
            case 9:
                tab(1);
                break;
            case 10:
            case 11:
            case 12:
                lineFeed();
                break;
            case 13:
                cx = 0;
                wrapNext = false;
                break;
            case 14:
                shiftOut = true;
                break;
            case 15:
                shiftOut = false;
                break;
            case 0x1b:
                state = ESC;
                break;
            default:
                break;
        }
    }

    // ---------- вывод символа ----------

    /** Псевдографика DEC (ESC ( 0): буквы a..~ - линии рамок. */
    private static final String DEC = "◆▒␉␌␍␊°±␤␋┘┐┌└┼"
            + "⎺⎻─⎼⎽├┤┴┬│≤≥π≠£·";

    private void print(int c) {
        if ((shiftOut ? g1Line : g0Line) && c >= 0x60 && c <= 0x7e) {
            c = DEC.charAt(c - 0x60);
        }
        if (wrapNext) {
            if (autoWrap) {
                cx = 0;
                lineFeed();
            }
            wrapNext = false;
        }
        int i = cy * cols + cx;
        if (insert && cx < cols - 1) {
            System.arraycopy(ch, i, ch, i + 1, cols - cx - 1);
            System.arraycopy(at, i, at, i + 1, cols - cx - 1);
        }
        ch[i] = (char) c;
        at[i] = attr;
        dirty[cy] = true;
        lastChar = (char) c;
        if (cx == cols - 1) {
            wrapNext = true;
        } else {
            cx++;
        }
    }

    private void lineFeed() {
        if (cy == bot) {
            scrollUp(top, bot, 1);
        } else if (cy < rows - 1) {
            cy++;
        }
        wrapNext = false;
    }

    private void reverseIndex() {
        if (cy == top) {
            scrollDown(top, bot, 1);
        } else if (cy > 0) {
            cy--;
        }
        wrapNext = false;
    }

    private void scrollUp(int t, int b, int n) {
        if (n > b - t + 1) {
            n = b - t + 1;
        }
        if (t == 0 && !altScreen) {
            for (int y = 0; y < n; y++) {
                pushHistory(ch, at, y * cols, cols);
            }
        }
        System.arraycopy(ch, (t + n) * cols, ch, t * cols, (b - t + 1 - n) * cols);
        System.arraycopy(at, (t + n) * cols, at, t * cols, (b - t + 1 - n) * cols);
        fill(ch, at, (b - n + 1) * cols, (b + 1) * cols);
        markRows(t, b);
    }

    private void scrollDown(int t, int b, int n) {
        if (n > b - t + 1) {
            n = b - t + 1;
        }
        System.arraycopy(ch, t * cols, ch, (t + n) * cols, (b - t + 1 - n) * cols);
        System.arraycopy(at, t * cols, at, (t + n) * cols, (b - t + 1 - n) * cols);
        fill(ch, at, t * cols, (t + n) * cols);
        markRows(t, b);
    }

    private void markRows(int a, int b) {
        for (int y = a; y <= b; y++) {
            dirty[y] = true;
        }
    }

    private void tab(int n) {
        while (n-- > 0 && cx < cols - 1) {
            cx++;
            while (cx < cols - 1 && !tabs[cx]) {
                cx++;
            }
        }
        wrapNext = false;
    }

    // ---------- ESC ----------

    private void escape(int c) {
        state = GROUND;
        switch (c) {
            case '[':
                state = CSI;
                np = 0;
                parSeen = false;
                priv = 0;
                inter = 0;
                for (int i = 0; i < par.length; i++) {
                    par[i] = 0;
                }
                break;
            case ']':
                state = OSC;
                osc.setLength(0);
                oscEsc = false;
                break;
            case 'P':
            case '^':
            case '_':
            case 'X':
                state = STRING;
                oscEsc = false;
                break;
            case '(':
                state = CHARSET;
                charsetTarget = 0;
                break;
            case ')':
                state = CHARSET;
                charsetTarget = 1;
                break;
            case '*':
            case '+':
                state = CHARSET;
                charsetTarget = 2;
                break;
            case '#':
                state = ESC_HASH;
                break;
            case '7':
                saveCursor();
                break;
            case '8':
                restoreCursor();
                break;
            case 'D':
                lineFeed();
                break;
            case 'E':
                cx = 0;
                lineFeed();
                break;
            case 'M':
                reverseIndex();
                break;
            case 'H':
                tabs[cx] = true;
                break;
            case 'c':
                reset();
                break;
            default:
                break;                      // '=' '>' клавиатура, '\\' ST и прочее
        }
    }

    private void saveCursor() {
        sx = cx;
        sy = cy;
        sAttr = attr;
        sG0Line = g0Line;
    }

    private void restoreCursor() {
        cx = Math.min(sx, cols - 1);
        cy = Math.min(sy, rows - 1);
        attr = sAttr;
        g0Line = sG0Line;
        wrapNext = false;
    }

    private void oscDone() {
        String s = osc.toString();
        if (s.startsWith("0;") || s.startsWith("2;")) {
            title = s.substring(2);
        }
    }

    // ---------- CSI ----------

    private void csiByte(int c) {
        if (c >= '0' && c <= '9') {
            if (np < par.length) {
                par[np] = Math.min(par[np] * 10 + (c - '0'), 99999);
            }
            parSeen = true;
            return;
        }
        if (c == ';' || c == ':') {
            if (np < par.length) {
                np++;
            }
            return;
        }
        if (c == '?' || c == '>' || c == '=' || c == '<') {
            priv = (char) c;
            return;
        }
        if (c >= 0x20 && c <= 0x2f) {
            inter = (char) c;
            return;
        }
        if (c < 0x20) {
            control(c);                     // управляющие внутри CSI выполняются сразу
            if (c == 0x1b) {
                return;
            }
            return;
        }
        state = GROUND;
        int n = parSeen || np > 0 ? np + 1 : 0;
        csi(c, n);
    }

    private int p(int i, int def) {
        int v = par[i];
        return v == 0 ? def : v;
    }

    private void csi(int f, int n) {
        if (inter != 0) {
            return;                         // DECSCUSR (форма курсора), DECSTR и т. п. - не нужны
        }
        if (priv == '?') {
            if (f == 'h' || f == 'l') {
                for (int i = 0; i < Math.max(n, 1); i++) {
                    decMode(par[i], f == 'h');
                }
            }
            return;
        }
        if (priv == '>') {
            if (f == 'c') {
                reply("\033[>0;0;0c");
            }
            return;
        }
        if (priv != 0) {
            return;
        }
        int a = p(0, 1);
        switch (f) {
            case '@':                       // ICH
                shiftRight(Math.min(a, cols - cx));
                break;
            case 'A':
                cy = Math.max(cy < top ? 0 : top, cy - a);
                wrapNext = false;
                break;
            case 'B':
            case 'e':
                cy = Math.min(cy > bot ? rows - 1 : bot, cy + a);
                wrapNext = false;
                break;
            case 'C':
            case 'a':
                cx = Math.min(cols - 1, cx + a);
                wrapNext = false;
                break;
            case 'D':
                cx = Math.max(0, cx - a);
                wrapNext = false;
                break;
            case 'E':
                cx = 0;
                cy = Math.min(bot, cy + a);
                wrapNext = false;
                break;
            case 'F':
                cx = 0;
                cy = Math.max(top, cy - a);
                wrapNext = false;
                break;
            case 'G':
            case '`':
                cx = Math.min(cols - 1, a - 1);
                wrapNext = false;
                break;
            case 'H':
            case 'f':
                moveTo(p(1, 1) - 1, p(0, 1) - 1);
                break;
            case 'I':
                tab(a);
                break;
            case 'J':
                eraseDisplay(par[0]);
                break;
            case 'K':
                eraseLine(par[0]);
                break;
            case 'L':
                if (cy >= top && cy <= bot) {
                    scrollDown(cy, bot, a);
                    cx = 0;
                }
                break;
            case 'M':
                if (cy >= top && cy <= bot) {
                    int t = top;
                    boolean alt = altScreen;
                    altScreen = true;       // удалённые строки - не в историю
                    scrollUp(cy, bot, a);
                    altScreen = alt;
                    top = t;
                    cx = 0;
                }
                break;
            case 'P':                       // DCH
                deleteChars(Math.min(a, cols - cx));
                break;
            case 'S':
                scrollUp(top, bot, a);
                break;
            case 'T':
                scrollDown(top, bot, a);
                break;
            case 'X': {                     // ECH
                int e = Math.min(cols, cx + a);
                fill(ch, at, cy * cols + cx, cy * cols + e);
                dirty[cy] = true;
                break;
            }
            case 'Z':
                while (a-- > 0 && cx > 0) {
                    cx--;
                    while (cx > 0 && !tabs[cx]) {
                        cx--;
                    }
                }
                break;
            case 'b':                       // REP - повторить последний символ
                for (int i = 0; i < Math.min(a, cols * rows); i++) {
                    print(lastChar);
                }
                break;
            case 'c':
                if (par[0] == 0) {
                    reply("\033[?1;2c");
                }
                break;
            case 'd':
                moveTo(cx, a - 1);
                break;
            case 'g':
                if (par[0] == 0) {
                    tabs[cx] = false;
                } else if (par[0] == 3) {
                    for (int i = 0; i < cols; i++) {
                        tabs[i] = false;
                    }
                }
                break;
            case 'h':
            case 'l':
                for (int i = 0; i < Math.max(n, 1); i++) {
                    if (par[i] == 4) {
                        insert = f == 'h';
                    }
                }
                break;
            case 'm':
                sgr(n);
                break;
            case 'n':
                if (par[0] == 5) {
                    reply("\033[0n");
                } else if (par[0] == 6) {
                    reply("\033[" + (cy - (origin ? top : 0) + 1) + ";" + (cx + 1) + "R");
                }
                break;
            case 'r': {
                int t = p(0, 1) - 1;
                int b = p(1, rows) - 1;
                if (b >= rows) {
                    b = rows - 1;
                }
                if (t < b) {
                    top = t;
                    bot = b;
                    moveTo(0, 0);
                }
                break;
            }
            case 's':
                saveCursor();
                break;
            case 'u':
                restoreCursor();
                break;
            default:
                break;                      // t (окно), q и прочее - пропустить
        }
    }

    private void moveTo(int x, int y) {
        if (origin) {
            y += top;
            cy = Math.max(top, Math.min(bot, y));
        } else {
            cy = Math.max(0, Math.min(rows - 1, y));
        }
        cx = Math.max(0, Math.min(cols - 1, x));
        wrapNext = false;
    }

    private void shiftRight(int k) {
        int i = cy * cols + cx;
        int len = cols - cx - k;
        if (len > 0) {
            System.arraycopy(ch, i, ch, i + k, len);
            System.arraycopy(at, i, at, i + k, len);
        }
        fill(ch, at, i, i + k);
        dirty[cy] = true;
    }

    private void deleteChars(int k) {
        int i = cy * cols + cx;
        int len = cols - cx - k;
        if (len > 0) {
            System.arraycopy(ch, i + k, ch, i, len);
            System.arraycopy(at, i + k, at, i, len);
        }
        fill(ch, at, cy * cols + cols - k, cy * cols + cols);
        dirty[cy] = true;
    }

    private void eraseDisplay(int m) {
        int i = cy * cols + cx;
        if (m == 0) {
            fill(ch, at, i, ch.length);
            markRows(cy, rows - 1);
        } else if (m == 1) {
            fill(ch, at, 0, i + 1);
            markRows(0, cy);
        } else if (m == 2 || m == 3) {
            fill(ch, at, 0, ch.length);
            allDirty = true;
            if (m == 3) {
                histLen = 0;
            }
        }
    }

    private void eraseLine(int m) {
        int s = cy * cols;
        if (m == 0) {
            fill(ch, at, s + cx, s + cols);
        } else if (m == 1) {
            fill(ch, at, s, s + cx + 1);
        } else {
            fill(ch, at, s, s + cols);
        }
        dirty[cy] = true;
    }

    private void decMode(int m, boolean on) {
        switch (m) {
            case 1:
                appCursor = on;
                break;
            case 6:
                origin = on;
                moveTo(0, 0);
                break;
            case 7:
                autoWrap = on;
                break;
            case 25:
                cursorOn = on;
                dirty[cy] = true;
                break;
            case 47:
            case 1047:
            case 1049:
                if (on != altScreen) {
                    if (on && m == 1049) {
                        saveCursor();
                    }
                    swapScreen();
                    if (on) {
                        int a = attr;
                        attr = PLAIN;
                        fill(ch, at, 0, ch.length);
                        attr = a;
                    } else if (m == 1049) {
                        restoreCursor();
                    }
                }
                break;
            default:
                break;                      // мышь, вставка «скобками» и т. п.
        }
    }

    private void swapScreen() {
        if (altCh == null || altCh.length != ch.length) {
            altCh = new char[ch.length];
            altAt = new int[at.length];
            int a = attr;
            attr = PLAIN;
            fill(altCh, altAt, 0, altCh.length);
            attr = a;
        }
        char[] tc = ch;
        int[] ta = at;
        ch = altCh;
        at = altAt;
        altCh = tc;
        altAt = ta;
        altScreen = !altScreen;
        top = 0;
        bot = rows - 1;
        allDirty = true;
    }

    // ---------- цвета и начертание ----------

    private void sgr(int n) {
        if (n == 0) {
            attr = PLAIN;
            return;
        }
        for (int i = 0; i < n; i++) {
            int v = par[i];
            if (v == 0) {
                attr = PLAIN;
            } else if (v == 1) {
                attr |= BOLD;
            } else if (v == 2) {
                attr |= DIM;
            } else if (v == 4) {
                attr |= UNDER;
            } else if (v == 7) {
                attr |= REV;
            } else if (v == 8) {
                attr |= HIDE;
            } else if (v == 22) {
                attr &= ~(BOLD | DIM);
            } else if (v == 24) {
                attr &= ~UNDER;
            } else if (v == 27) {
                attr &= ~REV;
            } else if (v == 28) {
                attr &= ~HIDE;
            } else if (v >= 30 && v <= 37) {
                fg(v - 30);
            } else if (v == 39) {
                fg(DEF);
            } else if (v >= 40 && v <= 47) {
                bg(v - 40);
            } else if (v == 49) {
                bg(DEF);
            } else if (v >= 90 && v <= 97) {
                fg(v - 90 + 8);
            } else if (v >= 100 && v <= 107) {
                bg(v - 100 + 8);
            } else if ((v == 38 || v == 48) && i + 1 < n) {
                int c = -1;
                if (par[i + 1] == 5 && i + 2 < n) {
                    c = par[i + 2] & 255;
                    i += 2;
                } else if (par[i + 1] == 2 && i + 4 < n) {
                    c = rgbIndex(par[i + 2], par[i + 3], par[i + 4]);
                    i += 4;
                } else {
                    i++;
                }
                if (c >= 0) {
                    if (v == 38) {
                        fg(c);
                    } else {
                        bg(c);
                    }
                }
            }
        }
    }

    private void fg(int c) {
        attr = attr & ~0x1ff | c;
    }

    private void bg(int c) {
        attr = attr & ~(0x1ff << 9) | c << 9;
    }

    /** 24-битный цвет - в ближайший из куба 6x6x6 палитры 256 цветов. */
    static int rgbIndex(int r, int g, int b) {
        return 16 + 36 * cube(r) + 6 * cube(g) + cube(b);
    }

    private static int cube(int v) {
        return v < 48 ? 0 : v < 115 ? 1 : (v - 35) / 40;
    }

    private void reply(String s) {
        if (reply != null) {
            reply.send(s);
        }
    }

    // ---------- для проверок и копирования ----------

    /** Строка экрана текстом (без хвостовых пробелов). */
    String line(int y) {
        StringBuffer sb = new StringBuffer();
        for (int x = 0; x < cols; x++) {
            sb.append(ch[y * cols + x]);
        }
        int e = sb.length();
        while (e > 0 && sb.charAt(e - 1) == ' ') {
            e--;
        }
        sb.setLength(e);
        return sb.toString();
    }

    String screen() {
        StringBuffer sb = new StringBuffer();
        for (int y = 0; y < rows; y++) {
            sb.append(line(y)).append('\n');
        }
        return sb.toString();
    }

    int attrAt(int x, int y) {
        return at[y * cols + x];
    }

    // ---------- клавиши -> байты для сервера ----------

    static final int K_UP = 1;
    static final int K_DOWN = 2;
    static final int K_RIGHT = 3;
    static final int K_LEFT = 4;
    static final int K_HOME = 5;
    static final int K_END = 6;
    static final int K_PGUP = 7;
    static final int K_PGDN = 8;
    static final int K_INS = 9;
    static final int K_DEL = 10;
    static final int K_F1 = 11;     // ... K_F1 + 11 = F12

    /** Последовательность для особой клавиши с учётом режима курсора. */
    String key(int k) {
        String p = appCursor ? "\033O" : "\033[";
        switch (k) {
            case K_UP:
                return p + "A";
            case K_DOWN:
                return p + "B";
            case K_RIGHT:
                return p + "C";
            case K_LEFT:
                return p + "D";
            case K_HOME:
                return p + "H";
            case K_END:
                return p + "F";
            case K_PGUP:
                return "\033[5~";
            case K_PGDN:
                return "\033[6~";
            case K_INS:
                return "\033[2~";
            case K_DEL:
                return "\033[3~";
            default:
                break;
        }
        int f = k - K_F1 + 1;
        if (f >= 1 && f <= 4) {
            return "\033O" + (char) ('P' + f - 1);
        }
        int[] codes = {15, 17, 18, 19, 20, 21, 23, 24};
        if (f >= 5 && f <= 12) {
            return "\033[" + codes[f - 5] + "~";
        }
        return "";
    }
}
