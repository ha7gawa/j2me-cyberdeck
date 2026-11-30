package games;

import java.io.OutputStream;
import java.util.Calendar;
import java.util.Enumeration;
import java.util.Vector;

import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.io.file.FileSystemRegistry;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.StringItem;
import javax.microedition.rms.RecordStore;

/**
 * Самопроверка на телефоне: список проверок «вход - ожидаемый ответ», запуск в фоновом потоке
 * (телефон может спрашивать разрешения - поток интерфейса должен быть свободен), экран с OK/FAIL
 * и временем, отчёт в корень карты: <программа>_test_ГГГГММДД_ччмм.txt (кусками по 512 байт -
 * карта этого телефона не принимает записи крупнее).
 *
 * Тот же файл (с другим package) лежит в JME Javac и в Играх.
 */
final class SelfTest implements CommandListener {

    /** Одна проверка: бросает исключение (или Fail), если что-то не так; вернуть можно подробности. */
    interface Case {
        String run() throws Exception;
    }

    /** Ошибка проверки с понятным текстом. */
    static final class Fail extends Exception {
        Fail(String m) {
            super(m);
        }
    }

    private final String app;
    private final String version;
    private final Display display;
    private final Displayable back;
    private final Vector names = new Vector();
    private final Vector cases = new Vector();
    private final StringBuffer log = new StringBuffer();
    private Form form;
    private int ok;
    private int bad;
    private volatile boolean running;
    private final Command cBack = new Command("Назад", Command.BACK, 1);

    SelfTest(String app, String version, Display display, Displayable back) {
        this.app = app;
        this.version = version;
        this.display = display;
        this.back = back;
    }

    void add(String name, Case c) {
        names.addElement(name);
        cases.addElement(c);
    }

    // ---------- проверки-помощники ----------

    static void eq(String what, String got, String want) throws Fail {
        if (got == null ? want != null : !got.equals(want)) {
            throw new Fail(what + ": получено " + cut(got) + ", ждали " + cut(want));
        }
    }

    static void check(String what, boolean c) throws Fail {
        if (!c) {
            throw new Fail(what);
        }
    }

    private static String cut(String s) {
        return s == null ? "null" : s.length() > 70 ? s.substring(0, 70) + "..." : s;
    }

