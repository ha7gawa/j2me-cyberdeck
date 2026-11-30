package sprav;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Клиент SSH-2 (RFC 4253/4252/4254) на том, что уже есть в справочнике:
 * обмен ключами curve25519-sha256 (RFC 8731), ключ сервера ssh-ed25519 (RFC 8709),
 * шифр chacha20-poly1305@openssh.com, «строгий» обмен ключами (защита от Terrapin).
 * Вход: ключом ed25519, паролем или keyboard-interactive. Один канал: shell или exec с pty.
 *
 * Потоки: connect/auth/shell - в одном потоке, потом pump() читает в своём потоке,
 * write() можно звать из любого.
 */
final class Ssh {

    /** Вопросы к человеку - отвечают экраны телефона (или тест на ПК). */
    interface Ui {
        /** Ключ сервера: fp - «SHA256:...», known - сохранённый ранее отпечаток или null. true - доверять. */
        boolean hostKey(String fp, String known);

        /** Пароль или ответ на вопрос сервера. null - отмена. */
        String ask(String prompt, boolean echo);

        /** Баннер сервера, ход подключения. */
        void info(String s);
    }

    /** Что пришло из канала. */
    interface Listener {
        void data(byte[] b, int off, int len);

        void closed(String why);
    }

    static final String VERSION = "SSH-2.0-Nokia3109_0.1";
    static final String CIPHER = "chacha20-poly1305@openssh.com";

    private final DataInputStream in;
    private final OutputStream out;
    private final Ui ui;

    String serverVersion;
    String hostFp;                   // отпечаток ключа сервера «SHA256:...»
    String knownFp;                  // что сохранено для этого сервера (ставит вызывающий)
    byte[] hostKeyBlob;
    boolean strict;                  // сервер поддержал строгий обмен ключами
    long kexMs;                      // сколько заняла математика обмена (для экрана)
    int exitStatus = -1;
    int rekeys;                      // сколько раз сервер менял ключи посреди сеанса

    private byte[] sessionId;
    private byte[] myKexInit;
    private byte[] kMainOut;
    private byte[] kHeadOut;
    private byte[] kMainIn;
    private byte[] kHeadIn;
    private int seqOut;
    private int seqIn;
    private final Object wlock = new Object();
    private final Object winLock = new Object();

    private int remoteId = -1;
    private long remoteWin;
    private int remoteMax;
    private int localUsed;
    private static final int LOCAL_WIN = 32768;
    private static final int LOCAL_MAX = 8192;
    private volatile boolean closed;

    private final byte[] rk;         // ключ генератора случайных байт
    private int rc;

    Ssh(InputStream in, OutputStream out, Ui ui, byte[] seed) {
        this.in = in instanceof DataInputStream ? (DataInputStream) in : new DataInputStream(in);
        this.out = out;
        this.ui = ui;
        W w = new W();
        w.bytes(seed, 0, seed.length);
        w.u32((int) System.currentTimeMillis());
        w.u32((int) (System.currentTimeMillis() >>> 32));
        rk = Sha256.hash(w.b, 0, w.n);
    }

    // ---------- случайные байты: ChaCha20 от ключа из семени ----------

    private synchronized void rand(byte[] b, int off, int len) {
        byte[] blk = new byte[64];
        byte[] nonce = new byte[12];
        nonce[0] = 'r';
        while (len > 0) {
            ChaCha20.block(rk, rc++, nonce, blk);
            int n = len < 64 ? len : 64;
            System.arraycopy(blk, 0, b, off, n);
            off += n;
            len -= n;
        }
    }

    // ---------- сборка и разбор пакетов ----------

    /** Построитель: байт, uint32, строка, mpint. */
    static final class W {
        byte[] b = new byte[128];
        int n;

        private void room(int k) {
            if (n + k > b.length) {
                int c = b.length * 2;
                while (c < n + k) {
                    c *= 2;
                }
                byte[] x = new byte[c];
                System.arraycopy(b, 0, x, 0, n);
                b = x;
            }
        }

        W u8(int v) {
            room(1);
            b[n++] = (byte) v;
            return this;
        }

        W u32(int v) {
            room(4);
            put32(b, n, v);
            n += 4;
            return this;
        }

        W bool(boolean v) {
            return u8(v ? 1 : 0);
        }

        W bytes(byte[] a, int off, int len) {
            room(len);
            System.arraycopy(a, off, b, n, len);
            n += len;
            return this;
        }

