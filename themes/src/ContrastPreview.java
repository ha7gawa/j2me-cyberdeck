import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Сравнение меню: текущий стиль и контрастный, экран 65K, увеличение x3. */
public class ContrastPreview {

    public static void main(String[] args) throws Exception {
        int k = 3;
        int w = 128 * k;
        int h = 160 * k;
        BufferedImage before = AuroraV2.scale(Preview565.menu(), k);
        NthBuild.contrast();
        BufferedImage after = AuroraV2.scale(Preview565.menu(), k);
        BufferedImage sheet = new BufferedImage(w * 2 + 30, h + 50, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x2b2b2b));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, 18));
        g.drawString("Сейчас (на телефоне)", 10, 30);
        g.drawString("Контрастный вариант", w + 20, 30);
        g.drawImage(before, 10, 40, null);
        g.drawImage(after, w + 20, 40, null);
        g.dispose();
        ImageIO.write(sheet, "png", new File(args[0]));
        System.out.println("written " + args[0]);
    }
}
