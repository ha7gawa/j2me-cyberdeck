package sprav;

/**
 * Длинная арифметика для телефона (в CLDC нет BigInteger): только то,
 * что нужно для RSA и Диффи-Хеллмана. Числа неотрицательные, хранятся
 * как int[] «цифр» по 32 бита, младшая цифра первой. Код из главы
 * «Длинная арифметика».
 */
public final class BigNat {

    private static final long M32 = 0xFFFFFFFFL;

    private BigNat() {
    }

    /** Байты big-endian (как в стандартах) -> цифры, ровно limbs штук. */
    public static int[] fromBytes(byte[] b, int limbs) {
        int[] r = new int[limbs];
        for (int i = 0; i < b.length; i++) {
            int bytePos = b.length - 1 - i;          // номер байта от младшего
            if (bytePos / 4 < limbs) {
                r[bytePos / 4] |= (b[i] & 0xFF) << (8 * (bytePos % 4));
            }
        }
        return r;
    }

    /** Цифры -> len байт big-endian. */
    public static byte[] toBytes(int[] a, int len) {
        byte[] b = new byte[len];
        for (int i = 0; i < len; i++) {
            int bytePos = len - 1 - i;
            if (bytePos / 4 < a.length) {
                b[i] = (byte) (a[bytePos / 4] >>> (8 * (bytePos % 4)));
            }
        }
        return b;
    }

    /** Сравнение как беззнаковых чисел одинаковой длины: -1, 0, 1. */
    static int cmp(int[] a, int[] b, int len) {
        for (int i = len - 1; i >= 0; i--) {
            long x = a[i] & M32;
            long y = b[i] & M32;
            if (x != y) {
                return x < y ? -1 : 1;
            }
        }
        return 0;
    }

    /** a -= b (длина len), возвращает заём 0 или 1. */
    static int sub(int[] a, int[] b, int len) {
        long borrow = 0;
        for (int i = 0; i < len; i++) {
            long d = (a[i] & M32) - (b[i] & M32) - borrow;
            a[i] = (int) d;
            borrow = (d >>> 63);                    // 1, если ушли в минус
        }
        return (int) borrow;
    }

    /** -n^-1 mod 2^32 для нечётного n0 (метод Ньютона: каждый шаг удваивает верные биты). */
    static int negInv32(int n0) {
        int x = n0;                                 // верно для 3 младших бит
        for (int i = 0; i < 5; i++) {
            x *= 2 - n0 * x;
        }
        return -x;
    }

    /**
     * Модуль для арифметики Монтгомери: R = 2^(32*s).
     * Хранит n, -n^-1 mod 2^32 и R^2 mod n.
     */
    public static final class Mod {
        final int s;
        final int[] n;
        final int n0inv;
        final int[] r2;
        private final int[] t;

        public Mod(int[] modulus) {
            int len = modulus.length;
            while (len > 1 && modulus[len - 1] == 0) {
                len--;
            }
            s = len;
            n = new int[s];
            System.arraycopy(modulus, 0, n, 0, s);
            if ((n[0] & 1) == 0) {
                throw new IllegalArgumentException("модуль должен быть нечётным");
            }
            n0inv = negInv32(n[0]);
            t = new int[s + 2];
            // R^2 mod n: единицу 2*32*s раз удваиваем по модулю n
            int[] x = new int[s];
            x[0] = 1;
            for (int i = 0; i < 64 * s; i++) {
                int top = x[s - 1] >>> 31;
                for (int j = s - 1; j > 0; j--) {
                    x[j] = (x[j] << 1) | (x[j - 1] >>> 31);
                }
                x[0] <<= 1;
                if (top != 0 || cmp(x, n, s) >= 0) {
                    sub(x, n, s);
                }
            }
            r2 = x;
        }

        /**
         * out = a * b * R^-1 mod n (метод CIOS). a < R, b < n.
         * Результат < n. out может совпадать с a или b.
         */
        void mul(int[] a, int[] b, int[] out) {
            int[] t = this.t;
            for (int i = 0; i < s + 2; i++) {
                t[i] = 0;
            }
            for (int i = 0; i < s; i++) {
                long bi = b[i] & M32;
                long c = 0;
                for (int j = 0; j < s; j++) {
                    long v = (t[j] & M32) + (a[j] & M32) * bi + c;
                    t[j] = (int) v;
                    c = v >>> 32;
                }
                long v = (t[s] & M32) + c;
                t[s] = (int) v;
                t[s + 1] = (int) (v >>> 32);

                long m = (t[0] * n0inv) & M32;      // делает младшую цифру нулём
                v = (t[0] & M32) + m * (n[0] & M32);
                c = v >>> 32;
                for (int j = 1; j < s; j++) {
                    v = (t[j] & M32) + m * (n[j] & M32) + c;
                    t[j - 1] = (int) v;             // сдвиг на одну цифру = деление на 2^32
                    c = v >>> 32;
                }
                v = (t[s] & M32) + c;
                t[s - 1] = (int) v;
                t[s] = t[s + 1] + (int) (v >>> 32);
            }
            // t < 2n: одно условное вычитание
            if (t[s] != 0 || cmp(t, n, s) >= 0) {
                sub(t, n, s);
            }
            System.arraycopy(t, 0, out, 0, s);
        }

        /** base^exp mod n. exp - байты big-endian. base < R (s цифр). */
        public int[] pow(int[] base, byte[] exp) {
            int[] b = new int[s];
            System.arraycopy(base, 0, b, 0, Math.min(s, base.length));
            mul(b, r2, b);                          // в форму Монтгомери: b*R mod n
            int[] acc = new int[s];
            int[] one = new int[s];
            one[0] = 1;
            mul(one, r2, acc);                      // 1*R mod n
            for (int i = 0; i < exp.length; i++) {
                for (int bit = 7; bit >= 0; bit--) {
                    mul(acc, acc, acc);             // возведение в квадрат
                    if ((exp[i] >>> bit & 1) != 0) {
                        mul(acc, b, acc);           // умножение на основание
                    }
                }
            }
            mul(acc, one, acc);                     // из формы Монтгомери обратно
            return acc;
        }

        public int limbs() {
            return s;
        }
    }
}
