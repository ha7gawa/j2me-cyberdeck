package games.rpg;

/** Мини-проверялка для тестов: строки OK/FAIL и итог, код выхода 1 при ошибках. */
final class Check {
    static int pass, fail;

    static void ok(String name, boolean cond) {
        if (cond) {
            pass++;
            System.out.println("OK   " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name);
        }
    }

    static void eq(String name, long want, long got) {
        ok(name + " (ждали " + want + ", вышло " + got + ")", want == got);
    }

    static void done(String suite) {
        System.out.println("ИТОГ " + suite + ": пройдено " + pass + ", ошибок " + fail);
        if (fail > 0) {
            System.exit(1);
        }
    }
}
