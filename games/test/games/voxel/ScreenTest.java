package games.voxel;

import java.awt.image.BufferedImage;

/** Снимки основных экранов «Тверди» через подмену lcdui и проверки клавиш. */
public class ScreenTest {
    static String dir;

    /** Найти пещеру: воздух под землёй с полом и потолком, далеко от неба. {x, y, z} - клетка ног. */
    static int[] findCave(World w) {
        for (int x = 8; x < World.W - 8; x++) {
            for (int z = 8; z < World.D - 8; z++) {
                int top = w.surface(x, z);
                for (int y = 2; y < top - 5; y++) {
                    int roof = w.get(x, y + 2, z);
                    if (w.get(x, y, z) == Blk.AIR && w.get(x, y + 1, z) == Blk.AIR && Blk.solid(w.get(x, y - 1, z))
                            && (roof == Blk.STONE || roof == Blk.DIRT) && w.get(x, y + 3, z) != Blk.AIR
                            && w.get(x + 1, y, z) == Blk.AIR && w.get(x + 2, y, z) == Blk.AIR
                            && w.get(x + 2, y + 1, z) == Blk.AIR) {
                        return new int[] {x, y, z};
                    }
                }
            }
        }
        return null;
    }

    /** Мелководье: дно на y = SEA-4, через 3 клетки по оси - суша. {x, y ног, z, поворот}. */
    static int[] findShore(World w) {
        int[][] dirs = {{0, 1, 0}, {1, 0, 256}, {0, -1, 512}, {-1, 0, 768}};
        for (int x = 3; x < World.W - 3; x++) {
            for (int z = 3; z < World.D - 3; z++) {
                if (w.surface(x, z) != World.SEA - 4) {
                    continue;
                }
                for (int k = 0; k < 4; k++) {
                    int[] d = dirs[k];
                    if (w.surface(x + 4 * d[0], z + 4 * d[1]) >= World.SEA
                            && w.surface(x + 2 * d[0], z + 2 * d[1]) < World.SEA - 1) {
                        return new int[] {x, World.SEA - 3, z, d[2]};
                    }
                }
            }
        }
        return null;
    }

    static void steps(VoxelGame g, int n) {
        for (int i = 0; i < n; i++) {
            g.step();
        }
        g.frame();
    }

