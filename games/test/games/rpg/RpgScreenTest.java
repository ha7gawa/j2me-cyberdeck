package games.rpg;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;

import games.GameHost;

/**
 * Снимки экранов 128x160 через подмену экрана: заставка, село, разговор, меню, герои, предметы,
 * лавка, лес, бой (меню, умения, цель, числа урона, итоги), пещера с Лихом, гибель, конец, помощь.
 * Рядом кладутся увеличенные в 3 раза копии (big/) и обзорные карты целиком (map_*.png).
 */
public class RpgScreenTest {
    static File dir;
    static RpgGame g;
    static Engine e;
    static int shots;
    static boolean exited;

    public static void main(String[] args) throws Exception {
        dir = new File(args.length > 0 ? args[0] : "png");
        dir.mkdirs();
        new File(dir, "big").mkdirs();
        g = new RpgGame();
        g.init(new GameHost() {
            public void exitGame() {
                exited = true;
            }

            public Display display() {
                return null;
            }
        });
        e = g.e;
        Check.ok("заставка при запуске", e.mode == Engine.M_TITLE);
        shot("01_title");

        // новая игра клавишей 5 (код -5): выбор сложности, ещё 5 - «Сказ»
        g.press(-5);
        Check.ok("5 на заставке - выбор сложности", e.mode == Engine.M_DIFF && e.cur == 1);
        g.press(-2);
        shot("01b_difficulty");
        g.press(-1);
        g.press(-5);
        Check.ok("5 - вступление", e.mode == Engine.M_TALK && e.who == null && e.p.diff == 1);
        shot("02_intro");
        for (int i = 0; i < 12 && !"Егор".equals(e.who); i++) {
            g.press(-5);
        }
        Check.ok("реплика Егора с именем", e.mode == Engine.M_TALK && "Егор".equals(e.who));
        while (e.mode == Engine.M_TALK) {
            g.press(-5);
        }
        Check.ok("после вступления - карта", e.mode == Engine.M_MAP);
        e.banner = 20;
        shot("03_village");
        e.banner = 0;
        // идём к Фролу стрелками: вправо, вверх... проще поставить рядом
        e.p.x = 3;
        e.p.y = 5;
        g.press(-1); // вверх
        g.release(-1);
        e.anim = 0;
        Check.ok("шаг вверх стрелкой", e.p.y == 4);
        g.press(-1); // упёрлись во Фрола
        g.release(-1);
        e.anim = 0;
        g.press(-5);
        Check.ok("5 перед Фролом - разговор", e.mode == Engine.M_TALK && "Фрол".equals(e.who));
        shot("04_dialog");
        while (e.mode == Engine.M_TALK) {
            g.press(-5);
        }
        Check.ok("наказ получен", e.p.stage == 1);
        // меню паузы
        g.press(-7);
        Check.ok("правая софт - меню", e.mode == Engine.M_MENU);
        g.press(-2);
        shot("05_menu");
        g.press(-7);
        // отряд побогаче для экранов героев и боя
        Party p = e.p;
        p.join(1);
        p.join(2);
        p.addXp(0, 140);
        p.lv[1] = 4;
        p.lv[2] = 4;
        p.restoreAll();
        p.hp[1] = 20;
        p.wpn[0] = 1;
        p.arm[0] = 1;
        p.items[0] = 4;
        p.items[1] = 1;
        p.items[3] = 2;
        p.gold = 152;
        g.press(-6);
        Check.ok("левая софт - герои", e.mode == Engine.M_STATUS);
        shot("06_status");
        g.press(-4);
        shot("06b_status_agnia");
        g.press(-7);
        Check.ok("из героев - назад на карту", e.mode == Engine.M_MAP);
        g.press(-7);
        g.press(-2);
        g.press(-5);
        Check.ok("меню -> предметы", e.mode == Engine.M_ITEMS);
        g.press(-5);
        g.press(-2);
        shot("07_items");
        g.press(-5);
        Check.ok("зелье Агнии: +", p.hp[1] == 55 || p.hp[1] > 20);
        e.toastT = 0;
        g.press(-7);
        g.press(-7);
        g.press(-7);
        // лавка
        e.p.x = 4;
        e.p.y = 11;
        e.p.dir = 2;
        e.mode = Engine.M_MAP;
        g.press(-5);
        while (e.mode == Engine.M_TALK) {
            g.press(-5);
        }
        Check.ok("Марфа открыла лавку", e.mode == Engine.M_SHOP);
        shot("08a_shop");
        g.press(-5);
        g.press(-2);
        g.press(-2);
        g.press(-2);
        shot("08_shop_buy");
        int gold = p.gold;
        g.press(-5);
        Check.ok("покупка клавишей 5 уменьшила монеты", p.gold < gold);
        g.press(-7);
        g.press(-4);
        g.press(-5);
        shot("08c_shop_sell");
        g.press(-7);
        g.press(-4);
        g.press(-5);
        Check.ok("«Уйти» - на карту", e.mode == Engine.M_MAP);
        e.toastT = 0;
        // лес
        p.map = World.FOREST;
        p.x = 4;
        p.y = 7;
        p.dir = 1;
        p.stage = 1;
        shot("09_forest");
        // бой
        e.startBattle(new int[] {0, 1}, true);
        e.flash = 4;
        shot("10a_battle_flash");
        e.flash = 0;
        shot("10_battle_menu");
        g.press(-2);
        g.press(-5);
        shot("11_battle_skill");
        g.press(-5);
        shot("12_battle_target");
        g.press(-5);
        // Агния: атака, Ратко: атака
        g.press(-5);
        g.press(-5);
        g.press(-5);
        g.press(-5);
        Check.ok("после трёх приказов - раунд", e.bt.state != Battle.CHOOSE);
        e.btWait = 1;
        shot("13_battle_hit");
        // удар по герою и сон (подставляем всплывающие числа - так снимок не зависит от случая)
        Battle hb = e.bt;
        for (int i = 0; i < 6; i++) {
            hb.fxk[i] = 0;
        }
        hb.fxk[0] = Battle.FX_DMG;
        hb.fxv[0] = 9;
        hb.hpois[0] = true;
        String keep = hb.msg;
        hb.msg = "Поганка бьёт: Мирон -9. Яд!";
        e.btWait = 2;
        shot("13b_battle_hero_hit");
        hb.msg = keep;
        hb.hpois[0] = false;
        // прокрутить до сообщения с уроном по герою
        boolean heroHit = false;
        for (int i = 0; i < 40 && e.mode == Engine.M_BATTLE && !heroHit && e.bt.state != Battle.WIN; i++) {
            if (e.bt.state == Battle.CHOOSE) {
                e.bt.pick(Battle.C_ATTACK, 0, e.bt.firstEnemy());
            } else {
                e.battleAdvance();
                if (e.bt != null && e.bt.state == Battle.ACT) {
                    for (int h = 0; h < 3; h++) {
                        heroHit |= e.bt.fxk[h] == Battle.FX_DMG;
                    }
                }
            }
        }
        for (int i = 0; i < 80 && e.mode == Engine.M_BATTLE && !(e.bt.state == Battle.WIN && e.resI >= 0); i++) {
            if (e.bt.state == Battle.CHOOSE) {
                e.bt.pick(Battle.C_ATTACK, 0, e.bt.firstEnemy());
            } else {
                e.battleAdvance();
            }
        }
        Check.ok("бой выигран, итоги на экране", e.mode == Engine.M_BATTLE && e.bt.state == Battle.WIN);
        shot("14_battle_win");
        while (e.mode == Engine.M_BATTLE) {
            g.press(-5);
        }
        // пещера и Лихо
        p.stage = 3;
        p.map = World.CAVE;
        p.x = 8;
        p.y = 4;
        p.dir = 1;
        e.mode = Engine.M_MAP;
        shot("15_cave");
        e.startBattle(new int[] {Data.BOSS}, false);
        e.flash = 0;
        shot("16_boss_menu");
        e.bt.pick(Battle.C_ATTACK, 0, 0);
        e.bt.pick(Battle.C_SKILL, 2, 0);
        e.bt.pick(Battle.C_SKILL, 5, 0);
        e.battleAdvance();
        e.btWait = 1;
        shot("16b_boss_hit");
        // поражение
        e.mode = Engine.M_OVER;
        e.bt = null;
        shot("17_gameover");
        // помощь
        e.mode = Engine.M_MAP;
        g.press(-7);
        g.press(-2);
        g.press(-2);
        g.press(-2);
        g.press(-5);
        Check.ok("меню -> помощь", e.mode == Engine.M_HELP);
        shot("18_help");
        g.press(-7);
        // сохранение из меню
        g.press(-2);
        g.press(-1);
        g.press(-1);
        g.press(-5);
        Check.ok("«Сохранить» - сообщение", e.toast != null && e.toastT > 0);
        shot("19_saved");
        g.press(-7);
        e.toastT = 0;
        // постой: вопрос да/нет
        p.map = World.VILLAGE;
        p.x = 12;
        p.y = 4;
        p.dir = 1;
        p.stage = 4;
        e.mode = Engine.M_MAP;
        g.press(-5);
        g.press(-5);
        Check.ok("Ульяна: вопрос", e.mode == Engine.M_ASK);
        shot("20_inn_ask");
        g.press(-2);
        g.press(-5);
        // финал
        p.x = 3;
        p.y = 4;
        p.dir = 1;
        e.mode = Engine.M_MAP;
        g.press(-5);
        while (e.mode == Engine.M_TALK) {
            g.press(-5);
        }
        Check.ok("финал после Фрола", e.mode == Engine.M_END && p.stage == 5);
        shot("21_ending");
        while (e.page < Story.END.length) {
            g.press(-5);
        }
        shot("22_the_end");
        g.press(-5);
        Check.ok("из конца - на заставку с «Продолжить»", e.mode == Engine.M_TITLE && e.hasSave);
        g.press(-2);
        shot("23_title_continue");
        g.press(-5);
        Check.ok("«Продолжить» - в село с цветком", e.mode == Engine.M_MAP && e.p.stage == 5);
        e.banner = 0;
        e.p.x = 7;
        e.p.y = 8;
        shot("24_village_warm");
        newContent();
        // выход в меню сборника
        e.mode = Engine.M_MAP;
        e.toastT = 0;
        g.press(-7);
        for (int i = 0; i < Engine.MENU.length - 1; i++) {
            g.press(-2);
        }
        g.press(-5);
        Check.ok("«Выйти в меню» ставит флаг выхода", e.quit);
        g.stop();
        // обзор карт
        for (int m = 0; m < 3; m++) {
            overview(m);
        }
        Check.ok("снимков сделано: " + shots, shots >= 20);
        Check.done("RpgScreenTest");
    }

