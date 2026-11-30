import java.awt.image.BufferedImage;

/**
 * Подготовка картинок под экран 65K цветов (RGB565): упорядоченный дизеринг
 * Байера 4x4 и округление каналов до 5/6/5 бит. Телефону после этого нечего
 * огрублять, и он показывает картинку без полос и «каши».
 */
public final class Lcd565 {

    private static final int[][] BAYER = {
        {0, 8, 2, 10},
        {12, 4, 14, 6},
        {3, 11, 1, 9},
        {15, 7, 13, 5}};

    private Lcd565() {
    }

    private static int q(int v, int bits, int threshold) {
        int levels = (1 << bits) - 1;
        double step = 255.0 / levels;
        double t = (threshold + 0.5) / 16.0 - 0.5; // -0.5 .. 0.5
        int k = (int) Math.floor(v / step + 0.5 + t * 0.9);
        if (k < 0) {
            k = 0;
        }
        if (k > levels) {
            k = levels;
        }
        return (int) Math.round(k * step);
    }

    /** Копия картинки, сведённая к RGB565 с дизерингом; альфа сохраняется. */
    public static BufferedImage apply(BufferedImage src, boolean dither) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage out = new BufferedImage(w, h, src.getColorModel().hasAlpha()
                ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = src.getRGB(x, y);
                int a = (p >>> 24);
                int t = dither ? BAYER[y & 3][x & 3] : 8;
                int r = q((p >> 16) & 255, 5, t);
                int g = q((p >> 8) & 255, 6, t);
                int b = q(p & 255, 5, t);
                out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return out;
    }

    /** Имитация экрана телефона без дизеринга: просто отбрасывание битов. */
    public static BufferedImage truncate(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = src.getRGB(x, y);
                int r = (p >> 16) & 0xF8;
                int g = (p >> 8) & 0xFC;
                int b = p & 0xF8;
                out.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        return out;
    }
}
