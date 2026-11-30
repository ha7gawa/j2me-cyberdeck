package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/**
 * Проверка Poly1305 и ChaChaPoly по файлу векторов (ref.py: векторы RFC 8439
 * и случайные, посчитанные эталоном на длинной арифметике).
 * Плюс: побайтовая подача в update, подделанный тег, испорченный шифртекст.
 */
public class PolyTest {
    static byte[] unhex(String s) {
        if (s.equals("-")) {
            return new byte[0];
        }
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        }
        return b;
    }

    static boolean same(byte[] a, byte[] b) {
        return java.util.Arrays.equals(a, b);
    }

    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int poly = 0, polyBad = 0, aead = 0, aeadBad = 0, chunked = 0, rejects = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            if (f[0].equals("poly")) {
                byte[] key = unhex(f[1]);
                byte[] msg = unhex(f[2]);
                byte[] tag = unhex(f[3]);
                if (!same(Poly1305.mac(key, msg, 0, msg.length), tag)) {
                    polyBad++;
                }
                // те же данные кусками случайной длины
                Poly1305 p = new Poly1305(key, 0);
                int off = 0;
                int step = 1;
                while (off < msg.length) {
                    int n = Math.min(step, msg.length - off);
                    p.update(msg, off, n);
                    off += n;
                    step = step % 23 + 1;
                }
                byte[] t2 = new byte[16];
                p.finish(t2, 0);
                if (same(t2, tag)) {
                    chunked++;
                }
                poly++;
            } else {
                byte[] key = unhex(f[1]);
                byte[] nonce = unhex(f[2]);
                byte[] aad = unhex(f[3]);
                byte[] pt = unhex(f[4]);
                byte[] ct = unhex(f[5]);
                byte[] tag = unhex(f[6]);
                byte[] sealed = ChaChaPoly.seal(key, nonce, aad, pt);
                byte[] expect = new byte[ct.length + 16];
                System.arraycopy(ct, 0, expect, 0, ct.length);
                System.arraycopy(tag, 0, expect, ct.length, 16);
                byte[] back = ChaChaPoly.open(key, nonce, aad, sealed);
                if (!same(sealed, expect) || back == null || !same(back, pt)) {
                    aeadBad++;
                }
                // испортить один бит шифртекста или тега: open должен вернуть null
                byte[] bad = (byte[]) sealed.clone();
                bad[(aead * 7) % bad.length] ^= 0x20;
                byte[] aadBad = (byte[]) aad.clone();
                boolean rej = ChaChaPoly.open(key, nonce, aad, bad) == null;
                if (aadBad.length > 0) {
                    aadBad[0] ^= 1;
                    rej = rej && ChaChaPoly.open(key, nonce, aadBad, sealed) == null;
                }
                if (rej) {
                    rejects++;
                }
                aead++;
            }
        }
        r.close();
        System.out.println("poly1305: " + poly + " vectors, mismatches " + polyBad + ", chunked OK " + chunked);
        System.out.println("aead: " + aead + " vectors, mismatches " + aeadBad + ", tampering rejected " + rejects);
        boolean ok = polyBad == 0 && aeadBad == 0 && chunked == poly && rejects == aead;
        System.out.println(ok ? "ALL POLY/AEAD OK" : "SOME FAILED");
    }
}
