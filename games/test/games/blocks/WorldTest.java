package games.blocks;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;

import javax.imageio.ImageIO;

/** Генерация мира: детерминизм, точка появления, поверхность, пещеры, руды, дно. */
public class WorldTest {
    static final int[] MAPC = {
        0x9CCCF0, 0x5DB83A, 0x8A5A32, 0x8C8C92, 0xE2CE8A, 0x98A2B2, 0x6A4628, 0x3E8E2E, 0xC08A4E,
        0x1E1E22, 0xD87A38, 0xF4D6C4, 0xD050F0, 0x30303A, 0xFFD040, 0xC08A4E, 0x606068, 0xC8F0FF,
        0xA84432, 0xF0D468, 0xFFE890, 0xFF6020, 0x40D0A0, 0xA0F8FF,
    };

    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[0] : null;
        long t0 = System.nanoTime();
        World w1 = Gen.make(12345);
        long ms = (System.nanoTime() - t0) / 1000000;
        System.out.println("генерация 256x64: " + ms + " мс на ПК");
        World w2 = Gen.make(12345);
        World w3 = Gen.make(777);
        Check.t("одно зерно - один мир", Arrays.equals(w1.t, w2.t));
        Check.t("другое зерно - другой мир", !Arrays.equals(w1.t, w3.t));
        Check.t("размер мира 256x64 = 16 КБ", w1.t.length == 256 * 64);

        boolean spawnOk = true, contOk = true, bottomOk = true, crustOk = true, sandOk = true, caveOk = true;
        boolean crystalDeep = true, oreDeeper = true, treesOk = true, noMouth = true;
        int minCave = Integer.MAX_VALUE, maxCave = 0;
        for (int seed = 1; seed <= 12; seed++) {
            World w = Gen.make(seed * 7919);
            Play p = new Play(w);
            int cx = p.p.col();
            int fy = p.p.feet();
            if (!w.solid(cx, fy + 1) || w.solid(cx, fy) || w.solid(cx, fy - 1) || p.p.hits(w, p.p.x, p.p.y)) {
                spawnOk = false;
                System.out.println("  зерно " + seed + ": плохая точка появления");
            }
            int caves = 0, coalY = 0, coalN = 0, ironY = 0, ironN = 0, logs = 0;
            for (int x = 0; x < w.w; x++) {
                int s = w.surf[x];
                if (x > 0 && Math.abs(s - w.surf[x - 1]) > 3) {
                    contOk = false;
                }
                if (s < 8 || s > 40) {
                    contOk = false;
                }
                if (w.get(x, w.h - 1) != Blocks.BEDROCK) {
                    bottomOk = false;
                }
                for (int y = s; y < s + 3; y++) {
                    if (!w.solid(x, y)) {
                        crustOk = false;
                    }
                }
                if (w.get(x, s) != Blocks.GRASS && w.get(x, s) != Blocks.SAND) {
                    noMouth = false;
                }
                for (int y = 0; y < w.h; y++) {
                    int b = w.get(x, y);
                    if (b == Blocks.SAND && !w.solid(x, y + 1)) {
                        sandOk = false;
                    }
                    if (b == Blocks.AIR && y > s) {
                        caves++;
                    }
                    if (b == Blocks.COAL) {
                        coalY += y;
                        coalN++;
                    }
                    if (b == Blocks.IRON) {
                        ironY += y;
                        ironN++;
                    }
                    if (b == Blocks.CRYSTAL && y < w.h - 16) {
                        crystalDeep = false;
                    }
                    if (b == Blocks.LOG) {
                        logs++;
                    }
                }
            }
            minCave = Math.min(minCave, caves);
            maxCave = Math.max(maxCave, caves);
            int under = 0;
            for (int x = 0; x < w.w; x++) {
                under += w.h - w.surf[x];
            }
            if (caves < under / 20 || caves > under / 2) {
                caveOk = false;
            }
            if (coalN < 40 || ironN < 20 || ironY / ironN <= coalY / coalN) {
                oreDeeper = false;
            }
            if (logs < 20) {
                treesOk = false;
            }
        }
        System.out.println("пустот под землёй: от " + minCave + " до " + maxCave + " клеток");
        Check.t("точка появления: под ногами твёрдое, тело и голова в воздухе (12 зёрен)", spawnOk);
        Check.t("поверхность непрерывна: перепад соседних столбцов <= 3, высота 8..40", contOk);
        Check.t("дно мира - сплошная Основа (нет бездонных дыр)", bottomOk);
        Check.t("корка 3 клетки под поверхностью цела, пещеры не выходят наружу", crustOk && noMouth);
        Check.t("песок всегда лежит на твёрдом", sandOk);
        Check.t("пещеры есть, но занимают 5..50% подземелья", caveOk);
        Check.t("уголь выше железа в среднем, руд достаточно", oreDeeper);
        Check.t("самоцветы только у дна", crystalDeep);
        Check.t("деревья растут", treesOk);

        // версия 2: жаровик - только в жарком пласте, светомох - под каменным сводом, и мир
        // отличается от мира версии 1 (без второго прохода) только этими клетками
        boolean emberOk = true, mossOk = true, compat = true;
        int embers = 0, moss = 0;
        for (int sd = 1; sd <= 6; sd++) {
            World v2 = Gen.make(sd * 977);
            World v1 = Gen.make(sd * 977, World.W, World.H, false);
            for (int x = 0; x < v2.w; x++) {
                for (int y = 0; y < v2.h; y++) {
                    int b2 = v2.get(x, y), b1 = v1.get(x, y);
                    if (b2 == Blocks.EMBER) {
                        embers++;
                        emberOk &= y >= v2.h - Play.HOT_ROWS;
                    }
                    if (b2 == Blocks.MOSS) {
                        moss++;
                        mossOk &= v2.get(x, y - 1) == Blocks.STONE;
                    }
                    if (b1 != b2) {
                        compat &= (b1 == Blocks.STONE && b2 == Blocks.EMBER) || (b1 == Blocks.AIR && b2 == Blocks.MOSS);
                    }
                }
            }
        }
        System.out.println("жаровика на 6 мирах: " + embers + ", светомха: " + moss);
        Check.t("жаровик только в жарком пласте и его хватает на маяк", emberOk && embers >= 6 * 15);
        Check.t("светомох висит под камнем и встречается", mossOk && moss >= 6 * 10);
        Check.t("мир версии 2 = мир версии 1 + жаровик и светомох (старые сохранения ложатся)", compat);

        // карта мира для документации: 1 клетка = 2x2 px
        if (dir != null) {
            BufferedImage im = new BufferedImage(w1.w * 2, w1.h * 2, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < w1.w; x++) {
                for (int y = 0; y < w1.h; y++) {
                    int b = w1.get(x, y);
                    int c = MAPC[b];
                    if (b == Blocks.AIR && y > w1.surf[x]) {
                        c = 0x2A2420;
                    }
                    for (int k = 0; k < 4; k++) {
                        im.setRGB(x * 2 + (k & 1), y * 2 + (k >> 1), c);
                    }
                }
            }
            new File(dir).mkdirs();
            ImageIO.write(im, "png", new File(dir, "world_map.png"));
        }
        Check.done("WorldTest");
    }
}
