package jmec.ui;

/** Тот же код, что examples/Bench.java, но скомпилированный в JME Javac. */
final class NativeBench {
    private NativeBench() {
    }

    static int work(int n) {
        int h = 0;
        int[] a = new int[64];
        for (int i = 0; i < n; i++) {
            h = h * 31 + i;
            h ^= h >>> 7;
            a[i & 63] += h;
        }
        for (int i = 0; i < 64; i++) {
            h += a[i];
        }
        return h;
    }
}
