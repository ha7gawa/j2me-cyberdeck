// Код из главы справочника. Проверка по тест-векторам стандарта.
/**
 * SHA-256 (FIPS 180-4) и HMAC-SHA256 (RFC 2104). Код из главы «SHA-256 и HMAC».
 * Константы H и K - дробные части корней первых простых чисел
 * (файл сгенерирован tools/gen_sha256.py, там же их вычисление).
 */
public class Sha256 {

    static final int[] H0 = {
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
        0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    };

    static final int[] K = {
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5,
        0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc,
        0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7,
        0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3,
        0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
        0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208,
        0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    };

    private final int[] h = new int[8];
    private final int[] w = new int[64];
    private final byte[] buf = new byte[64];
    private int bufLen;
    private long total;         // байт обработано

    public Sha256() {
        System.arraycopy(H0, 0, h, 0, 8);
    }

    private static int rotr(int x, int n) {
        return (x >>> n) | (x << (32 - n));
    }

    /** Сжатие одного блока 64 байта. */
    private void compress(byte[] m, int o) {
        int[] w = this.w;
        for (int t = 0; t < 16; t++) {
            int p = o + 4 * t;           // big-endian, в отличие от ChaCha20
            w[t] = (m[p] & 0xFF) << 24 | (m[p + 1] & 0xFF) << 16 | (m[p + 2] & 0xFF) << 8 | (m[p + 3] & 0xFF);
        }
        for (int t = 16; t < 64; t++) {
            int x = w[t - 15];
            int y = w[t - 2];
            int s0 = rotr(x, 7) ^ rotr(x, 18) ^ (x >>> 3);
            int s1 = rotr(y, 17) ^ rotr(y, 19) ^ (y >>> 10);
            w[t] = w[t - 16] + s0 + w[t - 7] + s1;
        }
        int a = h[0], b = h[1], c = h[2], d = h[3];
        int e = h[4], f = h[5], g = h[6], hh = h[7];
        for (int t = 0; t < 64; t++) {
            int S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            int ch = (e & f) ^ (~e & g);
            int t1 = hh + S1 + ch + K[t] + w[t];
            int S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            int maj = (a & b) ^ (a & c) ^ (b & c);
            int t2 = S0 + maj;
            hh = g;
            g = f;
            f = e;
            e = d + t1;
            d = c;
            c = b;
            b = a;
            a = t1 + t2;
        }
        h[0] += a;
        h[1] += b;
        h[2] += c;
        h[3] += d;
        h[4] += e;
        h[5] += f;
        h[6] += g;
        h[7] += hh;
    }

    public void update(byte[] m, int off, int len) {
        total += len;
        if (bufLen > 0) {
            int n = Math.min(64 - bufLen, len);
            System.arraycopy(m, off, buf, bufLen, n);
            bufLen += n;
            off += n;
            len -= n;
            if (bufLen < 64) {
                return;
            }
            compress(buf, 0);
            bufLen = 0;
        }
        while (len >= 64) {
            compress(m, off);
            off += 64;
            len -= 64;
        }
        System.arraycopy(m, off, buf, 0, len);
        bufLen = len;
    }

    /** Дополнение: байт 0x80, нули, длина в битах (64 бита big-endian). */
    public byte[] digest() {
        long bits = total * 8;
        byte[] pad = new byte[(bufLen < 56 ? 56 : 120) - bufLen + 8];
        pad[0] = (byte) 0x80;
        for (int i = 0; i < 8; i++) {
            pad[pad.length - 1 - i] = (byte) (bits >>> (8 * i));
        }
        update(pad, 0, pad.length);
        byte[] out = new byte[32];
        for (int i = 0; i < 8; i++) {
            out[4 * i] = (byte) (h[i] >>> 24);
            out[4 * i + 1] = (byte) (h[i] >>> 16);
            out[4 * i + 2] = (byte) (h[i] >>> 8);
            out[4 * i + 3] = (byte) h[i];
        }
        return out;
    }

    public static byte[] hash(byte[] m, int off, int len) {
        Sha256 s = new Sha256();
        s.update(m, off, len);
        return s.digest();
    }

    /** HMAC-SHA256: H((K ^ opad) || H((K ^ ipad) || m)). */
    public static byte[] hmac(byte[] key, byte[] m, int off, int len) {
        if (key.length > 64) {
            key = hash(key, 0, key.length);      // длинный ключ сначала хешируется
        }
        byte[] k = new byte[64];
        System.arraycopy(key, 0, k, 0, key.length);
        byte[] pad = new byte[64];
        for (int i = 0; i < 64; i++) {
            pad[i] = (byte) (k[i] ^ 0x36);
        }
        Sha256 inner = new Sha256();
        inner.update(pad, 0, 64);
        inner.update(m, off, len);
        byte[] ih = inner.digest();
        for (int i = 0; i < 64; i++) {
            pad[i] = (byte) (k[i] ^ 0x5c);
        }
        Sha256 outer = new Sha256();
        outer.update(pad, 0, 64);
        outer.update(ih, 0, 32);
        return outer.digest();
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

  public static void main(String[] args) throws Exception {
    System.out.println("SHA-256 и HMAC:");
    check("SHA-256(\"\")", hex(hash(new byte[0], 0, 0)),
      "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    byte[] abc = "abc".getBytes("UTF-8");
    check("SHA-256(\"abc\")", hex(hash(abc, 0, 3)),
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    byte[] key = new byte[20];
    for (int i = 0; i < 20; i++) key[i] = 0x0b;
    byte[] hi = "Hi There".getBytes("UTF-8");
    check("HMAC RFC 4231 #1", hex(hmac(key, hi, 0, hi.length)),
      "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7");
    byte[] big = new byte[1024];
    long t0 = System.currentTimeMillis();
    hash(big, 0, big.length);
    System.out.println("1 КБ: " + (System.currentTimeMillis() - t0) + " мс");
  }
}
