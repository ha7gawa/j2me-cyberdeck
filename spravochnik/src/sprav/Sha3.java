package sprav;

/**
 * SHA-3 и SHAKE (FIPS 202): губка (sponge) на перестановке Keccak-f[1600].
 * Состояние - 25 слов по 64 бита, A[x + 5y]. Код из главы «SHA-3».
 */
public final class Sha3 {

    /** Константы раундов (шаг iota). */
    private static final long[] RC = {
        0x0000000000000001L, 0x0000000000008082L, 0x800000000000808AL, 0x8000000080008000L,
        0x000000000000808BL, 0x0000000080000001L, 0x8000000080008081L, 0x8000000000008009L,
        0x000000000000008AL, 0x0000000000000088L, 0x0000000080008009L, 0x000000008000000AL,
        0x000000008000808BL, 0x800000000000008BL, 0x8000000000008089L, 0x8000000000008003L,
        0x8000000000008002L, 0x8000000000000080L, 0x000000000000800AL, 0x800000008000000AL,
        0x8000000080008081L, 0x8000000000008080L, 0x0000000080000001L, 0x8000000080008008L,
    };

    /** Сдвиги шага rho для слова x + 5y. */
    private static final int[] ROT = {
         0,  1, 62, 28, 27,
        36, 44,  6, 55, 20,
         3, 10, 43, 25, 39,
        41, 45, 15, 21,  8,
        18,  2, 61, 56, 14,
    };

    private final long[] a = new long[25];
    private final long[] b = new long[25];
    private final long[] c = new long[5];
    private final int rate;          // байт поглощается за раз
    private final byte suffix;       // 0x06 для SHA-3, 0x1F для SHAKE
    private final byte[] buf;
    private int pos;
    private boolean squeezing;

    /** rate = 200 - 2 * (длина хеша); suffix - биты домена и начало дополнения. */
    public Sha3(int rate, int suffix) {
        this.rate = rate;
        this.suffix = (byte) suffix;
        this.buf = new byte[rate];
    }

    public static Sha3 sha3_256() {
        return new Sha3(136, 0x06);
    }

    public static Sha3 sha3_512() {
        return new Sha3(72, 0x06);
    }

    public static Sha3 shake128() {
        return new Sha3(168, 0x1F);
    }

    public static Sha3 shake256() {
        return new Sha3(136, 0x1F);
    }

    private static long rol(long v, int n) {
        return n == 0 ? v : (v << n) | (v >>> (64 - n));
    }

    /** Keccak-f[1600]: 24 раунда theta, rho, pi, chi, iota. */
    static void keccakF(long[] a, long[] b, long[] c) {
        for (int r = 0; r < 24; r++) {
            // theta: каждый бит смешивается с чётностью двух соседних столбцов
            for (int x = 0; x < 5; x++) {
                c[x] = a[x] ^ a[x + 5] ^ a[x + 10] ^ a[x + 15] ^ a[x + 20];
            }
            for (int x = 0; x < 5; x++) {
                long d = c[(x + 4) % 5] ^ rol(c[(x + 1) % 5], 1);
                for (int y = 0; y < 25; y += 5) {
                    a[y + x] ^= d;
                }
            }
            // rho и pi: повернуть каждое слово и переставить: (x, y) -> (y, 2x + 3y)
            for (int x = 0; x < 5; x++) {
                for (int y = 0; y < 5; y++) {
                    b[y + 5 * ((2 * x + 3 * y) % 5)] = rol(a[x + 5 * y], ROT[x + 5 * y]);
                }
            }
            // chi: единственный нелинейный шаг, по строкам
            for (int y = 0; y < 25; y += 5) {
                for (int x = 0; x < 5; x++) {
                    a[y + x] = b[y + x] ^ (~b[y + (x + 1) % 5] & b[y + (x + 2) % 5]);
                }
            }
            // iota: константа раунда ломает симметрию
            a[0] ^= RC[r];
        }
    }

    /** XOR блока в состояние (слова little-endian) и перестановка. */
    private void absorbBlock(byte[] d, int off) {
        for (int i = 0; i < rate / 8; i++) {
            long v = 0;
            for (int k = 7; k >= 0; k--) {
                v = (v << 8) | (d[off + 8 * i + k] & 0xFF);
            }
            a[i] ^= v;
        }
        keccakF(a, b, c);
    }

    public void update(byte[] d, int off, int len) {
        if (squeezing) {
            throw new IllegalStateException("уже выжимаем");
        }
        while (len > 0) {
            if (pos == 0 && len >= rate) {
                absorbBlock(d, off);
                off += rate;
                len -= rate;
                continue;
            }
            int n = Math.min(rate - pos, len);
            System.arraycopy(d, off, buf, pos, n);
            pos += n;
            off += n;
            len -= n;
            if (pos == rate) {
                absorbBlock(buf, 0);
                pos = 0;
            }
        }
    }

    /** Выжать len байт. Для SHAKE можно звать много раз: поток продолжается. */
    public void squeeze(byte[] out, int off, int len) {
        if (!squeezing) {
            // дополнение: биты домена, 1, нули ..., 1 в последнем бите блока
            for (int i = pos; i < rate; i++) {
                buf[i] = 0;
            }
            buf[pos] ^= suffix;
            buf[rate - 1] ^= (byte) 0x80;
            absorbBlock(buf, 0);
            squeezing = true;
            pos = 0;
        }
        while (len > 0) {
            if (pos == rate) {
                keccakF(a, b, c);
                pos = 0;
            }
            int n = Math.min(rate - pos, len);
            for (int i = 0; i < n; i++) {
                int p = pos + i;
                out[off + i] = (byte) (a[p >>> 3] >>> (8 * (p & 7)));
            }
            pos += n;
            off += n;
            len -= n;
        }
    }

    public static byte[] sha3_256(byte[] d, int off, int len) {
        Sha3 s = sha3_256();
        s.update(d, off, len);
        byte[] r = new byte[32];
        s.squeeze(r, 0, 32);
        return r;
    }

    public static byte[] sha3_512(byte[] d, int off, int len) {
        Sha3 s = sha3_512();
        s.update(d, off, len);
        byte[] r = new byte[64];
        s.squeeze(r, 0, 64);
        return r;
    }
}
