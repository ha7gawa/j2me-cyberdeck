package javax.microedition.lcdui;
import java.awt.image.BufferedImage;
/** Подмена Font на Tahoma: мелкий 10 px, средний 12 px. */
public final class Font {
    public static final int FACE_SYSTEM = 0, FACE_MONOSPACE = 32, FACE_PROPORTIONAL = 64;
    public static final int STYLE_PLAIN = 0, STYLE_BOLD = 1, STYLE_ITALIC = 2, STYLE_UNDERLINED = 4;
    public static final int SIZE_SMALL = 8, SIZE_MEDIUM = 0, SIZE_LARGE = 16;
    final java.awt.Font awt;
    final java.awt.FontMetrics fm;
    private Font(java.awt.Font f) {
        awt = f;
        java.awt.Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics();
        fm = g.getFontMetrics(f);
    }
    public static Font getFont(int face, int style, int size) {
        int px = size == SIZE_SMALL ? 10 : size == SIZE_LARGE ? 14 : 12;
        try {
            java.awt.Font base = java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT,
                new java.io.File((style & STYLE_BOLD) != 0 ? "C:/Windows/Fonts/tahomabd.ttf" : "C:/Windows/Fonts/tahoma.ttf"));
            Font f = new Font(base.deriveFont((float) px));
            f.face = face;
            f.style = style;
            f.size = size;
            return f;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
    private int face, style, size;
    public int getFace() { return face; }
    public int getStyle() { return style; }
    public int getSize() { return size; }
    public static Font getDefaultFont() { return getFont(0, 0, SIZE_MEDIUM); }
    public int getHeight() { return fm.getHeight(); }
    public int getBaselinePosition() { return fm.getAscent(); }
    public int stringWidth(String s) { return fm.stringWidth(s); }
    public int charWidth(char c) { return fm.charWidth(c); }
}
