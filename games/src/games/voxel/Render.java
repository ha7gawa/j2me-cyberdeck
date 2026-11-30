package games.voxel;

/**
 * Рисование «Тверди»: бросание лучей по столбцам экрана (как в старых 2.5D-играх), но мир -
 * настоящие блоки в 3D, со своими пещерами и навесами.
 *
 * Кадр 3D - 64x72 «крупных» пикселей (каждый 2x2 на экране 128x144), внизу 16 строк панели.
 * Для каждого из 64 столбцов луч идёт по плоской сетке x-z (DDA: одна граница клетки за шаг,
 * одно деление на шаг). Клетки проходятся от ближних к дальним, поэтому каждый пиксель
 * столбца красится один раз: «открытые» участки столбца хранятся списком отрезков (oa/ob),
 * нарисованное из них вырезается; когда открытых не осталось - луч дальше не идёт.
 * В клетке рисуются: передние стенки блоков (если перед ними пусто), жители (картинки), потом
 * верх (если блок ниже глаз и над ним пусто) и низ (если выше глаз и под ним пусто).
 * Взгляд вверх-вниз - сдвиг горизонта (вертикальные линии остаются вертикальными).
 *
 * Свет грани: тень неба (по высоте столбца над клеткой перед гранью) и свет лампы (2 бита этой
 * клетки, World.lit) -> номер таблицы Tex.lvm; таблицы собраны заранее, в цикле только выбор.
 * Жители - картинки 8x8 с прозрачностью: в столбце рисуются на своей глубине, как стены,
 * только непрозрачными отрезками (Tex.RUNS), поэтому прячутся за ближними блоками.
 * После лучей - небо: солнце, луна, звёзды, облака и луч маяка (только в пикселях неба).
 *
 * Близкие грани (до 6 блоков) - с текстурой 8x8: у стены столбец текстуры постоянен, строка
 * меняется линейно; у пола/потолка расстояние до строки берётся из таблицы обратных величин.
 * Дальние грани - средним цветом, смешанным с туманом. Всё в целых числах, деления - только
 * по одному на шаг луча и на настройку столбца.
 *
 * Единицы: мир - 8 бит дроби (блок = 256); расстояние вдоль взгляда t - 12 бит дроби;
 * направление луча - 16.16 (вперёд = 1).
 */
final class Render {
    static final int SW = 128, SH = 160, MAX_SW = 160;
    static final int LW = 64, LH = 72, VH = LH * 2, MAX_LW = 80;
    /** Текущие размеры кадра: книжный 128x160 (64x72) или альбомный 160x128 (80x56). */
    int scrW = SW, scrH = SH, lw = LW, lh = LH, vh = VH;
    /** Фокус в крупных пикселях: поле зрения ~77 градусов по ширине. */
    static final int F = 40;
    /** 65536 / F с округлением вверх: умножение вместо деления на F. */
    static final int MF = (65536 + F - 1) / F;
    static final int NEAR = 512, BIG = 1 << 22;
    /** (F << 20) / NEAR - константа для ближней границы, без деления в каждом столбце. */
    static final int KN0 = (F << 20) / NEAR;
    static final int FAR_AIR = 16 << 12, FOG_AIR = 6 << 12, TEX_D = 6 << 12;
    static final int FAR_WATER = 10 << 12, FOG_WATER = 5 << 11;
    static final int HL = 0xF4F4F4, HL_DARK = 0x202020;
    /** До скольких блоков над пустой клеткой - «неглубокая» тень (дальше - тень пещеры). */
    static final int SHALLOW = 6;
    /** Жителей в кадре не больше. */
    static final int NS = Mobs.MAX;

    final Tex tex = new Tex();
    final int[] fb = new int[SW * SH];
    /** Повёрнутый буфер 128x160 (выделяется лениво только при включении альбомного режима). */
    private int[] rotFb;
    /** Кадр 3D по столбцам: lo[столбец * lh + строка]. */
    final int[] lo = new int[LW * LH];
    private final int[] rdx = new int[MAX_LW], rdz = new int[MAX_LW];
    private final int[] rec = new int[LH + 2 * Play.LOOK_MAX + 8];
    private final int[] skyRow = new int[LH];
    private final int[] oa = new int[40], ob = new int[40];
    // жители в кадре: глубина, левый край и ширина (16.16 крупных пикселей), низ, высота, кадр
    private final int[] sd = new int[NS], sl = new int[NS], sw = new int[NS], sy = new int[NS], sh = new int[NS],
            sf = new int[NS], sord = new int[NS], scol = new int[NS], sdu = new int[NS], skk = new int[NS],
            sys = new int[NS], sm = new int[NS], smob = new int[NS];
    private int ns;
    /** Каких жителей (биты по номеру в Mobs) видно в последнем кадре - хоть один пиксель. */
    int seen;
    private boolean drew, eyeWater;

    // кадр
    private World w;
    private int ex, ey, ez, hz, far, fog0, texd, fm, tgt, maxY, sinY, cosY;
    private byte[] crk;
    // столбец и текущий отрезок
    private int on, base, mode, fc, to, yv, ys, ha, tcl, crx, crz, ew;
    private int[] tcur;
    private int syb, sm8, sv0, sv1;
    private boolean hl, hlCol, flFloor;
    /** Статистика последнего кадра: пройдено клеток, нарисовано отрезков. */
    int cells, spans;

    Render() {
        rec[0] = 65536;
        for (int d = 1; d < rec.length; d++) {
            rec[d] = 65536 / d;
        }
    }

    /** Переключить книжный 128x160 (64x72) и альбомный 160x128 (80x56) режимы. */
    void setLandscape(boolean land) {
        if (land) {
            scrW = 160;
            scrH = 128;
            lw = 80;
            lh = 56;
            vh = 112;
        } else {
            scrW = SW;
            scrH = SH;
            lw = LW;
            lh = LH;
            vh = VH;
        }
    }

    /** Повернуть логический fb (160x128) в физический 128x160 (orient: 1 влево = ROT90, 2 вправо = ROT270). */
    int[] rotated(int orient) {
        if (rotFb == null) {
            rotFb = new int[SW * SH];
        }
        final int[] src = fb, dst = rotFb;
        if (orient == 1) {
            // TRANS_ROT90: (lx, ly) -> (px = 127 - ly, py = lx)
            // полосами по 4 строки src (4 int подряд по x -> 4 соседние строки dst)
            for (int ly = 0; ly < 128; ly++) {
                int px = 127 - ly;
                int s = ly * 160;
                int d = px;
                for (int lx = 0; lx < 160; lx += 4) {
                    dst[d] = src[s];
                    dst[d + 128] = src[s + 1];
                    dst[d + 256] = src[s + 2];
                    dst[d + 384] = src[s + 3];
                    s += 4;
                    d += 512;
                }
            }
        } else {
            // TRANS_ROT270: (lx, ly) -> (px = ly, py = 159 - lx)
            for (int ly = 0; ly < 128; ly++) {
                int s = ly * 160;
                int d = 159 * 128 + ly;
                for (int lx = 0; lx < 160; lx += 4) {
                    dst[d] = src[s];
                    dst[d - 128] = src[s + 1];
                    dst[d - 256] = src[s + 2];
                    dst[d - 384] = src[s + 3];
                    s += 4;
                    d -= 512;
                }
            }
        }
        return dst;
    }

