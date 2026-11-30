package games.rally;

import games.racecore.*;

/**
 * Физика «Ралли» без экрана: покрытия (качение, сцепление, торможение), ручник, руль, прыжок,
 * задний ход, ограждение, повторяемость (одни нажатия - одно состояние), сжатие призрака.
 */
public class PhysicsTest {
    static final int ONE = Mth.ONE;

    /** Прямой участок «Карьера» (первые 140 м прямые) с покрытием s под колёсами. */
    static Car car(int s, int speed) {
        Track t = new Track(2);
        for (int i = 0; i < t.n; i++) {
            t.surf[i] = (byte) s;
        }
        t.offSurf = s;
        Car c = new Car(t);
        c.u = speed * ONE;
        return c;
    }

    /** То же, но ограждение отодвинуто на 2 км - «поле» для поворотов по кругу. */
    static Car field(int s, int speed) {
        Car c = car(s, speed);
        c.t.wall = 2000 * ONE;
        return c;
    }

    /** Скорость (дм/с) после n шагов накатом. */
    static int coast(int s, int speed, int n) {
        Car c = car(s, speed);
        for (int i = 0; i < n && c.u > 0; i++) {
            c.step(0);
        }
        return c.u * 10 >> 16;
    }

    /** Сколько метров машина проедет до остановки с клавишами in (не больше 60 с). */
    static int stopDist(int s, int speed, int in) {
        Car c = car(s, speed);
        int z0 = c.z;
        for (int i = 0; i < 3000 && c.u > 0; i++) {
            c.step(in);
        }
        return (c.z - z0) >> 16;
    }

    /** Наибольшее боковое ускорение (м/с^2 * 100) в повороте с полным рулём за 3 с, без газа. */
    static int grip(int s) {
        Car c = field(s, 14);
        int best = 0;
        for (int i = 0; i < 150; i++) {
            c.step(Car.K_RIGHT | (c.u < 12 * ONE ? Car.K_GAS : 0));
            best = Math.max(best, Mth.abs(c.ay) * 100 >> 16);
        }
        return best;
    }

