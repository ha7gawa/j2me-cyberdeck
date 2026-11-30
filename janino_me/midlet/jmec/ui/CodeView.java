package jmec.ui;

import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.lcdui.game.Sprite;

/**
 * Просмотр кода любой длины: подсветка, номера строк, поиск, список методов.
 * Как в просмотре Справочника: поворот экрана (картинка выводится повёрнутой на 90°),
 * масштаб (* / #: 50%, 75% - сжатие усреднением пикселей; мелкий, средний, крупный шрифт),
 * тёмная тема. Поле ввода телефона вмещает около 5000 символов - правка идёт кусками.
 */
final class CodeView extends Canvas implements CommandListener {

    /** Кто открыл просмотр. */
    interface Host {
        void codeBack(CodeView v);

        void codeEdit(CodeView v, int from, int to);

        /** Текст изменён построчной правкой - сохранить. */
        void codeChanged(CodeView v, String text);

        /** Запустить проект (только если просмотр редактируемый). */
        void codeRun(CodeView v);
    }

    private static final String[] KEYWORDS = {
        "abstract", "boolean", "break", "byte", "case", "catch", "char", "class", "continue", "default", "do",
        "double", "else", "extends", "false", "final", "finally", "float", "for", "if", "implements", "import",
        "instanceof", "int", "interface", "long", "new", "null", "package", "private", "protected", "public",
        "return", "short", "static", "super", "switch", "synchronized", "this", "throw", "throws", "true", "try",
        "void", "volatile", "while",
    };

    // палитра: фон, текст, ключевое слово, тип, строка, число, комментарий, строка курсора,
    // поле номеров, номер, номер курсора, фон ошибки, номер ошибки, полосы, текст полос
    private static final int BG = 0, TX = 1, KW = 2, TY = 3, ST = 4, NU = 5, CO = 6, CUR = 7,
            GUT = 8, GN = 9, GNC = 10, ERR = 11, ERN = 12, BAR = 13, BTX = 14;
    private static final int[] LIGHT = {0xFFFFFF, 0x202020, 0x1F45C0, 0x00787A, 0x2E8B2E, 0xC05000, 0x8A8A96,
        0xFFF1B8, 0xECECF2, 0x9090A0, 0x303040, 0xFFD6D6, 0xD02020, 0x303040, 0xFFFFFF};
    private static final int[] DARK = {0x10151F, 0xD8DEE9, 0x82AAFF, 0x4FD6BE, 0xA8D88A, 0xF7A06C, 0x6B7A90,
        0x253049, 0x181F2C, 0x56627A, 0xC8D2E4, 0x4A1C26, 0xFF6A6A, 0x05080E, 0xC8D2E4};

    /** Ступени масштаба: 50% и 75% - сжатие мелкого шрифта; дальше шрифты телефона. */
    private static final String[] SCALE_NAMES = {"50%", "75%", "шрифт мелкий", "шрифт средний", "шрифт крупный"};
    private static int scale = 2;
    private static int orient;           // 0 - обычно, 1 - телефон повёрнут влево, 2 - вправо
    private static boolean dark;
    private static boolean loaded;

