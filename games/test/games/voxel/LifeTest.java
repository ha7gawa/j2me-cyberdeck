package games.voxel;

import java.util.Arrays;

/**
 * Живой мир: песок и галька падают, вода течёт (по клетке, не в игрока), свет ламп (заливка,
 * стены, пересчёт куском = полный пересчёт), росток растёт, дёрн зарастает землю, жители
 * (мшарик убегает, сумрак идёт к игроку, не заходит в свет, тает днём, морозит), их картинка
 * в кадре прячется за стеной, лампа ночью светлит грань.
 */
public class LifeTest {
    static final int FLOOR = 8;

    static void ticks(Play p, int n) {
        for (int i = 0; i < n; i++) {
            p.tick(0);
        }
    }

    static Play flat(boolean quest) {
        Play p = new Play(Check.flat(FLOOR), quest);
        Check.put(p, 30, FLOOR, 30);
        p.tick(0);
        return p;
    }

    public static void main(String[] a) {
        // ---- песок и галька
        Play p = flat(false);
        for (int y = FLOOR + 3; y < FLOOR + 6; y++) {
            p.change(10, y, 10, Blk.SAND);
        }
        p.change(10, FLOOR + 7, 10, Blk.GRAVEL);
        Check.t("песок в воздухе падает: через шаг на клетку ниже", p.w.get(10, FLOOR + 3, 10) == Blk.SAND);
        p.tick(0);
        Check.t("через шаг: низ столба на клетку ниже", p.w.get(10, FLOOR + 2, 10) == Blk.SAND);
        ticks(p, 20);
        Check.t("столб лёг на землю: 3 песка и галька сверху", p.w.get(10, FLOOR, 10) == Blk.SAND
                && p.w.get(10, FLOOR + 2, 10) == Blk.SAND && p.w.get(10, FLOOR + 3, 10) == Blk.GRAVEL
                && p.w.get(10, FLOOR + 4, 10) == Blk.AIR && p.life.nFall == 0);
        // вынуть блок из-под песка - падает
        p.change(10, FLOOR - 1, 10, Blk.AIR);
        ticks(p, 10);
        Check.t("вынул опору - песок осыпался на клетку", p.w.get(10, FLOOR - 1, 10) == Blk.SAND
                && p.w.get(10, FLOOR + 3, 10) == Blk.AIR && p.w.get(10, FLOOR + 2, 10) == Blk.GRAVEL);
        // в воду - тонет, вода вытесняется
        p.change(12, FLOOR - 1, 10, Blk.WATER);
        p.change(12, FLOOR - 2, 10, Blk.WATER);
        p.change(12, FLOOR + 2, 10, Blk.SAND);
        ticks(p, 10);
        Check.t("песок тонет в воде до дна", p.w.get(12, FLOOR - 2, 10) == Blk.SAND);
        // на игрока: в «Походе» - в сумку
        Play q = flat(true);
        q.change(30, FLOOR + 6, 30, Blk.GRAVEL);
        ticks(q, 10);
        Check.t("галька на голову - рассыпалась в сумку", q.inv.count(Blk.GRAVEL) == 1 && q.w.get(30, FLOOR + 1, 30) == Blk.AIR
                && q.w.get(30, FLOOR + 2, 30) == Blk.AIR);

        // ---- вода не заливает клетку, где стоит игрок
        Play wq = flat(false);
        Check.put(wq, 10, FLOOR - 1, 10);
        wq.w.set(10, FLOOR - 1, 10, Blk.AIR);
        wq.w.set(10, FLOOR, 10, Blk.AIR);
        wq.w.set(11, FLOOR - 1, 10, Blk.WATER);
        wq.life.addWater(10, FLOOR - 1, 10, 1);
        ticks(wq, 10);
        Check.t("в клетку с игроком вода не заходит, ждёт", wq.w.get(10, FLOOR - 1, 10) == Blk.AIR && wq.life.waterQueued() > 0);
        Check.put(wq, 20, FLOOR, 20);
        ticks(wq, 6);
        Check.t("ушёл - затекла", wq.w.get(10, FLOOR - 1, 10) == Blk.WATER);

        // ---- свет ламп
        World w = Check.flat(FLOOR);
        w.set(20, FLOOR, 20, Blk.LAMP);
        w.relightAll();
        Check.t("лампа: соседи 3, через клетку 2, через две 1, дальше 0", w.light(21, FLOOR, 20) == 3
                && w.light(22, FLOOR, 20) == 2 && w.light(23, FLOOR, 20) == 1 && w.light(24, FLOOR, 20) == 0
                && w.light(21, FLOOR + 1, 20) == 2 && w.light(20, FLOOR - 1, 20) == 0);
        Play lp = new Play(w, false);
        Check.put(lp, 40, FLOOR, 40);
        for (int z = 17; z < 24; z++) {
            for (int y = FLOOR; y < FLOOR + 4; y++) {
                lp.change(22, y, z, Blk.STONE);
            }
        }
        Check.t("свет сквозь стену не идёт", w.light(23, FLOOR, 20) == 0 && w.light(21, FLOOR, 20) == 3);
        java.util.Random rnd = new java.util.Random(11);
        for (int i = 0; i < 300; i++) {
            int x = 14 + rnd.nextInt(14), y = FLOOR + rnd.nextInt(5), z = 14 + rnd.nextInt(14);
            int k = rnd.nextInt(10);
            lp.change(x, y, z, k < 2 ? Blk.LAMP : k < 3 ? Blk.GLOW : k < 6 ? Blk.STONE : Blk.AIR);
        }
        byte[] inc = (byte[]) w.lit.clone();
        w.relightAll();
        Check.t("300 случайных правок: свет кусками = полный пересчёт", Arrays.equals(inc, w.lit));

        // ---- росток растёт в дерево, если есть место
        Play sp = flat(true);
        sp.change(15, FLOOR, 15, Blk.SPROUT);
        sp.life.addSprout(15, FLOOR, 15);
        Check.t("росток ждёт 2-3 минуты", sp.life.grow[0] >= Life.GROW && sp.life.grow[0] < Life.GROW * 3 / 2);
        sp.life.grow[0] = 3;
        ticks(sp, 4);
        Check.t("вырос: ствол на месте ростка, листва сверху, под ним земля", sp.w.get(15, FLOOR, 15) == Blk.LOG
                && sp.w.get(15, FLOOR + 2, 15) == Blk.LOG && sp.w.get(15, FLOOR - 1, 15) == Blk.DIRT
                && sp.w.get(15, FLOOR + 5, 15) == Blk.LEAVES && sp.life.nSprout == 0);
        sp.change(5, FLOOR, 5, Blk.SPROUT);
        sp.life.addSprout(5, FLOOR, 5);
        sp.change(5, FLOOR + 3, 5, Blk.STONE);
        sp.life.grow[0] = 1;
        ticks(sp, 3);
        Check.t("над ростком камень - не растёт, ждёт", sp.w.get(5, FLOOR, 5) == Blk.SPROUT && sp.life.nSprout == 1
                && sp.life.grow[0] > 100);
        sp.change(5, FLOOR, 5, Blk.AIR);
        ticks(sp, 1);
        Check.t("сломал росток - из списка ушёл", sp.life.nSprout == 0);

        // ---- дёрн зарастает землю
        Play gp = flat(false);
        for (int x = 25; x < 36; x++) {
            for (int z = 25; z < 36; z++) {
                if (x != 30 || z != 30) {
                    gp.w.set(x, FLOOR - 1, z, Blk.DIRT);
                }
            }
        }
        gp.w.set(30, FLOOR - 1, 30, Blk.GRASS);
        gp.w.set(31, FLOOR - 1, 30, Blk.DIRT);
        int g0 = count(gp.w, Blk.GRASS);
        ticks(gp, 4000);
        int g1 = count(gp.w, Blk.GRASS);
        Check.t("за 200 с дёрн зарос часть земли рядом (" + g0 + " -> " + g1 + ")", g1 > g0 + 3);

        // ---- жители
        Play m = flat(true);
        m.mobs.clear();
        m.mobs.put(0, Mobs.CRITTER, 31, FLOOR, 30);
        int d0 = Math.abs(m.mobs.x[0] - m.x) + Math.abs(m.mobs.z[0] - m.z);
        ticks(m, 30);
        int d1 = Math.abs(m.mobs.x[0] - m.x) + Math.abs(m.mobs.z[0] - m.z);
        Check.t("мшарик убегает от игрока (" + d0 + " -> " + d1 + ")", m.mobs.kind[0] == Mobs.CRITTER && d1 > d0 + 200);
        Check.t("мшарик стоит на земле", m.mobs.y[0] == FLOOR << 8);
        m.time = Play.DAY * 45 / 64;
        ticks(m, 2);
        Check.t("ночью мшарики уходят", m.mobs.count(Mobs.CRITTER) == 0);
        m.mobs.clear();
        m.mobs.put(0, Mobs.SHADE, 36, FLOOR + 1, 30);
        int sx0 = m.mobs.x[0];
        ticks(m, 20);
        Check.t("сумрак плывёт к игроку медленнее шага", m.mobs.x[0] < sx0 && sx0 - m.mobs.x[0] <= 20 * Mobs.S_SPEED);
        int t = 0;
        while (m.chill == 0 && t++ < 300) {
            m.tick(0);
        }
        Check.t("сумрак коснулся (через " + t + " шагов) - озяб на 15 с", m.chill > Play.CHILL - 5 && m.msg != null
                && m.msg.indexOf("озяб") >= 0);
        // лампа между - не проходит
        Play ml = flat(true);
        ml.time = Play.DAY * 45 / 64;
        ml.mobs.clear();
        ml.change(31, FLOOR, 30, Blk.LAMP);
        ml.mobs.put(0, Mobs.SHADE, 38, FLOOR + 1, 30);
        boolean unlit = true;
        for (int i = 0; i < 600; i++) {
            ml.tick(0);
            for (int k = 0; k < Mobs.MAX; k++) {
                if (ml.mobs.kind[k] == Mobs.SHADE) {
                    unlit &= ml.w.light(ml.mobs.x[k] >> 8, ml.mobs.y[k] >> 8, ml.mobs.z[k] >> 8) == 0;
                }
            }
        }
        Check.t("лампа рядом: 30 с ночи - сумраки ни разу не в свету и не коснулись", unlit && ml.chill == 0);
        Check.t("сумрак у края света", ml.mobs.count(Mobs.SHADE) > 0);
        ml.time = Play.DAY / 4;
        ticks(ml, 2);
        Check.t("днём сумрак тает", ml.mobs.count(Mobs.SHADE) == 0);
        // ночью сами появляются, но не больше двух
        Play ns = flat(true);
        ns.time = Play.DAY * 40 / 64;
        ns.mobs.clear();
        ticks(ns, 1200);
        Check.t("ночью сумраки приходят сами (не больше 2)", ns.mobs.count(Mobs.SHADE) >= 1 && ns.mobs.count(Mobs.SHADE) <= 2
                || ns.chill > 0);

        // ---- картинка жителя в кадре и за стеной
        Render r = new Render();
        Play v = flat(true);
        v.yaw = 0;
        v.look = 0;
        v.mobs.clear();
        r.render3d(v);
        String empty = r.crc();
        v.mobs.put(0, Mobs.CRITTER, 30, FLOOR, 33);
        r.render3d(v);
        Check.t("мшарик в 3 блоках - кадр другой", !r.crc().equals(empty));
        int green = 0;
        for (int c = 26; c < 38; c++) {
            for (int row = 36; row < 60; row++) {
                int px = r.lo[c * Render.LH + row];
                if (((px >> 8) & 255) > 120 && ((px >> 8) & 255) > ((px >> 16) & 255) + 30) {
                    green++;
                }
            }
        }
        Check.t("мшарик - зелёные пиксели в середине кадра (" + green + ")", green > 10);
        for (int x = 25; x < 36; x++) {
            for (int y = FLOOR; y < FLOOR + 3; y++) {
                v.change(x, y, 32, Blk.STONE);
            }
        }
        r.render3d(v);
        String wallOnly = r.crc();
        v.mobs.clear();
        r.render3d(v);
        Check.t("за стеной мшарика не видно (кадр как без него)", r.crc().equals(wallOnly));
        Check.t("нет дыр в кадре со жителями", RenderTest.holes(r, v) == 0);

        // ---- лампа ночью светлит грань
        Play n = flat(true);
        n.time = Play.DAY * 45 / 64;
        n.yaw = 0;
        n.look = 0;
        for (int x = 20; x < 40; x++) {
            for (int y = FLOOR; y < FLOOR + 4; y++) {
                n.change(x, y, 33, Blk.STONE);
            }
        }
        r.render3d(n);
        int dark = RenderTest.avgLum(r);
        n.change(30, FLOOR + 1, 32, Blk.LAMP);
        r.render3d(n);
        int lit = RenderTest.avgLum(r);
        Check.t("ночью лампа у стены - кадр светлее (" + dark + " -> " + lit + ")", lit > dark + 30);
        Check.t("стена у лампы - из таблицы лампы (тёплая)", n.w.light(31, FLOOR + 1, 32) == 3 && n.w.light(31, FLOOR + 1, 33) == 0);
        Check.done("LifeTest");
    }

    static int count(World w, int b) {
        int n = 0;
        for (int i = 0; i < w.b.length; i++) {
            if (w.b[i] == b) {
                n++;
            }
        }
        return n;
    }
}
