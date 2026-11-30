package javax.microedition.lcdui;
/** Подмена для снимков на ПК. */
public abstract class Displayable {
    public void addCommand(Command c) { }
    public void setCommandListener(CommandListener l) { }
    public int getWidth() { return 128; }
    public int getHeight() { return 160; }
    public boolean isShown() { return false; }
}
