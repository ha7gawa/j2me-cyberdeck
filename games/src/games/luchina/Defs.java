package games.luchina;

/**
 * Числа боя: виды существ, их удары, оружие ходока. Время - в шагах игры (1/25 с), длины - в u
 * (1/256 м), углы - 16 бит на оборот (182 = 1 градус).
 */
final class Defs {
    private Defs() {
    }

    static final int HZ = 25;
    static final int DEG = 182;

    // ---------------- существа ----------------
    static final int PLAYER = 0, ASH = 1, SHIELD = 2, SPEAR = 3, SLING = 4, BRUTE = 5, CRAWL = 6, DOG = 7,
        BELLMAN = 8, MISTRESS = 9;
    static final int TYPES = 10;
    static final String[] NAME = {"Ходок", "Пепельник", "Щитник", "Копейщик", "Пращник", "Бугай", "Шмыга", "Пёс",
        "Звонарь", "Рудная Хозяйка"};

    /** Здоровье, устойчивость (poise), скорость (u/шаг), радиус (u), зрение (u), искры, масштаб (16 = 1). */
    static final int[] HP = {0, 60, 85, 70, 40, 220, 28, 35, 900, 1200};
    static final int[] POISE = {0, 25, 35, 25, 15, 90, 6, 10, 200, 180};
    static final int[] SPEED = {0, 16, 13, 15, 17, 11, 26, 30, 14, 18};
    static final int[] RAD = {72, 72, 80, 72, 70, 110, 60, 64, 150, 120};
    static final int[] SIGHT = {0, 8 * 256, 7 * 256, 8 * 256, 11 * 256, 7 * 256, 6 * 256, 9 * 256, 30 * 256, 30 * 256};
    static final int[] SPARKS = {0, 30, 50, 45, 40, 160, 20, 25, 1500, 3000};
    static final int[] SCALE = {16, 16, 16, 17, 15, 24, 9, 11, 29, 25};
    /** Свойства: можно отбить (парировать), щит, стрелок, хозяин арены, не дрогнет на замахе. */
    static final int PARRY = 1, GUARD = 2, RANGED = 4, BOSS = 8, ARMOR = 16;
    static final int[] PROPS = {0, PARRY, PARRY | GUARD, PARRY, PARRY | RANGED, ARMOR, 0, 0, BOSS | ARMOR, BOSS | ARMOR};
    /** Удобная дистанция для удара (u) - к ней враг подходит. */
    static final int[] RANGE = {0, 330, 300, 600, 1600, 450, 300, 260, 640, 760};
    // ---------------- удары ----------------
    /** Виды удара: взмах по дуге, укол, удар по месту (круг), снаряд, кольцо-волна, прыжок, бросок с укусом. */
    static final int K_SWING = 0, K_THRUST = 1, K_SLAM = 2, K_PROJ = 3, K_WAVE = 4, K_LEAP = 5, K_BITE = 6, K_STOMP = 7;
    /** Флаги удара: не отбить (парировать нельзя), красный замах (только перекатом). */
    static final int UNPARRY = 1, RED = 2;

