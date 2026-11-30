package games.rogue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Hashtable;

import games.Save;

/**
 * Таблица рекордов (5 лучших), летопись между походами (открытые происхождения, поход дня) и
 * доступ к хранилищу. На телефоне - games.Save (RMS), в тестах - Hashtable mem (RMS на ПК нет).
 *
 * Форматы версионные: рекорды - байт 0x7F + версия (старый формат без версии начинался с числа
 * строк 0..5 и читается как раньше); летопись - 'RGMT' + версия. Испорченное или новее игры -
 * пустая таблица, без падений.
 */
final class Top {
    static final String RUN = "rogue.run", TOP = "rogue.top", META = "rogue.meta";
    static final int MAX = 5, TOP_MARK = 0x7F, TOP_VER = 2, META_MAGIC = 0x52474D54, META_VER = 2;
    /** Если не null - хранилище в памяти (для тестов). */
    static Hashtable mem;

    int n;
    final int[] score = new int[MAX], depth = new int[MAX], lvl = new int[MAX], seed = new int[MAX];
    final String[] who = new String[MAX];

    static byte[] get(String k) {
        return mem != null ? (byte[]) mem.get(k) : Save.load(k);
    }

    static void put(String k, byte[] b) {
        if (mem != null) {
            mem.put(k, b);
        } else {
            Save.store(k, b);
        }
    }

    static void del(String k) {
        if (mem != null) {
            mem.remove(k);
        } else {
            Save.delete(k);
        }
    }

    static Top load() {
        Top t = new Top();
        byte[] b = get(TOP);
        if (b != null && b.length > 0) {
            try {
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
                int c = in.readByte();
                boolean v2 = c == TOP_MARK;
                if (v2) {
                    if (in.readByte() != TOP_VER) {
                        return t;
                    }
                    c = in.readByte();
                }
                for (int i = 0; i < c && i < MAX; i++) {
                    t.score[i] = in.readInt();
                    t.depth[i] = in.readByte();
                    t.lvl[i] = in.readByte();
                    t.who[i] = in.readUTF();
                    t.seed[i] = v2 ? in.readInt() : -1;
                    t.n++;
                }
            } catch (Exception e) {
                t.n = 0;
            }
        }
        return t;
    }

    void save() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeByte(TOP_MARK);
            o.writeByte(TOP_VER);
            o.writeByte(n);
            for (int i = 0; i < n; i++) {
                o.writeInt(score[i]);
                o.writeByte(depth[i]);
                o.writeByte(lvl[i]);
                o.writeUTF(who[i]);
                o.writeInt(seed[i]);
            }
            put(TOP, bo.toByteArray());
        } catch (Exception e) {
            // не записалось - не страшно
        }
    }

    int add(int s, int d, int l, String w) {
        return add(s, d, l, w, -1);
    }

    /** Вставить результат по убыванию очков; вернуть место 0..4 или -1. */
    int add(int s, int d, int l, String w, int sd) {
        int pos = n;
        while (pos > 0 && score[pos - 1] < s) {
            pos--;
        }
        if (pos >= MAX) {
            return -1;
        }
        for (int i = Math.min(n, MAX - 1); i > pos; i--) {
            score[i] = score[i - 1];
            depth[i] = depth[i - 1];
            lvl[i] = lvl[i - 1];
            who[i] = who[i - 1];
            seed[i] = seed[i - 1];
        }
        score[pos] = s;
        depth[pos] = d;
        lvl[pos] = l;
        who[pos] = w;
        seed[pos] = sd;
        if (n < MAX) {
            n++;
        }
        return pos;
    }

    // ================= летопись: что остаётся между походами =================

    /** Походов, побед, лучшая глубина, всего убито; открытые происхождения (биты). */
    static int runs, wins, best, slain, open = 1;
    /** Поход дня: номер дня, лучшие очки и глубина в этот день. */
    static int dDay, dScore, dDepth;
    /** «Экономия»: без тихой анимации (факелы, жар, титул). С версии 2 летописи. */
    static boolean eco;
    /** Условия открытия происхождений (для экрана выбора). */
    static final String[] NEED = {"", "дойти до 4-й глубины", "одолеть 60 чудищ (за все походы)",
        "дойти до 7-й глубины"};

    static void loadMeta() {
        runs = wins = best = slain = dDay = dScore = dDepth = 0;
        open = 1;
        eco = false;
        byte[] b = get(META);
        if (b == null) {
            return;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            int v = in.readInt() == META_MAGIC ? in.readByte() : -1;
            if (v < 1 || v > META_VER) {
                return; // чужое или новее игры - с нуля
            }
            int r = in.readInt(), w = in.readInt(), bd = in.readByte(), k = in.readInt(), op = in.readByte();
            int dd = in.readInt(), ds = in.readInt(), dp = in.readByte();
            boolean ec = v >= 2 && in.readBoolean(); // версия 1 - без «Экономии»
            runs = r;
            wins = w;
            best = bd;
            slain = k;
            open = op | 1;
            dDay = dd;
            dScore = ds;
            dDepth = dp;
            eco = ec;
        } catch (Exception e) {
            runs = wins = best = slain = dDay = dScore = dDepth = 0;
            open = 1;
            eco = false;
        }
    }

    static void saveMeta() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(META_MAGIC);
            o.writeByte(META_VER);
            o.writeInt(runs);
            o.writeInt(wins);
            o.writeByte(best);
            o.writeInt(slain);
            o.writeByte(open);
            o.writeInt(dDay);
            o.writeInt(dScore);
            o.writeByte(dDepth);
            o.writeBoolean(eco);
            put(META, bo.toByteArray());
        } catch (Exception e) {
            // не записалось - откроется в другой раз
        }
    }

    /**
     * Учесть законченный поход. Возвращает биты происхождений, открытых именно сейчас.
     * Для похода дня запоминает лучший результат дня.
     */
    static int record(World w) {
        loadMeta();
        runs++;
        if (w.won) {
            wins++;
        }
        best = Math.max(best, w.depth);
        slain += w.kills;
        int was = open;
        if (best >= 4) {
            open |= 2;
        }
        if (slain >= 60) {
            open |= 4;
        }
        if (best >= 7) {
            open |= 8;
        }
        if (w.day > 0) {
            int s = w.score();
            if (dDay != w.day) {
                dDay = w.day;
                dScore = 0;
                dDepth = 0;
            }
            if (s > dScore) {
                dScore = s;
                dDepth = w.depth;
            }
        }
        saveMeta();
        return open & ~was;
    }
}
