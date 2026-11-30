package games.neon;

import games.racecore.Mth;
import games.racecore.Road;
import games.racecore.Surf;
import games.racecore.Vehicle;

/**
 * Улицы ночного города: ось дороги точками через 4 м (ядро games.racecore.Road), построенная из
 * отрезков {длина м, поворот градусы (+ вправо)}. Город плоский (высота 0), покрытие - асфальт.
 *
 * Три раскладки в каждом районе:
 *   кольцо - замкнутый круг; для заезда на N кругов точки круга повторяются N раз подряд
 *            («развёрнуты»), поэтому поиск машины на оси (окно в несколько точек) работает как
 *            на обычной трассе, а номер круга - номер точки / длину круга;
 *   спринт - из точки А в точку Б;
 *   драг   - прямая 400 м.
 * Невязку круга (сумма отрезков не попадает точно в начало) раздаём по всем точкам - пара
 * метров на километр, глазу и шинам не видно.
 *
 * У каждой точки круга (j) - дома слева и справа (фасад на расстоянии side от оси), фонари,
 * вывески; дома и вывески ставятся один раз по зерну района. Номер точки трассы i -> j: jOf(i).
 */
final class City extends Road {
    static final int PORT = 0, CENTER = 1, HIGHWAY = 2, ND = 3;
    static final int LOOP = 0, SPRINT = 1, STRIP = 2;

    static final String[] DNAME = {"Порт", "Центр", "Эстакада"};
    static final String[] LNAME = {"кольцо", "спринт", "драг"};

    /** Кольца районов (замкнуты: сумма поворотов 360, длины подобраны). */
    private static final int[][][] LOOPS = {
        {{84, 0}, {32, 90}, {60, 0}, {40, -45}, {40, 0}, {40, 45}, {116, 0}, {36, 90}, {120, 0}, {28, 90},
            {140, 0}, {24, -60}, {24, 60}, {100, 0}, {32, 90}},
        {{60, 0}, {28, 90}, {80, 0}, {28, -90}, {60, 0}, {28, 90}, {128, 0}, {28, 90}, {200, 0}, {32, 90},
            {60, 0}, {24, 30}, {60, 0}, {24, -30}, {80, 0}, {32, 90}},
        {{308, 0}, {120, 90}, {160, 0}, {100, 60}, {80, 0}, {80, -30}, {80, 0}, {140, 120}, {388, 0},
            {120, 90}, {60, 0}, {60, 30}},
    };
    /** Спринты районов (из А в Б). */
    private static final int[][][] SPRINTS = {
        {{80, 0}, {32, 90}, {120, 0}, {32, -60}, {80, 0}, {36, -90}, {160, 0}, {40, 45}, {120, 0}, {28, 90},
            {100, 0}, {32, -90}, {140, 0}, {40, -30}, {160, 0}},
        {{60, 0}, {28, 90}, {100, 0}, {28, -90}, {80, 0}, {28, -90}, {120, 0}, {28, 90}, {60, 0}, {28, 90},
            {100, 0}, {32, -90}, {80, 0}, {24, 45}, {60, 0}, {24, -45}, {140, 0}},
        {{200, 0}, {120, 40}, {240, 0}, {160, -60}, {200, 0}, {140, 50}, {300, 0}, {100, -30}, {200, 0}},
    };
    /** Кругов в кольцевой гонке по районам. */
    static final int[] LAPS = {2, 2, 2};

    /**
     * Облик района: полуширина дороги, бордюр (ограждение) от края, фасады от оси (дм); фонарь через
     * сколько точек; дом: длина мин/макс (точек), промежуток макс, высота мин/макс (м), этаж (дм),
     * шаг окон (дм), ширина окна (дм), доля светящихся окон (из 256), вывеска у дома (%), витрины,
     * неоновая полоса (%), фонари с двух сторон.
     */
    private static final int[][] STYLE = {
        {60, 6, 100, 7, 6, 11, 3, 7, 14, 45, 40, 14, 70, 18, 0, 20, 0},
        {70, 6, 105, 6, 3, 6, 1, 14, 42, 32, 28, 14, 120, 45, 1, 35, 0},
        {90, 10, 320, 8, 4, 8, 8, 20, 60, 34, 30, 16, 110, 0, 0, 10, 1},
    };

