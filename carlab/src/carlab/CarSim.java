package carlab;

/**
 * Ядро физики автомобиля + настоящая 2D-коллизия твёрдого тела (OBB 4 угла + импульс + момент вращения).
 * Шаг 50 Гц (20 мс), 100% целочисленная арифметика 16.16 (0 float, 0 new в step).
 *
 * Позволяет прямо на телефоне сравнивать 3 алгоритма коллизии:
 *   0 = OBB 4 угла (импульс, скольжение по стене с трением Кулона, разворот при ударе углом бампера)
 *   1 = Круг (быстрый импульс без момента от углов)
 *   2 = Телепорт (старое жёсткое выталкивание без реалистичного отскока)
 */
public final class CarSim {
    public static final int ONE = Mth.ONE;
    public static final int HZ = 50, DT = 1311; // 1/50 с в 16.16
    public static final int G = 642908;         // 9.81 м/с^2

    public static final int K_LEFT = 1, K_RIGHT = 2, K_GAS = 4, K_BRAKE = 8, K_HAND = 16;
    public static final int FWD = 0, RWD = 1, AWD = 2;
    public static final String[] DRIVE_NAME = {"FWD", "RWD", "AWD"};
    public static final int COL_OBB = 0, COL_CIRCLE = 1, COL_TELEPORT = 2;
    public static final String[] COL_NAME = {"OBB 4 угл", "Круг", "Телепорт"};

    // Покрытия: сцепление MU, пик увода PEAK, остаток в скольжении SLIDE, качение ROLL
    private static final int K = 655;
    private static final int[] S_MU = {104 * K, 70 * K, 44 * K, 20 * K};
    private static final int[] S_PEAK = {11 * K, 16 * K, 16 * K, 10 * K};
    private static final int[] S_SLIDE = {72 * K, 86 * K, 90 * K, 84 * K};
    private static final int[] S_ROLL = {15 * K / 10, 3 * K, 4 * K, 12 * K / 10};

    // Геометрия кузова (м в 16.16): полудлина 2.15 м, полуширина 0.96 м, k^2 = Iz/m = 1.65 м^2
    public static final int HL = (ONE * 215) / 100;
    public static final int HW = (ONE * 96) / 100;
    public static final int BOUND_R = (ONE * 240) / 100; // радиус описанной окружности для broadphase
    private static final int INV_K2 = (ONE * 100) / 165; // 1 / k^2 в 16.16 (~0.606)
    private static final int A8 = (ONE * 115 / 100) >> 8;
    private static final int B8 = (ONE * 135 / 100) >> 8;

    // Кривая круга трения sqrt(1 - (i/256)^2) в 16.16
    private static final int[] SQ = new int[257];
    static {
        for (int i = 0; i <= 256; i++) {
            SQ[i] = (int) Mth.isqrt(((long) (65536 - i * i)) << 16);
        }
    }

    // ---- Живые настраиваемые параметры (редактор по клавише *) ----
    public int drive = AWD;       // FWD / RWD / AWD
    public int collMode = COL_OBB;// OBB / CIRCLE / TELEPORT
    public int gripPct = 100;     // 60..160 %
    public int driftPct = 100;    // 50..150 % (выше -> легче уходит в управляемый занос)
    public int steerPct = 100;    // 60..150 %
    public int bouncePct = 0;     // 0..60 % (по умолчанию 0: реалистичный глухой удар без резинового отскока)
    public int wallFricPct = 24;  // 5..60 % (трение скольжения вдоль стены)
    public int spinPct = 100;     // 0..150 % (сила разворота от удара углом бампера)

    // ---- Состояние машины ----
    public final Arena arena = new Arena();
    public int x, z, hd;
    public int u, v, r;          // продольная, поперечная, угловая скорость (рад/с 16.16)
    public int vx, vz;           // мировая скорость (16.16)
    public int steer, gas;
    public int ax, ay;
    public int gear, rpm, surf;
    public int pitch, roll, pitchV, rollV; // подвеска для 3D-вида
    public int shake;            // встряска камеры от удара (0..16)
    public boolean handbrake, spinning;
    /** Раздельная телеметрия сцепления: пробуксовка (газ) и юз/блокировка (тормоз) по осям. */
    public boolean spinF, spinR, lockF, lockR;
    /** Остаток сцепления передней и задней оси в % (100 = держит, <50 = срыв/пробуксовка). */
    public int gripF = 100, gripR = 100;

    // 4 угла OBB машины в мировых координатах (обновляются каждый шаг, используются и для рендера!)
    public final int[] cx = new int[4], cz = new int[4];

    // Телеметрия последнего столкновения (для визуализации векторов и диагностики)
    public int hitImp, lastHitImp; // сила импульса текущего шага и последнего удара (м/с 16.16)
    public int hitX, hitZ, hitNx, hitNz;
    public int hitTimer;         // таймер показа красной стрелки удара
    public int totalHits;
    public int steps;

    // Замер 0..100 км/ч
    public int run0100Steps, best0100Ms;
    private boolean timing0100;

