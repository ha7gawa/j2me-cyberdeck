import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;

import jmec.JmeCompiler;
import jmevm.Vm;

/**
 * Скорость JME VM относительно «родной» Java на том же коде (examples/Bench.java).
 * Запускать с -Xint: так ПК исполняет код без JIT, примерно как телефон.
 */
public class SpeedTest {
    static int work(int n) {
        int h = 0;
        int[] a = new int[64];
        for (int i = 0; i < n; i++) {
            h = h * 31 + i;
            h ^= h >>> 7;
            a[i & 63] += h;
        }
        for (int i = 0; i < 64; i++) {
            h += a[i];
        }
        return h;
    }

    public static void main(String[] args) throws Throwable {
        String src = new String(java.nio.file.Files.readAllBytes(new File("examples/Bench.java").toPath()), "UTF-8");
        JmeCompiler.Output[] out = new JmeCompiler().compileProject(new String[] {"Bench.java"}, new String[] {src});
        Vm vm = new Vm(new PrintStream(new ByteArrayOutputStream()));
        for (int i = 0; i < out.length; i++) {
            vm.addClass(out[i].className, out[i].bytes);
        }
        int n = Integer.parseInt(args[0]);
        vm.runStatic("Bench", "work", "(I)I", new Object[] {new Integer(1000)});   // разогрев, загрузка
        long best = Long.MAX_VALUE;
        long bestN = Long.MAX_VALUE;
        int rv = 0;
        int rn = 0;
        for (int k = 0; k < 3; k++) {
            long t0 = System.nanoTime();
            rv = ((Integer) vm.runStatic("Bench", "work", "(I)I", new Object[] {new Integer(n)})).intValue();
            best = Math.min(best, System.nanoTime() - t0);
            t0 = System.nanoTime();
            rn = work(n);
            bestN = Math.min(bestN, System.nanoTime() - t0);
        }
        System.out.println("VM " + best / 1000000 + " ms, native " + bestN / 1000000 + " ms, ratio "
                + (best / Math.max(1, bestN)) + "x, results " + (rv == rn ? "equal" : "DIFFERENT"));
    }
}
