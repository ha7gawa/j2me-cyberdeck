package sprav;

/**
 * Argon2 версии 0x13 (RFC 9106): d, i и id. Память - блоки по 1 КиБ (128 слов),
 * разбитые на p дорожек (lanes) и 4 отрезка (slices). Код из главы «Пароли: scrypt и Argon2».
 */
public final class Argon2 {

    public static final int D = 0;
    public static final int I = 1;
    public static final int ID = 2;

    private static final int SL = 4;            // отрезков на проход

    private final int type;
    private final int lanes;
    private final int passes;
    private final int q;                        // блоков в дорожке
    private final int segLen;                   // блоков в отрезке
    private final int mPrime;                   // всего блоков
    private final long[][] mem;
    private final long[] r = new long[128];
    private final long[] z = new long[128];

    private Argon2(int type, int memKiB, int passes, int lanes) {
        this.type = type;
        this.lanes = lanes;
        this.passes = passes;
        mPrime = 4 * lanes * (memKiB / (4 * lanes));
        q = mPrime / lanes;
        segLen = q / SL;
        mem = new long[mPrime][];
        for (int i = 0; i < mPrime; i++) {
            mem[i] = new long[128];
        }
    }

    // ---------- хеши ----------

    private static byte[] le32(int x) {
        return new byte[] {(byte) x, (byte) (x >>> 8), (byte) (x >>> 16), (byte) (x >>> 24)};
    }

    /** H' - хеш переменной длины из цепочки BLAKE2b. */
    static byte[] hPrime(byte[] in, int outLen) {
        if (outLen <= 64) {
            Blake2b b = new Blake2b(outLen);
            b.updateInt(outLen);
            b.update(in, 0, in.length);
            return b.digest();
        }
        byte[] out = new byte[outLen];
        Blake2b b = new Blake2b(64);
        b.updateInt(outLen);
        b.update(in, 0, in.length);
        byte[] v = b.digest();
        int r = (outLen + 31) / 32 - 2;
        int o = 0;
        System.arraycopy(v, 0, out, o, 32);         // от каждого звена - первая половина
        o += 32;
        for (int i = 2; i <= r; i++) {
            v = Blake2b.hash(v, 64);
            System.arraycopy(v, 0, out, o, 32);
            o += 32;
        }
        v = Blake2b.hash(v, outLen - 32 * r);       // последнее звено - целиком
        System.arraycopy(v, 0, out, o, v.length);
        return out;
    }

    // ---------- функция сжатия ----------

    private static long rotr(long x, int n) {
        return (x >>> n) | (x << (64 - n));
    }

    /** BlaMka: a + b + 2 * lo(a) * lo(b) - умножение мешает подобрать железо дешевле. */
    private static long fBla(long a, long b) {
        return a + b + 2 * (a & 0xFFFFFFFFL) * (b & 0xFFFFFFFFL);
    }

    private static void gb(long[] v, int a, int b, int c, int d) {
        v[a] = fBla(v[a], v[b]);
        v[d] = rotr(v[d] ^ v[a], 32);
        v[c] = fBla(v[c], v[d]);
        v[b] = rotr(v[b] ^ v[c], 24);
        v[a] = fBla(v[a], v[b]);
        v[d] = rotr(v[d] ^ v[a], 16);
        v[c] = fBla(v[c], v[d]);
        v[b] = rotr(v[b] ^ v[c], 63);
    }

    /** Перестановка P над 16 словами v[idx[0..15]]. */
    private static void perm(long[] w, int[] idx, long[] t) {
        for (int i = 0; i < 16; i++) {
            t[i] = w[idx[i]];
        }
        gb(t, 0, 4, 8, 12);
        gb(t, 1, 5, 9, 13);
        gb(t, 2, 6, 10, 14);
        gb(t, 3, 7, 11, 15);
        gb(t, 0, 5, 10, 15);
        gb(t, 1, 6, 11, 12);
        gb(t, 2, 7, 8, 13);
        gb(t, 3, 4, 9, 14);
        for (int i = 0; i < 16; i++) {
            w[idx[i]] = t[i];
        }
    }

    private final int[] idx = new int[16];
    private final long[] t16 = new long[16];

    /** out = G(x, y) (xor = false) или out ^= G(x, y) (xor = true). */
    private void compress(long[] x, long[] y, long[] out, boolean xor) {
        for (int i = 0; i < 128; i++) {
            r[i] = x[i] ^ y[i];
            z[i] = r[i];
        }
        for (int row = 0; row < 8; row++) {             // строки: 16 слов подряд
            for (int i = 0; i < 16; i++) {
                idx[i] = 16 * row + i;
            }
            perm(z, idx, t16);
        }
        for (int col = 0; col < 8; col++) {             // столбцы: пары слов через 16
            for (int i = 0; i < 8; i++) {
                idx[2 * i] = 2 * col + 16 * i;
                idx[2 * i + 1] = 2 * col + 16 * i + 1;
            }
            perm(z, idx, t16);
        }
        for (int i = 0; i < 128; i++) {
            long v = z[i] ^ r[i];
            out[i] = xor ? out[i] ^ v : v;
        }
    }

