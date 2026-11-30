package games.rogue;

/**
 * Кадр «Подземелья» - массив точек 128x160, который в конце выводится одним drawRGB. Здесь всё
 * рисование игрового поля: клетки с освещением, вещи, чудища, герой, анимация (пламя факелов,
 * жар, вспышки ударов, числа урона, искры, молнии), строка состояния.
 *
 * Клетки копируются System.arraycopy по 8 точек; поле целиком собирается только после хода.
 * Между ходами (анимация) перерисовываются лишь «грязные» клетки: факелы, жар и клетки, которые
 * задели эффекты в прошлом кадре.
 */
final class View {
    static final int W = 128, H = 160, ST_H = 16;

    final int[] fb = new int[W * H];

    // картинки: [картинка][освещённость][64 точки]
    private int[][][] tiles;
    private int theme = -1;
    final int[][][] spr = new int[Art.COUNT][][];
    private final int[][][] pot = new int[6][][], ring = new int[5][][];
    final int[][] hero = new int[4][];
    private final int[][] flame = new int[3][];

    // раскладка поля
    int msgH, rows, cols, mapX, mapY, camX, camY, panelBottom;
    /** Освещённость видимых клеток окна (cols x rows). */
    private final byte[] lev = new byte[20 * 20];
    /**
     * Верхняя вещь и чудище каждой клетки окна: раскладываются один раз за сборку, чтобы клетка
     * не перебирала списки (вызов метода на телефоне ~0,5 мкс, а клеток 224).
     */
    private static final int[] BLACK = {0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000,
        0xFF000000, 0xFF000000};
    private final Item[] cItem = new Item[20 * 20];
    private final Monster[] cMon = new Monster[20 * 20];
    /** Клетки окна, которые движутся сами (факелы, жар): vx | vy << 8. */
    private final int[] animCell = new int[64];
    private int animN;
    /** Клетки, задетые эффектами в прошлом кадре: их надо восстановить. */
    private final int[] dirty = new int[96];
    private int dirtyN;

    // эффекты: вид (World.EV_*), клетка, значение, кадр начала
    static final int FX = 16;
    final int[] fxK = new int[FX], fxX = new int[FX], fxY = new int[FX], fxV = new int[FX], fxT = new int[FX];
    int fxN;

    View() {
        for (int i = 0; i < Art.COUNT; i++) {
            if (i != Art.POTION && i != Art.RING && i != Art.HERO) {
                spr[i] = Art.levels(Art.SPR[i], 0, 0);
            }
        }
        for (int i = 0; i < 6; i++) {
            pot[i] = Art.levels(Art.SPR[Art.POTION], Item.PRGB[i], 0);
        }
        for (int i = 0; i < 5; i++) {
            ring[i] = Art.levels(Art.SPR[Art.RING], Item.RRGB[i], 0);
        }
        for (int i = 0; i < 4; i++) {
            hero[i] = Art.px(Art.SPR[Art.HERO], Art.CLS_RGB[i], 0, 0);
        }
        for (int i = 0; i < 3; i++) {
            flame[i] = Art.flame(i);
        }
    }

    /** Картинки клеток под оформление (пересчёт только при смене оформления). */
    void setTheme(int th) {
        if (th == theme) {
            return;
        }
        theme = th;
        tiles = new int[Art.TCOUNT][][];
        for (int i = 0; i < Art.TCOUNT; i++) {
            tiles[i] = Art.levels(Art.TILE[i], 0, th);
        }
    }

    // ================= простые фигуры =================

    void fill(int x0, int y0, int w, int h, int c) {
        int x1 = Math.min(W, x0 + w), y1 = Math.min(H, y0 + h);
        if (x0 < 0) {
            x0 = 0;
        }
        if (y0 < 0) {
            y0 = 0;
        }
        if (x1 <= x0) {
            return;
        }
        c |= 0xFF000000;
        int[] f = fb;
        for (int y = y0; y < y1; y++) {
            int o = y * W;
            // первая строка - циклом, остальные - копией первой
            if (y == y0) {
                for (int x = x0; x < x1; x++) {
                    f[o + x] = c;
                }
            } else {
                System.arraycopy(f, y0 * W + x0, f, o + x0, x1 - x0);
            }
        }
    }

