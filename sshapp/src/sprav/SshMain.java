package sprav;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Vector;

import javax.microedition.io.Connector;
import javax.microedition.io.SocketConnection;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.ChoiceGroup;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.midlet.MIDlet;
import javax.microedition.rms.RecordStore;

/**
 * NokiaSSH: терминал SSH с телефона. Соединение идёт трубой через шлюз на Pi (или напрямую),
 * шифрование SSH - от телефона до самого сервера. Ключ ed25519 выводится из ключа телефона.
 */
public final class SshMain extends MIDlet implements CommandListener, TermCanvas.Host, Ssh.Ui, Ssh.Listener {

    static final String KEY_LABEL = "nokia-ssh-ed25519";

    private Display display;
    private GwUi gw;
    private List menu;
    private TermCanvas canvas;
    private Term term;

    // профили: {имя, адрес, порт, пользователь, вход key|pass, путь gw|direct, отпечаток ключа сервера}
    private final Vector profiles = new Vector();
    private int cur = -1;
    private int optFont = 1;
    private int optOrient;
    private boolean optDark = true;
    private boolean optWide;
    private int optZoom = 1;
    private boolean starPending;             // * нажата: коротко - особые клавиши, долго - рука
    private int counter;
    private final Vector history = new Vector();

    private final Command back = new Command("Назад", Command.BACK, 1);
    private final Command ok = new Command("OK", Command.OK, 1);
    private final Command save = new Command("Сохранить", Command.OK, 1);
    private final Command send = new Command("Отправить", Command.OK, 1);
    private final Command sendNoEnter = new Command("Без Enter", Command.SCREEN, 2);
    private final Command hist = new Command("История", Command.SCREEN, 3);
    private final Command trust = new Command("Доверять", Command.OK, 1);
    private final Command cancel = new Command("Отмена", Command.BACK, 1);
    private final Command toPi = new Command("Отправить на Pi", Command.OK, 1);

    private List profMenu;
    private Form edit;
    private TextField fName;
    private TextField fHost;
    private TextField fPort;
    private TextField fUser;
    private ChoiceGroup fAuth;
    private ChoiceGroup fVia;
    private ChoiceGroup fForget;
    private Form keyForm;
    private TextBox input;
    private List histList;
    private List keys;
    private List sess;
    private TextBox ctrlBox;

    // сеанс
    private volatile Ssh ssh;
    private GwPipe pipe;
    private SocketConnection direct;
    private volatile boolean live;           // сеанс идёт (или подключается)
    private volatile boolean ended;          // закончился - любая клавиша в меню
    private final Vector outq = new Vector();
    private static java.util.Timer timer;    // один на приложение (каждый Timer - поток)

    // ---------- жизнь приложения ----------

    protected void startApp() {
        if (display == null) {
            display = Display.getDisplay(this);
            Store.load();
            Light.load();
            Light.apply();
            GwUi.appVersion = getAppProperty("MIDlet-Version");
            gw = new GwUi(display, new Runnable() {
                public void run() {
                    showMenu();
                }
            });
            gw.sshApp = true;
            load();
            canvas = new TermCanvas(this, optFont, optOrient, optDark);
            canvas.setWide(optWide);
            canvas.setZoom(optZoom);
        }
        if (live && !ended) {
            display.setCurrent(canvas);
        } else {
            showMenu();
        }
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
        disconnect();
        Light.restore();
    }

    // ---------- меню ----------

    private void showMenu() {
        menu = new List("SSH", List.IMPLICIT);
        for (int i = 0; i < profiles.size(); i++) {
            String[] p = (String[]) profiles.elementAt(i);
            menu.append(p[0] + " (" + p[3] + "@" + p[1] + ")", null);
        }
        menu.append("+ Новое подключение", null);
        menu.append("Ключ телефона для SSH", null);
        menu.append("Шлюз (настройка)", null);
        menu.append("Самопроверка", null);
        menu.append("Выход", null);
        menu.setCommandListener(this);
        display.setCurrent(menu);
    }

