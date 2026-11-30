package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** PBKDF2 против hashlib.pbkdf2_hmac, HKDF против openssl kdf (включая пример 1 RFC 5869). */
public class KdfTest {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int pb = 0, pbBad = 0, hk = 0, hkBad = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            if (f[0].equals("pbkdf2")) {
                byte[] got = Kdf.pbkdf2(PolyTest.unhex(f[1]), PolyTest.unhex(f[2]),
                        Integer.parseInt(f[3]), Integer.parseInt(f[4]));
                if (!Tools.hex(got, 0, got.length).equals(f[5])) {
                    pbBad++;
                }
                pb++;
            } else {
                int len = Integer.parseInt(f[4]);
                byte[] got = Kdf.hkdf(PolyTest.unhex(f[2]), PolyTest.unhex(f[1]), PolyTest.unhex(f[3]), len);
                if (!Tools.hex(got, 0, len).equals(f[5])) {
                    hkBad++;
                }
                hk++;
            }
        }
        r.close();
        System.out.println("pbkdf2: " + pb + " vectors, mismatches " + pbBad);
        System.out.println("hkdf: " + hk + " vectors (1 from RFC 5869), mismatches " + hkBad);
        System.out.println(pbBad + hkBad == 0 ? "ALL KDF OK" : "SOME FAILED");
    }
}
