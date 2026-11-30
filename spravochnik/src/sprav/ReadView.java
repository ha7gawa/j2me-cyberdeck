package sprav;

import java.util.Timer;
import java.util.TimerTask;
import java.util.Vector;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.game.Sprite;

/**
 * Экран чтения главы. Разметка исходного текста:
 *   # Заголовок          ## Подзаголовок
 *   - пункт списка       > важное замечание
 *   ``` ... ```          блок кода (моноширинный)
 *   пустая строка        конец абзаца
 * Позиция хранится как номер блока, поэтому не зависит от шрифта
 * и ориентации экрана.
 *
 * Альбомный режим: всё рисуется в картинку размером H x W,
 * которая выводится на экран повёрнутой на 90 градусов.
 * Направления джойстика поворачиваются вместе с текстом.
 *
 * Карта главы: каждая строка показана полоской высотой 1-3 точки,
 * заголовки подписаны, рамка показывает видимую часть.
 */
final class ReadView extends Canvas {

    static final byte BLANK = 0;
    static final byte H1 = 1;
    static final byte H2 = 2;
    static final byte P = 3;
    static final byte LI = 4;
    static final byte CODE = 5;
    static final byte NOTE = 6;
    static final byte IMG = 7;      // картинка: первая строка блока («!img ref подпись»)
    static final byte IMGC = 8;     // продолжение картинки (пустые строки под её высоту)

    private static final int KEY_LSOFT = -6;
    private static final int KEY_RSOFT = -7;

    // логические направления
    private static final int D_NONE = 0;
    private static final int D_UP = 1;
    private static final int D_DOWN = 2;
    private static final int D_LEFT = 3;
    private static final int D_RIGHT = 4;
    private static final int D_FIRE = 5;

    private final ReaderHost m;
    int chapter = -1;

    // исходные блоки
    private final Vector bType = new Vector(); // Byte
    private final Vector bText = new Vector(); // String

    // строки после переноса
    private final Vector lType = new Vector();  // Byte
    private final Vector lText = new Vector();  // String
    private final Vector lBlock = new Vector(); // Integer
    private final Vector lFirst = new Vector(); // Boolean
    private final Vector lWidth = new Vector(); // Integer, ширина текста

    private volatile int top = 0;
    private volatile int off;            // плавная прокрутка: сдвиг верхней строки вверх, в пикселях
    private int pageOff;
    private int visibleEnd = 0;
    private int maxTop = 0;
    private int wrappedW = -1;
    private int wrappedH = -1;
    private int pendingBlock = 0;

    // карта главы
    private boolean mapMode = false;
    private volatile int mapCursor = 0;
    private int mapTop = 0;
    private int mapView = 1;      // сколько строк видно при чтении
    private int mapPpl = 1;       // точек на строку
    private int mapRows = 1;      // сколько строк помещается на карте

    // удержание клавиши
    private Timer timer;
    private int holdDir = D_NONE;
    private long holdStart;
    private int holdTicks;

    private Image buf;

    // ---------- кэш страницы (замер на телефоне: drawString ~1,6 мс каждая) ----------
    // Текст страницы хранится картинкой. Листание на строку - сдвиг картинки (copyArea)
    // и одна новая строка, а не все ~15. Любая смена содержимого или вида - ver++,
    // тогда страница рисуется заново целиком.
    private int ver;
    private Image page;
    private int pageTop = -1;
    private int pageVer = -1;
    private boolean pageDark;
    private boolean noCopyArea;          // телефон не умеет copyArea - всегда целиком
    boolean cacheOff;                    // для замера «как было»: всё целиком, нижняя строка заново
    int fullRenders;                     // для замера: сколько раз рисовали всю страницу
    int stripRenders;                    // и сколько раз - только полосу
    private Image barImg;                // нижняя строка: «Меню ... Назад» один раз, середина - по смене
    private String barKey;
    private String barCenter;
    private int barX0;
    private int barX1;

    // ---------- палитры: светлая и «ночная» (тема Aurora Night) ----------

    private static final int C_BG = 0, C_H1 = 1, C_H2 = 2, C_CODE_BG = 3, C_CODE = 4,
            C_NOTE_BAR = 5, C_NOTE = 6, C_TEXT = 7, C_TRACK = 8, C_THUMB = 9, C_BAR = 10,
            C_BAR_TEXT = 11, M_BG = 12, M_CODE = 13, M_HEAD = 14, M_NOTE = 15, M_TEXT = 16,
            M_LABEL_BG = 17, M_LABEL = 18, M_FRAME = 19;
    private static final int[] LIGHT = {
        0xFFFFFF, 0x003080, 0x000000, 0xECECEC, 0x005000, 0xFF8000, 0x402000, 0x000000,
        0xDDDDDD, 0x777777, 0x202020, 0xFFFFFF,
        0xF4F4F4, 0x9CC59C, 0x2050C0, 0xF0A040, 0xA8A8A8, 0xFFFFFF, 0x0030A0, 0xD00000};
    private static final int[] DARK = {
        0x0D1424, 0x5AA9FF, 0x8FC4FF, 0x16223A, 0x8EE6A8, 0xFFB44D, 0xFFD9A0, 0xDDE6F3,
        0x31466B, 0x5AA9FF, 0x0A101C, 0xC8D6EC,
        0x0D1424, 0x3F8F66, 0x5AA9FF, 0xC08030, 0x4A5D80, 0x0D1424, 0x8FC4FF, 0xFF5A5A};
    private int[] pal = LIGHT;

    void setDark(boolean d) {
        Store.dark = d;
        Store.save();
        diagClear();
        ver++;
        repaint();
    }

    private Font fText;
    private Font fBold;
    private Font fH1;
    private Font fCode;
    private Font fBar;
    private int liIndent;

    ReadView(ReaderHost m) {
        this.m = m;
        setFullScreenMode(true);
        makeFonts();
    }

