package games.luchina;

import java.util.Random;

/**
 * Охота на артефакты 3D по многим положениям камеры (случайные места и повороты, маршрут по миру,
 * поединки с захватом, бои с хозяевами, камера прижата к стене). Каждый кадр рисуется:
 *   A - как на телефоне (отсечение лучами, целый z-буфер);
 *   C - без отсечения (все клетки в круге): дыры от лучей - фон или дальняя поверхность там, где
 *       есть ближняя;
 *   E - с точной глубиной в double: ошибки целой глубины (не тот многоугольник в пикселе);
 *   P - художником (для замера: так было бы без z-буфера).
 * Ещё: трещины (фон между близкими поверхностями), шипы (вершина у ближней плоскости ушла за предел).
 * Ошибка кадра - от 24 пикселей одного вида (как в «Ралли»).
 */
public class ArtifactTest {
    static final int W = Rend.W, H = Rend.H, N = W * H;
    static String dir;
    static int frames, holeFrames, zFrames, crackFrames, painterFrames, spikes, holePx, zPx, crackPx, gapPx, painterPx;
    static int saved;
    static Rend ra, rc, re;
    static final double[] ex = new double[N];
    static final int[] fa = new int[N], da = new int[N], fc = new int[N], dc = new int[N], fe = new int[N],
        own = new int[N];

    public static void main(String[] a) {
        dir = a.length > 0 ? a[0] : "png";
        Random r = new Random(5);
        // случайные места и повороты
        Sim base = new Sim();
        SelfCheck.calm(base, -1);
        base.w.gateOpen[0] = base.w.gateOpen[1] = true;
        base.w.applyDynamic();
        int placed = 0;
        while (placed < 900) {
            int x = r.nextInt(World.MW * 256), z = r.nextInt(World.MH * 256);
            int f = base.w.floorAt(x, z);
            if (f > 3 * 256 || f < -7 * 256) {
                continue;
            }
            base.pl.x = x;
            base.pl.z = z;
            base.pl.y = f;
            if (!WorldTest.legal(base)) {
                continue;
            }
            base.camYaw = r.nextInt(65536);
            base.pl.hd = (base.camYaw + r.nextInt(16384) - 8192) & 0xFFFF;
            base.snapCamera();
            analyze(base, "rnd" + placed);
            placed++;
        }
        // прижатые к стенам (камера над головой)
        int[][] walls = {{4 * 256 + 74, 20 * 256, 16384}, {12 * 256 + 128, 11 * 256 + 74, 0}, {40 * 256, 21 * 256 + 74, 0},
            {44 * 256 - 74, 12 * 256, 49152}, {31 * 256 + 74, 9 * 256 + 128, 16384}};
        for (int i = 0; i < walls.length; i++) {
            for (int k = 0; k < 8; k++) {
                base.pl.x = walls[i][0];
                base.pl.z = walls[i][1];
                base.pl.y = base.w.floorAt(base.pl.x, base.pl.z);
                base.camYaw = (walls[i][2] + 32768 + (k - 4) * 2000) & 0xFFFF;
                base.snapCamera();
                analyze(base, "wall" + i + "_" + k);
            }
        }
        // маршрут по миру: каждый 12-й шаг, камера сама за спиной
        Sim w = new Sim();
        SelfCheck.calm(w, -1);
        int k = 0;
        int steps = SelfCheck.ROUTE.length / 3;
        for (int i = 0; i < 2500 && k < steps; i++) {
            int op = SelfCheck.ROUTE[k * 3];
            if (op != SelfCheck.GO) {
                if (op == SelfCheck.USE) {
                    w.step(Sim.K_ATK, Sim.K_ATK);
                }
                k++;
                continue;
            }
            int keys = Pilot.walk(w, SelfCheck.ROUTE[k * 3 + 1] * 128, SelfCheck.ROUTE[k * 3 + 2] * 128);
            if (keys == 0) {
                k++;
                continue;
            }
            w.step(keys, 0);
            w.events = 0;
            if (i % 12 == 0) {
                analyze(w, "route" + i);
            }
        }
        // бои: поединки с захватом и хозяева арен
        int[] types = {Defs.ASH, Defs.SHIELD, Defs.SPEAR, Defs.SLING, Defs.BRUTE, Defs.CRAWL, Defs.DOG};
        for (int t = 0; t < types.length; t++) {
            Sim s = SelfCheck.duel(types[t]);
            Pilot p = new Pilot();
            for (int i = 0; i < 300; i++) {
                int in = p.input(s);
                s.step(in & 0xFFFF, in >>> 16);
                s.events = 0;
                if (i % 12 == 7) {
                    analyze(s, "duel" + t + "_" + i);
                }
            }
        }
        for (int b = 0; b < 2; b++) {
            Sim s = SelfCheck.boss(b);
            SelfCheck.strong(s);
            Pilot p = new Pilot();
            for (int i = 0; i < 2000 && s.bossActor() != null && s.bossActor().alive(); i++) {
                int in = p.input(s);
                s.step(in & 0xFFFF, in >>> 16);
                s.events = 0;
                if (i % 20 == 3) {
                    analyze(s, "boss" + b + "_" + i);
                }
            }
        }
        System.out.println("кадров " + frames + ": дыры от лучей " + holeFrames + " (" + holePx + " пикс.), целая глубина "
            + zFrames + " (" + zPx + "), трещины мира " + crackFrames + " (" + crackPx
            + "), просветы решёток/рук " + gapPx + ", шипы " + spikes
            + "; художник ошибся бы в " + painterFrames + " кадрах (" + painterPx + " пикс.)");
        T.check("кадров для охоты > 1200", frames > 1200, "" + frames);
        T.check("отсечение лучами: ни одной дыры (фон или дальнее вместо ближнего)", holeFrames == 0,
            holeFrames + " кадров, " + holePx + " пикс.");
        T.check("целый z-буфер против точного: не больше 1% кадров с ошибкой", zFrames * 100 <= frames,
            zFrames + " кадров, " + zPx + " пикс.");
        T.check("трещин между поверхностями мира нет", crackFrames == 0, crackPx + " пикс.");
        T.check("шипов у ближней плоскости нет", spikes == 0, "" + spikes);
        T.check("замер: художник давал бы ошибки порядка (z-буфер их убирает)", painterFrames > 0,
            painterFrames + " из " + frames + " кадров");
        T.done("ArtifactTest");
    }