    /** Рамка в 1 точку. */
    void frame(int x, int y, int w, int h, int c) {
        fill(x, y, w, 1, c);
        fill(x, y + h - 1, w, 1, c);
        fill(x, y, 1, h, c);
        fill(x + w - 1, y, 1, h, c);
    }

    /** Полоса от цвета a (верх) к b (низ): по строкам, каждая строка - одним цветом. */
    void grad(int x, int y, int w, int h, int a, int b) {
        for (int i = 0; i < h; i++) {
            fill(x, y + i, w, 1, mix(a, b, i, Math.max(1, h - 1)));
        }
    }

    static int mix(int a, int b, int k, int n) {
        int ra = (a >> 16) & 255, ga = (a >> 8) & 255, ba = a & 255;
        int r = ra + (((b >> 16) & 255) - ra) * k / n, g = ga + (((b >> 8) & 255) - ga) * k / n,
            bb = ba + ((b & 255) - ba) * k / n;
        return r << 16 | g << 8 | bb;
    }

    /** Картинка 8x8 с прозрачностью; строки вне clipY0..clipY1 не рисуются. */
    void blit(int[] p, int x, int y) {
        int[] f = fb;
        int y0 = Txt.clipY0, y1 = Txt.clipY1;
        for (int r = 0; r < 8; r++) {
            int yy = y + r;
            if (yy < y0 || yy >= y1) {
                continue;
            }
            int o = yy * W + x, s = r << 3;
            for (int c = 0; c < 8; c++) {
                int v = p[s + c];
                if (v != 0 && x + c >= 0 && x + c < W) {
                    f[o + c] = v;
                }
            }
        }
    }

    /** Картинка 8x8 увеличенная в s раз (титул, выбор героя). */
    void blitBig(int[] p, int x, int y, int s) {
        for (int i = 0; i < 64; i++) {
            if (p[i] != 0) {
                fill(x + (i & 7) * s, y + (i >> 3) * s, s, s, p[i]);
            }
        }
    }

    /** Силуэт картинки одним цветом (вспышка удара). */
    void silhouette(int[] p, int x, int y, int col) {
        int[] f = fb;
        col |= 0xFF000000;
        for (int r = 0; r < 8; r++) {
            int yy = y + r;
            if (yy < Txt.clipY0 || yy >= Txt.clipY1) {
                continue;
            }
            int o = yy * W + x, s = r << 3;
            for (int c = 0; c < 8; c++) {
                if (p[s + c] != 0) {
                    f[o + c] = col;
                }
            }
        }
    }

    /** Пламя 4x4 (кадр k) в точке; scale - увеличение (на титуле 3). */
    void flame(int k, int x, int y, int scale) {
        int[] p = flame[k];
        for (int i = 0; i < 16; i++) {
            if (p[i] != 0) {
                if (scale == 1) {
                    int yy = y + (i >> 2);
                    if (yy >= Txt.clipY0 && yy < Txt.clipY1) {
                        fb[yy * W + x + (i & 3)] = p[i];
                    }
                } else {
                    fill(x + (i & 3) * scale, y + (i >> 2) * scale, scale, scale, p[i]);
                }
            }
        }
    }

    void pixel(int x, int y, int c) {
        if (x >= 0 && x < W && y >= Txt.clipY0 && y < Txt.clipY1) {
            fb[y * W + x] = c | 0xFF000000;
        }
    }

    /** Клетка оформления (картинка t, освещённость l) в точке x, y - без прозрачности. */
    void cellPx(int t, int l, int x, int y) {
        int[] p = tiles[t][l];
        for (int r = 0; r < 8; r++) {
            System.arraycopy(p, r << 3, fb, (y + r) * W + x, 8);
        }
    }

    // ================= картинки вещей =================

    int[] itemPx(World w, Item it, int l) {
        switch (it.kind) {
            case Item.POTION:
                return pot[w.pColor[it.sub]][l];
            case Item.RING:
                return ring[w.rMat[it.sub]][l];
            case Item.GOLD:
                return spr[Art.GOLD][l];
            case Item.SCROLL:
                return spr[Art.SCROLL][l];
            case Item.WEAPON:
                return spr[Art.WEAPON + it.sub][l];
            case Item.ARMOR:
                return spr[it.sub < 2 ? Art.ARMOR_SOFT : Art.ARMOR_MAIL][l];
            case Item.NEEDLE:
                return spr[Art.NEEDLE][l];
            default:
                return spr[Art.FLOWER][l];
        }
    }

