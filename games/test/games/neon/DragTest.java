package games.neon;

import games.racecore.CarSpec;
import games.racecore.Mth;

/**
 * Драг: окна переключения на полоске оборотов (рано / идеально / поздно), старт по оборотам к
 * зелёному свету, ручная коробка; идеальные переключения и старт действительно быстрее; соперник
 * доезжает; «Драг: автомат» в настройках.
 */
public class DragTest {
    static final int ONE = Mth.ONE;

    /** Заезд драга: переключаться на pct% отсечки, старт с оборотами rev; время до финиша (шаги). */
    static int run(int pct, int rev) {
        Career cr = new Career();
        Race r = cr.makeRace(Career.EV_PER + Career.E_DRAG);
        r.rev = rev;
        r.go();
        Car c = r.cars[0];
        while (!r.over) {
            int in = Car.K_GAS;
            if (c.shift == 0 && c.rpm >= c.sp.red * pct / 100) {
                in |= Car.K_UP;
            }
            r.step(in);
        }
        return c.finished ? c.finishStep : 99999;
    }

    public static void main(String[] a) {
        int red = 7000;
        T.check("переключение на 80% - рано", Race.shiftGrade(red * 80 / 100, red) == Race.EARLY);
        T.check("переключение на 84% - идеально (нижний край окна)", Race.shiftGrade(red * 84 / 100, red) == Race.PERFECT);
        T.check("переключение на 95% - идеально (верхний край)", Race.shiftGrade(red * 95 / 100, red) == Race.PERFECT);
        T.check("переключение на 96% - поздно", Race.shiftGrade(red * 96 / 100, red) == Race.LATE);
        T.check("старт: 50% оборотов - провал", Race.launchGrade(ONE / 2) == Race.BOG);
        T.check("старт: 65% - отлично", Race.launchGrade(ONE * 65 / 100) == Race.GOOD);
        T.check("старт: 90% - пробуксовка", Race.launchGrade(ONE * 9 / 10) == Race.SPIN);
        // обороты перед стартом: газ - вверх за 0.8 с, отпустил - вниз
        Career cr = new Career();
        Race r = cr.makeRace(Career.EV_PER + Career.E_DRAG);
        T.check("драг: ручная коробка у обоих", r.cars[0].manual && r.cars[1].manual);
        for (int i = 0; i < 20; i++) {
            r.countStep(Car.K_GAS);
        }
        int up = r.rev;
        for (int i = 0; i < 10; i++) {
            r.countStep(0);
        }
        T.check("до старта: газ поднимает обороты (полсекунды - половина), отпустил - падают",
            Math.abs(up - ONE / 2) < ONE / 100 && r.rev < up && r.cars[0].rpm < r.cars[0].sp.red, up * 100 / ONE + "% -> " + r.rev * 100 / ONE + "%");
        // идеальный старт и переключения быстрее
        int good = run(90, ONE * 65 / 100), early = run(70, ONE * 65 / 100), late = run(101, ONE * 65 / 100);
        T.check("переключения в окне быстрее ранних и у отсечки", good < early && good < late,
            "идеально " + good * 2 + ", рано " + early * 2 + ", у отсечки " + late * 2 + " сотых");
        int bog = run(90, ONE * 3 / 10), spin = run(90, ONE);
        T.check("старт в окне быстрее провала и пробуксовки", good < bog && good < spin,
            "отлично " + good * 2 + ", провал " + bog * 2 + ", пробуксовка " + spin * 2 + " сотых");
        // оценка и время переключения
        Race q = cr.makeRace(Career.EV_PER + Career.E_DRAG);
        q.rev = ONE * 65 / 100;
        q.go();
        T.check("старт отмечен (надпись) и даёт прибавку", q.launch == Race.GOOD && q.cars[0].extraT > 0);
        Car c = q.cars[0];
        while (c.rpm < c.sp.red * 90 / 100) {
            q.step(Car.K_GAS);
        }
        q.step(Car.K_GAS | Car.K_UP);
        T.check("идеальное переключение: короткое (0.04 с), отмечено", q.shiftGrade == Race.PERFECT && c.gear == 1
            && q.perfects == 1, "переключение " + c.shiftTime + " шагов");
        // соперник доезжает и на автомате тоже
        Race s = cr.makeRace(2 * Career.EV_PER + Career.E_DRAG);
        s.go();
        while (!s.over) {
            s.step(Car.K_GAS);
        }
        T.check("соперник драга доезжает 400 м (ручная коробка, переключается сам)", s.cars[1].finished
            && s.cars[1].gear >= 2, "за " + s.cars[1].finishStep * 2 + " сотых, " + (s.cars[1].gear + 1) + "-я");
        cr.autoShift = true;
        Race au = cr.makeRace(Career.EV_PER + Career.E_DRAG);
        T.check("«Драг: автомат» - у игрока автомат", !au.cars[0].manual);
        au.go();
        while (!au.over) {
            au.step(Car.K_GAS);
        }
        T.check("на автомате доезжает, передачи сами", au.cars[0].finished && au.cars[0].gear >= 2);
        // игра: в драге 2 - выше, 8 - ниже, газ сам
        NeonGame g = T.game();
        g.startRace(Career.EV_PER + Career.E_DRAG);
        T.drive(g, null, 3 * Car.HZ);
        CarSpec sp = g.race.cars[0].sp;
        for (int i = 0; i < 200 && g.race.cars[0].rpm < sp.red * 88 / 100; i++) {
            g.tick();
        }
        g.press(g.KEY_NUM2);
        g.tick();
        g.release(g.KEY_NUM2);
        for (int i = 0; i < 5; i++) {
            g.tick();
        }
        T.check("игра: 2 - передача выше, газ держится сам", g.race.cars[0].gear == 1 && g.race.cars[0].kmh() > 30,
            g.race.cars[0].kmh() + " км/ч");
        int gr = g.race.cars[0].gear;
        g.press(g.KEY_NUM2);
        for (int i = 0; i < 30; i++) {
            g.tick();
        }
        g.release(g.KEY_NUM2);
        T.check("игра: удержание 2 - одно переключение, не очередь", g.race.cars[0].gear <= gr + 1);
        g.press(g.KEY_NUM8);
        for (int i = 0; i < 6; i++) {
            g.tick();
        }
        T.check("игра: 8 - передача ниже", g.race.cars[0].gear < gr + 1);
        T.done("DragTest");
    }
}
