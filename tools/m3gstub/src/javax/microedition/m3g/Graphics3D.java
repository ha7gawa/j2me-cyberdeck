// Заглушка JSR-184 только для компиляции: константы и подписи из javadoc M3G 1.1.
package javax.microedition.m3g;

public class Graphics3D {
    public static final int ANTIALIAS = 2;
    public static final int DITHER = 4;
    public static final int TRUE_COLOR = 8;
    public static final int OVERWRITE = 16;
    private Graphics3D() {}
    public static Graphics3D getInstance() { throw new RuntimeException("stub"); }
    public static java.util.Hashtable getProperties() { throw new RuntimeException("stub"); }
    public void bindTarget(Object target) { throw new RuntimeException("stub"); }
    public void bindTarget(Object target, boolean depthBuffer, int hints) { throw new RuntimeException("stub"); }
    public void releaseTarget() { throw new RuntimeException("stub"); }
    public void clear(Background background) { throw new RuntimeException("stub"); }
    public void setCamera(Camera camera, Transform transform) { throw new RuntimeException("stub"); }
    public void resetLights() { throw new RuntimeException("stub"); }
    public int addLight(Light light, Transform transform) { throw new RuntimeException("stub"); }
    public void setViewport(int x, int y, int width, int height) { throw new RuntimeException("stub"); }
    public void render(VertexBuffer vertices, IndexBuffer triangles, Appearance appearance, Transform transform) { throw new RuntimeException("stub"); }
}
