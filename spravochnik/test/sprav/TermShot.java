package sprav;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;

/**
 * Снимки экрана терминала на ПК (подмена lcdui): сырой вывод настоящих программ с Pi -> Term -> TermCanvas.
 * Аргументы: папка с *.raw, папка для png. Плюс самопроверки NokiaSSH без экрана.
 */
public class TermShot {
    public static void main(String[] a) throws Exception {
        SelfTest st = new SelfTest("PC", "test", null, null);
        SshSelfTests.add(st);
        String r = st.runHeadless();
        System.out.println(r);
        // {файл, шрифт, поворот, тёмная, масштаб (индекс), рука: сдвиг вида x, y; -1 - без руки}
        Object[][] shots = {
            {"ls", 1, 0, true, 1, -1, -1}, {"ls", 1, 0, false, 1, -1, -1}, {"nano", 1, 0, true, 1, -1, -1},
            {"htop", 0, 1, true, 1, -1, -1}, {"top", 0, 1, true, 1, -1, -1}, {"ls", 2, 0, true, 1, -1, -1},
            {"htop", 0, 1, true, 2, 10, 4}, {"htop", 0, 1, true, 0, 0, 0}, {"ls", 1, 0, true, 2, 0, 3},
        };
        for (int i = 0; i < shots.length; i++) {
            String name = (String) shots[i][0];
            byte[] raw = Files.readAllBytes(new File(a[0], name + ".raw").toPath());
            // полноэкранные программы: показать до выхода из второго экрана
            String s = new String(raw, "ISO-8859-1");
            int cut = s.indexOf("\033[?1049l");
            int len = cut > 0 ? cut : raw.length;
            final TermCanvas[] cv = new TermCanvas[1];
            final Term[] tm = new Term[1];
            TermCanvas c = new TermCanvas(new TermCanvas.Host() {
                public void termKey(int k, int ga, boolean rep) {
                }

                public void termKeyUp(int k) {
                }

                public void termSized(int cols, int rows) {
                    if (tm[0] != null) {
                        tm[0].resize(cols, rows);
                    }
                }
            }, (Integer) shots[i][1], (Integer) shots[i][2], (Boolean) shots[i][3]);
            int z = (Integer) shots[i][4];
            int hx = (Integer) shots[i][5];
            // htop снят при 40x21: терминал того же размера, что был у программы
            tm[0] = name.equals("htop") || name.equals("top") ? new Term(40, 21, null) : new Term(c.cols(), c.rows(), null);
            c.setTerm(tm[0]);
            tm[0].write(raw, 0, len);
            c.setZoom(z);
            if (hx >= 0) {
                c.startHand(0);
                c.vx = hx;
                c.vy = (Integer) shots[i][6];
            }
            BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
            c.paintTo(new javax.microedition.lcdui.Graphics(im));
            int k = 3;
            BufferedImage big = new BufferedImage(128 * k, 160 * k, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 160 * k; y++) {
                for (int x = 0; x < 128 * k; x++) {
                    int p = im.getRGB(x / k, y / k);
                    // как на экране 65K цветов: 5-6-5 бит
                    p = p & 0xf8fcf8;
                    big.setRGB(x, y, p);
                }
            }
            String out = name + "_" + TermCanvas.FONTS[(Integer) shots[i][1]].substring(2, 5) + "_o" + shots[i][2]
                    + ((Boolean) shots[i][3] ? "" : "_light") + "_z" + TermCanvas.ZOOMS[z] + (hx >= 0 ? "_hand" : "")
                    + ".png";
            javax.imageio.ImageIO.write(big, "png", new File(a[1], out));
            if ((Integer) shots[i][2] == 1) {
                // как увидит человек, повернув телефон: обратно на 90 градусов
                BufferedImage v = new BufferedImage(160 * k, 128 * k, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < 128 * k; y++) {
                    for (int x = 0; x < 160 * k; x++) {
                        v.setRGB(x, y, big.getRGB(128 * k - 1 - y, x));
                    }
                }
                javax.imageio.ImageIO.write(v, "png", new File(a[1], out.replace(".png", "_view.png")));
            }
            System.out.println(out + ": " + c.cols() + "x" + c.rows() + ", первая строка «" + tm[0].line(0) + "»");
        }
        if (!r.contains("ALL OK")) {
            System.exit(1);
        }
    }
}
