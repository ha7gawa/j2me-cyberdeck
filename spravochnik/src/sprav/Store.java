package sprav;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Vector;
import javax.microedition.rms.RecordStore;

/** Настройки, место чтения и закладки в RMS (память телефона). */
final class Store {

    private static final String NAME = "sprav";
    private static final int VERSION = 7;

    static int fontSize = 1;      // 0 мелкий, 1 средний, 2 крупный
    static int orient = 0;        // 0 книжная, 1 телефон влево, 2 вправо
    static int zoom = 100;        // масштаб чтения в процентах
    static boolean dark = false;  // тёмное оформление чтения
    static boolean smooth = true; // плавная прокрутка при чтении (выкл. - экономия)
    static int lastChapter = -1;
    static int lastBlock = 0;
    static String lastBook = "";  // "" встроенная книга, иначе адрес файла
    static final Vector bmChapter = new Vector(); // Integer
    static final Vector bmBlock = new Vector();   // Integer
    static final Vector bmLabel = new Vector();   // String
    static final Vector bmBook = new Vector();    // String, адрес книги
    static final Vector library = new Vector();   // String, найденные книги

    private Store() {
    }

    static void load() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(NAME, true);
            if (rs.getNumRecords() == 0) {
                return;
            }
            DataInputStream in = new DataInputStream(
                    new ByteArrayInputStream(rs.getRecord(1)));
            int ver = in.readInt();
            if (ver < 1 || ver > VERSION) {
                return;
            }
            fontSize = in.readInt();
            lastChapter = in.readInt();
            lastBlock = in.readInt();
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                bmChapter.addElement(new Integer(in.readInt()));
                bmBlock.addElement(new Integer(in.readInt()));
                bmLabel.addElement(in.readUTF());
            }
            if (ver >= 2) {
                orient = in.readInt();
            }
            for (int i = 0; i < n; i++) {
                bmBook.addElement("");
            }
            if (ver >= 3) {
                lastBook = in.readUTF();
                for (int i = 0; i < n; i++) {
                    bmBook.setElementAt(in.readUTF(), i);
                }
            }
            if (ver >= 4) {
                int k = in.readInt();
                for (int i = 0; i < k; i++) {
                    library.addElement(in.readUTF());
                }
            }
            if (ver >= 5) {
                zoom = in.readInt();
            }
            if (ver >= 6) {
                dark = in.readInt() != 0;
            }
            if (ver >= 7) {
                smooth = in.readInt() != 0;
            }
        } catch (Exception e) {
            // повреждённые данные: начинаем с чистого листа
        } finally {
            close(rs);
        }
    }

    static void save() {
        RecordStore rs = null;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeInt(VERSION);
            out.writeInt(fontSize);
            out.writeInt(lastChapter);
            out.writeInt(lastBlock);
            out.writeInt(bmChapter.size());
            for (int i = 0; i < bmChapter.size(); i++) {
                out.writeInt(((Integer) bmChapter.elementAt(i)).intValue());
                out.writeInt(((Integer) bmBlock.elementAt(i)).intValue());
                out.writeUTF((String) bmLabel.elementAt(i));
            }
            out.writeInt(orient);
            out.writeUTF(lastBook);
            for (int i = 0; i < bmBook.size(); i++) {
                out.writeUTF((String) bmBook.elementAt(i));
            }
            out.writeInt(library.size());
            for (int i = 0; i < library.size(); i++) {
                out.writeUTF((String) library.elementAt(i));
            }
            out.writeInt(zoom);
            out.writeInt(dark ? 1 : 0);
            out.writeInt(smooth ? 1 : 0);
            byte[] d = bos.toByteArray();
            rs = RecordStore.openRecordStore(NAME, true);
            if (rs.getNumRecords() == 0) {
                rs.addRecord(d, 0, d.length);
            } else {
                rs.setRecord(1, d, 0, d.length);
            }
        } catch (Exception e) {
            // нет места в RMS: просто не сохраняем
        } finally {
            close(rs);
        }
    }

    static void addBookmark(String book, int ch, int block, String label) {
        bmBook.addElement(book);
        bmChapter.addElement(new Integer(ch));
        bmBlock.addElement(new Integer(block));
        bmLabel.addElement(label);
        save();
    }

    static void removeBookmark(int i) {
        bmBook.removeElementAt(i);
        bmChapter.removeElementAt(i);
        bmBlock.removeElementAt(i);
        bmLabel.removeElementAt(i);
        save();
    }

    private static void close(RecordStore rs) {
        if (rs != null) {
            try {
                rs.closeRecordStore();
            } catch (Exception e) {
                // ignore
            }
        }
    }
}
