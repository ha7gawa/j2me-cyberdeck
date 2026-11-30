package sprav;

import java.util.Vector;

/**
 * Сертификат X.509 v3: разбор и проверка подписи издателем.
 * Код из главы «Сертификаты X.509». Поддерживает подписи
 * sha256WithRSAEncryption и Ed25519 - те, что есть в справочнике.
 */
public final class X509 {

    static final String OID_RSA = "1.2.840.113549.1.1.1";
    static final String OID_SHA256_RSA = "1.2.840.113549.1.1.11";
    static final String OID_ED25519 = "1.3.101.112";
    static final String OID_BASIC = "2.5.29.19";
    static final String OID_KEY_USAGE = "2.5.29.15";
    static final String OID_SAN = "2.5.29.17";
    static final String OID_EKU = "2.5.29.37";

    public byte[] tbs;              // подписываемая часть целиком (DER)
    public String sigAlg;
    public byte[] signature;
    public int version;
    public String serial;
    public byte[] issuerRaw;
    public byte[] subjectRaw;
    public String issuer;
    public String subject;
    public long notBefore;
    public long notAfter;
    public String keyAlg;
    public byte[] key;              // открытый ключ (содержимое BIT STRING)
    public boolean isCa;
    public int keyUsage = -1;       // биты KeyUsage, -1 если расширения нет
    public final Vector altNames = new Vector();
    public final Vector extUsage = new Vector();
    public final Vector unknownCritical = new Vector();

    public static X509 parse(byte[] der) {
        X509 c = new X509();
        Der cert = Der.parse(der);
        Der tbs = cert.child(0);
        c.tbs = tbs.whole();
        c.sigAlg = cert.child(1).child(0).oid();
        c.signature = cert.child(2).bits();
        Vector f = tbs.children();
        int i = 0;
        Der first = (Der) f.elementAt(0);
        if (first.tag == 0xA0) {                // [0] EXPLICIT Version
            c.version = first.child(0).value()[0] + 1;
            i++;
        } else {
            c.version = 1;
        }
        c.serial = Tools.hex(((Der) f.elementAt(i++)).value(), 0, ((Der) f.elementAt(i - 1)).length());
        i++;                                    // алгоритм подписи (повтор внешнего)
        Der issuer = (Der) f.elementAt(i++);
        c.issuerRaw = issuer.whole();
        c.issuer = name(issuer);
        Der validity = (Der) f.elementAt(i++);
        c.notBefore = validity.child(0).time();
        c.notAfter = validity.child(1).time();
        Der subject = (Der) f.elementAt(i++);
        c.subjectRaw = subject.whole();
        c.subject = name(subject);
        Der spki = (Der) f.elementAt(i++);
        c.keyAlg = spki.child(0).child(0).oid();
        c.key = spki.child(1).bits();
        for (; i < f.size(); i++) {
            Der e = (Der) f.elementAt(i);
            if (e.tag == 0xA3) {                // [3] Extensions
                Vector exts = e.child(0).children();
                for (int k = 0; k < exts.size(); k++) {
                    c.extension((Der) exts.elementAt(k));
                }
            }
        }
        return c;
    }

    /** Name: SEQUENCE из SET из SEQUENCE { OID, значение }. */
    static String name(Der n) {
        StringBuffer sb = new StringBuffer();
        Vector rdns = n.children();
        for (int i = 0; i < rdns.size(); i++) {
            Vector atvs = ((Der) rdns.elementAt(i)).children();
            for (int j = 0; j < atvs.size(); j++) {
                Der atv = (Der) atvs.elementAt(j);
                String oid = atv.child(0).oid();
                String key = oid.equals("2.5.4.3") ? "CN" : oid.equals("2.5.4.10") ? "O"
                        : oid.equals("2.5.4.6") ? "C" : oid.equals("2.5.4.11") ? "OU"
                        : oid.equals("2.5.4.7") ? "L" : oid.equals("2.5.4.8") ? "ST" : oid;
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(key).append('=').append(atv.child(1).string());
            }
        }
        return sb.toString();
    }

