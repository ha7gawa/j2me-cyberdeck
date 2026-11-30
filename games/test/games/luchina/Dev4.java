package games.luchina;

/** Разработка: тяжёлый удар против удара врага - по шагам. */
public class Dev4 {
    public static void main(String[] a) {
        Sim s = CombatTest.lone();
        Actor e = CombatTest.foe(s, Defs.ASH, 250);
        T.press(s, Sim.K_HEAVY);
        T.walk(s, 0, 16);
        s.startAtk(e, Defs.A_CUT2);
        e.wind = 1;
        for (int i = 0; i < 6; i++) {
            s.step(0, 0);
            System.out.println("step " + i + " pl st " + s.pl.state + " t " + s.pl.t + " hp " + s.pl.hp + " x " + s.pl.x
                + " | e st " + e.state + " t " + e.t + " hp " + e.hp + " x " + e.x + " hd " + e.hd + " stop " + s.stop
                + " hitBy " + s.pl.hitBy + " eswing " + e.swing);
        }
    }
}
