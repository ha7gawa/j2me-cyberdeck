package games.rally;

import games.racecore.*;

/**
 * Привод: передний («Стриж»), задний («Барс»), полный («Вихрь»). Числами доказываются характеры:
 *  - выход из поворота под газом: перед сносит наружу (недостаточная), зад выносит (избыточная);
 *  - разгон 0-100 на асфальте и гравии, трогание на снегу;
 *  - полный привод быстрее всех на рыхлом и скользком (разгон и автопилот по «Перевалу»);
 *  - задний привод держит силовой занос газом и рулём, передний - нет;
 *  - сброс газа в повороте у переднего привода подворачивает нос.
 * Всё - на «поле» (ограждение отодвинуто), покрытие подменено целиком.
 */
public class DriveTest {
    static final int ONE = Mth.ONE;
    static final String[] NM = {"Стриж", "Барс", "Вихрь"};

    static Car field(int type, int s, int speed) {
        Track t = new Track(2);
        for (int i = 0; i < t.n; i++) {
            t.surf[i] = (byte) s;
        }
        t.offSurf = s;
        t.wall = 2000 * ONE;
        Car c = new Car(t, type);
        c.u = speed * ONE;
        return c;
    }

    /** Угол сноса кузова (рад 16.16): скорость слева от носа - машина повернута внутрь поворота. */
    static int beta(Car c) {
        return Mth.div(-c.v, Math.max(Mth.abs(c.u), ONE));
    }

    static String f2(int v16) {
        int v = v16 * 100 >> 16;
        return (v < 0 ? "-" : "") + Math.abs(v) / 100 + "." + (Math.abs(v) % 100 < 10 ? "0" : "") + Math.abs(v) % 100;
    }

    /** Шагов до скорости kmh с места (газ), не больше max; -1 - не доехал. */
    static int accel(int type, int s, int kmh, int max) {
        Car c = field(type, s, 0);
        for (int i = 0; i < max; i++) {
            c.step(Car.K_GAS);
            if (c.kmh() >= kmh) {
                return i + 1;
            }
        }
        return -1;
    }

    /** Руль держится на угле st (рад 16.16): перед шагом без клавиш руля он только чуть сойдёт к нулю. */
    static void hold(Car c, int st, int keys) {
        c.steer = st;
        c.step(keys);
    }

    /**
     * Выход из поворота под газом (гравий): 2 с поворот с постоянным рулём 0.09 рад на 43 км/ч
     * (скорость держим - ~0.75 предела сцепления), потом 1 с полный газ с тем же рулём.
     * Ответ: рыскание до/после, снос кузова до/после, увод передней и задней оси до/после.
     */
    static int[] exit(int type, int s) {
        Car c = field(type, s, 12);
        int st = ONE * 9 / 100;
        for (int i = 0; i < 100; i++) {
            c.u = 12 * ONE;
            hold(c, st, 0);
        }
        int r0 = c.r, b0 = beta(c), af0 = Mth.abs(c.alphaF), ar0 = Mth.abs(c.alphaR);
        int bMax = 0;
        for (int i = 0; i < 50; i++) {
            hold(c, st, Car.K_GAS);
            bMax = Math.max(bMax, beta(c));
        }
        return new int[] {r0, c.r, b0, beta(c), af0, Mth.abs(c.alphaF), ar0, Mth.abs(c.alphaR), 0, bMax};
    }

    /**
     * Силовой занос на гравии - водитель-автомат: разгон до 43 км/ч, ручник с рулём 0.3 с, дальше
     * только газ и руль. Руль: (цель - снос) - 0.6 сноса + 0.25 (0.6 рад/с - рыскание), цель сноса
     * 0.35 рад; газ - пока снос меньше цели + 0.08 и скорость меньше 54 км/ч. Ответ: доля шагов
     * последних 4 с в заносе (снос 0.15..0.9 рад и рыскание > 0.25 рад/с), наибольший снос, шагов
     * «разворота», мин. скорость.
     */
    static int[] drift(int type) {
        Car c = field(type, Surf.GRAVEL, 0);
        for (int i = 0; i < 600 && c.u < 12 * ONE; i++) {
            c.step(Car.K_GAS);
        }
        for (int i = 0; i < 15; i++) {
            c.step(Car.K_RIGHT | Car.K_HAND | Car.K_GAS);
        }
        int in = 0, bMax = 0, spins = 0, uMin = Integer.MAX_VALUE;
        int aim = ONE * 35 / 100, rAim = ONE * 6 / 10;
        for (int i = 0; i < 350; i++) {
            int b = beta(c);
            int st = Mth.clamp(aim - b - b * 6 / 10 + (rAim - c.r) / 4, -ONE / 2, ONE / 2);
            boolean gas = b < aim + ONE * 8 / 100 && c.u < 15 * ONE;
            hold(c, st, gas ? Car.K_GAS : 0);
            if (i >= 150) {
                int bb = beta(c);
                if (bb > ONE * 15 / 100 && bb < ONE * 9 / 10 && c.r > ONE / 4) {
                    in++;
                }
                bMax = Math.max(bMax, bb);
                if (bb > ONE * 3 / 2 || c.u < 0) {
                    spins++;
                }
                uMin = Math.min(uMin, c.u);
            }
        }
        return new int[] {in * 100 / 200, bMax, spins, uMin};
    }