    /** Нарисовать вид из глаз игрока в lo (без панели и прицела). */
    void render3d(Play p) {
        w = p.w;
        boolean water = p.eyeWater;
        eyeWater = water;
        int mist = p.mist();
        tex.prepare(p.daylight(), water, mist);
        ex = p.x;
        ey = p.eyeY();
        ez = p.z;
        if (ey < 1) {
            ey = 1;
        }
        if (ey > (World.H << 8) - 1) {
            ey = (World.H << 8) - 1;
        }
        hz = lh / 2 - p.look;
        int farAir = games.Prefs.viewDist << 12;
        far = water ? FAR_WATER : farAir - mist * (2 << 12);
        fog0 = water ? FOG_WATER : FOG_AIR - mist * (1 << 12);
        if (far <= fog0 + 1024) {
            far = fog0 + 1024;
        }
        texd = fog0 < TEX_D ? fog0 : TEX_D;
        fm = (Tex.NF << 16) / (far - fog0);
        maxY = w.maxH << 8;
        tgt = p.hit ? World.idx(p.hx, p.hy, p.hz) : -1;
        int ck = p.crack();
        crk = ck > 0 ? Tex.CRACK[ck] : null;
        // небо: у горизонта цвет тумана, выше - темнее; ниже горизонта - туман
        int[] sky = tex.sky;
        for (int r = 0; r < lh; r++) {
            int k = hz - r;
            skyRow[r] = k <= 0 ? tex.fog : sky[k > 40 ? 40 : k];
        }
        // лучи столбцов: вперёд + вправо * (смещение / F), симметрия сокращает деления вдвое
        int s = Mth.sin(p.yaw), c = Mth.cos(p.yaw);
        sinY = s;
        cosY = c;
        int lw0 = lw;
        for (int col = 0; col < lw0 / 2; col++) {
            int k = lw0 - 1 - 2 * col;
            int dc = c * k / (2 * F);
            int ds = s * k / (2 * F);
            rdx[col] = s - dc;
            rdx[lw0 - 1 - col] = s + dc;
            rdz[col] = c + ds;
            rdz[lw0 - 1 - col] = c - ds;
        }
        sprites(p.mobs);
        cells = 0;
        spans = 0;
        for (int col = 0; col < lw0; col++) {
            column(col);
        }
        if (!water) {
            skyDeco(p);
        }
    }

    /** Жители в кадре: глубина и положение на экране; порядок - от ближних к дальним. */
    private void sprites(Mobs m) {
        ns = 0;
        seen = 0;
        if (m == null) {
            return;
        }
        for (int i = 0; i < Mobs.MAX; i++) {
            int k = m.kind[i];
            if (k == 0) {
                continue;
            }
            int dx = m.x[i] - ex, dz = m.z[i] - ez;
            int f = (int) (((long) dx * sinY + (long) dz * cosY) >> 16);
            if (f < 128 || f << 4 >= far) {
                continue;
            }
            int lat = (int) (((long) dx * cosY - (long) dz * sinY) >> 16);
            int wid = (int) (((long) Mobs.width(k) * F << 16) / f);
            int cen = (lw / 2 << 16) + (int) (((long) lat * F << 16) / f);
            if (cen + wid / 2 < 0 || cen - wid / 2 >= lw << 16) {
                continue;
            }
            int t = f << 4;
            sd[ns] = t;
            sl[ns] = cen - wid / 2;
            sw[ns] = wid;
            sy[ns] = m.bottom(i);
            sh[ns] = Mobs.height(k);
            sf[ns] = m.frame(i);
            smob[ns] = i;
            // постоянные на кадр: шаг текстуры на пиксель (8.8), перспектива, шаг высоты, строк текстуры на высоту
            sdu[ns] = (int) (((long) 8 << 24) / wid);
            skk[ns] = (F << 20) / t;
            sys[ns] = t * MF >> 12;
            sm[ns] = (8 << 16) / sh[ns];
            ns++;
        }
        // по глубине (вставками, их не больше 4)
        for (int i = 0; i < ns; i++) {
            sord[i] = i;
        }
        for (int i = 1; i < ns; i++) {
            int v = sord[i], j = i - 1;
            while (j >= 0 && sd[sord[j]] > sd[v]) {
                sord[j + 1] = sord[j];
                j--;
            }
            sord[j + 1] = v;
        }
    }

