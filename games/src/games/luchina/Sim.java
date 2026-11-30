package games.luchina;

/**
 * Правила «Лучины»: шаг игры 1/25 с, только целые числа - одинаковые нажатия всегда дают тот же бой
 * (на этом стоят отпечатки самопроверки). Ходок, враги, удары, снаряды, смерть и искры, светцы,
 * ворота, подъёмник, завесы, камера. Ни одного new в шаге (кроме редких событий: подпись находки).
 */
final class Sim {
    // клавиши (удерживаемые и нажатые с прошлого шага)
    static final int K_UP = 1, K_DOWN = 2, K_LEFT = 4, K_RIGHT = 8, K_ATK = 16, K_HEAVY = 32, K_BLOCK = 64,
        K_ROLL = 128, K_HEAL = 256, K_LOCK = 512, K_CAML = 1024, K_CAMR = 2048;
    static final int K_MOVE = K_UP | K_DOWN | K_LEFT | K_RIGHT;

    // события для экрана
    static final int EV_REST = 1, EV_DIED = 2, EV_END = 4, EV_SAVE = 8, EV_BOSS = 16, EV_BOON = 32;

    // подсказки «что сделает 5»
    static final int P_NONE = 0, P_REST = 1, P_LIGHT = 2, P_WINCH = 3, P_BAR = 4, P_LIFT = 5, P_FOG = 6, P_CALL = 7,
        P_GATE_OUT = 8, P_BAR_OUT = 9, P_LOCKED = 10;
    static final String[] PROMPT = {"", "5 - отдохнуть", "5 - зажечь светец", "5 - поднять решётку", "5 - засов",
        "5 - подъёмник", "5 - в завесу", "5 - позвать", "5 - решётка", "5 - дверь", "5 - решётка"};

    static final int G = 4;
    /** Камера: расстояние до ходока, высота точки взгляда, подъём камеры над ней, поворот за шаг. */
    static final int CAM_DIST = 742, CAM_EYE = 384, CAM_UP = 200, CAM_ROT = 870;
    /** Зазор камеры от стен и пола. */
    static final int CAM_CLEAR = 72;

    final World w = new World();
    final Actor pl = new Actor(Defs.PLAYER);
    final Actor[] en;
    final int nen;
    /** Номер хозяина арены в en (по завесе). */
    final int[] bossIdx = new int[2];

    // ---- развитие ----
    int sparks;
    /** Ступени: здоровье, выносливость, сила. */
    final int[] lv = new int[3];
    int flasks, flasksMax = Defs.FLASKS0, flint;
    int weapons = 1, weapon;
    final int[] upg = new int[4];
    int litMask, rest;
    int items;
    int bossDead;
    int deaths;
    boolean gateUsed;
    /** Брошенные искры: есть ли, где, сколько. */
    boolean dropOn;
    int dropX, dropZ, dropY, dropAmt;
    /** Сгорело при последней гибели (не успел вернуть прежние). */
    int lost;
    int safeX, safeZ, safeY;

    // ---- бой ----
    /** Хозяин арены в бою: 0, 1 или -1. */
    int boss = -1;
    /** Цель захвата (номер в en) или -1. */
    int lock = -1;
    int swingNo;
    /** Ходок: окно отбива открыто (нажал # и держит), удар копится (держит 5). */
    boolean parryFresh, charging;
    int buf, bufT;
    int lastMoveHd, lastMoveT = -100;
    /** Камень/осколки: до MAXP. */
    static final int MAXP = 12;
    final int[] prX = new int[MAXP], prZ = new int[MAXP], prY = new int[MAXP], prVX = new int[MAXP],
        prVZ = new int[MAXP], prDmg = new int[MAXP], prLife = new int[MAXP], prKind = new int[MAXP];
    /** Набат: волна-кольцо. */
    boolean ringOn, ringHit;
    int ringX, ringZ, ringR, ringY, ringDmg;
    int ringCool;
    /** Тряска камеры (шаги). */
    int shake;

    // ---- камера ----
    int camYaw, camX, camY, camZ, camDist = CAM_DIST;
    boolean autoCam = true;

    // ---- прочее ----
    int tick;
    int rng = 0x2545F491;
    int events;
    int prompt;
    String msg;
    int msgT;
    int region;
    /** Проверки: обычные враги не встают (маршрут по миру без боя); враги не думают сами. */
    boolean peace, noAi;
    /** Шагов в «тихом» состоянии (никто не дерётся, ничего не едет): для экономии кадров. */
    int quietT;
    /** Счётчики для проверок: увернулся перекатом, отбил, заблокировал, удар в спину. */
    int dodged, parried, blocked, backstabs, ripostes, deflects;

    // ---- подсказки, звуки, стоп-кадр ----
    static final int H_NONE = 0, H_DEFLECT = 1, H_PARRY = 2, H_RIPOSTE = 3, H_BACKSTAB = 4, H_GBREAK = 5, H_BREAK = 6,
        H_DODGE = 7;
    static final String[] HINT = {"", "Отвод!", "Отбив! 5 - добить", "Добивание", "Удар в спину", "Защита сломана",
        "Стойка сломана!", "Уклон"};
    int hint, hintT;
    static final int SFX_WARN = 1, SFX_HIT = 2, SFX_HURT = 4, SFX_GUARD = 8, SFX_PARRY = 16, SFX_REST = 32,
        SFX_DIE = 64, SFX_BOSS = 128;
    /** Звуки этого шага (игра играет и сбрасывает). */
    int sfx;
    /** Можно добить (1) или ударить в спину (2) - подсказка «5 - ...». */
    int crit;
    /** Стоп-кадр после попадания ходока (шаги) и кто трясётся. */
    int stop;
    Actor stopV;

    // ---- Башня Пепла (рогалик-режим) ----
    static final int BN_DMG = 0, BN_VAMP = 1, BN_ROLL = 2, BN_HEAVY = 3, BN_PARRY = 4, BN_HP = 5, BN_FLASK = 6,
        BN_SHARP = 7, BN_CRIT = 8, BN_COUNTER = 9, BN_FURY = 10, BN_REVIVE = 11, BN_STAGROLL = 12, BN_STAM = 13,
        NBOONS = 14;
    static final String[] BOON_NAME = {"Огненный клинок", "Кровь пепла", "Лёгкий перекат", "Тяжёлая рука",
        "Ответный отвод", "Крепкое тело", "Полная живица", "Мастер стали", "Пепельный крит", "Ответный выпад",
        "Ярость на грани", "Вторая искра", "Ударный перекат", "Быстрый дух"};
    static final String[] BOON_DESC = {"+20% урона оружием", "+14 ОЗ за врага", "Перекат -25% выносл.",
        "Тяж. +30% урон/стойка", "Отвод бьёт на 28 ОЗ", "+30 макс ОЗ и хил", "+1 живица и +15% хил",
        "Все оружия / +1 заточка", "Крит/спина: +25% ОЗ", "После отвода +60% ур.", "+40% урона (<35% ОЗ)",
        "Спасёт 1 раз (30% ОЗ)", "Перекат бьёт стойку", "+35% восст. выносл."};
    static final String[] TMOD_NAME = {"", "Бешеный ", "Закалённый ", "Грозный "};
    static final String[] TMOD_DUAL = {"", "Ярые ", "Стойкие ", "Грозные "};
    static final int TH_STD = 0, TH_ROUTE = 1, TH_ELITE = 2, TH_REST = 3;
    static final String[] HALL_TAG = {"Зал", "Поход (2 зоны)", "Элита (+заточка)", "Светец (+ОЗ)"};

    boolean tower;
    int towerFloor, towerMod, towerAlive, towerKills;
    int towerWave, towerWaves, towerHall, towerArena, towerNextHall;
    int towerBoss1 = -1, towerBoss2 = -1;
    boolean counterReady;
    final int[] boon = new int[NBOONS];
    final int[] offer = new int[3];
    final int[] offerHall = new int[3];
    /** В Башне - пауза между волнами и перед выбором дара. */
    private int towerWait;

    Sim() {
        nen = World.SPAWN.length / 4;
        en = new Actor[nen];
        for (int i = 0; i < nen; i++) {
            Actor a = new Actor(World.SPAWN[i * 4]);
            a.spawn = i;
            a.homeX = World.SPAWN[i * 4 + 1] * 256 + 128;
            a.homeZ = World.SPAWN[i * 4 + 2] * 256 + 128;
            a.homeHd = World.SPAWN[i * 4 + 3] * 8192;
            en[i] = a;
            if (a.type == Defs.BELLMAN) {
                bossIdx[0] = i;
            } else if (a.type == Defs.MISTRESS) {
                bossIdx[1] = i;
            }
        }
        newGame();
    }

    /** Новая игра: ходок у первого светца. */
    void newGame() {
        tower = false;
        towerFloor = 0;
        towerMod = 0;
        towerAlive = 0;
        towerKills = 0;
        towerWave = 0;
        towerWaves = 0;
        towerHall = 0;
        towerArena = 0;
        towerNextHall = TH_STD;
        towerBoss1 = -1;
        towerBoss2 = -1;
        counterReady = false;
        towerWait = 0;
        for (int i = 0; i < NBOONS; i++) {
            boon[i] = 0;
        }
        sparks = 0;
        lv[0] = lv[1] = lv[2] = 0;
        flasksMax = Defs.FLASKS0;
        flint = 0;
        weapons = 1;
        weapon = 0;
        upg[0] = upg[1] = upg[2] = upg[3] = 0;
        litMask = 0;
        rest = 0;
        items = 0;
        bossDead = 0;
        deaths = 0;
        dropOn = false;
        w.gateOpen[0] = w.gateOpen[1] = w.gateOpen[2] = false;
        w.elOn = false;
        w.elH = World.EL_BOT;
        w.elDir = 0;
        w.fogOn[0] = w.fogOn[1] = true;
        w.applyDynamic();
        tick = 0;
        rng = 0x2545F491;
        respawnAt(0);
        pl.hd = 0;
        camYaw = 0;
        snapCamera();
    }

    // ================= случай =================

    int rnd(int n) {
        rng = rng * 1103515245 + 12345;
        return ((rng >>> 16) & 0x7FFF) % n;
    }

    // ================= ходок: развитие =================

    int hpMax() {
        return Defs.HP0 + Defs.HP_LV * lv[0] + boon[BN_HP] * 30;
    }

    int stMax() {
        return Defs.ST0 + Defs.ST_LV * lv[1];
    }

    int level() {
        return lv[0] + lv[1] + lv[2];
    }

    int nextCost() {
        return Defs.levelCost(level());
    }

    /** Поднять ступень (0 здоровье, 1 выносливость, 2 сила), если хватает искр. */
    boolean levelUp(int s) {
        int c = nextCost();
        if (sparks < c || lv[s] >= 40) {
            return false;
        }
        sparks -= c;
        lv[s]++;
        pl.hpMax = hpMax();
        pl.hp = pl.hpMax;
        pl.stMax16 = stMax() << 4;
        pl.st16 = pl.stMax16;
        return true;
    }

    /** Заточить оружие кремнём. */
    boolean sharpen(int wp) {
        if (flint <= 0 || upg[wp] >= Defs.UPG_MAX || (weapons & (1 << wp)) == 0) {
            return false;
        }
        flint--;
        upg[wp]++;
        return true;
    }

    boolean equip(int wp) {
        if ((weapons & (1 << wp)) == 0) {
            return false;
        }
        weapon = wp;
        return true;
    }

    /** Урон удара ходока с силой, заточкой и дарами Башни. */
    int playerDmg(int base) {
        int pct = 100 + Defs.STR_PCT * lv[2] + Defs.UPG_PCT * upg[weapon] + boon[BN_DMG] * 20;
        if (pl.heavy) {
            pct += boon[BN_HEAVY] * 30;
        }
        if (boon[BN_FURY] > 0 && pl.hp * 100 < pl.hpMax * 35) {
            pct += boon[BN_FURY] * 40;
        }
        if (counterReady && boon[BN_COUNTER] > 0) {
            pct += boon[BN_COUNTER] * 60;
        }
        return base * pct / 100;
    }

    // ================= Башня Пепла (рогалик-режим) =================

