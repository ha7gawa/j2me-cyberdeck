package games.orbit;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

import games.Crc;

/**
 * 3D-рендер кокпита в стиле Elite (128x160, 0 float, 0 new в paint()):
 * - параллаксное звёздное поле;
 * - 3D-планета с терминатором и 3D-кольцами (задняя/передняя дуги);
 * - плоское освещение + backface culling + сортировка художника для станций, пиратов, астероидов;
 * - лазерные лучи, прицел, маркеры целей, компас-радар Elite и приборная панель.
 */
final class View3D {
    static final int W = 128;
    static final int H = 160;
    static final int VH = 116; // высота окна космоса
    static final int CX = 64;
    static final int CY = 58;
    static final int FOV = 92;
    static final int NEAR = 3 * Fx.ONE;

    private static final int STAR_N = 48;
    private static final int RING_N = 16;
    private static final int MAX_VERTS = 24;
    private static final int MAX_TRIS = 128;

    // Небесная сфера звёзд (единичные вектора 16.16)
    private final int[] starX = new int[STAR_N];
    private final int[] starY = new int[STAR_N];
    private final int[] starZ = new int[STAR_N];
    private final int[] starCol = new int[STAR_N];

    // Базис камеры (16.16): R (вправо), U (вверх), F (вперёд)
    private int rx, ry, rz;
    private int ux, uy, uz;
    private int fx, fy, fz;
    // Вектор НА солнце в координатах камеры (единичный 16.16)
    private int sunCx, sunCy, sunCz;

    // Буферы проекции текущей модели (0 new!)
    private final int[] vtx = new int[MAX_VERTS];
    private final int[] vty = new int[MAX_VERTS];
    private final int[] vtz = new int[MAX_VERTS];
    private final int[] vsx = new int[MAX_VERTS];
    private final int[] vsy = new int[MAX_VERTS];

    // Общий список видимых треугольников кадра (для сортировки художника и самопроверки)
    final short[] triX0 = new short[MAX_TRIS];
    final short[] triY0 = new short[MAX_TRIS];
    final short[] triX1 = new short[MAX_TRIS];
    final short[] triY1 = new short[MAX_TRIS];
    final short[] triX2 = new short[MAX_TRIS];
    final short[] triY2 = new short[MAX_TRIS];
    final int[] triZ = new int[MAX_TRIS];
    final int[] triCol = new int[MAX_TRIS];
    final int[] triWire = new int[MAX_TRIS];
    final int[] triOrd = new int[MAX_TRIS];
    int triCnt;
    int culledCnt;

    // Проекция колец планеты (16 точек)
    private final int[] ringSx = new int[RING_N];
    private final int[] ringSy = new int[RING_N];
    private final int[] ringCz = new int[RING_N];
    private boolean planetVis;
    private int planetSx, planetSy, planetR, planetCz;

    // Буфер текста без аллокаций
    private final char[] cbuf = new char[48];
    private Font smallFont;

    View3D() {
        int s = 0x13579BDF;
        for (int i = 0; i < STAR_N; i++) {
            s = (s * 1103515245 + 12345) & 0x7FFFFFFF;
            int a = (s >> 16) & Fx.ANG_MASK;
            s = (s * 1103515245 + 12345) & 0x7FFFFFFF;
            int b = (((s >> 16) % 360) - 180); // широта
            int cb = Fx.cos(b);
            starX[i] = Fx.mul(cb, Fx.cos(a));
            starY[i] = Fx.mul(cb, Fx.sin(a));
            starZ[i] = Fx.sin(b);
            int lv = i % 3;
            starCol[i] = lv == 0 ? 0xFFFFFF : (lv == 1 ? 0x98C0FF : 0x606878);
        }
    }

