package sprav;

/**
 * Сетка треугольников и программный 3D-конвейер:
 * поворот - перенос - перспектива - отбраковка задних граней - свет - растеризация с z-буфером.
 * Код глав «Математика 3D» и «3D-конвейер».
 */
final class Mesh {

    final int nv;
    final int[] v;          // вершины x, y, z (16.16)
    final int[] vn;         // нормали вершин (16.16, длина 1) - для Гуро
    final int[] f;          // треугольники: тройки индексов, обход против часовой снаружи
    final int[] fc;         // цвет грани

    /** Отбраковка задних граней; выключается в тесте для сравнения. */
    boolean cull = true;

    // рабочие массивы конвейера
    private final int[] tv;     // повёрнутые и сдвинутые вершины
    private final int[] sx;     // экранные x, y в 1/16 пикселя
    private final int[] sy;
    private final int[] tn;     // повёрнутые нормали

    Mesh(int[] v, int[] f, int[] fc) {
        this.v = v;
        this.f = f;
        this.fc = fc;
        nv = v.length / 3;
        tv = new int[v.length];
        tn = new int[v.length];
        sx = new int[nv];
        sy = new int[nv];
        vn = new int[v.length];
        // нормаль вершины = среднее нормалей прилегающих граней
        long[] acc = new long[v.length];
        for (int t = 0; t < f.length; t += 3) {
            long[] n = faceNormal(v, f[t], f[t + 1], f[t + 2]);
            for (int k = 0; k < 3; k++) {
                int i = f[t + k] * 3;
                acc[i] += n[0];
                acc[i + 1] += n[1];
                acc[i + 2] += n[2];
            }
        }
        for (int i = 0; i < v.length; i += 3) {
            normalize(acc[i], acc[i + 1], acc[i + 2], vn, i);
        }
    }

    /** Векторное произведение (b - a) x (c - a), без нормировки. */
    static long[] faceNormal(int[] v, int a, int b, int c) {
        long ux = v[3 * b] - v[3 * a], uy = v[3 * b + 1] - v[3 * a + 1], uz = v[3 * b + 2] - v[3 * a + 2];
        long wx = v[3 * c] - v[3 * a], wy = v[3 * c + 1] - v[3 * a + 1], wz = v[3 * c + 2] - v[3 * a + 2];
        return new long[] {(uy * wz - uz * wy) >> 16, (uz * wx - ux * wz) >> 16, (ux * wy - uy * wx) >> 16};
    }

    static void normalize(long x, long y, long z, int[] out, int o) {
        long len = Fx.isqrt(x * x + y * y + z * z);
        if (len == 0) {
            out[o] = out[o + 1] = out[o + 2] = 0;
            return;
        }
        out[o] = (int) ((x << 16) / len);
        out[o + 1] = (int) ((y << 16) / len);
        out[o + 2] = (int) ((z << 16) / len);
    }

    // ---------- готовые фигуры ----------

    static Mesh cube() {
        int o = Fx.ONE;
        int[] v = {-o, -o, -o, o, -o, -o, o, o, -o, -o, o, -o, -o, -o, o, o, -o, o, o, o, o, -o, o, o};
        int[] f = {
            0, 2, 1, 0, 3, 2,       // зад z = -1
            4, 5, 6, 4, 6, 7,       // перед z = +1
            0, 1, 5, 0, 5, 4,       // низ y = -1
            3, 7, 6, 3, 6, 2,       // верх y = +1
            0, 4, 7, 0, 7, 3,       // лево x = -1
            1, 2, 6, 1, 6, 5,       // право x = +1
        };
        int[] c = {0xE04040, 0xE04040, 0x40C040, 0x40C040, 0x4060E0, 0x4060E0,
            0xE0C040, 0xE0C040, 0xC040C0, 0xC040C0, 0x40C0C0, 0x40C0C0};
        return new Mesh(v, f, c);
    }