    private void column(int col) {
        final int rx = rdx[col], rz = rdz[col];
        crx = rx;
        crz = rz;
        final int lh0 = lh;
        final int base0 = col * lh0;
        base = base0;
        final int[] oa0 = oa, ob0 = ob;
        int on0 = 1;
        final int e = ey, eBlk = e >> 8, hzl = hz, farT = far, tg = tgt, x0 = ex, z0 = ez;
        final boolean wat = eyeWater;
        final byte[] wb = w.b, wt = w.top, wf = w.floor, lt = w.lit;
        final int[] flat = tex.flat, lvm = tex.lvm, l = lo, rc = rec;
        final int[][] lvt = tex.lv;
        // жители в этом столбце, от ближних к дальним
        int sn = 0;
        if (ns > 0) {
            int pos = (col << 16) + 32768;
            for (int i = 0; i < ns; i++) {
                int k = sord[i];
                if (pos >= sl[k] && pos < sl[k] + sw[k]) {
                    scol[sn++] = k;
                }
            }
        }
        int si = 0;
        int mx = x0 >> 8, mz = z0 >> 8;
        int sx, sz, dX, dZ, sideX, sideZ;
        if (rx > 0) {
            sx = 1;
            dX = rx < 64 ? BIG : (1 << 28) / rx;
            sideX = (256 - (x0 & 255)) * dX >> 8;
        } else {
            sx = -1;
            dX = rx > -64 ? BIG : (1 << 28) / -rx;
            sideX = (x0 & 255) * dX >> 8;
        }
        if (rz > 0) {
            sz = 1;
            dZ = rz < 64 ? BIG : (1 << 28) / rz;
            sideZ = (256 - (z0 & 255)) * dZ >> 8;
        } else {
            sz = -1;
            dZ = rz > -64 ? BIG : (1 << 28) / -rz;
            sideZ = (z0 & 255) * dZ >> 8;
        }
        int ci = mx * World.D + mz;
        int offW = ci * World.H;
        final int dciX = sx * World.D, doffX = dciX * World.H, doffZ = sz * World.H;
        int t0 = 0, t0s = NEAR >> 4, kn = KN0, side = -1;
        byte[] parr = null;
        int poff = 0, pfl = 0, ptop = 0;
        int hTop = 0, hBot = lh0;
        int aMF = hzl * MF, bMF = (hzl - lh0) * MF;
        int ncell = 0, nspan = 0;
        int u0 = 0, uf0 = 0, ys0 = 0, yv0 = 0, ew0 = 0;
        cellLoop:
        for (int guard = 0; guard < 64; guard++) {
            int t1, ns2;
            if (sideX < sideZ) {
                t1 = sideX;
                ns2 = 0;
            } else {
                t1 = sideZ;
                ns2 = 1;
            }
            if (t1 > farT) {
                t1 = farT;
            }
            int t1s = t1 >> 4;
            int kf = -1;
            byte[] arr;
            int off, ctop, cfl;
            boolean inW;
            if ((mx | mz) >= 0 && mx < World.W && mz < World.D) {
                arr = wb;
                off = offW;
                ctop = wt[ci];
                cfl = wf[ci];
                inW = true;
            } else {
                arr = World.OCEAN;
                off = 0;
                ctop = World.SEA;
                cfl = 0;
                inW = false;
            }
            ncell++;
            // какие высоты мира видны сквозь открытые строки в этой клетке (с запасом в блок)
            int yHi = ((e + (aMF * (aMF > 0 ? t1s : t0s) >> 16)) >> 8) + 1;
            int yLo = ((e + (bMF * (bMF < 0 ? t1s : t0s) >> 16)) >> 8) - 1;
            if (yHi >= ctop) {
                yHi = ctop - 1;
            }
            if (yLo < 0) {
                yLo = 0;
            }
            if (yLo <= yHi) {
                boolean textured = t0 < texd;
                int fogI = -1;
                if (side >= 0) {
                    // 1) передние стенки (на входе в клетку, t0): ниже pfl предыдущий столбец сплошь твёрдый
                    int y = yLo < pfl ? pfl : yLo;
                    if (y <= yHi) {
                        boolean wInit = false;
                        boolean pw = parr == wb;
                        for (; y <= yHi; y++) {
                            int v = arr[off + y];
                            if (v == 0 || (wat && v == Blk.WATER)) {
                                continue;
                            }
                            int pv = parr[poff + y];
                            if (pv != 0 && (!wat || pv != Blk.WATER)) {
                                continue;
                            }
                            if (kn < 0) {
                                kn = t0 > NEAR ? (F << 20) / t0 : KN0;
                            }
                            int dy0 = (y << 8) - e;
                            int rb = hzl - (dy0 * kn >> 16);
                            if (rb <= hTop) {
                                break;
                            }
                            int ra = hzl - ((dy0 + 256) * kn >> 16);
                            if (ra >= hBot) {
                                continue;
                            }
                            int dd = ptop - y;
                            int lv = dd <= 0 ? 0 : dd <= SHALLOW ? 4 : 8;
                            if (pw) {
                                int j = poff + y;
                                lv += (lt[j >> 2] >> ((j & 3) << 1)) & 3;
                            }
                            lv = lvm[lv];
                            if (textured) {
                                if (!wInit) {
                                    wInit = true;
                                    if (side == 0) {
                                        uf0 = (z0 + (rz * (t0 >> 2) >> 18)) & 255;
                                        u0 = uf0 >> 5;
                                        if (sx > 0) {
                                            u0 = 7 - u0;
                                        }
                                    } else {
                                        uf0 = (x0 + (rx * (t0 >> 2) >> 18)) & 255;
                                        u0 = uf0 >> 5;
                                        if (sz < 0) {
                                            u0 = 7 - u0;
                                        }
                                    }
                                    ys0 = t0 * MF >> 12;
                                    yv0 = (e << 8) + hzl * ys0;
                                    ew0 = ((t0 >> 4) * MF >> 16) + 1;
                                }
                                boolean h = off + y == tg && inW;
                                if (on0 == 1 && !h) {
                                    int s = ra > hTop ? ra : hTop;
                                    int e2 = rb < hBot ? rb : hBot;
                                    if (s < e2) {
                                        nspan++;
                                        int p = base0 + s, pe = base0 + e2;
                                        int y16 = yv0 - s * ys0, st = ys0;
                                        final int[] tx = lvt[lv];
                                        int o = (v * 3 + side) * 64 + u0 * 8;
                                        int pe4 = pe - 3;
                                        while (p < pe4) {
                                            l[p] = tx[o + ((y16 >> 13) & 7)];
                                            y16 -= st;
                                            l[p + 1] = tx[o + ((y16 >> 13) & 7)];
                                            y16 -= st;
                                            l[p + 2] = tx[o + ((y16 >> 13) & 7)];
                                            y16 -= st;
                                            l[p + 3] = tx[o + ((y16 >> 13) & 7)];
                                            y16 -= st;
                                            p += 4;
                                        }
                                        while (p < pe) {
                                            l[p++] = tx[o + ((y16 >> 13) & 7)];
                                            y16 -= st;
                                        }
                                        if (s == hTop) {
                                            if (e2 == hBot) {
                                                on0 = 0;
                                                break cellLoop;
                                            }
                                            hTop = e2;
                                            aMF = (hzl - hTop) * MF;
                                        } else if (e2 == hBot) {
                                            hBot = s;
                                            bMF = (hzl - hBot) * MF;
                                        } else {
                                            oa0[0] = hTop;
                                            ob0[0] = s;
                                            oa0[1] = e2;
                                            ob0[1] = hBot;
                                            on0 = 2;
                                        }
                                    }
                                } else {
                                    if (on0 == 1) {
                                        oa0[0] = hTop;
                                        ob0[0] = hBot;
                                    }
                                    on = on0;
                                    mode = 1;
                                    tcur = lvt[lv];
                                    to = (v * 3 + side) * 64 + u0 * 8;
                                    ys = ys0;
                                    yv = yv0;
                                    ew = ew0;
                                    hl = h;
                                    hlCol = h && (uf0 < ew0 || uf0 >= 256 - ew0);
                                    span(ra, rb);
                                    on0 = on;
                                    if (on0 == 0) {
                                        break cellLoop;
                                    }
                                    int nt = oa0[0], nb = ob0[on0 - 1];
                                    if (nt != hTop) {
                                        hTop = nt;
                                        aMF = (hzl - hTop) * MF;
                                    }
                                    if (nb != hBot) {
                                        hBot = nb;
                                        bMF = (hzl - hBot) * MF;
                                    }
                                }
                            } else {
                                if (fogI < 0) {
                                    fogI = t0 > fog0 ? (t0 - fog0) * fm >> 16 : 0;
                                    if (fogI >= Tex.NF) {
                                        fogI = Tex.NF - 1;
                                    }
                                }
                                int c = flat[lv * Tex.FL + (v * 3 + side) * Tex.NF + fogI];
                                if (on0 == 1) {
                                    int s = ra > hTop ? ra : hTop;
                                    int e2 = rb < hBot ? rb : hBot;
                                    if (s < e2) {
                                        nspan++;
                                        int p = base0 + s, pe = base0 + e2;
                                        int pe4 = pe - 3;
                                        while (p < pe4) {
                                            l[p] = c;
                                            l[p + 1] = c;
                                            l[p + 2] = c;
                                            l[p + 3] = c;
                                            p += 4;
                                        }
                                        while (p < pe) {
                                            l[p++] = c;
                                        }
                                        if (s == hTop) {
                                            if (e2 == hBot) {
                                                on0 = 0;
                                                break cellLoop;
                                            }
                                            hTop = e2;
                                            aMF = (hzl - hTop) * MF;
                                        } else if (e2 == hBot) {
                                            hBot = s;
                                            bMF = (hzl - hBot) * MF;
                                        } else {
                                            oa0[0] = hTop;
                                            ob0[0] = s;
                                            oa0[1] = e2;
                                            ob0[1] = hBot;
                                            on0 = 2;
                                        }
                                    }
                                } else {
                                    on = on0;
                                    mode = 0;
                                    fc = c;
                                    span(ra, rb);
                                    on0 = on;
                                    if (on0 == 0) {
                                        break cellLoop;
                                    }
                                    int nt = oa0[0], nb = ob0[on0 - 1];
                                    if (nt != hTop) {
                                        hTop = nt;
                                        aMF = (hzl - hTop) * MF;
                                    }
                                    if (nb != hBot) {
                                        hBot = nb;
                                        bMF = (hzl - hBot) * MF;
                                    }
                                }
                            }
                        }
                    }
                }
                // жители этой клетки - за её передними стенками, перед её полом и потолком
                if (si < sn && sd[scol[si]] < t1) {
                    if (on0 == 1) {
                        oa0[0] = hTop;
                        ob0[0] = hBot;
                    }
                    on = on0;
                    while (si < sn && sd[scol[si]] < t1) {
                        sprite(col, scol[si++]);
                        if (on == 0) {
                            on0 = 0;
                            break cellLoop;
                        }
                    }
                    on0 = on;
                    int nt = oa0[0], nb = ob0[on0 - 1];
                    if (nt != hTop) {
                        hTop = nt;
                        aMF = (hzl - hTop) * MF;
                    }
                    if (nb != hBot) {
                        hBot = nb;
                        bMF = (hzl - hBot) * MF;
                    }
                }
                // 2) верх и низ блоков (в сплошном столбце выше глаз граней нет)
                if (cfl < ctop || (ctop << 8) <= e) {
                    int y = yLo < cfl - 1 ? cfl - 1 : yLo;
                    for (; y <= yHi; y++) {
                        int v = arr[off + y];
                        if (v == 0 || (wat && v == Blk.WATER)) {
                            continue;
                        }
                        int ra, rb, f, pl, dd, j;
                        boolean isFloor;
                        int y1 = (y + 1) << 8;
                        if (y1 <= e) {
                            if (y + 1 < ctop) {
                                int av = arr[off + y + 1];
                                if (av != 0 && (!wat || av != Blk.WATER)) {
                                    continue;
                                }
                            }
                            if (kn < 0) {
                                kn = t0 > NEAR ? (F << 20) / t0 : KN0;
                            }
                            rb = hzl - ((y1 - e) * kn >> 16);
                            if (rb <= hTop) {
                                y = eBlk;
                                continue;
                            }
                            if (kf < 0) {
                                kf = t1 > NEAR ? (F << 20) / t1 : KN0;
                            }
                            ra = hzl - ((y1 - e) * kf >> 16);
                            if (ra >= hBot || ra >= rb) {
                                continue;
                            }
                            f = Tex.FTOP;
                            pl = e - y1;
                            dd = ctop - y - 1;
                            j = y + 1 < World.H ? off + y + 1 : -1;
                            isFloor = true;
                        } else {
                            int y0 = y << 8;
                            if (y0 < e || y == 0) {
                                continue;
                            }
                            int bv = arr[off + y - 1];
                            if (bv != 0 && (!wat || bv != Blk.WATER)) {
                                continue;
                            }
                            if (kn < 0) {
                                kn = t0 > NEAR ? (F << 20) / t0 : KN0;
                            }
                            ra = hzl - ((y0 - e) * kn >> 16);
                            if (ra >= hBot) {
                                continue;
                            }
                            if (kf < 0) {
                                kf = t1 > NEAR ? (F << 20) / t1 : KN0;
                            }
                            rb = hzl - ((y0 - e) * kf >> 16);
                            if (rb <= hTop) {
                                break;
                            }
                            if (ra >= rb) {
                                continue;
                            }
                            f = Tex.FBOT;
                            pl = y0 - e;
                            dd = ctop - y + 1;
                            j = off + y - 1;
                            isFloor = false;
                        }
                        int lv = dd <= 0 ? 0 : dd <= SHALLOW ? 4 : 8;
                        if (inW && j >= 0) {
                            lv += (lt[j >> 2] >> ((j & 3) << 1)) & 3;
                        }
                        lv = lvm[lv];
                        if (textured) {
                            boolean h = off + y == tg && inW;
                            if (on0 == 1 && !h) {
                                int s = ra > hTop ? ra : hTop;
                                int e2 = rb < hBot ? rb : hBot;
                                if (s < e2) {
                                    nspan++;
                                    int p = base0 + s, pe = base0 + e2;
                                    final int[] tx = lvt[lv];
                                    int o = (v * 3 + f) * 64;
                                    int ha0 = pl * (16 * F) >> 8;
                                    int cl = t1 + 512;
                                    int lim = (cl << 8) + 255;
                                    if (isFloor) {
                                        int d = s - hzl;
                                        if (ha0 * rc[d] > lim) {
                                            int tc = cl >> 2;
                                            int colC = tx[o + (((z0 + (rz * tc >> 18)) >> 2) & 56) + (((x0 + (rx * tc >> 18)) >> 5) & 7)];
                                            do {
                                                l[p++] = colC;
                                                d++;
                                            } while (p < pe && ha0 * rc[d] > lim);
                                        }
                                        while (p < pe) {
                                            int t = ha0 * rc[d++] >> 10;
                                            l[p++] = tx[o + (((z0 + (rz * t >> 18)) >> 2) & 56) + (((x0 + (rx * t >> 18)) >> 5) & 7)];
                                        }
                                    } else {
                                        int d = hzl - s;
                                        if (ha0 * rc[d - (pe - p - 1)] <= lim) {
                                            while (p < pe) {
                                                int t = ha0 * rc[d--] >> 10;
                                                l[p++] = tx[o + (((z0 + (rz * t >> 18)) >> 2) & 56) + (((x0 + (rx * t >> 18)) >> 5) & 7)];
                                            }
                                        } else {
                                            while (p < pe && ha0 * rc[d] <= lim) {
                                                int t = ha0 * rc[d--] >> 10;
                                                l[p++] = tx[o + (((z0 + (rz * t >> 18)) >> 2) & 56) + (((x0 + (rx * t >> 18)) >> 5) & 7)];
                                            }
                                            if (p < pe) {
                                                int tc = cl >> 2;
                                                int colC = tx[o + (((z0 + (rz * tc >> 18)) >> 2) & 56) + (((x0 + (rx * tc >> 18)) >> 5) & 7)];
                                                while (p < pe) {
                                                    l[p++] = colC;
                                                }
                                            }
                                        }
                                    }
                                    if (s == hTop) {
                                        if (e2 == hBot) {
                                            on0 = 0;
                                            break cellLoop;
                                        }
                                        hTop = e2;
                                        aMF = (hzl - hTop) * MF;
                                    } else if (e2 == hBot) {
                                        hBot = s;
                                        bMF = (hzl - hBot) * MF;
                                    } else {
                                        oa0[0] = hTop;
                                        ob0[0] = s;
                                        oa0[1] = e2;
                                        ob0[1] = hBot;
                                        on0 = 2;
                                    }
                                }
                            } else {
                                if (on0 == 1) {
                                    oa0[0] = hTop;
                                    ob0[0] = hBot;
                                }
                                on = on0;
                                mode = 2;
                                flFloor = isFloor;
                                tcur = lvt[lv];
                                to = (v * 3 + f) * 64;
                                ha = pl * (16 * F) >> 8;
                                tcl = t1 + 512;
                                hl = h;
                                span(ra, rb);
                                on0 = on;
                                if (on0 == 0) {
                                    break cellLoop;
                                }
                                int nt = oa0[0], nb = ob0[on0 - 1];
                                if (nt != hTop) {
                                    hTop = nt;
                                    aMF = (hzl - hTop) * MF;
                                }
                                if (nb != hBot) {
                                    hBot = nb;
                                    bMF = (hzl - hBot) * MF;
                                }
                            }
                        } else {
                            if (fogI < 0) {
                                fogI = t0 > fog0 ? (t0 - fog0) * fm >> 16 : 0;
                                if (fogI >= Tex.NF) {
                                    fogI = Tex.NF - 1;
                                }
                            }
                            int c = flat[lv * Tex.FL + (v * 3 + f) * Tex.NF + fogI];
                            if (on0 == 1) {
                                int s = ra > hTop ? ra : hTop;
                                int e2 = rb < hBot ? rb : hBot;
                                if (s < e2) {
                                    nspan++;
                                    int p = base0 + s, pe = base0 + e2;
                                    int pe4 = pe - 3;
                                    while (p < pe4) {
                                        l[p] = c;
                                        l[p + 1] = c;
                                        l[p + 2] = c;
                                        l[p + 3] = c;
                                        p += 4;
                                    }
                                    while (p < pe) {
                                        l[p++] = c;
                                    }
                                    if (s == hTop) {
                                        if (e2 == hBot) {
                                            on0 = 0;
                                            break cellLoop;
                                        }
                                        hTop = e2;
                                        aMF = (hzl - hTop) * MF;
                                    } else if (e2 == hBot) {
                                        hBot = s;
                                        bMF = (hzl - hBot) * MF;
                                    } else {
                                        oa0[0] = hTop;
                                        ob0[0] = s;
                                        oa0[1] = e2;
                                        ob0[1] = hBot;
                                        on0 = 2;
                                    }
                                }
                            } else {
                                on = on0;
                                mode = 0;
                                fc = c;
                                span(ra, rb);
                                on0 = on;
                                if (on0 == 0) {
                                    break cellLoop;
                                }
                                int nt = oa0[0], nb = ob0[on0 - 1];
                                if (nt != hTop) {
                                    hTop = nt;
                                    aMF = (hzl - hTop) * MF;
                                }
                                if (nb != hBot) {
                                    hBot = nb;
                                    bMF = (hzl - hBot) * MF;
                                }
                            }
                        }
                    }
                }
            } else if (si < sn && sd[scol[si]] < t1) {
                if (on0 == 1) {
                    oa0[0] = hTop;
                    ob0[0] = hBot;
                }
                on = on0;
                while (si < sn && sd[scol[si]] < t1) {
                    sprite(col, scol[si++]);
                    if (on == 0) {
                        on0 = 0;
                        break cellLoop;
                    }
                }
                on0 = on;
                int nt = oa0[0], nb = ob0[on0 - 1];
                if (nt != hTop) {
                    hTop = nt;
                    aMF = (hzl - hTop) * MF;
                }
                if (nb != hBot) {
                    hBot = nb;
                    bMF = (hzl - hBot) * MF;
                }
            }
            if (t1 >= farT) {
                break;
            }
            // всё открытое - выше горизонта, а там выше самого высокого блока: дальше только небо
            if (hBot <= hzl && e + (bMF * t1s >> 16) >= maxY) {
                break;
            }
            parr = arr;
            poff = off;
            pfl = cfl;
            ptop = ctop;
            if (ns2 == 0) {
                mx += sx;
                ci += dciX;
                offW += doffX;
                sideX += dX;
            } else {
                mz += sz;
                ci += sz;
                offW += doffZ;
                sideZ += dZ;
            }
            side = ns2;
            t0 = t1;
            t0s = t1 > NEAR ? t1s : (NEAR >> 4);
            kn = kf;
        }
        // жители дальше, чем дошёл луч (над вершинами)
        if (on0 > 0 && si < sn) {
            if (on0 == 1) {
                oa0[0] = hTop;
                ob0[0] = hBot;
            }
            on = on0;
            while (on > 0 && si < sn) {
                sprite(col, scol[si++]);
            }
            on0 = on;
            if (on0 == 1) {
                hTop = oa0[0];
                hBot = ob0[0];
            }
        }
        cells += ncell;
        spans += nspan;
        // что осталось открытым - небо или туман
        if (on0 == 1) {
            System.arraycopy(skyRow, hTop, l, base0 + hTop, hBot - hTop);
        } else {
            for (int i = 0; i < on0; i++) {
                System.arraycopy(skyRow, oa0[i], l, base0 + oa0[i], ob0[i] - oa0[i]);
            }
        }
    }

