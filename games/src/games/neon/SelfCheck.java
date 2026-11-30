package games.neon;

import games.Crc;
import games.racecore.CarSpec;

/**
 * Самопроверка «Неонграда»: физика, соперники, картинка и карьера считаются только целыми числами,
 * поэтому на телефоне отпечатки должны совпасть с ПК бит в бит. Плюс скорость.
 */
public final class SelfCheck {
    private SelfCheck() {
    }

    static int crc(int c, Race r) {
        for (int k = 0; k < r.nc; k++) {
            int[] s = r.cars[k].state();
            c = Crc.ints(c, s, 0, s.length);
        }
        return c;
    }

    /** Заезд события ev с игроком-автопилотом: steps шагов, отпечаток каждые 100. */
    static String run(int ev, int steps, boolean script) {
        Career cr = new Career();
        cr.money = 100000;
        for (int p = 0; p < Tune.NP; p++) {
            cr.setPart(p, 1);
        }
        Race r = cr.makeRace(ev);
        Ai a = new Ai(42000);
        a.band = false;
        for (int i = 0; i < 150; i++) {
            r.countStep(i < 120 && script ? Car.K_GAS : 0);
        }
        r.go();
        int h = 0xFFFFFFFF;
        int n = 0;
        for (int i = 0; i < steps && !r.over; i++) {
            int in;
            if (r.mode == Race.DRAG) {
                in = Car.K_GAS;
                Car c = r.cars[0];
                if (c.rpm >= c.sp.red * 90 / 100 && c.shift == 0) {
                    in |= Car.K_UP;
                }
                if (i == 200) {
                    in |= Car.K_NITRO;
                }
            } else if (script) {
                in = drift(i, r.cars[0]);
            } else {
                in = a.input(r.cars[0], r);
            }
            r.step(in);
            if (i % 100 == 99) {
                h = crc(h, r);
                n++;
            }
        }
        h = crc(h, r);
        int[] extra = {r.steps, r.drift.total, r.place(0), r.perfects, r.contacts};
        h = Crc.ints(h, extra, 0, extra.length);
        return Crc.text(h, (n + 1) * r.nc);
    }

    /** Заданные нажатия дрифта: разгон, потом попеременно ручник с рулём и газ с рулём. */
    static int drift(int i, Car c) {
        if (i < 150) {
            return Car.K_GAS;
        }
        int ph = (i / 60) & 3;
        if (ph == 0) {
            return Car.K_GAS | Car.K_RIGHT | ((i % 60) < 12 ? Car.K_HAND : 0);
        }
        if (ph == 1) {
            return Car.K_GAS | Car.K_LEFT;
        }
        if (ph == 2) {
            return Car.K_GAS | Car.K_LEFT | ((i % 60) < 12 ? Car.K_HAND : 0);
        }
        return i == 700 ? Car.K_RESET : Car.K_GAS | Car.K_RIGHT;
    }

    /**
     * Физика и соперники: кольцо Центра 30 с (игрок-автопилот и трое соперников, касания),
     * дрифт в Порту заданными нажатиями 25 с, драг Эстакады с переключениями и нитро.
     */
    public static String race() {
        return run(1 * Career.EV_PER + Career.E_CIRCUIT, 1500, false) + " "
            + run(0 * Career.EV_PER + Career.E_DRIFT, 1250, true) + " "
            + run(2 * Career.EV_PER + Career.E_DRAG, 2000, false) + " "
            + run(0 * Career.EV_PER + Career.E_SPRINT, 1200, false);
    }

    /** Три ночных кадра: кольцо Порта, спринт Центра (вывески, попутные), Эстакада с нитро. */
    public static String view3d() {
        if (!games.racecore.Gfx.selfCheckZ()) {
            return "ZBUF_FAIL";
        }
        int[] evs = {Career.E_CIRCUIT, Career.EV_PER + Career.E_SPRINT, 2 * Career.EV_PER + Career.E_CIRCUIT};
        int[] steps = {600, 450, 500};
        StringBuffer sb = new StringBuffer();
        View v = new View();
        for (int k = 0; k < 3; k++) {
            Career cr = new Career();
            cr.col[0][Tune.C_GLOW] = 2;
            cr.col[0][Tune.C_DECAL] = 1 + k;
            cr.lv[0][Tune.P_NITRO] = 2;
            cr.own[0][Tune.P_NITRO] = 2;
            Race r = cr.makeRace(evs[k]);
            v.setCity(r.t);
            v.fixedWords();
            Ai a = new Ai(42000);
            a.band = false;
            for (int i = 0; i < 40; i++) {
                v.follow(r.cars[0]);
            }
            r.go();
            for (int i = 0; i < steps[k]; i++) {
                int in = a.input(r.cars[0], r);
                if (k == 2 && i == steps[k] - 30) {
                    in |= Car.K_NITRO;
                }
                r.step(in);
                v.follow(r.cars[0]);
            }
            v.tick = steps[k];
            v.render(r);
            if (k > 0) {
                sb.append(' ');
            }
            sb.append(v.crc());
        }
        return sb.toString();
    }