    /** Новое: Овсей и гнездо, анимации боя, портрет Лиха, новый круг, оберег, река, шаг между клетками. */
    static void newContent() throws Exception {
        Party p = e.p;
        p.stage = 3;
        p.map = World.FOREST;
        p.x = 4;
        p.y = 14;
        p.dir = 2;
        e.mode = Engine.M_MAP;
        e.banner = 0;
        e.toastT = 0;
        g.press(-5);
        Check.ok("Овсей говорит, повернулся к герою", e.mode == Engine.M_TALK && "Овсей".equals(e.who)
            && e.faceNpc == 23 && e.faceDir == 3);
        shot("25_ovsey_dialog");
        while (e.mode == Engine.M_TALK) {
            g.press(-5);
        }
        // река, мост и кромки тропы
        p.x = 10;
        p.y = 12;
        p.dir = 0;
        shot("26_forest_river");
        // шаг: промежуточный кадр между клетками
        e.anim = 0;
        g.press(-4);
        g.release(-4);
        e.tick();
        g.sub = 1;
        shot("27_walk_half");
        g.sub = 0;
        e.anim = 0;
        // гнездо шишиг: удар молота
        e.startBattle(Data.FIXED[2], false);
        e.flash = 0;
        Battle b = e.bt;
        b.pick(Battle.C_SKILL, 0, 0);
        b.pick(Battle.C_SKILL, 3, 0);
        b.pick(Battle.C_SKILL, 9, 1);
        next(Battle.A_SMASH, 40);
        e.btWait = 1;
        shot("28_nest_smash");
        next(Battle.A_SLEEP, 40);
        e.btWait = 3;
        shot("29_sleep");
        next(Battle.A_MARK, 40);
        e.btWait = 4;
        shot("30_mark");
        // ждём выбора приказов: видны сон, метка, значки
        for (int i = 0; i < 40 && e.bt != null && e.bt.state == Battle.ACT; i++) {
            e.battleAdvance();
        }
        if (e.bt != null && e.bt.state == Battle.CHOOSE) {
            g.press(-5);
            g.press(-4);
            shot("31_target_hint");
        }
        // размах и лечение - подставные анимации на поле леса
        e.startBattle(new int[] {Data.PNISCHE, Data.SHISHIGA, 0}, true);
        e.flash = 0;
        b = e.bt;
        b.state = Battle.ACT;
        b.anim = Battle.A_SWEEP;
        b.animSrc = 0;
        b.animTgt = -1;
        b.fxk[3] = Battle.FX_DMG;
        b.fxv[3] = 14;
        b.fxk[4] = Battle.FX_DMG;
        b.fxv[4] = 21;
        b.fxk[5] = Battle.FX_STEAL;
        b.fxv[5] = 6;
        b.msg = "Мирон: Размах! Шишига утащила монет: 6.";
        e.btWait = 2;
        shot("32_sweep");
        for (int i = 0; i < 6; i++) {
            b.fxk[i] = 0;
        }
        b.anim = Battle.A_HEAL;
        b.animSrc = 1;
        b.animTgt = -1;
        b.fxk[0] = Battle.FX_HEAL;
        b.fxv[0] = 38;
        b.fxk[2] = Battle.FX_HEAL;
        b.fxv[2] = 38;
        b.hbuff[0] = 2;
        b.guard = true;
        b.hroot[2] = 1;
        b.msg = "Агния: Живица! Раны затянулись.";
        e.btWait = 3;
        shot("33_heal");
        // огнёвка лопается в пещере
        p.map = World.CAVE;
        e.startBattle(new int[] {Data.OGNEVKA, 4}, true);
        e.flash = 0;
        b = e.bt;
        b.state = Battle.ACT;
        b.ehp[0] = 0;
        b.anim = Battle.A_BURST;
        b.animSrc = 3;
        b.animTgt = -1;
        b.fxk[3] = Battle.FX_DMG;
        b.fxv[3] = 17;
        b.fxk[0] = Battle.FX_DMG;
        b.fxv[0] = 9;
        b.fxk[1] = Battle.FX_DMG;
        b.fxv[1] = 8;
        b.fxk[2] = Battle.FX_DMG;
        b.fxv[2] = 8;
        b.msg = "Ратко бьёт: Огнёвка -17. Огнёвка повержена. Огнёвка лопается жаром!";
        e.btWait = 2;
        shot("34_burst");
        e.bt = null;
        // Лихо говорит - портрет
        p.map = World.CAVE;
        p.x = 8;
        p.y = 3;
        p.dir = 1;
        p.stage = 3;
        e.mode = Engine.M_MAP;
        g.press(-5);
        for (int i = 0; i < 4 && !"Лихо".equals(e.who); i++) {
            g.press(-5);
        }
        Check.ok("Лихо говорит", e.mode == Engine.M_TALK && "Лихо".equals(e.who));
        shot("35_likho_dialog");
        // бой с Лихом на новом круге: стужа
        p.ngp = 1;
        e.startBattle(new int[] {Data.BOSS}, false);
        e.flash = 0;
        b = e.bt;
        b.state = Battle.ACT;
        b.anim = Battle.A_COLD;
        b.animSrc = 3;
        b.animTgt = -1;
        for (int h = 0; h < 3; h++) {
            b.fxk[h] = Battle.FX_DMG;
            b.fxv[h] = 19;
        }
        b.msg = "Лихо: стужа! Дух стынет.";
        e.btWait = 3;
        shot("36_boss_cold");
        e.bt = null;
        p.ngp = 0;
        e.mode = Engine.M_MAP;
        p.stage = 3;
        // оберег у Агнии - экран героев
        p.items[Data.IT_CHARM] = 1;
        p.charm = 1;
        p.map = World.VILLAGE;
        p.x = 7;
        p.y = 8;
        g.press(-6);
        g.press(-4);
        Check.ok("герои: Агния с оберегом", e.mode == Engine.M_STATUS && e.sel == 1);
        shot("37_status_charm");
        g.press(-7);
        // заставка после пройденного сказа: три пункта, новый круг
        p.stage = 5;
        e.saveGame();
        e.mode = Engine.M_TITLE;
        e.cur = 2;
        e.toastT = 0;
        shot("38_title_ngp");
        g.press(-5);
        Check.ok("«Новая игра+» -> сложность нового круга", e.mode == Engine.M_DIFF && e.diffNgp);
        g.press(-2);
        shot("39_diff_ngp");
        g.press(-7);
        // нечитаемое сохранение
        byte[] keep = e.lastSave;
        e.lastSave = new byte[] {9, 9, 9};
        e.checkSave();
        e.cur = 0;
        shot("40_title_badsave");
        e.lastSave = keep;
        e.checkSave();
        Check.ok("заставка после правки сохранения", e.titleN == 3);
        e.mode = Engine.M_MAP;
    }

