package sprav;

/**
 * Распаковка deflate (RFC 1951) и обёртки zlib (RFC 1950). В CLDC нет java.util.zip.
 * Устроено как puff.c Марка Адлера: канонические коды Хаффмана, разбор по битам.
 */
final class Inflate {

    private final byte[] in;
    private int pos;
    private int bitBuf;
    private int bitCnt;
    private byte[] out = new byte[4096];
    private int outLen;

    private Inflate(byte[] in, int off) {
        this.in = in;
        this.pos = off;
    }

    /** Данные zlib: 2 байта заголовка, поток deflate, 4 байта Adler-32. */
    static byte[] zlib(byte[] data) {
        if (data.length < 6 || ((data[0] & 0x0F) != 8) || (((data[0] & 0xFF) << 8 | (data[1] & 0xFF)) % 31) != 0) {
            throw new IllegalArgumentException("не zlib");
        }
        if ((data[1] & 0x20) != 0) {
            throw new IllegalArgumentException("zlib со словарём не поддерживается");
        }
        Inflate f = new Inflate(data, 2);
        f.run();
        byte[] r = new byte[f.outLen];
        System.arraycopy(f.out, 0, r, 0, f.outLen);
        int p = f.pos;                                     // после run() - выровнено на байт
        if (p + 4 > data.length) {
            throw new IllegalArgumentException("нет Adler-32");
        }
        int want = (data[p] & 0xFF) << 24 | (data[p + 1] & 0xFF) << 16 | (data[p + 2] & 0xFF) << 8 | (data[p + 3] & 0xFF);
        if (adler32(r) != want) {
            throw new IllegalArgumentException("Adler-32 не сошёлся");
        }
        return r;
    }

    static int adler32(byte[] d) {
        int a = 1;
        int b = 0;
        for (int i = 0; i < d.length; i++) {
            a = (a + (d[i] & 0xFF)) % 65521;
            b = (b + a) % 65521;
        }
        return (b << 16) | a;
    }

    private int bits(int need) {
        int val = bitBuf;
        while (bitCnt < need) {
            if (pos >= in.length) {
                throw new IllegalArgumentException("данные кончились");
            }
            val |= (in[pos++] & 0xFF) << bitCnt;
            bitCnt += 8;
        }
        bitBuf = val >>> need;
        bitCnt -= need;
        return val & ((1 << need) - 1);
    }

    private void put(int b) {
        if (outLen == out.length) {
            byte[] t = new byte[out.length * 2];
            System.arraycopy(out, 0, t, 0, outLen);
            out = t;
        }
        out[outLen++] = (byte) b;
    }

    private void run() {
        int last;
        do {
            last = bits(1);
            int type = bits(2);
            if (type == 0) {
                stored();
            } else if (type == 1) {
                codes(FIX_LEN, FIX_DIST);
            } else if (type == 2) {
                dynamic();
            } else {
                throw new IllegalArgumentException("плохой тип блока");
            }
        } while (last == 0);
        bitBuf = 0;                                        // остаток бит - выравнивание
        bitCnt = 0;
    }

    private void stored() {
        bitBuf = 0;
        bitCnt = 0;
        if (pos + 4 > in.length) {
            throw new IllegalArgumentException("данные кончились");
        }
        int len = (in[pos] & 0xFF) | (in[pos + 1] & 0xFF) << 8;
        int nlen = (in[pos + 2] & 0xFF) | (in[pos + 3] & 0xFF) << 8;
        pos += 4;
        if (len != (~nlen & 0xFFFF) || pos + len > in.length) {
            throw new IllegalArgumentException("плохой несжатый блок");
        }
        for (int i = 0; i < len; i++) {
            put(in[pos++] & 0xFF);
        }
    }

    /** Код Хаффмана: count[длина] - сколько кодов такой длины, symbol - символы по порядку кодов. */
    private static final class Huff {
        final short[] count = new short[16];
        final short[] symbol;

        Huff(int n) {
            symbol = new short[n];
        }
    }

    /** Построить канонический код по длинам. Возвращает 0, если код полный или допустимо неполный. */
    private static int build(Huff h, int[] length, int off, int n) {
        for (int i = 0; i < 16; i++) {
            h.count[i] = 0;
        }
        for (int s = 0; s < n; s++) {
            h.count[length[off + s]]++;
        }
        if (h.count[0] == n) {
            return 0;
        }
        int left = 1;
        for (int len = 1; len < 16; len++) {
            left <<= 1;
            left -= h.count[len];
            if (left < 0) {
                return left;                               // слишком много кодов - ошибка
            }
        }
        short[] offs = new short[16];
        for (int len = 1; len < 15; len++) {
            offs[len + 1] = (short) (offs[len] + h.count[len]);
        }
        for (int s = 0; s < n; s++) {
            if (length[off + s] != 0) {
                h.symbol[offs[length[off + s]]++] = (short) s;
            }
        }
        return left;
    }

