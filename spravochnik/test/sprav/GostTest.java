package sprav;

/** Проверка Кузнечика (RFC 7801, раздел 5) и Магмы (RFC 8891, приложение A). */
public class GostTest {
    static boolean failed;

    static String hex(byte[] b) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < b.length; i++) sb.append(Tools.hex(b, i, 1));
        return sb.toString();
    }

    static String hex32(int v) {
        String s = Integer.toHexString(v);
        while (s.length() < 8) s = "0" + s;
        return s;
    }

    static void eq(String what, String got, String want) {
        boolean ok = got.equals(want);
        if (!ok) failed = true;
        System.out.println((ok ? "OK   " : "FAIL ") + what + (ok ? "" : " got " + got + " want " + want));
    }

    // ---------------- Кузнечик ----------------
    static void kuz() {
        String[][] sv = {
            {"ffeeddccbbaa99881122334455667700", "b66cd8887d38e8d77765aeea0c9a7efc"},
            {"b66cd8887d38e8d77765aeea0c9a7efc", "559d8dd7bd06cbfe7e7b262523280d39"},
            {"559d8dd7bd06cbfe7e7b262523280d39", "0c3322fed531e4630d80ef5c5a81c50b"},
            {"0c3322fed531e4630d80ef5c5a81c50b", "23ae65633f842d29c5df529c13f5acda"}};
        for (int i = 0; i < sv.length; i++) {
            byte[] a = Tools.unhex(sv[i][0]);
            Kuznechik.s(a);
            eq("K S #" + (i + 1), hex(a), sv[i][1]);
            Kuznechik.sInv(a);
            eq("K S^-1 #" + (i + 1), hex(a), sv[i][0]);
        }
        String[][] rv = {
            {"00000000000000000000000000000100", "94000000000000000000000000000001"},
            {"94000000000000000000000000000001", "a5940000000000000000000000000000"},
            {"a5940000000000000000000000000000", "64a59400000000000000000000000000"},
            {"64a59400000000000000000000000000", "0d64a594000000000000000000000000"}};
        for (int i = 0; i < rv.length; i++) {
            byte[] a = Tools.unhex(rv[i][0]);
            Kuznechik.r(a);
            eq("K R #" + (i + 1), hex(a), rv[i][1]);
            Kuznechik.rInv(a);
            eq("K R^-1 #" + (i + 1), hex(a), rv[i][0]);
        }
        String[][] lv = {
            {"64a59400000000000000000000000000", "d456584dd0e3e84cc3166e4b7fa2890d"},
            {"d456584dd0e3e84cc3166e4b7fa2890d", "79d26221b87b584cd42fbc4ffea5de9a"},
            {"79d26221b87b584cd42fbc4ffea5de9a", "0e93691a0cfc60408b7b68f66b513c13"},
            {"0e93691a0cfc60408b7b68f66b513c13", "e6a8094fee0aa204fd97bcb0b44b8580"}};
        for (int i = 0; i < lv.length; i++) {
            byte[] a = Tools.unhex(lv[i][0]);
            Kuznechik.l(a);
            eq("K L #" + (i + 1), hex(a), lv[i][1]);
            Kuznechik.lInv(a);
            eq("K L^-1 #" + (i + 1), hex(a), lv[i][0]);
        }
        String[] cs = {
            "6ea276726c487ab85d27bd10dd849401", "dc87ece4d890f4b3ba4eb92079cbeb02",
            "b2259a96b4d88e0be7690430a44f7f03", "7bcd1b0b73e32ba5b79cb140f2551504",
            "156f6d791fab511deabb0c502fd18105", "a74af7efab73df160dd208608b9efe06",
            "c9e8819dc73ba5ae50f5b570561a6a07", "f6593616e6055689adfba18027aa2a08"};
        for (int i = 0; i < cs.length; i++) {
            byte[] c = new byte[16];
            c[15] = (byte) (i + 1);
            Kuznechik.l(c);
            eq("K C_" + (i + 1), hex(c), cs[i]);
        }
        String key = "8899aabbccddeeff0011223344556677fedcba98765432100123456789abcdef";
        String[] ks = {
            "8899aabbccddeeff0011223344556677", "fedcba98765432100123456789abcdef",
            "db31485315694343228d6aef8cc78c44", "3d4553d8e9cfec6815ebadc40a9ffd04",
            "57646468c44a5e28d3e59246f429f1ac", "bd079435165c6432b532e82834da581b",
            "51e640757e8745de705727265a0098b1", "5a7925017b9fdd3ed72a91a22286f984",
            "bb44e25378c73123a5f32f73cdb6e517", "72e9dd7416bcf45b755dbaa88e4a4043"};
        byte[][] k = Kuznechik.expand(Tools.unhex(key));
        for (int i = 0; i < 10; i++) eq("K K_" + (i + 1), hex(k[i]), ks[i]);
        String[] enc = {
            "e297b686e355b0a1cf4a2f9249140830", "285e497a0862d596b36f4258a1c69072",
            "0187a3a429b567841ad50d29207cc34e", "ec9bdba057d4f4d77c5d70619dcad206",
            "1357fd11de9257290c2a1473eb6bcde1", "28ae31e7d4c2354261027ef0b32897df",
            "07e223d56002c013d3f5e6f714b86d2d", "cd8ef6cd97e0e092a8e4cca61b38bf65",
            "0d8e40e4a800d06b2f1b37ea379ead8e"};
        byte[] a = Tools.unhex("1122334455667700ffeeddccbbaa9988");
        for (int i = 0; i < 9; i++) {
            Kuznechik.x(a, k[i]);
            if (i == 0) eq("K X[K_1](a)", hex(a), "99bb99ff99bb99ffffffffffffffffff");
            Kuznechik.s(a);
            if (i == 0) eq("K SX[K_1](a)", hex(a), "e87de8b6e87de8b6b6b6b6b6b6b6b6b6");
            Kuznechik.l(a);
            eq("K enc round " + (i + 1), hex(a), enc[i]);
        }
        byte[] pt = Tools.unhex("1122334455667700ffeeddccbbaa9988");
        byte[] ct = new byte[16];
        Kuznechik.encrypt(k, pt, ct);
        eq("K encrypt", hex(ct), "7f679d90bebc24305a468d42b9d4edcd");
        String[] dec = {
            "5d9b06d41b9d1d2d04df7755363e94a9", "79487192aa45709c115559d6e9280f6e",
            "ae506924c8ce331bb918fc5bdfb195fa", "bbffbfc8939eaaffafb8e22769e323aa",
            "3cc2f07cc07a8bec0f3ea0ed2ae33e4a", "f36f01291d0b96d591e228b72d011c36",
            "1c4b0c1e950182b1ce696af5c0bfc5df", "99bb99ff99bb99ffffffffffffffffff"};
        byte[] b = Tools.unhex("7f679d90bebc24305a468d42b9d4edcd");
        Kuznechik.x(b, k[9]);
        Kuznechik.lInv(b);
        eq("K dec L^-1", hex(b), "8a6b930a52211b45c5baa43ff8b91319");
        Kuznechik.sInv(b);
        eq("K dec S^-1 L^-1", hex(b), "76ca149eef27d1b10d17e3d5d68e5a72");
        for (int i = 8; i >= 1; i--) {
            Kuznechik.x(b, k[i]);
            Kuznechik.lInv(b);
            Kuznechik.sInv(b);
            eq("K dec step K_" + (i + 1), hex(b), dec[8 - i]);
        }
        byte[] back = new byte[16];
        Kuznechik.decrypt(k, ct, back);
        eq("K decrypt", hex(back), "1122334455667700ffeeddccbbaa9988");
        boolean inPlace = true;
        java.util.Random rnd = new java.util.Random(34);
        for (int n = 0; n < 200; n++) {
            byte[] kk = new byte[32];
            byte[] p = new byte[16];
            rnd.nextBytes(kk);
            rnd.nextBytes(p);
            byte[][] w = Kuznechik.expand(kk);
            byte[] c = new byte[16];
            Kuznechik.encrypt(w, p, c);
            byte[] q = new byte[16];
            Kuznechik.decrypt(w, c, q);
            inPlace &= java.util.Arrays.equals(p, q);
        }
        eq("K decrypt(encrypt(x)) = x на 200 блоках", String.valueOf(inPlace), "true");
    }

    // ---------------- Магма ----------------
    static void magma() {
        String[][] tv = {
            {"fdb97531", "2a196f34"}, {"2a196f34", "ebd9f03a"},
            {"ebd9f03a", "b039bb3d"}, {"b039bb3d", "68695433"}};
        for (int i = 0; i < tv.length; i++) {
            eq("M t #" + (i + 1), hex32(Magma.t((int) Long.parseLong(tv[i][0], 16))), tv[i][1]);
        }
        String[][] gv = {
            {"87654321", "fedcba98", "fdcbc20c"}, {"fdcbc20c", "87654321", "7e791a4b"},
            {"7e791a4b", "fdcbc20c", "c76549ec"}, {"c76549ec", "7e791a4b", "9791c849"}};
        for (int i = 0; i < gv.length; i++) {
            int k = (int) Long.parseLong(gv[i][0], 16);
            int a = (int) Long.parseLong(gv[i][1], 16);
            eq("M g #" + (i + 1), hex32(Magma.g(k, a)), gv[i][2]);
        }
        String key = "ffeeddccbbaa99887766554433221100f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff";
        int[] k = Magma.expand(Tools.unhex(key));
        String[] k8 = {"ffeeddcc", "bbaa9988", "77665544", "33221100",
                       "f0f1f2f3", "f4f5f6f7", "f8f9fafb", "fcfdfeff"};
        StringBuffer want = new StringBuffer();
        StringBuffer got = new StringBuffer();
        for (int i = 0; i < 32; i++) {
            want.append(i < 24 ? k8[i % 8] : k8[31 - i]).append(' ');
            got.append(hex32(k[i])).append(' ');
        }
        eq("M K_1..K_32", got.toString(), want.toString());
        String[] rounds = {
            "28da3b14", "b14337a5", "633a7c68", "ea89c02c", "11fe726d", "ad0310a4",
            "37d97f25", "46324615", "ce995f2a", "93c1f449", "4811c7ad", "c4b3edca",
            "44ca5ce1", "fef51b68", "2098cd86", "4f15b0bb", "e32805bc", "e7116722",
            "89cadf21", "bac8444d", "11263a21", "625434c3", "8025c0a5", "b0d66514",
            "47b1d5f4", "c78e6d50", "80251e99", "2b96eca6", "05ef4401", "239a4577",
            "c2d8ca3d"};
        int a1 = (int) Long.parseLong("fedcba98", 16);
        int a0 = 0x76543210;
        boolean allRounds = true;
        for (int i = 0; i < 31; i++) {
            int t = a0;
            a0 = Magma.g(k[i], a0) ^ a1;
            a1 = t;
            if (!hex32(a0).equals(rounds[i])) {
                allRounds = false;
                System.out.println("FAIL M round " + (i + 1) + " " + hex32(a0));
            }
        }
        eq("M все 31 раунд G[K_i] совпали", String.valueOf(allRounds), "true");
        byte[] pt = Tools.unhex("fedcba9876543210");
        byte[] ct = new byte[8];
        Magma.encrypt(k, pt, ct);
        eq("M encrypt", hex(ct), "4ee901e5c2d8ca3d");
        byte[] back = new byte[8];
        Magma.decrypt(k, ct, back);
        eq("M decrypt", hex(back), "fedcba9876543210");
    }

    public static void main(String[] args) {
        kuz();
        magma();
        System.out.println(failed ? "SOME FAILED" : "ALL GOST OK");
    }
}