    /** Построить 3D-камеру и спроецировать все 3D-модели сцены (можно вызывать без Graphics в SelfCheck!). */
    void buildScene(World w) {
        buildCamera(w.yaw, w.pitch, w.roll);
        triCnt = 0;
        culledCnt = 0;

        // 1. Планета и её кольца
        projectPlanet(w);

        // 2. Орбитальные станции (4 шт.)
        for (int i = 0; i < World.ST_N; i++) {
            int dx = w.stX[i] - w.px;
            int dy = w.stY[i] - w.py;
            int dz = -w.pz;
            if (Fx.abs(dx) < 380 * Fx.ONE && Fx.abs(dy) < 380 * Fx.ONE) {
                Mesh m = World.ST_CORIOLIS[i] ? Mesh.CORIOLIS : Mesh.OUTPOST;
                projectMesh(m, dx, dy, dz, 11, w.stSpin[i], (i & 1) == 0 ? 70 : -60, World.ST_COL[i], true);
            }
        }

        // 3. Пираты
        for (int i = 0; i < World.PIR_N; i++) {
            if (!w.pirAlive[i]) {
                continue;
            }
            int dx = w.pirX[i] - w.px;
            int dy = w.pirY[i] - w.py;
            int dz = w.pirZ[i] - w.pz;
            if (Fx.abs(dx) < 220 * Fx.ONE && Fx.abs(dy) < 220 * Fx.ONE) {
                projectPirate(Mesh.PIRATE, dx, dy, dz, 6, w.pirYaw[i]);
            }
        }

        // 4. Астероиды (только ближайшие)
        for (int i = 0; i < World.AST_N; i++) {
            if (!w.astAlive[i]) {
                continue;
            }
            int dx = w.astX[i] - w.px;
            int dy = w.astY[i] - w.py;
            int dz = w.astZ[i] - w.pz;
            if (Fx.abs(dx) < 160 * Fx.ONE && Fx.abs(dy) < 160 * Fx.ONE) {
                projectMesh(Mesh.ASTEROID, dx, dy, dz, 6, w.astSpin[i], w.astSpin[i] >> 1, 0, false);
            }
        }

        // 5. Трофейные контейнеры
        for (int i = 0; i < World.CRATE_N; i++) {
            if (!w.crateAlive[i]) {
                continue;
            }
            int dx = w.crateX[i] - w.px;
            int dy = w.crateY[i] - w.py;
            int dz = w.crateZ[i] - w.pz;
            if (Fx.abs(dx) < 120 * Fx.ONE && Fx.abs(dy) < 120 * Fx.ONE) {
                projectMesh(Mesh.CRATE, dx, dy, dz, 3, (w.tick * 6) & Fx.ANG_MASK, (w.tick * 4) & Fx.ANG_MASK, 0, false);
            }
        }

        // 6. Сортировка художника (от дальних к ближним: triZ по убыванию)
        for (int i = 0; i < triCnt; i++) {
            triOrd[i] = i;
        }
        for (int i = 1; i < triCnt; i++) {
            int key = triOrd[i];
            int kz = triZ[key];
            int j = i - 1;
            while (j >= 0 && triZ[triOrd[j]] < kz) {
                triOrd[j + 1] = triOrd[j];
                j--;
            }
            triOrd[j + 1] = key;
        }
    }

    private void buildCamera(int yaw, int pitch, int roll) {
        int cy = Fx.cos(yaw);
        int sy = Fx.sin(yaw);
        int cp = Fx.cos(pitch);
        int sp = Fx.sin(pitch);

        // Вперёд
        fx = Fx.mul(cp, cy);
        fy = Fx.mul(cp, sy);
        fz = sp;

        // Базовые вправо и вверх (см. соглашение: влево = +yaw)
        int r0x = sy;
        int r0y = -cy;
        int r0z = 0;

        int u0x = -Fx.mul(sp, cy);
        int u0y = -Fx.mul(sp, sy);
        int u0z = cp;

        int cr = Fx.cos(roll);
        int sr = Fx.sin(roll);
        rx = Fx.mul(r0x, cr) + Fx.mul(u0x, sr);
        ry = Fx.mul(r0y, cr) + Fx.mul(u0y, sr);
        rz = Fx.mul(r0z, cr) + Fx.mul(u0z, sr);

        ux = Fx.mul(u0x, cr) - Fx.mul(r0x, sr);
        uy = Fx.mul(u0y, cr) - Fx.mul(r0y, sr);
        uz = Fx.mul(u0z, cr) - Fx.mul(r0z, sr);

        // Направление на Солнце в мировых координатах (единичное: ~0.71, 0.50, 0.50)
        int swx = 46341;
        int swy = 32768;
        int swz = 32768;
        sunCx = Fx.mul(swx, rx) + Fx.mul(swy, ry) + Fx.mul(swz, rz);
        sunCy = Fx.mul(swx, ux) + Fx.mul(swy, uy) + Fx.mul(swz, uz);
        sunCz = Fx.mul(swx, fx) + Fx.mul(swy, fy) + Fx.mul(swz, fz);
    }

    private void projectPlanet(World w) {
        int dx = -w.px;
        int dy = -w.py;
        int dz = -w.pz;
        int cx = Fx.mul(dx, rx) + Fx.mul(dy, ry) + Fx.mul(dz, rz);
        int cy = Fx.mul(dx, ux) + Fx.mul(dy, uy) + Fx.mul(dz, uz);
        int cz = Fx.mul(dx, fx) + Fx.mul(dy, fy) + Fx.mul(dz, fz);
        planetCz = cz;
        if (cz > 12 * Fx.ONE) {
            planetVis = true;
            planetSx = CX + (int) (((long) cx * FOV) / cz);
            planetSy = CY - (int) (((long) cy * FOV) / cz);
            planetR = (int) (((long) World.R_PLANET_FX * FOV) / cz);
            if (planetR > 160) {
                planetR = 160;
            }
            // Кольцо планеты (радиус 74 км, наклон 22 град)
            int ringRad = 74;
            for (int i = 0; i < RING_N; i++) {
                int a = (i * Fx.ANG_N) / RING_N;
                int lx = ringRad * Fx.cos(a);
                int ly = ringRad * Fx.sin(a);
                int lz = (lx * 3) >> 3; // наклон кольца
                int rdx = lx - w.px;
                int rdy = ly - w.py;
                int rdz = lz - w.pz;
                int rcx = Fx.mul(rdx, rx) + Fx.mul(rdy, ry) + Fx.mul(rdz, rz);
                int rcy = Fx.mul(rdx, ux) + Fx.mul(rdy, uy) + Fx.mul(rdz, uz);
                int rcz = Fx.mul(rdx, fx) + Fx.mul(rdy, fy) + Fx.mul(rdz, fz);
                ringCz[i] = rcz;
                if (rcz > NEAR) {
                    ringSx[i] = CX + (int) (((long) rcx * FOV) / rcz);
                    ringSy[i] = CY - (int) (((long) rcy * FOV) / rcz);
                } else {
                    ringSx[i] = -9999;
                }
            }
        } else {
            planetVis = false;
        }
    }