    /**
     * 9 арен Башни на карте острога: {игрок x, z, курс, область, маска ворот}.
     * 0 Двор, 1 Казармы, 2 Звонница (босс 3), 3 Рудный зал (босс 9), 4 Подъезд,
     * 5 Кузня (парный босс 6), 6 Штольня (с провалом), 7 Поход Двор->Кузня, 8 Поход Подъезд->Казармы.
     */
    private static final int[][] TOWER_ARENA = {
        {13, 14, 0, World.R_YARD, 0},
        {35, 9, 4096, World.R_BARRACKS, 0},
        {15, 38, 0, World.R_BELFRY, 0},
        {48, 39, 16384, World.R_ORE, 0},
        {6, 4, 16384, World.R_ROAD, 0},
        {34, 23, 16384, World.R_FORGE, 0},
        {36, 39, 16384, World.R_MINE, 0},
        {14, 20, 12000, World.R_YARD, 2},
        {17, 4, 16384, World.R_ROAD, 0},
    };
    /** Точки волн (по 4 пары x,z на волну, 2 волны на арену - проверены на ровный пол). */
    private static final int[][] TOWER_W1 = {
        {10, 20, 14, 19, 11, 24, 17, 20},
        {38, 12, 42, 12, 36, 15, 43, 15},
        {11, 39, 19, 39, 15, 40, 12, 40},
        {52, 38, 52, 40, 51, 35, 53, 37},
        {13, 4, 15, 6, 14, 3, 17, 5},
        {40, 22, 41, 24, 43, 23, 39, 24},
        {40, 39, 41, 41, 42, 40, 39, 41},
        {20, 22, 22, 25, 18, 26, 24, 22},
        {25, 4, 29, 4, 33, 4, 35, 6},
    };
    private static final int[][] TOWER_W2 = {
        {8, 28, 18, 27, 13, 30, 21, 24},
        {43, 9, 38, 16, 43, 13, 36, 12},
        {10, 43, 20, 43, 11, 37, 19, 37},
        {50, 42, 53, 43, 51, 34, 53, 35},
        {22, 4, 25, 4, 21, 6, 26, 5},
        {45, 22, 44, 25, 33, 25, 45, 24},
        {44, 40, 44, 41, 38, 38, 42, 38},
        {34, 24, 39, 22, 42, 23, 43, 25},
        {36, 10, 39, 13, 42, 12, 38, 16},
    };
    /** Обычные арены для ротации (без сквозных 7..8). */
    private static final int[] STD_ARENAS = {0, 4, 1, 5, 6, 2, 3};
    private static final int[] TOWER_POOL = {Defs.ASH, Defs.DOG, Defs.SPEAR, Defs.SHIELD, Defs.SLING, Defs.CRAWL,
        Defs.BRUTE};

    /** Начать новый поход в Башню Пепла (фиксированное или случайное зерно). */
    void startTower(int seed) {
        newGame();
        tower = true;
        rng = seed == 0 ? 0x51A7B3C9 : seed;
        weapons = 1;
        weapon = 0;
        flasksMax = Defs.FLASKS0;
        flasks = flasksMax;
        towerNextHall = TH_STD;
        w.gateOpen[0] = w.gateOpen[1] = w.gateOpen[2] = false;
        w.fogOn[0] = w.fogOn[1] = true;
        w.applyDynamic();
        startTowerFloor(1);
    }

    /** Проверить клетку (cx, cz) на ровный безопасный пол высоты baseH и поставить актора. */
    private void placeTowerActor(Actor e, int cx, int cz, int baseH, int rad) {
        int bx = cx, bz = cz;
        if (!towerCellOk(cx, cz, baseH, rad)) {
            boolean found = false;
            for (int r = 1; r <= 4 && !found; r++) {
                for (int dz = -r; dz <= r && !found; dz++) {
                    for (int dx = -r; dx <= r && !found; dx++) {
                        if (towerCellOk(cx + dx, cz + dz, baseH, rad)) {
                            bx = cx + dx;
                            bz = cz + dz;
                            found = true;
                        }
                    }
                }
            }
        }
        e.homeX = e.x = bx * 256 + 128;
        e.homeZ = e.z = bz * 256 + 128;
        e.y = w.floorAt(e.x, e.z);
        e.vy = 0;
    }

    private boolean towerCellOk(int cx, int cz, int baseH, int rad) {
        if (cx < 1 || cz < 1 || cx >= World.MW - 1 || cz >= World.MH - 1) {
            return false;
        }
        if (w.h[World.idx(cx, cz)] != baseH) {
            return false;
        }
        int x = cx * 256 + 128, z = cz * 256 + 128;
        return !w.blocked(x, z, baseH, rad) && !w.ledge(x, z, baseH, rad, 256);
    }

    /** Найти свободный слот не-босса в en[] нужного типа (или любой свободный). */
    private int findTowerSlot(int want) {
        for (int i = 0; i < nen; i++) {
            if ((Defs.PROPS[en[i].type] & Defs.BOSS) == 0 && !en[i].alive() && en[i].type == want) {
                return i;
            }
        }
        for (int i = 0; i < nen; i++) {
            if ((Defs.PROPS[en[i].type] & Defs.BOSS) == 0 && !en[i].alive()) {
                return i;
            }
        }
        return -1;
    }

    /** Запустить зал floor в Башне Пепла. */
    void startTowerFloor(int floor) {
        towerFloor = floor;
        towerWait = 0;
        boss = -1;
        towerBoss1 = -1;
        towerBoss2 = -1;
        lock = -1;
        counterReady = false;
        clearShots();
        for (int i = 0; i < nen; i++) {
            Actor e = en[i];
            e.set(Actor.S_DEAD);
            e.deadT = 1000;
            e.hp = 0;
            e.ai = Actor.AI_IDLE;
        }
        boolean isBoss = (floor % 3) == 0;
        int bossKind = ((floor / 3) - 1) % 3; // 0: Звонарь (3,12..), 1: Стражи Кузни (6,15..), 2: Хозяйка (9,18..)
        towerHall = isBoss ? TH_STD : towerNextHall;
        towerNextHall = TH_STD;
        int arIdx;
        if (isBoss) {
            arIdx = bossKind == 0 ? 2 : bossKind == 1 ? 5 : 3;
        } else if (towerHall == TH_ROUTE) {
            arIdx = 7 + ((floor + rnd(2)) & 1);
        } else {
            arIdx = STD_ARENAS[(floor - 1 + (floor > 3 ? rnd(STD_ARENAS.length) : 0)) % STD_ARENAS.length];
        }
        towerArena = arIdx;
        int[] ar = TOWER_ARENA[arIdx];
        w.gateOpen[0] = (ar[4] & 1) != 0;
        w.gateOpen[1] = (ar[4] & 2) != 0;
        w.gateOpen[2] = (ar[4] & 4) != 0;
        w.fogOn[0] = true;
        w.fogOn[1] = true;
        w.applyDynamic();

        Actor p = pl;
        p.x = ar[0] * 256 + 128;
        p.z = ar[1] * 256 + 128;
        p.y = w.floorAt(p.x, p.z);
        p.vy = 0;
        p.hd = ar[2];
        p.hpMax = hpMax();
        if (floor == 1) {
            p.hp = p.hpMax;
        } else {
            int healPct = towerHall == TH_REST ? 50 : 20;
            p.hp = Math.min(p.hpMax, p.hp + p.hpMax * healPct / 100);
            if (towerHall == TH_REST && flasks < flasksMax) {
                flasks = flasksMax;
            }
        }
        p.stMax16 = stMax() << 4;
        p.st16 = p.stMax16;
        p.set(Actor.S_IDLE);
        p.flash = 0;
        p.hasLast = false;
        safeX = p.x;
        safeZ = p.z;
        safeY = p.y;
        region = ar[3];
        camYaw = p.hd;
        snapCamera();

        int baseH = p.y;
        if (isBoss) {
            towerWave = 1;
            towerWaves = 1;
            towerMod = 1 + rnd(3);
            if (bossKind == 1) {
                // Парный босс на 6-м, 15-м... зале: Копейщик-капитан + Кузнечный Бугай в Кузне
                int s1 = findTowerSlot(Defs.SPEAR);
                int s2 = findTowerSlot(Defs.BRUTE);
                int scale = 190 + floor * 22;
                if (towerMod == 2) {
                    scale = scale * 130 / 100;
                }
                int spawned = 0;
                if (s1 >= 0) {
                    Actor e = en[s1];
                    placeTowerActor(e, 42, 22, baseH, Defs.RAD[e.type]);
                    initTowerEnemy(e, Defs.HP[e.type] * scale / 100, Defs.POISE[e.type] * 140 / 100, 16);
                    towerBoss1 = s1;
                    spawned++;
                }
                if (s2 >= 0) {
                    Actor e = en[s2];
                    placeTowerActor(e, 42, 24, baseH, Defs.RAD[e.type]);
                    initTowerEnemy(e, Defs.HP[e.type] * (scale - 40) / 100, Defs.POISE[e.type] * 130 / 100, 22);
                    towerBoss2 = s2;
                    spawned++;
                }
                towerAlive = spawned;
                say(TMOD_DUAL[towerMod] + "Стражи");
                sfx |= SFX_BOSS;
            } else {
                int b = bossKind == 0 ? 0 : 1;
                Actor e = en[bossIdx[b]];
                int bcx = b == 0 ? 15 : 52;
                int bcz = b == 0 ? 40 : 39;
                placeTowerActor(e, bcx, bcz, baseH, Defs.RAD[e.type]);
                int bHp = Defs.HP[e.type] * (65 + floor * 12) / 100;
                if (towerMod == 2) {
                    bHp = bHp * 135 / 100;
                }
                initTowerEnemy(e, bHp, Defs.POISE[e.type] * (towerMod == 2 ? 130 : 100) / 100, 18);
                boss = b;
                towerAlive = 1;
                say(TMOD_NAME[towerMod] + Defs.NAME[e.type]);
                sfx |= SFX_BOSS;
            }
        } else {
            towerMod = 0;
            towerWave = 1;
            towerWaves = towerHall == TH_REST ? 1 : (floor >= 5 && towerHall != TH_ROUTE ? 3 : 2);
            spawnTowerWave();
            String label = towerHall == TH_ROUTE ? "Поход: зал " + floor
                : towerHall == TH_ELITE ? "Элита: зал " + floor
                : towerHall == TH_REST ? "Светец: зал " + floor
                : "Башня Пепла: зал " + floor;
            say(label);
        }
    }

    private void initTowerEnemy(Actor e, int hp, int poise, int cool) {
        e.hd = e.homeHd = Mth.angle(pl.x - e.x, pl.z - e.z);
        e.hpMax = hp;
        e.hp = hp;
        e.poise = poise;
        e.poiseWait = 0;
        e.set(Actor.S_IDLE);
        e.ai = Actor.AI_FIGHT;
        e.cool = cool;
        e.phase = 0;
        e.combo = 0;
        e.deadT = 0;
        e.flash = 0;
    }

    /** Выставить текущую волну врагов на арене Башни (всегда на ровный пол). */
    private void spawnTowerWave() {
        int baseH = w.h[World.idx(TOWER_ARENA[towerArena][0], TOWER_ARENA[towerArena][1])];
        int hpScale = 100 + (towerFloor - 1) * 14;
        int[] pts = (towerWave & 1) == 1 ? TOWER_W1[towerArena] : TOWER_W2[towerArena];
        int cnt;
        if (towerHall == TH_REST) {
            cnt = 2;
        } else if (towerHall == TH_ELITE && towerWave == towerWaves) {
            cnt = 3;
        } else {
            cnt = Math.min(4, 2 + (towerFloor + towerWave - 1) / 3);
        }
        int maxPool = towerFloor == 1 ? 4 : towerFloor == 2 ? 6 : TOWER_POOL.length;
        int spawned = 0;
        for (int k = 0; k < cnt; k++) {
            int want;
            boolean elite = towerHall == TH_ELITE && towerWave == towerWaves && k == 0;
            if (elite) {
                want = Defs.BRUTE;
            } else {
                want = TOWER_POOL[rnd(maxPool)];
            }
            int slot = findTowerSlot(want);
            if (slot < 0) {
                break;
            }
            Actor e = en[slot];
            int cx = pts[(k & 3) * 2], cz = pts[(k & 3) * 2 + 1];
            placeTowerActor(e, cx, cz, baseH, Defs.RAD[e.type]);
            int eHp = Defs.HP[e.type] * (elite ? hpScale * 145 / 100 : hpScale) / 100;
            int ePoise = Defs.POISE[e.type] * (elite ? 130 : 100) / 100;
            initTowerEnemy(e, eHp, ePoise, 10 + k * 8);
            spawned++;
        }
        towerAlive = spawned;
    }

