package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** BLAKE2b и scrypt против hashlib, Argon2d/i/id против RFC 9106. */
public class PwTest {
    public static void main(String[] a) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(a[0]));
        String line;
        int ok = 0;
        int bad = 0;
        while ((line = r.readLine()) != null) {
            String[] p = line.split("\\|", -1);
            String got;
            String want;
            if (p[0].equals("b2")) {
                byte[] m = PolyTest.unhex(p[1]);
                byte[] k = PolyTest.unhex(p[2]);
                Blake2b b = new Blake2b(Integer.parseInt(p[3]), k.length == 0 ? null : k);
                // кусками, чтобы проверить границы блоков
                int off = 0;
                int step = 5;
                while (off < m.length) {
                    int n = Math.min(step, m.length - off);
                    b.update(m, off, n);
                    off += n;
                    step = step * 2 + 1;
                }
                byte[] d = b.digest();
                got = Tools.hex(d, 0, d.length);
                want = p[4];
            } else if (p[0].equals("sc")) {
                byte[] d = Scrypt.derive(PolyTest.unhex(p[1]), PolyTest.unhex(p[2]),
                        Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5]),
                        Integer.parseInt(p[6]));
                got = Tools.hex(d, 0, d.length);
                want = p[7];
            } else {
                byte[] pwd = new byte[32];
                byte[] salt = new byte[16];
                byte[] sec = new byte[8];
                byte[] ad = new byte[12];
                java.util.Arrays.fill(pwd, (byte) 1);
                java.util.Arrays.fill(salt, (byte) 2);
                java.util.Arrays.fill(sec, (byte) 3);
                java.util.Arrays.fill(ad, (byte) 4);
                int type = Integer.parseInt(p[1]);
                byte[] d = Argon2.hash(type, pwd, salt, sec, ad, 32, 3, 4, 32);
                got = Tools.hex(d, 0, d.length);
                want = p[2];
                System.out.println((got.equals(want) ? "OK   " : "FAIL ") + "Argon2 тип " + type + " RFC 9106");
            }
            if (got.equals(want)) {
                ok++;
            } else {
                bad++;
                System.out.println("FAIL " + p[0] + " " + line.substring(0, Math.min(60, line.length())));
            }
        }
        r.close();
        System.out.println(bad == 0 ? "ALL PW OK (" + ok + " vectors)" : "SOME FAILED: " + bad);
    }
}
