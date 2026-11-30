package games.factory;

import javax.microedition.lcdui.Graphics;

import games.Crc;

/**
 * 3D-вид «Цеха»: камера летает вокруг курсора, цех - макет из коробок с плоской заливкой. Свой
 * растеризатор в массив int (один drawRGB на кадр), только целые числа: синусы 16.16 из таблицы
 * (она считается без float), одно деление на вершину.
 *
 * Мир: x - на восток, z - на юг (как y карты), y - вверх; клетка = 32 единицы.
 *
 * Кадр (второй вариант вида: дымка, свет, тени, дым):
 * 1. фон по строкам: над горизонтом - небо градиентом, ниже - цвет дымки;
 * 2. земля - только клетки, которые попадают в кадр и ближе полного тумана (трапеция под
 *    камерой, а не квадрат вокруг курсора); туман у земли считается по строке экрана: глубина
 *    точки плоскости земли зависит только от строки, поэтому даль плавно уходит в дымку;
 * 3. тени зданий на земле (солнце с запада-юго-запада): шестиугольник - след коробки,
 *    вытянутый от солнца; пиксель затемняется один раз (метка в старшем байте);
 * 4. здания, скалы, предметы - художником по клеткам: клетки с вещами сортируются по убыванию
 *    «манхэттенского» расстояния от точки под глазом. Для коробок, стоящих каждая в своей клетке,
 *    этого хватает: луч от глаза к клетке проходит только через клетки, которые ближе по обеим
 *    осям, - они рисуются позже и закрывают её. Z-буфер не нужен. Земля плоская и ниже всего,
 *    поэтому её можно рисовать раньше и в любом порядке;
 * 5. дым из труб работающих печей - полупрозрачные круги (смешивание с фоном), рамка курсора.
 *
 * Свет: солнце (тёплое) + рассеянный свет неба (холодный), по нормали грани; для каждого цвета
 * заранее посчитаны 5 граней x 16 ступеней тумана (таблица COLF).
 *
 * Тот же обход умеет вместо рисования складывать многоугольники в массивы (collect) - их
 * рисует M3gView через M3G, если он есть в телефоне. Свет и туман у M3G - в цветах вершин.
 */
final class View3D implements Scene3D {
    static final int CELL = 32;
    /** Угол: 1024 на оборот. */
    static final int ANG = 1024;
    private static final int[] SIN = sinTable();

    // камера
    int yaw = 80, pitch = 150, zoom = 1;
    static final int PITCH_MIN = 60, PITCH_MAX = 236, ZOOMS = 3;
    static final int[] DIST = {200, 290, 420};
    /** Туман по глубине: начало и полная дымка - в клетках дальше цели. */
    private static final int[] FOG_NEAR = {3, 4, 5}, FOG_FAR = {11, 13, 15};
    static final int FOCAL = 112;
    /** Окно клеток вокруг цели не больше ±MAXR. */
    static final int MAXR = 20, MAXN = 2 * MAXR + 1;
    /** Ступени тумана: 0 - чисто, NF-1 - сплошная дымка. */
    static final int NF = 16;
    /** Не дальше этих ступеней: мелкие детали, тени, дым. */
    private static final int LOD_DETAIL = 9, LOD_SHADOW = 12, LOD_SMOKE = 11,
        LOD_NEAR = 4, LOD_ITEM = 6;

    /** Время для дыма и покачивания предметов, мс (в самопроверке - 0, кадр тот же). */
    int anim;
    /** Призрак здания для стройки в 3D (0 - нет; в самопроверке 0). */
    int ghostType, ghostDir;
    boolean ghostOk;
    /** Рамка чертежа в 3D в клетках от цели (bpW == 0 - нет). */
    int bpX, bpY, bpW, bpH;

    final int w, h;
    final int[] fb;
    /** Статистика последнего кадра: залитые многоугольники, пиксели, клетки земли. */
    int polys, pixels, cells;
    /** Из них: земля, тени; клеток с вещами. */
    int polysGround, polysShadow, things;

    View3D(int w, int h) {
        this.w = w;
        this.h = h;
        fb = new int[w * h];
        left = new int[h];
        right = new int[h];
        rowOff = new int[h];
        rowSa = new int[h];
        rowSb = new int[h];
        rowTint = new int[h];
        order = new int[MAXN * MAXN];
        int g = (MAXN + 1) * (MAXN + 1);
        gx = new int[g];
        gy = new int[g];
        gs = new int[g];
    }

    // ================= таблица синусов без float =================

    /**
     * sin для 0..1023 в 16.16. Рекуррентно: s[n+1] = 2cos(d) s[n] - s[n-1], d = 2пи/1024, в long
     * с 30 битами дроби; 2cos(d) и sin(d) записаны константами. Только целые - на любой машине
     * таблица одна и та же (от неё зависит отпечаток кадра в самопроверке).
     */
    private static int[] sinTable() {
        int[] t = new int[ANG];
        long k = 2147443222L;   // round(2 * cos(2пи/1024) * 2^30)
        int q = ANG / 4;
        long[] s = new long[q + 1];
        s[1] = 6588356L;        // round(sin(2пи/1024) * 2^30)
        for (int i = 2; i <= q; i++) {
            s[i] = ((k * s[i - 1]) >> 30) - s[i - 2];
        }
        for (int i = 0; i <= q; i++) {
            int v = i == q ? 65536 : (int) ((s[i] + (1 << 13)) >> 14);
            t[i] = v;
            t[ANG / 2 - i] = v;
        }
        for (int i = 1; i < ANG / 2; i++) {
            t[ANG / 2 + i] = -t[i];
        }
        return t;
    }

    static int sin(int a) {
        return SIN[a & (ANG - 1)];
    }

    static int cos(int a) {
        return SIN[(a + ANG / 4) & (ANG - 1)];
    }

    // ================= материалы, свет, туман =================

    /** Материалы; у каждого 5 граней: верх, юг, запад, восток, север. */
    static final int M_GRASS = 0, M_GRASS2 = 1, M_ORE = 2, M_ROCK = 7, M_WATER = 8, M_BELT = 9, M_ARROW = 10,
        M_DRILL = 11, M_DARK = 12, M_FURN = 13, M_GLOW = 14, M_CHEST = 15, M_ASM = 16, M_SPLIT = 17,
        M_HUB = 18, M_ROOF = 19, M_CHUTE = 20, M_DIRT = 21, M_BRICK = 22, M_WHITE = 23, M_CUR = 24, M_ITEM = 25,
        M_WASTE = 37, M_GRASS3 = 38, M_GRASS4 = 39, M_GEN = 40, M_SOLAR = 41, M_BATT = 42, M_POLE = 43, M_CTRL = 44;
    private static final int[] MAT = {
        0x4C7E34, 0x426F2C,
        0, 0x7C8AA4, 0xB06A3A, 0x2C2C34, 0xA89C84,   // M_ORE + номер руды 1..4
        0x76706A, 0x2E62A4, 0x3A3E46, 0xB0B6C0,
        0xD89E28, 0x3A3C40, 0xA04630, 0xFFA030, 0x9E6830, 0x4A72AA, 0x8068B0,
        0x6E7A88, 0xF0BC30, 0xF0D040, 0x5A4026, 0x6A2A1C, 0xF0ECF8, 0xFFFF60,
        // M_ITEM + предмет 1..11
        0, 0x8C9CB8, 0xC8743A, 0x303038, 0xA49C8C, 0xC8D0DC, 0xF08C4C, 0xC0482E, 0x9AA0A8, 0xF8C040,
        0x2EA040, 0x3C64D0,
        // за краем карты - пустошь
        0x5E5648,
        // клетки шахматки дальше от курсора - ближе к траве
        0x46752F, 0x497A32,
        // энергосеть и контроллер
        0x606874, 0x2268C8, 0x389858, 0x788290, 0x2E6E58,
    };
    /**
     * Свет по граням (верх, юг, запад, восток, север), множители R, G, B в 1/256. Солнце светит
     * с запада-юго-запада, невысоко: L = (-2, 2.2, 1)/|L|, cos к верху 0,70, к западу 0,64, к югу 0,32,
     * к востоку и северу 0. Цвет = материал * (небо + солнце * cos); небо холодное (0,42 0,46 0,58),
     * стенам его достаётся 0,85 от верха; солнце тёплое (0,74 0,66 0,50). Восток чуть светлее
     * севера - отсвет от земли. Тень от высоты H ложится на (0,9 H, -0,45 H) - на восток-северо-восток.
     */
    private static final int[] LR = {244, 152, 213, 102, 91}, LG = {239, 154, 208, 110, 100},
        LB = {239, 167, 207, 136, 126};
    /** Дымка у горизонта и небо в зените. */
    static final int FOG = 0xA8BCCC, SKY_TOP = 0x2A5C9C;
    /** Число цветов на ступень тумана. */
    static final int NC = MAT.length * 5;
    /** Цвет грани с туманом: COLF[ступень * NC + материал * 5 + грань]. */
    static final int[] COLF = new int[NF * NC];
    /** Цвет дыма по ступени тумана. */
    private static final int[] PUFF = new int[NF];
    /** Полуширина круга радиуса r на строке dy: DISC[r * 16 + dy]. */
    private static final int[] DISC = new int[16 * 16];
    /** Покачивание предмета на ленте, единицы (период 16 шагов по 64 мс). */
    private static final int[] BOB = {0, 0, 1, 1, 2, 2, 2, 2, 1, 1, 0, 0, 0, 0, 0, 0};

