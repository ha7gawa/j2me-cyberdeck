package sprav;

/**
 * Атака на java.util.Random: линейный конгруэнтный генератор на 48 бит.
 * Код из главы «Случайные числа».
 *
 * seed = (seed * 0x5DEECE66D + 0xB) mod 2^48, nextInt() = старшие 32 бита.
 * Из nextInt() известны 32 бита состояния, неизвестны младшие 16:
 * 65 536 вариантов, второе число отсеивает лишние.
 */
public final class RandomBreak {

    static final long MULT = 0x5DEECE66DL;
    static final long ADD = 0xBL;
    static final long MASK = (1L << 48) - 1;

    private RandomBreak() {
    }

    /** Внутреннее состояние после второго числа, или -1, если не нашлось. */
    public static long recover(int first, int second) {
        long high = (first & 0xFFFFFFFFL) << 16;
        for (long low = 0; low < 65536; low++) {
            long s1 = high | low;                   // состояние после первого числа
            long s2 = (s1 * MULT + ADD) & MASK;
            if ((int) (s2 >>> 16) == second) {
                return s2;
            }
        }
        return -1;
    }

    /** Следующее nextInt() из состояния; новое состояние в state[0]. */
    public static int next(long[] state) {
        state[0] = (state[0] * MULT + ADD) & MASK;
        return (int) (state[0] >>> 16);
    }
}
