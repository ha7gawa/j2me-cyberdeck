package sprav;

/**
 * AES-GCM (NIST SP 800-38D) с nonce 12 байт и тегом 16 байт.
 * Код из главы «TLS 1.3». Шифрование - CTR на AES, подлинность - GHASH:
 * многочлен над GF(2^128) в секретной точке H = AES(K, 0).
 * Умножение в поле побитовое, без таблиц: время не зависит от данных.
 */
public final class Gcm {

    private Gcm() {
    }

    /** x = x * y в GF(2^128) (порядок бит GCM: бит 0 - старший бит первого байта). */
    static void mulH(long[] x, long hHi, long hLo) {
        long zHi = 0;
        long zLo = 0;
        long vHi = hHi;
        long vLo = hLo;
        long xHi = x[0];
        long xLo = x[1];
        for (int i = 0; i < 128; i++) {
            long bit = i < 64 ? (xHi >>> (63 - i)) & 1 : (xLo >>> (127 - i)) & 1;
            long m = -bit;                          // все единицы, если бит 1
            zHi ^= vHi & m;
            zLo ^= vLo & m;
            long carry = vLo & 1;                   // сдвиг V вправо на 1
            vLo = (vLo >>> 1) | (vHi << 63);
            vHi >>>= 1;
            vHi ^= 0xE100000000000000L & -carry;    // редукция по x^128 + x^7 + x^2 + x + 1
        }
        x[0] = zHi;
        x[1] = zLo;
    }

    static long be64(byte[] b, int o) {
        long v = 0;
        for (int i = 0; i < 8; i++) {
            v = (v << 8) | (b[o + i] & 0xFF);
        }
        return v;
    }

    /** GHASH над данными, дополненными нулями до 16 байт. */
    private static void ghash(long[] acc, long hHi, long hLo, byte[] d, int off, int len) {
        byte[] block = new byte[16];
        for (int p = 0; p < len; p += 16) {
            int n = Math.min(16, len - p);
            for (int i = 0; i < 16; i++) {
                block[i] = i < n ? d[off + p + i] : 0;
            }
            acc[0] ^= be64(block, 0);
            acc[1] ^= be64(block, 8);
            mulH(acc, hHi, hLo);
        }
    }

    /** XOR с потоком AES-CTR, начиная со счётчика ctr (последние 4 байта блока). */
    private static void ctr(byte[] w, byte[] nonce, int ctr, byte[] d, int off, int len) {
        byte[] cb = new byte[16];
        System.arraycopy(nonce, 0, cb, 0, 12);
        byte[] ks = new byte[16];
        for (int p = 0; p < len; p += 16) {
            cb[12] = (byte) (ctr >>> 24);
            cb[13] = (byte) (ctr >>> 16);
            cb[14] = (byte) (ctr >>> 8);
            cb[15] = (byte) ctr;
            AES.encrypt(w, cb, ks);
            int n = Math.min(16, len - p);
            for (int i = 0; i < n; i++) {
                d[off + p + i] ^= ks[i];
            }
            ctr++;
        }
    }

    /** Тег: GHASH(aad, шифртекст, длины) XOR AES(J0), J0 = nonce || 00000001. */
    private static byte[] tag(byte[] w, byte[] nonce, byte[] aad, byte[] ct, int ctLen) {
        byte[] h = new byte[16];
        AES.encrypt(w, new byte[16], h);
        long hHi = be64(h, 0);
        long hLo = be64(h, 8);
        long[] acc = new long[2];
        ghash(acc, hHi, hLo, aad, 0, aad.length);
        ghash(acc, hHi, hLo, ct, 0, ctLen);
        acc[0] ^= (long) aad.length * 8;           // длины в битах
        acc[1] ^= (long) ctLen * 8;
        mulH(acc, hHi, hLo);
        byte[] t = new byte[16];
        for (int i = 0; i < 8; i++) {
            t[i] = (byte) (acc[0] >>> (56 - 8 * i));
            t[8 + i] = (byte) (acc[1] >>> (56 - 8 * i));
        }
        ctr(w, nonce, 1, t, 0, 16);                // XOR с AES(J0)
        return t;
    }

    /** Шифртекст и тег 16 байт в конце. key - 16 или 32 байта. */
    public static byte[] seal(byte[] key, byte[] nonce, byte[] aad, byte[] pt) {
        byte[] w = AES.expand(key);
        byte[] out = new byte[pt.length + 16];
        System.arraycopy(pt, 0, out, 0, pt.length);
        ctr(w, nonce, 2, out, 0, pt.length);       // данные со счётчика 2
        byte[] t = tag(w, nonce, aad, out, pt.length);
        System.arraycopy(t, 0, out, pt.length, 16);
        return out;
    }

    /** Текст или null, если тег не сошёлся. */
    public static byte[] open(byte[] key, byte[] nonce, byte[] aad, byte[] sealed) {
        if (sealed.length < 16) {
            return null;
        }
        byte[] w = AES.expand(key);
        int n = sealed.length - 16;
        byte[] t = tag(w, nonce, aad, sealed, n);
        if (!Poly1305.equal(t, 0, sealed, n, 16)) {
            return null;
        }
        byte[] pt = new byte[n];
        System.arraycopy(sealed, 0, pt, 0, n);
        ctr(w, nonce, 2, pt, 0, n);
        return pt;
    }
}
