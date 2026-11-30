package games.blocks;

/** Игровые правила: копание и добыча, кирки, установка, песок, крафт, панель, сутки, тени. */
public class PlayTest {
    static int digTicks(Play p) {
        int n = 0;
        p.findTarget();
        int b = p.w.get(p.tgtX, p.tgtY);
        int x = p.tgtX, y = p.tgtY;
        while (p.w.get(x, y) == b && n < 500) {
            p.tick(Play.K_ACT);
            n++;
        }
        return n;
    }

    public static void main(String[] a) {
        // копание земли рукой
        World w = Check.flat(32, 32, 20);
        for (int x = 0; x < 32; x++) {
            w.set(x, 20, Blocks.DIRT);
        }
        w.set(10, 20, Blocks.GRASS);
        Play p = new Play(w);
        Check.put(p, 10, 20);
        p.tick(0);
        p.aim = Play.AIM_DOWN;
        p.findTarget();
        Check.t("прицел вниз - клетка под ногами", p.tgtX == 10 && p.tgtY == 20);
        int n = digTicks(p);
        Check.t("дёрн рукой копается " + n + " тиков = твёрдость 8", n == Blocks.HARD[Blocks.GRASS]);
        Check.t("из дёрна выпадает земля", p.inv[Blocks.DIRT] == 1 && p.inv[Blocks.GRASS] == 0);
        Check.t("новый вид сам ложится в панель", p.hot[0] == Blocks.DIRT);

        // камень рукой не копается, деревянной киркой - вдвое быстрее твёрдости
        World s = Check.flat(32, 32, 20);
        Play q = new Play(s);
        Check.put(q, 10, 20);
        q.tick(0);
        q.aim = Play.AIM_DOWN;
        for (int i = 0; i < 100; i++) {
            q.tick(Play.K_ACT);
        }
        Check.t("камень рукой не берётся, подсказка про кирку", s.get(10, 20) == Blocks.STONE && Play.M_TIER.equals(q.msg));
        q.tick(0);
        q.inv[Blocks.PICK_WOOD] = 1;
        int t1 = digTicks(q);
        Check.t("камень деревянной киркой: " + t1 + " тиков (30 / 2)", t1 == 15 && q.inv[Blocks.STONE] == 1);
        q.tick(0);
        q.inv[Blocks.PICK_IRON] = 1;
        q.p.y = 21 * Body.TS - q.p.bh;
        q.p.vy = 0;
        Check.put(q, 10, 21);
        q.tick(0);
        int t3 = digTicks(q);
        Check.t("железной киркой быстрее: " + t3 + " тиков", t3 == 6 && t3 < t1);
        boolean mono = true;
        for (int b = 1; b < Blocks.NB; b++) {
            for (int tr = 1; tr < 5; tr++) {
                if (Blocks.HARD[b] > 0 && Blocks.digTicks(b, tr) > Blocks.digTicks(b, tr - 1)) {
                    mono = false;
                }
            }
        }
        Check.t("лучше кирка - не медленнее для всех блоков", mono);

        // основу не разбить
        World bw = Check.flat(32, 32, 20);
        bw.set(10, 20, Blocks.BEDROCK);
        Play br = new Play(bw);
        Check.put(br, 10, 20);
        br.tick(0);
        br.inv[Blocks.DRILL] = 1;
        br.aim = Play.AIM_DOWN;
        for (int i = 0; i < 200; i++) {
            br.tick(Play.K_ACT);
        }
        Check.t("Основа не копается даже буром", bw.get(10, 20) == Blocks.BEDROCK);

        // дальность: пустая ближняя клетка - цель следующая
        World r2 = Check.flat(32, 32, 20);
        r2.set(12, 19, Blocks.DIRT);
        Play pr = new Play(r2);
        Check.put(pr, 10, 20);
        pr.tick(0);
        pr.facing = 1;
        pr.aim = Play.AIM_FL;
        pr.findTarget();
        Check.t("вперёд пусто - прицел на 2 клетки", pr.tgtX == 12 && pr.tgtY == 19);

        // установка
        World pw = Check.flat(32, 32, 20);
        Play pl = new Play(pw);
        Check.put(pl, 10, 20);
        pl.tick(0);
        pl.give(Blocks.PLANKS, 3);
        pl.sel = 0;
        pl.facing = 1;
        pl.aim = Play.AIM_FL;
        boolean ok = pl.place();
        Check.t("поставить доски перед собой: блок в мире, в вещах на 1 меньше", ok && pw.get(11, 19) == Blocks.PLANKS
                && pl.inv[Blocks.PLANKS] == 2);
        Check.t("в занятую клетку не ставится", !pl.place() && pl.inv[Blocks.PLANKS] == 2);
        // в прыжке голова заходит в клетку над собой: туда твёрдое нельзя, факел можно
        int keepY = pl.p.y;
        pl.p.y = 20 * Body.TS - pl.p.bh + 1;
        pl.aim = Play.AIM_UP;
        boolean self = !pl.place() && Play.M_SELF.equals(pl.msg) && pw.get(10, 18) == Blocks.AIR;
        pl.give(Blocks.TORCH, 1);
        pl.sel = pl.hot[1] == Blocks.TORCH ? 1 : pl.sel;
        boolean torch = pl.place() && pw.get(10, 18) == Blocks.TORCH;
        pw.set(10, 18, Blocks.AIR);
        pl.sel = 0;
        pl.p.y = keepY;
        Check.t("в клетку, где тело, твёрдое не ставится, а факел ставится", self && torch);
        // столб: прыжок и блок под себя
        pl.inv[Blocks.PLANKS] = 5;
        pl.aim = Play.AIM_DOWN;
        pl.tick(Play.K_UP);
        for (int i = 0; i < 4; i++) {
            pl.tick(0);
        }
        boolean pill = pl.place();
        for (int i = 0; i < 20; i++) {
            pl.tick(0);
        }
        Check.t("прыжок + блок под ноги: поднялся на клетку", pill && pw.get(10, 19) == Blocks.PLANKS
                && pl.p.y + pl.p.bh == 19 * Body.TS);

        // осыпание песка
        World sw = Check.flat(32, 32, 20);
        sw.set(10, 19, Blocks.DIRT);
        sw.set(10, 18, Blocks.SAND);
        sw.set(10, 17, Blocks.SAND);
        Play sp = new Play(sw);
        Check.put(sp, 9, 20);
        sp.tick(0);
        sp.facing = 1;
        sp.aim = Play.AIM_FL;
        digTicks(sp);
        Check.t("выкопал опору - песок осыпался на клетку ниже", sw.get(10, 19) == Blocks.SAND
                && sw.get(10, 18) == Blocks.SAND && sw.get(10, 17) == Blocks.AIR);

        // песок над головой: выкопал опору - песок ложится на голову сверху, но не внутрь тела
        World sh = Check.flat(32, 32, 20);
        sh.set(10, 17, Blocks.DIRT);
        sh.set(10, 16, Blocks.SAND);
        sh.set(10, 15, Blocks.SAND);
        Play hs = new Play(sh);
        Check.put(hs, 10, 20);
        hs.tick(0);
        hs.aim = Play.AIM_UP;
        digTicks(hs);
        Check.t("песок над головой не падает внутрь игрока", sh.get(10, 17) == Blocks.SAND && sh.get(10, 16) == Blocks.SAND
                && !hs.p.hits(sh, hs.p.x, hs.p.y));

        // крафт
        World cw = Check.flat(32, 32, 20);
        Play c = new Play(cw);
        Check.put(c, 10, 20);
        c.tick(0);
        Check.t("без материалов крафт не идёт", !Craft.make(c, 0));
        c.give(Blocks.LOG, 2);
        Check.t("ствол -> 4 доски", Craft.make(c, 0) && c.inv[Blocks.LOG] == 1 && c.inv[Blocks.PLANKS] == 4);
        Check.t("2 доски -> 4 палки", Craft.make(c, 1) && c.inv[Blocks.PLANKS] == 2 && c.inv[Blocks.STICK] == 4);
        c.give(Blocks.SAND, 1);
        int glass = 7;
        Check.t("стекло без печи не плавится", !Craft.make(c, glass) && c.inv[Blocks.SAND] == 1);
        cw.set(12, 19, Blocks.FURNACE);
        Check.t("у печи стекло плавится", Craft.make(c, glass) && c.inv[Blocks.GLASS] == 1 && c.inv[Blocks.SAND] == 0);
        boolean all = true;
        for (int r = 0; r < Craft.R.length; r++) {
            int[] qq = Craft.R[r];
            if (qq[1] < 1 || qq.length < 5 || (qq.length & 1) == 0 || Blocks.NAME[qq[0]] == null) {
                all = false;
            }
            for (int i = 3; i < qq.length; i += 2) {
                if (Blocks.NAME[qq[i]] == null || qq[i + 1] < 1) {
                    all = false;
                }
            }
        }
        Check.t("все рецепты корректны (" + Craft.R.length + " шт.)", all);

        // путь до бура достижим из того, что есть в мире
        Check.t("от ствола до бура: цепочка рецептов замкнута", chainOk());

        // панель
        Play h = new Play(Check.flat(32, 32, 20));
        h.give(Blocks.DIRT, 1);
        h.give(Blocks.STONE, 1);
        h.give(Blocks.STICK, 1);
        Check.t("предмет без блока не занимает панель", h.hot[0] == Blocks.DIRT && h.hot[1] == Blocks.STONE && h.hot[2] == 0);
        h.sel = 2;
        h.assign(Blocks.DIRT);
        Check.t("назначение в слот переносит, не дублирует", h.hot[2] == Blocks.DIRT && h.hot[0] != Blocks.DIRT);
        h.sel = 6;
        h.selectNext(1);
        Check.t("слот по кругу: после 7-го - 1-й", h.sel == 0);

        // сутки
        Play d = new Play(Check.flat(32, 32, 20));
        d.time = Play.DAY * 25 / 100;
        int noon = d.skyLevel();
        d.time = Play.DAY * 75 / 100;
        int midnight = d.skyLevel();
        boolean smooth = true;
        int prev = -1;
        for (int t = 0; t < Play.DAY * 2; t += 10) {
            d.time = t;
            int s2 = d.skyLevel();
            if (prev >= 0 && Math.abs(s2 - prev) > 1) {
                smooth = false;
            }
            prev = s2;
        }
        Check.t("день 7, ночь 3, переходы по 1 уровню", noon == 7 && midnight == 3 && smooth);

        // ход сквозь гору: держать 5 и идти вперёд - копаются и ноги, и голова
        World hw = Check.flat(40, 32, 20);
        for (int x = 14; x < 22; x++) {
            for (int y = 14; y < 20; y++) {
                hw.set(x, y, Blocks.DIRT);
            }
        }
        Play tn = new Play(hw);
        Check.put(tn, 10, 20);
        tn.tick(0);
        tn.facing = 1;
        tn.aim = Play.AIM_FL;
        for (int i = 0; i < 600; i++) {
            tn.tick(Play.K_ACT | Play.K_RIGHT);
        }
        Check.t("5 + вперёд прокапывает ход в 2 клетки сквозь холм", tn.p.col() > 22 && tn.p.feet() == 19
                && tn.inv[Blocks.DIRT] == 16);

        // тени: только ночью, днём тают, бьются
        World mw = Check.flat(64, 32, 20);
        for (int x = 0; x < 64; x++) {
            mw.surf[x] = 20;
        }
        Play m = new Play(mw);
        Check.put(m, 32, 20);
        m.time = Play.DAY * 20 / 100;
        for (int i = 0; i < 300; i++) {
            m.tick(0);
        }
        Check.t("днём теней нет", count(m) == 0);
        m.time = Play.DAY * 70 / 100;
        for (int i = 0; i < 200; i++) {
            m.tick(0);
        }
        Check.t("ночью появляются тени (" + count(m) + ")", count(m) > 0);
        boolean hurt = false;
        for (int i = 0; i < 600 && !hurt; i++) {
            m.tick(0);
            hurt = m.hp < Play.HP_MAX;
        }
        Check.t("тень доходит и ранит", hurt);
        // удар
        Body mb = null;
        int mi = -1;
        for (int i = 0; i < m.mobs.length; i++) {
            if (m.mobs[i].alive) {
                mb = m.mobs[i];
                mi = i;
            }
        }
        if (mb != null) {
            Check.standAt(mb, 33, 20);
            m.facing = 1;
            m.aim = Play.AIM_FL;
            Check.put(m, 32, 20);
            int hp0 = m.mobHp[mi];
            m.act();
            Check.t("удар «5» по тени в прицеле снимает здоровье", m.mobHp[mi] < hp0);
        } else {
            Check.t("удар «5» по тени в прицеле снимает здоровье", false);
        }
        m.time = Play.DAY * 30 / 100;
        m.tick(0);
        Check.t("с рассветом тени исчезают", count(m) == 0);

        // смерть: возврат к точке появления
        Play dd = new Play(Check.flat(32, 32, 20));
        dd.spawnX = 5 * Body.TS;
        dd.spawnY = 20 * Body.TS - dd.p.bh;
        dd.damage(20, false);
        Check.t("смерть: полное здоровье у точки появления", dd.hp == Play.HP_MAX && dd.p.x == dd.spawnX && dd.p.y == dd.spawnY);
        Check.done("PlayTest");
    }

    static int count(Play p) {
        int n = 0;
        for (int i = 0; i < p.mobs.length; i++) {
            if (p.mobs[i].alive) {
                n++;
            }
        }
        return n;
    }

    /** Каждый вход каждого рецепта либо добывается из мира, либо делается другим рецептом. */
    static boolean chainOk() {
        boolean[] have = new boolean[Blocks.N];
        int[] natural = {Blocks.DIRT, Blocks.STONE, Blocks.SAND, Blocks.CLAY, Blocks.LOG, Blocks.COPPER, Blocks.IRON,
            Blocks.COAL_I, Blocks.GEM, Blocks.STICK};
        for (int i = 0; i < natural.length; i++) {
            have[natural[i]] = true;
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (int r = 0; r < Craft.R.length; r++) {
                int[] q = Craft.R[r];
                boolean ok = true;
                for (int i = 3; i < q.length; i += 2) {
                    ok &= have[q[i]];
                }
                if (ok && !have[q[0]]) {
                    have[q[0]] = true;
                    grew = true;
                }
            }
        }
        return have[Blocks.DRILL] && have[Blocks.LANTERN] && have[Blocks.GLOW] && have[Blocks.PICK_IRON];
    }
}
