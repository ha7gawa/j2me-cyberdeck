package games.racecore;

import games.Crc;

/**
 * Свой 3D гоночного ядра (без M3G): проекция, обрезка по ближней плоскости, заливка многоугольников
 * в массив кадра (на экран - один drawRGB), картонки-«билборды», дымка по ступеням дали, машина
 * из коробок с плоской заливкой, тенью и фонарями. Сцену (дорогу, предметы, фон) собирает
 * наследник: «Ралли» - спецучасток, будущая городская гонка - улицы.
 *
 * Камера: координаты в «ду» = 1/32 м (чтобы 280 м влезали в умножение на 16.16 без long).
 * Порядок - алгоритм художника, у наследника. Для проверки картинки есть путь с z-буфером
 * (zb != null - только в тестах): эталон, с которым сравнивается порядок художника.
 */
public class Gfx {
    public static final int W = 128, H = 160;
    /** Фокус (пиксели), центр проекции, ближняя плоскость (ду). */
    public static final int F = 92, CX = 64, CY = 60, NEAR = 26;
    public static final int F16 = F * 16;
    /** Наклон камеры вниз: 4.5 градуса. */
    public static final int PITCH = 53687091;

    public final int[] fb = new int[W * H];
    /**
     * Быстрый 32-битный целочисленный Z-буфер с «эпохой кадра» (как в CarLab и «Лучине»):
     * хранит zBase + (iz << 10), чистится только 1 раз в 6 кадров. Работает при zOn == true и zb == null.
     */
    protected final int[] zbuf = new int[W * H];
    private static final int[] ZERO_Z = new int[W];
    private static final int Z_STEP = 1 << 28;
    protected int zBase;
    /** Включить быстрый целочисленный Z-буфер. */
    protected boolean zOn;
    /** Записывать ли глубину в zbuf (false для теней, наклеек, света, пламени). */
    protected boolean zWrite = true;
    /** Смещение глубины (в единицах iz << 10) для наклеек, фонарей и теней. */
    protected int zBias;
    /** Постоянный iz для 2D-картонок (rect/tri/v5/hexa); 0 = по вершинам qz[]. */
    protected int flatIz;
    /** Тег владельца (1..255) в младших 8 битах zbuf для точной привязки окон и букв вывесок; 0 = обычный полигон. */
    protected int zTag;
    /** Писать ли тег в младшие 8 бит zbuf (true в Неонграде, false в Ралли — без масок и округлений). */
    protected boolean zTagged;
    /** Битовая маска записанных 4-пиксельных тайлов на строку (128/4 = 32 бита): пропуск Z-теста + arraycopy. */
    private final int[] zMask = new int[H];
    protected final int sp = Mth.sin(PITCH), cp = Mth.cos(PITCH);
    /** Горизонт (строка экрана): точки на бесконечности. */
    public final int horizon = CY - (F * Mth.sin(PITCH) + (Mth.cos(PITCH) >> 1)) / Mth.cos(PITCH);

    /** Камера (мир, м 16.16) и её курс. */
    public int camX, camY, camZ, camH;
    protected int ch, sh;

    /** Статистика кадра: многоугольники и пиксели. */
    public int polys, pixels;

    // ---- проверка картинки (только тесты; на телефоне zb == null) ----
    /** Глубина пикселя (ду) и что в нём нарисовано: эталон с z-буфером против алгоритма художника. */
    public double[] zb;
    public int[] ib;
    public boolean zTest;
    /** Текущий предмет (класс << 16 | номер), режим глубины: 0 - плоскость, 1 - постоянная, 2 - наклейка. */
    public int curItem, zMode;
    public double zConst, pnx, pny, pnz, pd;
    /** Многоугольники, у которых вершины упёрлись в предел экрана (признак «шипа»). */
    public int spikes;

    /** Доля дымки на ступенях дали (из 256); ступень - 40 м. */
    public static final int[] FOGT = {0, 40, 90, 150, 210};

    /** Палитра с дымкой: цвет k на ступени d - out[k * 5 + d]. */
    public static void fogPalette(int[] base, int n, int fog, int[] out) {
        for (int k = 0; k < n; k++) {
            for (int d = 0; d < 5; d++) {
                out[k * 5 + d] = Mth.mix(base[k], fog, FOGT[d]);
            }
        }
    }

    /** Ступень дымки по глубине (ду): 40 м = 1280 ду. */
    public static int band(int z) {
        int b = z / 1280;
        return b > 4 ? 4 : b < 0 ? 0 : b;
    }

    /** Начать кадр: синус и косинус курса камеры, её положение в целых ду (см. toCam). */
    protected void beginFrame() {
        ch = Mth.cos(camH);
        sh = Mth.sin(camH);
        // положение камеры - в целых ду: раньше каждая точка округлялась от камеры по-своему, и при
        // медленном движении края дрожали на пиксель туда-обратно (мерцание A-B-A)
        cqx = camX >> 11;
        cqy = camY >> 11;
        cqz = camZ >> 11;
        polys = 0;
        pixels = 0;
    }

    // ================= многоугольник =================

    /**
     * Строки последнего залитого многоугольника: границы left/right (x в 1/16 пикселя, 12 бит дроби)
     * для строк [ry0, ry1) - городская гонка рисует окна только внутри своего фасада.
     */
    protected final int[] left = new int[H], right = new int[H];
    private final int[] leftZ = new int[H], rightZ = new int[H];
    private final int[] leftPx = new int[H], rightPx = new int[H];
    protected int ry0, ry1;
    /** Вершины в пространстве камеры (ду) до обрезки и после; экранные (1/16 пикселя) и 1/z. */
    private final int[] vx = new int[12], vy = new int[12], vz = new int[12];
    private final int[] wx = new int[12], wy = new int[12], wz = new int[12];
    private final int[] qx = new int[12], qy = new int[12], qz = new int[12];
    protected int vn;
    /** Рисовать через пиксель (полупрозрачный призрак). */
    protected boolean dither;

    /** Новая эпоха Z-буфера (сброс массива только 1 раз в 6 кадров — ~0.1 мс на Nokia 3109c). */
    protected final void nextZEpoch() {
        zBase += Z_STEP;
        if (zBase < 0 || zBase > 0x60000000) {
            for (int y = 0; y < H; y++) {
                System.arraycopy(ZERO_Z, 0, zbuf, y * W, W);
            }
            zBase = Z_STEP;
        }
        int[] zm = zMask;
        for (int y = 0; y < H; y++) {
            zm[y] = 0;
        }
    }

    /** Обратная глубина iz (1..162000) для z в ду (>= NEAR). */
    protected static int izOf(int z) {
        if (z < NEAR) {
            z = NEAR;
        }
        int iz = (1 << 22) / z;
        return iz > 162000 ? 162000 : iz < 1 ? 1 : iz;
    }

    protected final void v(int x, int y, int z) {
        vx[vn] = x;
        vy[vn] = y;
        vz[vn] = z;
        vn++;
    }

