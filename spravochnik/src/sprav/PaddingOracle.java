package sprav;

/**
 * Атака оракула дополнения (Vaudenay, 2002) на AES-CBC с дополнением PKCS#7.
 * Сервер знает ключ и отвечает только «дополнение верное / неверное».
 * Атакующий без ключа расшифровывает всё сообщение. Код из главы «Режимы AES и оракул дополнения».
 */
final class PaddingOracle {

    private final byte[] w;            // ключ сервера, атакующему не виден
    int queries;
    /** Исправленный сервер: сначала проверяет HMAC (encrypt-then-MAC), потом всё остальное. */
    boolean etm;
    private byte[] macKey;
    private byte[] tag;                // тег настоящего сообщения: подделать его атакующий не может

    PaddingOracle(byte[] key) {
        w = AES.expand(key);
    }

    /** PKCS#7: добавить v байтов со значением v, v = 1..16. */
    static byte[] pad(byte[] m) {
        int v = 16 - m.length % 16;
        byte[] r = new byte[m.length + v];
        System.arraycopy(m, 0, r, 0, m.length);
        for (int i = m.length; i < r.length; i++) {
            r[i] = (byte) v;
        }
        return r;
    }

    byte[] encrypt(byte[] iv, byte[] m) {
        byte[] ct = ModesCanvas.cbc(w, iv, pad(m));
        if (etm) {
            tag = mac(iv, ct);
        }
        return ct;
    }

    void enableEtm(byte[] key) {
        etm = true;
        macKey = key;
    }

    private byte[] mac(byte[] iv, byte[] ct) {
        byte[] d = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, d, 0, iv.length);
        System.arraycopy(ct, 0, d, iv.length, ct.length);
        return Sha256.hmac(macKey, d, 0, d.length);
    }

    /**
     * Сервер: расшифровать CBC и проверить дополнение. Ответ «верно / неверно» -
     * и есть утечка. ct - целое число блоков.
     */
    boolean oracle(byte[] iv, byte[] ct) {
        queries++;
        if (etm && !Poly1305.equal(mac(iv, ct), 0, tag, 0, 32)) {
            return false;               // чужой шифртекст отвергнут до расшифровки
        }
        byte[] prev = iv;
        byte[] blk = new byte[16];
        byte[] p = new byte[16];
        byte[] cur = null;
        for (int off = 0; off < ct.length; off += 16) {
            cur = new byte[16];
            System.arraycopy(ct, off, cur, 0, 16);
            AES.decrypt(w, cur, blk);
            for (int i = 0; i < 16; i++) {
                p[i] = (byte) (blk[i] ^ prev[i]);
            }
            prev = cur;
        }
        int v = p[15] & 0xFF;
        if (v < 1 || v > 16) {
            return false;
        }
        for (int i = 16 - v; i < 16; i++) {
            if ((p[i] & 0xFF) != v) {
                return false;
            }
        }
        return true;
    }

    /**
     * Атака на один блок: подбираем подставной предыдущий блок x так, чтобы
     * дополнение сошлось. Тогда D(c)[i] = x[i] ^ v. Возвращает D(c) - промежуточное значение.
     */
    byte[] attackBlock(byte[] c) {
        byte[] inter = new byte[16];
        byte[] x = new byte[16];
        for (int pos = 15; pos >= 0; pos--) {
            int v = 16 - pos;
            for (int k = pos + 1; k < 16; k++) {
                x[k] = (byte) (inter[k] ^ v);       // хвост уже даёт v v v ...
            }
            boolean found = false;
            for (int g = 0; g < 256 && !found; g++) {
                x[pos] = (byte) g;
                if (oracle(x, c)) {
                    if (pos == 15) {
                        // могло случайно сойтись «02 02»: портим соседний байт и проверяем снова
                        x[14] ^= 1;
                        boolean still = oracle(x, c);
                        x[14] ^= 1;
                        if (!still) {
                            continue;
                        }
                    }
                    inter[pos] = (byte) (g ^ v);
                    found = true;
                }
            }
            if (!found) {
                return null;
            }
        }
        return inter;
    }

    /** Расшифровать всё сообщение, спрашивая только оракула. null - не вышло. */
    byte[] attack(byte[] iv, byte[] ct) {
        byte[] out = new byte[ct.length];
        byte[] prev = iv;
        for (int off = 0; off < ct.length; off += 16) {
            byte[] c = new byte[16];
            System.arraycopy(ct, off, c, 0, 16);
            byte[] inter = attackBlock(c);
            if (inter == null) {
                return null;
            }
            for (int i = 0; i < 16; i++) {
                out[off + i] = (byte) (inter[i] ^ prev[i]);   // P = D(C) ^ предыдущий блок
            }
            prev = c;
        }
        int v = out[out.length - 1] & 0xFF;          // снять дополнение
        if (v < 1 || v > 16) {
            return out;
        }
        byte[] m = new byte[out.length - v];
        System.arraycopy(out, 0, m, 0, m.length);
        return m;
    }
}
