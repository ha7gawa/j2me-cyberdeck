package games.orbit;

/**
 * Симуляция звёздной системы (50 Гц, 100% 16.16, 0 float, 0 new в step()):
 * - честная 2D-гравитация a = -GM * r / |r|^3 (полунеявный Эйлер с точным остатком);
 * - предсказание траектории орбиты (Ap, Pe, точка сближения со станцией для манёвра Гомана);
 * - 4 орбитальные станции с разными ценами на 5 товаров, верфью, заправкой и контрактами;
 * - пираты с ИИ, астероиды, лазеры, трофейные контейнеры и частицы взрывов.
 */
final class World {
    static final int HZ = 50;
    static final int STEP_MS = 20;

    /** Гравитационный параметр центральной планеты (u^3 / s^2). */
    static final int GM = 27000;
    /** (GM * 2^32) / HZ — константа для точного шага гравитации без переполнения. */
    static final long GM_DT_32 = (((long) GM) << 32) / HZ;

    /** Радиус планеты (в усл. км) и граница атмосферы. */
    static final int R_PLANET = 45;
    static final int R_PLANET_FX = R_PLANET * Fx.ONE;
    static final int R_ATMO_FX = 52 * Fx.ONE;
    /** Зона стыковки и допустимая относительная скорость стыковки. */
    static final int DOCK_DIST_FX = 32 * Fx.ONE;
    static final int DOCK_VEL_FX = 14 * Fx.ONE;

    // Станции
    static final int ST_N = 4;
    static final String[] ST_NAME = {"Заря-1", "Кориолис-2", "Пояс-3", "Рубеж-4"};
    static final String[] ST_ROLE = {"Наука", "Торговля", "Шахты", "Форпост"};
    static final int[] ST_RAD = {120, 210, 320, 450};
    static final int[] ST_COL = {0x40E8FF, 0xFFD040, 0xFF8830, 0xFF4858};
    static final boolean[] ST_CORIOLIS = {true, true, false, false};

    // Товары (5 шт.)
    static final int GOOD_N = 5;
    static final String[] GOOD_NAME = {"Руда", "Топливо", "Чипы", "Медик.", "Изотопы"};
    static final String[] GOOD_PICKED = {
        "ПОДОБРАНО: РУДА", "ПОДОБРАНО: ТОПЛИВО", "ПОДОБРАНО: ЧИПЫ",
        "ПОДОБРАНО: МЕДИК.", "ПОДОБРАНО: ИЗОТОПЫ"
    };
    static final int[] BASE_PRICE = {20, 36, 62, 86, 132};
    // Множители цены в % для [станция][товар]
    static final int[][] PRICE_PCT = {
        {165, 105,  68,  72, 125}, // Заря-1: покупает руду дорого, дешёвые чипы/медикаменты
        {115,  72, 128, 100, 110}, // Кориолис-2: дешёвое топливо, хорошие цены на чипы
        { 58, 118, 145, 150,  68}, // Пояс-3: дешёвая руда и изотопы, дорогие медикаменты/чипы
        { 95, 140, 115, 155, 152}  // Рубеж-4: дорого покупает изотопы, медикаменты, топливо
    };

    // Апгрейды (5 шт., уровни 1..4)
    static final int UPG_N = 5;
    static final int UPG_MAX = 4;
    static final int U_ENG = 0, U_TANK = 1, U_SHD = 2, U_LAS = 3, U_CARGO = 4;
    static final String[] UPG_NAME = {"Двигатель", "Бак", "Щит", "Лазер", "Трюм"};
    static final int[][] UPG_COST = {
        {0, 160, 360, 720},
        {0, 120, 280, 560},
        {0, 150, 340, 680},
        {0, 180, 400, 800},
        {0, 140, 320, 640}
    };
    static final int[] TANK_CAP = {120, 180, 260, 360};
    static final int[] SHD_CAP = {60, 95, 135, 185};
    static final int[] LAS_DMG = {16, 24, 34, 48};
    static final int[] CARGO_CAP = {8, 14, 22, 32};
    static final int[] ENG_THR = {12 * Fx.ONE, 16 * Fx.ONE, 21 * Fx.ONE, 27 * Fx.ONE}; // уск. u/s^2

    // Контракты
    static final int M_NONE = 0, M_DELIVER = 1, M_BOUNTY = 2, M_ORBIT = 3;

    // Биты управления
    static final int K_LEFT = 1;
    static final int K_RIGHT = 2;
    static final int K_UP = 4;
    static final int K_DOWN = 8;
    static final int K_FIRE = 16;
    static final int K_THR_UP = 32;
    static final int K_THR_DN = 64;
    static final int K_SAS = 128;

    // Состояние игрока (16.16)
    int px, py, pz;
    int vx, vy, vz;
    private int remX, remY, remZ; // точные остатки для 50 Гц Эйлера
    int yaw;    // 0..1023
    int pitch;  // -180..+180
    int roll;   // визуальный крен -96..+96
    int throttle; // 0..100
    boolean burning;

    int hull, maxHull = 100;
    int shield;
    int fuel; // 16.16 единиц топлива (отображается целой частью)
    int credits;
    final int[] upg = new int[UPG_N]; // 1..4
    final int[] cargo = new int[GOOD_N];
    int fireCd;
    int laserVis; // тиков показа луча
    int hitFlash;
    int shdRegenTick;

    // Выбор цели: 0..3 = станции, 4..7 = пираты (индекс target - 4)
    int target;
    int warp = 1; // 1, 4, 16 (только на карте)
    boolean mapMode;
    boolean docked;
    int dockedSt;

    // Станции на круговых орбитах
    final int[] stAng = new int[ST_N];     // в формате Q12 (угол 0..1023 << 12) для плавного вращения
    final int[] stOmega = new int[ST_N];   // шаг угла в Q12 за 1 тик (1/50 с)
    final int[] stX = new int[ST_N];
    final int[] stY = new int[ST_N];
    final int[] stVx = new int[ST_N];
    final int[] stVy = new int[ST_N];
    final int[] stSpin = new int[ST_N];    // собственное вращение модели
    final int[][] prices = new int[ST_N][GOOD_N];

    // Предсказанная орбита (KSP)
    static final int PRED_N = 64;
    final int[] predX = new int[PRED_N];
    final int[] predY = new int[PRED_N];
    int predLen;
    int predAp;       // апогей (высота над планетой, целые км)
    int predPe;       // перигей (высота над планетой, целые км; <0 = падение!)
    int apX, apY;
    int peX, peY;
    boolean predCrash;
    int encDist;      // мин. сближение с целевой станцией (км, 9999 если нет)
    int encX, encY;
    int encStX, encStY;
    int curAlt;       // текущая высота над планетой (км)
    int curSpeed;     // текущая орбитальная скорость (16.16)
    private int predTick;

