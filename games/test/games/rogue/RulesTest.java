package games.rogue;

import java.util.Arrays;

/** Бой, опыт, зелья, свитки, сумка, снаряжение, сохранение. */
public class RulesTest {
    static Item give(World w, int kind, int sub) {
        Item it = new Item(kind, sub);
        w.inv.addElement(it);
        return it;
    }

    static boolean logHas(World w, String s) {
        return AiTest.logHas(w, s);
    }

    public static void main(String[] a) {
        T.check("шанс попасть: 55% при равенстве, пределы 10% и 95%",
            World.hitChance(3, 3) == 55 && World.hitChance(0, 100) == 10 && World.hitChance(100, 0) == 95
            && World.hitChance(5, 3) == 65);

        // детерминизм боя
        String[] res = new String[2];
        for (int r = 0; r < 2; r++) {
            World w = T.world(42, 20, 15);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 40; i++) {
                Monster m = new Monster(11, 21, 15);
                w.lv.mons.removeAllElements();
                w.lv.mons.addElement(m);
                w.heroAttack(m);
                b.append(m.hp).append(',');
            }
            res[r] = b.toString();
        }
        T.check("бой детерминирован зерном: одинаковые броски", res[0].equals(res[1]));

        // урон в пределах
        World w = T.world(43, 20, 15);
        int hits = 0, miss = 0;
        boolean inRange = true;
        for (int i = 0; i < 2000; i++) {
            Monster m = new Monster(0, 21, 15);
            m.hp = m.maxHp = 1000;
            w.lv.mons.removeAllElements();
            w.lv.mons.addElement(m);
            w.heroAttack(m);
            int d = 1000 - m.hp;
            if (d == 0) {
                miss++;
            } else {
                hits++;
                inRange &= d >= 1 && d <= 2 * w.dmgMax();
            }
        }
        int pct = hits * 100 / 2000, expect = World.hitChance(w.heroAtt(), 0);
        T.check("попадания ~" + expect + "% (вышло " + pct + "%), урон 1.." + 2 * w.dmgMax(),
            inRange && Math.abs(pct - expect) <= 4);

        // опыт и уровни
        w = T.world(44, 20, 15);
        int hp0 = w.maxHp;
        w.gainXp(World.xpNeed(1) - 1);
        boolean still1 = w.lvl == 1;
        w.gainXp(1);
        T.check("уровень 2 ровно на " + World.xpNeed(1) + " опыта, +4..7 ОЗ", still1 && w.lvl == 2
            && w.maxHp - hp0 >= 4 && w.maxHp - hp0 <= 7);
        w.gainXp(World.xpNeed(4));
        T.check("большой опыт - сразу несколько уровней (ур." + w.lvl + ")", w.lvl == 5);
        Monster k = new Monster(5, 21, 15);
        w.lv.mons.addElement(k);
        int xp0 = w.xp;
        w.kill(k);
        T.check("убийство даёт опыт по таблице и убирает чудище", w.xp - xp0 == Monster.XP[5] && w.lv.mons.size() == 0);

        // зелья
        w = T.world(45, 20, 15);
        w.hp = 3;
        w.poison = 5;
        Item heal = give(w, Item.POTION, 0);
        heal.num = 2;
        w.use(heal);
        T.check("живая вода лечит и снимает яд, стопка уменьшается", w.hp >= 15 && w.poison == 0 && heal.num == 1
            && w.inv.contains(heal));
        Item p = give(w, Item.POTION, 1);
        String before = w.name(p);
        boolean wasUnknown = !w.known(p);
        int str0 = w.str;
        w.use(p);
        T.check("зелье силы: +1 сила, опознано («" + before + "» -> «" + w.name(p) + "»)", wasUnknown && w.str == str0 + 1
            && w.known(p) && !w.inv.contains(p) && logHas(w, "Это зелье силы!"));
        int mh = w.maxHp;
        w.use(give(w, Item.POTION, 2));
        T.check("зелье крепости: +4 к наибольшему здоровью", w.maxHp == mh + 4);
        w.hp = 30;
        w.maxHp = 30;
        w.use(give(w, Item.POTION, 3));
        int hpAfter = w.hp;
        for (int i = 0; i < 10; i++) {
            w.endTurn();
        }
        T.check("яд: 8 ходов по 1 ОЗ, без лечения (" + hpAfter + " -> " + w.hp + ")", w.poison == 0 && w.hp <= 30 - 8 + 2);
        int t0 = w.turn;
        w.use(give(w, Item.POTION, 4));
        T.check("сонное зелье: проспано " + (w.turn - t0) + " ходов", w.turn - t0 >= 6 && w.sleep == 0);
        w.use(give(w, Item.POTION, 5));
        T.check("зелье зоркости: чутьё на 40 ходов", w.detect >= 38);

