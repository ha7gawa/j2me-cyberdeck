package jmec.ui;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Vector;

import jmec.JmeCompiler;
import jmec.ProjectBuilder;
import jmevm.Utf8Out;
import jmevm.Vm;

/**
 * Самопроверка JME Javac на телефоне. Эталоны вывода получены настоящей Java на ПК
 * (javac + java), а не нашим компилятором - поэтому проверка честная.
 */
final class JavacSelfTests {

    private JavacSelfTests() {
    }

    /** Программа на всё понемногу: арифметика int/long, деление с минусом, сдвиги, строки, массивы, исключения. */
    static final String PROGRAM = "public class T {\n"
            + "    public static void main(String[] args) {\n"
            + "        int s = 0;\n"
            + "        for (int i = 1; i <= 100; i++) s += i * i;\n"
            + "        System.out.println(\"сумма квадратов \" + s);\n"
            + "        long f = 1;\n"
            + "        for (int i = 1; i <= 20; i++) f *= i;\n"
            + "        System.out.println(\"20! = \" + f);\n"
            + "        StringBuffer b = new StringBuffer();\n"
            + "        for (int i = 0; i < 5; i++) b.append((char) (0x410 + i));\n"
            + "        System.out.println(b.toString() + \" \" + (17 % 5) + \" \" + (-17 / 5) + \" \" + (-17 % 5) + \" \""
            + " + (1 << 31) + \" \" + (-8 >>> 28));\n"
            + "        int[] a = {5, 3, 9, 1, 7};\n"
            + "        for (int i = 0; i < a.length; i++) for (int j = i + 1; j < a.length; j++)"
            + " if (a[j] < a[i]) { int t = a[i]; a[i] = a[j]; a[j] = t; }\n"
            + "        String r = \"\";\n"
            + "        for (int i = 0; i < a.length; i++) r += a[i] + (i < a.length - 1 ? \",\" : \"\");\n"
            + "        System.out.println(\"сортировка \" + r);\n"
            + "        int h = 0;\n"
            + "        String w = \"Nokia 3109\";\n"
            + "        for (int i = 0; i < w.length(); i++) h = 31 * h + w.charAt(i);\n"
            + "        System.out.println(\"hash \" + h + \" \" + w.hashCode() + \" \" + Integer.toHexString(h));\n"
            + "        try { int[] x = new int[2]; x[3] = 1; } catch (ArrayIndexOutOfBoundsException e)"
            + " { System.out.println(\"поймано исключение\"); }\n"
            + "        java.util.Vector v = new java.util.Vector();\n"
            + "        for (int i = 0; i < 3; i++) v.addElement(new Integer(i * 10));\n"
            + "        System.out.println(\"vector \" + v.size() + \" \" + v.elementAt(2) + \" \" + Integer.MAX_VALUE"
            + " + \" \" + Long.MIN_VALUE);\n"
            + "    }\n"
            + "}\n";

    /** Вывод PROGRAM у настоящей Java (JDK 11 на ПК). */
    static final String PROGRAM_OUT = "сумма квадратов 338350\n"
            + "20! = 2432902008176640000\n"
            + "АБВГД 2 -3 -2 -2147483648 15\n"
            + "сортировка 1,3,5,7,9\n"
            + "hash 2096732421 2096732421 7cf99905\n"
            + "поймано исключение\n"
            + "vector 3 20 2147483647 -9223372036854775808\n";

    /** Вывод примера «Блоки: квадраты чисел» у настоящей Java. */
    static final String BLKTEXT_OUT = "Квадраты чисел:\n1 * 1 = 1\n  нечётное\n2 * 2 = 4\n  чётное\n3 * 3 = 9\n"
            + "  нечётное\n4 * 4 = 16\n  чётное\n5 * 5 = 25\n  нечётное\nсумма нечётных + 300: 309\n";

    /** Скомпилировать (наш Janino) и выполнить (наша JME VM), вернуть вывод. */
    static String compileRun(String cls, String src, long[] times) throws Throwable {
        long t0 = System.currentTimeMillis();
        JmeCompiler.Output[] out = new JmeCompiler().compileProject(new String[] {cls + ".java"}, new String[] {src});
        long t1 = System.currentTimeMillis();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        Vm vm = new Vm(new Utf8Out(bo));
        for (int i = 0; i < out.length; i++) {
            vm.addClass(out[i].className, out[i].bytes);
        }
        vm.runMain(cls);
        vm.out.flush();
        times[0] = t1 - t0;
        times[1] = System.currentTimeMillis() - t1;
        return new String(bo.toByteArray(), "UTF-8");
    }

