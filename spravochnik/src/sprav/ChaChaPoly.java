package sprav;

/**
 * AEAD_CHACHA20_POLY1305 (RFC 8439, раздел 2.8).
 * seal: шифртекст и тег 16 байт в конце. open: текст или null, если тег неверен.
 */
public final class ChaChaPoly {

    private ChaChaPoly() {
    }

    private static final byte[] ZEROS = new byte[16];

    /** Тег над aad и шифртекстом ключом из первого блока ChaCha20. */
    private static void tag(byte[] key, byte[] nonce, byte[] aad, byte[] ct, int ctLen, byte[] out, int off) {
        byte[] block0 = new byte[64];
        ChaCha20.block(key, 0, nonce, block0);      // первые 32 байта - одноразовый ключ
        Poly1305 p = new Poly1305(block0, 0);
        p.update(aad, 0, aad.length);
        p.update(ZEROS, 0, (16 - aad.length % 16) % 16);
        p.update(ct, 0, ctLen);
        p.update(ZEROS, 0, (16 - ctLen % 16) % 16);
        byte[] lens = new byte[16];
        Poly1305.st32(lens, 0, aad.length);          // длины 64-битные little-endian;
        Poly1305.st32(lens, 8, ctLen);               // старшие слова здесь нули
        p.update(lens, 0, 16);
        p.finish(out, off);
        for (int i = 0; i < 64; i++) {
            block0[i] = 0;                           // ключ Poly1305 больше не нужен
        }
    }

    public static byte[] seal(byte[] key, byte[] nonce, byte[] aad, byte[] pt) {
        byte[] out = new byte[pt.length + 16];
        System.arraycopy(pt, 0, out, 0, pt.length);
        ChaCha20.xor(key, 1, nonce, out, 0, pt.length);   // счётчик с 1: блок 0 ушёл на ключ
        tag(key, nonce, aad, out, pt.length, out, pt.length);
        return out;
    }

    public static byte[] open(byte[] key, byte[] nonce, byte[] aad, byte[] sealed) {
        if (sealed.length < 16) {
            return null;
        }
        int n = sealed.length - 16;
        byte[] expect = new byte[16];
        tag(key, nonce, aad, sealed, n, expect, 0);
        if (!Poly1305.equal(expect, 0, sealed, n, 16)) {
            return null;                             // текст не расшифровываем вовсе
        }
        byte[] pt = new byte[n];
        System.arraycopy(sealed, 0, pt, 0, n);
        ChaCha20.xor(key, 1, nonce, pt, 0, n);
        return pt;
    }
}
