// Код из глав справочника «ChaCha20 и Poly1305» и «Poly1305 и AEAD: код».
// Пример: шифрование с проверкой подлинности ChaCha20-Poly1305 (RFC 8439).
public class AEAD {
  static String hex(byte[] b, int off, int n) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < n; i++) {
      int v = b[off + i] & 0xFF;
      sb.append("0123456789abcdef".charAt(v >> 4));
      sb.append("0123456789abcdef".charAt(v & 15));
    }
    return sb.toString();
  }

  public static void main(String[] args) throws Exception {
    byte[] key = new byte[32];
    for (int i = 0; i < 32; i++) key[i] = (byte) i;
    byte[] nonce = {7, 0, 0, 0, 0x40, 0x41, 0x42, 0x43,
                    0x44, 0x45, 0x46, 0x47};
    byte[] aad = "Nokia 3109".getBytes("UTF-8");
    byte[] pt = "Привет, справочник!".getBytes("UTF-8");
    byte[] sealed = ChaChaPoly.seal(key, nonce, aad, pt);
    String tag = hex(sealed, sealed.length - 16, 16);
    System.out.println("тег: " + tag);
    System.out.println(tag.equals("077284aad55e1c3112f74191a5a644f4")
      ? "совпадает с эталоном" : "ОШИБКА");
    byte[] back = ChaChaPoly.open(key, nonce, aad, sealed);
    System.out.println("расшифровано: " + new String(back, "UTF-8"));
    sealed[3] ^= 1;
    System.out.println(ChaChaPoly.open(key, nonce, aad, sealed) == null
      ? "подделка отвергнута" : "ПОДДЕЛКА ПРОШЛА");
  }
}

/**
 * ChaCha20 по RFC 8439 (32-битный счётчик, 96-битный nonce).
 * Этот же код приведён в главе «ChaCha20 и Poly1305».
 * Только int, сложение, XOR и циклические сдвиги: работает
 * на CLDC 1.1 без таблиц и без ветвлений по секретам.
 */
final class ChaCha20 {

    private ChaCha20() {
    }

    // Циклический сдвиг влево. В Java обязательно >>>,
    // иначе знаковый сдвиг размножит старший бит.
    static int rotl(int v, int n) {
        return (v << n) | (v >>> (32 - n));
    }

    // Четвертьраунд: a += b; d ^= a; d <<<= 16 и т.д.
    static void qr(int[] x, int a, int b, int c, int d) {
        x[a] += x[b]; x[d] = rotl(x[d] ^ x[a], 16);
        x[c] += x[d]; x[b] = rotl(x[b] ^ x[c], 12);
        x[a] += x[b]; x[d] = rotl(x[d] ^ x[a], 8);
        x[c] += x[d]; x[b] = rotl(x[b] ^ x[c], 7);
    }

    // 4 байта little-endian -> int. & 0xff убирает знак байта.
    static int le32(byte[] b, int o) {
        return (b[o] & 0xff)
             | ((b[o + 1] & 0xff) << 8)
             | ((b[o + 2] & 0xff) << 16)
             | ((b[o + 3] & 0xff) << 24);
    }

    static void st32(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >>> 8);
        b[o + 2] = (byte) (v >>> 16);
        b[o + 3] = (byte) (v >>> 24);
    }

    /** Один блок ключевого потока: 64 байта в out. */
    public static void block(byte[] key, int counter,
                             byte[] nonce, byte[] out) {
        int[] s = new int[16];
        s[0] = 0x61707865; // "expa"
        s[1] = 0x3320646e; // "nd 3"
        s[2] = 0x79622d32; // "2-by"
        s[3] = 0x6b206574; // "te k"
        for (int i = 0; i < 8; i++) {
            s[4 + i] = le32(key, 4 * i);
        }
        s[12] = counter;
        s[13] = le32(nonce, 0);
        s[14] = le32(nonce, 4);
        s[15] = le32(nonce, 8);

        int[] x = new int[16];
        System.arraycopy(s, 0, x, 0, 16);
        for (int i = 0; i < 10; i++) { // 10 двойных = 20 раундов
            qr(x, 0, 4, 8, 12);  // столбцы
            qr(x, 1, 5, 9, 13);
            qr(x, 2, 6, 10, 14);
            qr(x, 3, 7, 11, 15);
            qr(x, 0, 5, 10, 15); // диагонали
            qr(x, 1, 6, 11, 12);
            qr(x, 2, 7, 8, 13);
            qr(x, 3, 4, 9, 14);
        }
        for (int i = 0; i < 16; i++) {
            // Прибавить исходное состояние: без этого
            // функция обратима и поток выдаёт ключ.
            st32(out, 4 * i, x[i] + s[i]);
        }
    }

    /** Шифрует/расшифровывает data[off..off+len) на месте. */
    public static void xor(byte[] key, int counter, byte[] nonce,
                           byte[] data, int off, int len) {
        byte[] ks = new byte[64];
        while (len > 0) {
            block(key, counter, nonce, ks);
            counter++;
            int n = len < 64 ? len : 64;
            for (int i = 0; i < n; i++) {
                data[off + i] ^= ks[i];
            }
            off += n;
            len -= n;
        }
    }
}

