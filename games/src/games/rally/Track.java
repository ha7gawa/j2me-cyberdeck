package games.rally;

import games.racecore.Mth;
import games.racecore.Road;
import games.racecore.Surf;

/**
 * Спецучасток: ось дороги точками через каждые 4 м, построенная из списка отрезков
 * {длина м, поворот градусы (+ вправо), подъём дм, покрытие, флаги}. У каждой точки - положение,
 * высота, курс, покрытие; между точками - хорды (направление и уклон). По этим данным физика
 * находит, где машина (смещение от оси, высота земли, покрытие), а картинка строит полосы дороги.
 *
 * Ось, хорды и поиск машины на дороге - в games.racecore.Road; здесь - этапы, предметы, штурман.
 */
final class Track extends Road {

    /** Флаги отрезка: высота меняется прямой (иначе плавно), трамплин, гребень. */
    static final int RAMP = 1, JUMP = 2;

    /** Типы предметов у дороги. */
    static final int O_FIR = 0, O_PINE = 1, O_BIRCH = 2, O_ROCK = 3, O_POLE = 4, O_CHEVRON = 5, O_FLAG = 6,
        O_SNOWFIR = 7, O_PILE = 8, O_TYRES = 9, O_GATE = 10;

    // ---------------- этапы ----------------

    static final int A = Surf.ASPHALT, G = Surf.GRAVEL, M = Surf.MUD, S = Surf.SNOW, I = Surf.ICE;

    static final String[] NAMES = {"Сосновый бор", "Перевал", "Старый карьер"};
    static final String[] KIND = {"гравий, лес", "снег и лёд", "асфальт, грязь"};

    private static final int[][] STAGE0 = {
        {48, 0, 0, G, 0}, {80, 0, 15, G, 0}, {60, 40, 0, G, 0}, {40, 0, -10, G, 0}, {48, -75, 0, G, 0},
        {24, 0, 0, G, 0}, {56, 70, 10, G, 0}, {100, 0, 25, G, 0}, {24, 0, 24, G, RAMP},
        {40, 0, -48, G, RAMP | JUMP}, {40, 0, -10, G, 0}, {64, -100, 0, G, 0}, {40, 0, 0, G, 0},
        {36, 30, 0, G, 0}, {36, -30, 0, G, 0}, {60, 0, -20, G, 0}, {32, 120, 0, G, 0}, {48, 0, 0, M, 0},
        {80, -45, 10, G, 0}, {60, 0, 0, G, 0}, {40, 60, -15, G, 0}, {40, -60, 0, G, 0}, {80, 0, -10, G, 0},
        {60, 20, 0, G, 0}, {140, 0, 0, G, 0},
    };

    private static final int[][] STAGE1 = {
        {40, 0, 0, S, 0}, {80, 0, 30, S, 0}, {48, -50, 20, S, 0}, {60, 0, 25, S, 0}, {40, 80, 15, S, 0},
        {50, 0, 20, S, 0}, {52, -150, 10, S, 0}, {60, 0, 20, S, 0}, {40, 0, 0, I, 0}, {48, 60, 0, I, 0},
        {40, 0, 10, S, 0}, {24, 0, 22, S, RAMP}, {36, 0, -38, S, RAMP | JUMP}, {60, -40, -20, S, 0},
        {50, 90, -20, S, 0}, {40, 0, -25, S, 0}, {60, -70, -10, S, 0}, {48, 0, 0, I, 0}, {50, 30, -10, S, 0},
        {80, 0, -20, S, 0}, {140, 0, 0, S, 0},
    };

    private static final int[][] STAGE2 = {
        {40, 0, 0, A, 0}, {100, 0, 0, A, 0}, {40, 60, 0, A, 0}, {60, 0, 10, A, 0}, {48, -90, 0, A, 0},
        {40, 0, 0, M, 0}, {40, 40, 0, M, 0}, {24, 0, 24, G, RAMP}, {40, 0, -44, G, RAMP | JUMP},
        {40, 0, 0, G, 0}, {48, -70, 0, G, 0}, {28, 0, 22, G, RAMP}, {32, 0, -36, G, RAMP | JUMP},
        {48, 0, 0, M, 0}, {56, 100, 0, A, 0}, {80, 0, -10, A, 0}, {40, -40, 0, A, 0}, {140, 0, 0, A, 0},
    };

    private static final int[][][] DEFS = {STAGE0, STAGE1, STAGE2};
    /** Полуширина дороги, обочина до ограждения (м), высота откоса за ним (дм), покрытие обочины, вид. */
    private static final int[][] STYLE = {
        {35, 55, 9, Surf.GRASS, 0},
        {40, 45, 16, Surf.DRIFT, 1},
        {45, 70, 6, Surf.GRASS, 2},
    };

