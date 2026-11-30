package games.voxel;

/**
 * Детерминированный шум на целых числах: хеш клетки и гладкий «шум значений».
 * В узлах сетки - случайные 0..255 из хеша, между узлами - интерполяция по кривой 3t^2-2t^3.
 * Без float: одинаково на ПК и на телефоне. Свой генератор чисел - там же (Rng).
 */
final class Noise {
    private Noise() {
    }

    /** Перемешивание (x, y, seed) в 32 бита. */
    static int hash(int x, int y, int seed) {
        int h = seed ^ 0x27D4EB2D;
        h = (h ^ x) * 0x5BD1E995;
        h ^= h >>> 15;
        h = (h ^ y) * 0x27D4EB2F;
        h ^= h >>> 13;
        h *= 0x165667B1;
        h ^= h >>> 16;
        return h;
    }

    /** Плавная кривая для t в 0..256. */
    static int smooth(int t) {
        return t * t * (768 - 2 * t) >> 16;
    }

    /** Двумерный шум 0..255, узлы через p клеток (x, y >= 0). */
    static int n2(int x, int y, int p, int seed) {
        int i = x / p;
        int j = y / p;
        int tx = smooth((x - i * p) * 256 / p);
        int ty = smooth((y - j * p) * 256 / p);
        int a = hash(i, j, seed) & 255;
        int b = hash(i + 1, j, seed) & 255;
        int c = hash(i, j + 1, seed) & 255;
        int d = hash(i + 1, j + 1, seed) & 255;
        int top = a + ((b - a) * tx >> 8);
        int bot = c + ((d - c) * tx >> 8);
        return top + ((bot - top) * ty >> 8);
    }

    /** Линейный конгруэнтный генератор: одна последовательность везде. */
    static final class Rng {
        private int s;

        Rng(int seed) {
            s = seed;
        }

        /** Число 0..n-1 (n до 2^24). */
        int next(int n) {
            s = s * 1103515245 + 12345;
            return ((s >>> 8) & 0xFFFFFF) % n;
        }
    }
}
