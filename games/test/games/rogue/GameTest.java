package games.rogue;

import java.util.Arrays;
import java.util.Hashtable;

import javax.microedition.lcdui.Display;

import games.GameHost;

/** Экран и клавиши: меню, сохранение при выходе, продолжение, смерть стирает поход. */
public class GameTest {
    static int exits;

    static final GameHost HOST = new GameHost() {
        public void exitGame() {
            exits++;
        }

        public Display display() {
            return null;
        }
    };

    static RogueGame game() {
        RogueGame g = new RogueGame();
        g.init(HOST);
        g.start();
        return g;
    }

    public static void main(String[] a) {
        Top.mem = new Hashtable();
        RogueGame g = game();
        T.check("титул без сохранения: меню без «Продолжить»", g.state == RogueGame.S_MENU);
        g.press('5'); // «Новый поход»
        boolean kind = g.state == RogueGame.S_MENU;
        g.press('5'); // «Случайный»
        T.check("«Новый поход» спрашивает вид похода", kind);
        T.check("новый поход начат и сразу записан", g.state == RogueGame.S_PLAY && g.w != null
            && Top.get(Top.RUN) != null);

        // ходим цифрами и стрелками
        World w = g.w;
        // зерно случайное (от часов): чтобы проверка не зависела от удачи, герой неуязвим
        w.hp = w.maxHp = 1000;
        int t0 = w.turn;
        for (int i = 0; i < 12; i++) {
            g.press(i % 2 == 0 ? '6' : -2);
            g.press('4');
            g.press(-1);
        }
        T.check("клавиши двигают героя и тратят ходы (ходов: " + (w.turn - t0) + ")", w.turn > t0);
        int tt = w.turn;
        g.press('0');
        boolean inv = g.state == RogueGame.S_INV;
        g.press(-2);
        g.press(-7);
        g.press('*');
        boolean log = g.state == RogueGame.S_TEXT;
        g.press(-7);
        T.check("0 - сумка, * - журнал, правая софт - назад; ходы не тратятся", inv && log && g.state == RogueGame.S_PLAY
            && w.turn == tt);

        // выход (stop) сохраняет
        g.stop();
        byte[] saved = Top.get(Top.RUN);
        T.check("stop() сохраняет поход", saved != null && Arrays.equals(saved, w.toBytes()));

        // новый экземпляр: «Продолжить»
        RogueGame g2 = game();
        g2.press('5');
        T.check("«Продолжить» восстанавливает героя, глубину и ход", g2.state == RogueGame.S_PLAY && g2.w != null
            && g2.w.hx == w.hx && g2.w.hy == w.hy && g2.w.turn == w.turn && g2.w.hp == w.hp && g2.w.depth == w.depth);

        // пауза -> «Экономия» (переключатель, хранится в летописи) -> «Сохранить и выйти»
        exits = 0;
        g2.press(-7);
        g2.press(-2);
        g2.press(-2);
        g2.press(-2);
        boolean eco0 = Top.eco;
        g2.press('5');
        Top.loadMeta();
        boolean ecoOn = Top.eco && g2.state == RogueGame.S_MENU;
        g2.press('5');
        Top.loadMeta();
        T.check("пауза -> «Экономия» включается и выключается, запомнено в летописи", !eco0 && ecoOn && !Top.eco);
        g2.press(-2);
        g2.press('5');
        T.check("пауза -> «Сохранить и выйти»: запись есть, меню сборника вызвано", exits == 1 && Top.get(Top.RUN) != null);

        // смерть стирает поход и пишет рекорд
        RogueGame g3 = game();
        T.startRun(g3);
        World d = g3.w;
        d.hp = 1;
        d.poison = 3;
        g3.press('5');
        T.check("смерть: экран итога, сохранение стёрто (permadeath)", d.dead && g3.state == RogueGame.S_END
            && Top.get(Top.RUN) == null);
        Top top = Top.load();
        T.check("смерть: рекорд записан с причиной «яд»", top.n == 1 && top.who[0].equals("яд")
            && top.score[0] == d.score());
        g3.stop();
        T.check("после смерти выход не воскрешает сохранение", Top.get(Top.RUN) == null);
        g3.press('5');
        T.check("с итога - в титульное меню, «Продолжить» уже нет", g3.state == RogueGame.S_MENU);

        // «Новый поход» поверх старого - с подтверждением
        RogueGame g4 = game();
        T.startRun(g4);
        g4.stop();
        RogueGame g5 = game();
        g5.press(-2);
        g5.press('5');
        boolean asked = g5.state == RogueGame.S_MENU;
        g5.press('5');
        g5.press('5');
        T.check("новый поход поверх сохранённого - с вопросом", asked && g5.state == RogueGame.S_PLAY);

        // контекстное меню: отдых
        RogueGame g6 = game();
        g6.press('5');
        g6.w.lv.mons.removeAllElements();
        g6.w.hp = g6.w.maxHp - 3;
        g6.press(-6);
        boolean ctx = g6.state == RogueGame.S_MENU;
        // пункты: [Взять], Ждать ход, Отдых, ...
        boolean onItem = g6.w.lv.itemAt(g6.w.hx, g6.w.hy) != null;
        if (onItem) {
            g6.press(-2);
        }
        g6.press(-2);
        g6.press('5');
        T.check("левая софт -> «Отдых» лечит до полного", ctx && g6.state == RogueGame.S_PLAY && g6.w.hp == g6.w.maxHp);

        // поход по зерну: цифры, * стирает, центр джойстика - в путь
        Top.mem = new Hashtable();
        RogueGame s1 = game();
        s1.press('5');
        s1.press(-2);
        s1.press(-2);
        s1.press('5');
        boolean seedScr = s1.state == RogueGame.S_SEED;
        s1.press('1');
        s1.press('2');
        s1.press('3');
        s1.press('4');
        s1.press('*');
        s1.press('5');
        s1.press(-5);
        T.check("по зерну: 1,2,3,4,*,5 -> поход с зерном 1235", seedScr && s1.state == RogueGame.S_PLAY
            && s1.w.seed == 1235 && s1.w.day == 0);
        World again = World.newGame(1235);
        T.check("то же зерно - то же подземелье", Arrays.equals(again.lv.t, World.newGame(1235).lv.t)
            && again.lv.stairX == s1.w.lv.stairX && again.lv.stairY == s1.w.lv.stairY);

        // поход дня: одно зерно на день, у всех одинаковое
        Top.mem = new Hashtable();
        RogueGame d1 = game();
        d1.press('5');
        d1.press(-2);
        d1.press('5');
        int day = RogueGame.today();
        T.check("поход дня: зерно дня " + RogueGame.seedText(RogueGame.dailySeed(day)) + ", день " + RogueGame.dayText(day),
            d1.state == RogueGame.S_PLAY && d1.w.seed == RogueGame.dailySeed(day) && d1.w.day == day
            && RogueGame.dailySeed(day) != RogueGame.dailySeed(day + 1));
        d1.w.hp = 1;
        d1.w.poison = 5;
        d1.press('5');
        Top.loadMeta();
        T.check("поход дня: лучший результат дня запомнен в летописи", d1.state == RogueGame.S_END
            && Top.dDay == day && Top.dScore == d1.w.score());

        // открытые герои: экран выбора, закрытого не выбрать
        Top.mem = new Hashtable();
        Top.loadMeta();
        Top.open = 3;
        Top.saveMeta();
        RogueGame c1 = game();
        T.startRun(c1);
        boolean clsScr = c1.state == RogueGame.S_CLASS;
        c1.press(-2);
        c1.press(-2);
        c1.press('5');
        boolean lockedStays = c1.state == RogueGame.S_CLASS;
        c1.press(-1);
        c1.press('5');
        T.check("выбор героя: закрытую знахарку не выбрать, ратник идёт с топором и кожанкой", clsScr && lockedStays
            && c1.state == RogueGame.S_PLAY && c1.w.cls == 1 && c1.w.weapon.sub == 2 && c1.w.armor.sub == 1
            && c1.w.maxHp == 24);

        // испорченное или новое (версия из будущего) сохранение: без падения, запись убирается
        byte[][] bad = {{1, 2, 3}, {0x52, 0x4F, 0x47, 0x56, 9, 0, 0, 0}, {0x52, 0x4F, 0x47, 0x31, 0, 0, 0}};
        int clean = 0;
        for (int i = 0; i < bad.length; i++) {
            Top.mem = new Hashtable();
            Top.put(Top.RUN, bad[i]);
            RogueGame b = game();
            b.press('5'); // «Продолжить»
            b.paintTo(new javax.microedition.lcdui.Graphics(new java.awt.image.BufferedImage(128, 160, 1)));
            if (b.state == RogueGame.S_MENU && b.w == null && Top.get(Top.RUN) == null) {
                clean++;
            }
        }
        T.check("плохие сохранения (мусор, версия 9, обрезанное ROG1) отвергнуты чисто: " + clean + "/3", clean == 3);

        T.done("GameTest");
    }
}
