// Примеры из Справочника: «Алгоритмы 1» (CLDC 1.1 / JME Javac)
// Стек (LIFO), кольцевой буфер (FIFO) и min-куча на плоских int[] без new.
public class StructDemo {

    // Min-куча в массиве int[]
    static int heapPush(int[] h, int n, int val) {
        int i = n;
        h[i] = val;
        while (i > 0) {
            int p = (i - 1) >>> 1;
            if (h[p] <= h[i]) {
                break;
            }
            int t = h[p];
            h[p] = h[i];
            h[i] = t;
            i = p;
        }
        return n + 1;
    }

    static int heapPop(int[] h, int n) {
        int top = h[0];
        n--;
        h[0] = h[n];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, sm = i;
            if (l < n && h[l] < h[sm]) {
                sm = l;
            }
            if (r < n && h[r] < h[sm]) {
                sm = r;
            }
            if (sm == i) {
                break;
            }
            int t = h[i];
            h[i] = h[sm];
            h[sm] = t;
            i = sm;
        }
        return top;
    }

    public static void main(String[] args) {
        // 1. Стек LIFO
        int[] st = new int[8];
        int top = 0;
        st[top++] = 10;
        st[top++] = 20;
        st[top++] = 30;
        System.out.println("Стек LIFO pop: " + st[--top] + ", " + st[--top] + ", " + st[--top]);

        // 2. Кольцевой буфер FIFO размера 8 (маска & 7)
        int[] q = new int[8];
        int head = 0, tail = 0;
        for (int i = 1; i <= 5; i++) {
            q[tail] = i * 100;
            tail = (tail + 1) & 7;
        }
        StringBuffer sb = new StringBuffer("FIFO очередь: ");
        while (head != tail) {
            sb.append(q[head]).append(' ');
            head = (head + 1) & 7;
        }
        System.out.println(sb.toString());

        // 3. Min-куча (задача 4 из главы: [2,7,5,10,9,8] + вставка 4)
        int[] heap = new int[16];
        int hn = 0;
        int[] vals = {2, 7, 5, 10, 9, 8, 4};
        for (int i = 0; i < vals.length; i++) {
            hn = heapPush(heap, hn, vals[i]);
        }
        StringBuffer hs = new StringBuffer("Min-куча извлечение: ");
        while (hn > 0) {
            hs.append(heapPop(heap, hn)).append(' ');
            hn--;
        }
        System.out.println(hs.toString());
    }
}
