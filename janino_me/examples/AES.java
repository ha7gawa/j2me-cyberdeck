// Код из главы справочника. Проверка по тест-векторам стандарта.
/**
 * AES (FIPS-197) для ключей 128, 192 и 256 бит, один блок 16 байт.
 * Код из главы «AES». Таблица замен не записана вручную, а вычисляется:
 * обратный элемент в поле GF(2^8) и аффинное преобразование.
 *
 * Учебная реализация: обращения к таблице по секретному индексу
 * дают утечку через кэш (см. главу о постоянном времени).
 */
public class AES {

    static final byte[] SBOX = new byte[256];
    static final byte[] INV = new byte[256];

    static {
        for (int x = 0; x < 256; x++) {
            int b = x == 0 ? 0 : inverse(x);
            int s = b ^ rotl8(b, 1) ^ rotl8(b, 2) ^ rotl8(b, 3) ^ rotl8(b, 4) ^ 0x63;
            SBOX[x] = (byte) s;
            INV[s] = (byte) x;
        }
    }

    private AES() {
    }

    /** Умножение в GF(2^8) по модулю x^8 + x^4 + x^3 + x + 1 (0x11B). */
    static int mul(int a, int b) {
        int p = 0;
        while (b != 0) {
            if ((b & 1) != 0) {
                p ^= a;
            }
            a <<= 1;
            if ((a & 0x100) != 0) {
                a ^= 0x11B;
            }
            b >>>= 1;
        }
        return p;
    }

    /** Обратный элемент: x^254, так как x^255 = 1 для x != 0. */
    static int inverse(int x) {
        int r = 1;
        int e = 254;
        while (e > 0) {
            if ((e & 1) != 0) {
                r = mul(r, x);
            }
            x = mul(x, x);
            e >>>= 1;
        }
        return r;
    }

    static int rotl8(int v, int n) {
        return ((v << n) | (v >>> (8 - n))) & 0xFF;
    }

    /** Расширение ключа: 16, 24 или 32 байта -> ключи всех раундов. */
    public static byte[] expand(byte[] key) {
        int nk = key.length / 4;          // 4, 6 или 8 слов
        int nr = nk + 6;                  // 10, 12 или 14 раундов
        int words = 4 * (nr + 1);
        byte[] w = new byte[4 * words];
        System.arraycopy(key, 0, w, 0, key.length);
        int rcon = 1;
        byte[] t = new byte[4];
        for (int i = nk; i < words; i++) {
            System.arraycopy(w, 4 * (i - 1), t, 0, 4);
            if (i % nk == 0) {
                byte f = t[0];             // RotWord
                t[0] = t[1];
                t[1] = t[2];
                t[2] = t[3];
                t[3] = f;
                for (int j = 0; j < 4; j++) {
                    t[j] = SBOX[t[j] & 0xFF];  // SubWord
                }
                t[0] ^= (byte) rcon;
                rcon = mul(rcon, 2);
            } else if (nk > 6 && i % nk == 4) {
                for (int j = 0; j < 4; j++) {
                    t[j] = SBOX[t[j] & 0xFF];
                }
            }
            for (int j = 0; j < 4; j++) {
                w[4 * i + j] = (byte) (w[4 * (i - nk) + j] ^ t[j]);
            }
        }
        return w;
    }

    private static void addRoundKey(byte[] s, byte[] w, int round) {
        for (int i = 0; i < 16; i++) {
            s[i] ^= w[16 * round + i];
        }
    }

