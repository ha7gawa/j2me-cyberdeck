package games.neon;

import java.awt.image.BufferedImage;

import games.racecore.Mth;

/**
 * Снимки главных экранов «Неонграда» (128x160) в папку args[0] и втрое крупнее в args[0]/x3:
 * титул, гараж (тюнинг и окраска), кольцо ночью (фонари, неон, отражения), дрифт со счётом, драг с
 * полосой переключения, нитро, итоги, карта карьеры; ещё спринт с попутными, порт, пауза, помощь.
 */
public class ScreenTest {
    static String dir;

    static BufferedImage snap(NeonGame g, String name) {
        BufferedImage im = T.shot(g);
        T.save(im, dir, name);
        System.out.println("     снимок " + name);
        return im;
    }

    static void start(NeonGame g, int ev) {
        g.startRace(ev);
        T.drive(g, null, 3 * Car.HZ);
    }

    public static void main(String[] a) {
        dir = a.length > 0 ? a[0] : "png";
        NeonGame g = T.game();
        T.drive(g, null, 220);
        BufferedImage im = snap(g, "01_title");
        T.check("титул: розовое название", T.count(im, 0xFF7AD8, 0, 0, 128, 20) > 30);
        T.check("титул: ночь - верх неба тёмный", T.bright(im, 0, 0, 128, 3) < 40, "" + T.bright(im, 0, 0, 128, 3));
        T.check("титул: меню выделено", T.count(im, NeonGame.C_SEL, 0, 90, 128, 160) > 150);

        // ---- гараж: тюнинг и окраска ----
        g.career.money = 20000;
        g.garage();
        snap(g, "02_garage_cars");
        g.press(g.KEY_NUM3);                 // вкладка «Тюнинг»
        g.press(-2);                         // турбина
        g.press(-4);                         // уровень 1 - предпросмотр
        im = snap(g, "03_garage_tuning");
        T.check("гараж/тюнинг: улучшение показано зелёным", T.count(im, NeonGame.C_GOOD, 0, NeonGame.GPANEL, 128, 120) > 5);
        g.press(-5);                         // купить
        T.check("гараж/тюнинг: турбина куплена", g.career.lv[0][Tune.P_TURBO] == 1 && g.career.money < 20000,
            g.career.money + " р");
        g.press(g.KEY_NUM3);                 // «Цвет»
        g.press(-4);                         // кузов: следующий цвет
        g.press(-2);
        g.press(-4);                         // диски
        g.press(-2);
        g.press(-4);                         // подсветка
        g.press(-4);
        g.press(-2);
        g.press(-4);                         // рисунок: полосы
        g.press(-4);                         // молния
        g.press(-2);
        g.press(-4);
        g.press(-4);                         // цвет рисунка
        im = snap(g, "04_garage_paint");
        T.check("гараж/цвет: рисунок и подсветка выбраны", g.career.col[0][Tune.C_DECAL] == 2
            && g.career.col[0][Tune.C_GLOW] == 2);

        // ---- кольцо Центра ночью ----
        Ai p = new Ai(42000);
        p.band = false;
        start(g, Career.EV_PER + Career.E_CIRCUIT);
        T.drive(g, p, 500);
        im = snap(g, "05_circuit_night");
        T.check("кольцо: заезд идёт", g.state == NeonGame.S_RACE);
        T.check("кольцо: много цветов (огни, окна, неон)", T.colors(im, 0, 0, 128, 120) > 60, T.colors(im, 0, 0, 128, 120) + "");

        // ---- порт ----
        start(g, Career.E_CIRCUIT);
        T.drive(g, p, 380);
        snap(g, "06_port");

        // ---- спринт с попутными ----
        start(g, Career.EV_PER + Career.E_SPRINT);
        for (int i = 0; i < 3000 && g.state == NeonGame.S_RACE; i++) {
            T.drive(g, p, 1);
            Race r = g.race;
            boolean near = false;
            for (int k = 0; k < r.tn; k++) {
                int ds = r.tS[k] - r.cars[0].s;
                near |= ds > 15 * Mth.ONE && ds < 30 * Mth.ONE;
            }
            if (near && i > 100) {
                break;
            }
        }
        snap(g, "07_sprint_traffic");

        // ---- дрифт: «Тайфун» (полный привод), водитель-дрифтер ----
        g.career.owned[Tune.TAIFUN] = true;
        g.career.car = Tune.TAIFUN;
        g.career.col[Tune.TAIFUN][Tune.C_GLOW] = 3;
        g.career.col[Tune.TAIFUN][Tune.C_DECAL] = 4;
        g.career.col[Tune.TAIFUN][Tune.C_BODY] = 2;
        start(g, Career.EV_PER + Career.E_DRIFT);
        Ai dr = new Ai(40000);
        dr.drifter = true;
        dr.band = false;
        for (int i = 0; i < 3500 && g.state == NeonGame.S_RACE; i++) {
            T.drive(g, dr, 1);
            Drift d = g.race.drift;
            if (d.pending > 600 && d.mult >= 2 && d.on && d.total > 0) {
                break;
            }
        }
        im = snap(g, "08_drift");
        T.check("дрифт: копится цепочка с множителем", g.race.drift.pending > 0 && g.race.drift.mult >= 2,
            g.race.drift.pending + " x" + g.race.drift.mult + ", всего " + g.race.drift.total);
        g.career.car = Tune.KOMETA;
        // ---- драг: старт и полоса переключения ----
        g.career.autoShift = false;
        g.startRace(Career.EV_PER + Career.E_DRAG);
        for (int i = 0; i < 3 * Car.HZ; i++) {
            g.held = i > 60 && i < 110 ? Car.K_GAS : 0;
            g.tick();
        }
        g.held = 0;
        for (int i = 0; i < 600 && g.state == NeonGame.S_RACE; i++) {
            Car c = g.race.cars[0];
            if (c.gear == 2 && c.rpm > c.sp.red * 86 / 100 && c.shift == 0) {
                break;
            }
            if (c.rpm >= c.sp.red * 90 / 100 && c.shift == 0) {
                g.tapped |= Car.K_UP;
            }
            g.tick();
        }
        im = snap(g, "09_drag");
        T.check("драг: зелёное окно на полосе оборотов", T.count(im, 0x1E6A2A, 0, 120, 128, 140) > 10
            || T.count(im, NeonGame.C_GOOD, 0, 120, 128, 140) > 10);

        // ---- нитро на Эстакаде ----
        g.career.lv[0][Tune.P_NITRO] = 2;
        g.career.own[0][Tune.P_NITRO] = 2;
        start(g, 2 * Career.EV_PER + Career.E_CIRCUIT);
        T.drive(g, p, 300);
        g.tapped |= Car.K_NITRO;
        T.drive(g, p, 30);
        im = snap(g, "10_nitro");
        T.check("нитро горит", g.race.cars[0].burning());
        T.check("нитро: голубое пламя и линии", T.count(im, 0xB0D0FF, 0, 20, 128, 140) > 20);

        // ---- итоги: доехать кольцо Порта ----
        start(g, Career.E_CIRCUIT);
        for (int i = 0; i < 12000 && g.state != NeonGame.S_RESULT; i++) {
            T.drive(g, p, 1);
        }
        im = snap(g, "11_results");
        T.check("итоги: экран итогов, деньги начислены", g.state == NeonGame.S_RESULT && g.resMoney >= 0,
            "место " + g.resPlace + ", +" + g.resMoney + " р");

        // ---- карта карьеры ----
        g.career.rep = 140;
        g.career.bosses = 1;
        g.career.place[0] = 1;
        g.career.place[1] = 2;
        g.career.place[2] = 1;
        g.map();
        g.press(-2);
        im = snap(g, "12_career_map");
        T.check("карта: экран карты", g.state == NeonGame.S_MAP);

        // ---- пауза, помощь ----
        start(g, Career.EV_PER + Career.E_CIRCUIT);
        g.press(-7);
        snap(g, "13_pause");
        T.check("пауза", g.state == NeonGame.S_PAUSE);
        g.title();
        g.sel = 3;
        g.press(-5);
        snap(g, "14_help");
        T.check("помощь", g.state == NeonGame.S_HELP);
        T.done("ScreenTest");
    }
}
