package games.rogue;

import java.util.Hashtable;

/**
 * Экономия батареи: поток анимации живёт только пока есть что оживлять, иначе спит в wait().
 * Меряем кадры анимации в секунду (рост anim): в первые секунды, после простоя, при скрытом
 * экране, с «Экономией»; проверяем, что после stop() поток кончается.
 */
public class PowerTest {
    static void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    /** Кадров анимации за ms миллисекунд, пересчитанных на секунду. */
    static int fps(RogueGame g, int ms) {
        int a0 = g.anim;
        sleep(ms);
        return (g.anim - a0) * 1000 / ms;
    }

    /** Подождать, пока поток уснёт (до 2 с). */
    static boolean waits(RogueGame g) {
        for (int i = 0; i < 40 && !g.waiting; i++) {
            sleep(50);
        }
        return g.waiting;
    }

    public static void main(String[] a) {
        Top.mem = new Hashtable();
        RogueGame.idleMs = 2000; // вместо 30 с - чтобы тест шёл быстро
        RogueGame g = new RogueGame();
        g.init(GameTest.HOST);
        g.newGame(2024); // в первой комнате два факела
        T.shot(g);
        long t0 = System.currentTimeMillis();
        g.start();
        int f1 = fps(g, 1000);
        System.out.println("     кадров/с: первые секунды " + f1);
        T.check("пошагово, но факелы живут: " + f1 + " кадров/с (5-8)", f1 >= 4 && f1 <= 8);
        sleep((int) Math.max(0, RogueGame.idleMs + 300 - (System.currentTimeMillis() - t0)));
        boolean w1 = waits(g);
        int f2 = fps(g, 1000);
        System.out.println("     кадров/с: после " + RogueGame.idleMs + " мс без клавиш " + f2);
        T.check("простой без клавиш: анимация стоит, поток в wait() (" + f2 + " кадров/с)", w1 && f2 == 0);

        g.press('5');
        T.shot(g);
        int f3 = fps(g, 800);
        T.check("клавиша будит: факелы снова горят (" + f3 + " кадров/с)", f3 >= 3 && !g.waiting);

        g.hideNotify();
        boolean w2 = waits(g);
        int f4 = fps(g, 1000);
        System.out.println("     кадров/с: экран скрыт " + f4);
        T.check("экран скрыт: 0 кадров/с, поток в wait()", w2 && f4 == 0);
        g.showNotify();
        int f5 = fps(g, 800);
        T.check("экран снова виден: анимация пошла (" + f5 + " кадров/с)", f5 >= 3);

        g.press(-7); // пауза
        T.shot(g);
        boolean w3 = waits(g);
        T.check("пауза: ничего не движется, поток в wait()", w3 && fps(g, 500) == 0);
        g.press(-7);
        T.shot(g);

        // «Экономия»: факелов нет, но удар доигрывается и поток снова засыпает
        Top.eco = true;
        g.wake();
        boolean w4 = waits(g);
        int fe = fps(g, 600);
        g.w.ev(World.EV_HURT, g.w.hx, g.w.hy, 3);
        g.view.takeEvents(g.w, g.anim);
        int a0 = g.anim;
        g.wake();
        sleep(200); // поток проснулся и играет вспышку
        boolean w5 = waits(g);
        int played = g.anim - a0;
        System.out.println("     кадров/с: «Экономия» " + fe + ", эффект удара доигран за " + played + " кадров");
        T.check("«Экономия»: без факелов 0 кадров/с; вспышка удара доиграна (" + played + " кадров) и снова wait()",
            w4 && fe == 0 && played >= 6 && played <= 10 && w5);
        Top.eco = false;

        g.stop();
        for (int i = 0; i < 20 && g.loop.isAlive(); i++) {
            sleep(50);
        }
        T.check("stop(): поток анимации кончается", !g.loop.isAlive());
        T.done("PowerTest");
    }
}