    // Пираты (пул из 4)
    static final int PIR_N = 4;
    final boolean[] pirAlive = new boolean[PIR_N];
    final int[] pirX = new int[PIR_N];
    final int[] pirY = new int[PIR_N];
    final int[] pirZ = new int[PIR_N];
    final int[] pirVx = new int[PIR_N];
    final int[] pirVy = new int[PIR_N];
    final int[] pirYaw = new int[PIR_N];
    final int[] pirHp = new int[PIR_N];
    final int[] pirMaxHp = new int[PIR_N];
    final int[] pirCd = new int[PIR_N];
    final int[] pirBounty = new int[PIR_N];
    int pirSpawnTimer;

    // Астероиды (пояс вокруг r=285..355)
    static final int AST_N = 10;
    final boolean[] astAlive = new boolean[AST_N];
    final int[] astAng = new int[AST_N]; // Q12
    final int[] astRad = new int[AST_N];
    final int[] astX = new int[AST_N];
    final int[] astY = new int[AST_N];
    final int[] astZ = new int[AST_N];
    final int[] astSpin = new int[AST_N];
    final int[] astHp = new int[AST_N];

    // Трофейные контейнеры (пул из 4)
    static final int CRATE_N = 4;
    final boolean[] crateAlive = new boolean[CRATE_N];
    final int[] crateX = new int[CRATE_N];
    final int[] crateY = new int[CRATE_N];
    final int[] crateZ = new int[CRATE_N];
    final int[] crateGood = new int[CRATE_N];
    final int[] crateTtl = new int[CRATE_N];

    // Снаряды (пул из 16)
    static final int BOLT_N = 16;
    final boolean[] boltAlive = new boolean[BOLT_N];
    final boolean[] boltPlayer = new boolean[BOLT_N];
    final int[] boltX = new int[BOLT_N];
    final int[] boltY = new int[BOLT_N];
    final int[] boltZ = new int[BOLT_N];
    final int[] boltVx = new int[BOLT_N];
    final int[] boltVy = new int[BOLT_N];
    final int[] boltVz = new int[BOLT_N];
    final int[] boltTtl = new int[BOLT_N];

    // Частицы взрывов (пул из 24)
    static final int PART_N = 24;
    final int[] partX = new int[PART_N];
    final int[] partY = new int[PART_N];
    final int[] partZ = new int[PART_N];
    final int[] partVx = new int[PART_N];
    final int[] partVy = new int[PART_N];
    final int[] partVz = new int[PART_N];
    final int[] partTtl = new int[PART_N];
    final int[] partCol = new int[PART_N];

    // Активный контракт и 3 предложения текущей станции
    int misType;
    int misTargetSt;
    int misGood;
    int misNeed;
    int misDone;
    int misReward;
    int misApMin;
    int misPeMin;
    int misHoldTicks;

    final int[] offType = new int[3];
    final int[] offTargetSt = new int[3];
    final int[] offGood = new int[3];
    final int[] offNeed = new int[3];
    final int[] offReward = new int[3];
    final int[] offApMin = new int[3];
    final int[] offPeMin = new int[3];

    // Статистика и события (сообщения - константные строки, 0 new в step!)
    int tick;
    int rng = 0x5A3C91E7;
    int marketSeed = 17;
    int missionsDone;
    int piratesKilled;
    int totalProfit;

    String banner;
    String bannerSuffix;
    int bannerVal;
    boolean bannerHasVal;
    int bannerT;
    int bannerCol;

    World() {
        // Предвычисляем угловую скорость станций: omega_rad/s = sqrt(GM / r^3)
        // В единицах 1024/круг << 12 за 1/50 с: omega_q12 = (v_circ / r) * (1024 / 2pi) * 4096 / 50
        // 1024 * 4096 / (2*pi*50) = 13351.83 -> 13352
        for (int i = 0; i < ST_N; i++) {
            int r = ST_RAD[i];
            int vFx = Fx.sqrtFx(Fx.div(GM * Fx.ONE, r * Fx.ONE));
            // omega_q12 = (v_phys * 13352) / r = (vFx * 13352) / (r * 65536)
            stOmega[i] = (int) ((((long) vFx) * 13352L) / (((long) r) << 16));
        }
        reset();
    }

    int nextRng() {
        int x = rng;
        x ^= x << 13;
        x ^= x >>> 17;
        x ^= x << 5;
        rng = x;
        return x & 0x7FFFFFFF;
    }

    /** Новая игра: корабль на стабильной низкой орбите рядом с «Заря-1». */
    void reset() {
        tick = 0;
        rng = 0x5A3C91E7;
        marketSeed = 17;
        credits = 250;
        for (int i = 0; i < UPG_N; i++) {
            upg[i] = 1;
        }
        for (int i = 0; i < GOOD_N; i++) {
            cargo[i] = 0;
        }
        maxHull = 100;
        hull = maxHull;
        shield = maxShield();
        fuel = maxFuel() * Fx.ONE;
        throttle = 0;
        burning = false;
        warp = 1;
        mapMode = false;
        docked = false;
        dockedSt = 0;
        target = 0;
        missionsDone = 0;
        piratesKilled = 0;
        totalProfit = 0;
        misType = M_NONE;
        misHoldTicks = 0;
        fireCd = 0;
        laserVis = 0;
        hitFlash = 0;
        pirSpawnTimer = 18 * HZ;

        // Расставляем станции по орбитам
        stAng[0] = 60 << 12;
        stAng[1] = 310 << 12;
        stAng[2] = 640 << 12;
        stAng[3] = 880 << 12;
        updateStations(false);

        // Корабль ставим рядом с Заря-1 в круговой орбите, носом на неё!
        placeNearStation(0, -14);

        // Очищаем динамические пулы
        for (int i = 0; i < PIR_N; i++) {
            pirAlive[i] = false;
        }
        for (int i = 0; i < CRATE_N; i++) {
            crateAlive[i] = false;
        }
        for (int i = 0; i < BOLT_N; i++) {
            boltAlive[i] = false;
        }
        for (int i = 0; i < PART_N; i++) {
            partTtl[i] = 0;
        }
        initAsteroids();
        refreshPrices();
        generateOffers(0);
        predictOrbit();
        showBanner("ОРБИТА ЗАРЯ-1. [5] СТЫКОВКА", 0x60F8FF, 180);
    }

    void initAsteroids() {
        for (int i = 0; i < AST_N; i++) {
            astAlive[i] = true;
            astAng[i] = ((i * 102 + (nextRng() % 50)) & Fx.ANG_MASK) << 12;
            astRad[i] = 285 + (nextRng() % 70);
            astZ[i] = ((nextRng() % 25) - 12) * Fx.ONE;
            astSpin[i] = nextRng() & Fx.ANG_MASK;
            astHp[i] = 30;
        }
        updateAsteroids(false);
    }

