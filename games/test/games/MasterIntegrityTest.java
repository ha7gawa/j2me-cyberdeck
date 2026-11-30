package games;

/**
 * Сводный ПК-тест целостности всего сборника Games:
 * прогоняет все 17 детерминированных CRC-32 эталонов из GameSelfTests
 * по всем 8 играм + пресеты Ралли + Башня Пепла Лучины + самопроверку Z-буфера.
 */
public final class MasterIntegrityTest {

    private static int ok, fail;

    private static void checkEq(String name, String got, String exp) {
        if (exp.equals(got)) {
            ok++;
            System.out.println("OK   " + name + " (" + got + ")");
        } else {
            fail++;
            System.out.println("FAIL " + name + "\n  got: " + got + "\n  exp: " + exp);
        }
    }

    private static void checkNonEmpty(String name, String s) {
        if (s != null && s.length() > 0) {
            ok++;
            System.out.println("OK   " + name + " -> " + s);
        } else {
            fail++;
            System.out.println("FAIL " + name + " (empty)");
        }
    }

    public static void main(String[] args) throws Exception {
        long t0 = System.currentTimeMillis();
        checkEq("Цех: карта и 400 тиков", games.factory.SelfCheck.fingerprint(), GameSelfTests.FACTORY);
        checkEq("Цех: карты, заказы, наука", games.factory.SelfCheck.economy(), GameSelfTests.FACTORY_ECO);
        checkEq("Цех: энергосеть и контроллер", games.factory.SelfCheck.power(), GameSelfTests.FACTORY_PWR);
        checkEq("Цех: изометрия", games.factory.SelfCheck.iso(), GameSelfTests.FACTORY_ISO);
        checkEq("Цех: кадры 3D", games.factory.SelfCheck.view3d(), GameSelfTests.FACTORY_3D);

        checkEq("Твердь: остров 48x48x24", games.voxel.SelfCheck.fingerprint(), GameSelfTests.VOXEL);
        checkEq("Твердь: редактирование лучом", games.voxel.SelfCheck.edit(), GameSelfTests.VOXEL_EDIT);
        checkEq("Твердь: кадры 3D", games.voxel.SelfCheck.render(), GameSelfTests.VOXEL_3D);
        checkEq("Твердь: Поход по сценарию", games.voxel.SelfCheck.quest(), GameSelfTests.VOXEL_QUEST);
        checkEq("Твердь: живой мир и лампы", games.voxel.SelfCheck.life(), GameSelfTests.VOXEL_LIFE);

        checkEq("Недра: мир 256x64", games.blocks.SelfCheck.fingerprint(), GameSelfTests.BLOCKS);
        checkEq("Подземелье: поход и 60 шагов", games.rogue.SelfCheck.fingerprint(), GameSelfTests.ROGUE);
        checkEq("Сказ: сохранение отряда", games.rpg.SelfCheck.fingerprint(), GameSelfTests.RPG);

        checkEq("Ралли: физика, 3 привода", games.rally.SelfCheck.fingerprint(), GameSelfTests.RALLY);
        checkEq("Ралли: кадры 3D", games.rally.SelfCheck.view3d(), GameSelfTests.RALLY_3D);
        checkNonEmpty("Ралли: пресеты физики", games.rally.SelfCheck.presets());

        checkEq("Неонград: заезды и дрифт/драг", games.neon.SelfCheck.race(), GameSelfTests.NEON);
        checkEq("Неонград: ночные кадры 3D", games.neon.SelfCheck.view3d(), GameSelfTests.NEON_3D);
        checkEq("Неонград: карьера и тюнинг", games.neon.SelfCheck.career(), GameSelfTests.NEON_CAREER);

        checkEq("Лучина: бой и боссы", games.luchina.SelfCheck.combat(), GameSelfTests.LUCHINA_COMBAT);
        checkEq("Лучина: мир и смерть", games.luchina.SelfCheck.world(), GameSelfTests.LUCHINA_WORLD);
        checkEq("Лучина: кадры 3D", games.luchina.SelfCheck.render(), GameSelfTests.LUCHINA_3D);
        checkNonEmpty("Лучина: Башня Пепла (1..9)", games.luchina.SelfCheck.tower());

        if (games.racecore.Gfx.selfCheckZ()) {
            ok++;
            System.out.println("OK   racecore.Gfx.selfCheckZ()");
        } else {
            fail++;
            System.out.println("FAIL racecore.Gfx.selfCheckZ()");
        }

        long dt = System.currentTimeMillis() - t0;
        System.out.println("ИТОГ MasterIntegrityTest: " + ok + " OK, " + fail + " FAIL (" + dt + " мс)");
        if (fail > 0) {
            System.exit(1);
        }
    }
}
