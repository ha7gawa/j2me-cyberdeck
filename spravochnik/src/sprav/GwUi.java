package sprav;

import java.io.DataInputStream;
import java.io.DataOutputStream;

import javax.microedition.io.Connector;
import javax.microedition.io.SocketConnection;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Gauge;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.rms.RecordStore;

/**
 * Экран «Шлюз на Raspberry Pi»: свой защищённый канал Noise IK до шлюза noise_gw.py.
 * Ключ телефона создаётся из нажатий клавиш и хранится в RMS. Регистрация - одноразовым кодом.
 */
final class GwUi implements CommandListener, ReaderHost {

    static final String DEFAULT_ADDR = "203.0.113.10:22022"; // Replace with your gateway IP:port
    static final String SERVER_PUB = "0000000000000000000000000000000000000000000000000000000000000000"; // Replace with noise_gw.py server public key
    private static final String STORE = "gw";

    private final Display display;
    private final Runnable onExit;
    private final Command back = new Command("Назад", Command.BACK, 1);
    private final Command ok = new Command("OK", Command.OK, 1);
    private final Command done = new Command("Готово", Command.OK, 1);
    private final Command next = new Command("Дальше", Command.SCREEN, 1);
    private final Command prev = new Command("Раньше", Command.SCREEN, 2);
    private final Command link = new Command("Ссылка №", Command.SCREEN, 3);
    private Form pageForm;
    private ReadView reader;              // читалка справочника для страниц
    private List pageMenu;
    private String pageText = "";

    // Telegram через бота на шлюзе
    private List tgList;
    private String[] tgIds;
    private String[] tgTitles;
    private boolean tgMode;          // в читалке открыт чат, а не страница
    private String tgChat;
    private String tgTitle = "";
    // Antigravity (ИИ / CLI / mock) через шлюз
    private boolean agyMode;
    private List agyList;
    private String[] agyIds;
    private String[] agyTitles;
    private String agyChat;
    private String agyTitle = "";
    private int agyPage = 1;
    private int agyTotal = 1;
    private List agyCodeList;
    private String[] agyCodeIds;
    private String[] agyCodeNames;
    private List tgStrangerList;     // «Чужие»: написали боту, но не разрешены
    private String[] tgStrangerIds;
    private String[] tgStrangerNames;
    private List tgDecide;           // разрешить / не пускать
    private List tgVoiceList;
    private String[] tgVoiceIds;
    private String[] tgVoiceNames;
    private Form tgPlayer;
    private javax.microedition.media.Player player;
    private int jobMs;               // сторож для следующего запроса (0 - обычный)
    private String[] tgVoiceKinds;
    private int[] tgVoiceSecs;
    private List tgConfirm;          // «загрузить ~N КБ?» / «отправить голосовое?»
    private Runnable tgConfirmYes;
    // Файлы и медиа чата (TG FILES / TG FGET / TG SENDFILE)
    private List tgFileList;
    private String[] tgFileIds;
    private String[] tgFileKinds;
    private int[] tgFileSizes;
    private int[] tgFileSecs;
    private String[] tgFileNames;
    private String[] tgFileLabels;
    private List tgFileAct;
    private String[] tgFileActCodes;
    private int tgFileSel;
    private List tgSendModeList;
    private String[] tgSendModes;
    private String pickUrl;
    private String pickName;
    private long pickSize;
    private byte[] recData;
    private int recSecs;
    private static boolean autoImages;   // картинки сами или только по «Показать картинки»
    private static boolean optLoaded;
    private String imgAllow;             // страница/чат, где картинки разрешены
    private String imgPickKey;           // страница/чат, где выбраны отдельные картинки
    private final java.util.Vector imgPicked = new java.util.Vector();
    private List imgPick;
    private String[] imgPickRefs;
    private final Command stop = new Command("Стоп", Command.STOP, 1);
    private String tgDecideId;
    private String tgDecideName;
    private String curUrl;

    // картинки страницы: ref -> Image (или FAILED), очередь загрузки - один поток
    private final java.util.Hashtable imgs = new java.util.Hashtable();
    private final java.util.Vector imgQueue = new java.util.Vector();
    private String imgUrl;
    private boolean imgLoader;
    private static final Object FAILED = new Object();
    private static final Object LOADING = new Object();
    private int curPage;
    private int curTotal;
    private List menu;
    private TextBox input;
    private String formNo = "1";     // номер формы для «Форма (поиск)»
    private int inputMode;           // 1 - адрес шлюза, 2 - код регистрации, 3 - адрес страницы
    private EntropyCanvas entropy;

    private byte[] seed;             // 32 байта из нажатий: из них ключ и временные ключи
    private long counter;            // номер сеанса для временных ключей
    private String addr = DEFAULT_ADDR;
    private String lastUrl = "ru.wikipedia.org/wiki/Nokia";

    // ускорение: одно соединение на все команды и заготовка рукопожатия в фоне
    private SocketConnection sc;
    private java.io.InputStream scIn;
    private java.io.OutputStream scOut;
    private long lastUse;                       // когда соединение последний раз отвечало
    // Один таймер-сторож на всё приложение: у каждого Timer свой поток, и если создавать
    // по таймеру на каждый вход в меню, Java-машина телефона исчерпывает свои ресурсы
    // («KNIEXT_NewGlobalRef failed»), после чего не открывается даже сеть.
    private static Thread dog;
    /** Соединение молчало дольше - не доверять ему: оператор мог сменить адрес телефона. */
    private static final long IDLE_MS = 30000;
    /** Данные пошли, но замерли дольше - соединение считаем мёртвым (оператор сменил адрес). */
    private static final int STALL_MS = 20000;   // кусок записи 24 КБ по медленному GPRS - до ~15 с
    private static volatile boolean armed;
    private static volatile long deadline;
    private static GwUi watched;
    private final Runnable kicker = new Runnable() {
        public void run() {
            kick();
            progress();
        }
    };
    // экран ожидания: что делаем, полоса, строка «получено N из M КБ»
    private Form waitForm;
    private StringItem waitText;
    private Gauge waitBar;
    private volatile String waitStage = "";
    private volatile String imgLoading;     // какая картинка сейчас качается (рисуется в читалке)

    /** Что сейчас делает задача (например «Кусок 2 из 4») - строка над полосой. */
    private void stage(String s) {
        waitStage = s == null ? "" : s;
        progress();
    }

    /** Обновить полосу: на экране ожидания или на рамке картинки в читалке. */
    private void progress() {
        GwClient c = client;
        try {
            String img = imgLoading;
            if (img != null) {
                if (c != null && reader != null) {
                    reader.loading(img, c.percent());
                }
                return;
            }
            Form f = waitForm;
            if (f == null || display.getCurrent() != f) {
                return;
            }
            String line = c == null ? "" : c.progressLine();
            String st = waitStage;
            waitText.setText(st.length() > 0 ? st + "\n" + line : line);
            int pct = c == null ? -1 : c.percent();
            if (pct >= 0) {
                if (waitBar.getMaxValue() != 100) {
                    waitBar.setMaxValue(100);
                }
                waitBar.setValue(pct > 100 ? 100 : pct);
            } else if (waitBar.getMaxValue() != Gauge.INDEFINITE) {
                waitBar.setMaxValue(Gauge.INDEFINITE);
                waitBar.setValue(Gauge.CONTINUOUS_RUNNING);
            }
        } catch (Throwable e) {
            // полоса - не главное: ошибка рисования не должна рвать загрузку
        }
    }

    /** Самопроверка: шлюз сообщает размер ответа заранее (нужно для полосы). */
    boolean sizesKnown() {
        GwClient c = client;
        return c != null && c.sizes;
    }
    private String addrOk;           // какой из адресов шлюза ответил последним
    private GwClient client;
    private byte[] myPub;                 // открытый статический ключ телефона
    private byte[] ss;                    // DH(s, ключ шлюза) - не меняется
    private byte[][] prep;                // {ePriv, ePub, es} следующего сеанса
    private final Object lock = new Object();

    /** Версия приложения для отчёта самопроверки (ставит ChatMain). */
    static String appVersion = "?";

    /** true - приложение NokiaChat (чаты Telegram), false - NokiaNet (страницы). */
    private final boolean chatApp;

    GwUi(Display display, Runnable onExit) {
        this(display, onExit, false);
    }

    /** Приложение SSH: в меню шлюза - только настройка (связь, регистрация, ключ, адрес). */
    boolean sshApp;

    GwUi(Display display, Runnable onExit, boolean chatApp) {
        this.display = display;
        this.onExit = onExit;
        this.chatApp = chatApp;
        load();
    }

    void show() {
        menu = new List(chatApp ? "Чаты" : sshApp ? "Шлюз (настройка)" : "Шлюз на Pi", List.IMPLICIT);
        if (chatApp) {
            menu.append("Antigravity (ИИ)", null);
            menu.append("Чаты", null);
            menu.append("Звук телефона", null);
            menu.append("Самопроверка", null);
        }
        loadOpt();
        if (!sshApp) {
            menu.append(autoImages ? "Картинки: грузить сами" : "Картинки: по запросу", null);
        }
        menu.append("Проверить связь (PING)", null);
        if (!chatApp && !sshApp) {
            menu.append("Открыть страницу...", null);
        }
        menu.append("Регистрация по коду", null);
        menu.append(seed == null ? "Создать ключ телефона" : "Ключ телефона", null);
        menu.append("Адрес шлюза: " + addr, null);
        menu.addCommand(back);
        menu.setCommandListener(this);
        display.setCurrent(menu);
        prepareAsync();
    }

    /** В фоне посчитать всё, что не зависит от ответа шлюза: 4 из 6 операций X25519. */
    private void prepareAsync() {
        if (seed == null) {
            return;
        }
        new Thread() {
            public void run() {
                prepare();
            }
        }.start();
    }

    private void prepare() {
        synchronized (lock) {
            try {
                byte[] server = Hex.unhex(SERVER_PUB);
                if (myPub == null) {
                    myPub = X25519.publicKey(staticPriv());
                    ss = X25519.scalarMult(staticPriv(), server);
                }
                if (prep == null) {
                    byte[] e = nextEphemeral();
                    prep = new byte[][] {e, X25519.publicKey(e), X25519.scalarMult(e, server)};
                }
            } catch (Throwable t) {
                prep = null;
            }
        }
    }

    private void closeConn() {
        // закрыть и потоки: на некоторых телефонах чтение просыпается только от закрытия потока
        try {
            if (scIn != null) {
                scIn.close();
            }
        } catch (Throwable e) {
            // ничего
        }
        try {
            if (scOut != null) {
                scOut.close();
            }
        } catch (Throwable e) {
            // ничего
        }
        try {
            if (sc != null) {
                sc.close();
            }
        } catch (Throwable e) {
            // ничего
        }
        scIn = null;
        scOut = null;
        sc = null;
        client = null;
    }

    /**
     * Сторож: если ответа нет за ms, закрыть соединение. Заблокированное чтение тогда падает
     * с IOException, и запрос повторяется по новому соединению, а не висит минутами.
     */
    private java.util.TimerTask arm(int ms) {
        // Сторож по движению данных: первого ответа ждём ms (шлюзу ещё скачивать сайт),
        // а когда куски пошли - каждый кусок продлевает срок на STALL_MS. Так большая картинка
        // или голосовое качаются сколько нужно, а замершее соединение рвётся через 12 с.
        synchronized (GwUi.class) {
            watched = this;
            deadline = System.currentTimeMillis() + ms;
            armed = true;
            if (dog == null) {
                // Поток-сторож: пока сторож не взведён, спит в wait() - ни одного пробуждения
                // в покое (таймер раньше тикал раз в секунду всю жизнь приложения - батарея).
                dog = new Thread() {
                    public void run() {
                        dogLoop();
                    }
                };
                dog.start();
            }
            GwUi.class.notifyAll();
        }
        // «отмена» сторожа - тот же интерфейс, что был у TimerTask
        return new java.util.TimerTask() {
            public void run() {
            }

            public boolean cancel() {
                armed = false;
                return true;
            }
        };
    }

