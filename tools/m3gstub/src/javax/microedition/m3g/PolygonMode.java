// Заглушка JSR-184 только для компиляции: константы и подписи из javadoc M3G 1.1.
package javax.microedition.m3g;

public class PolygonMode extends Object3D {
    public static final int CULL_BACK = 160;
    public static final int CULL_FRONT = 161;
    public static final int CULL_NONE = 162;
    public static final int SHADE_FLAT = 164;
    public static final int SHADE_SMOOTH = 165;
    public static final int WINDING_CCW = 168;
    public static final int WINDING_CW = 169;
    public PolygonMode() {}
    public void setCulling(int mode) { throw new RuntimeException("stub"); }
    public void setShading(int mode) { throw new RuntimeException("stub"); }
    public void setWinding(int mode) { throw new RuntimeException("stub"); }
    public void setPerspectiveCorrectionEnable(boolean enable) { throw new RuntimeException("stub"); }
}