    // Кольцевой буфер следов шин (96 меток, без new)
    public static final int MAX_SKID = 96;
    public final int[] skX = new int[MAX_SKID], skZ = new int[MAX_SKID], skCol = new int[MAX_SKID];
    public int skHead, skCount;

    // Кольцевой буфер искр при столкновениях (24 частицы, без new)
    public static final int MAX_SPARK = 24;
    public final int[] spX = new int[MAX_SPARK], spZ = new int[MAX_SPARK];
    public final int[] spVx = new int[MAX_SPARK], spVz = new int[MAX_SPARK], spLife = new int[MAX_SPARK];
    int spNext;

    // Передачи: тяга (м/с^2 16.16) и об/мин на 1 м/с
    private static final int[] GEAR_F = {11 * ONE, 78 * ONE / 10, 56 * ONE / 10, 42 * ONE / 10, 32 * ONE / 10};
    private static final int[] GEAR_RPM = {440, 290, 210, 160, 125};
    private int rng = 0x13579BDF;

    public CarSim() {
        reset();
    }

    public void loadArena(int id) {
        arena.load(id);
        reset();
    }

    public void reset() {
        arena.load(arena.id);
        x = arena.startX;
        z = arena.startZ;
        hd = arena.startHd;
        u = 0;
        v = 0;
        r = 0;
        vx = 0;
        vz = 0;
        steer = 0;
        gas = 0;
        ax = 0;
        ay = 0;
        gear = 0;
        rpm = 950;
        pitch = 0;
        roll = 0;
        pitchV = 0;
        rollV = 0;
        shake = 0;
        handbrake = false;
        spinning = false;
        spinF = false;
        spinR = false;
        lockF = false;
        lockR = false;
        gripF = 100;
        gripR = 100;
        hitImp = 0;
        hitTimer = 0;
        totalHits = 0;
        steps = 0;
        skHead = 0;
        skCount = 0;
        for (int i = 0; i < MAX_SPARK; i++) {
            spLife[i] = 0;
        }
        run0100Steps = 0;
        best0100Ms = 0;
        timing0100 = false;
        surf = arena.surfAt(x, z);
        updateCorners(Mth.sin(hd), Mth.cos(hd));
    }

    /** Обновить 4 угла OBB машины по текущим (x, z) и (sh, ch): 4 сложения, без деления. */
    private void updateCorners(int sh, int ch) {
        // Вперёд = (sh, ch), вправо = (ch, -sh)
        int fx = ((HL >> 4) * (sh >> 4)) >> 8;
        int fz = ((HL >> 4) * (ch >> 4)) >> 8;
        int rx = ((HW >> 4) * (ch >> 4)) >> 8;
        int rz = -(((HW >> 4) * (sh >> 4)) >> 8);
        cx[0] = x + fx + rx; cz[0] = z + fz + rz; // перед-право
        cx[1] = x + fx - rx; cz[1] = z + fz - rz; // перед-лево
        cx[2] = x - fx - rx; cz[2] = z - fz - rz; // зад-лево
        cx[3] = x - fx + rx; cz[3] = z - fz + rz; // зад-право
    }

