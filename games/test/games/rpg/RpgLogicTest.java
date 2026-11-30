package games.rpg;

import java.util.Random;

import javax.microedition.lcdui.Font;

/** Проверки логики без экрана: карты, переходы, сюжет, бой, уровни, лавка, постоялый двор, сохранение. */
public class RpgLogicTest {
    static Font small = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    /** Шрифт телефона крупнее шрифта-подмены (12-13 px против 10), поэтому вёрстку проверяем средним (12 px). */
    static Font big = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_MEDIUM);

    public static void main(String[] args) {
        maps();
        exitsAndNpcs();
        reach();
        movement();
        story();
        formulas();
        leveling();
        shopAndInn();
        saving();
        battleRules();
        battleKeys();
        texts();
        encounters();
        synergies();
        newEnemies();
        difficulty();
        sideQuest();
        newGamePlus();
        saveVersions();
        titleFlow();
        Check.done("RpgLogicTest");
    }

    static Engine game(long seed) {
        Engine e = new Engine(small, 114, seed);
        e.newGame();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        return e;
    }

    // ---------- Карты ----------
    static void maps() {
        boolean rect = true, chars = true;
        for (int m = 0; m < World.MAP.length; m++) {
            for (int y = 0; y < World.h(m); y++) {
                String r = World.MAP[m][y];
                rect &= r.length() == World.w(m);
                for (int x = 0; x < r.length(); x++) {
                    chars &= World.TILES.indexOf(r.charAt(x)) >= 0;
                }
            }
        }
        Check.ok("карты прямоугольные", rect);
        Check.ok("все символы карт известны", chars);
        boolean spr = true;
        for (int i = 0; i < Art.enemyArts(); i++) {
            String[] rows = Art.enemyRows(i);
            spr &= rows.length == 16;
            for (int y = 0; y < rows.length; y++) {
                spr &= rows[y].length() == 16;
            }
        }
        Check.ok("рисунки врагов 16x16", spr);
        Check.ok("карта видна целиком не меньше экрана (8x10 клеток)",
            World.w(0) >= 8 && World.h(0) >= 10 && World.w(2) >= 8 && World.h(2) >= 10);
    }

    static void exitsAndNpcs() {
        boolean ok = true;
        for (int i = 0; i < World.EXIT.length; i++) {
            int[] x = World.EXIT[i];
            boolean src = x[1] >= 0 && x[2] >= 0 && x[1] < World.w(x[0]) && x[2] < World.h(x[0])
                && !World.solid(World.tile(x[0], x[1], x[2]));
            boolean dst = x[4] >= 0 && x[5] >= 0 && x[4] < World.w(x[3]) && x[5] < World.h(x[3])
                && !World.solid(World.tile(x[3], x[4], x[5])) && World.exitAt(x[3], x[4], x[5]) < 0;
            boolean back = false;
            for (int j = 0; j < World.EXIT.length; j++) {
                back |= World.EXIT[j][0] == x[3] && World.EXIT[j][3] == x[0];
            }
            if (!(src && dst && back)) {
                System.out.println("  плохой переход " + i);
            }
            ok &= src && dst && back;
        }
        Check.ok("каждый переход ведёт на проходимую клетку и есть обратный", ok);
        boolean npc = true;
        for (int i = 0; i < World.NPC.length; i++) {
            int[] n = World.NPC[i];
            boolean solid = World.solid(World.tile(n[0], n[1], n[2]));
            boolean good = n[3] < 0 ? solid : !solid;
            good &= World.exitAt(n[0], n[1], n[2]) < 0;
            if (!good) {
                System.out.println("  плохой житель " + i);
            }
            npc &= good;
        }
        Check.ok("жители стоят на проходимых клетках, невидимые - на стенах/колодцах", npc);
    }

    /** Поиск в ширину по всем картам, переходы как рёбра. */
    static boolean[][] flood(Engine e) {
        boolean[][] seen = new boolean[3][];
        for (int m = 0; m < 3; m++) {
            seen[m] = new boolean[World.w(m) * World.h(m)];
        }
        int[] q = new int[4000];
        int qh = 0, qt = 0;
        q[qt++] = e.p.map * 1000 + e.p.y * World.w(e.p.map) + e.p.x;
        seen[e.p.map][e.p.y * World.w(e.p.map) + e.p.x] = true;
        while (qh < qt) {
            int c = q[qh++], m = c / 1000, w = World.w(m), x = c % 1000 % w, y = c % 1000 / w;
            for (int d = 0; d < 4; d++) {
                int nx = x + World.DX[d], ny = y + World.DY[d];
                int ex = World.exitAt(m, nx, ny);
                int nm = m;
                if (ex >= 0) {
                    if (m == World.VILLAGE && e.p.stage == 0) {
                        continue;
                    }
                    nm = World.EXIT[ex][3];
                    nx = World.EXIT[ex][4];
                    ny = World.EXIT[ex][5];
                } else if (nx < 0 || ny < 0 || nx >= w || ny >= World.h(m) || World.solid(World.tile(m, nx, ny))
                        || e.npcAt(m, nx, ny) >= 0) {
                    continue;
                }
                int k = ny * World.w(nm) + nx;
                if (!seen[nm][k]) {
                    seen[nm][k] = true;
                    q[qt++] = nm * 1000 + k;
                }
            }
        }
        return seen;
    }

    static boolean near(boolean[][] seen, int id) {
        int[] n = World.NPC[id];
        for (int d = 0; d < 4; d++) {
            int x = n[1] + World.DX[d], y = n[2] + World.DY[d];
            if (x >= 0 && y >= 0 && x < World.w(n[0]) && y < World.h(n[0]) && seen[n[0]][y * World.w(n[0]) + x]) {
                return true;
            }
        }
        return false;
    }

    static void reach() {
        Engine e = game(1);
        e.p.stage = 0;
        boolean[][] s0 = flood(e);
        Check.ok("этап 0: лес закрыт (Степан не пускает)", !s0[World.FOREST][1 * World.w(1) + 10]);
        Check.ok("этап 0: Фрол, Марфа, Ульяна достижимы", near(s0, 0) && near(s0, 4) && near(s0, 1));
        e.p.stage = 1;
        boolean[][] s1 = flood(e);
        Check.ok("этап 1: Агния, родник, Волчий лог достижимы", near(s1, 9) && near(s1, 10) && near(s1, 12));
        Check.ok("этап 1: пещера закрыта валуном", !s1[World.CAVE][16 * World.w(2) + 6]);
        e.p.stage = 3;
        boolean[][] s3 = flood(e);
        boolean all = true;
        for (int i = 0; i < World.NPC.length; i++) {
            if (Story.visible(i, e.p) && !near(s3, i)) {
                System.out.println("  недостижим житель " + i);
                all = false;
            }
        }
        Check.ok("этап 3: пещера открыта, все жители и сундуки достижимы", s3[World.CAVE][16 * World.w(2) + 6] && all);
    }

    // ---------- Ходьба ----------
    static void movement() {
        Engine e = game(2);
        Party p = e.p;
        Check.ok("старт у кузни (3,10)", p.map == 0 && p.x == 3 && p.y == 10);
        Check.ok("в дверь (стена сруба) не пройти", !e.tryMove(1) && p.y == 10);
        Check.ok("в Егора не пройти", !e.tryMove(2) && p.x == 3);
        Check.ok("на тропу - можно", e.tryMove(3) && p.x == 4 && p.steps == 1);
        // к воротам на этапе 0
        p.x = 7;
        p.y = 12;
        e.tryMove(0);
        Check.ok("этап 0: ворота закрыты, говорит Степан", p.map == 0 && p.y == 12 && e.mode == Engine.M_TALK
            && "Степан".equals(e.who));
        e.key(Engine.K_OK);
        e.key(Engine.K_OK);
        p.stage = 1;
        e.tryMove(0);
        Check.ok("этап 1: переход в лес на (10,1)", p.map == World.FOREST && p.x == 10 && p.y == 1);
        e.tryMove(1);
        Check.ok("обратно в село на (7,12)", p.map == World.VILLAGE && p.x == 7 && p.y == 12);
    }

    // ---------- Сюжет ----------
    static void story() {
        Engine e = game(3);
        Party p = e.p;
        p.x = 3;
        p.y = 4;
        p.dir = 1;
        e.interact();
        int pages = 0;
        while (e.mode == Engine.M_TALK && pages < 50) {
            e.key(Engine.K_OK);
            pages++;
        }
        Check.ok("Фрол: этап 1, +3 зелья, +40 монет", p.stage == 1 && p.items[0] == 3 && p.gold == 50);
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("Фрол второй раз ничего не даёт", p.items[0] == 3 && p.gold == 50);
        // Ратко до Агнии - только слова
        p.map = World.FOREST;
        p.x = 17;
        p.y = 9;
        p.dir = 3;
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("Ратко без Агнии: боя нет", e.mode == Engine.M_MAP && p.stage == 1);
        // Агния
        p.x = 3;
        p.y = 7;
        p.dir = 1;
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("Агния вступила, этап 2, её уровень = уровню Мирона", p.stage == 2 && p.has[1] && p.lv[1] == p.lv[0]
            && p.hp[1] == p.maxHp(1));
        Check.ok("Агния исчезла с карты", e.npcAt(World.FOREST, 3, 6) < 0);
        p.x = 17;
        p.y = 9;
        p.dir = 3;
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("Ратко на этапе 2: бой со стаей, бежать нельзя", e.mode == Engine.M_BATTLE && !e.bt.canRun
            && e.bt.n == 3 && e.bt.et[1] == 3);
        Check.ok("сценка ждёт конца боя (очередь не пуста)", e.busy());
        // выиграть бой «вручную»: обнулить врагов
        Battle b = e.bt;
        for (int i = 0; i < b.n; i++) {
            b.ehp[i] = 1;
        }
        b.pick(Battle.C_ATTACK, 0, 0);
        int guard = 0;
        while (e.mode == Engine.M_BATTLE && guard++ < 200) {
            if (e.bt.state == Battle.CHOOSE) {
                e.bt.pick(Battle.C_ATTACK, 0, e.bt.firstEnemy());
            } else {
                e.battleAdvance();
            }
        }
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("после боя Ратко вступил, этап 3", p.stage == 3 && p.has[2]);
        // сундук: один раз
        p.x = 2;
        p.y = 9;
        p.dir = 2;
        int w = p.items[Data.IT_WATER];
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("сундук открывается один раз", p.items[Data.IT_WATER] == w + 1 && (p.flags & 1) != 0
            && Story.look(17, p) == World.L_OPEN);
    }

    // ---------- Формулы ----------
    static void formulas() {
        Party p = new Party();
        p.join(0);
        Battle b = new Battle(p, new int[] {0}, new Random(5), true, false);
        boolean in = true;
        int crit = 0;
        for (int i = 0; i < 2000; i++) {
            int d = b.damage(30, 10, 100, false, true);
            if (b.lastCrit) {
                crit++;
                in &= d == 45;
            } else {
                in &= d >= 25 * 88 / 100 && d <= 25 * 112 / 100;
            }
        }
        Check.ok("урон (30-10/2)*(88..112)%, крит = 30*1.5", in);
        Check.ok("криты примерно 1/16 (" + crit + " из 2000)", crit > 60 && crit < 200);
        Check.eq("урон не меньше 1", 1, b.damage(1, 50, 100, false, false));
        boolean pierce = true;
        for (int i = 0; i < 100; i++) {
            int d = b.damage(40, 30, 150, true, false);
            pierce &= d >= 60 * 88 / 100 && d <= 60 * 112 / 100;
        }
        Check.ok("меткий выстрел не смотрит на защиту", pierce);
        // детерминизм: два одинаковых боя с одним зерном
        String a = replay(77), c = replay(77), d = replay(78);
        Check.ok("бой с одним зерном повторяется слово в слово", a.equals(c));
        Check.ok("с другим зерном - иначе", !a.equals(d));
        // защита
        p.hp[0] = 40;
        b.hdef[0] = true;
        b.hitHero(0, 10);
        Check.eq("защита вдвое уменьшает урон", 35, p.hp[0]);
    }

    static String replay(long seed) {
        Party p = new Party();
        p.join(0);
        p.join(1);
        Battle b = new Battle(p, new int[] {0, 1, 0}, new Random(seed), true, false);
        StringBuffer sb = new StringBuffer();
        for (int guard = 0; guard < 300 && (b.state == Battle.CHOOSE || b.state == Battle.ACT); guard++) {
            if (b.state == Battle.CHOOSE) {
                b.pick(Battle.C_ATTACK, 0, b.firstEnemy());
            } else if (b.next()) {
                sb.append(b.msg).append('\n');
            }
        }
        return sb.toString();
    }

    // ---------- Уровни ----------
    static void leveling() {
        Check.eq("опыт до 2-го уровня", 15, Data.xpFor(2));
        Check.eq("опыт до 3-го уровня", 55, Data.xpFor(3));
        Check.eq("опыт до 4-го уровня", 130, Data.xpFor(4));
        boolean mono = true;
        for (int l = 2; l <= Data.MAX_LV; l++) {
            mono &= Data.xpFor(l) - Data.xpFor(l - 1) > Data.xpFor(l - 1) - Data.xpFor(Math.max(1, l - 2));
        }
        Check.ok("каждый следующий уровень дороже", mono);
        Party p = new Party();
        p.join(0);
        p.hp[0] = 10;
        int got = p.addXp(0, 55);
        Check.ok("55 опыта: сразу 3-й уровень (+2)", got == 2 && p.lv[0] == 3);
        Check.ok("характеристики = база + 2 прибавки", p.maxHp(0) == 42 + 18 && p.atk(0) == 12 + 6 && p.def(0) == 6 + 4);
        Check.eq("текущая жизнь тоже выросла", 28, p.hp[0]);
        Check.ok("Удар молота - с 1-го, Размах - с 4-го", p.knows(0, 0) && !p.knows(0, 1));
        p.addXp(0, 75);
        Check.ok("на 4-м уровне - Размах", p.lv[0] == 4 && p.knows(0, 1));
        Check.ok("чужие умения не знает", !p.knows(0, 2));
        p.addXp(0, 1000000);
        Check.eq("уровень не выше предельного", Data.MAX_LV, p.lv[0]);
    }

    // ---------- Лавка и постой ----------
    static void shopAndInn() {
        Engine e = game(4);
        Party p = e.p;
        p.gold = 100;
        e.sub = 1;
        e.fillShop();
        boolean tier2 = false;
        for (int i = 0; i < e.shopN; i++) {
            tier2 |= e.shop[i] >= 100 && e.shopPrice(e.shop[i]) == Data.WPN_PRICE[2];
        }
        Check.ok("до этапа 3 нет снаряжения 2-го уровня", !tier2 && e.shopN == 5);
        e.buy(Data.IT_POTION);
        Check.ok("купить зелье: -12 монет, +1 зелье", p.gold == 88 && p.items[0] == 1);
        int atk = p.atk(0);
        Check.ok("меч не по карману - не купить", !e.buy(100) && p.gold == 88 && p.wpn[0] == 0);
        p.gold = 200;
        e.buy(100);
        Check.ok("меч: -90 монет, атака +6", p.gold == 110 && p.atk(0) == atk + 6 && p.wpn[0] == 1);
        p.gold = 5;
        int before = p.items[0];
        Check.ok("без денег не купить", !e.buy(Data.IT_POTION) && p.gold == 5 && p.items[0] == before);
        p.items[Data.IT_HIDE] = 2;
        e.sub = 2;
        e.fillShop();
        Check.ok("продать шкуру: +8", p.sell(Data.IT_HIDE) && p.gold == 13 && p.items[Data.IT_HIDE] == 1);
        Check.ok("продать нечего - нельзя", !p.sell(Data.IT_GEM) && p.gold == 13);
        // постоялый двор через сценку
        p.hp[0] = 1;
        p.gold = 8;
        p.map = 0;
        p.x = 12;
        p.y = 4;
        p.dir = 1;
        e.mode = Engine.M_MAP;
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("Ульяна спрашивает «Да/Нет»", e.mode == Engine.M_ASK);
        e.key(Engine.K_OK);
        Check.ok("постой: 8 монет, жизнь полная", p.gold == 0 && p.hp[0] == p.maxHp(0));
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        p.hp[0] = 1;
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        e.key(Engine.K_OK);
        Check.ok("без денег не лечит", p.hp[0] == 1 && "Ульяна".equals(e.who));
        // предметы
        Party q = new Party();
        q.join(0);
        q.join(1);
        q.items[0] = 1;
        q.items[2] = 1;
        q.hp[0] = q.maxHp(0) - 10;
        Check.eq("зелье лечит не выше предела", 10, q.use(0, 0));
        Check.ok("живая вода не действует на живого", q.use(2, 0) < 0 && q.items[2] == 1);
        q.hp[1] = 0;
        Check.ok("живая вода поднимает павшего на половину жизни", q.use(2, 1) == q.maxHp(1) / 2 && q.items[2] == 0);
    }

    // ---------- Сохранение ----------
    static void saving() {
        Engine e = game(5);
        Party p = e.p;
        p.stage = 3;
        p.flags = 5;
        p.gold = 1234;
        p.join(1);
        p.join(2);
        p.addXp(0, 300);
        p.hp[2] = 7;
        p.wpn[0] = 2;
        p.arm[1] = 1;
        p.items[4] = 9;
        p.map = 2;
        p.x = 8;
        p.y = 9;
        p.dir = 3;
        p.steps = 4321;
        p.battles = 42;
        byte[] a = p.save();
        Party l = Party.load(a);
        byte[] b = l.save();
        boolean same = a.length == b.length;
        for (int i = 0; same && i < a.length; i++) {
            same = a[i] == b[i];
        }
        Check.ok("сохранение -> загрузка -> сохранение: байты те же (" + a.length + " байт)", same);
        Check.ok("поля после загрузки", l.stage == 3 && l.gold == 1234 && l.lv[0] == p.lv[0] && l.hp[2] == 7
            && l.wpn[0] == 2 && l.items[4] == 9 && l.map == 2 && l.x == 8 && l.dir == 3 && l.has[2] && l.battles == 42);
        a[0] = 99;
        Check.ok("чужая версия не грузится", Party.load(a) == null);
        Check.ok("пустое не грузится", Party.load(null) == null && Party.load(new byte[3]) == null);
        // гибель -> к сохранению
        e.saveGame();
        p.gold = 999;
        p.hp[0] = 0;
        e.mode = Engine.M_OVER;
        e.key(Engine.K_OK);
        Check.ok("после гибели: сохранение, все живы, половина монет", e.mode == Engine.M_MAP && e.p.gold == 617
            && e.p.hp[0] == e.p.maxHp(0) && e.p.map == 2);
        Check.ok("в бою не автосохраняемся", true);
        e.mode = Engine.M_BATTLE;
        Check.ok("canAutosave: в бою нельзя, на карте можно", !e.canAutosave() && setMode(e, Engine.M_MAP).canAutosave());
    }

    static Engine setMode(Engine e, int m) {
        e.mode = m;
        return e;
    }

    // ---------- Правила боя ----------
    static void battleRules() {
        Party p = new Party();
        p.join(0);
        p.join(1);
        Battle b = new Battle(p, new int[] {Data.BOSS}, new Random(1), false, true);
        Check.ok("в бою с Лихом бежать нельзя", !b.canRun);
        b.key(5); // Атака? курсор 0 - атака; проверим «Бежать»
        b.key(6);
        b.ui = Battle.U_MAIN;
        b.cur = Battle.C_RUN;
        b.key(5);
        Check.ok("«Бежать» в особом бою - подсказка", "Не убежать!".equals(b.tip) && b.state == Battle.CHOOSE);
        // сон: спящий герой пропускает ход и не получает приказ в следующем раунде
        Battle s2 = new Battle(p, new int[] {0}, new Random(2), true, false);
        s2.hsleep[0] = 3;
        s2.esleep[0] = 9;
        s2.pick(Battle.C_DEFEND, 0, 0);
        s2.pick(Battle.C_DEFEND, 0, 0);
        boolean slept = false;
        int guard = 0;
        while (s2.state == Battle.ACT && guard++ < 20) {
            if (s2.next() && "Мирон спит.".equals(s2.msg)) {
                slept = true;
            }
        }
        Check.ok("спящий Мирон пропускает ход, приказ - сразу Агнии", slept && s2.state == Battle.CHOOSE
            && s2.actor == 1);
        // яд не убивает
        Party q = new Party();
        q.join(0);
        Battle y = new Battle(q, new int[] {1}, new Random(3), true, false);
        y.hpois[0] = true;
        y.esleep[0] = 5;
        q.hp[0] = 2;
        y.pick(Battle.C_DEFEND, 0, 0);
        guard = 0;
        while (y.state == Battle.ACT && guard++ < 10) {
            y.next();
        }
        Check.eq("яд оставляет 1 жизнь", 1, q.hp[0]);
        // победа: награда
        Party r = new Party();
        r.join(0);
        Battle w = new Battle(r, new int[] {0, 0}, new Random(4), true, false);
        w.ehp[0] = 1;
        w.ehp[1] = 0;
        int g0 = r.gold;
        guard = 0;
        while ((w.state == Battle.ACT || w.state == Battle.CHOOSE) && guard++ < 50) {
            if (w.state == Battle.CHOOSE) {
                w.pick(Battle.C_ATTACK, 0, 0);
            } else {
                w.next();
            }
        }
        Check.ok("победа: опыт и монеты за обоих волков", w.state == Battle.WIN && w.xpGain == 12
            && r.gold >= g0 + 8 && r.xp[0] == 12 && w.resN >= 1);
        // бегство: при большом перевесе ловкости почти всегда удачно
        int fled = 0;
        for (int i = 0; i < 50; i++) {
            Party f = new Party();
            f.join(0);
            Battle bb = new Battle(f, new int[] {5}, new Random(i), true, false);
            bb.pick(Battle.C_RUN, 0, 0);
            bb.next();
            if (bb.state == Battle.FLED) {
                fled++;
            }
        }
        Check.ok("бегство от Камнееда: шанс 55+(6-3)*3 = 64% (" + fled + "/50)", fled >= 24 && fled <= 40);
    }

    // ---------- Клавиши боя ----------
    static void battleKeys() {
        Party p = new Party();
        p.join(0);
        p.join(1);
        p.items[0] = 2;
        Battle b = new Battle(p, new int[] {0, 0}, new Random(9), true, false);
        b.key(2); // вниз: Умение
        b.key(5);
        Check.ok("меню: вниз + 5 = список умений", b.ui == Battle.U_SKILL && b.listN == 1);
        b.key(5); // Удар молота -> выбор цели
        Check.ok("умение на одного -> выбор врага", b.ui == Battle.U_ENEMY && b.cur == 0);
        b.key(4);
        Check.ok("стрелка вправо - второй враг", b.cur == 1);
        b.key(5);
        Check.ok("приказ Мирону записан, ходит Агния", b.cmd[0] == Battle.C_SKILL && b.arg[0] == 0 && b.tgt[0] == 1
            && b.actor == 1);
        b.key(6);
        Check.ok("«назад» в главном меню - снова Мирон", b.actor == 0);
        b.key(2);
        b.key(2);
        b.key(5); // Предмет
        b.key(5); // Зелье
        Check.ok("предмет -> выбор героя", b.ui == Battle.U_ALLY);
        b.key(4);
        b.key(5);
        Check.ok("зелье Агнии", b.cmd[0] == Battle.C_ITEM && b.tgt[0] == 1 && b.actor == 1);
        b.key(4); // вправо: Защита
        b.key(5);
        Check.ok("Агния в защите -> начался раунд", b.state == Battle.ACT && b.hdef[1]);
    }

    // ---------- Тексты ----------
    static void texts() {
        Engine e = new Engine(big, 114, 1);
        String[] tmp = new String[16];
        int maxLines = 0;
        boolean words = true;
        for (int i = 0; i < Story.T.length; i++) {
            String s = Story.T[i];
            String body = s.substring(s.indexOf('|') + 1);
            int n = e.wrap(body, tmp, 114);
            maxLines = Math.max(maxLines, n);
            if (n > 2 * Engine.PAGE) {
                System.out.println("  длинная реплика " + i + ": " + n + " строк");
            }
            for (int k = 0; k < n; k++) {
                words &= big.stringWidth(tmp[k]) <= 114;
            }
            if (s.indexOf('|') < 0) {
                words = false;
            }
        }
        Check.ok("все реплики переносятся в 114 px даже крупным шрифтом", words);
        Check.ok("самая длинная реплика - не больше 2 страниц (" + maxLines + " строк)", maxLines <= 2 * Engine.PAGE);
        boolean pages = true;
        for (int i = 0; i < Story.HELP.length; i++) {
            int n = e.wrap(Story.HELP[i], tmp, 116);
            if (n * big.getHeight() > 160 - 2 * big.getHeight() - 20) {
                System.out.println("  длинная помощь " + i + ": " + n + " строк по " + big.getHeight());
                pages = false;
            }
        }
        for (int i = 0; i < Story.END.length; i++) {
            int n = e.wrap(Story.END[i], tmp, 112);
            if (n * big.getHeight() > 80) {
                System.out.println("  длинная концовка " + i + ": " + n + " строк");
                pages = false;
            }
        }
        Check.ok("страницы помощи и концовки влезают в экран", pages);
        boolean menu = true;
        for (int i = 0; i < Engine.MENU.length; i++) {
            menu &= fits(Engine.MENU[i], RpgGame.MENU_W - 16);
        }
        menu &= big.stringWidth(Engine.MENU[Engine.MENU_ECO]) + 12 <= RpgGame.MENU_W - 16;
        Check.ok("пункты меню паузы влезают в окно", menu);
        boolean fit = true;
        // список умений в бою: курсор 12 px слева, «дух» до 12 px справа
        for (int i = 0; i < Data.SK_NAME.length; i++) {
            fit &= fits(Data.SK_NAME[i], 128 - 12 - 6 - 14);
        }
        // лавка и сумка: справа цена (до 3 цифр) или «x99»
        for (int i = 0; i < Data.N_ITEMS; i++) {
            fit &= fits(Data.IT_NAME[i], 128 - 12 - 6 - 24);
        }
        for (int h = 0; h < 3; h++) {
            for (int t = 1; t < Data.WPN[h].length; t++) {
                fit &= fits(Data.WPN[h][t], 128 - 12 - 6 - 24);
            }
        }
        for (int t = 0; t < Data.ARM.length; t++) {
            fit &= fits(Data.ARM[t], 128 - 12 - 6 - 24);
        }
        for (int i = 0; i < Data.N_ITEMS; i++) {
            fit &= fits(Data.IT_INFO[i], 128 - 12);
        }
        for (int i = 0; i < Data.SK_INFO.length; i++) {
            fit &= fits(Data.SK_INFO[i], 128 - 12);
        }
        for (int i = 0; i < Engine.TITLE.length; i++) {
            fit &= fits(Engine.TITLE[i], 128 - 40);
        }
        for (int i = 0; i < Data.DIFF_NAME.length; i++) {
            fit &= fits(Data.DIFF_NAME[i], 128 - 30);
            int n = e.wrap(Data.DIFF_INFO[i], tmp, 128 - 26);
            if (n > 3) {
                System.out.println("  длинное описание сложности " + i + ": " + n + " строк");
                fit = false;
            }
        }
        fit &= fits(Story.CHOICE[0], 90) && fits(Story.CHOICE[1], 90);
        Check.ok("названия умений/вещей, описания, сложности влезают в строки", fit);
        boolean en = true;
        for (int i = 0; i < Data.EN_NAME.length; i++) {
            en &= fits(Data.EN_NAME[i] + " Б", 128 - 50);
        }
        Check.ok("имена врагов (с буквой) влезают в окно цели", en);
        boolean hero = true;
        for (int h = 0; h < 3; h++) {
            hero &= big.stringWidth(Data.HERO[h]) <= 128 / 3 - 4;
        }
        Check.ok("имена героев влезают в колонку боя", hero);
    }

    static boolean fits(String s, int w) {
        if (big.stringWidth(s) > w) {
            System.out.println("  длинное название: " + s + " " + big.stringWidth(s) + " px > " + w);
            return false;
        }
        return true;
    }

    // ---------- Встречи ----------
    static void encounters() {
        Engine e = game(6);
        Party p = e.p;
        int fights = 0;
        for (int i = 0; i < 300; i++) {
            e.tryMove(i / 3 % 2 == 0 ? 0 : 1);
            if (e.mode == Engine.M_BATTLE) {
                fights++;
            }
            e.mode = Engine.M_MAP;
            e.anim = 0;
        }
        Check.ok("в селе врагов нет", fights == 0 && p.battles == 0);
        p.stage = 2;
        p.map = World.FOREST;
        p.x = 4;
        p.y = 9;
        fights = 0;
        for (int i = 0; i < 300; i++) {
            e.tryMove(i % 6 < 3 ? 3 : 2);
            if (e.mode == Engine.M_BATTLE) {
                fights++;
                e.bt = null;
                e.mode = Engine.M_MAP;
                e.sinceBattle = 0;
            }
        }
        Check.ok("в лесу встречи бывают, но не на каждом шагу (" + fights + " на 300 шагов)", fights >= 8
            && fights <= 60);
        // новые стаи: в лесу после Агнии бывают шишиги и пнище, в пещере - огнёвки
        boolean shi = false, pn = false, og = false;
        for (int s = 0; s < 400; s++) {
            Engine q = game(100 + s);
            q.p.stage = 2;
            q.p.map = World.FOREST;
            q.sinceBattle = 9;
            q.p.x = 4;
            q.p.y = 9;
            for (int i = 0; i < 40 && q.mode != Engine.M_BATTLE; i++) {
                q.tryMove(i % 2 == 0 ? 3 : 2);
            }
            if (q.mode == Engine.M_BATTLE) {
                for (int i = 0; i < q.bt.n; i++) {
                    shi |= q.bt.et[i] == Data.SHISHIGA;
                    pn |= q.bt.et[i] == Data.PNISCHE;
                }
            }
            if (s < 150) {
                Engine c = game(900 + s);
                c.p.stage = 3;
                c.p.map = World.CAVE;
                c.p.x = 6;
                c.p.y = 10;
                c.sinceBattle = 9;
                for (int i = 0; i < 40 && c.mode != Engine.M_BATTLE; i++) {
                    c.tryMove(i % 2 == 0 ? 3 : 2);
                }
                if (c.mode == Engine.M_BATTLE) {
                    for (int i = 0; i < c.bt.n; i++) {
                        og |= c.bt.et[i] == Data.OGNEVKA;
                    }
                }
            }
        }
        Check.ok("в лесу встречаются шишиги и пнище, в пещере - огнёвки", shi && pn && og);
        Engine early = game(7);
        early.p.map = World.FOREST;
        early.p.stage = 1;
        boolean onlyEarly = true;
        for (int s = 0; s < 300; s++) {
            early.p.x = 4;
            early.p.y = 9;
            early.sinceBattle = 9;
            early.mode = Engine.M_MAP;
            early.tryMove(s % 2 == 0 ? 3 : 2);
            if (early.mode == Engine.M_BATTLE) {
                for (int i = 0; i < early.bt.n; i++) {
                    onlyEarly &= early.bt.et[i] <= 1;
                }
                early.bt = null;
            }
        }
        Check.ok("пока Мирон один - только волки и поганки", onlyEarly);
    }

    // ---------- Связки ----------
    /** Отряд из трёх героев 5-го уровня. */
    static Party trio() {
        Party p = new Party();
        p.join(0);
        p.join(1);
        p.join(2);
        for (int h = 0; h < 3; h++) {
            p.addXp(h, 250);
        }
        p.restoreAll();
        return p;
    }

    /** Урон Удара молота Мирона по Камнееду с подготовкой prep (0 - ничего, 1 - сон, 2 - метка). */
    static int smash(long seed, int prep) {
        Party p = trio();
        p.has[1] = false;
        p.has[2] = false;
        Battle b = new Battle(p, new int[] {5}, new Random(seed), true, false);
        if (prep == 1) {
            b.esleep[0] = 3;
        } else if (prep == 2) {
            b.emark[0] = 3;
        }
        b.pick(Battle.C_SKILL, 0, 0);
        b.next();
        lastSlept = b.esleep[0];
        return b.fxv[3];
    }

    static int lastSlept;

    static void synergies() {
        boolean sleep = true, mark = true, woke = true;
        for (int s = 0; s < 30; s++) {
            int d0 = smash(s, 0), d1 = smash(s, 1);
            woke &= lastSlept == 0;
            int d2 = smash(s, 2);
            sleep &= d1 == d0 * 3 / 2;
            mark &= d2 == d0 * 5 / 4;
        }
        Check.ok("сонный удар: +50% и враг просыпается", sleep && woke);
        Check.ok("метка: +25% к удару", mark);
        // по меченому не промахнуться: Нетопырь (ловк. 13) против Мирона (6) - промах 11%
        int miss = 0, missM = 0;
        for (int s = 0; s < 300; s++) {
            for (int m = 0; m < 2; m++) {
                Party p = trio();
                p.has[1] = false;
                p.has[2] = false;
                Battle b = new Battle(p, new int[] {4}, new Random(s), true, false);
                if (m == 1) {
                    b.emark[0] = 3;
                }
                b.pick(Battle.C_ATTACK, 0, 0);
                for (int k = 0; k < 3 && b.state == Battle.ACT; k++) {
                    if (b.next() && b.msg.startsWith("Мирон промахнулся")) {
                        if (m == 1) {
                            missM++;
                        } else {
                            miss++;
                        }
                    }
                }
            }
        }
        Check.ok("без метки Мирон иногда мажет (" + miss + "/300), по меченому - никогда", miss > 10 && missM == 0);
        // связка: второй удар по той же цели в раунде - +20% и надпись
        boolean focus = false, noFocus = true;
        for (int s = 0; s < 40; s++) {
            Party p = trio();
            Battle b = new Battle(p, new int[] {5, 5}, new Random(s), true, false);
            b.pick(Battle.C_ATTACK, 0, 0);
            b.pick(Battle.C_ATTACK, 0, 0);
            b.pick(Battle.C_ATTACK, 0, 1);
            int hitsOn0 = 0;
            while (b.state == Battle.ACT) {
                if (!b.next()) {
                    break;
                }
                if (b.animSrc >= 0 && b.animSrc < 3 && b.animTgt == 3 && b.fxk[3] == Battle.FX_DMG) {
                    hitsOn0++;
                    if (hitsOn0 == 2) {
                        focus |= b.msg.indexOf("Связка!") >= 0;
                    } else if (hitsOn0 == 1) {
                        noFocus &= b.msg.indexOf("Связка!") < 0;
                    }
                }
            }
        }
        Check.ok("связка: второй удар по той же цели - «Связка!», первый - нет", focus && noFocus);
        // заслон: волки бьют только Мирона
        boolean guarded = true;
        int guardRounds = 0;
        for (int s = 0; s < 30; s++) {
            Party p = trio();
            int a1 = p.hp[1], a2 = p.hp[2], mp = p.mp[0];
            Battle b = new Battle(p, new int[] {0, 0, 0}, new Random(s), true, false);
            b.pick(Battle.C_SKILL, 7, 0);
            b.pick(Battle.C_DEFEND, 0, 0);
            b.pick(Battle.C_DEFEND, 0, 0);
            guarded &= b.guard && p.mp[0] == mp - Data.SK_MP[7];
            while (b.state == Battle.ACT && b.next()) {
                // ход за ходом до конца раунда
            }
            guarded &= p.hp[1] == a1 && p.hp[2] == a2;
            guardRounds++;
        }
        Check.ok("заслон: за раунд волки не задели Агнию и Ратко (" + guardRounds + " боёв), дух списан", guarded);
        // наговор: атака друга +30% на 3 раунда
        Party p = trio();
        Battle b = new Battle(p, new int[] {5}, new Random(3), true, false);
        int base = b.heroAtk(0);
        b.pick(Battle.C_DEFEND, 0, 0);
        b.pick(Battle.C_SKILL, 8, 0);
        b.pick(Battle.C_DEFEND, 0, 0);
        while (b.state == Battle.ACT && b.next()) {
            // раунд
        }
        Check.ok("наговор: атака Мирона " + base + " -> " + b.heroAtk(0), b.hbuff[0] > 0
            && b.heroAtk(0) == base * 130 / 100);
        int rounds = 0;
        while (b.hbuff[0] > 0 && rounds < 10 && b.state == Battle.CHOOSE) {
            b.pick(Battle.C_DEFEND, 0, 0);
            b.pick(Battle.C_DEFEND, 0, 0);
            b.pick(Battle.C_DEFEND, 0, 0);
            while (b.state == Battle.ACT && b.next()) {
                // раунд
            }
            rounds++;
        }
        Check.eq("наговор держится ещё 3 раунда", 3, rounds);
        // умения нового набора: кто и с какого уровня
        Party q = new Party();
        q.join(0);
        q.join(1);
        q.join(2);
        Check.ok("Ратко знает Метку с 1-го уровня, Заслон и Наговор - позже",
            q.knows(2, 9) && !q.knows(0, 7) && !q.knows(1, 8));
        q.addXp(0, Data.xpFor(4));
        q.addXp(1, Data.xpFor(4));
        Check.ok("на 3-м уровне - Заслон, на 4-м - Наговор", q.knows(0, 7) && q.knows(1, 8));
    }

    // ---------- Новые враги ----------
    static void newEnemies() {
        // шишига с добычей удирает на 3-м ходу, если нет метки; монеты пропадают, опыта нет
        int fledRuns = 0, markedFled = 0;
        boolean lost = true;
        for (int s = 0; s < 60; s++) {
            for (int m = 0; m < 2; m++) {
                Party p = trio();
                p.gold = 100;
                Battle b = new Battle(p, new int[] {Data.SHISHIGA}, new Random(s), true, false);
                b.ehp[0] = 9999;
                for (int k = 0; k < 200 && (b.state == Battle.CHOOSE || b.state == Battle.ACT); k++) {
                    if (b.state == Battle.CHOOSE) {
                        if (m == 1) {
                            b.emark[0] = 5;
                        }
                        b.pick(Battle.C_DEFEND, 0, 0);
                    } else {
                        b.next();
                    }
                    if (b.round > 12) {
                        break;
                    }
                }
                if (b.efled[0]) {
                    if (m == 1) {
                        markedFled++;
                    } else {
                        fledRuns++;
                        lost &= p.gold < 100 && b.state == Battle.WIN && b.xpGain == 0;
                    }
                }
            }
        }
        Check.ok("шишига удирает с монетами (" + fledRuns + "/60), монеты и опыт пропадают", fledRuns > 20 && lost);
        Check.eq("меченая шишига не удирает", 0, markedFled);
        // одолел вора - монеты вернулись
        Party p = trio();
        p.gold = 50;
        Battle b = new Battle(p, new int[] {Data.SHISHIGA, 0}, new Random(1), true, false);
        b.estole[0] = 15;
        b.ehp[0] = 1;
        b.esleep[0] = 9;
        b.emark[0] = 3;
        b.pick(Battle.C_ATTACK, 0, 0);
        b.pick(Battle.C_ATTACK, 0, 0);
        b.pick(Battle.C_ATTACK, 0, 0);
        boolean back = false;
        while (b.state == Battle.ACT && b.next()) {
            back |= b.msg.indexOf("Монеты вернулись: 15.") >= 0;
        }
        Check.ok("одолел шишигу - вернулись 15 монет", back && p.gold >= 65);
        // огнёвка лопается жаром по всем
        Party q = trio();
        int[] hp0 = {q.hp[0], q.hp[1], q.hp[2]};
        Battle o = new Battle(q, new int[] {Data.OGNEVKA, Data.OGNEVKA}, new Random(2), true, true);
        o.ehp[0] = 1;
        o.esleep[1] = 9;
        o.pick(Battle.C_SKILL, 0, 0);
        o.pick(Battle.C_DEFEND, 0, 0);
        o.pick(Battle.C_DEFEND, 0, 0);
        boolean burst = false;
        while (o.state == Battle.ACT && o.next()) {
            if (o.msg.indexOf("лопается") >= 0) {
                burst = q.hp[0] < hp0[0] && q.hp[1] < hp0[1] && q.hp[2] < hp0[2] && o.anim == Battle.A_BURST;
            }
        }
        Check.ok("огнёвка при гибели бьёт жаром всех героев", burst);
        // пнище отращивает жизнь в конце раунда
        Party r = trio();
        Battle pn = new Battle(r, new int[] {Data.PNISCHE}, new Random(3), true, false);
        pn.ehp[0] = 30;
        pn.esleep[0] = 9;
        pn.pick(Battle.C_DEFEND, 0, 0);
        pn.pick(Battle.C_DEFEND, 0, 0);
        pn.pick(Battle.C_DEFEND, 0, 0);
        boolean regen = false;
        while (pn.state == Battle.ACT && pn.next()) {
            regen |= pn.msg.indexOf("пускает корни: +" + Data.REGEN) >= 0;
        }
        Check.ok("пнище: +" + Data.REGEN + " жизни в конце раунда", regen && pn.ehp[0] == 30 + Data.REGEN);
        // корни и сон не берут того, кто носит оберег
        int rooted = 0, charmRooted = 0;
        for (int s = 0; s < 80; s++) {
            Party c = trio();
            c.has[1] = false;
            c.has[2] = false;
            c.charm = s % 2 == 0 ? 0 : -1;
            Battle k = new Battle(c, new int[] {Data.PNISCHE, 2}, new Random(s), true, false);
            for (int t = 0; t < 30 && (k.state == Battle.CHOOSE || k.state == Battle.ACT); t++) {
                if (k.state == Battle.CHOOSE) {
                    k.pick(Battle.C_DEFEND, 0, 0);
                } else {
                    k.next();
                }
                if (k.hroot[0] > 0 || k.hsleep[0] > 0) {
                    if (c.charm == 0) {
                        charmRooted++;
                    } else {
                        rooted++;
                    }
                    break;
                }
            }
        }
        Check.ok("без оберега корни и шёпот берут (" + rooted + "), с оберегом - нет (" + charmRooted + ")",
            rooted > 5 && charmRooted == 0);
    }

    // ---------- Сложность ----------
    static void difficulty() {
        Party[] ps = new Party[3];
        int[] hp = new int[3];
        int[] atk = new int[3];
        for (int d = 0; d < 3; d++) {
            ps[d] = new Party();
            ps[d].join(0);
            ps[d].diff = d;
            Battle b = new Battle(ps[d], new int[] {Data.BOSS}, new Random(1), false, true);
            hp[d] = b.emax[0];
            atk[d] = b.eatk(0);
        }
        Check.ok("Лихо: жизнь 480/600/780, атака 28/34/39 (" + hp[0] + "/" + hp[1] + "/" + hp[2] + ", " + atk[0] + "/"
            + atk[1] + "/" + atk[2] + ")", hp[0] == 480 && hp[1] == 600 && hp[2] == 780 && atk[0] == 28 && atk[1] == 34
            && atk[2] == 39);
        Party r = new Party();
        r.join(0);
        r.diff = 2;
        Battle w = new Battle(r, new int[] {0, 0}, new Random(4), true, false);
        w.ehp[0] = 1;
        w.ehp[1] = 0;
        for (int g = 0; g < 50 && (w.state == Battle.ACT || w.state == Battle.CHOOSE); g++) {
            if (w.state == Battle.CHOOSE) {
                w.pick(Battle.C_ATTACK, 0, 0);
            } else {
                w.next();
            }
        }
        Check.eq("«Былина»: опыт за двух волков +20%", 14, w.xpGain);
        // на «Былине» враги чаще бьют раненого
        int hitWeak = 0, hitWeakN = 0;
        for (int s = 0; s < 200; s++) {
            for (int d = 1; d <= 2; d++) {
                Party p = trio();
                p.diff = d;
                p.hp[2] = 5;
                Battle b = new Battle(p, new int[] {0}, new Random(s), true, false);
                b.pick(Battle.C_DEFEND, 0, 0);
                b.pick(Battle.C_DEFEND, 0, 0);
                b.pick(Battle.C_DEFEND, 0, 0);
                while (b.state == Battle.ACT && b.next()) {
                    if (b.msg.startsWith("Волк бьёт: Ратко") || b.msg.startsWith("Волк промахнулся") && b.animTgt == 2) {
                        if (d == 2) {
                            hitWeak++;
                        } else {
                            hitWeakN++;
                        }
                    }
                }
            }
        }
        Check.ok("«Былина»: раненого Ратко бьют чаще (" + hitWeak + " против " + hitWeakN + " из 200)",
            hitWeak > hitWeakN + 30);
        // гибель на «Лёгком» стоит четверть монет
        Engine e = game(11);
        e.p.diff = 0;
        e.p.gold = 400;
        e.saveGame();
        e.mode = Engine.M_OVER;
        e.key(Engine.K_OK);
        Check.eq("«Лёгкий»: после гибели осталось 3/4 монет", 300, e.p.gold);
    }

    // ---------- Побочный сказ ----------
    static void sideQuest() {
        Engine e = game(12);
        Party p = e.p;
        p.stage = 2;
        p.join(1);
        p.addXp(0, 250);
        p.addXp(1, 250);
        p.restoreAll();
        p.map = World.FOREST;
        Check.ok("гнездо не видно, пока Овсей не попросил", e.npcAt(World.FOREST, 16, 16) < 0);
        p.x = 4;
        p.y = 14;
        p.dir = 2;
        e.interact();
        Check.ok("Овсей говорит (портрет по имени)", e.mode == Engine.M_TALK && "Овсей".equals(e.who));
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("взят побочный сказ, гнездо появилось", (p.flags & (1 << Story.Q_TAKEN)) != 0
            && e.npcAt(World.FOREST, 16, 16) == 24);
        p.x = 16;
        p.y = 15;
        p.dir = 0;
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("гнездо: бой с Большухой и двумя шишигами, бежать нельзя", e.mode == Engine.M_BATTLE && !e.bt.canRun
            && e.bt.n == 3 && e.bt.et[0] == Data.BOLSHUHA);
        Battle b = e.bt;
        for (int i = 0; i < b.n; i++) {
            b.ehp[i] = 1;
        }
        for (int g = 0; g < 200 && e.mode == Engine.M_BATTLE; g++) {
            if (e.bt.state == Battle.CHOOSE) {
                e.bt.pick(Battle.C_ATTACK, 0, e.bt.firstEnemy());
            } else {
                e.battleAdvance();
            }
        }
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        System.out.println("  после гнезда: режим " + e.mode + ", флаги " + p.flags);
        Check.ok("гнездо разорено и исчезло", (p.flags & (1 << Story.Q_NEST)) != 0 && e.npcAt(World.FOREST, 16, 16) < 0);
        p.x = 4;
        p.y = 14;
        p.dir = 2;
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("Овсей предлагает выбор: оберег или мёд с монетами", e.mode == Engine.M_ASK && e.askOpt == Story.CHOICE);
        e.key(Engine.K_OK);
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("взят оберег: в сумке, надет на Мирона, сказ закрыт", p.items[Data.IT_CHARM] == 1 && p.charm == 0
            && (p.flags & (1 << Story.Q_DONE)) != 0 && e.mode == Engine.M_MAP);
        int honey = p.items[Data.IT_HONEY];
        e.interact();
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Check.ok("второй раз Овсей ничего не даёт", p.items[Data.IT_CHARM] == 1 && p.items[Data.IT_HONEY] == honey
            && e.mode == Engine.M_MAP);
        Check.ok("оберег можно отдать Агнии", p.use(Data.IT_CHARM, 1) == 0 && p.charm == 1 && p.items[Data.IT_CHARM] == 1);
        Check.ok("оберег не продаётся", !p.sell(Data.IT_CHARM));
        e.sub = 2;
        e.fillShop();
        boolean listed = false;
        for (int i = 0; i < e.shopN; i++) {
            listed |= e.shop[i] == Data.IT_CHARM;
        }
        Check.ok("оберега нет в списке продажи", !listed);
        // вторая награда
        Engine f = game(13);
        f.p.flags |= (1 << Story.Q_TAKEN) | (1 << Story.Q_NEST);
        f.p.map = World.FOREST;
        f.p.x = 4;
        f.p.y = 14;
        f.p.dir = 2;
        int g0 = f.p.gold;
        f.interact();
        while (f.mode == Engine.M_TALK) {
            f.key(Engine.K_OK);
        }
        f.key(Engine.K_DOWN);
        f.key(Engine.K_OK);
        while (f.mode == Engine.M_TALK) {
            f.key(Engine.K_OK);
        }
        Check.ok("взят мёд: +4 мёда, +80 монет, без оберега", f.p.items[Data.IT_HONEY] == 4 && f.p.gold == g0 + 80
            && f.p.items[Data.IT_CHARM] == 0 && f.p.charm == -1);
    }

    // ---------- Новый круг ----------
    static void newGamePlus() {
        Engine e = game(14);
        Party p = e.p;
        p.join(1);
        p.join(2);
        for (int h = 0; h < 3; h++) {
            p.addXp(h, Data.xpFor(8));
            p.wpn[h] = 2;
            p.arm[h] = 2;
        }
        p.items[Data.IT_POTION] = 7;
        p.items[Data.IT_CHARM] = 1;
        p.charm = 1;
        p.gold = 501;
        p.stage = 4;
        e.saveGame();
        Check.ok("сказ не пройден - нового круга нет", !e.ngpReady && e.titleN == 2);
        p.stage = 5;
        e.saveGame();
        Check.ok("сказ пройден - на заставке «Новая игра+»", e.ngpReady && e.titleN == 3 && e.titleOpt[2] == Engine.T_NGP);
        Check.ok("новый круг начался", e.newGamePlus(2));
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Party q = e.p;
        Check.ok("круг 1: этап 0, в отряде Мирон, уровни и снаряжение при героях",
            q.ngp == 1 && q.stage == 0 && q.has[0] && !q.has[1] && q.lv[0] == 8 && q.lv[1] == 8 && q.wpn[2] == 2
            && q.arm[1] == 2 && q.diff == 2);
        Check.ok("предметы переходят, оберег - нет; монет половина + 10", q.items[Data.IT_POTION] == 7
            && q.items[Data.IT_CHARM] == 0 && q.charm == -1 && q.gold == 250 + 10);
        Battle b = new Battle(q, new int[] {Data.BOSS}, new Random(1), false, true);
        Check.ok("на круге Лихо крепче: жизнь " + b.emax[0], b.emax[0] == 600 * (130 * 160 / 100) / 100);
        q.join(1);
        Check.ok("Агния на круге вступает со своим уровнем", q.lv[1] == 8);
        q.stage = 3;
        e.sub = 1;
        e.fillShop();
        boolean tier3 = false;
        for (int i = 0; i < e.shopN; i++) {
            tier3 |= e.shop[i] == 100 && e.shopPrice(100) == Data.WPN_PRICE[3];
        }
        Check.ok("на круге в лавке - снаряжение 3-го уровня", tier3);
        // стужа Лиха только на круге
        boolean cold = false, coldFirst = false;
        for (int s = 0; s < 20; s++) {
            for (int c = 0; c < 2; c++) {
                Party r = trio();
                r.ngp = c;
                Battle bb = new Battle(r, new int[] {Data.BOSS}, new Random(s), false, true);
                bb.ehp[0] = 100000;
                for (int k = 0; k < 120 && (bb.state == Battle.CHOOSE || bb.state == Battle.ACT); k++) {
                    if (bb.state == Battle.CHOOSE) {
                        bb.pick(Battle.C_DEFEND, 0, 0);
                        r.restoreAll();
                    } else if (bb.next() && bb.msg.startsWith("Лихо: стужа")) {
                        if (c == 1) {
                            cold = true;
                        } else {
                            coldFirst = true;
                        }
                    }
                }
            }
        }
        Check.ok("стужа Лиха - только на новом круге", cold && !coldFirst);
    }

    // ---------- Версии сохранения ----------
    static void saveVersions() {
        byte[] v1 = SelfCheck.v1();
        Party o = Party.load(v1);
        Check.ok("сохранение версии 1 (68 байт) переносится: «Сказ», круг 0, без оберега",
            o != null && o.diff == 1 && o.ngp == 0 && o.charm == -1 && o.stage == 2 && o.gold == 77 && o.lv[0] == 3
            && o.items[Data.IT_POTION] == 2 && o.items[Data.IT_CHARM] == 0 && o.has[1] && !o.has[2] && o.wpn[0] == 1);
        byte[] a = o.save();
        Check.ok("после переноса пишется версия 2 и читается", a[0] == 2 && Party.load(a) != null);
        byte[] c = new byte[a.length];
        System.arraycopy(a, 0, c, 0, a.length);
        c[6] ^= 4;
        Check.ok("испорченный байт - контрольная сумма не сходится, отказ", Party.load(c) == null);
        byte[] cut = new byte[a.length - 5];
        System.arraycopy(a, 0, cut, 0, cut.length);
        Check.ok("обрезанное - отказ", Party.load(cut) == null && Party.load(new byte[] {2}) == null);
        a[0] = 3;
        Check.ok("будущая версия 3 - отказ", Party.load(a) == null);
        byte[] bad = new byte[68];
        System.arraycopy(v1, 0, bad, 0, 68);
        bad[10] = 7;
        Check.ok("версия 1 с картой 7 - отказ", Party.load(bad) == null);
        System.arraycopy(v1, 0, bad, 0, 68);
        bad[33] = 0;
        Check.ok("версия 1 с уровнем 0 - отказ", Party.load(bad) == null);
        System.arraycopy(v1, 0, bad, 0, 68);
        bad[39] = 127;
        Party hi = Party.load(bad);
        Check.ok("жизнь выше предела подрезается", hi != null && hi.hp[0] == hi.maxHp(0));
        // случайный мусор не роняет игру
        Random r = new Random(5);
        boolean crash = false;
        int accepted = 0;
        for (int i = 0; i < 3000; i++) {
            byte[] g = new byte[r.nextInt(120)];
            r.nextBytes(g);
            if (g.length > 0 && i % 3 == 0) {
                g[0] = (byte) (1 + (i & 1));
            }
            try {
                if (Party.load(g) != null) {
                    accepted++;
                }
            } catch (Throwable t) {
                crash = true;
            }
        }
        Check.ok("3000 случайных записей: без падений (принято " + accepted + ")", !crash);
    }

    // ---------- Заставка ----------
    static void titleFlow() {
        Engine e = new Engine(small, 114, 21);
        e.lastSave = null;
        e.checkSave();
        Check.ok("без сохранения на заставке один пункт", e.titleN == 1 && !e.hasSave && !e.saveBad);
        e.key(Engine.K_OK);
        Check.ok("«Новая игра» -> выбор сложности, курсор на «Сказ»", e.mode == Engine.M_DIFF && e.cur == 1);
        e.key(Engine.K_DOWN);
        e.key(Engine.K_OK);
        Check.ok("выбрана «Былина»", e.p != null && e.p.diff == 2 && e.mode == Engine.M_TALK);
        Engine b = new Engine(small, 114, 22);
        b.lastSave = new byte[] {1, 2, 3};
        b.checkSave();
        Check.ok("нечитаемое сохранение - пометка, «Продолжить» нет", b.saveBad && !b.hasSave && b.titleN == 1);
        b.key(Engine.K_OK);
        b.key(Engine.K_BACK);
        Check.ok("из выбора сложности - назад на заставку", b.mode == Engine.M_TITLE);
    }
}