    /** Проекция вращающейся 3D-модели (станция, астероид, контейнер). */
    private void projectMesh(Mesh m, int wx, int wy, int wz, int scaleKm, int spinA, int tiltB,
            int tintCol, boolean useTint) {
        // Быстрый тест отсечения центра за камерой
        int ccx = Fx.mul(wx, rx) + Fx.mul(wy, ry) + Fx.mul(wz, rz);
        int ccy = Fx.mul(wx, ux) + Fx.mul(wy, uy) + Fx.mul(wz, uz);
        int ccz = Fx.mul(wx, fx) + Fx.mul(wy, fy) + Fx.mul(wz, fz);
        if (ccz < NEAR || Fx.abs(ccx) > ccz + (scaleKm << 17) || Fx.abs(ccy) > ccz + (scaleKm << 17)) {
            return;
        }

        int ca = Fx.cos(spinA);
        int sa = Fx.sin(spinA);
        int cb = Fx.cos(tiltB);
        int sb = Fx.sin(tiltB);

        int vn = m.vx.length;
        for (int i = 0; i < vn; i++) {
            // Локальное вращение: вокруг Z (spinA), затем вокруг X (tiltB)
            int x0 = (m.vx[i] * scaleKm) << 8; // 16.16 (т.к. vx в -256..256)
            int y0 = (m.vy[i] * scaleKm) << 8;
            int z0 = (m.vz[i] * scaleKm) << 8;

            int x1 = Fx.mul(x0, ca) - Fx.mul(y0, sa);
            int y1 = Fx.mul(x0, sa) + Fx.mul(y0, ca);
            int z1 = z0;

            int lx = x1;
            int ly = Fx.mul(y1, cb) - Fx.mul(z1, sb);
            int lz = Fx.mul(y1, sb) + Fx.mul(z1, cb);

            int dx = wx + lx;
            int dy = wy + ly;
            int dz = wz + lz;
            int tcx = Fx.mul(dx, rx) + Fx.mul(dy, ry) + Fx.mul(dz, rz);
            int tcy = Fx.mul(dx, ux) + Fx.mul(dy, uy) + Fx.mul(dz, uz);
            int tcz = Fx.mul(dx, fx) + Fx.mul(dy, fy) + Fx.mul(dz, fz);
            vtx[i] = tcx;
            vty[i] = tcy;
            vtz[i] = tcz;
            if (tcz > NEAR) {
                vsx[i] = CX + (int) (((long) tcx * FOV) / tcz);
                vsy[i] = CY - (int) (((long) tcy * FOV) / tcz);
            }
        }
        emitFaces(m, tintCol, useTint);
    }

    /** Проекция пирата: локальный +Z ориентирован по pirYaw. */
    private void projectPirate(Mesh m, int wx, int wy, int wz, int scaleKm, int pYaw) {
        int ccx = Fx.mul(wx, rx) + Fx.mul(wy, ry) + Fx.mul(wz, rz);
        int ccy = Fx.mul(wx, ux) + Fx.mul(wy, uy) + Fx.mul(wz, uz);
        int ccz = Fx.mul(wx, fx) + Fx.mul(wy, fy) + Fx.mul(wz, fz);
        if (ccz < NEAR || Fx.abs(ccx) > ccz + (scaleKm << 17) || Fx.abs(ccy) > ccz + (scaleKm << 17)) {
            return;
        }
        int cp = Fx.cos(pYaw);
        int sp = Fx.sin(pYaw);
        // Локальная система пирата (правая): X=right=(sp,-cp,0), Y=up=(0,0,1), Z=fwd=(cp,sp,0)
        // Проверка: X x Y = (sp,-cp,0) x (0,0,1) = (-cp,-sp,0) = -Z -> чтобы сохранить правую ориентацию,
        // берём X = (-sp, cp, 0) [лево], Y = (0,0,1), тогда X x Y = (cp, sp, 0) = +Z!
        int vn = m.vx.length;
        for (int i = 0; i < vn; i++) {
            int x0 = (m.vx[i] * scaleKm) << 8;
            int y0 = (m.vy[i] * scaleKm) << 8;
            int z0 = (m.vz[i] * scaleKm) << 8;
            int lx = Fx.mul(z0, cp) - Fx.mul(x0, sp);
            int ly = Fx.mul(z0, sp) + Fx.mul(x0, cp);
            int lz = y0;

            int dx = wx + lx;
            int dy = wy + ly;
            int dz = wz + lz;
            int tcx = Fx.mul(dx, rx) + Fx.mul(dy, ry) + Fx.mul(dz, rz);
            int tcy = Fx.mul(dx, ux) + Fx.mul(dy, uy) + Fx.mul(dz, uz);
            int tcz = Fx.mul(dx, fx) + Fx.mul(dy, fy) + Fx.mul(dz, fz);
            vtx[i] = tcx;
            vty[i] = tcy;
            vtz[i] = tcz;
            if (tcz > NEAR) {
                vsx[i] = CX + (int) (((long) tcx * FOV) / tcz);
                vsy[i] = CY - (int) (((long) tcy * FOV) / tcz);
            }
        }
        emitFaces(m, 0, false);
    }