/**
 * Poly1305 (RFC 8439) без BigInteger: число по модулю 2^130 - 5 хранится
 * в пяти частях по 26 бит (h0..h4). Произведения 26 x 26 бит
 * и их суммы помещаются в long. Код из главы «Poly1305: код».
 */
final class Poly1305 {

    private static final int M26 = 0x3ffffff;

    // r после обнуления части битов (clamping), по 26 бит
    private final int r0, r1, r2, r3, r4;
    // 5 * r: 2^130 = 5 (mod p), поэтому переполнение умножается на 5
    private final int s1, s2, s3, s4;
    // s - вторая половина ключа, прибавляется в конце
    private final int pad0, pad1, pad2, pad3;
    // аккумулятор
    private int h0, h1, h2, h3, h4;
    private final byte[] buf = new byte[16];
    private int bufLen;

    public Poly1305(byte[] key, int off) {
        int t0 = le32(key, off);
        int t1 = le32(key, off + 4);
        int t2 = le32(key, off + 8);
        int t3 = le32(key, off + 12);
        // r &= 0x0ffffffc0ffffffc0ffffffc0fffffff, сразу разложено на 26-битные части
        r0 = t0 & 0x3ffffff;
        r1 = ((t0 >>> 26) | (t1 << 6)) & 0x3ffff03;
        r2 = ((t1 >>> 20) | (t2 << 12)) & 0x3ffc0ff;
        r3 = ((t2 >>> 14) | (t3 << 18)) & 0x3f03fff;
        r4 = (t3 >>> 8) & 0x00fffff;
        s1 = r1 * 5;
        s2 = r2 * 5;
        s3 = r3 * 5;
        s4 = r4 * 5;
        pad0 = le32(key, off + 16);
        pad1 = le32(key, off + 20);
        pad2 = le32(key, off + 24);
        pad3 = le32(key, off + 28);
    }

    static int le32(byte[] b, int o) {
        return (b[o] & 0xFF) | (b[o + 1] & 0xFF) << 8 | (b[o + 2] & 0xFF) << 16 | (b[o + 3] & 0xFF) << 24;
    }

