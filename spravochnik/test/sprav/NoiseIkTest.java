package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/**
 * NoiseIK против официального вектора cacophony для Noise_IK_25519_ChaChaPoly_SHA256:
 * все 6 сообщений (2 рукопожатия + 4 транспортных) и хеш рукопожатия.
 * Аргумент: файл с полями вектора «ключ значение» (готовит scratchpad noise/extract.py).
 */
public class NoiseIkTest {
    static java.util.Map<String, String> f = new java.util.HashMap<String, String>();
    static int ok = 0, bad = 0;

    static void check(String w, boolean c) {
        if (c) ok++; else bad++;
        System.out.println((c ? "OK   " : "FAIL ") + w);
    }

    static byte[] g(String k) {
        return PolyTest.unhex(f.get(k));
    }

    static String hx(byte[] b) {
        return Tools.hex(b, 0, b.length);
    }

    public static void main(String[] a) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(a[0]));
        String line;
        while ((line = r.readLine()) != null) {
            int sp = line.indexOf(' ');
            f.put(line.substring(0, sp), line.substring(sp + 1));
        }
        r.close();
        byte[] respPub = X25519.publicKey(g("resp_static"));
        check("открытый ключ ответчика = init_remote_static вектора", hx(respPub).equals(f.get("init_remote_static")));
        NoiseIK ini = new NoiseIK(true, g("init_static"), respPub, g("init_prologue"));
        NoiseIK res = new NoiseIK(false, g("resp_static"), null, g("resp_prologue"));
        // сообщение 1: инициатор -> ответчик
        byte[] m1 = ini.writeHandshake(g("msg0_payload"), g("init_ephemeral"));
        check("сообщение 1 = вектор", hx(m1).equals(f.get("msg0_ciphertext")));
        byte[] p1 = res.readHandshake(m1);
        check("ответчик расшифровал нагрузку 1", hx(p1).equals(f.get("msg0_payload")));
        check("ответчик узнал статический ключ инициатора",
                hx(res.remoteStatic()).equals(hx(X25519.publicKey(g("init_static")))));
        // сообщение 2: ответчик -> инициатор
        byte[] m2 = res.writeHandshake(g("msg1_payload"), g("resp_ephemeral"));
        check("сообщение 2 = вектор", hx(m2).equals(f.get("msg1_ciphertext")));
        byte[] p2 = ini.readHandshake(m2);
        check("инициатор расшифровал нагрузку 2", hx(p2).equals(f.get("msg1_payload")));
        check("хеш рукопожатия = вектор (обе стороны)", hx(ini.handshakeHash()).equals(f.get("handshake_hash"))
                && hx(res.handshakeHash()).equals(f.get("handshake_hash")));
        // транспорт: сообщения 3-6, по очереди инициатор и ответчик
        for (int i = 2; i < 6; i++) {
            NoiseIK from = i % 2 == 0 ? ini : res;
            NoiseIK to = i % 2 == 0 ? res : ini;
            byte[] ct = from.send.encrypt(new byte[0], g("msg" + i + "_payload"));
            check("транспорт " + (i + 1) + " = вектор", hx(ct).equals(f.get("msg" + i + "_ciphertext")));
            byte[] pt = to.recv.decrypt(new byte[0], ct);
            check("транспорт " + (i + 1) + " расшифрован", pt != null && hx(pt).equals(f.get("msg" + i + "_payload")));
        }
        // заготовка: те же значения, посчитанные заранее, дают то же сообщение 1
        byte[] ie = g("init_ephemeral"), is = g("init_static");
        NoiseIK pre = new NoiseIK(true, is, X25519.publicKey(is), respPub, g("init_prologue"));
        byte[] mp = pre.writeHandshake(g("msg0_payload"), ie, X25519.publicKey(ie),
                X25519.scalarMult(ie, respPub), X25519.scalarMult(is, respPub));
        check("заготовленные ePub, es, ss дают то же сообщение 1", hx(mp).equals(f.get("msg0_ciphertext")));
        // подделки
        NoiseIK res2 = new NoiseIK(false, g("resp_static"), null, g("resp_prologue"));
        byte[] bad1 = NoiseIK.copy(m1);
        bad1[40] ^= 1;
        boolean rejected = false;
        try {
            res2.readHandshake(bad1);
        } catch (SecurityException e) {
            rejected = true;
        }
        check("испорченное сообщение 1 отвергнуто", rejected);
        NoiseIK stranger = new NoiseIK(true, g("resp_ephemeral"), respPub, g("init_prologue"));  // другой ключ
        byte[] sm = stranger.writeHandshake(new byte[0], g("init_ephemeral"));
        NoiseIK res3 = new NoiseIK(false, g("resp_static"), null, g("resp_prologue"));
        res3.readHandshake(sm);
        check("чужой клиент проходит рукопожатие, но его ключ виден - сервер сверит со списком",
                !hx(res3.remoteStatic()).equals(hx(X25519.publicKey(g("init_static")))));
        byte[] ct = ini.send.encrypt(new byte[0], new byte[] {1, 2, 3});
        ct[0] ^= 1;
        check("испорченное транспортное сообщение отвергнуто", res.recv.decrypt(new byte[0], ct) == null);
        System.out.println(bad == 0 ? "ALL NOISE OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
