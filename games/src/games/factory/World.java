package games.factory;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Random;

/**
 * Мир «Цеха»: карта, здания, предметы, склад Базы, цели, а с версии 0.5 - модификаторы карты,
 * исследования, конечные жилы, бури и торговля (Trade).
 * Ничего не знает об экране - всё проверяется тестами на ПК.
 * Состояние клеток хранится в параллельных массивах (по байту на поле), без объектов на клетку:
 * так меньше памяти и мусора на телефоне.
 */
public final class World {
    public static final int W = 48, H = 48, N = W * H;
    /** Тиков симуляции в секунду и шагов предмета на одной клетке конвейера. */
    public static final int TPS = 8, STEPS = 4;

    // местность
    public static final int T_GROUND = 0, T_IRON = 1, T_COPPER = 2, T_COAL = 3, T_STONE = 4, T_ROCK = 5, T_WATER = 6;
    public static final String[] TNAME = {"Земля", "Железная руда", "Медная руда", "Уголь", "Камень", "Скала", "Вода"};

    // предметы (0 - пусто); руда совпадает с номером местности
    public static final int I_IRON_ORE = 1, I_COPPER_ORE = 2, I_COAL = 3, I_STONE = 4, I_IRON = 5, I_COPPER = 6,
        I_BRICK = 7, I_GEAR = 8, I_WIRE = 9, I_CIRCUIT = 10, I_MOTOR = 11, NI = 12;
    public static final String[] INAME = {"", "Железная руда", "Медная руда", "Уголь", "Камень",
        "Железная пластина", "Медная пластина", "Кирпич", "Шестерня", "Провод", "Схема", "Мотор"};
    public static final String[] ISHORT = {"", "ЖР", "МР", "Уг", "Км", "ЖП", "МП", "Кр", "Шс", "Пр", "Сх", "Мт"};

    // здания
    public static final int B_BELT = 1, B_DRILL = 2, B_FURNACE = 3, B_CHEST = 4, B_ASM = 5, B_SPLIT = 6,
        B_CROSS = 7, B_HUB = 8, B_GEN = 9, B_SOLAR = 10, B_BATT = 11, B_POLE = 12, B_CTRL = 13, B_MAX = 13;
    public static final String[] BNAME = {"", "Конвейер", "Бур", "Печь", "Ящик", "Сборщик", "Развилка",
        "Перекрёсток", "База", "ТЭЦ", "Солнце", "Батарея", "ЛЭП", "Контроллер"};
    /** Цена здания: {предмет, сколько, предмет, сколько}. */
    static final int[][] COST = {{0, 0, 0, 0}, {I_IRON, 1, 0, 0}, {I_IRON, 6, I_BRICK, 4}, {I_IRON, 2, I_BRICK, 6},
        {I_IRON, 4, 0, 0}, {I_IRON, 10, I_BRICK, 6}, {I_IRON, 2, I_GEAR, 2}, {I_BRICK, 4, I_GEAR, 2}, {0, 0, 0, 0},
        {I_IRON, 6, I_BRICK, 6}, {I_IRON, 6, I_BRICK, 4}, {I_IRON, 6, I_BRICK, 4}, {I_IRON, 2, 0, 0},
        {I_IRON, 4, I_BRICK, 2}};
    /** Цены после исследования «Типовые цеха». */
    static final int[][] COST2 = {{0, 0, 0, 0}, {I_IRON, 1, 0, 0}, {I_IRON, 4, I_BRICK, 2}, {I_IRON, 2, I_BRICK, 3},
        {I_IRON, 3, 0, 0}, {I_IRON, 6, I_BRICK, 4}, {I_IRON, 2, I_GEAR, 1}, {I_BRICK, 2, I_GEAR, 1}, {0, 0, 0, 0},
        {I_IRON, 4, I_BRICK, 3}, {I_IRON, 4, I_BRICK, 2}, {I_IRON, 4, I_BRICK, 2}, {I_IRON, 1, 0, 0},
        {I_IRON, 2, I_BRICK, 1}};
    /** Сколько целей надо выполнить, чтобы здание открылось. */
    static final int[] UNLOCK = {99, 0, 0, 0, 0, 1, 2, 2, 99, 0, 0, 0, 0, 0};

    /** Направления: 0 вверх, 1 вправо, 2 вниз, 3 влево. */
    public static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

    // рецепты сборщика: {вход A, сколько, вход B, сколько, выход, сколько, тиков, уровень}
    public static final String[] RNAME = {"Шестерня", "Провод", "Схема", "Мотор"};
    static final int[][] REC = {
        {I_IRON, 2, 0, 0, I_GEAR, 1, 16, 1},
        {I_COPPER, 1, 0, 0, I_WIRE, 2, 12, 1},
        {I_IRON, 1, I_WIRE, 3, I_CIRCUIT, 1, 24, 3},
        {I_GEAR, 2, I_CIRCUIT, 1, I_MOTOR, 1, 32, 4}};
    public static final int NR = 4;

    // цели: {предмет, сколько, предмет, сколько}
    public static final String[] GNAME = {"Первая плавка", "Шестерни", "Медная линия", "Схемы", "Моторы"};
    static final int[][] GOAL = {{I_IRON, 30, I_BRICK, 15}, {I_GEAR, 25, 0, 0}, {I_COPPER, 20, I_WIRE, 50},
        {I_CIRCUIT, 25, 0, 0}, {I_MOTOR, 20, 0, 0}};
    public static final String[] GOPEN = {"Открыт сборщик", "Открыты развилка и перекрёсток",
        "Открыт рецепт: схема", "Открыт рецепт: мотор", "Цех запущен!"};
    public static final int NG = 5;

    // темп и ёмкости (базовые; исследования и модификаторы меняют их в recompute())
    static final int DRILL_T = 16, FURN_T = 16, COAL_SMELTS = 4;
    static final int DRILL_OUT = 2, FURN_IN = 10, FURN_OUT = 5, ASM_OUT = 4, CHEST_CAP = 50;
    static final int[] START = {I_IRON, 80, I_BRICK, 40};

    // ---- модификаторы карты (биты mods) ----
    public static final int M_POOR = 1, M_ISLANDS = 2, M_DROUGHT = 4, M_TIGHT = 8, M_STORMS = 16, M_COPPER = 32,
        M_BOOM = 64, M_ROCKS = 128, M_POWER = 256, NM = 9;
    public static final String[] MNAME = {"Бедные недра", "Острова", "Засуха", "Тесно, но богато", "Бури",
        "Медный край", "Бум спроса", "Скалистая", "Энергосеть"};
    public static final String[] MDESC = {
        "Жилы маленькие и иссякают: 150-300 кусков на клетку.",
        "Суша - острова. Конвейер можно класть на воду (сваи +1 Кр).",
        "Озёр нет, угля мало, уголь прогорает за 3 плавки.",
        "Суша 28x28 среди моря, зато руды много и буры быстрее.",
        "Каждые 4-6 минут буря: 25 с буры стоят.",
        "Железа мало, меди много. Железо дороже на рынке.",
        "Заказов больше, платят на 30% щедрее, цены скачут.",
        "Скалы тянутся лабиринтом - конвейеры в обход.",
        "Машинам нужен ток: ТЭЦ на угле, солнце днём, батареи ночью, ЛЭП."};
    /** Насколько модификатор усложняет карту: от риска растут награды за заказы и выбор при перелёте. */
    static final int[] MRISK = {2, 2, 1, 1, 1, 1, 0, 1, 2};

