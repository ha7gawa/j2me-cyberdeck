package games.racecore;

/**
 * Дорога-коридор для физики машины: ось дороги точками через STEP метров, у каждой точки -
 * положение, высота, курс и покрытие, между точками - хорды (направление и уклон). Машина
 * ищет себя на оси (смещение от оси, высота земли, покрытие), а дальше «ограждения» не уезжает.
 * Годится и для спецучастка, и для городской улицы: этапы, предметы и отсечки - у наследника.
 *
 * Мир: x - на восток, z - на север, y - вверх; курс 0 - на север, растёт по часовой (вправо).
 * Координаты - метры 16.16.
 */
public abstract class Road {
    public static final int STEP = 4;
    public static final int STEP16 = STEP << 16;

    public final int n;
    /** Точки оси: x, z, высота (16.16 м). */
    public final int[] px, pz, py;
    /** Хорда i -> i+1: синус и косинус курса, уклон (dh/ds) 16.16; курс точки (угол). */
    public final int[] hs, hc, slope, hd;
    public final byte[] surf;
    /** Полуширина дороги (16.16 м). */
    public int halfW;
    /** Ограждение: расстояние от оси (тесты отодвигают его, чтобы мерить на «поле»). */
    public int wall;
    /** Покрытие обочины за полушириной (тесты подменяют, чтобы мерить одно покрытие). */
    public int offSurf;

    protected Road(int n) {
        this.n = n;
        px = new int[n];
        pz = new int[n];
        py = new int[n];
        hs = new int[n];
        hc = new int[n];
        slope = new int[n];
        hd = new int[n];
        surf = new byte[n];
    }

    /** Результаты locate(): ближайшая точка (начало хорды), вдоль хорды и смещение (16.16 м), высота. */
    public int lIdx, lAlong, lLat, lH;

    /**
     * Найти положение точки (x, z) рядом с подсказкой hint: хорда, на которую она проецируется
     * ближе всего. Ищется только в окне hint-2..hint+3 (за шаг машина проходит меньше хорды) -
     * срезать через лес нельзя. Только целые int: разность - в 1/2048 м, синусы - в 1/4096
     * (на телефоне long-умножение ~0.33 мкс, а здесь их было 40 за поиск).
     */
    public final void locate(int x, int z, int hint) {
        int lo = hint - 2, hi = hint + 3;
        if (lo < 0) {
            lo = 0;
        }
        if (hi > n - 2) {
            hi = n - 2;
        }
        int best = Integer.MAX_VALUE;
        int bi = lo, ba = 0, bl = 0;
        for (int i = lo; i <= hi; i++) {
            int dx = (x - px[i]) >> 5, dz = (z - pz[i]) >> 5;
            int s = hs[i] >> 4, c = hc[i] >> 4;
            int al = (dx * s + dz * c) >> 7;
            int lat = (dx * c - dz * s) >> 7;
            int ac = al < 0 ? 0 : al > STEP16 ? STEP16 : al;
            int e = (al - ac) >> 7, l = lat >> 7;
            int dd = e * e + l * l;
            if (dd < best) {
                best = dd;
                bi = i;
                ba = ac;
                bl = lat;
            }
        }
        lIdx = bi;
        lAlong = ba;
        lLat = bl;
        lH = py[bi] + ((slope[bi] * (ba >> 4)) >> 12);
    }

    /** Покрытие при смещении lat от оси в точке i. */
    public final int surfAt(int i, int lat) {
        return (lat < 0 ? -lat : lat) <= halfW ? surf[i] : offSurf;
    }
}
