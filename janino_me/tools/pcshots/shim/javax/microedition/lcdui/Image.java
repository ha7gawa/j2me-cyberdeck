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
    public int getWidth() { return im.getWidth(); }
    public int getHeight() { return im.getHeight(); }
    public void getRGB(int[] rgb, int off, int scan, int x, int y, int w, int h) {
        im.getRGB(x, y, w, h, rgb, off, scan);
    }
}
