package games.neon;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

import games.racecore.Gfx;
import games.racecore.Mth;
import games.racecore.Vehicle;

/**
 * Ночной город на ядре games.racecore.Gfx. Город плоский, поэтому кадр в три прохода:
 *  1) фон: небо с заревом города, звёзды, луна, силуэты дальних домов с огоньками; земля (тротуар)
 *     строками со ступенью дымки;
 *  2) земля: ломтики дороги, бордюры, разметка, старт/финиш, и поверх - свет: пятна фонарей,
 *     фары игрока, подсветка днищ, полосы отражений фонарей и вывесок на мокром асфальте.
 *     На ровной земле ничто земное не закрывает стоящее на ней - поэтому земля целиком раньше;
 *  3) всё, что стоит: фасады домов (с окнами - узор считается по столбцам экрана), торцы домов,
 *     фонари, вывески (неон, слова - масками), отбойник и щиты трассы, машины - алгоритмом
 *     художника по глубине (фасад - по дальней точке основания, машина - по ближней точке кузова).
 * Свет - многоугольники Gfx.add (цвет прибавляется с насыщением). Дымка - к цвету зарева.
 */
final class View extends Gfx {
    static final int AHEAD = 44, DETAIL = 16;
    static final int CAM_BACK = 6 * Mth.ONE + Mth.ONE / 4, CAM_UP = 2 * Mth.ONE + Mth.ONE * 3 / 10;
    private static final int ONE = Mth.ONE;

    /** Ширина круговой панорамы (пикс): ровно round(2*pi*F) = 576 -> 1:1 с камерой, 0 мерцания! */
    static final int PAN_W = 576;

    City t;
    int skyTop, glow;
    /** Сколько точек вперёд: в центре дома высокие и закрывают даль - меньше. */
    private int ahead0 = AHEAD;
    private final int[] skyRow = new int[H];
    private final byte[] groundBand = new byte[H];
    /** Двухслойные силуэты дальних небоскрёбов (576 направлений = 1:1 по пикселям), огоньки и маячки. */
    private final byte[] profFar = new byte[PAN_W], profNear = new byte[PAN_W];
    private final int[] dots = new int[PAN_W];
    private final byte[] beacon = new byte[PAN_W];

    // палитра (5 ступеней дымки): pal[k * 5 + d]
    static final int P_ROAD_A = 0, P_ROAD_B = 1, P_CURB = 2, P_SIDE = 3, P_LINE = 4, P_YLINE = 5, P_POLE = 6,
        P_LAMP = 7, P_BAR = 8, P_BAR_T = 9, P_PLATE = 10, P_POST = 11, P_B0 = 12, P_E0 = 16, P_WHITE = 20,
        P_SHOP = 21, P_EDGE = 22, P_CHEV = 23, NP = 24;
    private final int[] pal = new int[NP * 5];
    /** Окна: светлые (3 цвета) и тёмное стекло, дымка слабее (свет виден далеко). */
    private final int[] win = new int[4 * 5];
    /** Пятно фонаря и отражение (прибавляемый свет) по ступеням дали. */
    private final int[] pool = new int[5], refl = new int[5], lit = new int[5];
    private int lampCol;

    // маски слов вывесок: {ширина, высота, слов в строке, биты...}
    private int[][] words;
    /** Номера в списке рисования. */
    private static final int ID_WALL = 128, ID_LAMP = 256, ID_SIGN = 384, ID_BAR = 512, ID_BOARD = 640,
        ID_CHEV = 768, ID_CAR = 1024, ID_VAN = 1100;

    // Кольцевой буфер 3D-искр при касаниях и нитро (0 new в кадре!)
    private static final int MAX_SP = 24;
    private final int[] spX = new int[MAX_SP], spY = new int[MAX_SP], spZ = new int[MAX_SP];
    private final int[] spVx = new int[MAX_SP], spVy = new int[MAX_SP], spVz = new int[MAX_SP];
    private final int[] spCol = new int[MAX_SP];
    private final byte[] spLife = new byte[MAX_SP];
    private int spHead, spRng = 0x13579BDF;

    View() {
        shadowFix = 0x060608;
        lodZ = 960;
    }

    // ================= район =================

    void setCity(City c) {
        t = c;
        int d = c.district;
        int[] base = new int[NP];
        int[] wl;
        if (d == City.PORT) {
            skyTop = 0x060710;
            glow = 0x423020;
            base[P_ROAD_A] = 0x26282F;
            base[P_ROAD_B] = 0x2B2D35;
            base[P_SIDE] = 0x201E1D;
            base[P_B0] = 0x301F1D;
            base[P_B0 + 1] = 0x34281B;
            base[P_B0 + 2] = 0x262B30;
            base[P_B0 + 3] = 0x1A2B2C;
            lampCol = 0xFFB458;
            base[P_EDGE] = 0xE8A848;
            base[P_CHEV] = 0xFF9820;
            wl = new int[] {0xB88440, 0xC4A05C, 0x9C6C34, 0x151820};
        } else if (d == City.CENTER) {
            skyTop = 0x050612;
            glow = 0x322254;
            base[P_ROAD_A] = 0x21242E;
            base[P_ROAD_B] = 0x262A36;
            base[P_SIDE] = 0x1E1F2A;
            base[P_B0] = 0x202234;
            base[P_B0 + 1] = 0x2A2236;
            base[P_B0 + 2] = 0x1A2432;
            base[P_B0 + 3] = 0x2D2E3C;
            lampCol = 0xC8DCFF;
            base[P_EDGE] = 0x78E0FF;
            base[P_CHEV] = 0x38F4FF;
            wl = new int[] {0xC8A25A, 0xA8B4CC, 0x6C90CC, 0x121624};
        } else {
            skyTop = 0x040712;
            glow = 0x203458;
            base[P_ROAD_A] = 0x252932;
            base[P_ROAD_B] = 0x2A2F3A;
            base[P_SIDE] = 0x10141A;
            base[P_B0] = 0x1D2234;
            base[P_B0 + 1] = 0x242838;
            base[P_B0 + 2] = 0x182030;
            base[P_B0 + 3] = 0x282C38;
            lampCol = 0xFFD890;
            base[P_EDGE] = 0xDCE8FF;
            base[P_CHEV] = 0xFFC028;
            wl = new int[] {0xCCA868, 0x9CB0D4, 0x5C84C4, 0x111622};
        }
        base[P_CURB] = 0x7A808E;
        base[P_LINE] = 0xDCDCD4;
        base[P_YLINE] = 0xF0C438;
        base[P_POLE] = 0x3C4048;
        base[P_LAMP] = lampCol;
        base[P_BAR] = 0x5A606A;
        base[P_BAR_T] = 0x98A2B0;
        base[P_PLATE] = 0x120A1C;
        base[P_POST] = 0x34383E;
        base[P_WHITE] = 0xF0F0F0;
        base[P_SHOP] = 0x9A8458;
        for (int k = 0; k < 4; k++) {
            base[P_E0 + k] = Mth.shade(base[P_B0 + k], 165);
        }
        fogPalette(base, NP, glow, pal);
        for (int k = 0; k < 4; k++) {
            for (int b = 0; b < 5; b++) {
                win[k * 5 + b] = Mth.mix(wl[k], glow, FOGT[b] / 2);
            }
        }
        for (int b = 0; b < 5; b++) {
            int k = 48 - b * 9;
            pool[b] = Mth.shade(lampCol, k);
            refl[b] = Mth.shade(lampCol, k + 18);
            lit[b] = addPx(pal[P_ROAD_A * 5 + b], pool[b]);
        }
        for (int y = 0; y < H; y++) {
            int k = y >= horizon ? 256 : y * 256 / horizon;
            skyRow[y] = Mth.mix(skyTop, glow, k * k >> 8);
            int down = sp * F - cp * (CY * 2 - 2 * y - 1) / 2;
            int z = down <= 0 ? 1 << 20 : (int) (((long) (CAM_UP >> 11) * F << 16) / down);
            groundBand[y] = (byte) (y < horizon ? 4 : band(z));
        }
        // Монолитные двухслойные силуэты мегаполиса (576 пикс = 1:1 по экрану — 0 мерцания!)
        int r = 99 + d * 17;
        int i = 0;
        while (i < PAN_W) {
            r = r * 1103515245 + 12345;
            int w = 5 + ((r >>> 10) & 7);
            int h = 6 + ((r >>> 14) % (d == City.HIGHWAY ? 24 : d == City.CENTER ? 22 : 12));
            for (int k = 0; k < w && i < PAN_W; k++, i++) {
                profFar[i] = (byte) h;
            }
        }
        r = 777 + d * 43;
        i = 0;
        while (i < PAN_W) {
            r = r * 1103515245 + 12345;
            int w = 4 + ((r >>> 10) & 7);
            int h = 4 + ((r >>> 14) % (d == City.HIGHWAY ? 22 : d == City.CENTER ? 18 : 10));
            if (((r >>> 20) & 7) == 0) {
                h = 2;
            }
            int bits = 0;
            for (int k = 2; k < h - 1 && k < 30; k += 3) {
                r = r * 1103515245 + 12345;
                if (((r >>> 16) & 7) < 2) {
                    bits |= 1 << k;
                }
            }
            boolean hasSpire = h >= 14 && ((r >>> 24) & 3) == 0;
            int mid = w >> 1;
            for (int k = 0; k < w && i < PAN_W; k++, i++) {
                boolean sp0 = hasSpire && k == mid;
                profNear[i] = (byte) (sp0 ? h + 3 : h);
                beacon[i] = (byte) (sp0 ? 1 : 0);
                dots[i] = (k > 0 && k < w - 1 && (k & 1) == 1) ? bits : 0;
            }
        }
        for (int k = 0; k < MAX_SP; k++) {
            spLife[k] = 0;
        }
        spHead = 0;
        words = makeWords(City.WORDS[d]);
        ahead0 = d == City.CENTER ? 32 : AHEAD;
        camInit = false;
    }

