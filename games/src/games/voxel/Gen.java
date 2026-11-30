package games.voxel;

/**
 * Генератор острова по зерну. Только целые числа - тот же мир на ПК и на телефоне.
 *
 * 1. Высоты: крупный шум (в квадрате - острые вершины) + мелкий шум, к краям остров
 *    опускается под воду. 2. Слои: основа, камень с рудой, земля, сверху дёрн / песок у воды /
 *    снег на вершинах / голый камень на скалах. Ниже уровня моря - вода.
 * 3. Пещеры - «черви»: шары радиусом 1-2 вдоль случайной кривой. 4. Деревья на дёрне.
 * 5. (версия 2) Галька на морском дне и гнёздами в камне; старый маяк на самой высокой горе:
 *    кирпичный пол 3x3, столбики по углам (один обломан) и чаша для огня посередине.
 * Версия 1 - первая «Твердь» без гальки и маяка: по ней строятся миры из старых сохранений.
 */
final class Gen {
    static final int SNOW_Y = 15;
    /** Нынешняя версия генератора. */
    static final int VERSION = 2;

    private Gen() {
    }

    static World make(int seed) {
        return make(seed, VERSION);
    }

    static World make(int seed, int gen) {
        World w = new World();
        w.seed = seed;
        w.gen = gen;
        int[] hm = new int[World.W * World.D];
        for (int x = 0; x < World.W; x++) {
            for (int z = 0; z < World.D; z++) {
                hm[x * World.D + z] = height(x, z, seed);
            }
        }
        for (int x = 0; x < World.W; x++) {
            for (int z = 0; z < World.D; z++) {
                layers(w, x, z, hm[x * World.D + z], seed, gen);
            }
        }
        caves(w, hm, seed);
        trees(w, hm, seed);
        if (gen >= 2) {
            ruin(w, hm);
        }
        w.columns();
        w.version = 0;
        // пометки «изменён» после генерации чистые
        for (int i = 0; i < w.mod.length; i++) {
            w.mod[i] = 0;
        }
        return w;
    }

    /** Число твёрдых блоков в столбце (верхний - на y = h - 1). */
    static int height(int x, int z, int seed) {
        int n1 = Noise.n2(x + 64, z + 64, 12, seed);
        int n2 = Noise.n2(x + 64, z + 64, 5, seed ^ 0x5151);
        int m = n1 * n1 / 255;
        int h = 7 + m * 12 / 255 + (n2 - 128) * 2 / 128;
        int dx = 2 * x - (World.W - 1), dz = 2 * z - (World.D - 1);
        int r = Mth.sqrt(dx * dx + dz * dz) / 2;
        if (r > 16) {
            h -= (r - 16) * 2;
        }
        if (h < 2) {
            h = 2;
        }
        if (h > World.H - 6) {
            h = World.H - 6;
        }
        return h;
    }

    private static void layers(World w, int x, int z, int h, int seed, int gen) {
        int o = World.idx(x, 0, z);
        boolean beach = h <= World.SEA + 1;
        boolean rocky = h >= 13 && (Noise.hash(x, z, seed + 3) & 255) < 90;
        for (int y = 0; y < World.H; y++) {
            int v;
            if (y >= h) {
                v = y < World.SEA ? Blk.WATER : Blk.AIR;
            } else if (y == 0) {
                v = Blk.BEDROCK;
            } else if (y == h - 1) {
                v = beach ? Blk.SAND : y >= SNOW_Y ? Blk.SNOW : rocky ? Blk.STONE : Blk.GRASS;
                if (gen >= 2 && h < World.SEA - 1 && Noise.n2(x + 32, z + 32, 6, seed ^ 0x77) > 140) {
                    v = Blk.GRAVEL;   // галька на дне
                }
            } else if (y >= h - 3) {
                v = beach ? Blk.SAND : rocky ? Blk.STONE : Blk.DIRT;
            } else {
                v = ore(x, y, z, seed, gen);
            }
            w.b[o + y] = (byte) v;
        }
    }

    /** Камень или жила: руда гнёздами 2x2x2 (по крупной клетке), внутри гнезда - через раз. */
    static int ore(int x, int y, int z, int seed, int gen) {
        int c = Noise.hash((x >> 1) * 131 + (y >> 1), z >> 1, seed + 7) & 255;
        boolean in = (Noise.hash(x * 7 + y, z, seed + 11) & 3) != 0;
        if (in) {
            if (c < 9) {
                return Blk.COAL;
            }
            if (c < 14 && y < 9) {
                return Blk.COPPER;
            }
            if (c < 17 && y < 5) {
                return Blk.GEM;
            }
            if (gen >= 2 && c >= 20 && c < 26) {
                return Blk.GRAVEL;
            }
        }
        return Blk.STONE;
    }

    private static void caves(World w, int[] hm, int seed) {
        Noise.Rng r = new Noise.Rng(seed ^ 0x6A09E667);
        for (int k = 0; k < 7; k++) {
            int x = (10 + r.next(28)) << 8;
            int z = (10 + r.next(28)) << 8;
            int y = (3 + r.next(6)) << 8;
            int a = r.next(Mth.ANG);
            int len = 30 + r.next(30);
            for (int s = 0; s < len; s++) {
                int rad = r.next(5) == 0 ? 2 : 1;
                carve(w, hm, x >> 8, y >> 8, z >> 8, rad);
                a += r.next(161) - 80;
                x += Mth.sin(a) >> 8;
                z += Mth.cos(a) >> 8;
                y += r.next(161) - 80;
                if (y < 2 << 8) {
                    y = 2 << 8;
                }
                if (y > 14 << 8) {
                    y = 14 << 8;
                }
            }
        }
    }