    private void emitFaces(Mesh m, int tintCol, boolean useTint) {
        int fn = m.fa.length;
        for (int i = 0; i < fn && triCnt < MAX_TRIS; i++) {
            int a = m.fa[i] & 255;
            int b = m.fb[i] & 255;
            int c = m.fc[i] & 255;
            if (vtz[a] <= NEAR || vtz[b] <= NEAR || vtz[c] <= NEAR) {
                continue;
            }
            // Внешняя нормаль в левостороннем базисе камеры: N = (c - a) x (b - a)
            long e1x = (vtx[c] - vtx[a]) >> 8;
            long e1y = (vty[c] - vty[a]) >> 8;
            long e1z = (vtz[c] - vtz[a]) >> 8;
            long e2x = (vtx[b] - vtx[a]) >> 8;
            long e2y = (vty[b] - vty[a]) >> 8;
            long e2z = (vtz[b] - vtz[a]) >> 8;
            long nx = e1y * e2z - e1z * e2y;
            long ny = e1z * e2x - e1x * e2z;
            long nz = e1x * e2y - e1y * e2x;

            // Backface culling: грань видна, если N . v0 < 0 (смотрит на камеру в 0,0,0)
            long viewDot = nx * (vtx[a] >> 8) + ny * (vty[a] >> 8) + nz * (vtz[a] >> 8);
            if (viewDot >= 0) {
                culledCnt++;
                continue;
            }

            // Плоское освещение по направлению на Солнце (35%..100%)
            long nLen = Fx.isqrt(nx * nx + ny * ny + nz * nz);
            int shade = 140;
            if (nLen > 0) {
                long ldot = (nx * sunCx + ny * sunCy + nz * sunCz) / nLen; // -65536..+65536
                if (ldot < 0) {
                    ldot = 0;
                }
                shade = 92 + (int) ((ldot * 164L) >> Fx.SHIFT);
            }

            int baseCol = m.fcol[i];
            if (useTint && i < 12) {
                // Смешиваем базовый цвет станции с её фирменным оттенком
                int r = (((baseCol >> 16) & 255) + ((tintCol >> 16) & 255)) >> 1;
                int g = (((baseCol >> 8) & 255) + ((tintCol >> 8) & 255)) >> 1;
                int bl = ((baseCol & 255) + (tintCol & 255)) >> 1;
                baseCol = (r << 16) | (g << 8) | bl;
            }

            int k = triCnt++;
            triX0[k] = (short) vsx[a];
            triY0[k] = (short) vsy[a];
            triX1[k] = (short) vsx[b];
            triY1[k] = (short) vsy[b];
            triX2[k] = (short) vsx[c];
            triY2[k] = (short) vsy[c];
            triZ[k] = (vtz[a] + vtz[b] + vtz[c]) / 3;
            triCol[k] = Fx.shadeRgb(baseCol, shade);
            triWire[k] = m.wireframe ? m.wireCol : 0;
        }
    }

    /** Детерминированный отпечаток 3D-проекции для самопроверки. */
    String sceneCrc() {
        int h = 0xFFFFFFFF;
        int[] buf = new int[8];
        for (int i = 0; i < triCnt; i++) {
            int k = triOrd[i];
            buf[0] = triX0[k];
            buf[1] = triY0[k];
            buf[2] = triX1[k];
            buf[3] = triY1[k];
            buf[4] = triX2[k];
            buf[5] = triY2[k];
            buf[6] = triZ[k] >> 8;
            buf[7] = triCol[k];
            h = Crc.ints(h, buf, 0, 8);
        }
        return Crc.text(h, triCnt);
    }

