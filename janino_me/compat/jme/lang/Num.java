package jme.lang;

/**
 * Замена java.lang.Number: в CLDC 1.1 у Integer, Long, Float, Double,
 * Byte и Short нет общего предка. Вызовы ((Number) x).intValue()
 * в порте заменены на Num.intValue(x).
 */
public final class Num {

    private Num() {
    }

    public static boolean is(Object o) {
        return o instanceof Integer || o instanceof Long || o instanceof Float
            || o instanceof Double || o instanceof Byte || o instanceof Short;
    }

    public static long longValue(Object o) {
        if (o instanceof Integer) {
            return ((Integer) o).intValue();
        }
        if (o instanceof Long) {
            return ((Long) o).longValue();
        }
        if (o instanceof Float) {
            return (long) ((Float) o).floatValue();
        }
        if (o instanceof Double) {
            return (long) ((Double) o).doubleValue();
        }
        if (o instanceof Byte) {
            return ((Byte) o).byteValue();
        }
        if (o instanceof Short) {
            return ((Short) o).shortValue();
        }
        throw new ClassCastException("not a number: " + o);
    }

    public static double doubleValue(Object o) {
        if (o instanceof Float) {
            return ((Float) o).floatValue();
        }
        if (o instanceof Double) {
            return ((Double) o).doubleValue();
        }
        return longValue(o);
    }

    public static float floatValue(Object o) {
        if (o instanceof Float) {
            return ((Float) o).floatValue();
        }
        if (o instanceof Double) {
            return (float) ((Double) o).doubleValue();
        }
        return longValue(o);
    }

    public static int intValue(Object o) {
        if (o instanceof Float) {
            return (int) ((Float) o).floatValue();
        }
        if (o instanceof Double) {
            return (int) ((Double) o).doubleValue();
        }
        return (int) longValue(o);
    }

    public static short shortValue(Object o) {
        return (short) intValue(o);
    }

    public static byte byteValue(Object o) {
        return (byte) intValue(o);
    }
}