        // свитки
        w = World.newGame(46);
        w.use(give(w, Item.SCROLL, 0));
        int unseen = 0;
        for (int i = 0; i < Level.N; i++) {
            if (w.lv.t[i] != Level.ROCK && w.lv.seen[i] == 0) {
                unseen++;
            }
        }
        T.check("свиток карты открывает весь уровень", unseen == 0);
        int ox = w.hx, oy = w.hy;
        w.use(give(w, Item.SCROLL, 1));
        T.check("свиток переноса: герой на полу вдали", w.lv.at(w.hx, w.hy) == Level.FLOOR
            && Math.max(Math.abs(w.hx - ox), Math.abs(w.hy - oy)) >= 8);
        Item up1 = give(w, Item.POTION, 3), up2 = give(w, Item.SCROLL, 5);
        w.use(give(w, Item.SCROLL, 3));
        T.check("свиток опознания: опознаёт вещи в сумке", w.known(up1) && w.known(up2));
        int wp = w.weapon.plus;
        w.use(give(w, Item.SCROLL, 4));
        T.check("свиток заточки: оружие +1", w.weapon.plus == wp + 1 && w.name(w.weapon).equals("Нож +1"));
        int ap = w.heroArmor();
        w.use(give(w, Item.SCROLL, 6));
        T.check("свиток оберега: защита +1", w.heroArmor() == ap + 1);
        w = T.world(47, 20, 15);
        Monster s1 = new Monster(10, 22, 15), s2 = new Monster(0, 20, 17);
        w.lv.mons.addElement(s1);
        w.lv.mons.addElement(s2);
        w.use(give(w, Item.SCROLL, 5));
        T.check("свиток грозы бьёт видимых: крыса гибнет, волколак ранен", !w.lv.mons.contains(s2) && s1.hp < s1.maxHp);

        // сумка
        w = T.world(48, 20, 15);
        while (w.inv.size() < World.MAX_INV) {
            give(w, Item.WEAPON, 1);
        }
        Item fl = new Item(Item.ARMOR, 2);
        fl.x = 20;
        fl.y = 15;
        w.lv.items.addElement(fl);
        boolean took = w.pickupOrWait();
        T.check("полная сумка (" + World.MAX_INV + "): вещь остаётся на полу", !took && w.lv.items.contains(fl)
            && logHas(w, "Сумка полна."));
        w.lv.items.removeAllElements();
        Item heal2 = new Item(Item.POTION, 0);
        heal2.x = 20;
        heal2.y = 15;
        w.lv.items.addElement(heal2);
        Item mine = null;
        for (int i = 0; i < w.inv.size(); i++) {
            Item it = (Item) w.inv.elementAt(i);
            if (it.kind == Item.POTION && it.sub == 0) {
                mine = it;
            }
        }
        int n0 = mine.num;
        took = w.pickupOrWait();
        T.check("полная сумка, но такое зелье ложится в стопку", took && mine.num == n0 + 1 && w.inv.size() == World.MAX_INV);