    /** Столбец картинки жителя k: непрозрачные отрезки текстуры как куски стены на его глубине. */
    private void sprite(int col, int k) {
        int u = ((((col << 16) + 32768 - sl[k]) >> 8) * (sdu[k] >> 8)) >> 16;
        if (u < 0) {
            u = 0;
        } else if (u > 7) {
            u = 7;
        }
        int kk = skk[k], h = sh[k];
        ys = sys[k];
        yv = (ey << 8) + hz * ys;
        syb = sy[k];
        sm8 = sm[k];
        mode = 3;
        to = sf[k] * 64 + u;
        drew = false;
        int ro = (sf[k] * 8 + u) * 3;
        for (int r = 0; r < 3; r++) {
            int run = Tex.RUNS[ro + r];
            if (run == 0) {
                break;
            }
            sv0 = run & 255;
            sv1 = run >> 8;
            int ya = syb + (sv0 * h >> 3), yb = syb + (sv1 * h >> 3);
            int ra = hz - ((yb - ey) * kk >> 16);
            int rb = hz - ((ya - ey) * kk >> 16);
            if (ra < rb) {
                span(ra, rb);
                if (drew) {
                    seen |= 1 << smob[k];
                }
                if (on == 0) {
                    return;
                }
            }
        }
    }

