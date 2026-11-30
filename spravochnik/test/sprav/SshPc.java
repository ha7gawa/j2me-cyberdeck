package sprav;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;

/**
 * Проверка SSH-клиента с ПК против настоящего OpenSSH.
 *   pub SEEDHEX                               - строка для authorized_keys
 *   test SEEDHEX EXPECTED_FP direct HOST PORT USER
 *   test SEEDHEX EXPECTED_FP gw GWHOST GWPORT GWPUB CLIENTPRIV ENROLL|- THOST TPORT USER
 */
public class SshPc {
    static int fails;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "OK   " : "FAIL ") + what);
        if (!ok) {
            fails++;
        }
    }

    static final class Ui implements Ssh.Ui {
        String expectFp;
        boolean asked;

        public boolean hostKey(String fp, String known) {
            asked = true;
            System.out.println("  ключ сервера " + fp + (known != null ? " (был " + known + ")" : ""));
            return fp.equals(expectFp);
        }

        public String ask(String prompt, boolean echo) {
            System.out.println("  спросили: " + prompt + " -> отмена");
            return null;
        }

        public void info(String s) {
            System.out.println("  info: " + s);
        }
    }

    interface Opener {
        Object[] open() throws IOException;     // {InputStream, OutputStream, Closeable-ish Runnable}
    }

    static final class Out implements Ssh.Listener {
        final ByteArrayOutputStream b = new ByteArrayOutputStream();
        String why;

        public void data(byte[] d, int off, int len) {
            synchronized (b) {
                b.write(d, off, len);
            }
        }

        public void closed(String w) {
            why = w;
        }

        String text() throws IOException {
            synchronized (b) {
                return new String(b.toByteArray(), "UTF-8");
            }
        }
    }

    static Ssh session(Opener o, Ui ui, String user, byte[] seed, String known) throws Exception {
        Object[] io = o.open();
        Ssh s = new Ssh((InputStream) io[0], (OutputStream) io[1], ui, seedOf(9));
        s.knownFp = known;
        long t0 = System.currentTimeMillis();
        s.connect();
        System.out.println("  " + s.serverVersion + ", строгий обмен " + s.strict + ", " + (System.currentTimeMillis() - t0) + " мс");
        if (!s.auth(user, seed)) {
            return null;
        }
        return s;
    }

    static byte[] seedOf(int v) {
        byte[] b = new byte[32];
        new java.security.SecureRandom().nextBytes(b);
        b[0] = (byte) v;
        return b;
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("pub")) {
            System.out.println(Ssh.publicKeyLine(PolyTest.unhex(a[1]), "nokia-test"));
            return;
        }
        final byte[] seed = PolyTest.unhex(a[1]);
        final Ui ui = new Ui();
        ui.expectFp = a[2];
        Opener op;
        final String user;
        if (a[3].equals("direct")) {
            final String host = a[4];
            final int port = Integer.parseInt(a[5]);
            user = a[6];
            op = new Opener() {
                public Object[] open() throws IOException {
                    Socket s = new Socket(host, port);
                    s.setSoTimeout(60000);
                    return new Object[] {s.getInputStream(), s.getOutputStream()};
                }
            };
        } else {
            final String gh = a[4];
            final int gp = Integer.parseInt(a[5]);
            final String gpub = a[6];
            final String cpriv = a[7];
            final String[] enroll = {a[8].equals("-") ? null : a[8]};
            final String th = a[9];
            final int tp = Integer.parseInt(a[10]);
            user = a[11];
            op = new Opener() {
                public Object[] open() throws IOException {
                    Socket s = new Socket(gh, gp);
                    s.setSoTimeout(60000);
                    GwClient c = new GwClient(new DataInputStream(s.getInputStream()),
                            new DataOutputStream(s.getOutputStream()));
                    byte[] eph = seedOf(1);
                    String st = c.handshake(PolyTest.unhex(cpriv), PolyTest.unhex(gpub), eph,
                            enroll[0] == null ? null : "ENROLL " + enroll[0]);
                    enroll[0] = null;
                    System.out.println("  шлюз: " + st);
                    GwPipe p = GwPipe.open(c, th, tp);
                    return new Object[] {p.in, p.out};
                }
            };
            // запрещённая цель
            Socket s = new Socket(gh, gp);
            GwClient c = new GwClient(new DataInputStream(s.getInputStream()), new DataOutputStream(s.getOutputStream()));
            c.handshake(PolyTest.unhex(cpriv), PolyTest.unhex(gpub), seedOf(2), enroll[0] == null ? null : "ENROLL " + enroll[0]);
            enroll[0] = null;
            try {
                GwPipe.open(c, "192.0.2.1", 22);
                check("шлюз не пустил к цели вне списка", false);
            } catch (IOException e) {
                check("шлюз не пустил к цели вне списка: " + e.getMessage(), e.getMessage().indexOf("tcp_allow") >= 0);
            }
            s.close();
        }

        // 1. exec без терминала: русский текст и код выхода
        Ssh s = session(op, ui, user, seed, null);
        check("вход ключом ed25519", s != null);
        check("спросили про ключ сервера и он совпал с ssh-keygen", ui.asked && ui.expectFp.equals(s.hostFp));
        check("строгий обмен ключами (Terrapin)", s.strict);
        s.shell(null, 0, 0, "echo привет; echo $LANG; exit 7");
        Out o = new Out();
        s.pump(o);
        check("exec: вывод «" + o.text().trim().replace('\n', '|') + "»", o.text().startsWith("привет\nC.UTF-8"));
        check("exec: код выхода 7 (" + o.why + ")", s.exitStatus == 7);

        // 2. знакомый ключ - не спрашивать
        ui.asked = false;
        Ssh s2 = session(op, ui, user, seed, ui.expectFp);
        check("знакомый ключ сервера - без вопроса", s2 != null && !ui.asked);
        // терминал 32x26, команды через write()
        s2.shell("xterm", 32, 26, null);
        final Ssh fs2 = s2;
        final Out o2 = new Out();
        Thread t = new Thread() {
            public void run() {
                fs2.pump(o2);
            }
        };
        t.start();
        s2.write("stty size; echo $TERM\n");
        Thread.sleep(1500);
        s2.resize(40, 21);
        Thread.sleep(300);
        s2.write("stty size; exit\n");
        t.join(20000);
        String tx = o2.text();
        check("pty 26 строк x 32 колонки", tx.indexOf("26 32") >= 0);
        check("TERM=xterm", tx.indexOf("xterm") >= 0);
        check("после поворота 21 x 40", tx.indexOf("21 40") >= 0);

        // 3. много данных: окно канала и смена ключей (RekeyLimit 64K на тестовом sshd)
        Ssh s3 = session(op, ui, user, seed, ui.expectFp);
        s3.shell(null, 0, 0, "head -c 300000 /dev/zero | tr '\\0' 'x'; echo END");
        Out o3 = new Out();
        long t0 = System.currentTimeMillis();
        s3.pump(o3);
        String big = o3.text();
        check("300 КБ дошли целиком (" + big.length() + " байт, " + (System.currentTimeMillis() - t0) + " мс) - окно и смена ключей",
                big.length() == 300004 && big.endsWith("END\n"));
        check("сервер менял ключи посреди сеанса: " + s3.rekeys + " раз", s3.rekeys >= 3);

        // 4. чужой ключ - сервер не пускает, пароль запрещён
        try {
            Ssh s4 = session(op, ui, user, seedOf(3), ui.expectFp);
            check("чужой ключ не пустили", s4 == null);
        } catch (IOException e) {
            check("чужой ключ не пустили: " + e.getMessage(), e.getMessage().indexOf("не принял") >= 0);
        }
        // 5. подменённый ключ сервера - отказ
        Ui bad = new Ui();
        bad.expectFp = "SHA256:другой";
        try {
            session(op, bad, user, seed, "SHA256:другой");
            check("подмена ключа сервера замечена", false);
        } catch (IOException e) {
            check("подмена ключа сервера замечена: " + e.getMessage(), bad.asked);
        }
        System.out.println(fails == 0 ? "ALL OK" : "FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
