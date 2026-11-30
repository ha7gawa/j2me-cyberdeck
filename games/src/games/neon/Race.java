package games.neon;

import games.racecore.CarSpec;
import games.racecore.Mth;
import games.racecore.Vehicle;

/**
 * Заезд без экрана: машины (0 - игрок), соперники, касания, попутные машины, правила режима.
 * Шаг 1/50 с, только целые числа: одни и те же нажатия - тот же заезд (на этом держатся
 * самопроверка и тесты). Экран и клавиши - NeonGame.
 *
 * Режимы:
 *   кольцо - N кругов с соперниками; спринт - из А в Б, соперники и редкие попутные машины;
 *   дрифт  - один на кольце 75 с, очки Drift;
 *   драг   - 400 м против одного соперника: ручная коробка (окно идеального переключения на
 *            полоске оборотов) и старт - обороты на зелёный свет.
 */
final class Race {
    static final int ONE = Mth.ONE;
    static final int CIRCUIT = 0, SPRINT = 1, DRIFT = 2, DRAG = 3;
    static final String[] MODE = {"кольцо", "спринт", "дрифт", "драг"};
    /** Дрифт: 75 с. Любой заезд: не дольше 6 минут. */
    static final int DRIFT_STEPS = 75 * Vehicle.HZ, MAX_STEPS = 6 * 60 * Vehicle.HZ;

    // ---- драг: окна ----
    static final int EARLY = 0, PERFECT = 1, LATE = 2;
    static final int BOG = 0, GOOD = 1, SPIN = 2;
    /** Окно идеального переключения: 84..95% отсечки; старт: обороты 55..75% к зелёному. */
    static final int SHIFT_LO = 84, SHIFT_HI = 95, LAUNCH_LO = 55, LAUNCH_HI = 75;

    final City t;
    final int mode;
    final Car[] cars;
    final Ai[] ai;
    final int nc;
    /** Шагов с зелёного света. */
    int steps;
    /** Путь до финиша (16.16 м). */
    final int finishS;
    final Drift drift = new Drift();
    boolean over;

    // ---- драг ----
    /** Обороты перед стартом (доля, 16.16) - игрок держит газ. */
    int rev;
    int launch = -1, shiftGrade = -1, shiftT, launchT;
    /** Счёт переключений: идеальных, ранних, поздних (игрок). */
    int perfects, earlies, lates;

    // ---- круги игрока ----
    int lap, lapStart, bestLap, lastLap;

    // ---- попутные машины (спринт): путь, смещение, скорость; машины для картинки ----
    int tn;
    int[] tS, tLat, tV;
    Vehicle[] tCar;
    /** Касаний с соседями и попутными у игрока. */
    int contacts;

    Race(City t, int mode, Car player, Car[] rivals, Ai[] rivalAi, boolean traffic) {
        this.t = t;
        this.mode = mode;
        nc = 1 + (rivals == null ? 0 : rivals.length);
        cars = new Car[nc];
        ai = new Ai[nc];
        cars[0] = player;
        for (int k = 1; k < nc; k++) {
            cars[k] = rivals[k - 1];
            ai[k] = rivalAi[k - 1];
        }
        finishS = (t.finish - t.start) * City.STEP16;
        // старт: драг - две полосы рядом; иначе решётка по двое, игрок последним
        if (mode == DRAG) {
            player.put(t.start, -25 * ONE / 10);
            if (nc > 1) {
                cars[1].put(t.start, 25 * ONE / 10);
            }
        } else {
            for (int k = 0; k < nc; k++) {
                int slot = k == 0 ? nc - 1 : k - 1;
                int row = slot / 2;
                int lat = (slot & 1) == 0 ? -22 * ONE / 10 : 22 * ONE / 10;
                cars[k].put(t.start - row * 2, nc == 1 ? 0 : lat);
            }
        }
        for (int k = 0; k < nc; k++) {
            cars[k].manual = mode == DRAG;
        }
        if (traffic) {
            makeTraffic();
        }
    }