    /** Слова неоновых вывесок (свои, не марки): у порта, в центре, у трассы. */
    static final String[][] WORDS = {
        {"ДОК 7", "РЫБА", "СКЛАД", "ПАРОМ", "КАФЕ", "БАР"},
        {"КИНО", "НОЧЬ", "ОТЕЛЬ", "ЛАПША", "ДИСКО", "БАР", "КОФЕ", "ЛУНА", "24 ЧАСА", "ТАНЦЫ"},
        {"ШИНЫ", "МОТЕЛЬ", "24 ЧАСА", "ЗАПРАВКА", "МОЙКА", "КАФЕ"},
    };
    /** Неоновые цвета вывесок и полос. */
    static final int[] NEON = {0xFF3CC8, 0x30F0FF, 0x70FF50, 0xFFE040, 0xFF4848, 0xB070FF, 0xFF9030};

    /** Точек до старта (кольцо: конец круга позади машины на старте). */
    static final int PRE = 8;
    /** Прямая за финишем (м): выбег и картинка без обрыва в пустоту. */
    static final int TAIL = 280;
    /** Длина драга (м). */
    static final int DRAG_M = 400;

    final int district, layout, laps;
    /** Точек в круге (кольцо) или во всей трассе (спринт, драг) - длина таблиц точек j. */
    final int L;
    final int start, finish;
    /** Длина зачётного пути (м) и одного круга (м). */
    final int meters, lapMeters;
    /** Фасады домов от оси (16.16 м), бордюр - это ограждение wall. */
    final int side;
    /** Кривизна (1/м 16.16, + вправо) и гоночная линия (смещение от оси, 16.16 м) по точкам j. */
    final int[] curv, line;
    /** Облик района (строка STYLE). */
    final int[] st;
    /** Предел скорости по кривизне (м^2/с^2 при смелости и шинах 1) по точкам j - для соперников. */
    final int[] vcap;

    // ---- дома: по точке j и стороне (0 - слева, 1 - справа) номер дома или -1 ----
    final short[][] bAt;
    int nb;
    /** Дом: первая и последняя+1 точка, высота (м), цвет, зерно окон, вывеска (слово или -1), её точка и цвет, неоновая полоса. */
    int[] bS, bE, bH, bC, bSeed, bSign, bSignJ, bNeon, bSide;
    /** Особенности точки j: биты FL_LAMP_L/R (фонарь), FL_SIGN_L/R (вывеска дома), FL_BOARD (щит у трассы). */
    final byte[] feat;
    static final int FL_LAMP_L = 1, FL_LAMP_R = 2, FL_SIGN_L = 4, FL_SIGN_R = 8, FL_BOARD = 16;
    /** Вывеска точки j (номер дома) по сторонам; щит у трассы - слово и цвет. */
    final short[][] signAt;
    final byte[] boardWord, boardCol;
    /** Смещение фонаря от оси (16.16 м). */
    final int lampOff;

    private int rnd;

