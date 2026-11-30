package sprav;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Живые демонстрации раздела «Графика». Всё рисуется своим растеризатором в массив
 * пикселей и выводится одним drawRGB, кроме спрайтов (там - drawImage).
 * Влево/вправо - режим, вверх/вниз - параметр, 5 - пауза, 0 - половинное разрешение (3D).
 */
final class GfxCanvas extends Canvas implements Runnable {

    static final int COLOR = 0;
    static final int LINES = 1;
    static final int SPRITES = 2;
    static final int THREE_D = 3;

    private static final String[][] SUB = {
        {"Цвет: оттенок и яркость", "Цвет: смешивание (альфа)", "8 цветов: порог",
            "8 цветов: Байер 4x4", "8 цветов: Флойд-Стейнберг"},
        {"Линия Брезенхэма", "Линия Ву (сглаженная)", "Окружность (средняя точка)",
            "Заливка многоугольника", "Заливка области"},
        {"Спрайты"},
        {"Каркас: куб", "Каркас: тор", "Тор: плоская заливка", "Тор: Гуро + z-буфер",
            "Куб: текстура аффинно", "Куб: текстура с перспективой"},
    };

    private final int demo;
    private int sub;
    private int param = 8;
    private volatile boolean running = true;
    private volatile boolean paused;
    private boolean half;
    private final Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);

    private Raster ras;
    private int frame;
    private long frames;
    private long workMs;
    private long t0;
    private String info = "";
    private final StringBuffer stats = new StringBuffer();

    // спрайты
    private Image ball;
    private int[] bx;
    private int[] by;
    private int[] bvx;
    private int[] bvy;
    private Mesh cube;
    private Mesh torus;

    GfxCanvas(int demo) {
        this.demo = demo;
        if (demo == SPRITES) {
            param = 16;
        }
        new Thread(this).start();
    }

    /** Выход: остановить поток и записать итоги в журнал инструментов. */
    void stop() {
        running = false;
        noteStats();
        ResultLog.add("Графика: " + SUB[demo][0], stats.toString());
    }

    private void noteStats() {
        if (frames > 0) {
            long dt = System.currentTimeMillis() - t0;
            stats.append(SUB[demo][sub]).append(half ? " (1/2)" : "").append(", параметр ").append(param)
                 .append(": кадров ").append(frames).append(", ")
                 .append(dt > 0 ? frames * 10000 / dt / 10.0 : 0).append(" к/с, расчёт кадра ")
                 .append(workMs / frames).append(" мс; ").append(info).append('\n');
        }
        frames = 0;
        workMs = 0;
        t0 = System.currentTimeMillis();
    }

    private int viewH() {
        return getHeight() - font.getHeight() - 2;
    }

    public void run() {
        t0 = System.currentTimeMillis();
        boolean animated = demo != COLOR;
        int lastSub = -1;
        int lastParam = -1;
        while (running) {
            if (!paused && (animated || sub != lastSub || param != lastParam || ras == null)) {
                long a = System.currentTimeMillis();
                try {
                    step();
                } catch (Throwable e) {
                    info = e.toString();
                }
                workMs += System.currentTimeMillis() - a;
                frames++;
                frame++;
                lastSub = sub;
                lastParam = param;
                repaint();
                serviceRepaints();
            }
            try {
                Thread.sleep(animated ? (demo == LINES ? 120 : 1) : 50);
            } catch (InterruptedException e) {
                // дальше
            }
        }
    }

    private Raster raster(int w, int h) {
        if (ras == null || ras.w != w || ras.h != h) {
            ras = null;
            ras = new Raster(w, h);
        }
        return ras;
    }

    private void step() {
        int w = getWidth();
        int h = viewH();
        switch (demo) {
            case COLOR:
                colorDemo(raster(w, h));
                break;
            case LINES:
                linesDemo(w, h);
                break;
            case SPRITES:
                spritesStep(w, h);
                break;
            default:
                threeD(half ? raster(w / 2, h / 2) : raster(w, h));
                break;
        }
    }

    // ---------- цвет ----------

    /** Оттенок 0..1535, насыщенность и яркость 0..255 -> 0xRRGGBB (HSV целыми). */
    static int hsv(int hue, int s, int v) {
        int sector = hue / 256;
        int f = hue % 256;
        int p = v * (255 - s) / 255;
        int q = v * (255 - s * f / 255) / 255;
        int t = v * (255 - s * (255 - f) / 255) / 255;
        int r, g, b;
        switch (sector) {
            case 0: r = v; g = t; b = p; break;
            case 1: r = q; g = v; b = p; break;
            case 2: r = p; g = v; b = t; break;
            case 3: r = p; g = q; b = v; break;
            case 4: r = t; g = p; b = v; break;
            default: r = v; g = p; b = q; break;
        }
        return (r << 16) | (g << 8) | b;
    }

    /** Картинка для смешивания и сглаживания: радуга сверху, серый клин снизу. */
    private static int source(int x, int y, int w, int h) {
        if (y < h * 2 / 3) {
            return hsv(x * 1535 / Math.max(1, w - 1), 255, 255 - y * 200 / (h * 2 / 3));
        }
        int g = x * 255 / Math.max(1, w - 1);
        return (g << 16) | (g << 8) | g;
    }

    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    private void colorDemo(Raster r) {
        int w = r.w;
        int h = r.h;
        if (sub == 0) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    r.px[y * w + x] = hsv(x * 1535 / Math.max(1, w - 1), 255 - y * 255 / h, 255);
                }
            }
            info = "оттенок по x, насыщенность по y";
        } else if (sub == 1) {
            r.clear(0xFFFFFF);
            int rad = Math.min(w, h) / 3;
            int[] cx = {w / 2 - rad / 2, w / 2 + rad / 2, w / 2};
            int[] cy = {h / 2 - rad / 3, h / 2 - rad / 3, h / 2 + rad / 2};
            int[] col = {0xFF0000, 0x00FF00, 0x0000FF};
            int alpha = param * 255 / 16;
            for (int k = 0; k < 3; k++) {
                for (int y = -rad; y <= rad; y++) {
                    for (int x = -rad; x <= rad; x++) {
                        if (x * x + y * y <= rad * rad) {
                            r.blend(cx[k] + x, cy[k] + y, col[k], alpha);
                        }
                    }
                }
            }
            info = "альфа " + alpha + "/255 (вверх/вниз)";
        } else {
            // уменьшение до 8 цветов: 1 бит на канал
            int[] err = sub == 4 ? new int[(w + 2) * 3 * 2] : null;
            for (int y = 0; y < h; y++) {
                if (err != null) {                     // строка ошибок: текущая и следующая
                    System.arraycopy(err, (w + 2) * 3, err, 0, (w + 2) * 3);
                    for (int i = (w + 2) * 3; i < err.length; i++) {
                        err[i] = 0;
                    }
                }
                for (int x = 0; x < w; x++) {
                    int c = source(x, y, w, h);
                    int out = 0;
                    for (int k = 0; k < 3; k++) {
                        int sh = 16 - 8 * k;
                        int v = (c >> sh) & 0xFF;
                        int thr = 128;
                        if (sub == 3) {
                            thr = BAYER[(y & 3) * 4 + (x & 3)] * 16 + 8;      // порог по матрице
                        }
                        if (err != null) {
                            v += err[(x + 1) * 3 + k] / 16;
                        }
                        int q = v >= thr ? 255 : 0;
                        if (err != null) {
                            int e = v - q;                  // ошибку раздаём соседям: 7 3 5 1
                            int nx = (w + 2) * 3;
                            err[(x + 2) * 3 + k] += e * 7;
                            err[nx + x * 3 + k] += e * 3;
                            err[nx + (x + 1) * 3 + k] += e * 5;
                            err[nx + (x + 2) * 3 + k] += e;
                        }
                        out |= q << sh;
                    }
                    r.px[y * w + x] = out;
                }
            }
            info = "8 цветов вместо 65 536";
        }
    }

    // ---------- линии и заливка в увеличении ----------

    private Raster big;

    private void linesDemo(int w, int h) {
        int zoom = 4;
        int lw = w / zoom;
        int lh = h / zoom;
        if (big == null || big.w != lw || big.h != lh) {
            big = new Raster(lw, lh);
        }
        Raster s = big;
        s.clear(0x202020);
        int cx = lw / 2;
        int cy = lh / 2;
        int rad = Math.min(lw, lh) / 2 - 2;
        int ang = frame * 8;
        int n = 0;
        switch (sub) {
            case 0:
            case 1: {
                int x1 = cx + Fx.mul(rad << 16, Fx.cos(ang)) / 65536;
                int y1 = cy + Fx.mul(rad << 16, Fx.sin(ang)) / 65536;
                if (sub == 0) {
                    n = s.line(cx - (x1 - cx), cy - (y1 - cy), x1, y1, 0xFFFFFF);
                    info = n + " пикселей, только + и сравнения";
                } else {
                    s.lineWu(cx - (x1 - cx), cy - (y1 - cy), x1, y1, 0xFFFFFF);
                    info = "по 2 пикселя на шаг, яркость по расстоянию";
                }
                break;
            }
            case 2: {
                int r = 1 + (frame % rad);
                n = s.circle(cx, cy, r, 0xFFFF00);
                info = "r = " + r + ": " + n + " шагов на 1/8, остальное симметрия";
                break;
            }
            case 3: {
                int pts = 10;
                int[] xs = new int[pts];
                int[] ys = new int[pts];
                for (int i = 0; i < pts; i++) {
                    int rr = (i % 2 == 0 ? rad : rad / 2) * Raster.SUB;
                    int a = ang / 2 + i * Fx.ANGLES / pts;
                    xs[i] = cx * Raster.SUB + Raster.SUB / 2 + Fx.mul(rr, Fx.cos(a));
                    ys[i] = cy * Raster.SUB + Raster.SUB / 2 + Fx.mul(rr, Fx.sin(a));
                }
                s.fillPolygon(xs, ys, pts, 0x40A0FF);
                info = "звезда: строки, пересечения, промежутки";
                break;
            }
            default: {
                // лабиринт из линий, заливка растёт с каждым кадром
                java.util.Random rnd = new java.util.Random(7);
                for (int i = 0; i < 12; i++) {
                    s.line(rnd.nextInt(lw), rnd.nextInt(lh), rnd.nextInt(lw), rnd.nextInt(lh), 0xFFFFFF);
                }
                int k = s.floodFill(cx, cy, 0x40C040);
                info = "залито " + k + " пикселей отрезками";
                break;
            }
        }
        // увеличение с сеткой
        Raster r = raster(lw * zoom, lh * zoom);
        for (int y = 0; y < r.h; y++) {
            for (int x = 0; x < r.w; x++) {
                int c = s.px[(y / zoom) * lw + x / zoom];
                if (x % zoom == 0 || y % zoom == 0) {
                    c = Raster.mix(c, 0x000000, 96);   // линии сетки
                }
                r.px[y * r.w + x] = c;
            }
        }
    }

    // ---------- спрайты ----------

    private void spritesStep(int w, int h) {
        if (ball == null) {
            int d = 12;
            int[] p = new int[d * d];
            for (int y = 0; y < d; y++) {
                for (int x = 0; x < d; x++) {
                    int dx = 2 * x - d + 1;
                    int dy = 2 * y - d + 1;
                    int rr = dx * dx + dy * dy;
                    if (rr <= d * d) {
                        int l = 255 - rr * 160 / (d * d);
                        int hl = (dx + 4) * (dx + 4) + (dy + 4) * (dy + 4) < 12 ? 255 : 0;
                        p[y * d + x] = 0xFF000000 | Math.max(l, hl) << 16 | (hl > 0 ? 255 : l / 3) << 8
                                | (hl > 0 ? 255 : 40);
                    }                                    // снаружи - прозрачный 0x00000000
                }
            }
            ball = Image.createRGBImage(p, d, d, true);
            bx = new int[64];
            by = new int[64];
            bvx = new int[64];
            bvy = new int[64];
            java.util.Random rnd = new java.util.Random(1);
            for (int i = 0; i < 64; i++) {
                bx[i] = rnd.nextInt((w - 12) << 8);
                by[i] = rnd.nextInt((h - 12) << 8);
                bvx[i] = (rnd.nextInt(512) - 256) | 64;
                bvy[i] = (rnd.nextInt(512) - 256) | 64;
            }
        }
        for (int i = 0; i < param; i++) {             // движение в 24.8, отскок от краёв
            bx[i] += bvx[i];
            by[i] += bvy[i];
            if (bx[i] < 0 || bx[i] > (w - 12) << 8) {
                bvx[i] = -bvx[i];
                bx[i] += 2 * bvx[i];
            }
            if (by[i] < 0 || by[i] > (h - 12) << 8) {
                bvy[i] = -bvy[i];
                by[i] += 2 * bvy[i];
            }
        }
        info = param + " спрайтов (вверх/вниз)";
    }

    // ---------- 3D ----------

    private void threeD(Raster r) {
        if (cube == null) {
            cube = Mesh.cube();
            torus = Mesh.torus(16, 10, Fx.ONE, Fx.ONE * 4 / 10);
        }
        r.clear(0x101830);
        int focal = r.w * 3 / 4 + param * r.w / 16;
        int a = frame * 6;
        int n;
        if (sub == 0) {
            n = cube.render(r, a, a * 2 / 3, a / 3, Fx.ONE * 5, focal, Mesh.WIRE);
        } else if (sub >= 4) {
            // близко к камере: сильная перспектива, разница аффинной и правильной видна
            n = cube.render(r, a, a * 2 / 3, a / 3, Fx.ONE * 3, focal,
                    sub == 4 ? Mesh.TEX_AFFINE : Mesh.TEX_PERSP);
        } else {
            int mode = sub == 1 ? Mesh.WIRE : sub == 2 ? Mesh.FLAT : Mesh.GOURAUD;
            n = torus.render(r, a, a * 2 / 3, a / 3, Fx.ONE * 4, focal, mode);
        }
        info = n + " видимых треуг., " + r.w + "x" + r.h + (half ? " (0 - полное)" : " (0 - половина)");
    }

    // ---------- вывод ----------

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        int vh = viewH();
        g.setFont(font);
        if (demo == SPRITES && ball != null) {
            for (int y = 0; y < vh; y += 16) {          // фон-шахматка: перерисовывается каждый кадр
                for (int x = 0; x < w; x += 16) {
                    g.setColor(((x + y) / 16) % 2 == 0 ? 0x304060 : 0x283850);
                    g.fillRect(x, y, 16, 16);
                }
            }
            for (int i = 0; i < param; i++) {
                g.drawImage(ball, bx[i] >> 8, by[i] >> 8, Graphics.TOP | Graphics.LEFT);
            }
        } else if (ras != null) {
            Raster r = ras;
            g.setColor(0);
            g.fillRect(0, 0, w, vh);
            if (r.w * 2 <= w && demo == THREE_D) {
                // половинное разрешение: растягиваем вдвое через построчную копию
                int[] line = new int[r.w * 2];
                for (int y = 0; y < r.h; y++) {
                    for (int x = 0; x < r.w; x++) {
                        line[2 * x] = line[2 * x + 1] = r.px[y * r.w + x];
                    }
                    g.drawRGB(line, 0, r.w * 2, 0, 2 * y, r.w * 2, 1, false);
                    g.drawRGB(line, 0, r.w * 2, 0, 2 * y + 1, r.w * 2, 1, false);
                }
            } else {
                g.drawRGB(r.px, 0, r.w, (w - r.w) / 2, 0, r.w, r.h, false);
            }
        }
        g.setColor(0x000000);
        g.fillRect(0, vh, w, h - vh);
        g.setColor(0xFFFFFF);
        long dt = System.currentTimeMillis() - t0;
        String fps = demo == COLOR ? "" : (dt > 0 ? frames * 1000 / dt : 0) + " к/с ";
        g.drawString(fps + SUB[demo][sub], 1, vh + 1, Graphics.TOP | Graphics.LEFT);
        if (paused) {
            g.drawString("пауза", w - 1, 1, Graphics.TOP | Graphics.RIGHT);
        }
    }

    protected void keyPressed(int key) {
        int a = getGameAction(key);
        int n = SUB[demo].length;
        if (a == RIGHT || key == KEY_NUM6) {
            noteStats();
            sub = (sub + 1) % n;
        } else if (a == LEFT || key == KEY_NUM4) {
            noteStats();
            sub = (sub + n - 1) % n;
        } else if (a == UP || key == KEY_NUM2) {
            noteStats();
            param = Math.min(demo == SPRITES ? 64 : 16, param + (demo == SPRITES ? 8 : 1));
        } else if (a == DOWN || key == KEY_NUM8) {
            noteStats();
            param = Math.max(demo == SPRITES ? 1 : 0, param - (demo == SPRITES ? 8 : 1));
        } else if (key == KEY_NUM5 || a == FIRE) {
            paused = !paused;
        } else if (key == KEY_NUM0 && demo == THREE_D) {
            noteStats();
            half = !half;
            ras = null;
        }
        if (demo == COLOR || paused) {
            repaint();
        }
    }
}
