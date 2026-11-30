// ChaCha20 из главы справочника: проверка по RFC 8439 и скорость.
public class ChaCha {

  static int rotl(int v, int n) {
    return (v << n) | (v >>> (32 - n));
  }

  static void qr(int[] x, int a, int b,
                 int c, int d) {
    x[a] += x[b];
    x[d] = rotl(x[d] ^ x[a], 16);
    x[c] += x[d];
    x[b] = rotl(x[b] ^ x[c], 12);
    x[a] += x[b];
    x[d] = rotl(x[d] ^ x[a], 8);
    x[c] += x[d];
    x[b] = rotl(x[b] ^ x[c], 7);
  }

  static int le32(byte[] b, int o) {
    return (b[o] & 0xFF)
      | (b[o + 1] & 0xFF) << 8
      | (b[o + 2] & 0xFF) << 16
      | (b[o + 3] & 0xFF) << 24;
  }

  static void block(byte[] key, int counter,
      byte[] nonce, byte[] out) {
    int[] s = new int[16];
    s[0] = 0x61707865;
    s[1] = 0x3320646e;
    s[2] = 0x79622d32;
    s[3] = 0x6b206574;
    for (int i = 0; i < 8; i++)
      s[4 + i] = le32(key, 4 * i);
    s[12] = counter;
    s[13] = le32(nonce, 0);
    s[14] = le32(nonce, 4);
    s[15] = le32(nonce, 8);
    int[] x = new int[16];
    System.arraycopy(s, 0, x, 0, 16);
    for (int i = 0; i < 10; i++) {
      qr(x, 0, 4, 8, 12);
      qr(x, 1, 5, 9, 13);
      qr(x, 2, 6, 10, 14);
      qr(x, 3, 7, 11, 15);
      qr(x, 0, 5, 10, 15);
      qr(x, 1, 6, 11, 12);
      qr(x, 2, 7, 8, 13);
      qr(x, 3, 4, 9, 14);
    }
    for (int i = 0; i < 16; i++) {
      int v = x[i] + s[i];
      out[4 * i] = (byte) v;
      out[4 * i + 1] = (byte) (v >>> 8);
      out[4 * i + 2] = (byte) (v >>> 16);
      out[4 * i + 3] = (byte) (v >>> 24);
    }
  }

  static String hex(byte[] b, int off, int n) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < n; i++) {
      int v = b[off + i] & 0xFF;
      sb.append("0123456789abcdef".charAt(v >> 4));
      sb.append("0123456789abcdef".charAt(v & 15));
    }
    return sb.toString();
  }

  public static void main(String[] args) {
    byte[] key = new byte[32];
    for (int i = 0; i < 32; i++) key[i] = (byte) i;
    byte[] nonce = {0, 0, 0, 9, 0, 0, 0, 0x4a,
                    0, 0, 0, 0};
    byte[] out = new byte[64];
    block(key, 1, nonce, out);
    String got = hex(out, 0, 64);
    String want = "10f1e7e4d13b5915500fdd1fa32071c4"
      + "c7d1f4c733c068030422aa9ac3d46c4e"
      + "d2826446079faa0914c2d705d98b02a2"
      + "b5129cd1de164eb9cbd083e8a2503c4e";
    System.out.println(got.equals(want)
      ? "RFC 8439: СОВПАДАЕТ" : "RFC 8439: ОШИБКА");
    for (int i = 0; i < 64; i += 16)
      System.out.println(hex(out, i, 16));
    long t0 = System.currentTimeMillis();
    for (int i = 0; i < 16; i++)
      block(key, i, nonce, out);
    long dt = System.currentTimeMillis() - t0;
    System.out.println("1 КБ потока: " + dt + " мс");
  }
}