    /** Поставить корабль на круговую орбиту рядом со станцией st (offsetAng в единицах 1024). */
    void placeNearStation(int st, int offsetAng) {
        int a = ((stAng[st] >> 12) + offsetAng) & Fx.ANG_MASK;
        int r = ST_RAD[st];
        px = r * Fx.cos(a);
        py = r * Fx.sin(a);
        pz = 0;
        remX = 0;
        remY = 0;
        remZ = 0;
        int vCirc = Fx.sqrtFx(Fx.div(GM * Fx.ONE, r * Fx.ONE));
        // Касательная скорость (против часовой стрелки: a + 256)
        vx = Fx.mul(vCirc, Fx.cos(a + Fx.ANG_QTR));
        vy = Fx.mul(vCirc, Fx.sin(a + Fx.ANG_QTR));
        vz = 0;
        // Направляем нос на станцию
        yaw = Fx.atan2(stY[st] - py, stX[st] - px);
        pitch = 0;
        roll = 0;
        throttle = 0;
    }

    int maxFuel() {
        return TANK_CAP[upg[U_TANK] - 1];
    }

    int maxShield() {
        return SHD_CAP[upg[U_SHD] - 1];
    }

    int laserDamage() {
        return LAS_DMG[upg[U_LAS] - 1];
    }

    int cargoCap() {
        return CARGO_CAP[upg[U_CARGO] - 1];
    }

    int cargoUsed() {
        int s = 0;
        for (int i = 0; i < GOOD_N; i++) {
            s += cargo[i];
        }
        return s;
    }

    int engineThrust() {
        return ENG_THR[upg[U_ENG] - 1];
    }

    void showBanner(String s, int col, int ticks) {
        banner = s;
        bannerHasVal = false;
        bannerSuffix = null;
        bannerCol = col;
        bannerT = ticks;
    }

    void showBannerVal(String prefix, int val, String suffix, int col, int ticks) {
        banner = prefix;
        bannerVal = val;
        bannerHasVal = true;
        bannerSuffix = suffix;
        bannerCol = col;
        bannerT = ticks;
    }

    void refreshPrices() {
        int s = marketSeed;
        for (int st = 0; st < ST_N; st++) {
            for (int g = 0; g < GOOD_N; g++) {
                s = (s * 1103515245 + 12345) & 0x7FFFFFFF;
                int jitter = ((s >> 16) % 15) - 7; // -7..+7 %
                int pct = PRICE_PCT[st][g] + jitter;
                int p = (BASE_PRICE[g] * pct + 50) / 100;
                if (p < 6) {
                    p = 6;
                }
                prices[st][g] = p;
            }
        }
    }

    void generateOffers(int st) {
        // 0: Доставка груза на другую станцию
        int dst = (st + 1 + (nextRng() % (ST_N - 1))) % ST_N;
        int gd = nextRng() % GOOD_N;
        int cnt = 2 + (nextRng() % 4);
        offType[0] = M_DELIVER;
        offTargetSt[0] = dst;
        offGood[0] = gd;
        offNeed[0] = cnt;
        offReward[0] = 110 + cnt * 28 + Fx.abs(ST_RAD[dst] - ST_RAD[st]) / 2;
        offApMin[0] = 0;
        offPeMin[0] = 0;

        // 1: Охота на пиратов
        int kills = 1 + (st >= 2 ? 1 : 0);
        offType[1] = M_BOUNTY;
        offTargetSt[1] = st;
        offGood[1] = 0;
        offNeed[1] = kills;
        offReward[1] = 160 * kills + st * 45;
        offApMin[1] = 0;
        offPeMin[1] = 0;

        // 2: Орбитальный манёвр Ap / Pe (обучает гомановскому переходу!)
        int alt1 = ST_RAD[(st + 1) % ST_N] - R_PLANET;
        int alt2 = ST_RAD[st] - R_PLANET;
        int peReq = (alt1 < alt2 ? alt1 : alt2) - 10;
        int apReq = (alt1 > alt2 ? alt1 : alt2) + 25;
        if (peReq < 55) {
            peReq = 55;
        }
        offType[2] = M_ORBIT;
        offTargetSt[2] = st;
        offGood[2] = 0;
        offNeed[2] = 1;
        offReward[2] = 180 + (apReq - peReq);
        offApMin[2] = apReq;
        offPeMin[2] = peReq;
    }

