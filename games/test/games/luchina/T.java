package games.luchina;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Hashtable;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;

import games.GameHost;

/** Общие помощники тестов «Лучины»: проверки с итогом, игра без телефона, снимки. */
final class T {
    static int ok, fail;
    static int exits;

    static final GameHost HOST = new GameHost() {
        public void exitGame() {
            exits++;
        }

        public Display display() {
            return null;
        }
    };

    private T() {
    }

    static void check(String name, boolean c) {
        check(name, c, null);
    }

    static void check(String name, boolean c, String more) {
        if (c) {
            ok++;
            System.out.println("OK   " + name + (more != null ? " (" + more + ")" : ""));
        } else {
            fail++;
            System.out.println("FAIL " + name + (more != null ? " : " + more : ""));
        }
    }

    static void done(String suite) {
        System.out.println("ИТОГ " + suite + ": " + ok + " OK, " + fail + " FAIL");
        if (fail > 0) {
            System.exit(1);
        }
    }

    /** Игра без потока, сохранения в памяти, без звука. */
    static LuchinaGame game() {
        Store.mem = new Hashtable();
        LuchinaGame.mute = true;
        LuchinaGame g = new LuchinaGame();
        g.init(HOST);
        return g;
    }

    /** Нажать и отпустить клавишу (между шагами - как короткое нажатие). */
    static void tap(LuchinaGame g, int k) {
        g.press(k);
        g.release(k);
    }

    /** n шагов игры, как в цикле (кадр не рисуется). */
    static void ticks(LuchinaGame g, int n) {
        for (int i = 0; i < n; i++) {
            g.tick();
        }
    }

    static BufferedImage shot(LuchinaGame g) {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.frame();
        g.paintTo(new Graphics(im));
        return im;
    }

    /** Картинка из массива кадра (RGB565, как экран). */
    static BufferedImage image(int[] fb) {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        new Graphics(im).drawRGB(fb, 0, 128, 0, 0, 128, 160, false);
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

    /** Сколько разных цветов в прямоугольнике (кадр не пустой). */
    static int colors(BufferedImage im, int x0, int y0, int x1, int y1) {
        Hashtable h = new Hashtable();
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                h.put(new Integer(im.getRGB(x, y) & 0xFFFFFF), Boolean.TRUE);
            }
        }
        return h.size();
    }

    /** Ходок шагает n шагов с клавишами keys. */
    static void walk(Sim s, int keys, int n) {
        for (int i = 0; i < n; i++) {
            s.step(keys, 0);
        }
    }

    /** Один шаг с нажатием (и удержанием) клавиш. */
    static void press(Sim s, int keys) {
        s.step(keys, keys);
    }
}
