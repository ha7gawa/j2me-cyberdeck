package sprav;

/**
 * Свой растеризатор: картинка - массив int 0xRRGGBB, w x h. Код глав раздела «Графика».
 * Всё целочисленное: на телефоне нет FPU, float эмулируется программно.
 * Координаты вершин многоугольников и треугольников - с 4 битами под пиксель (x16).
 */
final class Raster {

    static final int SUB = 16;                  // субпиксель: 1/16
    static final int SUB_BITS = 4;

    final int w;
    final int h;
    final int[] px;
    int[] z;                                    // z-буфер, создаётся по требованию

    Raster(int w, int h) {
        this.w = w;
        this.h = h;
        px = new int[w * h];
    }

    void clear(int c) {
        for (int i = 0; i < px.length; i++) {
            px[i] = c;
        }
    }

    void clearZ() {
        if (z == null) {
            z = new int[w * h];
        }
        for (int i = 0; i < z.length; i++) {
            z[i] = Integer.MAX_VALUE;
        }
    }

    void set(int x, int y, int c) {
        if (x >= 0 && y >= 0 && x < w && y < h) {
            px[y * w + x] = c;
        }
    }

    int get(int x, int y) {
        return px[y * w + x];
    }

    /** Смешать цвет c с пикселем: a = 0..255 (непрозрачность). */
    void blend(int x, int y, int c, int a) {
        if (x < 0 || y < 0 || x >= w || y >= h) {
            return;
        }
        int i = y * w + x;
        px[i] = mix(px[i], c, a);
    }

    /** (1 - a) * фон + a * цвет по каждому каналу, a = 0..255. */
    static int mix(int bg, int c, int a) {
        int na = 255 - a;
        int r = (((bg >> 16) & 0xFF) * na + ((c >> 16) & 0xFF) * a + 127) / 255;
        int g = (((bg >> 8) & 0xFF) * na + ((c >> 8) & 0xFF) * a + 127) / 255;
        int b = ((bg & 0xFF) * na + (c & 0xFF) * a + 127) / 255;
        return (r << 16) | (g << 8) | b;
    }

    // ---------- линии ----------

