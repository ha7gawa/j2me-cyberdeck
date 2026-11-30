package sprav;

/**
 * Подпись Ed25519 (RFC 8032). Код из главы «Подписи Ed25519».
 *
 * Кривая Эдвардса -x^2 + y^2 = 1 + d*x^2*y^2 над GF(2^255 - 19) - та же
 * Curve25519 в другой форме. Арифметика поля - из X25519. Точка хранится
 * в расширенных координатах (X:Y:Z:T): x = X/Z, y = Y/Z, x*y = T/Z.
 * Скаляры по модулю порядка группы L считаются через BigNat.Mod.
 */
public final class Ed25519 {

    /** d = -121665/121666 mod p, sqrt(-1) mod p, базовая точка (y = 4/5) - little-endian. */
    private static final String D_HEX = "a3785913ca4deb75abd841414d0a700098e879777940c78c73fe6f2bee6c0352";
    private static final String I_HEX = "b0a00e4a271beec478e42fad0618432fa7d7fb3d99004d2b0bdfc14f8024832b";
    private static final String B_HEX = "5866666666666666666666666666666666666666666666666666666666666666";
    /** L = 2^252 + 27742317777372353535851937790883648493, big-endian. */
    private static final String L_HEX = "1000000000000000000000000000000014def9dea2f79cd65812631a5cf5d3ed";

    private final X25519 f = new X25519();     // умножение поля с рабочим массивом
    private final long[] d = new long[16];
    private final long[] d2 = new long[16];
    private final long[] sqrtM1 = new long[16];
    private final long[][] base;
    private final BigNat.Mod modL;
    private final int[] lInt;

    private Ed25519() {
        X25519.unpack(d, rev(Hex.unhex(D_HEX), false));
        X25519.add(d2, d, d);
        X25519.unpack(sqrtM1, rev(Hex.unhex(I_HEX), false));
        base = decode(Hex.unhex(B_HEX));
        lInt = BigNat.fromBytes(Hex.unhex(L_HEX), 8);
        modL = new BigNat.Mod(lInt);
    }

    private static Ed25519 instance;

    static synchronized Ed25519 get() {
        if (instance == null) {
            instance = new Ed25519();
        }
        return instance;
    }

    /** Копия массива; reverse = true - в обратном порядке байтов. */
    static byte[] rev(byte[] b, boolean reverse) {
        byte[] r = new byte[b.length];
        for (int i = 0; i < b.length; i++) {
            r[i] = reverse ? b[b.length - 1 - i] : b[i];
        }
        return r;
    }

    // ---------- точки ----------

    private static long[][] point() {
        return new long[4][16];
    }

    /** Нейтральная точка (0, 1): X = 0, Y = 1, Z = 1, T = 0. */
    private static long[][] zero() {
        long[][] p = point();
        p[1][0] = 1;
        p[2][0] = 1;
        return p;
    }

    /**
     * r = p + q. Единая формула (add-2008-hwcd-3): годится и для удвоения,
     * и для нейтральной точки, поэтому ветвлений нет.
     */
    private void add(long[][] r, long[][] p, long[][] q) {
        long[] a = new long[16];
        long[] b = new long[16];
        long[] c = new long[16];
        long[] dd = new long[16];
        long[] t = new long[16];
        long[] u = new long[16];
        X25519.sub(t, p[1], p[0]);
        X25519.sub(u, q[1], q[0]);
        f.mul(a, t, u);                 // A = (Y1 - X1)(Y2 - X2)
        X25519.add(t, p[1], p[0]);
        X25519.add(u, q[1], q[0]);
        f.mul(b, t, u);                 // B = (Y1 + X1)(Y2 + X2)
        f.mul(c, p[3], q[3]);
        f.mul(c, c, d2);                // C = 2d * T1 * T2
        f.mul(dd, p[2], q[2]);
        X25519.add(dd, dd, dd);         // D = 2 * Z1 * Z2
        long[] e = new long[16];
        long[] ff = new long[16];
        long[] g = new long[16];
        long[] h = new long[16];
        X25519.sub(e, b, a);
        X25519.sub(ff, dd, c);
        X25519.add(g, dd, c);
        X25519.add(h, b, a);
        f.mul(r[0], e, ff);             // X3 = E * F
        f.mul(r[1], g, h);              // Y3 = G * H
        f.mul(r[3], e, h);              // T3 = E * H
        f.mul(r[2], ff, g);             // Z3 = F * G
    }