    static final int A_CUT = 0, A_CUT2 = 1, A_CHOP = 2, A_BASH = 3, A_THRUST = 4, A_THROW = 5, A_SLAM = 6, A_SWEEP = 7,
        A_BITE = 8, A_DOGBITE = 9, B1_SLAM = 10, B1_SWEEP = 11, B1_STOMP = 12, B1_RING = 13, B2_THRUST = 14,
        B2_SWEEP = 15, B2_LEAP = 16, B2_SHARDS = 17;
    /**
     * Строка удара: замах, действие, восстановление, урон, досягаемость (u), полуугол дуги, урон
     * устойчивости, рывок (u/шаг в действии), вид, флаги, радиус круга (u).
     */
    static final int AW = 11;
    static final int[] ATK = {
        // замах дейст восст урон  дост  дуга       уст рывок вид       флаги       круг
        14, 3, 16, 22, 384, 45 * DEG, 20, 6, K_SWING, 0, 0,             // A_CUT
        9, 3, 18, 18, 384, 45 * DEG, 15, 8, K_SWING, 0, 0,              // A_CUT2 (продолжение)
        16, 3, 18, 26, 358, 40 * DEG, 25, 5, K_SWING, 0, 0,             // A_CHOP
        10, 2, 14, 10, 282, 35 * DEG, 30, 10, K_SWING, 0, 0,            // A_BASH (щитом)
        16, 3, 16, 24, 717, 14 * DEG, 20, 4, K_THRUST, 0, 0,            // A_THRUST
        20, 1, 18, 18, 9 * 256, 0, 10, 0, K_PROJ, 0, 0,                 // A_THROW (камень)
        24, 4, 26, 48, 410, 30 * DEG, 60, 0, K_SLAM, UNPARRY | RED, 230, // A_SLAM
        20, 4, 22, 38, 589, 110 * DEG, 50, 0, K_SWING, UNPARRY, 0,      // A_SWEEP
        10, 4, 14, 14, 230, 30 * DEG, 10, 28, K_BITE, 0, 0,             // A_BITE (шмыга)
        9, 3, 12, 15, 256, 30 * DEG, 10, 22, K_BITE, 0, 0,              // A_DOGBITE
        26, 4, 30, 60, 620, 35 * DEG, 80, 4, K_SLAM, UNPARRY | RED, 310, // B1_SLAM (било сверху)
        20, 5, 22, 45, 819, 70 * DEG, 60, 0, K_SWING, UNPARRY, 0,       // B1_SWEEP
        16, 3, 18, 30, 0, 0, 40, 0, K_STOMP, UNPARRY | RED, 560,        // B1_STOMP (топот вокруг)
        40, 30, 20, 40, 0, 0, 50, 0, K_WAVE, UNPARRY | RED, 77,         // B1_RING (набат: волна 0.3 м/шаг)
        18, 3, 20, 50, 922, 15 * DEG, 50, 6, K_THRUST, UNPARRY, 0,      // B2_THRUST
        16, 4, 20, 35, 666, 80 * DEG, 40, 0, K_SWING, UNPARRY, 0,       // B2_SWEEP
        22, 8, 22, 55, 0, 0, 60, 0, K_LEAP, UNPARRY | RED, 410,         // B2_LEAP
        20, 1, 22, 30, 10 * 256, 0, 20, 0, K_PROJ, UNPARRY, 0,          // B2_SHARDS (три осколка веером)
    };

    /** Удары вида (номера в ATK), до 4. */
    static final int[][] ATKS = {
        {}, {A_CUT, A_CUT2}, {A_CHOP, A_BASH}, {A_THRUST}, {A_THROW}, {A_SLAM, A_SWEEP}, {A_BITE}, {A_DOGBITE},
        {B1_SLAM, B1_SWEEP, B1_STOMP, B1_RING}, {B2_THRUST, B2_SWEEP, B2_LEAP, B2_SHARDS},
    };

    static int at(int a, int f) {
        return ATK[a * AW + f];
    }

    static final int WIND = 0, ACT = 1, REC = 2, DMG = 3, REACH = 4, ARC = 5, PDMG = 6, LUNGE = 7, KIND = 8, FLAGS = 9,
        CIRC = 10;

