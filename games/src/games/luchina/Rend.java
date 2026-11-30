package games.luchina;

import games.Crc;

/**
 * 3D «Лучины»: камера за спиной, мир - клетки-столбики (пол и стены), существа - коробки.
 * Кадр - массив int 128x160, на экран один drawRGB.
 *
 * Порядок: z-буфер в char (глубина 1/z, у многоугольника - по уравнению его плоскости: на строку
 * два сложения, на пиксель одно), поэтому нет ошибок алгоритма художника вообще. Невидимое
 * отсекается лучами по карте высот: 96 лучей веером, каждый идёт по клеткам и помнит, до какого
 * угла вверх уже всё закрыто (стены выше глаза закрывают всё за собой). Клетки рисуются от
 * ближних к дальним - дальнее в основном отбрасывается проверкой глубины без записи.
 * Для замера есть путь «художником» (painter = true): без z-буфера, от дальних к ближним.
 *
 * Свет: тёплый от факелов и светцов (по клеткам, считан при постройке мира), холодный от руды,
 * лучина ходока (до 4.5 м вокруг него); вдаль - дымка до цвета фона (темнота).
 */
final class Rend {
    static final int W = 128, H = 160;
    /** Фокус, центр проекции (пиксели), ближняя плоскость (u). */
    static final int F = 84, CX = 64, CY = 54, NEAR = 48;
    static final int F16 = F * 16;
    /** Числитель глубины: d = KD / z, при z = NEAR d = 60000 (влезает в char). */
    static final int KD = 60000 * NEAR;
    /** Наклон камеры вниз: 20 градусов (сверху-сзади: цель за ходоком видна над его плечом). */
    static final int PITCH = 20 * Defs.DEG;
    /** Дальность (u): дальше - только дымка. */
    static final int VIEW = 12 * 256;
    /** Дымка: начало и полная (u). */
    static final int FOG0 = 3 * 256 + 128, FOG1 = 11 * 256 + 128;
    static final int FOGK = (256 << 16) / (FOG1 - FOG0);
    /** Лучина ходока: радиус (u) и сила. */
    static final int PL_R = 4 * 256 + 128, PL_I = 170;

    final int[] fb = new int[W * H];
    /**
     * Глубина пикселя: d = KD/z с 12 битами дроби плюс база кадра. База растёт на 2^28 каждый кадр -
     * всё прошлое всегда «дальше» нового, и буфер чистится только раз в 7 кадров.
     */
    final int[] zb = new int[W * H];
    private int base;
    private static final int ZSTEP = 1 << 28;

    final World w;
    final int cp = Mth.cos(PITCH), sp = Mth.sin(PITCH);
    int camX, camY, camZ, yaw, ch, sh;
    /** Нормали осей мира в камере (2^14): +x, +z, верх. */
    int nxX, nxY, nxZ, nzX, nzY, nzZ, nuY, nuZ;

    /** Режимы: художник (замер), отсечение лучами, мягкий 2D-свет (Gouraud), число лучей. */
    boolean painter;
    boolean cull = true;
    static boolean smoothOpt = true;
    boolean smooth = true;
    int rays = 96;
    /** Статистика кадра. */
    int polys, pixels, cells, items;
    /** Необязательный профилировщик стадий (мс накоплено): [0]фон, [1]лучи, [2]мир+бои, [3]fx. */
    int[] prof;
    /** Константа (KD << 15) / F для без-long расчёта плоскости глубины. */
    private static final int KDF15 = (int) (((long) KD << 15) / F);
    /** Проверки: без прозрачного (тени, ореолы, завесы, волна, звёзды) - сравнивать порядок и глубину. */
    boolean noFx;
    /** Ходок под землёй: тёмный фон и меньше общего света. */
    boolean under;
    int fogCol, amb;
    int tick;

    Rend(World w) {
        this.w = w;
        stamp = new int[World.MW * World.MH];
        merge = new int[World.MW * World.MH];
        skyOut = new int[H];
        skyUnder = new int[H];
        for (int y = 0; y < H; y++) {
            // небо: спокойный тёмный индиго вверху к сумеркам у горизонта (калибровано под экран 3109c)
            int hz = CY - F * Mth.sin(PITCH) / Mth.cos(PITCH);
            int k = y >= hz ? 256 : y <= 0 ? 0 : y * 256 / hz;
            skyOut[y] = Mth.mix(0x04060E, FOG_OUT, k * k >> 8);
            skyUnder[y] = Mth.mix(0x020202, FOG_UNDER, k);
        }
    }

    static final int FOG_OUT = 0x11151E, FOG_UNDER = 0x0A0808;
    private final int[] skyOut, skyUnder;
    /** Направление лунного/верхнего света в осях камеры (2^14, обновляется в camera). */
    private int camLx, camLy, camLz;

    // ================= камера =================

    void camera(int x, int y, int z, int yw) {
        camX = x;
        camY = y;
        camZ = z;
        yaw = yw & 0xFFFF;
        ch = Mth.cos(yaw);
        sh = Mth.sin(yaw);
        // нормали осей мира в осях камеры (2^14)
        nxX = ch >> 2;
        nxY = (int) ((long) sh * sp >> 18);
        nxZ = (int) ((long) sh * cp >> 18);
        nzX = -sh >> 2;
        nzY = (int) ((long) ch * sp >> 18);
        nzZ = (int) ((long) ch * cp >> 18);
        nuY = cp >> 2;
        nuZ = -sp >> 2;
        // мировой направленный свет (с юго-запада-сверху, как в «Цеху»): постоянен при вращении камеры
        vecCam(-7200, 13400, -6100);
        camLx = ux;
        camLy = uy;
        camLz = uz;
    }

    /** Точка мира (u) в камеру: tx, ty, tz (u). */
    int tx, ty, tz;

    void toCam(int x, int y, int z) {
        int dx = x - camX, dy = y - camY, dz = z - camZ;
        int fw = (dx * sh + dz * ch) >> 16;
        tx = (dx * ch - dz * sh) >> 16;
        ty = (dy * cp + fw * sp) >> 16;
        tz = (fw * cp - dy * sp) >> 16;
    }

    /** Вектор мира (2^14) в камеру: результат в ux, uy, uz (2^14). */
    int ux, uy, uz;

    void vecCam(int x, int y, int z) {
        int fw = (x * sh + z * ch) >> 16;
        ux = (x * ch - z * sh) >> 16;
        uy = (y * cp + fw * sp) >> 16;
        uz = (fw * cp - y * sp) >> 16;
    }

    /** Экранная точка (пиксели) для надписей поверх 3D; false - за камерой. */
    int psx, psy;

    boolean project(int x, int y, int z) {
        toCam(x, y, z);
        if (tz < NEAR) {
            return false;
        }
        psx = CX + tx * F / tz;
        psy = CY - ty * F / tz;
        return true;
    }

    // ================= многоугольник =================

    private final int[] vx = new int[12], vy = new int[12], vz = new int[12], vl = new int[12];
    private final int[] wx = new int[12], wy = new int[12], wz = new int[12], wl = new int[12];
    private final int[] qx = new int[12], qy = new int[12];
    private final int[] left = new int[H], right = new int[H];
    private final int[] leftL = new int[H], rightL = new int[H];
    /** Таблица 65536 / w для шага света по строке без деления. */
    private static final int[] INV_X = invXTable();

    private static int[] invXTable() {
        int[] t = new int[W + 2];
        for (int i = 1; i < t.length; i++) {
            t[i] = 65536 / i;
        }
        return t;
    }
    private int vn;
    /** Режим заливки: 0 - глубина, 1 - без глубины (художник), 2 - прозрачно (сетка, без записи глубины). */
    private int mode;
    private int ditherPh;
    /** Глубина многоугольника: d(x, y) = a*x + b*y + c (12 бит дроби). */
    private int da, db, dc;
    /** Проверка (только тесты): точная глубина в double и что где нарисовано. */
    double[] exact;
    int[] owner;
    int curItem;
    private double pnx, pny, pnz, pdd;
    /** Вершины, упёршиеся в предел экрана (признак «шипа»). */
    int spikes;

    private void v(int x, int y, int z) {
        vx[vn] = x;
        vy[vn] = y;
        vz[vn] = z;
        vn++;
    }

    /**
     * Залить многоугольник цветом c. Нормаль (2^14, оси камеры) задаёт и видимость (обратная
     * сторона не рисуется: D = n.v0 >= 0), и плоскость для глубины.
     */
    private void poly(int c, int nx, int ny, int nz, boolean two) {
        polyCore(c, null, nx, ny, nz, nx * vx[0] + ny * vy[0] + nz * vz[0], two, -1);
    }

    /** Кэш наклона глубины для плоскостей вдоль осей мира: ключ - (ось, расстояние). */
    private final int[] pcKey = new int[64], pcA = new int[64], pcB = new int[64], pcC = new int[64];
    private int pcFrame;
    private final int[] pcStamp = new int[64];

    private void polyD(int c, int nx, int ny, int nz, int dd, boolean two, int axis) {
        polyCore(c, null, nx, ny, nz, dd, two, axis);
    }

    /** Многоугольник с 2D-интерполяцией света по вершинам (Гуро) и таблицей палитры ramp[0..31]. */
    private void polyGouraud(int[] ramp, int nx, int ny, int nz, int dd, boolean two, int axis) {
        polyCore(ramp[0], ramp, nx, ny, nz, dd, two, axis);
    }

