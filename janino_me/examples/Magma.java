// Код из главы справочника. Проверка по тест-векторам стандарта.
/**
 * Магма, ГОСТ Р 34.12-2015 (RFC 8891): блок 8 байт, ключ 32 байта,
 * сеть Фейстеля из 32 раундов. Код из главы «Магма».
 * Байты читаются как big-endian, как в стандарте 2015 года.
 */
public class Magma {

    /** Восемь таблиц по 16 значений (набор id-tc26-gost-28147-param-Z). */
    private static final String PI_HEX =
        "c462a5b9e8d703f1"   // Pi_0: младшие 4 бита
      + "68239a5c1e47bd0f"
      + "b3582fade174c960"
      + "c821d4f670a53e9b"
      + "7f5a816d093eb42c"
      + "5df692cab78143e0"
      + "8e25691cf4b0da37"
      + "17ed05834fa69cb2";  // Pi_7: старшие 4 бита

    static final byte[][] PI = new byte[8][16];

    static {
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 16; j++) {
                PI[i][j] = (byte) Character.digit(PI_HEX.charAt(16 * i + j), 16);
            }
        }
    }

    private Magma() {
    }

    /** t: каждая тетрада (4 бита) заменяется по своей таблице. */
    static int t(int a) {
        int r = 0;
        for (int i = 0; i < 8; i++) {
            r |= PI[i][(a >>> (4 * i)) & 15] << (4 * i);
        }
        return r;
    }

    /** g[k](a): сложение по модулю 2^32, замена, сдвиг на 11 влево. */
    static int g(int k, int a) {
        int x = t(a + k);
        return (x << 11) | (x >>> 21);
    }

    static int be32(byte[] b, int off) {
        return (b[off] & 0xFF) << 24 | (b[off + 1] & 0xFF) << 16
             | (b[off + 2] & 0xFF) << 8 | (b[off + 3] & 0xFF);
    }

    static void st32(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8);
        b[off + 3] = (byte) v;
    }

    /** 32 ключа раундов: K1..K8 три раза подряд, затем K8..K1. */
    public static int[] expand(byte[] key) {
        int[] k = new int[32];
        for (int i = 0; i < 8; i++) {
            k[i] = be32(key, 4 * i);
        }
        for (int i = 8; i < 24; i++) {
            k[i] = k[i - 8];
        }
        for (int i = 24; i < 32; i++) {
            k[i] = k[31 - i];
        }
        return k;
    }

    private static void run(int[] k, boolean dec, byte[] in, byte[] out) {
        int a1 = be32(in, 0);
        int a0 = be32(in, 4);
        for (int i = 0; i < 31; i++) {
            int key = k[dec ? 31 - i : i];
            int t = a0;
            a0 = g(key, a0) ^ a1;
            a1 = t;
        }
        a1 ^= g(k[dec ? 0 : 31], a0);   // последний раунд без обмена
        st32(out, 0, a1);
        st32(out, 4, a0);
    }

    public static void encrypt(int[] k, byte[] in, byte[] out) {
        run(k, false, in, out);
    }

    public static void decrypt(int[] k, byte[] in, byte[] out) {
        run(k, true, in, out);
    }

  static String hex(byte[] b) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < b.length; i++) {
      int v = b[i] & 0xFF;
      sb.append("0123456789abcdef".charAt(v >> 4));
      sb.append("0123456789abcdef".charAt(v & 15));
    }
    return sb.toString();
  }

  static byte[] unhex(String s) {
    byte[] b = new byte[s.length() / 2];
    for (int i = 0; i < b.length; i++)
      b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
    return b;
  }

  static void check(String what, String got, String want) {
    System.out.println(what + ": " + (got.equals(want) ? "OK" : "ОШИБКА " + got));
  }

  public static void main(String[] args) {
    String key = "ffeeddccbbaa99887766554433221100f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff";
    System.out.println("Магма, RFC 8891:");
    check("t(fdb97531)", Integer.toHexString(t(0xfdb97531)), "2a196f34");
    check("g[87654321](fedcba98)", Integer.toHexString(g(0x87654321, 0xfedcba98)), "fdcbc20c");
    int[] k = expand(unhex(key));
    byte[] ct = new byte[8];
    byte[] back = new byte[8];
    encrypt(k, unhex("fedcba9876543210"), ct);
    decrypt(k, ct, back);
    check("шифр", hex(ct), "4ee901e5c2d8ca3d");
    check("расшифровка", hex(back), "fedcba9876543210");
    byte[] blk = new byte[8];
    long t0 = System.currentTimeMillis();
    for (int i = 0; i < 32; i++) encrypt(k, blk, blk);
    System.out.println("256 байт: " + (System.currentTimeMillis() - t0) + " мс");
  }
}
