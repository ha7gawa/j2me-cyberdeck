package jme.util;

import java.util.NoSuchElementException;

/**
 * Упорядоченная карта на отсортированных массивах ключей и значений.
 * В CLDC нет Comparable, поэтому сравнение умеет String и Integer:
 * Janino кладёт сюда только их (имена полей и метки case).
 * Вставка O(n), для компилятора этого хватает.
 */
public class TreeMap implements SortedMap {

    private Object[] keys = new Object[8];
    private Object[] vals = new Object[8];
    private int size;

    public TreeMap() {
    }

    static int compare(Object a, Object b) {
        if (a instanceof Integer && b instanceof Integer) {
            int x = ((Integer) a).intValue();
            int y = ((Integer) b).intValue();
            return x < y ? -1 : x == y ? 0 : 1;
        }
        if (a instanceof String && b instanceof String) {
            return ((String) a).compareTo((String) b);
        }
        throw new ClassCastException("TreeMap: only String or Integer keys");
    }

    /** Бинарный поиск: индекс ключа или -(место вставки) - 1. */
    private int search(Object key) {
        int lo = 0;
        int hi = size - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int c = compare(keys[mid], key);
            if (c < 0) {
                lo = mid + 1;
            } else if (c > 0) {
                hi = mid - 1;
            } else {
                return mid;
            }
        }
        return -(lo + 1);
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public boolean containsKey(Object key) {
        return search(key) >= 0;
    }

    public Object get(Object key) {
        int i = search(key);
        return i >= 0 ? vals[i] : null;
    }

    public Object put(Object key, Object value) {
        int i = search(key);
        if (i >= 0) {
            Object old = vals[i];
            vals[i] = value;
            return old;
        }
        i = -i - 1;
        if (size == keys.length) {
            Object[] k = new Object[size * 2];
            Object[] v = new Object[size * 2];
            System.arraycopy(keys, 0, k, 0, size);
            System.arraycopy(vals, 0, v, 0, size);
            keys = k;
            vals = v;
        }
        System.arraycopy(keys, i, keys, i + 1, size - i);
        System.arraycopy(vals, i, vals, i + 1, size - i);
        keys[i] = key;
        vals[i] = value;
        size++;
        return null;
    }

    private void removeAt(int i) {
        System.arraycopy(keys, i + 1, keys, i, size - i - 1);
        System.arraycopy(vals, i + 1, vals, i, size - i - 1);
        size--;
        keys[size] = null;
        vals[size] = null;
    }

    public Object remove(Object key) {
        int i = search(key);
        if (i < 0) {
            return null;
        }
        Object old = vals[i];
        removeAt(i);
        return old;
    }

    public void putAll(Map m) {
        for (Iterator it = m.entrySet().iterator(); it.hasNext();) {
            Map.Entry e = (Map.Entry) it.next();
            put(e.getKey(), e.getValue());
        }
    }

    public void clear() {
        for (int i = 0; i < size; i++) {
            keys[i] = null;
            vals[i] = null;
        }
        size = 0;
    }

    public Object firstKey() {
        if (size == 0) {
            throw new NoSuchElementException();
        }
        return keys[0];
    }

    public Object lastKey() {
        if (size == 0) {
            throw new NoSuchElementException();
        }
        return keys[size - 1];
    }

    final class Entry implements Map.Entry {
        final int i;

        Entry(int i) {
            this.i = i;
        }

        public Object getKey() {
            return keys[i];
        }

        public Object getValue() {
            return vals[i];
        }

        public Object setValue(Object v) {
            Object old = vals[i];
            vals[i] = v;
            return old;
        }
    }

    /** Обход по возрастанию ключей; what: 0 ключи, 1 значения, 2 пары. */
    final class View extends AbstractCollection implements Set {
        final int what;

        View(int what) {
            this.what = what;
        }

        public int size() {
            return size;
        }

        public Iterator iterator() {
            return new Iterator() {
                int i;
                int last = -1;

                public boolean hasNext() {
                    return i < size;
                }

                public Object next() {
                    if (i >= size) {
                        throw new NoSuchElementException();
                    }
                    last = i++;
                    return what == 0 ? keys[last] : what == 1 ? vals[last] : (Object) new Entry(last);
                }

                public void remove() {
                    if (last < 0) {
                        throw new IllegalStateException();
                    }
                    removeAt(last);
                    i = last;
                    last = -1;
                }
            };
        }
    }

    public Set keySet() {
        return new View(0);
    }

    public Collection values() {
        return new View(1);
    }

    public Set entrySet() {
        return new View(2);
    }
}
