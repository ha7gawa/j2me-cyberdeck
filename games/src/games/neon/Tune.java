package games.neon;

import games.racecore.CarSpec;
import games.racecore.Mth;
import games.racecore.Surf;
import games.racecore.Vehicle;

/**
 * Машины «Неонграда» и тюнинг. Три свои машины (ни на что не похожие):
 *   «Комета»  - лёгкий хэтчбек, передний привод: дешёвая, послушная, на газу сносит передом;
 *   «Пульсар» - купе, задний привод с самоблоком: для дрифта, газом выносит зад;
 *   «Тайфун»  - седан, полный привод: тяга и разгон лучше всех, дорогой.
 * Детали меняют паспорт машины (CarSpec ядра) - то есть саму физику:
 *   мотор      - сила на колёсах +9% за уровень и отсечка +150 об/мин;
 *   турбина    - момент на высоких оборотах (+5..13% за уровень выше 4000 об/мин);
 *   нитро      - баллоны (2/3/4 на заезд по 2 с) и сила впрыска 3.0..4.0 м/с^2;
 *   шины       - уличные, спорт (+7% сцепления), гоночные (+14%), дрифт (зад скользит раньше);
 *   подвеска   - ниже центр масс (-8%), быстрее руль (k^2 -6%), +2.5% сцепления за уровень;
 *   облегчение - масса -6% за уровень: сила, тормоза и воздух на килограмм больше;
 *   привод     - переделка (дорогая, поздняя): «Комета» и «Пульсар» - на полный, «Тайфун» - на задний.
 * Замеры для гаража (0-100, предельная скорость, сцепление) считает та же физика (Perf).
 */
final class Tune {
    static final int KOMETA = 0, PULSAR = 1, TAIFUN = 2, NC = 3;
    static final String[] NAME = {"Комета", "Пульсар", "Тайфун"};
    static final String[] KIND = {"хэтчбек", "купе", "седан"};
    static final int[] PRICE = {0, 7000, 16000};

    static final int P_ENGINE = 0, P_TURBO = 1, P_NITRO = 2, P_TYRES = 3, P_SUSP = 4, P_WEIGHT = 5, P_DRIVE = 6, NP = 7;
    static final String[] PART = {"Мотор", "Турбина", "Нитро", "Шины", "Подвеска", "Облегчение", "Привод"};
    static final int[] MAXLV = {3, 3, 3, 3, 3, 3, 1};
    static final String[] TYRES = {"уличные", "спорт", "гоночные", "дрифт"};
    /** Цена уровня детали (уровень 1..3) для «Кометы»; дороже машина - дороже детали. */
    private static final int[][] COST = {
        {0, 900, 2000, 4200}, {0, 1000, 2400, 5000}, {0, 700, 1500, 2600}, {0, 800, 2000, 1200},
        {0, 700, 1600, 3200}, {0, 600, 1500, 3000}, {0, 9000, 0, 0},
    };
    private static final int[] CAR_K = {100, 125, 150};

    static int cost(int car, int part, int lv) {
        return COST[part][lv] * CAR_K[car] / 100;
    }

    // ---------------- окраска ----------------
    static final int[] BODY = {0xD4D6DC, 0x26262C, 0xC81E28, 0x1E50C8, 0xF0C020, 0x20B060, 0xE86018, 0x8A2BD0};
    static final String[] BODY_N = {"серебро", "чёрный", "красный", "синий", "жёлтый", "зелёный", "оранжевый", "фиолет"};
    static final int[] RIMS = {0x1E1E22, 0xB8BCC4, 0xD8A830, 0x30E0FF};
    static final String[] RIMS_N = {"чёрные", "серебро", "золото", "неон"};
    static final int[] GLOW = {0, 0x9030FF, 0x30D0FF, 0xFF2090, 0x40FF60, 0xFF5020};
    static final String[] GLOW_N = {"нет", "фиолет", "голубой", "розовый", "зелёный", "красный"};
    static final String[] DECAL_N = {"нет", "полосы", "молния", "клетка", "пламя"};
    static final int[] DECAL_C = {0xF4F4F4, 0x18181C, 0xFF3CC8, 0x30F0FF, 0xFFE040, 0xFF4040};
    static final String[] DECAL_CN = {"белый", "чёрный", "розовый", "голубой", "жёлтый", "красный"};
    /** Пункты окраски: кузов, диски, подсветка днища, рисунок, цвет рисунка. */
    static final int C_BODY = 0, C_RIMS = 1, C_GLOW = 2, C_DECAL = 3, C_DCOL = 4, NCOL = 5;
    static final int[] NCHOICE = {BODY.length, RIMS.length, GLOW.length, DECAL_N.length, DECAL_C.length};

    private Tune() {
    }

    // ---------------- паспорта ----------------

