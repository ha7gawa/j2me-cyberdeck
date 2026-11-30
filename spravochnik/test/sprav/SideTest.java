package sprav;

/**
 * Проверка демонстраций сторонних каналов на ПК. Часы - «тики» по 100 мкс
 * через System.nanoTime, чтобы масштаб был близок к миллисекундам телефона.
 */
public class SideTest {
    static int ok = 0;
    static int bad = 0;

    static void check(String what, boolean cond) {
        if (cond) {
            ok++;
        } else {
            bad++;
        }
        System.out.println((cond ? "OK   " : "FAIL ") + what);
    }

    public static void main(String[] a) {
        SideChannel.clock = new SideChannel.Clock() {
            long now() {
                return System.nanoTime() / 100000;
            }
        };
        java.util.Random rnd = new java.util.Random(1);
        // 1. лестница и «квадрат и умножение» дают тот же результат, что BigNat.pow
        byte[] nb = Tools.unhex(AsymVectors.RSA_N);
        int limbs = nb.length / 4;
        BigNat.Mod m = new BigNat.Mod(BigNat.fromBytes(nb, limbs));
        int[] base = BigNat.fromBytes(Tools.unhex(AsymVectors.DH_A), limbs);
        boolean same = true;
        for (int k = 0; k < 30; k++) {
            byte[] exp = new byte[1 + rnd.nextInt(20)];
            rnd.nextBytes(exp);
            if (k == 0) {
                exp = new byte[3];          // ноль
            }
            int[] ref = m.pow(base, exp);
            int[] x = SideChannel.powTraced(m, base, exp, 1 + rnd.nextInt(3), new long[exp.length * 8]);
            int[] y = SideChannel.powLadder(m, base, exp, 1 + rnd.nextInt(3), new long[exp.length * 8]);
            same &= BigNat.cmp(ref, x, limbs) == 0 && BigNat.cmp(ref, y, limbs) == 0;
        }
        check("powTraced и powLadder = BigNat.pow (30 показателей)", same);
        // проверка BigNat.pow против известной подписи: s^e mod n = m (публичный тестовый ключ)
        byte[] sig = Tools.unhex(AsymVectors.RSA_SIG);
        int[] s = BigNat.fromBytes(sig, limbs);
        int[] v1 = m.pow(s, Tools.unhex(AsymVectors.RSA_E));
        int[] v2 = SideChannel.powLadder(m, s, Tools.unhex(AsymVectors.RSA_E), 1, null);
        check("лестница проверяет подпись RSA так же, как pow", BigNat.cmp(v1, v2, limbs) == 0);
        // cswap
        int[] p = {1, 2, 3};
        int[] q = {4, 5, 6};
        SideChannel.cswap(p, q, 0);
        boolean c0 = p[0] == 1 && q[2] == 6;
        SideChannel.cswap(p, q, 1);
        check("cswap", c0 && p[0] == 4 && p[2] == 6 && q[0] == 1 && q[2] == 3);
        // bitsFromTrace на синтетической трассе
        long[] dur = {14, 7, 7, 14, 15, 6, 7, 13};
        byte[] bits = SideChannel.bitsFromTrace(dur, 8);
        check("порог трассы: 10011001", (bits[0] & 0xFF) == 0x99);
        // 2. атака на PIN
        long g = SideChannel.granularity();
        int work = Math.max(1, SideChannel.burnPerTick() / 2);
        long gap = Math.max(10, 4 * g);
        int reps = (int) (2 * gap);
        int naiveWins = 0;
        int constHits = 0;
        int runs = 5;
        for (int r = 0; r < runs; r++) {
            byte[] pin = new byte[6];
            for (int i = 0; i < 6; i++) {
                pin[i] = (byte) rnd.nextInt(10);
            }
            byte[] got = SideChannel.attackPin(pin, work, reps, 5, true, null);
            if (SideChannel.matches(pin, got) == 6) {
                naiveWins++;
            }
            byte[] got2 = SideChannel.attackPin(pin, work, reps, 5, false, null);
            constHits += SideChannel.matches(pin, got2);
        }
        System.out.println("     шаг " + g + ", work " + work + ", reps " + reps
                + "; ранний выход: " + naiveWins + "/" + runs + " PIN целиком; постоянное время: "
                + constHits + " цифр из " + (6 * runs));
        check("ранний выход: PIN найден почти во всех прогонах (ПК шумит)", naiveWins >= runs - 1);
        check("постоянное время: не больше трети цифр", constHits <= 2 * runs);
        // 3. трасса показателя
        byte[] exp = new byte[16];
        rnd.nextBytes(exp);
        exp[0] |= (byte) 0x80;
        int[] t = new int[limbs];
        long t0 = SideChannel.clock.now();
        for (int i = 0; i < 20; i++) {
            m.mul(base, base, t);
        }
        long t20 = Math.max(1, SideChannel.clock.now() - t0);
        int er = (int) Math.min(200, Math.max(1, (4 * g * 20 + t20 - 1) / t20));
        int[][] res = new int[1][];
        long[] d1 = SideChannel.trace(m, base, exp, er, 3, false, res);
        int k1 = SideChannel.sameBits(exp, SideChannel.bitsFromTrace(d1, 128), 128);
        long[] d2 = SideChannel.trace(m, base, exp, er, 3, true, res);
        int k2 = SideChannel.sameBits(exp, SideChannel.bitsFromTrace(d2, 128), 128);
        System.out.println("     повтор " + er + "; квадрат-умножение: " + k1 + "/128, лестница: " + k2 + "/128");
        check("квадрат и умножение: не меньше 120 из 128 бит", k1 >= 120);
        check("лестница: не больше 100 бит", k2 <= 100);
        System.out.println(bad == 0 ? "ALL SIDE OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