    /** Прочитать один символ: биты кода идут от старшего, коды одной длины идут подряд. */
    private int decode(Huff h) {
        int code = 0;
        int first = 0;
        int index = 0;
        for (int len = 1; len < 16; len++) {
            code |= bits(1);
            int count = h.count[len];
            if (code - count < first) {
                return h.symbol[index + (code - first)];
            }
            index += count;
            first += count;
            first <<= 1;
            code <<= 1;
        }
        throw new IllegalArgumentException("плохой код Хаффмана");
    }

    private static final short[] LBASE = {3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258};
    private static final short[] LEXT = {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0};
    private static final short[] DBASE = {1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577};
    private static final short[] DEXT = {0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13};

    private void codes(Huff lencode, Huff distcode) {
        while (true) {
            int sym = decode(lencode);
            if (sym < 256) {
                put(sym);                                  // литерал
            } else if (sym == 256) {
                return;                                    // конец блока
            } else {
                sym -= 257;
                if (sym >= 29) {
                    throw new IllegalArgumentException("плохая длина");
                }
                int len = LBASE[sym] + bits(LEXT[sym]);
                int ds = decode(distcode);
                if (ds >= 30) {
                    throw new IllegalArgumentException("плохое расстояние");
                }
                int dist = DBASE[ds] + bits(DEXT[ds]);
                if (dist > outLen) {
                    throw new IllegalArgumentException("расстояние дальше начала");
                }
                for (int i = 0; i < len; i++) {            // копия может перекрываться - по байту
                    put(out[outLen - dist] & 0xFF);
                }
            }
        }
    }

    private static final Huff FIX_LEN = new Huff(288);
    private static final Huff FIX_DIST = new Huff(30);

    static {
        int[] l = new int[288];
        for (int s = 0; s < 144; s++) {
            l[s] = 8;
        }
        for (int s = 144; s < 256; s++) {
            l[s] = 9;
        }
        for (int s = 256; s < 280; s++) {
            l[s] = 7;
        }
        for (int s = 280; s < 288; s++) {
            l[s] = 8;
        }
        build(FIX_LEN, l, 0, 288);
        int[] d = new int[30];
        for (int s = 0; s < 30; s++) {
            d[s] = 5;
        }
        build(FIX_DIST, d, 0, 30);
    }

    private static final int[] ORDER = {16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15};

    private void dynamic() {
        int nlen = bits(5) + 257;
        int ndist = bits(5) + 1;
        int ncode = bits(4) + 4;
        if (nlen > 286 || ndist > 30) {
            throw new IllegalArgumentException("плохие счётчики");
        }
        int[] lengths = new int[320];
        for (int i = 0; i < ncode; i++) {
            lengths[ORDER[i]] = bits(3);
        }
        Huff lencode = new Huff(286);
        Huff distcode = new Huff(30);
        if (build(lencode, lengths, 0, 19) != 0) {
            throw new IllegalArgumentException("неполный код длин");
        }
        int index = 0;
        while (index < nlen + ndist) {
            int sym = decode(lencode);
            if (sym < 16) {
                lengths[index++] = sym;
            } else {
                int len = 0;
                int rep;
                if (sym == 16) {
                    if (index == 0) {
                        throw new IllegalArgumentException("повтор без предыдущего");
                    }
                    len = lengths[index - 1];
                    rep = 3 + bits(2);
                } else if (sym == 17) {
                    rep = 3 + bits(3);
                } else {
                    rep = 11 + bits(7);
                }
                if (index + rep > nlen + ndist) {
                    throw new IllegalArgumentException("слишком много длин");
                }
                while (rep-- > 0) {
                    lengths[index++] = len;
                }
            }
        }
        if (lengths[256] == 0) {
            throw new IllegalArgumentException("нет кода конца блока");
        }
        int err = build(lencode, lengths, 0, nlen);
        if (err < 0 || (err > 0 && nlen - lencode.count[0] != 1)) {
            throw new IllegalArgumentException("неполный код литералов");
        }
        err = build(distcode, lengths, nlen, ndist);
        if (err < 0 || (err > 0 && ndist - distcode.count[0] != 1)) {
            throw new IllegalArgumentException("неполный код расстояний");
        }
        codes(lencode, distcode);
    }
}