    // ---- энергосеть и контроллер (версия 0.6) ----
    /** Сутки: 960 тиков (120 с): 60 с день, 10 с закат, 40 с ночь, 10 с рассвет. */
    public static final int DAY_LEN = 960;
    static final int HUB_KW = 30, GEN_KW = 50, SOLAR_KW = 30, BATT_CAP = 4000, BATT_RATE = 40;
    static final int GEN_COAL_T = 120;
    static final int KW_DRILL = 10, KW_FURN = 5, KW_ASM = 20;
    static final int POLE_LINK = 7, POLE_RAD = 5, HUB_RAD = 6;
    /** Условия контроллера (it[i]): склад >, склад <, заряд <, заряд >, ночь, буря. */
    public static final int C_GT = 0, C_LT = 1, C_BLT = 2, C_BGT = 3, C_NIGHT = 4, C_STORM = 5, NC = 6;
    public static final String[] CNAME = {"Склад >", "Склад <", "Заряд <", "Заряд >", "Ночь", "Буря"};

    /** Сваи под конвейером на воде (Острова): кирпичей сверх цены. */
    static final int PILE = 1;
    /** Буря: через сколько тиков первая, промежуток между бурями, длина, предупреждение. */
    static final int STORM_FIRST = 2400, STORM_GAP = 1920, STORM_RND = 960, STORM_LEN = 200, STORM_WARN = 80;

    // ---- наследие колонии (перки), копия на момент высадки ----
    static final int P_STOCK = 0, P_CASH = 1, P_DRILL = 2, P_REP = 3, P_LINKS = 4, P_ARCH = 5, P_SCI = 6, P_ASM = 7,
        NP = 8;

    // результат постройки
    public static final int OK = 0, E_BOUNDS = 1, E_BUSY = 2, E_TERRAIN = 3, E_ORE = 4, E_LOCKED = 5, E_COST = 6;

    /** «CEH1» - сохранения до 0.5 (без колоний), «CEH2» - с версией формата (2 или 3 с энергосетью). */
    static final int MAGIC = 0x43454831, MAGIC2 = 0x43454832;
    static final int VERSION = 3;

    // ---- состояние ----
    long seed;
    /** Модификаторы карты, номер колонии (от него растут цели), наследие, изученное (биты Tech). */
    int mods, colony, tech;
    final byte[] perk = new byte[NP];
    int tick;
    int lvl;
    final int[] gp = new int[2];
    final int[] stock = new int[NI];
    final int[] delivered = new int[NI];
    int hubX, hubY;
    /** Последнее событие (выполнена цель) - экран показывает его, когда msgSeq растёт. */
    String msg = "";
    int msgSeq;
    /** Короткие события (заказы, бури, жилы) - экран показывает строкой, когда evSeq растёт. */
    String ev = "";
    int evSeq;
    /** Растёт при каждой смене местности (иссякла жила) - кэш земли изометрии перерисовывается. */
    int terVer;
    /** Буря: с какого тика и до какого (не включая); без бурь stormAt = MAX_VALUE. */
    int stormAt = Integer.MAX_VALUE, stormEnd = Integer.MAX_VALUE;
    private boolean flyNoted;
    /** Рынок, заказы, деньги и репутация. */
    final Trade trade;

    final byte[] ter = new byte[N];
    /** Сколько кусков осталось в жиле (только на картах «Бедные недра», иначе null - руда бесконечна). */
    short[] ore;
    /** Тип здания и направление выхода. */
    final byte[] bt = new byte[N], dir = new byte[N];
    /** Предмет на конвейере/развилке/перекрёстке; у печи - вид руды во входе. */
    final byte[] it = new byte[N];
    /** Шаг предмета на конвейере 0..STEPS-1; у печи - счётчик плавок для «Двойной шихты». */
    final byte[] pr = new byte[N];
    /** Входы A и B (руда/уголь у печи, ингредиенты у сборщика). */
    final byte[] a = new byte[N], b = new byte[N];
    /** Выходной запас: вид ok и количество o (бур, печь, сборщик, ящик). */
    final byte[] o = new byte[N], ok = new byte[N];
    /** Разное: у конвейера - откуда въехал предмет, у печи - заряд угля, у сборщика - рецепт,
     *  у развилки - очередь выходов и вход, у перекрёстка - куда едет предмет. */
    final byte[] rc = new byte[N];
    /** Ход работы машины в тиках. */
    final byte[] mp = new byte[N];
    /** st - тик, когда предмет въехал (в этот тик он больше не двигается); vis - метка обхода цепочки. */
    final int[] st = new int[N], vis = new int[N];
    /** Номера клеток со зданиями (кроме Базы) по возрастанию - тик обходит только их. */
    final short[] list = new short[N];
    int nlist;
    private final short[] stack = new short[N];

    // ---- энергосеть и контроллеры ----
    /** Клетка в зоне электросети (1 - есть питание, 2 - узел сети подключён к Базе). */
    final byte[] pwr = new byte[N];
    /** Клетка остановлена соседним контроллером (обновляется каждый тик при наличии контроллеров). */
    final byte[] halted = new byte[N];
    boolean gridDirty = true;
    int pwrSup, pwrDem, pwrPct = 100, pwrAcc;
    int battCap, battCharge, battPct;
    private int nBatt, nCtrl;
    /** Соединения ЛЭП для рисования проводов: пары клеток (a, b). */
    final short[] wireA = new short[256], wireB = new short[256];
    int nWires;

    // ---- параметры, которые зависят от исследований, модификаторов и наследия (recompute) ----
    int drillT, furnT, coalSm;
    boolean fastBelt, dblSmelt;
    int[][] cost = COST;
    /** Рецепты этого мира: нормы входов A и B, выход, тиков. */
    final int[] ra = new int[NR], rb = new int[NR], ro = new int[NR], rt = new int[NR];

    public World(long seed) {
        this(seed, 0, 0, null);
    }

    /** Новая карта: зерно, модификаторы, номер колонии (сложность целей) и наследие (перки). */
    public World(long seed, int mods, int colony, byte[] perks) {
        this.seed = seed;
        this.mods = mods & ((1 << NM) - 1);
        this.colony = colony;
        if (perks != null) {
            System.arraycopy(perks, 0, perk, 0, NP);
        }
        trade = new Trade(this);
        generate();
        recompute();
        for (int k = 0; k < START.length; k += 2) {
            stock[START[k]] = START[k + 1];
        }
        stock[I_IRON] += 40 * perk[P_STOCK];
        stock[I_BRICK] += 20 * perk[P_STOCK];
        trade.init();
        if ((this.mods & M_STORMS) != 0) {
            stormAt = STORM_FIRST + trade.rnd(STORM_RND);
            stormEnd = stormAt + STORM_LEN;
        }
    }

    // ================= генерация =================

    private void generate() {
        Random r = new Random(seed);
        hubX = W / 2 - 1;
        hubY = H / 2 - 1;
        if ((mods & M_ISLANDS) != 0) {
            islands(r);
        } else {
            mainland(r);
        }
        if ((mods & M_TIGHT) != 0) {
            // плато 28x28 среди моря
            for (int i = 0; i < N; i++) {
                if (hubDist(i % W, i / W) > 13) {
                    ter[i] = T_WATER;
                }
            }
        }
        // вокруг базы - чистая земля
        for (int y = hubY - 3; y <= hubY + 4; y++) {
            for (int x = hubX - 3; x <= hubX + 4; x++) {
                setT(x, y, T_GROUND);
            }
        }
        for (int k = 0; k < 4; k++) {
            bt[(hubY + (k >> 1)) * W + hubX + (k & 1)] = (byte) B_HUB;
        }
        if ((mods & M_POOR) != 0) {
            ore = new short[N];
            for (int i = 0; i < N; i++) {
                if (ter[i] >= T_IRON && ter[i] <= T_STONE) {
                    ore[i] = (short) (150 + r.nextInt(151));
                }
            }
        }
    }