    /** Выбрать 3 разных дара (и типы следующего зала) для выбора после зала. */
    private void rollBoons() {
        int[] bag = new int[NBOONS];
        for (int i = 0; i < NBOONS; i++) {
            bag[i] = i;
        }
        for (int i = NBOONS - 1; i > 0; i--) {
            int j = rnd(i + 1);
            int tmp = bag[i];
            bag[i] = bag[j];
            bag[j] = tmp;
        }
        offer[0] = bag[0];
        offer[1] = bag[1];
        offer[2] = bag[2];
        boolean nextBoss = ((towerFloor + 1) % 3) == 0;
        if (nextBoss) {
            offerHall[0] = offerHall[1] = offerHall[2] = TH_STD;
        } else {
            offerHall[0] = TH_STD;
            offerHall[1] = TH_ROUTE;
            offerHall[2] = pl.hp * 100 < pl.hpMax * 55 ? TH_REST : TH_ELITE;
        }
    }

    /** Принять выбранный дар (idx = 0..2) и перейти на следующий зал Башни. */
    void pickBoon(int idx) {
        if (!tower || idx < 0 || idx >= 3) {
            return;
        }
        int b = offer[idx];
        boon[b]++;
        if (b == BN_HP) {
            pl.hpMax = hpMax();
            pl.hp = Math.min(pl.hpMax, pl.hp + 45);
        } else if (b == BN_FLASK) {
            flasksMax++;
            flasks = flasksMax;
        } else if (b == BN_SHARP) {
            grantSteel();
        }
        // Награда за элитный зал или сквозной поход: +1 заточка / оружие
        if (towerHall == TH_ELITE || towerHall == TH_ROUTE) {
            grantSteel();
        }
        // После босса всегда +1 заряд живицы
        if ((towerFloor % 3) == 0 && flasks < flasksMax) {
            flasks++;
        }
        towerNextHall = offerHall[idx];
        startTowerFloor(towerFloor + 1);
    }

    private void grantSteel() {
        if (weapons != 15) {
            weapons = 15;
        } else if (upg[weapon] < Defs.UPG_MAX) {
            upg[weapon]++;
        } else {
            boon[BN_DMG]++;
        }
    }

    /** Суммарное здоровье парного босса Башни (0 - если не парный босс или оба пали). */
    int towerDualHp() {
        if (!tower || (towerBoss1 < 0 && towerBoss2 < 0)) {
            return 0;
        }
        int s = 0;
        if (towerBoss1 >= 0 && en[towerBoss1].alive()) {
            s += en[towerBoss1].hp;
        }
        if (towerBoss2 >= 0 && en[towerBoss2].alive()) {
            s += en[towerBoss2].hp;
        }
        return s;
    }

    int towerDualHpMax() {
        int s = 0;
        if (towerBoss1 >= 0) {
            s += en[towerBoss1].hpMax;
        }
        if (towerBoss2 >= 0) {
            s += en[towerBoss2].hpMax;
        }
        return s;
    }

    // ================= светцы, смерть =================

    /** Встать у светца r: всё восстановить, враги на места. */
    void respawnAt(int r) {
        rest = r;
        Actor p = pl;
        // рядом со светцом, справа-спереди: огонь в кадре левее ходока
        p.x = World.REST_X[r] * 256 + 128 + 150;
        p.z = World.REST_Z[r] * 256 - 140;
        p.y = w.floorAt(p.x, p.z);
        p.vy = 0;
        p.hd = 0;
        p.hpMax = hpMax();
        p.hp = p.hpMax;
        p.stMax16 = stMax() << 4;
        p.st16 = p.stMax16;
        p.stWait = 0;
        p.set(Actor.S_IDLE);
        p.flash = 0;
        p.hasLast = false;
        flasks = flasksMax;
        lock = -1;
        buf = 0;
        charging = false;
        resetEnemies();
        clearShots();
        boss = -1;
        safeX = p.x;
        safeZ = p.z;
        safeY = p.y;
        camYaw = p.hd;
        snapCamera();
    }

    private void clearShots() {
        for (int i = 0; i < MAXP; i++) {
            prLife[i] = 0;
        }
        ringOn = false;
    }

    /** Враги на места (кроме побеждённых хозяев арен). */
    void resetEnemies() {
        for (int i = 0; i < nen; i++) {
            Actor a = en[i];
            int b = a.type == Defs.BELLMAN ? 0 : a.type == Defs.MISTRESS ? 1 : -1;
            if ((b >= 0 && (bossDead & (1 << b)) != 0) || (peace && b < 0)) {
                a.set(Actor.S_DEAD);
                a.deadT = 1000;
                a.hp = 0;
                continue;
            }
            a.x = a.homeX;
            a.z = a.homeZ;
            a.y = w.floorAt(a.x, a.z);
            a.vy = 0;
            a.hd = a.homeHd;
            a.hpMax = Defs.HP[a.type];
            a.hp = a.hpMax;
            a.poise = Defs.POISE[a.type];
            a.poiseWait = 0;
            a.set(Actor.S_IDLE);
            a.ai = Actor.AI_IDLE;
            a.cool = 0;
            a.phase = 0;
            a.combo = 0;
            a.deadT = 0;
            a.flash = 0;
            a.seeWait = i % 5;
        }
        ringCool = 0;
    }

    /** Отдых у светца: здоровье, живица, враги, сохранение. */
    void restHere(int r) {
        boolean first = (litMask & (1 << r)) == 0;
        litMask |= 1 << r;
        respawnAt(r);
        pl.hd = 0;          // лицом к светцу: огонь в кадре над меню
        camYaw = pl.hd;
        snapCamera();
        events |= EV_REST | EV_SAVE;
        sfx |= SFX_REST;
        say(first ? "Светец зажжён" : "Пламя ровное. Враги вернулись");
    }

    /** Перенестись к другому зажжённому светцу (из меню отдыха). */
    boolean travel(int r) {
        if ((litMask & (1 << r)) == 0) {
            return false;
        }
        restHere(r);
        events &= ~EV_REST;
        return true;
    }

    /** Ходок погиб: искры остаются на месте, прежние сгорают. */
    private void die() {
        Actor p = pl;
        p.set(Actor.S_DEAD);
        p.deadT = 0;
        p.hp = 0;
        deaths++;
        lost = dropOn ? dropAmt : 0;
        dropOn = false;
        if (sparks > 0) {
            dropOn = true;
            dropAmt = sparks;
            boolean fell = p.y < safeY - Defs.FALL_HURT || w.floorAt(p.x, p.z) < safeY - Defs.FALL_HURT;
            dropX = fell ? safeX : p.x;
            dropZ = fell ? safeZ : p.z;
            dropY = fell ? safeY : w.floorAt(p.x, p.z);
            sparks = 0;
        }
        lock = -1;
    }

    /** После экрана гибели: у последнего светца, враги на местах, хозяин арены снова цел. */
    void revive() {
        if (boss >= 0) {
            boss = -1;
        }
        respawnAt(rest);
        events |= EV_SAVE;
    }

    void say(String s) {
        msg = s;
        msgT = 70;
    }

    void hintSet(int h) {
        hint = h;
        hintT = 22;
    }

    // ================= шаг =================

    /** Шаг игры: held - удерживаемые клавиши, tap - нажатые с прошлого шага. */
    void step(int held, int tap) {
        tick++;
        if (msgT > 0) {
            msgT--;
        }
        if (shake > 0) {
            shake--;
        }
        if (hintT > 0) {
            hintT--;
        }
        if (bufT > 0) {
            bufT--;
            if (bufT == 0) {
                buf = 0;
            }
        }
        if (stop > 0) {
            // стоп-кадр попадания: мир стоит, нажатия - в буфер
            stop--;
            int a = tap & (K_ATK | K_HEAVY | K_ROLL | K_HEAL);
            if (a != 0) {
                buf = a;
                bufT = 9;
            }
            camera(held);
            quietT = 0;
            return;
        }
        // камера руками (в захвате её ведёт цель)
        if (lock < 0) {
            if ((held & K_CAML) != 0) {
                camYaw -= CAM_ROT;
            }
            if ((held & K_CAMR) != 0) {
                camYaw += CAM_ROT;
            }
        }
        if ((tap & K_LOCK) != 0 && pl.alive()) {
            lockKey();
        }
        player(held, tap);
        for (int i = 0; i < nen; i++) {
            enemy(en[i]);
        }
        separate();
        shots();
        ring();
        world();
        camera(held);
        if (tower && towerAlive == 0 && pl.alive()) {
            if (towerWave < towerWaves) {
                if (++towerWait >= 14) {
                    towerWait = 0;
                    towerWave++;
                    spawnTowerWave();
                    say(towerHall == TH_ROUTE ? "Прорыв! Вперёд!" : "Волна " + towerWave + "/" + towerWaves);
                    sfx |= SFX_WARN;
                }
            } else if (++towerWait >= 24) {
                towerWait = 0;
                rollBoons();
                events |= EV_BOON;
            }
        }
        boolean quiet = pl.state == Actor.S_IDLE && w.elDir == 0 && !ringOn && msgT == 0 && (held & ~K_BLOCK) == 0
            && tap == 0 && !(tower && towerAlive == 0);
        if (quiet) {
            for (int i = 0; i < MAXP && quiet; i++) {
                quiet = prLife[i] == 0;
            }
            for (int i = 0; i < nen && quiet; i++) {
                Actor a = en[i];
                quiet = (a.ai == Actor.AI_IDLE && a.state == Actor.S_IDLE) || (a.state == Actor.S_DEAD && a.deadT > 60);
            }
        }
        quietT = quiet ? quietT + 1 : 0;
    }

    // ================= ходок =================

