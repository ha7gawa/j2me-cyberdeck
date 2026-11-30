package games.factory;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Чертёж: прямоугольник зданий (вид, направление, рецепт) до 10x10, снятый с карты. Его можно
 * повернуть и поставить в другом месте - по обычным ценам; колония может увезти его на новую карту.
 */
final class Blueprint {
    static final int MAX = 10;
    final int w, h;
    /** По клетке w*h: вид здания (0 - пусто), направление, рецепт. */
    final byte[] t, d, r;

    Blueprint(int w, int h) {
        this.w = w;
        this.h = h;
        t = new byte[w * h];
        d = new byte[w * h];
        r = new byte[w * h];
    }

    /** Снять прямоугольник между углами (в любом порядке, не больше 10x10). null - зданий нет. */
    static Blueprint copy(World wd, int x0, int y0, int x1, int y1) {
        int ax = Math.min(x0, x1), ay = Math.min(y0, y1);
        int bw = Math.min(MAX, Math.abs(x1 - x0) + 1), bh = Math.min(MAX, Math.abs(y1 - y0) + 1);
        Blueprint b = new Blueprint(bw, bh);
        int n = 0;
        for (int y = 0; y < bh; y++) {
            for (int x = 0; x < bw; x++) {
                int i = (ay + y) * World.W + ax + x;
                int k = y * bw + x;
                int type = wd.bt[i];
                if (type >= World.B_BELT && type <= World.B_MAX && type != World.B_HUB) {
                    b.t[k] = (byte) type;
                    b.d[k] = wd.dir[i];
                    b.r[k] = type == World.B_ASM ? wd.rc[i] : 0;
                    n++;
                }
            }
        }
        return n > 0 ? b : null;
    }

    int count() {
        int n = 0;
        for (int k = 0; k < t.length; k++) {
            n += t[k] != 0 ? 1 : 0;
        }
        return n;
    }

    /** Повёрнутый на 90 градусов по часовой копия. */
    Blueprint rotate() {
        Blueprint b = new Blueprint(h, w);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int k = y * w + x;
                int nk = x * h + (h - 1 - y);
                b.t[nk] = t[k];
                b.d[nk] = (byte) ((d[k] + 1) & 3);
                b.r[nk] = r[k];
            }
        }
        return b;
    }

    /** Поставить левым верхним углом в (x, y): что можно и на что хватает. Вернуть, сколько поставлено. */
    int paste(World wd, int x, int y) {
        int n = 0;
        for (int yy = 0; yy < h; yy++) {
            for (int xx = 0; xx < w; xx++) {
                int k = yy * w + xx;
                if (t[k] == 0) {
                    continue;
                }
                if (wd.place(x + xx, y + yy, t[k], d[k]) == World.OK) {
                    n++;
                    if (t[k] == World.B_ASM && r[k] != 0) {
                        wd.setRecipe(x + xx, y + yy, r[k]);
                    }
                }
            }
        }
        return n;
    }

    /** Сколько каждого предмета нужно на все здания (по нынешним ценам мира). */
    int need(World wd, int item) {
        int s = 0;
        for (int k = 0; k < t.length; k++) {
            if (t[k] != 0) {
                int[] c = wd.cost[t[k]];
                s += (c[0] == item ? c[1] : 0) + (c[2] == item ? c[3] : 0);
            }
        }
        return s;
    }

    void save(DataOutputStream out) throws IOException {
        out.writeByte(w);
        out.writeByte(h);
        for (int k = 0; k < t.length; k++) {
            out.writeByte(t[k] | (d[k] << 4) | (r[k] << 6));
        }
    }

    static Blueprint load(DataInputStream in) throws IOException {
        int w = in.readUnsignedByte(), h = in.readUnsignedByte();
        if (w < 1 || h < 1 || w > MAX || h > MAX) {
            throw new IOException("чертёж");
        }
        Blueprint b = new Blueprint(w, h);
        for (int k = 0; k < w * h; k++) {
            int v = in.readUnsignedByte();
            int type = v & 15;
            if (type > World.B_MAX || type == World.B_HUB) {
                throw new IOException("чертёж");
            }
            b.t[k] = (byte) type;
            b.d[k] = (byte) ((v >> 4) & 3);
            b.r[k] = (byte) ((v >> 6) & 3);
        }
        return b;
    }
}
