package sprav;

/**
 * Расписание ключей TLS 1.3 (RFC 8446, раздел 7) для TLS_AES_128_GCM_SHA256
 * и защита записей. Код из главы «TLS 1.3».
 */
public final class Tls13 {

    private Tls13() {
    }

    /**
     * HKDF-Expand-Label(secret, label, context, length):
     * info = длина (2 байта) || длина метки || "tls13 " + label || длина контекста || контекст.
     */
    public static byte[] expandLabel(byte[] secret, String label, byte[] context, int length) {
        byte[] l;
        try {
            l = ("tls13 " + label).getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            l = ("tls13 " + label).getBytes();
        }
        byte[] info = new byte[2 + 1 + l.length + 1 + context.length];
        info[0] = (byte) (length >>> 8);
        info[1] = (byte) length;
        info[2] = (byte) l.length;
        System.arraycopy(l, 0, info, 3, l.length);
        info[3 + l.length] = (byte) context.length;
        System.arraycopy(context, 0, info, 4 + l.length, context.length);
        return Kdf.expand(secret, info, length);
    }

    /** Derive-Secret(secret, label, messages) = Expand-Label(secret, label, Hash(messages), 32). */
    public static byte[] deriveSecret(byte[] secret, String label, byte[] transcriptHash) {
        return expandLabel(secret, label, transcriptHash, 32);
    }

    public static byte[] hash(byte[] data) {
        return Sha256.hash(data, 0, data.length);
    }

    static byte[] concat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    /** Секреты рукопожатия: [0] handshake secret, [1] client hs, [2] server hs, [3] master. */
    public static byte[][] handshakeSecrets(byte[] ecdhe, byte[] helloHash) {
        byte[] zeros = new byte[32];
        byte[] early = Kdf.extract(zeros, zeros);                       // без PSK
        byte[] derived = deriveSecret(early, "derived", hash(new byte[0]));
        byte[] hs = Kdf.extract(derived, ecdhe);
        byte[] chs = deriveSecret(hs, "c hs traffic", helloHash);
        byte[] shs = deriveSecret(hs, "s hs traffic", helloHash);
        byte[] derived2 = deriveSecret(hs, "derived", hash(new byte[0]));
        byte[] master = Kdf.extract(derived2, zeros);
        return new byte[][] {hs, chs, shs, master};
    }

    /** Ключ и IV записи из секрета трафика. */
    public static byte[][] trafficKeys(byte[] secret) {
        return new byte[][] {expandLabel(secret, "key", new byte[0], 16),
                             expandLabel(secret, "iv", new byte[0], 12)};
    }

    /** nonce записи = IV XOR номер записи (64 бита, справа). */
    static byte[] nonce(byte[] iv, long seq) {
        byte[] n = new byte[12];
        System.arraycopy(iv, 0, n, 0, 12);
        for (int i = 0; i < 8; i++) {
            n[11 - i] ^= (byte) (seq >>> (8 * i));
        }
        return n;
    }

    /**
     * Расшифровать запись TLSCiphertext целиком (заголовок 5 байт + данные).
     * Возвращает TLSInnerPlaintext без хвостовых нулей: содержимое и в конце
     * настоящий тип записи. null - подделка.
     */
    public static byte[] openRecord(byte[] key, byte[] iv, long seq, byte[] record) {
        byte[] header = new byte[5];
        System.arraycopy(record, 0, header, 0, 5);
        byte[] body = new byte[record.length - 5];
        System.arraycopy(record, 5, body, 0, body.length);
        byte[] pt = Gcm.open(key, nonce(iv, seq), header, body);   // заголовок - доп. данные
        if (pt == null) {
            return null;
        }
        int end = pt.length;
        while (end > 0 && pt[end - 1] == 0) {
            end--;                                  // дополнение нулями
        }
        byte[] r = new byte[end];
        System.arraycopy(pt, 0, r, 0, end);
        return r;
    }

    /** verify_data сообщения Finished: HMAC(finished_key, Hash(сообщения до него)). */
    public static byte[] finished(byte[] trafficSecret, byte[] transcriptHash) {
        byte[] fk = expandLabel(trafficSecret, "finished", new byte[0], 32);
        return Sha256.hmac(fk, transcriptHash, 0, transcriptHash.length);
    }
}