    private void player(int held, int tap) {
        Actor p = pl;
        p.t++;
        p.wpn = weapon;
        if (p.flash > 0) {
            p.flash--;
        }
        if (p.state == Actor.S_DEAD) {
            p.deadT++;
            if (p.deadT == 50) {
                events |= EV_DIED;
            }
            ground(p, false);
            return;
        }
        // выносливость
        if (p.stWait > 0) {
            p.stWait--;
        } else if (p.state != Actor.S_WIND && p.state != Actor.S_ACT && p.state != Actor.S_ROLL
                && p.state != Actor.S_HOP && p.st16 < p.stMax16) {
            int reg = p.state == Actor.S_BLOCK ? Defs.ST_REGEN16 / Defs.BLOCK_REGEN_DIV : Defs.ST_REGEN16;
            if (boon[BN_STAM] > 0) {
                reg = reg * (100 + boon[BN_STAM] * 35) / 100;
            }
            p.st16 += reg;
            if (p.st16 > p.stMax16) {
                p.st16 = p.stMax16;
            }
        }
        // нажатия во время занятости - в буфер (8 шагов, последнее нажатие главное); во второй половине
        // восстановления после удара перекат и блок прерывают его
        int act = tap & (K_ATK | K_HEAVY | K_ROLL | K_HEAL);
        boolean late = p.state == Actor.S_REC && p.t * 2 >= p.rec;
        if (late && (((act | buf) & K_ROLL) != 0 || (held & K_BLOCK) != 0)) {
            act = (act | buf) & K_ROLL;
            buf = 0;
            bufT = 0;
            p.set(Actor.S_IDLE);
        }
        if (p.busy() && act != 0) {
            buf = act;
            bufT = 9;
            act = 0;
        } else if (!p.busy() && act == 0 && buf != 0) {
            act = buf;
            buf = 0;
            bufT = 0;
        }
        int mv = moveDir(held);
        if (mv >= 0) {
            lastMoveHd = mv;
            lastMoveT = tick;
        }
        Actor tg = lock >= 0 ? en[lock] : null;
        switch (p.state) {
            case Actor.S_IDLE:
            case Actor.S_MOVE:
            case Actor.S_BLOCK:
                free(p, held, tap, act, mv, tg);
                break;
            case Actor.S_WIND:
                if (tg != null && p.t < p.wind * 2 / 3) {
                    turn(p, Mth.angle(tg.x - p.x, tg.z - p.z), 4000);
                }
                if (charging) {
                    if ((held & K_ATK) == 0) {
                        charging = false;
                    } else if (p.t >= Defs.HOLD_T) {
                        // удержал 5 - удар становится тяжёлым
                        charging = false;
                        p.heavy = true;
                        int[] wh = Defs.WH;
                        int o = weapon * Defs.WW;
                        p.wind = wh[o + Defs.W_WIND];
                        p.act = wh[o + Defs.W_ACT];
                        p.rec = wh[o + Defs.W_REC];
                        spend(wh[o + Defs.W_ST] - Defs.WL[o + Defs.W_ST]);
                    }
                }
                if (p.t >= p.wind && !charging) {
                    p.set(Actor.S_ACT);
                    swingNo++;
                    p.swing = swingNo;
                }
                break;
            case Actor.S_ACT: {
                int o = weapon * Defs.WW;
                int[] tb = p.heavy ? Defs.WH : Defs.WL;
                lunge(p, tb[o + Defs.W_LUNGE]);
                playerHits(tb[o + Defs.W_DMG], tb[o + Defs.W_REACH], tb[o + Defs.W_ARC], tb[o + Defs.W_PDMG]);
                if (p.t >= p.act) {
                    p.set(Actor.S_REC);
                }
                break;
            }
            case Actor.S_REC:
                if (p.t >= p.rec) {
                    p.set(Actor.S_IDLE);
                }
                break;
            case Actor.S_ROLL:
                if (p.t <= 11) {
                    int v = p.t < 9 ? Defs.ROLL_V : Defs.ROLL_V / 2;
                    move(p, Mth.sin(p.atk) * v >> 16, Mth.cos(p.atk) * v >> 16, false);
                }
                if (p.t == 5 && boon[BN_STAGROLL] > 0) {
                    int pd = boon[BN_STAGROLL] * 30;
                    for (int i = 0; i < nen; i++) {
                        Actor e = en[i];
                        if (e.alive() && Mth.abs(e.x - p.x) < 380 && Mth.abs(e.z - p.z) < 380
                                && Mth.abs(e.y - p.y) < 200) {
                            damageEnemy(e, 4, pd, false);
                        }
                    }
                }
                if (p.t >= Defs.ROLL_T) {
                    p.set(Actor.S_IDLE);
                }
                break;
            case Actor.S_HOP:
                if (p.t <= 6) {
                    move(p, -(p.fx() * Defs.HOP_V >> 16), -(p.fz() * Defs.HOP_V >> 16), false);
                }
                if (p.t >= Defs.HOP_T) {
                    p.set(Actor.S_IDLE);
                }
                break;
            case Actor.S_FLINCH:
                if (p.t < 5) {
                    move(p, -(p.fx() * 14 >> 16), -(p.fz() * 14 >> 16), false);
                }
                if (p.t >= Defs.FLINCH_T) {
                    p.set(Actor.S_IDLE);
                }
                break;
            case Actor.S_STAGGER:
                if (p.t < 6) {
                    move(p, -(p.fx() * 20 >> 16), -(p.fz() * 20 >> 16), false);
                }
                if (p.t >= p.wind) {
                    p.set(Actor.S_IDLE);
                }
                break;
            case Actor.S_HEAL:
                if (p.t == Defs.HEAL_AT) {
                    p.hp += p.hpMax * (Defs.HEAL_PCT + boon[BN_FLASK] * 15) / 100;
                    if (p.hp > p.hpMax) {
                        p.hp = p.hpMax;
                    }
                }
                if (p.t >= Defs.HEAL_T) {
                    p.set(Actor.S_IDLE);
                }
                break;
            case Actor.S_RIPOSTE: {
                Actor v = p.atk >= 0 && p.atk < nen ? en[p.atk] : null;
                if (v != null && p.t == 12 && v.alive()) {
                    int o = weapon * Defs.WW;
                    int d = playerDmg(Defs.WL[o + Defs.W_DMG]) * Defs.BACKSTAB[weapon];
                    v.flash = 4;
                    damageEnemy(v, d, 0, true);
                    if (boon[BN_CRIT] > 0) {
                        p.hp = Math.min(p.hpMax, p.hp + p.hpMax * (25 * boon[BN_CRIT]) / 100);
                    }
                }
                if (p.t >= Defs.RIPOSTE_T) {
                    p.set(Actor.S_IDLE);
                }
                break;
            }
            case Actor.S_USE:
                if (p.t >= 16) {
                    p.set(Actor.S_IDLE);
                }
                break;
            case Actor.S_FALL:
                break;
            default:
                p.set(Actor.S_IDLE);
        }
        ground(p, false);
        if (p.state != Actor.S_FALL && p.state != Actor.S_DEAD && p.vy == 0 && !World.onLift(p.x, p.z)) {
            safeX = p.x;
            safeZ = p.z;
            safeY = p.y;
        }
    }

    /** Направление движения по клавишам относительно камеры или -1. */
    private int moveDir(int held) {
        int f = 0, s = 0;
        if ((held & K_UP) != 0) {
            f++;
        }
        if ((held & K_DOWN) != 0) {
            f--;
        }
        if ((held & K_RIGHT) != 0 || (lock >= 0 && (held & K_CAMR) != 0)) {
            s++;
        }
        if ((held & K_LEFT) != 0 || (lock >= 0 && (held & K_CAML) != 0)) {
            s--;
        }
        if (f == 0 && s == 0) {
            return -1;
        }
        int a = f > 0 ? (s > 0 ? 8192 : s < 0 ? -8192 : 0) : f < 0 ? (s > 0 ? 24576 : s < 0 ? -24576 : 32768)
            : (s > 0 ? 16384 : -16384);
        return (camYaw + a) & 0xFFFF;
    }

    /** Ходок свободен: движение, блок, действия. */
    private void free(Actor p, int held, int tap, int act, int mv, Actor tg) {
        // 5 у светца, ворота, подъёмника, завесы - действие вместо удара
        if ((act & K_ATK) != 0 && prompt != P_NONE) {
            use();
            return;
        }
        if ((act & K_ROLL) != 0 && p.st16 > 0) {
            int rCost = Defs.ROLL_ST * Math.max(40, 100 - boon[BN_ROLL] * 25) / 100;
            spend(rCost);
            int d = mv >= 0 ? mv : tick - lastMoveT <= 8 ? lastMoveHd : -1;
            if (d < 0) {
                if (tg != null) {
                    p.hd = Mth.angle(tg.x - p.x, tg.z - p.z);
                }
                p.set(Actor.S_HOP);
                return;
            }
            p.atk = d;
            p.hd = d;
            p.set(Actor.S_ROLL);
            return;
        }
        if ((act & (K_ATK | K_HEAVY)) != 0 && p.st16 > 0) {
            // добить открытого (после отбива) или ударить в спину
            int v = riposteTarget(p);
            if (v >= 0) {
                Actor e = en[v];
                p.hd = Mth.angle(e.x - p.x, e.z - p.z);
                p.atk = v;
                p.set(Actor.S_RIPOSTE);
                boolean open = e.state == Actor.S_OPEN;
                if (open) {
                    ripostes++;
                    hintSet(H_RIPOSTE);
                } else {
                    backstabs++;
                    hintSet(H_BACKSTAB);
                }
                e.set(Actor.S_VICTIM);
                e.combo = 0;
                // добивание - лицом к ходоку, удар в спину - спиной
                e.hd = open ? (p.hd + 32768) & 0xFFFF : p.hd;
                return;
            }
            boolean heavy = (act & K_HEAVY) != 0;
            int o = weapon * Defs.WW;
            int[] tb = heavy ? Defs.WH : Defs.WL;
            spend(tb[o + Defs.W_ST]);
            p.heavy = heavy;
            p.wind = tb[o + Defs.W_WIND];
            p.act = tb[o + Defs.W_ACT];
            p.rec = tb[o + Defs.W_REC];
            charging = !heavy && (held & K_ATK) != 0;
            if (tg != null) {
                p.hd = Mth.angle(tg.x - p.x, tg.z - p.z);
            } else if (mv >= 0) {
                p.hd = mv;
            }
            p.set(Actor.S_WIND);
            react();
            return;
        }
        if ((act & K_HEAL) != 0) {
            if (flasks > 0) {
                flasks--;
                p.set(Actor.S_HEAL);
            } else {
                say("Живица кончилась");
            }
            return;
        }
        if ((held & K_BLOCK) != 0) {
            if (p.state != Actor.S_BLOCK) {
                p.set(Actor.S_BLOCK);
                parryFresh = (tap & K_BLOCK) != 0;
            }
            if (tg != null) {
                turn(p, Mth.angle(tg.x - p.x, tg.z - p.z), 3000);
            }
            return;
        }
        if (p.state == Actor.S_BLOCK) {
            p.set(Actor.S_IDLE);
        }
        if (mv >= 0) {
            if (p.state != Actor.S_MOVE) {
                p.set(Actor.S_MOVE);
            }
            if (tg != null) {
                turn(p, Mth.angle(tg.x - p.x, tg.z - p.z), 4000);
            } else {
                turn(p, mv, 8192);
            }
            int v = Defs.RUN_V;
            if (move(p, Mth.sin(mv) * v >> 16, Mth.cos(mv) * v >> 16, false)) {
                p.walk += v;
            }
        } else {
            if (p.state != Actor.S_IDLE) {
                p.set(Actor.S_IDLE);
            }
            if (tg != null) {
                turn(p, Mth.angle(tg.x - p.x, tg.z - p.z), 3000);
            }
        }
    }

    private void spend(int st) {
        pl.st16 -= st << 4;
        if (pl.st16 < -(20 << 4)) {
            pl.st16 = -(20 << 4);
        }
        pl.stWait = Defs.ST_DELAY;
    }

    /** Повернуть курс к цели не больше чем на step за шаг. */
    static void turn(Actor a, int to, int step) {
        int d = Mth.dang(to, a.hd);
        if (d > step) {
            d = step;
        } else if (d < -step) {
            d = -step;
        }
        a.hd = (a.hd + d) & 0xFFFF;
    }

    /** Враг для добивания: открыт после отбива перед ходоком или стоит спиной вплотную. */
    private int riposteTarget(Actor p) {
        for (int i = 0; i < nen; i++) {
            Actor e = en[i];
            if (!e.alive() || (Defs.PROPS[e.type] & Defs.BOSS) != 0) {
                continue;
            }
            int dx = e.x - p.x, dz = e.z - p.z;
            if (Mth.abs(dx) > 400 || Mth.abs(dz) > 400 || Mth.abs(e.y - p.y) > 128) {
                continue;
            }
            int d = Mth.len(dx, dz);
            int toE = Mth.angle(dx, dz);
            if (e.state == Actor.S_OPEN && d <= 400) {
                return i;
            }
            // в спину: враг не дерётся, ходок за его спиной (угол между курсом врага и направлением на него)
            boolean calm = e.state == Actor.S_IDLE || e.state == Actor.S_MOVE;
            if (calm && d <= Defs.BS_DIST && Mth.abs(Mth.dang(toE, e.hd)) < Defs.BS_ANG
                    && Mth.abs(Mth.dang(toE, p.hd)) < 60 * Defs.DEG && e.type != Defs.CRAWL && e.type != Defs.DOG
                    && e.type != Defs.BRUTE) {
                return i;
            }
        }
        return -1;
    }

    /** Рывок вперёд в ударе (не ближе к цели, чем впритык). */
    private void lunge(Actor a, int v) {
        if (v <= 0) {
            return;
        }
        if (a == pl && lock >= 0) {
            Actor t = en[lock];
            int d = Mth.len(t.x - a.x, t.z - a.z);
            if (d < Defs.RAD[t.type] + Defs.RAD[a.type] + 40) {
                return;
            }
        }
        move(a, a.fx() * v >> 16, a.fz() * v >> 16, a != pl);
    }

    /** Удар ходока задевает врагов в дуге: урон, устойчивость, щит. */
    private void playerHits(int dmg, int reach, int arc, int pdmg) {
        Actor p = pl;
        for (int i = 0; i < nen; i++) {
            Actor e = en[i];
            if (!e.alive() || e.hitBy == p.swing || e.state == Actor.S_VICTIM) {
                continue;
            }
            if (!inArc(p, e, reach, arc)) {
                continue;
            }
            e.hitBy = p.swing;
            // щит спереди: лёгкий удар отскакивает, тяжёлый ломает стойку
            if ((Defs.PROPS[e.type] & Defs.GUARD) != 0 && (e.state == Actor.S_IDLE || e.state == Actor.S_MOVE)
                    && facing(e, p, 70 * Defs.DEG)) {
                if (!p.heavy) {
                    p.set(Actor.S_FLINCH);
                    p.t = 3;
                    spend(10);
                    e.flash = 2;
                    alert(e);
                    continue;
                }
                e.combo = 0;
                e.set(Actor.S_STAGGER);
                e.wind = Defs.STAGGER_T;
                damageEnemy(e, playerDmg(dmg) / 2, 0, false);
                continue;
            }
            e.flash = 3;
            int pd = p.heavy && boon[BN_HEAVY] > 0 ? pdmg * (100 + boon[BN_HEAVY] * 30) / 100 : pdmg;
            damageEnemy(e, playerDmg(dmg), pd, false);
            counterReady = false;
            // стоп-кадр: удар «вязнет» в цели (только у ходока)
            stop = p.heavy ? Defs.STOP_H : Defs.STOP_L;
            stopV = e;
            sfx |= SFX_HIT;
        }
    }

