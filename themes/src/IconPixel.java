import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Пиксельные значки в стиле обоев «Северное сияние» для экрана 65K.
 * Символ рисуется в 4 раза крупнее тремя «классами» цвета (заливка, контур,
 * акцент), затем каждый пиксель итогового значка получает один класс без
 * смешивания (чёткие края). Дальше класс раскрашивается палитрой стиля.
 *
 * Стили: A контур, B окно в небо, C символ из сияния, D свечение.
 */
public class IconPixel {

    static final int NONE = 0;
    static final int FILL = 1;
    static final int LINE = 2;
    static final int ACC = 3;

    static final Color CF = new Color(0xff0000);
    static final Color CL = new Color(0x00ff00);
    static final Color CA = new Color(0x0000ff);

    // палитра сияния (та же, что на обоях)
    static final int MINT_HI = 0x6ff2c2;
    static final int MINT = 0x34c39c;
    static final int TEAL = 0x24808a;
    static final int DEEP = 0x1e527a;
    static final int SKY_TOP = 0x060b16;
    static final int SKY_BOT = 0x132544;
    static final int ICE = 0xd8ecff;
    static final int STAR = 0xffffff;

    /** Классы пикселей значка w x h. */
    static int[][] classes(String id, int w, int h) {
        int k = 4;
        BufferedImage big = new BufferedImage(w * k, h * k, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        double s = Math.min(w, h) * k / 26.0;
        g.translate((w * k - 24 * s) / 2, (h * k - 24 * s) / 2);
        g.scale(s, s);
        g.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Color[] save = {IconSet.LINE, IconSet.MINT, IconSet.FILL};
        IconSet.LINE = CL;
        IconSet.MINT = CA;
        IconSet.FILL = CF;
        IconSet.drawPublic(g, id);
        IconSet.LINE = save[0];
        IconSet.MINT = save[1];
        IconSet.FILL = save[2];
        g.dispose();
        int[][] out = new int[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int[] cnt = new int[4];
                for (int dy = 0; dy < k; dy++) {
                    for (int dx = 0; dx < k; dx++) {
                        int p = big.getRGB(x * k + dx, y * k + dy);
                        if ((p >>> 24) < 128) {
                            cnt[NONE]++;
                        } else if ((p & 0xffffff) == 0xff0000) {
                            cnt[FILL]++;
                        } else if ((p & 0xffffff) == 0x00ff00) {
                            cnt[LINE]++;
                        } else {
                            cnt[ACC]++;
                        }
                    }
                }
                // линии и акценты важнее заливки: достаточно 5 из 16 пикселей
                int c = NONE;
                if (cnt[ACC] >= 5 && cnt[ACC] >= cnt[LINE]) {
                    c = ACC;
                } else if (cnt[LINE] >= 5) {
                    c = LINE;
                } else if (cnt[ACC] >= 5) {
                    c = ACC;
                } else if (cnt[FILL] >= 8) {
                    c = FILL;
                }
                out[y][x] = c;
            }
        }
        return out;
    }

