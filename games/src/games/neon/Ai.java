package games.neon;

import games.racecore.Mth;
import games.racecore.Surf;

/**
 * Водитель-соперник (и автопилот титула, тестов, самопроверки): жмёт те же клавиши, что игрок,
 * только целыми числами - заезд одинаков на ПК и на телефоне.
 *
 * Руль - «погоня за точкой» на гоночной линии (City.line: перед поворотом снаружи, в вершине у
 * внутреннего края) плюс объезд: машина впереди ближе 20 м в той же полосе - смещение в сторону, где
 * свободнее. Скорость - по кривизне впереди (v^2 <= mu g шины смелость / кривизна) с запасом на
 * торможение до поворота; сравниваются квадраты - без корня и без long на шаге.
 * «Резинка» скромная: далеко впереди игрока - смелость -6%, далеко позади - +5%.
 */
final class Ai {
    private static final int ONE = Mth.ONE;
    /** sqrt(1 - i/256) в 16.16 (угол увода под нужную силу без корня на шаге). */
    private static final int[] SQ1 = new int[257];

    static {
        for (int i = 0; i <= 256; i++) {
            SQ1[i] = (int) Mth.isqrt(((long) (256 - i) << 32) / 256);
        }
    }

    /** Смелость в повороте (доля предела сцепления, 16.16). */
    int nerve = 42598;
    /** Дрифтер (тесты, снимки, самопроверка): в повороте - газ и короткий ручник, зад выносит. */
    boolean drifter;
    /** Сила «резинки» (0 - нет). */
    boolean band = true;
    /** Дальность точки погони: lookBase + скорость / 8. */
    int lookBase = 2;
    /** Драг: на каких оборотах переключаться (доля отсечки, %), впрыск с какой передачи. */
    int shiftPct = 91, nitroGear = 2;
    private int stuck, back, tries;
    /** Смещение объезда сейчас (16.16 м), плавно. */
    int avoid;

    Ai() {
    }

    Ai(int nerve) {
        this.nerve = nerve;
    }