        // снаряжение
        w = T.world(49, 20, 15);
        Item sword = give(w, Item.WEAPON, 4);
        sword.plus = 1;
        int att0 = w.heroAtt();
        w.use(sword);
        T.check("меч +1 в руках: атака +1, урон " + w.dmgMin() + "-" + w.dmgMax(), w.weapon == sword && w.heroAtt() == att0 + 1
            && w.dmgMin() == 4 && w.dmgMax() == 10);
        Item mail = give(w, Item.ARMOR, 2);
        w.use(mail);
        T.check("кольчуга надета: защита 3", w.heroArmor() == 3);
        w.drop(sword);
        T.check("брошенный меч лежит под героем и снят с рук", w.weapon == null && w.lv.itemAt(20, 15) == sword
            && !w.inv.contains(sword) && w.dmgMax() == 2);

        // золото подбирается само
        w = T.world(50, 20, 15);
        Item g = new Item(Item.GOLD, 0);
        g.num = 37;
        g.x = 21;
        g.y = 15;
        w.lv.items.addElement(g);
        w.move(1, 0);
        T.check("золото поднимается шагом", w.gold == 37 && w.lv.items.size() == 0);

        // смерть
        w = T.world(51, 20, 15);
        w.hp = 1;
        w.armor = null;
        w.lv.mons.addElement(new Monster(11, 21, 15));
        for (int i = 0; i < 20 && !w.dead; i++) {
            w.endTurn();
        }
        T.check("смерть от лиха: dead, причина «Лихо»", w.dead && w.cause.equals("Лихо") && w.hp == 0
            && !w.move(0, 1));

        // победа
        w = T.world(52, 20, 15);
        Item fw = new Item(Item.FLOWER, 0);
        fw.x = 20;
        fw.y = 15;
        w.lv.items.addElement(fw);
        w.pickupOrWait();
        T.check("цвет папоротника - победа, +5000 очков", w.won && w.score() >= 5000);

        // спуск
        w = World.newGame(53);
        boolean noStairs = !w.descend();
        w.hx = w.lv.stairX;
        w.hy = w.lv.stairY;
        boolean down = w.descend();
        T.check("спуск только с лестницы, новая глубина 2", noStairs && down && w.depth == 2
            && w.lv.at(w.hx, w.hy) == Level.FLOOR);

        // сохранение: туда-обратно байт в байт и одинаковое продолжение
        int allSame = 0, cont = 0;
        for (int s = 1, tested = 0; tested < 30; s++) {
            World x = World.newGame(s * 13);
            Bot b = new Bot(x);
            b.run(150 + s * 10);
            if (x.dead || x.won) {
                continue; // мёртвый поход не сохраняется никогда
            }
            tested++;
            byte[] b1 = x.toBytes();
            World y = World.fromBytes(b1);
            if (y != null && Arrays.equals(b1, y.toBytes())) {
                allSame++;
            }
            if (y != null) {
                new Bot(x).run(200);
                new Bot(y).run(200);
                if (Arrays.equals(x.toBytes(), y.toBytes())) {
                    cont++;
                }
            }
        }
        T.check("сохранение -> загрузка -> сохранение даёт те же байты (30 походов)", allSame == 30);
        T.check("после загрузки игра идёт так же, как без неё (30 походов x 200 ходов)", cont == 30);
        T.check("размер сохранения " + World.newGame(1).toBytes().length + " байт (< 4 КБ)", World.newGame(1).toBytes().length < 4096);
        T.check("испорченное сохранение не загружается", World.fromBytes(new byte[] {1, 2, 3}) == null
            && World.fromBytes(null) == null);

        // таблица рекордов
        Top.mem = new java.util.Hashtable();
        Top t = Top.load();
        int[] sc = {50, 300, 120, 999, 10, 400, 5};
        for (int i = 0; i < sc.length; i++) {
            t.add(sc[i], 1, 1, "x" + i);
        }
        t.save();
        Top t2 = Top.load();
        T.check("рекорды: 5 лучших по убыванию, переживают запись", t2.n == 5 && t2.score[0] == 999 && t2.score[1] == 400
            && t2.score[4] == 50 && t2.who[0].equals("x3") && t2.add(1, 1, 1, "z") == -1);
        byte[] tb = Top.get(Top.TOP);
        T.check("рекорды пишутся в формате 2 (метка 0x7F, версия 2)", tb[0] == 0x7F && tb[1] == 2);

