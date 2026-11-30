// Примеры из Справочника: «Алгоритмы 1» (CLDC 1.1 / JME Javac)
// Двоичный поиск и три сортировки: вставками, слиянием и быстрая.
public class AlgSort {

    static int binSearch(int[] a, int x) {
        int lo = 0, hi = a.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] < x) {
                lo = mid + 1;
            } else if (a[mid] > x) {
                hi = mid - 1;
            } else {
                return mid;
            }
        }
        return -1;
    }

    static void insertionSort(int[] a, int n) {
        for (int i = 1; i < n; i++) {
            int v = a[i], j = i - 1;
            while (j >= 0 && a[j] > v) {
                a[j + 1] = a[j];
                j--;
            }
            a[j + 1] = v;
        }
    }

    static void mergeSort(int[] a, int[] tmp, int l, int r) {
        if (r - l <= 1) {
            return;
        }
        int m = (l + r) >>> 1;
        mergeSort(a, tmp, l, m);
        mergeSort(a, tmp, m, r);
        int i = l, j = m, k = l;
        while (i < m && j < r) {
            tmp[k++] = (a[i] <= a[j]) ? a[i++] : a[j++];
        }
        while (i < m) {
            tmp[k++] = a[i++];
        }
        while (j < r) {
            tmp[k++] = a[j++];
        }
        System.arraycopy(tmp, l, a, l, r - l);
    }

    static void quickSort(int[] a, int l, int r) {
        if (l >= r) {
            return;
        }
        int pivot = a[(l + r) >>> 1];
        int i = l, j = r;
        while (i <= j) {
            while (a[i] < pivot) {
                i++;
            }
            while (a[j] > pivot) {
                j--;
            }
            if (i <= j) {
                int t = a[i];
                a[i] = a[j];
                a[j] = t;
                i++;
                j--;
            }
        }
        if (l < j) {
            quickSort(a, l, j);
        }
        if (i < r) {
            quickSort(a, i, r);
        }
    }

    static int[] copy(int[] src) {
        int[] r = new int[src.length];
        System.arraycopy(src, 0, r, 0, src.length);
        return r;
    }

    static String fmt(int[] a) {
        StringBuffer sb = new StringBuffer("[");
        for (int i = 0; i < a.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(a[i]);
        }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        int[] src = {42, 7, 19, 3, 25, 19, 1, 88, 12};
        System.out.println("Исходный: " + fmt(src));

        int[] a1 = copy(src);
        insertionSort(a1, a1.length);
        System.out.println("Вставки:  " + fmt(a1));

        int[] a2 = copy(src);
        mergeSort(a2, new int[a2.length], 0, a2.length);
        System.out.println("Слияние:  " + fmt(a2));

        int[] a3 = copy(src);
        quickSort(a3, 0, a3.length - 1);
        System.out.println("Быстрая:  " + fmt(a3));

        System.out.println("binSearch(25) -> idx " + binSearch(a3, 25));
        System.out.println("binSearch(50) -> idx " + binSearch(a3, 50));
    }
}
