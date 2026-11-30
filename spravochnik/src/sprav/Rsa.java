package sprav;

/**
 * Подпись RSA по PKCS#1 v1.5 с SHA-256 (RFC 8017, RSASSA-PKCS1-v1_5).
 * Код из главы «RSA и Диффи-Хеллман». Учебная версия: без CRT
 * и без защиты от атак по времени.
 */
public final class Rsa {

    private Rsa() {
    }

    /** DigestInfo для SHA-256 (ASN.1 DER): что за хеш лежит дальше. */
    static final byte[] SHA256_PREFIX = {
        0x30, 0x31, 0x30, 0x0d, 0x06, 0x09, 0x60, (byte) 0x86, 0x48, 0x01, 0x65, 0x03, 0x04, 0x02, 0x01,
        0x05, 0x00, 0x04, 0x20,
    };

    /** EM = 00 01 FF..FF 00 DigestInfo hash, длиной k байт (k - длина модуля). */
    static byte[] encode(byte[] msg, int k) {
        byte[] h = Sha256.hash(msg, 0, msg.length);
        int tLen = SHA256_PREFIX.length + h.length;
        if (k < tLen + 11) {
            throw new IllegalArgumentException("модуль слишком короткий");
        }
        byte[] em = new byte[k];
        em[0] = 0x00;
        em[1] = 0x01;
        for (int i = 2; i < k - tLen - 1; i++) {
            em[i] = (byte) 0xFF;
        }
        em[k - tLen - 1] = 0x00;
        System.arraycopy(SHA256_PREFIX, 0, em, k - tLen, SHA256_PREFIX.length);
        System.arraycopy(h, 0, em, k - h.length, h.length);
        return em;
    }

    /** Подпись: s = EM^d mod n. n и d - байты big-endian. */
    public static byte[] sign(byte[] n, byte[] d, byte[] msg) {
        int k = n.length;
        int limbs = (k + 3) / 4;
        BigNat.Mod m = new BigNat.Mod(BigNat.fromBytes(n, limbs));
        int[] s = m.pow(BigNat.fromBytes(encode(msg, k), limbs), d);
        return BigNat.toBytes(s, k);
    }

    /** Проверка: s^e mod n должно совпасть с EM, построенным заново. */
    public static boolean verify(byte[] n, byte[] e, byte[] msg, byte[] sig) {
        int k = n.length;
        if (sig.length != k) {
            return false;
        }
        int limbs = (k + 3) / 4;
        int[] modulus = BigNat.fromBytes(n, limbs);
        int[] s = BigNat.fromBytes(sig, limbs);
        if (BigNat.cmp(s, modulus, limbs) >= 0) {
            return false;                           // подпись должна быть меньше n
        }
        BigNat.Mod m = new BigNat.Mod(modulus);
        byte[] em = BigNat.toBytes(m.pow(s, e), k);
        return Poly1305.equal(em, 0, encode(msg, k), 0, k);
    }
}
