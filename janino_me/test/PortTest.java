import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;

import jmec.JmeCompiler;

/**
 * Проверка порта на ПК: компилируем исходник портом Janino (с заглушками
 * CLDC/MIDP), грузим класс в обычную JVM, вызываем и сверяем результат.
 * Аргумент: каталог, куда сохранить .class для преверификации.
 */
public class PortTest {

    static final String SRC =
        "public class Calc {\n"
      + "  static int rotl(int v, int n) { return (v << n) | (v >>> (32 - n)); }\n"
      + "  public static int qr() {\n"
      + "    int a = 0x11111111, b = 0x01020304, c = 0x9b8d6f43, d = 0x01234567;\n"
      + "    a += b; d ^= a; d = rotl(d, 16);\n"
      + "    c += d; b ^= c; b = rotl(b, 12);\n"
      + "    a += b; d ^= a; d = rotl(d, 8);\n"
      + "    c += d; b ^= c; b = rotl(b, 7);\n"
      + "    return a ^ b ^ c ^ d;\n"
      + "  }\n"
      + "  public static String text() {\n"
      + "    StringBuffer sb = new StringBuffer();\n"
      + "    for (int i = 0; i < 5; i++) { sb.append(i * i).append(','); }\n"
      + "    String s = \"Привет, \" + sb.toString();\n"
      + "    switch (s.length()) { case 19: s += \"!\"; break; default: s += \"?\"; }\n"
      + "    return s;\n"
      + "  }\n"
      + "  public static long fact(int n) { return n <= 1 ? 1L : n * fact(n - 1); }\n"
      + "  public static int arrays() {\n"
      + "    int[][] m = new int[4][4]; int sum = 0;\n"
      + "    for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) m[i][j] = i * 4 + j;\n"
      + "    for (int i = 0; i < 4; i++) sum += m[i][3 - i];\n"
      + "    try { int[] z = new int[1]; z[2] = 1; } catch (ArrayIndexOutOfBoundsException e) { sum += 1000; }\n"
      + "    return sum;\n"
      + "  }\n"
      + "  interface Shape { int area(); }\n"
      + "  static class Sq implements Shape { int s; Sq(int s) { this.s = s; } public int area() { return s * s; } }\n"
      + "  public static int poly() {\n"
      + "    Shape[] sh = { new Sq(3), new Shape() { public int area() { return 7; } } };\n"
      + "    int t = 0; for (int i = 0; i < sh.length; i++) t += sh[i].area(); return t;\n"
      + "  }\n"
      + "}\n";

    static final String MIDLET =
        "import javax.microedition.midlet.*;\n"
      + "import javax.microedition.lcdui.*;\n"
      + "public class Hello extends MIDlet implements CommandListener {\n"
      + "  private Form f = new Form(\"Hello\");\n"
      + "  private Command exit = new Command(\"Выход\", Command.EXIT, 1);\n"
      + "  protected void startApp() {\n"
      + "    f.append(\"Собрано на телефоне\");\n"
      + "    f.addCommand(exit); f.setCommandListener(this);\n"
      + "    Display.getDisplay(this).setCurrent(f);\n"
      + "  }\n"
      + "  protected void pauseApp() {}\n"
      + "  protected void destroyApp(boolean u) {}\n"
      + "  public void commandAction(Command c, Displayable d) {\n"
      + "    if (c == exit) { destroyApp(true); notifyDestroyed(); }\n"
      + "  }\n"
      + "}\n";

    // Эталон: те же функции, скомпилированные обычным javac.
    static int rotl(int v, int n) { return (v << n) | (v >>> (32 - n)); }

    static int qrRef() {
        int a = 0x11111111, b = 0x01020304, c = 0x9b8d6f43, d = 0x01234567;
        a += b; d ^= a; d = rotl(d, 16);
        c += d; b ^= c; b = rotl(b, 12);
        a += b; d ^= a; d = rotl(d, 8);
        c += d; b ^= c; b = rotl(b, 7);
        return a ^ b ^ c ^ d;
    }

    static boolean failed;

    static void eq(String what, Object got, Object want) {
        boolean ok = got.equals(want);
        if (!ok) failed = true;
        System.out.println((ok ? "OK   " : "FAIL ") + what + " = " + got + (ok ? "" : " (want " + want + ")"));
    }

    public static void main(String[] args) throws Exception {
        File outDir = new File(args[0]);
        outDir.mkdirs();
        JmeCompiler jc = new JmeCompiler();
        long t0 = System.currentTimeMillis();
        final JmeCompiler.Output[] calc = jc.compile("Calc.java", SRC);
        JmeCompiler.Output[] hello = jc.compile("Hello.java", MIDLET);
        System.out.println("compiled " + (calc.length + hello.length) + " classes in "
                + (System.currentTimeMillis() - t0) + " ms");
        JmeCompiler.Output[][] all = { calc, hello };
        for (int k = 0; k < all.length; k++) {
            for (int i = 0; i < all[k].length; i++) {
                File f = new File(outDir, all[k][i].className.replace('.', '/') + ".class");
                f.getParentFile().mkdirs();
                FileOutputStream fo = new FileOutputStream(f);
                fo.write(all[k][i].bytes);
                fo.close();
                System.out.println("  " + all[k][i].className + " " + all[k][i].bytes.length + " bytes");
            }
        }
        ClassLoader cl = new ClassLoader(PortTest.class.getClassLoader()) {
            protected Class findClass(String name) throws ClassNotFoundException {
                for (int i = 0; i < calc.length; i++) {
                    if (calc[i].className.equals(name)) {
                        return defineClass(name, calc[i].bytes, 0, calc[i].bytes.length);
                    }
                }
                throw new ClassNotFoundException(name);
            }
        };
        Class c = cl.loadClass("Calc");
        eq("qr (ChaCha quarter round mix)", c.getMethod("qr").invoke(null), Integer.valueOf(qrRef()));
        eq("text", c.getMethod("text").invoke(null), "Привет, 0,1,4,9,16,!");
        eq("fact(20)", c.getMethod("fact", int.class).invoke(null, 20), Long.valueOf(2432902008176640000L));
        eq("arrays", c.getMethod("arrays").invoke(null), Integer.valueOf(3 + 6 + 9 + 12 + 1000));
        eq("poly", c.getMethod("poly").invoke(null), Integer.valueOf(9 + 7));
        System.out.println(failed ? "SOME FAILED" : "ALL PORT CHECKS OK");
    }
}
