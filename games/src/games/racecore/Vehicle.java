package games.racecore;

/**
 * Машина: плоская «велосипедная» модель (две оси, масса, момент инерции по рысканию), шины с
 * уводом и насыщением, круг трения у каждого ведущего колеса, перенос веса (продольный и
 * поперечный), привод на перед, зад или все колёса, дифференциалы, мотор с моментом по оборотам
 * и автоматическая коробка, ручник, прыжки. Шаг постоянный - 1/50 с, всё в целых числах, поэтому
 * одни и те же нажатия дают ту же поездку на ПК и на телефоне (на этом держатся призраки).
 *
 * Оси машины: u - скорость вперёд, v - вбок (+ вправо), r - рыскание (рад/с, + вправо).
 * Силы удельные - на килограмм массы (м/с^2): масса сокращается, момент инерции - через k^2.
 *
 * Скорость на телефоне: long-умножение там ~0.33 мкс, вызов метода ~0.5 мкс, деление ~0.4 мкс.
 * Поэтому на шаге нет ни одного long и почти нет вызовов: числа 16.16 умножаются как int после
 * сдвигов (диапазоны выписаны у формул), синус - прямо из таблицы, константы покрытия и машины
 * посчитаны заранее (при смене покрытия и в CarSpec).
 */
public class Vehicle {
    // ---------------- клавиши (биты входа на шаг) ----------------
    public static final int K_LEFT = 1, K_RIGHT = 2, K_GAS = 4, K_BRAKE = 8, K_HAND = 16, K_RESET = 32;

    // ---------------- постоянные (16.16) ----------------
    public static final int ONE = Mth.ONE;
    /** Шаг физики: 1/50 с. DT = 1311 (16.16); умножение на DT - как (x >> 5) * 1311 >> 11. */
    public static final int STEP_MS = 20, DT = 1311, HZ = 50;
    public static final int G = 642908;             // 9.81
    static final int GDT = (int) ((long) G * DT >> 16);
    /**
     * Руль: на месте упор 0.52 рад, на ходу - столько, сколько нужно для поворота с 1 g (L g / u^2)
     * и ещё 0.05 рад на увод шин. Пока клавиша держится, руль доходит до упора за 0.35 с,
     * отпущенная - возвращается за 0.15 с.
     */
    public static final int STEER_MAX = 34079, STEER_LG = 1607000, STEER_ADD = 3277;
    static final int STEER_IN_DT = (int) ((long) (2 * ONE + ONE * 9 / 10) * DT >> 16);
    static final int STEER_OUT_DT = (int) ((long) (6 * ONE + ONE / 2) * DT >> 16);
    static final int SMAX_U2 = (int) (((long) STEER_LG << 16) / STEER_MAX);
    /** Пресеты физики: 0 - Стандарт (как было), 1 - Цепкая, 2 - Дрифт+, 3 - Острая. */
    public static final String[] PHYS_NAME = {"Стандарт", "Цепкая", "Дрифт+", "Острая"};
    public static final int PHYS_N = 4;
    /** Выбранный игроком пресет (общий для Ралли и Неонграда; по умолчанию 0 - тесты не меняются). */
    public static int playerPhys;
    static final int[] P_IN_DT = {STEER_IN_DT, 6555, 7210, 9177};
    static final int[] P_OUT_DT = {STEER_OUT_DT, 14421, 15732, 18354};
    static final int[] P_ADD = {STEER_ADD, 1600, 2600, 1200};
    /** Газ нарастает за 0.3 с. */
    static final int GAS_DT = (int) ((long) (3 * ONE + ONE / 3) * DT >> 16);
    /**
     * Продольная сила колеса - не больше 0.8 его предела: так работают антиблокировка и водитель,
     * который дозирует газ (клавиша газа бывает только «полный»). У шины остаётся 0.6 боковой силы.
     * Задние тормоза - не больше половины сцепления задней оси (регулятор тормозных сил).
     */
    public static final int DOSE = 52429, ABS_R = 32768;
    /** Задний ход: тяга и предельная скорость. */
    public static final int REV_F = 3 * ONE, REV_MAX = 7 * ONE;
    /** Доля боковой силы у колеса, которое скользит продольно (буксует или заблокировано). */
    static final int SPIN_LAT = 22938;
    /** Буксующее колесо теряет боковую силу: при двойном излишке тяги - ещё 40% (из 256). */
    static final int SPIN_LOSS = 102;
    /** Ручник: сила скольжения задних колёс в доле от предела. */
    static final int HAND = 58982;
    /** Скорость, ниже которой углы увода считаются по ней (иначе деление на ноль на месте). */
    static final int U_MIN = 2 * ONE;
    /** Порог отрыва от земли: 1.8 см за шаг или >= 0.9 м/с вертикальной скорости отрыва на гребне. */
    static final int AIR_EPS = 1180;
    static final int AIR_VEL = 58982;
    /** Пробуксовка поднимает обороты: лишние 1 м/с^2 тяги - 1.5 м/с проскальзывания, не больше 8 м/с. */
    static final int FLARE = 98304, FLARE_MAX = 8 * ONE;

    /** sqrt(1 - (i/256)^2) в 16.16: боковая сила колеса, у которого i/256 предела занято продольной. */
    static final int[] SQ = new int[257];

    static {
        for (int i = 0; i <= 256; i++) {
            SQ[i] = (int) Mth.isqrt(((long) (65536 - i * i)) << 16);
        }
    }

