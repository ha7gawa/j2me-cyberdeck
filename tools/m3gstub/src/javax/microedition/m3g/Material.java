// Заглушка JSR-184 только для компиляции: константы и подписи из javadoc M3G 1.1.
package javax.microedition.m3g;

public class Material extends Object3D {
    public static final int AMBIENT = 1024;
    public static final int DIFFUSE = 2048;
    public static final int EMISSIVE = 4096;
    public static final int SPECULAR = 8192;
    public Material() {}
    public void setColor(int target, int ARGB) { throw new RuntimeException("stub"); }
    public void setShininess(float shininess) { throw new RuntimeException("stub"); }
    public void setVertexColorTrackingEnable(boolean enable) { throw new RuntimeException("stub"); }
}
