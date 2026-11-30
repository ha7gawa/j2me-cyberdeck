package games.neon;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;

import javax.imageio.ImageIO;

import games.racecore.Mth;

/**
 * Охота на артефакты ночного города (как ArtifactTest «Ралли»). Каждый кадр рисуется трижды:
 *  1) как на телефоне, поверх «ловушки» пурпурного цвета - что осталось пурпурным, не закрашено;
 *  2) тем же художником с номером предмета в каждом пикселе;
 *  3) эталоном с z-буфером (те же многоугольники, пиксель достаётся ближнему).
 * Разница 2 и 3 - ошибки порядка; ещё «шипы» у ближней плоскости и расхождение проверочного пути с
 * быстрым (окна, вывески, отражения рисуются не многоугольниками - они должны совпасть).
 * Кадры: заезды по кольцам трёх районов (соперники, касания), спринт с попутными, драг; варианты -
 * камера в стороны, машина развёрнута, у бордюра боком; гараж по кругу.
 */
public class ArtifactTest {
    static final int W = View.W, H = View.H;
    static String dir;
    static View v = new View();
    static int frames, orderBad, groupFrames;
    static final TreeMap kinds = new TreeMap();
    static final ArrayList sheet = new ArrayList();

    static String cls(int id) {
        switch (id >>> 16) {
            case 0: return "фон";
            case 1: return "земля";
            case 2: return "фонарь";
            case 3: return "машина";
            case 5: return "тень";
            case 7: return "фасад";
            case 8: return "вывеска";
            case 9: return "отбойник";
            default: return "?" + (id >>> 16);
        }
    }

    static void count(String k, int px) {
        int[] c = (int[]) kinds.get(k);
        if (c == null) {
            c = new int[2];
            kinds.put(k, c);
        }
        c[0]++;
        c[1] += px;
    }

    static int get(String k) {
        int[] c = (int[]) kinds.get(k);
        return c == null ? 0 : c[0];
    }

    interface Scene {
        void draw();
    }