    // ---------------- оружие ходока ----------------
    static final String[] WEAPON = {"Тесак", "Засапожник", "Рогатина", "Кистень"};
    static final String[] WEAPON_INFO = {"ровный: быстрый и недорогой", "короткий и очень быстрый, удар в спину x5",
        "длинный укол, узкий", "медленный, широкий, ломает стойку"};
    /** Лёгкий и тяжёлый удар: замах, действие, восстановление, урон, выносливость, дост., дуга, уст., рывок. */
    static final int WW = 9;
    // Замахи по замерам настоящих движений (меч ~0.5 с, кинжал ~0.3, копьё ~0.55, тяжёлое ~0.6+),
    // чуть короче - клавиатура телефона добавляет свою задержку.
    static final int[] WL = {
        9, 3, 10, 22, 18, 410, 50 * DEG, 14, 8,
        7, 2, 7, 14, 12, 307, 40 * DEG, 8, 10,
        11, 3, 11, 24, 22, 640, 18 * DEG, 12, 6,
        14, 4, 14, 36, 30, 460, 70 * DEG, 30, 4,
    };
    static final int[] WH = {
        17, 4, 13, 40, 30, 430, 55 * DEG, 30, 10,
        12, 3, 10, 26, 22, 320, 40 * DEG, 16, 14,
        19, 4, 14, 44, 34, 680, 20 * DEG, 26, 12,
        24, 5, 17, 64, 45, 480, 80 * DEG, 55, 6,
    };
    static final int W_WIND = 0, W_ACT = 1, W_REC = 2, W_DMG = 3, W_ST = 4, W_REACH = 5, W_ARC = 6, W_PDMG = 7,
        W_LUNGE = 8;
    /** Удар в спину и добивание после отбива: множитель урона. */
    static final int[] BACKSTAB = {3, 5, 3, 3};

    // ---------------- ходок ----------------
    /** Здоровье и выносливость на нулевом уровне и за каждую ступень. */
    static final int HP0 = 120, HP_LV = 14, ST0 = 90, ST_LV = 8;
    /** Сила: +7% урона за ступень, заточка: +12% за ступень (до 3). */
    static final int STR_PCT = 7, UPG_PCT = 12, UPG_MAX = 3;
    /** Перекат: длина, неуязвимость (шаги), цена; отскок назад - то же. */
    static final int ROLL_T = 15, ROLL_I0 = 1, ROLL_I1 = 9, ROLL_ST = 20, ROLL_V = 88;
    static final int HOP_T = 9, HOP_I0 = 1, HOP_I1 = 4, HOP_ST = 12, HOP_V = 40;
    /**
     * Отвод: окно после нажатия # (8 шагов = 0.32 с) - удар принят без урона и выносливости, у
     * пепельников это отбив (открыт для добивания OPEN_T), у тяжёлых - урон их устойчивости.
     */
    static final int PARRY_WIN = 8, OPEN_T = 40, RIPOSTE_T = 30, DEFLECT_POISE = 25;
    /** Предупреждение (вспышка и звук) за столько шагов до удара (0.44 с). */
    static final int WARN_T = 11;
    /** Удар в спину: дальность (u), допуск по курсу. */
    static final int BS_DIST = 358, BS_ANG = 50 * DEG;
    /** Стоп-кадр при попадании ходока: лёгкий, тяжёлый (шаги). */
    static final int STOP_L = 2, STOP_H = 3;
    /** Блок: доля урона, что проходит (из 100), выносливость за единицу урона (16-е). */
    static final int BLOCK_PASS = 20, BLOCK_ST16 = 20;
    /** Восстановление выносливости (16-е за шаг) и пауза после траты (шаги). */
    static final int ST_REGEN16 = 26, ST_DELAY = 12;
    /** Под блоком выносливость идёт в 5 раз медленнее. */
    static final int BLOCK_REGEN_DIV = 5;
    /** Живица: длительность, на каком шаге лечит, доля здоровья (%), зарядов в начале. */
    static final int HEAL_T = 30, HEAL_AT = 16, HEAL_PCT = 45, FLASKS0 = 3;
    /** Скорость бега (u/шаг = 3.2 м/с), удержание 5 для тяжёлого удара (шаги). */
    static final int RUN_V = 33, HOLD_T = 7;
    /** Вздрагивание от удара (шаги), оглушение (сломана устойчивость), сломан блок. */
    static final int FLINCH_T = 9, STAGGER_T = 24, GUARDBREAK_T = 30;
    /** Падение: с какой высоты больно, с какой насмерть (u). */
    static final int FALL_HURT = 3 * 256, FALL_DEAD = 5 * 256 + 128;

    /** Цена следующей ступени (искры) при уровне lv (сумма ступеней). */
    static int levelCost(int lv) {
        return 60 + lv * 25 + lv * lv * 3;
    }
}