    static {
        for (int m = 0; m < MAT.length; m++) {
            int c = MAT[m];
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            for (int f = 0; f < 5; f++) {
                int lr = Math.min(255, r * LR[f] >> 8), lg = Math.min(255, g * LG[f] >> 8),
                    lb = Math.min(255, b * LB[f] >> 8);
                int lit = lr << 16 | lg << 8 | lb;
                for (int l = 0; l < NF; l++) {
                    COLF[l * NC + m * 5 + f] = mix(lit, FOG, l * 256 / (NF - 1));
                }
            }
        }
        for (int l = 0; l < NF; l++) {
            PUFF[l] = mix(0xE2E4E8, FOG, l * 256 / (NF - 1));
        }
        for (int r = 1; r < 16; r++) {
            for (int dy = 0; dy <= r; dy++) {
                int x = 0;
                while ((x + 1) * (x + 1) + dy * dy <= r * r + r) {
                    x++;
                }
                DISC[r * 16 + dy] = x;
            }
        }
    }

    private static int mix(int a, int b, int t) {
        int r = (((a >> 16) & 0xFF) * (256 - t) + ((b >> 16) & 0xFF) * t) >> 8;
        int g = (((a >> 8) & 0xFF) * (256 - t) + ((b >> 8) & 0xFF) * t) >> 8;
        int bl = ((a & 0xFF) * (256 - t) + (b & 0xFF) * t) >> 8;
        return r << 16 | g << 8 | bl;
    }

    // ================= камера и проекция =================

    private int ca, sa, cp, sp, dist, dist16, cx16, cy16;
    /** Точка под глазом камеры и высота глаза (относительно цели, в единицах). */
    int ex, ez, ey;
    /** Туман: глубина начала и полной дымки (единицы). */
    private int fog0, fog1, fogK;
    // проекция последней вершины
    private int px, py, pq;
    private boolean pOk;

    /** Центр проекции по вертикали (пиксели от верха окна). */
    int centerY() {
        return h / 2;
    }

    void setup() {
        ca = cos(yaw);
        sa = sin(yaw);
        cp = cos(pitch);
        sp = sin(pitch);
        int d = DIST[zoom];
        dist = d;
        dist16 = d << 4;
        cx16 = (w / 2) << 4;
        cy16 = centerY() << 4;
        int dh = (d * cp) >> 16;
        // вперёд (на цель) = (sin, -cos); глаз - позади цели и выше
        ex = -((sa * dh) >> 16);
        ez = (ca * dh) >> 16;
        ey = (d * sp) >> 16;
        fog0 = d + FOG_NEAR[zoom] * CELL;
        fog1 = d + FOG_FAR[zoom] * CELL;
        fogK = ((NF - 1) << 16) / (fog1 - fog0);
    }

    /** Ступень тумана для глубины z. */
    private int fogLevel(int z) {
        if (z <= fog0) {
            return 0;
        }
        if (z >= fog1) {
            return NF - 1;
        }
        return ((z - fog0) * fogK) >> 16;
    }

    /** Проекция точки (dx, dy, dz) относительно цели: экран в 1/16 пикселя -> px, py; pOk - перед камерой. */
    private void proj(int dx, int dy, int dz) {
        int x = (dx * ca + dz * sa) >> 12;          // вправо, 1/16 единицы
        int f = (dx * sa - dz * ca) >> 12;          // вперёд по горизонтали
        int dy16 = dy << 4;
        int y = (f * sp + dy16 * cp) >> 16;         // вверх на экране
        int z = dist16 + ((f * cp - dy16 * sp) >> 16);
        if (z < 24 << 4) {
            pOk = false;
            return;
        }
        pOk = true;
        int q = (FOCAL << 18) / z;                  // FOCAL * 16 * 2^14 / z
        pq = q;
        px = cx16 + ((x * q) >> 14);
        py = cy16 - ((y * q) >> 14);
    }

    // ================= многоугольник: растеризация или сбор =================

    private final int[] left, right;
    private final int[] qx = new int[2 * MAXN + 4], qy = new int[2 * MAXN + 4], rx = new int[4], ry = new int[4], rz = new int[4];
    private int qn;
    private boolean qOk;
    /** Строки последнего scan(): [sy0, sy1). */
    private int sy0, sy1;

    /** Сбор для M3G: позиции (short x3) и цвета (byte x3) по 4 вершины на четырёхугольник. */
    boolean collect;
    short[] cpos;
    byte[] ccol;
    int cq, cmax;

    private void begin() {
        qn = 0;
        qOk = true;
    }

    private void vtx(int dx, int dy, int dz) {
        if (collect) {
            rx[qn] = dx;
            ry[qn] = dy;
            rz[qn] = dz;
            qn++;
            return;
        }
        // та же проекция, что proj(), без вызовов (вызов метода на телефоне ~0,5 мкс)
        int n = qn;
        qn = n + 1;
        int x = (dx * ca + dz * sa) >> 12;
        int f = (dx * sa - dz * ca) >> 12;
        int dy16 = dy << 4;
        int z = dist16 + ((f * cp - dy16 * sp) >> 16);
        if (z < 24 << 4) {
            qOk = false;
            return;
        }
        int q = (FOCAL << 18) / z;
        int sx = cx16 + ((x * q) >> 14), sy = cy16 - ((((f * sp + dy16 * cp) >> 16) * q) >> 14);
        qx[n] = sx < -32000 ? -32000 : sx > 32000 ? 32000 : sx;
        qy[n] = sy < -32000 ? -32000 : sy > 32000 ? 32000 : sy;
    }

    // углы коробки на экране (0-3 верх, 4-7 низ) и маска углов перед камерой
    private final int[] bxs = new int[8], bys = new int[8];
    private int bok;

    private void corner(int i, int dx, int dy, int dz) {
        int x = (dx * ca + dz * sa) >> 12;
        int f = (dx * sa - dz * ca) >> 12;
        int dy16 = dy << 4;
        int z = dist16 + ((f * cp - dy16 * sp) >> 16);
        if (z < 24 << 4) {
            return;
        }
        bok |= 1 << i;
        int q = (FOCAL << 18) / z;
        int sx = cx16 + ((x * q) >> 14), sy = cy16 - ((((f * sp + dy16 * cp) >> 16) * q) >> 14);
        bxs[i] = sx < -32000 ? -32000 : sx > 32000 ? 32000 : sx;
        bys[i] = sy < -32000 ? -32000 : sy > 32000 ? 32000 : sy;
    }

    /** Грань коробки по четырём углам. */
    private void face(int a, int b, int c, int d, int col) {
        int[] xs = bxs, ys = bys;
        qx[0] = xs[a];
        qy[0] = ys[a];
        qx[1] = xs[b];
        qy[1] = ys[b];
        qx[2] = xs[c];
        qy[2] = ys[c];
        qx[3] = xs[d];
        qy[3] = ys[d];
        qn = 4;
        int m = bok;
        qOk = ((m >> a) & (m >> b) & (m >> c) & (m >> d) & 1) != 0;
        raster(col);
    }

    private void fill(int c) {
        if (collect) {
            emit(c);
        } else {
            raster(c);
        }
    }

    /** Четырёхугольник (или треугольник с повтором вершины) в массивы - порядок полосы 0, 1, 3, 2. */
    private void emit(int c) {
        if (cq >= cmax || qn < 3) {
            return;
        }
        int o = cq * 12;
        int[] ord = qn == 4 ? STRIP4 : STRIP3;
        byte r = (byte) (c >> 16), g = (byte) (c >> 8), b = (byte) c;
        for (int k = 0; k < 4; k++) {
            int v = ord[k];
            cpos[o] = (short) rx[v];
            cpos[o + 1] = (short) ry[v];
            cpos[o + 2] = (short) rz[v];
            ccol[o] = r;
            ccol[o + 1] = g;
            ccol[o + 2] = b;
            o += 3;
        }
        cq++;
    }

    private static final int[] STRIP4 = {0, 1, 3, 2}, STRIP3 = {0, 1, 2, 2};

