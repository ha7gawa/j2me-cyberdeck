package carlab;

/**
 * Полноценный целочисленный 3D-движок для «АвтоЛаб» (128x119 в int[] fb, 0 float, 0 new в кадре):
 *   - 3D-мир с честным отсечением по ближней плоскости zNear (стены не пропадают вплотную при ударе!);
 *   - перспективный 3D-пол (асфальт, гравий, снег, ледяной круг, 4 полосы, 8-м сетка, разметка);
 *   - настоящая многокоробочная 3D-машина с поворотом, креном/тангажом подвески, спойлером,
 *     стёклами, стоп-огнями, фарами и поворачивающимися передними 3D-колёсами;
 *   - 3D машины-манекены (вращаются при таране!), 3D конусы, 3D-искры и 3D-следы шин;
 *   - 3 камеры: 0 = 3D позади (Chase), 1 = 3D капот, 2 = Сверху (лабораторный вид с векторами).
 */
public final class View {
    public static final int W = 128, H = 119;
    public static final int CAM_CHASE = 0, CAM_HOOD = 1, CAM_TOP = 2;
    public static final String[] CAM_NAME = {"3D позади", "3D капот", "Сверху"};
    private static final int ONE = Mth.ONE;
    private static final int FOCAL = 104;
    private static final int Z_NEAR = ONE >> 2; // 0.25 м — грани не исчезают даже вплотную!

    public final int[] fb = new int[W * H];
    /**
     * 32-битный попиксельный Z-буфер в int[] с «эпохой кадра» (как в «Лучине»):
     * хранит zBase + (1/z << 12) напрямую — без сдвига >> 12 и без (short) на каждый пиксель!
     * Каждый кадр zBase растёт на Z_STEP (2^28), поэтому буфер чистится только 1 раз в 6 кадров.
     */
    private final int[] zbuf = new int[W * H];
    private static final int[] ZERO_Z = new int[W];
    private static final int Z_STEP = 1 << 28;
    private int zBase;
    public int camMode = CAM_CHASE;
    public boolean showVectors = true;
    /** Счётчик полигонов последнего 3D-кадра (для теста скорости). */
    public int lastPolys;
    /** Счётчики профилировщика (включаются только на время замера, в игре = 0 накладных). */
    boolean profOn;
    int lastClipped, lastPixTest, lastPixDraw;

    // Буферы растеризатора и Sutherland-Hodgman отсечения (без new в кадре!)
    private final int[] left = new int[H], right = new int[H];
    private final int[] leftZ = new int[H], rightZ = new int[H];
    private final int[] qx = new int[10], qy = new int[10], qz = new int[10];
    private final int[] cxIn = new int[10], cyIn = new int[10], czIn = new int[10];
    private final int[] cxOut = new int[10], cyOut = new int[10], czOut = new int[10];
    private final int[] ordIdx = new int[40], ordDist = new int[40];

    // Плавная камера
    private int camX, camZ, camHd;
    private boolean camInit;

    // Параметры текущего 3D-кадра (кэш в полях, без передачи 10 аргументов)
    private int ex, ey, ez, csh, cch, hor;

    public View() {
    }

    public void resetCam(CarSim sim) {
        camX = sim.x;
        camZ = sim.z;
        camHd = sim.hd;
        camInit = true;
    }

    public void render(CarSim sim) {
        if (!camInit) {
            resetCam(sim);
        }
        int tx = sim.x + (sim.vx >> 2);
        int tz = sim.z + (sim.vz >> 2);
        camX += (tx - camX) >> 2;
        camZ += (tz - camZ) >> 2;
        // В 3D позади камера чуть мягче следует за курсом — красиво видно угол дрифта!
        int dh = sim.hd - camHd;
        camHd += camMode == CAM_CHASE ? (dh >> 3) : (dh >> 1);
        lastPolys = 0;
        lastClipped = 0;
        lastPixTest = 0;
        lastPixDraw = 0;

        if (camMode == CAM_TOP) {
            renderTop(sim);
        } else {
            render3D(sim);
        }
    }

    // ==================== 3D-МИР И 3D-МАШИНА ====================

