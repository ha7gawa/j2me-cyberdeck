package games.neon;

import games.racecore.CarSpec;
import games.racecore.Mth;
import games.racecore.Vehicle;

/**
 * Тюнинг меняет физику - и это видно числами: 0-100, предельная скорость, сцепление на круге,
 * нитро, переделка привода, ручная коробка. Замеры гаража (Tune.a100/top/gripG) сверяются с
 * долгими заездами той же физики. Плюс повторяемость.
 */
public class PhysicsTest {
    static final int ONE = Mth.ONE;
    static City strip = new City(City.HIGHWAY, City.STRIP);

    static int[] lv(int e, int t, int n, int ty, int s, int w, int d) {
        return new int[] {e, t, n, ty, s, w, d};
    }

    static final int[] COL = {0, 1, 0, 0, 0};

    /** Разгон на очень длинной прямой до установившейся скорости (км/ч). */
    static int topSim(CarSpec s) {
        LongRoad road = new LongRoad();
        Vehicle v = new Vehicle(s, road);
        v.placeAt(road.px[2], road.pz[2], 0, 2);
        int best = 0, still = 0;
        for (int i = 0; i < 120 * 50 && still < 600; i++) {
            v.step(Vehicle.K_GAS);
            if (v.kmh() > best) {
                best = v.kmh();
                still = 0;
            } else {
                still++;
            }
        }
        return best;
    }

    /** Прямая 5 км для разгона до предела. */
    static final class LongRoad extends games.racecore.Road {
        LongRoad() {
            super(1300);
            for (int i = 0; i < n; i++) {
                pz[i] = i * STEP16;
                hs[i] = 0;
                hc[i] = ONE;
            }
            halfW = 10 * ONE;
            wall = 12 * ONE;
        }
    }

    /**
     * Сцепление на круге: руль держится, скорость растёт понемногу; предел - наибольшее поперечное
     * ускорение до того, как машину сорвало (м/с^2, сотые).
     */
    static int skidpad(CarSpec s) {
        City f = new City(City.HIGHWAY, City.STRIP);
        f.wall = 2000 * ONE;
        int i0 = 60;
        Vehicle v = new Vehicle(s, f);
        v.placeAt(f.px[i0], f.pz[i0], f.hd[i0], i0);
        v.u = 8 * ONE;
        int best = 0;
        for (int i = 0; i < 40 * 50; i++) {
            int in = Vehicle.K_RIGHT;
            // держим скорость, нарастающую на 0.5 м/с каждую секунду, начиная с 8 м/с
            int want = 8 * ONE + i * ONE / 100;
            if (v.u < want) {
                in |= Vehicle.K_GAS;
            }
            v.step(in);
            if (Mth.abs(v.alphaR) > 3 * games.racecore.Surf.PEAK[0] || v.u < ONE) {
                break;
            }
            int ay = Mth.abs(v.ay);
            if (i > 100 && ay > best) {
                best = ay;
            }
        }
        return best * 100 >> 16;
    }

