import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Calendar;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Варианты темы «Ночь»: четыре обоев, макет справочника в тёмном режиме
 * и заставка. Лист night_variants.png.
 *
 * Запуск: java -cp build NightGen <папка вывода>
 */
public class NightGen {

    static final int W = ThemeGen.W;
    static final int H = ThemeGen.H;

    static ThemeGen.Theme night() {
        return ThemeGen.themes()[1];
    }

    static void sky(Graphics2D g, ThemeGen.Theme t, long seed, int n, int maxY) {
        g.setPaint(new GradientPaint(0, 0, t.bg1, 0, H, t.bg2));
        g.fillRect(0, 0, W, H);
        Random r = new Random(seed);
        for (int i = 0; i < n; i++) {
            g.setColor(new Color(220, 230, 255, 70 + r.nextInt(185)));
            g.fillRect(r.nextInt(W), r.nextInt(maxY), 1, 1);
        }
    }

    static BufferedImage city(ThemeGen.Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = ThemeGen.gfx(img, true);
        sky(g, t, 11, 30, 80);
        Random r = new Random(5);
        int x = 0;
        while (x < W) {
            int bw = 10 + r.nextInt(14);
            int bh = 30 + r.nextInt(45);
            int top = H - 14 - bh;
            g.setColor(new Color(0x0f1a2e));
            g.fillRect(x, top, bw - 1, bh);
            for (int wy = top + 4; wy < H - 18; wy += 5) {
                for (int wx = x + 2; wx < x + bw - 3; wx += 4) {
                    if (r.nextInt(5) == 0) {
                        g.setColor(r.nextInt(3) == 0 ? new Color(0x8fc4ff) : new Color(0xffd27a));
                        g.fillRect(wx, wy, 2, 2);
                    }
                }
            }
            x += bw;
        }
        g.dispose();
        return img;
    }

    static BufferedImage aurora(ThemeGen.Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = ThemeGen.gfx(img, true);
        sky(g, t, 21, 35, 140);
        for (int band = 0; band < 3; band++) {
            Color c = band == 1 ? new Color(90, 169, 255, 60) : new Color(80, 230, 170, 55);
            g.setColor(c);
            for (int x = 0; x < W; x++) {
                double y0 = 92 + band * 9 + 10 * Math.sin(x / 17.0 + band) + 5 * Math.sin(x / 7.0);
                int len = 18 + (int) (10 * Math.sin(x / 11.0 + band * 2));
                g.drawLine(x, (int) y0 - len, x, (int) y0);
            }
        }
        int[] xs = {0, 30, 52, 80, 104, 128, 128, 0};
        int[] ys = {140, 132, 138, 128, 136, 130, 160, 160};
        g.setColor(new Color(0x0a1120));
        g.fillPolygon(xs, ys, xs.length);
        g.dispose();
        return img;
    }

    static BufferedImage starmap(ThemeGen.Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = ThemeGen.gfx(img, true);
        sky(g, t, 31, 25, 160);
        g.setColor(new Color(0x24365a));
        for (int k = 1; k <= 3; k++) {
            g.drawOval(64 - k * 26, 120 - k * 26, k * 52, k * 52);
        }
        g.drawLine(0, 120, W, 120);
        g.drawLine(64, 40, 64, H);
        // Большая Медведица
        int[][] uma = {{14, 96}, {28, 92}, {40, 98}, {52, 104}, {58, 118}, {78, 116}, {74, 100}};
        g.setColor(new Color(0x5aa9ff));
        g.setStroke(new BasicStroke(0.8f));
        for (int i = 0; i < uma.length - 1; i++) {
            g.drawLine(uma[i][0], uma[i][1], uma[i + 1][0], uma[i + 1][1]);
        }
        g.drawLine(uma[6][0], uma[6][1], uma[3][0], uma[3][1]);
        g.setColor(Color.WHITE);
        for (int[] p : uma) {
            g.fillOval(p[0] - 1, p[1] - 1, 3, 3);
        }
        // Полярная звезда
        g.fillOval(98, 92, 4, 4);
        g.setFont(new Font("Arial", Font.PLAIN, 7));
        g.setColor(new Color(0x8fc4ff));
        g.drawString("Polaris", 92, 104);
        g.drawString("Ursa Major", 10, 128);
        g.dispose();
        return img;
    }

    static BufferedImage calendar(ThemeGen.Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = ThemeGen.gfx(img, true);
        BufferedImage base = ThemeGen.wallpaper(t);
        g.drawImage(base, 0, 0, null);
        int x0 = 8;
        int y0 = 84;
        g.setColor(new Color(13, 20, 36, 200));
        g.fillRoundRect(x0 - 3, y0 - 9, 118, 62, 6, 6);
        g.setFont(new Font("Arial", Font.BOLD, 7));
        g.setColor(new Color(0x8fc4ff));
        g.drawString("НОЯБРЬ 2026", x0, y0 - 1);
        String[] dn = {"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
        g.setFont(new Font("Arial", Font.PLAIN, 7));
        for (int i = 0; i < 7; i++) {
            g.setColor(i >= 5 ? new Color(0xff8f8f) : new Color(0xc8d6ec));
            g.drawString(dn[i], x0 + i * 16, y0 + 8);
        }
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.NOVEMBER, 1);
        int first = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7; // понедельник = 0
        int days = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
        for (int d = 1; d <= days; d++) {
            int pos = first + d - 1;
            int cx = x0 + (pos % 7) * 16;
            int cy = y0 + 16 + (pos / 7) * 8;
            if (d == 25) {
                g.setColor(new Color(0x2c5ea8));
                g.fillRect(cx - 1, cy - 7, 12, 8);
            }
            g.setColor(pos % 7 >= 5 ? new Color(0xff8f8f) : new Color(0xe8eef8));
            g.drawString(String.valueOf(d), cx, cy);
        }
        g.dispose();
        return img;
    }

