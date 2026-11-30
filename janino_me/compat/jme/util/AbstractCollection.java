package jme.util;

/** Общие методы коллекций через iterator() и size(). */
public abstract class AbstractCollection implements Collection {

    public abstract Iterator iterator();

    public abstract int size();

    public boolean isEmpty() {
        return size() == 0;
    }

    public boolean contains(Object o) {
        for (Iterator it = iterator(); it.hasNext();) {
            if (eq(o, it.next())) {
                return true;
            }
        }
        return false;
    }

    public Object[] toArray() {
        return toArray(new Object[size()]);
    }

    /** Как в J2SE: если массив мал, создаётся новый того же типа элементов. */
    public Object[] toArray(Object[] a) {
        int n = size();
        if (a.length < n) {
            a = Arrays.newArrayLike(a, n);
        }
        int i = 0;
        for (Iterator it = iterator(); it.hasNext();) {
            a[i++] = it.next();
        }
        if (a.length > n) {
            a[n] = null;
        }
        return a;
    }

    public boolean add(Object o) {
        throw new RuntimeException("add: not supported");
    }

    public boolean remove(Object o) {
        for (Iterator it = iterator(); it.hasNext();) {
            if (eq(o, it.next())) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    public boolean containsAll(Collection c) {
        for (Iterator it = c.iterator(); it.hasNext();) {
            if (!contains(it.next())) {
                return false;
            }
        }
        return true;
    }

    public boolean addAll(Collection c) {
        boolean changed = false;
        for (Iterator it = c.iterator(); it.hasNext();) {
            if (add(it.next())) {
                changed = true;
            }
        }
        return changed;
    }

    public boolean removeAll(Collection c) {
        boolean changed = false;
        for (Iterator it = iterator(); it.hasNext();) {
            if (c.contains(it.next())) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    public void clear() {
        for (Iterator it = iterator(); it.hasNext();) {
            it.next();
            it.remove();
        }
    }

    public String toString() {
        StringBuffer sb = new StringBuffer("[");
        for (Iterator it = iterator(); it.hasNext();) {
            sb.append(it.next());
            if (it.hasNext()) {
                sb.append(", ");
            }
        }
        return sb.append(']').toString();
    }

    static boolean eq(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }
}