    /**
     * Границы строк выпуклого многоугольника (вершины в 1/16 пикселя) -> left/right (x в 1/16
     * пикселя с 12 битами дроби) для строк [sy0, sy1). false - ни одной строки.
     */
    private boolean scan() {
        if (!qOk || qn < 3) {
            return false;
        }
        int minY = qy[0], maxY = qy[0];
        for (int i = 1; i < qn; i++) {
            if (qy[i] < minY) {
                minY = qy[i];
            }
            if (qy[i] > maxY) {
                maxY = qy[i];
            }
        }
        int y0 = (minY + 7) >> 4;          // первая строка с центром y*16+8 >= minY
        int y1 = (maxY + 7) >> 4;          // строки с центром < maxY
        if (y0 < 0) {
            y0 = 0;
        }
        if (y1 > h) {
            y1 = h;
        }
        if (y0 >= y1) {
            return false;
        }
        int[] lf = left, rt = right;
        for (int y = y0; y < y1; y++) {
            lf[y] = Integer.MAX_VALUE;
            rt[y] = Integer.MIN_VALUE;
        }
        for (int i = 0, j = qn - 1; i < qn; j = i++) {
            int xa = qx[j], ya = qy[j], xb = qx[i], yb = qy[i];
            if (ya == yb) {
                continue;
            }
            if (ya > yb) {
                int t = xa;
                xa = xb;
                xb = t;
                t = ya;
                ya = yb;
                yb = t;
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
            int slope = ((xb - xa) << 12) / (yb - ya);
            int x = (xa << 12) + (ea * 16 + 8 - ya) * slope;
            int step = slope << 4;
            for (int y = ea; y < eb; y++) {
                if (x < lf[y]) {
                    lf[y] = x;
                }
                if (x > rt[y]) {
                    rt[y] = x;
                }
                x += step;
            }
        }
        sy0 = y0;
        sy1 = y1;
        scanL = lf;
        scanR = rt;
        return true;
    }

    /** Левая и правая границы строк после scan() или scanFast(). */
    private int[] scanL, scanR;

    /**
     * Быстрый вариант scan() для выпуклых многоугольников (грани, стрелки, тени): ребро вниз
     * пишет в один массив, ребро вверх - в другой, без очистки и сравнений. Замкнутый контур
     * пересекает каждую строку своего диапазона хотя бы раз вниз и раз вверх, поэтому старых
     * значений не остаётся; какой из массивов левый - видно по средней строке.
     */
    private boolean scanFast() {
        if (!qOk || qn < 3) {
            return false;
        }
        int[] xs = qx, ys = qy;
        int n = qn;
        int minY = ys[0], maxY = ys[0];
        for (int i = 1; i < n; i++) {
            int v = ys[i];
            if (v < minY) {
                minY = v;
            } else if (v > maxY) {
                maxY = v;
            }
        }
        int y0 = (minY + 7) >> 4, y1 = (maxY + 7) >> 4;
        if (y0 < 0) {
            y0 = 0;
        }
        if (y1 > h) {
            y1 = h;
        }
        if (y0 >= y1) {
            return false;
        }
        int[] dn = left, up = right;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int xa = xs[j], ya = ys[j], xb = xs[i], yb = ys[i];
            int[] dst;
            if (ya < yb) {
                dst = dn;
            } else if (ya > yb) {
                dst = up;
                int t = xa;
                xa = xb;
                xb = t;
                t = ya;
                ya = yb;
                yb = t;
            } else {
                continue;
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
            int slope = ((xb - xa) << 12) / (yb - ya);
            int x = (xa << 12) + (ea * 16 + 8 - ya) * slope;
            int step = slope << 4;
            for (int y = ea; y < eb; y++) {
                dst[y] = x;
                x += step;
            }
        }
        int ym = (y0 + y1) >> 1;
        if (dn[ym] <= up[ym]) {
            scanL = dn;
            scanR = up;
        } else {
            scanL = up;
            scanR = dn;
        }
        sy0 = y0;
        sy1 = y1;
        return true;
    }

    private static final int HALF = 8 << 12, ONE = (16 << 12) - 1;

    /** Залить выпуклый многоугольник цветом c. Закрашиваются пиксели, чей центр внутри. */
    private void raster(int c) {
        if (!scanFast()) {
            return;
        }
        polys++;
        int[] f = fb, lf = scanL, rt = scanR;
        int ww = w;
        for (int y = sy0; y < sy1; y++) {
            int l = lf[y], r = rt[y];
            int a = (l - HALF + ONE) >> 16, b = (r - HALF + ONE) >> 16;
            if (a < 0) {
                a = 0;
            }
            if (b > ww) {
                b = ww;
            }
            if (a >= b) {
                continue;
            }
            int p = y * ww + a, e = y * ww + b;
            pixels += e - p;
            int e4 = e - 3;
            while (p < e4) {
                f[p] = c;
                f[p + 1] = c;
                f[p + 2] = c;
                f[p + 3] = c;
                p += 4;
            }
            while (p < e) {
                f[p++] = c;
            }
        }
    }

    /** Метка «уже в тени» в старшем байте пикселя (drawRGB без альфы её не видит). */
    private static final int SHADOWED = 0x1000000;

    /** Тень: затемнить пиксели многоугольника (сила - по туману строки), каждый не больше раза. */
    private void rasterShadow() {
        if (!scanFast()) {
            return;
        }
        polys++;
        int[] f = fb, lf = scanL, rt = scanR;
        int ww = w;
        for (int y = sy0; y < sy1; y++) {
            int sa1 = rowSa[y];
            if (sa1 == 0) {
                continue;
            }
            int l = lf[y], r = rt[y];
            int a = (l - HALF + ONE) >> 16, b = (r - HALF + ONE) >> 16;
            if (a < 0) {
                a = 0;
            }
            if (b > ww) {
                b = ww;
            }
            if (a >= b) {
                continue;
            }
            int ma = MASK[sa1], sb1 = rowSb[y], mb = MASK[sb1], tint = rowTint[y] | SHADOWED;
            int p = y * ww + a, e = y * ww + b;
            for (; p < e; p++) {
                int c = f[p];
                if (c < SHADOWED) {
                    f[p] = c - ((c >> sa1) & ma) - ((c >> sb1) & mb) + tint;
                }
            }
        }
    }

    /** Маска канала после сдвига на s (s = 31 - «нет второго слагаемого»). */
    private static final int[] MASK = new int[32];

    static {
        for (int s = 1; s < 8; s++) {
            int m = 0xFF >> s;
            MASK[s] = m << 16 | m << 8 | m;
        }
    }

    /** Полупрозрачный круг дыма радиуса r пикселей с центром (cx, cy): half - смесь 1:1, иначе 1:3. */
    private void puff(int cx, int cy, int r, int c, boolean half) {
        if (r > 15) {
            r = 15;
        }
        int[] f = fb;
        int ww = w;
        int ch = (c & 0xFEFEFE) >> 1, cq4 = (c >> 2) & 0x3F3F3F;
        for (int dy = -r; dy <= r; dy++) {
            int y = cy + dy;
            if (y < 0 || y >= h) {
                continue;
            }
            int hw = DISC[r * 16 + (dy < 0 ? -dy : dy)];
            int a = cx - hw, b = cx + hw + 1;
            if (a < 0) {
                a = 0;
            }
            if (b > ww) {
                b = ww;
            }
            int p = y * ww + a, e = y * ww + b;
            if (half) {
                for (; p < e; p++) {
                    f[p] = ((f[p] & 0xFEFEFE) >> 1) + ch;
                }
            } else {
                for (; p < e; p++) {
                    int d = f[p] & 0xFFFFFF;
                    f[p] = d - ((d >> 2) & 0x3F3F3F) + cq4;
                }
            }
        }
    }

    private void line(int x0, int y0, int x1, int y1, int c) {
        x0 >>= 4;
        y0 >>= 4;
        x1 >>= 4;
        y1 >>= 4;
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        for (int n = 0; n < 600; n++) {
            if (x0 >= 0 && y0 >= 0 && x0 < w && y0 < h) {
                fb[y0 * w + x0] = c;
            }
            if (x0 == x1 && y0 == y1) {
                return;
            }
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                x0 += sx;
            }
            if (e2 <= dx) {
                err += dx;
                y0 += sy;
            }
        }
    }

    // ================= примитивы сцены =================

    /** Смещение текущей клетки в COLF (ступень тумана * NC). */
    private int fo;

    /** Коробка [x0,x1] x [y0,y1] x [z0,z1] (относительно цели): видимые боковые грани, потом верх. */
    private void box(int x0, int z0, int x1, int z1, int y0, int y1, int m) {
        int base = fo + m * 5;
        if (!collect) {
            // 4 угла верха и только нужные углы низа: 5-7 проекций вместо 12
            boolean n = ez < z0, s = ez > z1, wv = ex < x0, e = ex > x1;
            bok = 0;
            corner(0, x0, y1, z0);
            corner(1, x1, y1, z0);
            corner(2, x1, y1, z1);
            corner(3, x0, y1, z1);
            if (n || wv) {
                corner(4, x0, y0, z0);
            }
            if (n || e) {
                corner(5, x1, y0, z0);
            }
            if (s || e) {
                corner(6, x1, y0, z1);
            }
            if (s || wv) {
                corner(7, x0, y0, z1);
            }
            if (n) {
                face(4, 5, 1, 0, COLF[base + 4]);
            } else if (s) {
                face(7, 6, 2, 3, COLF[base + 1]);
            }
            if (wv) {
                face(4, 7, 3, 0, COLF[base + 2]);
            } else if (e) {
                face(5, 6, 2, 1, COLF[base + 3]);
            }
            face(0, 1, 2, 3, COLF[base]);
            return;
        }
        if (ez < z0) {                      // северная грань видна
            begin();
            vtx(x0, y0, z0);
            vtx(x1, y0, z0);
            vtx(x1, y1, z0);
            vtx(x0, y1, z0);
            fill(COLF[base + 4]);
        } else if (ez > z1) {               // южная
            begin();
            vtx(x0, y0, z1);
            vtx(x1, y0, z1);
            vtx(x1, y1, z1);
            vtx(x0, y1, z1);
            fill(COLF[base + 1]);
        }
        if (ex < x0) {                      // западная
            begin();
            vtx(x0, y0, z0);
            vtx(x0, y0, z1);
            vtx(x0, y1, z1);
            vtx(x0, y1, z0);
            fill(COLF[base + 2]);
        } else if (ex > x1) {               // восточная
            begin();
            vtx(x1, y0, z0);
            vtx(x1, y0, z1);
            vtx(x1, y1, z1);
            vtx(x1, y1, z0);
            fill(COLF[base + 3]);
        }
        flat(x0, z0, x1, z1, y1, COLF[base]);
    }

