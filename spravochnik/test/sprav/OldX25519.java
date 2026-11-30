package sprav;

/**
 * X25519 (RFC 7748): обмен ключами на кривой Curve25519.
 * Код из главы «Эллиптические кривые и X25519».
 *
 * Элемент поля GF(p), p = 2^255 - 19: 16 частей по 16 бит в long[16],
 * младшая первой. Части могут временно выходить за 16 бит и быть
 * отрицательными; carry() возвращает их в норму.
 */
public final class OldX25519 {

    /** a24 = (486662 - 2) / 4 = 121665 = 0x1DB41 в виде элемента поля. */
    private static final long[] A24 = {0xDB41, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    private final long[] t = new long[31];      // рабочий массив для произведения

    OldX25519() {                                  // пакетный: Ed25519 использует ту же арифметику поля
    }

    /** Перенос: каждая часть снова в [0, 2^16); выход из 2^256 возвращается как *38. */
    static void carry(long[] o) {
        for (int i = 0; i < 16; i++) {
            long c = o[i] >> 16;                // арифметический сдвиг: верно и для отрицательных
            o[i] -= c << 16;
            if (i < 15) {
                o[i + 1] += c;
            } else {
                o[0] += 38 * c;                 // 2^256 = 38 (mod p)
            }
        }
    }

    static void add(long[] o, long[] a, long[] b) {
        for (int i = 0; i < 16; i++) {
            o[i] = a[i] + b[i];
        }
    }

    static void sub(long[] o, long[] a, long[] b) {
        for (int i = 0; i < 16; i++) {
            o[i] = a[i] - b[i];
        }
    }

    /** o = a * b mod p. o может совпадать с a или b. */
    void mul(long[] o, long[] a, long[] b) {
        long[] t = this.t;
        for (int i = 0; i < 31; i++) {
            t[i] = 0;
        }
        for (int i = 0; i < 16; i++) {
            long ai = a[i];
            for (int j = 0; j < 16; j++) {
                t[i + j] += ai * b[j];
            }
        }
        for (int i = 0; i < 15; i++) {
            t[i] += 38 * t[i + 16];             // часть с весом 2^(256+16i) = 38 * 2^(16i)
        }
        for (int i = 0; i < 16; i++) {
            o[i] = t[i];
        }
        carry(o);
        carry(o);
    }

    void sqr(long[] o, long[] a) {
        mul(o, a, a);
    }

    /** Обмен a и b, если swap = 1; без ветвлений, время не зависит от swap. */
    static void cswap(long[] a, long[] b, int swap) {
        long mask = -swap;
        for (int i = 0; i < 16; i++) {
            long x = mask & (a[i] ^ b[i]);
            a[i] ^= x;
            b[i] ^= x;
        }
    }

    /** 1 / z = z^(p-2). p - 2 = 2^255 - 21: все биты 1, кроме битов 2 и 4. */
    void inv(long[] o, long[] z) {
        long[] c = new long[16];
        System.arraycopy(z, 0, c, 0, 16);
        for (int bit = 253; bit >= 0; bit--) {
            sqr(c, c);
            if (bit != 2 && bit != 4) {
                mul(c, c, z);
            }
        }
        System.arraycopy(c, 0, o, 0, 16);
    }

    static void unpack(long[] o, byte[] b) {
        for (int i = 0; i < 16; i++) {
            o[i] = (b[2 * i] & 0xFF) | ((b[2 * i + 1] & 0xFF) << 8);
        }
        o[15] &= 0x7FFF;                        // старший бит u не используется
    }

    /** Каноническая запись: число строго меньше p, 32 байта little-endian. */
    static void pack(byte[] out, long[] n) {
        long[] t = new long[16];
        System.arraycopy(n, 0, t, 0, 16);
        carry(t);
        carry(t);
        carry(t);
        long[] m = new long[16];
        for (int pass = 0; pass < 2; pass++) {
            // m = t - p с заёмом по частям; p = 2^255 - 19 = 7fff ffff ... ffed
            m[0] = t[0] - 0xFFED;
            for (int i = 1; i < 15; i++) {
                m[i] = t[i] - 0xFFFF - ((m[i - 1] >> 16) & 1);
                m[i - 1] &= 0xFFFF;
            }
            m[15] = t[15] - 0x7FFF - ((m[14] >> 16) & 1);
            m[14] &= 0xFFFF;
            int borrow = (int) ((m[15] >> 16) & 1);  // 1: t < p, оставляем t
            cswap(t, m, 1 - borrow);
        }
        for (int i = 0; i < 16; i++) {
            out[2 * i] = (byte) t[i];
            out[2 * i + 1] = (byte) (t[i] >> 8);
        }
    }

    /**
     * Лестница Монтгомери: k * P для точки с координатой u (только x-координаты).
     * На каждом бите одинаковые операции, порядок задаёт только cswap.
     */
    private byte[] ladder(byte[] scalar, byte[] uBytes) {
        byte[] k = new byte[32];
        System.arraycopy(scalar, 0, k, 0, 32);
        k[0] &= (byte) 248;                     // кратно 8: защита от малых подгрупп
        k[31] &= 127;
        k[31] |= 64;                            // старший бит 254 всегда 1
        long[] x1 = new long[16];
        unpack(x1, uBytes);
        long[] x2 = new long[16];
        long[] z2 = new long[16];
        long[] x3 = new long[16];
        long[] z3 = new long[16];
        long[] a = new long[16];
        long[] aa = new long[16];
        long[] b = new long[16];
        long[] bb = new long[16];
        long[] e = new long[16];
        long[] c = new long[16];
        long[] d = new long[16];
        long[] da = new long[16];
        long[] cb = new long[16];
        x2[0] = 1;
        System.arraycopy(x1, 0, x3, 0, 16);
        z3[0] = 1;
        int swap = 0;
        for (int pos = 254; pos >= 0; pos--) {
            int bit = (k[pos >>> 3] >>> (pos & 7)) & 1;
            swap ^= bit;
            cswap(x2, x3, swap);
            cswap(z2, z3, swap);
            swap = bit;
            add(a, x2, z2);         // A = x2 + z2
            sqr(aa, a);             // AA = A^2
            sub(b, x2, z2);         // B = x2 - z2
            sqr(bb, b);             // BB = B^2
            sub(e, aa, bb);         // E = AA - BB
            add(c, x3, z3);         // C = x3 + z3
            sub(d, x3, z3);         // D = x3 - z3
            mul(da, d, a);          // DA = D * A
            mul(cb, c, b);          // CB = C * B
            add(x3, da, cb);
            sqr(x3, x3);            // x3 = (DA + CB)^2
            sub(z3, da, cb);
            sqr(z3, z3);
            mul(z3, z3, x1);        // z3 = x1 * (DA - CB)^2
            mul(x2, aa, bb);        // x2 = AA * BB
            mul(z2, A24, e);
            add(z2, z2, aa);
            mul(z2, z2, e);         // z2 = E * (AA + a24 * E)
        }
        cswap(x2, x3, swap);
        cswap(z2, z3, swap);
        inv(z2, z2);
        mul(x2, x2, z2);            // u = x2 / z2
        byte[] out = new byte[32];
        pack(out, x2);
        return out;
    }

    /** X25519(k, u): 32 байта скаляра и 32 байта координаты u -> 32 байта. */
    public static byte[] scalarMult(byte[] k, byte[] u) {
        return new OldX25519().ladder(k, u);
    }

    /**
     * Общий секрет с проверкой: если ключ собеседника из малой подгруппы,
     * результат - одни нули, и обмен надо прервать (RFC 7748, раздел 6.1).
     */
    public static byte[] agree(byte[] myPrivate, byte[] peerPublic) {
        byte[] s = scalarMult(myPrivate, peerPublic);
        int acc = 0;
        for (int i = 0; i < 32; i++) {
            acc |= s[i];
        }
        if (acc == 0) {
            throw new IllegalArgumentException("ключ собеседника из малой подгруппы");
        }
        return s;
    }

    /** Открытый ключ: X25519(k, 9), 9 - u-координата базовой точки. */
    public static byte[] publicKey(byte[] k) {
        byte[] nine = new byte[32];
        nine[0] = 9;
        return scalarMult(k, nine);
    }
}
