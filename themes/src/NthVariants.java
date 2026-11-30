import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Опытные варианты темы «Северное сияние» для проверки на Nokia 3109c:
 *   hybrid: описание 1.1 со значками + элементы 2.0 (цвета, выделения, фоны)
 *   v30:    формат 3.0 (theme.xml, как у Series 40 5th Edition)
 *
 * Запуск: java -cp build NthVariants <папка вывода>
 */
public class NthVariants {

    static Map<String, byte[]> commonFiles() throws Exception {
        ThemeGen.Theme t = ThemeGen.themes()[1];
        Map<String, byte[]> f = new LinkedHashMap<String, byte[]>();
        f.put("aurora_wall.png", NthBuild.enc(AuroraV2.wallpaper(), "png"));
        f.put("aurora_bg.png", NthBuild.enc(AuroraV2.menuBg(), "png"));
        f.put("aurora_saver.png", NthBuild.enc(NightGen.screensaver(t), "png"));
        f.put("popup.png", NthBuild.enc(NthBuild.popup(124, 82), "png"));
        f.put("status.png", NthBuild.enc(NthBuild.shade(128, 28, 110), "png"));
        f.put("sk_mid.png", NthBuild.enc(NthBuild.shade(58, 17, 150), "png"));
        f.put("sk_lr.png", NthBuild.enc(NthBuild.shade(35, 17, 150), "png"));
        f.put("wait.gif", NthBuild.enc(NthBuild.waitBar(114, 14), "gif"));
        f.put("list_hl.png", NthBuild.enc(NthBuild.highlight(122, 18, 6), "png"));
        f.put("grid_hl.png", NthBuild.enc(NthBuild.highlight(40, 32, 8), "png"));
        f.put("ai_hl.png", NthBuild.enc(NthBuild.highlight(128, 14, 4), "png"));
        f.put("ai_scb_hl.png", NthBuild.enc(NthBuild.highlight(21, 28, 6), "png"));
        f.put("form_sel.png", NthBuild.enc(NthBuild.highlight(120, 24, 6), "png"));
        f.put("form_unsel.png", NthBuild.enc(NthBuild.shade(120, 24, 90), "png"));
        BufferedImage wall = AuroraV2.wallpaper();
        f.put("large_thumbnail.gif", NthBuild.enc(NthBuild.scaled(wall, 96, 120), "gif"));
        f.put("small_thumbnail.gif", NthBuild.enc(NthBuild.scaled(wall, 32, 40), "gif"));
        return f;
    }

