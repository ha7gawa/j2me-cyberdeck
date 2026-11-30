package games.voxel;

/** Прицел лучом (DDA по клеткам), ломать и ставить, запреты, дальность, вода затекает. */
public class EditTest {
    static final int FLOOR = 8;

    public static void main(String[] a) {
        // взгляд вниз - луч попадает в пол перед ногами
        Play p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        p.yaw = 0;
        p.look = Play.LOOK_MAX;
        p.aim();
        Check.t("взгляд вниз: попал в верхний слой пола", p.hit && p.hy == FLOOR - 1 && p.hx == 10 && p.hz >= 10 && p.hz <= 12);
        Check.t("клетка для нового блока - над ним", p.py == FLOOR && p.px == p.hx && p.pz == p.hz);
        int hx = p.hx, hy = p.hy, hz = p.hz;
        int ver = p.w.version;
        Check.t("5: блок сломан", p.breakBlock() && p.w.get(hx, hy, hz) == Blk.AIR && p.w.version > ver);
        p.aim();
        Check.t("после слома луч бьёт в следующий блок", p.hit && !(p.hx == hx && p.hy == hy && p.hz == hz));

        // поставить в стену перед собой
        p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        for (int y = FLOOR; y < FLOOR + 4; y++) {
            for (int x = 5; x < 16; x++) {
                p.w.set(x, y, 13, Blk.STONE);
            }
        }
        p.yaw = 0;
        p.look = 0;
        p.aim();
        Check.t("взгляд прямо: стена на z = 13 на уровне глаз", p.hit && p.hz == 13 && p.hy == FLOOR + 1 && p.hx == 10);
        Check.t("новый блок - перед гранью (z = 12)", p.pz == 12 && p.px == 10 && p.py == FLOOR + 1);
        p.sel = 3;
        Check.t("0: поставлен кирпич из панели", p.placeBlock() && p.w.get(10, FLOOR + 1, 12) == Blk.BRICK);
        p.aim();
        Check.t("теперь прицел на новом блоке", p.hit && p.hz == 12);
        p.selectNext(1);
        Check.t("1/3 листают панель и пишут название", p.sel == 4 && Blk.NAME[Blk.SAND].equals(p.msg));
        p.sel = 0;
        p.selectNext(-1);
        Check.t("листание по кругу", p.sel == Blk.HOT.length - 1);

        // в своё тело не ставится
        p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        p.yaw = 0;
        p.look = Play.LOOK_MAX;
        p.aim();
        p.breakBlock();         // ямка перед ногами
        p.aim();
        // смотреть точно вниз на свою клетку нельзя, поэтому проверяем запрет напрямую
        p.hit = true;
        p.hx = 10;
        p.hy = FLOOR - 1;
        p.hz = 10;
        p.px = 10;
        p.py = FLOOR;
        p.pz = 10;
        Check.t("в клетку, где стоишь, блок не ставится", !p.placeBlock() && p.w.get(10, FLOOR, 10) == Blk.AIR
                && "Тут стоишь ты".equals(p.msg));
        p.py = FLOOR + 1;
        Check.t("и в клетку головы - тоже", !p.placeBlock());

        // основа не ломается
        p = new Play(Check.flat(1));
        Check.put(p, 10, 1, 10);
        p.look = Play.LOOK_MAX;
        p.aim();
        Check.t("основу не сломать", p.hit && !p.breakBlock() && p.w.get(p.hx, 0, p.hz) == Blk.BEDROCK);

        // дальность: стена в 7 блоках не достаётся, в 5 - достаётся
        p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        for (int x = 0; x < World.W; x++) {
            p.w.set(x, FLOOR + 1, 17, Blk.STONE);
        }
        p.look = 0;
        p.yaw = 0;
        p.aim();
        Check.t("стена в 7 блоках - вне досягаемости", !p.hit);
        Check.t("без цели ничего не ломается и не ставится", !p.breakBlock() && !p.placeBlock());
        for (int x = 0; x < World.W; x++) {
            p.w.set(x, FLOOR + 1, 15, Blk.STONE);
        }
        p.aim();
        Check.t("стена в 5 блоках - достаётся", p.hit && p.hz == 15);

        // вода и воздух прицелом пролетаются; в воду можно ставить
        p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        p.w.set(10, FLOOR + 1, 12, Blk.WATER);
        p.w.set(10, FLOOR + 1, 13, Blk.STONE);
        p.yaw = 0;
        p.look = 0;
        p.aim();
        Check.t("луч проходит сквозь воду до камня", p.hit && p.hz == 13);
        Check.t("новый блок встаёт на место воды", p.placeBlock() && p.w.get(10, FLOOR + 1, 12) == Blk.STONE);

        // вода затекает в выкопанную рядом клетку и дальше вниз
        p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        p.w.set(10, FLOOR - 1, 13, Blk.WATER);
        p.w.set(10, FLOOR - 2, 12, Blk.AIR);
        p.w.set(10, FLOOR - 3, 12, Blk.AIR);
        p.hit = true;
        p.hx = 10;
        p.hy = FLOOR - 1;
        p.hz = 12;
        Check.t("сломал блок у воды", p.breakBlock());
        Check.t("вода течёт не сразу (по клетке раз в 2 шага)", p.w.get(10, FLOOR - 1, 12) == Blk.AIR
                && p.life.waterQueued() == 1);
        ticks(p, 2);
        Check.t("через 2 шага - первая клетка", p.w.get(10, FLOOR - 1, 12) == Blk.WATER
                && p.w.get(10, FLOOR - 2, 12) == Blk.AIR);
        ticks(p, 8);
        Check.t("вода затекла в клетку и ниже", p.w.get(10, FLOOR - 1, 12) == Blk.WATER
                && p.w.get(10, FLOOR - 2, 12) == Blk.WATER && p.w.get(10, FLOOR - 3, 12) == Blk.WATER);
        p.hit = true;
        p.hx = 11;
        p.hy = FLOOR - 1;
        p.hz = 12;
        p.breakBlock();
        ticks(p, 6);
        Check.t("и в соседнюю выкопанную", p.w.get(11, FLOOR - 1, 12) == Blk.WATER);

        // большой подземный зал не заливается целиком: вниз без предела, вбок - на 3 клетки
        p = new Play(Check.flat(FLOOR));
        for (int x = 2; x < 20; x++) {
            for (int z = 2; z < 20; z++) {
                p.w.set(x, 2, z, Blk.AIR);
                p.w.set(x, 3, z, Blk.AIR);
            }
        }
        p.w.set(10, 5, 10, Blk.WATER);
        p.w.set(10, 4, 10, Blk.AIR);
        Check.put(p, 30, FLOOR, 30);
        int before = count(p.w, Blk.WATER);
        p.life.addWater(10, 4, 10, 0);
        ticks(p, 200);
        int got = count(p.w, Blk.WATER) - before;
        Check.t("зал: 2 клетки вниз + ромб радиуса 3 на дне = 27 (" + got + ")", got == 27);
        Check.t("вбок не дальше 3 клеток", p.w.get(13, 2, 10) == Blk.WATER && p.w.get(14, 2, 10) == Blk.AIR
                && p.w.get(10, 2, 7) == Blk.WATER && p.w.get(10, 2, 6) == Blk.AIR && p.w.get(11, 3, 10) == Blk.AIR);
        // предел за один разлив - 48 клеток: вода на плоском полу без стен
        p = new Play(Check.flat(FLOOR));
        Check.put(p, 40, FLOOR, 40);
        for (int x = 0; x < 30; x++) {
            for (int z = 0; z < 30; z++) {
                p.w.set(x, FLOOR - 1, z, Blk.AIR);
            }
        }
        p.w.set(15, FLOOR - 1, 15, Blk.WATER);
        before = count(p.w, Blk.WATER);
        // много точек входа сразу - общий предел
        for (int k = 0; k < 4; k++) {
            p.life.addWater(14 - k * 4, FLOOR - 1, 15, 0);
            p.life.addWater(16 + k * 4, FLOOR - 1, 15, 0);
        }
        ticks(p, 400);
        got = count(p.w, Blk.WATER) - before;
        Check.t("за один разлив не больше 48 клеток (" + got + ")", got <= Life.WATER_MAX && got > 30);

        // удержание 5: ломает раз в REPEAT шагов
        p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        p.look = Play.LOOK_MAX;
        int v0 = p.w.version;
        for (int i = 0; i < Play.REPEAT * 3; i++) {
            p.tick(Play.K_BREAK);
        }
        Check.t("держать 5: 3 слома за 3 периода повтора", p.w.version - v0 == 3);
        Check.done("EditTest");
    }

    static void ticks(Play p, int n) {
        for (int i = 0; i < n; i++) {
            p.tick(0);
        }
    }

    static int count(World w, int b) {
        int n = 0;
        for (int i = 0; i < w.b.length; i++) {
            if (w.b[i] == b) {
                n++;
            }
        }
        return n;
    }
}
