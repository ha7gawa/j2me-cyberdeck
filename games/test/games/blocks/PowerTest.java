package games.blocks;

/**
 * Экономия батареи. Простой без нажатий: кадры только при видимых изменениях (мелкая анимация
 * ~5,5 кадра в секунду первые 30 с, потом замирает); меню - только по нажатию; скрытая игра -
 * поток спит в wait(), ни одного прохода цикла. Настройка «Экономия» и её сохранение.
 * Шаги логики имитируются (1 шаг = 60 мс игрового времени), кадр рисуется, если игра его просит.
 */
public class PowerTest {
    /** n шагов без нажатий; вернуть число кадров (каждый кадр действительно рисуется). */
    static int run(BlocksGame g, int n) throws Exception {
        int f = 0;
        for (int i = 0; i < n; i++) {
            g.step();
            if (g.takeFrame()) {
                f++;
                Check.shot(g, null, "x");
            }
        }
        return f;
    }

    static String fps(int frames, int ticks) {
        int t = frames * 1000 * 10 / (ticks * BlocksGame.TICK_MS);
        return t / 10 + "." + t % 10;
    }

    public static void main(String[] a) throws Exception {
        // ---- пещера с факелами и светомохом: есть что мерцать
        BlocksGame g = new BlocksGame();
        g.init(null);
        // ход под землёй (неба нет), факелы через 5 клеток: ползунам негде появиться, но есть что мерцать
        World tw = DepthTest.tunnel(64, 64, 30, 40);
        for (int x = 2; x < 64; x += 5) {
            tw.set(x, 39, Blocks.TORCH);
        }
        Play p = new Play(tw);
        g.setup(p);
        Check.put(p, 32, 40);
        p.time = Play.DAY * 20 / 100;
        run(g, 20);
        // ползуны в освещённом месте не появятся; на всякий случай - не давать им жить
        int f1 = 0, f2 = 0;
        for (int i = 0; i < BlocksGame.IDLE_ANIM - 20; i++) {
            g.step();
            killMobs(p);
            if (g.takeFrame()) {
                f1++;
                Check.shot(g, null, "x");
            }
        }
        for (int i = 0; i < 500; i++) {
            g.step();
            killMobs(p);
            if (g.takeFrame()) {
                f2++;
                Check.shot(g, null, "x");
            }
        }
        System.out.println("пещера с факелами без нажатий: первые 30 с " + fps(f1, BlocksGame.IDLE_ANIM - 20)
            + " кадр/с, после 30 с " + fps(f2, 500) + " кадр/с (было 16,7)");
        Check.t("простой с мерцанием: ~5 кадров в секунду (не 16,7)", f1 * 1000 / ((BlocksGame.IDLE_ANIM - 20) * 60) >= 3
                && f1 * 1000 / ((BlocksGame.IDLE_ANIM - 20) * 60) <= 7);
        Check.t("после 30 с без нажатий анимация замирает: кадров почти нет", f2 <= 3);
        int fr = g.frames;
        g.press('5');
        g.release('5');
        Check.t("нажатие - сразу кадр", g.takeFrame());
        Check.t("после нажатия мерцание снова идёт", run(g, 60) >= 10);
        g.frames = fr;

        // ---- день на поверхности, стоим: рисовать нечего, кроме солнца раз в ~3 с
        BlocksGame d = new BlocksGame();
        d.init(null);
        World fw0 = Check.flat(128, 64, 30);
        for (int x = 0; x < 128; x++) {
            fw0.surf[x] = 30;
        }
        Play dp = new Play(fw0);
        d.setup(dp);
        dp.time = Play.DAY * 10 / 100;
        run(d, 30);
        int fd = run(d, 500);
        System.out.println("поверхность днём без нажатий: " + fps(fd, 500) + " кадр/с");
        Check.t("днём стоим: не больше 1 кадра в секунду", fd <= 30);

        // ---- ходьба: каждый шаг - кадр; «Экономия» - не чаще шага через шаг
        d.press(-4);
        int fw = run(d, 60);
        d.release(-4);
        dp.saver = true;
        d.press(-4);
        int fs = run(d, 60);
        d.release(-4);
        System.out.println("ходьба: " + fps(fw, 60) + " кадр/с, с «Экономией» " + fps(fs, 60) + " кадр/с");
        Check.t("ходьба рисуется каждым шагом (~16,7 кадра в секунду)", fw >= 55);
        Check.t("«Экономия»: при ходьбе кадров вдвое меньше (~8 в секунду)", fs <= 31 && fs >= 25);
        // «Экономия»: в пещере с факелами без нажатий мерцания нет
        g.setup(p);
        p.saver = true;
        run(g, 5);
        int fsave = 0;
        for (int i = 0; i < 200; i++) {
            g.step();
            killMobs(p);
            if (g.takeFrame()) {
                fsave++;
                Check.shot(g, null, "x");
            }
        }
        Check.t("«Экономия»: простой без мелкой анимации (" + fsave + " кадров за 12 с)", fsave <= 1);
        p.saver = false;

        // ---- меню: кадр только по нажатию
        g.press(-7);
        Check.t("пауза открыта, кадр по нажатию", g.screen == BlocksGame.S_PAUSE && g.takeFrame());
        Check.t("в меню без нажатий кадров нет", run(g, 100) == 0);
        for (int i = 0; i < BlocksGame.M_SAVER; i++) {
            g.press(-2);
        }
        g.press(-5);
        Check.t("пункт меню «Экономия» включает настройку", p.saver && g.takeFrame());
        Check.shot(g, args0(a), "19_pause_saver");
        g.press(-5);
        Check.t("повторно - выключает", !p.saver);
        g.press(-7);

        // ---- настоящий поток: скрыли - спит в wait(), ни проходов, ни кадров
        BlocksGame h = new BlocksGame();
        h.init(null);
        Play hp = new Play(Gen.make(3109));
        h.setup(hp);
        h.start();
        Thread.sleep(300);
        int l0 = h.loops;
        Check.t("в игре цикл идёт (" + l0 + " проходов за 0,3 с)", l0 > 2);
        h.hideNotify();
        Thread.sleep(200);
        int l1 = h.loops, fh0 = h.frames;
        Thread.sleep(500);
        Thread.State stt = h.thread.getState();
        System.out.println("скрыта: проходов за 0,5 с " + (h.loops - l1) + ", кадров " + (h.frames - fh0) + ", поток " + stt);
        Check.t("скрытая игра: поток в wait(), 0 проходов и 0 кадров", stt == Thread.State.WAITING && h.loops == l1
                && h.frames == fh0 && h.waits > 0);
        h.showNotify();
        Thread.sleep(200);
        Check.t("показали: один кадр меню паузы, дальше снова ждёт", h.frames == fh0 + 1
                && h.thread.getState() == Thread.State.WAITING);
        h.press(-2);
        Thread.sleep(200);
        Check.t("нажатие в меню будит поток: ещё один кадр", h.frames == fh0 + 2);
        h.stop();
        h.thread.join(2000);
        Check.t("stop() будит и завершает поток", !h.thread.isAlive());

        // ---- сохранение настройки: версия 3, запись версии 2 читается
        Play sv = new Play(Gen.make(99));
        sv.saver = true;
        byte[] e3 = Codec.encode(sv);
        Play r3 = Codec.decode(e3);
        Check.t("«Экономия» сохраняется (версия 3)", r3 != null && r3.saver && e3[4] == 3);
        byte[] e2 = new byte[e3.length - 1];
        System.arraycopy(e3, 0, e2, 0, 5);
        System.arraycopy(e3, 6, e2, 5, e3.length - 6);
        e2[4] = 2;
        Play r2 = Codec.decode(e2);
        Check.t("запись версии 2 (без байта настроек) читается, «Экономия» выключена", r2 != null && !r2.saver);
        byte[] bad = e3.clone();
        bad[5] = (byte) 0x80;
        Check.t("неизвестные биты настроек - запись отклоняется", Codec.decode(bad) == null);
        Check.done("PowerTest");
    }

    static String args0(String[] a) {
        return a.length > 0 ? a[0] : null;
    }

    static void killMobs(Play p) {
        for (int i = 0; i < Play.MOBS; i++) {
            p.mobs[i].alive = false;
        }
    }
}
