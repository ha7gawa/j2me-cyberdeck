package games.rogue;

/**
 * Свой генератор случайных чисел (xorshift32). Состояние - одно int, его легко сохранить
 * и восстановить; java.util.Random своё зерно не отдаёт. Одинаковое зерно - одинаковая игра.
 */
final class Rng {
    int s;

    Rng(int seed) {
        s = seed == 0 ? 0x2545F491 : seed;
        // перемешать, чтобы близкие зёрна давали разные последовательности
        for (int i = 0; i < 4; i++) {
            next();
        }
    }

    int next() {
        int x = s;
        x ^= x << 13;
        x ^= x >>> 17;
        x ^= x << 5;
        s = x;
        return x;
    }

    /** 0..n-1 */
    int nextInt(int n) {
        return (next() >>> 1) % n;
    }

    /** a..b включительно */
    int range(int a, int b) {
        return b <= a ? a : a + nextInt(b - a + 1);
    }

    /** true с вероятностью pct процентов */
    boolean chance(int pct) {
        return nextInt(100) < pct;
    }

    /** Индекс по весам. */
    int pick(int[] w) {
        int sum = 0;
        for (int i = 0; i < w.length; i++) {
            sum += w[i];
        }
        int v = nextInt(sum);
        for (int i = 0; i < w.length; i++) {
            v -= w[i];
            if (v < 0) {
                return i;
            }
        }
        return w.length - 1;
    }
}
