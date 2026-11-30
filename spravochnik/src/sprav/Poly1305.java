package sprav;

/**
 * Poly1305 (RFC 8439) без BigInteger: число по модулю 2^130 - 5 хранится
 * в пяти частях по 26 бит (h0..h4). Произведения 26 x 26 бит
 * и их суммы помещаются в long. Код из главы «Poly1305: код».
 */
public final class Poly1305 {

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
