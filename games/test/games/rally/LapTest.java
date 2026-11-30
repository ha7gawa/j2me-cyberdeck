package games.rally;

import games.racecore.*;

/**
 * Этапы целиком: трасса не пересекает себя, у поворотов есть подсказки штурмана, автопилот
 * проходит каждый этап без возвратов на дорогу, отсечки по порядку; игра через клавиши -
 * титул, отсчёт, заезд, пауза, финиш, лучшее время и призрак в памяти, выход в меню сборника.
 */
public class LapTest {
    static final int ONE = Mth.ONE;

    public static void main(String[] a) {
        for (int st = 0; st < Track.count(); st++) {
            Track t = new Track(st);
            // ---- трасса ----
            long minD = Long.MAX_VALUE;
            for (int i = 0; i < t.n; i += 2) {
                for (int j = i + 30; j < t.n; j += 2) {
                    long dx = (t.px[i] - t.px[j]) >> 8, dz = (t.pz[i] - t.pz[j]) >> 8;
                    minD = Math.min(minD, dx * dx + dz * dz);
                }
            }
            int md = (int) (Mth.isqrt(minD) >> 8);
            T.check(t.name + ": трасса не подходит к себе ближе двух ограждений", md > 2 * (t.wall >> 16) + 4,
                "ближе всего " + md + " м, длина " + t.meters + " м");
            int corners = 0, noted = 0;
            for (int k = 0; k < t.nn; k++) {
                if (t.nG[k] != 0) {
                    noted++;
                }
            }
            for (int i = 1; i < t.n - 1; i++) {
                if (Mth.abs(t.curv[i]) > 1000 && Mth.abs(t.curv[i - 1]) <= 1000) {
                    corners++;
                }
            }
            T.check(t.name + ": подсказки штурмана на поворотах", noted >= corners - 1 && noted > 3,
                noted + " подсказок, " + corners + " поворотов");
            T.check(t.name + ": отсечки между стартом и финишем по порядку",
                t.start < t.cps[0] && t.cps[0] < t.cps[1] && t.cps[1] < t.finish);

            // ---- заезд автопилотом ----
            Car c = new Car(t);
            Pilot p = new Pilot();
            int maxK = 0;
            boolean inside = true;
            int steps = 0;
            for (int i = 0; i < 9000 && !c.finished; i++) {
                c.step(p.input(c));
                maxK = Math.max(maxK, c.kmh());
                inside &= Mth.abs(c.lat) <= t.wall + 1;
                steps++;
            }
            int avg = c.finished ? t.meters * 36 / (c.time() * 2 / 10) : 0;
            T.check(t.name + ": автопилот доехал до финиша", c.finished, Hud.timeText(c.time()) + ", средняя " + avg
                + " км/ч, макс. " + maxK + " км/ч");
            T.check(t.name + ": без возвратов на дорогу", c.penalty == 0);
            T.check(t.name + ": средняя скорость правдоподобна (40..120 км/ч)", avg >= 40 && avg <= 120);
            T.check(t.name + ": отсечки по порядку", c.splits[0] > 0 && c.splits[0] < c.splits[1]
                && c.splits[1] < c.finishTime);
            T.check(t.name + ": машина не выезжала за ограждение", inside);
        }

        // ---- игра через клавиши ----
        RallyGame g = T.game();
        g.press(-2);                       // вниз - второй этап
        T.check("титул: 8/вниз выбирает следующий этап", g.sel == 1 && g.stage == 1);
        g.press(-1);
        g.press(-5);                       // выбрать «Сосновый бор»
        T.check("выбор этапа - отсчёт", g.state == RallyGame.S_COUNT && g.stage == 0);
        g.press(KEY('2'));
        T.drive(g, null, 3 * Car.HZ);
        T.check("после отсчёта - заезд", g.state == RallyGame.S_RACE);
        T.drive(g, null, 50);
        T.check("клавиша газа держится до отпускания", g.car.kmh() > 10, g.car.kmh() + " км/ч");
        g.release(KEY('2'));
        g.press(KEY('*'));
        T.drive(g, null, 1);
        T.check("* - на дорогу со штрафом 5 с", g.car.penalty == Car.RESET_STEPS);
        g.press(-7);
        T.check("правая софт - пауза", g.state == RallyGame.S_PAUSE);
        int t0 = g.car.time();
        T.drive(g, null, 100);
        T.check("на паузе время стоит", g.car.time() == t0);
        g.press(-5);
        T.check("«Продолжить» - снова заезд", g.state == RallyGame.S_RACE);
        // доехать автопилотом
        Pilot p = new Pilot();
        for (int i = 0; i < 9000 && g.state == RallyGame.S_RACE; i++) {
            T.drive(g, p, 1);
        }
        T.check("финиш", g.state == RallyGame.S_FINISH && g.car.finished, "state " + g.state + " idx " + g.car.idx
            + "/" + g.track.finish + " " + g.car.kmh() + " км/ч lat " + (g.car.lat >> 16) + " held " + g.held);
        T.drive(g, null, 2 * Car.HZ + 1);
        T.check("лучшее время записано", g.store.best[g.car.type][0] == g.car.time() && Store.mem.get("rally") != null
            && Store.loadGhost(0, g.car.type) != null);
        Store s2 = new Store();
        s2.load();
        T.check("лучшее время читается заново", s2.best[g.car.type][0] == g.car.time() && s2.split[g.car.type][0][0] == g.car.splits[0]);
        g.press(-2);
        g.press(-5);
        T.check("финиш: «Выбор этапа» - на титул", g.state == RallyGame.S_TITLE);
        // настройки
        int ns = Track.count();
        g.sel = ns + RallyGame.I_OPT;
        g.press(-5);
        T.check("титул: «Настройки»", g.state == RallyGame.S_OPT);
        boolean ag = g.store.autoGas;
        g.press(-5);
        T.check("переключатель «Газ: сам»", g.store.autoGas != ag);
        g.press(-2);
        g.press(-2);
        boolean eco = g.store.eco;
        g.press(-4);
        T.check("переключатель «Экономия»", g.store.eco != eco && g.period() == 0);
        g.press(-7);
        T.check("настройки: правая софт - на титул", g.state == RallyGame.S_TITLE && g.sel == ns + RallyGame.I_OPT);
        g.store.eco = eco;
        g.sel = ns + RallyGame.I_EXIT;
        int ex = T.exits;
        g.press(-5);
        T.check("«Выход» - в меню сборника", T.exits == ex + 1);
        // «Газ: сам» выключен: без клавиши газа машина стоит
        g.store.autoGas = false;
        g.stage = 1;
        g.newRun();
        T.drive(g, null, 3 * Car.HZ + 100);
        T.check("газ клавишей: без нажатий машина стоит", g.car.kmh() == 0);
        g.press(KEY('3'));
        T.drive(g, null, 60);
        T.check("3 - газ с рулём вправо", g.car.kmh() > 5 && g.car.steer > 0, g.car.kmh() + " км/ч, руль " + (g.car.steer * 100 >> 16) + " state " + g.state + " held " + g.held);
        T.done("LapTest");
    }

    static int KEY(char c) {
        return c;
    }
}
