package games.luchina;

/** Разработка: время кадра под -Xint (оценка телефона x13) по сценам и режимам. */
public class SpeedDev {
    static Sim at(int x2, int z2, int yaw) {
        Sim s = new Sim();
        s.pl.x = x2 * 128;
        s.pl.z = z2 * 128;
        s.pl.y = s.w.floorAt(s.pl.x, s.pl.z);
        s.camYaw = yaw;
        s.snapCamera();
        return s;
    }

    public static void main(String[] a) {
        Sim[] sc = {SelfCheck.scene(0), SelfCheck.scene(1), SelfCheck.scene(2), at(24, 40, 0), at(70, 26, 16384),
            at(76, 30, 0), at(80, 80, 32768), at(30, 74, 0), at(24, 24, 16384), at(40, 70, 0)};
        String[] nm = {"светец1", "двор-бой", "рудный зал", "двор с юга", "казармы-зал", "казармы-вход", "штольня",
            "звонница", "подъезд", "двор-север"};
        int n = a.length > 1 ? Integer.parseInt(a[1]) : 10;
        long tot = 0;
        for (int i = 0; i < sc.length; i++) {
            Sim s = sc[i];
            Rend r = new Rend(s.w);
            r.render(s);
            long t0 = System.nanoTime();
            for (int k = 0; k < n; k++) {
                r.render(s);
            }
            long dt = (System.nanoTime() - t0) / n;
            tot += dt;
            r.painter = true;
            r.render(s);
            long t1 = System.nanoTime();
            for (int k = 0; k < n; k++) {
                r.render(s);
            }
            long dp = (System.nanoTime() - t1) / n;
            r.painter = false;
            r.rays = 64;
            r.render(s);
            long t2 = System.nanoTime();
            for (int k = 0; k < n; k++) {
                r.render(s);
            }
            long d64 = (System.nanoTime() - t2) / n;
            r.rays = 96;
            r.cull = false;
            r.render(s);
            long t3 = System.nanoTime();
            for (int k = 0; k < n; k++) {
                r.render(s);
            }
            long dn = (System.nanoTime() - t3) / n;
            r.cull = true;
            r.render(s);
            System.out.println(nm[i] + ": z-буфер " + dt / 1000 + " мкс, художник " + dp / 1000 + ", 64 луча " + d64 / 1000
                + ", без отсечения " + dn / 1000 + " | мн. " + r.polys + " пикс. " + r.pixels + " клеток " + r.cells
                + " предм. " + r.items);
        }
        System.out.println("среднее 3D " + tot / sc.length / 1000 + " мкс");
        // шаг игры в бою
        Sim s = SelfCheck.scene(1);
        Pilot p = new Pilot();
        long t0 = System.nanoTime();
        for (int k = 0; k < 200; k++) {
            int in = p.input(s);
            s.step(in & 0xFFFF, in >>> 16);
        }
        System.out.println("шаг игры (бой во дворе) " + (System.nanoTime() - t0) / 200 / 1000 + " мкс");
        Rend r = new Rend(s.w);
        Txt t = new Txt(r.fb);
        Ui u = new Ui(t, r);
        u.warm();
        r.render(s);
        u.hud(s);
        long t1 = System.nanoTime();
        for (int k = 0; k < n * 5; k++) {
            u.hud(s);
        }
        System.out.println("полосы и надписи " + (System.nanoTime() - t1) / (n * 5) / 1000 + " мкс");
        System.out.println(SelfCheck.speed(n));
    }
}