        W str(byte[] a) {
            return str(a, 0, a.length);
        }

        W str(byte[] a, int off, int len) {
            u32(len);
            return bytes(a, off, len);
        }

        W str(String s) {
            return str(utf8(s));
        }

        /** Беззнаковое число big-endian как mpint: без ведущих нулей, 0x00 впереди, если старший бит. */
        W mpint(byte[] be) {
            int i = 0;
            while (i < be.length && be[i] == 0) {
                i++;
            }
            boolean hi = i < be.length && (be[i] & 0x80) != 0;
            u32(be.length - i + (hi ? 1 : 0));
            if (hi) {
                u8(0);
            }
            return bytes(be, i, be.length - i);
        }

        byte[] get() {
            byte[] r = new byte[n];
            System.arraycopy(b, 0, r, 0, n);
            return r;
        }
    }

    /** Разбор пакета. */
    static final class R {
        final byte[] b;
        int p;

        R(byte[] b) {
            this.b = b;
        }

        private void need(int k) throws IOException {
            if (k < 0 || p + k > b.length) {
                throw new IOException("SSH: пакет короче, чем должен быть");
            }
        }

        int u8() throws IOException {
            need(1);
            return b[p++] & 0xff;
        }

        int u32() throws IOException {
            need(4);
            int v = get32(b, p);
            p += 4;
            return v;
        }

        boolean bool() throws IOException {
            return u8() != 0;
        }

        /** Длина строки; сама строка - b[p .. p+len), указатель после неё. */
        int strLen() throws IOException {
            int len = u32();
            need(len);
            p += len;
            return len;
        }

        byte[] str() throws IOException {
            int len = strLen();
            byte[] r = new byte[len];
            System.arraycopy(b, p - len, r, 0, len);
            return r;
        }

        String text() throws IOException {
            int len = strLen();
            return fromUtf8(b, p - len, len);
        }
    }

    static void put32(byte[] b, int o, int v) {
        b[o] = (byte) (v >>> 24);
        b[o + 1] = (byte) (v >>> 16);
        b[o + 2] = (byte) (v >>> 8);
        b[o + 3] = (byte) v;
    }

    static int get32(byte[] b, int o) {
        return ((b[o] & 0xff) << 24) | ((b[o + 1] & 0xff) << 16) | ((b[o + 2] & 0xff) << 8) | (b[o + 3] & 0xff);
    }

