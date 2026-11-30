package games.voxel;

/**
 * Рисовальщик: каждый пиксель кадра закрашен ровно (нет «дыр» в списке открытых строк),
 * одинаковость кадров, небо/земля/туман на ровном мире, стена, потолок, тень пещеры,
 * ночь, вода, рамка прицела, края мира и неудобные камеры.
 */
public class RenderTest {
    static final int HOLE = 0x123456;

    /** Залить кадр меткой, нарисовать, вернуть число незакрашенных пикселей. */
    static int holes(Render r, Play p) {
        for (int i = 0; i < r.lo.length; i++) {
            r.lo[i] = HOLE;
        }
        r.render3d(p);
        int n = 0;
        for (int i = 0; i < r.lo.length; i++) {
            if (r.lo[i] == HOLE) {
                n++;
            }
        }
        return n;
    }

    static int lum(int c) {
        return ((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255);
    }

    static int avgLum(Render r) {
        long s = 0;
        for (int i = 0; i < r.lo.length; i++) {
            s += lum(r.lo[i]);
        }
        return (int) (s / r.lo.length);
    }

    /** Пиксель низкого разрешения (столбец, строка). */
    static int at(Render r, int c, int row) {
        return r.lo[c * Render.LH + row];
    }

    public static void main(String[] a) {
        Render r = new Render();

        // 1) обход: 2000 случайных камер на острове - ни одной дыры
        World w = Gen.make(SelfCheck.SEED);
        Play p = new Play(w);
        java.util.Random rnd = new java.util.Random(7);
        int bad = 0, frames = 0;
        for (int i = 0; i < 2000; i++) {
            p.x = 256 + rnd.nextInt((World.W - 2) * 256);
            p.z = 256 + rnd.nextInt((World.D - 2) * 256);
            p.y = rnd.nextInt((World.H + 2) * 256) - 256;
            p.yaw = rnd.nextInt(Mth.ANG);
            p.look = rnd.nextInt(2 * Play.LOOK_MAX + 1) - Play.LOOK_MAX;
            p.time = rnd.nextInt(Play.DAY);
            p.senses();
            p.aim();
            if (holes(r, p) > 0) {
                bad++;
            }
            frames++;
        }
        Check.t("2000 случайных камер (и внутри блоков, и над миром): все пиксели закрашены", bad == 0);
        // оси и ровные углы: лучи параллельно сетке
        int axisBad = 0;
        Play q = new Play(w);
        for (int yaw = 0; yaw < Mth.ANG; yaw += 32) {
            for (int lk = -Play.LOOK_MAX; lk <= Play.LOOK_MAX; lk += 22) {
                q.yaw = yaw;
                q.look = lk;
                q.aim();
                axisBad += holes(r, q);
            }
        }
        Check.t("повороты кратно 1/32 оборота (лучи вдоль осей): без дыр", axisBad == 0);

        // 2) одинаковость
        Play c0 = SelfCheck.camera(w, 0);
        r.render3d(c0);
        String k1 = r.crc();
        r.render3d(SelfCheck.camera(Gen.make(SelfCheck.SEED), 2));
        r.render3d(c0);
        Check.t("тот же вид - тот же кадр (после другого кадра)", r.crc().equals(k1));
        Check.t("отпечатки кадров как в самопроверке", SelfCheck.render().equals(SelfCheckTest.RENDER));

        // 3) ровный мир, взгляд прямо: вверху небо, внизу трава, у горизонта туман
        World flat = Check.flat(8);
        Play f = new Play(flat);
        Check.put(f, 24, 8, 24);
        f.yaw = 0;
        f.look = 0;
        f.time = Play.DAY / 8;
        r.render3d(f);
        int sky = at(r, 32, 0), ground = at(r, 32, Render.LH - 1);
        Check.t("вверху - небо (синее)", (sky & 255) > ((sky >> 16) & 255) + 40);
        Check.t("внизу - трава (зелёная)", ((ground >> 8) & 255) > ((ground >> 16) & 255) && ((ground >> 8) & 255) > (ground & 255));
        boolean grassTex = false;
        int[] t = r.tex.lv[0];
        int o = (Blk.GRASS * Tex.FACES + Tex.FTOP) * 64;
        for (int i = 0; i < 64; i++) {
            grassTex |= t[o + i] == ground;
        }
        Check.t("ближняя трава - тексель текстуры верха дёрна (без тумана и тени)", grassTex);
        Check.t("строка под горизонтом - туман", at(r, 32, Render.LH / 2) == r.tex.fog
                || Math.abs(lum(at(r, 32, Render.LH / 2)) - lum(r.tex.fog)) < 40);
        f.look = Play.LOOK_MAX;
        r.render3d(f);
        Check.t("взгляд вниз - горизонт уходит вверх: больше земли", at(r, 32, 10) != sky);

        // 4) стена камня в 2 блоках: весь центр - камень (боковая грань FZ)
        for (int x = 0; x < World.W; x++) {
            for (int y = 8; y < World.H; y++) {
                flat.set(x, y, 26, Blk.STONE);
            }
        }
        f.look = 0;
        f.aim();
        r.render3d(f);
        java.util.HashSet stoneCols = new java.util.HashSet();
        for (int lv = 0; lv < Tex.NL; lv++) {
            for (int i = 0; i < 64; i++) {
                stoneCols.add(new Integer(r.tex.lv[lv][(Blk.STONE * Tex.FACES + Tex.FZ) * 64 + i]));
            }
        }
        boolean stone = true;
        for (int c = 20; c < 44; c++) {
            for (int row = 10; row < 30; row++) {
                int v = at(r, c, row);
                stone &= stoneCols.contains(new Integer(v)) || v == Render.HL || v == Render.HL_DARK;
            }
        }
        Check.t("стена впереди - текстура камня", stone);
        int hl = 0;
        for (int i = 0; i < r.lo.length; i++) {
            if (r.lo[i] == Render.HL || r.lo[i] == Render.HL_DARK) {
                hl++;
            }
        }
        Check.t("блок под прицелом обведён рамкой (" + hl + " пикс.)", f.hit && hl > 20 && hl < 400);
        f.hit = false;
        r.render3d(f);
        int hl2 = 0;
        for (int i = 0; i < r.lo.length; i++) {
            if (r.lo[i] == Render.HL || r.lo[i] == Render.HL_DARK) {
                hl2++;
            }
        }
        Check.t("без цели рамки нет", hl2 == 0);

        // 5) потолок над головой - видно низ блоков
        World cave = Check.flat(8);
        for (int x = 0; x < World.W; x++) {
            for (int z = 0; z < World.D; z++) {
                cave.set(x, 11, z, Blk.STONE);
            }
        }
        Play cp = new Play(cave);
        Check.put(cp, 24, 8, 24);
        cp.look = -Play.LOOK_MAX;
        cp.aim();
        Check.t("потолок под прицелом снизу", holes(r, cp) == 0 && cp.hit && cp.hy == 11);
        int top = at(r, 32, 2);
        boolean bottomFace = false;
        for (int lv = 0; lv < Tex.NL; lv++) {
            for (int i = 0; i < 64; i++) {
                bottomFace |= r.tex.lv[lv][(Blk.STONE * Tex.FACES + Tex.FBOT) * 64 + i] == top;
            }
        }
        Check.t("вверху кадра - нижняя грань камня", bottomFace);

        // 6) тень: под сплошной крышей пол темнее, чем на открытом месте
        Play open = new Play(Check.flat(8));
        Check.put(open, 24, 8, 24);
        open.look = 30;
        r.render3d(open);
        int lOpen = avgLum(r);
        cp.look = 30;
        r.render3d(cp);
        int lRoof = avgLum(r);
        Check.t("под крышей темнее (" + lRoof + " < " + lOpen + ")", lRoof < lOpen * 3 / 4);
        cave.set(24, 9, 26, Blk.GLOW);
        cp.yaw = 0;
        cp.look = 10;
        r.render3d(cp);
        boolean glow = false;
        for (int i = 0; i < r.lo.length; i++) {
            glow |= lum(r.lo[i]) > 600;
        }
        Check.t("светокамень яркий и в тени", glow);

        // 7) ночь темнее дня
        Play day = SelfCheck.camera(w, 0);
        day.time = Play.DAY / 8;
        r.render3d(day);
        int ld = avgLum(r);
        day.time = Play.DAY * 45 / 64;
        r.render3d(day);
        int ln = avgLum(r);
        Check.t("ночь темнее дня (" + ln + " < " + ld + ")", ln < ld * 2 / 3);
        Check.t("свет дня: день 256, ночь 90", day.daylight() == 90 && new Play(w).daylight() == 256);

        // 8) под водой - синее и туман ближе
        Play u = SelfCheck.camera(w, 3);
        Check.t("камера под водой", u.eyeWater);
        r.render3d(u);
        long bl = 0, rd = 0;
        for (int i = 0; i < r.lo.length; i++) {
            bl += r.lo[i] & 255;
            rd += (r.lo[i] >> 16) & 255;
        }
        Check.t("под водой синего больше, чем красного", bl > rd * 3 / 2);

        // 9) с края острова в море и с высоты: дыр нет, видно море
        Play edge = new Play(w);
        edge.x = 128;
        edge.z = 24 << 8;
        edge.y = World.SEA << 8;
        edge.yaw = 768;
        edge.look = 6;
        edge.senses();
        Check.t("с края карты наружу - без дыр", holes(r, edge) == 0);
        int sea = at(r, 32, Render.LH - 1);
        Check.t("за краем - вода", (sea & 255) > ((sea >> 16) & 255) + 40);
        Check.t("пройдено клеток за кадр в разумных пределах", r.cells < 64 * 40);
        Check.done("RenderTest");
    }
}
