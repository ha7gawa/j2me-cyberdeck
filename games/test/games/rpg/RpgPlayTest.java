package games.rpg;

import javax.microedition.lcdui.Font;

/**
 * Безэкранное прохождение всего сказа ботом с постоянным зерном:
 * Фрол -> лавка -> лес -> Агния -> стая у Волчьего лога (Ратко) -> побочный сказ Овсея (гнездо шишиг,
 * оберег Агнии) -> пещера -> Лихо -> Фрол -> конец. Потом - новый круг тем же отрядом.
 * Сложности: «Сказ» с зёрнами 1..5, «Лёгкий» и «Былина» с зёрнами 1..3.
 * Печатает, сколько понадобилось боёв и уровней (проверка баланса).
 */
public class RpgPlayTest {
    /** До какого уровня Мирона бот «качается» в лесу и в пещере (можно менять -Drpg.forest=, -Drpg.cave=). */
    static final int FOREST_LV = Integer.getInteger("rpg.forest", 4).intValue();
    static final int CAVE_LV = Integer.getInteger("rpg.cave", 7).intValue();
    static Font font = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);

    public static void main(String[] args) {
        long[] seeds = {1, 2, 3, 4, 5};
        if (Integer.getInteger("rpg.seeds") != null) {
            seeds = new long[Integer.getInteger("rpg.seeds").intValue()];
            for (int i = 0; i < seeds.length; i++) {
                seeds[i] = i + 1;
            }
        }
        Engine first = null;
        for (int i = 0; i < seeds.length; i++) {
            Engine e = play(seeds[i], i == 0, 1, null);
            if (i == 0) {
                first = e;
            }
        }
        for (int d = 0; d <= 2; d += 2) {
            for (long s = 1; s <= 3; s++) {
                play(s, false, d, null);
            }
        }
        // новый круг: тот же отряд после конца, «Сказ»
        play(1, true, 1, first);
        Check.done("RpgPlayTest");
    }

    /** Пройти сказ. prev != null - новый круг из его последнего сохранения. Возвращает движок в конце. */
    static Engine play(long seed, boolean log, int diff, Engine prev) {
        Engine e = new Engine(font, 114, seed);
        String tag = "[" + seed + (diff == 0 ? " лёгкий" : diff == 2 ? " былина" : "") + (prev != null ? " круг 2" : "")
            + "] ";
        Bot b = new Bot(e);
        b.log = log;
        if (prev != null) {
            e.lastSave = prev.lastSave;
            e.checkSave();
            Check.ok(tag + "на заставке «Новая игра+»", e.titleN == 3);
            e.cur = 2;
            e.key(Engine.K_OK);
            Check.ok(tag + "выбор сложности нового круга", e.mode == Engine.M_DIFF && e.diffNgp);
        } else {
            e.key(Engine.K_OK); // заставка: новая игра
            Check.ok(tag + "выбор сложности", e.mode == Engine.M_DIFF);
            e.cur = diff;
        }
        e.key(Engine.K_OK);
        b.pump();
        Party p = e.p;
        Check.ok(tag + "старт в Заречье", p.map == World.VILLAGE && e.mode == Engine.M_MAP && p.diff == diff
            && p.ngp == (prev != null ? 1 : 0));
        int forestLv = FOREST_LV + (diff == 2 ? 1 : 0), caveLv = CAVE_LV + (diff == 2 ? 1 : 0);
        e.saveGame();
        // 1. наказ Фрола
        b.talk(0);
        Check.ok(tag + "Фрол дал наказ (этап 1)", e.p.stage == 1);
        b.talk(4); // лавка
        e.saveGame();
        int[] mark = new int[6];
        // 2. лес, Агния
        for (int tries = 0; tries < 5 && e.p.stage < 2; tries++) {
            b.talk(9);
        }
        mark[0] = e.p.battles;
        Check.ok(tag + "Агния в отряде (этап 2)", e.p.stage == 2 && e.p.has[1]);
        e.saveGame();
        // сундуки леса
        b.talk(17);
        b.talk(18);
        b.grind(4, 9, 8, 9, forestLv, 10);
        e.saveGame();
        b.goMap(World.VILLAGE);
        b.talk(4);
        e.saveGame();
        mark[1] = e.p.battles;
        int lvWolves = e.p.lv[0];
        // 3. стая и Ратко
        b.talk(10);
        e.saveGame();
        for (int tries = 0; tries < 5 && e.p.stage < 3; tries++) {
            b.talk(12);
            if (e.p.stage < 3) {
                b.grind(4, 9, 8, 9, e.p.lv[0] + 1, 10);
                e.saveGame();
            }
        }
        Check.ok(tag + "Ратко спасён, валун убран (этап 3)", e.p.stage == 3 && e.p.has[2]);
        Check.ok(tag + "валун больше не мешает", e.npcAt(World.FOREST, 10, 17) < 0);
        e.saveGame();
        // побочный сказ: Овсей, гнездо шишиг, оберег - Агнии
        b.talk(10);
        b.talk(23);
        Check.ok(tag + "Овсей попросил о помощи", (e.p.flags & (1 << Story.Q_TAKEN)) != 0);
        int nestTries = 0;
        for (; nestTries < 4 && (e.p.flags & (1 << Story.Q_NEST)) == 0; nestTries++) {
            b.talk(10);
            b.talk(24);
        }
        b.talk(23);
        Check.ok(tag + "гнездо разорено, оберег у Агнии", (e.p.flags & (1 << Story.Q_DONE)) != 0
            && e.p.items[Data.IT_CHARM] == 1 && e.p.use(Data.IT_CHARM, 1) == 0 && e.p.charm == 1);
        e.saveGame();
        // снаряжение второго уровня
        b.goMap(World.VILLAGE);
        b.talk(4);
        e.saveGame();
        mark[2] = e.p.battles;
        // 4. пещера
        Check.ok(tag + "дошли до пещеры", b.goMap(World.CAVE));
        b.talk(21);
        b.talk(22);
        b.talk(19);
        e.saveGame();
        b.grind(5, 10, 10, 10, caveLv, 19);
        b.goMap(World.VILLAGE);
        b.talk(4);
        b.talk(1); // постель у Ульяны
        e.saveGame();
        b.goMap(World.CAVE);
        b.talk(19);
        e.saveGame();
        int lvBoss = e.p.lv[0];
        mark[3] = e.p.battles;
        int bossTries = 0;
        for (; bossTries < 6 && e.p.stage < 4; bossTries++) {
            b.talk(19);
            b.talk(20);
            if (e.p.stage < 4) {
                b.grind(5, 10, 10, 10, e.p.lv[0] + 1, 19);
                e.saveGame();
            }
        }
        Check.ok(tag + "Лихо побеждено (этап 4)", e.p.stage == 4);
        e.saveGame();
        // 5. домой
        b.goMap(World.VILLAGE);
        b.talk(0);
        Check.ok(tag + "финал (этап 5, экран «Конец»)", e.p.stage == 5 && e.mode == Engine.M_END);
        p = e.p;
        System.out.println("  баланс " + tag + ": боёв " + p.battles + " (побед " + b.wins + ", побегов "
            + b.runs + ", гибелей " + b.deaths + "), шагов " + p.steps + ", уровни " + p.lv[0] + "/" + p.lv[1] + "/"
            + p.lv[2] + ", монет " + p.gold + ", попыток на гнездо " + nestTries + ", на Лихо " + bossTries
            + ", самый долгий бой " + b.maxRounds + " раундов");
        System.out.println("  по частям: до Агнии " + mark[0] + " боёв, до стаи " + mark[1] + " (ур. " + lvWolves
            + "), до пещеры " + mark[2] + ", до Лиха " + mark[3] + " (ур. " + lvBoss + ")");
        Check.ok(tag + "боёв в разумных пределах (15..170)", p.battles >= 15 && p.battles <= 170);
        Check.ok(tag + "гибелей не больше " + (diff == 2 ? 5 : 3), b.deaths <= (diff == 2 ? 5 : 3));
        // экран «Конец» -> заставка
        for (int i = 0; i < 10 && e.mode == Engine.M_END; i++) {
            e.key(Engine.K_OK);
        }
        Check.ok(tag + "после конца - заставка с «Продолжить» и «Новая игра+»", e.mode == Engine.M_TITLE && e.hasSave
            && e.ngpReady);
        return e;
    }
}
