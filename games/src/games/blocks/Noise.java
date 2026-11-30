package games.blocks;

/**
 * Детерминированный шум на целых числах: хеш клетки и гладкий «шум значений» (value noise).
 * В узлах сетки с шагом period лежат случайные числа 0..255 (из хеша), между узлами -
 * плавная интерполяция по кривой 3t^2-2t^3. Без float: на телефоне это быстрее и одинаково везде.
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

    /** Случайное 0..255 в узле. */
    static int v(int x, int y, int seed) {
        return hash(x, y, seed) & 255;
    }

    /** Плавная кривая для t в 0..256: 3t^2-2t^3 в фиксированной точке. */
    static int smooth(int t) {
        return t * t * (768 - 2 * t) >> 16;
    }

    /** Одномерный шум 0..255, узлы через period клеток (x >= 0). */
    static int n1(int x, int period, int seed) {
        int i = x / period;
        int t = smooth((x - i * period) * 256 / period);
        int a = v(i, 0, seed);
        int b = v(i + 1, 0, seed);
        return a + ((b - a) * t >> 8);
    }

    /** Двумерный шум 0..255, узлы через px по x и py по y (x, y >= 0). */
    static int n2(int x, int y, int px, int py, int seed) {
        int i = x / px;
        int j = y / py;
        int tx = smooth((x - i * px) * 256 / px);
        int ty = smooth((y - j * py) * 256 / py);
        int a = v(i, j, seed);
        int b = v(i + 1, j, seed);
        int c = v(i, j + 1, seed);
        int d = v(i + 1, j + 1, seed);
        int top = a + ((b - a) * tx >> 8);
        int bot = c + ((d - c) * tx >> 8);
        return top + ((bot - top) * ty >> 8);
    }
}