    /**
     * Карьера и тюнинг: награды, покупки, замеры (0-100, макс., сцепление) трёх машин в разных
     * сборках, запись и чтение обратно (те же байты).
     */
    public static String career() {
        Career c = new Career();
        int h = 0xFFFFFFFF;
        int[] evs = {0, 1, 2, 3, 4, 5, 6, 9};
        int[] pls = {1, 2, 1, 3, 1, 1, 2, 1};
        for (int i = 0; i < evs.length; i++) {
            c.award(evs[i], pls[i], evs[i] == 2 ? 25000 : 0);
        }
        c.money += 40000;
        c.pickCar(Tune.PULSAR);
        for (int p = 0; p < Tune.NP; p++) {
            c.setPart(p, 1);
            c.setPart(p, 2);
        }
        c.setPart(Tune.P_TYRES, 3);
        c.col[1][Tune.C_DECAL] = 4;
        City strip = new City(City.HIGHWAY, City.STRIP);
        int[] perf = new int[27];
        for (int car = 0; car < 3; car++) {
            for (int l = 0; l < 3; l++) {
                int lv0 = l == 2 ? 3 : l;
                int[] lv = {lv0, lv0, lv0, l == 2 ? 2 : 0, lv0, lv0, l == 2 ? 1 : 0};
                CarSpec s = Tune.spec(car, lv, c.col[car]);
                perf[car * 9 + l * 3] = Tune.a100(s, strip);
                perf[car * 9 + l * 3 + 1] = Tune.top(s);
                perf[car * 9 + l * 3 + 2] = Tune.gripG(s);
            }
        }
        h = Crc.ints(h, perf, 0, perf.length);
        byte[] b = c.toBytes();
        Career d = new Career();
        boolean ok = d.fromBytes(b);
        byte[] b2 = d.toBytes();
        int[] st = {c.money, c.rep, c.bosses, c.districtOpen(1) ? 1 : 0, c.open(4) ? 1 : 0, ok ? 1 : 0,
            Crc.of(b).equals(Crc.of(b2)) ? 1 : 0};
        h = Crc.ints(h, st, 0, st.length);
        return Crc.text(h, perf.length + st.length) + " " + Crc.of(b);
    }

    /** Скорость и профиль стадий: n живых кадров (4 машины), пик, dMem и отдельно шаги физики. */
    public static String speed(int n) {
        Career cr = new Career();
        cr.col[0][Tune.C_GLOW] = 1;
        Race r = cr.makeRace(1 * Career.EV_PER + Career.E_CIRCUIT);
        View v = new View();
        v.setCity(r.t);
        Ai a = new Ai(42000);
        r.go();
        for (int i = 0; i < 300; i++) {
            r.step(a.input(r.cars[0], r));
            v.follow(r.cars[0]);
        }
        v.render(r); // прогрев
        int[] pr = new int[4];
        v.prof = pr;
        long polys = 0, px = 0;
        int maxF = 0;
        System.gc();
        Runtime rt = Runtime.getRuntime();
        long m0 = rt.freeMemory();
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < n; k++) {
            long fk = System.currentTimeMillis();
            for (int j = 0; j < 2; j++) {
                r.step(a.input(r.cars[0], r));
                v.follow(r.cars[0]);
            }
            v.render(r);
            int fd = (int) (System.currentTimeMillis() - fk);
            if (fd > maxF) {
                maxF = fd;
            }
            polys += v.polys;
            px += v.pixels;
        }
        long dt = System.currentTimeMillis() - t0;
        long dMem = m0 - rt.freeMemory();
        v.prof = null;
        Car c2 = new Car(r.t, cr.spec(), 0);
        Ai a2 = new Ai(42000);
        int[] ins = new int[500];
        for (int i = 0; i < 500; i++) {
            ins[i] = a2.input(c2, null);
            c2.step(ins[i]);
        }
        Car c3 = new Car(r.t, cr.spec(), 0);
        long t1 = System.currentTimeMillis();
        for (int i = 0; i < 500; i++) {
            c3.step(ins[i]);
        }
        long dp = System.currentTimeMillis() - t1;
        return (dt / n) + " мс/кадр (пик " + maxF + "; фон " + (pr[0] / n) + "/зем " + (pr[1] / n) + "/огн "
            + (pr[2] / n) + "/мир " + (pr[3] / n) + "), физ " + (dp * 2) + " мкс, " + (polys / n) + " мн., "
            + (px / n) + " пикс., dMem " + (dMem > 0 ? dMem : 0) + "Б";
    }
}
