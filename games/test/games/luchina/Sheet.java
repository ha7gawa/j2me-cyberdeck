package games.luchina;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/** Разработка: лист снимков (x2) из папки: Sheet <папка> <выход> <имя>... */
public class Sheet {
    public static void main(String[] a) throws Exception {
        File dir = new File(a[0]);
        int n = a.length - 2, cols = Math.min(5, n), rows = (n + cols - 1) / cols;
        int sc = 2, w = 128 * sc + 6, h = 160 * sc + 6;
        BufferedImage out = new BufferedImage(cols * w, rows * h, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < n; i++) {
            BufferedImage im = ImageIO.read(new File(dir, a[i + 2] + ".png"));
            int ox = (i % cols) * w, oy = (i / cols) * h;
            for (int y = 0; y < 160 * sc; y++) {
                for (int x = 0; x < 128 * sc; x++) {
                    out.setRGB(ox + x, oy + y, im.getRGB(x / sc, y / sc));
                }
            }
        }
        ImageIO.write(out, "png", new File(a[1]));
    }
}
