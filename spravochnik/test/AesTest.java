import java.util.Random;
import sprav.AES;

/**
 * Проверка AES: тест-векторы FIPS-197 (приложение C) и случайные блоки,
 * которые потом сверяются с OpenSSL (aes-*-ecb).
 */
public class AesTest {
    static String hex(byte[] b) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < b.length; i++) {
            String h = Integer.toHexString(b[i] & 0xff);
            if (h.length() < 2) sb.append('0');
            sb.append(h);
        }
        return sb.toString();
    }

    static byte[] unhex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    public static void main(String[] a) {
        String pt = "00112233445566778899aabbccddeeff";
        String[][] fips = {
            {"000102030405060708090a0b0c0d0e0f", "69c4e0d86a7b0430d8cdb78070b4c55a"},
            {"000102030405060708090a0b0c0d0e0f1011121314151617", "dda97ca4864cdfe06eaf70a0ec0d7191"},
            {"000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f",
             "8ea2b7ca516745bfeafc49904b496089"}};
        boolean ok = true;
        for (String[] v : fips) {
            byte[] w = AES.expand(unhex(v[0]));
            byte[] out = new byte[16];
            AES.encrypt(w, unhex(pt), out);
            byte[] back = new byte[16];
            AES.decrypt(w, out, back);
            boolean e = hex(out).equals(v[1]);
            boolean d = hex(back).equals(pt);
            ok &= e && d;
            System.out.println("FIPS-197 AES-" + v[0].length() * 4 + ": encrypt " + (e ? "OK" : "FAIL")
                    + ", decrypt " + (d ? "OK" : "FAIL"));
        }
        // случайные блоки для сверки с OpenSSL: печатаем key pt ct
        Random r = new Random(197);
        for (int n = 0; n < 6; n++) {
            int klen = new int[] {16, 24, 32}[n % 3];
            byte[] key = new byte[klen];
            byte[] p = new byte[16];
            r.nextBytes(key);
            r.nextBytes(p);
            byte[] out = new byte[16];
            AES.encrypt(AES.expand(key), p, out);
            System.out.println("RAND " + hex(key) + " " + hex(p) + " " + hex(out));
        }
        System.out.println(ok ? "ALL FIPS OK" : "SOME FIPS FAILED");
    }
}
