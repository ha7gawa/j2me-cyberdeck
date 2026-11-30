package sprav;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Трассировка на телефоне: Уиттед (тени и отражения), ray marching (поля расстояний),
 * path tracing (накопление проходов). Картинка проявляется построчно.
 * Влево/вправо - метод, 5 - заново, 0 - половинное разрешение (для первых двух).
 */
final class RtCanvas extends Canvas implements Runnable {

    private static final String[] NAMES = {"Лучи: тени и отражения", "Ray marching: поля расстояний",
        "Path tracing: накопление"};

    private final Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    private volatile boolean running = true;
    private volatile int mode;
    private volatile int gen;            // смена режима перезапускает расчёт
    private boolean half;
    private Raster ras;
    private int line;
    private int passes;
    private long startMs;
    private long lastFull;
    private String status = "";
    private final StringBuffer stats = new StringBuffer();

    RtCanvas() {
        new Thread(this).start();
    }

    void stop() {
        running = false;
        gen++;
        note();
        ResultLog.add("Графика: трассировка лучей", stats.length() > 0 ? stats.toString() : "не досчитано\n");
    }

    private void note() {
        if (lastFull > 0 || passes > 0) {
            stats.append(NAMES[mode]).append(ras != null ? " " + ras.w + "x" + ras.h : "").append(": ");
            if (mode == 2) {
                long dt = System.currentTimeMillis() - startMs;
                stats.append(passes).append(" проходов за ").append(dt).append(" мс, ")
                     .append(passes > 0 ? dt / passes : 0).append(" мс/проход\n");
            } else {
                stats.append("кадр за ").append(lastFull).append(" мс\n");
            }
        }
        lastFull = 0;
        passes = 0;
    }

    public void run() {
        while (running) {
            int g = gen;
            int m = mode;
            try {
                if (m == 2) {
                    pathTrace(g);
                } else {
                    trace(g, m);
                }
            } catch (Throwable e) {
                status = e.toString();
                repaint();
            }
            while (running && gen == g) {               // досчитали - ждём смены режима
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    // дальше
                }
            }
        }
    }

    private int viewH() {
        return getHeight() - 2 * font.getHeight() - 2;
    }

    private void trace(int g, int m) {
        int w = getWidth() / (half ? 2 : 1);
        int h = viewH() / (half ? 2 : 1);
        ras = new Raster(w, h);
        ras.clear(0);
        Rt rt = m == 0 ? Rt.demoScene() : new Rt(new int[0]);
        int[] ray = new int[6];
        startMs = System.currentTimeMillis();
        for (line = 0; line < h && gen == g; line++) {
            for (int x = 0; x < w; x++) {
                Rt.cameraRay(x, line, w, h, ray);
                ras.px[line * w + x] = m == 0 ? rt.whitted(ray, 0, ray, 3, 2) : rt.marchColor(ray);
            }
            long dt = System.currentTimeMillis() - startMs;
            status = (line + 1) + "/" + h + " строк, " + dt / 1000 + " с"
                    + (m == 1 ? ", шагов/пикс " + rt.marchSteps / ((line + 1) * w) : "");
            if ((line & 3) == 3 || line == h - 1) {
                repaint();
            }
        }
        if (gen == g) {
            lastFull = System.currentTimeMillis() - startMs;
            status = "готово за " + lastFull / 1000 + "," + lastFull % 1000 / 100 + " с; 5 - заново";
            repaint();
        }
    }

    private void pathTrace(int g) {
        int w = getWidth() / 2;
        int h = viewH() / 2;
        ras = new Raster(w, h);
        ras.clear(0);
        Rt rt = Rt.ptScene();
        int[] acc = new int[w * h * 3];
        int[] ray = new int[6];
        startMs = System.currentTimeMillis();
        passes = 0;
        while (gen == g && running) {
            rt.seed(passes * 7919 + 1);
            for (line = 0; line < h && gen == g; line++) {
                for (int x = 0; x < w; x++) {
                    Rt.cameraRay(x, line, w, h, ray);
                    rt.pathSample(ray, acc, (line * w + x) * 3, 3);
                }
            }
            if (gen != g) {
                break;
            }
            passes++;
            int n = w * h;
            for (int i = 0; i < n; i++) {
                ras.px[i] = Rt.tone(acc[3 * i] / passes) << 16 | Rt.tone(acc[3 * i + 1] / passes) << 8
                        | Rt.tone(acc[3 * i + 2] / passes);
            }
            long dt = System.currentTimeMillis() - startMs;
            status = passes + " проходов, " + dt / passes + " мс/проход";
            repaint();
        }
    }

    protected void paint(Graphics gr) {
        int w = getWidth();
        int h = getHeight();
        int vh = viewH();
        gr.setColor(0);
        gr.fillRect(0, 0, w, h);
        Raster r = ras;
        if (r != null) {
            if (r.w * 2 <= w) {                        // растянуть вдвое
                int[] row = new int[r.w * 2];
                for (int y = 0; y < r.h; y++) {
                    for (int x = 0; x < r.w; x++) {
                        row[2 * x] = row[2 * x + 1] = r.px[y * r.w + x];
                    }
                    gr.drawRGB(row, 0, r.w * 2, 0, 2 * y, r.w * 2, 1, false);
                    gr.drawRGB(row, 0, r.w * 2, 0, 2 * y + 1, r.w * 2, 1, false);
                }
            } else {
                gr.drawRGB(r.px, 0, r.w, 0, 0, r.w, r.h, false);
            }
        }
        gr.setFont(font);
        gr.setColor(0xFFFFFF);
        gr.drawString(NAMES[mode], 1, vh + 1, Graphics.TOP | Graphics.LEFT);
        gr.drawString(status, 1, vh + 1 + font.getHeight(), Graphics.TOP | Graphics.LEFT);
    }

    protected void keyPressed(int key) {
        int a = getGameAction(key);
        if (a == RIGHT || a == LEFT || key == KEY_NUM4 || key == KEY_NUM6) {
            note();
            mode = (mode + (a == LEFT || key == KEY_NUM4 ? 2 : 1)) % 3;
            gen++;
        } else if (key == KEY_NUM5 || a == FIRE) {
            note();
            gen++;
        } else if (key == KEY_NUM0) {
            note();
            half = !half;
            gen++;
        }
    }
}