    private void makeFonts() {
        int[] sizes = {Font.SIZE_SMALL, Font.SIZE_MEDIUM, Font.SIZE_LARGE};
        int sz = sizes[Store.fontSize];
        int big = sizes[Store.fontSize < 2 ? Store.fontSize + 1 : 2];
        fText = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, sz);
        fBold = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, sz);
        fH1 = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, big);
        fCode = Font.getFont(Font.FACE_MONOSPACE, Font.STYLE_PLAIN,
                Font.SIZE_SMALL);
        fBar = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN,
                Font.SIZE_SMALL);
        liIndent = fText.stringWidth("- ");
        fastW = null;
    }

    // Ширина строки = сумма ширин букв (замер: каждое stringWidth и каждая склейка строк
    // дороги). Проверяется на образце: если у шрифта есть кернинг - старый способ.
    private Font[] fastF;
    private int[][] fastW;
    private boolean[] fastOk;
    static final String CALIB = "Съешь же ещё этих мягких французских булок, да выпей чаю. The quick brown fox 0123!";

    static boolean slowWrap;             // для проверок: принудительно старая раскладка

    /** Для проверок: строки после раскладки, по одной на строку («тип|текст»). */
    String dumpLines() {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < lText.size(); i++) {
            sb.append(typeAt(i)).append('|').append((String) lText.elementAt(i)).append('|')
              .append(lWidth.elementAt(i)).append('\n');
        }
        return sb.toString();
    }

    private int[] widths(Font f) {
        if (slowWrap) {
            return null;
        }
        if (fastW == null) {
            fastF = new Font[] {fText, fBold, fH1};
            fastW = new int[3][];
            fastOk = new boolean[3];
            for (int k = 0; k < 3; k++) {
                int[] t = new int[0x500];
                for (int c = 0; c < t.length; c++) {
                    t[c] = -1;
                }
                fastW[k] = t;
                fastOk[k] = sum(t, fastF[k], CALIB, 0, CALIB.length()) == fastF[k].stringWidth(CALIB);
            }
        }
        for (int k = 0; k < 3; k++) {
            if (fastF[k] == f) {
                return fastOk[k] ? fastW[k] : null;
            }
        }
        return null;
    }

    private static int sum(int[] t, Font f, String s, int from, int to) {
        int w = 0;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c < 0x500) {
                int cw = t[c];
                if (cw < 0) {
                    cw = f.charWidth(c);
                    t[c] = cw;
                }
                w += cw;
            } else {
                w += f.charWidth(c);
            }
        }
        return w;
    }

    /** Для самопроверки: сходится ли сумма ширин букв со stringWidth у шрифта текста. */
    boolean fastWidthsOk() {
        return widths(fText) != null;
    }

    // ---------- управление снаружи ----------

    /** Открыть главу ch на блоке block. */
    void open(int ch, int block) {
        String txt;
        try {
            txt = m.chapterText(ch);
        } catch (Exception e) {
            txt = "# Ошибка\nНе удалось открыть главу: " + e;
        }
        diagClear();
        parse(txt);
        chapter = ch;
        mapMode = false;
        reflow(block);
    }

    /** Нижний регистр для латиницы и кириллицы (toLowerCase в CLDC знает только латиницу). */
    static String lower(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) {
            char x = c[i];
            if (x >= 'A' && x <= 'Z' || x >= 'А' && x <= 'Я') {
                c[i] = (char) (x + 32);
            } else if (x >= 'Ѐ' && x <= 'Џ') {
                c[i] = (char) (x + 80);
            }
        }
        return new String(c);
    }

    private String findQ;                 // найденное поиском: к нему встать после раскладки
    private int findNth;
    int findLine = -1;                    // строка с найденным - полоска слева

    /** После open: встать на nth-е (с 0) вхождение q (уже в нижнем регистре) в тексте главы. */
    void findText(String q, int nth) {
        int seen = 0;
        for (int b = 0; b < bText.size(); b++) {
            String s = lower((String) bText.elementAt(b));
            int p = s.indexOf(q);
            while (p >= 0) {
                if (seen == nth || b == bText.size() - 1) {
                    findQ = q;
                    findNth = p;
                    pendingBlock = b;
                    wrappedW = -1;          // при раскладке встанем на блок b и найдём строку
                    ver++;
                    repaint();
                    return;
                }
                seen++;
                p = s.indexOf(q, p + q.length());
            }
        }
        // в разметке вхождений меньше, чем в сыром тексте - встаём на последнее
        for (int b = bText.size() - 1; b >= 0; b--) {
            if (lower((String) bText.elementAt(b)).indexOf(q) >= 0) {
                findQ = q;
                pendingBlock = b;
                wrappedW = -1;
                ver++;
                repaint();
                return;
            }
        }
    }

    /** Перейти к блоку внутри открытой главы. */
    void jumpBlock(int block) {
        mapMode = false;
        top = lineOfBlock(block);
        clampTop();
        repaint();
    }

    /** Номер блока в верхней строке экрана (для закладок). */
    int topBlock() {
        if (lBlock.size() == 0) {
            return 0;
        }
        int t = top < lBlock.size() ? top : lBlock.size() - 1;
        return ((Integer) lBlock.elementAt(t)).intValue();
    }

    /** Короткая подпись для закладки: начало текста блока. */
    String topSnippet() {
        int b = topBlock();
        for (int i = b; i < bText.size(); i++) {
            String s = (String) bText.elementAt(i);
            if (s.length() > 0) {
                return s.length() > 24 ? s.substring(0, 24) + "..." : s;
            }
        }
        return "";
    }

    /** Заголовки главы для списка: пары (текст, номер блока). */
    Vector headings() {
        Vector v = new Vector();
        for (int b = 0; b < bType.size(); b++) {
            byte t = ((Byte) bType.elementAt(b)).byteValue();
            if (t == H1 || t == H2) {
                String s = (String) bText.elementAt(b);
                v.addElement(new Object[] {t == H2 ? "  " + s : s, new Integer(b)});
            }
        }
        return v;
    }

    int percent() {
        int n = lText.size();
        return n == 0 ? 100 : visibleEnd * 100 / n;
    }

    void changeFont(int size) {
        Store.fontSize = size;
        Store.save();
        makeFonts();
        reflow(topBlock());
    }

    void changeOrient(int o) {
        Store.orient = o;
        Store.save();
        reflow(topBlock());
    }

    void goTop() {
        top = 0;
        off = 0;
        repaint();
    }

    void toggleMap() {
        if (mapMode) {
            exitMap(true);
        } else {
            mapMode = true;
            mapCursor = top;
            mapView = visibleEnd - top > 0 ? visibleEnd - top : 1;
            mapTop = -1;
            repaint();
        }
    }

    private void exitMap(boolean apply) {
        if (apply) {
            top = mapCursor;
            clampTop();
        }
        mapMode = false;
        repaint();
    }

    private void reflow(int block) {
        pendingBlock = block;
        wrappedW = -1;
        top = 0;
        off = 0;
        ver++;
        repaint();
    }

    // ---------- разбор разметки ----------

    private StringBuffer para;
    private byte paraType;

    private void parse(String t) {
        bType.removeAllElements();
        bText.removeAllElements();
        para = null;
        boolean code = false;
        int pos = 0;
        int n = t.length();
        while (pos < n) {
            int e = t.indexOf('\n', pos);
            if (e < 0) {
                e = n;
            }
            String line = t.substring(pos, e);
            pos = e + 1;
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            if (line.startsWith("```")) {
                flush();
                code = !code;
                continue;
            }
            if (code) {
                add(CODE, expandTabs(line));
                continue;
            }
            String s = line.trim();
            if (s.length() == 0) {
                flush();
                int k = bType.size();
                if (k > 0 && ((Byte) bType.elementAt(k - 1)).byteValue() != BLANK) {
                    add(BLANK, "");
                }
                continue;
            }
            if (line.startsWith("!diag ")) {
                flush();
                StringBuffer ds = new StringBuffer(s.substring(6).trim());
                while (pos < n) {
                    int e2 = t.indexOf('\n', pos);
                    if (e2 < 0) {
                        e2 = n;
                    }
                    String dl = t.substring(pos, e2);
                    pos = e2 + 1;
                    if (dl.endsWith("\r")) {
                        dl = dl.substring(0, dl.length() - 1);
                    }
                    String dt = dl.trim();
                    if (dt.equals("!end")) {
                        break;
                    }
                    ds.append('\n').append(dt);
                }
                add(IMG, "!d\n" + ds.toString());
            } else if (line.startsWith("!img ")) {
                flush();
                add(IMG, s.substring(5).trim());
            } else if (line.startsWith("### ")) {
                flush();
                add(H2, s.substring(4).trim());
            } else if (line.startsWith("## ")) {
                flush();
                add(H2, s.substring(3).trim());
            } else if (line.startsWith("# ")) {
                flush();
                add(H1, s.substring(2).trim());
            } else if (line.startsWith("- ")) {
                flush();
                paraType = LI;
                para = new StringBuffer(line.substring(2).trim());
            } else if (line.startsWith("> ")) {
                String body = line.substring(2).trim();
                if (para != null && paraType == NOTE) {
                    para.append(' ').append(body);
                } else {
                    flush();
                    paraType = NOTE;
                    para = new StringBuffer(body);
                }
            } else if (para == null) {
                paraType = P;
                para = new StringBuffer(s);
            } else {
                para.append(' ').append(s);
            }
        }
        flush();
    }

    private void flush() {
        if (para != null) {
            add(paraType, para.toString());
            para = null;
        }
    }

    private void add(byte type, String text) {
        bType.addElement(new Byte(type));
        bText.addElement(text);
    }

    private static String expandTabs(String s) {
        if (s.indexOf('\t') < 0) {
            return s;
        }
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\t') {
                sb.append("  ");
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    // ---------- перенос строк ----------

    private void wrap(int w) {
        lType.removeAllElements();
        lText.removeAllElements();
        lBlock.removeAllElements();
        lFirst.removeAllElements();
        lWidth.removeAllElements();
        int textW = w - 6;
        for (int b = 0; b < bType.size(); b++) {
            byte t = ((Byte) bType.elementAt(b)).byteValue();
            String s = (String) bText.elementAt(b);
            switch (t) {
                case H1:
                    wrapWords(s, fH1, textW, t, b);
                    break;
                case H2:
                    wrapWords(s, fBold, textW, t, b);
                    break;
                case LI:
                    wrapWords(s, fText, textW - liIndent, t, b);
                    break;
                case NOTE:
                    wrapWords(s, fText, textW - 5, t, b);
                    break;
                case CODE:
                    wrapChars(s, textW - 3, b);
                    break;
                case BLANK:
                    emit(BLANK, "", b, true, 0);
                    break;
                case IMG:
                    wrapImage(s, textW, b);
                    break;
                default:
                    wrapWords(s, fText, textW, t, b);
                    break;
            }
        }
    }

    private void emit(byte t, String s, int b, boolean first, int width) {
        lType.addElement(new Byte(t));
        lText.addElement(s);
        lBlock.addElement(new Integer(b));
        lFirst.addElement(first ? Boolean.TRUE : Boolean.FALSE);
        lWidth.addElement(new Integer(width));
    }

    private void wrapWords(String text, Font f, int width, byte t, int b) {
        int[] tbl = widths(f);
        if (tbl != null) {
            wrapFast(text, f, tbl, width, t, b);
        } else {
            wrapSlow(text, f, width, t, b);
        }
    }

    /**
     * То же, что wrapSlow, но без склеек и stringWidth: слова - отрезки текста, ширины - суммы.
     * Строка - отрезок исходного текста; если между словами было несколько пробелов,
     * собирается заново с одиночными (как в старом способе).
     */
    private void wrapFast(String text, Font f, int[] tbl, int width, byte t, int b) {
        int len = text.length();
        int sp = sum(tbl, f, " ", 0, 1);
        int ls = -1;                    // начало и конец текущей строки в text
        int le = -1;
        int lw = 0;
        boolean multi = false;          // в строке есть промежутки из нескольких пробелов
        boolean first = true;
        int i = 0;
        while (i < len) {
            int j = i;
            while (j < len && text.charAt(j) != ' ') {
                j++;
            }
            if (j > i) {
                int ww = sum(tbl, f, text, i, j);
                if (ls >= 0 && lw + sp + ww <= width) {
                    if (i - le > 1) {
                        multi = true;
                    }
                    le = j;
                    lw += sp + ww;
                } else {
                    if (ls >= 0) {
                        emit(t, lineOf(text, ls, le, multi), b, first, lw);
                        first = false;
                    }
                    // слово шире строки - режем на куски, как старый способ
                    int s = i;
                    while (j - s > 1 && sum(tbl, f, text, s, j) > width) {
                        int k = j - s - 1;
                        while (k > 1 && sum(tbl, f, text, s, s + k) > width) {
                            k--;
                        }
                        emit(t, text.substring(s, s + k), b, first, sum(tbl, f, text, s, s + k));
                        first = false;
                        s += k;
                    }
                    ls = s;
                    le = j;
                    lw = s == i ? ww : sum(tbl, f, text, s, j);
                    multi = false;
                }
            }
            i = j;
            while (i < len && text.charAt(i) == ' ') {
                i++;
            }
        }
        if (ls >= 0) {
            emit(t, lineOf(text, ls, le, multi), b, first, lw);
        } else if (first) {
            emit(t, "", b, first, 0);
        }
    }

    private static String lineOf(String text, int ls, int le, boolean multi) {
        if (!multi) {
            return text.substring(ls, le);
        }
        StringBuffer sb = new StringBuffer(le - ls);
        boolean space = false;
        for (int i = ls; i < le; i++) {
            char c = text.charAt(i);
            if (c == ' ') {
                if (!space) {
                    sb.append(' ');
                }
                space = true;
            } else {
                sb.append(c);
                space = false;
            }
        }
        return sb.toString();
    }

    private void wrapSlow(String text, Font f, int width, byte t, int b) {
        int len = text.length();
        String line = "";
        boolean first = true;
        int i = 0;
        while (i < len) {
            int j = i;
            while (j < len && text.charAt(j) != ' ') {
                j++;
            }
            String word = text.substring(i, j);
            String cand = line.length() == 0 ? word : line + " " + word;
            if (f.stringWidth(cand) <= width) {
                line = cand;
            } else {
                if (line.length() > 0) {
                    emit(t, line, b, first, f.stringWidth(line));
                    first = false;
                }
                while (word.length() > 1 && f.stringWidth(word) > width) {
                    int k = word.length() - 1;
                    while (k > 1 && f.stringWidth(word.substring(0, k)) > width) {
                        k--;
                    }
                    String part = word.substring(0, k);
                    emit(t, part, b, first, f.stringWidth(part));
                    first = false;
                    word = word.substring(k);
                }
                line = word;
            }
            i = j;
            while (i < len && text.charAt(i) == ' ') {
                i++;
            }
        }
        if (line.length() > 0 || first) {
            emit(t, line, b, first, f.stringWidth(line));
        }
    }

    // кэш векторных диаграмм текущей главы (до 8 картинок, очищается при смене главы/темы)
    private static final int DIAG_MAX = 8;
    private final String[] diagKey = new String[DIAG_MAX];
    private final Image[] diagImg = new Image[DIAG_MAX];
    private int diagNext;

    private void diagClear() {
        for (int i = 0; i < DIAG_MAX; i++) {
            diagKey[i] = null;
            diagImg[i] = null;
        }
        diagNext = 0;
    }

    private Image resolveImage(String s, int availW) {
        if (s.startsWith("!d\n")) {
            String key = availW + (Store.dark ? "D" : "L") + s;
            for (int i = 0; i < DIAG_MAX; i++) {
                if (key.equals(diagKey[i])) {
                    return diagImg[i];
                }
            }
            Image im = Diagram.render(s.substring(3), availW, Store.dark);
            if (im != null) {
                diagKey[diagNext] = key;
                diagImg[diagNext] = im;
                diagNext = (diagNext + 1) % DIAG_MAX;
            }
            return im;
        }
        int sp = s.indexOf(' ');
        String ref = sp < 0 ? s : s.substring(0, sp);
        return m.image(ref);
    }

    /** Картинка или диаграмма занимает столько строк обычной высоты, сколько её высота; пока нет - рамка в 2 строки. */
    private void wrapImage(String s, int width, int b) {
        Image im = resolveImage(s, width);
        int lh = fText.getHeight();
        int n = im == null ? 2 : (im.getHeight() + 4 + lh - 1) / lh;
        emit(IMG, s, b, true, im == null ? width : im.getWidth());
        for (int i = 1; i < n; i++) {
            emit(IMGC, "", b, false, 0);
        }
    }

    private volatile String loadRef;     // картинка, что сейчас качается
    private volatile int loadPct = -1;

    /** Ход загрузки картинки ref (pct -1 - неизвестно; ref null - загрузок нет). Только перерисовка. */
    void loading(String ref, int pct) {
        if (ref == null ? loadRef != null : !ref.equals(loadRef) || pct != loadPct) {
            loadRef = ref;
            loadPct = pct;
            ver++;
            repaint();
        }
    }

    /** Хозяин догрузил картинку: переложить строки, оставив на месте верх экрана. */
    void imagesChanged() {
        reflow(topBlock());
    }

    private void drawImageBlock(Graphics g, String s, int y, int w) {
        Image im = resolveImage(s, w - 6);
        if (im != null) {
            int x = (w - 3 - im.getWidth()) / 2;
            g.drawImage(im, x < 0 ? 0 : x, y + 2, Graphics.TOP | Graphics.LEFT);
            return;
        }
        int sp = s.indexOf(' ');
        String ref = sp < 0 ? s : s.substring(0, sp);
        String alt = sp < 0 ? "" : s.substring(sp + 1);
        int lh = fText.getHeight();
        g.setColor(pal[C_TRACK]);
        g.drawRect(3, y + 1, w - 10, 2 * lh - 3);
        g.setFont(fBar);
        g.setColor(pal[C_NOTE]);
        String t = "картинка " + ref + (alt.length() > 0 ? ": " + alt : "");
        int pct = loadPct;
        if (ref.equals(loadRef)) {
            t = "грузится" + (pct >= 0 ? " " + pct + "%" : "...") + (alt.length() > 0 ? ": " + alt : "");
            if (pct > 0) {
                g.fillRect(5, y + 2 * lh - 6, (w - 14) * (pct > 100 ? 100 : pct) / 100, 2);
            }
        }
        while (t.length() > 4 && fBar.stringWidth(t) > w - 16) {
            t = t.substring(0, t.length() - 2);
        }
        g.drawString(t, 6, y + 3, Graphics.TOP | Graphics.LEFT);
    }

    private void wrapChars(String s, int width, int b) {
        int cw = fCode.charWidth('0');
        int cols = cw > 0 ? width / cw : 20;
        if (cols < 4) {
            cols = 4;
        }
        if (s.length() <= cols) {
            emit(CODE, s, b, true, s.length() * cw);
            return;
        }
        boolean first = true;
        int i = 0;
        while (i < s.length()) {
            int room = first ? cols : cols - 1;
            int e = i + room < s.length() ? i + room : s.length();
            String part = first ? s.substring(i, e) : " " + s.substring(i, e);
            emit(CODE, part, b, first, part.length() * cw);
            first = false;
            i = e;
        }
    }

    private int lineOfBlock(int block) {
        for (int i = 0; i < lBlock.size(); i++) {
            if (((Integer) lBlock.elementAt(i)).intValue() >= block) {
                return i;
            }
        }
        return 0;
    }

    // ---------- геометрия ----------

    private int lineH(byte t) {
        switch (t) {
            case H1:
                return fH1.getHeight() + 3;
            case H2:
                return fBold.getHeight() + 1;
            case CODE:
                return fCode.getHeight();
            case BLANK:
                return fText.getHeight() / 2;
            default:
                return fText.getHeight();
        }
    }

    private byte typeAt(int i) {
        return ((Byte) lType.elementAt(i)).byteValue();
    }

    private int barH() {
        return fBar.getHeight() + 2;
    }

    private void computeMaxTop(int area) {
        int y = 0;
        int i = lType.size();
        while (i > 0) {
            int lh = lineH(typeAt(i - 1));
            if (y + lh > area) {
                break;
            }
            y += lh;
            i--;
        }
        maxTop = i;
    }

    private void clampTop() {
        off = 0;
        if (top > maxTop) {
            top = maxTop;
        }
        if (top < 0) {
            top = 0;
        }
    }

    // ---------- отрисовка ----------

    private final Object viewLock = new Object();

    protected void paint(Graphics g) {
        synchronized (viewLock) {
            paint0(g);
        }
    }

    private void paint0(Graphics g) {
        int pw = getWidth();
        int ph = getHeight();
        if (Store.orient == 0) {
            render(g, pw, ph);
            return;
        }
        int lw = ph;
        int lh = pw;
        if (buf == null || buf.getWidth() != lw || buf.getHeight() != lh) {
            buf = Image.createImage(lw, lh);
        }
        render(buf.getGraphics(), lw, lh);
        g.drawRegion(buf, 0, 0, lw, lh,
                Store.orient == 1 ? Sprite.TRANS_ROT90 : Sprite.TRANS_ROT270,
                0, 0, Graphics.TOP | Graphics.LEFT);
    }

    /**
     * Рисует логический экран w x h (уже с учётом поворота).
     * Масштаб меньше 100%: текст раскладывается на страницу шире экрана
     * и уменьшается усреднением пикселей. Больше 100%: обычная страница
     * увеличивается, а видимое окно двигается «рукой» (panX, panY).
     */
    private void render(Graphics g, int w, int h) {
        pal = Store.dark ? DARK : LIGHT;
        int area = h - barH();
        int z = Store.zoom;
        int lw = w;
        int la = area;
        if (z < 100) {
            lw = w * 100 / z;
            la = area * 100 / z;
        }
        if (wrappedW != lw || wrappedH != la) {
            if (wrappedW > 0) {
                pendingBlock = topBlock(); // сохранить место при переразкладке
            }
            wrap(lw);
            ver++;
            wrappedW = lw;
            wrappedH = la;
            computeMaxTop(la);
            top = lineOfBlock(pendingBlock);
            findLine = -1;
            if (findQ != null) {
                // строка блока, где начинается найденное (по первому слову запроса)
                String fw = findQ;
                int sp = fw.indexOf(' ');
                if (sp > 0) {
                    fw = fw.substring(0, sp);
                }
                for (int i = top; i < lText.size() && ((Integer) lBlock.elementAt(i)).intValue() == pendingBlock; i++) {
                    if (lower((String) lText.elementAt(i)).indexOf(fw) >= 0) {
                        findLine = i;
                        top = i > 0 ? i - 1 : 0;    // строку выше - для контекста
                        break;
                    }
                }
                if (findLine < 0) {
                    findLine = top;
                }
                findQ = null;
            }
            clampTop();
        }
        if (mapMode) {
            renderMap(g, w, h, area);
            return;
        }
        if (z == 100) {
            renderCached(g, w, h, area);
            return;
        }
        Image f = frame(lw, la);
        renderText(f.getGraphics(), lw, la, la);
        if (z < 100) {
            shrink(g, f, lw, la, w, area);
        } else {
            int sw = w * 100 / z;
            int sh = area * 100 / z;
            if (panX > w - sw) {
                panX = w - sw;
            }
            if (panY > area - sh) {
                panY = area - sh;
            }
            if (panX < 0) {
                panX = 0;
            }
            if (panY < 0) {
                panY = 0;
            }
            magnify(g, f, panX, panY, sw, sh, w, area);
        }
        drawBar(g, w, h, area, z + "% | " + percent() + "%");
    }

    private Image frame;

    private Image frame(int w, int h) {
        if (frame == null || frame.getWidth() != w || frame.getHeight() != h) {
            frame = null;
            frame = Image.createImage(w, h);
        }
        return frame;
    }

    /** Уменьшение с усреднением: каждый пиксель экрана = среднее блока. */
    private static void shrink(Graphics g, Image src, int sw, int sh, int dw, int dh) {
        int[] row = new int[sw];
        int[] acc = new int[dw * 3];
        int[] cnt = new int[dw];
        int[] out = new int[dw];
        int[] col = new int[sw];            // столбец экрана для каждого столбца страницы - один раз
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
                    int p = row[x];
                    acc[3 * dx] += (p >> 16) & 255;
                    acc[3 * dx + 1] += (p >> 8) & 255;
                    acc[3 * dx + 2] += p & 255;
                    cnt[dx]++;
                }
            }
            for (int i = 0; i < dw; i++) {
                int c = cnt[i] > 0 ? cnt[i] : 1;
                out[i] = 0xFF000000 | ((acc[3 * i] / c) << 16)
                        | ((acc[3 * i + 1] / c) << 8) | (acc[3 * i + 2] / c);
            }
            g.drawRGB(out, 0, dw, 0, dy, dw, 1, false);
        }
    }

    /** Увеличение окна (sx, sy, sw, sh) на весь экран, ближайший пиксель. */
    private static void magnify(Graphics g, Image src, int sx, int sy, int sw, int sh,
                                int dw, int dh) {
        int[] row = new int[sw];
        int[] out = new int[dw];
        int last = -1;
        for (int dy = 0; dy < dh; dy++) {
            int y = sy + dy * sh / dh;
            if (y != last) {
                src.getRGB(row, 0, sw, sx, y, sw, 1);
                for (int x = 0; x < dw; x++) {
                    out[x] = row[x * sw / dw];
                }
                last = y;
            }
            g.drawRGB(out, 0, dw, 0, dy, dw, 1, false);
        }
    }

    // ---------- масштаб и «рука» ----------

    static final int[] ZOOMS = {50, 75, 100, 150, 200, 300};
    private int panX;
    private int panY;

    void zoomStep(int dir) {
        int k = 2;
        for (int i = 0; i < ZOOMS.length; i++) {
            if (ZOOMS[i] == Store.zoom) {
                k = i;
            }
        }
        k += dir;
        if (k < 0 || k >= ZOOMS.length) {
            return;
        }
        setZoom(ZOOMS[k]);
    }

    void setZoom(int z) {
        int old = Store.zoom;
        if (z == old) {
            return;
        }
        pendingBlock = topBlock();
        if (z > 100 && old > 100) {
            // приближение вокруг центра окна
            int w = wrappedW > 0 ? wrappedW : getWidth();
            int cx = panX + w * 50 / old;
            int cy = panY + wrappedH * 50 / old;
            panX = cx - w * 50 / z;
            panY = cy - wrappedH * 50 / z;
        } else {
            panX = 0;
            panY = 0;
        }
        Store.zoom = z;
        Store.save();
        wrappedW = -1;
        repaint();
    }

    /** «Рука»: сдвиг увеличенного окна; у края страницы листаем текст. */
    private void pan(int dir, int step) {
        int px = step * 6;
        if (dir == D_LEFT) {
            panX -= px;
        } else if (dir == D_RIGHT) {
            panX += px;
        } else if (dir == D_UP) {
            if (panY <= 0) {
                scrollLines(-step);
                return;
            }
            panY -= px;
        } else if (dir == D_DOWN) {
            int sh = wrappedH * 100 / Store.zoom;
            if (panY >= wrappedH - sh) {
                scrollLines(step);
                return;
            }
            panY += px;
        }
        repaint();
    }

    /** Без кэша (масштаб не 100%): всё целиком, как раньше. */
    private void renderText(Graphics g, int w, int h, int area) {
        g.setColor(pal[C_BG]);
        g.fillRect(0, 0, w, h);
        drawLines(g, w, area, 0, area);
        scrollBar(g, w, area);
        if (h > area) {
            drawBar(g, w, h, area, percent() + "%");
        }
    }

    /** 100%: страница из кэша, сдвиг при листании, только новые строки. */
    private void renderCached(Graphics g, int w, int h, int area) {
        if (page == null || page.getWidth() != w || page.getHeight() != area) {
            page = Image.createImage(w, area);
            pageVer = -1;
        }
        Graphics pg = page.getGraphics();
        boolean full = cacheOff || pageVer != ver || pageTop < 0 || pageDark != Store.dark || noCopyArea;
        if (!full && (top != pageTop || off != pageOff)) {
            int dy = linesHeight(pageTop, top) + off - pageOff;
            int ady = dy < 0 ? -dy : dy;
            if (dy == 0 || ady > area * 2 / 3 || typeAt(top) == IMGC && dy < 0) {
                full = true;
            } else {
                try {
                    if (dy > 0) {
                        pg.copyArea(0, dy, w, area - dy, 0, 0, Graphics.TOP | Graphics.LEFT);
                        strip(pg, w, area, area - dy, area);
                    } else {
                        pg.copyArea(0, 0, w, area - ady, 0, ady, Graphics.TOP | Graphics.LEFT);
                        strip(pg, w, area, 0, ady);
                    }
                    stripRenders++;
                } catch (Throwable e) {
                    noCopyArea = true;
                    full = true;
                }
            }
        }
        if (full) {
            pg.setClip(0, 0, w, area);
            pg.setColor(pal[C_BG]);
            pg.fillRect(0, 0, w, area);
            drawLines(pg, w, area, 0, area);
            fullRenders++;
        }
        pageTop = top;
        pageOff = off;
        pageVer = ver;
        pageDark = Store.dark;
        visibleEnd = endLine(area);
        g.drawImage(page, 0, 0, Graphics.TOP | Graphics.LEFT);
        scrollBar(g, w, area);
        if (h > area) {
            if (cacheOff) {
                drawBar(g, w, h, area, percent() + "%");
            } else {
                // пока текст едет - кадры в секунду (видно, насколько плавно)
                drawBarCached(g, w, h, area, animating && fps > 0 ? percent() + "%  " + fps + " к/с" : percent() + "%");
            }
        }
    }

    /** Перерисовать полосу [y0, y1) страницы. */
    private void strip(Graphics pg, int w, int area, int y0, int y1) {
        pg.setClip(0, y0, w, y1 - y0);
        pg.setColor(pal[C_BG]);
        pg.fillRect(0, y0, w, y1 - y0);
        drawLines(pg, w, area, y0, y1);
        pg.setClip(0, 0, w, area);
    }

    /** Для проверок: текст строки (в нижнем регистре) и видна ли она на экране. */
    String lineTextForTest(int i) {
        return lower((String) lText.elementAt(i));
    }

    boolean isLineVisible(int i) {
        return i >= top && i < visibleEnd;
    }

    /** Для проверок: забыть кэш страницы, следующая отрисовка - целиком. */
    void invalidate() {
        ver++;
    }

    /** Высота строк от a до b (со знаком: b > a - положительная). */
    private int linesHeight(int a, int b) {
        int s = 0;
        int lo = a < b ? a : b;
        int hi = a < b ? b : a;
        int n = lText.size();
        for (int i = lo; i < hi && i < n; i++) {
            s += lineH(typeAt(i));
        }
        return a < b ? s : -s;
    }

    /** Первая строка, что уже не влезла на экран. */
    private int endLine(int area) {
        int y = -off;
        int i = top;
        int n = lText.size();
        while (i < n && y < area) {
            y += lineH(typeAt(i));
            i++;
        }
        return i;
    }

    private void scrollBar(Graphics g, int w, int area) {
        int n = lText.size();
        if (n > 0) {
            g.setColor(pal[C_TRACK]);
            g.fillRect(w - 3, 0, 3, area);
            int pos = top * area / n;
            int len = (visibleEnd - top) * area / n;
            if (len < 4) {
                len = 4;
            }
            g.setColor(pal[C_THUMB]);
            g.fillRect(w - 3, pos, 3, len);
        }
    }

    /** Нижняя строка картинкой: края («Меню», «Назад») - один раз, середина - при смене текста. */
    private void drawBarCached(Graphics g, int w, int h, int area, String center) {
        int bh = h - area;
        String key = (mapMode ? "m" : "r") + Store.orient + (Store.dark ? "d" : "l") + w + "x" + bh;
        if (barImg == null || !key.equals(barKey)) {
            if (barImg == null || barImg.getWidth() != w || barImg.getHeight() != bh) {
                barImg = Image.createImage(w, bh);
            }
            Graphics bg = barImg.getGraphics();
            drawBar(bg, w, bh, 0, "");
            barX0 = Store.orient == 0 ? fBar.stringWidth(mapMode ? "Читать" : "Меню") + 4 : 0;
            barX1 = Store.orient == 0 ? w - fBar.stringWidth(mapMode ? "Отмена" : "Назад") - 4 : w;
            barKey = key;
            barCenter = null;
        }
        if (!center.equals(barCenter)) {
            Graphics bg = barImg.getGraphics();
            bg.setColor(pal[C_BAR]);
            bg.fillRect(barX0, 0, barX1 - barX0, bh);
            bg.setClip(barX0, 0, barX1 - barX0, bh);
            bg.setFont(fBar);
            bg.setColor(pal[C_BAR_TEXT]);
            bg.drawString(center, w / 2, 1, Graphics.TOP | Graphics.HCENTER);
            barCenter = center;
        }
        g.drawImage(barImg, 0, area, Graphics.TOP | Graphics.LEFT);
    }

    /** Строки страницы, задевающие полосу [y0, y1); строка top - в y = 0. */
    private void drawLines(Graphics g, int w, int area, int y0, int y1) {
        int y = -off;
        int i = top;
        int n = lText.size();
        boolean firstDrawn = true;
        while (i < n && y < y1) {
            byte t = typeAt(i);
            int lh = lineH(t);
            if (y + lh <= y0) {
                y += lh;
                i++;
                continue;
            }
            String s = (String) lText.elementAt(i);
            if (t == IMGC && firstDrawn) {
                // полоса начинается с середины картинки: нарисовать её от начала (выше полосы)
                int j = i;
                while (j > 0 && typeAt(j) == IMGC) {
                    j--;
                }
                if (typeAt(j) == IMG) {
                    drawImageBlock(g, (String) lText.elementAt(j), y - (i - j) * lh, w);
                }
                firstDrawn = false;
                y += lh;
                i++;
                continue;
            }
            firstDrawn = false;
            if (i == findLine) {
                g.setColor(pal[C_THUMB]);
                g.fillRect(0, y, 2, lh);
            }
            switch (t) {
                case H1:
                    g.setFont(fH1);
                    g.setColor(pal[C_H1]);
                    g.drawString(s, 2, y + 2, Graphics.TOP | Graphics.LEFT);
                    break;
                case H2:
                    g.setFont(fBold);
                    g.setColor(pal[C_H2]);
                    g.drawString(s, 2, y, Graphics.TOP | Graphics.LEFT);
                    break;
                case CODE:
                    g.setColor(pal[C_CODE_BG]);
                    g.fillRect(0, y, w - 4, lh);
                    g.setFont(fCode);
                    g.setColor(pal[C_CODE]);
                    g.drawString(s, 2, y, Graphics.TOP | Graphics.LEFT);
                    break;
                case NOTE:
                    g.setColor(pal[C_NOTE_BAR]);
                    g.fillRect(1, y, 2, lh);
                    g.setFont(fText);
                    g.setColor(pal[C_NOTE]);
                    g.drawString(s, 6, y, Graphics.TOP | Graphics.LEFT);
                    break;
                case LI:
                    g.setFont(fText);
                    g.setColor(pal[C_TEXT]);
                    if (((Boolean) lFirst.elementAt(i)).booleanValue()) {
                        g.drawString("-", 2, y, Graphics.TOP | Graphics.LEFT);
                    }
                    g.drawString(s, 2 + liIndent, y, Graphics.TOP | Graphics.LEFT);
                    break;
                case BLANK:
                    break;
                case IMG:
                    drawImageBlock(g, s, y, w);
                    break;
                case IMGC:
                    break;
                default:
                    g.setFont(fText);
                    g.setColor(pal[C_TEXT]);
                    g.drawString(s, 2, y, Graphics.TOP | Graphics.LEFT);
                    break;
            }
            y += lh;
            i++;
        }
        if (y0 == 0 && y1 >= area) {
            visibleEnd = i;
        }
    }

    private void drawBar(Graphics g, int w, int h, int area, String center) {
        g.setColor(pal[C_BAR]);
        g.fillRect(0, area, w, h - area);
        g.setFont(fBar);
        g.setColor(pal[C_BAR_TEXT]);
        if (Store.orient == 0) {
            g.drawString(mapMode ? "Читать" : "Меню", 2, area + 1,
                    Graphics.TOP | Graphics.LEFT);
            g.drawString(mapMode ? "Отмена" : "Назад", w - 2, area + 1,
                    Graphics.TOP | Graphics.RIGHT);
        }
        g.drawString(center, w / 2, area + 1, Graphics.TOP | Graphics.HCENTER);
    }

    private void renderMap(Graphics g, int w, int h, int area) {
        int n = lType.size();
        if (n == 0) {
            n = 1;
        }
        mapPpl = area / n;
        if (mapPpl < 1) {
            mapPpl = 1;
        }
        if (mapPpl > 3) {
            mapPpl = 3;
        }
        mapRows = area / mapPpl;
        // держим рамку на карте
        if (mapTop < 0) {
            mapTop = mapCursor - (mapRows - mapView) / 2;
        }
        if (mapCursor < mapTop) {
            mapTop = mapCursor;
        }
        if (mapCursor + mapView > mapTop + mapRows) {
            mapTop = mapCursor + mapView - mapRows;
        }
        if (mapTop > n - mapRows) {
            mapTop = n - mapRows;
        }
        if (mapTop < 0) {
            mapTop = 0;
        }

        g.setColor(pal[M_BG]);
        g.fillRect(0, 0, w, h);
        int scale = w - 8;
        int labelBottom = -1000;
        int fh = fBar.getHeight();
        g.setFont(fBar);
        for (int r = 0; r < mapRows && mapTop + r < lType.size(); r++) {
            int i = mapTop + r;
            int y = r * mapPpl;
            byte t = typeAt(i);
            int lw = ((Integer) lWidth.elementAt(i)).intValue();
            int bw = lw * scale / (wrappedW > 6 ? wrappedW - 6 : 1);
            if (bw > scale) {
                bw = scale;
            }
            switch (t) {
                case BLANK:
                    continue;
                case CODE:
                    g.setColor(pal[M_CODE]);
                    break;
                case H1:
                case H2:
                    g.setColor(pal[M_HEAD]);
                    break;
                case NOTE:
                    g.setColor(pal[M_NOTE]);
                    break;
                case IMG:
                case IMGC:
                    g.setColor(pal[M_NOTE]);
                    break;
                default:
                    g.setColor(pal[M_TEXT]);
                    break;
            }
            int bh = mapPpl > 1 ? mapPpl - 1 : 1;
            g.fillRect(2, y, bw < 2 ? 2 : bw, bh);
            if ((t == H1 || t == H2)
                    && ((Boolean) lFirst.elementAt(i)).booleanValue()
                    && y >= labelBottom) {
                String s = (String) lText.elementAt(i);
                int tw = fBar.stringWidth(s);
                int lx = 6;
                int ly = y - fh / 2 < 0 ? 0 : y - fh / 2;
                g.setColor(pal[M_LABEL_BG]);
                g.fillRect(lx - 1, ly, tw + 2, fh);
                g.setColor(pal[M_LABEL]);
                g.drawString(s, lx, ly, Graphics.TOP | Graphics.LEFT);
                labelBottom = ly + fh;
            }
        }
        // рамка видимой части
        int fy = (mapCursor - mapTop) * mapPpl;
        int fhgt = mapView * mapPpl;
        g.setColor(pal[M_FRAME]);
        g.drawRect(0, fy, w - 5, fhgt);
        g.drawRect(1, fy + 1, w - 7, fhgt > 2 ? fhgt - 2 : 0);

        // полоса положения справа
        int total = lType.size() > 0 ? lType.size() : 1;
        g.setColor(pal[C_TRACK]);
        g.fillRect(w - 3, 0, 3, area);
        g.setColor(pal[M_FRAME]);
        g.fillRect(w - 3, mapCursor * area / total, 3, 3);

        drawBar(g, w, h, area, "Карта " + (mapCursor * 100 / total) + "%");
    }

    // ---------- прокрутка ----------

    void scrollLines(int d) {
        top += d;
        clampTop();
        repaint();
    }

    private void pageDown() {
        if (top < maxTop) {
            int nt = visibleEnd - 1;
            top = nt > top ? nt : top + 1;
            clampTop();
            repaint();
        }
    }

    private void pageUp() {
        int area = wrappedH;
        int y = 0;
        int i = top;
        while (i > 0) {
            int lh = lineH(typeAt(i - 1));
            if (y + lh > area) {
                break;
            }
            y += lh;
            i--;
        }
        if (i == top && top > 0) {
            i = top - 1;
        }
        top = i;
        off = 0;
        repaint();
    }

    private void mapMove(int d) {
        int c = mapCursor + d;
        int last = lType.size() - 1;
        if (c > last) {
            c = last;
        }
        if (c < 0) {
            c = 0;
        }
        mapCursor = c;
        repaint();
    }

    private void heading(int dir) {
        int i = top + dir;
        while (i >= 0 && i < lType.size()) {
            byte t = typeAt(i);
            if ((t == H1 || t == H2)
                    && ((Boolean) lFirst.elementAt(i)).booleanValue()) {
                top = i;
                clampTop();
                repaint();
                return;
            }
            i += dir;
        }
        if (dir < 0) {
            goTop();
        }
    }

    /** Действие для логического направления с шагом step строк. */
    private void act(int dir, int step) {
        if (!mapMode && Store.zoom > 100) {
            pan(dir, step);
            return;
        }
        if (mapMode) {
            int page = mapRows > mapView ? mapRows - mapView : 1;
            if (dir == D_UP) {
                mapMove(-step * 2);
            } else if (dir == D_DOWN) {
                mapMove(step * 2);
            } else if (dir == D_LEFT) {
                mapMove(-page);
            } else if (dir == D_RIGHT) {
                mapMove(page);
            }
            return;
        }
        if (dir == D_UP) {
            scrollLines(-step);
        } else if (dir == D_DOWN) {
            scrollLines(step);
        } else if (dir == D_LEFT) {
            pageUp();
        } else if (dir == D_RIGHT) {
            pageDown();
        }
    }

    // ---------- клавиши ----------

    /** Направление по физической клавише. */
    private int physDir(int code) {
        switch (code) {
            case KEY_NUM2:
                return D_UP;
            case KEY_NUM8:
                return D_DOWN;
            case KEY_NUM4:
                return D_LEFT;
            case KEY_NUM6:
                return D_RIGHT;
            case KEY_NUM5:
                return D_FIRE;
            default:
                break;
        }
        int ga;
        try {
            ga = getGameAction(code);
        } catch (Exception e) {
            return D_NONE;
        }
        if (ga == UP) {
            return D_UP;
        } else if (ga == DOWN) {
            return D_DOWN;
        } else if (ga == LEFT) {
            return D_LEFT;
        } else if (ga == RIGHT) {
            return D_RIGHT;
        } else if (ga == FIRE) {
            return D_FIRE;
        }
        return D_NONE;
    }

    /** Поворот направления под ориентацию экрана. */
    private static int rotate(int d) {
        if (Store.orient == 1) {        // телефон повёрнут влево
            switch (d) {
                case D_UP:
                    return D_LEFT;
                case D_DOWN:
                    return D_RIGHT;
                case D_LEFT:
                    return D_DOWN;
                case D_RIGHT:
                    return D_UP;
                default:
                    return d;
            }
        }
        if (Store.orient == 2) {        // телефон повёрнут вправо
            switch (d) {
                case D_UP:
                    return D_RIGHT;
                case D_DOWN:
                    return D_LEFT;
                case D_LEFT:
                    return D_UP;
                case D_RIGHT:
                    return D_DOWN;
                default:
                    return d;
            }
        }
        return d;
    }

    protected void keyPressed(int code) {
        Light.touch();
        stopHold();
        if (code == KEY_LSOFT) {
            if (mapMode) {
                exitMap(true);
            } else {
                m.readerMenu();
            }
            return;
        }
        if (code == KEY_RSOFT) {
            if (mapMode) {
                exitMap(false);
            } else {
                m.closeReader();
            }
            return;
        }
        switch (code) {
            case KEY_STAR:
                if (!mapMode) {
                    zoomStep(-1);
                }
                return;
            case KEY_POUND:
                if (!mapMode) {
                    zoomStep(1);
                }
                return;
            case KEY_NUM0:
                if (mapMode) {
                    mapMove(-mapCursor);
                } else {
                    goTop();
                }
                return;
            case KEY_NUM1:
                if (!mapMode) {
                    heading(-1);
                }
                return;
            case KEY_NUM3:
                if (!mapMode) {
                    heading(1);
                }
                return;
            case KEY_NUM7:
                toggleMap();
                return;
            case KEY_NUM9:
                if (!mapMode) {
                    m.showOutline();
                }
                return;
            default:
                break;
        }
        int d = rotate(physDir(code));
        if (d == D_NONE) {
            return;
        }
        if (d == D_FIRE) {
            if (mapMode) {
                exitMap(true);
            } else {
                pageDown();
            }
            return;
        }
        if (!mapMode && Store.zoom == 100 && Store.smooth && (d == D_UP || d == D_DOWN)) {
            smooth(d);
            return;
        }
        act(d, 1);
        startHold(d);
    }

    protected void keyReleased(int code) {
        stopHold();
        synchronized (animLock) {
            animDir = D_NONE;               // строка, начатая нажатием, доедет до конца
        }
    }

    // ---------- плавная прокрутка: один поток, кадр за кадром ----------
    // Кадр дешёвый (сдвиг картинки страницы + узкая полоса), поэтому текст двигается на
    // несколько пикселей за кадр, а поток ждёт, пока кадр выведен (serviceRepaints).

    private final Object animLock = new Object();
    private Thread anim;
    private int animRemain;              // сколько пикселей ещё доехать (нажатие = одна строка)
    private int animDir = D_NONE;        // удержание: непрерывно, с разгоном
    private long holdT0;
    volatile boolean animating;
    volatile int fps;

    private void smooth(int d) {
        int lh = fText.getHeight();
        synchronized (animLock) {
            animRemain += d == D_DOWN ? lh : -lh;
            animDir = d;
            holdT0 = System.currentTimeMillis();
            if (anim == null) {
                anim = new Thread() {
                    public void run() {
                        animLoop();
                    }
                };
                anim.start();
            }
            animLock.notifyAll();
        }
    }

    /** Сдвиг на p пикселей (p > 0 - вниз). false - дальше некуда. */
    boolean scrollPx(int p) {
        int t0 = top;
        int o0 = off;
        int n = lText.size();
        if (p > 0) {
            int o = off + p;
            int t = top;
            while (t < maxTop && t < n && o >= lineH(typeAt(t))) {
                o -= lineH(typeAt(t));
                t++;
            }
            if (t >= maxTop) {
                t = maxTop;
                o = 0;
            }
            top = t;
            off = o;
        } else {
            int o = off + p;
            int t = top;
            while (o < 0 && t > 0) {
                t--;
                o += lineH(typeAt(t));
            }
            if (o < 0) {
                o = 0;
            }
            top = t;
            off = o;
        }
        return top != t0 || off != o0;
    }

    private void animLoop() {
        int frames = 0;
        long fpsT0 = System.currentTimeMillis();
        while (true) {
            int step;
            synchronized (animLock) {
                if (animRemain == 0 && animDir == D_NONE) {
                    animating = false;
                    fps = 0;
                    try {
                        animLock.wait(3000);
                    } catch (InterruptedException e) {
                        // дальше
                    }
                    if (animRemain == 0 && animDir == D_NONE) {
                        anim = null;            // долго без дела - поток заканчивается
                        repaint();              // убрать «к/с» из нижней строки
                        return;
                    }
                    frames = 0;
                    fpsT0 = System.currentTimeMillis();
                }
                animating = true;
                long held = System.currentTimeMillis() - holdT0;
                if (animDir != D_NONE && held > 350 && animRemain == 0) {
                    int v = held < 1200 ? 3 : held < 2200 ? 6 : held < 3500 ? 12 : 24;
                    step = animDir == D_DOWN ? v : -v;
                } else if (animRemain != 0) {
                    int a = animRemain < 0 ? -animRemain : animRemain;
                    int s = a > 6 ? a / 2 : a < 3 ? a : 3;
                    step = animRemain > 0 ? s : -s;
                    animRemain -= step;
                } else {
                    step = 0;
                }
            }
            boolean moved = false;
            if (step != 0) {
                synchronized (viewLock) {
                    moved = scrollPx(step);
                }
                if (!moved) {
                    synchronized (animLock) {
                        animRemain = 0;         // упёрлись в начало или конец главы
                    }
                }
            }
            if (!isShown()) {
                synchronized (animLock) {
                    animRemain = 0;
                    animDir = D_NONE;
                }
                continue;
            }
            if (moved) {
                repaint();
                serviceRepaints();
                frames++;
                long now = System.currentTimeMillis();
                if (now - fpsT0 >= 500) {
                    fps = (int) (frames * 1000 / (now - fpsT0));
                    frames = 0;
                    fpsT0 = now;
                }
            } else {
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    // дальше
                }
            }
        }
    }

    protected void keyRepeated(int code) {
        // повтор обрабатывает таймер удержания с ускорением
    }

    protected void hideNotify() {
        stopHold();
        synchronized (animLock) {
            animRemain = 0;
            animDir = D_NONE;
        }
    }

    private synchronized void startHold(int d) {
        holdDir = d;
        holdStart = System.currentTimeMillis();
        holdTicks = 0;
        timer = new Timer();
        timer.schedule(new TimerTask() {
            public void run() {
                holdTick();
            }
        }, 350, 70);
    }

    private synchronized void stopHold() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        holdDir = D_NONE;
    }

    /** Шаг удержания клавиши (поток таймера) - не одновременно с отрисовкой страницы. */
    private void holdTick() {
        synchronized (viewLock) {
            holdTick0();
        }
    }

    private void holdTick0() {
        int d;
        long t;
        synchronized (this) {
            d = holdDir;
            t = System.currentTimeMillis() - holdStart;
            holdTicks++;
        }
        if (d == D_NONE) {
            return;
        }
        boolean hand = !mapMode && Store.zoom > 100;
        if (!hand && (d == D_LEFT || d == D_RIGHT)) {
            // страницы листаем не чаще чем раз в 280 мс
            if (holdTicks % 4 == 0) {
                act(d, 1);
            }
            return;
        }
        int step;
        if (t < 900) {
            step = 1;
        } else if (t < 1800) {
            step = 2;
        } else if (t < 3000) {
            step = 4;
        } else {
            step = 8;
        }
        act(d, step);
    }
}
