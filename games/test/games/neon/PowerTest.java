package games.neon;

/**
 * Батарея и бюджет кадра: настоящий поток игры (run) на ПК, по полторы секунды в каждом состоянии -
 * сколько кадров нарисовано и выведено. Неподвижные экраны - 0 кадров, пока не нажали; нажатие в
 * меню - одна полоса строк, а не весь экран. Потом - заезд без единого new и без drawString.
 */
public class PowerTest {
    static final int MS = 1500;

    static int[] fps(NeonGame g) throws InterruptedException {
        int f0 = g.frames, b0 = g.blits;
        Thread.sleep(MS);
        return new int[] {(g.frames - f0) * 1000 / MS, (g.blits - b0) * 1000 / MS};
    }

    static Object lock(NeonGame g) throws Exception {
        java.lang.reflect.Field f = NeonGame.class.getDeclaredField("lock");
        f.setAccessible(true);
        return f.get(g);
    }

    public static void main(String[] a) throws Exception {
        NeonGame g = T.game();
        g.start();
        Thread.sleep(300);
        int[] t = fps(g);
        T.check("титул с показом: около 10 кадров/с", t[0] >= 7 && t[0] <= 12, t[0] + " кадров/с");
        Object lk = lock(g);
        synchronized (lk) {
            g.idle = NeonGame.DEMO_IDLE;
        }
        Thread.sleep(200);
        t = fps(g);
        T.check("титул через 20 с без нажатий: показ замер, 0 кадров/с", t[0] == 0 && t[1] == 0, t[0] + "/" + t[1]);
        g.press(-2);
        Thread.sleep(200);
        t = fps(g);
        T.check("нажатие будит показ снова", t[0] >= 7, t[0] + " кадров/с");
        int r0, b0;
        // карта
        g.press(-1);
        g.press(-5);
        Thread.sleep(200);
        t = fps(g);
        T.check("карта: 0 кадров/с без нажатий", g.state == NeonGame.S_MAP && t[0] == 0 && t[1] == 0, t[0] + "/" + t[1]);
        r0 = g.bandRows;
        b0 = g.blits;
        g.press(-2);
        Thread.sleep(150);
        T.check("карта: другой заезд - одна полоса панели (" + (NeonGame.H - NeonGame.MAP_PANEL) + " строк)",
            g.blits == b0 + 1 && g.bandRows - r0 == NeonGame.H - NeonGame.MAP_PANEL, (g.bandRows - r0) + " строк");
        // гараж
        g.press(g.KEY_NUM3);
        Thread.sleep(300);
        t = fps(g);
        T.check("гараж: 0 кадров/с без нажатий", g.state == NeonGame.S_GARAGE && t[0] == 0, t[0] + "/" + t[1]);
        g.press(g.KEY_NUM3);                // тюнинг
        Thread.sleep(300);
        r0 = g.bandRows;
        b0 = g.blits;
        int f0 = g.frames;
        g.press(-2);
        Thread.sleep(300);
        T.check("гараж: другая деталь - один кадр панели без 3D (" + (NeonGame.H - NeonGame.GPANEL) + " строк)",
            g.frames == f0 + 1 && g.bandRows - r0 == NeonGame.H - NeonGame.GPANEL, (g.bandRows - r0) + " строк");
        g.press(-7);
        Thread.sleep(200);
        // заезд
        synchronized (lk) {
            g.startRace(0);
            lk.notifyAll();         // как keyPressed: поток спал на карте
        }
        Thread.sleep(3300);
        t = fps(g);
        T.check("заезд: 25..34 кадров/с", g.state == NeonGame.S_RACE && t[0] >= 25 && t[0] <= 34, t[0] + " кадров/с");
        synchronized (lk) {
            g.career.eco = true;
        }
        Thread.sleep(200);
        t = fps(g);
        T.check("заезд с «Экономией»: не больше 20 кадров/с", t[0] >= 15 && t[0] <= 20, t[0] + " кадров/с");
        synchronized (lk) {
            g.career.eco = false;
        }
        g.hideNotify();
        Thread.sleep(200);
        t = fps(g);
        T.check("игра скрыта: 0 кадров/с, заезд на паузе", t[0] == 0 && t[1] == 0 && g.state == NeonGame.S_PAUSE,
            t[0] + "/" + t[1]);
        g.showNotify();
        Thread.sleep(200);
        t = fps(g);
        T.check("снова показана: пауза стоит - 0 кадров/с", t[0] == 0, t[0] + "");
        r0 = g.bandRows;
        g.press(-2);
        Thread.sleep(150);
        T.check("пауза: пункт - полоса меню", g.bandRows - r0 < 100, (g.bandRows - r0) + " строк");
        g.stop();
        Thread.sleep(200);

        // ---- заезд без new и без drawString ----
        java.lang.management.ThreadMXBean mx = java.lang.management.ManagementFactory.getThreadMXBean();
        java.lang.reflect.Method m;
        try {
            m = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", new Class[] {long.class});
        } catch (Exception e) {
            m = null;
        }
        Object[] arg = {new Long(Thread.currentThread().getId())};
        long base = 0;
        if (m != null) {
            long z0 = ((Long) m.invoke(mx, arg)).longValue();
            base = ((Long) m.invoke(mx, arg)).longValue() - z0;
        }
        NeonGame r = T.game();
        long bytes = 0;
        int frames = 0, drawn = 0;
        for (int pass = 0; pass < 2; pass++) {
            r.career.col[0][Tune.C_GLOW] = 2;
            r.career.lv[0][Tune.P_NITRO] = 2;
            r.career.own[0][Tune.P_NITRO] = 2;
            r.startRace(Career.EV_PER + Career.E_SPRINT);
            T.drive(r, null, 3 * Car.HZ);
            Ai p = new Ai(42000);
            drawn = r.hud.drawn;
            long c0 = m != null && pass == 1 ? ((Long) m.invoke(mx, arg)).longValue() : 0;
            for (int i = 0; i < 900 && r.state == NeonGame.S_RACE; i++) {
                for (int k = 0; k < 2; k++) {
                    int in = p.input(r.race.cars[0], r.race);
                    r.held = in & ~(Car.K_RESET | Car.K_NITRO);
                    r.tapped = (in & Car.K_NITRO) | (i == 300 ? Car.K_NITRO : 0);
                    r.tick();
                }
                r.frame();
                if (pass == 1) {
                    frames++;
                }
            }
            if (m != null && pass == 1) {
                bytes = ((Long) m.invoke(mx, arg)).longValue() - c0 - base;
            }
        }
        T.check("заезд: надписи только из кэша - ни одного drawString", r.hud.drawn == drawn, (r.hud.drawn - drawn) + "");
        T.check("заезд: ни одного new в кадре (" + frames + " кадров, соперники, попутные, нитро, HUD)",
            m == null || bytes < 1024, m == null ? "счётчик недоступен" : bytes + " байт");
        T.done("PowerTest");
    }
}
