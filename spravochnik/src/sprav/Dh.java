package sprav;

/**
 * Диффи-Хеллман в группе 14 из RFC 3526: простое p 2048 бит, генератор 2.
 * Код из главы «RSA и Диффи-Хеллман». Простое число вставлено скриптом
 * tools/gen_dh.py из текста RFC 3526.
 */
public final class Dh {

    private Dh() {
    }

    static final String P_HEX =
        "ffffffffffffffffc90fdaa22168c234c4c6628b80dc1cd129024e088a67cc74"
      + "020bbea63b139b22514a08798e3404ddef9519b3cd3a431b302b0a6df25f1437"
      + "4fe1356d6d51c245e485b576625e7ec6f44c42e9a637ed6b0bff5cb6f406b7ed"
      + "ee386bfb5a899fa5ae9f24117c4b1fe649286651ece45b3dc2007cb8a163bf05"
      + "98da48361c55d39a69163fa8fd24cf5f83655d23dca3ad961c62f356208552bb"
      + "9ed529077096966d670c354e4abc9804f1746c08ca18217c32905e462e36ce3b"
      + "e39e772c180e86039b2783a2ec07a28fb5c55df06f4c52c9de2bcbf695581718"
      + "3995497cea956ae515d2261898fa051015728e5a8aacaa68ffffffffffffffff";

    private static BigNat.Mod mod;

    static synchronized BigNat.Mod mod() {
        if (mod == null) {
            mod = new BigNat.Mod(BigNat.fromBytes(Tools.unhex(P_HEX), 64));
        }
        return mod;
    }

    /** Открытый ключ: 2^x mod p (x - закрытый ключ, байты big-endian). */
    public static byte[] publicKey(byte[] x) {
        int[] g = new int[64];
        g[0] = 2;
        return BigNat.toBytes(mod().pow(g, x), 256);
    }

    /**
     * Общий секрет: y^x mod p. Открытый ключ собеседника y проверяется:
     * 1 < y < p - 1, иначе секрет предсказуем (0, 1 или p - 1).
     */
    public static byte[] shared(byte[] y, byte[] x) {
        int[] yy = BigNat.fromBytes(y, 64);
        int[] pm1 = BigNat.fromBytes(Tools.unhex(P_HEX), 64);
        pm1[0] -= 1;                                 // p нечётное: просто вычесть 1
        boolean small = true;
        for (int i = 1; i < 64; i++) {
            if (yy[i] != 0) {
                small = false;
            }
        }
        if ((small && (yy[0] & 0xFFFFFFFFL) <= 1) || BigNat.cmp(yy, pm1, 64) >= 0) {
            throw new IllegalArgumentException("плохой открытый ключ собеседника");
        }
        return BigNat.toBytes(mod().pow(yy, x), 256);
    }
}
