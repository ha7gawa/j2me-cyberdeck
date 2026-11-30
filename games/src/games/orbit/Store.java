package games.orbit;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;

import games.Save;

/**
 * Сериализация и сохранение прогресса «Орбиты» в RMS (ключ "orbit1") через games.Save.
 */
final class Store {
    private static final String KEY = "orbit1";
    private static final int MAGIC = 0x4F524231; // "ORB1"
    private static final int VER = 1;

    private Store() {
    }

    static boolean hasSave() {
        byte[] b = Save.load(KEY);
        return b != null && b.length >= 16;
    }

    static byte[] encode(World w) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bo);
            out.writeInt(MAGIC);
            out.writeByte(VER);
            out.writeInt(w.credits);
            out.writeInt(w.px);
            out.writeInt(w.py);
            out.writeInt(w.pz);
            out.writeInt(w.vx);
            out.writeInt(w.vy);
            out.writeInt(w.vz);
            out.writeShort(w.yaw);
            out.writeShort(w.pitch);
            out.writeShort(w.hull);
            out.writeShort(w.shield);
            out.writeInt(w.fuel);
            out.writeByte(w.target);
            out.writeBoolean(w.docked);
            out.writeByte(w.dockedSt);
            for (int i = 0; i < World.UPG_N; i++) {
                out.writeByte(w.upg[i]);
            }
            for (int i = 0; i < World.GOOD_N; i++) {
                out.writeByte(w.cargo[i]);
            }
            for (int i = 0; i < World.ST_N; i++) {
                out.writeInt(w.stAng[i]);
            }
            out.writeByte(w.misType);
            out.writeByte(w.misTargetSt);
            out.writeByte(w.misGood);
            out.writeByte(w.misNeed);
            out.writeByte(w.misDone);
            out.writeShort(w.misReward);
            out.writeShort(w.misApMin);
            out.writeShort(w.misPeMin);
            out.writeInt(w.missionsDone);
            out.writeInt(w.piratesKilled);
            out.writeInt(w.totalProfit);
            out.writeInt(w.marketSeed);
            out.writeInt(w.rng);
            out.flush();
            return bo.toByteArray();
        } catch (Throwable e) {
            return null;
        }
    }

    static boolean decode(World w, byte[] b) {
        if (b == null || b.length < 16) {
            return false;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            if (in.readInt() != MAGIC) {
                return false;
            }
            int ver = in.readByte() & 255;
            if (ver != VER) {
                return false;
            }
            w.reset();
            w.credits = Math.max(0, in.readInt());
            w.px = in.readInt();
            w.py = in.readInt();
            w.pz = in.readInt();
            w.vx = in.readInt();
            w.vy = in.readInt();
            w.vz = in.readInt();
            w.yaw = in.readShort() & Fx.ANG_MASK;
            w.pitch = Fx.clamp(in.readShort(), -170, 170);
            w.hull = Fx.clamp(in.readShort(), 1, w.maxHull);
            int sh = in.readShort();
            w.fuel = Math.max(0, in.readInt());
            w.target = Fx.clamp(in.readByte() & 255, 0, World.ST_N - 1);
            w.docked = in.readBoolean();
            w.dockedSt = Fx.clamp(in.readByte() & 255, 0, World.ST_N - 1);
            for (int i = 0; i < World.UPG_N; i++) {
                w.upg[i] = Fx.clamp(in.readByte() & 255, 1, World.UPG_MAX);
            }
            w.shield = Fx.clamp(sh, 0, w.maxShield());
            if (w.fuel > w.maxFuel() * Fx.ONE) {
                w.fuel = w.maxFuel() * Fx.ONE;
            }
            for (int i = 0; i < World.GOOD_N; i++) {
                w.cargo[i] = Fx.clamp(in.readByte() & 255, 0, 64);
            }
            for (int i = 0; i < World.ST_N; i++) {
                w.stAng[i] = in.readInt() & ((Fx.ANG_N << 12) - 1);
            }
            w.misType = Fx.clamp(in.readByte() & 255, 0, 3);
            w.misTargetSt = Fx.clamp(in.readByte() & 255, 0, World.ST_N - 1);
            w.misGood = Fx.clamp(in.readByte() & 255, 0, World.GOOD_N - 1);
            w.misNeed = Fx.clamp(in.readByte() & 255, 0, 32);
            w.misDone = Fx.clamp(in.readByte() & 255, 0, 32);
            w.misReward = Math.max(0, in.readShort());
            w.misApMin = in.readShort();
            w.misPeMin = in.readShort();
            w.missionsDone = Math.max(0, in.readInt());
            w.piratesKilled = Math.max(0, in.readInt());
            w.totalProfit = Math.max(0, in.readInt());
            w.marketSeed = in.readInt();
            w.rng = in.readInt();
            if (w.rng == 0) {
                w.rng = 0x5A3C91E7;
            }
            // Синхронизируем позиции станций и орбиту
            for (int i = 0; i < World.ST_N; i++) {
                int a = w.stAng[i] >> 12;
                int r = World.ST_RAD[i];
                w.stX[i] = r * Fx.cos(a);
                w.stY[i] = r * Fx.sin(a);
                int vCirc = Fx.sqrtFx(Fx.div(World.GM * Fx.ONE, r * Fx.ONE));
                w.stVx[i] = Fx.mul(vCirc, Fx.cos(a + Fx.ANG_QTR));
                w.stVy[i] = Fx.mul(vCirc, Fx.sin(a + Fx.ANG_QTR));
            }
            int savedRng = w.rng;
            w.refreshPrices();
            w.generateOffers(w.dockedSt);
            w.rng = savedRng;
            w.predictOrbit();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    static boolean save(World w) {
        byte[] b = encode(w);
        return b != null && Save.store(KEY, b);
    }

    static boolean load(World w) {
        byte[] b = Save.load(KEY);
        return decode(w, b);
    }
}
