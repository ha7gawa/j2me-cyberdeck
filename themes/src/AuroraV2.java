import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * «Северное сияние», версия 2: чёткая пиксельная графика без полупрозрачности,
 * сияние только в нижней части (верх и середина тёмные под текст телефона),
 * сведение к RGB565 с дизерингом. Лист сравнения aurora_v2.png.
 */
public class AuroraV2 {

    static final int W = 128;
    static final int H = 160;
    /** Темнее фон меню: экран телефона заметно высветляет тёмно-синий. */
    static boolean DARK_MENU = false;

    static int lerp(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** Обои: тёмное небо, звёзды, сияние полосами снизу, силуэт холмов. */
    static BufferedImage wallpaper() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            int c = lerp(0x060b16, 0x132544, Math.pow(y / (double) H, 1.6));
            for (int x = 0; x < W; x++) {
                img.setRGB(x, y, c);
            }
        }
        // сияние: полосы цвета без прозрачности, «лучи» за счёт разной высоты
        int[] band = {0x6ff2c2, 0x34c39c, 0x24808a, 0x1e527a};
        double[] cut = {0.18, 0.45, 0.75, 1.0};
        for (int x = 0; x < W; x++) {
            double bottom = 124 + 5 * Math.sin(x / 13.0) + 2 * Math.sin(x / 5.0);
            double hgt = 26 + 9 * Math.sin(x / 9.0 + 1.3) + 5 * Math.sin(x * 0.83)
                    + 4 * Math.sin(x / 21.0);
            int top = (int) (bottom - hgt);
            for (int y = top; y <= (int) bottom; y++) {
                double rel = (bottom - y) / hgt;
                int k = 0;
                while (k < cut.length - 1 && rel > cut[k]) {
                    k++;
                }
                img.setRGB(x, y, band[k]);
            }
            // второй, синий слой выше и тусклее
            double b2 = bottom - hgt - 3;
            double h2 = 8 + 4 * Math.sin(x / 7.0 + 0.5);
            for (int y = (int) (b2 - h2); y < (int) b2; y++) {
                if (y > 88) {
                    img.setRGB(x, y, 0x1a3a66);
                }
            }
        }
        // звёзды: чёткие пиксели, крупные звёзды крестиком
        Random r = new Random(2026);
        for (int i = 0; i < 46; i++) {
            int x = r.nextInt(W);
            int y = 2 + r.nextInt(96);
            int c = r.nextInt(4) == 0 ? 0xbfe0ff : 0x7f93b8;
            img.setRGB(x, y, c);
        }
        int[][] big = {{18, 22}, {104, 30}, {80, 12}, {34, 88}, {112, 74}};
        for (int[] s : big) {
            img.setRGB(s[0], s[1], 0xffffff);
            img.setRGB(s[0] - 1, s[1], 0x8fb4e8);
            img.setRGB(s[0] + 1, s[1], 0x8fb4e8);
            img.setRGB(s[0], s[1] - 1, 0x8fb4e8);
            img.setRGB(s[0], s[1] + 1, 0x8fb4e8);
        }
        // холмы
        for (int x = 0; x < W; x++) {
            int y0 = (int) (134 + 4 * Math.sin(x / 16.0 + 2) + 2 * Math.sin(x / 6.0));
            for (int y = y0; y < H; y++) {
                img.setRGB(x, y, 0x050913);
            }
        }
        return Lcd565.apply(img, true);
    }

    /** Фон меню: почти ровный тёмно-синий, слабый отсвет сияния у самого низа. */
    static BufferedImage menuBg() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            int c = DARK_MENU ? lerp(0x0a1428, 0x04080f, y / (double) H)
                    : lerp(0x13213b, 0x0b1426, y / (double) H);
            if (y > H - 12) {
                c = lerp(c, 0x1d6f6a, (y - (H - 12)) / 24.0);
            }
            for (int x = 0; x < W; x++) {
                img.setRGB(x, y, c);
            }
        }
        return Lcd565.apply(img, true);
    }

    // ---------------------------------------------------------- сравнение

    static BufferedImage jpegRoundTrip(BufferedImage img) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", bos);
        return ImageIO.read(new ByteArrayInputStream(bos.toByteArray()));
    }

    static BufferedImage mock(BufferedImage wall) {
        ThemeGen.Theme t = ThemeGen.themes()[1];
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.drawImage(wall, 0, 0, null);
        g.setColor(new Color(0xe8eef8));
        g.setFont(new Font("Arial", Font.BOLD, 10));
        String op = "Нет SIM-карты";
        g.drawString(op, (W - g.getFontMetrics().stringWidth(op)) / 2, 30);
        g.setFont(new Font("Arial", Font.PLAIN, 26));
        g.setColor(new Color(0x8fc4ff));
        g.drawString("09:36", 30, 66);
        g.setColor(new Color(0x0a101c));
        g.fillRect(0, H - 15, W, 15);
        g.setColor(new Color(0xc8d6ec));
        g.setFont(new Font("Arial", Font.BOLD, 10));
        g.drawString("Актив", 3, H - 4);
        g.drawString("Меню", 50, H - 4);
        g.drawString("Имена", W - 33, H - 4);
        g.dispose();
        return img;
    }

    static BufferedImage scale(BufferedImage src, int k) {
        BufferedImage out = new BufferedImage(src.getWidth() * k, src.getHeight() * k,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(src, 0, 0, out.getWidth(), out.getHeight(), null);
        g.dispose();
        return out;
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args[0]);
        out.mkdirs();
        BufferedImage oldWall = Lcd565.truncate(jpegRoundTrip(NightGen.aurora(ThemeGen.themes()[1])));
        BufferedImage newWall = wallpaper();
        ImageIO.write(newWall, "png", new File(out, "aurora_v2_wall.png"));
        ImageIO.write(menuBg(), "png", new File(out, "aurora_v2_menu_bg.png"));
        int k = 3;
        BufferedImage sheet = new BufferedImage(W * k * 2 + 30, H * k + 50, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x2b2b2b));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, 18));
        g.drawString("Было: JPEG, мягкие полосы", 10, 30);
        g.drawString("Стало: PNG, 65K цветов, чёткие полосы", W * k + 20, 30);
        g.drawImage(scale(mock(oldWall), k), 10, 40, null);
        g.drawImage(scale(mock(newWall), k), W * k + 20, 40, null);
        g.dispose();
        ImageIO.write(sheet, "png", new File(out, "aurora_v2.png"));
        System.out.println("written " + out.getAbsolutePath());
    }
}
