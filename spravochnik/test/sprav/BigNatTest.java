package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** modPow против pow() из Python: строки "pow base exp mod result" (hex big-endian). */
public class BigNatTest {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int n = 0, bad = 0;
        long tMax = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            byte[] mod = PolyTest.unhex(f[3]);
            int limbs = (mod.length + 3) / 4;
            BigNat.Mod m = new BigNat.Mod(BigNat.fromBytes(mod, limbs));
            long t0 = System.nanoTime();
            int[] res = m.pow(BigNat.fromBytes(PolyTest.unhex(f[1]), limbs), PolyTest.unhex(f[2]));
            tMax = Math.max(tMax, System.nanoTime() - t0);
            String got = Tools.hex(BigNat.toBytes(res, mod.length), 0, mod.length);
            if (!got.equals(f[4])) {
                bad++;
                if (bad < 3) {
                    System.out.println("FAIL bits " + mod.length * 8 + "\n got " + got + "\nwant " + f[4]);
                }
            }
            n++;
        }
        r.close();
        System.out.println("modpow: " + n + " vectors, mismatches " + bad + ", slowest " + tMax / 1000000 + " ms on PC");
        System.out.println(bad == 0 ? "ALL BIGNAT OK" : "SOME FAILED");
    }
}