    /** Враги рядом видят замах ходока: пепельники и копейщики иногда отскакивают. */
    private void react() {
        for (int i = 0; i < nen; i++) {
            Actor e = en[i];
            if (!e.alive() || e.ai != Actor.AI_FIGHT || (e.state != Actor.S_IDLE && e.state != Actor.S_MOVE)) {
                continue;
            }
            if (e.type != Defs.ASH && e.type != Defs.SPEAR && e.type != Defs.SLING) {
                continue;
            }
            int dx = e.x - pl.x, dz = e.z - pl.z;
            if (Mth.abs(dx) < 3 * 256 && Mth.abs(dz) < 3 * 256 && rnd(100) < 15) {
                e.hd = Mth.angle(dx, dz);
                e.set(Actor.S_HOP);
            }
        }
    }

    /** Цель b в дуге удара a: расстояние до края цели не больше reach, угол не больше arc. */
    boolean inArc(Actor a, Actor b, int reach, int arc) {
        int dx = b.x - a.x, dz = b.z - a.z;
        if (Mth.abs(dx) > reach + 300 || Mth.abs(dz) > reach + 300 || Mth.abs(b.y - a.y) > 400) {
            return false;
        }
        int d = Mth.len(dx, dz);
        if (d - Defs.RAD[b.type] > reach) {
            return false;
        }
        if (d < Defs.RAD[b.type] + Defs.RAD[a.type]) {
            return true;    // вплотную - попадает при любом угле в пределах полукруга
        }
        // угловой размер цели: прибавить к дуге atan(радиус / d) ~ радиус / d
        int extra = Defs.RAD[b.type] * 10430 / (d + 1);
        return Mth.abs(Mth.dang(Mth.angle(dx, dz), a.hd)) <= arc + extra;
    }

    /** b видит a спереди (в пределах угла). */
    static boolean facing(Actor b, Actor a, int ang) {
        return Mth.abs(Mth.dang(Mth.angle(a.x - b.x, a.z - b.z), b.hd)) <= ang;
    }

    private void damageEnemy(Actor e, int d, int pdmg, boolean finisher) {
        alert(e);
        e.hp -= d;
        if (e.hp <= 0) {
            kill(e);
            return;
        }
        if (finisher) {
            return;
        }
        e.poise -= pdmg;
        e.poiseWait = 75;
        boolean armor = (Defs.PROPS[e.type] & Defs.ARMOR) != 0;
        if (e.poise <= 0) {
            e.poise = Defs.POISE[e.type];
            e.combo = 0;
            e.set(Actor.S_STAGGER);
            e.wind = (Defs.PROPS[e.type] & Defs.BOSS) != 0 ? 40 : Defs.STAGGER_T;
            if ((Defs.PROPS[e.type] & (Defs.ARMOR | Defs.BOSS)) != 0) {
                hintSet(H_BREAK);
            }
        } else if (!armor && e.state != Actor.S_ACT && e.state != Actor.S_STAGGER && e.state != Actor.S_OPEN) {
            e.combo = 0;
            e.set(Actor.S_FLINCH);
        }
    }

    private void kill(Actor e) {
        e.hp = 0;
        e.set(Actor.S_DEAD);
        e.deadT = 0;
        sparks += Defs.SPARKS[e.type];
        if (lock >= 0 && en[lock] == e) {
            lock = -1;
        }
        if (tower) {
            towerKills++;
            if (towerAlive > 0) {
                towerAlive--;
            }
            if (boon[BN_VAMP] > 0 && pl.alive()) {
                pl.hp = Math.min(pl.hpMax, pl.hp + boon[BN_VAMP] * 14);
            }
            if ((Defs.PROPS[e.type] & Defs.BOSS) != 0) {
                boss = -1;
                ringOn = false;
                clearShots();
                say("Зал " + towerFloor + " очищен!");
                sfx |= SFX_REST;
            }
            return;
        }
        int b = e.type == Defs.BELLMAN ? 0 : e.type == Defs.MISTRESS ? 1 : -1;
        if (b >= 0) {
            bossDead |= 1 << b;
            boss = -1;
            w.fogOn[b] = false;
            if (b == 0) {
                w.gateOpen[2] = true;
                w.applyDynamic();
                say("Звонарь умолк. Решётка спуска поднялась");
            } else {
                say("Рудная Хозяйка повержена");
                events |= EV_END;
            }
            events |= EV_SAVE | EV_BOSS;
            ringOn = false;
            clearShots();
        }
    }

    private void alert(Actor e) {
        if (e.ai == Actor.AI_IDLE) {
            e.ai = Actor.AI_FIGHT;
            e.cool = 4;
        }
    }

    /** Удар врага e (вид atk) попал по ходоку: перекат, отбив, блок, вздрагивание. */
    private void hitPlayer(Actor e, int atk, int dmg) {
        Actor p = pl;
        if (!p.alive() || p.state == Actor.S_RIPOSTE) {
            return;
        }
        if (p.iframes()) {
            dodged++;
            if (dodged < 4 || (dodged & 7) == 0) {
                hintSet(H_DODGE);
            }
            return;
        }
        int fl = Defs.at(atk, Defs.FLAGS);
        if (p.state == Actor.S_BLOCK && facing(p, e, 60 * Defs.DEG) && (fl & Defs.RED) == 0) {
            if (parryFresh && p.t < Defs.PARRY_WIN) {
                // отвод: блок поднят в последний момент - ни урона, ни выносливости
                sfx |= SFX_PARRY;
                if (boon[BN_COUNTER] > 0) {
                    counterReady = true;
                }
                if (boon[BN_PARRY] > 0) {
                    damageEnemy(e, boon[BN_PARRY] * 28, 10, false);
                    if (!e.alive()) {
                        return;
                    }
                }
                if ((Defs.PROPS[e.type] & Defs.PARRY) != 0 && (fl & Defs.UNPARRY) == 0) {
                    parried++;
                    e.combo = 0;
                    e.set(Actor.S_OPEN);
                    e.flash = 4;
                    hintSet(H_PARRY);
                    return;
                }
                deflects++;
                hintSet(H_DEFLECT);
                e.poise -= Defs.DEFLECT_POISE;
                e.poiseWait = 75;
                if (e.poise <= 0) {
                    e.poise = Defs.POISE[e.type];
                    e.combo = 0;
                    e.set(Actor.S_STAGGER);
                    e.wind = (Defs.PROPS[e.type] & Defs.BOSS) != 0 ? 40 : Defs.STAGGER_T;
                    hintSet(H_BREAK);
                } else if ((Defs.PROPS[e.type] & Defs.ARMOR) == 0) {
                    e.combo = 0;
                    e.set(Actor.S_FLINCH);
                }
                return;
            }
            int cost = dmg * Defs.BLOCK_ST16;
            blocked++;
            sfx |= SFX_GUARD;
            if (p.st16 < cost) {
                p.st16 = 0;
                p.stWait = Defs.ST_DELAY;
                p.set(Actor.S_STAGGER);
                p.wind = Defs.GUARDBREAK_T;
                hintSet(H_GBREAK);
                hurt(dmg / 2);
                return;
            }
            p.st16 -= cost;
            p.stWait = Defs.ST_DELAY;
            hurt(dmg * Defs.BLOCK_PASS / 100);
            return;
        }
        p.flash = 3;
        shake = 6;
        boolean isTBoss = tower && ((Defs.PROPS[e.type] & Defs.BOSS) != 0
            || (towerBoss1 >= 0 && e == en[towerBoss1]) || (towerBoss2 >= 0 && e == en[towerBoss2]));
        int effDmg = isTBoss && towerMod == 3 ? dmg * 130 / 100 : dmg;
        hurt(effDmg);
        if (!p.alive()) {
            return;
        }
        // тяжёлый удар в действии не прерывается («держит удар»)
        if (p.state == Actor.S_ACT && p.heavy) {
            return;
        }
        p.hd = Mth.angle(e.x - p.x, e.z - p.z);
        charging = false;
        if (dmg >= 40) {
            p.set(Actor.S_STAGGER);
            p.wind = 20;
        } else {
            p.set(Actor.S_FLINCH);
        }
    }

    /** Урон ходоку снаружи (проверки: гибель по сценарию). */
    void debugHurt(int d) {
        hurt(d);
    }

    private void hurt(int d) {
        if (d <= 0) {
            return;
        }
        pl.hp -= d;
        sfx |= SFX_HURT;
        if (pl.hp <= 0) {
            if (tower && boon[BN_REVIVE] > 0 && d < 50000) {
                boon[BN_REVIVE]--;
                pl.hp = Math.max(1, pl.hpMax * 30 / 100);
                pl.flash = 6;
                say("Вторая искра!");
                sfx |= SFX_REST;
                return;
            }
            die();
            sfx |= SFX_DIE;
        }
    }

    // ================= захват цели =================

    private void lockKey() {
        int cur = lock;
        int best = -1, bestKey = Integer.MAX_VALUE;
        int curAng = cur >= 0 ? Mth.dang(Mth.angle(en[cur].x - pl.x, en[cur].z - pl.z), camYaw) : 0;
        for (int i = 0; i < nen; i++) {
            Actor e = en[i];
            if (!e.alive() || i == cur) {
                continue;
            }
            int dx = e.x - pl.x, dz = e.z - pl.z;
            if (Mth.abs(dx) > 12 * 256 || Mth.abs(dz) > 12 * 256) {
                continue;
            }
            int d = Mth.len(dx, dz);
            if (d > 12 * 256 || Mth.abs(e.y - pl.y) > 3 * 256) {
                continue;
            }
            int a = Mth.dang(Mth.angle(dx, dz), camYaw);
            if (Mth.abs(a) > 75 * Defs.DEG && d > 4 * 256) {
                continue;
            }
            if (!w.clear(pl.x, pl.z, pl.y + 360, e.x, e.z, e.y + 300)) {
                continue;
            }
            int key;
            if (cur < 0) {
                key = d + Mth.abs(a) / 16;       // ближний и ближе к центру взгляда
            } else {
                // следующий правее нынешнего, по кругу
                int rel = a - curAng;
                key = rel > 0 ? rel : rel + 65536;
            }
            if (key < bestKey) {
                bestKey = key;
                best = i;
            }
        }
        lock = best;
        if (best >= 0) {
            alertLook();
        }
    }

    private void alertLook() {
        // захват сам по себе врага не будит
    }

    // ================= враги =================

