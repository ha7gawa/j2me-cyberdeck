import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Макеты тем для Nokia 3109c (экран 128x160).
 * Для каждой темы: обои главного экрана (wallpaper.png, без текста телефона),
 * макет главного экрана и макет меню; общий лист all_themes.png.
 *
 * Запуск: java ThemeGen <папка вывода>
 */
public class ThemeGen {

    static final int W = 128;
    static final int H = 160;

    static class Theme {
        String id;
        String name;
        Color bg1, bg2, text, dim, accent, accent2, bar, barText, hl, hlText;
        boolean mono;
        Theme(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    static Color c(int rgb) {
        return new Color(rgb);
    }

    static Theme[] themes() {
        Theme t1 = new Theme("terminal", "1. Терминал");
        t1.bg1 = c(0x000000); t1.bg2 = c(0x020a04); t1.text = c(0x39ff6a); t1.dim = c(0x0e4d22);
        t1.accent = c(0x39ff6a); t1.accent2 = c(0x1a9e45); t1.bar = c(0x06140a); t1.barText = c(0x39ff6a);
        t1.hl = c(0x39ff6a); t1.hlText = c(0x000000); t1.mono = true;

        Theme t2 = new Theme("night", "2. Ночь");
        t2.bg1 = c(0x0d1424); t2.bg2 = c(0x1d2d4a); t2.text = c(0xe8eef8); t2.dim = c(0x31466b);
        t2.accent = c(0x5aa9ff); t2.accent2 = c(0x8fc4ff); t2.bar = c(0x0a101c); t2.barText = c(0xc8d6ec);
        t2.hl = c(0x2c5ea8); t2.hlText = c(0xffffff);

        Theme t3 = new Theme("paper", "3. Бумага");
        t3.bg1 = c(0xf1ebdf); t3.bg2 = c(0xe6dccb); t3.text = c(0x2a2622); t3.dim = c(0xcbbfa9);
        t3.accent = c(0xb4532a); t3.accent2 = c(0x7a6a55); t3.bar = c(0xe2d7c3); t3.barText = c(0x2a2622);
        t3.hl = c(0xb4532a); t3.hlText = c(0xfff8ee);

        Theme t4 = new Theme("retrolcd", "4. Ретро-LCD");
        t4.bg1 = c(0x9bbc0f); t4.bg2 = c(0x8bac0f); t4.text = c(0x0f380f); t4.dim = c(0x6f9a14);
        t4.accent = c(0x306230); t4.accent2 = c(0x306230); t4.bar = c(0x8bac0f); t4.barText = c(0x0f380f);
        t4.hl = c(0x306230); t4.hlText = c(0x9bbc0f); t4.mono = true;

        Theme t5 = new Theme("neon", "5. Неон");
        t5.bg1 = c(0x0b0618); t5.bg2 = c(0x24093e); t5.text = c(0xf4e9ff); t5.dim = c(0x3a1660);
        t5.accent = c(0xff2bd6); t5.accent2 = c(0x22e4ff); t5.bar = c(0x08040f); t5.barText = c(0x22e4ff);
        t5.hl = c(0xff2bd6); t5.hlText = c(0x0b0618);
        return new Theme[] {t1, t2, t3, t4, t5};
    }

    static Graphics2D gfx(BufferedImage img, boolean aa) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                aa ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                aa ? RenderingHints.VALUE_TEXT_ANTIALIAS_ON : RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        return g;
    }

    // ---------------------------------------------------------- обои