    /** Один физический шаг 1/50 с (0 new!). */
    void step(int keys) {
        if (docked) {
            return;
        }
        tick++;
        if (bannerT > 0) {
            bannerT--;
        }
        if (hitFlash > 0) {
            hitFlash--;
        }
        if (laserVis > 0) {
            laserVis--;
        }
        if (fireCd > 0) {
            fireCd--;
        }

        // 1. Обновление станций и астероидов
        updateStations(true);
        updateAsteroids(true);

        // 2. Управление кораблём (при warp > 1 на карте управление приглушается, ручной огонь сбрасывает warp)
        int turnRate = 7 + upg[U_ENG]; // угловых единиц за шаг (~3 град/шаг = 150 град/с)
        int targetRoll = 0;
        if ((keys & K_LEFT) != 0) {
            yaw = (yaw + turnRate) & Fx.ANG_MASK;
            targetRoll = -64;
        } else if ((keys & K_RIGHT) != 0) {
            yaw = (yaw - turnRate) & Fx.ANG_MASK;
            targetRoll = 64;
        }
        roll += (targetRoll - roll) >> 2;

        boolean mapForwardBurn = false;
        boolean mapBrakeBurn = false;
        if (mapMode) {
            // На орбитальной карте: 2 - тяга вперёд, 8 - тормоз (ретроград)
            if ((keys & K_UP) != 0) {
                mapForwardBurn = true;
                warp = 1;
            } else if ((keys & K_DOWN) != 0) {
                mapBrakeBurn = true;
                warp = 1;
            }
            // В режиме карты плавно выравниваем тангаж к плоскости эклиптики
            if (pitch > 0) {
                pitch = pitch > 4 ? pitch - 4 : 0;
            } else if (pitch < 0) {
                pitch = pitch < -4 ? pitch + 4 : 0;
            }
        } else {
            // В 3D кокпите: 2/8 — тангаж
            if ((keys & K_UP) != 0) {
                pitch = Fx.clamp(pitch + 5, -170, 170);
            } else if ((keys & K_DOWN) != 0) {
                pitch = Fx.clamp(pitch - 5, -170, 170);
            }
        }

        if ((keys & K_THR_UP) != 0) {
            throttle = Fx.clamp(throttle + 4, 0, 100);
            warp = 1;
        }
        if ((keys & K_THR_DN) != 0) {
            throttle = Fx.clamp(throttle - 4, 0, 100);
        }

        // Клавиша 7 — SAS: выровнять скорость по цели (если рядом) или повернуть на ретроград
        if ((keys & K_SAS) != 0) {
            warp = 1;
            applySas();
        }

        // 3. Тяга двигателя (если есть топливо)
        burning = false;
        int effThr = mapForwardBurn ? 100 : throttle;
        if (mapBrakeBurn && fuel > 0) {
            // Торможение по ретрограду
            int spd = Fx.hypot2(vx, vy);
            if (spd > Fx.ONE / 4) {
                int retroAng = Fx.atan2(-vy, -vx);
                int diff = Fx.angDiff(retroAng, yaw);
                yaw = (yaw + Fx.clamp(diff, -14, 14)) & Fx.ANG_MASK;
                int dv = engineThrust() / HZ;
                vx -= (int) (((long) dv * vx) / spd);
                vy -= (int) (((long) dv * vy) / spd);
                consumeFuel(100);
                burning = true;
            }
        } else if (effThr > 0 && fuel > 0) {
            int thr = (engineThrust() * effThr) / 100;
            int dv = thr / HZ;
            int cp = Fx.cos(pitch);
            int ax = Fx.mul(Fx.mul(dv, cp), Fx.cos(yaw));
            int ay = Fx.mul(Fx.mul(dv, cp), Fx.sin(yaw));
            int az = Fx.mul(dv, Fx.sin(pitch));
            vx += ax;
            vy += ay;
            vz += az;
            consumeFuel(effThr);
            burning = true;
        }

        // 4. Честная 2D-гравитация 16.16 (a = -GM * r / |r|^3, полунеявный Эйлер 50 Гц)
        long r2Fx = (((long) px * px) + ((long) py * py)) >> Fx.SHIFT;
        if (r2Fx < (long) Fx.ONE * 16) {
            r2Fx = (long) Fx.ONE * 16;
        }
        long rFx = Fx.isqrt(r2Fx << Fx.SHIFT);
        long ux = (((long) px) << Fx.SHIFT) / rFx;
        long uy = (((long) py) << Fx.SHIFT) / rFx;
        long dvMag = (GM_DT_32 + (r2Fx >> 1)) / r2Fx;
        vx -= (int) ((dvMag * ux) >> Fx.SHIFT);
        vy -= (int) ((dvMag * uy) >> Fx.SHIFT);

        // Плавное возвращение по оси Z к плоскости эклиптики (чтобы не потеряться вертикально)
        vz -= pz >> 9;
        vz -= vz >> 5;

        // Точное интегрирование позиции с остатком (0 дрейфа на 50 Гц)
        remX += vx;
        int dx = remX / HZ;
        remX -= dx * HZ;
        px += dx;

        remY += vy;
        int dy = remY / HZ;
        remY -= dy * HZ;
        py += dy;

        remZ += vz;
        int dz = remZ / HZ;
        remZ -= dz * HZ;
        pz += dz;
        pz = Fx.clamp(pz, -45 * Fx.ONE, 45 * Fx.ONE);

        curAlt = (int) (rFx >> Fx.SHIFT) - R_PLANET;
        curSpeed = Fx.hypot2(vx, vy);

        // Проверка падения на планету или улёта за край системы
        if (rFx < R_PLANET_FX) {
            rescueShip("КРУШЕНИЕ НА ПЛАНЕТЕ! ЭВАКУАЦИЯ");
            return;
        } else if (rFx < R_ATMO_FX) {
            // Атмосферное торможение + нагрев щитов
            vx -= vx >> 7;
            vy -= vy >> 7;
            if ((tick & 7) == 0) {
                damagePlayer(2);
                if (hull <= 0) {
                    return;
                }
            }
        } else if (rFx > 720L * Fx.ONE) {
            // За краем системы — плавный разворот обратно
            vx -= (int) ((ux * 4096L) >> Fx.SHIFT);
            vy -= (int) ((uy * 4096L) >> Fx.SHIFT);
        }

        // 5. Огонь лазера игрока
        if ((keys & K_FIRE) != 0 && !mapMode && fireCd == 0) {
            firePlayerLaser();
        }

        // 6. Регенерация щита
        if (shield < maxShield()) {
            shdRegenTick++;
            int rate = 24 - upg[U_SHD] * 3;
            if (shdRegenTick >= rate) {
                shdRegenTick = 0;
                shield++;
            }
        }

        // 7. Обновление пиратов, снарядов, контейнеров и частиц
        updatePirates();
        updateBolts();
        updateCrates();
        updateParticles();

        // 8. Предсказание орбиты (раз в 5 тиков или при тяге) и проверка орбитального контракта
        predTick++;
        if (burning || predTick >= 6) {
            predTick = 0;
            predictOrbit();
        }
        checkOrbitMission();
    }

    private void consumeFuel(int thrPct) {
        // Расход: ~1.5 ед/сек при 100% тяге
        int use = (Fx.ONE * thrPct) / (HZ * 65);
        if (use < 1) {
            use = 1;
        }
        fuel -= use;
        if (fuel < 0) {
            fuel = 0;
            throttle = 0;
            showBanner("ТОПЛИВО НА ИСХОДЕ!", 0xFF6040, 90);
        }
    }

    private void applySas() {
        int tx, ty, tvx, tvy;
        boolean hasTarget = false;
        if (target < ST_N) {
            tx = stX[target];
            ty = stY[target];
            tvx = stVx[target];
            tvy = stVy[target];
            hasTarget = true;
        } else {
            int pi = target - ST_N;
            if (pi >= 0 && pi < PIR_N && pirAlive[pi]) {
                tx = pirX[pi];
                ty = pirY[pi];
                tvx = pirVx[pi];
                tvy = pirVy[pi];
                hasTarget = true;
            } else {
                tx = 0;
                ty = 0;
                tvx = 0;
                tvy = 0;
            }
        }
        if (hasTarget && Fx.hypot2(tx - px, ty - py) < 90 * Fx.ONE) {
            // Рядом с целью: выравниваем относительную скорость!
            int dvx = tvx - vx;
            int dvy = tvy - vy;
            int dv = Fx.hypot2(dvx, dvy);
            if (dv > Fx.ONE / 4 && fuel > 0) {
                int a = Fx.atan2(dvy, dvx);
                yaw = (yaw + Fx.clamp(Fx.angDiff(a, yaw), -18, 18)) & Fx.ANG_MASK;
                int step = engineThrust() / HZ;
                if (step > dv) {
                    vx = tvx;
                    vy = tvy;
                } else {
                    vx += (int) (((long) step * dvx) / dv);
                    vy += (int) (((long) step * dvy) / dv);
                }
                consumeFuel(55);
                burning = true;
            } else {
                // Повернуть нос на цель
                int a = Fx.atan2(ty - py, tx - px);
                yaw = (yaw + Fx.clamp(Fx.angDiff(a, yaw), -14, 14)) & Fx.ANG_MASK;
            }
            throttle = 0;
        } else {
            // В открытом космосе: повернуть нос на ретроград (-v)
            int spd = Fx.hypot2(vx, vy);
            if (spd > Fx.ONE / 2) {
                int retro = Fx.atan2(-vy, -vx);
                yaw = (yaw + Fx.clamp(Fx.angDiff(retro, yaw), -16, 16)) & Fx.ANG_MASK;
            }
        }
    }

