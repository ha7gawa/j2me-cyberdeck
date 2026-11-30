package sprav;
public class NoiseSnap {
    public static void main(String[] a) throws Exception {
        int w = 128, h = 128;
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w * 5, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int m = 0; m < 5; m++) {
            int step = 4 * Fx.ONE / w;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                img.setRGB(m * w + x, y, NoiseCanvas.color(m, x * step, y * step, step));
        }
        javax.imageio.ImageIO.write(img, "png", new java.io.File(a[0], "noise_sheet.png"));
    }
}
