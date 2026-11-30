package games.rally;

import games.racecore.Gfx;
import games.racecore.Mth;
import games.racecore.Surf;

/**
 * 3D «Ралли» на ядре games.racecore.Gfx: камера сзади машины, небо, горы на горизонте, ломтики
 * дороги и обочин, предметы-«картонки» у дороги, машины. Порядок - алгоритм художника: ломтики
 * (по самой дальней точке), предметы и машины сортируются по глубине и рисуются от дальних к
 * ближним. Даль - дымка по 5 ступеням.
 */
final class View extends Gfx {
    /** Сколько точек трассы видно (4 м каждая) и до какой от машины - каждая (дальше через одну). */
    static final int AHEAD = 44, DETAIL = 16;
    /** Камера: позади машины и над ней (м 16.16). */
    static final int CAM_BACK = 6 * Mth.ONE + Mth.ONE / 4, CAM_UP = 2 * Mth.ONE + Mth.ONE * 3 / 10;

    /** Ширина круговой панорамы (пикс): ровно round(2*pi*F) = 576 -> 1:1 с поворотом камеры, 0 волнения! */
    static final int PAN_W = 576;

    Track t;
    /** Цвета этапа: небо (верх, низ), дымка, земля за откосом, обочина, горы, шапки гор, ближний лес. */
    private int skyTop, skyLow, fog, outer, verge, mount, cap, ridge;
    private final byte[] profFar = new byte[PAN_W];
    private final byte[] profNear = new byte[PAN_W];
    /** Облака (направление 0..PAN_W-1, высота y, полуширина). */
    private final short[] clX = new short[14];
    private final byte[] clY = new byte[14], clW = new byte[14];
    /** Палитра с туманом: цвет k на ступени дали d - pal[k * 5 + d]. */
    private final int[] pal = new int[NP * 5];
    private final int[] skyRow = new int[H];

    // Кольцевой буфер 3D-частиц (пыль, снег, искры при ударе; 0 new в кадре!)
    private static final int MAX_P = 28;
    private final int[] ptX = new int[MAX_P], ptY = new int[MAX_P], ptZ = new int[MAX_P];
    private final int[] ptVx = new int[MAX_P], ptVy = new int[MAX_P], ptVz = new int[MAX_P];
    private final int[] ptCol = new int[MAX_P];
    private final byte[] ptLife = new byte[MAX_P];
    private int pHead, pRng = 0x2468ACE1;

    // индексы палитры
    static final int P_OUTER = 0, P_VERGE_A = 1, P_VERGE_B = 2, P_SH = 3, P_TRUNK = 4, P_FIR = 5, P_FIR2 = 6,
        P_PINE = 7, P_BIRCH = 8, P_LEAF = 9, P_ROCK = 10, P_ROCK2 = 11, P_SNOW = 12, P_RED = 13, P_WHITE = 14,
        P_YELLOW = 15, P_BLACK = 16, P_PILE = 17, P_PILE2 = 18, P_TYRE = 19, P_BLUE = 20, P_SHADOW = 21,
        P_ROAD_A = 22, P_ROAD_B = P_ROAD_A + Surf.N, P_RUT = P_ROAD_B + Surf.N, NP = P_RUT + Surf.N;

    View() {
    }

    // ================= этап =================

