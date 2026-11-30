package games.voxel;

/**
 * Экономия батареи на настоящем потоке игры (ПК, реальное время):
 *  - на рассказе, паузе и в фоне поток спит в wait() (ни шагов, ни кадров);
 *  - стоишь и ничего не движется в кадре - кадр раз в секунду (свет дня), шаги логики идут;
 *  - поворот - кадр на каждый шаг (20 к/с), с «Экономией» - 15 к/с.
 * Было (первая «Твердь»): 19-20 кадров в секунду стоя на месте, на паузе - опрос раз в 40 мс.
 */
public class PowerTest {
    static VoxelGame g;

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            // не будет
        }
    }

    /** Кадров и шагов в секунду (в десятых) за ms миллисекунд. */
    static int[] measure(long ms) {
        int d0 = g.drawn, s0 = g.stepped;
        long t0 = System.currentTimeMillis();
        sleep(ms);
        long dt = System.currentTimeMillis() - t0;
        return new int[] {(int) ((g.drawn - d0) * 10000L / dt), (int) ((g.stepped - s0) * 10000L / dt)};
    }

    static boolean waiting() {
        Thread.State s = g.thread.getState();
        return s == Thread.State.WAITING;
    }

    public static void main(String[] a) {
        g = new VoxelGame();
        g.init(null);
        g.start();
        for (int i = 0; i < 100 && g.screen != VoxelGame.S_STORY; i++) {
            sleep(50);
        }
        Check.t("первый запуск без сохранения - рассказ «Похода»", g.screen == VoxelGame.S_STORY && g.play.quest);
        sleep(300);
        int[] story = measure(1000);
        Check.t("на рассказе поток ждёт в wait(), кадров и шагов 0 (" + story[0] + "/" + story[1] + ")",
                waiting() && story[0] == 0 && story[1] == 0);
        g.press('5');
        sleep(6000);   // заголовок задания уходит через 5 с
        int[] open = measure(5000);
        System.out.println("стоя на открытом месте (мшарики могут прыгать в кадре): " + open[0] / 10.0 + " к/с");
        // закрыть игрока в каменной комнате: в кадре ничего не движется
        synchronized (g.lock) {
            Play p = g.play;
            int x = p.x >> 8, y = p.y >> 8, z = p.z >> 8;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = -1; dy <= 3; dy++) {
                        boolean in = dx > -2 && dx < 2 && dz > -2 && dz < 2 && dy >= 0 && dy < 3;
                        p.w.set(x + dx, y + dy, z + dz, in ? Blk.AIR : Blk.STONE);
                    }
                }
            }
            p.x = (x << 8) + 128;
            p.z = (z << 8) + 128;
            p.bannerT = 0;
            p.msgT = 0;
            p.mobs.clear();
        }
        sleep(1500);
        int[] idle = measure(4000);
        System.out.println("стоя на месте: " + idle[0] / 10.0 + " к/с, шагов логики " + idle[1] / 10.0 + " в с");
        Check.t("стоя на месте - около 1 кадра в секунду (" + idle[0] / 10.0 + "), логика идёт (" + idle[1] / 10.0 + ")",
                idle[0] >= 5 && idle[0] <= 15 && idle[1] >= 170);
        g.press(-4);
        sleep(300);
        int[] turn = measure(2000);
        g.release(-4);
        System.out.println("поворот: " + turn[0] / 10.0 + " к/с");
        Check.t("поворот - кадр на каждый шаг (" + turn[0] / 10.0 + " к/с)", turn[0] >= 170);
        synchronized (g.lock) {
            g.play.eco = true;
        }
        g.press(-4);
        sleep(300);
        int[] eco = measure(2000);
        g.release(-4);
        System.out.println("поворот с «Экономией»: " + eco[0] / 10.0 + " к/с");
        Check.t("«Экономия» - не больше 15 к/с (" + eco[0] / 10.0 + ")", eco[0] >= 120 && eco[0] <= 155);
        synchronized (g.lock) {
            g.play.eco = false;
        }
        g.press(-7);
        sleep(300);
        int[] pause = measure(1500);
        Check.t("пауза: поток в wait(), 0 кадров и 0 шагов (" + pause[0] + "/" + pause[1] + ")",
                waiting() && pause[0] == 0 && pause[1] == 0);
        g.press(-7);
        sleep(300);
        g.hideNotify();
        sleep(300);
        int[] hid = measure(1000);
        Check.t("в фоне (звонок): пауза и wait() (" + hid[0] + "/" + hid[1] + ")", waiting() && hid[0] == 0
                && hid[1] == 0 && g.screen == VoxelGame.S_PAUSE);
        int d0 = g.drawn;
        g.showNotify();
        sleep(300);
        Check.t("вернулся из фона - меню на экране, мир стоит", g.screen == VoxelGame.S_PAUSE && waiting()
                && g.drawn == d0);
        g.stop();
        sleep(200);
        Check.t("stop() будит и завершает поток", !g.thread.isAlive());
        Check.done("PowerTest");
    }
}
