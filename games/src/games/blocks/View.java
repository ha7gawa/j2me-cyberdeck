package games.blocks;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Рисование мира. Клетки лежат в запасном буфере 136x152 (17x19 клеток) и перерисовываются
 * ПО ОДНОЙ - только те, у которых изменилось «состояние» (блок, свет, соседи, кадр). Камера
 * перешла в соседнюю клетку - буфер сдвигается одним drawImage в второй буфер, дорисовывается
 * только новая полоса. Небо (градиент, светила, дальние горы и ближние холмы с параллаксом)
 * рисуется каждый кадр под миром; мир кладётся поверх отрезками столбцов, где нет неба.
 * Надписи - только картинками (Txt): в кадре игры нет ни одного drawString.
 */
final class View {
    static final int SW = 128, SH = 160;
    /** Высота окна мира над панелью. */
    static final int VH = 140;
    static final int BW = 17, BH = 19;
    static final int TL = Graphics.TOP | Graphics.LEFT;
    static final int HOT_Y = 141, SLOT = 18;
    /** Отрезков мира в столбце буфера - не больше половины строк. */
    private static final int RUNS = 10;
    /** Горизонт (верх земли в среднем) в пикселях мира - по нему ставятся горы. */
    private static final int HORIZON = (Gen.BASE + 1) * 8;
    private static final int FAR_H = 44, NEAR_H = 24, OV = 48;

    final Art art;
    private Image buf, buf2;
    private Graphics bg, bg2;
    /** Что нарисовано в клетке буфера (i*BH + j); -1 - ничего, 0 - небо (не рисуется). */
    private final int[] st = new int[BW * BH], tmp = new int[BW * BH];
    /** Блоки окна с рамкой в клетку: (BW+2) x (BH+2), по столбцам. */
    private final byte[] bid = new byte[(BW + 2) * (BH + 2)];

    int camX, camY;
    private int bx = -9999, by;
    private int kVer = -1, kSky = -1, kPx, kPy, kAnim = -1, kGlow, kLight = -1, animN;
    /** Сколько раз обновлялся буфер и сколько клеток перерисовано всего (для тестов и самопроверки). */
    int renders, tiles;

    /** Отрезки мира по столбцам буфера: строки [runA, runB). */
    private final int[] runA = new int[BW * RUNS], runB = new int[BW * RUNS], runN = new int[BW];
    private boolean anySky;
    /** Накладные блоки на фоне неба: рисуются поверх неба каждый кадр. */
    private final int[] ovX = new int[OV], ovY = new int[OV];
    private final Image[] ovI = new Image[OV];
    private int ovN;

    /** Небо: полосы градиента, горы. */
    private final int[] band = new int[14];
    private int kBand = -1, kHill = -1;
    private Image farI, nearI;
    private int farC, nearC;
    private final int[] stars = new int[40];

    /** Панель внизу - готовая картинка; перерисовывается, только если изменились слоты. */
    private Image hotI;
    private Graphics hotG;
    private final int[] kHot = new int[Play.HOT * 2 + 1];
    /** Показывать подсказку над панелью (в меню - нет). */
    boolean toast = true;
    /** Шаг мелкой анимации (мерцание блоков, звёзды, луч маяка); двигает игра, а не время. */
    int animStep;

    View(Art art) {
        this.art = art;
        buf = Image.createImage(BW * 8, BH * 8);
        bg = buf.getGraphics();
        buf2 = Image.createImage(BW * 8, BH * 8);
        bg2 = buf2.getGraphics();
        Rng r = new Rng(77);
        for (int i = 0; i < stars.length; i += 2) {
            stars[i] = r.next(256);
            stars[i + 1] = r.next(48);
        }
        hotI = Image.createImage(SW, SH - VH);
        hotG = hotI.getGraphics();
        kHot[0] = -1;
    }

    /** Камера: игрок в центре окна, но не за краями мира. */
    void camera(Play p) {
        camX = p.camX();
        camY = p.camY();
    }

