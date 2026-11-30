package games;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;

import javax.microedition.rms.RecordEnumeration;
import javax.microedition.rms.RecordStore;

/**
 * Сохранения игр в RMS: запись = имя (UTF) + длина + байты. Один RecordStore "games".
 * Размер одной записи на S40 лучше держать до ~30 КБ.
 */
public final class Save {
    private static final String RS = "games";

    private Save() {
    }

    /** Байты по имени или null. */
    public static byte[] load(String key) {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(RS, true);
            RecordEnumeration en = rs.enumerateRecords(null, null, false);
            while (en.hasNextElement()) {
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(en.nextRecord()));
                if (in.readUTF().equals(key)) {
                    byte[] b = new byte[in.readInt()];
                    in.readFully(b);
                    return b;
                }
            }
        } catch (Throwable e) {
            // нет хранилища или записи - начать заново
        } finally {
            close(rs);
        }
        return null;
    }

    /** Записать (заменить) байты под именем. false - не получилось (мало места). */
    public static boolean store(String key, byte[] data) {
        RecordStore rs = null;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bo);
            out.writeUTF(key);
            out.writeInt(data.length);
            out.write(data);
            byte[] rec = bo.toByteArray();
            rs = RecordStore.openRecordStore(RS, true);
            RecordEnumeration en = rs.enumerateRecords(null, null, false);
            int found = -1;
            while (en.hasNextElement()) {
                int id = en.nextRecordId();
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(id)));
                if (in.readUTF().equals(key)) {
                    found = id;
                    break;
                }
            }
            en.destroy();
            if (found >= 0) {
                rs.setRecord(found, rec, 0, rec.length);
            } else {
                rs.addRecord(rec, 0, rec.length);
            }
            return true;
        } catch (Throwable e) {
            return false;
        } finally {
            close(rs);
        }
    }

    /** Удалить запись (например, после смерти в рогалике). */
    public static void delete(String key) {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(RS, true);
            RecordEnumeration en = rs.enumerateRecords(null, null, false);
            while (en.hasNextElement()) {
                int id = en.nextRecordId();
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(id)));
                if (in.readUTF().equals(key)) {
                    rs.deleteRecord(id);
                    break;
                }
            }
            en.destroy();
        } catch (Throwable e) {
            // нечего удалять
        } finally {
            close(rs);
        }
    }

    private static void close(RecordStore rs) {
        if (rs != null) {
            try {
                rs.closeRecordStore();
            } catch (Throwable e) {
                // уже закрыто
            }
        }
    }
}