    static BufferedImage wallpaper(Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = gfx(img, !t.id.equals("retrolcd"));
        g.setPaint(new GradientPaint(0, 0, t.bg1, 0, H, t.bg2));
        g.fillRect(0, 0, W, H);
        if (t.id.equals("terminal")) {
            g.setFont(new Font("Consolas", Font.PLAIN, 8));
            java.util.Random r = new java.util.Random(3109);
            for (int y = 8; y < H; y += 9) {
                StringBuilder sb = new StringBuilder();
                sb.append(String.format("%04x ", y * 16));
                for (int i = 0; i < 6; i++) {
                    sb.append(String.format("%02x", r.nextInt(256)));
                }
                if (y < 30 || (y > 32 && y < 82) || y > H - 40) {
                    continue; // место для оператора, часов, даты и приглашения
                }
                g.setColor(t.dim);
                g.drawString(sb.toString(), 3, y);
            }
            g.setColor(t.accent2);
            g.drawString("root@3109c:~$ _", 4, H - 22);
        } else if (t.id.equals("night")) {
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < 40; i++) {
                int x = r.nextInt(W);
                int y = r.nextInt(90);
                int a = 80 + r.nextInt(170);
                g.setColor(new Color(220, 230, 255, a));
                g.fillRect(x, y, 1, 1);
            }
            int[] xs = {0, 20, 38, 55, 74, 92, 110, 128, 128, 0};
            int[] ys = {130, 112, 122, 100, 118, 104, 120, 108, 160, 160};
            g.setColor(new Color(0x14213a));
            g.fillPolygon(xs, ys, xs.length);
            int[] xs2 = {0, 25, 48, 70, 96, 128, 128, 0};
            int[] ys2 = {142, 128, 138, 126, 140, 130, 160, 160};
            g.setColor(new Color(0x0b1322));
            g.fillPolygon(xs2, ys2, xs2.length);
            g.setColor(t.accent2);
            g.fillOval(98, 18, 12, 12);
            g.setColor(t.bg1);
            g.fillOval(102, 15, 12, 12);
        } else if (t.id.equals("paper")) {
            g.setColor(t.dim);
            for (int x = 0; x < W; x += 8) {
                g.drawLine(x, 0, x, H);
            }
            for (int y = 0; y < H; y += 8) {
                g.drawLine(0, y, W, y);
            }
            g.setColor(new Color(0xd9a48d));
            g.drawLine(14, 0, 14, H);
            g.setColor(t.accent);
            g.setStroke(new BasicStroke(1.5f));
            g.drawArc(86, 90, 32, 32, 20, 300);
            g.setFont(new Font("Arial", Font.ITALIC, 9));
            g.drawString("p = (p xor k) xor k", 18, 136);
        } else if (t.id.equals("retrolcd")) {
            g.setColor(t.dim);
            for (int y = 0; y < H; y += 2) {
                g.drawLine(0, y, W, y);
            }
            g.setColor(t.accent);
            int[][] hills = {{0, 128}, {16, 120}, {32, 124}, {48, 114}, {64, 120}, {80, 110},
                {96, 118}, {112, 112}, {128, 120}};
            for (int i = 0; i < hills.length - 1; i++) {
                for (int x = hills[i][0]; x < hills[i + 1][0]; x += 2) {
                    int y = hills[i][1] + (hills[i + 1][1] - hills[i][1]) * (x - hills[i][0]) / 16;
                    g.fillRect(x, y, 2, H - y);
                }
            }
            g.setColor(t.text);
            int[][] snake = {{20, 140}, {22, 140}, {24, 140}, {26, 140}, {28, 140}, {28, 138},
                {28, 136}, {30, 136}};
            for (int[] p : snake) {
                g.fillRect(p[0], p[1], 2, 2);
            }
            g.fillRect(40, 136, 2, 2);
        } else if (t.id.equals("neon")) {
            g.setPaint(new GradientPaint(0, 80, t.accent, 0, 120, new Color(0xffb22b)));
            g.fillOval(38, 80, 52, 52);
            g.setColor(t.bg2);
            for (int y = 108; y < 124; y += 4) {
                g.fillRect(34, y, 60, 2);
            }
            g.setPaint(new GradientPaint(0, 122, new Color(0x24093e), 0, H, t.bg1));
            g.fillRect(0, 122, W, H - 122);
            g.setColor(t.accent2);
            for (int y = 122, k = 2; y < H; y += k, k += 2) {
                g.drawLine(0, y, W, y);
            }
            for (int x = -96; x <= 224; x += 16) {
                g.drawLine(64, 122, x, H);
            }
        }
        g.dispose();
        return img;
    }

    // ---------------------------------------------------------- главный экран

