package jmec.ui;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Vector;

import javax.microedition.rms.RecordEnumeration;
import javax.microedition.rms.RecordStore;

/**
 * Исходники проектов во внутренней памяти программы (RMS).
 * К RMS телефон пускает без вопросов о разрешении, в отличие от карты.
 * Запись: проект, имя файла, текст. Настройки в отдельном хранилище.
 */
final class Store {

    private static final String SRC = "jmec_src";
    private static final String CFG = "jmec_cfg";

    private Store() {
    }

    static final class Entry {
        int id;
        String project;
        String file;
        String text;
    }

    private static Entry decode(int id, byte[] b) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
        Entry e = new Entry();
        e.id = id;
        e.project = in.readUTF();
        e.file = in.readUTF();
        e.text = in.readUTF();
        return e;
    }

    private static byte[] encode(String project, String file, String text) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        out.writeUTF(project);
        out.writeUTF(file);
        out.writeUTF(text);
        out.flush();
        return bo.toByteArray();
    }

    /** Все записи; с текстом, если full. */
    static Vector all() throws Exception {
        Vector v = new Vector();
        RecordStore rs = RecordStore.openRecordStore(SRC, true);
        try {
            RecordEnumeration en = rs.enumerateRecords(null, null, false);
            while (en.hasNextElement()) {
                int id = en.nextRecordId();
                v.addElement(decode(id, rs.getRecord(id)));
            }
            en.destroy();
        } finally {
            rs.closeRecordStore();
        }
        return v;
    }

    static Vector projects() throws Exception {
        Vector all = all();
        Vector names = new Vector();
        for (int i = 0; i < all.size(); i++) {
            String p = ((Entry) all.elementAt(i)).project;
            if (!names.contains(p)) {
                names.addElement(p);
            }
        }
        sort(names);
        return names;
    }

    static Vector files(String project) throws Exception {
        Vector all = all();
        Vector res = new Vector();
        for (int i = 0; i < all.size(); i++) {
            Entry e = (Entry) all.elementAt(i);
            if (e.project.equals(project)) {
                res.addElement(e);
            }
        }
        return res;
    }

    /** Создать или заменить файл. */
    static void save(String project, String file, String text) throws Exception {
        byte[] b = encode(project, file, text);
        RecordStore rs = RecordStore.openRecordStore(SRC, true);
        try {
            RecordEnumeration en = rs.enumerateRecords(null, null, false);
            int found = -1;
            while (en.hasNextElement()) {
                int id = en.nextRecordId();
                Entry e = decode(id, rs.getRecord(id));
                if (e.project.equals(project) && e.file.equals(file)) {
                    found = id;
                    break;
                }
            }
            en.destroy();
            if (found >= 0) {
                rs.setRecord(found, b, 0, b.length);
            } else {
                rs.addRecord(b, 0, b.length);
            }
        } finally {
            rs.closeRecordStore();
        }
    }

    static void delete(int id) throws Exception {
        RecordStore rs = RecordStore.openRecordStore(SRC, true);
        try {
            rs.deleteRecord(id);
        } finally {
            rs.closeRecordStore();
        }
    }

    static String getSetting(String key) {
        try {
            RecordStore rs = RecordStore.openRecordStore(CFG, true);
            try {
                RecordEnumeration en = rs.enumerateRecords(null, null, false);
                while (en.hasNextElement()) {
                    DataInputStream in = new DataInputStream(new ByteArrayInputStream(en.nextRecord()));
                    if (in.readUTF().equals(key)) {
                        return in.readUTF();
                    }
                }
            } finally {
                rs.closeRecordStore();
            }
        } catch (Exception e) {
            // нет настройки
        }
        return null;
    }

    static void setSetting(String key, String value) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        out.writeUTF(key);
        out.writeUTF(value);
        byte[] b = bo.toByteArray();
        RecordStore rs = RecordStore.openRecordStore(CFG, true);
        try {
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
                rs.setRecord(found, b, 0, b.length);
            } else {
                rs.addRecord(b, 0, b.length);
            }
        } finally {
            rs.closeRecordStore();
        }
    }

    static void sort(Vector v) {
        for (int i = 1; i < v.size(); i++) {
            String x = (String) v.elementAt(i);
            int j = i - 1;
            while (j >= 0 && ((String) v.elementAt(j)).compareTo(x) > 0) {
                v.setElementAt(v.elementAt(j), j + 1);
                j--;
            }
            v.setElementAt(x, j + 1);
        }
    }
}
