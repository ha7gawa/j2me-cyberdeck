package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** Диффи-Хеллман против pow() из Python; проверка отказа на плохих ключах. */
public class DhTest {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        String[] f = r.readLine().split(" ");
        r.close();
        byte[] a = PolyTest.unhex(f[1]);
        byte[] b = PolyTest.unhex(f[2]);
        long t0 = System.currentTimeMillis();
        byte[] pa = Dh.publicKey(a);
        byte[] pb = Dh.publicKey(b);
        byte[] sa = Dh.shared(pb, a);
        byte[] sb = Dh.shared(pa, b);
        long dt = System.currentTimeMillis() - t0;
        boolean ok = Tools.hex(pa, 0, 256).equals(f[3]) && Tools.hex(pb, 0, 256).equals(f[4])
                && Tools.hex(sa, 0, 256).equals(f[5]) && Tools.hex(sb, 0, 256).equals(f[5]);
        int rejected = 0;
        byte[][] bad = new byte[3][256];
        bad[1][255] = 1;                              // y = 1
        bad[2] = PolyTest.unhex(f[0]);                // y = p
        for (int i = 0; i < 3; i++) {
            try {
                Dh.shared(bad[i], a);
            } catch (IllegalArgumentException e) {
                rejected++;
            }
        }
        System.out.println("public keys and shared secret equal Python: " + ok + " (4 modpow, " + dt + " ms on PC)");
        System.out.println("bad peer keys rejected (0, 1, p): " + rejected + "/3");
        System.out.println(ok && rejected == 3 ? "ALL DH OK" : "SOME FAILED");
    }
}