    private static final Font FB = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
    private static final Font FS = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);

    private final Display display;
    private final Host host;
    private final String title;
    private final boolean editable;
    CodeText code;
    int cur;                       // строка курсора
    private int top;               // первая видимая строка
    private int hx;                // сдвиг вбок в пикселях (до сжатия)
    private int mark = -1;         // строка с ошибкой
    private String markText;       // что не так (показывается, пока курсор на ней)
    private String status;
    private String lastFind;
    private int repeats;           // удержание клавиши: шаг растёт
    private int[] members;         // строки заголовков классов и методов
    private int[] pal = LIGHT;
    private Font font = FS;

    private Image buf;             // повёрнутый экран
    private Image frame;           // страница до сжатия (50%, 75%)

    // ---- кэш области кода (замер на телефоне: drawString ~1,6 мс, а подсветка - это 5-10
    // вызовов на строку). Курсор сдвинулся - перерисовать две строки; экран прокрутился -
    // сдвинуть картинку и дорисовать открывшиеся строки; правка текста, шрифт, тема,
    // сдвиг вбок - всё заново.
    private Image page;
    private int pageTop = -1;
    private int pageCur = -1;
    private int pageMark = -1;
    private int pageHx;
    private int pageGw;
    private CodeText pageCode;
    private int[] pagePal;
    private int pageFont = -1;
    private boolean noCopyArea;
    boolean cacheOff;              // для замера и проверок: «как было», всё заново
    int fullRenders;
    int rowRenders;
    private Image topBar;
    private Image botBar;

    // ---- кэш строк: каждая строка рисуется системным текстом один раз, но запоминаются
    // не цвета, а номера цветов палитры (по пикселю). Строка на экране собирается из них
    // циклом в нужных цветах (курсор, ошибка, тема) и выводится одним drawRGB.
    private static final int LINES = 48;
    private static final int[] IDX = new int[16];   // «цвет» = номер палитры в красном канале (точен в RGB565)

    static {
        for (int k = 0; k < IDX.length; k++) {
            IDX[k] = k * 8 << 16;
        }
    }

    private final int[] cLine = new int[LINES];
    private final int[] cStamp = new int[LINES];
    private final byte[][] cMask = new byte[LINES][];
    private final int[] cMw = new int[LINES];        // ширина маски строки (вся строка, без сдвига вбок)
    private int lastMw;
    private static final int MAX_MW = 1400;          // длиннее - обрезаем (строки кода редко такие)
    private int stamp;
    private CodeText maskCode;
    private int maskFont = -1;
    private int maskHx;
    private int maskW;
    private int maskGw;
    private int maskLh;
    private Image scratch;
    private int[] scratchRgb;
    private int[] rowBuf;
    int masksMade;                 // для замера: сколько строк нарисовано системным текстом
    int partialRepaints;           // сколько раз обновили только часть экрана
    private String topKey;
    private String botKey;
    private String posShown;
    private int posW;

    private List menu;
    private List outline;
    private TextBox ask;
    private Form help;
    private boolean askFind;
    private TextBox lineBox;           // правка одной строки
    private int lineAt;
    private boolean lineInsert;
    private final Vector undo = new Vector();
    private final Command cDone = new Command("Готово", Command.OK, 1);
    private final Command cMore = new Command("Ещё строка ниже", Command.SCREEN, 2);
    private final Command cDelLine = new Command("Удалить строку", Command.SCREEN, 3);
    private final Command cWord = new Command("Вставить слово", Command.SCREEN, 4);
    private List wordList;
    private String[] words;

    /** Частые вызовы MIDP и Java - их долго набирать на T9. */
    static final String[] API = {
        "g.setColor(", "g.fillRect(", "g.drawRect(", "g.drawLine(", "g.drawString(", "g.fillArc(",
        "g.drawImage(", "g.setFont(", "getWidth()", "getHeight()", "repaint();", "serviceRepaints();",
        "Graphics.TOP | Graphics.LEFT", "getGameAction(", "System.out.println(", "Integer.parseInt(",
        "String.valueOf(", "Thread.sleep(", "System.currentTimeMillis()", "new Random()", "nextInt(",
        "Math.abs(", "Math.max(", "Math.min(", "public void ", "private int ", "return ", "while (",
        "for (int i = 0; i < ", "if (", "} else {", "new int[", "length", "synchronized (this) {",
    };
    private final Command cOk = new Command("OK", Command.OK, 1);
    private final Command cBack = new Command("Назад", Command.BACK, 1);

    CodeView(Display display, Host host, String title, String text, boolean editable) {
        this.display = display;
        this.host = host;
        this.title = title;
        this.editable = editable;
        this.code = new CodeText(text);
        setFullScreenMode(true);
        loadPrefs();
    }

    // ---------- настройки ----------

    private static void loadPrefs() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            String s = Store.getSetting("codeview");
            if (s != null && s.length() >= 5) {
                scale = Math.min(4, Math.max(0, s.charAt(0) - '0'));
                orient = Math.min(2, Math.max(0, s.charAt(2) - '0'));
                dark = s.charAt(4) == '1';
            }
        } catch (Throwable e) {
            // нет хранилища - значения по умолчанию
        }
    }

    private static void savePrefs() {
        try {
            Store.setSetting("codeview", scale + "," + orient + "," + (dark ? 1 : 0));
        } catch (Throwable e) {
            // не сохранилось - останется до выхода
        }
    }

    private int zoom() {
        return scale == 0 ? 50 : scale == 1 ? 75 : 100;
    }

    private Font textFont() {
        int size = scale == 3 ? Font.SIZE_MEDIUM : scale == 4 ? Font.SIZE_LARGE : Font.SIZE_SMALL;
        return Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, size);
    }

    // ---------- размеры (логический экран: с учётом поворота) ----------

    private int lw() {
        return orient == 0 ? getWidth() : getHeight();
    }

    private int lh() {
        return orient == 0 ? getHeight() : getWidth();
    }

    private int barH() {
        return FB.getHeight() + 3;
    }

    private int lineH() {
        return font.getHeight() + 1;
    }

    /** Сколько строк кода видно (с учётом сжатия). */
    private int rows() {
        int area = lh() - 2 * barH();
        return Math.max(1, area * 100 / zoom() / lineH());
    }

    void setText(String text) {
        code = new CodeText(text);
        members = null;
        goTo(cur);
    }

    void markLine(int line) {
        markLine(line, null);
    }

    void markLine(int line, String why) {
        mark = line;
        markText = why;
        goTo(line);
    }

    void goTo(int line) {
        cur = Math.max(0, Math.min(line, code.size() - 1));
        int rows = rows();
        if (cur < top || cur >= top + rows) {
            top = Math.max(0, cur - rows / 3);
        }
        repaint();
    }

    private void moveCursor(int d) {
        cur = Math.max(0, Math.min(cur + d, code.size() - 1));
        if (cur < top) {
            top = cur;
        } else if (cur >= top + rows()) {
            top = cur - rows() + 1;
        }
    }

    // ---------- методы ----------

    /** Заголовки классов и методов: строки глубины 0-1 со скобкой или словом class. */
    private int[] members() {
        if (members == null) {
            Vector v = new Vector();
            for (int i = 0; i < code.size(); i++) {
                if (code.depth[i] > 1 || code.inComment[i]) {
                    continue;
                }
                String t = code.lines[i].trim();
                if (t.length() == 0 || t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
                        || t.startsWith("@") || t.startsWith("}") || t.startsWith("import ")
                        || t.startsWith("package ") || t.endsWith(";")) {
                    continue;
                }
                if (t.indexOf('(') > 0 || t.indexOf("class ") >= 0 || t.indexOf("interface ") >= 0) {
                    v.addElement(new Integer(i));
                }
            }
            members = new int[v.size()];
            for (int i = 0; i < members.length; i++) {
                members[i] = ((Integer) v.elementAt(i)).intValue();
            }
        }
        return members;
    }

    private void jumpMember(int dir) {
        int[] m = members();
        int to = -1;
        if (dir > 0) {
            for (int i = 0; i < m.length && to < 0; i++) {
                if (m[i] > cur) {
                    to = m[i];
                }
            }
        } else {
            for (int i = m.length - 1; i >= 0 && to < 0; i--) {
                if (m[i] < cur) {
                    to = m[i];
                }
            }
        }
        if (to < 0) {
            status = dir > 0 ? "дальше методов нет" : "выше методов нет";
        } else {
            cur = to;
            top = Math.max(0, to - 1);
        }
        repaint();
    }

    private void showOutline() {
        int[] m = members();
        outline = new List("Методы и классы", List.IMPLICIT);
        int sel = 0;
        for (int i = 0; i < m.length; i++) {
            String t = code.lines[m[i]].trim();
            int b = t.indexOf('{');
            if (b > 0) {
                t = t.substring(0, b).trim();
            }
            outline.append((code.depth[m[i]] > 0 ? "  " : "") + t, null);
            if (m[i] <= cur) {
                sel = i;
            }
        }
        if (m.length == 0) {
            outline.append("(нет)", null);
        } else {
            outline.setSelectedIndex(sel, true);
        }
        outline.addCommand(cBack);
        outline.setCommandListener(this);
        display.setCurrent(outline);
    }

    // ---------- рисование ----------

    private static boolean keyword(String w) {
        for (int i = 0; i < KEYWORDS.length; i++) {
            if (KEYWORDS[i].equals(w)) {
                return true;
            }
        }
        return false;
    }

    private static boolean idChar(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c > 127;
    }

    /** Одна строка с подсветкой; отступ сжат до 1,5 пикселя на пробел. */
    static void drawLine(Graphics g, Font f, int[] p, String s, int x, int y, boolean inCom, int maxX) {
        int n = s.length();
        int k = 0;
        int spaces = 0;
        while (k < n && (s.charAt(k) == ' ' || s.charAt(k) == '\t')) {
            spaces += s.charAt(k) == '\t' ? 4 : 1;
            k++;
        }
        x += spaces * 3 / 2;
        g.setFont(f);
        while (k < n && x < maxX) {
            int st = k;
            int color;
            char c = s.charAt(k);
            if (inCom) {
                int e = s.indexOf("*/", k);
                k = e < 0 ? n : e + 2;
                inCom = e < 0;
                color = p[CO];
            } else if (c == '/' && k + 1 < n && s.charAt(k + 1) == '/') {
                k = n;
                color = p[CO];
            } else if (c == '/' && k + 1 < n && s.charAt(k + 1) == '*') {
                int e = s.indexOf("*/", k + 2);
                k = e < 0 ? n : e + 2;
                inCom = e < 0;
                color = p[CO];
            } else if (c == '"' || c == '\'') {
                k++;
                while (k < n && s.charAt(k) != c) {
                    if (s.charAt(k) == '\\') {
                        k++;
                    }
                    k++;
                }
                k = Math.min(n, k + 1);
                color = p[ST];
            } else if (c >= '0' && c <= '9') {
                while (k < n && (idChar(s.charAt(k)) || s.charAt(k) == '.')) {
                    k++;
                }
                color = p[NU];
            } else if (idChar(c)) {
                while (k < n && idChar(s.charAt(k))) {
                    k++;
                }
                String w = s.substring(st, k);
                color = keyword(w) ? p[KW] : (c >= 'A' && c <= 'Z' ? p[TY] : p[TX]);
            } else {
                k++;
                while (k < n && !idChar(s.charAt(k)) && s.charAt(k) != '"' && s.charAt(k) != '\''
                        && s.charAt(k) != '/' && s.charAt(k) != ' ') {
                    k++;
                }
                if (k < n && s.charAt(k) == ' ') {
                    k++;
                }
                color = p[TX];
            }
            String part = s.substring(st, k);
            g.setColor(color);
            g.drawString(part, x, y, Graphics.TOP | Graphics.LEFT);
            x += f.stringWidth(part);
        }
    }

    private final Object viewLock = new Object();

    protected void paint(Graphics g) {
        synchronized (viewLock) {
            paint0(g);
        }
    }

    private void paint0(Graphics g) {
        pal = dark ? DARK : LIGHT;
        font = textFont();
        int pw = getWidth();
        int ph = getHeight();
        if (orient == 0) {
            render(g, pw, ph);
            return;
        }
        if (buf == null || buf.getWidth() != ph || buf.getHeight() != pw) {
            buf = null;
            buf = Image.createImage(ph, pw);
        }
        render(buf.getGraphics(), ph, pw);
        g.drawRegion(buf, 0, 0, ph, pw, orient == 1 ? Sprite.TRANS_ROT90 : Sprite.TRANS_ROT270,
                0, 0, Graphics.TOP | Graphics.LEFT);
    }

    /** Логический экран w x h: полоса сверху, код, полоса снизу. */
    private void render(Graphics g, int w, int h) {
        int bh = barH();
        int area = h - 2 * bh;
        int z = zoom();
        if (z == 100 && !cacheOff) {
            renderCached(g, bh, w, area);
            bars(g, w, h, bh);
            return;
        }
        if (z == 100) {
            g.setClip(0, bh, w, area);
            renderCode(g, 0, bh, w, area);
            g.setClip(0, 0, w, h);
        } else {
            int tw = w * 100 / z;
            int th = area * 100 / z;
            if (frame == null || frame.getWidth() != tw || frame.getHeight() != th) {
                frame = null;
                frame = Image.createImage(tw, th);
            }
            renderCode(frame.getGraphics(), 0, 0, tw, th);
            shrink(g, frame, tw, th, w, area, bh);
        }
        // заголовок: имя файла и строка
        g.setColor(pal[BAR]);
        g.fillRect(0, 0, w, bh);
        g.setColor(pal[BTX]);
        g.setFont(FB);
        String pos = (cur + 1) + "/" + code.size();
        g.drawString(pos, w - 2, 1, Graphics.TOP | Graphics.RIGHT);
        g.drawString(ExprCanvas.cut(title, w - FB.stringWidth(pos) - 8, FB), 2, 1, Graphics.TOP | Graphics.LEFT);
        // низ
        int fy = h - bh;
        g.setColor(pal[BAR]);
        g.fillRect(0, fy, w, bh);
        g.setColor(pal[BTX]);
        if (status != null || cur == mark && markText != null) {
            g.setFont(status != null ? FB : FS);
            g.drawString(ExprCanvas.cut(status != null ? status : markText, w - 4, status != null ? FB : FS), 2, fy + 2,
                    Graphics.TOP | Graphics.LEFT);
            status = null;
        } else {
            g.setFont(FB);
            g.drawString("Меню", 2, fy + 2, Graphics.TOP | Graphics.LEFT);
            g.drawString("Назад", w - 2, fy + 2, Graphics.TOP | Graphics.RIGHT);
            g.setFont(FS);
            g.drawString(editable ? "5 изм 0 нов" : "9 методы", w / 2 + 1, fy + 2, Graphics.TOP | Graphics.HCENTER);
        }
    }

    private void renderCode(Graphics g, int x0, int y0, int w, int h) {
        int[] p = pal;
        g.setColor(p[BG]);
        g.fillRect(x0, y0, w, h);
        int lh = lineH();
        int rows = Math.max(1, h / lh);
        int gw = font.stringWidth(String.valueOf(code.size())) + 3;
        g.setColor(p[GUT]);
        g.fillRect(x0, y0, gw, h);
        for (int r = 0; r < rows; r++) {
            if (top + r >= code.size()) {
                break;
            }
            drawRow(g, x0, y0, w, h, r, gw, lh);
        }
        if (code.size() > rows) {
            g.setColor(p[GN]);
            g.fillRect(x0 + w - 2, y0 + h * top / code.size(), 2, Math.max(3, h * rows / code.size()));
        }
    }

    /** Одна строка кода r (от top): фон, поле номеров, подсветка курсора/ошибки, номер, текст. */
    private void drawRow(Graphics g, int x0, int y0, int w, int h, int r, int gw, int lh) {
        int[] p = pal;
        int i = top + r;
        int y = y0 + r * lh;
        g.setClip(x0, y, w, lh);
        g.setColor(p[BG]);
        g.fillRect(x0, y, w, lh);
        g.setColor(p[GUT]);
        g.fillRect(x0, y, gw, lh);
        if (i < code.size()) {
            if (i == cur || i == mark) {
                g.setColor(i == mark ? p[ERR] : p[CUR]);
                g.fillRect(x0 + gw, y, w - gw, lh);
            }
            g.setColor(i == mark ? p[ERN] : i == cur ? p[GNC] : p[GN]);
            g.setFont(font);
            g.drawString(String.valueOf(i + 1), x0 + gw - 2, y, Graphics.TOP | Graphics.RIGHT);
            int cx = Math.max(0, x0 + gw + 1);
            g.setClip(cx, Math.max(y, y0), w - gw - 1, lh);
            drawLine(g, font, p, code.lines[i], x0 + gw + 2 - hx, y, code.inComment[i], x0 + w + 4);
        }
        g.setClip(x0, y0, w, h);
        rowRenders++;
    }

    /** 100%: область кода из кэша, сдвиг при прокрутке, перерисовка только изменившихся строк. */
    private void renderCached(Graphics g, int y0, int w, int area) {
        if (page == null || page.getWidth() != w || page.getHeight() != area) {
            page = Image.createImage(w, area);
            pageCode = null;
        }
        Graphics pg = page.getGraphics();
        int[] p = pal;
        int lh = lineH();
        int rows = Math.max(1, area / lh);
        int gw = font.stringWidth(String.valueOf(code.size())) + 3;
        int fk = font.getFace() | font.getSize() << 8 | font.getStyle() << 16;   // getFont - каждый раз новый объект
        boolean full = noCopyArea || pageCode != code || pagePal != p || pageFont != fk || pageHx != hx
                || pageGw != gw || pageTop < 0;
        if (maskCode != code || maskFont != fk || maskGw != gw || maskLh != lh) {
            for (int c = 0; c < LINES; c++) {
                cLine[c] = -1;              // текст, шрифт или сдвиг другие - старые строки не годятся
            }
            maskCode = code;
            maskFont = fk;
            maskHx = hx;
            maskW = w;
            maskGw = gw;
            maskLh = lh;
        }
        if (!full && top != pageTop) {
            int d = top - pageTop;
            int ad = d < 0 ? -d : d;
            if (ad >= rows) {
                full = true;
            } else {
                try {
                    if (d > 0) {
                        pg.copyArea(0, ad * lh, w, area - ad * lh, 0, 0, Graphics.TOP | Graphics.LEFT);
                        for (int r = rows - ad; r < rows; r++) {
                            composeRow(pg, w, r, gw, lh);
                        }
                    } else {
                        pg.copyArea(0, 0, w, area - ad * lh, 0, ad * lh, Graphics.TOP | Graphics.LEFT);
                        for (int r = 0; r < ad; r++) {
                            composeRow(pg, w, r, gw, lh);
                        }
                    }
                    rest(pg, w, area, rows, gw, lh);
                } catch (Throwable e) {
                    noCopyArea = true;
                    full = true;
                }
            }
        }
        if (full) {
            pg.setClip(0, 0, w, area);
            pg.setColor(p[BG]);
            pg.fillRect(0, 0, w, area);
            for (int r = 0; r < rows; r++) {
                composeRow(pg, w, r, gw, lh);
            }
            rest(pg, w, area, rows, gw, lh);
            fullRenders++;
        } else {
            // подсветка курсора и ошибки: строки, где они были и где стали
            redrawLine(pg, pageCur, w, area, rows, gw, lh);
            redrawLine(pg, pageMark, w, area, rows, gw, lh);
            if (cur != pageCur) {
                redrawLine(pg, cur, w, area, rows, gw, lh);
            }
            if (mark != pageMark) {
                redrawLine(pg, mark, w, area, rows, gw, lh);
            }
        }
        pageCode = code;
        pagePal = p;
        pageFont = fk;
        pageHx = hx;
        pageGw = gw;
        pageTop = top;
        pageCur = cur;
        pageMark = mark;
        g.drawImage(page, 0, y0, Graphics.TOP | Graphics.LEFT);
        if (code.size() > rows) {
            g.setColor(p[GN]);
            g.fillRect(w - 2, y0 + area * top / code.size(), 2, Math.max(3, area * rows / code.size()));
        }
    }

    private void redrawLine(Graphics pg, int line, int w, int area, int rows, int gw, int lh) {
        int r = line - top;
        if (line >= 0 && r >= 0 && r < rows) {
            composeRow(pg, w, r, gw, lh);
        }
    }

    /** Строка r из маски: фон по состоянию (обычная, курсор, ошибка), поле номеров, цвета темы. */
    private void composeRow(Graphics pg, int w, int r, int gw, int lh) {
        int n = w * lh;
        if (rowBuf == null || rowBuf.length < n) {
            rowBuf = new int[n];
        }
        int[] out = rowBuf;
        int[] p = pal;
        int i = top + r;
        int gut = p[GUT];
        if (i >= code.size()) {
            int bg = p[BG];
            for (int y = 0, j = 0; y < lh; y++) {
                for (int x = 0; x < w; x++, j++) {
                    out[j] = x < gw ? gut : bg;
                }
            }
        } else {
            byte[] m = mask(i, gw, lh);
            int mw = lastMw;
            int bg = i == mark ? p[ERR] : i == cur ? p[CUR] : p[BG];
            int num = i == mark ? p[ERN] : i == cur ? p[GNC] : p[GN];
            int sh = hx;
            for (int y = 0, j = 0; y < lh; y++) {
                int row = y * mw;
                for (int x = 0; x < w; x++, j++) {
                    // поле номеров и колонка за ним не сдвигаются, текст - на hx
                    int c = x <= gw ? x : x + sh;
                    int k = c < mw ? m[row + c] : 0;
                    out[j] = k == 0 ? (x < gw ? gut : bg) : k == GN ? num : p[k];
                }
            }
        }
        pg.drawRGB(out, 0, w, 0, r * lh, w, lh, false);
        rowRenders++;
    }

    /** Маска строки i: номер цвета палитры в каждом пикселе (0 - фон). Из кэша или рисуется один раз. */
    /**
     * Маска строки i во всю её длину (без сдвига вбок): номер цвета палитры в каждом пикселе.
     * Сдвиг вбок - только другое смещение при сборке, без рисования текстом. Ширина - в lastMw.
     */
    private byte[] mask(int i, int gw, int lh) {
        int victim = 0;
        for (int c = 0; c < LINES; c++) {
            if (cLine[c] == i) {
                cStamp[c] = ++stamp;
                lastMw = cMw[c];
                return cMask[c];
            }
            if (cStamp[c] < cStamp[victim] || cLine[c] < 0 && cLine[victim] >= 0) {
                victim = c;
            }
        }
        String line = code.lines[i];
        int mw = Math.min(MAX_MW, gw + 4 + font.stringWidth(line) + font.charWidth('W'));
        if (scratch == null || scratch.getWidth() < mw || scratch.getHeight() != lh) {
            scratch = null;
            scratch = Image.createImage(Math.max(mw, 256), lh);
            scratchRgb = new int[Math.max(mw, 256) * lh];
        }
        Graphics s = scratch.getGraphics();
        s.setColor(0);
        s.fillRect(0, 0, mw, lh);
        s.setColor(IDX[GN]);
        s.setFont(font);
        s.drawString(String.valueOf(i + 1), gw - 2, 0, Graphics.TOP | Graphics.RIGHT);
        int cx = Math.max(0, gw + 1);
        s.setClip(cx, 0, mw - cx, lh);
        drawLine(s, font, IDX, line, gw + 2, 0, code.inComment[i], mw + 4);
        scratch.getRGB(scratchRgb, 0, mw, 0, 0, mw, lh);
        byte[] m = cMask[victim];
        if (m == null || m.length != mw * lh) {
            m = new byte[mw * lh];
        }
        for (int j = 0; j < m.length; j++) {
            m[j] = (byte) (scratchRgb[j] >> 19 & 31);
        }
        cLine[victim] = i;
        cMask[victim] = m;
        cMw[victim] = mw;
        cStamp[victim] = ++stamp;
        lastMw = mw;
        masksMade++;
        return m;
    }

    /** Остаток снизу (меньше строки): фон и поле номеров. */
    private void rest(Graphics pg, int w, int area, int rows, int gw, int lh) {
        int y = rows * lh;
        if (y < area) {
            pg.setClip(0, y, w, area - y);
            pg.setColor(pal[BG]);
            pg.fillRect(0, y, w, area - y);
            pg.setColor(pal[GUT]);
            pg.fillRect(0, y, gw, area - y);
            pg.setClip(0, 0, w, area);
        }
    }

    /** Полосы сверху и снизу картинками: перерисовка, только когда меняется их текст. */
    private void bars(Graphics g, int w, int h, int bh) {
        String pos = (cur + 1) + "/" + code.size();
        String tk = title + '|' + w + '|' + bh + '|' + code.size() + (pal == DARK ? "d" : "l");
        if (topBar == null || !tk.equals(topKey)) {
            if (topBar == null || topBar.getWidth() != w || topBar.getHeight() != bh) {
                topBar = Image.createImage(w, bh);
            }
            Graphics t = topBar.getGraphics();
            t.setColor(pal[BAR]);
            t.fillRect(0, 0, w, bh);
            t.setColor(pal[BTX]);
            t.setFont(FB);
            posW = FB.stringWidth(code.size() + "/" + code.size());
            t.drawString(ExprCanvas.cut(title, w - posW - 8, FB), 2, 1, Graphics.TOP | Graphics.LEFT);
            topKey = tk;
            posShown = null;
        }
        if (!pos.equals(posShown)) {
            Graphics t = topBar.getGraphics();
            t.setColor(pal[BAR]);
            t.fillRect(w - posW - 4, 0, posW + 4, bh);
            t.setColor(pal[BTX]);
            t.setFont(FB);
            t.drawString(pos, w - 2, 1, Graphics.TOP | Graphics.RIGHT);
            posShown = pos;
        }
        g.drawImage(topBar, 0, 0, Graphics.TOP | Graphics.LEFT);
        int fy = h - bh;
        boolean markNow = cur == mark && markText != null;
        String bk = (status != null ? "s" + status : markNow ? "m" + markText : editable ? "e" : "v")
                + '|' + w + '|' + bh + (pal == DARK ? "d" : "l");
        if (botBar == null || !bk.equals(botKey)) {
            if (botBar == null || botBar.getWidth() != w || botBar.getHeight() != bh) {
                botBar = Image.createImage(w, bh);
            }
            Graphics b = botBar.getGraphics();
            b.setColor(pal[BAR]);
            b.fillRect(0, 0, w, bh);
            b.setColor(pal[BTX]);
            if (status != null || markNow) {
                b.setFont(status != null ? FB : FS);
                b.drawString(ExprCanvas.cut(status != null ? status : markText, w - 4, status != null ? FB : FS), 2, 2,
                        Graphics.TOP | Graphics.LEFT);
            } else {
                b.setFont(FB);
                b.drawString("Меню", 2, 2, Graphics.TOP | Graphics.LEFT);
                b.drawString("Назад", w - 2, 2, Graphics.TOP | Graphics.RIGHT);
                b.setFont(FS);
                b.drawString(editable ? "5 изм 0 нов" : "9 методы", w / 2 + 1, 2, Graphics.TOP | Graphics.HCENTER);
            }
            botKey = bk;
        }
        status = null;
        g.drawImage(botBar, 0, fy, Graphics.TOP | Graphics.LEFT);
    }

    /** Сжатие с усреднением (как в просмотре Справочника): пиксель экрана = среднее блока. */
    private static void shrink(Graphics g, Image src, int sw, int sh, int dw, int dh, int oy) {
        int[] row = new int[sw];
        int[] acc = new int[dw * 3];
        int[] cnt = new int[dw];
        int[] out = new int[dw];
        int[] col = new int[sw];
        for (int x = 0; x < sw; x++) {
            col[x] = x * dw / sw;
        }
        for (int dy = 0; dy < dh; dy++) {
            int y0 = dy * sh / dh;
            int y1 = (dy + 1) * sh / dh;
            if (y1 <= y0) {
                y1 = y0 + 1;
            }
            for (int i = 0; i < dw; i++) {
                acc[3 * i] = 0;
                acc[3 * i + 1] = 0;
                acc[3 * i + 2] = 0;
                cnt[i] = 0;
            }
            for (int y = y0; y < y1 && y < sh; y++) {
                src.getRGB(row, 0, sw, 0, y, sw, 1);
                for (int x = 0; x < sw; x++) {
                    int dx = col[x];
                    int px = row[x];
                    acc[3 * dx] += (px >> 16) & 255;
                    acc[3 * dx + 1] += (px >> 8) & 255;
                    acc[3 * dx + 2] += px & 255;
                    cnt[dx]++;
                }
            }
            for (int i = 0; i < dw; i++) {
                int c = cnt[i] > 0 ? cnt[i] : 1;
                out[i] = 0xFF000000 | ((acc[3 * i] / c) << 16) | ((acc[3 * i + 1] / c) << 8) | (acc[3 * i + 2] / c);
            }
            g.drawRGB(out, 0, dw, 0, oy + dy, dw, 1, false);
        }
    }

    // ---------- правка по строкам ----------

    /** Запомнить текст до правки (до 5 шагов). */
    void pushUndo(String text) {
        undo.addElement(text);
        if (undo.size() > 5) {
            undo.removeElementAt(0);
        }
    }

    private void change(String before, String after, int line) {
        pushUndo(before);
        host.codeChanged(this, after);
        code = new CodeText(after);
        members = null;
        goTo(line);
    }

    /** Изменить строку i или вставить новую после неё. Пробелы в начале набирать не нужно. */
    private void editLine(int i, boolean insert) {
        if (!editable) {
            status = "только просмотр";
            repaint();
            return;
        }
        lineAt = i;
        lineInsert = insert;
        String text = insert ? "" : (code.inComment[i] ? code.lines[i] : code.lines[i].trim());
        String prev = insert ? code.lines[i].trim() : i > 0 ? code.lines[i - 1].trim() : "";
        String head = insert ? "Новая после " + (i + 1) : "Строка " + (i + 1);
        if (prev.length() > 0) {
            head += ": " + (prev.length() > 24 ? prev.substring(0, 24) + ".." : prev);
        }
        lineBox = new TextBox(head, "", Math.min(1000, JavacMidlet.editLimit()), TextField.ANY);
        try {
            lineBox.setString(text);
        } catch (IllegalArgumentException e) {
            lineBox = null;
            status = "строка длиннее поля - через метод";
            repaint();
            return;
        }
        lineBox.addCommand(cDone);
        lineBox.addCommand(cMore);
        lineBox.addCommand(cWord);
        if (!insert) {
            lineBox.addCommand(cDelLine);
        }
        lineBox.addCommand(cBack);
        lineBox.setCommandListener(this);
        display.setCurrent(lineBox);
    }

    private static String[] splitLines(String s) {
        Vector v = new Vector();
        int p = 0;
        while (true) {
            int e = s.indexOf('\n', p);
            if (e < 0) {
                v.addElement(s.substring(p));
                break;
            }
            v.addElement(s.substring(p, e));
            p = e + 1;
        }
        String[] a = new String[v.size()];
        v.copyInto(a);
        return a;
    }

    private void lineCommand(Command c) {
        TextBox box = lineBox;
        lineBox = null;
        display.setCurrent(this);
        if (c == cBack) {
            repaint();
            return;
        }
        String before = code.join(0, code.size());
        if (c == cDelLine) {
            change(before, code.edit(lineAt, lineAt + 1, new String[0]), Math.max(0, lineAt - 1));
            status = "строка удалена (меню - отменить)";
            return;
        }
        String typed = box.getString();
        String[] parts = splitLines(typed);
        int a = lineInsert ? lineAt + 1 : lineAt;
        int b = lineInsert ? lineAt + 1 : lineAt + 1;
        boolean same = !lineInsert && parts.length == 1 && typed.trim().equals(code.lines[lineAt].trim());
        int last = a + parts.length - 1;
        if (!same) {
            change(before, code.edit(a, b, parts), last);
        } else {
            goTo(lineAt);
        }
        if (c == cMore) {
            editLine(last, true);       // сразу следующая строка
        }
    }

    /** Имена из этого файла (чаще - выше), затем частые вызовы MIDP. */
    private void showWords() {
        java.util.Hashtable cnt = new java.util.Hashtable();
        for (int i = 0; i < code.size(); i++) {
            String s = code.lines[i];
            int k = 0;
            while (k < s.length()) {
                char c = s.charAt(k);
                if (c == '"' || c == '/' && k + 1 < s.length() && s.charAt(k + 1) == '/') {
                    break;                          // строки и комментарии не берём
                }
                if (c < 128 && (Character.isLowerCase(c) || Character.isUpperCase(c) || c == '_')) {
                    int st = k;
                    while (k < s.length() && (idChar(s.charAt(k)) && s.charAt(k) < 128)) {
                        k++;
                    }
                    String w = s.substring(st, k);
                    if (w.length() >= 3 && !keyword(w)) {
                        Integer n = (Integer) cnt.get(w);
                        cnt.put(w, new Integer(n == null ? 1 : n.intValue() + 1));
                    }
                } else {
                    k++;
                }
            }
        }
        // сортировка по частоте выбором: слов немного (до сотен)
        java.util.Vector ws = new java.util.Vector();
        java.util.Enumeration en = cnt.keys();
        while (en.hasMoreElements()) {
            ws.addElement(en.nextElement());
        }
        int n = Math.min(40, ws.size());
        words = new String[n + API.length];
        for (int i = 0; i < n; i++) {
            int best = i;
            for (int j = i + 1; j < ws.size(); j++) {
                if (((Integer) cnt.get(ws.elementAt(j))).intValue() > ((Integer) cnt.get(ws.elementAt(best))).intValue()) {
                    best = j;
                }
            }
            Object t = ws.elementAt(i);
            ws.setElementAt(ws.elementAt(best), i);
            ws.setElementAt(t, best);
            words[i] = (String) ws.elementAt(i);
        }
        System.arraycopy(API, 0, words, n, API.length);
        wordList = new List("Вставить слово", List.IMPLICIT, words, null);
        wordList.addCommand(cBack);
        wordList.setCommandListener(this);
        display.setCurrent(wordList);
    }

    private void undoLast() {
        if (undo.size() == 0) {
            status = "отменять нечего";
            repaint();
            return;
        }
        String t = (String) undo.lastElement();
        undo.removeElementAt(undo.size() - 1);
        host.codeChanged(this, t);
        code = new CodeText(t);
        members = null;
        goTo(cur);
        status = "отменено (ещё " + undo.size() + ")";
    }

    // ---------- действия ----------

    private void editPiece() {
        if (!editable) {
            status = "только просмотр";
            repaint();
            return;
        }
        int[] r = code.fragment(cur, JavacMidlet.editLimit());
        host.codeEdit(this, r[0], r[1]);
    }

    private void findNext() {
        if (lastFind == null || lastFind.length() == 0) {
            askText(true);
            return;
        }
        int i = code.find(lastFind, cur);
        if (i < 0) {
            status = "нет «" + lastFind + "»";
        } else {
            if (i <= cur) {
                status = "с начала: строка " + (i + 1);
            }
            goTo(i);
        }
        repaint();
    }

    private void askText(boolean find) {
        askFind = find;
        ask = new TextBox(find ? "Найти" : "К строке (1-" + code.size() + ")", find && lastFind != null
                ? lastFind : "", find ? 40 : 6, find ? TextField.ANY : TextField.NUMERIC);
        ask.addCommand(cOk);
        ask.addCommand(cBack);
        ask.setCommandListener(this);
        display.setCurrent(ask);
    }

    private void setScale(int s) {
        if (s < 0 || s > 4) {
            status = s < 0 ? "мельче нельзя" : "крупнее нельзя";
            repaint();
            return;
        }
        scale = s;
        savePrefs();
        font = textFont();
        goTo(cur);
        status = "масштаб: " + SCALE_NAMES[s];
        repaint();
    }

    private void rotate() {
        orient = (orient + 1) % 3;
        savePrefs();
        buf = null;
        goTo(cur);
        status = orient == 0 ? "экран прямо" : orient == 1 ? "экран: телефон влево" : "экран: телефон вправо";
        repaint();
    }

    private void showMenu() {
        menu = new List("Код", List.IMPLICIT);
        if (editable) {
            menu.append("Запустить проект", null);
            menu.append("Изменить строку (5)", null);
            menu.append("Новая строка ниже (0)", null);
            menu.append("Удалить строку", null);
            menu.append("Изменить метод целиком", null);
            menu.append("Изменить весь файл", null);
            menu.append("Выровнять отступы", null);
            menu.append("Отменить" + (undo.size() > 0 ? " (" + undo.size() + ")" : ""), null);
        }
        menu.append("Методы и классы (9)", null);
        menu.append("Найти...", null);
        menu.append(editable ? "Найти дальше" : "Найти дальше (0)", null);
        menu.append("К строке...", null);
        menu.append("Крупнее (#)", null);
        menu.append("Мельче (*)", null);
        menu.append("Повернуть экран (7)", null);
        menu.append(dark ? "Светлая тема" : "Тёмная тема", null);
        menu.append("Клавиши", null);
        menu.append("Назад", null);
        menu.addCommand(cBack);
        menu.setCommandListener(this);
        display.setCurrent(menu);
    }

    private void showHelp() {
        help = new Form("Клавиши");
        help.append("2/8 - строка (удержание ускоряет)\n4/6 - сдвиг вбок\n"
                + (editable ? "5 - изменить строку, 0 - новая строка ниже. Пробелы в начале не нужны: "
                + "отступ ставится сам по скобкам { }. Начни строку с пробела - останется как набрана.\n"
                + "В поле ввода: «Ещё строка ниже» - сохранить и сразу набирать следующую.\n" : "")
                + "1/3 - предыдущий/следующий метод\n9 - список методов\n"
                + "* / # - мельче / крупнее (50%, 75%, шрифты)\n7 - повернуть экран\n"
                + (editable ? "" : "0 - найти дальше\n") + "левая - меню, правая - назад\n\n"
                + "Поле ввода телефона вмещает около 5000 символов, поэтому большой файл правится "
                + "кусками: метод целиком или строки вокруг курсора.");
        help.addCommand(cBack);
        help.setCommandListener(this);
        display.setCurrent(help);
    }

    public void commandAction(Command c, Displayable d) {
        if (d == lineBox && c == cWord) {
            showWords();
            return;
        }
        if (d == lineBox) {
            lineCommand(c);
            return;
        }
        if (d == wordList) {
            int i = wordList.getSelectedIndex();
            if (c != cBack && i >= 0 && lineBox != null) {
                try {
                    lineBox.insert(words[i], lineBox.getCaretPosition());
                } catch (IllegalArgumentException e) {
                    // не влезло в поле - оставить как было
                }
            }
            wordList = null;
            display.setCurrent(lineBox != null ? (Displayable) lineBox : this);
            return;
        }
        if (d == ask) {
            display.setCurrent(this);
            if (c == cOk) {
                String s = ask.getString().trim();
                if (askFind) {
                    lastFind = s;
                    findNext();
                } else if (s.length() > 0) {
                    try {
                        goTo(Integer.parseInt(s) - 1);
                    } catch (NumberFormatException e) {
                        status = "нужен номер строки";
                    }
                }
            }
            ask = null;
            repaint();
            return;
        }
        if (d == outline) {
            display.setCurrent(this);
            int[] m = members();
            int i = outline.getSelectedIndex();
            if (c != cBack && i >= 0 && i < m.length) {
                cur = m[i];
                top = Math.max(0, cur - 1);
            }
            outline = null;
            repaint();
            return;
        }
        if (d == help) {
            help = null;
            display.setCurrent(this);
            return;
        }
        if (d == menu) {
            display.setCurrent(this);
            if (c == cBack) {
                return;
            }
            String item = menu.getString(menu.getSelectedIndex());
            menu = null;
            if (item.startsWith("Запустить")) {
                host.codeRun(this);
            } else if (item.startsWith("Изменить строку")) {
                editLine(cur, false);
            } else if (item.startsWith("Новая строка")) {
                editLine(cur, true);
            } else if (item.startsWith("Удалить строку")) {
                lineAt = cur;
                lineBox = null;
                String before = code.join(0, code.size());
                change(before, code.edit(cur, cur + 1, new String[0]), Math.max(0, cur - 1));
                status = "строка удалена (меню - отменить)";
            } else if (item.startsWith("Изменить метод")) {
                editPiece();
            } else if (item.startsWith("Выровнять")) {
                String before = code.join(0, code.size());
                String after = code.reindent();
                if (after.equals(before)) {
                    status = "отступы уже ровные";
                    repaint();
                } else {
                    change(before, after, cur);
                    status = "отступы выровнены (меню - отменить)";
                }
            } else if (item.startsWith("Отменить")) {
                undoLast();
            } else if (item.startsWith("Изменить весь")) {
                int len = code.chars(0, code.size());
                if (len > JavacMidlet.editLimit()) {
                    status = "файл " + len + " симв., поле до " + JavacMidlet.editLimit();
                    repaint();
                } else {
                    host.codeEdit(this, 0, code.size());
                }
            } else if (item.startsWith("Методы")) {
                showOutline();
            } else if (item.startsWith("Найти дальше")) {
                findNext();
            } else if (item.startsWith("Найти")) {
                askText(true);
            } else if (item.startsWith("К строке")) {
                askText(false);
            } else if (item.startsWith("Крупнее")) {
                setScale(scale + 1);
            } else if (item.startsWith("Мельче")) {
                setScale(scale - 1);
            } else if (item.startsWith("Повернуть")) {
                rotate();
            } else if (item.endsWith("тема")) {
                dark = !dark;
                savePrefs();
                repaint();
            } else if (item.startsWith("Клавиши")) {
                showHelp();
            } else {
                host.codeBack(this);
            }
        }
    }

    // ---------- клавиши ----------

    private static final int D_NONE = 0, D_UP = 1, D_DOWN = 2, D_LEFT = 3, D_RIGHT = 4;

    private int dir(int code) {
        int a;
        try {
            a = getGameAction(code);
        } catch (IllegalArgumentException e) {
            return D_NONE;
        }
        int d = a == UP ? D_UP : a == DOWN ? D_DOWN : a == LEFT ? D_LEFT : a == RIGHT ? D_RIGHT : D_NONE;
        // экран повёрнут - стрелки тоже (как в просмотре Справочника)
        if (orient == 1) {
            return d == D_UP ? D_LEFT : d == D_DOWN ? D_RIGHT : d == D_LEFT ? D_DOWN : d == D_RIGHT ? D_UP : d;
        }
        if (orient == 2) {
            return d == D_UP ? D_RIGHT : d == D_DOWN ? D_LEFT : d == D_LEFT ? D_UP : d == D_RIGHT ? D_DOWN : d;
        }
        return d;
    }

    // Замер на телефоне: экран принимает картинку строками - полный кадр 12 мс,
    // полоса 128x16 - 1,5 мс. Курсор сдвинулся без прокрутки - обновить только строки,
    // где он был и где стал, и полосу сверху (номер строки).
    private void step(int d, int n) {
        if ((d == D_UP || d == D_DOWN) && orient == 0 && zoom() == 100) {
            int oldCur = cur;
            int oldTop = top;
            moveCursor(d == D_UP ? -n : n);
            if (top == oldTop && cur != oldCur && mark < 0) {
                int lh = lineH();
                int bh = barH();
                int a = Math.min(oldCur, cur) - top;
                int b = Math.max(oldCur, cur) - top;
                int w = getWidth();
                repaint(0, 0, w, bh);                           // «строка/всего»
                if (b - a <= 3) {
                    repaint(0, bh + a * lh, w, (b - a + 1) * lh);
                } else {
                    repaint(0, bh + a * lh, w, lh);
                    repaint(0, bh + b * lh, w, lh);
                }
                partialRepaints++;
                return;
            }
            repaint();
            return;
        }
        if (d == D_UP) {
            moveCursor(-n);
        } else if (d == D_DOWN) {
            moveCursor(n);
        } else if (d == D_LEFT) {
            hx = Math.max(0, hx - 30 * n);
        } else if (d == D_RIGHT) {
            hx += 30 * n;
        }
        repaint();
    }

    protected void keyPressed(int k) {
        repeats = 0;
        if (k == BlockCanvas.KEY_LSOFT) {
            showMenu();
            return;
        }
        if (k == BlockCanvas.KEY_RSOFT) {
            host.codeBack(this);
            return;
        }
        switch (k) {
            case KEY_NUM1:
                jumpMember(-1);
                return;
            case KEY_NUM3:
                jumpMember(1);
                return;
            case KEY_NUM5:
                editLine(cur, false);
                return;
            case KEY_NUM7:
                rotate();
                return;
            case KEY_NUM9:
                showOutline();
                return;
            case KEY_NUM0:
                if (editable) {
                    editLine(cur, true);
                } else {
                    findNext();
                }
                return;
            case KEY_STAR:
                setScale(scale - 1);
                return;
            case KEY_POUND:
                setScale(scale + 1);
                return;
            default:
                break;
        }
        int a;
        try {
            a = getGameAction(k);
        } catch (IllegalArgumentException e) {
            a = 0;
        }
        if (a == FIRE) {
            editLine(cur, false);
            return;
        }
        int d = dir(k);
        synchronized (viewLock) {
            step(d, 1);
        }
        if (d != D_NONE) {
            startHold(d);
        }
    }

    protected void keyRepeated(int k) {
        int d = dir(k);
        if (d != D_NONE) {
            return;                         // удержание ведёт свой поток - ровно, кадр за кадром
        }
        if (d != D_NONE && k != KEY_NUM5) {
            repeats++;
            step(d, Math.min(8, 1 + repeats / 3));   // чем дольше держишь, тем быстрее
        }
    }

    protected void keyReleased(int k) {
        synchronized (holdLock) {
            holdDir = D_NONE;
        }
    }

    protected void hideNotify() {
        synchronized (holdLock) {
            holdDir = D_NONE;
        }
    }

    // ---------- удержание вверх/вниз: свой поток, строка за кадр ----------
    // Повтор клавиши у телефона редкий, а шаг рос до 8 строк - курсор прыгал. Теперь поток
    // сдвигает курсор на строку и ждёт, пока кадр выведен (serviceRepaints): кадр дешёвый
    // (кэш строк), поэтому движение ровное. Чем дольше держишь, тем больше строк за кадр.

    private final Object holdLock = new Object();
    private Thread holdThread;
    private int holdDir = D_NONE;
    private long holdT0;

    private void startHold(int d) {
        synchronized (holdLock) {
            holdDir = d;
            holdT0 = System.currentTimeMillis();
            if (holdThread == null) {
                holdThread = new Thread() {
                    public void run() {
                        holdLoop();
                    }
                };
                holdThread.start();
            }
        }
    }

    private void holdLoop() {
        while (true) {
            int d;
            long held;
            synchronized (holdLock) {
                if (holdDir == D_NONE) {
                    holdThread = null;
                    return;
                }
                d = holdDir;
                held = System.currentTimeMillis() - holdT0;
            }
            if (held < 320 || !isShown()) {
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    // дальше
                }
                if (!isShown()) {
                    synchronized (holdLock) {
                        holdDir = D_NONE;
                    }
                }
                continue;
            }
            int n = held < 1500 ? 1 : held < 3000 ? 2 : 4;
            int before = cur;
            int beforeHx = hx;
            synchronized (viewLock) {
                if (d == D_LEFT || d == D_RIGHT) {
                    // вбок - плавно по пикселям: 6, 12, 24 за кадр
                    hx = d == D_LEFT ? Math.max(0, hx - 6 * n) : Math.min(MAX_MW, hx + 6 * n);
                    repaint();
                } else {
                    step(d, n);
                }
            }
            if (cur == before && hx == beforeHx) {
                synchronized (holdLock) {
                    holdDir = D_NONE;           // упёрлись в начало или конец файла
                }
                continue;
            }
            serviceRepaints();
        }
    }
}
