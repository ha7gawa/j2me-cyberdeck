// Заглушка JSR-184 только для компиляции: константы и подписи из javadoc M3G 1.1.
package javax.microedition.m3g;

public class Light extends Node {
    public static final int AMBIENT = 128;
    public static final int DIRECTIONAL = 129;
    public static final int OMNI = 130;
    public static final int SPOT = 131;
    public Light() {}
    public void setMode(int mode) { throw new RuntimeException("stub"); }
    public void setColor(int rgb) { throw new RuntimeException("stub"); }
    public void setIntensity(float intensity) { throw new RuntimeException("stub"); }
}
