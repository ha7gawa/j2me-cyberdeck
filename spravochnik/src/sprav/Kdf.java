package sprav;

/**
 * Выработка ключей на HMAC-SHA256. Код из главы «Пароли и ключи: PBKDF2 и HKDF».
 * PBKDF2 - RFC 8018, HKDF - RFC 5869.
 */
public final class Kdf {

    private Kdf() {
    }

    /**
     * PBKDF2-HMAC-SHA256: ключ длины dkLen из пароля и соли.
     * Блок i: U1 = HMAC(P, S || i), Uj = HMAC(P, Uj-1), T_i = U1 ^ U2 ^ ... ^ Uc.
     */
    public static byte[] pbkdf2(byte[] password, byte[] salt, int iterations, int dkLen) {
        byte[] out = new byte[dkLen];
        byte[] si = new byte[salt.length + 4];
        System.arraycopy(salt, 0, si, 0, salt.length);
        int blocks = (dkLen + 31) / 32;
        for (int b = 1; b <= blocks; b++) {
            si[salt.length] = (byte) (b >>> 24);      // номер блока big-endian
            si[salt.length + 1] = (byte) (b >>> 16);
            si[salt.length + 2] = (byte) (b >>> 8);
            si[salt.length + 3] = (byte) b;
            byte[] u = Sha256.hmac(password, si, 0, si.length);
            byte[] t = new byte[32];
            System.arraycopy(u, 0, t, 0, 32);
            for (int j = 1; j < iterations; j++) {
                u = Sha256.hmac(password, u, 0, 32);
                for (int k = 0; k < 32; k++) {
                    t[k] ^= u[k];
                }
            }
            int off = (b - 1) * 32;
            System.arraycopy(t, 0, out, off, Math.min(32, dkLen - off));
        }
        return out;
    }

    /** HKDF-Extract: PRK = HMAC(salt, IKM). Пустая соль = 32 нулевых байта. */
    public static byte[] extract(byte[] salt, byte[] ikm) {
        if (salt == null || salt.length == 0) {
            salt = new byte[32];
        }
        return Sha256.hmac(salt, ikm, 0, ikm.length);
    }

    /** HKDF-Expand: T(i) = HMAC(PRK, T(i-1) || info || i), длина до 255 * 32. */
    public static byte[] expand(byte[] prk, byte[] info, int len) {
        if (len > 255 * 32) {
            throw new IllegalArgumentException("HKDF: слишком длинный ключ");
        }
        byte[] out = new byte[len];
        byte[] t = new byte[0];
        int off = 0;
        for (int i = 1; off < len; i++) {
            byte[] in = new byte[t.length + info.length + 1];
            System.arraycopy(t, 0, in, 0, t.length);
            System.arraycopy(info, 0, in, t.length, info.length);
            in[in.length - 1] = (byte) i;
            t = Sha256.hmac(prk, in, 0, in.length);
            int n = Math.min(32, len - off);
            System.arraycopy(t, 0, out, off, n);
            off += n;
        }
        return out;
    }

    public static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int len) {
        return expand(extract(salt, ikm), info, len);
    }
}