    static int count() {
        return DEFS.length;
    }

    // ---------------- данные ----------------

    final int stage;
    final String name;
    /** Кривизна в точке, 1/м 16.16 (+ вправо). */
    final int[] curv;
    /** Высота откоса за ограждением - 16.16 м. */
    final int bank;
    final int style;
    final int start, finish;
    /** Последняя точка самого этапа (дальше - хвост TAIL). */
    final int end;
    final int[] cps;
    /** Длина зачётного участка, м. */
    final int meters;

    // предметы (по возрастанию номера точки)
    int on;
    int[] oS, oOff;
    byte[] oT;

    // подсказки штурмана
    int nn;
    int[] nS;
    String[] nT;
    /** Подсказка - поворот: +-1..6 (знак - сторона), 0 - текст. */
    int[] nG;

    /**
     * За концом этапа - ещё 160 м прямой дороги (только для картинки и выбега): машина, которая
     * после финиша катится и стоит в конце, раньше видела, что дорога обрывается в пустой фон.
     */
    static final int TAIL = 160;

    /** Число точек оси этапа (с хвостом). */
    private static int points(int stage) {
        int[][] d = DEFS[stage];
        int cnt = 1 + TAIL / STEP;
        for (int k = 0; k < d.length; k++) {
            cnt += d[k][0] / STEP;
        }
        return cnt;
    }

    Track(int stage) {
        super(points(stage));
        this.stage = stage;
        int[][] d0 = DEFS[stage];
        int[][] d = new int[d0.length + 1][];
        System.arraycopy(d0, 0, d, 0, d0.length);
        d[d0.length] = new int[] {TAIL, 0, 0, d0[d0.length - 1][3], 0};
        int[] st = STYLE[stage];
        name = NAMES[stage];
        halfW = (st[0] << 16) / 10;
        wall = halfW + (st[1] << 16) / 10;
        bank = (st[2] << 16) / 10;
        offSurf = st[3];
        style = st[4];
        curv = new int[n];
        int[] segStart = new int[d.length];
        // курс и высота по отрезкам
        int i = 0;
        int head = 0;
        int h = 0;
        for (int k = 0; k < d.length; k++) {
            int m = d[k][0] / STEP;
            segStart[k] = i;
            // поворот за шаг: градусы -> угол (2^32 / 360 = 11930464.7)
            long turn = (long) d[k][1] * 11930465L;
            int dh = (d[k][2] << 16) / 10;
            for (int j = 0; j < m; j++) {
                hd[i] = head + (int) (turn * j / m);
                int f = (j << 16) / m;
                if ((d[k][4] & RAMP) == 0) {
                    f = Mth.mul(Mth.mul(f, f), 3 * Mth.ONE - 2 * f);   // плавно: 3f^2 - 2f^3
                }
                py[i] = h + Mth.mul(dh, f);
                surf[i] = (byte) d[k][3];
                i++;
            }
            head += (int) turn;
            h += dh;
        }
        hd[i] = head;
        py[i] = h;
        surf[i] = surf[i - 1];
        // хорды: курс посередине между точками, положения по хордам
        for (i = 0; i < n; i++) {
            int a = i < n - 1 ? hd[i] + ((hd[i + 1] - hd[i]) >> 1) : hd[i];
            hs[i] = Mth.sin(a);
            hc[i] = Mth.cos(a);
            if (i < n - 1) {
                px[i + 1] = px[i] + hs[i] * STEP;
                pz[i + 1] = pz[i] + hc[i] * STEP;
                slope[i] = (py[i + 1] - py[i]) / STEP;
            }
        }
        slope[n - 1] = slope[n - 2];
        for (i = 1; i < n - 1; i++) {
            // разность курсов соседних хорд (рад 16.16) / шаг
            int da = (int) ((((long) (hd[i + 1] - hd[i - 1]) >> 1) * 65536L) / RAD_A);
            curv[i] = da / STEP;
        }
        start = 5;
        end = n - 1 - TAIL / STEP;
        finish = end - 116 / STEP;        // дальше - выбег 116 м (и ещё хвост TAIL)
        cps = new int[] {start + (finish - start) / 3, start + 2 * (finish - start) / 3};
        meters = (finish - start) * STEP;
        makeObjects(d, segStart);
        makeNotes(d0, segStart);
    }

    /** Единиц угла в радиане (без 16.16). */
    private static final long RAD_A = 683565276L;

    // ---------------- предметы ----------------

    private int rnd;

    private int rand(int m) {
        rnd = rnd * 1103515245 + 12345;
        return ((rnd >>> 8) & 0xFFFF) % m;
    }