    /** Кадр игры: небо, мир, существа, частицы, прицел, панель. */
    void draw(Graphics g, Play p) {
        camera(p);
        int sky = p.skyLevel();
        update(p, sky);
        int ox = camX & 7, oy = camY & 7;
        g.setClip(0, 0, SW, VH);
        if (anySky) {
            sky(g, p, sky);
            // мир отрезками; соседние столбцы с одинаковыми отрезками - одним прямоугольником
            for (int i = 0; i < BW; ) {
                int k = i + 1;
                while (k < BW && same(i, k)) {
                    k++;
                }
                int x0 = i * 8 - ox, x1 = k * 8 - ox;
                if (x0 < 0) {
                    x0 = 0;
                }
                if (x1 > SW) {
                    x1 = SW;
                }
                for (int r = 0; r < runN[i]; r++) {
                    int y0 = runA[i * RUNS + r] * 8 - oy, y1 = runB[i * RUNS + r] * 8 - oy;
                    if (y0 < 0) {
                        y0 = 0;
                    }
                    if (y1 > VH) {
                        y1 = VH;
                    }
                    if (x1 > x0 && y1 > y0) {
                        g.setClip(x0, y0, x1 - x0, y1 - y0);
                        g.drawImage(buf, -ox, -oy, TL);
                    }
                }
                i = k;
            }
            g.setClip(0, 0, SW, VH);
            for (int i = 0; i < ovN; i++) {
                g.drawImage(ovI[i], ovX[i] - ox, ovY[i] - oy, TL);
            }
            beam(g, p);
        } else {
            g.drawImage(buf, -ox, -oy, TL);
        }
        // существа
        int fr = (p.time >> 2) & 1;
        for (int i = 0; i < Play.MOBS; i++) {
            Body m = p.mobs[i];
            if (m.alive) {
                Image im = i < Play.SHADOWS ? art.shade[fr] : art.crawler[m.x < p.p.x ? 0 : 1][fr];
                g.drawImage(im, (m.x >> 4) - camX - 1, (m.y >> 4) - camY - 1, TL);
            }
        }
        // игрок
        int hf = p.p.vx != 0 && p.p.onGround ? (p.walkStep >> 2) & 1 : 0;
        boolean blink = p.hurtCd > 0 && (p.hurtCd & 2) != 0;
        if (!blink) {
            int gear = (p.inv[Blocks.HELMET] > 0 ? 1 : 0) | (p.inv[Blocks.ARMOR] > 0 ? 2 : 0);
            g.drawImage(art.hero[gear][p.facing < 0 ? 1 : 0][hf], (p.p.x >> 4) - camX - 1, (p.p.y >> 4) - camY, TL);
        }
        particles(g, p);
        cursor(g, p);
        g.setClip(0, 0, SW, SH);
        hud(g, p);
    }