    static BufferedImage reader(ThemeGen.Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = ThemeGen.gfx(img, false);
        g.setColor(new Color(0x0d1424));
        g.fillRect(0, 0, W, H);
        Font f = new Font("Arial", Font.PLAIN, 10);
        Font fb = new Font("Arial", Font.BOLD, 11);
        Font fc = new Font("Consolas", Font.PLAIN, 9);
        int y = 12;
        g.setFont(fb);
        g.setColor(new Color(0x5aa9ff));
        g.drawString("ChaCha20", 3, y);
        y += 14;
        g.setFont(f);
        g.setColor(new Color(0xdde6f3));
        String[] p = {"Четвертьраунд смеши-", "вает четыре слова:"};
        for (String s : p) {
            g.drawString(s, 3, y);
            y += 11;
        }
        String[] code = {"a += b; d ^= a;", "d <<<= 16;", "c += d; b ^= c;", "b <<<= 12;"};
        for (String s : code) {
            g.setColor(new Color(0x16223a));
            g.fillRect(0, y - 9, W - 4, 11);
            g.setFont(fc);
            g.setColor(new Color(0x8ee6a8));
            g.drawString(s, 3, y);
            y += 11;
        }
        y += 4;
        g.setColor(new Color(0xffb44d));
        g.fillRect(1, y - 9, 2, 22);
        g.setFont(f);
        g.setColor(new Color(0xffd9a0));
        g.drawString("Повтор nonce с тем", 6, y);
        g.drawString("же ключом опасен.", 6, y + 11);
        y += 26;
        g.setColor(new Color(0xdde6f3));
        g.drawString("Итог: только ARX,", 3, y);
        g.drawString("без таблиц.", 3, y + 11);
        g.setColor(new Color(0x31466b));
        g.fillRect(W - 3, 0, 3, H - 14);
        g.setColor(new Color(0x5aa9ff));
        g.fillRect(W - 3, 40, 3, 30);
        g.setColor(new Color(0x0a101c));
        g.fillRect(0, H - 14, W, 14);
        g.setFont(new Font("Arial", Font.PLAIN, 9));
        g.setColor(new Color(0xc8d6ec));
        g.drawString("Меню", 3, H - 4);
        g.drawString("38%", 56, H - 4);
        g.drawString("Назад", W - 30, H - 4);
        g.dispose();
        return img;
    }

    static BufferedImage screensaver(ThemeGen.Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = ThemeGen.gfx(img, true);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, W, H);
        Random r = new Random(41);
        for (int i = 0; i < 60; i++) {
            int b = 60 + r.nextInt(150);
            g.setColor(new Color(b, b, Math.min(255, b + 30)));
            g.fillRect(r.nextInt(W), r.nextInt(H), 1, 1);
        }
        g.setColor(new Color(0x2c5ea8));
        g.setFont(new Font("Arial", Font.PLAIN, 30));
        String s = "21:37";
        int w = g.getFontMetrics().stringWidth(s);
        g.drawString(s, (W - w) / 2, 90);
        g.dispose();
        return img;
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args[0]);
        out.mkdirs();
        ThemeGen.Theme t = night();
        String[] names = {"Город", "Северное сияние", "Звёздная карта", "Календарь",
            "Справочник: тёмный", "Заставка"};
        BufferedImage[] walls = {city(t), aurora(t), starmap(t), calendar(t)};
        BufferedImage[] shots = new BufferedImage[6];
        for (int i = 0; i < 4; i++) {
            ImageIO.write(walls[i], "png", new File(out, "night_wall_" + (i + 1) + ".png"));
            shots[i] = ThemeGen.standby(t, walls[i]);
        }
        shots[4] = reader(t);
        shots[5] = screensaver(t);
        ImageIO.write(shots[4], "png", new File(out, "night_reader_mock.png"));
        ImageIO.write(shots[5], "png", new File(out, "night_screensaver.png"));
        int cw = W * 2 + 16;
        int ch = H * 2 + 36;
        BufferedImage sheet = new BufferedImage(cw * 6 + 10, ch + 14, BufferedImage.TYPE_INT_RGB);
        Graphics2D sg = ThemeGen.gfx(sheet, true);
        sg.setColor(new Color(0x2b2b2b));
        sg.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int i = 0; i < 6; i++) {
            int x = 10 + i * cw;
            sg.setColor(Color.WHITE);
            sg.setFont(new Font("Arial", Font.BOLD, 15));
            sg.drawString((char) ('A' + i) + ". " + names[i], x, 24);
            sg.drawImage(ThemeGen.scale2(shots[i]), x, 32, null);
        }
        sg.dispose();
        ImageIO.write(sheet, "png", new File(out, "night_variants.png"));
        System.out.println("written " + out.getAbsolutePath());
    }
}
