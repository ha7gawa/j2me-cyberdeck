import java.util.Random;
import sprav.AES;

/** Проверка фрагментов и чисел из главы 13_aes. Код фрагментов скопирован из главы. */
public class AesChapterTest {
    // ---- из главы: умножение и обращение ----
    static int mul(int a, int b) {
        int p = 0;
        while (b != 0) {
            if ((b & 1) != 0) p ^= a;
            a <<= 1;
            if ((a & 0x100) != 0)
                a ^= 0x11B;
            b >>>= 1;
        }
        return p;
    }

    static int inverse(int x) {
        int r = 1, e = 254;
        while (e > 0) {
            if ((e & 1) != 0)
                r = mul(r, x);
            x = mul(x, x);
            e >>>= 1;
        }
        return r;
    }

    // ---- из главы: постоянное время ----
    static int mulCT(int a, int b) {
        int p = 0;
        for (int i = 0; i < 8; i++) {
            p ^= a & -(b & 1);
            int hi = -((a >>> 7) & 1);
            a = ((a << 1) ^ (0x1B & hi))
                & 0xFF;
            b >>>= 1;
        }
        return p;
    }

    // ---- из главы: encrypt в «экранной» записи ----
    static final byte[] SBOX = sbox();

    static byte[] sbox() {
        byte[] t = new byte[256];
        for (int x = 0; x < 256; x++) {
            int b = x == 0 ? 0 : inverse(x);
            int s = b ^ rotl8(b, 1)
              ^ rotl8(b, 2) ^ rotl8(b, 3)
              ^ rotl8(b, 4) ^ 0x63;
            t[x] = (byte) s;
        }
        return t;
    }

    static int rotl8(int v, int n) {
        return ((v << n) | (v >>> (8 - n)))
               & 0xFF;
    }

    static void encrypt(byte[] w,
        byte[] in, byte[] out) {
      int nr = w.length / 16 - 1;
      byte[] s = new byte[16];
      System.arraycopy(in, 0, s, 0, 16);
      addRoundKey(s, w, 0);
      for (int r = 1; r <= nr; r++) {
        for (int i = 0; i < 16; i++)
          s[i] = SBOX[s[i] & 0xFF];
        shiftRows(s);
        if (r != nr) mixColumns(s);
        addRoundKey(s, w, r);
      }
      System.arraycopy(s, 0, out, 0, 16);
    }

    static void addRoundKey(byte[] s,
        byte[] w, int r) {
      for (int i = 0; i < 16; i++)
        s[i] ^= w[16 * r + i];
    }

    static void shiftRows(byte[] s) {
      byte[] t = new byte[16];
      for (int c = 0; c < 4; c++)
        for (int r = 0; r < 4; r++)
          t[r + 4 * c] =
            s[r + 4 * ((c + r) % 4)];
      System.arraycopy(t, 0, s, 0, 16);
    }

    static void mixColumns(byte[] s) {
      for (int c = 0; c < 4; c++) {
        int k = 4 * c;
        int a0 = s[k] & 0xFF;
        int a1 = s[k + 1] & 0xFF;
        int a2 = s[k + 2] & 0xFF;
        int a3 = s[k + 3] & 0xFF;
        s[k] = (byte) (mul(a0, 2)
          ^ mul(a1, 3) ^ a2 ^ a3);
        s[k + 1] = (byte) (a0
          ^ mul(a1, 2) ^ mul(a2, 3) ^ a3);
        s[k + 2] = (byte) (a0 ^ a1
          ^ mul(a2, 2) ^ mul(a3, 3));
        s[k + 3] = (byte) (mul(a0, 3)
          ^ a1 ^ a2 ^ mul(a3, 2));
      }
    }

    // ---- из главы: CTR ----
    static void ctr(byte[] w,
        byte[] iv16, byte[] d,
        int off, int len) {
      byte[] ctr = new byte[16];
      byte[] ks = new byte[16];
      System.arraycopy(iv16, 0,
          ctr, 0, 16);
      while (len > 0) {
        encrypt(w, ctr, ks);
        int n = len < 16 ? len : 16;
        for (int i = 0; i < n; i++)
          d[off + i] ^= ks[i];
        off += n;
        len -= n;
        // счётчик +1, big-endian
        for (int i = 15; i >= 0; i--)
          if (++ctr[i] != 0) break;
      }
    }