    /**
     * Брезенхэм (1965): только сложения и сравнения. Ошибка err следит, насколько
     * настоящая прямая ушла от текущего пикселя. Возвращает число пикселей.
     */
    int line(int x0, int y0, int x1, int y1, int c) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;                      // ошибка = dx*|y - y_ideal|*2 ... в целых
        int n = 0;
        while (true) {
            set(x0, y0, c);
            n++;
            if (x0 == x1 && y0 == y1) {
                return n;
            }
            int e2 = 2 * err;
            if (e2 >= dy) {                     // шаг по x
                err += dy;
                x0 += sx;
            }
            if (e2 <= dx) {                     // шаг по y
                err += dx;
                y0 += sy;
            }
        }
    }

    /**
     * Сглаженная линия Ву (1991): на каждом шаге по главной оси два пикселя,
     * яркость делится по расстоянию до настоящей прямой. Наклон - в 16.16.
     */
    void lineWu(int x0, int y0, int x1, int y1, int c) {
        boolean steep = Math.abs(y1 - y0) > Math.abs(x1 - x0);
        if (steep) {
            int t = x0; x0 = y0; y0 = t;
            t = x1; x1 = y1; y1 = t;
        }
        if (x0 > x1) {
            int t = x0; x0 = x1; x1 = t;
            t = y0; y0 = y1; y1 = t;
        }
        int dx = x1 - x0;
        int grad = dx == 0 ? 0 : ((y1 - y0) << 16) / dx;   // наклон 16.16
        int y = y0 << 16;
        for (int x = x0; x <= x1; x++) {
            int yi = y >> 16;
            int f = (y >> 8) & 0xFF;            // дробная часть 0..255
            if (steep) {
                blend(yi, x, c, 255 - f);
                blend(yi + 1, x, c, f);
            } else {
                blend(x, yi, c, 255 - f);
                blend(x, yi + 1, c, f);
            }
            y += grad;
        }
    }

    /** Окружность методом средней точки: 1/8 считается, остальное - симметрия. */
    int circle(int cx, int cy, int r, int c) {
        int x = r;
        int y = 0;
        int d = 1 - r;                          // знак: середина между пикселями внутри или снаружи
        int n = 0;
        while (x >= y) {
            set(cx + x, cy + y, c); set(cx - x, cy + y, c);
            set(cx + x, cy - y, c); set(cx - x, cy - y, c);
            set(cx + y, cy + x, c); set(cx - y, cy + x, c);
            set(cx + y, cy - x, c); set(cx - y, cy - x, c);
            n++;
            y++;
            if (d < 0) {
                d += 2 * y + 1;
            } else {
                x--;
                d += 2 * (y - x) + 1;
            }
        }
        return n;
    }

    // ---------- заливка ----------

    /**
     * Заливка многоугольника по строкам (правило чётности). Вершины в 1/16 пикселя.
     * Пиксель закрашен, если его центр внутри: для каждой строки ищем пересечения
     * рёбер с линией центров, сортируем и красим промежутки [x1, x2).
     */
    void fillPolygon(int[] xs, int[] ys, int n, int c) {
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            minY = Math.min(minY, ys[i]);
            maxY = Math.max(maxY, ys[i]);
        }
        int y0 = Math.max(0, (minY - SUB / 2 + SUB - 1) >> SUB_BITS);     // первый центр >= minY
        int y1 = Math.min(h - 1, (maxY - SUB / 2) >> SUB_BITS);
        long[] xi = new long[n];
        for (int y = y0; y <= y1; y++) {
            int py = y * SUB + SUB / 2;         // центр строки в 1/16
            int k = 0;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                int ya = ys[j];
                int yb = ys[i];
                if ((ya > py) != (yb > py)) {   // ребро пересекает строку (полуоткрыто)
                    // x пересечения * (yb - ya), храним как дробь со знаменателем 2^16
                    long num = (long) xs[j] * (yb - ya) + (long) (py - ya) * (xs[i] - xs[j]);
                    xi[k++] = floorDiv(num << 16, yb - ya);
                }
            }
            sortLongs(xi, k);
            for (int p = 0; p + 1 < k; p += 2) {
                // центр x*16+8 внутри, если xa <= центр < xb
                int xa = (int) ceilShift(xi[p] - ((long) (SUB / 2) << 16), 16 + SUB_BITS);
                int xb = (int) ceilShift(xi[p + 1] - ((long) (SUB / 2) << 16), 16 + SUB_BITS);
                if (xa < 0) {
                    xa = 0;
                }
                if (xb > w) {
                    xb = w;
                }
                for (int x = xa; x < xb; x++) {
                    px[y * w + x] = c;
                }
            }
        }
    }

    static long floorDiv(long a, long b) {
        long q = a / b;
        if ((a % b != 0) && ((a < 0) != (b < 0))) {
            q--;
        }
        return q;
    }

    private static long ceilShift(long v, int bits) {
        return -((-v) >> bits);
    }

    private static void sortLongs(long[] a, int n) {
        for (int i = 1; i < n; i++) {
            long v = a[i];
            int j = i - 1;
            while (j >= 0 && a[j] > v) {
                a[j + 1] = a[j];
                j--;
            }
            a[j + 1] = v;
        }
    }

    /**
     * Заливка области (flood fill) отрезками: вместо рекурсии на каждый пиксель -
     * стек горизонтальных отрезков. Рекурсия по пикселям на телефоне переполнит стек.
     */
    int floodFill(int x, int y, int c) {
        if (x < 0 || y < 0 || x >= w || y >= h) {
            return 0;
        }
        int old = px[y * w + x];
        if (old == c) {
            return 0;
        }
        int[] stack = new int[256];
        int sp = 0;
        stack[sp++] = y * w + x;
        int n = 0;
        while (sp > 0) {
            int p = stack[--sp];
            int py = p / w;
            int lx = p % w;
            if (px[p] != old) {
                continue;
            }
            while (lx > 0 && px[py * w + lx - 1] == old) {
                lx--;                           // до левого края отрезка
            }
            boolean up = false;
            boolean down = false;
            for (int xx = lx; xx < w && px[py * w + xx] == old; xx++) {
                px[py * w + xx] = c;
                n++;
                // над и под отрезком кладём в стек по одному пикселю на каждый новый отрезок
                if (py > 0) {
                    boolean o = px[(py - 1) * w + xx] == old;
                    if (o && !up) {
                        stack = push(stack, sp++, (py - 1) * w + xx);
                    }
                    up = o;
                }
                if (py < h - 1) {
                    boolean o = px[(py + 1) * w + xx] == old;
                    if (o && !down) {
                        stack = push(stack, sp++, (py + 1) * w + xx);
                    }
                    down = o;
                }
            }
        }
        return n;
    }

    private static int[] push(int[] s, int at, int v) {
        if (at == s.length) {
            int[] t = new int[s.length * 2];
            System.arraycopy(s, 0, t, 0, s.length);
            s = t;
        }
        s[at] = v;
        return s;
    }

    // ---------- треугольники ----------

    /** Функция ребра: > 0, если точка (px, py) слева от a->b (в экранных осях y вниз - справа). */
    static long edge(int ax, int ay, int bx, int by, int px, int py) {
        return (long) (bx - ax) * (py - ay) - (long) (by - ay) * (px - ax);
    }

    /**
     * Треугольник с z-буфером и плавной (Гуро) окраской. Координаты x, y в 1/16 пикселя,
     * z - глубина (меньше = ближе), цвета вершин 0xRRGGBB.
     * Правило «верх-лево»: пиксель на общем ребре двух треугольников красится ровно один раз.
     * zTest = false - без z-буфера. Возвращает число закрашенных пикселей.
     */
    int triangle(int x0, int y0, int z0, int c0, int x1, int y1, int z1, int c1,
                 int x2, int y2, int z2, int c2, boolean zTest) {
        long area = edge(x0, y0, x1, y1, x2, y2);
        if (area == 0) {
            return 0;
        }
        if (area < 0) {                         // приводим к одному обходу
            int t = x1; x1 = x2; x2 = t;
            t = y1; y1 = y2; y2 = t;
            t = z1; z1 = z2; z2 = t;
            t = c1; c1 = c2; c2 = t;
            area = -area;
        }
        int minX = Math.max(0, (Math.min(x0, Math.min(x1, x2)) >> SUB_BITS));
        int maxX = Math.min(w - 1, (Math.max(x0, Math.max(x1, x2)) >> SUB_BITS));
        int minY = Math.max(0, (Math.min(y0, Math.min(y1, y2)) >> SUB_BITS));
        int maxY = Math.min(h - 1, (Math.max(y0, Math.max(y1, y2)) >> SUB_BITS));
        if (minX > maxX || minY > maxY) {
            return 0;
        }
        // смещения правила «верх-лево»: на остальных рёбрах точка на ребре не считается
        long b0 = topLeft(x1, y1, x2, y2) ? 0 : -1;
        long b1 = topLeft(x2, y2, x0, y0) ? 0 : -1;
        long b2 = topLeft(x0, y0, x1, y1) ? 0 : -1;
        int cx = minX * SUB + SUB / 2;
        int cy = minY * SUB + SUB / 2;
        long w0r = edge(x1, y1, x2, y2, cx, cy) + b0;
        long w1r = edge(x2, y2, x0, y0, cx, cy) + b1;
        long w2r = edge(x0, y0, x1, y1, cx, cy) + b2;
        // шаги функций рёбер на пиксель
        long a0 = -(long) (y2 - y1) * SUB;
        long a1 = -(long) (y0 - y2) * SUB;
        long a2 = -(long) (y1 - y0) * SUB;
        long d0 = (long) (x2 - x1) * SUB;
        long d1 = (long) (x0 - x2) * SUB;
        long d2 = (long) (x1 - x0) * SUB;
        // интерполяция: значение = (w0*v0 + w1*v1 + w2*v2) / area; считаем в 16.16 приращениями
        int zr = interp(w0r - b0, w1r - b1, w2r - b2, z0, z1, z2, area);
        int zdx = interpStep(a0, a1, a2, z0, z1, z2, area);
        int zdy = interpStep(d0, d1, d2, z0, z1, z2, area);
        int[] ch = new int[9];
        for (int k = 0; k < 3; k++) {
            int sh = 16 - 8 * k;
            int v0 = (c0 >> sh) & 0xFF;
            int v1 = (c1 >> sh) & 0xFF;
            int v2 = (c2 >> sh) & 0xFF;
            ch[3 * k] = interp(w0r - b0, w1r - b1, w2r - b2, v0 << 16, v1 << 16, v2 << 16, area);
            ch[3 * k + 1] = interpStep(a0, a1, a2, v0 << 16, v1 << 16, v2 << 16, area);
            ch[3 * k + 2] = interpStep(d0, d1, d2, v0 << 16, v1 << 16, v2 << 16, area);
        }
        boolean flat = c0 == c1 && c1 == c2;
        int n = 0;
        for (int y = minY; y <= maxY; y++) {
            long w0 = w0r;
            long w1 = w1r;
            long w2 = w2r;
            int zz = zr;
            int r = ch[0];
            int g = ch[3];
            int b = ch[6];
            int row = y * w;
            for (int x = minX; x <= maxX; x++) {
                if ((w0 | w1 | w2) >= 0) {
                    int i = row + x;
                    if (!zTest || zz < z[i]) {
                        if (zTest) {
                            z[i] = zz;
                        }
                        px[i] = flat ? c0 : (clamp8(r >> 16) << 16) | (clamp8(g >> 16) << 8) | clamp8(b >> 16);
                        n++;
                    }
                }
                w0 += a0;
                w1 += a1;
                w2 += a2;
                zz += zdx;
                r += ch[1];
                g += ch[4];
                b += ch[7];
            }
            w0r += d0;
            w1r += d1;
            w2r += d2;
            zr += zdy;
            ch[0] += ch[2];
            ch[3] += ch[5];
            ch[6] += ch[8];
        }
        return n;
    }

    /**
     * Треугольник с текстурой tex (сторона 1 << texBits, 0xRRGGBB) и z-буфером.
     * u, v - координаты в текстуре в 8.8 (тексель * 256), z - глубина 16.16 (> 0).
     * persp = false: u и v смешиваются линейно по экрану (аффинно, «плывёт»).
     * persp = true: линейно смешиваются u/z, v/z и 1/z, в каждом пикселе - деление.
     * light - яркость 0..256. Обход и правило «верх-лево» - как в triangle().
     */
    int texTriangle(int x0, int y0, int z0, int u0, int v0, int x1, int y1, int z1, int u1, int v1,
                    int x2, int y2, int z2, int u2, int v2, int[] tex, int texBits, boolean persp, int light) {
        long area = edge(x0, y0, x1, y1, x2, y2);
        if (area == 0) {
            return 0;
        }
        if (area < 0) {
            int t = x1; x1 = x2; x2 = t;
            t = y1; y1 = y2; y2 = t;
            t = z1; z1 = z2; z2 = t;
            t = u1; u1 = u2; u2 = t;
            t = v1; v1 = v2; v2 = t;
            area = -area;
        }
        int minX = Math.max(0, Math.min(x0, Math.min(x1, x2)) >> SUB_BITS);
        int maxX = Math.min(w - 1, Math.max(x0, Math.max(x1, x2)) >> SUB_BITS);
        int minY = Math.max(0, Math.min(y0, Math.min(y1, y2)) >> SUB_BITS);
        int maxY = Math.min(h - 1, Math.max(y0, Math.max(y1, y2)) >> SUB_BITS);
        if (minX > maxX || minY > maxY) {
            return 0;
        }
        long b0 = topLeft(x1, y1, x2, y2) ? 0 : -1;
        long b1 = topLeft(x2, y2, x0, y0) ? 0 : -1;
        long b2 = topLeft(x0, y0, x1, y1) ? 0 : -1;
        int cx = minX * SUB + SUB / 2;
        int cy = minY * SUB + SUB / 2;
        long w0r = edge(x1, y1, x2, y2, cx, cy) + b0;
        long w1r = edge(x2, y2, x0, y0, cx, cy) + b1;
        long w2r = edge(x0, y0, x1, y1, cx, cy) + b2;
        long a0 = -(long) (y2 - y1) * SUB, a1 = -(long) (y0 - y2) * SUB, a2 = -(long) (y1 - y0) * SUB;
        long d0 = (long) (x2 - x1) * SUB, d1 = (long) (x0 - x2) * SUB, d2 = (long) (x1 - x0) * SUB;
        long e0 = w0r - b0, e1 = w1r - b1, e2 = w2r - b2;
        // значения в вершинах: z; затем либо u, v, либо u*q, v*q и q = 2^32 / z (около 2^14)
        int q0 = (int) ((1L << 32) / z0), q1 = (int) ((1L << 32) / z1), q2 = (int) ((1L << 32) / z2);
        int[] val = persp
            ? new int[] {z0, z1, z2, u0 * q0 >> 6, u1 * q1 >> 6, u2 * q2 >> 6,
                         v0 * q0 >> 6, v1 * q1 >> 6, v2 * q2 >> 6, q0, q1, q2}
            : new int[] {z0, z1, z2, u0 << 8, u1 << 8, u2 << 8, v0 << 8, v1 << 8, v2 << 8, 0, 0, 0};
        int[] rowV = new int[4];
        int[] dx = new int[4];
        int[] dy = new int[4];
        for (int k = 0; k < 4; k++) {
            int p = val[3 * k], q = val[3 * k + 1], s = val[3 * k + 2];
            rowV[k] = interp(e0, e1, e2, p, q, s, area);
            dx[k] = interpStep(a0, a1, a2, p, q, s, area);
            dy[k] = interpStep(d0, d1, d2, p, q, s, area);
        }
        int mask = (1 << texBits) - 1;
        int n = 0;
        for (int y = minY; y <= maxY; y++) {
            long ww0 = w0r, ww1 = w1r, ww2 = w2r;
            int zz = rowV[0], uu = rowV[1], vv = rowV[2], qq = rowV[3];
            int row = y * w;
            for (int x = minX; x <= maxX; x++) {
                if ((ww0 | ww1 | ww2) >= 0) {
                    int i = row + x;
                    if (zz < z[i]) {
                        z[i] = zz;
                        int tu;
                        int tv;
                        if (persp) {
                            int qd = qq > 0 ? qq : 1;
                            tu = (int) (((long) uu << 6) / qd);   // обратно в 8.8
                            tv = (int) (((long) vv << 6) / qd);
                        } else {
                            tu = uu >> 8;
                            tv = vv >> 8;
                        }
                        int c = tex[((tv >> 8) & mask) << texBits | ((tu >> 8) & mask)];
                        px[i] = light >= 256 ? c
                            : (((c >> 16 & 0xFF) * light >> 8) << 16) | (((c >> 8 & 0xFF) * light >> 8) << 8)
                              | ((c & 0xFF) * light >> 8);
                        n++;
                    }
                }
                ww0 += a0; ww1 += a1; ww2 += a2;
                zz += dx[0]; uu += dx[1]; vv += dx[2]; qq += dx[3];
            }
            w0r += d0; w1r += d1; w2r += d2;
            rowV[0] += dy[0]; rowV[1] += dy[1]; rowV[2] += dy[2]; rowV[3] += dy[3];
        }
        return n;
    }

    /** Ребро верхнее (горизонтальное, внутренность ниже) или левое - при нашем обходе. */
    private static boolean topLeft(int ax, int ay, int bx, int by) {
        int dy = by - ay;
        int dx = bx - ax;
        return (dy == 0 && dx < 0) || dy > 0;
    }

    private static int interp(long w0, long w1, long w2, int v0, int v1, int v2, long area) {
        return (int) ((w0 * v0 + w1 * v1 + w2 * v2) / area);
    }

    private static int interpStep(long a0, long a1, long a2, int v0, int v1, int v2, long area) {
        return (int) ((a0 * v0 + a1 * v1 + a2 * v2) / area);
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : v > 255 ? 255 : v;
    }
}
