package games.luchina;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Hashtable;

import games.Crc;
import games.Save;

/**
 * Сохранение «Лучины» в RMS (games.Save, запись "luchina"): «LUC» + версия + длина + данные +
 * CRC-32 данных. Битая, обрезанная, чужая версия или числа вне пределов - запись не берётся,
 * начинается новая игра (и ничего не падает). Настройки лежат в той же записи.
 */
final class Store {
    static final String KEY = "luchina";
    static final String TOWER_KEY = "luchina_tower";
    static final int VER = 1;
    /** Для тестов: сохранения в памяти вместо RMS. */
    static Hashtable mem;

    boolean eco, autoCam = true, sound = true;
    int towerBest, towerRuns;

    private Store() {
    }

    static Store create() {
        return new Store();
    }

    static byte[] read() {
        if (mem != null) {
            return (byte[]) mem.get(KEY);
        }
        return Save.load(KEY);
    }

    static boolean write(byte[] b) {
        if (mem != null) {
            mem.put(KEY, b);
            return true;
        }
        return Save.store(KEY, b);
    }

    /** Есть ли пригодное сохранение. */
    static boolean exists() {
        byte[] b = read();
        return b != null && payload(b) != null;
    }

    /** Данные после проверки заголовка и CRC или null. */
    static byte[] payload(byte[] b) {
        try {
            if (b == null || b.length < 13 || b[0] != 'L' || b[1] != 'U' || b[2] != 'C') {
                return null;
            }
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            in.skipBytes(3);
            int ver = in.readUnsignedShort();
            int len = in.readInt();
            if (ver != VER || len < 0 || len != b.length - 13) {
                return null;
            }
            byte[] p = new byte[len];
            in.readFully(p);
            int crc = in.readInt();
            if (crc != Crc.bytes(0xFFFFFFFF, p, 0, len)) {
                return null;
            }
            return p;
        } catch (Throwable e) {
            return null;
        }
    }

