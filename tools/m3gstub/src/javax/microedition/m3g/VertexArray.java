// Заглушка JSR-184 только для компиляции: константы и подписи из javadoc M3G 1.1.
package javax.microedition.m3g;

public class VertexArray extends Object3D {
    public VertexArray(int numVertices, int numComponents, int componentSize) {}
    public void set(int firstVertex, int numVertices, short[] values) { throw new RuntimeException("stub"); }
    public void set(int firstVertex, int numVertices, byte[] values) { throw new RuntimeException("stub"); }
}