    static void write(File out, String descName, String desc, Map<String, byte[]> files)
            throws Exception {
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out));
        z.putNextEntry(new ZipEntry(descName));
        z.write(desc.getBytes("UTF-8"));
        z.closeEntry();
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            z.putNextEntry(new ZipEntry(e.getKey()));
            z.write(e.getValue());
            z.closeEntry();
        }
        z.close();
        System.out.println("written " + out.getName() + " (" + out.length() + " bytes)");
    }

    static final String TEXT = "0xe8eef8";
    static final String SOFT = "0xc8d6ec";
    static final String ACCENT = "0x8fc4ff";
    static final String WHITE = "0xffffff";
    static final String HL = "0x2c5ea8";

    // ------------------------------------------------------------ гибрид

    static void hybrid(File out) throws Exception {
        Map<String, byte[]> f = commonFiles();
        StringBuilder x = new StringBuilder();
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<!DOCTYPE theme PUBLIC \"-//NOKIA//DTD THEME 1.1//EN\" \"theme.dtd\">\n");
        x.append("<theme name=\"Aurora Hybrid\" version=\"1.1\">\n");
        x.append("  <wallpaper src=\"aurora_wall.png\" main_display_graphics=\"aurora_wall.png\"/>\n");
        x.append("  <screensaver src=\"aurora_saver.png\" main_display_graphics=\"aurora_saver.png\"/>\n");
        x.append("  <colorscheme color=\"blue\"/>\n");
        for (String id : IconSet.IDS) {
            f.put("L_" + id + ".png", NthBuild.enc(IconSet.icon(id, 49, 49), "png"));
            f.put("S_" + id + ".png", NthBuild.enc(IconSet.icon(id, 32, 32), "png"));
            x.append("  <icon src=\"L_").append(id).append(".png\" item_id=\"").append(id)
             .append("\" size=\"large\"/>\n");
            x.append("  <icon src=\"S_").append(id).append(".png\" item_id=\"").append(id)
             .append("\" size=\"small\"/>\n");
        }
        x.append("  <background src=\"aurora_bg.png\" main_default_bg=\"aurora_bg.png\""
                + " grid_menu_bg=\"aurora_bg.png\" note_bg=\"popup.png\""
                + " idle_status_area_bg=\"status.png\" idle_softkey_area_bg=\"sk_mid.png\"/>\n");
        x.append("  <colors display=\"main\" header_font_color=\"" + ACCENT + "\""
                + " status_area_font_color=\"" + TEXT + "\" softkey_font_color=\"" + SOFT + "\""
                + " calendar_highlight_color=\"" + HL + "\" idle_font_color=\"" + TEXT + "\""
                + " idle_status_area_font_color=\"" + TEXT + "\""
                + " idle_softkey_area_font_color=\"" + SOFT + "\""
                + " active_idle_active_font_color=\"" + WHITE + "\""
                + " shortcut_bar_popup_font_color=\"" + TEXT + "\" menu_font_color=\"" + TEXT + "\""
                + " menu_highlight_font_color=\"" + WHITE + "\" grid_menu_font_color=\"" + TEXT + "\""
                + " grid_menu_highlight_font_color=\"" + WHITE + "\" grid_highlight_color=\"" + HL + "\""
                + " forms_selected_font_color=\"" + WHITE + "\""
                + " forms_unselected_font_color=\"" + TEXT + "\"/>\n");
        x.append("  <softkey_bg left=\"sk_lr.png\" middle=\"sk_mid.png\" right=\"sk_lr.png\"/>\n");
        x.append("  <wait_graphics src=\"wait.gif\"/>\n");
        x.append("  <highlight list=\"list_hl.png\" grid=\"grid_hl.png\" active_idle_row=\"ai_hl.png\""
                + " active_idle_shortcut_bar=\"ai_scb_hl.png\" forms_selected=\"form_sel.png\""
                + " forms_unselected=\"form_unsel.png\"/>\n");
        x.append("</theme>\n");
        write(out, "theme_descriptor.xml", x.toString(), f);
    }

    // ------------------------------------------------------------ 3.0

    static String sel(String font, String bgColor, String src) {
        return "<selected><font color=\"" + font + "\"/><background color=\"" + bgColor
                + "\" source=\"" + src + "\"/></selected>";
    }

    static void v30(File out) throws Exception {
        Map<String, byte[]> f = commonFiles();
        StringBuilder x = new StringBuilder();
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<!DOCTYPE theme SYSTEM \"xml30.dtd\">\n");
        x.append("<theme name=\"Aurora 3.0\" version=\"1.0\">\n");
        x.append("<descriptor xml-version=\"3.0\">\n");
        x.append("<toolbox>\n");
        x.append(" <message-box><font color=\"" + TEXT + "\"/><background outline=\"" + ACCENT
                + "\" color=\"0x13213b\" source=\"popup.png\"/><wait-anim><image source=\"wait.gif\"/>"
                + "</wait-anim></message-box>\n");
        x.append(" <list><item>" + sel(WHITE, HL, "list_hl.png") + "<unselected><font color=\"" + TEXT
                + "\"/></unselected></item><background display=\"main\" source=\"aurora_bg.png\"/></list>\n");
        x.append(" <forms><unselected><font color=\"" + TEXT + "\"/><background color=\"0x13213b\""
                + " source=\"form_unsel.png\"/></unselected>" + sel(WHITE, HL, "form_sel.png")
                + "<label><font color=\"" + ACCENT + "\"/></label></forms>\n");
        x.append(" <popup-list><list><item>" + sel(WHITE, HL, "list_hl.png") + "<unselected><font color=\""
                + TEXT + "\"/></unselected></item><background display=\"main\" source=\"popup.png\"/>"
                + "</list></popup-list>\n");
        x.append("</toolbox>\n<screens>\n");
        for (String pos : new String[] {"left", "right"}) {
            x.append(" <softkey position=\"" + pos + "\"><background source=\"sk_lr.png\"/></softkey>\n");
        }
        x.append(" <softkey position=\"center\"><background source=\"sk_mid.png\"/></softkey>\n");
        x.append(" <idle><font outline=\"0x000000\" color=\"" + TEXT + "\"/>\n");
        x.append("  <status-area><font color=\"" + TEXT + "\"/><background source=\"status.png\"/></status-area>\n");
        x.append("  <softkey-area><font color=\"" + SOFT + "\"/><background source=\"sk_mid.png\"/></softkey-area>\n");
        x.append("  <wallpaper><image display=\"main\" source=\"aurora_wall.png\"/></wallpaper>\n");
        x.append("  <screensaver><image display=\"main\" source=\"aurora_saver.png\"/></screensaver>\n");
        x.append("  <active-idle><font color=\"" + WHITE + "\"/><selected><background source=\"ai_hl.png\"/>"
                + "</selected><shortcut-bar><selected><background source=\"ai_scb_hl.png\"/></selected>"
                + "</shortcut-bar></active-idle>\n");
        x.append(" </idle>\n");
        x.append(" <menu-app>\n");
        x.append("  <status-area><font color=\"" + TEXT + "\"/></status-area>\n");
        x.append("  <header><font color=\"" + ACCENT + "\"/></header>\n");
        x.append("  <softkey-area><font color=\"" + SOFT + "\"/></softkey-area>\n");
        for (String id : IconSet.IDS) {
            x.append("  <app-background id=\"" + id + "\"><background source=\"aurora_bg.png\"/></app-background>\n");
        }
        x.append("  <menu>\n   <grid-menu>\n    <background source=\"aurora_bg.png\"/>\n");
        for (String id : IconSet.IDS) {
            f.put("g_" + id + ".png", NthBuild.enc(IconSet.icon(id, 40, 32), "png"));
            f.put("l_" + id + ".png", NthBuild.enc(IconSet.icon(id, 32, 32), "png"));
            x.append("    <grid-icon id=\"" + id + "\" anim-source=\"g_" + id + ".png\" source=\"g_" + id
                    + ".png\"/>\n");
        }
        x.append("    <unselected><font color=\"" + TEXT + "\"/></unselected>\n");
        x.append("    " + sel(WHITE, HL, "grid_hl.png") + "\n");
        x.append("    <reorder><selected><background color=\"" + HL + "\" source=\"grid_hl.png\"/>"
                + "</selected><font color=\"" + WHITE + "\"/></reorder>\n");
        x.append("   </grid-menu>\n");
        x.append("   <tab-menu><selected><background source=\"list_hl.png\"/></selected></tab-menu>\n");
        for (String id : IconSet.IDS) {
            x.append("   <icon id=\"" + id + "\" source=\"l_" + id + ".png\"/>\n");
        }
        x.append("  </menu>\n </menu-app>\n</screens>\n</descriptor>\n</theme>\n");
        write(out, "theme.xml", x.toString(), f);
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        dir.mkdirs();
        hybrid(new File(dir, "AuroraHybrid.nth"));
        v30(new File(dir, "Aurora30.nth"));
    }
}
