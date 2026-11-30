// Код из главы справочника. Проверка по тест-векторам стандарта.
/**
 * Кузнечик, ГОСТ Р 34.12-2015 (RFC 7801): блок 16 байт, ключ 32 байта.
 * Код из главы «Кузнечик». Байт 0 массива это старший байт a_15 стандарта,
 * то есть порядок совпадает с записью тест-векторов слева направо.
 */
public class Kuznechik {

    /** Таблица pi из стандарта, 256 байт. */
    private static final String PI_HEX =
        "fceedd11cf6e3116fbc4fada23c5044de977f0db932e99ba1736f1bb14cd5fc1"
      + "f918655ae25cef21811c3c428b018e4f058402aee36a8fa0060bed987fd4d31f"
      + "eb342c51eac848abf22a68a2fd3aceccb5700e56080c7612bf7213479cb75d87"
      + "15a19629107b9ac7f391786f9d9eb2b13275193dff358a7e6d54c680c3bd0d57"
      + "dff524a93ea843c9d779d6f67c22b903e00fecde7a94b0bcdce828504e330a4a"
      + "a79760731e0062441ab83882649f2641ad454692275e552f8ca3a57d69d5953b"
      + "0758b34086ac1df730376be488d9e789e11b83494c3ff8fe8d53aa90cad88561"
      + "207167a42d2b095bcb9b25d0bee56c5259a674d2e6f4b4c0d166afc2394b63b6";

    static final byte[] PI = new byte[256];
    static final byte[] PI_INV = new byte[256];

    /** Коэффициенты l для байтов a_15 ... a_0. */
    static final int[] LC = {
        148, 32, 133, 16, 194, 192, 1, 251, 1, 192, 194, 16, 133, 32, 148, 1
    };

    /** MT[i][x] = LC[i] * x в поле: убирает умножение циклом из R. */
    static final byte[][] MT = new byte[16][256];

    static {
        for (int i = 0; i < 256; i++) {
            int v = Integer.parseInt(PI_HEX.substring(2 * i, 2 * i + 2), 16);
            PI[i] = (byte) v;
            PI_INV[v] = (byte) i;
        }
        for (int i = 0; i < 16; i++) {
            for (int x = 0; x < 256; x++) {
                MT[i][x] = (byte) mul(LC[i], x);
            }
        }
    }

    private Kuznechik() {
    }

    /** Умножение в GF(2^8) по модулю x^8 + x^7 + x^6 + x + 1 (0x1C3). */
    static int mul(int a, int b) {
        int p = 0;
        while (b != 0) {
            if ((b & 1) != 0) {
                p ^= a;
            }
            a <<= 1;
            if ((a & 0x100) != 0) {
                a ^= 0x1C3;
            }
            b >>>= 1;
        }
        return p;
    }

    private static int lin(byte[] a) {
        int x = 0;
        for (int i = 0; i < 16; i++) {
            x ^= MT[i][a[i] & 0xFF];
        }
        return x;
    }

    /** R: сдвиг на байт вправо, в освободившийся байт 0 идёт l(a). */
    static void r(byte[] a) {
        int x = lin(a);
        for (int i = 15; i > 0; i--) {
            a[i] = a[i - 1];
        }
        a[0] = (byte) x;
    }

    /** Обратное к R: сдвиг влево, в байт 15 идёт l от сдвинутого. */
    static void rInv(byte[] a) {
        byte first = a[0];
        for (int i = 0; i < 15; i++) {
            a[i] = a[i + 1];
        }
        a[15] = first;
        a[15] = (byte) lin(a);
    }

    static void l(byte[] a) {
        for (int i = 0; i < 16; i++) {
            r(a);
        }
    }

    static void lInv(byte[] a) {
        for (int i = 0; i < 16; i++) {
            rInv(a);
        }
    }

    static void s(byte[] a) {
        for (int i = 0; i < 16; i++) {
            a[i] = PI[a[i] & 0xFF];
        }
    }

    static void sInv(byte[] a) {
        for (int i = 0; i < 16; i++) {
            a[i] = PI_INV[a[i] & 0xFF];
        }
    }

    static void x(byte[] a, byte[] k) {
        for (int i = 0; i < 16; i++) {
            a[i] ^= k[i];
        }
    }

    /** Ключ 32 байта -> 10 ключей раундов по 16 байт. */
    public static byte[][] expand(byte[] key) {
        byte[][] k = new byte[10][16];
        byte[] a1 = new byte[16];
        byte[] a0 = new byte[16];
        System.arraycopy(key, 0, a1, 0, 16);
        System.arraycopy(key, 16, a0, 0, 16);
        System.arraycopy(a1, 0, k[0], 0, 16);
        System.arraycopy(a0, 0, k[1], 0, 16);
        byte[] c = new byte[16];
        for (int i = 1; i <= 32; i++) {
            for (int j = 0; j < 16; j++) {
                c[j] = 0;
            }
            c[15] = (byte) i;
            l(c);                         // C_i = L(i)
            byte[] t = new byte[16];      // F[C_i](a1, a0)
            System.arraycopy(a1, 0, t, 0, 16);
            x(t, c);
            s(t);
            l(t);
            x(t, a0);
            a0 = a1;
            a1 = t;
            if (i % 8 == 0) {
                System.arraycopy(a1, 0, k[i / 4], 0, 16);
                System.arraycopy(a0, 0, k[i / 4 + 1], 0, 16);
            }
        }
        return k;
    }

    /** Шифрование блока: 9 раз X, S, L и в конце X. */
    public static void encrypt(byte[][] k, byte[] in, byte[] out) {
        byte[] a = new byte[16];
        System.arraycopy(in, 0, a, 0, 16);
        for (int i = 0; i < 9; i++) {
            x(a, k[i]);
            s(a);
            l(a);
        }
        x(a, k[9]);
        System.arraycopy(a, 0, out, 0, 16);
    }

    /** Расшифровка: X, затем 9 раз L^-1, S^-1, X с ключами с конца. */
    public static void decrypt(byte[][] k, byte[] in, byte[] out) {
        byte[] a = new byte[16];
        System.arraycopy(in, 0, a, 0, 16);
        x(a, k[9]);
        for (int i = 8; i >= 0; i--) {
            lInv(a);
            sInv(a);
            x(a, k[i]);
        }
        System.arraycopy(a, 0, out, 0, 16);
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
    String key = "8899aabbccddeeff0011223344556677fedcba98765432100123456789abcdef";
    String pt = "1122334455667700ffeeddccbbaa9988";
    System.out.println("Кузнечик, RFC 7801:");
    byte[][] k = expand(unhex(key));
    check("K_10", hex(k[9]), "72e9dd7416bcf45b755dbaa88e4a4043");
    byte[] ct = new byte[16];
    byte[] back = new byte[16];
    encrypt(k, unhex(pt), ct);
    decrypt(k, ct, back);
    check("шифр", hex(ct), "7f679d90bebc24305a468d42b9d4edcd");
    check("расшифровка", hex(back), pt);
    byte[] blk = new byte[16];
    long t0 = System.currentTimeMillis();
    for (int i = 0; i < 4; i++) encrypt(k, blk, blk);
    System.out.println("64 байта: " + (System.currentTimeMillis() - t0) + " мс");
  }
}