    void setTrack(Track tr) {
        t = tr;
        int st = tr.style;
        if (st == 0) {
            skyTop = 0x386CB4;
            skyLow = 0xB8D0E4;
            fog = 0xA8BCC8;
            outer = 0x2E4A22;
            mount = 0x4E6A68;
            cap = 0x7A9096;
            ridge = 0x264428;
        } else if (st == 1) {
            skyTop = 0x5680B8;
            skyLow = 0xDCE6F2;
            fog = 0xD4DEE8;
            outer = 0xE8EEF6;
            mount = 0x7A8CA8;
            cap = 0xF6FAFF;
            ridge = 0x425668;
        } else {
            skyTop = 0x5E92C8;
            skyLow = 0xE0D6C2;
            fog = 0xCCC2AE;
            outer = 0x8C7A58;
            mount = 0x9C8A6E;
            cap = 0xBEB094;
            ridge = 0x6C5C42;
        }
        verge = Surf.COL_A[tr.offSurf];
        int[] base = new int[NP];
        base[P_OUTER] = outer;
        base[P_VERGE_A] = verge;
        base[P_VERGE_B] = Surf.COL_B[tr.offSurf];
        base[P_SH] = st == 1 ? 0xC8D2DE : st == 0 ? 0x6E6448 : 0x8A7C60;
        base[P_TRUNK] = 0x5A4028;
        base[P_FIR] = 0x1E4A2A;
        base[P_FIR2] = 0x2A5E34;
        base[P_PINE] = 0x3A6A2C;
        base[P_BIRCH] = 0xE8E4DC;
        base[P_LEAF] = 0x6E9C3A;
        base[P_ROCK] = 0x7A7670;
        base[P_ROCK2] = 0x9A968E;
        base[P_SNOW] = 0xF4F8FF;
        base[P_RED] = 0xD8282C;
        base[P_WHITE] = 0xF0F0F0;
        base[P_YELLOW] = 0xF0C820;
        base[P_BLACK] = 0x202020;
        base[P_PILE] = 0xB49660;
        base[P_PILE2] = 0x9A7E4E;
        base[P_TYRE] = 0x2A2A2E;
        base[P_BLUE] = 0x2850C8;
        base[P_SHADOW] = Mth.shade(Surf.COL_A[tr.surf[tr.start]], tr.surf[tr.start] == Surf.SNOW ? 190 : 120);
        for (int s = 0; s < Surf.N; s++) {
            base[P_ROAD_A + s] = Surf.COL_A[s];
            base[P_ROAD_B + s] = Surf.COL_B[s];
            base[P_RUT + s] = Surf.COL_RUT[s];
        }
        fogPalette(base, NP, fog, pal);
        for (int y = 0; y < H; y++) {
            int k = y >= horizon ? 256 : y * 256 / horizon;
            skyRow[y] = Mth.mix(skyTop, skyLow, k * k >> 8);
            // луч строки y: вниз на (sp - cp (CY - y - 0.5) / F) на единицу глубины
            int down = sp * F - cp * (CY * 2 - 2 * y - 1) / 2;   // * F
            int z = down <= 0 ? 1 << 20 : (int) (((long) (CAM_UP >> 11) * F << 16) / down);
            groundBand[y] = (byte) (y < horizon ? 4 : band(z));
        }
        // Монолитная двухслойная панорама 576 пикс (= 2*pi*F): 1 сэмпл = 1 экранный пиксель!
        // Полностью исключает муар и «волнение» гор/леса при повороте камеры.
        int ampF = st == 1 ? 26 : st == 0 ? 11 : 15;
        int ampN = st == 1 ? 8 : st == 0 ? 7 : 6;
        int ph = tr.stage * 0x31000000;
        for (int i = 0; i < PAN_W; i++) {
            int a = (int) (((long) i << 32) / PAN_W);
            int vf = Mth.mul(Mth.sin(a * 3 + ph), ampF << 16)
                + Mth.mul(Mth.sin(a * 7 + 0x1234567), (ampF << 16) / 2)
                + Mth.mul(Mth.sin(a * 13 + 0x5555555), (ampF << 16) / 5);
            int hf = (vf >> 16) + ampF * 3 / 4 + 5;
            profFar[i] = (byte) Mth.clamp(hf, 3, 46);

            int vn = Mth.mul(Mth.sin(a * 5 + 0x2222222 + ph), ampN << 16)
                + Mth.mul(Mth.sin(a * 11 + 0x7654321), (ampN << 16) / 2);
            int hn = (vn >> 16) + ampN / 2 + 4;
            if (st == 0) {
                // Мягкие запечённые силуэты елей в панораме 1:1 (период 7-11 пикс — без алиасинга!)
                int m = i % 9;
                int tree = m < 5 ? m : 8 - m;
                hn += (tree >> 1) + ((i / 9 + (i * 3 / 29)) & 1);
            } else if (st == 2) {
                // Ступенчатые террасы карьера
                hn = (hn / 3) * 3 + 2;
            }
            profNear[i] = (byte) Mth.clamp(hn, 2, 22);
        }
        // Мягкие облака в небе (привязаны к 576px панораме 1:1)
        int cr = 13579 + tr.stage * 977;
        for (int k = 0; k < clX.length; k++) {
            cr = cr * 1103515245 + 12345;
            clX[k] = (short) ((k * (PAN_W / clX.length) + ((cr >>> 16) & 31)) % PAN_W);
            cr = cr * 1103515245 + 12345;
            clY[k] = (byte) (5 + ((cr >>> 16) % Math.max(8, horizon - 26)));
            clW[k] = (byte) (10 + ((cr >>> 20) & 15));
        }
        for (int i = 0; i < MAX_P; i++) {
            ptLife[i] = 0;
        }
        pHead = 0;
        camInit = false;
    }


    // ================= камера =================

    private boolean camInit;

