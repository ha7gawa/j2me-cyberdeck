package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** SHA-256 и HMAC-SHA256 против hashlib/hmac Python (файл векторов), плюс подача кусками. */
public class ShaTest {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int sha = 0, shaBad = 0, chunkBad = 0, mac = 0, macBad = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            if (f[0].equals("sha")) {
                byte[] m = PolyTest.unhex(f[1]);
                if (!Tools.hex(Sha256.hash(m, 0, m.length), 0, 32).equals(f[2])) {
                    shaBad++;
                }
                Sha256 s = new Sha256();
                int off = 0;
                int step = 1;
                while (off < m.length) {
                    int n = Math.min(step, m.length - off);
                    s.update(m, off, n);
                    off += n;
                    step = step * 3 % 71 + 1;
                }
                if (!Tools.hex(s.digest(), 0, 32).equals(f[2])) {
                    chunkBad++;
                }
                sha++;
            } else {
                byte[] k = PolyTest.unhex(f[1]);
                byte[] m = PolyTest.unhex(f[2]);
                if (!Tools.hex(Sha256.hmac(k, m, 0, m.length), 0, 32).equals(f[3])) {
                    macBad++;
                }
                mac++;
            }
        }
        r.close();
        System.out.println("sha256: " + sha + " vectors, mismatches " + shaBad + ", chunked mismatches " + chunkBad);
        System.out.println("hmac-sha256: " + mac + " vectors, mismatches " + macBad);
        System.out.println(shaBad + chunkBad + macBad == 0 ? "ALL SHA OK" : "SOME FAILED");
    }
}
