package games.rogue;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Graphics;

/** Общие помощники тестов: проверки с итогом и снимки экрана. */
final class T {
    static int ok, fail;

    private T() {
    }

    static void check(String name, boolean c) {
        if (c) {
            ok++;
            System.out.println("OK   " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name);
        }
    }

    static void done(String suite) {
        System.out.println("ИТОГ " + suite + ": " + ok + " OK, " + fail + " FAIL");
        // поток анимации игры не даёт JVM закончиться самой - выходим явно
        System.exit(fail > 0 ? 1 : 0);
    }

    /** С титула: «Новый поход» -> «Случайный» (герой один - выбор героя пропускается). */
    static void startRun(RogueGame g) {
        g.press('5');
        g.press('5');
    }

    /** Пустой уровень: всё - пол в рамке из стен (для тестов зрения и ИИ). */
    static Level open() {
        Level L = new Level();
        for (int y = 0; y < Level.H; y++) {
            for (int x = 0; x < Level.W; x++) {
                boolean edge = x == 0 || y == 0 || x == Level.W - 1 || y == Level.H - 1;
                L.t[y * Level.W + x] = edge ? Level.WALL : Level.FLOOR;
            }
        }
        L.depth = 1;
        return L;
    }

    static void set(Level L, int x, int y, byte c) {
        L.t[y * Level.W + x] = c;
    }

    /** Мир с пустым уровнем и героем в (x,y): удобно для проверки правил. */
    static World world(int seed, int x, int y) {
        World w = World.newGame(seed);
        w.lv = open();
        w.lv.mons.removeAllElements();
        w.hx = x;
        w.hy = y;
        Fov.compute(w.lv, x, y, World.FOV_R);
        w.lv.distMap(x, y);
        return w;
    }

    static BufferedImage shot(RogueGame g) {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new Graphics(im));
        return im;
    }

    static void save(BufferedImage im, String dir, String name) {
        try {
            new File(dir).mkdirs();
            ImageIO.write(im, "png", new File(dir, name + ".png"));
            BufferedImage big = new BufferedImage(im.getWidth() * 3, im.getHeight() * 3, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < big.getHeight(); y++) {
                for (int x = 0; x < big.getWidth(); x++) {
                    big.setRGB(x, y, im.getRGB(x / 3, y / 3));
                }
            }
            new File(dir, "x3").mkdirs();
            ImageIO.write(big, "png", new File(new File(dir, "x3"), name + ".png"));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
