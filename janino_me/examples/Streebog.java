// Код из главы справочника. Проверка по тест-векторам стандарта.
/**
 * Стрибог: хеш-функция ГОСТ Р 34.11-2012 (RFC 6986), 512 и 256 бит.
 * Код из главы «Стрибог». Константы извлечены из текста RFC 6986
 * (файл сгенерирован tools/gen_streebog.py).
 *
 * Порядок байтов: состояние 512 бит - восемь long, слово i содержит
 * байты 8i..8i+7, младший байт первым. В RFC числа записаны старшим
 * байтом вперёд, поэтому строки оттуда надо читать задом наперёд.
 */
public class Streebog {

    /** Та же таблица pi, что у Кузнечика. */
    private static final String PI_HEX =
        "fceedd11cf6e3116fbc4fada23c5044de977f0db932e99ba1736f1bb14cd5fc1"
        + "f918655ae25cef21811c3c428b018e4f058402aee36a8fa0060bed987fd4d31f"
        + "eb342c51eac848abf22a68a2fd3aceccb5700e56080c7612bf7213479cb75d87"
        + "15a19629107b9ac7f391786f9d9eb2b13275193dff358a7e6d54c680c3bd0d57"
        + "dff524a93ea843c9d779d6f67c22b903e00fecde7a94b0bcdce828504e330a4a"
        + "a79760731e0062441ab83882649f2641ad454692275e552f8ca3a57d69d5953b"
        + "0758b34086ac1df730376be488d9e789e11b83494c3ff8fe8d53aa90cad88561"
        + "207167a42d2b095bcb9b25d0bee56c5259a674d2e6f4b4c0d166afc2394b63b6";

    /** Строки матрицы A линейного преобразования l, A[0] - для старшего бита. */
    private static final long[] A = {
        0x8e20faa72ba0b470L, 0x47107ddd9b505a38L, 0xad08b0e0c3282d1cL, 0xd8045870ef14980eL,
        0x6c022c38f90a4c07L, 0x3601161cf205268dL, 0x1b8e0b0e798c13c8L, 0x83478b07b2468764L,
        0xa011d380818e8f40L, 0x5086e740ce47c920L, 0x2843fd2067adea10L, 0x14aff010bdd87508L,
        0x0ad97808d06cb404L, 0x05e23c0468365a02L, 0x8c711e02341b2d01L, 0x46b60f011a83988eL,
        0x90dab52a387ae76fL, 0x486dd4151c3dfdb9L, 0x24b86a840e90f0d2L, 0x125c354207487869L,
        0x092e94218d243cbaL, 0x8a174a9ec8121e5dL, 0x4585254f64090fa0L, 0xaccc9ca9328a8950L,
        0x9d4df05d5f661451L, 0xc0a878a0a1330aa6L, 0x60543c50de970553L, 0x302a1e286fc58ca7L,
        0x18150f14b9ec46ddL, 0x0c84890ad27623e0L, 0x0642ca05693b9f70L, 0x0321658cba93c138L,
        0x86275df09ce8aaa8L, 0x439da0784e745554L, 0xafc0503c273aa42aL, 0xd960281e9d1d5215L,
        0xe230140fc0802984L, 0x71180a8960409a42L, 0xb60c05ca30204d21L, 0x5b068c651810a89eL,
        0x456c34887a3805b9L, 0xac361a443d1c8cd2L, 0x561b0d22900e4669L, 0x2b838811480723baL,
        0x9bcf4486248d9f5dL, 0xc3e9224312c8c1a0L, 0xeffa11af0964ee50L, 0xf97d86d98a327728L,
        0xe4fa2054a80b329cL, 0x727d102a548b194eL, 0x39b008152acb8227L, 0x9258048415eb419dL,
        0x492c024284fbaec0L, 0xaa16012142f35760L, 0x550b8e9e21f7a530L, 0xa48b474f9ef5dc18L,
        0x70a6a56e2440598eL, 0x3853dc371220a247L, 0x1ca76e95091051adL, 0x0edd37c48a08a6d8L,
        0x07e095624504536cL, 0x8d70c431ac02a736L, 0xc83862965601dd1bL, 0x641c314b2b8ee083L,
    };

