package sprav;

/**
 * Проверки NokiaSSH. Эталоны посчитаны независимо: Ed25519 - RFC 8032 (тест 1) и cryptography на Pi,
 * отпечаток - ssh-keygen -lf на Pi, терминал - по описанию последовательностей xterm.
 */
final class SshSelfTests {

    private SshSelfTests() {
    }

    static void add(SelfTest t) {
        t.add("Ed25519 (RFC 8032, тест 1)", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] sk = SelfTest.unhex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60");
                long t0 = System.currentTimeMillis();
                byte[] pk = Ed25519.publicKey(sk);
                SelfTest.eq("открытый ключ", SelfTest.hex(pk),
                        "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
                long t1 = System.currentTimeMillis();
                byte[] sig = Ed25519.sign(sk, new byte[0]);
                SelfTest.eq("подпись", SelfTest.hex(sig),
                        "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b4"
                        + "6bd25bf5f0595bbe24655141438e7a100b");
                long t2 = System.currentTimeMillis();
                SelfTest.check("проверка подписи", Ed25519.verify(pk, new byte[0], sig));
                long t3 = System.currentTimeMillis();
                sig[10] ^= 1;
                SelfTest.check("подделка не замечена", !Ed25519.verify(pk, new byte[0], sig));
                return "ключ " + (t1 - t0) + " мс, подпись " + (t2 - t1) + " мс, проверка " + (t3 - t2) + " мс";
            }
        });
        t.add("Ключ SSH и отпечаток (как ssh-keygen)", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] seed = new byte[32];
                for (int i = 0; i < 32; i++) {
                    seed[i] = (byte) i;
                }
                SelfTest.eq("строка ключа", Ssh.publicKeyLine(seed, "x"),
                        "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIAOhB7/zzhC+HXDdGOdLwJln5NYwm6UNXx3chmQSVTG4 x");
                byte[] blob = new Ssh.W().str("ssh-ed25519").str(Ed25519.publicKey(seed)).get();
                SelfTest.eq("отпечаток", Ssh.fingerprint(blob), "SHA256:lbmsoA0yIEcEiVDRnMWuzm+nV+3ZEEpVIURqFoeSspg");
                return null;
            }
        });
        t.add("Терминал: текст, курсор, стирание, цвет", new SelfTest.Case() {
            public String run() throws Exception {
                final StringBuffer rep = new StringBuffer();
                Term tm = new Term(20, 5, new Term.Reply() {
                    public void send(String s) {
                        rep.append(s);
                    }
                });
                tm.write("\033[2J\033[Hпривет мир\r\n\033[31mred\033[0m\033[2;10Hx\033[1;7H\033[K");
                SelfTest.eq("строка 1", tm.line(0), "привет");
                SelfTest.eq("строка 2", tm.line(1), "red      x");
                SelfTest.check("цвет «r» не красный", (tm.attrAt(0, 1) & 0x1ff) == 1);
                SelfTest.check("цвет «x» не обычный", (tm.attrAt(9, 1) & 0x1ff) == Term.DEF);
                tm.write("\033[6n");
                SelfTest.eq("ответ о курсоре", rep.toString(), "\033[1;7R");
                tm.write("\033[5;1H1\r\n2\r\n3");             // прокрутка: верхние строки ушли в историю
                SelfTest.eq("после прокрутки", tm.line(2), "1");
                SelfTest.check("история пуста", tm.histLen == 2);
                tm.write("\033[?1049h\033[Hvi");
                SelfTest.eq("второй экран", tm.line(0), "vi");
                tm.write("\033[?1049l");
                SelfTest.eq("основной вернулся", tm.line(2), "1");
                tm.write("\033(0lqk\033(B");
                SelfTest.eq("рамка", tm.line(4).substring(1), "┌─┐");
                tm.resize(10, 3);
                SelfTest.check("поворот: курсор вне экрана", tm.cy < 3 && tm.cx < 10);
                return null;
            }
        });
        t.add("Шрифты терминала: кириллица и рамки", new SelfTest.Case() {
            public String run() throws Exception {
                for (int i = 0; i < TermCanvas.FONTS.length; i++) {
                    SelfTest.check(TermCanvas.FONTS[i] + ": нет «Ж»", TermCanvas.fontHas(i, 'Ж'));
                    SelfTest.check(TermCanvas.FONTS[i] + ": нет «ё»", TermCanvas.fontHas(i, 'ё'));
                    SelfTest.check(TermCanvas.FONTS[i] + ": нет «┼»", TermCanvas.fontHas(i, '┼'));
                }
                return TermCanvas.FONTS.length + " шрифта";
            }
        });
    }

    /** Шлюз отвечает, труба к sshd на самом Pi открывается, ключ сервера проверен. */
    static void addGateway(SelfTest t, final GwUi gw) {
        t.add("Шлюз: PING", new SelfTest.Case() {
            public String run() throws Exception {
                String r = gw.selfTestCall("PING");
                SelfTest.check("ответ: " + r, r.startsWith("PONG"));
                return r;
            }
        });
        t.add("SSH на Pi через шлюз (127.0.0.1:22)", new SelfTest.Case() {
            public String run() throws Exception {
                long t0 = System.currentTimeMillis();
                GwPipe p = gw.openPipe("127.0.0.1", 22);
                long t1 = System.currentTimeMillis();
                try {
                    final String[] fp = new String[1];
                    Ssh s = new Ssh(p.in, p.out, new Ssh.Ui() {
                        public boolean hostKey(String f, String known) {
                            fp[0] = f;
                            return true;
                        }

                        public String ask(String prompt, boolean echo) {
                            return null;
                        }

                        public void info(String m) {
                        }
                    }, gw.derivedKey("nokia-ssh-selftest-" + System.currentTimeMillis()));
                    s.connect();
                    SelfTest.check("нет отпечатка", fp[0] != null && fp[0].startsWith("SHA256:"));
                    return "труба " + (t1 - t0) + " мс, " + s.serverVersion + ", обмен " + s.kexMs + " мс, "
                            + (s.strict ? "строгий, " : "") + fp[0];
                } finally {
                    p.close();
                }
            }
        });
    }
}