    private boolean same(int a, int b) {
        int n = runN[a];
        if (runN[b] != n) {
            return false;
        }
        for (int r = 0; r < n; r++) {
            if (runA[a * RUNS + r] != runA[b * RUNS + r] || runB[a * RUNS + r] != runB[b * RUNS + r]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Отпечаток всего, что видно в кадре игры: если он не изменился, кадр не рисуется вовсе.
     * Анимация входит, только если на экране есть что анимировать (мерцающие блоки, звёзды,
     * луч маяка); солнце - только если видно небо (сдвигается раз в ~3 с).
     */
    int stamp(Play p) {
        int h = p.p.x >> 4;
        h = h * 31 + (p.p.y >> 4);
        h = h * 31 + p.facing * 8 + p.aim;
        h = h * 31 + (p.p.vx != 0 && p.p.onGround ? (p.walkStep >> 2) & 1 : 2);
        h = h * 31 + (p.hurtCd > 0 && (p.hurtCd & 2) != 0 ? 1 : 0);
        h = h * 31 + (p.digNeed > 0 && p.digProg > 0 ? p.digX * 1024 + p.digY * 8 + p.digProg * 4 / p.digNeed : -1);
        h = h * 31 + p.w.version;
        h = h * 31 + p.hp * 64 + p.heat * 30 / Play.HEAT_MAX;
        h = h * 31 + (p.heat >= Play.HEAT_MAX ? p.time & 4 : 0) + (p.questFlash > 0 ? 8 + (p.questFlash & 4) * 4 : 0);
        h = h * 31 + (p.msgT > 0 ? p.msgSeq : -1);
        h = h * 31 + p.sel * 4096 + p.invSeq;
        h = h * 31 + p.skyLevel() + (anySky ? p.phase() * 8 : 0);
        for (int i = 0; i < Play.MOBS; i++) {
            Body m = p.mobs[i];
            if (m.alive) {
                h = h * 31 + (m.x >> 4) * 512 + (m.y >> 4) + ((p.time >> 2) & 1) * 0x100000;
            }
        }
        if (p.fx.alive > 0) {
            h = h * 31 + p.time;
        }
        if (animN > 0 || (anySky && (kSky <= 4 || p.beaconX >= 0))) {
            h = h * 31 + animStep;
        }
        return h;
    }

    // ---------------------------------------------------------------- буфер клеток

    /** Обновить буфер: сдвиг по камере и перерисовка изменившихся клеток. */
    private void update(Play p, int sky) {
        World w = p.w;
        int tx0 = camX >> 3, ty0 = camY >> 3;
        boolean moved = tx0 != bx || ty0 != by;
        if (moved) {
            shift(tx0, ty0);
        }
        Light l = p.lit();
        int pcx = p.p.col();
        int pcy = (p.p.y + p.p.bh / 2) >> 7;
        int anim = animStep & 1;
        int glow = p.glow();
        if (moved || w.version != kVer || sky != kSky || pcx != kPx || pcy != kPy || glow != kGlow
                || l.computes != kLight || (anim != kAnim && animN > 0)) {
            kVer = w.version;
            kSky = sky;
            kPx = pcx;
            kPy = pcy;
            kAnim = anim;
            kGlow = glow;
            kLight = l.computes;
            refresh(p, l, tx0, ty0, pcx, pcy, anim, glow);
        }
    }

    /** Камера сдвинулась на целые клетки: перенести готовое, остальное пометить пустым. */
    private void shift(int tx0, int ty0) {
        int dx = tx0 - bx, dy = ty0 - by;
        if (bx == -9999 || dx >= BW || -dx >= BW || dy >= BH || -dy >= BH) {
            for (int i = 0; i < st.length; i++) {
                st[i] = -1;
            }
        } else {
            bg2.drawImage(buf, -dx * 8, -dy * 8, TL);
            Image ti = buf;
            buf = buf2;
            buf2 = ti;
            Graphics tg = bg;
            bg = bg2;
            bg2 = tg;
            for (int i = 0; i < BW; i++) {
                int si = i + dx;
                for (int j = 0; j < BH; j++) {
                    int sj = j + dy;
                    tmp[i * BH + j] = si >= 0 && si < BW && sj >= 0 && sj < BH ? st[si * BH + sj] : -1;
                }
            }
            System.arraycopy(tmp, 0, st, 0, st.length);
        }
        bx = tx0;
        by = ty0;
    }

    /** Состояния всех клеток окна; изменившиеся - перерисовать. Заодно отрезки и накладные на небе. */
    private void refresh(Play p, Light lt, int tx0, int ty0, int pcx, int pcy, int anim, int glow) {
        World w = p.w;
        byte[] t = w.t;
        int h = w.h, ww = w.w;
        // блоки окна с рамкой: одна выборка на клетку, соседи потом - из массива
        int k = 0;
        for (int i = -1; i <= BW; i++) {
            int x = tx0 + i;
            boolean in = x >= 0 && x < ww;
            int base = x * h;
            for (int j = -1; j <= BH; j++, k++) {
                int y = ty0 + j;
                bid[k] = (byte) (!in || y >= h ? Blocks.BEDROCK : y < 0 ? Blocks.AIR : t[base + y]);
            }
        }
        byte[] lv = lt.lv;
        int lrh = lt.rh;
        byte[] op = Blocks.OPAQUE;
        Graphics g = bg;
        int drawn = 0;
        anySky = false;
        ovN = 0;
        animN = 0;
        int hot = h - Play.HOT_ROWS;
        for (int i = 0; i < BW; i++) {
            int x = tx0 + i;
            int sf = x >= 0 && x < ww ? w.surf[x] : 0;
            int li = x - lt.x0;
            boolean lin = li >= 0 && li < lt.rw;
            int lbase = li * lrh - lt.y0;
            int adx = x - pcx;
            if (adx < 0) {
                adx = -adx;
            }
            int c = (i + 1) * (BH + 2) + 1;
            int rn = 0;
            boolean inRun = false;
            for (int j = 0; j < BH; j++, c++) {
                int y = ty0 + j;
                int b = bid[c];
                int s;
                boolean bgTile = b == Blocks.AIR || Blocks.OVERLAY[b] != 0;
                if (bgTile && y < sf) {
                    s = 0;
                } else {
                    int l = 0;
                    int lj = y - lt.y0;
                    if (lin && lj >= 0 && lj < lrh) {
                        l = lv[lbase + y];
                    }
                    int ady = y - pcy;
                    int d = adx + (ady < 0 ? -ady : ady);
                    if (d < glow && glow - d > l) {
                        l = glow - d;
                    }
                    int mask = op[bid[c - 1]] | op[bid[c + 1]] << 1 | op[bid[c - BH - 2]] << 2 | op[bid[c + BH + 2]] << 3;
                    int v;
                    if (Blocks.ANIM[b] != 0) {
                        v = anim;
                        animN++;
                    } else {
                        v = ((x * 0x2C1B3C6D) ^ (y * 0x297A2D39)) >>> 31;
                    }
                    int band = bgTile ? (y >= hot ? 2 : y - sf < 10 ? 0 : 1) : 0;
                    s = 1 + (b | l << 5 | mask << 8 | v << 12 | band << 13);
                }
                if (s != 0) {
                    if (!inRun) {
                        runA[i * RUNS + rn] = j;
                        inRun = true;
                    }
                    if (st[i * BH + j] != s) {
                        tile(g, i * 8, j * 8, s - 1);
                        st[i * BH + j] = s;
                        drawn++;
                    }
                } else {
                    if (inRun) {
                        runB[i * RUNS + rn] = j;
                        rn++;
                        inRun = false;
                    }
                    anySky = true;
                    st[i * BH + j] = 0;
                    if (b != Blocks.AIR && ovN < OV) {
                        // накладной блок на фоне неба (факел, лестница, стекло): поверх неба
                        int l = 0;
                        int lj = y - lt.y0;
                        if (lin && lj >= 0 && lj < lrh) {
                            l = lv[lbase + y];
                        }
                        int lb = Blocks.BRIGHT[b] != 0 ? 7 : l < 1 ? 1 : l;
                        if (Blocks.ANIM[b] != 0) {
                            animN++;
                        }
                        ovI[ovN] = (Blocks.ANIM[b] != 0 && anim != 0 ? art.alt : art.blk)[b][lb];
                        ovX[ovN] = i * 8;
                        ovY[ovN] = j * 8;
                        ovN++;
                    }
                }
            }
            if (inRun) {
                runB[i * RUNS + rn] = BH;
                rn++;
            }
            runN[i] = rn;
        }
        if (drawn > 0) {
            renders++;
            tiles += drawn;
        }
    }

    /** Нарисовать клетку буфера по её состоянию s (без +1). */
    private void tile(Graphics g, int px, int py, int s) {
        int b = s & 31;
        int l = (s >> 5) & 7;
        int mask = (s >> 8) & 15;
        int v = (s >> 12) & 1;
        Image[][] set = v != 0 ? art.alt : art.blk;
        if (b == Blocks.AIR || Blocks.OVERLAY[b] != 0) {
            if (l == 0) {
                g.setColor(0);
                g.fillRect(px, py, 8, 8);
            } else {
                g.drawImage(art.wall[(s >> 13) & 3][l], px, py, TL);
                if (mask != 0) {
                    // тень у стыка с блоком: свод, пол, стены
                    g.setColor(art.ao[l]);
                    if ((mask & 1) != 0) {
                        g.fillRect(px, py, 8, 2);
                    }
                    if ((mask & 2) != 0) {
                        g.fillRect(px, py + 7, 8, 1);
                    }
                    if ((mask & 4) != 0) {
                        g.fillRect(px, py, 1, 8);
                    }
                    if ((mask & 8) != 0) {
                        g.fillRect(px + 7, py, 1, 8);
                    }
                }
            }
            if (b != Blocks.AIR) {
                int lb = Blocks.BRIGHT[b] != 0 ? 7 : l;
                if (lb > 0) {
                    g.drawImage(set[b][lb], px, py, TL);
                }
            }
        } else {
            int lb = Blocks.BRIGHT[b] != 0 ? 7 : l;
            if (lb == 0) {
                g.setColor(0);
                g.fillRect(px, py, 8, 8);
            } else {
                g.drawImage(set[b][lb], px, py, TL);
                if (Blocks.OPAQUE[b] != 0) {
                    // открытые грани: светлая кромка сверху и слева, тень снизу и справа
                    if ((mask & 1) == 0 && b != Blocks.GRASS) {
                        g.setColor(art.rim[b][lb]);
                        g.fillRect(px, py, 8, 1);
                    }
                    if ((mask & 4) == 0) {
                        g.setColor(art.rim[b][lb]);
                        g.fillRect(px, py, 1, 8);
                    }
                    if ((mask & 2) == 0) {
                        g.setColor(art.edge[b][lb]);
                        g.fillRect(px, py + 7, 8, 1);
                    }
                    if ((mask & 8) == 0) {
                        g.setColor(art.edge[b][lb]);
                        g.fillRect(px + 7, py, 1, 8);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- небо

    /** Цвет неба по уровню света неба 3..7 (для совместимости и для полос). */
    static int skyColor(int sky) {
        int f = (sky - 3) * 256 / 4;
        if (f < 0) {
            f = 0;
        }
        return Art.lerp(0x0C1230, 0x7EC0EE, f);
    }

    private void sky(Graphics g, Play p, int sky) {
        int ph = p.phase();
        boolean dusk = (ph >= 42 && ph < 60) || ph >= 88;
        int key = sky * 2 + (dusk ? 1 : 0);
        if (key != kBand) {
            kBand = key;
            int f = (sky - 3) * 64;
            int top = Art.lerp(0x050818, 0x3E7CD0, f);
            int hor = Art.lerp(0x1A2650, 0xB0DCF4, f);
            if (dusk) {
                hor = Art.lerp(hor, 0xF09A58, 150);
            }
            for (int k = 0; k < band.length; k++) {
                band[k] = Art.lerp(top, hor, k * 256 / (band.length - 1));
            }
        }
        for (int k = 0; k < band.length; k++) {
            g.setColor(band[k]);
            g.fillRect(0, k * 10, SW, 10);
        }
        if (sky <= 4) {
            g.setColor(sky <= 3 ? 0xE8E8FF : 0x8890B8);
            int sh = (camX >> 4) & 255;
            int tw = animStep >> 2;
            for (int i = 0; i < stars.length; i += 2) {
                if (((i + tw) & 15) != 0) {
                    int x = (stars[i] - sh) & 255;
                    if (x < SW) {
                        g.fillRect(x, stars[i + 1], 1, 1);
                    }
                }
            }
        }
        if (ph < 58) {
            int x = 4 + ph * 116 / 58;
            int dx = x - 62;
            g.drawImage(art.sun, x - 6, 6 + dx * dx / 120, TL);
        } else {
            int x = 4 + (ph - 58) * 116 / 42;
            int dx = x - 62;
            g.drawImage(art.moon, x - 4, 10 + dx * dx / 120, TL);
        }
        hills(sky);
        int hy = HORIZON - camY;
        int fy = 60 + ((hy - 60) >> 2);
        int ny = 74 + ((hy - 74) >> 1);
        if (fy - FAR_H < VH) {
            int o = -((camX >> 2) & 127);
            g.drawImage(farI, o, fy - FAR_H, TL);
            g.drawImage(farI, o + 128, fy - FAR_H, TL);
            g.setColor(farC);
            g.fillRect(0, fy, SW, VH - fy);
        }
        if (ny - NEAR_H < VH) {
            int o = -((camX >> 1) & 127);
            g.drawImage(nearI, o, ny - NEAR_H, TL);
            g.drawImage(nearI, o + 128, ny - NEAR_H, TL);
            g.setColor(nearC);
            g.fillRect(0, ny, SW, VH - ny);
        }
    }

    /** Картинки гор и холмов под свет неба (пересоздаются только при смене уровня неба). */
    private void hills(int sky) {
        if (kHill == sky) {
            return;
        }
        kHill = sky;
        int f = (sky - 3) * 64;
        farC = Art.lerp(0x182038, 0x8AA2C6, f);
        nearC = Art.lerp(0x0E2018, 0x447A42, f);
        farI = strip(art.far, FAR_H, farC, Art.lerp(farC, 0xFFFFFF, 40), Art.lerp(0x5A6480, 0xF0F6FF, f), 33);
        nearI = strip(art.near, NEAR_H, nearC, Art.lerp(nearC, 0x8CC870, 90), 0, 0);
    }

    /** Силуэт хребта: столбцы высотой prof[x], верхний пиксель светлее; выше snow - шапка цвета sc. */
    private static Image strip(int[] prof, int hh, int c, int top, int sc, int snow) {
        int[] px = new int[128 * hh];
        int cc = 0xFF000000 | c, ct = 0xFF000000 | top, cs = 0xFF000000 | sc;
        for (int x = 0; x < 128; x++) {
            int h = prof[x];
            if (h > hh) {
                h = hh;
            }
            int y0 = hh - h;
            for (int y = y0; y < hh; y++) {
                px[y * 128 + x] = cc;
            }
            px[y0 * 128 + x] = ct;
            for (int y = y0; snow > 0 && y < y0 + (h - snow) && y < hh; y++) {
                px[y * 128 + x] = cs;
            }
        }
        return Image.createRGBImage(px, 128, hh, true);
    }

    /** Луч горящего маяка в небо. */
    private void beam(Graphics g, Play p) {
        int bxx = p.beaconX;
        if (bxx < 0 || p.w.skyH[bxx] <= p.beaconY) {
            return;
        }
        int sx = bxx * 8 - camX + 3;
        int sy = p.beaconY * 8 - camY;
        if (sx < -2 || sx > SW || sy < 0) {
            return;
        }
        int pulse = animStep & 1;
        g.setColor(pulse == 0 ? 0x80E8F8 : 0x60C8E8);
        g.fillRect(sx - 1, 0, 1, sy);
        g.fillRect(sx + 2, 0, 1, sy);
        g.setColor(pulse == 0 ? 0xFFFFFF : 0xD0FCFF);
        g.fillRect(sx, 0, 2, sy);
    }

    // ---------------------------------------------------------------- частицы и прицел

    private void particles(Graphics g, Play p) {
        Fx f = p.fx;
        if (f.alive == 0) {
            return;
        }
        for (int i = 0; i < Fx.N; i++) {
            int life = f.life[i];
            if (life == 0) {
                continue;
            }
            int x = (f.x[i] >> 4) - camX, y = (f.y[i] >> 4) - camY;
            int c;
            int k = f.kind[i];
            if (k == Fx.DEBRIS) {
                int b = f.blk[i];
                c = (i & 1) == 0 ? art.rim[b][7] : (i & 2) == 0 ? art.base[b] : art.dark[b];
            } else if (k == Fx.SPARK) {
                c = life > 8 ? 0xFFE070 : life > 4 ? 0xFF9030 : 0xB03818;
            } else {
                c = f.blk[i] == 0 ? (life > 6 ? 0x8A60C0 : 0x4A3468) : (life > 6 ? 0xC8C0D0 : 0x6A6470);
            }
            g.setColor(c);
            int s = k == Fx.DEBRIS && life > 4 ? 2 : 1;
            g.fillRect(x, y, s, s);
        }
    }

    /** Рамка прицела и трещины копания. */
    private void cursor(Graphics g, Play p) {
        p.findTarget();
        int sx = p.tgtX * 8 - camX;
        int sy = p.tgtY * 8 - camY;
        boolean solid = p.w.get(p.tgtX, p.tgtY) != Blocks.AIR;
        g.setColor(solid ? 0xFFE060 : 0xA0A0A0);
        g.drawRect(sx, sy, 7, 7);
        if (p.digX == p.tgtX && p.digY == p.tgtY && p.digNeed > 0 && p.digProg > 0) {
            int stg = p.digProg * 4 / p.digNeed;
            g.setColor(0x101010);
            g.drawLine(sx + 2, sy + 1, sx + 4, sy + 4);
            if (stg >= 1) {
                g.drawLine(sx + 4, sy + 4, sx + 6, sy + 3);
            }
            if (stg >= 2) {
                g.drawLine(sx + 4, sy + 4, sx + 3, sy + 6);
            }
            if (stg >= 3) {
                g.drawLine(sx + 1, sy + 5, sx + 3, sy + 6);
                g.drawLine(sx + 5, sy + 1, sx + 6, sy + 2);
            }
        }
    }

    // ---------------------------------------------------------------- панель и надписи

    void hud(Graphics g, Play p) {
        for (int i = 0; i < 5; i++) {
            int v = p.hp - i * 2;
            g.drawImage(v >= 2 ? art.heart : v == 1 ? art.heartHalf : art.heartEmpty, 2 + i * 8, 2, TL);
        }
        if (p.heat > 0) {
            // полоска жара; на пределе мигает
            g.drawImage(art.iHeat, 2, 10, TL);
            g.setColor(0x201010);
            g.fillRect(10, 12, 32, 4);
            int wv = p.heat * 30 / Play.HEAT_MAX;
            g.setColor(p.heat >= Play.HEAT_MAX && (p.time & 4) != 0 ? 0xFFF080 : wv > 20 ? 0xFF4020 : 0xFF9030);
            g.fillRect(11, 13, wv, 2);
        }
        if (p.questFlash > 0 && (p.questFlash & 4) != 0) {
            g.drawImage(art.iQuest, 44, 1, TL);
        }
        // время суток и глубина
        g.drawImage(p.skyLevel() >= 5 ? art.iSun : art.iMoon, SW - 9, 2, TL);
        int depth = p.depth();
        if (depth > 0) {
            g.drawImage(art.iDepth, SW - 18, 2, TL);
            Txt.num(g, depth, SW - 19, 0, true, p.p.feet() >= p.w.h - Play.HOT_ROWS ? 0xFF8060 : Txt.WHITE);
        }
        hotbar(g, p);
        if (toast && p.msgT > 0 && p.msg != null) {
            int y = VH - Txt.FH - 1;
            if (p.msg2 != null) {
                Txt.draw(g, p.msg2, SW / 2, y, Txt.CENTER, 0xFFB0A0, 2);
                y -= Txt.FH;
            }
            Txt.draw(g, p.msg, SW / 2, y, Txt.CENTER, 0xFFF0A0, 2);
        }
    }

    void hotbar(Graphics g, Play p) {
        boolean dirty = kHot[0] != p.sel;
        for (int i = 0; i < Play.HOT && !dirty; i++) {
            int id = p.hot[i];
            dirty = kHot[1 + i * 2] != id || kHot[2 + i * 2] != (id == 0 ? 0 : p.inv[id]);
        }
        if (dirty) {
            kHot[0] = p.sel;
            for (int i = 0; i < Play.HOT; i++) {
                int id = p.hot[i];
                kHot[1 + i * 2] = id;
                kHot[2 + i * 2] = id == 0 ? 0 : p.inv[id];
            }
            paintHotbar(hotG, p);
        }
        g.drawImage(hotI, 0, VH, TL);
    }

    private void paintHotbar(Graphics g, Play p) {
        g.setColor(0x16191E);
        g.fillRect(0, 0, SW, SH - VH);
        g.setColor(0x3A424E);
        g.fillRect(0, 0, SW, 1);
        for (int i = 0; i < Play.HOT; i++) {
            int x = 1 + i * SLOT;
            int y = HOT_Y - VH;
            boolean selected = i == p.sel;
            g.setColor(selected ? 0x3E4C5E : 0x2A3038);
            g.fillRect(x, y, SLOT - 1, SLOT - 1);
            g.setColor(0x48505C);
            g.fillRect(x, y, SLOT - 1, 1);
            g.fillRect(x, y, 1, SLOT - 1);
            g.setColor(0x1A1E24);
            g.fillRect(x, y + SLOT - 2, SLOT - 1, 1);
            g.fillRect(x + SLOT - 2, y, 1, SLOT - 1);
            int id = p.hot[i];
            if (id != 0) {
                g.drawImage(art.icon[id], x, y, TL);
                int n = p.inv[id];
                if (n == 0) {
                    // кончилось: затенить сеткой
                    g.setColor(0x2A3038);
                    for (int k = 0; k < 16; k += 2) {
                        g.fillRect(x, y + k, 16, 1);
                    }
                } else if (n > 1) {
                    Txt.num(g, n, x + SLOT - 1, y + SLOT - Txt.FH + 1, true, Txt.WHITE);
                }
            }
            if (selected) {
                g.setColor(0xFFD040);
                g.drawRect(x - 1, y - 1, SLOT, SLOT);
                g.setColor(0xA08020);
                g.drawRect(x, y, SLOT - 2, SLOT - 2);
            }
        }
    }

    /** Строка числа (для старых мест - не в кадре). */
    static String num(int n) {
        return String.valueOf(n);
    }
}