    /** Сброс газа в повороте (гравий): 2 с газ с рулём 0.09 рад (скорость не выше 47 км/ч), потом газ отпущен. */
    static int[] lift(int type, int s) {
        Car c = field(type, s, 12);
        int st = ONE * 9 / 100;
        for (int i = 0; i < 100; i++) {
            hold(c, st, Car.K_GAS);
            if (c.u > 13 * ONE) {
                c.u = 13 * ONE;
            }
        }
        int r0 = c.r, b0 = beta(c);
        int rMax = r0;
        for (int i = 0; i < 25; i++) {
            hold(c, st, 0);
            rMax = Math.max(rMax, c.r);
        }
        return new int[] {r0, c.r, rMax, b0, beta(c)};
    }

    /**
     * Предел под газом (покрытие s): руль держим 0.12 рад, с 36 км/ч полный газ 2.5 с. Средние за
     * последнюю секунду: увод передней и задней оси в пиках своей шины (больше 1 - ось скользит),
     * снос кузова, рыскание. Передний привод - скользит перед, задний - зад (снос растёт), полный -
     * обе оси сразу при умеренном сносе: занос всеми колёсами.
     */
    static int[] limit(int type, int s) {
        Car c = field(type, s, 10);
        int st = ONE * 12 / 100;
        long sf = 0, sr = 0, sb = 0, srr = 0;
        int pf = Surf.PEAK[s], pr = Mth.mul(pf, Cars.ALL[type].rearPeak);
        for (int i = 0; i < 125; i++) {
            hold(c, st, Car.K_GAS);
            if (i >= 75) {
                sf += Mth.div(Mth.abs(c.alphaF), pf);
                sr += Mth.div(Mth.abs(c.alphaR), pr);
                sb += beta(c);
                srr += c.r;
            }
        }
        return new int[] {(int) (sf / 50), (int) (sr / 50), (int) (sb / 50), (int) (srr / 50), c.u};
    }

    /** Автопилот по этапу st машиной type: время в шагах (или -1). */
    static int lap(int type, int st) {
        Car c = new Car(new Track(st), type);
        Pilot p = new Pilot();
        for (int i = 0; i < 12000 && !c.finished; i++) {
            c.step(p.input(c));
        }
        return c.finished ? c.time() : -1;
    }