    /**
     * Обычная суша. Без модификаторов порядок случайных чисел тот же, что до 0.5, - карты по зерну
     * не изменились. Модификаторы меняют только числа: сколько скал, озёр, радиусы и виды жил.
     */
    private void mainland(Random r) {
        boolean rocks = (mods & M_ROCKS) != 0, tight = (mods & M_TIGHT) != 0, poor = (mods & M_POOR) != 0;
        boolean drought = (mods & M_DROUGHT) != 0, copper = (mods & M_COPPER) != 0;
        // скалы - короткие случайные блуждания
        int walks = rocks ? 64 : 24;
        for (int k = 0; k < walks; k++) {
            int x = r.nextInt(W), y = r.nextInt(H), len = 4 + r.nextInt(rocks ? 16 : 10);
            for (int s = 0; s < len; s++) {
                if (hubDist(x, y) > 5) {
                    setT(x, y, T_ROCK);
                }
                int d = r.nextInt(4);
                x += DX[d];
                y += DY[d];
            }
        }
        // озёра подальше от базы
        if (!drought) {
            for (int k = 0; k < 5; k++) {
                int x = 3 + r.nextInt(W - 6), y = 3 + r.nextInt(H - 6), rad = 2 + r.nextInt(2);
                if (hubDist(x, y) > 11) {
                    blob(r, x, y, rad, T_WATER);
                }
            }
        }
        // ближние месторождения: каждая руда в своей четверти вокруг базы
        int[] q = shuffle4(r);
        for (int j = 0; j < 4; j++) {
            int sx = (q[j] == 1 || q[j] == 2) ? 1 : -1, sy = q[j] >= 2 ? 1 : -1;
            int cx = hubX + (sx > 0 ? 1 : 0) + sx * (6 + r.nextInt(3));
            int cy = hubY + (sy > 0 ? 1 : 0) + sy * (6 + r.nextInt(3));
            int t = T_IRON + j;
            int rad = tight ? 3 : poor ? 1 : 2;
            if ((copper && t == T_IRON) || (drought && t == T_COAL)) {
                rad = 1;
            }
            blob(r, cx, cy, rad, t);
        }
        // дальние месторождения
        int far = tight ? 16 : poor ? 5 : 10;
        for (int k = 0; k < far; k++) {
            int x, y;
            boolean fits;
            if (tight) {
                x = hubX - 12 + r.nextInt(26);
                y = hubY - 12 + r.nextInt(26);
                fits = hubDist(x, y) >= 5;
            } else {
                x = 3 + r.nextInt(W - 6);
                y = 3 + r.nextInt(H - 6);
                fits = hubDist(x, y) >= 12;
            }
            int rad = 2 + r.nextInt(2);
            int t = T_IRON + (k & 3);
            if (copper && t == T_IRON) {
                t = T_COPPER;
            }
            if (drought && t == T_COAL) {
                t = T_STONE;
            }
            if (fits) {
                blob(r, x, y, rad, t);
            }
        }
    }

    /** Острова: море, родной остров с железом, камнем и углём, медь - на соседнем острове. */
    private void islands(Random r) {
        boolean drought = (mods & M_DROUGHT) != 0, copper = (mods & M_COPPER) != 0;
        for (int i = 0; i < N; i++) {
            ter[i] = T_WATER;
        }
        blob(r, hubX, hubY, 8, T_GROUND);
        for (int k = 0; k < 3; k++) {
            blob(r, hubX - 4 + r.nextInt(10), hubY - 4 + r.nextInt(10), 4 + r.nextInt(2), T_GROUND);
        }
        // соседние острова; первый - медный (в 15 клетках по одному из 8 направлений), на нём ещё и уголь
        for (int k = 0; k < 6; k++) {
            int x = 0, y = 0;
            if (k == 0) {
                int a = r.nextInt(8);
                x = hubX + (a == 0 || a == 1 || a == 7 ? 16 : a >= 3 && a <= 5 ? -15 : 0);
                y = hubY + (a >= 1 && a <= 3 ? 16 : a >= 5 ? -15 : 0);
            } else {
                for (int tries = 0; tries < 40; tries++) {
                    x = 4 + r.nextInt(W - 8);
                    y = 4 + r.nextInt(H - 8);
                    if (hubDist(x, y) >= 13) {
                        break;
                    }
                }
            }
            blob(r, x, y, 3 + r.nextInt(3), T_GROUND);
            int t = k == 0 ? T_COPPER : T_IRON + r.nextInt(4);
            blob(r, x, y, 2, t);
            if (k == 0) {
                blob(r, x + (x < hubX ? 2 : -2), y + (y < hubY ? 2 : -2), 1, T_COAL);
            }
        }
        // скалы - только на суше
        int walks = (mods & M_ROCKS) != 0 ? 24 : 10;
        for (int k = 0; k < walks; k++) {
            int x = r.nextInt(W), y = r.nextInt(H), len = 3 + r.nextInt(6);
            for (int s = 0; s < len; s++) {
                if (x >= 0 && y >= 0 && x < W && y < H && ter[y * W + x] == T_GROUND && hubDist(x, y) > 5) {
                    ter[y * W + x] = T_ROCK;
                }
                int d = r.nextInt(4);
                x += DX[d];
                y += DY[d];
            }
        }
        // руды родного острова в трёх четвертях
        int[] q = shuffle4(r);
        int[] kinds = {T_IRON, T_STONE, T_COAL};
        for (int j = 0; j < 3; j++) {
            int sx = (q[j] == 1 || q[j] == 2) ? 1 : -1, sy = q[j] >= 2 ? 1 : -1;
            int cx = hubX + (sx > 0 ? 1 : 0) + sx * (5 + r.nextInt(2));
            int cy = hubY + (sy > 0 ? 1 : 0) + sy * (5 + r.nextInt(2));
            int t = kinds[j];
            int rad = (copper && t == T_IRON) || (drought && t == T_COAL) ? 1 : 2;
            blob(r, cx, cy, rad, t);
        }
    }

    private static int[] shuffle4(Random r) {
        int[] q = {0, 1, 2, 3};
        for (int k = 3; k > 0; k--) {
            int j = r.nextInt(k + 1), t = q[k];
            q[k] = q[j];
            q[j] = t;
        }
        return q;
    }

    /** Расстояние «по клеткам» (максимум из dx, dy) до ближайшей клетки базы. */
    int hubDist(int x, int y) {
        int dx = x < hubX ? hubX - x : (x > hubX + 1 ? x - hubX - 1 : 0);
        int dy = y < hubY ? hubY - y : (y > hubY + 1 ? y - hubY - 1 : 0);
        return Math.max(dx, dy);
    }

    private void blob(Random r, int cx, int cy, int rad, int t) {
        for (int y = cy - rad - 1; y <= cy + rad + 1; y++) {
            for (int x = cx - rad - 1; x <= cx + rad + 1; x++) {
                int d2 = (x - cx) * (x - cx) + (y - cy) * (y - cy);
                if (d2 <= rad * rad + r.nextInt(rad + 2)) {
                    setT(x, y, t);
                }
            }
        }
    }

    private void setT(int x, int y, int t) {
        if (x >= 0 && y >= 0 && x < W && y < H) {
            ter[y * W + x] = (byte) t;
        }
    }

