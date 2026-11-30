package sprav;
// Сравнение ускоренных X25519/ChaCha20 со старыми версиями (копии OldX25519/OldChaCha20 рядом).
// Запуск: javac -d out src/sprav/X25519.java src/sprav/ChaCha20.java test/sprav/Old*.java test/sprav/FieldEqTest.java; java -Xint -cp out sprav.FieldEqTest

import java.util.Random;

/** Новые mul/sqr/inv X25519 и ChaCha20.block против старых: побитно; векторы RFC 7748; скорость. */
public class FieldEqTest {
    static int fails;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "OK   " : "FAIL ") + what);
        if (!ok) {
            fails++;
        }
    }

    static long[] rnd(Random r, int kind) {
        long[] a = new long[16];
        for (int i = 0; i < 16; i++) {
            switch (kind) {
                case 0: a[i] = r.nextInt(1 << 16); break;                          // после переноса
                case 1: a[i] = r.nextInt(1 << 17); break;                          // после сложения
                case 2: a[i] = r.nextInt(1 << 17) - (1 << 16); break;              // после вычитания
                case 3: a[i] = (r.nextBoolean() ? 1 : -1) * ((1 << 17) - 1); break; // края
                default: a[i] = 0xFFFF; break;
            }
        }
        return a;
    }

    static boolean same(long[] a, long[] b) {
        for (int i = 0; i < 16; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        return true;
    }

    static String hex(byte[] b) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < b.length; i++) {
            sb.append(Integer.toHexString(256 + (b[i] & 255)).substring(1));
        }
        return sb.toString();
    }

    public static void main(String[] x) {
        X25519 nf = new X25519();
        OldX25519 of = new OldX25519();
        Random r = new Random(12345);
        int bad = 0;
        int badSq = 0;
        for (int n = 0; n < 200000; n++) {
            long[] a = rnd(r, n % 5);
            long[] b = rnd(r, (n / 5) % 5);
            long[] o1 = new long[16];
            long[] o2 = new long[16];
            nf.mul(o1, a, b);
            of.mul(o2, a, b);
            if (!same(o1, o2)) {
                bad++;
            }
            nf.sqr(o1, a);
            of.mul(o2, a, a);
            if (!same(o1, o2)) {
                badSq++;
            }
        }
        check("mul: 200000 случайных пар побитно как раньше (расхождений " + bad + ")", bad == 0);
        check("sqr: как mul(a, a) раньше (расхождений " + badSq + ")", badSq == 0);
        int badInv = 0;
        for (int n = 0; n < 300; n++) {
            long[] a = rnd(r, n % 4);
            long[] i1 = new long[16];
            long[] i2 = new long[16];
            nf.inv(i1, a);
            of.inv(i2, a);
            byte[] p1 = new byte[32];
            byte[] p2 = new byte[32];
            X25519.pack(p1, i1);
            OldX25519.pack(p2, i2);
            if (!hex(p1).equals(hex(p2))) {
                badInv++;
            }
        }
        check("inv: цепочка = старый способ на 300 числах (расхождений " + badInv + ")", badInv == 0);
        // RFC 7748, 5.2: k = u = 9, 1 и 1000 итераций
        byte[] k = new byte[32];
        byte[] u = new byte[32];
        k[0] = 9;
        u[0] = 9;
        long t0 = System.currentTimeMillis();
        for (int i = 1; i <= 1000; i++) {
            byte[] nk = X25519.scalarMult(k, u);
            u = k;
            k = nk;
            if (i == 1) {
                check("RFC 7748, 1 итерация", hex(k).equals("422c8e7a6227d7bca1350b3e2bb7279f7897b87bb6854b783c60e80311ae3079"));
            }
        }
        long tNew = System.currentTimeMillis() - t0;
        check("RFC 7748, 1000 итераций", hex(k).equals("684cf59ba83309552800ef566f2f4d3c1c3887c49360e3875f2eb94d99532c51"));
        // скорость старого на 100 итерациях
        byte[] k2 = new byte[32];
        byte[] u2 = new byte[32];
        k2[0] = 9;
        u2[0] = 9;
        t0 = System.currentTimeMillis();
        for (int i = 0; i < 100; i++) {
            byte[] nk = OldX25519.scalarMult(k2, u2);
            u2 = k2;
            k2 = nk;
        }
        long tOld = (System.currentTimeMillis() - t0) * 10;
        System.out.println("     X25519: старый " + tOld / 1000.0 + " мс, новый " + tNew / 1000.0 + " мс на умножение точки");
        // ChaCha20
        int badC = 0;
        byte[] o1 = new byte[64];
        byte[] o2 = new byte[64];
        for (int n = 0; n < 20000; n++) {
            byte[] key = new byte[32];
            byte[] nonce = new byte[12];
            r.nextBytes(key);
            r.nextBytes(nonce);
            int ctr = n < 10 ? -1 - n : r.nextInt();
            ChaCha20.block(key, ctr, nonce, o1);
            OldChaCha20.block(key, ctr, nonce, o2);
            if (!hex(o1).equals(hex(o2))) {
                badC++;
            }
        }
        check("ChaCha20.block: 20000 блоков как раньше (расхождений " + badC + ")", badC == 0);
        byte[] key = new byte[32];
        byte[] nonce = new byte[12];
        t0 = System.currentTimeMillis();
        for (int n = 0; n < 20000; n++) {
            ChaCha20.block(key, n, nonce, o1);
        }
        long cn = System.currentTimeMillis() - t0;
        t0 = System.currentTimeMillis();
        for (int n = 0; n < 20000; n++) {
            OldChaCha20.block(key, n, nonce, o2);
        }
        long co = System.currentTimeMillis() - t0;
        System.out.println("     ChaCha20: старый " + co + " мс, новый " + cn + " мс на 20000 блоков");
        System.out.println(fails == 0 ? "ALL OK" : "FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
