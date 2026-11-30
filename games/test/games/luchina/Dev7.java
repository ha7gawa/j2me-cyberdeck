package games.luchina;

import java.util.Random;

/** Разработка: кадр с дырами - A (лучи), C (без отсечения), разница. */
public class Dev7 {
    public static void main(String[] a) {
        Random r = new Random(5);
        Sim base = new Sim();
        SelfCheck.calm(base, -1);
        base.w.gateOpen[0] = base.w.gateOpen[1] = true;
        base.w.applyDynamic();
        int placed = 0;
        int want = a.length > 1 ? Integer.parseInt(a[1]) : 0;
        while (placed <= want) {
            int x = r.nextInt(World.MW * 256), z = r.nextInt(World.MH * 256);
            int f = base.w.floorAt(x, z);
            if (f > 3 * 256 || f < -7 * 256) {
                continue;
            }
            base.pl.x = x;
            base.pl.z = z;
            base.pl.y = f;
            if (!WorldTest.legal(base)) {
                continue;
            }
            base.camYaw = r.nextInt(65536);
            base.pl.hd = (base.camYaw + r.nextInt(16384) - 8192) & 0xFFFF;
            base.snapCamera();
            placed++;
        }
        Rend ra = new Rend(base.w), rc = new Rend(base.w);
        ra.noFx = rc.noFx = true;
        rc.cull = false;
        ra.render(base);
        rc.render(base);
        int[] diff = new int[128 * 160];
        int far = (Rend.KD / Rend.VIEW) << 12;
        int n = 0;
        for (int i = 0; i < diff.length; i++) {
            int d = rc.depth(i), da = ra.depth(i);
            diff[i] = (ra.fb[i] >> 1) & 0x7F7F7F;
            if (d >= far && (da < 0 || d > da + (da >> 6) + 64)) {
                diff[i] = da < 0 ? 0xFF00FF : 0x00FFFF;
                n++;
            }
        }
        System.out.println("pl " + base.pl.x / 256.0 + "," + base.pl.z / 256.0 + " y " + base.pl.y / 256.0 + " cam " + base.camX
            / 256.0 + "," + base.camZ / 256.0 + " y " + base.camY / 256.0 + " yaw " + base.camYaw + " holes " + n
            + " cells " + ra.cells + "/" + rc.cells);
        T.save(T.image(ra.fb), a[0], "d7_a");
        T.save(T.image(rc.fb), a[0], "d7_c");
        T.save(T.image(diff), a[0], "d7_diff");
    }
}
