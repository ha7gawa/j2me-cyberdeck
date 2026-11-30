package carlab;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.midlet.MIDlet;

/**
 * «АвтоЛаб» — отдельная испытательная лаборатория физики автомобиля и 2D-коллизий для Nokia 3109c.
 * Позволяет:
 *   - катать по 4 полигонам (сверху с векторами физики и в 3D от 3-го лица);
 *   - на лету переключать привод (FWD/RWD/AWD) и алгоритм коллизии (OBB 4 угла / Круг / Телепорт);
 *   - крутить параметры шин, заноса, упругости, трения о стену и разворота от удара;
 *   - замерять скорость физики + коллизий (мкс/шаг) прямо на телефоне!
 */
public final class Main extends MIDlet {
    private LabCanvas canvas;

    protected void startApp() {
        if (canvas == null) {
            canvas = new LabCanvas(this);
            Display.getDisplay(this).setCurrent(canvas);
            canvas.start();
        }
    }

    protected void pauseApp() {
        if (canvas != null) canvas.hideNotify();
    }

    protected void destroyApp(boolean u) {
        if (canvas != null) canvas.stop();
    }

    void quit() {
        destroyApp(true);
        notifyDestroyed();
    }

    public static final class LabCanvas extends Canvas implements Runnable {
        public static final int ST_MENU = 0, ST_DRIVE = 1, ST_TUNE = 2, ST_BENCH = 3, ST_HELP = 4;
        private static final int TL = Graphics.TOP | Graphics.LEFT;
        private static final int TR = Graphics.TOP | Graphics.RIGHT;
        private static final String[] MENU_ITEMS = {
            "Полигон (ехать)", "Настройки физики", "Самопроверка + отчёт", "Управление", "Выход"
        };
        private static final String[] TUNE_LABELS = {
            "Привод: ", "Коллиз: ", "Сцеплен: ", "Занос: ", "Руль: ", "Отскок: ", "Трен.ст: ", "Развор.: "
        };

        private final Main midlet;
        public final CarSim sim = new CarSim();
        public final View view = new View();
        /** Многоразовый буфер символов для HUD и меню (0 new String в кадре!). */
        private final char[] hudBuf = new char[44];

        public int state = ST_MENU;
        public int menuSel, tuneSel;
        private int keys;
        private String toast;
        private long toastUntil;
        private String benchReport = "";
        private volatile boolean running;
        private boolean hidden, dirty = true, hudDirty = true;
        private int lastHudHash;
        private Font f, fb, fl;
        private int fh;

        public LabCanvas(Main m) {
            midlet = m;
            setFullScreenMode(true);
            f = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
            fb = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
            fl = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_LARGE);
            fh = f.getHeight();
        }

        public void start() {
            running = true;
            new Thread(this).start();
        }

        public void stop() {
            synchronized (this) {
                running = false;
                notifyAll();
            }
        }

        protected void hideNotify() {
            synchronized (this) {
                hidden = true;
                keys = 0;
                notifyAll();
            }
        }

        protected void showNotify() {
            synchronized (this) {
                hidden = false;
                dirty = true;
                hudDirty = true;
                notifyAll();
            }
        }

        private void say(String s) {
            toast = s;
            toastUntil = System.currentTimeMillis() + 2000;
            hudDirty = true;
        }

        private int hudHash() {
            int tOn = (toast != null && System.currentTimeMillis() < toastUntil) ? 1 : 0;
            int sp = (sim.spinF ? 1 : 0) | (sim.spinR ? 2 : 0) | (sim.lockF ? 4 : 0) | (sim.lockR ? 8 : 0);
            return sim.kmh() * 31 + sim.gear * 131 + (sim.rpm / 200) * 17 + sim.slipDeg() * 7 + sp * 97
                + (sim.hitTimer > 0 ? 10000 + sim.lastHitImp : sim.latG10())
                + (sim.surf << 20) + (sim.drive << 23) + (sim.collMode << 25) + (tOn << 28);
        }