    /** Один шаг 1/50 с: шины, двигатель, интегрирование, столкновения со стенами и динамикой. */
    public void step(int in) {
        steps++;
        int u0 = u;
        int au = u < 0 ? -u : u;

        // 1. Руль: плавный поворот, ограничение на скорости + настройка steerPct
        int smax = 36000; // 0.55 рад
        int u2 = (au >> 8) * (au >> 8);
        if (u2 > 46 * ONE) {
            int lg = (2200000 * steerPct) / 100;
            int sl = (lg << 6) / (u2 >> 10) + 3200;
            if (sl < smax) {
                smax = sl;
            }
        }
        int target = (in & K_LEFT) != 0 && (in & K_RIGHT) == 0 ? -smax
            : (in & K_RIGHT) != 0 && (in & K_LEFT) == 0 ? smax : 0;
        int rate = (smax * ((target == 0 ? 15000 : 7600) * steerPct / 100)) >> 16;
        if (target != 0 && steer != 0 && (steer > 0) != (target > 0)) {
            rate += rate >> 1;
        }
        if (steer < target) {
            steer = steer + rate > target ? target : steer + rate;
        } else if (steer > target) {
            steer = steer - rate < target ? target : steer - rate;
        }

        // 2. Газ, тормоз, ручник, коробка
        boolean gasKey = (in & K_GAS) != 0;
        boolean brakeKey = (in & K_BRAKE) != 0;
        handbrake = (in & K_HAND) != 0;
        gas = gasKey ? (gas + 4800 > ONE ? ONE : gas + 4800) : 0;
        boolean rev = brakeKey && !gasKey && u < ONE / 2;

        int rpmRoad = ((au >> 6) * GEAR_RPM[gear]) >> 10;
        int eng0 = rpmRoad + (spinning ? 800 : 0);
        if (!rev && gear < 4 && (rpmRoad >= 6500 || (gasKey && eng0 >= 7100 && rpmRoad >= 4200))) {
            gear++;
        } else if (gear > 0 && rpmRoad < 3400 && (((au >> 6) * GEAR_RPM[gear - 1]) >> 10) < 6000) {
            gear--;
        }
        rpm = ((au >> 6) * GEAR_RPM[gear]) >> 10;
        if (spinning) rpm += 800;
        if (rpm < 950) rpm = 950;
        if (rpm > 7600) rpm = 7600;

        int driveF = 0;
        if (rev) {
            driveF = u > -8 * ONE ? -35 * ONE / 10 : 0;
        } else if (gas > 0 && !brakeKey) {
            if (u < -ONE / 2) {
                brakeKey = true;
            } else if (rpm < 7500) {
                driveF = ((GEAR_F[gear] >> 4) * (gas >> 4)) >> 8;
            }
        } else if (!gasKey && u > ONE) {
            driveF = -ONE; // лёгкое торможение мотором
        }

        // 3. Покрытие и перенос веса по осям
        surf = arena.surfAt(x, z);
        int muG = (((S_MU[surf] >> 4) * (G >> 4)) >> 8);
        muG = (muG * gripPct) / 100;
        int wf = 34000 - (((ax >> 4) * 1450) >> 12); // ~52% на перед в покое
        if (wf < 18000) wf = 18000;
        if (wf > 49000) wf = 49000;
        int nf = ((wf >> 4) * (muG >> 4)) >> 8;
        int nr = (((ONE - wf) >> 4) * (muG >> 4)) >> 8;
        // Настройка заноса: при driftPct > 100 зад чуть легче срывается
        nr = (nr * (200 - driftPct)) / 100;

        int df = drive == FWD ? driveF : drive == RWD ? 0 : (driveF * 35) / 100;
        int dr = driveF - df;
        if (handbrake) {
            if (drive == AWD) df = driveF;
            dr = 0;
        }
        int brkF = brakeKey && !rev ? 7 * ONE : 0;
        int brkR = brakeKey && !rev ? 3 * ONE : 0;

        // 4. Передняя ось (sin/cos руля рядом Тейлора)
        int s2 = (steer * steer) >> 16;
        int sn = steer - ((((s2 * steer) >> 16) * 10923) >> 16);
        int cs2 = ONE - (s2 >> 1) + ((((s2 * s2) >> 16) * 2731) >> 16);
        int vfl = v + ((A8 * r) >> 8);
        int u4 = u >> 4, v4 = vfl >> 4, c4 = cs2 >> 4, s4 = sn >> 4;
        int wl = ((u4 * c4) >> 8) + ((v4 * s4) >> 8);
        int wt = ((v4 * c4) >> 8) - ((u4 * s4) >> 8);

        int fxw = df - (wl >= 0 ? brkF : -brkF);
        int awl = wl < 0 ? -wl : wl;
        if (awl < ONE / 4 && df == 0) {
            fxw = Mth.clamp(-wl * 24, -brkF, brkF);
        }
        int afw = fxw < 0 ? -fxw : fxw;
        boolean spF = afw > nf;
        boolean lkF = spF && brakeKey && !rev && awl > ONE / 2;
        if (spF) {
            // При пробуксовке/юзе на скользком покрытии тяга падает ниже пика (кинетическое трение)
            int kinF = surf == 0 ? nf : ((nf * 84) / 100);
            fxw = fxw > 0 ? kinF : -kinF;
        }
        int availF = nf > 0 ? (spF ? ((nf >> 4) * (18500 >> 4)) >> 8 : ((nf >> 4) * (SQ[(afw << 8) / nf] >> 4)) >> 8) : 0;
        int alphaF = (wt << 8) / ((awl > 2 * ONE ? awl : 2 * ONE) >> 8);
        int fyw = lateral(alphaF, availF, S_PEAK[surf], S_SLIDE[surf], wt);
        int fxf = (((fxw >> 4) * c4) >> 8) - (((fyw >> 4) * s4) >> 8);
        int fyf = (((fxw >> 4) * s4) >> 8) + (((fyw >> 4) * c4) >> 8);

        // 5. Задняя ось
        int vrl = v - ((B8 * r) >> 8);
        int fxr, fyr;
        boolean spR = false;
        boolean lkR = false;
        if (handbrake) {
            int spd = Mth.lenFast(u, vrl);
            int fLon = ((nr >> 4) * (24000 >> 4)) >> 8;
            int fLat = ((nr >> 4) * (1200 >> 4)) >> 8; // заблокированный зад легко уходит в управляемый занос
            int lim = spd * 24;
            if (fLon > lim) fLon = lim;
            if (fLat > lim) fLat = lim;
            if (spd > 256) {
                int cu = (u << 8) / (spd >> 8), cv = (vrl << 8) / (spd >> 8);
                fxr = -(((fLon >> 4) * (cu >> 4)) >> 8);
                fyr = -(((fLat >> 4) * (cv >> 4)) >> 8);
            } else {
                fxr = 0;
                fyr = 0;
            }
            lkR = spd > 2 * ONE;
            spR = lkR;
        } else {
            fxr = dr - (u >= 0 ? brkR : -brkR);
            if (au < ONE / 4 && dr == 0) {
                fxr = Mth.clamp(-u * 24, -brkR, brkR);
            }
            int afr = fxr < 0 ? -fxr : fxr;
            spR = afr > nr;
            lkR = spR && brakeKey && !rev && au > ONE / 2;
            if (spR) {
                int kinR = surf == 0 ? nr : ((nr * 84) / 100);
                fxr = fxr > 0 ? kinR : -kinR;
            }
            int availR = nr > 0 ? (spR ? ((nr >> 4) * (18500 >> 4)) >> 8 : ((nr >> 4) * (SQ[(afr << 8) / nr] >> 4)) >> 8) : 0;
            int alphaR = (vrl << 8) / ((au > 2 * ONE ? au : 2 * ONE) >> 8);
            fyr = lateral(alphaR, availR, S_PEAK[surf], S_SLIDE[surf], vrl);
        }
        spinF = spF && !lkF;
        spinR = spR && !lkR;
        lockF = lkF;
        lockR = lkR;
        spinning = spF || spR;
        gripF = spF ? 28 : (Mth.abs(alphaF) > S_PEAK[surf] ? 55 : 100);
        gripR = handbrake ? 15 : (spR ? 28 : (Mth.abs(vrl) > (au >> 2) + ONE ? 55 : 100));

        // 6. Суммарные силы, качение, воздух и интегрирование (полунеявный Эйлер)
        int fx = fxf + fxr;
        int fy = fyf + fyr;
        int mz = ((A8 * fyf) >> 8) - ((B8 * fyr) >> 8);

        int rollF = ((S_ROLL[surf] >> 4) * (G >> 4)) >> 8;
        if (u > 0) fx -= rollF < u * 40 ? rollF : u * 40;
        else if (u < 0) fx += rollF < -u * 40 ? rollF : -u * 40;
        // Воздух
        fx -= ((((u >> 8) * (au >> 8)) >> 8) * 32) >> 8;

        int dudt = fx + (((v >> 6) * (r >> 6)) >> 4);
        int dvdt = fy - (((u >> 6) * (r >> 6)) >> 4);
        u += ((dudt >> 5) * DT) >> 11;
        v += ((dvdt >> 5) * DT) >> 11;
        // r += (mz / k^2) * dt
        int drdt = ((mz >> 4) * (INV_K2 >> 4)) >> 8;
        r += ((drdt >> 5) * DT) >> 11;
        if (au < ONE / 2 && Mth.abs(v) < ONE / 2) {
            r -= r >> 2;
        }
        if (u0 > 0 && u < 0 && !rev) u = 0;
        else if (u0 < 0 && u > 0 && !gasKey) u = 0;

        ax = fx;
        ay = fy;
        hd += (r >> 4) * 3338;

        int sh = Mth.sin(hd);
        int ch = Mth.cos(hd);
        vx = (((u >> 4) * (sh >> 4)) >> 8) + (((v >> 4) * (ch >> 4)) >> 8);
        vz = (((u >> 4) * (ch >> 4)) >> 8) - (((v >> 4) * (sh >> 4)) >> 8);
        x += ((vx >> 5) * DT) >> 11;
        z += ((vz >> 5) * DT) >> 11;

        // 7. Коллизии со стенами, блоками и динамическими объектами
        if (hitTimer > 0) hitTimer--;
        if (shake > 0) shake--;
        hitImp = 0;
        updateCorners(sh, ch);
        collide(sh, ch);

        // 8. Шаг динамических объектов (манекены и бочки с трением)
        stepDyn();

        // 9. Визуальная подвеска (для 3D-камеры)
        int pt = Mth.clamp(-(((ax >> 4) * 786) >> 12), -6554, 6554);
        int rt = Mth.clamp(-(((ay >> 4) * 720) >> 12), -5600, 5600);
        pitchV += ((((pt - pitch) * 120 - pitchV * 20) >> 5) * DT) >> 11;
        pitch += ((pitchV >> 5) * DT) >> 11;
        rollV += ((((rt - roll) * 120 - rollV * 20) >> 5) * DT) >> 11;
        roll += ((rollV >> 5) * DT) >> 11;

        // 10. Следы шин и искры
        if ((handbrake || spinning || Mth.abs(v) > (au >> 2) + ONE) && (steps & 1) == 0 && (au > ONE || Mth.abs(v) > ONE)) {
            int scol = surf == Arena.S_ASPHALT ? 0x181A1E : surf == Arena.S_GRAVEL ? 0x5A4834 : 0x8CA2B8;
            addSkid(cx[2], cz[2], scol);
            addSkid(cx[3], cz[3], scol);
        }
        stepSparks();

        // 11. Секундомер 0..100 км/ч (27.78 м/с)
        if (!timing0100 && gasKey && u > ONE / 2 && u < 4 * ONE) {
            timing0100 = true;
            run0100Steps = 0;
        }
        if (timing0100) {
            run0100Steps++;
            if (u >= 2778 * ONE / 100) {
                best0100Ms = run0100Steps * 20;
                timing0100 = false;
            } else if (u < ONE / 4 || run0100Steps > 1200) {
                timing0100 = false;
            }
        }
    }