    // ================= игровое поле =================

    /** Освещённость по квадрату расстояния до героя: 0 - рядом (d2 до 2), 1 - до 8, 2 - до 18, 3 - дальше. */
    private static final byte[] LEV = {0, 0, 0, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2};

    /** Раскладка: сообщения msgLines строк сверху, строка состояния снизу, окно на героя. */
    void layout(World w, int fh) {
        msgH = 2 * fh;
        rows = Math.min(20, (H - msgH - ST_H) / 8);
        cols = W / 8;
        mapY = msgH + ((H - msgH - ST_H) - rows * 8) / 2;
        mapX = (W - cols * 8) / 2;
        camX = Math.max(0, Math.min(Level.W - cols, w.hx - cols / 2));
        camY = Math.max(0, Math.min(Level.H - rows, w.hy - rows / 2));
    }

    /** Клетка уровня -> картинка клетки (вариант по узору) или -1. */
    private int tileOf(Level L, int x, int y, int anim) {
        int i = y * Level.W + x;
        switch (L.t[i]) {
            case Level.WALL:
            case Level.FLOOR:
            case Level.CORR:
                return var(L)[i];
            case Level.DOOR:
                return Art.T_DOOR;
            case Level.ODOOR:
                return Art.T_ODOOR;
            case Level.STAIRS:
                return Art.T_STAIRS;
            case Level.MUD:
                return Art.T_MUD;
            case Level.LAVA:
                return Art.T_LAVA + (((anim >> 1) + x + y) & 1);
            default:
                return -1;
        }
    }

    /** Вид стен, пола и коридора (трещины, мох, факел, гриб) - считается раз на уровень. */
    private final byte[] var = new byte[Level.N];
    private Level varOf;

    private byte[] var(Level L) {
        if (varOf != L) {
            varOf = L;
            for (int i = 0; i < Level.N; i++) {
                int x = Level.PX[i], y = Level.PY[i], h = Level.hash(x, y), v;
                switch (L.t[i]) {
                    case Level.WALL:
                        v = L.torch(x, y) ? Art.T_TORCH : h < 104 ? 0 : h < 150 ? 1 : h < 176 ? 2 : 0;
                        break;
                    case Level.FLOOR:
                        v = L.shroom(x, y) ? Art.T_SHROOM : Art.T_FLOOR + (h < 40 ? 1 : h < 70 ? 2 : 0);
                        break;
                    default:
                        v = Art.T_CORR + (h & 1);
                }
                var[i] = (byte) v;
            }
        }
        return var;
    }

    /** Чудище видно на экране: в поле зрения (засадное - только вплотную) или под зоркостью. */
    static boolean showMon(World w, Monster m) {
        if (w.detect > 0) {
            return true;
        }
        if (!w.lv.isVis(m.x, m.y)) {
            return false;
        }
        return !m.hidden || Math.max(Math.abs(m.x - w.hx), Math.abs(m.y - w.hy)) <= 1;
    }

    /** Посчитать освещённость окна: от героя, плюс тёплый свет видимых факелов и жара. */
    private void lighting(World w) {
        Level L = w.lv;
        byte[] v = var(L), lt = LEV;
        for (int vy = 0; vy < rows; vy++) {
            int dy = camY + vy - w.hy, o = vy * cols;
            for (int vx = 0; vx < cols; vx++) {
                int dx = camX + vx - w.hx, d2 = dx * dx + dy * dy;
                lev[o + vx] = d2 < lt.length ? lt[d2] : 3;
            }
        }
        // источники в окне и чуть за ним
        int yEnd = Math.min(Level.H, camY + rows + 2), xEnd = Math.min(Level.W, camX + cols + 2);
        for (int y = Math.max(0, camY - 2); y < yEnd; y++) {
            for (int x = Math.max(0, camX - 2); x < xEnd; x++) {
                int i = y * Level.W + x, c = L.t[i];
                if (L.vis[i] == 0 || !(c == Level.LAVA || (c == Level.WALL && v[i] == Art.T_TORCH))) {
                    continue;
                }
                int rad = c == Level.LAVA ? 1 : 2;
                for (int yy = y - rad; yy <= y + rad; yy++) {
                    int vy = yy - camY;
                    if (vy < 0 || vy >= rows) {
                        continue;
                    }
                    for (int xx = x - rad; xx <= x + rad; xx++) {
                        int vx = xx - camX;
                        if (vx >= 0 && vx < cols) {
                            lev[vy * cols + vx] = 5;
                        }
                    }
                }
            }
        }
    }