    /** Сторож: взведён - раз в секунду проверка срока и строка хода; не взведён - сон без пробуждений. */
    private static void dogLoop() {
        while (true) {
            GwUi close = null;
            GwUi tick = null;
            synchronized (GwUi.class) {
                while (!armed) {
                    try {
                        GwUi.class.wait();
                    } catch (InterruptedException e) {
                        // дальше
                    }
                }
                try {
                    GwUi.class.wait(1000);
                } catch (InterruptedException e) {
                    // дальше
                }
                if (armed && System.currentTimeMillis() > deadline) {
                    armed = false;
                    close = watched;
                } else if (armed) {
                    tick = watched;
                }
            }
            if (close != null) {
                close.closeConn();          // заблокированное чтение упадёт - запрос повторится
            } else if (tick != null) {
                tick.progress();            // «жду ответ шлюза: 7 с»
            }
        }
    }

    private static void kick() {
        synchronized (GwUi.class) {
            if (armed) {
                long d = System.currentTimeMillis() + STALL_MS;
                if (d > deadline) {
                    deadline = d;
                }
            }
        }
    }

    /**
     * Открыть соединение: в «Адрес шлюза» может быть несколько адресов через запятую
     * (домашний адрес, запасной порт, имя DDNS). Сначала тот, что ответил в прошлый раз.
     */
    private SocketConnection openAny() throws java.io.IOException {
        java.util.Vector list = new java.util.Vector();
        if (addrOk != null) {
            list.addElement(addrOk);
        }
        int p = 0;
        while (p <= addr.length()) {
            int e = addr.indexOf(',', p);
            String a = addr.substring(p, e < 0 ? addr.length() : e).trim();
            if (a.length() > 0 && !list.contains(a)) {
                list.addElement(a);
            }
            p = e < 0 ? addr.length() + 1 : e + 1;
        }
        java.io.IOException last = new java.io.IOException("нет адреса шлюза");
        for (int i = 0; i < list.size(); i++) {
            String a = (String) list.elementAt(i);
            try {
                SocketConnection s = (SocketConnection) Connector.open("socket://" + a);
                addrOk = a;
                return s;
            } catch (java.io.IOException e) {
                last = new java.io.IOException(a + ": " + e.getMessage());
            }
        }
        throw last;
    }

    // ---------- хранение ----------

