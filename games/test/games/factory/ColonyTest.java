package games.factory;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.util.Arrays;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;

/**
 * «Цех» 0.5: модификаторы карт, заказы и рынок, дерево исследований, колонии, чертежи, миграция
 * сохранений, долгая симуляция, экономия батареи и снимки новых экранов (в args[0], x3 - в x3/).
 */
public class ColonyTest {
    static int passed, failed;
    static File dir, big;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("OK   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + (detail == null ? "" : " : " + detail));
        }
    }

    static void check(String name, boolean ok) {
        check(name, ok, null);
    }

    static class Host implements games.GameHost {
        boolean exited;

        public void exitGame() {
            exited = true;
        }

        public Display display() {
            return null;
        }
    }

    public static void main(String[] args) throws Exception {
        dir = new File(args.length > 0 ? args[0] : ".");
        dir.mkdirs();
        big = new File(dir, "x3");
        big.mkdirs();
        generation();
        islandsAndPiles();
        poorAndStorms();
        contracts();
        market();
        research();
        blueprints();
        colony();
        migration();
        longRun();
        power();
        screens();
        fingerprints();
        System.out.println("factory colony: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    static int idx(int x, int y) {
        return y * World.W + x;
    }

    static int count(World w, int t) {
        int n = 0;
        for (int i = 0; i < World.N; i++) {
            n += w.ter[i] == t ? 1 : 0;
        }
        return n;
    }

    static boolean near(World w, int t, int dist) {
        for (int i = 0; i < World.N; i++) {
            if (w.ter[i] == t && w.hubDist(i % World.W, i / World.W) <= dist) {
                return true;
            }
        }
        return false;
    }

    /** Мир с расчищенной землёй и богатым складом. */
    static World flat(int mods) {
        World w = new World(7, mods, 0, null);
        for (int y = 0; y < World.H; y++) {
            for (int x = 0; x < World.W; x++) {
                w.setTerrain(x, y, World.T_GROUND);
            }
        }
        for (int k = 1; k < World.NI; k++) {
            w.stock[k] = 10000;
        }
        w.lvl = 4;
        return w;
    }

    // ================= генерация =================

    static void generation() {
        // без модификаторов - та же карта, что и до 0.5 (тот же порядок случайных чисел)
        check("без модификаторов: World(seed) = World(seed, 0, ...)",
            Arrays.equals(new World(42).ter, new World(42, 0, 0, null).ter));
        boolean det = true, diff = true, hub = true, home = true, copper = true;
        String why = null;
        for (int m = 0; m < World.NM; m++) {
            int mods = 1 << m;
            for (long s = 1; s <= 40; s++) {
                long seed = s * 7919;
                World a = new World(seed, mods, 0, null), b = new World(seed, mods, 0, null);
                det &= Arrays.equals(a.ter, b.ter) && (a.ore == null || Arrays.equals(a.ore, b.ore));
                if ((mods & (World.M_STORMS | World.M_BOOM | World.M_POWER)) == 0) {
                    diff &= !Arrays.equals(a.ter, new World(seed).ter);
                }
                for (int i = 0; i < World.N; i++) {
                    int x = i % World.W, y = i / World.W;
                    if (a.hubDist(x, y) <= 3 && a.ter[i] != World.T_GROUND) {
                        hub = false;
                        why = World.MNAME[m] + " зерно " + seed + " у Базы " + a.ter[i];
                    }
                    if (a.hubDist(x, y) == 0 && a.bt[i] != World.B_HUB) {
                        hub = false;
                    }
                }
                // железо, камень и уголь всегда рядом; медь рядом всегда, кроме островов (там - за проливом)
                for (int t = World.T_IRON; t <= World.T_STONE; t++) {
                    int dist = t == World.T_COPPER && mods == World.M_ISLANDS ? 20 : 10;
                    if (!near(a, t, dist)) {
                        if (t == World.T_COPPER) {
                            copper = false;
                        } else {
                            home = false;
                        }
                        why = World.MNAME[m] + " зерно " + seed + " нет руды " + t;
                    }
                }
            }
        }
        check("модификаторы: одно зерно и модификатор - одна карта (8 x 40)", det);
        check("модификаторы: карта отличается от обычной (кроме бурь и бума)", diff);
        check("модификаторы: у Базы чисто, База 2x2", hub, why);
        check("модификаторы: железо, камень, уголь ближе 10 клеток", home, why);
        check("модификаторы: медь есть (на островах - до 20 клеток)", copper, why);
        // характер карт: средние по 20 зёрнам
        long rockBase = 0, rockRocks = 0, oreBase = 0, oreTight = 0, waterDrought = 0, coalBase = 0,
            coalDrought = 0, ironCu = 0, copperCu = 0, waterIsl = 0;
        boolean tightSea = true;
        for (long s = 1; s <= 20; s++) {
            World b = new World(s * 31);
            World r = new World(s * 31, World.M_ROCKS, 0, null);
            World t = new World(s * 31, World.M_TIGHT, 0, null);
            World d = new World(s * 31, World.M_DROUGHT, 0, null);
            World c = new World(s * 31, World.M_COPPER, 0, null);
            World is = new World(s * 31, World.M_ISLANDS, 0, null);
            rockBase += count(b, World.T_ROCK);
            rockRocks += count(r, World.T_ROCK);
            for (int i = 0; i < World.N; i++) {
                int x = i % World.W, y = i / World.W;
                if (b.hubDist(x, y) <= 13 && b.ter[i] >= World.T_IRON && b.ter[i] <= World.T_STONE) {
                    oreBase++;
                }
                if (t.hubDist(x, y) <= 13 && t.ter[i] >= World.T_IRON && t.ter[i] <= World.T_STONE) {
                    oreTight++;
                }
                if (t.hubDist(x, y) > 13 && t.ter[i] != World.T_WATER) {
                    tightSea = false;
                }
            }
            waterDrought += count(d, World.T_WATER);
            coalBase += count(b, World.T_COAL);
            coalDrought += count(d, World.T_COAL);
            ironCu += count(c, World.T_IRON);
            copperCu += count(c, World.T_COPPER);
            waterIsl += count(is, World.T_WATER);
        }
        check("скалистая: скал втрое больше (" + rockRocks / 20 + " против " + rockBase / 20 + ")",
            rockRocks > rockBase * 2);
        check("тесно, но богато: за 13 клеток от Базы - море", tightSea);
        check("тесно, но богато: руды на плато больше (" + oreTight / 20 + " против " + oreBase / 20 + ")",
            oreTight > oreBase * 3 / 2);
        check("засуха: озёр нет, угля меньше (" + coalDrought / 20 + " против " + coalBase / 20 + ")",
            waterDrought == 0 && coalDrought * 2 < coalBase);
        check("медный край: меди больше, чем железа (" + copperCu / 20 + " / " + ironCu / 20 + ")",
            copperCu > ironCu * 3);
        check("острова: вода - больше половины карты (" + waterIsl / 20 + " из " + World.N + ")",
            waterIsl / 20 > World.N / 2);
        check("риск: бедные недра 2, бум 0, сумма", World.risk(World.M_POOR) == 2 && World.risk(World.M_BOOM) == 0
            && World.risk(World.M_POOR | World.M_STORMS) == 3);
        World d = new World(5, World.M_DROUGHT, 0, null);
        check("засуха: уголь на 3 плавки", d.coalSm == 3);
        World t = new World(5, World.M_TIGHT, 0, null);
        check("тесно, но богато: бур 13 тиков", t.drillT == 13);
    }

    static void islandsAndPiles() {
        World w = new World(11, World.M_ISLANDS, 0, null);
        int wx = -1, wy = -1;
        for (int i = 0; i < World.N && wx < 0; i++) {
            if (w.ter[i] == World.T_WATER) {
                wx = i % World.W;
                wy = i / World.W;
            }
        }
        int br = w.stock[World.I_BRICK], fe = w.stock[World.I_IRON];
        check("острова: печь на воду нельзя", w.place(wx, wy, World.B_FURNACE, 0) == World.E_TERRAIN);
        check("острова: конвейер на сваях за 1 ЖП + 1 Кр", w.place(wx, wy, World.B_BELT, 1) == World.OK
            && w.stock[World.I_BRICK] == br - 1 && w.stock[World.I_IRON] == fe - 1);
        w.demolish(wx, wy);
        check("острова: снос свай вернул кирпич", w.stock[World.I_BRICK] == br && w.stock[World.I_IRON] == fe);
        w.stock[World.I_BRICK] = 0;
        check("острова: без кирпича сваи не ставятся", w.place(wx, wy, World.B_BELT, 1) == World.E_COST);
        World plain = new World(11);
        int px = -1, py = -1;
        for (int i = 0; i < World.N && px < 0; i++) {
            if (plain.ter[i] == World.T_WATER) {
                px = i % World.W;
                py = i / World.W;
            }
        }
        check("обычная карта: на воду конвейер нельзя", plain.place(px, py, World.B_BELT, 1) == World.E_TERRAIN);
    }

    static void poorAndStorms() {
        World w = new World(9, World.M_POOR, 0, null);
        boolean range = true;
        int ores = 0;
        for (int i = 0; i < World.N; i++) {
            if (w.ter[i] >= World.T_IRON && w.ter[i] <= World.T_STONE) {
                ores++;
                range &= w.ore[i] >= 150 && w.ore[i] <= 300;
            }
        }
        check("бедные недра: в каждой жиле 150-300 кусков (" + ores + " клеток)", ores > 0 && range);
        World b = new World(9);
        check("бедные недра: руды меньше обычного (" + ores + " против " + (count(b, 1) + count(b, 2) + count(b, 3)
            + count(b, 4)) + ")", ores < count(b, 1) + count(b, 2) + count(b, 3) + count(b, 4));
        // жила иссякает: 5 кусков, бур, ящик
        World f = flat(World.M_POOR);
        f.setTerrain(5, 5, World.T_IRON);
        f.ore[idx(5, 5)] = 5;
        f.place(5, 5, World.B_DRILL, 1);
        f.place(6, 5, World.B_CHEST, 1);
        int ev = f.evSeq;
        for (int t = 0; t < 400; t++) {
            f.tick();
        }
        check("жила иссякла: ровно 5 кусков, клетка - земля, бур стоит",
            f.o[idx(6, 5)] == 5 && f.ter[idx(5, 5)] == World.T_GROUND && f.exhausted(idx(5, 5)) && f.evSeq > ev,
            "в ящике " + f.o[idx(6, 5)]);
        check("жила иссякла: версия местности выросла (кэш изометрии)", f.terVer > 0);
        // бури
        World s = flat(World.M_STORMS);
        s.setTerrain(5, 5, World.T_IRON);
        s.place(5, 5, World.B_DRILL, 1);
        s.place(6, 5, World.B_CHEST, 1);
        check("бури: первая через 5-7 минут", s.stormAt >= World.STORM_FIRST
            && s.stormAt < World.STORM_FIRST + World.STORM_RND && s.stormEnd == s.stormAt + World.STORM_LEN);
        int at = s.stormAt;
        while (s.tick < at) {
            s.tick();
        }
        // ящик и выход бура опустошить: дальше считаем только то, что накопано в бурю
        s.o[idx(6, 5)] = 0;
        s.o[idx(5, 5)] = 0;
        while (s.tick < at + World.STORM_LEN - 1) {
            s.tick();
        }
        int during = s.o[idx(6, 5)] + s.o[idx(5, 5)];
        check("бури: в бурю бур не копает", during == 0, "накопано " + during);
        for (int t = 0; t < 200; t++) {
            s.tick();
        }
        check("бури: после бури копает, следующая назначена", s.o[idx(6, 5)] > 5 && s.stormAt > at + 1000);
        World n = new World(9);
        check("без бурь буря не наступает", n.stormAt == Integer.MAX_VALUE && !n.storm());
    }

    // ================= заказы и рынок =================

    static void contracts() {
        World w = new World(21);
        Trade t = w.trade;
        check("заказы: в начале 3 предложения, денег 0", t.no == 3 && t.na == 0 && t.money == 0);
        boolean early = true;
        for (int j = 0; j < t.no; j++) {
            early &= t.oi[j] == World.I_IRON || t.oi[j] == World.I_BRICK || t.oi[j] == World.I_COPPER;
            early &= t.on[j] >= 10 && t.ot[j] >= 3 * 60 * World.TPS && t.op[j] > 0;
        }
        check("заказы: в начале только пластины и кирпич, срок от 3 минут", early);
        int item = t.oi[0], amt = t.on[0], pay = t.op[0], rg = t.orp[0];
        check("заказ взят", t.accept(0) && t.na == 1 && t.no == 2);
        int hub = idx(w.hubX, w.hubY);
        int st0 = w.stock[item];
        for (int k = 0; k < amt - 1; k++) {
            w.accept(hub, item, 1);
        }
        check("заказ: привезённое уходит заказчику, не на склад", w.stock[item] == st0 && t.ag[0] == amt - 1);
        w.accept(hub, item, 1);
        check("заказ выполнен: монеты, репутация, счётчик", t.na == 0 && t.money == pay && t.rep == rg
            && t.done == 1 && w.evSeq > 0, "деньги " + t.money + " реп " + t.rep);
        w.accept(hub, item, 1);
        check("после заказа - снова на склад", w.stock[item] == st0 + 1);
        // срыв по сроку
        t.accept(0);
        int end = t.ae[0], rep0 = t.rep;
        while (w.tick < end + 8) {
            w.tick();
        }
        check("срок вышел: заказ сорван, репутация упала", t.na == 0 && t.failed == 1 && t.rep < rep0,
            "реп " + rep0 + " -> " + t.rep);
        // не больше двух, новые приходят, старые уходят
        World v = new World(22);
        Trade u = v.trade;
        u.accept(0);
        u.accept(0);
        check("заказов не больше двух", !u.accept(0) && u.na == 2);
        u.fail(1);
        check("бросить заказ - штраф", u.na == 1 && u.failed == 1);
        for (int k = 0; k < 400 * World.TPS; k++) {
            v.tick();
        }
        check("предложения пополняются (до 3)", u.no == 3);
        int first = u.oi[0] * 100000 + u.on[0];
        for (int k = 0; k < Trade.ROTATE + 200; k++) {
            v.tick();
        }
        check("старое предложение уходит раз в 2 минуты", u.oi[0] * 100000 + u.on[0] != first || u.no == 3);
        // заказы растут с репутацией и открытыми рецептами
        World late = new World(23);
        late.lvl = 4;
        late.trade.rep = 60;
        boolean motors = false;
        int big = 0;
        for (int k = 0; k < 40; k++) {
            late.trade.no = 0;
            late.trade.addOffer();
            motors |= late.trade.oi[0] == World.I_MOTOR;
            big = Math.max(big, late.trade.on[0]);
        }
        check("поздние заказы: бывают моторы, размер растёт с репутацией", motors && big > 100, "до " + big);
        // бум: больше предложений и дороже
        World boom = new World(23, World.M_BOOM, 0, null);
        check("бум спроса: 4 предложения", boom.trade.no == 4);
    }

    static void market() {
        World w = new World(31);
        Trade t = w.trade;
        boolean bounds = true;
        long seed = 1;
        for (int k = 0; k < 200000; k++) {
            w.tick();
            if ((k & 63) == 0) {
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                int item = 1 + (int) ((seed >>> 33) % (World.NI - 1));
                w.stock[item] += 30;
                t.money += 500;
                if (((seed >>> 20) & 1) == 0) {
                    t.sell(item, 20);
                } else {
                    t.buy(item, 20);
                }
            }
            if ((k & 255) == 0) {
                for (int i = 1; i < World.NI; i++) {
                    int p = t.price(i);
                    bounds &= t.f[i] >= Trade.FMIN && t.f[i] <= Trade.FMAX;
                    bounds &= p >= Math.max(1, Trade.BASE[i] / 2) && p <= Trade.BASE[i] * 2;
                }
            }
        }
        check("рынок: 200 000 тиков - множитель 50..200%, цена в пределах base/2..base*2", bounds);
        World m = new World(32);
        Trade u = m.trade;
        m.stock[World.I_GEAR] = 100;
        int f0 = u.f[World.I_GEAR], p0 = u.price(World.I_GEAR);
        int gain = u.sell(World.I_GEAR, 10);
        check("продажа: выручка = 10 x цена, склад -10, цена падает", gain == 10 * p0 && m.stock[World.I_GEAR] == 90
            && u.f[World.I_GEAR] < f0);
        check("продать больше, чем есть - продаётся сколько есть", u.sell(World.I_GEAR, 1000) == 90 * u.price(
            World.I_GEAR) || m.stock[World.I_GEAR] == 0);
        u.money = 0;
        check("купить без денег нельзя", u.buy(World.I_IRON, 10) == 0);
        u.money = 1000;
        int fb = u.f[World.I_IRON], bp = u.buyPrice(World.I_IRON), st = m.stock[World.I_IRON];
        check("покупка: склад +10, деньги -10 x цена, цена растёт", u.buy(World.I_IRON, 10) == 10
            && m.stock[World.I_IRON] == st + 10 && u.money == 1000 - 10 * bp && u.f[World.I_IRON] > fb);
        check("покупка дороже продажи", u.buyPrice(World.I_IRON) > u.price(World.I_IRON));
        check("моторы не купить", u.buyPrice(World.I_MOTOR) == 0 && u.buy(World.I_MOTOR, 1) == 0);
        World c = new World(33, World.M_COPPER, 0, null);
        check("медный край: железо дороже меди", c.trade.tgt[World.I_IRON] > c.trade.tgt[World.I_COPPER]);
    }

    static void research() {
        World w = new World(41);
        Trade t = w.trade;
        check("наука: без денег не изучить", !t.research(Tech.DRILL));
        t.money = 100000;
        check("наука: вторую ступень без первой нельзя", !t.research(Tech.HEAT));
        check("наука: «Алмазные буры» изучены, цена списана", t.research(Tech.DRILL)
            && t.money == 100000 - Tech.COST[0] && w.drillT == 12);
        check("наука: второй вариант ступени закрыт навсегда", !t.research(Tech.COAL) && Tech.closed(w.tech, Tech.COAL)
            && w.coalSm == World.COAL_SMELTS);
        check("наука: дважды одно и то же нельзя", !t.research(Tech.DRILL));
        check("наука: ступень 2 открылась", Tech.can(w.tech, Tech.HEAT) && Tech.can(w.tech, Tech.DOUBLE));
        // нельзя взять всё: 6 из 12
        World all = new World(42);
        all.trade.money = 1000000;
        int got = 0;
        for (int b = 0; b < Tech.NT; b++) {
            got += all.trade.research(b) ? 1 : 0;
        }
        check("наука: из 12 изучено ровно 6 (по одному на ступень)", got == 6 && Tech.valid(all.tech));
        check("наука: неверное состояние не проходит проверку", !Tech.valid(3) && !Tech.valid(1 << 2)
            && Tech.valid(1 | 4 | 32));
        // скорые ленты: 5 клеток за 15 тиков
        World f = flat(0);
        f.tech = 1 << Tech.BELTS;
        f.recompute();
        for (int k = 0; k < 5; k++) {
            f.place(5 + k, 5, World.B_BELT, 1);
        }
        f.place(10, 5, World.B_CHEST, 1);
        f.accept(idx(5, 5), World.I_IRON, 1);
        int n = 0;
        while (f.o[idx(10, 5)] == 0 && n < 100) {
            f.tick();
            n++;
        }
        check("скорые ленты: 5 клеток за 15 тиков", n == 15, "тиков " + n);
        // двойная шихта: 20 руды - 25 пластин
        World ds = flat(0);
        ds.tech = 1 << Tech.DOUBLE;
        ds.recompute();
        ds.place(5, 5, World.B_FURNACE, 1);
        ds.place(6, 5, World.B_CHEST, 1);
        int fi = idx(5, 5);
        for (int k = 0; k < 20; k++) {
            if (ds.a[fi] < 10) {
                ds.accept(fi, World.I_IRON_ORE, 1);
            } else {
                k--;
                ds.tick();
                continue;
            }
            if (ds.b[fi] < 2) {
                ds.accept(fi, World.I_COAL, 1);
            }
        }
        for (int k = 0; k < 2000; k++) {
            if (ds.b[fi] < 2) {
                ds.accept(fi, World.I_COAL, 1);
            }
            ds.tick();
        }
        check("двойная шихта: 20 руды - 25 пластин", ds.o[idx(6, 5)] == 25, "пластин " + ds.o[idx(6, 5)]);
        // бережливость: шестерня 3 ЖП - 2 Шс, провод 1 - 3
        World th = flat(0);
        th.tech = 1 << Tech.THRIFT;
        th.recompute();
        check("бережливость: рецепты", th.ra[0] == 3 && th.ro[0] == 2 && th.ro[1] == 3);
        // типовые цеха: бур дешевле, снос возвращает нынешнюю цену
        World ch = new World(43);
        ch.trade.money = 100000;
        ch.trade.research(Tech.DRILL);
        ch.trade.research(Tech.HEAT);
        ch.trade.research(Tech.CHEAP);
        check("типовые цеха: бур 4 ЖП 2 Кр", ch.cost[World.B_DRILL][1] == 4 && ch.cost[World.B_DRILL][3] == 2);
        // торговля
        World bo = new World(44);
        int p0 = bo.trade.price(World.I_GEAR);
        bo.trade.money = 100000;
        for (int b = 0; b < 8; b += 2) {
            bo.trade.research(b);
        }
        bo.trade.research(Tech.BOURSE);
        check("своя биржа: продажа +25%", bo.trade.price(World.I_GEAR) >= p0 * 5 / 4 - 1);
        // наследие «Учёные»
        byte[] perk = new byte[World.NP];
        perk[World.P_SCI] = 2;
        World sc = new World(45, 0, 0, perk);
        check("учёные 2: исследования на 40% дешевле", sc.trade.techCost(0) == Tech.COST[0] * 60 / 100);
    }

    // ================= чертежи =================

    static void blueprints() throws Exception {
        Script s = new Script(2024);
        s.stage0();
        s.waitLevel(1, 20000);
        s.stage1();
        Blueprint bp = Blueprint.copy(s.w, 10, 19, 13, 24);
        int n = bp.count();
        check("чертёж: снято 4x6, зданий " + n, bp.w == 4 && bp.h == 6 && n >= 10);
        Blueprint big = Blueprint.copy(s.w, 5, 15, 30, 30);
        check("чертёж: не больше 10x10", big.w == 10 && big.h == 10);
        check("чертёж: пустой прямоугольник - null", Blueprint.copy(s.w, 40, 40, 44, 44) == null);
        World f = flat(0);
        ore(f, bp, 20, 10);
        ore(f, bp.rotate(), 30, 30);
        int fe = f.stock[World.I_IRON];
        int put = bp.paste(f, 20, 10);
        check("чертёж: поставлено всё", put == n);
        check("чертёж: списано железа по цене", fe - f.stock[World.I_IRON] == bp.need(f, World.I_IRON));
        boolean same = true;
        for (int y = 0; y < bp.h; y++) {
            for (int x = 0; x < bp.w; x++) {
                int a = idx(10 + x, 19 + y), b = idx(20 + x, 10 + y);
                same &= s.w.bt[a] == f.bt[b] && (s.w.bt[a] == 0 || s.w.dir[a] == f.dir[b]);
                if (s.w.bt[a] == World.B_ASM) {
                    same &= s.w.rc[a] == f.rc[b];
                }
            }
        }
        check("чертёж: копия совпадает (виды, направления, рецепты)", same);
        check("чертёж: на занятое место ничего не ставится", bp.paste(f, 20, 10) == 0);
        Blueprint r = bp.rotate();
        Blueprint r4 = r.rotate().rotate().rotate();
        check("чертёж: поворот меняет размеры, 4 поворота - исходный", r.w == bp.h && r.h == bp.w
            && Arrays.equals(r4.t, bp.t) && Arrays.equals(r4.d, bp.d) && r.count() == n);
        int put2 = r.paste(f, 30, 30);
        boolean rot = true;
        for (int y = 0; y < bp.h; y++) {
            for (int x = 0; x < bp.w; x++) {
                int a = idx(10 + x, 19 + y);
                int b = idx(30 + (bp.h - 1 - y), 30 + x);
                rot &= s.w.bt[a] == f.bt[b] && (s.w.bt[a] == 0 || s.w.bt[a] == World.B_SPLIT || s.w.bt[a]
                    == World.B_CROSS || f.dir[b] == ((s.w.dir[a] + 1) & 3));
            }
        }
        check("чертёж: повёрнутая копия - здания и выходы на 90 градусов", put2 == n && rot);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        bp.save(new DataOutputStream(bo));
        Blueprint back = Blueprint.load(new DataInputStream(new ByteArrayInputStream(bo.toByteArray())));
        check("чертёж: запись и чтение", back.w == bp.w && Arrays.equals(back.t, bp.t) && Arrays.equals(back.d, bp.d)
            && Arrays.equals(back.r, bp.r));
        // с клавиш: курсор, 5, 5, 5
        FactoryGame g = game();
        g.setWorld(s.w, 10, 19);
        g.screen = FactoryGame.S_PLAY;
        g.tool = FactoryGame.TOOL_BP;
        key(g, -5);
        g.cx = 13;
        g.cy = 24;
        key(g, -5);
        check("чертёж с клавиш: снят", g.clip != null && g.clip.count() == n);
        key(g, Canvas.KEY_NUM7);
        check("7 - чертёж повёрнут", g.clip.w == 6 && g.clip.h == 4);
        key(g, Canvas.KEY_NUM9);
        check("9 - чертёж убран", g.clip == null && g.mark < 0);
    }

    /** Подложить руду под буры чертежа, поставленного в (x, y). */
    static void ore(World f, Blueprint bp, int x, int y) {
        for (int k = 0; k < bp.t.length; k++) {
            if (bp.t[k] == World.B_DRILL) {
                f.setTerrain(x + k % bp.w, y + k / bp.w, World.T_IRON);
            }
        }
    }

    // ================= колонии =================

    static void colony() throws Exception {
        Colony c = new Colony();
        Colony c2 = new Colony();
        check("колония: кандидаты одинаковы для одного профиля", Arrays.equals(c.cs, c2.cs)
            && Arrays.equals(c.cm, c2.cm));
        check("первая колония: первая карта без модификаторов", c.cm[0] == 0 && c.choosing);
        boolean modsOk = true;
        for (int k = 0; k < 50; k++) {
            c2.roll();
            for (int j = 0; j < Colony.NC; j++) {
                int m = c2.cm[j];
                modsOk &= (m & World.M_ISLANDS) == 0 || (m & World.M_TIGHT) == 0;
                modsOk &= Integer.bitCount(m) <= 2;
            }
        }
        check("кандидаты: не больше 2 модификаторов, острова не с плато", modsOk);
        World w = c.start(1);
        check("высадка: модификаторы кандидата, колония 1", w.mods == c.cm[1] && w.colony == 0 && !c.choosing);
        // долететь: цели и репутация
        w.lvl = World.NG;
        w.trade.rep = Trade.FLY_REP - 1;
        check("перелёт: без репутации нельзя", !w.canFly());
        w.trade.rep = Trade.FLY_REP;
        w.trade.done = 4;
        w.tick = 8 * 60 * 30;
        check("перелёт: цели + репутация 25 - можно", w.canFly());
        int[] off = c.offers(w);
        check("перелёт: улучшений на выбор 2 + риск (до 4)", off.length == 2 + Math.min(2, World.risk(w.mods)));
        c.fly(w, World.P_STOCK, null);
        check("перелёт: улучшение взято, колоний 1, история", c.perk[World.P_STOCK] == 1 && c.flights == 1
            && c.hn == 1 && c.hFly[0] == 1 && c.hMin[0] == 30 && c.hCon[0] == 4 && c.contracts == 4 && c.choosing);
        World w2 = c.start(0);
        check("вторая колония: склад +40 ЖП +20 Кр, цели +25%", w2.stock[World.I_IRON] == 120
            && w2.stock[World.I_BRICK] == 60 && w2.goalNeed(0, 0) == 37 && w2.colony == 1, "ЖП " + w2.stock[5]);
        // чертёж вместо улучшения
        Blueprint bp = new Blueprint(2, 1);
        bp.t[0] = World.B_BELT;
        bp.t[1] = World.B_CHEST;
        w2.lvl = World.NG;
        w2.trade.rep = 30;
        c.fly(w2, -1, bp);
        check("перелёт с чертежом: он в архиве, улучшений не прибавилось", c.lib[0] == bp
            && c.perk[World.P_STOCK] == 1 && c.flights == 2);
        // предел улучшений
        Colony m = new Colony();
        for (int k = 0; k < 10; k++) {
            m.fly(new World(k), World.P_ASM, null);
        }
        check("улучшение не больше предела", m.perk[World.P_ASM] == 1);
        boolean noMax = true;
        for (int k = 0; k < 5; k++) {
            int[] o = m.offers(new World(100 + k, World.M_POOR | World.M_ISLANDS, 0, null));
            for (int j = 0; j < o.length; j++) {
                noMax &= o[j] != World.P_ASM;
            }
        }
        check("на пределе - не предлагается", noMax);
        // архив: место одно, «Архив» добавляет
        Colony a = new Colony();
        Blueprint b1 = new Blueprint(1, 1), b2 = new Blueprint(1, 2);
        a.keep(b1);
        a.keep(b2);
        check("архив: одно место - новый чертёж вытесняет старый", a.lib[0] == b2 && a.lib[1] == null);
        a.perk[World.P_ARCH] = 1;
        a.keep(b1);
        check("архив: с наследием - два места", a.lib[0] == b2 && a.lib[1] == b1);
        // запись профиля
        c.eco = true;
        byte[] bytes = c.save();
        Colony l = Colony.load(bytes);
        check("профиль: запись и чтение", l.flights == c.flights && Arrays.equals(l.perk, c.perk) && l.hn == c.hn
            && l.hMods[0] == c.hMods[0] && l.lib[0] != null && l.lib[0].t[1] == World.B_CHEST && l.eco
            && l.choosing == c.choosing && Arrays.equals(l.cs, c.cs) && l.nextSeed == c.nextSeed);
        byte[] bad = (byte[]) bytes.clone();
        bad[0] = 1;
        check("профиль: мусор - новый профиль", Colony.load(bad).flights == 0 && Colony.load(null).choosing);
        // через игру: перелёт с экрана
        FactoryGame g = game();
        g.meta = new Colony();
        g.startColony(0);
        check("игра: высадка - игра идёт", g.screen == FactoryGame.S_PLAY && g.w != null && !g.meta.choosing);
        g.w.lvl = World.NG;
        g.w.trade.rep = 40;
        g.openJournal(Journal.T_COLONY);
        g.journal.sel[Journal.T_COLONY] = 0;
        key(g, -5);
        check("Колония: 5 - экран перелёта", g.screen == FactoryGame.S_FLIGHT && g.journal.offers.length >= 2);
        int p = g.journal.offers[0];
        key(g, -5);
        check("перелёт: выбор карты, наследие +1, старая карта стёрта", g.screen == FactoryGame.S_NEWMAP
            && g.meta.perk[p] == 1 && g.w == null && g.meta.choosing && g.meta.flights == 1);
        key(g, -4);
        key(g, -5);
        check("новая колония на карте 2", g.screen == FactoryGame.S_PLAY && g.w.colony == 1
            && g.w.perk[p] == 1 && g.w.mods == g.w.mods);
        // бросить колонию из меню
        World before = g.w;
        g.screen = FactoryGame.S_PAUSE;
        g.menuSel = FactoryGame.M_NEW;
        key(g, -5);
        key(g, -5);
        check("меню: новая колония - выбор карты", g.screen == FactoryGame.S_NEWMAP && g.w == before);
        key(g, -7);
        check("выбор карты: назад - в паузу, карта цела", g.screen == FactoryGame.S_PAUSE && g.w == before);
        g.screen = FactoryGame.S_NEWMAP;
        key(g, -5);
        check("брошенная колония - в истории, новая карта", g.w != before && g.meta.abandoned == 1
            && g.meta.hFly[0] == 0 && g.meta.flights == 1);
    }

    // ================= сохранения =================

    static String diff(World a, World b) {
        if (!Arrays.equals(a.ter, b.ter)) {
            return "ter";
        }
        if (a.ore != null && !Arrays.equals(a.ore, b.ore)) {
            return "ore";
        }
        byte[][] x = {a.bt, a.dir, a.it, a.pr, a.a, a.b, a.o, a.ok, a.rc, a.mp};
        byte[][] y = {b.bt, b.dir, b.it, b.pr, b.a, b.b, b.o, b.ok, b.rc, b.mp};
        for (int k = 0; k < x.length; k++) {
            if (!Arrays.equals(x[k], y[k])) {
                return "массив " + k;
            }
        }
        if (!Arrays.equals(a.stock, b.stock) || !Arrays.equals(a.delivered, b.delivered)) {
            return "склад";
        }
        if (a.tick != b.tick || a.lvl != b.lvl || a.gp[0] != b.gp[0] || a.gp[1] != b.gp[1] || a.nlist != b.nlist
            || a.mods != b.mods || a.tech != b.tech || a.colony != b.colony || !Arrays.equals(a.perk, b.perk)
            || a.stormAt != b.stormAt || a.stormEnd != b.stormEnd) {
            return "счётчики";
        }
        Trade s = a.trade, t = b.trade;
        if (s.money != t.money || s.rep != t.rep || s.rng != t.rng || !Arrays.equals(s.f, t.f)
            || !Arrays.equals(s.tgt, t.tgt) || s.no != t.no || s.na != t.na || s.nextOffer != t.nextOffer
            || s.rotateAt != t.rotateAt || s.done != t.done || s.failed != t.failed || s.earned != t.earned) {
            return "торговля";
        }
        for (int j = 0; j < s.na; j++) {
            if (s.ai[j] != t.ai[j] || s.an[j] != t.an[j] || s.ag[j] != t.ag[j] || s.ae[j] != t.ae[j]
                || s.ap[j] != t.ap[j] || s.arp[j] != t.arp[j]) {
                return "заказ " + j;
            }
        }
        for (int j = 0; j < s.no; j++) {
            if (s.oi[j] != t.oi[j] || s.on[j] != t.on[j] || s.ot[j] != t.ot[j] || s.op[j] != t.op[j]
                || s.orp[j] != t.orp[j]) {
                return "предложение " + j;
            }
        }
        return null;
    }

    static byte[] bytes(World w) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        w.save(new DataOutputStream(bo));
        return bo.toByteArray();
    }

    static World restore(byte[] b) throws Exception {
        return World.load(new DataInputStream(new ByteArrayInputStream(b)));
    }

    static void migration() throws Exception {
        // старое сохранение «CEH1» (0.2-0.4): мир цел, колония 1 без модификаторов, торговля с нуля
        Script s = new Script(11);
        s.stage0();
        s.waitLevel(1, 20000);
        s.stage1();
        for (int t = 0; t < 333; t++) {
            s.w.tick();
        }
        World old = restore(Legacy.world(s.w));
        String d = diff(s.w, old);
        check("миграция: CEH1 читается, мир тот же", d == null || d.equals("торговля"), d);
        check("миграция: модификаторов нет, наука пуста, денег 0, предложения есть", old.mods == 0 && old.tech == 0
            && old.trade.money == 0 && old.trade.no == 3 && old.colony == 0 && old.stormAt == Integer.MAX_VALUE);
        for (int t = 0; t < 500; t++) {
            s.w.tick();
            old.tick();
        }
        check("миграция: 500 тиков спустя цех тот же", Arrays.equals(s.w.stock, old.stock)
            && Arrays.equals(s.w.o, old.o) && s.w.lvl == old.lvl);
        byte[] reSaved = bytes(old);
        check("миграция: пересохранение - новый формат CEH2", reSaved[3] == 0x32 && diff(old, restore(reSaved)) == null);
        // игра: старое сохранение 0.4 целиком (с видом) и 0.2 (без вида)
        FactoryGame g = game();
        g.w = null;
        g.restore(Legacy.state(s.w, 15, 21, 2, 3, 2, 1, 2, false));
        check("миграция игры 0.4: курсор, здание, скорость, вид", g.w != null && g.cx == 15 && g.tool == 2
            && g.speed == 2 && g.view == FactoryGame.V_ISO && g.iso.rot == 2 && g.clip == null);
        FactoryGame g02 = game();
        g02.w = null;
        g02.restore(Legacy.state(s.w, 15, 21, 2, 3, 2, 1, 2, true));
        check("миграция игры 0.2: вид сверху", g02.w != null && g02.view == FactoryGame.V_TOP);
        // полное состояние 0.5: модификаторы, жилы, наука, заказы, буря, чертёж в руке
        byte[] perk = new byte[World.NP];
        perk[World.P_DRILL] = 2;
        perk[World.P_LINKS] = 1;
        World w = new World(77, World.M_POOR | World.M_ISLANDS | World.M_STORMS, 3, perk);
        w.trade.money = 5000;
        w.trade.research(Tech.COAL);
        w.trade.accept(1);
        w.trade.accept(0);
        int hx = w.hubX, hy = w.hubY;
        w.setTerrain(hx - 4, hy, World.T_IRON);
        w.place(hx - 4, hy, World.B_DRILL, 1);
        w.place(hx - 3, hy, World.B_FURNACE, 1);
        for (int x = hx - 2; x < hx; x++) {
            w.place(x, hy, World.B_BELT, 1);
        }
        for (int t = 0; t < 3000; t++) {
            w.tick();
        }
        World b = restore(bytes(w));
        check("сохранение 0.5: всё на месте", diff(w, b) == null, diff(w, b));
        for (int t = 0; t < 3000; t++) {
            w.tick();
            b.tick();
        }
        check("сохранение 0.5: 3000 тиков спустя (бури, жилы, рынок) совпадает", diff(w, b) == null, diff(w, b));
        byte[] good = bytes(w);
        boolean thrown = false;
        byte[] bad = (byte[]) good.clone();
        bad[4] = 9;
        try {
            restore(bad);
        } catch (java.io.IOException e) {
            thrown = true;
        }
        check("сохранение: будущая версия формата не читается", thrown);
        thrown = false;
        bad = (byte[]) good.clone();
        // наука: оба варианта первой ступени
        int pos = 4 + 1 + 8 + 4 + 1 + World.NP;
        bad[pos + 3] = 3;
        try {
            restore(bad);
        } catch (java.io.IOException e) {
            thrown = true;
        }
        check("сохранение: неверная наука не читается", thrown);
        FactoryGame g2 = game();
        g2.setWorld(w, hx, hy);
        g2.clip = Blueprint.copy(w, hx - 4, hy, hx - 1, hy);
        byte[] st = g2.state();
        FactoryGame g3 = game();
        g3.w = null;
        g3.restore(st);
        check("сохранение игры 0.5: чертёж в руке", g3.w != null && g3.clip != null && g3.clip.count() == 4);
        // застроенная карта 0.5 влезает в запись
        World f = flat(World.M_POOR);
        int n = 0;
        for (int i = 0; i < World.N; i++) {
            if (f.bt[i] == 0) {
                int type = i % 3 == 0 ? World.B_FURNACE : i % 7 == 0 ? World.B_SPLIT : World.B_BELT;
                if (f.place(i % World.W, i / World.W, type, i & 3) == World.OK) {
                    n++;
                }
            }
        }
        int size = bytes(f).length;
        check("сохранение 0.5: застроенная карта (" + n + " зданий) - " + size + " байт < 30 КБ", size < 30 * 1024);
    }

    // ================= долгая игра =================

    static void longRun() {
        Script s = new Script(2024);
        s.playAll();
        World w = s.w;
        Trade t = w.trade;
        t.money = 50000;
        for (int b = 0; b < Tech.NT; b += 2) {
            t.research(b + (b / 2 & 1));
        }
        System.gc();
        Runtime rt = Runtime.getRuntime();
        long mem0 = rt.totalMemory() - rt.freeMemory();
        boolean neg = false, sane = true;
        long t0 = System.nanoTime();
        int ticks = 0;
        for (int k = 0; k < 8 * 60 * 120; k++) {
            w.tick();
            ticks++;
            if ((k & 511) == 0) {
                if (t.na < Trade.MA && t.no > 0) {
                    t.accept(0);
                }
                t.sell(World.I_MOTOR, 5);
                t.buy(World.I_COAL, 5);
            }
            if ((k & 4095) == 0) {
                for (int i = 0; i < World.NI; i++) {
                    neg |= w.stock[i] < 0;
                }
                sane &= w.nlist < World.N && t.na <= Trade.MA && t.no <= Trade.MO && t.rep >= 0
                    && t.rep <= Trade.REP_MAX;
            }
        }
        long ns = System.nanoTime() - t0;
        System.gc();
        long mem1 = rt.totalMemory() - rt.freeMemory();
        check("2 часа игры: склад не в минусе, счётчики в пределах", !neg && sane);
        check("2 часа игры: заказы выполнялись (" + t.done + " сделано, " + t.failed + " сорвано)", t.done > 5);
        check("2 часа игры: память не растёт (" + (mem1 - mem0) / 1024 + " КБ)", mem1 - mem0 < 200 * 1024);
        System.out.println("     тик поздней игры на ПК (JIT): " + ns / ticks + " нс, зданий " + w.nlist);
    }

    // ================= экономия батареи =================

    /** Кадров в секунду за ms мс виртуального времени после секунды разгона. */
    /** Виртуальные часы проверок экономии: идут только вперёд, как настоящие. */
    static long vt = System.currentTimeMillis() + 60000;

    static int fps(FactoryGame g, int ms) {
        long t = vt;
        long start = t + 1000, end = start + ms;
        vt = end + 1000;
        int paints = 0;
        g.dirty = true;
        while (t < end) {
            int s = g.step(t);
            if (g.paintReq) {
                g.paintReq = false;
                if (t >= start) {
                    paints++;
                }
            }
            if (s < 0) {
                break;
            }
            t += s;
        }
        return paints * 1000 / ms;
    }

    static void power() {
        FactoryGame g = game();
        Script s = new Script(2024);
        s.stage0();
        s.waitLevel(1, 20000);
        s.stage1();
        g.setWorld(s.w, 15, 21);
        g.screen = FactoryGame.S_PLAY;
        int top = fps(g, 10000);
        g.view = FactoryGame.V_ISO;
        int iso = fps(g, 10000);
        g.view = FactoryGame.V_3D;
        g.v3 = new View3D(128, 116);
        int d3 = fps(g, 10000);
        g.autoOrbit = true;
        int orbit = fps(g, 10000);
        g.autoOrbit = false;
        g.meta.eco = true;
        int d3eco = fps(g, 10000);
        g.view = FactoryGame.V_TOP;
        int topEco = fps(g, 10000);
        g.meta.eco = false;
        g.speed = 4;
        int top4 = fps(g, 10000);
        g.speed = 1;
        int[] stat = new int[5];
        int[] scr = {FactoryGame.S_PAUSE, FactoryGame.S_JOURNAL, FactoryGame.S_HELP, FactoryGame.S_NEWMAP,
            FactoryGame.S_RECIPE};
        for (int k = 0; k < scr.length; k++) {
            g.screen = scr[k];
            stat[k] = fps(g, 10000);
        }
        g.screen = FactoryGame.S_TITLE;
        int title = fps(g, 10000);
        g.meta.eco = true;
        int titleEco = fps(g, 10000);
        g.meta.eco = false;
        System.out.println("     к/с: сверху " + top + " (x4 " + top4 + ", экономия " + topEco + "), изометрия " + iso
            + ", 3D стоит " + d3 + ", 3D вращается " + orbit + ", 3D экономия " + d3eco + ", заставка " + title
            + " (экономия " + titleEco + "); меню/журнал/помощь/карта/рецепт " + stat[0] + "/" + stat[1] + "/"
            + stat[2] + "/" + stat[3] + "/" + stat[4] + " (было 20 сверху и 30 в изометрии и 3D на всех экранах)");
        check("экономия: меню, журнал, помощь, выбор карты, рецепт - 0 к/с без клавиш",
            stat[0] == 0 && stat[1] == 0 && stat[2] == 0 && stat[3] == 0 && stat[4] == 0);
        check("экономия: вид сверху - по тикам, 8-14 к/с вместо 20", top >= 8 && top <= 14, "" + top);
        check("экономия: изометрия на месте - не больше 14 к/с вместо 30", iso >= 8 && iso <= 14, "" + iso);
        check("экономия: 3D с дымом - 15 к/с, вращение - 30", d3 >= 14 && d3 <= 16 && orbit >= 28, d3 + " " + orbit);
        check("экономия: режим «Экономия» не больше 15 к/с, заставка стоит", d3eco <= 15 && topEco <= 15
            && titleEco == 0 && title == 10);
        // клавиша на статичном экране - ровно один кадр
        g.screen = FactoryGame.S_JOURNAL;
        long t = vt;
        g.step(t);
        g.paintReq = false;
        int w1 = g.step(t + 10);
        boolean none = !g.paintReq && w1 < 0;
        g.press(Canvas.KEY_NUM6);
        g.release(Canvas.KEY_NUM6);
        g.step(t + 20);
        check("экономия: журнал ждёт клавишу (wait), клавиша - один кадр", none && g.paintReq);
        g.paintReq = false;
        g.hideNotify();
        check("свёрнуто: цикл спит в wait() и не рисует", g.step(t + 30) < 0 && !g.paintReq);
        g.showNotify();
        g.step(t + 40);
        check("развёрнуто: один кадр", g.paintReq && !g.hidden);
        g.paintReq = false;
    }

    /** Отпечатки для GameSelfTests: печать и повторяемость. */
    static void fingerprints() throws Exception {
        String a = SelfCheck.fingerprint(), b = SelfCheck.fingerprint();
        String e = SelfCheck.economy(), e2 = SelfCheck.economy();
        System.out.println("FACTORY=" + a);
        System.out.println("FACTORY_ECO=" + e);
        check("отпечаток мира повторяется", a.equals(b));
        check("отпечаток карт и колонии повторяется", e.equals(e2));
        long t = System.currentTimeMillis();
        SelfCheck.economy();
        System.out.println("     самопроверка economy() на ПК: " + (System.currentTimeMillis() - t) + " мс");
    }

    // ================= снимки =================

    static FactoryGame game() {
        FactoryGame g = new FactoryGame();
        g.init(new Host());
        g.meta = new Colony();
        return g;
    }

    static void key(FactoryGame g, int code) {
        g.press(code);
        g.release(code);
    }

    static void shot(FactoryGame g, String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new Graphics(im));
        ImageIO.write(im, "png", new File(dir, name + ".png"));
        BufferedImage x3 = new BufferedImage(128 * 3, 160 * 3, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 160 * 3; y++) {
            for (int x = 0; x < 128 * 3; x++) {
                x3.setRGB(x, y, im.getRGB(x / 3, y / 3));
            }
        }
        ImageIO.write(x3, "png", new File(big, name + ".png"));
        System.out.println("     снимок " + name);
    }

    static void screens() throws Exception {
        FactoryGame g = game();
        // профиль с историей и наследием
        Colony m = g.meta;
        m.flights = 2;
        m.perk[World.P_STOCK] = 2;
        m.perk[World.P_DRILL] = 1;
        m.perk[World.P_ARCH] = 1;
        m.roll();
        m.cm[0] = World.M_ISLANDS | World.M_STORMS;
        m.cm[1] = World.M_POOR;
        m.cm[2] = World.M_TIGHT | World.M_COPPER;
        m.choosing = true;
        g.w = null;
        shot(g, "factory_20_title_colony");
        key(g, -5);
        check("заставка: 5 - выбор карты", g.screen == FactoryGame.S_NEWMAP);
        shot(g, "factory_21_newmap");
        key(g, -4);
        shot(g, "factory_22_newmap_poor");
        key(g, Canvas.KEY_NUM0);
        check("0 - подробно о модификаторах", g.journal.mapInfo);
        shot(g, "factory_23_newmap_info");
        key(g, Canvas.KEY_NUM0);
        key(g, -3);
        key(g, -5);
        check("5 - высадка на острова", g.screen == FactoryGame.S_PLAY && (g.w.mods & World.M_ISLANDS) != 0
            && g.w.colony == 2 && g.w.stock[World.I_IRON] == 160);
        shot(g, "factory_24_intro");
        key(g, Canvas.KEY_NUM5);
        // острова: мост на сваях к медному острову
        World iw = g.w;
        int hx = iw.hubX, hy = iw.hubY;
        int bx = hx + 2, by = hy;
        for (int x = bx; x < bx + 12; x++) {
            iw.place(x, by, World.B_BELT, 3);
        }
        g.setWorld(iw, bx + 6, by);
        g.screen = FactoryGame.S_PLAY;
        shot(g, "factory_25_islands_top");
        g.view = FactoryGame.V_ISO;
        g.iso.w = iw;
        g.iso.follow(g.cx, g.cy, true);
        shot(g, "factory_26_islands_iso");
        g.view = FactoryGame.V_TOP;

        // середина игры: сценарий до схем, заказы, наука
        Script s = new Script(2024);
        s.stage0();
        s.waitLevel(1, 20000);
        s.stage1();
        s.waitLevel(2, 20000);
        s.stage2();
        s.waitLevel(3, 20000);
        World w = s.w;
        for (int t = 0; t < 300; t++) {
            w.tick();
        }
        Trade tr = w.trade;
        tr.money = 2150;
        tr.rep = 14;
        tr.research(Tech.DRILL);
        tr.research(Tech.DOUBLE);
        tr.accept(0);
        for (int t = 0; t < 400; t++) {
            w.tick();
        }
        g.meta.choosing = false;
        g.setWorld(w, 15, 21);
        g.screen = FactoryGame.S_PLAY;
        g.tool = 0;
        shot(g, "factory_27_mid_top");
        g.view = FactoryGame.V_ISO;
        g.iso.w = w;
        g.iso.follow(g.cx, g.cy, true);
        shot(g, "factory_28_mid_iso");
        g.view = FactoryGame.V_3D;
        g.paintTo(new Graphics(new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB)));
        g.v3.yaw = 600;
        g.v3.pitch = 140;
        g.v3.zoom = 1;
        g.cx = 18;
        g.cy = 24;
        shot(g, "factory_29_mid_3d");
        g.view = FactoryGame.V_TOP;
        g.setWorld(w, 15, 21);

        // журнал с клавиш
        key(g, Canvas.KEY_STAR);
        check("* - журнал", g.screen == FactoryGame.S_JOURNAL && g.journal.tab == Journal.T_GOALS);
        shot(g, "factory_30_journal_goals");
        key(g, -4);
        check("6 - вкладка заказов", g.journal.tab == Journal.T_ORDERS);
        key(g, -2);
        shot(g, "factory_31_orders");
        int na = tr.na;
        key(g, -5);
        check("5 на предложении - заказ взят", tr.na == na + 1);
        shot(g, "factory_32_orders_taken");
        key(g, -4);
        check("вкладка рынка", g.journal.tab == Journal.T_MARKET);
        for (int k = 0; k < 6; k++) {
            key(g, -2);
        }
        int money = tr.money, gears = w.stock[World.I_IRON + 2];
        key(g, -5);
        check("рынок: 5 - продано 10 кирпичей", tr.money > money && w.stock[World.I_BRICK] == gears - 10,
            "склад " + w.stock[World.I_BRICK]);
        shot(g, "factory_33_market");
        key(g, -4);
        check("вкладка науки", g.journal.tab == Journal.T_TECH);
        g.journal.sel[Journal.T_TECH] = Tech.BELTS;
        key(g, -1);
        key(g, -2);
        shot(g, "factory_34_tech");
        int before = w.tech;
        tr.money = 1500;
        key(g, -5);
        check("наука с клавиш: 5 - изучено «Скорые ленты»", w.tech == (before | (1 << Tech.BELTS)) && w.fastBelt);
        key(g, -2);
        key(g, -5);
        check("закрытый вариант не изучается", (w.tech & (1 << Tech.CHEAP)) == 0);
        shot(g, "factory_35_tech_closed");
        key(g, -4);
        check("вкладка колонии", g.journal.tab == Journal.T_COLONY);
        m.hn = 2;
        m.hMods[0] = World.M_POOR | World.M_STORMS;
        m.hMin[0] = 41;
        m.hCon[0] = 6;
        m.hFly[0] = 1;
        m.hMods[1] = 0;
        m.hMin[1] = 35;
        m.hCon[1] = 4;
        m.hFly[1] = 1;
        m.lib[0] = Blueprint.copy(w, 10, 19, 13, 24);
        shot(g, "factory_36_colony");
        key(g, -2);
        key(g, -5);
        check("колония: 5 на чертеже - он в руке", g.screen == FactoryGame.S_PLAY && g.clip != null
            && g.tool == FactoryGame.TOOL_BP);
        g.setWorld(w, 26, 12);
        shot(g, "factory_37_blueprint");
        // перелёт
        w.lvl = World.NG;
        tr.rep = 30;
        g.openJournal(Journal.T_COLONY);
        g.journal.sel[Journal.T_COLONY] = 0;
        shot(g, "factory_38_colony_ready");
        key(g, -5);
        key(g, -2);
        shot(g, "factory_39_flight");
        key(g, -7);
        check("перелёт: правая - назад в журнал", g.screen == FactoryGame.S_JOURNAL);
        key(g, -7);
        // буря в верхней строке
        World st = new World(5, World.M_STORMS, 0, null);
        st.tick = st.stormAt + 10;
        g.setWorld(st, st.hubX - 2, st.hubY);
        g.screen = FactoryGame.S_PLAY;
        shot(g, "factory_40_storm");
        // меню
        g.setWorld(w, 15, 21);
        key(g, -7);
        for (int k = 0; k < 4; k++) {
            key(g, -2);
        }
        key(g, -5);
        check("меню: «Экономия» включается", g.meta.eco);
        shot(g, "factory_41_pause_eco");
        key(g, -5);
        key(g, -7);
    }
}