    /** Нарисовать полный кадр 3D-кокпита (0 new!). */
    void paint(Graphics g, World w, boolean titleDemo) {
        if (smallFont == null) {
            smallFont = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        }
        buildScene(w);

        g.setClip(0, 0, W, H);
        // Фон космоса (лёгкая красная вспышка при попадании)
        g.setColor(w.hitFlash > 0 ? 0x380808 : 0x02040C);
        g.fillRect(0, 0, W, VH);

        // Ограничиваем 3D окном космоса
        g.setClip(0, 0, W, VH);
        drawStars(g, w);
        drawPlanetAndRings(g, w);
        drawTriangles(g);
        drawBoltsAndParticles(g, w);

        if (!titleDemo) {
            drawTargetOverlay(g, w);
            drawCrosshairAndLasers(g, w);
            drawTopBar(g, w);
            g.setClip(0, 0, W, H);
            drawDashboard(g, w);
            drawBanner(g, w);
        } else {
            g.setClip(0, 0, W, H);
        }
    }

    private void drawStars(Graphics g, World w) {
        boolean streak = w.burning && w.throttle > 20;
        for (int i = 0; i < STAR_N; i++) {
            int sx = starX[i];
            int sy = starY[i];
            int sz = starZ[i];
            int cz = Fx.mul(sx, fx) + Fx.mul(sy, fy) + Fx.mul(sz, fz);
            if (cz > 14000) {
                int cx = Fx.mul(sx, rx) + Fx.mul(sy, ry) + Fx.mul(sz, rz);
                int cy = Fx.mul(sx, ux) + Fx.mul(sy, uy) + Fx.mul(sz, uz);
                int px = CX + (int) (((long) cx * FOV) / cz);
                int py = CY - (int) (((long) cy * FOV) / cz);
                if (px >= 0 && px < W && py >= 0 && py < VH) {
                    g.setColor(starCol[i]);
                    if (streak) {
                        int tx = px + ((px - CX) >> 4);
                        int ty = py + ((py - CY) >> 4);
                        g.drawLine(px, py, tx, ty);
                    } else {
                        g.fillRect(px, py, 1, 1);
                    }
                }
            }
        }
    }

    private void drawPlanetAndRings(Graphics g, World w) {
        if (!planetVis || planetR < 2) {
            return;
        }
        // Задняя часть кольца (дальше центра планеты)
        drawRingHalf(g, true);

        // Тело планеты: ночная сторона + освещённый серп + атмосфера
        int x0 = planetSx - planetR;
        int y0 = planetSy - planetR;
        int d = planetR * 2;
        g.setColor(0x0D1E42);
        g.fillArc(x0, y0, d, d, 0, 360);

        // Освещённая область смещена к Солнцу
        int litOffX = (sunCx * planetR) >> (Fx.SHIFT + 2);
        int litOffY = -(sunCy * planetR) >> (Fx.SHIFT + 2);
        int lr = (planetR * 7) >> 3;
        if (lr > 1) {
            g.setColor(0x2068B8);
            g.fillArc(planetSx + litOffX - lr, planetSy + litOffY - lr, lr * 2, lr * 2, 0, 360);
        }
        int hr = (planetR * 4) >> 3;
        if (hr > 1) {
            g.setColor(0x48A8E8);
            g.fillArc(planetSx + (litOffX * 3) / 2 - hr, planetSy + (litOffY * 3) / 2 - hr, hr * 2, hr * 2, 0, 360);
        }
        // Пояс облаков и тонкая кромка атмосферы
        g.setColor(0x50C8FF);
        g.drawArc(x0, y0, d, d, 0, 360);

        // Передняя часть кольца (ближе центра планеты)
        drawRingHalf(g, false);
    }

    private void drawRingHalf(Graphics g, boolean back) {
        g.setColor(back ? 0x586C88 : 0xA0B8D8);
        for (int i = 0; i < RING_N; i++) {
            int j = (i + 1) % RING_N;
            if (ringSx[i] == -9999 || ringSx[j] == -9999) {
                continue;
            }
            int mz = (ringCz[i] + ringCz[j]) >> 1;
            if (back ? (mz >= planetCz) : (mz < planetCz)) {
                g.drawLine(ringSx[i], ringSy[i], ringSx[j], ringSy[j]);
            }
        }
    }

    private void drawTriangles(Graphics g) {
        for (int i = 0; i < triCnt; i++) {
            int k = triOrd[i];
            int x0 = triX0[k];
            int y0 = triY0[k];
            int x1 = triX1[k];
            int y1 = triY1[k];
            int x2 = triX2[k];
            int y2 = triY2[k];
            g.setColor(triCol[k]);
            g.fillTriangle(x0, y0, x1, y1, x2, y2);
            int wc = triWire[k];
            if (wc != 0) {
                g.setColor(wc);
                g.drawLine(x0, y0, x1, y1);
                g.drawLine(x1, y1, x2, y2);
                g.drawLine(x2, y2, x0, y0);
            }
        }
    }

