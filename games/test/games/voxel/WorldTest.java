package games.voxel;

import java.util.Arrays;

/** Генерация острова: одинаковость по зерну, слои, вода, руда, пещеры, деревья, высоты столбцов. */
public class WorldTest {
    public static void main(String[] a) {
        long t = System.nanoTime();
        World w = Gen.make(SelfCheck.SEED);
        System.out.println("генерация (ПК, с JIT): " + (System.nanoTime() - t) / 1000000 + " мс");
        World w2 = Gen.make(SelfCheck.SEED);
        Check.t("то же зерно - тот же мир до клетки", Arrays.equals(w.b, w2.b));
        Check.t("другое зерно - другой мир", !Arrays.equals(w.b, Gen.make(SelfCheck.SEED + 1).b));
        Check.t("отпечаток мира как в самопроверке", SelfCheck.fingerprint().equals(SelfCheckTest.FINGERPRINT));

        int[] cnt = new int[Blk.N];
        boolean bedrock = true, waterOk = true, noMod = true;
        for (int x = 0; x < World.W; x++) {
            for (int z = 0; z < World.D; z++) {
                bedrock &= w.get(x, 0, z) == Blk.BEDROCK;
                for (int y = 0; y < World.H; y++) {
                    int v = w.get(x, y, z);
                    cnt[v]++;
                    if (v == Blk.WATER && y >= World.SEA) {
                        waterOk = false;
                    }
                    noMod &= !w.modified(World.idx(x, y, z));
                }
            }
        }
        for (int i = 0; i < Blk.N; i++) {
            System.out.println("  " + Blk.NAME[i] + ": " + cnt[i]);
        }
        Check.t("на дне везде основа", bedrock);
        Check.t("вода только ниже уровня моря", waterOk);
        Check.t("после генерации нет пометок «изменён»", noMod);
        Check.t("есть все виды природных блоков", cnt[Blk.GRASS] > 200 && cnt[Blk.DIRT] > 500 && cnt[Blk.STONE] > 5000
                && cnt[Blk.SAND] > 100 && cnt[Blk.WATER] > 2000 && cnt[Blk.LOG] > 10 && cnt[Blk.LEAVES] > 100
                && cnt[Blk.COAL] > 20 && cnt[Blk.COPPER] > 5);
        Check.t("рукотворных блоков в природе нет (кроме маяка: 16 кирпичей и чаша)", cnt[Blk.PLANKS] == 0
                && cnt[Blk.BRICK] == 16 && cnt[Blk.GLOW] == 0 && cnt[Blk.BOWL] == 1 && cnt[Blk.LAMP] == 0
                && cnt[Blk.BENCH] == 0 && cnt[Blk.FIRE] == 0 && cnt[Blk.SPROUT] == 0);
        Check.t("галька есть (дно и гнёзда в камне)", cnt[Blk.GRAVEL] > 30);
        // старый маяк: чаша на самой высокой горе, вокруг пол из кирпича, над чашей пусто
        int hi = 0;
        for (int x = 8; x < World.W - 8; x++) {
            for (int z = 8; z < World.D - 8; z++) {
                if (x < w.bx - 1 || x > w.bx + 1 || z < w.bz - 1 || z > w.bz + 1) {
                    int y = w.surface(x, z);
                    while (y > 0 && (w.get(x, y, z) == Blk.LEAVES || w.get(x, y, z) == Blk.LOG || !Blk.solid(w.get(x, y, z)))) {
                        y--;   // деревья - не горы
                    }
                    hi = Math.max(hi, y);
                }
            }
        }
        Check.t("чаша маяка выше всех гор вокруг (деревья не в счёт)", w.bx >= 0 && w.get(w.bx, w.by, w.bz) == Blk.BOWL && w.by > hi
                && w.get(w.bx, w.by - 1, w.bz) == Blk.BRICK && w.get(w.bx, w.by + 1, w.bz) == Blk.AIR
                && w.get(w.bx + 1, w.by, w.bz) == Blk.AIR && w.get(w.bx + 1, w.by - 1, w.bz) == Blk.BRICK);
        boolean ruins = true;
        for (int s = 1; s <= 20; s++) {
            World ws = Gen.make(s * 7919);
            ruins &= ws.bx >= 0 && ws.by + 2 < World.H && ws.get(ws.bx, ws.by, ws.bz) == Blk.BOWL;
        }
        Check.t("20 зёрен: маяк есть и огню есть место", ruins);
        World old = Gen.make(SelfCheck.SEED, 1);
        Check.t("генератор версии 1 - как в первой «Тверди» (35947e6d), без гальки и маяка",
                games.Crc.of(old.b).equals("35947e6d/55296") && old.bx < 0);

        // остров: середина над водой, углы карты под водой
        Check.t("середина острова - суша", w.surface(24, 24) >= World.SEA);
        Check.t("углы карты - море", w.get(0, World.SEA - 1, 0) == Blk.WATER && w.get(47, World.SEA - 1, 47) == Blk.WATER
                && w.get(0, World.SEA - 1, 47) == Blk.WATER && w.get(47, World.SEA - 1, 0) == Blk.WATER);
        Check.t("за краем - море (песок, вода, воздух)", w.get(-1, 0, 5) == Blk.SAND && w.get(60, 5, 5) == Blk.WATER
                && w.get(-3, World.SEA, -3) == Blk.AIR && w.get(5, -1, 5) == Blk.BEDROCK && w.get(5, World.H, 5) == Blk.AIR);

        // пещеры: пустоты под землёй, у которых над головой есть твёрдое
        int cave = 0;
        for (int x = 0; x < World.W; x++) {
            for (int z = 0; z < World.D; z++) {
                int s = w.surface(x, z);
                for (int y = 1; y < s - 1; y++) {
                    if (w.get(x, y, z) == Blk.AIR) {
                        cave++;
                    }
                }
            }
        }
        System.out.println("  пустот под землёй: " + cave);
        Check.t("есть пещеры (пустоты под поверхностью)", cave > 100);

        // высоты столбцов
        boolean cols = true;
        for (int x = 0; x < World.W; x++) {
            for (int z = 0; z < World.D; z++) {
                int top = World.H;
                while (top > 0 && w.get(x, top - 1, z) == Blk.AIR) {
                    top--;
                }
                int fl = 0;
                while (fl < World.H && Blk.solid(w.get(x, fl, z))) {
                    fl++;
                }
                cols &= w.top[x * World.D + z] == top && w.floor[x * World.D + z] == fl;
            }
        }
        Check.t("top и floor столбцов верны", cols);
        int mh = 0;
        for (int i = 0; i < w.top.length; i++) {
            mh = Math.max(mh, w.top[i]);
        }
        Check.t("maxH = самый высокий столбец", w.maxH == mh);

        // правка пересчитывает высоты
        int c = 10 * World.D + 10;
        int tp = w.top[c];
        w.set(10, tp, 10, Blk.BRICK);
        Check.t("поставили выше - top вырос", w.top[c] == tp + 1 && w.modified(World.idx(10, tp, 10)));
        w.set(10, 0, 10, Blk.AIR);
        Check.t("вынули низ - floor = 0", w.floor[c] == 0);
        w.set(-1, 5, 3, Blk.STONE);
        w.set(3, World.H, 3, Blk.STONE);
        Check.t("за краем ставить нельзя (тихо)", w.get(-1, 5, 3) == Blk.WATER && w.get(3, World.H, 3) == Blk.AIR);

        // точка появления: на суше, ноги в воздухе, под ногами твёрдое
        for (int s = 1; s <= 20; s++) {
            World ws = Gen.make(s * 7919);
            int[] sp = Gen.spawn(ws);
            Play p = new Play(ws);
            boolean good = Blk.solid(ws.get(sp[0], sp[1] - 1, sp[2])) && ws.get(sp[0], sp[1], sp[2]) == Blk.AIR
                    && ws.get(sp[0], sp[1] + 1, sp[2]) == Blk.AIR && sp[1] >= World.SEA && !p.hits(p.x, p.y, p.z);
            if (!good) {
                Check.t("точка появления для зерна " + s * 7919, false);
            }
        }
        Check.t("20 зёрен: точка появления на суше, тело свободно", true);
        Check.done("WorldTest");
    }
}
