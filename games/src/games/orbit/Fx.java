package games.orbit;

/**
 * Целочисленная математика 16.16 (0 float, 0 double, 0 new в рабочем цикле).
 * Углы: полный круг = 1024 (0..1023), 256 = 90 градусов.
 */
final class Fx {
    static final int SHIFT = 16;
    static final int ONE = 1 << SHIFT;
    static final int HALF = ONE >> 1;

    static final int ANG_N = 1024;
    static final int ANG_MASK = 1023;
    static final int ANG_QTR = 256;
    static final int ANG_HALF = 512;

    static final int[] SIN = new int[ANG_N];
    private static final short[] ATAN = new short[66];

    static {
        // Четверть волны 0..256 по ряду Тейлора в Q28 (без float/double), ошибка < 1 LSB в 16.16.
        long piHalf28 = 421657428L;
        for (int i = 0; i <= ANG_QTR; i++) {
            long x = (piHalf28 * i) >> 8;
            long x2 = (x * x) >> 28;
            long term = x;
            long sum = term;
            term = -((term * x2) >> 28) / 6;
            sum += term;
            term = -((term * x2) >> 28) / 20;
            sum += term;
            term = -((term * x2) >> 28) / 42;
            sum += term;
            term = -((term * x2) >> 28) / 72;
            sum += term;
            term = -((term * x2) >> 28) / 110;
            sum += term;
            int v = (int) ((sum + 2048L) >> 12);
            if (v > ONE) {
                v = ONE;
            }
            SIN[i] = v;
        }
        SIN[0] = 0;
        SIN[ANG_QTR] = ONE;
        for (int i = 1; i < ANG_QTR; i++) {
            SIN[ANG_HALF - i] = SIN[i];
        }
        for (int i = 0; i < ANG_HALF; i++) {
            SIN[ANG_HALF + i] = -SIN[i];
        }
        // Таблица atan(t) для t = k/64 (k = 0..64) -> угол 0..128 (45 град) в формате Q4 (0..2048).
        for (int k = 0; k <= 64; k++) {
            long target = ((long) k) << 10; // Q16
            int best = 0;
            int lo = 0;
            int hi = 128;
            while (lo <= hi) {
                int mid = (lo + hi) >> 1;
                int c = SIN[ANG_QTR - mid];
                long tan = c > 0 ? (((long) SIN[mid]) << 16) / c : ONE;
                if (tan <= target) {
                    best = mid;
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            ATAN[k] = (short) best;
        }
        ATAN[64] = 128;
        ATAN[65] = 128;
    }

    private Fx() {
    }

    static int sin(int a) {
        return SIN[a & ANG_MASK];
    }

    static int cos(int a) {
        return SIN[(a + ANG_QTR) & ANG_MASK];
    }

    static int mul(int a, int b) {
        return (int) (((long) a * b) >> SHIFT);
    }

    static int div(int a, int b) {
        if (b == 0) {
            return a >= 0 ? 0x3FFFFFFF : -0x3FFFFFFF;
        }
        return (int) ((((long) a) << SHIFT) / b);
    }

    static int abs(int v) {
        return v < 0 ? -v : v;
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** Точный целочисленный квадратный корень для 64-битного неотрицательного x. */
    static long isqrt(long x) {
        if (x <= 0) {
            return 0;
        }
        long op = x;
        long res = 0;
        long one = 1L << 62;
        while (one > op) {
            one >>>= 2;
        }
        while (one != 0) {
            if (op >= res + one) {
                op -= res + one;
                res = (res >>> 1) + one;
            } else {
                res >>>= 1;
            }
            one >>>= 2;
        }
        return res;
    }

    /** Квадратный корень числа 16.16 (результат 16.16). */
    static int sqrtFx(int x) {
        if (x <= 0) {
            return 0;
        }
        return (int) isqrt(((long) x) << SHIFT);
    }

    /** Длина 2D-вектора (x, y) в тех же единицах (без переполнения). */
    static int hypot2(int x, int y) {
        long lx = x;
        long ly = y;
        return (int) isqrt(lx * lx + ly * ly);
    }

    /** Длина 3D-вектора (x, y, z) в тех же единицах. */
    static int hypot3(int x, int y, int z) {
        long lx = x;
        long ly = y;
        long lz = z;
        return (int) isqrt(lx * lx + ly * ly + lz * lz);
    }

    /** Угол atan2(y, x) в диапазоне 0..1023. */
    static int atan2(int y, int x) {
        if (x == 0 && y == 0) {
            return 0;
        }
        long ax = x < 0 ? -(long) x : (long) x;
        long ay = y < 0 ? -(long) y : (long) y;
        int ang;
        if (ax >= ay) {
            int r = (int) ((ay << 16) / ax);
            int idx = r >> 10;
            int frac = r & 1023;
            int a0 = ATAN[idx];
            int a1 = ATAN[idx + 1];
            ang = a0 + (((a1 - a0) * frac) >> 10);
        } else {
            int r = (int) ((ax << 16) / ay);
            int idx = r >> 10;
            int frac = r & 1023;
            int a0 = ATAN[idx];
            int a1 = ATAN[idx + 1];
            ang = ANG_QTR - (a0 + (((a1 - a0) * frac) >> 10));
        }
        if (x < 0) {
            ang = ANG_HALF - ang;
        }
        if (y < 0) {
            ang = ANG_N - ang;
        }
        return ang & ANG_MASK;
    }

    /** Кратчайшая разница углов (target - cur) в диапазоне -512..+511. */
    static int angDiff(int target, int cur) {
        int d = (target - cur) & ANG_MASK;
        if (d >= ANG_HALF) {
            d -= ANG_N;
        }
        return d;
    }

    /** Затемнение RGB-цвета на множитель shade (0..256). */
    static int shadeRgb(int rgb, int shade) {
        if (shade < 0) {
            shade = 0;
        } else if (shade > 256) {
            shade = 256;
        }
        int r = (((rgb >> 16) & 255) * shade) >> 8;
        int g = (((rgb >> 8) & 255) * shade) >> 8;
        int b = ((rgb & 255) * shade) >> 8;
        return (r << 16) | (g << 8) | b;
    }

    /** Записать ASCII-строку в буфер char[] без аллокаций; вернуть новую позицию. */
    static int putStr(char[] buf, int pos, String s) {
        int n = s.length();
        for (int i = 0; i < n && pos < buf.length; i++) {
            buf[pos++] = s.charAt(i);
        }
        return pos;
    }

    /** Записать целое число в буфер char[] без аллокаций; вернуть новую позицию. */
    static int putInt(char[] buf, int pos, int v) {
        if (v == 0) {
            if (pos < buf.length) {
                buf[pos++] = '0';
            }
            return pos;
        }
        if (v < 0) {
            if (pos < buf.length) {
                buf[pos++] = '-';
            }
            if (v == Integer.MIN_VALUE) {
                return putStr(buf, pos, "2147483648");
            }
            v = -v;
        }
        int start = pos;
        while (v > 0 && pos < buf.length) {
            buf[pos++] = (char) ('0' + (v % 10));
            v /= 10;
        }
        int l = start;
        int r = pos - 1;
        while (l < r) {
            char t = buf[l];
            buf[l] = buf[r];
            buf[r] = t;
            l++;
            r--;
        }
        return pos;
    }

    /** Записать число 16.16 с 1 знаком после точки (например 12.4) в char[] без аллокаций. */
    static int putFx1(char[] buf, int pos, int v) {
        if (v < 0) {
            if (pos < buf.length) {
                buf[pos++] = '-';
            }
            v = -v;
        }
        int tenths = (int) ((((long) v) * 10 + HALF) >> SHIFT);
        pos = putInt(buf, pos, tenths / 10);
        if (pos < buf.length) {
            buf[pos++] = '.';
        }
        if (pos < buf.length) {
            buf[pos++] = (char) ('0' + (tenths % 10));
        }
        return pos;
    }
}
