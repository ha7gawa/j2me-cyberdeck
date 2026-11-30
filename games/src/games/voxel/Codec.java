package games.voxel;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;

/**
 * Сохранение «Тверди». Мир целиком не пишется: по зерну генератор строит тот же остров,
 * поэтому хранятся только изменённые клетки (биты World.mod). Поток клеток по порядку
 * индексов: SAME = «как при генерации», иначе id блока; поток сжат RLE парами
 * (длина 1..255, значение). Нетронутый мир - ~450 байт, каждое изменение - пара-две байт.
 * Результат режется на части по 30000 байт (запись RMS на S40 лучше держать до ~30 КБ).
 *
 * Версия 2 («TVD2»): версия генератора, режим, экономия, сутки и день, игрок, панель песочницы,
 * сумка (16 ячеек), задания (шаг и 8 счётчиков), итоги, ростки (клетка и сколько расти), RLE.
 * Версия 1 («TVD1», первая «Твердь») загружается как песочница на генераторе версии 1:
 * мир тот же до клетки, время суток пересчитано (сутки стали вдвое длиннее).
 * Всё проверяется: чужая, обрезанная, с лишними байтами или с неверными id запись не грузится.
 */
final class Codec {
    static final int MAGIC1 = 0x54564431; // "TVD1" - первая «Твердь»
    static final int MAGIC = 0x54564432;  // "TVD2"
    static final int PART = 30000;
    static final String KEY = "tverd";
    static final int SAME = 255;

    private Codec() {
    }

