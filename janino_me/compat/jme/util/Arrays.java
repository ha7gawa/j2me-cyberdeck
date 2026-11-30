package jme.util;

/** Нужные Janino методы java.util.Arrays. */
public final class Arrays {

    private Arrays() {
    }

    /** В отличие от J2SE возвращает копию, а не вид на массив: Janino её только читает. */
    public static List asList(Object[] a) {
        ArrayList l = new ArrayList(a.length);
        for (int i = 0; i < a.length; i++) {
            l.add(a[i]);
        }
        return l;
    }

    public static void fill(short[] a, short v) {
        fill(a, 0, a.length, v);
    }

    public static void fill(short[] a, int from, int to, short v) {
        for (int i = from; i < to; i++) {
            a[i] = v;
        }
    }

    public static void fill(byte[] a, byte v) {
        fill(a, 0, a.length, v);
    }

    public static void fill(byte[] a, int from, int to, byte v) {
        for (int i = from; i < to; i++) {
            a[i] = v;
        }
    }

    public static void fill(int[] a, int v) {
        fill(a, 0, a.length, v);
    }

    public static void fill(int[] a, int from, int to, int v) {
        for (int i = from; i < to; i++) {
            a[i] = v;
        }
    }

    /**
     * В CLDC нет рефлексии, создать массив того же типа нельзя.
     * Janino всегда передаёт в toArray массив размера size(), так что
     * сюда попадаем только при ошибке в порте.
     */
    static Object[] newArrayLike(Object[] a, int n) {
        throw new IllegalArgumentException("toArray: array too small (" + a.length + " < " + n + ")");
    }
}