    private static int lateral(int al, int avail, int peak, int slide, int vl) {
        int a = al < 0 ? -al : al;
        int a8 = peak * 6;
        if (a > a8) a = a8;
        int xq = (a << 10) / (peak >> 6);
        int k;
        if (xq <= ONE) {
            k = ((xq >> 1) * ((2 * ONE - xq) >> 1)) >> 14;
        } else if (xq < 3 * ONE) {
            k = ONE - (((ONE - slide) * ((xq - ONE) >> 1)) >> 16);
        } else {
            k = slide;
        }
        int f = ((avail >> 4) * (k >> 4)) >> 8;
        int lim = (vl < 0 ? -vl : vl) * 24;
        if (f > lim) f = lim;
        return al > 0 ? -f : f;
    }

    // ==================== КОЛЛИЗИИ ====================

    private void collide(int sh, int ch) {
        if (collMode == COL_TELEPORT) {
            collideTeleport(sh, ch);
            return;
        }
        if (collMode == COL_CIRCLE) {
            collideCircle(sh, ch);
            return;
        }
        collideOBB(sh, ch);
    }

    /** Режим 2: Старое телепортирование центра машины от стен (для наглядного сравнения!). */
    private void collideTeleport(int sh, int ch) {
        Arena a = arena;
        int pad = 2 * ONE;
        boolean hit = false;
        int nx = 0, nz = 0;
        if (x < a.minX + pad) { x = a.minX + pad; nx = ONE; hit = true; }
        else if (x > a.maxX - pad) { x = a.maxX - pad; nx = -ONE; hit = true; }
        if (z < a.minZ + pad) { z = a.minZ + pad; nz = ONE; hit = true; }
        else if (z > a.maxZ - pad) { z = a.maxZ - pad; nz = -ONE; hit = true; }
        for (int i = 0; i < a.nObs; i++) {
            int x0 = a.ox0[i] - pad, x1 = a.ox1[i] + pad;
            int z0 = a.oz0[i] - pad, z1 = a.oz1[i] + pad;
            if (x > x0 && x < x1 && z > z0 && z < z1) {
                int dl = x - x0, dr2 = x1 - x, db = z - z0, dt2 = z1 - z;
                int m = Math.min(Math.min(dl, dr2), Math.min(db, dt2));
                if (m == dl) { x = x0; nx = -ONE; }
                else if (m == dr2) { x = x1; nx = ONE; }
                else if (m == db) { z = z0; nz = -ONE; }
                else { z = z1; nz = ONE; }
                hit = true;
            }
        }
        if (hit) {
            int vn = Mth.mul(vx, nx) + Mth.mul(vz, nz);
            if (vn < 0) {
                vx -= Mth.mul(nx, vn);
                vz -= Mth.mul(nz, vn);
                vx -= vx >> 3;
                vz -= vz >> 3;
                syncBodyVel(sh, ch);
                r >>= 1;
                recordHit(x, z, nx, nz, -vn);
            }
            updateCorners(sh, ch);
        }
    }