    /**
     * Многоугольник с известным расстоянием плоскости dd (n.v, 2^14). Если ramp != null,
     * свет в вершинах vl[] интерполируется по X и Y и выбирает цвет из ramp[0..31].
     */
    private void polyCore(int c0, int[] ramp, int nx, int ny, int nz, int dd, boolean two, int axis) {
        int n = vn;
        vn = 0;
        if (dd >= 0) {
            if (!two || dd == 0) {
                return;
            }
            nx = -nx;
            ny = -ny;
            nz = -nz;
            dd = -dd;
        }
        boolean all = true, none = true;
        int minZ = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            int z = vz[i];
            if (z < NEAR) {
                all = false;
            } else {
                none = false;
            }
            if (z < minZ) {
                minZ = z;
            }
        }
        if (none) {
            return;
        }
        int[] px = vx, py = vy, pz = vz, pl = vl;
        if (!all) {
            n = clip(n, ramp != null);
            px = wx;
            py = wy;
            pz = wz;
            pl = wl;
            minZ = NEAR;
        }
        for (int i = 0; i < n; i++) {
            int z = pz[i];
            int sx = (CX << 4) + px[i] * F16 / z;
            int sy = (CY << 4) - py[i] * F16 / z;
            qx[i] = sx < -2000000 ? -2000000 : sx > 2000000 ? 2000000 : sx;
            qy[i] = sy < -2000000 ? -2000000 : sy > 2000000 ? 2000000 : sy;
            if (exact != null && (qx[i] != sx || qy[i] != sy)) {
                spikes++;
            }
        }
        if (mode != 1) {
            if (-dd < (24 << 14)) {
                // плоскость почти через камеру: глубина - постоянная по ближней вершине
                da = 0;
                db = 0;
                dc = (KD / minZ) << 12;
            } else {
                int slot = -1;
                if (axis >= 0) {
                    int key = (dd >> 6) ^ axis;
                    slot = ((dd >> 8) * 31 + axis * 7) & 63;
                    if (pcStamp[slot] == pcFrame && pcKey[slot] == key) {
                        da = pcA[slot];
                        db = pcB[slot];
                        dc = pcC[slot];
                        slot = -2;
                    } else {
                        pcKey[slot] = key;
                        pcStamp[slot] = pcFrame;
                    }
                }
                if (slot != -2) {
                    int ad = -dd;
                    int shs = ad < (1 << 20) ? 4 : ad < (1 << 24) ? 8 : 11;
                    int d0 = ad >> shs;
                    int qh = KDF15 / d0;
                    int qr = KDF15 - qh * d0;
                    int sh0 = 11 - shs;
                    int q = -((qh << sh0) + ((qr << sh0) / d0));
                    int qa = q >> 6, qb = q & 63;
                    da = (qa * nx + ((qb * nx) >> 6)) >> 8;
                    db = -(qa * ny + ((qb * ny) >> 6)) >> 8;
                    int sv = nx * (1 - 2 * CX) + ny * (2 * CY - 1) + 2 * nz * F;
                    int sa = sv >> 10, sb = sv & 1023;
                    dc = (qa * sa << 1) + ((qa * sb) >> 9) + ((qb * sa) >> 5);
                    if (slot >= 0) {
                        pcA[slot] = da;
                        pcB[slot] = db;
                        pcC[slot] = dc;
                    }
                }
            }
            dc += base;
            if (exact != null) {
                pnx = nx;
                pny = ny;
                pnz = nz;
                pdd = dd;
            }
        }
        raster(n, c0, ramp, pl);
    }

    /** Обрезка по z = NEAR (от внутренней вершины к внешней - общее ребро режется одинаково). */
    private int clip(int n, boolean withL) {
        int m = 0;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int da0 = vz[j] - NEAR, db0 = vz[i] - NEAR;
            boolean ina = da0 >= 0, inb = db0 >= 0;
            if (ina != inb) {
                int s = ina ? j : i, o = ina ? i : j;
                int ds = ina ? da0 : db0, dd = ds - (ina ? db0 : da0);
                int f = ds < 32768 ? (ds << 16) / dd : (ds << 12) / (dd >> 4);
                wx[m] = vx[s] + (((vx[o] - vx[s]) * f) >> 16);
                wy[m] = vy[s] + (((vy[o] - vy[s]) * f) >> 16);
                wz[m] = NEAR;
                if (withL) {
                    wl[m] = vl[s] + ((((vl[o] - vl[s]) >> 3) * (f >> 1)) >> 12);
                }
                m++;
            }
            if (inb) {
                wx[m] = vx[i];
                wy[m] = vy[i];
                wz[m] = vz[i];
                if (withL) {
                    wl[m] = vl[i];
                }
                m++;
            }
        }
        return m;
    }

    /** Заливка выпуклого многоугольника qx/qy (1/16 пикселя): пиксели, чей центр внутри. */
    private void raster(int n, int c0, int[] ramp, int[] pl) {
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
        int sy0 = (minY + 7) >> 4;
        int sy1 = (maxY + 7) >> 4;
        int y0 = sy0 < 0 ? 0 : sy0;
        int y1 = sy1 > H ? H : sy1;
        if (y0 >= y1) {
            return;
        }
        int[] l = left, r = right;
        for (int y = y0; y < y1; y++) {
            l[y] = Integer.MAX_VALUE;
            r[y] = Integer.MIN_VALUE;
        }
        boolean gouraud = ramp != null;
        int[] lL = leftL, rL = rightL;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int xa = qx[j], ya = qy[j], xb = qx[i], yb = qy[i];
            if (ya == yb) {
                continue;
            }
            int la = gouraud ? pl[j] : 0, lb = gouraud ? pl[i] : 0;
            if (ya > yb) {
                int tt = xa;
                xa = xb;
                xb = tt;
                tt = ya;
                ya = yb;
                yb = tt;
                tt = la;
                la = lb;
                lb = tt;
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
            int dy0 = ea * 16 + 8 - ya;
            if (!gouraud) {
                boolean fast = xa < 500000 && xa > -500000 && xb < 500000 && xb > -500000 && dxe < 500000 && dxe > -500000
                        && (dy0 < 1024 || (dy0 < 8192 && dxe < (dy << 5) && dxe > -(dy << 5)));
                if (fast) {
                    int slope = (dxe << 12) / dy;
                    int x = (xa << 12) + dy0 * slope;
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
                    long x = ((long) xa << 12) + (((long) dxe * dy0) << 12) / dy;
                    long step = ((long) dxe << 16) / dy;
                    for (int y = ea; y < eb; y++) {
                        int v12 = x < -(1 << 30) ? -(1 << 30) : x > (1 << 30) ? (1 << 30) : (int) x;
                        if (v12 < l[y]) {
                            l[y] = v12;
                        }
                        if (v12 > r[y]) {
                            r[y] = v12;
                        }
                        x += step;
                    }
                }
            } else {
                int lv = dy0 < 16384 ? la + ((lb - la) * dy0) / dy : la + (int) (((long) (lb - la) * dy0) / dy);
                int lstep = ((lb - la) << 4) / dy;
                boolean fast = xa < 500000 && xa > -500000 && xb < 500000 && xb > -500000 && dxe < 500000 && dxe > -500000
                        && (dy0 < 1024 || (dy0 < 8192 && dxe < (dy << 5) && dxe > -(dy << 5)));
                if (fast) {
                    int slope = (dxe << 12) / dy;
                    int x = (xa << 12) + dy0 * slope;
                    int step = slope << 4;
                    for (int y = ea; y < eb; y++) {
                        if (x < l[y]) {
                            l[y] = x;
                            lL[y] = lv;
                        }
                        if (x > r[y]) {
                            r[y] = x;
                            rL[y] = lv;
                        }
                        x += step;
                        lv += lstep;
                    }
                } else {
                    long x = ((long) xa << 12) + (((long) dxe * dy0) << 12) / dy;
                    long step = ((long) dxe << 16) / dy;
                    for (int y = ea; y < eb; y++) {
                        int v12 = x < -(1 << 30) ? -(1 << 30) : x > (1 << 30) ? (1 << 30) : (int) x;
                        if (v12 < l[y]) {
                            l[y] = v12;
                            lL[y] = lv;
                        }
                        if (v12 > r[y]) {
                            r[y] = v12;
                            rL[y] = lv;
                        }
                        x += step;
                        lv += lstep;
                    }
                }
            }
        }
        polys++;
        if (exact != null && mode != 1) {
            rasterExact(y0, y1, c0, ramp);
            return;
        }
        // строка чуть шире (на 1/8 пикселя с каждой стороны): на Т-стыках рёбер округление не
        // оставляет дырочек, а перекрытие на пиксель z-буфер не замечает
        int padL = (8 << 12) - 1 - 8192, padR = (8 << 12) - 1 + 8192;
        int[] f = fb;
        int[] z = zb;
        int cnt = 0;
        int a12 = da;
        int c = c0;
        int cr5 = (c0 >> 16) & 255, cg5 = (c0 >> 8) & 255, cb5 = c0 & 255;
        for (int y = y0; y < y1; y++) {
            int lx = l[y], rx = r[y];
            if (lx > rx) {
                continue;
            }
            int x0p = (lx + padL) >> 16, x1p = (rx + padR) >> 16;
            int a = x0p < 0 ? 0 : x0p;
            int b = x1p > W ? W : x1p;
            if (a >= b) {
                continue;
            }
            int p = y * W + a, e = y * W + b;
            cnt += b - a;
            if (gouraud && mode == 0) {
                int spanX = x1p - x0p;
                int dlx = spanX <= 1 ? 0
                    : spanX <= W ? (((rL[y] - lL[y]) >> 4) * INV_X[spanX]) >> 12 : (rL[y] - lL[y]) / spanX;
                int ll = lL[y] + (a - x0p) * dlx;
                int llEnd = ll + (b - a - 1) * dlx;
                int maxL = (31 << 12) | 4095;
                if (ll < 0) {
                    ll = 0;
                } else if (ll > maxL) {
                    ll = maxL;
                }
                if (llEnd < 0) {
                    llEnd = 0;
                    dlx = b - a > 1 ? (llEnd - ll) / (b - a - 1) : 0;
                } else if (llEnd > maxL) {
                    llEnd = maxL;
                    dlx = b - a > 1 ? (llEnd - ll) / (b - a - 1) : 0;
                }
                int d = dc + db * y + a12 * a;
                int e2 = e - 1;
                if ((ll >> 12) == (llEnd >> 12)) {
                    // вся строка одного тона: плоский проход с развёрткой x2 (-15% на 3109c)
                    int cc = ramp[ll >> 12];
                    if (a12 == 0) {
                        while (p < e2) {
                            if (d > z[p]) {
                                z[p] = d;
                                f[p] = cc;
                            }
                            if (d > z[p + 1]) {
                                z[p + 1] = d;
                                f[p + 1] = cc;
                            }
                            p += 2;
                        }
                        if (p < e && d > z[p]) {
                            z[p] = d;
                            f[p] = cc;
                        }
                    } else {
                        while (p < e2) {
                            if (d > z[p]) {
                                z[p] = d;
                                f[p] = cc;
                            }
                            d += a12;
                            if (d > z[p + 1]) {
                                z[p + 1] = d;
                                f[p + 1] = cc;
                            }
                            d += a12;
                            p += 2;
                        }
                        if (p < e && d > z[p]) {
                            z[p] = d;
                            f[p] = cc;
                        }
                    }
                } else if (a12 == 0) {
                    // пол: глубина на строке постоянна, развёртка x2 без if
                    while (p < e2) {
                        if (d > z[p]) {
                            z[p] = d;
                            f[p] = ramp[ll >> 12];
                        }
                        ll += dlx;
                        if (d > z[p + 1]) {
                            z[p + 1] = d;
                            f[p + 1] = ramp[ll >> 12];
                        }
                        ll += dlx;
                        p += 2;
                    }
                    if (p < e && d > z[p]) {
                        z[p] = d;
                        f[p] = ramp[ll >> 12];
                    }
                } else {
                    while (p < e2) {
                        if (d > z[p]) {
                            z[p] = d;
                            f[p] = ramp[ll >> 12];
                        }
                        d += a12;
                        ll += dlx;
                        if (d > z[p + 1]) {
                            z[p + 1] = d;
                            f[p + 1] = ramp[ll >> 12];
                        }
                        d += a12;
                        ll += dlx;
                        p += 2;
                    }
                    if (p < e && d > z[p]) {
                        z[p] = d;
                        f[p] = ramp[ll >> 12];
                    }
                }
            } else if (gouraud && mode == 1) {
                int spanX = x1p - x0p;
                int dlx = spanX <= 1 ? 0
                    : spanX <= W ? (((rL[y] - lL[y]) >> 4) * INV_X[spanX]) >> 12 : (rL[y] - lL[y]) / spanX;
                int ll = lL[y] + (a - x0p) * dlx;
                while (p < e) {
                    int idx = ll >> 12;
                    f[p++] = ramp[idx < 0 ? 0 : idx > 31 ? 31 : idx];
                    ll += dlx;
                }
            } else if (mode == 0) {
                int d = dc + db * y + a12 * a;
                int e2 = e - 1;
                if (a12 == 0) {
                    while (p < e2) {
                        if (d > z[p]) {
                            z[p] = d;
                            f[p] = c;
                        }
                        if (d > z[p + 1]) {
                            z[p + 1] = d;
                            f[p + 1] = c;
                        }
                        p += 2;
                    }
                    if (p < e && d > z[p]) {
                        z[p] = d;
                        f[p] = c;
                    }
                } else {
                    while (p < e2) {
                        if (d > z[p]) {
                            z[p] = d;
                            f[p] = c;
                        }
                        d += a12;
                        if (d > z[p + 1]) {
                            z[p + 1] = d;
                            f[p + 1] = c;
                        }
                        d += a12;
                        p += 2;
                    }
                    if (p < e && d > z[p]) {
                        z[p] = d;
                        f[p] = c;
                    }
                }
            } else if (mode == 1) {
                while (p < e) {
                    f[p++] = c;
                }
            } else if (mode == 3) {
                // мягкая полупрозрачная тень на полу (50% затемнение, без записи глубины)
                int d = dc + db * y + a12 * a;
                while (p < e) {
                    if (d > z[p]) {
                        f[p] = (f[p] >> 1) & 0x7F7F7F;
                    }
                    d += a12;
                    p++;
                }
            } else if (mode == 4) {
                // плавная полупрозрачность (50% смешивание, глубину проверить, но не писать)
                int d = dc + db * y + a12 * a;
                int ch2 = (c & 0xFEFEFE) >> 1;
                while (p < e) {
                    if (d > z[p]) {
                        f[p] = ((f[p] & 0xFEFEFE) >> 1) + ch2;
                    }
                    d += a12;
                    p++;
                }
            } else if (mode == 5) {
                // мягкий ореол огня (сложение с насыщением, без записи глубины)
                int d = dc + db * y + a12 * a;
                while (p < e) {
                    if (d > z[p]) {
                        int bg = f[p];
                        int rr = ((bg >> 16) & 255) + cr5;
                        int gg2 = ((bg >> 8) & 255) + cg5;
                        int bb2 = (bg & 255) + cb5;
                        f[p] = ((rr > 255 ? 255 : rr) << 16) | ((gg2 > 255 ? 255 : gg2) << 8)
                            | (bb2 > 255 ? 255 : bb2);
                    }
                    d += a12;
                    p++;
                }
            } else {
                // прозрачно: сеткой через пиксель, глубину проверить, но не писать
                int d = dc + db * y + a12 * a;
                if (((a + y + ditherPh) & 1) != 0) {
                    p++;
                    d += a12;
                }
                int a2 = a12 << 1;
                while (p < e) {
                    if (d > z[p]) {
                        f[p] = c;
                    }
                    d += a2;
                    p += 2;
                }
            }
        }
        pixels += cnt;
    }

    /** Заливка с точной глубиной (double): эталон для проверки целого z-буфера (только тесты). */
    private void rasterExact(int y0, int y1, int c0, int[] ramp) {
        int padL = (8 << 12) - 1 - 8192, padR = (8 << 12) - 1 + 8192;
        boolean gouraud = ramp != null;
        for (int y = y0; y < y1; y++) {
            int lx = left[y], rx = right[y];
            if (lx > rx) {
                continue;
            }
            int x0p = (lx + padL) >> 16, x1p = (rx + padR) >> 16;
            int a = x0p < 0 ? 0 : x0p;
            int b = x1p > W ? W : x1p;
            int spanX = x1p - x0p;
            int dlx = gouraud && spanX > 1 ? (rightL[y] - leftL[y]) / spanX : 0;
            int ll = gouraud ? leftL[y] + (a - x0p) * dlx : 0;
            for (int x = a; x < b; x++) {
                int c = c0;
                if (gouraud) {
                    int idx = ll >> 12;
                    c = ramp[idx < 0 ? 0 : idx > 31 ? 31 : idx];
                    ll += dlx;
                }
                if (mode == 2 && ((x + y + ditherPh) & 1) != 0) {
                    continue;
                }
                double rx2 = (x + 0.5 - CX) / F, ry2 = (CY - (y + 0.5)) / F;
                double den = pnx * rx2 + pny * ry2 + pnz;
                double d = Math.abs(den) < 1e-9 ? 1e9 : pdd / den;
                int p = y * W + x;
                double inv = d > 0 ? 1 / d : 0;
                if (inv > exact[p]) {
                    if (mode == 0) {
                        exact[p] = inv;
                        if (owner != null) {
                            owner[p] = curItem;
                        }
                    }
                    if (mode == 3) {
                        fb[p] = (fb[p] >> 1) & 0x7F7F7F;
                    } else if (mode == 4) {
                        fb[p] = ((fb[p] & 0xFEFEFE) >> 1) + ((c & 0xFEFEFE) >> 1);
                    } else {
                        fb[p] = c;
                    }
                }
                pixels++;
            }
        }
    }

    // ================= видимые клетки =================

    private final int[] stamp;
    private int frame;
    /** Список видимых клеток и затем всего, что рисовать: ключ = глубина << 12 | номер. */
    private final int[] list = new int[1800];
    private int nList;
    /** Тангенсы границ взгляда вниз и вверх (дробью): ниже/выше на экран не попадёт. */
    private static final int BOT_N = -4, BOT_D = 1, TOP_N = 7, TOP_D = 20;

    private void mark(int c) {
        if (stamp[c] != frame) {
            stamp[c] = frame;
            list[nList++] = c;
        }
    }

    /** Лучами по карте высот: какие клетки может быть видно. */
    private void castRays() {
        int[] hh = w.h;
        int n = rays;
        // основное поле зрения (<=41 град.) — плотно, по лучу на столбец; боковые углы низа экрана (41..60 град.)
        // — короче и реже (видны только ниже глаза)
        int mainSpan = 41 * Defs.DEG;
        int sideSpan = 60 * Defs.DEG;
        int sideN = n >> 3;
        int total = n + sideN * 2;
        int x0 = camX, z0 = camZ, ey = camY;
        int mw = World.MW, mh = World.MH;
        for (int r = 0; r < total; r++) {
            int a, topN, topD;
            if (r < n) {
                a = yaw - mainSpan + (2 * mainSpan * r + mainSpan) / n;
                topN = TOP_N;
                topD = TOP_D;
            } else {
                int k = r - n;
                int sgn = k < sideN ? -1 : 1;
                int idx = k < sideN ? k : k - sideN;
                int off = mainSpan + ((sideSpan - mainSpan) * (2 * idx + 1)) / (2 * sideN);
                a = yaw + sgn * off;
                topN = -1;
                topD = 5;
            }
            int ax = Mth.sin(a), az = Mth.cos(a);
            int cx = x0 >> 8, cz = z0 >> 8;
            int stX, stZ, tdX, tdZ, tmX, tmZ;
            if (ax > 64) {
                stX = 1;
                tdX = (256 << 16) / ax;
                tmX = (((cx + 1) * 256 - x0) << 16) / ax;
            } else if (ax < -64) {
                stX = -1;
                tdX = (256 << 16) / -ax;
                tmX = ((x0 - cx * 256) << 16) / -ax;
            } else {
                stX = 0;
                tdX = 1 << 30;
                tmX = 1 << 30;
            }
            if (az > 64) {
                stZ = 1;
                tdZ = (256 << 16) / az;
                tmZ = (((cz + 1) * 256 - z0) << 16) / az;
            } else if (az < -64) {
                stZ = -1;
                tdZ = (256 << 16) / -az;
                tmZ = ((z0 - cz * 256) << 16) / -az;
            } else {
                stZ = 0;
                tdZ = 1 << 30;
                tmZ = 1 << 30;
            }
            int t = 0, on = BOT_N, od = BOT_D;
            boolean prev = false, last = false;
            while (cx >= 0 && cz >= 0 && cx < mw && cz < mh) {
                int c = cz * mw + cx;
                int t1 = tmX < tmZ ? tmX : tmZ;
                int eh = hh[c] - ey;
                boolean hide = (w.flag[c] & World.F_HIDE) != 0;
                // видна ли клетка: её верх выше уже закрытого угла; и одна клетка «с запасом» за
                // последней видимой - луч узкий, а пиксели между лучами видят чуть дальше
                boolean vis;
                if (eh > 0) {
                    vis = t == 0 || eh * od > on * t;
                    if (!hide && eh * od > on * t1) {
                        on = eh;
                        od = t1;
                    }
                } else {
                    vis = t == 0 || eh * od > on * t1;
                    if (!hide && t > 0 && eh * od > on * t) {
                        on = eh;
                        od = t;
                    }
                }
                if ((vis || prev) && stamp[c] != frame) {
                    stamp[c] = frame;
                    list[nList++] = c;
                }
                prev = vis;
                if (last || t1 > VIEW || nList > 1300) {
                    break;
                }
                if (on * topD >= topN * od) {
                    last = true;        // закрыто до верха экрана: ещё одна клетка - и всё
                }
                t = t1;
                if (tmX < tmZ) {
                    tmX += tdX;
                    cx += stX;
                } else {
                    tmZ += tdZ;
                    cz += stZ;
                }
            }
        }
        // стены вплотную к видимым клеткам: скользящий луч вдоль коридора может перешагнуть клетку стены
        int nc0 = nList;
        for (int i = 0; i < nc0 && nList < 1350; i++) {
            int c = list[i];
            int cx = c % mw, cz = c / mw;
            int hc = hh[c];
            if (cx > 0 && hh[c - 1] > hc && stamp[c - 1] != frame) {
                stamp[c - 1] = frame;
                list[nList++] = c - 1;
            }
            if (cx + 1 < mw && hh[c + 1] > hc && stamp[c + 1] != frame) {
                stamp[c + 1] = frame;
                list[nList++] = c + 1;
            }
            if (cz > 0 && hh[c - mw] > hc && stamp[c - mw] != frame) {
                stamp[c - mw] = frame;
                list[nList++] = c - mw;
            }
            if (cz + 1 < mh && hh[c + mw] > hc && stamp[c + mw] != frame) {
                stamp[c + mw] = frame;
                list[nList++] = c + mw;
            }
        }
    }

    /** Без отсечения: все клетки в круге дальности перед камерой (эталон для проверки лучей). */
    private void allCells() {
        int r = VIEW >> 8;
        int cx0 = camX >> 8, cz0 = camZ >> 8;
        for (int z = cz0 - r; z <= cz0 + r; z++) {
            for (int x = cx0 - r; x <= cx0 + r; x++) {
                if (x < 0 || z < 0 || x >= World.MW || z >= World.MH) {
                    continue;
                }
                mark(z * World.MW + x);
            }
        }
    }

    // ================= кадр =================

    /** Нарисовать кадр мира с камеры sim. */
    void render(Sim s) {
        tick = s.tick;
        frame++;
        polys = 0;
        pixels = 0;
        int shx = 0, shy = 0;
        if (s.shake > 0) {
            shx = ((s.tick * 7) & 3) - 1 << 3;
            shy = ((s.tick * 5) & 3) - 1 << 3;
        }
        camera(s.camX + shx, s.camY + shy, s.camZ, s.camYaw);
        int rg = w.regionAt(s.pl.x, s.pl.z);
        under = World.underground(rg);
        fogCol = under ? FOG_UNDER : FOG_OUT;
        amb = under ? 70 : 108;
        if (smooth && rampFor != (under ? 1 : 0)) {
            buildRamps();
        }
        nSh = 0;
        nHl = 0;
        long tp = prof != null ? System.currentTimeMillis() : 0;
        clear();
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[0] += (int) (t1 - tp);
            tp = t1;
        }
        nList = 0;
        if (cull) {
            castRays();
        } else {
            allCells();
        }
        int nc = nList;
        cells = nc;
        dropOn = s.dropOn;
        dropX = s.dropX;
        dropZ = s.dropZ;
        plX = s.pl.x;
        plZ = s.pl.z;
        // ключи клеток: глубина центра пола
        for (int i = 0; i < nc; i++) {
            int c = list[i];
            int cx = c % World.MW, cz = c / World.MW;
            toCam(cx * 256 + 128, w.h[c] < camY ? w.h[c] : camY, cz * 256 + 128);
            int d = tz < 0 ? 0 : tz > 32767 ? 32767 : tz;
            list[i] = d << 12 | c;
        }
        // слияние дальнего пола 2x2: якорь - чётная клетка, все четыре видны, одной высоты
        for (int i = 0; i < nc; i++) {
            int c = list[i] & 4095;
            if ((list[i] >>> 12) > LOD_Z) {
                mergeCheck(c);
            }
        }
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[1] += (int) (t1 - tp);
            tp = t1;
        }
        // существа и предметы
        plX = s.pl.x;
        plZ = s.pl.z;
        plY = s.pl.y;
        dropOn = s.dropOn;
        dropX = s.dropX;
        dropZ = s.dropZ;
        // ходок закрывает цель захвата - рисовать его последним, сеткой (видно цель сквозь него)
        ghost = false;
        if (s.lock >= 0) {
            Actor e = s.en[s.lock];
            toCam(e.x, e.y + 250, e.z);
            int ex = tz > NEAR ? CX + tx * F / tz : -999, ez = tz;
            toCam(s.pl.x, s.pl.y + 250, s.pl.z);
            int px0 = tz > NEAR ? CX + tx * F / tz : 999;
            ghost = ez > tz && Mth.abs(ex - px0) < 20 + 160 * 16 / (tz / 16 + 1);
        }
        if (s.pl.state == Actor.S_ROLL) {
            ghost = false;      // в перекате ходок низко и виден целиком (не облаком точек)
        }
        if (s.camDist < 200) {
            ghost = true;       // камера прижата к ходоку (спиной к стене)
        }
        if (!ghost) {
            addActor(s.pl, 0);
        }
        for (int i = 0; i < s.nen; i++) {
            Actor e = s.en[i];
            if (e.alive() || e.deadT < 60) {
                addActor(e, i + 1);
            }
        }
        addProps(s);
        items = nList - nc;
        int n = nList;
        sort(list, n);
        mode = painter ? 1 : 0;
        if (painter) {
            for (int i = n - 1; i >= 0; i--) {
                drawItem(s, list[i] & 4095);
            }
        } else {
            for (int i = 0; i < n; i++) {
                drawItem(s, list[i] & 4095);
            }
        }
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[2] += (int) (t1 - tp);
            tp = t1;
        }
        // прозрачное - последним (после всего пола и стен, чтобы ни одна клетка не перекрывала тени и ореолы)
        if (!noFx && !painter) {
            for (int i = 0; i < nSh; i++) {
                drawShadow(shX[i], shY[i], shZ[i], shR[i]);
            }
            for (int i = 0; i < nHl; i++) {
                drawHalo(hlX[i], hlY[i], hlZ[i], hlR[i], hlC[i]);
            }
        }
        for (int f = 0; f < 2 && !noFx; f++) {
            if (w.fogOn[f]) {
                curtain(f);
            }
        }
        if (s.ringOn && !noFx) {
            ring(s);
        }
        if (ghost && !noFx) {
            mode = painter ? 1 : 4;
            ghostMode = true;
            drawActor(s.pl, s);
            ghostMode = false;
            mode = 0;
        }
        if (!under && !noFx && exact == null) {
            stars();
        }
        if (prof != null) {
            prof[3] += (int) (System.currentTimeMillis() - tp);
        }
        mode = 0;
    }

    private int plX, plZ, plY;
    /** Ходок сквозной (закрывает цель) - в этом кадре. */
    boolean ghost;
    private boolean ghostMode;

    /** Небо готовым куском (строки до горизонта) - для какого фона он сейчас. */
    private int[] skyBlock;
    private int skyRows, skyFor = -1;

    /** Фон: небо одним копированием, ниже - цвет дымки удвоением строк. */
    private void clear() {
        int[] f = fb;
        int[] sky = under ? skyUnder : skyOut;
        int kind = under ? 1 : 0;
        if (skyFor != kind) {
            // строки, пока цвет меняется (выше горизонта); дальше все одного цвета
            int rows = H;
            while (rows > 1 && sky[rows - 1] == sky[rows - 2]) {
                rows--;
            }
            skyRows = rows;
            if (skyBlock == null || skyBlock.length < rows * W) {
                skyBlock = new int[rows * W];
            }
            for (int y = 0; y < rows; y++) {
                for (int i = 0; i < W; i++) {
                    skyBlock[y * W + i] = sky[y];
                }
            }
            skyFor = kind;
        }
        int rows = skyRows;
        System.arraycopy(skyBlock, 0, f, 0, rows * W);
        if (rows < H) {
            int start = rows * W, c = sky[H - 1];
            for (int i = 0; i < W; i++) {
                f[start + i] = c;
            }
            for (int len = W; start + len < f.length; len <<= 1) {
                System.arraycopy(f, start, f, start + len, Math.min(len, f.length - start - len));
            }
        }
        // глубина: новая база; старые значения всегда меньше - чистить только перед переполнением
        pcFrame++;
        base += ZSTEP;
        if (base > 6 * ZSTEP || base <= 0) {
            int[] z = zb;
            for (int i = 0; i < W; i++) {
                z[i] = 0;
            }
            for (int len = W; len < z.length; len <<= 1) {
                System.arraycopy(z, 0, z, len, Math.min(len, z.length - len));
            }
            base = ZSTEP;
        }
    }

    /** Пиксель ещё фон (в этом кадре ничего не нарисовано). */
    boolean empty(int p) {
        return zb[p] < base;
    }

    /** Глубина пикселя этого кадра (KD/z, 12 бит дроби) или -1 - фон. */
    int depth(int p) {
        return zb[p] < base ? -1 : zb[p] - base;
    }

    private final int[] colorRow = new int[W];

    /** Звёзды и месяц - только на ещё пустом небе. */
    private void stars() {
        for (int i = 0; i < 26; i++) {
            int az = (i * 40503 + 1234) & 0xFFFF;
            int d = Mth.dang(az, yaw);
            if (d < -45 * Defs.DEG || d > 45 * Defs.DEG) {
                continue;
            }
            int x = CX + d * F / 10430;
            int y = 2 + (i * 7919) % 34;
            if (x < 0 || x >= W) {
                continue;
            }
            int p = y * W + x;
            if (zb[p] < base) {
                fb[p] = (i & 3) == 0 ? 0xC8D0E0 : 0x707890;
            }
        }
        int d = Mth.dang(20000, yaw);
        if (d > -45 * Defs.DEG && d < 45 * Defs.DEG) {
            int mx = CX + d * F / 10430, my = 14;
            for (int yy = -4; yy <= 4; yy++) {
                for (int xx = -4; xx <= 4; xx++) {
                    int r2 = xx * xx + yy * yy;
                    int x = mx + xx, y = my + yy;
                    if (r2 > 18 || x < 0 || x >= W || y < 0) {
                        continue;
                    }
                    // серп: круг минус сдвинутый круг
                    int r3 = (xx + 2) * (xx + 2) + (yy - 1) * (yy - 1);
                    int p = y * W + x;
                    if (zb[p] < base) {
                        fb[p] = r3 <= 12 ? 0x10141E : 0xD8D4C0;
                    }
                }
            }
        }
    }

    /** Добавить существо в список, если оно перед камерой и рядом с видимой клеткой. */
    private void addActor(Actor a, int id) {
        toCam(a.x, a.y + 200, a.z);
        if (tz < -300 || tz > VIEW || tx > tz + 600 || -tx > tz + 600) {
            return;
        }
        if (cull && !nearVisible(a.x >> 8, a.z >> 8) && id != 0) {
            return;
        }
        int d = tz < 0 ? 0 : tz;
        list[nList++] = d << 12 | (3000 + id);
    }

    private boolean nearVisible(int cx, int cz) {
        for (int z = cz - 1; z <= cz + 1; z++) {
            for (int x = cx - 1; x <= cx + 1; x++) {
                if (x >= 0 && z >= 0 && x < World.MW && z < World.MH && stamp[z * World.MW + x] == frame) {
                    return true;
                }
            }
        }
        return false;
    }

    private void addProp(int x, int y, int z, int id) {
        toCam(x, y, z);
        if (tz < -200 || tz > VIEW || tx > tz + 500 || -tx > tz + 500) {
            return;
        }
        if (cull && !nearVisible(x >> 8, z >> 8)) {
            return;
        }
        int d = tz < 0 ? 0 : tz;
        list[nList++] = d << 12 | (3100 + id);
    }

    /** Предметы: светцы, факелы, находки, свои искры, решётки, снаряды, огонь горна. */
    private void addProps(Sim s) {
        for (int r = 0; r < 3; r++) {
            int x = World.REST_X[r] * 256 + 128, z = World.REST_Z[r] * 256 + 128;
            addProp(x, w.floorAt(x, z), z, r);
        }
        int[] L = World.LIGHTS;
        for (int i = 0; i < L.length / 5; i++) {
            if (isRest(L[i * 5], L[i * 5 + 1]) || L[i * 5 + 2] == 255) {
                continue;
            }
            int x = L[i * 5] * 256 + 128, z = L[i * 5 + 1] * 256 + 128;
            addProp(x, w.floorAt(x, z), z, 3 + i);
        }
        for (int i = 0; i < World.ITEM_KIND.length; i++) {
            if ((s.items & (1 << i)) == 0) {
                int x = World.ITEM_X[i] * 256 + 128, z = World.ITEM_Z[i] * 256 + 128;
                addProp(x, w.floorAt(x, z), z, 40 + i);
            }
        }
        if (s.dropOn) {
            addProp(s.dropX, s.dropY, s.dropZ, 48);
        }
        for (int g = 0; g < World.GATES; g++) {
            if (!w.gateOpen[g]) {
                int x = (World.GATE[g * 4] + World.GATE[g * 4 + 2]) * 128 + 128;
                int z = (World.GATE[g * 4 + 1] + World.GATE[g * 4 + 3]) * 128 + 128;
                addProp(x, 0, z, 49 + g);
            }
        }
        for (int i = 0; i < Sim.MAXP; i++) {
            if (s.prLife[i] > 0) {
                addProp(s.prX[i], s.prY[i], s.prZ[i], 55 + i);
            }
        }
        addProp(41 * 256 + 128, 256, 26 * 256 + 128, 68);
        addProp(World.EL_X * 256 + 256, w.elH, World.EL_Z0 * 256 + 256, 69);
    }

    private static boolean isRest(int x, int z) {
        for (int r = 0; r < 3; r++) {
            if (World.REST_X[r] == x && World.REST_Z[r] == z) {
                return true;
            }
        }
        return false;
    }

    /** Сортировка ключей по возрастанию (Шелл, без new). */
    static void sort(int[] a, int n) {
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

    private void drawItem(Sim s, int id) {
        curItem = id;
        if (id < 3000) {
            cell(id);
        } else if (id < 3100) {
            int k = id - 3000;
            drawActor(k == 0 ? s.pl : s.en[k - 1], s);
        } else {
            prop(s, id - 3100);
        }
    }

    // ================= свет и цвет =================

    /**
     * Дымка по расстоянию от камеры по земле (круг тьмы - как дальность лучей): доля дымки по
     * квадрату расстояния >> 14 (u^2), таблицей - без корня в кадре.
     */
    static final int[] FOGD = fogTable();

    private static int[] fogTable() {
        int n = ((VIEW + 768) * (VIEW + 768) >> 14) + 1;
        int[] t = new int[n];
        for (int i = 0; i < n; i++) {
            int d = Mth.isqrt(i << 14);
            int k = (d - FOG0) * FOGK >> 16;
            t[i] = k < 0 ? 0 : k > 256 ? 256 : k;
        }
        return t;
    }

    /** Доля дымки для точки мира (x, z): 0..256. */
    int fogAt(int x, int z) {
        int dx = x - camX, dz = z - camZ;
        if (dx > VIEW + 700 || dx < -VIEW - 700 || dz > VIEW + 700 || dz < -VIEW - 700) {
            return 256;
        }
        int i = (dx * dx + dz * dz) >> 14;
        return i < FOGD.length ? FOGD[i] : 256;
    }

    /**
     * Свет по 5 граням мира (верх, юг, север, запад, восток), калиброванный под LCD 3109c:
     * спокойный лунный тон без вырвиглазной синевы и без пересвета в белый у светцов.
     */
    private static final int[] LR_O = {236, 212, 126, 188, 146};
    private static final int[] LG_O = {238, 214, 132, 192, 152};
    private static final int[] LB_O = {244, 222, 152, 204, 168};
    private static final int[] LR_U = {232, 208, 124, 184, 144};
    private static final int[] LG_U = {228, 204, 126, 180, 144};
    private static final int[] LB_U = {226, 204, 138, 184, 154};

    /** Таблицы 32-ступенчатого плавного света [материал * 5 + грань][0..31]: тёплый и холодный (руда). */
    private int[][] rampW, rampC;
    private int rampFor = -1;

    private static int toneKnee(int v) {
        if (v <= 200) {
            return v < 0 ? 0 : v;
        }
        int r = 200 + ((v - 200) >> 1);
        return r > 236 ? 236 : r;
    }

    private void buildRamps() {
        int nm = World.MAT.length;
        if (rampW == null) {
            rampW = new int[nm * 5][32];
            rampC = new int[nm * 5][32];
        }
        int[] lr = under ? LR_U : LR_O;
        int[] lg = under ? LG_U : LG_O;
        int[] lb = under ? LB_U : LB_O;
        int fr = (fogCol >> 16) & 255, fg = (fogCol >> 8) & 255, fb0 = fogCol & 255;
        int ambBase = under ? 76 : 108;
        for (int m = 0; m < nm; m++) {
            int base = World.MAT[m];
            int br = (base >> 16) & 255, bg = (base >> 8) & 255, bb = base & 255;
            for (int f = 0; f < 5; f++) {
                int[] rw = rampW[m * 5 + f];
                int[] rc = rampC[m * 5 + f];
                int ar = (br * (ambBase * lr[f] >> 8)) >> 8;
                int ag = (bg * (ambBase * lg[f] >> 8)) >> 8;
                int ab = (bb * (ambBase * lb[f] >> 8)) >> 8;
                rw[0] = fogCol;
                rc[0] = fogCol;
                // 1..8: плавный выход из тумана в сумеречный камень
                for (int i = 1; i <= 8; i++) {
                    int c = ((fr + ((ar - fr) * i >> 3)) << 16)
                        | ((fg + ((ag - fg) * i >> 3)) << 8)
                        | (fb0 + ((ab - fb0) * i >> 3));
                    rw[i] = c;
                    rc[i] = c;
                }
                // 9..31: плавный тёплый (огонь) и холодный (руда) свет с мягким сжатием светов
                for (int i = 9; i < 32; i++) {
                    int u = i - 8;                      // 1..23
                    int km = ambBase + u * 6;           // 114..246 (без пересвета в белый)
                    int mr = (br * (km * lr[f] >> 8)) >> 8;
                    int mg = (bg * (km * lg[f] >> 8)) >> 8;
                    int mb = (bb * (km * lb[f] >> 8)) >> 8;
                    int wr = toneKnee(mr + u * 3);
                    int wg = toneKnee(mg + ((u * 11) >> 3));
                    int wb = toneKnee(mb + (u >> 2));
                    rw[i] = (wr << 16) | (wg << 8) | wb;
                    int cr = toneKnee(mr + (u >> 2));
                    int cg = toneKnee(mg + u * 2);
                    int cb = toneKnee(mb + ((u * 7) >> 1));
                    rc[i] = (cr << 16) | (cg << 8) | cb;
                }
            }
        }
        rampFor = under ? 1 : 0;
    }

    /** Цвет грани face (0=пол, 1=юг, 2=север, 3=запад, 4=восток) для пиксельного режима. */
    int shadeFace(int base, int lw, int lc, int face, int mul, int t) {
        int[] lr = under ? LR_U : LR_O;
        int[] lg = under ? LG_U : LG_O;
        int[] lb = under ? LB_U : LB_O;
        int lwC = lw > 0 ? (lw * 240) / (lw + 180) : 0;
        int lcC = lc > 0 ? (lc * 220) / (lc + 180) : 0;
        int k0 = amb + (lwC * 3 >> 2) + (lcC >> 1);
        int km = k0 * mul >> 8;
        int br = (base >> 16) & 255, bg = (base >> 8) & 255, bb = base & 255;
        int r = toneKnee((br * (km * lr[face] >> 8) >> 8) + (lwC * 44 >> 8));
        int g = toneKnee((bg * (km * lg[face] >> 8) >> 8) + (lwC * 20 >> 8) + (lcC * 24 >> 8));
        int b = toneKnee((bb * (km * lb[face] >> 8) >> 8) + (lwC * 4 >> 8) + (lcC * 68 >> 8));
        if (t <= 0) {
            return r << 16 | g << 8 | b;
        }
        int f = fogCol;
        int u = 256 - t;
        return ((r * u + ((f >> 16) & 255) * t) >> 8) << 16 | ((g * u + ((f >> 8) & 255) * t) >> 8) << 8
            | ((b * u + (f & 255) * t) >> 8);
    }

    /** Цвет base для фигур/предметов: мягкое сжатие светов, прохладная тень на обратной грани. */
    int shadeCol(int base, int lw, int lc, int dir, int t) {
        int lwC = lw > 0 ? (lw * 230) / (lw + 170) : 0;
        int lcC = lc > 0 ? (lc * 210) / (lc + 170) : 0;
        int k = (amb + (lwC * 3 >> 2) + (lcC >> 1)) * dir >> 8;
        int cool = !under && dir < 140 ? (140 - dir) >> 3 : 0;
        int r = toneKnee((((base >> 16) & 255) * k >> 8) + (lwC * 40 >> 8));
        int g = toneKnee((((base >> 8) & 255) * k >> 8) + (lwC * 18 >> 8) + (lcC * 24 >> 8) + (cool >> 1));
        int b = toneKnee(((base & 255) * k >> 8) + (lwC * 3 >> 8) + (lcC * 64 >> 8) + cool);
        if (t <= 0) {
            return r << 16 | g << 8 | b;
        }
        int f = fogCol;
        int u = 256 - t;
        return ((r * u + ((f >> 16) & 255) * t) >> 8) << 16 | ((g * u + ((f >> 8) & 255) * t) >> 8) << 8
            | ((b * u + (f & 255) * t) >> 8);
    }

    /**
     * Плоский кэш узлов сетки (MW+1)*(MH+1) = 57*49 = 2793 слота (по замерам RecTest на 3109c
     * плоская индексация gz*57+gx быстрее масок &31 и не требует проверки ключа коллизии).
     */
    private static final int VW = World.MW + 1, VN = VW * (World.MH + 1);
    private final int[] rVStamp = new int[VN];
    private final int[] rXr = new int[VN], rFs = new int[VN], rFc = new int[VN];
    private final int[] rLStamp = new int[VN], rLh = new int[VN], rL = new int[VN];

    /**
     * Общий свет в узле сетки (gx, gz) на высоте hh: усредняет 4 соседние клетки того же уровня,
     * добавляет непрерывный свет лучины и мягкий туман. Возвращает индекс рампы (0..31 << 12).
     */
    private int cornerLight(int gx, int gz, int hh, boolean cold, int plMul) {
        int slot = gz * VW + gx;
        boolean cacheable = !cold && plMul == 256;
        if (cacheable && rLStamp[slot] == frame && rLh[slot] == hh) {
            return rL[slot];
        }
        int mw = World.MW, mh = World.MH;
        int sw = 0, sc = 0, sa = 0, cnt = 0;
        int[] wh = w.h;
        byte[] wlw = w.lw, wlc = w.lc, wao = w.ao;
        for (int dz = -1; dz <= 0; dz++) {
            int zz = gz + dz;
            if (zz < 0 || zz >= mh) {
                continue;
            }
            int row = zz * mw;
            for (int dx = -1; dx <= 0; dx++) {
                int xx = gx + dx;
                if (xx < 0 || xx >= mw) {
                    continue;
                }
                int ci = row + xx;
                int dh = wh[ci] - hh;
                if (dh <= World.STEP && dh >= -World.STEP) {
                    sw += wlw[ci] & 255;
                    sc += wlc[ci] & 255;
                    sa += wao[ci] & 255;
                    cnt++;
                }
            }
        }
        int lw0, lc0, ao0;
        if (cnt > 0) {
            lw0 = cnt == 4 ? (sw >> 2) : cnt == 2 ? (sw >> 1) : sw / cnt;
            lc0 = cnt == 4 ? (sc >> 2) : cnt == 2 ? (sc >> 1) : sc / cnt;
            ao0 = cnt == 4 ? (sa >> 2) : cnt == 2 ? (sa >> 1) : sa / cnt;
        } else {
            int cx = gx < 0 ? 0 : gx >= mw ? mw - 1 : gx;
            int cz = gz < 0 ? 0 : gz >= mh ? mh - 1 : gz;
            int ci = cz * mw + cx;
            lw0 = wlw[ci] & 255;
            lc0 = wlc[ci] & 255;
            ao0 = wao[ci] & 255;
        }
        int wx0 = gx << 8, wz0 = gz << 8;
        int fog = fogAt(wx0, wz0);
        if (fog >= 256) {
            if (cacheable) {
                rLStamp[slot] = frame;
                rLh[slot] = hh;
                rL[slot] = 0;
            }
            return 0;
        }
        int pl = plMul == 256 ? plLight(wx0, wz0) : ((plLight(wx0, wz0) * plMul) >> 8);
        int lit = cold ? lc0 : (lw0 + pl);
        int boost = lit > 0 ? (lit * 23 * 4096) / (lit + 185) : 0;
        int lv = (8 << 12) + boost;
        if (lv > (31 << 12)) {
            lv = 31 << 12;
        }
        lv = (lv * ao0) >> 8;
        lv = (lv * (256 - fog)) >> 8;
        if (lv < 0) {
            lv = 0;
        } else if (lv > (31 << 12)) {
            lv = 31 << 12;
        }
        if (cacheable) {
            rLStamp[slot] = frame;
            rLh[slot] = hh;
            rL[slot] = lv;
        }
        return lv;
    }

    private static final int PL_R2 = (PL_R * PL_R) >> 8;
    private static final int PL_INV = (256 << 16) / PL_R2;
    /** Брошенные искры светят до 2.5 м (видно пятно издали). */
    static final int DROP_R = 2 * 256 + 128;
    private static final int DROP_R2 = (DROP_R * DROP_R) >> 8;
    private static final int DROP_INV = (256 << 16) / DROP_R2;

    /** Свет лучины ходока в точке (u): 0..PL_I; и тлеющие брошенные искры (если есть), без делений. */
    int plLight(int x, int z) {
        int v = 0;
        int dx = x - plX, dz = z - plZ;
        if (dx < PL_R && dx > -PL_R && dz < PL_R && dz > -PL_R) {
            int d2 = (dx * dx + dz * dz) >> 8;
            if (d2 < PL_R2) {
                int k = 256 - ((d2 * PL_INV) >> 16);
                v = PL_I * k * k >> 16;
            }
        }
        if (dropOn) {
            dx = x - dropX;
            dz = z - dropZ;
            if (dx < DROP_R && dx > -DROP_R && dz < DROP_R && dz > -DROP_R) {
                int d2 = (dx * dx + dz * dz) >> 8;
                if (d2 < DROP_R2) {
                    int k = 256 - ((d2 * DROP_INV) >> 16);
                    v += (150 + (tick & 3) * 12) * k * k >> 16;
                }
            }
        }
        return v;
    }

    private boolean dropOn;
    private int dropX, dropZ;

    // ================= клетка =================

    private final int[] cxr = new int[4], cfs = new int[4], cfc = new int[4];

    /** Пол клетки и её стены там, где сосед ниже. */
    private void cell(int c) {
        int mw = World.MW;
        int cx = c % mw, cz = c / mw;
        int hh = w.h[c];
        if ((w.flag[c] & World.F_HIDE) != 0 && hh > 0) {
            hh = 0;     // закрытая решётка/дверь: пол под ней на уровне 0, саму решётку рисует предмет
        }
        int x0 = cx << 8, z0 = cz << 8;
        // углы клетки через плоский кэш узлов (gz*57+gx): без повторных вращений и масок
        int f0 = frame;
        int[] vs = rVStamp, xr = rXr, fs = rFs, fc = rFc;
        int s0 = cz * VW + cx;
        int s1 = s0 + 1, s2 = s0 + VW + 1, s3 = s0 + VW;
        if (vs[s0] != f0) {
            int dx = x0 - camX, dz = z0 - camZ;
            int fw = (dx * sh + dz * ch) >> 16;
            xr[s0] = (dx * ch - dz * sh) >> 16;
            fs[s0] = fw * sp;
            fc[s0] = fw * cp;
            vs[s0] = f0;
        }
        if (vs[s1] != f0) {
            int dx = x0 + 256 - camX, dz = z0 - camZ;
            int fw = (dx * sh + dz * ch) >> 16;
            xr[s1] = (dx * ch - dz * sh) >> 16;
            fs[s1] = fw * sp;
            fc[s1] = fw * cp;
            vs[s1] = f0;
        }
        if (vs[s2] != f0) {
            int dx = x0 + 256 - camX, dz = z0 + 256 - camZ;
            int fw = (dx * sh + dz * ch) >> 16;
            xr[s2] = (dx * ch - dz * sh) >> 16;
            fs[s2] = fw * sp;
            fc[s2] = fw * cp;
            vs[s2] = f0;
        }
        if (vs[s3] != f0) {
            int dx = x0 - camX, dz = z0 + 256 - camZ;
            int fw = (dx * sh + dz * ch) >> 16;
            xr[s3] = (dx * ch - dz * sh) >> 16;
            fs[s3] = fw * sp;
            fc[s3] = fw * cp;
            vs[s3] = f0;
        }
        cxr[0] = xr[s0]; cfs[0] = fs[s0]; cfc[0] = fc[s0];
        cxr[1] = xr[s1]; cfs[1] = fs[s1]; cfc[1] = fc[s1];
        cxr[2] = xr[s2]; cfs[2] = fs[s2]; cfc[2] = fc[s2];
        cxr[3] = xr[s3]; cfs[3] = fs[s3]; cfc[3] = fc[s3];
        int matId = w.mat[c];
        int mbase = World.MAT[matId];
        int hsh = (cx * 73856093) ^ (cz * 19349663);
        int var = 236 + ((hsh >>> 24) & 31);
        int ccx = x0 + 128, ccz = z0 + 128;
        int depth = (cfc[0] + cfc[2]) >> 17;
        depth -= ((hh - camY) * sp) >> 16;
        int fog = smooth ? -1 : fogAt(ccx, ccz);
        if (hh < camY && merge[c] != f0) {
            int dyCp = (hh - camY) * cp, dySp = (hh - camY) * sp;
            if (smooth) {
                int lcCell = w.lc[c] & 255;
                boolean cold = lcCell > 0 && lcCell > (w.lw[c] & 255) + plLight(ccx, ccz);
                int[] ramp = (cold ? rampC : rampW)[matId * 5];
                if (merge[c] != -f0) {
                    int l0 = cornerLight(cx, cz, hh, cold, 256);
                    int l1 = cornerLight(cx + 1, cz, hh, cold, 256);
                    int l2 = cornerLight(cx + 1, cz + 1, hh, cold, 256);
                    int l3 = cornerLight(cx, cz + 1, hh, cold, 256);
                    vx[0] = cxr[0]; vy[0] = (cfs[0] + dyCp) >> 16; vz[0] = (cfc[0] - dySp) >> 16;
                    vx[1] = cxr[1]; vy[1] = (cfs[1] + dyCp) >> 16; vz[1] = (cfc[1] - dySp) >> 16;
                    vx[2] = cxr[2]; vy[2] = (cfs[2] + dyCp) >> 16; vz[2] = (cfc[2] - dySp) >> 16;
                    vx[3] = cxr[3]; vy[3] = (cfs[3] + dyCp) >> 16; vz[3] = (cfc[3] - dySp) >> 16;
                    vn = 4;
                    int q0 = l0 >> 12;
                    if (q0 == (l1 >> 12) && q0 == (l2 >> 12) && q0 == (l3 >> 12)) {
                        polyD(ramp[q0], 0, nuY, nuZ, (hh - camY) << 14, false, 0);
                    } else {
                        vl[0] = l0; vl[1] = l1; vl[2] = l2; vl[3] = l3;
                        polyGouraud(ramp, 0, nuY, nuZ, (hh - camY) << 14, false, 0);
                    }
                } else {
                    int l0 = cornerLight(cx, cz, hh, cold, 256);
                    int l1 = cornerLight(cx + 1, cz, hh, cold, 256);
                    int l2 = cornerLight(cx + 2, cz, hh, cold, 256);
                    int l3 = cornerLight(cx + 2, cz + 1, hh, cold, 256);
                    int l4 = cornerLight(cx + 2, cz + 2, hh, cold, 256);
                    int l5 = cornerLight(cx + 1, cz + 2, hh, cold, 256);
                    int l6 = cornerLight(cx, cz + 2, hh, cold, 256);
                    int l7 = cornerLight(cx, cz + 1, hh, cold, 256);
                    vertAt(x0, z0, hh);
                    vertAt(x0 + 256, z0, hh);
                    vertAt(x0 + 512, z0, hh);
                    vertAt(x0 + 512, z0 + 256, hh);
                    vertAt(x0 + 512, z0 + 512, hh);
                    vertAt(x0 + 256, z0 + 512, hh);
                    vertAt(x0, z0 + 512, hh);
                    vertAt(x0, z0 + 256, hh);
                    int q0 = l0 >> 12;
                    if (q0 == (l1 >> 12) && q0 == (l2 >> 12) && q0 == (l3 >> 12)
                            && q0 == (l4 >> 12) && q0 == (l5 >> 12) && q0 == (l6 >> 12) && q0 == (l7 >> 12)) {
                        polyD(ramp[q0], 0, nuY, nuZ, (hh - camY) << 14, false, 0);
                    } else {
                        vl[0] = l0; vl[1] = l1; vl[2] = l2; vl[3] = l3;
                        vl[4] = l4; vl[5] = l5; vl[6] = l6; vl[7] = l7;
                        polyGouraud(ramp, 0, nuY, nuZ, (hh - camY) << 14, false, 0);
                    }
                }
            } else {
                int lwv = (w.lw[c] & 255) + plLight(ccx, ccz);
                int col = shadeFace(mbase, lwv, w.lc[c] & 255, 0, var * (w.ao[c] & 255) >> 8, fog);
                if (merge[c] != -f0) {
                    vx[0] = cxr[0]; vy[0] = (cfs[0] + dyCp) >> 16; vz[0] = (cfc[0] - dySp) >> 16;
                    vx[1] = cxr[1]; vy[1] = (cfs[1] + dyCp) >> 16; vz[1] = (cfc[1] - dySp) >> 16;
                    vx[2] = cxr[2]; vy[2] = (cfs[2] + dyCp) >> 16; vz[2] = (cfc[2] - dySp) >> 16;
                    vx[3] = cxr[3]; vy[3] = (cfs[3] + dyCp) >> 16; vz[3] = (cfc[3] - dySp) >> 16;
                    vn = 4;
                } else {
                    vertAt(x0, z0, hh);
                    vertAt(x0 + 256, z0, hh);
                    vertAt(x0 + 512, z0, hh);
                    vertAt(x0 + 512, z0 + 256, hh);
                    vertAt(x0 + 512, z0 + 512, hh);
                    vertAt(x0 + 256, z0 + 512, hh);
                    vertAt(x0, z0 + 512, hh);
                    vertAt(x0, z0 + 256, hh);
                }
                polyD(col, 0, nuY, nuZ, (hh - camY) << 14, false, 0);
            }
        }
        // стены: раннее отсечение по высоте соседа ДО вызова wall() (экономит ~500 вызовов/кадр)
        int[] wh = w.h;
        byte[] wf = w.flag;
        if (camZ < z0 && cz > 0) {
            int ni = c - mw;
            int hn = (wf[ni] & World.F_HIDE) != 0 && wh[ni] > 0 ? 0 : wh[ni];
            if (hn < hh) {
                wall(c, cx, cz, ni, cx, cz - 1, hh, hn, 0, 1, -nzX, -nzY, -nzZ, matId, mbase, var, depth,
                    (camZ - z0) << 14, 1, fog, plZ < z0);
            }
        }
        if (camZ > z0 + 256 && cz + 1 < World.MH) {
            int ni = c + mw;
            int hn = (wf[ni] & World.F_HIDE) != 0 && wh[ni] > 0 ? 0 : wh[ni];
            if (hn < hh) {
                wall(c, cx, cz, ni, cx, cz + 1, hh, hn, 3, 2, nzX, nzY, nzZ, matId, mbase, var, depth,
                    (z0 + 256 - camZ) << 14, 2, fog, plZ > z0 + 256);
            }
        }
        if (camX < x0 && cx > 0) {
            int ni = c - 1;
            int hn = (wf[ni] & World.F_HIDE) != 0 && wh[ni] > 0 ? 0 : wh[ni];
            if (hn < hh) {
                wall(c, cx, cz, ni, cx - 1, cz, hh, hn, 0, 3, -nxX, -nxY, -nxZ, matId, mbase, var, depth,
                    (camX - x0) << 14, 3, fog, plX < x0);
            }
        }
        if (camX > x0 + 256 && cx + 1 < mw) {
            int ni = c + 1;
            int hn = (wf[ni] & World.F_HIDE) != 0 && wh[ni] > 0 ? 0 : wh[ni];
            if (hn < hh) {
                wall(c, cx, cz, ni, cx + 1, cz, hh, hn, 1, 2, nxX, nxY, nxZ, matId, mbase, var, depth,
                    (x0 + 256 - camX) << 14, 4, fog, plX > x0 + 256);
            }
        }
    }

    private void mergeCheck(int c) {
        int mw = World.MW;
        int cx = c % mw, cz = c / mw;
        if ((cx & 1) != 0 || (cz & 1) != 0 || cx + 1 >= mw || cz + 1 >= World.MH) {
            return;
        }
        int c1 = c + 1, c2 = c + mw, c3 = c + mw + 1;
        int[] hs = w.h;
        int hh = hs[c];
        int f = frame;
        if (hh < camY && hs[c1] == hh && hs[c2] == hh && hs[c3] == hh && stamp[c1] == f && stamp[c2] == f
                && stamp[c3] == f && ((w.flag[c] | w.flag[c1] | w.flag[c2] | w.flag[c3]) & World.F_HIDE) == 0
                && merge[c] != f) {
            merge[c] = -f;
            merge[c1] = f;
            merge[c2] = f;
            merge[c3] = f;
        }
    }

    /** Дальше этой глубины (u) пол сливается по 2x2 клетки. */
    static final int LOD_Z = 5 * 256;
    /** Клетка уже покрыта слитым полом соседа в этом кадре. */
    private int[] merge;

    /** Вершина в узле сетки (x, z) на высоте y - через плоский кэш узлов (общие рёбра). */
    private void vertAt(int x, int z, int y) {
        int slot = (z >> 8) * VW + (x >> 8);
        if (rVStamp[slot] != frame) {
            int dx = x - camX, dz = z - camZ;
            int fw = (dx * sh + dz * ch) >> 16;
            rXr[slot] = (dx * ch - dz * sh) >> 16;
            rFs[slot] = fw * sp;
            rFc[slot] = fw * cp;
            rVStamp[slot] = frame;
        }
        int dy = y - camY;
        vx[vn] = rXr[slot];
        vy[vn] = (rFs[slot] + dy * cp) >> 16;
        vz[vn] = (rFc[slot] - dy * sp) >> 16;
        vn++;
    }

    private void wall(int c, int cx, int cz, int ni, int nx, int nz, int hh, int hn, int ka, int kb, int nX, int nY,
            int nZ, int matId, int base, int var, int depth, int dd, int axis, int fog, boolean facePl) {
        int lw = w.lw[ni] & 255;
        int lc = w.lc[ni] & 255;
        int dyHC = (hh - camY) * cp, dyHS = (hh - camY) * sp;
        int dyNC = (hn - camY) * cp, dyNS = (hn - camY) * sp;
        if (smooth && !(matId == World.WOOD && depth < 6 * 256)) {
            int gxa = cx + (ka == 1 || ka == 2 ? 1 : 0), gza = cz + (ka >= 2 ? 1 : 0);
            int gxb = cx + (kb == 1 || kb == 2 ? 1 : 0), gzb = cz + (kb >= 2 ? 1 : 0);
            boolean cold = lc > 0 && lc > lw + plLight((nx << 8) + 128, (nz << 8) + 128);
            int plMul = facePl ? 300 : 128;
            int lba = cornerLight(gxa, gza, hn, cold, plMul);
            int lbb = cornerLight(gxb, gzb, hn, cold, plMul);
            int dh = hh - hn;
            int lta = dh > 512 ? (lba * 7 >> 3) : lba;
            int ltb = dh > 512 ? (lbb * 7 >> 3) : lbb;
            int[] ramp = (cold ? rampC : rampW)[matId * 5 + axis];
            vx[0] = cxr[ka]; vy[0] = (cfs[ka] + dyHC) >> 16; vz[0] = (cfc[ka] - dyHS) >> 16;
            vx[1] = cxr[kb]; vy[1] = (cfs[kb] + dyHC) >> 16; vz[1] = (cfc[kb] - dyHS) >> 16;
            vx[2] = cxr[kb]; vy[2] = (cfs[kb] + dyNC) >> 16; vz[2] = (cfc[kb] - dyNS) >> 16;
            vx[3] = cxr[ka]; vy[3] = (cfs[ka] + dyNC) >> 16; vz[3] = (cfc[ka] - dyNS) >> 16;
            vn = 4;
            int q0 = lta >> 12;
            if (q0 == (ltb >> 12) && q0 == (lba >> 12) && q0 == (lbb >> 12)) {
                polyD(ramp[q0], nX, nY, nZ, dd, false, axis);
            } else {
                vl[0] = lta; vl[1] = ltb; vl[2] = lbb; vl[3] = lba;
                polyGouraud(ramp, nX, nY, nZ, dd, false, axis);
            }
            return;
        }
        int pl = plLight((nx << 8) + 128, (nz << 8) + 128);
        int lwUse = lw + (facePl ? (pl * 5 >> 2) : (pl >> 1));
        if (fog < 0) {
            fog = fogAt((cx << 8) + 128, (cz << 8) + 128);
        }
        int col = shadeFace(base, lwUse, lc, axis, var, fog);
        if (matId == World.WOOD && depth < 6 * 256) {
            // частокол вблизи: два бревна на клетку, второе темнее
            int mx = (cxr[ka] + cxr[kb]) >> 1, mfs = (cfs[ka] + cfs[kb]) >> 1, mfc = (cfc[ka] + cfc[kb]) >> 1;
            int dyH2C = (hh + 2 - camY) * cp, dyH2S = (hh + 2 - camY) * sp;
            int dyN4C = (hn - 4 - camY) * cp, dyN4S = (hn - 4 - camY) * sp;
            vx[0] = cxr[ka]; vy[0] = (cfs[ka] + dyHC) >> 16; vz[0] = (cfc[ka] - dyHS) >> 16;
            vx[1] = mx;      vy[1] = (mfs + dyH2C) >> 16;    vz[1] = (mfc - dyH2S) >> 16;
            vx[2] = mx;      vy[2] = (mfs + dyN4C) >> 16;    vz[2] = (mfc - dyN4S) >> 16;
            vx[3] = cxr[ka]; vy[3] = (cfs[ka] + dyNC) >> 16; vz[3] = (cfc[ka] - dyNS) >> 16;
            vn = 4;
            polyD(col, nX, nY, nZ, dd, false, axis);
            vx[0] = mx;      vy[0] = (mfs + dyH2C) >> 16;    vz[0] = (mfc - dyH2S) >> 16;
            vx[1] = cxr[kb]; vy[1] = (cfs[kb] + dyHC) >> 16; vz[1] = (cfc[kb] - dyHS) >> 16;
            vx[2] = cxr[kb]; vy[2] = (cfs[kb] + dyNC) >> 16; vz[2] = (cfc[kb] - dyNS) >> 16;
            vx[3] = mx;      vy[3] = (mfs + dyN4C) >> 16;    vz[3] = (mfc - dyN4S) >> 16;
            vn = 4;
            polyD(Mth.shade(col, 200), nX, nY, nZ, dd, false, axis);
            return;
        }
        vx[0] = cxr[ka]; vy[0] = (cfs[ka] + dyHC) >> 16; vz[0] = (cfc[ka] - dyHS) >> 16;
        vx[1] = cxr[kb]; vy[1] = (cfs[kb] + dyHC) >> 16; vz[1] = (cfc[kb] - dyHS) >> 16;
        vx[2] = cxr[kb]; vy[2] = (cfs[kb] + dyNC) >> 16; vz[2] = (cfc[kb] - dyNS) >> 16;
        vx[3] = cxr[ka]; vy[3] = (cfs[ka] + dyNC) >> 16; vz[3] = (cfc[ka] - dyNS) >> 16;
        vn = 4;
        polyD(col, nX, nY, nZ, dd, false, axis);
    }

    private final int[] splitA = new int[3];

    /** Вершина посередине ребра стены (для брёвен частокола). */
    private void vmid(int y) {
        int dy = y - camY;
        vx[vn] = splitA[0];
        vy[vn] = (splitA[1] + dy * cp) >> 16;
        vz[vn] = (splitA[2] - dy * sp) >> 16;
        vn++;
    }

    // ================= коробки =================

    /** Рамка части: оси X, Y, Z в камере (2^14) и начало (u). */
    private final int[][] fr = new int[9][9];
    private final int[][] org = new int[9][3];
    /** Свет существа: тёплый, холодный, глубина, белая вспышка, дымка. */
    private int bLw, bLc, bZ, bFlash, bFog;
    /** Направление света на коробки в камере (2^14). */
    private static final int LX = -5900, LY = 12600, LZ = -8700;

    /**
     * Коробка в рамке f/o: центр (cx, cy, cz) и полуразмеры (hx, hy, hz) в осях рамки (u), цвет base.
     * Видимые грани - по знаку n.c (не больше трёх).
     */
    private void box(int[] f, int[] o, int cx, int cy, int cz, int hx, int hy, int hz, int base) {
        // центр в камере
        int ox = o[0] + ((f[0] * cx + f[3] * cy + f[6] * cz) >> 14);
        int oy = o[1] + ((f[1] * cx + f[4] * cy + f[7] * cz) >> 14);
        int oz = o[2] + ((f[2] * cx + f[5] * cy + f[8] * cz) >> 14);
        if (oz < -400 || oz > VIEW + 600) {
            return;
        }
        // полуоси
        int ax = f[0] * hx >> 14, ay = f[1] * hx >> 14, az = f[2] * hx >> 14;
        int bx = f[3] * hy >> 14, by = f[4] * hy >> 14, bz = f[5] * hy >> 14;
        int ex = f[6] * hz >> 14, ey = f[7] * hz >> 14, ez = f[8] * hz >> 14;
        for (int s = -1; s <= 1; s += 2) {
            // грань +-X (отсечение обратной грани ДО вызова face() экономит 50% вызовов)
            int f0 = s * f[0], f1 = s * f[1], f2 = s * f[2];
            int px = ox + s * ax, py = oy + s * ay, pz = oz + s * az;
            if (f0 * px + f1 * py + f2 * pz < 0) {
                face(px, py, pz, bx, by, bz, ex, ey, ez, f0, f1, f2, base);
            }
            // грань +-Y
            f0 = s * f[3]; f1 = s * f[4]; f2 = s * f[5];
            px = ox + s * bx; py = oy + s * by; pz = oz + s * bz;
            if (f0 * px + f1 * py + f2 * pz < 0) {
                face(px, py, pz, ax, ay, az, ex, ey, ez, f0, f1, f2, base);
            }
            // грань +-Z
            f0 = s * f[6]; f1 = s * f[7]; f2 = s * f[8];
            px = ox + s * ex; py = oy + s * ey; pz = oz + s * ez;
            if (f0 * px + f1 * py + f2 * pz < 0) {
                face(px, py, pz, ax, ay, az, bx, by, bz, f0, f1, f2, base);
            }
        }
    }

    /** Грань с центром (px, py, pz) и полуосями p, q; нормаль n (2^14). */
    private void face(int px, int py, int pz, int pxx, int pxy, int pxz, int qxx, int qxy, int qxz, int nx, int ny,
            int nz, int base) {
        vx[0] = px - pxx - qxx; vy[0] = py - pxy - qxy; vz[0] = pz - pxz - qxz;
        vx[1] = px + pxx - qxx; vy[1] = py + pxy - qxy; vz[1] = pz + pxz - qxz;
        vx[2] = px + pxx + qxx; vy[2] = py + pxy + qxy; vz[2] = pz + pxz + qxz;
        vx[3] = px - pxx + qxx; vy[3] = py - pxy + qxy; vz[3] = pz - pxz + qxz;
        vn = 4;
        int dot = (nx * camLx + ny * camLy + nz * camLz) >> 14;
        int dir = 152 + (dot * 108 >> 14);
        int col;
        if (bFlash > 0) {
            col = 0xF0E8E0;
        } else if (bLw < 0) {
            col = base;     // светится сам
        } else {
            col = shadeCol(base, bLw, bLc, dir, bFog);
        }
        polyCore(col, null, nx, ny, nz, nx * vx[0] + ny * vy[0] + nz * vz[0], false, -1);
    }

    /** Рамка ребёнка: R = Rp * L, начало = Op + Rp * j (смещение шарнира, u). */
    private void child(int[] rp, int[] op, int jx, int jy, int jz, int ax, int ay, int az, int[] r, int[] o) {
        // L = Ry(ay) * Rz(az) * Rx(ax): сначала наклон вперёд, потом вбок, потом поворот
        int cx = Mth.cos(ax) >> 2, sx = Mth.sin(ax) >> 2;
        int cz = Mth.cos(az) >> 2, sz = Mth.sin(az) >> 2;
        int cy = Mth.cos(ay) >> 2, sy = Mth.sin(ay) >> 2;
        // Rx: X=(1,0,0), Y=(0,cx,sx), Z=(0,-sx,cx)  (+y наклоняется к +z)
        // затем Rz: (x,y,z) -> (x cz - y sz, x sz + y cz, z)
        // затем Ry: (x,y,z) -> (x cy + z sy, y, -x sy + z cy)
        int l0 = cz, l1 = sz, l2 = 0;                                // X после Rz
        int y0 = -(cx * sz >> 14), y1 = cx * cz >> 14, y2 = sx;     // Y после Rx, Rz
        int z0 = sx * sz >> 14, z1 = -(sx * cz >> 14), z2 = cx;     // Z после Rx, Rz
        int L0 = (l0 * cy + l2 * sy) >> 14, L1 = l1, L2 = (-l0 * sy + l2 * cy) >> 14;
        int L3 = (y0 * cy + y2 * sy) >> 14, L4 = y1, L5 = (-y0 * sy + y2 * cy) >> 14;
        int L6 = (z0 * cy + z2 * sy) >> 14, L7 = z1, L8 = (-z0 * sy + z2 * cy) >> 14;
        for (int i = 0; i < 3; i++) {
            int p0 = rp[i], p1 = rp[3 + i], p2 = rp[6 + i];
            r[i] = (p0 * L0 + p1 * L1 + p2 * L2) >> 14;
            r[3 + i] = (p0 * L3 + p1 * L4 + p2 * L5) >> 14;
            r[6 + i] = (p0 * L6 + p1 * L7 + p2 * L8) >> 14;
            o[i] = op[i] + ((p0 * jx + p1 * jy + p2 * jz) >> 14);
        }
    }

    private final int[] pose = new int[Body.NA];
    private final int[] col = new int[6];

    /** Существо: поза, рамки частей, коробки, тень. */
    private void drawActor(Actor a, Sim s) {
        int ty0 = a.type;
        int sc = Defs.SCALE[ty0];
        if (a.hasLast && a.lastTick == tick && a.lastT == a.t && a.lastCurState == a.state) {
            System.arraycopy(a.last, 0, pose, 0, Body.NA);
        } else {
            Body.pose(a, tick, pose);
            // склейка: первые два шага нового состояния - пополам с прошлой позой (реакции на удар - сразу)
            int st = a.state;
            if (a.hasLast && a.t <= 1 && st != Actor.S_FLINCH && st != Actor.S_STAGGER && st != Actor.S_DEAD
                    && st != Actor.S_ROLL && a.lastState != Actor.S_ROLL && a.lastState != Actor.S_DEAD) {
                int[] l = a.last;
                for (int i = 0; i < Body.NA; i++) {
                    pose[i] = (pose[i] + l[i]) >> 1;
                }
            }
            if (a.t > 1 || !a.hasLast) {
                a.lastState = st;
            }
            System.arraycopy(pose, 0, a.last, 0, Body.NA);
            a.hasLast = true;
            a.lastTick = tick;
            a.lastT = a.t;
            a.lastCurState = st;
        }
        int[] cl = Body.COL[ty0];
        for (int i = 0; i < 6; i++) {
            col[i] = cl[i];
        }
        // замах - оружие светится (жёлтым, у ударов «только перекатом» - красным)
        if (a.state == Actor.S_WIND && ty0 != Defs.PLAYER) {
            boolean red = (Defs.at(a.atk, Defs.FLAGS) & Defs.RED) != 0;
            boolean on = ((a.t >> 1) & 1) == 0;
            col[Body.C_WPN] = red ? (on ? 0xFF3018 : 0xFF9060) : (on ? 0xFFE040 : 0xFF9020);
            if (a.cue > 1) {
                col[Body.C_WPN] = 0xFFFFFF;     // вспышка за 0.44 с до удара
            }
            if (Body.WPN[ty0] == Body.W_NONE) {
                col[Body.C_HEAD] = col[Body.C_WPN];
            }
        }
        if (ty0 == Defs.PLAYER) {
            // лучина мерцает
            col[Body.C_GLOW] = (tick & 2) != 0 ? 0xFFC050 : 0xFF9A30;
        }
        bFlash = a.flash > 0 && (a.flash & 1) == 1 ? 1 : 0;
        int ci = (a.z >> 8) * World.MW + (a.x >> 8);
        bLw = 0;
        bLc = 0;
        if (ci >= 0 && ci < w.lw.length) {
            bLw = w.lw[ci] & 0xFF;
            bLc = w.lc[ci] & 0xFF;
        }
        bLw += ty0 == Defs.PLAYER ? PL_I / 3 : plLight(a.x, a.z);
        if (bLw < 100) {
            bLw = 100;      // существа всегда читаются на тёмном фоне
        }
        toCam(a.x, a.y + 200, a.z);
        bZ = tz;
        bFog = fogAt(a.x, a.z);
        // тень пятном под ногами (прозрачно сеткой)
        if (!ghostMode && (a.state != Actor.S_DEAD || a.deadT < 20)) {
            shadow(a.x, w.standH(a.x, a.z, a.y, 40), a.z, Defs.RAD[ty0] + 20);
        }
        // корень: курс, наклон всего тела
        int hd = a.hd;
        int[] R = fr[0], O = org[0];
        int bp = pose[Body.A_BP];
        int shd = Mth.sin(hd) >> 2, chd = Mth.cos(hd) >> 2;
        int cb = Mth.cos(bp) >> 2, sb = Mth.sin(bp) >> 2;
        // оси модели в мире: вправо (chd, 0, -shd), вверх (0,1,0), вперёд (shd, 0, chd); наклон вокруг правой
        int upX = shd * sb >> 14, upY = cb, upZ = chd * sb >> 14;
        int fwX = shd * cb >> 14, fwY = -sb, fwZ = chd * cb >> 14;
        vecCam(chd, 0, -shd);
        R[0] = ux;
        R[1] = uy;
        R[2] = uz;
        vecCam(upX, upY, upZ);
        R[3] = ux;
        R[4] = uy;
        R[5] = uz;
        vecCam(fwX, fwY, fwZ);
        R[6] = ux;
        R[7] = uy;
        R[8] = uz;
        // масштаб - в оси (коробки и шарниры в единицах модели)
        for (int i = 0; i < 9; i++) {
            R[i] = R[i] * sc >> 4;
        }
        int jx = a.x;
        if (a == s.stopV && s.stop > 0) {
            jx += (tick & 1) != 0 ? 18 : -18;     // цель дрожит в стоп-кадре
        }
        toCam(jx, a.y + (pose[Body.A_DROP] * sc >> 4), a.z);
        O[0] = tx;
        O[1] = ty;
        O[2] = tz;
        if (a.state == Actor.S_ROLL) {
            // кувырок вокруг пояса (y=240 в модели): центр шара остаётся над полом на высоте 240+A_DROP
            int ph = 240;
            O[0] += (vy0(ph) - R[3] * ph) >> 14;
            O[1] += (vy1(ph) - R[4] * ph) >> 14;
            O[2] += (vy2(ph) - R[5] * ph) >> 14;
        }
        if (ty0 == Defs.CRAWL || ty0 == Defs.DOG) {
            quad(a);
            return;
        }
        int[] J = Body.JOINT;
        // туловище, голова, руки, ноги
        child(R, O, J[3], J[4], J[5], pose[Body.A_TP], pose[Body.A_TY], 0, fr[1], org[1]);
        child(fr[1], org[1], J[6], J[7], J[8], pose[Body.A_HP], 0, 0, fr[2], org[2]);
        child(fr[1], org[1], J[9], J[10], J[11], -pose[Body.A_RP], 0, pose[Body.A_RR], fr[3], org[3]);
        child(fr[1], org[1], J[12], J[13], J[14], -pose[Body.A_LP], 0, pose[Body.A_LR], fr[4], org[4]);
        child(R, O, J[15], J[16], J[17], -pose[Body.A_GR], 0, 0, fr[5], org[5]);
        child(R, O, J[18], J[19], J[20], -pose[Body.A_GL], 0, 0, fr[6], org[6]);
        child(fr[3], org[3], J[21], J[22], J[23], -pose[Body.A_WP], 0, 0, fr[7], org[7]);
        child(fr[4], org[4], J[24], J[25], J[26], 0, 0, 0, fr[8], org[8]);
        int[] B = Body.HUMAN;
        for (int i = 0; i < B.length; i += 8) {
            int p = B[i];
            box(fr[p], org[p], B[i + 1], B[i + 2], B[i + 3], B[i + 4], B[i + 5], B[i + 6], col[B[i + 7]]);
        }
        boolean far = bZ > 8 * 256;      // вдали - без мелочей
        if (Body.HOODED[ty0] && !far) {
            int[] hb = Body.HOOD;
            box(fr[2], org[2], hb[1], hb[2], hb[3], hb[4], hb[5], hb[6], col[hb[7]]);
        }
        if (col[Body.C_GLOW] != 0 && !far) {
            int keep = bLw;
            bLw = -1;
            int[] g = Body.GLOW;
            box(fr[1], org[1], g[1], g[2], g[3], g[4], g[5], g[6], col[Body.C_GLOW]);
            bLw = keep;
        }
        if (ty0 == Defs.SHIELD) {
            int[] sb2 = Body.SHIELDBOX;
            box(fr[8], org[8], sb2[1], sb2[2], sb2[3], sb2[4], sb2[5], sb2[6], col[Body.C_TRIM]);
        }
        int wk = ty0 == Defs.PLAYER ? Body.PLAYER_WPN[s.weapon] : Body.WPN[ty0];
        int[] wb = Body.WBOX[wk];
        if (wb[4] > 0) {
            int keep = bLw;
            if (a.state == Actor.S_WIND && ty0 != Defs.PLAYER) {
                bLw = -1;   // замах светится сам, даже в темноте
            }
            box(fr[7], org[7], wb[0], wb[1], wb[2], wb[3], wb[4], wb[5], col[Body.C_WPN]);
            if (wb[10] > 0 && !far) {
                box(fr[7], org[7], wb[6], wb[7], wb[8], wb[9], wb[10], wb[11], col[Body.C_WPN]);
            }
            bLw = keep;
        }
    }

    /** Вертикаль мира (2^14) в камере, умноженная на h и масштаб корня: для поворота вокруг пояса. */
    private int vy0(int h) {
        return 0;
    }

    private int vy1(int h) {
        return nuY * h * Defs.SCALE[0] >> 4;
    }

    private int vy2(int h) {
        return nuZ * h * Defs.SCALE[0] >> 4;
    }

    /** Четвероногое (пёс, шмыга): тело, голова, четыре ноги. */
    private void quad(Actor a) {
        int[] J = Body.QJOINT;
        int[] R = fr[0], O = org[0];
        int tp = pose[Body.A_TP] / 3, hp = pose[Body.A_HP];
        int lg = pose[Body.A_GR], lg2 = pose[Body.A_GL];
        if (a.state == Actor.S_WIND || a.state == Actor.S_ACT) {
            // бросок: присесть на замахе, вытянуть голову в действии
            hp = a.state == Actor.S_WIND ? -20 * Defs.DEG : 25 * Defs.DEG;
            tp = a.state == Actor.S_WIND ? -12 * Defs.DEG : 8 * Defs.DEG;
        }
        child(R, O, J[3], J[4], J[5], tp, 0, 0, fr[1], org[1]);
        child(fr[1], org[1], J[6] - J[3], J[7] - J[4], J[8] - J[5], hp, 0, 0, fr[2], org[2]);
        for (int k = 0; k < 4; k++) {
            int g = (k == 0 || k == 3) ? lg : lg2;
            child(fr[1], org[1], J[9 + k * 3] - J[3], J[10 + k * 3] - J[4], J[11 + k * 3] - J[5], -g, 0, 0,
                fr[3 + k], org[3 + k]);
        }
        int[] B = Body.QUAD;
        for (int i = 0; i < B.length; i += 8) {
            int p = B[i];
            box(fr[p], org[p], B[i + 1], B[i + 2], B[i + 3], B[i + 4], B[i + 5], B[i + 6], col[B[i + 7]]);
        }
    }

    /** Отложенные тени и ореолы: рисуются после всего непрозрачного, чтобы пол их не обрезал. */
    private final int[] shX = new int[16], shY = new int[16], shZ = new int[16], shR = new int[16];
    private int nSh;
    private final int[] hlX = new int[24], hlY = new int[24], hlZ = new int[24], hlR = new int[24], hlC = new int[24];
    private int nHl;

    private void shadow(int x, int y, int z, int r) {
        if (!noFx && !painter && nSh < shX.length) {
            shX[nSh] = x;
            shY[nSh] = y;
            shZ[nSh] = z;
            shR[nSh] = r;
            nSh++;
        }
    }

    /** Тень на полу: в плавном режиме — мягкий 8-угольник (50% затемнение), в пиксельном — сетка. */
    private void drawShadow(int x, int y, int z, int r) {
        int m = mode;
        int yy = y + 5;
        if (smooth) {
            mode = 3;
            int d = r * 7 / 10;
            toCam(x - d, yy, z - r);
            v(tx, ty, tz);
            toCam(x + d, yy, z - r);
            v(tx, ty, tz);
            toCam(x + r, yy, z - d);
            v(tx, ty, tz);
            toCam(x + r, yy, z + d);
            v(tx, ty, tz);
            toCam(x + d, yy, z + r);
            v(tx, ty, tz);
            toCam(x - d, yy, z + r);
            v(tx, ty, tz);
            toCam(x - r, yy, z + d);
            v(tx, ty, tz);
            toCam(x - r, yy, z - d);
            v(tx, ty, tz);
            poly(0, 0, nuY, nuZ, false);
        } else {
            mode = 2;
            ditherPh = 1;
            toCam(x - r, yy, z - r);
            v(tx, ty, tz);
            toCam(x + r, yy, z - r);
            v(tx, ty, tz);
            toCam(x + r, yy, z + r);
            v(tx, ty, tz);
            toCam(x - r, yy, z + r);
            v(tx, ty, tz);
            poly(0x050403, 0, nuY, nuZ, false);
        }
        mode = m;
    }

    // ================= предметы =================

    /** Рамка мира у точки (без поворота): оси мира в камере. */
    private void worldFrame(int x, int y, int z, int rot) {
        int[] R = fr[0], O = org[0];
        int s = Mth.sin(rot) >> 2, c = Mth.cos(rot) >> 2;
        vecCam(c, 0, -s);
        R[0] = ux;
        R[1] = uy;
        R[2] = uz;
        vecCam(0, Body.ONE, 0);
        R[3] = ux;
        R[4] = uy;
        R[5] = uz;
        vecCam(s, 0, c);
        R[6] = ux;
        R[7] = uy;
        R[8] = uz;
        toCam(x, y, z);
        O[0] = tx;
        O[1] = ty;
        O[2] = tz;
        bFlash = 0;
        bZ = tz;
        bFog = fogAt(x, z);
        int ci = (z >> 8) * World.MW + (x >> 8);
        bLw = (ci >= 0 && ci < w.lw.length ? w.lw[ci] & 0xFF : 0) + plLight(x, z);
        bLc = ci >= 0 && ci < w.lc.length ? w.lc[ci] & 0xFF : 0;
    }

    private void wbox(int cx, int cy, int cz, int hx, int hy, int hz, int c) {
        box(fr[0], org[0], cx, cy, cz, hx, hy, hz, c);
    }

    /** Самосветящаяся коробка (пламя, руда, искры). */
    private void gbox(int cx, int cy, int cz, int hx, int hy, int hz, int c) {
        int k = bLw;
        bLw = -1;
        box(fr[0], org[0], cx, cy, cz, hx, hy, hz, c);
        bLw = k;
    }

    private void prop(Sim s, int id) {
        int fl = (tick >> 1) & 3;
        if (id < 3) {
            // светец: железная стойка, чаша, лучина (горит, если зажжён)
            int x = World.REST_X[id] * 256 + 128, z = World.REST_Z[id] * 256 + 128;
            worldFrame(x, w.floorAt(x, z), z, 0);
            wbox(0, 10, 0, 40, 10, 40, 0x3A3632);
            wbox(0, 150, 0, 7, 150, 7, 0x2C2A28);
            wbox(0, 300, 0, 26, 8, 26, 0x4A4038);
            boolean lit = (s.litMask & (1 << id)) != 0;
            if (lit) {
                gbox(0, 340 + fl * 4, 0, 16 + fl * 2, 34 + fl * 4, 16 + fl * 2, fl == 1 ? 0xFFF0A0 : 0xFFC048);
                gbox(0, 318, 0, 22, 9, 22, 0xFF7020);
                halo(x, w.floorAt(x, z) + 350, z, 120, 0xFFB050);
            } else {
                gbox(0, 314, 0, 6, 6, 6, 0x902818);
            }
            return;
        }
        if (id < 40) {
            int i = id - 3;
            int x = World.LIGHTS[i * 5] * 256 + 128, z = World.LIGHTS[i * 5 + 1] * 256 + 128;
            worldFrame(x, w.floorAt(x, z), z, i * 5000);
            if (World.LIGHTS[i * 5 + 4] != 0) {
                // руда: светящиеся кристаллы
                int c = ((tick + i * 3) & 8) != 0 ? 0x70D0FF : 0x48A0E0;
                gbox(-40, 50, 20, 18, 50, 18, c);
                gbox(30, 30, -30, 14, 30, 14, 0x3880C0);
                gbox(10, 70, 50, 10, 70, 10, c);
            } else {
                // факел на треноге
                wbox(0, 190, 0, 7, 190, 7, 0x3C2C1E);
                wbox(0, 380, 0, 16, 12, 16, 0x2C2420);
                int f2 = (tick + i) & 3;
                gbox(0, 420 + f2 * 5, 0, 16 + (f2 & 1) * 4, 34 + f2 * 4, 16, f2 == 2 ? 0xFFE890 : 0xFFA838);
                halo(x, w.floorAt(x, z) + 430, z, 110, 0xFF9A40);
            }
            return;
        }
        if (id < 48) {
            int i = id - 40;
            int x = World.ITEM_X[i] * 256 + 128, z = World.ITEM_Z[i] * 256 + 128;
            int k = World.ITEM_KIND[i];
            int bob = Mth.sin(tick * 2600) >> 11;
            worldFrame(x, w.floorAt(x, z) + 60 + bob, z, tick * 1500);
            int c = (tick & 4) != 0 ? 0xFFF4C0 : 0xD0B060;
            if (k < 4) {
                gbox(0, 0, 0, 8, 8, 70, c);
                gbox(0, 0, -50, 30, 6, 6, c);
            } else if (k == World.IT_FLINT) {
                gbox(0, 0, 0, 24, 18, 24, (tick & 4) != 0 ? 0xE0E8F0 : 0x9098A8);
            } else {
                gbox(0, 10, 0, 22, 30, 22, (tick & 4) != 0 ? 0xFFC040 : 0xC07020);
                gbox(0, 46, 0, 10, 8, 10, 0x6A4A2A);
            }
            return;
        }
        if (id == 48) {
            // свои искры: пульсирующий уголёк и столб искр вверх - видно издали
            int p = Mth.sin(tick * 3000) >> 12;
            worldFrame(s.dropX, s.dropY + 70, s.dropZ, tick * 2000);
            gbox(0, 0, 0, 40 + p, 40 + p, 40 + p, (tick & 2) != 0 ? 0xFFD060 : 0xFF7020);
            halo(s.dropX, s.dropY + 90, s.dropZ, 130, 0xFFB040);
            for (int k = 0; k < 4; k++) {
                int yy = 60 + ((tick * 11 + k * 90) % 360);
                gbox(((k * 37) & 31) - 16, yy, ((k * 53) & 31) - 16, 5, 5, 5, k == 0 ? 0xFFE8A0 : 0xFF9A30);
            }
            return;
        }
        if (id < 52) {
            gate(s, id - 49);
            return;
        }
        if (id >= 55 && id < 55 + Sim.MAXP) {
            int i = id - 55;
            worldFrame(s.prX[i], s.prY[i], s.prZ[i], tick * 4000);
            if (s.prKind[i] == 1) {
                gbox(0, 0, 0, 24, 24, 24, (tick & 2) != 0 ? 0x80E0FF : 0x40A0FF);
            } else {
                wbox(0, 0, 0, 20, 20, 20, 0x8A8070);
            }
            return;
        }
        if (id == 68) {
            // огонь горна
            worldFrame(41 * 256 + 128, 256, 26 * 256 + 128, 0);
            for (int k = -1; k <= 1; k++) {
                int f2 = (tick + k * 5) & 3;
                gbox(k * 220, 30 + f2 * 6, 0, 60, 30 + f2 * 6, 50, f2 == 1 ? 0xFFD060 : 0xFF7A20);
            }
            return;
        }
        if (id == 69) {
            // подъёмник: цепи и ворот
            worldFrame(World.EL_X * 256 + 256, w.elH, World.EL_Z0 * 256 + 256, 0);
            int top = World.EL_TOP + 5 * 256 - w.elH;
            wbox(-200, top / 2, 0, 6, top / 2, 6, 0x4A4A50);
            wbox(200, top / 2, 0, 6, top / 2, 6, 0x4A4A50);
            wbox(0, 60, -180, 30, 60, 20, s.w.elOn ? 0x806040 : 0x503020);
        }
    }

    private void halo(int x, int y, int z, int r, int c) {
        if (!noFx && !painter && nHl < hlX.length) {
            hlX[nHl] = x;
            hlY[nHl] = y;
            hlZ[nHl] = z;
            hlR[nHl] = r;
            hlC[nHl] = c;
            nHl++;
        }
    }

    /** Ореол огня: в плавном режиме — мягкое 2-слойное свечение, в пиксельном — атмосферная сетка. */
    private void drawHalo(int x, int y, int z, int r, int c) {
        toCam(x, y, z);
        if (tz < NEAR + r || tz > VIEW) {
            return;
        }
        int f = fogAt(x, z);
        int fade = 256 - f;
        if (fade <= 16) {
            return;
        }
        int m = mode;
        int rr = r * 2 / 3;
        int cx = tx, cy = ty, cz = tz - 28;
        if (cz < NEAR) {
            return;
        }
        if (smooth) {
            mode = 5;
            int cr = ((c >> 16) & 255) * fade >> 8;
            int cg = ((c >> 8) & 255) * fade >> 8;
            int cb = (c & 255) * fade >> 8;
            int cOut = ((cr >> 3) << 16) | ((cg >> 3) << 8) | (cb >> 3);
            int cIn = ((cr >> 2) << 16) | ((cg >> 2) << 8) | (cb >> 2);
            haloOct(cx, cy, cz, rr, cOut);
            haloOct(cx, cy, cz, rr * 5 / 9, cIn);
        } else {
            mode = 2;
            ditherPh = tick & 1;
            v(cx - rr, cy - rr, cz);
            v(cx + rr, cy - rr, cz);
            v(cx + rr, cy + rr, cz);
            v(cx - rr, cy + rr, cz);
            poly(shadeCol(c, 255, 0, 256, f), 0, 0, -Body.ONE, false);
        }
        mode = m;
    }

    private void haloOct(int cx, int cy, int cz, int r, int col) {
        int d = r * 7 / 10;
        v(cx - d, cy - r, cz);
        v(cx + d, cy - r, cz);
        v(cx + r, cy - d, cz);
        v(cx + r, cy + d, cz);
        v(cx + d, cy + r, cz);
        v(cx - d, cy + r, cz);
        v(cx - r, cy + d, cz);
        v(cx - r, cy - d, cz);
        poly(col, 0, 0, -Body.ONE, false);
    }

    /** Решётка (прутья) или дверь на засове. */
    private void gate(Sim s, int g) {
        int ax = World.GATE[g * 4], az = World.GATE[g * 4 + 1], bx = World.GATE[g * 4 + 2], bz = World.GATE[g * 4 + 3];
        int x = (ax + bx) * 128 + 128, z = (az + bz) * 128 + 128;
        boolean alongX = az == bz;
        worldFrame(x, w.floorAt(x - (alongX ? 0 : 256), z - (alongX ? 256 : 0)), z, alongX ? 0 : 16384);
        if (g == 1) {
            // дверь: доски и засов
            wbox(0, 384, 0, 256, 384, 30, 0x5A4028);
            wbox(0, 384, -40, 250, 22, 10, 0x2A2420);
            return;
        }
        for (int k = -5; k <= 5; k++) {
            wbox(k * 46, 384, 0, 7, 384, 7, 0x3A3A42);
        }
        wbox(0, 600, 0, 256, 10, 9, 0x34343C);
        wbox(0, 250, 0, 256, 10, 9, 0x34343C);
    }

    /** Пепельная завеса: две полосы прозрачной ряби, искры ползут вверх. */
    private void curtain(int f) {
        int ax = World.FOG[f * 6], az = World.FOG[f * 6 + 1];
        int ddx = World.FOG[f * 6 + 4];
        int m = mode;
        mode = 2;
        int x0, z0, x1, z1;
        if (ddx == 0) {
            x0 = ax * 256;
            x1 = x0 + 512;
            z0 = az * 256 + 128;
            z1 = z0;
        } else {
            x0 = ax * 256 + 128;
            x1 = x0;
            z0 = az * 256;
            z1 = z0 + 512;
        }
        int y0 = w.floorAt(x0 + (x1 - x0) / 4, z0 + (z1 - z0) / 4);
        for (int band = 0; band < 6; band++) {
            int ya = y0 + band * 160, yb = ya + 160;
            ditherPh = (band + (tick >> 1)) & 1;
            int c = ((band + (tick >> 2)) % 3) == 0 ? 0xC05030 : ((band + (tick >> 2)) % 3) == 1 ? 0x8A8078
                : 0x605854;
            c = shadeCol(c, 200, 0, 256, fogAt((x0 + x1) >> 1, (z0 + z1) >> 1));
            toCam(x0, ya, z0);
            v(tx, ty, tz);
            toCam(x1, ya, z1);
            v(tx, ty, tz);
            toCam(x1, yb, z1);
            v(tx, ty, tz);
            toCam(x0, yb, z0);
            v(tx, ty, tz);
            int nx = ddx == 0 ? nzX : nxX, ny = ddx == 0 ? nzY : nxY, nz = ddx == 0 ? nzZ : nxZ;
            poly(c, nx, ny, nz, true);
        }
        mode = m;
    }

    /** Волна набата: кольцо на земле сеткой. */
    private void ring(Sim s) {
        int m = mode;
        mode = 2;
        ditherPh = tick & 1;
        int r0 = s.ringR - 70, r1 = s.ringR + 70;
        int y = s.ringY + 8;
        for (int k = 0; k < 20; k++) {
            int a0 = k * 3277, a1 = a0 + 3277;
            int s0 = Mth.sin(a0), c0 = Mth.cos(a0), s1 = Mth.sin(a1), c1 = Mth.cos(a1);
            toCam(s.ringX + (s0 * r0 >> 16), y, s.ringZ + (c0 * r0 >> 16));
            v(tx, ty, tz);
            toCam(s.ringX + (s1 * r0 >> 16), y, s.ringZ + (c1 * r0 >> 16));
            v(tx, ty, tz);
            toCam(s.ringX + (s1 * r1 >> 16), y, s.ringZ + (c1 * r1 >> 16));
            v(tx, ty, tz);
            toCam(s.ringX + (s0 * r1 >> 16), y, s.ringZ + (c0 * r1 >> 16));
            v(tx, ty, tz);
            poly((tick & 2) != 0 ? 0xFFB040 : 0xFF6020, 0, nuY, nuZ, true);
        }
        mode = m;
    }

    /** Отпечаток кадра. */
    String crc() {
        return Crc.text(Crc.ints(0xFFFFFFFF, fb, 0, fb.length), fb.length * 4);
    }
}