    static void analyze(Sim s, String name) {
        if (ra == null) {
            ra = new Rend(s.w);
            rc = new Rend(s.w);
            re = new Rend(s.w);
            ra.noFx = rc.noFx = re.noFx = true;
            rc.cull = false;
            re.exact = ex;
            re.owner = own;
        }
        frames++;
        // A: как на телефоне
        ra.render(s);
        for (int i = 0; i < N; i++) {
            fa[i] = ra.fb[i];
            da[i] = ra.depth(i);
        }
        // C: без отсечения
        rc.render(s);
        int holes = 0;
        for (int i = 0; i < N; i++) {
            int d = rc.depth(i);
            // ближе нарисованного с лучами (допуск ~2%) и видно глазом (цвет другой)
            // (полностью в дымке - цвет дымки - не считается: за дальностью темнота и так)
            if (d >= 0 && (da[i] < 0 || d > da[i] + (da[i] >> 6) + 64) && cdiff(rc.fb[i], fa[i]) > 24
                    && cdiff(rc.fb[i], rc.fogCol) > 24) {
                holes++;
                mark[i] = 0xFF00FF;
            } else {
                mark[i] = (fa[i] >> 1) & 0x7F7F7F;
            }
        }
        // E: точная глубина
        for (int i = 0; i < N; i++) {
            ex[i] = 0;
            own[i] = -1;
        }
        re.spikes = 0;
        re.render(s);
        int zd = 0;
        for (int i = 0; i < N; i++) {
            if (da[i] >= 0 && cdiff(re.fb[i], fa[i]) > 24) {
                zd++;
                zmark[i] = 0x00FFFF;
            } else {
                zmark[i] = (fa[i] >> 1) & 0x7F7F7F;
            }
        }
        spikes += re.spikes;
        // трещины мира: фон, окружённый со всех четырёх сторон поверхностями мира (<3000) похожей глубины;
        // просветы между прутьями решётки или руками существа (>=3000) считаются отдельно
        int near = Rend.KD / (8 * 256) << 12;
        int cracks = 0;
        for (int y = 1; y < H - 1; y++) {
            for (int x = 1; x < W - 1; x++) {
                int p = y * W + x;
                if (da[p] >= 0) {
                    continue;
                }
                int l = da[p - 1], rr = da[p + 1], u = da[p - W], dn = da[p + W];
                if (l > near && rr > near && u > near && dn > near && close(l, rr) && close(u, dn) && close(l, u)) {
                    int ol = own[p - 1], orr = own[p + 1], ou = own[p - W], odn = own[p + W];
                    if (ol >= 0 && ol < 3000 && orr >= 0 && orr < 3000 && ou >= 0 && ou < 3000 && odn >= 0 && odn < 3000) {
                        cracks++;
                        cmark[p] = 1;
                    } else {
                        gapPx++;
                    }
                }
            }
        }
        // P: художник против точного
        ra.painter = true;
        ra.render(s);
        ra.painter = false;
        int pd = 0;
        for (int i = 0; i < N; i++) {
            if (re.fb[i] != ra.fb[i]) {
                pd++;
            }
        }
        if (holes >= 24) {
            holeFrames++;
            save(name + "_hole", mark);
        }
        holePx += holes;
        if (zd >= 24) {
            zFrames++;
            save(name + "_z", zmark);
        }
        zPx += zd;
        if (cracks > 0) {
            crackFrames++;
            for (int i = 0; i < N; i++) {
                mark[i] = cmark[i] != 0 ? 0xFF00FF : (fa[i] >> 1) & 0x7F7F7F;
                cmark[i] = 0;
            }
            save(name + "_crack", mark);
        }
        crackPx += cracks;
        if (pd >= 24) {
            painterFrames++;
        }
        painterPx += pd;
    }

    static final int[] mark = new int[N], zmark = new int[N], cmark = new int[N];

    /** Разница цветов (сумма по каналам). */
    static int cdiff(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255))
            + Math.abs((a & 255) - (b & 255));
    }

    static boolean close(int a, int b) {
        return Math.abs(a - b) * 5 < Math.max(a, b);
    }

    static void save(String name, int[] fb) {
        if (saved < 12) {
            saved++;
            T.save(T.image(fb), dir, "art_" + name);
        }
    }
}
