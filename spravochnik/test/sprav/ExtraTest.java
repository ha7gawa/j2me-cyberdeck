package sprav;

/** Константы инструментов 24-28 и атака оракула дополнения на ПК. */
public class ExtraTest {
    static int ok = 0;
    static int bad = 0;

    static void check(String what, boolean c) {
        if (c) {
            ok++;
        } else {
            bad++;
        }
        System.out.println((c ? "OK   " : "FAIL ") + what);
    }

    public static void main(String[] a) throws Exception {
        byte[] abc = {'a', 'b', 'c'};
        check("SHA3-256(abc)", Tools.hex(Sha3.sha3_256(abc, 0, 3), 0, 32)
                .equals(TH.h(java.security.MessageDigest.getInstance("SHA3-256").digest(abc))));
        byte[] o = new byte[32];
        Sha3.shake128().squeeze(o, 0, 32);
        check("SHAKE128 пустой", Tools.hex(o, 0, 32)
                .equals("7f9c2ba4e88f827d616045507605853ed73b8093f6efbc88eb1a6eacfa66ef26"));
        check("BLAKE2b-512(abc) RFC 7693", Tools.hex(Blake2b.hash(abc, 64), 0, 64).equals(
                "ba80a53f981c4d0d6a2797b69f12f6e94c212f14685ac4b74b12bb6fdbffa2d1"
              + "7d87c5392aab792dc252d5de4533cc9518d38aa8dbf1925ab92386edd4009923"));
        check("scrypt RFC 7914 #1", Tools.hex(Scrypt.derive(new byte[0], new byte[0], 16, 1, 1, 64), 0, 64).equals(
                "77d6576238657b203b19ca42c18a0497f16b4844e3074ae8dfdffa3fede21442"
              + "fcd0069ded0948f8326a753a0fc81f17e8d3e0fb2e0d3628cf35e20c38d18906"));
        // ECB: одинаковые блоки открытого текста -> одинаковые блоки шифртекста
        byte[] w = AES.expand(new byte[16]);
        byte[] d = new byte[64];
        byte[] e = ModesCanvas.ecb(w, d);
        check("ECB повторяет блоки", Tools.hex(e, 0, 16).equals(Tools.hex(e, 16, 16)));
        byte[] c = ModesCanvas.cbc(w, new byte[16], d);
        check("CBC не повторяет", !Tools.hex(c, 0, 16).equals(Tools.hex(c, 16, 16)));
        // CBC против javax.crypto
        javax.crypto.Cipher jc = javax.crypto.Cipher.getInstance("AES/CBC/NoPadding");
        byte[] key = new byte[16];
        byte[] iv = new byte[16];
        new java.util.Random(4).nextBytes(key);
        new java.util.Random(5).nextBytes(iv);
        byte[] msg = new byte[80];
        new java.util.Random(6).nextBytes(msg);
        jc.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
                new javax.crypto.spec.IvParameterSpec(iv));
        check("CBC = javax.crypto", TH.h(jc.doFinal(msg))
                .equals(TH.h(ModesCanvas.cbc(AES.expand(key), iv, msg))));
        javax.crypto.Cipher jt = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding");
        byte[] ctrIv = new byte[16];
        System.arraycopy(iv, 0, ctrIv, 0, 12);
        jt.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
                new javax.crypto.spec.IvParameterSpec(ctrIv));
        byte[] m77 = new byte[77];
        System.arraycopy(msg, 0, m77, 0, 77);
        check("CTR = javax.crypto", TH.h(jt.doFinal(m77))
                .equals(TH.h(ModesCanvas.ctr(AES.expand(key), iv, m77))));
        // оракул дополнения: много случайных сообщений разной длины
        java.util.Random rnd = new java.util.Random(7);
        int good = 0;
        long q = 0;
        int runs = 40;
        for (int r = 0; r < runs; r++) {
            rnd.nextBytes(key);
            rnd.nextBytes(iv);
            byte[] m = new byte[rnd.nextInt(50)];
            rnd.nextBytes(m);
            PaddingOracle srv = new PaddingOracle(key);
            byte[] ct = srv.encrypt(iv, m);
            byte[] got = srv.attack(iv, ct);
            if (got != null && TH.h(got).equals(TH.h(m))) {
                good++;
            }
            q += srv.queries;
        }
        System.out.println("     в среднем вопросов на сообщение: " + q / runs);
        check("оракул: все " + runs + " сообщений расшифрованы без ключа", good == runs);
        // PKCS#7 против javax.crypto
        jc = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
        jc.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
                new javax.crypto.spec.IvParameterSpec(iv));
        check("дополнение PKCS#7 = javax.crypto", TH.h(jc.doFinal(msg, 0, 37))
                .equals(TH.h(new PaddingOracle(key).encrypt(iv, java.util.Arrays.copyOf(msg, 37)))));
        PaddingOracle fixed = new PaddingOracle(key);
        fixed.enableEtm(new byte[32]);
        byte[] ct2 = fixed.encrypt(iv, msg);
        check("encrypt-then-MAC: атака не проходит", fixed.attack(iv, ct2) == null);
        check("encrypt-then-MAC: настоящее сообщение принимается", fixed.oracle(iv, ct2));
        System.out.println(bad == 0 ? "ALL EXTRA OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}

class TH {
    static String h(byte[] b) {
        return Tools.hex(b, 0, b.length);
    }
}