    /**
     * Обрезать многоугольник vx/vy/vz по z >= NEAR, спроецировать и залить цветом c.
     * Точка на плоскости обрезки считается всегда от внутренней вершины к внешней: у соседних
     * многоугольников общее ребро обрезается в ту же точку (иначе между ними щель в пиксель).
     * Вершина у ближней плоскости сбоку проецируется далеко за экран - растеризатор это выдерживает
     * (боковая обрезка дала бы Т-стыки и щели с соседями).
     */
    protected final void poly(int c) {
        int n = vn;
        vn = 0;
        ry1 = 0;
        boolean all = true, none = true;
        for (int i = 0; i < n; i++) {
            if (vz[i] < NEAR) {
                all = false;
            } else {
                none = false;
            }
        }
        if (none) {
            return;
        }
        int[] px = vx, py = vy, pz = vz;
        if (!all) {
            n = clip(vx, vy, vz, wx, wy, wz, n);
            px = wx;
            py = wy;
            pz = wz;
        }
        boolean useZ = zOn && zb == null;
        for (int i = 0; i < n; i++) {
            int z = pz[i];
            int sx = (CX << 4) + px[i] * F16 / z;
            int sy = (CY << 4) - py[i] * F16 / z;
            qx[i] = sx < -2000000 ? -2000000 : sx > 2000000 ? 2000000 : sx;
            qy[i] = sy < -2000000 ? -2000000 : sy > 2000000 ? 2000000 : sy;
            if (useZ) {
                int iz = (1 << 22) / z;
                qz[i] = iz > 162000 ? 162000 : iz < 1 ? 1 : iz;
            }
            if (zb != null && (qx[i] != sx || qy[i] != sy)) {
                spikes++;
            }
        }
        if (zb != null) {
            plane(px, py, pz, n);
        }
        flatIz = 0;
        raster(n, c);
    }

