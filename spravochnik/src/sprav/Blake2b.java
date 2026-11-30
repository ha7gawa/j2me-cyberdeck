package sprav;

/**
 * BLAKE2b (RFC 7693): хеш до 64 байт, с ключом или без. Основа Argon2.
 * Внутри - сжатие на 12 раундах функции G, похожей на четверть раунда ChaCha.
 */
public final class Blake2b {

    /** Начальные значения - те же, что у SHA-512. */
    private static final long[] IV = {
        0x6a09e667f3bcc908L, 0xbb67ae8584caa73bL, 0x3c6ef372fe94f82bL, 0xa54ff53a5f1d36f1L,
        0x510e527fade682d1L, 0x9b05688c2b3e6c1fL, 0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L,
    };

    /** Перестановки слов сообщения по раундам. */
    private static final byte[][] SIGMA = {
        {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15},
        {14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3},
        {11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4},
        {7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8},
        {9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13},
        {2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9},
        {12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11},
        {13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10},
        {6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5},
        {10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0},
    };

    private final long[] h = new long[8];
    private final long[] v = new long[16];
    private final long[] m = new long[16];
    private final byte[] buf = new byte[128];
    private int pos;
    private long count;                  // байт обработано (младшие 64 бита счётчика)
    private final int outLen;

    public Blake2b(int outLen, byte[] key) {
        this.outLen = outLen;
        int kl = key == null ? 0 : key.length;
        for (int i = 0; i < 8; i++) {
            h[i] = IV[i];
        }
        h[0] ^= 0x01010000L ^ (kl << 8) ^ outLen;     // блок параметров: глубина 1, веер 1
        if (kl > 0) {
            System.arraycopy(key, 0, buf, 0, kl);     // ключ - первый блок, дополненный нулями
            pos = 128;
        }
    }

    public Blake2b(int outLen) {
        this(outLen, null);
    }

    private static long rotr(long x, int n) {
        return (x >>> n) | (x << (64 - n));
    }

    private void g(int a, int b, int c, int d, long x, long y) {
        long[] v = this.v;
        v[a] = v[a] + v[b] + x;
        v[d] = rotr(v[d] ^ v[a], 32);
        v[c] = v[c] + v[d];
        v[b] = rotr(v[b] ^ v[c], 24);
        v[a] = v[a] + v[b] + y;
        v[d] = rotr(v[d] ^ v[a], 16);
        v[c] = v[c] + v[d];
        v[b] = rotr(v[b] ^ v[c], 63);
    }

    private void compress(boolean last) {
        for (int i = 0; i < 16; i++) {
            long w = 0;
            for (int k = 7; k >= 0; k--) {
                w = (w << 8) | (buf[8 * i + k] & 0xFF);
            }
            m[i] = w;
        }
        for (int i = 0; i < 8; i++) {
            v[i] = h[i];
            v[i + 8] = IV[i];
        }
        v[12] ^= count;
        if (last) {
            v[14] = ~v[14];
        }
        for (int r = 0; r < 12; r++) {
            byte[] s = SIGMA[r % 10];
            g(0, 4, 8, 12, m[s[0]], m[s[1]]);       // столбцы
            g(1, 5, 9, 13, m[s[2]], m[s[3]]);
            g(2, 6, 10, 14, m[s[4]], m[s[5]]);
            g(3, 7, 11, 15, m[s[6]], m[s[7]]);
            g(0, 5, 10, 15, m[s[8]], m[s[9]]);      // диагонали
            g(1, 6, 11, 12, m[s[10]], m[s[11]]);
            g(2, 7, 8, 13, m[s[12]], m[s[13]]);
            g(3, 4, 9, 14, m[s[14]], m[s[15]]);
        }
        for (int i = 0; i < 8; i++) {
            h[i] ^= v[i] ^ v[i + 8];
        }
    }

    public void update(byte[] d, int off, int len) {
        while (len > 0) {
            if (pos == 128) {               // блок сжимаем, только когда знаем, что он не последний
                count += 128;
                compress(false);
                pos = 0;
            }
            int n = Math.min(128 - pos, len);
            System.arraycopy(d, off, buf, pos, n);
            pos += n;
            off += n;
            len -= n;
        }
    }

    public void updateInt(int x) {
        byte[] b = {(byte) x, (byte) (x >>> 8), (byte) (x >>> 16), (byte) (x >>> 24)};
        update(b, 0, 4);
    }

    public byte[] digest() {
        count += pos;
        for (int i = pos; i < 128; i++) {
            buf[i] = 0;
        }
        compress(true);
        byte[] out = new byte[outLen];
        for (int i = 0; i < outLen; i++) {
            out[i] = (byte) (h[i >>> 3] >>> (8 * (i & 7)));
        }
        return out;
    }

    public static byte[] hash(byte[] d, int outLen) {
        Blake2b b = new Blake2b(outLen);
        b.update(d, 0, d.length);
        return b.digest();
    }
}
