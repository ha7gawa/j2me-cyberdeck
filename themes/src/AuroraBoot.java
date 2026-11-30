import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/**
 * «Северное сияние»: анимации включения и выключения (GIF89a, 128x160) и фон
 * экрана набора номера. Стиль обоев AuroraV2: ровные полосы цвета без
 * полупрозрачности и сглаживания, звёзды-пиксели, холмы; всё сведено к RGB565.
 *
 * Размер 128x160 и масштабирование «Up/down to fit» (лишнее место телефон
 * заливает белым) - Handset Guidelines TS 2.2, стр. 23, поэтому кадр ровно
 * во весь экран.
 *
 * Запуск (лист кадров для просмотра): java -cp build AuroraBoot <папка>
 */
public class AuroraBoot {

    static final int W = 128;
    static final int H = 160;

    // палитра обоев AuroraV2
    static final int[] BAND = {0x6ff2c2, 0x34c39c, 0x24808a, 0x1e527a};
    static final double[] CUT = {0.18, 0.45, 0.75, 1.0};
    static final int BLUE_LAYER = 0x1a3a66;
    static final int HILLS = 0x050913;
    static final int MINT = 0x6ff2c2;
    static final int ACCENT = 0x8fc4ff;
    static final int SHADOW = 0x0b1e3a;

    /** Один кадр: картинка и задержка в миллисекундах. */
    static final class Frame {
        final BufferedImage img;
        final int delayMs;

        Frame(BufferedImage img, int delayMs) {
            this.img = img;
            this.delayMs = delayMs;
        }
    }

    // ------------------------------------------------------------ шрифт 5x7

    private static final Map<Character, String[]> GLYPHS = new LinkedHashMap<Character, String[]>();

    static {
        GLYPHS.put('A', new String[] {".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"});
        GLYPHS.put('U', new String[] {"#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."});
        GLYPHS.put('R', new String[] {"####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"});
        GLYPHS.put('O', new String[] {".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."});
        GLYPHS.put('N', new String[] {"#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"});
        GLYPHS.put('I', new String[] {".###.", "..#..", "..#..", "..#..", "..#..", "..#..", ".###."});
        GLYPHS.put('G', new String[] {".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."});
        GLYPHS.put('H', new String[] {"#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"});
        GLYPHS.put('T', new String[] {"#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."});
    }

    /** Ширина надписи в пикселях при масштабе k и шаге букв adv (в клетках шрифта). */
    static int textWidth(String s, int k, int adv) {
        return (s.length() * adv - (adv - 5)) * k;
    }

