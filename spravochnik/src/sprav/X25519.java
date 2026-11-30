package sprav;

/**
 * X25519 (RFC 7748): обмен ключами на кривой Curve25519.
 * Код из главы «Эллиптические кривые и X25519».
 *
 * Элемент поля GF(p), p = 2^255 - 19: 16 частей по 16 бит в long[16],
 * младшая первой. Части могут временно выходить за 16 бит и быть
 * отрицательными; carry() возвращает их в норму.
 */
public final class X25519 {

    /** a24 = (486662 - 2) / 4 = 121665 = 0x1DB41 в виде элемента поля. */
    private static final long[] A24 = {0xDB41, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    X25519() {                                  // пакетный: Ed25519 использует ту же арифметику поля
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

    /** o = a * b mod p. o может совпадать с a или b. Развёрнуто: на телефоне вызов и доступ к массиву дороги. */
    void mul(long[] o, long[] a, long[] b) {
        long a0 = a[0], a1 = a[1], a2 = a[2], a3 = a[3], a4 = a[4], a5 = a[5], a6 = a[6], a7 = a[7];
        long a8 = a[8], a9 = a[9], a10 = a[10], a11 = a[11], a12 = a[12], a13 = a[13], a14 = a[14], a15 = a[15];
        long b0 = b[0], b1 = b[1], b2 = b[2], b3 = b[3], b4 = b[4], b5 = b[5], b6 = b[6], b7 = b[7];
        long b8 = b[8], b9 = b[9], b10 = b[10], b11 = b[11], b12 = b[12], b13 = b[13], b14 = b[14], b15 = b[15];
        long t0 = a0 * b0;
        long t1 = a0 * b1 + a1 * b0;
        long t2 = a0 * b2 + a1 * b1 + a2 * b0;
        long t3 = a0 * b3 + a1 * b2 + a2 * b1 + a3 * b0;
        long t4 = a0 * b4 + a1 * b3 + a2 * b2 + a3 * b1 + a4 * b0;
        long t5 = a0 * b5 + a1 * b4 + a2 * b3 + a3 * b2 + a4 * b1 + a5 * b0;
        long t6 = a0 * b6 + a1 * b5 + a2 * b4 + a3 * b3 + a4 * b2 + a5 * b1 + a6 * b0;
        long t7 = a0 * b7 + a1 * b6 + a2 * b5 + a3 * b4 + a4 * b3 + a5 * b2 + a6 * b1 + a7 * b0;
        long t8 = a0 * b8 + a1 * b7 + a2 * b6 + a3 * b5 + a4 * b4 + a5 * b3 + a6 * b2 + a7 * b1 + a8 * b0;
        long t9 = a0 * b9 + a1 * b8 + a2 * b7 + a3 * b6 + a4 * b5 + a5 * b4 + a6 * b3 + a7 * b2 + a8 * b1 + a9 * b0;
        long t10 = a0 * b10 + a1 * b9 + a2 * b8 + a3 * b7 + a4 * b6 + a5 * b5 + a6 * b4 + a7 * b3 + a8 * b2 + a9 * b1 + a10 * b0;
        long t11 = a0 * b11 + a1 * b10 + a2 * b9 + a3 * b8 + a4 * b7 + a5 * b6 + a6 * b5 + a7 * b4 + a8 * b3 + a9 * b2 + a10 * b1 + a11 * b0;
        long t12 = a0 * b12 + a1 * b11 + a2 * b10 + a3 * b9 + a4 * b8 + a5 * b7 + a6 * b6 + a7 * b5 + a8 * b4 + a9 * b3 + a10 * b2 + a11 * b1 + a12 * b0;
        long t13 = a0 * b13 + a1 * b12 + a2 * b11 + a3 * b10 + a4 * b9 + a5 * b8 + a6 * b7 + a7 * b6 + a8 * b5 + a9 * b4 + a10 * b3 + a11 * b2 + a12 * b1 + a13 * b0;
        long t14 = a0 * b14 + a1 * b13 + a2 * b12 + a3 * b11 + a4 * b10 + a5 * b9 + a6 * b8 + a7 * b7 + a8 * b6 + a9 * b5 + a10 * b4 + a11 * b3 + a12 * b2 + a13 * b1 + a14 * b0;
        long t15 = a0 * b15 + a1 * b14 + a2 * b13 + a3 * b12 + a4 * b11 + a5 * b10 + a6 * b9 + a7 * b8 + a8 * b7 + a9 * b6 + a10 * b5 + a11 * b4 + a12 * b3 + a13 * b2 + a14 * b1 + a15 * b0;
        long t16 = a1 * b15 + a2 * b14 + a3 * b13 + a4 * b12 + a5 * b11 + a6 * b10 + a7 * b9 + a8 * b8 + a9 * b7 + a10 * b6 + a11 * b5 + a12 * b4 + a13 * b3 + a14 * b2 + a15 * b1;
        long t17 = a2 * b15 + a3 * b14 + a4 * b13 + a5 * b12 + a6 * b11 + a7 * b10 + a8 * b9 + a9 * b8 + a10 * b7 + a11 * b6 + a12 * b5 + a13 * b4 + a14 * b3 + a15 * b2;
        long t18 = a3 * b15 + a4 * b14 + a5 * b13 + a6 * b12 + a7 * b11 + a8 * b10 + a9 * b9 + a10 * b8 + a11 * b7 + a12 * b6 + a13 * b5 + a14 * b4 + a15 * b3;
        long t19 = a4 * b15 + a5 * b14 + a6 * b13 + a7 * b12 + a8 * b11 + a9 * b10 + a10 * b9 + a11 * b8 + a12 * b7 + a13 * b6 + a14 * b5 + a15 * b4;
        long t20 = a5 * b15 + a6 * b14 + a7 * b13 + a8 * b12 + a9 * b11 + a10 * b10 + a11 * b9 + a12 * b8 + a13 * b7 + a14 * b6 + a15 * b5;
        long t21 = a6 * b15 + a7 * b14 + a8 * b13 + a9 * b12 + a10 * b11 + a11 * b10 + a12 * b9 + a13 * b8 + a14 * b7 + a15 * b6;
        long t22 = a7 * b15 + a8 * b14 + a9 * b13 + a10 * b12 + a11 * b11 + a12 * b10 + a13 * b9 + a14 * b8 + a15 * b7;
        long t23 = a8 * b15 + a9 * b14 + a10 * b13 + a11 * b12 + a12 * b11 + a13 * b10 + a14 * b9 + a15 * b8;
        long t24 = a9 * b15 + a10 * b14 + a11 * b13 + a12 * b12 + a13 * b11 + a14 * b10 + a15 * b9;
        long t25 = a10 * b15 + a11 * b14 + a12 * b13 + a13 * b12 + a14 * b11 + a15 * b10;
        long t26 = a11 * b15 + a12 * b14 + a13 * b13 + a14 * b12 + a15 * b11;
        long t27 = a12 * b15 + a13 * b14 + a14 * b13 + a15 * b12;
        long t28 = a13 * b15 + a14 * b14 + a15 * b13;
        long t29 = a14 * b15 + a15 * b14;
        long t30 = a15 * b15;
        t0 += 38 * t16;
        t1 += 38 * t17;
        t2 += 38 * t18;
        t3 += 38 * t19;
        t4 += 38 * t20;
        t5 += 38 * t21;
        t6 += 38 * t22;
        t7 += 38 * t23;
        t8 += 38 * t24;
        t9 += 38 * t25;
        t10 += 38 * t26;
        t11 += 38 * t27;
        t12 += 38 * t28;
        t13 += 38 * t29;
        t14 += 38 * t30;
        long c;
        c = t0 >> 16;
        t0 -= c << 16;
        t1 += c;
        c = t1 >> 16;
        t1 -= c << 16;
        t2 += c;
        c = t2 >> 16;
        t2 -= c << 16;
        t3 += c;
        c = t3 >> 16;
        t3 -= c << 16;
        t4 += c;
        c = t4 >> 16;
        t4 -= c << 16;
        t5 += c;
        c = t5 >> 16;
        t5 -= c << 16;
        t6 += c;
        c = t6 >> 16;
        t6 -= c << 16;
        t7 += c;
        c = t7 >> 16;
        t7 -= c << 16;
        t8 += c;
        c = t8 >> 16;
        t8 -= c << 16;
        t9 += c;
        c = t9 >> 16;
        t9 -= c << 16;
        t10 += c;
        c = t10 >> 16;
        t10 -= c << 16;
        t11 += c;
        c = t11 >> 16;
        t11 -= c << 16;
        t12 += c;
        c = t12 >> 16;
        t12 -= c << 16;
        t13 += c;
        c = t13 >> 16;
        t13 -= c << 16;
        t14 += c;
        c = t14 >> 16;
        t14 -= c << 16;
        t15 += c;
        c = t15 >> 16;
        t15 -= c << 16;
        t0 += 38 * c;
        c = t0 >> 16;
        t0 -= c << 16;
        t1 += c;
        c = t1 >> 16;
        t1 -= c << 16;
        t2 += c;
        c = t2 >> 16;
        t2 -= c << 16;
        t3 += c;
        c = t3 >> 16;
        t3 -= c << 16;
        t4 += c;
        c = t4 >> 16;
        t4 -= c << 16;
        t5 += c;
        c = t5 >> 16;
        t5 -= c << 16;
        t6 += c;
        c = t6 >> 16;
        t6 -= c << 16;
        t7 += c;
        c = t7 >> 16;
        t7 -= c << 16;
        t8 += c;
        c = t8 >> 16;
        t8 -= c << 16;
        t9 += c;
        c = t9 >> 16;
        t9 -= c << 16;
        t10 += c;
        c = t10 >> 16;
        t10 -= c << 16;
        t11 += c;
        c = t11 >> 16;
        t11 -= c << 16;
        t12 += c;
        c = t12 >> 16;
        t12 -= c << 16;
        t13 += c;
        c = t13 >> 16;
        t13 -= c << 16;
        t14 += c;
        c = t14 >> 16;
        t14 -= c << 16;
        t15 += c;
        c = t15 >> 16;
        t15 -= c << 16;
        t0 += 38 * c;
        o[0] = t0;
        o[1] = t1;
        o[2] = t2;
        o[3] = t3;
        o[4] = t4;
        o[5] = t5;
        o[6] = t6;
        o[7] = t7;
        o[8] = t8;
        o[9] = t9;
        o[10] = t10;
        o[11] = t11;
        o[12] = t12;
        o[13] = t13;
        o[14] = t14;
        o[15] = t15;
    }

    /** o = a^2 mod p: произведения a_i*a_j при i != j одинаковы - считаем один раз, удвоенными. */
    void sqr(long[] o, long[] a) {
        long a0 = a[0], a1 = a[1], a2 = a[2], a3 = a[3], a4 = a[4], a5 = a[5], a6 = a[6], a7 = a[7];
        long a8 = a[8], a9 = a[9], a10 = a[10], a11 = a[11], a12 = a[12], a13 = a[13], a14 = a[14], a15 = a[15];
        long d0 = a0 << 1, d1 = a1 << 1, d2 = a2 << 1, d3 = a3 << 1, d4 = a4 << 1, d5 = a5 << 1, d6 = a6 << 1, d7 = a7 << 1;
        long d8 = a8 << 1, d9 = a9 << 1, d10 = a10 << 1, d11 = a11 << 1, d12 = a12 << 1, d13 = a13 << 1, d14 = a14 << 1;
        long t0 = a0 * a0;
        long t1 = d0 * a1;
        long t2 = d0 * a2 + a1 * a1;
        long t3 = d0 * a3 + d1 * a2;
        long t4 = d0 * a4 + d1 * a3 + a2 * a2;
        long t5 = d0 * a5 + d1 * a4 + d2 * a3;
        long t6 = d0 * a6 + d1 * a5 + d2 * a4 + a3 * a3;
        long t7 = d0 * a7 + d1 * a6 + d2 * a5 + d3 * a4;
        long t8 = d0 * a8 + d1 * a7 + d2 * a6 + d3 * a5 + a4 * a4;
        long t9 = d0 * a9 + d1 * a8 + d2 * a7 + d3 * a6 + d4 * a5;
        long t10 = d0 * a10 + d1 * a9 + d2 * a8 + d3 * a7 + d4 * a6 + a5 * a5;
        long t11 = d0 * a11 + d1 * a10 + d2 * a9 + d3 * a8 + d4 * a7 + d5 * a6;
        long t12 = d0 * a12 + d1 * a11 + d2 * a10 + d3 * a9 + d4 * a8 + d5 * a7 + a6 * a6;
        long t13 = d0 * a13 + d1 * a12 + d2 * a11 + d3 * a10 + d4 * a9 + d5 * a8 + d6 * a7;
        long t14 = d0 * a14 + d1 * a13 + d2 * a12 + d3 * a11 + d4 * a10 + d5 * a9 + d6 * a8 + a7 * a7;
        long t15 = d0 * a15 + d1 * a14 + d2 * a13 + d3 * a12 + d4 * a11 + d5 * a10 + d6 * a9 + d7 * a8;
        long t16 = d1 * a15 + d2 * a14 + d3 * a13 + d4 * a12 + d5 * a11 + d6 * a10 + d7 * a9 + a8 * a8;
        long t17 = d2 * a15 + d3 * a14 + d4 * a13 + d5 * a12 + d6 * a11 + d7 * a10 + d8 * a9;
        long t18 = d3 * a15 + d4 * a14 + d5 * a13 + d6 * a12 + d7 * a11 + d8 * a10 + a9 * a9;
        long t19 = d4 * a15 + d5 * a14 + d6 * a13 + d7 * a12 + d8 * a11 + d9 * a10;
        long t20 = d5 * a15 + d6 * a14 + d7 * a13 + d8 * a12 + d9 * a11 + a10 * a10;
        long t21 = d6 * a15 + d7 * a14 + d8 * a13 + d9 * a12 + d10 * a11;
        long t22 = d7 * a15 + d8 * a14 + d9 * a13 + d10 * a12 + a11 * a11;
        long t23 = d8 * a15 + d9 * a14 + d10 * a13 + d11 * a12;
        long t24 = d9 * a15 + d10 * a14 + d11 * a13 + a12 * a12;
        long t25 = d10 * a15 + d11 * a14 + d12 * a13;
        long t26 = d11 * a15 + d12 * a14 + a13 * a13;
        long t27 = d12 * a15 + d13 * a14;
        long t28 = d13 * a15 + a14 * a14;
        long t29 = d14 * a15;
        long t30 = a15 * a15;
        t0 += 38 * t16;
        t1 += 38 * t17;
        t2 += 38 * t18;
        t3 += 38 * t19;
        t4 += 38 * t20;
        t5 += 38 * t21;
        t6 += 38 * t22;
        t7 += 38 * t23;
        t8 += 38 * t24;
        t9 += 38 * t25;
        t10 += 38 * t26;
        t11 += 38 * t27;
        t12 += 38 * t28;
        t13 += 38 * t29;
        t14 += 38 * t30;
        long c;
        c = t0 >> 16;
        t0 -= c << 16;
        t1 += c;
        c = t1 >> 16;
        t1 -= c << 16;
        t2 += c;
        c = t2 >> 16;
        t2 -= c << 16;
        t3 += c;
        c = t3 >> 16;
        t3 -= c << 16;
        t4 += c;
        c = t4 >> 16;
        t4 -= c << 16;
        t5 += c;
        c = t5 >> 16;
        t5 -= c << 16;
        t6 += c;
        c = t6 >> 16;
        t6 -= c << 16;
        t7 += c;
        c = t7 >> 16;
        t7 -= c << 16;
        t8 += c;
        c = t8 >> 16;
        t8 -= c << 16;
        t9 += c;
        c = t9 >> 16;
        t9 -= c << 16;
        t10 += c;
        c = t10 >> 16;
        t10 -= c << 16;
        t11 += c;
        c = t11 >> 16;
        t11 -= c << 16;
        t12 += c;
        c = t12 >> 16;
        t12 -= c << 16;
        t13 += c;
        c = t13 >> 16;
        t13 -= c << 16;
        t14 += c;
        c = t14 >> 16;
        t14 -= c << 16;
        t15 += c;
        c = t15 >> 16;
        t15 -= c << 16;
        t0 += 38 * c;
        c = t0 >> 16;
        t0 -= c << 16;
        t1 += c;
        c = t1 >> 16;
        t1 -= c << 16;
        t2 += c;
        c = t2 >> 16;
        t2 -= c << 16;
        t3 += c;
        c = t3 >> 16;
        t3 -= c << 16;
        t4 += c;
        c = t4 >> 16;
        t4 -= c << 16;
        t5 += c;
        c = t5 >> 16;
        t5 -= c << 16;
        t6 += c;
        c = t6 >> 16;
        t6 -= c << 16;
        t7 += c;
        c = t7 >> 16;
        t7 -= c << 16;
        t8 += c;
        c = t8 >> 16;
        t8 -= c << 16;
        t9 += c;
        c = t9 >> 16;
        t9 -= c << 16;
        t10 += c;
        c = t10 >> 16;
        t10 -= c << 16;
        t11 += c;
        c = t11 >> 16;
        t11 -= c << 16;
        t12 += c;
        c = t12 >> 16;
        t12 -= c << 16;
        t13 += c;
        c = t13 >> 16;
        t13 -= c << 16;
        t14 += c;
        c = t14 >> 16;
        t14 -= c << 16;
        t15 += c;
        c = t15 >> 16;
        t15 -= c << 16;
        t0 += 38 * c;
        o[0] = t0;
        o[1] = t1;
        o[2] = t2;
        o[3] = t3;
        o[4] = t4;
        o[5] = t5;
        o[6] = t6;
        o[7] = t7;
        o[8] = t8;
        o[9] = t9;
        o[10] = t10;
        o[11] = t11;
        o[12] = t12;
        o[13] = t13;
        o[14] = t14;
        o[15] = t15;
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

    /**
     * 1 / z = z^(p-2), p - 2 = 2^255 - 21. Стандартная цепочка (как в curve25519-donna):
     * 254 квадрата и 11 умножений вместо 254 + 252 «в лоб».
     */
    void inv(long[] o, long[] z) {
        long[] z2 = new long[16];
        long[] z9 = new long[16];
        long[] z11 = new long[16];
        long[] e5 = new long[16];      // z^(2^5 - 1)
        long[] e10 = new long[16];
        long[] e20 = new long[16];
        long[] e50 = new long[16];
        long[] e100 = new long[16];
        long[] t = new long[16];
        sqr(z2, z);                    // 2
        sqr(t, z2);                    // 4
        sqr(t, t);                     // 8
        mul(z9, t, z);                 // 9
        mul(z11, z9, z2);              // 11
        sqr(t, z11);                   // 22
        mul(e5, t, z9);                // 2^5 - 1
        sqrN(t, e5, 5);
        mul(e10, t, e5);               // 2^10 - 1
        sqrN(t, e10, 10);
        mul(e20, t, e10);              // 2^20 - 1
        sqrN(t, e20, 20);
        mul(t, t, e20);                // 2^40 - 1
        sqrN(t, t, 10);
        mul(e50, t, e10);              // 2^50 - 1
        sqrN(t, e50, 50);
        mul(e100, t, e50);             // 2^100 - 1
        sqrN(t, e100, 100);
        mul(t, t, e100);               // 2^200 - 1
        sqrN(t, t, 50);
        mul(t, t, e50);                // 2^250 - 1
        sqrN(t, t, 5);                 // 2^255 - 2^5
        mul(o, t, z11);                // 2^255 - 21
    }

    private void sqrN(long[] o, long[] a, int n) {
        sqr(o, a);
        for (int i = 1; i < n; i++) {
            sqr(o, o);
        }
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
        return new X25519().ladder(k, u);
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