    public void commandAction(Command c, Displayable d) {
        if (d == menu) {
            int i = menu.getSelectedIndex();
            int n = profiles.size();
            if (i < n) {
                cur = i;
                profMenu = new List(((String[]) profiles.elementAt(i))[0], List.IMPLICIT);
                profMenu.append("Подключиться", null);
                profMenu.append("Изменить", null);
                profMenu.append("Удалить", null);
                profMenu.addCommand(back);
                profMenu.setCommandListener(this);
                display.setCurrent(profMenu);
            } else if (i == n) {
                cur = -1;
                editProfile(new String[] {"Pi", "127.0.0.1", "22", "", "key", "gw", ""});
            } else if (i == n + 1) {
                showKey();
            } else if (i == n + 2) {
                gw.show();
            } else if (i == n + 3) {
                selfTest();
            } else {
                Light.restore();
                notifyDestroyed();
            }
        } else if (d == profMenu) {
            if (c == back) {
                showMenu();
                return;
            }
            int i = profMenu.getSelectedIndex();
            String[] p = (String[]) profiles.elementAt(cur);
            if (i == 0) {
                connect(p);
            } else if (i == 1) {
                editProfile(p);
            } else {
                profiles.removeElementAt(cur);
                saveProfiles();
                showMenu();
            }
        } else if (d == edit) {
            if (c == save) {
                saveEdit();
            }
            showMenu();
        } else if (d == keyForm) {
            if (c == toPi) {
                sendKeyToPi();
            } else {
                showMenu();
            }
        } else if (d == input) {
            if (c == hist) {
                histList = new List("История команд", List.IMPLICIT);
                for (int i = history.size() - 1; i >= 0; i--) {
                    histList.append((String) history.elementAt(i), null);
                }
                histList.addCommand(back);
                histList.setCommandListener(this);
                display.setCurrent(histList);
                return;
            }
            String s = input.getString();
            if (c == send || c == sendNoEnter) {
                if (s.length() > 0) {
                    remember(s);
                }
                out(c == send ? s + "\r" : s);
                input.setString("");
            }
            display.setCurrent(canvas);
        } else if (d == histList) {
            int i = histList.getSelectedIndex();
            if (c != back && i >= 0) {
                input.setString(histList.getString(i));
            }
            display.setCurrent(input);
        } else if (d == keys) {
            int i = keys.getSelectedIndex();
            if (c != back && i >= 0) {
                specialKey(i);
            } else {
                display.setCurrent(canvas);
            }
        } else if (d == ctrlBox) {
            String s = ctrlBox.getString().toLowerCase();
            if (c == ok && s.length() > 0 && s.charAt(0) >= 'a' && s.charAt(0) <= 'z') {
                out(String.valueOf((char) (s.charAt(0) - 'a' + 1)));
            }
            display.setCurrent(canvas);
        } else if (d == sess) {
            sessionMenu(c == back ? -1 : sess.getSelectedIndex());
        } else if (d == askBox || d == askForm) {
            synchronized (askLock) {
                answer = c == ok || c == trust ? 1 : 2;
                askLock.notifyAll();
            }
        }
    }

    // ---------- профили ----------

    private void editProfile(String[] p) {
        edit = new Form(cur < 0 ? "Новое подключение" : "Подключение");
        fName = new TextField("Название", p[0], 30, TextField.ANY);
        fHost = new TextField("Адрес сервера (для шлюза: как его видит Pi)", p[1], 100, TextField.ANY);
        fPort = new TextField("Порт", p[2], 5, TextField.NUMERIC);
        fUser = new TextField("Пользователь", p[3], 40, TextField.ANY);
        fAuth = new ChoiceGroup("Вход", ChoiceGroup.EXCLUSIVE, new String[] {"ключом телефона", "паролем"}, null);
        fAuth.setSelectedIndex(p[4].equals("pass") ? 1 : 0, true);
        fVia = new ChoiceGroup("Путь", ChoiceGroup.EXCLUSIVE, new String[] {"через шлюз Pi", "напрямую"}, null);
        fVia.setSelectedIndex(p[5].equals("direct") ? 1 : 0, true);
        edit.append(fName);
        edit.append(fHost);
        edit.append(fPort);
        edit.append(fUser);
        edit.append(fAuth);
        edit.append(fVia);
        fForget = null;
        if (p[6].length() > 0) {
            edit.append(new StringItem("Ключ сервера", p[6]));
            fForget = new ChoiceGroup(null, ChoiceGroup.MULTIPLE, new String[] {"забыть ключ сервера"}, null);
            edit.append(fForget);
        }
        edit.addCommand(save);
        edit.addCommand(back);
        edit.setCommandListener(this);
        display.setCurrent(edit);
    }