    private void render3D(CarSim sim) {
        Arena a = sim.arena;
        int shkX = sim.shake > 0 ? (((sim.steps * 17) & 3) - 1) * (sim.shake >> 2) : 0;
        int shkY = sim.shake > 0 ? (((sim.steps * 31) & 3) - 1) * (sim.shake >> 2) : 0;
        hor = (camMode == CAM_HOOD ? 48 : 42) + shkY;
        if (hor < 26) hor = 26;
        if (hor > 64) hor = 64;

        // Положение 3D-камеры
        if (camMode == CAM_HOOD) {
            int sh = Mth.sin(sim.hd), ch = Mth.cos(sim.hd);
            csh = sh;
            cch = ch;
            ex = sim.x + Mth.mul(sh, ONE / 2);
            ez = sim.z + Mth.mul(ch, ONE / 2);
            ey = (ONE * 145) / 100;
        } else {
            csh = Mth.sin(camHd);
            cch = Mth.cos(camHd);
            // 7.2 м позади, высота 2.85 м + пружинная коллизия камеры со стенами и блоками!
            int wantEx = sim.x - Mth.mul(csh, 72 * ONE / 10) + Mth.mul(cch, shkX * (ONE / 8));
            int wantEz = sim.z - Mth.mul(cch, 72 * ONE / 10) - Mth.mul(csh, shkX * (ONE / 8));
            clampCamera3D(a, sim.x, sim.z, wantEx, wantEz);
            ey = 285 * ONE / 100;
        }

        // 1. Небо с градиентом и мягкой дымкой у горизонта (быстрый arraycopy)
        for (int y = 0; y < hor; y++) {
            int t = (y << 8) / hor;
            int r = (0x18 * (256 - t) + 0x84 * t) >> 8;
            int g = (0x36 * (256 - t) + 0xA4 * t) >> 8;
            int b = (0x6E * (256 - t) + 0xC4 * t) >> 8;
            fillRow(y * W, (r << 16) | (g << 8) | b);
        }

        // 2. Настоящий перспективный 3D-пол и эпоха Z-буфера (чистится только 1 раз в 6 кадров!)
        renderGround3D(a);
        nextZEpoch();

        // 3. Следы шин на 3D-дороге (точками 2x1 по проекции)
        for (int i = 0; i < sim.skCount; i++) {
            int dx = sim.skX[i] - ex, dz = sim.skZ[i] - ez;
            int cz = (((dx >> 4) * (csh >> 4)) >> 8) + (((dz >> 4) * (cch >> 4)) >> 8);
            if (cz < Z_NEAR || cz > 42 * ONE) continue;
            int cx = (((dx >> 4) * (cch >> 4)) >> 8) - (((dz >> 4) * (csh >> 4)) >> 8);
            int cz8 = cz >> 8;
            int sx = (W >> 1) + ((cx >> 8) * FOCAL) / cz8;
            int sy = hor + ((ey >> 8) * FOCAL) / cz8;
            if (sx >= 0 && sx < W - 1 && sy >= hor && sy < H) {
                int p = sy * W + sx;
                fb[p] = sim.skCol[i];
                fb[p + 1] = sim.skCol[i];
            }
        }

        // 4. Внешние стены полигона (полосатый красно-белый отбойник, сегментами по ~12 м)
        drawPerimeter3D(a);

        // 5. Собрать и отсортировать все 3D-объекты (блоки, манекены, конусы, машину игрока) от дальних к ближним
        int nDraw = 0;
        for (int i = 0; i < a.nObs && nDraw < 40; i++) {
            int mx = (a.ox0[i] + a.ox1[i]) >> 1;
            int mz = (a.oz0[i] + a.oz1[i]) >> 1;
            int fz = Mth.mul(mx - ex, csh) + Mth.mul(mz - ez, cch);
            if (fz < -16 * ONE || fz > 105 * ONE) continue;
            ordIdx[nDraw] = i; // 0..15: статический AABB-блок
            ordDist[nDraw] = fz;
            nDraw++;
        }
        for (int i = 0; i < a.nDyn && nDraw < 40; i++) {
            int fz = Mth.mul(a.dx[i] - ex, csh) + Mth.mul(a.dz[i] - ez, cch);
            if (fz < -2 * ONE || fz > 95 * ONE) continue;
            ordIdx[nDraw] = 100 + i; // 100+: динамический конус / машина-манекен
            ordDist[nDraw] = fz;
            nDraw++;
        }
        if (camMode == CAM_CHASE && nDraw < 40) {
            int fz = Mth.mul(sim.x - ex, csh) + Mth.mul(sim.z - ez, cch);
            ordIdx[nDraw] = 200; // 200: 3D-машина игрока!
            ordDist[nDraw] = fz;
            nDraw++;
        }
        // Сортировка вставками по убыванию глубины (художник)
        for (int i = 1; i < nDraw; i++) {
            int ki = ordIdx[i], kd = ordDist[i], j = i - 1;
            while (j >= 0 && ordDist[j] < kd) {
                ordIdx[j + 1] = ordIdx[j];
                ordDist[j + 1] = ordDist[j];
                j--;
            }
            ordIdx[j + 1] = ki;
            ordDist[j + 1] = kd;
        }

        // 6. Отрисовка всех отсортированных 3D-объектов
        for (int i = 0; i < nDraw; i++) {
            int id = ordIdx[i];
            if (id < 100) {
                int h3 = (a.oH[id] * ONE) / 10;
                drawBlock3D(a.ox0[id], a.oz0[id], a.ox1[id], a.oz1[id], h3, a.oCol[id]);
            } else if (id < 200) {
                int di = id - 100;
                if (a.dKind[di] == 0) {
                    drawCone3D(a.dx[di], a.dz[di], a.dCol[di]);
                } else {
                    drawCar3D(a.dx[di], a.dz[di], a.dhd[di], 0, 0, 0, a.dCol[di], false);
                }
            } else {
                int bodyCol = sim.drive == CarSim.FWD ? 0xF0C024 : sim.drive == CarSim.RWD ? 0xD83828 : 0xF08820;
                drawCar3D(sim.x, sim.z, sim.hd, sim.steer, sim.pitch, sim.roll, bodyCol, sim.handbrake);
            }
        }

        // 7. 3D-искры при столкновении (с проверкой Z-буфера — не светят сквозь бетонные стены!)
        for (int i = 0; i < CarSim.MAX_SPARK; i++) {
            int lf = sim.spLife[i];
            if (lf <= 0) continue;
            int sy3 = (lf * ONE) / 16; // подпрыгивают вверх на ~1 м
            int dx = sim.spX[i] - ex, dy = sy3 - ey, dz = sim.spZ[i] - ez;
            int cz = (((dx >> 4) * (csh >> 4)) >> 8) + (((dz >> 4) * (cch >> 4)) >> 8);
            if (cz < Z_NEAR) continue;
            int cx = (((dx >> 4) * (cch >> 4)) >> 8) - (((dz >> 4) * (csh >> 4)) >> 8);
            int cz8 = cz >> 8;
            int sx = (W >> 1) + ((cx >> 8) * FOCAL) / cz8;
            int sy = hor - ((dy >> 8) * FOCAL) / cz8;
            int iz = (1 << 21) / (cz8 > 4 ? cz8 : 4);
            if (iz > 32766) iz = 32766;
            if (sx >= 1 && sx < W - 1 && sy >= 1 && sy < H - 1 && (zBase + (iz << 12)) >= zbuf[sy * W + sx]) {
                fillRect(sx - 1, sy - 1, 3, 3, (lf & 1) == 0 ? 0xFFF050 : 0xFF7020);
            }
        }

        // 8. Капот в режиме CAM_HOOD
        if (camMode == CAM_HOOD) {
            int bodyCol = sim.drive == CarSim.FWD ? 0xF0C024 : sim.drive == CarSim.RWD ? 0xD83828 : 0xF08820;
            int hy = H - 18 + (sim.pitch >> 11);
            qx[0] = 16; qy[0] = H;
            qx[1] = 28; qy[1] = hy;
            qx[2] = W - 28; qy[2] = hy;
            qx[3] = W - 16; qy[3] = H;
            fillConvex(4, bodyCol);
            qx[0] = 56; qy[0] = H;
            qx[1] = 59; qy[1] = hy;
            qx[2] = W - 59; qy[2] = hy;
            qx[3] = W - 56; qy[3] = H;
            fillConvex(4, 0xF0F0E8);
        }

        // Вспышка рамки при сильном ударе о стену
        if (sim.shake > 3) {
            drawRect(0, 0, W - 1, H - 1, 0xFF4028);
        }
    }

    /**
     * Пружинная коллизия 3D-камеры (spring-arm): не пускает камеру внутрь блоков и за стены полигона!
     * Камера остаётся минимум в 0.65 м от любой стены (> Z_NEAR = 0.25 м) — внутренности никогда не видны.
     */
    private void clampCamera3D(Arena a, int cx0, int cz0, int wantX, int wantZ) {
        int pad = (ONE * 65) / 100;
        // 1. Ограничение по внешним стенам полигона (по лучу от машины к камере)
        int tBest = ONE; // доля пути 0..ONE
        int dx = wantX - cx0, dz = wantZ - cz0;
        if (dx < 0 && wantX < a.minX + pad) {
            int t = Mth.div(a.minX + pad - cx0, dx);
            if (t < tBest) tBest = t;
        } else if (dx > 0 && wantX > a.maxX - pad) {
            int t = Mth.div(a.maxX - pad - cx0, dx);
            if (t < tBest) tBest = t;
        }
        if (dz < 0 && wantZ < a.minZ + pad) {
            int t = Mth.div(a.minZ + pad - cz0, dz);
            if (t < tBest) tBest = t;
        } else if (dz > 0 && wantZ > a.maxZ - pad) {
            int t = Mth.div(a.maxZ - pad - cz0, dz);
            if (t < tBest) tBest = t;
        }
        // 2. Отсечение луча камеры против каждого статического блока AABB (slab-метод, чистый int)
        for (int i = 0; i < a.nObs; i++) {
            int x0 = a.ox0[i] - pad, x1 = a.ox1[i] + pad;
            int z0 = a.oz0[i] - pad, z1 = a.oz1[i] + pad;
            int tEnter = 0, tExit = tBest;
            if (dx == 0) {
                if (cx0 < x0 || cx0 > x1) continue;
            } else {
                int t1 = Mth.div(x0 - cx0, dx), t2 = Mth.div(x1 - cx0, dx);
                if (t1 > t2) { int tmp = t1; t1 = t2; t2 = tmp; }
                if (t1 > tEnter) tEnter = t1;
                if (t2 < tExit) tExit = t2;
                if (tEnter > tExit) continue;
            }
            if (dz == 0) {
                if (cz0 < z0 || cz0 > z1) continue;
            } else {
                int t1 = Mth.div(z0 - cz0, dz), t2 = Mth.div(z1 - cz0, dz);
                if (t1 > t2) { int tmp = t1; t1 = t2; t2 = tmp; }
                if (t1 > tEnter) tEnter = t1;
                if (t2 < tExit) tExit = t2;
                if (tEnter > tExit) continue;
            }
            if (tEnter > 0 && tEnter < tBest) {
                tBest = tEnter;
            }
        }
        if (tBest < ONE / 4) tBest = ONE / 4; // не ближе ~1.8 м к машине
        ex = cx0 + Mth.mul(dx, tBest);
        ez = cz0 + Mth.mul(dz, tBest);
        // Страховка: если всё же зацепили край блока, чуть прижмём внутри границ
        ex = Mth.clamp(ex, a.minX + pad, a.maxX - pad);
        ez = Mth.clamp(ez, a.minZ + pad, a.maxZ - pad);
    }

