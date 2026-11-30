import sprav.ChaCha20;

public class ChaChaTest {
    static String hex(byte[] b, int n) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < n; i++) {
            String h = Integer.toHexString(b[i] & 0xff);
            if (h.length() < 2) sb.append('0');
            sb.append(h);
        }
        return sb.toString();
    }

    public static void main(String[] a) {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) i;
        byte[] nonce = {0, 0, 0, 9, 0, 0, 0, 0x4a, 0, 0, 0, 0};
        byte[] out = new byte[64];
        ChaCha20.block(key, 1, nonce, out);
        System.out.println("block " + hex(out, 64));
        // keystream of 1000 bytes (zeros xor) starting at counter 1
        byte[] data = new byte[1000];
        ChaCha20.xor(key, 1, nonce, data, 0, data.length);
        System.out.println("stream " + hex(data, data.length));
    }
}
