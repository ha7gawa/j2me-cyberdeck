package games.circuit;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import games.Save;

/**
 * Прогресс кампании, рекорды (минимум вентилей и звёзды) и сохранённые платы
 * для всех 14 уровней + Песочницы. Хранится компактно в games.Save ("circuit").
 */
final class Progress {

    static final String KEY = "circuit";
    private static final int MAGIC = 0x43524331; // "CRC1"

    int currentLevel;
    final byte[] stars = new byte[Levels.TOTAL];       // 0..3
    final short[] bestGates = new short[Levels.TOTAL]; // 0 = не пройдено
    final short[] bestTotal = new short[Levels.TOTAL]; // вентили + провода
    final byte[][] boards = new byte[Levels.TOTAL][Circuit.N];
    final boolean[] hasBoard = new boolean[Levels.TOTAL];

    Progress() {
    }

    /** Зафиксировать успешное прохождение уровня; возвращает заработанные звёзды (1..3). */
    int recordWin(int levelId, int gates, int wires) {
        if (levelId < 0 || levelId >= Levels.CAMPAIGN_COUNT) {
            return 0;
        }
        Levels.Level lv = Levels.ALL[levelId];
        int earned = 1;
        if (gates <= lv.parGold) {
            earned = 3;
        } else if (gates <= lv.parSilver) {
            earned = 2;
        }
        if (earned > stars[levelId]) {
            stars[levelId] = (byte) earned;
        }
        int total = gates + wires;
        if (bestGates[levelId] == 0 || gates < bestGates[levelId]) {
            bestGates[levelId] = (short) gates;
            bestTotal[levelId] = (short) total;
        } else if (gates == bestGates[levelId] && (bestTotal[levelId] == 0 || total < bestTotal[levelId])) {
            bestTotal[levelId] = (short) total;
        }
        return earned;
    }

    int solvedCount() {
        int c = 0;
        for (int i = 0; i < Levels.CAMPAIGN_COUNT; i++) {
            if (stars[i] > 0) {
                c++;
            }
        }
        return c;
    }

    int totalStars() {
        int s = 0;
        for (int i = 0; i < Levels.CAMPAIGN_COUNT; i++) {
            s += stars[i];
        }
        return s;
    }

    void storeBoard(int levelId, Circuit c) {
        if (levelId < 0 || levelId >= Levels.TOTAL) {
            return;
        }
        c.packTo(boards[levelId]);
        boolean nonEmpty = false;
        byte[] b = boards[levelId];
        for (int i = 0; i < Circuit.N; i++) {
            if ((b[i] & 0x0F) != 0) {
                nonEmpty = true;
                break;
            }
        }
        hasBoard[levelId] = nonEmpty;
    }

    void restoreBoard(int levelId, Circuit c) {
        if (levelId < 0 || levelId >= Levels.TOTAL) {
            c.clear();
            return;
        }
        if (hasBoard[levelId]) {
            c.unpackFrom(boards[levelId]);
        } else {
            c.clear();
        }
    }

    byte[] toBytes() throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        out.writeInt(MAGIC);
        out.writeByte(currentLevel);
        out.writeByte(Levels.TOTAL);
        for (int i = 0; i < Levels.TOTAL; i++) {
            out.writeByte(stars[i]);
            out.writeShort(bestGates[i]);
            out.writeShort(bestTotal[i]);
            out.writeBoolean(hasBoard[i]);
            if (hasBoard[i]) {
                out.write(boards[i], 0, Circuit.N);
            }
        }
        out.flush();
        return bo.toByteArray();
    }

    boolean fromBytes(byte[] data) {
        if (data == null || data.length < 6) {
            return false;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            if (in.readInt() != MAGIC) {
                return false;
            }
            int cur = in.readByte() & 0xFF;
            int cnt = in.readByte() & 0xFF;
            if (cnt > Levels.TOTAL) {
                cnt = Levels.TOTAL;
            }
            currentLevel = (cur < Levels.TOTAL) ? cur : 0;
            for (int i = 0; i < cnt; i++) {
                stars[i] = in.readByte();
                bestGates[i] = in.readShort();
                bestTotal[i] = in.readShort();
                hasBoard[i] = in.readBoolean();
                if (hasBoard[i]) {
                    in.readFully(boards[i], 0, Circuit.N);
                } else {
                    for (int k = 0; k < Circuit.N; k++) {
                        boards[i][k] = 0;
                    }
                }
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    void load() {
        fromBytes(Save.load(KEY));
    }

    boolean save() {
        try {
            return Save.store(KEY, toBytes());
        } catch (Throwable e) {
            return false;
        }
    }
}