    // Состояние: байт i лежит в строке i % 4, столбце i / 4.
    private static void shiftRows(byte[] s) {
        byte[] t = new byte[16];
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                t[r + 4 * c] = s[r + 4 * ((c + r) % 4)];
            }
        }
        System.arraycopy(t, 0, s, 0, 16);
    }

    private static void invShiftRows(byte[] s) {
        byte[] t = new byte[16];
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                t[r + 4 * ((c + r) % 4)] = s[r + 4 * c];
            }
        }
        System.arraycopy(t, 0, s, 0, 16);
    }

    private static void mixColumns(byte[] s) {
        for (int c = 0; c < 4; c++) {
            int a0 = s[4 * c] & 0xFF;
            int a1 = s[4 * c + 1] & 0xFF;
            int a2 = s[4 * c + 2] & 0xFF;
            int a3 = s[4 * c + 3] & 0xFF;
            s[4 * c] = (byte) (mul(a0, 2) ^ mul(a1, 3) ^ a2 ^ a3);
            s[4 * c + 1] = (byte) (a0 ^ mul(a1, 2) ^ mul(a2, 3) ^ a3);
            s[4 * c + 2] = (byte) (a0 ^ a1 ^ mul(a2, 2) ^ mul(a3, 3));
            s[4 * c + 3] = (byte) (mul(a0, 3) ^ a1 ^ a2 ^ mul(a3, 2));
        }
    }

    private static void invMixColumns(byte[] s) {
        for (int c = 0; c < 4; c++) {
            int a0 = s[4 * c] & 0xFF;
            int a1 = s[4 * c + 1] & 0xFF;
            int a2 = s[4 * c + 2] & 0xFF;
            int a3 = s[4 * c + 3] & 0xFF;
            s[4 * c] = (byte) (mul(a0, 14) ^ mul(a1, 11) ^ mul(a2, 13) ^ mul(a3, 9));
            s[4 * c + 1] = (byte) (mul(a0, 9) ^ mul(a1, 14) ^ mul(a2, 11) ^ mul(a3, 13));
            s[4 * c + 2] = (byte) (mul(a0, 13) ^ mul(a1, 9) ^ mul(a2, 14) ^ mul(a3, 11));
            s[4 * c + 3] = (byte) (mul(a0, 11) ^ mul(a1, 13) ^ mul(a2, 9) ^ mul(a3, 14));
        }
    }

    /** Шифрование одного блока: in и out по 16 байт, w из expand(). */
    public static void encrypt(byte[] w, byte[] in, byte[] out) {
        int nr = w.length / 16 - 1;
        byte[] s = new byte[16];
        System.arraycopy(in, 0, s, 0, 16);
        addRoundKey(s, w, 0);
        for (int round = 1; round <= nr; round++) {
            for (int i = 0; i < 16; i++) {
                s[i] = SBOX[s[i] & 0xFF];     // SubBytes
            }
            shiftRows(s);
            if (round != nr) {
                mixColumns(s);                // в последнем раунде нет
            }
            addRoundKey(s, w, round);
        }
        System.arraycopy(s, 0, out, 0, 16);
    }

    /** Расшифровка одного блока: обратные шаги в обратном порядке. */
    public static void decrypt(byte[] w, byte[] in, byte[] out) {
        int nr = w.length / 16 - 1;
        byte[] s = new byte[16];
        System.arraycopy(in, 0, s, 0, 16);
        addRoundKey(s, w, nr);
        for (int round = nr - 1; round >= 0; round--) {
            invShiftRows(s);
            for (int i = 0; i < 16; i++) {
                s[i] = INV[s[i] & 0xFF];
            }
            addRoundKey(s, w, round);
            if (round != 0) {
                invMixColumns(s);
            }
        }
        System.arraycopy(s, 0, out, 0, 16);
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
    String pt = "00112233445566778899aabbccddeeff";
    String[] keys = {
      "000102030405060708090a0b0c0d0e0f",
      "000102030405060708090a0b0c0d0e0f1011121314151617",
      "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"};
    String[] cts = {
      "69c4e0d86a7b0430d8cdb78070b4c55a",
      "dda97ca4864cdfe06eaf70a0ec0d7191",
      "8ea2b7ca516745bfeafc49904b496089"};
    System.out.println("AES, FIPS-197:");
    for (int k = 0; k < 3; k++) {
      byte[] w = expand(unhex(keys[k]));
      byte[] ct = new byte[16];
      byte[] back = new byte[16];
      encrypt(w, unhex(pt), ct);
      decrypt(w, ct, back);
      check("AES-" + keys[k].length() * 4 + " шифр", hex(ct), cts[k]);
      check("AES-" + keys[k].length() * 4 + " расшифровка", hex(back), pt);
    }
    byte[] w = expand(unhex(keys[0]));
    byte[] blk = new byte[16];
    long t0 = System.currentTimeMillis();
    for (int i = 0; i < 16; i++) encrypt(w, blk, blk);
    System.out.println("256 байт AES-128: " + (System.currentTimeMillis() - t0) + " мс");
  }
}
