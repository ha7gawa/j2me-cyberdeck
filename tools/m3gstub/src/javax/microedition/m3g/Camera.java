// Заглушка JSR-184 только для компиляции: константы и подписи из javadoc M3G 1.1.
package javax.microedition.m3g;

public class Camera extends Node {
    public static final int GENERIC = 48;
    public static final int PARALLEL = 49;
    public static final int PERSPECTIVE = 50;
    public Camera() {}
    public void setPerspective(float fovy, float aspectRatio, float near, float far) { throw new RuntimeException("stub"); }
}
