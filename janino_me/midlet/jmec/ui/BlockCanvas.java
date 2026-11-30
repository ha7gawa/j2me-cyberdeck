package jmec.ui;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Графический конструктор в духе Scratch: цветные блоки, «С»-скобки вокруг вложенных,
 * палитра с категориями. Всё с клавиатуры: стрелки, 5, цифры, софт-клавиши.
 */
final class BlockCanvas extends Canvas {

    static final int KEY_LSOFT = -6;
    static final int KEY_RSOFT = -7;

    private final BlockEditor ed;
    private final Blocks prog;
    private final Font font = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    private final Font bold = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);

    int sel = 1;                        // выбранный блок
    private int scroll;                 // сдвиг по вертикали в пикселях
    private boolean grab;               // режим переноса (клавиша 0)
    private boolean delAsk;             // ждём второго нажатия 7
    private int delEnd;                 // конец поддерева, которое удалится
    private String toast;               // короткая подсказка внизу
    private int phase;                  // подсказка клавиш чередуется каждые 2 с
    private java.util.Timer timer;

    // палитра
    private boolean palette;
    private boolean palInside;
    private int cat;
    private int palSel;
    private int palTop;                 // первый видимый блок палитры

    static final String[] CATS = {"Управление", "Переменные", "Рисование", "Звук", "Другое"};
    static final String[][] CAT_TYPES = {
        {"if", "else", "repeat", "while", "keyif", "wait", "stop"},
        {"set", "add"},
        {"clear", "rect", "circle", "line", "text"},
        {"tone"},
        {"print", "note"},
    };

    // раскладка: y каждого блока и «крышки» контейнеров
    private int[] rowY;
    private int[] capY;                 // для контейнера: y нижней крышки, иначе -1

    BlockCanvas(BlockEditor ed, Blocks prog) {
        this.ed = ed;
        this.prog = prog;
        setFullScreenMode(true);
    }

    private int rowH() {
        return font.getHeight() + 6;
    }

    private static final int CAP = 5;
    private static final int STEP = 7;   // сдвиг вложенного уровня

    protected void showNotify() {
        timer = new java.util.Timer();
        timer.schedule(new java.util.TimerTask() {
            public void run() {
                phase++;
                if (!palette && !grab && !delAsk) {
                    repaint(0, viewH(), getWidth(), getHeight() - viewH());
                }
            }
        }, 2000, 2000);
    }

    protected void hideNotify() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
    }

    // ---------- цвета как в Scratch ----------

    static int colorOf(String t) {
        if (t.equals(Blocks.START) || t.equals(Blocks.FRAME) || t.equals(Blocks.KEY) || t.equals(Blocks.MAIN)) {
            return 0xFFBF00;            // события - жёлтые
        }
        if (t.equals("if") || t.equals("else") || t.equals("repeat") || t.equals("while") || t.equals("wait")
                || t.equals("stop")) {
            return 0xFFAB19;            // управление - оранжевые
        }
        if (t.equals("keyif")) {
            return 0x5CB1D6;            // сенсоры - голубые
        }
        if (t.equals("set") || t.equals("add")) {
            return 0x40B84A;            // переменные - зелёные (оранжевые у Scratch на 128x160 не отличить от «если»)
        }
        if (t.equals("tone")) {
            return 0xCF63CF;            // звук - розовые
        }
        if (t.equals("clear") || t.equals("rect") || t.equals("circle") || t.equals("line") || t.equals("text")) {
            return 0x4C97FF;            // рисование - синие
        }
        if (t.equals("print")) {
            return 0x9966FF;            // вывод - фиолетовые
        }
        return 0x8C8C8C;                // комментарий - серый
    }

    private static int darker(int c) {
        return ((c >> 17 & 0x7F) << 16) | ((c >> 9 & 0x7F) << 8) | (c >> 1 & 0x7F);
    }

    // ---------- раскладка ----------

    void layout() {
        int n = prog.size();
        rowY = new int[n];
        capY = new int[n];
        int[] stack = new int[64];
        int top = 0;
        int y = 2;
        int rh = rowH();
        for (int i = 0; i < n; i++) {
            capY[i] = -1;
            int d = prog.get(i).depth;
            while (top > 0 && prog.get(stack[top - 1]).depth >= d) {
                capY[stack[--top]] = y;
                y += CAP + 1;
            }
            if (d == 0 && i > 0) {
                y += 4;                 // зазор между разделами
            }
            rowY[i] = y;
            y += rh;
            if (Blocks.isContainer(prog.get(i).type) && top < stack.length) {
                stack[top++] = i;
            }
        }
        while (top > 0) {
            capY[stack[--top]] = y;
            y += CAP + 1;
        }
    }

    private int viewH() {
        return getHeight() - font.getHeight() - 4;
    }

    void select(int i) {
        if (i < 0) {
            i = 0;
        }
        if (i >= prog.size()) {
            i = prog.size() - 1;
        }
        sel = i;
        layout();
        int rh = rowH();
        // у контейнера стараемся показать и нижнюю крышку
        int bottom = capY[sel] >= 0 && capY[sel] - rowY[sel] < viewH() - rh ? capY[sel] + CAP : rowY[sel] + rh;
        if (rowY[sel] - scroll < 0) {
            scroll = rowY[sel] - 2;
        } else if (bottom - scroll > viewH()) {
            scroll = bottom - viewH() + 2;
        }
        if (scroll < 0) {
            scroll = 0;
        }
        repaint();
    }

    // ---------- рисование ----------

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        if (rowY == null || rowY.length != prog.size()) {
            layout();
        }
        g.setColor(0xF2F2F7);
        g.fillRect(0, 0, w, h);
        if (palette) {
            paintPalette(g, w, h);
            return;
        }
        g.setFont(font);
        int rh = rowH();
        // сначала «С»-скобки контейнеров (под блоками)
        for (int i = 0; i < prog.size(); i++) {
            if (capY[i] >= 0) {
                int x = 2 + prog.get(i).depth * STEP;
                int c = colorOf(prog.get(i).type);
                g.setColor(c);
                g.fillRect(x, rowY[i] - scroll + rh - 2, STEP - 1, capY[i] - rowY[i] - rh + 2);
                g.fillRoundRect(x, capY[i] - scroll, Math.min(w - x - 2, 44), CAP, 4, 4);
            }
        }
        for (int i = 0; i < prog.size(); i++) {
            int y = rowY[i] - scroll;
            if (y > viewH() || y + rh < 0) {
                continue;
            }
            Blocks.Block b = prog.get(i);
            int x = 2 + b.depth * STEP;
            int c = colorOf(b.type);
            int bw = w - x - 2;
            g.setColor(c);
            if (b.depth == 0) {
                g.fillRoundRect(x, y, bw, rh - 1, 10, 10);       // «шапка» события
            } else {
                g.fillRoundRect(x, y, bw, rh - 1, 5, 5);
                g.setColor(darker(c));
                g.fillRect(x + 6, y + rh - 2, 8, 2);             // «зубчик» снизу, как у Scratch
            }
            String label = prog.label(i).trim();
            if (label.startsWith("==")) {
                label = label.substring(3, label.length() - 3);
            }
            g.setColor(b.depth == 0 ? 0x302000 : 0xFFFFFF);
            g.setFont(b.depth == 0 ? bold : font);
            g.drawString(cut(label, bw - 6, b.depth == 0 ? bold : font), x + 4, y + 3, Graphics.TOP | Graphics.LEFT);
            if (delAsk && i > sel && i < delEnd) {
                g.setColor(0xFF2020);   // всё, что удалится вместе с выбранным
                g.drawRoundRect(x, y, bw - 1, rh - 2, 5, 5);
            }
            if (i == sel) {
                g.setColor(grab || delAsk ? 0xFF2020 : 0x000000);
                g.drawRoundRect(x - 1, y - 1, bw + 1, rh, 6, 6);
                g.drawRoundRect(x, y, bw - 1, rh - 2, 5, 5);
            }
        }
        // подсказка клавиш
        int by = viewH();
        g.setColor(0x303040);
        g.fillRect(0, by, w, h - by);
        g.setColor(0xFFFFFF);
        g.setFont(font);
        String hint = toast != null ? toast
                : grab ? "2/8 нести  0 положить"
                : (phase & 1) == 0 ? "5 изм  1 после  3 внутрь" : "0 нести  7 удал  # пуск";
        g.drawString(cut(hint, w - 4, font), 2, by + 2, Graphics.TOP | Graphics.LEFT);
        toast = null;
    }

    private static String cut(String s, int width, Font f) {
        if (f.stringWidth(s) <= width) {
            return s;
        }
        while (s.length() > 1 && f.stringWidth(s + "..") > width) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    private void paintPalette(Graphics g, int w, int h) {
        g.setFont(bold);
        String[] items = palItems();
        int c = items.length > 0 ? colorOf(items[0]) : 0x808080;
        g.setColor(c);
        g.fillRect(0, 0, w, bold.getHeight() + 4);
        g.setColor(0xFFFFFF);
        g.drawString("< " + CATS[cat] + " >", w / 2, 2, Graphics.TOP | Graphics.HCENTER);
        g.setFont(font);
        int rh = rowH() + 2;
        int y0 = bold.getHeight() + 8;
        int fit = (viewH() - y0) / rh;
        if (palSel < palTop) {
            palTop = palSel;
        } else if (palSel >= palTop + fit) {
            palTop = palSel - fit + 1;
        }
        for (int i = palTop; i < items.length && i < palTop + fit; i++) {
            int y = y0 + (i - palTop) * rh;
            int bc = colorOf(items[i]);
            g.setColor(bc);
            g.fillRoundRect(6, y, w - 12, rh - 3, 5, 5);
            if (Blocks.isContainer(items[i])) {
                g.fillRect(6, y + rh - 5, 5, 4);                 // намёк на «С»-скобку
            }
            g.setColor(0xFFFFFF);
            g.drawString(cut(Blocks.TYPES[Blocks.typeIndex(items[i])][1], w - 20, font), 10, y + 3,
                    Graphics.TOP | Graphics.LEFT);
            if (i == palSel) {
                g.setColor(0x000000);
                g.drawRoundRect(5, y - 1, w - 11, rh - 1, 6, 6);
            }
        }
        // полоса прокрутки, если всё не влезло
        if (items.length > fit) {
            int track = fit * rh;
            g.setColor(0xC0C0C8);
            g.fillRect(w - 4, y0, 3, track);
            g.setColor(0x606070);
            g.fillRect(w - 4, y0 + track * palTop / items.length, 3, track * fit / items.length);
        }
        g.setColor(0x303040);
        g.fillRect(0, viewH(), w, h - viewH());
        g.setColor(0xFFFFFF);
        g.drawString(palInside ? "5 взять внутрь  4/6 разд." : "5 взять после  4/6 разд.", 2, viewH() + 2,
                Graphics.TOP | Graphics.LEFT);
    }

    private String[] palItems() {
        String[] all = CAT_TYPES[cat];
        int n = 0;
        for (int i = 0; i < all.length; i++) {
            if (ed.allowed(all[i])) {
                n++;
            }
        }
        String[] r = new String[n];
        n = 0;
        for (int i = 0; i < all.length; i++) {
            if (ed.allowed(all[i])) {
                r[n++] = all[i];
            }
        }
        return r;
    }

    // ---------- клавиши ----------

    void openPalette(boolean inside) {
        if (inside && !Blocks.isContainer(prog.get(sel).type)) {
            toast = "внутрь - в разделы и скобки";
            repaint();
            return;
        }
        palInside = inside;
        palette = true;
        palSel = 0;
        palTop = 0;
        if (palItems().length == 0) {
            nextCat(1);
        }
        repaint();
    }

    private void nextCat(int dir) {
        for (int k = 0; k < CATS.length; k++) {
            cat = (cat + dir + CATS.length) % CATS.length;
            if (palItems().length > 0) {
                break;
            }
        }
        palSel = 0;
        palTop = 0;
    }

    private int action(int code) {
        try {
            return getGameAction(code);
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    protected void keyPressed(int code) {
        int a = action(code);
        if (palette) {
            String[] items = palItems();
            if (code == KEY_RSOFT) {
                palette = false;
            } else if (a == LEFT || code == KEY_NUM4) {
                nextCat(-1);
            } else if (a == RIGHT || code == KEY_NUM6) {
                nextCat(1);
            } else if (a == UP || code == KEY_NUM2) {
                palSel = (palSel + items.length - 1) % items.length;
            } else if (a == DOWN || code == KEY_NUM8) {
                palSel = (palSel + 1) % items.length;
            } else if ((a == FIRE || code == KEY_NUM5) && items.length > 0) {
                palette = false;
                ed.addBlock(sel, items[palSel], palInside);
                return;
            }
            repaint();
            return;
        }
        if (code == KEY_LSOFT) {
            ed.showMenu();
            return;
        }
        if (code == KEY_RSOFT) {
            ed.leave();
            return;
        }
        if (code != KEY_NUM7 && delAsk) {
            delAsk = false;             // любая другая клавиша - отмена удаления
            repaint();
            return;
        }
        if (grab) {
            if (a == UP || code == KEY_NUM2) {
                select(prog.move(sel, true));
                ed.changed();
            } else if (a == DOWN || code == KEY_NUM8) {
                select(prog.move(sel, false));
                ed.changed();
            } else if (code == KEY_NUM0 || a == FIRE) {
                grab = false;
                repaint();
            }
            return;
        }
        if (code == KEY_NUM1) {
            openPalette(false);
        } else if (code == KEY_NUM3) {
            openPalette(true);
        } else if (code == KEY_NUM7) {
            if (prog.get(sel).depth == 0) {
                toast = "раздел удалить нельзя";
            } else if (!delAsk) {
                delAsk = true;
                delEnd = prog.subtreeEnd(sel);
                toast = "7 ещё раз = удалить";
            } else {
                delAsk = false;
                prog.delete(sel);
                ed.changed();
                select(sel - 1);
                return;
            }
            repaint();
        } else if (code == KEY_NUM0) {
            if (prog.get(sel).depth == 0) {
                toast = "раздел не переносится";
            } else {
                grab = true;
            }
            repaint();
        } else if (code == KEY_POUND) {
            ed.runNow();
        } else if (a == UP || code == KEY_NUM2) {
            select(sel - 1);
        } else if (a == DOWN || code == KEY_NUM8) {
            select(sel + 1);
        } else if (a == FIRE || code == KEY_NUM5) {
            ed.editBlock(sel);
        }
    }

    protected void keyRepeated(int code) {
        int a = action(code);
        if (!palette && !grab && !delAsk && (a == UP || a == DOWN)) {
            keyPressed(code);
        }
    }
}
