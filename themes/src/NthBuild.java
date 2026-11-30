import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/**
 * Сборка темы Series 40 (формат NTH 2.0, экран 128x160): «Северное сияние».
 * Все файлы в корне zip-архива, описание в theme_descriptor.xml.
 *
 * Запуск: java -cp build NthBuild <файл.nth> [стиль] [ключ=значение ...]
 * Стиль: contrast или pixelA. Ключи (мелодии, включение/выключение, фон
 * набора номера, открытие/закрытие) - см. NthExtras. Без ключей тема
 * собирается как раньше («Aurora Night 8»).
 */
public class NthBuild {

    static final int W = 128;
    static final int H = 160;

    // палитра «Ночь»
    static final Color BG1 = new Color(0x0d1424);
    static final Color BG2 = new Color(0x1d2d4a);
    static final Color TEXT = new Color(0xe8eef8);
    static final Color SOFT = new Color(0xc8d6ec);
    static final Color ACCENT = new Color(0x8fc4ff);
    static Color HL = new Color(0x2c5ea8);
    static Color HL2 = new Color(0x3f78cc);
    static Color HL_EDGE = new Color(143, 196, 255, 140);

    /** Контрастное выделение: ярче и с почти белой кромкой. */
    static void contrast() {
        HL = new Color(0x1f5cc0);
        HL2 = new Color(0x4b8cf0);
        HL_EDGE = new Color(235, 245, 255, 230);
        IconSet.contrast();
        AuroraV2.DARK_MENU = true;
    }

    static String hex(Color c) {
        return "0x" + Integer.toHexString(c.getRGB() & 0xffffff);
    }

    static BufferedImage argb(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    }

    static Graphics2D g2(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return g;
    }

