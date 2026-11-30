package jmec.ui;

import java.io.OutputStream;
import java.util.Enumeration;
import java.util.Vector;

import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.io.file.FileSystemRegistry;

/**
 * Работа с картой через JSR-75. Каждый вызов перехватывает отказ
 * в доступе (SecurityException) и превращает его в понятное сообщение,
 * чтобы программа не падала, как J2ME SDK Mobile.
 */
final class Card {

    private Card() {
    }

    static final class Failure extends Exception {
        Failure(String message) {
            super(message);
        }
    }

    private static Failure wrap(String what, String url, Throwable e) {
        if (e instanceof SecurityException) {
            return new Failure(what + ": телефон не дал доступ.\n" + url
                    + "\nПроверь, что на вопрос о доступе ответ «Да», и выбери папку, "
                    + "созданную через Галерею.");
        }
        return new Failure(what + ": " + e.toString() + "\n" + url);
    }

    /** Корни файловой системы, например file:///E:/ */
    static Vector roots() throws Failure {
        Vector v = new Vector();
        try {
            Enumeration en = FileSystemRegistry.listRoots();
            while (en.hasMoreElements()) {
                v.addElement("file:///" + (String) en.nextElement());
            }
        } catch (Throwable e) {
            throw wrap("Список дисков", "", e);
        }
        return v;
    }

    /** Подпапки (имена с '/' на конце). */
    static Vector folders(String url) throws Failure {
        Vector v = new Vector();
        FileConnection fc = null;
        try {
            fc = (FileConnection) Connector.open(url, Connector.READ);
            Enumeration en = fc.list();
            while (en.hasMoreElements()) {
                String n = (String) en.nextElement();
                if (n.endsWith("/")) {
                    v.addElement(n);
                }
            }
        } catch (Throwable e) {
            throw wrap("Чтение папки", url, e);
        } finally {
            close(fc);
        }
        Store.sort(v);
        return v;
    }

    /**
     * Записать файл целиком (создать или перезаписать). Кусками по 512 байт: карта
     * этого телефона не принимает записи крупнее - одним write в 4 КБ получается пустой
     * файл, по 512 - целый (проверено RecTest). Потом размер файла сверяется.
     */
    static void write(String url, byte[] data) throws Failure {
        FileConnection fc = null;
        OutputStream out = null;
        try {
            fc = (FileConnection) Connector.open(url, Connector.READ_WRITE);
            if (fc.exists()) {
                fc.truncate(0);
            } else {
                fc.create();
            }
            out = fc.openOutputStream();
            for (int done = 0; done < data.length; done += 512) {
                out.write(data, done, Math.min(512, data.length - done));
                out.flush();
            }
            out.close();
            out = null;
            long size = fc.fileSize();
            if (size != data.length) {
                throw new java.io.IOException("на карте " + size + " Б вместо " + data.length);
            }
        } catch (Throwable e) {
            throw wrap("Запись файла", url, e);
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception e) {
                    // не важно
                }
            }
            close(fc);
        }
    }

    /**
     * Пробует создать и сразу удалить файл. null при успехе, иначе причина.
     * Нужна, чтобы узнать, какие имена телефон разрешает создавать.
     */
    static String probe(String url) {
        FileConnection fc = null;
        try {
            fc = (FileConnection) Connector.open(url, Connector.READ_WRITE);
            if (!fc.exists()) {
                fc.create();
            }
            OutputStream out = fc.openOutputStream();
            out.write(new byte[] {'P', 'K'});
            out.close();
            fc.delete();
            return null;
        } catch (Throwable e) {
            return e.toString();
        } finally {
            close(fc);
        }
    }

    /**
     * Создаёт folder+from и пробует переименовать в to (FileConnection.rename).
     * null при успехе (переименованный файл тут же удаляется), иначе причина.
     */
    static String probeRename(String folder, String from, String to) {
        FileConnection fc = null;
        String step = "создание";
        try {
            fc = (FileConnection) Connector.open(folder + from, Connector.READ_WRITE);
            if (!fc.exists()) {
                fc.create();
            }
            OutputStream out = fc.openOutputStream();
            out.write(new byte[] {'P', 'K'});
            out.close();
            step = "переименование";
            fc.rename(to);
            close(fc);
            fc = null;
            step = "удаление";
            fc = (FileConnection) Connector.open(folder + to, Connector.READ_WRITE);
            fc.delete();
            return null;
        } catch (Throwable e) {
            if (fc != null && step.equals("переименование")) {
                try {
                    fc.delete();
                } catch (Throwable e2) {
                    // не важно
                }
            }
            return step + ": " + e.toString();
        } finally {
            close(fc);
        }
    }

    private static void close(FileConnection fc) {
        if (fc != null) {
            try {
                fc.close();
            } catch (Exception e) {
                // не важно
            }
        }
    }
}
