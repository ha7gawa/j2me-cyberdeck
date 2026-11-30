package games.rogue;

import java.awt.image.BufferedImage;
import java.util.Hashtable;

/** Снимки главных экранов (128x160) в папку args[0]; в args[0]/x3 - они же, увеличенные втрое. */
public class ScreenTest {
    static String dir;

    static BufferedImage snap(RogueGame g, String name) {
        BufferedImage im = T.shot(g);
        T.save(im, dir, name);
        return im;
    }

    /** Сколько точек цвета, близкого к c. */
    static int count(BufferedImage im, int c, int x0, int y0, int x1, int y1) {
        int n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int p = im.getRGB(x, y) & 0xFFFFFF;
                int dr = Math.abs((p >> 16) - (c >> 16)), dg = Math.abs(((p >> 8) & 255) - ((c >> 8) & 255)),
                    db = Math.abs((p & 255) - (c & 255));
                if (dr + dg + db < 40) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Разных цветов в области - мера «живости» картинки. */
    static int colors(BufferedImage im, int x0, int y0, int x1, int y1) {
        java.util.HashSet s = new java.util.HashSet();
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                s.add(Integer.valueOf(im.getRGB(x, y) & 0xFFFFFF));
            }
        }
        return s.size();
    }

    public static void main(String[] a) {
        dir = a.length > 0 ? a[0] : "png";
        Top.mem = new Hashtable();
        RogueGame g = new RogueGame();
        g.init(GameTest.HOST);
        BufferedImage im = snap(g, "01_title");
        T.check("титул: оранжевое название", count(im, 0xFFA030, 0, 0, 128, 40) > 40);
        int ds0 = Txt.calls;
        T.shot(g);
        T.check("повторный кадр титула - без drawString (все надписи из кэша)", Txt.calls == ds0);

        g.newGame(2024);
        World w = g.w;
        im = snap(g, "02_first_room");
        T.check("первая комната: герой нарисован, вокруг видна комната (" + colors(im, 0, 26, 128, 144) + " цветов)",
            count(im, 0xE83030, 0, 26, 128, 144) > 3 && colors(im, 0, 26, 128, 144) > 20);
        T.check("строка состояния без drawString: сердце и полоса здоровья", count(im, 0xF03838, 0, 144, 12, 160) > 10);

        // коридор: бот идёт, пока не окажется в коридоре с уже изведанным позади
        Bot b = new Bot(w);
        for (int i = 0; i < 3000; i++) {
            if (w.lv.at(w.hx, w.hy) == Level.CORR && w.turn > 60 && !w.monsterInView() && corridorAhead(w)) {
                break;
            }
            b.step();
        }
        g.msgUpdate(w.logTotal);
        im = snap(g, "03_corridor");
        T.check("коридор: есть и видимые, и тусклые (запомненные) клетки", w.lv.at(w.hx, w.hy) == Level.CORR
            && count(im, Art.dim(0x847660), 0, 26, 128, 144) > 20);

        // бой: бот, пока рядом не окажется враг, и ещё удар
        int before = w.logTotal;
        for (int i = 0; i < 5000 && !w.dead; i++) {
            before = w.logTotal;
            w.evN = 0;
            b.step();
            boolean adj = false;
            for (int k = 0; k < 8; k++) {
                Monster m = w.lv.monAt(w.hx + Level.DX[k], w.hy + Level.DY[k]);
                adj |= m != null && m.hp < m.maxHp;
            }
            if (adj && w.hp > w.maxHp / 3 && w.logTotal - before >= 2) {
                break;
            }
        }
        if (w.dead) {
            throw new RuntimeException("бот погиб до снимка боя - выберите другое зерно");
        }
        g.msgUpdate(before);
        g.view.takeEvents(w, g.anim);
        im = snap(g, "04_combat");
        T.check("бой: новые сообщения белым над картой", w.logTotal > before && count(im, 0xFFFFFF, 0, 0, 128, 24) > 30);
        g.anim += 2;
        snap(g, "04b_combat_numbers");
        g.anim += 6;

        // сумка
        w.inv.removeAllElements();
        Item sw = new Item(Item.WEAPON, 4);
        sw.plus = 1;
        Item ar = new Item(Item.ARMOR, 2);
        w.inv.addElement(sw);
        w.inv.addElement(ar);
        w.weapon = sw;
        w.armor = ar;
        Item p1 = new Item(Item.POTION, 0);
        p1.num = 2;
        w.inv.addElement(p1);
        w.inv.addElement(new Item(Item.POTION, 3));
        Item rg = new Item(Item.RING, Item.SIGHT);
        w.inv.addElement(rg);
        w.ring = rg;
        w.knownR |= 1 << Item.SIGHT;
        w.inv.addElement(new Item(Item.RING, Item.CURSE));
        w.inv.addElement(new Item(Item.SCROLL, 0));
        w.inv.addElement(new Item(Item.NEEDLE, 0));
        w.inv.addElement(new Item(Item.WEAPON, 2));
        w.knownS |= 1;
        w.gold = 137;
        g.state = RogueGame.S_PLAY;
        g.press('0');
        g.press(-2);
        g.press(-2);
        im = snap(g, "05_inventory");
        T.check("сумка: 9 строк с картинками, выбрана 3-я", g.state == RogueGame.S_INV && g.invSel == 2);
        g.press('5');
        snap(g, "06_item_menu");
        g.press(-7);
        g.press(-7);

        g.press(-6);
        snap(g, "07_actions");
        g.press(-7);
        g.press(-7);
        im = snap(g, "08_pause");
        T.check("пауза: меню поверх игры", g.state == RogueGame.S_MENU);
        g.press(-2);
        g.press('5');
        snap(g, "09_help");
        T.check("помощь: текстовый экран", g.state == RogueGame.S_TEXT);
        g.press(-2);
        snap(g, "09b_help_page2");
        g.press('5');
        Item map = new Item(Item.SCROLL, 0);
        w.inv.addElement(map);
        w.use(map);
        g.state = RogueGame.S_MAP;
        snap(g, "10_map");
        g.press('5');
        g.press('*');
        snap(g, "11_log");
        g.press('5');

        // гибель (в таблице рекордов - несколько прошлых походов)
        Top old = Top.load();
        old.add(1520, 6, 8, "Волколак", 418823);
        old.add(880, 4, 5, "Упырь", 77);
        old.add(130, 1, 2, "Анчутка", 905112);
        old.save();
        w.lv.mons.removeAllElements();
        Monster up = new Monster(7, w.hx + 1, w.hy);
        if (!w.lv.walk(up.x, up.y)) {
            up.x = w.hx - 1;
        }
        w.lv.mons.addElement(up);
        w.hp = 2;
        w.armor = null;
        w.ring = null;
        w.depth = 4;
        for (int i = 0; i < 40 && !w.dead; i++) {
            g.press('5');
        }
        im = snap(g, "12_death");
        T.check("гибель: экран итога с красным заголовком", g.state == RogueGame.S_END && count(im, 0xE83030, 0, 0, 128, 20) > 30);
        T.check("гибель на 4-й глубине открывает ратника (надпись на итоге)", (Top.open & 2) != 0
            && count(im, 0x80FF80, 0, 0, 128, 160) > 20);

        // победа
        Top.mem.remove(Top.TOP);
        RogueGame v = new RogueGame();
        v.init(GameTest.HOST);
        v.newGame(99);
        Item fw = new Item(Item.FLOWER, 0);
        fw.x = v.w.hx;
        fw.y = v.w.hy;
        v.w.lv.items.addElement(fw);
        v.w.depth = 10;
        v.press('5');
        snap(v, "13_victory");
        T.check("победа: экран итога", v.state == RogueGame.S_END && v.w.won);

        // логово Кощея
        RogueGame k = new RogueGame();
        k.init(GameTest.HOST);
        k.newGame(5);
        World kw = k.w;
        kw.enter(10);
        Monster boss = null;
        for (int i = 0; i < kw.lv.mons.size(); i++) {
            Monster m = (Monster) kw.lv.mons.elementAt(i);
            if (m.type == Monster.KOSCHEI) {
                boss = m;
            }
        }
        kw.lv.mons.removeAllElements();
        kw.lv.mons.addElement(boss);
        kw.hx = boss.x - 2;
        kw.hy = boss.y + 1;
        if (!kw.lv.walk(kw.hx, kw.hy)) {
            kw.hx = boss.x;
        }
        boss.asleep = false;
        kw.hp = kw.maxHp = 60;
        kw.lvl = 9;
        int bb = kw.logTotal;
        kw.inv.addElement(new Item(Item.NEEDLE, 0));
        kw.endTurn();
        kw.endTurn();
        k.msgUpdate(bb);
        snap(k, "14_boss");
        // сломать иглу у Кощея на глазах: молния и число
        bb = kw.logTotal;
        kw.evN = 0;
        kw.use((Item) kw.inv.elementAt(kw.inv.size() - 1));
        k.msgUpdate(bb);
        k.view.takeEvents(kw, k.anim);
        k.anim++;
        im = snap(k, "14b_needle_bolt");
        T.check("игла сломана: молния над Кощеем", count(im, 0xFFE040, 0, 26, 128, 144) > 5);

        // новый поход: вид, выбор героя, ввод зерна
        Top.mem = new Hashtable();
        Top.loadMeta();
        Top.open = 1 | 2 | 8;
        Top.saveMeta();
        RogueGame n = new RogueGame();
        n.init(GameTest.HOST);
        n.press('5');
        snap(n, "15_kind_menu");
        n.press('5');
        n.press(-2);
        im = snap(n, "16_class_select");
        T.check("выбор героя: открытые нарисованы", n.state == RogueGame.S_CLASS && count(im, 0xC83C28, 0, 0, 128, 160) > 10);
        n.press(-2);
        snap(n, "16b_class_locked");
        n.press(-7);
        n.press(-2);
        n.press(-2);
        n.press('5');
        n.press('0');
        n.press('4');
        n.press('2');
        n.press('7');
        im = snap(n, "17_seed_entry");
        T.check("ввод зерна: крупные цифры", n.state == RogueGame.S_SEED && count(im, 0xFFE060, 0, 20, 128, 80) > 60);

        // оформления глубин
        String[] tn = {"", "18_theme_bog", "19_theme_cave", "20_theme_barrow", "21_theme_ember"};
        byte[] near = {0, Level.MUD, Level.FLOOR, Level.FLOOR, Level.LAVA};
        for (int t = 1; t <= 4; t++) {
            RogueGame tg = new RogueGame();
            tg.init(GameTest.HOST);
            World tw = null;
            for (int s = 1; tw == null; s++) {
                for (int d = 3; d <= 9 && tw == null; d++) {
                    if (Gen.theme(Gen.levelSeed(s, d), d) == t) {
                        tw = World.newGame(s);
                        tw.enter(d);
                    }
                }
            }
            tg.w = tw;
            tg.state = RogueGame.S_PLAY;
            placeNear(tw, near[t], t == Level.T_CAVE);
            if (t == Level.T_BARROW) {
                Item gd = new Item(Item.GOLD, 0);
                gd.num = 50;
                gd.x = tw.hx + 1;
                gd.y = tw.hy;
                if (tw.lv.at(gd.x, gd.y) == Level.FLOOR) {
                    tw.lv.items.addElement(gd);
                }
            }
            tw.msg("Глубина " + tw.depth + ": " + Gen.THEME[t] + ".");
            tg.msgUpdate(tw.logTotal - 1);
            im = snap(tg, tn[t]);
            T.check("оформление «" + Gen.THEME[t] + "»: своя кладка (" + colors(im, 0, 26, 128, 144) + " цветов)",
                tw.lv.theme == t && colors(im, 0, 26, 128, 144) > 15);
        }

        // новые чудища в одной комнате
        RogueGame mg = new RogueGame();
        mg.init(GameTest.HOST);
        mg.newGame(31);
        World mw = mg.w;
        mw.lv = T.open();
        mw.lv.theme = Level.T_HALLS;
        mw.hx = 8;
        mw.hy = 8;
        for (int i = 0; i < 5; i++) {
            Monster m = new Monster(Monster.SHISH + i, 4 + i * 2, 5);
            m.hidden = false;
            mw.lv.mons.addElement(m);
        }
        mw.see();
        mw.msg("Шиш, игоша, бука, истукан, мара.");
        mg.msgUpdate(mw.logTotal - 1);
        snap(mg, "22_new_monsters");

        // рекорды с летописью
        Top.mem = new Hashtable();
        Top t2 = Top.load();
        t2.add(5230, 10, 12, "победа", 123456);
        t2.add(1520, 6, 8, "Волколак", 418823);
        t2.save();
        Top.loadMeta();
        Top.runs = 14;
        Top.wins = 1;
        Top.best = 10;
        Top.slain = 212;
        Top.open = 7;
        Top.saveMeta();
        RogueGame rt = new RogueGame();
        rt.init(GameTest.HOST);
        rt.press(-2);
        rt.press('5');
        snap(rt, "23_records");
        rt.press(-2);
        snap(rt, "23b_records_chronicle");

        sheet();
        T.done("ScreenTest");
    }

    /** Поставить героя рядом с клеткой вида c (или у гриба) и пересчитать зрение. */
    static void placeNear(World w, byte c, boolean shroom) {
        Level L = w.lv;
        for (int i = 0; i < Level.N; i++) {
            int x = i % Level.W, y = i / Level.W;
            boolean hit = shroom ? L.shroom(x, y) : L.t[i] == c && c != Level.FLOOR;
            if (!hit) {
                continue;
            }
            for (int k = 0; k < 8; k++) {
                int nx = x + 2 * Level.DX[k], ny = y + 2 * Level.DY[k];
                if (L.at(nx, ny) == Level.FLOOR && L.monAt(nx, ny) == null) {
                    w.hx = nx;
                    w.hy = ny;
                    w.see();
                    L.distMap(nx, ny);
                    return;
                }
            }
        }
        w.see();
    }

    /** Есть ли рядом с героем видимая клетка коридора и запомненная, но невидимая. */
    static boolean corridorAhead(World w) {
        int dimSeen = 0;
        for (int i = 0; i < Level.N; i++) {
            if (w.lv.seen[i] != 0 && w.lv.vis[i] == 0 && w.lv.t[i] != Level.ROCK) {
                int dx = Math.abs(i % Level.W - w.hx), dy = Math.abs(i / Level.W - w.hy);
                if (dx < 8 && dy < 7) {
                    dimSeen++;
                }
            }
        }
        return dimSeen > 20;
    }

    /** Все картинки (существа, вещи) и клетки всех оформлений, увеличенные в 4 раза. */
    static void sheet() {
        int cols = 10;
        int nSpr = Art.COUNT, nTile = Art.TCOUNT * 6;
        int rowsS = (nSpr + cols - 1) / cols, rowsT = (nTile + Art.TCOUNT - 1) / Art.TCOUNT;
        BufferedImage im = new BufferedImage(Math.max(cols, Art.TCOUNT) * 34, (rowsS + rowsT) * 34 + 4,
            BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < im.getHeight(); y++) {
            for (int x = 0; x < im.getWidth(); x++) {
                im.setRGB(x, y, 0x3E3832);
            }
        }
        for (int i = 0; i < nSpr; i++) {
            int[] p = Art.px(Art.SPR[i], i == Art.HERO ? Art.CLS_RGB[0] : i == Art.RING ? Item.RRGB[0] : Item.PRGB[0], 0, 0);
            put(im, p, (i % cols) * 34 + 1, (i / cols) * 34 + 1);
        }
        for (int t = 0; t < 6; t++) {
            for (int i = 0; i < Art.TCOUNT; i++) {
                int[] p = Art.px(Art.TILE[i], 0, t, 0);
                put(im, p, i * 34 + 1, (rowsS + t) * 34 + 4);
            }
        }
        try {
            javax.imageio.ImageIO.write(im, "png", new java.io.File(dir, "sprites.png"));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static void put(BufferedImage im, int[] p, int x0, int y0) {
        for (int i = 0; i < 64; i++) {
            if (p[i] != 0) {
                for (int d = 0; d < 16; d++) {
                    im.setRGB(x0 + (i & 7) * 4 + (d & 3), y0 + (i >> 3) * 4 + (d >> 2), p[i] & 0xFFFFFF);
                }
            }
        }
    }
}
