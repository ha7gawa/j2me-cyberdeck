import java.io.File;
import java.io.FileOutputStream;
import java.net.URL;
import java.net.URLClassLoader;

import jmec.JmeCompiler;
import jmec.ProjectBuilder;

/**
 * Проверка сборщика проектов на ПК: проект из нескольких файлов,
 * классы ссылаются друг на друга, на выходе jar в памяти.
 * Аргумент: каталог для jar-файлов.
 */
public class BuildTest {
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        dir.mkdirs();
        JmeCompiler jc = new JmeCompiler();

        // 1. Проект без MIDlet: проверяем, что код из jar работает.
        String[] n1 = {"Calc2.java", "Helper.java", "util/Mathx.java"};
        String[] s1 = {
            "public class Calc2 {\n"
          + "  public static String run() {\n"
          + "    return Helper.twice(\"ok\") + \":\" + util.Mathx.sq(12);\n"
          + "  }\n"
          + "}\n",
            "public class Helper {\n"
          + "  static String twice(String s) { return s + s; }\n"
          + "}\n",
            "package util;\n"
          + "public class Mathx {\n"
          + "  public static int sq(int x) { return x * x; }\n"
          + "}\n"};
        ProjectBuilder.Result r1 = ProjectBuilder.build(jc, "Calc2", n1, s1);
        if (r1.error != null) {
            System.out.println("FAIL build Calc2: " + r1.error);
            System.exit(1);
        }
        System.out.print(r1.log);
        File j1 = new File(dir, "Calc2.jar");
        write(j1, r1.jar);
        URLClassLoader cl = new URLClassLoader(new URL[] {j1.toURI().toURL()}, null);
        Object res = cl.loadClass("Calc2").getMethod("run").invoke(null);
        System.out.println(("okok:144".equals(res) ? "OK   " : "FAIL ") + "Calc2.run() = " + res);

        // 2. MIDlet из двух файлов: jar для проверки ProGuard.
        String[] n2 = {"Hello.java", "Texts.java"};
        String[] s2 = {
            "import javax.microedition.midlet.*;\n"
          + "import javax.microedition.lcdui.*;\n"
          + "public class Hello extends MIDlet implements CommandListener {\n"
          + "  Form f = new Form(\"Hello\");\n"
          + "  protected void startApp() {\n"
          + "    f.append(Texts.greet(3));\n"
          + "    f.addCommand(new Command(\"Выход\", Command.EXIT, 1));\n"
          + "    f.setCommandListener(this);\n"
          + "    Display.getDisplay(this).setCurrent(f);\n"
          + "  }\n"
          + "  protected void pauseApp() {}\n"
          + "  protected void destroyApp(boolean u) {}\n"
          + "  public void commandAction(Command c, Displayable d) { notifyDestroyed(); }\n"
          + "}\n",
            "class Texts {\n"
          + "  static String greet(int n) {\n"
          + "    StringBuffer sb = new StringBuffer();\n"
          + "    for (int i = 0; i < n; i++) sb.append(\"Привет! \");\n"
          + "    return sb.toString();\n"
          + "  }\n"
          + "}\n"};
        ProjectBuilder.Result r2 = ProjectBuilder.build(jc, "Hello", n2, s2);
        if (r2.error != null) {
            System.out.println("FAIL build Hello: " + r2.error);
            System.exit(1);
        }
        System.out.print(r2.log);
        write(new File(dir, "Hello.jar"), r2.jar);

        // 3. Ошибка компиляции должна прийти текстом с номером строки.
        ProjectBuilder.Result r3 = ProjectBuilder.build(jc, "Bad",
                new String[] {"Bad.java"}, new String[] {"public class Bad {\n  int x = ;\n}\n"});
        System.out.println((r3.error != null && r3.error.indexOf("Line 2") >= 0 ? "OK   " : "FAIL ")
                + "error text: " + r3.error);
        System.out.println("jar sizes: Calc2 " + r1.jar.length + ", Hello " + r2.jar.length);
    }

    static void write(File f, byte[] b) throws Exception {
        FileOutputStream o = new FileOutputStream(f);
        o.write(b);
        o.close();
    }
}