    City(int district, int layout) {
        super(points(district, layout));
        this.district = district;
        this.layout = layout;
        st = STYLE[district];
        laps = layout == LOOP ? LAPS[district] : 1;
        halfW = (st[0] << 16) / 10;
        wall = halfW + (st[1] << 16) / 10;
        side = (st[2] << 16) / 10;
        offSurf = Surf.ASPHALT;
        lampOff = wall + Mth.ONE * 7 / 10;
        int[][] seg = segs(district, layout);
        L = layout == LOOP ? lapPoints(seg) : n;
        curv = new int[L];
        line = new int[L];
        // ---- курс и положения одного круга (или всей трассы) ----
        int m = layout == LOOP ? L + 1 : n;
        int[] h = new int[m];
        int i = 0, head = 0;
        for (int k = 0; k < seg.length && i < m; k++) {
            int cnt = seg[k][0] / STEP;
            long turn = (long) seg[k][1] * 11930465L;
            for (int j = 0; j < cnt && i < m; j++) {
                h[i++] = head + (int) (turn * j / cnt);
            }
            head += (int) turn;
        }
        while (i < m) {
            h[i++] = head;        // хвост: прямо
        }
        int[] x = new int[m], z = new int[m];
        for (i = 0; i + 1 < m; i++) {
            int a = h[i] + ((h[i + 1] - h[i]) >> 1);
            x[i + 1] = x[i] + Mth.sin(a) * STEP;
            z[i + 1] = z[i] + Mth.cos(a) * STEP;
        }
        if (layout == LOOP) {
            // невязка круга - по всем точкам
            int ex = x[L] - x[0], ez = z[L] - z[0];
            for (i = 0; i <= L; i++) {
                x[i] -= (int) ((long) ex * i / L);
                z[i] -= (int) ((long) ez * i / L);
            }
        }
        for (i = 0; i < n; i++) {
            int j = jOf(i);
            int jn = layout == LOOP ? j + 1 : Math.min(j + 1, m - 1);
            px[i] = x[j];
            pz[i] = z[j];
            hd[i] = h[j];
            int a = j + 1 < m ? h[j] + ((h[jn] - h[j]) >> 1) : h[j];
            hs[i] = Mth.sin(a);
            hc[i] = Mth.cos(a);
            surf[i] = (byte) Surf.ASPHALT;
        }
        // кривизна по точкам j (разность курсов соседних хорд / шаг)
        for (int j = 0; j < L; j++) {
            int a0, a1;
            if (layout == LOOP) {
                a0 = h[(j + L - 1) % L];
                a1 = h[j + 1];
            } else {
                a0 = h[Math.max(0, j - 1)];
                a1 = h[Math.min(m - 1, j + 1)];
            }
            int da = (int) ((((long) (a1 - a0) >> 1) * 65536L) / Mth.RAD2A);
            curv[j] = da / STEP;
        }
        // предел скорости в точке (м^2/с^2, смелость и шины 1): mu g / кривизна, не больше 90 м/с
        vcap = new int[L];
        int mug = Mth.mul(Surf.MU[Surf.ASPHALT], Vehicle.G);
        for (int j = 0; j < L; j++) {
            int k = curv[j] < 0 ? -curv[j] : curv[j];
            vcap[j] = k < 70 ? 8100 : Math.min(8100, mug / k);
        }
        if (layout == LOOP) {
            start = PRE;
            finish = PRE + laps * L;
        } else if (layout == SPRINT) {
            start = 5;
            finish = n - 1 - TAIL / STEP;
        } else {
            start = 5;
            finish = start + DRAG_M / STEP;
        }
        meters = (finish - start) * STEP;
        lapMeters = layout == LOOP ? L * STEP : meters;
        makeLine();
        // ---- дома, фонари, вывески ----
        bAt = new short[2][L];
        signAt = new short[2][L];
        feat = new byte[L];
        boardWord = new byte[L];
        boardCol = new byte[L];
        rnd = 1234567 + district * 7919 + layout * 104729;
        makeBuildings();
    }

    /** Отрезки раскладки (драг - прямая). */
    private static int[][] segs(int d, int layout) {
        if (layout == LOOP) {
            return LOOPS[d];
        }
        if (layout == SPRINT) {
            return SPRINTS[d];
        }
        return new int[][] {{20 + DRAG_M + 160, 0}};
    }

    private static int lapPoints(int[][] seg) {
        int c = 0;
        for (int k = 0; k < seg.length; k++) {
            c += seg[k][0] / STEP;
        }
        return c;
    }

    private static int points(int d, int layout) {
        if (layout == LOOP) {
            return PRE + LAPS[d] * lapPoints(LOOPS[d]) + TAIL / STEP + 1;
        }
        return lapPoints(segs(d, layout)) + TAIL / STEP + 1;
    }

    /** Точка круга для точки трассы i. */
    int jOf(int i) {
        if (layout != LOOP) {
            return i;
        }
        int j = (i - PRE) % L;
        return j < 0 ? j + L : j;
    }

    /** Круг (0..) для точки трассы i (кольцо). */
    int lapOf(int i) {
        return layout == LOOP ? (i - PRE) / L : 0;
    }

    /** Имя заезда: «Порт, кольцо». */
    String title() {
        return DNAME[district] + ", " + LNAME[layout];
    }

    // ---------------- гоночная линия ----------------

    private int curvAt(int j) {
        if (layout == LOOP) {
            return curv[((j % L) + L) % L];
        }
        return curv[Math.max(0, Math.min(L - 1, j))];
    }

