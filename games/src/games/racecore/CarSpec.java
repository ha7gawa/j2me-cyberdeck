package games.racecore;

/**
 * Паспорт машины: кузов, привод, мотор с коробкой, тормоза, вид. Задаётся в понятных единицах
 * (мм, проценты, об/мин), а в конструкторе один раз пересчитывается в числа 16.16, готовые для
 * шага физики (на шаге - только умножения и сдвиги int, без деления и без long).
 *
 * Все силы удельные - на килограмм массы (м/с^2): масса в уравнениях сокращается.
 */
public final class CarSpec {
    /** Привод: передний, задний, полный. */
    public static final int FWD = 0, RWD = 1, AWD = 2;
    /** Дифференциал оси: свободный, самоблок (по отношению моментов TBR), блокированный. */
    public static final int OPEN = 0, LSD = 1, LOCKED = 2;
    private static final int ONE = Mth.ONE;

    public final String name, kind;
    public final int drive;

    // ---- кузов ----
    /** От центра масс до передней и задней оси (м 16.16) и они же в 8.8 (для умножений int). */
    public final int a, b, a8, b8;
    /** Доля веса на передней оси в покое: b / L. */
    public final int wf0;
    /** Продольный перенос веса: h / (g L), доля на 1 м/с^2. */
    public final int xfer;
    /** Приращение рыскания за шаг на 1 м/с^2 момента: DT / k^2, где k^2 = Iz / m, в 2^-20. */
    public final int yawDt;
    /** Обратный квадрат радиуса инерции: 1 / k^2 (м^-2, 16.16) для импульсов OBB-коллизии. */
    public final int invK2;
    /** Поперечный перенос нагрузки внутреннего колеса: доля нагрузки оси на 1 м/с^2 (перед, зад). */
    public final int ltF, ltR;
    /** Задние шины: пик увода (доля переднего) и сцепление (доля). */
    public final int rearPeak, rearGrip;
    /** Сопротивление воздуха: k в k u^2. */
    public final int drag;

    // ---- мотор и коробка ----
    /** Момент по оборотам: доля пика в точках 0, 1024, 2048, ... об/мин (16.16). */
    public final int[] torque;
    /** Отсечка, обороты трогания (сцепление проскальзывает), переключение вверх и вниз. */
    public final int red, launch, up, down, downTo, coastUp;
    /** Передачи: сила на колёсах при пике момента (м/с^2), обороты на 1 м/с, торможение мотором. */
    public final int[] gearF, gearRpm, gearEb;
    /** Шагов без тяги при переключении; 2^26 / отсечка (доля оборотов без деления на шаге). */
    public final int shiftSteps, invRed;

    // ---- трансмиссия ----
    /** Доля тяги на передней оси (центральный дифференциал) и доля излишка, которую он перебрасывает. */
    public final int split, transfer;
    /** Дифференциалы осей и отношение моментов самоблока (8.8: 2.5 - это 640). */
    public final int diffF, diffR, tbrF, tbrR;

    // ---- тормоза ----
    /** Тормоз всего и доля спереди; он же по осям (перед, зад) - м/с^2. */
    public final int brake, brakeF, brakeOnF, brakeOnR;

    // ---- вид ----
    /** Коробки модели (ду = 1/32 м: x0, x1, y0, y1, z0, z1, цвет), не пересекаются. */
    public final int[][] model;
    /** Номер коробки кабины (верх сужен) и сужение: с боков, сзади, спереди. */
    public final int cab, cabIn, cabBack, cabFront;
    /** Цвета: кузов, стёкла, отделка, колёса. */
    public final int[] colors;
    /** Правый задний фонарь: z, x0, x1, y0, y1 (ду), левый - зеркально. */
    public final int[] lamp;
    /** Полудлина и полуширина модели (ду) - для глубины машины в кадре. */
    public final int hl, hw;
    /** Полудлина, полуширина и описанный радиус кузова (м 16.16) - для OBB-коллизий. */
    public final int hl16, hw16, boundR;

    // ---- добавки для городской гонки (у «Ралли» - значения по умолчанию, физика и картинка те же) ----
    /** Сцепление шин машины: доля сцепления покрытия (16.16; ONE - как есть). Тюнинг шин и подвески. */
    public int grip = ONE;
    /**
     * Наклейки на кузов (рисунок в коде): каждая - {коробка, плоскость, цвет, n, координаты пар...}.
     * Плоскость: 0 - верх коробки (пары x, z), 1 - левый бок, 2 - правый бок (пары z, y). Цвет -1 -
     * decalCol. Рисуются сразу после своей коробки и только если её грань видна. null - без наклеек.
     */
    public int[][] decal;
    public int decalCol;
    /** Передние фары: z, x0, x1, y0, y1 правой (ду), левая - зеркально; null - без фар. */
    public int[] head;
    /** Контроль тяги: ведущая ось получает не больше силы, чем передаст (без пробуксовки). */
    public boolean tc;

