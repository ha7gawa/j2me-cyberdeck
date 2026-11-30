package games.voxel;

/**
 * Целочисленная тригонометрия: синус 16.16 из таблицы, 1024 единицы на оборот.
 * Таблица считается рекуррентно в long без float - одинакова на любой машине
 * (от неё зависят отпечатки кадров в самопроверке). Способ взят из «Цеха».
 */
final class Mth {
    static final int ANG = 1024;
    private static final int[] SIN = table();

    private Mth() {
    }

    private static int[] table() {
        int[] t = new int[ANG];
        long k = 2147443222L;   // round(2 * cos(2пи/1024) * 2^30)
        int q = ANG / 4;
        long[] s = new long[q + 1];
        s[1] = 6588356L;        // round(sin(2пи/1024) * 2^30)
        for (int i = 2; i <= q; i++) {
            s[i] = ((k * s[i - 1]) >> 30) - s[i - 2];
        }
        for (int i = 0; i <= q; i++) {
            int v = i == q ? 65536 : (int) ((s[i] + (1 << 13)) >> 14);
            t[i] = v;
            t[ANG / 2 - i] = v;
        }
        for (int i = 1; i < ANG / 2; i++) {
            t[ANG / 2 + i] = -t[i];
        }
        return t;
    }

    static int sin(int a) {
        return SIN[a & (ANG - 1)];
    }

    static int cos(int a) {
        return SIN[(a + ANG / 4) & (ANG - 1)];
    }

    /** Целый квадратный корень (n >= 0). */
    static int sqrt(int n) {
        if (n <= 0) {
            return 0;
        }
        int r = 0;
        int bit = 1 << 30;
        while (bit > n) {
            bit >>= 2;
        }
        while (bit != 0) {
            if (n >= r + bit) {
                n -= r + bit;
                r = (r >> 1) + bit;
            } else {
                r >>= 1;
            }
            bit >>= 2;
        }
        return r;
    }
}
