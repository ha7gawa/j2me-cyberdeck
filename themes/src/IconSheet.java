import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Лист с готовыми значками из папки темы, увеличение x6 на тёмном фоне. */
public class IconSheet {
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        int k = 6;
        BufferedImage sheet = new BufferedImage(10 * (40 * k + 10) + 10, 32 * k + 25 * k + 40,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x0a1428));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        for (int i = 0; i < IconSet.IDS.length; i++) {
            String id = IconSet.IDS[i];
            BufferedImage a = ImageIO.read(new File(dir, "i40_" + id + ".png"));
            BufferedImage b = ImageIO.read(new File(dir, "i22_" + id + ".png"));
            int x = 10 + i * (40 * k + 10);
            g.drawImage(a, x, 10, 40 * k, 32 * k, null);
            g.drawImage(b, x, 20 + 32 * k, 22 * k, 25 * k, null);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(args[1]));
        System.out.println("written " + args[1]);
    }
}
