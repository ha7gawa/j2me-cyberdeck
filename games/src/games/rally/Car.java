package games.rally;

import games.racecore.Vehicle;

/**
 * Машина на спецучастке: физика - games.racecore.Vehicle (привод, шины, коробка, прыжки),
 * здесь - то, что нужно только ралли: старт с точки трассы, возврат на дорогу со штрафом,
 * время заезда в шагах, отсечки и финиш.
 */
final class Car extends Vehicle {
    /** Штраф за возврат на дорогу: 5 с. */
    static final int RESET_STEPS = 5 * HZ;

    final Track t;
    /** Какая машина (Cars). */
    final int type;
    /** Шаги с начала заезда, штрафные шаги, следующая отсечка, финиш. */
    int steps, penalty, nextCp;
    final int[] splits = new int[2];
    boolean finished;
    int finishTime;

    Car(Track t) {
        this(t, Cars.DEFAULT);
    }

    Car(Track t, int type) {
        super(Cars.ALL[type], t);
        this.t = t;
        this.type = type;
        place(t.start);
    }

    /** Поставить на ось трассы в точке i, носом по дороге, неподвижно. */
    void place(int i) {
        placeAt(t.px[i], t.pz[i], t.hd[i] + ((t.hd[i + 1] - t.hd[i]) >> 1), i);
    }

    /** Время заезда в шагах (со штрафами). */
    int time() {
        return finished ? finishTime : steps + penalty;
    }

    /** Один шаг 1/50 с: «*» - на дорогу со штрафом, иначе физика; потом время и отсечки. */
    public void step(int in) {
        if ((in & K_RESET) != 0 && !finished) {
            place(idx);
            penalty += RESET_STEPS;
            steps++;
            return;
        }
        super.step(in);
        if (!finished) {
            steps++;
            if (nextCp < t.cps.length && idx >= t.cps[nextCp]) {
                splits[nextCp++] = steps + penalty;
            }
            if (nextCp == t.cps.length && idx >= t.finish) {
                finished = true;
                finishTime = steps + penalty;
            }
        }
    }

    /** Числа состояния для отпечатка: физика и время. */
    public int[] state() {
        int[] p = super.state();
        int[] s = new int[p.length + 7];
        System.arraycopy(p, 0, s, 0, p.length);
        int k = p.length;
        s[k] = steps;
        s[k + 1] = penalty;
        s[k + 2] = nextCp;
        s[k + 3] = splits[0];
        s[k + 4] = splits[1];
        s[k + 5] = finished ? finishTime : -1;
        s[k + 6] = type;
        return s;
    }
}
