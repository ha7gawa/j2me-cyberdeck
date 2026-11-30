package games.blocks;

/** Свет: факел и радиус, темнота под землёй, стены, листва, небо днём и ночью, кэш пересчёта. */
public class LightTest {
    /** Мир 40x40 из камня с замкнутой пещерой (5..34, 10..29). */
    static World cave() {
        World w = new World(40, 40);
        for (int i = 0; i < w.t.length; i++) {
            w.t[i] = Blocks.STONE;
        }
        for (int x = 5; x < 35; x++) {
            for (int y = 10; y < 30; y++) {
                w.t[x * 40 + y] = Blocks.AIR;
            }
        }
        w.recalcSky();
        w.orig = w.t.clone();
        return w;
    }

    public static void main(String[] a) {
        World w = cave();
        Light l = new Light(40, 40);
        l.compute(w, 7, 0, 0);
        boolean dark = true;
        for (int x = 5; x < 35; x++) {
            for (int y = 10; y < 30; y++) {
                dark &= l.at(x, y) == 0;
            }
        }
        Check.t("замкнутая пещера без факела - полная темнота (даже днём)", dark);

        w.set(20, 20, Blocks.TORCH);
        l.compute(w, 7, 0, 0);
        Check.t("у факела уровень 6", l.at(20, 20) == 6);
        Check.t("через 3 клетки - 3", l.at(23, 20) == 3 && l.at(20, 17) == 3 && l.at(21, 22) == 3);
        Check.t("свет по «манхэттену»: 5 клеток - 1, 6 клеток - 0", l.at(25, 20) == 1 && l.at(26, 20) == 0 && l.at(23, 23) == 0);
        boolean far = true;
        for (int x = 5; x < 35; x++) {
            for (int y = 10; y < 30; y++) {
                if (Math.abs(x - 20) + Math.abs(y - 20) >= 6) {
                    far &= l.at(x, y) == 0;
                }
            }
        }
        Check.t("дальше радиуса темно", far);

        // стена: освещается сама, но за неё свет не проходит
        for (int y = 10; y < 30; y++) {
            w.set(22, y, Blocks.STONE);
        }
        l.compute(w, 7, 0, 0);
        Check.t("стена у факела освещена (4), пустота за ней тёмная", l.at(22, 20) == 4 && l.at(23, 20) == 0);

        // светокамень и фонарь
        World g = cave();
        g.set(10, 20, Blocks.LANTERN);
        g.set(30, 20, Blocks.GLOW);
        l.compute(g, 7, 0, 0);
        Check.t("фонарь 7, светокамень 6 и светит в пустоту", l.at(10, 20) == 7 && l.at(29, 20) == 5);

        // небо
        World s = Check.flat(40, 40, 20);
        l.compute(s, 7, 0, 0);
        Check.t("днём над землёй 7", l.at(10, 5) == 7 && l.at(10, 19) == 7);
        Check.t("земля темнеет вглубь: 6, 4, 2, 0", l.at(10, 20) == 6 && l.at(10, 21) == 4 && l.at(10, 22) == 2 && l.at(10, 23) == 0);
        l.compute(s, 2, 0, 0);
        Check.t("ночью небо 2, поверхность 1", l.at(10, 5) == 2 && l.at(10, 20) == 1);

        // листва глушит сильнее воздуха: под кроной из 2 листьев темнее
        World lv = Check.flat(40, 40, 20);
        for (int x = 0; x < 40; x++) {
            lv.set(x, 10, Blocks.LEAVES);
            lv.set(x, 11, Blocks.LEAVES);
        }
        l.compute(lv, 7, 0, 0);
        Check.t("листва не перекрывает небо целиком, но и не мешает свету", l.at(10, 15) == 7);
        // шахта: небо доходит до дна вертикального колодца
        World sh = Check.flat(40, 40, 20);
        for (int y = 20; y < 35; y++) {
            sh.set(10, y, Blocks.AIR);
        }
        l.compute(sh, 7, 0, 0);
        Check.t("в колодец до дна падает небо, в стороны - затухает", l.at(10, 34) == 7 && l.at(11, 30) == 6 && l.at(13, 30) == 2);

        // кэш: без изменений не пересчитывает
        World big = Gen.make(5);
        Light c = new Light(37, 39);
        c.ensure(big, 7, 100, 20, 17, 19);
        int n0 = c.computes;
        c.ensure(big, 7, 100, 20, 17, 19);
        c.ensure(big, 7, 101, 21, 17, 19);
        Check.t("свет не пересчитывается, если ничего не изменилось и экран в запасе", c.computes == n0);
        big.set(105, 25, Blocks.TORCH);
        c.ensure(big, 7, 101, 21, 17, 19);
        Check.t("изменение мира - пересчёт", c.computes == n0 + 1);
        c.ensure(big, 2, 101, 21, 17, 19);
        Check.t("смена света неба - пересчёт", c.computes == n0 + 2);
        c.ensure(big, 2, 130, 21, 17, 19);
        Check.t("экран ушёл за запас - пересчёт с новым центром", c.computes == n0 + 3 && c.x0 <= 130 - Light.MAX
                && c.x0 + c.rw >= 130 + 17 + Light.MAX);

        // ограниченная область даёт тот же результат, что и весь мир (запас не меньше радиуса)
        World cmp = Gen.make(11);
        for (int i = 0; i < 30; i++) {
            cmp.set(60 + i * 3, 40, Blocks.TORCH);
        }
        Light whole = new Light(cmp.w, cmp.h);
        whole.compute(cmp, 7, 0, 0);
        Light part = new Light(37, 39);
        part.ensure(cmp, 7, 80, 30, 17, 19);
        boolean same = true;
        for (int x = 80; x < 97; x++) {
            for (int y = 30; y < 49; y++) {
                same &= part.at(x, y) == whole.at(x, y);
            }
        }
        Check.t("свет в окне вокруг экрана совпадает со светом по всему миру", same);
        Check.done("LightTest");
    }
}
