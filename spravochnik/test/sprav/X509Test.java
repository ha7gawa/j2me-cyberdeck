package sprav;

import java.io.File;
import java.io.FileInputStream;
import java.util.Vector;

/** Разбор X.509 и проверка цепочек, сделанных OpenSSL; подделка байта в TBS. */
public class X509Test {
    static byte[] read(String p) throws Exception {
        File f = new File(p);
        byte[] b = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        int o = 0;
        while (o < b.length) {
            o += in.read(b, o, b.length - o);
        }
        in.close();
        return b;
    }

    static void show(String name, X509 c) {
        System.out.println("== " + name + ": v" + c.version + " serial " + c.serial);
        System.out.println("   issuer  " + c.issuer);
        System.out.println("   subject " + c.subject);
        System.out.println("   valid   " + c.notBefore + " .. " + c.notAfter);
        System.out.println("   key " + c.keyAlg + " (" + c.key.length + " B), sig " + c.sigAlg + " (" + c.signature.length + " B)");
        System.out.println("   CA " + c.isCa + ", keyUsage 0x" + Integer.toHexString(c.keyUsage)
                + ", SAN " + c.altNames + ", EKU " + c.extUsage);
    }

    public static void main(String[] a) throws Exception {
        String d = a[0];
        long now = 20261125120000L;
        boolean all = true;
        String[][] chains = {{"rsa_ca", "leaf1"}, {"ed_ca", "leaf2"}};
        for (int k = 0; k < chains.length; k++) {
            byte[] rootDer = read(d + "/" + chains[k][0] + ".der");
            byte[] leafDer = read(d + "/" + chains[k][1] + ".der");
            X509 root = X509.parse(rootDer);
            X509 leaf = X509.parse(leafDer);
            show(chains[k][0], root);
            show(chains[k][1], leaf);
            Vector log = X509.validate(leaf, root, now, "nokia3109.example");
            for (int i = 0; i < log.size(); i++) {
                System.out.println("   " + log.elementAt(i));
            }
            all &= log.elementAt(0).equals("ЦЕПОЧКА ВЕРНА");
            // подделка: изменить байт в имени владельца внутри TBS
            byte[] bad = (byte[]) leafDer.clone();
            int pos = indexOf(bad, "nokia3109.example".getBytes("UTF-8"));
            if (pos < 0) {
                pos = 200;
            }
            bad[pos] ^= 1;
            X509 forged = X509.parse(bad);
            boolean rej = !forged.signedBy(root);
            System.out.println("   forged byte in TBS rejected: " + rej);
            all &= rej;
            Vector expired = X509.validate(leaf, root, 20410101000000L, null);
            boolean exp = expired.elementAt(0).equals("ЦЕПОЧКА НЕ ПРИНЯТА");
            System.out.println("   in year 2041 rejected: " + exp);
            all &= exp;
            Vector wrongHost = X509.validate(leaf, root, now, "evil.example");
            all &= wrongHost.elementAt(0).equals("ЦЕПОЧКА НЕ ПРИНЯТА");
        }
        // чужой корень: лист RSA-цепочки против Ed25519-корня
        X509 leaf1 = X509.parse(read(d + "/leaf1.der"));
        X509 edRoot = X509.parse(read(d + "/ed_ca.der"));
        boolean cross = X509.validate(leaf1, edRoot, now, null).elementAt(0).equals("ЦЕПОЧКА НЕ ПРИНЯТА");
        System.out.println("leaf with foreign root rejected: " + cross);
        all &= cross;
        System.out.println(all ? "ALL X509 OK" : "SOME FAILED");
    }

    static int indexOf(byte[] h, byte[] n) {
        for (int i = 0; i + n.length <= h.length; i++) {
            int j = 0;
            while (j < n.length && h[i + j] == n[j]) {
                j++;
            }
            if (j == n.length) {
                return i;
            }
        }
        return -1;
    }
}