    /** Горизонтальный прямоугольник на высоте y. */
    private void flat(int x0, int z0, int x1, int z1, int y, int c) {
        begin();
        vtx(x0, y, z0);
        vtx(x1, y, z0);
        vtx(x1, y, z1);
        vtx(x0, y, z1);
        fill(c);
    }

    /** Треугольник-стрелка на высоте y: острие на len от (cx, cz) в направлении d, основание на back назад. */
    private void arrow(int cx, int cz, int y, int d, int back, int len, int hw, int c) {
        int fx = World.DX[d], fz = World.DY[d];
        begin();
        vtx(cx + fx * len, y, cz + fz * len);
        vtx(cx - fx * back + fz * hw, y, cz - fz * back - fx * hw);
        vtx(cx - fx * back - fz * hw, y, cz - fz * back + fx * hw);
        fill(c);
    }

    /**
     * Тень коробки [x0,x1] x [z0,z1] высотой hh на земле: след, сдвинутый от солнца на
     * (0,9 hh, -0,45 hh), и выпуклая оболочка обоих - шестиугольник.
     */
    private void shadow(int x0, int z0, int x1, int z1, int hh) {
        int a = hh * 9 / 10, b = -hh * 9 / 20;
        begin();
        vtx(x0, 0, z1);
        vtx(x0, 0, z0);
        vtx(x0 + a, 0, z0 + b);
        vtx(x1 + a, 0, z0 + b);
        vtx(x1 + a, 0, z1 + b);
        vtx(x1, 0, z1);
        rasterShadow();
    }

    // ================= кадр =================

    /** Клетки с вещами: ключ сортировки << 12 | (kz - kz0) << 6 | (kx - kx0). */
    private final int[] order;
    /** Вершины сетки земли в окне клеток (проекция по запросу, gs - номер кадра). */
    private final int[] gx, gy, gs;
    private int stamp;
    /** Туман земли по строкам: смещение в COLF; сила тени по строкам (сдвиги и оттенок). */
    private final int[] rowOff, rowSa, rowSb, rowTint;
    /** Окно клеток кадра относительно цели: [kx0, kx1] x [kz0, kz1]; границы «вперёд» в единицах. */
    private int kx0, kx1, kz0, kz1, fNear, fFar, fMax;

    /** Scene3D: свой растеризатор и один drawRGB. */
    public void draw(Graphics g, View3D v, World wd, int tx, int ty, int x, int y, int cur) {
        render(wd, tx, ty, cur);
        g.drawRGB(fb, 0, w, x, y, w, h, false);
    }

    /** Нарисовать вид вокруг клетки (tx, ty) в fb. cur - цвет рамки курсора (0 - без рамки). */
    void render(World wd, int tx, int ty, int cur) {
        collect = false;
        setup();
        polys = 0;
        pixels = 0;
        background();
        scene(wd, tx, ty, cur);
    }

    /** Собрать ту же сцену многоугольниками для M3G (без сортировки, теней и дыма). */
    void collectScene(World wd, int tx, int ty, int cur, int maxQuads) {
        if (cpos == null || cmax < maxQuads) {
            cpos = new short[maxQuads * 12];
            ccol = new byte[maxQuads * 12];
            cmax = maxQuads;
        }
        collect = true;
        cq = 0;
        setup();
        scene(wd, tx, ty, cur);
        collect = false;
    }

    /**
     * Фон по строкам и туман строк земли. Строка экрана y смотрит вниз под углом; луч через её
     * центр падает на землю на расстоянии f = Y * dist / (FOCAL sin p - Y cos p) вперёд от цели
     * (Y - строка над центром экрана), глубина z = dist + f cos p. Знаменатель <= 0 - луч выше
     * горизонта, это небо.
     */
    private void background() {
        int[] f = fb;
        int ww = w;
        int horizon = -1;
        int prev = -1;
        long fs = (long) FOCAL * 16 * sp;
        for (int y = 0; y < h; y++) {
            int y16 = cy16 - (y * 16 + 8);
            long den = fs - (long) y16 * cp;
            int c, lvl;
            if (den <= 0) {
                lvl = NF - 1;
                c = -1;     // небо - цвет ниже, когда известен горизонт
            } else {
                if (horizon < 0) {
                    horizon = y;
                }
                long ff = ((long) y16 * dist << 16) / den;
                int z = dist + (int) ((ff * cp) >> 16);
                lvl = fogLevel(z);
                // земля по умолчанию - трава с туманом строки (за дымкой это ровно FOG)
                c = COLF[lvl * NC + M_GRASS * 5];
            }
            rowOff[y] = lvl * NC;
            // тень: ближе - темнее (1/2), дальше - 5/8, 3/4, 7/8, в дымке - нет
            int sa1, sb1, tn;
            if (lvl < 4) {
                sa1 = 1;
                sb1 = 31;
                tn = 0x040714;
            } else if (lvl < 7) {
                sa1 = 2;
                sb1 = 3;
                tn = 0x03050E;
            } else if (lvl < 10) {
                sa1 = 2;
                sb1 = 31;
                tn = 0x020308;
            } else if (lvl <= LOD_SHADOW) {
                sa1 = 3;
                sb1 = 31;
                tn = 0x010204;
            } else {
                sa1 = 0;
                sb1 = 31;
                tn = 0;
            }
            rowSa[y] = sa1;
            rowSb[y] = sb1;
            rowTint[y] = tn;
            if (c < 0) {
                continue;
            }
            int o = y * ww;
            if (c == prev) {
                System.arraycopy(f, o - ww, f, o, ww);
            } else {
                fillRow(o, c);
                prev = c;
            }
        }
        // небо над горизонтом: от дымки у горизонта к синему в зените (ступенями экрана 5-6-5)
        int top = horizon < 0 ? h : horizon;
        prev = -1;
        for (int y = top - 1; y >= 0; y--) {
            int t = (top - y) * 256 / 72;
            int c = mix(FOG, SKY_TOP, t > 256 ? 256 : t) & 0xF8FCF8;
            int o = y * ww;
            if (c == prev) {
                System.arraycopy(f, o + ww, f, o, ww);
            } else {
                fillRow(o, c);
                prev = c;
            }
        }
    }

    /** Строка одного цвета: первый пиксель и удвоения через arraycopy. */
    private void fillRow(int o, int c) {
        int[] f = fb;
        f[o] = c;
        int ww = w;
        for (int n = 1; n < ww; n <<= 1) {
            System.arraycopy(f, o, f, o + n, n < ww - n ? n : ww - n);
        }
    }