    /** Режим 1: Круг радиуса 1.55 м — быстрый импульс без момента вращения от углов. */
    private void collideCircle(int sh, int ch) {
        Arena a = arena;
        int rad = (ONE * 155) / 100;
        // Внешние стены
        if (x - rad < a.minX) resolvePoint(a.minX, z, ONE, 0, a.minX - (x - rad), false, sh, ch);
        if (x + rad > a.maxX) resolvePoint(a.maxX, z, -ONE, 0, (x + rad) - a.maxX, false, sh, ch);
        if (z - rad < a.minZ) resolvePoint(x, a.minZ, 0, ONE, a.minZ - (z - rad), false, sh, ch);
        if (z + rad > a.maxZ) resolvePoint(x, a.maxZ, 0, -ONE, (z + rad) - a.maxZ, false, sh, ch);
        // Блоки AABB (ближайшая точка)
        for (int i = 0; i < a.nObs; i++) {
            int qx = Mth.clamp(x, a.ox0[i], a.ox1[i]);
            int qz = Mth.clamp(z, a.oz0[i], a.oz1[i]);
            int dx = x - qx, dz = z - qz;
            int d = Mth.lenFast(dx, dz);
            if (d < rad) {
                int nx, nz, pen;
                if (d > 256) {
                    nx = Mth.div(dx, d);
                    nz = Mth.div(dz, d);
                    pen = rad - d;
                } else {
                    nx = ONE;
                    nz = 0;
                    pen = rad;
                }
                resolvePoint(qx, qz, nx, nz, pen, false, sh, ch);
            }
        }
        collideDynamics(sh, ch);
        updateCorners(sh, ch);
    }

