// Пример из Справочника: «Сжатие данных» (PackBits RLE, CLDC 1.1)
// Серии >= 3 кодируются парой (len, byte), остальные — сырым блоком (128+n, ...).
public class RleDemo {

    static int rleEncode(byte[] in, int n, byte[] out) {
        int p = 0, q = 0;
        while (p < n) {
            int run = 1;
            while (p + run < n && run < 127 && in[p + run] == in[p]) {
                run++;
            }
            if (run >= 3) {
                out[q++] = (byte) run;
                out[q++] = in[p];
                p += run;
            } else {
                int st = p;
                while (p < n && (p - st) < 127) {
                    if (p + 2 < n && in[p] == in[p + 1] && in[p] == in[p + 2]) {
                        break;
                    }
                    p++;
                }
                int raw = p - st;
                out[q++] = (byte) (128 + raw);
                for (int i = 0; i < raw; i++) {
                    out[q++] = in[st + i];
                }
            }
        }
        return q;
    }

    static int rleDecode(byte[] in, int inLen, byte[] out) {
        int p = 0, q = 0;
        while (p < inLen) {
            int hdr = in[p++] & 0xff;
            if (hdr < 128) {
                byte v = in[p++];
                for (int i = 0; i < hdr; i++) {
                    out[q++] = v;
                }
            } else {
                int n = hdr - 128;
                for (int i = 0; i < n; i++) {
                    out[q++] = in[p++];
                }
            }
        }
        return q;
    }

    static void test(String s) {
        byte[] src = s.getBytes();
        byte[] enc = new byte[src.length * 2 + 4];
        byte[] dec = new byte[src.length + 4];
        int elen = rleEncode(src, src.length, enc);
        int dlen = rleDecode(enc, elen, dec);
        boolean ok = dlen == src.length;
        for (int i = 0; i < src.length && ok; i++) {
            if (dec[i] != src[i]) {
                ok = false;
            }
        }
        System.out.println(s + ": " + src.length + " -> " + elen + " Б (" + (ok ? "OK" : "ОШИБКА") + ")");
    }

    public static void main(String[] args) {
        test("AAAAAABBBCCCCCCCC");
        test("AABBBBBBXYZ");
        test("ABCDEFGH");
    }
}
