package games;

/** Отпечатки игр на ПК: печатает их (для эталонов) и прогоняет самопроверку. */
public class GameSelfTestPc {
    public static void main(String[] a) throws Exception {
        System.out.println("FACTORY=" + games.factory.SelfCheck.fingerprint());
        System.out.println("BLOCKS=" + games.blocks.SelfCheck.fingerprint());
        System.out.println("ROGUE=" + games.rogue.SelfCheck.fingerprint());
        System.out.println("RPG=" + games.rpg.SelfCheck.fingerprint());
        SelfTest t = new SelfTest("PC", "test", null, null);
        GameSelfTests.add(t);
        System.out.println(t.runHeadless());
    }
}
