package games.voxel;

/**
 * «Поход»: сумка (16 ячеек по 32, инструмент - по одному), слом по шагам и трещины, скорость
 * инструментов по материалам, что падает в сумку, рецепты и верстак, где что ставится,
 * задания по порядку и весь «Поход» по сценарию до огня маяка.
 */
public class QuestTest {
    static final int FLOOR = 8;

    /** «Поход» на ровном мире, игрок на (10, FLOOR, 10), стена камня в 2 клетках впереди. */
    static Play wall(int b) {
        Play p = new Play(Check.flat(FLOOR), true);
        Check.put(p, 10, FLOOR, 10);
        for (int x = 0; x < World.W; x++) {
            for (int y = FLOOR; y < FLOOR + 3; y++) {
                p.w.set(x, y, 12, b);
            }
        }
        p.yaw = 0;
        p.look = 4;
        p.tick(0);
        return p;
    }

    /** Сколько шагов держать 5 до слома блока под прицелом (-1 - не сломался за 400). */
    static int digTime(Play p) {
        int tx = p.hx, ty = p.hy, tz = p.hz;
        for (int i = 1; i <= 400; i++) {
            p.tick(Play.K_BREAK);
            if (p.w.get(tx, ty, tz) == Blk.AIR) {
                p.tick(0);
                return i;
            }
        }
        p.tick(0);
        return -1;
    }

