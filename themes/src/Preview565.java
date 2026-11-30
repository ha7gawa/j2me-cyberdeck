import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Как тема Aurora Night 2 выглядит на экране 65K: главный экран и меню, x3. */
public class Preview565 {

    static final int W = 128;
    static final int H = 160;

    static BufferedImage menu() {
        ThemeGen.Theme t = ThemeGen.themes()[1];
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.drawImage(AuroraV2.menuBg(), 0, 0, null);
        g.setColor(new Color(0x8fc4ff));
        g.setFont(new Font("Arial", Font.BOLD, 10));
        g.drawString("Галерея", 3, 11);
        g.setColor(new Color(0xe8eef8));
        g.drawString("09:36", W - 30, 11);
        BufferedImage hl = Lcd565.apply(NthBuild.highlight(40, 32, 8), true);
        String[] names = {"Сообщ.", "Контакты", "Журнал", "Настр.", "Галерея", "Органайз.",
            "Прилож.", "Справочн.", "Радио"};
        for (int i = 0; i < 9; i++) {
            int x = 4 + (i % 3) * 41;
            int y = 18 + (i / 3) * 40;
            boolean sel = i == 4;
            if (sel) {
                g.drawImage(hl, x - 1, y, null);
            }
            g.drawImage(Lcd565.apply(IconSet.icon(IconSet.IDS[i], 40, 32), true), x - 1, y, null);
        }
        g.setColor(new Color(0x0a101c));
        g.fillRect(0, H - 15, W, 15);
        g.setColor(new Color(0xc8d6ec));
        g.setFont(new Font("Arial", Font.BOLD, 10));
        g.drawString("Функц.", 3, H - 4);
        g.drawString("Выбрать", 44, H - 4);
        g.drawString("Выйти", W - 31, H - 4);
        g.dispose();
        return Lcd565.apply(img, true);
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args[0]);
        int k = 3;
        BufferedImage a = AuroraV2.scale(AuroraV2.mock(AuroraV2.wallpaper()), k);
        BufferedImage b = AuroraV2.scale(menu(), k);
        BufferedImage sheet = new BufferedImage(W * k * 2 + 30, H * k + 50, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x2b2b2b));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, 18));
        g.drawString("Главный экран, 65K цветов", 10, 30);
        g.drawString("Меню, 65K цветов", W * k + 20, 30);
        g.drawImage(a, 10, 40, null);
        g.drawImage(b, W * k + 20, 40, null);
        g.dispose();
        ImageIO.write(sheet, "png", out);
        System.out.println("written " + out.getAbsolutePath());
    }
}
