package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** RSA PKCS#1 v1.5 SHA-256 против подписи openssl dgst -sha256 -sign. */
public class RsaTest {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        String[] f = r.readLine().split(" ");
        r.close();
        byte[] n = PolyTest.unhex(f[0]);
        byte[] d = PolyTest.unhex(f[1]);
        byte[] e = PolyTest.unhex(f[2]);
        byte[] msg = PolyTest.unhex(f[3]);
        byte[] sslSig = PolyTest.unhex(f[4]);

        long t0 = System.currentTimeMillis();
        byte[] sig = Rsa.sign(n, d, msg);
        long tSign = System.currentTimeMillis() - t0;
        boolean same = Tools.hex(sig, 0, sig.length).equals(f[4]);
        t0 = System.currentTimeMillis();
        boolean ok = Rsa.verify(n, e, msg, sslSig);
        long tVer = System.currentTimeMillis() - t0;
        byte[] bad = new byte[sslSig.length];
        System.arraycopy(sslSig, 0, bad, 0, bad.length);
        bad[100] ^= 1;
        boolean rejSig = !Rsa.verify(n, e, msg, bad);
        byte[] msg2 = new byte[msg.length];
        System.arraycopy(msg, 0, msg2, 0, msg.length);
        msg2[0] ^= 1;
        boolean rejMsg = !Rsa.verify(n, e, msg2, sslSig);
        System.out.println("signature identical to openssl: " + same + " (" + tSign + " ms on PC)");
        System.out.println("openssl signature verifies: " + ok + " (" + tVer + " ms)");
        System.out.println("tampered signature rejected: " + rejSig + ", tampered message rejected: " + rejMsg);
        System.out.println(same && ok && rejSig && rejMsg ? "ALL RSA OK" : "SOME FAILED");
    }
}