    static void statusBar(Graphics2D g, Theme t) {
        g.setColor(t.text);
        for (int i = 0; i < 5; i++) {
            g.fillRect(3 + i * 3, 10 - i * 2, 2, 2 + i * 2);
        }
        g.drawRect(W - 18, 3, 13, 7);
        g.fillRect(W - 5, 5, 2, 3);
        g.fillRect(W - 16, 5, 9, 4);
    }

    static Font font(Theme t, int style, int size) {
        return new Font(t.mono ? "Consolas" : "Arial", style, size);
    }

    static BufferedImage standby(Theme t, BufferedImage wall) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = gfx(img, true);
        g.drawImage(wall, 0, 0, null);
        statusBar(g, t);
        g.setColor(t.text);
        g.setFont(font(t, Font.BOLD, 9));
        center(g, "MTS RUS", 22);
        g.setFont(font(t, Font.PLAIN, 28));
        g.setColor(t.accent);
        center(g, "21:37", 58);
        g.setFont(font(t, Font.PLAIN, 9));
        g.setColor(t.text);
        center(g, "Ср, 25.11.2026", 72);
        softkeys(g, t, "Меню", "Имена");
        g.dispose();
        return img;
    }

    static void softkeys(Graphics2D g, Theme t, String l, String r) {
        g.setColor(t.bar);
        g.fillRect(0, H - 14, W, 14);
        g.setColor(t.barText);
        g.setFont(font(t, Font.BOLD, 9));
        g.drawString(l, 4, H - 4);
        int w = g.getFontMetrics().stringWidth(r);
        g.drawString(r, W - 4 - w, H - 4);
    }

    static void center(Graphics2D g, String s, int y) {
        int w = g.getFontMetrics().stringWidth(s);
        g.drawString(s, (W - w) / 2, y);
    }

    // ---------------------------------------------------------- меню

    static BufferedImage menu(Theme t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = gfx(img, true);
        g.setPaint(new GradientPaint(0, 0, t.bg2, 0, H, t.bg1));
        g.fillRect(0, 0, W, H);
        g.setColor(t.bar);
        g.fillRect(0, 0, W, 16);
        g.setColor(t.barText);
        g.setFont(font(t, Font.BOLD, 10));
        center(g, "Приложения", 12);
        String[] names = {"Сообщ.", "Контакты", "Журнал", "Настр.", "Галерея", "Органайз.",
            "Прилож.", "Справочн.", "Радио"};
        for (int i = 0; i < 9; i++) {
            int col = i % 3;
            int row = i / 3;
            int x = 4 + col * 41;
            int y = 20 + row * 40;
            boolean sel = i == 7;
            if (sel) {
                g.setColor(t.hl);
                g.fillRoundRect(x - 1, y - 1, 40, 38, 8, 8);
            }
            icon(g, t, i, x + 12, y + 4, sel);
            g.setColor(sel ? t.hlText : t.text);
            g.setFont(font(t, Font.PLAIN, 8));
            int w = g.getFontMetrics().stringWidth(names[i]);
            g.drawString(names[i], x + 19 - w / 2, y + 33);
        }
        softkeys(g, t, "Выбрать", "Назад");
        g.dispose();
        return img;
    }

    static void icon(Graphics2D g, Theme t, int i, int x, int y, boolean sel) {
        Color a = sel ? t.hlText : t.accent;
        Color b = sel ? t.hlText : t.accent2;
        g.setColor(a);
        g.setStroke(new BasicStroke(1.5f));
        switch (i) {
            case 0:
                g.drawRect(x, y + 3, 14, 10);
                g.drawLine(x, y + 3, x + 7, y + 9);
                g.drawLine(x + 14, y + 3, x + 7, y + 9);
                break;
            case 1:
                g.drawOval(x + 4, y, 6, 6);
                g.drawArc(x + 1, y + 7, 12, 12, 0, 180);
                break;
            case 2:
                g.drawOval(x, y, 15, 15);
                g.drawLine(x + 7, y + 7, x + 7, y + 3);
                g.drawLine(x + 7, y + 7, x + 11, y + 9);
                break;
            case 3:
                g.drawOval(x + 3, y + 3, 9, 9);
                for (int k = 0; k < 8; k++) {
                    double ang = Math.PI * k / 4;
                    g.drawLine(x + 7 + (int) (6 * Math.cos(ang)), y + 7 + (int) (6 * Math.sin(ang)),
                            x + 7 + (int) (8 * Math.cos(ang)), y + 7 + (int) (8 * Math.sin(ang)));
                }
                break;
            case 4:
                g.drawRect(x, y + 2, 15, 12);
                g.setColor(b);
                g.drawLine(x + 2, y + 12, x + 6, y + 7);
                g.drawLine(x + 6, y + 7, x + 9, y + 10);
                g.drawLine(x + 9, y + 10, x + 13, y + 5);
                break;
            case 5:
                g.drawRect(x, y + 1, 15, 14);
                g.drawLine(x, y + 5, x + 15, y + 5);
                g.setColor(b);
                g.fillRect(x + 3, y + 8, 3, 3);
                break;
            case 6:
                g.drawRect(x, y, 6, 6);
                g.drawRect(x + 9, y, 6, 6);
                g.drawRect(x, y + 9, 6, 6);
                g.setColor(b);
                g.fillRect(x + 9, y + 9, 7, 7);
                break;
            case 7:
                g.drawRect(x + 1, y, 13, 16);
                g.setColor(b);
                g.drawLine(x + 4, y + 4, x + 11, y + 4);
                g.drawLine(x + 4, y + 8, x + 11, y + 8);
                g.drawLine(x + 4, y + 12, x + 9, y + 12);
                break;
            default:
                g.drawRect(x, y + 5, 15, 10);
                g.drawLine(x + 3, y + 5, x + 12, y);
                g.setColor(b);
                g.fillOval(x + 9, y + 8, 4, 4);
                break;
        }
        g.setStroke(new BasicStroke(1f));
    }

    // ---------------------------------------------------------- лист

    static BufferedImage scale2(BufferedImage src) {
        BufferedImage out = new BufferedImage(W * 2, H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(src, 0, 0, W * 2, H * 2, null);
        g.dispose();
        return out;
    }

    public static void main(String[] args) throws Exception {
        File outDir = new File(args[0]);
        outDir.mkdirs();
        Theme[] ts = themes();
        int cellW = W * 2 * 2 + 30;
        int cellH = H * 2 + 40;
        BufferedImage sheet = new BufferedImage(cellW * 3 + 20, cellH * 2 + 20,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D sg = gfx(sheet, true);
        sg.setColor(new Color(0x2b2b2b));
        sg.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int i = 0; i < ts.length; i++) {
            Theme t = ts[i];
            File dir = new File(outDir, t.id);
            dir.mkdirs();
            BufferedImage wall = wallpaper(t);
            BufferedImage sb = standby(t, wall);
            BufferedImage mn = menu(t);
            ImageIO.write(wall, "png", new File(dir, "wallpaper.png"));
            ImageIO.write(sb, "png", new File(dir, "standby_mock.png"));
            ImageIO.write(mn, "png", new File(dir, "menu_mock.png"));
            int cx = 10 + (i % 3) * cellW;
            int cy = 10 + (i / 3) * cellH;
            sg.setColor(Color.WHITE);
            sg.setFont(new Font("Arial", Font.BOLD, 18));
            sg.drawString(t.name, cx + 4, cy + 22);
            sg.drawImage(scale2(sb), cx, cy + 32, null);
            sg.drawImage(scale2(mn), cx + W * 2 + 10, cy + 32, null);
        }
        sg.setColor(new Color(0xbbbbbb));
        sg.setFont(new Font("Arial", Font.PLAIN, 15));
        int nx = 10 + 2 * cellW;
        int ny = 10 + cellH + 40;
        String[] note = {"Макеты в масштабе 2:1.", "Слева главный экран, справа меню.",
            "Часы, дату и подписи рисует", "сам телефон, тема задаёт", "обои и цвета.",
            "Значки меню Series 40 3rd Ed.", "могут остаться стандартными."};
        for (int k = 0; k < note.length; k++) {
            sg.drawString(note[k], nx, ny + k * 22);
        }
        sg.dispose();
        ImageIO.write(sheet, "png", new File(outDir, "all_themes.png"));
        System.out.println("written " + outDir.getAbsolutePath());
    }
}
