package games.voxel;

/** Тело игрока: тяжесть, приземление, стены, ступеньки, прыжок, потолок, край острова, вода. */
public class PhysicsTest {
    static final int FLOOR = 8;

    static Play onFlat() {
        Play p = new Play(Check.flat(FLOOR));
        Check.put(p, 10, FLOOR, 10);
        p.tick(0);   // встать: узнать, что под ногами пол
        return p;
    }

    static void ticks(Play p, int keys, int n) {
        for (int i = 0; i < n; i++) {
            p.tick(keys);
        }
    }

    public static void main(String[] a) {
        Play p = onFlat();
        ticks(p, 0, 20);
        Check.t("стоит на полу и не проваливается", p.y == FLOOR << 8 && p.onGround);

        // падение с высоты 6 блоков: приземлиться точно на пол
        Check.put(p, 10, FLOOR + 6, 10);
        int n = 0;
        while (!p.onGround && n < 100) {
            p.tick(0);
            n++;
        }
        Check.t("падает и приземляется ровно на пол", p.y == FLOOR << 8 && p.onGround);
        Check.t("падение 6 блоков - меньше секунды (" + n + " шагов)", n > 5 && n < 20);

        // стена в 2 блока поперёк пути на x = 13
        p = onFlat();
        for (int z = 0; z < World.D; z++) {
            p.w.set(13, FLOOR, z, Blk.STONE);
            p.w.set(13, FLOOR + 1, z, Blk.STONE);
        }
        p.yaw = 256;   // вперёд = +x
        ticks(p, Play.K_FWD, 40);
        Check.t("в стену не войти: упёрлись вплотную", p.x + Play.HW == 13 << 8);
        Check.t("стена в 2 блока - не запрыгнуть", p.y == FLOOR << 8);
        Check.t("тело не пересекает блоки", !p.hits(p.x, p.y, p.z));

        // ступенька в 1 блок - автопрыжок
        p = onFlat();
        for (int x = 13; x < 30; x++) {
            for (int z = 0; z < World.D; z++) {
                p.w.set(x, FLOOR, z, Blk.STONE);
            }
        }
        p.yaw = 256;
        ticks(p, Play.K_FWD, 40);
        Check.t("ступенька в 1 блок - запрыгнул сам и прошёл дальше", p.y == (FLOOR + 1) << 8 && p.x > 14 << 8);

        // назад по ступеньке - вниз; шаг вбок
        ticks(p, Play.K_BACK, 40);
        Check.t("назад - спустился со ступеньки", p.y == FLOOR << 8 && p.x < 13 << 8);
        p = onFlat();
        p.yaw = 0;   // вперёд = +z, вправо = +x
        int x0 = p.x, z0 = p.z;
        ticks(p, Play.K_SR, 10);
        Check.t("6 - шаг вправо (+x при взгляде на +z)", p.x > x0 + 300 && Math.abs(p.z - z0) < 4);
        ticks(p, Play.K_SL, 10);
        Check.t("4 - шаг влево - вернулся", Math.abs(p.x - x0) < 4);
        p.z = z0;
        ticks(p, Play.K_FWD, 10);
        int straight = p.z - z0;
        p = onFlat();
        x0 = p.x;
        z0 = p.z;
        ticks(p, Play.K_FWD | Play.K_SR, 10);
        int diag = Mth.sqrt((p.x - x0) * (p.x - x0) + (p.z - z0) * (p.z - z0));
        Check.t("по диагонали не быстрее, чем прямо", diag <= straight + 8 && diag > straight * 9 / 10);

        // прыжок: выше блока, потом на место
        p = onFlat();
        int top = p.y;
        p.tick(Play.K_JUMP);
        for (int i = 0; i < 30; i++) {
            p.tick(0);
            top = Math.max(top, p.y);
        }
        Check.t("прыжок выше 1 блока, ниже 1,5", top - (FLOOR << 8) > 256 && top - (FLOOR << 8) < 384);
        Check.t("после прыжка - снова на полу", p.y == FLOOR << 8 && p.onGround);
        ticks(p, Play.K_JUMP, 1);
        int y1 = p.y;
        p.tick(Play.K_JUMP);
        Check.t("в воздухе прыжок не повторяется", p.vy < Play.JUMP && p.y >= y1);
        ticks(p, 0, 30);

        // потолок над головой: голова упирается
        p = onFlat();
        for (int x = 8; x < 13; x++) {
            for (int z = 8; z < 13; z++) {
                p.w.set(x, FLOOR + 2, z, Blk.STONE);
            }
        }
        top = p.y;
        p.tick(Play.K_JUMP);
        for (int i = 0; i < 20; i++) {
            p.tick(0);
            top = Math.max(top, p.y);
        }
        Check.t("потолок: голова не входит в блок", top + Play.HT <= (FLOOR + 2) << 8 && !p.hits(p.x, p.y, p.z));

        // край острова - невидимая стена
        p = onFlat();
        Check.put(p, 1, FLOOR, 5);
        p.yaw = 768;   // вперёд = -x
        ticks(p, Play.K_FWD, 30);
        Check.t("с острова не уйти за край", p.x == Play.HW);

        // вода: тонет медленно, # - всплывает
        p = onFlat();
        for (int x = 5; x < 15; x++) {
            for (int z = 5; z < 15; z++) {
                for (int y = 2; y < FLOOR; y++) {
                    p.w.set(x, y, z, Blk.WATER);
                }
            }
        }
        Check.put(p, 10, FLOOR - 1, 10);
        p.tick(0);
        Check.t("в воде: inWater и eyeWater", p.inWater);
        int ys = p.y;
        ticks(p, 0, 5);
        Check.t("в воде тонет медленно", p.y < ys && ys - p.y < 200);
        ticks(p, 0, 60);
        Check.t("опустился на дно пруда", p.y == 2 << 8 && p.eyeWater);
        ticks(p, Play.K_JUMP, 40);
        Check.t("# в воде - всплыл к поверхности", p.y > (FLOOR - 2) << 8);
        // выплыть на берег (x = 15, высота FLOOR): одной клавишей Вперёд (2) без удержания #!
        p.yaw = 256; // вперёд = +x к берегу
        ticks(p, Play.K_FWD, 80);
        Check.t("из воды выплыл на берег клавишей 2 (Вперёд)", p.y == FLOOR << 8 && p.onGround && !p.inWater && p.x >= 15 << 8);
        // и из глубины (дно y=2): # всплыть + 2 на берег
        Check.put(p, 13, 2, 10);
        p.yaw = 256;
        ticks(p, Play.K_JUMP, 35);
        ticks(p, Play.K_FWD, 40);
        Check.t("со дна пруда: # + 2 выводит на сушу", p.y == FLOOR << 8 && p.onGround && !p.inWater);

        // повороты и взгляд
        p = onFlat();
        p.yaw = 0;
        p.tick(Play.K_TR);
        Check.t("поворот вправо: первый шаг медленный", p.yaw == 8);
        ticks(p, Play.K_TR, 10);
        Check.t("при удержании разгоняется", p.yaw > 8 + 10 * 8);
        p.tick(0);
        int yw = p.yaw;
        p.tick(Play.K_TL);
        Check.t("поворот влево после отпускания - снова медленно", p.yaw == yw - 8);
        p.look = 0;
        ticks(p, Play.K_LD, 50);
        Check.t("взгляд вниз ограничен", p.look == Play.LOOK_MAX);
        ticks(p, Play.K_LU, 100);
        Check.t("взгляд вверх ограничен", p.look == -Play.LOOK_MAX);
        Check.done("PhysicsTest");
    }
}
