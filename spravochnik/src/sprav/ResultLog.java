package sprav;

import java.util.Calendar;

import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Item;
import javax.microedition.lcdui.StringItem;
import javax.microedition.rms.RecordStore;

/**
 * Журнал результатов инструментов. Каждый запуск сам дописывается в RMS
 * (без вопросов телефона), а по команде «Журнал в файл» всё уходит одним
 * текстовым файлом на карту - его можно забрать на компьютер для проверки.
 */
final class ResultLog {

    private static final String STORE = "sprav_log";

    private ResultLog() {
    }

    static String formText(Form f) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < f.size(); i++) {
            Item it = f.get(i);
            String label = it.getLabel();
            if (label != null) {
                sb.append(label);
            }
            if (it instanceof StringItem) {
                String t = ((StringItem) it).getText();
                if (t != null) {
                    sb.append(t);
                }
            }
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    static String stamp() {
        Calendar c = Calendar.getInstance();
        int[] v = {c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1,
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND)};
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < v.length; i++) {
            if (v[i] < 10) {
                sb.append('0');
            }
            sb.append(v[i]).append(i == 0 ? "." : i == 1 ? " " : i == 4 ? "" : ":");
        }
        return sb.toString();
    }

    /** Дописать результат. Ошибки журнала не мешают работе инструмента. */
    static synchronized void add(String title, String text) {
        RecordStore rs = null;
        try {
            byte[] b = ("=== " + stamp() + " " + title + " ===\n" + text + "\n").getBytes("UTF-8");
            rs = RecordStore.openRecordStore(STORE, true);
            rs.addRecord(b, 0, b.length);
        } catch (Throwable e) {
            // нет места в RMS - просто не записали
        } finally {
            close(rs);
        }
    }

    static synchronized int count() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, true);
            return rs.getNumRecords();
        } catch (Throwable e) {
            return 0;
        } finally {
            close(rs);
        }
    }

    /** Весь журнал по порядку записи. */
    static synchronized String dump() throws Exception {
        RecordStore rs = RecordStore.openRecordStore(STORE, true);
        try {
            StringBuffer sb = new StringBuffer();
            int next = rs.getNextRecordID();
            for (int id = 1; id < next; id++) {
                try {
                    byte[] b = rs.getRecord(id);
                    if (b != null) {
                        sb.append(new String(b, "UTF-8"));
                    }
                } catch (Exception e) {
                    // удалённая запись
                }
            }
            return sb.toString();
        } finally {
            close(rs);
        }
    }

    static synchronized void clear() {
        try {
            RecordStore.deleteRecordStore(STORE);
        } catch (Throwable e) {
            // и так пусто
        }
    }

    private static void close(RecordStore rs) {
        if (rs != null) {
            try {
                rs.closeRecordStore();
            } catch (Throwable e) {
                // ничего
            }
        }
    }
}
