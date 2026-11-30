package sprav;

/** Шестнадцатеричная запись байтов. Отдельно от Tools, чтобы приложение «Сеть» не тянуло весь справочник. */
final class Hex {

    private static final char[] D = "0123456789abcdef".toCharArray();

    private Hex() {
    }

    static String hex(byte[] b, int off, int n) {
        char[] c = new char[n * 2];
        for (int i = 0; i < n; i++) {
            int v = b[off + i] & 0xFF;
            c[2 * i] = D[v >>> 4];
            c[2 * i + 1] = D[v & 15];
        }
        return new String(c);
    }

    static byte[] unhex(String s) {
        byte[] r = new byte[s.length() / 2];
        for (int i = 0; i < r.length; i++) {
            r[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        }
        return r;
    }
}
