package games.blocks;

/**
 * Генерация мира по зерну (seed). Одно зерно - всегда один и тот же мир.
 * Порядок: высота поверхности (1D шум трёх масштабов) → слои (дёрн/песок, земля, камень) →
 * пещеры (2D шум: «изолинии» дают ходы, высокие значения - залы) → жилы руд случайным блужданием →
 * глина → деревья → неровное дно из Основы → (версия 2) жаровик у дна и светомох на сводах.
 */
final class Gen {
    /** Средний уровень поверхности (строка). */
    static final int BASE = 22;
    /** Ниже этой строки (y больше) долины засыпаны песком. */
    static final int SAND_LEVEL = 27;

    private Gen() {
    }

    /** Высота поверхности в столбце x: первая строка земли. */
    static int height(int x, int seed) {
        int hh = BASE
                + (Noise.n1(x, 64, seed) - 128) * 9 / 128
                + (Noise.n1(x, 16, seed + 1) - 128) * 4 / 128
                + (Noise.n1(x, 5, seed + 2) - 128) / 128;
        return hh;
    }

    /** Колонна точки появления. */
    static int spawnX(World w) {
        return w.w / 2;
    }

    static World make(int seed) {
        return make(seed, World.W, World.H);
    }

    static World make(int seed, int ww, int wh) {
        return make(seed, ww, wh, true);
    }

    /** deep = false - мир как в версии 1 (без жаровика и светомоха): для проверки совместимости. */
    static World make(int seed, int ww, int wh, boolean deep) {
        World w = new World(ww, wh);
        w.seed = seed;
        byte[] t = w.t;
        int[] surf = w.surf;
        for (int x = 0; x < ww; x++) {
            surf[x] = height(x, seed);
        }
        // слои и пещеры
        for (int x = 0; x < ww; x++) {
            int s = surf[x];
            int dirt = 3 + Noise.n1(x, 8, seed + 3) * 3 / 256;
            boolean sandy = s >= SAND_LEVEL;
            int base = x * wh;
            for (int y = s; y < wh; y++) {
                int d = y - s;
                int b;
                if (d == 0) {
                    b = sandy ? Blocks.SAND : Blocks.GRASS;
                } else if (d < dirt) {
                    b = sandy && d < 2 ? Blocks.SAND : Blocks.DIRT;
                } else {
                    b = Blocks.STONE;
                }
                if (d >= 3 && y < wh - 4 && cave(x, y, d, seed)) {
                    b = Blocks.AIR;
                }
                t[base + y] = (byte) b;
            }
        }
        Rng r = new Rng(seed * 31 + 7);
        // руды: чем ценнее, тем глубже и реже
        veins(w, r, Blocks.COAL, 70, 7, BASE - 2, wh - 6);
        veins(w, r, Blocks.COPPER, 40, 5, BASE + 8, wh - 4);
        veins(w, r, Blocks.IRON, 34, 5, BASE + 14, wh - 3);
        veins(w, r, Blocks.CRYSTAL, 14, 3, wh - 14, wh - 3);
        clay(w, r);
        trees(w, seed);
        // дно: сплошная Основа и рваный край над ней
        for (int x = 0; x < ww; x++) {
            int base = x * wh;
            t[base + wh - 1] = Blocks.BEDROCK;
            int hs = Noise.hash(x, 99, seed);
            if ((hs & 1) != 0) {
                t[base + wh - 2] = Blocks.BEDROCK;
            }
            if ((hs & 6) == 0) {
                t[base + wh - 3] = Blocks.BEDROCK;
            }
        }
        if (deep) {
            deep(w, seed);
        }
        w.recalcSky();
        w.orig = new byte[t.length];
        System.arraycopy(t, 0, w.orig, 0, t.length);
        w.version = 0;
        return w;
    }

    /**
     * Пещера ли в клетке. Ходы: где 2D шум близок к середине (128) - это извилистые
     * линии уровня; с глубиной полоса шире. Залы: где второй шум очень высок (только глубоко).
     */
    static boolean cave(int x, int y, int depth, int seed) {
        int n = Noise.n2(x, y, 28, 14, seed + 10);
        int thr = 8 + (depth < 24 ? depth : 24) / 4;
        if (Math.abs(n - 128) < thr) {
            return true;
        }
        return depth > 10 && Noise.n2(x, y, 30, 12, seed + 11) > 196;
    }

