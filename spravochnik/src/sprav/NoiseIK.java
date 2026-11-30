package sprav;

/**
 * Noise_IK_25519_ChaChaPoly_SHA256 (спецификация Noise, ревизия 34). Код главы «Свой защищённый канал».
 *
 *   <- s                 инициатор (телефон) заранее знает статический ключ ответчика (Pi)
 *   ...
 *   -> e, es, s, ss      телефон: временный ключ, свой статический ключ - уже зашифрованным
 *   <- e, ee, se         Pi: временный ключ; дальше ключи сеанса с прямой секретностью
 *
 * После рукопожатия - два CipherState: инициатор -> ответчик и обратно.
 */
final class NoiseIK {

    static final String NAME = "Noise_IK_25519_ChaChaPoly_SHA256";

    // SymmetricState
    private byte[] h;
    private byte[] ck;
    private final Cs cs = new Cs();

    private final boolean initiator;
    private final byte[] sPriv;
    private final byte[] sPub;
    private byte[] ePriv;
    private byte[] ePub;
    private byte[] rs;          // статический ключ собеседника
    private byte[] re;          // временный ключ собеседника
    private int step;           // 0 - ждём первое сообщение, 1 - второе, 2 - готово

    /** После рукопожатия: send - для своих сообщений, recv - для чужих. */
    Cs send;
    Cs recv;

    /** Шифр с ключом и счётчиком nonce (CipherState). */
    static final class Cs {
        byte[] k;
        long n;

        byte[] encrypt(byte[] ad, byte[] pt) {
            if (k == null) {
                return pt;
            }
            byte[] r = ChaChaPoly.seal(k, nonce(n), ad, pt);
            n++;
            return r;
        }

        /** null - подделка. */
        byte[] decrypt(byte[] ad, byte[] ct) {
            if (k == null) {
                return ct;
            }
            byte[] r = ChaChaPoly.open(k, nonce(n), ad, ct);
            if (r != null) {
                n++;
            }
            return r;
        }

        /** nonce ChaChaPoly в Noise: 4 нулевых байта и счётчик 64 бита little-endian. */
        static byte[] nonce(long n) {
            byte[] r = new byte[12];
            for (int i = 0; i < 8; i++) {
                r[4 + i] = (byte) (n >>> (8 * i));
            }
            return r;
        }
    }

    /**
     * initiator: true для телефона. sPriv - свой статический закрытый ключ X25519,
     * rsPub - открытый ключ ответчика (только инициатору; ответчику - null).
     */
    NoiseIK(boolean initiator, byte[] sPriv, byte[] rsPub, byte[] prologue) {
        this(initiator, sPriv, null, rsPub, prologue);
    }

    /** sPubPre - заранее посчитанный открытый статический ключ (или null). */
    NoiseIK(boolean initiator, byte[] sPriv, byte[] sPubPre, byte[] rsPub, byte[] prologue) {
        this.initiator = initiator;
        this.sPriv = sPriv;
        this.sPub = sPubPre != null ? sPubPre : X25519.publicKey(sPriv);
        byte[] name = ascii(NAME);
        h = new byte[32];
        System.arraycopy(name, 0, h, 0, name.length);   // имя короче 32 байт - дополняем нулями
        ck = copy(h);
        mixHash(prologue == null ? new byte[0] : prologue);
        // предварительное сообщение <- s: обе стороны подмешивают статический ключ ответчика
        if (initiator) {
            rs = rsPub;
            mixHash(rs);
        } else {
            mixHash(sPub);
        }
    }