    /**
     * Самопроверка: слова вывесок - не шрифтом телефона (у телефона и ПК шрифты разные), а
     * одинаковым узором 6 x 7 на букву: отпечаток кадра совпадает бит в бит.
     */
    void fixedWords() {
        String[] w = City.WORDS[t.district];
        for (int k = 0; k < w.length; k++) {
            int ww = w[k].length() * 6, hh = 7;
            int[] m = new int[3 + ww * hh];
            m[0] = ww;
            m[1] = hh;
            for (int y = 0; y < hh; y++) {
                for (int x = 0; x < ww; x++) {
                    m[3 + y * ww + x] = (x % 6) < 5 && ((x + y + w[k].charAt(x / 6)) & 3) != 0 ? 1 : 0;
                }
            }
            words[k] = m;
        }
    }

    /** Маски слов (шрифт телефона - один раз при загрузке района). */
    private static int[][] makeWords(String[] w) {
        Font f = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        int[][] r = new int[w.length][];
        for (int k = 0; k < w.length; k++) {
            String s = w[k];
            int ww = Math.max(1, f.stringWidth(s)), hh = f.getHeight();
            Image im = Image.createImage(ww, hh);
            Graphics g = im.getGraphics();
            g.setColor(0);
            g.fillRect(0, 0, ww, hh);
            g.setColor(0xFFFFFF);
            g.setFont(f);
            g.drawString(s, 0, 0, Graphics.TOP | Graphics.LEFT);
            int[] rgb = new int[ww];
            // обрезать пустые строки сверху и снизу
            int y0 = hh, y1 = -1;
            int[] rows = new int[hh * ww];
            for (int y = 0; y < hh; y++) {
                im.getRGB(rgb, 0, ww, 0, y, ww, 1);
                for (int x = 0; x < ww; x++) {
                    if (((rgb[x] >> 8) & 0xFF) > 0x80) {
                        rows[y * ww + x] = 1;
                        y0 = Math.min(y0, y);
                        y1 = Math.max(y1, y);
                    }
                }
            }
            if (y1 < y0) {
                y0 = 0;
                y1 = 0;
            }
            int h = y1 - y0 + 1;
            int[] m = new int[3 + ww * h];
            m[0] = ww;
            m[1] = h;
            for (int y = 0; y < h; y++) {
                System.arraycopy(rows, (y + y0) * ww, m, 3 + y * ww, ww);
            }
            r[k] = m;
        }
        return r;
    }

    // ================= камера =================

    private boolean camInit;

    /** Подтянуть камеру к машине (каждый шаг физики). */
    void follow(Car c) {
        int au = Math.max(Mth.abs(c.u), 3 * ONE);
        int beta = Mth.clamp(Mth.div(c.v, au), -ONE / 2, ONE / 2);
        int want = c.hd + Mth.radToA(c.u < 0 ? 0 : beta / 2);
        if (!camInit) {
            camH = want;
            camInit = true;
        } else {
            camH += (want - camH) >> 3;
        }
        camY = c.y + CAM_UP;
        camX = c.x - Mth.mul(Mth.sin(camH), CAM_BACK);
        camZ = c.z - Mth.mul(Mth.cos(camH), CAM_BACK);
        // камера не уходит в дома
        City tr = t;
        int i = c.idx;
        int lat = Mth.mul(camX - tr.px[i], tr.hc[i]) - Mth.mul(camZ - tr.pz[i], tr.hs[i]);
        int lim = Math.min(tr.side - ONE, tr.wall + 2 * ONE);
        if (lat > lim || lat < -lim) {
            int over = lat > 0 ? lat - lim : lat + lim;
            camX -= Mth.mul(tr.hc[i], over);
            camZ += Mth.mul(tr.hs[i], over);
        }
        if (c.shake > 0) {
            int amp = c.shake * 1000;
            int sx = (c.shake & 1) == 0 ? amp : -amp;
            int sy = ((c.shake >> 1) & 1) == 0 ? (amp >> 1) : -(amp >> 1);
            camX += Mth.mul(Mth.cos(camH), sx);
            camZ -= Mth.mul(Mth.sin(camH), sx);
            camY += sy;
        }
        stepSparks(c);
    }

    /** Кольцевой буфер 3D-искр (при ударе о бордюр/соперника и впрыске нитро; 0 new!). */
    private void stepSparks(Car c) {
        for (int i = 0; i < MAX_SP; i++) {
            if (spLife[i] > 0) {
                spLife[i]--;
                spX[i] += spVx[i];
                spY[i] += spVy[i];
                spZ[i] += spVz[i];
                spVy[i] -= 1500;
                if (spY[i] < 0) spY[i] = 0;
            }
        }
        if (c.hit > 2 * ONE || c.bump != 0) {
            int hx = c.hit > 2 * ONE && c.hitImp > 0 ? c.hitX : c.x;
            int hz = c.hit > 2 * ONE && c.hitImp > 0 ? c.hitZ : c.z;
            for (int k = 0; k < 4; k++) {
                spawnSpark(hx, c.y + ONE / 2, hz, (k & 1) == 0 ? 0xFFF058 : 0xFF7020, 10);
            }
        } else if (c.burning() && (tick & 1) == 0) {
            int s0 = Mth.sin(c.hd), c0 = Mth.cos(c.hd);
            spawnSpark(c.x - Mth.mul(s0, ONE * 2), c.y + ONE / 3, c.z - Mth.mul(c0, ONE * 2), 0x60C8FF, 7);
        }
    }

    private void spawnSpark(int x, int y, int z, int col, int life) {
        spRng = spRng * 1103515245 + 12345;
        int rx = (((spRng >>> 16) & 63) - 32) << 7;
        int rz = (((spRng >>> 10) & 63) - 32) << 7;
        int idx = spHead;
        if (++spHead >= MAX_SP) spHead = 0;
        spX[idx] = x + rx;
        spY[idx] = y;
        spZ[idx] = z + rz;
        spVx[idx] = rx >> 1;
        spVy[idx] = (ONE / 10) + (((spRng >>> 22) & 15) << 8);
        spVz[idx] = rz >> 1;
        spCol[idx] = col;
        spLife[idx] = (byte) life;
    }

    /** Камера гаража: вокруг стоящей машины на угол ang (единицы угла), 5.6 м, чуть выше крыши. */
    void showroom(Car c, int ang) {
        camH = c.hd + 0x80000000 + ang;
        camY = c.y + ONE * 3 / 2;
        int d = 5 * ONE + ONE / 4;
        camX = c.x - Mth.mul(Mth.sin(camH), d);
        camZ = c.z - Mth.mul(Mth.cos(camH), d);
        camInit = false;
    }

    void resetCam() {
        camInit = false;
    }

    // ================= кадр =================

    private static final int MAXR = AHEAD + 8;
    /** Точки поперечника: 6 на строку (-фасад, -бордюр, -край, +край, +бордюр, +фасад). */
    private final int[] cx6 = new int[MAXR * 6], cy6 = new int[MAXR * 6], cz6 = new int[MAXR * 6];
    private final int[] ccx = new int[MAXR], ccy = new int[MAXR], ccz = new int[MAXR];
    private final int[] cnx = new int[MAXR], cny = new int[MAXR], cnz = new int[MAXR];
    private final int[] ctx = new int[MAXR], cty = new int[MAXR], ctz = new int[MAXR];
    private final int[] rowIdx = new int[MAXR];
    private int rows;
    final int[] items = new int[400];
    int nItems;
    /** Необязательный профилировщик стадий (мс накоплено): [0]фон, [1]земля, [2]огни, [3]мир+машины. */
    int[] prof;
    /** Торцы домов, фонари, вывески, щиты и неоновые шевроны поворотов. */
    private final int[] wR = new int[64], lR = new int[64], sR = new int[32], bR = new int[16], cR = new int[48];
    private int nw, nl, ns, nbd, nch;
    /** Шаг заезда (мерцание пламени). */
    int tick;

    /** Нарисовать кадр заезда r (машина игрока - cars[0], её фары и камера). */
    void render(Race r) {
        renderCars(r.cars, r.nc, r, true);
    }

