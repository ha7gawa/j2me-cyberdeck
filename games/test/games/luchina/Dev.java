package games.luchina;

/** Разработка: кадры сцен в PNG и отпечатки (запуск руками, не тест). */
public class Dev {
    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[0] : "png";
        for (int k = 0; k < 3; k++) {
            Sim s = SelfCheck.scene(k);
            Rend r = new Rend(s.w);
            long t0 = System.nanoTime();
            r.render(s);
            long t1 = System.nanoTime();
            System.out.println("scene " + k + ": " + (t1 - t0) / 1000 + " us, polys " + r.polys + " px " + r.pixels
                + " cells " + r.cells + " items " + r.items + " pl " + s.pl.x + "," + s.pl.z + " cam " + s.camX + ","
                + s.camY + "," + s.camZ + " yaw " + s.camYaw);
            T.save(T.image(r.fb), dir, "dev_scene" + k);
        }
        long t0 = System.currentTimeMillis();
        System.out.println("combat " + SelfCheck.combat() + " " + (System.currentTimeMillis() - t0) + " ms");
        t0 = System.currentTimeMillis();
        System.out.println("world " + SelfCheck.world() + " " + (System.currentTimeMillis() - t0) + " ms");
        Sim w = SelfCheck.lastWorld;
        System.out.println("world: lit " + w.litMask + " gates " + w.w.gateOpen[0] + w.w.gateOpen[1] + " drop " + w.dropOn
            + " sparks " + w.sparks + " deaths " + w.deaths + " lv " + w.lv[0] + "," + w.lv[2] + " pl " + w.pl.x + ","
            + w.pl.z);
        for (int i = 0; i < SelfCheck.milestones.length; i++) {
            System.out.print(SelfCheck.milestones[i] + " ");
        }
        System.out.println();
        System.out.println("render " + SelfCheck.render());
        System.out.println("speed " + SelfCheck.speed(50));
    }
}
