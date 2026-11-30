package games.factory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

import games.Crc;

/**
 * Самопроверка «Цеха»: отпечаток карты по зерну и после 400 тиков (должен совпасть с ПК),
 * отпечатки картинок изометрии и кадров 3D, скорость новых видов на телефоне; с 0.5 - карты с
 * модификаторами и колония с заказом, рынком, наукой и бурями (economy).
 */
public final class SelfCheck {
    /** Размер окна 3D в проверках - не зависит от шрифта телефона. */
    static final int W3 = 128, H3 = 116;

    private SelfCheck() {
    }

    public static String fingerprint() throws Exception {
        World w = new World(20261127L);
        String a = crc(w);
        for (int i = 0; i < 400; i++) {
            w.tick();
        }
        return a + " " + crc(w);
    }

    /**
     * Отпечаток 0.5: местность девяти карт (каждый модификатор отдельно и острова с бедными недрами)
     * и 3200 тиков колонии с модификаторами «Бедные недра» + «Бури», наследием, заказом, рынком и
     * исследованием (сохранение целиком: жилы, цены, деньги, репутация, бури).
     */
    public static String economy() throws Exception {
        ByteArrayOutputStream maps = new ByteArrayOutputStream();
        for (int k = 0; k <= 8; k++) {
            int m = k < 8 ? 1 << k : World.M_ISLANDS | World.M_POOR;
            maps.write(new World(777L + k, m, 0, null).ter);
        }
        byte[] perk = new byte[World.NP];
        perk[World.P_STOCK] = 1;
        perk[World.P_CASH] = 2;
        World w = new World(20261128L, World.M_POOR | World.M_STORMS, 1, perk);
        int hx = w.hubX, hy = w.hubY;
        // железо: бур -> печь (уголь сверху) -> конвейер в Базу; камень - так же снизу
        for (int r = 0; r < 2; r++) {
            int y = hy + r, x = hx - 6;
            w.setTerrain(x, y, r == 0 ? World.T_IRON : World.T_STONE);
            w.setTerrain(x + 1, y + (r == 0 ? -1 : 1), World.T_COAL);
            w.place(x, y, World.B_DRILL, 1);
            w.place(x + 1, y, World.B_FURNACE, 1);
            w.place(x + 1, y + (r == 0 ? -1 : 1), World.B_DRILL, r == 0 ? 2 : 0);
            for (int bx = x + 2; bx < hx; bx++) {
                w.place(bx, y, World.B_BELT, 1);
            }
        }
        Trade t = w.trade;
        t.accept(0);
        t.sell(World.I_BRICK, 10);
        t.buy(World.I_COAL, 10);
        t.research(Tech.DRILL);
        for (int i = 0; i < 3200; i++) {
            w.tick();
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        w.save(new DataOutputStream(bo));
        return Crc.of(maps.toByteArray()) + " " + Crc.of(bo.toByteArray());
    }

    /**
     * Отпечаток 0.6: энергосеть (день/ночь, солнце, батарея, ТЭЦ с углём, ЛЭП) и программируемый
     * контроллер (включает резервную ТЭЦ при разряде батареи < 40% и стопорит бур при избытке).
     */
    public static String power() throws Exception {
        World w = new World(20261129L, World.M_POWER, 0, null);
        int hx = w.hubX, hy = w.hubY;
        for (int y = hy - 5; y <= hy + 6; y++) {
            for (int x = hx - 6; x <= hx + 7; x++) {
                if (w.bt[y * World.W + x] == 0) {
                    w.setTerrain(x, y, World.T_GROUND);
                }
            }
        }
        w.setTerrain(hx - 4, hy, World.T_IRON);
        w.setTerrain(hx - 4, hy + 2, World.T_COAL);
        w.place(hx - 4, hy, World.B_DRILL, 1);
        w.place(hx - 3, hy, World.B_BELT, 1);
        w.place(hx - 2, hy, World.B_BELT, 1);
        w.place(hx - 1, hy, World.B_BELT, 1);
        // Солнце + батарея + ЛЭП + резервная ТЭЦ на угле с контроллером «Заряд < 40% -> ПУСК»
        w.place(hx + 3, hy, World.B_POLE, 0);
        w.place(hx + 4, hy, World.B_SOLAR, 0);
        w.place(hx + 4, hy + 1, World.B_SOLAR, 0);
        w.place(hx + 3, hy + 1, World.B_BATT, 0);
        w.place(hx - 4, hy + 2, World.B_DRILL, 1);
        w.place(hx - 3, hy + 2, World.B_GEN, 0);
        w.place(hx - 3, hy + 3, World.B_CTRL, 0);
        w.setCtrl(hx - 3, hy + 3, World.C_BLT, World.I_IRON, 8, 1); // Заряд < 40% -> ПУСК
        for (int i = 0; i < 1200; i++) {
            w.tick();
        }
        return w.pwrSup + "/" + w.pwrDem + " " + w.battPct + "% " + crc(w);
    }

    private static String crc(World w) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        w.save(new DataOutputStream(bo));
        return Crc.of(bo.toByteArray());
    }

    /** Отпечаток всех картинок изометрии (они рисуются целыми числами в массивы - как на ПК). */
    public static String iso() {
        return IsoArt.fingerprint();
    }

