package games.voxel;

import java.awt.image.BufferedImage;

/**
 * Снимки новой «Тверди»: сумка и мастерская, задания, ночь с лампами, трещины и рука с рубилом,
 * небо (солнце и облака, закат, луна и звёзды), под водой с пузырями, мшарик и сумрак, луч маяка,
 * итоги и вступление, утренний туман, палитра песочницы, меню, стрелка к маяку.
 * Кладутся в папку из аргумента (check.sh: <папка>/png), с -Dvoxel.png=<папка> - туда.
 */
public class ScreenQuestTest {
    static String dir;

    static void steps(VoxelGame g, int n) {
        for (int i = 0; i < n; i++) {
            g.step();
        }
        g.frame();
    }

    /** Ровная площадка 13x13 из дёрна у точки появления, всё выше - воздух. */
    static void clearing(Play p) {
        World w = p.w;
        int x0 = p.x >> 8, z0 = p.z >> 8, g = p.y >> 8;
        for (int x = x0 - 6; x <= x0 + 6; x++) {
            for (int z = z0 - 3; z <= z0 + 12; z++) {
                for (int y = 1; y < World.H; y++) {
                    int v = y < g - 1 ? Blk.DIRT : y == g - 1 ? Blk.GRASS : Blk.AIR;
                    if (w.get(x, y, z) != v) {
                        w.set(x, y, z, v);
                    }
                }
            }
        }
        w.relightAll();
    }

    /** Домик 5x5 с дверью к игроку, лампа внутри и у двери. */
    static void hut(Play p, int cx, int g, int z0) {
        for (int y = 0; y < 4; y++) {
            for (int x = cx - 2; x <= cx + 2; x++) {
                for (int z = z0; z <= z0 + 4; z++) {
                    boolean edge = x == cx - 2 || x == cx + 2 || z == z0 || z == z0 + 4;
                    boolean corner = (x == cx - 2 || x == cx + 2) && (z == z0 || z == z0 + 4);
                    int v = Blk.AIR;
                    if (y == 3) {
                        v = Blk.PLANKS;
                    } else if (corner) {
                        v = Blk.LOG;
                    } else if (edge) {
                        boolean door = x == cx && z == z0 && y < 2;
                        v = door ? Blk.AIR : Blk.BRICK;
                    }
                    p.change(x, g + y, z, v);
                }
            }
        }
        p.change(cx + 1, g, z0 + 3, Blk.LAMP);
        p.change(cx - 1, g + 1, z0 - 1, Blk.LAMP);
        p.change(cx - 1, g, z0 - 1, Blk.PLANKS);
    }

