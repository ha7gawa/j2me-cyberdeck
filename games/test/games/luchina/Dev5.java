package games.luchina;

import java.util.Random;

/** Разработка: где камера оказывается не свободной. */
public class Dev5 {
    public static void main(String[] a) {
        Random rnd = new Random(11);
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        for (int i = 0; i < 6000; i++) {
            int x = rnd.nextInt(World.MW * 256), z = rnd.nextInt(World.MH * 256);
            int f = s.w.floorAt(x, z);
            if (f > 3 * 256 || f < -7 * 256) {
                continue;
            }
            s.pl.x = x;
            s.pl.z = z;
            s.pl.y = f;
            if (!WorldTest.legal(s)) {
                continue;
            }
            s.camYaw = rnd.nextInt(65536);
            s.snapCamera();
            if (!s.camFree(s.camX, s.camZ, s.camY)) {
                System.out.println("pl " + x / 256.0 + "," + z / 256.0 + " y " + f / 256.0 + " yaw " + s.camYaw + " cam "
                    + s.camX / 256.0 + "," + s.camZ / 256.0 + " y " + s.camY / 256.0 + " d " + s.camDist);
                for (int cz = (z >> 8) - 2; cz <= (z >> 8) + 2; cz++) {
                    StringBuffer sb = new StringBuffer();
                    for (int cx = (x >> 8) - 2; cx <= (x >> 8) + 2; cx++) {
                        sb.append(s.w.hc(cx, cz)).append(' ');
                    }
                    System.out.println("  " + sb);
                }
            }
        }
    }
}
