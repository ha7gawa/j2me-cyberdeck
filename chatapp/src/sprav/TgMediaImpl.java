package sprav;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.Vector;

import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.io.file.FileSystemRegistry;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.PlayerListener;
import javax.microedition.media.control.RecordControl;
import javax.microedition.media.control.VideoControl;

/** Запись голосовых и показ видео (JSR-135: RecordControl, VideoControl). Только в NokiaChat. */
public final class TgMediaImpl implements TgMedia, CommandListener, PlayerListener {

    /** События плеера записи: что телефон сообщал (для разбора, если запись сорвалась). */
    private final StringBuffer events = new StringBuffer();

    public void playerUpdate(Player p, String event, Object data) {
        if (events.length() < 600) {
            long t = started > 0 ? (System.currentTimeMillis() - started) / 100 : 0;
            events.append(t / 10).append('.').append(t % 10).append("с ").append(event);
            if (data != null && !(data instanceof Long)) {
                events.append(": ").append(data);
            }
            events.append('\n');
        }
    }

    private Player rec;
    private RecordControl rc;
    private ByteArrayOutputStream out;
    private Form form;
    private StringItem clock;
    private long started;
    private int max;
    private Recorded done;
    private volatile boolean recording;
    private String recType;          // формат записи - спросить до commit(), потом плеер закрыт
    private final Command stop = new Command("Стоп", Command.OK, 1);
    private final Command cancel = new Command("Отмена", Command.BACK, 1);

    /** Каким способом удалось записать (для «Звук телефона»). */
    static String used = "ещё не записывали";

    /**
     * Способы записи по порядку: AMR (1,5 КБ/с) в разных написаниях, как в свойстве
     * audio.encodings, несжатый 8 кГц 8 бит (8 КБ/с), и как телефону удобно.
     */
    static String[] captureLocators() {
        java.util.Vector v = new java.util.Vector();
        v.addElement("capture://audio");            // проверено RecTest: телефон сам пишет AMR 1,5 КБ/с
        v.addElement("capture://audio?encoding=amr");
        v.addElement("capture://audio?encoding=audio/amr");
        String enc = System.getProperty("audio.encodings");
        if (enc != null) {
            int p = 0;
            while (p < enc.length()) {
                int e = enc.indexOf(' ', p);
                String t = enc.substring(p, e < 0 ? enc.length() : e).trim();
                if (t.toLowerCase().indexOf("amr") >= 0 && t.toLowerCase().indexOf("wb") < 0) {
                    String loc = "capture://audio?" + (t.indexOf('=') > 0 ? t : "encoding=" + t);
                    if (!v.contains(loc)) {
                        v.addElement(loc);
                    }
                }
                p = e < 0 ? enc.length() : e + 1;
            }
        }
        v.addElement("capture://audio?encoding=pcm&rate=8000&bits=8&channels=1");
        v.addElement("capture://audio");
        String[] a = new String[v.size()];
        v.copyInto(a);
        return a;
    }

    /** Свойства телефона о записи - для экрана «Звук телефона». */
    public static String captureInfo() {
        return "Запись: supports.audio.capture=" + System.getProperty("supports.audio.capture")
                + "\naudio.encodings=" + System.getProperty("audio.encodings")
                + "\nСработало: " + used;
    }

    public String info() {
        return captureInfo();
    }

    public void record(Display display, int maxSecs, Recorded done) {
        rc = null;
        rec = null;
        started = 0;
        events.setLength(0);
        this.done = done;
        this.max = maxSecs;
        form = new Form("Голосовое");
        clock = new StringItem(null, "Запись 0:00 из " + maxSecs / 60 + ":" + two(maxSecs % 60));
        form.append(clock);
        form.append("\nГовори в микрофон. «Стоп» - закончить и отправить.");
        form.addCommand(stop);
        form.addCommand(cancel);
        form.setCommandListener(this);
        display.setCurrent(form);
        // Не в потоке интерфейса: телефон спрашивает «Разрешить запись?», и если поток
        // интерфейса занят нашим обработчиком меню, вопрос показать некому - запись
        // молча обрывается (плеер закрыт). RecTest записывал из фонового потока - и работало.
        new Thread() {
            public void run() {
                startCapture();
            }
        }.start();
    }