    /** Extension: SEQUENCE { OID, [BOOLEAN critical], OCTET STRING с DER внутри }. */
    private void extension(Der e) {
        Vector p = e.children();
        String oid = ((Der) p.elementAt(0)).oid();
        boolean critical = p.size() == 3 && ((Der) p.elementAt(1)).value()[0] != 0;
        Der inner = Der.parse(((Der) p.elementAt(p.size() - 1)).value());
        if (oid.equals(OID_BASIC)) {
            Vector v = inner.children();
            isCa = v.size() > 0 && ((Der) v.elementAt(0)).tag == Der.BOOLEAN
                    && ((Der) v.elementAt(0)).value()[0] != 0;
        } else if (oid.equals(OID_KEY_USAGE)) {
            byte[] bits = inner.bits();
            keyUsage = 0;
            for (int i = 0; i < bits.length && i < 2; i++) {
                keyUsage |= (bits[i] & 0xFF) << (8 * i);
            }
        } else if (oid.equals(OID_SAN)) {
            Vector v = inner.children();
            for (int i = 0; i < v.size(); i++) {
                Der g = (Der) v.elementAt(i);
                if (g.tag == 0x82) {            // [2] dNSName
                    altNames.addElement(g.string());
                }
            }
        } else if (oid.equals(OID_EKU)) {
            Vector v = inner.children();
            for (int i = 0; i < v.size(); i++) {
                String u = ((Der) v.elementAt(i)).oid();
                extUsage.addElement(u.equals("1.3.6.1.5.5.7.3.1") ? "serverAuth"
                        : u.equals("1.3.6.1.5.5.7.3.2") ? "clientAuth" : u);
            }
        } else if (critical) {
            unknownCritical.addElement(oid);    // незнакомое критичное расширение - отказ
        }
    }

    /** keyCertSign - бит 5 KeyUsage (в первом байте это маска 0x04). */
    public boolean canSignCerts() {
        return keyUsage == -1 || (keyUsage & 0x04) != 0;
    }

    /** Проверка подписи этого сертификата открытым ключом издателя. */
    public boolean signedBy(X509 iss) {
        if (sigAlg.equals(OID_SHA256_RSA) && iss.keyAlg.equals(OID_RSA)) {
            Der rsaKey = Der.parse(iss.key);    // RSAPublicKey ::= SEQUENCE { n, e }
            byte[] n = stripZero(rsaKey.child(0).value());
            byte[] e = rsaKey.child(1).value();
            return Rsa.verify(n, e, tbs, signature);
        }
        if (sigAlg.equals(OID_ED25519) && iss.keyAlg.equals(OID_ED25519)) {
            return Ed25519.verify(iss.key, tbs, signature);
        }
        return false;                           // неизвестный алгоритм - не доверяем
    }

    /** У INTEGER бывает ведущий 0x00, чтобы число не стало отрицательным. */
    static byte[] stripZero(byte[] v) {
        int i = 0;
        while (i < v.length - 1 && v[i] == 0) {
            i++;
        }
        byte[] r = new byte[v.length - i];
        System.arraycopy(v, i, r, 0, r.length);
        return r;
    }

    static boolean same(byte[] a, byte[] b) {
        return a.length == b.length && Poly1305.equal(a, 0, b, 0, a.length);
    }

    /**
     * Проверка цепочки лист -> корень, как это делает браузер (без отзыва).
     * now - ГГГГММДДччммсс. Возвращает протокол проверок; первая строка - итог.
     */
    public static Vector validate(X509 leaf, X509 root, long now, String host) {
        Vector log = new Vector();
        boolean ok = true;
        boolean rootSelf = same(root.issuerRaw, root.subjectRaw) && root.signedBy(root);
        log.addElement((rootSelf ? "+ " : "- ") + "корень подписан сам собой");
        ok &= rootSelf;
        boolean names = same(leaf.issuerRaw, root.subjectRaw);
        log.addElement((names ? "+ " : "- ") + "издатель листа = владелец корня");
        ok &= names;
        boolean sig = leaf.signedBy(root);
        log.addElement((sig ? "+ " : "- ") + "подпись листа ключом корня");
        ok &= sig;
        boolean ca = root.isCa && root.canSignCerts();
        log.addElement((ca ? "+ " : "- ") + "корень - центр сертификации (CA, keyCertSign)");
        ok &= ca;
        boolean leafNotCa = !leaf.isCa;
        log.addElement((leafNotCa ? "+ " : "- ") + "лист не является CA");
        ok &= leafNotCa;
        boolean t1 = now >= root.notBefore && now <= root.notAfter;
        boolean t2 = now >= leaf.notBefore && now <= leaf.notAfter;
        log.addElement((t1 && t2 ? "+ " : "- ") + "срок действия обоих на " + now);
        ok &= t1 && t2;
        boolean crit = leaf.unknownCritical.size() == 0 && root.unknownCritical.size() == 0;
        log.addElement((crit ? "+ " : "- ") + "нет незнакомых критичных расширений");
        ok &= crit;
        if (host != null) {
            boolean h = leaf.altNames.contains(host);
            log.addElement((h ? "+ " : "- ") + "имя " + host + " есть в subjectAltName");
            ok &= h;
        }
        log.insertElementAt(ok ? "ЦЕПОЧКА ВЕРНА" : "ЦЕПОЧКА НЕ ПРИНЯТА", 0);
        return log;
    }
}
