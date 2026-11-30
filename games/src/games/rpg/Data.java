package games.rpg;

/**
 * Таблицы игры «Сказ»: герои, рост по уровням, умения, предметы, снаряжение, враги, стаи,
 * сложность и новый круг. Всё - массивы int/String, чтобы класс был маленьким и не создавал объектов.
 */
final class Data {
    private Data() {
    }

    // ---------- Герои ----------
    static final String[] HERO = {"Мирон", "Агния", "Ратко"};
    static final String[] ROLE = {"кузнец", "травница", "охотник"};
    /** База 1-го уровня: жизнь, дух, атака, защита, ловкость. */
    static final int[][] BASE = {{42, 8, 12, 6, 6}, {30, 16, 7, 4, 8}, {34, 10, 11, 4, 11}};
    /** Прибавка за каждый уровень (без случайности - легко проверять). */
    static final int[][] GROW = {{9, 2, 3, 2, 1}, {6, 4, 2, 1, 2}, {7, 3, 3, 1, 2}};
    static final int MAX_LV = 20;

    /** Сколько опыта всего нужно, чтобы стать уровнем lv: сумма 5*i*(i+2) для i = 1..lv-1. */
    static int xpFor(int lv) {
        int s = 0;
        for (int i = 1; i < lv; i++) {
            s += 5 * i * (i + 2);
        }
        return s;
    }

    // ---------- Умения ----------
    /** Виды умений. */
    static final int SK_HIT = 0, SK_HIT_ALL = 1, SK_HEAL = 2, SK_HEAL_ALL = 3, SK_SLEEP_ALL = 4, SK_PIERCE = 5,
        SK_GUARD = 6, SK_BUFF = 7, SK_MARK = 8;
    static final String[] SK_NAME = {"Удар молота", "Размах", "Отвар", "Сон-трава", "Живица",
        "Меткий выстрел", "Град стрел", "Заслон", "Наговор", "Метка"};
    static final int[] SK_HERO = {0, 0, 1, 1, 1, 2, 2, 0, 1, 2};
    static final int[] SK_MP = {3, 5, 3, 4, 8, 3, 6, 4, 4, 2};
    static final int[] SK_LV = {1, 4, 1, 2, 5, 1, 5, 3, 4, 1};
    static final int[] SK_KIND = {SK_HIT, SK_HIT_ALL, SK_HEAL, SK_SLEEP_ALL, SK_HEAL_ALL, SK_PIERCE, SK_HIT_ALL,
        SK_GUARD, SK_BUFF, SK_MARK};
    /**
     * Сила: для ударов - процент от атаки, для лечения - основа (плюс 4 за уровень), для сна - шанс,
     * для наговора - прибавка атаки в процентах, для метки - число раундов.
     */
    static final int[] SK_POW = {170, 90, 22, 60, 18, 140, 85, 0, 30, 3};
    static final String[] SK_INFO = {"Сильный удар", "Бьёт всех врагов", "Лечит и снимает яд",
        "Усыпляет врагов", "Лечит всех", "Сквозь защиту", "По всем врагам", "Закрыть друзей",
        "Другу: сила +30%", "Враг уязвим: +25%"};
    /** Сколько раундов держится наговор. */
    static final int BUFF_ROUNDS = 3;

    // ---------- Предметы ----------
    static final int IT_POTION = 0, IT_HONEY = 1, IT_WATER = 2, IT_HIDE = 3, IT_FANG = 4, IT_GEM = 5, IT_CHARM = 6;
    static final String[] IT_NAME = {"Зелье", "Мёд", "Живая вода", "Волчья шкура", "Клык", "Самоцвет", "Оберег"};
    static final int[] IT_BUY = {12, 20, 60, 0, 0, 0, 0};
    /** Цена продажи; 0 - не продаётся. */
    static final int[] IT_SELL = {6, 10, 30, 8, 14, 40, 0};
    static final String[] IT_INFO = {"+35 жизни, от яда", "Дух +12", "Поднимает павшего",
        "Можно продать", "Можно продать", "Можно продать", "Бережёт от сна"};
    static final int N_ITEMS = 7;
    /** Предметов в сохранении первой версии. */
    static final int N_ITEMS_V1 = 6;

    // ---------- Снаряжение: уровни 0..3 (3-й - только на новом круге) ----------
    static final String[][] WPN = {{"Отцов молот", "Булатный меч", "Меч-кладенец", "Молот-гром"},
        {"Ореховый посох", "Резной посох", "Посох-оберег", "Посох Зари"},
        {"Простой лук", "Тисовый лук", "Лук-громовик", "Соколиный лук"}};
    static final int[][] WPN_ATK = {{0, 6, 13, 22}, {0, 4, 9, 15}, {0, 6, 12, 20}};
    static final int[] WPN_PRICE = {0, 90, 260, 640};
    static final String[] ARM = {"Рубаха", "Кожух", "Кольчуга", "Зерцало"};
    static final int[] ARM_DEF = {0, 4, 9, 15};
    static final int[] ARM_PRICE = {0, 60, 200, 520};

