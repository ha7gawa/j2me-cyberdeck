package games.factory;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;

/**
 * Новые виды «Цеха»: изометрия с поворотом и 3D. Управление (курсор после поворота идёт по экрану),
 * мир от рисования не меняется, отпечатки картинок, снимки 128x160 в args[0] (и увеличенные x3
 * в подпапку x3 - для глаз), время кадра на ПК.
 */
public class ViewsTest {
    static int passed, failed;
    static File dir, big;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("OK   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + (detail == null ? "" : " : " + detail));
        }
    }

    static void check(String name, boolean ok) {
        check(name, ok, null);
    }

    static class Host implements games.GameHost {
        public void exitGame() {
        }

        public Display display() {
            return null;
        }
    }

    static void shot(FactoryGame g, String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new Graphics(im));
        ImageIO.write(im, "png", new File(dir, name + ".png"));
        BufferedImage x3 = new BufferedImage(128 * 3, 160 * 3, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 160 * 3; y++) {
            for (int x = 0; x < 128 * 3; x++) {
                x3.setRGB(x, y, im.getRGB(x / 3, y / 3));
            }
        }
        ImageIO.write(x3, "png", new File(big, name + ".png"));
        System.out.println("     снимок " + name);
    }

    static void key(FactoryGame g, int code) {
        g.press(code);
        g.release(code);
    }

    static byte[] bytes(World w) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        w.save(new DataOutputStream(bo));
        return bo.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        dir = new File(args.length > 0 ? args[0] : ".");
        dir.mkdirs();
        big = new File(dir, "x3");
        big.mkdirs();
        FactoryGame g = new FactoryGame();
        g.init(new Host());
        g.newGame(77);
        key(g, -5);
        key(g, Canvas.KEY_NUM6); // убрать вступление
        check("игра идёт", g.screen == FactoryGame.S_PLAY);

        // работающий цех из сценария (как в ScreensTest)
        Script s = new Script(2024);
        s.stage0();
        s.waitLevel(1, 20000);
        s.stage1();
        for (int t = 0; t < 405; t++) {
            s.w.tick();
        }
        g.setWorld(s.w, 15, 21);
        g.tool = 0;
        g.bdir = 1;
        byte[] before = bytes(s.w);

        // ---- изометрия ----
        key(g, -6);
        check("левая софт-клавиша: изометрия", g.view == FactoryGame.V_ISO && g.screen == FactoryGame.S_PLAY);
        for (int r = 0; r < 4; r++) {
            check("поворот " + r, g.iso.rot == r);
            g.paintTo(new Graphics(new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB)));
            shot(g, "iso_rot" + r);
            // курсор: «вверх» на экране - вправо-вверх, «вправо» - вправо-вниз при любом повороте
            int x0 = g.cx, y0 = g.cy;
            key(g, -1);
            // камера может сдвинуться - сравниваем положение на плоскости изометрии
            check("поворот " + r + ": вверх идёт вправо-вверх", isoDelta(g, x0, y0, g.cx, g.cy, 12, -6),
                "клетка " + x0 + "," + y0 + " -> " + g.cx + "," + g.cy);
            key(g, -2);
            check("поворот " + r + ": вниз возвращает", g.cx == x0 && g.cy == y0);
            key(g, -4);
            check("поворот " + r + ": вправо идёт вправо-вниз", isoDelta(g, x0, y0, g.cx, g.cy, 12, 6));
            key(g, -3);
            check("поворот " + r + ": влево возвращает", g.cx == x0 && g.cy == y0);
            key(g, Canvas.KEY_STAR);
        }
        check("4 поворота - снова 0", g.iso.rot == 0);
        // постройка в изометрии: конвейер «вправо по экрану» при повороте 1
        key(g, Canvas.KEY_STAR);
        int bx = 30, by = 30;
        g.setWorld(s.w, bx, by);
        while (s.w.building(g.cx, g.cy) != 0 || s.w.terrain(g.cx, g.cy) != 0) {
            g.setWorld(s.w, ++bx, by);
        }
        g.tool = 0;
        int sx = g.cx, sy = g.cy;
        key(g, Canvas.KEY_NUM7); // направление постройки
        int fe = s.w.stock(World.I_IRON);
        key(g, -5);
        check("изометрия: 5 строит", s.w.building(sx, sy) == World.B_BELT && s.w.stock(World.I_IRON) == fe - 1);
        key(g, -4);
        key(g, -5);
        int d0 = s.w.dirAt(sx, sy);
        check("изометрия: прокладка к соседу по экрану", s.w.building(g.cx, g.cy) == World.B_BELT
            && s.w.dirAt(g.cx, g.cy) == d0 && g.cx - sx == World.DX[d0] && g.cy - sy == World.DY[d0]);
        g.paintTo(new Graphics(new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB)));
        key(g, Canvas.KEY_NUM9);
        key(g, -3);
        key(g, Canvas.KEY_NUM9);
        check("изометрия: 9 сносит", s.w.building(sx, sy) == 0);
        before = bytes(s.w);
        // сведения и призрак здания
        g.setWorld(s.w, 11, 20);
        key(g, Canvas.KEY_NUM0);
        shot(g, "iso_info");
        key(g, Canvas.KEY_NUM0);
        g.tool = 2;
        g.setWorld(s.w, 15, 18);
        shot(g, "iso_ghost");
        g.tool = 0;
        key(g, Canvas.KEY_STAR);
        key(g, Canvas.KEY_STAR);
        key(g, Canvas.KEY_STAR);

        // поздняя игра: всё открыто
        Script full = new Script(2024);
        full.playAll();
        for (int t = 0; t < 300; t++) {
            full.w.tick();
        }
        g.setWorld(full.w, 22, 21);
        shot(g, "iso_late");
        int calls = g.iso.paint(new Graphics(new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB)), g.cx, g.cy,
            0, 0, false, true, 0xFFFFFF);
        System.out.println("     изометрия, поздняя игра: " + calls + " drawImage в кадре, земля (при сдвиге камеры) "
            + g.iso.groundCalls + " ромбов");
        g.setWorld(full.w, 17, 26);
        calls = g.iso.paint(new Graphics(new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB)), g.cx, g.cy,
            0, 0, false, true, 0xFFFFFF);
        System.out.println("     изометрия, плотный участок: " + calls + " drawImage");
        shot(g, "iso_dense");
        g.setWorld(full.w, 46, 45);
        shot(g, "iso_edge");
        g.setWorld(full.w, 22, 21);
        key(g, Canvas.KEY_STAR);
        shot(g, "iso_late_rot1");
        key(g, Canvas.KEY_STAR);
        key(g, Canvas.KEY_STAR);
        key(g, Canvas.KEY_STAR);
        g.setWorld(s.w, 15, 21);

        // ---- 3D ----
        key(g, -6);
        check("левая софт-клавиша: 3D", g.view == FactoryGame.V_3D);
        g.paintTo(new Graphics(new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB)));
        View3D v = g.v3;
        check("3D создан", v != null);
        v.yaw = 80;
        v.pitch = 150;
        v.zoom = 1;
        shot(g, "d3_a");
        v.yaw = 400;
        v.pitch = 120;
        shot(g, "d3_b");
        v.yaw = 700;
        v.pitch = 200;
        v.zoom = 2;
        shot(g, "d3_c");
        v.zoom = 0;
        v.yaw = 900;
        v.pitch = 100;
        shot(g, "d3_d");
        g.setWorld(full.w, 22, 21);
        v.yaw = 600;
        v.pitch = 140;
        v.zoom = 2;
        shot(g, "d3_late");
        // сколько четырёхугольников ушло бы в M3G (буфер M3gView - 1400)
        int maxq = 0;
        for (int z = 0; z < 3; z++) {
            for (int yw = 0; yw < 1024; yw += 128) {
                v.zoom = z;
                v.yaw = yw;
                v.collectScene(full.w, 22, 21, 0xFFFF60, 1400);
                maxq = Math.max(maxq, v.cq);
                v.collectScene(full.w, 17, 26, 0xFFFF60, 1400);
                maxq = Math.max(maxq, v.cq);
            }
        }
        System.out.println("     M3G: до " + maxq + " четырёхугольников в кадре");
        check("M3G: сцена помещается в буфер", maxq < 1400);
        g.setWorld(s.w, 15, 21);
        v.yaw = 80;
        v.pitch = 150;
        v.zoom = 1;
        // клавиши 3D: камера на джойстике, стройка на 1/3/5/7/9, зум на *
        int yaw0 = v.yaw;
        key(g, -3);
        check("3D: джойстик влево крутит камеру", v.yaw != yaw0 && g.cx == 15 && g.cy == 21);
        int p0 = v.pitch;
        key(g, -1);
        check("3D: джойстик вверх наклоняет", v.pitch > p0);
        int z0 = v.zoom;
        key(g, Canvas.KEY_STAR);
        check("3D: * переключает масштаб", v.zoom == (z0 + 1) % View3D.ZOOMS);
        v.yaw = 80;
        v.pitch = 150;
        v.zoom = 1;
        key(g, Canvas.KEY_NUM2);
        check("3D: 2 двигает курсор вперёд (камера смотрит на север)", g.cx == 15 && g.cy == 20);
        v.yaw = 256; // камера смотрит на восток
        key(g, Canvas.KEY_NUM2);
        check("3D: при взгляде на восток 2 - на восток", g.cx == 16 && g.cy == 20);
        check("рисование и поворот камеры не меняют мир", java.util.Arrays.equals(before, bytes(s.w)));

        // полноценная стройка в 3D: выбор здания 1/3, призрак, постройка 5, поворот 7, снос 9
        int b3x = 30, b3y = 30;
        g.setWorld(s.w, b3x, b3y);
        while (s.w.building(g.cx, g.cy) != 0 || s.w.terrain(g.cx, g.cy) != 0) {
            g.setWorld(s.w, ++b3x, b3y);
        }
        g.tool = 0; // конвейер
        v.yaw = 80;
        v.pitch = 140;
        v.zoom = 0;
        int tBefore = g.tool;
        key(g, Canvas.KEY_NUM3);
        check("3D: 3 выбирает следующее здание", g.tool != tBefore);
        key(g, Canvas.KEY_NUM1);
        check("3D: 1 возвращает предыдущее здание", g.tool == tBefore);
        key(g, Canvas.KEY_NUM7);
        int dirBefore = g.bdir;
        shot(g, "d3_ghost");
        int fe3 = s.w.stock(World.I_IRON);
        key(g, Canvas.KEY_NUM5);
        check("3D: 5 строит здание", s.w.building(b3x, b3y) == World.B_BELT && s.w.dirAt(b3x, b3y) == dirBefore
            && s.w.stock(World.I_IRON) == fe3 - 1);
        shot(g, "d3_built");
        key(g, Canvas.KEY_NUM7);
        check("3D: 7 поворачивает построенное здание", s.w.dirAt(b3x, b3y) == ((dirBefore + 1) & 3));
        key(g, Canvas.KEY_NUM0);
        check("3D: 0 открывает сведения о клетке", g.info);
        key(g, Canvas.KEY_NUM0);
        key(g, Canvas.KEY_NUM9);
        check("3D: 9 сносит здание и возвращает цену", s.w.building(b3x, b3y) == 0 && s.w.stock(World.I_IRON) == fe3);
        key(g, -6);
        check("левая софт-клавиша: снова сверху", g.view == FactoryGame.V_TOP);
        key(g, -7);
        check("правая софт-клавиша - по-прежнему меню", g.screen == FactoryGame.S_PAUSE);
        key(g, -7);

        // сохранение помнит вид и поворот
        key(g, -6);
        key(g, Canvas.KEY_STAR);
        byte[] st = g.state();
        FactoryGame g2 = new FactoryGame();
        g2.init(new Host());
        g2.w = null;
        g2.restore(st);
        check("загрузка: вид и поворот", g2.w != null && g2.view == FactoryGame.V_ISO && g2.iso.rot == 1);
        // старое сохранение (0.2.0, формат CEH1) без вида и поворота
        byte[] old = Legacy.state(g.w, g.cx, g.cy, 0, 1, 1, 0, 0, true);
        FactoryGame g3 = new FactoryGame();
        g3.init(new Host());
        g3.w = null;
        g3.restore(old);
        check("старое сохранение читается: вид сверху", g3.w != null && g3.view == FactoryGame.V_TOP
            && g3.iso.rot == 0);
        key(g, -6);
        key(g, -6);

        // темп мира не зависит от частоты кадров: тики идут по часам с шагом TICK_MS
        int[] passes = {50, 33, 41, 20, 70};
        for (int sp = 1; sp <= 4; sp *= 4) {
            boolean same = true;
            String got = "";
            for (int k = 0; k < passes.length; k++) {
                World cw = new World(5);
                g.setWorld(cw, cw.hubX - 2, cw.hubY);
                g.speed = sp;
                g.tickAt = 0;
                int t0 = cw.tick;
                for (long t = 0; t < 10000; t += passes[k]) {
                    g.clock(t);
                }
                g.clock(10000);
                got += " " + (cw.tick - t0);
                same &= cw.tick - t0 == 10000 / FactoryGame.TICK_MS * sp;
            }
            check("темп мира x" + sp + ": 10 с - одинаково при проходе 50/33/41/20/70 мс", same, got);
        }
        g.speed = 1;

        // отпечатки: дважды одинаковые
        String fi = SelfCheck.iso(), fi2 = SelfCheck.iso();
        System.out.println("ISO=" + fi);
        check("отпечаток изометрии повторяется", fi.equals(fi2));
        String f3 = SelfCheck.view3d();
        System.out.println("VIEW3D=" + f3);
        check("отпечаток 3D повторяется", f3.equals(SelfCheck.view3d()));
        check("M3G на ПК нет - проверка не падает", SelfCheck.m3g(2).equals("M3G нет"));

        // время на ПК (JIT): для оценки, сколько работы в кадре
        SelfCheck.speed3d(40);
        System.out.println("3D свой: " + SelfCheck.speed3d(200));
        System.out.println("изометрия (Java2D подмена, не показательна): " + SelfCheck.speedIso(20));
        System.out.println("factory views: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** Сдвиг курсора на экране (без учёта камеры) равен (ex, ey). */
    static boolean isoDelta(FactoryGame g, int x0, int y0, int x1, int y1, int ex, int ey) {
        IsoView iv = g.iso;
        int dx = (iv.u(x1, y1) - iv.v(x1, y1)) * 12 - (iv.u(x0, y0) - iv.v(x0, y0)) * 12;
        int dy = (iv.u(x1, y1) + iv.v(x1, y1)) * 6 - (iv.u(x0, y0) + iv.v(x0, y0)) * 6;
        return dx == ex && dy == ey;
    }
}