    /** Нарисовать одну клетку окна целиком: пол/стена, вещь, чудище, герой. */
    void cell(World w, int vx, int vy, int anim) {
        Level L = w.lv;
        int x = camX + vx, y = camY + vy, i = y * Level.W + x;
        int px = mapX + vx * 8, py = mapY + vy * 8;
        if (py < Txt.clipY0) {
            return;
        }
        int[] f = fb;
        int t = L.seen[i] != 0 ? tileOf(L, x, y, anim) : -1;
        if (t < 0) {
            for (int r = 0; r < 8; r++) {
                System.arraycopy(BLACK, 0, f, (py + r) * W + px, 8);
            }
            return;
        }
        boolean vis = L.vis[i] != 0;
        int l = vis ? lev[vy * cols + vx] : 4;
        boolean glow = t == Art.T_LAVA || t == Art.T_LAVA + 1 || t == Art.T_SHROOM;
        int[] p = tiles[t][vis && glow ? 0 : l];
        for (int r = 0; r < 8; r++) {
            System.arraycopy(p, r << 3, f, (py + r) * W + px, 8);
        }
        if (t == Art.T_TORCH && vis) {
            flame((anim + x) % 3, px + 2, py, 1);
        }
        int sl = l == 5 ? 0 : l;
        Item it = cItem[vy * cols + vx];
        if (it != null) {
            blit(itemPx(w, it, sl), px, py);
        }
        Monster m = cMon[vy * cols + vx];
        if (m != null && showMon(w, m)) {
            drawMon(m, px, py, vis ? sl : 0);
        }
        if (x == w.hx && y == w.hy) {
            blit(hero[w.cls], px, py);
        }
    }

    private void drawMon(Monster m, int px, int py, int l) {
        blit(spr[Art.MON + m.type][l], px, py);
        if (m.hp < m.maxHp) {
            fill(px, py, 8, 1, 0x400000);
            fill(px, py, Math.max(1, 8 * m.hp / m.maxHp), 1, 0xFF4040);
        }
        if (m.asleep) {
            fill(px + 5, py, 3, 1, 0x80C0FF);
            fill(px + 6, py + 1, 1, 1, 0x80C0FF);
            fill(px + 5, py + 2, 3, 1, 0x80C0FF);
        }
    }

    /** Собрать поле целиком (после хода). panelBottom - нижний край панели сообщений. */
    void map(World w, int anim) {
        setTheme(w.lv.theme);
        lighting(w);
        Txt.clipY0 = mapY;
        Txt.clipY1 = mapY + rows * 8;
        animN = 0;
        dirtyN = 0;
        Level L = w.lv;
        int n = cols * rows;
        for (int i = 0; i < n; i++) {
            cItem[i] = null;
            cMon[i] = null;
        }
        for (int k = 0; k < L.items.size(); k++) {
            Item it = (Item) L.items.elementAt(k);
            int vx = it.x - camX, vy = it.y - camY;
            if (vx >= 0 && vy >= 0 && vx < cols && vy < rows) {
                cItem[vy * cols + vx] = it;
            }
        }
        for (int k = L.mons.size() - 1; k >= 0; k--) {
            Monster m = (Monster) L.mons.elementAt(k);
            int vx = m.x - camX, vy = m.y - camY;
            if (vx >= 0 && vy >= 0 && vx < cols && vy < rows) {
                cMon[vy * cols + vx] = m;
            }
        }
        for (int vy = 0; vy < rows; vy++) {
            for (int vx = 0; vx < cols; vx++) {
                cell(w, vx, vy, anim);
                int x = camX + vx, y = camY + vy, i = y * Level.W + x;
                if (L.vis[i] != 0 && animN < animCell.length
                        && (L.t[i] == Level.LAVA || (L.t[i] == Level.WALL && var[i] == Art.T_TORCH))) {
                    animCell[animN++] = vx | vy << 8;
                }
            }
        }
        Txt.clipY0 = 0;
        Txt.clipY1 = H;
    }

    /** Есть что анимировать на поле (факелы, жар, эффекты)? */
    boolean animating(int anim) {
        return animN > 0 || fxLive(anim);
    }