    private void updateStations(boolean advance) {
        for (int i = 0; i < ST_N; i++) {
            if (advance) {
                stAng[i] = (stAng[i] + stOmega[i]) & ((Fx.ANG_N << 12) - 1);
                stSpin[i] = (stSpin[i] + (i < 2 ? 2 : 1)) & Fx.ANG_MASK;
            }
            int a = stAng[i] >> 12;
            int r = ST_RAD[i];
            stX[i] = r * Fx.cos(a);
            stY[i] = r * Fx.sin(a);
            int vCirc = Fx.sqrtFx(Fx.div(GM * Fx.ONE, r * Fx.ONE));
            stVx[i] = Fx.mul(vCirc, Fx.cos(a + Fx.ANG_QTR));
            stVy[i] = Fx.mul(vCirc, Fx.sin(a + Fx.ANG_QTR));
        }
    }

    private void updateAsteroids(boolean advance) {
        for (int i = 0; i < AST_N; i++) {
            if (!astAlive[i]) {
                continue;
            }
            if (advance) {
                astAng[i] = (astAng[i] + 380) & ((Fx.ANG_N << 12) - 1);
                astSpin[i] = (astSpin[i] + 3 + (i & 3)) & Fx.ANG_MASK;
            }
            int a = astAng[i] >> 12;
            astX[i] = astRad[i] * Fx.cos(a);
            astY[i] = astRad[i] * Fx.sin(a);
        }
    }

    /**
     * Быстрое предсказание орбиты (64 точки, полунеявный Эйлер с шагом dt=1.0 с).
     * Считает апогей Ap, перигей Pe и ближайшее сближение со станцией-целью!
     */
    void predictOrbit() {
        int sx = px;
        int sy = py;
        int svx = vx;
        int svy = vy;
        int r0 = Fx.hypot2(sx, sy);
        int minR = r0;
        int maxR = r0;
        apX = sx;
        apY = sy;
        peX = sx;
        peY = sy;
        predCrash = false;

        int stIdx = target < ST_N ? target : 0;
        int stA0 = stAng[stIdx];
        int stOm = stOmega[stIdx]; // за 1 тик (1/50 с)
        int stR = ST_RAD[stIdx];
        int bestEnc = 9999 * Fx.ONE;
        encX = sx;
        encY = sy;
        encStX = stX[stIdx];
        encStY = stY[stIdx];

        // Подбираем шаг времени: больше для дальних орбит, меньше для низких
        int dtTicks = r0 < 160 * Fx.ONE ? 35 : (r0 < 300 * Fx.ONE ? 65 : 105);
        long gmDt = (GM_DT_32 * dtTicks); // в Q32
        int totalAng = 0;
        int prevAng = Fx.atan2(sy, sx);
        int n = 0;
        for (int i = 0; i < PRED_N; i++) {
            long r2Fx = (((long) sx * sx) + ((long) sy * sy)) >> Fx.SHIFT;
            if (r2Fx < (long) Fx.ONE * 100) {
                predCrash = true;
                break;
            }
            long rFx = Fx.isqrt(r2Fx << Fx.SHIFT);
            long ux = (((long) sx) << Fx.SHIFT) / rFx;
            long uy = (((long) sy) << Fx.SHIFT) / rFx;
            long dvMag = (gmDt + (r2Fx >> 1)) / r2Fx;
            svx -= (int) ((dvMag * ux) >> Fx.SHIFT);
            svy -= (int) ((dvMag * uy) >> Fx.SHIFT);
            sx += (int) ((((long) svx) * dtTicks) / HZ);
            sy += (int) ((((long) svy) * dtTicks) / HZ);

            predX[n] = sx;
            predY[n] = sy;
            n++;

            int rCur = (int) rFx;
            if (rCur < R_PLANET_FX) {
                predCrash = true;
                minR = rCur;
                peX = sx;
                peY = sy;
                break;
            }
            if (rCur > maxR) {
                maxR = rCur;
                apX = sx;
                apY = sy;
            }
            if (rCur < minR) {
                minR = rCur;
                peX = sx;
                peY = sy;
            }

            // Положение станции в момент t = (i + 1) * dtTicks
            int sa = ((stA0 + stOm * (i + 1) * dtTicks) >> 12) & Fx.ANG_MASK;
            int tx = stR * Fx.cos(sa);
            int ty = stR * Fx.sin(sa);
            int ed = Fx.hypot2(sx - tx, sy - ty);
            if (ed < bestEnc) {
                bestEnc = ed;
                encX = sx;
                encY = sy;
                encStX = tx;
                encStY = ty;
            }

            // Если замкнули полный оборот — останавливаемся
            int curAng = Fx.atan2(sy, sx);
            totalAng += Fx.abs(Fx.angDiff(curAng, prevAng));
            prevAng = curAng;
            if (totalAng >= Fx.ANG_N + 16) {
                break;
            }
        }
        predLen = n;
        predAp = (maxR >> Fx.SHIFT) - R_PLANET;
        predPe = (minR >> Fx.SHIFT) - R_PLANET;
        encDist = bestEnc >> Fx.SHIFT;
    }

    private void checkOrbitMission() {
        if (misType != M_ORBIT) {
            return;
        }
        if (!predCrash && predAp >= misApMin && predPe >= misPeMin) {
            misHoldTicks++;
            if (misHoldTicks >= 2 * HZ) {
                credits += misReward;
                totalProfit += misReward;
                missionsDone++;
                misType = M_NONE;
                misHoldTicks = 0;
                showBannerVal("ОРБИТА ГОТОВА! +", misReward, " CR", 0x50FF70, 150);
            }
        } else {
            misHoldTicks = 0;
        }
    }

    // ==================== Стыковка и экономика ====================