    /**
     * Быстрый перспективный 3D-пол: ветвление по арене вынесено наружу цикла по x,
     * у горизонта (dy < 12) шаг 4 пикселя, вблизи 2 пикселя — в ~2 раза быстрее на ARM9!
     */
    private void renderGround3D(Arena a) {
        int[] f = fb;
        int aid = a.id;
        int minX = a.minX, maxX = a.maxX, minZ = a.minZ, maxZ = a.maxZ;
        int sh = csh, ch = cch;
        int ex0 = ex, ez0 = ez;
        int eyF = ey * FOCAL;
        int iceR2 = 13 * 16 * 13 * 16;

        for (int y = hor; y < H; y++) {
            int dy = y - hor + 1;
            int row = y * W;
            if (dy <= 2) {
                fillRow(row, 0x728496);
                continue;
            }
            int zDist = eyF / dy;
            int cxW = ex0 + (((zDist >> 4) * (sh >> 4)) >> 8);
            int czW = ez0 + (((zDist >> 4) * (ch >> 4)) >> 8);
            boolean far = dy < 12;
            int step = far ? ((zDist << 2) / FOCAL) : ((zDist << 1) / FOCAL);
            int dwx = ((step >> 4) * (ch >> 4)) >> 8;
            int dwz = -(((step >> 4) * (sh >> 4)) >> 8);
            int halfSteps = far ? 16 : 32;
            int wx = cxW - dwx * halfSteps;
            int wz = czW - dwz * halfSteps;
            // Палитра текущей строки (с лёгкой дымкой при dy < 9 без if внутри цикла!)
            boolean fog = dy < 9;
            int cA0 = fog ? 0x596673 : 0x424852, cA1 = fog ? 0x54616E : 0x393F48;
            int cG0 = fog ? 0x7B7A74 : 0x867054, cG1 = fog ? 0x73736E : 0x766248;
            int cS0 = fog ? 0xA1B0BE : 0xD2DCE8, cS1 = fog ? 0x99A9B8 : 0xC2CEDC;
            int cI0 = fog ? 0x80A5BE : 0x90C6E8, cI1 = fog ? 0x779DB8 : 0x7EB6DC;
            int dxPx = far ? 4 : 2;

            if (aid == 0) {
                for (int x = 0; x < W; x += dxPx, wx += dwx, wz += dwz) {
                    int c;
                    if (wx < minX || wx > maxX || wz < minZ || wz > maxZ) {
                        c = 0x243424;
                    } else {
                        int chk = ((wx >> 19) + (wz >> 19)) & 1;
                        int mx = wx >> 12, mz = wz >> 12;
                        if (mx * mx + mz * mz < iceR2) c = chk == 0 ? cI0 : cI1;
                        else if (wz > 28 * ONE) c = chk == 0 ? cG0 : cG1;
                        else c = chk == 0 ? cA0 : cA1;
                    }
                    int p = row + x;
                    f[p] = c; f[p + 1] = c;
                    if (far) { f[p + 2] = c; f[p + 3] = c; }
                }
            } else if (aid == 1) {
                for (int x = 0; x < W; x += dxPx, wx += dwx, wz += dwz) {
                    int c;
                    if (wx < minX || wx > maxX || wz < minZ || wz > maxZ) {
                        c = 0x243424;
                    } else {
                        int chk = ((wx >> 19) + (wz >> 19)) & 1;
                        if (wz > 24 * ONE && wz < 48 * ONE) c = chk == 0 ? cG0 : cG1;
                        else c = chk == 0 ? cA0 : cA1;
                    }
                    int p = row + x;
                    f[p] = c; f[p + 1] = c;
                    if (far) { f[p + 2] = c; f[p + 3] = c; }
                }
            } else if (aid == 2) {
                for (int x = 0; x < W; x += dxPx, wx += dwx, wz += dwz) {
                    int c;
                    if (wx < minX || wx > maxX || wz < minZ || wz > maxZ) {
                        c = 0x243424;
                    } else {
                        int chk = ((wx >> 19) + (wz >> 19)) & 1;
                        c = wx > 14 * ONE ? (chk == 0 ? cG0 : cG1) : (chk == 0 ? cA0 : cA1);
                    }
                    int p = row + x;
                    f[p] = c; f[p + 1] = c;
                    if (far) { f[p + 2] = c; f[p + 3] = c; }
                }
            } else {
                for (int x = 0; x < W; x += dxPx, wx += dwx, wz += dwz) {
                    int c;
                    if (wx < minX || wx > maxX || wz < minZ || wz > maxZ) {
                        c = 0x243424;
                    } else {
                        int chk = ((wx >> 19) + (wz >> 19)) & 1;
                        if (wx < -16 * ONE) c = chk == 0 ? cA0 : cA1;
                        else if (wx < 0) c = chk == 0 ? cG0 : cG1;
                        else if (wx < 16 * ONE) c = chk == 0 ? cS0 : cS1;
                        else c = chk == 0 ? cI0 : cI1;
                    }
                    int p = row + x;
                    f[p] = c; f[p + 1] = c;
                    if (far) { f[p + 2] = c; f[p + 3] = c; }
                }
            }
        }
    }

    /** Внешний периметр полигона — сегментированный красно-белый отбойник высотой 1.7 м. */
    private void drawPerimeter3D(Arena a) {
        int h = (ONE * 17) / 10;
        drawWallStrip(a.minX, a.maxZ, a.maxX, a.maxZ, h, 8);
        drawWallStrip(a.maxX, a.maxZ, a.maxX, a.minZ, h, 8);
        drawWallStrip(a.maxX, a.minZ, a.minX, a.minZ, h, 8);
        drawWallStrip(a.minX, a.minZ, a.minX, a.maxZ, h, 8);
    }

    private void drawWallStrip(int x0, int z0, int x1, int z1, int h, int segs) {
        int dx = (x1 - x0) / segs;
        int dz = (z1 - z0) / segs;
        for (int s = 0; s < segs; s++) {
            int ax = x0 + dx * s, az = z0 + dz * s;
            int bx = ax + dx, bz = az + dz;
            // Быстрая отсечка, если весь сегмент далеко позади камеры
            int fa = Mth.mul(ax - ex, csh) + Mth.mul(az - ez, cch);
            int fb2 = Mth.mul(bx - ex, csh) + Mth.mul(bz - ez, cch);
            if (fa < Z_NEAR && fb2 < Z_NEAR) continue;
            if (fa > 105 * ONE && fb2 > 105 * ONE) continue;
            int col = (s & 1) == 0 ? 0xC84834 : 0xDCD8CE;
            drawQuadClipped(ax, 0, az, bx, 0, bz, bx, h, bz, ax, h, az, col);
        }
    }

    /** Бетонный 3D-блок (AABB) с освещёнными гранями и честным near-plane clipping. */
    private void drawBlock3D(int x0, int z0, int x1, int z1, int h, int col) {
        int cSide = darken(col);
        int cTop = brighten(col);
        // Рисуем только видимые боковые грани + верх
        if (ez < z0) drawQuadClipped(x0, 0, z0, x1, 0, z0, x1, h, z0, x0, h, z0, col);
        else if (ez > z1) drawQuadClipped(x1, 0, z1, x0, 0, z1, x0, h, z1, x1, h, z1, col);
        if (ex < x0) drawQuadClipped(x0, 0, z1, x0, 0, z0, x0, h, z0, x0, h, z1, cSide);
        else if (ex > x1) drawQuadClipped(x1, 0, z0, x1, 0, z1, x1, h, z1, x1, h, z0, cSide);
        if (ey > h) drawQuadClipped(x0, h, z0, x1, h, z0, x1, h, z1, x0, h, z1, cTop);
    }

    /** 3D-конус / дорожная тумба — рисует только 2 видимые боковые грани + верхушку (back-face culling). */
    private void drawCone3D(int wx, int wz, int col) {
        int r0 = (ONE * 55) / 100;
        int r1 = (ONE * 22) / 100;
        int h = (ONE * 115) / 100;
        int cDark = darken(col);
        if (ez < wz) {
            drawQuadClipped(wx - r0, 0, wz - r0, wx + r0, 0, wz - r0, wx + r1, h, wz - r1, wx - r1, h, wz - r1, col);
        } else {
            drawQuadClipped(wx + r0, 0, wz + r0, wx - r0, 0, wz + r0, wx - r1, h, wz + r1, wx + r1, h, wz + r1, col);
        }
        if (ex < wx) {
            drawQuadClipped(wx - r0, 0, wz + r0, wx - r0, 0, wz - r0, wx - r1, h, wz - r1, wx - r1, h, wz + r1, cDark);
        } else {
            drawQuadClipped(wx + r0, 0, wz - r0, wx + r0, 0, wz + r0, wx + r1, h, wz + r1, wx + r1, h, wz - r1, cDark);
        }
        drawQuadClipped(wx - r1, h, wz - r1, wx + r1, h, wz - r1, wx + r1, h, wz + r1, wx - r1, h, wz + r1, 0xFFF4E0);
    }

    // ==================== НАСТОЯЩАЯ 3D-МОДЕЛЬ МАШИНЫ ====================

    // Локальные оси текущей рисуемой 3D-машины (в мировых координатах)
    private int mX, mZ, mSh, mCh, mPitch, mRoll;

