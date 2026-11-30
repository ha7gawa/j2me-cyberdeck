package sprav;

import java.io.OutputStream;
import java.util.Calendar;
import java.util.Enumeration;
import java.util.Vector;

import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.io.file.FileSystemRegistry;

/**
 * Запись текстового отчёта на карту памяти: папка Reports в корне карты
 * (если создать нельзя - прямо в корень). Сначала карта, потом память телефона.
 * Телефон спросит разрешение на запись - это нормально для неподписанной программы.
 */
final class Report {

    private Report() {
    }

    /** Имя вида префикс_ГГГГММДД_ччмм.txt по часам телефона. */
    static String name(String prefix) {
        Calendar c = Calendar.getInstance();
        return prefix + "_" + c.get(Calendar.YEAR) + two(c.get(Calendar.MONTH) + 1)
                + two(c.get(Calendar.DAY_OF_MONTH)) + "_" + two(c.get(Calendar.HOUR_OF_DAY))
                + two(c.get(Calendar.MINUTE)) + ".txt";
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : Integer.toString(v);
    }

    /** Записать текст в UTF-8. Возвращает полный адрес файла. */
    static String save(String fileName, String text) throws Exception {
        byte[] data = text.getBytes("UTF-8");
        Vector roots = new Vector();
        Enumeration en = FileSystemRegistry.listRoots();
        while (en.hasMoreElements()) {
            String r = (String) en.nextElement();
            if (r.startsWith("C:") || r.startsWith("c:")) {
                roots.addElement(r);            // память телефона - в конец
            } else {
                roots.insertElementAt(r, 0);
            }
        }
        String err = "нет доступных дисков";
        for (int i = 0; i < roots.size(); i++) {
            String root = "file:///" + roots.elementAt(i);
            String[] dirs = {root + "Reports/", root};
            for (int k = 0; k < dirs.length; k++) {
                try {
                    if (k == 0) {
                        ensureDir(dirs[k]);
                    }
                    write(dirs[k] + fileName, data);
                    return dirs[k] + fileName;
                } catch (Throwable e) {
                    err = e.toString();
                }
            }
        }
        throw new Exception(err);
    }

    private static void ensureDir(String url) throws Exception {
        FileConnection fc = (FileConnection) Connector.open(url, Connector.READ_WRITE);
        try {
            if (!fc.exists()) {
                fc.mkdir();
            }
        } finally {
            fc.close();
        }
    }

    /**
     * Запись кусками по 512 байт: карта этого телефона не принимает записи крупнее
     * (то же ограничение, что у OBEX по кабелю). В ошибке - шаг и сколько байт успело уйти.
     */
    private static void write(String url, byte[] data) throws Exception {
        String step = "open";
        int done = 0;
        FileConnection fc = (FileConnection) Connector.open(url, Connector.READ_WRITE);
        try {
            if (fc.exists()) {
                step = "truncate";
                fc.truncate(0);
            } else {
                step = "create";
                fc.create();
            }
            step = "openOutputStream";
            OutputStream out = fc.openOutputStream();
            try {
                step = "write";
                while (done < data.length) {
                    int n = Math.min(512, data.length - done);
                    out.write(data, done, n);
                    out.flush();
                    done += n;
                }
                step = "flush";
                out.flush();
            } finally {
                out.close();
            }
        } catch (Exception e) {
            throw new Exception(step + " (" + done + " из " + data.length + " Б): " + e);
        } finally {
            fc.close();
        }
    }
}