    /**
     * Режим 0: Настоящая коллизия OBB (4 угла бампера) с импульсом, трением скольжения и моментом вращения!
     * Сначала быстрая broadphase-отсечка по BOUND_R, затем проверка 4 углов кузова.
     */
    private void collideOBB(int sh, int ch) {
        Arena a = arena;
        // 1. Внешние стены полигона: объединяем касающиеся углы одной стены в единый контакт (manifold),
        //    чтобы при ровном лобовом/бортовом ударе двумя углами не возникал паразитный отскок и разворот!
        if (resolveWallPlane(a.minX, ONE, 0, true, sh, ch)) updateCorners(sh, ch);
        if (resolveWallPlane(a.maxX, -ONE, 0, false, sh, ch)) updateCorners(sh, ch);
        if (resolveWallPlane(a.minZ, 0, ONE, true, sh, ch)) updateCorners(sh, ch);
        if (resolveWallPlane(a.maxZ, 0, -ONE, false, sh, ch)) updateCorners(sh, ch);

        // 2. Статические блоки AABB (broadphase -> 4 угла кузова + защита от протыкания угла блока в борт)
        for (int i = 0; i < a.nObs; i++) {
            int x0 = a.ox0[i], x1 = a.ox1[i], z0 = a.oz0[i], z1 = a.oz1[i];
            if (x + BOUND_R < x0 || x - BOUND_R > x1 || z + BOUND_R < z0 || z - BOUND_R > z1) {
                continue;
            }
            // Группируем проникшие углы кузова в усреднённый контакт с максимальной глубиной
            int cnt = 0, sumX = 0, sumZ = 0, bestPen = 0, bestNx = 0, bestNz = 0;
            for (int k = 0; k < 4; k++) {
                int px = cx[k], pz = cz[k];
                if (px > x0 && px < x1 && pz > z0 && pz < z1) {
                    int dl = px - x0, dr2 = x1 - px, db = pz - z0, dt2 = z1 - pz;
                    int nx, nz, pen;
                    if (dl <= dr2 && dl <= db && dl <= dt2) {
                        nx = -ONE; nz = 0; pen = dl;
                    } else if (dr2 <= db && dr2 <= dt2) {
                        nx = ONE; nz = 0; pen = dr2;
                    } else if (db <= dt2) {
                        nx = 0; nz = -ONE; pen = db;
                    } else {
                        nx = 0; nz = ONE; pen = dt2;
                    }
                    sumX += px;
                    sumZ += pz;
                    cnt++;
                    if (pen > bestPen) {
                        bestPen = pen;
                        bestNx = nx;
                        bestNz = nz;
                    }
                }
            }
            if (cnt > 0) {
                resolvePoint(sumX / cnt, sumZ / cnt, bestNx, bestNz, bestPen, true, sh, ch);
                updateCorners(sh, ch);
            }
            // Проверка 4 углов блока на проникновение в борт машины (если ударились боком об угол колонны)
            for (int k = 0; k < 4; k++) {
                int bx = (k & 1) == 0 ? x0 : x1;
                int bz = (k & 2) == 0 ? z0 : z1;
                int relX = bx - x, relZ = bz - z;
                int lf = Mth.mul(relX, sh) + Mth.mul(relZ, ch);
                int ls = Mth.mul(relX, ch) - Mth.mul(relZ, sh);
                int af = lf < 0 ? -lf : lf, as2 = ls < 0 ? -ls : ls;
                if (af < HL && as2 < HW) {
                    int pf = HL - af, ps = HW - as2;
                    int nx, nz, pen;
                    if (ps < pf) {
                        int sg = ls >= 0 ? -1 : 1;
                        nx = ch * sg;
                        nz = -sh * sg;
                        pen = ps;
                    } else {
                        int sg = lf >= 0 ? -1 : 1;
                        nx = sh * sg;
                        nz = ch * sg;
                        pen = pf;
                    }
                    resolvePoint(bx, bz, nx, nz, pen, true, sh, ch);
                    updateCorners(sh, ch);
                }
            }
        }
        // 3. Динамические объекты (конусы и машины-манекены)
        collideDynamics(sh, ch);
    }

    /** Усреднённый контакт всех углов кузова, вошедших в одну плоскость стены (без двойного отскока!). */
    private boolean resolveWallPlane(int limit, int nx, int nz, boolean isMin, int sh, int ch) {
        int cnt = 0, sumX = 0, sumZ = 0, maxPen = 0;
        for (int k = 0; k < 4; k++) {
            int coord = nx != 0 ? cx[k] : cz[k];
            int pen = isMin ? (limit - coord) : (coord - limit);
            if (pen > 0) {
                sumX += cx[k];
                sumZ += cz[k];
                cnt++;
                if (pen > maxPen) {
                    maxPen = pen;
                }
            }
        }
        if (cnt == 0) {
            return false;
        }
        resolvePoint(sumX / cnt, sumZ / cnt, nx, nz, maxPen, true, sh, ch);
        return true;
    }

