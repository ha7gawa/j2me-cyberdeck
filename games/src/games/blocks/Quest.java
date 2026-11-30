package games.blocks;

/**
 * Задания: цепочка целей от первого ствола до маяка. Активно одно задание (Play.quest);
 * выполненное даёт награду - вещи или открытый рецепт снаряжения (Craft.LOCK). Последнее -
 * зажечь маяк под открытым небом: это победа (игра идёт дальше).
 */
final class Quest {
    /** Типы: иметь предмет, поставить блоки, спуститься на глубину, прогнать врагов, зажечь маяк. */
    static final int HAVE = 0, PLACE = 1, DEPTH = 2, KILL = 3, LIGHT = 4;

    /** {тип, предмет (или 0), сколько, награда-предмет (0 - рецепт), сколько}. */
    static final int[][] Q = {
        {HAVE, Blocks.LOG, 3, Blocks.STICK, 4},
        {HAVE, Blocks.PICK_WOOD, 1, Blocks.TORCH, 4},
        {PLACE, Blocks.TORCH, 5, Blocks.LADDER, 6},
        {PLACE, Blocks.FURNACE, 1, Blocks.COAL_I, 3},
        {DEPTH, 0, 20, 0, 0},
        {HAVE, Blocks.IRON_BAR, 4, 0, 0},
        {KILL, 0, 3, Blocks.LANTERN, 2},
        {HAVE, Blocks.GEM, 2, 0, 0},
        {HAVE, Blocks.EMBER_I, 3, 0, 0},
        {LIGHT, Blocks.BEACON, 1, 0, 0},
    };
    static final int QN = 10;

    static final String[] TEXT = {
        "Добудь 3 ствола",
        "Сделай кирку",
        "Поставь 5 факелов",
        "Поставь печь",
        "Глубина 20 клеток",
        "Выплавь 4 железа",
        "Прогони 3 врагов",
        "Добудь 2 самоцвета",
        "Добудь 3 жар-камня",
        "Зажги маяк наверху",
    };
    /** Что даёт задание (строки готовы заранее - в кадре не собираются). */
    static final String[] PRIZE = {
        "+4 Палка",
        "+4 Факел",
        "+6 Лестница",
        "+3 Уголь",
        "Открыт рецепт: каска",
        "Открыт рецепт: нагрудник",
        "+2 Фонарь",
        "Открыт рецепт: плащ",
        "Открыт рецепт: маяк",
        "Победа!",
    };

    private Quest() {
    }

    /** Сколько сделано по заданию q (не больше нужного). */
    static int progress(Play p, int q) {
        int[] d = Q[q];
        int v;
        switch (d[0]) {
            case HAVE: v = p.inv[d[1]]; break;
            case DEPTH: v = p.maxDepth; break;
            case LIGHT: v = p.beaconX >= 0 ? 1 : 0; break;
            default: v = p.qProg;
        }
        return v > d[2] ? d[2] : v;
    }

    static boolean done(Play p, int q) {
        return progress(p, q) >= Q[q][2];
    }

    /** Проверить текущее задание; выполнено - награда, следующее. true - что-то выполнено. */
    static boolean check(Play p) {
        if (p.quest >= QN || !done(p, p.quest)) {
            return false;
        }
        complete(p);
        return true;
    }

    static void complete(Play p) {
        int q = p.quest;
        int[] d = Q[q];
        if (d[3] != 0) {
            p.give(d[3], d[4]);
        }
        p.quest = q + 1;
        p.qProg = 0;
        p.say(PRIZE[q]);
        p.questFlash = 40;
        if (d[0] == LIGHT) {
            p.won = true;
        }
    }

    /** Событие для заданий «поставь» и «прогони». */
    static void event(Play p, int type, int id) {
        if (p.quest < QN && Q[p.quest][0] == type && (type != PLACE || Q[p.quest][1] == id)) {
            p.qProg++;
        }
    }

    /**
     * Старое сохранение (версия 1, без заданий): пройти то, что уже сделано. Четыре первых
     * задания засчитываются, если у игрока каменная кирка или лучше - он явно прошёл начало.
     */
    static void migrate(Play p) {
        while (p.quest < QN) {
            if (done(p, p.quest) || (p.quest <= 3 && p.tier() >= 2)) {
                complete(p);
            } else {
                break;
            }
        }
    }
}
