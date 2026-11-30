package javax.microedition.media.control;

/** Заглушка JSR-135 для компиляции: показ видео на Canvas. */
public interface VideoControl extends GUIControl {
    int USE_DIRECT_VIDEO = 1;
    Object initDisplayMode(int mode, Object arg);
    void setDisplayLocation(int x, int y);
    int getDisplayX();
    int getDisplayY();
    void setVisible(boolean visible);
    void setDisplaySize(int width, int height) throws javax.microedition.media.MediaException;
    void setDisplayFullScreen(boolean fullScreenMode) throws javax.microedition.media.MediaException;
    int getSourceWidth();
    int getSourceHeight();
    int getDisplayWidth();
    int getDisplayHeight();
    byte[] getSnapshot(String imageType) throws javax.microedition.media.MediaException;
}
