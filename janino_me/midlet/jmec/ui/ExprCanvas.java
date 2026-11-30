package jmec.ui;

import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Правка одного поля блока фишками, почти без T9:
 * 0-9 - число, * - сетка знаков, # - сетка имён, стрелки - курсор.
 * Сетки 3x4 повторяют клавиатуру телефона: «* затем 7» даёт «<».
 * Режимы: выражение, выбор имени переменной, цвет, клавиша.
 */
final class ExprCanvas extends Canvas implements BlockEditor.TextTarget {

    /** Куда отдать результат: строка поля или null (отмена). */
    interface Done {
        void exprDone(String value);
    }

    static final int M_EXPR = 0;
    static final int M_NAME = 1;
    static final int M_COLOR = 2;
    static final int M_KEY = 3;

    private static final int G_NONE = 0;
    private static final int G_OPS1 = 1;
    private static final int G_OPS2 = 2;
    private static final int G_NAMES = 3;
    private static final int G_COLOR = 4;
    private static final int G_KEY = 5;

    static final Font F = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    static final Font FB = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
    static final Font FL = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_MEDIUM);

    private final BlockEditor ed;
    private final String title;
    private final int titleColor;
    private final Done done;
    private int mode;
    private final String[] names;        // имена для сетки: встроенные + переменные программы + rnd

    private Vector toks = new Vector();
    private int caret;
    private int grid = G_NONE;
    private int page;                    // страница сетки имён
    private int hi = -1;                 // подсвеченная клетка (для стрелок)
    private int pendingText;             // 1 - новое имя, 2 - текст в кавычках
    private String flash;

    ExprCanvas(BlockEditor ed, String title, int titleColor, String value, int mode, Done done) {
        this.ed = ed;
        this.title = title;
        this.titleColor = titleColor;
        this.done = done;
        this.mode = mode;
        setFullScreenMode(true);
        Vector vars = ed.varNames();
        Vector all = new Vector();
        if (mode != M_NAME && ed.isGame()) {
            all.addElement("W");
            all.addElement("H");
            all.addElement("frame");
            all.addElement("key");
        }
        for (int i = 0; i < vars.size(); i++) {
            all.addElement(vars.elementAt(i));
        }
        if (mode != M_NAME) {
            all.addElement("rnd");
        }
        names = new String[all.size()];
        all.copyInto(names);

        if (mode == M_COLOR) {
            grid = G_COLOR;
        } else if (mode == M_KEY) {
            grid = G_KEY;
        } else if (mode == M_NAME) {
            grid = G_NAMES;
        } else {
            Vector v = Expr.parse(value == null ? "" : value);
            toks = v != null ? v : new Vector();
            caret = toks.size();
        }
    }

    // ---------- цвета фишек ----------

    static int chipBg(int kind) {
        switch (kind) {
            case Expr.VAR: return 0x40B84A;
            case Expr.NUM: return 0xFFFFFF;
            case Expr.FN: return 0x4C97FF;
            case Expr.STR: return 0x9966FF;
            case Expr.LP:
            case Expr.RP: return 0xC8C8D0;
            default: return 0x5A5A6E;
        }
    }

    static int chipFg(int kind) {
        return kind == Expr.NUM || kind == Expr.LP || kind == Expr.RP ? 0x202020 : 0xFFFFFF;
    }

    static int chipH() {
        return F.getHeight() + 4;
    }

    static int chipW(Expr.Tok t, int max) {
        return Math.min(F.stringWidth(t.text) + 6, max);
    }

    /** Нарисовать одну фишку. */
    static void drawChip(Graphics g, Expr.Tok t, int x, int y, int w) {
        int h = chipH();
        g.setColor(chipBg(t.kind));
        g.fillRoundRect(x, y, w, h, 6, 6);
        if (t.kind == Expr.NUM) {
            g.setColor(0x9090A0);
            g.drawRoundRect(x, y, w - 1, h - 1, 6, 6);
        }
        g.setColor(chipFg(t.kind));
        g.setFont(F);
        g.drawString(cut(t.text, w - 4, F), x + 3, y + 2, Graphics.TOP | Graphics.LEFT);
    }

    /**
     * Раскладка фишек с переносом. Возвращает x,y (относительно x0,y0) для каждой фишки
     * и ещё одну пару - место после последней.
     */
    static int[] place(Vector toks, int width) {
        int[] xy = new int[(toks.size() + 1) * 2];
        int x = 0;
        int y = 0;
        int lh = chipH() + 3;
        for (int i = 0; i < toks.size(); i++) {
            int w = chipW((Expr.Tok) toks.elementAt(i), width);
            if (x > 0 && x + w > width) {
                x = 0;
                y += lh;
            }
            xy[i * 2] = x;
            xy[i * 2 + 1] = y;
            x += w + 2;
        }
        if (x > width - 3 && toks.size() > 0) {
            x = 0;
            y += lh;
        }
        xy[toks.size() * 2] = x;
        xy[toks.size() * 2 + 1] = y;
        return xy;
    }

    static int drawChips(Graphics g, Vector toks, int x0, int y0, int width) {
        int[] xy = place(toks, width);
        for (int i = 0; i < toks.size(); i++) {
            Expr.Tok t = (Expr.Tok) toks.elementAt(i);
            drawChip(g, t, x0 + xy[i * 2], y0 + xy[i * 2 + 1], chipW(t, width));
        }
        return xy[toks.size() * 2 + 1] + (toks.size() > 0 && xy[toks.size() * 2] == 0 ? 0 : chipH() + 3);
    }

    static String cut(String s, int width, Font f) {
        if (f.stringWidth(s) <= width) {
            return s;
        }
        while (s.length() > 1 && f.stringWidth(s + "..") > width) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    static void titleBar(Graphics g, String text, int color, int w) {
        g.setColor(color);
        g.fillRect(0, 0, w, FB.getHeight() + 4);
        g.setColor(0xFFFFFF);
        g.setFont(FB);
        g.drawString(cut(text, w - 6, FB), 3, 2, Graphics.TOP | Graphics.LEFT);
    }

    static void softkeys(Graphics g, String left, String right, int w, int h) {
        int y = h - FB.getHeight() - 3;
        g.setColor(0x303040);
        g.fillRect(0, y, w, h - y);
        g.setColor(0xFFFFFF);
        g.setFont(FB);
        g.drawString(left, 3, y + 2, Graphics.TOP | Graphics.LEFT);
        g.drawString(right, w - 3, y + 2, Graphics.TOP | Graphics.RIGHT);
    }

    /** Галочка или крестик линиями: в шрифте телефона значков может не быть. */
    static void mark(Graphics g, boolean ok, int x, int y) {
        if (ok) {
            g.setColor(0x1E8C2E);
            g.drawLine(x, y + 4, x + 2, y + 7);
            g.drawLine(x + 1, y + 4, x + 3, y + 7);
            g.drawLine(x + 2, y + 7, x + 7, y);
            g.drawLine(x + 3, y + 7, x + 8, y);
        } else {
            g.setColor(0xD02020);
            g.drawLine(x, y, x + 6, y + 6);
            g.drawLine(x + 1, y, x + 7, y + 6);
            g.drawLine(x + 6, y, x, y + 6);
            g.drawLine(x + 7, y, x + 1, y + 6);
        }
    }

    // ---------- сетки ----------

    private static final String[] KEYPAD = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#"};
    private static final String[] OPS1 = {"+", "-", "*", "/", "%", "(", "<", ">", ")", "==", "!=", "ещё"};
    // подпись после пробела - подсказка словами, в выражение идёт только знак
    private static final String[] OPS2 = {"<=", ">=", "! не", "&& и", "|| или", ",", "", "", "", "", "", "назад"};

    private int namePages() {
        return Math.max(1, (names.length + 8) / 9);
    }

    /** Подпись клетки и её вид (Expr.*, -1 - служебная, -2 - цвет). */
    private String cellLabel(int i) {
        switch (grid) {
            case G_OPS1: return OPS1[i];
            case G_OPS2: return OPS2[i];
            case G_NAMES:
                if (i < 9) {
                    int k = page * 9 + i;
                    return k < names.length ? names[k] : "";
                }
                if (i == 9) {
                    return "новое";
                }
                if (i == 10) {
                    return mode == M_NAME ? "" : "текст";
                }
                return namePages() > 1 ? "ещё" : "";
            case G_COLOR:
                return i < Blocks.COLORS.length ? "" : "выраж.";
            case G_KEY:
                return i < Blocks.KEY_NAMES.length ? Blocks.KEY_NAMES[i] : "";
            default: return "";
        }
    }

    private int cellKind(int i) {
        String l = cellLabel(i);
        switch (grid) {
            case G_OPS1:
                return i == 11 ? -1 : (i == 5 ? Expr.LP : i == 8 ? Expr.RP : Expr.OP);
            case G_OPS2:
                return i == 11 || l.length() == 0 ? -1 : (i == 5 ? Expr.COMMA : Expr.OP);
            case G_NAMES:
                if (i < 9) {
                    return l.equals("rnd") ? Expr.FN : l.length() == 0 ? -1 : Expr.VAR;
                }
                return i == 10 && l.length() > 0 ? Expr.STR : -1;
            case G_COLOR:
                return i < Blocks.COLORS.length ? -2 : -1;
            default:
                return l.length() == 0 ? -1 : Expr.FN;
        }
    }

    private String gridTitle() {
        switch (grid) {
            case G_OPS1: return "Знак: нажми клавишу";
            case G_OPS2: return "Знаки, стр. 2";
            case G_NAMES: return (mode == M_NAME ? "Какая переменная" : "Имя") + (namePages() > 1
                    ? " " + (page + 1) + "/" + namePages() : mode == M_NAME ? "?" : ": нажми клавишу");
            case G_COLOR: return "Цвет: нажми клавишу";
            default: return "Клавиша: нажми";
        }
    }

    private void paintGrid(Graphics g, int y0, int w, int bottom) {
        g.setColor(0xE4E4EC);
        g.fillRect(0, y0, w, bottom - y0);
        g.setFont(FB);
        if (flash != null) {
            g.setColor(0xD02020);       // например «имя - только латиница»
            g.drawString(cut(flash, w - 6, FB), 3, y0 + 1, Graphics.TOP | Graphics.LEFT);
            flash = null;
        } else {
            g.setColor(0x303040);
            g.drawString(cut(gridTitle(), w - 6, FB), 3, y0 + 1, Graphics.TOP | Graphics.LEFT);
        }
        int top = y0 + FB.getHeight() + 2;
        int cw = (w - 4) / 3;
        int ch = (bottom - top - 1) / 4;
        for (int i = 0; i < 12; i++) {
            int cx = 2 + (i % 3) * cw;
            int cy = top + (i / 3) * ch;
            String lab = cellLabel(i);
            int kind = cellKind(i);
            int bg;
            int fg;
            if (kind == -2) {
                bg = Integer.parseInt(Blocks.COLORS[i][0].substring(2), 16);
                int lum = ((bg >> 16) * 3 + ((bg >> 8) & 255) * 6 + (bg & 255)) / 10;
                fg = lum < 110 ? 0xFFFFFF : 0x202020;
            } else if (kind == -1) {
                bg = lab.length() == 0 ? 0xE4E4EC : 0xFFFFFF;
                fg = 0x202020;
            } else {
                bg = chipBg(kind);
                fg = chipFg(kind);
            }
            g.setColor(bg);
            g.fillRoundRect(cx + 1, cy + 1, cw - 2, ch - 2, 7, 7);
            if (kind == -1 && lab.length() > 0 || kind == -2 || kind == Expr.NUM) {
                g.setColor(0x9090A0);
                g.drawRoundRect(cx + 1, cy + 1, cw - 3, ch - 3, 7, 7);
            }
            if (i == hi) {
                g.setColor(0x000000);
                g.drawRoundRect(cx, cy, cw - 1, ch - 1, 8, 8);
                g.drawRoundRect(cx + 1, cy + 1, cw - 3, ch - 3, 7, 7);
            }
            if (lab.length() == 0 && kind != -2) {
                continue;
            }
            g.setColor(kind == -1 || kind == Expr.NUM || kind == Expr.LP || kind == Expr.RP ? 0x707080 : fg);
            g.setFont(F);
            g.drawString(KEYPAD[i], cx + 3, cy + 1, Graphics.TOP | Graphics.LEFT);
            Font f = lab.length() <= 3 && FL.stringWidth(lab) <= cw - 14 ? FL : F;
            String s = cut(lab, cw - 12, f);
            int tw = f.stringWidth(s);
            int lx = Math.max(cx + 10, cx + (cw - tw) / 2 + 2);
            if (lx + tw > cx + cw - 3) {
                lx = cx + cw - 3 - tw;
            }
            g.setColor(fg);
            g.setFont(f);
            g.drawString(s, lx, cy + ch - f.getHeight() - 2, Graphics.TOP | Graphics.LEFT);
        }
    }

    // ---------- рисование ----------

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        int soft = h - FB.getHeight() - 3;
        g.setColor(0xF2F2F7);
        g.fillRect(0, 0, w, h);
        titleBar(g, title, titleColor, w);
        int y0 = FB.getHeight() + 8;
        boolean onlyGrid = mode != M_EXPR;
        if (onlyGrid) {
            paintGrid(g, y0 - 2, w, soft - 1);
            softkeys(g, "", "Отмена", w, h);
            return;
        }
        int lh = chipH() + 3;
        int[] xy = place(toks, w - 6);
        int caretLine = xy[caret * 2 + 1] / lh;
        int lines = xy[toks.size() * 2 + 1] / lh + 1;
        int gridTop = grid != G_NONE ? y0 + lh + 2 : soft;
        int fit = grid != G_NONE ? 1 : Math.max(1, Math.min(lines, (soft - y0 - 3 * F.getHeight()) / lh));
        int first = Math.max(0, Math.min(caretLine - fit + 1, lines - fit));
        if (caretLine < first) {
            first = caretLine;
        }
        g.setClip(0, y0 - 2, w, fit * lh + 2);
        for (int i = 0; i < toks.size(); i++) {
            Expr.Tok t = (Expr.Tok) toks.elementAt(i);
            int ly = xy[i * 2 + 1] / lh;
            if (ly >= first && ly < first + fit) {
                drawChip(g, t, 3 + xy[i * 2], y0 + xy[i * 2 + 1] - first * lh, chipW(t, w - 6));
            }
        }
        int cx = 3 + xy[caret * 2] - 2;
        int cy = y0 + xy[caret * 2 + 1] - first * lh;
        if (caret < toks.size() && xy[caret * 2] == 0 && caret > 0) {
            cx = 1;
        }
        g.setColor(0xE02020);
        g.fillRect(Math.max(0, cx), cy - 1, 2, chipH() + 2);
        g.setClip(0, 0, w, h);
        if (grid != G_NONE) {
            paintGrid(g, gridTop, w, soft - 1);
            softkeys(g, "", "Отмена", w, h);
            return;
        }
        // проверка и подсказки
        int y = y0 + fit * lh + 3;
        String err = Expr.check(toks);
        g.setFont(F);
        if (flash != null) {
            g.setColor(0xD02020);
            g.drawString(flash, 3, y, Graphics.TOP | Graphics.LEFT);
            y += F.getHeight() + 1;
            flash = null;
        }
        if (err == null) {
            mark(g, true, 3, y + 2);
            g.setColor(0x1E8C2E);
            g.drawString("всё верно", 15, y, Graphics.TOP | Graphics.LEFT);
            y += F.getHeight() + 4;
        } else if (toks.size() > 0) {
            mark(g, false, 3, y + 3);
            g.setColor(0xD02020);
            int p = 0;
            int x = 15;
            while (p <= err.length()) {
                int e = err.indexOf('\n', p);
                if (e < 0) {
                    e = err.length();
                }
                g.drawString(cut(err.substring(p, e), w - x - 2, F), x, y, Graphics.TOP | Graphics.LEFT);
                y += F.getHeight() + 1;
                p = e + 1;
            }
            y += 3;
        }
        String[] hint = {"0-9  число", "*  знак   #  имя", "стрелки - курсор"};
        g.setColor(0x505060);
        for (int i = 0; i < hint.length && y + F.getHeight() <= soft; i++) {
            g.drawString(hint[i], 3, y, Graphics.TOP | Graphics.LEFT);
            y += F.getHeight() + 1;
        }
        softkeys(g, "Готово", toks.size() == 0 ? "Назад" : "Стереть", w, h);
    }

    // ---------- правка ----------

    private void insert(Expr.Tok t) {
        toks.insertElementAt(t, caret++);
    }

    private void digit(char d) {
        if (caret > 0) {
            Expr.Tok p = (Expr.Tok) toks.elementAt(caret - 1);
            if (p.kind == Expr.NUM && !p.text.startsWith("0x") && p.text.length() < 9) {
                p.text = p.text.equals("0") ? String.valueOf(d) : p.text + d;
                return;
            }
        }
        insert(new Expr.Tok(Expr.NUM, String.valueOf(d)));
    }

    private void backspace() {
        if (caret == 0) {
            return;
        }
        Expr.Tok p = (Expr.Tok) toks.elementAt(caret - 1);
        if (p.kind == Expr.NUM && p.text.length() > 1 && !p.text.startsWith("0x")) {
            p.text = p.text.substring(0, p.text.length() - 1);
        } else {
            toks.removeElementAt(--caret);
        }
    }

    /** Нажата клетка сетки i (0..11 в порядке клавиатуры). */
    private void pick(int i) {
        String lab = cellLabel(i);
        switch (grid) {
            case G_OPS1:
                if (i == 11) {
                    grid = G_OPS2;
                    hi = -1;
                    return;
                }
                insert(new Expr.Tok(cellKind(i), lab));
                break;
            case G_OPS2:
                if (i == 11) {
                    grid = G_OPS1;
                    hi = -1;
                    return;
                }
                if (lab.length() == 0) {
                    return;
                }
                int sp = lab.indexOf(' ');
                insert(new Expr.Tok(cellKind(i), sp > 0 ? lab.substring(0, sp) : lab));
                break;
            case G_NAMES:
                if (i == 9) {
                    pendingText = 1;
                    ed.askText("Новое имя (латиницей)", "", 24, this);
                    return;
                }
                if (i == 10) {
                    if (lab.length() == 0) {
                        return;
                    }
                    pendingText = 2;
                    ed.askText("Текст (без кавычек)", "", 100, this);
                    return;
                }
                if (i == 11) {
                    if (namePages() > 1) {
                        page = (page + 1) % namePages();
                        hi = -1;
                    }
                    return;
                }
                if (lab.length() == 0) {
                    return;
                }
                if (mode == M_NAME) {
                    done.exprDone(lab);
                    return;
                }
                if (lab.equals("rnd")) {
                    insert(new Expr.Tok(Expr.FN, "rnd"));
                    insert(new Expr.Tok(Expr.LP, "("));
                } else {
                    insert(new Expr.Tok(Expr.VAR, lab));
                }
                break;
            case G_COLOR:
                if (i < Blocks.COLORS.length) {
                    done.exprDone(Blocks.COLORS[i][0]);
                    return;
                }
                mode = M_EXPR;             // свой цвет: числом 0xRRGGBB или переменной
                toks = new Vector();
                caret = 0;
                break;
            case G_KEY:
                if (i < Blocks.KEYS.length) {
                    done.exprDone(Blocks.KEYS[i]);
                }
                return;
            default:
                break;
        }
        grid = G_NONE;
        hi = -1;
    }

    public void textEntered(String s) {
        ed.setScreen(this);
        if (s == null) {
            return;
        }
        if (pendingText == 1) {
            s = s.trim();
            String why = Expr.checkName(s);
            if (why != null) {
                flash = why;
                grid = mode == M_NAME ? G_NAMES : G_NONE;
                repaint();
                return;
            }
            if (mode == M_NAME) {
                done.exprDone(s);
                return;
            }
            insert(new Expr.Tok(Expr.VAR, s));
        } else {
            insert(new Expr.Tok(Expr.STR, Expr.quote(s)));
        }
        grid = G_NONE;
        hi = -1;
        repaint();
    }

    private int action(int code) {
        try {
            return getGameAction(code);
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    private static int cellOfKey(int code) {
        if (code >= KEY_NUM1 && code <= KEY_NUM9) {
            return code - KEY_NUM1;
        }
        return code == KEY_STAR ? 9 : code == KEY_NUM0 ? 10 : code == KEY_POUND ? 11 : -1;
    }

    protected void keyPressed(int code) {
        if (grid != G_NONE) {
            int cell = cellOfKey(code);
            if (cell >= 0) {
                pick(cell);
            } else if (code == BlockCanvas.KEY_RSOFT) {
                if (mode != M_EXPR) {
                    done.exprDone(null);
                    return;
                }
                grid = G_NONE;
                hi = -1;
            } else {
                int a = action(code);
                if (a == FIRE && hi >= 0) {
                    pick(hi);
                } else if (a == LEFT || a == RIGHT || a == UP || a == DOWN) {
                    if (hi < 0) {
                        hi = 4;
                    } else if (a == LEFT) {
                        hi = (hi + 11) % 12;
                    } else if (a == RIGHT) {
                        hi = (hi + 1) % 12;
                    } else if (a == UP) {
                        hi = (hi + 9) % 12;
                    } else {
                        hi = (hi + 3) % 12;
                    }
                }
            }
            repaint();
            return;
        }
        if (code >= KEY_NUM0 && code <= KEY_NUM9) {
            digit((char) code);
        } else if (code == KEY_STAR) {
            grid = G_OPS1;
        } else if (code == KEY_POUND) {
            grid = G_NAMES;
            page = 0;
        } else if (code == BlockCanvas.KEY_RSOFT) {
            if (toks.size() == 0) {
                done.exprDone(null);
                return;
            }
            backspace();
        } else if (code == BlockCanvas.KEY_LSOFT || action(code) == FIRE) {
            String err = Expr.check(toks);
            if (err == null) {
                done.exprDone(Expr.join(toks));
                return;
            }
            flash = "сначала исправь:";
        } else {
            int a = action(code);
            if (a == LEFT && caret > 0) {
                caret--;
            } else if (a == RIGHT && caret < toks.size()) {
                caret++;
            } else if (a == UP) {
                caret = 0;
            } else if (a == DOWN) {
                caret = toks.size();
            }
        }
        repaint();
    }

    protected void keyRepeated(int code) {
        int a = action(code);
        if (grid == G_NONE && (code == BlockCanvas.KEY_RSOFT || (code < KEY_NUM0 || code > KEY_NUM9)
                && (a == LEFT || a == RIGHT))) {
            keyPressed(code);
        }
    }
}
