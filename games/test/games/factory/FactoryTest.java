package games.factory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Arrays;

/** Проверки симуляции «Цеха» без экрана. Печатает OK/FAIL и итог; при ошибке - код выхода 1. */
public class FactoryTest {
    static int passed, failed;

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

    /** Мир с расчищенной землёй и богатым складом. */
    static World flat() {
        World w = new World(7);
        for (int y = 0; y < World.H; y++) {
            for (int x = 0; x < World.W; x++) {
                w.setTerrain(x, y, World.T_GROUND);
            }
        }
        for (int k = 1; k < World.NI; k++) {
            w.stock[k] = 10000;
        }
        w.lvl = 4;
        return w;
    }

    static int idx(int x, int y) {
        return y * World.W + x;
    }

    static void belts(World w, int x0, int y0, int n, int d) {
        for (int k = 0; k < n; k++) {
            w.place(x0 + World.DX[d] * k, y0 + World.DY[d] * k, World.B_BELT, d);
        }
    }

    public static void main(String[] args) throws Exception {
        generation();
        beltTravel();
        beltThroughput();
        drillRate();
        furnaceChain();
        furnaceFuelAndMix();
        assembler();
        recipeRefund();
        stallNoLoss();
        ringBelts();
        sideLoad();
        splitter();
        crossing();
        chestBuffer();
        costs();
        placementRules();
        goals();
        saveLoad();
        saveSize();
        playthrough();
        System.out.println("factory sim: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    static void generation() {
        World a = new World(42), b = new World(42), c = new World(43);
        check("генерация: одно зерно - одна карта", Arrays.equals(a.ter, b.ter));
        check("генерация: другое зерно - другая карта", !Arrays.equals(a.ter, c.ter));
        boolean allOre = true, clear = true, hub = true;
        String why = null;
        for (long s = 1; s <= 40; s++) {
            World w = new World(s * 7919);
            for (int t = World.T_IRON; t <= World.T_STONE; t++) {
                boolean found = false;
                for (int i = 0; i < World.N; i++) {
                    if (w.ter[i] == t && w.hubDist(i % World.W, i / World.W) <= 10) {
                        found = true;
                    }
                }
                if (!found) {
                    allOre = false;
                    why = "зерно " + s * 7919 + " руда " + t;
                }
            }
            for (int i = 0; i < World.N; i++) {
                int x = i % World.W, y = i / World.W;
                if (w.hubDist(x, y) <= 3 && w.ter[i] != World.T_GROUND) {
                    clear = false;
                }
                if (w.hubDist(x, y) == 0 && w.bt[i] != World.B_HUB) {
                    hub = false;
                }
            }
        }
        check("генерация: все 4 руды ближе 10 клеток от Базы (40 карт)", allOre, why);
        check("генерация: вокруг Базы чисто", clear);
        check("генерация: База 2x2 в центре", hub);
    }

    /** Предмет проезжает 5 клеток конвейера ровно за 5*STEPS тиков. */
    static void beltTravel() {
        World w = flat();
        belts(w, 5, 5, 5, 1);
        w.place(10, 5, World.B_CHEST, 1);
        w.accept(idx(5, 5), World.I_IRON, 1);
        int n = 0;
        while (w.o[idx(10, 5)] == 0 && n < 100) {
            w.tick();
            n++;
        }
        check("конвейер: 5 клеток за 20 тиков", n == 5 * World.STEPS, "тиков " + n);
    }

    /** Непрерывная подача: конвейер везёт 1 предмет за STEPS тиков, без разрывов. */
    static void beltThroughput() {
        World w = flat();
        int y = w.hubY;
        belts(w, w.hubX - 8, y, 8, 1);
        int start = idx(w.hubX - 8, y);
        int d0 = 0;
        for (int t = 0; t < 300; t++) {
            if (w.it[start] == 0) {
                w.accept(start, World.I_IRON, 1);
            }
            w.tick();
            if (t == 99) {
                d0 = w.delivered[World.I_IRON];
            }
        }
        int got = w.delivered[World.I_IRON] - d0;
        check("конвейер: пропускная 1 предмет / 4 тика", got == 200 / World.STEPS, "за 200 тиков " + got);
    }

    static void drillRate() {
        World w = flat();
        int y = w.hubY;
        w.setTerrain(w.hubX - 4, y, World.T_COAL);
        w.place(w.hubX - 4, y, World.B_DRILL, 1);
        belts(w, w.hubX - 3, y, 3, 1);
        for (int t = 0; t < 100; t++) {
            w.tick();
        }
        int d0 = w.delivered[World.I_COAL];
        for (int t = 0; t < 320; t++) {
            w.tick();
        }
        int got = w.delivered[World.I_COAL] - d0;
        check("бур -> конвейер -> База: 1 кусок / 16 тиков", got == 20, "за 320 тиков " + got);
    }

    static void furnaceChain() {
        World w = flat();
        int y = w.hubY, x = w.hubX - 6;
        w.setTerrain(x, y, World.T_IRON);
        w.setTerrain(x + 1, y - 1, World.T_COAL);
        w.place(x, y, World.B_DRILL, 1);
        w.place(x + 1, y, World.B_FURNACE, 1);
        w.place(x + 1, y - 1, World.B_DRILL, 2);
        belts(w, x + 2, y, 4, 1);
        for (int t = 0; t < 200; t++) {
            w.tick();
        }
        int d0 = w.delivered[World.I_IRON];
        for (int t = 0; t < 320; t++) {
            w.tick();
        }
        int got = w.delivered[World.I_IRON] - d0;
        check("бур+уголь -> печь -> База: 1 ЖП / 16 тиков", got == 20, "за 320 тиков " + got);
        int f = idx(x + 1, y);
        check("печь: уголь копится до предела, угольный бур стоит",
            w.b[f] == World.FURN_IN && w.o[idx(x + 1, y - 1)] == World.DRILL_OUT,
            "уголь " + w.b[f]);
    }

    static void furnaceFuelAndMix() {
        World w = flat();
        w.place(5, 5, World.B_FURNACE, 1);
        w.place(6, 5, World.B_CHEST, 1);
        int f = idx(5, 5);
        for (int k = 0; k < 8; k++) {
            w.accept(f, World.I_COPPER_ORE, 1);
        }
        w.accept(f, World.I_COAL, 1);
        w.accept(f, World.I_COAL, 1);
        check("печь: другую руду не берёт, пока занята", !w.accept(f, World.I_STONE, 1));
        check("печь: пластины не берёт", !w.accept(f, World.I_IRON, 1));
        for (int t = 0; t < 400; t++) {
            w.tick();
        }
        int c = idx(6, 5);
        check("печь: 8 руды + 2 угля = 8 МП, уголь кончился",
            w.o[c] == 8 && w.ok[c] == World.I_COPPER && w.b[f] == 0 && w.rc[f] == 0 && w.a[f] == 0,
            "в ящике " + w.o[c] + ", уголь " + w.b[f] + ", заряд " + w.rc[f]);
        check("печь: после опустошения берёт камень", w.accept(f, World.I_STONE, 1));
        for (int t = 0; t < 100; t++) {
            w.tick();
        }
        check("печь: без угля не плавит, руда цела", w.a[f] == 1 && w.o[f] == 0);
    }

    static void assembler() {
        World w = flat();
        w.place(5, 5, World.B_ASM, 1);
        w.place(6, 5, World.B_CHEST, 1);
        int a = idx(5, 5);
        w.setRecipe(5, 5, 0);
        int took = 0;
        for (int k = 0; k < 6; k++) {
            took += w.accept(a, World.I_IRON, 1) ? 1 : 0;
        }
        check("сборщик: вход шестерни держит 4 ЖП", took == 4, "взял " + took);
        check("сборщик: чужой предмет не берёт", !w.accept(a, World.I_COPPER, 1));
        int n = 0;
        while (w.o[idx(6, 5)] < 2 && n < 200) {
            w.tick();
            n++;
        }
        check("сборщик: 4 ЖП -> 2 шестерни за 2 цикла", w.o[idx(6, 5)] == 2 && w.ok[idx(6, 5)] == World.I_GEAR
            && w.a[a] == 0 && n <= 2 * 16 + 2, "тиков " + n);
        // схема: два входа
        w.setRecipe(5, 5, 2);
        w.accept(a, World.I_IRON, 1);
        for (int k = 0; k < 3; k++) {
            w.accept(a, World.I_WIRE, 1);
        }
        for (int t = 0; t < 30; t++) {
            w.tick();
        }
        check("сборщик: ЖП + 3 провода = схема", w.o[a] == 1 && w.ok[a] == World.I_CIRCUIT && w.a[a] == 0
            && w.b[a] == 0, "o=" + w.o[a]);
        // в ящике шестерни - схема туда не влезет и ждёт в выходе
        check("сборщик: выход ждёт, если ящик занят другим", w.o[idx(6, 5)] == 2 && w.ok[idx(6, 5)] == World.I_GEAR);
    }

    static void recipeRefund() {
        World w = flat();
        w.place(5, 5, World.B_ASM, 1);
        int a = idx(5, 5);
        w.accept(a, World.I_IRON, 1);
        w.accept(a, World.I_IRON, 1);
        w.accept(a, World.I_IRON, 1);
        int before = w.stock[World.I_IRON];
        w.setRecipe(5, 5, 1);
        check("смена рецепта: ингредиенты вернулись на склад", w.stock[World.I_IRON] == before + 3 && w.a[a] == 0);
        World low = flat();
        low.lvl = 1;
        low.place(5, 5, World.B_ASM, 1);
        check("закрытый рецепт не выбирается", !low.setRecipe(5, 5, 3) && low.recipeAt(5, 5) == 0);
    }

    /** Конвейер упирается в пустую землю: всё встаёт, но ничего не пропадает и не множится. */
    static void stallNoLoss() {
        World w = flat();
        belts(w, 5, 5, 6, 1);
        int start = idx(5, 5), fed = 0;
        for (int t = 0; t < 300; t++) {
            if (w.it[start] == 0 && fed < 10 && w.accept(start, World.I_GEAR, 1)) {
                fed++;
            }
            w.tick();
        }
        boolean full = true;
        for (int k = 0; k < 6; k++) {
            full &= w.it[idx(5 + k, 5)] == World.I_GEAR;
        }
        check("затор: 6 клеток - 6 предметов, по одному на клетку", w.itemsInside() == 6 && full && fed == 6,
            "внутри " + w.itemsInside() + ", подано " + fed);
        // сносим голову - предметы снова едут, снесённый уходит на склад
        int gears = w.stock[World.I_GEAR];
        w.demolish(10, 5);
        check("снос конвейера с грузом: груз на склад", w.stock[World.I_GEAR] == gears + 1 && w.itemsInside() == 5);
    }

    static void ringBelts() {
        // кольцо 4x3: 10 клеток
        World w = flat();
        int[][] ring = new int[10][];
        int n = 0;
        for (int x = 5; x < 8; x++) {
            ring[n++] = new int[] {x, 5, 1};
        }
        for (int y = 5; y < 7; y++) {
            ring[n++] = new int[] {8, y, 2};
        }
        for (int x = 8; x > 5; x--) {
            ring[n++] = new int[] {x, 7, 3};
        }
        for (int y = 7; y > 5; y--) {
            ring[n++] = new int[] {5, y, 0};
        }
        for (int[] r : ring) {
            w.place(r[0], r[1], World.B_BELT, r[2]);
        }
        for (int k = 0; k < 4; k++) {
            w.accept(idx(ring[k * 2][0], ring[k * 2][1]), World.I_WIRE, ring[k * 2][2]);
        }
        int[] seen = new int[10];
        for (int t = 0; t < 1000; t++) {
            w.tick();
            for (int k = 0; k < 10; k++) {
                if (w.it[idx(ring[k][0], ring[k][1])] != 0) {
                    seen[k]++;
                }
            }
        }
        boolean moved = true;
        for (int k = 0; k < 10; k++) {
            moved &= seen[k] > 0;
        }
        check("кольцо с промежутками: 4 предмета живут 1000 тиков и ездят по всем клеткам",
            w.itemsInside() == 4 && moved, "внутри " + w.itemsInside());
        // полностью забитое кольцо стоит, но не теряет и не множит предметы
        World f = flat();
        for (int[] r : ring) {
            f.place(r[0], r[1], World.B_BELT, r[2]);
            f.accept(idx(r[0], r[1]), World.I_WIRE, r[2]);
        }
        for (int t = 0; t < 200; t++) {
            f.tick();
        }
        check("забитое кольцо: 10 из 10 на месте", f.itemsInside() == 10);
    }

    static void sideLoad() {
        World w = flat();
        int y = w.hubY;
        belts(w, w.hubX - 6, y, 6, 1);
        belts(w, w.hubX - 3, y - 4, 4, 2);
        int top = idx(w.hubX - 3, y - 4), main = idx(w.hubX - 6, y);
        for (int t = 0; t < 400; t++) {
            if (w.it[top] == 0) {
                w.accept(top, World.I_COPPER, 2);
            }
            if (w.it[main] == 0) {
                w.accept(main, World.I_IRON, 1);
            }
            w.tick();
        }
        int cu = w.delivered[World.I_COPPER], fe = w.delivered[World.I_IRON];
        check("сбоку на конвейер: слияние поровну (молния)", cu > 40 && Math.abs(cu - fe) <= 2,
            "МП " + cu + ", ЖП " + fe);
        check("сбоку на конвейер: общий поток не больше 1 / 4 тика", cu + fe <= 400 / World.STEPS);
    }

    static void splitter() {
        World w = flat();
        w.lvl = 2;
        belts(w, 5, 10, 3, 1);
        w.place(8, 10, World.B_SPLIT, 0);
        belts(w, 8, 9, 2, 0);
        belts(w, 9, 10, 2, 1);
        belts(w, 8, 11, 2, 2);
        w.place(8, 7, World.B_CHEST, 0);
        w.place(11, 10, World.B_CHEST, 1);
        w.place(8, 13, World.B_CHEST, 2);
        int start = idx(5, 10), fed = 0;
        for (int t = 0; t < 600; t++) {
            if (w.it[start] == 0 && fed < 30 && w.accept(start, World.I_IRON, 1)) {
                fed++;
            }
            w.tick();
        }
        int a = w.o[idx(8, 7)], b = w.o[idx(11, 10)], c = w.o[idx(8, 13)];
        check("развилка: 30 предметов поровну на 3 выхода", a == 10 && b == 10 && c == 10,
            a + "/" + b + "/" + c);
        check("развилка: назад во вход не отдаёт", w.it[idx(7, 10)] == 0 && w.itemsInside() == 30);
    }

    static void crossing() {
        World w = flat();
        w.lvl = 2;
        belts(w, 5, 10, 3, 1);
        w.place(8, 10, World.B_CROSS, 0);
        belts(w, 9, 10, 2, 1);
        w.place(11, 10, World.B_CHEST, 1);
        belts(w, 8, 7, 3, 2);
        belts(w, 8, 11, 2, 2);
        w.place(8, 13, World.B_CHEST, 2);
        int h = idx(5, 10), v = idx(8, 7);
        for (int t = 0; t < 400; t++) {
            if (w.it[h] == 0) {
                w.accept(h, World.I_IRON, 1);
            }
            if (w.it[v] == 0) {
                w.accept(v, World.I_COPPER, 2);
            }
            w.tick();
        }
        int ce = idx(11, 10), cs = idx(8, 13);
        check("перекрёсток: потоки не смешиваются", w.ok[ce] == World.I_IRON && w.ok[cs] == World.I_COPPER
            && w.o[ce] > 20 && w.o[cs] > 20, w.o[ce] + " ЖП, " + w.o[cs] + " МП");
    }

    static void chestBuffer() {
        World w = flat();
        int y = w.hubY;
        w.place(w.hubX - 3, y, World.B_CHEST, 1);
        belts(w, w.hubX - 2, y, 2, 1);
        int c = idx(w.hubX - 3, y);
        for (int k = 0; k < 60; k++) {
            w.accept(c, World.I_BRICK, 1);
        }
        check("ящик: держит не больше 50", w.o[c] == 50);
        check("ящик: другой вид не берёт", !w.accept(c, World.I_IRON, 1));
        for (int t = 0; t < 400; t++) {
            w.tick();
        }
        check("ящик: выдаёт вперёд до конца", w.o[c] == 0 && w.delivered[World.I_BRICK] == 50);
    }

    static void costs() {
        World w = new World(5);
        int fe = w.stock(World.I_IRON), br = w.stock(World.I_BRICK);
        int x = -1, y = -1;
        for (int i = 0; i < World.N && x < 0; i++) {
            if (w.ter[i] == World.T_IRON && w.bt[i] == 0) {
                x = i % World.W;
                y = i / World.W;
            }
        }
        int e = w.place(x, y, World.B_DRILL, 0);
        check("цена: бур стоит 6 ЖП и 4 Кр", e == World.OK && w.stock(World.I_IRON) == fe - 6
            && w.stock(World.I_BRICK) == br - 4);
        w.demolish(x, y);
        check("снос: цена вернулась полностью", w.stock(World.I_IRON) == fe && w.stock(World.I_BRICK) == br
            && w.building(x, y) == 0);
        w.stock[World.I_BRICK] = 3;
        e = w.place(x, y, World.B_DRILL, 0);
        check("цена: без кирпича бур не строится", e == World.E_COST && w.building(x, y) == 0
            && w.missing(World.B_DRILL) == World.I_BRICK && w.stock(World.I_IRON) == fe);
        // снос печи с содержимым
        World f = flat();
        f.place(5, 5, World.B_FURNACE, 0);
        int i = idx(5, 5);
        f.accept(i, World.I_IRON_ORE, 0);
        f.accept(i, World.I_IRON_ORE, 0);
        f.accept(i, World.I_COAL, 0);
        int ore = f.stock[World.I_IRON_ORE], coal = f.stock[World.I_COAL];
        f.demolish(5, 5);
        check("снос печи: руда и уголь на склад", f.stock[World.I_IRON_ORE] == ore + 2
            && f.stock[World.I_COAL] == coal + 1 && f.nlist == 0);
    }

    static void placementRules() {
        World w = flat();
        w.lvl = 0;
        w.setTerrain(5, 5, World.T_ROCK);
        w.setTerrain(6, 5, World.T_WATER);
        check("нельзя строить на скале и воде", w.place(5, 5, World.B_BELT, 0) == World.E_TERRAIN
            && w.place(6, 5, World.B_BELT, 0) == World.E_TERRAIN);
        check("бур только на руде", w.place(7, 5, World.B_DRILL, 0) == World.E_ORE);
        w.place(8, 5, World.B_BELT, 0);
        check("занятая клетка", w.place(8, 5, World.B_CHEST, 0) == World.E_BUSY);
        check("сборщик закрыт до первой цели", w.place(9, 5, World.B_ASM, 0) == World.E_LOCKED);
        check("Базу не снести", !w.demolish(w.hubX, w.hubY) && w.building(w.hubX, w.hubY) == World.B_HUB);
        check("за краем карты нельзя", w.place(-1, 0, World.B_BELT, 0) == World.E_BOUNDS);
    }

    static void goals() {
        World w = new World(3);
        int hub = idx(w.hubX, w.hubY);
        for (int k = 0; k < 30; k++) {
            w.accept(hub, World.I_IRON, 1);
        }
        check("цель 1 не выполнена без кирпича", w.level() == 0 && w.gp[0] == 30);
        for (int k = 0; k < 20; k++) {
            w.accept(hub, World.I_BRICK, 1);
        }
        check("цель 1 выполнена: открыт сборщик", w.level() == 1 && w.unlocked(World.B_ASM) && w.msgSeq == 1);
        check("излишки не идут в следующую цель", w.gp[0] == 0 && w.gp[1] == 0);
        check("доставленное - на склад", w.stock(World.I_IRON) == 80 + 30 && w.stock(World.I_BRICK) == 40 + 20);
        int fe = w.stock[World.I_IRON];
        w.place(w.hubX - 2, w.hubY, World.B_BELT, 0);
        w.stock[World.I_IRON] = fe + 1;
        w.demolish(w.hubX - 2, w.hubY);
        check("возврат при сносе в цель не засчитывается", w.gp[0] == 0);
    }

    static byte[] bytes(World w) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        w.save(new DataOutputStream(bo));
        return bo.toByteArray();
    }

