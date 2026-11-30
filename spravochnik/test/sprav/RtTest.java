package sprav;

import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Трассировка: картинки в PNG и сверка фиксированной точки с независимым расчётом в double.
 * Пересечение луча с шаром и с полом в double, сравнение номера объекта и точки попадания.
 */
public class RtTest {
    public static void main(String[] a) throws Exception {
        int w = 128, h = 128;
        Rt rt = Rt.demoScene();
        BufferedImage img = new BufferedImage(w * 3, h, BufferedImage.TYPE_INT_RGB);
        int[] ray = new int[6];
        long t0 = System.currentTimeMillis();
        int objMismatch = 0, total = 0;
        double maxDist = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                Rt.cameraRay(x, y, w, h, ray);
                // независимая проверка пересечения в double
                double[] o = {ray[0] / 65536.0, ray[1] / 65536.0, ray[2] / 65536.0};
                double[] d = {ray[3] / 65536.0, ray[4] / 65536.0, ray[5] / 65536.0};
                double bestT = Double.MAX_VALUE;
                int bestObj = -2;
                for (int i = 0; i < rt.ns; i++) {
                    double cx = rt.sph[7 * i] / 65536.0, cy = rt.sph[7 * i + 1] / 65536.0;
                    double cz = rt.sph[7 * i + 2] / 65536.0, r = rt.sph[7 * i + 3] / 65536.0;
                    double ox = o[0] - cx, oy = o[1] - cy, oz = o[2] - cz;
                    double b = ox * d[0] + oy * d[1] + oz * d[2];
                    double c = ox * ox + oy * oy + oz * oz - r * r;
                    double disc = b * b - c;
                    if (disc >= 0) {
                        double t = -b - Math.sqrt(disc);
                        if (t > 1e-3 && t < bestT) {
                            bestT = t;
                            bestObj = i;
                        }
                    }
                }
                if (d[1] < 0) {
                    double t = (-1 - o[1]) / d[1];
                    if (t > 1e-3 && t < bestT && t < 40) {
                        bestT = t;
                        bestObj = -1;
                    }
                }
                int ft = rt.intersect(ray, 0, ray, 3);
                int fo = ft < 0 ? -2 : rt.hitObj;
                total++;
                if (fo != bestObj) {
                    objMismatch++;
                } else if (ft >= 0) {
                    maxDist = Math.max(maxDist, Math.abs(ft / 65536.0 - bestT));
                }
                img.setRGB(x, y, rt.whitted(ray, 0, ray, 3, 2));
            }
        }
        long tw = System.currentTimeMillis() - t0;
        System.out.println("Уиттед: " + tw + " мс; объект не совпал в " + objMismatch + " из " + total
                + " лучей, макс. ошибка расстояния " + maxDist);
        t0 = System.currentTimeMillis();
        Rt m = new Rt(new int[0]);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                Rt.cameraRay(x, y, w, h, ray);
                ray[2] = -ONE2;
                img.setRGB(w + x, y, m.marchColor(ray));
            }
        }
        long tm = System.currentTimeMillis() - t0;
        System.out.println("ray marching: " + tm + " мс, шагов " + m.marchSteps + " (" + m.marchSteps / (w * h)
                + " на пиксель)");
        // path tracing 64x64, 64 прохода
        Rt p = Rt.ptScene();
        int pw = 64, ph = 64, passes = Integer.parseInt(a.length > 1 ? a[1] : "64");
        int[] acc = new int[pw * ph * 3];
        t0 = System.currentTimeMillis();
        for (int s = 0; s < passes; s++) {
            p.seed(s * 7919 + 1);
            for (int y = 0; y < ph; y++) {
                for (int x = 0; x < pw; x++) {
                    Rt.cameraRay(x, y, pw, ph, ray);
                    p.pathSample(ray, acc, (y * pw + x) * 3, 3);
                }
            }
        }
        long tp = System.currentTimeMillis() - t0;
        double mean = 0;
        for (int y = 0; y < ph; y++) {
            for (int x = 0; x < pw; x++) {
                int i = (y * pw + x) * 3;
                int c = Rt.tone(acc[i] / passes) << 16 | Rt.tone(acc[i + 1] / passes) << 8 | Rt.tone(acc[i + 2] / passes);
                mean += Rt.tone(acc[i] / passes);
                for (int k = 0; k < 4; k++) {
                    img.setRGB(2 * w + 2 * x + (k & 1), 2 * y + (k >> 1), c);
                }
            }
        }
        System.out.println("path tracing 64x64, " + passes + " проходов: " + tp + " мс, средняя яркость R "
                + (int) (mean / (pw * ph)));
        ImageIO_write(img, new File(a[0], "rt_sheet.png"));
        boolean ok = objMismatch * 1000 < total && maxDist < 0.01;
        System.out.println(ok ? "ALL RT OK" : "RT FAILED");
    }

    static final int ONE2 = Rt.ONE;

    static void ImageIO_write(BufferedImage img, File f) throws Exception {
        javax.imageio.ImageIO.write(img, "png", f);
    }
}
