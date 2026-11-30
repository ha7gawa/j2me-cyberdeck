package games.luchina;

/**
 * Целая арифметика «Лучины». Углы - 16 бит на оборот (65536 = 360 градусов), курс 0 смотрит на +z
 * (север), рост угла - поворот направо (к +x): вперёд по курсу a - (sin a, cos a).
 * Ни одного float: бой и мир на телефоне и на ПК считаются бит в бит (на этом держатся отпечатки
 * самопроверки). Таблица синусов - как в ядре гонок (рекурсия без float).
 */
final class Mth {
    static final int ONE = 65536;
    /** sin для 1024 точек оборота, 16.16 (и 1025-я = первая). */
    static final int[] SIN = sinTable();
    /** atan(t / 1024) для t = 0..1024 в единицах угла (8192 = 45 градусов). */
    static final int[] ATAN = atanTable();

    private Mth() {
    }

    private static int[] sinTable() {
        int n = 1024;
        int[] t = new int[n + 1];
        long k = 2147443222L;   // round(2 * cos(2пи/1024) * 2^30)
        int q = n / 4;
        long[] s = new long[q + 1];
        s[1] = 6588356L;        // round(sin(2пи/1024) * 2^30)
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

    /** Двоичным поиском по своей таблице синусов: atan без float, одинаково везде. */
    private static int[] atanTable() {
        int[] t = new int[1025];
        for (int i = 0; i <= 1024; i++) {
            int lo = 0, hi = 8192;
            while (lo < hi) {
                int m = (lo + hi + 1) >> 1;
                if ((long) sin(m) * 1024 <= (long) i * cos(m)) {
                    lo = m;
                } else {
                    hi = m - 1;
                }
            }
            t[i] = lo;
        }
        return t;
    }

    /** sin угла (16 бит на оборот) в 16.16, с интерполяцией. */
    static int sin(int a) {
        int i = (a >> 6) & 1023;
        int s0 = SIN[i];
        return s0 + (((SIN[i + 1] - s0) * (a & 63)) >> 6);
    }

    static int cos(int a) {
        return sin(a + 16384);
    }

    /** Курс вектора (x, z): 0 - на +z, 16384 - на +x. */
    static int angle(int x, int z) {
        int ax = x < 0 ? -x : x, az = z < 0 ? -z : z;
        if (ax == 0 && az == 0) {
            return 0;
        }
        int b;
        if (ax <= az) {
            b = ATAN[(int) (((long) ax << 10) / az)];
        } else {
            b = 16384 - ATAN[(int) (((long) az << 10) / ax)];
        }
        if (z < 0) {
            b = 32768 - b;
        }
        if (x < 0) {
            b = -b;
        }
        return b & 0xFFFF;
    }

    /** Разность углов a - b в -32768..32767. */
    static int dang(int a, int b) {
        return (short) (a - b);
    }

    static int abs(int a) {
        return a < 0 ? -a : a;
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** Целый корень. */
    static int isqrt(int v) {
        if (v <= 0) {
            return 0;
        }
        int x = v, b = 0;
        for (int t = v; t > 0; t >>= 2) {
            b++;
        }
        x = 1 << b;
        int y = (x + v / x) >> 1;
        while (y < x) {
            x = y;
            y = (x + v / x) >> 1;
        }
        return x;
    }

    /** Длина (x, z); x, z до ~30000. */
    static int len(int x, int z) {
        return isqrt(x * x + z * z);
    }

    /** Смешать цвета: t = 0..256 (доля b). */
    static int mix(int a, int b, int t) {
        int r = (((a >> 16) & 0xFF) * (256 - t) + ((b >> 16) & 0xFF) * t) >> 8;
        int g = (((a >> 8) & 0xFF) * (256 - t) + ((b >> 8) & 0xFF) * t) >> 8;
        int bl = ((a & 0xFF) * (256 - t) + (b & 0xFF) * t) >> 8;
        return r << 16 | g << 8 | bl;
    }

    /** Цвет c с яркостью k/256 (больше 256 - светлее, с насыщением). */
    static int shade(int c, int k) {
        int r = ((c >> 16) & 0xFF) * k >> 8;
        int g = ((c >> 8) & 0xFF) * k >> 8;
        int b = (c & 0xFF) * k >> 8;
        return (r > 255 ? 255 : r) << 16 | (g > 255 ? 255 : g) << 8 | (b > 255 ? 255 : b);
    }
}