        public void run() {
            long last = System.currentTimeMillis();
            int acc = 0;
            while (running) {
                boolean draw = false;
                int sleep = 0;
                synchronized (this) {
                    while (running && (hidden || (state != ST_DRIVE && !dirty))) {
                        try {
                            wait();
                        } catch (InterruptedException e) {
                            return;
                        }
                        last = System.currentTimeMillis();
                    }
                    if (!running) return;
                    if (state == ST_DRIVE) {
                        long now = System.currentTimeMillis();
                        int dt = (int) (now - last);
                        last = now;
                        if (dt < 0 || dt > 120) dt = 20;
                        acc += dt;
                        int steps = 0;
                        while (acc >= 20 && steps < 3) {
                            sim.step(keys);
                            acc -= 20;
                            steps++;
                        }
                        draw = true;
                        sleep = 28;
                    } else if (dirty) {
                        dirty = false;
                        draw = true;
                    }
                }
                if (draw) {
                    boolean partial = false;
                    if (state == ST_DRIVE && !hudDirty) {
                        int hh = hudHash();
                        if (hh == lastHudHash) {
                            partial = true;
                        } else {
                            lastHudHash = hh;
                        }
                    } else {
                        hudDirty = false;
                        lastHudHash = hudHash();
                    }
                    // Частичная перерисовка 128x119 экономит ~3 мс/кадр на дисплее Nokia 3109c!
                    if (partial) {
                        repaint(0, 0, View.W, View.H);
                    } else {
                        repaint();
                    }
                    serviceRepaints();
                }
                if (sleep > 0) {
                    synchronized (this) {
                        if (running && state == ST_DRIVE) {
                            try {
                                wait(sleep);
                            } catch (InterruptedException e) {
                                return;
                            }
                        }
                    }
                }
            }
        }

        private int keyBit(int k) {
            if (k == KEY_NUM2 || k == -1) return CarSim.K_GAS;
            if (k == KEY_NUM8 || k == -2) return CarSim.K_BRAKE;
            if (k == KEY_NUM4 || k == -3) return CarSim.K_LEFT;
            if (k == KEY_NUM6 || k == -4) return CarSim.K_RIGHT;
            if (k == KEY_NUM5 || k == -5 || k == KEY_POUND) return CarSim.K_HAND;
            if (k < 0 && k != -6 && k != -7) {
                try {
                    int a = getGameAction(k);
                    if (a == UP) return CarSim.K_GAS;
                    if (a == DOWN) return CarSim.K_BRAKE;
                    if (a == LEFT) return CarSim.K_LEFT;
                    if (a == RIGHT) return CarSim.K_RIGHT;
                    if (a == FIRE) return CarSim.K_HAND;
                } catch (Throwable e) {
                    // ignore
                }
            }
            return 0;
        }

        protected void keyPressed(int k) {
            synchronized (this) {
                onKey(k);
                dirty = true;
                notifyAll();
            }
        }

        protected void keyReleased(int k) {
            synchronized (this) {
                keys &= ~keyBit(k);
            }
        }