    /**
     * Закрасить строки [ra, rb) текущего столбца там, где они ещё открыты, и вырезать их
     * из списка открытых. Способ заливки - в полях mode/fc/to/... (0 - цвет, 1 - стена, 2 - пол,
     * 3 - житель).
     */
    private void span(int ra, int rb) {
        final int[] a = oa, b = ob, l = lo;
        int n = on;
        spans++;
        for (int i = 0; i < n; i++) {
            int os = a[i], oe = b[i];
            if (oe <= ra) {
                continue;
            }
            if (os >= rb) {
                break;
            }
            int s = os > ra ? os : ra;
            int e = oe < rb ? oe : rb;
            int p = base + s, pe = base + e;
            if (mode == 0) {
                int c = fc;
                int pe4 = pe - 3;
                while (p < pe4) {
                    l[p] = c;
                    l[p + 1] = c;
                    l[p + 2] = c;
                    l[p + 3] = c;
                    p += 4;
                }
                while (p < pe) {
                    l[p++] = c;
                }
            } else if (mode == 1) {
                int y16 = yv - s * ys, st = ys;
                final int[] tx = tcur;
                int o = to;
                if (hlCol) {
                    while (p < pe) {
                        l[p++] = HL;
                    }
                } else if (!hl) {
                    int pe4 = pe - 3;
                    while (p < pe4) {
                        l[p] = tx[o + ((y16 >> 13) & 7)];
                        y16 -= st;
                        l[p + 1] = tx[o + ((y16 >> 13) & 7)];
                        y16 -= st;
                        l[p + 2] = tx[o + ((y16 >> 13) & 7)];
                        y16 -= st;
                        l[p + 3] = tx[o + ((y16 >> 13) & 7)];
                        y16 -= st;
                        p += 4;
                    }
                    while (p < pe) {
                        l[p++] = tx[o + ((y16 >> 13) & 7)];
                        y16 -= st;
                    }
                } else {
                    // рамка прицела: строки у верхнего и нижнего края блока; трещины слома
                    final byte[] ck = crk;
                    while (p < pe) {
                        int ti = o + ((y16 >> 13) & 7);
                        int c = tx[ti];
                        if (ck != null && ck[ti & 63] != 0) {
                            c = (c >> 2) & 0x3F3F3F;
                        }
                        int fr = y16 & 0xFFFF;
                        if (fr < st || fr > 0xFFFF - st) {
                            c = ((c >> 16) & 255) + ((c >> 8) & 255) > 400 ? HL_DARK : HL;
                        }
                        l[p++] = c;
                        y16 -= st;
                    }
                }
            } else if (mode == 2) {
                final int[] tx = tcur, rc = rec;
                int o = to, h = ha, cl = tcl, cx = crx, cz = crz, x0 = ex, z0 = ez, hzl = hz;
                boolean hi = hl;
                if (!hi) {
                    int lim = (cl << 8) + 255;
                    if (flFloor) {
                        int d = s - hzl;
                        if (h * rc[d] > lim) {
                            int tc = cl >> 2;
                            int colC = tx[o + (((z0 + (cz * tc >> 18)) >> 2) & 56) + (((x0 + (cx * tc >> 18)) >> 5) & 7)];
                            do {
                                l[p++] = colC;
                                d++;
                            } while (p < pe && h * rc[d] > lim);
                        }
                        while (p < pe) {
                            int t = h * rc[d++] >> 10;
                            l[p++] = tx[o + (((z0 + (cz * t >> 18)) >> 2) & 56) + (((x0 + (cx * t >> 18)) >> 5) & 7)];
                        }
                    } else {
                        int d = hzl - s;
                        if (h * rc[d - (pe - p - 1)] <= lim) {
                            while (p < pe) {
                                int t = h * rc[d--] >> 10;
                                l[p++] = tx[o + (((z0 + (cz * t >> 18)) >> 2) & 56) + (((x0 + (cx * t >> 18)) >> 5) & 7)];
                            }
                        } else {
                            while (p < pe && h * rc[d] <= lim) {
                                int t = h * rc[d--] >> 10;
                                l[p++] = tx[o + (((z0 + (cz * t >> 18)) >> 2) & 56) + (((x0 + (cx * t >> 18)) >> 5) & 7)];
                            }
                            if (p < pe) {
                                int tc = cl >> 2;
                                int colC = tx[o + (((z0 + (cz * tc >> 18)) >> 2) & 56) + (((x0 + (cx * tc >> 18)) >> 5) & 7)];
                                while (p < pe) {
                                    l[p++] = colC;
                                }
                            }
                        }
                    }
                } else {
                    // рамка прицела: ширина линии - след пикселя на полу (поперёк и вдоль взгляда)
                    final byte[] ck = crk;
                    for (int r = s; r < e; r++) {
                        int d = r - hzl;
                        if (d < 0) {
                            d = -d;
                        }
                        int t = h * rc[d] >> 8;
                        if (t > cl) {
                            t = cl;
                        }
                        int fw = ((t >> 4) * MF >> 16) + 1;
                        int dv = (t - (h * rc[d + 1] >> 8)) >> 4;
                        if (dv > fw) {
                            fw = dv;
                        }
                        t >>= 2;
                        int x = x0 + (cx * t >> 18), z = z0 + (cz * t >> 18);
                        int ti = (((z >> 5) & 7) << 3) + ((x >> 5) & 7);
                        int c = tx[o + ti];
                        if (ck != null && ck[ti] != 0) {
                            c = (c >> 2) & 0x3F3F3F;
                        }
                        int fx = x & 255, fz = z & 255;
                        if (fx < fw || fx >= 256 - fw || fz < fw || fz >= 256 - fw) {
                            c = ((c >> 16) & 255) + ((c >> 8) & 255) > 400 ? HL_DARK : HL;
                        }
                        l[p++] = c;
                    }
                }
            } else {
                // житель: строка текстуры по высоте мира, в пределах непрозрачного отрезка
                drew = true;
                final int[] sp = tex.spr;
                int y16 = yv - s * ys, st = ys, o = to, yb = syb, m8 = sm8, v0 = sv0, v1 = sv1 - 1;
                while (p < pe) {
                    int v = ((y16 >> 8) - yb) * m8 >> 16;
                    if (v < v0) {
                        v = v0;
                    } else if (v > v1) {
                        v = v1;
                    }
                    l[p++] = sp[o + ((7 - v) << 3)];
                    y16 -= st;
                }
            }
            // вырезать [s, e) из открытого отрезка i
            if (s == os) {
                if (e == oe) {
                    for (int k = i + 1; k < n; k++) {
                        a[k - 1] = a[k];
                        b[k - 1] = b[k];
                    }
                    n--;
                    i--;
                } else {
                    a[i] = e;
                }
            } else if (e == oe) {
                b[i] = s;
            } else {
                if (n < a.length) {
                    for (int k = n; k > i + 1; k--) {
                        a[k] = a[k - 1];
                        b[k] = b[k - 1];
                    }
                    a[i + 1] = e;
                    b[i + 1] = oe;
                    n++;
                }
                b[i] = s;
                i++;
            }
        }
        on = n;
    }