    /** Для тестов и сценариев: поменять местность (только под пустой клеткой). */
    void setTerrain(int x, int y, int t) {
        if (bt[y * W + x] == 0) {
            setT(x, y, t);
            if (ore != null) {
                ore[y * W + x] = (short) (t >= T_IRON && t <= T_STONE ? 300 : 0);
            }
            terVer++;
        }
    }

    /** Суммарный риск модификаторов. */
    static int risk(int mods) {
        int s = 0;
        for (int k = 0; k < NM; k++) {
            if ((mods & (1 << k)) != 0) {
                s += MRISK[k];
            }
        }
        return s;
    }

    // ================= исследования и параметры =================

    /** Изучено ли исследование с номером bit (см. Tech). */
    boolean has(int bit) {
        return (tech & (1 << bit)) != 0;
    }

    /** Пересчитать темпы, цены и рецепты по исследованиям, модификаторам и наследию. */
    void recompute() {
        int d = DRILL_T - perk[P_DRILL];
        if ((mods & M_TIGHT) != 0) {
            d -= 3;
        }
        if (has(Tech.DRILL)) {
            d = d * 3 / 4;
        }
        drillT = d;
        coalSm = COAL_SMELTS - ((mods & M_DROUGHT) != 0 ? 1 : 0) + (has(Tech.COAL) ? 2 : 0);
        furnT = has(Tech.HEAT) ? 12 : FURN_T;
        dblSmelt = has(Tech.DOUBLE);
        fastBelt = has(Tech.BELTS);
        cost = has(Tech.CHEAP) ? COST2 : COST;
        for (int r = 0; r < NR; r++) {
            ra[r] = REC[r][1];
            rb[r] = REC[r][3];
            ro[r] = REC[r][5];
            rt[r] = REC[r][6];
        }
        if (has(Tech.THRIFT)) {
            ra[0] = 3;
            ro[0] = 2;
            ro[1] = 3;
        }
        if (has(Tech.AUTO)) {
            rt[2] = 16;
            rt[3] = 20;
        }
        if (has(Tech.PRECISE)) {
            for (int r = 0; r < NR; r++) {
                rt[r] = rt[r] * 3 / 4;
            }
        }
    }

    // ================= доступ =================

    public int tickCount() {
        return tick;
    }

    public int level() {
        return lvl;
    }

    public boolean won() {
        return lvl >= NG;
    }

    public int stock(int item) {
        return stock[item];
    }

    public int terrain(int x, int y) {
        return ter[y * W + x];
    }

    public int building(int x, int y) {
        return bt[y * W + x];
    }

    static int nb(int i, int d) {
        int x = i % W + DX[d], y = i / W + DY[d];
        if (x < 0 || y < 0 || x >= W || y >= H) {
            return -1;
        }
        return y * W + x;
    }

    /** Сколько надо предмета j-й строки цели g в этой колонии (цели растут на 25% за колонию, до x2). */
    int goalNeed(int g, int j) {
        int n = GOAL[g][j * 2 + 1];
        int pct = 100 + 25 * Math.min(colony, 4);
        return n * pct / 100;
    }

    /** Рецепт можно выбрать. */
    public boolean recipeOpen(int r) {
        return lvl >= REC[r][7] || (perk[P_ASM] > 0 && REC[r][7] <= 1);
    }

    /** Здание открыто. */
    public boolean unlocked(int type) {
        if (type == B_ASM && perk[P_ASM] > 0) {
            return true;
        }
        if (type >= B_GEN && type <= B_POLE) {
            return hasPower();
        }
        return type >= 0 && type < UNLOCK.length && lvl >= UNLOCK[type];
    }

    /** На этой карте включена энергосеть. */
    public boolean hasPower() {
        return (mods & M_POWER) != 0;
    }

    /** Яркость солнца 0..100% по времени суток (в бурю - 0). */
    public int sunPct() {
        if (!hasPower()) {
            return 100;
        }
        if (storm()) {
            return 0;
        }
        int ph = tick % DAY_LEN;
        if (ph < 480) {
            return 100;
        }
        if (ph < 560) {
            return (560 - ph) * 100 / 80;
        }
        if (ph < 880) {
            return 0;
        }
        return (ph - 880) * 100 / 80;
    }

    /** Сейчас ночь (или буря). */
    public boolean isNight() {
        return hasPower() && sunPct() < 25;
    }

    /** Машина подключена к энергосети (всегда true, если сеть выключена). */
    public boolean isPowered(int i) {
        return !hasPower() || pwr[i] != 0;
    }

    /** Потребляет ли этот тип здания электричество. */
    static boolean needsPower(int type) {
        return type == B_DRILL || type == B_FURNACE || type == B_ASM;
    }

    /** Короткая читаемая строка программы контроллера в клетке i. */
    public String ctrlRule(int i) {
        int cond = it[i];
        String act = rc[i] == 0 ? "СТОП" : "ПУСК";
        if (cond == C_GT || cond == C_LT) {
            int item = a[i] >= 1 && a[i] < NI ? a[i] : I_IRON;
            return ISHORT[item] + (cond == C_GT ? ">" : "<") + (b[i] * 10) + "->" + act;
        }
        if (cond == C_BLT || cond == C_BGT) {
            return "Зар" + (cond == C_BLT ? "<" : ">") + (b[i] * 5) + "%->" + act;
        }
        return (cond == C_NIGHT ? "Ночь" : "Буря") + "->" + act;
    }

    /** Настроить программу контроллера в клетке (x, y). */
    public boolean setCtrl(int x, int y, int cond, int item, int thr, int act) {
        int i = y * W + x;
        if (bt[i] != B_CTRL) {
            return false;
        }
        it[i] = (byte) ((cond % NC + NC) % NC);
        a[i] = (byte) (item < 1 ? 1 : item >= NI ? NI - 1 : item);
        b[i] = (byte) (thr < 1 ? 1 : thr > 20 ? 20 : thr);
        rc[i] = (byte) (act & 1);
        return true;
    }

    /** Буря идёт: буры стоят. */
    boolean storm() {
        return tick >= stormAt && tick < stormEnd;
    }

    /** Можно ли улетать: все цели выполнены и репутация набрана. */
    boolean canFly() {
        return lvl >= NG && trade.rep >= Trade.FLY_REP;
    }

    /** Сколько тиков длится цикл машины (для полоски хода). */
    int cycle(int i) {
        switch (bt[i]) {
            case B_DRILL:
                return drillT;
            case B_FURNACE:
                return furnT;
            case B_ASM:
                return rt[rc[i]];
            default:
                return 1;
        }
    }

    /** Выход машины забит - она стоит. */
    boolean outFull(int i) {
        switch (bt[i]) {
            case B_DRILL:
                return o[i] >= DRILL_OUT;
            case B_FURNACE:
                return o[i] >= FURN_OUT;
            case B_ASM:
                return o[i] + ro[rc[i]] > ASM_OUT;
            case B_CHEST:
                return o[i] >= CHEST_CAP;
            default:
                return false;
        }
    }

    /** Бур стоит на пустой клетке: жила иссякла. */
    boolean exhausted(int i) {
        return bt[i] == B_DRILL && (ter[i] < T_IRON || ter[i] > T_STONE);
    }

    void event(String s) {
        ev = s;
        evSeq++;
    }

    // ================= стройка =================

    public boolean canAfford(int type) {
        int[] c = cost[type];
        return stock[c[0]] >= c[1] && (c[2] == 0 || stock[c[2]] >= c[3]);
    }

