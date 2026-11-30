package jmec.ui;

import java.io.FileOutputStream;

/** Конструктор блоков: примеры программ, сохранение/загрузка, перевод в Java, правка дерева. */
public class BlocksTest {
    static int ok, bad;

    static void check(String w, boolean c) {
        if (c) ok++; else bad++;
        System.out.println((c ? "OK   " : "FAIL ") + w);
    }

    static String[] p(String... a) {
        return a;
    }

    static int sec(Blocks b, String type) {
        for (int i = 0; i < b.size(); i++) {
            if (b.get(i).type.equals(type)) return i;
        }
        return -1;
    }

    /** Мяч, отскакивающий от стен, со звуком. */
    static Blocks ball() {
        Blocks b = Blocks.newGame();
        int st = sec(b, Blocks.START);
        b.insertInside(st, "set", p("x", "W / 2"));
        b.insertInside(st, "set", p("y", "H / 2"));
        b.insertInside(st, "set", p("dx", "3"));
        b.insertInside(st, "set", p("dy", "2"));
        int fr = sec(b, Blocks.FRAME);
        b.insertInside(fr, "clear", p("0x203040"));
        b.insertInside(fr, "add", p("x", "dx"));
        b.insertInside(fr, "add", p("y", "dy"));
        int c1 = b.insertInside(fr, "if", p("x < 6 || x > W - 6"));
        b.insertInside(c1, "set", p("dx", "-dx"));
        b.insertInside(c1, "tone", p("72", "30"));
        int c2 = b.insertInside(sec(b, Blocks.FRAME), "if", p("y < 6 || y > H - 6"));
        b.insertInside(c2, "set", p("dy", "-dy"));
        b.insertInside(sec(b, Blocks.FRAME), "circle", p("x", "y", "6", "0xFFD000"));
        b.insertInside(sec(b, Blocks.FRAME), "text", p("2", "2", "\"кадр \" + frame", "0xFFFFFF"));
        return b;
    }

    /** Квадрат, который двигается стрелками; 5 меняет цвет. */
    static Blocks control() {
        Blocks b = Blocks.newGame();
        int st = sec(b, Blocks.START);
        b.insertInside(st, "set", p("x", "W / 2"));
        b.insertInside(st, "set", p("y", "H / 2"));
        b.insertInside(st, "set", p("c", "0x00C000"));
        b.insertInside(sec(b, Blocks.FRAME), "clear", p("0x000000"));
        String[] keys = {"LEFT", "RIGHT", "UP", "DOWN"};
        String[][] acts = {{"x", "-3"}, {"x", "3"}, {"y", "-3"}, {"y", "3"}};
        for (int k = 0; k < 4; k++) {
            int ki = b.insertInside(sec(b, Blocks.FRAME), "keyif", p(keys[k]));
            b.insertInside(ki, "add", p(acts[k][0], acts[k][1]));
        }
        b.insertInside(sec(b, Blocks.FRAME), "rect", p("x - 8", "y - 8", "16", "16", "c"));
        int iff = b.insertInside(sec(b, Blocks.KEY), "if", p("key == Canvas.KEY_NUM5"));
        b.insertInside(iff, "set", p("c", "rnd(0, 0xFFFFFF)"));
        return b;
    }

    /** Текстовая программа: таблица квадратов, «если/иначе», «повторить». */
    static Blocks text() {
        Blocks b = Blocks.newText();
        int m = sec(b, Blocks.MAIN);
        b.insertInside(m, "print", p("\"Квадраты чисел:\""));
        b.insertInside(m, "set", p("n", "1"));
        int w = b.insertInside(m, "while", p("n <= 5"));
        b.insertInside(w, "print", p("n + \" * \" + n + \" = \" + n * n"));
        int iff = b.insertInside(w, "if", p("n % 2 == 0"));
        b.insertInside(iff, "print", p("\"  чётное\""));
        int el = b.insertAfter(iff, "else", new String[0]);
        b.insertInside(el, "print", p("\"  нечётное\""));
        b.insertInside(el, "add", p("s", "n"));
        b.insertInside(w, "add", p("n", "1"));
        int r = b.insertInside(m, "repeat", p("3"));
        b.insertInside(r, "add", p("s", "100"));
        b.insertInside(m, "print", p("\"сумма нечётных + 300: \" + s"));
        return b;
    }

    public static void main(String[] a) throws Exception {
        String dir = a[0];
        Blocks[] progs = {ball(), control(), text()};
        String[] names = {"BlkBall", "BlkMove", "BlkText"};
        for (int k = 0; k < progs.length; k++) {
            Blocks b = progs[k];
            String saved = b.save();
            Blocks back = Blocks.load(saved);
            check(names[k] + ": сохранение и загрузка дают то же", back.save().equals(saved) && back.game == b.game);
            String java = b.toJava(names[k]);
            check(names[k] + ": карта строк Java -> блоки", b.lineToBlock.length == java.split("\n", -1).length - 1);
            FileOutputStream fb = new FileOutputStream(dir + "/" + names[k] + ".blk");
            fb.write(saved.getBytes("UTF-8"));
            fb.close();
            FileOutputStream f = new FileOutputStream(dir + "/" + names[k] + ".java");
            f.write(java.getBytes("UTF-8"));
            f.close();
            System.out.println("---- " + names[k] + " блоки:");
            for (int i = 0; i < b.size(); i++) {
                System.out.println(b.label(i));
            }
        }
        // правка дерева
        Blocks t = text();
        int whileIdx = -1;
        for (int i = 0; i < t.size(); i++) {
            if (t.get(i).type.equals("while")) whileIdx = i;
        }
        int n0 = t.size();
        int end = t.subtreeEnd(whileIdx);
        int moved = t.move(whileIdx, true);
        check("перемещение вверх вместе с вложенными", moved < whileIdx && t.get(moved).type.equals("while")
                && t.subtreeEnd(moved) - moved == end - whileIdx);
        check("удаление цикла с вложенными", t.delete(moved) && t.size() == n0 - (end - whileIdx));
        check("раздел не удаляется", !t.delete(0));
        // экранирование | и \\ в параметрах
        Blocks e = Blocks.newText();
        e.insertInside(0, "print", p("\"a|b\\\\c\""));
        check("экранирование | и \\\\", Blocks.load(e.save()).get(1).p[0].equals("\"a|b\\\\c\""));
        System.out.println(bad == 0 ? "ALL BLOCKS OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
