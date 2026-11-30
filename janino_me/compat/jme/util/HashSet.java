package jme.util;

/** Множество на HashMap. */
public class HashSet extends AbstractCollection implements Set {

    private static final Object PRESENT = new Object();
    private final HashMap map = new HashMap();

    public HashSet() {
    }

    public HashSet(Collection c) {
        addAll(c);
    }

    public Iterator iterator() {
        return map.keySet().iterator();
    }

    public int size() {
        return map.size();
    }

    public boolean contains(Object o) {
        return map.containsKey(o);
    }

    public boolean add(Object o) {
        return map.put(o, PRESENT) == null;
    }

    public boolean remove(Object o) {
        return map.remove(o) == PRESENT;
    }

    public void clear() {
        map.clear();
    }

    public boolean equals(Object o) {
        if (!(o instanceof Set)) {
            return false;
        }
        Set s = (Set) o;
        return s.size() == size() && containsAll(s);
    }

    public int hashCode() {
        int h = 0;
        for (Iterator it = iterator(); it.hasNext();) {
            Object e = it.next();
            h += e == null ? 0 : e.hashCode();
        }
        return h;
    }
}
