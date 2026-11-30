package jmec.ui;

import java.nio.file.Files;
import java.nio.file.Paths;

import jmec.JmeCompiler;

/** Правка кусками: метод под курсором целиком, лимит поля ввода, замена без потерь, поиск. */
public class CodeTextTest {
    static int ok, bad;

    static void check(String w, boolean c) {
        if (c) ok++; else bad++;
        System.out.println((c ? "OK   " : "FAIL ") + w);
    }

    static int lineOf(CodeText t, String what) {
        for (int i = 0; i < t.size(); i++) if (t.lines[i].indexOf(what) >= 0) return i;
        throw new RuntimeException("нет строки " + what);
    }

    public static void main(String[] a) throws Exception {
        String dir = a[0];
        String[] files = {"Snake", "AEAD", "Streebog", "Lesson2"};
        int limit = 4400;                       // как у телефона: поле 5000 минус запас
        for (int f = 0; f < files.length; f++) {
            String src = new String(Files.readAllBytes(Paths.get(dir, files[f] + ".java")), "UTF-8");
            CodeText t = new CodeText(src);
            check(files[f] + ": строки склеиваются обратно байт в байт", t.join(0, t.size()).equals(src.replace("\r", "")));
            check(files[f] + ": скобки сходятся (глубина в конце 0)", t.depth[t.size()] == 0);
            int maxFrag = 0;
            boolean allRoundTrip = true;
            for (int i = 0; i < t.size(); i++) {
                int[] r = t.fragment(i, limit);
                maxFrag = Math.max(maxFrag, t.chars(r[0], r[1]));
                if (!(r[0] <= i && i < r[1])) allRoundTrip = false;
                if (!t.replace(r[0], r[1], t.join(r[0], r[1])).equals(t.join(0, t.size()))) allRoundTrip = false;
            }
            check(files[f] + ": кусок для любой строки содержит её, вставка без изменений = тот же файл", allRoundTrip);
            check(files[f] + ": самый большой кусок " + maxFrag + " <= " + limit, maxFrag <= limit);
        }

        String src = new String(Files.readAllBytes(Paths.get(dir, "Snake.java")), "UTF-8").replace("\r", "");
        CodeText t = new CodeText(src);
        // метод draw целиком: от заголовка до закрывающей скобки
        int d = lineOf(t, "void draw(Graphics g)");
        int inside = d + 5;
        int[] r = t.fragment(inside, 4400);
        String piece = t.join(r[0], r[1]);
        System.out.println("---- кусок для строки " + (inside + 1) + ": строки " + (r[0] + 1) + "-" + r[1]);
        System.out.println(piece);
        System.out.println("----");
        check("кусок начинается с метода draw (или комментария над ним)", r[0] <= d && r[0] >= d - 3);
        check("кусок кончается закрывающей скобкой метода", t.lines[r[1] - 1].trim().equals("}")
                && t.depth[r[1]] == 1);
        check("в куске только draw", piece.indexOf("void saveBest") < 0 && piece.indexOf("public void run") < 0);
        // правка куска: добавить строку в начало тела draw
        int brace = piece.indexOf('{');
        String edited = piece.substring(0, brace + 1) + "\n        int unused = 42;" + piece.substring(brace + 1);
        String after = t.replace(r[0], r[1], edited);
        check("правка куска: файл длиннее ровно на вставку", after.length() == src.length() + "\n        int unused = 42;".length());
        check("правка куска: остальное не тронуто", after.startsWith(t.join(0, r[0])) && after.endsWith(t.join(r[1], t.size())));
        JmeCompiler.Output[] out = new JmeCompiler().compileProject(new String[] {"Snake.java"}, new String[] {after});
        check("после правки куска Snake компилируется (" + out.length + " классов)", out.length >= 3);
        // маленький лимит: окно строк вокруг курсора
        int[] w = t.fragment(inside, 300);
        check("лимит 300: окно " + (w[0] + 1) + "-" + w[1] + " (" + t.chars(w[0], w[1]) + " симв.) вокруг строки",
                w[0] <= inside && inside < w[1] && t.chars(w[0], w[1]) <= 300);
        // поле: одна строка
        int field = lineOf(t, "int best;") >= 0 ? lineOf(t, "int best;") : 0;
        int[] fr = t.fragment(field, 4400);
        check("поле класса - кусок из своей строки", fr[0] <= field && field < fr[1] && fr[1] - fr[0] <= 4);
        // поиск
        int fi = t.find("SAVEBEST", 0);
        check("поиск без учёта регистра: saveBest на строке " + (fi + 1), fi >= 0 && t.lines[fi].indexOf("saveBest") >= 0);
        check("поиск по кругу возвращается к началу", t.find("class Snake", t.size() - 1) == lineOf(t, "class Snake"));
        check("нет такого - -1", t.find("нет такого текста", 0) == -1);
        // пустой файл
        CodeText e = new CodeText("");
        int[] er = e.fragment(0, 4400);
        check("пустой файл: кусок 0-1", er[0] == 0 && er[1] == 1 && e.replace(0, 1, "class A {}").equals("class A {}"));
        // комментарий /* ... */ со скобками не сбивает глубину
        CodeText c = new CodeText("class A {\n/* { { */\n  void f() {\n    String s = \"}\";\n  }\n}");
        check("скобки в комментарии и строке не считаются", c.depth[2] == 1 && c.depth[4] == 2 && c.depth[6] == 0);
        System.out.println(bad == 0 ? "ALL CODETEXT OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
