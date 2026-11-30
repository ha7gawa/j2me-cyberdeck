package games.neon;

import games.racecore.Mth;

/**
 * Очки дрифта. Правила (DriftTest проверяет каждое):
 *  - занос - на земле, быстрее 8 м/с (29 км/ч), угол между курсом и скоростью от 10 до 80 градусов;
 *  - очки за шаг 1/50 с = угол (градусы) * скорость (м/с) / 16 - копятся в «цепочке» (pending);
 *  - множитель цепочки x1, каждые 2 с заноса в ней +1, не больше x5;
 *  - цепочка живёт, пока между заносами не больше 1 с; дольше - цепочка «в банк»:
 *    total += pending * множитель, множитель снова x1;
 *  - удар об ограждение (сильнее 1 м/с) или разворот (угол больше 80 градусов) - цепочка сгорает
 *    (pending пропадает), множитель x1;
 *  - в конце заезда цепочка идёт в банк.
 */
final class Drift {
    static final int ONE = Mth.ONE;
    static final int MIN_U = 8 * ONE;
    /** 10 и 80 градусов (рад 16.16). */
    static final int MIN_B = 11438, MAX_B = 91503;
    static final int CALM = 50, MULT_EVERY = 100, MULT_MAX = 5;
    static final int HIT = ONE;

    int total, pending, mult = 1, chain, calm, best;
    /** Угол заноса на этом шаге (градусы) и идёт ли занос. */
    int deg;
    boolean on;
    /** Шаг, когда цепочка сгорела/ушла в банк (для надписей) и сколько ушло. */
    int lostT, bankT, banked;

    /** Угол между курсом и скоростью (рад 16.16) по скоростям в осях машины. */
    static int angle(int u, int v) {
        int au = u < 0 ? -u : u, av = v < 0 ? -v : v;
        if (u <= 0) {
            return av > ONE ? 3 * ONE : 0;        // назад - разворот
        }
        if (av >= au) {
            // за 45 градусов: pi/2 - atan(u/v)
            int t = (int) (((long) au << 16) / av);
            return 102944 - atn(t);
        }
        int t = (int) (((long) av << 16) / au);
        return atn(t);
    }

    /** atan(t) для t в 0..1 (16.16): t (pi/4 + 0.273 (1 - t)). */
    private static int atn(int t) {
        return (int) (((long) t * (51472 + ((17891L * (ONE - t)) >> 16))) >> 16);
    }

    /**
     * Шаг: скорости машины u, v (16.16, в осях машины), в воздухе ли, удар об ограждение (м/с 16.16).
     * Возвращает очки этого шага.
     */
    int update(int u, int v, boolean air, int hit) {
        int b = angle(u, v);
        deg = (b * 57) >> 16;
        on = false;
        if (hit > HIT || (b >= MAX_B && (u > 4 * ONE || u < 0 || v > 4 * ONE || v < -4 * ONE) && (pending > 0 || chain > 0))) {
            if (pending > 0) {
                lostT = 60;
            }
            pending = 0;
            chain = 0;
            mult = 1;
            calm = 0;
            return 0;
        }
        if (!air && u >= MIN_U && b >= MIN_B && b < MAX_B) {
            on = true;
            int pts = (deg * (u >> 16)) >> 4;
            pending += pts;
            chain++;
            calm = 0;
            mult = 1 + chain / MULT_EVERY;
            if (mult > MULT_MAX) {
                mult = MULT_MAX;
            }
            return pts;
        }
        if (chain > 0 || pending > 0) {
            if (++calm >= CALM) {
                bank();
            }
        }
        return 0;
    }

    /** Цепочка в банк. */
    void bank() {
        if (pending > 0) {
            banked = pending * mult;
            total += banked;
            if (banked > best) {
                best = banked;
            }
            bankT = 60;
        }
        pending = 0;
        chain = 0;
        mult = 1;
        calm = 0;
    }

    /** Счёт с текущей цепочкой (для экрана). */
    int shown() {
        return total;
    }

    void tick() {
        if (lostT > 0) {
            lostT--;
        }
        if (bankT > 0) {
            bankT--;
        }
    }
}
