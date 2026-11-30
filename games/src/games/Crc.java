package games;

/** CRC-32 (как в zip): отпечаток состояния игры для самопроверки. В CLDC нет java.util.zip. */
public final class Crc {
    private static int[] table;

    private Crc() {
    }

    public static String of(byte[] b) {
        int c = bytes(0xFFFFFFFF, b, 0, b.length);
        return text(c, b.length);
    }

    /** Продолжить CRC (начальное значение 0xFFFFFFFF) байтами b[off..off+len). */
    public static int bytes(int c, byte[] b, int off, int len) {
        int[] t = table();
        for (int i = off; i < off + len; i++) {
            c = t[(c ^ b[i]) & 0xFF] ^ (c >>> 8);
        }
        return c;
    }

    /** Продолжить CRC числами int (каждое - 4 байта, младший первым): для картинок в массивах. */
    public static int ints(int c, int[] a, int off, int len) {
        int[] t = table();
        for (int i = off; i < off + len; i++) {
            int v = a[i];
            c = t[(c ^ v) & 0xFF] ^ (c >>> 8);
            c = t[(c ^ (v >> 8)) & 0xFF] ^ (c >>> 8);
            c = t[(c ^ (v >> 16)) & 0xFF] ^ (c >>> 8);
            c = t[(c ^ (v >> 24)) & 0xFF] ^ (c >>> 8);
        }
        return c;
    }

    /** Итог в том же виде, что у of(): «crc/длина». */
    public static String text(int c, int n) {
        return Integer.toHexString(~c) + "/" + n;
    }

    private static int[] table() {
        if (table == null) {
            int[] t = new int[256];
            for (int n = 0; n < 256; n++) {
                int c = n;
                for (int k = 0; k < 8; k++) {
                    c = (c & 1) != 0 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1;
                }
                t[n] = c;
            }
            table = t;
        }
        return table;
    }
}
