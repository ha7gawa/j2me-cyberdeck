package games.voxel;

/**
 * Мир «Тверди»: остров 48x48 столбцов по 24 блока, один byte[] (55 296 байт).
 * Индекс клетки: (x * D + z) * H + y - блоки одного столбца лежат подряд (рисовальщик
 * идёт по столбцам). Вокруг острова - бесконечное мелкое море (столбец OCEAN).
 *
 * Для рисования по каждому столбцу хранятся две высоты:
 * top - над ней только воздух; floor - от дна до неё сплошь твёрдые блоки (без пещер и воды).
 * Изменённые клетки помечены битами mod - сохраняется только разница с генерацией.
 *
 * Свет ламп - 2 бита на клетку (lit, 13 824 байта): 3 - рядом с лампой, 2, 1 - дальше, 0 - темно.
 * Свет идёт от лампы по пустым клеткам (и воде) на 3 шага, сквозь стены не проходит.
 * Грань освещается по клетке перед ней. Пересчёт - только кусок 9x9x9 вокруг правки.
 */
final class World {
    static final int W = 48, D = 48, H = 24, SEA = 7;
    static final int CELLS = W * D * H;
    /** Радиус света лампы (шагов по клеткам). */
    static final int LR = 3;

    /** Столбец моря за краем острова: песок 2 блока, вода до уровня моря. */
    static final byte[] OCEAN = new byte[H];

    static {
        for (int y = 0; y < SEA; y++) {
            OCEAN[y] = (byte) (y < 2 ? Blk.SAND : Blk.WATER);
        }
    }

    final byte[] b = new byte[CELLS];
    final byte[] mod = new byte[(CELLS + 7) >> 3];
    final byte[] top = new byte[W * D];
    final byte[] floor = new byte[W * D];
    final byte[] lit = new byte[CELLS >> 2];
    int seed;
    /** Версия генератора (1 - первая «Твердь» без гальки и маяка, 2 - нынешняя). */
    int gen = Gen.VERSION;
    /** Чаша старого маяка (клетка чаши; bx < 0 - нет). */
    int bx = -1, by, bz;
    /** Самый высокий непустой блок + 1 по всему миру (выше - только небо). */
    int maxH;
    /** Счётчик изменений (для тестов и перерисовки). */
    int version;

    /** Очередь заливки света: индекс клетки и уровень. */
    private static final int[] QI = new int[96], QV = new int[96];

    static int idx(int x, int y, int z) {
        return (x * D + z) * H + y;
    }

    static boolean inside(int x, int z) {
        return x >= 0 && z >= 0 && x < W && z < D;
    }

    /** Блок в любой точке: за краем - море, ниже дна - основа, выше неба - воздух. */
    int get(int x, int y, int z) {
        if (y < 0) {
            return Blk.BEDROCK;
        }
        if (y >= H) {
            return Blk.AIR;
        }
        if (!inside(x, z)) {
            return OCEAN[y];
        }
        return b[(x * D + z) * H + y];
    }

    /** Поставить блок (с пометкой «изменён» и пересчётом высот столбца). */
    void set(int x, int y, int z, int v) {
        if (!inside(x, z) || y < 0 || y >= H) {
            return;
        }
        int i = (x * D + z) * H + y;
        b[i] = (byte) v;
        mod[i >> 3] |= (byte) (1 << (i & 7));
        column(x, z);
        if (v != Blk.AIR && y + 1 > maxH) {
            maxH = y + 1;
        }
        version++;
    }

    boolean modified(int i) {
        return (mod[i >> 3] & (1 << (i & 7))) != 0;
    }

    /** Пересчитать top и floor столбца. */
    void column(int x, int z) {
        int o = (x * D + z) * H;
        int t = H;
        while (t > 0 && b[o + t - 1] == Blk.AIR) {
            t--;
        }
        int f = 0;
        while (f < H && Blk.solid(b[o + f])) {
            f++;
        }
        top[x * D + z] = (byte) t;
        floor[x * D + z] = (byte) f;
    }

    /** Пересчитать высоты всех столбцов (после генерации или загрузки). */
    void columns() {
        maxH = SEA;
        for (int x = 0; x < W; x++) {
            for (int z = 0; z < D; z++) {
                column(x, z);
                int t = top[x * D + z];
                if (t > maxH) {
                    maxH = t;
                }
            }
        }
    }

