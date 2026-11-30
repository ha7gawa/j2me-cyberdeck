package jmec.ui;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.PrintStream;
import java.util.Arrays;
import java.util.Vector;

import jmec.JmeCompiler;
import jmevm.Vm;

/**
 * Полная проверка всех примеров в examples/:
 *  1) каждый .blk проходит load -> save без изменений;
 *  2) каждый параметр .blk разбирается фишками Expr.parse + Expr.check == null (без T9!);
 *  3) каждый .blk переводится в Java и компилируется JmeCompiler без ошибок;
 *  4) каждый TEXT .blk и новые .java (AlgSort, AlgGraph, RleDemo, RaceDemo)
 *     выполняются в JME VM с непустым выводом.
 */
public class AllExamplesTest {

    static String readUtf8(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    static void checkBlockExprs(String name, Blocks b) {
        for (int i = 0; i < b.size(); i++) {
            Blocks.Block bl = b.get(i);
            String t = bl.type;
            if (bl.depth == 0 || t.equals("note") || t.equals("else") || t.equals("stop")) {
                continue;
            }
            if (t.equals("keyif")) {
                boolean ok = false;
                for (int k = 0; k < Blocks.KEYS.length; k++) {
                    if (Blocks.KEYS[k].equals(bl.p[0])) {
                        ok = true;
                    }
                }
                if (!ok) {
                    throw new RuntimeException(name + " block #" + i + " bad keyif: " + bl.p[0]);
                }
                continue;
            }
            int start = 0;
            if (t.equals("set") || t.equals("add")) {
                String nerr = Expr.checkName(bl.p[0]);
                if (nerr != null) {
                    throw new RuntimeException(name + " block #" + i + " bad var '" + bl.p[0] + "': " + nerr);
                }
                start = 1;
            }
            for (int j = start; j < bl.p.length; j++) {
                Vector toks = Expr.parse(bl.p[j]);
                if (toks == null) {
                    throw new RuntimeException(name + " block #" + i + " (" + t + ") not chip-editable: " + bl.p[j]);
                }
                String err = Expr.check(toks);
                if (err != null) {
                    throw new RuntimeException(name + " block #" + i + " (" + t + ") Expr.check fail '" + bl.p[j] + "': " + err);
                }
            }
        }
    }

    static String runInVm(JmeCompiler.Output[] out, String mainClass) throws Throwable {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        Vm vm = new Vm(new PrintStream(bo, true, "UTF-8"));
        for (int i = 0; i < out.length; i++) {
            vm.addClass(out[i].className, out[i].bytes);
        }
        vm.runMain(mainClass);
        return new String(bo.toByteArray(), "UTF-8");
    }

    public static void main(String[] args) throws Throwable {
        File dir = new File("examples");
        File[] files = dir.listFiles();
        Arrays.sort(files);
        JmeCompiler comp = new JmeCompiler();

        int blkCount = 0;
        int blkTextRun = 0;
        int blkGameCompiled = 0;

        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (!f.getName().endsWith(".blk")) {
                continue;
            }
            blkCount++;
            String name = f.getName().substring(0, f.getName().length() - 4);
            String raw = readUtf8(f);
            Blocks b = Blocks.load(raw);
            String saved = b.save();
            if (!saved.equals(raw)) {
                throw new RuntimeException(name + ".blk round-trip mismatch!\n--- RAW ---\n" + raw + "\n--- SAVED ---\n" + saved);
            }
            checkBlockExprs(name, b);
            String javaSrc = b.toJava(name);
            JmeCompiler.Output[] out = comp.compileProject(new String[] {name + ".java"}, new String[] {javaSrc});
            if (!b.game) {
                String printed = runInVm(out, name);
                if (printed.trim().length() == 0) {
                    throw new RuntimeException(name + " produced empty output");
                }
                blkTextRun++;
                System.out.println("=== " + name + " (TEXT, " + b.size() + " blocks) ===");
                System.out.print(printed);
            } else {
                blkGameCompiled++;
                System.out.println("=== " + name + " (GAME, " + b.size() + " blocks, " + out.length + " classes compiled) ===");
            }
        }

        String[] newJava = {"AlgSort", "StructDemo", "AlgGraph", "RleDemo", "HuffDemo", "XorNet", "RaceDemo", "MeshDht"};
        for (int i = 0; i < newJava.length; i++) {
            String name = newJava[i];
            String src = readUtf8(new File(dir, name + ".java"));
            JmeCompiler.Output[] out = comp.compileProject(new String[] {name + ".java"}, new String[] {src});
            String printed = runInVm(out, name);
            if (printed.trim().length() == 0) {
                throw new RuntimeException(name + " produced empty output");
            }
            System.out.println("=== " + name + ".java (" + out.length + " classes) ===");
            System.out.print(printed);
        }
        // MIDlet-примеры компилируем (без запуска UI на ПК)
        String[] midletJava = {"MazeView", "MeshSim"};
        for (int i = 0; i < midletJava.length; i++) {
            String name = midletJava[i];
            String src = readUtf8(new File(dir, name + ".java"));
            JmeCompiler.Output[] out = comp.compileProject(new String[] {name + ".java"}, new String[] {src});
            System.out.println("=== " + name + ".java (MIDlet, " + out.length + " classes compiled) ===");
        }

        System.out.println("ALL EXAMPLES OK: blk=" + blkCount + " (text_run=" + blkTextRun
                + ", game_compiled=" + blkGameCompiled + "), java_run=" + newJava.length);
    }
}
