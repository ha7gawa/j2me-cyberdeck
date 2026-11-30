// Примеры из Справочника: «Сжатие данных» (CLDC 1.1 / JME Javac)
// Канонический декодер Хаффмана (ABRACADABRA) + перекрытие LZ77.
public class HuffDemo {

    static int readBit(byte[] in, int[] st) {
        int bit = (in[st[0]] >>> st[1]) & 1;
        if (++st[1] == 8) {
            st[1] = 0;
            st[0]++;
        }
        return bit;
    }

    static int huffDec(byte[] in, int[] st, int[] cnt, int[] sym) {
        int code = 0, first = 0, idx = 0;
        for (int len = 1; len <= 15; len++) {
            code = (code << 1) | readBit(in, st);
            int c = cnt[len];
            if (code - c < first) {
                return sym[idx + (code - first)];
            }
            idx += c;
            first = (first + c) << 1;
        }
        return -1;
    }

    static void putBits(byte[] buf, int[] bp, int code, int len) {
        for (int i = len - 1; i >= 0; i--) {
            int bit = (code >>> i) & 1;
            if (bit != 0) {
                buf[bp[0]] |= (byte) (1 << bp[1]);
            }
            if (++bp[1] == 8) {
                bp[1] = 0;
                bp[0]++;
            }
        }
    }

    static int lzCopy(byte[] out, int pos, int len, int dist) {
        for (int i = 0; i < len; i++) {
            out[pos] = out[pos - dist];
            pos++;
        }
        return pos;
    }

    public static void main(String[] args) {
        // 1. Канонический Хаффман для ABRACADABRA:
        // A=0 (1 бит), B=100, C=101, D=110, R=111 (3 бита)
        String src = "ABRACADABRA";
        int[] cnt = new int[16];
        cnt[1] = 1;
        cnt[3] = 4;
        int[] sym = {'A', 'B', 'C', 'D', 'R'};

        byte[] bits = new byte[8];
        int[] bp = new int[2];
        for (int i = 0; i < src.length(); i++) {
            char ch = src.charAt(i);
            if (ch == 'A') {
                putBits(bits, bp, 0, 1);
            } else if (ch == 'B') {
                putBits(bits, bp, 4, 3);
            } else if (ch == 'C') {
                putBits(bits, bp, 5, 3);
            } else if (ch == 'D') {
                putBits(bits, bp, 6, 3);
            } else if (ch == 'R') {
                putBits(bits, bp, 7, 3);
            }
        }
        int totalBits = bp[0] * 8 + bp[1];

        int[] st = new int[2];
        StringBuffer dec = new StringBuffer();
        for (int i = 0; i < src.length(); i++) {
            dec.append((char) huffDec(bits, st, cnt, sym));
        }
        System.out.println("Хаффман: " + src + " -> " + totalBits + " бит (ASCII: " + (src.length() * 8) + ")");
        System.out.println("Декодировано: " + dec.toString() + " (" + (src.equals(dec.toString()) ? "OK" : "ERR") + ")");

        // 2. Задача 2: перекрытие LZ77: XY + <len=6, dist=2> + Z
        byte[] out = new byte[16];
        out[0] = 'X';
        out[1] = 'Y';
        int pos = lzCopy(out, 2, 6, 2);
        out[pos++] = 'Z';
        System.out.println("LZ77 XY+<6,2>+Z -> " + new String(out, 0, pos) + " (" + pos + " Б)");
    }
}