    boolean fxLive(int anim) {
        for (int i = 0; i < fxN; i++) {
            if (anim - fxT[i] < life(fxK[i])) {
                return true;
            }
        }
        return false;
    }

    private static int life(int k) {
        return k == World.EV_SHOT ? 4 : k == World.EV_KILL || k == World.EV_MISS ? 6 : 8;
    }

    /** Кадр анимации поверх собранного поля: восстановить грязные клетки, факелы, эффекты. */
    void animate(World w, int anim) {
        Txt.clipY0 = Math.max(mapY, panelBottom);
        Txt.clipY1 = mapY + rows * 8;
        for (int i = 0; i < dirtyN; i++) {
            cell(w, dirty[i] & 255, dirty[i] >> 8, anim);
        }
        dirtyN = 0;
        for (int i = 0; i < animN; i++) {
            cell(w, animCell[i] & 255, animCell[i] >> 8, anim);
        }
        effects(w, anim);
        Txt.clipY0 = 0;
        Txt.clipY1 = H;
    }

    // ================= эффекты =================

    /** Забрать события хода из мира в эффекты (не больше FX, новые вытесняют старые). */
    void takeEvents(World w, int anim) {
        int keep = 0;
        for (int i = 0; i < fxN; i++) {
            if (anim - fxT[i] < life(fxK[i])) {
                fxK[keep] = fxK[i];
                fxX[keep] = fxX[i];
                fxY[keep] = fxY[i];
                fxV[keep] = fxV[i];
                fxT[keep] = fxT[i];
                keep++;
            }
        }
        fxN = keep;
        int from = Math.max(0, w.evN - FX * 4);
        for (int e = from; e < w.evN; e += 4) {
            if (fxN == FX) {
                System.arraycopy(fxK, 1, fxK, 0, FX - 1);
                System.arraycopy(fxX, 1, fxX, 0, FX - 1);
                System.arraycopy(fxY, 1, fxY, 0, FX - 1);
                System.arraycopy(fxV, 1, fxV, 0, FX - 1);
                System.arraycopy(fxT, 1, fxT, 0, FX - 1);
                fxN--;
            }
            fxK[fxN] = w.ev[e];
            fxX[fxN] = w.ev[e + 1];
            fxY[fxN] = w.ev[e + 2];
            fxV[fxN] = w.ev[e + 3];
            fxT[fxN] = anim;
            fxN++;
        }
        w.evN = 0;
    }

    private void mark(int x, int y) {
        int vx = x - camX, vy = y - camY;
        if (vx >= 0 && vy >= 0 && vx < cols && vy < rows && dirtyN < dirty.length) {
            dirty[dirtyN++] = vx | vy << 8;
        }
    }

    private static final int[] PDX = {-2, 0, 2, 2, 2, 0, -2, -2}, PDY = {-2, -2, -2, 0, 2, 2, 2, 0};

