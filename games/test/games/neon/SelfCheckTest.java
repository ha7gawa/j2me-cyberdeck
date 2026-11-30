package games.neon;

/**
 * Самопроверка для телефона: отпечатки печатаются (эталоны для games.GameSelfTests) и должны
 * повторяться; кадры 3D не зависят от шрифта (слова вывесок - свой узор). Плюс строка скорости.
 */
public class SelfCheckTest {
    public static void main(String[] a) {
        String r1 = SelfCheck.race(), r2 = SelfCheck.race();
        String v1 = SelfCheck.view3d(), v2 = SelfCheck.view3d();
        String c1 = SelfCheck.career(), c2 = SelfCheck.career();
        System.out.println("NEON=" + r1);
        System.out.println("NEON_3D=" + v1);
        System.out.println("NEON_CAREER=" + c1);
        T.check("физика и соперники: отпечаток повторяется", r1.equals(r2));
        T.check("кадры 3D: отпечаток повторяется", v1.equals(v2));
        T.check("карьера и тюнинг: отпечаток повторяется, запись читается обратно", c1.equals(c2));
        T.check("скорость: строка есть", SelfCheck.speed(5).indexOf("мс/кадр") > 0, SelfCheck.speed(20));
        T.done("SelfCheckTest");
    }
}
