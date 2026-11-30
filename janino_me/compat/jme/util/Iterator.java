package jme.util;

/** Минимальная замена java.util.Iterator для CLDC 1.1. */
public interface Iterator {
    boolean hasNext();

    Object next();

    void remove();
}