    void effects(World w, int anim) {
        for (int i = 0; i < fxN; i++) {
            int a = anim - fxT[i], k = fxK[i];
            if (a < 0 || a >= life(k)) {
                continue;
            }
            int x = fxX[i], y = fxY[i];
            int px = mapX + (x - camX) * 8, py = mapY + (y - camY) * 8;
            if (px < -8 || px >= W || py < mapY - 8 || py >= mapY + rows * 8) {
                continue;
            }
            mark(x, y);
            mark(x, y - 1);
            switch (k) {
                case World.EV_HIT:
                case World.EV_HURT:
                case World.EV_BOLT: {
                    if (a < 2) {
                        int[] p = null;
                        if (k == World.EV_HURT) {
                            p = hero[w.cls];
                        } else {
                            Monster m = w.lv.monAt(x, y);
                            if (m != null && showMon(w, m)) {
                                p = spr[Art.MON + m.type][0];
                            }
                        }
                        if (p != null) {
                            silhouette(p, px, py, a == 0 ? 0xFFFFFF : k == World.EV_HURT ? 0xFF3030 : 0xFFD060);
                        }
                    }
                    if (k == World.EV_BOLT && a < 4) {
                        int zx = px + 4;
                        for (int yy = py - 6; yy < py + 7; yy++) {
                            zx += ((yy + a) & 2) != 0 ? 1 : -1;
                            pixel(zx, yy, a < 2 ? 0xFFFFFF : 0xFFE040);
                            pixel(zx + 1, yy, 0xFFE040);
                        }
                    }
                    int v = fxV[i];
                    if (v > 0) {
                        int nw = Txt.numWidth(v, 1);
                        Txt.num(fb, v, px + 4 - (nw >> 1), py - 2 - a, 1,
                            k == World.EV_HURT ? 0xFF5040 : 0xFFE860, 0x200000);
                    }
                    break;
                }
                case World.EV_MISS: {
                    int c = a < 3 ? 0xD0D8E0 : 0x8890A0;
                    int cx = px + 6, cy = py + 1 - (a >> 1);
                    pixel(cx - 1, cy - 1, c);
                    pixel(cx + 1, cy - 1, c);
                    pixel(cx, cy, c);
                    pixel(cx - 1, cy + 1, c);
                    pixel(cx + 1, cy + 1, c);
                    break;
                }
                case World.EV_KILL: {
                    mark(x - 1, y);
                    mark(x + 1, y);
                    mark(x - 1, y - 1);
                    mark(x + 1, y - 1);
                    mark(x - 1, y + 1);
                    mark(x, y + 1);
                    mark(x + 1, y + 1);
                    int c = a < 2 ? 0xFFF0A0 : a < 4 ? 0xFF9020 : 0x804020;
                    for (int d = 0; d < 8; d++) {
                        int qx = px + 4 + PDX[d] * (a + 1), qy = py + 4 + PDY[d] * (a + 1) + (a * a >> 2);
                        pixel(qx, qy, c);
                        pixel(qx + 1, qy, c);
                    }
                    break;
                }
                case World.EV_SHOT: {
                    int tx = mapX + (w.hx - camX) * 8, ty = mapY + (w.hy - camY) * 8;
                    int qx = px + ((tx - px) * a >> 2), qy = py + ((ty - py) * a >> 2);
                    int cx = camX + ((qx - mapX) >> 3), cy = camY + ((qy - mapY) >> 3);
                    mark(cx, cy);
                    mark(cx + 1, cy);
                    mark(cx, cy + 1);
                    mark(cx + 1, cy + 1);
                    fill2(qx + 3, qy + 3, 0xFFA040);
                    fill2(qx + 2, qy + 4, 0xFFE0A0);
                    break;
                }
                default: {
                    // лечение: зелёные искры вверх
                    int c = a < 4 ? 0x80FF80 : 0x40A040;
                    for (int d = 0; d < 3; d++) {
                        int qx = px + 1 + d * 3, qy = py + 6 - a - (d & 1) * 2;
                        pixel(qx, qy, c);
                        pixel(qx - 1, qy + 1, c);
                        pixel(qx + 1, qy + 1, c);
                        pixel(qx, qy + 2, c);
                    }
                }
            }
        }
    }

    private void fill2(int x, int y, int c) {
        pixel(x, y, c);
        pixel(x + 1, y, c);
        pixel(x, y + 1, c);
        pixel(x + 1, y + 1, c);
    }

    // ================= строка состояния =================

    /** Значки 7x6 (биты 6..0 - столбцы слева направо). */
    private static final int[] ICON = {
        0x36, 0x7F, 0x7F, 0x3E, 0x1C, 0x08,   // 0 сердце
        0x08, 0x08, 0x7F, 0x3E, 0x1C, 0x22,   // 1 звезда (уровень)
        0x60, 0x60, 0x78, 0x78, 0x7E, 0x7E,   // 2 ступени (глубина)
        0x1C, 0x3E, 0x2E, 0x2E, 0x3E, 0x1C,   // 3 монета
        0x08, 0x1C, 0x3E, 0x3E, 0x3E, 0x1C,   // 4 капля (яд)
        0x3C, 0x04, 0x08, 0x10, 0x3C, 0x00,   // 5 «z» (сон)
        0x00, 0x1C, 0x22, 0x49, 0x22, 0x1C,   // 6 глаз (зоркость)
        0x08, 0x14, 0x22, 0x22, 0x14, 0x08,   // 7 кольцо
        0x01, 0x02, 0x04, 0x08, 0x10, 0x60,   // 8 игла
    };

    void icon(int k, int x, int y, int col) {
        for (int r = 0; r < 6; r++) {
            int bits = ICON[k * 6 + r];
            for (int c = 0; c < 7; c++) {
                if ((bits & (64 >> c)) != 0) {
                    pixel(x + c, y + r, col);
                }
            }
        }
    }

