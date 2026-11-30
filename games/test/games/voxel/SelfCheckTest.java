package games.voxel;

/**
 * Значения самопроверки (их же ждёт games.GameSelfTests на телефоне): печатает и сверяет.
 * Если генератор или рисование меняются намеренно - обновить строки здесь и в GameSelfTests.
 */
public class SelfCheckTest {
    static final String FINGERPRINT = "e6566b78/55296";
    static final String EDIT = "23,10,25 9f929403/55296 a3772810/558";
    static final String RENDER = "c7310bc/18432 808bc707/18432 5cb81071/18432 30aa125e/18432";
    static final String QUEST = "8/719 957b0ac1/32 911e1d0b/55296 7cb305d8/624";
    static final String LIFE = "656e97dc/55296 aab9414f/13824 fd46df0/18432";

    public static void main(String[] a) {
        String f = SelfCheck.fingerprint(), e = SelfCheck.edit(), r = SelfCheck.render();
        String q = SelfCheck.quest(), l = SelfCheck.life();
        System.out.println("VOXEL = \"" + f + "\"");
        System.out.println("VOXEL_EDIT = \"" + e + "\"");
        System.out.println("VOXEL_3D = \"" + r + "\"");
        System.out.println("VOXEL_QUEST = \"" + q + "\"");
        System.out.println("VOXEL_LIFE = \"" + l + "\"");
        System.out.println("скорость (ПК, с JIT): " + SelfCheck.speed(20));
        Check.t("отпечаток острова", f.equals(FINGERPRINT));
        Check.t("правка лучом: яма и постройка", e.equals(EDIT) && e.indexOf('-') < 0 && e.indexOf('+') < 0);
        Check.t("кадры 3D", r.equals(RENDER));
        Check.t("«Поход» по сценарию пройден до конца (шаг 8)", q.equals(QUEST) && q.startsWith("8/"));
        Check.t("живой мир и ночь с лампами", l.equals(LIFE));
        Check.t("второй прогон - те же значения", SelfCheck.fingerprint().equals(f) && SelfCheck.edit().equals(e)
                && SelfCheck.render().equals(r) && SelfCheck.quest().equals(q) && SelfCheck.life().equals(l));
        Check.done("SelfCheckTest");
    }
}