    /** Чего не хватает для постройки: предмет (0 - всего хватает). */
    public int missing(int type) {
        int[] c = cost[type];
        if (stock[c[0]] < c[1]) {
            return c[0];
        }
        if (c[2] != 0 && stock[c[2]] < c[3]) {
            return c[2];
        }
        return 0;
    }

    /** Конвейер на воде (только «Острова»): нужен кирпич на сваи. */
    boolean onPiles(int i, int type) {
        return type == B_BELT && ter[i] == T_WATER && (mods & M_ISLANDS) != 0;
    }

    public int check(int x, int y, int type) {
        if (x < 0 || y < 0 || x >= W || y >= H) {
            return E_BOUNDS;
        }
        if (type < B_BELT || type > B_MAX || type == B_HUB || !unlocked(type)) {
            return E_LOCKED;
        }
        int i = y * W + x;
        if (bt[i] != 0) {
            return E_BUSY;
        }
        int t = ter[i];
        if (t == T_ROCK || (t == T_WATER && !onPiles(i, type))) {
            return E_TERRAIN;
        }
        if (type == B_DRILL && (t < T_IRON || t > T_STONE)) {
            return E_ORE;
        }
        if (!canAfford(type)) {
            return E_COST;
        }
        if (onPiles(i, type) && stock[I_BRICK] < PILE) {
            return E_COST;
        }
        return OK;
    }

    /** Построить здание type с выходом d. Цена списывается со склада. */
    public int place(int x, int y, int type, int d) {
        int e = check(x, y, type);
        if (e != OK) {
            return e;
        }
        int[] c = cost[type];
        stock[c[0]] -= c[1];
        stock[c[2]] -= c[3];
        int i = y * W + x;
        if (onPiles(i, type)) {
            stock[I_BRICK] -= PILE;
        }
        clear(i);
        bt[i] = (byte) type;
        dir[i] = (byte) (d & 3);
        if (type == B_CTRL) {
            // правило по умолчанию: «если ЖП > 100 -> СТОП»
            it[i] = C_GT;
            a[i] = I_IRON;
            b[i] = 10;
            rc[i] = 0;
            nCtrl++;
        }
        insert(i);
        if (type >= B_GEN && type <= B_POLE) {
            gridDirty = true;
        }
        return OK;
    }

    /** Снести: цена и всё содержимое возвращаются на склад (цена - по нынешним ценам). */
    public boolean demolish(int x, int y) {
        if (x < 0 || y < 0 || x >= W || y >= H) {
            return false;
        }
        int i = y * W + x;
        int t = bt[i];
        if (t == 0 || t == B_HUB) {
            return false;
        }
        int[] c = cost[t];
        stock[c[0]] += c[1];
        stock[c[2]] += c[3];
        if (onPiles(i, t)) {
            stock[I_BRICK] += PILE;
        }
        switch (t) {
            case B_BELT:
            case B_SPLIT:
            case B_CROSS:
                stock[it[i]] += it[i] != 0 ? 1 : 0;
                break;
            case B_FURNACE:
                stock[it[i]] += a[i];
                stock[I_COAL] += b[i];
                break;
            case B_ASM:
                stock[REC[rc[i]][0]] += a[i];
                stock[REC[rc[i]][2]] += b[i];
                break;
            case B_GEN:
                stock[I_COAL] += b[i];
                break;
            case B_CTRL:
                if (nCtrl > 0) {
                    nCtrl--;
                }
                break;
            default:
                break;
        }
        stock[ok[i]] += o[i];
        stock[0] = 0;
        clear(i);
        remove(i);
        if (t >= B_GEN && t <= B_POLE) {
            gridDirty = true;
        }
        return true;
    }

    private void clear(int i) {
        bt[i] = 0;
        dir[i] = 0;
        it[i] = 0;
        pr[i] = 0;
        a[i] = 0;
        b[i] = 0;
        o[i] = 0;
        ok[i] = 0;
        rc[i] = 0;
        mp[i] = 0;
        st[i] = 0;
    }

    /** Повернуть здание (развилка, перекрёсток, генераторы и опора не поворачиваются). */
    public boolean rotate(int x, int y, int d) {
        int i = y * W + x;
        int t = bt[i];
        if (t == 0 || t == B_SPLIT || t == B_CROSS || t == B_HUB || (t >= B_GEN && t <= B_POLE)) {
            return false;
        }
        dir[i] = (byte) (d & 3);
        return true;
    }

    public int dirAt(int x, int y) {
        return dir[y * W + x];
    }

    /** Сменить рецепт сборщика; ингредиенты из входов возвращаются на склад. */
    public boolean setRecipe(int x, int y, int r) {
        int i = y * W + x;
        if (bt[i] != B_ASM || r < 0 || r >= NR || !recipeOpen(r)) {
            return false;
        }
        int old = rc[i];
        stock[REC[old][0]] += a[i];
        stock[REC[old][2]] += b[i];
        stock[0] = 0;
        a[i] = 0;
        b[i] = 0;
        mp[i] = 0;
        rc[i] = (byte) r;
        return true;
    }

    public int recipeAt(int x, int y) {
        return rc[y * W + x];
    }

    private void insert(int i) {
        int k = nlist;
        while (k > 0 && list[k - 1] > i) {
            k--;
        }
        System.arraycopy(list, k, list, k + 1, nlist - k);
        list[k] = (short) i;
        nlist++;
    }

    private void remove(int i) {
        for (int k = 0; k < nlist; k++) {
            if (list[k] == i) {
                nlist--;
                System.arraycopy(list, k + 1, list, k, nlist - k);
                return;
            }
        }
    }

    // ================= симуляция =================

    /**
     * Принять предмет k, едущий в направлении d, в клетку i. true - принят (источник его отдаёт).
     * Это единственное место, где предмет появляется в новой клетке, поэтому передача атомарна:
     * либо приёмник взял предмет, либо всё остаётся у источника.
     */
    boolean accept(int i, int k, int d) {
        switch (bt[i]) {
            case B_BELT:
                // нельзя въехать в конвейер спереди (навстречу его ходу)
                if (it[i] != 0 || dir[i] == ((d + 2) & 3)) {
                    return false;
                }
                // слияние «молнией»: прошлый предмет въехал с этой же стороны, а с другой ждут - уступить
                if (rc[i] == d && rival(i, d)) {
                    return false;
                }
                it[i] = (byte) k;
                pr[i] = 0;
                rc[i] = (byte) d;
                st[i] = tick;
                return true;
            case B_SPLIT:
                if (it[i] != 0) {
                    return false;
                }
                it[i] = (byte) k;
                rc[i] = (byte) ((rc[i] & 3) | (d << 2));
                st[i] = tick;
                return true;
            case B_CROSS:
                if (it[i] != 0) {
                    return false;
                }
                it[i] = (byte) k;
                rc[i] = (byte) d;
                st[i] = tick;
                return true;
            case B_FURNACE:
                if (k == I_COAL) {
                    if (b[i] < FURN_IN) {
                        b[i]++;
                        return true;
                    }
                    return false;
                }
                if ((k == I_IRON_ORE || k == I_COPPER_ORE || k == I_STONE) && (a[i] == 0 || it[i] == k)
                        && a[i] < FURN_IN) {
                    it[i] = (byte) k;
                    a[i]++;
                    return true;
                }
                return false;
            case B_ASM: {
                int r = rc[i];
                int[] rec = REC[r];
                if (k == rec[0] && a[i] < ra[r] * 2) {
                    a[i]++;
                    return true;
                }
                if (rec[2] != 0 && k == rec[2] && b[i] < rb[r] * 2) {
                    b[i]++;
                    return true;
                }
                return false;
            }
            case B_CHEST:
                if ((o[i] == 0 || ok[i] == k) && o[i] < CHEST_CAP) {
                    ok[i] = (byte) k;
                    o[i]++;
                    return true;
                }
                return false;
            case B_GEN:
                if (k == I_COAL && b[i] < FURN_IN) {
                    b[i]++;
                    return true;
                }
                return false;
            case B_HUB:
                deliver(k);
                return true;
            default:
                return false;
        }
    }