    // ---------------- состояние ----------------
    public final CarSpec sp;
    public final Road road;
    /** Положение (м 16.16), высота кузова над нулём и вертикальная скорость. */
    public int x, z, y, vy;
    /** Курс: 2^32 = оборот, 0 - на север, + вправо. */
    public int hd;
    public int u, v, r;
    /** Угол передних колёс (рад, + вправо) и газ 0..ONE. */
    public int steer, gas;
    /** Продольное и поперечное ускорение прошлого шага (перенос веса и качание кузова). */
    public int ax, ay;
    public boolean air;
    /** Где машина на дороге: точка, смещение от оси, высота земли, покрытие. */
    public int idx, lat, ground, surf;
    /** Удар об ограждение (м/с) и посадка после прыжка (м/с) на этом шаге; шагов в полёте; рекорд. */
    public int hit, landing, airSteps, maxAir;
    /** Встряска камеры от удара (0..14), точка контакта (м 16.16) и сила импульса (м/с 16.16). */
    public int shake, hitX, hitZ, hitImp;
    /** Видимое качание кузова: тангаж и крен (рад 16.16) и их скорости; осадка (м). */
    public int pitch, roll, pitchV, rollV, sink, sinkV;
    /** Передача (0 - первая), обороты мотора, шагов до конца переключения, проскальзывание (м/с). */
    public int gear, rpm, shift, slip;
    /** Шагов, пока коробка не переключит вниз после переключения вверх. */
    private int hold;
    /**
     * Ручная коробка (городская гонка, драг): автомат выключен, shiftReq +1/-1 - просьба переключить
     * (исполняется, когда кончилось прошлое переключение), shiftTime - шагов без тяги при переключении
     * вверх (0 - как в паспорте). У «Ралли» manual = false - коробка та же.
     */
    public boolean manual;
    public int shiftReq, shiftTime;
    /** Вариант физики этой машины (0 = стандарт, 1 = цепкая, 2 = дрифт+, 3 = острая). */
    public int phys;
    /** Буксует ли ось, заблокирован ли зад ручником, блокировка/юз при торможении по осям. */
    public boolean spinF, spinR, locked, lockF, lockR;
    /** Остаток сцепления передней и задней оси в % (100 = держит, <50 = срыв/пробуксовка/юз). */
    public int gripF = 100, gripR = 100;
    /** Для тестов и экрана: продольные силы осей вдоль колёс, боковые силы осей, углы увода. */
    public int driveF, driveR, fyF, fyR, alphaF, alphaR;

    // постоянные текущего покрытия (пересчёт - только при смене покрытия)
    private int cs = -1, cMuG, cPeakF, cPeakR, cInvF, cInvR, cCapF, cCapR, cOms, cSlideLat, cHand, cRoll;
    // результат axle()
    private int oFx, oAvail;
    private boolean oSpin;

    public Vehicle(CarSpec spec, Road road) {
        sp = spec;
        this.road = road;
    }

    /** Поставить в точку (x, z) с курсом hd рядом с точкой дороги i, неподвижно, на первой передаче. */
    public void placeAt(int px, int pz, int heading, int i) {
        x = px;
        z = pz;
        hd = heading;
        u = 0;
        v = 0;
        r = 0;
        steer = 0;
        gas = 0;
        ax = 0;
        ay = 0;
        vy = 0;
        air = false;
        gear = 0;
        shift = 0;
        hold = 0;
        slip = 0;
        rpm = 900;
        hit = 0;
        hitImp = 0;
        hitX = px;
        hitZ = pz;
        shake = 0;
        lockF = false;
        lockR = false;
        gripF = 100;
        gripR = 100;
        road.locate(x, z, i);
        idx = road.lIdx;
        lat = road.lLat;
        ground = road.lH;
        y = ground;
        surf = road.surfAt(idx, lat);
    }

    /** Скорость в км/ч (целая). */
    public int kmh() {
        return (int) (((long) (u < 0 ? -u : u) * 36) / (10 * ONE));
    }

    /** Пересчитать постоянные покрытия s. */
    private void surface(int s) {
        cs = s;
        cMuG = Mth.mul(Surf.MU[s], G);
        if (sp.grip != ONE) {
            cMuG = Mth.mul(cMuG, sp.grip);      // шины машины (тюнинг); у «Ралли» grip = ONE
        }
        int pf = Surf.PEAK[s], pr = Mth.mul(pf, sp.rearPeak);
        cPeakF = pf;
        cPeakR = pr;
        cInvF = (1 << 26) / pf;
        cInvR = (1 << 26) / pr;
        cCapF = 8 * pf;
        cCapR = 8 * pr;
        cOms = ONE - Surf.SLIDE[s];
        cSlideLat = Mth.mul(Surf.SLIDE[s], SPIN_LAT);
        cHand = Mth.mul(Surf.SLIDE[s], HAND);
        cRoll = Mth.mul(Surf.ROLL[s], G);
    }

    // ---------------- шаг ----------------

