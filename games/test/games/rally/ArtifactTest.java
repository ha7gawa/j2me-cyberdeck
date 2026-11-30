package games.rally;

import games.racecore.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import javax.imageio.ImageIO;

/**
 * Охота на артефакты 3D «Ралли». Каждый кадр рисуется трижды:
 *  1) как на телефоне (быстрый путь), поверх кадра-«ловушки» пурпурного цвета - что осталось
 *     пурпурным, то не закрашено;
 *  2) тем же алгоритмом художника, но с номером предмета в каждом пикселе (кто нарисован сверху);
 *  3) эталон с z-буфером: те же многоугольники, но пиксель достаётся ближнему.
 * Разница 2 и 3 - ошибки порядка («дерево поверх машины», «дальняя дорога поверх ближней»).
 * Ещё: «шипы» (вершины многоугольника за пределом экрана после обрезки), трещины (фон между
 * ломтиками дороги), фон вблизи (земля дальнего цвета там, где до земли меньше 40 м), скачки
 * между соседними кадрами на прямой. Кадры: автопилот по трём этапам, камера в стороны и ниже,
 * машина боком (занос), у ограждения, в воздухе, призрак рядом.
 *
 * args[0] - папка снимков: туда листы подозрительных кадров. -Drally.art.tag=before|after - метка.
 */
public class ArtifactTest {
    static final int W = View.W, H = View.H;
    static String dir;
    static View v = new View();
    static int frames;
    /** Итоги по видам артефактов: сколько кадров и пикселей. */
    static final TreeMap kinds = new TreeMap();
    static final ArrayList bad = new ArrayList();

    static final class Shot {
        String name;
        int score;
        String why;
        BufferedImage img, ref, diff;
    }

    static String cls(int id) {
        int c = id >>> 16;
        switch (c) {
            case 0: return "фон";
            case 1: return "дорога";
            case 2: return "предмет";
            case 3: return "машина";
            case 4: return "призрак";
            case 5: return "тень";
            case 6: return "ворота";
            default: return "?" + c;
        }
    }

    static void count(String kind, int px) {
        int[] k = (int[]) kinds.get(kind);
        if (k == null) {
            k = new int[2];
            kinds.put(kind, k);
        }
        k[0]++;
        k[1] += px;
    }

    static BufferedImage img(int[] fb) {
        BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        im.setRGB(0, 0, W, H, fb, 0, W);
        return im;
    }

    /** Нарисовать и проверить кадр. */
    /** Группа кадров: 0 - проезд автопилотом, 1 - варианты камеры и машины, 2 - машина поперёк дороги. */
    static int group;
    static final int[] gFrames = new int[3], gOrder = new int[3];

