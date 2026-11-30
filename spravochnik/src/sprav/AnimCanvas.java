package sprav;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Анимация: ключевые кадры и сглаживание, скелет (прямая кинематика), скиннинг,
 * обратная кинематика, частицы. Влево/вправо - режим, вверх/вниз - параметр, 5 - пауза.
 */
final class AnimCanvas extends Canvas implements Runnable {

    private static final String[] NAMES = {"Ключевые кадры", "Скелет: ходьба", "Скиннинг: рука",
        "Обратная кинематика", "Частицы (Верле)"};
    private static final int ONE = Fx.ONE;

    private final Font font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    private volatile boolean running = true;
    private boolean paused;
    private int mode;
    private int param = 1;
    private int tick;
    private long frames;
    private long t0 = System.currentTimeMillis();
    private final StringBuffer stats = new StringBuffer();

    private final int[] tmp = new int[2];
    private int[] parts;

    AnimCanvas() {
        new Thread(this).start();
    }

    void stop() {
        running = false;
        note();
        ResultLog.add("Графика: анимация и кости", stats.length() > 0 ? stats.toString() : "кадров нет\n");
    }

    private void note() {
        long dt = System.currentTimeMillis() - t0;
        if (frames > 0 && dt > 0) {
            stats.append(NAMES[mode]).append(", параметр ").append(param).append(": ")
                 .append(frames * 10000 / dt / 10.0).append(" к/с\n");
        }
        frames = 0;
        t0 = System.currentTimeMillis();
    }

    public void run() {
        while (running) {
            long a = System.currentTimeMillis();
            if (!paused) {
                tick++;
            }
            repaint();
            serviceRepaints();
            frames++;
            long dt = System.currentTimeMillis() - a;
            try {
                Thread.sleep(dt < 40 ? 40 - dt : 1);          // не больше 25 к/с
            } catch (InterruptedException e) {
                // дальше
            }
        }
    }

