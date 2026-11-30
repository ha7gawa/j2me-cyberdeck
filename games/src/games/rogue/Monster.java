package games.rogue;

/**
 * Чудище: тип (индекс в таблицах ниже), место, здоровье и состояние ИИ.
 * Существа - из славянских поверий (общественное достояние), характеристики и повадки свои.
 */
final class Monster {
    /** Особенности поведения (битовые флаги). */
    static final int FAST = 1, SLOW = 2, FLEE = 4, RANGED = 8, THIEF = 16, DRAIN = 32, POISON = 64,
        REGEN = 128, BOSS = 256,
        /** Кричит, завидев героя: будит и созывает всех в 12 клетках. */
        ALARM = 512,
        /** Раненое делится надвое. */
        SPLIT = 1024,
        /** Прячется: не видно, пока герой не рядом; первый удар из засады двойной. */
        AMBUSH = 2048,
        /** Не ходит (идол). */
        STILL = 4096,
        /** Проходит сквозь стены. */
        PHASE = 8192,
        /** Удар отнимает наибольшее здоровье. */
        WITHER = 16384,
        /** Не боится жара. */
        FIRE = 32768;

    static final String[] NAME = {
        "Крыса", "Анчутка", "Кикимора", "Болотник", "Домовой", "Леший", "Полудница",
        "Упырь", "Водяной", "Огненный змей", "Волколак", "Лихо", "Моровая дева", "Кощей",
        "Шиш", "Игоша", "Бука", "Истукан", "Мара",
    };
    /** Винительный падеж: «Вы бьёте ...». */
    static final String[] ACC = {
        "крысу", "анчутку", "кикимору", "болотника", "домового", "лешего", "полудницу",
        "упыря", "водяного", "огненного змея", "волколака", "лихо", "моровую деву", "Кощея",
        "шиша", "игошу", "буку", "истукана", "мару",
    };
    /** Чем стреляет (для RANGED). */
    static final String[] SHOT = {
        null, null, null, null, "швыряет камень", null, null,
        null, null, "пышет огнём", null, null, "дышит мором", "мечет чары",
        null, null, null, "мечет каменный шип", null,
    };
    //                    крыс анч кик бол дом лес пол упы вод зме вол лих мор кощ шиш иго бук ист мар
    static final int[] HP =   {4,  6,  8, 12, 10, 18, 14, 22, 26, 22, 30, 45, 30, 120, 7, 12, 18, 24, 24};
    static final int[] ATT =  {0,  1,  1,  1,  2,  3,  4,  4,  4,  5,  6,  6,  6,  9,  1,  3,  4,  5,  6};
    static final int[] DMIN = {1,  1,  1,  2,  1,  2,  2,  3,  3,  3,  4,  5,  3,  6,  1,  2,  2,  2,  3};
    static final int[] DMAX = {3,  2,  4,  4,  4,  6,  6,  7,  8,  8,  9, 12,  8, 12,  2,  4,  6,  5,  8};
    static final int[] DEF =  {0,  1,  1,  1,  2,  2,  2,  3,  4,  3,  4,  4,  4,  6,  1,  1,  2,  5,  3};
    static final int[] XP =   {1,  3,  4,  6,  6, 10, 12, 16, 18, 22, 28, 40, 35, 200, 5,  4, 14, 18, 26};
    static final int[] MIND = {1,  1,  1,  2,  2,  3,  4,  5,  5,  6,  7,  8,  8, 99,  2,  3,  4,  5,  6};
    static final int[] MAXD = {3,  4,  5,  6,  6,  7,  8,  9, 10, 10, 10, 10, 10,  0,  7,  7,  9, 10, 10};
    static final int[] FL = {
        0, FAST | FLEE, THIEF, SLOW | POISON, RANGED, REGEN, FAST,
        DRAIN, REGEN, RANGED | FIRE, FAST, SLOW, POISON, REGEN | RANGED | BOSS | FIRE,
        FAST | ALARM, SPLIT, AMBUSH, STILL | RANGED, PHASE | SLOW | WITHER,
    };
    static final int TYPES = 19, KOSCHEI = 13, SHISH = 14, IGOSHA = 15, BUKA = 16, IDOL = 17, MARA = 18;

    int type, x, y, hp, maxHp;
    /** Ходов страха (бежит), украденное золото, направление блуждания. */
    int fear, stolen, dx, dy;
    /**
     * hunt - ходов погони по зову шиша (идёт к герою издалека); cool - ходов до следующего крика;
     * lives - сколько раз ещё встанет (Кощей без иглы).
     */
    int hunt, cool, lives;
    boolean asleep, hidden;

    Monster(int type, int x, int y) {
        this.type = type;
        this.x = x;
        this.y = y;
        hp = maxHp = HP[type];
        hidden = (FL[type] & AMBUSH) != 0;
        lives = type == KOSCHEI ? 1 : 0;
    }

    boolean has(int f) {
        return (FL[type] & f) != 0;
    }
}