    /** Фон меню: тёмный градиент со слабым отсветом сияния снизу. */
    static BufferedImage menuBg() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = g2(img);
        g.setPaint(new GradientPaint(0, 0, BG2, 0, H, BG1));
        g.fillRect(0, 0, W, H);
        for (int x = 0; x < W; x++) {
            double y0 = 150 + 6 * Math.sin(x / 15.0) + 3 * Math.sin(x / 6.0);
            g.setColor(new Color(80, 230, 170, 22));
            g.drawLine(x, (int) y0 - 26, x, H);
        }
        g.dispose();
        return img;
    }

    /** Полоса выделения: синий градиент со скруглением и светлой кромкой. */
    static BufferedImage highlight(int w, int h, int r) {
        BufferedImage img = argb(w, h);
        Graphics2D g = g2(img);
        g.setPaint(new GradientPaint(0, 0, HL2, 0, h, HL));
        g.fillRoundRect(0, 0, w, h, r, r);
        g.setColor(HL_EDGE);
        g.drawRoundRect(0, 0, w - 1, h - 1, r, r);
        g.dispose();
        return img;
    }

    /** Полупрозрачная подложка (статус и софт-клавиши в режиме ожидания). */
    static BufferedImage shade(int w, int h, int alpha) {
        BufferedImage img = argb(w, h);
        Graphics2D g = g2(img);
        g.setColor(new Color(10, 16, 28, alpha));
        g.fillRect(0, 0, w, h);
        g.dispose();
        return img;
    }

    /**
     * Фон уведомлений. Цвет текста уведомлений тема 2.0 задать не может:
     * телефон пишет тёмным шрифтом, поэтому фон светлый, «ледяной»,
     * с синей рамкой и тонкой полоской сияния внизу.
     */
    static BufferedImage popup(int w, int h) {
        BufferedImage img = argb(w, h);
        Graphics2D g = g2(img);
        // Телефон пишет одни уведомления тёмным, другие белым шрифтом.
        // Ровный средний синий 0x4a78b0 даёт контраст около 4.5:1 с обоими.
        g.setColor(new Color(0x4a78b0));
        g.fillRoundRect(0, 0, w, h, 8, 8);
        g.setColor(new Color(0x6ff2c2));
        g.fillRect(4, h - 5, w - 8, 2);
        g.setColor(new Color(0x16305a));
        g.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
        g.setColor(new Color(0x9fd0ff));
        g.drawRoundRect(1, 1, w - 3, h - 3, 7, 7);
        g.dispose();
        return img;
    }

    static BufferedImage waitBar(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = g2(img);
        g.setColor(BG1);
        g.fillRect(0, 0, w, h);
        for (int x = 2; x < w - 2; x += 8) {
            g.setColor(x / 8 % 2 == 0 ? HL2 : new Color(0x5ad6a8));
            g.fillRoundRect(x, 3, 6, h - 6, 3, 3);
        }
        g.dispose();
        return img;
    }

    static BufferedImage scaled(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    static byte[] enc(BufferedImage img, String fmt) throws Exception {
        img = Lcd565.apply(img, true);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        if (!ImageIO.write(img, fmt, bos)) {
            throw new IllegalStateException("no writer for " + fmt);
        }
        return bos.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        String style = args.length > 1 && args[1].indexOf('=') < 0 ? args[1] : "";
        NthExtras extras = NthExtras.parse(args, style.isEmpty() ? 1 : 2);
        if (style.equals("contrast")) {
            contrast();
        }
        boolean pixelA = style.equals("pixelA");
        if (pixelA) {
            // выбранный стиль: пиксельный контур, тёмное меню, яркое выделение
            HL = new Color(0x1f5cc0);
            HL2 = new Color(0x3a7ae0);
            HL_EDGE = new Color(0x9fd0ff);
            AuroraV2.DARK_MENU = true;
        }
        ThemeGen.Theme t = ThemeGen.themes()[1];
        BufferedImage wall = AuroraV2.wallpaper();
        BufferedImage bg = AuroraV2.menuBg();
        BufferedImage saver = Lcd565.apply(NightGen.screensaver(t), true);

        Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
        files.put("aurora_wall.png", enc(wall, "png"));
        files.put("aurora_bg.png", enc(bg, "png"));
        if (extras.screensaver == null) {
            files.put("aurora_saver.png", enc(saver, "png"));
        }
        files.put("124x82_popup.png", enc(popup(124, 82), "png"));
        files.put("128x28_idle_status.png", enc(shade(128, 28, 110), "png"));
        files.put("58x17_mid_sk.png", enc(shade(58, 17, 150), "png"));
        files.put("128x17_idle_sk_area.png", enc(shade(128, 17, 150), "png"));
        files.put("35x17_lr_sk.png", enc(shade(35, 17, 150), "png"));
        files.put("114x14_wait.gif", enc(waitBar(114, 14), "gif"));
        files.put("122x18_list_hl.png", enc(highlight(122, 18, 6), "png"));
        files.put("40x32_grid_hl.png", enc(highlight(40, 32, 8), "png"));
        files.put("128x14_ai_hl.png", enc(highlight(128, 14, 4), "png"));
        files.put("21x28_ai_scb_hl.png", enc(highlight(21, 28, 6), "png"));
        files.put("120x24_form_sel.png", enc(highlight(120, 24, 6), "png"));
        files.put("120x24_form_unsel.png", enc(shade(120, 24, 90), "png"));
        for (String id : IconSet.IDS) {
            files.put("i40_" + id + ".png", enc(pixelA ? IconPixel.icon(id, 40, 32, 'A')
                    : IconSet.icon(id, 40, 32), "png"));
            files.put("i22_" + id + ".png", enc(pixelA ? IconPixel.icon(id, 22, 25, 'A')
                    : IconSet.icon(id, 22, 25), "png"));
        }
        files.put("large_thumbnail.gif", enc(scaled(wall, 96, 120), "gif"));
        files.put("small_thumbnail.gif", enc(scaled(wall, 32, 40), "gif"));
        for (Map.Entry<String, byte[]> e : extras.files.entrySet()) {
            if (files.containsKey(e.getKey())) {
                throw new IllegalArgumentException("имя уже занято темой: " + e.getKey());
            }
            files.put(e.getKey(), e.getValue());
        }

        String tc = hex(TEXT);
        String sc = hex(SOFT);
        String ac = hex(ACCENT);
        String white = "0xffffff";
        StringBuilder x = new StringBuilder();
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<!DOCTYPE theme PUBLIC \"-//NOKIA//DTD THEME 2.0//EN\" \"theme.dtd\">\n");
        String name = extras.name != null ? extras.name : "Aurora Night 8";
        x.append("<theme name=\"").append(NthExtras.xml(name)).append("\" version=\"2.0\">\n");
        x.append("\t<colors\n");
        x.append("\t\tdisplay=\"main\"\n");
        x.append("\t\theader_font_color=\"").append(ac).append("\"\n");
        x.append("\t\tstatus_area_font_color=\"").append(tc).append("\"\n");
        x.append("\t\tsoftkey_font_color=\"").append(sc).append("\"\n");
        x.append("\t\tcalendar_highlight_color=\"").append(hex(HL)).append("\"\n");
        x.append("\t\tidle_font_color=\"").append(tc).append("\"\n");
        x.append("\t\tidle_status_area_font_color=\"").append(tc).append("\"\n");
        x.append("\t\tidle_softkey_area_font_color=\"").append(sc).append("\"\n");
        x.append("\t\tactive_idle_active_font_color=\"").append(white).append("\"\n");
        x.append("\t\tshortcut_bar_popup_font_color=\"").append(tc).append("\"\n");
        x.append("\t\tmenu_font_color=\"").append(tc).append("\"\n");
        x.append("\t\tmenu_highlight_font_color=\"").append(white).append("\"\n");
        x.append("\t\tgrid_menu_font_color=\"").append(tc).append("\"\n");
        x.append("\t\tgrid_menu_highlight_font_color=\"").append(white).append("\"\n");
        x.append("\t\tgrid_highlight_color=\"").append(hex(HL)).append("\"\n");
        x.append("\t\tforms_selected_font_color=\"").append(white).append("\"\n");
        x.append("\t\tforms_unselected_font_color=\"").append(tc).append("\" />\n");
        String[] items = {"messages", "contacts", "callregister", "settings", "gallery", "media",
            "organizer", "applications", "services", "simatk"};
        // значки по Theme Studio 2.2 (128x160): список 22x25, сетка 40x32
        for (String it : items) {
            x.append("\t<menu_item\n\t\titem_id=\"").append(it).append("\"\n")
             .append("\t\tlist_view_icon=\"i22_").append(it).append(".png\"\n")
             .append("\t\tgrid_view_icon=\"i40_").append(it).append(".png\"\n")
             .append("\t\tanimating_grid=\"i40_").append(it).append(".png\"\n")
             .append("\t\tapp_specific_bg=\"aurora_bg.png\" />\n");
        }
        extras.appendMenuItems(x);
        x.append("\t<wallpaper\n\t\tmain_display_graphics=\"aurora_wall.png\" />\n");
        String saverFile = extras.screensaver != null ? extras.screensaver : "aurora_saver.png";
        x.append("\t<screensaver\n\t\tmain_display_graphics=\"").append(NthExtras.xml(saverFile)).append("\" />\n");
        x.append("\t<background\n");
        x.append("\t\tmain_default_bg=\"aurora_bg.png\"\n");
        x.append("\t\tgrid_menu_bg=\"aurora_bg.png\"\n");
        x.append("\t\tnote_bg=\"124x82_popup.png\"\n");
        x.append("\t\tidle_status_area_bg=\"128x28_idle_status.png\"\n");
        x.append("\t\tidle_softkey_area_bg=\"128x17_idle_sk_area.png\" />\n");
        x.append("\t<calendar_bg\n");
        String[] months = {"january", "february", "march", "april", "may", "june", "july",
            "august", "september", "october", "november", "december"};
        for (int i = 0; i < months.length; i++) {
            x.append("\t\t").append(months[i]).append("=\"aurora_bg.png\"")
             .append(i == months.length - 1 ? " />\n" : "\n");
        }
        x.append("\t<radio_audio_bg\n\t\tradio_bg=\"aurora_bg.png\"\n\t\taudio_bg=\"aurora_bg.png\" />\n");
        x.append("\t<softkey_bg\n\t\tleft=\"35x17_lr_sk.png\"\n\t\tmiddle=\"58x17_mid_sk.png\"\n"
                + "\t\tright=\"35x17_lr_sk.png\" />\n");
        x.append("\t<wait_graphics\n\t\tsrc=\"114x14_wait.gif\" />\n");
        x.append("\t<highlight\n");
        x.append("\t\tlist=\"122x18_list_hl.png\"\n");
        x.append("\t\tgrid=\"40x32_grid_hl.png\"\n");
        x.append("\t\tactive_idle_row=\"128x14_ai_hl.png\"\n");
        x.append("\t\tactive_idle_shortcut_bar=\"21x28_ai_scb_hl.png\"\n");
        x.append("\t\tforms_selected=\"120x24_form_sel.png\"\n");
        x.append("\t\tforms_unselected=\"120x24_form_unsel.png\" />\n");
        extras.appendElements(x);
        x.append("</theme>\n");

        File out = new File(args[0]);
        out.getAbsoluteFile().getParentFile().mkdirs();
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out));
        z.putNextEntry(new ZipEntry("theme_descriptor.xml"));
        z.write(x.toString().getBytes("UTF-8"));
        z.closeEntry();
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            z.putNextEntry(new ZipEntry(e.getKey()));
            z.write(e.getValue());
            z.closeEntry();
        }
        z.close();
        // копии картинок рядом для просмотра (только картинки: мелодии
        // пользователя никуда, кроме самой темы, не копируются)
        File dir = new File(out.getAbsoluteFile().getParentFile(), "aurora_parts");
        dir.mkdirs();
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            if (!e.getKey().endsWith(".png") && !e.getKey().endsWith(".gif")) {
                continue;
            }
            FileOutputStream f = new FileOutputStream(new File(dir, e.getKey()));
            f.write(e.getValue());
            f.close();
        }
        FileOutputStream f = new FileOutputStream(new File(dir, "theme_descriptor.xml"));
        f.write(x.toString().getBytes("UTF-8"));
        f.close();
        System.out.println("written " + out.getAbsolutePath() + " (" + out.length() + " bytes)");
    }
}
