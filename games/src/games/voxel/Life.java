package games.voxel;

/**
 * Живой мир «Тверди» - дёшево, только там, где что-то случилось:
 *  - песок и галька падают, если под ними пусто или вода (клетка за шаг, 20 клеток в секунду);
 *  - вода затекает в открытую клетку рядом с водой: вниз без предела, вбок до 3 клеток,
 *    по клетке раз в 2 шага (видно, как течёт), не больше 48 клеток за один разлив;
 *  - росток через 2-3 минуты вырастает в дерево (если над ним есть место);
 *  - дёрн медленно зарастает голую землю рядом с собой (2 случайных столбца у игрока раз в 8 шагов).
 * Все правки мира идут через Play.change (пометки, высоты, свет) и попадают в сохранение.
 */
final class Life {
    static final int FALLS = 32, WQ = 64, SPROUTS = 24;
    static final int WATER_SIDE = 3, WATER_MAX = 48;
    /** Росток растёт GROW + случайно до GROW шагов. */
    static final int GROW = 2400;

    private final Play p;
    private final World w;
    private final Noise.Rng r;

    /** Падающие блоки: индексы клеток. */
    final int[] fall = new int[FALLS];
    private final int[] tmp = new int[FALLS];
    int nFall;
    /** Очередь воды (кольцо): индекс клетки и пройдено вбок. */
    private final int[] wi = new int[WQ], wd = new int[WQ];
    private int wh, wn, filled;
    /** Ростки: клетка и сколько шагов до роста. */
    final int[] sprout = new int[SPROUTS], grow = new int[SPROUTS];
    int nSprout;
    private int clock;

    Life(Play p) {
        this.p = p;
        this.w = p.w;
        r = new Noise.Rng(w.seed ^ 0x2545F491);
    }

    /** Сколько воды ждёт в очереди (для тестов и «есть ли движение»). */
    int waterQueued() {
        return wn;
    }

    boolean busy() {
        return wn > 0 || nFall > 0;
    }

    /** Клетка изменилась (old -> v): свет, осыпание, вода. */
    void changed(int x, int y, int z, int old, int v) {
        if (Blk.emits(old) || Blk.emits(v) || w.litNear(x, y, z)) {
            w.relight(x, y, z);
        }
        if (!Blk.solid(v)) {
            if (Blk.falls(w.get(x, y + 1, z))) {
                addFall(x, y + 1, z);
            }
            if (v == Blk.AIR) {
                if (w.get(x, y + 1, z) == Blk.WATER) {
                    addWater(x, y, z, 0);
                } else if (w.get(x + 1, y, z) == Blk.WATER || w.get(x - 1, y, z) == Blk.WATER
                        || w.get(x, y, z + 1) == Blk.WATER || w.get(x, y, z - 1) == Blk.WATER) {
                    addWater(x, y, z, 1);
                }
            }
        } else if (Blk.falls(v) && y > 0 && !Blk.solid(w.get(x, y - 1, z))) {
            addFall(x, y, z);
        }
    }

    void addFall(int x, int y, int z) {
        if (!World.inside(x, z) || y <= 0 || y >= World.H) {
            return;
        }
        int i = World.idx(x, y, z);
        for (int k = 0; k < nFall; k++) {
            if (fall[k] == i) {
                return;
            }
        }
        if (nFall < FALLS) {
            fall[nFall++] = i;
        }
    }

    void addWater(int x, int y, int z, int d) {
        if (!World.inside(x, z) || y < 0 || y >= World.H || wn >= WQ) {
            return;
        }
        int k = (wh + wn) % WQ;
        wi[k] = World.idx(x, y, z);
        wd[k] = d;
        wn++;
    }

    void addSprout(int x, int y, int z) {
        if (nSprout < SPROUTS) {
            sprout[nSprout] = World.idx(x, y, z);
            grow[nSprout++] = GROW + r.next(GROW / 2);
        }
    }