    static void frame(Scene s, String name) {
        frames++;
        groupFrames++;
        int[] fb = v.fb;
        v.zb = null;
        v.ib = null;
        java.util.Arrays.fill(fb, 0xFF00FF);
        s.draw();
        int[] fast = (int[]) fb.clone();
        int unp = 0;
        for (int i = 0; i < fast.length; i++) {
            if (fast[i] == 0xFF00FF) {
                unp++;
            }
        }
        double[] zb = new double[W * H];
        int[] ibP = new int[W * H];
        v.zb = zb;
        v.ib = ibP;
        v.zTest = false;
        v.spikes = 0;
        s.draw();
        int spikes = v.spikes;
        int[] paint = (int[]) fb.clone();
        int[] ibR = new int[W * H];
        v.ib = ibR;
        v.zTest = true;
        s.draw();
        int[] ref = (int[]) fb.clone();
        v.zb = null;
        v.ib = null;
        v.zTest = false;
        // Боевой путь (fast) использует целочисленный int[] Z-буфер + zTag: сверяем с эталоном ref (double[] Z)
        int same = 0;
        for (int i = 0; i < fast.length; i++) {
            int clsR = ibR[i] >>> 16;
            if (fast[i] != ref[i] && clsR != 1 && clsR != 5 && clsR != 3) {
                same++;
            }
        }
        StringBuffer why = new StringBuffer();
        if (unp > 0) {
            count("не закрашено", unp);
            why.append("не закрашено ").append(unp).append("; ");
        }
        if (same > 220) {
            count("проверочный путь расходится с быстрым", same);
            why.append("intZ!=ref ").append(same).append("; ");
        }
        if (spikes > 0) {
            count("шип", spikes);
            why.append("шипы ").append(spikes).append("; ");
        }
        HashMap pairs = new HashMap();
        for (int i = 0; i < W * H; i++) {
            if (ibP[i] != ibR[i] && paint[i] != ref[i]) {
                String k = cls(ibP[i]) + " поверх " + cls(ibR[i]);
                if (ibP[i] >>> 16 == 8 && ibR[i] >>> 16 == 8 && ((ibP[i] ^ ibR[i]) & 0xF0FF) == 0) {
                    k = "одна плоскость";      // рамка и доска одной вывески - в одной плоскости
                }
                int[] c = (int[]) pairs.get(k);
                if (c == null) {
                    c = new int[1];
                    pairs.put(k, c);
                }
                c[0]++;
            }
        }
        boolean bad = false;
        for (Iterator it = pairs.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            int n = ((int[]) e.getValue())[0];
            String key = (String) e.getKey();
            if (key.equals("земля поверх земля") || key.equals("машина поверх машина") || key.equals("одна плоскость")) {
                // слои земли (дорога, пятна, разметка) и наклейки/фары на грани кузова лежат в одной
                // плоскости - их порядок задан нарочно, z-буфер их не различает
                count("сведения: " + key, n);
                continue;
            }
            if (n >= 24) {
                count("порядок: " + e.getKey(), n);
                why.append(e.getKey()).append(' ').append(n).append("; ");
                bad = true;
            }
        }
        if (bad) {
            orderBad++;
        }
        if (same > 0 && System.getProperty("dbg.path") != null) {
            for (int i = 0; i < fast.length && same > 0; i++) {
                if (fast[i] != paint[i]) {
                    System.out.println("PATH " + name + " at " + (i % W) + "," + (i / W) + " fast " + Integer.toHexString(fast[i])
                        + " paint " + Integer.toHexString(paint[i]) + " item " + Integer.toHexString(ibP[i]));
                    same = 0;
                }
            }
            if (dumped++ < 3) {
                try {
                    BufferedImage im = new BufferedImage(W * 3, H, BufferedImage.TYPE_INT_RGB);
                    im.setRGB(0, 0, W, H, fast, 0, W);
                    im.setRGB(W, 0, W, H, paint, 0, W);
                    for (int i = 0; i < W * H; i++) {
                        im.setRGB(2 * W + i % W, i / W, fast[i] != paint[i] ? 0xFF0000 : (int) ((ibP[i] * 2654435761L >>> 40) & 0x7F7F7F));
                    }
                    BufferedImage b3 = new BufferedImage(W * 9, H * 3, BufferedImage.TYPE_INT_RGB);
                    b3.createGraphics().drawImage(im, 0, 0, W * 9, H * 3, null);
                    ImageIO.write(b3, "png", new File(dir, "path_" + dumped + ".png"));
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            }
        }
        if (why.length() > 0 && System.getProperty("dbg.why") != null && name.indexOf("гараж") >= 0) {
            System.out.println("WHY " + name + ": " + why);
        }
        if (why.length() > 0 && sheet.size() < 16 && (System.getProperty("dbg.why") == null || name.indexOf("гараж") >= 0)) {
            BufferedImage a = new BufferedImage(W * 2 + 4, H, BufferedImage.TYPE_INT_RGB);
            a.setRGB(0, 0, W, H, paint, 0, W);
            a.setRGB(W + 4, 0, W, H, ref, 0, W);
            sheet.add(new Object[] {a, name + ": " + why});
        }
    }

    static int dumped;
    static final int DEG = 11930465;

    static void race(int ev, int every, boolean variants) {
        Career cr = new Career();
        cr.col[0][Tune.C_GLOW] = 2;
        cr.col[0][Tune.C_DECAL] = 2;
        cr.lv[0][Tune.P_NITRO] = 2;
        cr.own[0][Tune.P_NITRO] = 2;
        final Race r = cr.makeRace(ev);
        v.setCity(r.t);
        Ai p = new Ai(42000);
        p.band = false;
        for (int i = 0; i < 40; i++) {
            v.follow(r.cars[0]);
        }
        r.go();
        final Car c = r.cars[0];
        for (int i = 0; i < 9000 && !r.over; i++) {
            int in = r.mode == Race.DRAG ? AiTest.dragIn(c) : p.input(c, r);
            if (i % 400 == 200) {
                in |= Car.K_NITRO;
            }
            r.step(in);
            v.follow(c);
            v.tick = i;
            Scene s = new Scene() {
                public void draw() {
                    v.render(r);
                }
            };
            if (i % every == 0) {
                frame(s, Career.evName(ev) + " ш" + i);
            }
            if (variants && i % 300 == 150) {
                int[] k = {c.x, c.z, c.hd, v.camX, v.camZ, v.camH};
                int[] yaw = {-60, -25, 25, 60};
                for (int q = 0; q < 4; q++) {
                    v.camH = k[5] + yaw[q] * DEG;
                    frame(s, Career.evName(ev) + " ш" + i + " камера " + yaw[q]);
                    v.camH = k[5];
                }
                int[] rot = {-135, -90, -45, 45, 90, 135};
                for (int q = 0; q < rot.length; q++) {
                    c.hd = k[2] + rot[q] * DEG;
                    frame(s, Career.evName(ev) + " ш" + i + " машина " + rot[q]);
                    c.hd = k[2];
                }
                for (int sd = -1; sd <= 1; sd += 2) {
                    int off = sd * (r.t.wall - ONE) - c.lat;
                    c.x += Mth.mul(r.t.hc[c.idx], off);
                    c.z -= Mth.mul(r.t.hs[c.idx], off);
                    c.hd = k[2] + sd * 70 * DEG;
                    for (int q = 0; q < 40; q++) {
                        v.follow(c);
                    }
                    frame(s, Career.evName(ev) + " ш" + i + " у бордюра " + sd);
                    c.x = k[0];
                    c.z = k[1];
                    c.hd = k[2];
                    v.camX = k[3];
                    v.camZ = k[4];
                    v.camH = k[5];
                }
            }
        }
    }

    static final int ONE = Mth.ONE;

    public static void main(String[] a) throws Exception {
        dir = a.length > 0 ? a[0] : "png";
        long t0 = System.currentTimeMillis();
        int[] g = new int[3], gb = new int[3];
        int[] evs = {Career.E_CIRCUIT, Career.EV_PER + Career.E_CIRCUIT, 2 * Career.EV_PER + Career.E_CIRCUIT,
            Career.EV_PER + Career.E_SPRINT, Career.E_SPRINT, 2 * Career.EV_PER + Career.E_DRAG};
        for (int k = 0; k < evs.length; k++) {
            race(evs[k], 9, false);
        }
        g[0] = groupFrames;
        gb[0] = orderBad;
        groupFrames = 0;
        orderBad = 0;
        for (int k = 0; k < 3; k++) {
            race(evs[k], 100000, true);
        }
        g[1] = groupFrames;
        gb[1] = orderBad;
        groupFrames = 0;
        orderBad = 0;
        // гараж по кругу
        final City gc = new City(City.CENTER, City.SPRINT);
        v.setCity(gc);
        Career cr = new Career();
        for (int car = 0; car < Tune.NC; car++) {
            cr.col[car][Tune.C_DECAL] = 1 + car;
            cr.col[car][Tune.C_GLOW] = 1 + car;
            final Car c = new Car(gc, Tune.spec(car, cr.lv[car], cr.col[car]), 0);
            c.glow = Tune.GLOW[1 + car];
            c.put(gc.start + 36, 0);
            for (int ang = 0; ang < 360; ang += 15) {
                v.showroom(c, ang * DEG);
                frame(new Scene() {
                    public void draw() {
                        v.renderCars(new Car[] {c}, 1, null, false);
                    }
                }, "гараж " + Tune.NAME[car] + " " + ang);
            }
        }
        g[2] = groupFrames;
        gb[2] = orderBad;
        long dt = System.currentTimeMillis() - t0;
        System.out.println("     кадров " + frames + " за " + dt + " мс");
        for (Iterator it = kinds.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            int[] k = (int[]) e.getValue();
            System.out.println("     " + e.getKey() + ": кадров " + k[0] + ", пикселей " + k[1]);
        }
        if (!sheet.isEmpty()) {
            BufferedImage out = new BufferedImage((W * 2 + 8) * 2, ((H + 14) * ((sheet.size() + 1) / 2)), BufferedImage.TYPE_INT_RGB);
            Graphics2D gr = out.createGraphics();
            for (int i = 0; i < sheet.size(); i++) {
                Object[] o = (Object[]) sheet.get(i);
                int x = (i % 2) * (W * 2 + 8), y = (i / 2) * (H + 14);
                gr.drawImage((BufferedImage) o[0], x, y + 14, null);
                gr.setColor(java.awt.Color.YELLOW);
                gr.drawString((String) o[1], x + 2, y + 11);
            }
            new File(dir).mkdirs();
            ImageIO.write(out, "png", new File(dir, "art_neon.png"));
        }
        T.check("все пиксели закрашены", get("не закрашено") == 0);
        T.check("целочисленный Z-буфер + эпоха + zNear (Gfx.selfCheckZ)", games.racecore.Gfx.selfCheckZ());
        T.check("int[] Z-буфер совпадает с double[] эталоном (расхождений <= 2% кадров)",
            get("проверочный путь расходится с быстрым") * 50 <= frames,
            get("проверочный путь расходится с быстрым") + " из " + frames);
        T.check("нет шипов у ближней плоскости", get("шип") == 0);
        T.check("заезды: порядок как у z-буфера (ошибок не больше 2% кадров)", gb[0] * 50 <= g[0], gb[0] + " из " + g[0]);
        T.check("камера вбок, машина развёрнута, у бордюра: не больше 6%", gb[1] * 100 <= 6 * g[1], gb[1] + " из " + g[1]);
        T.check("гараж по кругу: не больше 2%", gb[2] * 50 <= g[2], gb[2] + " из " + g[2]);
        T.done("ArtifactTest");
    }
}
