package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/**
 * Имитовставка: конструкция CMAC против OpenSSL (на AES) и примеры ГОСТ Р 34.13-2015.
 * MGM: все 4 примера RFC 9058, подделки отвергаются.
 */
public class GostModesTest {
    static int ok = 0;
    static int bad = 0;

    static void check(String what, boolean c) {
        if (c) {
            ok++;
        } else {
            bad++;
            System.out.println("FAIL " + what);
        }
    }

    static String hex(byte[] b) {
        return Tools.hex(b, 0, b.length);
    }

    public static void main(String[] a) throws Exception {
        // 1. CMAC на AES против openssl mac
        BufferedReader r = new BufferedReader(new FileReader(a[0]));
        String line;
        int n = 0;
        while ((line = r.readLine()) != null) {
            String[] p = line.split("\\|", -1);
            final byte[] w = AES.expand(PolyTest.unhex(p[0]));
            GostModes.Cipher aes = new GostModes.Cipher(16) {
                public void encrypt(byte[] in, byte[] out) {
                    AES.encrypt(w, in, out);
                }
            };
            check("CMAC-AES " + line, hex(GostModes.mac(aes, PolyTest.unhex(p[1]), 16)).equals(p[2]));
            n++;
        }
        r.close();
        System.out.println("CMAC на AES против OpenSSL: " + n + " векторов");
        // 2. ГОСТ Р 34.13-2015, пример имитовставки для Кузнечика (s = 64 бита)
        GostModes.Cipher k = GostModes.kuznechik(PolyTest.unhex(
                "8899aabbccddeeff0011223344556677fedcba98765432100123456789abcdef"));
        byte[] mk = PolyTest.unhex("1122334455667700ffeeddccbbaa9988"
                + "00112233445566778899aabbcceeff0a"
                + "112233445566778899aabbcceeff0a00"
                + "2233445566778899aabbcceeff0a0011");
        String tk = hex(GostModes.mac(k, mk, 8));
        System.out.println("MAC Кузнечик: " + tk);
        check("MAC Кузнечик ГОСТ 34.13", tk.equals("336f4d296059fbe3"));
        GostModes.Cipher m = GostModes.magma(PolyTest.unhex(
                "ffeeddccbbaa99887766554433221100f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff"));
        byte[] mm = PolyTest.unhex("92def06b3c130a59db54c704f8189d204a98fb2e67a8024c8912409b17b57e41");
        String tm = hex(GostModes.mac(m, mm, 4));
        System.out.println("MAC Магма: " + tm);
        check("MAC Магма ГОСТ 34.13", tm.equals("154e7210"));
        // 3. MGM
        r = new BufferedReader(new FileReader(a[1]));
        while ((line = r.readLine()) != null) {
            String[] p = line.split("\\|", -1);
            byte[] key = PolyTest.unhex(p[1]);
            GostModes.Cipher c = p[0].equals("k") ? GostModes.kuznechik(key) : GostModes.magma(key);
            byte[] icn = PolyTest.unhex(p[2]);
            byte[] ad = PolyTest.unhex(p[3]);
            byte[] pt = PolyTest.unhex(p[4]);
            byte[] sealed = GostModes.mgmSeal(c, icn, ad, pt, c.n);
            String want = p[5] + p[6];
            check("MGM " + p[0] + " seal", hex(sealed).equals(want));
            byte[] back = GostModes.mgmOpen(c, icn, ad, sealed, c.n);
            check("MGM " + p[0] + " open", back != null && hex(back).equals(p[4]));
            sealed[sealed.length - 1] ^= 1;
            check("MGM подделка тега", GostModes.mgmOpen(c, icn, ad, sealed, c.n) == null);
            sealed[sealed.length - 1] ^= 1;
            if (ad.length > 0) {
                ad[0] ^= 1;
                check("MGM подделка доп. данных", GostModes.mgmOpen(c, icn, ad, sealed, c.n) == null);
            }
            System.out.println("MGM " + (p[0].equals("k") ? "Кузнечик" : "Магма") + ": A " + ad.length
                    + " байт, P " + pt.length + " байт - " + (hex(sealed).equals(want) ? "совпало с RFC" : "НЕТ"));
        }
        r.close();
        System.out.println(bad == 0 ? "ALL GOST MODES OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
