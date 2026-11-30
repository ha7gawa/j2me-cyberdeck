package games.voxel;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/** Общие помощники тестов «Тверди»: OK/FAIL, ровные миры, снимки экрана. */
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

    /** Ровный мир: основа, камень до floor-1, сверху дёрн (верх на y = floor - 1), выше воздух. */
    static World flat(int floor) {
        World w = new World();
        w.seed = 1;
        for (int x = 0; x < World.W; x++) {
            for (int z = 0; z < World.D; z++) {
                for (int y = 0; y < floor; y++) {
                    w.b[World.idx(x, y, z)] = (byte) (y == 0 ? Blk.BEDROCK : y == floor - 1 ? Blk.GRASS : Blk.STONE);
                }
            }
        }
        w.columns();
        return w;
    }

    /** Поставить игрока ногами на верх блока (bx, by - 1, bz), в центр клетки. */
    static void put(Play p, int bx, int by, int bz) {
        p.x = (bx << 8) + 128;
        p.y = by << 8;
        p.z = (bz << 8) + 128;
        p.vy = 0;
        p.onGround = false;
        p.senses();
        p.aim();
    }

    /** Нарисовать игру в PNG (dir == null - только картинка). */
    static BufferedImage shot(VoxelGame g, String dir, String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new javax.microedition.lcdui.Graphics(im));
        if (dir != null) {
            new File(dir).mkdirs();
            ImageIO.write(im, "png", new File(dir, name + ".png"));
        }
        return im;
    }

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

    /** Доля пикселей прямоугольника, где синий заметно больше красного (вода, небо). */
    static int bluish(BufferedImage im, int x0, int y0, int w, int h) {
        int n = 0;
        for (int y = y0; y < y0 + h; y++) {
            for (int x = x0; x < x0 + w; x++) {
                int c = px(im, x, y);
                if ((c & 255) > ((c >> 16) & 255) + 40) {
                    n++;
                }
            }
        }
        return n * 100 / (w * h);
    }
}
