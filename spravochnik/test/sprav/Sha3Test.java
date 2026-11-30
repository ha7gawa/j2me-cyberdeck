package sprav;

import java.io.BufferedReader;
import java.io.FileReader;

/** Сверка Sha3 с hashlib: строки «алгоритм|сообщение hex|длина выхода|ожидание hex». */
public class Sha3Test {
    public static void main(String[] a) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(a[0]));
        String line;
        int ok = 0;
        int bad = 0;
        while ((line = r.readLine()) != null) {
            String[] p = line.split("\\|", -1);
            byte[] m = PolyTest.unhex(p[1]);
            int outLen = Integer.parseInt(p[2]);
            Sha3 s;
            if (p[0].equals("sha3_256")) {
                s = Sha3.sha3_256();
            } else if (p[0].equals("sha3_512")) {
                s = Sha3.sha3_512();
            } else if (p[0].equals("shake128")) {
                s = Sha3.shake128();
            } else {
                s = Sha3.shake256();
            }
            // кормим кусками неравной длины, чтобы проверить буферизацию
            int off = 0;
            int step = 1;
            while (off < m.length) {
                int n = Math.min(step, m.length - off);
                s.update(m, off, n);
                off += n;
                step = step * 3 + 1;
            }
            byte[] out = new byte[outLen];
            // выжимаем тоже кусками
            int o = 0;
            int q = 7;
            while (o < outLen) {
                int n = Math.min(q, outLen - o);
                s.squeeze(out, o, n);
                o += n;
                q = q * 2 + 5;
            }
            if (Tools.hex(out, 0, outLen).equals(p[3])) {
                ok++;
            } else {
                bad++;
                System.out.println("FAIL " + p[0] + " len " + m.length);
            }
        }
        r.close();
        byte[] one = Sha3.sha3_256(new byte[0], 0, 0);
        boolean empty = Tools.hex(one, 0, 32)
                .equals("a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a");
        System.out.println((empty ? "OK   " : "FAIL ") + "SHA3-256(\"\") из FIPS 202");
        System.out.println(bad == 0 && empty ? "ALL SHA3 OK (" + ok + " vectors)" : "SOME FAILED: " + bad);
    }
}