    /** k * P, k - 32 байта little-endian. На каждом бите и удвоение, и сложение. */
    private long[][] mul(byte[] k, long[][] p) {
        long[][] r = zero();
        long[][] q = point();
        for (int i = 255; i >= 0; i--) {
            add(r, r, r);
            add(q, r, p);
            int bit = (k[i >>> 3] >>> (i & 7)) & 1;
            for (int j = 0; j < 4; j++) {
                X25519.cswap(r[j], q[j], bit);  // при бите 1 берём R + P
            }
        }
        return r;
    }

    /** 32 байта: y в little-endian, старший бит - чётность x. */
    private byte[] encode(long[][] p) {
        long[] zi = new long[16];
        long[] x = new long[16];
        long[] y = new long[16];
        f.inv(zi, p[2]);
        f.mul(x, p[0], zi);
        f.mul(y, p[1], zi);
        byte[] out = new byte[32];
        X25519.pack(out, y);
        byte[] xb = new byte[32];
        X25519.pack(xb, x);
        out[31] |= (byte) ((xb[0] & 1) << 7);
        return out;
    }

    /** z^((p-5)/8): показатель 2^252 - 3, в двоичной записи все единицы, кроме бита 1. */
    private void pow2523(long[] o, long[] z) {
        long[] c = new long[16];
        System.arraycopy(z, 0, c, 0, 16);
        for (int bit = 250; bit >= 0; bit--) {
            f.sqr(c, c);
            if (bit != 1) {
                f.mul(c, c, z);
            }
        }
        System.arraycopy(c, 0, o, 0, 16);
    }

    private static boolean eq(long[] a, long[] b) {
        byte[] x = new byte[32];
        byte[] y = new byte[32];
        X25519.pack(x, a);
        X25519.pack(y, b);
        return Poly1305.equal(x, 0, y, 0, 32);
    }

    /**
     * Точка из 32 байт или null. x восстанавливается из y:
     * x^2 = (y^2 - 1) / (d*y^2 + 1); корень через степень (p+3)/8.
     */
    private long[][] decode(byte[] s) {
        long[] y = new long[16];
        X25519.unpack(y, s);                    // старший бит отбрасывается
        byte[] canon = new byte[32];
        X25519.pack(canon, y);
        byte[] low = rev(s, false);
        low[31] &= 127;
        if (!Poly1305.equal(canon, 0, low, 0, 32)) {
            return null;                        // y >= p: не каноническая запись
        }
        int sign = (s[31] >>> 7) & 1;
        long[] one = new long[16];
        one[0] = 1;
        long[] y2 = new long[16];
        long[] u = new long[16];
        long[] v = new long[16];
        f.sqr(y2, y);
        X25519.sub(u, y2, one);                 // u = y^2 - 1
        f.mul(v, y2, d);
        X25519.add(v, v, one);                  // v = d*y^2 + 1
        // x = u * v^3 * (u * v^7)^((p-5)/8)
        long[] v3 = new long[16];
        long[] v7 = new long[16];
        long[] x = new long[16];
        long[] t = new long[16];
        f.sqr(v3, v);
        f.mul(v3, v3, v);
        f.sqr(v7, v3);
        f.mul(v7, v7, v);
        f.mul(t, u, v7);
        pow2523(t, t);
        f.mul(x, u, v3);
        f.mul(x, x, t);
        long[] vx2 = new long[16];
        f.sqr(vx2, x);
        f.mul(vx2, vx2, v);
        long[] negU = new long[16];
        X25519.sub(negU, new long[16], u);
        if (eq(vx2, u)) {
            // x уже корень
        } else if (eq(vx2, negU)) {
            f.mul(x, x, sqrtM1);                // поправка на sqrt(-1)
        } else {
            return null;                        // такой точки на кривой нет
        }
        byte[] xb = new byte[32];
        X25519.pack(xb, x);
        boolean xZero = true;
        for (int i = 0; i < 32; i++) {
            if (xb[i] != 0) {
                xZero = false;
            }
        }
        if (xZero && sign == 1) {
            return null;
        }
        if ((xb[0] & 1) != sign) {
            X25519.sub(x, new long[16], x);     // x = -x
        }
        long[][] p = point();
        System.arraycopy(x, 0, p[0], 0, 16);
        System.arraycopy(y, 0, p[1], 0, 16);
        p[2][0] = 1;
        f.mul(p[3], x, y);
        return p;
    }

    // ---------- скаляры по модулю L ----------

