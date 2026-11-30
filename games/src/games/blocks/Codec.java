package games.blocks;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;

/**
 * Сохранение. Мир не пишется целиком: по зерну генератор строит тот же мир заново,
 * поэтому хранится только РАЗНИЦА с ним. Поток клеток по столбцам: 255 = «как при генерации»,
 * иначе id блока; поток сжат RLE парами (длина 1..255, значение). Нетронутый мир - ~130 байт,
 * каждая перекопанная область - пары по 2 байта на перемену значения.
 * Результат режется на части по 30000 байт (запись RMS на S40 лучше держать до ~30 КБ).
 * Формат версионирован: "NDR2" + байт версии; старый "NDR1" читается и переводится.
 */
final class Codec {
    /** Метка версии 1 ("NDR1") - без заданий, жара и маяка; такие записи переводятся в версию 2. */
    static final int MAGIC1 = 0x4E445231;
    /**
     * Метка "NDR2"; за ней байт номера версии формата: 2 - задания, жар, маяк; 3 - ещё байт
     * настроек сразу после номера (бит 0 - «Экономия»). Пишется 3, читаются 1, 2 и 3.
     */
    static final int MAGIC = 0x4E445232;
    static final int VERSION = 3;
    static final int PART = 30000;
    static final String KEY = "nedra";
    static final int SAME = 255;

    private Codec() {
    }

    static byte[] encode(Play p) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            World w = p.w;
            o.writeInt(MAGIC);
            o.writeByte(VERSION);
            o.writeByte(p.saver ? 1 : 0);
            o.writeInt(w.seed);
            o.writeInt(p.time);
            o.writeInt(p.p.x);
            o.writeInt(p.p.y);
            o.writeInt(p.spawnX);
            o.writeInt(p.spawnY);
            o.writeByte(p.hp);
            o.writeByte(p.facing);
            o.writeByte(p.aim);
            o.writeByte(p.sel);
            o.writeInt(p.leafCount);
            for (int i = 0; i < Play.HOT; i++) {
                o.writeByte(p.hot[i]);
            }
            int n = 0;
            for (int i = 0; i < Blocks.N; i++) {
                if (p.inv[i] > 0) {
                    n++;
                }
            }
            o.writeByte(n);
            for (int i = 0; i < Blocks.N; i++) {
                if (p.inv[i] > 0) {
                    o.writeByte(i);
                    o.writeShort(p.inv[i]);
                }
            }
            // версия 2: задания, жар, итоги, маяк
            o.writeByte(p.quest);
            o.writeShort(p.qProg);
            o.writeShort(p.heat);
            o.writeInt(p.dug);
            o.writeShort(p.maxDepth);
            o.writeBoolean(p.won);
            o.writeShort(p.beaconX);
            o.writeShort(p.beaconY);
            byte[] rle = diffRle(w.t, w.orig);
            o.writeInt(rle.length);
            o.write(rle);
            o.flush();
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    /** RLE разницы: пары (длина, значение), значение SAME - клетка как при генерации. */
    static byte[] diffRle(byte[] t, byte[] orig) {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(512);
        int i = 0;
        int n = t.length;
        while (i < n) {
            int v = t[i] == orig[i] ? SAME : t[i];
            int len = 1;
            while (i + len < n && len < 255) {
                int u = t[i + len] == orig[i + len] ? SAME : t[i + len];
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

    /** Развернуть RLE разницы поверх свежесгенерированного мира; nb - число видов блоков формата. */
    static boolean applyRle(byte[] rle, byte[] t, int nb) {
        int i = 0;
        for (int k = 0; k + 1 < rle.length; k += 2) {
            int len = rle[k] & 0xFF;
            int v = rle[k + 1] & 0xFF;
            if (len == 0 || i + len > t.length || (v != SAME && v >= nb)) {
                return false;
            }
            if (v != SAME) {
                for (int j = 0; j < len; j++) {
                    t[i + j] = (byte) v;
                }
            }
            i += len;
        }
        return i == t.length;
    }

    /**
     * Восстановить игру; null - не наша запись, битая или из будущей версии (тогда игра начинает
     * новый мир, а не падает). Версия 1 переводится: задания проходятся по тому, что уже есть.
     */
    static Play decode(byte[] d) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(d));
            int magic = in.readInt();
            int ver;
            if (magic == MAGIC1) {
                ver = 1;
            } else if (magic == MAGIC) {
                ver = in.readUnsignedByte();
                if (ver < 2 || ver > VERSION) {
                    return null;
                }
            } else {
                return null;
            }
            int flags = ver >= 3 ? in.readUnsignedByte() : 0;
            if ((flags & ~1) != 0) {
                return null;
            }
            int nItems = ver == 1 ? Blocks.N_V1 : Blocks.N;
            int seed = in.readInt();
            World w = Gen.make(seed);
            Play p = new Play(w);
            p.saver = (flags & 1) != 0;
            p.time = in.readInt();
            p.p.x = in.readInt();
            p.p.y = in.readInt();
            p.spawnX = in.readInt();
            p.spawnY = in.readInt();
            p.hp = in.readByte();
            p.facing = in.readByte() < 0 ? -1 : 1;
            p.aim = in.readByte();
            p.sel = in.readByte();
            p.leafCount = in.readInt();
            for (int i = 0; i < Play.HOT; i++) {
                p.hot[i] = in.readUnsignedByte();
                if (p.hot[i] >= nItems) {
                    return null;
                }
            }
            int n = in.readUnsignedByte();
            for (int i = 0; i < n; i++) {
                int id = in.readUnsignedByte();
                if (id >= nItems) {
                    return null;
                }
                p.inv[id] = in.readShort();
            }
            if (ver >= 2) {
                p.quest = in.readUnsignedByte();
                p.qProg = in.readShort();
                p.heat = in.readShort();
                p.dug = in.readInt();
                p.maxDepth = in.readShort();
                p.won = in.readBoolean();
                p.beaconX = in.readShort();
                p.beaconY = in.readShort();
            }
            byte[] rle = new byte[in.readInt()];
            in.readFully(rle);
            if (!applyRle(rle, w.t, ver == 1 ? Blocks.NB_V1 : Blocks.NB)) {
                return null;
            }
            if (p.aim < Play.AIM_UP || p.aim > Play.AIM_DOWN || p.sel < 0 || p.sel >= Play.HOT
                    || p.quest > Quest.QN || p.beaconX >= w.w) {
                return null;
            }
            w.recalcSky();
            w.version++;
            p.fallTop = p.p.y;
            if (p.hp <= 0 || p.hp > Play.HP_MAX) {
                p.hp = Play.HP_MAX;
            }
            if (p.heat < 0 || p.heat > Play.HEAT_MAX) {
                p.heat = 0;
            }
            if (ver == 1) {
                p.maxDepth = p.depth();
                Quest.migrate(p);
                p.msgT = 0;
            }
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    /** Нарезать на части не больше max байт. */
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

    /** Записать в RMS: части "nedra0".."nedraK", потом "nedra" = число частей (как отметка готовности). */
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

    /** Прочитать из RMS; null - сохранения нет. */
    static Play load() {
        byte[] head = games.Save.load(KEY);
        if (head == null || head.length != 1) {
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

    /** Удалить сохранение (новый мир). */
    static void erase() {
        games.Save.delete(KEY);
    }
}
