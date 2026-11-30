package javax.microedition.lcdui;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
/** Подмена Graphics: рисует в картинку без сглаживания, цвета приводятся к RGB565 (экран 65K). */
public class Graphics {
    public static final int HCENTER = 1, VCENTER = 2, LEFT = 4, RIGHT = 8, TOP = 16, BOTTOM = 32, BASELINE = 64;
    final java.awt.Graphics2D g;
    final BufferedImage target;
    Font font = Font.getFont(0, 0, Font.SIZE_MEDIUM);
    public Graphics(BufferedImage im) {
        g = im.createGraphics();
        target = im;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
    }
    public void setColor(int c) {
        color = c & 0xFFFFFF;
        int r = (c >> 19) & 31, gg = (c >> 10) & 63, b = (c >> 3) & 31;
        g.setColor(new java.awt.Color(r << 3 | r >> 2, gg << 2 | gg >> 4, b << 3 | b >> 2));
    }
    public void setColor(int r, int gg, int b) { setColor(r << 16 | gg << 8 | b); }
    public void setFont(Font f) { font = f; g.setFont(f.awt); }
    private int color;
    public int getColor() { return color; }
    public void fillArc(int x, int y, int w, int h, int s, int a) { g.fillArc(x, y, w, h, s, a); }
    public void drawArc(int x, int y, int w, int h, int s, int a) { g.drawArc(x, y, w, h, s, a); }
    public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3) {
        g.fillPolygon(new int[] {x1, x2, x3}, new int[] {y1, y2, y3}, 3);
    }
    public int getClipX() { java.awt.Rectangle r = g.getClipBounds(); return r == null ? 0 : r.x; }
    public int getClipY() { java.awt.Rectangle r = g.getClipBounds(); return r == null ? 0 : r.y; }
    public int getClipWidth() { java.awt.Rectangle r = g.getClipBounds(); return r == null ? target.getWidth() : r.width; }
    public int getClipHeight() { java.awt.Rectangle r = g.getClipBounds(); return r == null ? target.getHeight() : r.height; }
    /** Картинка с якорем; прозрачные пиксели (альфа 0) не рисуются. */
    public void drawImage(Image img, int x, int y, int anchor) {
        int w = img.getWidth(), h = img.getHeight();
        if ((anchor & HCENTER) != 0) x -= w / 2; else if ((anchor & RIGHT) != 0) x -= w;
        if ((anchor & VCENTER) != 0) y -= h / 2; else if ((anchor & BOTTOM) != 0) y -= h;
        g.drawImage(img.im, x, y, null);
    }
    public void drawChar(char c, int x, int y, int anchor) { drawString(String.valueOf(c), x, y, anchor); }
    public void drawChars(char[] d, int off, int len, int x, int y, int anchor) {
        drawString(new String(d, off, len), x, y, anchor);
    }
    public void drawSubstring(String s, int off, int len, int x, int y, int anchor) {
        drawString(s.substring(off, off + len), x, y, anchor);
    }
    public void translate(int x, int y) { g.translate(x, y); tx += x; ty += y; }
    private int tx, ty;
    public int getTranslateX() { return tx; }
    public int getTranslateY() { return ty; }
    public Font getFont() { return font; }
    public void fillRect(int x, int y, int w, int h) { g.fillRect(x, y, w, h); }
    public void drawRect(int x, int y, int w, int h) { g.drawRect(x, y, w, h); }
    public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) { g.fillRoundRect(x, y, w, h, aw, ah); }
    public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) { g.drawRoundRect(x, y, w, h, aw, ah); }
    public void drawLine(int x1, int y1, int x2, int y2) { g.drawLine(x1, y1, x2, y2); }
    public void setClip(int x, int y, int w, int h) { g.setClip(x, y, w, h); }
    public void clipRect(int x, int y, int w, int h) { g.clipRect(x, y, w, h); }
    public void drawString(String s, int x, int y, int anchor) {
        g.setFont(font.awt);
        int w = font.stringWidth(s);
        if ((anchor & RIGHT) != 0) x -= w; else if ((anchor & HCENTER) != 0) x -= w / 2;
        if ((anchor & BOTTOM) != 0) y -= font.getHeight(); else if ((anchor & BASELINE) != 0) y -= font.fm.getAscent();
        g.drawString(s, x, y + font.fm.getAscent());
    }
    /** Только повороты Sprite: 5 - на 90 по часовой, 6 - на 270, 0 - без поворота. */
    public void drawRegion(Image src, int sx, int sy, int w, int h, int t, int dx, int dy, int anchor) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = src.im.getRGB(sx + x, sy + y);
                int tx, ty;
                if (t == 5) { tx = h - 1 - y; ty = x; }
                else if (t == 6) { tx = y; ty = w - 1 - x; }
                else { tx = x; ty = y; }
                target.setRGB(dx + tx, dy + ty, c);
            }
        }
    }
    public void drawRGB(int[] rgb, int off, int scan, int x, int y, int w, int h, boolean alpha) {
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                int c = rgb[off + j * scan + i];
                int r = (c >> 19) & 31, gg = (c >> 10) & 63, b = (c >> 3) & 31;
                target.setRGB(x + i, y + j, (r << 3 | r >> 2) << 16 | (gg << 2 | gg >> 4) << 8 | (b << 3 | b >> 2));
            }
        }
    }
}