    private static void carve(World w, int[] hm, int cx, int cy, int cz, int rad) {
        for (int x = cx - rad; x <= cx + rad; x++) {
            for (int z = cz - rad; z <= cz + rad; z++) {
                if (!World.inside(x, z) || hm[x * World.D + z] <= World.SEA + 2) {
                    continue;   // у моря не копать - вода не должна висеть над пустотой
                }
                for (int y = cy - rad; y <= cy + rad; y++) {
                    int d = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                    if (y < 1 || y >= World.H || d > rad * rad + (rad == 1 ? 1 : 0)) {
                        continue;
                    }
                    int i = World.idx(x, y, z);
                    if (w.b[i] != Blk.BEDROCK && w.b[i] != Blk.WATER) {
                        w.b[i] = Blk.AIR;
                    }
                }
            }
        }
    }

    private static void trees(World w, int[] hm, int seed) {
        Noise.Rng r = new Noise.Rng(seed ^ 0x3C6EF372);
        int[] tx = new int[18], tz = new int[18];
        int n = 0;
        for (int k = 0; k < 80 && n < tx.length; k++) {
            int x = 3 + r.next(World.W - 6);
            int z = 3 + r.next(World.D - 6);
            int th = 3 + r.next(2);
            int ground = hm[x * World.D + z] - 1;
            if (w.b[World.idx(x, ground, z)] != Blk.GRASS || ground + th + 2 >= World.H) {
                continue;
            }
            boolean near = false;
            for (int i = 0; i < n; i++) {
                if (Math.abs(tx[i] - x) < 5 && Math.abs(tz[i] - z) < 5) {
                    near = true;
                }
            }
            if (near) {
                continue;
            }
            tx[n] = x;
            tz[n] = z;
            n++;
            w.b[World.idx(x, ground, z)] = Blk.DIRT;
            for (int y = ground + th - 1; y <= ground + th + 2; y++) {
                int rad = y <= ground + th ? 2 : 1;
                for (int dx = -rad; dx <= rad; dx++) {
                    for (int dz = -rad; dz <= rad; dz++) {
                        boolean corner = Math.abs(dx) == rad && Math.abs(dz) == rad;
                        if (corner && (rad == 1 && y == ground + th + 2 || r.next(3) != 0)) {
                            continue;
                        }
                        int i = World.idx(x + dx, y, z + dz);
                        if (w.b[i] == Blk.AIR) {
                            w.b[i] = Blk.LEAVES;
                        }
                    }
                }
            }
            for (int y = ground + 1; y <= ground + th; y++) {
                w.b[World.idx(x, y, z)] = Blk.LOG;
            }
        }
    }

    /**
     * Старый маяк на самой высокой горе (в 8 клетках от края и дальше): пол 3x3 из кирпича на блок
     * выше вершины, под ним до земли камень, над ним пусто; столбики по углам высотой 2 (один - 1);
     * в середине - чаша (не ломается), огонь ставится на неё.
     */
    private static void ruin(World w, int[] hm) {
        int x0 = World.W / 2, z0 = World.D / 2, best = -1;
        for (int x = 8; x < World.W - 8; x++) {
            for (int z = 8; z < World.D - 8; z++) {
                if (hm[x * World.D + z] > best) {
                    best = hm[x * World.D + z];
                    x0 = x;
                    z0 = z;
                }
            }
        }
        int fy = best;   // пол маяка - на блок выше вершины
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = x0 + dx, z = z0 + dz;
                for (int y = 1; y < World.H; y++) {
                    int i = World.idx(x, y, z);
                    if (y < fy) {
                        if (!Blk.solid(w.b[i]) || w.b[i] == Blk.LEAVES || w.b[i] == Blk.LOG) {
                            w.b[i] = Blk.STONE;
                        }
                    } else if (y == fy) {
                        w.b[i] = Blk.BRICK;
                    } else {
                        boolean corner = dx != 0 && dz != 0;
                        int ph = dx < 0 && dz > 0 ? 1 : 2;   // один столбик обломан
                        w.b[i] = (byte) (corner && y <= fy + ph ? Blk.BRICK : Blk.AIR);
                    }
                }
            }
        }
        w.b[World.idx(x0, fy + 1, z0)] = Blk.BOWL;
        w.bx = x0;
        w.by = fy + 1;
        w.bz = z0;
    }

    /** Есть ли ствол рядом (3x3) - не появляться вплотную к дереву. */
    private static boolean treeNear(World w, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (w.get(x + dx, y, z + dz) != Blk.AIR || w.get(x + dx, y + 1, z + dz) != Blk.AIR) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Точка появления: от центра по спирали - первый сухой столбец без дерева; {x, y, z} в блоках. */
    static int[] spawn(World w) {
        int cx = World.W / 2, cz = World.D / 2;
        for (int rad = 0; rad < World.W / 2; rad++) {
            for (int dx = -rad; dx <= rad; dx++) {
                for (int dz = -rad; dz <= rad; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != rad) {
                        continue;
                    }
                    int x = cx + dx, z = cz + dz;
                    int y = w.surface(x, z);
                    int v = w.get(x, y, z);
                    if (y >= World.SEA && (v == Blk.GRASS || v == Blk.SAND || v == Blk.DIRT)
                            && w.get(x, y + 1, z) == Blk.AIR && w.get(x, y + 2, z) == Blk.AIR
                            && w.top[x * World.D + z] == y + 1 && !treeNear(w, x, y + 1, z)) {
                        return new int[] {x, y + 1, z};
                    }
                }
            }
        }
        return new int[] {cx, World.H - 3, cz};
    }
}
