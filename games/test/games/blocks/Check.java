package games.blocks;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/** Общие помощники тестов: проверки с печатью OK/FAIL, сборка маленьких миров, снимки экрана. */
final class Check {
    static int ok, fail;

    static void t(String name, boolean c) {
        if (c) {
            ok++;
            System.out.println("OK   " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name);
        }
    }

    static void done(String suite) {
        System.out.println(suite + ": " + ok + " OK, " + fail + " FAIL");
        if (fail > 0) {
            System.exit(1);
        }
    }

    /** Пустой мир w x h: сверху воздух, с строки floor и ниже - камень. surf = 0 (фон - пещера). */
    static World flat(int w, int h, int floor) {
        World wd = new World(w, h);
        for (int x = 0; x < w; x++) {
            for (int y = floor; y < h; y++) {
                wd.t[x * h + y] = Blocks.STONE;
            }
        }
        wd.recalcSky();
        wd.orig = wd.t.clone();
        return wd;
    }

    /** Поставить тело ногами на строку (низ тела = верх клетки row), колонна col. */
    static void standAt(Body b, int col, int row) {
        b.x = col * Body.TS + (Body.TS - b.bw) / 2;
        b.y = row * Body.TS - b.bh;
        b.vx = 0;
        b.vy = 0;
    }

    /** Поставить игрока и сбросить отсчёт падения. */
    static void put(Play p, int col, int row) {
        standAt(p.p, col, row);
        p.fallTop = p.p.y;
    }

    /** Нарисовать игру в PNG. */
    static BufferedImage shot(BlocksGame g, String dir, String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new javax.microedition.lcdui.Graphics(im));
        if (dir != null) {
            new File(dir).mkdirs();
            ImageIO.write(im, "png", new File(dir, name + ".png"));
        }
        return im;
    }
}