    /**
     * Импульсный отклик в точке контакта (px, pz) с нормалью (nx, nz) наружу от препятствия и глубиной pen.
     * Считает: выталкивание (без телепорта), нормальный импульс jn (с учётом момента инерции k^2),
     * трение скольжения Кулона jt вдоль стены и разворот кузова (r x J) / k^2!
     */
    private void resolvePoint(int px, int pz, int nx, int nz, int pen, boolean angular, int sh, int ch) {
        // 1. Плавное позиционное выталкивание (slop = 1 см)
        int corr = pen > 655 ? (pen * 9) / 10 : pen;
        x += Mth.mul(nx, corr);
        z += Mth.mul(nz, corr);

        // Плечо рычага r = p - center
        int rx = px - x, rz = pz - z;
        // Скорость точки контакта: v_p = v + omega x r (в наших осях +r = вправо: dvx = +r*rz, dvz = -r*rx)
        int vpx = vx + (angular ? Mth.mul(r, rz) : 0);
        int vpz = vz - (angular ? Mth.mul(r, rx) : 0);

        // Проекция на нормаль (vn < 0 -> сближение)
        int vn = Mth.mul(vpx, nx) + Mth.mul(vpz, nz);
        if (vn >= 0) {
            return;
        }

        // Знаменатель эффективной массы: 1 + (r x n)^2 / k^2
        int rn = angular ? (Mth.mul(rz, nx) - Mth.mul(rx, nz)) : 0;
        int denom = ONE + (angular ? Mth.mul(Mth.mul(rn, rn), INV_K2) : 0);
        int e = (ONE * bouncePct) / 100;
        // При слабом касании (< 1.5 м/с) гасим отскок, чтобы машина не «дрожала» у стены
        if (-vn < (ONE * 3) / 2) {
            e = 0;
        }
        int jn = Mth.div(-Mth.mul(ONE + e, vn), denom);

        // Касательный вектор t = (-nz, nx) и трение скольжения Кулона вдоль стены
        int tx = -nz, tz = nx;
        int vt = Mth.mul(vpx, tx) + Mth.mul(vpz, tz);
        int rt = angular ? (Mth.mul(rz, tx) - Mth.mul(rx, tz)) : 0;
        int denomT = ONE + (angular ? Mth.mul(Mth.mul(rt, rt), INV_K2) : 0);
        int jt = Mth.div(-vt, denomT);
        int maxJt = (jn * wallFricPct) / 100;
        jt = Mth.clamp(jt, -maxJt, maxJt);

        // Суммарный импульс J = jn*n + jt*t
        int jx = Mth.mul(nx, jn) + Mth.mul(tx, jt);
        int jz = Mth.mul(nz, jn) + Mth.mul(tz, jt);
        vx += jx;
        vz += jz;

        // Угловой импульс: dr = (r x J) / k^2 * spinPct
        if (angular && spinPct > 0) {
            int torque = Mth.mul(rz, jx) - Mth.mul(rx, jz);
            int drImp = Mth.mul(torque, INV_K2);
            r += (drImp * spinPct) / 100;
            r = Mth.clamp(r, -8 * ONE, 8 * ONE);
        }
        syncBodyVel(sh, ch);
        if (jn > ONE / 3) {
            recordHit(px, pz, nx, nz, jn);
        }
    }

    /** Коллизия игрока с динамическими конусами и машинами-манекенами (обмен импульсом!). */
    private void collideDynamics(int sh, int ch) {
        Arena a = arena;
        int carR = (ONE * 160) / 100;
        for (int i = 0; i < a.nDyn; i++) {
            int sumR = carR + a.drad[i];
            int ddx = x - a.dx[i], ddz = z - a.dz[i];
            if (Mth.abs(ddx) > sumR || Mth.abs(ddz) > sumR) {
                continue;
            }
            int d = Mth.lenFast(ddx, ddz);
            if (d >= sumR || d < 64) {
                continue;
            }
            int nx = Mth.div(ddx, d), nz = Mth.div(ddz, d);
            int pen = sumR - d;
            int invM2 = a.dInvM[i];
            int invSum = ONE + invM2;
            // Расталкивание пропорционально обратным массам
            int p1 = Mth.div(pen, invSum);
            int p2 = pen - p1;
            x += Mth.mul(nx, p1);
            z += Mth.mul(nz, p1);
            a.dx[i] -= Mth.mul(nx, p2);
            a.dz[i] -= Mth.mul(nz, p2);

            // Относительная скорость сближения
            int rvx = vx - a.dvx[i], rvz = vz - a.dvz[i];
            int vn = Mth.mul(rvx, nx) + Mth.mul(rvz, nz);
            if (vn < 0) {
                int e = (ONE * bouncePct) / 100;
                int j = Mth.div(-Mth.mul(ONE + e, vn), invSum);
                vx += Mth.mul(nx, j);
                vz += Mth.mul(nz, j);
                a.dvx[i] -= Mth.mul(nx, Mth.mul(j, invM2));
                a.dvz[i] -= Mth.mul(nz, Mth.mul(j, invM2));
                // Небольшой разворот манекена и игрока при нецентральном ударе
                int cross = Mth.mul(ddz, vx) - Mth.mul(ddx, vz);
                a.dr[i] += Mth.clamp(cross >> 3, -5 * ONE, 5 * ONE);
                if (a.dKind[i] == 1) {
                    r -= Mth.clamp(cross >> 5, -3 * ONE, 3 * ONE);
                }
                syncBodyVel(sh, ch);
                if (j > ONE / 2) {
                    recordHit(a.dx[i] + Mth.mul(nx, a.drad[i]), a.dz[i] + Mth.mul(nz, a.drad[i]), nx, nz, j);
                }
            }
        }
    }