    /**
     * Маленький цех для проверок 3D и изометрии: мир по зерну, у Базы - бур, печь, конвейеры,
     * ящик, сборщик, развилка, перекрёсток; 60 тиков. Отдельный мир - fingerprint() не меняется.
     */
    static World demo() {
        World w = new World(20261127L);
        w.lvl = 2;
        for (int k = 1; k < World.NI; k++) {
            w.stock[k] = 500;
        }
        int hx = w.hubX, hy = w.hubY;
        // конвейер с запада в Базу и машины рядом
        for (int x = hx - 6; x < hx; x++) {
            w.place(x, hy, World.B_BELT, 1);
        }
        w.place(hx - 7, hy, World.B_CHEST, 1);
        w.place(hx - 3, hy - 1, World.B_FURNACE, 2);
        w.place(hx - 5, hy + 1, World.B_ASM, 0);
        w.place(hx + 3, hy + 1, World.B_SPLIT, 0);
        w.place(hx + 2, hy + 1, World.B_BELT, 3);
        w.place(hx + 3, hy, World.B_CROSS, 0);
        // бур на первой клетке руды в окне вокруг Базы
        boolean done = false;
        for (int y = hy - 8; y <= hy + 8 && !done; y++) {
            for (int x = hx - 8; x <= hx + 9 && !done; x++) {
                int t = w.terrain(x, y);
                if (t >= World.T_IRON && t <= World.T_STONE && w.place(x, y, World.B_DRILL, 2) == World.OK) {
                    done = true;
                }
            }
        }
        // предметы на ленте, чтобы были кубики
        for (int x = hx - 6; x < hx; x += 2) {
            int i = hy * World.W + x;
            w.it[i] = (byte) (World.I_IRON + (x & 3));
            w.pr[i] = 1;
            w.rc[i] = 1;
        }
        for (int i = 0; i < 60; i++) {
            w.tick();
        }
        return w;
    }

    /** Отпечатки трёх кадров 3D своим растеризатором (камера с трёх сторон, три зума). */
    public static String view3d() {
        World w = demo();
        View3D v = new View3D(W3, H3);
        StringBuffer sb = new StringBuffer();
        for (int k = 0; k < 3; k++) {
            v.yaw = 80 + k * 300;
            v.pitch = 110 + k * 40;
            v.zoom = k;
            v.render(w, w.hubX - 2, w.hubY, 0xFFFF60);
            if (k > 0) {
                sb.append(' ');
            }
            sb.append(v.crc());
        }
        return sb.toString();
    }

    /** Скорость своего 3D: n кадров с поворотом камеры; мс на кадр и что в кадре. */
    public static String speed3d(int n) {
        World w = demo();
        View3D v = new View3D(W3, H3);
        long t = System.currentTimeMillis();
        long polys = 0, px = 0;
        for (int k = 0; k < n; k++) {
            v.yaw = (80 + k * 37) & (View3D.ANG - 1);
            v.render(w, w.hubX - 2, w.hubY, 0xFFFF60);
            polys += v.polys;
            px += v.pixels;
        }
        long dt = System.currentTimeMillis() - t;
        return (dt / n) + " мс/кадр, " + (polys / n) + " мн., " + (px / n) + " пикс.";
    }

    /** То же через M3G, если он есть. Рисует в картинку и проверяет, что в ней не только фон. */
    public static String m3g(int n) throws Exception {
        try {
            Class.forName("javax.microedition.m3g.Graphics3D");
        } catch (Throwable e) {
            return "M3G нет";
        }
        Scene3D s = (Scene3D) Class.forName("games.factory.M3gView").newInstance();
        World w = demo();
        View3D v = new View3D(W3, H3);
        Image im = Image.createImage(W3, H3);
        Graphics g = im.getGraphics();
        long t = System.currentTimeMillis();
        for (int k = 0; k < n; k++) {
            v.yaw = (80 + k * 37) & (View3D.ANG - 1);
            s.draw(g, v, w, w.hubX - 2, w.hubY, 0, 0, 0xFFFF60);
        }
        long dt = System.currentTimeMillis() - t;
        int[] row = new int[W3];
        int changes = 0;
        for (int y = H3 / 4; y < H3; y += H3 / 4) {
            im.getRGB(row, 0, W3, 0, y, W3, 1);
            for (int x = 1; x < W3; x++) {
                if (row[x] != row[x - 1]) {
                    changes++;
                }
            }
        }
        if (changes < 6) {
            throw new Exception("M3G нарисовал пустой кадр (" + changes + " смен цвета)");
        }
        return (dt / n) + " мс/кадр, " + v.cq + " четырёхуг.";
    }

    /** Скорость изометрии: n кадров в картинку 128x160 (как на экране, через drawImage). */
    public static String speedIso(int n) {
        Art.init();
        IsoArt.init();
        World w = demo();
        IsoView iv = new IsoView();
        iv.w = w;
        iv.sw = 128;
        iv.mapY = 13;
        iv.mapH = 120;
        Image im = Image.createImage(128, 160);
        Graphics g = im.getGraphics();
        int cx = w.hubX - 2, cy = w.hubY;
        long t = System.currentTimeMillis();
        int calls = 0;
        for (int k = 0; k < n; k++) {
            iv.rot = (k / 4) & 3;
            iv.follow(cx, cy, true);
            calls = iv.paint(g, cx, cy, 0, 0, false, true, 0xFFFFFF);
        }
        long dt = System.currentTimeMillis() - t;
        return (dt / n) + " мс/кадр, " + calls + " drawImage";
    }
}
