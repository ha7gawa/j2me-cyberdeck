package games.factory;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;

/** Управление с клавиатуры и снимки экранов «Цеха» (128x160) в папку args[0]. */
public class ScreensTest {
    static int passed, failed;
    static File dir;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("OK   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + (detail == null ? "" : " : " + detail));
        }
    }

    static void check(String name, boolean ok) {
        check(name, ok, null);
    }

    static class Host implements games.GameHost {
        boolean exited;

        public void exitGame() {
            exited = true;
        }

        public Display display() {
            return null;
        }
    }

    static void shot(FactoryGame g, String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new Graphics(im));
        File f = new File(dir, name + ".png");
        ImageIO.write(im, "png", f);
        System.out.println("     снимок " + f.getPath());
    }

    static void key(FactoryGame g, int code) {
        g.press(code);
        g.release(code);
    }

    public static void main(String[] args) throws Exception {
        dir = new File(args.length > 0 ? args[0] : ".");
        dir.mkdirs();
        Host host = new Host();
        FactoryGame g = new FactoryGame();
        g.init(host);
        g.newGame(77);
        check("старт: заставка", g.screen == FactoryGame.S_TITLE);
        shot(g, "factory_01_title");
        key(g, -5);
        check("5 на заставке - игра", g.screen == FactoryGame.S_PLAY);
        shot(g, "factory_02_start");
        g.hideNotify();
        check("свёрнутая игра встаёт на паузу", g.screen == FactoryGame.S_PAUSE);
        key(g, -7);
        check("правая клавиша в меню - назад в игру", g.screen == FactoryGame.S_PLAY);
        int bx = g.cx;
        key(g, Canvas.KEY_NUM6);
        check("первая клавиша только убирает вступление", g.cx == bx);
        shot(g, "factory_02b_map");

        // постройка с клавиш
        World w = g.w;
        int x0 = g.cx, y0 = g.cy;
        key(g, Canvas.KEY_NUM4);
        key(g, Canvas.KEY_NUM2);
        check("курсор: 4 и 2 двигают", g.cx == x0 - 1 && g.cy == y0 - 1);
        int fe = w.stock(World.I_IRON);
        key(g, Canvas.KEY_NUM7); // направление вниз
        key(g, -5);
        check("5 строит конвейер за 1 ЖП", w.building(g.cx, g.cy) == World.B_BELT
            && w.stock(World.I_IRON) == fe - 1 && w.dirAt(g.cx, g.cy) == 2);
        int ax = g.cx, ay = g.cy;
        key(g, -4);
        key(g, -5);
        check("прокладка: следующий конвейер правее - оба смотрят вправо",
            w.dirAt(ax, ay) == 1 && w.dirAt(ax + 1, ay) == 1 && g.bdir == 1);
        key(g, -2);
        key(g, -5);
        check("прокладка: поворот вниз поворачивает предыдущий", w.dirAt(ax + 1, ay) == 2
            && w.dirAt(ax + 1, ay + 1) == 2);
        key(g, -5);
        check("5 на своём конвейере - поворот", w.dirAt(ax + 1, ay + 1) == 3);
        key(g, Canvas.KEY_NUM9);
        check("9 сносит и возвращает цену", w.building(ax + 1, ay + 1) == 0 && w.stock(World.I_IRON) == fe - 2);
        int[] seen = new int[World.B_MAX + 1];
        for (int k = 0; k < 8; k++) {
            key(g, Canvas.KEY_NUM3);
            seen[g.toolType()]++;
        }
        check("1/3: в начале перебираются только открытые здания и чертёж", seen[World.B_ASM] == 0 && seen[World.B_SPLIT] == 0
            && seen[World.B_DRILL] > 0 && seen[World.B_CHEST] > 0 && seen[0] > 0);

        // работающий цех из сценария
        Script s = new Script(2024);
        s.stage0();
        s.waitLevel(1, 20000);
        s.stage1();
        for (int t = 0; t < 405; t++) {
            s.w.tick();
        }
        g.setWorld(s.w, 15, 21);
        g.tool = 0;
        g.bdir = 1;
        shot(g, "factory_03_factory");
        // строительная строка: выбран сборщик, курсор на пустой клетке
        g.tool = 4;
        g.setWorld(s.w, 15, 18);
        shot(g, "factory_04_build");
        // сведения о печи
        g.tool = 1;
        g.setWorld(s.w, 11, 20);
        key(g, Canvas.KEY_NUM0);
        check("0 - сведения", g.info);
        shot(g, "factory_05_info");
        key(g, Canvas.KEY_NUM0);
        // сведения о Базе
        g.setWorld(s.w, s.w.hubX, s.w.hubY);
        key(g, -5);
        shot(g, "factory_06_hub");
        key(g, Canvas.KEY_NUM0);
        // цели
        key(g, Canvas.KEY_STAR);
        check("* - журнал, вкладка целей", g.screen == FactoryGame.S_JOURNAL && g.journal.tab == Journal.T_GOALS);
        shot(g, "factory_07_goals");
        key(g, -7);
        check("выход из журнала", g.screen == FactoryGame.S_PLAY);
        // рецепт
        g.setWorld(s.w, 12, 20);
        key(g, -5);
        check("5 на сборщике - выбор рецепта", g.screen == FactoryGame.S_RECIPE);
        key(g, -2);
        shot(g, "factory_08_recipe");
        key(g, -5);
        check("рецепт сменился на провод", s.w.recipeAt(12, 20) == 1 && g.screen == FactoryGame.S_PLAY);
        key(g, -5);
        key(g, -1);
        key(g, -5);
        check("и обратно на шестерню", s.w.recipeAt(12, 20) == 0);
        // меню
        key(g, -7);
        check("правая клавиша - меню", g.screen == FactoryGame.S_PAUSE);
        key(g, -2);
        shot(g, "factory_09_pause");
        key(g, -5);
        check("меню - «Вид» переключает на изометрию", g.view == FactoryGame.V_ISO && g.screen == FactoryGame.S_PLAY);
        g.cycleView();
        g.cycleView();
        check("и по кругу обратно к виду сверху", g.view == FactoryGame.V_TOP);
        key(g, -7);
        key(g, -2);
        key(g, -2);
        key(g, -2);
        key(g, -5);
        check("меню - помощь", g.screen == FactoryGame.S_HELP);
        shot(g, "factory_10_help");
        key(g, -2);
        key(g, -2);
        shot(g, "factory_11_help2");
        key(g, -7);
        // плашка о выполненной цели
        s.w.msg = World.GOPEN[1];
        g.goalDone();
        shot(g, "factory_12_banner");

        // победа после полного прохождения
        Script full = new Script(2024);
        full.playAll();
        for (int t = 0; t < 300; t++) {
            full.w.tick();
        }
        g.setWorld(full.w, 22, 21);
        g.screen = FactoryGame.S_WIN;
        shot(g, "factory_13_win");
        key(g, -5);
        shot(g, "factory_14_late");
        key(g, Canvas.KEY_POUND);
        int s1 = g.speed;
        key(g, Canvas.KEY_POUND);
        int s2 = g.speed;
        key(g, Canvas.KEY_POUND);
        check("# - скорость 2, 4, 1", s1 == 2 && s2 == 4 && g.speed == 1);
        key(g, -7);
        key(g, -1);
        key(g, -5);
        check("Сохранить и выйти - возврат в меню", host.exited);
        g.stop();
        check("stop() без телефона не падает", true);

        System.out.println("factory screens: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
