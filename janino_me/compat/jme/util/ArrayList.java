package jme.util;

import java.util.NoSuchElementException;

/** Список на массиве. Итераторы поддерживают remove/set/add. */
public class ArrayList extends AbstractCollection implements List {

    private Object[] data;
    private int size;

    public ArrayList() {
        this(10);
    }

    public ArrayList(int capacity) {
        data = new Object[capacity < 1 ? 1 : capacity];
    }

    public ArrayList(Collection c) {
        this(c.size() + 1);
        addAll(c);
    }

    private void grow(int need) {
        if (need > data.length) {
            int n = data.length * 2;
            if (n < need) {
                n = need;
            }
            Object[] d = new Object[n];
            System.arraycopy(data, 0, d, 0, size);
            data = d;
        }
    }

    private void check(int i) {
        if (i < 0 || i >= size) {
            throw new IndexOutOfBoundsException("Index: " + i + ", size: " + size);
        }
    }

    public int size() {
        return size;
    }

    public Object get(int i) {
        check(i);
        return data[i];
    }

    public Object set(int i, Object o) {
        check(i);
        Object old = data[i];
        data[i] = o;
        return old;
    }

    public boolean add(Object o) {
        grow(size + 1);
        data[size++] = o;
        return true;
    }

    public void add(int i, Object o) {
        if (i < 0 || i > size) {
            throw new IndexOutOfBoundsException("Index: " + i + ", size: " + size);
        }
        grow(size + 1);
        System.arraycopy(data, i, data, i + 1, size - i);
        data[i] = o;
        size++;
    }

    public Object remove(int i) {
        check(i);
        Object old = data[i];
        System.arraycopy(data, i + 1, data, i, size - i - 1);
        data[--size] = null;
        return old;
    }

    public boolean remove(Object o) {
        int i = indexOf(o);
        if (i < 0) {
            return false;
        }
        remove(i);
        return true;
    }

    public void clear() {
        for (int i = 0; i < size; i++) {
            data[i] = null;
        }
        size = 0;
    }

    public int indexOf(Object o) {
        for (int i = 0; i < size; i++) {
            if (eq(o, data[i])) {
                return i;
            }
        }
        return -1;
    }

    public int lastIndexOf(Object o) {
        for (int i = size - 1; i >= 0; i--) {
            if (eq(o, data[i])) {
                return i;
            }
        }
        return -1;
    }

    public boolean contains(Object o) {
        return indexOf(o) >= 0;
    }

    public Iterator iterator() {
        return new Itr(0);
    }

    public ListIterator listIterator() {
        return new Itr(0);
    }

    public ListIterator listIterator(int i) {
        if (i < 0 || i > size) {
            throw new IndexOutOfBoundsException("Index: " + i);
        }
        return new Itr(i);
    }

    public boolean equals(Object o) {
        if (!(o instanceof List)) {
            return false;
        }
        List l = (List) o;
        if (l.size() != size) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            if (!eq(data[i], l.get(i))) {
                return false;
            }
        }
        return true;
    }

    public int hashCode() {
        int h = 1;
        for (int i = 0; i < size; i++) {
            h = 31 * h + (data[i] == null ? 0 : data[i].hashCode());
        }
        return h;
    }

    private final class Itr implements ListIterator {
        int cursor;
        int last = -1;

        Itr(int start) {
            cursor = start;
        }

        public boolean hasNext() {
            return cursor < size;
        }

        public Object next() {
            if (cursor >= size) {
                throw new NoSuchElementException();
            }
            last = cursor;
            return data[cursor++];
        }

        public boolean hasPrevious() {
            return cursor > 0;
        }

        public Object previous() {
            if (cursor <= 0) {
                throw new NoSuchElementException();
            }
            last = --cursor;
            return data[cursor];
        }

        public int nextIndex() {
            return cursor;
        }

        public int previousIndex() {
            return cursor - 1;
        }

        public void remove() {
            if (last < 0) {
                throw new IllegalStateException();
            }
            ArrayList.this.remove(last);
            if (last < cursor) {
                cursor--;
            }
            last = -1;
        }

        public void set(Object o) {
            if (last < 0) {
                throw new IllegalStateException();
            }
            data[last] = o;
        }

        public void add(Object o) {
            ArrayList.this.add(cursor++, o);
            last = -1;
        }
    }
}
