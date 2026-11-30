package games.neon;

import games.racecore.CarSpec;
import games.racecore.Mth;
import games.racecore.Vehicle;

/**
 * Машина в заезде: физика - games.racecore.Vehicle (привод, шины, коробка), здесь - то, что нужно
 * городской гонке: путь от старта (с кругами), финиш, нитро (баллоны по 2 с), прибавка разгона
 * (идеальный старт или переключение в драге; отрицательная - провал или пробуксовка), возврат на
 * дорогу «*», касания с соседями. Всё целыми числами - заезд повторяется бит в бит.
 */
final class Car extends Vehicle {
    /** Клавиши сверх ядра: нитро, переключить вверх и вниз (драг). */
    static final int K_NITRO = 64, K_UP = 128, K_DOWN = 256;
    /** Не быстрее 80 м/с (288 км/ч): числа шага рассчитаны на это. */
    static final int U_MAX = 80 * ONE;
    /** Впрыск нитро: 2 с. */
    static final int NITRO_STEPS = 2 * HZ;

    final City t;
    /** Номер машины в заезде (0 - игрок). */
    final int id;
    /** Путь от старта (16.16 м, с кругами) и положение вдоль хорды. */
    int s, along;
    boolean finished;
    int finishStep;
    /** Баллонов осталось, шагов впрыска осталось, сила впрыска (м/с^2 16.16). */
    int bottles, nitroT, nitroA;
    /** Прибавка разгона (м/с^2 16.16) и сколько шагов она ещё действует. */
    int extra, extraT;
    /** Возвратов на дорогу; касание с соседом на этом шаге. */
    int resets, bump;
    /** Подсветка днища (0 - нет). */
    int glow;
    /** Имя (соперники). */
    String name;

    Car(City t, CarSpec spec, int id) {
        super(spec, t);
        this.t = t;
        this.id = id;
        put(t.start, 0);
    }

    /** Поставить в точку i со смещением lat от оси, носом по дороге, неподвижно. */
    void put(int i, int lat) {
        int a = t.hd[i] + ((t.hd[i + 1] - t.hd[i]) >> 1);
        placeAt(t.px[i] + Mth.mul(t.hc[i], lat), t.pz[i] - Mth.mul(t.hs[i], lat), a, i);
        track();
    }

    /** Нитро на заезд: баллоны и сила. */
    void nitro(int n, int a) {
        bottles = n;
        nitroA = a;
        nitroT = 0;
    }

    /** Путь от старта по положению на оси. */
    private void track() {
        along = t.lAlong;
        s = (idx - t.start) * City.STEP16 + along;
    }

    /** Один шаг 1/50 с. */
    public void step(int in) {
        if ((in & K_RESET) != 0) {
            // на дорогу: на ось у ближней точки (смещение - в пределах дороги), стоя
            int l = Mth.clamp(lat, -(t.halfW - 2 * ONE), t.halfW - 2 * ONE);
            put(idx, l);
            resets++;
            nitroT = 0;
            extraT = 0;
            return;
        }
        if ((in & K_NITRO) != 0 && nitroT == 0 && bottles > 0) {
            bottles--;
            nitroT = NITRO_STEPS;
        }
        if (manual) {
            if ((in & K_UP) != 0) {
                shiftReq = 1;
            } else if ((in & K_DOWN) != 0) {
                shiftReq = -1;
            }
        }
        super.step(in & 0x3F);
        track();
        // нитро и прибавка: ускорение вдоль машины (только на земле и вперёд)
        int acc = 0;
        if (nitroT > 0) {
            nitroT--;
            if ((in & K_GAS) != 0) {
                acc += nitroA;
            }
        }
        if (extraT > 0) {
            extraT--;
            acc += extra;
        }
        if (acc != 0 && !air && u > ONE) {
            u += ((acc >> 5) * DT) >> 11;
            if (u < ONE) {
                u = ONE;
            }
        }
        if (u > U_MAX) {
            u = U_MAX;
        }
    }

    /** Нитро горит (для картинки и звука). */
    boolean burning() {
        return nitroT > 0;
    }

    /** Числа состояния для отпечатка. */
    public int[] state() {
        int[] p = super.state();
        int[] r = new int[p.length + 8];
        System.arraycopy(p, 0, r, 0, p.length);
        int k = p.length;
        r[k] = s;
        r[k + 1] = finished ? finishStep : -1;
        r[k + 2] = bottles;
        r[k + 3] = nitroT;
        r[k + 4] = extraT;
        r[k + 5] = resets;
        r[k + 6] = bump;
        r[k + 7] = id;
        return r;
    }
}
