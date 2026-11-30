package sprav;

import javax.microedition.lcdui.Image;

/**
 * 1) Быстрая раскладка (суммы ширин букв) даёт те же строки, что старая (stringWidth и склейки).
 * 2) Плавная прокрутка по пикселям: кэш страницы совпадает с отрисовкой целиком.
 */
public class ReadSmoothTest {
    static int fails;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "OK   " : "FAIL ") + what);
        if (!ok) {
            fails++;
        }
    }

    static ReadView view(final String text) {
        return new ReadView(new ReaderHost() {
            public String chapterText(int ch) { return text; }
            public void readerMenu() { }
            public void closeReader() { }
            public void showOutline() { }
            public Image image(String ref) { return null; }
        });
    }

    static int[] pixels(Image im) {
        int[] p = new int[128 * 160];
        im.getRGB(p, 0, 128, 0, 0, 128, 160);
        return p;
    }

    public static void main(String[] a) throws Exception {
        byte[] d = Inflate.zlib(SelfTest.unhex(SpeedTests.PAGE_Z));
        String text = new String(d, "UTF-8")
                + "\n\n# Заголовок с очень-очень-длинным-словом-которое-не-влезает-в-строку-никак\n\n"
                + "Слова  с   двойными    пробелами  и  ещё один   абзац.\n\n"
                + "   Абзац с пробелами в начале и Сверхдлиннословокотороеточнонепоместитсявширинуэкрана123 хвост.\n\n"
                + "- пункт списка с переносом через несколько строк текста, чтобы проверить отступ\n\n"
                + "> заметка тоже переносится на несколько строк, ширина у неё меньше\n";
        Image img = Image.createImage(128, 160);
        Store.orient = 0;
        Store.zoom = 100;
        for (int fs = 0; fs < 3; fs++) {
            Store.fontSize = fs;
            ReadView.slowWrap = true;
            ReadView s = view(text);
            s.open(0, 0);
            s.paint(img.getGraphics());
            String slow = s.dumpLines();
            ReadView.slowWrap = false;
            ReadView f = view(text);
            f.open(0, 0);
            f.paint(img.getGraphics());
            String fast = f.dumpLines();
            int n = 0;
            for (int i = 0; i < slow.length(); i++) {
                if (slow.charAt(i) == '\n') {
                    n++;
                }
            }
            check("шрифт " + fs + ": быстрая раскладка = старая (" + n + " строк, суммы ширин "
                    + (f.fastWidthsOk() ? "сходятся" : "НЕ сходятся - был старый способ") + ")", slow.equals(fast));
            if (!slow.equals(fast)) {
                String[] x = SshMain0.split(slow);
                String[] y = SshMain0.split(fast);
                for (int i = 0; i < Math.min(x.length, y.length); i++) {
                    if (!x[i].equals(y[i])) {
                        System.out.println("  было:  " + x[i] + "\n  стало: " + y[i]);
                        break;
                    }
                }
            }
        }
        Store.fontSize = 1;
        // плавная прокрутка
        ReadView v = view(text + "\n\n!img x картинка\n\nконец");
        Image a1 = Image.createImage(128, 160);
        Image a2 = Image.createImage(128, 160);
        int[] steps = {3, 3, 6, 1, 2, 5, 12, 24, 24, -3, -6, -7, -12, 24, 24, 24, 24, 24, 24, 24, 24, 24, 24, 24,
            24, 24, 24, 24, 24, 24, 24, 24, -24, -24, -1, -2, 1, 2, 300, -300, 7, 7, 7, 7};
        for (int orient = 0; orient <= 1; orient++) {
            Store.orient = orient;
            v.open(0, 0);
            v.paint(a1.getGraphics());
            int bad = 0;
            for (int i = 0; i < steps.length; i++) {
                v.scrollPx(steps[i]);
                v.paint(a1.getGraphics());
                v.invalidate();
                v.paint(a2.getGraphics());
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
                    System.out.println("  поворот " + orient + " шаг " + i + " (" + steps[i] + " пикс.): отличается " + diff);
                }
            }
            check("поворот " + orient + ": плавная прокрутка, " + steps.length + " шагов, кэш = целиком (полосой "
                    + v.stripRenders + ")", bad == 0);
        }
        // дальше конца и выше начала не уезжает
        Store.orient = 0;
        v.open(0, 0);
        v.paint(a1.getGraphics());
        boolean up = v.scrollPx(-5);
        check("выше начала не уезжает", !up);
        for (int i = 0; i < 2000 && v.scrollPx(24); i++) {
            v.paint(a1.getGraphics());
        }
        check("в конце главы останавливается", !v.scrollPx(24));
        System.out.println(fails == 0 ? "ALL OK" : "FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }

    /** Разбить по переводам строки. */
    static final class SshMain0 {
        static String[] split(String s) {
            java.util.Vector v = new java.util.Vector();
            int p = 0;
            while (p < s.length()) {
                int e = s.indexOf('\n', p);
                if (e < 0) {
                    e = s.length();
                }
                v.addElement(s.substring(p, e));
                p = e + 1;
            }
            String[] r = new String[v.size()];
            v.copyInto(r);
            return r;
        }
    }
}
