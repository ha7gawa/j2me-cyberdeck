package carlab;

/**
 * Целочисленная математика 16.16 для АвтоЛаб (0 float, 0 new в горячем цикле).
 * Угол: 32-битный int, где 2^32 = полный оборот (переполнение само заворачивает угол).
 */
public final class Mth {
    public static final int ONE = 65536;
    public static final int[] SIN = buildSin();

    private Mth() {
    }

    private static int[] buildSin() {
        int n = 1024;
        int[] t = new int[n + 1];
        long k = 2147443222L; // round(2 * cos(2*pi/1024) * 2^30)
        int q = n / 4;
        long[] s = new long[q + 1];
        s[1] = 6588356L;      // round(sin(2*pi/1024) * 2^30)
        for (int i = 2; i <= q; i++) {
            s[i] = ((k * s[i - 1]) >> 30) - s[i - 2];
        }
        for (int i = 0; i <= q; i++) {
            int v = i == q ? ONE : (int) ((s[i] + (1 << 13)) >> 14);
            t[i] = v;
            t[n / 2 - i] = v;
        }
        for (int i = 1; i < n / 2; i++) {
            t[n / 2 + i] = -t[i];
        }
        t[n] = t[0];
        return t;
    }

    public static int sin(int a) {
        int i = a >>> 22;
        int f = (a >>> 6) & 0xFFFF;
        int s0 = SIN[i];
        return s0 + (((SIN[i + 1] - s0) * f) >> 16);
    }

    public static int cos(int a) {
        return sin(a + 0x40000000);
    }

    public static int mul(int a, int b) {
        return (int) (((long) a * b) >> 16);
    }

    public static int div(int a, int b) {
        if (b == 0) {
            return a >= 0 ? Integer.MAX_VALUE : Integer.MIN_VALUE;
        }
        return (int) (((long) a << 16) / b);
    }

    public static int abs(int a) {
        return a < 0 ? -a : a;
    }

    public static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** Быстрое приближение длины вектора без корня (ошибка <= 3.5%). */
    public static int lenFast(int x, int y) {
        int ax = x < 0 ? -x : x;
        int ay = y < 0 ? -y : y;
        return ax > ay ? ax + ((ay * 27) >> 6) : ay + ((ax * 27) >> 6);
    }

    public static long isqrt(long v) {
        if (v <= 0) {
            return 0;
        }
        long x = v;
        long y = (x + 1) >> 1;
        if (v > 3) {
            int b = 0;
            for (long t = v; t > 0; t >>= 2) {
                b++;
            }
            x = 1L << b;
            y = (x + v / x) >> 1;
        }
        while (y < x) {
            x = y;
            y = (x + v / x) >> 1;
        }
        return x;
    }
}
