package games.blocks;

/**
 * Рецепты. Строка: {что, сколько, нужна ли печь рядом, вход1, кол1, вход2, кол2, ...}.
 * Печь «рядом» - в квадрате 7x7 клеток вокруг игрока. Снаряжение и маяк открываются заданиями
 * (LOCK - номер задания, после которого рецепт доступен; -1 - открыт сразу).
 */
final class Craft {
    static final int[][] R = {
        {Blocks.PLANKS, 4, 0, Blocks.LOG, 1},
        {Blocks.STICK, 4, 0, Blocks.PLANKS, 2},
        {Blocks.PICK_WOOD, 1, 0, Blocks.PLANKS, 3, Blocks.STICK, 2},
        {Blocks.TORCH, 4, 0, Blocks.COAL_I, 1, Blocks.STICK, 1},
        {Blocks.LADDER, 3, 0, Blocks.STICK, 4},
        {Blocks.FURNACE, 1, 0, Blocks.STONE, 8},
        {Blocks.PICK_STONE, 1, 0, Blocks.STONE, 3, Blocks.STICK, 2},
        {Blocks.GLASS, 1, 1, Blocks.SAND, 1},
        {Blocks.BRICK, 2, 1, Blocks.CLAY, 2},
        {Blocks.COPPER_BAR, 1, 1, Blocks.COPPER, 1, Blocks.COAL_I, 1},
        {Blocks.IRON_BAR, 1, 1, Blocks.IRON, 1, Blocks.COAL_I, 1},
        {Blocks.PICK_IRON, 1, 0, Blocks.IRON_BAR, 3, Blocks.STICK, 2},
        {Blocks.LANTERN, 2, 0, Blocks.COPPER_BAR, 1, Blocks.TORCH, 1, Blocks.GLASS, 1},
        {Blocks.GLOW, 2, 0, Blocks.GEM, 1, Blocks.GLASS, 2},
        {Blocks.DRILL, 1, 1, Blocks.GEM, 2, Blocks.IRON_BAR, 3, Blocks.COPPER_BAR, 2},
        {Blocks.HELMET, 1, 0, Blocks.COPPER_BAR, 2, Blocks.GLASS, 1, Blocks.TORCH, 1},
        {Blocks.ARMOR, 1, 1, Blocks.IRON_BAR, 5},
        {Blocks.CLOAK, 1, 1, Blocks.CLAY, 4, Blocks.COPPER_BAR, 2, Blocks.STICK, 1},
        {Blocks.BEACON, 1, 1, Blocks.EMBER_I, 3, Blocks.GEM, 2, Blocks.GLASS, 4, Blocks.IRON_BAR, 2},
    };
    /** После какого задания открывается рецепт (-1 - сразу). */
    static final byte[] LOCK = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, 4, 5, 7, 8};

    private Craft() {
    }

    /** Хватает ли материалов (без учёта печи). */
    static boolean hasItems(int[] inv, int r) {
        int[] q = R[r];
        for (int i = 3; i < q.length; i += 2) {
            if (inv[q[i]] < q[i + 1]) {
                return false;
            }
        }
        return true;
    }

    /** Открыт ли рецепт заданиями. */
    static boolean open(Play p, int r) {
        return p.quest > LOCK[r];
    }

    static boolean can(Play p, int r) {
        return open(p, r) && !owned(p, r) && hasItems(p.inv, r) && (R[r][2] == 0 || p.nearFurnace());
    }

    /** Снаряжение уже есть - второе не нужно. */
    static boolean owned(Play p, int r) {
        int id = R[r][0];
        return Blocks.gear(id) && p.inv[id] > 0;
    }

    /** Сделать: списать входы, добавить результат. false - нельзя. */
    static boolean make(Play p, int r) {
        if (!can(p, r)) {
            return false;
        }
        int[] q = R[r];
        for (int i = 3; i < q.length; i += 2) {
            p.inv[q[i]] -= q[i + 1];
        }
        p.give(q[0], q[1]);
        return true;
    }
}
