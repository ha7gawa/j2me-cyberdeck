package games.rpg;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Карта через кольцевой буфер клеток. Буфер - картинка 10x12 клеток (160x192), клетка (tx, ty) лежит
 * в ячейке (tx mod 10, ty mod 12). Клетка рисуется в буфер один раз, когда впервые попадает в окно
 * (вместе с накладками: кромка травы, пена у берега, тень под деревом и стеной); дальше кадр карты -
 * это 1..4 вырезки буфера через setClip + drawImage вместо 99 картинок клеток. Пока камера стоит
 * в той же клетке, буфер вообще не проверяется. Вода в двух кадрах: при смене кадра перерисовываются
 * только видимые клетки воды.
 */
final class MapView {
    static final int BW = 10, BH = 12;
    static final int PW = BW * 16, PH = BH * 16;
    final Image buf;
    private final Graphics bg;
    /** Что лежит в ячейке: (карта << 16 | ty << 8 | tx) + 1, 0 - пусто. */
    private final int[] slot = new int[BW * BH];
    private static final int[] MX = new int[64], MY = new int[64];
    private int lastM = -1, lastTx = -1, lastTy = -1, lastWf;
    /** Сколько клеток нарисовано в буфер (для проверки). */
    int drawn;

    static {
        for (int i = 0; i < 64; i++) {
            MX[i] = i % BW;
            MY[i] = i % BH;
        }
    }

    /** Травяные клетки (у них кромка над тропой), высокие (бросают тень вниз), низкие (на них тень). */
    private static final boolean[] GRASSY = flags(".,TbFpQkh"), TALL = flags("T#DXrE"), LOW = flags(".,_:x");

    private static boolean[] flags(String s) {
        boolean[] b = new boolean[World.TILES.length()];
        for (int i = 0; i < s.length(); i++) {
            b[World.TILES.indexOf(s.charAt(i))] = true;
        }
        return b;
    }

    MapView() {
        buf = Image.createImage(PW, PH);
        bg = buf.getGraphics();
    }

    void invalidate() {
        for (int i = 0; i < slot.length; i++) {
            slot[i] = 0;
        }
        lastM = -1;
    }

    /** Нарисовать клетку (tx, ty) карты m в g в точке (x, y) с накладками. wf - кадр воды. */
    static void cell(Graphics g, int m, int tx, int ty, int x, int y, int wf) {
        int t = World.tileIdx(m, tx, ty);
        Image im;
        if (t == World.T_GRASS && ((tx * 5 + ty * 3) & 3) == 0) {
            im = Art.grass2;
        } else if (t == World.T_FLOOR && ((tx * 3 + ty * 5) & 3) == 1) {
            im = Art.floor2;
        } else if (t == World.T_WATER && wf != 0) {
            im = Art.water2;
        } else {
            im = Art.tile[t];
        }
        g.drawImage(im, x, y, Graphics.TOP | Graphics.LEFT);
        if (t == World.T_PATH) {
            for (int d = 0; d < 4; d++) {
                if (GRASSY[World.tileIdx(m, tx + World.DX[d], ty + World.DY[d])]) {
                    g.drawImage(Art.edge[SIDE[d]], x, y, Graphics.TOP | Graphics.LEFT);
                }
            }
        } else if (t == World.T_WATER) {
            for (int d = 0; d < 4; d++) {
                int n = World.tileIdx(m, tx + World.DX[d], ty + World.DY[d]);
                if (n != World.T_WATER && n != World.T_BRIDGE) {
                    g.drawImage(Art.foam[SIDE[d]], x, y, Graphics.TOP | Graphics.LEFT);
                }
            }
        }
        if (LOW[t] && ty > 0 && TALL[World.tileIdx(m, tx, ty - 1)]) {
            g.drawImage(Art.shade, x, y, Graphics.TOP | Graphics.LEFT);
        }
    }

    /** World.DX/DY: 0 вниз, 1 вверх, 2 влево, 3 вправо -> сторона накладки (0 верх, 1 низ, 2 лево, 3 право). */
    private static final int[] SIDE = {1, 0, 2, 3};

    /** Кадр карты m с камерой (cx, cy) в пикселях (камера не меньше 0). */
    void draw(Graphics g, int m, int cx, int cy, int wf) {
        int tx0 = cx >> 4, ty0 = cy >> 4;
        if (m != lastM || tx0 != lastTx || ty0 != lastTy || wf != lastWf) {
            boolean wchg = wf != lastWf && m == lastM;
            for (int ty = ty0; ty <= ty0 + 10; ty++) {
                int sy = MY[ty];
                for (int tx = tx0; tx <= tx0 + 8; tx++) {
                    int s = MX[tx] + sy * BW;
                    int key = ((m << 16) | (ty << 8) | tx) + 1;
                    if (slot[s] != key || wchg && World.tileIdx(m, tx, ty) == World.T_WATER) {
                        cell(bg, m, tx, ty, MX[tx] << 4, sy << 4, wf);
                        slot[s] = key;
                        drawn++;
                    }
                }
            }
            lastM = m;
            lastTx = tx0;
            lastTy = ty0;
            lastWf = wf;
        }
        int bx = cx - (cx / PW) * PW, by = cy - (cy / PH) * PH;
        int w1 = Math.min(RpgGame.W, PW - bx), h1 = Math.min(RpgGame.H, PH - by);
        part(g, 0, 0, w1, h1, bx, by);
        if (w1 < RpgGame.W) {
            part(g, w1, 0, RpgGame.W - w1, h1, 0, by);
        }
        if (h1 < RpgGame.H) {
            part(g, 0, h1, w1, RpgGame.H - h1, bx, 0);
            if (w1 < RpgGame.W) {
                part(g, w1, h1, RpgGame.W - w1, RpgGame.H - h1, 0, 0);
            }
        }
        g.setClip(0, 0, RpgGame.W, RpgGame.H);
    }

    private void part(Graphics g, int dx, int dy, int w, int h, int sx, int sy) {
        g.setClip(dx, dy, w, h);
        g.drawImage(buf, dx - sx, dy - sy, Graphics.TOP | Graphics.LEFT);
    }
}