    private static void loadBlock(long[] blk, byte[] b) {
        for (int i = 0; i < 128; i++) {
            long w = 0;
            for (int k = 7; k >= 0; k--) {
                w = (w << 8) | (b[8 * i + k] & 0xFF);
            }
            blk[i] = w;
        }
    }

    // ---------- заполнение памяти ----------

    private final long[] zero = new long[128];
    private final long[] input = new long[128];
    private final long[] addr = new long[128];

    private void nextAddresses() {
        input[6]++;
        compress(zero, input, addr, false);
        compress(zero, addr, addr, false);
    }

    private void fillSegment(int pass, int slice, int lane) {
        boolean indep = type == I || (type == ID && pass == 0 && slice < SL / 2);
        if (indep) {
            for (int i = 0; i < 128; i++) {
                input[i] = 0;
            }
            input[0] = pass;
            input[1] = lane;
            input[2] = slice;
            input[3] = mPrime;
            input[4] = passes;
            input[5] = type;
        }
        int start = 0;
        if (pass == 0 && slice == 0) {
            start = 2;                                  // первые два блока уже есть
            if (indep) {
                nextAddresses();
            }
        }
        for (int i = start; i < segLen; i++) {
            int cur = lane * q + slice * segLen + i;
            int prev = cur % q == 0 ? cur + q - 1 : cur - 1;
            long rnd;
            if (indep) {
                if (i % 128 == 0) {
                    nextAddresses();
                }
                rnd = addr[i % 128];
            } else {
                rnd = mem[prev][0];                    // Argon2d: адрес из данных
            }
            long j1 = rnd & 0xFFFFFFFFL;
            int refLane = (int) ((rnd >>> 32) % lanes);
            if (pass == 0 && slice == 0) {
                refLane = lane;
            }
            boolean same = refLane == lane;
            // сколько блоков можно взять в ссылку
            int area;
            if (pass == 0) {
                if (same) {
                    area = slice * segLen + i - 1;
                } else {
                    area = slice * segLen + (i == 0 ? -1 : 0);
                }
            } else {
                if (same) {
                    area = q - segLen + i - 1;
                } else {
                    area = q - segLen + (i == 0 ? -1 : 0);
                }
            }
            // неравномерный выбор: чаще недавние блоки
            long x = (j1 * j1) >>> 32;
            long y = (area * x) >>> 32;
            long rel = area - 1 - y;
            int startPos = pass != 0 && slice != SL - 1 ? (slice + 1) * segLen : 0;
            int refIdx = (int) ((startPos + rel) % q);
            long[] ref = mem[refLane * q + refIdx];
            compress(mem[prev], ref, mem[cur], pass != 0);  // с v1.3 новые проходы XOR-ят
        }
    }

    /**
     * Хеш пароля. memKiB - память в КиБ (не меньше 8 * lanes), passes - проходов,
     * secret и ad могут быть null.
     */
    public static byte[] hash(int type, byte[] pwd, byte[] salt, byte[] secret, byte[] ad,
                              int memKiB, int passes, int lanes, int tagLen) {
        Argon2 a = new Argon2(type, memKiB, passes, lanes);
        if (secret == null) {
            secret = new byte[0];
        }
        if (ad == null) {
            ad = new byte[0];
        }
        Blake2b h = new Blake2b(64);
        h.updateInt(lanes);
        h.updateInt(tagLen);
        h.updateInt(memKiB);
        h.updateInt(passes);
        h.updateInt(0x13);
        h.updateInt(type);
        h.updateInt(pwd.length);
        h.update(pwd, 0, pwd.length);
        h.updateInt(salt.length);
        h.update(salt, 0, salt.length);
        h.updateInt(secret.length);
        h.update(secret, 0, secret.length);
        h.updateInt(ad.length);
        h.update(ad, 0, ad.length);
        byte[] h0 = h.digest();
        byte[] seed = new byte[72];
        System.arraycopy(h0, 0, seed, 0, 64);
        for (int l = 0; l < lanes; l++) {
            for (int k = 0; k < 2; k++) {
                System.arraycopy(le32(k), 0, seed, 64, 4);
                System.arraycopy(le32(l), 0, seed, 68, 4);
                loadBlock(a.mem[l * a.q + k], hPrime(seed, 1024));
            }
        }
        for (int p = 0; p < passes; p++) {
            for (int s = 0; s < SL; s++) {
                for (int l = 0; l < lanes; l++) {       // дорожки отрезка независимы - можно параллельно
                    a.fillSegment(p, s, l);
                }
            }
        }
        long[] c = new long[128];
        for (int l = 0; l < lanes; l++) {
            long[] last = a.mem[l * a.q + a.q - 1];
            for (int i = 0; i < 128; i++) {
                c[i] ^= last[i];
            }
        }
        byte[] cb = new byte[1024];
        for (int i = 0; i < 1024; i++) {
            cb[i] = (byte) (c[i >>> 3] >>> (8 * (i & 7)));
        }
        return hPrime(cb, tagLen);
    }
}
