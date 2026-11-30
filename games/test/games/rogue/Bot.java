package games.rogue;

/**
 * Простой бот для проверки баланса без экрана: надевает лучшее, пьёт лечение, бьёт соседних
 * врагов, собирает вещи, исследует уровень (ближайшая граница известного) и спускается.
 */
final class Bot {
    final World w;
    private final int[] prev = new int[Level.N];
    private final int[] q = new int[Level.N];
    int levelTurns, lastDepth;

    Bot(World w) {
        this.w = w;
    }

    /** Один ход (или попытка). false - поход окончен. */
    boolean step() {
        if (w.dead || w.won) {
            return false;
        }
        if (w.depth != lastDepth) {
            lastDepth = w.depth;
            levelTurns = 0;
        }
        levelTurns++;
        Level L = w.lv;
        if (equip()) {
            return true;
        }
        boolean danger = w.monsterInView();
        if (w.hp * 100 < w.maxHp * 40 && drink()) {
            return true;
        }
        // сосед-враг: бить
        for (int k = 0; k < 8; k++) {
            Monster m = L.monAt(w.hx + Level.DX[k], w.hy + Level.DY[k]);
            if (m != null && L.canStep(w.hx, w.hy, Level.DX[k], Level.DY[k])) {
                w.move(Level.DX[k], Level.DY[k]);
                return true;
            }
        }
        if (!danger && (w.hp * 100 < w.maxHp * 60 || w.poison > 0)) {
            if (w.rest() > 0) {
                return true;
            }
        }
        if (!danger && readUnknown()) {
            return true;
        }
        Item here = L.itemAt(w.hx, w.hy);
        if (here != null && canTake(here)) {
            if (w.pickupOrWait()) {
                return true;
            }
        }
        int d = -1;
        if (danger) {
            d = path(1);
        }
        if (d < 0) {
            d = path(2);
        }
        if (d < 0 && levelTurns < 1500) {
            d = path(3);
        }
        if (d < 0) {
            if (L.at(w.hx, w.hy) == Level.STAIRS) {
                w.descend();
                return true;
            }
            d = path(4);
        }
        if (d < 0 || !w.move(Level.DX[d], Level.DY[d])) {
            if (!w.pickupOrWait()) {
                w.endTurn(); // сумка полна - просто ждать
            }
        }
        return true;
    }

    private boolean canTake(Item it) {
        if (it.kind == Item.WEAPON) {
            return (w.weapon == null || val(it) > val(w.weapon)) && w.inv.size() < World.MAX_INV;
        }
        if (it.kind == Item.ARMOR) {
            return (w.armor == null || val(it) > val(w.armor)) && w.inv.size() < World.MAX_INV;
        }
        if (it.kind == Item.GOLD || it.kind == Item.FLOWER || w.inv.size() < World.MAX_INV) {
            return true;
        }
        for (int i = 0; i < w.inv.size(); i++) {
            if (((Item) w.inv.elementAt(i)).stacks(it)) {
                return true;
            }
        }
        return false;
    }

    private boolean equip() {
        for (int i = 0; i < w.inv.size(); i++) {
            Item it = (Item) w.inv.elementAt(i);
            if (it.kind == Item.WEAPON && it != w.weapon
                    && (w.weapon == null || val(it) > val(w.weapon))) {
                return w.use(it);
            }
            if (it.kind == Item.ARMOR && it != w.armor
                    && (w.armor == null || val(it) > val(w.armor))) {
                return w.use(it);
            }
        }
        // лишнее оружие и доспехи бросаем, чтобы освободить сумку
        if (w.inv.size() >= World.MAX_INV - 3) {
            for (int i = 0; i < w.inv.size(); i++) {
                Item it = (Item) w.inv.elementAt(i);
                if ((it.kind == Item.WEAPON || it.kind == Item.ARMOR) && it != w.weapon && it != w.armor) {
                    return w.drop(it);
                }
            }
        }
        return false;
    }