    /** Кадр с машинами cs[0..n) (0 - игрок: фары), попутными из r (может быть null). */
    void renderCars(Car[] cs, int n, Race r, boolean heads) {
        beginFrame();
        zOn = false;
        zWrite = true;
        zBias = 0;
        flatIz = 0;
        nextTag = 0;
        long tp = prof != null ? System.currentTimeMillis() : 0;
        background();
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[0] += (int) (t1 - tp);
            tp = t1;
        }
        City tr = t;
        Car car = cs[0];
        int cr = Mth.cos(camH - tr.hd[car.idx]);
        int back = 3 + (((ONE - cr) * 20) >> 16), ahead = ahead0 + 3 - back;
        int i0 = Math.max(0, car.idx - back);
        int iEnd = Math.min(tr.n - 2, car.idx + ahead);
        rows = 0;
        nw = 0;
        nl = 0;
        ns = 0;
        nbd = 0;
        nch = 0;
        int ch4 = ch >> 4, sh4 = sh >> 4, sp4 = sp >> 4, cp4 = cp >> 4;
        for (int i = i0; i <= iEnd; ) {
            int ro = rows++;
            rowIdx[ro] = i;
            toCam(tr.px[i], 0, tr.pz[i]);
            int x0 = tx, y0 = ty, z0 = tz;
            int a = tr.hd[i];
            int sa = Mth.sin(a) >> 4, ca = Mth.cos(a) >> 4;
            int nx = (ca * ch4 + sa * sh4) >> 8;
            int nf = (ca * sh4 - sa * ch4) >> 8;
            cnx[ro] = nx;
            cny[ro] = ((nf >> 4) * sp4) >> 8;
            cnz[ro] = ((nf >> 4) * cp4) >> 8;
            int tx0 = (sa * ch4 - ca * sh4) >> 8;
            int tf = (sa * sh4 + ca * ch4) >> 8;
            ctx[ro] = tx0;
            cty[ro] = ((tf >> 4) * sp4) >> 8;
            ctz[ro] = ((tf >> 4) * cp4) >> 8;
            ccx[ro] = x0;
            ccy[ro] = y0;
            ccz[ro] = z0;
            int o = ro * 6;
            pt(o, ro, -tr.side);
            pt(o + 1, ro, -tr.wall);
            pt(o + 2, ro, -tr.halfW);
            pt(o + 3, ro, tr.halfW);
            pt(o + 4, ro, tr.wall);
            pt(o + 5, ro, tr.side);
            if (i == iEnd) {
                break;
            }
            int step = (i - car.idx < DETAIL && car.idx - i < DETAIL) || (i & 1) != 0 ? 1 : 2;
            i = Math.min(iEnd, i + step);
        }
        // ---- 2) плоская земля: рисуется ДО Z-объектов быстрым System.arraycopy (zOn = false) ----
        for (int ro = rows - 2; ro >= 0; ) {
            int a = ro;
            int h0 = tr.hd[rowIdx[ro + 1]];
            int b0 = band(Math.min(cz6[ro * 6 + 2], cz6[ro * 6 + 3]));
            while (a > 0 && ro + 1 - a < 10 && tr.hd[rowIdx[a]] == h0 && tr.hd[rowIdx[a - 1]] == h0
                    && band(Math.min(cz6[(a - 1) * 6 + 2], cz6[(a - 1) * 6 + 3])) == b0
                    && ((rowIdx[a] - rowIdx[a - 1] == 1) == (rowIdx[ro + 1] - rowIdx[ro] == 1))) {
                a--;
            }
            ground(a, ro + 1);
            ro = a - 1;
        }
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[1] += (int) (t1 - tp);
            tp = t1;
        }
        marks(0, rows - 1);
        lights(cs, n, heads);
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[2] += (int) (t1 - tp);
            tp = t1;
        }
        // ---- 3) стоящее: включаем быстрый int[] Z-буфер с эпохой (front-to-back!) ----
        boolean useZ = zb == null;
        if (useZ) {
            nextZEpoch();
            nextTag = 0;
            zOn = true;
            zTagged = true;
        }
        nItems = 0;
        skipF[0] = 0;
        skipF[1] = 0;
        skipB[0] = 0;
        skipB[1] = 0;
        for (int ro = 0; ro + 1 < rows; ro++) {
            int j = tr.jOf(rowIdx[ro]);
            int o = ro * 6;
            for (int s = 0; s < 2; s++) {
                int p = s == 0 ? o : o + 5;
                int bi = tr.bAt[s][j];
                if (bi >= 0) {
                    // фасад одним куском по прямой: тот же дом, тот же курс, до 6 строк
                    int e = ro + 1;
                    if (ro >= skipF[s]) {
                        int h0 = tr.hd[rowIdx[ro]];
                        while (e < rows - 1 && e - ro < 6 && tr.hd[rowIdx[e]] == h0 && tr.hd[rowIdx[e + 1]] == h0
                                && tr.bAt[s][tr.jOf(rowIdx[e])] == bi) {
                            e++;
                        }
                        if (tr.hd[rowIdx[e]] != h0 && e > ro + 1) {
                            e--;
                        }
                        span[ro * 2 + s] = e;
                        skipF[s] = e;
                        int zr = Math.max(cz6[p], cz6[e * 6 + (s == 0 ? 0 : 5)]);
                        if (zr >= NEAR) {
                            items[nItems++] = zr << 11 | (ro * 2 + s);
                        }
                    }
                    // торец: начало дома после промежутка или конец перед промежутком
                    int i = rowIdx[ro];
                    if (nw < wR.length && (j == tr.bS[bi] && (j == 0 || tr.bAt[s][j - 1] < 0))) {
                        addWall(ro, s, 0);
                    }
                    if (nw < wR.length && j + 1 == tr.bE[bi] && rowIdx[ro + 1] == i + 1 && (j + 1 >= tr.L || tr.bAt[s][j + 1] < 0)) {
                        addWall(ro + 1, s, 1);
                    }
                }
                if (tr.district == City.HIGHWAY && ro >= skipB[s]) {
                    int e = ro + 1;
                    int h0 = tr.hd[rowIdx[ro]];
                    while (e < rows - 1 && e - ro < 8 && tr.hd[rowIdx[e]] == h0 && tr.hd[rowIdx[e + 1]] == h0) {
                        e++;
                    }
                    spanB[ro * 2 + s] = e;
                    skipB[s] = e;
                    int pb = s == 0 ? o + 1 : o + 4;
                    int zr = Math.max(cz6[pb], cz6[e * 6 + (s == 0 ? 1 : 4)]);
                    if (zr >= NEAR) {
                        items[nItems++] = zr << 11 | (ID_BAR + ro * 2 + s);
                    }
                }
            }
            // Неоновые шевроны на внешней стороне крутых поворотов (помогают читать трассу заранее!)
            int cv = tr.curv[j];
            if ((cv > 1100 || cv < -1100) && (j & 1) == 0 && nch < cR.length && ccz[ro] >= NEAR * 2 && ccz[ro] < 4800) {
                int outSide = cv > 0 ? 0 : 1; // поворот вправо -> шеврон на левом внешнем краю
                int pc = ro * 6 + (outSide == 0 ? 1 : 4);
                int zc = cz6[pc];
                if (zc >= NEAR * 2) {
                    cR[nch] = ro * 2 + outSide;
                    items[nItems++] = (zc - 1) << 11 | (ID_CHEV + nch);
                    nch++;
                }
            }
            int f = tr.feat[j];
            if ((f & (City.FL_LAMP_L | City.FL_LAMP_R)) != 0) {
                for (int s = 0; s < 2; s++) {
                    if ((f & (s == 0 ? City.FL_LAMP_L : City.FL_LAMP_R)) != 0 && nl < lR.length) {
                        int z = lampZ(ro, s);
                        if (z >= NEAR * 2) {
                            lR[nl] = ro * 2 + s;
                            items[nItems++] = (z - 1) << 11 | (ID_LAMP + nl);
                            nl++;
                        }
                    }
                }
            }
            if ((f & (City.FL_SIGN_L | City.FL_SIGN_R)) != 0) {
                for (int s = 0; s < 2; s++) {
                    if ((f & (s == 0 ? City.FL_SIGN_L : City.FL_SIGN_R)) != 0 && ns < sR.length) {
                        int z = ccz[ro];
                        if (z >= NEAR * 2) {
                            sR[ns] = ro * 2 + s;
                            items[nItems++] = (z - 2) << 11 | (ID_SIGN + ns);
                            ns++;
                        }
                    }
                }
            }
            if ((f & City.FL_BOARD) != 0 && nbd < bR.length && ccz[ro] >= NEAR * 2) {
                bR[nbd] = ro;
                items[nItems++] = (ccz[ro] - 1) << 11 | (ID_BOARD + nbd);
                nbd++;
            }
        }
        for (int k = 0; k < nw; k++) {
            int ro = wR[k] >> 2, s = (wR[k] >> 1) & 1;
            int p = ro * 6 + (s == 0 ? 0 : 5);
            int z = cz6[p];
            if (z >= NEAR) {
                items[nItems++] = z << 11 | (ID_WALL + k);
            }
        }
        // машины - по ближней точке кузова
        for (int k = 0; k < n; k++) {
            int z = nearZ(cs[k]);
            if (z > NEAR && z < 8000) {
                items[nItems++] = z << 11 | (ID_CAR + k);
            }
        }
        if (r != null) {
            for (int k = 0; k < r.tn; k++) {
                r.trafficPose(k);
                int z = nearZ(r.tCar[k]);
                if (z > NEAR && z < 7000) {
                    items[nItems++] = z << 11 | (ID_VAN + k);
                }
            }
        }
        if (useZ) {
            // Ближние первыми (front-to-back) -> early-Z мгновенно отсекает дальние фасады и их окна!
            sortAsc(items, nItems);
        } else {
            sortDesc(items, nItems);
        }
        for (int k = 0; k < nItems; k++) {
            int it = items[k];
            int id = it & 2047;
            int bnd = band(it >> 11);
            zMode = 0;
            if (id < ID_WALL) {
                curItem = 7 << 16 | id;
                facade(id >> 1, id & 1, bnd);
            } else if (id < ID_LAMP) {
                curItem = 7 << 16 | 1 << 12 | (id - ID_WALL);
                wall(id - ID_WALL, bnd);
            } else if (id < ID_SIGN) {
                curItem = 2 << 16 | (id - ID_LAMP);
                lamp(id - ID_LAMP, bnd);
            } else if (id < ID_BAR) {
                curItem = 8 << 16 | (id - ID_SIGN);
                sign(id - ID_SIGN, bnd);
            } else if (id < ID_BOARD) {
                curItem = 9 << 16 | (id - ID_BAR);
                barrier((id - ID_BAR) >> 1, id & 1, bnd);
            } else if (id < ID_CHEV) {
                curItem = 8 << 16 | 1 << 12 | (id - ID_BOARD);
                board(id - ID_BOARD, bnd);
            } else if (id < ID_CAR) {
                curItem = 9 << 16 | 1 << 12 | (id - ID_CHEV);
                chevron(id - ID_CHEV, bnd);
            } else if (id < ID_VAN) {
                Car c = cs[id - ID_CAR];
                curItem = 3 << 16 | (id - ID_CAR) << 8;
                drawCar(c, false);
                if (c.burning()) {
                    flame(c);
                }
            } else {
                curItem = 3 << 16 | (id - ID_CAR) << 8;
                drawCar(r.tCar[id - ID_VAN], false);
            }
        }
        if (useZ) {
            drawSparks();
        }
        if (prof != null) {
            prof[3] += (int) (System.currentTimeMillis() - tp);
        }
        zOn = false;
        add = false;
    }

    /** Неоновый шеврон на внешнем крае крутого поворота (читаемость трассы + стиль NFS Underground). */
    private void chevron(int k, int bnd) {
        int e = cR[k];
        int ro = e >> 1, s = e & 1, sg = s == 0 ? -1 : 1;
        int off = sg * (t.wall + ONE / 4);
        int w = sg * ONE * 5 / 10;
        // Тёмная стойка + яркая неоновая световая панель
        gv(ro, off, 0, 0);
        gv(ro, off + w, 0, 0);
        gv(ro, off + w, 0, ONE * 17 / 10);
        gv(ro, off, 0, ONE * 17 / 10);
        poly(pal[P_POST * 5 + bnd]);
        int oldBias = zBias;
        boolean oldWz = zWrite;
        zWrite = false;
        zBias = 2 << 16;
        gv(ro, off + sg * ONE / 12, 0, ONE * 8 / 10);
        gv(ro, off + w - sg * ONE / 12, 0, ONE * 8 / 10);
        gv(ro, off + w - sg * ONE / 12, 0, ONE * 15 / 10);
        gv(ro, off + sg * ONE / 12, 0, ONE * 15 / 10);
        poly(pal[P_CHEV * 5 + (bnd >> 1)]);
        zWrite = oldWz;
        zBias = oldBias;
    }

    /** 3D-искры из кольцевого буфера (с проверкой Z-буфера, 0 new!). */
    private void drawSparks() {
        int[] f = fb, zb0 = zbuf;
        int base = zBase;
        for (int i = 0; i < MAX_SP; i++) {
            int lf = spLife[i];
            if (lf <= 0) continue;
            toCamCar(spX[i], spY[i], spZ[i]);
            if (tz < NEAR * 2 || tz > 2000) continue;
            int sx = CX + tx * F / tz;
            int sy = CY - ty * F / tz;
            if (sx < 1 || sx >= W - 1 || sy < 1 || sy >= H - 1) continue;
            int z = base + (izOf(tz) << 10) + (2 << 16);
            int p = sy * W + sx;
            int c = spCol[i];
            if (z >= zb0[p]) {
                f[p] = c;
                if (lf > 4 && z >= zb0[p + 1]) f[p + 1] = c;
            }
        }
    }

    /** Конец куска фасада/отбойника, начатого в строке (ro * 2 + сторона); с какой строки ещё не взято. */
    private final int[] span = new int[MAXR * 2], spanB = new int[MAXR * 2], skipF = new int[2], skipB = new int[2];

    private void addWall(int ro, int s, int end) {
        wR[nw++] = ro << 2 | s << 1 | end;
    }

    /** Точка поперечника: строка ro, смещение off (16.16 м) на земле. */
    private void pt(int o, int ro, int off) {
        int m = off >> 6;
        cx6[o] = ccx[ro] + ((cnx[ro] >> 5) * m >> 16);
        cy6[o] = ccy[ro] + ((cny[ro] >> 5) * m >> 16);
        cz6[o] = ccz[ro] + ((cnz[ro] >> 5) * m >> 16);
    }

    /** Точка у строки ro: смещение off, вдоль al, высота up (16.16 м) -> v(). */
    private void gv(int ro, int off, int al, int up) {
        lpc(ro, off, al, up);
        v(qx0, qy0, qz0);
    }

    private int qx0, qy0, qz0;

    /** То же, в qx0/qy0/qz0 (камера, ду). */
    private void lpc(int ro, int off, int al, int up) {
        int m = off >> 6, a = al >> 6, u = up >> 6;
        qx0 = ccx[ro] + ((cnx[ro] >> 5) * m >> 16) + ((ctx[ro] >> 5) * a >> 16);
        qy0 = ccy[ro] + ((cny[ro] >> 5) * m >> 16) + ((cty[ro] >> 5) * a >> 16) + ((cp >> 5) * u >> 16);
        qz0 = ccz[ro] + ((cnz[ro] >> 5) * m >> 16) + ((ctz[ro] >> 5) * a >> 16) - ((sp >> 5) * u >> 16);
    }

    // ================= фон =================

    private void background() {
        int[] f = fb;
        if (zb != null) {
            for (int i = 0; i < zb.length; i++) {
                zb[i] = 1e9;
                ib[i] = 0;
            }
        }
        int hz = horizon;
        for (int y = 0; y < hz; y++) {
            int c = skyRow[y];
            int o = y * W;
            if (y > 0 && skyRow[y - 1] == c) {
                System.arraycopy(f, o - W, f, o, W);
            } else {
                for (int x = 0; x < W; x++) {
                    f[o + x] = c;
                }
            }
        }
        // звёзды, луна и двухслойные небоскрёбы — монолитно в 576px (1:1 с камерой, 0 мерцания!)
        int ox = ((camH >>> 16) * PAN_W) >>> 16;
        for (int k = 0; k < 28; k++) {
            int xx = (k * 23 + 17) - ox;
            if (xx < 0) xx += PAN_W;
            else if (xx >= PAN_W) xx -= PAN_W;
            if (xx < W) {
                int yy = 2 + ((k * 37) % (hz - 24));
                f[yy * W + xx] = (k & 3) == 0 ? 0x98A2C0 : 0x5C6480;
            }
        }
        int mx = (120 + t.district * 170) - ox;
        if (mx < -16) mx += PAN_W;
        else if (mx >= PAN_W - 16) mx -= PAN_W;
        if (mx > -10 && mx < W + 10) {
            int cy0 = 13;
            int halo = Mth.mix(skyTop, 0xD8D8C8, 45);
            for (int y = -7; y <= 7; y++) {
                for (int x = -7; x <= 7; x++) {
                    int rr = x * x + y * y;
                    int xx = mx + x;
                    if (rr <= 49 && xx >= 0 && xx < W) {
                        f[(cy0 + y) * W + xx] = rr <= 16 ? 0xEFEAD4 : rr <= 26 ? 0xB8B4A0 : halo;
                    }
                }
            }
        }
        // земля: тротуар со ступенью дымки по строке
        int o = hz * W;
        int g = pal[P_SIDE * 5 + groundBand[hz]];
        for (int x = 0; x < W; x++) {
            f[o + x] = g;
        }
        for (int y = hz + 1; y < H; y++) {
            int c = pal[P_SIDE * 5 + groundBand[y]];
            if (c == g) {
                System.arraycopy(f, (y - 1) * W, f, y * W, W);
            } else {
                o = y * W;
                for (int x = 0; x < W; x++) {
                    f[o + x] = c;
                }
                g = c;
            }
        }
        // Двухслойный горизонт небоскрёбов с огоньками и красными маячками на шпилях (1:1 по x)
        int silFar = Mth.mix(skyTop, glow, 95);
        int silNear = Mth.mix(skyTop, glow, 45);
        int dotCol = Mth.mix(0xC8A060, glow, 100);
        byte[] pf = profFar, pn = profNear, bc = beacon;
        int[] dt = dots;
        for (int x = 0; x < W; x++) {
            int ai = ox + x;
            if (ai >= PAN_W) ai -= PAN_W;
            int hf = pf[ai], hn = pn[ai];
            int bits = dt[ai];
            for (int k = hn + 1; k <= hf; k++) {
                int y = hz - k;
                if (y >= 0) {
                    f[y * W + x] = silFar;
                }
            }
            for (int k = 1; k <= hn; k++) {
                int y = hz - k;
                if (y >= 0) {
                    f[y * W + x] = (bits & (1 << k)) != 0 ? dotCol : silNear;
                }
            }
            if (bc[ai] != 0) {
                int y = hz - hn;
                if (y >= 0) {
                    f[y * W + x] = 0xFF3838;
                }
            }
        }
    }

    // ================= земля =================

    /** Земля от строки ra до rb (одним куском на прямой): дорога, бордюры вблизи, разметка по строкам. */
    private void ground(int ra, int rb) {
        City tr = t;
        int a = ra * 6, b = rb * 6;
        int i = rowIdx[ra];
        int bnd = band(Math.min(cz6[a + 2], cz6[a + 3]));
        boolean near = rowIdx[ra + 1] - i == 1 && bnd < 2;
        int id = curItem = 1 << 16 | 2 << 12 | (i & 0xFFF);
        q(a, b, 2, 3, pal[(rb - ra == 1 && ((i >> 1) & 1) != 0 ? P_ROAD_B : P_ROAD_A) * 5 + bnd]);
        if (near) {
            curItem = id | 1 << 12;
            q(a, b, 1, 2, pal[P_CURB * 5 + bnd]);
            q(a, b, 3, 4, pal[P_CURB * 5 + bnd]);
        }
    }

    /** Разметка строк ra..rb-1: чёткие краевые линии коридора трассы + разделительные полосы. */
    private void marks(int ra, int rb) {
        City tr = t;
        int hw = tr.halfW;
        int ew = ONE * 28 / 100;
        int i;
        curItem = 1 << 16 | 3 << 12 | (rowIdx[ra] & 0xFFF);
        for (int ro = ra; ro < rb; ro++) {
            i = rowIdx[ro];
            int bb = band(Math.min(cz6[ro * 6 + 2], cz6[ro * 6 + 3]));
            // Чёткие краевые линии вдоль обоих бордюров (сразу читается коридор дороги!)
            if (bb < 3) {
                int ec = pal[P_EDGE * 5 + bb];
                strip(ro, -hw, -hw + ew, ec);
                strip(ro, hw - ew, hw, ec);
            }
            if (rowIdx[ro + 1] - i == 1 && bb < 2) {
                int j = tr.jOf(i);
                if (tr.layout == City.STRIP) {
                    strip(ro, -ONE / 10, ONE / 10, pal[P_LINE * 5 + bb]);
                    if (i == tr.start || i == tr.finish) {
                        checker(ro, bb);
                    }
                } else {
                    if ((i & 3) < 2) {
                        int q4 = hw / 2;
                        strip(ro, -q4 - ONE / 12, -q4 + ONE / 12, pal[P_LINE * 5 + bb]);
                        strip(ro, q4 - ONE / 12, q4 + ONE / 12, pal[P_LINE * 5 + bb]);
                    }
                    strip(ro, -ONE / 11, ONE / 11, pal[P_YLINE * 5 + bb]);
                    if (j == 0 || (tr.layout == City.SPRINT && (i == tr.start || i == tr.finish))) {
                        checker(ro, bb);
                    }
                }
            } else if (bb < 3 && (i & 3) == 0 && tr.layout != City.STRIP) {
                strip(ro, -ONE / 6, ONE / 6, pal[P_YLINE * 5 + bb]);
            }
        }
    }

    private void q(int a, int b, int j0, int j1, int c) {
        v(cx6[a + j0], cy6[a + j0], cz6[a + j0]);
        v(cx6[a + j1], cy6[a + j1], cz6[a + j1]);
        v(cx6[b + j1], cy6[b + j1], cz6[b + j1]);
        v(cx6[b + j0], cy6[b + j0], cz6[b + j0]);
        poly(c);
    }

    /** Полоса на дороге от o0 до o1 между строками ro и ro+1. */
    private void strip(int ro, int o0, int o1, int c) {
        sv(ro, o0);
        sv(ro, o1);
        sv(ro + 1, o1);
        sv(ro + 1, o0);
        poly(c);
    }

    private void sv(int ro, int off) {
        int m = off >> 6;
        v(ccx[ro] + ((cnx[ro] >> 5) * m >> 16), ccy[ro] + ((cny[ro] >> 5) * m >> 16), ccz[ro] + ((cnz[ro] >> 5) * m >> 16));
    }

    /** Клетчатая линия старта/финиша поперёк дороги (белые клетки, 2 ряда по 0.8 м). */
    private void checker(int ro, int bnd) {
        int hw = t.halfW;
        int cells = 10;
        int c = pal[P_WHITE * 5 + bnd];
        for (int row = 0; row < 2; row++) {
            for (int k = row & 1; k < cells; k += 2) {
                int o0 = -hw + 2 * hw * k / cells, o1 = -hw + 2 * hw * (k + 1) / cells;
                int a0 = row * ONE * 8 / 10, a1 = a0 + ONE * 8 / 10;
                gv(ro, o0, a0, 0);
                gv(ro, o1, a0, 0);
                gv(ro, o1, a1, 0);
                gv(ro, o0, a1, 0);
                poly(c);
            }
        }
    }

    // ================= свет на земле =================

    /**
     * Пятна фонарей на асфальте - сплошным цветом «освещённого асфальта» (не сложением: так в 3 раза
     * дешевле на пиксель и широкие строки копируются), только в пределах дороги, до разметки.
     */
    private void pools() {
        City tr = t;
        int hw = tr.halfW;
        for (int ro = 0; ro < rows - 1; ro++) {
            int f = tr.feat[tr.jOf(rowIdx[ro])] & (City.FL_LAMP_L | City.FL_LAMP_R);
            if (f == 0 || ccz[ro] > 2600 || ccz[ro] < -400) {
                continue;
            }
            int bnd = band(ccz[ro]);
            for (int s = 0; s < 2; s++) {
                if ((f & (s == 0 ? City.FL_LAMP_L : City.FL_LAMP_R)) == 0) {
                    continue;
                }
                int sg = s == 0 ? -1 : 1;
                int c0 = sg * (tr.lampOff - 22 * ONE / 10);
                curItem = 1 << 16 | 4 << 12 | ro;
                int al = 55 * ONE / 10, ac = 26 * ONE / 10;
                int ci = Mth.clamp(c0 - ac, -hw, hw), co = Mth.clamp(c0 + ac, -hw, hw);
                int cm = Mth.clamp(c0, -hw, hw);
                gv(ro, cm, -al, 0);
                gv(ro, ci, -al / 2, 0);
                gv(ro, ci, al / 2, 0);
                gv(ro, cm, al, 0);
                gv(ro, co, al / 2, 0);
                gv(ro, co, -al / 2, 0);
                poly(lit[bnd]);
            }
        }
    }

    private void lights(Car[] cs, int n, boolean heads) {
        add = true;
        zMode = 2;
        Car p = cs[0];
        if (!heads) {
            // гараж: мягкий прожектор сверху вокруг машины
            int hw = p.sp.hw * 2048 + 2 * ONE, hl = p.sp.hl * 2048 + 2 * ONE;
            carQuad(p, -hw, -hl, hw, hl, 0x22202C);
            carQuad(p, -hw + ONE, -hl + ONE, hw - ONE, hl - ONE, 0x181620);
        }
        // Аккуратная неоновая подсветка строго по контуру кузова (свет/блики на дороге отключены ради скорости и чистоты)
        for (int k = 0; k < n; k++) {
            Car c = cs[k];
            if (c.glow != 0 && (k == 0 || carNear(c))) {
                int hw = c.sp.hw * 2048 + ONE * 18 / 100, hl = c.sp.hl * 2048 + ONE * 16 / 100;
                carQuad(c, -hw, -hl, hw, hl, Mth.shade(c.glow, 70));
            }
        }
        zMode = 0;
        add = false;
    }

    /** Машина ближе 30 м перед камерой (подсветка днища дальше не видна). */
    private boolean carNear(Car c) {
        int dx = (c.x - camX) >> 11, dz = (c.z - camZ) >> 11;
        int fw = (dx * sh + dz * ch) >> 16;
        return fw > 0 && fw < 960 && dx < 2000 && dx > -2000;
    }

    /** Трапеция фар на земле перед машиной c: ширина w0 у бампера, w1 вдали, длина len. */
    private void cone(Car c, int w0, int w1, int len, int col) {
        int z0 = c.sp.hl * 2048;
        curItem = 1 << 16 | 5 << 12;
        carDir(c);
        cpt(c, -w0, z0);
        cpt(c, w0, z0);
        cpt(c, w1, z0 + len);
        cpt(c, 0, z0 + len + len / 6);
        cpt(c, -w1, z0 + len);
        poly(col);
    }

    private void carQuad(Car c, int x0, int z0, int x1, int z1, int col) {
        curItem = 1 << 16 | 5 << 12 | 1;
        carDir(c);
        cpt(c, x0, z0);
        cpt(c, x1, z0);
        cpt(c, x1, z1);
        cpt(c, x0, z1);
        poly(col);
    }

    /** Точка земли в осях машины (вправо lx, вперёд lz; 16.16 м) -> v(). */
    private int ks, kc;

    /** Синус и косинус курса машины для cpt/fpt (раз на машину, не на вершину). */
    private void carDir(Vehicle c) {
        ks = Mth.sin(c.hd);
        kc = Mth.cos(c.hd);
    }

    private void cpt(Vehicle c, int lx, int lz) {
        int s = ks, co = kc;
        int wx = c.x + Mth.mul(s, lz) + Mth.mul(co, lx);
        int wz = c.z + Mth.mul(co, lz) - Mth.mul(s, lx);
        toCamCar(wx, c.ground, wz);
        v(tx, ty, tz);
    }

    /**
     * Отражения фонарей и вывесок на мокром асфальте: вертикальная полоса под источником до его
     * зеркального образа (точка на той же высоте под землёй) и ещё на треть дальше, с рябью (каждая
     * четвёртая строка пропущена), к низу тусклее.
     */
    private void reflections() {
        City tr = t;
        for (int ro = 0; ro < rows; ro++) {
            int z = ccz[ro];
            if (z > 2560 || z < NEAR * 3) {
                continue;
            }
            int j = tr.jOf(rowIdx[ro]);
            int f = tr.feat[j];
            int bnd = band(z);
            for (int s = 0; s < 2; s++) {
                int sg = s == 0 ? -1 : 1;
                if ((f & (s == 0 ? City.FL_LAMP_L : City.FL_LAMP_R)) != 0) {
                    int off = sg * (tr.lampOff - 18 * ONE / 10);
                    streak(ro, off, 75 * ONE / 10, refl[bnd], 0);
                }
                if ((f & (s == 0 ? City.FL_SIGN_L : City.FL_SIGN_R)) != 0) {
                    int b = tr.signAt[s][j];
                    if (b >= 0) {
                        int ws = signW(b);
                        int off = sg * (tr.side - ONE * 3 / 10 - ws / 2);
                        int c = Mth.shade(tr.bNeon[b] != 0 ? tr.bNeon[b] : City.NEON[b % City.NEON.length], 90 - bnd * 15);
                        streak(ro, off, signH(b), c, 1);
                    }
                }
            }
        }
    }

    /** Аккуратные мягкие блики у краёв дороги (без пунктирных «гусениц» посреди полотна). */
    private void streak(int ro, int off, int h, int col, int wide) {
        lpc(ro, off, 0, 0);
        int z0 = qz0;
        if (z0 < NEAR * 4) {
            return;
        }
        int sx = CX + qx0 * F / z0;
        int yF = CY - qy0 * F / z0;
        lpc(ro, off, 0, -h);
        if (qz0 < NEAR * 2) {
            return;
        }
        int yM = CY - qy0 * F / qz0;
        int len = Math.min(18, (yM - yF) * 2 / 3);
        int y1 = yF + len;
        int hw = wide > 0 ? 1 : 0;
        int xa = sx - hw, xb = sx + hw;
        if (xa < 0) xa = 0;
        if (xb > W - 1) xb = W - 1;
        if (yF < horizon) yF = horizon;
        if (y1 > H - 1) y1 = H - 1;
        int[] fbf = fb;
        int c1 = (Mth.shade(col, 150) & 0xFEFEFE) >> 1;
        int c2 = (Mth.shade(col, 85) & 0xFEFEFE) >> 1;
        int mid = (yF + y1) >> 1;
        for (int y = yF + 1; y <= y1; y++) {
            int ch2 = y < mid ? c1 : c2;
            int o = y * W;
            for (int x = xa; x <= xb; x++) {
                int pp = o + x;
                int s = ((fbf[pp] & 0xFEFEFE) >> 1) + ch2;
                fbf[pp] = ((s & 0x7F7F7F) << 1) | (((s & 0x808080) >> 7) * 0xFF);
            }
        }
    }

    // ================= дома =================

    /** Высота дома b (16.16 м). */
    private int bHeight(int b) {
        return t.bH[b] << 16;
    }

    private final int[] fr0 = new int[24], fr1 = new int[24];
    /** Циклический счётчик тегов (1..255) для 100% точной привязки окон и букв вывесок к zbuf. */
    private int nextTag;

    private int allocTag() {
        if (++nextTag > 255) nextTag = 1;
        return nextTag;
    }

    /** Фасад строки ro, стороны s: многоугольник и окна. */
    private void facade(int ro, int s, int bnd) {
        City tr = t;
        int j = tr.jOf(rowIdx[ro]);
        int b = tr.bAt[s][j];
        int e = span[ro * 2 + s];
        int p = ro * 6 + (s == 0 ? 0 : 5), q = e * 6 + (s == 0 ? 0 : 5);
        int hgt = bHeight(b);
        int hu = hgt >> 6;
        int uy = (cp >> 5) * hu >> 16, uz = (sp >> 5) * hu >> 16;
        int col = pal[(P_B0 + tr.bC[b]) * 5 + bnd];
        int tag = (zOn && zb == null) ? allocTag() : 0;
        zTag = tag;
        v(cx6[p], cy6[p], cz6[p]);
        v(cx6[q], cy6[q], cz6[q]);
        v(cx6[q], cy6[q] + uy, cz6[q] - uz);
        v(cx6[p], cy6[p] + uy, cz6[p] - uz);
        poly(col);
        zTag = 0;
        // вдоль фасада: метры от начала дома
        int ua = (j - tr.bS[b]) * City.STEP16;
        int ub = ua + (rowIdx[e] - rowIdx[ro]) * City.STEP16;
        if (bnd < 4) {
            windows(cx6[p], cy6[p], cz6[p], cx6[q], cy6[q], cz6[q], uy, uz, ua, ub, b, bnd, tag);
        }
    }

    /**
     * Окна фасада: по столбцам экрана между концами основания A и B (камера, ду).
     * При zOn == true проверка по zTag в младших 8 битах zbuf — 100% точность на любом наклоне PITCH!
     */
    private void windows(int ax, int ay, int az, int bx2, int by2, int bz2, int uy, int uz, int ua, int ub, int b,
            int bnd, int tag) {
        int zmin = NEAR + 16;
        if (az < zmin && bz2 < zmin) {
            return;
        }
        if (az < zmin || bz2 < zmin) {
            // обрезать основание по плоскости zmin
            int f = (int) (((long) (zmin - az) << 16) / (bz2 - az));
            int nx = ax + (int) (((long) (bx2 - ax) * f) >> 16), ny = ay + (int) (((long) (by2 - ay) * f) >> 16);
            int nu = ua + (int) (((long) (ub - ua) * f) >> 16);
            if (az < zmin) {
                ax = nx;
                ay = ny;
                az = zmin;
                ua = nu;
            } else {
                bx2 = nx;
                by2 = ny;
                bz2 = zmin;
                ub = nu;
            }
        }
        // верх фасада за камерой (дом вплотную): окна только до высоты, где верх ещё перед камерой
        int zlo = Math.min(az, bz2);
        int hv = ONE;
        if (zlo - uz < zmin) {
            hv = (int) (((long) (zlo - zmin) << 16) / uz);
            if (hv < ONE / 8) {
                return;
            }
            uy = (int) ((long) uy * hv >> 16);
            uz = (int) ((long) uz * hv >> 16);
        }
        int sxa = (CX << 4) + ax * F16 / az, sxb = (CX << 4) + bx2 * F16 / bz2;
        int yab = (CY << 4) - ay * F16 / az, ybb = (CY << 4) - by2 * F16 / bz2;
        int yat = az - uz > NEAR ? (CY << 4) - (ay + uy) * F16 / (az - uz) : -8000;
        int ybt = bz2 - uz > NEAR ? (CY << 4) - (by2 + uy) * F16 / (bz2 - uz) : -8000;
        // верхние углы: вертикальные рёбра на экране чуть наклонены (камера смотрит вниз) - окна только
        // в столбцах, которые внутри фасада и у основания, и у верха
        int sxat = az - uz > NEAR ? (CX << 4) + ax * F16 / (az - uz) : sxa;
        int sxbt = bz2 - uz > NEAR ? (CX << 4) + bx2 * F16 / (bz2 - uz) : sxb;
        if (sxa > sxb) {
            int k = sxa;
            sxa = sxb;
            sxb = k;
            k = yab;
            yab = ybb;
            ybb = k;
            k = yat;
            yat = ybt;
            ybt = k;
            k = sxat;
            sxat = sxbt;
            sxbt = k;
            k = ax;
            ax = bx2;
            bx2 = k;
            k = ay;
            ay = by2;
            by2 = k;
            k = az;
            az = bz2;
            bz2 = k;
            k = ua;
            ua = ub;
            ub = k;
        }
        int x0 = ((Math.max(sxa, sxat) + 15) >> 4) + 1, x1 = (Math.min(sxb, sxbt) >> 4) - 1;
        if (x0 < 0) {
            x0 = 0;
        }
        if (x1 > W - 1) {
            x1 = W - 1;
        }
        int span = sxb - sxa;
        if (x0 > x1 || span <= 0) {
            return;
        }
        // высота фасада на экране мала - окон не видно
        if (Math.max(yab - yat, ybb - ybt) < 4 * 16) {
            return;
        }
        City tr = t;
        int[] stl = tr.st;
        int hgt = tr.bH[b];
        int fh = stl[9] * ONE / 10, pitch = stl[10] * ONE / 10, ww = stl[11] * ONE / 10;
        int dens = stl[12];
        boolean shop = stl[14] != 0;
        int nf = (hgt * ONE - ONE / 2) / fh;
        if (nf > 22) {
            nf = 22;
        }
        int hEff = (int) ((long) (hgt << 16) * hv >> 16);
        int invH = (int) ((1L << 32) / hEff);                  // 16.16 на метр видимой высоты
        while (nf > 0 && (nf - 1) * fh + ONE * 26 / 10 > hEff) {
            nf--;
        }
        for (int fl = 0; fl < nf; fl++) {
            int v0 = fl * fh + (fl == 0 && shop ? ONE * 4 / 10 : ONE), v1 = fl * fh + (fl == 0 && shop ? ONE * 26 / 10
                : ONE + ONE * 15 / 10);
            fr0[fl] = (int) ((long) v0 * invH >> 16);
            fr1[fl] = (int) ((long) v1 * invH >> 16);
        }
        int neon = tr.bNeon[b];
        int ntop = 0, nbot = 0;
        if (neon != 0 && fh > hEff) {
            neon = 0;
        }
        if (neon != 0) {
            neon = Mth.mix(neon, glow, FOGT[bnd] / 2);
            nbot = (int) ((long) (fh - ONE * 4 / 10) * invH >> 16);
            ntop = (int) ((long) (fh - ONE / 10) * invH >> 16);
        }
        int invP = (int) ((1L << 32) / pitch);
        int wlo = (pitch - ww) >> 1, whi = wlo + ww;
        int wlo0 = pitch / 12, whi0 = pitch - pitch / 12;
        int lo16 = (int) ((long) wlo * invP >> 16), hi16 = (int) ((long) whi * invP >> 16);
        int lo0 = (int) ((long) wlo0 * invP >> 16), hi0 = (int) ((long) whi0 * invP >> 16);
        int seed = tr.bSeed[b];
        int[] f = fb;
        int[] wc = win;
        int dark = wc[15 + bnd];
        boolean chk = ib != null;
        boolean useZ = tag != 0;
        int[] zb0 = zbuf;
        int zbMin = zBase;
        int item = curItem;
        // окно - только внутри залитого фасада (строки растеризатора; как центр пикселя в raster)
        int[] lf = left, rt = right;
        int hf = (8 << 12) - (16 << 12) + 1;
        // перспективно верно: u/z и 1/z линейны по экрану - шаг на столбец, одно деление int на столбец
        int iza = (1 << 21) / az, izb = (1 << 21) / bz2;
        int uqa = (ua >> 13) * iza, uqb = (ub >> 13) * izb;        // u в 1/8 м
        int f0 = (x0 << 4) + 8 - sxa;
        int izx = (iza << 4) + (int) (((long) (izb - iza) << 4) * f0 / span);
        int izs = (int) (((long) (izb - iza) << 8) / span);
        int uqx = (uqa << 4) + (int) (((long) (uqb - uqa) << 4) * f0 / span);
        int uqs = (int) (((long) (uqb - uqa) << 8) / span);
        int ybx = (yab << 8) + (int) ((long) (ybb - yab) * f0 * 256 / span);
        int ybs = (int) (((long) (ybb - yab) << 12) / span);
        // верхнее ребро идёт между верхними углами (их x другие, чем у основания)
        int spanT = Math.max(1, sxbt - sxat), f0t = (x0 << 4) + 8 - sxat;
        int ytx = (yat << 8) + (int) ((long) (ybt - yat) * f0t * 256 / spanT);
        int yts = (int) (((long) (ybt - yat) << 12) / spanT);
        int nt4 = ntop >> 4, nb4 = nbot >> 4;
        for (int x = x0; x <= x1; x++, izx += izs, uqx += uqs, ybx += ybs, ytx += yts) {
            if (izx <= 0) {
                continue;
            }
            int u = ((uqx << 2) / izx) << 11;
            int r = ((u >> 4) * (invP >> 4)) >> 8;
            int wi = r >> 16, fu = r & 0xFFFF;
            boolean inWin = fu >= lo16 && fu < hi16;
            boolean inShop = shop && fu >= lo0 && fu < hi0;
            if (!inWin && !inShop && neon == 0) {
                continue;
            }
            int yb = ybx >> 8, yt = ytx >> 8;
            int hgtPx = yb - yt;
            int ylo = (yt >> 4) + 2, yhi = (yb >> 4) - 2;
            if (ylo < 0) ylo = 0;
            if (yhi > H - 1) yhi = H - 1;
            if (neon != 0) {
                int a = (yb - ((hgtPx * nt4) >> 12)) >> 4, e = (yb - ((hgtPx * nb4) >> 12)) >> 4;
                if (e == a) e++;
                if (a < ylo) a = ylo;
                if (e > yhi + 1) e = yhi + 1;
                if (a < ry0) a = ry0;
                if (e > ry1) e = ry1;
                if (useZ) {
                    for (int y = a, p = a * W + x; y < e; y++, p += W) {
                        int zv = zb0[p];
                        if ((zv & 0xFF) == tag && zv >= zbMin) {
                            f[p] = neon;
                        }
                    }
                } else {
                    for (int y = a; y < e; y++) {
                        if (x >= (lf[y] - hf) >> 16 && x < (rt[y] - hf) >> 16) {
                            int p = y * W + x;
                            if (!chk || ib[p] == item) {
                                f[p] = neon;
                            }
                        }
                    }
                }
            }
            for (int fl = 0; fl < nf; fl++) {
                boolean g = fl == 0 && shop;
                if (g ? !inShop : !inWin) {
                    continue;
                }
                int h = seed ^ (wi * 73856093) ^ (fl * 19349663);
                h ^= h >>> 13;
                h *= 0x5bd1e995;
                h ^= h >>> 15;
                int c;
                if (g) {
                    c = (h & 255) < 165 ? pal[P_SHOP * 5 + bnd] : dark;
                } else if ((h & 255) < dens) {
                    c = wc[((h >>> 8) % 3) * 5 + bnd];
                } else {
                    c = dark;
                }
                // Чистый 32-битный int без long! (hgtPx < 2500, fr>>4 <= 4096 -> произведение < 10^7)
                int ya = (yb - ((hgtPx * (fr1[fl] >> 4)) >> 12)) >> 4;
                int ye = (yb - ((hgtPx * (fr0[fl] >> 4)) >> 12)) >> 4;
                if (ye <= ya) {
                    if (c == dark) continue;
                    ye = ya + 1;
                }
                if (ya < ylo) ya = ylo;
                if (ye > yhi + 1) ye = yhi + 1;
                if (ya < ry0) ya = ry0;
                if (ye > ry1) ye = ry1;
                if (useZ) {
                    for (int y = ya, p = ya * W + x; y < ye; y++, p += W) {
                        int zv = zb0[p];
                        if ((zv & 0xFF) == tag && zv >= zbMin) {
                            f[p] = c;
                        }
                    }
                } else {
                    for (int y = ya; y < ye; y++) {
                        if (x >= (lf[y] - hf) >> 16 && x < (rt[y] - hf) >> 16) {
                            int p = y * W + x;
                            if (!chk || ib[p] == item) {
                                f[p] = c;
                            }
                        }
                    }
                }
            }
        }
    }

    /** Торец дома: от фасада на 12 м вглубь, тёмнее фасада; видим, если смотрит на камеру. */
    private void wall(int k, int bnd) {
        int e = wR[k];
        int ro = e >> 2, s = (e >> 1) & 1, end = e & 1;
        City tr = t;
        int j = tr.jOf(rowIdx[ro]) - end;
        int b = tr.bAt[s][j < 0 ? 0 : j];
        if (b < 0) {
            return;
        }
        int p = ro * 6 + (s == 0 ? 0 : 5);
        // чистый int (ctx/cty/ctz в 16.16 >> 4, cx6/cy6/cz6 в ду < 9000)
        int dot = (ctx[ro] >> 4) * cx6[p] + (cty[ro] >> 4) * cy6[p] + (ctz[ro] >> 4) * cz6[p];
        if ((end == 0) != (dot > 0)) {
            return;
        }
        int sg = s == 0 ? -1 : 1;
        int hgt = bHeight(b);
        int o0 = sg * tr.side, o1 = sg * (tr.side + 12 * ONE);
        gv(ro, o0, 0, 0);
        gv(ro, o1, 0, 0);
        gv(ro, o1, 0, hgt);
        gv(ro, o0, 0, hgt);
        poly(pal[(P_E0 + tr.bC[b]) * 5 + bnd]);
    }

    // ================= фонари, вывески, отбойник =================

    private int lampZ(int ro, int s) {
        int sg = s == 0 ? -1 : 1;
        lpc(ro, sg * t.lampOff, 0, 0);
        return qz0;
    }

    /** Фонарь: столб, вылет над дорогой, плафон и ореол (свет). */
    private void lamp(int k, int bnd) {
        int e = lR[k];
        int ro = e >> 1, sg = (e & 1) == 0 ? -1 : 1;
        int off = sg * t.lampOff, w = sg * ONE / 9;
        int top = 75 * ONE / 10;
        int pc = pal[P_POLE * 5 + bnd];
        gv(ro, off - w, 0, 0);
        gv(ro, off + w, 0, 0);
        gv(ro, off + w, 0, top);
        gv(ro, off - w, 0, top);
        poly(pc);
        int arm = off - sg * 18 * ONE / 10;
        if (bnd < 2) {
            gv(ro, off, 0, top - ONE / 8);
            gv(ro, arm, 0, top - ONE / 8);
            gv(ro, arm, 0, top + ONE / 16);
            gv(ro, off, 0, top + ONE / 16);
            poly(pc);
        }
        int h0 = arm - sg * ONE * 3 / 10, h1 = arm + sg * ONE * 3 / 10;
        gv(ro, h0, 0, top - ONE / 3);
        gv(ro, h1, 0, top - ONE / 3);
        gv(ro, h1, 0, top - ONE / 10);
        gv(ro, h0, 0, top - ONE / 10);
        poly(pal[P_LAMP * 5 + (bnd >> 1)]);
        if (bnd < 1) {
            boolean oldWz = zWrite;
            zWrite = false;
            add = true;
            int g0 = arm - sg * ONE * 9 / 10, g1 = arm + sg * ONE * 9 / 10;
            gv(ro, arm, 0, top - ONE);
            gv(ro, g1, 0, top - ONE / 2);
            gv(ro, g1, 0, top + ONE / 6);
            gv(ro, arm, 0, top + ONE / 2);
            gv(ro, g0, 0, top + ONE / 6);
            gv(ro, g0, 0, top - ONE / 2);
            poly(pool[bnd + 1]);
            add = false;
            zWrite = oldWz;
        }
    }

    /** Ширина вывески дома b (16.16 м): по длине слова. */
    private int signW(int b) {
        int[] m = words[t.bSign[b]];
        return ONE + m[0] * ONE / 9;
    }

    /** Высота середины вывески над землёй. */
    private int signH(int b) {
        return t.district == City.PORT ? 5 * ONE : 6 * ONE;
    }

    /** Вывеска-«флажок» поперёк улицы у фасада: неоновая рамка, тёмная доска, слово. */
    private void sign(int k, int bnd) {
        int e = sR[k];
        int ro = e >> 1, s = e & 1, sg = s == 0 ? -1 : 1;
        City tr = t;
        int b = tr.signAt[s][tr.jOf(rowIdx[ro])];
        if (b < 0) {
            return;
        }
        int ws = signW(b);
        int hm = signH(b);
        int hh = ONE * 7 / 10 + ONE / 4;
        int o0 = sg * (tr.side - ONE * 3 / 10), o1 = sg * (tr.side - ONE * 3 / 10 - ws);
        int neon = tr.bNeon[b] != 0 ? tr.bNeon[b] : City.NEON[b % City.NEON.length];
        panel(ro, o0, o1, hm - hh, hm + hh, 0, neon, tr.bSign[b], bnd, false);
    }

    /** Щит у трассы: на двух столбах в стороне, большое слово. */
    private void board(int k, int bnd) {
        int ro = bR[k];
        City tr = t;
        int j = tr.jOf(rowIdx[ro]);
        int sg = (j & 2) == 0 ? 1 : -1;
        int o0 = sg * (tr.wall + 4 * ONE), o1 = sg * (tr.wall + 14 * ONE);
        int pc = pal[P_POST * 5 + bnd];
        for (int q = 0; q < 2; q++) {
            int oo = q == 0 ? o0 + sg * 2 * ONE : o1 - sg * 2 * ONE;
            gv(ro, oo - ONE / 5, 0, 0);
            gv(ro, oo + ONE / 5, 0, 0);
            gv(ro, oo + ONE / 5, 0, 6 * ONE);
            gv(ro, oo - ONE / 5, 0, 6 * ONE);
            poly(pc);
        }
        panel(ro, o0, o1, 6 * ONE, 9 * ONE, 0, City.NEON[tr.boardCol[j]], tr.boardWord[j], bnd, true);
    }

    /**
     * Доска поперёк дороги в строке ro от o0 до o1, высота y0..y1: рамка неоном, доска, слово
     * маской (ближе - крупнее; издалека - просто неоновое пятно).
     */
    private void panel(int ro, int o0, int o1, int y0, int y1, int al, int neon, int word, int bnd, boolean big) {
        int nc = Mth.mix(neon, glow, FOGT[bnd] / 2);
        gv(ro, o0, al, y0);
        gv(ro, o1, al, y0);
        gv(ro, o1, al, y1);
        gv(ro, o0, al, y1);
        int item = curItem;
        poly(nc);
        // экранные углы доски
        int bd = big ? ONE / 4 : ONE / 6;
        int ia = o0 + (o1 > o0 ? bd : -bd), ib2 = o1 - (o1 > o0 ? bd : -bd);
        lpc(ro, ia, al, y0 + bd);
        if (qz0 < NEAR * 2) {
            return;
        }
        int zSign = qz0;
        int xa = CX + qx0 * F / qz0, yb0 = CY - qy0 * F / qz0;
        lpc(ro, ib2, al, y1 - bd);
        if (qz0 < NEAR * 2) {
            return;
        }
        if (qz0 < zSign) zSign = qz0;
        int xb = CX + qx0 * F / qz0, yt0 = CY - qy0 * F / qz0;
        if (xa > xb) {
            int q = xa;
            xa = xb;
            xb = q;
        }
        int w = xb - xa, h = yb0 - yt0;
        if (w < 6 || h < 3) {
            return;
        }
        int oldBias = zBias;
        int tag = (zOn && zb == null) ? allocTag() : 0;
        zTag = tag;
        zBias = 2 << 16;
        gv(ro, ia, al, y0 + bd);
        gv(ro, ib2, al, y0 + bd);
        gv(ro, ib2, al, y1 - bd);
        gv(ro, ia, al, y1 - bd);
        curItem = item | 1 << 8;
        poly(pal[P_PLATE * 5 + bnd]);
        zTag = 0;
        zBias = oldBias;
        if (w < 10 || h < 5) {
            return;
        }
        // слово: по ширине доски с полями, по высоте - не выше доски
        int[] m = words[word];
        int mw = m[0], mh = m[1];
        int tw = w - 2, th = h - 2;
        if (th * mw > tw * mh) {
            th = tw * mh / mw;
        } else {
            tw = th * mw / mh;
        }
        if (tw < 4 || th < 3) {
            return;
        }
        int x0 = xa + 1 + (w - 2 - tw) / 2, y0p = yt0 + 1 + (h - 2 - th) / 2;
        if (tw > w - 4) {
            tw = w - 4;
            x0 = xa + 2;
        }
        if (th > h - 4) {
            th = h - 4;
            y0p = yt0 + 2;
        }
        if (tw < 4 || th < 3) {
            return;
        }
        int stepX = (mw << 16) / tw, stepY = (mh << 16) / th;
        int[] f = fb, zb0 = zbuf;
        boolean chk = ib != null;
        boolean useZ = tag != 0;
        int zbMin = zBase;
        int it2 = curItem;
        int hf = (8 << 12) - (16 << 12) + 1;
        int sy = stepY >> 1;
        for (int y = 0; y < th; y++, sy += stepY) {
            int yy = y0p + y;
            if (yy < 0 || yy >= H) {
                continue;
            }
            int row = 3 + (sy >> 16) * mw;
            int sx = stepX >> 1;
            int o = yy * W;
            for (int x = 0; x < tw; x++, sx += stepX) {
                int xx = x0 + x;
                if (xx >= 0 && xx < W && m[row + (sx >> 16)] != 0 && yy >= ry0 && yy < ry1
                        && xx >= (left[yy] - hf) >> 16 && xx < (right[yy] - hf) >> 16) {
                    int p = o + xx;
                    if (useZ ? ((zb0[p] & 0xFF) == tag && zb0[p] >= zbMin) : (!chk || ib[p] == it2)) {
                        f[p] = nc;
                    }
                }
            }
        }
    }

    /** Бетонный отбойник трассы (0.9 м) между строками ro и ro+1. */
    private void barrier(int ro, int s, int bnd) {
        int p = ro * 6 + (s == 0 ? 1 : 4), q = spanB[ro * 2 + s] * 6 + (s == 0 ? 1 : 4);
        int hu = (ONE * 9 / 10) >> 6;
        int uy = (cp >> 5) * hu >> 16, uz = (sp >> 5) * hu >> 16;
        v(cx6[p], cy6[p], cz6[p]);
        v(cx6[q], cy6[q], cz6[q]);
        v(cx6[q], cy6[q] + uy, cz6[q] - uz);
        v(cx6[p], cy6[p] + uy, cz6[p] - uz);
        poly(pal[P_BAR * 5 + bnd]);
        if (bnd < 2) {
            int oldBias = zBias;
            boolean oldWz = zWrite;
            zBias = 1 << 16;
            zWrite = false;
            int hu2 = (ONE * 7 / 10) >> 6;
            int vy = (cp >> 5) * hu2 >> 16, vz = (sp >> 5) * hu2 >> 16;
            v(cx6[p], cy6[p] + vy, cz6[p] - vz);
            v(cx6[q], cy6[q] + vy, cz6[q] - vz);
            v(cx6[q], cy6[q] + uy, cz6[q] - uz);
            v(cx6[p], cy6[p] + uy, cz6[p] - uz);
            poly(pal[P_BAR_T * 5 + bnd]);
            zBias = oldBias;
            zWrite = oldWz;
        }
    }

    // ================= нитро =================

    /** Пламя нитро из-под заднего бампера: два языка (свет), длина мерцает. */
    private void flame(Car c) {
        boolean oldWz = zWrite;
        zWrite = false;
        add = true;
        carDir(c);
        int zr = -c.sp.hl * 2048;
        int len = ONE * 3 / 2 + ((tick * 7 + c.id * 3) % 5) * ONE / 4;
        for (int sd = -1; sd <= 1; sd += 2) {
            int x = sd * ONE * 4 / 10;
            fpt(c, x - ONE / 5, zr, ONE * 3 / 10);
            fpt(c, x, zr, ONE / 2);
            fpt(c, x + ONE / 5, zr, ONE * 3 / 10);
            fpt(c, x, zr - len, ONE * 35 / 100);
            poly(0x3060FF);
            fpt(c, x - ONE / 10, zr, ONE * 3 / 10);
            fpt(c, x + ONE / 10, zr, ONE * 3 / 10);
            fpt(c, x, zr - len / 2, ONE * 32 / 100);
            poly(0xA0C0FF);
        }
        add = false;
        zWrite = oldWz;
    }

    private void fpt(Vehicle c, int lx, int lz, int up) {
        int s = ks, co = kc;
        int wx = c.x + Mth.mul(s, lz) + Mth.mul(co, lx);
        int wz = c.z + Mth.mul(co, lz) - Mth.mul(s, lx);
        toCamCar(wx, c.y + up, wz);
        v(tx, ty, tz);
    }

    /** Цвет ровной земли на ступени b (тесты). */
    int groundCol(int b) {
        return pal[P_SIDE * 5 + b];
    }
}