    /** Кузов: a, b, h, колея (мм), k^2 (сотые м^2), стабилизаторы %, зад: пик %, сцепление %, воздух. */
    private static final int[][] DIMS = {
        {950, 1450, 500, 1460, 140, 60, 84, 106, 46},
        {1250, 1350, 480, 1520, 165, 58, 84, 103, 40},
        {1200, 1400, 520, 1540, 160, 55, 82, 106, 42},
    };
    /** Мотор: отсечка, трогание, сила на 1-й (сотые м/с^2), об/мин на 1 м/с, торможение мотором, переключение. */
    private static final int[][] ENGINE = {
        {7000, 3000, 780, 420, 70, 8},
        {7400, 3000, 880, 400, 60, 8},
        {7200, 3800, 960, 410, 60, 7},
    };
    private static final int[][] CURVE = {
        {30, 55, 72, 86, 95, 100, 98, 92, 80, 55},
        {35, 58, 76, 88, 97, 100, 100, 95, 86, 62},
        {28, 48, 68, 84, 95, 100, 100, 96, 86, 64},
    };
    /** Прибавка турбины к моменту по точкам кривой (% за уровень). */
    private static final int[] TURBO = {0, 0, 0, 2, 5, 9, 12, 13, 13, 12};
    private static final int[][] RATIOS = {
        {100, 62, 45, 35, 28},
        {100, 64, 47, 37, 30, 25},
        {100, 64, 48, 38, 31, 26},
    };
    private static final int[][] TRANS = {
        {CarSpec.FWD, 100, 0, CarSpec.OPEN, 10, CarSpec.OPEN, 10},
        {CarSpec.RWD, 0, 0, CarSpec.OPEN, 10, CarSpec.LSD, 25},
        {CarSpec.AWD, 35, 20, CarSpec.OPEN, 10, CarSpec.LSD, 20},
    };
    /** Переделка привода: «Комета» - полный 40:60, «Пульсар» - полный 30:70, «Тайфун» - задний с самоблоком. */
    private static final int[][] TRANS2 = {
        {CarSpec.AWD, 40, 20, CarSpec.OPEN, 10, CarSpec.LSD, 18},
        {CarSpec.AWD, 30, 20, CarSpec.OPEN, 10, CarSpec.LSD, 25},
        {CarSpec.RWD, 0, 0, CarSpec.OPEN, 10, CarSpec.LSD, 25},
    };
    private static final int[][] BRAKES = {{95, 72}, {98, 68}, {100, 70}};

    /** Модели (ду = 1/32 м): колёса, кузов, кабина, (крыло); 3 - цвет колёс (диски), 2 - отделка. */
    private static final int[][][] MODEL = {
        {
            {-29, -23, 0, 19, -45, -27, 3}, {23, 29, 0, 19, -45, -27, 3},
            {-29, -23, 0, 19, 24, 42, 3}, {23, 29, 0, 19, 24, 42, 3},
            {-23, 23, 6, 23, -60, 58, 0},
            {-22, 22, 23, 44, -52, 16, 1},
        },
        {
            {-32, -26, 0, 19, -58, -38, 3}, {26, 32, 0, 19, -58, -38, 3},
            {-32, -26, 0, 19, 34, 54, 3}, {26, 32, 0, 19, 34, 54, 3},
            {-26, 26, 5, 19, -72, 72, 0},
            {-24, 24, 19, 33, -40, 14, 1},
            {-26, 26, 26, 28, -72, -62, 2},
        },
        {
            {-31, -25, 0, 20, -56, -36, 3}, {25, 31, 0, 20, -56, -36, 3},
            {-31, -25, 0, 20, 36, 56, 3}, {25, 31, 0, 20, 36, 56, 3},
            {-26, 26, 7, 23, -72, 72, 0},
            {-24, 24, 23, 42, -38, 22, 1},
        },
    };
    private static final int[][] CAB = {{5, 4, 4, 16}, {5, 5, 14, 16}, {4, 5, 14, 18}};
    private static final int[][] LAMP = {{-61, 12, 20, 15, 21}, {-73, 15, 24, 12, 17}, {-73, 14, 23, 14, 20}};
    private static final int[][] HEAD = {{59, 12, 20, 14, 19}, {73, 15, 23, 12, 16}, {73, 14, 22, 14, 19}};

