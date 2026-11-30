package jme.util;

/** Нужные Janino методы java.util.Collections. */
public final class Collections {

    private Collections() {
    }

    /** Без обёртки: исходный код Janino такие списки не меняет. */
    public static List unmodifiableList(List l) {
        return l;
    }

    /** На телефоне компилятор работает в одном потоке. */
    public static Map synchronizedMap(Map m) {
        return m;
    }
}
