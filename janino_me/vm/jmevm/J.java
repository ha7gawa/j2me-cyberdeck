package jmevm;

/** Распаковка аргументов для моста (без автоупаковки: Java 1.3). */
final class J {
    private J() {
    }

    static int i(Object o) {
        return ((Integer) o).intValue();
    }

    static long l(Object o) {
        return ((Long) o).longValue();
    }

    static float f(Object o) {
        return ((Float) o).floatValue();
    }

    static double d(Object o) {
        return ((Double) o).doubleValue();
    }
}