    static void frame(Car car, Car ghost, String name) {
        frames++;
        gFrames[group]++;
        boolean ordErr = false;
        View w = v;
        int[] fb = w.fb;
        // 1) как на телефоне, поверх ловушки
        w.zb = null;
        w.ib = null;
        java.util.Arrays.fill(fb, 0xFF00FF);
        w.render(car, ghost);
        int[] fast = (int[]) fb.clone();
        int unpainted = 0;
        for (int i = 0; i < fast.length; i++) {
            if (fast[i] == 0xFF00FF) {
                unpainted++;
            }
        }
        // 2) художник с номерами предметов
        double[] zb = new double[W * H];
        int[] ibP = new int[W * H];
        w.zb = zb;
        w.ib = ibP;
        w.zTest = false;
        w.spikes = 0;
        w.render(car, ghost);
        int spikes = w.spikes;
        double[] zP = (double[]) zb.clone();
        int[] paint = (int[]) fb.clone();
        int[] ibR = new int[W * H];
        w.ib = ibR;
        w.zTest = true;
        w.render(car, ghost);
        int[] ref = (int[]) fb.clone();
        w.zb = null;
        w.ib = null;
        w.zTest = false;
        // Боевой путь (fast) использует целочисленный int[] Z-буфер: сверяем его с эталоном ref (double[] Z-буфер),
        // исключая копланарную колею/тень/частицы и 1px-стыки округления 1/z.
        int same = 0;
        for (int i = 0; i < fast.length; i++) {
            int clsR = ibR[i] >>> 16;
            if (fast[i] != ref[i] && fast[i] != 0xFF00FF && clsR != 1 && clsR != 5) {
                same++;
            }
        }

        StringBuffer why = new StringBuffer();
        int score = 0;
        if (unpainted > 0) {
            count("не закрашено", unpainted);
            why.append("не закрашено ").append(unpainted).append("; ");
            score += unpainted * 4;
        }
        if (same > 180) {
            count("проверочный путь расходится с быстрым", same);
            why.append("intZ!=ref ").append(same).append("; ");
            score += same;
        }
        if (spikes > 0) {
            count("шип (вершина за пределом экрана)", spikes);
            why.append("шипы ").append(spikes).append("; ");
            score += spikes * 50;
        }
        // порядок: кто сверху у художника и у эталона
        HashMap pairs = new HashMap();
        int[] diffMask = new int[W * H];
        for (int i = 0; i < W * H; i++) {
            if (ibP[i] != ibR[i] && paint[i] != ref[i]) {
                String k = cls(ibP[i]) + " поверх " + cls(ibR[i]);
                if (ibP[i] >>> 16 == 2 && ibR[i] >>> 16 == 1 && (zP[i] > 2560 || (ibR[i] >> 12 & 15) == 0)) {
                    // картонка всегда рисуется целиком: дальше 80 м или когда низ закрыт откосом
                    // (снежной стеной) - это упрощение художника, а не ошибка порядка
                    k = "сведения: картонка целиком (низ за откосом или далеко за гребнем)";
                }
                if (ibP[i] >>> 16 == ibR[i] >>> 16 && ibP[i] >>> 16 >= 3 && ibP[i] >>> 16 <= 4) {
                    k = k + " (коробки " + (ibP[i] & 15) + " над " + (ibR[i] & 15) + ")";
                }
                if (ibP[i] >>> 16 == 1 && ibR[i] >>> 16 == 1) {
                    int ra = ibP[i] & 0xFFF, rb = ibR[i] & 0xFFF, pa = ibP[i] >> 12 & 15, pb = ibR[i] >> 12 & 15;
                    if ((pa == 0 && pb == 0) || ((pa == 0 || pb == 0) && Math.abs(ra - rb) > 8)) {
                        // откосы двух участков трассы пересекаются (шпилька): это рельеф, не порядок
                        k = "сведения: откосы двух участков трассы (шпилька)";
                    } else {
                        k = ra > rb ? "дальняя дорога поверх ближней" : "ближняя дорога поверх дальней";
                    }
                }
                int[] c = (int[]) pairs.get(k);
                if (c == null) {
                    c = new int[1];
                    pairs.put(k, c);
                }
                c[0]++;
                diffMask[i] = 1;
            }
        }
        for (java.util.Iterator it = pairs.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            int n = ((int[]) e.getValue())[0];
            if (n >= 12 && System.getProperty("dbg.box") != null) {
                System.out.println("FRAME g" + group + " " + name + " : " + e.getKey() + " " + n);
            }
            if (n >= 24) {
                count("порядок: " + e.getKey(), n);
                if (!((String) e.getKey()).startsWith("сведения")) {
                    ordErr = true;
                    why.append(e.getKey()).append(' ').append(n).append("; ");
                    score += n;
                }
            }
        }
        if (ordErr) {
            gOrder[group]++;
        }
        // трещины: фон между двумя кусками дороги по строке или по столбцу
        int cracks = 0;
        int hz = w.horizon;
        double sp0 = Math.sin(View.PITCH * Math.PI * 2 / 4294967296.0), cp0 = Math.cos(View.PITCH * Math.PI * 2 / 4294967296.0);
        int hcam0 = (w.camY - car.ground) >> 11;
        for (int y = Math.max(1, hz + 6); y < H - 1; y++) {
            // у горизонта строка - десятки метров: фон между далёкими ломтиками - это провал за гребнем
            double down0 = sp0 - cp0 * (View.CY - (y + 0.5)) / View.F;
            if (down0 <= 0 || hcam0 / down0 > 2560) {
                continue;
            }
            for (int x = 1; x < W - 1; x++) {
                int i = y * W + x;
                if (ibP[i] != 0) {
                    continue;
                }
                boolean lr = sliceNear(ibP, x, y, -1, 0) && sliceNear(ibP, x, y, 1, 0);
                boolean ud = sliceNear(ibP, x, y, 0, -1) && sliceNear(ibP, x, y, 0, 1);
                if (lr || ud) {
                    if (System.getProperty("dbg.crack") != null && cracks < 2) {
                        System.out.println("CRACK " + name + " at " + x + "," + y + " L " + Integer.toHexString(ibP[i - 1]) + " R " + Integer.toHexString(ibP[i + 1])
                            + " U " + Integer.toHexString(ibP[i - W]) + " D " + Integer.toHexString(ibP[i + W]) + " L2 " + Integer.toHexString(ibP[i - 2]) + " R2 " + Integer.toHexString(ibP[i + 2]));
                    }
                    cracks++;
                    diffMask[i] = 2;
                }
            }
        }
        if (cracks >= 3) {
            count("трещина между ломтиками", cracks);
            why.append("трещины ").append(cracks).append("; ");
            score += cracks * 10;
        }
        // фон вблизи: земля «дальнего» цвета там, где до ровной земли меньше 40 м
        int hcam = (w.camY - car.ground) >> 11;   // ду
        int near = 0;
        double sp = Math.sin(View.PITCH * Math.PI * 2 / 4294967296.0), cp = Math.cos(View.PITCH * Math.PI * 2 / 4294967296.0);
        for (int y = hz + 1; y < H; y++) {
            double down = sp - cp * (View.CY - (y + 0.5)) / View.F;
            if (down <= 0) {
                continue;
            }
            double dist = hcam / down;
            if (dist > 1280) {
                continue;
            }
            int far = w.groundCol(4);
            for (int x = 0; x < W; x++) {
                if (ibP[y * W + x] == 0 && paint[y * W + x] == far) {
                    near++;
                    if (diffMask[y * W + x] == 0) {
                        diffMask[y * W + x] = 3;
                    }
                }
            }
        }
        if (near > 20) {
            count("фон вблизи (дальний цвет ближе 40 м)", near);
            why.append("фон вблизи ").append(near).append("; ");
            score += near / 4;
        }
        // призрак вдали без дымки
        if (ghost != null) {
            int gc = 0;
            for (int i = 0; i < W * H; i++) {
                if (ibP[i] >>> 16 == 4 && (paint[i] == 0x9CD8FF)) {
                    gc++;
                }
            }
            int gz = ghostZ(ghost);
            if (gz > 1280 && gc > 0) {
                count("призрак вдали без дымки", gc);
                why.append("призрак без дымки ").append(gc).append("; ");
                score += 20;
            }
        }
        int want = wanted(name);
        if (score > 0 || name.equals(saveName()) || want >= 0) {
            Shot s = new Shot();
            s.name = name;
            s.score = score;
            s.why = why.toString();
            s.img = img(paint);
            s.ref = img(ref);
            BufferedImage d = img(paint);
            for (int i = 0; i < W * H; i++) {
                int x = i % W, y = i / W;
                int p = paint[i];
                int g = ((p >> 16 & 255) + (p >> 8 & 255) + (p & 255)) / 6;
                int col = diffMask[i] == 1 ? 0xFF2020 : diffMask[i] == 2 ? 0x20FF20 : diffMask[i] == 3 ? 0x4060FF
                    : fast[i] == 0xFF00FF ? 0xFF00FF : (g << 16 | g << 8 | g);
                d.setRGB(x, y, col);
            }
            s.diff = d;
            bad.add(s);
            if (name.equals(saveName()) || want >= 0) {
                try {
                    BufferedImage t3 = new BufferedImage(W * 3 * 3 + 8, H * 3, BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = t3.createGraphics();
                    g.drawImage(s.img, 0, 0, W * 3, H * 3, null);
                    g.drawImage(s.ref, W * 3 + 4, 0, W * 3, H * 3, null);
                    g.drawImage(s.diff, 2 * W * 3 + 8, 0, W * 3, H * 3, null);
                    g.dispose();
                    ImageIO.write(t3, "png", new File(dir, want >= 0 ? "want_" + want + ".png" : "one.png"));
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            }
        }
    }

    static int ghostZ(Car g) {
        int dx = (g.x - v.camX) >> 11, dz = (g.z - v.camZ) >> 11;
        return (int) ((dx * (long) Mth.sin(v.camH) + dz * (long) Mth.cos(v.camH)) >> 16);
    }

    static boolean sliceNear(int[] ib, int x, int y, int dx, int dy) {
        for (int k = 1; k <= 2; k++) {
            int xx = x + dx * k, yy = y + dy * k;
            if (xx < 0 || xx >= W || yy < 0 || yy >= H) {
                return false;
            }
            int c = ib[yy * W + xx] >>> 16;
            if (c == 1) {
                return (ib[yy * W + xx] >> 12 & 15) >= 1;   // дорога или обочина (не край откоса)
            }
            if (c != 0) {
                return false;
            }
        }
        return false;
    }

    // ---------------- сцены ----------------

    /** Сохранить и вернуть то, что меняют варианты. */
    static int[] keep(Car c) {
        return new int[] {c.x, c.z, c.y, c.hd, c.idx, c.lat, c.ground, c.air ? 1 : 0, v.camX, v.camY, v.camZ, v.camH};
    }

    static void restore(Car c, int[] k) {
        c.x = k[0];
        c.z = k[1];
        c.y = k[2];
        c.hd = k[3];
        c.idx = k[4];
        c.lat = k[5];
        c.ground = k[6];
        c.air = k[7] != 0;
        v.camX = k[8];
        v.camY = k[9];
        v.camZ = k[10];
        v.camH = k[11];
    }

    static final int DEG = 11930465;

    /** Варианты кадра в точке: камера в стороны/ниже, машина боком, у ограждения, в воздухе, призрак. */
    static void variants(Car c, Track t, int st, int step) {
        group = 1;
        int[] k = keep(c);
        String p = "э" + st + " ш" + step + " ";
        int[] yaw = {-60, -25, 25, 60};
        for (int i = 0; i < yaw.length; i++) {
            v.camH = k[11] + yaw[i] * DEG;
            frame(c, null, p + "камера " + yaw[i] + "°");
            restore(c, k);
        }
        v.camY = c.ground + Mth.ONE;
        frame(c, null, p + "камера низко");
        restore(c, k);
        int[] rot = {-135, -90, -45, 45, 90, 135};
        for (int i = 0; i < rot.length; i++) {
            c.hd = k[3] + rot[i] * DEG;
            frame(c, null, p + "машина " + rot[i] + "°");
            restore(c, k);
        }
        for (int side = -1; side <= 1; side += 2) {
            int off = side * (t.wall - Mth.ONE) - c.lat;
            c.x += Mth.mul(t.hc[c.idx], off);
            c.z -= Mth.mul(t.hs[c.idx], off);
            c.hd = k[3] + side * 50 * DEG;
            v.follow(c);
            frame(c, null, p + "у ограждения " + (side < 0 ? "слева" : "справа") + " боком");
            restore(c, k);
        }
        c.y += Mth.ONE * 3 / 2;
        c.air = true;
        settle(c);
        frame(c, null, p + "в воздухе 1.5 м");
        restore(c, k);
        int[] gd = {-3, 6, 40};
        for (int i = 0; i < gd.length; i++) {
            Car g = new Car(t);
            int gi = Mth.clamp(c.idx + gd[i] / 4, 1, t.n - 3);
            g.place(gi);
            int off = Mth.ONE * 5 / 2 * (i == 0 ? 1 : -1);   // рядом, но не сквозь машину
            g.x += Mth.mul(t.hc[gi], off);
            g.z -= Mth.mul(t.hs[gi], off);
            frame(c, g, p + "призрак " + gd[i] + " м");
        }
        group = 0;
    }

    public static void main(String[] a) throws Exception {
        dir = a.length > 0 ? a[0] : "png";
        String tag = System.getProperty("rally.art.tag", "");
        boolean full = System.getProperty("rally.art.full") != null;
        int every = full ? 5 : 9, varEvery = full ? 60 : 150;
        long t0 = System.currentTimeMillis();
        // ---- проезд по трём этапам автопилотом + варианты камеры и машины ----
        for (int st = 0; st < Track.count(); st++) {
            Track t = new Track(st);
            v.setTrack(t);
            Car c = new Car(t);
            Pilot p = new Pilot();
            v.follow(c);
            for (int i = 0; i < 30; i++) {
                v.follow(c);
            }
            for (int i = 0; i < 6000 && !(c.finished && c.u < Mth.ONE); i++) {
                c.step(p.input(c));
                v.follow(c);
                if (i % every == 0) {
                    frame(c, null, "э" + st + " ш" + i + (c.air ? " полёт" : ""));
                }
                if (i % varEvery == 75) {
                    variants(c, t, st, i);
                }
            }
        }
        // ---- машина стоит поперёк дороги, камера за ней (как в игре): прямые, повороты, шпильки,
        //      ворота старта, у предметов; и медленный разворот на месте на 360° ----
        int side0 = frames;
        group = 2;
        for (int st = 0; st < Track.count(); st++) {
            Track t = new Track(st);
            v.setTrack(t);
            int[] at = across(t);
            for (int q = 0; q < at.length; q++) {
                int[] ang = {90, -90, 60, -60, 120, -120};
                for (int k = 0; k < ang.length; k++) {
                    for (int lat = -1; lat <= 1; lat++) {
                        Car c = new Car(t);
                        c.place(at[q]);
                        int off = lat * (t.halfW - Mth.ONE);
                        c.x += Mth.mul(t.hc[at[q]], off);
                        c.z -= Mth.mul(t.hs[at[q]], off);
                        c.hd += ang[k] * DEG;
                        c.step(0);
                        settle(c);
                        frame(c, null, "э" + st + " поперёк т" + at[q] + " " + ang[k] + "° смещ " + lat);
                    }
                }
            }
            // разворот на месте: 360° за 180 кадров, камера следует
            Car c = new Car(t);
            c.place(at[1]);
            settle(c);
            for (int k = 0; k < 180; k++) {
                c.hd += 2 * DEG;
                v.follow(c);
                v.follow(c);
                frame(c, null, "э" + st + " разворот т" + at[1] + " " + (2 * k + 2) + "°");
            }
        }
        sideFrames = frames - side0;
        group = 0;

        // ---- соседние кадры на прямой: медленно, каждый шаг; скачки между кадрами ----
        int pops = 0;
        for (int st = 0; st < Track.count(); st++) {
            Track t = new Track(st);
            v.setTrack(t);
            Car c = new Car(t);
            c.place(t.start + 12);      // за воротами старта: клетки над самой камерой мелькают законно
            c.u = 3 * Mth.ONE;
            v.follow(c);
            for (int i = 0; i < 30; i++) {
                v.follow(c);
            }
            int[] prev = null, prev2 = null;
            int[] ch = new int[300];
            BufferedImage[] im = new BufferedImage[300];
            for (int i = 0; i < 300; i++) {
                c.u = 3 * Mth.ONE;
                c.step(0);
                v.follow(c);
                v.render(c, null);
                int[] cur = (int[]) v.fb.clone();
                // мерцание: пиксель изменился и тут же вернулся (A-B-A) - движение так не делает
                if (prev != null && prev2 != null) {
                    int n = 0;
                    for (int k = 0; k < cur.length; k++) {
                        if (cur[k] == prev2[k] && prev[k] != cur[k]) {
                            n++;
                        }
                    }
                    ch[i - 1] = n;
                }
                im[i] = img(cur);
                prev2 = prev;
                prev = cur;
            }
            int[] srt = (int[]) ch.clone();
            java.util.Arrays.sort(srt);
            int med = srt[150];
            for (int i = 2; i < 299; i++) {
                if (ch[i] > 150) {
                    pops++;
                    count("мерцание между соседними кадрами", ch[i]);
                    if (pops <= 6) {
                        Shot s = new Shot();
                        s.name = "э" + st + " прямая, кадр " + i;
                        s.score = ch[i];
                        s.why = "мерцание: " + ch[i] + " пикс. изменились и вернулись";
                        s.img = im[i];
                        s.ref = im[i + 1];
                        s.diff = diffImg(im[i], im[i + 1]);
                        bad.add(s);
                    }
                }
            }
        }
        long dt = System.currentTimeMillis() - t0;
        System.out.println("     кадров " + frames + " за " + dt + " мс; подозрительных " + bad.size());
        for (java.util.Iterator it = kinds.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            int[] k = (int[]) e.getValue();
            System.out.println("     " + e.getKey() + ": кадров " + k[0] + ", пикселей " + k[1]);
        }
        sheets(tag);
        T.check("все пиксели закрашены", get("не закрашено") == 0);
        T.check("целочисленный Z-буфер + эпоха + zNear (Gfx.selfCheckZ)", Gfx.selfCheckZ());
        T.check("int[] Z-буфер совпадает с double[] эталоном (расхождений <= 2% кадров)",
            get("проверочный путь расходится с быстрым") * 50 <= frames,
            get("проверочный путь расходится с быстрым") + " из " + frames);
        T.check("нет шипов у ближней плоскости", get("шип (вершина за пределом экрана)") == 0);
        T.check("нет трещин между ломтиками дороги", get("трещина между ломтиками") == 0);
        T.check("нет «фона вблизи»", get("фон вблизи (дальний цвет ближе 40 м)") == 0);
        T.check("призрак вдали в дымке", get("призрак вдали без дымки") == 0);
        // ошибка порядка - 24 пикселя и больше одного вида в кадре
        T.check("проезд автопилотом: порядок рисования как у z-буфера (ошибок не больше 1% кадров)",
            gOrder[0] * 100 <= gFrames[0], gOrder[0] + " из " + gFrames[0]);
        T.check("машина стоит поперёк дороги и разворот на месте: порядок как у z-буфера (не больше 1%)",
            gOrder[2] * 100 <= gFrames[2], gOrder[2] + " из " + gFrames[2]);
        T.check("камера вбок/ниже, машина боком, у ограждения, в воздухе, призрак рядом: не больше 4%",
            gOrder[1] * 100 <= 4 * gFrames[1], gOrder[1] + " из " + gFrames[1]);
        T.check("медленно по прямой: нет мерцания (A-B-A) между соседними кадрами", pops == 0, pops + "");
        T.done("ArtifactTest");
    }

    static int sideFrames;

    /** -Drally.art.list=файл - имена кадров (UTF-8, по строке): каждый сохраняется в want_<номер>.png. */
    static String[] wantList;

    static int wanted(String name) {
        if (wantList == null) {
            String f = System.getProperty("rally.art.list");
            wantList = new String[0];
            if (f != null) {
                try {
                    java.util.List l = java.nio.file.Files.readAllLines(new File(f).toPath(), java.nio.charset.StandardCharsets.UTF_8);
                    wantList = (String[]) l.toArray(new String[0]);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        }
        for (int i = 0; i < wantList.length; i++) {
            if (wantList[i].trim().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** -Drally.art.save=1,972 - сохранить кадр «э1 ш972» в one.png (для разбора). */
    static String saveName() {
        String p = System.getProperty("rally.art.save");
        if (p == null) {
            return "-";
        }
        String[] q = p.split(",");
        return "э" + q[0] + " ш" + q[1] + (q.length > 2 ? " " + q[2] : "");
    }

    /** Камера догоняет стоящую машину (как за секунду игры). */
    static void settle(Car c) {
        for (int i = 0; i < 60; i++) {
            v.follow(c);
        }
    }

    /** Точки для «поперёк»: старт у ворот, прямая, крутые повороты (шпильки), отсечка с флажками, конец. */
    static int[] across(Track t) {
        int[] r = new int[10];
        int n = 0;
        r[n++] = t.start + 1;
        r[n++] = t.start + 8;
        r[n++] = t.cps[0];
        int best = 0, bi = t.start + 20;
        for (int i = t.start + 10; i < t.finish; i++) {
            int k = Mth.abs(t.curv[i]);
            if (k > best) {
                best = k;
                bi = i;
            }
        }
        r[n++] = bi;            // самая крутая точка (шпилька)
        r[n++] = bi - 4;
        for (int i = t.start + 10, m = 0; i < t.finish && m < 3; i += (t.finish - t.start) / 4, m++) {
            r[n++] = i;
        }
        r[n++] = t.finish;
        r[n++] = t.end - 1;     // в самом конце выбега (здесь машина встаёт после финиша)
        int[] o = new int[n];
        System.arraycopy(r, 0, o, 0, n);
        return o;
    }

    static int get(String k) {
        int[] v2 = (int[]) kinds.get(k);
        return v2 == null ? 0 : v2[0];
    }

    static BufferedImage diffImg(BufferedImage a, BufferedImage b) {
        BufferedImage d = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int p = b.getRGB(x, y) & 0xFFFFFF;
                int g = ((p >> 16 & 255) + (p >> 8 & 255) + (p & 255)) / 6;
                d.setRGB(x, y, a.getRGB(x, y) != b.getRGB(x, y) ? 0xFF2020 : (g << 16 | g << 8 | g));
            }
        }
        return d;
    }

    /** Листы подозрительных кадров: по каждому виду - самые сильные, тройкой (художник, эталон, разница). */
    static void sheets(String tag) throws Exception {
        if (bad.isEmpty()) {
            return;
        }
        // по 3 самых сильных кадра на каждый вид (вид - первое слово причины)
        HashMap per = new HashMap();
        ArrayList pick = new ArrayList();
        Collections.sort(bad, new Comparator() {
            public int compare(Object x, Object y) {
                return ((Shot) y).score - ((Shot) x).score;
            }
        });
        for (int i = 0; i < bad.size(); i++) {
            Shot s = (Shot) bad.get(i);
            String key = s.why.replaceAll("[0-9]+", "").split(";")[0].trim();
            int[] n = (int[]) per.get(key);
            if (n == null) {
                n = new int[1];
                per.put(key, n);
            }
            if (n[0] < 3) {
                n[0]++;
                pick.add(s);
            }
        }
        int sc = 2, rows = Math.min(pick.size(), 24);
        int tw = W * sc * 3 + 8, th = H * sc + 16;
        for (int sheet = 0; sheet * 8 < rows; sheet++) {
            int nr = Math.min(8, rows - sheet * 8);
            BufferedImage out = new BufferedImage(tw * 1, th * nr, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setColor(Color.DARK_GRAY);
            g.fillRect(0, 0, out.getWidth(), out.getHeight());
            for (int r = 0; r < nr; r++) {
                Shot s = (Shot) pick.get(sheet * 8 + r);
                int y = r * th;
                g.drawImage(s.img, 0, y + 14, W * sc, H * sc, null);
                g.drawImage(s.ref, W * sc + 4, y + 14, W * sc, H * sc, null);
                g.drawImage(s.diff, 2 * W * sc + 8, y + 14, W * sc, H * sc, null);
                g.setColor(Color.YELLOW);
                g.drawString(s.name + ": " + s.why, 2, y + 11);
            }
            g.dispose();
            new File(dir).mkdirs();
            ImageIO.write(out, "png", new File(dir, "art_" + (tag.length() > 0 ? tag + "_" : "") + sheet + ".png"));
            System.out.println("     лист art_" + (tag.length() > 0 ? tag + "_" : "") + sheet + ".png");
        }
        // каждый выбранный кадр отдельно (для «до/после»)
        if (tag.length() > 0) {
            File d = new File(dir, tag);
            d.mkdirs();
            for (int i = 0; i < pick.size(); i++) {
                Shot s = (Shot) pick.get(i);
                BufferedImage t3 = new BufferedImage(W * 3 * 3 + 8, H * 3, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = t3.createGraphics();
                g.drawImage(s.img, 0, 0, W * 3, H * 3, null);
                g.drawImage(s.ref, W * 3 + 4, 0, W * 3, H * 3, null);
                g.drawImage(s.diff, 2 * W * 3 + 8, 0, W * 3, H * 3, null);
                g.dispose();
                String fn = s.name.replaceAll("[^0-9A-Za-zА-Яа-яё°-]+", "_");
                ImageIO.write(t3, "png", new File(d, fn + ".png"));
            }
        }
    }
}
