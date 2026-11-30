package sprav;

/**
 * ChaCha20 по RFC 8439 (32-битный счётчик, 96-битный nonce).
 * Этот же код приведён в главе «ChaCha20 и Poly1305».
 * Только int, сложение, XOR и циклические сдвиги: работает
 * на CLDC 1.1 без таблиц и без ветвлений по секретам.
 */
public final class OldChaCha20 {

    private OldChaCha20() {
    }

    // Циклический сдвиг влево. В Java обязательно >>>,
    // иначе знаковый сдвиг размножит старший бит.
    static int rotl(int v, int n) {
        return (v << n) | (v >>> (32 - n));
    }

    // Четвертьраунд: a += b; d ^= a; d <<<= 16 и т.д.
    static void qr(int[] x, int a, int b, int c, int d) {
        x[a] += x[b]; x[d] = rotl(x[d] ^ x[a], 16);
        x[c] += x[d]; x[b] = rotl(x[b] ^ x[c], 12);
        x[a] += x[b]; x[d] = rotl(x[d] ^ x[a], 8);
        x[c] += x[d]; x[b] = rotl(x[b] ^ x[c], 7);
    }

    // 4 байта little-endian -> int. & 0xff убирает знак байта.
    static int le32(byte[] b, int o) {
        return (b[o] & 0xff)
             | ((b[o + 1] & 0xff) << 8)
             | ((b[o + 2] & 0xff) << 16)
             | ((b[o + 3] & 0xff) << 24);
    }

    static void st32(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >>> 8);
        b[o + 2] = (byte) (v >>> 16);
        b[o + 3] = (byte) (v >>> 24);
    }

    /** Один блок ключевого потока: 64 байта в out. */
    public static void block(byte[] key, int counter,
                             byte[] nonce, byte[] out) {
        int[] s = new int[16];
        s[0] = 0x61707865; // "expa"
        s[1] = 0x3320646e; // "nd 3"
        s[2] = 0x79622d32; // "2-by"
        s[3] = 0x6b206574; // "te k"
        for (int i = 0; i < 8; i++) {
            s[4 + i] = le32(key, 4 * i);
        }
        s[12] = counter;
        s[13] = le32(nonce, 0);
        s[14] = le32(nonce, 4);
        s[15] = le32(nonce, 8);

        int[] x = new int[16];
        System.arraycopy(s, 0, x, 0, 16);
        for (int i = 0; i < 10; i++) { // 10 двойных = 20 раундов
            qr(x, 0, 4, 8, 12);  // столбцы
            qr(x, 1, 5, 9, 13);
            qr(x, 2, 6, 10, 14);
            qr(x, 3, 7, 11, 15);
            qr(x, 0, 5, 10, 15); // диагонали
            qr(x, 1, 6, 11, 12);
            qr(x, 2, 7, 8, 13);
            qr(x, 3, 4, 9, 14);
        }
        for (int i = 0; i < 16; i++) {
            // Прибавить исходное состояние: без этого
            // функция обратима и поток выдаёт ключ.
            st32(out, 4 * i, x[i] + s[i]);
        }
    }

    /** Шифрует/расшифровывает data[off..off+len) на месте. */
    public static void xor(byte[] key, int counter, byte[] nonce,
                           byte[] data, int off, int len) {
        byte[] ks = new byte[64];
        while (len > 0) {
            block(key, counter, nonce, ks);
            counter++;
            int n = len < 64 ? len : 64;
            for (int i = 0; i < n; i++) {
                data[off + i] ^= ks[i];
            }
            off += n;
            len -= n;
        }
    }
}