    private void drawBoltsAndParticles(Graphics g, World w) {
        for (int i = 0; i < World.BOLT_N; i++) {
            if (!w.boltAlive[i]) {
                continue;
            }
            int dx = w.boltX[i] - w.px;
            int dy = w.boltY[i] - w.py;
            int dz = w.boltZ[i] - w.pz;
            int cz = Fx.mul(dx, fx) + Fx.mul(dy, fy) + Fx.mul(dz, fz);
            if (cz > NEAR) {
                int cx = Fx.mul(dx, rx) + Fx.mul(dy, ry) + Fx.mul(dz, rz);
                int cy = Fx.mul(dx, ux) + Fx.mul(dy, uy) + Fx.mul(dz, uz);
                int sx = CX + (int) (((long) cx * FOV) / cz);
                int sy = CY - (int) (((long) cy * FOV) / cz);
                g.setColor(w.boltPlayer[i] ? 0x60FFFF : 0xFF4030);
                g.fillRect(sx - 1, sy - 1, 3, 3);
            }
        }
        for (int i = 0; i < World.PART_N; i++) {
            if (w.partTtl[i] <= 0) {
                continue;
            }
            int dx = w.partX[i] - w.px;
            int dy = w.partY[i] - w.py;
            int dz = w.partZ[i] - w.pz;
            int cz = Fx.mul(dx, fx) + Fx.mul(dy, fy) + Fx.mul(dz, fz);
            if (cz > NEAR) {
                int cx = Fx.mul(dx, rx) + Fx.mul(dy, ry) + Fx.mul(dz, rz);
                int cy = Fx.mul(dx, ux) + Fx.mul(dy, uy) + Fx.mul(dz, uz);
                int sx = CX + (int) (((long) cx * FOV) / cz);
                int sy = CY - (int) (((long) cy * FOV) / cz);
                g.setColor(w.partCol[i]);
                g.fillRect(sx, sy, 2, 2);
            }
        }
    }

    private void drawTargetOverlay(Graphics g, World w) {
        int tx, ty, tz, col;
        if (w.target < World.ST_N) {
            tx = w.stX[w.target] - w.px;
            ty = w.stY[w.target] - w.py;
            tz = -w.pz;
            col = World.ST_COL[w.target];
        } else {
            int pi = w.target - World.ST_N;
            if (pi < 0 || pi >= World.PIR_N || !w.pirAlive[pi]) {
                return;
            }
            tx = w.pirX[pi] - w.px;
            ty = w.pirY[pi] - w.py;
            tz = w.pirZ[pi] - w.pz;
            col = 0xFF4848;
        }
        int cx = Fx.mul(tx, rx) + Fx.mul(ty, ry) + Fx.mul(tz, rz);
        int cy = Fx.mul(tx, ux) + Fx.mul(ty, uy) + Fx.mul(tz, uz);
        int cz = Fx.mul(tx, fx) + Fx.mul(ty, fy) + Fx.mul(tz, fz);

        g.setColor(col);
        if (cz > NEAR) {
            int sx = CX + (int) (((long) cx * FOV) / cz);
            int sy = CY - (int) (((long) cy * FOV) / cz);
            if (sx >= 6 && sx < W - 6 && sy >= 14 && sy < VH - 6) {
                // Скобки захвата цели [ ]
                int r = 9;
                g.drawLine(sx - r, sy - r, sx - r + 3, sy - r);
                g.drawLine(sx - r, sy - r, sx - r, sy - r + 3);
                g.drawLine(sx + r, sy - r, sx + r - 3, sy - r);
                g.drawLine(sx + r, sy - r, sx + r, sy - r + 3);
                g.drawLine(sx - r, sy + r, sx - r + 3, sy + r);
                g.drawLine(sx - r, sy + r, sx - r, sy + r - 3);
                g.drawLine(sx + r, sy + r, sx + r - 3, sy + r);
                g.drawLine(sx + r, sy + r, sx + r, sy + r - 3);
                return;
            }
        }
        // Цель за экраном — стрелка-указатель на кромке окна
        int ax = cx;
        int ay = -cy;
        int len = Fx.hypot2(ax, ay);
        if (len < 64) {
            ax = Fx.ONE;
            ay = 0;
            len = Fx.ONE;
        }
        int ex = CX + (int) (((long) ax * 56) / len);
        int ey = CY + (int) (((long) ay * 44) / len);
        ex = Fx.clamp(ex, 5, W - 6);
        ey = Fx.clamp(ey, 15, VH - 6);
        g.fillRect(ex - 2, ey - 2, 5, 5);
        g.setColor(0xFFFFFF);
        g.fillRect(ex - 1, ey - 1, 3, 3);
    }

    private void drawCrosshairAndLasers(Graphics g, World w) {
        // Прицел по центру
        g.setColor(0x40FF90);
        g.drawLine(CX - 7, CY, CX - 3, CY);
        g.drawLine(CX + 3, CY, CX + 7, CY);
        g.drawLine(CX, CY - 7, CX, CY - 3);
        g.drawLine(CX, CY + 3, CX, CY + 7);
        g.fillRect(CX, CY, 1, 1);

        // Двойной лазерный луч из нижних пилонов кабины
        if (w.laserVis > 0) {
            g.setColor(w.laserVis >= 3 ? 0xFFFFFF : 0x40FFFF);
            g.drawLine(14, VH - 1, CX - 1, CY);
            g.drawLine(W - 15, VH - 1, CX + 1, CY);
            g.setColor(0x20A8FF);
            g.drawLine(15, VH - 1, CX, CY + 1);
            g.drawLine(W - 16, VH - 1, CX, CY + 1);
        }
    }

