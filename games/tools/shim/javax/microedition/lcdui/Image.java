package javax.microedition.lcdui;
import java.awt.image.BufferedImage;
/** Подмена Image: изменяемая картинка в памяти. */
public class Image {
    final BufferedImage im;
    private Image(BufferedImage im) { this.im = im; }
    public static Image createImage(int w, int h) {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = b.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, w, h);
        return new Image(b);
    }
    public Graphics getGraphics() { return new Graphics(im); }
    /** Картинка из пикселей 0xAARRGGBB (alpha - учитывать прозрачность). */
    public static Image createRGBImage(int[] rgb, int w, int h, boolean alpha) {
        BufferedImage b = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = rgb[y * w + x];
                b.setRGB(x, y, alpha ? c : (c | 0xFF000000));
            }
        }
        return new Image(b);
    }
    public static Image createImage(Image src) { return src; }
    public boolean isMutable() { return true; }
    public int getWidth() { return im.getWidth(); }
    public int getHeight() { return im.getHeight(); }
    public void getRGB(int[] rgb, int off, int scan, int x, int y, int w, int h) {
        im.getRGB(x, y, w, h, rgb, off, scan);
    }
}
