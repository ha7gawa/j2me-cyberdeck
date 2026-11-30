package sprav;

import java.util.Random;

/** atan2, IK, скиннинг, сплайн и Верле против double. */
public class AnimTest {
    static int ok = 0, bad = 0;

    static void check(String what, boolean c) {
        if (c) ok++; else bad++;
        System.out.println((c ? "OK   " : "FAIL ") + what);
    }

    public static void main(String[] a) {
        Random rnd = new Random(5);
        double worst = 0;
        for (int i = 0; i < 20000; i++) {
            int x = rnd.nextInt(1 << 20) - (1 << 19), y = rnd.nextInt(1 << 20) - (1 << 19);
            double ref = Math.atan2(y, x) * 1024 / (2 * Math.PI);
            int got = Anim.atan2(y, x);
            double d = Math.abs(((got - ref) % 1024 + 1536) % 1024 - 512);
            worst = Math.max(worst, d);
        }
        check("atan2: ошибка " + worst + " единиц угла (< 0,6 - округление до целого)", worst < 0.6);
        // IK
        int l1 = 40 * Fx.ONE, l2 = 30 * Fx.ONE;
        double ikWorst = 0;
        int[] out = new int[2];
        for (int i = 0; i < 5000; i++) {
            double ang = rnd.nextDouble() * 2 * Math.PI;
            double dist = 12 + rnd.nextDouble() * 56;     // внутри кольца достижимости 10..70
            int tx = (int) (Math.cos(ang) * dist * 65536), ty = (int) (Math.sin(ang) * dist * 65536);
            Anim.ik2(l1, l2, tx, ty, out);
            int[] parent = {-1, 0}, len = {l1, l2}, local = {out[0], out[1]};
            int[] an = new int[2], sx = new int[2], sy = new int[2], ex = new int[2], ey = new int[2];
            Anim.forward(parent, len, local, 0, 0, an, sx, sy, ex, ey);
            double err = Math.hypot((ex[1] - tx) / 65536.0, (ey[1] - ty) / 65536.0);
            ikWorst = Math.max(ikWorst, err);
        }
        check("IK двух костей: кисть в цели, худшая ошибка " + ikWorst + " (< 1 пикселя)", ikWorst < 1.0);
        // скиннинг: вес 0 - как кость 1, вес 1 - как кость 2
        int[] s = new int[2];
        boolean skinOk = true;
        for (int i = 0; i < 1000; i++) {
            int a1 = rnd.nextInt(1024), a2 = rnd.nextInt(1024);
            int bx = rnd.nextInt(70 * Fx.ONE), by = rnd.nextInt(10 * Fx.ONE) - 5 * Fx.ONE;
            Anim.skin(bx, by, 0, l1, a1, a2, 0, 0, s);
            double r1 = a1 * 2 * Math.PI / 1024;
            double x1 = bx / 65536.0 * Math.cos(r1) - by / 65536.0 * Math.sin(r1);
            double y1 = bx / 65536.0 * Math.sin(r1) + by / 65536.0 * Math.cos(r1);
            if (Math.hypot(s[0] / 65536.0 - x1, s[1] / 65536.0 - y1) > 0.05) skinOk = false;
            Anim.skin(bx, by, Fx.ONE, l1, a1, a2, 0, 0, s);
            double jx = 40 * Math.cos(r1), jy = 40 * Math.sin(r1);
            double r2 = (a1 + a2) * 2 * Math.PI / 1024;
            double lx = bx / 65536.0 - 40;
            double x2 = jx + lx * Math.cos(r2) - by / 65536.0 * Math.sin(r2);
            double y2 = jy + lx * Math.sin(r2) + by / 65536.0 * Math.cos(r2);
            if (Math.hypot(s[0] / 65536.0 - x2, s[1] / 65536.0 - y2) > 0.05) skinOk = false;
        }
        check("скиннинг: веса 0 и 1 дают жёсткое движение костей 1 и 2", skinOk);
        check("вес у сустава 0,5 и плавно", Anim.weight(l1, l1, 8 * Fx.ONE) == Fx.ONE / 2
                && Anim.weight(l1 - 9 * Fx.ONE, l1, 8 * Fx.ONE) == 0
                && Anim.weight(l1 + 9 * Fx.ONE, l1, 8 * Fx.ONE) == Fx.ONE);
        // сплайн проходит через точки
        boolean cr = true;
        for (int i = 0; i < 100; i++) {
            int p0 = rnd.nextInt(1 << 22), p1 = rnd.nextInt(1 << 22), p2 = rnd.nextInt(1 << 22), p3 = rnd.nextInt(1 << 22);
            if (Math.abs(Anim.catmull(p0, p1, p2, p3, 0) - p1) > 2) cr = false;
            if (Math.abs(Anim.catmull(p0, p1, p2, p3, Fx.ONE) - p2) > 2) cr = false;
            int ti = (int) (0.37 * 65536);
            double t = ti / 65536.0;
            double ref = 0.5 * (2 * p1 + (-p0 + p2) * t + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t * t
                    + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t * t * t);
            if (Math.abs(Anim.catmull(p0, p1, p2, p3, ti) - ref) > 64) cr = false;
        }
        check("Катмулл-Ром: проходит через p1, p2 и совпадает с double", cr);
        // Верле: мяч, брошенный вверх, отскакивает всё ниже
        int[] p = {0, 0, 0, Fx.ONE * 2};      // скорость вверх 2 за шаг (y вниз)
        int floorY = 0, minY = 0, prevPeak = Integer.MIN_VALUE;
        boolean dec = true;
        int peaks = 0, top = 0;
        for (int i = 0; i < 2000; i++) {
            int prevY = p[1];
            Anim.verlet(p, 1, Fx.ONE / 16, floorY);
            top = Math.min(top, p[1]);
            if (p[1] == floorY && prevY < floorY) {
                if (prevPeak != Integer.MIN_VALUE && top < prevPeak) dec = false;
                prevPeak = top;
                top = 0;
                peaks++;
            }
        }
        check("Верле: " + peaks + " отскоков, каждый ниже прошлого", dec && peaks > 3);
        System.out.println(bad == 0 ? "ALL ANIM OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