    /**
     * Какие клетки могут попасть в кадр: по «вперёд» от нижней строки экрана (с запасом на высокие
     * здания ниже края) до верхней строки или полной дымки; вбок - по краям экрана на этой глубине.
     * Углы трапеции -> окно клеток вокруг цели (не больше ±MAXR).
     */
    private void region() {
        int yb16 = cy16 - ((h - 1) * 16 + 8);
        long fs = (long) FOCAL * 16 * sp;
        long den = fs - (long) yb16 * cp;
        int fBot = den > 0 ? (int) (((long) yb16 * dist << 16) / den) : -MAXR * CELL;
        int yt16 = cy16 - 8;
        den = fs - (long) yt16 * cp;
        int fFog = (int) (((long) (fog1 + 24 - dist) << 16) / cp);
        int fTop = den > 0 ? (int) (((long) yt16 * dist << 16) / den) + 24 : fFog;
        fNear = fBot - 64;
        fFar = fTop < fFog ? fTop : fFog;
        int lim = MAXR * CELL;
        if (fFar > lim * 2) {
            fFar = lim * 2;
        }
        // центр клетки не дальше полной дымки + полдиагонали
        int fFogC = (int) (((long) (fog1 + 23 - dist) << 16) / cp);
        fMax = fFar < fFogC ? fFar : fFogC;
        int zn = dist + ((fNear * cp) >> 16), zf = dist + ((fFar * cp) >> 16);
        int xn = (zn > 0 ? zn * (w / 2) / FOCAL : 0) + 48, xf = (zf > 0 ? zf * (w / 2) / FOCAL : 0) + 48;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int k = 0; k < 4; k++) {
            int ff = k < 2 ? fNear : fFar;
            int xx = k < 2 ? xn : xf;
            if ((k & 1) != 0) {
                xx = -xx;
            }
            int dx = (int) (((long) ff * sa + (long) xx * ca) >> 16);
            int dz = (int) (((long) -ff * ca + (long) xx * sa) >> 16);
            minX = Math.min(minX, dx);
            maxX = Math.max(maxX, dx);
            minZ = Math.min(minZ, dz);
            maxZ = Math.max(maxZ, dz);
        }
        kx0 = Math.max(-MAXR, Math.min(MAXR, (minX + CELL / 2) >> 5));
        kx1 = Math.max(-MAXR, Math.min(MAXR, (maxX + CELL / 2) >> 5));
        kz0 = Math.max(-MAXR, Math.min(MAXR, (minZ + CELL / 2) >> 5));
        kz1 = Math.max(-MAXR, Math.min(MAXR, (maxZ + CELL / 2) >> 5));
    }

    /** Шахматка вокруг курсора: материал по расстоянию (в клетках, по большей оси). */
    private static final int[] CHK = {M_GRASS2, M_GRASS2, M_GRASS3, M_GRASS4, M_GRASS4};
    /** Радиус шахматки на зумах. */
    private static final int[] CHK_R = {3, 3, 4};
    private int chkR;

    private void scene(World wd, int tx, int ty, int cur) {
        chkR = CHK_R[zoom];
        region();
        stamp++;
        int gw = kx1 - kx0 + 2;
        int halfW = w / 2;
        int cnt = 0, nc = 0;
        int hubFirst = -1;
        // ---- земля (любой порядок: она плоская и ниже всего) и список клеток с вещами ----
        // Полосами: ряд клеток поперёк взгляда - один выпуклый многоугольник, внутри него границы
        // клеток («перекладины») идут вдоль взгляда и на экране почти вертикальны; соседние
        // клетки одного вида сливаются. Ряды - по x, если камера смотрит на север или юг, иначе по z.
        boolean alongX = Math.abs(ca) >= Math.abs(sa);
        int u0 = alongX ? kz0 : kx0, u1 = alongX ? kz1 : kx1, v0 = alongX ? kx0 : kz0, v1 = alongX ? kx1 : kz1;
        int dA = alongX ? 1 : gw, dB = alongX ? gw : 1;
        long kw = halfW, wf = (long) FOCAL << 16, side = (dist + 32L) << 16;
        for (int u = u0; u <= u1; u++) {
            // клетка v ряда u: «вперёд» ff16 = F0 + v Fd, «вправо» xr16 = X0 + v Xd (единицы * 65536)
            int f0, fd, x0r, xd;
            if (alongX) {
                f0 = -u * CELL * ca;
                fd = CELL * sa;
                x0r = u * CELL * sa;
                xd = CELL * ca;
            } else {
                f0 = u * CELL * sa;
                fd = -CELL * ca;
                x0r = u * CELL * ca;
                xd = CELL * sa;
            }
            // видимые v: fNear <= ff <= fMax и |xr| <= halfW (z + 32) / FOCAL + 32 - линейные
            // неравенства по v, у каждого одна граница
            vLo = v0;
            vHi = v1;
            cut(f0 - ((long) fNear << 16), fd);
            cut(((long) fMax << 16) - f0, -fd);
            long gz0 = kw * (side + (((long) f0 * cp) >> 16)) + 32 * wf, gzd = kw * (((long) fd * cp) >> 16);
            cut(gz0 - (long) x0r * FOCAL, gzd - (long) xd * FOCAL);
            cut(gz0 + (long) x0r * FOCAL, gzd + (long) xd * FOCAL);
            int nC = 0, nR = 0, curM = -1, runV = 0;
            boolean bad = false;
            int ff16 = f0 + vLo * fd;
            for (int v = vLo; v <= vHi + 1; v++, ff16 += fd) {
                int kx = alongX ? v : u, kz = alongX ? u : v;
                int cxr = kx * CELL, czr = kz * CELL;
                if (v > vHi) {
                    if (nC > 0) {
                        // хвост полосы
                        rungM[nR] = curM;
                        nR++;
                        rungK[nR] = nC;
                        if (collect) {
                            groundM3g(alongX, u, runV, nR);
                        } else if (!bad) {
                            strip(nC, nR);
                        }
                    }
                    break;
                }
                int z = dist + (((ff16 >> 8) * (cp >> 8)) >> 16);
                int lvl = z <= fog0 ? 0 : z >= fog1 ? NF - 1 : ((z - fog0) * fogK) >> 16;
                int x = tx + kx, y = ty + kz;
                boolean in = x >= 0 && y >= 0 && x < World.W && y < World.H;
                int idx = y * World.W + x;
                int t = in ? wd.ter[idx] : -1;
                int m;
                if (!in) {
                    m = M_WASTE * 5;
                } else if (t == 0) {
                    // трава - фон; шахматка клеток только вокруг курсора и бледнеет к краю
                    int ca1 = kx < 0 ? -kx : kx, cb1 = kz < 0 ? -kz : kz;
                    int dc = ca1 > cb1 ? ca1 : cb1;
                    m = ((x + y) & 1) == 0 || dc > chkR ? M_GRASS * 5 : CHK[dc] * 5;
                } else {
                    m = (t == World.T_WATER ? M_WATER : t == World.T_ROCK ? M_ROCK : M_ORE + t) * 5;
                }
                nc++;
                if (m == M_GRASS * 5 && !collect) {
                    // трава уже на фоне: полоса прерывается, клетку не рисуем
                    if (nC > 0) {
                        rungM[nR] = curM;
                        nR++;
                        rungK[nR] = nC;
                        if (!bad) {
                            strip(nC, nR);
                        }
                        nC = 0;
                    }
                } else {
                    if (!collect) {
                        // вершины на дальнем краю клетки (и на ближнем - в начале полосы)
                        int ia = alongX ? (u - kz0) * gw + (v - kx0) : (v - kz0) * gw + (u - kx0);
                        int st = stamp;
                        if (nC == 0) {
                            if (gs[ia] != st) {
                                grid(ia, cxr - CELL / 2, czr - CELL / 2);
                            }
                            if (gs[ia + dB] != st) {
                                grid(ia + dB, alongX ? cxr - CELL / 2 : cxr + CELL / 2, alongX ? czr + CELL / 2
                                    : czr - CELL / 2);
                            }
                            railA[0] = ia;
                            railB[0] = ia + dB;
                            bad = gy[ia] == BAD || gy[ia + dB] == BAD;
                        }
                        int ja = ia + dA;
                        if (gs[ja] != st) {
                            grid(ja, alongX ? cxr + CELL / 2 : cxr - CELL / 2, alongX ? czr - CELL / 2 : czr + CELL / 2);
                        }
                        if (gs[ja + dB] != st) {
                            grid(ja + dB, cxr + CELL / 2, czr + CELL / 2);
                        }
                        railA[nC + 1] = ja;
                        railB[nC + 1] = ja + dB;
                        if (gy[ja] == BAD || gy[ja + dB] == BAD) {
                            bad = true;
                        }
                    }
                    if (nC == 0) {
                        rungK[0] = 0;
                        nR = 0;
                        curM = m;
                        runV = v;
                        rungL[0] = lvl;
                    } else if (m != curM) {
                        rungM[nR] = curM;
                        nR++;
                        rungK[nR] = nC;
                        rungL[nR] = lvl;
                        curM = m;
                    }
                    nC++;
                }
                if (!in) {
                    continue;
                }
                int b = wd.bt[idx];
                if (b != 0 || t == World.T_ROCK || (t >= World.T_IRON && t <= World.T_STONE && lvl <= LOD_DETAIL)) {
                    int ka = cxr - ex, kb = czr - ez;
                    order[cnt++] = ((ka < 0 ? -ka : ka) + (kb < 0 ? -kb : kb)) << 12 | (kz - kz0) << 6 | (kx - kx0);
                    if (b == World.B_HUB && hubFirst < 0) {
                        hubFirst = cnt - 1;
                    }
                }
            }
        }
        cells = nc;
        polysGround = polys;
        // ---- тени на земле ----
        if (!collect) {
            for (int k = 0; k < cnt; k++) {
                int c = order[k];
                int kx = (c & 63) + kx0, kz = ((c >> 6) & 63) + kz0;
                int x = tx + kx, y = ty + kz, idx = y * World.W + x;
                int cxr = kx * CELL, czr = kz * CELL;
                int z = dist + ((((cxr * sa - czr * ca) >> 16) * cp) >> 16);
                if (fogLevel(z) > LOD_SHADOW) {
                    continue;
                }
                castShadow(wd, idx, cxr - CELL / 2, czr - CELL / 2, k == hubFirst, x, y);
            }
            sortDesc(order, cnt);
        }
        polysShadow = polys - polysGround;
        things = cnt;
        // ---- вещи по клеткам, от дальних к ближним ----
        int hubLast = -1;
        for (int k = 0; k < cnt; k++) {
            int c = order[k];
            int kx = (c & 63) + kx0, kz = ((c >> 6) & 63) + kz0;
            if (wd.bt[(ty + kz) * World.W + tx + kx] == World.B_HUB) {
                hubLast = k;
            }
        }
        for (int k = 0; k < cnt; k++) {
            int c = order[k];
            int kx = (c & 63) + kx0, kz = ((c >> 6) & 63) + kz0;
            int cxr = kx * CELL, czr = kz * CELL;
            int z = dist + ((((cxr * sa - czr * ca) >> 16) * cp) >> 16);
            int lvl = fogLevel(z);
            fo = lvl * NC;
            cell(wd, tx + kx, ty + kz, cxr - CELL / 2, czr - CELL / 2, k == hubLast, lvl);
        }
        fo = 0;
        if (!collect && wd.hasPower() && wd.nWires > 0) {
            for (int k = 0; k < wd.nWires; k++) {
                int a2 = wd.wireA[k], b2 = wd.wireB[k];
                int ax = (a2 % World.W - tx) * CELL, az = (a2 / World.W - ty) * CELL;
                int bx = (b2 % World.W - tx) * CELL, bz = (b2 / World.W - ty) * CELL;
                int ay = topOf(wd, a2), by = topOf(wd, b2);
                proj(ax, ay, az);
                if (!pOk) {
                    continue;
                }
                int x0w = px, y0w = py;
                proj(bx, by, bz);
                if (!pOk) {
                    continue;
                }
                line(x0w, y0w, px, py, 0xF0D040);
            }
        }
        if (cur == 0) {
            return;
        }
        // рамка чертежа в 3D (если выбран инструмент «Чертёж»)
        int a = CELL / 2;
        if (!collect && bpW > 0 && bpH > 0) {
            int bx0 = bpX * CELL - a, bz0 = bpY * CELL - a;
            int bx1 = (bpX + bpW) * CELL - a, bz1 = (bpY + bpH) * CELL - a;
            begin();
            vtx(bx0, 2, bz0);
            vtx(bx1, 2, bz0);
            vtx(bx1, 2, bz1);
            vtx(bx0, 2, bz1);
            if (qOk) {
                for (int s = 0; s < 4; s++) {
                    int e = (s + 1) & 3;
                    line(qx[s], qy[s], qx[e], qy[e], 0xF0C040);
                }
            }
        }
        // призрак строящегося здания в 3D (каркас нужной высоты + стрелка направления)
        if (ghostType != 0) {
            int gh = ghostHeight(ghostType);
            int ins = ghostType == World.B_POLE ? 10 : ghostType == World.B_BELT || ghostType == World.B_CROSS ? 2 : 3;
            int gx0 = -a + ins, gz0 = -a + ins, gx1 = a - ins, gz1 = a - ins;
            int gc = ghostOk ? 0x70F070 : 0xFF6050;
            if (collect) {
                flat(gx0, gz0, gx1, gz1, gh, gc);
            } else {
                bok = 0;
                corner(0, gx0, gh, gz0);
                corner(1, gx1, gh, gz0);
                corner(2, gx1, gh, gz1);
                corner(3, gx0, gh, gz1);
                corner(4, gx0, 1, gz0);
                corner(5, gx1, 1, gz0);
                corner(6, gx1, 1, gz1);
                corner(7, gx0, 1, gz1);
                if (bok == 0xFF) {
                    for (int s = 0; s < 4; s++) {
                        int e = (s + 1) & 3;
                        line(bxs[s], bys[s], bxs[e], bys[e], gc);
                        line(bxs[s + 4], bys[s + 4], bxs[e + 4], bys[e + 4], gc);
                        line(bxs[s], bys[s], bxs[s + 4], bys[s + 4], gc);
                    }
                }
            }
            if (ghostType != World.B_SPLIT && ghostType != World.B_CROSS
                    && (ghostType < World.B_GEN || ghostType > World.B_POLE)) {
                arrow(0, 0, gh + 1, ghostDir, 4, 12, 6, 0xFFE048);
            }
        }
        // рамка курсора на высоте того, что стоит на клетке
        int hh = topOf(wd, ty * World.W + tx) + 1;
        if (collect) {
            // для M3G - четыре тонкие полосы
            int t = 2;
            flat(-a, -a, a, -a + t, hh, cur);
            flat(-a, a - t, a, a, hh, cur);
            flat(-a, -a, -a + t, a, hh, cur);
            flat(a - t, -a, a, a, hh, cur);
            return;
        }
        begin();
        vtx(-a, hh, -a);
        vtx(a, hh, -a);
        vtx(a, hh, a);
        vtx(-a, hh, a);
        if (qOk) {
            for (int s = 0; s < 4; s++) {
                int e = (s + 1) & 3;
                line(qx[s], qy[s], qx[e], qy[e], cur);
            }
        }
    }

    /** Высота каркаса-призрака для типа здания b. */
    static int ghostHeight(int b) {
        switch (b) {
            case World.B_BELT:
            case World.B_CROSS:
                return 4;
            case World.B_DRILL:
                return 24;
            case World.B_FURNACE:
                return 18;
            case World.B_CHEST:
                return 14;
            case World.B_ASM:
                return 20;
            case World.B_SPLIT:
                return 10;
            case World.B_GEN:
                return 24;
            case World.B_SOLAR:
                return 8;
            case World.B_BATT:
                return 16;
            case World.B_POLE:
                return 34;
            case World.B_CTRL:
                return 12;
            default:
                return 12;
        }
    }

    // полоса земли: вершины рельсов (сетка), перекладины - номера вершин рельса, материалы
    // промежутков (уже * 5), туман первой клетки промежутка (для M3G); то же в порядке экрана
    private final int[] railA = new int[MAXN + 2], railB = new int[MAXN + 2], rungK = new int[MAXN + 2],
        rungM = new int[MAXN + 2], rungL = new int[MAXN + 2], rX = new int[MAXN + 2], rS = new int[MAXN + 2],
        sM = new int[MAXN + 2];
    /** Наклон перекладины не круче 64 пикселей на строку; x перекладины - не дальше 16 тыс. пикселей. */
    private static final int SLMAX = 1 << 18, XLIM = 1 << 30;

    /**
     * Полоса из nC клеток: многоугольник по всем вершинам обоих рельсов (общие рёбра с соседними
     * полосами - те же вершины, щелей нет), внутри - промежутки между nR+1 перекладинами, у
     * каждого свой цвет с туманом своей строки.
     */
    private void strip(int nC, int nR) {
        int q = 0;
        int[] ax = gx, ay = gy;
        for (int k = 0; k <= nC; k++) {
            int v = railA[k];
            qx[q] = ax[v];
            qy[q] = ay[v];
            q++;
        }
        for (int k = nC; k >= 0; k--) {
            int v = railB[k];
            qx[q] = ax[v];
            qy[q] = ay[v];
            q++;
        }
        qn = q;
        qOk = true;
        // одна клетка - честный выпуклый четырёхугольник, ему хватает быстрого scan
        if (nC == 1 ? !scanFast() : !scan()) {
            return;
        }
        polys++;
        if (nC == 1) {
            // одна клетка - без перекладин: цвет по туману строки
            int[] f = fb, lf = scanL, rt = scanR, ro = rowOff, cf = COLF;
            int ww = w, m = rungM[0];
            for (int y = sy0; y < sy1; y++) {
                int a = (lf[y] - HALF + ONE) >> 16, b = (rt[y] - HALF + ONE) >> 16;
                if (a < 0) {
                    a = 0;
                }
                if (b > ww) {
                    b = ww;
                }
                if (a < b) {
                    int c = cf[ro[y] + m];
                    int p = y * ww + a, e = y * ww + b;
                    pixels += b - a;
                    int e4 = e - 3;
                    while (p < e4) {
                        f[p] = c;
                        f[p + 1] = c;
                        f[p + 2] = c;
                        f[p + 3] = c;
                        p += 4;
                    }
                    while (p < e) {
                        f[p++] = c;
                    }
                }
            }
            return;
        }
        // перекладины в порядке слева направо на экране
        boolean rev = ax[railA[0]] + ax[railB[0]] > ax[railA[nC]] + ax[railB[nC]];
        int row16 = sy0 * 16 + 8;
        for (int j = 0; j <= nR; j++) {
            int k = rungK[j];
            int va = railA[k], vb = railB[k];
            int xa = ax[va], ya = ay[va], xb = ax[vb], yb = ay[vb];
            int dy = yb - ya, sl;
            if (dy == 0) {
                sl = xb > xa ? SLMAX : xb < xa ? -SLMAX : 0;
            } else {
                sl = ((xb - xa) << 12) / dy;
                if (sl > SLMAX) {
                    sl = SLMAX;
                } else if (sl < -SLMAX) {
                    sl = -SLMAX;
                }
            }
            long xl = ((long) xa << 12) + (long) (row16 - ya) * sl;
            int o = rev ? nR - j : j;
            rX[o] = xl > XLIM ? XLIM : xl < -XLIM ? -XLIM : (int) xl;
            rS[o] = sl << 4;
        }
        for (int j = 0; j < nR; j++) {
            sM[rev ? nR - 1 - j : j] = rungM[j];
        }
        int[] f = fb, lf = scanL, rt = scanR, ro = rowOff, cf = COLF, xs = rX, ss = rS, ms = sM;
        int ww = w;
        // Полоса на экране часто косая и высокая, а в строку попадают лишь несколько её клеток:
        // x перекладины считается по запросу (x0 + r * шаг), первый нужный промежуток js
        // сдвигается от строки к строке на одну-две позиции.
        int js = 1;
        for (int y = sy0, r = 0; y < sy1; y++, r++) {
            int a = (lf[y] - HALF + ONE) >> 16, b = (rt[y] - HALF + ONE) >> 16;
            if (a < 0) {
                a = 0;
            }
            if (b > ww) {
                b = ww;
            }
            if (a >= b) {
                continue;
            }
            int j = js;
            while (j > 1 && ((xs[j - 1] + r * ss[j - 1] - HALF + ONE) >> 16) > a) {
                j--;
            }
            while (j < nR && ((xs[j] + r * ss[j] - HALF + ONE) >> 16) <= a) {
                j++;
            }
            js = j;
            int off = ro[y], base = y * ww;
            int p = base + a, pe = base + b;
            pixels += b - a;
            for (; j <= nR && p < pe; j++) {
                int e = j == nR ? pe : base + ((xs[j] + r * ss[j] - HALF + ONE) >> 16);
                if (e > pe) {
                    e = pe;
                }
                if (e > p) {
                    int c = cf[off + ms[j - 1]];
                    int e4 = e - 3;
                    while (p < e4) {
                        f[p] = c;
                        f[p + 1] = c;
                        f[p + 2] = c;
                        f[p + 3] = c;
                        p += 4;
                    }
                    while (p < e) {
                        f[p++] = c;
                    }
                }
            }
        }
    }

    /** Та же полоса для M3G: по прямоугольнику на промежуток, туман - по его первой клетке. */
    private void groundM3g(boolean alongX, int u, int runV, int nR) {
        int a0 = u * CELL - CELL / 2;
        for (int j = 0; j < nR; j++) {
            int b0 = (runV + rungK[j]) * CELL - CELL / 2, b1 = (runV + rungK[j + 1]) * CELL - CELL / 2;
            int c = COLF[rungL[j] * NC + rungM[j]];
            if (alongX) {
                flat(b0, a0, b1, a0 + CELL, 0, c);
            } else {
                flat(a0, b0, a0 + CELL, b1, 0, c);
            }
        }
    }

    /** Видимые клетки ряда [vLo, vHi]. */
    private int vLo, vHi;

    /** Сузить [vLo, vHi] неравенством g0 + v gd >= 0. */
    private void cut(long g0, long gd) {
        if (gd > 0) {
            // v >= -g0 / gd, вверх
            long n = -g0;
            long q = n >= 0 ? (n + gd - 1) / gd : -((-n) / gd);
            if (q > vLo) {
                vLo = q > vHi + 1 ? vHi + 1 : (int) q;
            }
        } else if (gd < 0) {
            // v <= g0 / -gd, вниз
            long d = -gd;
            long q = g0 >= 0 ? g0 / d : -((-g0 + d - 1) / d);
            if (q < vHi) {
                vHi = q < vLo - 1 ? vLo - 1 : (int) q;
            }
        } else if (g0 < 0) {
            vHi = vLo - 1;
        }
    }

    /** Вершина сетки за камерой. */
    private static final int BAD = Integer.MIN_VALUE;

    private void grid(int k, int dx, int dz) {
        gs[k] = stamp;
        int f = (dx * sa - dz * ca) >> 12;
        int z = dist16 + ((f * cp) >> 16);
        if (z < 24 << 4) {
            gy[k] = BAD;
            return;
        }
        int q = (FOCAL << 18) / z;
        int sx = cx16 + ((((dx * ca + dz * sa) >> 12) * q) >> 14), sy = cy16 - ((((f * sp) >> 16) * q) >> 14);
        gx[k] = sx < -32000 ? -32000 : sx > 32000 ? 32000 : sx;
        gy[k] = sy < -32000 ? -32000 : sy > 32000 ? 32000 : sy;
    }

    /** Тень того, что стоит в клетке (левый-верхний угол x0, z0). */
    private void castShadow(World wd, int idx, int x0, int z0, boolean hubFirst, int x, int y) {
        int x1 = x0 + CELL, z1 = z0 + CELL;
        int mx = x0 + CELL / 2, mz = z0 + CELL / 2;
        switch (wd.bt[idx]) {
            case World.B_DRILL:
                shadow(x0 + 3, z0 + 3, x1 - 3, z1 - 3, 20);
                shadow(mx - 6, mz - 6, mx + 6, mz + 6, 26);
                return;
            case World.B_FURNACE: {
                int d = wd.dir[idx];
                shadow(x0 + 2, z0 + 2, x1 - 2, z1 - 2, 18);
                int bx = mx - World.DX[d] * 7 - World.DY[d] * 7, bz = mz - World.DY[d] * 7 + World.DX[d] * 7;
                shadow(bx - 4, bz - 4, bx + 4, bz + 4, 32);
                return;
            }
            case World.B_CHEST:
                shadow(x0 + 4, z0 + 4, x1 - 4, z1 - 4, 14);
                return;
            case World.B_ASM:
                shadow(x0 + 2, z0 + 2, x1 - 2, z1 - 2, 20);
                return;
            case World.B_SPLIT:
                shadow(x0 + 4, z0 + 4, x1 - 4, z1 - 4, 10);
                return;
            case World.B_HUB:
                if (hubFirst) {
                    // вся База одной тенью (и шайба на крыше)
                    int hx0 = x0 - (x - wd.hubX) * CELL, hz0 = z0 - (y - wd.hubY) * CELL;
                    shadow(hx0, hz0, hx0 + 2 * CELL, hz0 + 2 * CELL, 40);
                    shadow(hx0 + CELL - 14, hz0 + CELL - 14, hx0 + CELL + 14, hz0 + CELL + 14, 50);
                }
                return;
            case 0:
                if (wd.ter[idx] == World.T_ROCK) {
                    shadow(x0, z0, x1, z1, rockH(idx));
                }
                return;
            default:
                return;
        }
    }

    /** Высота верха того, что стоит на клетке. */
    static int topOf(World wd, int i) {
        switch (wd.bt[i]) {
            case World.B_BELT:
            case World.B_CROSS:
                return 4;
            case World.B_DRILL:
                return 26;
            case World.B_FURNACE:
                return 18;
            case World.B_CHEST:
                return 14;
            case World.B_ASM:
                return 20;
            case World.B_SPLIT:
                return 10;
            case World.B_HUB:
                return 40;
            case World.B_GEN:
                return 24;
            case World.B_SOLAR:
                return 8;
            case World.B_BATT:
                return 16;
            case World.B_POLE:
                return 34;
            case World.B_CTRL:
                return 12;
            default:
                return wd.ter[i] == World.T_ROCK ? rockH(i) : 0;
        }
    }

    private static int rockH(int i) {
        return 14 + ((i * 7) & 3) * 4;
    }

    private static void sortDesc(int[] a, int n) {
        // Шелл: пара сотен чисел - пара тысяч сравнений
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

    /** Вещи в клетке (x, y) с левым-верхним углом (x0, z0); lvl - ступень тумана. */
    private void cell(World wd, int x, int y, int x0, int z0, boolean hubTop, int lvl) {
        int idx = y * World.W + x;
        int x1 = x0 + CELL, z1 = z0 + CELL;
        int t = wd.ter[idx];
        int b = wd.bt[idx];
        boolean detail = lvl <= LOD_DETAIL;
        if (t >= World.T_IRON && t <= World.T_STONE && b == 0) {
            // самородки на руде - месторождение видно и сбоку
            // (вдали - один самородок: он меньше пикселя-двух, а многоугольник стоит дорого)
            int c = M_ORE + t;
            box(x0 + 5, z0 + 6, x0 + 13, z0 + 13, 0, 5, c);
            if (lvl <= LOD_NEAR) {
                box(x0 + 18, z0 + 17, x0 + 26, z0 + 25, 0, 4, c);
            }
        }
        if (b == 0) {
            if (t == World.T_ROCK) {
                box(x0, z0, x1, z1, 0, rockH(idx), M_ROCK);
            }
            return;
        }
        int d = wd.dir[idx];
        int mx = x0 + CELL / 2, mz = z0 + CELL / 2;
        switch (b) {
            case World.B_BELT: {
                // бортики ленты (4 единицы) вдали - доли пикселя: только верх
                if (lvl <= LOD_NEAR) {
                    box(x0 + 2, z0 + 2, x1 - 2, z1 - 2, 0, 4, M_BELT);
                } else {
                    flat(x0 + 2, z0 + 2, x1 - 2, z1 - 2, 4, COLF[fo + M_BELT * 5]);
                }
                if (detail) {
                    int sh = (wd.tick & 1) * 4 - 2;
                    arrow(mx + World.DX[d] * sh, mz + World.DY[d] * sh, 4, d, 5, 8, 7, COLF[fo + M_ARROW * 5]);
                }
                int it = wd.it[idx];
                if (it != 0 && lvl <= LOD_SMOKE) {
                    int p = wd.pr[idx], off, e;
                    if (p < 2) {
                        e = (wd.rc[idx] + 2) & 3;
                        off = (6 - p * 3) * CELL / 12;
                    } else {
                        e = d;
                        off = (p - 2) * 3 * CELL / 12;
                    }
                    if (off > 10) {
                        off = 10;   // кубик целиком в своей клетке - иначе сосед его закрасит
                    }
                    int ix = mx + World.DX[e] * off, iz = mz + World.DY[e] * off;
                    int bob = BOB[((anim >> 6) + idx * 5) & 15];
                    if (lvl <= LOD_ITEM) {
                        box(ix - 5, iz - 5, ix + 5, iz + 5, 4 + bob, 13 + bob, M_ITEM + it);
                    } else {
                        flat(ix - 5, iz - 5, ix + 5, iz + 5, 13, COLF[fo + (M_ITEM + it) * 5]);
                    }
                }
                return;
            }
            case World.B_DRILL:
                machine(x0, z0, d, 3, 20, M_DRILL, M_CHUTE, detail);
                box(mx - 6, mz - 6, mx + 6, mz + 6, 20, 26, M_DARK);
                return;
            case World.B_FURNACE: {
                boolean on = wd.rc[idx] > 0 && wd.a[idx] > 0 && !wd.outFull(idx);
                machine(x0, z0, d, 2, 18, M_FURN, on ? M_GLOW : M_DARK, detail);
                // труба в углу напротив выхода
                int bx = mx - World.DX[d] * 7 - World.DY[d] * 7, bz = mz - World.DY[d] * 7 + World.DX[d] * 7;
                box(bx - 4, bz - 4, bx + 4, bz + 4, 18, 32, M_BRICK);
                if (on && !collect && lvl <= LOD_SMOKE) {
                    smoke(bx, bz, idx, lvl);
                }
                return;
            }
            case World.B_CHEST:
                machine(x0, z0, d, 4, 14, M_CHEST, M_CHUTE, detail);
                if (wd.o[idx] > 0) {
                    flat(mx - 5, mz - 5, mx + 5, mz + 5, 14, COLF[fo + (M_ITEM + wd.ok[idx]) * 5]);
                }
                return;
            case World.B_ASM: {
                machine(x0, z0, d, 2, 20, M_ASM, M_CHUTE, detail);
                int it = World.REC[wd.rc[idx]][4];
                flat(mx - 6, mz - 6, mx + 6, mz + 6, 20, COLF[fo + (M_ITEM + it) * 5]);
                return;
            }
            case World.B_SPLIT:
                box(x0 + 4, z0 + 4, x1 - 4, z1 - 4, 0, 10, M_SPLIT);
                if (detail) {
                    for (int a = 0; a < 4; a++) {
                        arrow(mx, mz, 10, a, -5, 11, 4, COLF[fo + M_WHITE * 5]);
                    }
                }
                if (wd.it[idx] != 0) {
                    box(mx - 5, mz - 5, mx + 5, mz + 5, 10, 19, M_ITEM + wd.it[idx]);
                }
                return;
            case World.B_CROSS:
                box(x0 + 2, z0 + 2, x1 - 2, z1 - 2, 0, 4, M_BELT);
                if (detail) {
                    flat(mx - 5, z0 + 2, mx + 5, z1 - 2, 4, COLF[fo + M_ARROW * 5 + 4]);
                    flat(x0 + 2, mz - 5, x1 - 2, mz + 5, 4, COLF[fo + M_ARROW * 5 + 4]);
                }
                if (wd.it[idx] != 0) {
                    box(mx - 5, mz - 5, mx + 5, mz + 5, 4, 13, M_ITEM + wd.it[idx]);
                }
                return;
            case World.B_HUB:
                box(x0, z0, x1, z1, 0, 40, M_HUB);
                if (hubTop) {
                    // шайба с жёлтым верхом над центром Базы (рисуется с ближней к глазу клеткой)
                    int hx = x0 - x * CELL + (wd.hubX + 1) * CELL, hz = z0 - y * CELL + (wd.hubY + 1) * CELL;
                    box(hx - 20, hz - 20, hx + 20, hz + 20, 40, 44, M_DARK);
                    box(hx - 14, hz - 14, hx + 14, hz + 14, 44, 50, M_ROOF);
                }
                return;
            case World.B_GEN:
                box(x0 + 2, z0 + 2, x1 - 2, z1 - 2, 0, 20, M_GEN);
                box(mx - 6, mz - 6, mx + 6, mz + 6, 20, 26, wd.mp[idx] > 0 ? M_GLOW : M_DARK);
                if (wd.mp[idx] > 0 && !collect && lvl <= LOD_SMOKE) {
                    smoke(mx, mz, idx, lvl);
                }
                return;
            case World.B_SOLAR:
                box(x0 + 2, z0 + 2, x1 - 2, z1 - 2, 0, 6, M_DARK);
                flat(x0 + 3, z0 + 3, x1 - 3, z1 - 3, 7, COLF[fo + (wd.mp[idx] > 0 ? M_SOLAR : M_DARK) * 5]);
                return;
            case World.B_BATT:
                box(x0 + 4, z0 + 4, x1 - 4, z1 - 4, 0, 16, M_BATT);
                box(x0 + 6, z0 + 6, x0 + 12, z0 + 12, 16, 19, M_CHUTE);
                return;
            case World.B_POLE:
                box(mx - 3, mz - 3, mx + 3, mz + 3, 0, 34, M_POLE);
                box(x0 + 4, mz - 2, x1 - 4, mz + 2, 28, 32, M_CHUTE);
                return;
            case World.B_CTRL:
                machine(x0, z0, d, 4, 12, M_CTRL, wd.mp[idx] > 0 ? M_BATT : M_GLOW, detail);
                return;
            default:
                return;
        }
    }

    /** Период клуба дыма, мс; клубов из трубы одновременно. */
    private static final int PUFF_MS = 2100, PUFFS = 3;

    /**
     * Дым над трубой (bx, bz): клубы поднимаются, растут, сносятся ветром на восток и тают.
     * Фаза - от времени anim и номера клетки, чтобы печи дымили вразнобой.
     */
    private void smoke(int bx, int bz, int idx, int lvl) {
        int c = PUFF[lvl];
        for (int k = 0; k < PUFFS; k++) {
            int ph = (anim + k * (PUFF_MS / PUFFS) + idx * 389) % PUFF_MS;
            int t = ph * 256 / PUFF_MS;          // возраст 0..255
            int yy = 34 + (t * 34 >> 8);
            int xx = bx + (t * 14 >> 8), zz = bz - (t * 5 >> 8);
            int ru = 3 + (t * 6 >> 8);
            proj(xx, yy, zz);
            if (!pOk) {
                continue;
            }
            int r = (ru * pq) >> 14;
            if (r < 1) {
                r = 1;
            }
            puff(px >> 4, py >> 4, r, c, t < 150);
        }
    }

    /**
     * Машина: корпус с отступом ins и высотой hgt, лоток выхода в сторону d и стрелка на крыше.
     * Лоток рисуется до корпуса, если он за ним, и после - если перед ним.
     */
    private void machine(int x0, int z0, int d, int ins, int hgt, int m, int chute, boolean detail) {
        int x1 = x0 + CELL, z1 = z0 + CELL;
        int bx0 = x0 + ins, bz0 = z0 + ins, bx1 = x1 - ins, bz1 = z1 - ins;
        int mx = x0 + CELL / 2, mz = z0 + CELL / 2;
        int cx0, cz0, cx1, cz1;
        switch (d) {
            case 0:
                cx0 = mx - 6;
                cx1 = mx + 6;
                cz0 = z0;
                cz1 = bz0;
                break;
            case 1:
                cx0 = bx1;
                cx1 = x1;
                cz0 = mz - 6;
                cz1 = mz + 6;
                break;
            case 2:
                cx0 = mx - 6;
                cx1 = mx + 6;
                cz0 = bz1;
                cz1 = z1;
                break;
            default:
                cx0 = x0;
                cx1 = bx0;
                cz0 = mz - 6;
                cz1 = mz + 6;
                break;
        }
        boolean front = d == 0 ? ez < bz0 : d == 1 ? ex > bx1 : d == 2 ? ez > bz1 : ex < bx0;
        if (!detail) {
            box(bx0, bz0, bx1, bz1, 0, hgt, m);
            return;
        }
        if (!front) {
            box(cx0, cz0, cx1, cz1, 0, 8, chute);
        }
        box(bx0, bz0, bx1, bz1, 0, hgt, m);
        arrow(mx, mz, hgt, d, 3, 11, 5, COLF[fo + M_CHUTE * 5]);
        if (front) {
            box(cx0, cz0, cx1, cz1, 0, 8, chute);
        }
    }

    /** Отпечаток кадра (для самопроверки): CRC всех пикселей. */
    String crc() {
        return Crc.text(Crc.ints(0xFFFFFFFF, fb, 0, fb.length), fb.length * 4);
    }
}