    private void enemy(Actor e) {
        if (e.state == Actor.S_DEAD) {
            if (e.deadT < 1000) {
                e.deadT++;
            }
            return;
        }
        Actor p = pl;
        int dx = p.x - e.x, dz = p.z - e.z;
        boolean near = Mth.abs(dx) < 20 * 256 && Mth.abs(dz) < 20 * 256;
        if (!near && e.ai == Actor.AI_IDLE) {
            return;
        }
        e.t++;
        if (e.flash > 0) {
            e.flash--;
        }
        if (e.cue > 0) {
            e.cue--;
        }
        if (e.poiseWait > 0 && --e.poiseWait == 0) {
            e.poise = Defs.POISE[e.type];
        }
        int dist = Mth.len(dx, dz);
        int toP = Mth.angle(dx, dz);
        boolean bossT = (Defs.PROPS[e.type] & Defs.BOSS) != 0;
        int spd = Defs.SPEED[e.type];
        if (bossT && e.phase > 0) {
            spd = spd * 5 / 4;
        }
        switch (e.state) {
            case Actor.S_WIND: {
                int a = e.atk;
                int kind = Defs.at(a, Defs.KIND);
                // предупреждение: вспышка и звук за 0.44 с до удара
                if (e.t == (e.wind > Defs.WARN_T ? e.wind - Defs.WARN_T : 1)) {
                    e.cue = 4;
                    if (dist < 10 * 256) {
                        sfx |= SFX_WARN;
                    }
                }
                if (e.t < e.wind * 2 / 3) {
                    turn(e, toP, bossT ? 900 : 1400);
                    if (kind == Defs.K_LEAP) {
                        e.aimX = p.x;
                        e.aimZ = p.z;
                    }
                }
                if (e.t >= e.wind) {
                    e.set(Actor.S_ACT);
                    swingNo++;
                    e.swing = swingNo;
                    startAct(e, a);
                }
                break;
            }
            case Actor.S_ACT:
                act(e, e.atk);
                if (e.t >= e.act) {
                    e.set(Actor.S_REC);
                }
                break;
            case Actor.S_REC:
                if (e.t >= e.rec) {
                    e.set(Actor.S_IDLE);
                    e.cool = (bossT ? 8 : 12) + rnd(bossT ? 14 : 24);
                    if (bossT && (e.phase > 0 || (tower && towerMod == 1))) {
                        e.cool = e.cool * 2 / 3;
                    }
                    // продолжения: второй взмах, двойной укол, мах переходит в удар билом
                    if (e.combo > 0 && e.ai == Actor.AI_FIGHT) {
                        int nx = e.combo;
                        e.combo = 0;
                        startAtk(e, nx);
                    }
                }
                break;
            case Actor.S_HOP:
                // отскок от замаха ходока
                if (e.t <= 6) {
                    int hv = bossT ? 64 : 30;
                    move(e, e.fx() * hv >> 16, e.fz() * hv >> 16, true);
                }
                if (e.t >= 9) {
                    e.hd = toP;
                    e.set(Actor.S_IDLE);
                    e.cool = 3;
                    if (e.combo > 0) {
                        int nx = e.combo;
                        e.combo = 0;
                        startAtk(e, nx);
                    }
                }
                break;
            case Actor.S_FLINCH:
                if (e.t < 4) {
                    move(e, -(e.fx() * 10 >> 16), -(e.fz() * 10 >> 16), true);
                }
                if (e.t >= 8) {
                    e.set(Actor.S_IDLE);
                    e.cool = 2;
                }
                break;
            case Actor.S_STAGGER:
                if (e.t >= e.wind) {
                    e.set(Actor.S_IDLE);
                    e.cool = 6;
                }
                break;
            case Actor.S_OPEN:
                if (e.t >= Defs.OPEN_T) {
                    e.set(Actor.S_IDLE);
                    e.cool = 4;
                }
                break;
            case Actor.S_VICTIM:
                if (e.t >= Defs.RIPOSTE_T + 20) {
                    e.set(Actor.S_IDLE);
                    e.cool = 6;
                }
                break;
            default:
                think(e, dist, toP, spd);
        }
        // в прыжке высоту ведёт сам удар
        if (e.state != Actor.S_ACT || Defs.at(e.atk, Defs.KIND) != Defs.K_LEAP) {
            ground(e, true);
        }
    }

    /** Решение врага: заметить, подойти, держать дистанцию, ударить, вернуться домой. */
    private void think(Actor e, int dist, int toP, int spd) {
        Actor p = pl;
        int ty = e.type;
        boolean bossT = (Defs.PROPS[ty] & Defs.BOSS) != 0;
        if (noAi) {
            if (e.state == Actor.S_MOVE) {
                e.set(Actor.S_IDLE);
            }
            return;
        }
        if (e.ai == Actor.AI_IDLE) {
            if (e.state != Actor.S_IDLE) {
                e.set(Actor.S_IDLE);
            }
            if (bossT || !p.alive()) {
                return;     // хозяин арены ждёт, пока ходок войдёт в завесу
            }
            if (--e.seeWait <= 0) {
                e.seeWait = 5;
                if (dist < Defs.SIGHT[ty] && Mth.abs(p.y - e.y) < 3 * 256
                        && (dist < 3 * 256 || Mth.abs(Mth.dang(toP, e.hd)) < 65 * Defs.DEG)
                        && w.clear(e.x, e.z, e.y + 380, p.x, p.z, p.y + 300)) {
                    e.ai = Actor.AI_FIGHT;
                    e.cool = 6 + rnd(10);
                }
            }
            return;
        }
        if (e.ai == Actor.AI_RETURN) {
            int hx = e.homeX - e.x, hz = e.homeZ - e.z;
            int hd = Mth.len(hx, hz);
            if (hd < 40) {
                e.ai = Actor.AI_IDLE;
                e.hp = e.hpMax;
                e.hd = e.homeHd;
                e.set(Actor.S_IDLE);
                return;
            }
            int a = Mth.angle(hx, hz);
            turn(e, a, 2000);
            walk(e, a, spd);
            return;
        }
        // бой
        int lx = e.x - e.homeX, lz = e.z - e.homeZ;
        if (!p.alive() || (!bossT && Mth.abs(lx) + Mth.abs(lz) > 16 * 256)
                || (!bossT && dist > Defs.SIGHT[ty] + 6 * 256)) {
            e.ai = Actor.AI_RETURN;
            return;
        }
        turn(e, toP, bossT ? 900 : ty == Defs.DOG || ty == Defs.CRAWL ? 2200 : 1500);
        if (bossT && e.phase == 0 && e.hp * 2 <= e.hpMax) {
            // вторая фаза: набат / рудный град сразу
            e.phase = 1;
            ringCool = 0;
            say(ty == Defs.BELLMAN ? "Звонарь бьёт в набат!" : "Хозяйка сыплет рудой!");
            startAtk(e, ty == Defs.BELLMAN ? Defs.B1_RING : Defs.B2_SHARDS);
            return;
        }
        if (ringCool > 0 && bossT) {
            ringCool--;
        }
        // стрелок и копейщик не дают подойти вплотную - отходят даже между ударами
        if ((ty == Defs.SLING && dist < 3 * 256) || (ty == Defs.SPEAR && dist < 300)) {
            walk(e, (toP + 32768) & 0xFFFF, spd * 3 / 4);
            if (e.cool > 0) {
                e.cool--;
            }
            return;
        }
        // промах ходока рядом - наказать: половина врагов бьёт сразу
        if (p.state == Actor.S_REC && p.t == 1 && dist < 3 * 256 && e.cool > 0 && rnd(2) == 0) {
            e.cool = 0;
        }
        if (e.cool > 0) {
            e.cool--;
            hover(e, dist, toP, spd);
            return;
        }
        int a = choose(e, dist);
        if (a >= 0) {
            startAtk(e, a);
            return;
        }
        if (a == -2) {
            // отскок, а за ним сразу прыжок
            e.hd = (toP + 32768) & 0xFFFF;
            e.set(Actor.S_HOP);
            e.combo = Defs.B2_LEAP;
            return;
        }
        // подойти на свою дистанцию (стрелок - отойти, если близко)
        int want = Defs.RANGE[ty];
        if (dist > want) {
            walk(e, toP, spd);
        } else if (ty == Defs.SLING || ty == Defs.SPEAR) {
            if (dist < want * 2 / 3) {
                walk(e, (toP + 32768) & 0xFFFF, spd * 3 / 4);
            } else {
                hover(e, dist, toP, spd);
            }
        } else {
            hover(e, dist, toP, spd);
        }
    }

    /** Кружить около ходока на своей дистанции. */
    private void hover(Actor e, int dist, int toP, int spd) {
        if (e.t % 50 == 1) {
            e.strafe = rnd(3) - 1;
        }
        int want = Defs.RANGE[e.type];
        if (dist > want + 200) {
            walk(e, toP, spd);
        } else if (e.strafe != 0) {
            walk(e, (toP + e.strafe * 16384) & 0xFFFF, spd / 2);
        } else if (e.state != Actor.S_IDLE) {
            e.set(Actor.S_IDLE);
        }
    }

    /** Идти по курсу a; упёрся - обойти (45 и 90 градусов в обе стороны). */
    private void walk(Actor e, int a, int spd) {
        if (e.state != Actor.S_MOVE) {
            e.set(Actor.S_MOVE);
        }
        for (int k = 0; k < 5; k++) {
            int d = k == 0 ? 0 : (k & 1) != 0 ? ((k + 1) >> 1) * 8192 : -(k >> 1) * 8192;
            if (((e.spawn + e.walk / 512) & 1) != 0) {
                d = -d;     // в какую сторону обходить - у каждого своя (не застревают вдвоём)
            }
            int b = (a + d) & 0xFFFF;
            if (move(e, Mth.sin(b) * spd >> 16, Mth.cos(b) * spd >> 16, true)) {
                e.walk += spd;
                return;
            }
        }
    }

    /** Какой удар начать на этой дистанции (или -1 - подойти). */
    private int choose(Actor e, int dist) {
        int ty = e.type;
        int edge = dist - Defs.RAD[0];
        int ang = Mth.abs(Mth.dang(Mth.angle(pl.x - e.x, pl.z - e.z), e.hd));
        if (ang > 40 * Defs.DEG) {
            return -1;
        }
        switch (ty) {
            case Defs.ASH:
                if (edge < 360) {
                    e.combo = rnd(10) < 4 ? Defs.A_CUT2 : 0;
                    return Defs.A_CUT;
                }
                return -1;
            case Defs.SHIELD:
                if (edge < 250 && rnd(10) < 4) {
                    return Defs.A_BASH;
                }
                return edge < 340 ? Defs.A_CHOP : -1;
            case Defs.SPEAR:
                return edge < 690 ? Defs.A_THRUST : -1;
            case Defs.SLING:
                if (dist > 3 * 256 && dist < 10 * 256 && w.clear(e.x, e.z, e.y + 380, pl.x, pl.z, pl.y + 300)) {
                    return Defs.A_THROW;
                }
                return -1;
            case Defs.BRUTE:
                if (edge < 400) {
                    return rnd(2) == 0 ? Defs.A_SWEEP : Defs.A_SLAM;
                }
                return edge < 520 ? Defs.A_SWEEP : -1;
            case Defs.CRAWL:
                return edge < 330 ? Defs.A_BITE : -1;
            case Defs.DOG:
                return edge < 300 ? Defs.A_DOGBITE : -1;
            case Defs.BELLMAN: {
                if (e.phase > 0 && ringCool == 0 && dist > 2 * 256) {
                    return Defs.B1_RING;
                }
                if (dist < 2 * 256 + 100) {
                    int r = rnd(10);
                    if (r < 4) {
                        return Defs.B1_STOMP;
                    }
                    e.combo = e.phase > 0 && r < 7 ? Defs.B1_SLAM : 0;
                    return r < 7 ? Defs.B1_SWEEP : Defs.B1_SLAM;
                }
                if (edge < 800) {
                    int r = rnd(10);
                    e.combo = e.phase > 0 && r < 5 ? Defs.B1_SLAM : 0;
                    return r < 5 ? Defs.B1_SWEEP : Defs.B1_SLAM;
                }
                return -1;
            }
            case Defs.MISTRESS: {
                // каждый четвёртый удар - прыжок; вплотную сначала отскок назад
                if ((e.count & 3) == 3) {
                    return dist > 2 * 256 ? Defs.B2_LEAP : -2;
                }
                if (e.phase > 0 && dist > 4 * 256 && rnd(10) < 4) {
                    return Defs.B2_SHARDS;
                }
                if (dist > 4 * 256 && dist < 9 * 256 && rnd(10) < 5) {
                    return Defs.B2_LEAP;
                }
                if (edge < 640 && rnd(10) < 5) {
                    return Defs.B2_SWEEP;
                }
                if (edge < 900) {
                    e.combo = e.phase > 0 && rnd(10) < 6 ? Defs.B2_THRUST : 0;
                    return Defs.B2_THRUST;
                }
                return -1;
            }
            default:
                return -1;
        }
    }

    void startAtk(Actor e, int a) {
        e.atk = a;
        e.count++;
        e.wind = Defs.at(a, Defs.WIND);
        e.act = Defs.at(a, Defs.ACT);
        e.rec = Defs.at(a, Defs.REC);
        if (e.phase > 0 && (Defs.PROPS[e.type] & Defs.BOSS) != 0) {
            e.wind = e.wind * 5 / 6;
        }
        if (a == Defs.B1_RING) {
            ringCool = 300;
        }
        e.aimX = pl.x;
        e.aimZ = pl.z;
        e.set(Actor.S_WIND);
    }