    /** Самый высокий твёрдый блок столбца (-1 - нет). */
    int surface(int x, int z) {
        for (int y = H - 1; y >= 0; y--) {
            if (Blk.solid(get(x, y, z))) {
                return y;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ свет ламп

    /** Свет клетки 0..3 (за краем - 0). */
    int light(int x, int y, int z) {
        if (!inside(x, z) || y < 0 || y >= H) {
            return 0;
        }
        int i = (x * D + z) * H + y;
        return (lit[i >> 2] >> ((i & 3) << 1)) & 3;
    }

    private void putLight(int i, int v) {
        int s = (i & 3) << 1;
        lit[i >> 2] = (byte) ((lit[i >> 2] & ~(3 << s)) | (v << s));
    }

    /** Есть ли свет в клетке или у соседей - тогда правка клетки меняет свет. */
    boolean litNear(int x, int y, int z) {
        return light(x, y, z) + light(x + 1, y, z) + light(x - 1, y, z) + light(x, y + 1, z) + light(x, y - 1, z)
                + light(x, y, z + 1) + light(x, y, z - 1) > 0;
    }

    /** Весь свет заново (после загрузки): стереть и залить от каждой лампы. */
    void relightAll() {
        for (int i = 0; i < lit.length; i++) {
            lit[i] = 0;
        }
        for (int i = 0; i < CELLS; i++) {
            if (Blk.emits(b[i])) {
                int y = i % H, c = i / H;
                flood(c / D, y, c % D, true);
            }
        }
    }

    /** Свет вокруг правки: стереть куб радиусом 4 и залить от ламп в радиусе 7. */
    void relight(int x, int y, int z) {
        int r = LR + 1;
        for (int xx = x - r; xx <= x + r; xx++) {
            for (int zz = z - r; zz <= z + r; zz++) {
                if (!inside(xx, zz)) {
                    continue;
                }
                for (int yy = y - r; yy <= y + r; yy++) {
                    if (yy >= 0 && yy < H) {
                        putLight((xx * D + zz) * H + yy, 0);
                    }
                }
            }
        }
        r += LR;
        int y0 = y - r < 0 ? 0 : y - r, y1 = y + r >= H ? H - 1 : y + r;
        for (int xx = x - r; xx <= x + r; xx++) {
            for (int zz = z - r; zz <= z + r; zz++) {
                if (!inside(xx, zz)) {
                    continue;
                }
                int o = (xx * D + zz) * H;
                for (int yy = y0; yy <= y1; yy++) {
                    if (Blk.emits(b[o + yy])) {
                        flood(xx, yy, zz, false);
                    }
                }
            }
        }
    }

    /**
     * Залить свет от лампы в (x, y, z): соседям 3, дальше 2 и 1; только через пустое и воду; в клетке -
     * наибольший свет из всех ламп. prune - не идти дальше клетки, где уже не меньше (верно, когда все
     * заливки идут с нуля - relightAll); при пересчёте куска клетки вне куска хранят старый свет, поэтому
     * там без отсечения, а повторы внутри одной заливки отсекаются по её же очереди.
     */
    void flood(int x, int y, int z, boolean prune) {
        int qh = 0, qt = 0;
        QI[qt] = idx(x, y, z);
        QV[qt++] = LR + 1;
        while (qh < qt) {
            int i = QI[qh], v = QV[qh++] - 1;
            if (v <= 0) {
                continue;
            }
            int cy = i % H, c = i / H, cx = c / D, cz = c % D;
            for (int k = 0; k < 6; k++) {
                int nx = cx, ny = cy, nz = cz;
                switch (k) {
                    case 0: nx++; break;
                    case 1: nx--; break;
                    case 2: ny++; break;
                    case 3: ny--; break;
                    case 4: nz++; break;
                    default: nz--;
                }
                if (ny < 0 || ny >= H || !inside(nx, nz)) {
                    continue;
                }
                int j = (nx * D + nz) * H + ny;
                if (Blk.solid(b[j])) {
                    continue;
                }
                int old = (lit[j >> 2] >> ((j & 3) << 1)) & 3;
                if (prune && old >= v) {
                    continue;
                }
                if (!prune) {
                    boolean seen = false;
                    for (int q = 0; q < qt && !seen; q++) {
                        seen = QI[q] == j;
                    }
                    if (seen) {
                        continue;
                    }
                }
                if (old < v) {
                    putLight(j, v);
                }
                if (v > 1 && qt < QI.length) {
                    QI[qt] = j;
                    QV[qt++] = v;
                }
            }
        }
    }
}