    static int val(Item it) {
        return it.kind == Item.WEAPON ? Item.WMIN[it.sub] + Item.WMAX[it.sub] + 2 * it.plus
            : Item.AVAL[it.sub] + it.plus;
    }

    private boolean drink() {
        Item unknown = null;
        for (int i = 0; i < w.inv.size(); i++) {
            Item it = (Item) w.inv.elementAt(i);
            if (it.kind == Item.POTION && w.known(it) && (it.sub == 0 || it.sub == 2)) {
                return w.use(it);
            }
            if (it.kind == Item.POTION && !w.known(it)) {
                unknown = it;
            }
        }
        return unknown != null && w.use(unknown);
    }

    private boolean readUnknown() {
        for (int i = 0; i < w.inv.size(); i++) {
            Item it = (Item) w.inv.elementAt(i);
            if (it.kind == Item.SCROLL && (!w.known(it) || it.sub == 4 || it.sub == 6)) {
                return w.use(it);
            }
            if (it.kind == Item.POTION && w.known(it) && (it.sub == 1 || it.sub == 2)) {
                return w.use(it);
            }
        }
        return false;
    }

    /**
     * Поиск в ширину от героя по известным проходимым клеткам до цели:
     * 1 - видимый враг, 2 - видимая вещь, 3 - граница неизведанного, 4 - лестница.
     * Возвращает направление первого шага или -1.
     */
    private int path(int goal) {
        Level L = w.lv;
        for (int i = 0; i < Level.N; i++) {
            prev[i] = -2;
        }
        int s = w.hy * Level.W + w.hx;
        int head = 0, tail = 0;
        prev[s] = -1;
        q[tail++] = s;
        while (head < tail) {
            int p = q[head++];
            int px = p % Level.W, py = p / Level.W;
            if (p != s && isGoal(goal, px, py)) {
                int c = p;
                while (prev[c] != s) {
                    c = prev[c];
                }
                int dx = c % Level.W - w.hx, dy = c / Level.W - w.hy;
                for (int k = 0; k < 8; k++) {
                    if (Level.DX[k] == dx && Level.DY[k] == dy) {
                        return k;
                    }
                }
                return -1;
            }
            for (int k = 0; k < 8; k++) {
                int nx = px + Level.DX[k], ny = py + Level.DY[k];
                if (!L.inside(nx, ny) || L.seen[ny * Level.W + nx] == 0 || !L.mwalk(nx, ny)
                        || !L.canStep(px, py, Level.DX[k], Level.DY[k])) {
                    continue;
                }
                int np = ny * Level.W + nx;
                if (prev[np] != -2) {
                    continue;
                }
                // невидимых чудищ бот не знает (наткнётся - ударит); видимые - преграда, кроме цели
                Monster m = L.isVis(nx, ny) ? L.monAt(nx, ny) : null;
                if (m != null && m.hidden) {
                    m = null; // засаду бот не видит
                }
                if (m != null && goal != 1 && !(goal == 2 && isGoal(2, nx, ny))) {
                    continue;
                }
                prev[np] = p;
                q[tail++] = np;
            }
        }
        return -1;
    }

    private boolean isGoal(int goal, int x, int y) {
        Level L = w.lv;
        switch (goal) {
            case 1:
                return L.isVis(x, y) && L.monAt(x, y) != null;
            case 2: {
                Item it = L.itemAt(x, y);
                return it != null && L.isVis(x, y) && canTake(it);
            }
            case 3:
                for (int k = 0; k < 8; k++) {
                    int nx = x + Level.DX[k], ny = y + Level.DY[k];
                    if (L.inside(nx, ny) && L.seen[ny * Level.W + nx] == 0) {
                        return true;
                    }
                }
                return false;
            default:
                return L.at(x, y) == Level.STAIRS;
        }
    }

    /** Играть до конца или до предела ходов; вернуть достигнутую глубину. */
    int run(int maxSteps) {
        for (int i = 0; i < maxSteps && step(); i++) {
            // ход за ходом
        }
        return w.depth;
    }
}