    // ---------------- попутные ----------------

    /** Попутная машина: фургон-коробка, едет по своей полосе 11-15 м/с. */
    static final CarSpec VAN = new CarSpec("фургон", "", new int[] {1300, 1300, 700, 1600, 200, 55, 85, 105, 60},
        new int[] {5000, 2000, 400, 400, 60, 10}, new int[] {40, 70, 90, 100, 95, 80, 60, 40, 30, 20},
        new int[] {100, 60, 40}, new int[] {CarSpec.RWD, 0, 0, CarSpec.OPEN, 10, CarSpec.OPEN, 10}, new int[] {80, 70},
        new int[][] {
            {-30, -24, 0, 18, -52, -34, 3}, {24, 30, 0, 18, -52, -34, 3},
            {-30, -24, 0, 18, 36, 54, 3}, {24, 30, 0, 18, 36, 54, 3},
            {-27, 27, 6, 58, -70, 40, 0},
            {-26, 26, 6, 42, 40, 68, 1},
        }, new int[] {6, 2, 0, 6}, new int[] {0x7A8088, 0x2A3444, 0x2A2A2E, 0x1A1A1C}, new int[] {-71, 16, 24, 20, 28});

    private void makeTraffic() {
        int cap = 8;
        tS = new int[cap];
        tLat = new int[cap];
        tV = new int[cap];
        tCar = new Vehicle[cap];
        int seed = t.district * 31 + 7;
        int s = 130 * ONE;
        while (tn < cap && s < finishS - 60 * ONE) {
            seed = seed * 1103515245 + 12345;
            int k = tn++;
            tS[k] = s;
            tLat[k] = ((seed >>> 9) & 1) == 0 ? -t.halfW / 2 : t.halfW / 2;
            tV[k] = 11 * ONE + ((seed >>> 12) & 3) * ONE;
            Vehicle v = new Vehicle(VAN, t);
            tCar[k] = v;
            s += 150 * ONE + ((seed >>> 16) & 63) * ONE;
        }
        for (int k = 0; k < tn; k++) {
            trafficPose(k);
        }
    }

    /** Поставить картинку попутной машины k по её пути и полосе. */
    void trafficPose(int k) {
        int s = tS[k];
        int i = t.start + (s >> 18);           // STEP = 4 м = 2^18 в 16.16
        int al = s & ((1 << 18) - 1);
        if (i > t.n - 3) {
            i = t.n - 3;
        }
        Vehicle v = tCar[k];
        int lat = tLat[k];
        v.x = t.px[i] + Mth.mul(t.hs[i], al) + Mth.mul(t.hc[i], lat);
        v.z = t.pz[i] + Mth.mul(t.hc[i], al) - Mth.mul(t.hs[i], lat);
        v.hd = t.hd[i] + (int) (((long) (t.hd[i + 1] - t.hd[i]) * al) >> 18);
        v.idx = i;
        v.y = 0;
        v.ground = 0;
        v.surf = 0;
        v.lat = lat;
    }

    // ---------------- старт ----------------

    /** Шаг отсчёта: в драге игрок держит обороты (газ - вверх за 0.8 с, отпустил - вниз за 0.5 с). */
    void countStep(int in) {
        if (mode == DRAG) {
            if ((in & Car.K_GAS) != 0) {
                rev += ONE / 40;
            } else {
                rev -= ONE / 25;
            }
            rev = Mth.clamp(rev, 0, ONE);
            Car p = cars[0];
            p.rpm = 900 + (int) ((long) (p.sp.red - 900) * rev >> 16);
        }
    }

    /** Оценка старта по оборотам (доля 16.16) к зелёному свету. */
    static int launchGrade(int rev) {
        int pc = (rev * 100) >> 16;
        return pc < LAUNCH_LO ? BOG : pc <= LAUNCH_HI ? GOOD : SPIN;
    }

