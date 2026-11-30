package sprav;

/**
 * ChaCha20 по RFC 8439 (32-битный счётчик, 96-битный nonce).
 * Этот же код приведён в главе «ChaCha20 и Poly1305».
 * Только int, сложение, XOR и циклические сдвиги: работает
 * на CLDC 1.1 без таблиц и без ветвлений по секретам.
 */
public final class ChaCha20 {

    private ChaCha20() {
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

    /** Один блок ключевого потока: 64 байта в out. Раунды без вызовов (на телефоне вызов ~0,5 мкс). */
    public static void block(byte[] key, int counter,
                             byte[] nonce, byte[] out) {
        int s0 = 0x61707865;
        int s1 = 0x3320646e;
        int s2 = 0x79622d32;
        int s3 = 0x6b206574;
        int s4 = le32(key, 0);
        int s5 = le32(key, 4);
        int s6 = le32(key, 8);
        int s7 = le32(key, 12);
        int s8 = le32(key, 16);
        int s9 = le32(key, 20);
        int s10 = le32(key, 24);
        int s11 = le32(key, 28);
        int s12 = counter;
        int s13 = le32(nonce, 0);
        int s14 = le32(nonce, 4);
        int s15 = le32(nonce, 8);
        int x0 = s0, x1 = s1, x2 = s2, x3 = s3, x4 = s4, x5 = s5, x6 = s6, x7 = s7;
        int x8 = s8, x9 = s9, x10 = s10, x11 = s11, x12 = s12, x13 = s13, x14 = s14, x15 = s15;
        for (int i = 0; i < 10; i++) { // 10 двойных = 20 раундов
            x0 += x4; x12 ^= x0; x12 = x12 << 16 | x12 >>> 16;
            x8 += x12; x4 ^= x8; x4 = x4 << 12 | x4 >>> 20;
            x0 += x4; x12 ^= x0; x12 = x12 << 8 | x12 >>> 24;
            x8 += x12; x4 ^= x8; x4 = x4 << 7 | x4 >>> 25;
            x1 += x5; x13 ^= x1; x13 = x13 << 16 | x13 >>> 16;
            x9 += x13; x5 ^= x9; x5 = x5 << 12 | x5 >>> 20;
            x1 += x5; x13 ^= x1; x13 = x13 << 8 | x13 >>> 24;
            x9 += x13; x5 ^= x9; x5 = x5 << 7 | x5 >>> 25;
            x2 += x6; x14 ^= x2; x14 = x14 << 16 | x14 >>> 16;
            x10 += x14; x6 ^= x10; x6 = x6 << 12 | x6 >>> 20;
            x2 += x6; x14 ^= x2; x14 = x14 << 8 | x14 >>> 24;
            x10 += x14; x6 ^= x10; x6 = x6 << 7 | x6 >>> 25;
            x3 += x7; x15 ^= x3; x15 = x15 << 16 | x15 >>> 16;
            x11 += x15; x7 ^= x11; x7 = x7 << 12 | x7 >>> 20;
            x3 += x7; x15 ^= x3; x15 = x15 << 8 | x15 >>> 24;
            x11 += x15; x7 ^= x11; x7 = x7 << 7 | x7 >>> 25;
            x0 += x5; x15 ^= x0; x15 = x15 << 16 | x15 >>> 16;
            x10 += x15; x5 ^= x10; x5 = x5 << 12 | x5 >>> 20;
            x0 += x5; x15 ^= x0; x15 = x15 << 8 | x15 >>> 24;
            x10 += x15; x5 ^= x10; x5 = x5 << 7 | x5 >>> 25;
            x1 += x6; x12 ^= x1; x12 = x12 << 16 | x12 >>> 16;
            x11 += x12; x6 ^= x11; x6 = x6 << 12 | x6 >>> 20;
            x1 += x6; x12 ^= x1; x12 = x12 << 8 | x12 >>> 24;
            x11 += x12; x6 ^= x11; x6 = x6 << 7 | x6 >>> 25;
            x2 += x7; x13 ^= x2; x13 = x13 << 16 | x13 >>> 16;
            x8 += x13; x7 ^= x8; x7 = x7 << 12 | x7 >>> 20;
            x2 += x7; x13 ^= x2; x13 = x13 << 8 | x13 >>> 24;
            x8 += x13; x7 ^= x8; x7 = x7 << 7 | x7 >>> 25;
            x3 += x4; x14 ^= x3; x14 = x14 << 16 | x14 >>> 16;
            x9 += x14; x4 ^= x9; x4 = x4 << 12 | x4 >>> 20;
            x3 += x4; x14 ^= x3; x14 = x14 << 8 | x14 >>> 24;
            x9 += x14; x4 ^= x9; x4 = x4 << 7 | x4 >>> 25;
        }
        // прибавить исходное состояние: без этого функция обратима и поток выдаёт ключ
        st32(out, 0, x0 + s0);
        st32(out, 4, x1 + s1);
        st32(out, 8, x2 + s2);
        st32(out, 12, x3 + s3);
        st32(out, 16, x4 + s4);
        st32(out, 20, x5 + s5);
        st32(out, 24, x6 + s6);
        st32(out, 28, x7 + s7);
        st32(out, 32, x8 + s8);
        st32(out, 36, x9 + s9);
        st32(out, 40, x10 + s10);
        st32(out, 44, x11 + s11);
        st32(out, 48, x12 + s12);
        st32(out, 52, x13 + s13);
        st32(out, 56, x14 + s14);
        st32(out, 60, x15 + s15);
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
