package games.rally;

import games.Crc;

/**
 * Самопроверка «Ралли»: физика и картинка считаются только целыми числами, поэтому на телефоне
 * отпечатки должны совпасть с ПК бит в бит (иначе разъедутся и призраки). Плюс скорость.
 */
public final class SelfCheck {
    private SelfCheck() {
    }

    /** Отпечаток состояния машины. */
    static int crc(int c, Car car) {
        int[] s = car.state();
        return Crc.ints(c, s, 0, s.length);
    }

    /**
     * Физика всех трёх приводов: автопилот 30 с - «Стриж» (передний) по «Сосновому бору», «Барс»
     * (задний) по «Перевалу», «Вихрь» (полный) по «Карьеру»; и заданные нажатия 20 с (газ, ручник
     * с рулём, тормоз, задний ход, возврат на дорогу) на «Барсе» в «Карьере».
     */
    public static String fingerprint() {
        StringBuffer sb = new StringBuffer();
        for (int st = 0; st < 3; st++) {
            Car c = new Car(new Track(st), st);
            Pilot p = new Pilot();
            int h = 0xFFFFFFFF;
            for (int i = 0; i < 1500; i++) {
                c.step(p.input(c));
                if (i % 100 == 99) {
                    h = crc(h, c);
                }
            }
            sb.append(Crc.text(h, 15 * c.state().length * 4)).append(' ');
        }
        Car c = new Car(new Track(2), Cars.BARS);
        int h = 0xFFFFFFFF;
        for (int i = 0; i < 1000; i++) {
            c.step(script(i));
            if (i % 100 == 99) {
                h = crc(h, c);
            }
        }
        sb.append(Crc.text(h, 10 * c.state().length * 4));
        return sb.toString();
    }

    /** Заданные нажатия для проверки на шаге i. */
    static int script(int i) {
        if (i < 250) {
            return Car.K_GAS;
        }
        if (i < 300) {
            return Car.K_GAS | Car.K_RIGHT | Car.K_HAND;
        }
        if (i < 400) {
            return Car.K_GAS | Car.K_LEFT;
        }
        if (i < 500) {
            return Car.K_BRAKE;
        }
        if (i < 600) {
            return Car.K_BRAKE | Car.K_LEFT;   // стоя - назад
        }
        if (i == 600) {
            return Car.K_RESET;
        }
        return (i / 40 & 1) == 0 ? Car.K_GAS | Car.K_RIGHT : Car.K_GAS;
    }

    /** Отпечатки трёх кадров 3D - по машине на этап (без надписей - шрифты у телефона и ПК разные). */
    public static String view3d() {
        if (!games.racecore.Gfx.selfCheckZ()) {
            return "ZBUF_FAIL";
        }
        View v = new View();
        StringBuffer sb = new StringBuffer();
        int[] steps = {0, 700, 900};
        for (int st = 0; st < 3; st++) {
            Track t = new Track(st);
            v.setTrack(t);
            Car c = new Car(t, st);
            Pilot p = new Pilot();
            v.follow(c);
            for (int i = 0; i < steps[st]; i++) {
                c.step(p.input(c));
                v.follow(c);
            }
            Car g = null;
            if (st == 2) {
                g = new Car(t, st);
                Pilot pg = new Pilot();
                for (int i = 0; i < steps[st] - 30; i++) {
                    g.step(pg.input(g));
                }
            }
            v.render(c, g);
            if (st > 0) {
                sb.append(' ');
            }
            sb.append(v.crc());
        }
        return sb.toString();
    }

    /** Скорость и профиль стадий: n живых кадров 3D, пик, dMem и отдельно чистая физика / бот. */
    public static String speed(int n) {
        Track t = new Track(0);
        View v = new View();
        v.setTrack(t);
        Car c = new Car(t);
        Pilot p = new Pilot();
        for (int i = 0; i < 300; i++) {
            c.step(p.input(c));
            v.follow(c);
        }
        v.render(c, null); // прогрев
        int[] pr = new int[3];
        v.prof = pr;
        long polys = 0, px = 0;
        int maxF = 0;
        System.gc();
        Runtime rt = Runtime.getRuntime();
        long m0 = rt.freeMemory();
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < n; k++) {
            long fk = System.currentTimeMillis();
            for (int j = 0; j < 2; j++) {
                c.step(p.input(c));
                v.follow(c);
            }
            v.render(c, null);
            int fd = (int) (System.currentTimeMillis() - fk);
            if (fd > maxF) {
                maxF = fd;
            }
            polys += v.polys;
            px += v.pixels;
        }
        long dt = System.currentTimeMillis() - t0;
        long dMem = m0 - rt.freeMemory();
        v.prof = null;
        // чистая физика (записанные нажатия) и отдельно автопилот
        Car cRec = new Car(t);
        Pilot pRec = new Pilot();
        int[] ins = new int[500];
        long tb0 = System.currentTimeMillis();
        for (int i = 0; i < 500; i++) {
            ins[i] = pRec.input(cRec);
            cRec.step(ins[i]);
        }
        long db = System.currentTimeMillis() - tb0;
        Car c2 = new Car(t);
        long t1 = System.currentTimeMillis();
        for (int i = 0; i < 500; i++) {
            c2.step(ins[i]);
        }
        long dp = System.currentTimeMillis() - t1;
        return (dt / n) + " мс/кадр (пик " + maxF + "; фон " + (pr[0] / n) + "/дор " + (pr[1] / n) + "/мир "
            + (pr[2] / n) + "), физ " + (dp * 2) + " мкс (бот " + (db * 2) + "), " + (polys / n) + " мн., "
            + (px / n) + " пикс., dMem " + (dMem > 0 ? dMem : 0) + "Б";
    }

    /** Проверка 4 пресетов физики на асфальте (поворот + ручник + выход газом). */
    public static String presets() throws Exception {
        Track t = new Track(2);
        for (int i = 0; i < t.n; i++) {
            t.surf[i] = (byte) games.racecore.Surf.ASPHALT;
        }
        t.offSurf = games.racecore.Surf.ASPHALT;
        t.wall = 2000 * games.racecore.Mth.ONE;
        StringBuffer sb = new StringBuffer();
        for (int p = 0; p < games.racecore.Vehicle.PHYS_N; p++) {
            Car c = new Car(t, 1);
            c.phys = p;
            c.u = 18 * games.racecore.Mth.ONE;
            for (int i = 0; i < 133; i++) {
                int in = games.racecore.Vehicle.K_GAS;
                if (i < 35) {
                    in |= games.racecore.Vehicle.K_RIGHT;
                } else if (i < 53) {
                    in |= games.racecore.Vehicle.K_RIGHT | games.racecore.Vehicle.K_HAND;
                }
                c.step(in);
            }
            int kmh = c.kmh();
            int ar = (c.r < 0 ? -c.r : c.r) * 100 >> 16;
            if (p > 0) {
                sb.append(", ");
            }
            sb.append(games.racecore.Vehicle.PHYS_NAME[p]).append(' ').append(kmh).append("км/ч");
            if (p > 0 && (kmh < 50 || ar > 25)) {
                throw new Exception("пресет " + games.racecore.Vehicle.PHYS_NAME[p] + ": " + kmh + " км/ч, r=" + ar);
            }
        }
        return sb.toString();
    }
}