    private void drawTopBar(Graphics g, World w) {
        g.setFont(smallFont);
        g.setColor(0x0A1424);
        g.fillRect(0, 0, W, 12);
        g.setColor(0x244868);
        g.drawLine(0, 12, W, 12);

        // Название цели и дистанция
        int len = 0;
        int distKm;
        int tCol;
        if (w.target < World.ST_N) {
            len = Fx.putStr(cbuf, 0, World.ST_NAME[w.target]);
            distKm = w.distToStation(w.target);
            tCol = World.ST_COL[w.target];
        } else {
            int pi = w.target - World.ST_N;
            len = Fx.putStr(cbuf, 0, "Пират");
            distKm = (pi >= 0 && pi < World.PIR_N && w.pirAlive[pi])
                    ? (Fx.hypot2(w.pirX[pi] - w.px, w.pirY[pi] - w.py) >> Fx.SHIFT) : 0;
            tCol = 0xFF5858;
        }
        len = Fx.putStr(cbuf, len, " ");
        len = Fx.putInt(cbuf, len, distKm);
        len = Fx.putStr(cbuf, len, "к");
        g.setColor(tCol);
        g.drawChars(cbuf, 0, len, 2, 0, Graphics.TOP | Graphics.LEFT);

        // Правый верх: подсказка стыковки или Ap/Pe
        int dockSt = w.dockableStation();
        if (dockSt >= 0) {
            g.setColor((w.tick & 8) == 0 ? 0x50FF70 : 0xFFFFFF);
            len = Fx.putStr(cbuf, 0, "[5]СТЫК");
            g.drawChars(cbuf, 0, len, W - 2, 0, Graphics.TOP | Graphics.RIGHT);
        } else {
            g.setColor(0x90B8D8);
            len = Fx.putStr(cbuf, 0, "Н:");
            len = Fx.putInt(cbuf, len, w.curAlt);
            g.drawChars(cbuf, 0, len, W - 2, 0, Graphics.TOP | Graphics.RIGHT);
        }
    }

    private void drawDashboard(Graphics g, World w) {
        // Панель кокпита (y = 116..160)
        g.setColor(0x0B1320);
        g.fillRect(0, VH, W, H - VH);
        g.setColor(0x386898);
        g.drawLine(0, VH, W, VH);
        g.drawLine(39, VH, 39, H);
        g.drawLine(88, VH, 88, H);

        // Левая панель: полосы Щит / Корпус / Топливо / Тяга
        drawBar(g, 2, VH + 3, 35, 6, w.shield, w.maxShield(), 0x30D8FF, "Щ");
        drawBar(g, 2, VH + 12, 35, 6, w.hull, w.maxHull, w.hull < 35 ? 0xFF4040 : 0x48E860, "К");
        drawBar(g, 2, VH + 21, 35, 6, w.fuel >> Fx.SHIFT, w.maxFuel(), 0xFFB830, "Т");
        drawBar(g, 2, VH + 30, 35, 6, w.throttle, 100, 0xFF7020, "Д");

        // Центр: радар-компас в стиле Elite!
        drawRadar(g, w);

        // Правая панель: Скорость, Кредиты, Подсказка
        g.setFont(smallFont);
        int len = Fx.putStr(cbuf, 0, "V:");
        len = Fx.putFx1(cbuf, len, w.curSpeed);
        g.setColor(0xD0F0FF);
        g.drawChars(cbuf, 0, len, 91, VH + 2, Graphics.TOP | Graphics.LEFT);

        len = Fx.putInt(cbuf, 0, w.credits);
        len = Fx.putStr(cbuf, len, "c");
        g.setColor(0xFFE050);
        g.drawChars(cbuf, 0, len, 91, VH + 13, Graphics.TOP | Graphics.LEFT);

        len = Fx.putStr(cbuf, 0, "Г:");
        len = Fx.putInt(cbuf, len, w.cargoUsed());
        len = Fx.putStr(cbuf, len, "/");
        len = Fx.putInt(cbuf, len, w.cargoCap());
        g.setColor(0xA0C0D8);
        g.drawChars(cbuf, 0, len, 91, VH + 24, Graphics.TOP | Graphics.LEFT);

        // Нижние подписи софт-клавиш
        g.setColor(0x7098B8);
        len = Fx.putStr(cbuf, 0, "Меню");
        g.drawChars(cbuf, 0, len, 2, H - 10, Graphics.TOP | Graphics.LEFT);
        len = Fx.putStr(cbuf, 0, "0:Крт");
        g.drawChars(cbuf, 0, len, W - 2, H - 10, Graphics.TOP | Graphics.RIGHT);
    }

