import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * Значки главного меню Series 40 в стиле «Северное сияние».
 * Рисуются в сетке 24x24 условных единиц с 4-кратным запасом,
 * затем уменьшаются усреднением до размера значка (40x32 или 22x25).
 */
public final class IconSet {

    /** item_id меню Series 40 в порядке рисования. */
    public static final String[] IDS = {"messages", "contacts", "callregister", "settings",
        "gallery", "media", "organizer", "applications", "services", "simatk"};

    static Color LINE = new Color(0x8fc4ff);
    static Color MINT = new Color(0x5fe3b4);
    static Color FILL = new Color(0x1b3358);
    static float STROKE = 1.7f;
    static boolean TILE = false;
    static Color TILE_BG = new Color(0x060c18);
    static Color TILE_EDGE = new Color(0x3a6fc0);

    /** Контрастный стиль: тёмная плитка, светлые толстые линии, яркий мятный. */
    public static void contrast() {
        LINE = new Color(0xdff0ff);
        MINT = new Color(0x4dffbe);
        FILL = new Color(0x1a447c);
        STROKE = 2.3f;
        TILE = true;
    }

    private IconSet() {
    }

    public static BufferedImage icon(String id, int w, int h) {
        int k = 4;
        int bw = w * k;
        int bh = h * k;
        BufferedImage big = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        if (TILE) {
            // тёмная плитка под значком: контраст на любом фоне и выделении
            int side = Math.min(bw, bh) - 2 * k;
            int tx = (bw - side) / 2;
            int ty = (bh - side) / 2;
            g.setColor(TILE_BG);
            g.fillRoundRect(tx, ty, side, side, side / 3, side / 3);
            g.setColor(TILE_EDGE);
            g.setStroke(new BasicStroke(k));
            g.drawRoundRect(tx + k / 2, ty + k / 2, side - k, side - k, side / 3, side / 3);
        }
        double s = Math.min(bw, bh) / (TILE ? 29.0 : 26.0); // единица сетки
        g.translate((bw - 24 * s) / 2, (bh - 24 * s) / 2);
        g.scale(s, s);
        g.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        draw(g, id);
        g.dispose();
        return shrink(big, w, h, k);
    }

    private static void line(Graphics2D g, double x1, double y1, double x2, double y2) {
        g.draw(new Line2D.Double(x1, y1, x2, y2));
    }

    /** Рисование символа текущими цветами LINE/MINT/FILL (для пиксельных стилей). */
    static void drawPublic(Graphics2D g, String id) {
        draw(g, id);
    }

