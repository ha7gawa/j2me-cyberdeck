package sprav;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import javax.microedition.lcdui.Image;

/**
 * Проверка всех блоков !diag во всех главах встроенного Справочника:
 * 1) каждый блок !diag имеет парный !end и рендерится без null и исключений
 *    в обоих ширинах (122 и 154) и обеих темах (светлая и тёмная);
 * 2) сохраняет контактный лист (PNG) 5 типов диаграмм для визуальной проверки.
 */
public class DiagramTest {
    public static void main(String[] a) throws Exception {
        String outDir = a.length > 0 ? a[0] : "build/diag_preview";
        new File(outDir).mkdirs();
        Book b = Book.load();
        int totalDiag = 0, totalChaptersWithDiag = 0, totalSummaries = 0;
        int saved = 0;
        for (int ch = 0; ch < b.chapters(); ch++) {
            String txt = b.chapterText(ch);
            if (txt.indexOf("## Конспект главы") >= 0) {
                totalSummaries++;
            }
            int p = 0;
            int inCh = 0;
            while ((p = txt.indexOf("!diag ", p)) >= 0) {
                int end = txt.indexOf("!end", p);
                if (end < 0) {
                    throw new RuntimeException("Unclosed !diag in " + b.file(ch));
                }
                String spec = txt.substring(p + 6, end).trim();
                for (int wi = 0; wi < 2; wi++) {
                    int w = wi == 0 ? 122 : 154;
                    for (int di = 0; di < 2; di++) {
                        boolean dark = di == 1;
                        Image im = Diagram.render(spec, w, dark);
                        if (im == null || im.getWidth() != w || im.getHeight() < 20) {
                            throw new RuntimeException("Bad render in " + b.file(ch) + ": " + spec);
                        }
                        String fn = b.file(ch);
                        if ((fn.equals("c11_gpio") || fn.equals("62_memory_bugs") || fn.equals("m02_calculus")
                                || fn.equals("ai01_nn_basics") || fn.equals("ai02_transformers")) && wi == 0) {
                            int[] rgb = new int[im.getWidth() * im.getHeight()];
                            im.getRGB(rgb, 0, im.getWidth(), 0, 0, im.getWidth(), im.getHeight());
                            BufferedImage bi = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_RGB);
                            bi.setRGB(0, 0, im.getWidth(), im.getHeight(), rgb, 0, im.getWidth());
                            ImageIO.write(bi, "png", new File(outDir, b.file(ch) + "_" + inCh + (dark ? "_dark" : "_light") + ".png"));
                        }
                    }
                }
                if (saved < 10) {
                    saved++;
                }
                inCh++;
                totalDiag++;
                p = end + 4;
            }
            if (inCh > 0) {
                totalChaptersWithDiag++;
            }
        }
        System.out.println("DiagramTest OK: diagrams=" + totalDiag
                + " in " + totalChaptersWithDiag + " chapters, summaries=" + totalSummaries
                + ", previews saved to " + outDir);
    }
}
