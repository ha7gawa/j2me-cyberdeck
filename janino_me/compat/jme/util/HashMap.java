package jme.util;

import java.util.NoSuchElementException;

/** Хеш-таблица с цепочками. В отличие от Hashtable допускает null. */
public class HashMap implements Map {

    static final class Node implements Map.Entry {
        final Object key;
        final int hash;
        Object value;
        Node next;

        Node(Object key, int hash, Object value, Node next) {
            this.key = key;
            this.hash = hash;
            this.value = value;
            this.next = next;
        }

        public Object getKey() {
            return key;
        }

        public Object getValue() {
            return value;
        }

        public Object setValue(Object v) {
            Object old = value;
            value = v;
            return old;
        }

        public boolean equals(Object o) {
            if (!(o instanceof Map.Entry)) {
                return false;
            }
            Map.Entry e = (Map.Entry) o;
            return AbstractCollection.eq(key, e.getKey()) && AbstractCollection.eq(value, e.getValue());
        }

        public int hashCode() {
            return (key == null ? 0 : key.hashCode()) ^ (value == null ? 0 : value.hashCode());
        }

        public String toString() {
            return key + "=" + value;
        }
    }

    Node[] table = new Node[16];
    int size;

    public HashMap() {
    }

    public HashMap(Map m) {
        putAll(m);
    }

    static int hash(Object k) {
        int h = k == null ? 0 : k.hashCode();
        return h ^ (h >>> 16);
    }

    Node find(Object key) {
        int h = hash(key);
        for (Node n = table[h & (table.length - 1)]; n != null; n = n.next) {
            if (n.hash == h && AbstractCollection.eq(key, n.key)) {
                return n;
            }
        }
        return null;
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public boolean containsKey(Object key) {
        return find(key) != null;
    }

    public Object get(Object key) {
        Node n = find(key);
        return n == null ? null : n.value;
    }

    public Object put(Object key, Object value) {
        Node n = find(key);
        if (n != null) {
            return n.setValue(value);
        }
        if (size >= table.length * 3 / 4) {
            resize();
        }
        int h = hash(key);
        int i = h & (table.length - 1);
        table[i] = new Node(key, h, value, table[i]);
        size++;
        return null;
    }

    private void resize() {
        Node[] old = table;
        table = new Node[old.length * 2];
        for (int i = 0; i < old.length; i++) {
            for (Node n = old[i]; n != null;) {
                Node next = n.next;
                int j = n.hash & (table.length - 1);
                n.next = table[j];
                table[j] = n;
                n = next;
            }
        }
    }

    public Object remove(Object key) {
        int h = hash(key);
        int i = h & (table.length - 1);
        Node prev = null;
        for (Node n = table[i]; n != null; prev = n, n = n.next) {
            if (n.hash == h && AbstractCollection.eq(key, n.key)) {
                if (prev == null) {
                    table[i] = n.next;
                } else {
                    prev.next = n.next;
                }
                size--;
                return n.value;
            }
        }
        return null;
    }

    public void putAll(Map m) {
        for (Iterator it = m.entrySet().iterator(); it.hasNext();) {
            Map.Entry e = (Map.Entry) it.next();
            put(e.getKey(), e.getValue());
        }
    }

    public void clear() {
        for (int i = 0; i < table.length; i++) {
            table[i] = null;
        }
        size = 0;
    }

    /** Обход узлов; what: 0 ключи, 1 значения, 2 пары. */
    final class NodeIterator implements Iterator {
        final int what;
        int bucket = -1;
        Node next;
        Node last;

        NodeIterator(int what) {
            this.what = what;
            advance(null);
        }

        private void advance(Node from) {
            next = from == null ? null : from.next;
            while (next == null && ++bucket < table.length) {
                next = table[bucket];
            }
        }

        public boolean hasNext() {
            return next != null;
        }

        public Object next() {
            if (next == null) {
                throw new NoSuchElementException();
            }
            last = next;
            advance(next);
            return what == 0 ? last.key : what == 1 ? last.value : (Object) last;
        }

        public void remove() {
            if (last == null) {
                throw new IllegalStateException();
            }
            HashMap.this.remove(last.key);
            last = null;
        }
    }

    final class View extends AbstractCollection implements Set {
        final int what;

        View(int what) {
            this.what = what;
        }

        public Iterator iterator() {
            return new NodeIterator(what);
        }

        public int size() {
            return size;
        }

        public boolean contains(Object o) {
            if (what == 0) {
                return containsKey(o);
            }
            return super.contains(o);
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

    public String toString() {
        return entrySet().toString();
    }
}
