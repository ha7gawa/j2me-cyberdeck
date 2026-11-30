package sprav;

import java.util.Random;

/** Шум: перестановка корректна, фиксированная точка = double, диапазон, нули в узлах, непрерывность. */
public class NoiseTest {
    static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
    static double grad(int h, double x, double y) {
        switch (h & 7) {
            case 0: return x + y; case 1: return -x + y; case 2: return x - y; case 3: return -x - y;
            case 4: return x; case 5: return -x; case 6: return y; default: return -y;
        }
    }
    static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    static double ref(double x, double y) {
        int xi = (int) Math.floor(x) & 255, yi = (int) Math.floor(y) & 255;
        double xf = x - Math.floor(x), yf = y - Math.floor(y);
        double u = fade(xf), v = fade(yf);
        int[] p = Noise.P;
        int aa = p[p[xi] + yi], ab = p[p[xi] + yi + 1], ba = p[p[xi + 1] + yi], bb = p[p[xi + 1] + yi + 1];
        return lerp(lerp(grad(aa, xf, yf), grad(ba, xf - 1, yf), u),
                    lerp(grad(ab, xf, yf - 1), grad(bb, xf - 1, yf - 1), u), v);
    }

    public static void main(String[] a) {
        boolean[] seen = new boolean[256];
        int distinct = 0;
        for (int i = 0; i < 256; i++) {
            if (!seen[Noise.P[i]]) { seen[Noise.P[i]] = true; distinct++; }
        }
        System.out.println((distinct == 256 ? "OK   " : "FAIL ") + "перестановка: " + distinct + " разных из 256");
        Random r = new Random(2);
        double maxErr = 0, lo = 0, hi = 0, maxJump = 0;
        for (int t = 0; t < 200000; t++) {
            int x = r.nextInt(64 << 16), y = r.nextInt(64 << 16);
            double n = Noise.noise(x, y) / 65536.0;
            maxErr = Math.max(maxErr, Math.abs(n - ref(x / 65536.0, y / 65536.0)));
            lo = Math.min(lo, n);
            hi = Math.max(hi, n);
            double n2 = Noise.noise(x + 64, y) / 65536.0;          // шаг 0,001
            maxJump = Math.max(maxJump, Math.abs(n2 - n));
        }
        boolean zero = true;
        for (int i = 0; i < 50; i++) {
            if (Noise.noise(i << 16, (i * 7 % 50) << 16) != 0) zero = false;
        }
        System.out.println((maxErr < 0.001 ? "OK   " : "FAIL ") + "16.16 против double: ошибка " + maxErr);
        System.out.println((lo >= -1 && hi <= 1 ? "OK   " : "FAIL ") + "диапазон " + lo + " .. " + hi);
        System.out.println((zero ? "OK   " : "FAIL ") + "ноль в узлах решётки");
        System.out.println((maxJump < 0.01 ? "OK   " : "FAIL ") + "непрерывность: скачок на шаге 0,001 не больше " + maxJump);
        int f = Noise.fbm(5 << 16, 7 << 16, 5);
        System.out.println("fbm(5,7) = " + f / 65536.0);
    }
}
