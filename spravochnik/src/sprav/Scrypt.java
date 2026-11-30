package sprav;

/**
 * scrypt (RFC 7914): PBKDF2 - ROMix (N блоков памяти) - PBKDF2.
 * Код из главы «Пароли: scrypt и Argon2». Память - 128 * r * N байт.
 */
public final class Scrypt {

    private Scrypt() {
    }

    private static int rotl(int x, int n) {
        return (x << n) | (x >>> (32 - n));
    }

    /** Salsa20/8 над 16 словами b[off..off+15] на месте. x - рабочие 16 слов. */
    static void salsa8(int[] b, int off, int[] x) {
        for (int i = 0; i < 16; i++) {
            x[i] = b[off + i];
        }
        for (int i = 0; i < 8; i += 2) {
            // столбцы
            x[4] ^= rotl(x[0] + x[12], 7);   x[8] ^= rotl(x[4] + x[0], 9);
            x[12] ^= rotl(x[8] + x[4], 13);  x[0] ^= rotl(x[12] + x[8], 18);
            x[9] ^= rotl(x[5] + x[1], 7);    x[13] ^= rotl(x[9] + x[5], 9);
            x[1] ^= rotl(x[13] + x[9], 13);  x[5] ^= rotl(x[1] + x[13], 18);
            x[14] ^= rotl(x[10] + x[6], 7);  x[2] ^= rotl(x[14] + x[10], 9);
            x[6] ^= rotl(x[2] + x[14], 13);  x[10] ^= rotl(x[6] + x[2], 18);
            x[3] ^= rotl(x[15] + x[11], 7);  x[7] ^= rotl(x[3] + x[15], 9);
            x[11] ^= rotl(x[7] + x[3], 13);  x[15] ^= rotl(x[11] + x[7], 18);
            // строки
            x[1] ^= rotl(x[0] + x[3], 7);    x[2] ^= rotl(x[1] + x[0], 9);
            x[3] ^= rotl(x[2] + x[1], 13);   x[0] ^= rotl(x[3] + x[2], 18);
            x[6] ^= rotl(x[5] + x[4], 7);    x[7] ^= rotl(x[6] + x[5], 9);
            x[4] ^= rotl(x[7] + x[6], 13);   x[5] ^= rotl(x[4] + x[7], 18);
            x[11] ^= rotl(x[10] + x[9], 7);  x[8] ^= rotl(x[11] + x[10], 9);
            x[9] ^= rotl(x[8] + x[11], 13);  x[10] ^= rotl(x[9] + x[8], 18);
            x[12] ^= rotl(x[15] + x[14], 7); x[13] ^= rotl(x[12] + x[15], 9);
            x[14] ^= rotl(x[13] + x[12], 13); x[15] ^= rotl(x[14] + x[13], 18);
        }
        for (int i = 0; i < 16; i++) {
            b[off + i] += x[i];
        }
    }

    /**
     * BlockMix: блок из 2r кусков по 64 байта. Каждый кусок XOR предыдущего результата,
     * Salsa20/8; результаты раскладываются: чётные в первую половину, нечётные во вторую.
     */
    static void blockMix(int[] in, int[] out, int r, int[] t, int[] x) {
        System.arraycopy(in, (2 * r - 1) * 16, t, 0, 16);
        for (int i = 0; i < 2 * r; i++) {
            for (int k = 0; k < 16; k++) {
                t[k] ^= in[i * 16 + k];
            }
            salsa8(t, 0, x);
            int dst = (i / 2 + (i & 1) * r) * 16;
            System.arraycopy(t, 0, out, dst, 16);
        }
    }

    /** ROMix: N раз записать состояние в память, потом N раз читать из случайных мест. */
    static void roMix(int[] b, int r, int n) {
        int words = 32 * r;
        int[] v = new int[words * n];               // вот она, «дорогая память»
        int[] y = new int[words];
        int[] t = new int[16];
        int[] x = new int[16];
        for (int i = 0; i < n; i++) {
            System.arraycopy(b, 0, v, i * words, words);
            blockMix(b, y, r, t, x);
            System.arraycopy(y, 0, b, 0, words);
        }
        for (int i = 0; i < n; i++) {
            int j = b[(2 * r - 1) * 16] & (n - 1);  // Integerify: первое слово последнего куска
            for (int k = 0; k < words; k++) {
                b[k] ^= v[j * words + k];
            }
            blockMix(b, y, r, t, x);
            System.arraycopy(y, 0, b, 0, words);
        }
    }

    /** n - степень двойки. */
    public static byte[] derive(byte[] pwd, byte[] salt, int n, int r, int p, int dkLen) {
        if (n < 2 || (n & (n - 1)) != 0) {
            throw new IllegalArgumentException("N - степень двойки");
        }
        byte[] b = Kdf.pbkdf2(pwd, salt, 1, p * 128 * r);
        int words = 32 * r;
        int[] blk = new int[words];
        for (int i = 0; i < p; i++) {
            for (int k = 0; k < words; k++) {
                int o = i * 128 * r + 4 * k;
                blk[k] = (b[o] & 0xFF) | (b[o + 1] & 0xFF) << 8 | (b[o + 2] & 0xFF) << 16 | b[o + 3] << 24;
            }
            roMix(blk, r, n);
            for (int k = 0; k < words; k++) {
                int o = i * 128 * r + 4 * k;
                b[o] = (byte) blk[k];
                b[o + 1] = (byte) (blk[k] >>> 8);
                b[o + 2] = (byte) (blk[k] >>> 16);
                b[o + 3] = (byte) (blk[k] >>> 24);
            }
        }
        return Kdf.pbkdf2(pwd, b, 1, dkLen);
    }
}
