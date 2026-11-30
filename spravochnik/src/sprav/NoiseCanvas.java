package sprav;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Процедурные текстуры из шума Перлина: шум, облака, мрамор, дерево, ландшафт.
 * Картинка считается построчно в фоне. Влево/вправо - текстура, вверх/вниз - масштаб, 5 - сдвиг.
 */
final class NoiseCanvas extends Canvas implements Runnable {

    private static final String[] NAMES = {"Шум Перлина", "Облака: 5 октав", "Мрамор", "Дерево", "Ландшафт"};
    private static final int ONE = Fx.ONE;

    private final Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    private volatile boolean running = true;
    private volatile int gen;
    private int mode;
    private int scale = 4;                  // клеток шума на ширину экрана
    private int shift;
    private Raster ras;
    private String status = "";
    private final StringBuffer stats = new StringBuffer();

    NoiseCanvas() {
        new Thread(this).start();
    }

    void stop() {
        running = false;
        gen++;
        ResultLog.add("Графика: шум Перлина", stats.length() > 0 ? stats.toString() : "не досчитано\n");
    }

    public void run() {
        while (running) {
            int g = gen;
            try {
                render(g);
            } catch (Throwable e) {
                status = e.toString();
                repaint();
            }
            while (running && gen == g) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    // дальше
                }
            }
        }
    }

    private void render(int g) {
        int w = getWidth();
        int h = getHeight() - font.getHeight() - 2;
        ras = new Raster(w, h);
        ras.clear(0);
        long t0 = System.currentTimeMillis();
        int step = scale * ONE / w;                         // шаг шума на пиксель
        int ox = shift * 7 * ONE / 3;
        for (int y = 0; y < h && gen == g; y++) {
            for (int x = 0; x < w; x++) {
                int nx = ox + x * step;
                int ny = ox / 2 + y * step;
                ras.px[y * w + x] = color(mode, nx, ny, step);
            }
            if ((y & 7) == 7) {
                status = (y + 1) + "/" + h + " строк";
                repaint();
            }
        }
        if (gen == g) {
            long dt = System.currentTimeMillis() - t0;
            status = dt + " мс; вверх/вниз - масштаб, 5 - сдвиг";
            stats.append(NAMES[mode]).append(", масштаб ").append(scale).append(": ").append(w).append('x')
                 .append(h).append(" за ").append(dt).append(" мс\n");
            repaint();
        }
    }

    static int color(int mode, int x, int y, int step) {
        switch (mode) {
            case 0: {
                int v = (Noise.noise(x, y) + ONE) >> 9;      // -1..1 -> 0..255
                return gray(v);
            }
            case 1: {
                int v = Noise.fbm(x, y, 5);                  // небо и облака
                int c = (v + ONE / 2) >> 8;
                c = c < 0 ? 0 : c > 255 ? 255 : c;
                return Raster.mix(0x3070D0, 0xFFFFFF, c);
            }
            case 2: {
                // мрамор: полосы sin(x + искажение шумом)
                int t = x + Noise.fbm(x, y, 4) * 5;
                int s = Fx.sin((t >> 7) & 1023);            // полный оборот синуса - на 2 единицы шума
                int v = (s + ONE) >> 9;
                return Raster.mix(0x303040, 0xF0EEE8, v);
            }
            case 3: {
                // дерево: кольца по расстоянию от оси, сдвинутые шумом
                int cx = x - 2 * ONE;
                int cy = y - 2 * ONE;
                int d = (int) Fx.isqrt((long) cx * cx + (long) cy * cy) + Noise.noise(x, y) / 3;
                int ring = (d * 3) & 0xFFFF;                 // дробная часть: положение в кольце
                int v = Anim.smooth(ring) >> 8;
                return Raster.mix(0xC08040, 0x704020, v);
            }
            default: {
                // ландшафт: высота - fBm, свет - по наклону (разность высот соседей)
                int hgt = Noise.fbm(x, y, 5);
                int hx = Noise.fbm(x + step, y, 5);
                int shade = 160 + ((hgt - hx) * 3000 >> 16);
                shade = shade < 60 ? 60 : shade > 255 ? 255 : shade;
                int base;
                if (hgt < -ONE / 20) {
                    int depth = (hgt + ONE / 2) >> 7;        // глубже - темнее
                    depth = depth < 0 ? 0 : depth > 255 ? 255 : depth;
                    return Raster.mix(0x103080, 0x2060C0, depth);   // вода плоская, без света
                } else if (hgt < 0) {
                    base = 0xD8C890;                         // песок
                } else if (hgt < ONE / 6) {
                    base = 0x50A040;                         // трава
                } else if (hgt < ONE / 4) {
                    base = 0x807060;                         // скалы
                } else {
                    base = 0xF0F0F0;                         // снег
                }
                return Rt.scale(base, shade << 8);
            }
        }
    }

    private static int gray(int v) {
        v = v < 0 ? 0 : v > 255 ? 255 : v;
        return (v << 16) | (v << 8) | v;
    }

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        g.setColor(0);
        g.fillRect(0, 0, w, h);
        Raster r = ras;
        if (r != null) {
            g.drawRGB(r.px, 0, r.w, 0, 0, r.w, r.h, false);
        }
        g.setFont(font);
        g.setColor(0xFFFFFF);
        g.drawString(NAMES[mode] + ": " + status, 1, h - font.getHeight() - 1, Graphics.TOP | Graphics.LEFT);
    }

    protected void keyPressed(int key) {
        int a = getGameAction(key);
        if (a == RIGHT || key == KEY_NUM6) {
            mode = (mode + 1) % NAMES.length;
        } else if (a == LEFT || key == KEY_NUM4) {
            mode = (mode + NAMES.length - 1) % NAMES.length;
        } else if (a == UP || key == KEY_NUM2) {
            scale = Math.min(16, scale + 1);
        } else if (a == DOWN || key == KEY_NUM8) {
            scale = Math.max(1, scale - 1);
        } else if (key == KEY_NUM5 || a == FIRE) {
            shift++;
        } else {
            return;
        }
        gen++;
    }
}
