package sprav;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.HashMap;
import java.util.Map;

/**
 * Проход трассы RFC 8448 (раздел 3) нашим кодом: X25519, расписание ключей,
 * AES-128-GCM, Finished. Каждое значение сравнивается с RFC.
 */
public class Tls13Test {
    static Map<String, String> f = new HashMap<String, String>();
    static int ok = 0;
    static int bad = 0;

    static byte[] get(int ev, String field) {
        String v = f.get(ev + "|" + field);
        if (v == null) {
            throw new RuntimeException("нет поля " + ev + " " + field);
        }
        return PolyTest.unhex(v);
    }

    static void eq(String what, byte[] got, byte[] want) {
        boolean e = Tools.hex(got, 0, got.length).equals(Tools.hex(want, 0, want.length));
        if (e) {
            ok++;
        } else {
            bad++;
        }
        System.out.println((e ? "OK   " : "FAIL ") + what);
    }

    static byte[] cat(byte[]... parts) {
        byte[] r = new byte[0];
        for (byte[] p : parts) {
            r = Tls13.concat(r, p);
        }
        return r;
    }

    public static void main(String[] a) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(a[0]));
        String line;
        while ((line = r.readLine()) != null) {
            String[] p = line.split("\\|");
            f.put(p[0] + "|" + p[2], p[3]);
        }
        r.close();
        byte[] ch = get(1, "ClientHello");
        byte[] sh = get(5, "ServerHello");
        byte[] ecdhe = X25519.agree(get(0, "private key"), get(4, "public key"));
        eq("X25519: общий секрет = IKM рукопожатия", ecdhe, get(7, "IKM"));
        byte[] helloHash = Tls13.hash(cat(ch, sh));
        eq("хеш ClientHello + ServerHello", helloHash, get(8, "hash"));
        byte[][] s = Tls13.handshakeSecrets(ecdhe, helloHash);
        eq("handshake secret", s[0], get(7, "secret"));
        eq("c hs traffic", s[1], get(8, "expanded"));
        eq("s hs traffic", s[2], get(9, "expanded"));
        eq("master secret", s[3], get(11, "secret"));
        byte[][] sk = Tls13.trafficKeys(s[2]);
        eq("ключ записей сервера (рукопожатие)", sk[0], get(13, "key expanded"));
        eq("IV записей сервера (рукопожатие)", sk[1], get(13, "iv expanded"));
        byte[] ee = get(14, "EncryptedExtensions");
        byte[] cert = get(15, "Certificate");
        byte[] cv = get(16, "CertificateVerify");
        byte[] fin = get(18, "Finished");
        byte[] plain = Tls13.openRecord(sk[0], sk[1], 0, get(19, "complete record"));
        eq("расшифровка записи сервера = EE+Cert+CV+Finished+тип 22",
                plain, cat(ee, cert, cv, fin, new byte[] {0x16}));
        byte[] th = Tls13.hash(cat(ch, sh, ee, cert, cv));
        byte[] vd = Tls13.finished(s[2], th);
        byte[] finBody = new byte[32];
        System.arraycopy(fin, 4, finBody, 0, 32);
        eq("Finished сервера проверен", vd, finBody);
        byte[] thFin = Tls13.hash(cat(ch, sh, ee, cert, cv, fin));
        byte[] cap = Tls13.deriveSecret(s[3], "c ap traffic", thFin);
        byte[] sap = Tls13.deriveSecret(s[3], "s ap traffic", thFin);
        eq("c ap traffic", cap, get(20, "expanded"));
        eq("s ap traffic", sap, get(21, "expanded"));
        byte[] cfin = Tls13.finished(s[1], thFin);
        byte[] cfinMsg = get(40, "Finished");
        byte[] cfinBody = new byte[32];
        System.arraycopy(cfinMsg, 4, cfinBody, 0, 32);
        eq("Finished клиента", cfin, cfinBody);
        byte[][] ck = Tls13.trafficKeys(cap);
        byte[][] sak = Tls13.trafficKeys(sap);
        eq("ключ прикладных данных клиента", ck[0], get(42, "key expanded"));
        eq("ключ прикладных данных сервера", sak[0], get(23, "key expanded"));
        byte[] tick = Tls13.openRecord(sak[0], sak[1], 0, get(49, "complete record"));
        eq("NewSessionTicket сервера (запись 0)", tick, cat(get(48, "NewSessionTicket"), new byte[] {0x16}));
        byte[] cdata = Tls13.openRecord(ck[0], ck[1], 0, get(51, "complete record"));
        eq("данные клиента (запись 0)", cdata, cat(get(51, "payload"), new byte[] {0x17}));
        byte[] sdata = Tls13.openRecord(sak[0], sak[1], 1, get(52, "complete record"));
        eq("данные сервера (запись 1)", sdata, cat(get(52, "payload"), new byte[] {0x17}));
        byte[] calert = Tls13.openRecord(ck[0], ck[1], 1, get(53, "complete record"));
        eq("уведомление клиента close_notify", calert, cat(get(53, "payload"), new byte[] {0x15}));
        // подделка: бит в зашифрованной записи сервера
        byte[] rec = get(19, "complete record");
        rec[100] ^= 1;
        boolean rej = Tls13.openRecord(sk[0], sk[1], 0, rec) == null;
        System.out.println((rej ? "OK   " : "FAIL ") + "испорченная запись отвергнута");
        if (rej) {
            ok++;
        } else {
            bad++;
        }
        // GCM: шифрование обратно даёт ту же запись
        byte[] rec0 = get(19, "complete record");
        byte[] hdr = new byte[5];
        System.arraycopy(rec0, 0, hdr, 0, 5);
        byte[] again = Gcm.seal(sk[0], Tls13.nonce(sk[1], 0), hdr, cat(ee, cert, cv, fin, new byte[] {0x16}));
        eq("повторное шифрование даёт ту же запись", cat(hdr, again), rec0);
        System.out.println(bad == 0 ? "ALL TLS13 OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