    /** Тор: n сегментов по большому кругу, m по малому. R, r - радиусы (16.16). */
    static Mesh torus(int n, int m, int bigR, int r) {
        int[] v = new int[n * m * 3];
        for (int i = 0; i < n; i++) {
            int a = i * Fx.ANGLES / n;
            for (int j = 0; j < m; j++) {
                int b = j * Fx.ANGLES / m;
                int rr = bigR + Fx.mul(r, Fx.cos(b));
                int k = (i * m + j) * 3;
                v[k] = Fx.mul(rr, Fx.cos(a));
                v[k + 1] = Fx.mul(r, Fx.sin(b));
                v[k + 2] = Fx.mul(rr, Fx.sin(a));
            }
        }
        int[] f = new int[n * m * 6];
        int[] c = new int[n * m * 2];
        int t = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                int a = i * m + j;
                int b = ((i + 1) % n) * m + j;
                int cc = ((i + 1) % n) * m + (j + 1) % m;
                int d = i * m + (j + 1) % m;
                f[t * 3] = a; f[t * 3 + 1] = d; f[t * 3 + 2] = cc;
                c[t++] = 0xD08030;
                f[t * 3] = a; f[t * 3 + 1] = cc; f[t * 3 + 2] = b;
                c[t++] = 0xD08030;
            }
        }
        return new Mesh(v, f, c);
    }

    // ---------- конвейер ----------

    static final int WIRE = 0;
    static final int FLAT = 1;
    static final int GOURAUD = 2;
    static final int TEX_AFFINE = 3;
    static final int TEX_PERSP = 4;

    /** Текстура 64 x 64: шахматка 8 x 8 с рамкой - на ней хорошо видны искажения. */
    static int[] checker() {
        int[] t = new int[64 * 64];
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                boolean b = ((x >> 3) + (y >> 3)) % 2 == 0;
                int c = b ? 0xF0F0F0 : 0x2050C0;
                if (x < 2 || y < 2 || x > 61 || y > 61) {
                    c = 0xE04020;
                }
                t[y * 64 + x] = c;
            }
        }
        return t;
    }

    private int[] tex;

    /** Координата грани [-1, 1] (16.16) -> тексель 8.8 в [0, 64). */
    private static int uv(int c) {
        int t = (c + Fx.ONE) >> 3;
        return t > 16383 ? 16383 : t < 0 ? 0 : t;
    }

    /**
     * Нарисовать: углы поворота, расстояние до камеры dist (16.16), фокус focal в пикселях.
     * Возвращает число нарисованных треугольников.
     */
    int render(Raster r, int ax, int ay, int az, int dist, int focal, int mode) {
        int[] m = Fx.rotation(ax, ay, az);
        int cx = r.w * Raster.SUB / 2;
        int cy = r.h * Raster.SUB / 2;
        for (int i = 0; i < nv; i++) {
            int k = 3 * i;
            Fx.apply(m, v[k], v[k + 1], v[k + 2], tv, k);
            tv[k + 2] += dist;                          // камера смотрит вдоль +z
            int z = tv[k + 2];
            if (z < Fx.ONE / 16) {
                z = Fx.ONE / 16;                        // не делить на ноль (отсечения нет)
            }
            // перспектива: x' = x * f / z; y вверх - экран вниз
            sx[i] = cx + (int) (((long) tv[k] * focal * Raster.SUB) / z);
            sy[i] = cy - (int) (((long) tv[k + 1] * focal * Raster.SUB) / z);
            if (mode == GOURAUD) {
                Fx.apply(m, vn[k], vn[k + 1], vn[k + 2], tn, k);
            }
        }
        if (mode != WIRE) {
            r.clearZ();
        }
        int drawn = 0;
        for (int t = 0; t < f.length; t += 3) {
            int a = f[t], b = f[t + 1], c = f[t + 2];
            // отбраковка: площадь на экране <= 0 - грань смотрит от нас (экранный y вниз меняет знак)
            long area = Raster.edge(sx[a], sy[a], sx[b], sy[b], sx[c], sy[c]);
            if (cull && area <= 0) {
                continue;
            }
            drawn++;
            if (mode == WIRE) {
                int col = 0x80FF80;
                r.line(sx[a] >> 4, sy[a] >> 4, sx[b] >> 4, sy[b] >> 4, col);
                r.line(sx[b] >> 4, sy[b] >> 4, sx[c] >> 4, sy[c] >> 4, col);
                r.line(sx[c] >> 4, sy[c] >> 4, sx[a] >> 4, sy[a] >> 4, col);
                continue;
            }
            if (mode >= TEX_AFFINE) {
                if (tex == null) {
                    tex = checker();
                }
                // развёртка по главной оси нормали в координатах модели
                long[] on = faceNormal(v, a, b, c);
                int axis = Math.abs(on[0]) >= Math.abs(on[1]) && Math.abs(on[0]) >= Math.abs(on[2]) ? 0
                       : Math.abs(on[1]) >= Math.abs(on[2]) ? 1 : 2;
                int iu = axis == 0 ? 1 : 0;
                int iv = axis == 2 ? 1 : 2;
                long[] n = faceNormal(tv, a, b, c);
                int[] nn = new int[3];
                normalize(n[0], n[1], n[2], nn, 0);
                int d = (int) (((long) -nn[0] + nn[1] - nn[2]) * 37837 >> 16);
                int light = 51 + (d > 0 ? d * 205 >> 16 : 0);
                r.texTriangle(sx[a], sy[a], tv[3 * a + 2], uv(v[3 * a + iu]), uv(v[3 * a + iv]),
                        sx[b], sy[b], tv[3 * b + 2], uv(v[3 * b + iu]), uv(v[3 * b + iv]),
                        sx[c], sy[c], tv[3 * c + 2], uv(v[3 * c + iu]), uv(v[3 * c + iv]),
                        tex, 6, mode == TEX_PERSP, light);
                continue;
            }
            int base = fc[t / 3];
            int ca, cb, cc;
            if (mode == FLAT) {
                long[] n = faceNormal(tv, a, b, c);
                int[] nn = new int[3];
                normalize(n[0], n[1], n[2], nn, 0);
                ca = cb = cc = shade(base, nn[0], nn[1], nn[2]);
            } else {
                ca = shade(base, tn[3 * a], tn[3 * a + 1], tn[3 * a + 2]);
                cb = shade(base, tn[3 * b], tn[3 * b + 1], tn[3 * b + 2]);
                cc = shade(base, tn[3 * c], tn[3 * c + 1], tn[3 * c + 2]);
            }
            r.triangle(sx[a], sy[a], tv[3 * a + 2], ca, sx[b], sy[b], tv[3 * b + 2], cb,
                    sx[c], sy[c], tv[3 * c + 2], cc, true);
        }
        return drawn;
    }

    /** Свет по Ламберту: яркость = фон + max(0, n · L). Свет сверху-слева-спереди. */
    static int shade(int base, int nx, int ny, int nz) {
        // L = (-1, 1, -1) / sqrt(3): к камере (z к нам отрицательный)
        int d = (int) (((long) -nx + ny - nz) * 37837 >> 16);     // 37837 = 65536 / sqrt(3)
        if (d < 0) {
            d = 0;
        }
        int k = 13107 + Fx.mul(d, 52429);                         // 0,2 фон + 0,8 рассеянный
        int r = Fx.mul((base >> 16) & 0xFF, k);
        int g = Fx.mul((base >> 8) & 0xFF, k);
        int b = Fx.mul(base & 0xFF, k);
        return (r << 16) | (g << 8) | b;
    }
}