    /** Подтянуть камеру к машине (вызывается на каждом шаге физики: плавность не зависит от кадров). */
    void follow(Car c) {
        // смотрим между курсом и направлением движения: занос виден, но камера не мечется
        int au = Math.max(Mth.abs(c.u), 3 * Mth.ONE);
        int beta = Mth.clamp(Mth.div(c.v, au), -Mth.ONE / 2, Mth.ONE / 2);
        int want = c.hd + Mth.radToA(c.u < 0 ? 0 : beta / 2);
        if (!camInit) {
            camH = want;
            camY = c.y + CAM_UP;
            camInit = true;
        } else {
            camH += (want - camH) >> 3;
            camY += (c.y + CAM_UP - camY) >> 3;
        }
        // не ниже метра над землёй ни под машиной, ни под самой камерой (она на 1.5 точки сзади:
        // на спуске после гребня земля под камерой выше, и низкая камера упиралась в дорогу)
        int gb = t != null && c.idx > 1 ? Math.max(t.py[c.idx - 1], t.py[c.idx - 2]) : c.ground;
        if (gb < c.ground) {
            gb = c.ground;
        }
        if (camY < gb + Mth.ONE) {
            camY = gb + Mth.ONE;
        }
        camX = c.x - Mth.mul(Mth.sin(camH), CAM_BACK);
        camZ = c.z - Mth.mul(Mth.cos(camH), CAM_BACK);
        // машина стоит поперёк дороги - камера сзади оказалась бы в лесу (среди картонок):
        // держать её внутри ограждения
        if (t != null) {
            int i = c.idx;
            int lat = Mth.mul(camX - t.px[i], t.hc[i]) - Mth.mul(camZ - t.pz[i], t.hs[i]);
            int lim = t.wall - Mth.ONE / 2;
            if (lat > lim || lat < -lim) {
                int over = lat > 0 ? lat - lim : lat + lim;
                camX -= Mth.mul(t.hc[i], over);
                camZ += Mth.mul(t.hs[i], over);
            }
        }
        if (c.shake > 0) {
            int amp = c.shake * 1000;
            int sx = (c.shake & 1) == 0 ? amp : -amp;
            int sy = ((c.shake >> 1) & 1) == 0 ? (amp >> 1) : -(amp >> 1);
            camX += Mth.mul(Mth.cos(camH), sx);
            camZ -= Mth.mul(Mth.sin(camH), sx);
            camY += sy;
        }
        stepParticles(c);
    }

    /** Кольцевой буфер 3D-частиц пыли, снега и искр (0 new!). */
    private void stepParticles(Car c) {
        for (int i = 0; i < MAX_P; i++) {
            if (ptLife[i] > 0) {
                ptLife[i]--;
                ptX[i] += ptVx[i];
                ptY[i] += ptVy[i];
                ptZ[i] += ptVz[i];
                ptVy[i] -= 1200; // мягкая гравитация
            }
        }
        if (c.air) {
            return;
        }
        int av = c.v < 0 ? -c.v : c.v;
        boolean dust = (av > 2 * Mth.ONE || c.spinR || c.locked) && Mth.abs(c.u) > 2 * Mth.ONE;
        if (dust && (c.steps & 1) == 0) {
            int col = c.surf == Surf.SNOW ? 0xF0F4FA : c.surf == Surf.ASPHALT ? 0x989CA4
                : c.surf == Surf.MUD ? 0x6A5438 : 0xB8A078;
            int sh0 = Mth.sin(c.hd), ch0 = Mth.cos(c.hd);
            int bx = c.x - Mth.mul(sh0, Mth.ONE * 16 / 10);
            int bz = c.z - Mth.mul(ch0, Mth.ONE * 16 / 10);
            int sd = (c.steps & 2) == 0 ? 1 : -1;
            int sx = bx + Mth.mul(ch0, sd * Mth.ONE * 7 / 10);
            int sz = bz - Mth.mul(sh0, sd * Mth.ONE * 7 / 10);
            spawnPart(sx, c.y + Mth.ONE / 6, sz, -Mth.mul(sh0, Mth.ONE / 8), Mth.ONE / 12,
                -Mth.mul(ch0, Mth.ONE / 8), col, 12);
        }
        if (c.hit > 2 * Mth.ONE) {
            int hx = c.hitImp > 0 ? c.hitX : c.x;
            int hz = c.hitImp > 0 ? c.hitZ : c.z;
            for (int k = 0; k < 4; k++) {
                spawnPart(hx, c.y + Mth.ONE / 2, hz, 0, Mth.ONE / 8, 0, (k & 1) == 0 ? 0xFFE848 : 0xFF7820, 11);
            }
        }
    }

    private void spawnPart(int x, int y, int z, int vx, int vy, int vz, int col, int life) {
        pRng = pRng * 1103515245 + 12345;
        int rx = (((pRng >>> 16) & 63) - 32) << 7;
        int rz = (((pRng >>> 10) & 63) - 32) << 7;
        int idx = pHead;
        if (++pHead >= MAX_P) pHead = 0;
        ptX[idx] = x + rx;
        ptY[idx] = y;
        ptZ[idx] = z + rz;
        ptVx[idx] = vx + (rx >> 2);
        ptVy[idx] = vy + (((pRng >>> 22) & 15) << 8);
        ptVz[idx] = vz + (rz >> 2);
        ptCol[idx] = col;
        ptLife[idx] = (byte) life;
    }

    // ================= кадр =================

    /** Точки поперечника дороги (ду, камера): для каждой видимой точки трассы - 8 точек. */
    private final int[] cx8 = new int[(AHEAD + 8) * 8], cy8 = new int[(AHEAD + 8) * 8], cz8 = new int[(AHEAD + 8) * 8];
    /** Центр и нормаль-вправо (ду и ду на метр в 16.16 -> храним ду на метр) для предметов. */
    private final int[] ccx = new int[AHEAD + 8], ccy = new int[AHEAD + 8], ccz = new int[AHEAD + 8];
    private final int[] cnx = new int[AHEAD + 8], cny = new int[AHEAD + 8], cnz = new int[AHEAD + 8];
    /** Номер точки трассы для строки rows. */
    private final int[] rowIdx = new int[AHEAD + 8];
    private int rows;
    final int[] items = new int[512];
    /** Необязательный профилировщик стадий (мс накоплено): [0]фон, [1]дорога, [2]мир+машины. */
    int[] prof;