    /** Оценка переключения по оборотам. */
    static int shiftGrade(int rpm, int red) {
        return rpm < red * SHIFT_LO / 100 ? EARLY : rpm <= red * SHIFT_HI / 100 ? PERFECT : LATE;
    }

    /** Старт с последствиями: идеальный - +2 м/с^2 на 1.2 с, провал - -1.5 на 0.8 с, пробуксовка - -1.2 на 1 с. */
    static void applyLaunch(Car c, int g) {
        if (g == GOOD) {
            c.extra = 2 * ONE;
            c.extraT = 60;
        } else if (g == BOG) {
            c.extra = -3 * ONE / 2;
            c.extraT = 40;
        } else {
            c.extra = -6 * ONE / 5;
            c.extraT = 50;
        }
    }

    /** Зелёный свет. */
    void go() {
        if (mode == DRAG) {
            launch = launchGrade(rev);
            applyLaunch(cars[0], launch);
            launchT = 2 * Vehicle.HZ;
            for (int k = 1; k < nc; k++) {
                applyLaunch(cars[k], ai[k].shiftPct >= 90 ? GOOD : BOG);
            }
        }
    }

    // ---------------- шаг ----------------

    /** Один шаг заезда: in - клавиши игрока. */
    void step(int in) {
        steps++;
        for (int k = 0; k < nc; k++) {
            Car c = cars[k];
            int ci = k == 0 ? in : mode == DRAG ? ai[k].drag(c) : ai[k].input(c, this);
            if (mode == DRAG) {
                ci = dragShift(c, ci, k == 0);
            }
            c.bump = 0;
            c.step(ci);
            if (!c.finished && c.s >= finishS) {
                c.finished = true;
                c.finishStep = steps;
            }
        }
        // попутные едут
        for (int k = 0; k < tn; k++) {
            if (tS[k] < finishS + 200 * ONE) {
                tS[k] += ((tV[k] >> 5) * Vehicle.DT) >> 11;
            }
        }
        // касания
        for (int a = 0; a < nc; a++) {
            for (int b = a + 1; b < nc; b++) {
                contact(cars[a], cars[b]);
            }
            for (int k = 0; k < tn; k++) {
                hitTraffic(cars[a], k);
            }
        }
        Car p = cars[0];
        if (p.bump != 0) {
            contacts++;
        }
        // круги игрока
        if (t.layout == City.LOOP && !p.finished) {
            int l = p.s / (t.L * City.STEP16);
            if (l > lap && p.s > 0) {
                lastLap = steps - lapStart;
                if (bestLap == 0 || lastLap < bestLap) {
                    bestLap = lastLap;
                }
                lap = l;
                lapStart = steps;
            }
        }
        if (mode == DRIFT) {
            drift.tick();
            drift.update(p.u, p.v, p.air, p.hit);
        }
        if (shiftT > 0) {
            shiftT--;
        }
        if (launchT > 0) {
            launchT--;
        }
        if (!over && (p.finished || steps >= MAX_STEPS || (mode == DRIFT && steps >= DRIFT_STEPS))) {
            over = true;
            if (mode == DRIFT) {
                drift.bank();
            }
        }
    }

    /** Переключение в драге: оценка по оборотам до переключения, время без тяги, прибавка за идеальное. */
    private int dragShift(Car c, int in, boolean player) {
        if ((in & Car.K_UP) != 0 && c.manual && c.shift == 0 && c.shiftReq == 0 && c.gear < c.sp.gears() - 1) {
            int g = shiftGrade(c.rpm, c.sp.red);
            c.shiftTime = g == PERFECT ? 2 : g == LATE ? 10 : 8;
            if (g == PERFECT) {
                c.extra = 6 * ONE / 5;
                c.extraT = 25;
            }
            if (player) {
                shiftGrade = g;
                shiftT = 50;
                if (g == PERFECT) {
                    perfects++;
                } else if (g == EARLY) {
                    earlies++;
                } else {
                    lates++;
                }
            }
        }
        return in;
    }

