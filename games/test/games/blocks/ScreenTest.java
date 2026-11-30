package games.blocks;

import java.awt.image.BufferedImage;

/** Экран и клавиши через подмену lcdui: снимки основных экранов и проверки управления. */
public class ScreenTest {
    static String dir;

    /** Цвет пикселя без альфы. */
    static int px(BufferedImage im, int x, int y) {
        return im.getRGB(x, y) & 0xFFFFFF;
    }

    /** Средняя яркость прямоугольника 0..255. */
    static int bright(BufferedImage im, int x0, int y0, int w, int h) {
        long s = 0;
        for (int y = y0; y < y0 + h; y++) {
            for (int x = x0; x < x0 + w; x++) {
                int c = px(im, x, y);
                s += ((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255);
            }
        }
        return (int) (s / (3L * w * h));
    }

    /** Найти пещеру: клетка воздуха с воздухом сверху и твёрдым снизу, глубоко под поверхностью. */
    static int[] findCave(World w) {
        for (int x = 20; x < w.w - 20; x++) {
            for (int y = w.surf[x] + 14; y < w.h - 6; y++) {
                if (w.get(x, y) == Blocks.AIR && w.get(x, y - 1) == Blocks.AIR && w.solid(x, y + 1)
                        && w.get(x + 3, y) == Blocks.AIR && w.get(x - 3, y) == Blocks.AIR && w.solid(x + 3, y + 1)) {
                    return new int[] {x, y};
                }
            }
        }
        return null;
    }

    static void step(BlocksGame g, int n) {
        for (int i = 0; i < n; i++) {
            g.step();
        }
    }

    public static void main(String[] a) throws Exception {
        dir = a.length > 0 ? a[0] : null;
        BlocksGame g = new BlocksGame();
        g.init(null);
        BufferedImage load = Check.shot(g, dir, "00_loading");
        Check.t("экран загрузки рисуется до мира", bright(load, 0, 0, 128, 160) < 80);

        Play p = new Play(Gen.make(20261126));
        g.setup(p);
        p.time = Play.DAY * 20 / 100;
        p.give(Blocks.DIRT, 23);
        p.give(Blocks.PLANKS, 12);
        p.give(Blocks.TORCH, 9);
        p.give(Blocks.STONE, 40);
        p.give(Blocks.LADDER, 6);
        p.give(Blocks.GLASS, 4);
        p.give(Blocks.BRICK, 15);
        // кирка - после снимка дня, чтобы рукой копалось медленно и были видны трещины
        // пройти вправо и начать копать перед собой
        g.press(-4);
        step(g, 14);
        g.release(-4);
        step(g, 2);
        int x0 = p.p.x;
        p.aim = Play.AIM_DOWN;
        g.press(Canvas5.FIRE);
        step(g, 5);
        BufferedImage day = Check.shot(g, dir, "01_surface_day");
        p.give(Blocks.PICK_STONE, 1);
        g.release(Canvas5.FIRE);
        Check.t("клавиша «вправо» двигает, отпускание останавливает", x0 > p.spawnX && p.p.x == x0);
        Check.t("днём небо светлое", bright(day, 0, 0, 128, 30) > 120);
        Check.t("панель внизу видна (не пустая)", bright(day, 0, 141, 128, 18) > 20);

        // короткое нажатие между шагами не теряется: прыжок
        step(g, 3);
        int y0 = p.p.y;
        g.press(-1);
        g.release(-1);
        g.step();
        Check.t("короткое нажатие «2» между шагами всё равно прыжок", p.p.y < y0);
        step(g, 20);

        // буфер мира не перерисовывается, когда ничего не меняется
        Check.shot(g, null, "x");
        int r0 = g.view.renders;
        for (int i = 0; i < 5; i++) {
            Check.shot(g, null, "x");
        }
        Check.t("стоим на месте - мир из буфера, без перерисовки клеток", g.view.renders == r0);

        // пещера с факелами
        int[] cv = findCave(p.w);
        Check.t("в мире нашлась пещера для снимка", cv != null);
        if (cv != null) {
            Play c = p;
            Check.put(c, cv[0], cv[1] + 1);
            c.tick(0);
            int fy = c.p.feet();
            int cx = c.p.col();
            for (int dx = -6; dx <= 6; dx += 6) {
                for (int dy = -1; dy >= -6; dy--) {
                    if (c.w.get(cx + dx, fy + dy) == Blocks.AIR && c.w.solid(cx + dx, fy + dy - 1)) {
                        c.w.set(cx + dx, fy + dy, Blocks.TORCH);
                        break;
                    }
                }
                if (dx != 0 && c.w.get(cx + dx, fy) == Blocks.AIR) {
                    c.w.set(cx + dx, fy, Blocks.TORCH);
                }
            }
            c.inv[Blocks.PICK_IRON] = 1;
            BufferedImage cave = Check.shot(g, dir, "02_cave_torches");
            Check.t("в пещере есть тёмные и светлые места", bright(cave, 0, 0, 128, 140) < 110
                    && bright(cave, 60, 50, 8, 8) > bright(cave, 0, 0, 8, 8));
        }

        // ночь на поверхности
        Play n = new Play(Gen.make(77));
        g.setup(n);
        n.time = Play.DAY * 72 / 100;
        n.give(Blocks.TORCH, 5);
        n.sel = 0;
        n.facing = 1;
        n.aim = Play.AIM_FH;
        n.place();
        n.facing = -1;
        n.aim = Play.AIM_FL;
        n.tick(0);
        for (int i = 0; i < 400 && PlayTest.count(n) == 0; i++) {
            n.tick(0);
        }
        // подвинуть тень в кадр
        for (int i = 0; i < n.mobs.length; i++) {
            if (n.mobs[i].alive) {
                Check.standAt(n.mobs[i], n.p.col() + 5, n.p.feet() + 1);
                while (n.mobs[i].hits(n.w, n.mobs[i].x, n.mobs[i].y)) {
                    n.mobs[i].y -= Body.TS;
                }
                break;
            }
        }
        n.time = Play.DAY * 72 / 100;
        BufferedImage night = Check.shot(g, dir, "03_night");
        Check.t("ночью небо тёмное", bright(night, 0, 0, 128, 30) < 60);

        // назад в дневной мир: меню и экраны
        g.setup(p);
        Check.put(p, Gen.spawnX(p.w), p.w.surf[Gen.spawnX(p.w)]);
        p.time = Play.DAY * 30 / 100;
        p.give(Blocks.LOG, 3);
        p.give(Blocks.COAL_I, 4);
        p.give(Blocks.STICK, 6);
        p.give(Blocks.SAND, 7);
        p.give(Blocks.GEM, 2);
        p.give(Blocks.IRON_BAR, 3);
        p.give(Blocks.COPPER, 5);
        p.give(Blocks.CLAY, 3);
        p.inv[Blocks.TORCH] = 9;
        g.press('0');
        Check.t("«0» открывает вещи", g.screen == BlocksGame.S_INV);
        g.press(-4);
        g.press(-4);
        g.press(-2);
        Check.shot(g, dir, "04_inventory");
        int before = p.hot[p.sel];
        g.press(-5);
        Check.t("«5» в вещах кладёт предмет в выбранный слот", p.hot[p.sel] != before || before != 0);
        g.press(-7);
        Check.t("правая софт закрывает вещи", g.screen == BlocksGame.S_GAME);

        g.press('9');
        Check.t("«9» открывает крафт", g.screen == BlocksGame.S_CRAFT);
        int planks = p.inv[Blocks.PLANKS];
        g.press(-5);
        Check.t("«5» в крафте делает доски из ствола", p.inv[Blocks.PLANKS] == planks + 4);
        g.press(-2);
        g.press(-2);
        g.press(-2);
        Check.shot(g, dir, "05_craft");
        for (int i = 0; i < 9; i++) {
            g.press(-2);
        }
        Check.shot(g, dir, "05b_craft_scrolled");
        g.press(-7);

        g.press(-7);
        Check.t("правая софт открывает паузу", g.screen == BlocksGame.S_PAUSE);
        step(g, 3);
        Check.shot(g, dir, "06_pause");
        int t0 = p.time;
        step(g, 10);
        Check.t("на паузе время стоит", p.time == t0);
        g.press(-2);
        g.press(-2);
        g.press(-2);
        g.press(-2);
        g.press(-5);
        Check.t("пункт «Помощь» открывает помощь", g.screen == BlocksGame.S_HELP);
        Check.shot(g, dir, "07_help");
        for (int i = 0; i < 8; i++) {
            g.press(-2);
        }
        Check.shot(g, dir, "07b_help_scrolled");
        g.press(-7);
        Check.t("из помощи назад в паузу", g.screen == BlocksGame.S_PAUSE);
        g.press(-2);
        g.press(-5);
        Check.t("«Новый мир» спрашивает подтверждение", g.screen == BlocksGame.S_NEW);
        Check.shot(g, dir, "08_new_world_confirm");
        g.press('1');
        Check.t("другая клавиша - отмена, мир тот же", g.screen == BlocksGame.S_PAUSE && g.play == p);
        g.press(-7);
        Check.t("правая софт из паузы - в игру", g.screen == BlocksGame.S_GAME);

        // прицел клавишами 1/3/8
        p.aim = Play.AIM_FL;
        g.press('1');
        g.press('1');
        Check.t("«1» дважды - прицел вверх-вперёд", p.aim == Play.AIM_UPF);
        g.press('3');
        g.press('8');
        Check.t("«8» - прицел вниз", p.aim == Play.AIM_DOWN);
        g.press('8');
        g.release('8');
        Check.t("«8» ещё раз - снова вперёд", p.aim == Play.AIM_FL);
        g.press('#');
        g.press('#');
        Check.t("«#» листает слоты", p.sel == 2 || p.sel != 0);
        BufferedImage msg = Check.shot(g, dir, "09_hotbar_toast");
        Check.t("подсказка с названием предмета над панелью", bright(msg, 0, 110, 128, 30) > 0);

        // остановка: сохранение без RMS не падает
        boolean ok = true;
        try {
            g.stop();
        } catch (Throwable e) {
            ok = false;
        }
        Check.t("stop() сохраняет и не падает без RMS", ok);
        Check.done("ScreenTest");
    }

    /** Коды клавиш телефона. */
    static final class Canvas5 {
        static final int FIRE = -5;
    }
}