    private static int px(int v) {
        return v >> 16;
    }

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        int vh = h - font.getHeight() - 2;
        g.setColor(0x101830);
        g.fillRect(0, 0, w, h);
        g.setFont(font);
        switch (mode) {
            case 0: keyframes(g, w, vh); break;
            case 1: skeleton(g, w, vh); break;
            case 2: skinning(g, w, vh); break;
            case 3: ik(g, w, vh); break;
            default: particles(g, w, vh); break;
        }
        long dt = System.currentTimeMillis() - t0;
        g.setColor(0xFFFFFF);
        g.drawString((dt > 0 ? frames * 1000 / dt : 0) + " к/с " + NAMES[mode], 1, vh + 1,
                Graphics.TOP | Graphics.LEFT);
    }

    // ---------- ключевые кадры ----------

    private void keyframes(Graphics g, int w, int h) {
        int[] kx = {12, w - 20, w - 30, 20};
        int[] ky = {20, 30, h - 20, h - 30};
        // путь сплайна - точками
        g.setColor(0x506080);
        for (int seg = 0; seg < 4; seg++) {
            for (int s = 0; s < 16; s++) {
                int t = s * ONE / 16;
                int x = Anim.catmull(kx[(seg + 3) & 3] << 16, kx[seg] << 16, kx[(seg + 1) & 3] << 16,
                        kx[(seg + 2) & 3] << 16, t);
                int y = Anim.catmull(ky[(seg + 3) & 3] << 16, ky[seg] << 16, ky[(seg + 1) & 3] << 16,
                        ky[(seg + 2) & 3] << 16, t);
                g.fillRect(px(x), px(y), 1, 1);
            }
        }
        g.setColor(0xFFFFFF);
        for (int i = 0; i < 4; i++) {
            g.drawRect(kx[i] - 2, ky[i] - 2, 4, 4);
        }
        int period = 40;                                    // кадров на отрезок
        int seg = (tick / period) & 3;
        int t = (tick % period) * ONE / period;
        int n = (seg + 1) & 3;
        // 1) линейно - по прямой, скорость постоянна, рывок в ключах
        g.setColor(0xFF6040);
        g.fillArc(px(Anim.lerp(kx[seg] << 16, kx[n] << 16, t)) - 3,
                px(Anim.lerp(ky[seg] << 16, ky[n] << 16, t)) - 3, 7, 7, 0, 360);
        // 2) сглаженно - та же прямая, но разгон и торможение
        int ts = Anim.smooth(t);
        g.setColor(0x60FF60);
        g.fillArc(px(Anim.lerp(kx[seg] << 16, kx[n] << 16, ts)) - 3,
                px(Anim.lerp(ky[seg] << 16, ky[n] << 16, ts)) - 3, 7, 7, 0, 360);
        // 3) по сплайну Катмулла-Рома - плавная кривая через все ключи
        int sx = Anim.catmull(kx[(seg + 3) & 3] << 16, kx[seg] << 16, kx[n] << 16, kx[(seg + 2) & 3] << 16, t);
        int sy = Anim.catmull(ky[(seg + 3) & 3] << 16, ky[seg] << 16, ky[n] << 16, ky[(seg + 2) & 3] << 16, t);
        g.setColor(0x60A0FF);
        g.fillArc(px(sx) - 3, px(sy) - 3, 7, 7, 0, 360);
        g.setColor(0xC0C0C0);
        g.drawString("красный-линейно", 2, h / 2 - 12, Graphics.TOP | Graphics.LEFT);
        g.drawString("зелёный-сглаж.", 2, h / 2, Graphics.TOP | Graphics.LEFT);
        g.drawString("синий-сплайн", 2, h / 2 + 12, Graphics.TOP | Graphics.LEFT);
    }

    // ---------- скелет ----------

    // кости: 0 корпус, 1 голова, 2-3 левая нога, 4-5 правая нога, 6-7 левая рука, 8-9 правая рука
    private static final int[] PARENT = {-1, 0, -1, 2, -1, 4, 0, 6, 0, 8};
    private final int[] len = new int[10];
    private final int[] local = new int[10];
    private final int[] ang = new int[10];
    private final int[] bsx = new int[10];
    private final int[] bsy = new int[10];
    private final int[] bex = new int[10];
    private final int[] bey = new int[10];

    private void skeleton(Graphics g, int w, int h) {
        int u = h / 9;
        int[] l = {3 * u, u, 2 * u, 2 * u, 2 * u, 2 * u, 3 * u / 2, 3 * u / 2, 3 * u / 2, 3 * u / 2};
        for (int i = 0; i < 10; i++) {
            len[i] = l[i] << 16;
        }
        int ph = tick * 24 * param;                         // фаза шага
        int s = Fx.sin(ph);
        int sOpp = Fx.sin(ph + 512);
        local[0] = 768 + (Fx.sin(2 * ph) >> 13);            // корпус вверх, чуть качается
        local[1] = 0;
        local[2] = 256 + (s * 90 >> 16);                    // бедро вперёд-назад
        local[3] = Math.max(0, Fx.sin(ph - 200) * 110 >> 16);   // колено гнётся только в одну сторону
        local[4] = 256 + (sOpp * 90 >> 16);
        local[5] = Math.max(0, Fx.sin(ph + 312) * 110 >> 16);
        local[6] = 512 - (sOpp * 70 >> 16);                 // руки - в противофазе ногам
        local[7] = -(40 + (Math.max(0, sOpp) * 40 >> 16));
        local[8] = 512 - (s * 70 >> 16);
        local[9] = -(40 + (Math.max(0, s) * 40 >> 16));
        int bob = Math.abs(Fx.sin(ph)) * u / 4 >> 16;       // подпрыгивание таза
        Anim.forward(PARENT, len, local, (w / 2) << 16, (h / 2 - bob) << 16, ang, bsx, bsy, bex, bey);
        // руки крепятся к плечам = концу корпуса (forward кладёт начало = конец родителя)
        g.setColor(0x405070);
        g.drawLine(0, h - u / 2, w, h - u / 2);              // земля примерно под ступнями
        for (int i = 0; i < 10; i++) {
            g.setColor(i == 2 || i == 3 || i == 6 || i == 7 ? 0x80A0FF : 0xFFD060);
            g.drawLine(px(bsx[i]), px(bsy[i]), px(bex[i]), px(bey[i]));
            g.drawLine(px(bsx[i]) + 1, px(bsy[i]), px(bex[i]) + 1, px(bey[i]));
            g.fillArc(px(bsx[i]) - 1, px(bsy[i]) - 1, 3, 3, 0, 360);
        }
        g.setColor(0xFFD060);
        g.fillArc(px(bex[1]) - 4, px(bey[1]) - 6, 9, 9, 0, 360);
        g.setColor(0xC0C0C0);
        g.drawString("скорость " + param + " (вверх/вниз)", 1, 1, Graphics.TOP | Graphics.LEFT);
    }

    // ---------- скиннинг ----------

    private void skinning(Graphics g, int w, int h) {
        int l1 = 40 << 16;
        int a1 = 900 + (Fx.sin(tick * 10) >> 11);          // плечо слегка качается
        int a2 = (Fx.sin(tick * 16) + ONE) * 150 >> 16;    // локоть 0..~105 градусов
        int band = (param - 1) * 3 << 16;                   // 0 - жёсткая привязка
        int ox = (w / 4) << 16, oy = (h * 2 / 3) << 16;
        int cols = 15;
        int[] top = new int[2 * (cols + 1)];
        int[] bot = new int[2 * (cols + 1)];
        for (int i = 0; i <= cols; i++) {
            int bx = i * (70 << 16) / cols;
            int wgt = Anim.weight(bx, l1, band);
            Anim.skin(bx, -6 << 16, wgt, l1, a1, a2, ox, oy, tmp);
            top[2 * i] = px(tmp[0]);
            top[2 * i + 1] = px(tmp[1]);
            Anim.skin(bx, 6 << 16, wgt, l1, a1, a2, ox, oy, tmp);
            bot[2 * i] = px(tmp[0]);
            bot[2 * i + 1] = px(tmp[1]);
        }
        for (int i = 0; i < cols; i++) {
            int c = Raster.mix(0xD08060, 0x6080D0, i * 255 / cols);
            g.setColor(c);
            g.fillTriangle(top[2 * i], top[2 * i + 1], top[2 * i + 2], top[2 * i + 3], bot[2 * i], bot[2 * i + 1]);
            g.fillTriangle(top[2 * i + 2], top[2 * i + 3], bot[2 * i + 2], bot[2 * i + 3], bot[2 * i], bot[2 * i + 1]);
        }
        // кости поверх
        int jx = ox + Anim.mul(l1, Fx.cos(a1)), jy = oy + Anim.mul(l1, Fx.sin(a1));
        int ex = jx + Anim.mul(30 << 16, Fx.cos(a1 + a2)), ey = jy + Anim.mul(30 << 16, Fx.sin(a1 + a2));
        g.setColor(0xFFFFFF);
        g.drawLine(px(ox), px(oy), px(jx), px(jy));
        g.drawLine(px(jx), px(jy), px(ex), px(ey));
        g.drawString(band == 0 ? "жёстко: излом у сустава" : "плавно: ширина " + (band >> 16) * 2,
                1, 1, Graphics.TOP | Graphics.LEFT);
    }

    // ---------- обратная кинематика ----------

    private void ik(Graphics g, int w, int h) {
        int l1 = (h / 4) << 16, l2 = (h / 5) << 16;
        int bx = w / 2, by = h / 2;
        int tx = Anim.mul((w / 2 - 4) << 16, Fx.cos(tick * 7));
        int ty = Anim.mul((h / 2 - 4) << 16, Fx.sin(tick * 11));    // фигура Лиссажу
        int[] out = new int[2];
        boolean reach = Anim.ik2(l1, l2, tx, ty, out);
        int jx = (bx << 16) + Anim.mul(l1, Fx.cos(out[0]));
        int jy = (by << 16) + Anim.mul(l1, Fx.sin(out[0]));
        int ex = jx + Anim.mul(l2, Fx.cos(out[0] + out[1]));
        int ey = jy + Anim.mul(l2, Fx.sin(out[0] + out[1]));
        g.setColor(0x405070);
        g.drawArc(bx - px(l1 + l2), by - px(l1 + l2), 2 * px(l1 + l2), 2 * px(l1 + l2), 0, 360);
        g.setColor(reach ? 0x60FF60 : 0xFF4040);
        int cx = bx + px(tx), cy = by + px(ty);
        g.drawLine(cx - 3, cy, cx + 3, cy);
        g.drawLine(cx, cy - 3, cx, cy + 3);
        g.setColor(0xFFD060);
        g.drawLine(bx, by, px(jx), px(jy));
        g.drawLine(px(jx), px(jy), px(ex), px(ey));
        g.fillArc(px(jx) - 2, px(jy) - 2, 5, 5, 0, 360);
        g.setColor(0xC0C0C0);
        g.drawString(reach ? "цель достижима" : "далеко: тянется", 1, 1, Graphics.TOP | Graphics.LEFT);
    }

    // ---------- частицы ----------

    private void particles(Graphics g, int w, int h) {
        int n = 30 * param;
        if (parts == null || parts.length != 4 * n) {
            parts = new int[4 * n];
            for (int i = 0; i < n; i++) {
                respawn(i, w, h);
            }
        }
        if (!paused) {
            Anim.verlet(parts, n, ONE / 10, (h - 4) << 16);
            for (int i = 0; i < n; i++) {
                int k = 4 * i;
                int vy = parts[k + 1] - parts[k + 3];
                // остановилась на полу или улетела - снова из фонтана
                if ((parts[k + 1] >= (h - 4) << 16 && Math.abs(vy) < ONE / 4)
                        || parts[k] < 0 || parts[k] > w << 16) {
                    respawn(i, w, h);
                }
            }
        }
        for (int i = 0; i < n; i++) {
            int k = 4 * i;
            int sp = Math.abs(parts[k + 1] - parts[k + 3]) >> 12;
            g.setColor(Raster.mix(0x4080FF, 0xFFFFFF, Math.min(255, sp * 8)));
            g.fillRect(px(parts[k]), px(parts[k + 1]), 2, 2);
        }
        g.setColor(0xC0C0C0);
        g.drawString(n + " частиц (вверх/вниз)", 1, 1, Graphics.TOP | Graphics.LEFT);
    }

    private int seed = 7;

    private void respawn(int i, int w, int h) {
        int k = 4 * i;
        seed = seed * 1103515245 + 12345;
        int r1 = (seed >>> 16) & 0xFFFF;
        seed = seed * 1103515245 + 12345;
        int r2 = (seed >>> 16) & 0xFFFF;
        parts[k] = (w / 2) << 16;
        parts[k + 1] = (h - 6) << 16;
        // прошлая позиция = текущая минус скорость
        parts[k + 2] = parts[k] - ((r1 - 32768) * 3 / 2);
        parts[k + 3] = parts[k + 1] + 3 * ONE + (r2 * 2);
    }

    protected void keyPressed(int key) {
        int a = getGameAction(key);
        if (a == RIGHT || key == KEY_NUM6) {
            note();
            mode = (mode + 1) % NAMES.length;
            parts = null;
        } else if (a == LEFT || key == KEY_NUM4) {
            note();
            mode = (mode + NAMES.length - 1) % NAMES.length;
            parts = null;
        } else if (a == UP || key == KEY_NUM2) {
            note();
            param = Math.min(5, param + 1);
        } else if (a == DOWN || key == KEY_NUM8) {
            note();
            param = Math.max(1, param - 1);
        } else if (key == KEY_NUM5 || a == FIRE) {
            paused = !paused;
        }
    }
}