    private void saveEdit() {
        String fp = cur >= 0 ? ((String[]) profiles.elementAt(cur))[6] : "";
        if (fForget != null && fForget.isSelected(0)) {
            fp = "";
        }
        String[] p = {fName.getString().trim(), fHost.getString().trim(), fPort.getString().trim(),
                      fUser.getString().trim(), fAuth.getSelectedIndex() == 1 ? "pass" : "key",
                      fVia.getSelectedIndex() == 1 ? "direct" : "gw", fp};
        if (p[0].length() == 0) {
            p[0] = p[1];
        }
        if (p[2].length() == 0) {
            p[2] = "22";
        }
        if (cur >= 0) {
            String[] old = (String[]) profiles.elementAt(cur);
            if (!old[1].equals(p[1]) || !old[2].equals(p[2])) {
                p[6] = "";                  // другой сервер - другой ключ
            }
            profiles.setElementAt(p, cur);
        } else {
            profiles.addElement(p);
        }
        saveProfiles();
    }

    // ---------- ключ телефона ----------

    private void showKey() {
        keyForm = new Form("Ключ SSH телефона");
        byte[] k = gw.derivedKey(KEY_LABEL);
        if (k == null) {
            keyForm.append("Сначала создай ключ телефона: «Шлюз (настройка)» - «Создать ключ телефона». "
                    + "Ключ SSH получается из него.");
        } else {
            String line = Ssh.publicKeyLine(k, "nokia3109");
            keyForm.append(new StringItem("Открытый ключ", line));
            keyForm.append(new StringItem("Отпечаток", Ssh.fingerprint(blob(k))));
            keyForm.append("\n«Отправить на Pi» - шлюз сохранит ключ в файл ~/.nokia_gw/phone_ssh.pub. "
                    + "Чтобы он пускал телефон, на Pi один раз выполни:\n"
                    + "cat ~/.nokia_gw/phone_ssh.pub >> ~/.ssh/authorized_keys");
            keyForm.addCommand(toPi);
        }
        keyForm.addCommand(back);
        keyForm.setCommandListener(this);
        display.setCurrent(keyForm);
    }

    private static byte[] blob(byte[] seed) {
        return new Ssh.W().str("ssh-ed25519").str(Ed25519.publicKey(seed)).get();
    }

    private void sendKeyToPi() {
        final String line = Ssh.publicKeyLine(gw.derivedKey(KEY_LABEL), "nokia3109");
        new Thread() {
            public void run() {
                String r;
                try {
                    r = gw.selfTestCall("SSHKEY " + line);
                } catch (Exception e) {
                    r = "Не отправилось: " + e.getMessage();
                }
                Form f = new Form("Ключ на Pi");
                f.append(r.startsWith("OK ") ? r.substring(3) : r);
                f.addCommand(back);
                f.setCommandListener(SshMain.this);
                keyForm = f;
                display.setCurrent(f);
            }
        }.start();
    }

    // ---------- сеанс ----------

