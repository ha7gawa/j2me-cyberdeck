package games.racecore;

/**
 * Целая арифметика гоночного ядра: числа 16.16 (v означает v / 65536), углы - int, где 2^32 = полный
 * оборот (переполнение int само заворачивает угол). Ни одного float: физика и картинка на телефоне
 * и на ПК считаются бит в бит одинаково - на этом держатся призрак и самопроверка.
 */
public final class Mth {
    public static final int ONE = 65536;
    /** Радиан в единицах угла (2^32 / 2пи), для перевода рад 16.16 -> угол: rad16 * RAD2A >> 16. */
    public static final long RAD2A = 683565276L;
    /** sin для 1024 точек оборота (и 1025-я = первая, чтобы интерполировать без проверки). */
    /** Открыта пакету: Vehicle читает таблицу сам (вызов метода на телефоне ~0.5 мкс). */
    static final int[] SIN = sinTable();

    private Mth() {
    }

    /**
     * Таблица синусов без float (как в «Цехе»): s[n+1] = 2cos(d) s[n] - s[n-1], d = 2пи/1024,
     * в long с 30 битами дроби; 2cos(d) и sin(d) записаны константами.
     */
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

    /** sin угла (2^32 на оборот) в 16.16, с линейной интерполяцией между точками таблицы. */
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
        return (int) (((long) a << 16) / b);
    }

    public static int abs(int a) {
        return a < 0 ? -a : a;
    }

    public static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** Целый корень (Ньютон). */
    public static long isqrt(long v) {
        if (v <= 0) {
            return 0;
        }
        long x = v;
        long y = (x + 1) >> 1;
        if (v > 3) {
            // хорошее начальное приближение: 2^(бит/2)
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

    /** Корень из числа 16.16, ответ 16.16. */
    public static int sqrt(int a) {
        return (int) isqrt((long) a << 16);
    }

    /** Длина вектора (x, y) в 16.16. */
    public static int len(int x, int y) {
        return (int) isqrt((long) x * x + (long) y * y);
    }

    /** Угол поворота rad (рад 16.16) в единицах угла. */
    public static int radToA(int rad) {
        return (int) ((rad * RAD2A) >> 16);
    }

    /** Смешать цвета 0xRRGGBB: t = 0..256 (доля b). */
    public static int mix(int a, int b, int t) {
        int r = (((a >> 16) & 0xFF) * (256 - t) + ((b >> 16) & 0xFF) * t) >> 8;
        int g = (((a >> 8) & 0xFF) * (256 - t) + ((b >> 8) & 0xFF) * t) >> 8;
        int bl = ((a & 0xFF) * (256 - t) + (b & 0xFF) * t) >> 8;
        return r << 16 | g << 8 | bl;
    }

    /** Цвет c с яркостью k/256 (k до 320 - светлее, с насыщением). */
    public static int shade(int c, int k) {
        int r = Math.min(255, ((c >> 16) & 0xFF) * k >> 8);
        int g = Math.min(255, ((c >> 8) & 0xFF) * k >> 8);
        int b = Math.min(255, (c & 0xFF) * k >> 8);
        return r << 16 | g << 8 | b;
    }
}
