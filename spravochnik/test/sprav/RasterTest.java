package sprav;

import java.util.Random;

/** Свойства растеризатора против точных эталонов (рациональная арифметика, double). */
public class RasterTest {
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
        Random rnd = new Random(42);
        // 1. Брезенхэм
        boolean lineOk = true;
        for (int t = 0; t < 3000 && lineOk; t++) {
            Raster r = new Raster(220, 220);
            int x0 = 10 + rnd.nextInt(200), y0 = 10 + rnd.nextInt(200);
            int x1 = 10 + rnd.nextInt(200), y1 = 10 + rnd.nextInt(200);
            int n = r.line(x0, y0, x1, y1, 1);
            int dx = x1 - x0, dy = y1 - y0;
            int major = Math.max(Math.abs(dx), Math.abs(dy));
            int cnt = 0;
            int[] perMajor = new int[220];
            for (int y = 0; y < 220; y++) {
                for (int x = 0; x < 220; x++) {
                    if (r.get(x, y) == 1) {
                        cnt++;
                        double dev;
                        if (Math.abs(dx) >= Math.abs(dy)) {
                            perMajor[x]++;
                            dev = dx == 0 ? 0 : Math.abs(y - (y0 + (double) (x - x0) * dy / dx));
                        } else {
                            perMajor[y]++;
                            dev = Math.abs(x - (x0 + (double) (y - y0) * dx / dy));
                        }
                        if (dev > 0.5 + 1e-9) {
                            lineOk = false;
                        }
                    }
                }
            }
            for (int i = 0; i < 220; i++) {
                if (perMajor[i] > 1) {
                    lineOk = false;
                }
            }
            if (cnt != major + 1 || n != major + 1 || r.get(x0, y0) != 1 || r.get(x1, y1) != 1) {
                lineOk = false;
            }
        }
        check("Брезенхэм: 3000 линий, по пикселю на шаг, отклонение <= 0,5, концы на месте", lineOk);
        // 2. окружность
        boolean circOk = true;
        for (int rad = 1; rad < 100 && circOk; rad++) {
            Raster r = new Raster(220, 220);
            r.circle(110, 110, rad, 1);
            for (int y = 0; y < 220; y++) {
                for (int x = 0; x < 220; x++) {
                    if (r.get(x, y) != 1) {
                        continue;
                    }
                    double d = Math.sqrt((x - 110) * (x - 110) + (y - 110) * (y - 110));
                    if (Math.abs(d - rad) > 0.5 + 1e-9) {
                        circOk = false;
                    }
                    boolean nb = false;
                    for (int k = 0; k < 9; k++) {
                        int xx = x + k % 3 - 1, yy = y + k / 3 - 1;
                        if (k != 4 && r.get(xx, yy) == 1) {
                            nb = true;
                        }
                    }
                    if (!nb && rad > 0) {
                        circOk = false;
                    }
                }
            }
        }
        check("окружность r = 1..99: расстояние до центра r +- 0,5, без разрывов", circOk);
        // 3. многоугольник против точной проверки центров
        boolean polyOk = true;
        int polyPixels = 0;
        for (int t = 0; t < 400 && polyOk; t++) {
            int n = 3 + rnd.nextInt(7);
            int[] xs = new int[n], ys = new int[n];
            for (int i = 0; i < n; i++) {
                xs[i] = rnd.nextInt(150 * 16) - 160;
                ys[i] = rnd.nextInt(130 * 16) - 160;
            }
            Raster r = new Raster(128, 120);
            r.fillPolygon(xs, ys, n, 1);
            for (int y = 0; y < 120; y++) {
                for (int x = 0; x < 128; x++) {
                    long px = x * 16 + 8, py = y * 16 + 8;
                    boolean in = false;
                    for (int i = 0, j = n - 1; i < n; j = i++) {
                        if ((ys[j] > py) != (ys[i] > py)) {
                            // xint > px  <=>  xs[j] + (py-ys[j])*(xs[i]-xs[j])/(ys[i]-ys[j]) > px
                            long num = (long) xs[j] * (ys[i] - ys[j]) + (py - ys[j]) * (xs[i] - xs[j]);
                            long den = ys[i] - ys[j];
                            boolean right = den > 0 ? num > px * den : num < px * den;
                            if (right) {
                                in = !in;
                            }
                        }
                    }
                    if (in != (r.get(x, y) == 1)) {
                        polyOk = false;
                    }
                    if (in) {
                        polyPixels++;
                    }
                }
            }
        }
        check("многоугольники: 400 случайных, совпадение с точной проверкой центров ("
                + polyPixels + " пикселей)", polyOk);
        // 4. треугольники: сетка со сдвинутыми вершинами - каждый пиксель ровно один раз
        boolean meshOk = true;
        for (int t = 0; t < 30 && meshOk; t++) {
            int gx = 8, gy = 7, cell = 16 * 16;
            int[][] vx = new int[gy + 1][gx + 1], vy = new int[gy + 1][gx + 1];
            for (int j = 0; j <= gy; j++) {
                for (int i = 0; i <= gx; i++) {
                    vx[j][i] = i * cell + (i > 0 && i < gx ? rnd.nextInt(cell / 2) - cell / 4 : 0);
                    vy[j][i] = j * cell + (j > 0 && j < gy ? rnd.nextInt(cell / 2) - cell / 4 : 0);
                }
            }
            Raster r = new Raster(128, 112);
            int[] cover = new int[128 * 112];
            for (int j = 0; j < gy; j++) {
                for (int i = 0; i < gx; i++) {
                    int[][] tris = {{i, j, i + 1, j, i + 1, j + 1}, {i, j, i + 1, j + 1, i, j + 1}};
                    for (int k = 0; k < 2; k++) {
                        int[] q = tris[k];
                        r.clear(0);
                        r.triangle(vx[q[1]][q[0]], vy[q[1]][q[0]], 0, 1, vx[q[3]][q[2]], vy[q[3]][q[2]], 0, 1,
                                vx[q[5]][q[4]], vy[q[5]][q[4]], 0, 1, false);
                        for (int p = 0; p < cover.length; p++) {
                            cover[p] += r.px[p];
                        }
                    }
                }
            }
            for (int p = 0; p < cover.length; p++) {
                if (cover[p] != 1) {
                    meshOk = false;
                }
            }
        }
        check("треугольники: 30 сеток по 112 треугольников, каждый пиксель ровно один раз", meshOk);
        // 5. z-буфер и Гуро
        int wrong = 0, total = 0;
        boolean gouraudOk = true;
        for (int t = 0; t < 200; t++) {
            Raster r = new Raster(128, 120);
            r.clear(0);
            r.clearZ();
            int[][] tri = new int[2][9];
            for (int k = 0; k < 2; k++) {
                for (int v = 0; v < 3; v++) {
                    tri[k][3 * v] = rnd.nextInt(128 * 16);
                    tri[k][3 * v + 1] = rnd.nextInt(120 * 16);
                    tri[k][3 * v + 2] = rnd.nextInt(1 << 24);
                }
            }
            int[] col = {0xFF0000, 0x0000FF};
            for (int k = 0; k < 2; k++) {
                int[] q = tri[k];
                r.triangle(q[0], q[1], q[2], col[k], q[3], q[4], q[5], col[k], q[6], q[7], q[8], col[k], true);
            }
            for (int y = 0; y < 120; y++) {
                for (int x = 0; x < 128; x++) {
                    double best = Double.MAX_VALUE;
                    int bc = 0;
                    double second = Double.MAX_VALUE;
                    for (int k = 0; k < 2; k++) {
                        double zz = depthAt(tri[k], x * 16 + 8, y * 16 + 8);
                        if (!Double.isNaN(zz)) {
                            if (zz < best) {
                                second = best;
                                best = zz;
                                bc = col[k];
                            } else {
                                second = Math.min(second, zz);
                            }
                        }
                    }
                    if (best == Double.MAX_VALUE) {
                        continue;
                    }
                    if (second != Double.MAX_VALUE && Math.abs(second - best) < 4096) {
                        continue;               // почти равная глубина - спорный пиксель
                    }
                    total++;
                    if (r.get(x, y) != bc) {
                        wrong++;
                    }
                }
            }
            // Гуро: цвет внутри диапазона цветов вершин
            Raster g = new Raster(128, 120);
            g.clear(-1);
            int[] q = tri[0];
            g.triangle(q[0], q[1], 0, 0x000000, q[3], q[4], 0, 0x808080, q[6], q[7], 0, 0xFFFFFF, false);
            for (int p = 0; p < g.px.length; p++) {
                int v = g.px[p];
                if (v != -1 && ((v >> 16) != ((v >> 8) & 0xFF) || (v >> 16) > 255)) {
                    gouraudOk = false;          // все каналы должны быть равны (серый)
                }
            }
        }
        System.out.println("     z-буфер: неверных " + wrong + " из " + total);
        check("z-буфер: 200 пар пересекающихся треугольников, ошибок < 0,1%", wrong * 1000 < total);
        check("Гуро: серые вершины дают серые пиксели", gouraudOk);
        // 6. заливка области против обхода в ширину
        boolean ffOk = true;
        for (int t = 0; t < 100 && ffOk; t++) {
            Raster r = new Raster(64, 48);
            r.clear(0);
            for (int k = 0; k < 40; k++) {
                r.line(rnd.nextInt(64), rnd.nextInt(48), rnd.nextInt(64), rnd.nextInt(48), 7);
            }
            int sx = rnd.nextInt(64), sy = rnd.nextInt(48);
            int[] ref = new int[r.px.length];
            System.arraycopy(r.px, 0, ref, 0, ref.length);
            int old = ref[sy * 64 + sx];
            int[] queue = new int[ref.length];
            int qh = 0, qt = 0;
            int refN = 0;
            if (old != 5) {
                queue[qt++] = sy * 64 + sx;
                ref[sy * 64 + sx] = 5;
                while (qh < qt) {
                    int p = queue[qh++];
                    refN++;
                    int x = p % 64, y = p / 64;
                    int[] nb = {x > 0 ? p - 1 : -1, x < 63 ? p + 1 : -1, y > 0 ? p - 64 : -1, y < 47 ? p + 64 : -1};
                    for (int k = 0; k < 4; k++) {
                        if (nb[k] >= 0 && ref[nb[k]] == old) {
                            ref[nb[k]] = 5;
                            queue[qt++] = nb[k];
                        }
                    }
                }
            }
            int n = r.floodFill(sx, sy, 5);
            if (n != refN) {
                ffOk = false;
            }
            for (int p = 0; p < ref.length; p++) {
                if (ref[p] != r.px[p]) {
                    ffOk = false;
                }
            }
        }
        check("заливка области: 100 случайных лабиринтов = обход в ширину", ffOk);
        // 7. Ву: сумма яркостей в столбце = 255 +- округление
        Raster r = new Raster(64, 64);
        r.clear(0);
        r.lineWu(2, 5, 60, 40, 0xFFFFFF);
        boolean wuOk = true;
        for (int x = 2; x <= 60; x++) {
            int s = 0;
            for (int y = 0; y < 64; y++) {
                s += r.get(x, y) & 0xFF;
            }
            if (Math.abs(s - 255) > 2) {
                wuOk = false;
            }
        }
        check("Ву: в каждом столбце суммарная яркость 255", wuOk);
        check("смешивание: mix(чёрный, белый, 128) = серый 128",
                Raster.mix(0, 0xFFFFFF, 128) == 0x808080);
        System.out.println(bad == 0 ? "ALL RASTER OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }

    /** Глубина плоскости треугольника в точке или NaN, если точка снаружи (строго). */
    static double depthAt(int[] q, double px, double py) {
        double x0 = q[0], y0 = q[1], x1 = q[3], y1 = q[4], x2 = q[6], y2 = q[7];
        double area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
        if (area == 0) {
            return Double.NaN;
        }
        double w0 = ((x2 - x1) * (py - y1) - (y2 - y1) * (px - x1)) / area;
        double w1 = ((x0 - x2) * (py - y2) - (y0 - y2) * (px - x2)) / area;
        double w2 = ((x1 - x0) * (py - y0) - (y1 - y0) * (px - x0)) / area;
        double eps = 1e-6;
        if (w0 < -eps || w1 < -eps || w2 < -eps) {
            return Double.NaN;
        }
        if (w0 < eps || w1 < eps || w2 < eps) {
            return Double.NaN - 0;              // на ребре - не проверяем
        }
        return w0 * q[2] + w1 * q[5] + w2 * q[8];
    }
}
