package jmec.ui;

import javax.microedition.lcdui.Image;

/** Кэш области кода: после любых движений курсора картинка совпадает с отрисовкой по-старому. */
public class CodeCacheTest {
    static int fails;

    /** Цвет как на экране телефона: 5-6-5 бит. */
    static int k565(int c) {
        return (c >> 19 & 31) << 11 | (c >> 10 & 63) << 5 | (c >> 3 & 31);
    }

    static int[] px(Image im) {
        int[] p = new int[128 * 160];
        im.getRGB(p, 0, 128, 0, 0, 128, 160);
        return p;
    }

    public static void main(String[] a) throws Exception {
        String text = new String(java.nio.file.Files.readAllBytes(new java.io.File(a[0]).toPath()), "UTF-8");
        CodeView v = new CodeView(null, new CodeView.Host() {
            public void codeBack(CodeView v) { }
            public void codeEdit(CodeView v, int from, int to) { }
            public void codeChanged(CodeView v, String t) { }
            public void codeRun(CodeView v) { }
        }, "Snake.java", text, true);
        Image a1 = Image.createImage(128, 160);
        Image a2 = Image.createImage(128, 160);
        int bh = 0;
        // шаги: коды клавиш Nokia (-1 вверх, -2 вниз, -3 влево, -4 вправо, '1'/'3' методы), 1000+n - goTo(n),
        // 2000+n - markLine(n), -100 - удержание вниз, -101 - удержание вверх
        int[] ops = {-2, -2, -2, -2, -2, -2, -2, -2, -2, -2, -2, -2, -2, -2, -2, -1, -1, -1, -100, -100, -100,
            -101, -101, '3', '3', '1', 1150, -2, 2153, -2, -2, -1, -1, -1, -1, -4, -2, -3, -2, 1000, -1, -2,
            1999, -1, -1, -100, -100, -100, -100, -100, -100, 2010, '3',
            -4, -4, -4, -2, -2, -3, -4, -4, -4, -4, -4, -4, -1, 2012, -2, -3, -3, -3, -3, -3, -3, -3, -3, -3, -3};
        int bad = 0;
        for (int i = 0; i < ops.length; i++) {
            int k = ops[i];
            if (k >= 2000) {
                v.markLine(k - 2000, "нет «;»");
            } else if (k >= 1000) {
                v.goTo(k - 1000);
            } else if (k == -100) {
                v.keyRepeated(-2);
            } else if (k == -101) {
                v.keyRepeated(-1);
            } else {
                v.keyPressed(k);
            }
            v.cacheOff = false;
            v.paint(a1.getGraphics());
            v.cacheOff = true;
            v.paint(a2.getGraphics());
            v.cacheOff = false;
            int[] p1 = px(a1);
            int[] p2 = px(a2);
            bh = 13;
            int diff = 0;
            for (int y = 20; y < 160 - 20; y++) {        // область кода (полосы рисуются по-разному)
                for (int x = 0; x < 128; x++) {
                    if (k565(p1[y * 128 + x]) != k565(p2[y * 128 + x])) {
                        diff++;
                    }
                }
            }
            if (diff > 0) {
                bad++;
                System.out.println("  шаг " + i + " (" + k + "): отличается " + diff + " пикс., курсор " + v.cur);
            }
        }
        System.out.println((bad == 0 ? "OK   " : "FAIL ") + ops.length + " шагов: кэш = по-старому; целиком "
                + v.fullRenders + " раз, строк собрано " + v.rowRenders + ", нарисовано текстом " + v.masksMade);
        System.exit(bad == 0 ? 0 : 1);
    }
}