    static byte[] utf8(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s.getBytes();
        }
    }

    static String fromUtf8(byte[] b, int off, int len) {
        try {
            return new String(b, off, len, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return new String(b, off, len);
        }
    }

    // ---------- транспорт ----------

    /** nonce chacha20-poly1305@openssh.com: 64-битный номер пакета big-endian после 4 нулей. */
    private static byte[] nonce(int seq) {
        byte[] n = new byte[12];
        put32(n, 8, seq);
        return n;
    }

    private static byte[] polyKey(byte[] main, byte[] nonce) {
        byte[] blk = new byte[64];
        ChaCha20.block(main, 0, nonce, blk);
        byte[] k = new byte[32];
        System.arraycopy(blk, 0, k, 0, 32);
        return k;
    }

    private void send(W w) throws IOException {
        synchronized (wlock) {
            if (closed && w.b[0] != 97) {
                throw new IOException("SSH: соединение закрыто");
            }
            boolean enc = kMainOut != null;
            int plen0 = w.n;
            int base = enc ? 1 + plen0 : 5 + plen0;
            int pad = 8 - base % 8;
            if (pad < 4) {
                pad += 8;
            }
            int plen = 1 + plen0 + pad;
            byte[] pkt = new byte[4 + plen + (enc ? 16 : 0)];
            put32(pkt, 0, plen);
            pkt[4] = (byte) pad;
            System.arraycopy(w.b, 0, pkt, 5, plen0);
            rand(pkt, 5 + plen0, pad);
            if (enc) {
                byte[] nonce = nonce(seqOut);
                byte[] pk = polyKey(kMainOut, nonce);
                ChaCha20.xor(kHeadOut, 0, nonce, pkt, 0, 4);
                ChaCha20.xor(kMainOut, 1, nonce, pkt, 4, plen);
                byte[] tag = Poly1305.mac(pk, pkt, 0, 4 + plen);
                System.arraycopy(tag, 0, pkt, 4 + plen, 16);
            }
            out.write(pkt);
            out.flush();
            seqOut++;
        }
    }

    private byte[] recv() throws IOException {
        byte[] head = new byte[4];
        in.readFully(head);
        boolean enc = kMainIn != null;
        byte[] nonce = null;
        int plen;
        if (enc) {
            nonce = nonce(seqIn);
            byte[] lp = new byte[4];
            System.arraycopy(head, 0, lp, 0, 4);
            ChaCha20.xor(kHeadIn, 0, nonce, lp, 0, 4);
            plen = get32(lp, 0);
        } else {
            plen = get32(head, 0);
        }
        if (plen < 5 || plen > 262144) {
            throw new IOException("SSH: битый пакет (длина " + plen + ")");
        }
        byte[] pkt = new byte[4 + plen + (enc ? 16 : 0)];
        System.arraycopy(head, 0, pkt, 0, 4);
        in.readFully(pkt, 4, pkt.length - 4);
        if (enc) {
            byte[] tag = Poly1305.mac(polyKey(kMainIn, nonce), pkt, 0, 4 + plen);
            if (!Poly1305.equal(tag, 0, pkt, 4 + plen, 16)) {
                throw new IOException("SSH: пакет подделан или испорчен (метка не сошлась)");
            }
            ChaCha20.xor(kMainIn, 1, nonce, pkt, 4, plen);
        }
        seqIn++;
        int pad = pkt[4] & 0xff;
        int n = plen - pad - 1;
        if (n < 1) {
            throw new IOException("SSH: пустой пакет");
        }
        byte[] payload = new byte[n];
        System.arraycopy(pkt, 5, payload, 0, n);
        return payload;
    }

    /** Следующее сообщение, кроме служебных IGNORE/DEBUG; DISCONNECT - исключение. */
    private byte[] recvMsg() throws IOException {
        while (true) {
            byte[] m = recv();
            int t = m[0] & 0xff;
            if (t == 2 || t == 4 || t == 3) {
                continue;
            }
            if (t == 1) {
                R r = new R(m);
                r.u8();
                int code = r.u32();
                throw new IOException("сервер отключил (" + code + "): " + r.text());
            }
            return m;
        }
    }

    private String readLine() throws IOException {
        StringBuffer sb = new StringBuffer();
        while (sb.length() < 300) {
            int c = in.read();
            if (c < 0) {
                throw new IOException("сервер закрыл соединение до приветствия");
            }
            if (c == '\n') {
                break;
            }
            if (c != '\r') {
                sb.append((char) c);
            }
        }
        return sb.toString();
    }

    // ---------- обмен ключами ----------

    private byte[] kexInit() {
        byte[] cookie = new byte[16];
        rand(cookie, 0, 16);
        W w = new W().u8(20).bytes(cookie, 0, 16);
        w.str("curve25519-sha256,curve25519-sha256@libssh.org,kex-strict-c-v00@openssh.com");
        w.str("ssh-ed25519");
        w.str(CIPHER).str(CIPHER);
        w.str("hmac-sha2-256").str("hmac-sha2-256");       // при AEAD не используется
        w.str("none").str("none").str("").str("");
        w.bool(false).u32(0);
        return w.get();
    }

    private static boolean has(String list, String name) {
        int p = 0;
        while (p <= list.length()) {
            int e = list.indexOf(',', p);
            if (e < 0) {
                e = list.length();
            }
            if (list.substring(p, e).equals(name)) {
                return true;
            }
            p = e + 1;
        }
        return false;
    }

    /** Подключиться: приветствие и обмен ключами. После - auth(). */
    void connect() throws IOException {
        out.write(utf8(VERSION + "\r\n"));
        out.flush();
        for (int i = 0; ; i++) {
            String line = readLine();
            if (line.startsWith("SSH-")) {
                serverVersion = line;
                break;
            }
            if (i > 50) {
                throw new IOException("это не SSH-сервер");
            }
            ui.info(line);
        }
        if (!serverVersion.startsWith("SSH-2.0-") && !serverVersion.startsWith("SSH-1.99-")) {
            throw new IOException("сервер говорит только на старом SSH-1: " + serverVersion);
        }
        myKexInit = kexInit();
        send(new W().bytes(myKexInit, 0, myKexInit.length));
        byte[] sk = recvMsg();
        if (sk[0] != 20) {
            throw new IOException("SSH: ждали KEXINIT, пришло " + (sk[0] & 0xff));
        }
        kex(sk);
    }

    /** Обмен ключами по KEXINIT сервера (наш уже отправлен). */
    private void kex(byte[] sk) throws IOException {
        R r = new R(sk);
        r.u8();
        r.p += 16;
        String kexs = r.text();
        String hosts = r.text();
        String encCs = r.text();
        String encSc = r.text();
        r.text();
        r.text();
        String compCs = r.text();
        String compSc = r.text();
        if (sessionId == null) {
            strict = has(kexs, "kex-strict-s-v00@openssh.com");
        }
        if (!has(kexs, "curve25519-sha256") && !has(kexs, "curve25519-sha256@libssh.org")) {
            throw new IOException("сервер не умеет curve25519 (умеет: " + kexs + ")");
        }
        if (!has(hosts, "ssh-ed25519")) {
            throw new IOException("у сервера нет ключа ed25519 (есть: " + hosts + ")");
        }
        if (!has(encCs, CIPHER) || !has(encSc, CIPHER)) {
            throw new IOException("сервер не умеет chacha20-poly1305 (умеет: " + encCs + ")");
        }
        if (!has(compCs, "none") || !has(compSc, "none")) {
            throw new IOException("сервер требует сжатие");
        }
        long t0 = System.currentTimeMillis();
        byte[] e = new byte[32];
        rand(e, 0, 32);
        byte[] qc = X25519.publicKey(e);
        send(new W().u8(30).str(qc));
        byte[] m = recvMsg();
        if (m[0] != 31) {
            throw new IOException("SSH: ждали ответ обмена ключами, пришло " + (m[0] & 0xff));
        }
        R rr = new R(m);
        rr.u8();
        byte[] ks = rr.str();
        byte[] qs = rr.str();
        byte[] sigBlob = rr.str();
        R kr = new R(ks);
        if (!kr.text().equals("ssh-ed25519")) {
            throw new IOException("SSH: ключ сервера не ed25519");
        }
        byte[] hostPub = kr.str();
        byte[] k;
        try {
            k = X25519.agree(e, qs);
        } catch (IllegalArgumentException ex) {
            throw new IOException("SSH: плохой ключ обмена от сервера");
        }
        byte[] kmp = new W().mpint(k).get();
        W h = new W();
        h.str(VERSION).str(serverVersion).str(myKexInit).str(sk).str(ks).str(qc).str(qs).bytes(kmp, 0, kmp.length);
        byte[] hh = Sha256.hash(h.b, 0, h.n);
        R sr = new R(sigBlob);
        if (!sr.text().equals("ssh-ed25519")) {
            throw new IOException("SSH: подпись сервера не ed25519");
        }
        byte[] sig = sr.str();
        if (!Ed25519.verify(hostPub, hh, sig)) {
            throw new IOException("SSH: подпись сервера неверна - это не тот сервер или подмена");
        }
        kexMs = System.currentTimeMillis() - t0;
        if (sessionId == null) {
            sessionId = hh;
            hostKeyBlob = ks;
            hostFp = fingerprint(ks);
            if (knownFp == null || !knownFp.equals(hostFp)) {
                if (!ui.hostKey(hostFp, knownFp)) {
                    throw new IOException("ключ сервера не принят");
                }
            }
        } else if (!equal(ks, hostKeyBlob)) {
            throw new IOException("SSH: при смене ключей сервер подсунул другой ключ");
        }
        send(new W().u8(21));
        kMainOut = derive(kmp, hh, 'C');
        kHeadOut = sub(kMainOut, 32);
        if (strict) {
            seqOut = 0;
        }
        byte[] nk = recvMsg();
        if (nk[0] != 21) {
            throw new IOException("SSH: ждали NEWKEYS, пришло " + (nk[0] & 0xff));
        }
        kMainIn = derive(kmp, hh, 'D');
        kHeadIn = sub(kMainIn, 32);
        if (strict) {
            seqIn = 0;
        }
    }

    /** 64 байта ключа: K1 = H(K||H||X||id), K2 = H(K||H||K1). Первые 32 - основной, вторые - для длины. */
    private byte[] derive(byte[] kmp, byte[] hh, char x) {
        W w = new W().bytes(kmp, 0, kmp.length).bytes(hh, 0, hh.length).u8(x).bytes(sessionId, 0, sessionId.length);
        byte[] k1 = Sha256.hash(w.b, 0, w.n);
        W w2 = new W().bytes(kmp, 0, kmp.length).bytes(hh, 0, hh.length).bytes(k1, 0, 32);
        byte[] k2 = Sha256.hash(w2.b, 0, w2.n);
        byte[] k = new byte[64];
        System.arraycopy(k1, 0, k, 0, 32);
        System.arraycopy(k2, 0, k, 32, 32);
        return k;
    }

    private static byte[] sub(byte[] k, int off) {
        byte[] r = new byte[32];
        System.arraycopy(k, off, r, 0, 32);
        return r;
    }

    static boolean equal(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        int d = 0;
        for (int i = 0; i < a.length; i++) {
            d |= a[i] ^ b[i];
        }
        return d == 0;
    }

    /** Как ssh-keygen -lf: «SHA256:» и base64 без «=». */
    static String fingerprint(byte[] blob) {
        String b = base64(Sha256.hash(blob, 0, blob.length));
        while (b.endsWith("=")) {
            b = b.substring(0, b.length() - 1);
        }
        return "SHA256:" + b;
    }

    static String base64(byte[] d) {
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < d.length; i += 3) {
            int v = (d[i] & 0xff) << 16;
            if (i + 1 < d.length) {
                v |= (d[i + 1] & 0xff) << 8;
            }
            if (i + 2 < d.length) {
                v |= d[i + 2] & 0xff;
            }
            sb.append(a.charAt(v >> 18 & 63)).append(a.charAt(v >> 12 & 63));
            sb.append(i + 1 < d.length ? a.charAt(v >> 6 & 63) : '=');
            sb.append(i + 2 < d.length ? a.charAt(v & 63) : '=');
        }
        return sb.toString();
    }

    /** Открытый ключ телефона строкой для ~/.ssh/authorized_keys. */
    static String publicKeyLine(byte[] seed, String comment) {
        byte[] blob = new W().str("ssh-ed25519").str(Ed25519.publicKey(seed)).get();
        return "ssh-ed25519 " + base64(blob) + " " + comment;
    }

    // ---------- вход ----------

    /**
     * Вход: сначала ключом (если seed не null), потом паролем / keyboard-interactive.
     * true - вошли; false - человек отменил ввод пароля.
     */
    boolean auth(String user, byte[] seed) throws IOException {
        send(new W().u8(5).str("ssh-userauth"));
        while (true) {
            byte[] m = recvMsg();
            if (m[0] == 6) {
                break;
            }
            if (m[0] != 7 && m[0] != 53) {
                throw new IOException("SSH: сервер не дал войти (" + (m[0] & 0xff) + ")");
            }
            banner(m);
        }
        String methods;
        if (seed != null) {
            ui.info("Вход ключом...");
            byte[] blob = new W().str("ssh-ed25519").str(Ed25519.publicKey(seed)).get();
            W body = new W().u8(50).str(user).str("ssh-connection").str("publickey").bool(true)
                    .str("ssh-ed25519").str(blob);
            W toSign = new W().str(sessionId).bytes(body.b, 0, body.n);
            byte[] sig = Ed25519.sign(seed, toSign.get());
            body.str(new W().str("ssh-ed25519").str(sig).get());
            send(body);
            methods = authReply();
            if (methods == null) {
                return true;
            }
        } else {
            send(new W().u8(50).str(user).str("ssh-connection").str("none"));
            methods = authReply();
            if (methods == null) {
                return true;                         // сервер пускает без пароля
            }
        }
        for (int tries = 0; tries < 3; tries++) {
            if (has(methods, "password")) {
                String pw = ui.ask("Пароль " + user, false);
                if (pw == null) {
                    return false;
                }
                send(new W().u8(50).str(user).str("ssh-connection").str("password").bool(false).str(pw));
                methods = authReply();
            } else if (has(methods, "keyboard-interactive")) {
                send(new W().u8(50).str(user).str("ssh-connection").str("keyboard-interactive").str("").str(""));
                methods = kbdInteractive();
                if (methods == CANCEL) {
                    return false;
                }
            } else {
                throw new IOException("сервер не принял ключ, а пароль не разрешён (методы: " + methods + ")");
            }
            if (methods == null) {
                return true;
            }
            ui.info("Не подошло.");
        }
        throw new IOException("вход не удался (3 попытки)");
    }

    private static final String CANCEL = "\u0000cancel";

    private void banner(byte[] m) throws IOException {
        if (m[0] == 53) {
            R r = new R(m);
            r.u8();
            ui.info(r.text());
        }
    }

    /** null - вошли; иначе список методов, которыми можно продолжить. */
    private String authReply() throws IOException {
        while (true) {
            byte[] m = recvMsg();
            int t = m[0] & 0xff;
            if (t == 52) {
                return null;
            }
            if (t == 51) {
                R r = new R(m);
                r.u8();
                return r.text();
            }
            if (t == 53 || t == 7) {
                banner(m);
                continue;
            }
            if (t == 60) {
                throw new IOException("сервер требует сменить пароль - смени его с компьютера");
            }
            if (t == 80) {
                global(m);
                continue;
            }
            throw new IOException("SSH: неожиданный ответ при входе (" + t + ")");
        }
    }

    private String kbdInteractive() throws IOException {
        while (true) {
            byte[] m = recvMsg();
            int t = m[0] & 0xff;
            if (t == 52) {
                return null;
            }
            if (t == 51) {
                R r = new R(m);
                r.u8();
                return r.text();
            }
            if (t == 53) {
                banner(m);
                continue;
            }
            if (t != 60) {
                throw new IOException("SSH: неожиданный ответ при входе (" + t + ")");
            }
            R r = new R(m);
            r.u8();
            String name = r.text();
            String instr = r.text();
            r.text();
            int n = r.u32();
            if (name.length() + instr.length() > 0) {
                ui.info((name + "\n" + instr).trim());
            }
            W w = new W().u8(61).u32(n);
            for (int i = 0; i < n; i++) {
                String prompt = r.text();
                boolean echo = r.bool();
                String a = ui.ask(prompt.trim(), echo);
                if (a == null) {
                    return CANCEL;
                }
                w.str(a);
            }
            send(w);
        }
    }

    // ---------- канал ----------

    /** Открыть сеанс с терминалом: command null - оболочка, иначе одна команда (exec). */
    void shell(String term, int cols, int rows, String command) throws IOException {
        send(new W().u8(90).str("session").u32(0).u32(LOCAL_WIN).u32(LOCAL_MAX));
        byte[] m = waitFor(91, 92);
        R r = new R(m);
        r.u8();
        if (m[0] == 92) {
            r.u32();
            int code = r.u32();
            throw new IOException("сервер не открыл сеанс (" + code + "): " + r.text());
        }
        r.u32();
        remoteId = r.u32();
        synchronized (winLock) {
            remoteWin = r.u32() & 0xffffffffL;
        }
        remoteMax = r.u32();
        if (term != null) {
            send(new W().u8(98).u32(remoteId).str("pty-req").bool(true).str(term).u32(cols).u32(rows).u32(0).u32(0)
                    .str(new byte[] {0}));
            if (waitFor(99, 100)[0] == 100) {
                ui.info("сервер не дал терминал (pty)");
            }
        }
        send(new W().u8(98).u32(remoteId).str("env").bool(false).str("LANG").str("C.UTF-8"));
        if (command == null) {
            send(new W().u8(98).u32(remoteId).str("shell").bool(true));
        } else {
            send(new W().u8(98).u32(remoteId).str("exec").bool(true).str(command));
        }
        if (waitFor(99, 100)[0] == 100) {
            throw new IOException("сервер отказал в " + (command == null ? "оболочке" : "команде"));
        }
    }

    /** Ждать одно из двух сообщений, по пути обрабатывая окно и глобальные запросы. */
    private byte[] waitFor(int a, int b) throws IOException {
        while (true) {
            byte[] m = recvMsg();
            int t = m[0] & 0xff;
            if (t == a || t == b) {
                return m;
            }
            if (t == 93) {
                adjust(m);
            } else if (t == 80) {
                global(m);
            } else if (t == 98) {
                chanRequest(m);
            } else if (t != 94 && t != 95) {      // данные до ответа (редко) - выбросить нельзя, но и показать некуда
                throw new IOException("SSH: неожиданное сообщение " + t);
            }
        }
    }

    private void adjust(byte[] m) throws IOException {
        R r = new R(m);
        r.u8();
        r.u32();
        long add = r.u32() & 0xffffffffL;
        synchronized (winLock) {
            remoteWin += add;
            winLock.notifyAll();
        }
    }

    private void global(byte[] m) throws IOException {
        R r = new R(m);
        r.u8();
        r.text();
        if (r.bool()) {
            send(new W().u8(82));                // не умеем - так и скажем
        }
    }

    private void chanRequest(byte[] m) throws IOException {
        R r = new R(m);
        r.u8();
        r.u32();
        String name = r.text();
        boolean want = r.bool();
        if (name.equals("exit-status")) {
            exitStatus = r.u32();
        }
        if (want) {
            send(new W().u8(100).u32(remoteId));
        }
    }

    /**
     * Читать канал до конца: данные - слушателю, окно - вовремя продлевать.
     * Возвращается, когда сеанс закончился; причина - в l.closed().
     */
    void pump(Listener l) {
        String why = "сеанс закрыт";
        try {
            while (!closed) {
                byte[] m = recv();
                int t = m[0] & 0xff;
                if (t == 94 || t == 95) {
                    R r = new R(m);
                    r.u8();
                    r.u32();
                    if (t == 95) {
                        r.u32();
                    }
                    int len = r.strLen();
                    l.data(m, r.p - len, len);
                    localUsed += len;
                    if (localUsed >= LOCAL_WIN / 2) {
                        send(new W().u8(93).u32(remoteId).u32(localUsed));
                        localUsed = 0;
                    }
                } else if (t == 93) {
                    adjust(m);
                } else if (t == 98) {
                    chanRequest(m);
                } else if (t == 80) {
                    global(m);
                } else if (t == 97) {
                    try {
                        send(new W().u8(97).u32(remoteId));
                    } catch (IOException e) {
                        // уже закрыто
                    }
                    why = exitStatus >= 0 ? "сеанс закончен, код выхода " + exitStatus : "сеанс закончен";
                    break;
                } else if (t == 1) {
                    R r = new R(m);
                    r.u8();
                    r.u32();
                    why = "сервер отключил: " + r.text();
                    break;
                } else if (t == 20) {
                    rekeys++;
                    synchronized (wlock) {               // смена ключей: писатели ждут
                        myKexInit = kexInit();
                        send(new W().bytes(myKexInit, 0, myKexInit.length));
                        kex(m);
                    }
                }
                // 2 IGNORE, 4 DEBUG, 96 EOF и прочее - пропустить
            }
        } catch (IOException e) {
            if (!closed) {
                why = e.getMessage() != null ? e.getMessage() : e.toString();
            }
        } catch (RuntimeException e) {
            why = "ошибка: " + e;
        }
        closed = true;
        synchronized (winLock) {
            winLock.notifyAll();
        }
        l.closed(why);
    }

    /** Отправить в канал (нажатые клавиши, строку). Ждёт, если окно сервера закрыто. */
    void write(byte[] b, int off, int len) throws IOException {
        while (len > 0) {
            int k;
            synchronized (winLock) {
                while (remoteWin <= 0 && !closed) {
                    try {
                        winLock.wait(1000);
                    } catch (InterruptedException e) {
                        throw new IOException("прервано");
                    }
                }
                if (closed) {
                    throw new IOException("сеанс закрыт");
                }
                k = len;
                if (k > remoteWin) {
                    k = (int) remoteWin;
                }
                if (k > remoteMax) {
                    k = remoteMax;
                }
                if (k > 4000) {
                    k = 4000;
                }
                remoteWin -= k;
            }
            send(new W().u8(94).u32(remoteId).str(b, off, k));
            off += k;
            len -= k;
        }
    }

    void write(String s) throws IOException {
        byte[] b = utf8(s);
        write(b, 0, b.length);
    }

    /** Экран повернули или сменили шрифт - сообщить серверу новый размер. */
    void resize(int cols, int rows) throws IOException {
        if (remoteId >= 0 && !closed) {
            send(new W().u8(98).u32(remoteId).str("window-change").bool(false).u32(cols).u32(rows).u32(0).u32(0));
        }
    }

    /** Пустое сообщение - чтобы оператор не закрыл «молчащее» соединение. */
    void keepAlive() throws IOException {
        if (!closed) {
            send(new W().u8(2).str(new byte[0]));
        }
    }

    boolean isClosed() {
        return closed;
    }

    /** Закрыть канал (сервер ответит CLOSE, pump() закончится). */
    void close() {
        try {
            if (remoteId >= 0 && !closed) {
                send(new W().u8(97).u32(remoteId));
            }
        } catch (IOException e) {
            // уже закрыто
        }
        closed = true;
    }
}