    static byte[] encode(Play p) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(MAGIC);
            o.writeInt(p.w.seed);
            o.writeByte(p.w.gen);
            o.writeByte((p.quest ? 1 : 0) | (p.eco ? 2 : 0) | (p.q.early ? 4 : 0));
            o.writeInt(p.time);
            o.writeShort(p.day);
            o.writeInt(p.x);
            o.writeInt(p.y);
            o.writeInt(p.z);
            o.writeShort(p.yaw);
            o.writeByte(p.look);
            o.writeByte(p.sel);
            for (int i = 0; i < 8; i++) {
                o.writeByte(p.hot[i]);
            }
            for (int i = 0; i < Inv.SLOTS; i++) {
                o.writeByte(p.inv.id[i]);
                o.writeByte(p.inv.n[i]);
            }
            o.writeByte(p.q.stage);
            for (int i = 0; i < Quest.N; i++) {
                o.writeByte(p.q.c[i]);
            }
            o.writeInt(p.broken);
            o.writeInt(p.placed);
            o.writeInt(p.crafted);
            o.writeInt(p.played);
            o.writeShort(p.chill);
            Life l = p.life;
            o.writeByte(l.nSprout);
            for (int i = 0; i < l.nSprout; i++) {
                o.writeInt(l.sprout[i]);
                o.writeShort(Math.min(l.grow[i], 32767));
            }
            byte[] rle = diffRle(p.w);
            o.writeInt(rle.length);
            o.write(rle);
            o.flush();
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    /** RLE изменений: пары (длина, значение); значение SAME - клетка как при генерации. */
    static byte[] diffRle(World w) {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1024);
        byte[] t = w.b;
        int n = t.length;
        int i = 0;
        while (i < n) {
            int v = w.modified(i) ? t[i] : SAME;
            int len = 1;
            while (i + len < n && len < 255) {
                int k = i + len;
                int u = w.modified(k) ? t[k] : SAME;
                if (u != v) {
                    break;
                }
                len++;
            }
            bo.write(len);
            bo.write(v);
            i += len;
        }
        return bo.toByteArray();
    }

    /** Развернуть изменения поверх свежего мира. false - данные битые. */
    static boolean applyRle(byte[] rle, World w) {
        byte[] t = w.b;
        int i = 0;
        for (int k = 0; k + 1 < rle.length; k += 2) {
            int len = rle[k] & 0xFF;
            int v = rle[k + 1] & 0xFF;
            if (len == 0 || i + len > t.length || (v != SAME && v >= Blk.N)) {
                return false;
            }
            if (v != SAME) {
                for (int j = 0; j < len; j++) {
                    t[i + j] = (byte) v;
                    w.mod[(i + j) >> 3] |= (byte) (1 << ((i + j) & 7));
                }
            }
            i += len;
        }
        return i == t.length && (rle.length & 1) == 0;
    }

    /** Восстановить игру; null - не наша запись или битая. */
    static Play decode(byte[] d) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(d));
            int magic = in.readInt();
            if (magic == MAGIC1) {
                return decodeV1(in);
            }
            if (magic != MAGIC) {
                return null;
            }
            int seed = in.readInt();
            int gen = in.readByte();
            int flags = in.readByte();
            if (gen < 1 || gen > Gen.VERSION || (flags & ~7) != 0) {
                return null;
            }
            World w = Gen.make(seed, gen);
            Play p = new Play(w, (flags & 1) != 0);
            p.eco = (flags & 2) != 0;
            p.q.early = (flags & 4) != 0;
            p.time = in.readInt();
            p.day = in.readShort();
            p.x = in.readInt();
            p.y = in.readInt();
            p.z = in.readInt();
            p.yaw = in.readShort() & (Mth.ANG - 1);
            p.look = in.readByte();
            p.sel = in.readByte();
            if (p.time < 0 || p.time >= Play.DAY || p.day < 0 || p.sel < 0 || p.sel >= Inv.HOTBAR
                    || p.look < -Play.LOOK_MAX || p.look > Play.LOOK_MAX) {
                return null;
            }
            for (int i = 0; i < 8; i++) {
                p.hot[i] = in.readByte();
                if (!Blk.placeable(p.hot[i])) {
                    return null;
                }
            }
            for (int i = 0; i < Inv.SLOTS; i++) {
                int id = in.readByte(), n = in.readByte();
                boolean ok = id == 0 ? n == 0 : id > 0 && id < Blk.ITEMS && Blk.NAME[id] != null
                        && (id >= Blk.N || Blk.placeable(id)) && n > 0 && n <= Inv.max(id);
                if (!ok) {
                    return null;
                }
                p.inv.id[i] = (byte) id;
                p.inv.n[i] = (byte) n;
            }
            p.q.stage = in.readByte();
            if (p.q.stage < 0 || p.q.stage > Quest.N) {
                return null;
            }
            for (int i = 0; i < Quest.N; i++) {
                p.q.c[i] = in.readByte();
                if (p.q.c[i] < 0 || p.q.c[i] > 99) {
                    return null;
                }
            }
            p.broken = in.readInt();
            p.placed = in.readInt();
            p.crafted = in.readInt();
            p.played = in.readInt();
            p.chill = in.readShort();
            int ns = in.readByte();
            if (ns < 0 || ns > Life.SPROUTS || p.chill < 0 || p.chill > Play.CHILL) {
                return null;
            }
            int[] cell = new int[ns], grow = new int[ns];
            for (int i = 0; i < ns; i++) {
                cell[i] = in.readInt();
                grow[i] = in.readShort();
                if (cell[i] < 0 || cell[i] >= World.CELLS || grow[i] < 0) {
                    return null;
                }
            }
            int n = in.readInt();
            if (n < 0 || n > 4 * World.CELLS) {
                return null;
            }
            byte[] rle = new byte[n];
            in.readFully(rle);
            if (in.available() != 0 || !applyRle(rle, w)) {
                return null;
            }
            finish(p);
            p.life.scanSprouts(cell, grow, ns);
            p.bannerT = 0;
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    /** Сохранение первой «Тверди» (TVD1): песочница на старом генераторе. */
    private static Play decodeV1(DataInputStream in) throws java.io.IOException {
        World w = Gen.make(in.readInt(), 1);
        Play p = new Play(w, false);
        int t = in.readInt();
        if (t < 0 || t >= Play.DAY / 2) {
            t = 0;
        }
        p.time = t * 2;   // сутки стали вдвое длиннее: то же время дня
        p.x = in.readInt();
        p.y = in.readInt();
        p.z = in.readInt();
        p.yaw = in.readShort() & (Mth.ANG - 1);
        p.look = in.readByte();
        p.sel = in.readByte();
        if (p.sel < 0 || p.sel >= Inv.HOTBAR) {
            p.sel = 0;
        }
        if (p.look < -Play.LOOK_MAX || p.look > Play.LOOK_MAX) {
            p.look = 0;
        }
        int n = in.readInt();
        if (n < 0 || n > 4 * World.CELLS) {
            return null;
        }
        byte[] rle = new byte[n];
        in.readFully(rle);
        if (in.available() != 0 || !applyRle(rle, w)) {
            return null;
        }
        finish(p);
        p.life.scanSprouts(null, null, 0);
        p.say("Старый остров: песочница");
        return p;
    }

    /** После загрузки: высоты столбцов, свет ламп, чувства, прицел. */
    private static void finish(Play p) {
        p.w.columns();
        p.w.relightAll();
        p.senses();
        p.aim();
    }

    static byte[][] split(byte[] d, int max) {
        int k = (d.length + max - 1) / max;
        if (k == 0) {
            k = 1;
        }
        byte[][] r = new byte[k][];
        for (int i = 0; i < k; i++) {
            int off = i * max;
            int len = Math.min(max, d.length - off);
            r[i] = new byte[len];
            System.arraycopy(d, off, r[i], 0, len);
        }
        return r;
    }

    static byte[] join(byte[][] parts) {
        int n = 0;
        for (int i = 0; i < parts.length; i++) {
            n += parts[i].length;
        }
        byte[] d = new byte[n];
        int off = 0;
        for (int i = 0; i < parts.length; i++) {
            System.arraycopy(parts[i], 0, d, off, parts[i].length);
            off += parts[i].length;
        }
        return d;
    }

    /** Записать в RMS: части "tverd0".."tverdK", потом "tverd" = число частей (отметка готовности). */
    static boolean save(Play p) {
        byte[] d = encode(p);
        if (d == null) {
            return false;
        }
        byte[][] parts = split(d, PART);
        for (int i = 0; i < parts.length; i++) {
            if (!games.Save.store(KEY + i, parts[i])) {
                return false;
            }
        }
        return games.Save.store(KEY, new byte[] {(byte) parts.length});
    }

    static Play load() {
        byte[] head = games.Save.load(KEY);
        if (head == null || head.length != 1 || head[0] <= 0) {
            return null;
        }
        byte[][] parts = new byte[head[0]][];
        for (int i = 0; i < parts.length; i++) {
            parts[i] = games.Save.load(KEY + i);
            if (parts[i] == null) {
                return null;
            }
        }
        return decode(join(parts));
    }

    static void erase() {
        games.Save.delete(KEY);
    }
}
