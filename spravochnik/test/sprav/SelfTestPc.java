package sprav;

/** Те же проверки, что «Самопроверка» на телефоне, но на ПК: ожидаемые ответы верны и код их даёт. */
public class SelfTestPc {
    public static void main(String[] a) throws Exception {
        SelfTest t = new SelfTest("PC", "test", null, null);
        SelfTests.addCrypto(t);
        SelfTests.addBook(t, Book.load());
        String r = t.runHeadless();
        System.out.println(r);
        if (!r.contains("ALL OK")) {
            System.exit(1);
        }
    }
}
