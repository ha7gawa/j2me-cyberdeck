package sprav;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.Random;

/** Drbg против эталона на Python; атака на java.util.Random на 100 случайных генераторах. */
public class RngTest {
    public static void main(String[] args) throws Exception {
        BufferedReader r = new BufferedReader(new FileReader(args[0]));
        int n = 0, bad = 0;
        String line;
        while ((line = r.readLine()) != null) {
            String[] f = line.split(" ");
            Drbg d = new Drbg(PolyTest.unhex(f[0]));
            for (int i = 1; i < f.length; i++) {
                String[] op = f[i].split(":");
                if (op[0].equals("r")) {
                    d.reseed(PolyTest.unhex(op[1]));
                } else {
                    int len = Integer.parseInt(op[1]);
                    if (!Tools.hex(d.generate(len), 0, len).equals(op[2])) {
                        bad++;
                    }
                }
            }
            n++;
        }
        r.close();
        System.out.println("drbg: " + n + " sequences, mismatches " + bad);
        int cracked = 0;
        int predicted = 0;
        long tMax = 0;
        for (int t = 0; t < 100; t++) {
            Random rnd = new Random();                  // неизвестное нам зерно
            int a = rnd.nextInt();
            int b = rnd.nextInt();
            long t0 = System.currentTimeMillis();
            long s = RandomBreak.recover(a, b);
            tMax = Math.max(tMax, System.currentTimeMillis() - t0);
            if (s >= 0) {
                cracked++;
                long[] st = {s};
                boolean all = true;
                for (int k = 0; k < 10; k++) {
                    all &= RandomBreak.next(st) == rnd.nextInt();
                }
                if (all) {
                    predicted++;
                }
            }
        }
        System.out.println("java.util.Random: state recovered " + cracked + "/100, next 10 predicted " + predicted
                + "/100, slowest " + tMax + " ms");
        System.out.println(bad == 0 && predicted == 100 ? "ALL RNG OK" : "SOME FAILED");
    }
}