    private void stepDyn() {
        Arena a = arena;
        for (int i = 0; i < a.nDyn; i++) {
            a.dx[i] += ((a.dvx[i] >> 5) * DT) >> 11;
            a.dz[i] += ((a.dvz[i] >> 5) * DT) >> 11;
            a.dhd[i] += (a.dr[i] >> 4) * 3338;
            // Трение о землю
            a.dvx[i] -= a.dvx[i] >> 4;
            a.dvz[i] -= a.dvz[i] >> 4;
            a.dr[i] -= a.dr[i] >> 4;
            // Отскок динамики от стен арены
            int rr = a.drad[i];
            if (a.dx[i] < a.minX + rr) { a.dx[i] = a.minX + rr; a.dvx[i] = -a.dvx[i] >> 1; }
            else if (a.dx[i] > a.maxX - rr) { a.dx[i] = a.maxX - rr; a.dvx[i] = -a.dvx[i] >> 1; }
            if (a.dz[i] < a.minZ + rr) { a.dz[i] = a.minZ + rr; a.dvz[i] = -a.dvz[i] >> 1; }
            else if (a.dz[i] > a.maxZ - rr) { a.dz[i] = a.maxZ - rr; a.dvz[i] = -a.dvz[i] >> 1; }
        }
    }

    private void syncBodyVel(int sh, int ch) {
        u = Mth.mul(vx, sh) + Mth.mul(vz, ch);
        v = Mth.mul(vx, ch) - Mth.mul(vz, sh);
    }

    private void recordHit(int px, int pz, int nx, int nz, int imp) {
        if (imp > hitImp) {
            hitImp = imp;
            lastHitImp = imp;
            hitX = px;
            hitZ = pz;
            hitNx = nx;
            hitNz = nz;
            hitTimer = 28;
            shake = Math.min(14, 3 + (imp >> 15));
            totalHits++;
        }
        // Выбросить 4 искры вдоль касательной стены
        int nsp = imp > 4 * ONE ? 5 : 2;
        for (int k = 0; k < nsp; k++) {
            rng = rng * 1103515245 + 12345;
            int idx = spNext;
            if (++spNext >= MAX_SPARK) spNext = 0;
            spX[idx] = px;
            spZ[idx] = pz;
            int rnd1 = ((rng >>> 16) & 511) - 256;
            int rnd2 = ((rng >>> 8) & 255);
            spVx[idx] = (vx >> 1) + Mth.mul(nx, rnd2 * 140) + rnd1 * 240;
            spVz[idx] = (vz >> 1) + Mth.mul(nz, rnd2 * 140) - rnd1 * 240;
            spLife[idx] = 10 + (rnd2 & 7);
        }
    }

    void addSkid(int px, int pz, int col) {
        skX[skHead] = px;
        skZ[skHead] = pz;
        skCol[skHead] = col;
        if (++skHead >= MAX_SKID) skHead = 0;
        if (skCount < MAX_SKID) skCount++;
    }

    void emitTestHit(int px, int pz) {
        recordHit(px, pz, 0, ONE, 5 * ONE);
    }

    private void stepSparks() {
        for (int i = 0; i < MAX_SPARK; i++) {
            if (spLife[i] > 0) {
                spLife[i]--;
                spX[i] += ((spVx[i] >> 5) * DT) >> 11;
                spZ[i] += ((spVz[i] >> 5) * DT) >> 11;
                spVx[i] -= spVx[i] >> 4;
                spVz[i] -= spVz[i] >> 4;
            }
        }
    }

    // ==================== Телеметрия ====================

    public int kmh() {
        int s = Mth.lenFast(u, v);
        // Чистый 32-битный int без long (безопасно до >1000 м/с)
        return ((s >> 4) * 36) / (10 * (ONE >> 4));
    }

    /** Угол заноса (увода кузова) в градусах 0..90. */
    public int slipDeg() {
        int au = Mth.abs(u), av = Mth.abs(v);
        if (au + av < ONE) return 0;
        if (au < ONE / 4) return 90;
        // atan(av/au) в градусах (аппроксимация в int)
        int t = (av * 57) / (au > 1 ? au : 1);
        return t > 90 ? 90 : t;
    }

    /** Боковая перегрузка в десятых долях g (например, 12 = 1.2g). */
    public int latG10() {
        return (Mth.abs(ay) * 10) / G;
    }

    /** Отпечаток состояния для проверки детерминизма (0 аллокаций, без new int[]). */
    public int crc() {
        int h = 0x811C9DC5;
        h = (h ^ x) * 16777619;
        h = (h ^ z) * 16777619;
        h = (h ^ hd) * 16777619;
        h = (h ^ u) * 16777619;
        h = (h ^ v) * 16777619;
        h = (h ^ r) * 16777619;
        h = (h ^ vx) * 16777619;
        h = (h ^ vz) * 16777619;
        h = (h ^ gear) * 16777619;
        h = (h ^ totalHits) * 16777619;
        h = (h ^ arena.dx[0]) * 16777619;
        h = (h ^ arena.dz[0]) * 16777619;
        return h;
    }
}
