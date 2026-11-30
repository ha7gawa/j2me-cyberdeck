package sprav;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.Socket;

/**
 * Полоса загрузки: host portNew portOld serverPubHex clientPrivHex enrollCode url.
 * portNew - шлюз с «P » (размер ответа первым кадром), portOld - без него (телефон откатывается).
 */
public class GwProgressPc {
    static int fails;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "OK   " : "FAIL ") + what);
        if (!ok) {
            fails++;
        }
    }

    static GwClient open(String host, int port, String pub, String priv, String enroll, final StringBuffer log)
            throws Exception {
        Socket s = new Socket(host, port);
        s.setSoTimeout(60000);
        final GwClient c = new GwClient(new DataInputStream(s.getInputStream()),
                new DataOutputStream(s.getOutputStream()));
        byte[] eph = new byte[32];
        new java.security.SecureRandom().nextBytes(eph);
        String st = c.handshake(PolyTest.unhex(priv), PolyTest.unhex(pub), eph, enroll == null ? null : "ENROLL " + enroll);
        System.out.println("port " + port + ": " + st);
        c.onFrame = new Runnable() {
            public void run() {
                log.append(c.percent()).append("% ").append(c.progressLine()).append('\n');
            }
        };
        return c;
    }

    public static void main(String[] a) throws Exception {
        StringBuffer log = new StringBuffer();
        GwClient c = open(a[0], Integer.parseInt(a[1]), a[3], a[4], a[5], log);
        byte[] r = c.call("PING");
        check("новый шлюз: PING -> " + new String(r, "UTF-8"), new String(r, "UTF-8").startsWith("PONG"));
        check("новый шлюз: размер сообщён (sizes=true, total=" + c.total + ")", c.sizes && c.total == r.length);
        log.setLength(0);
        long t0 = System.currentTimeMillis();
        byte[] page = c.call("GET " + a[6]);
        System.out.println("GET " + page.length + " байт за " + (System.currentTimeMillis() - t0) + " мс");
        check("GET: total == длина ответа (" + c.total + ")", c.total == page.length && c.got == page.length);
        check("GET: несколько кадров с процентами", log.toString().indexOf("100% ") >= 0
                && log.toString().indexOf("% Получено") >= 0);
        System.out.print(log.length() > 600 ? log.substring(0, 300) + "...\n" + log.substring(log.length() - 200) : log);
        byte[] z = c.callZ("GET " + a[6]);
        check("callZ: распаковано " + z.length + ", по сети " + c.lastWire + " = total " + c.total,
                c.total == c.lastWire && z.length > 0);
        // большой запрос: отправка кусками по 1 КБ
        byte[] big = new byte[30000];
        byte[] head = "PINGX\n".getBytes("UTF-8");
        System.arraycopy(head, 0, big, 0, head.length);
        log.setLength(0);
        byte[] e = c.callRaw(big);
        check("большой запрос ушёл по частям (" + new String(e, "UTF-8") + ")",
                log.toString().indexOf("Отправлено") >= 0 && c.sent == c.sendTotal);
        check("кб: 512 -> 0,5; 3200 -> 3,1; 48000 -> 46", GwClient.kb(512).equals("0,5")
                && GwClient.kb(3200).equals("3,1") && GwClient.kb(48000).equals("46"));

        GwClient o = open(a[0], Integer.parseInt(a[2]), a[3], a[4], null, log);
        byte[] r2 = o.call("PING");
        check("старый шлюз: PING всё равно работает -> " + new String(r2, "UTF-8"), new String(r2, "UTF-8").startsWith("PONG"));
        check("старый шлюз: телефон перестал просить размер (sizes=false)", !o.sizes && o.total == -1);
        byte[] p2 = o.call("GET " + a[6]);
        check("старый шлюз: GET " + p2.length + " байт (без размера)", p2.length > 1000 && o.percent() == -1);
        System.out.println(fails == 0 ? "ALL OK" : "FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
