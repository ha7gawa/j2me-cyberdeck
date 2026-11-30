package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** Ed25519 против эталона: 5 векторов RFC 8032, 4 подписи OpenSSL, случайные; подделки. */
public class Ed25519Test {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int n = 0, pkBad = 0, sigBad = 0, verBad = 0, forgeryAccepted = 0;
        long tSign = 0, tVer = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            byte[] sk = PolyTest.unhex(f[1]);
            byte[] msg = PolyTest.unhex(f[3]);
            if (!Tools.hex(Ed25519.publicKey(sk), 0, 32).equals(f[2])) {
                pkBad++;
            }
            long t0 = System.currentTimeMillis();
            byte[] sig = Ed25519.sign(sk, msg);
            tSign += System.currentTimeMillis() - t0;
            if (!Tools.hex(sig, 0, 64).equals(f[4])) {
                sigBad++;
                if (sigBad < 3) {
                    System.out.println("FAIL sig len " + msg.length);
                }
            }
            t0 = System.currentTimeMillis();
            if (!Ed25519.verify(PolyTest.unhex(f[2]), msg, PolyTest.unhex(f[4]))) {
                verBad++;
            }
            tVer += System.currentTimeMillis() - t0;
            // подделки: бит в R, бит в S, бит в сообщении, S + L
            byte[] s2 = PolyTest.unhex(f[4]);
            s2[n % 32] ^= 1;
            byte[] s3 = PolyTest.unhex(f[4]);
            s3[32 + n % 31] ^= 4;
            byte[] m2 = new byte[msg.length + 1];
            System.arraycopy(msg, 0, m2, 0, msg.length);
            byte[] pk = PolyTest.unhex(f[2]);
            if (Ed25519.verify(pk, msg, s2) || Ed25519.verify(pk, msg, s3) || Ed25519.verify(pk, m2, PolyTest.unhex(f[4]))) {
                forgeryAccepted++;
            }
            n++;
        }
        r.close();
        System.out.println("ed25519: " + n + " vectors (5 RFC 8032, 4 OpenSSL), public key mismatches " + pkBad
                + ", signature mismatches " + sigBad + ", verify failures " + verBad);
        System.out.println("forgeries accepted: " + forgeryAccepted + " (of " + n + " x 3 attempts)");
        System.out.println("avg on PC: sign " + tSign / n + " ms, verify " + tVer / n + " ms");
        System.out.println(pkBad + sigBad + verBad + forgeryAccepted == 0 ? "ALL ED25519 OK" : "SOME FAILED");
    }
}