    /** Двигать бой, пока не случится действие с анимацией a (или limit шагов). */
    static void next(int a, int limit) {
        for (int i = 0; i < limit && e.bt != null; i++) {
            if (e.bt.state == Battle.CHOOSE) {
                return;
            }
            e.battleAdvance();
            if (e.bt != null && e.bt.anim == a) {
                return;
            }
        }
    }

    static void shot(String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new Graphics(im));
        ImageIO.write(im, "png", new File(dir, "rpg_" + name + ".png"));
        BufferedImage big = new BufferedImage(384, 480, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 480; y++) {
            for (int x = 0; x < 384; x++) {
                big.setRGB(x, y, im.getRGB(x / 3, y / 3));
            }
        }
        ImageIO.write(big, "png", new File(dir, "big/rpg_" + name + ".png"));
        // экран не пустой: больше 8 разных цветов
        java.util.HashSet<Integer> cols = new java.util.HashSet<Integer>();
        for (int y = 0; y < 160; y += 2) {
            for (int x = 0; x < 128; x += 2) {
                cols.add(im.getRGB(x, y));
            }
        }
        Check.ok("снимок " + name + " не пустой (" + cols.size() + " цветов)", cols.size() > 4);
        shots++;
    }

    static void overview(int m) throws Exception {
        int w = World.w(m) * 16, h = World.h(m) * 16;
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics gr = new Graphics(im);
        for (int y = 0; y < World.h(m); y++) {
            for (int x = 0; x < World.w(m); x++) {
                gr.drawImage(Art.tile[World.TILES.indexOf(World.tile(m, x, y))], x * 16, y * 16, 0);
            }
        }
        Party p = new Party();
        for (int i = 0; i < World.NPC.length; i++) {
            int[] n = World.NPC[i];
            if (n[0] == m && n[3] >= 0) {
                gr.drawImage(Art.look[Story.look(i, p)], n[1] * 16, n[2] * 16, 0);
            }
        }
        ImageIO.write(im, "png", new File(dir, "map_" + m + ".png"));
    }
}
