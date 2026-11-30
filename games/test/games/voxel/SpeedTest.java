package games.voxel;

/**
 * Замер способов рисования на одних и тех же камерах (для выбора рисовальщика).
 * Запуск под check.sh - быстрая проверка, что всё считается. Настоящий замер - вручную:
 *   java -Xint -cp ... games.voxel.SpeedTest - x 40
 * (телефон примерно в 13 раз медленнее ПК в режиме -Xint).
 *
 * 1) Лучи по столбцам (Render, выбран) - кадр 64x72 + растяжение до 128x144.
 * 2) Луч на каждый пиксель 64x72: 3D DDA (Amanatides-Woo) без текстур, только цвет грани и туман.
 *    Здесь же, в тесте, - в игру не входит.
 * 3) Многоугольники: сколько открытых граней блоков смотрят на камеру в пределах 16 блоков и
 *    угла зрения - столько четырёхугольников пришлось бы проецировать и сортировать.
 */
public class SpeedTest {
    static final int N_CAM = 4;

    public static void main(String[] a) {
        int n = a.length > 2 ? Integer.parseInt(a[2]) : 4;
        World w = Gen.make(SelfCheck.SEED);
        Render r = new Render();
        // камера 3 - под водой: у неё свой рисовальщик, чтобы таблицы цвета не пересобирались каждый кадр
        Render rw = new Render();
        Render[] rs = {r, r, r, rw};
        Play[] cams = new Play[N_CAM];
        for (int k = 0; k < N_CAM; k++) {
            cams[k] = SelfCheck.camera(w, k);
        }
        r.render3d(cams[0]);
        PixelRay pr = new PixelRay(w);
        // прогрев
        for (int k = 0; k < N_CAM; k++) {
            rs[k].render3d(cams[k]);
            pr.render(cams[k]);
        }
        long cellsAll = 0, spansAll = 0;
        long t = System.nanoTime();
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < N_CAM; k++) {
                rs[k].render3d(cams[k]);
                cellsAll += rs[k].cells;
                spansAll += rs[k].spans;
            }
        }
        double colMs = (System.nanoTime() - t) / 1e6 / (n * N_CAM);
        t = System.nanoTime();
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < N_CAM; k++) {
                rs[k].render3d(cams[k]);
                rs[k].expand();
                rs[k].crosshair();
            }
        }
        double fullMs = (System.nanoTime() - t) / 1e6 / (n * N_CAM);
        StringBuffer per = new StringBuffer();
        for (int k = 0; k < N_CAM; k++) {
            long t1 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                rs[k].render3d(cams[k]);
            }
            per.append(String.format(" cam%d=%.2f(%d кл.)", k, (System.nanoTime() - t1) / 1e6 / n, rs[k].cells));
        }
        t = System.nanoTime();
        long steps = 0;
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < N_CAM; k++) {
                pr.render(cams[k]);
                steps += pr.steps;
            }
        }
        double pixMs = (System.nanoTime() - t) / 1e6 / (n * N_CAM);
        Play pl = new Play(w);
        t = System.nanoTime();
        for (int i = 0; i < n * 20; i++) {
            pl.tick(Play.K_FWD | (i % 40 < 20 ? Play.K_TL : 0));
        }
        double tickMs = (System.nanoTime() - t) / 1e6 / (n * 20);
        int faces = 0;
        for (int k = 0; k < N_CAM; k++) {
            faces += visibleFaces(w, cams[k]);
        }
        System.out.println(String.format("столбцы: 3D %.2f мс, с растяжением и прицелом %.2f мс; клеток %d, отрезков %d на кадр;%s",
                colMs, fullMs, cellsAll / (n * N_CAM), spansAll / (n * N_CAM), per));
        System.out.println(String.format("пиксельные лучи 64x72: %.2f мс, шагов DDA %d на кадр", pixMs, steps / (n * N_CAM)));
        System.out.println(String.format("шаг логики (ходьба, поворот, прицел): %.3f мс", tickMs));
        System.out.println("граней к камере в 16 блоках и угле зрения: " + faces / N_CAM + " в среднем на кадр");
        // обход: 6 мест x 8 сторон x 3 наклона - средний и худший кадр (3D + растяжение + прицел)
        Play q = new Play(w);
        int[][] spots = spots(w);
        double sum = 0, worst = 0;
        String worstAt = "";
        int frames = 0;
        r.render3d(q);
        for (int s = 0; s < spots.length; s++) {
            Check.put(q, spots[s][0], spots[s][1], spots[s][2]);
            for (int yaw = 0; yaw < Mth.ANG; yaw += Mth.ANG / 8) {
                for (int lk = -24; lk <= 36; lk += 30) {
                    q.yaw = yaw;
                    q.look = lk;
                    q.aim();
                    r.render3d(q);   // таблицы под воду/воздух - вне замера
                    long t1 = System.nanoTime();
                    for (int i = 0; i < n; i++) {
                        r.render3d(q);
                        r.expand();
                        r.crosshair();
                    }
                    double ms = (System.nanoTime() - t1) / 1e6 / n;
                    sum += ms;
                    frames++;
                    if (ms > worst) {
                        worst = ms;
                        worstAt = "место " + s + ", поворот " + yaw + ", наклон " + lk + ", клеток " + r.cells
                                + ", отрезков " + r.spans;
                    }
                }
            }
        }
        System.out.println(String.format("обход %d кадров: средний %.2f мс, худший %.2f мс (%s)", frames, sum / frames,
                worst, worstAt));
        // ночь у домика с лампами, 4 жителя в кадре, рука, частицы - кадр целиком как в игре
        VoxelGame vg = new VoxelGame();
        Play np = new Play(Gen.make(SelfCheck.SEED), true);
        vg.setup(np);
        ScreenQuestTest.clearing(np);
        int nx = np.x >> 8, nz = np.z >> 8, ng = np.y >> 8;
        ScreenQuestTest.hut(np, nx, ng, nz + 5);
        np.time = Play.DAY * 45 / 64;
        np.mobs.clear();
        np.mobs.put(0, Mobs.SHADE, nx + 3, ng + 1, nz + 4);
        np.mobs.put(1, Mobs.SHADE, nx - 3, ng + 1, nz + 6);
        np.mobs.put(2, Mobs.CRITTER, nx + 1, ng, nz + 3);
        np.mobs.put(3, Mobs.CRITTER, nx - 1, ng, nz + 2);
        np.puff(np.x, np.y + 300, np.z + 400, 0x808080);
        np.inv.add(Blk.PICK, 1);
        np.bannerT = 50;
        double nightWorst = 0, nightSum = 0;
        int nightN = 0;
        for (int yaw = -96; yaw <= 96; yaw += 32) {
            np.yaw = yaw & (Mth.ANG - 1);
            np.look = 4;
            np.aim();
            vg.frame();
            long t1 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                vg.frame();
            }
            double ms = (System.nanoTime() - t1) / 1e6 / n;
            nightSum += ms;
            nightN++;
            nightWorst = Math.max(nightWorst, ms);
        }
        System.out.println(String.format("ночь, лампы, 4 жителя, рука, панель, надписи (кадр игры целиком): средний %.2f мс, худший %.2f мс",
                nightSum / nightN, nightWorst));
        // пересборка таблиц цвета: шаг света дня (только небо) и нырок (всё)
        Render rt = new Render();
        rt.tex.prepare(256, false, 0);
        t = System.nanoTime();
        for (int i = 0; i < n; i++) {
            rt.tex.prepare(240 - (i & 1) * 16, false, 0);
        }
        double dayStep = (System.nanoTime() - t) / 1e6 / n;
        t = System.nanoTime();
        for (int i = 0; i < n; i++) {
            rt.tex.prepare(240, (i & 1) == 0, 0);
        }
        double dive = (System.nanoTime() - t) / 1e6 / n;
        System.out.println(String.format("таблицы цвета: шаг света дня %.2f мс, нырок %.2f мс", dayStep, dive));
        // шаг логики «Похода» с живым миром: течёт вода, падает песок, ходят жители, дёрн растёт
        Play lp = new Play(Gen.make(SelfCheck.SEED), true);
        int lx = lp.x >> 8, lz = lp.z >> 8, lg = lp.y >> 8;
        for (int y = lg + 2; y < lg + 8; y++) {
            lp.change(lx + 2, y, lz + 2, Blk.SAND);
        }
        lp.life.addWater(lx - 2, lg, lz, 0);
        lp.change(lx - 3, lg, lz, Blk.WATER);
        lp.mobs.put(0, Mobs.CRITTER, lx + 3, lp.w.top[(lx + 3) * World.D + lz], lz);
        lp.mobs.put(1, Mobs.SHADE, lx - 5, lg + 2, lz + 5);
        t = System.nanoTime();
        for (int i = 0; i < n * 20; i++) {
            lp.tick(Play.K_FWD | (i % 40 < 20 ? Play.K_TL : 0));
        }
        double lifeMs = (System.nanoTime() - t) / 1e6 / (n * 20);
        System.out.println(String.format("шаг логики «Похода» (живой мир, жители, вода, песок): %.3f мс", lifeMs));
        // генерация и сохранение
        t = System.nanoTime();
        for (int i = 0; i < 3; i++) {
            Gen.make(SelfCheck.SEED + i);
        }
        double genMs = (System.nanoTime() - t) / 1e6 / 3;
        Play sp = new Play(Gen.make(SelfCheck.SEED));
        for (int i = 0; i < 60; i++) {
            sp.w.set(10 + i % 20, 12, 10 + i / 20, Blk.BRICK);
        }
        t = System.nanoTime();
        byte[] enc = Codec.encode(sp);
        double encMs = (System.nanoTime() - t) / 1e6;
        t = System.nanoTime();
        Codec.decode(enc);
        double decMs = (System.nanoTime() - t) / 1e6;
        System.out.println(String.format("генерация острова %.1f мс; сохранение %.1f мс (%d байт), загрузка %.1f мс",
                genMs, encMs, enc.length, decMs));
        // память: живые массивы игры (без заголовков объектов)
        Hud hud = new Hud();
        int world = w.b.length + w.mod.length + w.top.length + w.floor.length;
        int render = (r.fb.length + r.lo.length + 168 + Render.LH + 80 + 2 * Render.LW) * 4;
        int tex = (Tex.NL * Tex.TL + r.tex.flat.length + 41 + 4 * 64) * 4;
        int base = 0;
        java.util.IdentityHashMap seen = new java.util.IdentityHashMap();
        for (int i = 0; i < Tex.BASE.length; i++) {
            if (Tex.BASE[i] != null && seen.put(Tex.BASE[i], Tex.BASE[i]) == null) {
                base += Tex.BASE[i].length * 4;
            }
        }
        int hudB = hud.panel.length * 4 + 24 * 196 * 4 + Tex.HAND_W * Tex.HAND_H * 4;
        world += w.lit.length;
        System.out.println("память: мир " + world + " Б, кадр и буферы " + render + " Б, таблицы текстур " + tex
                + " Б, рисунки " + base + " Б, панель " + hudB + " Б; всего ~" + (world + render + tex + base + hudB) / 1024
                + " КБ (+ надписи до ~10 КБ, + временно при генерации 9 КБ)");
        Check.t("столбцы быстрее пиксельных лучей", colMs < pixMs);
        Check.done("SpeedTest");
    }

    /** Места для обхода: появление, вершина, берег, пещера, лес, под водой ({x, y ног, z}). */
    static int[][] spots(World w) {
        int[] sp = Gen.spawn(w);
        int bx = 24, bz = 24, best = -1;
        for (int x = 8; x < 40; x++) {
            for (int z = 8; z < 40; z++) {
                int s = w.surface(x, z);
                if (s > best && Blk.solid(w.get(x, s, z)) && w.get(x, s, z) != Blk.LEAVES && w.get(x, s, z) != Blk.LOG) {
                    best = s;
                    bx = x;
                    bz = z;
                }
            }
        }
        int beachX = 1;
        while (beachX < 24 && w.surface(beachX, 24) < World.SEA) {
            beachX++;
        }
        int[] cave = ScreenTest.findCave(w);
        if (cave == null) {
            cave = sp;
        }
        int fx = sp[0], fz = sp[2];
        for (int x = 4; x < 44; x++) {
            for (int z = 4; z < 44; z++) {
                if (w.get(x, w.surface(x, z), z) == Blk.LEAVES) {
                    fx = x;
                    fz = z;
                }
            }
        }
        int ux = 1;
        while (ux < 23 && w.surface(ux + 1, 24) <= World.SEA - 4) {
            ux++;
        }
        int fy = w.surface(fx, fz) + 1;
        return new int[][] {
            sp,
            {bx, best + 1, bz},
            {beachX, w.surface(beachX, 24) + 1, 24},
            cave,
            {fx, fy, fz},
            {ux, w.surface(ux, 24) + 1, 24},
        };
    }

    /** Открытые грани, повёрнутые к глазу, в пределах 16 блоков и угла зрения ~80 градусов. */
    static int visibleFaces(World w, Play p) {
        int ex = p.x, ey = p.eyeY(), ez = p.z;
        int s = Mth.sin(p.yaw), c = Mth.cos(p.yaw);
        int n = 0;
        int cx = ex >> 8, cz = ez >> 8;
        for (int x = cx - 16; x <= cx + 16; x++) {
            for (int z = cz - 16; z <= cz + 16; z++) {
                int dx = (x << 8) + 128 - ex, dz = (z << 8) + 128 - ez;
                if (dx * dx + dz * dz > (16 * 256) * (16 * 256)) {
                    continue;
                }
                long fwd = ((long) dx * s + (long) dz * c) >> 16;
                long side = Math.abs(((long) dx * c - (long) dz * s) >> 16);
                if (fwd < -256 || side > fwd + 512) {
                    continue;
                }
                for (int y = 0; y < World.H; y++) {
                    int v = w.get(x, y, z);
                    if (v == Blk.AIR) {
                        continue;
                    }
                    int by = (y << 8) + 128;
                    if (w.get(x + 1, y, z) == Blk.AIR && ex > (x + 1) << 8) n++;
                    if (w.get(x - 1, y, z) == Blk.AIR && ex < x << 8) n++;
                    if (w.get(x, y, z + 1) == Blk.AIR && ez > (z + 1) << 8) n++;
                    if (w.get(x, y, z - 1) == Blk.AIR && ez < z << 8) n++;
                    if (w.get(x, y + 1, z) == Blk.AIR && ey > (y + 1) << 8) n++;
                    if (y > 0 && w.get(x, y - 1, z) == Blk.AIR && ey < by - 128) n++;
                }
            }
        }
        return n;
    }

    /** Луч на пиксель: 3D DDA до первого непустого блока, цвет грани с туманом. */
    static final class PixelRay {
        final World w;
        final int[] lo = new int[Render.LW * Render.LH];
        final int[] col = new int[Blk.N * 3];
        int steps;

        PixelRay(World w) {
            this.w = w;
            for (int b = 0; b < Blk.N; b++) {
                int[] t = Tex.BASE[b * 3 + 1];
                int c = t == null ? 0 : t[27];
                col[b * 3] = Tex.mul(c, 208);
                col[b * 3 + 1] = c;
                col[b * 3 + 2] = Tex.mul(c, 168);
            }
        }

        void render(Play p) {
            final byte[] wb = w.b;
            final int ex = p.x, ey = p.eyeY(), ez = p.z;
            final int s = Mth.sin(p.yaw), c = Mth.cos(p.yaw);
            int hz = Render.LH / 2 - p.look;
            int st = 0;
            int far = 16 << 12;
            for (int px = 0; px < Render.LW; px++) {
                int k = 2 * px + 1 - Render.LW;
                int rx = s + c * k / (2 * Render.F);
                int rz = c - s * k / (2 * Render.F);
                for (int py = 0; py < Render.LH; py++) {
                    int ry = ((hz - py) << 16) / Render.F;
                    int bx = ex >> 8, by = ey >> 8, bz = ez >> 8;
                    int sx = rx > 0 ? 1 : -1, sy = ry > 0 ? 1 : -1, sz = rz > 0 ? 1 : -1;
                    int ax = rx < 0 ? -rx : rx, ay = ry < 0 ? -ry : ry, az = rz < 0 ? -rz : rz;
                    int dx = ax < 64 ? 1 << 22 : (1 << 28) / ax;
                    int dy = ay < 64 ? 1 << 22 : (1 << 28) / ay;
                    int dz = az < 64 ? 1 << 22 : (1 << 28) / az;
                    int tx = (rx > 0 ? 256 - (ex & 255) : ex & 255) * dx >> 8;
                    int ty = (ry > 0 ? 256 - (ey & 255) : ey & 255) * dy >> 8;
                    int tz = (rz > 0 ? 256 - (ez & 255) : ez & 255) * dz >> 8;
                    int color = 0x9CC0E0, face = 0, t = 0;
                    while (t < far) {
                        st++;
                        if (tx <= ty && tx <= tz) {
                            t = tx;
                            bx += sx;
                            tx += dx;
                            face = 0;
                        } else if (ty <= tz) {
                            t = ty;
                            by += sy;
                            ty += dy;
                            face = 1;
                        } else {
                            t = tz;
                            bz += sz;
                            tz += dz;
                            face = 2;
                        }
                        if (by < 0 || by >= World.H) {
                            break;
                        }
                        int v;
                        if (bx >= 0 && bz >= 0 && bx < World.W && bz < World.D) {
                            v = wb[(bx * World.D + bz) * World.H + by];
                        } else {
                            v = World.OCEAN[by];
                        }
                        if (v != Blk.AIR) {
                            color = col[v * 3 + face];
                            int f = t >> 12;
                            if (f > 6) {
                                color = Tex.mix(color, 0x9CC0E0, (f - 6) * 25);
                            }
                            break;
                        }
                    }
                    lo[px * Render.LH + py] = color;
                }
            }
            steps = st;
        }
    }
}