    /** Надпись пиксельным шрифтом: каждая клетка - квадрат k x k без сглаживания. */
    static void text(BufferedImage img, String s, int x0, int y0, int k, int adv, int rgb) {
        for (int i = 0; i < s.length(); i++) {
            String[] g = GLYPHS.get(s.charAt(i));
            for (int gy = 0; gy < 7; gy++) {
                for (int gx = 0; gx < 5; gx++) {
                    if (g[gy].charAt(gx) != '#') {
                        continue;
                    }
                    for (int dy = 0; dy < k; dy++) {
                        for (int dx = 0; dx < k; dx++) {
                            int x = x0 + (i * adv + gx) * k + dx;
                            int y = y0 + gy * k + dy;
                            if (x >= 0 && x < W && y >= 0 && y < H) {
                                img.setRGB(x, y, rgb);
                            }
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ сцена

    /**
     * Кадр сцены.
     *
     * @param rise  высота сияния, 0..1
     * @param phase сдвиг фазы «лучей» (мерцание между кадрами)
     * @param dim   затемнение неба и звёзд, 0 (обычно) .. 1 (почти чёрное)
     * @param title 0 - без надписи, 1 - «AURORA», 2 - «AURORA» и «NIGHT»
     * @param tw    номер кадра для мерцания крупных звёзд
     */
    static BufferedImage scene(double rise, double phase, double dim, int title, int tw) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        int top = AuroraV2.lerp(0x060b16, 0x020408, dim);
        int bot = AuroraV2.lerp(0x132544, 0x060b16, dim);
        for (int y = 0; y < H; y++) {
            int c = AuroraV2.lerp(top, bot, Math.pow(y / (double) H, 1.6));
            for (int x = 0; x < W; x++) {
                img.setRGB(x, y, c);
            }
        }
        // мелкие звёзды; при затемнении остаются только яркие
        Random r = new Random(3109);
        for (int i = 0; i < 52; i++) {
            int x = r.nextInt(W);
            int y = 2 + r.nextInt(110);
            boolean bright = r.nextInt(4) == 0;
            if (dim > 0.5 && !bright) {
                continue;
            }
            img.setRGB(x, y, bright ? 0xbfe0ff : 0x7f93b8);
        }
        // сияние: столбцы из четырёх полос цвета, высота зависит от x и фазы;
        // «лучи» шириной 2 пикселя (xc), гладкий верх без зубцов
        if (rise > 0) {
            for (int x = 0; x < W; x++) {
                int xc = x & ~1;
                double bottom = 126 + 5 * Math.sin(xc / 13.0) + 2 * Math.sin(xc / 5.0);
                double hgt = 1.4 * rise * (26 + 10 * Math.sin(xc / 11.0 + 1.3 + phase)
                        + 2.5 * Math.sin(xc * 0.83 + phase * 0.5) + 5 * Math.sin(xc / 23.0 - phase * 0.3));
                if (hgt < 1) {
                    continue;
                }
                int t = (int) (bottom - hgt);
                for (int y = t; y <= (int) bottom; y++) {
                    double rel = (bottom - y) / hgt;
                    int k = 0;
                    while (k < CUT.length - 1 && rel > CUT[k]) {
                        k++;
                    }
                    img.setRGB(x, y, BAND[k]);
                }
                // синий слой выше и тусклее
                double b2 = bottom - hgt - 3;
                double h2 = rise * (8 + 4 * Math.sin(xc / 9.0 + 0.5 + phase));
                for (int y = (int) (b2 - h2); y < (int) b2; y++) {
                    if (y > 62) {
                        img.setRGB(x, y, BLUE_LAYER);
                    }
                }
            }
        }
        // крупные звёзды: крестик горит через кадр, центр - всегда
        int[][] big = {{18, 22}, {104, 30}, {84, 12}, {10, 70}, {116, 78}};
        for (int i = 0; i < big.length; i++) {
            int x = big[i][0];
            int y = big[i][1];
            if (dim > 0.5 && i != 1) {
                continue;
            }
            img.setRGB(x, y, 0xffffff);
            if ((tw + i) % 2 == 0) {
                img.setRGB(x - 1, y, 0x8fb4e8);
                img.setRGB(x + 1, y, 0x8fb4e8);
                img.setRGB(x, y - 1, 0x8fb4e8);
                img.setRGB(x, y + 1, 0x8fb4e8);
            }
        }
        // холмы
        for (int x = 0; x < W; x++) {
            int y0 = (int) (136 + 4 * Math.sin(x / 16.0 + 2) + 2 * Math.sin(x / 6.0));
            for (int y = y0; y < H; y++) {
                img.setRGB(x, y, HILLS);
            }
        }
        // надпись: тень на 1 пиксель правее и ниже, затем сам текст
        if (title >= 1) {
            String s = "AURORA";
            int x0 = (W - textWidth(s, 2, 6)) / 2;
            text(img, s, x0 + 1, 31, 2, 6, SHADOW);
            text(img, s, x0, 30, 2, 6, MINT);
        }
        if (title >= 2) {
            String s = "NIGHT";
            int x0 = (W - textWidth(s, 1, 8)) / 2;
            text(img, s, x0 + 1, 50, 1, 8, SHADOW);
            text(img, s, x0, 49, 1, 8, ACCENT);
        }
        return Lcd565.apply(img, true);
    }

    /** Включение, всего 8000 мс: тёмное небо, сияние поднимается, надпись. */
    static List<Frame> startupFrames() {
        List<Frame> f = new ArrayList<Frame>();
        f.add(new Frame(scene(0.0, 0.0, 0, 0, 0), 600));
        f.add(new Frame(scene(0.15, 0.3, 0, 0, 1), 600));
        f.add(new Frame(scene(0.35, 0.6, 0, 0, 2), 600));
        f.add(new Frame(scene(0.60, 0.9, 0, 0, 3), 600));
        f.add(new Frame(scene(0.85, 1.2, 0, 0, 4), 700));
        f.add(new Frame(scene(1.00, 1.5, 0, 0, 5), 700));
        f.add(new Frame(scene(1.00, 1.8, 0, 1, 6), 1200));
        f.add(new Frame(scene(1.00, 2.1, 0, 2, 7), 3000));
        return f;
    }

    /** Выключение, всего 4000 мс: сияние опускается, небо гаснет. */
    static List<Frame> shutdownFrames() {
        List<Frame> f = new ArrayList<Frame>();
        f.add(new Frame(scene(1.00, 2.1, 0, 2, 0), 700));
        f.add(new Frame(scene(0.70, 2.4, 0, 1, 1), 600));
        f.add(new Frame(scene(0.40, 2.7, 0, 0, 2), 600));
        f.add(new Frame(scene(0.15, 3.0, 0.3, 0, 3), 600));
        f.add(new Frame(scene(0.0, 0.0, 0.6, 0, 4), 700));
        f.add(new Frame(scene(0.0, 0.0, 1.0, 0, 5), 800));
        return f;
    }

    static int totalMs(List<Frame> frames) {
        int t = 0;
        for (Frame fr : frames) {
            t += fr.delayMs;
        }
        return t;
    }

    /**
     * Фон экрана набора номера (menu_item number_entry, app_specific_bg).
     * Цвет шрифта цифр тема 2.0 задать не может, поэтому, как и у note_bg,
     * ровный средний синий: читается и тёмный, и белый шрифт.
     * Тонкая полоска сияния над областью софт-клавиш.
     */
    static BufferedImage numberEntryBg() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int c = 0x4a78b0;
                if (y == H - 20) {
                    c = MINT;
                } else if (y == H - 19) {
                    c = 0x34c39c;
                }
                img.setRGB(x, y, c);
            }
        }
        return Lcd565.apply(img, true);
    }

    // ------------------------------------------------------------ GIF89a

    /**
     * Анимированный GIF с общей палитрой из точных цветов кадров (без
     * квантования и размытия). Без блока NETSCAPE2.0: проигрывается один
     * раз, последний кадр остаётся на экране до конца duration.
     */
    static byte[] gif(List<Frame> frames) throws Exception {
        Map<Integer, Integer> index = new LinkedHashMap<Integer, Integer>();
        for (Frame fr : frames) {
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int p = fr.img.getRGB(x, y) & 0xffffff;
                    if (!index.containsKey(p)) {
                        index.put(p, index.size());
                    }
                }
            }
        }
        if (index.size() > 256) {
            throw new IllegalStateException("в кадрах " + index.size() + " цветов, больше 256");
        }
        int n = 2;
        while (n < index.size()) {
            n <<= 1;
        }
        byte[] rr = new byte[n];
        byte[] gg = new byte[n];
        byte[] bb = new byte[n];
        for (Map.Entry<Integer, Integer> e : index.entrySet()) {
            int p = e.getKey();
            rr[e.getValue()] = (byte) (p >> 16);
            gg[e.getValue()] = (byte) (p >> 8);
            bb[e.getValue()] = (byte) p;
        }
        IndexColorModel cm = new IndexColorModel(8, n, rr, gg, bb);

        ImageWriter w = ImageIO.getImageWritersByFormatName("gif").next();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageOutputStream ios = ImageIO.createImageOutputStream(bos);
        w.setOutput(ios);
        w.prepareWriteSequence(null);
        for (Frame fr : frames) {
            BufferedImage ix = new BufferedImage(W, H, BufferedImage.TYPE_BYTE_INDEXED, cm);
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    ix.getRaster().setSample(x, y, 0, index.get(fr.img.getRGB(x, y) & 0xffffff));
                }
            }
            ImageTypeSpecifier spec = new ImageTypeSpecifier(ix);
            IIOMetadata meta = w.getDefaultImageMetadata(spec, null);
            String fmt = meta.getNativeMetadataFormatName();
            IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(fmt);
            IIOMetadataNode gce = child(root, "GraphicControlExtension");
            gce.setAttribute("disposalMethod", "none");
            gce.setAttribute("userInputFlag", "FALSE");
            gce.setAttribute("transparentColorFlag", "FALSE");
            gce.setAttribute("transparentColorIndex", "0");
            gce.setAttribute("delayTime", Integer.toString(fr.delayMs / 10));
            meta.setFromTree(fmt, root);
            w.writeToSequence(new IIOImage(ix, null, meta), null);
        }
        w.endWriteSequence();
        ios.close();
        w.dispose();
        return bos.toByteArray();
    }

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) {
            if (root.item(i).getNodeName().equalsIgnoreCase(name)) {
                return (IIOMetadataNode) root.item(i);
            }
        }
        IIOMetadataNode n = new IIOMetadataNode(name);
        root.appendChild(n);
        return n;
    }

    // ------------------------------------------------------------ лист кадров

    /** Лист кадров x2 с подписями: номер кадра и задержка. */
    static BufferedImage sheet(String title, List<Frame> frames) {
        int k = 2;
        int cols = 4;
        int rows = (frames.size() + cols - 1) / cols;
        int cw = W * k + 12;
        int ch = H * k + 26;
        BufferedImage s = new BufferedImage(cols * cw + 12, rows * ch + 34, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = s.createGraphics();
        g.setColor(new Color(0x2b2b2b));
        g.fillRect(0, 0, s.getWidth(), s.getHeight());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, 15));
        g.drawString(title + " - " + frames.size() + " кадров, " + totalMs(frames) + " мс", 12, 22);
        g.setFont(new Font("Arial", Font.PLAIN, 12));
        for (int i = 0; i < frames.size(); i++) {
            int x = 12 + (i % cols) * cw;
            int y = 34 + (i / cols) * ch;
            g.drawImage(AuroraV2.scale(frames.get(i).img, k), x, y, null);
            g.setColor(new Color(0xc8d6ec));
            g.drawString("кадр " + i + " · " + frames.get(i).delayMs + " мс", x, y + H * k + 15);
        }
        g.dispose();
        return s;
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args[0]);
        out.mkdirs();
        List<Frame> up = startupFrames();
        List<Frame> down = shutdownFrames();
        BufferedImage a = sheet("Включение", up);
        BufferedImage b = sheet("Выключение", down);
        BufferedImage s = new BufferedImage(Math.max(a.getWidth(), b.getWidth()),
                a.getHeight() + b.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = s.createGraphics();
        g.setColor(new Color(0x2b2b2b));
        g.fillRect(0, 0, s.getWidth(), s.getHeight());
        g.drawImage(a, 0, 0, null);
        g.drawImage(b, 0, a.getHeight(), null);
        g.dispose();
        ImageIO.write(s, "png", new File(out, "aurora_boot_sheet.png"));
        writeFile(new File(out, "an_startup.gif"), gif(up));
        writeFile(new File(out, "an_shutdown.gif"), gif(down));
        ImageIO.write(numberEntryBg(), "png", new File(out, "an_numentry.png"));
        System.out.println("written " + out.getAbsolutePath());
    }

    static void writeFile(File f, byte[] data) throws Exception {
        FileOutputStream o = new FileOutputStream(f);
        o.write(data);
        o.close();
    }
}