    /**
     * Касание двух машин (прямоугольники вдоль дороги 4.3 x 1.9 м): сбоку - расталкиваются в
     * стороны и теряют 1.5% скорости; сзади - задняя отдаёт часть скорости передней и теряет 3%.
     */
    private void contact(Car a, Car b) {
        int ds = a.s - b.s, dl = a.lat - b.lat;
        int ads = ds < 0 ? -ds : ds, adl = dl < 0 ? -dl : dl;
        int lx = 43 * ONE / 10, ly = 19 * ONE / 10;
        if (ads >= lx || adl >= ly) {
            return;
        }
        int px = lx - ads, py = ly - adl;
        a.bump = 1;
        b.bump = 1;
        if (py * 2 < px) {
            int push = (py >> 1) + ONE / 32;
            int sg = dl >= 0 ? 1 : -1;
            shove(a, sg * push, 0);
            shove(b, -sg * push, 0);
            a.u -= a.u >> 6;
            b.u -= b.u >> 6;
            int dv = (a.v - b.v) >> 1;
            a.v -= dv;
            b.v += dv;
        } else {
            Car rear = ds < 0 ? a : b, front = ds < 0 ? b : a;
            int push = (px >> 1) + ONE / 32;
            shove(rear, 0, -push);
            shove(front, 0, push);
            if (rear.u > front.u) {
                int du = rear.u - front.u;
                rear.u -= du * 5 >> 3;
                front.u += du * 3 >> 3;
            }
            rear.u -= rear.u >> 5;
        }
    }

    /** Попутная машина неподвижна для удара: машина отлетает и теряет скорость (сзади - 35%). */
    private void hitTraffic(Car c, int k) {
        int ds = c.s - tS[k], dl = c.lat - tLat[k];
        int ads = ds < 0 ? -ds : ds, adl = dl < 0 ? -dl : dl;
        int lx = 45 * ONE / 10, ly = 2 * ONE;
        if (ads >= lx || adl >= ly) {
            return;
        }
        c.bump = 2;
        int px = lx - ads, py = ly - adl;
        if (py * 2 < px) {
            shove(c, (dl >= 0 ? 1 : -1) * (py + ONE / 32), 0);
            c.u -= c.u >> 4;
            c.v = -c.v >> 1;
        } else {
            shove(c, 0, ds < 0 ? -(px + ONE / 32) : px + ONE / 32);
            if (ds < 0 && c.u > tV[k]) {
                c.u = tV[k] - (tV[k] >> 2);
            }
        }
    }

    /** Сдвинуть машину вбок (lat) и вдоль (al) дороги (16.16 м). */
    private void shove(Car c, int lat, int al) {
        int i = c.idx;
        c.x += Mth.mul(t.hc[i], lat) + Mth.mul(t.hs[i], al);
        c.z += -Mth.mul(t.hs[i], lat) + Mth.mul(t.hc[i], al);
        c.lat += lat;
        c.s += al;
    }

    // ---------------- итоги ----------------

    /** Место машины k (1..nc): финишировавшие - по времени, остальные - по пути. */
    int place(int k) {
        Car c = cars[k];
        int p = 1;
        for (int j = 0; j < nc; j++) {
            if (j == k) {
                continue;
            }
            Car o = cars[j];
            boolean ahead;
            if (o.finished && c.finished) {
                ahead = o.finishStep < c.finishStep || (o.finishStep == c.finishStep && j < k);
            } else if (o.finished != c.finished) {
                ahead = o.finished;
            } else {
                ahead = o.s > c.s || (o.s == c.s && j < k);
            }
            if (ahead) {
                p++;
            }
        }
        return p;
    }

    /** Круг игрока для экрана (1..laps). */
    int lapShown() {
        return Math.min(t.laps, lap + 1);
    }
}
