package games.luchina;

/** Разработка: добивание Звонаря. */
public class Dev6 {
    public static void main(String[] a) {
        Sim s = SelfCheck.boss(0);
        Actor bb = s.bossActor();
        System.out.println("boss " + s.boss + " bb " + (bb == null ? "null" : bb.x + "," + bb.z + " st " + bb.state));
        bb.hp = 1;
        s.pl.x = bb.x;
        s.pl.z = bb.z - 300;
        s.pl.hd = 0;
        s.noAi = true;
        s.step(Sim.K_ATK, Sim.K_ATK);
        for (int i = 0; i < 20; i++) {
            s.step(0, 0);
            System.out.println(i + " pl " + s.pl.state + " t " + s.pl.t + " " + s.pl.x + "," + s.pl.z + " hd " + s.pl.hd
                + " | boss " + bb.state + " hp " + bb.hp + " " + bb.x + "," + bb.z + " prompt " + s.prompt + " lock "
                + s.lock);
        }
    }
}