    public static void main(String[] a) {
        // ---- сумка
        Inv v = new Inv();
        Check.t("пустая сумка: место на 16 x 32", v.room(Blk.DIRT) == 512 && v.room(Blk.CHOP) == 16);
        Check.t("33 земли - две ячейки", v.add(Blk.DIRT, 33) && v.id[0] == Blk.DIRT && v.n[0] == 32 && v.n[1] == 1);
        Check.t("инструмент - отдельная ячейка", v.add(Blk.CHOP, 1) && v.id[2] == Blk.CHOP && v.n[2] == 1);
        Check.t("второе рубило - ещё ячейка, не в стопку", v.add(Blk.CHOP, 1) && v.id[3] == Blk.CHOP && v.n[3] == 1);
        v.clear(3);
        Check.t("земля докладывается в начатую стопку", v.add(Blk.DIRT, 31) && v.n[1] == 32 && v.id[3] == 0);
        Check.t("заполнить всё: 13 пустых ячеек по 32", v.add(Blk.SAND, 13 * 32) && v.room(Blk.SAND) == 0);
        int ver = v.version;
        Check.t("полная сумка: ещё не влезает (всё или ничего)", !v.add(Blk.SAND, 1) && !v.add(Blk.LOG, 1)
                && v.version == ver);
        Check.t("забрать 40 песка - из двух ячеек, с конца", v.take(Blk.SAND, 40) && v.count(Blk.SAND) == 13 * 32 - 40
                && v.id[15] == 0 && v.n[14] == 24);
        Check.t("забрать больше, чем есть, - нельзя", !v.take(Blk.LOG, 1) && !v.take(Blk.CHOP, 2));
        v.swap(0, 15);
        Check.t("поменять ячейки", v.id[15] == Blk.DIRT && v.id[0] == 0);
        Check.t("лучший инструмент - рубило (1)", v.tool() == 1);

        // ---- скорость слома: руки, рубило, кайло, бур (шагов по 50 мс)
        Play p = wall(Blk.STONE);
        Check.t("прицел на стене", p.hit && p.hz == 12);
        int hand = digTime(p);
        Check.t("камень руками - 80 шагов (4 с): " + hand, hand == 80);
        Check.t("камень - в сумку", p.inv.count(Blk.STONE) == 1 && p.broken == 1);
        int[] tools = {Blk.CHOP, Blk.PICK, Blk.DRILL};
        int[] want = {30, 14, 6};
        for (int k = 0; k < 3; k++) {
            p.inv.add(tools[k], 1);
            p.w.set(10, FLOOR + 1, 12, Blk.STONE);
            p.aim();
            int t = digTime(p);
            Check.t(Blk.NAME[tools[k]] + ": камень за " + want[k] + " шагов (" + t + ")", t == want[k]);
        }
        Play s = wall(Blk.LOG);
        Check.t("бревно руками - 36 шагов", digTime(s) == 36 && s.inv.count(Blk.LOG) == 1);
        Play d = wall(Blk.DIRT);
        Check.t("земля руками - 12 шагов", digTime(d) == 12 && d.inv.count(Blk.DIRT) == 1);
        Play cu = wall(Blk.COPPER);
        Check.t("медь руками не ломается (и подсказка)", digTime(cu) == -1 && cu.msg != null && cu.msg.indexOf("рубило") >= 0
                && cu.crack() == 0);
        cu.inv.add(Blk.CHOP, 1);
        cu.aim();
        Check.t("медь рубилом - 40 шагов, в сумку - медь (не жила)", digTime(cu) == 40 && cu.inv.count(Blk.CUI) == 1
                && cu.inv.count(Blk.COPPER) == 0);
        Play gm = wall(Blk.GEM);
        gm.inv.add(Blk.CHOP, 1);
        Check.t("самоцвет рубилом - нет", digTime(gm) == -1 && gm.msg.indexOf("кайло") >= 0);
        gm.inv.add(Blk.PICK, 1);
        gm.aim();
        Check.t("самоцвет кайлом - 30 шагов", digTime(gm) == 30 && gm.inv.count(Blk.GEMI) == 1);
        Play cl = wall(Blk.COAL);
        Check.t("угольная жила руками (как камень) - уголь", digTime(cl) == 80 && cl.inv.count(Blk.COALI) == 1);
        Play g = wall(Blk.GRASS);
        Check.t("дёрн - в сумку земля", digTime(g) == 12 && g.inv.count(Blk.DIRT) == 1);
        Play bd = wall(Blk.STONE);
        bd.w.set(10, FLOOR + 1, 12, Blk.BEDROCK);
        bd.aim();
        Check.t("основа не ломается", digTime(bd) == -1);

        // трещины растут; отпустил - слом сначала; другой блок - сначала
        Play c = wall(Blk.STONE);
        for (int i = 0; i < 20; i++) {
            c.tick(Play.K_BREAK);
        }
        int c1 = c.crack();
        for (int i = 0; i < 40; i++) {
            c.tick(Play.K_BREAK);
        }
        Check.t("трещины растут: " + c1 + " -> " + c.crack(), c1 >= 1 && c.crack() > c1 && c.crack() <= 4);
        c.tick(0);
        Check.t("отпустил 5 - трещин нет, слом сначала", c.crack() == 0 && c.dig == 0);
        // озноб - вдвое дольше
        c.chill = Play.CHILL;
        c.aim();
        Check.t("озяб: камень руками - 160 шагов", digTime(c) == 160);

        // сумка полна - блок не ломается
        Play f = wall(Blk.STONE);
        f.inv.add(Blk.SAND, Inv.SLOTS * Inv.STACK);
        Check.t("сумка полна: блок цел, «Сумка полна»", digTime(f) == -1 && "Сумка полна".equals(f.msg)
                && f.w.get(f.hx, f.hy, f.hz) == Blk.STONE);

        // листва: росток примерно в каждой третьей
        Play lf = wall(Blk.LEAVES);
        int sprouts = 0;
        for (int i = 0; i < 60; i++) {
            lf.w.set(10, FLOOR + 1, 12, Blk.LEAVES);
            lf.aim();
            digTime(lf);
        }
        sprouts = lf.inv.count(Blk.SPROUT);
        Check.t("из 60 листвы ростков 10..30 (" + sprouts + ")", sprouts >= 10 && sprouts <= 30);

        // ---- рецепты и верстак
        Play r = wall(Blk.STONE);
        r.inv.add(Blk.LOG, 2);
        Check.t("доски из бревна - без верстака, 4 штуки", r.craft(0) == 0 && r.inv.count(Blk.PLANKS) == 4
                && r.inv.count(Blk.LOG) == 1 && r.crafted == 1);
        Check.t("верстак из 4 досок - без верстака", r.craft(1) == 0 && r.inv.count(Blk.BENCH) == 1
                && r.inv.count(Blk.PLANKS) == 0);
        r.inv.add(Blk.PLANKS, 2);
        r.inv.add(Blk.STONE, 3);
        Check.t("рубило без верстака рядом - нельзя", r.craft(2) == 2 && r.inv.count(Blk.CHOP) == 0
                && "Нужен верстак рядом".equals(r.msg));
        // поставить верстак перед собой на пол
        r.look = Play.LOOK_MAX;
        r.aim();
        r.sel = 0;
        for (int i = 0; i < Inv.SLOTS; i++) {
            if (r.inv.id[i] == Blk.BENCH) {
                r.inv.swap(i, 0);
            }
        }
        Check.t("верстак ставится из слота 0", r.placeBlock() && r.inv.count(Blk.BENCH) == 0 && r.benchNear());
        Check.t("у верстака - рубило", r.craft(2) == 0 && r.inv.count(Blk.CHOP) == 1 && r.inv.count(Blk.STONE) == 0);
        Check.t("не хватает вещей - нельзя", r.craft(5) == 1 && "Не хватает вещей".equals(r.msg));
        r.inv.add(Blk.COALI, 1);
        r.inv.add(Blk.SAND, 2);
        r.inv.add(Blk.PLANKS, 1);
        Check.t("лампы: уголь + 2 песка + доска = 2 лампы", r.craft(3) == 0 && r.inv.count(Blk.LAMP) == 2
                && r.inv.count(Blk.COALI) == 0);
        int[] all = {Blk.DIRT, Blk.SAND, Blk.COALI, Blk.CUI, Blk.GEMI, Blk.PLANKS, Blk.STONE};
        for (int i = 0; i < all.length; i++) {
            r.inv.add(all[i], 10);
        }
        int[] made = {Blk.BRICK, Blk.PICK, Blk.FIRE, Blk.DRILL, Blk.GLOW};
        int[] rec = {4, 5, 6, 7, 8};
        for (int i = 0; i < made.length; i++) {
            int before = r.inv.count(made[i]);
            Check.t("рецепт: " + Blk.NAME[made[i]], r.craft(rec[i]) == 0 && r.inv.count(made[i]) > before);
        }
        // нет места под результат - вещи возвращаются
        Play full = wall(Blk.STONE);
        full.inv.add(Blk.LOG, 2);
        full.inv.add(Blk.SAND, (Inv.SLOTS - 1) * Inv.STACK);
        Check.t("доски в полную сумку - нет места, бревно вернулось", full.craft(0) == 3 && full.inv.count(Blk.LOG) == 2
                && full.inv.count(Blk.PLANKS) == 0 && "Сумка полна".equals(full.msg));
        full.inv.take(Blk.LOG, 1);
        Check.t("последнее бревно освобождает ячейку - доски влезают", full.craft(0) == 0 && full.inv.count(Blk.PLANKS) == 4);

        // ---- где что ставится
        Play pl = wall(Blk.STONE);
        pl.look = Play.LOOK_MAX;
        pl.aim();
        pl.sel = 0;
        Check.t("пустой слот - ничего (и подсказка)", !pl.placeBlock() && "Слот пуст".equals(pl.msg));
        pl.inv.add(Blk.CUI, 1);
        Check.t("медь не ставится", !pl.placeBlock() && pl.msg.indexOf("не ставится") >= 0);
        pl.inv.clear(0);
        pl.inv.add(Blk.FIRE, 1);
        Check.t("огонь - только в чашу маяка", !pl.placeBlock() && pl.msg.indexOf("чашу") >= 0);
        pl.inv.clear(0);
        pl.inv.add(Blk.SPROUT, 1);
        pl.w.set(pl.hx, pl.hy, pl.hz, Blk.STONE);
        pl.aim();
        Check.t("росток на камень - нельзя", !pl.placeBlock() && pl.msg.indexOf("земля") >= 0);
        pl.w.set(pl.hx, pl.hy, pl.hz, Blk.GRASS);
        pl.aim();
        Check.t("росток на дёрн - можно, и растёт", pl.placeBlock() && pl.life.nSprout == 1 && pl.inv.count(Blk.SPROUT) == 0);
        pl.inv.add(Blk.BRICK, 3);
        pl.look = 10;
        pl.aim();
        int n0 = pl.inv.count(Blk.BRICK);
        Check.t("кирпич ставится - в слоте на 1 меньше", pl.placeBlock() && pl.inv.count(Blk.BRICK) == n0 - 1);

        // ---- задания по порядку
        Quest q = new Quest();
        q.c[Quest.COPPER] = 3;
        Check.t("медь добыта раньше - шаг не перескакивает", !q.advance() && q.stage == 0);
        q.c[Quest.LOGS] = 3;
        q.c[Quest.BENCH] = 1;
        Check.t("брёвна и верстак - шаг 2 (Рубило)", q.advance() && q.stage == Quest.CHOP && "".equals(q.progress()));
        q.c[Quest.CHOP] = 1;
        q.c[Quest.SHELTER] = 1;
        q.advance();
        Check.t("медь, добытая заранее, засчитана сразу - шаг «Кайло»", q.stage == Quest.PICK);
        Quest q2 = new Quest();
        q2.c[0] = 2;
        Check.t("прогресс «2/3»", " 2/3".equals(q2.progress()));

        // лампа под крышей засчитывает «Укрытие»; без крыши - нет; до ночи - «успел»
        Play sh = wall(Blk.STONE);
        sh.inv.add(Blk.LAMP, 2);
        sh.look = Play.LOOK_MAX;
        sh.aim();
        sh.sel = 0;
        int lx = sh.px, ly = sh.py, lz = sh.pz;
        Check.t("лампа без крыши - не укрытие", sh.placeBlock() && sh.q.c[Quest.SHELTER] == 0);
        sh.change(lx, ly, lz, Blk.AIR);
        sh.change(lx, FLOOR + 3, lz, Blk.PLANKS);
        Check.t("лампу убрали - света нет", sh.w.light(lx, ly + 1, lz) == 0);
        sh.aim();
        Check.t("лампа под крышей до первой ночи - укрытие, успел", sh.placeBlock() && sh.q.c[Quest.SHELTER] == 1
                && sh.q.early);
        Check.t("лампа светит соседям (3) и дальше (2)", sh.w.light(lx, ly + 1, lz) == 3 && sh.w.light(lx, ly + 2, lz) == 2);

        // ---- весь «Поход» по сценарию
        Play all8 = SelfCheck.questRun();
        Check.t("сценарий: все 8 шагов, маяк горит", all8.q.done() && all8.justWon
                && all8.w.get(all8.w.bx, all8.w.by + 1, all8.w.bz) == Blk.FIRE);
        Check.t("сценарий: чашу и огонь не сломать", !breakAt(all8, all8.w.bx, all8.w.by, all8.w.bz)
                && !breakAt(all8, all8.w.bx, all8.w.by + 1, all8.w.bz));
        Check.t("сценарий: в сумке кайло и рубило, лампа осталась", all8.inv.count(Blk.PICK) == 1
                && all8.inv.count(Blk.CHOP) == 1 && all8.inv.count(Blk.LAMP) == 1);
        System.out.println("сценарий: шагов " + all8.played + ", добыто " + all8.broken + ", поставлено " + all8.placed
                + ", сделано " + all8.crafted);
        Check.done("QuestTest");
    }

    static boolean breakAt(Play p, int x, int y, int z) {
        p.hit = true;
        p.hx = x;
        p.hy = y;
        p.hz = z;
        return p.breakBlock();
    }
}