    public static void main(String[] a) {
        // ---- покрытия ----
        int coastA = coast(Surf.ASPHALT, 12, 250), coastG = coast(Surf.GRASS, 12, 250),
            coastD = coast(Surf.DRIFT, 12, 250);
        T.check("накатом с 43 км/ч за 5 с трава гасит скорость втрое сильнее асфальта (с торможением мотором)",
            120 - coastG > 3 * (120 - coastA), "120 дм/с -> асфальт " + coastA + ", трава " + coastG + ", сугроб " + coastD);
        T.check("сугроб тормозит сильнее травы", coastD < coastG);
        int sA = stopDist(Surf.ASPHALT, 12, 0), sG = stopDist(Surf.GRASS, 12, 0);
        T.check("накатом по траве машина встаёт (за 15 с), по асфальту катится дальше", sG < sA && sG < 90,
            "трава " + sG + " м, асфальт " + sA + " м (до ограждения)");
        int[] order = {Surf.ASPHALT, Surf.GRAVEL, Surf.GRASS, Surf.MUD, Surf.SNOW, Surf.DRIFT, Surf.ICE};
        StringBuffer sb = new StringBuffer();
        int prev = Integer.MAX_VALUE;
        boolean dec = true;
        for (int k = 0; k < order.length; k++) {
            int g = grip(order[k]);
            sb.append(Surf.NAME[order[k]]).append(' ').append(g / 100).append('.').append(g / 10 % 10).append(' ');
            dec &= g < prev;
            prev = g;
            int lim = Mth.mul(Surf.MU[order[k]], Car.G) * 100 >> 16;
            T.check("боковое ускорение на «" + Surf.NAME[order[k]] + "» не больше mu*g", g <= lim * 11 / 10,
                g + " <= " + lim);
        }
        T.check("сцепление по убыванию: асфальт > гравий > трава > грязь > снег > сугроб > лёд", dec, sb.toString());
        int bA = stopDist(Surf.ASPHALT, 25, Car.K_BRAKE), bG = stopDist(Surf.GRAVEL, 25, Car.K_BRAKE),
            bS = stopDist(Surf.SNOW, 25, Car.K_BRAKE), bI = stopDist(Surf.ICE, 25, Car.K_BRAKE);
        T.check("тормозной путь с 90 км/ч: асфальт < гравий < снег < лёд", bA < bG && bG < bS && bS < bI,
            bA + " < " + bG + " < " + bS + " < " + bI + " м");
        T.check("тормозной путь на асфальте правдоподобный (30..60 м)", bA >= 30 && bA <= 60, bA + " м");

        // ---- разгон ----
        Car c = car(Surf.ASPHALT, 0);
        int t100 = -1;
        for (int i = 0; i < 1000; i++) {
            c.step(Car.K_GAS);
            if (t100 < 0 && c.kmh() >= 100) {
                t100 = i;
            }
        }
        T.check("разгон 0-100 км/ч на асфальте 4.5..9 с («Вихрь»)", t100 >= 225 && t100 <= 450, t100 * 2 + " сс");
        Car cs = car(Surf.SNOW, 0);
        for (int i = 0; i < t100; i++) {
            cs.step(Car.K_GAS);
        }
        T.check("на снегу за то же время медленнее (буксуют колёса)", cs.kmh() < 90 && cs.spinR, cs.kmh() + " км/ч");

        // ---- ручник ----
        Car h0 = car(Surf.GRAVEL, 16), h1 = car(Surf.GRAVEL, 16);
        for (int i = 0; i < 30; i++) {
            h0.step(Car.K_RIGHT);
            h1.step(Car.K_RIGHT | Car.K_HAND);
        }
        int yaw0 = h0.hd - h1.hd;
        T.check("ручник с рулём разворачивает сильнее (зад скользит)", Mth.abs(h1.r) > Mth.abs(h0.r) * 3 / 2
            && h1.hd - car(Surf.GRAVEL, 16).hd > h0.hd - car(Surf.GRAVEL, 16).hd,
            "рыскание " + (h0.r * 100 >> 16) + " -> " + (h1.r * 100 >> 16) + " (сотые рад/с)");
        T.check("ручник: задние колёса заблокированы, машина едет боком", h1.locked
            && Mth.abs(h1.v) > Mth.abs(h0.v), "боковая " + (h0.v * 10 >> 16) + " -> " + (h1.v * 10 >> 16) + " дм/с");
        T.check("без ручника занос гаснет: через 3 с руль прямо - рыскание почти 0", settle(h0), "" + yaw0);

        // ---- долгий руль на скорости: занос, но не разворот; отпустил - выпрямилась ----
        int[] ss = {Surf.ASPHALT, Surf.GRAVEL, Surf.SNOW, Surf.ICE};
        StringBuffer sb2 = new StringBuffer();
        boolean stable = true;
        for (int k = 0; k < ss.length; k++) {
            Car f = field(ss[k], 28);
            int maxB = 0;
            for (int i = 0; i < 600; i++) {
                f.step(i < 60 ? Car.K_RIGHT : 0);
                maxB = Math.max(maxB, Mth.abs(f.v) * 100 / Math.max(1, Mth.abs(f.u)));
            }
            stable &= maxB < 60 && Mth.abs(f.r) < 3277;
            sb2.append(Surf.NAME[ss[k]]).append(" ").append(maxB).append("% r=").append(f.r * 100 >> 16).append(" v=").append(f.v * 10 >> 16).append(" u=").append(f.u >> 16).append("; ");
        }
        T.check("100 км/ч, руль держать 1.2 с и отпустить: занос без разворота, за 10 с выпрямилась", stable,
            "наибольший снос " + sb2);

        // ---- газ в повороте на гравии: зад выносит ----
        Car p0 = car(Surf.GRAVEL, 12), p1 = car(Surf.GRAVEL, 12);
        for (int i = 0; i < 60; i++) {
            p0.step(Car.K_RIGHT);
            p1.step(Car.K_RIGHT | Car.K_GAS);
        }
        int sl0 = Mth.abs(p0.alphaR), sl1 = Mth.abs(p1.alphaR);
        T.check("газ в повороте на гравии: увод задней оси больше (заносит)", sl1 > sl0,
            (sl0 * 100 >> 16) + " -> " + (sl1 * 100 >> 16) + " сотых рад");

        // ---- руль нарастает ----
        Car s = car(Surf.ASPHALT, 10);
        s.step(Car.K_LEFT);
        int st1 = s.steer;
        for (int i = 0; i < 4; i++) {
            s.step(Car.K_LEFT);
        }
        int st5 = s.steer;
        for (int i = 0; i < 20; i++) {
            s.step(Car.K_LEFT);
        }
        int stFull = s.steer;
        for (int i = 0; i < 10; i++) {
            s.step(0);
        }
        T.check("руль нарастает, пока клавиша держится, и возвращается сам", st1 < 0 && st5 < st1 && stFull < st5
            && s.steer == 0, (st1 * 100 >> 16) + " " + (st5 * 100 >> 16) + " " + (stFull * 100 >> 16));
        Car fast = car(Surf.ASPHALT, 30);
        for (int i = 0; i < 30; i++) {
            fast.step(Car.K_LEFT);
        }
        T.check("на скорости упор руля меньше", Mth.abs(fast.steer) < Mth.abs(stFull) * 3 / 5,
            (fast.steer * 100 >> 16) + " против " + (stFull * 100 >> 16));

        // ---- задний ход ----
        Car r = car(Surf.ASPHALT, 0);
        for (int i = 0; i < 200; i++) {
            r.step(Car.K_BRAKE);
        }
        T.check("стоя тормоз - задний ход, не быстрее 7 м/с", r.u < -3 * ONE && r.u >= -Car.REV_MAX - ONE / 4,
            (r.u * 10 >> 16) + " дм/с");
        for (int i = 0; i < 100; i++) {
            r.step(Car.K_GAS);
        }
        T.check("газ после заднего хода - снова вперёд", r.u > 0);

        // ---- прыжок ----
        Track jt = new Track(0);
        int ramp = -1;
        for (int i = 1; i < jt.n - 1 && ramp < 0; i++) {
            if (jt.slope[i - 1] > 4000 && jt.slope[i] < -4000) {
                ramp = i;
            }
        }
        Car j = new Car(jt);
        j.place(ramp - 12);
        j.u = 26 * ONE;
        int maxH = 0, airSteps = 0, landing = 0;
        boolean landed = false;
        for (int i = 0; i < 300; i++) {
            j.step(Car.K_GAS);
            if (j.air) {
                airSteps++;
                maxH = Math.max(maxH, j.y - j.ground);
            } else if (airSteps > 0 && !landed) {
                landed = true;
                landing = j.landing;
            }
        }
        T.check("на гребне трамплина машина взлетает (больше 0.5 с, выше 1 м)", airSteps > 25 && maxH > ONE,
            airSteps * 20 + " мс, " + (maxH * 100 >> 16) + " см");
        T.check("прыжок кончается посадкой, машина снова на земле", landed && !j.air && j.y == j.ground,
            "удар " + (landing * 10 >> 16) + " дм/с");
        Car slowJ = new Car(jt);
        slowJ.place(ramp - 12);
        slowJ.u = 8 * ONE;
        boolean flew = false;
        for (int i = 0; i < 300; i++) {
            slowJ.step(0);
            flew |= slowJ.air && slowJ.airSteps > 5;
        }
        T.check("медленно через гребень - без полёта", !flew);

        // ---- уклон ----
        Car up = new Car(new Track(1));
        int climbStart = -1;
        for (int i = 0; i < up.t.n && climbStart < 0; i++) {
            if (up.t.slope[i] > 2000) {
                climbStart = i;
            }
        }
        up.place(climbStart + 1);
        up.u = 5 * ONE;
        Car flat = car(Surf.SNOW, 5);
        for (int i = 0; i < 100; i++) {
            up.step(0);
            flat.step(0);
        }
        T.check("в гору накатом медленнее, чем по ровному", up.u < flat.u,
            (up.u * 10 >> 16) + " < " + (flat.u * 10 >> 16) + " дм/с");

        // ---- ограждение ----
        Car w = car(Surf.ASPHALT, 20);
        for (int i = 0; i < 200; i++) {
            w.step(Car.K_RIGHT | Car.K_GAS);
            T.check0(Mth.abs(w.lat) <= w.t.wall + 1);
        }
        T.check("за ограждение (деревья, сугроб) не выехать", T.zeroFails, "");

        // ---- повторяемость ----
        Car d1 = new Car(new Track(0)), d2 = new Car(new Track(0));
        Pilot pa = new Pilot(), pb = new Pilot();
        boolean same = true;
        for (int i = 0; i < 2000; i++) {
            d1.step(pa.input(d1));
            d2.step(pb.input(d2));
            int[] x1 = d1.state(), x2 = d2.state();
            for (int k = 0; k < x1.length; k++) {
                same &= x1[k] == x2[k];
            }
        }
        T.check("одни и те же нажатия - одно и то же состояние (2000 шагов, все числа)", same);
        Car d3 = new Car(new Track(0));
        byte[] rec = new byte[2000];
        Pilot pc = new Pilot();
        for (int i = 0; i < 2000; i++) {
            rec[i] = (byte) pc.input(d3);
            d3.step(rec[i]);
        }
        byte[] back = Store.unpack(Store.pack(rec, 2000));
        Car d4 = new Car(new Track(0));
        for (int i = 0; i < back.length; i++) {
            d4.step(back[i]);
        }
        T.check("сжатая запись нажатий повторяет заезд", back.length == 2000 && d4.x == d3.x && d4.z == d3.z
            && d4.hd == d3.hd, Store.pack(rec, 2000).length + " байт на 40 с");
        T.check("отпечаток самопроверки повторяется", SelfCheck.fingerprint().equals(SelfCheck.fingerprint()),
            SelfCheck.fingerprint());
        T.done("PhysicsTest");
    }

    /** Отпустить всё на 3 с: занос гаснет (рыскание < 0.05 рад/с). */
    static boolean settle(Car c) {
        for (int i = 0; i < 150; i++) {
            c.step(0);
        }
        return Mth.abs(c.r) < 3277;
    }
}
