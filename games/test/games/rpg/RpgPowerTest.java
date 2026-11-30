package games.rpg;

import javax.microedition.lcdui.Display;

import games.GameHost;

/**
 * Экономия батареи: решения потока (plan) и настоящий поток - сколько кадров в секунду на стоящей
 * карте, что после тайм-аута без нажатий и на скрытом экране поток ждёт в wait() и кадров нет,
 * нажатие и показ экрана будят, «Экономия» выключает тихие анимации и промежуточные кадры.
 */
public class RpgPowerTest {
    public static void main(String[] args) throws Exception {
        RpgGame g = new RpgGame();
        g.init(new GameHost() {
            public void exitGame() {
            }

            public Display display() {
                return null;
            }
        });
        Engine e = g.e;
        e.newGame(1);
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        e.banner = 0;
        e.toastT = 0;
        long now = System.currentTimeMillis();
        // ---------- решения без потока ----------
        g.showNotify(); // время последнего нажатия = сейчас
        int t0 = e.tick;
        Check.eq("стоящая карта: тихая анимация раз в 150 мс", RpgGame.IDLE, g.plan(now));
        Check.ok("и тик логики был", e.tick == t0 + 1);
        Check.eq("через 30 с без нажатий - ждать", RpgGame.WAIT, g.plan(now + RpgGame.idleMs + 10));
        e.mode = Engine.M_MENU;
        Check.eq("меню - ждать сразу (кадр только по нажатию)", RpgGame.WAIT, g.plan(now));
        e.mode = Engine.M_STATUS;
        Check.eq("экран «Герои» - ждать сразу", RpgGame.WAIT, g.plan(now));
        e.mode = Engine.M_MAP;
        e.tryMove(3);
        Check.eq("шаг - полный темп 30 мс", RpgGame.FAST, g.plan(now));
        Check.eq("и промежуточный кадр", RpgGame.FAST, g.plan(now));
        Check.eq("промежуточный кадр рисуется со сдвигом", 1, g.sub);
        e.anim = 0;
        e.held = 0;
        e.eco = true;
        e.tryMove(2);
        boolean noHalf = true;
        for (int i = 0; i < Engine.STEP; i++) {
            noHalf &= g.plan(now) == RpgGame.SLOW && g.sub == 0;
        }
        Check.ok("«Экономия»: шаг только тиками раз в 60 мс, без промежуточных кадров", noHalf);
        e.anim = 0;
        Check.eq("«Экономия»: стоящая карта - ждать сразу", RpgGame.WAIT, g.plan(now));
        e.eco = false;
        e.startBattle(new int[] {0}, true);
        Check.eq("въезд в бой - полный темп", RpgGame.FAST, g.plan(now));
        e.flash = 0;
        Check.eq("выбор приказа в бою - тихая анимация", RpgGame.IDLE, g.plan(now));
        e.bt.pick(Battle.C_DEFEND, 0, 0);
        e.battleAdvance();
        Check.eq("ход раунда - полный темп", RpgGame.FAST, g.plan(now + RpgGame.idleMs + 10));
        e.bt = null;
        e.mode = Engine.M_MAP;
        g.hideNotify();
        int t1 = e.tick;
        Check.ok("скрытый экран - ждать, без тиков", g.plan(now) == RpgGame.WAIT && e.tick == t1);
        g.showNotify();
        // ---------- настоящий поток ----------
        RpgGame.idleMs = 1500;
        e.mode = Engine.M_MAP;
        g.start();
        Thread.sleep(200);
        int r0 = g.repaints, l0 = g.loops;
        Thread.sleep(1000);
        int fps = g.repaints - r0, wakes = g.loops - l0;
        System.out.println("  стоящая карта, первые секунды: " + fps + " кадров/с, " + wakes + " пробуждений/с");
        Check.ok("тихая анимация 5..8 кадров/с (" + fps + ")", fps >= 5 && fps <= 8);
        Thread.sleep(800);
        int r1 = g.repaints, l1 = g.loops;
        Thread.sleep(1000);
        System.out.println("  после тайм-аута: " + (g.repaints - r1) + " кадров/с, " + (g.loops - l1)
            + " пробуждений/с, поток ждёт: " + g.waiting + " (" + g.thread.getState() + ")");
        Check.ok("после тайм-аута поток ждёт в wait(), кадров нет", g.waiting && g.repaints == r1 && g.loops == l1
            && g.thread.getState() == Thread.State.WAITING);
        g.press(-4);
        g.release(-4);
        Thread.sleep(400);
        Check.ok("нажатие будит поток: шаг нарисован", !g.waiting && g.repaints > r1);
        g.hideNotify();
        Thread.sleep(300);
        int r2 = g.repaints, l2 = g.loops;
        Thread.sleep(1000);
        System.out.println("  скрытый экран: " + (g.repaints - r2) + " кадров/с, " + (g.loops - l2) + " пробуждений/с");
        Check.ok("скрытый экран: поток ждёт, кадров и пробуждений нет", g.waiting && g.repaints == r2 && g.loops == l2);
        g.showNotify();
        Thread.sleep(300);
        Check.ok("показ экрана будит и перерисовывает", g.repaints > r2);
        // меню: только по нажатию
        g.press(-7);
        Thread.sleep(300);
        int r3 = g.repaints;
        Thread.sleep(700);
        Check.ok("меню: без нажатий кадров нет, поток ждёт", e.mode == Engine.M_MENU && g.repaints == r3 && g.waiting);
        g.press(-7);
        // «Экономия» через меню паузы, хранится в сохранении
        g.press(-7);
        for (int i = 0; i < Engine.MENU_ECO; i++) {
            g.press(-2);
            g.release(-2);
        }
        g.press(-5);
        Check.ok("«Экономия» включается в меню паузы", e.eco && (e.p.flags & Party.F_ECO) != 0);
        g.press(-7);
        Thread.sleep(2300); // сообщение «Экономия: вкл» гаснет за 1,8 с
        int r4 = g.repaints;
        Thread.sleep(700);
        Check.ok("«Экономия»: стоящая карта не перерисовывается, поток ждёт", g.repaints == r4 && g.waiting);
        e.saveGame();
        Engine f = new Engine(e.font, 114, 1);
        f.lastSave = e.lastSave;
        Check.ok("настройка в сохранении (версия та же)", f.continueGame() && f.eco && e.lastSave[0] == Party.VERSION);
        g.stop();
        g.thread.join(1000);
        Check.ok("stop() будит и завершает поток", !g.thread.isAlive());
        Check.done("RpgPowerTest");
    }
}
