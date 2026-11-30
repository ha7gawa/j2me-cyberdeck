package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** Inflate против zlib Python: все уровни сжатия, несжатые блоки, фиксированный Хаффман, порча. */
public class InflateTest {
    static void check0() throws Exception {
        byte[] g = Inflate.zlib(PolyTest.unhex("789c4b4c4a4e4949cdcc4c4bcd2f4a4e4d05002f7b05ff"));
        System.out.println("исходник: " + new String(g, "UTF-8"));
    }

    public static void main(String[] a) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(a[0]));
        String line;
        int ok = 0, bad = 0;
        while ((line = r.readLine()) != null) {
            int p = line.indexOf('|');
            byte[] z = PolyTest.unhex(line.substring(0, p));
            String want = line.substring(p + 1);
            try {
                byte[] got = Inflate.zlib(z);
                if (Tools.hex(got, 0, got.length).equals(want)) ok++; else { bad++; System.out.println("FAIL len " + want.length() / 2); }
            } catch (RuntimeException e) {
                bad++;
                System.out.println("FAIL " + e + " len " + want.length() / 2);
            }
        }
        r.close();
        // порча: сначала исходник распаковывается, потом каждый изменённый байт должен давать ошибку
        check0();
        byte[] z = PolyTest.unhex("789c4b4c4a4e4949cdcc4c4bcd2f4a4e4d05002f7b05ff");
        int caught = 0;
        for (int i = 2; i < z.length - 4; i++) {
            byte[] t = new byte[z.length];
            System.arraycopy(z, 0, t, 0, z.length);
            t[i] ^= 0x10;
            try {
                Inflate.zlib(t);
            } catch (RuntimeException e) {
                caught++;
            }
        }
        System.out.println("порча: поймано " + caught + " из " + (z.length - 6));
        System.out.println(bad == 0 ? "ALL INFLATE OK (" + ok + " vectors)" : "SOME FAILED: " + bad);
    }
}