    private void connect(final String[] p) {
        if (gw.derivedKey("x") == null) {
            Form f = new Form("SSH");
            f.append("Нет ключа телефона. «Шлюз (настройка)» - «Создать ключ телефона»: из него получаются "
                    + "и ключ SSH, и случайные числа для шифрования.");
            f.addCommand(back);
            f.setCommandListener(this);
            keyForm = f;
            display.setCurrent(f);
            return;
        }
        disconnect();
        term = new Term(canvas.cols(), canvas.rows(), new Term.Reply() {
            public void send(String s) {
                out(s);
            }
        });
        canvas.setTerm(term);
        canvas.status = "Подключаюсь...";
        live = true;
        ended = false;
        done = false;
        outq.removeAllElements();
        display.setCurrent(canvas);
        final boolean viaGw = !p[5].equals("direct");
        local("SSH " + p[3] + "@" + p[1] + ":" + p[2] + (viaGw ? " через шлюз" : " напрямую"));
        new Thread() {
            public void run() {
                String why = null;
                try {
                    int port = Integer.parseInt(p[2]);
                    InputStream in;
                    OutputStream o;
                    if (viaGw) {
                        status("Шлюз...");
                        pipe = gw.openPipe(p[1], port);
                        in = pipe.in;
                        o = pipe.out;
                    } else {
                        status("Соединение...");
                        direct = (SocketConnection) Connector.open("socket://" + p[1] + ":" + port);
                        in = direct.openInputStream();
                        o = direct.openOutputStream();
                    }
                    status("Обмен ключами (несколько секунд)...");
                    Ssh s = new Ssh(in, o, SshMain.this, randomSeed());
                    s.knownFp = p[6].length() > 0 ? p[6] : null;
                    ssh = s;
                    s.connect();
                    if (!s.hostFp.equals(p[6])) {
                        p[6] = s.hostFp;
                        saveProfiles();
                    }
                    local(s.serverVersion + "\nключ " + s.hostFp + "\nобмен ключами " + s.kexMs + " мс"
                            + (s.strict ? ", строгий" : ""));
                    status("Вход...");
                    byte[] key = p[4].equals("key") ? gw.derivedKey(KEY_LABEL) : null;
                    if (!s.auth(p[3], key)) {
                        why = "вход отменён";
                    } else {
                        status(null);
                        s.shell("xterm", canvas.cols(), canvas.rows(), null);
                        startSender();
                        s.pump(SshMain.this);       // до конца сеанса
                        return;
                    }
                } catch (Throwable e) {
                    why = e.getMessage() != null ? e.getMessage() : e.toString();
                }
                closed(why);
            }
        }.start();
    }

    /** Семя для случайных чисел SSH: секрет телефона, счётчик сеансов, время, время нажатий. */
    private byte[] randomSeed() {
        counter++;
        saveOpts();
        Ssh.W w = new Ssh.W();
        byte[] k = gw.derivedKey("nokia-ssh-random");
        w.bytes(k, 0, k.length).u32(counter).u32((int) System.currentTimeMillis()).u32(keyNoise)
                .u32((int) Runtime.getRuntime().freeMemory());
        return Sha256.hash(w.b, 0, w.n);
    }

    private int keyNoise;
    private boolean done;                    // сеанс уже закрыт и сообщение выведено

    // Ssh.Listener
    public void data(byte[] b, int off, int len) {
        lastIo = System.currentTimeMillis();
        synchronized (term) {
            term.write(b, off, len);
            canvas.follow();
        }
        canvas.repaintDirty();          // только изменившиеся строки - дешевле для экрана и батареи
    }

    public void closed(String why) {
        synchronized (this) {
            if (done) {
                return;                     // уже закрыли (вручную) - второй раз не писать
            }
            done = true;
        }
        live = false;
        ended = true;
        cleanup();
        local("\n[" + (why != null ? why : "соединение закрыто") + "]");
        status("Отключено. Любая клавиша - меню");
    }

    private void cleanup() {
        Ssh s = ssh;
        ssh = null;
        if (s != null) {
            s.close();
        }
        if (pipe != null) {
            pipe.close();
            pipe = null;
        }
        if (direct != null) {
            try {
                direct.close();
            } catch (Throwable e) {
                // ничего
            }
            direct = null;
        }
        synchronized (outq) {
            outq.notifyAll();
        }
    }

