package games.neon;

import games.racecore.Mth;

/**
 * Трассы и соперники: кольца замкнуты (стык круга - как соседние точки), трасса не подходит к себе,
 * гоночная линия в пределах дороги; соперники проходят все заезды карьеры без возвратов на дорогу и
 * не застревают; касания не роняют скорость надолго; резинка скромная; всё повторяется бит в бит.
 * Плюс игра клавишами: титул, карта, заезд, пауза, итоги, деньги.
 */
public class AiTest {
    static final int ONE = Mth.ONE;

    public static void main(String[] a) {
        for (int d = 0; d < City.ND; d++) {
            for (int l = 0; l < 3; l++) {
                City t = new City(d, l);
                String nm = t.title();
                if (l == City.LOOP) {
                    int i = City.PRE + t.L - 1;
                    long dx = t.px[i + 1] - t.px[i], dz = t.pz[i + 1] - t.pz[i];
                    int step = (int) (Mth.isqrt(dx * dx + dz * dz));
                    T.check(nm + ": круг замкнут (стык - шаг 4 м +-5 см)", Math.abs(step - 4 * ONE) < ONE / 20,
                        (step * 100 >> 16) + " см, круг " + t.lapMeters + " м");
                }
                // не подходит к себе ближе двух фасадов
                int lim = layoutSpan(t);
                long best = Long.MAX_VALUE;
                for (int i = 0; i < lim; i += 2) {
                    for (int j = i + 30; j < lim; j += 2) {
                        if (l == City.LOOP && lim - (j - i) < 30) {
                            continue;
                        }
                        long dx = (t.px[i] - t.px[j]) >> 8, dz = (t.pz[i] - t.pz[j]) >> 8;
                        best = Math.min(best, dx * dx + dz * dz);
                    }
                }
                int md = (int) (Mth.isqrt(best) >> 8);
                T.check(nm + ": улицы не подходят друг к другу ближе двух фасадов", md > 2 * (t.side >> 16) + 4,
                    md + " м, длина " + t.meters + " м");
                boolean in = true;
                for (int j = 0; j < t.L; j++) {
                    in &= Mth.abs(t.line[j]) < t.halfW - ONE;
                }
                T.check(nm + ": гоночная линия на дороге", in);
            }
        }
        // ---- все заезды карьеры: соперники и игрок-автопилот ----
        for (int ev = 0; ev < Career.NEV; ev++) {
            Career cr = new Career();
            Race r = cr.makeRace(ev);
            Ai p = new Ai(42000);
            p.band = false;
            p.drifter = r.mode == Race.DRIFT;
            r.go();
            int[] slow = new int[r.nc];
            int stuckMax = 0;
            while (!r.over || (r.steps < Race.MAX_STEPS && !allDone(r) && r.mode != Race.DRIFT)) {
                int in = r.mode == Race.DRAG ? dragIn(r.cars[0]) : p.input(r.cars[0], r);
                r.step(in);
                for (int k = 0; k < r.nc; k++) {
                    Car c = r.cars[k];
                    if (!c.finished && c.kmh() < 5) {
                        slow[k]++;
                        stuckMax = Math.max(stuckMax, slow[k]);
                    } else {
                        slow[k] = 0;
                    }
                }
                if (r.steps > Race.MAX_STEPS) {
                    break;
                }
            }
            int resets = 0;
            boolean all = true;
            for (int k = 0; k < r.nc; k++) {
                resets += r.cars[k].resets;
                all &= r.cars[k].finished || r.mode == Race.DRIFT;
            }
            T.check(Career.evName(ev) + ": все доехали, без возвратов на дорогу, не стояли дольше 3 с",
                all && resets == 0 && stuckMax < 150, "шагов " + r.steps + ", возвратов " + resets + ", стоял "
                + stuckMax + ", касаний " + r.contacts + ", место игрока " + r.place(0));
        }
        // ---- повторяемость заезда с соперниками и касаниями ----
        String a1 = SelfCheck.run(Career.EV_PER, 2000, false), a2 = SelfCheck.run(Career.EV_PER, 2000, false);
        T.check("заезд с соперниками повторяется бит в бит", a1.equals(a2), a1);
        // ---- резинка скромная: время соперника с ней и без неё отличается мало ----
        int[] tm = new int[2];
        for (int b = 0; b < 2; b++) {
            Career cr = new Career();
            Race r = cr.makeRace(Career.E_CIRCUIT);
            r.ai[1].band = b == 1;
            r.go();
            while (!r.cars[1].finished && r.steps < Race.MAX_STEPS) {
                r.step(0);         // игрок стоит: резинка тормозит лидера
            }
            tm[b] = r.cars[1].finishStep;
        }
        T.check("резинка скромная: лидер далеко впереди теряет не больше 8%", tm[1] >= tm[0]
            && (tm[1] - tm[0]) * 100 <= tm[0] * 8, "без " + tm[0] * 2 / 100 + " с, с ней " + tm[1] * 2 / 100 + " с");

        // ---- игра клавишами ----
        NeonGame g = T.game();
        g.press(-5);
        T.check("титул: 5 - карта", g.state == NeonGame.S_MAP);
        g.press(-4);
        T.check("карта: 6 - Центр закрыт, заезд не стартует", g.dist == 1);
        g.press(-5);
        T.check("закрытый район: 5 не стартует", g.state == NeonGame.S_MAP);
        g.press(-3);
        g.press(-5);
        T.check("карта: Порт, Кольцо - отсчёт", g.state == NeonGame.S_COUNT && g.ev == 0);
        T.drive(g, null, 3 * Car.HZ);
        T.check("после отсчёта - заезд", g.state == NeonGame.S_RACE);
        g.press(g.KEY_NUM2);
        T.drive(g, null, 50);
        T.check("газ держится до отпускания", g.race.cars[0].kmh() > 8, g.race.cars[0].kmh() + " км/ч");
        g.release(g.KEY_NUM2);
        g.press(g.KEY_STAR);
        T.drive(g, null, 1);
        T.check("* - на дорогу", g.race.cars[0].resets == 1 && g.race.cars[0].u == 0);
        g.press(-7);
        T.check("правая софт - пауза", g.state == NeonGame.S_PAUSE);
        g.press(-7);
        T.check("правая софт в паузе - назад в заезд", g.state == NeonGame.S_RACE);
        int m0 = g.career.money;
        Ai p = new Ai(46000);
        p.band = false;
        for (int i = 0; i < 15000 && g.state != NeonGame.S_RESULT; i++) {
            T.drive(g, p, 1);
        }
        T.check("заезд до конца - итоги, деньги и уважение начислены по месту", g.state == NeonGame.S_RESULT
            && g.career.money == m0 + Career.moneyFor(0, g.resPlace) && g.career.races == 1,
            "место " + g.resPlace + ", +" + g.resMoney + " р, уважение " + g.career.rep);
        T.check("итоги записаны в RMS", Career.mem.get(Career.KEY) != null);
        g.press(-5);
        T.check("итоги: «На карту»", g.state == NeonGame.S_MAP);
        g.press(-7);
        g.sel = 4;
        g.press(-5);
        T.check("титул: «Выход» - в меню сборника", T.exits == 1);
        T.done("AiTest");
    }

    static boolean allDone(Race r) {
        for (int k = 0; k < r.nc; k++) {
            if (!r.cars[k].finished) {
                return false;
            }
        }
        return true;
    }

    static int dragIn(Car c) {
        return Car.K_GAS | (c.shift == 0 && c.rpm >= c.sp.red * 90 / 100 ? Car.K_UP : 0);
    }

    static int layoutSpan(City t) {
        return t.layout == City.LOOP ? City.PRE + t.L : t.finish;
    }
}