    // ---------- Враги ----------
    /** Особые приёмы врагов. */
    static final int SP_NONE = 0, SP_POISON = 1, SP_SLEEP = 2, SP_ALL = 3, SP_DRAIN = 4, SP_BOSS = 5, SP_STEAL = 6,
        SP_ROOT = 7, SP_BURST = 8;
    static final String[] EN_NAME = {"Волк", "Поганка", "Кикимора", "Вожак", "Нетопырь", "Камнеед",
        "Морок", "Лихо", "Шишига", "Пнище", "Огнёвка", "Большуха"};
    static final int[] EN_HP = {24, 20, 36, 120, 34, 60, 48, 600, 30, 70, 40, 110};
    static final int[] EN_ATK = {12, 11, 15, 20, 21, 26, 23, 34, 14, 17, 22, 19};
    static final int[] EN_DEF = {3, 2, 4, 6, 4, 14, 6, 14, 3, 16, 5, 5};
    static final int[] EN_AGI = {8, 4, 7, 10, 13, 3, 9, 8, 14, 2, 10, 12};
    static final int[] EN_XP = {6, 5, 11, 40, 13, 20, 18, 200, 12, 18, 17, 45};
    static final int[] EN_GOLD = {4, 5, 9, 30, 8, 15, 12, 150, 6, 10, 11, 40};
    /** Добыча: предмет (-1 нет) и шанс в процентах. */
    static final int[] EN_DROP = {IT_HIDE, IT_POTION, IT_HONEY, IT_FANG, IT_FANG, IT_GEM, IT_HONEY, -1,
        IT_HONEY, IT_GEM, IT_GEM, IT_HONEY};
    static final int[] EN_DROPP = {35, 20, 25, 100, 20, 30, 20, 0, 15, 15, 10, 100};
    static final int[] EN_SP = {SP_NONE, SP_POISON, SP_SLEEP, SP_ALL, SP_DRAIN, SP_NONE, SP_SLEEP, SP_BOSS,
        SP_STEAL, SP_ROOT, SP_BURST, SP_STEAL};
    static final int[] EN_SPP = {0, 40, 30, 30, 35, 0, 30, 0, 35, 30, 0, 50};
    /** Рисунок (индекс в Art.EN) и перекраска (0 - родная, 1 - тёмная). */
    static final int[] EN_ART = {0, 1, 2, 0, 3, 4, 5, 6, 7, 8, 9, 7};
    static final int[] EN_TINT = {0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1};
    /** Увеличение рисунка в бою. */
    static final int[] EN_SCALE = {2, 2, 2, 2, 2, 2, 2, 3, 2, 2, 2, 3};
    static final int BOSS = 7, SHISHIGA = 8, PNISCHE = 9, OGNEVKA = 10, BOLSHUHA = 11;
    /** Шишига удирает с монетами на своём 3-м ходу; Пнище в конце раунда отращивает жизнь. */
    static final int FLEE_TURN = 3, REGEN = 6;

    // ---------- Стаи ----------
    /** Лес: первые EARLY стай - пока Мирон один (до Агнии), дальше - все. */
    static final int[][] FOREST = {{0}, {1}, {1, 1}, {0, 1}, {0, 0}, {2}, {2, 1}, {0, 0, 1}, {2, 0},
        {8}, {8, 0}, {9}, {9, 1}, {8, 2}};
    static final int EARLY = 4;
    static final int[][] CAVE = {{4}, {4, 4}, {5}, {6}, {4, 6}, {5, 4}, {6, 6}, {4, 4, 4}, {5, 6},
        {10}, {10, 4}, {10, 6}, {10, 10}};
    /** Особые бои: стая у Волчьего лога, Лихо, гнездо шишиг. */
    static final int[][] FIXED = {{0, 3, 0}, {BOSS}, {11, 8, 8}};

    // ---------- Сложность и новый круг ----------
    static final String[] DIFF_NAME = {"Лёгкий", "Сказ", "Былина"};
    static final String[] DIFF_INFO = {"Враги слабее. Гибель - минус четверть монет.",
        "Как задумано. Гибель - минус половина монет.",
        "Враги крепче и злее. Опыт, монеты +20%."};
    /** Жизнь и атака врагов, награда (опыт и монеты) - в процентах. */
    static final int[] DIFF_HP = {80, 100, 130};
    static final int[] DIFF_ATK = {85, 100, 115};
    static final int[] DIFF_GAIN = {100, 100, 120};
    /** Какая доля монет пропадает при гибели: монеты / LOSS. */
    static final int[] DIFF_LOSS = {4, 2, 2};
    /** Новый круг: за каждый круг (до 3-х) враги +60% жизни, +30% атаки, награда +30%. */
    static final int NGP_HP = 60, NGP_ATK = 30, NGP_GAIN = 30, NGP_MAX = 3;
}
