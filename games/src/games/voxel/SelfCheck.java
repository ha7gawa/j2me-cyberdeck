package games.voxel;

import games.Crc;

/**
 * Самопроверка «Тверди» (вызывается из games.GameSelfTests): тот же остров, те же правки и те же
 * кадры, что на ПК, - иначе где-то расходится целочисленная арифметика. И скорость кадра.
 * quest() - весь «Поход» по сценарию (слом по шагам, сумка, верстак, инструменты, задания,
 * огонь в чаше маяка); life() - живой мир (песок, вода, росток, лампы ночью, сумрак в кадре).
 */
public final class SelfCheck {
    static final int SEED = 3109;

    private SelfCheck() {
    }

    /** Отпечаток острова по зерну 3109: все 55 296 клеток. */
    public static String fingerprint() {
        return Crc.of(Gen.make(SEED).b);
    }

    /**
     * Лучом прицела (песочница): взгляд вниз - сломать 3 блока подряд (шахта перед собой), потом
     * развернуться и веером поставить 4 блока из панели на землю. Ответ: куда смотрит прицел в конце,
     * отпечаток мира и отпечаток сохранения. '-' / '+' - не сломалось / не поставилось.
     */
    public static String edit() {
        Play p = new Play(Gen.make(SEED));
        p.yaw = 100;
        p.look = Play.LOOK_MAX;
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < 3; i++) {
            p.aim();
            if (!p.breakBlock()) {
                sb.append('-');
            }
            for (int k = 0; k < 4; k++) {
                p.tick(0);
            }
        }
        p.look = 20;
        for (int i = 0; i < 4; i++) {
            p.sel = i;
            p.yaw = 804 + i * 64;
            p.aim();
            if (!p.placeBlock()) {
                sb.append('+');
            }
        }
        p.aim();
        sb.append(p.hx).append(',').append(p.hy).append(',').append(p.hz).append(' ');
        sb.append(Crc.of(p.w.b)).append(' ').append(Crc.of(Codec.encode(p)));
        return sb.toString();
    }

    /** Камеры для отпечатков и скорости: место появления, взгляд вниз, вид с высоты, под водой. */
    static Play camera(World w, int k) {
        Play p = new Play(w);
        switch (k) {
            case 0:
                p.yaw = 160;
                p.look = 4;
                break;
            case 1:
                p.yaw = 600;
                p.look = Play.LOOK_MAX;
                break;
            case 2:
                p.x = 6 << 8;
                p.z = 6 << 8;
                p.y = 17 << 8;
                p.yaw = 128;
                p.look = 10;
                break;
            default: {
                // под водой: первый с края столбец, где дно на 3 блока ниже моря, взгляд к берегу
                int x = 1;
                while (x < World.W / 2 && w.surface(x + 1, World.D / 2) <= World.SEA - 4) {
                    x++;
                }
                p.x = (x << 8) + 128;
                p.z = (World.D / 2 << 8) + 128;
                p.y = (w.surface(x, World.D / 2) + 1) << 8;
                p.yaw = 256;
                p.look = 0;
                break;
            }
        }
        p.senses();
        p.aim();
        return p;
    }

    /** Отпечатки четырёх кадров 3D (только целые числа - на телефоне должны совпасть). */
    public static String render() {
        World w = Gen.make(SEED);
        Render r = new Render();
        StringBuffer sb = new StringBuffer();
        for (int k = 0; k < 4; k++) {
            r.render3d(camera(w, k));
            if (k > 0) {
                sb.append(' ');
            }
            sb.append(r.crc());
        }
        return sb.toString();
    }

    // ================================================================ «Поход» по сценарию

    /** Ближайшая к (x, z) клетка блока b (в столбце - верхняя ниже yMax) вдали от края и воды; {x, y, z} или null. */
    static int[] find(World w, int b, int x, int z, int yMax) {
        int[] best = null;
        int bd = Integer.MAX_VALUE;
        for (int cx = 3; cx < World.W - 3; cx++) {
            for (int cz = 3; cz < World.D - 3; cz++) {
                int d = (cx - x) * (cx - x) + (cz - z) * (cz - z);
                if (d >= bd) {
                    continue;
                }
                for (int y = Math.min(yMax, World.H - 2) - 1; y >= 2; y--) {
                    if (w.get(cx, y, cz) == b && !wet(w, cx, y, cz)) {
                        bd = d;
                        best = new int[] {cx, y, cz};
                        break;
                    }
                }
            }
        }
        return best;
    }

    private static boolean wet(World w, int x, int y, int z) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    if (w.get(x + dx, y + dy, z + dz) == Blk.WATER) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Встать рядом с клеткой (tx, ty, tz) так, чтобы она была на уровне глаз, и навести прицел на неё:
     * место для тела расчищается, под ногами - камень, если пусто (сценарий «копает проход»).
     * true - прицел на блоке.
     */
    static boolean reach(Play p, int tx, int ty, int tz) {
        int[][] dirs = {{-1, 0, 256}, {1, 0, 768}, {0, -1, 0}, {0, 1, 512}};
        int fy = ty - 1;
        for (int k = 0; k < 4; k++) {
            int sx = tx + dirs[k][0], sz = tz + dirs[k][1];
            if (!World.inside(sx, sz) || fy < 1) {
                continue;
            }
            boolean keep = false;
            for (int y = fy - 1; y < fy + 2; y++) {
                int v = p.w.get(sx, y, sz);
                keep |= v == Blk.BOWL || v == Blk.BENCH || v == Blk.FIRE || v == Blk.LAMP;
            }
            if (keep) {
                continue;
            }
            for (int y = fy; y < fy + 2; y++) {
                if (p.w.get(sx, y, sz) != Blk.AIR) {
                    p.change(sx, y, sz, Blk.AIR);
                }
            }
            if (!Blk.solid(p.w.get(sx, fy - 1, sz))) {
                p.change(sx, fy - 1, sz, Blk.STONE);
            }
            p.x = (sx << 8) + 128;
            p.y = fy << 8;
            p.z = (sz << 8) + 128;
            p.vy = 0;
            p.yaw = dirs[k][2];
            p.look = 2;
            p.senses();
            p.aim();
            if (p.hit && p.hx == tx && p.hy == ty && p.hz == tz) {
                return true;
            }
        }
        return false;
    }

    /** Держать 5, пока блок под прицелом не сломается (не дольше limit шагов). */
    static boolean dig(Play p, int limit) {
        int tx = p.hx, ty = p.hy, tz = p.hz;
        for (int i = 0; i < limit; i++) {
            p.tick(Play.K_BREAK);
            if (p.w.get(tx, ty, tz) == Blk.AIR) {
                p.tick(0);
                return true;
            }
        }
        p.tick(0);
        return false;
    }

    /** Добыть n блоков b (ниже yMax) около (x, z); сколько добыто. */
    static int mine(Play p, int b, int n, int x, int z, int yMax) {
        int got = 0;
        for (int i = 0; i < n * 3 && got < n; i++) {
            int[] c = find(p.w, b, x, z, yMax);
            if (c == null) {
                break;
            }
            if (reach(p, c[0], c[1], c[2]) && dig(p, 400)) {
                got++;
            } else {
                p.change(c[0], c[1], c[2], Blk.STONE);   // не достать - не искать снова
            }
        }
        return got;
    }

    /** Поставить вещь из сумки на пол перед собой (взгляд вниз); true - поставлена. */
    static boolean placeItem(Play p, int item) {
        for (int s = 0; s < Inv.HOTBAR; s++) {
            if (p.inv.id[s] == item) {
                p.sel = s;
                int v = p.w.version;
                p.tick(Play.K_PLACE);
                p.tick(0);
                return p.w.version != v;
            }
        }
        return false;
    }

    /** Переложить вещь в панель (если она в дальних ячейках). */
    static void toHotbar(Play p, int item) {
        for (int s = Inv.HOTBAR; s < Inv.SLOTS; s++) {
            if (p.inv.id[s] == item) {
                p.inv.swap(s, Inv.HOTBAR - 1);
                return;
            }
        }
    }

    /** Встать на ровное место у (x, z) и смотреть вниз-вперёд (для постройки). */
    static void stand(Play p, int x, int z) {
        int y = p.w.surface(x, z) + 1;
        p.x = (x << 8) + 128;
        p.y = y << 8;
        p.z = (z << 8) + 128;
        p.vy = 0;
        p.yaw = 0;
        p.look = Play.LOOK_MAX;
        for (int i = 0; i < 3; i++) {
            p.tick(0);
        }
    }

    /**
     * Весь «Поход» на острове 3109 по сценарию: брёвна руками, доски, верстак, камень, рубило, уголь,
     * песок, лампы, лампа под крышей, медь, кайло, самоцвет, огонь маяка в чаше. Расчистка прохода к
     * блокам - сценарием (reach), всё остальное - обычными шагами игры. Ответ: шаг заданий, шагов
     * игры, отпечаток сумки, мира и сохранения.
     */
    public static Play questRun() {
        Play p = new Play(Gen.make(SEED), true);
        int x0 = p.x >> 8, z0 = p.z >> 8;
        mine(p, Blk.LOG, 3, x0, z0, World.H);
        for (int i = 0; i < 3; i++) {
            p.craft(0);
        }
        p.craft(1);
        stand(p, x0, z0);
        placeItem(p, Blk.BENCH);
        int bx = p.px, bz = p.pz;
        mine(p, Blk.STONE, 3, bx, bz, World.H);
        stand(p, bx, bz - 1);
        p.craft(2);
        mine(p, Blk.COAL, 2, bx, bz, World.H);
        mine(p, Blk.SAND, 4, bx, bz, World.H);
        stand(p, bx, bz - 1);
        p.craft(3);
        p.craft(3);
        // лампа под навесом: доска над клеткой лампы (крыша), лампа на пол
        stand(p, bx + 2, bz - 2);
        p.change(p.x >> 8, (p.y >> 8) + 3, (p.z >> 8) + 1, Blk.PLANKS);
        p.tick(0);
        toHotbar(p, Blk.LAMP);
        placeItem(p, Blk.LAMP);
        mine(p, Blk.COPPER, 5, bx, bz, 9);
        stand(p, bx, bz - 1);
        p.craft(5);
        mine(p, Blk.GEM, 1, bx, bz, 5);
        stand(p, bx, bz - 1);
        p.craft(6);
        // на вершину к чаше: встать рядом, смотреть на верх чаши
        World w = p.w;
        p.x = ((w.bx + 1) << 8) + 128;
        p.y = (w.by) << 8;
        p.z = (w.bz << 8) + 128;
        p.vy = 0;
        p.yaw = 768;
        p.look = 30;
        p.tick(0);
        toHotbar(p, Blk.FIRE);
        placeItem(p, Blk.FIRE);
        for (int i = 0; i < 5; i++) {
            p.tick(0);
        }
        return p;
    }

    public static String quest() {
        Play p = questRun();
        byte[] inv = new byte[Inv.SLOTS * 2];
        for (int i = 0; i < Inv.SLOTS; i++) {
            inv[i * 2] = p.inv.id[i];
            inv[i * 2 + 1] = p.inv.n[i];
        }
        return p.q.stage + "/" + p.played + " " + Crc.of(inv) + " " + Crc.of(p.w.b) + " " + Crc.of(Codec.encode(p));
    }

    // ================================================================ живой мир

    /**
     * У места появления: столб песка в воздухе падает, вода из ямы затекает в канаву, росток растёт
     * в дерево, ночью горят 3 лампы, сумрак висит в кадре. Ответ: отпечатки мира, света ламп и кадра.
     */
    public static String life() {
        Play p = new Play(Gen.make(SEED), true);
        World w = p.w;
        int x0 = p.x >> 8, z0 = p.z >> 8, g = p.y >> 8;
        // ровная площадка 9x9 из дёрна на уровне g - 1
        for (int x = x0 - 4; x <= x0 + 4; x++) {
            for (int z = z0 - 1; z <= z0 + 7; z++) {
                for (int y = 1; y < World.H; y++) {
                    int v = y < g - 1 ? Blk.DIRT : y == g - 1 ? Blk.GRASS : Blk.AIR;
                    if (w.get(x, y, z) != v) {
                        w.set(x, y, z, v);
                    }
                }
            }
        }
        w.relightAll();
        // песок в воздухе - падает
        for (int y = g + 2; y < g + 6; y++) {
            p.change(x0 + 2, y, z0 + 3, Blk.SAND);
        }
        // вода: колодец с водой и канава рядом
        p.change(x0 - 3, g - 1, z0 + 5, Blk.WATER);
        p.change(x0 - 2, g - 1, z0 + 5, Blk.AIR);
        p.change(x0 - 1, g - 1, z0 + 5, Blk.AIR);
        p.change(x0 - 1, g - 1, z0 + 6, Blk.AIR);
        // росток
        p.change(x0 + 3, g, z0 + 6, Blk.SPROUT);
        p.life.addSprout(x0 + 3, g, z0 + 6);
        p.life.grow[p.life.nSprout - 1] = 30;
        for (int i = 0; i < 80; i++) {
            p.tick(0);
        }
        // ночь, лампы
        p.change(x0 - 2, g, z0 + 3, Blk.LAMP);
        p.change(x0 + 1, g, z0 + 6, Blk.LAMP);
        p.change(x0, g + 2, z0 + 4, Blk.GLOW);
        p.time = Play.DAY * 45 / 64;
        p.mobs.clear();
        p.mobs.put(0, Mobs.SHADE, x0 + 1, g + 1, z0 + 4);
        p.mobs.put(1, Mobs.CRITTER, x0 - 1, g, z0 + 3);
        p.yaw = 0;
        p.look = 6;
        p.senses();
        p.aim();
        Render r = new Render();
        r.render3d(p);
        return Crc.of(w.b) + " " + Crc.of(w.lit) + " " + r.crc();
    }

    /** Скорость: 2*n кадров с поворотом — отдельно 3D и растяжение+прицел, в десятых мс. */
    public static String speed(int n) {
        World w = Gen.make(SEED);
        Render r = new Render();
        Play p = camera(w, 0);
        r.render3d(p);   // таблицы текстур - вне замера
        int total = n * 2;
        long cells = 0, spans = 0;
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < total; k++) {
            p.yaw = (160 + (k % n) * 51) & (Mth.ANG - 1);
            p.look = ((k % n) % 5) * 10 - 16;
            p.aim();
            r.render3d(p);
            cells += r.cells;
            spans += r.spans;
        }
        long dt3d = System.currentTimeMillis() - t0;
        long t1 = System.currentTimeMillis();
        for (int k = 0; k < total; k++) {
            r.expand();
            r.crosshair();
        }
        long dtExp = System.currentTimeMillis() - t1;
        long dtAll = dt3d + dtExp;
        return tenth(dtAll, total) + " мс (3D " + tenth(dt3d, total) + " + расш " + tenth(dtExp, total)
                + "), " + (cells / total) + " кл, " + (spans / total) + " отр";
    }

    private static String tenth(long ms, int n) {
        long t = (ms * 10 + n / 2) / n;
        return (t / 10) + "." + (t % 10);
    }
}