        public void onKey(int k) {
            int bit = keyBit(k);
            boolean up = (bit & CarSim.K_GAS) != 0;
            boolean dn = (bit & CarSim.K_BRAKE) != 0;
            boolean lt = (bit & CarSim.K_LEFT) != 0;
            boolean rt = (bit & CarSim.K_RIGHT) != 0;
            boolean ok = (bit & CarSim.K_HAND) != 0;
            boolean back = k == -7;

            if (state == ST_MENU) {
                int n = 5;
                if (up) menuSel = (menuSel + n - 1) % n;
                else if (dn) menuSel = (menuSel + 1) % n;
                else if (ok || k == -6) {
                    if (menuSel == 0) {
                        state = ST_DRIVE;
                        hudDirty = true;
                        view.resetCam(sim);
                    } else if (menuSel == 1) {
                        state = ST_TUNE;
                    } else if (menuSel == 2) {
                        state = ST_BENCH;
                        if (midlet != null) {
                            benchReport = "Идёт замер...\nПодожди 5-10 с.\nОтчёт запишется\nна карту памяти.";
                            new Thread(new Runnable() {
                                public void run() {
                                    String rep = Profile.run(true);
                                    synchronized (LabCanvas.this) {
                                        benchReport = rep;
                                        dirty = true;
                                        LabCanvas.this.notifyAll();
                                    }
                                }
                            }).start();
                        } else {
                            runBench();
                        }
                    } else if (menuSel == 3) {
                        state = ST_HELP;
                    } else if (midlet != null) {
                        midlet.quit();
                    }
                }
                return;
            }
            if (state == ST_HELP || state == ST_BENCH) {
                if (ok || back || k == -6) {
                    state = ST_MENU;
                }
                return;
            }
            if (state == ST_TUNE) {
                int n = 8;
                if (up) tuneSel = (tuneSel + n - 1) % n;
                else if (dn) tuneSel = (tuneSel + 1) % n;
                else if (lt || rt) adjustTune(tuneSel, rt ? 1 : -1);
                else if (ok || back || k == KEY_STAR || k == -6) {
                    state = ST_DRIVE;
                    keys = 0;
                }
                return;
            }
            // ST_DRIVE
            if (back) {
                keys = 0;
                state = ST_MENU;
                return;
            }
            if (k == -6) {
                view.camMode = (view.camMode + 1) % 3;
                say("Камера: " + View.CAM_NAME[view.camMode]);
                return;
            }
            if (k == KEY_STAR) {
                keys = 0;
                state = ST_TUNE;
                return;
            }
            if (k == KEY_NUM1) {
                sim.drive = (sim.drive + 1) % 3;
                say("Привод: " + CarSim.DRIVE_NAME[sim.drive]);
                return;
            }
            if (k == KEY_NUM3) {
                sim.collMode = (sim.collMode + 1) % 3;
                say("Коллизия: " + CarSim.COL_NAME[sim.collMode]);
                return;
            }
            if (k == KEY_NUM7) {
                sim.reset();
                view.resetCam(sim);
                say("Сброс на старт");
                return;
            }
            if (k == KEY_NUM9) {
                sim.loadArena((sim.arena.id + 1) % Arena.COUNT);
                view.resetCam(sim);
                say("Полигон: " + Arena.NAME[sim.arena.id]);
                return;
            }
            if (k == KEY_NUM0) {
                view.showVectors = !view.showVectors;
                say(view.showVectors ? "Векторы: ВКЛ" : "Векторы: ВЫКЛ");
                return;
            }
            keys |= bit;
        }

        private void adjustTune(int row, int d) {
            if (row == 0) sim.drive = (sim.drive + d + 3) % 3;
            else if (row == 1) sim.collMode = (sim.collMode + d + 3) % 3;
            else if (row == 2) sim.gripPct = Mth.clamp(sim.gripPct + d * 10, 60, 160);
            else if (row == 3) sim.driftPct = Mth.clamp(sim.driftPct + d * 10, 50, 150);
            else if (row == 4) sim.steerPct = Mth.clamp(sim.steerPct + d * 10, 60, 150);
            else if (row == 5) sim.bouncePct = Mth.clamp(sim.bouncePct + d * 5, 0, 60);
            else if (row == 6) sim.wallFricPct = Mth.clamp(sim.wallFricPct + d * 5, 5, 60);
            else if (row == 7) sim.spinPct = Mth.clamp(sim.spinPct + d * 15, 0, 150);
        }

        public void runBench() {
            benchReport = Profile.run(midlet != null);
        }

        protected void paint(Graphics g) {
            synchronized (this) {
                paintTo(g);
            }
        }

        public void paintTo(Graphics g) {
            int sw = getWidth() > 0 ? getWidth() : 128;
            int sh = getHeight() > 0 ? getHeight() : 160;
            g.setFont(f);
            if (state == ST_MENU) {
                paintMenu(g, sw, sh);
                return;
            }
            if (state == ST_TUNE) {
                paintTune(g, sw, sh);
                return;
            }
            if (state == ST_BENCH) {
                paintText(g, sw, sh, "Тест скорости", benchReport);
                return;
            }
            if (state == ST_HELP) {
                paintText(g, sw, sh, "Управление",
                    "2/8: газ, тормоз/задн.\n"
                    + "4/6: руль\n"
                    + "5/#: ручник (дрифт)\n"
                    + "1: привод FWD/RWD/AWD\n"
                    + "3: OBB / Круг / Телеп.\n"
                    + "*: тюнинг параметров\n"
                    + "7: сброс, 9: полигон\n"
                    + "0: векторы (вид сверху)\n"
                    + "Лев: 3D / Капот / Сверху");
                return;
            }
            // ST_DRIVE: при частичной перерисовке клип = (0, 0, 128, 119), HUD не трогаем!
            view.render(sim);
            g.drawRGB(view.fb, 0, View.W, 0, 0, View.W, View.H, false);
            if (g.getClipY() + g.getClipHeight() > View.H) {
                paintHud(g, sw, sh);
            }
        }