    // ------------------------------------------------------------------ небо

    /** Звёзды: направление (10 бит) и высота над горизонтом (биты 10..14) - постоянные. */
    private static final int[] STARS = new int[28];
    /** Облака: предвычисленные хеши (без Noise.hash на каждом кадре). */
    private static final int[] CLOUDS = new int[6];
    private int yawNow;

    static {
        for (int i = 0; i < STARS.length; i++) {
            STARS[i] = Noise.hash(i, 7, 99) & 0x7FFF;
        }
        for (int i = 0; i < CLOUDS.length; i++) {
            CLOUDS[i] = Noise.hash(i, 3, 41);
        }
    }

    /** Столбец экрана (крупные пиксели) для направления az; -1000 - за спиной. */
    private int azCol(int az) {
        int s = Mth.sin(az) >> 4, c = Mth.cos(az) >> 4, sy4 = sinY >> 4, cy4 = cosY >> 4;
        // направление в мире (sin az, cos az): вперёд и вбок относительно взгляда (12 бит дроби)
        int f = s * sy4 + c * cy4 >> 12;
        int l = s * cy4 - c * sy4 >> 12;
        if (f < 560) {
            return -1000;
        }
        return lw / 2 + l * F / f;
    }

    /** Солнце, луна, звёзды, облака, луч маяка - поверх неба. */
    private void skyDeco(Play p) {
        yawNow = p.yaw;
        int light = tex.light;
        int time = p.time;
        final int[] l = lo, sk = skyRow;
        final int lw0 = lw, lh0 = lh;
        // облака: 6 штук, медленно плывут (раньше светил - закрывают их)
        int cl = tex.cloud, cd = Tex.mul(cl, 200);
        int tOff = time / 20;
        for (int i = 0; i < 6; i++) {
            int h = CLOUDS[i];
            int az = ((h & 1023) + tOff) & 1023;
            int col = azCol(az);
            if (col <= -1000) {
                continue;
            }
            int half = 4 + ((h >>> 12) & 7);
            if (col + half < 0 || col - half >= lw0) {
                continue;
            }
            int row = hz - 14 - ((h >>> 16) & 15);
            if (row + 2 < 0 || row >= lh0) {
                continue;
            }
            for (int dy = 0; dy < 3; dy++) {
                int r = row + dy;
                if (r < 0 || r >= lh0) {
                    continue;
                }
                int in = dy == 0 ? 3 : dy == 1 ? 0 : 1;
                int c0 = col - half + in, c1 = col + half - in;
                if (c0 < 0) {
                    c0 = 0;
                }
                if (c1 >= lw0) {
                    c1 = lw0 - 1;
                }
                if (c0 > c1) {
                    continue;
                }
                int sr = sk[r];
                int mc = Tex.mix(sr, dy == 2 ? cd : cl, 200);
                int idx = c0 * lh0 + r;
                for (int c = c0; c <= c1; c++, idx += lh0) {
                    if (l[idx] == sr) {
                        l[idx] = mc;
                    }
                }
            }
        }
        // звёзды ночью
        if (light < 150) {
            int br = (150 - light) * 3;
            if (br > 256) {
                br = 256;
            }
            for (int i = 0; i < 28; i++) {
                int h = STARS[i];
                // за пределами ~±60 градусов от взгляда - не считать
                int d = ((h & 1023) - yawNow + 1536) & 1023;
                if (d > 170 && d < 854) {
                    continue;
                }
                int col = azCol(h & 1023);
                if (col >= 0 && col < lw0) {
                    int r = hz - 6 - ((h >>> 10) & 31);
                    if (r >= 0 && r < lh0) {
                        int idx = col * lh0 + r;
                        int sr = sk[r];
                        if (l[idx] == sr) {
                            l[idx] = br >= 256 ? 0xFFFFF0 : Tex.mix(sr, 0xFFFFF0, br);
                        }
                    }
                }
            }
        }
        // солнце: восход на востоке на середине рассвета, закат на западе на середине заката
        int day = Play.DAY;
        int ph = ((time - day * 62 / 64 + day) % day) * 512 / (day * 34 / 64);
        if (ph < 512) {
            int el = Mth.sin(ph) * 34 >> 16;
            int col = azCol(Mth.ANG / 4 + ph);
            if (col > -1000) {
                int core = el < 8 ? 0xFFB050 : 0xFFF4C0;
                disc(col, hz - el, core, 0xFFE080, 3);
            }
        }
        int pm = ((time - day * 32 / 64 + day) % day) * 512 / (day * 30 / 64);
        if (pm < 512) {
            int el = Mth.sin(pm) * 30 >> 16;
            int col = azCol(Mth.ANG / 4 + pm);
            if (col > -1000) {
                moon(col, hz - el);
            }
        }
        // луч зажжённого маяка: светлый столб в небе над чашей
        World wd = p.w;
        if (wd.bx >= 0 && wd.get(wd.bx, wd.by + 1, wd.bz) == Blk.FIRE) {
            int dx = (wd.bx << 8) + 128 - ex, dz = (wd.bz << 8) + 128 - ez;
            int f = (int) (((long) dx * sinY + (long) dz * cosY) >> 16);
            if (f > 64) {
                int lat = (int) (((long) dx * cosY - (long) dz * sinY) >> 16);
                int col = lw0 / 2 + lat * F / f;
                int half = 90 * F / f;
                if (half < 1) {
                    half = 1;
                }
                int top = hz - (((wd.by + 2) << 8) - ey) * F / f;
                if (top > lh0) {
                    top = lh0;
                }
                if (top > 0) {
                    int a = light < 150 ? 200 : 110;
                    int c0 = col - half - 1, c1 = col + half + 1;
                    if (c0 < 0) {
                        c0 = 0;
                    }
                    if (c1 >= lw0) {
                        c1 = lw0 - 1;
                    }
                    for (int c = c0; c <= c1; c++) {
                        int d = c < col ? col - c : c - col;
                        int al = d > half ? a / 3 : d == 0 ? a + 40 : a;
                        int baseC = c * lh0;
                        for (int r = 0; r < top; r++) {
                            int sr = sk[r];
                            if (l[baseC + r] == sr) {
                                l[baseC + r] = al >= 256 ? 0xFFF0B8 : Tex.mix(sr, 0xFFF0B8, al);
                            }
                        }
                    }
                }
            }
        }
    }

