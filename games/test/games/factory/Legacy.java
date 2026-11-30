package games.factory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;

/**
 * Запись сохранения в старом формате «CEH1» (как в 0.2-0.4, до колоний) - только для проверки,
 * что новые версии читают старые сохранения. Код - копия прежнего World.save и FactoryGame.state.
 */
final class Legacy {
    private Legacy() {
    }

    /** Мир в формате CEH1. */
    static byte[] world(World w) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        writeWorld(w, out);
        out.flush();
        return bo.toByteArray();
    }

    /** Весь экран 0.3-0.4: мир + курсор, здание, направление, скорость, вид, поворот (без двух последних - 0.2). */
    static byte[] state(World w, int cx, int cy, int tool, int bdir, int speed, int view, int rot, boolean v02)
            throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        writeWorld(w, out);
        out.writeByte(cx);
        out.writeByte(cy);
        out.writeByte(tool);
        out.writeByte(bdir);
        out.writeByte(speed);
        if (!v02) {
            out.writeByte(view);
            out.writeByte(rot);
        }
        out.flush();
        return bo.toByteArray();
    }

    static void writeWorld(World w, DataOutputStream out) throws Exception {
        out.writeInt(0x43454831);
        out.writeLong(w.seed);
        int p = 0;
        while (p < World.N) {
            int q = p;
            while (q < World.N && q - p < 255 && w.ter[q] == w.ter[p]) {
                q++;
            }
            out.writeByte(q - p);
            out.writeByte(w.ter[p]);
            p = q;
        }
        out.writeInt(w.tick);
        out.writeByte(w.lvl);
        out.writeShort(w.gp[0]);
        out.writeShort(w.gp[1]);
        for (int k = 0; k < World.NI; k++) {
            out.writeInt(w.stock[k]);
            out.writeInt(w.delivered[k]);
        }
        out.writeShort(w.nlist);
        for (int k = 0; k < w.nlist; k++) {
            int i = w.list[k];
            out.writeShort(i);
            out.writeByte(w.bt[i]);
            if (w.bt[i] == World.B_BELT) {
                out.writeByte(w.dir[i] | (w.rc[i] << 2));
                out.writeByte(w.it[i]);
                out.writeByte(w.pr[i]);
            } else {
                out.writeByte(w.dir[i]);
                out.writeByte(w.it[i]);
                out.writeByte(w.a[i]);
                out.writeByte(w.b[i]);
                out.writeByte(w.o[i]);
                out.writeByte(w.ok[i]);
                out.writeByte(w.rc[i]);
                out.writeByte(w.mp[i]);
            }
        }
    }
}