    private void startCapture() {
        try {
            String[] locs = captureLocators();
            StringBuffer errs = new StringBuffer();
            for (int i = 0; i < locs.length && rc == null; i++) {
                try {
                    rec = Manager.createPlayer(locs[i]);
                    rec.addPlayerListener(this);
                    rec.realize();
                    rc = (RecordControl) rec.getControl("RecordControl");
                    if (rc == null) {
                        errs.append(locs[i]).append(": нет RecordControl\n");
                        rec.close();
                        rec = null;
                    } else {
                        // «capture://audio» - ровно 15 знаков: substring(16) здесь падал, и рабочий
                        // плеер закрывался обработчиком ошибки ниже («closed state»)
                        used = locs[i].length() > 16 ? locs[i].substring(16) : "по умолчанию (amr)";
                    }
                } catch (Throwable e) {
                    rc = null;                      // плеер ниже закрывается - его RecordControl не годится
                    errs.append(locs[i].length() > 16 ? locs[i].substring(16) : locs[i]).append(": ").append(e)
                        .append('\n');
                    try {
                        if (rec != null) {
                            rec.close();
                        }
                    } catch (Throwable e2) {
                        // уже закрыт
                    }
                    rec = null;
                }
            }
            if (rc == null) {
                finish(false, "ни один способ не подошёл:\n" + errs);
                return;
            }
            if (used.indexOf("amr") < 0 && max > 30) {
                max = 30;                   // без AMR запись тяжёлая: не дольше 30 секунд
            }
            out = new ByteArrayOutputStream();
            rc.setRecordStream(out);
            rc.startRecord();
            try {
                recType = rc.getContentType();
            } catch (Throwable e) {
                recType = null;
            }
            rec.start();
            started = System.currentTimeMillis();
            recording = true;
            new Thread() {
                public void run() {
                    while (recording) {
                        int s = (int) ((System.currentTimeMillis() - started) / 1000);
                        clock.setText("Запись " + s / 60 + ":" + two(s % 60) + " из " + max / 60 + ":" + two(max % 60));
                        if (s >= max) {
                            finish(true, null);
                            return;
                        }
                        try {
                            Thread.sleep(500);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            }.start();
        } catch (Throwable e) {
            finish(false, "запись не началась: " + e);
        }
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    /** Закончить запись: ok - отдать звук, иначе отмена. */
    private synchronized void finish(boolean ok, String why) {
        if (done == null) {
            return;                         // уже закончили
        }
        recording = false;
        int secs = (int) ((System.currentTimeMillis() - started) / 1000);
        byte[] data = null;
        String type = recType;
        // Каждый шаг отдельно: у Nokia после commit() плеер уже закрыт, и любой вызов после
        // него падает с IllegalStateException - а записанные байты при этом уже в потоке.
        StringBuffer errs = new StringBuffer();
        if (rc != null) {
            try {
                rc.stopRecord();
            } catch (Throwable e) {
                errs.append("stopRecord: ").append(e).append('\n');
            }
            if (ok) {
                try {
                    rc.commit();
                } catch (Throwable e) {
                    errs.append("commit: ").append(e).append('\n');
                }
            }
        }
        if (ok && out != null) {
            data = out.toByteArray();
            if (data.length > 6) {
                // формат по первым байтам надёжнее ответа телефона
                if (data[0] == '#' && data[1] == '!' && data[2] == 'A' && data[3] == 'M' && data[4] == 'R') {
                    type = "audio/amr";
                } else if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F') {
                    type = "audio/x-wav";
                }
            }
            if (data.length == 0) {
                why = "запись пустая (" + used + ")\n" + errs + "события:\n" + events;
            }
        }
        try {
            if (rec != null) {
                rec.close();
            }
        } catch (Throwable e) {
            // уже закрыт
        }
        rec = null;
        rc = null;
        Recorded d = done;
        done = null;
        d.recorded(ok && data != null && data.length > 0 ? data : null, type, secs < 1 ? 1 : secs,
                ok && (data == null || data.length == 0) && why == null ? "запись пустая" : why);
    }

    public void commandAction(Command c, Displayable d) {
        final boolean ok = c == stop;
        new Thread() {
            public void run() {
                finish(ok, null);           // не в потоке интерфейса: commit может думать
            }
        }.start();
    }

    // ---------- видео ----------

    public void playVideo(Display display, byte[] buf, int off, int len, String type, final Runnable back) throws Exception {
        final Player p = Manager.createPlayer(new ByteArrayInputStream(buf, off, len), type);
        p.realize();
        final VideoScreen screen = new VideoScreen(p, back);
        VideoControl vc = (VideoControl) p.getControl("VideoControl");
        if (vc == null) {
            p.close();
            throw new Exception("телефон не дал показать видео (нет VideoControl)");
        }
        vc.initDisplayMode(VideoControl.USE_DIRECT_VIDEO, screen);
        int w = screen.getWidth();
        int h = screen.getHeight();
        int vw = Math.min(vc.getSourceWidth(), w);
        int vh = Math.min(vc.getSourceHeight(), h - 16);
        try {
            vc.setDisplaySize(vw, vh);
        } catch (Exception e) {
            // размер оставить как есть
        }
        vc.setDisplayLocation((w - vc.getDisplayWidth()) / 2, (h - 16 - vc.getDisplayHeight()) / 2);
        vc.setVisible(true);
        display.setCurrent(screen);
        p.prefetch();
        p.start();
    }

    /** Чёрный экран под видео; подпись внизу; любая клавиша - стоп. */
    static final class VideoScreen extends Canvas {
        private final Player p;
        private final Runnable back;

        VideoScreen(Player p, Runnable back) {
            this.p = p;
            this.back = back;
            setFullScreenMode(true);
        }

        protected void paint(Graphics g) {
            g.setColor(0);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(0xA0A0A0);
            g.setFont(Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL));
            g.drawString("любая клавиша - стоп", getWidth() / 2, getHeight() - 1, Graphics.BOTTOM | Graphics.HCENTER);
        }

        protected void keyPressed(int k) {
            try {
                p.close();
            } catch (Throwable e) {
                // уже закрыт
            }
            back.run();
        }
    }

    // ---------- файлы (JSR-75: выбор, потоковое чтение и сохранение на карту) ----------

    public void pickFile(Display display, Displayable backScreen, FilePicked done) {
        new FilePicker(display, backScreen, done).openRoots();
    }

    public FileReader openRead(String url) throws Exception {
        final FileConnection fc = (FileConnection) Connector.open(url, Connector.READ);
        try {
            final InputStream in = fc.openInputStream();
            return new FileReader() {
                public int read(byte[] buf) throws Exception {
                    int got = 0;
                    while (got < buf.length) {
                        int k = in.read(buf, got, buf.length - got);
                        if (k < 0) {
                            break;
                        }
                        got += k;
                    }
                    return got;
                }

                public void close() {
                    try {
                        in.close();
                    } catch (Throwable e) {
                        // ничего
                    }
                    try {
                        fc.close();
                    } catch (Throwable e) {
                        // ничего
                    }
                }
            };
        } catch (Exception e) {
            try {
                fc.close();
            } catch (Throwable e2) {
                // ничего
            }
            throw e;
        }
    }

    public FileWriter openCardSave(String fileName) throws Exception {
        return openCardSave("Downloads", fileName);
    }

    public FileWriter openCardSave(String subDir, String fileName) throws Exception {
        String safe = safeFileName(fileName);
        String dirName = (subDir != null && subDir.length() > 0) ? safeFileName(subDir) : "Downloads";
        Vector roots = listRootsSorted();
        if (roots.size() == 0) {
            throw new Exception("нет доступных дисков (карта памяти не найдена)");
        }
        String err = "не удалось создать файл";
        for (int i = 0; i < roots.size(); i++) {
            String root = "file:///" + roots.elementAt(i);
            String[] dirs = {root + dirName + "/", root};
            for (int k = 0; k < dirs.length; k++) {
                try {
                    if (k == 0) {
                        ensureDir(dirs[k]);
                    }
                    final String fullUrl = dirs[k] + safe;
                    final FileConnection fc = (FileConnection) Connector.open(fullUrl, Connector.READ_WRITE);
                    try {
                        if (fc.exists()) {
                            fc.truncate(0);
                        } else {
                            fc.create();
                        }
                        final OutputStream os = fc.openOutputStream();
                        return new FileWriter() {
                            public void write(byte[] buf, int off, int len) throws Exception {
                                // Запись строго кусками по 512 байт (особенность карты памяти Nokia 3109c)
                                int done = 0;
                                while (done < len) {
                                    int n = Math.min(512, len - done);
                                    os.write(buf, off + done, n);
                                    os.flush();
                                    done += n;
                                }
                            }

                            public String path() {
                                return fullUrl.startsWith("file:///") ? fullUrl.substring(8) : fullUrl;
                            }

                            public void close() {
                                try {
                                    os.flush();
                                } catch (Throwable e) {
                                    // ничего
                                }
                                try {
                                    os.close();
                                } catch (Throwable e) {
                                    // ничего
                                }
                                try {
                                    fc.close();
                                } catch (Throwable e) {
                                    // ничего
                                }
                            }
                        };
                    } catch (Exception e) {
                        try {
                            fc.close();
                        } catch (Throwable e2) {
                            // ничего
                        }
                        throw e;
                    }
                } catch (Throwable e) {
                    err = e.toString();
                }
            }
        }
        throw new Exception(err);
    }

    static Vector listRootsSorted() {
        Vector roots = new Vector();
        try {
            Enumeration en = FileSystemRegistry.listRoots();
            while (en.hasMoreElements()) {
                String r = (String) en.nextElement();
                if (r.startsWith("C:") || r.startsWith("c:")) {
                    roots.addElement(r);            // память телефона - после карты
                } else {
                    roots.insertElementAt(r, 0);    // карта памяти - первой
                }
            }
        } catch (Throwable e) {
            // нет JSR-75
        }
        return roots;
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

    static String safeFileName(String name) {
        if (name == null || name.length() == 0) {
            return "file.bin";
        }
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?'
                    || ch == '"' || ch == '<' || ch == '>' || ch == '|' || ch < 32) {
                sb.append('_');
            } else {
                sb.append(ch);
            }
        }
        String s = sb.toString().trim();
        while (s.startsWith(".")) {
            s = s.substring(1);
        }
        if (s.length() == 0) {
            return "file.bin";
        }
        if (s.length() > 48) {
            int dot = s.lastIndexOf('.');
            if (dot > 0 && s.length() - dot <= 8) {
                s = s.substring(0, 48 - (s.length() - dot)) + s.substring(dot);
            } else {
                s = s.substring(0, 48);
            }
        }
        return s;
    }

    /**
     * Простой файловый проводник JSR-75 (карта памяти и память телефона).
     * Все обращения к FileConnection выполняются в фоновом потоке, чтобы системные
     * запросы разрешений Nokia S40 не вешали интерфейс.
     */
    static final class FilePicker implements CommandListener {
        private final Display display;
        private final Displayable backScreen;
        private final FilePicked done;
        private final Command backCmd = new Command("Назад", Command.BACK, 1);
        private final Command cancelCmd = new Command("Отмена", Command.CANCEL, 2);
        private String curDir;           // null = список дисков
        private String[] entries;        // полные URL или имена для текущего списка
        private boolean[] isDir;
        private List list;

        FilePicker(Display display, Displayable backScreen, FilePicked done) {
            this.display = display;
            this.backScreen = backScreen;
            this.done = done;
        }

        void openRoots() {
            Form wait = new Form("Выбор файла");
            wait.append("Читаю список дисков...");
            display.setCurrent(wait);
            new Thread() {
                public void run() {
                    Vector roots = listRootsSorted();
                    curDir = null;
                    Vector urls = new Vector();
                    Vector labels = new Vector();
                    for (int i = 0; i < roots.size(); i++) {
                        String r = (String) roots.elementAt(i);
                        boolean phone = r.startsWith("C:") || r.startsWith("c:");
                        labels.addElement((phone ? "Память телефона (" : "Карта памяти (") + r + ")");
                        urls.addElement("file:///" + r);
                    }
                    List l = new List("Выбор диска", List.IMPLICIT);
                    if (urls.size() == 0) {
                        l.append("(нет доступных дисков)", null);
                        entries = new String[0];
                        isDir = new boolean[0];
                    } else {
                        entries = new String[urls.size()];
                        isDir = new boolean[urls.size()];
                        for (int i = 0; i < urls.size(); i++) {
                            entries[i] = (String) urls.elementAt(i);
                            isDir[i] = true;
                            l.append((String) labels.elementAt(i), null);
                        }
                    }
                    l.addCommand(backCmd);
                    l.setCommandListener(FilePicker.this);
                    list = l;
                    display.setCurrent(l);
                }
            }.start();
        }

        private void openDir(final String dirUrl) {
            Form wait = new Form("Открываю...");
            wait.append(shortDir(dirUrl));
            display.setCurrent(wait);
            new Thread() {
                public void run() {
                    FileConnection fc = null;
                    try {
                        fc = (FileConnection) Connector.open(dirUrl, Connector.READ);
                        Enumeration en = fc.list();
                        Vector dirs = new Vector();
                        Vector files = new Vector();
                        while (en.hasMoreElements()) {
                            String nm = (String) en.nextElement();
                            if (nm.endsWith("/")) {
                                dirs.addElement(nm);
                            } else {
                                files.addElement(nm);
                            }
                        }
                        sortVec(dirs);
                        sortVec(files);
                        curDir = dirUrl;
                        int total = 1 + dirs.size() + files.size();
                        entries = new String[total];
                        isDir = new boolean[total];
                        List l = new List(shortDir(dirUrl), List.IMPLICIT);
                        entries[0] = "..";
                        isDir[0] = true;
                        l.append(".. (вверх)", null);
                        int k = 1;
                        for (int i = 0; i < dirs.size(); i++) {
                            String nm = (String) dirs.elementAt(i);
                            entries[k] = dirUrl + nm;
                            isDir[k] = true;
                            l.append("[" + nm.substring(0, nm.length() - 1) + "]", null);
                            k++;
                        }
                        for (int i = 0; i < files.size(); i++) {
                            String nm = (String) files.elementAt(i);
                            entries[k] = dirUrl + nm;
                            isDir[k] = false;
                            l.append(nm, null);
                            k++;
                        }
                        l.addCommand(backCmd);
                        l.addCommand(cancelCmd);
                        l.setCommandListener(FilePicker.this);
                        list = l;
                        display.setCurrent(l);
                    } catch (Throwable e) {
                        Form err = new Form("Ошибка папки");
                        err.append(shortDir(dirUrl) + "\n" + e);
                        err.addCommand(backCmd);
                        err.setCommandListener(FilePicker.this);
                        list = null;
                        display.setCurrent(err);
                    } finally {
                        if (fc != null) {
                            try {
                                fc.close();
                            } catch (Throwable e) {
                                // ничего
                            }
                        }
                    }
                }
            }.start();
        }

        private void pickSelectedFile(final String fileUrl) {
            Form wait = new Form("Файл");
            wait.append("Проверяю размер...");
            display.setCurrent(wait);
            new Thread() {
                public void run() {
                    FileConnection fc = null;
                    try {
                        fc = (FileConnection) Connector.open(fileUrl, Connector.READ);
                        long sz = fc.fileSize();
                        String nm = fc.getName();
                        if (nm == null || nm.length() == 0) {
                            int sl = fileUrl.lastIndexOf('/');
                            nm = sl >= 0 ? fileUrl.substring(sl + 1) : fileUrl;
                        }
                        done.picked(fileUrl, nm, sz);
                    } catch (Throwable e) {
                        Form err = new Form("Ошибка файла");
                        err.append("Не удалось открыть файл:\n" + e);
                        err.addCommand(backCmd);
                        err.setCommandListener(FilePicker.this);
                        list = null;
                        display.setCurrent(err);
                    } finally {
                        if (fc != null) {
                            try {
                                fc.close();
                            } catch (Throwable e) {
                                // ничего
                            }
                        }
                    }
                }
            }.start();
        }

        private void goUp() {
            if (curDir == null) {
                display.setCurrent(backScreen);
                done.picked(null, null, 0);
                return;
            }
            // file:///E:/dir/ -> file:///E:/ ; file:///E:/ -> roots
            String s = curDir;
            if (s.endsWith("/")) {
                s = s.substring(0, s.length() - 1);
            }
            int sl = s.lastIndexOf('/');
            if (sl <= 7) {           // "file:///E:" -> вернуться к списку дисков
                openRoots();
            } else {
                openDir(s.substring(0, sl + 1));
            }
        }

        public void commandAction(Command c, Displayable d) {
            if (c == cancelCmd) {
                display.setCurrent(backScreen);
                done.picked(null, null, 0);
                return;
            }
            if (c == backCmd || d != list) {
                goUp();
                return;
            }
            int idx = list.getSelectedIndex();
            if (idx < 0 || idx >= entries.length) {
                return;
            }
            if (entries[idx].equals("..")) {
                goUp();
            } else if (isDir[idx]) {
                openDir(entries[idx]);
            } else {
                pickSelectedFile(entries[idx]);
            }
        }

        private static String shortDir(String url) {
            String s = url.startsWith("file:///") ? url.substring(8) : url;
            return s.length() > 26 ? "..." + s.substring(s.length() - 23) : s;
        }

        private static void sortVec(Vector v) {
            for (int i = 1; i < v.size(); i++) {
                String x = (String) v.elementAt(i);
                String xl = x.toLowerCase();
                int j = i - 1;
                while (j >= 0 && ((String) v.elementAt(j)).toLowerCase().compareTo(xl) > 0) {
                    v.setElementAt(v.elementAt(j), j + 1);
                    j--;
                }
                v.setElementAt(x, j + 1);
            }
        }
    }
}
