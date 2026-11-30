package sprav;

/**
 * Числа с фиксированной точкой 16.16 и 3D-преобразования. Код главы «Математика 3D».
 * Число v означает v / 65536. Угол - 0..1023 на полный оборот.
 */
final class Fx {

    static final int ONE = 1 << 16;
    static final int ANGLES = 1024;
    private static final int[] SIN = new int[ANGLES];

    static {
        for (int i = 0; i < ANGLES; i++) {
            SIN[i] = (int) Math.floor(Math.sin(i * 2 * Math.PI / ANGLES) * ONE + 0.5);
        }
    }

    private Fx() {
    }

    static int mul(int a, int b) {
        return (int) (((long) a * b) >> 16);
    }

    static int div(int a, int b) {
        return (int) (((long) a << 16) / b);
    }

    static int sin(int a) {
        return SIN[a & (ANGLES - 1)];
    }

    static int cos(int a) {
        return SIN[(a + ANGLES / 4) & (ANGLES - 1)];
    }

    /** Целый квадратный корень (Ньютон). */
    static long isqrt(long v) {
        if (v <= 0) {
            return 0;
        }
        long x = v;
        long y = (x + 1) / 2;
        while (y < x) {
            x = y;
            y = (x + v / x) / 2;
        }
        return x;
    }

    /**
     * Матрица поворота 3x3 (16.16), сначала вокруг X, потом Y, потом Z: M = Rz * Ry * Rx.
     * m[3*строка + столбец].
     */
    static int[] rotation(int ax, int ay, int az) {
        int sx = sin(ax), cx = cos(ax);
        int sy = sin(ay), cy = cos(ay);
        int sz = sin(az), cz = cos(az);
        return new int[] {
            mul(cz, cy), mul(mul(cz, sy), sx) - mul(sz, cx), mul(mul(cz, sy), cx) + mul(sz, sx),
            mul(sz, cy), mul(mul(sz, sy), sx) + mul(cz, cx), mul(mul(sz, sy), cx) - mul(cz, sx),
            -sy,         mul(cy, sx),                        mul(cy, cx),
        };
    }

    /** out = M * (x, y, z). */
    static void apply(int[] m, int x, int y, int z, int[] out, int o) {
        out[o] = mul(m[0], x) + mul(m[1], y) + mul(m[2], z);
        out[o + 1] = mul(m[3], x) + mul(m[4], y) + mul(m[5], z);
        out[o + 2] = mul(m[6], x) + mul(m[7], y) + mul(m[8], z);
    }
}