    private void addObj(int s, int off, int t) {
        if (on == oS.length) {
            int[] a = new int[on * 2];
            System.arraycopy(oS, 0, a, 0, on);
            oS = a;
            a = new int[on * 2];
            System.arraycopy(oOff, 0, a, 0, on);
            oOff = a;
            byte[] b = new byte[on * 2];
            System.arraycopy(oT, 0, b, 0, on);
            oT = b;
        }
        oS[on] = s;
        oOff[on] = off;
        oT[on] = (byte) t;
        on++;
    }

    private void makeObjects(int[][] d, int[] segStart) {
        oS = new int[256];
        oOff = new int[256];
        oT = new byte[256];
        rnd = 777 + stage * 1000;
        int out = wall + Mth.ONE;
        // ворота старта и финиша, флажки отсечек
        addObjSorted(start, 0, O_GATE);
        addObjSorted(finish, 0, O_GATE);
        for (int k = 0; k < cps.length; k++) {
            addObjSorted(cps[k], -halfW - Mth.ONE, O_FLAG);
            addObjSorted(cps[k], halfW + Mth.ONE, O_FLAG);
        }
        // стрелки на внешней стороне крутых поворотов (у ограждения)
        for (int k = 0; k < d.length; k++) {
            int t = d[k][1];
            if (t >= 60 || t <= -60) {
                int m = d[k][0] / STEP;
                int side = t > 0 ? -1 : 1;
                for (int j = 1; j < m; j += 2) {
                    addObjSorted(segStart[k] + j, side * (wall - Mth.ONE / 2), O_CHEVRON);
                }
            }
        }
        for (int i = 2; i < n; i++) {
            for (int side = -1; side <= 1; side += 2) {
                if (style == 1 && i % 3 == 0) {
                    addObjSorted(i, side * (halfW + Mth.ONE / 2), O_POLE);
                }
                int p = rand(100);
                int off = out + rand(9) * Mth.ONE;
                int t;
                if (style == 0) {
                    if (p > 70) {
                        continue;
                    }
                    t = p < 30 ? O_FIR : p < 55 ? O_PINE : p < 66 ? O_BIRCH : O_ROCK;
                } else if (style == 1) {
                    if (p > 55) {
                        continue;
                    }
                    t = p < 38 ? O_SNOWFIR : O_ROCK;
                } else {
                    if (p > 45) {
                        continue;
                    }
                    t = p < 18 ? O_ROCK : p < 30 ? O_PILE : p < 38 ? O_PINE : O_TYRES;
                    if (t == O_TYRES) {
                        off = wall + Mth.ONE / 2;
                    }
                }
                addObjSorted(i, side * off, t);
            }
        }
    }

    /** Вставить с сохранением порядка по номеру точки. */
    private void addObjSorted(int s, int off, int t) {
        addObj(s, off, t);
        int j = on - 1;
        while (j > 0 && oS[j - 1] > s) {
            oS[j] = oS[j - 1];
            oOff[j] = oOff[j - 1];
            oT[j] = oT[j - 1];
            j--;
        }
        oS[j] = s;
        oOff[j] = off;
        oT[j] = (byte) t;
    }

    // ---------------- штурман ----------------

    /**
     * Подсказки штурмана: поворот «лево 3» (1 - самый крутой, шпилька; 6 - чуть-чуть), «трамплин»,
     * смена покрытия. Степень - по радиусу: R = длина / угол.
     */
    private void makeNotes(int[][] d, int[] segStart) {
        nS = new int[d.length * 2];
        nT = new String[d.length * 2];
        nG = new int[d.length * 2];
        nn = 0;
        for (int k = 0; k < d.length; k++) {
            int t = d[k][1];
            int s = segStart[k];
            if (k > 0 && d[k][3] != d[k - 1][3]) {
                note(s, d[k][3] == I ? "лёд!" : Surf.NAME[d[k][3]], 0);
            }
            if ((d[k][4] & JUMP) != 0) {
                note(s - 2, "трамплин", 0);
            }
            int at = t < 0 ? -t : t;
            if (at >= 20) {
                // R = len * 180 / (пи * угол)
                int r = d[k][0] * 5730 / (at * 100);
                int g = r < 18 ? 1 : r < 30 ? 2 : r < 45 ? 3 : r < 65 ? 4 : r < 100 ? 5 : 6;
                String txt = (t < 0 ? "лево " : "право ") + g + (at >= 100 ? " длинный" : "");
                note(s, txt, t < 0 ? -g : g);
            }
        }
    }

    private void note(int s, String t, int g) {
        nS[nn] = s;
        nT[nn] = t;
        nG[nn] = g;
        nn++;
    }

    /** Ближайшая подсказка впереди не дальше 30 точек (120 м), иначе -1. */
    int noteAhead(int idx) {
        for (int k = 0; k < nn; k++) {
            if (nS[k] >= idx - 1 && nS[k] <= idx + 30) {
                return k;
            }
        }
        return -1;
    }
}
