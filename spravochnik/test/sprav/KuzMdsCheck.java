package sprav;

/** Проверка утверждения из главы: L от блока с одним ненулевым байтом даёт 16 ненулевых байтов. */
public class KuzMdsCheck {
    public static void main(String[] args) {
        int bad = 0;
        int minWeight = 16;
        for (int pos = 0; pos < 16; pos++) {
            for (int v = 1; v < 256; v++) {
                byte[] a = new byte[16];
                a[pos] = (byte) v;
                Kuznechik.l(a);
                int w = 0;
                for (int i = 0; i < 16; i++) if (a[i] != 0) w++;
                if (w < minWeight) minWeight = w;
                if (w != 16) bad++;
            }
        }
        // два ненулевых байта: вес выхода должен быть не меньше 15
        int min2 = 16;
        for (int p = 0; p < 16; p++) for (int q = p + 1; q < 16; q++) for (int v = 1; v < 256; v += 17) for (int u = 1; u < 256; u += 13) {
            byte[] a = new byte[16];
            a[p] = (byte) v;
            a[q] = (byte) u;
            Kuznechik.l(a);
            int w = 0;
            for (int i = 0; i < 16; i++) if (a[i] != 0) w++;
            if (w < min2) min2 = w;
        }
        System.out.println("one-byte inputs: min output weight " + minWeight + ", bad " + bad
                + " | two-byte sample: min weight " + min2 + " (MDS needs >= 15)");
    }
}
