package javax.microedition.lcdui;
/** Подмена Canvas: экран 128x160, коды клавиш как у Nokia S40. */
public abstract class Canvas extends Displayable {
    public static final int UP = 1, DOWN = 6, LEFT = 2, RIGHT = 5, FIRE = 8, GAME_A = 9, GAME_B = 10, GAME_C = 11, GAME_D = 12;
    public static final int KEY_NUM0 = 48, KEY_NUM1 = 49, KEY_NUM2 = 50, KEY_NUM3 = 51, KEY_NUM4 = 52, KEY_NUM5 = 53,
        KEY_NUM6 = 54, KEY_NUM7 = 55, KEY_NUM8 = 56, KEY_NUM9 = 57, KEY_STAR = 42, KEY_POUND = 35;
    protected Canvas() { }
    public void setFullScreenMode(boolean f) { }
    public int getGameAction(int code) {
        switch (code) {
            case -1: case KEY_NUM2: return UP;
            case -2: case KEY_NUM8: return DOWN;
            case -3: case KEY_NUM4: return LEFT;
            case -4: case KEY_NUM6: return RIGHT;
            case -5: case KEY_NUM5: return FIRE;
            default: return 0;
        }
    }
    public final void repaint() { }
    public final void serviceRepaints() { }
    public boolean hasRepeatEvents() { return true; }
    public boolean hasPointerEvents() { return false; }
    public boolean isDoubleBuffered() { return true; }
    public void release(int code) { keyReleased(code); }
    protected void keyReleased(int code) { }
    public void repeat(int code) { keyRepeated(code); }
    public final void repaint(int x, int y, int w, int h) { }
    protected void showNotify() { }
    protected void hideNotify() { }
    protected void keyPressed(int code) { }
    protected void keyRepeated(int code) { }
    protected abstract void paint(Graphics g);
    public void paintTo(Graphics g) { paint(g); }
    public void press(int code) { keyPressed(code); }
}