    public static void main(String[] a) {
        int[][] ex = new int[3][], dr = new int[3][], lf = new int[3][];
        int[] a100 = new int[3], g100 = new int[3], s50 = new int[3], i50 = new int[3];
        for (int t = 0; t < 3; t++) {
            ex[t] = exit(t, Surf.GRAVEL);
            dr[t] = drift(t);
            lf[t] = lift(t, Surf.GRAVEL);
            a100[t] = accel(t, Surf.ASPHALT, 100, 1500);
            g100[t] = accel(t, Surf.GRAVEL, 100, 1500);
            s50[t] = accel(t, Surf.SNOW, 50, 1500);
            i50[t] = accel(t, Surf.ICE, 50, 3000);
            System.out.println("     " + NM[t] + ": выход под газом r " + f2(ex[t][0]) + " -> " + f2(ex[t][1]) + " рад/с, снос "
                + f2(ex[t][2]) + " -> " + f2(ex[t][3]) + " (макс. " + f2(ex[t][9]) + "), увод перед " + f2(ex[t][4]) + " -> "
                + f2(ex[t][5]) + ", зад " + f2(ex[t][6]) + " -> " + f2(ex[t][7]));
            System.out.println("     " + NM[t] + ": силовой занос " + dr[t][0] + "% времени, наибольший снос " + f2(dr[t][1])
                + ", развороты " + dr[t][2] + ", мин. скорость " + f2(dr[t][3]) + "; сброс газа r " + f2(lf[t][0]) + " -> "
                + f2(lf[t][1]) + " (макс. " + f2(lf[t][2]) + "), снос " + f2(lf[t][3]) + " -> " + f2(lf[t][4]));
            for (int k = 0; k < 2; k++) {
                int sf = k == 0 ? Surf.GRAVEL : Surf.SNOW;
                int[] lm = limit(t, sf);
                int[] e2 = exit(t, Surf.ASPHALT), l2 = lift(t, Surf.ASPHALT);
                System.out.println("     " + NM[t] + ": предел под газом (" + Surf.NAME[sf] + ") увод перед " + f2(lm[0]) + " пика, зад "
                    + f2(lm[1]) + " пика, снос " + f2(lm[2]) + ", рыскание " + f2(lm[3]) + ", скорость " + f2(lm[4])
                    + (k == 0 ? "; асфальт: выход r " + f2(e2[0]) + " -> " + f2(e2[1]) + " снос -> " + f2(e2[3]) + ", сброс r "
                    + f2(l2[0]) + " -> " + f2(l2[1]) : ""));
            }
            System.out.println("     " + NM[t] + ": 0-100 асфальт " + a100[t] * 2 + " сс, гравий " + g100[t] * 2 + " сс; 0-50 снег "
                + s50[t] * 2 + " сс, лёд " + i50[t] * 2 + " сс");
        }
        int[][] lmG = new int[3][], lmS = new int[3][], exA = new int[3][], lfA = new int[3][];
        for (int t = 0; t < 3; t++) {
            lmG[t] = limit(t, Surf.GRAVEL);
            lmS[t] = limit(t, Surf.SNOW);
            exA[t] = exit(t, Surf.ASPHALT);
            lfA[t] = lift(t, Surf.ASPHALT);
        }
        final int F = 0, R = 1, A = 2;
        // ---- выход из поворота под газом ----
        T.check("гравий, газ в повороте: передний привод сносит передом - рыскание падает больше чем на 15%",
            ex[F][1] * 100 < ex[F][0] * 85, f2(ex[F][0]) + " -> " + f2(ex[F][1]) + " рад/с");
        T.check("гравий, газ в повороте: задний привод выносит зад - рыскание растёт в 1.5 раза, снос > 0.08 рад",
            ex[R][1] * 2 > ex[R][0] * 3 && ex[R][3] > ONE * 8 / 100,
            f2(ex[R][0]) + " -> " + f2(ex[R][1]) + " рад/с, снос " + f2(ex[R][3]));
        T.check("гравий, газ в повороте: полный привод почти нейтрален (рыскание 0.9..1.35 от прежнего)",
            ex[A][1] * 100 >= ex[A][0] * 90 && ex[A][1] * 100 <= ex[A][0] * 135, f2(ex[A][0]) + " -> " + f2(ex[A][1]));
        T.check("гравий, газ в повороте: увод перед/зад - у переднего привода перед, у заднего зад",
            ex[F][5] > ex[F][7] && ex[R][7] > ex[R][6] * 3,
            "перед/зад: Стриж " + f2(ex[F][5]) + "/" + f2(ex[F][7]) + ", Барс " + f2(ex[R][5]) + "/" + f2(ex[R][7]));
        T.check("асфальт, газ в повороте: задний привод подворачивает больше переднего",
            exA[R][1] - exA[R][0] > exA[F][1] - exA[F][0] + ONE / 20,
            "Стриж " + f2(exA[F][0]) + " -> " + f2(exA[F][1]) + ", Барс " + f2(exA[R][0]) + " -> " + f2(exA[R][1]));
        // ---- предел под газом: какая ось скользит ----
        T.check("предел под газом на гравии: передний привод - скользит перед (увод в пиках перед > 1.5 зад)",
            lmG[F][0] * 2 > lmG[F][1] * 3, f2(lmG[F][0]) + " / " + f2(lmG[F][1]));
        T.check("предел под газом на гравии: задний привод - зад уходит (снос > 0.5 рад)", lmG[R][2] > ONE / 2,
            "снос " + f2(lmG[R][2]));
        T.check("предел под газом на гравии и снегу: полный привод скользит всеми колёсами (обе оси за пиком, "
            + "разница < 35%, снос < 0.35 рад)", fourWheel(lmG[A]) && fourWheel(lmS[A]),
            "гравий " + f2(lmG[A][0]) + "/" + f2(lmG[A][1]) + " снос " + f2(lmG[A][2]) + ", снег " + f2(lmS[A][0]) + "/"
            + f2(lmS[A][1]) + " снос " + f2(lmS[A][2]));
        // ---- разгон и тяга ----
        T.check("0-100 на асфальте: полный < задний < передний, всё в 4.5..10 с", a100[A] < a100[R] && a100[R] < a100[F]
            && a100[A] >= 225 && a100[F] <= 500, a100[F] * 2 + " / " + a100[R] * 2 + " / " + a100[A] * 2 + " сс");
        T.check("снег, 0-50 с места: полный привод быстрее остальных в 1.5 раза", s50[A] > 0 && s50[A] * 3 < s50[F] * 2
            && s50[A] * 3 < s50[R] * 2, s50[F] * 2 + " / " + s50[R] * 2 + " / " + s50[A] * 2 + " сс");
        T.check("лёд, 0-50 с места: полный привод быстрее остальных в 1.5 раза", i50[A] > 0 && i50[A] * 3 < i50[F] * 2
            && i50[A] * 3 < i50[R] * 2, i50[F] * 2 + " / " + i50[R] * 2 + " / " + i50[A] * 2 + " сс");
        T.check("гравий, 0-100: полный привод быстрее остальных", g100[A] < g100[F] && g100[A] < g100[R],
            g100[F] * 2 + " / " + g100[R] * 2 + " / " + g100[A] * 2 + " сс");
        T.check("экран выбора машины показывает настоящие замеры (Cars.A100, Cars.S50)", a100[F] * 2 == Cars.A100[F]
            && a100[R] * 2 == Cars.A100[R] && a100[A] * 2 == Cars.A100[A] && s50[F] * 2 == Cars.S50[F]
            && s50[R] * 2 == Cars.S50[R] && s50[A] * 2 == Cars.S50[A]);
        // ---- силовой занос ----
        T.check("силовой занос на гравии держится у заднего привода (80% последних 4 с, без разворота)",
            dr[R][0] >= 80 && dr[R][2] == 0, dr[R][0] + "%, снос до " + f2(dr[R][1]));
        T.check("тот же водитель с передним приводом заноса не держит (меньше 20%): перед вытягивает",
            dr[F][0] < 20, dr[F][0] + "%, снос до " + f2(dr[F][1]));
        // ---- сброс газа ----
        T.check("гравий, сброс газа в повороте: передний привод подворачивает (рыскание +20%)",
            lf[F][1] * 10 > lf[F][0] * 12, f2(lf[F][0]) + " -> " + f2(lf[F][1]));
        T.check("асфальт, сброс газа: передний привод подворачивает, задний - выпрямляется",
            lfA[F][1] > lfA[F][0] && lfA[R][1] < lfA[R][0],
            "Стриж " + f2(lfA[F][0]) + " -> " + f2(lfA[F][1]) + ", Барс " + f2(lfA[R][0]) + " -> " + f2(lfA[R][1]));
        int[][] laps = new int[3][3];
        for (int st = 0; st < 3; st++) {
            StringBuffer sb = new StringBuffer();
            for (int t = 0; t < 3; t++) {
                laps[st][t] = lap(t, st);
                sb.append(NM[t]).append(' ').append(Hud.timeText(laps[st][t])).append("  ");
            }
            System.out.println("     автопилот, " + Track.NAMES[st] + ": " + sb);
        }
        T.check("автопилот: полный привод быстрее всех на гравии и снегу", laps[0][A] < laps[0][F] && laps[0][A] < laps[0][R]
            && laps[1][A] < laps[1][F] && laps[1][A] < laps[1][R]);
        T.check("автопилот доезжает всеми машинами по всем этапам", laps[0][F] > 0 && laps[0][R] > 0 && laps[1][F] > 0
            && laps[1][R] > 0 && laps[2][F] > 0 && laps[2][R] > 0 && laps[2][A] > 0);
        T.done("DriveTest");
    }

    /** Занос всеми колёсами: обе оси за пиком, разница меньше 35% большей, снос меньше 0.35 рад. */
    static boolean fourWheel(int[] lm) {
        int mx = Math.max(lm[0], lm[1]);
        return lm[0] > ONE && lm[1] > ONE && Math.abs(lm[0] - lm[1]) * 100 < mx * 35 && lm[2] < ONE * 35 / 100;
    }
}
