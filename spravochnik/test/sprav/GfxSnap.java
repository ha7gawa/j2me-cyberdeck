package sprav;

import java.awt.image.BufferedImage;
import java.io.File;

/** Снимки растеризатора в PNG для просмотра глазами (увеличение x3). */
public class GfxSnap {
    public static void main(String[] a) throws Exception {
        String dir = a[0];
        Mesh torus = Mesh.torus(16, 10, Fx.ONE, Fx.ONE * 4 / 10);
        int[] modes = {Mesh.WIRE, Mesh.FLAT, Mesh.GOURAUD};
        BufferedImage sheet = new BufferedImage(128 * 4 * 2, 128 * 2, BufferedImage.TYPE_INT_RGB);
        for (int k = 0; k < 3; k++) {
            Raster r = new Raster(128, 128);
            r.clear(0x101830);
            torus.render(r, 120, 80, 40, Fx.ONE * 4, 96 + 8 * 8, modes[k]);
            blit(sheet, r, k * 256, 0, 2);
        }
        Raster c = new Raster(128, 128);
        c.clear(0x101830);
        Mesh.cube().render(c, 100, 150, 60, Fx.ONE * 5, 140, Mesh.FLAT);
        blit(sheet, c, 3 * 256, 0, 2);
        // звезда и линия Ву в увеличении
        Raster s = new Raster(32, 32);
        s.clear(0x202020);
        int[] xs = new int[10], ys = new int[10];
        for (int i = 0; i < 10; i++) {
            int rr = (i % 2 == 0 ? 14 : 7) * 16;
            int an = 30 + i * 1024 / 10;
            xs[i] = 16 * 16 + 8 + Fx.mul(rr, Fx.cos(an));
            ys[i] = 16 * 16 + 8 + Fx.mul(rr, Fx.sin(an));
        }
        s.fillPolygon(xs, ys, 10, 0x40A0FF);
        blit(sheet, s, 0, 256, 8);
        Raster wu = new Raster(32, 32);
        wu.clear(0x202020);
        wu.lineWu(2, 5, 29, 26, 0xFFFFFF);
        wu.line(2, 10, 29, 31, 0xFFFF00);
        wu.circle(20, 10, 8, 0x40FF40);
        blit(sheet, wu, 256, 256, 8);
        javax.imageio.ImageIO.write(sheet, "png", new File(dir, "gfx_sheet.png"));
        System.out.println("ok");
    }

    static void blit(BufferedImage img, Raster r, int ox, int oy, int z) {
        for (int y = 0; y < r.h * z && oy + y < img.getHeight(); y++) {
            for (int x = 0; x < r.w * z && ox + x < img.getWidth(); x++) {
                img.setRGB(ox + x, oy + y, r.px[(y / z) * r.w + x / z]);
            }
        }
    }
}