    /** Один шаг 1/50 с с нажатыми клавишами in. */
    public void step(int in) {
        CarSpec c = sp;
        int u0 = u;
        int au = u < 0 ? -u : u;                 // до 64 м/с = 2^22
        // ---- руль: нарастает, пока клавиша держится; отпустил - возвращается ----
        int pm = phys;
        int u2 = (au >> 8) * (au >> 8);         // м^2/с^2 16.16, до 2^28
        int smax = STEER_MAX;
        if (u2 > SMAX_U2) {
            // упор - под поворот с 1 g; цепкие шины (городская гонка, grip > 1) - с их пределом
            int lg = c.grip == ONE ? STEER_LG : (int) ((long) STEER_LG * c.grip >> 16);
            if (pm == 3) {
                lg += lg / 7;                   // «Острая»: чуть выше предел входа на скорости
            }
            int sl = (lg << 6) / (u2 >> 10) + P_ADD[pm];
            if (sl < smax) {
                smax = sl;
            }
        }
        int target = (in & K_LEFT) != 0 && (in & K_RIGHT) == 0 ? -smax
            : (in & K_RIGHT) != 0 && (in & K_LEFT) == 0 ? smax : 0;
        if (pm == 2 && !air && u > 3 * ONE && target == 0) {
            // «Дрифт+»: авто-контрруление при отпущенном руле ловит и держит угол заноса
            int av = v < 0 ? -v : v;
            if (av > (au >> 4)) {
                int vc = v > 60 * ONE ? 60 * ONE : v < -60 * ONE ? -60 * ONE : v;
                int cs = (vc << 8) / (au >> 8);
                target = cs > STEER_MAX ? STEER_MAX : cs < -STEER_MAX ? -STEER_MAX : cs;
            }
        }
        int rate = (smax * (target == 0 ? P_OUT_DT[pm] : P_IN_DT[pm])) >> 16;
        if (target != 0 && steer != 0 && (steer > 0) != (target > 0)) {
            rate += (smax * P_OUT_DT[pm]) >> 16;   // перекладка в другую сторону быстрее
        }
        if (steer < target) {
            steer = steer + rate > target ? target : steer + rate;
        } else if (steer > target) {
            steer = steer - rate < target ? target : steer - rate;
        }
        // ---- газ ----
        boolean gasKey = (in & K_GAS) != 0;
        gas = gasKey ? (gas + GAS_DT > ONE ? ONE : gas + GAS_DT) : 0;
        boolean brake = (in & K_BRAKE) != 0;
        boolean hand = (in & K_HAND) != 0;
        boolean reverse = brake && !gasKey && u < ONE / 2;
        if (surf != cs) {
            surface(surf);
        }
        // ---- мотор и коробка (автомат): обороты по скорости колёс ----
        int[] gr = c.gearRpm;
        int ng = gr.length;
        int rpmRoad = ((au >> 6) * gr[gear]) >> 10;   // au >> 6 до 2^16, об/мин на м/с до 2^10
        int eng0 = (((au + slip) >> 6) * gr[gear]) >> 10;
        // как автомат: под газом - вверх у отсечки, вниз, когда обороты упали ниже рабочих (и на
        // низшей не будет отсечки); без газа - вверх уже с 3/4 оборотов, вниз - только у холостых
        // (иначе торможение мотором на рыхлом разворачивало бы машину на каждом сбросе газа)
        if (hold > 0) {
            hold--;
        }
        if (shift > 0) {
            shift--;
        } else if (manual) {
            // ручная коробка (драг): передача - только по просьбе водителя, у отсечки мотор упирается
            int g2 = gear + shiftReq;
            if (shiftReq != 0 && g2 >= 0 && g2 < ng) {
                gear = g2;
                shift = shiftReq > 0 ? (shiftTime > 0 ? shiftTime : c.shiftSteps) : 2;
            }
            shiftReq = 0;
        } else if (gear < ng - 1 && !reverse && (rpmRoad >= (gasKey ? c.up : c.coastUp)
                || (gasKey && eng0 >= c.red && rpmRoad >= c.down))) {
            // (с пробуксовкой мотор упирается в отсечку раньше, чем дорога даёт обороты переключения)
            gear++;
            shift = c.shiftSteps;
            hold = HZ;
        } else if (gear > 0 && (hold == 0 || rpmRoad < 1200) && eng0 < (gasKey ? c.down : 1800)
                && (((au >> 6) * gr[gear - 1]) >> 10) < c.downTo) {
            // вниз - по оборотам мотора (с пробуксовкой) и не раньше секунды после переключения вверх
            gear--;
            shift = 2;
        }
        int eng = (((au + slip) >> 6) * gr[gear]) >> 10;
        if (gear == 0 && eng < c.launch && gas > 0) {
            eng = c.launch;                      // трогание: сцепление проскальзывает
        }
        if (eng < 900) {
            eng = 900;
        } else if (eng > c.red + 200) {
            eng = c.red + 200;
        }
        rpm = eng;
        // ---- сила мотора на колёсах (до раздачи по осям) ----
        int d = 0;
        if (reverse) {
            d = u > -REV_MAX ? -REV_F : 0;
        } else if (gas > 0 && !brake) {
            if (u < -ONE / 2) {
                brake = true;                    // газ на заднем ходу - сначала остановиться
            } else if (shift == 0 && eng < c.red) {
                int[] tq = c.torque;
                int i = eng >> 10, f = eng & 1023;
                int t = tq[i] + (((tq[i + 1] - tq[i]) * f) >> 10);
                int tg = (t * (gas >> 6)) >> 10;   // доля момента с газом, 16.16
                d = ((tg >> 4) * (c.gearF[gear] >> 4)) >> 8;
            }
        }
        if (!gasKey && !reverse && shift == 0 && u > ONE) {
            // торможение мотором: газ отпущен - ведущие колёса тормозит мотор (сильнее на низкой)
            int fr = (eng * c.invRed) >> 10;
            d = -(((c.gearEb[gear] >> 4) * (fr >> 4)) >> 8);
        }

        int fx = 0, fy = 0, mz = 0;
        fyF = 0;
        fyR = 0;
        spinF = false;
        spinR = false;
        locked = false;
        lockF = false;
        lockR = false;
        gripF = air ? 0 : 100;
        gripR = air ? 0 : 100;
        driveF = 0;
        driveR = 0;
        int lost = 0;                            // тяга, ушедшая в пробуксовку
        int[] sn0 = Mth.SIN;
        int h0 = hd;
        int sh = sn0[h0 >>> 22] + (((sn0[(h0 >>> 22) + 1] - sn0[h0 >>> 22]) * ((h0 >>> 6) & 0xFFFF)) >> 16);
        int h1 = h0 + 0x40000000;
        int ch = sn0[h1 >>> 22] + (((sn0[(h1 >>> 22) + 1] - sn0[h1 >>> 22]) * ((h1 >>> 6) & 0xFFFF)) >> 16);
        if (!air) {
            // ---- нагрузка на оси: продольный перенос веса по прошлому ускорению ----
            int wf = c.wf0 - (((ax >> 4) * c.xfer) >> 12);
            wf = wf < 16384 ? 16384 : wf > 52429 ? 52429 : wf;
            int mg4 = cMuG >> 4;
            int nf = ((wf >> 4) * mg4) >> 8;                       // предел передней оси
            int nr = (((ONE - wf) >> 4) * mg4) >> 8;
            nr = ((nr >> 4) * (c.rearGrip >> 4)) >> 8;            // задней (шины цепче)
            // поперечный перенос: внутреннее колесо оси легче на долю t
            int aay = ay < 0 ? -ay : ay;
            if (aay > 16 * ONE) {
                aay = 16 * ONE;
            }
            int tF = ((aay >> 4) * c.ltF) >> 12, tR = ((aay >> 4) * c.ltR) >> 12;
            if (tF > ONE / 2) {
                tF = ONE / 2;
            }
            if (tR > ONE / 2) {
                tR = ONE / 2;
            }
            // ---- раздача: центральный дифференциал, ручник ----
            int df = ((d >> 4) * (c.split >> 4)) >> 8;
            int dr = d - df;
            if (hand) {
                if (c.drive == CarSpec.AWD) {
                    df = d;                      // ручник разрывает задний привод, тяга уходит вперёд
                }
                dr = 0;
            }
            if (c.drive == CarSpec.AWD && d > 0 && !hand) {
                // излишек, который ось не передаст, центральный дифференциал частично перебрасывает
                int capF = cap(nf, tF, c.diffF, c.tbrF), capR = cap(nr, tR, c.diffR, c.tbrR);
                if (dr > capR) {
                    int mv = (((dr - capR) >> 4) * (c.transfer >> 4)) >> 8;
                    dr -= mv;
                    df += mv;
                } else if (df > capF) {
                    int mv = (((df - capF) >> 4) * (c.transfer >> 4)) >> 8;
                    df -= mv;
                    dr += mv;
                }
            }
            if (c.tc && d > 0 && !hand) {
                // контроль тяги (городская гонка): ведущая ось получает не больше, чем передаст -
                // колёса не буксуют, мотор не упирается в отсечку от пробуксовки
                int capF = cap(nf, tF, c.diffF, c.tbrF), capR = cap(nr, tR, c.diffR, c.tbrR);
                if (df > capF) {
                    df = capF;
                }
                if (dr > capR) {
                    dr = capR;
                }
            }
            // ---- тормоза ----
            int brkF = 0, brkR = 0;
            if (brake && !reverse) {
                brkF = c.brakeOnF;
                brkR = c.brakeOnR;
                int lf = ((nf >> 4) * (DOSE >> 4)) >> 8, lr = ((nr >> 4) * (ABS_R >> 4)) >> 8;
                if (brkF > lf) {
                    brkF = lf;
                }
                if (brkR > lr) {
                    brkR = lr;
                }
            }
            // ---- передняя ось: скорость пятна в осях колеса (sin, cos руля - рядом Тейлора) ----
            int s2 = (steer * steer) >> 16;                          // руль до 0.52 рад
            int sn = steer - ((((s2 * steer) >> 16) * 10923) >> 16);
            int cs2 = ONE - (s2 >> 1) + ((((s2 * s2) >> 16) * 2731) >> 16);
            int vfl = v + ((c.a8 * r) >> 8);                          // a 8.8 до 2^9, r до 2^20
            int u4 = u >> 4, v4 = vfl >> 4, c4 = cs2 >> 4, s4 = sn >> 4;
            int wl = ((u4 * c4) >> 8) + ((v4 * s4) >> 8);           // вдоль колеса
            int wt = ((v4 * c4) >> 8) - ((u4 * s4) >> 8);           // поперёк колеса
            int fxw, availF;
            if (df > 0) {
                axle(nf, tF, df, c.diffF, c.tbrF);
                fxw = oFx;
                availF = oAvail;
                spinF = oSpin;
                lost += df - oFx;
            } else {
                fxw = df - (wl >= 0 ? brkF : -brkF);
                int awl = wl < 0 ? -wl : wl;
                if (awl < ONE / 4 && df == 0) {
                    fxw = -wl * 25;                                  // почти стоим - тормоз не переворачивает
                    if (fxw > brkF) {
                        fxw = brkF;
                    } else if (fxw < -brkF) {
                        fxw = -brkF;
                    }
                }
                availF = circle(nf, fxw);
                if (fxw > nf || fxw < -nf) {
                    if (brake && !reverse && awl > ONE / 2) {
                        lockF = true;
                    }
                    int sl = ((nf >> 4) * ((ONE - cOms) >> 4)) >> 8;
                    fxw = fxw > 0 ? sl : -sl;
                } else if (brake && !reverse && brkF > 0 && awl > ONE / 2
                        && brkF >= (((nf >> 4) * (DOSE >> 4)) >> 8)) {
                    lockF = true;
                }
            }
            driveF = fxw;
            int awl = wl < 0 ? -wl : wl;
            int limF = pm == 0 ? 13 : pm == 1 ? (surf == Surf.ASPHALT ? 32 : 22)
                : pm == 2 ? (surf == Surf.ASPHALT ? 34 : 24) : (surf == Surf.ASPHALT ? 40 : 28);
            int limR = pm == 0 ? 13 : pm == 1 ? (surf == Surf.ASPHALT ? 32 : 22)
                : pm == 2 ? (surf == Surf.ASPHALT ? 26 : 20) : (surf == Surf.ASPHALT ? 40 : 28);
            alphaF = (wt << 8) / ((awl > U_MIN ? awl : U_MIN) >> 8);
            gripF = (spinF || lockF) ? 28 : ((alphaF < 0 ? -alphaF : alphaF) > cPeakF ? 55 : 100);
            int fyw = lateral(alphaF, availF, cInvF, cCapF, cOms, wt, false, limF);
            int fx4 = fxw >> 4, fy4 = fyw >> 4;
            int fxf = ((fx4 * c4) >> 8) - ((fy4 * s4) >> 8);
            int fyf = ((fx4 * s4) >> 8) + ((fy4 * c4) >> 8);
            // ---- задняя ось ----
            int vrl = v - ((c.b8 * r) >> 8);
            int fxr, fyr;
            if (hand) {
                // колёса стоят: сила скольжения против скорости пятна
                locked = true;
                int av = vrl < 0 ? -vrl : vrl;
                int spd = au > av ? au + ((av * 27) >> 6) : av + ((au * 27) >> 6);   // длина (u, vrl)
                lockR = spd > 2 * ONE;
                gripR = 15;
                int f = ((nr >> 4) * (cHand >> 4)) >> 8;
                int lim = spd * 27;                                  // не больше, чем гасит скорость за шаг
                if (f > lim) {
                    f = lim;
                }
                if (spd > 256) {
                    int cu = (u << 8) / (spd >> 8), cv = (vrl << 8) / (spd >> 8);
                    fxr = -(((f >> 4) * (cu >> 4)) >> 8);
                    fyr = -(((f >> 4) * (cv >> 4)) >> 8);
                } else {
                    fxr = 0;
                    fyr = 0;
                }
                fxr += dr;
                alphaR = 0;
            } else {
                int availR;
                if (dr > 0) {
                    axle(nr, tR, dr, c.diffR, c.tbrR);
                    fxr = oFx;
                    availR = oAvail;
                    spinR = oSpin;
                    lost += dr - oFx;
                } else {
                    fxr = dr - (u >= 0 ? brkR : -brkR);
                    if (au < ONE / 4 && dr == 0) {
                        fxr = -u * 25;
                        if (fxr > brkR) {
                            fxr = brkR;
                        } else if (fxr < -brkR) {
                            fxr = -brkR;
                        }
                    }
                    availR = circle(nr, fxr);
                    if (fxr > nr || fxr < -nr) {
                        if (brake && !reverse && au > ONE / 2) {
                            lockR = true;
                        }
                        int sl = ((nr >> 4) * ((ONE - cOms) >> 4)) >> 8;
                        fxr = fxr > 0 ? sl : -sl;
                    }
                }
                alphaR = (vrl << 8) / ((au > U_MIN ? au : U_MIN) >> 8);
                gripR = (spinR || lockR) ? 28 : ((alphaR < 0 ? -alphaR : alphaR) > cPeakR ? 55 : 100);
                fyr = lateral(alphaR, availR, cInvR, cCapR, cOms, vrl, true, limR);
            }
            driveR = fxr;
            fyF = fyf;
            fyR = fyr;
            fx = fxf + fxr;
            fy = fyf + fyr;
            mz = ((c.a8 * fyf) >> 8) - ((c.b8 * fyr) >> 8);
            if (pm == 2 && u > 3 * ONE) {
                // «Дрифт+»: держит глубокий управляемый угол (~25..40 град.) и не даёт уйти в разворот
                int av = v < 0 ? -v : v;
                if ((v < 0 && mz > 0) || (v > 0 && mz < 0)) {
                    if (av > ((au * 9) >> 4)) {
                        mz = -(mz >> 1);
                    } else if (av > ((au * 3) >> 3)) {
                        mz >>= 2;
                    }
                }
            }
            // ---- качение и уклон ----
            if (u > 0) {
                fx -= cRoll < u * 50 ? cRoll : u * 50;
            } else if (u < 0) {
                fx += cRoll < -u * 50 ? cRoll : -u * 50;
            }
            // уклон хорды вдоль дороги: тянет назад на подъёме (проекция на оси машины)
            Road rd = road;
            int i0 = idx;
            int gs = ((G >> 8) * rd.slope[i0]) >> 8;
            int s2h = rd.hs[i0] >> 2, c2h = rd.hc[i0] >> 2, sh2 = sh >> 2, ch2 = ch >> 2;
            int fw = (sh2 * s2h + ch2 * c2h) >> 12;               // cos(курс - дорога)
            int rg = (ch2 * s2h - sh2 * c2h) >> 12;               // проекция на «вправо»
            fx -= ((gs >> 4) * (fw >> 4)) >> 8;
            fy -= ((gs >> 4) * (rg >> 4)) >> 8;
        }
        // ---- воздух ----
        fx -= ((((u >> 8) * (au >> 8)) >> 8) * c.drag) >> 8;
        // ---- проскальзывание ведущих колёс (обороты) ----
        int st = lost <= 0 ? 0 : ((lost >> 4) * (FLARE >> 4)) >> 8;
        if (st > FLARE_MAX) {
            st = FLARE_MAX;
        }
        slip += (st - slip) >> 2;

        // ---- интегрирование (полунеявный Эйлер) ----
        int dudt = fx + (((v >> 6) * (r >> 6)) >> 4);
        int dvdt = fy - (((u >> 6) * (r >> 6)) >> 4);
        u += ((dudt >> 5) * DT) >> 11;
        v += ((dvdt >> 5) * DT) >> 11;
        if (!air) {
            r += ((mz >> 4) * c.yawDt) >> 16;
            if (pm == 2 && u > 3 * ONE) {
                int av = v < 0 ? -v : v;
                if ((v < 0 && r > 0) || (v > 0 && r < 0)) {
                    if (av > ((au * 9) >> 4)) {
                        r -= r >> 2;            // стопор спина: угол не заваливается за ~40 град.
                    } else if (av > ((au * 3) >> 3)) {
                        r -= r >> 3;            // плавно держит дугу заноса
                    }
                }
            }
            if (pm > 0 && !hand && (in & (K_LEFT | K_RIGHT)) == 0) {
                if (pm == 3) {
                    r -= r >> 2;                // «Острая»: сразу фиксирует курс
                } else {
                    r -= r >> 3;                // убирает раскачку-маятник и мягко выравнивает из заноса
                }
            }
        } else {
            r -= r >> 7;                        // в полёте рыскание почти сохраняется
        }
        // тормоз/качение не разгоняют назад: переход через ноль без газа - остановка
        boolean drivingBack = brake && !gasKey && u0 < ONE / 2;
        if (u0 > 0 && u < 0 && !drivingBack) {
            u = 0;
        } else if (u0 < 0 && u > 0 && !gasKey) {
            u = 0;
        }
        if (!air && u < ONE / 2 && u > -ONE / 2 && v < ONE / 2 && v > -ONE / 2) {
            r -= r >> 2;                        // на месте не крутится
        }
        ax = fx;                                // то, что чувствует кузов (без кинематики осей)
        ay = fy;
        hd += (r >> 4) * 3338;                  // r рад/с за 1/50 с в единицах угла (2^32 / 2пи / 50 / 16)
        h0 = hd;
        sh = sn0[h0 >>> 22] + (((sn0[(h0 >>> 22) + 1] - sn0[h0 >>> 22]) * ((h0 >>> 6) & 0xFFFF)) >> 16);
        h1 = h0 + 0x40000000;
        ch = sn0[h1 >>> 22] + (((sn0[(h1 >>> 22) + 1] - sn0[h1 >>> 22]) * ((h1 >>> 6) & 0xFFFF)) >> 16);
        int uu = u >> 4, vv = v >> 4, sh4 = sh >> 4, ch4 = ch >> 4;
        int vx = ((uu * sh4) >> 8) + ((vv * ch4) >> 8);
        int vz = ((uu * ch4) >> 8) - ((vv * sh4) >> 8);
        x += ((vx >> 5) * DT) >> 11;
        z += ((vz >> 5) * DT) >> 11;

        // ---- где теперь ----
        Road rd = road;
        rd.locate(x, z, idx);
        int ni = rd.lIdx;
        lat = rd.lLat;
        int gNew = rd.lH;
        // ---- ограждение: 2D-коллизия твёрдого тела OBB 4 угла (импульс, трение Кулона, разворот) ----
        hit = 0;
        hitImp = 0;
        if (shake > 0) {
            shake--;
        }
        int alat = lat < 0 ? -lat : lat;
        if (alat + c.boundR - c.hw16 > rd.wall) {
            collideWallOBB(rd, ni, sh, ch, vx, vz);
        }
        // ---- высота: земля, полёт, посадка ----
        landing = 0;
        if (air) {
            vy -= GDT;
            y += ((vy >> 5) * DT) >> 11;
            airSteps++;
            if (y <= gNew) {
                int vg = (gNew - ground) * HZ;    // как движется земля под машиной
                landing = vg - vy;
                if (airSteps > maxAir) {
                    maxAir = airSteps;
                }
                y = gNew;
                vy = vg;
                air = false;
                sinkV -= landing / 3;
                if (landing > 7 * ONE) {
                    // жёсткая посадка - потеря скорости
                    int k = ONE - Math.min(ONE / 4, Mth.mul(landing - 7 * ONE, 4000));
                    u = Mth.mul(u, k);
                    v = Mth.mul(v, k);
                }
            }
        } else {
            int vfree = vy - GDT;
            int yfree = y + (((vfree >> 5) * DT) >> 11);
            int vg = (gNew - y) * HZ;
            if (yfree - gNew > AIR_EPS || (yfree > gNew && vfree - vg > AIR_VEL)) {
                air = true;
                airSteps = 1;
                vy = vfree;
                y = yfree;
            } else {
                // Не обрубаем vy на шаге, который лишь краем задел перегиб трамплина:
                // если yfree уже выше земли (но ещё < AIR_EPS), сохраняем vfree до следующего шага.
                vy = yfree > gNew && vfree > vg ? vfree : vg;
                y = gNew;
            }
        }
        ground = gNew;
        idx = ni;
        surf = (lat < 0 ? -lat : lat) <= rd.halfW ? rd.surf[ni] : rd.offSurf;

        // ---- видимое качание кузова (пружина с демпфером, на физику не влияет) ----
        int pt = -(((ax >> 4) * 786) >> 12);       // 0.012 рад на 1 м/с^2, до 0.1
        pt = pt < -6554 ? -6554 : pt > 6554 ? 6554 : pt;
        int rt = -(((ay >> 4) * 655) >> 12);       // крен наружу
        rt = rt < -5243 ? -5243 : rt > 5243 ? 5243 : rt;
        if (air) {
            pt = 3277;                             // в полёте нос чуть опускается
            rt = 0;
        }
        int dampP = pm > 0 ? 22 : 14, dampR = pm > 0 ? 24 : 14;
        pitchV += ((((pt - pitch) * 120 - pitchV * dampP) >> 5) * DT) >> 11;
        pitch += ((pitchV >> 5) * DT) >> 11;
        rollV += ((((rt - roll) * 120 - rollV * dampR) >> 5) * DT) >> 11;
        roll += ((rollV >> 5) * DT) >> 11;
        sinkV += ((((-sink) * 150 - sinkV * 12) >> 5) * DT) >> 11;
        sink += ((sinkV >> 5) * DT) >> 11;
        sink = sink < -ONE / 4 ? -ONE / 4 : sink > ONE / 4 ? ONE / 4 : sink;
    }