    private void load() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, true);
            if (rs.getNumRecords() >= 3) {
                seed = rs.getRecord(1);
                byte[] c = rs.getRecord(2);
                for (int i = 0; i < 8; i++) {
                    counter = (counter << 8) | (c[i] & 0xFF);
                }
                addr = new String(rs.getRecord(3), "UTF-8");
            }
        } catch (Throwable e) {
            seed = null;
        } finally {
            close(rs);
        }
    }

    private void save() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, true);
            byte[] c = new byte[8];
            for (int i = 0; i < 8; i++) {
                c[i] = (byte) (counter >>> (56 - 8 * i));
            }
            byte[][] rec = {seed, c, addr.getBytes("UTF-8")};
            for (int i = 0; i < 3; i++) {
                if (rs.getNumRecords() > i) {
                    rs.setRecord(i + 1, rec[i], 0, rec[i].length);
                } else {
                    rs.addRecord(rec[i], 0, rec[i].length);
                }
            }
        } catch (Throwable e) {
            // не сохранилось - не страшно, ключ создадут заново
        } finally {
            close(rs);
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

    // ---------- ключи ----------

    private static byte[] h(String label, byte[] a, long n) {
        byte[] l = NoiseIK.ascii(label);
        byte[] t = new byte[l.length + a.length + 16];
        System.arraycopy(l, 0, t, 0, l.length);
        System.arraycopy(a, 0, t, l.length, a.length);
        long time = System.currentTimeMillis();
        for (int i = 0; i < 8; i++) {
            t[l.length + a.length + i] = (byte) (n >>> (8 * i));
            t[l.length + a.length + 8 + i] = (byte) (time >>> (8 * i));
        }
        return Sha256.hash(t, 0, t.length);
    }

    /** Статический ключ телефона - из seed, не меняется. */
    private byte[] staticPriv() {
        byte[] l = NoiseIK.ascii("nokia-static");
        byte[] t = NoiseIK.cat(l, seed);
        return Sha256.hash(t, 0, t.length);
    }

    /** Новый временный ключ на каждый сеанс: seed, номер сеанса и время. Номер сохраняется сразу. */
    private byte[] nextEphemeral() {
        counter++;
        save();
        return h("nokia-eph", seed, counter);
    }

    // ---------- сеть ----------

    private interface Job {
        String run(GwClient c, String status) throws Exception;
    }

    /** Подключиться, рукопожатие, выполнить job. Всё в отдельном потоке. */
    private void connect(String title, String hello, Job job) {
        connectRaw(title, hello, job);
    }

    private void connectRaw(final String title, final String hello, final Job job) {
        if (seed == null) {
            message("Шлюз", "Сначала создай ключ телефона (пункт «Создать ключ телефона»).");
            return;
        }
        final Form wait = new Form(title);
        waitText = new StringItem(null, "Подключаюсь к " + addr
                + "...\nТелефон спросит разрешение на сеть - ответь «Да».");
        waitBar = new Gauge(null, false, Gauge.INDEFINITE, Gauge.CONTINUOUS_RUNNING);
        wait.append(waitText);
        wait.append(waitBar);
        waitStage = "";
        waitForm = wait;
        display.setCurrent(wait);
        final int ms = jobMs > 0 ? jobMs : 25000;   // голосовое по GPRS качается дольше страницы
        jobMs = 0;
        new Thread() {
            public void run() {
                StringBuffer sb = new StringBuffer();
                long t0 = System.currentTimeMillis();
                try {
                    if (hello != null) {
                        closeConn();                  // регистрация - всегда новое соединение
                    }
                    if (client != null && System.currentTimeMillis() - lastUse > IDLE_MS) {
                        closeConn();                  // долго молчало - скорее всего, уже мёртвое
                    }
                    if (client != null) {
                        java.util.TimerTask w = arm(ms);
                        try {
                            sb.append("соединение уже открыто\n\n");
                            String r = job.run(client, "OK");
                            w.cancel();
                            lastUse = System.currentTimeMillis();
                            if (r == null) {
                                return;                       // job показал результат сам
                            }
                            sb.append(r);
                            ResultLog.add("Шлюз: " + title, sb.toString());
                            message(title, sb.toString());
                            return;
                        } catch (java.io.IOException e) {
                            w.cancel();
                            closeConn();              // соединение умерло - подключимся заново
                            sb.setLength(0);
                        }
                    }
                    sc = openAny();
                    long t1 = System.currentTimeMillis();
                    try {
                        waitText.setText("Связь есть (" + addrOk + "), шифрованное рукопожатие...");
                    } catch (Throwable e) {
                        // не важно
                    }
                    scIn = sc.openInputStream();
                    scOut = sc.openOutputStream();
                    GwClient c = new GwClient(new DataInputStream(scIn), new DataOutputStream(scOut));
                    c.onFrame = kicker;
                    java.util.TimerTask w2 = arm(ms + 10000);
                    byte[][] pr;
                    synchronized (lock) {
                        if (prep == null || myPub == null) {
                            prepare();
                        }
                        pr = prep;
                        prep = null;
                    }
                    String status = c.handshake(staticPriv(), myPub, Hex.unhex(SERVER_PUB), pr[0], pr[1], pr[2],
                            ss, hello);
                    client = c;
                    prepareAsync();                   // следующий временный ключ - заранее
                    sb.append("TCP ").append(t1 - t0).append(" мс, рукопожатие ").append(c.handshakeMs)
                      .append(" мс (").append(status).append(")\n\n");
                    String r;
                    try {
                        r = job.run(c, status);
                    } finally {
                        w2.cancel();
                    }
                    lastUse = System.currentTimeMillis();
                    if (r == null) {
                        return;
                    }
                    sb.append(r);
                } catch (SecurityException e) {
                    closeConn();
                    sb.append("Отказано: ").append(e.getMessage()).append(
                            "\nЕсли телефон не зарегистрирован - сделай «Регистрация по коду».");
                } catch (Throwable e) {
                    closeConn();
                    sb.append("Ошибка через ").append(System.currentTimeMillis() - t0).append(" мс: ")
                      .append(e.toString());
                }
                ResultLog.add("Шлюз: " + title, sb.toString());
                message(title, sb.toString());
            }
        }.start();
    }

    /** Ответ PAGE/LINK: первая строка «200 адрес», вторая «стр. n из N». */
    // ---------- Telegram через бота ----------

    /** Список чатов бота: строки «id|непрочитано|название|последнее». */
    private void tgShowChats() {
        connect("Телеграм", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("TG CHATS"));
                if (!r.startsWith("OK")) {
                    return r;                                    // подсказка, как настроить бота
                }
                java.util.Vector ids = new java.util.Vector();
                java.util.Vector titles = new java.util.Vector();
                List l = new List("Телеграм " + r.substring(2, r.indexOf('\n') < 0 ? r.length() : r.indexOf('\n')).trim(),
                        List.IMPLICIT);
                int p = r.indexOf('\n');
                while (p >= 0 && p < r.length()) {
                    int e = r.indexOf('\n', p + 1);
                    String line = r.substring(p + 1, e < 0 ? r.length() : e);
                    p = e;
                    int a = line.indexOf('|');
                    int b = a < 0 ? -1 : line.indexOf('|', a + 1);
                    int c = b < 0 ? -1 : line.indexOf('|', b + 1);
                    if (c < 0) {
                        continue;
                    }
                    String unread = line.substring(a + 1, b);
                    String title = line.substring(b + 1, c);
                    ids.addElement(line.substring(0, a));
                    titles.addElement(title);
                    l.append((unread.equals("0") ? "" : "(" + unread + ") ") + title + ": " + line.substring(c + 1), null);
                }
                if (ids.size() == 0) {
                    return "Чатов пока нет. Напиши боту " + r.substring(2).trim()
                            + " в Telegram или добавь его в группу - сообщения появятся здесь.";
                }
                tgIds = new String[ids.size()];
                ids.copyInto(tgIds);
                tgTitles = new String[titles.size()];
                titles.copyInto(tgTitles);
                l.addCommand(back);
                l.setCommandListener(GwUi.this);
                tgList = l;
                display.setCurrent(l);
                return null;
            }
        });
    }

    /** «Чужие»: строки «id|сколько|имя|кто: последнее». */
    private void tgShowStrangers() {
        connect("Телеграм", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("TG STRANGERS"));
                if (!r.startsWith("OK")) {
                    return r;
                }
                java.util.Vector ids = new java.util.Vector();
                java.util.Vector names = new java.util.Vector();
                List l = new List("Чужие: кто написал боту", List.IMPLICIT);
                int p = r.indexOf('\n');
                while (p >= 0 && p < r.length()) {
                    int e = r.indexOf('\n', p + 1);
                    String line = r.substring(p + 1, e < 0 ? r.length() : e);
                    p = e;
                    int a = line.indexOf('|');
                    int b = a < 0 ? -1 : line.indexOf('|', a + 1);
                    int c = b < 0 ? -1 : line.indexOf('|', b + 1);
                    if (c < 0) {
                        continue;
                    }
                    ids.addElement(line.substring(0, a));
                    names.addElement(line.substring(b + 1, c));
                    l.append(line.substring(b + 1, c) + " (" + line.substring(a + 1, b) + "): " + line.substring(c + 1), null);
                }
                if (ids.size() == 0) {
                    return "Чужих нет.";
                }
                tgStrangerIds = new String[ids.size()];
                ids.copyInto(tgStrangerIds);
                tgStrangerNames = new String[names.size()];
                names.copyInto(tgStrangerNames);
                l.addCommand(back);
                l.setCommandListener(GwUi.this);
                tgStrangerList = l;
                display.setCurrent(l);
                return null;
            }
        });
    }

    /** Разрешить или не пускать. stranger=false - уже разрешённый чат: только «не пускать». */
    private void tgAskDecide(String id, String name, boolean stranger) {
        tgDecideId = id;
        tgDecideName = name;
        tgDecide = new List(name, List.IMPLICIT);
        if (stranger) {
            tgDecide.append("Разрешить: в чаты, можно отвечать", null);
        }
        tgDecide.append("Не пускать: выбрасывать его сообщения", null);
        tgDecide.append("Назад", null);
        tgDecide.addCommand(back);
        tgDecide.setCommandListener(this);
        display.setCurrent(tgDecide);
    }

    private void tgCommand(final String cmd, final String done) {
        connect("Телеграм", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ(cmd));
                return r.startsWith("OK") ? done : r;
            }
        });
    }

    // ---------- голосовые ----------

    /** Какой формат просить у шлюза: MP3, если телефон его играет, иначе WAV. */
    static String audioFmt() {
        String[] t = javax.microedition.media.Manager.getSupportedContentTypes(null);
        boolean wav = false;
        for (int i = 0; t != null && i < t.length; i++) {
            String x = t[i].toLowerCase();
            if (x.equals("audio/mpeg") || x.equals("audio/mp3") || x.equals("audio/mpeg3")) {
                return "mp3";
            }
            wav |= x.indexOf("wav") >= 0;
        }
        return wav ? "wav" : "mp3";
    }

    private void tgVoices() {
        connect("Голосовые", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("TG VOICES " + tgChat));
                if (!r.startsWith("OK")) {
                    return r;
                }
                java.util.Vector ids = new java.util.Vector();
                java.util.Vector names = new java.util.Vector();
                java.util.Vector kinds = new java.util.Vector();
                java.util.Vector secs = new java.util.Vector();
                List l = new List("Голосовые и видео", List.IMPLICIT);
                int p = r.indexOf('\n');
                while (p >= 0 && p < r.length()) {
                    int e = r.indexOf('\n', p + 1);
                    String line = r.substring(p + 1, e < 0 ? r.length() : e);
                    p = e;
                    // номер|кто|время|секунды|вид
                    int a = line.indexOf('|');
                    int b = a < 0 ? -1 : line.indexOf('|', a + 1);
                    int c = b < 0 ? -1 : line.indexOf('|', b + 1);
                    int f = c < 0 ? -1 : line.indexOf('|', c + 1);
                    if (f < 0) {
                        continue;
                    }
                    int sec = Integer.parseInt(line.substring(c + 1, f));
                    String kind = line.substring(f + 1);
                    String what = kind.equals("vnote") ? "кружок" : kind.equals("video") ? "видео"
                            : kind.equals("audio") ? "аудио" : "голос";
                    String name = what + " " + sec / 60 + ":" + (sec % 60 < 10 ? "0" : "") + sec % 60 + " ~"
                            + estimateKb(kind, sec) + " КБ, " + line.substring(a + 1, b) + ", " + line.substring(b + 1, c);
                    ids.addElement(line.substring(0, a));
                    names.addElement(name);
                    kinds.addElement(kind);
                    secs.addElement(new Integer(sec));
                    l.append(name, null);
                }
                if (ids.size() == 0) {
                    return "В этом чате нет голосовых и видео.";
                }
                tgVoiceIds = new String[ids.size()];
                ids.copyInto(tgVoiceIds);
                tgVoiceKinds = new String[kinds.size()];
                kinds.copyInto(tgVoiceKinds);
                tgVoiceSecs = new int[secs.size()];
                for (int k = 0; k < tgVoiceSecs.length; k++) {
                    tgVoiceSecs[k] = ((Integer) secs.elementAt(k)).intValue();
                }
                tgVoiceNames = new String[names.size()];
                names.copyInto(tgVoiceNames);
                l.addCommand(back);
                l.setCommandListener(GwUi.this);
                tgVoiceList = l;
                display.setCurrent(l);
                return null;
            }
        });
    }

    /** Скачать голосовое (шлюз перекодирует) и проиграть: «200 тип секунды\n» + звук. */
    private void tgPlay(final String id, final String name) {
        jobMs = 120000;
        connect("Голосовое", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                long t = System.currentTimeMillis();
                byte[] r = cl.call("TG AUDIO " + tgChat + " " + id + " " + audioFmt());
                int nl = -1;
                for (int i = 0; i < r.length && i < 60; i++) {
                    if (r[i] == '\n') {
                        nl = i;
                        break;
                    }
                }
                byte[] hb = new byte[nl > 0 ? nl : Math.min(r.length, 200)];
                System.arraycopy(r, 0, hb, 0, hb.length);
                String head = utf8(hb);
                if (!head.startsWith("200 ")) {
                    return head;
                }
                String type = head.substring(4, head.indexOf(' ', 4));
                stopPlayer();
                try {
                    player = javax.microedition.media.Manager.createPlayer(
                            new java.io.ByteArrayInputStream(r, nl + 1, r.length - nl - 1), type);
                    player.realize();
                    player.prefetch();
                    player.start();
                } catch (Exception e) {
                    stopPlayer();
                    return "Телефон не смог проиграть " + type + ": " + e
                            + "\n\nСписок форматов - в меню «Звук телефона».";
                }
                Form f = new Form("Голосовое");
                f.append(name + "\n\nИграет. " + (r.length / 1024) + " КБ за "
                        + (System.currentTimeMillis() - t) / 1000 + " с.");
                f.addCommand(stop);
                f.addCommand(back);
                f.setCommandListener(GwUi.this);
                tgPlayer = f;
                display.setCurrent(f);
                return null;
            }
        });
    }

    /**
     * Список картинок страницы или чата (метки «!img ref подпись» в тексте): выбрать одну.
     * В чате подпись - от кого и когда (заголовок «## Кто, время» над картинкой).
     */
    private void pickImage(String key) {
        if (!key.equals(imgPickKey)) {
            imgPickKey = key;
            imgPicked.removeAllElements();
        }
        java.util.Vector refs = new java.util.Vector();
        imgPick = new List("Какую картинку загрузить", List.IMPLICIT);
        String head = "";
        int p = 0;
        while (p < pageText.length()) {
            int e = pageText.indexOf('\n', p);
            String line = pageText.substring(p, e < 0 ? pageText.length() : e);
            p = e < 0 ? pageText.length() : e + 1;
            if (line.startsWith("## ")) {
                head = line.substring(3);
            } else if (line.startsWith("!img ")) {
                String rest = line.substring(5).trim();
                int sp = rest.indexOf(' ');
                String ref = sp < 0 ? rest : rest.substring(0, sp);
                String alt = sp < 0 ? "" : rest.substring(sp + 1).trim();
                if (alt.equals("photo")) {
                    alt = "фото";
                } else if (alt.equals("sticker")) {
                    alt = "стикер";
                } else if (alt.equals("image")) {
                    alt = "картинка";
                }
                String label = key.startsWith("tg:") ? alt + ": " + head : (refs.size() + 1) + ". "
                        + (alt.length() > 0 ? alt : "без подписи");
                Object got = imgs.get(ref);
                if (got instanceof javax.microedition.lcdui.Image) {
                    label = "[есть] " + label;
                }
                refs.addElement(ref);
                imgPick.append(label, null);
            }
        }
        if (refs.size() == 0) {
            imgPick.append("(на этой странице картинок нет)", null);
        }
        imgPickRefs = new String[refs.size()];
        refs.copyInto(imgPickRefs);
        imgPick.addCommand(back);
        imgPick.setCommandListener(this);
        display.setCurrent(imgPick);
    }

    /** Примерный размер: голос MP3 8 кбит/с ~1,1 КБ/с, видео 3GP ~7 КБ/с. */
    static int estimateKb(String kind, int secs) {
        return kind.equals("vnote") || kind.equals("video") ? secs * 7 + 2 : secs * 11 / 10 + 1;
    }

    private void confirm(String title, String yes, Runnable go) {
        tgConfirmYes = go;
        tgConfirm = new List(title, List.IMPLICIT);
        tgConfirm.append(yes, null);
        tgConfirm.append("Нет", null);
        tgConfirm.addCommand(back);
        tgConfirm.setCommandListener(this);
        display.setCurrent(tgConfirm);
    }

    /** Запись и показ видео - только в NokiaChat (TgMediaImpl), иначе null. */
    private static TgMedia mediaImpl;
    private static boolean mediaTried;

    static TgMedia media() {
        if (!mediaTried) {
            mediaTried = true;
            try {
                mediaImpl = (TgMedia) Class.forName("sprav.TgMediaImpl").newInstance();
            } catch (Throwable e) {
                mediaImpl = null;
            }
        }
        return mediaImpl;
    }

    private void tgVideo(final String id, final String name) {
        jobMs = 240000;
        connect("Видео", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                byte[] r = cl.call("TG VIDEO " + tgChat + " " + id);
                int nl = -1;
                for (int i = 0; i < r.length && i < 60; i++) {
                    if (r[i] == '\n') {
                        nl = i;
                        break;
                    }
                }
                byte[] hb = new byte[nl > 0 ? nl : Math.min(r.length, 200)];
                System.arraycopy(r, 0, hb, 0, hb.length);
                String head = utf8(hb);
                if (!head.startsWith("200 ") || media() == null) {
                    return media() == null ? "Видео смотреть можно в NokiaChat." : head;
                }
                String type = head.substring(4, head.indexOf(' ', 4));
                try {
                    media().playVideo(display, r, nl + 1, r.length - nl - 1, type, new Runnable() {
                        public void run() {
                            display.setCurrent(tgVoiceList != null ? (javax.microedition.lcdui.Displayable) tgVoiceList
                                    : reader);
                        }
                    });
                } catch (Exception e) {
                    return "Телефон не смог показать видео: " + e;
                }
                return null;
            }
        });
    }

    /** Записать голосовое и после подтверждения отправить в открытый чат. */
    private void tgRecord() {
        if (media() == null) {
            return;
        }
        media().record(display, 60, new TgMedia.Recorded() {
            public void recorded(byte[] data, String type, int secs, String why) {
                if (data == null) {
                    if (why != null) {
                        message("Голосовое", "Не записалось: " + why);
                    } else {
                        display.setCurrent(reader);
                    }
                    return;
                }
                recData = data;
                recSecs = secs;
                confirm("Отправить " + tgTitle + "?", "Отправить " + secs / 60 + ":" + (secs % 60 < 10 ? "0" : "")
                        + secs % 60 + " (" + (data.length + 1023) / 1024 + " КБ)", new Runnable() {
                    public void run() {
                        tgSendVoice();
                    }
                });
            }
        });
    }

    /** Запись уходит кусками по 24 КБ (TG UP), затем TG VOICE - шлюз перекодирует и отправит. */
    private void tgSendVoice() {
        final byte[] data = recData;
        final int secs = recSecs;
        recData = null;
        jobMs = 180000;
        connect("Отправка", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String uid = Long.toString(System.currentTimeMillis(), 36);   // номер загрузки
                int n = 0;
                int parts = (data.length + 23999) / 24000;
                for (int off = 0; off < data.length; off += 24000) {
                    stage("Отправка записи: кусок " + (n + 1) + " из " + parts);
                    int len = Math.min(24000, data.length - off);
                    byte[] head = ("TG UP " + uid + " " + n + "\n").getBytes("UTF-8");
                    byte[] cmd = new byte[head.length + len];
                    System.arraycopy(head, 0, cmd, 0, head.length);
                    System.arraycopy(data, off, cmd, head.length, len);
                    String r = utf8(cl.callRaw(cmd));
                    if (!r.startsWith("OK")) {
                        return "Не отправилось: " + r;
                    }
                    n++;
                }
                stage("Шлюз перекодирует и отправляет в Telegram...");
                String r = utf8(cl.callZ("TG VOICE " + tgChat + " " + uid + " " + secs));
                if (!r.startsWith("OK")) {
                    return "Не отправилось: " + r;
                }
                String chat = utf8(cl.callZ("TG READ " + tgChat));
                if (chat.startsWith("200 ")) {
                    tgShow(tgChat, tgTitle, chat);
                    return null;
                }
                return "Голосовое отправлено.";
            }
        });
    }

    // ---------- файлы и медиа (скачивание на карту памяти и отправка с телефона) ----------

    /** Список всех файлов и медиа в чате: «mid|вид|размер|сек|кто|время|имя». */
    private void tgFiles() {
        connect("Файлы и медиа", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("TG FILES " + tgChat));
                if (!r.startsWith("OK")) {
                    return r;
                }
                java.util.Vector ids = new java.util.Vector();
                java.util.Vector kinds = new java.util.Vector();
                java.util.Vector sizes = new java.util.Vector();
                java.util.Vector secs = new java.util.Vector();
                java.util.Vector names = new java.util.Vector();
                java.util.Vector labels = new java.util.Vector();
                List l = new List("Файлы и медиа", List.IMPLICIT);
                int p = r.indexOf('\n');
                while (p >= 0 && p < r.length()) {
                    int e = r.indexOf('\n', p + 1);
                    String line = r.substring(p + 1, e < 0 ? r.length() : e);
                    p = e;
                    int p1 = line.indexOf('|');
                    int p2 = p1 < 0 ? -1 : line.indexOf('|', p1 + 1);
                    int p3 = p2 < 0 ? -1 : line.indexOf('|', p2 + 1);
                    int p4 = p3 < 0 ? -1 : line.indexOf('|', p3 + 1);
                    int p5 = p4 < 0 ? -1 : line.indexOf('|', p4 + 1);
                    int p6 = p5 < 0 ? -1 : line.indexOf('|', p5 + 1);
                    if (p6 < 0) {
                        continue;
                    }
                    String mid = line.substring(0, p1);
                    String kind = line.substring(p1 + 1, p2);
                    int sz = Integer.parseInt(line.substring(p2 + 1, p3));
                    int sc = Integer.parseInt(line.substring(p3 + 1, p4));
                    String who = line.substring(p4 + 1, p5);
                    String tm = line.substring(p5 + 1, p6);
                    String fn = line.substring(p6 + 1);
                    String tag = kind.equals("doc") ? "[файл]" : kind.equals("photo") || kind.equals("image")
                            ? "[фото]" : kind.equals("sticker") ? "[стикер]" : kind.equals("vnote") ? "[кружок]"
                            : kind.equals("video") ? "[видео]" : kind.equals("audio") ? "[аудио]" : "[голос]";
                    String info = sz > 0 ? ((sz + 1023) / 1024) + " КБ"
                            : (sc > 0 ? sc / 60 + ":" + (sc % 60 < 10 ? "0" : "") + sc % 60 : "");
                    String lbl = tag + " " + fn + (info.length() > 0 ? " (" + info + ")" : "") + ", " + who + " " + tm;
                    ids.addElement(mid);
                    kinds.addElement(kind);
                    sizes.addElement(new Integer(sz));
                    secs.addElement(new Integer(sc));
                    names.addElement(fn);
                    labels.addElement(lbl);
                    l.append(lbl, null);
                }
                if (ids.size() == 0) {
                    return "В этом чате пока нет файлов и медиа.";
                }
                int cnt = ids.size();
                tgFileIds = new String[cnt];
                tgFileKinds = new String[cnt];
                tgFileSizes = new int[cnt];
                tgFileSecs = new int[cnt];
                tgFileNames = new String[cnt];
                tgFileLabels = new String[cnt];
                for (int i = 0; i < cnt; i++) {
                    tgFileIds[i] = (String) ids.elementAt(i);
                    tgFileKinds[i] = (String) kinds.elementAt(i);
                    tgFileSizes[i] = ((Integer) sizes.elementAt(i)).intValue();
                    tgFileSecs[i] = ((Integer) secs.elementAt(i)).intValue();
                    tgFileNames[i] = (String) names.elementAt(i);
                    tgFileLabels[i] = (String) labels.elementAt(i);
                }
                l.addCommand(back);
                l.setCommandListener(GwUi.this);
                tgFileList = l;
                display.setCurrent(l);
                return null;
            }
        });
    }

    /** Меню действий с выбранным вложением: открыть/послушать или скачать на карту памяти. */
    private void tgOpenFileActions(int idx) {
        tgFileSel = idx;
        String kind = tgFileKinds[idx];
        int sz = tgFileSizes[idx];
        int sc = tgFileSecs[idx];
        String szStr = sz > 0 ? " (" + ((sz + 1023) / 1024) + " КБ)" : "";
        java.util.Vector codes = new java.util.Vector();
        List l = new List(tgFileNames[idx], List.IMPLICIT);
        if (kind.equals("photo") || kind.equals("image") || kind.equals("sticker")) {
            l.append("Показать в чате (экономно)", null);
            codes.addElement("view_img");
            if (media() != null) {
                l.append("Сохранить JPG на карту (~15 КБ)", null);
                codes.addElement("save:jpg");
                l.append("Сохранить оригинал на карту" + szStr, null);
                codes.addElement("save:raw");
            }
        } else if (kind.equals("vnote") || kind.equals("video")) {
            int kb3 = estimateKb(kind, sc);
            l.append("Смотреть сейчас 3GP (~" + kb3 + " КБ)", null);
            codes.addElement("play_vid");
            if (media() != null) {
                l.append("Сохранить 3GP на карту (~" + kb3 + " КБ)", null);
                codes.addElement("save:3gp");
                l.append("Сохранить оригинал MP4" + szStr, null);
                codes.addElement("save:raw");
            }
        } else if (kind.equals("voice") || kind.equals("audio")) {
            int kba = estimateKb(kind, sc);
            l.append("Слушать сейчас (~" + kba + " КБ)", null);
            codes.addElement("play_aud");
            if (media() != null) {
                l.append("Сохранить MP3 на карту (~" + kba + " КБ)", null);
                codes.addElement("save:mp3");
                l.append("Сохранить оригинал на карту" + szStr, null);
                codes.addElement("save:raw");
            }
        } else {
            if (media() != null) {
                l.append("Скачать файл на карту" + szStr, null);
                codes.addElement("save:raw");
            } else {
                l.append("(скачивание доступно в NokiaChat)", null);
                codes.addElement("none");
            }
        }
        tgFileActCodes = new String[codes.size()];
        codes.copyInto(tgFileActCodes);
        l.addCommand(back);
        l.setCommandListener(this);
        tgFileAct = l;
        display.setCurrent(l);
    }

    /** Потоковое скачивание файла/медиа кусками по 24 КБ прямо на карту памяти (без переполнения ОЗУ). */
    private void tgDownloadFile(final String mid, final String mode, final String fallbackName) {
        if (media() == null) {
            message("Файлы", "Сохранение на карту доступно в NokiaChat.");
            return;
        }
        jobMs = 240000;
        connect("Скачивание", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                long t0 = System.currentTimeMillis();
                int off = 0;
                int total = -1;
                String savedPath = null;
                TgMedia.FileWriter fw = null;
                try {
                    while (true) {
                        if (total > 0) {
                            int curPart = (off / 24000) + 1;
                            int allParts = (total + 23999) / 24000;
                            stage("Скачивание: кусок " + curPart + " из " + allParts
                                    + " (" + (off / 1024) + "/" + ((total + 1023) / 1024) + " КБ)");
                        } else {
                            stage("Шлюз готовит файл...");
                        }
                        byte[] r = cl.call("TG FGET " + tgChat + " " + mid + " " + mode + " " + off + " 24000");
                        int nl = -1;
                        for (int i = 0; i < r.length && i < 120; i++) {
                            if (r[i] == '\n') {
                                nl = i;
                                break;
                            }
                        }
                        byte[] hb = new byte[nl > 0 ? nl : Math.min(r.length, 200)];
                        System.arraycopy(r, 0, hb, 0, hb.length);
                        String head = utf8(hb);
                        if (!head.startsWith("200 ") || nl < 0) {
                            return "Не скачалось: " + head;
                        }
                        int sp = head.indexOf(' ', 4);
                        if (sp < 0) {
                            return "Неверный ответ шлюза: " + head;
                        }
                        total = Integer.parseInt(head.substring(4, sp));
                        String outName = head.substring(sp + 1).trim();
                        if (outName.length() == 0) {
                            outName = fallbackName;
                        }
                        if (fw == null) {
                            stage("Открываю карту памяти...\nРазреши запись на телефон.");
                            fw = media().openCardSave(outName);
                            savedPath = fw.path();
                        }
                        int chunkLen = r.length - nl - 1;
                        if (chunkLen > 0) {
                            fw.write(r, nl + 1, chunkLen);
                            off += chunkLen;
                        }
                        if (chunkLen == 0 || off >= total) {
                            break;
                        }
                    }
                } finally {
                    if (fw != null) {
                        fw.close();
                    }
                }
                long dt = (System.currentTimeMillis() - t0) / 1000;
                return "Сохранено на карту!\n\nФайл: " + savedPath
                        + "\nРазмер: " + ((off + 1023) / 1024) + " КБ (" + off + " Б)"
                        + "\nВремя: " + dt + " с.";
            }
        });
    }

    /** Выбор файла с карты памяти или из памяти телефона (например, запись диктофона из «Записи»). */
    private void tgPickAndSendFile() {
        if (media() == null) {
            return;
        }
        media().pickFile(display, reader, new TgMedia.FilePicked() {
            public void picked(String url, String name, long size) {
                if (url == null) {
                    return;
                }
                if (size <= 0) {
                    message("Отправка файла", "Файл «" + name + "» пустой (0 байт).");
                    return;
                }
                if (size > 3500000L) {
                    message("Отправка файла", "Файл «" + name + "» слишком большой ("
                            + (size / 1024) + " КБ). Максимум 3,5 МБ.");
                    return;
                }
                pickUrl = url;
                pickName = name;
                pickSize = size;
                String low = name.toLowerCase();
                String kb = ((size + 1023) / 1024) + " КБ";
                java.util.Vector modes = new java.util.Vector();
                List l = new List(name + " (" + kb + ")", List.IMPLICIT);
                if (low.endsWith(".amr") || low.endsWith(".wav") || low.endsWith(".awb")) {
                    l.append("Как голосовое в TG (" + kb + ")", null);
                    modes.addElement("voice");
                    l.append("Как файл-документ (" + kb + ")", null);
                    modes.addElement("doc");
                } else if (low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png")) {
                    l.append("Как фото в TG (" + kb + ")", null);
                    modes.addElement("photo");
                    l.append("Как файл без сжатия (" + kb + ")", null);
                    modes.addElement("doc");
                } else {
                    l.append("Отправить файл (" + kb + ")", null);
                    modes.addElement("doc");
                }
                l.append("Отмена", null);
                modes.addElement("cancel");
                tgSendModes = new String[modes.size()];
                modes.copyInto(tgSendModes);
                l.addCommand(back);
                l.setCommandListener(GwUi.this);
                tgSendModeList = l;
                display.setCurrent(l);
            }
        });
    }

    /** Потоковая отправка выбранного файла кусками по 24 КБ через TG UP + TG SENDFILE. */
    private void tgUploadFile(final String url, final String name, final long size, final String mode) {
        jobMs = 240000;
        connect("Отправка файла", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String uid = Long.toString(System.currentTimeMillis(), 36);
                int totalParts = (int) ((size + 23999L) / 24000L);
                if (totalParts < 1) {
                    totalParts = 1;
                }
                byte[] buf = new byte[24000];
                TgMedia.FileReader fr = null;
                int part = 0;
                long sentBytes = 0;
                try {
                    stage("Открываю файл...\nРазреши чтение с телефона.");
                    fr = media().openRead(url);
                    while (true) {
                        int n = fr.read(buf);
                        if (n <= 0) {
                            break;
                        }
                        stage("Отправка " + name + ": кусок " + (part + 1) + " из " + totalParts
                                + " (" + (sentBytes / 1024) + "/" + ((size + 1023) / 1024) + " КБ)");
                        byte[] head = ("TG UP " + uid + " " + part + "\n").getBytes("UTF-8");
                        byte[] cmd = new byte[head.length + n];
                        System.arraycopy(head, 0, cmd, 0, head.length);
                        System.arraycopy(buf, 0, cmd, head.length, n);
                        String r = utf8(cl.callRaw(cmd));
                        if (!r.startsWith("OK")) {
                            return "Не отправилось на куске " + (part + 1) + ": " + r;
                        }
                        sentBytes += n;
                        part++;
                    }
                } finally {
                    if (fr != null) {
                        fr.close();
                    }
                }
                stage(mode.equals("voice") ? "Шлюз перекодирует в голосовое TG..." : "Шлюз отправляет файл в Telegram...");
                String cleanName = name.replace('\n', ' ').replace('\r', ' ');
                String r = utf8(cl.callZ("TG SENDFILE " + tgChat + " " + uid + " " + mode + " " + cleanName));
                if (!r.startsWith("OK")) {
                    return "Не отправилось: " + r;
                }
                String chat = utf8(cl.callZ("TG READ " + tgChat));
                if (chat.startsWith("200 ")) {
                    tgShow(tgChat, tgTitle, chat);
                    return null;
                }
                return "Файл «" + name + "» отправлен (" + ((sentBytes + 1023) / 1024) + " КБ).";
            }
        });
    }

    private static void loadOpt() {
        if (optLoaded) {
            return;
        }
        optLoaded = true;
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore("gwopt", true);
            if (rs.getNumRecords() > 0) {
                autoImages = rs.getRecord(1)[0] == 1;
            }
        } catch (Throwable e) {
            autoImages = false;
        } finally {
            close(rs);
        }
    }

    private static void saveOpt() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore("gwopt", true);
            byte[] b = {(byte) (autoImages ? 1 : 0)};
            if (rs.getNumRecords() > 0) {
                rs.setRecord(1, b, 0, 1);
            } else {
                rs.addRecord(b, 0, 1);
            }
        } catch (Throwable e) {
            // не сохранилось - до выхода
        } finally {
            close(rs);
        }
    }

    private void stopPlayer() {
        if (player != null) {
            try {
                player.close();
            } catch (Throwable e) {
                // уже закрыт
            }
            player = null;
        }
    }

    private void tgOpen(final String id, final String title) {
        connect("Телеграм", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("TG READ " + id));
                if (!r.startsWith("200 ")) {
                    return r;
                }
                tgShow(id, title, r);
                return null;
            }
        });
    }

    /** Переписка в читалке: новые сообщения сверху. */
    private void tgShow(String id, String title, String reply) {
        tgChat = id;
        tgTitle = title;
        tgMode = true;
        agyMode = false;
        int a = reply.indexOf('\n');
        pageText = reply.substring(a + 1)
                + "\n\n> Левая клавиша - ответить или обновить, правая - к списку чатов.";
        if (reader == null) {
            reader = new ReadView(this);
        }
        reader.open(0, 0);
        display.setCurrent(reader);
    }

    // ---------- Antigravity (ИИ через шлюз: mock / CLI / HTTP) ----------

    private void agyShowChats() {
        connect("Antigravity", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("AGY CHATS"));
                if (!r.startsWith("OK")) {
                    return r;
                }
                int nl0 = r.indexOf('\n');
                String hdr = r.substring(2, nl0 < 0 ? r.length() : nl0).trim();
                java.util.Vector ids = new java.util.Vector();
                java.util.Vector titles = new java.util.Vector();
                List l = new List("Antigravity " + hdr, List.IMPLICIT);
                l.append("+ Новый диалог...", null);
                ids.addElement("+");
                titles.addElement("");
                if (media() != null) {
                    l.append("+ Импорт .md / .txt...", null);
                    ids.addElement("I");
                    titles.addElement("");
                }
                int p = nl0;
                while (p >= 0 && p < r.length()) {
                    int e = r.indexOf('\n', p + 1);
                    String line = r.substring(p + 1, e < 0 ? r.length() : e);
                    p = e;
                    int a = line.indexOf('|');
                    int b = a < 0 ? -1 : line.indexOf('|', a + 1);
                    int c = b < 0 ? -1 : line.indexOf('|', b + 1);
                    if (c < 0) {
                        continue;
                    }
                    String cid = line.substring(0, a);
                    String cnt = line.substring(a + 1, b);
                    String title = line.substring(b + 1, c);
                    ids.addElement(cid);
                    titles.addElement(title);
                    l.append(title + " (" + cnt + "): " + line.substring(c + 1), null);
                }
                l.append("Статус бэкенда", null);
                ids.addElement("?");
                titles.addElement("");
                agyIds = new String[ids.size()];
                ids.copyInto(agyIds);
                agyTitles = new String[titles.size()];
                titles.copyInto(agyTitles);
                l.addCommand(back);
                l.setCommandListener(GwUi.this);
                agyList = l;
                display.setCurrent(l);
                return null;
            }
        });
    }

    private void agyOpen(final String id, final String title) {
        agyOpen(id, title, 1);
    }

    private void agyOpen(final String id, final String title, final int page) {
        connect("Antigravity", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("AGY READ " + id + " " + page));
                if (!r.startsWith("200 ")) {
                    return r;
                }
                agyShow(id, title, r);
                return null;
            }
        });
    }

    private void agyShow(String id, String title, String reply) {
        agyChat = id;
        agyTitle = title;
        agyMode = true;
        tgMode = false;
        agyPage = 1;
        agyTotal = 1;
        int a = reply.indexOf('\n');
        String head = a > 4 ? reply.substring(4, a).trim() : "";
        int sp = head.indexOf(' ');
        String pt = sp > 0 ? head.substring(0, sp) : head;
        int sl = pt.indexOf('/');
        if (sl > 0 && sl < pt.length() - 1) {
            try {
                agyPage = Integer.parseInt(pt.substring(0, sl));
                agyTotal = Integer.parseInt(pt.substring(sl + 1));
            } catch (Throwable e) {
                agyPage = 1;
                agyTotal = 1;
            }
        }
        String pgHint = agyTotal > 1 ? ("Стр. " + agyPage + " из " + agyTotal + ". ") : "";
        pageText = reply.substring(a + 1)
                + "\n\n> " + pgHint + "Левая клавиша - меню (написать / голосом / экспорт в Справочник и .md), правая - к списку.";
        if (reader == null) {
            reader = new ReadView(this);
        }
        reader.open(0, 0);
        display.setCurrent(reader);
    }

    private void agySend(final String text) {
        jobMs = 120000;
        connect("Antigravity", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                stage("Antigravity думает...");
                String r = utf8(cl.callZ("AGY SEND " + agyChat + " " + text));
                if (!r.startsWith("200 ")) {
                    return r;
                }
                agyShow(agyChat, agyTitle, r);
                return null;
            }
        });
    }

    private void agyCreate(final String title) {
        connect("Antigravity", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("AGY NEW " + title));
                if (!r.startsWith("OK ")) {
                    return r;
                }
                String rest = r.substring(3).trim();
                int sp = rest.indexOf(' ');
                String nid = sp < 0 ? rest : rest.substring(0, sp);
                String nt = sp < 0 ? ("Диалог #" + nid) : rest.substring(sp + 1).trim();
                String chat = utf8(cl.callZ("AGY READ " + nid));
                if (chat.startsWith("200 ")) {
                    agyShow(nid, nt, chat);
                    return null;
                }
                return "Создан диалог " + nt;
            }
        });
    }

    private void agyClear() {
        connect("Antigravity", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("AGY CLEAR " + agyChat));
                if (r.startsWith("200 ")) {
                    agyShow(agyChat, agyTitle, r);
                    return null;
                }
                return r;
            }
        });
    }



    /** Записать голосовой промпт с микрофона для Antigravity (AMR -> Whisper на Pi -> agy). */
    private void agyRecordVoice() {
        if (media() == null) {
            return;
        }
        media().record(display, 60, new TgMedia.Recorded() {
            public void recorded(byte[] data, String type, int secs, String why) {
                if (data == null) {
                    if (why != null) {
                        message("Голосовой промпт", "Не записалось: " + why);
                    } else {
                        display.setCurrent(reader);
                    }
                    return;
                }
                recData = data;
                recSecs = secs;
                confirm("Спросить Antigravity?", "Отправить " + secs / 60 + ":" + (secs % 60 < 10 ? "0" : "")
                        + secs % 60 + " (" + (data.length + 1023) / 1024 + " КБ)", new Runnable() {
                    public void run() {
                        agySendVoice();
                    }
                });
            }
        });
    }

    /** Отправка голосового промпта в Antigravity: TG UP кусками 24 КБ -> AGY VOICE. */
    private void agySendVoice() {
        final byte[] data = recData;
        final int secs = recSecs;
        recData = null;
        jobMs = 240000;
        connect("Antigravity (голос)", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String uid = Long.toString(System.currentTimeMillis(), 36);
                int n = 0;
                int parts = (data.length + 23999) / 24000;
                for (int off = 0; off < data.length; off += 24000) {
                    stage("Отправка голоса: кусок " + (n + 1) + " из " + parts);
                    int len = Math.min(24000, data.length - off);
                    byte[] head = ("TG UP " + uid + " " + n + "\n").getBytes("UTF-8");
                    byte[] cmd = new byte[head.length + len];
                    System.arraycopy(head, 0, cmd, 0, head.length);
                    System.arraycopy(data, off, cmd, head.length, len);
                    String r = utf8(cl.callRaw(cmd));
                    if (!r.startsWith("OK")) {
                        return "Не отправилось: " + r;
                    }
                    n++;
                }
                stage("Расшифровка речи и ответ Antigravity...");
                String r = utf8(cl.callZ("AGY VOICE " + agyChat + " " + uid + " " + secs));
                if (r.startsWith("200 ")) {
                    agyShow(agyChat, agyTitle, r);
                    return null;
                }
                return r;
            }
        });
    }



    /** Отправка записи диктофона (.amr/.wav) или текстового файла как промпта в Antigravity. */
    private void agyPickFile() {
        if (media() == null) {
            return;
        }
        media().pickFile(display, reader, new TgMedia.FilePicked() {
            public void picked(final String url, final String name, final long size) {
                if (url == null) {
                    return;
                }
                if (size <= 0) {
                    message("Antigravity", "Файл «" + name + "» пустой.");
                    return;
                }
                String low = name.toLowerCase();
                final boolean isAudio = low.endsWith(".amr") || low.endsWith(".wav")
                        || low.endsWith(".awb") || low.endsWith(".mp3") || low.endsWith(".ogg");
                long maxSz = isAudio ? 1500000L : 64000L;
                if (size > maxSz) {
                    message("Antigravity", "Файл «" + name + "» слишком большой (" + (size / 1024)
                            + " КБ, лимит " + (maxSz / 1024) + " КБ).");
                    return;
                }
                String kb = ((size + 1023) / 1024) + " КБ";
                confirm(name + " (" + kb + ")",
                        isAudio ? "Расшифровать и спросить (" + kb + ")" : "Отправить текст в AI (" + kb + ")",
                        new Runnable() {
                            public void run() {
                                agyUploadFile(url, name, size, isAudio);
                            }
                        });
            }
        });
    }

    private void agyUploadFile(final String url, final String name, final long size, final boolean isAudio) {
        jobMs = 240000;
        connect("Antigravity", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String uid = Long.toString(System.currentTimeMillis(), 36);
                int totalParts = (int) ((size + 23999L) / 24000L);
                if (totalParts < 1) {
                    totalParts = 1;
                }
                byte[] buf = new byte[24000];
                TgMedia.FileReader fr = null;
                int part = 0;
                try {
                    stage("Открываю файл...\nРазреши чтение с телефона.");
                    fr = media().openRead(url);
                    while (true) {
                        int n = fr.read(buf);
                        if (n <= 0) {
                            break;
                        }
                        stage("Отправка " + name + ": кусок " + (part + 1) + " из " + totalParts);
                        byte[] head = ("TG UP " + uid + " " + part + "\n").getBytes("UTF-8");
                        byte[] cmd = new byte[head.length + n];
                        System.arraycopy(head, 0, cmd, 0, head.length);
                        System.arraycopy(buf, 0, cmd, head.length, n);
                        String r = utf8(cl.callRaw(cmd));
                        if (!r.startsWith("OK")) {
                            return "Не отправилось: " + r;
                        }
                        part++;
                    }
                } finally {
                    if (fr != null) {
                        fr.close();
                    }
                }
                stage(isAudio ? "Расшифровка речи и ответ Antigravity..." : "Antigravity читает файл и отвечает...");
                String cleanName = name.replace('\n', ' ').replace('\r', ' ');
                String cmd = isAudio ? ("AGY VOICE " + agyChat + " " + uid + " 0")
                        : ("AGY FILE " + agyChat + " " + uid + " " + cleanName);
                String r = utf8(cl.callZ(cmd));
                if (r.startsWith("200 ")) {
                    agyShow(agyChat, agyTitle, r);
                    return null;
                }
                return r;
            }
        });
    }

    /** Потоковое скачивание диалога (.spb в Books/ для Справочника, .md или блока кода в Downloads/). */
    private void agyDownload(final String fmt, final String subDir, final String fallbackName, final String doneHint) {
        if (media() == null) {
            message("Экспорт", "Сохранение на карту доступно в NokiaChat.");
            return;
        }
        jobMs = 180000;
        connect("Экспорт", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                long t0 = System.currentTimeMillis();
                int off = 0;
                int total = -1;
                String savedPath = null;
                TgMedia.FileWriter fw = null;
                try {
                    while (true) {
                        if (total > 0) {
                            int curPart = (off / 24000) + 1;
                            int allParts = (total + 23999) / 24000;
                            stage("Скачивание: кусок " + curPart + " из " + allParts
                                    + " (" + (off / 1024) + "/" + ((total + 1023) / 1024) + " КБ)");
                        } else {
                            stage("Шлюз собирает файл...");
                        }
                        byte[] r = cl.callZ("AGY FGET " + agyChat + " " + fmt + " " + off + " 24000");
                        int nl = -1;
                        for (int i = 0; i < r.length && i < 160; i++) {
                            if (r[i] == '\n') {
                                nl = i;
                                break;
                            }
                        }
                        byte[] hb = new byte[nl > 0 ? nl : Math.min(r.length, 200)];
                        System.arraycopy(r, 0, hb, 0, hb.length);
                        String head = utf8(hb);
                        if (!head.startsWith("200 ") || nl < 0) {
                            return "Не скачалось: " + head;
                        }
                        int sp = head.indexOf(' ', 4);
                        if (sp < 0) {
                            return "Неверный ответ шлюза: " + head;
                        }
                        total = Integer.parseInt(head.substring(4, sp));
                        String outName = head.substring(sp + 1).trim();
                        if (outName.length() == 0) {
                            outName = fallbackName;
                        }
                        if (fw == null) {
                            stage("Открываю карту памяти...\nРазреши запись на телефон.");
                            fw = media().openCardSave(subDir, outName);
                            savedPath = fw.path();
                        }
                        int chunkLen = r.length - nl - 1;
                        if (chunkLen > 0) {
                            fw.write(r, nl + 1, chunkLen);
                            off += chunkLen;
                        }
                        if (chunkLen == 0 || off >= total) {
                            break;
                        }
                    }
                } finally {
                    if (fw != null) {
                        fw.close();
                    }
                }
                long dt = (System.currentTimeMillis() - t0) / 1000;
                return "Сохранено на карту!\n\nФайл: " + savedPath
                        + "\nРазмер: " + ((off + 1023) / 1024) + " КБ (" + off + " Б)"
                        + "\nВремя: " + dt + " с."
                        + (doneHint != null ? ("\n\n" + doneHint) : "");
            }
        });
    }

    /** Список блоков кода из текущего диалога для скачивания в Downloads/. */
    private void agyShowCodes() {
        connect("Код из чата", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ("AGY CODES " + agyChat));
                if (!r.startsWith("OK")) {
                    return r;
                }
                java.util.Vector ids = new java.util.Vector();
                java.util.Vector names = new java.util.Vector();
                List l = new List("Код: " + agyTitle, List.IMPLICIT);
                int p = r.indexOf('\n');
                while (p >= 0 && p < r.length()) {
                    int e = r.indexOf('\n', p + 1);
                    String line = r.substring(p + 1, e < 0 ? r.length() : e);
                    p = e;
                    int a = line.indexOf('|');
                    int b = a < 0 ? -1 : line.indexOf('|', a + 1);
                    int c = b < 0 ? -1 : line.indexOf('|', b + 1);
                    if (c < 0) {
                        continue;
                    }
                    String cid = line.substring(0, a);
                    int sz = 0;
                    try {
                        sz = Integer.parseInt(line.substring(a + 1, b));
                    } catch (Throwable ex) {
                        sz = 0;
                    }
                    String fn = line.substring(b + 1, c);
                    String prev = line.substring(c + 1);
                    ids.addElement(cid);
                    names.addElement(fn);
                    l.append(fn + " (" + ((sz + 1023) / 1024) + "К): " + prev, null);
                }
                if (ids.size() == 0) {
                    return "В этом диалоге нет блоков кода.";
                }
                agyCodeIds = new String[ids.size()];
                ids.copyInto(agyCodeIds);
                agyCodeNames = new String[names.size()];
                names.copyInto(agyCodeNames);
                l.addCommand(back);
                l.setCommandListener(GwUi.this);
                agyCodeList = l;
                display.setCurrent(l);
                return null;
            }
        });
    }

    /** Импорт .md/.txt файла с карты памяти как нового диалога Antigravity. */
    private void agyPickImport() {
        if (media() == null) {
            return;
        }
        media().pickFile(display, agyList != null ? (Displayable) agyList : menu, new TgMedia.FilePicked() {
            public void picked(final String url, final String name, final long size) {
                if (url == null) {
                    return;
                }
                if (size <= 0) {
                    message("Импорт", "Файл «" + name + "» пустой.");
                    return;
                }
                if (size > 262144L) {
                    message("Импорт", "Файл «" + name + "» слишком большой (" + (size / 1024) + " КБ, лимит 256 КБ).");
                    return;
                }
                String kb = ((size + 1023) / 1024) + " КБ";
                confirm("Импорт " + name + "?", "Загрузить как диалог (" + kb + ")", new Runnable() {
                    public void run() {
                        agyUploadImport(url, name, size);
                    }
                });
            }
        });
    }

    private void agyUploadImport(final String url, final String name, final long size) {
        jobMs = 180000;
        connect("Импорт диалога", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String uid = Long.toString(System.currentTimeMillis(), 36);
                int totalParts = (int) ((size + 23999L) / 24000L);
                if (totalParts < 1) {
                    totalParts = 1;
                }
                byte[] buf = new byte[24000];
                TgMedia.FileReader fr = null;
                int part = 0;
                try {
                    stage("Открываю файл...\nРазреши чтение с телефона.");
                    fr = media().openRead(url);
                    while (true) {
                        int n = fr.read(buf);
                        if (n <= 0) {
                            break;
                        }
                        stage("Загрузка " + name + ": кусок " + (part + 1) + " из " + totalParts);
                        byte[] head = ("TG UP " + uid + " " + part + "\n").getBytes("UTF-8");
                        byte[] cmd = new byte[head.length + n];
                        System.arraycopy(head, 0, cmd, 0, head.length);
                        System.arraycopy(buf, 0, cmd, head.length, n);
                        String r = utf8(cl.callRaw(cmd));
                        if (!r.startsWith("OK")) {
                            return "Не загрузилось: " + r;
                        }
                        part++;
                    }
                } finally {
                    if (fr != null) {
                        fr.close();
                    }
                }
                stage("Создаю диалог из файла...");
                String cleanName = name.replace('\n', ' ').replace('\r', ' ');
                String r = utf8(cl.callZ("AGY IMPORT " + uid + " " + cleanName));
                if (!r.startsWith("OK ")) {
                    return r;
                }
                String rest = r.substring(3).trim();
                int sp = rest.indexOf(' ');
                String nid = sp < 0 ? rest : rest.substring(0, sp);
                String nt = sp < 0 ? ("Импорт #" + nid) : rest.substring(sp + 1).trim();
                String chat = utf8(cl.callZ("AGY READ " + nid + " 1"));
                if (chat.startsWith("200 ")) {
                    agyShow(nid, nt, chat);
                    return null;
                }
                return "Импортировано: " + nt;
            }
        });
    }

    private void tgSend(final String text) {
        connect("Телеграм", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String s = utf8(cl.callZ("TG SEND " + tgChat + " " + text));
                if (!s.startsWith("OK")) {
                    return "Не отправилось: " + s;
                }
                String r = utf8(cl.callZ("TG READ " + tgChat));
                if (r.startsWith("200 ")) {
                    tgShow(tgChat, tgTitle, r);
                    return null;
                }
                return "Отправлено.";
            }
        });
    }

    private void showPage(String reply, String stats) {
        tgMode = false;
        agyMode = false;
        int a = reply.indexOf('\n');
        int b = a < 0 ? -1 : reply.indexOf('\n', a + 1);
        if (!reply.startsWith("200 ") || a < 0 || b < 0) {
            message("Страница", reply + "\n\n" + stats);
            return;
        }
        curUrl = reply.substring(4, a);
        String pg = reply.substring(a + 1, b);              // «стр. 3 из 17 (кэш)»
        try {
            int sp1 = pg.indexOf(' ');
            int sp2 = pg.indexOf(' ', sp1 + 1);
            curPage = Integer.parseInt(pg.substring(sp1 + 1, sp2));
            int iz = pg.indexOf("из ");
            int end = iz + 3;
            while (end < pg.length() && pg.charAt(end) >= '0' && pg.charAt(end) <= '9') {
                end++;
            }
            curTotal = Integer.parseInt(pg.substring(iz + 3, end));
        } catch (Throwable e) {
            curPage = 1;
            curTotal = 1;
        }
        pageText = reply.substring(b + 1)
                + "\n\n> " + pg + ". " + stats
                + "\n\n> Левая клавиша - меню страницы (дальше, ссылка), правая - назад, 9 - ссылка по номеру.";
        if (reader == null) {
            reader = new ReadView(this);
        }
        reader.open(0, 0);
        display.setCurrent(reader);
    }

    public String chapterText(int ch) {
        return pageText;
    }

    /** Картинка k текущей страницы: из памяти или поставить в очередь (IMG k адрес). */
    public javax.microedition.lcdui.Image image(String ref) {
        synchronized (imgs) {
            String key = tgMode ? "tg:" + tgChat : curUrl;   // картинки страницы или чата
            if (key == null) {
                return null;
            }
            if (!key.equals(imgUrl)) {
                imgs.clear();                 // другая страница - старые картинки не нужны
                imgQueue.removeAllElements();
                imgUrl = key;
            }
            if (!autoImages && !key.equals(imgAllow) && !(key.equals(imgPickKey) && imgPicked.contains(ref))) {
                return null;                  // трафик: только выбранные или после «Показать все картинки»
            }
            Object o = imgs.get(ref);
            if (o instanceof javax.microedition.lcdui.Image) {
                return (javax.microedition.lcdui.Image) o;
            }
            if (o == null && imgs.size() < 24) {
                imgs.put(ref, LOADING);       // уже в пути - второй раз в очередь не ставить
                imgQueue.addElement(ref);
                if (!imgLoader) {
                    imgLoader = true;
                    new Thread() {
                        public void run() {
                            loadImages();
                        }
                    }.start();
                }
            }
            return null;
        }
    }

    /** Грузит картинки по одной, пока очередь не опустеет. Ответ шлюза: «200 WxH\n» + JPEG. */
    private void loadImages() {
        while (true) {
            String ref;
            String url;
            synchronized (imgs) {
                if (imgQueue.size() == 0 || client == null) {
                    for (int i = 0; i < imgQueue.size(); i++) {
                        imgs.remove(imgQueue.elementAt(i));   // не дождались связи - спросить позже
                    }
                    imgQueue.removeAllElements();
                    imgLoader = false;
                    return;
                }
                ref = (String) imgQueue.elementAt(0);
                imgQueue.removeElementAt(0);
                url = imgUrl;
            }
            Object got = FAILED;
            try {
                GwClient cl = client;
                if (cl == null) {
                    throw new java.io.IOException("нет соединения");
                }
                java.util.TimerTask w = arm(15000);
                byte[] r;
                synchronized (cl) {           // соединение наше: ход загрузки - этой картинки
                    imgLoading = ref;
                    try {
                        // чат: «TG IMG чат номер» (ref = m<номер>), страница: «IMG k адрес»
                        r = cl.call(url.startsWith("tg:") ? "TG IMG " + url.substring(3) + " " + ref.substring(1)
                                : "IMG " + ref + " " + url);
                    } finally {
                        imgLoading = null;
                        w.cancel();
                        if (reader != null) {
                            reader.loading(null, -1);
                        }
                    }
                }
                lastUse = System.currentTimeMillis();
                int nl = -1;
                for (int i = 0; i < r.length && i < 40; i++) {
                    if (r[i] == '\n') {
                        nl = i;
                        break;
                    }
                }
                if (r.length > 4 && r[0] == '2' && r[1] == '0' && r[2] == '0' && nl > 0) {
                    got = javax.microedition.lcdui.Image.createImage(r, nl + 1, r.length - nl - 1);
                }
            } catch (Throwable e) {
                got = FAILED;                 // нет связи или не картинка - останется рамка
            }
            synchronized (imgs) {
                if (url.equals(imgUrl)) {
                    imgs.put(ref, got);
                }
            }
            if (got != FAILED && reader != null) {
                reader.imagesChanged();
            }
        }
    }

    /** Левая софт-клавиша читалки: меню страницы. */
    public void readerMenu() {
        if (agyMode) {
            String mTitle = agyTotal > 1 ? (agyTitle + " (" + agyPage + "/" + agyTotal + ")") : agyTitle;
            pageMenu = new List(mTitle, List.IMPLICIT);
            pageMenu.append("Написать...", null);
            if (media() != null) {
                pageMenu.append("Сказать голосом...", null);
                pageMenu.append("Диктофон / файл...", null);
            }
            if (agyPage < agyTotal) {
                pageMenu.append("Раньше (стр. " + (agyPage + 1) + "/" + agyTotal + ")", null);
            }
            if (agyPage > 1) {
                pageMenu.append("Новее (стр. " + (agyPage - 1) + "/" + agyTotal + ")", null);
            }
            if (media() != null) {
                pageMenu.append("В Справочник (.spb)", null);
                pageMenu.append("Экспорт в .md", null);
                pageMenu.append("Скачать код...", null);
            }
            pageMenu.append("Обновить", null);
            pageMenu.append("Очистить историю", null);
            pageMenu.append("К списку диалогов", null);
            pageMenu.append("В меню шлюза", null);
            pageMenu.setCommandListener(this);
            display.setCurrent(pageMenu);
            return;
        }
        if (tgMode) {
            pageMenu = new List(tgTitle, List.IMPLICIT);
            pageMenu.append("Ответить...", null);
            pageMenu.append("Файлы и медиа...", null);
            if (media() != null) {
                pageMenu.append("Отправить файл...", null);
                pageMenu.append("Записать голосовое...", null);
            }
            pageMenu.append("Голосовые и видео...", null);
            if (!autoImages) {
                pageMenu.append("Выбрать картинку...", null);
                pageMenu.append("Показать все картинки", null);
            }
            pageMenu.append("Обновить чат", null);
            pageMenu.append("К списку чатов", null);
            pageMenu.append("Не пускать больше...", null);
            pageMenu.append("В меню шлюза", null);
            pageMenu.setCommandListener(this);
            display.setCurrent(pageMenu);
            return;
        }
        pageMenu = new List("стр. " + curPage + " из " + curTotal, List.IMPLICIT);
        pageMenu.append("Читать дальше", null);
        if (curPage < curTotal) {
            pageMenu.append("Следующая страница", null);
        }
        if (curPage > 1) {
            pageMenu.append("Предыдущая страница", null);
        }
        pageMenu.append("Ссылка по номеру...", null);
        if (!autoImages) {
            pageMenu.append("Выбрать картинку...", null);
            pageMenu.append("Показать все картинки", null);
        }
        pageMenu.append("Форма (поиск)...", null);
        pageMenu.append("Другой адрес...", null);
        pageMenu.append("В меню шлюза", null);
        pageMenu.setCommandListener(this);
        display.setCurrent(pageMenu);
    }

    public void closeReader() {
        if (agyMode) {
            agyShowChats();
            return;
        }
        if (tgMode) {
            tgShowChats();
            return;
        }
        show();
    }

    /** Клавиша 9: открыть ссылку по номеру. */
    public void showOutline() {
        if (agyMode) {
            ask(8, "Вопрос Antigravity", "", TextField.ANY);
            return;
        }
        ask(4, "Номер ссылки [n]", "", TextField.NUMERIC);
    }

    private void pageMenuAction(String item) {
        if (agyMode) {
            if (item.startsWith("Написать")) {
                ask(8, "Вопрос: " + agyTitle, "", TextField.ANY);
            } else if (item.startsWith("Сказать")) {
                agyRecordVoice();
            } else if (item.startsWith("Диктофон")) {
                agyPickFile();
            } else if (item.startsWith("Раньше")) {
                agyOpen(agyChat, agyTitle, agyPage + 1);
            } else if (item.startsWith("Новее")) {
                agyOpen(agyChat, agyTitle, agyPage - 1);
            } else if (item.startsWith("В Справочник")) {
                agyDownload("spb", "Books", "agy_" + agyChat + ".spb",
                        "Открой «Справочник» -> «Книги на карте», чтобы читать весь диалог по главам офлайн.");
            } else if (item.startsWith("Экспорт")) {
                agyDownload("md", "Downloads", "agy_" + agyChat + ".md",
                        "Чистый Markdown: можно передать в другую ИИ-сессию или импортировать обратно.");
            } else if (item.startsWith("Скачать код")) {
                agyShowCodes();
            } else if (item.startsWith("Обновить")) {
                agyOpen(agyChat, agyTitle, agyPage);
            } else if (item.startsWith("Очистить")) {
                agyClear();
            } else if (item.startsWith("К списку")) {
                agyShowChats();
            } else {
                show();
            }
            return;
        }
        if (tgMode) {
            if (item.startsWith("Ответить")) {
                ask(7, "Ответ: " + tgTitle, "", TextField.ANY);
            } else if (item.startsWith("Файлы")) {
                tgFiles();
            } else if (item.startsWith("Отправить файл")) {
                tgPickAndSendFile();
            } else if (item.startsWith("Голосовые")) {
                tgVoices();
            } else if (item.startsWith("Записать")) {
                tgRecord();
            } else if (item.startsWith("Показать все")) {
                imgAllow = "tg:" + tgChat;
                display.setCurrent(reader);
                reader.imagesChanged();
            } else if (item.startsWith("Выбрать картинку")) {
                pickImage("tg:" + tgChat);
            } else if (item.startsWith("Обновить")) {
                tgOpen(tgChat, tgTitle);
            } else if (item.startsWith("К списку")) {
                tgShowChats();
            } else if (item.startsWith("Не пускать")) {
                tgAskDecide(tgChat, tgTitle, false);
            } else {
                show();
            }
            return;
        }
        if (item.startsWith("Читать")) {
            display.setCurrent(reader);
        } else if (item.startsWith("Следующая")) {
            loadPage("PAGE " + (curPage + 1) + " " + curUrl);
        } else if (item.startsWith("Предыдущая")) {
            loadPage("PAGE " + (curPage - 1) + " " + curUrl);
        } else if (item.startsWith("Ссылка")) {
            ask(4, "Номер ссылки [n]", "", TextField.NUMERIC);
        } else if (item.startsWith("Показать все")) {
            imgAllow = curUrl;
            display.setCurrent(reader);
            reader.imagesChanged();
        } else if (item.startsWith("Выбрать картинку")) {
            pickImage(curUrl);
        } else if (item.startsWith("Форма")) {
            ask(5, "Номер формы [фN]", formNo, TextField.NUMERIC);
        } else if (item.startsWith("Другой")) {
            ask(3, "Адрес страницы", curUrl != null ? curUrl : lastUrl, TextField.URL);
        } else {
            show();
        }
    }

    /** Загрузить страницу: cmd - «PAGE n url» или «LINK k url». */
    private void loadPage(final String cmd) {
        connectRaw("Страница", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                long t = System.currentTimeMillis();
                byte[] r = cl.callZ(cmd);
                final String stats = "(" + r.length + " байт текста, по сети " + cl.lastWire + " байт, "
                        + (System.currentTimeMillis() - t) + " мс)";
                showPage(utf8(r), stats);
                return null;                                // показано само
            }
        });
    }

    private String lastMsg;             // последнее сообщение - для самопроверки

    /**
     * Для самопроверки: команда шлюза и ответ (ждёт до 60 с). Ошибки соединения
     * попадают в исключение с текстом, который иначе показался бы на экране.
     */
    /** После самопроверки: закрыть соединение со шлюзом. */
    void closeAfterTest() {
        closeConn();
    }

    /** Есть ли ключ телефона (без него к шлюзу не подключиться). */
    boolean hasKey() {
        return seed != null;
    }

    /** Ещё один секрет из ключа телефона (например, ключ SSH): SHA-256(метка || seed). */
    byte[] derivedKey(String label) {
        if (seed == null) {
            return null;
        }
        byte[] t = NoiseIK.cat(NoiseIK.ascii(label), seed);
        return Sha256.hash(t, 0, t.length);
    }

    /**
     * Отдельное соединение-труба через шлюз к host:port (для SSH). Общее соединение
     * браузера и чатов не трогает. Закрыть - GwPipe.close().
     */
    GwPipe openPipe(String host, int port) throws java.io.IOException {
        if (seed == null) {
            throw new java.io.IOException("нет ключа телефона: «Шлюз (настройка)» - «Создать ключ телефона»");
        }
        final SocketConnection s = openAny();
        final java.io.InputStream i = s.openInputStream();
        final java.io.OutputStream o = s.openOutputStream();
        Runnable closer = new Runnable() {
            public void run() {
                try {
                    i.close();
                } catch (Throwable e) {
                    // ничего
                }
                try {
                    o.close();
                } catch (Throwable e) {
                    // ничего
                }
                try {
                    s.close();
                } catch (Throwable e) {
                    // ничего
                }
            }
        };
        try {
            GwClient c = new GwClient(new DataInputStream(i), new DataOutputStream(o));
            byte[][] pr;
            synchronized (lock) {
                if (prep == null || myPub == null) {
                    prepare();
                }
                pr = prep;
                prep = null;
            }
            c.handshake(staticPriv(), myPub, Hex.unhex(SERVER_PUB), pr[0], pr[1], pr[2], ss, null);
            prepareAsync();
            GwPipe p = GwPipe.open(c, host, port);
            p.closer = closer;
            return p;
        } catch (java.io.IOException e) {
            closer.run();
            throw e;
        } catch (RuntimeException e) {
            closer.run();
            throw new java.io.IOException(e.getMessage() != null ? e.getMessage() : e.toString());
        }
    }

    String selfTestCall(final String cmd) throws Exception {
        if (seed == null) {
            throw new Exception("нет ключа телефона - пункт «Создать ключ телефона»");
        }
        final String[] res = new String[1];
        final Object done = new Object();
        lastMsg = null;
        connectRaw("Самопроверка", null, new Job() {
            public String run(GwClient cl, String st) throws Exception {
                String r = utf8(cl.callZ(cmd));
                synchronized (done) {
                    res[0] = r;
                    done.notifyAll();
                }
                return null;
            }
        });
        long end = System.currentTimeMillis() + 60000;
        synchronized (done) {
            while (res[0] == null && lastMsg == null && System.currentTimeMillis() < end) {
                done.wait(500);
            }
        }
        if (res[0] == null) {
            throw new Exception(lastMsg != null ? lastMsg : "нет ответа шлюза за 60 с");
        }
        return res[0];
    }

    private void message(String title, String text) {
        lastMsg = title + ": " + text;
        Form f = new Form(title);
        // длинный текст - кусками, иначе StringItem на телефоне тормозит
        for (int i = 0; i < text.length(); i += 1500) {
            f.append(new StringItem(null, text.substring(i, Math.min(text.length(), i + 1500))));
        }
        f.addCommand(back);
        f.setCommandListener(this);
        display.setCurrent(f);
    }

    private static String utf8(byte[] b) {
        try {
            return new String(b, "UTF-8");
        } catch (Throwable e) {
            return new String(b);
        }
    }

    // ---------- события ----------

    public void commandAction(Command c, Displayable d) {
        if (d == menu) {
            if (c == back) {
                closeConn();
                onExit.run();
                return;
            }
            String item = menu.getString(menu.getSelectedIndex());
            if (item.startsWith("Картинки")) {
                autoImages = !autoImages;
                saveOpt();
                show();
            } else if (item.startsWith("Antigravity")) {
                agyShowChats();
            } else if (item.startsWith("Чаты")) {
                tgShowChats();
            } else if (item.startsWith("Самопроверка")) {
                SelfTest t = new SelfTest("NokiaChat", appVersion, display, menu);
                SelfTests.addCrypto(t);
                SpeedTests.add(t, true);
                t.addRms();
                t.addCardFile();
                SelfTests.addGateway(t, this, true);
                t.start();
            } else if (item.startsWith("Звук")) {
                String[] t = javax.microedition.media.Manager.getSupportedContentTypes(null);
                StringBuffer sb = new StringBuffer("Голосовые придут как: " + audioFmt() + "\n\nТелефон играет:\n");
                for (int k = 0; t != null && k < t.length; k++) {
                    sb.append(t[k]).append('\n');
                }
                if (media() != null) {
                    sb.append('\n').append(media().info());
                }
                message("Звук телефона", sb.toString());
            } else if (item.startsWith("Проверить")) {
                connect("PING", null, new Job() {
                    public String run(GwClient cl, String st) throws Exception {
                        long t = System.currentTimeMillis();
                        String r = utf8(cl.callZ("PING"));
                        return r + "\n(ответ " + (System.currentTimeMillis() - t) + " мс)";
                    }
                });
            } else if (item.startsWith("Открыть")) {
                ask(3, "Адрес страницы", lastUrl, TextField.URL);
            } else if (item.startsWith("Регистрация")) {
                ask(2, "Код с Pi (8 цифр)", "", TextField.NUMERIC);
            } else if (item.startsWith("Создать ключ") || item.startsWith("Ключ телефона")) {
                if (seed == null) {
                    entropy = new EntropyCanvas();
                    entropy.addCommand(done);
                    entropy.addCommand(back);
                    entropy.setCommandListener(this);
                    display.setCurrent(entropy);
                } else {
                    byte[] pub = X25519.publicKey(staticPriv());
                    message("Ключ телефона", "Открытый ключ телефона (его знает шлюз):\n"
                            + Hex.hex(pub, 0, 16) + "\n" + Hex.hex(pub, 16, 16)
                            + "\n\nЗакрытый ключ хранится только в памяти телефона (RMS).");
                }
            } else {
                ask(1, "Адрес шлюза (можно несколько через запятую)", addr, TextField.ANY);
            }
        } else if (d == entropy) {
            entropy.stop();
            if (c == done && entropy.result != null) {
                seed = entropy.result;
                counter = 0;
                save();
                entropy = null;
                byte[] pub = X25519.publicKey(staticPriv());
                message("Ключ создан", "Ключ телефона создан.\nОткрытый ключ: " + Hex.hex(pub, 0, 8)
                        + "...\n\nТеперь «Регистрация по коду».");
            } else {
                entropy = null;
                show();
            }
        } else if (d == agyList) {
            if (c == back) {
                show();
            } else {
                int i = agyList.getSelectedIndex();
                if (i >= 0 && i < agyIds.length) {
                    if (agyIds[i].equals("+")) {
                        ask(9, "Название нового диалога", "", TextField.ANY);
                    } else if (agyIds[i].equals("I")) {
                        agyPickImport();
                    } else if (agyIds[i].equals("?")) {
                        connect("Antigravity", null, new Job() {
                            public String run(GwClient cl, String st) throws Exception {
                                return utf8(cl.callZ("AGY STATUS"));
                            }
                        });
                    } else {
                        agyOpen(agyIds[i], agyTitles[i]);
                    }
                }
            }
        } else if (d == agyCodeList) {
            if (c == back) {
                display.setCurrent(reader);
            } else {
                int i = agyCodeList.getSelectedIndex();
                if (i >= 0 && i < agyCodeIds.length) {
                    agyDownload("code:" + agyCodeIds[i], "Downloads", agyCodeNames[i], null);
                }
            }
        } else if (d == tgList) {
            if (c == back) {
                show();
            } else {
                int i = tgList.getSelectedIndex();
                if (i >= 0 && i < tgIds.length && tgIds[i].equals("!")) {
                    tgShowStrangers();
                } else if (i >= 0 && i < tgIds.length) {
                    tgOpen(tgIds[i], tgTitles[i]);
                }
            }
        } else if (d == tgStrangerList) {
            if (c == back) {
                tgShowChats();
            } else {
                int i = tgStrangerList.getSelectedIndex();
                if (i >= 0 && i < tgStrangerIds.length) {
                    tgAskDecide(tgStrangerIds[i], tgStrangerNames[i], true);
                }
            }
        } else if (d == tgFileList) {
            if (c == back) {
                display.setCurrent(reader);
            } else {
                int i = tgFileList.getSelectedIndex();
                if (i >= 0 && i < tgFileIds.length) {
                    tgOpenFileActions(i);
                }
            }
        } else if (d == tgFileAct) {
            if (c == back) {
                display.setCurrent(tgFileList != null ? (Displayable) tgFileList : reader);
            } else {
                int i = tgFileAct.getSelectedIndex();
                if (i >= 0 && i < tgFileActCodes.length) {
                    String code = tgFileActCodes[i];
                    final String mid = tgFileIds[tgFileSel];
                    final String fname = tgFileNames[tgFileSel];
                    final String lbl = tgFileLabels[tgFileSel];
                    if (code.equals("view_img")) {
                        String ref = "m" + mid;
                        String key = "tg:" + tgChat;
                        if (!key.equals(imgPickKey)) {
                            imgPickKey = key;
                            imgPicked.removeAllElements();
                        }
                        if (!imgPicked.contains(ref)) {
                            imgPicked.addElement(ref);
                        }
                        display.setCurrent(reader);
                        reader.imagesChanged();
                    } else if (code.equals("play_vid")) {
                        tgVideo(mid, lbl);
                    } else if (code.equals("play_aud")) {
                        tgPlay(mid, lbl);
                    } else if (code.startsWith("save:")) {
                        final String mode = code.substring(5);
                        tgDownloadFile(mid, mode, fname);
                    } else {
                        display.setCurrent(tgFileList);
                    }
                }
            }
        } else if (d == tgSendModeList) {
            if (c == back) {
                display.setCurrent(reader);
            } else {
                int i = tgSendModeList.getSelectedIndex();
                if (i >= 0 && i < tgSendModes.length && !tgSendModes[i].equals("cancel")) {
                    tgUploadFile(pickUrl, pickName, pickSize, tgSendModes[i]);
                } else {
                    display.setCurrent(reader);
                }
            }
        } else if (d == tgVoiceList) {
            if (c == back) {
                display.setCurrent(reader);
            } else {
                final int i = tgVoiceList.getSelectedIndex();
                if (i >= 0 && i < tgVoiceIds.length) {
                    final boolean video = tgVoiceKinds[i].equals("vnote") || tgVoiceKinds[i].equals("video");
                    int kb = estimateKb(tgVoiceKinds[i], tgVoiceSecs[i]);
                    Runnable go = new Runnable() {
                        public void run() {
                            if (video) {
                                tgVideo(tgVoiceIds[i], tgVoiceNames[i]);
                            } else {
                                tgPlay(tgVoiceIds[i], tgVoiceNames[i]);
                            }
                        }
                    };
                    if (video || kb > 60) {
                        confirm("Загрузить ~" + kb + " КБ?", (video ? "Смотреть" : "Слушать") + " (~" + kb + " КБ)", go);
                    } else {
                        go.run();
                    }
                }
            }
        } else if (d == tgPlayer) {
            stopPlayer();
            if (tgVoiceList != null) {
                display.setCurrent(tgVoiceList);
            } else {
                display.setCurrent(reader);
            }
        } else if (d == imgPick) {
            int i = imgPick.getSelectedIndex();
            if (c != back && i >= 0 && i < imgPickRefs.length) {
                if (!imgPicked.contains(imgPickRefs[i])) {
                    imgPicked.addElement(imgPickRefs[i]);
                }
                display.setCurrent(reader);
                reader.imagesChanged();
            } else {
                display.setCurrent(reader);
            }
        } else if (d == tgConfirm) {
            Runnable yes = tgConfirmYes;
            tgConfirmYes = null;
            if (c != back && tgConfirm.getSelectedIndex() == 0 && yes != null) {
                yes.run();
            } else if (tgVoiceList != null && recData == null) {
                display.setCurrent(tgVoiceList);
            } else {
                recData = null;
                display.setCurrent(reader);
            }
        } else if (d == tgDecide) {
            String item = c == back ? "" : tgDecide.getString(tgDecide.getSelectedIndex());
            if (item.startsWith("Разрешить")) {
                tgCommand("TG ALLOW " + tgDecideId, "«" + tgDecideName + "» разрешён: теперь в списке чатов, "
                        + "можно читать и отвечать.");
            } else if (item.startsWith("Не пускать")) {
                tgCommand("TG BLOCK " + tgDecideId, "«" + tgDecideName + "» больше не появится: "
                        + "его сообщения шлюз выбрасывает.");
            } else {
                tgShowChats();
            }
        } else if (d == pageMenu) {
            pageMenuAction(pageMenu.getString(pageMenu.getSelectedIndex()));
        } else if (d == pageForm && c != back) {
            if (c == next) {
                loadPage("PAGE " + (curPage + 1) + " " + curUrl);
            } else if (c == prev) {
                loadPage("PAGE " + (curPage - 1) + " " + curUrl);
            } else if (c == link) {
                ask(4, "Номер ссылки [n]", "", TextField.NUMERIC);
            }
        } else if (d == input) {
            if (c == ok) {
                String v = input.getString().trim();
                if (inputMode == 1 && v.length() > 0) {
                    addr = v;
                    if (seed != null) {
                        save();
                    }
                    show();
                } else if (inputMode == 2) {
                    final String code = v;
                    connect("Регистрация", "ENROLL " + code, new Job() {
                        public String run(GwClient cl, String st) throws Exception {
                            return "ENROLLED".equals(st) ? "Телефон зарегистрирован. Теперь работают PING и страницы."
                                    : "Шлюз уже знает этот телефон (" + st + ").";
                        }
                    });
                } else if (inputMode == 3 && v.length() > 0) {
                    lastUrl = v;
                    loadPage("PAGE 1 " + v);
                } else if (inputMode == 4 && v.length() > 0 && curUrl != null) {
                    loadPage("LINK " + v + " " + curUrl);
                } else if (inputMode == 5 && v.length() > 0) {
                    formNo = v;
                    ask(6, "Что искать (форма " + v + ")", "", TextField.ANY);
                } else if (inputMode == 7 && v.length() > 0 && tgChat != null) {
                    tgSend(v);
                } else if (inputMode == 8 && v.length() > 0 && agyChat != null) {
                    agySend(v);
                } else if (inputMode == 9) {
                    agyCreate(v);
                } else if (inputMode == 6 && v.length() > 0 && curUrl != null) {
                    loadPage("FORM " + formNo + " " + curUrl + " " + v);
                } else {
                    show();
                }
            } else {
                show();
            }
        } else {
            show();                                   // «Назад» с экрана результата
        }
    }

    private void ask(int mode, String title, String value, int constraints) {
        inputMode = mode;
        input = new TextBox(title, value, (mode == 7 || mode == 8) ? 1000 : 200, constraints);
        input.addCommand(ok);
        input.addCommand(back);
        input.setCommandListener(this);
        display.setCurrent(input);
    }
}
