package sprav;

import java.awt.image.BufferedImage;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** Кэш страницы читалки: после любого листания картинка совпадает с нарисованной целиком. */
public class ReadCacheTest {
    static int fails;

    static int[] pixels(Image im) {
        int[] p = new int[128 * 160];
        im.getRGB(p, 0, 128, 0, 0, 128, 160);
        return p;
    }

    public static void main(String[] a) throws Exception {
        byte[] d = Inflate.zlib(SelfTest.unhex(SpeedTests.PAGE_Z));
        final String text = new String(d, "UTF-8") + "\n\n!img x картинка\n\nконец";
        ReadView v = new ReadView(new ReaderHost() {
            public String chapterText(int ch) { return text; }
            public void readerMenu() { }
            public void closeReader() { }
            public void showOutline() { }
            public Image image(String ref) { return null; }
        });
        Image a1 = Image.createImage(128, 160);
        Image a2 = Image.createImage(128, 160);
        int[] steps = {1, 1, 1, -1, 3, -2, 5, -5, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            -1, -1, -1, 8, -3, 40, 1, 1, 1, -1, -1, 200, -1, -1, 1, -300, 2, 2};
        for (int orient = 0; orient <= 1; orient++) {
            Store.orient = orient;
            Store.zoom = 100;
            v.open(0, 0);
            v.paint(a1.getGraphics());
            int bad = 0;
            for (int i = 0; i < steps.length; i++) {
                v.scrollLines(steps[i]);
                v.paint(a1.getGraphics());      // из кэша (сдвиг + полоса, если можно)
                v.invalidate();
                v.paint(a2.getGraphics());      // целиком
                int[] p1 = pixels(a1);
                int[] p2 = pixels(a2);
                int diff = 0;
                for (int k = 0; k < p1.length; k++) {
                    if (p1[k] != p2[k]) {
                        diff++;
                    }
                }
                if (diff > 0) {
                    bad++;
                    System.out.println("  поворот " + orient + " шаг " + i + " (" + steps[i] + "): отличается " + diff + " пикс.");
                }
            }
            System.out.println((bad == 0 ? "OK   " : "FAIL ") + "поворот " + orient + ": " + steps.length
                    + " шагов, целиком " + v.fullRenders + ", полосой " + v.stripRenders);
            if (bad > 0) {
                fails++;
            }
        }
        System.out.println(fails == 0 ? "ALL OK" : "FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