    /** Луна - серп: диск без сдвинутого диска тени. */
    private void moon(int col, int row) {
        final int lw0 = lw, lh0 = lh;
        if (col + 5 < 0 || col - 5 >= lw0 || row + 5 < 0 || row - 5 >= lh0) {
            return;
        }
        final int[] l = lo, sk = skyRow;
        for (int dy = -5; dy <= 5; dy++) {
            int r = row + dy;
            if (r < 0 || r >= lh0) {
                continue;
            }
            int sr = sk[r];
            int mh = Tex.mix(sr, 0x8090B0, 50);
            int dy2 = dy * dy, sy2 = (dy + 1) * (dy + 1);
            int dx0 = -5 < -col ? -col : -5;
            int dx1 = 5 > lw0 - 1 - col ? lw0 - 1 - col : 5;
            int idx = (col + dx0) * lh0 + r;
            for (int dx = dx0; dx <= dx1; dx++, idx += lh0) {
                int d = dx * dx + dy2;
                if (d <= 12) {
                    if ((dx + 2) * (dx + 2) + sy2 > 8 && l[idx] == sr) {
                        l[idx] = 0xE8ECF4;
                    }
                } else if (d <= 22 && l[idx] == sr) {
                    l[idx] = mh;
                }
            }
        }
    }