    /** a + b mod L для a, b < L (8 цифр). */
    private int[] addModL(int[] a, int[] b) {
        int[] r = new int[8];
        long c = 0;
        for (int i = 0; i < 8; i++) {
            long v = (a[i] & 0xFFFFFFFFL) + (b[i] & 0xFFFFFFFFL) + c;
            r[i] = (int) v;
            c = v >>> 32;
        }
        if (BigNat.cmp(r, lInt, 8) >= 0) {
            BigNat.sub(r, lInt, 8);
        }
        return r;
    }

    /** 64 байта little-endian (выход SHA-512) по модулю L. */
    private int[] reduce64(byte[] h) {
        byte[] lo = new byte[32];
        byte[] hi = new byte[32];
        for (int i = 0; i < 32; i++) {
            lo[31 - i] = h[i];                  // в big-endian для BigNat
            hi[31 - i] = h[32 + i];
        }
        int[] l = BigNat.fromBytes(lo, 8);
        int[] u = BigNat.fromBytes(hi, 8);
        int[] one = new int[8];
        one[0] = 1;
        int[] hiR = new int[8];
        modL.mul(u, modL.r2, hiR);              // hi * 2^256 mod L
        int[] loR = new int[8];
        modL.mul(l, modL.r2, loR);              // lo * R mod L
        modL.mul(loR, one, loR);                // lo mod L
        return addModL(hiR, loR);
    }

    private static byte[] toLE32(int[] x) {
        return rev(BigNat.toBytes(x, 32), true);
    }

    private static int[] fromLE32(byte[] b) {
        return BigNat.fromBytes(rev(b, true), 8);
    }

    private static byte[] sha512(byte[] a, byte[] b, byte[] c) {
        Sha512 s = new Sha512();
        if (a != null) {
            s.update(a, 0, a.length);
        }
        if (b != null) {
            s.update(b, 0, b.length);
        }
        s.update(c, 0, c.length);
        return s.digest();
    }

    // ---------- ключи, подпись, проверка ----------

    /** Из 32 байт секрета: скаляр a (обработанный) и префикс для nonce. */
    private static byte[][] expand(byte[] secret) {
        byte[] h = Sha512.hash(secret, 0, 32);
        byte[] a = new byte[32];
        byte[] prefix = new byte[32];
        System.arraycopy(h, 0, a, 0, 32);
        System.arraycopy(h, 32, prefix, 0, 32);
        a[0] &= (byte) 248;
        a[31] &= 127;
        a[31] |= 64;
        return new byte[][] {a, prefix};
    }

    public static byte[] publicKey(byte[] secret) {
        Ed25519 e = get();
        return e.encode(e.mul(expand(secret)[0], e.base));
    }

    /** Подпись 64 байта: R (точка) и S (скаляр). */
    public static byte[] sign(byte[] secret, byte[] msg) {
        Ed25519 e = get();
        byte[][] ap = expand(secret);
        byte[] pk = e.encode(e.mul(ap[0], e.base));
        int[] r = e.reduce64(sha512(ap[1], null, msg));         // nonce из ключа и сообщения
        byte[] rb = e.encode(e.mul(toLE32(r), e.base));
        int[] k = e.reduce64(sha512(rb, pk, msg));
        // S = r + k * a mod L
        int[] aR = new int[8];
        e.modL.mul(fromLE32(ap[0]), e.modL.r2, aR);              // a * R mod L
        int[] ka = new int[8];
        e.modL.mul(aR, k, ka);                                    // k * a mod L
        int[] s = e.addModL(r, ka);
        byte[] sig = new byte[64];
        System.arraycopy(rb, 0, sig, 0, 32);
        System.arraycopy(toLE32(s), 0, sig, 32, 32);
        return sig;
    }

    /** Проверка: S < L и S*B = R + k*A (сравнение кодировок). */
    public static boolean verify(byte[] pk, byte[] msg, byte[] sig) {
        if (pk.length != 32 || sig.length != 64) {
            return false;
        }
        Ed25519 e = get();
        long[][] a = e.decode(pk);
        byte[] rb = new byte[32];
        byte[] sb = new byte[32];
        System.arraycopy(sig, 0, rb, 0, 32);
        System.arraycopy(sig, 32, sb, 0, 32);
        long[][] r = e.decode(rb);
        if (a == null || r == null || BigNat.cmp(fromLE32(sb), e.lInt, 8) >= 0) {
            return false;
        }
        int[] k = e.reduce64(sha512(rb, pk, msg));
        long[][] left = e.mul(sb, e.base);
        long[][] ka = e.mul(toLE32(k), a);
        long[][] right = point();
        e.add(right, r, ka);
        return Poly1305.equal(e.encode(left), 0, e.encode(right), 0, 32);
    }
}
