package games.factory;

import javax.microedition.lcdui.Graphics;
import javax.microedition.m3g.Appearance;
import javax.microedition.m3g.Background;
import javax.microedition.m3g.Camera;
import javax.microedition.m3g.Graphics3D;
import javax.microedition.m3g.PolygonMode;
import javax.microedition.m3g.Transform;
import javax.microedition.m3g.TriangleStripArray;
import javax.microedition.m3g.VertexArray;
import javax.microedition.m3g.VertexBuffer;

/**
 * 3D-вид через M3G (JSR-184). Сцена та же, что у своего растеризатора: View3D обходит клетки и
 * вместо рисования складывает грани в массивы (позиции short, цвета byte, свет уже «запечён» в
 * цвет грани). Здесь они уходят в VertexArray и рисуются одним render() с z-буфером; освещения
 * M3G нет (Appearance без Material - берутся цвета вершин).
 *
 * Класс создаётся только через Class.forName после проверки, что javax.microedition.m3g.Graphics3D
 * есть: в телефоне без M3G он никогда не загрузится.
 */
public final class M3gView implements Scene3D {
    /** Наибольшее число четырёхугольников в кадре (дальний зум, плотный цех - около 900). */
    static final int MAXQ = 1400;

    private final Graphics3D g3d;
    private final Camera cam = new Camera();
    private final Transform camT = new Transform(), model = new Transform();
    private final Background bg = new Background();
    private final Appearance app = new Appearance();
    private final VertexArray pa, ca;
    private final VertexBuffer vb;
    private TriangleStripArray ib;
    private int ibQuads;
    /** Последний кадр: четырёхугольников. */
    int quads;

    public M3gView() {
        g3d = Graphics3D.getInstance();
        PolygonMode pm = new PolygonMode();
        pm.setCulling(PolygonMode.CULL_NONE);
        pm.setShading(PolygonMode.SHADE_FLAT);
        pm.setPerspectiveCorrectionEnable(false);
        app.setPolygonMode(pm);
        bg.setColor(0xFF000000 | View3D.FOG);
        pa = new VertexArray(MAXQ * 4, 3, 2);
        ca = new VertexArray(MAXQ * 4, 3, 1);
        vb = new VertexBuffer();
        vb.setPositions(pa, 1.0f, null);
        vb.setColors(ca);
    }

    public void draw(Graphics g, View3D v, World w, int tx, int ty, int x, int y, int cur) {
        v.collectScene(w, tx, ty, cur, MAXQ);
        int nq = v.cq;
        quads = nq;
        // число полос округляем до 64, хвост - вырожденные четырёхугольники в точке цели
        int cap = Math.min(MAXQ, Math.max(64, (nq + 63) / 64 * 64));
        for (int k = nq * 12; k < cap * 12; k++) {
            v.cpos[k] = 0;
            v.ccol[k] = 0;
        }
        pa.set(0, cap * 4, v.cpos);
        ca.set(0, cap * 4, v.ccol);
        if (ib == null || ibQuads != cap) {
            int[] lens = new int[cap];
            for (int k = 0; k < cap; k++) {
                lens[k] = 4;
            }
            ib = new TriangleStripArray(0, lens);
            ibQuads = cap;
        }
        // камера: та же, что у своего растеризатора; центр проекции - середина окна
        int cy = v.centerY();
        int vh = v.h;
        float yawDeg = v.yaw * 360f / View3D.ANG, pitchDeg = v.pitch * 360f / View3D.ANG;
        cam.setPerspective(fovy(cy), (float) v.w / vh, 16f, 3000f);
        camT.setIdentity();
        camT.postTranslate(v.ex, v.ey, v.ez);
        camT.postRotate(-yawDeg, 0f, 1f, 0f);
        camT.postRotate(-pitchDeg, 1f, 0f, 0f);
        model.setIdentity();
        g.setClip(x, y, v.w, v.h);
        try {
            g3d.bindTarget(g, true, 0);
            g3d.setViewport(x, y, v.w, vh);
            g3d.clear(bg);
            g3d.setCamera(cam, camT);
            g3d.render(vb, ib, app, model);
        } finally {
            g3d.releaseTarget();
        }
    }

    /** Угол обзора по вертикали в градусах: tan(f/2) = cy / FOCAL. В CLDC нет atan - ищем делением пополам. */
    private static float fovy(int cy) {
        double want = (double) cy / View3D.FOCAL;
        double lo = 1, hi = 170;
        for (int k = 0; k < 30; k++) {
            double mid = (lo + hi) / 2;
            if (Math.tan(Math.toRadians(mid / 2)) < want) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return (float) lo;
    }
}