    /**
     * Полноценная 3D-машина в произвольном положении и повороте (используется и для игрока, и для манекенов!):
     *   - тень на земле;
     *   - 4 3D-колеса (передние поворачиваются по steer!);
     *   - 3D-кузов с капотом, скошенной кабиной, стёклами, спойлером, фарами и стоп-огнями;
     *   - крен (roll) и клевок носом (pitch) подвески!
     */
    private void drawCar3D(int wx, int wz, int hd, int steer, int pitch, int roll, int bodyCol, boolean brakeOn) {
        mX = wx;
        mZ = wz;
        mSh = Mth.sin(hd);
        mCh = Mth.cos(hd);
        mPitch = pitch;
        mRoll = roll;

        // 1. Тень на земле (y = 0.02 м, без записи в Z-буфер, чтобы шины всегда стояли поверх тени)
        drawCarQuadNoZ(-102, 2, -220, 102, 2, -220, 102, 2, 220, -102, 2, 220, 0x161A20);

        int wCol = 0x1A1C22;
        int rimCol = 0x98A2AE;
        int dx = ex - wx, dz = ez - wz;
        int eyeR = Mth.mul(dx, mCh) - Mth.mul(dz, mSh); // > 0 камера справа
        int eyeF = Mth.mul(dx, mSh) + Mth.mul(dz, mCh); // > 0 камера спереди

        // 2. Нижний корпус кузова, 4 3D-колеса, кабина, спойлер (Z-буфер решает порядок попиксельно!)
        drawCarBox(-94, 22, -212, 94, 76, 212, bodyCol, eyeR, eyeF);
        drawAxleSide(-84, steer, eyeF, eyeR, wCol, rimCol);
        drawAxleSide(84, steer, eyeF, eyeR, wCol, rimCol);

        // 3. Скошенная кабина (крыша сужена по X и Z!) + стёкла
        int cabCol = darken(bodyCol);
        int glassCol = 0x223850;
        drawCarCabin(cabCol, glassCol, eyeR, eyeF);

        // 4. Задний спойлер (стойки и крыло — Z-буфер идеально разделяет и спереди, и сзади, и сверху!)
        drawCarBox(-72, 76, -204, -60, 96, -188, 0x1A1E24, eyeR, eyeF);
        drawCarBox(60, 76, -204, 72, 96, -188, 0x1A1E24, eyeR, eyeF);
        drawCarBox(-90, 96, -210, 90, 104, -182, 0x22262E, eyeR, eyeF);

        // 5. Фары (если виден перед) или задние фонари (если виден зад)
        if (eyeF < -120 * ONE / 100) {
            int lamp = brakeOn ? 0xFF2818 : 0xB82018;
            drawCarQuad(-84, 46, -214, -46, 46, -214, -46, 66, -214, -84, 66, -214, lamp, true);
            drawCarQuad(46, 46, -214, 84, 46, -214, 84, 66, -214, 46, 66, -214, lamp, true);
            drawCarQuad(-26, 36, -214, 26, 36, -214, 26, 54, -214, -26, 54, -214, 0xE8E8E0, true);
        } else if (eyeF > 120 * ONE / 100) {
            drawCarQuad(48, 46, 214, 84, 46, 214, 84, 66, 214, 48, 66, 214, 0xFFFFB8, true);
            drawCarQuad(-84, 46, 214, -48, 46, 214, -48, 66, 214, -84, 66, 214, 0xFFFFB8, true);
            drawCarQuad(-38, 34, 214, 38, 34, 214, 38, 56, 214, -38, 56, 214, 0x1E2228, true);
        }
    }

    private void drawAxleSide(int lxCm, int steer, int eyeF, int eyeR, int wCol, int rimCol) {
        if (eyeF < 0) {
            drawWheel3D(lxCm, 130, steer, eyeF, eyeR, wCol, rimCol);
            drawWheel3D(lxCm, -135, 0, eyeF, eyeR, wCol, rimCol);
        } else {
            drawWheel3D(lxCm, -135, 0, eyeF, eyeR, wCol, rimCol);
            drawWheel3D(lxCm, 130, steer, eyeF, eyeR, wCol, rimCol);
        }
    }

    /** 3D-колесо с реальным поворотом вокруг вертикальной оси на угол steer! */
    private void drawWheel3D(int lxCm, int lzCm, int steer, int eyeF, int eyeR, int col, int rimCol) {
        // Полуразмеры колеса в см: ширина 13 см, радиус 27 см, высота 50 см
        int hw = 13, hl = 27, h = 50;
        int wSh = 0, wCh = ONE;
        if (steer != 0) {
            int s2 = (steer * steer) >> 16;
            wSh = steer - ((((s2 * steer) >> 16) * 10923) >> 16);
            wCh = ONE - (s2 >> 1);
        }
        int fx = (hl * wSh) >> 16, fz = (hl * wCh) >> 16;
        int rx = (hw * wCh) >> 16, rz = -(hw * wSh) >> 16;
        int x0 = lxCm + fx + rx, z0 = lzCm + fz + rz;
        int x1 = lxCm + fx - rx, z1 = lzCm + fz - rz;
        int x2 = lxCm - fx - rx, z2 = lzCm - fz - rz;
        int x3 = lxCm - fx + rx, z3 = lzCm - fz + rz;
        // Рисуем только видимые грани шины (когда колесо прямо — ровно 2 грани вместо 4!)
        if (steer != 0) {
            drawCarQuad(x2, 0, z2, x3, 0, z3, x3, h, z3, x2, h, z2, col, false);
            drawCarQuad(x0, 0, z0, x1, 0, z1, x1, h, z1, x0, h, z0, col, false);
            drawCarQuad(x3, 0, z3, x0, 0, z0, x0, h, z0, x3, h, z3, lxCm > 0 ? 0x242830 : col, false);
            drawCarQuad(x1, 0, z1, x2, 0, z2, x2, h, z2, x1, h, z1, lxCm < 0 ? 0x242830 : col, false);
        } else {
            int lzm = (lzCm * ONE) / 100;
            int lxm = (lxCm * ONE) / 100;
            if (eyeF < lzm) drawCarQuad(x2, 0, z2, x3, 0, z3, x3, h, z3, x2, h, z2, col, false);
            else drawCarQuad(x0, 0, z0, x1, 0, z1, x1, h, z1, x0, h, z0, col, false);
            if (eyeR > lxm) drawCarQuad(x3, 0, z3, x0, 0, z0, x0, h, z0, x3, h, z3, lxCm > 0 ? 0x242830 : col, false);
            else drawCarQuad(x1, 0, z1, x2, 0, z2, x2, h, z2, x1, h, z1, lxCm < 0 ? 0x242830 : col, false);
        }
        // Светлый обод диска только если смотрим на внешнюю боковину колеса
        if (lxCm > 0 && eyeR > (lxCm * ONE) / 100) {
            int dx0 = lxCm + (fx >> 1) + rx + 2, dz0 = lzCm + (fz >> 1) + rz;
            int dx1 = lxCm - (fx >> 1) + rx + 2, dz1 = lzCm - (fz >> 1) + rz;
            drawCarQuad(dx1, 16, dz1, dx0, 16, dz0, dx0, 44, dz0, dx1, 44, dz1, rimCol, false);
        } else if (lxCm < 0 && eyeR < (lxCm * ONE) / 100) {
            int dx0 = lxCm + (fx >> 1) - rx - 2, dz0 = lzCm + (fz >> 1) - rz;
            int dx1 = lxCm - (fx >> 1) - rx - 2, dz1 = lzCm - (fz >> 1) - rz;
            drawCarQuad(dx0, 16, dz0, dx1, 16, dz1, dx1, 44, dz1, dx0, 44, dz0, rimCol, false);
        }
    }

    /** 3D-коробка в локальных координатах машины (сантиметры), с отсечением задних граней. */
    private void drawCarBox(int x0, int y0, int z0, int x1, int y1, int z1, int col, int eyeR, int eyeF) {
        int cSide = darken(col);
        int cBack = darken(cSide);
        int cTop = brighten(col);
        if (eyeF < (z0 * ONE) / 100) {
            drawCarQuad(x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, cBack, true);
        } else if (eyeF > (z1 * ONE) / 100) {
            drawCarQuad(x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, col, true);
        }
        if (eyeR < (x0 * ONE) / 100) {
            drawCarQuad(x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, cSide, true);
        } else if (eyeR > (x1 * ONE) / 100) {
            drawCarQuad(x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, cSide, true);
        }
        drawCarQuad(x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, cTop, true);
    }