    private void drawBar(Graphics g, int x, int y, int bw, int bh, int val, int max, int col, String tag) {
        g.setColor(0x182838);
        g.fillRect(x + 8, y, bw - 8, bh);
        int fill = max > 0 ? ((bw - 8) * Fx.clamp(val, 0, max)) / max : 0;
        if (fill > 0) {
            g.setColor(col);
            g.fillRect(x + 8, y, fill, bh);
        }
        g.setColor(0x385878);
        g.drawRect(x + 8, y, bw - 9, bh - 1);
        g.setColor(col);
        cbuf[0] = tag.charAt(0);
        g.setFont(smallFont);
        g.drawChars(cbuf, 0, 1, x, y - 2, Graphics.TOP | Graphics.LEFT);
    }

    /** Классический 3D-сканер Elite: проекция овала + вертикальные ножки высоты. */
    private void drawRadar(Graphics g, World w) {
        int rcx = 64;
        int rcy = VH + 22;
        int radX = 21;
        int radY = 14;

        g.setColor(0x061018);
        g.fillArc(rcx - radX, rcy - radY, radX * 2, radY * 2, 0, 360);
        g.setColor(0x285878);
        g.drawArc(rcx - radX, rcy - radY, radX * 2, radY * 2, 0, 360);
        g.drawLine(rcx - radX + 2, rcy, rcx + radX - 2, rcy);
        g.drawLine(rcx, rcy - radY + 2, rcx, rcy + radY - 2);

        // Конус обзора вперёд (вверх на радаре)
        g.setColor(0x1C3C50);
        g.drawLine(rcx, rcy, rcx - 9, rcy - radY + 3);
        g.drawLine(rcx, rcy, rcx + 9, rcy - radY + 3);

        // Станции
        for (int i = 0; i < World.ST_N; i++) {
            plotRadarBlip(g, rcx, rcy, radX, radY, w.stX[i] - w.px, w.stY[i] - w.py, -w.pz,
                    World.ST_COL[i], w.target == i, true);
        }
        // Пираты
        for (int i = 0; i < World.PIR_N; i++) {
            if (w.pirAlive[i]) {
                plotRadarBlip(g, rcx, rcy, radX, radY, w.pirX[i] - w.px, w.pirY[i] - w.py, w.pirZ[i] - w.pz,
                        0xFF4040, w.target == World.ST_N + i, false);
            }
        }
        // Контейнеры
        for (int i = 0; i < World.CRATE_N; i++) {
            if (w.crateAlive[i]) {
                plotRadarBlip(g, rcx, rcy, radX, radY, w.crateX[i] - w.px, w.crateY[i] - w.py, w.crateZ[i] - w.pz,
                        0xFFE040, false, false);
            }
        }
        // Сам корабль в центре
        g.setColor(0xFFFFFF);
        g.fillRect(rcx - 1, rcy - 1, 2, 2);
    }

    private void plotRadarBlip(Graphics g, int rcx, int rcy, int radX, int radY,
            int dx, int dy, int dz, int col, boolean locked, boolean isStation) {
        // Локальные координаты относительно курса корабля
        int fwd = Fx.mul(dx, fx) + Fx.mul(dy, fy);
        int right = Fx.mul(dx, rx) + Fx.mul(dy, ry);
        int range = 220 * Fx.ONE;
        int bx = (int) (((long) right * (radX - 3)) / range);
        int by = -(int) (((long) fwd * (radY - 3)) / range);
        // Прижимаем дальние цели к ободу радара
        int d2 = bx * bx + by * by;
        if (d2 > (radY - 2) * (radY - 2)) {
            int d = (int) Fx.isqrt(d2);
            if (d > 0) {
                bx = (bx * (radX - 3)) / d;
                by = (by * (radY - 3)) / d;
            }
        }
        int sx = rcx + bx;
        int sy = rcy + by;
        int stalk = Fx.clamp(dz >> (Fx.SHIFT + 2), -6, 6);
        g.setColor(col);
        if (stalk != 0) {
            g.drawLine(sx, sy, sx, sy - stalk);
        }
        if (isStation) {
            g.fillRect(sx - 1, sy - stalk - 1, 3, 3);
        } else {
            g.fillRect(sx - 1, sy - stalk - 1, 2, 2);
        }
        if (locked) {
            g.setColor(0xFFFFFF);
            g.drawRect(sx - 3, sy - stalk - 3, 5, 5);
        }
    }

    private void drawBanner(Graphics g, World w) {
        if (w.bannerT <= 0 || w.banner == null) {
            return;
        }
        g.setFont(smallFont);
        int len = Fx.putStr(cbuf, 0, w.banner);
        if (w.bannerHasVal) {
            len = Fx.putInt(cbuf, len, w.bannerVal);
            if (w.bannerSuffix != null) {
                len = Fx.putStr(cbuf, len, w.bannerSuffix);
            }
        }
        g.setColor(0x08101C);
        g.fillRect(2, VH - 14, W - 4, 12);
        g.setColor(w.bannerCol);
        g.drawRect(2, VH - 14, W - 5, 11);
        g.drawChars(cbuf, 0, len, W / 2, VH - 14, Graphics.TOP | Graphics.HCENTER);
    }
}
