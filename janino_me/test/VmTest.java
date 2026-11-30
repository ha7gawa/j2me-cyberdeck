import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLClassLoader;

import jmec.JmeCompiler;
import jmevm.Vm;

/**
 * Сравнение JME VM с настоящей Java: одна программа, два запуска.
 * Аргументы: файл .java, каталог с классами того же файла от javac.
 */
public class VmTest {
    public static void main(String[] args) throws Throwable {
        File src = new File(args[0]);
        String cls = src.getName().replace(".java", "");
        byte[] raw = new byte[(int) src.length()];
        FileInputStream fi = new FileInputStream(src);
        int off = 0;
        while (off < raw.length) {
            off += fi.read(raw, off, raw.length - off);
        }
        fi.close();
        String text = new String(raw, "UTF-8");

        // 1. настоящая Java (классы от javac)
        ByteArrayOutputStream nat = new ByteArrayOutputStream();
        PrintStream old = System.out;
        System.setOut(new PrintStream(nat, true, "UTF-8"));
        try {
            URLClassLoader cl = new URLClassLoader(new URL[] {new File(args[1]).toURI().toURL()}, null);
            cl.loadClass(cls).getMethod("main", String[].class).invoke(null, (Object) new String[0]);
        } finally {
            System.setOut(old);
        }

        // 2. наш компилятор + наша машина
        long t0 = System.currentTimeMillis();
        JmeCompiler.Output[] out = new JmeCompiler().compileProject(new String[] {src.getName()}, new String[] {text});
        long t1 = System.currentTimeMillis();
        ByteArrayOutputStream vmo = new ByteArrayOutputStream();
        Vm vm = new Vm(new PrintStream(vmo, true, "UTF-8"));
        for (int i = 0; i < out.length; i++) {
            vm.addClass(out[i].className, out[i].bytes);
        }
        Throwable err = null;
        try {
            vm.runMain(cls);
        } catch (Throwable t) {
            err = t;
        }
        long t2 = System.currentTimeMillis();
        vm.out.flush();

        String[] a = nat.toString("UTF-8").split("\n");
        String[] b = vmo.toString("UTF-8").split("\n");
        int same = 0;
        int firstDiff = -1;
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            String x = i < a.length ? a[i] : "<нет>";
            String y = i < b.length ? b[i] : "<нет>";
            if (x.equals(y)) {
                same++;
            } else if (firstDiff < 0) {
                firstDiff = i;
            }
        }
        System.out.println("компиляция " + (t1 - t0) + " мс, выполнение в VM " + (t2 - t1) + " мс");
        System.out.println("строк: java " + a.length + ", vm " + b.length + ", совпало " + same);
        if (firstDiff >= 0) {
            for (int i = firstDiff; i < Math.min(firstDiff + 6, Math.max(a.length, b.length)); i++) {
                System.out.println("  #" + i + " java: " + (i < a.length ? a[i] : "<нет>"));
                System.out.println("  #" + i + " vm:   " + (i < b.length ? b[i] : "<нет>"));
            }
        }
        if (err != null) {
            System.out.println("ОШИБКА в VM: " + err);
            err.printStackTrace(System.out);
        }
        System.out.println(firstDiff < 0 && err == null ? "VM OUTPUT IDENTICAL" : "VM MISMATCH");
    }
}
