package games.voxel;

/** Клавиши телефона в игре и в меню: цифры раньше джойстика, удержание, отпускание, софт-клавиши. */
public class KeysTest {
    static void steps(VoxelGame g, int n) {
        for (int i = 0; i < n; i++) {
            g.step();
        }
    }

    public static void main(String[] a) {
        Check.t("2/8/4/6 - ходьба", VoxelGame.bit('2') == Play.K_FWD && VoxelGame.bit('8') == Play.K_BACK
                && VoxelGame.bit('4') == Play.K_SL && VoxelGame.bit('6') == Play.K_SR);
        Check.t("джойстик: влево/вправо - поворот, вверх/вниз - взгляд, центр - сломать",
                VoxelGame.bit(-3) == Play.K_TL && VoxelGame.bit(-4) == Play.K_TR && VoxelGame.bit(-1) == Play.K_LU
                && VoxelGame.bit(-2) == Play.K_LD && VoxelGame.bit(-5) == Play.K_BREAK);
        Check.t("5 - сломать, 0 - поставить, # - прыжок, 7/9 - поворот", VoxelGame.bit('5') == Play.K_BREAK
                && VoxelGame.bit('0') == Play.K_PLACE && VoxelGame.bit('#') == Play.K_JUMP
                && VoxelGame.bit('7') == Play.K_TL && VoxelGame.bit('9') == Play.K_TR);

        VoxelGame g = new VoxelGame();
        g.init(null);
        Play p = new Play(Check.flat(8));
        Check.put(p, 24, 8, 24);
        g.setup(p);
        int z0 = p.z;
        g.press('2');
        steps(g, 5);
        Check.t("держать 2 - идёт вперёд", p.z > z0 + 150);
        g.release('2');
        int z1 = p.z;
        steps(g, 5);
        Check.t("отпустил 2 - стоит", p.z == z1);
        // короткое нажатие между шагами не теряется
        g.press('#');
        g.release('#');
        int y0 = p.y;
        g.step();
        Check.t("короткое нажатие # между шагами - всё равно прыжок", p.y > y0);
        steps(g, 30);
        g.press(-4);
        steps(g, 4);
        g.release(-4);
        Check.t("джойстик вправо - поворот", p.yaw > 0);
        int yaw = p.yaw;
        g.press('7');
        g.step();
        g.release('7');
        Check.t("7 - поворот влево", p.yaw < yaw);
        g.press(-2);
        steps(g, 3);
        g.release(-2);
        Check.t("джойстик вниз - взгляд вниз", p.look > 6);
        g.press('*');
        Check.t("* - смотреть прямо", p.look == 0);
        g.press(-2);
        steps(g, 20);
        g.release(-2);
        int v0 = p.w.version;
        g.press('5');
        g.step();
        g.release('5');
        Check.t("5 - блок сломан", p.w.version == v0 + 1);
        p.look = 10;
        p.yaw = 0;
        for (int x = 0; x < World.W; x++) {
            p.w.set(x, 9, 27, Blk.STONE);
        }
        p.aim();
        v0 = p.w.version;
        g.press('0');
        g.step();
        g.release('0');
        Check.t("0 - блок поставлен", p.w.version == v0 + 1);
        g.press('3');
        Check.t("3 - следующий слот", p.sel == 1);
        g.press('1');
        g.press('1');
        Check.t("1 - предыдущий (по кругу)", p.sel == Blk.HOT.length - 1);
        g.press(-6);
        Check.t("левая софт - «Вещи» (в песочнице - выбор блока)", g.screen == VoxelGame.S_INV);
        g.press(-4);
        g.press('5');
        Check.t("5 в «Вещах» песочницы - блок в слот панели", p.hot[p.sel] == VoxelGame.PAL[1] && p.hotVer == 1);
        int t1 = p.time;
        steps(g, 5);
        Check.t("в «Вещах» мир стоит", p.time == t1);
        g.press(-6);
        Check.t("левая софт - назад в игру", g.screen == VoxelGame.S_GAME);

        // меню: правая софт, навигация джойстиком и 2/8, «Сохранить»
        g.press(-7);
        Check.t("правая софт - пауза", g.screen == VoxelGame.S_PAUSE);
        int t0 = p.time;
        steps(g, 5);
        Check.t("на паузе мир стоит", p.time == t0);
        g.press('8');
        Check.t("8 в меню - вниз", g.menuSel == VoxelGame.M_QUEST);
        g.press('8');
        g.press('5');
        Check.t("«Сохранить» - назад в игру с сообщением", g.screen == VoxelGame.S_GAME && p.msg != null);
        g.press(-7);
        g.press(-1);
        Check.t("вверх по кругу - на «Выход»", g.menuSel == VoxelGame.MENU_N - 1);
        g.press(-1);
        g.press(-1);
        Check.t("пункт «Кадры/с»", g.menuSel == VoxelGame.M_FPS && g.menuLabel(VoxelGame.M_FPS).endsWith("нет"));
        g.press('5');
        Check.t("«Кадры/с» включает счётчик, меню остаётся", g.showFps && g.screen == VoxelGame.S_PAUSE);
        g.press('5');
        g.press(-1);
        g.press('5');
        Check.t("«Экономия» - да", p.eco && g.menuLabel(VoxelGame.M_ECO).endsWith("да"));
        g.press('5');
        Check.t("«Экономия» - снова нет", !p.eco && !g.showFps);
        g.press(-7);
        Check.t("правая софт - снова в игру", g.screen == VoxelGame.S_GAME);
        g.press('2');
        g.press(-7);
        Check.t("пауза сбрасывает удержание (не идёт сам после меню)", g.held == 0);
        g.press(-7);
        // «Новый мир» - подтверждение 5
        g.press(-7);
        g.press(-1);
        g.press(-1);
        g.press(-5);
        Check.t("«Новый мир» - вопрос", g.screen == VoxelGame.S_NEW);
        g.press(-5);
        Check.t("5 - новый остров в «Походе» с рассказом", g.screen == VoxelGame.S_STORY && g.play != p
                && g.play.quest);
        g.press('5');
        Check.t("5 - рассказ прочитан, игра идёт", g.screen == VoxelGame.S_GAME);
        Play qp = g.play;
        g.press(-7);
        g.press(-1);
        g.press(-1);
        g.press(-5);
        g.press('0');
        Check.t("0 - новая песочница без рассказа", g.screen == VoxelGame.S_GAME && g.play != qp && !g.play.quest);
        g.press(-7);
        g.press(-2);
        g.press(-5);
        Check.t("«Задания» из меню", g.screen == VoxelGame.S_QUEST);
        g.press(-7);
        Check.t("из заданий - в паузу", g.screen == VoxelGame.S_PAUSE);
        g.press(-7);
        // выход: без хоста просто возвращает true внутри; проверяем, что не падает
        g.press(-7);
        g.press(-1);
        boolean ok = true;
        try {
            g.press(-5);
            g.stop();
        } catch (Throwable e) {
            ok = false;
        }
        Check.t("«Выход» и stop() без RMS и меню не падают", ok);
        Check.done("KeysTest");
    }
}