    /** Трапециевидная 3D-кабина со скошенными стёклами и крышей. */
    private void drawCarCabin(int cabCol, int glassCol, int eyeR, int eyeF) {
        int bx0 = -82, bx1 = 82, bz0 = -124, bz1 = 92, y0 = 76;
        int tx0 = -64, tx1 = 64, tz0 = -90, tz1 = 36, y1 = 128;
        int cTop = brighten(cabCol);
        // Заднее стекло
        if (eyeF < 20 * ONE / 100) {
            drawCarQuad(bx0, y0, bz0, bx1, y0, bz0, tx1, y1, tz0, tx0, y1, tz0, glassCol, true);
        }
        // Лобовое стекло
        if (eyeF > -20 * ONE / 100) {
            drawCarQuad(bx1, y0, bz1, bx0, y0, bz1, tx0, y1, tz1, tx1, y1, tz1, 0x304C68, true);
        }
        // Боковые стёкла
        if (eyeR < 0) {
            drawCarQuad(bx0, y0, bz1, bx0, y0, bz0, tx0, y1, tz0, tx0, y1, tz1, glassCol, true);
        } else {
            drawCarQuad(bx1, y0, bz0, bx1, y0, bz1, tx1, y1, tz1, tx1, y1, tz0, glassCol, true);
        }
        // Крыша
        drawCarQuad(tx0, y1, tz0, tx1, y1, tz0, tx1, y1, tz1, tx0, y1, tz1, cTop, true);
    }

    /**
     * Перевести 4 локальные вершины машины (см) в мировые координаты (с учётом mPitch/mRoll подвески)
     * и нарисовать с честным 3D-отсечением!
     */
    private void drawCarQuad(int x0, int y0, int z0, int x1, int y1, int z1,
            int x2, int y2, int z2, int x3, int y3, int z3, int col, boolean susp) {
        int wx0 = carWx(x0, z0), wy0 = carWy(x0, y0, z0, susp), wz0 = carWz(x0, z0);
        int wx1 = carWx(x1, z1), wy1 = carWy(x1, y1, z1, susp), wz1 = carWz(x1, z1);
        int wx2 = carWx(x2, z2), wy2 = carWy(x2, y2, z2, susp), wz2 = carWz(x2, z2);
        int wx3 = carWx(x3, z3), wy3 = carWy(x3, y3, z3, susp), wz3 = carWz(x3, z3);
        drawQuadClipped(wx0, wy0, wz0, wx1, wy1, wz1, wx2, wy2, wz2, wx3, wy3, wz3, col, true);
    }

    /** Тень машины на земле: проверяет Z-буфер (не вылезает поверх стен), но не пишет в Z-буфер. */
    private void drawCarQuadNoZ(int x0, int y0, int z0, int x1, int y1, int z1,
            int x2, int y2, int z2, int x3, int y3, int z3, int col) {
        int wx0 = carWx(x0, z0), wy0 = carWy(x0, y0, z0, false), wz0 = carWz(x0, z0);
        int wx1 = carWx(x1, z1), wy1 = carWy(x1, y1, z1, false), wz1 = carWz(x1, z1);
        int wx2 = carWx(x2, z2), wy2 = carWy(x2, y2, z2, false), wz2 = carWz(x2, z2);
        int wx3 = carWx(x3, z3), wy3 = carWy(x3, y3, z3, false), wz3 = carWz(x3, z3);
        drawQuadClipped(wx0, wy0, wz0, wx1, wy1, wz1, wx2, wy2, wz2, wx3, wy3, wz3, col, false);
    }

    private int carWx(int lxCm, int lzCm) {
        int lx = (lxCm * ONE) / 100, lz = (lzCm * ONE) / 100;
        return mX + (((lx >> 4) * (mCh >> 4)) >> 8) + (((lz >> 4) * (mSh >> 4)) >> 8);
    }

    private int carWz(int lxCm, int lzCm) {
        int lx = (lxCm * ONE) / 100, lz = (lzCm * ONE) / 100;
        return mZ - (((lx >> 4) * (mSh >> 4)) >> 8) + (((lz >> 4) * (mCh >> 4)) >> 8);
    }

    private int carWy(int lxCm, int lyCm, int lzCm, boolean susp) {
        int wy = (lyCm * ONE) / 100;
        if (susp) {
            wy += ((lzCm * (mPitch >> 4)) >> 8) + ((lxCm * (mRoll >> 4)) >> 8);
        }
        return wy;
    }

    // ==================== 3D-ПРОЕКЦИЯ С NEAR-PLANE CLIPPING ====================

    private void drawQuadClipped(int x0, int y0, int z0, int x1, int y1, int z1,
            int x2, int y2, int z2, int x3, int y3, int z3, int col) {
        drawQuadClipped(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, col, true);
    }