    private static void draw(Graphics2D g, String id) {
        if (id.equals("messages")) {
            RoundRectangle2D r = new RoundRectangle2D.Double(2, 5, 20, 14, 3, 3);
            g.setColor(FILL);
            g.fill(r);
            g.setColor(LINE);
            g.draw(r);
            g.setColor(MINT);
            Path2D p = new Path2D.Double();
            p.moveTo(3, 6.5);
            p.lineTo(12, 13);
            p.lineTo(21, 6.5);
            g.draw(p);
        } else if (id.equals("contacts")) {
            g.setColor(FILL);
            g.fill(new Ellipse2D.Double(7.5, 2.5, 9, 9));
            g.setColor(LINE);
            g.draw(new Ellipse2D.Double(7.5, 2.5, 9, 9));
            g.setColor(MINT);
            g.draw(new Arc2D.Double(3.5, 13, 17, 16, 0, 180, Arc2D.OPEN));
        } else if (id.equals("callregister")) {
            g.setColor(FILL);
            g.fill(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            g.setColor(LINE);
            g.draw(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            g.setColor(MINT);
            line(g, 12, 12, 12, 6.5);
            line(g, 12, 12, 16, 14.5);
        } else if (id.equals("settings")) {
            g.setColor(LINE);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4;
                line(g, 12 + 7 * Math.cos(a), 12 + 7 * Math.sin(a),
                        12 + 10 * Math.cos(a), 12 + 10 * Math.sin(a));
            }
            g.setColor(FILL);
            g.fill(new Ellipse2D.Double(5, 5, 14, 14));
            g.setColor(LINE);
            g.draw(new Ellipse2D.Double(5, 5, 14, 14));
            g.setColor(MINT);
            g.draw(new Ellipse2D.Double(9, 9, 6, 6));
        } else if (id.equals("gallery")) {
            RoundRectangle2D r = new RoundRectangle2D.Double(2, 4, 20, 16, 3, 3);
            g.setColor(FILL);
            g.fill(r);
            g.setColor(LINE);
            g.draw(r);
            g.setColor(MINT);
            Path2D p = new Path2D.Double();
            p.moveTo(4, 18);
            p.lineTo(9.5, 11);
            p.lineTo(13.5, 15);
            p.lineTo(16.5, 12);
            p.lineTo(20, 18);
            g.draw(p);
            g.fill(new Ellipse2D.Double(15, 6.5, 3.5, 3.5));
        } else if (id.equals("media")) {
            g.setColor(FILL);
            g.fill(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            g.setColor(LINE);
            g.draw(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            g.setColor(MINT);
            Path2D p = new Path2D.Double();
            p.moveTo(10, 7.5);
            p.lineTo(16.5, 12);
            p.lineTo(10, 16.5);
            p.closePath();
            g.fill(p);
        } else if (id.equals("organizer")) {
            RoundRectangle2D r = new RoundRectangle2D.Double(3, 4, 18, 17, 3, 3);
            g.setColor(FILL);
            g.fill(r);
            g.setColor(LINE);
            g.draw(r);
            line(g, 3, 9, 21, 9);
            line(g, 8, 2, 8, 5.5);
            line(g, 16, 2, 16, 5.5);
            g.setColor(MINT);
            g.fill(new Rectangle2D.Double(13, 13, 4.5, 4.5));
        } else if (id.equals("applications")) {
            g.setColor(LINE);
            g.draw(new RoundRectangle2D.Double(3, 3, 7.5, 7.5, 2, 2));
            g.draw(new RoundRectangle2D.Double(13.5, 3, 7.5, 7.5, 2, 2));
            g.draw(new RoundRectangle2D.Double(3, 13.5, 7.5, 7.5, 2, 2));
            g.setColor(MINT);
            g.fill(new RoundRectangle2D.Double(13.5, 13.5, 7.5, 7.5, 2, 2));
        } else if (id.equals("services")) {
            g.setColor(FILL);
            g.fill(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            g.setColor(LINE);
            g.draw(new Ellipse2D.Double(2.5, 2.5, 19, 19));
            g.setColor(MINT);
            g.draw(new Ellipse2D.Double(7.5, 2.5, 9, 19));
            line(g, 3, 12, 21, 12);
            line(g, 4.5, 7.5, 19.5, 7.5);
            line(g, 4.5, 16.5, 19.5, 16.5);
        } else {
            // simatk: SIM-карта со срезанным углом и чипом
            Path2D p = new Path2D.Double();
            p.moveTo(5, 2.5);
            p.lineTo(14.5, 2.5);
            p.lineTo(19, 7);
            p.lineTo(19, 21.5);
            p.lineTo(5, 21.5);
            p.closePath();
            g.setColor(FILL);
            g.fill(p);
            g.setColor(LINE);
            g.draw(p);
            g.setColor(MINT);
            g.draw(new RoundRectangle2D.Double(8, 10, 8, 8, 1.5, 1.5));
            line(g, 12, 10, 12, 18);
            line(g, 8, 14, 16, 14);
        }
    }

    /** Уменьшение с усреднением, с учётом прозрачности (premultiplied). */
    private static BufferedImage shrink(BufferedImage src, int w, int h, int k) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                long a = 0;
                long r = 0;
                long gg = 0;
                long b = 0;
                for (int dy = 0; dy < k; dy++) {
                    for (int dx = 0; dx < k; dx++) {
                        int p = src.getRGB(x * k + dx, y * k + dy);
                        int pa = p >>> 24;
                        a += pa;
                        r += ((p >> 16) & 255) * pa;
                        gg += ((p >> 8) & 255) * pa;
                        b += (p & 255) * pa;
                    }
                }
                int n = k * k;
                int oa = (int) (a / n);
                if (a == 0) {
                    out.setRGB(x, y, 0);
                    continue;
                }
                // почти прозрачное делаем полностью прозрачным: на телефоне
                // полупрозрачные края превращаются в «грязь»
                if (oa < 40) {
                    out.setRGB(x, y, 0);
                    continue;
                }
                int or = (int) (r / a);
                int og = (int) (gg / a);
                int ob = (int) (b / a);
                int fa = oa > 200 ? 255 : oa;
                out.setRGB(x, y, (fa << 24) | (or << 16) | (og << 8) | ob);
            }
        }
        return out;
    }
}