    /**
     * @param dims a, b, высота центра масс, колея (мм), k^2 (см^2... в сотых м^2), доля жёсткости
     *     стабилизаторов спереди (%), задние шины: пик (%), сцепление (%), сопротивление воздуха (1e-5)
     * @param engine отсечка, обороты трогания, сила на 1-й при пике (сотые м/с^2), об/мин на 1 м/с
     *     на 1-й, торможение мотором на 1-й у отсечки (сотые м/с^2), переключение (шагов)
     * @param curve момент в % пика при 0, 1024, 2048, ... об/мин (10 точек)
     * @param ratios передаточные числа в % от первой (первая - 100)
     * @param trans привод, доля вперёд (%), переброс излишка (%), дифференциал перед, его TBR (x10),
     *     зад, его TBR (x10)
     * @param brakes тормоза (десятые м/с^2), доля спереди (%)
     */
    public CarSpec(String name, String kind, int[] dims, int[] engine, int[] curve, int[] ratios, int[] trans,
            int[] brakes, int[][] model, int[] cabShape, int[] colors, int[] lamp) {
        this.name = name;
        this.kind = kind;
        a = (int) ((long) dims[0] * ONE / 1000);
        b = (int) ((long) dims[1] * ONE / 1000);
        a8 = a >> 8;
        b8 = b >> 8;
        int l = dims[0] + dims[1];
        wf0 = (int) ((long) dims[1] * ONE / l);
        // h / (g L): h, L в мм, g = 9.81
        xfer = (int) ((long) dims[2] * ONE * 100 / (981L * l));
        // DT / k^2 в 2^-20: DT = 1/50
        yawDt = (int) ((1L << 20) * 100 / (50L * dims[4]));
        invK2 = (int) ((long) ONE * 100 / dims[4]);
        // поперечный перенос: h / (g колея) на 1 м/с^2 - доля всего веса; часть на ось - по
        // жёсткости, в долю нагрузки оси - делить на долю веса оси
        long lt = (long) dims[2] * ONE * 100 / (981L * dims[3]);
        ltF = (int) (lt * dims[5] / 100 * ONE / wf0);
        ltR = (int) (lt * (100 - dims[5]) / 100 * ONE / (ONE - wf0));
        rearPeak = dims[6] * ONE / 100;
        rearGrip = dims[7] * ONE / 100;
        drag = (int) ((long) dims[8] * ONE / 100000);
        red = engine[0];
        launch = engine[1];
        up = red - 250;
        // вниз - когда обороты упали до половины, и только если на низшей будет не больше 85% от
        // точки переключения вверх: иначе сразу после переключения вверх коробка возвращалась бы назад
        down = red / 2;
        downTo = up * 85 / 100;
        coastUp = red * 3 / 4;
        shiftSteps = engine[5];
        invRed = (1 << 26) / red;
        torque = new int[curve.length + 1];
        for (int i = 0; i < curve.length; i++) {
            torque[i] = curve[i] * ONE / 100;
        }
        torque[curve.length] = 0;
        int ng = ratios.length;
        gearF = new int[ng];
        gearRpm = new int[ng];
        gearEb = new int[ng];
        for (int g = 0; g < ng; g++) {
            gearF[g] = (int) ((long) engine[2] * ratios[g] * ONE / 10000);
            gearRpm[g] = engine[3] * ratios[g] / 100;
            gearEb[g] = (int) ((long) engine[4] * ratios[g] * ONE / 10000);
        }
        drive = trans[0];
        split = drive == FWD ? ONE : drive == RWD ? 0 : trans[1] * ONE / 100;
        transfer = trans[2] * ONE / 100;
        diffF = trans[3];
        tbrF = trans[4] * 256 / 10;
        diffR = trans[5];
        tbrR = trans[6] * 256 / 10;
        brake = brakes[0] * ONE / 10;
        brakeF = brakes[1] * ONE / 100;
        brakeOnF = (int) ((long) brake * brakeF >> 16);
        brakeOnR = brake - brakeOnF;
        this.model = model;
        cab = cabShape[0];
        cabIn = cabShape[1];
        cabBack = cabShape[2];
        cabFront = cabShape[3];
        this.colors = colors;
        this.lamp = lamp;
        int ml = 0, mw = 0;
        for (int i = 0; i < model.length; i++) {
            ml = Math.max(ml, Math.max(-model[i][4], model[i][5]));
            mw = Math.max(mw, Math.max(-model[i][0], model[i][1]));
        }
        hl = ml + 1;
        hw = mw + 1;
        hl16 = ml << 11;
        hw16 = mw << 11;
        boundR = Mth.len(hl16, hw16);
    }

    /** Число передач. */
    public int gears() {
        return gearF.length;
    }

    /** Название привода по-русски (для экрана выбора). */
    public String driveName() {
        return drive == FWD ? "передний привод" : drive == RWD ? "задний привод" : "полный привод";
    }
}