    /** Итерационные константы C[1..12], байты младшим первым. */
    private static final String[] C_HEX = {
        "0745a6f2596580dd234d74cc3674760515d360a4082a42a20169679291e07c4b"
      + "fcc485758db84e7116d0452e43766a2f1f7c65c0812fcbebe9daca1eda5b08b1",
        "b79bb121700479e656cdcbd71ba2dd55caa70adbc261b55c5899d6126b17b59a"
      + "3101b5160f5ed561982b230a72eafef3d7b5700f469de34f1a2f9da98ab5a36f",
        "b20aba0af5961e9931db7a8643f4b6c209db6260373ac9c1b19e3590e40fe2d3"
      + "7b7b29b11475eaf28b1f9c525f5ef10635843d6a28fc390ac72fce2bacdc74f5",
        "2ed1e384bcbe0c22f137e893a1ea5334be0352933313b7d875d603ed822cd7a9"
      + "3f355e68ad1c729d7d3c5c337e858e48dde4715da0e148f9d26615e8b3df1fef",
        "57fe6c7cfd581760f563eaa97ea2567a161a2723b700ffdfa3f53a254717cdbf"
      + "bdff0f80d7359e354a1086161f1c157f6323a96c0c413f9a994747adac6bea4b",
        "6e7d64467a4068fa354f903672c571bfb6c6bec2661ff20ab4b79a1cb7a6facf"
      + "c68ef09ab49a7f186ca44251f9c4662dc039307a3bc3a46fd9d33a1daeae4fae",
        "93d4143a4d568688f34a3ca24c45173504054a2883694706372c822dc5ab9209"
      + "c9937a19333e47d3c987bfe6c7c69e39540924bffe86ac51ecc5aaee160ec7f4",
        "1ee702bfd40d7fa4d9a8515935c2ac362fc4a5d12b8dd16990069b92cb2b89f4"
      + "9ac4db4d3b44b4891ede369c71f8b74e41416e0c02aae703a7c9934d425b1f9b",
        "db5a238351446172602a1fcb92dc380e549c07a69a8a2b7bb1ceb2db0b440a80"
      + "84090de0b755d93c244289251b3a7d3ade5f16ecd89a4c949b223116545a8f37",
        "ed9c4598fbc7b474c3b63b15d1fa9836f452763b306c1e7a4b3369af0267e79f"
      + "0361331b8ae1ff1fdb788aff1ce74189f3f3e4b248e52a38526f0580a6debeab",
        "1b2df381cda4ca6b5dd86fc04a59a2de986e477d1dcdbaefcab948eaef711d8a"
      + "79668414218001206107abebbb6bfad894fe5a63cdc60230fb89c8efd09ecd7b",
        "20d71bf14a92bc48991bb2d9d517f4fa5228e188aaa41de786cc91189def805d"
      + "9b9f2130d41220f8771ddfbc323ca4cd7ab14904b08013d2ba3116f167e78e37",
    };

    private static final int[] PI = new int[256];
    /** T[j][b] = l(b << 8j): готовые произведения на A для байта b в позиции j. */
    private static final long[][] T = new long[8][256];
    private static final long[][] C = new long[12][8];

    static {
        for (int i = 0; i < 256; i++) {
            PI[i] = Integer.parseInt(PI_HEX.substring(2 * i, 2 * i + 2), 16);
        }
        for (int j = 0; j < 8; j++) {
            for (int b = 0; b < 256; b++) {
                long r = 0;
                for (int bit = 0; bit < 8; bit++) {
                    if ((b >>> bit & 1) != 0) {
                        r ^= A[63 - (8 * j + bit)];   // бит k слова -> строка A[63 - k]
                    }
                }
                T[j][b] = r;
            }
        }
        for (int i = 0; i < 12; i++) {
            for (int w = 0; w < 8; w++) {
                long v = 0;
                for (int k = 7; k >= 0; k--) {
                    v = (v << 8) | Integer.parseInt(C_HEX[i].substring(2 * (8 * w + k), 2 * (8 * w + k) + 2), 16);
                }
                C[i][w] = v;
            }
        }
    }

    private final int bits;
    private final long[] h = new long[8];
    private final long[] n = new long[8];
    private final long[] sigma = new long[8];
    private final byte[] buf = new byte[64];
    private int bufLen;

    /** bits = 512 или 256. */
    public Streebog(int bits) {
        this.bits = bits;
        if (bits == 256) {
            for (int i = 0; i < 8; i++) {
                h[i] = 0x0101010101010101L;    // IV = (00000001)^64
            }
        }
    }

    /**
     * LPS: замена S, перестановка P и линейное L за один проход.
     * После P слово i состоит из байтов i всех входных слов, поэтому
     * l(слово i) = XOR по j от T[j][pi(байт i слова j)].
     */
    private static void lps(long[] x, long[] out) {
        for (int i = 0; i < 8; i++) {
            int sh = 8 * i;
            out[i] = T[0][PI[(int) (x[0] >>> sh) & 0xFF]]
                   ^ T[1][PI[(int) (x[1] >>> sh) & 0xFF]]
                   ^ T[2][PI[(int) (x[2] >>> sh) & 0xFF]]
                   ^ T[3][PI[(int) (x[3] >>> sh) & 0xFF]]
                   ^ T[4][PI[(int) (x[4] >>> sh) & 0xFF]]
                   ^ T[5][PI[(int) (x[5] >>> sh) & 0xFF]]
                   ^ T[6][PI[(int) (x[6] >>> sh) & 0xFF]]
                   ^ T[7][PI[(int) (x[7] >>> sh) & 0xFF]];
        }
    }