    static void st32(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >>> 8);
        b[o + 2] = (byte) (v >>> 16);
        b[o + 3] = (byte) (v >>> 24);
    }

    /** Один блок 16 байт. hibit = 1 << 24 для полного блока (это байт 0x01 сверху). */
    private void block(byte[] m, int o, int hibit) {
        h0 += le32(m, o) & M26;
        h1 += (le32(m, o + 3) >>> 2) & M26;
        h2 += (le32(m, o + 6) >>> 4) & M26;
        h3 += (le32(m, o + 9) >>> 6) & M26;
        h4 += (le32(m, o + 12) >>> 8) | hibit;

        long d0 = (long) h0 * r0 + (long) h1 * s4 + (long) h2 * s3 + (long) h3 * s2 + (long) h4 * s1;
        long d1 = (long) h0 * r1 + (long) h1 * r0 + (long) h2 * s4 + (long) h3 * s3 + (long) h4 * s2;
        long d2 = (long) h0 * r2 + (long) h1 * r1 + (long) h2 * r0 + (long) h3 * s4 + (long) h4 * s3;
        long d3 = (long) h0 * r3 + (long) h1 * r2 + (long) h2 * r1 + (long) h3 * r0 + (long) h4 * s4;
        long d4 = (long) h0 * r4 + (long) h1 * r3 + (long) h2 * r2 + (long) h3 * r1 + (long) h4 * r0;

        // переносы: каждая часть снова 26 бит
        long c = d0 >>> 26;
        h0 = (int) d0 & M26;
        d1 += c;
        c = d1 >>> 26;
        h1 = (int) d1 & M26;
        d2 += c;
        c = d2 >>> 26;
        h2 = (int) d2 & M26;
        d3 += c;
        c = d3 >>> 26;
        h3 = (int) d3 & M26;
        d4 += c;
        c = d4 >>> 26;
        h4 = (int) d4 & M26;
        h0 += (int) c * 5;          // то, что вышло за 2^130, возвращается умноженным на 5
        h1 += h0 >>> 26;
        h0 &= M26;
    }

    public void update(byte[] m, int off, int len) {
        if (bufLen > 0) {
            int n = Math.min(16 - bufLen, len);
            System.arraycopy(m, off, buf, bufLen, n);
            bufLen += n;
            off += n;
            len -= n;
            if (bufLen < 16) {
                return;
            }
            block(buf, 0, 1 << 24);
            bufLen = 0;
        }
        while (len >= 16) {
            block(m, off, 1 << 24);
            off += 16;
            len -= 16;
        }
        System.arraycopy(m, off, buf, 0, len);
        bufLen = len;
    }

    /** Тег 16 байт в out[off..off+15]. Объект после этого не использовать. */
    public void finish(byte[] out, int off) {
        if (bufLen > 0) {
            // последний неполный блок: байт 0x01 после данных, дальше нули
            buf[bufLen] = 1;
            for (int i = bufLen + 1; i < 16; i++) {
                buf[i] = 0;
            }
            block(buf, 0, 0);
        }
        // полный перенос
        int c = h1 >>> 26;
        h1 &= M26;
        h2 += c;
        c = h2 >>> 26;
        h2 &= M26;
        h3 += c;
        c = h3 >>> 26;
        h3 &= M26;
        h4 += c;
        c = h4 >>> 26;
        h4 &= M26;
        h0 += c * 5;
        c = h0 >>> 26;
        h0 &= M26;
        h1 += c;

        // g = h + 5 - 2^130; если g >= 0, то h >= p и ответ g. Выбор без ветвлений.
        int g0 = h0 + 5;
        c = g0 >>> 26;
        g0 &= M26;
        int g1 = h1 + c;
        c = g1 >>> 26;
        g1 &= M26;
        int g2 = h2 + c;
        c = g2 >>> 26;
        g2 &= M26;
        int g3 = h3 + c;
        c = g3 >>> 26;
        g3 &= M26;
        int g4 = h4 + c - (1 << 26);
        int mask = (g4 >>> 31) - 1;     // все единицы, если g4 >= 0
        h0 = (h0 & ~mask) | (g0 & mask);
        h1 = (h1 & ~mask) | (g1 & mask);
        h2 = (h2 & ~mask) | (g2 & mask);
        h3 = (h3 & ~mask) | (g3 & mask);
        h4 = (h4 & ~mask) | (g4 & mask);

        // h mod 2^128 в четыре слова по 32 бита
        int w0 = h0 | (h1 << 26);
        int w1 = (h1 >>> 6) | (h2 << 20);
        int w2 = (h2 >>> 12) | (h3 << 14);
        int w3 = (h3 >>> 18) | (h4 << 8);

        // tag = (h + s) mod 2^128
        long f = (w0 & 0xFFFFFFFFL) + (pad0 & 0xFFFFFFFFL);
        st32(out, off, (int) f);
        f = (w1 & 0xFFFFFFFFL) + (pad1 & 0xFFFFFFFFL) + (f >>> 32);
        st32(out, off + 4, (int) f);
        f = (w2 & 0xFFFFFFFFL) + (pad2 & 0xFFFFFFFFL) + (f >>> 32);
        st32(out, off + 8, (int) f);
        f = (w3 & 0xFFFFFFFFL) + (pad3 & 0xFFFFFFFFL) + (f >>> 32);
        st32(out, off + 12, (int) f);
    }

    /** Тег для сообщения целиком. */
    public static byte[] mac(byte[] key, byte[] msg, int off, int len) {
        Poly1305 p = new Poly1305(key, 0);
        p.update(msg, off, len);
        byte[] tag = new byte[16];
        p.finish(tag, 0);
        return tag;
    }

    /** Сравнение тегов за постоянное время: без раннего выхода по первому отличию. */
    public static boolean equal(byte[] a, int ao, byte[] b, int bo, int len) {
        int d = 0;
        for (int i = 0; i < len; i++) {
            d |= a[ao + i] ^ b[bo + i];
        }
        return d == 0;
    }
}

/**
 * AEAD_CHACHA20_POLY1305 (RFC 8439, раздел 2.8).
 * seal: шифртекст и тег 16 байт в конце. open: текст или null, если тег неверен.
 */
final class ChaChaPoly {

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
