package sprav;

/**
 * Режимы ГОСТ для Кузнечика и Магмы:
 * - имитовставка (MAC) по ГОСТ Р 34.13-2015, раздел 5.6 - это CMAC;
 * - MGM (RFC 9058) - российский режим AEAD, его использует TLS 1.3 с ГОСТ (RFC 9367).
 * Код из главы «Имитовставка ГОСТ и режим MGM».
 */
public final class GostModes {

    /** Блочный шифр: n = 16 (Кузнечик) или 8 (Магма) байт. */
    public abstract static class Cipher {
        public final int n;

        Cipher(int n) {
            this.n = n;
        }

        public abstract void encrypt(byte[] in, byte[] out);
    }

    public static Cipher kuznechik(byte[] key) {
        final byte[][] k = Kuznechik.expand(key);
        return new Cipher(16) {
            public void encrypt(byte[] in, byte[] out) {
                Kuznechik.encrypt(k, in, out);
            }
        };
    }

    public static Cipher magma(byte[] key) {
        final int[] k = Magma.expand(key);
        return new Cipher(8) {
            public void encrypt(byte[] in, byte[] out) {
                Magma.encrypt(k, in, out);
            }
        };
    }

    /** Константа приведения: x^128 + x^7 + x^2 + x + 1 -> 0x87, x^64 + x^4 + x^3 + x + 1 -> 0x1B. */
    private static int poly(int n) {
        return n == 16 ? 0x87 : 0x1B;
    }

    /** a = a * x в GF(2^(8n)): сдвиг влево на бит, при переполнении XOR константы. Без ветвлений. */
    static void dbl(byte[] a) {
        int n = a.length;
        int top = (a[0] & 0xFF) >>> 7;
        for (int i = 0; i < n - 1; i++) {
            a[i] = (byte) ((a[i] << 1) | ((a[i + 1] & 0xFF) >>> 7));
        }
        a[n - 1] = (byte) ((a[n - 1] << 1) ^ (poly(n) & -top));
    }

    // ---------- имитовставка ----------

    /** MAC длиной s байт (s <= n). */
    public static byte[] mac(Cipher c, byte[] m, int s) {
        int n = c.n;
        byte[] k1 = new byte[n];
        c.encrypt(new byte[n], k1);         // R = E(0)
        dbl(k1);                            // K1 = R * x
        byte[] k2 = new byte[n];
        System.arraycopy(k1, 0, k2, 0, n);
        dbl(k2);                            // K2 = K1 * x
        byte[] st = new byte[n];
        int blocks = m.length == 0 ? 1 : (m.length + n - 1) / n;
        for (int b = 0; b < blocks; b++) {
            int off = b * n;
            int len = Math.min(n, m.length - off);
            for (int i = 0; i < len; i++) {
                st[i] ^= m[off + i];
            }
            if (b == blocks - 1) {
                if (len == n) {
                    for (int i = 0; i < n; i++) {
                        st[i] ^= k1[i];     // полный последний блок
                    }
                } else {
                    st[len] ^= (byte) 0x80; // дополнение 1 0...0
                    for (int i = 0; i < n; i++) {
                        st[i] ^= k2[i];
                    }
                }
            }
            c.encrypt(st, st);
        }
        byte[] t = new byte[s];
        System.arraycopy(st, 0, t, 0, s);
        return t;
    }

    // ---------- MGM ----------

    /** z ^= x * y в GF(2^(8n)), старший бит первого байта - старший коэффициент. */
    static void mulAdd(byte[] z, byte[] x, byte[] y) {
        int n = x.length;
        byte[] acc = new byte[n];
        for (int i = 0; i < n; i++) {
            for (int bit = 7; bit >= 0; bit--) {
                dbl(acc);                                   // Горнер: acc = acc * w + y_k * x
                int mask = -((y[i] >>> bit) & 1);
                for (int k = 0; k < n; k++) {
                    acc[k] ^= x[k] & mask;
                }
            }
        }
        for (int k = 0; k < n; k++) {
            z[k] ^= acc[k];
        }
    }

