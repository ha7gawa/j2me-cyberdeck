package sprav;

/**
 * Криптографический генератор на ChaCha20 со «стиранием ключа»
 * (fast key erasure, идея Бернштейна; так устроен getrandom в Linux 5.17+).
 * Код из главы «Случайные числа».
 *
 * generate(n): поток ChaCha20 на 32 + n байт; первые 32 байта сразу
 * заменяют ключ, остальное - выход. Старый ключ после этого не восстановить,
 * поэтому кража памяти не раскрывает прошлые выходы.
 */
public final class Drbg {

    private static final byte[] NONCE = new byte[12];

    private byte[] key = new byte[32];

    /** seed - начальная энтропия (любой длины): ключ = SHA-256(seed). */
    public Drbg(byte[] seed) {
        key = Sha256.hash(seed, 0, seed.length);
    }

    /** Подмешать новую энтропию: ключ = SHA-256(ключ || ввод). */
    public void reseed(byte[] input) {
        Sha256 s = new Sha256();
        s.update(key, 0, 32);
        s.update(input, 0, input.length);
        byte[] k = s.digest();
        wipe(key);
        key = k;
    }

    public byte[] generate(int n) {
        byte[] stream = new byte[32 + n];
        ChaCha20.xor(key, 0, NONCE, stream, 0, stream.length);   // поток = XOR с нулями
        byte[] next = new byte[32];
        System.arraycopy(stream, 0, next, 0, 32);
        wipe(key);
        key = next;
        byte[] out = new byte[n];
        System.arraycopy(stream, 32, out, 0, n);
        wipe(stream);
        return out;
    }

    static void wipe(byte[] b) {
        for (int i = 0; i < b.length; i++) {
            b[i] = 0;
        }
    }
}
