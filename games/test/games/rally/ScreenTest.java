package games.rally;

import games.racecore.*;

import java.awt.image.BufferedImage;

/**
 * Снимки главных экранов «Ралли» (128x160) в папку args[0] и увеличенные втрое в args[0]/x3:
 * титул, старт, занос на гравии, снег, прыжок, карьер, призрак, пауза, финиш, помощь.
 */
public class ScreenTest {
    static String dir;

    static BufferedImage snap(RallyGame g, String name) {
        BufferedImage im = T.shot(g);
        T.save(im, dir, name);
        System.out.println("     снимок " + name);
        return im;
    }

    /** Ехать автопилотом, пока не случится cond (или шагов max). */
    interface Cond {
        boolean ok(Car c);
    }

    static boolean until(RallyGame g, Pilot p, Cond cond, int max) {
        for (int i = 0; i < max; i++) {
            if (cond.ok(g.car)) {
                return true;
            }
            T.drive(g, p, 1);
        }
        return cond.ok(g.car);
    }

    static void start(RallyGame g, int stage) {
        g.stage = stage;
        g.newRun();
        T.drive(g, null, 3 * Car.HZ);
    }

    public static void main(String[] a) {
        dir = a.length > 0 ? a[0] : "png";
        RallyGame g = T.game();
        T.drive(g, null, 260);
        BufferedImage im = snap(g, "01_title");
        T.check("титул: жёлтое название вверху", T.count(im, RallyGame.C_YEL, 0, 0, 64, 18) > 20);
        T.check("титул: выделен пункт (оранжевая полоса)", T.count(im, RallyGame.C_SEL, 0, 50, 128, 160) > 200);

        // ---- старт: отсчёт ----
        g.stage = 0;
        g.newRun();
        T.drive(g, null, 70);
        im = snap(g, "02_start");
        T.check("старт: идёт отсчёт", g.state == RallyGame.S_COUNT);
        T.check("старт: машина (оранжевый кузов) внизу по центру", T.count(im, 0xE8641E, 30, 70, 98, 130) > 80,
            "" + T.count(im, 0xE8641E, 30, 70, 98, 130));
        T.check("старт: клетчатые ворота (чёрное и белое)", T.count(im, 0x202020, 0, 20, 128, 80) > 10
            && T.count(im, 0xF0F0F0, 0, 20, 128, 80) > 10);

        // ---- занос на гравии: автопилот до первого поворота, потом ручник с рулём ----
        T.drive(g, null, 100);
        Pilot p = new Pilot();
        until(g, p, new Cond() {
            public boolean ok(Car c) {
                return c.t.curv[Math.min(c.t.n - 1, c.idx + 2)] > 1000 && c.kmh() > 40;
            }
        }, 3000);
        // поворот вправо: руль и ручник, газ - зад уходит наружу, машина едет боком
        for (int i = 0; i < 40; i++) {
            g.held = Car.K_GAS | Car.K_RIGHT | (i < 20 ? Car.K_HAND : 0);
            g.tick();
            if (i > 8 && Mth.abs(g.car.v) * 100 / Math.max(1, Mth.abs(g.car.u)) > 25) {
                break;      // снимок в самом заносе
            }
        }
        int slip = Mth.abs(g.car.v) * 100 / Math.max(1, Mth.abs(g.car.u));
        im = snap(g, "03_gravel_slide");
        T.check("занос: машина едет боком (снос > 15% скорости)", slip > 15, "снос " + slip + "%");
        T.check("занос: на гравии", g.car.surf == Surf.GRAVEL || g.car.surf == Surf.GRASS);

        // ---- прыжок ----
        g.stage = 0;
        start(g, 0);
        boolean air = until(g, p, new Cond() {
            public boolean ok(Car c) {
                return c.air && c.airSteps >= 30;
            }
        }, 4000);
        im = snap(g, "04_jump");
        T.check("прыжок: машина в воздухе", air, "высота " + ((g.car.y - g.car.ground) * 100 >> 16) + " см");

        // ---- снег ----
        start(g, 1);
        until(g, p, new Cond() {
            public boolean ok(Car c) {
                return c.idx > 60 && c.t.curv[Math.min(c.t.n - 1, c.idx + 2)] != 0;
            }
        }, 4000);
        im = snap(g, "05_snow");
        T.check("снег: светлая дорога", T.count(im, 0xE6ECF4, 0, 60, 128, 140) > 300);

        // ---- карьер: асфальт ----
        start(g, 2);
        T.drive(g, p, 420);
        im = snap(g, "06_quarry");
        T.check("карьер: кадр не пустой", T.colors(im, 0, 0, 128, 160) > 30);

        // ---- пауза ----
        g.press(-7);
        im = snap(g, "07_pause");
        T.check("пауза: меню", g.state == RallyGame.S_PAUSE && T.count(im, RallyGame.C_SEL, 0, 40, 128, 120) > 100);
        g.press(-7);
        T.check("пауза: правая софт - назад в заезд", g.state == RallyGame.S_RACE);

        // ---- финиш ----
        start(g, 0);
        until(g, p, new Cond() {
            public boolean ok(Car c) {
                return c.finished;
            }
        }, 9000);
        T.drive(g, p, 30);
        im = snap(g, "08_finish_line");
        T.drive(g, p, 2 * Car.HZ);
        im = snap(g, "09_results");
        T.check("финиш: экран итогов", g.state == RallyGame.S_FINISH && g.newBest);
        int first = g.car.time();

        // ---- призрак: второй заезд осторожнее, призрак (лучший) уезжает вперёд ----
        start(g, 0);
        Pilot slow = new Pilot();
        slow.nerve = 16000;
        for (int i = 0; i < 3000 && (g.ghost == null || g.ghost.idx < g.car.idx + 3); i++) {
            T.drive(g, slow, 1);
        }
        im = snap(g, "10_ghost");
        T.check("призрак загружен и едет", g.ghost != null && g.ghost.idx > g.ghost.t.start + 10);
        // запись лучшего заезда, проигранная заново, приезжает в то же время
        byte[] in = Store.loadGhost(0, g.car.type);
        Car rep = new Car(new Track(0));
        for (int i = 0; in != null && i < in.length; i++) {
            rep.step(in[i]);
        }
        T.check("призрак: запись нажатий повторяет лучший заезд точь-в-точь", in != null && rep.finished
            && rep.time() == first, Hud.timeText(first) + ", запись " + (in == null ? 0 : in.length) + " шагов, "
            + (Store.mem.get("rally.g0c2") == null ? 0 : ((byte[]) Store.mem.get("rally.g0c2")).length) + " байт");

        // ---- выбор машины: три машины ----
        String[] slug = {"strizh_fwd", "bars_rwd", "vikhr_awd"};
        g.title();
        g.sel = Track.count() + RallyGame.I_CAR;
        g.press(-5);
        T.check("выбор машины: экран", g.state == RallyGame.S_CAR);
        int firstCar = g.store.car;
        for (int k = 0; k < Cars.N; k++) {
            int ct = g.store.car;
            im = snap(g, "12_car_select_" + slug[ct]);
            int body = Cars.ALL[ct].colors[0];
            T.check("выбор машины: «" + Cars.ALL[ct].name + "» видна (цвет кузова)", T.count(im, Mth.shade(body, 280), 0, 30, 128, 120)
                + T.count(im, body, 0, 30, 128, 120) + T.count(im, Mth.shade(body, 200), 0, 30, 128, 120) > 60);
            g.press(-4);
        }
        T.check("выбор машины: 6 по кругу", g.store.car == firstCar);
        g.press(-4);
        g.press(-5);
        T.check("выбор машины: 5 - взять, на титул", g.state == RallyGame.S_TITLE && g.store.car == (firstCar + 1) % Cars.N);
        g.sel = Track.count() + RallyGame.I_OPT;
        g.press(-5);
        im = snap(g, "13_settings");
        T.check("настройки: меню", g.state == RallyGame.S_OPT && T.count(im, RallyGame.C_SEL, 0, 30, 128, 120) > 100);
        g.press(-7);
        // ---- каждая машина на гравии и на снегу, в повороте ----
        for (int ct = 0; ct < Cars.N; ct++) {
            g.store.car = ct;
            for (int st = 0; st < 2; st++) {
                start(g, st);
                Pilot pp = new Pilot();
                final int turnAt = st == 0 ? 120 : 140;
                until(g, pp, new Cond() {
                    public boolean ok(Car c) {
                        return c.idx > turnAt && Mth.abs(c.t.curv[Math.min(c.t.n - 1, c.idx + 2)]) > 1500;
                    }
                }, 6000);
                T.drive(g, pp, 12);
                im = snap(g, "14_" + slug[ct] + (st == 0 ? "_gravel" : "_snow"));
                T.check(Cars.ALL[ct].name + (st == 0 ? " на гравии" : " на снегу") + ": заезд идёт, тахометр есть",
                    g.state == RallyGame.S_RACE && T.count(im, RallyGame.C_YEL, 0, 120, 20, 150) > 3);
            }
        }
        g.store.car = Cars.DEFAULT;

        // ---- помощь ----
        g.title();
        g.sel = Track.count() + RallyGame.I_HELP;
        g.press(-5);
        im = snap(g, "11_help");
        T.check("помощь", g.state == RallyGame.S_HELP);
        T.done("ScreenTest");
    }
}
