package sprav;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.Socket;

/** Клиент шлюза с ПК: host port serverPubHex clientPrivHex [url]. */
public class GwPcTest {
    public static void main(String[] a) throws Exception {
        Socket s = new Socket(a[0], Integer.parseInt(a[1]));
        s.setSoTimeout(60000);
        GwClient c = new GwClient(new DataInputStream(s.getInputStream()), new DataOutputStream(s.getOutputStream()));
        byte[] eph = new byte[32];
        new java.security.SecureRandom().nextBytes(eph);
        String st = c.handshake(PolyTest.unhex(a[3]), PolyTest.unhex(a[2]), eph,
                a.length > 5 ? "ENROLL " + a[5] : null);
        System.out.println("handshake " + c.handshakeMs + " ms, status " + st);
        System.out.println(new String(c.call("PING"), "UTF-8"));
        if (a.length > 4) {
            long t0g = System.currentTimeMillis();
            byte[] r = c.callZ("GET " + a[4]);
            System.out.println("сжато по сети " + c.lastWire + " байт, текст " + r.length + " байт, "
                    + (System.currentTimeMillis() - t0g) + " мс");
            String t = new String(r, "UTF-8");
            System.out.println(r.length + " bytes:\n" + t.substring(0, Math.min(400, t.length())));
        }
        s.close();
    }
}
