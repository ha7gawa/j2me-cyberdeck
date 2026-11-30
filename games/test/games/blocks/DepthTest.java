package games.blocks;

/** Глубина и цели: жар у дна, ползуны и свет, снаряжение, задания и рецепты, маяк, гибель. */
public class DepthTest {
    /** Мир-коридор: камень сверху до roof, воздух до floor, ниже камень (неба нет - темно). */
    static World tunnel(int w, int h, int roof, int floor) {
        World wd = Check.flat(w, h, floor);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < roof; y++) {
                wd.t[x * h + y] = Blocks.STONE;
            }
        }
        wd.recalcSky();
        wd.orig = wd.t.clone();
        return wd;
    }

    static int crawlers(Play p) {
        int n = 0;
        for (int i = Play.SHADOWS; i < Play.MOBS; i++) {
            if (p.mobs[i].alive) {
                n++;
            }
        }
        return n;
    }

    public static void main(String[] a) {
        // ---- жар: в пласте у дна растёт по 3 за шаг, в плаще по 1; на пределе жжёт; наверху остывает
        World hw = Check.flat(32, 64, 60);
        Play h = new Play(hw);
        Check.put(h, 10, 60);
        h.tick(0);
        int h0 = h.heat;
        for (int i = 0; i < 10; i++) {
            h.tick(0);
        }
        Check.t("жар у дна растёт по 3 за шаг (" + (h.heat - h0) + " за 10)", h.heat - h0 == 30);
        Check.t("вход в пласт жара предупреждает", Play.M_HOT.equals(h.msg) && h.msgT > 0);
        Play hc = new Play(Check.flat(32, 64, 60));
        Check.put(hc, 10, 60);
        hc.inv[Blocks.CLOAK] = 1;
        for (int i = 0; i < 10; i++) {
            hc.tick(0);
        }
        Check.t("в огнеупорном плаще жар втрое медленнее", hc.heat == 10);
        int t = 0;
        while (h.heat < Play.HEAT_MAX && t < 1000) {
            h.tick(0);
            t++;
        }
        Check.t("без плаща до предела жара " + (t + 11) + " шагов (~" + (t + 11) * 60 / 1000 + " с)", t + 11 == Play.HEAT_MAX / Play.HEAT_UP);
        int hp0 = h.hp;
        for (int i = 0; i < Play.BURN_EVERY * 2; i++) {
            h.tick(0);
        }
        Check.t("на пределе жар жжёт: -1 за " + Play.BURN_EVERY + " шагов", h.hp == hp0 - 2);
        Play cool = new Play(Check.flat(32, 64, 30));
        Check.put(cool, 10, 30);
        cool.heat = 300;
        for (int i = 0; i < 10; i++) {
            cool.tick(0);
        }
        Check.t("выше пласта жар спадает по 6 за шаг", cool.heat == 300 - 60);

        // ---- ползуны: только в темноте глубоко, сгорают от факела
        World tw = tunnel(64, 64, 30, 40);
        Play c = new Play(tw);
        Check.put(c, 32, 40);
        c.time = Play.DAY * 20 / 100;
        for (int i = 0; i < 2000 && crawlers(c) == 0; i++) {
            c.tick(0);
            c.hp = Play.HP_MAX;
        }
        Check.t("в тёмном ходу глубоко появился ползун", crawlers(c) > 0);
        int ci = Play.SHADOWS;
        while (!c.mobs[ci].alive) {
            ci++;
        }
        Body cb = c.mobs[ci];
        Check.t("ползун ниже клетки - пролезает в ход высотой 1", cb.bh < Body.TS);
        // факел рядом с ползуном - сгорает
        tw.set(cb.col(), 39, Blocks.TORCH);
        c.tick(0);
        Check.t("свет факела сжигает ползуна", !cb.alive);
        // освещённый ход: ползуны не появляются
        World lw = tunnel(64, 64, 30, 40);
        for (int x = 2; x < 64; x += 5) {
            lw.set(x, 39, Blocks.TORCH);
        }
        Play lp = new Play(lw);
        Check.put(lp, 32, 40);
        int seen = 0;
        for (int i = 0; i < 2000; i++) {
            lp.tick(0);
            seen += crawlers(lp);
            lp.hp = Play.HP_MAX;
        }
        Check.t("в освещённом факелами ходу ползунов нет", seen == 0);
        // на поверхности ползунов нет
        World sw = Check.flat(64, 64, 40);
        for (int x = 0; x < 64; x++) {
            sw.surf[x] = 40;
        }
        Play sp = new Play(sw);
        Check.put(sp, 32, 40);
        sp.time = Play.DAY * 20 / 100;
        int seen2 = 0;
        for (int i = 0; i < 1000; i++) {
            sp.tick(0);
            seen2 += crawlers(sp);
        }
        Check.t("у поверхности ползунов нет", seen2 == 0);

        // ---- снаряжение: нагрудник -1 к урону от существ (не от падения), каска - огонёк 6
        Play ar = new Play(Check.flat(32, 32, 20));
        ar.damage(2, true);
        int noArmor = Play.HP_MAX - ar.hp;
        Play ar2 = new Play(Check.flat(32, 32, 20));
        ar2.inv[Blocks.ARMOR] = 1;
        ar2.damage(2, true);
        int withArmor = Play.HP_MAX - ar2.hp;
        ar2.damage(3, false);
        Check.t("нагрудник: удар существа 2 -> 1, падение не смягчает", noArmor == 2 && withArmor == 1
                && ar2.hp == Play.HP_MAX - 4);
        Play hm = new Play(Check.flat(32, 32, 20));
        int g0 = hm.glow();
        hm.inv[Blocks.HELMET] = 1;
        Check.t("каска: огонёк 4 -> 6 клеток", g0 == 4 && hm.glow() == 6);

        // ---- гибель: половина руды теряется, остальное цело
        Play dd = new Play(Check.flat(32, 32, 20));
        dd.inv[Blocks.GEM] = 5;
        dd.inv[Blocks.IRON] = 4;
        dd.inv[Blocks.STONE] = 9;
        dd.damage(30, false);
        Check.t("гибель: самоцветов 5 -> 3, железной руды 4 -> 2, камень цел", dd.inv[Blocks.GEM] == 3
                && dd.inv[Blocks.IRON] == 2 && dd.inv[Blocks.STONE] == 9 && Play.M_LOST.equals(dd.msg2));

        // ---- задания: цепочка, награды, рецепты
        Play q = new Play(Check.flat(64, 64, 20));
        Check.put(q, 32, 20);
        int helmetRecipe = recipe(Blocks.HELMET);
        q.inv[Blocks.COPPER_BAR] = 9;
        q.inv[Blocks.GLASS] = 9;
        q.inv[Blocks.TORCH] = 9;
        Check.t("рецепт каски закрыт до задания", !Craft.make(q, helmetRecipe) && !Craft.open(q, helmetRecipe));
        q.give(Blocks.LOG, 3);
        tick(q, 4);
        Check.t("задание 1 (3 ствола) выполнено, награда - палки", q.quest == 1 && q.inv[Blocks.STICK] == 4);
        q.give(Blocks.PICK_WOOD, 1);
        tick(q, 4);
        Check.t("задание 2 (кирка) выполнено, награда - факелы", q.quest == 2 && q.inv[Blocks.TORCH] == 13);
        q.hot[0] = Blocks.TORCH;
        q.sel = 0;
        q.aim = Play.AIM_FH;
        for (int i = 0; i < 5; i++) {
            q.facing = (i & 1) == 0 ? 1 : -1;
            q.aim = i < 2 ? Play.AIM_FH : i < 4 ? Play.AIM_UPF : Play.AIM_UP;
            q.place();
        }
        tick(q, 4);
        Check.t("задание 3: поставлено 5 факелов", q.quest == 3 && q.inv[Blocks.LADDER] == 6);
        q.give(Blocks.FURNACE, 1);
        q.hot[1] = Blocks.FURNACE;
        q.sel = 1;
        q.facing = 1;
        q.aim = Play.AIM_FL;
        boolean placed = q.place();
        tick(q, 4);
        Check.t("задание 4: печь поставлена", placed && q.quest == 4);
        q.maxDepth = 20;
        tick(q, 4);
        Check.t("задание 5 (глубина 20) открывает рецепт каски", q.quest == 5 && Craft.open(q, helmetRecipe)
                && Craft.make(q, helmetRecipe) && q.inv[Blocks.HELMET] == 1);
        Check.t("вторую каску сделать нельзя", !Craft.make(q, helmetRecipe) && Craft.owned(q, helmetRecipe));
        q.give(Blocks.IRON_BAR, 4);
        tick(q, 4);
        Check.t("задание 6 (4 железа) открывает нагрудник", q.quest == 6 && Craft.open(q, recipe(Blocks.ARMOR)));
        for (int i = 0; i < 3; i++) {
            Quest.event(q, Quest.KILL, 0);
        }
        tick(q, 4);
        Check.t("задание 7 (прогнать трёх) - фонари", q.quest == 7 && q.inv[Blocks.LANTERN] >= 2);
        q.give(Blocks.GEM, 2);
        tick(q, 4);
        q.give(Blocks.EMBER_I, 3);
        tick(q, 4);
        Check.t("задания 8 и 9 открывают плащ и маяк", q.quest == 9 && Craft.open(q, recipe(Blocks.CLOAK))
                && Craft.open(q, recipe(Blocks.BEACON)));
        // маяк под землёй не зажигается, под небом - победа
        World bw = tunnel(64, 64, 10, 40);
        Play b = new Play(bw);
        Check.put(b, 32, 40);
        b.quest = 9;
        b.give(Blocks.BEACON, 2);
        b.hot[0] = Blocks.BEACON;
        b.sel = 0;
        b.facing = 1;
        b.aim = Play.AIM_FL;
        b.place();
        tick(b, 4);
        Check.t("маяк под сводом не горит, подсказка", b.beaconX < 0 && Play.M_SKY.equals(b.msg) && !b.won);
        World ow = Check.flat(64, 64, 40);
        for (int x = 0; x < 64; x++) {
            ow.surf[x] = 40;
        }
        Play o = new Play(ow);
        Check.put(o, 32, 40);
        o.quest = 9;
        o.give(Blocks.BEACON, 1);
        o.hot[0] = Blocks.BEACON;
        o.sel = 0;
        o.facing = 1;
        o.aim = Play.AIM_FL;
        o.place();
        tick(o, 4);
        Check.t("маяк под небом горит - победа", o.beaconX == 33 && o.won && o.quest == Quest.QN);
        // тени у маяка не появляются и тают
        o.time = Play.DAY * 70 / 100;
        int sh = 0;
        for (int i = 0; i < 600; i++) {
            o.tick(0);
            sh += PlayTest.count(o);
            o.hp = Play.HP_MAX;
        }
        Check.t("у горящего маяка тени не появляются", sh == 0);
        o.breakBlock(33, 39);
        Check.t("разбитый маяк гаснет", o.beaconX < 0);

        // ---- цепочка открытий замкнута: всё нужное для маяка добывается или делается
        Check.t("рецепты снаряжения и маяка требуют печь (кроме каски)", Craft.R[recipe(Blocks.ARMOR)][2] == 1
                && Craft.R[recipe(Blocks.CLOAK)][2] == 1 && Craft.R[recipe(Blocks.BEACON)][2] == 1
                && Craft.R[helmetRecipe][2] == 0);
        boolean order = true;
        for (int r = 0; r < Craft.R.length; r++) {
            order &= Craft.LOCK[r] < Quest.QN - 1;
        }
        Check.t("каждый закрытый рецепт открывается до последнего задания", order && Craft.LOCK.length == Craft.R.length);
        Check.done("DepthTest");
    }

    static void tick(Play p, int n) {
        for (int i = 0; i < n; i++) {
            p.tick(0);
        }
    }

    static int recipe(int id) {
        for (int r = 0; r < Craft.R.length; r++) {
            if (Craft.R[r][0] == id) {
                return r;
            }
        }
        return -1;
    }
}
