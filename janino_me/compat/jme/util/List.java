package jme.util;

public interface List extends Collection {
    Object get(int index);

    Object set(int index, Object o);

    void add(int index, Object o);

    Object remove(int index);

    int indexOf(Object o);

    int lastIndexOf(Object o);

    ListIterator listIterator();

    ListIterator listIterator(int index);
}
