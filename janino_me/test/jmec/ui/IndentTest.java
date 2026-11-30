package jmec.ui;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

import jmec.JmeCompiler;

/** Построчная правка: отступ сам по скобкам, как если бы строки набирали на телефоне по одной. */
public class IndentTest {
    static int ok, bad;

    static void check(String w, boolean c) {
        if (c) ok++; else bad++;
        System.out.println((c ? "OK   " : "FAIL ") + w);
    }

    /** Набрать строки по одной: каждая вставляется после предыдущей (клавиша 0 / «Ещё строка ниже»). */
    static String type(String start, int after, String... typed) {
        String text = start;
        int at = after;
        for (String t : typed) {
            text = new CodeText(text).edit(at + 1, at + 1, new String[] {t});
            at++;
        }
        return text;
    }

    static void same(String name, String got, String want) {
        boolean c = got.equals(want);
        check(name, c);
        if (!c) {
            System.out.println("---- получилось:\n" + got + "\n---- ожидалось:\n" + want + "\n----");
        }
    }

    public static void main(String[] a) throws Exception {
        // 1. класс, метод, if с телом - без единого пробела при наборе
        same("метод и if: отступы по скобкам",
            type("class A {", 0, "int f(int x) {", "if (x > 0) {", "x++;", "}", "return x;", "}", "}"),
            "class A {\n    int f(int x) {\n        if (x > 0) {\n            x++;\n        }\n        return x;\n    }\n}");
        // 2. продолжение длинного выражения: +2 шага
        same("перенос выражения: +2 шага, после ; - обратно",
            type("class A {\n    void f() {\n    }\n}", 1, "int s = a +", "b + c;", "g();"),
            "class A {\n    void f() {\n        int s = a +\n                b + c;\n        g();\n    }\n}");
        // 3. if без фигурной скобки: +1 шаг одной строке
        same("if без скобки: следующая строка на шаг глубже",
            type("class A {\n    void f() {\n    }\n}", 1, "if (x)", "y();", "z();"),
            "class A {\n    void f() {\n        if (x)\n            y();\n        z();\n    }\n}");
        // 4. switch / case
        same("switch: case на шаг глубже, тело case - ещё на шаг",
            type("class A {\n    void f() {\n    }\n}", 1, "switch (k) {", "case 1:", "a();", "break;", "default:", "b();", "}"),
            "class A {\n    void f() {\n        switch (k) {\n            case 1:\n                a();\n                break;\n"
            + "            default:\n                b();\n        }\n    }\n}");
        // 5. ручной отступ: строка с пробелом в начале остаётся как набрана
        same("ручной отступ сохраняется",
            type("class A {\n}", 0, "  int x;"),
            "class A {\n  int x;\n}");
        // 6. несколько строк одним вводом
        same("две строки одним вводом - каждой свой отступ",
            new CodeText("class A {\n    void f() {\n    }\n}").edit(2, 2, new String[] {"a();", "if (b) {"}),
            "class A {\n    void f() {\n        a();\n        if (b) {\n    }\n}");
        // 7. замена строки и удаление
        CodeText t = new CodeText("class A {\n    void f() {\n        a();\n    }\n}");
        same("замена строки, начатой с пробела: ручной отступ", t.edit(2, 3, new String[] {"   b();"}),
            "class A {\n    void f() {\n   b();\n    }\n}");
        same("замена строки без пробела", t.edit(2, 3, new String[] {"b();"}),
            "class A {\n    void f() {\n        b();\n    }\n}");
        same("удаление строки", t.edit(2, 3, new String[0]), "class A {\n    void f() {\n    }\n}");
        same("вставка в самое начало", t.edit(0, 0, new String[] {"import x.Y;"}),
            "import x.Y;\nclass A {\n    void f() {\n        a();\n    }\n}");
        // 8. закрывающая скобка с ; и массивы
        same("массив: {, элементы, };",
            type("class A {\n}", 0, "int[] k = {", "1, 2,", "3", "};"),
            "class A {\n    int[] k = {\n        1, 2,\n        3\n    };\n}");
        // 9. комментарий в конце строки не мешает
        same("комментарий // в конце строки не считается её концом",
            type("class A {\n}", 0, "int x = 1; // счёт {", "int y;"),
            "class A {\n    int x = 1; // счёт {\n    int y;\n}");

        // шаг отступа берётся из файла: в файле с двумя пробелами новая строка тоже с двумя
        same("файл с отступом 2: новая строка с шагом 2",
            type("class A {\n  void f() {\n  }\n}", 1, "if (x) {", "y();", "}"),
            "class A {\n  void f() {\n    if (x) {\n      y();\n    }\n  }\n}");
        // 10. «Выровнять отступы» на всех примерах: сколько строк меняется, компилируется ли
        File[] ex = new File(a[0]).listFiles((d, n) -> n.endsWith(".java"));
        java.util.Arrays.sort(ex);
        int totalLines = 0, totalChanged = 0, compiled = 0;
        StringBuilder diffs = new StringBuilder();
        for (File f : ex) {
            String src = new String(Files.readAllBytes(f.toPath()), "UTF-8").replace("\r", "");
            CodeText c = new CodeText(src);
            String re = c.reindent();
            String[] x = src.split("\n", -1), y = re.split("\n", -1);
            int changed = 0;
            for (int i = 0; i < x.length; i++) {
                if (!x[i].equals(y[i])) {
                    if (changed < 2) diffs.append(f.getName()).append(':').append(i + 1).append("\n  было: ")
                        .append(x[i]).append("\n  стало: ").append(y[i]).append('\n');
                    changed++;
                }
            }
            totalLines += x.length;
            totalChanged += changed;
            String name = f.getName().replace(".java", "");
            try {
                new JmeCompiler().compileProject(new String[] {f.getName()}, new String[] {re});
                compiled++;
            } catch (Exception e) {
                System.out.println("  не компилируется после выравнивания: " + name + " " + e);
            }
            check("выровнять " + f.getName() + ": строк не трогает текст (только пробелы)",
                re.replace(" ", "").equals(src.replace(" ", "")));
            check("повторное выравнивание ничего не меняет: " + f.getName(), new CodeText(re).reindent().equals(re));
        }
        System.out.println("примеры: " + ex.length + " файлов, строк " + totalLines + ", выравнивание изменило "
            + totalChanged + "; компилируются после выравнивания: " + compiled + "/" + ex.length);
        System.out.println(diffs);
        check("все примеры компилируются после выравнивания", compiled == ex.length);
        System.out.println(bad == 0 ? "ALL INDENT OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