    void tick() {
        clock++;
        // 1) падающие блоки: каждый - на клетку вниз (новые, от обвала сверху, - со следующего шага)
        int n = nFall;
        System.arraycopy(fall, 0, tmp, 0, n);
        nFall = 0;
        for (int k = 0; k < n; k++) {
            int i = tmp[k];
            int y = i % World.H, c = i / World.H, x = c / World.D, z = c % World.D;
            int b = w.b[i];
            if (!Blk.falls(b) || y == 0 || Blk.solid(w.b[i - 1])) {
                continue;   // лёг
            }
            if (p.inBody(x, y - 1, z)) {
                p.change(x, y, z, Blk.AIR);   // упал на игрока - рассыпался (в «Походе» - в сумку)
                p.catchFalling(b);
                continue;
            }
            p.change(x, y - 1, z, b);
            p.change(x, y, z, Blk.AIR);
            addFall(x, y - 1, z);
        }
        // 2) вода: клетка раз в 2 шага
        if ((clock & 1) == 0 && wn > 0) {
            int i = wi[wh], d = wd[wh];
            wh = (wh + 1) % WQ;
            wn--;
            int y = i % World.H, c = i / World.H, x = c / World.D, z = c % World.D;
            if (w.b[i] == Blk.AIR && filled < WATER_MAX && !p.inBody(x, y, z)) {
                p.change(x, y, z, Blk.WATER);
                filled++;
                int below = y > 0 ? w.b[i - 1] : Blk.BEDROCK;
                if (below == Blk.AIR) {
                    addWater(x, y - 1, z, d);
                } else if (d < WATER_SIDE) {
                    if (w.get(x + 1, y, z) == Blk.AIR) {
                        addWater(x + 1, y, z, d + 1);
                    }
                    if (w.get(x - 1, y, z) == Blk.AIR) {
                        addWater(x - 1, y, z, d + 1);
                    }
                    if (w.get(x, y, z + 1) == Blk.AIR) {
                        addWater(x, y, z + 1, d + 1);
                    }
                    if (w.get(x, y, z - 1) == Blk.AIR) {
                        addWater(x, y, z - 1, d + 1);
                    }
                }
            } else if (w.b[i] == Blk.AIR && filled < WATER_MAX) {
                addWater(x, y, z, d);   // игрок стоит в клетке - подождать
            }
            if (wn == 0) {
                filled = 0;
            }
        }
        // 3) ростки
        for (int k = 0; k < nSprout; k++) {
            int i = sprout[k];
            if (w.b[i] != Blk.SPROUT) {
                nSprout--;
                sprout[k] = sprout[nSprout];
                grow[k] = grow[nSprout];
                k--;
                continue;
            }
            if (--grow[k] <= 0) {
                if (tree(i)) {
                    nSprout--;
                    sprout[k] = sprout[nSprout];
                    grow[k] = grow[nSprout];
                    k--;
                } else {
                    grow[k] = 200;
                }
            }
        }
        // 4) дёрн зарастает землю у игрока
        if (clock % 8 == 0) {
            int px = p.x >> 8, pz = p.z >> 8;
            for (int k = 0; k < 2; k++) {
                int x = px + r.next(17) - 8, z = pz + r.next(17) - 8;
                if (!World.inside(x, z)) {
                    continue;
                }
                int y = w.top[x * World.D + z] - 1;
                if (y > 0 && w.get(x, y, z) == Blk.DIRT
                        && (grassAt(x + 1, y, z) || grassAt(x - 1, y, z) || grassAt(x, y, z + 1) || grassAt(x, y, z - 1))) {
                    p.change(x, y, z, Blk.GRASS);
                }
            }
        }
    }

    private boolean grassAt(int x, int y, int z) {
        return w.get(x, y, z) == Blk.GRASS || w.get(x, y - 1, z) == Blk.GRASS || w.get(x, y + 1, z) == Blk.GRASS;
    }

    /** Вырастить дерево из ростка в клетке i; false - нет места. */
    private boolean tree(int i) {
        int y = i % World.H, c = i / World.H, x = c / World.D, z = c % World.D;
        int th = 3 + r.next(2);
        if (y + th + 2 >= World.H) {
            return false;
        }
        for (int k = 1; k <= th + 1; k++) {
            if (w.get(x, y + k, z) != Blk.AIR || p.inBody(x, y + k, z)) {
                return false;
            }
        }
        if (w.get(x, y - 1, z) == Blk.GRASS) {
            p.change(x, y - 1, z, Blk.DIRT);
        }
        int g = y - 1;
        for (int yy = g + th - 1; yy <= g + th + 2; yy++) {
            int rad = yy <= g + th ? 2 : 1;
            for (int dx = -rad; dx <= rad; dx++) {
                for (int dz = -rad; dz <= rad; dz++) {
                    boolean corner = (dx == rad || dx == -rad) && (dz == rad || dz == -rad);
                    if (corner && (rad == 1 && yy == g + th + 2 || r.next(3) != 0)) {
                        continue;
                    }
                    if (w.get(x + dx, yy, z + dz) == Blk.AIR && !p.inBody(x + dx, yy, z + dz)) {
                        p.change(x + dx, yy, z + dz, Blk.LEAVES);
                    }
                }
            }
        }
        for (int yy = y; yy <= g + th; yy++) {
            p.change(x, yy, z, Blk.LOG);
        }
        return true;
    }

    /** Найти ростки в мире (после загрузки); таймеры - из сохранения, если совпали клетки. */
    void scanSprouts(int[] savedCell, int[] savedGrow, int savedN) {
        nSprout = 0;
        for (int i = 0; i < World.CELLS && nSprout < SPROUTS; i++) {
            if (w.b[i] == Blk.SPROUT) {
                int g = GROW;
                for (int k = 0; k < savedN; k++) {
                    if (savedCell[k] == i) {
                        g = savedGrow[k];
                    }
                }
                sprout[nSprout] = i;
                grow[nSprout++] = g;
            }
        }
    }
}
