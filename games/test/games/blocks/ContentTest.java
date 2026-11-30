package games.blocks;

import java.awt.image.BufferedImage;

/**
 * Снимки нового: задания, пласт жара, ползун в темноте, обломки, маяк ночью, победа, снаряжение,
 * закрытые рецепты. И главное для скорости: в установившемся кадре (игра и меню) нет drawString,
 * клетки буфера перерисовываются по одной, а не все 323.
 */
public class ContentTest {
    static String dir;

    static BufferedImage shot(BlocksGame g, String name) throws Exception {
        return Check.shot(g, dir, name);
    }

    /** Клетка воздуха с воздухом над ней и твёрдым под ней в строках [y0, y1). */
    static int[] spot(World w, int y0, int y1, int near) {
        for (int x = 30; x < w.w - 30; x++) {
            for (int y = y0; y < y1; y++) {
                if (w.get(x, y) == Blocks.AIR && w.get(x, y - 1) == Blocks.AIR && w.solid(x, y + 1)
                        && w.get(x + 1, y) == Blocks.AIR && w.get(x - 1, y) == Blocks.AIR) {
                    if (near == 0) {
                        return new int[] {x, y};
                    }
                    for (int dx = -5; dx <= 5; dx++) {
                        for (int dy = -3; dy <= 3; dy++) {
                            if (w.get(x + dx, y + dy) == near) {
                                return new int[] {x, y};
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        dir = a.length > 0 ? a[0] : null;
        BlocksGame g = new BlocksGame();
        g.init(null);
        Play p = new Play(Gen.make(20261126));
        g.setup(p);
        p.time = Play.DAY * 25 / 100;
        p.give(Blocks.TORCH, 20);
        p.give(Blocks.STONE, 30);
        p.give(Blocks.LADDER, 8);
        p.give(Blocks.PICK_IRON, 1);

        // ---- в кадре нет drawString: прогреть и считать
        for (int i = 0; i < 6; i++) {
            g.step();
            Check.shot(g, null, "x");
        }
        int c0 = Txt.calls;
        g.press(-4);
        for (int i = 0; i < 30; i++) {
            g.step();
            Check.shot(g, null, "x");
        }
        g.release(-4);
        Check.t("игра: 30 кадров ходьбы без единого drawString", Txt.calls == c0);
        int t0 = g.view.tiles, r0 = g.view.renders;
        g.press(-4);
        for (int i = 0; i < 30; i++) {
            g.step();
            Check.shot(g, null, "x");
        }
        g.release(-4);
        int per = (g.view.tiles - t0) / Math.max(1, g.view.renders - r0);
        System.out.println("ходьба: обновлений буфера " + (g.view.renders - r0) + " за 30 кадров, клеток за обновление " + per);
        Check.t("при ходьбе клетки перерисовываются частями (" + per + " из 323 за обновление)", per < 120);
        g.press('9');
        for (int i = 0; i < Craft.R.length; i++) {
            g.press(-2);
            Check.shot(g, null, "x");
        }
        int c1 = Txt.calls;
        for (int i = 0; i < Craft.R.length * 2; i++) {
            g.press(-2);
            Check.shot(g, null, "x");
        }
        Check.t("крафт: листание по знакомым строкам без drawString", Txt.calls == c1);
        // закрытые рецепты внизу списка
        g.craftSel = Craft.R.length - 2;
        Check.shot(g, null, "x");
        shot(g, "17_craft_locked");
        g.press(-7);

        // ---- задания из меню паузы
        p.quest = 4;
        p.maxDepth = 12;
        g.press(-7);
        g.press(-2);
        Check.shot(g, null, "x");
        shot(g, "10_pause_quest");
        g.press(-5);
        Check.t("пункт «Задания» открывает список", g.screen == BlocksGame.S_QUEST);
        shot(g, "11_quests");
        g.press(-7);
        g.press(-7);
        Check.t("из заданий назад в паузу и в игру", g.screen == BlocksGame.S_GAME);

        // ---- обломки при разрушении
        Check.put(p, Gen.spawnX(p.w), p.w.surf[Gen.spawnX(p.w)]);
        p.tick(0);
        p.facing = 1;
        p.aim = Play.AIM_DF;
        p.findTarget();
        int bx = p.tgtX, by = p.tgtY;
        p.breakBlock(bx, by);
        p.tick(0);
        p.tick(0);
        BufferedImage deb = shot(g, "13_break_particles");
        Check.t("после разрушения летят обломки", p.fx.alive >= 6 && deb != null);

        // ---- пласт жара у дна
        int[] hs = spot(p.w, p.w.h - Play.HOT_ROWS + 1, p.w.h - 4, Blocks.EMBER);
        Check.t("в мире нашлось место в пласте жара у жаровика", hs != null);
        if (hs != null) {
            Check.put(p, hs[0], hs[1] + 1);
            p.inv[Blocks.CLOAK] = 1;
            for (int i = 0; i < 140; i++) {
                p.tick(0);
            }
            p.hp = 7;
            BufferedImage hot = shot(g, "12_hot_layer");
            Check.t("в пласте жара растёт полоска жара", p.heat > 100 && hot != null);
            p.inv[Blocks.CLOAK] = 0;
        }

        // ---- ползун в тёмной пещере, игрок в каске и нагруднике
        int[] cs = null;
        for (int x = 40; x < p.w.w - 40 && cs == null; x++) {
            for (int y = p.w.surf[x] + 12; y < p.w.h - Play.HOT_ROWS - 2 && cs == null; y++) {
                boolean ok = p.w.solid(x, y + 1) && p.w.solid(x + 4, y + 1) && p.w.get(x, y - 1) == Blocks.AIR;
                for (int dx = 0; dx <= 4 && ok; dx++) {
                    ok = p.w.get(x + dx, y) == Blocks.AIR;
                }
                if (ok) {
                    cs = new int[] {x, y};
                }
            }
        }
        Check.t("в мире нашлась тёмная пещера", cs != null);
        if (cs != null) {
            p.heat = 0;
            p.inv[Blocks.HELMET] = 1;
            p.inv[Blocks.ARMOR] = 1;
            Check.put(p, cs[0], cs[1] + 1);
            p.tick(0);
            Body cr = p.mobs[Play.SHADOWS];
            Check.standAt(cr, cs[0] + 4, cs[1] + 1);
            cr.alive = true;
            p.mobHp[Play.SHADOWS] = 2;
            p.facing = 1;
            p.time = Play.DAY * 25 / 100;
            shot(g, "14_crawler_dark");
            Check.t("ползун в кадре жив (в темноте)", cr.alive);
        }

        // ---- маяк ночью и победа
        Play b = new Play(Gen.make(5151));
        g.setup(b);
        int sx = Gen.spawnX(b.w);
        b.quest = 9;
        b.give(Blocks.BEACON, 1);
        b.give(Blocks.TORCH, 3);
        b.hot[0] = Blocks.BEACON;
        b.sel = 0;
        b.facing = 1;
        b.aim = Play.AIM_FL;
        b.findTarget();
        if (b.w.get(sx + 1, b.p.feet()) != Blocks.AIR) {
            b.aim = Play.AIM_FH;
        }
        boolean placed = b.place();
        g.step();
        g.step();
        g.step();
        g.step();
        Check.t("маяк поставлен под небом - экран победы", placed && b.won && g.screen == BlocksGame.S_WIN);
        b.dug = 1873;
        b.maxDepth = 41;
        b.time += Play.DAY * 3;
        shot(g, "15_win");
        g.press(-5);
        Check.t("после победы игра продолжается", g.screen == BlocksGame.S_GAME);
        b.time = Play.DAY * 4 + Play.DAY * 70 / 100;
        b.facing = -1;
        g.step();
        shot(g, "16_beacon_night");

        // ---- снаряжение в вещах
        b.give(Blocks.HELMET, 1);
        b.give(Blocks.ARMOR, 1);
        b.give(Blocks.CLOAK, 1);
        b.give(Blocks.EMBER_I, 5);
        g.press('0');
        for (int i = 0; i < 12; i++) {
            g.press(-4);
        }
        shot(g, "18_gear_inventory");
        int c2 = Txt.calls;
        for (int i = 0; i < 5; i++) {
            Check.shot(g, null, "x");
        }
        Check.t("вещи: кадры без drawString", Txt.calls == c2);
        g.press(-7);
        Check.done("ContentTest");
    }
}