    public static void main(String[] a) {
        // ---- замеры трёх машин: сток и полный тюнинг ----
        for (int c = 0; c < Tune.NC; c++) {
            CarSpec s0 = Tune.spec(c, lv(0, 0, 0, 0, 0, 0, 0), COL);
            CarSpec s3 = Tune.spec(c, lv(3, 3, 3, 2, 3, 3, 0), COL);
            int a0 = Tune.a100(s0, strip), a3 = Tune.a100(s3, strip);
            int t0 = Tune.top(s0), t3 = Tune.top(s3);
            int g0 = Tune.gripG(s0), g3 = Tune.gripG(s3);
            T.check(Tune.NAME[c] + ": полный тюнинг - 0-100 быстрее", a3 < a0 * 9 / 10,
                (a0 * 2) / 100.0 + " -> " + (a3 * 2) / 100.0 + " с");
            T.check(Tune.NAME[c] + ": полный тюнинг - предельная скорость выше", t3 > t0, t0 + " -> " + t3 + " км/ч");
            T.check(Tune.NAME[c] + ": полный тюнинг - сцепление выше", g3 > g0, g0 / 100.0 + " -> " + g3 / 100.0 + " g");
            int ts = topSim(s0);
            T.check(Tune.NAME[c] + ": предельная скорость гаража = долгий разгон (+-4%)", Math.abs(ts - t0) * 25 <= t0,
                "формула " + t0 + ", разгон " + ts + " км/ч");
        }
        // ---- каждая деталь по отдельности («Пульсар») ----
        int c = Tune.PULSAR;
        CarSpec base = Tune.spec(c, lv(0, 0, 0, 0, 0, 0, 0), COL);
        int ab = Tune.a100(base, strip), tb = Tune.top(base);
        int[] acb = Tune.accel(base, strip);
        String[] pn = {"мотор 3", "турбина 3", "облегчение 3"};
        int[][] pl = {lv(3, 0, 0, 0, 0, 0, 0), lv(0, 3, 0, 0, 0, 0, 0), lv(0, 0, 0, 0, 0, 3, 0)};
        for (int k = 0; k < 3; k++) {
            CarSpec sk = Tune.spec(c, pl[k], COL);
            int[] ac = Tune.accel(sk, strip);
            T.check(pn[k] + ": 0-160 быстрее (мощность), 0-100 не хуже", ac[1] < acb[1] && ac[0] <= acb[0] + 5,
                "0-160 " + acb[1] * 2 + " -> " + ac[1] * 2 + ", 0-100 " + acb[0] * 2 + " -> " + ac[0] * 2 + " сотых");
            if (k < 2) {
                T.check(pn[k] + ": предельная скорость выше", Tune.top(sk) > tb, tb + " -> " + Tune.top(sk) + " км/ч");
            }
        }
        int[] act = Tune.accel(Tune.spec(c, lv(0, 0, 0, 2, 0, 0, 0), COL), strip);
        T.check("гоночные шины: 0-100 быстрее (сцепление)", act[0] < acb[0], acb[0] * 2 + " -> " + act[0] * 2 + " сотых");
        int sp0 = skidpad(base);
        int[] ty = new int[4];
        for (int k = 0; k < 4; k++) {
            ty[k] = skidpad(Tune.spec(c, lv(0, 0, 0, k, 0, 0, 0), COL));
        }
        T.check("шины: на круге держат лучше уличные < спорт < гоночные", ty[0] < ty[1] && ty[1] < ty[2],
            ty[0] / 100.0 + " < " + ty[1] / 100.0 + " < " + ty[2] / 100.0 + " м/с^2");
        T.check("шины «дрифт»: зад срывается раньше (меньше предел на круге, чем у гоночных)", ty[3] < ty[2],
            ty[3] / 100.0 + " м/с^2");
        int su = skidpad(Tune.spec(c, lv(0, 0, 0, 0, 3, 0, 0), COL));
        T.check("подвеска 3: предел на круге выше", su > sp0, sp0 / 100.0 + " -> " + su / 100.0 + " м/с^2");
        T.check("сцепление гаража растёт так же, как на круге (шины 0 -> 2)",
            Tune.gripG(Tune.spec(c, lv(0, 0, 0, 2, 0, 0, 0), COL)) > Tune.gripG(base));
        // ---- переделка привода ----
        CarSpec k0 = Tune.spec(Tune.KOMETA, lv(2, 2, 0, 1, 0, 0, 0), COL);
        CarSpec k1 = Tune.spec(Tune.KOMETA, lv(2, 2, 0, 1, 0, 0, 1), COL);
        T.check("привод: «Комета» становится полноприводной и трогается быстрее", k1.drive == CarSpec.AWD
            && Tune.a100(k1, strip) < Tune.a100(k0, strip), Tune.a100(k0, strip) * 2 + " -> " + Tune.a100(k1, strip) * 2);
        T.check("привод: «Тайфун» становится заднеприводным",
            Tune.spec(Tune.TAIFUN, lv(0, 0, 0, 0, 0, 0, 1), COL).drive == CarSpec.RWD);
        // ---- нитро ----
        int[] nit = new int[2];
        for (int k = 0; k < 2; k++) {
            City t = new City(City.HIGHWAY, City.STRIP);
            Car car = new Car(t, base, 0);
            car.nitro(2, Tune.NITRO_A[2]);
            for (int i = 0; i < 250; i++) {
                car.step(Car.K_GAS | (k == 1 && i == 100 ? Car.K_NITRO : 0));
            }
            nit[k] = car.s;
        }
        T.check("нитро: за 5 с дальше (впрыск 2 с)", nit[1] > nit[0] + 5 * ONE, (nit[0] >> 16) + " -> " + (nit[1] >> 16) + " м");
        City t = new City(City.HIGHWAY, City.STRIP);
        Car car = new Car(t, base, 0);
        car.nitro(2, Tune.NITRO_A[1]);
        car.step(Car.K_GAS | Car.K_NITRO);
        int b1 = car.bottles;
        car.step(Car.K_GAS | Car.K_NITRO);
        T.check("нитро: баллон тратится один раз на впрыск", b1 == 1 && car.bottles == 1 && car.burning());
        for (int i = 0; i < Car.NITRO_STEPS; i++) {
            car.step(Car.K_GAS);
        }
        T.check("нитро: впрыск длится 2 с", !car.burning());
        // ---- ручная коробка ----
        Car m = new Car(t, base, 0);
        m.manual = true;
        for (int i = 0; i < 400; i++) {
            m.step(Car.K_GAS);
        }
        T.check("ручная коробка: без просьбы остаётся на 1-й и упирается в отсечку", m.gear == 0
            && m.rpm >= base.red - 300, "обороты " + m.rpm + ", " + m.kmh() + " км/ч");
        m.step(Car.K_GAS | Car.K_UP);
        for (int i = 0; i < 20; i++) {
            m.step(Car.K_GAS);
        }
        T.check("ручная коробка: K_UP - на 2-ю", m.gear == 1);
        m.step(Car.K_GAS | Car.K_DOWN);
        m.step(Car.K_GAS);
        m.step(Car.K_GAS);
        m.step(Car.K_GAS);
        T.check("ручная коробка: K_DOWN - на 1-ю", m.gear == 0);
        // ---- «*» - на дорогу ----
        Car r = new Car(t, base, 0);
        for (int i = 0; i < 100; i++) {
            r.step(Car.K_GAS | Car.K_LEFT);
        }
        r.step(Car.K_RESET);
        T.check("* - на дорогу: стоит в пределах дороги, носом вдоль", r.u == 0 && Mth.abs(r.lat) <= t.halfW
            && r.resets == 1);
        // ---- повторяемость ----
        String f1 = SelfCheck.race(), f2 = SelfCheck.race();
        T.check("заезды повторяются бит в бит (отпечаток)", f1.equals(f2), f1);
        T.done("PhysicsTest");
    }
}