    static String resource(String path) throws Exception {
        InputStream in = JavacSelfTests.class.getResourceAsStream(path);
        SelfTest.check("нет ресурса " + path, in != null);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[512];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    static void add(SelfTest t) {
        t.add("Компиляция и запуск (сверка с настоящей Java)", new SelfTest.Case() {
            public String run() throws Exception {
                long[] tm = new long[2];
                String got;
                try {
                    got = compileRun("T", PROGRAM, tm);
                } catch (Throwable e) {
                    throw new Exception(ProjectBuilder.describe(e));
                }
                SelfTest.eq("вывод", got, PROGRAM_OUT);
                return "компиляция " + tm[0] + " мс, выполнение " + tm[1] + " мс";
            }
        });
        t.add("Блоки -> Java -> запуск (пример «квадраты чисел»)", new SelfTest.Case() {
            public String run() throws Exception {
                Blocks b = Blocks.load(resource("/examples/BlkText.blk"));
                long[] tm = new long[2];
                String got;
                try {
                    got = compileRun("BlkText", b.toJava("BlkText"), tm);
                } catch (Throwable e) {
                    throw new Exception(ProjectBuilder.describe(e));
                }
                SelfTest.eq("вывод", got, BLKTEXT_OUT);
                return "компиляция " + tm[0] + " мс";
            }
        });
        t.add("Ошибка компиляции -> строка и подсказка", new SelfTest.Case() {
            public String run() throws Exception {
                try {
                    new JmeCompiler().compileProject(new String[] {"A.java"},
                            new String[] {"class A {\n  void f() {\n    int x = 1\n    int y = 2;\n  }\n}"});
                } catch (Throwable e) {
                    String d = ProjectBuilder.describe(e);
                    SelfTest.check("нет номера строки: " + d, d.indexOf("Line 4") >= 0);
                    String hint = ErrorHints.explain(d.substring(d.indexOf(": ", d.indexOf("Line ")) + 2));
                    SelfTest.check("подсказка: " + hint, hint.startsWith("нет «;»"));
                    return hint;
                }
                throw new SelfTest.Fail("ошибка не найдена");
            }
        });
        t.add("Фишки: разбор, склейка, проверка", new SelfTest.Case() {
            public String run() throws Exception {
                Vector v = Expr.parse("x<6||x>W-6");
                SelfTest.check("не разобралось", v != null);
                SelfTest.eq("склейка", Expr.join(v), "x < 6 || x > W - 6");
                SelfTest.check("верное признано ошибкой", Expr.check(v) == null);
                SelfTest.eq("ошибка", Expr.check(Expr.parse("x < (W -")), "после «-» нужно\nчисло или имя\nне закрыта «(»");
                SelfTest.eq("имя", Expr.checkName("счёт"), "имя - только латиница");
                return null;
            }
        });
        t.add("Отступы по скобкам", new SelfTest.Case() {
            public String run() throws Exception {
                String text = "class A {";
                String[] typed = {"int f(int x) {", "if (x > 0) {", "x++;", "}", "return x;", "}", "}"};
                for (int i = 0; i < typed.length; i++) {
                    text = new CodeText(text).edit(i + 1, i + 1, new String[] {typed[i]});
                }
                SelfTest.eq("текст", text, "class A {\n    int f(int x) {\n        if (x > 0) {\n            x++;\n"
                        + "        }\n        return x;\n    }\n}");
                return null;
            }
        });
        t.add("Правка кусками: метод целиком", new SelfTest.Case() {
            public String run() throws Exception {
                CodeText c = new CodeText(resource("/examples/Snake.java"));
                int draw = c.find("void draw(", 0);
                SelfTest.check("нет метода draw", draw >= 0);
                int[] r = c.fragment(draw + 5, 4400);
                SelfTest.check("кусок не с начала метода", r[0] <= draw && r[0] >= draw - 3);
                SelfTest.check("кусок не до конца метода", c.lines[r[1] - 1].trim().equals("}"));
                SelfTest.check("вставка без изменений портит файл",
                        c.replace(r[0], r[1], c.join(r[0], r[1])).equals(c.join(0, c.size())));
                return "строки " + (r[0] + 1) + "-" + r[1] + " из " + c.size();
            }
        });
        t.add("Скорость: просмотр кода (курсор вниз, как было / с кэшем)", new SelfTest.Case() {
            public String run() throws Exception {
                CodeView v = new CodeView(null, new CodeView.Host() {
                    public void codeBack(CodeView x) {
                    }

                    public void codeEdit(CodeView x, int from, int to) {
                    }

                    public void codeChanged(CodeView x, String text) {
                    }

                    public void codeRun(CodeView x) {
                    }
                }, "Snake.java", resource("/examples/Snake.java"), true);
                javax.microedition.lcdui.Image img = javax.microedition.lcdui.Image.createImage(128, 160);
                javax.microedition.lcdui.Graphics g = img.getGraphics();
                long[] ms = new long[3];
                for (int pass = 0; pass < 3; pass++) {
                    v.cacheOff = pass == 0;
                    v.goTo(0);
                    v.paint(g);
                    long t0 = System.currentTimeMillis();
                    for (int i = 0; i < 20; i++) {
                        v.keyPressed(-2);       // джойстик вниз
                        v.paint(g);
                    }
                    ms[pass] = (System.currentTimeMillis() - t0) / 20;
                }
                v.cacheOff = false;
                long th = System.currentTimeMillis();
                for (int i = 0; i < 10; i++) {
                    v.keyPressed(-4);           // джойстик вправо: сдвиг вбок
                    v.paint(g);
                }
                long side = (System.currentTimeMillis() - th) / 10;
                return "как было " + ms[0] + " мс, с кэшем: первый проход " + ms[1] + " мс, повторно " + ms[2]
                        + " мс, вбок " + side
                        + " мс на шаг (строк нарисовано текстом " + v.masksMade + ")";
            }
        });
    }
}