    static byte[] ascii(String s) {
        byte[] b = new byte[s.length()];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) s.charAt(i);
        }
        return b;
    }

    static byte[] copy(byte[] a) {
        byte[] r = new byte[a.length];
        System.arraycopy(a, 0, r, 0, a.length);
        return r;
    }

    static byte[] cat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    private void mixHash(byte[] data) {
        byte[] t = cat(h, data);
        h = Sha256.hash(t, 0, t.length);
    }

    /** HKDF из Noise: HMAC-SHA256, два выхода по 32 байта. */
    static byte[][] hkdf(byte[] chainKey, byte[] ikm) {
        byte[] temp = Sha256.hmac(chainKey, ikm, 0, ikm.length);
        byte[] o1 = Sha256.hmac(temp, new byte[] {1}, 0, 1);
        byte[] in2 = cat(o1, new byte[] {2});
        byte[] o2 = Sha256.hmac(temp, in2, 0, in2.length);
        return new byte[][] {o1, o2};
    }

    private void mixKey(byte[] ikm) {
        byte[][] o = hkdf(ck, ikm);
        ck = o[0];
        cs.k = o[1];
        cs.n = 0;
    }

    private byte[] encryptAndHash(byte[] pt) {
        byte[] ct = cs.encrypt(h, pt);
        mixHash(ct);
        return ct;
    }

    private byte[] decryptAndHash(byte[] ct) {
        byte[] pt = cs.decrypt(h, ct);
        if (pt == null) {
            throw new SecurityException("Noise: неверный тег");
        }
        mixHash(ct);
        return pt;
    }

    private static byte[] dh(byte[] priv, byte[] pub) {
        return X25519.scalarMult(priv, pub);    // нулевой результат проверяем отдельно ниже
    }

    private void split() {
        byte[][] o = hkdf(ck, new byte[0]);
        Cs c1 = new Cs();
        c1.k = o[0];
        Cs c2 = new Cs();
        c2.k = o[1];
        send = initiator ? c1 : c2;             // c1: инициатор -> ответчик
        recv = initiator ? c2 : c1;
        step = 2;
    }

    /** Хеш рукопожатия: одинаков у обеих сторон, можно использовать для привязки канала. */
    byte[] handshakeHash() {
        return h;
    }

    byte[] remoteStatic() {
        return rs;
    }

    boolean done() {
        return step == 2;
    }

    /** Записать сообщение рукопожатия. ephemeralPriv - свежие 32 случайных байта. */
    byte[] writeHandshake(byte[] payload, byte[] ephemeralPriv) {
        return writeHandshake(payload, ephemeralPriv, null, null, null);
    }

    /**
     * То же с заранее посчитанными значениями (или null): открытый временный ключ, es = DH(e, rs),
     * ss = DH(s, rs). Инициатор знает rs заранее, поэтому всё это можно посчитать в фоне до нажатия.
     */
    byte[] writeHandshake(byte[] payload, byte[] ephemeralPriv, byte[] ePubPre, byte[] esPre, byte[] ssPre) {
        ePriv = ephemeralPriv;
        ePub = ePubPre != null ? ePubPre : X25519.publicKey(ePriv);
        if (initiator && step == 0) {
            mixHash(ePub);                                     // e
            mixKey(esPre != null ? esPre : checkedDh(ePriv, rs));   // es
            byte[] encS = encryptAndHash(sPub);                // s (48 байт: ключ + тег)
            mixKey(ssPre != null ? ssPre : checkedDh(sPriv, rs));   // ss
            byte[] encP = encryptAndHash(payload);
            step = 1;
            return cat(cat(ePub, encS), encP);
        }
        if (!initiator && step == 1) {
            mixHash(ePub);                                     // e
            mixKey(checkedDh(ePriv, re));                      // ee
            mixKey(checkedDh(ePriv, rs));                      // se (у ответчика: свой e, чужой s)
            byte[] encP = encryptAndHash(payload);
            split();
            return cat(ePub, encP);
        }
        throw new IllegalStateException("Noise: не та очередь");
    }

    /** Прочитать сообщение рукопожатия, вернуть полезную нагрузку. Исключение - подделка. */
    byte[] readHandshake(byte[] msg) {
        if (!initiator && step == 0) {
            if (msg.length < 32 + 48 + 16) {
                throw new SecurityException("Noise: короткое сообщение");
            }
            re = sub(msg, 0, 32);
            mixHash(re);                                       // e
            mixKey(checkedDh(sPriv, re));                      // es (у ответчика: свой s, чужой e)
            rs = decryptAndHash(sub(msg, 32, 48));             // s
            mixKey(checkedDh(sPriv, rs));                      // ss
            byte[] p = decryptAndHash(sub(msg, 80, msg.length - 80));
            step = 1;
            return p;
        }
        if (initiator && step == 1) {
            if (msg.length < 32 + 16) {
                throw new SecurityException("Noise: короткое сообщение");
            }
            re = sub(msg, 0, 32);
            mixHash(re);                                       // e
            mixKey(checkedDh(ePriv, re));                      // ee
            mixKey(checkedDh(sPriv, re));                      // se (у инициатора: свой s, чужой e)
            byte[] p = decryptAndHash(sub(msg, 32, msg.length - 32));
            split();
            return p;
        }
        throw new IllegalStateException("Noise: не та очередь");
    }

    /** DH с отказом на нулевой результат (ключ из малой подгруппы - признак атаки). */
    private static byte[] checkedDh(byte[] priv, byte[] pub) {
        byte[] r = dh(priv, pub);
        int acc = 0;
        for (int i = 0; i < r.length; i++) {
            acc |= r[i];
        }
        if (acc == 0) {
            throw new SecurityException("Noise: плохой открытый ключ");
        }
        return r;
    }

    static byte[] sub(byte[] a, int off, int len) {
        byte[] r = new byte[len];
        System.arraycopy(a, off, r, 0, len);
        return r;
    }
}
