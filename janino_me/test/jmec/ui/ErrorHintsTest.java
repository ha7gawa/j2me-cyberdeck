package jmec.ui;

/** Типичные ошибки новичка: компилятор -> русская подсказка (не должна остаться английской). */
public class ErrorHintsTest {
    public static void main(String[] a) throws Exception {
        String[][] cases = {
            {"int x = 1\n    int y = 2;", "нет «;»"},
            {"y = 3;", "неизвестное имя"},
            {"int x = \"a\";", "нельзя положить String в int"},
            {"String s = 5;", "нельзя положить int в String"},
            {"foo();", "нет метода foo"},
            {"int x = 3; if (x = 2) { }", "= вместо =="},
            {"Math.abs(\"q\");", "не принимает такие аргументы"},
            {"int x; x++; int x = 2;", "уже объявлена"},
            {"System.out.println(\"a);", "не закрыта кавычка"},
            {"for (int i = 0; i < 3; i++ { }", "нужна «)»"},
            {"return 5;", "ничего не возвращает"},
            {"Object o = new Strin();", "неизвестный тип Strin"},
            {"int x = 5 / ;", "пропущено число или имя"},
        };
        int ok = 0, bad = 0;
        for (String[] c : cases) {
            String src = "class A {\n  void f() {\n    " + c[0] + "\n  }\n}";
            String hint;
            try {
                new jmec.JmeCompiler().compileProject(new String[] {"A.java"}, new String[] {src});
                hint = "(скомпилировалось)";
            } catch (Throwable e) {
                String d = jmec.ProjectBuilder.describe(e);
                int colon = d.indexOf(": ", d.indexOf("Line "));
                hint = ErrorHints.explain(colon >= 0 ? d.substring(colon + 2) : d);
            }
            boolean good = hint.indexOf(c[1]) >= 0;
            if (good) ok++; else bad++;
            System.out.println((good ? "OK   " : "FAIL ") + c[0].replace("\n", " ") + "  ->  " + hint);
        }
        System.out.println(bad == 0 ? "ALL HINTS OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