    /** Начало действия удара: снаряды, волна. */
    private void startAct(Actor e, int a) {
        int kind = Defs.at(a, Defs.KIND);
        if (kind == Defs.K_PROJ) {
            int n = a == Defs.B2_SHARDS ? 3 : 1;
            for (int k = 0; k < n; k++) {
                int dir = Mth.angle(pl.x - e.x, pl.z - e.z) + (k - (n >> 1)) * 14 * Defs.DEG;
                shoot(e, dir, a == Defs.B2_SHARDS ? 1 : 0, Defs.at(a, Defs.DMG));
            }
        } else if (kind == Defs.K_WAVE) {
            ringOn = true;
            ringHit = false;
            ringX = e.x;
            ringZ = e.z;
            ringY = e.y;
            ringR = Defs.RAD[e.type];
            ringDmg = Defs.at(a, Defs.DMG);
            shake = 10;
        } else if (kind == Defs.K_SLAM || kind == Defs.K_STOMP) {
            shake = 5;
        }
    }

    /** Шаг действия удара врага: рывок, попадание. */
    private void act(Actor e, int a) {
        int kind = Defs.at(a, Defs.KIND);
        Actor p = pl;
        int dmg = Defs.at(a, Defs.DMG);
        switch (kind) {
            case Defs.K_SWING:
            case Defs.K_THRUST:
            case Defs.K_BITE:
                lunge(e, Defs.at(a, Defs.LUNGE));
                if (p.hitBy != e.swing && inArc(e, p, Defs.at(a, Defs.REACH), Defs.at(a, Defs.ARC))) {
                    p.hitBy = e.swing;
                    hitPlayer(e, a, dmg);
                }
                break;
            case Defs.K_SLAM: {
                // удар по месту: круг перед собой; бьёт в последний шаг действия
                lunge(e, Defs.at(a, Defs.LUNGE));
                if (e.t == e.act - 1) {
                    int r = Defs.at(a, Defs.REACH);
                    int cx = e.x + (e.fx() * r >> 16), cz = e.z + (e.fz() * r >> 16);
                    circleHit(e, a, cx, cz, Defs.at(a, Defs.CIRC), dmg);
                }
                break;
            }
            case Defs.K_STOMP:
                if (e.t == 1) {
                    circleHit(e, a, e.x, e.z, Defs.at(a, Defs.CIRC), dmg);
                }
                break;
            case Defs.K_LEAP: {
                // прыжок к месту, где ходок был на замахе
                int left = e.act - e.t + 1;
                if (left > 0) {
                    int dx = (e.aimX - e.x) / left, dz = (e.aimZ - e.z) / left;
                    move(e, dx, dz, false);
                }
                int mid = e.act / 2;
                int up = (mid * mid - (e.t - mid) * (e.t - mid)) * 12;
                e.vy = 0;
                e.y = w.standH(e.x, e.z, e.y, 40) + (up > 0 ? up : 0);
                if (e.t == e.act) {
                    e.y = w.standH(e.x, e.z, e.y, 40);
                    shake = 8;
                    circleHit(e, a, e.x, e.z, Defs.at(a, Defs.CIRC), dmg);
                }
                break;
            }
            default:
                break;
        }
    }

    private void circleHit(Actor e, int a, int cx, int cz, int r, int dmg) {
        Actor p = pl;
        int dx = p.x - cx, dz = p.z - cz;
        if (Mth.abs(dx) > r + 300 || Mth.abs(dz) > r + 300 || Mth.abs(p.y - e.y) > 300) {
            return;
        }
        if (Mth.len(dx, dz) <= r + Defs.RAD[0] && p.hitBy != e.swing) {
            p.hitBy = e.swing;
            hitPlayer(e, a, dmg);
        }
    }

    // ================= снаряды и волна =================

    private void shoot(Actor e, int dir, int kind, int dmg) {
        for (int i = 0; i < MAXP; i++) {
            if (prLife[i] == 0) {
                prX[i] = e.x + (Mth.sin(dir) * 120 >> 16);
                prZ[i] = e.z + (Mth.cos(dir) * 120 >> 16);
                prY[i] = e.y + (kind == 1 ? 520 : 380);
                int v = kind == 1 ? 70 : 78;
                prVX[i] = Mth.sin(dir) * v >> 16;
                prVZ[i] = Mth.cos(dir) * v >> 16;
                prDmg[i] = dmg;
                prLife[i] = 40;
                prKind[i] = kind;
                return;
            }
        }
    }

    private void shots() {
        Actor p = pl;
        for (int i = 0; i < MAXP; i++) {
            if (prLife[i] == 0) {
                continue;
            }
            prLife[i]--;
            prX[i] += prVX[i];
            prZ[i] += prVZ[i];
            // к земле: цель на высоте груди ходока
            int ty = p.y + 300;
            prY[i] += (ty - prY[i]) / 8;
            if (w.floorAt(prX[i], prZ[i]) > prY[i]) {
                prLife[i] = 0;
                continue;
            }
            int dx = p.x - prX[i], dz = p.z - prZ[i];
            if (p.alive() && Mth.abs(dx) < 110 && Mth.abs(dz) < 110 && Mth.abs(prY[i] - (p.y + 300)) < 300) {
                prLife[i] = 0;
                if (p.iframes()) {
                    dodged++;
                    continue;
                }
                int src = Mth.angle(-prVX[i], -prVZ[i]);
                if (p.state == Actor.S_BLOCK && Mth.abs(Mth.dang(src, p.hd)) < 60 * Defs.DEG) {
                    if (parryFresh && p.t < Defs.PARRY_WIN) {
                        deflects++;
                        hintSet(H_DEFLECT);
                        sfx |= SFX_PARRY;
                        continue;
                    }
                    int cost = prDmg[i] * Defs.BLOCK_ST16;
                    blocked++;
                    if (p.st16 >= cost) {
                        p.st16 -= cost;
                        p.stWait = Defs.ST_DELAY;
                        continue;
                    }
                }
                p.flash = 3;
                hurt(prDmg[i]);
                if (p.alive() && p.state != Actor.S_ACT) {
                    p.set(Actor.S_FLINCH);
                }
            }
        }
    }

    private void ring() {
        if (!ringOn) {
            return;
        }
        ringR += Defs.at(Defs.B1_RING, Defs.CIRC);
        if (ringR > 10 * 256) {
            ringOn = false;
            return;
        }
        Actor p = pl;
        if (ringHit || !p.alive()) {
            return;
        }
        int d = Mth.len(p.x - ringX, p.z - ringZ);
        if (Mth.abs(d - ringR) < 90 + Defs.RAD[0] && Mth.abs(p.y - ringY) < 200) {
            if (p.iframes()) {
                dodged++;
                ringHit = true;
                return;
            }
            ringHit = true;
            p.flash = 3;
            hurt(ringDmg);
            if (p.alive()) {
                p.set(Actor.S_STAGGER);
                p.wind = 16;
            }
        }
    }

    // ================= движение и земля =================

    /** Сдвинуть со скольжением вдоль стен; edge - не сходить к обрыву глубже 0.6 м (враги). */
    boolean move(Actor a, int dx, int dz, boolean edge) {
        if (dx == 0 && dz == 0) {
            return false;
        }
        int r = Defs.RAD[a.type];
        int nx = a.x + dx, nz = a.z + dz;
        if (canStand(a, nx, nz, r, edge)) {
            a.x = nx;
            a.z = nz;
            return true;
        }
        if (dx != 0 && canStand(a, nx, a.z, r, edge)) {
            a.x = nx;
            return true;
        }
        if (dz != 0 && canStand(a, a.x, nz, r, edge)) {
            a.z = nz;
            return true;
        }
        return false;
    }

    private boolean canStand(Actor a, int x, int z, int r, boolean edge) {
        if (w.blocked(x, z, a.y, r)) {
            return false;
        }
        return !edge || !w.ledge(x, z, a.y, r >> 1, 150);
    }

    /** Земля под существом: шаги вверх-вниз плавно, падение с ускорением, удар о землю. */
    private void ground(Actor a, boolean enemy) {
        // тот же радиус, что у столкновений: с уступа падает, только сойдя целиком
        int r = Defs.RAD[a.type];
        int f = w.standH(a.x, a.z, a.y, r);
        if (a.y > f) {
            if (a.vy == 0 && a.y - f <= World.STEP) {
                a.y -= 48;
                if (a.y < f) {
                    a.y = f;
                }
            } else {
                if (a.vy == 0) {
                    a.fallFrom = a.y;
                    if (a == pl && a.state != Actor.S_DEAD) {
                        a.set(Actor.S_FALL);
                        charging = false;
                    }
                }
                a.vy -= G;
                a.y += a.vy;
                if (a.y <= f) {
                    a.y = f;
                    a.vy = 0;
                    land(a, a.fallFrom - f, enemy);
                }
            }
        } else if (a.y < f) {
            a.y += 48;
            if (a.y > f) {
                a.y = f;
            }
            a.vy = 0;
        }
    }

    private void land(Actor a, int fall, boolean enemy) {
        if (enemy) {
            if (fall > Defs.FALL_DEAD && a.alive()) {
                kill(a);
            }
            return;
        }
        if (a.state == Actor.S_DEAD) {
            return;
        }
        if (fall > Defs.FALL_DEAD) {
            hurt(a.hp);
            return;
        }
        if (fall > Defs.FALL_HURT) {
            hurt((fall - Defs.FALL_HURT) * 60 / 256);
            shake = 5;
        }
        if (a.alive()) {
            a.set(Actor.S_IDLE);
        }
    }

    /** Раздвинуть существ, стоящих вплотную (ходок уступает хозяину арены и бугаю). */
    private void separate() {
        Actor p = pl;
        for (int i = 0; i < nen; i++) {
            Actor e = en[i];
            if (!e.alive()) {
                continue;
            }
            int dx = e.x - p.x, dz = e.z - p.z;
            int rr = Defs.RAD[e.type] + Defs.RAD[0];
            if (Mth.abs(dx) < rr && Mth.abs(dz) < rr && Mth.abs(e.y - p.y) < 300 && p.alive()
                    && p.state != Actor.S_ROLL) {
                int d = Mth.len(dx, dz);
                if (d < rr) {
                    int push = rr - d;
                    int ux = d > 0 ? dx * 256 / d : 256, uz = d > 0 ? dz * 256 / d : 0;
                    boolean heavy = (Defs.PROPS[e.type] & (Defs.BOSS | Defs.ARMOR)) != 0;
                    int pp = heavy ? push : push / 2, pe = push - pp;
                    move(p, -(ux * pp >> 8), -(uz * pp >> 8), false);
                    if (pe > 0) {
                        move(e, ux * pe >> 8, uz * pe >> 8, true);
                    }
                }
            }
            for (int j = i + 1; j < nen; j++) {
                Actor o = en[j];
                if (!o.alive()) {
                    continue;
                }
                int ox = o.x - e.x, oz = o.z - e.z;
                int r2 = Defs.RAD[e.type] + Defs.RAD[o.type];
                if (Mth.abs(ox) < r2 && Mth.abs(oz) < r2 && Mth.abs(o.y - e.y) < 300) {
                    int d = Mth.len(ox, oz);
                    if (d < r2) {
                        int push = (r2 - d) / 2 + 1;
                        int ux = d > 0 ? ox * 256 / d : 256, uz = d > 0 ? oz * 256 / d : 0;
                        move(e, -(ux * push >> 8), -(uz * push >> 8), true);
                        move(o, ux * push >> 8, uz * push >> 8, true);
                    }
                }
            }
        }
    }

    // ================= мир: светцы, предметы, ворота, подъёмник, завесы =================