    /**
     * Паспорт машины car с деталями lv[NP] и окраской col[NCOL]. Создаётся в гараже и перед
     * заездом (не в кадре).
     */
    static CarSpec spec(int car, int[] lv, int[] col) {
        int[] dims = copy(DIMS[car]);
        int[] eng = copy(ENGINE[car]);
        int[] curve = copy(CURVE[car]);
        int[] brakes = copy(BRAKES[car]);
        int e = lv[P_ENGINE], tb = lv[P_TURBO], su = lv[P_SUSP], w = lv[P_WEIGHT], ty = lv[P_TYRES];
        // мотор
        eng[2] = eng[2] * (100 + 9 * e) / 100;
        eng[0] += 150 * e;
        // турбина: момент выше 4000 об/мин
        for (int i = 0; i < curve.length; i++) {
            curve[i] = curve[i] * (100 + TURBO[i] * tb) / 100;
        }
        // облегчение: масса m = 1 - 0.06 w - сила, торможение мотором и тормоза на кг больше, воздух тоже
        int m = 100 - 6 * w;
        eng[2] = eng[2] * 100 / m;
        eng[4] = eng[4] * 100 / m;
        dims[8] = dims[8] * 100 / m;
        brakes[0] = brakes[0] * 100 / m;
        // подвеска: ниже центр масс, меньше k^2
        dims[2] = dims[2] * (100 - 8 * su) / 100;
        dims[4] = dims[4] * (100 - 6 * su) / 100;
        // шины «дрифт»: задние отпускают раньше и держат слабее
        if (ty == 3) {
            dims[6] = dims[6] * 85 / 100;
            dims[7] = dims[7] * 95 / 100;
        }
        int[] trans = lv[P_DRIVE] > 0 ? TRANS2[car] : TRANS[car];
        int[] colors = {BODY[col[C_BODY]], 0x1C2638, 0x2A2A2E, RIMS[col[C_RIMS]]};
        CarSpec s = new CarSpec(NAME[car], KIND[car], dims, eng, curve, RATIOS[car], trans, brakes, MODEL[car],
            CAB[car], colors, LAMP[car]);
        int g = ty == 1 ? 107 : ty == 2 ? 114 : ty == 3 ? 102 : 100;
        g = g * (1000 + 25 * su) / 1000;
        s.grip = g * Mth.ONE / 100;
        s.head = HEAD[car];
        s.tc = ty != 3;          // дрифтовые шины - контроль тяги выключен (зад выносит газом)
        if (col[C_DECAL] > 0) {
            s.decal = decals(car, col[C_DECAL]);
            s.decalCol = DECAL_C[col[C_DCOL]];
        }
        return s;
    }

    private static int[] copy(int[] a) {
        int[] r = new int[a.length];
        System.arraycopy(a, 0, r, 0, a.length);
        return r;
    }

    /** Нитро: баллонов на заезд и сила впрыска (м/с^2 16.16) по уровню. */
    static final int[] BOTTLES = {0, 2, 3, 4};
    static final int[] NITRO_A = {0, 3 * Mth.ONE, 3 * Mth.ONE + Mth.ONE / 2, 4 * Mth.ONE};

    /**
     * Рисунки на кузове из размеров модели: полосы (по капоту, крыше, багажнику), молния (по бокам),
     * клетка (на капоте), пламя (по бокам от передних колёс назад). Многоугольники выпуклые.
     */
    static int[][] decals(int car, int kind) {
        int[][] md = MODEL[car];
        int[] body = md[4], cab = md[5];
        int[] cs = CAB[car];
        int top = body[3];
        int zf = body[5] - 2, zb = body[4] + 2, cz0 = cab[4], cz1 = cab[5];
        int yb = body[2] + 2, yt = body[3] - 2, ym = (yb + yt) / 2;
        switch (kind) {
            case 1: {
                int ax = 3, bx = 7;
                int rz0 = cz0 + cs[2] + 1, rz1 = cz1 - cs[3] - 1;
                return new int[][] {
                    {4, 0, -1, 4, -bx, cz1, -ax, cz1, -ax, zf, -bx, zf},
                    {4, 0, -1, 4, ax, cz1, bx, cz1, bx, zf, ax, zf},
                    {4, 0, -1, 4, -bx, zb, -ax, zb, -ax, cz0, -bx, cz0},
                    {4, 0, -1, 4, ax, zb, bx, zb, bx, cz0, ax, cz0},
                    {5, 0, -1, 4, -bx, rz0, -ax, rz0, -ax, rz1, -bx, rz1},
                    {5, 0, -1, 4, ax, rz0, bx, rz0, bx, rz1, ax, rz1},
                };
            }
            case 2: {
                // молния: три косых куска от передней части к задней
                int l = zf - zb;
                int z1 = zf - l / 6, z2 = zf - l / 2, z3 = zb + l / 6;
                int[][] r = new int[6][];
                for (int s = 0; s < 2; s++) {
                    int pl = 1 + s;
                    r[s * 3] = new int[] {4, pl, -1, 4, z1, yt, z1 - 10, yt, z2 + 4, ym - 1, z2 + 14, ym - 1};
                    r[s * 3 + 1] = new int[] {4, pl, -1, 4, z2 + 14, ym + 1, z2 + 4, ym + 1, z2 - 4, ym - 2, z2 + 6, ym - 2};
                    r[s * 3 + 2] = new int[] {4, pl, -1, 4, z2 + 6, ym, z2 - 4, ym, z3 - 2, yb, z3 + 8, yb};
                }
                return r;
            }
            case 3: {
                // клетка на капоте: 2 ряда по 4, через одну
                int x0 = body[0] + 3, x1 = body[1] - 3, za = cz1 + 2, zz = zf;
                int[][] r = new int[4][];
                int k = 0;
                for (int row = 0; row < 2; row++) {
                    for (int c = 0; c < 4; c++) {
                        if (((row + c) & 1) != 0) {
                            continue;
                        }
                        int ax = x0 + (x1 - x0) * c / 4, bx = x0 + (x1 - x0) * (c + 1) / 4;
                        int az = za + (zz - za) * row / 2, bz = za + (zz - za) * (row + 1) / 2;
                        r[k++] = new int[] {4, 0, -1, 4, ax, az, bx, az, bx, bz, ax, bz};
                    }
                }
                return r;
            }
            default: {
                // пламя: три языка от передней арки назад
                int z0 = md[2][4] - 2;
                int l = z0 - zb;
                int[][] r = new int[6][];
                for (int s = 0; s < 2; s++) {
                    int pl = 1 + s;
                    r[s * 3] = new int[] {4, pl, -1, 3, z0, yt, z0, ym + 1, z0 - l * 3 / 4, yt - 1};
                    r[s * 3 + 1] = new int[] {4, pl, -1, 3, z0, ym + 2, z0, ym - 2, z0 - l, ym};
                    r[s * 3 + 2] = new int[] {4, pl, -1, 3, z0, ym - 1, z0, yb, z0 - l / 2, yb + 1};
                }
                return r;
            }
        }
    }