    static boolean near(int[][] c, int x, int y, int r) {
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                int yy = y + dy;
                int xx = x + dx;
                if (yy >= 0 && yy < c.length && xx >= 0 && xx < c[0].length && c[yy][xx] != NONE
                        && Math.abs(dx) + Math.abs(dy) <= r + (r > 1 ? 0 : 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    static int band(double t) {
        // t: 0 верх .. 1 низ; низ ярче, как у сияния
        if (t > 0.78) {
            return MINT_HI;
        }
        if (t > 0.52) {
            return MINT;
        }
        if (t > 0.28) {
            return TEAL;
        }
        return DEEP;
    }

    static int lerp(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** Значок в выбранном стиле, ARGB, сразу под 65K без дизеринга. */
    static BufferedImage icon(String id, int w, int h, char style) {
        int[][] c = classes(id, w, h);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        // рамка плитки для стиля B
        int side = Math.min(w, h) - 2;
        int tx = (w - side) / 2;
        int ty = (h - side) / 2;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int col = -1;
                int k = c[y][x];
                if (style == 'A') {
                    if (k == LINE) {
                        col = ICE;
                    } else if (k == ACC) {
                        col = MINT_HI;
                    } else if (k == FILL) {
                        col = 0x10294a;
                    }
                } else if (style == 'B') {
                    boolean inTile = x >= tx && x < tx + side && y >= ty && y < ty + side
                            && !corner(x - tx, y - ty, side, 4);
                    if (inTile) {
                        double t = (y - ty) / (double) side;
                        col = lerp(SKY_TOP, SKY_BOT, t);
                        // полоса сияния внизу плитки
                        double wave = 0.72 + 0.06 * Math.sin((x - tx) * 0.9);
                        if (t > wave) {
                            col = band((t - wave) / (1 - wave) * 0.8 + 0.2);
                        }
                        boolean edge = x == tx || x == tx + side - 1 || y == ty || y == ty + side - 1
                                || corner(x - tx, y - ty, side, 5) && !corner(x - tx, y - ty, side, 4);
                        if (edge) {
                            col = 0x2c5ea8;
                        }
                        if (x - tx == side - 6 && y - ty == 4) {
                            col = STAR;
                        }
                    }
                    if (k == LINE) {
                        col = STAR;
                    } else if (k == ACC) {
                        col = MINT_HI;
                    } else if (k == FILL && inTile) {
                        col = 0x16345e;
                    }
                } else if (style == 'C') {
                    if (k != NONE) {
                        double t = y / (double) (h - 1);
                        col = k == FILL ? 0x0e2240 : band(t);
                        if (k == ACC) {
                            col = MINT_HI;
                        }
                    } else if (near(c, x, y, 1)) {
                        col = 0x03060d; // тёмная обводка для контраста
                    }
                } else {
                    // D: свечение
                    if (k == LINE) {
                        col = MINT_HI;
                    } else if (k == ACC) {
                        col = 0xeafff6;
                    } else if (k == FILL) {
                        col = 0x0b2236;
                    } else if (near(c, x, y, 1)) {
                        col = TEAL;
                    } else if (near(c, x, y, 2)) {
                        col = DEEP;
                    }
                }
                if (col >= 0) {
                    int r = (col >> 16) & 0xF8;
                    int g = (col >> 8) & 0xFC;
                    int b = col & 0xF8;
                    img.setRGB(x, y, 0xFF000000 | (r << 16) | (g << 8) | b);
                }
            }
        }
        return img;
    }

    /** Пиксель вне скруглённого угла радиуса r. */
    static boolean corner(int x, int y, int side, int r) {
        int cx = x < r ? r : (x >= side - r ? side - r - 1 : x);
        int cy = y < r ? r : (y >= side - r ? side - r - 1 : y);
        int dx = x - cx;
        int dy = y - cy;
        return dx * dx + dy * dy > r * r;
    }

    // ------------------------------------------------------------ превью

    static BufferedImage menu(char style) {
        BufferedImage img = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.drawImage(AuroraV2.menuBg(), 0, 0, null);
        g.setColor(new Color(0x8fc4ff));
        g.setFont(new Font("Arial", Font.BOLD, 10));
        g.drawString("Галерея", 3, 11);
        g.setColor(new Color(0xe8eef8));
        g.drawString("10:05", 98, 11);
        BufferedImage hl = Lcd565.apply(NthBuild.highlight(40, 32, 8), true);
        for (int i = 0; i < 9; i++) {
            int x = 4 + (i % 3) * 41;
            int y = 18 + (i / 3) * 40;
            if (i == 4) {
                g.drawImage(hl, x - 1, y, null);
            }
            g.drawImage(icon(IconSet.IDS[i], 40, 32, style), x - 1, y, null);
        }
        g.setColor(new Color(0x0a101c));
        g.fillRect(0, 145, 128, 15);
        g.setColor(new Color(0xc8d6ec));
        g.drawString("Функц.", 3, 156);
        g.drawString("Выбрать", 44, 156);
        g.drawString("Выйти", 97, 156);
        g.dispose();
        return img;
    }

    public static void main(String[] args) throws Exception {
        NthBuild.HL = new Color(0x1f5cc0);
        NthBuild.HL2 = new Color(0x3a7ae0);
        NthBuild.HL_EDGE = new Color(0x9fd0ff);
        AuroraV2.DARK_MENU = true;
        char[] styles = {'A', 'B', 'C', 'D'};
        String[] names = {"A. Пиксельный контур", "B. Окно в небо", "C. Символ из сияния",
            "D. Свечение"};
        int k = 3;
        BufferedImage sheet = new BufferedImage((128 * k + 16) * 4 + 10, 160 * k + 50,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x2b2b2b));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("Arial", Font.BOLD, 18));
        g.setColor(Color.WHITE);
        for (int i = 0; i < 4; i++) {
            int x = 10 + i * (128 * k + 16);
            g.drawString(names[i], x, 30);
            g.drawImage(AuroraV2.scale(menu(styles[i]), k), x, 40, null);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(args[0]));
        System.out.println("written " + args[0]);
    }
}