    int nItems;
    private final int[] objRow = new int[256], objX = new int[256], objY = new int[256], objZ = new int[256];

    /**
     * Камера экрана выбора машины: спереди-сбоку на 5.5 м, чуть выше крыши, смотрит на машину.
     * Следующий follow() вернёт обычную камеру.
     */
    void showroom(Car c) {
        camH = c.hd + 0x80000000 - 0x1C000000;   // назад, на 39 градусов вбок
        camY = c.y + Mth.ONE * 3 / 2;
        int d = 5 * Mth.ONE + Mth.ONE / 2;
        camX = c.x - Mth.mul(Mth.sin(camH), d);
        camZ = c.z - Mth.mul(Mth.cos(camH), d);
        camInit = false;
    }

    /**
     * Нарисовать кадр: игрок car, призрак ghost (может быть null).
     */
    void render(Car car, Car ghost) {
        beginFrame();
        long tp = prof != null ? System.currentTimeMillis() : 0;
        background();
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[0] += (int) (t1 - tp);
            tp = t1;
        }
        boolean useZ = zb == null;
        if (useZ) {
            nextZEpoch();
        }
        zOn = useZ;
        zWrite = true;
        zBias = 0;
        flatIz = 0;
        Track tr = t;
        // ---- видимые точки трассы ----
        int cr = Mth.cos(camH - tr.hd[car.idx]);
        int back = 3 + (((Mth.ONE - cr) * 20) >> 16), ahead = AHEAD + 3 - back;
        int i0 = Math.max(0, car.idx - back);
        int iEnd = Math.min(tr.n - 1, car.idx + ahead);
        rows = 0;
        int ow = tr.wall + 25 * Mth.ONE;
        for (int i = i0; i <= iEnd; ) {
            int r = rows++;
            rowIdx[r] = i;
            toCam(tr.px[i], tr.py[i], tr.pz[i]);
            int x0 = tx, y0 = ty, z0 = tz;
            // нормаль вправо (cos, -sin) в осях камеры - чистый 32-битный int без long!
            int a = tr.hd[i];
            int nxw = Mth.cos(a) >> 4, nzw = -Mth.sin(a) >> 4;
            int ch4 = ch >> 4, sh4 = sh >> 4;
            int nx = (nxw * ch4 - nzw * sh4) >> 8;
            int nf = (nxw * sh4 + nzw * ch4) >> 8;
            int ny = ((nf >> 4) * (sp >> 4)) >> 8;
            int nz = ((nf >> 4) * (cp >> 4)) >> 8;
            ccx[r] = x0;
            ccy[r] = y0;
            ccz[r] = z0;
            cnx[r] = nx;
            cny[r] = ny;
            cnz[r] = nz;
            int o = r * 8;
            int hw = tr.halfW, shd = hw + Mth.ONE * 3 / 4, wl = tr.wall;
            int bk = tr.bank;
            pt(o, x0, y0, z0, nx, ny, nz, -ow, bk);
            pt(o + 1, x0, y0, z0, nx, ny, nz, -wl, 0);
            pt(o + 2, x0, y0, z0, nx, ny, nz, -shd, 0);
            pt(o + 3, x0, y0, z0, nx, ny, nz, -hw, 0);
            pt(o + 4, x0, y0, z0, nx, ny, nz, hw, 0);
            pt(o + 5, x0, y0, z0, nx, ny, nz, shd, 0);
            pt(o + 6, x0, y0, z0, nx, ny, nz, wl, 0);
            pt(o + 7, x0, y0, z0, nx, ny, nz, ow, bk);
            if (i == iEnd) {
                break;
            }
            // дальше - через точку, но всегда с чётной: полосы дороги стоят на месте, а не
            // прыгают на 4 м вперёд-назад при каждой смене точки машины
            int step = (i - car.idx < DETAIL && car.idx - i < DETAIL) || (i & 1) != 0 ? 1 : 2;
            i = Math.min(iEnd, i + step);
        }
        // ---- список: ломтики дороги, предметы, машины ----
        nItems = 0;
        if (useZ) {
            // С Z-буфером: сначала рисуем дорогу от ближайшего к машине ломтика наружу (early-Z, без сортировки!),
            // затем машины (их тень с zWrite=false идеально ложится поверх дороги!), ворота и деревья.
            int nearR = 0;
            for (int r = 0; r < rows; r++) {
                if (rowIdx[r] <= car.idx) {
                    nearR = r;
                }
            }
            for (int d = 0; d < rows; d++) {
                int r1 = nearR + d;
                if (r1 + 1 < rows) {
                    int o = r1 * 8;
                    int zr = cz8[o];
                    if (cz8[o + 7] > zr) zr = cz8[o + 7];
                    if (cz8[o + 8] > zr) zr = cz8[o + 8];
                    if (cz8[o + 15] > zr) zr = cz8[o + 15];
                    if (zr >= NEAR) {
                        curItem = 1 << 16 | rowIdx[r1];
                        slice(r1, band(zr));
                    }
                }
                if (d > 0) {
                    int r2 = nearR - d;
                    if (r2 >= 0 && r2 + 1 < rows) {
                        int o = r2 * 8;
                        int zr = cz8[o];
                        if (cz8[o + 7] > zr) zr = cz8[o + 7];
                        if (cz8[o + 8] > zr) zr = cz8[o + 8];
                        if (cz8[o + 15] > zr) zr = cz8[o + 15];
                        if (zr >= NEAR) {
                            curItem = 1 << 16 | rowIdx[r2];
                            slice(r2, band(zr));
                        }
                    }
                }
            }
        } else {
            for (int r = 0; r + 1 < rows; r++) {
                int o = r * 8;
                int zr = cz8[o], z2 = cz8[o + 7];
                if (z2 > zr) zr = z2;
                z2 = cz8[o + 8];
                if (z2 > zr) zr = z2;
                z2 = cz8[o + 15];
                if (z2 > zr) zr = z2;
                if (zr >= NEAR) {
                    items[nItems++] = zr << 11 | r;
                }
            }
        }
        if (prof != null) {
            long t1 = System.currentTimeMillis();
            prof[1] += (int) (t1 - tp);
            tp = t1;
        }
        // машина - по ближней к камере точке кузова: все ломтики под ней и дальше ложатся раньше неё
        // (по середине или заднему бамперу в заносе боком дорога ложилась поверх нижней половины)
        int rz = nearZ(car);
        int ccx0 = lastCx, ccz0 = lastCz;
        if (rz > NEAR) {
            items[nItems++] = rz << 11 | ID_CAR;
        }
        int cFar = 2 * ccz0 - rz;
        // предметы точек в окне: положение в мире -> камера
        int on = 0;
        for (int k = 0; k < tr.on && on < objRow.length; k++) {
            int s = tr.oS[k];
            if (s < i0 || s > iEnd) {
                continue;
            }
            int off = tr.oOff[k];
            int aoff = Mth.abs(off);
            int up = 0;
            if (aoff > tr.wall) {
                // за ограждением земля поднимается к откосу
                up = Mth.mul(tr.bank, Mth.div(aoff - tr.wall, 25 * Mth.ONE));
            }
            int a = tr.hd[s];
            toCam(tr.px[s] + Mth.mul(Mth.cos(a), off), tr.py[s] + up, tr.pz[s] - Mth.mul(Mth.sin(a), off));
            boolean gate = tr.oT[k] == Track.O_GATE;
            // картонки ближе 2.4 м не рисуются (их не обрезать), ворота - многоугольники с обрезкой
            if (tz < NEAR * 3 && (!gate || tz < -400)) {
                continue;
            }
            // картонка ближе 5 м посреди экрана закрыла бы машину (камера у самого дерева) - не рисовать
            if (tz < 160 && !gate && tx < tz / 2 && tx > -tz / 2) {
                continue;
            }
            objRow[on] = k;
            objX[on] = tx;
            objY[on] = ty;
            objZ[on] = tz;
            int key = tz + 1;
            if (!gate && tz > rz && tz < cFar) {
                // предмет рядом с машиной по глубине: сравнить с глубиной кузова на его вертикали
                objZt = tz;
                int zc = carZAt(tx, ccx0, ccz0, ccz0 - rz);
                key = tz < zc ? rz - 1 : rz + 1;
            }
            items[nItems++] = key << 11 | ID_OBJ | on;
            on++;
        }
        if (ghost != null) {
            int rc = rz;
            rz = nearZ(ghost);
            // две машины между собой - по центрам: дальняя раньше
            if (lastCz > ccz0 && rz <= rc) {
                rz = rc + 1;
            } else if (lastCz <= ccz0 && rz >= rc) {
                rz = rc - 1;
            }
            if (rz > NEAR) {
                items[nItems++] = rz << 11 | ID_GHOST;
            }
        }
        if (useZ) {
            // С Z-буфером рисуем от ближних к дальним (early-Z отсекает скрытое за гребнем и в шпильке!)
            sortAsc(items, nItems);
        } else {
            sortDesc(items, nItems);
        }
        boolean drawGhostLast = useZ && ghost != null;
        for (int k = 0; k < nItems; k++) {
            int it = items[k];
            int id = it & 2047;

            int band = band(it >> 11);
            zMode = 0;
            if (id < ID_OBJ) {
                curItem = 1 << 16 | rowIdx[id];
                slice(id, band);
            } else if (id < ID_CAR) {
                int ob = objRow[id - ID_OBJ];
                curItem = (t.oT[ob] == Track.O_GATE ? 6 : 2) << 16 | ob;
                zMode = 1;
                zConst = objZ[id - ID_OBJ];
                object(id - ID_OBJ, band);
            } else if (id == ID_CAR) {
                curItem = 3 << 16;
                drawCar(car, false);
            } else if (!drawGhostLast) {
                curItem = 4 << 16;
                drawCar(ghost, true);
            }
        }
        if (drawGhostLast) {
            curItem = 4 << 16;
            zWrite = false;
            drawCar(ghost, true);
            zWrite = true;
        }
        if (useZ) {
            drawParticles();
        }
        if (prof != null) {
            prof[2] += (int) (System.currentTimeMillis() - tp);
        }
        zOn = false;
    }

    /** 3D-пыль, снег и искры из кольцевого буфера (с проверкой Z-буфера, 0 new!). */
    private void drawParticles() {
        int[] f = fb, zb0 = zbuf;
        int base = zBase;
        for (int i = 0; i < MAX_P; i++) {
            int lf = ptLife[i];
            if (lf <= 0) continue;
            toCamCar(ptX[i], ptY[i], ptZ[i]);
            if (tz < NEAR * 2 || tz > 2400) continue;
            int sx = CX + tx * F / tz;
            int sy = CY - ty * F / tz;
            if (sx < 1 || sx >= W - 1 || sy < 1 || sy >= H - 1) continue;
            int z = base + (izOf(tz) << 10) + (1 << 16);
            int p = sy * W + sx;
            int c = ptCol[i];
            if (z >= zb0[p]) {
                f[p] = c;
                if (lf > 5) {
                    if (z >= zb0[p + 1]) f[p + 1] = c;
                    if (z >= zb0[p + W]) f[p + W] = c;
                }
            }
        }
    }

    /** Номера в списке рисования: ломтик дороги (0..), предмет, машина, призрак. */
    private static final int ID_OBJ = 1024, ID_CAR = 2000, ID_GHOST = 2001;

    private void pt(int o, int x0, int y0, int z0, int nx, int ny, int nz, int off, int up) {
        // off, up - м 16.16; n - ду/м * 2^11 (n = 32 * компонента 16.16 / 65536 * 2^11 ... см. dir)
        int m = off >> 6;   // м * 1024
        int u = up >> 6;
        cx8[o] = x0 + ((nx >> 5) * m >> 16);
        cy8[o] = y0 + ((ny >> 5) * m >> 16) + ((cp >> 5) * u >> 16);
        cz8[o] = z0 + ((nz >> 5) * m >> 16) - ((sp >> 5) * u >> 16);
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
        // небо: первая строка полосы - циклом, остальные копией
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
        // земля до низа: цвет откоса со ступенью дымки по расстоянию до ровной земли в этой строке
        // (раньше вся - самым дальним цветом, и за краем откоса вблизи земля была цвета дымки)
        int o = hz * W;
        int g = pal[P_OUTER * 5 + groundBand[hz]];
        for (int x = 0; x < W; x++) {
            f[o + x] = g;
        }
        for (int y = hz + 1; y < H; y++) {
            int c = pal[P_OUTER * 5 + groundBand[y]];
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
        // Монолитные облака и двухслойные горы/лес (576 пикс = 1:1 с поворотом камеры — 0 волнения!)
        int ox = ((camH >>> 16) * PAN_W) >>> 16;
        // Мягкие облака в небе
        int clCol = Mth.mix(skyLow, 0xFFFFFF, 160);
        for (int k = 0; k < clX.length; k++) {
            int dx = clX[k] - ox;
            if (dx < -30) dx += PAN_W;
            else if (dx >= PAN_W - 30) dx -= PAN_W;
            int rw = clW[k];
            if (dx + rw < 0 || dx - rw >= W) continue;
            int cy0 = clY[k];
            for (int r = -1; r <= 1; r++) {
                int yy = cy0 + r;
                if (yy < 1 || yy >= hz - 4) continue;
                int w0 = r == 0 ? rw : (rw * 3) >> 2;
                int xa = dx - w0, xb = dx + w0;
                if (xa < 0) xa = 0;
                if (xb > W) xb = W;
                int o2 = yy * W;
                for (int x = xa; x < xb; x++) {
                    f[o2 + x] = clCol;
                }
            }
        }
        int fogFar = Mth.mix(mount, fog, 130);
        int fogCap = Mth.mix(cap, fog, 75);
        int fogNear = Mth.mix(ridge, fog, 80);
        int top = hz;
        byte[] pf = profFar, pn = profNear;
        for (int x = 0; x < W; x++) {
            int idx = ox + x;
            if (idx >= PAN_W) idx -= PAN_W;
            int hf = pf[idx];
            int hn = pn[idx];
            mh[x] = hf;
            mn[x] = hn;
            int hi = hf > hn ? hf : hn;
            if (hz - hi < top) {
                top = hz - hi;
            }
        }
        if (top < 0) {
            top = 0;
        }
        for (int y = top; y < hz; y++) {
            int o2 = y * W;
            int dy = hz - y;
            for (int x = 0; x < W; x++) {
                int hn = mn[x];
                if (dy <= hn) {
                    f[o2 + x] = fogNear;
                } else {
                    int hf = mh[x];
                    if (dy <= hf) {
                        f[o2 + x] = (dy > hf - (hf >> 2) - 1 && hf > 14) ? fogCap : fogFar;
                    }
                }
            }
        }
    }

    private final int[] mh = new int[W], mn = new int[W];
    /** Ступень дымки ровной земли по строке экрана (камера на высоте CAM_UP). */
    private final byte[] groundBand = new byte[H];

    // ================= ломтик дороги =================

    private void slice(int r, int band) {
        Track tr = t;
        int a = r * 8, b = a + 8;
        int i = rowIdx[r];
        int s = tr.surf[i];
        int stripe = (i >> 1) & 1;
        boolean far = rowIdx[r + 1] - i > 1 || band >= 2;
        int bo = band;
        int id = curItem;
        // откосы
        q(a, b, 0, 1, pal[P_OUTER * 5 + bo]);
        q(a, b, 6, 7, pal[P_OUTER * 5 + bo]);
        curItem = id | 1 << 12;
        int vc = pal[(stripe == 0 ? P_VERGE_A : P_VERGE_B) * 5 + bo];
        if (far) {
            q(a, b, 1, 3, vc);
            q(a, b, 4, 6, vc);
        } else {
            q(a, b, 1, 2, vc);
            q(a, b, 5, 6, vc);
            int shc = pal[P_SH * 5 + bo];
            q(a, b, 2, 3, shc);
            q(a, b, 4, 5, shc);
        }
        curItem = id | 2 << 12;
        q(a, b, 3, 4, pal[(stripe == 0 ? P_ROAD_A : P_ROAD_B) * 5 + s * 5 + bo]);
        if (!far) {
            // колея (гравий, грязь, снег) или прерывистая разметка (асфальт) — поверх полотна с zBias
            boolean oldWz = zWrite;
            int oldBias = zBias;
            zWrite = false;
            zBias = 6 << 16;
            int rc = pal[(P_RUT + s) * 5 + bo];
            if (s == Surf.ASPHALT) {
                if (stripe == 0) {
                    strip(r, -Mth.ONE / 8, Mth.ONE / 8, rc);
                }
            } else if (s != Surf.ICE) {
                strip(r, -Mth.ONE * 13 / 10, -Mth.ONE * 7 / 10, rc);
                strip(r, Mth.ONE * 7 / 10, Mth.ONE * 13 / 10, rc);
            }
            zWrite = oldWz;
            zBias = oldBias;
        }
    }

    private void q(int a, int b, int j0, int j1, int c) {
        v(cx8[a + j0], cy8[a + j0], cz8[a + j0]);
        v(cx8[a + j1], cy8[a + j1], cz8[a + j1]);
        v(cx8[b + j1], cy8[b + j1], cz8[b + j1]);
        v(cx8[b + j0], cy8[b + j0], cz8[b + j0]);
        poly(c);
    }

    /** Полоса на дороге от смещения o0 до o1 (м 16.16) - между строками r и r+1. */
    private void strip(int r, int o0, int o1, int c) {
        int r2 = r + 1;
        sv(r, o0);
        sv(r, o1);
        sv(r2, o1);
        sv(r2, o0);
        poly(c);
    }

    /**
     * Точка полосы на дороге. Раньше полосы поднимались на 1 ду над дорогой - их ближний край уходил
     * вверх, и между соседними кусками колеи светилась полоска дороги (пунктир поперёк колеи).
     */
    private void sv(int r, int off) {
        int m = off >> 6;
        v(ccx[r] + ((cnx[r] >> 5) * m >> 16), ccy[r] + ((cny[r] >> 5) * m >> 16), ccz[r] + ((cnz[r] >> 5) * m >> 16));
    }

    // ================= предметы =================

    private void object(int j, int band) {
        Track tr = t;
        int k = objRow[j];
        int off = tr.oOff[k];
        int type = tr.oT[k];
        if (type == Track.O_GATE) {
            gate(tr.oS[k], band);
            return;
        }
        int ox = objX[j], oy = objY[j], oz = objZ[j];
        bx = (CX << 4) + ox * F16 / oz;
        by = (CY << 4) - oy * F16 / oz;
        sc = (F << 21) / oz;
        if (bx < -64 * 16 || bx > (W + 64) * 16) {
            return;
        }
        flatIz = izOf(oz);
        int[] p = pal;
        int b = band;
        switch (type) {
            case Track.O_FIR:
            case Track.O_SNOWFIR: {
                boolean snow = type == Track.O_SNOWFIR;
                rect(-4, 0, 4, 18, p[P_TRUNK * 5 + b]);
                tri(-26, 12, 26, 12, 0, 62, p[P_FIR * 5 + b]);
                tri(-20, 38, 20, 38, 0, 86, p[(snow ? P_SNOW : P_FIR2) * 5 + b]);
                tri(-13, 62, 13, 62, 0, 108, p[(snow ? P_FIR2 : P_FIR) * 5 + b]);
                if (snow) {
                    tri(-8, 90, 8, 90, 0, 112, p[P_SNOW * 5 + b]);
                }
                break;
            }
            case Track.O_PINE:
                rect(-3, 0, 3, 72, p[P_TRUNK * 5 + b]);
                hexa(0, 88, 30, 20, p[P_PINE * 5 + b]);
                hexa(-6, 96, 16, 10, p[P_FIR2 * 5 + b]);
                break;
            case Track.O_BIRCH:
                rect(-3, 0, 3, 60, p[P_BIRCH * 5 + b]);
                rect(-3, 20, 3, 23, p[P_BLACK * 5 + b]);
                hexa(0, 70, 22, 26, p[P_LEAF * 5 + b]);
                break;
            case Track.O_ROCK:
                v5(-22, 0, 22, 0, 18, 14, 2, 24, -16, 16, p[P_ROCK * 5 + b]);
                tri(-14, 16, 2, 24, 18, 14, p[P_ROCK2 * 5 + b]);
                break;
            case Track.O_POLE:
                rect(-1, 0, 1, 26, p[P_RED * 5 + b]);
                rect(-1, 26, 1, 34, p[P_WHITE * 5 + b]);
                break;
            case Track.O_CHEVRON: {
                rect(-1, 0, 1, 10, p[P_BLACK * 5 + b]);
                rect(-10, 10, 10, 24, p[P_YELLOW * 5 + b]);
                int d = off < 0 ? 1 : -1;   // стрелка в сторону поворота (знак - за дорогой)
                tri(-6 * d, 12, -6 * d, 22, 6 * d, 17, p[P_BLACK * 5 + b]);
                break;
            }
            case Track.O_FLAG:
                rect(-1, 0, 1, 40, p[P_WHITE * 5 + b]);
                rect(off < 0 ? 1 : -15, 26, off < 0 ? 15 : -1, 38, p[P_BLUE * 5 + b]);
                break;
            case Track.O_PILE:
                v5(-36, 0, 36, 0, 14, 22, 0, 30, -16, 22, p[P_PILE * 5 + b]);
                tri(0, 30, 14, 22, 36, 0, p[P_PILE2 * 5 + b]);
                break;
            case Track.O_TYRES:
                rect(-10, 0, 10, 14, p[P_TYRE * 5 + b]);
                rect(-10, 5, 10, 7, p[P_WHITE * 5 + b]);
                break;
            default:
        }
        flatIz = 0;
    }

    /** Ворота старта/финиша: два столба у краёв дороги и клетчатая перекладина над ней. */
    private void gate(int s, int band) {
        Track tr = t;
        toCam(tr.px[s], tr.py[s], tr.pz[s]);
        gcx = tx;
        gcy = ty;
        gcz = tz;
        int a = tr.hd[s];
        int nxw = Mth.cos(a) >> 4, nzw = -Mth.sin(a) >> 4;
        int ch4 = ch >> 4, sh4 = sh >> 4;
        gnx = (nxw * ch4 - nzw * sh4) >> 8;
        int nf = (nxw * sh4 + nzw * ch4) >> 8;
        gny = ((nf >> 4) * (sp >> 4)) >> 8;
        gnz = ((nf >> 4) * (cp >> 4)) >> 8;
        int r = 0;
        int hw = t.halfW + Mth.ONE;
        int b = band;
        for (int side = -1; side <= 1; side += 2) {
            int o = side * hw;
            gv(r, o - Mth.ONE / 6, 0);
            gv(r, o + Mth.ONE / 6, 0);
            gv(r, o + Mth.ONE / 6, Mth.ONE * 47 / 10);
            gv(r, o - Mth.ONE / 6, Mth.ONE * 47 / 10);
            poly(pal[P_WHITE * 5 + b]);
        }
        int cells = 8;
        for (int k = 0; k < cells; k++) {
            int o0 = -hw + (2 * hw) * k / cells, o1 = -hw + (2 * hw) * (k + 1) / cells;
            for (int row = 0; row < 2; row++) {
                int y0 = Mth.ONE * 38 / 10 + row * Mth.ONE * 4 / 10, y1 = y0 + Mth.ONE * 4 / 10;
                gv(r, o0, y0);
                gv(r, o1, y0);
                gv(r, o1, y1);
                gv(r, o0, y1);
                poly(pal[(((k + row) & 1) == 0 ? P_BLACK : P_WHITE) * 5 + b]);
            }
        }
    }

    private int gcx, gcy, gcz, gnx, gny, gnz;

    private void gv(int r, int off, int up) {
        int m = off >> 6, u = up >> 6;
        v(gcx + ((gnx >> 5) * m >> 16),
            gcy + ((gny >> 5) * m >> 16) + ((cp >> 5) * u >> 16),
            gcz + ((gnz >> 5) * m >> 16) - ((sp >> 5) * u >> 16));
    }

    // ================= прочее =================

    /** Цвет ровной земли на ступени дымки b (для проверки картинки). */
    int groundCol(int b) {
        return pal[P_OUTER * 5 + b];
    }
}