    /**
     * 2D-коллизия твёрдого тела OBB (4 угла кузова) с боковым ограждением дороги rd.wall:
     * перенос из CarLab (CarSim) — самый глубоко проникший угол (или усреднение касающихся углов),
     * импульс по нормали с эффективной массой 1 + (r x n)^2 / k^2, трение скольжения Кулона
     * вдоль стены и момент вращения (r x J) / k^2. 100% int 16.16, 0 float, 0 new.
     */
    private void collideWallOBB(Road rd, int ni, int sh, int ch, int vx, int vz) {
        CarSpec c = sp;
        // rd.wall в Road задан как предел центра машины (при параллельном борте -> край кузова на rd.wall + hw16);
        // для всех углов поворота кузова hl*sin + hw*cos >= hw, поэтому |lat| <= rd.wall сохраняется всегда,
        // а при ударе под углом контакт происходит ровно в выступающем угле бампера!
        int wall = rd.wall + c.hw16;
        int rHs = rd.hs[ni], rHc = rd.hc[ni];
        // Полуоси кузова в мире: вперёд (fx, fz), вправо (sx, sz)
        int fx = ((c.hl16 >> 4) * (sh >> 4)) >> 8;
        int fz = ((c.hl16 >> 4) * (ch >> 4)) >> 8;
        int sx = ((c.hw16 >> 4) * (ch >> 4)) >> 8;
        int sz = -(((c.hw16 >> 4) * (sh >> 4)) >> 8);
        // Проекции полуосей на ось поперёк дороги (вправо = (rHc, -rHs))
        int dfLat = (((fx >> 4) * (rHc >> 4)) >> 8) - (((fz >> 4) * (rHs >> 4)) >> 8);
        int dsLat = (((sx >> 4) * (rHc >> 4)) >> 8) - (((sz >> 4) * (rHs >> 4)) >> 8);
        int sgn = lat >= 0 ? 1 : -1;
        int lat0 = lat + dfLat + dsLat; // перед-право
        int lat1 = lat + dfLat - dsLat; // перед-лево
        int lat2 = lat - dfLat - dsLat; // зад-лево
        int lat3 = lat - dfLat + dsLat; // зад-право
        int p0 = sgn > 0 ? lat0 - wall : -lat0 - wall;
        int p1 = sgn > 0 ? lat1 - wall : -lat1 - wall;
        int p2 = sgn > 0 ? lat2 - wall : -lat2 - wall;
        int p3 = sgn > 0 ? lat3 - wall : -lat3 - wall;
        int maxPen = p0;
        if (p1 > maxPen) {
            maxPen = p1;
        }
        if (p2 > maxPen) {
            maxPen = p2;
        }
        if (p3 > maxPen) {
            maxPen = p3;
        }
        if (maxPen <= 0) {
            return;
        }
        // Объединяем углы в пределах 5 см от maxPen в единый контакт (manifold без двойного отскока)
        int thr = maxPen > 3277 ? maxPen - 3277 : 0;
        int sumRx = 0, sumRz = 0, cnt = 0;
        if (p0 > thr) { sumRx += fx + sx; sumRz += fz + sz; cnt++; }
        if (p1 > thr) { sumRx += fx - sx; sumRz += fz - sz; cnt++; }
        if (p2 > thr) { sumRx += -fx - sx; sumRz += -fz - sz; cnt++; }
        if (p3 > thr) { sumRx += -fx + sx; sumRz += -fz + sz; cnt++; }
        int rx = cnt > 1 ? sumRx / cnt : sumRx;
        int rz = cnt > 1 ? sumRz / cnt : sumRz;

        // Нормаль внутрь дороги от ограждения
        int nx = -rHc * sgn, nz = rHs * sgn;
        // Плавное выталкивание (slop = 1 см как в CarSim, центр гарантированно в пределах rd.wall)
        int corr = maxPen > 655 ? (maxPen * 9) / 10 : maxPen;
        int alat = lat < 0 ? -lat : lat;
        if (alat - corr > rd.wall) {
            corr = alat - rd.wall;
        }
        x += Mth.mul(nx, corr);
        z += Mth.mul(nz, corr);
        lat -= sgn * corr;

        // Скорость точки контакта v_p = v + omega x r (+r вправо: dvx = +r*rz, dvz = -r*rx)
        int vpx = vx + Mth.mul(r, rz);
        int vpz = vz - Mth.mul(r, rx);
        int vn = Mth.mul(vpx, nx) + Mth.mul(vpz, nz);
        if (vn >= 0) {
            return;
        }

        // Импульс по нормали: эффективная масса 1 + (r x n)^2 / k^2, глухой удар (e = 0.05)
        int rn = Mth.mul(rz, nx) - Mth.mul(rx, nz);
        int denom = ONE + Mth.mul(Mth.mul(rn, rn), c.invK2);
        int e = -vn < (ONE * 3) / 2 ? 0 : (ONE * 5) / 100;
        int jn = Mth.div(-Mth.mul(ONE + e, vn), denom);

        // Трение скольжения Кулона вдоль ограждения (t = (-nz, nx), mu = 0.24)
        int tx = -nz, tz = nx;
        int vt = Mth.mul(vpx, tx) + Mth.mul(vpz, tz);
        int rt = Mth.mul(rz, tx) - Mth.mul(rx, tz);
        int denomT = ONE + Mth.mul(Mth.mul(rt, rt), c.invK2);
        int jt = Mth.div(-vt, denomT);
        int maxJt = (jn * 24) / 100;
        jt = Mth.clamp(jt, -maxJt, maxJt);

        // Линейный и угловой импульс J = jn*n + jt*t, dr = (r x J) / k^2
        int jx = Mth.mul(nx, jn) + Mth.mul(tx, jt);
        int jz = Mth.mul(nz, jn) + Mth.mul(tz, jt);
        vx += jx;
        vz += jz;
        int torque = Mth.mul(rz, jx) - Mth.mul(rx, jz);
        r += Mth.mul(torque, c.invK2);
        r = Mth.clamp(r, -8 * ONE, 8 * ONE);
        u = Mth.mul(vx, sh) + Mth.mul(vz, ch);
        v = Mth.mul(vx, ch) - Mth.mul(vz, sh);

        // Телеметрия удара и встряска камеры
        hit = jn;
        hitImp = jn;
        hitX = x + rx;
        hitZ = z + rz;
        if (jn > ONE / 3) {
            int shNew = Math.min(14, 3 + (jn >> 15));
            if (shNew > shake) {
                shake = shNew;
            }
        }
    }

