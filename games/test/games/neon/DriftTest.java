package games.neon;

import games.racecore.Mth;

/**
 * Правила очков дрифта (Drift) на заданных скоростях - без физики, по одному правилу; и в заезде:
 * дрифтер набирает очки, удар об ограждение сжигает цепочку, конец заезда отправляет её в копилку.
 */
public class DriftTest {
    static final int ONE = Mth.ONE;

    /** Скорости для угла deg градусов при скорости mps м/с. */
    static int u(int deg, int mps) {
        return (int) (Math.cos(Math.toRadians(deg)) * mps * ONE);
    }

    static int v(int deg, int mps) {
        return (int) (Math.sin(Math.toRadians(deg)) * mps * ONE);
    }

    public static void main(String[] a) {
        // ---- угол ----
        int worst = 0;
        for (int deg = 0; deg <= 89; deg++) {
            int b = Drift.angle(u(deg, 20), v(deg, 20));
            int got = (int) Math.round(Math.toDegrees(b / 65536.0));
            worst = Math.max(worst, Math.abs(got - deg));
        }
        T.check("угол заноса - с точностью до 1 градуса (0..89)", worst <= 1, "ошибка " + worst);
        T.check("угол: едет назад - разворот", Drift.angle(-5 * ONE, 3 * ONE) > Drift.MAX_B);

        // ---- очки за шаг ----
        Drift d = new Drift();
        int p = d.update(u(30, 20), v(30, 20), false, 0);
        T.check("30 градусов на 20 м/с: очки = угол * скорость вперёд / 16", p == (d.deg * (u(30, 20) >> 16)) >> 4
            && d.deg >= 29 && d.deg <= 30,
            p + " очков, угол " + d.deg);
        T.check("занос идёт, множитель x1", d.on && d.mult == 1 && d.pending == p);
        Drift e = new Drift();
        T.check("меньше 10 градусов - не занос", e.update(u(8, 20), v(8, 20), false, 0) == 0 && !e.on);
        T.check("медленнее 8 м/с - не занос", e.update(u(30, 6), v(30, 6), false, 0) == 0 && !e.on);
        T.check("в воздухе - не занос", e.update(u(30, 20), v(30, 20), true, 0) == 0);

        // ---- множитель ----
        Drift m = new Drift();
        for (int i = 0; i < Drift.MULT_EVERY - 1; i++) {
            m.update(u(30, 20), v(30, 20), false, 0);
        }
        T.check("через 2 с заноса - всё ещё x1", m.mult == 1);
        m.update(u(30, 20), v(30, 20), false, 0);
        T.check("2 с заноса - x2", m.mult == 2);
        for (int i = 0; i < 20 * 50; i++) {
            m.update(u(30, 20), v(30, 20), false, 0);
        }
        T.check("множитель не больше x5", m.mult == Drift.MULT_MAX);

        // ---- цепочка: перерыв меньше секунды держит, больше - в копилку ----
        Drift c = new Drift();
        for (int i = 0; i < 120; i++) {
            c.update(u(30, 20), v(30, 20), false, 0);
        }
        int pend = c.pending;
        for (int i = 0; i < Drift.CALM - 1; i++) {
            c.update(20 * ONE, 0, false, 0);
        }
        T.check("перерыв 0.98 с: цепочка жива, x2 сохранился", c.pending == pend && c.mult == 2 && c.total == 0);
        c.update(20 * ONE, 0, false, 0);
        T.check("перерыв 1 с: цепочка в копилку = очки * множитель", c.total == pend * 2 && c.pending == 0 && c.mult == 1,
            c.total + " = " + pend + " x2");

        // ---- удар и разворот сжигают ----
        Drift h = new Drift();
        for (int i = 0; i < 150; i++) {
            h.update(u(35, 18), v(35, 18), false, 0);
        }
        h.update(u(35, 18), v(35, 18), false, 2 * ONE);
        T.check("удар об ограждение: цепочка сгорела, x1, копилка не выросла", h.pending == 0 && h.mult == 1
            && h.total == 0 && h.lostT > 0);
        T.check("слабое касание (меньше 1 м/с) не сжигает", new Drift().update(u(30, 20), v(30, 20), false, ONE / 2) > 0);
        Drift s = new Drift();
        for (int i = 0; i < 60; i++) {
            s.update(u(40, 15), v(40, 15), false, 0);
        }
        s.update(u(100, 15), v(100, 15), false, 0);
        T.check("разворот (больше 80 градусов): цепочка сгорела", s.pending == 0 && s.total == 0);
        Drift f = new Drift();
        for (int i = 0; i < 60; i++) {
            f.update(u(30, 20), v(30, 20), false, 0);
        }
        int fp = f.pending;
        f.bank();
        T.check("конец заезда: цепочка в копилку", f.total == fp && f.best == fp);

        // ---- в заезде ----
        Career cr = new Career();
        cr.owned[Tune.TAIFUN] = true;
        cr.car = Tune.TAIFUN;
        Race r = cr.makeRace(Career.EV_PER + Career.E_DRIFT);
        Ai ai = new Ai(40000);
        ai.drifter = true;
        ai.band = false;
        r.go();
        int hits = 0;
        while (!r.over) {
            r.step(ai.input(r.cars[0], r));
            if (r.cars[0].hit > Drift.HIT) {
                hits++;
            }
        }
        T.check("дрифт в заезде: дрифтер на «Тайфуне» набрал очки, заезд кончился через 75 с", r.drift.total > 5000
            && r.steps == Race.DRIFT_STEPS, r.drift.total + " очков, лучшая цепочка " + r.drift.best + ", ударов " + hits);
        int pl = cr.placeOf(Career.EV_PER + Career.E_DRIFT, r);
        T.check("дрифт: место по порогам очков", pl >= 1 && pl <= 4, "место " + pl + " (пороги "
            + Career.DRIFT_T[1][0] + "/" + Career.DRIFT_T[1][1] + "/" + Career.DRIFT_T[1][2] + ")");
        T.done("DriftTest");
    }
}