    /** Упаковать игру и настройки. */
    byte[] pack(Sim s) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(s.sparks);
            o.writeByte(s.lv[0]);
            o.writeByte(s.lv[1]);
            o.writeByte(s.lv[2]);
            o.writeByte(s.flasksMax);
            o.writeByte(s.flint);
            o.writeByte(s.weapons);
            o.writeByte(s.weapon);
            for (int i = 0; i < 4; i++) {
                o.writeByte(s.upg[i]);
            }
            o.writeByte(s.litMask);
            o.writeByte(s.rest);
            o.writeShort(s.items);
            o.writeByte(s.bossDead);
            o.writeInt(s.deaths);
            o.writeBoolean(s.dropOn);
            o.writeInt(s.dropX);
            o.writeInt(s.dropZ);
            o.writeInt(s.dropY);
            o.writeInt(s.dropAmt);
            int gates = (s.w.gateOpen[0] ? 1 : 0) | (s.w.gateOpen[1] ? 2 : 0) | (s.w.gateOpen[2] ? 4 : 0);
            o.writeByte(gates);
            o.writeBoolean(s.w.elOn);
            o.writeBoolean(s.w.elH == World.EL_TOP);
            o.writeBoolean(eco);
            o.writeBoolean(autoCam);
            o.writeBoolean(sound);
            o.writeInt(s.tick);
            o.flush();
            byte[] p = bo.toByteArray();
            ByteArrayOutputStream b2 = new ByteArrayOutputStream();
            DataOutputStream h = new DataOutputStream(b2);
            h.writeByte('L');
            h.writeByte('U');
            h.writeByte('C');
            h.writeShort(VER);
            h.writeInt(p.length);
            h.write(p);
            h.writeInt(Crc.bytes(0xFFFFFFFF, p, 0, p.length));
            h.flush();
            return b2.toByteArray();
        } catch (Throwable e) {
            return null;
        }
    }

    boolean save(Sim s) {
        byte[] b = pack(s);
        return b != null && write(b);
    }

    /** Только настройки (на титуле, без игры). */
    void loadSettings() {
        loadTower();
        byte[] p = payload(read());
        if (p == null) {
            return;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(p));
            in.skipBytes(p.length - 7);
            eco = in.readBoolean();
            autoCam = in.readBoolean();
            sound = in.readBoolean();
        } catch (Throwable e) {
            // настройки по умолчанию
        }
    }

    void loadTower() {
        try {
            byte[] b = mem != null ? (byte[]) mem.get(TOWER_KEY) : Save.load(TOWER_KEY);
            if (b != null && b.length == 10 && b[0] == 'T' && b[1] == 'W') {
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(b, 2, 8));
                int best = in.readInt();
                int runs = in.readInt();
                if (best >= 0 && best < 10000 && runs >= 0 && runs < 1000000) {
                    towerBest = best;
                    towerRuns = runs;
                }
            }
        } catch (Throwable e) {
            // ignore
        }
    }

    void recordTower(int floor) {
        towerRuns++;
        if (floor > towerBest) {
            towerBest = floor;
        }
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeByte('T');
            o.writeByte('W');
            o.writeInt(towerBest);
            o.writeInt(towerRuns);
            o.flush();
            byte[] b = bo.toByteArray();
            if (mem != null) {
                mem.put(TOWER_KEY, b);
            } else {
                Save.store(TOWER_KEY, b);
            }
        } catch (Throwable e) {
            // ignore
        }
    }

    /** Загрузить игру в s; false - сохранения нет или оно негодное (s не тронут). */
    boolean load(Sim s) {
        return unpack(read(), s);
    }

    boolean unpack(byte[] b, Sim s) {
        byte[] p = payload(b);
        if (p == null) {
            return false;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(p));
            int sparks = in.readInt();
            int l0 = in.readUnsignedByte(), l1 = in.readUnsignedByte(), l2 = in.readUnsignedByte();
            int fm = in.readUnsignedByte(), flint = in.readUnsignedByte();
            int weapons = in.readUnsignedByte(), weapon = in.readUnsignedByte();
            int[] upg = new int[4];
            for (int i = 0; i < 4; i++) {
                upg[i] = in.readUnsignedByte();
            }
            int lit = in.readUnsignedByte(), rest = in.readUnsignedByte();
            int items = in.readUnsignedShort();
            int bossDead = in.readUnsignedByte();
            int deaths = in.readInt();
            boolean dropOn = in.readBoolean();
            int dx = in.readInt(), dz = in.readInt(), dy = in.readInt(), da = in.readInt();
            int gates = in.readUnsignedByte();
            boolean elOn = in.readBoolean(), elTop = in.readBoolean();
            boolean e1 = in.readBoolean(), e2 = in.readBoolean(), e3 = in.readBoolean();
            int tick = in.readInt();
            // пределы: что угодно другое - не наше сохранение
            boolean ok = sparks >= 0 && sparks < 10000000 && l0 <= 40 && l1 <= 40 && l2 <= 40 && fm >= Defs.FLASKS0
                && fm <= Defs.FLASKS0 + 2 && flint <= 3 && (weapons & 1) != 0 && weapons < 16 && weapon < 4
                && (weapons & (1 << weapon)) != 0 && lit < 8 && rest < 3 && items < 256 && bossDead < 4
                && deaths >= 0 && gates < 8 && tick >= 0;
            for (int i = 0; i < 4; i++) {
                ok &= upg[i] <= Defs.UPG_MAX;
            }
            if (dropOn) {
                ok &= dx > 0 && dz > 0 && dx < World.MW * 256 && dz < World.MH * 256 && da > 0 && da < 10000000
                    && dy > -20 * 256 && dy < 10 * 256;
            }
            if (!ok) {
                return false;
            }
            s.sparks = sparks;
            s.lv[0] = l0;
            s.lv[1] = l1;
            s.lv[2] = l2;
            s.flasksMax = fm;
            s.flint = flint;
            s.weapons = weapons;
            s.weapon = weapon;
            for (int i = 0; i < 4; i++) {
                s.upg[i] = upg[i];
            }
            s.litMask = lit;
            s.items = items;
            s.bossDead = bossDead;
            s.deaths = deaths;
            s.dropOn = dropOn;
            s.dropX = dx;
            s.dropZ = dz;
            s.dropY = dy;
            s.dropAmt = da;
            World w = s.w;
            w.gateOpen[0] = (gates & 1) != 0;
            w.gateOpen[1] = (gates & 2) != 0;
            w.gateOpen[2] = (gates & 4) != 0 || (bossDead & 1) != 0;
            w.elOn = elOn;
            w.elH = elTop ? World.EL_TOP : World.EL_BOT;
            w.elDir = 0;
            w.fogOn[0] = (bossDead & 1) == 0;
            w.fogOn[1] = (bossDead & 2) == 0;
            w.applyDynamic();
            eco = e1;
            autoCam = e2;
            sound = e3;
            s.autoCam = e2;
            s.tick = tick;
            s.respawnAt(rest);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