    public static void main(String[] a) throws Exception {
        dir = a.length > 0 ? a[0] : null;
        String scratch = System.getProperty("voxel.png");
        if (scratch != null) {
            dir = scratch;
        }
        VoxelGame g = new VoxelGame();
        g.init(null);
        BufferedImage load = Check.shot(g, dir, "00_loading");
        Check.t("экран загрузки рисуется до мира", Check.bright(load, 0, 0, 128, 160) < 80);

        World w = Gen.make(SelfCheck.SEED);
        Play p = new Play(w);
        g.setup(p);
        int[][] spots = SpeedTest.spots(w);
        Check.put(p, spots[4][0], spots[4][1], spots[4][2]);
        p.yaw = 896;
        p.look = 10;
        p.time = Play.DAY / 8;
        steps(g, 0);
        BufferedImage land = Check.shot(g, dir, "01_landscape");
        Check.t("днём вверху небо (синеватое)", Check.bluish(land, 0, 0, 128, 20) > 50);
        Check.t("внизу кадра земля, не небо", Check.bluish(land, 0, 120, 128, 20) < 50);
        Check.t("панель внизу не пустая", Check.bright(land, 0, 145, 128, 14) > 20);
        Check.put(p, spots[2][0], spots[2][1], spots[2][2]);
        p.yaw = 0;
        p.look = 6;
        steps(g, 0);
        BufferedImage sea = Check.shot(g, dir, "01b_sea");
        Check.t("с берега видно море (синее внизу)", Check.bluish(sea, 0, 90, 128, 40) > 50);
        Check.put(p, Gen.spawn(w)[0], Gen.spawn(w)[1], Gen.spawn(w)[2]);
        p.yaw = 0;
        p.look = 6;

        // яма 3x3 глубиной 4 в двух шагах впереди, взгляд вниз
        Play d = new Play(Gen.make(SelfCheck.SEED));
        g.setup(d);
        int hx0 = (d.x >> 8) - 1, hz0 = (d.z >> 8) + 1;
        for (int dx = 0; dx < 3; dx++) {
            for (int dz = 0; dz < 3; dz++) {
                int s = d.w.surface(hx0 + dx, hz0 + dz);
                for (int k = 0; k < 4; k++) {
                    d.w.set(hx0 + dx, s - k, hz0 + dz, Blk.AIR);
                }
            }
        }
        d.w.set(hx0 + 1, d.w.surface(hx0 + 1, hz0 + 2) + 1, hz0 + 2, Blk.GLOW);
        d.yaw = 0;
        d.look = Play.LOOK_MAX;
        steps(g, 0);
        BufferedImage hole = Check.shot(g, dir, "02_hole_down");
        Check.t("в яме темнее, чем на траве вокруг", Check.bright(hole, 40, 60, 48, 30) < Check.bright(hole, 0, 125, 128, 15)
                || Check.bright(hole, 40, 60, 48, 30) < 120);

        // постройка: выровнять участок и поставить домик из кирпича с крышей из досок
        Play b = new Play(Gen.make(SelfCheck.SEED));
        g.setup(b);
        int sx = b.x >> 8, sz = b.z >> 8, base = b.y >> 8;
        for (int x = sx - 5; x <= sx + 5; x++) {
            for (int z = sz - 1; z <= sz + 12; z++) {
                for (int y = 1; y < World.H; y++) {
                    int v = y < base - 1 ? Blk.DIRT : y == base - 1 ? Blk.GRASS : Blk.AIR;
                    if (b.w.get(x, y, z) != v) {
                        b.w.set(x, y, z, v);
                    }
                }
            }
        }
        int z0 = sz + 6;
        for (int y = 0; y < 4; y++) {
            for (int x = sx - 2; x <= sx + 2; x++) {
                for (int z = z0; z <= z0 + 4; z++) {
                    boolean edge = x == sx - 2 || x == sx + 2 || z == z0 || z == z0 + 4;
                    boolean corner = (x == sx - 2 || x == sx + 2) && (z == z0 || z == z0 + 4);
                    int v = Blk.AIR;
                    if (y == 3) {
                        v = Blk.PLANKS;
                    } else if (corner) {
                        v = Blk.LOG;
                    } else if (edge) {
                        boolean door = x == sx && z == z0 && y < 2;
                        boolean window = y == 1 && z == z0 && (x == sx - 1 || x == sx + 1);
                        v = door ? Blk.AIR : window ? Blk.SAND : Blk.BRICK;
                    }
                    b.w.set(x, base + y, z, v);
                }
            }
        }
        b.w.set(sx, base + 4, z0 + 2, Blk.GLOW);
        b.w.set(sx + 4, base, z0 - 1, Blk.STONE);
        b.w.set(sx + 4, base + 1, z0 - 1, Blk.STONE);
        b.w.set(sx - 4, base, z0 + 1, Blk.LEAVES);
        Check.put(b, sx, base, sz);
        b.yaw = 0;
        b.look = -2;
        b.sel = 3;
        steps(g, 0);
        Check.shot(g, dir, "03_built");

        // пещера
        World cw = Gen.make(SelfCheck.SEED);
        int[] cv = findCave(cw);
        Check.t("в мире нашлась пещера", cv != null);
        if (cv != null) {
            Play c = new Play(cw);
            g.setup(c);
            Check.put(c, cv[0], cv[1], cv[2]);
            c.yaw = 256;
            c.look = 4;
            steps(g, 1);
            Check.shot(g, dir, "04_cave");
        }

        // под водой: дно на 3 блока ниже моря, в 2-4 блоках - берег; смотреть на берег
        World uwW = Gen.make(SelfCheck.SEED);
        Play u = new Play(uwW);
        g.setup(u);
        int[] us = findShore(uwW);
        Check.t("нашлось мелководье у берега", us != null);
        if (us != null) {
            Check.put(u, us[0], us[1], us[2]);
            u.yaw = us[3];
            u.look = 4;
        }
        steps(g, 0);
        BufferedImage uw = Check.shot(g, dir, "05_underwater");
        Check.t("под водой глаза в воде", u.eyeWater);
        Check.t("под водой кадр синий", Check.bluish(uw, 0, 0, 128, 60) > 60);

        // вид с высоты на остров
        Play hi = SelfCheck.camera(Gen.make(SelfCheck.SEED), 2);
        g.setup(hi);
        steps(g, 0);
        Check.shot(g, dir, "06_overview");

        // ночь
        Play n = new Play(Gen.make(SelfCheck.SEED));
        g.setup(n);
        n.time = Play.DAY * 45 / 64;
        n.yaw = 160;
        n.look = 4;
        n.w.set((n.x >> 8) + 1, n.w.surface((n.x >> 8) + 1, (n.z >> 8) + 3) + 1, (n.z >> 8) + 3, Blk.GLOW);
        steps(g, 1);
        BufferedImage night = Check.shot(g, dir, "07_night");
        Check.t("ночью небо тёмное", Check.bright(night, 0, 0, 128, 20) < 50);

        // панель: «3» листает, подсказка с названием
        g.setup(p);
        p.time = Play.DAY / 8;
        g.press('3');
        g.press('3');
        Check.t("«3» дважды - третий слот", p.sel == 2);
        g.release('3');
        steps(g, 1);
        BufferedImage hot = Check.shot(g, dir, "08_hotbar");
        int fr = Check.px(hot, 32, 144);
        Check.t("выбранный слот обведён жёлтым", (fr >> 16) > 200 && ((fr >> 8) & 255) > 180 && (fr & 255) < 100);

        // меню
        g.press(-7);
        Check.t("правая софт - пауза", g.screen == VoxelGame.S_PAUSE);
        Check.shot(g, dir, "09_pause");
        g.press(-2);
        g.press(-2);
        g.press(-2);
        g.press(-5);
        Check.t("«Помощь» открывает помощь", g.screen == VoxelGame.S_HELP);
        Check.shot(g, dir, "10_help");
        for (int i = 0; i < 12; i++) {
            g.press(-2);
        }
        Check.shot(g, dir, "10b_help_scrolled");
        for (int i = 0; i < 40; i++) {
            g.press('8');
        }
        Check.shot(g, dir, "10c_help_end");
        g.press(-7);
        Check.t("из помощи - в паузу", g.screen == VoxelGame.S_PAUSE);
        g.press(-2);
        g.press(-2);
        g.press(-2);
        g.press(-2);
        g.press(-5);
        Check.t("«Новый мир» спрашивает", g.screen == VoxelGame.S_NEW);
        Check.shot(g, dir, "11_new_confirm");
        g.press('1');
        Check.t("другая клавиша - отмена, мир тот же", g.screen == VoxelGame.S_PAUSE && g.play == p);
        g.press(-7);
        Check.t("правая софт из паузы - в игру", g.screen == VoxelGame.S_GAME);
        Check.done("ScreenTest");
    }
}