    /** +1 по модулю 2^(4n) к половине блока: левой (from = 0) или правой (from = n/2). */
    static void incr(byte[] a, int from) {
        for (int i = from + a.length / 2 - 1; i >= from; i--) {
            a[i]++;
            if (a[i] != 0) {
                break;
            }
        }
    }

    /**
     * Общая часть шифрования и проверки. data - открытый текст (enc) или шифртекст,
     * результат XOR-ится на месте. Возвращает полный тег (n байт) до усечения.
     */
    private static byte[] mgm(Cipher c, byte[] icn, byte[] a, byte[] data, boolean enc) {
        int n = c.n;
        byte[] y = new byte[n];
        byte[] z = new byte[n];
        byte[] t = new byte[n];
        System.arraycopy(icn, 0, t, 0, n);
        t[0] &= 0x7F;
        c.encrypt(t, y);                    // Y1 = E(0 || ICN)
        t[0] |= (byte) 0x80;
        c.encrypt(t, z);                    // Z1 = E(1 || ICN)
        byte[] ks = new byte[n];
        byte[] h = new byte[n];
        byte[] sum = new byte[n];
        byte[] blk = new byte[n];
        // шифрование нужно до подсчёта тега, если шифруем, и после, если расшифровываем
        if (!enc) {
            sum = tagSum(c, z, a, data, h, blk);
        }
        for (int off = 0; off < data.length; off += n) {
            c.encrypt(y, ks);
            int len = Math.min(n, data.length - off);
            for (int i = 0; i < len; i++) {
                data[off + i] ^= ks[i];
            }
            incr(y, n / 2);                 // Y_{i+1} = incr_r(Y_i)
        }
        if (enc) {
            sum = tagSum(c, z, a, data, h, blk);
        }
        byte[] tag = new byte[n];
        c.encrypt(sum, tag);
        return tag;
    }

    /** sum = XOR H_i * блок по A, потом по C, потом H * (len(A) || len(C)). */
    private static byte[] tagSum(Cipher c, byte[] z, byte[] a, byte[] ct, byte[] h, byte[] blk) {
        int n = c.n;
        byte[] sum = new byte[n];
        byte[][] parts = {a, ct};
        for (int p = 0; p < 2; p++) {
            byte[] d = parts[p];
            for (int off = 0; off < d.length; off += n) {
                int len = Math.min(n, d.length - off);
                for (int i = 0; i < n; i++) {
                    blk[i] = i < len ? d[off + i] : 0;
                }
                c.encrypt(z, h);            // H_i = E(Z_i)
                mulAdd(sum, h, blk);
                incr(z, 0);                 // Z_{i+1} = incr_l(Z_i)
            }
        }
        // длины в битах, по n/2 байт каждая
        for (int i = 0; i < n; i++) {
            blk[i] = 0;
        }
        long la = (long) a.length * 8;
        long lc = (long) ct.length * 8;
        for (int i = 0; i < n / 2 && i < 8; i++) {
            blk[n / 2 - 1 - i] = (byte) (la >>> (8 * i));
            blk[n - 1 - i] = (byte) (lc >>> (8 * i));
        }
        c.encrypt(z, h);
        mulAdd(sum, h, blk);
        return sum;
    }

    /** Шифртекст || тег длиной s байт. */
    public static byte[] mgmSeal(Cipher c, byte[] icn, byte[] a, byte[] p, int s) {
        byte[] out = new byte[p.length + s];
        byte[] d = new byte[p.length];
        System.arraycopy(p, 0, d, 0, p.length);
        byte[] tag = mgm(c, icn, a, d, true);
        System.arraycopy(d, 0, out, 0, d.length);
        System.arraycopy(tag, 0, out, d.length, s);
        return out;
    }

    /** Открытый текст или null, если тег не сошёлся. */
    public static byte[] mgmOpen(Cipher c, byte[] icn, byte[] a, byte[] sealed, int s) {
        if (sealed.length < s) {
            return null;
        }
        byte[] d = new byte[sealed.length - s];
        System.arraycopy(sealed, 0, d, 0, d.length);
        byte[] tag = mgm(c, icn, a, d, false);
        if (!Poly1305.equal(tag, 0, sealed, d.length, s)) {
            return null;
        }
        return d;
    }
}