    /** Сколько продольной силы ось передаст через свой дифференциал (с дозировкой газа). */
    private static int cap(int n, int t, int diff, int tbr) {
        int nin = ((n >> 4) * ((ONE / 2 - t) >> 4)) >> 8;
        int cin = ((nin >> 4) * (DOSE >> 4)) >> 8, cout = (((n - nin) >> 4) * (DOSE >> 4)) >> 8;
        if (diff == CarSpec.OPEN) {
            return cin * 2;
        }
        if (diff == CarSpec.LSD) {
            int l = (cin * tbr) >> 8;
            return cin + (l < cout ? l : cout);
        }
        return cin + cout;
    }

    /**
     * Ведущая ось с тягой dd > 0. Колёса: внутреннее (нагрузка n (1/2 - t)) и внешнее. Каждое
     * передаёт не больше 0.8 своего предела. Свободный дифференциал даёт обоим колёсам одинаковый
     * момент - внутреннее (разгруженное в повороте) буксует, и ось теряет тягу; самоблок даёт
     * внешнему до tbr раз больше; блокированный - сколько примет. Боковая сила каждого колеса - по
     * его кругу трения; буксующее колесо теряет ещё (до 40% при двойном излишке). Ответ - в oFx,
     * oAvail, oSpin.
     */
    private void axle(int n, int t, int dd, int diff, int tbr) {
        int nin = ((n >> 4) * ((ONE / 2 - t) >> 4)) >> 8;
        int nout = n - nin;
        int cin = ((nin >> 4) * (DOSE >> 4)) >> 8, cout = ((nout >> 4) * (DOSE >> 4)) >> 8;
        int h = dd >> 1;
        int fin = h < cin ? h : cin;
        int want = dd - fin;
        if (diff == CarSpec.OPEN) {
            if (want > fin) {
                want = fin;                      // поровну: внешнее не получит больше внутреннего
            }
        } else if (diff == CarSpec.LSD) {
            int l = (fin * tbr) >> 8;
            if (want > l) {
                want = l;
            }
        }
        int fout = want < cout ? want : cout;
        oFx = fin + fout;
        oSpin = dd > oFx;
        int ain = circle(nin, fin), aout = circle(nout, fout);
        if (h > cin && cin > 0) {
            int e = ((h - cin) << 8) / cin;
            ain -= (((ain >> 8) * (e > 256 ? 256 : e)) * SPIN_LOSS) >> 8;
        }
        if (want > cout && cout > 0) {
            int e = ((want - cout) << 8) / cout;
            aout -= (((aout >> 8) * (e > 256 ? 256 : e)) * SPIN_LOSS) >> 8;
        }
        oAvail = ain + aout;
    }