    /** Ближайшая станция в зоне стыковки или -1. */
    int dockableStation() {
        for (int i = 0; i < ST_N; i++) {
            int d = Fx.hypot2(stX[i] - px, stY[i] - py);
            if (d <= DOCK_DIST_FX) {
                int rv = Fx.hypot2(stVx[i] - vx, stVy[i] - vy);
                if (rv <= DOCK_VEL_FX) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** Расстояние (целые км) и относительная скорость (целые u/s) до станции i. */
    int distToStation(int st) {
        return Fx.hypot2(stX[st] - px, stY[st] - py) >> Fx.SHIFT;
    }

    int relVelToStation(int st) {
        return Fx.hypot2(stVx[st] - vx, stVy[st] - vy) >> Fx.SHIFT;
    }

    boolean tryDock() {
        int st = dockableStation();
        if (st < 0) {
            // Подсказка, почему не вышло
            int nearest = 0;
            int nd = distToStation(0);
            for (int i = 1; i < ST_N; i++) {
                int d = distToStation(i);
                if (d < nd) {
                    nd = d;
                    nearest = i;
                }
            }
            if (nd <= (DOCK_DIST_FX >> Fx.SHIFT)) {
                showBanner("СБАВЬ СКОРОСТЬ [7] SAS!", 0xFFD040, 90);
            } else {
                showBanner("ДАЛЕКО ОТ " + ST_NAME[nearest], 0xFF8060, 75);
            }
            return false;
        }
        dockAt(st);
        return true;
    }

    void dockAt(int st) {
        docked = true;
        dockedSt = st;
        target = st;
        warp = 1;
        throttle = 0;
        shield = maxShield();
        marketSeed++;
        refreshPrices();
        generateOffers(st);

        // Проверка сдачи контракта доставки
        if (misType == M_DELIVER && misTargetSt == st && cargo[misGood] >= misNeed) {
            cargo[misGood] -= misNeed;
            credits += misReward;
            totalProfit += misReward;
            missionsDone++;
            misType = M_NONE;
            showBanner("ГРУЗ ДОСТАВЛЕН! +" + misReward + " CR", 0x50FF70, 150);
        } else if (misType == M_BOUNTY && misDone >= misNeed) {
            credits += misReward;
            totalProfit += misReward;
            missionsDone++;
            misType = M_NONE;
            showBanner("НАГРАДА ЗА ПИРАТОВ! +" + misReward + " CR", 0x50FF70, 150);
        }
    }

    void undock() {
        if (!docked) {
            return;
        }
        docked = false;
        placeNearStation(dockedSt, -12);
        // Немного оттолкнуть от станции, нос вперёд по орбите
        int a = stAng[dockedSt] >> 12;
        yaw = (a + Fx.ANG_QTR) & Fx.ANG_MASK;
        predictOrbit();
        showBanner("ВЫХОД НА ОРБИТУ", 0x60F8FF, 80);
    }

    boolean buyGood(int g) {
        int price = prices[dockedSt][g];
        if (credits < price || cargoUsed() >= cargoCap()) {
            return false;
        }
        credits -= price;
        cargo[g]++;
        return true;
    }

    boolean sellGood(int g) {
        if (cargo[g] <= 0) {
            return false;
        }
        int price = prices[dockedSt][g];
        cargo[g]--;
        credits += price;
        totalProfit += price;
        return true;
    }

    boolean buyUpgrade(int u) {
        int lv = upg[u];
        if (lv >= UPG_MAX) {
            return false;
        }
        int cost = UPG_COST[u][lv];
        if (credits < cost) {
            return false;
        }
        credits -= cost;
        upg[u] = lv + 1;
        if (u == U_SHD) {
            shield = maxShield();
        }
        return true;
    }

    int refuelCost() {
        int missing = maxFuel() - (fuel >> Fx.SHIFT);
        if (missing <= 0) {
            return 0;
        }
        int c = (missing + 2) / 3;
        return c < 1 ? 1 : c;
    }

    boolean refuel() {
        int cost = refuelCost();
        if (cost <= 0 || credits < cost) {
            return false;
        }
        credits -= cost;
        fuel = maxFuel() * Fx.ONE;
        return true;
    }

    int repairCost() {
        int missing = maxHull - hull;
        if (missing <= 0) {
            return 0;
        }
        return missing * 2;
    }

    boolean repair() {
        int cost = repairCost();
        if (cost <= 0 || credits < cost) {
            return false;
        }
        credits -= cost;
        hull = maxHull;
        return true;
    }

    boolean acceptOffer(int idx) {
        if (idx < 0 || idx >= 3 || misType != M_NONE) {
            return false;
        }
        misType = offType[idx];
        misTargetSt = offTargetSt[idx];
        misGood = offGood[idx];
        misNeed = offNeed[idx];
        misDone = 0;
        misReward = offReward[idx];
        misApMin = offApMin[idx];
        misPeMin = offPeMin[idx];
        misHoldTicks = 0;
        if (misType == M_DELIVER) {
            // Выдаём курьерский груз, если есть место; иначе игроку нужно докупить
            int free = cargoCap() - cargoUsed();
            if (free >= misNeed) {
                cargo[misGood] += misNeed;
            }
            target = misTargetSt;
        } else if (misType == M_BOUNTY) {
            spawnPirateNearPlayer(true);
        }
        return true;
    }

    // ==================== Бой, пираты, снаряды ====================

    void cycleTarget() {
        // Ищем следующую живую цель среди 4 станций + 4 пиратов
        for (int step = 1; step <= ST_N + PIR_N; step++) {
            int cand = (target + step) % (ST_N + PIR_N);
            if (cand < ST_N) {
                target = cand;
                predictOrbit();
                return;
            }
            if (pirAlive[cand - ST_N]) {
                target = cand;
                return;
            }
        }
    }

    void spawnPirateNearPlayer(boolean forced) {
        int slot = -1;
        for (int i = 0; i < PIR_N; i++) {
            if (!pirAlive[i]) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            return;
        }
        // Не спавним прямо рядом со станцией (если не принудительно по контракту)
        if (!forced) {
            for (int i = 0; i < ST_N; i++) {
                if (distToStation(i) < 55) {
                    return;
                }
            }
        }
        int a = (yaw + ((nextRng() & 1) == 0 ? 120 : -120)) & Fx.ANG_MASK;
        int d = 62 + (nextRng() % 28);
        pirAlive[slot] = true;
        pirX[slot] = px + d * Fx.cos(a);
        pirY[slot] = py + d * Fx.sin(a);
        pirZ[slot] = ((nextRng() % 17) - 8) * Fx.ONE;
        pirVx[slot] = vx;
        pirVy[slot] = vy;
        pirYaw[slot] = Fx.atan2(py - pirY[slot], px - pirX[slot]);
        int tier = 1 + (curAlt > 180 ? 1 : 0) + (curAlt > 320 ? 1 : 0);
        pirMaxHp[slot] = 36 + tier * 20;
        pirHp[slot] = pirMaxHp[slot];
        pirCd[slot] = 45;
        pirBounty[slot] = 55 + tier * 35;
        target = ST_N + slot;
        showBanner("ВНИМАНИЕ: ПЕРЕХВАТ ПИРАТА!", 0xFF5040, 110);
    }

    void firePlayerLaser() {
        fireCd = 11 - upg[U_LAS];
        laserVis = 4;
        int cp = Fx.cos(pitch);
        int fx = Fx.mul(cp, Fx.cos(yaw));
        int fy = Fx.mul(cp, Fx.sin(yaw));
        int fz = Fx.sin(pitch);

        // Мгновенная проверка попадания луча по пиратам и астероидам в конусе прицела (удобно на телефоне!)
        int dmg = laserDamage();
        boolean hit = false;
        int bestDist = 115 * Fx.ONE;
        int hitPir = -1;
        int hitAst = -1;

        for (int i = 0; i < PIR_N; i++) {
            if (!pirAlive[i]) {
                continue;
            }
            int dx = pirX[i] - px;
            int dy = pirY[i] - py;
            int dz = pirZ[i] - pz;
            int fwd = Fx.mul(dx, fx) + Fx.mul(dy, fy) + Fx.mul(dz, fz);
            if (fwd > 4 * Fx.ONE && fwd < bestDist) {
                // Поперечное отклонение от луча
                int ex = dx - Fx.mul(fwd, fx);
                int ey = dy - Fx.mul(fwd, fy);
                int ez = dz - Fx.mul(fwd, fz);
                int lat = Fx.hypot3(ex, ey, ez);
                int tol = 9 * Fx.ONE + (fwd >> 4);
                if (lat < tol) {
                    bestDist = fwd;
                    hitPir = i;
                    hitAst = -1;
                }
            }
        }
        for (int i = 0; i < AST_N; i++) {
            if (!astAlive[i]) {
                continue;
            }
            int dx = astX[i] - px;
            int dy = astY[i] - py;
            int dz = astZ[i] - pz;
            int fwd = Fx.mul(dx, fx) + Fx.mul(dy, fy) + Fx.mul(dz, fz);
            if (fwd > 4 * Fx.ONE && fwd < bestDist) {
                int ex = dx - Fx.mul(fwd, fx);
                int ey = dy - Fx.mul(fwd, fy);
                int ez = dz - Fx.mul(fwd, fz);
                int lat = Fx.hypot3(ex, ey, ez);
                if (lat < 11 * Fx.ONE + (fwd >> 4)) {
                    bestDist = fwd;
                    hitAst = i;
                    hitPir = -1;
                }
            }
        }

        if (hitPir >= 0) {
            hit = true;
            damagePirate(hitPir, dmg);
        } else if (hitAst >= 0) {
            hit = true;
            damageAsteroid(hitAst, dmg);
        }

        // Визуальный плазменный снаряд вдогонку
        spawnBolt(true, px + Fx.mul(fx, 4 * Fx.ONE), py + Fx.mul(fy, 4 * Fx.ONE), pz + Fx.mul(fz, 4 * Fx.ONE),
                vx + Fx.mul(fx, 95 * Fx.ONE), vy + Fx.mul(fy, 95 * Fx.ONE), vz + Fx.mul(fz, 95 * Fx.ONE),
                hit ? 8 : 32);
    }

    private void damagePirate(int i, int dmg) {
        pirHp[i] -= dmg;
        spawnSparks(pirX[i], pirY[i], pirZ[i], 4, 0xFFE050);
        if (pirHp[i] <= 0) {
            pirAlive[i] = false;
            piratesKilled++;
            int b = pirBounty[i];
            credits += b;
            totalProfit += b;
            spawnSparks(pirX[i], pirY[i], pirZ[i], 14, 0xFF7020);
            spawnCrate(pirX[i], pirY[i], pirZ[i], 1 + (nextRng() % (GOOD_N - 1)));
            if (misType == M_BOUNTY && misDone < misNeed) {
                misDone++;
                if (misDone >= misNeed) {
                    showBanner("ЦЕЛЬ СБИТА! НА СТАНЦИЮ", 0x50FF70, 140);
                } else {
                    showBannerVal("ПИРАТ СБИТ! +", b, " CR", 0x60FF80, 100);
                }
            } else {
                showBannerVal("ПИРАТ СБИТ! +", b, " CR", 0x60FF80, 100);
            }
            if (target == ST_N + i) {
                target = 0;
                predictOrbit();
            }
        }
    }

    private void damageAsteroid(int i, int dmg) {
        astHp[i] -= dmg;
        spawnSparks(astX[i], astY[i], astZ[i], 4, 0xC0B090);
        if (astHp[i] <= 0) {
            astAlive[i] = false;
            spawnSparks(astX[i], astY[i], astZ[i], 10, 0xFFA040);
            spawnCrate(astX[i], astY[i], astZ[i], 0); // Руда
            showBanner("АСТЕРОИД РАЗБИТ: РУДА!", 0xFFD060, 80);
        }
    }

    private void spawnBolt(boolean isPlayer, int x, int y, int z, int bvx, int bvy, int bvz, int ttl) {
        for (int i = 0; i < BOLT_N; i++) {
            if (!boltAlive[i]) {
                boltAlive[i] = true;
                boltPlayer[i] = isPlayer;
                boltX[i] = x;
                boltY[i] = y;
                boltZ[i] = z;
                boltVx[i] = bvx;
                boltVy[i] = bvy;
                boltVz[i] = bvz;
                boltTtl[i] = ttl;
                return;
            }
        }
    }

    private void spawnCrate(int x, int y, int z, int good) {
        for (int i = 0; i < CRATE_N; i++) {
            if (!crateAlive[i]) {
                crateAlive[i] = true;
                crateX[i] = x;
                crateY[i] = y;
                crateZ[i] = z;
                crateGood[i] = good;
                crateTtl[i] = 45 * HZ;
                return;
            }
        }
    }

    private void spawnSparks(int x, int y, int z, int count, int col) {
        for (int i = 0; i < PART_N && count > 0; i++) {
            if (partTtl[i] <= 0) {
                partX[i] = x;
                partY[i] = y;
                partZ[i] = z;
                partVx[i] = ((nextRng() % 41) - 20) * Fx.ONE;
                partVy[i] = ((nextRng() % 41) - 20) * Fx.ONE;
                partVz[i] = ((nextRng() % 41) - 20) * Fx.ONE;
                partTtl[i] = 18 + (nextRng() % 18);
                partCol[i] = col;
                count--;
            }
        }
    }

    private void updatePirates() {
        // Периодический спавн пирата вдали от станций (только на x1)
        if (warp == 1) {
            pirSpawnTimer--;
            if (pirSpawnTimer <= 0) {
                pirSpawnTimer = (26 + (nextRng() % 20)) * HZ;
                int alive = 0;
                for (int i = 0; i < PIR_N; i++) {
                    if (pirAlive[i]) {
                        alive++;
                    }
                }
                if (alive < 2) {
                    spawnPirateNearPlayer(false);
                }
            }
        }

        for (int i = 0; i < PIR_N; i++) {
            if (!pirAlive[i]) {
                continue;
            }
            int dx = px - pirX[i];
            int dy = py - pirY[i];
            int dz = pz - pirZ[i];
            int dist = Fx.hypot2(dx, dy);
            if (dist > 260 * Fx.ONE) {
                pirAlive[i] = false;
                if (target == ST_N + i) {
                    target = 0;
                }
                continue;
            }

            // ИИ пирата: сближение, уклонение по дуге, выстрел при прицеливании
            int toPlayer = Fx.atan2(dy, dx);
            int desiredAng = toPlayer;
            if (dist < 32 * Fx.ONE) {
                desiredAng = (toPlayer + 220) & Fx.ANG_MASK; // обходной манёвр
            } else if (((tick >> 6) + i) % 3 == 0) {
                desiredAng = (toPlayer + 65) & Fx.ANG_MASK;  // стрейф
            }
            int diff = Fx.angDiff(desiredAng, pirYaw[i]);
            pirYaw[i] = (pirYaw[i] + Fx.clamp(diff, -9, 9)) & Fx.ANG_MASK;

            // Тяга пирата к целевой скорости (орбитальная скорость игрока + погоня)
            int goalVx = vx + Fx.mul(14 * Fx.ONE, Fx.cos(pirYaw[i]));
            int goalVy = vy + Fx.mul(14 * Fx.ONE, Fx.sin(pirYaw[i]));
            pirVx[i] += Fx.clamp(goalVx - pirVx[i], -Fx.ONE / 2, Fx.ONE / 2);
            pirVy[i] += Fx.clamp(goalVy - pirVy[i], -Fx.ONE / 2, Fx.ONE / 2);

            pirX[i] += pirVx[i] / HZ;
            pirY[i] += pirVy[i] / HZ;
            pirZ[i] += Fx.clamp(dz, -Fx.ONE / 3, Fx.ONE / 3);

            // Огонь по игроку
            if (pirCd[i] > 0) {
                pirCd[i]--;
            } else if (dist < 95 * Fx.ONE && Fx.abs(Fx.angDiff(toPlayer, pirYaw[i])) < 45) {
                pirCd[i] = 50 + (nextRng() % 25);
                int spd = 65 * Fx.ONE;
                int bvx = pirVx[i] + Fx.mul(spd, Fx.cos(toPlayer));
                int bvy = pirVy[i] + Fx.mul(spd, Fx.sin(toPlayer));
                int bvz = Fx.clamp(dz * 2, -20 * Fx.ONE, 20 * Fx.ONE);
                spawnBolt(false, pirX[i], pirY[i], pirZ[i], bvx, bvy, bvz, 55);
            }
        }
    }

    private void updateBolts() {
        for (int i = 0; i < BOLT_N; i++) {
            if (!boltAlive[i]) {
                continue;
            }
            boltX[i] += boltVx[i] / HZ;
            boltY[i] += boltVy[i] / HZ;
            boltZ[i] += boltVz[i] / HZ;
            boltTtl[i]--;
            if (boltTtl[i] <= 0) {
                boltAlive[i] = false;
                continue;
            }
            if (!boltPlayer[i]) {
                int d = Fx.hypot3(boltX[i] - px, boltY[i] - py, boltZ[i] - pz);
                if (d < 8 * Fx.ONE) {
                    boltAlive[i] = false;
                    damagePlayer(9);
                }
            }
        }
    }

    private void updateCrates() {
        for (int i = 0; i < CRATE_N; i++) {
            if (!crateAlive[i]) {
                continue;
            }
            crateTtl[i]--;
            if (crateTtl[i] <= 0) {
                crateAlive[i] = false;
                continue;
            }
            int d = Fx.hypot3(crateX[i] - px, crateY[i] - py, crateZ[i] - pz);
            if (d < 18 * Fx.ONE) {
                if (cargoUsed() < cargoCap()) {
                    int g = crateGood[i];
                    cargo[g]++;
                    crateAlive[i] = false;
                    showBanner(GOOD_PICKED[g], 0xFFE050, 90);
                } else {
                    showBanner("ТРЮМ ПОЛОН!", 0xFF9040, 50);
                }
            }
        }
    }

    private void updateParticles() {
        for (int i = 0; i < PART_N; i++) {
            if (partTtl[i] > 0) {
                partX[i] += partVx[i] / HZ;
                partY[i] += partVy[i] / HZ;
                partZ[i] += partVz[i] / HZ;
                partTtl[i]--;
            }
        }
    }

    void damagePlayer(int dmg) {
        hitFlash = 7;
        shdRegenTick = 0;
        if (shield >= dmg) {
            shield -= dmg;
        } else {
            int rem = dmg - shield;
            shield = 0;
            hull -= rem;
            if (hull <= 0) {
                rescueShip("КОРАБЛЬ УНИЧТОЖЕН! СПАС.КАПСУЛА");
            }
        }
    }

    private void rescueShip(String reason) {
        for (int i = 0; i < GOOD_N; i++) {
            cargo[i] = 0;
        }
        int fine = credits / 5;
        credits -= fine;
        if (credits < 60) {
            credits = 60;
        }
        hull = maxHull / 2;
        shield = maxShield();
        fuel = maxFuel() * Fx.ONE;
        for (int i = 0; i < PIR_N; i++) {
            pirAlive[i] = false;
        }
        for (int i = 0; i < BOLT_N; i++) {
            boltAlive[i] = false;
        }
        placeNearStation(0, -14);
        dockAt(0);
        showBanner(reason, 0xFF5050, 180);
    }

    int activePiratesCount() {
        int c = 0;
        for (int i = 0; i < PIR_N; i++) {
            if (pirAlive[i]) {
                c++;
            }
        }
        return c;
    }

    /** Компактный срез ключевых чисел для CRC самопроверки. */
    int[] snapshot() {
        return new int[] {
            px, py, pz, vx, vy, vz, yaw, pitch,
            hull, shield, fuel, credits, predAp, predPe, encDist,
            stAng[0], stAng[1], stAng[2], stAng[3]
        };
    }
}
