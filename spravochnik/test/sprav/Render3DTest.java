package sprav;

import java.util.Random;

/** Фиксированная точка и 3D-конвейер против double и против рендера без отбраковки. */
public class Render3DTest {
    static int ok = 0;
    static int bad = 0;

    static void check(String what, boolean c) {
        if (c) {
            ok++;
        } else {
            bad++;
        }
        System.out.println((c ? "OK   " : "FAIL ") + what);
    }

    public static void main(String[] a) {
        Random rnd = new Random(1);
        // 1. синус и поворот
        double maxSin = 0;
        for (int i = 0; i < Fx.ANGLES; i++) {
            maxSin = Math.max(maxSin, Math.abs(Fx.sin(i) / 65536.0 - Math.sin(i * 2 * Math.PI / Fx.ANGLES)));
        }
        check("таблица синусов: ошибка " + maxSin + " < 1e-5", maxSin < 1e-5);
        double maxOrt = 0;
        double maxRot = 0;
        for (int t = 0; t < 1000; t++) {
            int ax = rnd.nextInt(1024), ay = rnd.nextInt(1024), az = rnd.nextInt(1024);
            int[] m = Fx.rotation(ax, ay, az);
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    double s = 0;
                    for (int k = 0; k < 3; k++) {
                        s += m[3 * i + k] / 65536.0 * (m[3 * j + k] / 65536.0);
                    }
                    maxOrt = Math.max(maxOrt, Math.abs(s - (i == j ? 1 : 0)));
                }
            }
            // против double: Rz*Ry*Rx
            double x = ax * 2 * Math.PI / 1024, y = ay * 2 * Math.PI / 1024, z = az * 2 * Math.PI / 1024;
            double[] rx = {1, 0, 0, 0, Math.cos(x), -Math.sin(x), 0, Math.sin(x), Math.cos(x)};
            double[] ry = {Math.cos(y), 0, Math.sin(y), 0, 1, 0, -Math.sin(y), 0, Math.cos(y)};
            double[] rz = {Math.cos(z), -Math.sin(z), 0, Math.sin(z), Math.cos(z), 0, 0, 0, 1};
            double[] ref = mm(rz, mm(ry, rx));
            for (int i = 0; i < 9; i++) {
                maxRot = Math.max(maxRot, Math.abs(ref[i] - m[i] / 65536.0));
            }
        }
        check("поворот: ортогональность, ошибка " + maxOrt + " < 1e-4", maxOrt < 1e-4);
        check("поворот = Rz*Ry*Rx в double, ошибка " + maxRot + " < 1e-4", maxRot < 1e-4);
        check("isqrt", Fx.isqrt(1L << 40) == (1L << 20) && Fx.isqrt(99) == 9 && Fx.isqrt(100) == 10);
        // 2. отбраковка не меняет картинку замкнутой фигуры
        Mesh[] meshes = {Mesh.cube(), Mesh.torus(16, 10, Fx.ONE, Fx.ONE * 4 / 10)};
        String[] names = {"куб", "тор"};
        for (int k = 0; k < 2; k++) {
            int worst = 0;
            int drawnAll = 0;
            for (int t = 0; t < 50; t++) {
                int ax = rnd.nextInt(1024), ay = rnd.nextInt(1024), az = rnd.nextInt(1024);
                Raster r1 = new Raster(128, 128);
                r1.clear(0);
                meshes[k].cull = true;
                meshes[k].render(r1, ax, ay, az, Fx.ONE * 4, 100, Mesh.FLAT);
                Raster r2 = new Raster(128, 128);
                r2.clear(0);
                meshes[k].cull = false;
                meshes[k].render(r2, ax, ay, az, Fx.ONE * 4, 100, Mesh.FLAT);
                int diff = 0;
                int filled = 0;
                for (int p = 0; p < r1.px.length; p++) {
                    if (r1.px[p] != r2.px[p]) {
                        diff++;
                    }
                    if (r1.px[p] != 0) {
                        filled++;
                    }
                }
                drawnAll += filled;
                worst = Math.max(worst, diff * 1000 / Math.max(1, filled));
            }
            meshes[k].cull = true;
            check(names[k] + ": с отбраковкой = без неё (худшее расхождение " + worst / 10.0
                    + "% пикселей, всего " + drawnAll + ")", worst <= 5);
        }
        // 3. передняя грань куба освещена и имеет размер по перспективе
        Raster r = new Raster(128, 128);
        r.clear(0);
        Mesh cube = Mesh.cube();
        cube.render(r, 0, 0, 0, Fx.ONE * 4, 100, Mesh.FLAT);
        int cpx = r.get(64, 64);
        int red = (cpx >> 16) & 0xFF;
        // передняя грань z = -1 на расстоянии 3: полуширина 100/3 = 33,3 пикселя
        int left = 0;
        while (left < 128 && r.get(left, 64) == 0) {
            left++;
        }
        System.out.println("     центр: " + Integer.toHexString(cpx) + ", левый край: " + left);
        check("передняя грань: красная, освещена (ярче фона 0,2)", red > 0xE0 * 0.2 + 10
                && ((cpx >> 8) & 0xFF) < red);
        check("перспектива: край грани на 64 - 33 = 31 пикселе", Math.abs(left - 31) <= 1);
        // 4. Гуро и каркас не падают, число треугольников разумно
        Raster g = new Raster(128, 128);
        g.clear(0);
        int tg = meshes[1].render(g, 100, 200, 300, Fx.ONE * 4, 100, Mesh.GOURAUD);
        int tw = meshes[1].render(g, 100, 200, 300, Fx.ONE * 4, 100, Mesh.WIRE);
        check("тор 320 треугольников: видимых " + tg + " (около половины)", tg > 100 && tg < 220 && tg == tw);
        System.out.println(bad == 0 ? "ALL 3D OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }

    static double[] mm(double[] x, double[] y) {
        double[] r = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                for (int k = 0; k < 3; k++) {
                    r[3 * i + j] += x[3 * i + k] * y[3 * k + j];
                }
            }
        }
        return r;
    }
}
