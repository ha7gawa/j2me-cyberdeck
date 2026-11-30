package javax.microedition.lcdui;
/** Подмена TextBox: как у Nokia 3109 - не больше 5000 символов. */
public class TextBox extends Displayable {
    private final int max;
    private String text;
    public TextBox(String title, String text, int maxSize, int constraints) {
        max = Math.min(maxSize, 5000);
        setString(text);
    }
    public int getMaxSize() { return max; }
    public void setString(String s) {
        if (s != null && s.length() > max) throw new IllegalArgumentException("больше " + max);
        text = s == null ? "" : s;
    }
    public String getString() { return text; }
}