    static World restore(byte[] b) throws Exception {
        return World.load(new DataInputStream(new ByteArrayInputStream(b)));
    }

    static String diff(World a, World b) {
        if (!Arrays.equals(a.ter, b.ter)) {
            return "ter";
        }
        byte[][] x = {a.bt, a.dir, a.it, a.pr, a.a, a.b, a.o, a.ok, a.rc, a.mp};
        byte[][] y = {b.bt, b.dir, b.it, b.pr, b.a, b.b, b.o, b.ok, b.rc, b.mp};
        for (int k = 0; k < x.length; k++) {
            if (!Arrays.equals(x[k], y[k])) {
                return "массив " + k;
            }
        }
        if (!Arrays.equals(a.stock, b.stock) || !Arrays.equals(a.delivered, b.delivered)) {
            return "склад";
        }
        if (a.tick != b.tick || a.lvl != b.lvl || a.gp[0] != b.gp[0] || a.gp[1] != b.gp[1] || a.nlist != b.nlist) {
            return "счётчики";
        }
        return null;
    }

    static void saveLoad() throws Exception {
        Script s = new Script(11);
        s.stage0();
        s.waitLevel(1, 20000);
        s.stage1();
        for (int t = 0; t < 333; t++) {
            s.w.tick();
        }
        World b = restore(bytes(s.w));
        check("сохранение: состояние после загрузки то же", diff(s.w, b) == null, diff(s.w, b));
        for (int t = 0; t < 500; t++) {
            s.w.tick();
            b.tick();
        }
        check("сохранение: 500 тиков спустя миры совпадают", diff(s.w, b) == null, diff(s.w, b));
        byte[] bad = bytes(s.w);
        bad[0] = 0;
        boolean thrown = false;
        try {
            restore(bad);
        } catch (java.io.IOException e) {
            thrown = true;
        }
        check("сохранение: чужие байты не загружаются", thrown);
    }