    /** Ждёт ли кто-то ещё (кроме входа со стороны d) въезда в конвейер i в этот тик. */
    private boolean rival(int i, int d) {
        int from = (d + 2) & 3;
        for (int e = 0; e < 4; e++) {
            if (e == dir[i] || e == from) {
                continue;
            }
            int n = nb(i, e);
            if (n < 0) {
                continue;
            }
            int in = (e + 2) & 3; // в этом направлении сосед везёт к нам
            switch (bt[n]) {
                case B_BELT:
                    if (dir[n] == in && it[n] != 0 && pr[n] == STEPS - 1 && st[n] != tick) {
                        return true;
                    }
                    break;
                case B_DRILL:
                case B_FURNACE:
                case B_ASM:
                case B_CHEST:
                    if (dir[n] == in && o[n] > 0) {
                        return true;
                    }
                    break;
                case B_SPLIT:
                    // развилка не отдаёт назад, во вход
                    if (it[n] != 0 && st[n] != tick && ((((rc[n] >> 2) & 3) + 2) & 3) != in) {
                        return true;
                    }
                    break;
                case B_CROSS:
                    if (it[n] != 0 && rc[n] == in && st[n] != tick) {
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        return false;
    }

    /**
     * Предмет попал на Базу: в зачёт цели; затем - в действующий заказ на этот предмет (он
     * отгружается заказчику) или на склад.
     */
    private void deliver(int k) {
        delivered[k]++;
        if (lvl < NG) {
            int[] g = GOAL[lvl];
            boolean done = true;
            for (int j = 0; j < 2; j++) {
                if (g[j * 2] == 0) {
                    continue;
                }
                int need = goalNeed(lvl, j);
                if (g[j * 2] == k && gp[j] < need) {
                    gp[j]++;
                }
                if (gp[j] < need) {
                    done = false;
                }
            }
            if (done) {
                msg = GOPEN[lvl];
                lvl++;
                gp[0] = 0;
                gp[1] = 0;
                msgSeq++;
                noteFly();
            }
        }
        if (trade.na > 0 && trade.take(k)) {
            return;
        }
        if (stock[k] < 999999) {
            stock[k]++;
        }
    }

    /** Один раз сообщить, что колония готова к перелёту. */
    void noteFly() {
        if (!flyNoted && canFly()) {
            flyNoted = true;
            event("Колония готова к перелёту!");
        }
    }

    /** Перестроить покрытие электросети и список проводов (только при стройке/сносе). */
    void rebuildGrid() {
        gridDirty = false;
        for (int i = 0; i < N; i++) {
            pwr[i] = 0;
        }
        nWires = 0;
        nBatt = 0;
        if (!hasPower()) {
            battCap = 0;
            battCharge = 0;
            battPct = 0;
            return;
        }
        // BFS от Базы по всем опорам ЛЭП и энергозданиям в пределах POLE_LINK
        int head = 0, tail = 0;
        int hubCell = hubY * W + hubX;
        markPowerArea(hubX, hubY, HUB_RAD, true);
        stack[tail++] = (short) hubCell;
        pwr[hubCell] = 2;
        while (head < tail) {
            int cur = stack[head++];
            int cx = cur % W, cy = cur / W;
            boolean isHub = cur == hubCell;
            for (int k = 0; k < nlist; k++) {
                int j = list[k];
                int t = bt[j];
                if (t < B_GEN || t > B_POLE || pwr[j] == 2) {
                    continue;
                }
                int jx = j % W, jy = j / W;
                int dist = isHub ? hubDist(jx, jy) : Math.max(Math.abs(jx - cx), Math.abs(jy - cy));
                if (dist <= POLE_LINK) {
                    pwr[j] = 2;
                    if (nWires < wireA.length) {
                        wireA[nWires] = (short) cur;
                        wireB[nWires] = (short) j;
                        nWires++;
                    }
                    if (t == B_POLE) {
                        markPowerArea(jx, jy, POLE_RAD, false);
                        stack[tail++] = (short) j;
                    } else if (t == B_BATT) {
                        nBatt++;
                    }
                }
            }
        }
        battCap = nBatt * BATT_CAP;
        if (battCharge > battCap) {
            battCharge = battCap;
        }
        battPct = battCap > 0 ? battCharge * 100 / battCap : 0;
    }

    private void markPowerArea(int cx, int cy, int rad, boolean hub) {
        int x0 = Math.max(0, cx - rad), x1 = Math.min(W - 1, cx + rad + (hub ? 1 : 0));
        int y0 = Math.max(0, cy - rad), y1 = Math.min(H - 1, cy + rad + (hub ? 1 : 0));
        for (int y = y0; y <= y1; y++) {
            int row = y * W;
            for (int x = x0; x <= x1; x++) {
                if (pwr[row + x] == 0) {
                    pwr[row + x] = 1;
                }
            }
        }
    }

    /** Обновить сигналы контроллеров (только если на карте есть хотя бы один контроллер). */
    private void evalControllers() {
        for (int k = 0; k < nlist; k++) {
            int i = list[k];
            halted[i] = 0;
        }
        for (int k = 0; k < nlist; k++) {
            int i = list[k];
            if (bt[i] != B_CTRL) {
                continue;
            }
            int cond = it[i];
            boolean met = false;
            if (cond == C_GT) {
                int item = a[i] >= 1 && a[i] < NI ? a[i] : I_IRON;
                met = stock[item] > b[i] * 10;
            } else if (cond == C_LT) {
                int item = a[i] >= 1 && a[i] < NI ? a[i] : I_IRON;
                met = stock[item] < b[i] * 10;
            } else if (cond == C_BLT) {
                met = battPct < b[i] * 5;
            } else if (cond == C_BGT) {
                met = battPct > b[i] * 5;
            } else if (cond == C_NIGHT) {
                met = isNight();
            } else if (cond == C_STORM) {
                met = storm();
            }
            // rc[i] == 0: СТОП при выполнении; rc[i] == 1: ПУСК только при выполнении
            boolean stop = rc[i] == 0 ? met : !met;
            mp[i] = (byte) (stop ? 0 : 1);
            int target = nb(i, dir[i]);
            if (target >= 0 && stop) {
                halted[target] = 1;
            }
        }
    }

    /** Шаг энергосети: выработка, спрос, батареи, возврат: делают ли машины рабочий шаг в этот тик. */
    private boolean stepPower(boolean calm) {
        if (gridDirty) {
            rebuildGrid();
        }
        int sun = sunPct();
        int sup = HUB_KW;
        int dem = 0;
        for (int k = 0; k < nlist; k++) {
            int i = list[k];
            int t = bt[i];
            if (t == B_GEN) {
                if (pwr[i] != 0 && halted[i] == 0) {
                    if (rc[i] == 0 && b[i] > 0) {
                        b[i]--;
                        rc[i] = (byte) GEN_COAL_T;
                    }
                    if (rc[i] > 0) {
                        rc[i]--;
                        sup += GEN_KW;
                        mp[i] = 1;
                    } else {
                        mp[i] = 0;
                    }
                } else {
                    mp[i] = 0;
                }
            } else if (t == B_SOLAR) {
                if (pwr[i] != 0) {
                    int kw = SOLAR_KW * sun / 100;
                    sup += kw;
                    mp[i] = (byte) (kw > 0 ? 1 : 0);
                } else {
                    mp[i] = 0;
                }
            } else if (pwr[i] != 0 && halted[i] == 0) {
                if (t == B_DRILL && o[i] < DRILL_OUT && calm && ter[i] >= T_IRON && ter[i] <= T_STONE) {
                    dem += KW_DRILL;
                } else if (t == B_FURNACE && a[i] > 0 && !outFull(i) && (rc[i] > 0 || b[i] > 0)) {
                    dem += KW_FURN;
                } else if (t == B_ASM) {
                    int r = rc[i];
                    if (a[i] >= ra[r] && b[i] >= rb[r] && (o[i] == 0 || ok[i] == REC[r][4]) && o[i] + ro[r] <= ASM_OUT) {
                        dem += KW_ASM;
                    }
                }
            }
        }
        int maxFlow = nBatt * BATT_RATE;
        int effSup = sup;
        if (sup >= dem) {
            int ch = Math.min(sup - dem, Math.min(maxFlow, battCap - battCharge));
            battCharge += ch;
            pwrPct = 100;
        } else {
            int dis = Math.min(dem - sup, Math.min(maxFlow, battCharge));
            battCharge -= dis;
            effSup = sup + dis;
            pwrPct = dem == 0 ? 100 : Math.min(100, effSup * 100 / dem);
        }
        battPct = battCap > 0 ? battCharge * 100 / battCap : 0;
        pwrSup = effSup;
        pwrDem = dem;
        pwrAcc += pwrPct;
        if (pwrAcc >= 100) {
            pwrAcc -= 100;
            return true;
        }
        return false;
    }

    /** Один тик: сначала все конвейеры (от головы цепочки к хвосту), потом машины. */
    public void tick() {
        tick++;
        int t = tick;
        boolean calm = t < stormAt || t >= stormEnd;
        boolean hasPwr = hasPower();
        if (nCtrl > 0) {
            evalControllers();
        }
        boolean pwrStep = !hasPwr || stepPower(calm);
        // 1. конвейеры. Идём по цепочке вперёд до конца, запоминая клетки, и обновляем их с конца:
        //    передний предмет освобождает место раньше, чем задний пытается въехать.
        for (int k = 0; k < nlist; k++) {
            int i = list[k];
            if (bt[i] != B_BELT || vis[i] == t) {
                continue;
            }
            int sp = 0, c = i;
            while (c >= 0 && bt[c] == B_BELT && vis[c] != t) {
                vis[c] = t;
                stack[sp++] = (short) c;
                c = nb(c, dir[c]);
            }
            while (sp > 0) {
                stepBelt(stack[--sp]);
            }
        }
        // 2. машины по возрастанию номера клетки
        int dt = drillT;
        for (int k = 0; k < nlist; k++) {
            int i = list[k];
            switch (bt[i]) {
                case B_DRILL:
                    if (o[i] < DRILL_OUT && calm && (!hasPwr || (pwr[i] != 0 && pwrStep)) && (nCtrl == 0 || halted[i] == 0)) {
                        int tr = ter[i];
                        if (tr >= T_IRON && tr <= T_STONE && ++mp[i] >= dt) {
                            mp[i] = 0;
                            o[i]++;
                            ok[i] = (byte) tr;
                            if (ore != null && --ore[i] <= 0) {
                                ter[i] = T_GROUND;
                                terVer++;
                                event("Жила иссякла - бур стоит");
                            }
                        }
                    }
                    out(i);
                    break;
                case B_FURNACE:
                    if ((!hasPwr || (pwr[i] != 0 && pwrStep)) && (nCtrl == 0 || halted[i] == 0)) {
                        furnace(i);
                    }
                    out(i);
                    break;
                case B_ASM:
                    if ((!hasPwr || (pwr[i] != 0 && pwrStep)) && (nCtrl == 0 || halted[i] == 0)) {
                        assembler(i);
                    }
                    out(i);
                    break;
                case B_CHEST:
                    if (nCtrl == 0 || halted[i] == 0) {
                        out(i);
                    }
                    break;
                case B_SPLIT:
                    split(i, t);
                    break;
                case B_CROSS:
                    if (it[i] != 0 && st[i] != t && pass(i, it[i], rc[i])) {
                        it[i] = 0;
                    }
                    break;
                default:
                    break;
            }
        }
        // 3. раз в секунду - заказы и рынок; бури - по своим часам
        if ((t & 7) == 0) {
            trade.second(t);
        }
        if (t == stormAt - STORM_WARN || t == stormAt || t == stormEnd) {
            stormStep(t);
        }
    }

    private void stormStep(int t) {
        if (t == stormAt - STORM_WARN) {
            event("Через 10 с буря!");
        } else if (t == stormAt) {
            event("Буря! Буры стоят 25 с");
        } else {
            event("Буря стихла");
            stormAt = t + STORM_GAP + trade.rnd(STORM_RND);
            stormEnd = stormAt + STORM_LEN;
        }
    }

    private void stepBelt(int c) {
        if (it[c] == 0 || st[c] == tick) {
            return;
        }
        if (pr[c] < STEPS - 1) {
            // «Скорые ленты»: первый шаг двойной - клетка за 3 тика вместо 4
            pr[c] += fastBelt && pr[c] == 0 ? 2 : 1;
            return;
        }
        if (pass(c, it[c], dir[c])) {
            it[c] = 0;
            pr[c] = 0;
        }
    }

    /** Передать предмет из клетки i соседу в направлении d. */
    private boolean pass(int i, int k, int d) {
        int n = nb(i, d);
        return n >= 0 && accept(n, k, d);
    }

    private void out(int i) {
        if (o[i] > 0 && pass(i, ok[i], dir[i])) {
            o[i]--;
        }
    }

    static int smelt(int ore) {
        return ore == I_IRON_ORE ? I_IRON : ore == I_COPPER_ORE ? I_COPPER : I_BRICK;
    }

    private void furnace(int i) {
        if (a[i] == 0) {
            return;
        }
        int res = smelt(it[i]);
        if ((o[i] != 0 && ok[i] != res) || o[i] >= FURN_OUT) {
            return;
        }
        if (rc[i] == 0) {
            if (b[i] == 0) {
                return;
            }
            b[i]--;
            rc[i] = (byte) coalSm;
        }
        if (++mp[i] >= furnT) {
            mp[i] = 0;
            a[i]--;
            rc[i]--;
            ok[i] = (byte) res;
            o[i]++;
            // «Двойная шихта»: каждая четвёртая плавка даёт лишнюю пластину
            if (dblSmelt && ++pr[i] >= 4) {
                pr[i] = 0;
                o[i]++;
            }
            if (a[i] == 0) {
                it[i] = 0;
            }
        }
    }

    private void assembler(int i) {
        int r = rc[i];
        int out = ro[r];
        if (a[i] < ra[r] || b[i] < rb[r] || (o[i] != 0 && ok[i] != REC[r][4]) || o[i] + out > ASM_OUT) {
            return;
        }
        if (++mp[i] >= rt[r]) {
            mp[i] = 0;
            a[i] -= ra[r];
            b[i] -= rb[r];
            ok[i] = (byte) REC[r][4];
            o[i] += out;
        }
    }

    /** Развилка: по кругу во все стороны, кроме той, откуда предмет пришёл. */
    private void split(int i, int t) {
        if (it[i] == 0 || st[i] == t) {
            return;
        }
        int e = (rc[i] >> 2) & 3, back = (e + 2) & 3, q = rc[i] & 3;
        for (int k = 0; k < 4; k++) {
            int d = (q + k) & 3;
            if (d != back && pass(i, it[i], d)) {
                it[i] = 0;
                rc[i] = (byte) ((e << 2) | ((d + 1) & 3));
                return;
            }
        }
    }

    /** Сколько предметов сейчас лежит в зданиях (для проверок «ничего не теряется»). */
    int itemsInside() {
        int s = 0;
        for (int k = 0; k < nlist; k++) {
            int i = list[k];
            switch (bt[i]) {
                case B_BELT:
                case B_SPLIT:
                case B_CROSS:
                    s += it[i] != 0 ? 1 : 0;
                    break;
                case B_GEN:
                    s += b[i];
                    break;
                case B_SOLAR:
                case B_BATT:
                case B_POLE:
                case B_CTRL:
                    break;
                default:
                    s += a[i] + b[i] + o[i];
            }
        }
        return s;
    }

    // ================= сохранение =================

    /**
     * Запись (формат 2): магия, версия, зерно, модификаторы, колония, наследие, исследования,
     * местность сжатая повторами, остаток жил (если они конечны), счётчики, склад, занятые клетки,
     * бури, торговля. Местность пишется, хотя есть зерно: сохранения не зависят от версии генератора.
     */
    private boolean hasExtBuildings() {
        for (int k = 0; k < nlist; k++) {
            if (bt[list[k]] > B_CROSS) {
                return true;
            }
        }
        return false;
    }

    public void save(DataOutputStream out) throws IOException {
        boolean v3 = hasPower() || hasExtBuildings();
        out.writeInt(MAGIC2);
        out.writeByte(v3 ? VERSION : 2);
        out.writeLong(seed);
        out.writeInt(mods);
        out.writeByte(colony);
        out.write(perk, 0, NP);
        out.writeInt(tech);
        int p = 0;
        while (p < N) {
            int q = p;
            while (q < N && q - p < 255 && ter[q] == ter[p]) {
                q++;
            }
            out.writeByte(q - p);
            out.writeByte(ter[p]);
            p = q;
        }
        if (ore != null) {
            for (int i = 0; i < N; i++) {
                if (ter[i] >= T_IRON && ter[i] <= T_STONE) {
                    out.writeShort(ore[i]);
                }
            }
        }
        out.writeInt(tick);
        out.writeByte(lvl);
        out.writeShort(gp[0]);
        out.writeShort(gp[1]);
        for (int k = 0; k < NI; k++) {
            out.writeInt(stock[k]);
            out.writeInt(delivered[k]);
        }
        out.writeShort(nlist);
        for (int k = 0; k < nlist; k++) {
            int i = list[k];
            out.writeShort(i);
            out.writeByte(bt[i]);
            if (bt[i] == B_BELT) {
                out.writeByte(dir[i] | (rc[i] << 2));
                out.writeByte(it[i]);
                out.writeByte(pr[i]);
            } else {
                out.writeByte(dir[i]);
                out.writeByte(it[i]);
                out.writeByte(a[i]);
                out.writeByte(b[i]);
                out.writeByte(o[i]);
                out.writeByte(ok[i]);
                out.writeByte(rc[i]);
                out.writeByte(mp[i]);
                out.writeByte(pr[i]);
            }
        }
        out.writeInt(stormAt);
        out.writeInt(stormEnd);
        trade.save(out);
        if (v3) {
            out.writeInt(battCharge);
            out.writeByte(pwrAcc);
        }
    }

    /** Чтение формата 2 и старого формата «CEH1» (тогда карта без модификаторов, торговля с нуля). */
    public static World load(DataInputStream in) throws IOException {
        int magic = in.readInt();
        if (magic == MAGIC) {
            World w = new World(in.readLong());
            w.readBody(in, false);
            // торговля в старых сохранениях не записана - начать её с уровнем этой карты
            w.trade.init();
            w.flyNoted = w.canFly();
            return w;
        }
        if (magic != MAGIC2) {
            throw new IOException("не тот формат");
        }
        int ver = in.readUnsignedByte();
        if (ver < 2 || ver > VERSION) {
            throw new IOException("версия " + ver);
        }
        long seed = in.readLong();
        int mods = in.readInt();
        int colony = in.readUnsignedByte();
        byte[] perks = new byte[NP];
        in.readFully(perks);
        for (int k = 0; k < NP; k++) {
            if (perks[k] < 0 || perks[k] > 3) {
                throw new IOException("наследие");
            }
        }
        int tech = in.readInt();
        if ((mods & ~((1 << NM) - 1)) != 0 || !Tech.valid(tech)) {
            throw new IOException("модификаторы");
        }
        World w = new World(seed, mods, colony, perks);
        w.tech = tech;
        w.recompute();
        w.readBody(in, true);
        w.stormAt = in.readInt();
        w.stormEnd = in.readInt();
        w.trade.load(in);
        if (ver >= 3) {
            w.battCharge = in.readInt();
            w.pwrAcc = in.readUnsignedByte();
        }
        w.gridDirty = true;
        if (w.hasPower()) {
            w.rebuildGrid();
        }
        w.flyNoted = w.canFly();
        return w;
    }

    /** Местность, жилы, счётчики, склад и здания; v2 - есть остаток жил и счётчик шихты у машин. */
    private void readBody(DataInputStream in, boolean v2) throws IOException {
        int p = 0;
        while (p < N) {
            int n = in.readUnsignedByte(), t = in.readByte();
            if (n == 0 || p + n > N || t < 0 || t > T_WATER) {
                throw new IOException("битая местность");
            }
            for (int k = 0; k < n; k++) {
                ter[p++] = (byte) t;
            }
        }
        // База всегда стоит на земле
        for (int k = 0; k < 4; k++) {
            ter[(hubY + (k >> 1)) * W + hubX + (k & 1)] = T_GROUND;
        }
        if (v2 && ore != null) {
            for (int i = 0; i < N; i++) {
                ore[i] = 0;
                if (ter[i] >= T_IRON && ter[i] <= T_STONE) {
                    ore[i] = in.readShort();
                }
            }
        }
        tick = in.readInt();
        lvl = in.readByte();
        gp[0] = in.readShort();
        gp[1] = in.readShort();
        if (lvl < 0 || lvl > NG) {
            throw new IOException("уровень");
        }
        for (int k = 0; k < NI; k++) {
            stock[k] = in.readInt();
            delivered[k] = in.readInt();
        }
        int n = in.readShort();
        for (int k = 0; k < n; k++) {
            int i = in.readShort();
            int t = in.readByte();
            if (i < 0 || i >= N || t < B_BELT || t > B_MAX || t == B_HUB || bt[i] != 0) {
                throw new IOException("битая запись");
            }
            bt[i] = (byte) t;
            if (t == B_CTRL) {
                nCtrl++;
            }
            if (t == B_BELT) {
                int v = in.readByte();
                dir[i] = (byte) (v & 3);
                rc[i] = (byte) ((v >> 2) & 3);
                it[i] = in.readByte();
                pr[i] = in.readByte();
            } else {
                dir[i] = in.readByte();
                it[i] = in.readByte();
                a[i] = in.readByte();
                b[i] = in.readByte();
                o[i] = in.readByte();
                ok[i] = in.readByte();
                rc[i] = in.readByte();
                mp[i] = in.readByte();
                if (v2) {
                    pr[i] = in.readByte();
                }
                if (t == B_ASM && (rc[i] < 0 || rc[i] >= NR)) {
                    throw new IOException("рецепт");
                }
            }
            insert(i);
        }
    }
}
