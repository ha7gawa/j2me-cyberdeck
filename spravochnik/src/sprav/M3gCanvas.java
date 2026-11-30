package sprav;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.m3g.Appearance;
import javax.microedition.m3g.Background;
import javax.microedition.m3g.Camera;
import javax.microedition.m3g.Graphics3D;
import javax.microedition.m3g.Light;
import javax.microedition.m3g.Material;
import javax.microedition.m3g.PolygonMode;
import javax.microedition.m3g.Transform;
import javax.microedition.m3g.TriangleStripArray;
import javax.microedition.m3g.VertexArray;
import javax.microedition.m3g.VertexBuffer;

/**
 * Тот же тор, что в «Графика: 3D», но через M3G (JSR-184): конвейер в родном коде телефона.
 * Немедленный режим: вершины, индексы, внешний вид, камера и свет задаются каждый кадр.
 * Класс загружается только через Class.forName, если M3G есть, - иначе справочник не упадёт.
 * Влево/вправо - отбраковка (задние / никакие), вверх/вниз - число сегментов тора, 5 - пауза.
 */
public final class M3gCanvas extends Canvas implements Runnable {

    private Graphics3D g3d;
    private VertexBuffer vb;
    private TriangleStripArray ib;
    private Appearance app;
    private PolygonMode pm;
    private final Camera cam = new Camera();
    private final Light light = new Light();
    private final Light amb = new Light();
    private final Background bg = new Background();
    private final Transform camT = new Transform();
    private final Transform lightT = new Transform();
    private final Transform model = new Transform();
    private final Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);

    private volatile boolean running = true;
    private volatile boolean paused;
    private boolean cullBack = true;
    private int seg = 16;
    private int tris;
    private int angle;
    private long frames;
    private long renderMs;
    private long t0;
    private String error;
    private final StringBuffer stats = new StringBuffer();

    public M3gCanvas() {
        try {
            g3d = Graphics3D.getInstance();
            build();
            bg.setColor(0x101830);
            light.setMode(Light.DIRECTIONAL);
            light.setColor(0xFFFFFF);
            light.setIntensity(1.0f);
            lightT.postRotate(-35f, 1f, 1f, 0f);        // свет сверху-слева, на предмет
            amb.setMode(Light.AMBIENT);
            amb.setColor(0x404040);
        } catch (Throwable e) {
            error = e.toString();
        }
        new Thread(this).start();
    }

    /** Сетка тора из Mesh: позиции short (16.16 -> 4.12, масштаб 1/4096), нормали byte. */
    private void build() {
        Mesh m = Mesh.torus(seg, seg * 10 / 16, Fx.ONE, Fx.ONE * 4 / 10);
        short[] pos = new short[m.v.length];
        byte[] nrm = new byte[m.v.length];
        for (int i = 0; i < pos.length; i++) {
            pos[i] = (short) (m.v[i] >> 4);
            int n = m.vn[i] >> 9;                       // 65536 -> 128
            nrm[i] = (byte) (n > 127 ? 127 : n < -127 ? -127 : n);
        }
        VertexArray pa = new VertexArray(m.nv, 3, 2);
        pa.set(0, m.nv, pos);
        VertexArray na = new VertexArray(m.nv, 3, 1);
        na.set(0, m.nv, nrm);
        vb = new VertexBuffer();
        vb.setPositions(pa, 1.0f / 4096, null);
        vb.setNormals(na);
        tris = m.f.length / 3;
        int[] lens = new int[tris];
        for (int i = 0; i < tris; i++) {
            lens[i] = 3;                                // каждый треугольник - полоса из 3 вершин
        }
        ib = new TriangleStripArray(m.f, lens);
        Material mat = new Material();
        mat.setColor(Material.DIFFUSE, 0xFFD08030);
        mat.setColor(Material.AMBIENT, 0xFFD08030);
        mat.setColor(Material.SPECULAR, 0xFFFFFFFF);
        mat.setShininess(20f);
        pm = new PolygonMode();
        pm.setShading(PolygonMode.SHADE_SMOOTH);
        pm.setCulling(cullBack ? PolygonMode.CULL_BACK : PolygonMode.CULL_NONE);
        app = new Appearance();
        app.setMaterial(mat);
        app.setPolygonMode(pm);
    }

    void stop() {
        running = false;
        note();
        ResultLog.add("Графика: 3D через M3G", stats.length() > 0 ? stats.toString()
                : (error != null ? "ошибка: " + error : "кадров нет") + "\n");
    }

    private void note() {
        if (frames > 0) {
            long dt = System.currentTimeMillis() - t0;
            stats.append("тор ").append(tris).append(" треуг., отбраковка ")
                 .append(cullBack ? "задних" : "нет").append(": кадров ").append(frames).append(", ")
                 .append(dt > 0 ? frames * 10000 / dt / 10.0 : 0).append(" к/с, render ")
                 .append(renderMs / frames).append(" мс; версия M3G ")
                 .append(System.getProperty("microedition.m3g.version")).append('\n');
        }
        frames = 0;
        renderMs = 0;
        t0 = System.currentTimeMillis();
    }

    public void run() {
        t0 = System.currentTimeMillis();
        while (running) {
            if (!paused && error == null) {
                angle += 3;
                repaint();
                serviceRepaints();
            }
            try {
                Thread.sleep(paused ? 100 : 1);
            } catch (InterruptedException e) {
                // дальше
            }
        }
    }

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        int vh = h - font.getHeight() - 2;
        g.setFont(font);
        if (error == null) {
            long a = System.currentTimeMillis();
            try {
                g.setClip(0, 0, w, vh);
                g3d.bindTarget(g, true, 0);
                g3d.setViewport(0, 0, w, vh);
                g3d.clear(bg);
                cam.setPerspective(50f, (float) w / vh, 0.5f, 20f);
                g3d.setCamera(cam, camT);
                g3d.resetLights();
                g3d.addLight(light, lightT);
                g3d.addLight(amb, null);
                model.setIdentity();
                model.postTranslate(0f, 0f, -4f);       // в M3G камера смотрит вдоль -z
                model.postRotate(angle, 1f, 0f, 0f);
                model.postRotate(angle * 2 / 3f, 0f, 1f, 0f);
                g3d.render(vb, ib, app, model);
            } catch (Throwable e) {
                error = e.toString();
            } finally {
                try {
                    g3d.releaseTarget();
                } catch (Throwable e) {
                    // цель уже свободна
                }
            }
            renderMs += System.currentTimeMillis() - a;
            frames++;
            g.setClip(0, 0, w, h);
        }
        g.setColor(0x000000);
        g.fillRect(0, vh, w, h - vh);
        g.setColor(0xFFFFFF);
        if (error != null) {
            g.fillRect(0, 0, w, vh);
            g.setColor(0x000000);
            g.drawString("M3G: " + error, 1, 1, Graphics.TOP | Graphics.LEFT);
            g.setColor(0xFFFFFF);
        }
        long dt = System.currentTimeMillis() - t0;
        g.drawString((dt > 0 ? frames * 1000 / dt : 0) + " к/с M3G, " + tris + " тр."
                + (cullBack ? "" : ", без отбр."), 1, vh + 1, Graphics.TOP | Graphics.LEFT);
    }

    protected void keyPressed(int key) {
        int a = getGameAction(key);
        if (a == LEFT || a == RIGHT || key == KEY_NUM4 || key == KEY_NUM6) {
            note();
            cullBack = !cullBack;
            if (pm != null) {
                pm.setCulling(cullBack ? PolygonMode.CULL_BACK : PolygonMode.CULL_NONE);
            }
        } else if (a == UP || a == DOWN || key == KEY_NUM2 || key == KEY_NUM8) {
            note();
            seg = (a == UP || key == KEY_NUM2) ? Math.min(48, seg + 8) : Math.max(8, seg - 8);
            try {
                build();
            } catch (Throwable e) {
                error = e.toString();
            }
        } else if (key == KEY_NUM5 || a == FIRE) {
            paused = !paused;
        }
    }
}
