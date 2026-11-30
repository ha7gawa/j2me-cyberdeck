package games.rally;

import games.racecore.Mth;
import games.racecore.Surf;

/**
 * Автопилот: жмёт те же клавиши, что игрок (руль влево/вправо, газ, тормоз), только целыми числами -
 * поэтому его заезд одинаков на ПК и на телефоне. Нужен для самопроверки, тестов и показа на
 * титульном экране.
 *
 * Руль - «погоня за точкой»: точка на оси дороги впереди (дальше на скорости), нужный угол колёс
 * = 2 * база * смещение / дистанция^2; клавиша жмётся, пока руль не дошёл до нужного угла.
 * Скорость - по кривизне впереди: v^2 <= mu * g * 0.8 / кривизна, с запасом на торможение до поворота.
 */
final class Pilot {
    private static final int ONE = Mth.ONE;
    /** Насколько смелее/осторожнее (доля от предела сцепления, 16.16). */
    int nerve = 42598;   // 0.65
    /** Сколько шагов машина почти стоит - если долго, вернуться на дорогу. */
    private int stuck, back, tries;
    /** Дальность точки погони: lookBase + скорость (м/с) / lookDiv точек. */
    int lookBase = 2, lookDiv = 8;

    int input(Car c) {
        Track t = c.t;
        int u = c.u;
        int au = Mth.abs(u);
        // ---- руль ----
        int look = lookBase + (au >> 16) / lookDiv;
        int j = Math.min(t.n - 1, c.idx + look);
        int dx = (t.px[j] - c.x) >> 4, dz = (t.pz[j] - c.z) >> 4;   // 1/4096 м - чтобы квадрат влез в int
        int sh = Mth.sin(c.hd), ch = Mth.cos(c.hd);
        int side = (int) (((long) dx * ch - (long) dz * sh) >> 16);
        int fwd = (int) (((long) dx * sh + (long) dz * ch) >> 16);
        int d2 = (int) ((((long) side * side) + (long) fwd * fwd) >> 12);   // 1/4096 м^2
        int want = 0;
        if (d2 > 0) {
            // 2 * L * side / d^2: L = 2.5 м; side в 1/4096 м, d2 в 1/4096 м^2 -> рад 16.16
            want = (int) ((5L * side * ONE) / d2);
        }
        // шине нужен угол увода: доля сцепления q = a / (mu g), сила шины x(2-x) - значит
        // x = 1 - sqrt(1 - q), угол = x * пик
        int kc = t.curv[Math.min(t.n - 1, c.idx + look / 2)];
        int mug = Mth.mul(Surf.MU[t.surf[c.idx]], Car.G);
        int alat = Mth.mul(Mth.mul(au, au), kc);
        int q = Mth.clamp(Mth.div(Mth.abs(alat), mug), 0, ONE * 9 / 10);
        int slipA = Mth.mul(ONE - Mth.sqrt(ONE - q), Surf.PEAK[t.surf[c.idx]]);
        want += kc >= 0 ? slipA : -slipA;
        // крутится быстрее, чем поворачивает дорога, - убрать руль (и наоборот)
        want -= Mth.mul(c.r - Mth.mul(u, kc), 13107);
        int in = 0;
        int tol = 1311;   // 0.02 рад
        // руль без клавиш сам идёт к нулю: чтобы держать угол, клавиша то жмётся, то отпускается
        int st = c.steer;
        if (want > st + tol) {
            if (st >= 0 || want > 0) {
                in |= Car.K_RIGHT;
            }
        } else if (want < st - tol) {
            if (st <= 0 || want < 0) {
                in |= Car.K_LEFT;
            }
        } else if (want > st && want > tol) {
            in |= Car.K_RIGHT;
        } else if (want < st && want < -tol) {
            in |= Car.K_LEFT;
        }
        if (c.finished) {
            return in | Car.K_BRAKE;     // после финиша - рулить и тормозить
        }
        // ---- скорость ----
        int vmax = 42 * ONE;
        int vmax2 = Mth.mul(vmax, vmax);
        int best = vmax2;
        for (int k = 1; k < 40; k++) {
            int i = c.idx + k;
            if (i >= t.n - 1) {
                break;
            }
            int kv = Mth.abs(t.curv[i]);
            int mu = Surf.MU[t.surf[i]];
            int dist = (k * Track.STEP - 2) << 16;
            int brk = Mth.mul(Mth.mul(mu, Car.G), 39322);        // 0.6 g mu - тормозим с запасом
            int vc2;
            if (kv < 300) {
                vc2 = vmax2;
            } else {
                int a = Mth.mul(Mth.mul(mu, Car.G), nerve);
                vc2 = ((a << 11) / kv) << 5;
            }
            int allow = vc2 + 2 * Mth.mul(brk, Math.max(0, dist));
            if (allow < best) {
                best = allow;
            }
        }
        int target = Mth.sqrt(best);
        // зад уходит (увод задней оси больше полутора пиков) - сбросить газ, как сделал бы водитель
        boolean slide = Mth.abs(c.alphaR) > Mth.mul(Surf.PEAK[c.surf], ONE);
        if (u < target - ONE / 2 && !slide) {
            in |= Car.K_GAS;
        } else if (u > target + ONE * 3 / 2) {
            in |= Car.K_BRAKE;
        }
        // ---- застрял (носом в деревья): сдать назад с обратным рулём, не вышло - на дорогу ----
        if (back > 0) {
            back--;
            int side2 = c.lat > 0 ? Car.K_RIGHT : Car.K_LEFT;   // задом от ограждения: руль к нему
            return Car.K_BRAKE | side2;
        }
        if (au < ONE && c.steps > 100) {
            stuck++;
        } else {
            stuck = 0;
        }
        if (stuck == 60) {
            back = 70;
            tries++;
        }
        if (stuck > 60 && tries > 2) {
            stuck = 0;
            tries = 0;
            in |= Car.K_RESET;
        }
        return in;
    }
}