        newRules();
        String fp = SelfCheck.fingerprint();
        System.out.println("     отпечаток для GameSelfTests.ROGUE: \"" + fp + "\"");
        T.check("отпечаток стабилен", fp.equals(SelfCheck.fingerprint()));
        String sp = SelfCheck.speed(20);
        System.out.println("     скорость: " + sp);
        T.check("самопроверка скорости: в кадре нет drawString", sp.indexOf("drawString 0/кадр") >= 0);
        T.done("RulesTest");
    }

    // ================= новое: версии сохранений, кольца, игла, местность, герои =================

    /** Сохранение старой игры (формат 1 'ROG1') - так писал прежний World.write. */
    static byte[] oldBytes(World w) throws java.io.IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream o = new java.io.DataOutputStream(bo);
        o.writeInt(World.MAGIC);
        o.writeInt(w.seed);
        o.writeInt(w.rng.s);
        o.writeByte(w.depth);
        o.writeInt(w.turn);
        o.writeByte(w.hx);
        o.writeByte(w.hy);
        o.writeShort(w.hp);
        o.writeShort(w.maxHp);
        o.writeByte(w.lvl);
        o.writeInt(w.xp);
        o.writeByte(w.str);
        o.writeInt(w.gold);
        o.writeShort(w.poison);
        o.writeShort(w.sleep);
        o.writeShort(w.detect);
        o.writeShort(w.kills);
        o.writeInt(w.knownP);
        o.writeInt(w.knownS);
        o.writeByte(w.inv.size());
        for (int i = 0; i < w.inv.size(); i++) {
            Item it = (Item) w.inv.elementAt(i);
            o.writeByte(it.kind);
            o.writeByte(it.sub);
            o.writeShort(it.num);
            o.writeByte(it.plus);
        }
        o.writeByte(w.inv.indexOf(w.weapon));
        o.writeByte(w.inv.indexOf(w.armor));
        o.write(w.lv.t);
        o.write(w.lv.seen);
        o.writeByte(w.lv.stairX);
        o.writeByte(w.lv.stairY);
        o.writeByte(w.lv.mons.size());
        for (int i = 0; i < w.lv.mons.size(); i++) {
            Monster m = (Monster) w.lv.mons.elementAt(i);
            o.writeByte(m.type);
            o.writeByte(m.x);
            o.writeByte(m.y);
            o.writeShort(m.hp);
            o.writeShort(m.maxHp);
            o.writeBoolean(m.asleep);
            o.writeByte(m.fear);
            o.writeShort(m.stolen);
            o.writeByte(m.dx);
            o.writeByte(m.dy);
        }
        o.writeByte(w.lv.items.size());
        for (int i = 0; i < w.lv.items.size(); i++) {
            Item it = (Item) w.lv.items.elementAt(i);
            o.writeByte(it.kind);
            o.writeByte(it.sub);
            o.writeShort(it.num);
            o.writeByte(it.plus);
            o.writeByte(it.x);
            o.writeByte(it.y);
        }
        o.writeByte(w.log.size());
        for (int i = 0; i < w.log.size(); i++) {
            o.writeUTF((String) w.log.elementAt(i));
        }
        o.writeInt(w.logTotal);
        return bo.toByteArray();
    }

    static Monster boss(World w) {
        for (int i = 0; i < w.lv.mons.size(); i++) {
            Monster m = (Monster) w.lv.mons.elementAt(i);
            if (m.type == Monster.KOSCHEI) {
                return m;
            }
        }
        return null;
    }

    static void newRules() {
        // --- сохранения: старый формат 1 переводится, мусор и будущие версии отвергаются ---
        try {
            World x = World.newGame(321);
            new Bot(x).run(120);
            byte[] old = oldBytes(x);
            World y = World.fromBytes(old);
            T.check("старое сохранение ROG1 загружается (версия " + World.version(old) + "): герой, сумка, уровень",
                y != null && y.hx == x.hx && y.hy == x.hy && y.hp == x.hp && y.inv.size() == x.inv.size()
                && Arrays.equals(y.lv.t, x.lv.t) && y.lv.mons.size() == x.lv.mons.size() && y.lv.theme == Level.T_HALLS
                && y.name((Item) y.inv.elementAt(y.inv.size() - 1)).equals(x.name((Item) x.inv.elementAt(x.inv.size() - 1))));
            byte[] nb = y.toBytes();
            T.check("после загрузки пишется уже формат 2", World.version(nb) == 2 && World.fromBytes(nb) != null);
            new Bot(y).run(300);
            T.check("переведённый поход играется дальше (" + y.turn + " ходов)", y.turn > x.turn);
            int bad = 0;
            for (int cut = 1; cut < old.length; cut += 37) {
                byte[] part = new byte[cut];
                System.arraycopy(old, 0, part, 0, cut);
                if (World.fromBytes(part) != null) {
                    bad++;
                }
            }
            byte[] cur = World.newGame(5).toBytes();
            for (int cut = 1; cut < cur.length; cut += 41) {
                byte[] part = new byte[cut];
                System.arraycopy(cur, 0, part, 0, cut);
                if (World.fromBytes(part) != null) {
                    bad++;
                }
            }
            byte[] fut = (byte[]) cur.clone();
            fut[4] = 3;
            byte[] junk = (byte[]) cur.clone();
            for (int i = 60; i < junk.length; i += 3) {
                junk[i] = (byte) 0x7F;
            }
            boolean junkOk;
            try {
                World.fromBytes(junk);
                junkOk = true;
            } catch (Throwable e) {
                junkOk = false;
            }
            T.check("обрезанные сохранения (обоих форматов) и версия 3 отвергаются без исключений",
                bad == 0 && World.fromBytes(fut) == null && junkOk);
        } catch (Exception e) {
            T.check("старое сохранение: " + e, false);
        }

        // старая таблица рекордов (без метки версии) читается
        Top.mem = new java.util.Hashtable();
        Top.put(Top.TOP, oldTop());
        Top ot = Top.load();
        T.check("старая таблица рекордов (формат 1) читается", ot.n == 2 && ot.score[0] == 900 && ot.who[1].equals("Упырь")
            && ot.seed[0] == -1);
        Top.put(Top.TOP, new byte[] {0x7F, 9, 1, 2, 3});
        T.check("таблица рекордов версии из будущего - пустая, без падения", Top.load().n == 0);
        Top.put(Top.META, new byte[] {0x52, 0x47, 0x4D, 0x54, 7});
        Top.loadMeta();
        T.check("летопись версии из будущего - с нуля, странник открыт", Top.open == 1 && Top.runs == 0);
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream o = new java.io.DataOutputStream(bo);
            o.writeInt(Top.META_MAGIC);
            o.writeByte(1);
            o.writeInt(3);
            o.writeInt(0);
            o.writeByte(5);
            o.writeInt(40);
            o.writeByte(3);
            o.writeInt(0);
            o.writeInt(0);
            o.writeByte(0);
            Top.put(Top.META, bo.toByteArray());
            Top.loadMeta();
            boolean v1 = Top.runs == 3 && Top.best == 5 && Top.open == 3 && !Top.eco;
            Top.eco = true;
            Top.saveMeta();
            byte[] mb = Top.get(Top.META);
            Top.loadMeta();
            T.check("летопись версии 1 (без «Экономии») читается; пишется версия 2 с «Экономией»", v1 && mb[4] == 2
                && Top.eco && Top.runs == 3);
            Top.eco = false;
        } catch (java.io.IOException e) {
            T.check("летопись версии 1: " + e, false);
        }

        // --- кольца ---
        World w = T.world(60, 20, 15);
        Item r = new Item(Item.RING, Item.SIGHT);
        w.inv.addElement(r);
        String un = w.name(r);
        w.use(r);
        T.check("кольцо зоркости: «" + un + "» опознаётся надетым, видно на 8", !un.startsWith("Кольцо")
            && w.known(r) && w.ring == r && w.fovR() == 8 && w.lv.isVis(20, 23) && !w.lv.isVis(20, 24));
        w.use(r);
        T.check("обычное кольцо снимается", w.ring == null);
        Item cr = new Item(Item.RING, Item.CURSE);
        w.inv.addElement(cr);
        int att = w.heroAtt();
        w.use(cr);
        boolean stuck = !w.use(cr) && !w.drop(cr) && w.ring == cr;
        T.check("кольцо тяжести: -2 к атаке, не снять и не бросить", w.heroAtt() == att - 2 && stuck && w.known(cr));
        w.use(give(w, Item.SCROLL, 6));
        T.check("свиток оберега снимает порчу: кольцо снимается", !w.cursed() && w.use(cr) && w.ring == null);
        Item rg = give(w, Item.RING, Item.REGEN);
        w.use(rg);
        boolean early = w.known(rg);
        for (int i = 0; i < Item.RING_ID; i++) {
            w.endTurn();
        }
        T.check("кольцо живы опознаётся через " + Item.RING_ID + " ходов ношения", !early && w.known(rg));
        w.hp = 10;
        w.maxHp = 100;
        int h0 = w.hp;
        for (int i = 0; i < 24; i++) {
            w.endTurn();
        }
        int withRing = w.hp - h0;
        w.use(rg);
        h0 = w.hp;
        for (int i = 0; i < 24; i++) {
            w.endTurn();
        }
        T.check("кольцо живы: лечение быстрее (" + withRing + " против " + (w.hp - h0) + " за 24 хода)", withRing > w.hp - h0);
        w = T.world(67, 20, 15);
        Item mr = give(w, Item.RING, Item.MIGHT);
        int dm = w.dmgMax();
        w.use(mr);
        T.check("кольцо мощи: +2 к урону", w.dmgMax() == dm + 2);
        Item sh = give(w, Item.RING, Item.CURSE);
        Item id = give(w, Item.SCROLL, 3);
        World w2 = T.world(61, 20, 15);
        w2.inv.addElement(sh);
        w2.inv.addElement(id);
        w2.use(id);
        T.check("свиток опознания опознаёт и кольца", w2.known(sh));

        // --- Кощеева игла ---
        w = World.newGame(62);
        w.enter(10);
        Monster k = boss(w);
        w.lv.mons.removeAllElements();
        w.lv.mons.addElement(k);
        w.hx = k.x - 1;
        w.hy = k.y;
        if (!w.lv.walk(w.hx, w.hy)) {
            w.hx = k.x + 1;
        }
        w.see();
        k.hp = 1;
        w.kill(k);
        T.check("Кощей без иглы встаёт снова с половиной здоровья", w.lv.mons.contains(k) && k.hp == k.maxHp / 2
            && k.lives == 0);
        k.hp = 1;
        w.kill(k);
        T.check("второй раз - гибнет", !w.lv.mons.contains(k));
        w = World.newGame(63);
        w.enter(10);
        k = boss(w);
        Item needle = give(w, Item.NEEDLE, 0);
        boolean early2 = w.use(needle);
        w.hx = k.x - 1;
        w.hy = k.y;
        if (!w.lv.walk(w.hx, w.hy)) {
            w.hx = k.x + 1;
        }
        w.see();
        int khp = k.hp;
        boolean used = w.use(needle);
        T.check("игла: вдали от Кощея ломать нельзя; при нём -50 и больше не встанет", !early2 && used
            && k.hp <= khp - 50 + 1 && k.lives == 0 && !w.inv.contains(needle));
        int ng = 0, nd = 0;
        for (int s = 1; s <= 30; s++) {
            Level L = new Level();
            Gen.make(L, Gen.levelSeed(s, Gen.NEEDLE_DEPTH), Gen.NEEDLE_DEPTH);
            for (int i = 0; i < L.items.size(); i++) {
                if (((Item) L.items.elementAt(i)).kind == Item.NEEDLE) {
                    ng++;
                }
            }
            Level L8 = new Level();
            Gen.make(L8, Gen.levelSeed(s, 8), 8);
            for (int i = 0; i < L8.items.size(); i++) {
                if (((Item) L8.items.elementAt(i)).kind == Item.NEEDLE) {
                    nd++;
                }
            }
        }
        T.check("игла лежит на каждой 9-й глубине (" + ng + "/30) и только там", ng == 30 && nd == 0);

        // --- местность ---
        w = T.world(64, 20, 15);
        T.set(w.lv, 21, 15, Level.MUD);
        int t0 = w.turn;
        w.move(1, 0);
        T.check("шаг в топь стоит двух ходов", w.turn - t0 == 2 && w.hx == 21);
        w = T.world(65, 20, 15);
        T.set(w.lv, 21, 15, Level.LAVA);
        w.hp = w.maxHp = 100;
        w.move(1, 0);
        int burnt = 100 - w.hp;
        w.lv.distMap(w.hx, w.hy);
        T.check("жар жжёт героя (" + burnt + "), чудищам непроходим", burnt >= 4 && burnt <= 9 && !w.lv.mwalk(21, 15)
            && w.lv.walk(21, 15));
        w = T.world(66, 20, 15);
        w.lv.theme = Level.T_CAVE;
        w.see();
        boolean dark = !w.lv.isVis(25, 15);
        w.lv.lit[15 * Level.W + 25] = 1;
        w.see();
        T.check("грибницы: зрение 4, освещённое грибами видно до 8", w.fovR() == 4 && dark && w.lv.isVis(25, 15)
            && !w.lv.isVis(26, 15));

        // --- герои ---
        World z = World.newGame(70, 2);
        World sp = World.newGame(70, 3);
        T.check("знахарка: две живых воды, все зелья известны, 18 ОЗ", z.knownP == 63 && z.maxHp == 18
            && ((Item) z.inv.elementAt(2)).num == 2);
        T.check("лазутчик: нож +1, кольцо тени надето и опознано, свиток переноса", sp.weapon.plus == 1
            && sp.wearing(Item.SHADOW) && sp.known(sp.ring) && sp.inv.size() == 5);
        T.check("одно зерно - одно подземелье для любого героя", Arrays.equals(z.lv.t, sp.lv.t));

        // --- летопись: открытие героев ---
        Top.mem = new java.util.Hashtable();
        World d = World.newGame(71);
        d.depth = 4;
        d.kills = 10;
        int opened = Top.record(d);
        T.check("глубина 4 открывает ратника", opened == 2 && (Top.open & 2) != 0);
        d.depth = 7;
        d.kills = 55;
        opened = Top.record(d);
        Top.loadMeta();
        T.check("глубина 7 и 60 убитых всего открывают лазутчика и знахарку; летопись переживает запись",
            opened == 12 && Top.open == 15 && Top.runs == 2 && Top.slain == 65 && Top.best == 7);
    }

    /** Таблица рекордов в старом формате: байт n + (int очки, байт глубина, байт уровень, UTF). */
    static byte[] oldTop() {
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream o = new java.io.DataOutputStream(bo);
            o.writeByte(2);
            o.writeInt(900);
            o.writeByte(5);
            o.writeByte(6);
            o.writeUTF("Волколак");
            o.writeInt(300);
            o.writeByte(3);
            o.writeByte(3);
            o.writeUTF("Упырь");
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }
}
