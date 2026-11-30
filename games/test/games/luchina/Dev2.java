package games.luchina;

/** Разработка: где застревает маршрут мира. */
public class Dev2 {
    public static void main(String[] a) throws Exception {
        SelfCheck.world();
        Sim w = SelfCheck.lastWorld;
        int[] r = SelfCheck.ROUTE;
        int prev = 0;
        for (int k = 0; k < r.length / 3; k++) {
            int t = SelfCheck.milestones[k];
            System.out.println(k + " op " + r[k * 3] + " -> (" + r[k * 3 + 1] / 2.0 + "," + r[k * 3 + 2] / 2.0 + ") at tick "
                + t + " (+" + (t - prev) + ")" + (SelfCheck.posX[k] / 256.0) + "," + (SelfCheck.posZ[k] / 256.0) + " y "
                + SelfCheck.posY[k] / 256.0);
            prev = t;
        }
        System.out.println("lit " + w.litMask + " gates " + w.w.gateOpen[0] + w.w.gateOpen[1] + " drop " + w.dropOn
            + " sparks " + w.sparks);
    }
}
