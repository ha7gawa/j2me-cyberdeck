package games.voxel;

/**
 * Сумка «Тверди» (режим «Поход»): 16 ячеек, первые 8 - панель внизу экрана. В ячейке - id вещи
 * и сколько штук (до 32; инструмент - по одному). Рецепты верстака и скорость слома по
 * инструментам - здесь же. Лучший инструмент из сумки берётся сам (не надо держать в руке).
 */
final class Inv {
    static final int SLOTS = 16, HOTBAR = 8, STACK = 32;

    final byte[] id = new byte[SLOTS];
    final byte[] n = new byte[SLOTS];
    /** Растёт при каждой перемене (панель перерисовывается по нему). */
    int version;

    /**
     * Рецепты: {что, сколько, нужен ли верстак, вещь, штук, вещь, штук, вещь, штук}.
     * Без сетки - просто набор вещей. Свои: доски из бревна, верстак из досок, остальное - у верстака.
     */
    static final int[][] REC = {
        {Blk.PLANKS, 4, 0, Blk.LOG, 1, 0, 0, 0, 0},
        {Blk.BENCH, 1, 0, Blk.PLANKS, 4, 0, 0, 0, 0},
        {Blk.CHOP, 1, 1, Blk.PLANKS, 2, Blk.STONE, 3, 0, 0},
        {Blk.LAMP, 2, 1, Blk.COALI, 1, Blk.SAND, 2, Blk.PLANKS, 1},
        {Blk.BRICK, 4, 1, Blk.DIRT, 2, Blk.SAND, 1, Blk.COALI, 1},
        {Blk.PICK, 1, 1, Blk.CUI, 3, Blk.PLANKS, 2, 0, 0},
        {Blk.FIRE, 1, 1, Blk.GEMI, 1, Blk.LAMP, 2, Blk.CUI, 2},
        {Blk.DRILL, 1, 1, Blk.GEMI, 2, Blk.CUI, 2, Blk.PLANKS, 1},
        {Blk.GLOW, 2, 1, Blk.GEMI, 1, Blk.STONE, 2, 0, 0},
    };

    /**
     * Шагов (по 50 мс) на слом: [инструмент][материал]; 0 - этим не сломать.
     * Инструмент: 0 - руки, 1 - рубило, 2 - кайло, 3 - бур. Материал - Blk.MAT.
     */
    static final int[][] TICKS = {
        // мягкое, дерево, камень, руда, самоцвет
        {12, 36, 80, 0, 0},
        {8, 12, 30, 40, 0},
        {6, 16, 14, 18, 30},
        {3, 5, 6, 8, 10},
    };

    static int max(int item) {
        return Blk.tool(item) ? 1 : STACK;
    }

    int count(int item) {
        int c = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (id[i] == item) {
                c += n[i];
            }
        }
        return c;
    }

    /** Сколько ещё штук влезет. */
    int room(int item) {
        int r = 0, m = max(item);
        for (int i = 0; i < SLOTS; i++) {
            if (id[i] == 0) {
                r += m;
            } else if (id[i] == item) {
                r += m - n[i];
            }
        }
        return r;
    }

    /** Положить k штук: всё или ничего. Сначала в начатые стопки, потом в пустые ячейки. */
    boolean add(int item, int k) {
        if (item <= 0 || room(item) < k) {
            return false;
        }
        int m = max(item);
        for (int i = 0; i < SLOTS && k > 0; i++) {
            if (id[i] == item && n[i] < m) {
                int d = Math.min(k, m - n[i]);
                n[i] += d;
                k -= d;
            }
        }
        for (int i = 0; i < SLOTS && k > 0; i++) {
            if (id[i] == 0) {
                int d = Math.min(k, m);
                id[i] = (byte) item;
                n[i] = (byte) d;
                k -= d;
            }
        }
        version++;
        return true;
    }

    /** Забрать k штук (из последних ячеек раньше - панель пустеет позже). */
    boolean take(int item, int k) {
        if (count(item) < k) {
            return false;
        }
        for (int i = SLOTS - 1; i >= 0 && k > 0; i--) {
            if (id[i] == item) {
                int d = Math.min(k, n[i]);
                n[i] -= d;
                k -= d;
                if (n[i] == 0) {
                    id[i] = 0;
                }
            }
        }
        version++;
        return true;
    }

    /** Забрать одну штуку из ячейки s. */
    void takeSlot(int s) {
        if (id[s] != 0 && --n[s] <= 0) {
            id[s] = 0;
            n[s] = 0;
        }
        version++;
    }

    void swap(int a, int b) {
        byte t = id[a];
        id[a] = id[b];
        id[b] = t;
        t = n[a];
        n[a] = n[b];
        n[b] = t;
        version++;
    }

    /** Выбросить ячейку целиком. */
    void clear(int s) {
        id[s] = 0;
        n[s] = 0;
        version++;
    }

    /** Лучший инструмент в сумке: 0 - руки, 1 - рубило, 2 - кайло, 3 - бур. */
    int tool() {
        int t = 0;
        for (int i = 0; i < SLOTS; i++) {
            int v = id[i];
            if (Blk.tool(v) && v - Blk.CHOP + 1 > t) {
                t = v - Blk.CHOP + 1;
            }
        }
        return t;
    }

    /** Хватает ли вещей на рецепт (верстак и место - отдельно). */
    boolean has(int r) {
        int[] c = REC[r];
        for (int k = 3; k < 9; k += 2) {
            if (c[k] != 0 && count(c[k]) < c[k + 1]) {
                return false;
            }
        }
        return true;
    }

    /** Сделать вещь: 0 - готово, 1 - не хватает вещей, 2 - нужен верстак, 3 - нет места. */
    int craft(int r, boolean bench) {
        int[] c = REC[r];
        if (c[2] != 0 && !bench) {
            return 2;
        }
        if (!has(r)) {
            return 1;
        }
        for (int k = 3; k < 9; k += 2) {
            if (c[k] != 0) {
                take(c[k], c[k + 1]);
            }
        }
        if (!add(c[0], c[1])) {
            for (int k = 3; k < 9; k += 2) {
                if (c[k] != 0) {
                    add(c[k], c[k + 1]);
                }
            }
            return 3;
        }
        return 0;
    }
}
