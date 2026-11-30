package games.blocks;

/** Свой линейный конгруэнтный генератор: одинаковая последовательность на ПК и на телефоне. */
final class Rng {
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
