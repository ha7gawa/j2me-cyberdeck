package games.blocks;

/** Самопроверка скорости (та же, что в меню самопроверок на телефоне): drawString в кадре - ноль. */
public class SpeedTest {
    public static void main(String[] a) {
        String s = SelfCheck.speed(40);
        System.out.println("скорость на ПК: " + s);
        Check.t("в кадре игры и крафта нет drawString", s.indexOf("drawString/кадр 0.0 и 0.0") >= 0);
        String f = SelfCheck.fingerprint();
        System.out.println("отпечаток мира: " + f);
        Check.t("отпечаток мира - CRC/16384", f.endsWith("/16384"));
        Check.done("SpeedTest");
    }
}