    /** Строка состояния: здоровье и опыт полосами, уровень, глубина, золото, значки. Без drawString. */
    /**
     * Полоса во всю ширину от цвета a к b высотой h в строках y..: первый раз рисуется и
     * запоминается, дальше - одна копия массива (подложки панелей не пересчитываются).
     */
    void band(int y, int h, int a, int b, int line) {
        int key = a ^ b * 31 ^ h * 7919 ^ line;
        int[] c = null;
        for (int i = 0; i < bandN; i++) {
            if (bandKey[i] == key && bandPx[i].length == W * h) {
                c = bandPx[i];
            }
        }
        if (c == null) {
            grad(0, y, W, h, a, b);
            if (line != 0) {
                fill(0, y, W, 1, line);
            }
            c = new int[W * h];
            System.arraycopy(fb, y * W, c, 0, W * h);
            if (bandN < bandKey.length) {
                bandKey[bandN] = key;
                bandPx[bandN++] = c;
            }
            return;
        }
        System.arraycopy(c, 0, fb, y * W, W * h);
    }

    private final int[] bandKey = new int[6];
    private final int[][] bandPx = new int[6][];
    private int bandN;

    void status(World w) {
        int y = H - ST_H;
        band(y, ST_H, 0x2E261C, 0x120E0A, 0x6A5638);
        // здоровье
        icon(0, 2, y + 3, w.poison > 0 ? 0x40D040 : 0xF03838);
        int bx = 11, bw = 46;
        fill(bx - 1, y + 2, bw + 2, 9, 0x0C0806);
        fill(bx, y + 3, bw, 7, 0x401010);
        int hw = Math.max(0, bw * Math.max(0, w.hp) / w.maxHp);
        int c1 = w.poison > 0 ? 0x50C040 : 0xD83030, c2 = w.poison > 0 ? 0x2C7A24 : 0x8C1C1C;
        if (hw > 0) {
            fill(bx, y + 3, hw, 2, w.poison > 0 ? 0x90F080 : 0xFF7060);
            grad(bx, y + 5, hw, 5, c1, c2);
        }
        int tw = Txt.numWidth(w.hp, 1) + 4 + Txt.numWidth(w.maxHp, 1);
        int tx = bx + (bw - tw) / 2;
        tx += Txt.num(fb, w.hp, tx, y + 4, 1, 0xFFFFFF, 0x200808) + 1;
        Txt.glyph(fb, 10, tx, y + 4, 1, 0xE0D0C0, 0x200808);
        Txt.num(fb, w.maxHp, tx + 4, y + 4, 1, 0xFFFFFF, 0x200808);
        // опыт: доля пути до следующего уровня
        int lo = w.lvl > 1 ? World.xpNeed(w.lvl - 1) : 0, hi = World.xpNeed(w.lvl);
        fill(bx, y + 12, bw, 2, 0x101828);
        fill(bx, y + 12, Math.min(bw, bw * Math.max(0, w.xp - lo) / Math.max(1, hi - lo)), 2, 0x50A8FF);
        // уровень, глубина, золото
        int x = 61;
        icon(1, x, y + 3, 0x80E0FF);
        x += Txt.num(fb, w.lvl, x + 8, y + 4, 1, 0xC8F0FF, 0x101010) + 11;
        icon(2, x, y + 3, 0xFFD070);
        x += Txt.num(fb, w.depth, x + 8, y + 4, 1, 0xFFE0A0, 0x101010) + 11;
        icon(3, x, y + 3, 0xFFD040);
        Txt.num(fb, Math.min(w.gold, 99999), x + 8, y + 4, 1, 0xFFE860, 0x101010);
        // значки состояний
        x = 61;
        if (w.poison > 0) {
            icon(4, x, y + 10, 0x50E050);
            x += 9;
        }
        if (w.sleep > 0) {
            icon(5, x, y + 10, 0x90B0FF);
            x += 9;
        }
        if (w.detect > 0) {
            icon(6, x, y + 10, 0xF0A0F0);
            x += 9;
        }
        if (w.ring != null) {
            icon(7, x, y + 10, w.cursed() ? 0xA0A0A0 : Item.RRGB[w.rMat[w.ring.sub]]);
            x += 9;
        }
        if (w.hasNeedle()) {
            icon(8, x, y + 10, 0xE0F0FF);
        }
    }
}
