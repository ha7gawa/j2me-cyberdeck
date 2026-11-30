package sprav;

import javax.microedition.lcdui.Image;

/** Поиск: нижний регистр для кириллицы и переход читалки к найденному месту. */
public class FindTest {
    public static void main(String[] a) throws Exception {
        int fails = 0;
        String l = ReadView.lower("ПРИВЕТ Ёж ABC мир");
        System.out.println((l.equals("привет ёж abc мир") ? "OK   " : "FAIL ") + "нижний регистр: " + l);
        if (!l.equals("привет ёж abc мир")) {
            fails++;
        }
        byte[] d = Inflate.zlib(SelfTest.unhex(SpeedTests.PAGE_Z));
        final String text = new String(d, "UTF-8");
        ReadView v = new ReadView(new ReaderHost() {
            public String chapterText(int ch) { return text; }
            public void readerMenu() { }
            public void closeReader() { }
            public void showOutline() { }
            public Image image(String ref) { return null; }
        });
        Image img = Image.createImage(128, 160);
        String[] qs = {"шлюз", "noise", "ключ телефона", "Raspberry"};
        for (int k = 0; k < qs.length; k++) {
            String q = ReadView.lower(qs[k]);
            for (int nth = 0; nth < 3; nth++) {
                v.open(0, 0);
                v.paint(img.getGraphics());
                v.findText(q, nth);
                v.paint(img.getGraphics());
                String w = q.indexOf(' ') > 0 ? q.substring(0, q.indexOf(' ')) : q;
                boolean ok = v.findLine >= 0 && v.lineTextForTest(v.findLine).indexOf(w) >= 0 && v.isLineVisible(v.findLine);
                System.out.println((ok ? "OK   " : "FAIL ") + "«" + qs[k] + "» №" + nth + ": строка " + v.findLine);
                if (!ok) {
                    fails++;
                }
            }
        }
        System.out.println(fails == 0 ? "ALL OK" : "FAILS " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
