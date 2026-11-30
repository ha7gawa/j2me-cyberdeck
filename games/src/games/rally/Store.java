package games.rally;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Hashtable;

import games.Save;
import games.racecore.Mth;

/**
 * Что «Ралли» хранит в памяти телефона (RMS, через games.Save):
 *   "rally"         - настройки, выбранная машина, лучшие времена с отсечками по этапам и машинам;
 *   "rally.g<N>c<M>" - призрак лучшего заезда этапа N на машине M: не координаты, а нажатия по шагам
 *                    физики, сжатые повторами (байт клавиш + число шагов). Физика детерминирована,
 *                    поэтому машина-призрак повторяет заезд точь-в-точь. Заезд 1:10 - 1-3 КБ.
 * Версия физики VER: если формулы поменялись, старые призраки поедут иначе - их и времена не грузим
 * (4 - привод, коробка, три машины).
 */
final class Store {
    static final int VER = 4;
    static final String KEY = "rally";
    /** Для тестов: вместо RMS - таблица в памяти. */
    static Hashtable mem;

    /** Лучшее время и отсечки: [машина][этап]. */
    final int[][] best = new int[Cars.N][Track.count()];
    final int[][][] split = new int[Cars.N][Track.count()][2];
    boolean autoGas = true, ghostOn = true;
    /** «Экономия»: заезд не чаще 20 кадров в секунду. */
    boolean eco;
    /** Выбранная машина. */
    int car = Cars.DEFAULT;

    static byte[] get(String k) {
        if (mem != null) {
            return (byte[]) mem.get(k);
        }
        return Save.load(k);
    }

    static boolean put(String k, byte[] b) {
        if (mem != null) {
            mem.put(k, b);
            return true;
        }
        return Save.store(k, b);
    }

    void load() {
        byte[] b = get(KEY);
        if (b == null) {
            return;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            int ver = in.readInt();
            autoGas = in.readBoolean();
            ghostOn = in.readBoolean();
            if (ver != VER) {
                return;             // старая физика: настройки оставить, времена - нет
            }
            eco = in.readBoolean();
            car = Mth.clamp(in.readInt(), 0, Cars.N - 1);
            int nc = in.readInt(), ns = in.readInt();
            for (int c = 0; c < nc; c++) {
                for (int i = 0; i < ns; i++) {
                    int bt = in.readInt(), s0 = in.readInt(), s1 = in.readInt();
                    if (c < Cars.N && i < Track.count()) {
                        best[c][i] = bt;
                        split[c][i][0] = s0;
                        split[c][i][1] = s1;
                    }
                }
            }
        } catch (Exception e) {
            // испорчено - начать заново
        }
    }

    boolean save() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bo);
            out.writeInt(VER);
            out.writeBoolean(autoGas);
            out.writeBoolean(ghostOn);
            out.writeBoolean(eco);
            out.writeInt(car);
            out.writeInt(Cars.N);
            out.writeInt(Track.count());
            for (int c = 0; c < Cars.N; c++) {
                for (int i = 0; i < Track.count(); i++) {
                    out.writeInt(best[c][i]);
                    out.writeInt(split[c][i][0]);
                    out.writeInt(split[c][i][1]);
                }
            }
            return put(KEY, bo.toByteArray());
        } catch (Exception e) {
            return false;
        }
    }

    /** Сжать нажатия: пары (клавиши, повторов 1..255). */
    static byte[] pack(byte[] in, int n) {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        try {
            out.writeInt(VER);
            out.writeInt(n);
            int i = 0;
            while (i < n) {
                int v = in[i];
                int run = 1;
                while (i + run < n && in[i + run] == v && run < 255) {
                    run++;
                }
                out.writeByte(v);
                out.writeByte(run);
                i += run;
            }
        } catch (Exception e) {
            return null;
        }
        return bo.toByteArray();
    }

    /** Разжать в массив нажатий (или null, если версия другая/испорчено). */
    static byte[] unpack(byte[] b) {
        if (b == null) {
            return null;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            if (in.readInt() != VER) {
                return null;
            }
            int n = in.readInt();
            if (n <= 0 || n > RallyGame.MAX_STEPS) {
                return null;
            }
            byte[] r = new byte[n];
            int i = 0;
            while (i < n) {
                byte v = in.readByte();
                int run = in.readUnsignedByte();
                for (int k = 0; k < run && i < n; k++) {
                    r[i++] = v;
                }
            }
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    static byte[] loadGhost(int stage, int car) {
        return unpack(get(KEY + ".g" + stage + "c" + car));
    }

    static boolean saveGhost(int stage, int car, byte[] rec, int n) {
        byte[] p = pack(rec, n);
        return p != null && put(KEY + ".g" + stage + "c" + car, p);
    }
}
