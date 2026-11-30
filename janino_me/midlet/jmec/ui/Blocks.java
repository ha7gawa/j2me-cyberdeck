package jmec.ui;

import java.util.Vector;

/**
 * Программа из блоков для конструктора JME Javac: список блоков с глубиной вложенности,
 * запись в текст (файл .blk) и перевод в Java. Без lcdui - проверяется на ПК.
 *
 * Два вида программ:
 *   GAME - холст: разделы «При запуске», «Каждый кадр» (25 кадров в секунду), «При нажатии клавиши»;
 *   TEXT - текстовая: раздел «Программа», вывод через «Напечатать».
 * Все переменные - целые (int). Встроенные: W, H (размер экрана), frame (номер кадра), key (код клавиши).
 * В выражениях можно писать rnd(a, b) - случайное от a до b.
 */
final class Blocks {

    // разделы (глубина 0)
    static final String START = "start";
    static final String FRAME = "frame";
    static final String KEY = "key";
    static final String MAIN = "main";

    /** Тип, подпись в списке добавления, имена параметров, контейнер ли. */
    static final String[][] TYPES = {
        {"set", "Переменная = ...", "имя|значение", "0"},
        {"add", "Переменная += ...", "имя|на сколько", "0"},
        {"if", "Если ...", "условие", "1"},
        {"else", "Иначе", "", "1"},
        {"repeat", "Повторить N раз", "сколько раз", "1"},
        {"while", "Пока ...", "условие", "1"},
        {"keyif", "Если зажата клавиша", "клавиша", "1"},
        {"clear", "Залить экран", "цвет", "0"},
        {"rect", "Прямоугольник", "x|y|ширина|высота|цвет", "0"},
        {"circle", "Круг", "x|y|радиус|цвет", "0"},
        {"line", "Линия", "x1|y1|x2|y2|цвет", "0"},
        {"text", "Текст на экране", "x|y|текст (в кавычках) или выражение|цвет", "0"},
        {"print", "Напечатать", "текст (в кавычках) или выражение", "0"},
        {"tone", "Звук", "нота (60 = до)|длительность мс", "0"},
        {"wait", "Подождать", "миллисекунд", "0"},
        {"stop", "Закончить программу", "", "0"},
        {"note", "Комментарий", "текст", "0"},
    };

    static final String[] KEYS = {"LEFT", "RIGHT", "UP", "DOWN", "FIRE"};
    static final String[] KEY_NAMES = {"влево", "вправо", "вверх", "вниз", "центр"};
    static final String[][] COLORS = {
        {"0x000000", "чёрный"}, {"0xFFFFFF", "белый"}, {"0xFF0000", "красный"}, {"0x00C000", "зелёный"},
        {"0x2060FF", "синий"}, {"0xFFD000", "жёлтый"}, {"0xFF8000", "оранжевый"}, {"0xC040FF", "фиолетовый"},
        {"0x00C0C0", "бирюзовый"}, {"0x808080", "серый"}, {"0x203040", "тёмно-синий"},
    };

    /** Один блок. */
    static final class Block {
        int depth;
        String type;
        String[] p;

        Block(int depth, String type, String[] p) {
            this.depth = depth;
            this.type = type;
            this.p = p;
        }
    }

    boolean game;
    final Vector list = new Vector();     // Block

    static Blocks newGame() {
        Blocks b = new Blocks();
        b.game = true;
        b.list.addElement(new Block(0, START, new String[0]));
        b.list.addElement(new Block(0, FRAME, new String[0]));
        b.list.addElement(new Block(0, KEY, new String[0]));
        return b;
    }

    static Blocks newText() {
        Blocks b = new Blocks();
        b.game = false;
        b.list.addElement(new Block(0, MAIN, new String[0]));
        return b;
    }

    Block get(int i) {
        return (Block) list.elementAt(i);
    }

    int size() {
        return list.size();
    }

    static int typeIndex(String type) {
        for (int i = 0; i < TYPES.length; i++) {
            if (TYPES[i][0].equals(type)) {
                return i;
            }
        }
        return -1;
    }

    static boolean isContainer(String type) {
        if (type.equals(START) || type.equals(FRAME) || type.equals(KEY) || type.equals(MAIN)) {
            return true;
        }
        int t = typeIndex(type);
        return t >= 0 && TYPES[t][3].equals("1");
    }

    static String[] paramNames(String type) {
        int t = typeIndex(type);
        if (t < 0 || TYPES[t][2].length() == 0) {
            return new String[0];
        }
        return split(TYPES[t][2], '|');
    }