    /**
     * Линия: перед поворотом - снаружи, в середине - у внутреннего края (вершина), на выходе - снова
     * наружу. Смещение = G (кривизна здесь - половина кривизны до и после), сглажено дважды.
     */
    private void makeLine() {
        int lim = halfW - Mth.ONE * 17 / 10;
        int[] a = new int[L];
        for (int j = 0; j < L; j++) {
            int kc = 0, ka = 0, kb = 0;
            for (int d = -3; d <= 3; d++) {
                kc += curvAt(j + d);
            }
            for (int d = 5; d <= 11; d++) {
                ka += curvAt(j + d);
                kb += curvAt(j - d);
            }
            int v = 12 * (kc - (ka + kb) / 2);
            a[j] = Mth.clamp(v, -lim, lim);
        }
        for (int pass = 0; pass < 2; pass++) {
            for (int j = 0; j < L; j++) {
                long s = 0;
                for (int d = -3; d <= 3; d++) {
                    int jj = j + d;
                    if (layout == LOOP) {
                        jj = ((jj % L) + L) % L;
                    } else {
                        jj = Math.max(0, Math.min(L - 1, jj));
                    }
                    s += a[jj];
                }
                line[j] = (int) (s / 7);
            }
            System.arraycopy(line, 0, a, 0, L);
        }
        if (layout == STRIP) {
            for (int j = 0; j < L; j++) {
                line[j] = 0;
            }
        }
    }

    // ---------------- дома ----------------

    int rand(int m) {
        rnd = rnd * 1103515245 + 12345;
        return ((rnd >>> 8) & 0xFFFF) % m;
    }

    private void makeBuildings() {
        int cap = L / 2 + 8;
        bS = new int[cap];
        bE = new int[cap];
        bH = new int[cap];
        bC = new int[cap];
        bSeed = new int[cap];
        bSign = new int[cap];
        bSignJ = new int[cap];
        bNeon = new int[cap];
        bSide = new int[cap];
        for (int s = 0; s < 2; s++) {
            short[] at = bAt[s];
            for (int j = 0; j < L; j++) {
                at[j] = -1;
                signAt[s][j] = -1;
            }
            int j = rand(3);
            while (j < L && nb < cap) {
                int len = st[4] + rand(st[5] - st[4] + 1);
                int e = Math.min(L, j + len);
                // на кольце последний дом не заходит на первый
                if (e - j < 2) {
                    break;
                }
                int b = nb++;
                bS[b] = j;
                bE[b] = e;
                bSide[b] = s;
                bH[b] = st[7] + rand(st[8] - st[7] + 1);
                bC[b] = rand(4);
                bSeed[b] = rnd;
                bNeon[b] = rand(100) < st[15] ? NEON[rand(NEON.length)] : 0;
                bSign[b] = -1;
                if (rand(100) < st[13] && e - j >= 3) {
                    String[] w = WORDS[district];
                    bSign[b] = rand(w.length);
                    bSignJ[b] = j + 1 + rand(e - j - 2);
                    signAt[s][bSignJ[b]] = (short) b;
                    feat[bSignJ[b]] |= (byte) (s == 0 ? FL_SIGN_L : FL_SIGN_R);
                }
                for (int k = j; k < e; k++) {
                    at[k] = (short) b;
                }
                j = e + rand(st[6] + 1);
            }
        }
        // фонари: через st[3] точек, по очереди слева и справа (у трассы - с двух сторон)
        int every = st[3];
        for (int j = 2; j < L; j += every) {
            if (st[16] != 0) {
                feat[j] |= FL_LAMP_L | FL_LAMP_R;
            } else {
                feat[j] |= (byte) (((j / every) & 1) == 0 ? FL_LAMP_R : FL_LAMP_L);
            }
        }
        // щиты у трассы: в стороне за ограждением, по одному на ~150 м
        if (district == HIGHWAY) {
            for (int j = 20; j < L - 4; j += 30 + rand(12)) {
                feat[j] |= FL_BOARD;
                boardWord[j] = (byte) rand(WORDS[HIGHWAY].length);
                boardCol[j] = (byte) rand(NEON.length);
            }
        }
    }

    /** Ближайшая (по пути вперёд) точка i >= from с тем же j (для кольца), иначе сама j. */
    int iOf(int j, int from) {
        if (layout != LOOP) {
            return j;
        }
        int base = from - jOf(from);
        int i = base + j;
        return i < from ? i + L : i;
    }
}