        private int putStr(int p, String s) {
            int n = s.length();
            if (p + n > hudBuf.length) n = hudBuf.length - p;
            for (int i = 0; i < n; i++) hudBuf[p++] = s.charAt(i);
            return p;
        }

        private int putInt(int p, int v) {
            if (v < 0) {
                if (p < hudBuf.length) hudBuf[p++] = '-';
                v = -v;
            }
            if (v == 0) {
                if (p < hudBuf.length) hudBuf[p++] = '0';
                return p;
            }
            int st = p;
            while (v > 0 && p < hudBuf.length) {
                hudBuf[p++] = (char) ('0' + (v % 10));
                v /= 10;
            }
            for (int i = st, j = p - 1; i < j; i++, j--) {
                char t = hudBuf[i];
                hudBuf[i] = hudBuf[j];
                hudBuf[j] = t;
            }
            return p;
        }

        private void paintHud(Graphics g, int sw, int sh) {
            int y0 = View.H;
            g.setColor(0x12151C);
            g.fillRect(0, y0, sw, sh - y0);
            g.setColor(0x4A5464);
            g.drawLine(0, y0, sw, y0);

            // Строка 1: скорость, передача, полоска оборотов, угол заноса (0 new String!)
            g.setFont(fb);
            g.setColor(0xFFE058);
            int n = putStr(putInt(0, sim.kmh()), "км/ч");
            g.drawChars(hudBuf, 0, n, 2, y0 + 1, TL);
            g.setColor(0x70E070);
            hudBuf[0] = 'П';
            n = putInt(1, sim.gear + 1);
            g.drawChars(hudBuf, 0, n, 46, y0 + 1, TL);
            // Полоска RPM
            int rw = 34;
            g.setColor(0x28303C);
            g.fillRect(62, y0 + 4, rw, 5);
            int rf = (sim.rpm - 900) * rw / 6700;
            if (rf < 0) rf = 0;
            if (rf > rw) rf = rw;
            g.setColor(sim.rpm > 6400 ? 0xFF4030 : 0x48B8F0);
            g.fillRect(62, y0 + 4, rf, 5);
            g.setFont(f);
            int sl = sim.slipDeg();
            g.setColor(sl > 14 ? 0xFF9828 : 0xA0AAB8);
            n = putInt(0, sl);
            hudBuf[n++] = '°';
            g.drawChars(hudBuf, 0, n, sw - 2, y0 + 1, TR);

            // Строка 2: привод, режим коллизии, пробуксовка/юз или перегрузка G / удар
            int y1 = y0 + fh + 1;
            g.setColor(0xD8DCE4);
            n = putStr(0, CarSim.DRIVE_NAME[sim.drive]);
            hudBuf[n++] = ' ';
            n = putStr(n, CarSim.COL_NAME[sim.collMode]);
            g.drawChars(hudBuf, 0, n, 2, y1, TL);
            if (sim.hitTimer > 0) {
                g.setColor(0xFF5040);
                n = putInt(putStr(0, "Уд:"), (sim.lastHitImp * 36) / (10 * Mth.ONE));
                g.drawChars(hudBuf, 0, n, sw - 2, y1, TR);
            } else if (sim.spinF || sim.spinR) {
                g.setColor(0xFF9828);
                String tag = sim.spinF && sim.spinR ? "БУКС4" : sim.spinF ? "БУКС П" : "БУКС З";
                g.drawString(tag, sw - 2, y1, TR);
            } else if (sim.lockF || sim.lockR) {
                g.setColor(0xFF5850);
                g.drawString("ЮЗ", sw - 2, y1, TR);
            } else {
                int g10 = sim.latG10();
                g.setColor(0x90C8E8);
                n = putInt(0, g10 / 10);
                hudBuf[n++] = '.';
                n = putInt(n, g10 % 10);
                hudBuf[n++] = 'g';
                g.drawChars(hudBuf, 0, n, sw - 2, y1, TR);
            }

            // Строка 3: тост или покрытие + 0-100
            int y2 = y1 + fh;
            if (toast != null && System.currentTimeMillis() < toastUntil) {
                g.setColor(0xFFE058);
                g.drawString(toast, 2, y2, TL);
            } else {
                g.setColor(0x8A94A4);
                n = putStr(0, Arena.SNAME[sim.surf]);
                if (sim.best0100Ms > 0) {
                    n = putStr(n, " 0-100:");
                    n = putInt(n, sim.best0100Ms / 1000);
                    hudBuf[n++] = '.';
                    n = putInt(n, (sim.best0100Ms % 1000) / 100);
                    hudBuf[n++] = 'с';
                } else {
                    n = putStr(n, " | ");
                    n = putStr(n, Arena.NAME[sim.arena.id]);
                }
                g.drawChars(hudBuf, 0, n, 2, y2, TL);
            }
        }