    static String[] split(String s, char sep) {
        Vector v = new Vector();
        StringBuffer cur = new StringBuffer();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                cur.append(s.charAt(++i));
            } else if (c == sep) {
                v.addElement(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        v.addElement(cur.toString());
        String[] r = new String[v.size()];
        v.copyInto(r);
        return r;
    }

    static String escape(String s) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '|' || c == '\\') {
                b.append('\\');
            }
            if (c == '\n' || c == '\r') {
                c = ' ';
            }
            b.append(c);
        }
        return b.toString();
    }

    static String colorName(String v) {
        for (int i = 0; i < COLORS.length; i++) {
            if (COLORS[i][0].equalsIgnoreCase(v)) {
                return COLORS[i][1];
            }
        }
        return v;
    }

    /** Подпись блока в списке: отступ и человеческие слова. */
    String label(int i) {
        Block b = get(i);
        StringBuffer s = new StringBuffer();
        for (int d = 0; d < b.depth; d++) {
            s.append("  ");
        }
        String[] p = b.p;
        String t = b.type;
        if (t.equals(START)) {
            s.append("== При запуске ==");
        } else if (t.equals(FRAME)) {
            s.append("== Каждый кадр ==");
        } else if (t.equals(KEY)) {
            s.append("== При нажатии клавиши ==");
        } else if (t.equals(MAIN)) {
            s.append("== Программа ==");
        } else if (t.equals("set")) {
            s.append(p[0]).append(" = ").append(p[1]);
        } else if (t.equals("add")) {
            s.append(p[0]).append(" += ").append(p[1]);
        } else if (t.equals("if")) {
            s.append("если ").append(p[0]);
        } else if (t.equals("else")) {
            s.append("иначе");
        } else if (t.equals("repeat")) {
            s.append("повторить ").append(p[0]).append(" раз");
        } else if (t.equals("while")) {
            s.append("пока ").append(p[0]);
        } else if (t.equals("keyif")) {
            int k = 0;
            for (int j = 0; j < KEYS.length; j++) {
                if (KEYS[j].equals(p[0])) {
                    k = j;
                }
            }
            s.append("если зажата ").append(KEY_NAMES[k]);
        } else if (t.equals("clear")) {
            s.append("залить ").append(colorName(p[0]));
        } else if (t.equals("rect")) {
            s.append("прямоуг. ").append(p[0]).append(',').append(p[1]).append(' ').append(p[2]).append('x')
             .append(p[3]).append(' ').append(colorName(p[4]));
        } else if (t.equals("circle")) {
            s.append("круг ").append(p[0]).append(',').append(p[1]).append(" r").append(p[2]).append(' ')
             .append(colorName(p[3]));
        } else if (t.equals("line")) {
            s.append("линия ").append(p[0]).append(',').append(p[1]).append('-').append(p[2]).append(',')
             .append(p[3]).append(' ').append(colorName(p[4]));
        } else if (t.equals("text")) {
            s.append("текст ").append(p[2]);
        } else if (t.equals("print")) {
            s.append("печать ").append(p[0]);
        } else if (t.equals("tone")) {
            s.append("звук ").append(p[0]).append(' ').append(p[1]).append("мс");
        } else if (t.equals("wait")) {
            s.append("ждать ").append(p[0]).append(" мс");
        } else if (t.equals("stop")) {
            s.append("закончить");
        } else if (t.equals("note")) {
            s.append("// ").append(p[0]);
        } else {
            s.append(t);
        }
        return s.toString();
    }

    // ---------- текст .blk ----------

    String save() {
        StringBuffer s = new StringBuffer();
        s.append(game ? "BLOCKS GAME 1\n" : "BLOCKS TEXT 1\n");
        for (int i = 0; i < size(); i++) {
            Block b = get(i);
            s.append(b.depth).append('|').append(b.type);
            for (int j = 0; j < b.p.length; j++) {
                s.append('|').append(escape(b.p[j]));
            }
            s.append('\n');
        }
        return s.toString();
    }

    static Blocks load(String text) {
        Blocks r = new Blocks();
        int pos = 0;
        boolean first = true;
        while (pos < text.length()) {
            int nl = text.indexOf('\n', pos);
            if (nl < 0) {
                nl = text.length();
            }
            String line = text.substring(pos, nl).trim();
            pos = nl + 1;
            if (line.length() == 0) {
                continue;
            }
            if (first) {
                first = false;
                r.game = line.indexOf("GAME") >= 0;
                continue;
            }
            String[] f = split(line, '|');
            String[] p = new String[f.length - 2];
            System.arraycopy(f, 2, p, 0, p.length);
            r.list.addElement(new Block(Integer.parseInt(f[0]), f[1], p));
        }
        return r;
    }

    // ---------- правка ----------

    /** Конец поддерева блока i (индекс первого блока после него). */
    int subtreeEnd(int i) {
        int d = get(i).depth;
        int j = i + 1;
        while (j < size() && get(j).depth > d) {
            j++;
        }
        return j;
    }

    /** Добавить блок внутрь контейнера sel, последним. Возвращает индекс нового блока. */
    int insertInside(int sel, String type, String[] p) {
        Block s = get(sel);
        int at = subtreeEnd(sel);
        list.insertElementAt(new Block(s.depth + 1, type, p), at);
        return at;
    }

    /** Добавить блок после sel (после его вложенных), на том же уровне. Раздел - только внутрь. */
    int insertAfter(int sel, String type, String[] p) {
        Block s = get(sel);
        if (s.depth == 0) {
            return insertInside(sel, type, p);
        }
        int at = subtreeEnd(sel);
        list.insertElementAt(new Block(s.depth, type, p), at);
        return at;
    }

    /** Удалить блок с вложенными. Разделы (глубина 0) не удаляются. */
    boolean delete(int i) {
        if (get(i).depth == 0) {
            return false;
        }
        int end = subtreeEnd(i);
        for (int k = end - 1; k >= i; k--) {
            list.removeElementAt(k);
        }
        return true;
    }

    /** Поменять блок с соседом того же уровня (вместе с вложенными). Возвращает новый индекс. */
    int move(int i, boolean up) {
        Block b = get(i);
        if (b.depth == 0) {
            return i;
        }
        int end = subtreeEnd(i);
        if (up) {
            int j = i - 1;
            while (j >= 0 && get(j).depth > b.depth) {
                j--;
            }
            if (j < 0 || get(j).depth != b.depth) {
                return i;                               // выше - родитель, двигать некуда
            }
            moveRange(i, end, j);
            return j;
        }
        if (end >= size() || get(end).depth != b.depth) {
            return i;
        }
        int nEnd = subtreeEnd(end);
        moveRange(end, nEnd, i);                        // соседа ставим перед нами
        return i + (nEnd - end);
    }

    private void moveRange(int from, int to, int at) {
        Vector part = new Vector();
        for (int k = from; k < to; k++) {
            part.addElement(list.elementAt(k));
        }
        for (int k = to - 1; k >= from; k--) {
            list.removeElementAt(k);
        }
        for (int k = 0; k < part.size(); k++) {
            list.insertElementAt(part.elementAt(k), at + k);
        }
    }

    // ---------- перевод в Java ----------

    /** Для каждой строки Java - номер блока (или -1): чтобы показать, в каком блоке ошибка. */
    int[] lineToBlock;

    Vector vars() {
        Vector v = new Vector();
        for (int i = 0; i < size(); i++) {
            Block b = get(i);
            if ((b.type.equals("set") || b.type.equals("add")) && b.p.length > 0) {
                String n = b.p[0].trim();
                if (n.length() > 0 && !v.contains(n) && !n.equals("W") && !n.equals("H") && !n.equals("frame")
                        && !n.equals("key")) {
                    v.addElement(n);
                }
            }
        }
        return v;
    }

    private static String color(String c) {
        return c.trim().length() == 0 ? "0" : c.trim();
    }

    /** Тело одного раздела: блоки после sectionIndex с глубиной > 0. */
    private void body(StringBuffer out, Vector lineMap, int sec, String indent) {
        int end = subtreeEnd(sec);
        int[] open = new int[64];                       // глубины открытых скобок
        int top = 0;
        int loop = 0;
        for (int i = sec + 1; i < end; i++) {
            Block b = get(i);
            while (top > 0 && open[top - 1] >= b.depth) {
                top--;
                emit(out, lineMap, -1, pad(indent, top) + "}");
            }
            String ind = pad(indent, top);
            String[] p = b.p;
            String t = b.type;
            if (t.equals("set")) {
                emit(out, lineMap, i, ind + p[0].trim() + " = " + p[1] + ";");
            } else if (t.equals("add")) {
                emit(out, lineMap, i, ind + p[0].trim() + " += " + p[1] + ";");
            } else if (t.equals("if")) {
                emit(out, lineMap, i, ind + "if (" + p[0] + ") {");
                open[top++] = b.depth;
            } else if (t.equals("else")) {
                // «иначе» после «если»: снимаем только что закрытую скобку
                if (out.length() > 0 && endsWithClose(out)) {
                    removeLastLine(out, lineMap);
                    emit(out, lineMap, i, ind + "} else {");
                } else {
                    emit(out, lineMap, i, ind + "if (false) { } else {");
                }
                open[top++] = b.depth;
            } else if (t.equals("repeat")) {
                String v = "i" + (loop++);
                emit(out, lineMap, i, ind + "for (int " + v + " = 0; " + v + " < (" + p[0] + "); " + v + "++) {");
                open[top++] = b.depth;
            } else if (t.equals("while")) {
                emit(out, lineMap, i, ind + "while (" + p[0] + ") {");
                open[top++] = b.depth;
            } else if (t.equals("keyif")) {
                emit(out, lineMap, i, ind + "if ((keys & " + p[0] + "_PRESSED) != 0) {");
                open[top++] = b.depth;
            } else if (t.equals("clear")) {
                emit(out, lineMap, i, ind + "g.setColor(" + color(p[0]) + "); g.fillRect(0, 0, W, H);");
            } else if (t.equals("rect")) {
                emit(out, lineMap, i, ind + "g.setColor(" + color(p[4]) + "); g.fillRect(" + p[0] + ", " + p[1] + ", "
                        + p[2] + ", " + p[3] + ");");
            } else if (t.equals("circle")) {
                emit(out, lineMap, i, ind + "g.setColor(" + color(p[3]) + "); { int r_ = " + p[2]
                        + "; g.fillArc((" + p[0] + ") - r_, (" + p[1] + ") - r_, 2 * r_, 2 * r_, 0, 360); }");
            } else if (t.equals("line")) {
                emit(out, lineMap, i, ind + "g.setColor(" + color(p[4]) + "); g.drawLine(" + p[0] + ", " + p[1] + ", "
                        + p[2] + ", " + p[3] + ");");
            } else if (t.equals("text")) {
                emit(out, lineMap, i, ind + "g.setColor(" + color(p[3]) + "); g.drawString(\"\" + (" + p[2] + "), "
                        + p[0] + ", " + p[1] + ", Graphics.TOP | Graphics.LEFT);");
            } else if (t.equals("print")) {
                emit(out, lineMap, i, ind + "System.out.println(\"\" + (" + p[0] + "));");
            } else if (t.equals("tone")) {
                emit(out, lineMap, i, ind + "tone(" + p[0] + ", " + p[1] + ");");
            } else if (t.equals("wait")) {
                emit(out, lineMap, i, ind + "pause(" + p[0] + ");");
            } else if (t.equals("stop")) {
                emit(out, lineMap, i, ind + (game ? "running = false;" : "return;"));
            } else if (t.equals("note")) {
                emit(out, lineMap, i, ind + "// " + p[0]);
            }
        }
        while (top > 0) {
            top--;
            emit(out, lineMap, -1, pad(indent, top) + "}");
        }
    }

    private static boolean endsWithClose(StringBuffer out) {
        int n = out.length();
        int s = n - 2;
        while (s >= 0 && out.charAt(s) != '\n') {
            s--;
        }
        return out.toString().substring(s + 1, n - 1).trim().equals("}");
    }

    private static void removeLastLine(StringBuffer out, Vector lineMap) {
        int n = out.length();
        int s = n - 2;
        while (s >= 0 && out.charAt(s) != '\n') {
            s--;
        }
        out.setLength(s + 1);
        lineMap.removeElementAt(lineMap.size() - 1);
    }

    private static String pad(String indent, int top) {
        StringBuffer s = new StringBuffer(indent);
        for (int i = 0; i < top; i++) {
            s.append("    ");
        }
        return s.toString();
    }

    private static void emit(StringBuffer out, Vector lineMap, int block, String line) {
        out.append(line).append('\n');
        lineMap.addElement(new Integer(block));
    }

    private int section(String type) {
        for (int i = 0; i < size(); i++) {
            if (get(i).depth == 0 && get(i).type.equals(type)) {
                return i;
            }
        }
        return -1;
    }

    /** Текст Java для класса name. */
    String toJava(String name) {
        StringBuffer o = new StringBuffer();
        Vector map = new Vector();
        Vector v = vars();
        if (!game) {
            emit(o, map, -1, "// Сгенерировано конструктором блоков JME Javac");
            emit(o, map, -1, "public class " + name + " {");
            StringBuffer decl = new StringBuffer("    static int frame, key, W = 0, H = 0");
            for (int i = 0; i < v.size(); i++) {
                decl.append(", ").append(v.elementAt(i));
            }
            emit(o, map, -1, decl.append(";").toString());
            emit(o, map, -1, "    static java.util.Random r_ = new java.util.Random();");
            emit(o, map, -1, "    static int rnd(int a, int b) { return a + (r_.nextInt() >>> 1) % (b - a + 1); }");
            emit(o, map, -1, "    static void tone(int n, int ms) { }");
            emit(o, map, -1, "    static void pause(int ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { } }");
            emit(o, map, -1, "    public static void main(String[] args) {");
            int s = section(MAIN);
            if (s >= 0) {
                body(o, map, s, "        ");
            }
            emit(o, map, -1, "    }");
            emit(o, map, -1, "}");
        } else {
            emit(o, map, -1, "// Сгенерировано конструктором блоков JME Javac");
            emit(o, map, -1, "import javax.microedition.midlet.*;");
            emit(o, map, -1, "import javax.microedition.lcdui.*;");
            emit(o, map, -1, "import javax.microedition.lcdui.game.*;");
            emit(o, map, -1, "import javax.microedition.media.*;");
            emit(o, map, -1, "");
            emit(o, map, -1, "public class " + name + " extends MIDlet implements CommandListener {");
            emit(o, map, -1, "    Board b;");
            emit(o, map, -1, "    Command exit = new Command(\"Выход\", Command.EXIT, 1);");
            emit(o, map, -1, "    protected void startApp() {");
            emit(o, map, -1, "        if (b == null) { b = new Board(this); b.addCommand(exit); b.setCommandListener(this);"
                    + " new Thread(b).start(); }");
            emit(o, map, -1, "        Display.getDisplay(this).setCurrent(b);");
            emit(o, map, -1, "    }");
            emit(o, map, -1, "    protected void pauseApp() { }");
            emit(o, map, -1, "    protected void destroyApp(boolean u) { b.running = false; }");
            emit(o, map, -1, "    public void commandAction(Command c, Displayable d) { destroyApp(true); notifyDestroyed(); }");
            emit(o, map, -1, "}");
            emit(o, map, -1, "");
            emit(o, map, -1, "class Board extends GameCanvas implements Runnable {");
            emit(o, map, -1, "    " + name + " m;");
            emit(o, map, -1, "    volatile boolean running = true;");
            emit(o, map, -1, "    Graphics g;");
            StringBuffer decl = new StringBuffer("    int W, H, frame, key, keys");
            for (int i = 0; i < v.size(); i++) {
                decl.append(", ").append(v.elementAt(i));
            }
            emit(o, map, -1, decl.append(";").toString());
            emit(o, map, -1, "    java.util.Random r_ = new java.util.Random();");
            emit(o, map, -1, "    Board(" + name + " m) { super(false); this.m = m; }");
            emit(o, map, -1, "    int rnd(int a, int b) { return a + (r_.nextInt() >>> 1) % (b - a + 1); }");
            emit(o, map, -1, "    void tone(int n, int ms) { try { Manager.playTone(n, ms, 80); } catch (Exception e) { } }");
            emit(o, map, -1, "    void pause(int ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { } }");
            emit(o, map, -1, "    public void run() {");
            emit(o, map, -1, "        g = getGraphics();");
            emit(o, map, -1, "        W = getWidth();");
            emit(o, map, -1, "        H = getHeight();");
            emit(o, map, -1, "        start();");
            emit(o, map, -1, "        while (running) {");
            emit(o, map, -1, "            long t = System.currentTimeMillis();");
            emit(o, map, -1, "            keys = getKeyStates();");
            emit(o, map, -1, "            frame();");
            emit(o, map, -1, "            flushGraphics();");
            emit(o, map, -1, "            frame++;");
            emit(o, map, -1, "            long d = 40 - (System.currentTimeMillis() - t);");
            emit(o, map, -1, "            if (d > 0) pause((int) d);");
            emit(o, map, -1, "        }");
            emit(o, map, -1, "        m.notifyDestroyed();");
            emit(o, map, -1, "    }");
            emit(o, map, -1, "    protected void keyPressed(int k) { key = k; onKey(); }");
            String[] secs = {START, FRAME, KEY};
            String[] meth = {"start", "frame", "onKey"};
            for (int k = 0; k < 3; k++) {
                emit(o, map, -1, "    void " + meth[k] + "() {");
                int s = section(secs[k]);
                if (s >= 0) {
                    body(o, map, s, "        ");
                }
                emit(o, map, -1, "    }");
            }
            emit(o, map, -1, "}");
        }
        lineToBlock = new int[map.size()];
        for (int i = 0; i < lineToBlock.length; i++) {
            lineToBlock[i] = ((Integer) map.elementAt(i)).intValue();
        }
        return o.toString();
    }
}