    private void drawQuadClipped(int x0, int y0, int z0, int x1, int y1, int z1,
            int x2, int y2, int z2, int x3, int y3, int z3, int col, boolean writeZ) {
        // 1. Перевод 4 вершин в пространство камеры (без new)
        toCam(0, x0, y0, z0);
        toCam(1, x1, y1, z1);
        toCam(2, x2, y2, z2);
        toCam(3, x3, y3, z3);

        // Быстрый выход: все вершины позади zNear
        int inMask = (czIn[0] >= Z_NEAR ? 1 : 0) | (czIn[1] >= Z_NEAR ? 2 : 0)
            | (czIn[2] >= Z_NEAR ? 4 : 0) | (czIn[3] >= Z_NEAR ? 8 : 0);
        if (inMask == 0) {
            return;
        }
        int n;
        int[] pxArr, pyArr, pzArr;
        if (inMask == 15) {
            // Быстрый путь (95% граней): все 4 вершины перед камерой — без отсечения!
            n = 4;
            pxArr = cxIn;
            pyArr = cyIn;
            pzArr = czIn;
        } else {
            // Честное отсечение Sutherland-Hodgman по плоскости z = Z_NEAR!
            if (profOn) lastClipped++;
            n = 0;
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) & 3;
                int za = czIn[i], zb = czIn[j];
                boolean ia = za >= Z_NEAR, ib = zb >= Z_NEAR;
                if (ia) {
                    cxOut[n] = cxIn[i];
                    cyOut[n] = cyIn[i];
                    czOut[n] = za;
                    n++;
                }
                if (ia != ib) {
                    int dz8 = (zb - za) >> 8;
                    int t = dz8 != 0 ? (((Z_NEAR - za) >> 8) << 12) / dz8 : 0; // чистый int 0..4096 без переполнения!
                    cxOut[n] = cxIn[i] + ((((cxIn[j] - cxIn[i]) >> 8) * t) >> 4);
                    cyOut[n] = cyIn[i] + ((((cyIn[j] - cyIn[i]) >> 8) * t) >> 4);
                    czOut[n] = Z_NEAR;
                    n++;
                }
            }
            if (n < 3) return;
            pxArr = cxOut;
            pyArr = cyOut;
            pzArr = czOut;
        }

        // 2. Проекция на экран + точная 1/z глубина для Z-буфера (чистый 32-битный int!)
        int minX = W, maxX = -1;
        for (int i = 0; i < n; i++) {
            int cz8 = pzArr[i] >> 8;
            if (cz8 < 4) cz8 = 4;
            int invZ = (FOCAL << 12) / cz8;
            int sx = (W >> 1) + (((pxArr[i] >> 8) * invZ) >> 12);
            int sy = hor - (((pyArr[i] >> 8) * invZ) >> 12);
            if (sx < -16000) sx = -16000; else if (sx > 16000) sx = 16000;
            if (sy < -16000) sy = -16000; else if (sy > 16000) sy = 16000;
            int iz = (1 << 21) / cz8;
            if (iz > 32766) iz = 32766; else if (iz < 1) iz = 1;
            qx[i] = sx;
            qy[i] = sy;
            qz[i] = iz;
            if (sx < minX) minX = sx;
            if (sx > maxX) maxX = sx;
        }
        if (maxX < 0 || minX >= W) return;
        fillConvexZ(n, col, writeZ);
        lastPolys++;
    }

    private void toCam(int i, int wx, int wy, int wz) {
        int dx = wx - ex, dy = wy - ey, dz = wz - ez;
        cxIn[i] = (((dx >> 4) * (cch >> 4)) >> 8) - (((dz >> 4) * (csh >> 4)) >> 8);
        cyIn[i] = dy;
        czIn[i] = (((dx >> 4) * (csh >> 4)) >> 8) + (((dz >> 4) * (cch >> 4)) >> 8);
    }

    // ==================== РЕЖИМ 2: ВИД СВЕРХУ (ЛАБОРАТОРИЯ) ====================

    private void renderTop(CarSim sim) {
        Arena a = sim.arena;
        int shkX = sim.shake > 0 ? (((sim.steps * 17) & 3) - 1) * (sim.shake >> 2) : 0;
        int shkY = sim.shake > 0 ? (((sim.steps * 31) & 3) - 1) * (sim.shake >> 2) : 0;
        int cx = camX, cz = camZ;

        int[] f = fb;
        int stepM = ONE / 3;
        int xStart = cx - (W / 2 - shkX) * stepM;
        int zStart = cz + (H / 2 + shkY) * stepM;
        for (int y = 0; y < H; y++) {
            int wz = zStart - y * stepM;
            int row = y * W;
            if (wz < a.minZ || wz > a.maxZ) {
                fillRow(row, 0x1A1E24);
                continue;
            }
            boolean gz = ((wz >> 16) & 7) == 0;
            int wx = xStart;
            for (int x = 0; x < W; x++, wx += stepM) {
                if (wx < a.minX || wx > a.maxX) {
                    f[row + x] = 0x1A1E24;
                    continue;
                }
                int s = a.surfAt(wx, wz);
                int c = s == 0 ? 0x3A3F48 : s == 1 ? 0x7A664C : s == 2 ? 0xC6D0DC : 0x86BCE0;
                if (gz || ((wx >> 16) & 7) == 0) c = darken(c);
                f[row + x] = c;
            }
        }

        int bx0 = wx2s(a.minX, cx, shkX), bx1 = wx2s(a.maxX, cx, shkX);
        int by0 = wz2s(a.maxZ, cz, shkY), by1 = wz2s(a.minZ, cz, shkY);
        drawRect(bx0, by0, bx1 - bx0, by1 - by0, 0xE85038);
        drawRect(bx0 - 1, by0 - 1, bx1 - bx0 + 2, by1 - by0 + 2, 0xF0F0E8);

        for (int i = 0; i < sim.skCount; i++) {
            fillRect(wx2s(sim.skX[i], cx, shkX), wz2s(sim.skZ[i], cz, shkY), 2, 2, sim.skCol[i]);
        }

        for (int i = 0; i < a.nObs; i++) {
            int x0 = wx2s(a.ox0[i], cx, shkX), x1 = wx2s(a.ox1[i], cx, shkX);
            int y0 = wz2s(a.oz1[i], cz, shkY), y1 = wz2s(a.oz0[i], cz, shkY);
            if (x1 < 0 || x0 >= W || y1 < 0 || y0 >= H) continue;
            fillRect(x0, y0, x1 - x0, y1 - y0, a.oCol[i]);
            drawRect(x0, y0, x1 - x0, y1 - y0, 0xF0E8D8);
        }

        for (int i = 0; i < a.nDyn; i++) {
            int sx = wx2s(a.dx[i], cx, shkX), sy = wz2s(a.dz[i], cz, shkY);
            if (sx < -10 || sx > W + 10 || sy < -10 || sy > H + 10) continue;
            if (a.dKind[i] == 0) {
                fillRect(sx - 2, sy - 2, 5, 5, a.dCol[i]);
                fillRect(sx - 1, sy - 1, 3, 3, 0xFFF0D0);
            } else {
                drawCarTop(a.dx[i], a.dz[i], a.dhd[i], 0, a.dCol[i], cx, cz, shkX, shkY, false);
            }
        }

        int bodyCol = sim.drive == CarSim.FWD ? 0xF0C024 : sim.drive == CarSim.RWD ? 0xD83828 : 0xF08820;
        drawCarTop(sim.x, sim.z, sim.hd, sim.steer, bodyCol, cx, cz, shkX, shkY, sim.handbrake);

        for (int i = 0; i < CarSim.MAX_SPARK; i++) {
            if (sim.spLife[i] > 0) {
                fillRect(wx2s(sim.spX[i], cx, shkX), wz2s(sim.spZ[i], cz, shkY), 2, 2,
                    (sim.spLife[i] & 1) == 0 ? 0xFFE848 : 0xFF7020);
            }
        }

        if (showVectors) {
            int pcx = wx2s(sim.x, cx, shkX), pcy = wz2s(sim.z, cz, shkY);
            line(pcx, pcy, wx2s(sim.x + (sim.vx >> 1), cx, shkX), wz2s(sim.z + (sim.vz >> 1), cz, shkY), 0x48F068);
            int sh = Mth.sin(sim.hd), ch = Mth.cos(sim.hd);
            line(pcx, pcy, wx2s(sim.x + Mth.mul(sim.v, ch), cx, shkX),
                wz2s(sim.z - Mth.mul(sim.v, sh), cz, shkY), 0xFF9828);
            if (sim.hitTimer > 0) {
                int hx = wx2s(sim.hitX, cx, shkX), hz = wz2s(sim.hitZ, cz, shkY);
                fillRect(hx - 2, hz - 2, 5, 5, 0xFF2820);
                line(hx, hz, wx2s(sim.hitX + sim.hitNx * 3, cx, shkX), wz2s(sim.hitZ + sim.hitNz * 3, cz, shkY), 0xFF4030);
            }
        }
    }

    private void drawCarTop(int x, int z, int hd, int steer, int bodyCol, int cx, int cz, int shkX, int shkY, boolean brk) {
        int sh = Mth.sin(hd), ch = Mth.cos(hd);
        int fx = ((CarSim.HL >> 4) * (sh >> 4)) >> 8, fz = ((CarSim.HL >> 4) * (ch >> 4)) >> 8;
        int rx = ((CarSim.HW >> 4) * (ch >> 4)) >> 8, rz = -(((CarSim.HW >> 4) * (sh >> 4)) >> 8);
        qx[0] = wx2s(x + fx + rx, cx, shkX); qy[0] = wz2s(z + fz + rz, cz, shkY);
        qx[1] = wx2s(x + fx - rx, cx, shkX); qy[1] = wz2s(z + fz - rz, cz, shkY);
        qx[2] = wx2s(x - fx - rx, cx, shkX); qy[2] = wz2s(z - fz - rz, cz, shkY);
        qx[3] = wx2s(x - fx + rx, cx, shkX); qy[3] = wz2s(z - fz + rz, cz, shkY);
        fillConvex(4, bodyCol);
        for (int k = 0; k < 4; k++) {
            int n = (k + 1) & 3;
            line(qx[k], qy[k], qx[n], qy[n], 0x181820);
        }
        int wfx = fx >> 2, wfz = fz >> 2, wrx = (rx * 3) >> 2, wrz = (rz * 3) >> 2;
        qx[0] = wx2s(x + wfx + wrx, cx, shkX); qy[0] = wz2s(z + wfz + wrz, cz, shkY);
        qx[1] = wx2s(x + wfx - wrx, cx, shkX); qy[1] = wz2s(z + wfz - wrz, cz, shkY);
        qx[2] = wx2s(x - (fx >> 1) - wrx, cx, shkX); qy[2] = wz2s(z - (fz >> 1) - wrz, cz, shkY);
        qx[3] = wx2s(x - (fx >> 1) + wrx, cx, shkX); qy[3] = wz2s(z - (fz >> 1) + wrz, cz, shkY);
        fillConvex(4, 0x26384C);
        fillRect(wx2s(x + fx - (rx >> 1), cx, shkX), wz2s(z + fz - (rz >> 1), cz, shkY), 2, 2, 0xFFFFB0);
        fillRect(wx2s(x + fx + (rx >> 1), cx, shkX), wz2s(z + fz + (rz >> 1), cz, shkY), 2, 2, 0xFFFFB0);
        if (brk) {
            fillRect(wx2s(x - fx - (rx >> 1), cx, shkX), wz2s(z - fz - (rz >> 1), cz, shkY), 2, 2, 0xFF2020);
            fillRect(wx2s(x - fx + (rx >> 1), cx, shkX), wz2s(z - fz + (rz >> 1), cz, shkY), 2, 2, 0xFF2020);
        }
        if (steer != 0) {
            int wHd = hd + (steer * 10430);
            int wsh = Mth.sin(wHd) >> 1, wch = Mth.cos(wHd) >> 1;
            int ax = wx2s(x + (fx * 3 >> 2), cx, shkX), ay = wz2s(z + (fz * 3 >> 2), cz, shkY);
            line(ax, ay, wx2s(x + (fx * 3 >> 2) + wsh * 3, cx, shkX), wz2s(z + (fz * 3 >> 2) + wch * 3, cz, shkY), 0xFFFFFF);
        }
    }

    private int wx2s(int wx, int cx, int shk) {
        return (W >> 1) + shk + (((wx - cx) * 3) >> 16);
    }

    private int wz2s(int wz, int cz, int shk) {
        return (H >> 1) + shk - (((wz - cz) * 3) >> 16);
    }

    // ==================== Быстрые примитивы растеризации ====================

    /** Перспективно-точная заливка выпуклого многоугольника с попиксельным 16-битным Z-буфером (1/z). */
    private void fillConvexZ(int n, int col, boolean writeZ) {
        int minY = qy[0], maxY = qy[0];
        for (int i = 1; i < n; i++) {
            if (qy[i] < minY) minY = qy[i];
            if (qy[i] > maxY) maxY = qy[i];
        }
        if (minY < 0) minY = 0;
        if (maxY >= H) maxY = H - 1;
        if (minY > maxY) return;
        int[] lf = left, rt = right, lfz = leftZ, rtz = rightZ;
        for (int y = minY; y <= maxY; y++) {
            lf[y] = W + 4096;
            rt[y] = -4096;
        }
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int x0 = qx[j], y0 = qy[j], z0 = qz[j];
            int x1 = qx[i], y1 = qy[i], z1 = qz[i];
            if (y0 == y1) continue;
            if (y0 > y1) {
                int t = x0; x0 = x1; x1 = t;
                t = y0; y0 = y1; y1 = t;
                t = z0; z0 = z1; z1 = t;
            }
            int sy0 = y0 < minY ? minY : y0;
            int sy1 = y1 > maxY ? maxY : y1;
            int dy = y1 - y0;
            int stepX = ((x1 - x0) << 12) / dy;
            int stepZ = ((z1 - z0) << 12) / dy;
            int off = sy0 - y0;
            int curX = (x0 << 12) + off * stepX;
            int curZ = (z0 << 12) + off * stepZ;
            for (int y = sy0; y <= sy1; y++) {
                int xi = curX >> 12;
                if (xi < lf[y] || (xi == lf[y] && curZ > lfz[y])) {
                    lf[y] = xi;
                    lfz[y] = curZ;
                }
                if (xi > rt[y] || (xi == rt[y] && curZ > rtz[y])) {
                    rt[y] = xi;
                    rtz[y] = curZ;
                }
                curX += stepX;
                curZ += stepZ;
            }
        }
        int[] f = fb;
        int[] zb = zbuf;
        int zb0 = zBase;
        boolean stats = profOn;
        for (int y = minY; y <= maxY; y++) {
            int xL = lf[y], xR = rt[y];
            if (xL > xR || xR < 0 || xL >= W) continue;
            int zL = lfz[y], zR = rtz[y];
            int span = xR - xL;
            int dz = span > 0 ? (zR - zL) / span : 0;
            int a = xL, z = zb0 + zL;
            if (a < 0) {
                z += (-a) * dz;
                a = 0;
            }
            int b = xR >= W ? W - 1 : xR;
            int p = y * W + a, e = y * W + b;
            if (!stats) {
                if (writeZ) {
                    if (dz == 0) {
                        while (p <= e) {
                            if (z >= zb[p]) {
                                zb[p] = z;
                                f[p] = col;
                            }
                            p++;
                        }
                    } else {
                        while (p <= e) {
                            if (z >= zb[p]) {
                                zb[p] = z;
                                f[p] = col;
                            }
                            z += dz;
                            p++;
                        }
                    }
                } else {
                    while (p <= e) {
                        if (z >= zb[p]) {
                            f[p] = col;
                        }
                        z += dz;
                        p++;
                    }
                }
            } else {
                lastPixTest += (b - a + 1);
                if (writeZ) {
                    while (p <= e) {
                        if (z >= zb[p]) {
                            zb[p] = z;
                            f[p] = col;
                            lastPixDraw++;
                        }
                        z += dz;
                        p++;
                    }
                } else {
                    while (p <= e) {
                        if (z >= zb[p]) {
                            f[p] = col;
                            lastPixDraw++;
                        }
                        z += dz;
                        p++;
                    }
                }
            }
        }
    }

    private void nextZEpoch() {
        zBase += Z_STEP;
        if (zBase < 0 || zBase > 0x60000000) {
            for (int y = 0; y < H; y++) {
                System.arraycopy(ZERO_Z, 0, zbuf, y * W, W);
            }
            zBase = Z_STEP;
        }
    }

    private void fillConvex(int n, int col) {
        int minY = qy[0], maxY = qy[0];
        for (int i = 1; i < n; i++) {
            if (qy[i] < minY) minY = qy[i];
            if (qy[i] > maxY) maxY = qy[i];
        }
        if (minY < 0) minY = 0;
        if (maxY >= H) maxY = H - 1;
        if (minY > maxY) return;
        int[] lf = left, rt = right;
        for (int y = minY; y <= maxY; y++) {
            lf[y] = W;
            rt[y] = -1;
        }
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int x0 = qx[j], y0 = qy[j], x1 = qx[i], y1 = qy[i];
            if (y0 == y1) continue;
            if (y0 > y1) {
                int t = x0; x0 = x1; x1 = t;
                t = y0; y0 = y1; y1 = t;
            }
            int sy0 = y0 < minY ? minY : y0;
            int sy1 = y1 > maxY ? maxY : y1;
            int step = ((x1 - x0) << 12) / (y1 - y0);
            int curX = (x0 << 12) + (sy0 - y0) * step;
            for (int y = sy0; y <= sy1; y++) {
                int xi = curX >> 12;
                if (xi < lf[y]) lf[y] = xi;
                if (xi > rt[y]) rt[y] = xi;
                curX += step;
            }
        }
        int[] f = fb;
        for (int y = minY; y <= maxY; y++) {
            int a = lf[y] < 0 ? 0 : lf[y];
            int b = rt[y] >= W ? W - 1 : rt[y];
            int p = y * W + a, e = y * W + b;
            // Развёртка x4 для быстрой заливки на ARM9 KVM
            int e4 = e - 3;
            while (p <= e4) {
                f[p] = col; f[p + 1] = col; f[p + 2] = col; f[p + 3] = col;
                p += 4;
            }
            while (p <= e) f[p++] = col;
        }
    }

    private void fillRow(int row, int c) {
        int[] f = fb;
        f[row] = c; f[row + 1] = c; f[row + 2] = c; f[row + 3] = c;
        System.arraycopy(f, row, f, row + 4, 4);
        System.arraycopy(f, row, f, row + 8, 8);
        System.arraycopy(f, row, f, row + 16, 16);
        System.arraycopy(f, row, f, row + 32, 32);
        System.arraycopy(f, row, f, row + 64, 64);
    }

    private void fillRect(int x, int y, int w, int h, int c) {
        int x0 = x < 0 ? 0 : x, y0 = y < 0 ? 0 : y;
        int x1 = x + w > W ? W : x + w, y1 = y + h > H ? H : y + h;
        int[] f = fb;
        for (int yy = y0; yy < y1; yy++) {
            int p = yy * W + x0, e = yy * W + x1;
            while (p < e) f[p++] = c;
        }
    }

    private void drawRect(int x, int y, int w, int h, int c) {
        line(x, y, x + w, y, c);
        line(x + w, y, x + w, y + h, c);
        line(x + w, y + h, x, y + h, c);
        line(x, y + h, x, y, c);
    }

    private void line(int x0, int y0, int x1, int y1, int c) {
        int dx = Mth.abs(x1 - x0), dy = -Mth.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        int[] f = fb;
        for (int k = 0; k < 280; k++) {
            if (x0 >= 0 && y0 >= 0 && x0 < W && y0 < H) f[y0 * W + x0] = c;
            if (x0 == x1 && y0 == y1) return;
            int e2 = err << 1;
            if (e2 >= dy) { err += dy; x0 += sx; }
            if (e2 <= dx) { err += dx; y0 += sy; }
        }
    }

    private static int darken(int c) {
        return (((c >> 16) & 0xFF) * 205 >> 8) << 16 | (((c >> 8) & 0xFF) * 205 >> 8) << 8 | ((c & 0xFF) * 205 >> 8);
    }

    private static int brighten(int c) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + 34);
        int g = Math.min(255, ((c >> 8) & 0xFF) + 34);
        int b = Math.min(255, (c & 0xFF) + 34);
        return (r << 16) | (g << 8) | b;
    }

    public int crc() {
        int h = 0x811C9DC5;
        int[] f = fb;
        for (int i = 0; i < f.length; i += 7) {
            h = (h ^ f[i]) * 16777619;
        }
        return h;
    }

    // ==================== Хелперы поэтапного профилировщика (Profile.java) ====================

    void profSetupCam(CarSim sim) {
        hor = 42;
        csh = Mth.sin(camHd);
        cch = Mth.cos(camHd);
        int wantEx = sim.x - Mth.mul(csh, 72 * ONE / 10);
        int wantEz = sim.z - Mth.mul(cch, 72 * ONE / 10);
        clampCamera3D(sim.arena, sim.x, sim.z, wantEx, wantEz);
        ey = 285 * ONE / 100;
    }

    void profSky() {
        for (int y = 0; y < hor; y++) {
            int t = (y << 8) / hor;
            int r = (0x18 * (256 - t) + 0x84 * t) >> 8;
            int g = (0x36 * (256 - t) + 0xA4 * t) >> 8;
            int b = (0x6E * (256 - t) + 0xC4 * t) >> 8;
            fillRow(y * W, (r << 16) | (g << 8) | b);
        }
    }

    void profGround(Arena a) {
        renderGround3D(a);
    }

    void profZClear() {
        nextZEpoch();
    }

    void profPerim(Arena a) {
        drawPerimeter3D(a);
    }

    void profWorldObjects(Arena a) {
        for (int i = 0; i < a.nObs; i++) {
            int mx = (a.ox0[i] + a.ox1[i]) >> 1;
            int mz = (a.oz0[i] + a.oz1[i]) >> 1;
            int fz = Mth.mul(mx - ex, csh) + Mth.mul(mz - ez, cch);
            if (fz < -16 * ONE || fz > 105 * ONE) continue;
            drawBlock3D(a.ox0[i], a.oz0[i], a.ox1[i], a.oz1[i], (a.oH[i] * ONE) / 10, a.oCol[i]);
        }
        for (int i = 0; i < a.nDyn; i++) {
            int fz = Mth.mul(a.dx[i] - ex, csh) + Mth.mul(a.dz[i] - ez, cch);
            if (fz < -2 * ONE || fz > 95 * ONE) continue;
            if (a.dKind[i] == 0) drawCone3D(a.dx[i], a.dz[i], a.dCol[i]);
            else drawCar3D(a.dx[i], a.dz[i], a.dhd[i], 0, 0, 0, a.dCol[i], false);
        }
    }

    void profPlayerCar(CarSim sim) {
        drawCar3D(sim.x, sim.z, sim.hd, sim.steer, sim.pitch, sim.roll, 0xF08820, sim.handbrake);
    }

    void profFillBench(boolean useZ, int reps) {
        qx[0] = 24; qy[0] = 30; qz[0] = 1800;
        qx[1] = 104; qy[1] = 36; qz[1] = 2400;
        qx[2] = 98; qy[2] = 96; qz[2] = 2600;
        qx[3] = 28; qy[3] = 90; qz[3] = 1900;
        if (useZ) {
            for (int i = 0; i < reps; i++) {
                fillConvexZ(4, 0x8090A0, true);
            }
        } else {
            for (int i = 0; i < reps; i++) {
                fillConvex(4, 0x8090A0);
            }
        }
    }

    /** Бенчмарк early-Z отброса: полигон рисуется ЗА уже записанным более близким полигоном. */
    void profFillBenchReject(int reps) {
        nextZEpoch();
        qx[0] = 20; qy[0] = 26; qz[0] = 5000;
        qx[1] = 108; qy[1] = 26; qz[1] = 5000;
        qx[2] = 108; qy[2] = 100; qz[2] = 5000;
        qx[3] = 20; qy[3] = 100; qz[3] = 5000;
        fillConvexZ(4, 0x405060, true);
        qx[0] = 24; qy[0] = 30; qz[0] = 1800;
        qx[1] = 104; qy[1] = 36; qz[1] = 2400;
        qx[2] = 98; qy[2] = 96; qz[2] = 2600;
        qx[3] = 28; qy[3] = 90; qz[3] = 1900;
        for (int i = 0; i < reps; i++) {
            fillConvexZ(4, 0x8090A0, true);
        }
    }

    /**
     * Самопроверка Z-буфера (int[] + эпоха кадра):
     *   1) дальний -> ближний: в центре цвет ближнего;
     *   2) ближний -> дальний: дальний НЕ затирает ближний;
     *   3) переполнение эпохи за 8 кадров: после автосброса новый дальний полигон рисуется чисто.
     */
    boolean selfCheckZBuf() {
        // Тест 1: дальний -> ближний
        nextZEpoch();
        fillRect(0, 0, W, H, 0x000000);
        setTestQuad(20, 20, 60, 60, 1000);
        fillConvexZ(4, 0x112233, true);
        setTestQuad(30, 30, 50, 50, 4000);
        fillConvexZ(4, 0xEE4411, true);
        if (fb[40 * W + 40] != 0xEE4411 || fb[22 * W + 22] != 0x112233) {
            return false;
        }
        // Тест 2: ближний -> дальний (обратный порядок)
        nextZEpoch();
        fillRect(0, 0, W, H, 0x000000);
        setTestQuad(30, 30, 50, 50, 4000);
        fillConvexZ(4, 0x22DD44, true);
        setTestQuad(20, 20, 60, 60, 1000);
        fillConvexZ(4, 0x990000, true);
        if (fb[40 * W + 40] != 0x22DD44 || fb[22 * W + 22] != 0x990000) {
            return false;
        }
        // Тест 3: 8 смен эпох (гарантированно проходит через сброс zBase > 0x60000000)
        for (int e = 0; e < 8; e++) {
            nextZEpoch();
            setTestQuad(30, 30, 50, 50, 5000);
            fillConvexZ(4, 0x101010, true);
        }
        nextZEpoch();
        fillRect(0, 0, W, H, 0x000000);
        setTestQuad(30, 30, 50, 50, 500);
        fillConvexZ(4, 0x33AAFF, true);
        return fb[40 * W + 40] == 0x33AAFF;
    }

    private void setTestQuad(int x0, int y0, int x1, int y1, int iz) {
        qx[0] = x0; qy[0] = y0; qz[0] = iz;
        qx[1] = x1; qy[1] = y0; qz[1] = iz;
        qx[2] = x1; qy[2] = y1; qz[2] = iz;
        qx[3] = x0; qy[3] = y1; qz[3] = iz;
    }

    /**
     * Самопроверка near-plane clipping (чистый 32-битный int без long):
     * 60-метровая стена справа (x=+4 м, z=-30..+30 м), уходящая на 30 м ЗА камеру!
     * Проверяет, что видимая часть справа рисуется, а левая часть экрана чиста (нет взрыва полигона).
     */
    boolean selfCheckNearClip() {
        hor = 42;
        ex = 0; ey = 2 * ONE; ez = 0;
        csh = 0; cch = ONE; // камера смотрит вдоль +Z
        fillRect(0, 0, W, H, 0x000000);
        nextZEpoch();
        int wx = 4 * ONE;
        int z0 = -30 * ONE, z1 = 30 * ONE;
        int y0 = 0, y1 = 4 * ONE;
        drawQuadClipped(wx, y0, z0, wx, y0, z1, wx, y1, z1, wx, y1, z0, 0xCC2222);
        // Справа от центра стена должна быть видна
        boolean rightOk = fb[42 * W + 100] == 0xCC2222;
        // Слева от центра (x = 4..40) НЕ должно быть ни одного «взорванного» пикселя стены!
        for (int x = 4; x <= 40; x += 4) {
            if (fb[42 * W + x] != 0x000000) return false;
        }
        return rightOk;
    }
}