    /** Сазерленд - Ходжмен по плоскости z = NEAR (чистый 32-битный int без long). */
    private static int clip(int[] ax, int[] ay, int[] az, int[] bx, int[] by, int[] bz, int n) {
        int m = 0;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int da = az[j] - NEAR, db = az[i] - NEAR;
            boolean ina = da >= 0, inb = db >= 0;
            if (ina != inb) {
                // от внутренней вершины к внешней - одна и та же точка для общего ребра соседей
                int s = ina ? j : i, o = ina ? i : j;
                int ds = ina ? da : db, dd = ds - (ina ? db : da);
                int f = (ds << 12) / dd;
                bx[m] = ax[s] + (((ax[o] - ax[s]) * f) >> 12);
                by[m] = ay[s] + (((ay[o] - ay[s]) * f) >> 12);
                bz[m] = NEAR;
                m++;
            }
            if (inb) {
                bx[m] = ax[i];
                by[m] = ay[i];
                bz[m] = az[i];
                m++;
            }
        }
        return m;
    }

    /** Залить выпуклый многоугольник qx/qy (1/16 пикселя): пиксели, чей центр внутри. */
    protected final void raster(int n, int c) {
        ry1 = 0;
        if (n < 3) {
            return;
        }
        int minY = qy[0], maxY = qy[0];
        for (int i = 1; i < n; i++) {
            int y = qy[i];
            if (y < minY) {
                minY = y;
            }
            if (y > maxY) {
                maxY = y;
            }
        }
        int y0 = (minY + 7) >> 4;
        int y1 = (maxY + 7) >> 4;
        if (y0 < 0) {
            y0 = 0;
        }
        if (y1 > H) {
            y1 = H;
        }
        if (y0 >= y1) {
            return;
        }
        boolean useZ = zOn && zb == null;
        boolean interpZ = useZ && flatIz == 0;
        int[] l = left, r = right, lfz = leftZ, rtz = rightZ, lpx = leftPx, rpx = rightPx;
        for (int y = y0; y < y1; y++) {
            l[y] = Integer.MAX_VALUE;
            r[y] = Integer.MIN_VALUE;
        }
        ry0 = y0;
        ry1 = y1;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int xa = qx[j], ya = qy[j], xb = qx[i], yb = qy[i];
            int za = interpZ ? qz[j] : 0, zbv = interpZ ? qz[i] : 0;
            if (ya == yb) {
                continue;
            }
            if (ya > yb) {
                int tt = xa;
                xa = xb;
                xb = tt;
                tt = ya;
                ya = yb;
                yb = tt;
                tt = za;
                za = zbv;
                zbv = tt;
            }
            int ea = (ya + 7) >> 4, eb = (yb + 7) >> 4;
            if (ea < y0) {
                ea = y0;
            }
            if (eb > y1) {
                eb = y1;
            }
            if (ea >= eb) {
                continue;
            }
            int dxe = xb - xa;
            int dy = yb - ya;
            int offY = ea * 16 + 8 - ya;
            if (interpZ) {
                int slZ = ((zbv - za) << 10) / dy;
                int cz = (za << 10) + offY * slZ;
                int stZ = (eb - ea > 1) ? (slZ << 4) : 0;
                if (xa < 500000 && xa > -500000 && xb < 500000 && xb > -500000 && dxe < 500000 && dxe > -500000) {
                    int slope = (dxe << 12) / dy;
                    int x = (xa << 12) + offY * slope;
                    int step = slope << 4;
                    for (int y = ea; y < eb; y++) {
                        int px = (x + ((8 << 12) - 1)) >> 16;
                        if (x < l[y] || (x == l[y] && cz > lfz[y])) {
                            l[y] = x;
                            lfz[y] = cz;
                            lpx[y] = px;
                        }
                        if (x > r[y] || (x == r[y] && cz > rtz[y])) {
                            r[y] = x;
                            rtz[y] = cz;
                            rpx[y] = px;
                        }
                        x += step;
                        cz += stZ;
                    }
                } else {
                    int slope = (dxe << 8) / dy;
                    int x = (xa << 8) + offY * slope;
                    int step = slope << 4;
                    for (int y = ea; y < eb; y++) {
                        // Необрезанная координата в целых пикселях для абсолютно точной интерполяции dz!
                        int px = (x + ((8 << 8) - 1)) >> 12;
                        int v12 = (x < -(1 << 26) ? -(1 << 26) : x > 1 << 26 ? 1 << 26 : x) << 4;
                        if (v12 < l[y] || (v12 == l[y] && px < lpx[y])) {
                            l[y] = v12;
                            lfz[y] = cz;
                            lpx[y] = px;
                        }
                        if (v12 > r[y] || (v12 == r[y] && px > rpx[y])) {
                            r[y] = v12;
                            rtz[y] = cz;
                            rpx[y] = px;
                        }
                        x += step;
                        cz += stZ;
                    }
                }
            } else if (xa < 500000 && xa > -500000 && xb < 500000 && xb > -500000 && dxe < 500000 && dxe > -500000) {
                // обычное ребро: x в 1/16 пикселя с 12 битами дроби
                int slope = (dxe << 12) / dy;
                int x = (xa << 12) + offY * slope;
                int step = slope << 4;
                for (int y = ea; y < eb; y++) {
                    if (x < l[y]) {
                        l[y] = x;
                    }
                    if (x > r[y]) {
                        r[y] = x;
                    }
                    x += step;
                }
            } else {
                // ребро далеко за экраном (вершина у ближней плоскости сбоку): 8 бит дроби, чтобы не
                // переполнить int, в строку - с ограничением (за экраном точность не нужна).
                int slope = (dxe << 8) / dy;
                int x = (xa << 8) + offY * slope;
                int step = slope << 4;
                for (int y = ea; y < eb; y++) {
                    int v12 = (x < -(1 << 26) ? -(1 << 26) : x > 1 << 26 ? 1 << 26 : x) << 4;
                    if (v12 < l[y]) {
                        l[y] = v12;
                    }
                    if (v12 > r[y]) {
                        r[y] = v12;
                    }
                    x += step;
                }
            }
        }
        polys++;
        int half = 8 << 12, one = (16 << 12) - 1;
        if (zb != null) {
            rasterZ(y0, y1, c);
            return;
        }
        if (useZ) {
            rasterZInt(y0, y1, c, interpZ);
            return;
        }
        int[] f = fb;
        int cnt = 0;
        if (add) {
            // свет (городская гонка): сложить с тем, что уже нарисовано, с насыщением по каналам
            int ch2 = (c & 0xFEFEFE) >> 1;
            for (int y = y0; y < y1; y++) {
                int lx = l[y], rx = r[y];
                if (lx > rx) {
                    continue;
                }
                int a = (lx - half + one) >> 16, b = (rx - half + one) >> 16;
                if (a < 0) {
                    a = 0;
                }
                if (b > W) {
                    b = W;
                }
                int p = y * W + a, e = y * W + b;
                cnt += e - p > 0 ? e - p : 0;
                while (p < e) {
                    int s = ((f[p] & 0xFEFEFE) >> 1) + ch2;
                    f[p++] = ((s & 0x7F7F7F) << 1) | (((s & 0x808080) >> 7) * 0xFF);
                }
            }
            pixels += cnt;
            return;
        }
        // широкие строки - копией из строки цвета (System.arraycopy на телефоне ~20x быстрее цикла)
        boolean wide = !dither && (maxX(n) - minX(n)) > (24 << 4);
        if (wide && rowCol != c) {
            int[] rc = colorRow;
            for (int i = 0; i < W; i++) {
                rc[i] = c;
            }
            rowCol = c;
        }
        for (int y = y0; y < y1; y++) {
            int lx = l[y], rx = r[y];
            if (lx > rx) {
                continue;
            }
            int a = (lx - half + one) >> 16, b = (rx - half + one) >> 16;
            if (a < 0) {
                a = 0;
            }
            if (b > W) {
                b = W;
            }
            int p = y * W + a, e = y * W + b;
            if (p >= e) {
                continue;
            }

            cnt += e - p;
            if (dither) {
                if (((a + y) & 1) != 0) {
                    p++;
                }
                while (p < e) {
                    f[p] = c;
                    p += 2;
                }
            } else if (wide && e - p > 12) {
                System.arraycopy(colorRow, 0, f, p, e - p);
            } else {
                while (p < e) {
                    f[p++] = c;
                }
            }
        }
        pixels += cnt;
    }

    /** Быстрая целочисленная заливка с 32-битным Z-буфером, эпохой и zMask + System.arraycopy (0 long, 0 float). */
    private void rasterZInt(int y0, int y1, int c, boolean interpZ) {
        int half = 8 << 12, one = (16 << 12) - 1;
        int[] l = left, r = right, lfz = leftZ, rtz = rightZ, lpx = leftPx, rpx = rightPx;
        int[] f = fb, zb0 = zbuf, zm = zMask, rc = colorRow;
        int base = zBase + zBias;
        boolean tagged = zTagged;
        int tag = tagged ? (zTag & 0xFF) : 0;
        boolean wz = zWrite, dith = dither, isAdd = add;
        if (!dith && !isAdd && rowCol != c) {
            for (int i = 0; i < W; i++) {
                rc[i] = c;
            }
            rowCol = c;
        }
        int ch2 = (c & 0xFEFEFE) >> 1;
        int cnt = 0;
        if (!interpZ) {
            // Постоянная глубина (картонки-деревья/знаки): dz == 0, arraycopy на чистых участках!
            int z = base + (flatIz << 10);
            if (tagged) {
                z = (z & ~0xFF) | tag;
            }
            for (int y = y0; y < y1; y++) {
                int lx = l[y], rx = r[y];
                if (lx > rx) {
                    continue;
                }
                int a = (lx - half + one) >> 16, b = (rx - half + one) >> 16;
                if (a < 0) a = 0;
                if (b > W) b = W;
                int len = b - a;
                if (len <= 0) continue;
                int row = y * W;
                int p = row + a, e = row + b;
                cnt += len;
                if (!dith && !isAdd && wz) {
                    int b0 = a >> 2, b1 = (b - 1) >> 2;
                    int m = (~0 >>> (31 - (b1 - b0))) << b0;
                    int ym = zm[y];
                    if ((ym & m) == 0) {
                        if (len > 8) {
                            System.arraycopy(rc, 0, f, p, len);
                            zb0[p] = z; zb0[p + 1] = z; zb0[p + 2] = z; zb0[p + 3] = z;
                            for (int k = 4; k < len; k <<= 1) {
                                int cp = len - k;
                                if (cp > k) cp = k;
                                System.arraycopy(zb0, p, zb0, p + k, cp);
                            }
                        } else {
                            while (p < e) {
                                zb0[p] = z;
                                f[p] = c;
                                p++;
                            }
                        }
                    } else {
                        int e2 = e - 1;
                        while (p < e2) {
                            if (z >= zb0[p]) { zb0[p] = z; f[p] = c; }
                            if (z >= zb0[p + 1]) { zb0[p + 1] = z; f[p + 1] = c; }
                            p += 2;
                        }
                        if (p < e && z >= zb0[p]) {
                            zb0[p] = z;
                            f[p] = c;
                        }
                    }
                    zm[y] = ym | m;
                } else {
                    while (p < e) {
                        if ((!dith || (((p - row) + y) & 1) == 0) && z >= zb0[p]) {
                            if (wz) {
                                zb0[p] = z;
                                zm[y] |= 1 << ((p - row) >> 2);
                            }
                            if (isAdd) {
                                int s = ((f[p] & 0xFEFEFE) >> 1) + ch2;
                                f[p] = ((s & 0x7F7F7F) << 1) | (((s & 0x808080) >> 7) * 0xFF);
                            } else {
                                f[p] = c;
                            }
                        }
                        p++;
                    }
                }
            }
            pixels += cnt;
            return;
        }
        // Перспективно-точная 1/z интерполяция вдоль каждой строки (по необрезанным lpx/rpx!)
        for (int y = y0; y < y1; y++) {
            int lx = l[y], rx = r[y];
            if (lx > rx) {
                continue;
            }
            int aRaw = lpx[y], bRaw = rpx[y];
            if (aRaw >= bRaw || bRaw <= 0 || aRaw >= W) {
                continue;
            }
            int zL = lfz[y], zR = rtz[y];
            int span = bRaw - aRaw;
            int dz = span > 1 ? (zR - zL) / span : 0;
            int a = aRaw, z0 = base + zL;
            if (a < 0) {
                z0 += (-a) * dz;
                a = 0;
            }
            int b = bRaw > W ? W : bRaw;
            int len = b - a;
            if (len <= 0) {
                continue;
            }
            int row = y * W;
            int p = row + a, e = row + b;
            cnt += len;
            int dzStep, z;
            if (tagged) {
                dzStep = (dz + 128) & ~0xFF;
                z = ((z0 + (dz - dzStep) * (len >> 1)) & ~0xFF) | tag;
            } else {
                dzStep = dz;
                z = z0;
            }
            if (!dith && !isAdd && wz) {
                int b0 = a >> 2, b1 = (b - 1) >> 2;
                int m = (~0 >>> (31 - (b1 - b0))) << b0;
                int ym = zm[y];
                if ((ym & m) == 0) {
                    // Вся строка не перекрывается: цвет через нативный arraycopy, Z — без чтения и ветвлений!
                    if (len > 8) {
                        System.arraycopy(rc, 0, f, p, len);
                        if (dzStep == 0) {
                            zb0[p] = z; zb0[p + 1] = z; zb0[p + 2] = z; zb0[p + 3] = z;
                            for (int k = 4; k < len; k <<= 1) {
                                int cp = len - k;
                                if (cp > k) cp = k;
                                System.arraycopy(zb0, p, zb0, p + k, cp);
                            }
                        } else {
                            int e4 = e - 3;
                            while (p < e4) {
                                zb0[p] = z; z += dzStep;
                                zb0[p + 1] = z; z += dzStep;
                                zb0[p + 2] = z; z += dzStep;
                                zb0[p + 3] = z; z += dzStep;
                                p += 4;
                            }
                            while (p < e) {
                                zb0[p++] = z;
                                z += dzStep;
                            }
                        }
                    } else if (dzStep == 0) {
                        while (p < e) {
                            zb0[p] = z;
                            f[p] = c;
                            p++;
                        }
                    } else {
                        while (p < e) {
                            zb0[p] = z;
                            f[p] = c;
                            z += dzStep;
                            p++;
                        }
                    }
                    zm[y] = ym | m;
                    continue;
                }
                // Стык соседних полос дороги/домов: проверяем внутреннюю чистую середину [aIn..bIn)
                if (len > 12) {
                    int b0i = (a + 3) >> 2;
                    if (b0i == b0 && (ym & (1 << b0i)) != 0) b0i++;
                    int b1i = (b >> 2) - 1;
                    if (b1i == b1 && (ym & (1 << b1i)) != 0) b1i--;
                    if (b0i <= b1i) {
                        int mIn = (~0 >>> (31 - (b1i - b0i))) << b0i;
                        if ((ym & mIn) == 0) {
                            int pIn = row + (b0i << 2);
                            int eIn = row + ((b1i + 1) << 2);
                            int lenIn = eIn - pIn;
                            while (p < pIn) {
                                if (z >= zb0[p]) { zb0[p] = z; f[p] = c; }
                                z += dzStep;
                                p++;
                            }
                            if (lenIn > 8) {
                                System.arraycopy(rc, 0, f, p, lenIn);
                                if (dzStep == 0) {
                                    zb0[p] = z; zb0[p + 1] = z; zb0[p + 2] = z; zb0[p + 3] = z;
                                    for (int k = 4; k < lenIn; k <<= 1) {
                                        int cp = lenIn - k;
                                        if (cp > k) cp = k;
                                        System.arraycopy(zb0, p, zb0, p + k, cp);
                                    }
                                    p = eIn;
                                } else {
                                    int e4 = eIn - 3;
                                    while (p < e4) {
                                        zb0[p] = z; z += dzStep;
                                        zb0[p + 1] = z; z += dzStep;
                                        zb0[p + 2] = z; z += dzStep;
                                        zb0[p + 3] = z; z += dzStep;
                                        p += 4;
                                    }
                                    while (p < eIn) {
                                        zb0[p++] = z;
                                        z += dzStep;
                                    }
                                }
                            } else {
                                while (p < eIn) {
                                    zb0[p] = z;
                                    f[p] = c;
                                    z += dzStep;
                                    p++;
                                }
                            }
                            while (p < e) {
                                if (z >= zb0[p]) { zb0[p] = z; f[p] = c; }
                                z += dzStep;
                                p++;
                            }
                            zm[y] = ym | m;
                            continue;
                        }
                    }
                }
                // Перекрывающийся участок: развёрнутый x2 Z-тест без попиксельных масок
                if (dzStep == 0) {
                    int e2 = e - 1;
                    while (p < e2) {
                        if (z >= zb0[p]) { zb0[p] = z; f[p] = c; }
                        if (z >= zb0[p + 1]) { zb0[p + 1] = z; f[p + 1] = c; }
                        p += 2;
                    }
                    if (p < e && z >= zb0[p]) {
                        zb0[p] = z;
                        f[p] = c;
                    }
                } else {
                    int e2 = e - 1;
                    while (p < e2) {
                        if (z >= zb0[p]) { zb0[p] = z; f[p] = c; }
                        z += dzStep;
                        if (z >= zb0[p + 1]) { zb0[p + 1] = z; f[p + 1] = c; }
                        z += dzStep;
                        p += 2;
                    }
                    if (p < e && z >= zb0[p]) {
                        zb0[p] = z;
                        f[p] = c;
                    }
                }
                zm[y] = ym | m;
            } else if (!dith && !isAdd) {
                while (p < e) {
                    if (z >= zb0[p]) {
                        f[p] = c;
                    }
                    z += dzStep;
                    p++;
                }
            } else if (isAdd) {
                while (p < e) {
                    if (z >= zb0[p]) {
                        if (wz) {
                            zb0[p] = z;
                            zm[y] |= 1 << ((p - row) >> 2);
                        }
                        int s = ((f[p] & 0xFEFEFE) >> 1) + ch2;
                        f[p] = ((s & 0x7F7F7F) << 1) | (((s & 0x808080) >> 7) * 0xFF);
                    }
                    z += dzStep;
                    p++;
                }
            } else {
                // dither (полупрозрачный призрак)
                if (((a + y) & 1) != 0) {
                    p++;
                    z += dzStep;
                }
                int dz2 = dzStep << 1;
                while (p < e) {
                    if (z >= zb0[p]) {
                        if (wz) {
                            zb0[p] = z;
                            zm[y] |= 1 << ((p - row) >> 2);
                        }
                        f[p] = c;
                    }
                    z += dz2;
                    p += 2;
                }
            }
        }
        pixels += cnt;
    }

    /** Плоскость многоугольника (Ньюэлл) в осях камеры: n . p = d (только для проверки). */
    private void plane(int[] px, int[] py, int[] pz, int n) {
        double nx = 0, ny = 0, nz = 0, cx = 0, cy = 0, cz = 0;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            nx += (double) (py[j] - py[i]) * (pz[j] + pz[i]);
            ny += (double) (pz[j] - pz[i]) * (px[j] + px[i]);
            nz += (double) (px[j] - px[i]) * (py[j] + py[i]);
            cx += px[i];
            cy += py[i];
            cz += pz[i];
        }
        pnx = nx;
        pny = ny;
        pnz = nz;
        pd = (nx * cx + ny * cy + nz * cz) / n;
        zConst = cz / n;
        if (zMode != 2) {
            zMode = 0;
        }
    }

    /** Заливка с глубиной: те же строки left/right, глубина пикселя - по плоскости или постоянная. */
    private void rasterZ(int y0, int y1, int c) {
        int half = 8 << 12, one = (16 << 12) - 1;
        for (int y = y0; y < y1; y++) {
            int lx = left[y], rx = right[y];
            if (lx > rx) {
                continue;
            }
            int a = (lx - half + one) >> 16, b = (rx - half + one) >> 16;
            if (a < 0) {
                a = 0;
            }
            if (b > W) {
                b = W;
            }
            for (int x = a; x < b; x++) {
                if (dither && ((x + y) & 1) != 0) {
                    continue;
                }
                double d;
                if (zMode == 1) {
                    d = zConst;
                } else {
                    double rx2 = (x + 0.5 - CX) / F, ry2 = (CY - (y + 0.5)) / F;
                    double den = pnx * rx2 + pny * ry2 + pnz;
                    d = Math.abs(den) < 1e-9 ? zConst : pd / den;
                    if (d < NEAR * 0.5 || d > 1e6) {
                        d = zConst;
                    }
                }
                int p = y * W + x;
                if (zMode == 2) {
                    // наклейка (тень): поверх дороги всегда, остальное - по глубине; глубину не пишет
                    if (zTest && ib[p] >>> 16 != 1 && d > zb[p] + 0.5 + d * 0.002) {
                        continue;
                    }
                    ib[p] = curItem;
                    fb[p] = add ? addPx(fb[p], c) : c;
                    continue;
                }
                // машина стоит на дороге с точностью до хорды (~10 см): с дорогой сравнивать с допуском 3 ду
                double dd = d;
                if ((ib[p] >>> 16 == 1 || ib[p] >>> 16 == 5) && (curItem >>> 16 == 3 || curItem >>> 16 == 4)) {
                    dd -= 3;
                }
                if (zTest && dd > zb[p] + 0.5 + d * 0.002) {
                    continue;
                }
                zb[p] = d;
                ib[p] = curItem;
                fb[p] = add ? addPx(fb[p], c) : c;
                pixels++;
            }
        }
    }

    /**
     * Сложение света (как в быстром пути raster при add): каналы складываются с насыщением.
     * Быстрый путь делает то же без вызова (вызов на телефоне ~0.5 мкс на пиксель).
     */
    public static int addPx(int a, int c) {
        int s = ((a & 0xFEFEFE) >> 1) + ((c & 0xFEFEFE) >> 1);
        return ((s & 0x7F7F7F) << 1) | (((s & 0x808080) >> 7) * 0xFF);
    }

    /**
     * Многоугольники-свет (городская гонка: пятна фонарей, фары, подсветка днища, отражения):
     * цвет прибавляется к нарисованному. У «Ралли» всегда false.
     */
    protected boolean add;
    /** Цвет тени машины (ночью - почти чёрная); -1 - по покрытию, как у «Ралли». */
    public int shadowFix = -1;
    /**
     * Упрощение дальних машин (городская гонка): дальше lodZ (ду) колёса и наклейки не рисуются -
     * там они в пиксель-два. 0 - всегда полностью (у «Ралли»).
     */
    public int lodZ;

    /** Строка одного цвета для копирования и какой это цвет. */
    private final int[] colorRow = new int[W];
    private int rowCol = -1;

    private int minX(int n) {
        int m = qx[0];
        for (int i = 1; i < n; i++) {
            if (qx[i] < m) {
                m = qx[i];
            }
        }
        return m;
    }

    private int maxX(int n) {
        int m = qx[0];
        for (int i = 1; i < n; i++) {
            if (qx[i] > m) {
                m = qx[i];
            }
        }
        return m;
    }

    /** Точка мира (м 16.16) в пространство камеры: результат в tx, ty, tz (ду). */
    protected int tx, ty, tz;
    protected int cqx, cqy, cqz;

    protected final void toCam(int x, int y, int z) {
        // камера снята в целые ду (см. render): у всех точек одна и та же ошибка округления
        int dx = (x >> 11) - cqx, dy = (y >> 11) - cqy, dz = (z >> 11) - cqz;
        if (dx > 9000 || dx < -9000 || dz > 9000 || dz < -9000) {
            tx = 0;
            ty = 0;
            tz = -1;     // дальше 280 м - не рисуем (и не переполняем умножения)
            return;
        }
        int xr = (dx * ch - dz * sh) >> 16;
        int fw = (dx * sh + dz * ch) >> 16;
        tx = xr;
        ty = (dy * cp + fw * sp) >> 16;
        tz = (fw * cp - dy * sp) >> 16;
    }

    /**
     * Точка машины в камеру: разность с камерой - точно, с округлением. Машина движется вместе с
     * камерой, и снятые в ду отдельно машина и камера давали дрожь кузова на ду (полпикселя) вверх-вниз.
     */
    protected final void toCamCar(int x, int y, int z) {
        int dx = (x - camX + 1024) >> 11, dy = (y - camY + 1024) >> 11, dz = (z - camZ + 1024) >> 11;
        if (dx > 9000 || dx < -9000 || dz > 9000 || dz < -9000) {
            tx = 0;
            ty = 0;
            tz = -1;
            return;
        }
        tx = (dx * ch - dz * sh) >> 16;
        int fw = (dx * sh + dz * ch) >> 16;
        ty = (dy * cp + fw * sp) >> 16;
        tz = (fw * cp - dy * sp) >> 16;
    }

    protected static int max4(int a, int b, int c, int d) {
        int m = a > b ? a : b;
        if (c > m) {
            m = c;
        }
        return d > m ? d : m;
    }

    /**
     * Глубина кузова (ду) на вертикали экрана, где x / z = x0 / z: пересечь луч от камеры с
     * прямоугольником следа машины (центр cx, cz; камеры к его углам). Не пересёк - глубина центра.
     */
    protected int carZAt(int x0, int cx, int cz, int dz) {
        int best = Integer.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            int ax = cx + crnX[k], az = cz + crnZ[k], bx2 = cx + crnX[(k + 1) & 3], bz2 = cz + crnZ[(k + 1) & 3];
            // луч x = x0 * z / zo: точка ребра, где x / z = x0 / zo (zo - глубина предмета: берём через долю)
            long fa = (long) ax * objZt - (long) x0 * az, fb = (long) bx2 * objZt - (long) x0 * bz2;
            if ((fa <= 0 && fb >= 0) || (fa >= 0 && fb <= 0)) {
                if (fa == fb) {
                    continue;
                }
                int z = az + (int) ((bz2 - az) * fa / (fa - fb));
                if (z < best) {
                    best = z;
                }
            }
        }
        return best == Integer.MAX_VALUE ? cz : best;
    }

    /** Углы следа машины относительно центра (ду, камера) и глубина предмета для carZAt. */
    protected final int[] crnX = new int[4], crnZ = new int[4];
    protected int objZt, lastCx;

    /** Глубина (ду) ближней к камере точки кузова: центр минус проекции полудлины и полуширины. */
    protected int nearZ(Vehicle c) {
        toCamCar(c.x, c.y, c.z);
        lastCz = tz;
        lastCx = tx;
        int rel = c.hd - camH;
        int s0 = Mth.sin(rel), c0 = Mth.cos(rel);
        int fxh = s0 * c.sp.hl >> 16, fzh = (c0 * c.sp.hl >> 16) * cp >> 16;
        int rxh = c0 * c.sp.hw >> 16, rzh = -(s0 * c.sp.hw >> 16) * cp >> 16;
        crnX[0] = fxh + rxh;
        crnZ[0] = fzh + rzh;
        crnX[1] = fxh - rxh;
        crnZ[1] = fzh - rzh;
        crnX[2] = -fxh - rxh;
        crnZ[2] = -fzh - rzh;
        crnX[3] = -fxh + rxh;
        crnZ[3] = -fzh + rzh;
        int fs = Mth.abs(s0), fc = Mth.abs(c0);
        return tz - ((fc * c.sp.hl + fs * c.sp.hw) >> 16) * cp / Mth.ONE;
    }

    protected int lastCz;



    /** Экранная точка основания предмета (1/16 пикс) и масштаб: 1/16 м -> 1/16 пикс * 2^16. */
    protected int bx, by, sc;

    protected final void rect(int x0, int y0, int x1, int y1, int c) {
        int s = sc;
        int a = bx + (x0 * s >> 16), b = bx + (x1 * s >> 16);
        int c0 = by - (y0 * s >> 16), c1 = by - (y1 * s >> 16);
        if (b - a < 16) {
            b = a + 16;   // тонкий столб - хотя бы пиксель
        }
        qx[0] = a;
        qy[0] = c1;
        qx[1] = b;
        qy[1] = c1;
        qx[2] = b;
        qy[2] = c0;
        qx[3] = a;
        qy[3] = c0;
        raster(4, c);
    }

    protected final void tri(int x0, int y0, int x1, int y1, int x2, int y2, int c) {
        int s = sc;
        qx[0] = bx + (x0 * s >> 16);
        qy[0] = by - (y0 * s >> 16);
        qx[1] = bx + (x1 * s >> 16);
        qy[1] = by - (y1 * s >> 16);
        qx[2] = bx + (x2 * s >> 16);
        qy[2] = by - (y2 * s >> 16);
        raster(3, c);
    }

    protected final void v5(int x0, int y0, int x1, int y1, int x2, int y2, int x3, int y3, int x4, int y4, int c) {
        int s = sc;
        qx[0] = bx + (x0 * s >> 16);
        qy[0] = by - (y0 * s >> 16);
        qx[1] = bx + (x1 * s >> 16);
        qy[1] = by - (y1 * s >> 16);
        qx[2] = bx + (x2 * s >> 16);
        qy[2] = by - (y2 * s >> 16);
        qx[3] = bx + (x3 * s >> 16);
        qy[3] = by - (y3 * s >> 16);
        qx[4] = bx + (x4 * s >> 16);
        qy[4] = by - (y4 * s >> 16);
        raster(5, c);
    }

    /** Вершины шестиугольника: по x в половинах полуширины, по y в полувысотах (без new в кадре). */
    protected static final int[] HX = {-2, -1, 1, 2, 1, -1}, HY = {0, 1, 1, 0, -1, -1};

    /** Шестиугольник (крона): центр (x, y), полуширина rw, полувысота rh. */
    protected final void hexa(int x, int y, int rw, int rh, int c) {
        int s = sc;
        int hw = rw >> 1;
        for (int k = 0; k < 6; k++) {
            int d = HX[k];
            int dx = d == 2 ? rw : d == -2 ? -rw : d == 1 ? hw : -hw;
            qx[k] = bx + ((x + dx) * s >> 16);
            qy[k] = by - ((y + HY[k] * rh) * s >> 16);
        }
        raster(6, c);
    }

    // ================= машина =================

    /** Цвета призрака: кузов, стёкла, отделка, колёса - светло-голубой, рисуется через пиксель. */
    public static final int[] GHOST_COL = {0x9CD8FF, 0x5A88B0, 0xFFFFFF, 0x6A8AA0};
    /** Свет: откуда солнце (горизонтальная составляющая, 16.16) - слева сзади сверху. */
    private static final int SUN_X = -30000, SUN_Z = -40000;

    private final int[] mx = new int[8], my = new int[8], mz = new int[8];
    private int shadowSurf = -1, shadowCol;
    /** Порядок коробок машины на этот кадр. */
    private final int[] order = new int[8];

    /**
     * Машина c (призрак - через пиксель и своим цветом): тень на земле, коробки модели по порядку
     * разделяющих плоскостей, освещение граней по курсу, качание кузова, наклон по уклону дороги,
     * фонари. Модель, кабина, цвета и фонари - из паспорта машины.
     */
    public void drawCar(Vehicle c, boolean ghost) {
        CarSpec spec = c.sp;
        int[][] model = spec.model;
        int rel = c.hd - camH;
        int fs = Mth.sin(rel), fc = Mth.cos(rel);
        // оси машины в камере (на 1 ду модели, 16.16): вперёд, вправо, вверх (без наклона - качание отдельно)
        int fX = fs, fY = Mth.mul(fc, sp), fZ = Mth.mul(fc, cp);
        int rX = fc, rY = Mth.mul(-fs, sp), rZ = Mth.mul(-fs, cp);
        int uY = cp, uZ = -sp;
        toCamCar(c.x, c.y, c.z);
        int ox = tx, oy = ty, oz = tz;
        int pit = c.pitch, rol = c.roll;
        int sink = c.sink >> 11;    // м 16.16 -> ду
        // машина стоит по уклону дороги: тангаж и крен от уклона хорды (поперёк машины на подъёме
        // плоская модель врезалась бы в дорогу одним боком)
        Road trk = c.road;
        int ix = c.idx;
        int sl0 = trk.slope[ix];
        int hs0 = Mth.sin(c.hd), hc0 = Mth.cos(c.hd);
        int tp = Mth.mul(sl0, Mth.mul(hs0, trk.hs[ix]) + Mth.mul(hc0, trk.hc[ix]));
        int tr = Mth.mul(sl0, Mth.mul(hc0, trk.hs[ix]) - Mth.mul(hs0, trk.hc[ix]));
        dither = ghost;
        int[] col = ghost ? GHOST_COL : spec.colors;
        // тень на земле (не у призрака)
        if (!ghost) {
            toCamCar(c.x, c.ground, c.z);
            int gx = tx, gy = ty, gz = tz;
            // в полёте тень меньше (выше машина - меньше пятно), на земле - чуть больше кузова
            int hgt = Mth.clamp((c.y - c.ground) >> 10, 0, 200);   // 1/64 м
            int sw = 31 - hgt * 12 / 200, sl = 70 - hgt * 30 / 200;
            for (int k = 0; k < 4; k++) {
                int lx = k == 1 || k == 2 ? sw : -sw, lz = k < 2 ? sl : -sl;
                int ly = (lz * tp + lx * tr >> 16);     // по уклону дороги
                v(gx + (fX * lz + rX * lx >> 16), gy + (fY * lz + rY * lx + uY * ly >> 16),
                    gz + (fZ * lz + rZ * lx + uZ * ly >> 16));
            }
            dither = c.air;     // в полёте тень через пиксель - видно, что это пятно на земле
            int keep = curItem;
            curItem = 5 << 16;
            zMode = 2;
            if (c.surf != shadowSurf) {
                shadowSurf = c.surf;
                int sc = Surf.COL_A[shadowSurf];
                shadowCol = Mth.shade(sc, sc > 0xC00000 ? 190 : 120);   // по покрытию под машиной
            }
            boolean oldWz = zWrite;
            int oldBias = zBias;
            zWrite = false;
            zBias = 28 << 16;
            poly(shadowFix >= 0 ? shadowFix : shadowCol);
            zWrite = oldWz;
            zBias = oldBias;
            zMode = 0;
            curItem = keep;
            dither = false;
        }
        // освещённость граней: нормаль в мире по курсу машины
        int hs = Mth.sin(c.hd), hc = Mth.cos(c.hd);
        boolean fastZ = zOn && zb == null;
        if (!fastZ) {
            // камера в осях машины (ду): сортировка коробок нужна только без Z-буфера
            int clx = -(int) (((long) ox * rX + (long) oy * rY + (long) oz * rZ) >> 16);
            int cly = -(int) (((long) oy * uY + (long) oz * uZ) >> 16);
            int clz = -(int) (((long) ox * fX + (long) oy * fY + (long) oz * fZ) >> 16);
            sortBoxes(model, clx, cly, clz);
        }
        boolean extra = spec.decal != null || spec.head != null;
        if (extra) {
            // наклейки и фары (городская гонка): те же преобразования, что у вершин коробок
            kOx = ox;
            kOy = oy;
            kOz = oz;
            kRX = rX;
            kRY = rY;
            kRZ = rZ;
            kUY = uY;
            kUZ = uZ;
            kFX = fX;
            kFY = fY;
            kFZ = fZ;
            kTp = tp;
            kTr = tr;
            kPit = pit;
            kRol = rol;
            kSink = sink;
        }
        boolean far = lodZ > 0 && oz > lodZ;
        for (int bi = 0; bi < model.length; bi++) {
            int b = fastZ ? bi : order[bi];
            int[] bx0 = model[b];
            if (far && bx0[6] == 3) {
                continue;
            }
            curItem = (ghost ? 4 : 3) << 16 | b;
            boolean body = bx0[6] != 3;        // всё, кроме колёс, качается с кузовом
            boolean cab = b == spec.cab;
            for (int k = 0; k < 8; k++) {
                int lx = (k == 0 || k == 3 || k == 4 || k == 7) ? bx0[0] : bx0[1];
                int ly = k < 4 ? bx0[2] : bx0[3];
                int lz = (k == 0 || k == 1 || k == 4 || k == 5) ? bx0[4] : bx0[5];
                if (cab && k >= 4) {
                    lx += lx < 0 ? spec.cabIn : -spec.cabIn;
                    lz += lz < 0 ? spec.cabBack : -spec.cabFront;
                }
                ly += (lz * tp >> 16) + (lx * tr >> 16);
                if (body) {
                    // качание кузова: тангаж (нос вниз при торможении) и крен; осадка после посадки
                    ly += (lz * pit >> 16) + (lx * rol >> 16) + sink;
                }
                mx[k] = ox + (rX * lx + fX * lz >> 16);
                my[k] = oy + (rY * lx + uY * ly + fY * lz >> 16);
                mz[k] = oz + (rZ * lx + uZ * ly + fZ * lz >> 16);
            }
            int base = col[bx0[6]];
            // грани: верх, зад, перед, левая, правая (дно не видно)
            face(4, 7, 6, 5, light(base, 0, 0, 1, hs, hc));
            face(0, 4, 5, 1, light(base, 0, -1, 0, hs, hc));
            face(2, 6, 7, 3, light(base, 0, 1, 0, hs, hc));
            face(3, 7, 4, 0, light(base, -1, 0, 0, hs, hc));
            face(1, 5, 6, 2, light(base, 1, 0, 0, hs, hc));
            if (extra && !ghost && spec.decal != null && !far) {
                boolean oldWz = zWrite;
                int oldBias = zBias;
                zWrite = false;
                zBias = 2 << 16;
                decals(spec, b, body, hs, hc);
                zWrite = oldWz;
                zBias = oldBias;
            }
        }
        if (extra && !ghost && spec.head != null) {
            boolean oldWz = zWrite;
            int oldBias = zBias;
            zWrite = false;
            zBias = 2 << 16;
            int[] hl = spec.head;
            curItem = 3 << 16 | 14;
            for (int side = -1; side <= 1; side += 2) {
                int x0 = side < 0 ? -hl[2] : hl[1], x1 = side < 0 ? -hl[1] : hl[2];
                // порядок как у передней грани (2, 6, 7, 3): право-низ, право-верх, лево-верх, лево-низ
                kpt(0, x1, hl[3], hl[0], true);
                kpt(1, x1, hl[4], hl[0], true);
                kpt(2, x0, hl[4], hl[0], true);
                kpt(3, x0, hl[3], hl[0], true);
                face(0, 1, 2, 3, 0xFFF6D8);
            }
            zWrite = oldWz;
            zBias = oldBias;
        }
        if (!ghost) {
            boolean oldWz = zWrite;
            int oldBias = zBias;
            zWrite = false;
            zBias = 2 << 16;
            // фонари на заднем бампере - последними: если задняя грань видна, её ничто в модели не закрывает
            curItem = 3 << 16 | 15;
            lamp(spec.lamp, -1, ox, oy, oz, rX, rY, rZ, uY, uZ, fX, fY, fZ, pit + tp, rol + tr, sink);
            lamp(spec.lamp, 1, ox, oy, oz, rX, rY, rZ, uY, uZ, fX, fY, fZ, pit + tp, rol + tr, sink);
            zWrite = oldWz;
            zBias = oldBias;
        }
        dither = false;
    }

    /** Преобразование машины для наклеек и фар (запоминается в drawCar, только если они есть). */
    private int kOx, kOy, kOz, kRX, kRY, kRZ, kUY, kUZ, kFX, kFY, kFZ, kTp, kTr, kPit, kRol, kSink;

    /** Точка модели (ду) -> mx/my/mz[k] в камере: как вершина коробки кузова (body - качается с ним). */
    private void kpt(int k, int lx, int ly, int lz, boolean body) {
        ly += (lz * kTp >> 16) + (lx * kTr >> 16);
        if (body) {
            ly += (lz * kPit >> 16) + (lx * kRol >> 16) + kSink;
        }
        mx[k] = kOx + (kRX * lx + kFX * lz >> 16);
        my[k] = kOy + (kRY * lx + kUY * ly + kFY * lz >> 16);
        mz[k] = kOz + (kRZ * lx + kUZ * ly + kFZ * lz >> 16);
    }

    /**
     * Наклейки коробки b: многоугольники на её верхней грани или боках, сразу поверх грани. Видимость -
     * по самой грани (вершины коробки ещё в mx/my/mz[0..7]): невидима грань - не видна и наклейка.
     */
    private void decals(CarSpec spec, int b, boolean body, int hs, int hc) {
        int[][] dl = spec.decal;
        int[] bx0 = spec.model[b];
        boolean vTop = vis(4, 7, 6), vL = vis(3, 7, 4), vR = vis(1, 5, 6);
        for (int k = 0; k < dl.length; k++) {
            int[] d = dl[k];
            if (d[0] != b) {
                continue;
            }
            int pl = d[1];
            if ((pl == 0 && !vTop) || (pl == 1 && !vL) || (pl == 2 && !vR)) {
                continue;
            }
            int col = d[2] == -1 ? spec.decalCol : d[2];
            col = pl == 0 ? light(col, 0, 0, 1, hs, hc) : light(col, pl == 1 ? -1 : 1, 0, 0, hs, hc);
            int n = d[3];
            for (int i = 0; i < n; i++) {
                int p = d[4 + i * 2], q = d[5 + i * 2];
                // верх: (x, z) на высоте верха; бока: (z, y) на левой/правой стенке
                int lx = pl == 0 ? p : pl == 1 ? bx0[0] : bx0[1];
                int ly = pl == 0 ? bx0[3] : q;
                int lz = pl == 0 ? q : p;
                kpt(7, lx, ly, lz, body);
                v(mx[7], my[7], mz[7]);
            }
            poly(col);
        }
    }

    /** Видна ли грань по знаку площади (чистый 32-битный int без long). */
    private boolean vis(int a, int b, int c) {
        int ax = (mx[a] * F16 / Math.max(mz[a], NEAR)) >> 2, ay = (my[a] * F16 / Math.max(mz[a], NEAR)) >> 2;
        int bx1 = (mx[b] * F16 / Math.max(mz[b], NEAR)) >> 2, by1 = (my[b] * F16 / Math.max(mz[b], NEAR)) >> 2;
        int cx1 = (mx[c] * F16 / Math.max(mz[c], NEAR)) >> 2, cy1 = (my[c] * F16 / Math.max(mz[c], NEAR)) >> 2;
        return (bx1 - ax) * (cy1 - ay) - (by1 - ay) * (cx1 - ax) < 0;
    }

    /** Порядок коробок m в order: дальние от камеры (cx, cy, cz - в осях модели) раньше. */
    private void sortBoxes(int[][] m, int cx, int cy, int cz) {
        int n = m.length;
        boolean[] bf = bef;
        // попарно один раз (до 42 вызовов), дальше - выбор по таблице
        for (int i = 0; i < n; i++) {
            order[i] = i;
            for (int j = 0; j < n; j++) {
                bf[i * 8 + j] = i != j && before(m[i], m[j], cx, cy, cz);
            }
        }
        // выбором: первой - коробка, которую не должна опережать ни одна из оставшихся
        for (int i = 0; i < n; i++) {
            int pick = i;
            for (int k = i; k < n; k++) {
                boolean free = true;
                int ok = order[k];
                for (int j = i; j < n && free; j++) {
                    if (bf[order[j] * 8 + ok]) {
                        free = false;
                    }
                }
                if (free) {
                    pick = k;
                    break;
                }
            }
            int t2 = order[i];
            order[i] = order[pick];
            order[pick] = t2;
        }
    }

    /** Таблица «a раньше b» для коробок машины (до 8). */
    private final boolean[] bef = new boolean[64];

    /**
     * Коробку a рисовать раньше b: b может закрыть a, то есть по каждой оси, где коробки разделены,
     * камера по сторону b. Если хоть по одной разделяющей оси камера со стороны a - b не может
     * закрыть a (ограничения нет): иначе диагональные пары (переднее правое и заднее левое колесо)
     * давали цикл, и порядок ломался.
     */
    private static boolean before(int[] a, int[] b, int cx, int cy, int cz) {
        boolean sep = false;
        for (int ax = 0; ax < 3; ax++) {
            int lo = ax * 2, hi = lo + 1;
            int c = ax == 0 ? cx : ax == 1 ? cy : cz;
            if (a[hi] <= b[lo]) {
                sep = true;
                if (c < b[lo]) {
                    return false;
                }
            } else if (b[hi] <= a[lo]) {
                sep = true;
                if (c > b[hi]) {
                    return false;
                }
            }
        }
        return sep;
    }

    /** Свет грани: нормаль модели (nx вправо, nz вперёд, верх - top) -> яркость 150..290 (чистый int). */
    private static int light(int c, int nx, int nz, int top, int hs, int hc) {
        if (top != 0) {
            return Mth.shade(c, 280);
        }
        // нормаль в мире: вправо (hc, -hs), вперёд (hs, hc)
        int wx = nx * hc + nz * hs, wz = -nx * hs + nz * hc;
        int d = (((wx >> 4) * (SUN_X >> 4)) >> 8) + (((wz >> 4) * (SUN_Z >> 4)) >> 8);
        return Mth.shade(c, 200 + (d >> 10));
    }

    private void face(int a, int b, int c, int d, int col) {
        // видимость по знаку площади на экране (чистый 32-битный int без long)
        int ax = (mx[a] * F16 / Math.max(mz[a], NEAR)) >> 2, ay = (my[a] * F16 / Math.max(mz[a], NEAR)) >> 2;
        int bx1 = (mx[b] * F16 / Math.max(mz[b], NEAR)) >> 2, by1 = (my[b] * F16 / Math.max(mz[b], NEAR)) >> 2;
        int cx1 = (mx[c] * F16 / Math.max(mz[c], NEAR)) >> 2, cy1 = (my[c] * F16 / Math.max(mz[c], NEAR)) >> 2;
        if ((bx1 - ax) * (cy1 - ay) - (by1 - ay) * (cx1 - ax) >= 0) {
            return;
        }
        v(mx[a], my[a], mz[a]);
        v(mx[b], my[b], mz[b]);
        v(mx[c], my[c], mz[c]);
        v(mx[d], my[d], mz[d]);
        poly(col);
    }

    /** Фонарь на задней грани: lp = {z, x0, x1, y0, y1} правого фонаря; side -1 - левый (зеркально). */
    private void lamp(int[] lp, int side, int ox, int oy, int oz, int rX, int rY, int rZ, int uY, int uZ, int fX,
            int fY, int fZ, int pit, int rol, int sink) {
        int z = lp[0];
        int x0 = side < 0 ? -lp[2] : lp[1], x1 = side < 0 ? -lp[1] : lp[2];
        // порядок как у задней грани: низ-лево, верх-лево, верх-право, низ-право
        for (int k = 0; k < 4; k++) {
            int lx = k < 2 ? x0 : x1;
            int ly = (k == 1 || k == 2 ? lp[4] : lp[3]) + (z * pit >> 16) + (lx * rol >> 16) + sink;
            mx[k] = ox + (rX * lx + fX * z >> 16);
            my[k] = oy + (rY * lx + uY * ly + fY * z >> 16);
            mz[k] = oz + (rZ * lx + uZ * ly + fZ * z >> 16);
        }
        face(0, 1, 2, 3, 0xFF2A1E);
    }

    // ================= прочее =================

    /** Сортировка по убыванию (Шелл, на месте, без new). */
    public static void sortDesc(int[] a, int n) {
        for (int gap = n / 2; gap > 0; gap = gap == 2 ? 1 : gap * 5 / 11) {
            for (int i = gap; i < n; i++) {
                int v = a[i];
                int j = i;
                while (j >= gap && a[j - gap] < v) {
                    a[j] = a[j - gap];
                    j -= gap;
                }
                a[j] = v;
            }
        }
    }

    /** Сортировка по возрастанию (ближние первыми — для early-Z, без new). */
    public static void sortAsc(int[] a, int n) {
        for (int gap = n / 2; gap > 0; gap = gap == 2 ? 1 : gap * 5 / 11) {
            for (int i = gap; i < n; i++) {
                int v = a[i];
                int j = i;
                while (j >= gap && a[j - gap] > v) {
                    a[j] = a[j - gap];
                    j -= gap;
                }
                a[j] = v;
            }
        }
    }

    /**
     * Самопроверка целочисленного Z-буфера с эпохой и отсечения zNear (без long):
     *   1) перекрытие дальний->ближний и ближний->дальний;
     *   2) 8 смен эпох через автосброс zBase > 0x60000000;
     *   3) отсечение длинного полигона за ближней плоскостью без переполнения.
     */
    public static boolean selfCheckZ() {
        Gfx g = new Gfx();
        g.zOn = true;
        g.zWrite = true;
        g.zBias = 0;
        // 1) дальний -> ближний
        g.nextZEpoch();
        for (int i = 0; i < g.fb.length; i++) g.fb[i] = 0;
        g.testQuad(20, 20, 60, 60, 400, 0x112233);
        g.testQuad(30, 30, 50, 50, 100, 0xEE4411);
        if (g.fb[40 * W + 40] != 0xEE4411 || g.fb[22 * W + 22] != 0x112233) {
            return false;
        }
        // 2) ближний -> дальний (обратный порядок)
        g.nextZEpoch();
        for (int i = 0; i < g.fb.length; i++) g.fb[i] = 0;
        g.testQuad(30, 30, 50, 50, 100, 0x22DD44);
        g.testQuad(20, 20, 60, 60, 400, 0x990000);
        if (g.fb[40 * W + 40] != 0x22DD44 || g.fb[22 * W + 22] != 0x990000) {
            return false;
        }
        // 3) 8 смен эпох через сброс zBase
        for (int e = 0; e < 8; e++) {
            g.nextZEpoch();
            g.testQuad(30, 30, 50, 50, 80, 0x101010);
        }
        g.nextZEpoch();
        for (int i = 0; i < g.fb.length; i++) g.fb[i] = 0;
        g.testQuad(30, 30, 50, 50, 900, 0x33AAFF);
        if (g.fb[40 * W + 40] != 0x33AAFF) {
            return false;
        }
        // 4) отсечение стены x=+120 ду, z=-1000..+1000 ду (уходит на 30 м за камеру)
        g.nextZEpoch();
        for (int i = 0; i < g.fb.length; i++) g.fb[i] = 0;
        g.v(120, -60, -1000);
        g.v(120, -60, 1000);
        g.v(120, 80, 1000);
        g.v(120, 80, -1000);
        g.poly(0xCC2222);
        if (g.fb[60 * W + 110] != 0xCC2222) {
            return false;
        }
        for (int x = 4; x <= 40; x += 4) {
            if (g.fb[60 * W + x] != 0) {
                return false;
            }
        }
        return true;
    }

    private void testQuad(int x0, int y0, int x1, int y1, int zDu, int c) {
        flatIz = izOf(zDu);
        qx[0] = x0 << 4; qy[0] = y0 << 4;
        qx[1] = x1 << 4; qy[1] = y0 << 4;
        qx[2] = x1 << 4; qy[2] = y1 << 4;
        qx[3] = x0 << 4; qy[3] = y1 << 4;
        raster(4, c);
        flatIz = 0;
    }

    /** Затемнить прямоугольник (под меню): цвет пополам. */
    public void darken(int x0, int y0, int w, int h) {
        int[] f = fb;
        for (int y = y0; y < y0 + h; y++) {
            int o = y * W;
            for (int x = x0; x < x0 + w; x++) {
                f[o + x] = (f[o + x] >> 1) & 0x7F7F7F;
            }
        }
    }

    /** Отпечаток кадра (самопроверка): CRC всех пикселей. */
    public String crc() {
        return Crc.text(Crc.ints(0xFFFFFFFF, fb, 0, fb.length), fb.length * 4);
    }
}