    static void saveSize() throws Exception {
        World w = flat();
        w.lvl = 2;
        int n = 0;
        for (int i = 0; i < World.N; i++) {
            if (w.bt[i] == 0) {
                int type = i % 3 == 0 ? World.B_FURNACE : i % 7 == 0 ? World.B_SPLIT : World.B_BELT;
                if (w.place(i % World.W, i / World.W, type, i & 3) == World.OK) {
                    n++;
                }
            }
        }
        for (int t = 0; t < 50; t++) {
            w.tick();
        }
        int size = bytes(w).length;
        check("сохранение: вся карта застроена (" + n + " зданий) - запись " + size + " байт < 30 КБ",
            size < 30 * 1024);
        check("сохранение: застроенная карта читается обратно", diff(w, restore(bytes(w))) == null);
    }

    static void playthrough() {
        Script s = new Script(2024);
        long t0 = System.nanoTime();
        int ticks = s.playAll();
        long ms = (System.nanoTime() - t0) / 1000000;
        check("прохождение: сценарий строит всё без ошибок", s.fail == null, s.fail);
        check("прохождение: все 5 целей выполнены", ticks > 0 && s.w.won(),
            "уровень " + s.w.level() + ", тиков " + s.w.tickCount());
        System.out.println("     прохождение заняло " + s.w.tickCount() + " тиков = "
            + s.w.tickCount() / World.TPS / 60 + " мин игры (на ПК " + ms + " мс)");
        boolean neg = false;
        for (int k = 0; k < World.NI; k++) {
            neg |= s.w.stock[k] < 0;
        }
        check("прохождение: склад нигде не ушёл в минус", !neg);
        int m0 = s.w.delivered[World.I_MOTOR];
        for (int t = 0; t < 2000; t++) {
            s.w.tick();
        }
        check("после победы игра продолжается: моторы идут", s.w.delivered[World.I_MOTOR] > m0);
    }
}
