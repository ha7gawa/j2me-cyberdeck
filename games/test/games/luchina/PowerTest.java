package games.luchina;

import javax.microedition.lcdui.Canvas;

/**
 * Экономия батареи «Лучины»:
 * - в бою: до 25 к/с (с «Экономией» — ~15 к/с);
 * - простой в тихом месте: через 3 с — 4 к/с, через 30 с — 0 к/с и поток в wait();
 * - пауза, меню, справка, скрытый экран — 0 к/с и поток в wait();
 * - навигация по меню идёт частичным выводом (partials растёт, blits нет);
 * - stop() завершает поток.
 */
public class PowerTest {
    static void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    static boolean waits(LuchinaGame g) {
        for (int i = 0; i < 40 && !g.waiting; i++) {
            sleep(50);
        }
        return g.waiting;
    }

    static int fps(LuchinaGame g, int ms) {
        int f0 = g.frames;
        sleep(ms);
        return (g.frames - f0) * 1000 / ms;
    }

    public static void main(String[] a) {
        LuchinaGame g = T.game();
        g.start();
        // 1) титул крутится, потом при простое засыпает в wait()
        int fTitle = fps(g, 500);
        T.check("титул живой (" + fTitle + " к/с)", fTitle >= 4 && fTitle <= 12);
        g.idle = LuchinaGame.DEMO_IDLE;
        boolean wTitle = waits(g);
        int fTitleIdle = fps(g, 400);
        T.check("титул после простоя: 0 к/с, поток в wait()", wTitle && fTitleIdle == 0, fTitleIdle + " к/с");

        // 2) вход в игру: обычный режим (~25 к/с) и «Экономия» (~15 к/с)
        T.tap(g, -5);
        SelfCheck.calm(g.sim, -1);
        sleep(120);
        int fPlay = fps(g, 600);
        T.check("бой (обычный): 18..28 к/с", fPlay >= 18 && fPlay <= 28, fPlay + " к/с");

        g.store.eco = true;
        g.sim.quietT = 0;
        sleep(120);
        int fEco = fps(g, 600);
        T.check("бой («Экономия»): 11..17 к/с", fEco >= 11 && fEco <= 17, fEco + " к/с");
        g.store.eco = false;

        // 3) тихое место: через 3 с — 4 к/с, через 30 с — 0 к/с и wait()
        g.sim.quietT = LuchinaGame.QUIET_SLOW;
        sleep(100);
        int fQuiet = fps(g, 800);
        T.check("тихое место (3 с): ~4 к/с", fQuiet >= 2 && fQuiet <= 6, fQuiet + " к/с");

        g.sim.quietT = LuchinaGame.QUIET_STOP;
        boolean wQuiet = waits(g);
        int fStop = fps(g, 500);
        T.check("тихое место (30 с): 0 к/с, поток в wait()", wQuiet && fStop == 0, fStop + " к/с");

        // клавиша будит
        T.tap(g, Canvas.KEY_NUM7);
        sleep(120);
        int fWake = fps(g, 400);
        T.check("клавиша будит из тишины", !g.waiting && fWake >= 10, fWake + " к/с");

        // 4) пауза: 0 к/с, wait(), навигация — частичный вывод без полной перерисовки
        g.press(-7);
        sleep(80);
        boolean wPause = waits(g);
        int fPause = fps(g, 400);
        T.check("пауза: 0 к/с, поток в wait()", wPause && fPause == 0, fPause + " к/с");

        int b0 = g.blits, p0 = g.partials;
        T.tap(g, Canvas.KEY_NUM8);
        for (int i = 0; i < 40 && g.partials == p0; i++) {
            sleep(25);
        }
        boolean wMenu = waits(g);
        T.check("стрелка в меню: частичный вывод и снова wait()",
            wMenu && g.partials == p0 + 1 && g.blits == b0, "partials +" + (g.partials - p0) + ", blits +" + (g.blits - b0));

        // 5) экран скрыт — wait() и 0 к/с
        g.press(-7); // вернуться в игру
        sleep(120);
        g.hideNotify();
        boolean wHide = waits(g);
        int fHide = fps(g, 400);
        T.check("экран скрыт: 0 к/с, поток в wait()", wHide && fHide == 0, fHide + " к/с");
        g.showNotify();
        waits(g); // после hideNotify игра перешла в паузу

        // 6) stop() завершает поток
        g.stop();
        for (int i = 0; i < 40 && g.loop.isAlive(); i++) {
            sleep(50);
        }
        T.check("stop(): поток завершился", !g.loop.isAlive());
        System.out.println("     замер к/с: бой " + fPlay + ", экономия " + fEco + ", тихо " + fQuiet
            + ", пауза/скрыт/простой 0");
        T.done("PowerTest");
    }
}