    private void disconnect() {
        if (live) {
            live = false;
            cleanup();
        }
    }

    /** Строка от телефона (не от сервера) - тусклым цветом. */
    private void local(String s) {
        if (term == null) {
            return;
        }
        StringBuffer sb = new StringBuffer("\033[2m");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') {
                sb.append("\r\n");
            } else {
                sb.append(c);
            }
        }
        sb.append("\033[0m\r\n");
        synchronized (term) {
            term.write(sb.toString());
            canvas.follow();
        }
        canvas.repaint();
    }

    private void status(String s) {
        canvas.status = s;
        canvas.redrawAll();
    }

    // ---------- отправка: отдельный поток, интерфейс не ждёт сеть ----------

    private void out(String s) {
        synchronized (outq) {
            outq.addElement(s);
            outq.notifyAll();
        }
    }

    private static final Object KEEPALIVE = new Object();

    private void startSender() {
        new Thread() {
            public void run() {
                while (true) {
                    Object o;
                    synchronized (outq) {
                        while (outq.isEmpty() && ssh != null) {
                            try {
                                outq.wait();
                            } catch (InterruptedException e) {
                                return;
                            }
                        }
                        if (ssh == null) {
                            return;
                        }
                        o = outq.elementAt(0);
                        outq.removeElementAt(0);
                    }
                    Ssh s = ssh;
                    try {
                        if (s == null) {
                            return;
                        }
                        if (o == KEEPALIVE) {
                            s.keepAlive();
                        } else if (o instanceof int[]) {
                            int[] sz = (int[]) o;
                            s.resize(sz[0], sz[1]);
                        } else {
                            s.write((String) o);
                            lastIo = System.currentTimeMillis();
                        }
                    } catch (Exception e) {
                        return;                     // pump() узнает о разрыве и закроет сеанс
                    }
                }
            }
        }.start();
        // Проверка связи: пустой пакет, только если по соединению долго ничего не шло
        // (оператор рвёт «молчащие» соединения). Чем реже, тем дольше спит радио - батарея.
        // Поток живёт только пока идёт сеанс.
        lastIo = System.currentTimeMillis();
        new Thread() {
            public void run() {
                while (ssh != null) {
                    synchronized (kaLock) {
                        try {
                            kaLock.wait(15000);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                    int sec = KA[optKa];
                    if (ssh != null && sec > 0 && System.currentTimeMillis() - lastIo >= sec * 1000L) {
                        lastIo = System.currentTimeMillis();
                        synchronized (outq) {
                            outq.addElement(KEEPALIVE);
                            outq.notifyAll();
                        }
                    }
                }
            }
        }.start();
    }

    /** Проверка связи: секунды тишины до пустого пакета; 0 - не слать. */
    static final int[] KA = {45, 120, 300, 0};
    private int optKa;
    private volatile long lastIo;
    private final Object kaLock = new Object();

    private String kaName() {
        return KA[optKa] == 0 ? "выкл" : KA[optKa] < 60 ? KA[optKa] + " с" : KA[optKa] / 60 + " мин";
    }

    // ---------- клавиши терминала ----------

    public void termKey(int k, int ga, boolean repeat) {
        Light.touch();
        keyNoise = keyNoise * 31 + (int) System.currentTimeMillis();
        if (ended) {
            if (!repeat) {
                ended = false;
                showMenu();
            }
            return;
        }
        if (canvas.handKey(k, ga, repeat)) {
            return;
        }
        if (k == Canvas.KEY_STAR) {
            // коротко - особые клавиши (по отпусканию), держать - «рука» и масштаб
            if (!repeat) {
                starPending = true;
            } else if (starPending) {
                starPending = false;
                canvas.startHand(0);
            }
            return;
        }
        if (repeat && (k == -6 || k == -7 || k == Canvas.KEY_POUND)) {
            return;                             // меню и ввод - не открывать по дважды
        }
        if (k == -6) {
            showSession();
        } else if (k == -7 || k == Canvas.KEY_POUND) {
            showInput();
        } else if (k == -8) {
            out("\177");
        } else if (k >= Canvas.KEY_NUM0 && k <= Canvas.KEY_NUM9) {
            out(String.valueOf((char) k));
        } else if (term != null) {
            if (ga == Canvas.UP) {
                out(term.key(Term.K_UP));
            } else if (ga == Canvas.DOWN) {
                out(term.key(Term.K_DOWN));
            } else if (ga == Canvas.LEFT) {
                out(term.key(Term.K_LEFT));
            } else if (ga == Canvas.RIGHT) {
                out(term.key(Term.K_RIGHT));
            } else if (ga == Canvas.FIRE) {
                out("\r");
            }
        }
    }

    public void termKeyUp(int k) {
        if (k == Canvas.KEY_STAR && starPending) {
            starPending = false;
            showKeys();
        }
    }

    public void termSized(int cols, int rows) {
        Term t = term;
        if (t != null) {
            synchronized (t) {
                t.resize(cols, rows);
            }
            if (ssh != null) {
                synchronized (outq) {
                    outq.addElement(new int[] {cols, rows});
                    outq.notifyAll();
                }
            }
        }
    }

    private void showInput() {
        if (input == null) {
            input = new TextBox("Строка для сервера", "", 1000, TextField.ANY);
            input.addCommand(send);
            input.addCommand(sendNoEnter);
            input.addCommand(hist);
            input.addCommand(back);
            input.setCommandListener(this);
        }
        display.setCurrent(input);
    }

    private void remember(String s) {
        history.removeElement(s);
        history.addElement(s);
        while (history.size() > 30) {
            history.removeElementAt(0);
        }
        saveOpts();
    }

    private static final String[] KEY_NAMES = {"Ctrl+C (прервать)", "Tab (дополнить)", "Esc", "Ctrl+D (конец ввода)",
        "Ctrl+Z (в фон)", "Ctrl+L (очистить)", "Ctrl+R (поиск в истории)", "Ctrl+A (в начало)", "Ctrl+E (в конец)",
        "Ctrl+U (стереть строку)", "Ctrl+W (стереть слово)", "Backspace", "Delete", "Home", "End", "PgUp", "PgDn",
        "Insert", "Пробел", "Ctrl+буква...", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10"};
    private static final String KEY_CODES = "\003\t\033\004\032\014\022\001\005\025\027\177";

    private void showKeys() {
        if (keys == null) {
            keys = new List("Особые клавиши", List.IMPLICIT, KEY_NAMES, null);
            keys.addCommand(back);
            keys.setCommandListener(this);
        }
        display.setCurrent(keys);
    }

    private void specialKey(int i) {
        if (i < KEY_CODES.length()) {
            out(String.valueOf(KEY_CODES.charAt(i)));
        } else if (i == 12) {
            out(term.key(Term.K_DEL));
        } else if (i == 13) {
            out(term.key(Term.K_HOME));
        } else if (i == 14) {
            out(term.key(Term.K_END));
        } else if (i == 15) {
            out(term.key(Term.K_PGUP));
        } else if (i == 16) {
            out(term.key(Term.K_PGDN));
        } else if (i == 17) {
            out(term.key(Term.K_INS));
        } else if (i == 18) {
            out(" ");
        } else if (i == 19) {
            ctrlBox = new TextBox("Ctrl + какая буква", "", 1, TextField.ANY);
            ctrlBox.addCommand(ok);
            ctrlBox.addCommand(back);
            ctrlBox.setCommandListener(this);
            display.setCurrent(ctrlBox);
            return;
        } else {
            out(term.key(Term.K_F1 + i - 20));
        }
        display.setCurrent(canvas);
    }

    private void showSession() {
        sess = new List("Терминал", List.IMPLICIT);
        sess.append("Ввести строку (#)", null);
        sess.append("Особые клавиши (*)", null);
        sess.append("Прокрутка назад (история)", null);
        sess.append("Рука и масштаб (держи *)", null);
        sess.append("Масштаб: " + TermCanvas.ZOOMS[canvas.zoom] + "%", null);
        sess.append("Терминал: " + (canvas.wide ? "80x24 (шире экрана)" : "по экрану"), null);
        sess.append("Шрифт: " + TermCanvas.FONT_NAMES[canvas.fontIdx], null);
        sess.append("Поворот: " + new String[] {"книжный", "влево", "вправо"}[canvas.orient], null);
        sess.append("Тема: " + (canvas.dark ? "тёмная" : "светлая"), null);
        sess.append(Light.name() + " (экономия)", null);
        sess.append("Проверка связи: " + kaName(), null);
        sess.append(live ? "Отключиться" : "В меню", null);
        sess.addCommand(back);
        sess.setCommandListener(this);
        display.setCurrent(sess);
    }

    private void sessionMenu(int i) {
        if (i == 0) {
            showInput();
            return;
        }
        if (i == 1) {
            showKeys();
            return;
        }
        if (i == 2 && term != null) {
            canvas.startHand(Math.min(term.histLen, canvas.viewRows() / 2));
        } else if (i == 3) {
            canvas.startHand(0);
        } else if (i == 4) {
            optZoom = (canvas.zoom + 1) % TermCanvas.ZOOMS.length;
            canvas.setZoom(optZoom);
            saveOpts();
        } else if (i == 5) {
            optWide = !canvas.wide;
            canvas.setWide(optWide);
            saveOpts();
        } else if (i == 6) {
            optFont = (canvas.fontIdx + 1) % TermCanvas.FONTS.length;
            canvas.setFont(optFont);
            saveOpts();
        } else if (i == 7) {
            optOrient = (canvas.orient + 1) % 3;
            canvas.setOrient(optOrient);
            saveOpts();
        } else if (i == 8) {
            optDark = !canvas.dark;
            canvas.setDark(optDark);
            saveOpts();
        } else if (i == 9) {
            Light.next();
            canvas.redrawAll();
            showSession();
            return;
        } else if (i == 10) {
            optKa = (optKa + 1) % KA.length;
            saveOpts();
            showSession();
            return;
        } else if (i == 11) {
            if (live) {
                disconnect();
                closed("отключился");
            }
            showMenu();
            return;
        }
        canvas.redrawAll();
        display.setCurrent(canvas);
    }

    // ---------- вопросы человеку (Ssh.Ui): из потока сети, ждём ответа ----------

    private final Object askLock = new Object();
    private int answer;
    private TextBox askBox;
    private Form askForm;

    private int waitAnswer(Displayable d) {
        synchronized (askLock) {
            answer = 0;
        }
        display.setCurrent(d);
        synchronized (askLock) {
            while (answer == 0) {
                try {
                    askLock.wait();
                } catch (InterruptedException e) {
                    answer = 2;
                }
            }
        }
        display.setCurrent(canvas);
        return answer;
    }

    public boolean hostKey(String fp, String known) {
        askForm = new Form(known == null ? "Новый сервер" : "КЛЮЧ ИЗМЕНИЛСЯ");
        if (known == null) {
            askForm.append("Первое подключение. Ключ сервера:\n" + fp
                    + "\n\nСверь с выводом на сервере:\nssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub\n\nДоверять?");
        } else {
            askForm.append("Ключ сервера не тот, что раньше!\nБыло: " + known + "\nСейчас: " + fp
                    + "\n\nЕсли сервер не переустанавливали - это может быть подмена. Доверять новому ключу?");
        }
        askForm.addCommand(trust);
        askForm.addCommand(cancel);
        askForm.setCommandListener(this);
        return waitAnswer(askForm) == 1;
    }

    public String ask(String prompt, boolean echo) {
        askBox = new TextBox(prompt, "", 200, echo ? TextField.ANY : TextField.PASSWORD);
        askBox.addCommand(ok);
        askBox.addCommand(cancel);
        askBox.setCommandListener(this);
        String r = waitAnswer(askBox) == 1 ? askBox.getString() : null;
        askBox = null;
        return r;
    }

    public void info(String s) {
        local(s);
    }

    // ---------- самопроверка ----------

    private void selfTest() {
        SelfTest t = new SelfTest("NokiaSSH", getAppProperty("MIDlet-Version"), display, menu);
        SshSelfTests.add(t);
        SelfTests.addCrypto(t);
        SpeedTests.add(t, true);
        t.addRms();
        t.addCardFile();
        SshSelfTests.addGateway(t, gw);
        t.start();
    }

    // ---------- память ----------

    private void load() {
        try {
            RecordStore rs = RecordStore.openRecordStore("sshprof", true);
            if (rs.getNumRecords() > 0) {
                String[] lines = split(new String(rs.getRecord(1), "UTF-8"), '\n');
                for (int i = 0; i < lines.length; i++) {
                    String[] p = split(lines[i], '\t');
                    if (p.length == 7) {
                        profiles.addElement(p);
                    }
                }
            }
            rs.closeRecordStore();
            rs = RecordStore.openRecordStore("sshopt", true);
            if (rs.getNumRecords() > 0) {
                String[] lines = split(new String(rs.getRecord(1), "UTF-8"), '\n');
                optFont = Integer.parseInt(lines[0]) % TermCanvas.FONTS.length;
                optOrient = Integer.parseInt(lines[1]) % 3;
                optDark = lines[2].charAt(0) == '1';
                optWide = lines[2].length() > 1 && lines[2].charAt(1) == '1';
                optZoom = lines[2].length() > 2 ? (lines[2].charAt(2) - '0') % TermCanvas.ZOOMS.length : 1;
                optKa = lines[2].length() > 3 ? (lines[2].charAt(3) - '0') % KA.length : 0;
                counter = Integer.parseInt(lines[3]);
                for (int i = 4; i < lines.length; i++) {
                    if (lines[i].length() > 0) {
                        history.addElement(lines[i]);
                    }
                }
            }
            rs.closeRecordStore();
        } catch (Exception e) {
            // первый запуск или память испорчена - начать с чистого
        }
    }

    private void saveProfiles() {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < profiles.size(); i++) {
            String[] p = (String[]) profiles.elementAt(i);
            for (int k = 0; k < p.length; k++) {
                if (k > 0) {
                    sb.append('\t');
                }
                sb.append(p[k].replace('\t', ' ').replace('\n', ' '));
            }
            sb.append('\n');
        }
        put("sshprof", sb.toString());
    }

    private void saveOpts() {
        StringBuffer sb = new StringBuffer();
        sb.append(optFont).append('\n').append(optOrient).append('\n').append(optDark ? "1" : "0")
          .append(optWide ? "1" : "0").append(optZoom).append(optKa).append('\n')
          .append(counter).append('\n');
        for (int i = 0; i < history.size(); i++) {
            sb.append(((String) history.elementAt(i)).replace('\n', ' ')).append('\n');
        }
        put("sshopt", sb.toString());
    }

    private static void put(String name, String s) {
        try {
            RecordStore rs = RecordStore.openRecordStore(name, true);
            byte[] b = s.getBytes("UTF-8");
            if (rs.getNumRecords() == 0) {
                rs.addRecord(b, 0, b.length);
            } else {
                rs.setRecord(1, b, 0, b.length);
            }
            rs.closeRecordStore();
        } catch (Exception e) {
            // память телефона полна - настройки не сохранятся
        }
    }

    static String[] split(String s, char sep) {
        Vector v = new Vector();
        int p = 0;
        while (p <= s.length()) {
            int e = s.indexOf(sep, p);
            if (e < 0) {
                e = s.length();
            }
            v.addElement(s.substring(p, e));
            p = e + 1;
        }
        if (v.size() > 0 && ((String) v.lastElement()).length() == 0 && sep == '\n') {
            v.removeElementAt(v.size() - 1);
        }
        String[] a = new String[v.size()];
        v.copyInto(a);
        return a;
    }
}