    private void world() {
        Actor p = pl;
        region = w.regionAt(p.x, p.z);
        // подъёмник едет - стоящие на нём едут с ним
        if (w.elDir != 0) {
            int before = w.elH;
            boolean done = w.elevatorStep(15);
            int dy = w.elH - before;
            if (World.onLift(p.x, p.z) && Mth.abs(p.y - before) < 64) {
                p.y += dy;
            }
            for (int i = 0; i < nen; i++) {
                Actor e = en[i];
                if (World.onLift(e.x, e.z) && Mth.abs(e.y - before) < 64) {
                    e.y += dy;
                }
            }
            if (done) {
                say(w.elH == World.EL_TOP ? "Кузня" : "Штольня");
            }
        }
        if (!p.alive()) {
            prompt = P_NONE;
            return;
        }
        // предметы - подобрать, пройдя рядом
        for (int i = 0; i < World.ITEM_KIND.length; i++) {
            if ((items & (1 << i)) != 0) {
                continue;
            }
            int ix = World.ITEM_X[i] * 256 + 128, iz = World.ITEM_Z[i] * 256 + 128;
            if (Mth.abs(p.x - ix) < 200 && Mth.abs(p.z - iz) < 200 && Mth.abs(p.y - w.floorAt(ix, iz)) < 128) {
                items |= 1 << i;
                int k = World.ITEM_KIND[i];
                if (k < 4) {
                    weapons |= 1 << k;
                    say("Найдено: " + Defs.WEAPON[k]);
                } else if (k == World.IT_FLINT) {
                    flint++;
                    say("Найден кремень");
                } else {
                    flasksMax++;
                    flasks++;
                    say("Живицы больше: " + flasksMax);
                }
            }
        }
        // свои искры
        if (dropOn && Mth.abs(p.x - dropX) < 180 && Mth.abs(p.z - dropZ) < 180 && Mth.abs(p.y - dropY) < 256) {
            sparks += dropAmt;
            dropOn = false;
            say("Искры вернулись: " + dropAmt);
        }
        prompt = findPrompt();
        crit = 0;
        if (!p.busy() && prompt == P_NONE) {
            int v = riposteTarget(p);
            if (v >= 0) {
                crit = en[v].state == Actor.S_OPEN ? 1 : 2;
            }
        }
    }

    /** Что сделает 5 рядом с ходоком. */
    private int findPrompt() {
        Actor p = pl;
        if (p.state == Actor.S_FALL) {
            return P_NONE;
        }
        for (int r = 0; r < 3; r++) {
            if (near(World.REST_X[r] * 256 + 128, World.REST_Z[r] * 256 + 128, 330)) {
                return (litMask & (1 << r)) == 0 ? P_LIGHT : P_REST;
            }
        }
        if (!w.gateOpen[0] && near(14 * 256 + 128, 13 * 256 + 128, 300)) {
            return P_WINCH;
        }
        if (!w.gateOpen[0] && near(13 * 256, 8 * 256 + 160, 330)) {
            return P_GATE_OUT;
        }
        if (!w.gateOpen[1] && near(25 * 256 + 128, 25 * 256, 300)) {
            return P_BAR;
        }
        if (!w.gateOpen[1] && near(27 * 256 + 128, 25 * 256, 300)) {
            return P_BAR_OUT;
        }
        if (!w.gateOpen[2] && near(24 * 256 + 128, 45 * 256, 300)) {
            return P_LOCKED;
        }
        if (w.elDir == 0) {
            int r = Defs.RAD[0];
            if (World.onLift(p.x - r, p.z - r) && World.onLift(p.x + r, p.z + r) && Mth.abs(p.y - w.elH) < 64) {
                return P_LIFT;      // весь на платформе
            }
            if (near(45 * 256, 26 * 256 + 128, 300) && w.elH != World.EL_TOP) {
                return P_CALL;
            }
            if (near(45 * 256, 31 * 256 + 128, 300) && w.elH != World.EL_BOT) {
                return P_CALL;
            }
        }
        for (int f = 0; f < 2; f++) {
            if (!w.fogOn[f] || boss == f) {
                continue;
            }
            int fx = World.FOG[f * 6], fz = World.FOG[f * 6 + 1];
            int ddx = World.FOG[f * 6 + 4], ddz = World.FOG[f * 6 + 5];
            // середина завесы и сторона входа
            int cx = (fx + World.FOG[f * 6 + 2]) * 128 + 128, cz = (fz + World.FOG[f * 6 + 3]) * 128 + 128;
            int sx = cx - ddx * 300, sz = cz - ddz * 300;
            if (near(sx, sz, 330)) {
                return P_FOG;
            }
        }
        return P_NONE;
    }

    private boolean near(int x, int z, int r) {
        int dx = pl.x - x, dz = pl.z - z;
        return dx < r && dx > -r && dz < r && dz > -r && dx * dx + dz * dz < r * r;
    }

    /** Действие 5 рядом с предметом мира. */
    private void use() {
        Actor p = pl;
        switch (prompt) {
            case P_LIGHT:
            case P_REST: {
                for (int i = 0; i < nen; i++) {
                    Actor e = en[i];
                    if (e.alive() && e.ai == Actor.AI_FIGHT && Mth.abs(e.x - p.x) < 10 * 256
                            && Mth.abs(e.z - p.z) < 10 * 256) {
                        say("Не до отдыха: рядом враг");
                        return;
                    }
                }
                for (int r = 0; r < 3; r++) {
                    if (near(World.REST_X[r] * 256 + 128, World.REST_Z[r] * 256 + 128, 330)) {
                        restHere(r);
                        return;
                    }
                }
                return;
            }
            case P_WINCH:
                w.gateOpen[0] = true;
                w.applyDynamic();
                p.set(Actor.S_USE);
                gateUsed = true;
                events |= EV_SAVE;
                say("Решётка поднята: путь к воротам открыт");
                return;
            case P_GATE_OUT:
                say("Решётку поднимают изнутри");
                return;
            case P_BAR:
                w.gateOpen[1] = true;
                w.applyDynamic();
                p.set(Actor.S_USE);
                events |= EV_SAVE;
                say("Засов отодвинут: короткий путь в кузню");
                return;
            case P_BAR_OUT:
                say("Заперто на засов с той стороны");
                return;
            case P_LOCKED:
                say("Решётка не поддаётся");
                return;
            case P_LIFT:
                if (!w.elOn) {
                    if (w.elH == World.EL_BOT) {
                        w.elOn = true;
                        events |= EV_SAVE;
                        say("Ворот провернулся: подъёмник ожил");
                    } else {
                        say("Подъёмник заклинило");
                        return;
                    }
                }
                w.elDir = w.elH == World.EL_TOP ? -1 : 1;
                w.applyDynamic();
                p.set(Actor.S_USE);
                return;
            case P_CALL:
                if (!w.elOn) {
                    say("Подъёмник внизу. Ворот - в штольне");
                    return;
                }
                w.elDir = w.elH == World.EL_TOP ? -1 : 1;
                w.applyDynamic();
                say("Цепь загремела");
                return;
            case P_FOG:
                enterFog();
                return;
            default:
                return;
        }
    }

    /** Шагнуть сквозь завесу: хозяин арены просыпается, назад - только победив. */
    private void enterFog() {
        for (int f = 0; f < 2; f++) {
            if (!w.fogOn[f]) {
                continue;
            }
            int cx = (World.FOG[f * 6] + World.FOG[f * 6 + 2]) * 128 + 128;
            int cz = (World.FOG[f * 6 + 1] + World.FOG[f * 6 + 3]) * 128 + 128;
            int ddx = World.FOG[f * 6 + 4], ddz = World.FOG[f * 6 + 5];
            if (!near(cx - ddx * 300, cz - ddz * 300, 330)) {
                continue;
            }
            Actor p = pl;
            p.x = cx + ddx * 420;
            p.z = cz + ddz * 420;
            p.y = w.floorAt(p.x, p.z);
            p.hd = Mth.angle(ddx, ddz);
            camYaw = p.hd;
            p.set(Actor.S_USE);
            boss = f;
            Actor b = en[bossIdx[f]];
            b.ai = Actor.AI_FIGHT;
            b.cool = 30;
            ringCool = 0;
            events |= EV_BOSS;
            sfx |= SFX_BOSS;
            snapCamera();
            say(f == 0 ? "Звонарь" : "Рудная Хозяйка");
            return;
        }
    }

    // ================= камера =================

    /** Камера за ходоком: поворот (руками, сама за спиной, к цели), расстояние - не сквозь стены. */
    private void camera(int held) {
        Actor p = pl;
        if (lock >= 0) {
            Actor t = en[lock];
            int dx = t.x - p.x, dz = t.z - p.z;
            if (!t.alive() || Mth.abs(dx) > 14 * 256 || Mth.abs(dz) > 14 * 256) {
                lock = -1;
            } else {
                int want = Mth.angle(dx, dz);
                camYaw += Mth.dang(want, camYaw) >> 2;
            }
        } else if (autoCam && p.state == Actor.S_MOVE && (held & (K_CAML | K_CAMR)) == 0 && (held & K_DOWN) == 0) {
            int d = Mth.dang(p.hd, camYaw);
            if (Mth.abs(d) < 150 * Defs.DEG) {
                camYaw += d >> 4;
            }
        }
        camYaw &= 0xFFFF;
        placeCamera(false);
    }

    /** Поставить камеру сразу (после переноса). */
    void snapCamera() {
        placeCamera(true);
    }

    /**
     * Точка взгляда - голова ходока; камера назад по курсу, пока не упрётся в стену. В захвате
     * камера сдвинута за правое плечо (цель видна левее ходока... правее), с хозяином арены - дальше
     * и выше: он большой.
     */
    void placeCamera(boolean snap) {
        Actor p = pl;
        int fx = Mth.sin(camYaw), fz = Mth.cos(camYaw);
        int tx = p.x, tz = p.z, ty = p.y + CAM_EYE;
        int dist = CAM_DIST, up = CAM_UP;
        if (lock >= 0) {
            // за плечо: точка взгляда правее ходока (вправо по курсу камеры - (cos, -sin))
            int off = 170;
            int ox = tx + (Mth.cos(camYaw) * off >> 16), oz = tz - (Mth.sin(camYaw) * off >> 16);
            if (camFree(ox, oz, ty)) {
                tx = ox;
                tz = oz;
            }
            // выше: цель за ходоком видна над его головой
            up = CAM_UP * 5 / 2;
            if ((Defs.PROPS[en[lock].type] & Defs.BOSS) != 0) {
                dist = CAM_DIST * 3 / 2;
                up = CAM_UP * 4;
            }
        }
        int free = dist;
        for (int k = 1; k <= 16; k++) {
            int d = dist * k / 16;
            int cx = tx - (fx * d >> 16), cz = tz - (fz * d >> 16), cy = ty + up * d / dist;
            if (!camFree(cx, cz, cy)) {
                free = dist * (k - 1) / 16 - 20;
                break;
            }
        }
        if (free < 0) {
            free = 0;       // спиной в стену: камера над головой (ходок рисуется сквозным)
        }
        if (snap || free < camDist) {
            camDist = free;
        } else {
            camDist += 24;
            if (camDist > free) {
                camDist = free;
            }
        }
        int d = camDist;
        camX = tx - (fx * d >> 16);
        camZ = tz - (fz * d >> 16);
        camY = ty + up * d / dist;
    }

    /** Камера в точке не задевает стен и пола (зазор CAM_CLEAR). */
    boolean camFree(int x, int z, int y) {
        int c = CAM_CLEAR;
        int x0 = (x - c) >> 8, x1 = (x + c) >> 8, z0 = (z - c) >> 8, z1 = (z + c) >> 8;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                if (w.hc(cx, cz) > y - c) {
                    return false;
                }
            }
        }
        return true;
    }

    // ================= прочее =================

    /** Ходок сейчас в «тихом» месте (для экономии кадров). */
    boolean quiet() {
        return quietT > 0;
    }

    Actor bossActor() {
        return boss >= 0 ? en[bossIdx[boss]] : null;
    }

    /** Отпечаток состояния (самопроверка). */
    int[] state() {
        int n = (1 + nen) * Actor.DUMP + 24;
        int[] o = new int[n];
        pl.dump(o, 0);
        for (int i = 0; i < nen; i++) {
            en[i].dump(o, (1 + i) * Actor.DUMP);
        }
        int k = (1 + nen) * Actor.DUMP;
        o[k++] = sparks;
        o[k++] = lv[0];
        o[k++] = lv[1];
        o[k++] = lv[2];
        o[k++] = flasks;
        o[k++] = flasksMax;
        o[k++] = flint;
        o[k++] = weapons;
        o[k++] = weapon;
        o[k++] = litMask;
        o[k++] = rest;
        o[k++] = items;
        o[k++] = bossDead;
        o[k++] = deaths;
        o[k++] = dropOn ? dropAmt : -1;
        o[k++] = dropX;
        o[k++] = dropZ;
        o[k++] = (w.gateOpen[0] ? 1 : 0) | (w.gateOpen[1] ? 2 : 0) | (w.gateOpen[2] ? 4 : 0) | (w.elOn ? 8 : 0);
        o[k++] = w.elH;
        o[k++] = camYaw;
        o[k++] = camX;
        o[k++] = camZ;
        o[k++] = lock;
        o[k++] = tick;
        return o;
    }
}
