package jmec.ui;

/** «Самопроверка» JME Javac на ПК: те же проверки без экрана. */
public class JavacSelfTestPc {
    public static void main(String[] a) throws Exception {
        SelfTest t = new SelfTest("PC", "test", null, null);
        JavacSelfTests.add(t);
        String r = t.runHeadless();
        System.out.println(r);
        if (!r.contains("ALL OK")) {
            System.exit(1);
        }
    }
}