    static String hex(byte[] b) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < b.length; i++) {
            s.append("0123456789abcdef".charAt((b[i] >> 4) & 15)).append("0123456789abcdef".charAt(b[i] & 15));
        }
        return s.toString();
    }

    static byte[] unhex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        }
        return b;
    }

    static byte[] utf8(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s.getBytes();
        }
    }

    // ---------- общие проверки телефона ----------

    /** Запись в RMS и чтение обратно (с замером времени флеш-памяти). */
    void addRms() {
        add("Память программы (RMS)", new Case() {
            public String run() throws Exception {
                long t0 = System.currentTimeMillis();
                RecordStore rs = RecordStore.openRecordStore("selftest", true);
                try {
                    byte[] d = utf8("проверка RMS 3109");
                    int id = rs.addRecord(d, 0, d.length);
                    byte[] back = rs.getRecord(id);
                    rs.deleteRecord(id);
                    eq("запись", new String(back, "UTF-8"), "проверка RMS 3109");
                    long dt = System.currentTimeMillis() - t0;
                    return "свободно " + rs.getSizeAvailable() / 1024 + " КБ, цикл " + dt + " мс";
                } finally {
                    rs.closeRecordStore();
                }
            }
        });
    }

    /** Измерить реальный шаг системных часов System.currentTimeMillis() (на S40 часто 10..16 мс). */
    static int timerStep() {
        long t0 = System.currentTimeMillis();
        long t1 = t0;
        long guard = 0;
        while (t1 == t0 && ++guard < 2000000) {
            t1 = System.currentTimeMillis();
        }
        long t2 = t1;
        guard = 0;
        while (t2 == t1 && ++guard < 2000000) {
            t2 = System.currentTimeMillis();
        }
        int d = (int) (t2 - t1);
        return d > 0 ? d : 1;
    }

    /** Проверка скорости drawRGB 128x160 на оффскрин-картинку (цена переброски буфера). */
    void addBlitBench() {
        add("Вывод кадра drawRGB 128x160", new Case() {
            public String run() throws Exception {
                int[] fb = new int[128 * 160];
                for (int i = 0; i < fb.length; i++) {
                    fb[i] = 0xFF203040;
                }
                javax.microedition.lcdui.Image im = javax.microedition.lcdui.Image.createImage(128, 160);
                javax.microedition.lcdui.Graphics g = im.getGraphics();
                g.drawRGB(fb, 0, 128, 0, 0, 128, 160, false);
                long t0 = System.currentTimeMillis();
                for (int k = 0; k < 20; k++) {
                    g.drawRGB(fb, 0, 128, 0, 0, 128, 160, false);
                }
                long dt = System.currentTimeMillis() - t0;
                return (dt / 20) + " мс/кадр (20 прогонов = " + dt + " мс)";
            }
        });
    }

    /** Файл 4 КБ на карту кусками по 512 байт, сверка размера, удаление. */
    void addCardFile() {
        add("Файл на карте 4 КБ", new Case() {
            public String run() throws Exception {
                String dir = cardRoot();
                check("нет дисков (FileSystemRegistry)", dir != null);
                byte[] d = new byte[4096];
                for (int i = 0; i < d.length; i++) {
                    d[i] = (byte) ('a' + i % 26);
                }
                String url = dir + app.toLowerCase() + "_selftest.tmp";
                write(url, d);
                FileConnection fc = (FileConnection) Connector.open(url, Connector.READ_WRITE);
                try {
                    long size = fc.fileSize();
                    fc.delete();
                    eq("размер на карте", String.valueOf(size), "4096");
                } finally {
                    fc.close();
                }
                return dir;
            }
        });
    }

    // ---------- запуск ----------

    /** Без экрана и файлов (для проверки на ПК): строки OK/FAIL и итог. */
    String runHeadless() {
        StringBuffer r = new StringBuffer();
        int good = 0;
        for (int i = 0; i < cases.size(); i++) {
            try {
                String more = ((Case) cases.elementAt(i)).run();
                good++;
                r.append("OK   ").append(names.elementAt(i)).append(more != null ? ": " + more : "").append('\n');
            } catch (Throwable e) {
                r.append("FAIL ").append(names.elementAt(i)).append(": ")
                 .append(e instanceof Fail ? e.getMessage() : e.toString()).append('\n');
            }
        }
        return r.append(good == cases.size() ? "ALL OK " : "SOME FAILED ").append(good).append('/')
                .append(cases.size()).toString();
    }

    void start() {
        if (running) {
            return;
        }
        running = true;
        form = new Form("Самопроверка");
        form.append(new StringItem(null, app + " " + version + ": " + names.size() + " проверок...\n"));
        form.addCommand(cBack);
        form.setCommandListener(this);
        display.setCurrent(form);
        new Thread() {
            public void run() {
                runAll();
            }
        }.start();
    }

    private void line(String s) {
        log.append(s).append('\n');
        form.append(new StringItem(null, s + "\n"));
    }

    private void runAll() {
        ok = 0;
        bad = 0;
        log.setLength(0);
        Runtime rt = Runtime.getRuntime();
        int tickMs = timerStep();
        log.append(app).append(' ').append(version).append(", самопроверка ").append(stamp()).append('\n')
           .append("платформа ").append(System.getProperty("microedition.platform")).append(", память ")
           .append(rt.freeMemory() / 1024).append(" из ").append(rt.totalMemory() / 1024)
           .append(" КБ, шаг часов ~").append(tickMs).append(" мс\n\n");
        long all = System.currentTimeMillis();
        for (int i = 0; i < cases.size(); i++) {
            String name = (String) names.elementAt(i);
            long t = System.currentTimeMillis();
            String res;
            try {
                String more = ((Case) cases.elementAt(i)).run();
                ok++;
                res = "OK   " + name + " (" + (System.currentTimeMillis() - t) + " мс)"
                        + (more != null && more.length() > 0 ? ": " + more : "");
            } catch (Throwable e) {
                bad++;
                res = "FAIL " + name + " (" + (System.currentTimeMillis() - t) + " мс): "
                        + (e instanceof Fail ? e.getMessage() : e.toString());
            }
            line(res);
            if (display.getCurrent() != form) {
                display.setCurrent(form);     // проверка могла показать свой экран («Подключаюсь...»)
            }
        }
        System.gc();
        String sum = (bad == 0 ? "ВСЁ ХОРОШО: " : "ЕСТЬ ОШИБКИ: ") + ok + " OK, " + bad + " FAIL, "
                + (System.currentTimeMillis() - all) / 1000 + " с, свободно " + (rt.freeMemory() / 1024) + " КБ";
        line("\n" + sum);
        try {
            String dir = cardRoot();
            if (dir == null) {
                throw new Exception("нет дисков");
            }
            String url = dir + app.toLowerCase() + "_test_" + fileStamp() + ".txt";
            write(url, utf8(log.toString()));
            form.append(new StringItem(null, "\nОтчёт: " + url));
        } catch (Throwable e) {
            form.append(new StringItem(null, "\nОтчёт не записался: " + e));
        }
        running = false;
    }

    public void commandAction(Command c, Displayable d) {
        if (!running) {
            display.setCurrent(back);
        }
    }

    // ---------- файлы ----------

    /** Корень карты, иначе первый диск. */
    static String cardRoot() {
        String best = null;
        try {
            Enumeration en = FileSystemRegistry.listRoots();
            while (en.hasMoreElements()) {
                String r = (String) en.nextElement();
                if (best == null || !(r.startsWith("C:") || r.startsWith("c:"))) {
                    best = r;
                }
            }
        } catch (Throwable e) {
            return null;
        }
        return best == null ? null : "file:///" + best;
    }

    /** Запись кусками по 512 байт. */
    static void write(String url, byte[] data) throws Exception {
        FileConnection fc = (FileConnection) Connector.open(url, Connector.READ_WRITE);
        try {
            if (fc.exists()) {
                fc.truncate(0);
            } else {
                fc.create();
            }
            OutputStream out = fc.openOutputStream();
            try {
                for (int done = 0; done < data.length; done += 512) {
                    out.write(data, done, Math.min(512, data.length - done));
                    out.flush();
                }
            } finally {
                out.close();
            }
        } finally {
            fc.close();
        }
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private static String stamp() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.DAY_OF_MONTH) + "." + two(c.get(Calendar.MONTH) + 1) + "." + c.get(Calendar.YEAR) + " "
                + two(c.get(Calendar.HOUR_OF_DAY)) + ":" + two(c.get(Calendar.MINUTE));
    }

    private static String fileStamp() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) + two(c.get(Calendar.MONTH) + 1) + two(c.get(Calendar.DAY_OF_MONTH)) + "_"
                + two(c.get(Calendar.HOUR_OF_DAY)) + two(c.get(Calendar.MINUTE));
    }
}
