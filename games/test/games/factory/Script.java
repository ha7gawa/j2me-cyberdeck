package games.factory;

/**
 * Сценарий прохождения без экрана: игрок по шагам строит цех, ждёт, пока на складе хватит
 * на здание, и так до последней цели. Карта - обычная генерация, но участок вокруг Базы
 * расчищается и на него «подкладываются» месторождения, чтобы координаты были известны.
 */
final class Script {
    final World w;
    final int hx, hy;
    String fail;

    Script(long seed) {
        w = new World(seed);
        hx = w.hubX;
        hy = w.hubY;
        for (int y = 14; y < 34; y++) {
            for (int x = 6; x < 42; x++) {
                w.setTerrain(x, y, World.T_GROUND);
            }
        }
    }

    /** Подождать, пока хватит на здание, и построить. false - не дождались или нельзя. */
    boolean build(int x, int y, int type, int d) {
        int guard = 0;
        while (!w.canAfford(type) && guard < 20000) {
            w.tick();
            guard++;
        }
        int e = w.place(x, y, type, d);
        if (e != World.OK && fail == null) {
            fail = World.BNAME[type] + " (" + x + "," + y + ") код " + e;
        }
        return e == World.OK;
    }

    void belts(int x0, int y0, int x1, int y1, int d) {
        int x = x0, y = y0;
        while (true) {
            build(x, y, World.B_BELT, d);
            if (x == x1 && y == y1) {
                break;
            }
            x += x1 > x ? 1 : x1 < x ? -1 : 0;
            y += y1 > y ? 1 : y1 < y ? -1 : 0;
        }
    }

    /** Ждать уровня lvl не дольше max тиков; вернуть затраченные тики или -1. */
    int waitLevel(int lvl, int max) {
        int n = 0;
        while (w.level() < lvl && n < max) {
            w.tick();
            n++;
        }
        return w.level() >= lvl ? n : -1;
    }

    /** Модуль «руда + уголь -> печь»: бур на (x,y) вправо, печь справа, угольный бур сверху или снизу. */
    void smelter(int x, int y, int ore, boolean coalAbove) {
        int coalY = coalAbove ? y - 1 : y + 1;
        w.setTerrain(x, y, ore);
        w.setTerrain(x + 1, coalY, World.T_COAL);
        build(x, y, World.B_DRILL, 1);
        build(x + 1, y, World.B_FURNACE, 1);
        build(x + 1, coalY, World.B_DRILL, coalAbove ? 2 : 0);
    }

    /** Этап 0: железо и кирпич на Базу. */
    void stage0() {
        smelter(10, 23, World.T_IRON, true);
        belts(12, 23, 22, 23, 1);
        smelter(10, 24, World.T_STONE, false);
        belts(12, 24, 22, 24, 1);
    }

    /** Этап 1: шестерни. */
    void stage1() {
        smelter(10, 20, World.T_IRON, true);
        build(12, 20, World.B_ASM, 1);
        belts(13, 20, 22, 20, 1);
        belts(23, 20, 23, 22, 2);
    }

    /** Этап 2: медные пластины и провод. */
    void stage2() {
        smelter(10, 27, World.T_COPPER, false);
        belts(12, 27, 22, 27, 1);
        belts(23, 27, 23, 25, 0);
        smelter(10, 30, World.T_COPPER, false);
        build(12, 30, World.B_ASM, 1);
        w.setRecipe(12, 30, 1);
        belts(13, 30, 23, 30, 1);
        belts(24, 30, 24, 25, 0);
    }

    /** Этап 3: схемы справа от Базы, машины вплотную друг к другу. */
    void stage3() {
        w.setTerrain(36, 18, World.T_COPPER);
        w.setTerrain(37, 19, World.T_COAL);
        w.setTerrain(34, 21, World.T_IRON);
        w.setTerrain(35, 20, World.T_COAL);
        build(36, 18, World.B_DRILL, 2);
        build(36, 19, World.B_FURNACE, 2);
        build(37, 19, World.B_DRILL, 3);
        build(36, 20, World.B_ASM, 2);
        w.setRecipe(36, 20, 1);
        build(36, 21, World.B_ASM, 2);
        w.setRecipe(36, 21, 2);
        build(34, 21, World.B_DRILL, 1);
        build(35, 21, World.B_FURNACE, 1);
        build(35, 20, World.B_DRILL, 2);
        belts(36, 22, 25, 22, 3);
        build(24, 22, World.B_BELT, 2);
    }

    /** Этап 4: сборщик моторов на стыке линий шестерён и схем. */
    void stage4() {
        w.demolish(23, 22);
        build(23, 22, World.B_ASM, 2);
        w.setRecipe(23, 22, 3);
        w.rotate(24, 22, 3);
    }

    /** Всё прохождение; вернуть число тиков или -1. */
    int playAll() {
        stage0();
        if (waitLevel(1, 20000) < 0) {
            return -1;
        }
        stage1();
        if (waitLevel(2, 20000) < 0) {
            return -1;
        }
        stage2();
        if (waitLevel(3, 20000) < 0) {
            return -1;
        }
        stage3();
        if (waitLevel(4, 20000) < 0) {
            return -1;
        }
        stage4();
        if (waitLevel(5, 30000) < 0) {
            return -1;
        }
        return w.tickCount();
    }
}