        private void paintMenu(Graphics g, int sw, int sh) {
            g.setColor(0x10141C);
            g.fillRect(0, 0, sw, sh);
            g.setFont(fl);
            g.setColor(0xF0B828);
            g.drawString("АВТОЛАБ", sw / 2, 8, Graphics.TOP | Graphics.HCENTER);
            g.setFont(f);
            g.setColor(0x90A0B8);
            g.drawString("3D физика + OBB коллизия", sw / 2, 27, Graphics.TOP | Graphics.HCENTER);
            int y = 48;
            for (int i = 0; i < MENU_ITEMS.length; i++) {
                if (i == menuSel) {
                    g.setColor(0x2C3A50);
                    g.fillRect(10, y + i * (fh + 4) - 1, sw - 20, fh + 2);
                    g.setColor(0xFFE058);
                } else {
                    g.setColor(0xD8DCE4);
                }
                g.drawString(MENU_ITEMS[i], sw / 2, y + i * (fh + 4), Graphics.TOP | Graphics.HCENTER);
            }
            g.setColor(0x788496);
            int n = putStr(0, Arena.NAME[sim.arena.id]);
            n = putStr(n, " | ");
            n = putStr(n, CarSim.COL_NAME[sim.collMode]);
            g.drawChars(hudBuf, 0, n, sw / 2, sh - fh - 3, Graphics.TOP | Graphics.HCENTER);
        }

        private void paintTune(Graphics g, int sw, int sh) {
            g.setColor(0x10141C);
            g.fillRect(0, 0, sw, sh);
            g.setFont(fb);
            g.setColor(0xF0B828);
            g.drawString("Тюнинг физики", sw / 2, 3, Graphics.TOP | Graphics.HCENTER);
            g.setFont(f);
            int y0 = fh + 7;
            for (int i = 0; i < TUNE_LABELS.length; i++) {
                int y = y0 + i * (fh + 2);
                int n = 0;
                if (i == tuneSel) hudBuf[n++] = '<';
                n = putStr(n, TUNE_LABELS[i]);
                if (i == 0) n = putStr(n, CarSim.DRIVE_NAME[sim.drive]);
                else if (i == 1) n = putStr(n, CarSim.COL_NAME[sim.collMode]);
                else {
                    int val = i == 2 ? sim.gripPct : i == 3 ? sim.driftPct : i == 4 ? sim.steerPct
                        : i == 5 ? sim.bouncePct : i == 6 ? sim.wallFricPct : sim.spinPct;
                    n = putInt(n, val);
                    hudBuf[n++] = '%';
                }
                if (i == tuneSel) {
                    hudBuf[n++] = '>';
                    g.setColor(0x2C3A50);
                    g.fillRect(3, y - 1, sw - 6, fh + 1);
                    g.setColor(0xFFE058);
                } else {
                    g.setColor(0xD0D8E0);
                }
                g.drawChars(hudBuf, 0, n, 6, y, TL);
            }
            g.setColor(0x8894A4);
            g.drawString("4/6 - менять, 5 - ехать", sw / 2, sh - fh - 2, Graphics.TOP | Graphics.HCENTER);
        }

        private void paintText(Graphics g, int sw, int sh, String title, String txt) {
            g.setColor(0x10141C);
            g.fillRect(0, 0, sw, sh);
            g.setFont(fb);
            g.setColor(0x70E070);
            g.drawString(title, sw / 2, 3, Graphics.TOP | Graphics.HCENTER);
            g.setFont(f);
            g.setColor(0xE0E4E8);
            int y = fh + 8, p = 0;
            while (p <= txt.length()) {
                int e = txt.indexOf('\n', p);
                if (e < 0) e = txt.length();
                g.drawString(txt.substring(p, e), 4, y, TL);
                y += fh + 1;
                p = e + 1;
            }
            g.setColor(0x8894A4);
            g.drawString("5 или прав. - назад", sw / 2, sh - fh - 2, Graphics.TOP | Graphics.HCENTER);
        }
    }
}
