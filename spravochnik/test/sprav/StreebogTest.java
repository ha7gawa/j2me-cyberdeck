package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** Стрибог против эталона (примеры RFC 6986 + случайные), целиком и кусками. */
public class StreebogTest {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int n = 0, bad = 0, chunkBad = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            int bits = Integer.parseInt(f[0]);
            byte[] m = PolyTest.unhex(f[1]);
            String want = f[2];
            if (!Tools.hex(Streebog.hash(bits, m, 0, m.length), 0, bits / 8).equals(want)) {
                bad++;
                if (bad < 3) {
                    System.out.println("FAIL " + bits + " len " + m.length);
                }
            }
            Streebog s = new Streebog(bits);
            int off = 0;
            int step = 5;
            while (off < m.length) {
                int k = Math.min(step, m.length - off);
                s.update(m, off, k);
                off += k;
                step = step * 7 % 97 + 1;
            }
            if (!Tools.hex(s.digest(), 0, bits / 8).equals(want)) {
                chunkBad++;
            }
            n++;
        }
        r.close();
        System.out.println("streebog: " + n + " vectors (4 from RFC 6986), mismatches " + bad
                + ", chunked mismatches " + chunkBad);
        System.out.println(bad + chunkBad == 0 ? "ALL STREEBOG OK" : "SOME FAILED");
    }
}
