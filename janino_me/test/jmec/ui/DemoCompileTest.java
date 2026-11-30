package jmec.ui;

import jmec.JmeCompiler;

/** Пример «с графикой» должен компилироваться портом без ошибок. */
public class DemoCompileTest {
    public static void main(String[] args) throws Exception {
        JmeCompiler.Output[] out = new JmeCompiler().compileProject(
                new String[] {"Demo.java"}, new String[] {Templates.canvasDemo("Demo")});
        for (int i = 0; i < out.length; i++) {
            System.out.println(out[i].className + " " + out[i].bytes.length + " B");
        }
        System.out.println("DEMO COMPILES: " + out.length + " classes");
        out = new JmeCompiler().compileProject(
                new String[] {"Hello.java"}, new String[] {Templates.midlet("Hello")});
        System.out.println("HELLO COMPILES: " + out.length + " classes");
    }
}
