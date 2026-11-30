package games.neon;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Hashtable;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;

import games.GameHost;

/** Общие помощники тестов «Неонграда»: проверки с итогом, игра без телефона, снимки экрана. */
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

    /** Игра без потока, с сохранениями в памяти. */
    static NeonGame game() {
        Career.mem = new Hashtable();
        NeonGame g = new NeonGame();
        g.init(HOST);
        return g;
    }

    /** n шагов игры; в заезде клавиши даёт водитель p (газ «сам» на это время выключен). */
    static void drive(NeonGame g, Ai p, int n) {
        boolean ag = g.career.autoGas;
        for (int i = 0; i < n; i++) {
            if (g.state == NeonGame.S_RACE && p != null) {
                g.career.autoGas = false;
                int in = p.input(g.race.cars[0], g.race);
                g.held = in & ~(Car.K_RESET | Car.K_NITRO);
                g.tapped |= in & (Car.K_RESET | Car.K_NITRO);
            }
            g.tick();
            g.career.autoGas = ag;
        }
    }

    static BufferedImage shot(NeonGame g) {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.full();
        g.frame();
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

    /** Сколько точек цвета, близкого к c (сумма разностей каналов < 40), в прямоугольнике. */
    static int count(BufferedImage im, int c, int x0, int y0, int x1, int y1) {
        int n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int p = im.getRGB(x, y) & 0xFFFFFF;
                int dr = Math.abs((p >> 16) - (c >> 16)), dg = Math.abs(((p >> 8) & 255) - ((c >> 8) & 255)),
                    db = Math.abs((p & 255) - (c & 255));
                if (dr + dg + db < 40) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Сколько разных цветов в прямоугольнике. */
    static int colors(BufferedImage im, int x0, int y0, int x1, int y1) {
        Hashtable h = new Hashtable();
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                h.put(new Integer(im.getRGB(x, y) & 0xFFFFFF), Boolean.TRUE);
            }
        }
        return h.size();
    }

    /** Средняя яркость (0..255) прямоугольника. */
    static int bright(BufferedImage im, int x0, int y0, int x1, int y1) {
        long s = 0;
        int n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int p = im.getRGB(x, y);
                s += ((p >> 16) & 255) + ((p >> 8) & 255) + (p & 255);
                n++;
            }
        }
        return (int) (s / (3 * n));
    }

    /** Самый яркий (сумма каналов) пиксель прямоугольника. */
    static int maxBright(BufferedImage im, int x0, int y0, int x1, int y1) {
        int m = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int p = im.getRGB(x, y);
                m = Math.max(m, ((p >> 16) & 255) + ((p >> 8) & 255) + (p & 255));
            }
        }
        return m;
    }
}
