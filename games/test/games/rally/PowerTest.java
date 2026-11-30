package games.rally;

import games.racecore.*;

/**
 * Батарея и бюджет кадра. Настоящий поток игры (run) на ПК, по полторы секунды в каждом
 * состоянии: сколько кадров нарисовано и выведено на экран. Потом - заезд без единого new и без
 * drawString (надписи заготовлены до старта).
 */
public class PowerTest {
    static final int MS = 1500;

    /** Кадров в секунду (нарисовано, выведено) за MS мс в нынешнем состоянии. */
    static int[] fps(RallyGame g) throws InterruptedException {
        int f0 = g.frames, b0 = g.blits;
        Thread.sleep(MS);
        return new int[] {(g.frames - f0) * 1000 / MS, (g.blits - b0) * 1000 / MS};
    }

    static Object lock(RallyGame g) throws Exception {
        java.lang.reflect.Field f = RallyGame.class.getDeclaredField("lock");
        f.setAccessible(true);
        return f.get(g);
    }

    /** Нажать клавишу, как это делает телефон (из другого потока). */
    static void key(RallyGame g, int k) {
        g.press(k);
    }

    public static void main(String[] a) throws Exception {
        RallyGame g = T.game();
        g.start();
        Thread.sleep(300);
        int[] t = fps(g);
        T.check("титул с показом: около 10 кадров/с (не 30)", t[0] >= 7 && t[0] <= 12, t[0] + " кадров/с");
        Object lk = lock(g);
        synchronized (lk) {
            g.idle = RallyGame.DEMO_IDLE;     // 20 с без нажатий
        }
        Thread.sleep(200);
        t = fps(g);
        T.check("титул через 20 с без нажатий: показ замер, 0 кадров/с", t[0] == 0 && t[1] == 0, t[0] + "/" + t[1]);
        key(g, -2);                          // нажатие будит
        Thread.sleep(200);
        t = fps(g);
        T.check("нажатие будит показ снова", t[0] >= 7, t[0] + " кадров/с");
        // настройки - экран стоит
        synchronized (lk) {
            g.sel = Track.count() + RallyGame.I_OPT;
        }
        key(g, -5);
        Thread.sleep(200);
        t = fps(g);
        T.check("настройки: 0 кадров/с без нажатий (поток спит в wait)", t[0] == 0 && t[1] == 0, t[0] + "/" + t[1]);
        int f0 = g.frames;
        key(g, -2);
        Thread.sleep(100);
        T.check("настройки: нажатие - ровно один кадр", g.frames == f0 + 1, (g.frames - f0) + "");
        key(g, -7);
        // заезд
        synchronized (lk) {
            g.stage = 0;
            g.newRun();
        }
        Thread.sleep(3200);
        t = fps(g);
        T.check("заезд: 25..34 кадров/с", t[0] >= 25 && t[0] <= 34, t[0] + " кадров/с");
        synchronized (lk) {
            g.store.eco = true;
        }
        Thread.sleep(200);
        t = fps(g);
        T.check("заезд с «Экономией»: не больше 20 кадров/с", t[0] >= 15 && t[0] <= 20, t[0] + " кадров/с");
        synchronized (lk) {
            g.store.eco = false;
        }
        // игра скрыта - поток спит; пауза - стоит
        g.hideNotify();
        Thread.sleep(200);
        t = fps(g);
        T.check("игра скрыта (звонок): 0 кадров/с, заезд на паузе", t[0] == 0 && t[1] == 0
            && g.state == RallyGame.S_PAUSE, t[0] + "/" + t[1]);
        g.showNotify();
        Thread.sleep(200);
        t = fps(g);
        T.check("снова показана: пауза стоит - 0 кадров/с (один кадр при показе)", t[0] == 0, t[0] + "");
        g.stop();
        Thread.sleep(200);

        // ---- заезд без new и без drawString ----
        // Заезд проходится дважды: первый раз JVM на ПК сама выделяет память при первом выполнении
        // кода (строковые константы, загрузка классов) - это не кадр; второй раз меряется.
        java.lang.management.ThreadMXBean mx = java.lang.management.ManagementFactory.getThreadMXBean();
        java.lang.reflect.Method m;
        try {
            m = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes",
                new Class[] {long.class});
        } catch (Exception e) {
            m = null;
        }
        Object[] arg = {new Long(Thread.currentThread().getId())};
        long base = 0;
        if (m != null) {
            long z0 = ((Long) m.invoke(mx, arg)).longValue();
            base = ((Long) m.invoke(mx, arg)).longValue() - z0;   // сколько стоит сам замер
        }
        RallyGame r = T.game();
        long bytes = 0;
        int frames = 0, drawn = 0;
        for (int pass = 0; pass < 2; pass++) {
            r.stage = 1;
            r.newRun();
            T.drive(r, null, 3 * Car.HZ);
            Pilot p = new Pilot();
            drawn = r.hud.drawn;
            long c0 = m != null && pass == 1 ? ((Long) m.invoke(mx, arg)).longValue() : 0;
            for (int i = 0; i < 900 && r.state == RallyGame.S_RACE; i++) {
                driveNoAlloc(r, p);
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
        // один объект на кадр дал бы от 16 * 900 = 14 КБ; разовые байты ПК-машины (сотня) - не кадр
        T.check("заезд: ни одного new в кадре (" + frames + " кадров, 1800 шагов физики, 3D, надписи)",
            m == null || bytes < 1024, m == null ? "счётчик памяти недоступен" : bytes + " байт (счётчик потока HotSpot)");
        T.done("PowerTest");
    }

    /** Два шага заезда с клавишами автопилота - как T.drive, но без new в тестовом коде. */
    static void driveNoAlloc(RallyGame g, Pilot p) {
        for (int i = 0; i < 2; i++) {
            int in = p.input(g.car);
            g.held = in & ~Car.K_RESET;
            g.store.autoGas = false;
            g.tick();
            g.store.autoGas = true;
        }
    }
}
