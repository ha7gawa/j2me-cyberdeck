package sprav;

import java.util.Random;

/** Текстура: покрытие как у triangle(), перспективная выборка против точного расчёта в double. */
public class TexTest {
    public static void main(String[] a) throws Exception {
        Random rnd = new Random(3);
        int[] tex = new int[64 * 64];
        for (int i = 0; i < tex.length; i++) {
            tex[i] = i;                         // цвет = номер текселя
        }
        int bad = 0;
        long total = 0;
        long wrongP = 0, wrongA = 0;
        boolean cover = true;
        for (int t = 0; t < 300; t++) {
            int[] x = new int[3], y = new int[3], z = new int[3], u = new int[3], v = new int[3];
            for (int k = 0; k < 3; k++) {
                x[k] = rnd.nextInt(128 * 16);
                y[k] = rnd.nextInt(128 * 16);
                z[k] = Fx.ONE + rnd.nextInt(Fx.ONE * 6);     // глубина 1..7 - сильная перспектива
                u[k] = rnd.nextInt(64 * 256);
                v[k] = rnd.nextInt(64 * 256);
            }
            Raster rp = new Raster(128, 128);
            rp.clear(-1);
            rp.clearZ();
            rp.texTriangle(x[0], y[0], z[0], u[0], v[0], x[1], y[1], z[1], u[1], v[1],
                    x[2], y[2], z[2], u[2], v[2], tex, 6, true, 256);
            Raster ra = new Raster(128, 128);
            ra.clear(-1);
            ra.clearZ();
            ra.texTriangle(x[0], y[0], z[0], u[0], v[0], x[1], y[1], z[1], u[1], v[1],
                    x[2], y[2], z[2], u[2], v[2], tex, 6, false, 256);
            Raster rc = new Raster(128, 128);
            rc.clear(-1);
            rc.triangle(x[0], y[0], 0, 7, x[1], y[1], 0, 7, x[2], y[2], 0, 7, false);
            double area = (double) (x[1] - x[0]) * (y[2] - y[0]) - (double) (y[1] - y[0]) * (x[2] - x[0]);
            for (int p = 0; p < rp.px.length; p++) {
                if ((rp.px[p] != -1) != (rc.px[p] != -1) || (ra.px[p] != -1) != (rc.px[p] != -1)) {
                    cover = false;
                }
                if (rp.px[p] == -1) {
                    continue;
                }
                double px = (p % 128) * 16 + 8, py = (p / 128) * 16 + 8;
                double w0 = ((x[2] - x[1]) * (py - y[1]) - (y[2] - y[1]) * (px - x[1])) / area;
                double w1 = ((x[0] - x[2]) * (py - y[2]) - (y[0] - y[2]) * (px - x[2])) / area;
                double w2 = 1 - w0 - w1;
                // перспективно: веса делим на z и нормируем
                double p0 = w0 / z[0], p1 = w1 / z[1], p2 = w2 / z[2], s = p0 + p1 + p2;
                double uu = (p0 * u[0] + p1 * u[1] + p2 * u[2]) / s / 256;
                double vv = (p0 * v[0] + p1 * v[1] + p2 * v[2]) / s / 256;
                int tu = rp.px[p] % 64, tvv = rp.px[p] / 64;
                // допускаем соседний тексель (округления на границе)
                if (Math.abs(tu - Math.floor(uu)) > 1 || Math.abs(tvv - Math.floor(vv)) > 1) {
                    wrongP++;
                }
                int au = ra.px[p] % 64, av = ra.px[p] / 64;
                if (Math.abs(au - Math.floor(uu)) > 1 || Math.abs(av - Math.floor(vv)) > 1) {
                    wrongA++;
                }
                total++;
            }
        }
        System.out.println("покрытие как у triangle(): " + (cover ? "OK" : "FAIL"));
        System.out.println("с перспективой: дальше соседнего текселя " + wrongP + " из " + total);
        System.out.println("аффинно: дальше соседнего текселя " + wrongA + " из " + total
                + " (" + wrongA * 100 / Math.max(1, total) + "%) - это и есть искажение");
        boolean ok = cover && wrongP * 1000 < total && wrongA > total / 10;
        System.out.println(ok ? "ALL TEX OK" : "TEX FAILED");
        // снимок для глаз
        Raster r = new Raster(128, 128);
        Mesh cube = Mesh.cube();
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(512, 256,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int k = 0; k < 2; k++) {
            r.clear(0x101830);
            cube.render(r, 60, 140, 30, Fx.ONE * 3, 110, k == 0 ? Mesh.TEX_AFFINE : Mesh.TEX_PERSP);
            GfxSnap.blit(img, r, k * 256, 0, 2);
        }
        javax.imageio.ImageIO.write(img, "png", new java.io.File(a[0], "tex_sheet.png"));
    }
}