    // ---------------- замеры (Perf) ----------------

    /**
     * Разгон 0-100 км/ч в шагах (1/50 с) на прямой: газ в пол, автомат. До 25 с; не разогнался - 0.
     * На телефоне ~0.15 мс шаг: замер ~80-120 мс, только в гараже.
     */
    static int a100(CarSpec s, City strip) {
        return accel(s, strip)[0];
    }

    /**
     * Разгон 0-100 и 0-160 км/ч (шагов) одним заездом. 0-100 у мощных машин упирается в сцепление
     * (шины, привод), 0-160 - в мотор (мотор, турбина, облегчение). Не успел за 40 с - 0.
     */
    static int[] accel(CarSpec s, City strip) {
        Vehicle v = new Vehicle(s, strip);
        int i = strip.start;
        v.placeAt(strip.px[i], strip.pz[i], strip.hd[i], i);
        int[] r = new int[2];
        int u100 = 27 * Mth.ONE + Mth.ONE * 7778 / 10000, u160 = 44 * Mth.ONE + Mth.ONE * 4444 / 10000;
        for (int k = 1; k <= 40 * Vehicle.HZ; k++) {
            v.step(Vehicle.K_GAS);
            if (r[0] == 0 && v.u >= u100) {
                r[0] = k;
            }
            if (v.u >= u160) {
                r[1] = k;
                break;
            }
        }
        return r;
    }

    /**
     * Предельная скорость (км/ч) по формулам шага: на какой передаче мотор (до отсечки) ещё
     * перетягивает воздух и качение. Без нитро. Проверка - долгий разгон в PhysicsTest.
     */
    static int top(CarSpec s) {
        int roll = Mth.mul(Surf.ROLL[Surf.ASPHALT], Vehicle.G);
        int best = 0;
        for (int u10 = 100; u10 <= 900; u10 += 2) {     // десятые м/с
            int u = u10 * Mth.ONE / 10;
            int au = u;
            int res = roll + ((((u >> 8) * (au >> 8)) >> 8) * s.drag >> 8);
            boolean ok = false;
            for (int g = 0; g < s.gears() && !ok; g++) {
                int eng = ((au >> 6) * s.gearRpm[g]) >> 10;
                if (eng >= s.red || eng < 1000) {
                    continue;
                }
                int i = eng >> 10, f = eng & 1023;
                int t = s.torque[i] + (((s.torque[i + 1] - s.torque[i]) * f) >> 10);
                int d = ((t >> 4) * (s.gearF[g] >> 4)) >> 8;
                ok = d > res;
            }
            if (ok) {
                best = u10;
            }
        }
        return best * 36 / 100;
    }

    /** Предельное поперечное ускорение на асфальте (сотые g): сцепление покрытия * шины машины. */
    static int gripG(CarSpec s) {
        return (int) ((long) Surf.MU[Surf.ASPHALT] * s.grip * 100 >> 32);
    }
}