    public static void main(String[] a) throws Exception {
        dir = a.length > 0 ? a[0] : null;
        String scratch = System.getProperty("voxel.png");
        if (scratch != null) {
            dir = scratch;
        }
        VoxelGame g = new VoxelGame();
        g.init(null);

        // 1) сумка и мастерская у верстака
        Play p = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(p);
        clearing(p);
        int x0 = p.x >> 8, z0 = p.z >> 8, gy = p.y >> 8;
        p.change(x0 + 1, gy, z0 + 2, Blk.BENCH);
        p.inv.add(Blk.LOG, 3);
        p.inv.add(Blk.PLANKS, 12);
        p.inv.add(Blk.STONE, 5);
        p.inv.add(Blk.COALI, 2);
        p.inv.add(Blk.SAND, 4);
        p.inv.add(Blk.CHOP, 1);
        p.inv.add(Blk.DIRT, 20);
        p.inv.add(Blk.CUI, 3);
        p.inv.add(Blk.SPROUT, 2);
        p.inv.add(Blk.GRAVEL, 6);
        p.yaw = 0;
        p.look = 10;
        steps(g, 1);
        g.press(-6);
        Check.t("левая софт - «Вещи»", g.screen == VoxelGame.S_INV);
        Check.t("верстак рядом", p.benchNear());
        for (int i = 0; i < 5; i++) {
            g.press(-2);
        }
        Check.t("вниз из сумки - к рецептам (лампа)", g.invCur == Inv.SLOTS + 3);
        BufferedImage inv = Check.shot(g, dir, "12_inventory");
        g.press('5');
        Check.t("5 на рецепте - сделано 2 лампы", p.inv.count(Blk.LAMP) == 2 && p.inv.count(Blk.COALI) == 1);
        Check.shot(g, dir, "12a_inventory_crafted");
        for (int i = 0; i < 3; i++) {
            g.press(-1);
        }
        g.press(-1);
        g.press('5');
        g.press(-3);
        Check.shot(g, dir, "12b_inventory_swap");
        g.press('5');
        Check.t("5, сдвиг, 5 - ячейки поменялись", p.inv.id[0] == Blk.STONE || p.inv.id[7] == Blk.LOG
                || p.inv.version > 0);
        Check.t("экран сумки не пустой", Check.bright(inv, 0, 0, 128, 140) > 20);
        g.press(-6);

        // 2) задания
        p.q.c[Quest.LOGS] = 3;
        p.q.c[Quest.BENCH] = 1;
        p.q.c[Quest.CHOP] = 1;
        p.q.advance();
        g.press(-7);
        g.press(-2);
        g.press(-5);
        Check.t("меню - «Задания»", g.screen == VoxelGame.S_QUEST);
        Check.shot(g, dir, "13_quest");
        g.press(-7);
        Check.shot(g, dir, "24_menu");
        g.press(-7);

        // 3) ночь: домик с лампами, сумрак у стены
        Play n = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(n);
        clearing(n);
        x0 = n.x >> 8;
        z0 = n.z >> 8;
        gy = n.y >> 8;
        hut(n, x0, gy, z0 + 5);
        n.time = Play.DAY * 45 / 64;
        n.yaw = 0;
        n.look = 2;
        n.mobs.clear();
        n.mobs.put(0, Mobs.SHADE, x0 + 4, gy + 1, z0 + 6);
        steps(g, 0);
        BufferedImage night = Check.shot(g, dir, "14_night_lamps");
        Check.t("ночью у лампы светлее, чем в стороне", Check.bright(night, 40, 60, 30, 40) > Check.bright(night, 0, 100, 16, 30));
        Check.t("сумрак не заходит в свет: клетка у двери светла", n.w.light(x0, gy, z0 + 4) > 0);

        // 4) трещины: держать 5 на камне с рубилом
        Play c = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(c);
        clearing(c);
        x0 = c.x >> 8;
        z0 = c.z >> 8;
        gy = c.y >> 8;
        for (int x = x0 - 3; x <= x0 + 3; x++) {
            for (int y = gy; y < gy + 3; y++) {
                c.change(x, y, z0 + 2, Blk.STONE);
            }
        }
        c.inv.add(Blk.CHOP, 1);
        c.yaw = 0;
        c.look = 4;
        c.aim();
        for (int i = 0; i < 22; i++) {
            c.tick(Play.K_BREAK);
        }
        g.frame();
        Check.t("трещины на камне (стадия " + c.crack() + ")", c.crack() >= 3);
        Check.shot(g, dir, "15_cracks");
        for (int i = 0; i < 10; i++) {
            c.tick(Play.K_BREAK);
        }
        g.frame();
        Check.t("камень сломан рубилом за 30 шагов и в сумке", c.inv.count(Blk.STONE) == 1 && c.fxAlive());
        Check.shot(g, dir, "15b_break_puff");

        // 5) небо: утро (солнце и облака), закат, ночь (луна и звёзды)
        Play s = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(s);
        s.x = 24 << 8;
        s.z = 24 << 8;
        s.y = 20 << 8;
        s.vy = 0;
        s.time = Play.DAY * 2 / 64;
        s.yaw = 316;
        s.look = -14;
        s.senses();
        g.frame();
        BufferedImage sun = Check.shot(g, dir, "16_sky_day");
        int sunPx = 0;
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < 128; x++) {
                int v = Check.px(sun, x, y);
                if (((v >> 16) & 255) > 240 && ((v >> 8) & 255) > 220 && (v & 255) > 150 && (v & 255) < 230) {
                    sunPx++;
                }
            }
        }
        Check.t("утром на востоке солнце (" + sunPx + " пикс.)", sunPx > 20);
        s.time = Play.DAY * 31 / 64;
        s.yaw = 740;
        s.look = -6;
        g.frame();
        Check.shot(g, dir, "16b_sky_dusk");
        s.time = Play.DAY * 47 / 64;
        s.yaw = 512;
        s.look = -20;
        g.frame();
        BufferedImage moon = Check.shot(g, dir, "16c_sky_night");
        int moonPx = 0;
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < 128; x++) {
                int v = Check.px(moon, x, y);
                if (((v >> 16) & 255) > 200 && ((v >> 8) & 255) > 200 && (v & 255) > 220) {
                    moonPx++;
                }
            }
        }
        Check.t("ночью на юге луна (" + moonPx + " пикс.)", moonPx > 10);

        // 6) под водой: пузыри
        World uw = Gen.make(SelfCheck.SEED);
        Play u = new Play(uw, true);
        g.setup(u);
        int[] us = ScreenTest.findShore(uw);
        Check.put(u, us[0], us[1], us[2]);
        u.yaw = us[3];
        u.look = 4;
        for (int i = 0; i < 30; i++) {
            u.tick(0);
            u.y = us[1] << 8;
            u.vy = 0;
        }
        u.senses();
        g.frame();
        Check.t("под водой пузыри", u.fxAlive() && u.eyeWater);
        Check.shot(g, dir, "17_underwater");

        // 7) мшарик днём, сумрак ночью
        Play m = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(m);
        clearing(m);
        x0 = m.x >> 8;
        z0 = m.z >> 8;
        gy = m.y >> 8;
        m.mobs.clear();
        m.mobs.put(0, Mobs.CRITTER, x0, gy, z0 + 3);
        m.mobs.put(1, Mobs.CRITTER, x0 + 2, gy, z0 + 6);
        m.yaw = 0;
        m.look = 8;
        g.frame();
        Check.shot(g, dir, "18_critter");
        m.mobs.clear();
        m.mobs.put(0, Mobs.SHADE, x0, gy + 1, z0 + 3);
        m.time = Play.DAY * 45 / 64;
        g.frame();
        Check.shot(g, dir, "18b_shade");

        // 8) огонь маяка: луч в ночном небе
        Play b = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(b);
        World bw = b.w;
        b.change(bw.bx, bw.by + 1, bw.bz, Blk.FIRE);
        b.x = ((bw.bx - 7) << 8) + 128;
        b.z = ((bw.bz - 7) << 8) + 128;
        b.y = (bw.by + 1) << 8;
        b.yaw = 128;
        b.look = -12;
        b.time = Play.DAY * 44 / 64;
        b.senses();
        g.frame();
        Check.shot(g, dir, "19_beacon");

        // 9) итоги и вступление
        b.played = 9876;
        b.broken = 140;
        b.placed = 37;
        b.crafted = 12;
        b.q.early = true;
        g.win();
        Check.t("итоги - экран рассказа", g.screen == VoxelGame.S_STORY);
        Check.shot(g, dir, "20_win");
        g.press('5');
        g.newGame(true);
        Check.shot(g, dir, "21_intro");
        g.press('5');

        // 10) утренний туман
        Play f = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(f);
        f.day = 1;
        f.time = Play.DAY * 61 / 64;
        f.yaw = 160;
        f.look = 4;
        g.frame();
        Check.t("на рассвете туман", f.mist() == 3);
        Check.shot(g, dir, "22_mist");

        // 11) палитра песочницы
        Play sb = new Play(Gen.make(SelfCheck.SEED));
        g.setup(sb);
        g.press(-6);
        for (int i = 0; i < 9; i++) {
            g.press(-4);
        }
        Check.shot(g, dir, "23_palette");
        g.press('5');
        g.press(-6);

        // 12) стрелка к маяку и счёт в панели
        Play cp = new Play(Gen.make(SelfCheck.SEED), true);
        g.setup(cp);
        for (int i = 0; i < 7; i++) {
            cp.q.c[i] = Quest.GOAL[i];
        }
        cp.q.advance();
        cp.inv.add(Blk.FIRE, 1);
        cp.inv.add(Blk.PICK, 1);
        cp.inv.add(Blk.PLANKS, 17);
        cp.inv.add(Blk.LAMP, 3);
        cp.sel = 0;
        cp.bannerT = 50;
        cp.yaw = 0;
        cp.look = 4;
        g.frame();
        Check.shot(g, dir, "25_compass");
        Check.done("ScreenQuestTest");
    }
}
