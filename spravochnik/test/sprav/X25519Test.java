package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** X25519 против эталона: векторы RFC 7748, сверка с OpenSSL, случайные; плюс 1000 итераций. */
public class X25519Test {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int n = 0, bad = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            byte[] out = X25519.scalarMult(PolyTest.unhex(f[1]), PolyTest.unhex(f[2]));
            if (!Tools.hex(out, 0, 32).equals(f[3])) {
                bad++;
                if (bad < 3) {
                    System.out.println("FAIL " + line);
                }
            }
            n++;
        }
        r.close();
        // RFC 7748 5.2: k = u = 9, k <- X25519(k, u), u <- старое k; после 1000 шагов
        byte[] k = new byte[32];
        byte[] u = new byte[32];
        k[0] = 9;
        u[0] = 9;
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < 1000; i++) {
            byte[] nk = X25519.scalarMult(k, u);
            u = k;
            k = nk;
        }
        long dt = System.currentTimeMillis() - t0;
        boolean it = Tools.hex(k, 0, 32).equals("684cf59ba83309552800ef566f2f4d3c1c3887c49360e3875f2eb94d99532c51");
        System.out.println("x25519: " + n + " vectors, mismatches " + bad);
        System.out.println("1000 iterations (RFC 7748): " + (it ? "OK" : "FAIL") + ", " + dt + " ms on PC");
        System.out.println(bad == 0 && it ? "ALL X25519 OK" : "SOME FAILED");
    }
}
