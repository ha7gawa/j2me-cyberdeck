package games.rogue;

/** Карта расстояний и поведение чудищ. */
public class AiTest {
    static Monster put(World w, int type, int x, int y) {
        Monster m = new Monster(type, x, y);
        w.lv.mons.addElement(m);
        return m;
    }

    static int cheb(Monster m, World w) {
        return Math.max(Math.abs(m.x - w.hx), Math.abs(m.y - w.hy));
    }

    static boolean logHas(World w, String s) {
        for (int i = 0; i < w.log.size(); i++) {
            if (((String) w.log.elementAt(i)).indexOf(s) >= 0) {
                return true;
            }
        }
        return false;
    }

    public static void main(String[] a) {
        // карта расстояний обходит стену
        Level L = T.open();
        for (int y = 1; y <= 24; y++) {
            T.set(L, 22, y, Level.WALL);
        }
        L.distMap(20, 15);
        T.check("карта расстояний: обход стены снизу = 20 шагов", L.dist[15 * Level.W + 24] == 20);
        T.check("карта расстояний: по прямой 2 шага, сквозь стену нельзя", L.dist[15 * Level.W + 21] == 1
            && L.dist[15 * Level.W + 22] == Level.FAR);
        L = T.open();
        for (int y = 1; y < Level.H - 1; y++) {
            T.set(L, 21, y, Level.WALL);
        }
        T.set(L, 21, 15, Level.ODOOR);
        L.distMap(20, 15);
        T.check("через дверь - только прямо: до (22,16) через дверь (21,15) 3 шага, а не 2",
            L.dist[16 * Level.W + 22] == 3 && L.dist[15 * Level.W + 22] == 2);

        // погоня по запаху вокруг стены
        World w = T.world(5, 20, 15);
        for (int y = 13; y <= 17; y++) {
            T.set(w.lv, 22, y, Level.WALL);
        }
        w.hp = w.maxHp = 1000;
        Monster m = put(w, 0, 24, 15);
        Fov.compute(w.lv, 20, 15, 6);
        boolean hiddenAtStart = !w.lv.isVis(24, 15);
        int turns = 0;
        boolean onFloor = true;
        while (cheb(m, w) > 1 && turns < 20) {
            w.endTurn();
            turns++;
            onFloor &= w.lv.walk(m.x, m.y);
        }
        T.check("чудище за стеной (не видно героя) чует и обходит стену за " + turns + " ходов", hiddenAtStart && turns <= 6 && onFloor);

        // на настоящих уровнях: чудище в пределах запаха всегда доходит до героя
        int ok = 0, tried = 0;
        for (int s = 1; s <= 60; s++) {
            World g = World.newGame(s);
            g.lv.mons.removeAllElements();
            g.hp = g.maxHp = 1000;
            g.lv.distMap(g.hx, g.hy);
            int pos = -1;
            for (int i = 0; i < Level.N && pos < 0; i++) {
                int d = g.lv.dist[i];
                if (d >= 5 && d <= World.SMELL && g.lv.t[i] == Level.FLOOR || d >= 5 && d <= World.SMELL && g.lv.t[i] == Level.CORR) {
                    pos = i;
                }
            }
            if (pos < 0) {
                continue;
            }
            tried++;
            Monster r = put(g, 0, pos % Level.W, pos / Level.W);
            int start = g.lv.dist[pos];
            int t = 0;
            while (cheb(r, g) > 1 && t < start + 3) {
                g.endTurn();
                t++;
            }
            if (cheb(r, g) <= 1) {
                ok++;
            }
        }
        T.check("на настоящих уровнях чудище в " + World.SMELL + " шагах доходит до героя (" + ok + "/" + tried + ")", ok == tried && tried > 30);

        // спящее чудище вне поля зрения не двигается
        w = T.world(6, 5, 5);
        Monster sl = put(w, 5, 30, 25);
        sl.asleep = true;
        for (int i = 0; i < 30; i++) {
            w.endTurn();
        }
        T.check("спящее чудище вне поля зрения стоит и спит", sl.x == 30 && sl.y == 25 && sl.asleep);

        // бродячее (не спит, далеко) - ходит, но только по полу
        w = T.world(7, 5, 5);
        Monster wd = put(w, 5, 30, 25);
        boolean moved = false, floor = true;
        for (int i = 0; i < 30; i++) {
            w.endTurn();
            moved |= wd.x != 30 || wd.y != 25;
            floor &= w.lv.walk(wd.x, wd.y);
        }
        T.check("бодрствующее чудище вдали бродит по полу", moved && floor);

        // трусливое при малом здоровье убегает
        w = T.world(8, 20, 15);
        w.hp = w.maxHp = 1000;
        Monster fl = put(w, 1, 21, 15);
        fl.hp = 1;
        w.endTurn();
        int d1 = cheb(fl, w);
        w.endTurn();
        w.endTurn();
        T.check("анчутка с 1 ОЗ убегает (расстояние " + d1 + " -> " + cheb(fl, w) + ")", d1 > 1 && cheb(fl, w) > d1);

        // стрелок стреляет издали
        w = T.world(9, 20, 15);
        w.hp = w.maxHp = 1000;
        put(w, 4, 24, 15);
        for (int i = 0; i < 6; i++) {
            w.endTurn();
        }
        T.check("домовой швыряет камни издали", logHas(w, "швыряет камень") && w.hp < 1000);

        // косой шаг в дверь запрещён
        w = T.world(10, 20, 15);
        T.set(w.lv, 21, 16, Level.ODOOR);
        boolean diag = w.move(1, 1);
        T.check("герой не ходит в дверь наискосок", !diag && w.hx == 20 && w.hy == 15);

        // чудище открывает закрытую дверь
        w = T.world(11, 20, 15);
        for (int y = 1; y < Level.H - 1; y++) {
            T.set(w.lv, 23, y, Level.WALL);
        }
        T.set(w.lv, 23, 15, Level.DOOR);
        w.hp = w.maxHp = 1000;
        Monster dm = put(w, 0, 25, 15);
        for (int i = 0; i < 6; i++) {
            w.endTurn();
        }
        T.check("чудище открывает дверь и приходит", w.lv.at(23, 15) == Level.ODOOR && cheb(dm, w) <= 1);

        // кикимора ворует золото и убегает; убитая - отдаёт
        w = T.world(12, 20, 15);
        w.hp = w.maxHp = 1000;
        w.gold = 200;
        Monster th = put(w, 2, 21, 15);
        for (int i = 0; i < 30 && th.stolen == 0; i++) {
            w.endTurn();
        }
        boolean stole = th.stolen > 0 && w.gold == 200 - th.stolen && cheb(th, w) > 1;
        int stolen = th.stolen;
        th.x = w.hx + 1;
        th.y = w.hy;
        th.hp = 1;
        w.kill(th);
        Item drop = w.lv.itemAt(w.hx + 1, w.hy);
        T.check("кикимора крадёт " + stolen + " зол., исчезает, а убитая роняет их", stole && drop != null
            && drop.kind == Item.GOLD && drop.num == stolen);

        // упырь пьёт кровь: лечится от удара
        w = T.world(13, 20, 15);
        w.hp = w.maxHp = 1000;
        w.armor = null;
        Monster up = put(w, 7, 21, 15);
        up.hp = 5;
        for (int i = 0; i < 20; i++) {
            w.endTurn();
        }
        T.check("упырь лечится, нанося раны (" + up.hp + " ОЗ)", up.hp > 5);

        // страх: чудища бегут
        w = T.world(14, 20, 15);
        w.hp = w.maxHp = 1000;
        Monster fr = put(w, 5, 22, 15);
        Item sc = new Item(Item.SCROLL, 2);
        w.inv.addElement(sc);
        w.use(sc);
        w.endTurn();
        w.endTurn();
        T.check("свиток страха: леший бежит (расстояние " + cheb(fr, w) + ")", fr.fear > 0 && cheb(fr, w) > 2);

        // новые чудища прибывают со временем
        w = T.world(15, 20, 15);
        w.hp = w.maxHp = 1000;
        for (int i = 0; i < 300; i++) {
            w.endTurn();
        }
        T.check("за 300 ходов прибыли новые чудища (" + w.lv.mons.size() + ")", w.lv.mons.size() >= 2);

        // шиш: завидев героя, визжит - спящие в 12 клетках просыпаются и идут издалека
        w = T.world(16, 20, 15);
        w.hp = w.maxHp = 1000;
        Monster sh = put(w, Monster.SHISH, 24, 15);
        Monster far = put(w, 5, 31, 25);
        far.asleep = true;
        Monster farther = put(w, 5, 38, 2);
        farther.asleep = true;
        w.endTurn();
        T.check("шиш визжит: соседи просыпаются и идут на героя, дальние спят", logHas(w, "визжит") && !far.asleep
            && far.hunt > 0 && farther.asleep);
        int d0 = cheb(far, w);
        for (int i = 0; i < 6; i++) {
            w.endTurn();
        }
        T.check("созванный леший идёт к герою издалека (" + d0 + " -> " + cheb(far, w) + ")", cheb(far, w) < d0);
        T.check("шиш, прокричав, сам лезет в драку (" + cheb(sh, w) + ")", cheb(sh, w) <= 1);

        // игоша делится от ударов
        w = T.world(17, 20, 15);
        Monster ig = put(w, Monster.IGOSHA, 21, 15);
        ig.hp = ig.maxHp = 200;
        for (int i = 0; i < 10 && w.lv.mons.size() == 1; i++) {
            w.heroAttack(ig);
        }
        T.check("игоша делится надвое (" + w.lv.mons.size() + " шт.), здоровье поровну", w.lv.mons.size() == 2
            && logHas(w, "делится") && ((Monster) w.lv.mons.elementAt(1)).hp <= ig.hp);

        // бука: в засаде не видна, вплотную - двойной удар
        w = T.world(18, 20, 15);
        w.hp = w.maxHp = 1000;
        w.armor = null;
        Monster bk = put(w, Monster.BUKA, 23, 15);
        w.endTurn();
        boolean unseen = !View.showMon(w, bk) && !w.monsterInView() && bk.x == 23;
        w.move(1, 0);
        w.move(1, 0);
        T.check("бука прячется (не видна в поле зрения), выскакивает, когда герой рядом", unseen && !bk.hidden
            && logHas(w, "выскакивает") && View.showMon(w, bk));

        // истукан не ходит, но стреляет
        w = T.world(19, 20, 15);
        w.hp = w.maxHp = 1000;
        Monster id = put(w, Monster.IDOL, 25, 15);
        for (int i = 0; i < 12; i++) {
            w.endTurn();
        }
        T.check("истукан стоит на месте и мечет шипы", id.x == 25 && id.y == 15 && logHas(w, "каменный шип"));

        // мара идёт сквозь стену
        w = T.world(20, 10, 15);
        w.hp = w.maxHp = 1000;
        for (int y = 1; y < Level.H - 1; y++) {
            T.set(w.lv, 14, y, Level.WALL);
            T.set(w.lv, 15, y, Level.WALL);
        }
        Monster ma = put(w, Monster.MARA, 18, 15);
        for (int i = 0; i < 20 && cheb(ma, w) > 1; i++) {
            w.endTurn();
        }
        T.check("мара проходит сквозь стену к герою", cheb(ma, w) <= 1);
        int mh = w.maxHp;
        for (int i = 0; i < 60; i++) {
            w.endTurn();
        }
        T.check("мара тянет силы: наибольшее здоровье падает (" + mh + " -> " + w.maxHp + ")", w.maxHp < mh);

        // кольцо тени: спящие почти не просыпаются, запах короче
        int wakeN = 0, wakeS = 0;
        for (int s = 0; s < 40; s++) {
            World wa = T.world(100 + s, 20, 15);
            World b = T.world(100 + s, 20, 15);
            Item r = new Item(Item.RING, Item.SHADOW);
            b.inv.addElement(r);
            b.ring = r;
            Monster ma2 = put(wa, 0, 24, 15), mb = put(b, 0, 24, 15);
            ma2.asleep = mb.asleep = true;
            for (int i = 0; i < 3; i++) {
                wa.endTurn();
                b.endTurn();
            }
            wakeN += ma2.asleep ? 0 : 1;
            wakeS += mb.asleep ? 0 : 1;
        }
        T.check("кольцо тени: спящие просыпаются реже (" + wakeS + " против " + wakeN + " из 40)", wakeS * 2 < wakeN);

        T.done("AiTest");
    }
}