    /** Диск радиуса rad с ореолом. */
    private void disc(int col, int row, int core, int halo, int rad) {
        final int lw0 = lw, lh0 = lh;
        int lim = rad + 2;
        if (col + lim < 0 || col - lim >= lw0 || row + lim < 0 || row - lim >= lh0) {
            return;
        }
        final int[] l = lo, sk = skyRow;
        int r2 = rad * rad + rad, h2 = lim * lim;
        for (int dy = -lim; dy <= lim; dy++) {
            int r = row + dy;
            if (r < 0 || r >= lh0) {
                continue;
            }
            int sr = sk[r];
            int mh = Tex.mix(sr, halo, 90);
            int dy2 = dy * dy;
            int dx0 = -lim < -col ? -col : -lim;
            int dx1 = lim > lw0 - 1 - col ? lw0 - 1 - col : lim;
            int idx = (col + dx0) * lh0 + r;
            for (int dx = dx0; dx <= dx1; dx++, idx += lh0) {
                int d = dx * dx + dy2;
                if (d <= r2) {
                    if (l[idx] == sr) {
                        l[idx] = core;
                    }
                } else if (d <= h2 && l[idx] == sr) {
                    l[idx] = mh;
                }
            }
        }
    }

    // ------------------------------------------------------------------ поверх кадра

    /**
     * Растянуть кадр 3D вдвое в fb полосами по 4 строки:
     * 4 подряд лежащих int в столбце lo (16 Б, пол-линии L1 кэша ARM9) и 4 чётные строки fb
     * (ровно 4 way L1 кэша 16 КБ без вытеснения).
     */
    void expand() {
        final int[] f = fb, l = lo;
        final int lh0 = lh, lw0 = lw, sw0 = scrW, sw2 = sw0 * 2;
        for (int r = 0; r < lh0; r += 4) {
            int o0 = r * sw2;
            int o1 = o0 + sw2;
            int o2 = o1 + sw2;
            int o3 = o2 + sw2;
            int r0 = o0, r1 = o1, r2 = o2, r3 = o3;
            int q = r;
            for (int c = 0; c < lw0; c++) {
                int v0 = l[q], v1 = l[q + 1], v2 = l[q + 2], v3 = l[q + 3];
                f[o0] = v0;
                f[o0 + 1] = v0;
                f[o1] = v1;
                f[o1 + 1] = v1;
                f[o2] = v2;
                f[o2 + 1] = v2;
                f[o3] = v3;
                f[o3 + 1] = v3;
                o0 += 2;
                o1 += 2;
                o2 += 2;
                o3 += 2;
                q += lh0;
            }
            System.arraycopy(f, r0, f, r0 + sw0, sw0);
            System.arraycopy(f, r1, f, r1 + sw0, sw0);
            System.arraycopy(f, r2, f, r2 + sw0, sw0);
            System.arraycopy(f, r3, f, r3 + sw0, sw0);
        }
    }

    /** Частицы (крошки, пузыри) квадратиками 2x2 на экране, после растяжения. */
    void particles(Play p) {
        final int sw0 = scrW, vh0 = vh;
        for (int i = 0; i < Play.PN; i++) {
            if (p.ft[i] <= 0) {
                continue;
            }
            int dx = p.fx[i] - ex, dz = p.fz[i] - ez;
            int f = (int) (((long) dx * sinY + (long) dz * cosY) >> 16);
            if (f < 48) {
                continue;
            }
            int lat = (int) (((long) dx * cosY - (long) dz * sinY) >> 16);
            int sx = sw0 / 2 + lat * (2 * F) / f;
            int sy = 2 * hz - (p.fy[i] - ey) * (2 * F) / f;
            int sz = f < 400 ? 4 : f < 900 ? 3 : 2;
            int c = p.fc[i];
            for (int y = sy; y < sy + sz; y++) {
                if (y < 0 || y >= vh0) {
                    continue;
                }
                for (int x = sx; x < sx + sz; x++) {
                    if (x >= 0 && x < sw0) {
                        fb[y * sw0 + x] = c;
                    }
                }
            }
        }
    }

    /** Перекрестие в центре вида: белый крест с тёмной обводкой. */
    void crosshair() {
        final int[] f = fb;
        final int sw0 = scrW;
        int cy = (vh / 2) * sw0, cx = sw0 / 2;
        int rUp = cy - sw0 + cx, rDn = cy + sw0 + cx;
        for (int k = -4; k <= 4; k++) {
            int i0 = rUp + k, i1 = rDn + k;
            f[i0] = (f[i0] >> 2) & 0x3F3F3F;
            f[i1] = (f[i1] >> 2) & 0x3F3F3F;
            int row = cy + k * sw0 + cx;
            f[row - 1] = (f[row - 1] >> 2) & 0x3F3F3F;
            f[row + 1] = (f[row + 1] >> 2) & 0x3F3F3F;
        }
        int mid = cy + cx;
        for (int k = -3; k <= 3; k++) {
            f[mid + k] = 0xFFFFFF;
            f[mid + k * sw0] = 0xFFFFFF;
        }
    }

    /** Отпечаток кадра 3D (без панели и текста - они зависят от шрифта телефона). */
    String crc() {
        return games.Crc.text(games.Crc.ints(0xFFFFFFFF, lo, 0, lo.length), lo.length * 4);
    }
}
