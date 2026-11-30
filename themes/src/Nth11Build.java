import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Тема «Северное сияние» в формате NTH 1.1: обои, фон меню, заставка,
 * цветовая схема и свои значки меню. Размеры значков как в темах 1.1
 * для 128x160: large 49x49, small 32x32.
 *
 * Запуск: java -cp build Nth11Build <файл.nth>
 */
public class Nth11Build {

    public static void main(String[] args) throws Exception {
        ThemeGen.Theme t = ThemeGen.themes()[1];
        Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
        files.put("aurora_wall.png", NthBuild.enc(AuroraV2.wallpaper(), "png"));
        files.put("aurora_bg.png", NthBuild.enc(AuroraV2.menuBg(), "png"));
        files.put("aurora_saver.png", NthBuild.enc(NightGen.screensaver(t), "png"));
        StringBuilder x = new StringBuilder();
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<!DOCTYPE theme PUBLIC \"-//NOKIA//DTD THEME 1.1//EN\" \"theme.dtd\">\n");
        x.append("<theme name=\"Aurora Icons\" version=\"1.1\">\n");
        x.append("  <wallpaper src=\"aurora_wall.png\"/>\n");
        x.append("  <screensaver src=\"aurora_saver.png\"/>\n");
        x.append("  <colorscheme color=\"blue\"/>\n");
        for (String id : IconSet.IDS) {
            files.put("L_" + id + ".png", NthBuild.enc(IconSet.icon(id, 49, 49), "png"));
            files.put("S_" + id + ".png", NthBuild.enc(IconSet.icon(id, 32, 32), "png"));
            x.append("  <icon src=\"L_").append(id).append(".png\" item_id=\"").append(id)
             .append("\" size=\"large\"/>\n");
            x.append("  <icon src=\"S_").append(id).append(".png\" item_id=\"").append(id)
             .append("\" size=\"small\"/>\n");
        }
        x.append("  <background src=\"aurora_bg.png\"/>\n");
        x.append("</theme>\n");
        BufferedImage wall = AuroraV2.wallpaper();
        files.put("large_thumbnail.gif", NthBuild.enc(NthBuild.scaled(wall, 96, 120), "gif"));
        files.put("small_thumbnail.gif", NthBuild.enc(NthBuild.scaled(wall, 32, 40), "gif"));

        File out = new File(args[0]);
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
        System.out.println("written " + out.getAbsolutePath() + " (" + out.length() + " bytes)");
        System.out.print(x);
    }
}