    static String hex(byte[] b) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < b.length; i++) sb.append(String.format("%02x", b[i] & 0xff));
        return sb.toString();
    }

    static void check(String what, boolean ok) {
        System.out.println((ok ? "OK   " : "FAIL ") + what);
        if (!ok) failed = true;
    }

    static boolean failed;

    public static void main(String[] args) {
        check("0x57*0x13 = 0xfe", mul(0x57, 0x13) == 0xfe);
        check("0x57*0x02,04,08,10 = ae,47,8e,07", mul(0x57, 2) == 0xae && mul(0x57, 4) == 0x47
                && mul(0x57, 8) == 0x8e && mul(0x57, 0x10) == 0x07);
        check("0x57*0x83 = 0xc1", mul(0x57, 0x83) == 0xc1);
        check("inverse(0x53) = 0xca", inverse(0x53) == 0xca);
        check("S(00)=63 S(01)=7c S(53)=ed", (SBOX[0] & 0xff) == 0x63 && (SBOX[1] & 0xff) == 0x7c
                && (SBOX[0x53] & 0xff) == 0xed);
        boolean fixed = false, opp = false;
        for (int x = 0; x < 256; x++) {
            if ((SBOX[x] & 0xff) == x) fixed = true;
            if ((SBOX[x] & 0xff) == (x ^ 0xff)) opp = true;
        }
        check("S-box: нет неподвижных и противоположных точек", !fixed && !opp);
        int rc = 1;
        StringBuffer rcs = new StringBuffer();
        for (int i = 0; i < 10; i++) { rcs.append(String.format("%02x ", rc)); rc = mul(rc, 2); }
        check("rcon = " + rcs, rcs.toString().equals("01 02 04 08 10 20 40 80 1b 36 "));
        check("3*a = xtime(a)^a для всех a", allMul3());
        boolean ct = true;
        for (int a = 0; a < 256; a++) for (int b = 0; b < 256; b++) ct &= mulCT(a, b) == mul(a, b);
        check("mulCT = mul на всех 65536 парах", ct);
        check("размеры w: 176/208/240", AES.expand(new byte[16]).length == 176
                && AES.expand(new byte[24]).length == 208 && AES.expand(new byte[32]).length == 240);
        Random r = new Random(7);
        boolean enc = true;
        for (int n = 0; n < 300; n++) {
            byte[] key = new byte[16 + 8 * (n % 3)];
            byte[] p = new byte[16];
            r.nextBytes(key);
            r.nextBytes(p);
            byte[] w = AES.expand(key);
            byte[] a = new byte[16], b = new byte[16];
            AES.encrypt(w, p, a);
            encrypt(w, p, b);
            enc &= java.util.Arrays.equals(a, b);
        }
        check("encrypt главы = AES.java на 300 блоках", enc);
        // CTR: печатаем для сверки с openssl
        byte[] key = new byte[16];
        byte[] iv = new byte[16];
        r.nextBytes(key);
        r.nextBytes(iv);
        iv[15] = (byte) 0xfe; iv[14] = (byte) 0xff;  // перенос через байты счётчика
        byte[] data = new byte[53];
        r.nextBytes(data);
        byte[] c = data.clone();
        ctr(AES.expand(key), iv, c, 0, c.length);
        System.out.println("CTR " + hex(key) + " " + hex(iv) + " " + hex(data) + " " + hex(c));
        System.out.println(failed ? "SOME FAILED" : "ALL CHAPTER CHECKS OK");
    }

    static boolean allMul3() {
        for (int a = 0; a < 256; a++) {
            int xt = ((a << 1) ^ ((a & 0x80) != 0 ? 0x1b : 0)) & 0xff;
            if (mul(a, 3) != (xt ^ a)) return false;
        }
        return true;
    }
}