    /** Боковой предел колеса (оси) с нагрузкой n, когда продольная сила f: n sqrt(1 - (f/n)^2). */
    private int circle(int n, int f) {
        if (n <= 0) {
            return 0;
        }
        int af = f < 0 ? -f : f;
        if (af >= n) {
            return ((n >> 4) * (cSlideLat >> 4)) >> 8;     // скользит продольно - остаётся немного
        }
        return ((n >> 4) * (SQ[(af << 8) / n] >> 4)) >> 8;
    }

    /**
     * Боковая сила шины по углу увода al (16.16 рад, тангенс): до пика - парабола x(2-x),
     * за пиком у передней оси спад до доли slide к трём пикам (перегруженный перед скользит -
     * машина «плывёт» наружу, это устойчиво). Задняя ось держит полную силу до трёх пиков и
     * только потом плавно спадает к slide к шести: иначе долгий руль на скорости кончался бы
     * разворотом. Зад отпускают круг трения (газ, тормоз) и ручник. Сила против увода и не
     * больше той, что гасит боковую скорость оси vl за шаг (иначе на малой скорости шина дрожит).
     * inv = 2^26 / пик; a8 = 8 пиков; oms = 1 - slide.
     */
    static int lateral(int al, int avail, int inv, int a8, int oms, int vl, boolean rear, int limMul) {
        int a = al < 0 ? -al : al;
        if (a > a8) {
            a = a8;
        }
        int xq = (a * inv) >> 10;                // доля пика 16.16, до 8
        int k;
        if (xq <= ONE) {
            k = ((xq >> 1) * ((2 * ONE - xq) >> 1)) >> 14;
        } else if (!rear) {
            k = xq < 3 * ONE ? ONE - ((oms * ((xq - ONE) >> 1)) >> 16) : ONE - oms;
        } else if (xq <= 3 * ONE) {
            k = ONE;
        } else {
            k = xq < 6 * ONE ? ONE - ((((oms * ((xq - 3 * ONE) >> 2)) >> 14) * 21845) >> 16) : ONE - oms;
        }
        int f = ((avail >> 4) * (k >> 4)) >> 8;
        int lim = (vl < 0 ? -vl : vl) * limMul;
        if (f > lim) {
            f = lim;
        }
        return al > 0 ? -f : f;
    }

    // ---------------- снимок состояния ----------------

    /** Числа состояния физики (для отпечатка самопроверки и тестов повторяемости). */
    public int[] state() {
        return new int[] {x, z, y, vy, hd, u, v, r, steer, gas, ax, ay, idx, lat, surf, air ? 1 : 0, maxAir, gear,
            rpm, shift, slip, pitch, roll, sink};
    }
}