    /** Клавиши на шаг для машины c в заезде r (r может быть null - один на трассе). */
    int input(Car c, Race r) {
        City t = c.t;
        int u = c.u;
        int au = u < 0 ? -u : u;
        int i0 = c.idx;
        // ---- объезд ----
        int want0 = 0;
        int nv = nerve;
        if (r != null) {
            int my = c.lat;
            int block = 0, best = Integer.MAX_VALUE;
            for (int k = 0; k < r.nc; k++) {
                Car o = r.cars[k];
                if (o == c) {
                    continue;
                }
                int ds = o.s - c.s;
                if (ds > 0 && ds < 20 * ONE) {
                    int dl = o.lat - my;
                    if (dl > -(23 * ONE / 10) && dl < 23 * ONE / 10 && ds < best) {
                        best = ds;
                        block = o.lat;
                    }
                }
            }
            for (int k = 0; k < r.tn; k++) {
                int ds = r.tS[k] - c.s;
                if (ds > 0 && ds < 26 * ONE) {
                    int dl = r.tLat[k] - my;
                    if (dl > -(25 * ONE / 10) && dl < 25 * ONE / 10 && ds < best) {
                        best = ds;
                        block = r.tLat[k];
                    }
                }
            }
            int goal = 0;
            if (best != Integer.MAX_VALUE) {
                int ln = t.line[t.jOf(i0)];
                int lim = t.halfW - ONE * 14 / 10;
                // объехать с той стороны, где до края дальше
                int left = block - 27 * ONE / 10, right = block + 27 * ONE / 10;
                int side = block > 0 ? left : block < 0 ? right : (my <= 0 ? left : right);
                if (side < -lim || side > lim) {
                    side = side < 0 ? right : left;
                }
                goal = Mth.clamp(side, -lim, lim) - ln;
            }
            avoid += (goal - avoid) >> 3;
            want0 = avoid;
            // резинка: от игрока далеко впереди - осторожнее, далеко позади - смелее
            if (band && c.id != 0 && r.cars[0] != c) {
                int gap = c.s - r.cars[0].s;
                if (gap > 40 * ONE) {
                    nv -= nv >> 4;
                } else if (gap < -40 * ONE) {
                    nv += nv / 20;
                }
            }
        }
        // ---- руль: точка на линии впереди ----
        int look = lookBase + (au >> 19);
        int j = Math.min(t.n - 2, i0 + look);
        int jj = t.jOf(j);
        int off = t.line[jj] + want0;
        int tx = t.px[j] + Mth.mul(t.hc[j], off), tz = t.pz[j] - Mth.mul(t.hs[j], off);
        int dx = (tx - c.x) >> 8, dz = (tz - c.z) >> 8;              // 1/256 м
        int sh = Mth.sin(c.hd), ch = Mth.cos(c.hd);
        int side = (dx * (ch >> 4) - dz * (sh >> 4)) >> 12;
        int fwd = (dx * (sh >> 4) + dz * (ch >> 4)) >> 12;
        int d2 = side * side + fwd * fwd;                             // 1/65536 м^2
        int want = 0;
        if (d2 > 0) {
            // 2 L side / d^2, L = 2.5 м -> рад 16.16
            want = (int) ((long) side * 83886080L / d2);
        }
        int kc = t.curv[t.jOf(Math.min(t.n - 1, i0 + (look >> 1)))];
        int mug = Mth.mul(Surf.MU[Surf.ASPHALT], c.sp.grip) * 10;   // ~ mu g (g ~ 10)
        int u2 = (au >> 8) * (au >> 8);                               // 16.16 м^2/с^2
        int akc = kc < 0 ? -kc : kc;
        int alat = (u2 >> 10) * (akc >> 6);
        int q = (alat >> 4) / ((mug >> 12) + 1);      // доля сцепления, из 256
        if (q > 230) {
            q = 230;
        }
        int slipA = (((ONE - SQ1[q]) >> 4) * (Surf.PEAK[Surf.ASPHALT] >> 4)) >> 8;
        want += kc >= 0 ? slipA : -slipA;
        want -= ((c.r - (((u >> 8) * (kc >> 4)) >> 4)) >> 4) * 13107 >> 12;
        int in = 0;
        int tol = 1311;
        int s0 = c.steer;
        if (want > s0 + tol) {
            if (s0 >= 0 || want > 0) {
                in |= Car.K_RIGHT;
            }
        } else if (want < s0 - tol) {
            if (s0 <= 0 || want < 0) {
                in |= Car.K_LEFT;
            }
        } else if (want > s0 && want > tol) {
            in |= Car.K_RIGHT;
        } else if (want < s0 && want < -tol) {
            in |= Car.K_LEFT;
        }
        if (c.finished) {
            return in | (au > 2 * ONE ? Car.K_BRAKE : 0);
        }
        // ---- скорость: квадраты, м^2/с^2 ----
        int ng = Mth.mul(nv, c.sp.grip);
        int brk = Mth.mul(Mth.mul(Surf.MU[Surf.ASPHALT], c.sp.grip), 6 * ONE);   // ~0.6 g mu
        int best = 90 * 90;
        int[] vc = t.vcap;
        for (int k = 1; k < 40; k++) {
            int i = i0 + k;
            if (i >= t.n - 1) {
                break;
            }
            int allow = ((vc[t.jOf(i)] * (ng >> 4)) >> 12) + ((brk >> 8) * (k * 8 - 4) >> 8);
            if (allow < best) {
                best = allow;
            }
        }
        int ui = u2 >> 16;
        int ur = au >> 16;
        // зад уходит дальше пика - сбросить газ, как сделал бы водитель
        boolean slide = Mth.abs(c.alphaR) > Surf.PEAK[Surf.ASPHALT];
        if (ui + ur < best && !slide) {
            in |= Car.K_GAS;
        } else if (ui > best + 3 * ur) {
            in |= Car.K_BRAKE;
        }
        if (drifter) {
            // задний привод - газом (и отпустить, если зад ушёл дальше 2.5 пиков); полный и передний -
            // коротким ручником на входе в поворот
            int ka = t.curv[t.jOf(Math.min(t.n - 1, i0 + 3))];
            int pk = Surf.PEAK[Surf.ASPHALT];
            int aa = Mth.abs(c.alphaR);
            if ((ka > 1000 || ka < -1000) && ur > 9) {
                if (ui < best + 50) {
                    in &= ~Car.K_BRAKE;
                }
                int ph = (r == null ? 0 : r.steps) % 30;
                if (c.sp.drive != games.racecore.CarSpec.RWD && aa < pk * 2 && ph < (c.sp.drive == 0 ? 10 : 12)
                        && ui < best + 80) {
                    in |= Car.K_HAND;
                    in &= ~Car.K_GAS;
                } else if (aa < pk * 5 / 2 && ui < best + 60) {
                    in |= Car.K_GAS;
                } else {
                    in &= ~Car.K_GAS;
                }
            } else if (ur < 15 && ui < best + 40) {
                in |= Car.K_GAS;
            }
        }
        // нитро на длинной прямой
        if (c.bottles > 0 && c.nitroT == 0 && best >= 85 * 85 && ur > 20 && c.gear >= 2 && (in & Car.K_GAS) != 0) {
            in |= Car.K_NITRO;
        }
        // ---- застрял: назад с обратным рулём, не вышло - на дорогу ----
        if (back > 0) {
            back--;
            return Car.K_BRAKE | (c.lat > 0 ? Car.K_RIGHT : Car.K_LEFT);
        }
        if (au < ONE && (r == null || r.steps > 100)) {
            stuck++;
        } else {
            stuck = 0;
        }
        if (stuck == 50) {
            back = 50;
            tries++;
        }
        if (stuck > 50 && tries > 1) {
            stuck = 0;
            tries = 0;
            in |= Car.K_RESET;
        }
        return in;
    }

    /** Драг: газ всегда, переключение на shiftPct% отсечки, впрыск с nitroGear. */
    int drag(Car c) {
        int in = Car.K_GAS;
        if (c.shift == 0 && c.shiftReq == 0 && c.gear < c.sp.gears() - 1 && c.rpm >= c.sp.red * shiftPct / 100) {
            in |= Car.K_UP;
        }
        if (c.gear >= nitroGear && c.bottles > 0 && c.nitroT == 0) {
            in |= Car.K_NITRO;
        }
        return in;
    }
}