    /** Жилы: случайное блуждание из точки, руда заменяет только камень. */
    static void veins(World w, Rng r, int ore, int count, int size, int ymin, int ymax) {
        for (int i = 0; i < count; i++) {
            int x = r.next(w.w);
            int y = ymin + r.next(ymax - ymin);
            for (int k = 0; k < size; k++) {
                if (x >= 0 && x < w.w && y >= 0 && y < w.h && w.t[x * w.h + y] == Blocks.STONE) {
                    w.t[x * w.h + y] = (byte) ore;
                }
                x += r.next(3) - 1;
                y += r.next(3) - 1;
            }
        }
    }

    /** Гнёзда глины в слое земли и сразу под ним. */
    static void clay(World w, Rng r) {
        for (int i = 0; i < 24; i++) {
            int x = r.next(w.w);
            int y = w.surf[x] + 2 + r.next(5);
            for (int k = 0; k < 6; k++) {
                if (x >= 0 && x < w.w && y < w.h) {
                    int b = w.t[x * w.h + y];
                    if (b == Blocks.DIRT || b == Blocks.STONE) {
                        w.t[x * w.h + y] = Blocks.CLAY;
                    }
                }
                x += r.next(3) - 1;
                y += r.next(2);
            }
        }
    }

    /** Деревья на дёрне: ствол 4..6 и крона-капля; не ближе 4 клеток друг к другу и к точке появления. */
    static void trees(World w, int seed) {
        int sx = spawnX(w);
        int last = -10;
        for (int x = 3; x < w.w - 3; x++) {
            int s = w.surf[x];
            if (w.t[x * w.h + s] != Blocks.GRASS || x - last < 4 || Math.abs(x - sx) <= 2) {
                continue;
            }
            int hs = Noise.hash(x, 7, seed);
            if ((hs & 0xFF) % 100 >= 16) {
                continue;
            }
            last = x;
            int th = 4 + ((hs >>> 8) & 0xFF) % 3;
            int top = s - th;
            for (int y = top; y < s; y++) {
                put(w, x, y, Blocks.LOG);
            }
            for (int dy = -2; dy <= 1; dy++) {
                int rad = dy == -2 ? 1 : 2;
                for (int dx = -rad; dx <= rad; dx++) {
                    if (dy == 1 && (dx == -2 || dx == 2)) {
                        continue;
                    }
                    int y = top + dy;
                    if (y >= 0 && w.t[(x + dx) * w.h + y] == Blocks.AIR) {
                        w.t[(x + dx) * w.h + y] = Blocks.LEAVES;
                    }
                }
            }
        }
    }

    /**
     * Второй проход (появился в версии 2): жаровик в жарком пласте у дна и светомох на сводах
     * пещер. Меняет только камень и воздух под землёй и идёт после всего остального - поэтому
     * мир версии 1 с тем же зерном отличается лишь этими клетками, и старые сохранения
     * (разница с генерацией) ложатся на новый мир без ловушек.
     */
    static void deep(World w, int seed) {
        Rng r = new Rng(seed * 17 + 3);
        int wh = w.h;
        veins(w, r, Blocks.EMBER, 16, 5, wh - Play.HOT_ROWS + 4, wh - 3);
        for (int x = 1; x < w.w - 1; x++) {
            int base = x * wh;
            for (int y = w.surf[x] + 6; y < wh - 4; y++) {
                if (w.t[base + y] == Blocks.AIR && w.t[base + y - 1] == Blocks.STONE
                        && (Noise.hash(x, y, seed + 5) & 15) == 0) {
                    w.t[base + y] = Blocks.MOSS;
                }
            }
        }
    }

    private static void put(World w, int x, int y, int b) {
        if (y >= 0) {
            w.t[x * w.h + y] = (byte) b;
        }
    }
}