    /** g_N(h, m) = E(LPS(h ^ N), m) ^ h ^ m. Результат пишется в h. */
    private static void g(long[] h, long[] nn, long[] m) {
        long[] k = new long[8];
        long[] s = new long[8];
        long[] t = new long[8];
        for (int i = 0; i < 8; i++) {
            t[i] = h[i] ^ nn[i];
        }
        lps(t, k);                          // K[1]
        for (int i = 0; i < 8; i++) {
            s[i] = m[i];
        }
        for (int r = 0; r < 12; r++) {
            for (int i = 0; i < 8; i++) {
                t[i] = s[i] ^ k[i];
            }
            lps(t, s);                      // LPSX[K]
            for (int i = 0; i < 8; i++) {
                t[i] = k[i] ^ C[r][i];
            }
            lps(t, k);                      // K[r+2] = LPS(K ^ C)
        }
        for (int i = 0; i < 8; i++) {
            h[i] ^= s[i] ^ k[i] ^ m[i];      // X[K13] и обратная связь
        }
    }

    /** a = a + b mod 2^512, числа как восемь беззнаковых long. */
    private static void add(long[] a, long[] b) {
        long carry = 0;
        for (int i = 0; i < 8; i++) {
            long x = a[i];
            long s = x + b[i];
            long c1 = ((x & b[i]) | ((x | b[i]) & ~s)) >>> 63;   // перенос из сложения
            long s2 = s + carry;
            long c2 = (s & ~s2) >>> 63;                            // перенос из +carry
            a[i] = s2;
            carry = c1 | c2;
        }
    }

    private static void words(byte[] b, int o, long[] out) {
        for (int i = 0; i < 8; i++) {
            long v = 0;
            for (int k = 7; k >= 0; k--) {
                v = (v << 8) | (b[o + 8 * i + k] & 0xFF);
            }
            out[i] = v;
        }
    }

    private final long[] m = new long[8];
    private final long[] block512 = {512, 0, 0, 0, 0, 0, 0, 0};

    private void compress(byte[] b, int o) {
        words(b, o, m);
        g(h, n, m);
        add(n, block512);
        add(sigma, m);
    }

    public void update(byte[] data, int off, int len) {
        if (bufLen > 0) {
            int k = Math.min(64 - bufLen, len);
            System.arraycopy(data, off, buf, bufLen, k);
            bufLen += k;
            off += k;
            len -= k;
            if (bufLen < 64) {
                return;
            }
            compress(buf, 0);
            bufLen = 0;
        }
        while (len >= 64) {
            compress(data, off);
            off += 64;
            len -= 64;
        }
        System.arraycopy(data, off, buf, 0, len);
        bufLen = len;
    }

    /** Хеш: 64 или 32 байта, младший байт первым (как в памяти, не как в RFC). */
    public byte[] digest() {
        // последний блок: данные, байт 01, нули
        byte[] last = new byte[64];
        System.arraycopy(buf, 0, last, 0, bufLen);
        last[bufLen] = 1;
        words(last, 0, m);
        g(h, n, m);
        long[] len = {8L * bufLen, 0, 0, 0, 0, 0, 0, 0};
        add(n, len);
        add(sigma, m);
        long[] zero = new long[8];
        g(h, zero, n);
        g(h, zero, sigma);
        int outBytes = bits / 8;
        int from = 64 - outBytes;           // 256 бит - старшая половина
        byte[] out = new byte[outBytes];
        for (int k = 0; k < outBytes; k++) {
            out[k] = (byte) (h[(from + k) >>> 3] >>> (8 * ((from + k) & 7)));
        }
        return out;
    }

    public static byte[] hash(int bits, byte[] data, int off, int len) {
        Streebog s = new Streebog(bits);
        s.update(data, off, len);
        return s.digest();
    }

  static String hex(byte[] b) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < b.length; i++) {
      int v = b[i] & 0xFF;
      sb.append("0123456789abcdef".charAt(v >> 4));
      sb.append("0123456789abcdef".charAt(v & 15));
    }
    return sb.toString();
  }

  static byte[] unhex(String s) {
    byte[] b = new byte[s.length() / 2];
    for (int i = 0; i < b.length; i++)
      b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
    return b;
  }

  static void check(String what, String got, String want) {
    System.out.println(what + ": " + (got.equals(want) ? "OK" : "ОШИБКА " + got));
  }

  public static void main(String[] args) {
    // пример 1 из RFC 6986: 63 цифры; хеши в порядке байтов памяти
    byte[] m = new byte[63];
    for (int i = 0; i < 63; i++) m[i] = (byte) ('0' + i % 10);
    System.out.println("Стрибог, RFC 6986:");
    check("256 бит", hex(hash(256, m, 0, 63)),
      "9d151eefd8590b89daa6ba6cb74af9275dd051026bb149a452fd84e5e57b5500");
    check("512 бит", hex(hash(512, m, 0, 63)),
      "1b54d01a4af5b9d5cc3d86d68d285462b19abc2475222f35c085122be4ba1ffa"
      + "00ad30f8767b3a82384c6574f024c311e2a481332b08ef7f41797891c1646f48");
    long t0 = System.currentTimeMillis();
    hash(256, new byte[128], 0, 128);
    System.out.println("128 байт: " + (System.currentTimeMillis() - t0) + " мс");
  }
}
