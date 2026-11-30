package jmec.ui;

import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

/**
 * Параметры одного блока: все поля сразу, каждое нарисовано фишками.
 * 2/8 - поле, 5 - изменить (фишками), * - набрать всё текстом (старая форма).
 * У нового блока поля открываются по очереди, после последнего блок сразу встаёт на место.
 */
final class ParamCanvas extends Canvas implements ExprCanvas.Done {

    static final int K_EXPR = 0;
    static final int K_NAME = 1;
    static final int K_COLOR = 2;
    static final int K_KEY = 3;
    static final int K_FREE = 4;

    private final BlockEditor ed;
    private final String type;
    private final String title;
    private final int color;
    private final String[] names;
    private final int[] kinds;
    private final String[] vals;
    private final boolean fresh;          // новый блок: поля по очереди
    private boolean auto;
    private int sel;
    private int editing = -1;
    private int scroll;
    private String flash;

    ParamCanvas(BlockEditor ed, String type, String[] old, boolean fresh) {
        this.ed = ed;
        this.type = type;
        this.fresh = fresh;
        this.auto = fresh;
        setFullScreenMode(true);
        names = Blocks.paramNames(type);
        kinds = new int[names.length];
        vals = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            kinds[i] = kindOf(type, names[i]);
            vals[i] = old != null && i < old.length ? old[i] : "";
        }
        title = Blocks.TYPES[Blocks.typeIndex(type)][1];
        color = BlockCanvas.colorOf(type);
    }

    static int kindOf(String type, String name) {
        if (name.equals("цвет")) {
            return K_COLOR;
        }
        if (name.equals("клавиша")) {
            return K_KEY;
        }
        if (name.equals("имя")) {
            return K_NAME;
        }
        if (type.equals("note")) {
            return K_FREE;
        }
        return K_EXPR;
    }

    /** Короткая подпись поля: «нота (60 = до)» -> «нота». */
    static String shortName(String n) {
        int p = n.indexOf(" (");
        return p > 0 ? n.substring(0, p) : n;
    }

    /** null - поле годится, иначе почему нет. */
    String problem(int i) {
        String v = vals[i];
        switch (kinds[i]) {
            case K_FREE:
                return null;
            case K_NAME:
                return Expr.checkName(v.trim());
            case K_KEY:
                return v.length() == 0 ? "не выбрана" : null;
            default:
                if (v.trim().length() == 0) {
                    return "пусто";
                }
                if (kinds[i] == K_COLOR && !Blocks.colorName(v).equals(v)) {
                    return null;
                }
                Vector t = Expr.parse(v);
                return t == null ? null : Expr.check(t);   // не разобралось - пусть судит компилятор
        }
    }

    void start() {
        ed.setScreen(this);
        if (fresh) {
            edit(0);
        }
    }

    private void edit(int i) {
        editing = i;
        sel = i;
        String head = shortTitle() + ": " + shortName(names[i]);
        if (kinds[i] == K_FREE) {
            ed.askText(head, vals[i], 200, new BlockEditor.TextTarget() {
                public void textEntered(String s) {
                    exprDone(s);
                }
            });
            return;
        }
        int mode = kinds[i] == K_NAME ? ExprCanvas.M_NAME : kinds[i] == K_COLOR
                ? (vals[i].length() == 0 || !Blocks.colorName(vals[i]).equals(vals[i]) ? ExprCanvas.M_COLOR
                : ExprCanvas.M_EXPR) : kinds[i] == K_KEY ? ExprCanvas.M_KEY : ExprCanvas.M_EXPR;
        ed.setScreen(new ExprCanvas(ed, head, color, vals[i], mode, this));
    }

    private String shortTitle() {
        String t = title;
        int p = t.indexOf(" ...");
        if (p > 0) {
            t = t.substring(0, p);
        }
        return t;
    }

    public void exprDone(String value) {
        int i = editing;
        editing = -1;
        if (value == null) {
            auto = false;               // отмена поля: дальше вручную
            ed.setScreen(this);
            if (fresh && allEmpty()) {
                ed.cancelForm();        // новый блок, ничего не заполнено - не добавляем
            }
            return;
        }
        vals[i] = value;
        if (auto) {
            for (int j = i + 1; j < vals.length; j++) {
                if (vals[j].length() == 0 && kinds[j] != K_FREE) {
                    edit(j);
                    return;
                }
            }
            auto = false;
            if (firstProblem() < 0) {
                ed.commitValues(vals);  // всё заполнено - блок сразу на место
                return;
            }
        }
        if (i + 1 < vals.length && !fresh) {
            sel = i;
        }
        ed.setScreen(this);
        repaint();
    }

    private boolean allEmpty() {
        for (int i = 0; i < vals.length; i++) {
            if (vals[i].length() > 0) {
                return false;
            }
        }
        return true;
    }

    private int firstProblem() {
        for (int i = 0; i < vals.length; i++) {
            if (problem(i) != null) {
                return i;
            }
        }
        return -1;
    }

    // ---------- рисование ----------

    private int labelW() {
        int m = 0;
        for (int i = 0; i < names.length; i++) {
            m = Math.max(m, ExprCanvas.F.stringWidth(shortName(names[i])));
        }
        return Math.min(m + 6, getWidth() / 2 - 8);
    }

    /** Высота строки поля i при ширине области фишек cw. */
    private int rowH(int i, int cw) {
        int ch = ExprCanvas.chipH();
        if (kinds[i] == K_EXPR || kinds[i] == K_NAME || kinds[i] == K_COLOR && Blocks.colorName(vals[i]).equals(vals[i])) {
            Vector t = Expr.parse(vals[i]);
            if (t != null && t.size() > 0) {
                int[] xy = ExprCanvas.place(t, cw);
                return xy[(t.size() - 1) * 2 + 1] + ch + 6;
            }
        }
        return ch + 6;
    }

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        int soft = h - ExprCanvas.FB.getHeight() - 3;
        g.setColor(0xF2F2F7);
        g.fillRect(0, 0, w, h);
        int lw = labelW();
        int cx = lw + 4;
        int cw = w - cx - 4;
        int top = ExprCanvas.FB.getHeight() + 6;
        int hintY = soft - ExprCanvas.F.getHeight() - 2;
        // прокрутка к выбранному полю
        int y = 0;
        int selY = 0;
        int selH = 0;
        for (int i = 0; i < vals.length; i++) {
            if (i == sel) {
                selY = y;
                selH = rowH(i, cw);
            }
            y += rowH(i, cw);
        }
        int view = hintY - top - 2;
        if (selY - scroll < 0) {
            scroll = selY;
        } else if (selY + selH - scroll > view) {
            scroll = selY + selH - view;
        }
        g.setClip(0, top, w, view + 2);
        y = top + 2 - scroll;
        for (int i = 0; i < vals.length; i++) {
            int rh = rowH(i, cw);
            String why = problem(i);
            g.setFont(ExprCanvas.F);
            g.setColor(why != null && vals[i].length() > 0 ? 0xD02020 : 0x606070);
            g.drawString(ExprCanvas.cut(shortName(names[i]), lw - 2, ExprCanvas.F), 3, y + 3,
                    Graphics.TOP | Graphics.LEFT);
            drawValue(g, i, cx, y + 1, cw);
            if (i == sel) {
                g.setColor(0x000000);
                g.drawRoundRect(1, y - 1, w - 3, rh - 2, 6, 6);
            }
            y += rh;
        }
        g.setClip(0, 0, w, h);
        ExprCanvas.titleBar(g, title, color, w);
        g.setFont(ExprCanvas.F);
        String why = vals.length > 0 ? problem(sel) : null;
        if (flash != null) {
            g.setColor(0xD02020);
            g.drawString(ExprCanvas.cut(flash, w - 6, ExprCanvas.F), 3, hintY, Graphics.TOP | Graphics.LEFT);
            flash = null;
        } else if (why != null && vals[sel].length() > 0) {
            g.setColor(0xD02020);
            g.drawString(ExprCanvas.cut(why.replace('\n', ' '), w - 6, ExprCanvas.F), 3, hintY,
                    Graphics.TOP | Graphics.LEFT);
        } else {
            g.setColor(0x606070);
            g.drawString("5 изменить  * текстом", 3, hintY, Graphics.TOP | Graphics.LEFT);
        }
        ExprCanvas.softkeys(g, "Готово", "Отмена", w, h);
    }

    private void drawValue(Graphics g, int i, int x, int y, int cw) {
        String v = vals[i];
        int ch = ExprCanvas.chipH();
        if (v.length() == 0) {
            g.setColor(0xB0B0BC);
            g.drawRoundRect(x, y, 34, ch - 1, 6, 6);
            g.setFont(ExprCanvas.F);
            g.drawString("пусто", x + 3, y + 2, Graphics.TOP | Graphics.LEFT);
            return;
        }
        if (kinds[i] == K_COLOR && !Blocks.colorName(v).equals(v)) {
            g.setColor(Integer.parseInt(v.substring(2), 16));
            g.fillRoundRect(x, y, 12, ch, 4, 4);
            g.setColor(0x606070);
            g.drawRoundRect(x, y, 11, ch - 1, 4, 4);
            g.setColor(0x202020);
            g.setFont(ExprCanvas.F);
            g.drawString(ExprCanvas.cut(Blocks.colorName(v), cw - 16, ExprCanvas.F), x + 15, y + 2,
                    Graphics.TOP | Graphics.LEFT);
            return;
        }
        if (kinds[i] == K_KEY) {
            String n = v;
            for (int k = 0; k < Blocks.KEYS.length; k++) {
                if (Blocks.KEYS[k].equals(v)) {
                    n = Blocks.KEY_NAMES[k];
                }
            }
            ExprCanvas.drawChip(g, new Expr.Tok(Expr.FN, n), x, y, ExprCanvas.F.stringWidth(n) + 6);
            return;
        }
        Vector t = kinds[i] == K_FREE ? null : Expr.parse(v);
        if (t == null) {
            g.setColor(0x202020);       // текст, который фишками не выразить
            g.setFont(ExprCanvas.F);
            g.drawString(ExprCanvas.cut(v, cw, ExprCanvas.F), x, y + 2, Graphics.TOP | Graphics.LEFT);
            return;
        }
        ExprCanvas.drawChips(g, t, x, y, cw);
    }

    // ---------- клавиши ----------

    protected void keyPressed(int code) {
        int a;
        try {
            a = getGameAction(code);
        } catch (IllegalArgumentException e) {
            a = 0;
        }
        if (code == BlockCanvas.KEY_RSOFT) {
            ed.cancelForm();
            return;
        }
        if (code == BlockCanvas.KEY_LSOFT) {
            int p = firstProblem();
            if (p < 0) {
                ed.commitValues(vals);
                return;
            }
            sel = p;
            flash = "«" + shortName(names[p]) + "»: " + problem(p).replace('\n', ' ');
        } else if (code == KEY_STAR) {
            ed.textForm(type, vals);
            return;
        } else if (a == UP || code == KEY_NUM2) {
            sel = (sel + vals.length - 1) % vals.length;
        } else if (a == DOWN || code == KEY_NUM8) {
            sel = (sel + 1) % vals.length;
        } else if (a == FIRE || code == KEY_NUM5) {
            edit(sel);
            return;
        }
        repaint();
    }
}
