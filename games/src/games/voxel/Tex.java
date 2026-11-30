package games.voxel;

/**
 * Текстуры «Тверди»: у каждого блока три рисунка 8x8 (верх, бок, низ), нарисованные кодом
 * генератором с постоянным зерном. Из них для текущего света собираются таблицы по уровням:
 *  lv[0..2] - небо: открыто, неглубокая тень (под навесом), глубокая (пещера), с учётом света дня;
 *  lv[3..5] - свет лампы 1..3 (тёплый, от дня не зависит - пересобирается только при нырке).
 * Какую таблицу брать для грани - lvm[тень * 4 + свет лампы]: что ярче, то и светит.
 *  flat - один средний цвет грани на 16 уровней тумана (для далёких граней) на каждый уровень.
 * Вертикальные грани хранятся по столбцам снизу вверх (рисовальщик идёт по столбцам экрана),
 * верх и низ - по строкам. Здесь же: картинки жителей (8x8 с прозрачностью), трещины,
 * значки вещей и рука.
 */
final class Tex {
    /** Стороны граней: стена поперёк x, стена поперёк z, верх, низ. */
    static final int FX = 0, FZ = 1, FTOP = 2, FBOT = 1;
    /** Таблиц граней на блок: низ блока берёт таблицу бока FZ (темнее верха; видна редко). */
    static final int FACES = 3;
    static final int NF = 16;
    /** Яркость сторон (из 256). */
    static final int[] SIDE = {208, 168, 256};
    /** Уровни: 3 тени неба + 3 света лампы. */
    static final int NL = 6;
    static final int[] DARK = {256, 172, 100};
    /** Яркость света лампы 1..3 (из 256). */
    static final int[] LAMP = {0, 150, 196, 236};
    /** Текселов на уровень (в lv[k]) и цветов на уровень в flat. */
    static final int TL = Blk.N * FACES * 64, FL = Blk.N * FACES * NF;

    /** Рисунки: base[id * 3 + k], k = 0 верх, 1 бок, 2 низ; RGB. */
    static final int[][] BASE = new int[Blk.N * 3][];
    /** Средний цвет бока блока (для крошек при сломе). */
    static final int[] AVG = new int[Blk.N];
    /** Жители: 4 кадра 8x8 (строки сверху вниз), 0 - прозрачно. */
    static final int[][] SPR = new int[4][];
    /** Непрозрачные отрезки столбцов жителей: (кадр * 8 + u) * 3 + k = r0 | r1 << 8 (снизу, r1 = 0 - нет). */
    static final int[] RUNS = new int[4 * 8 * 3];
    /** Трещины: стадия 1..4, 64 клетки (1 - трещина). */
    static final byte[][] CRACK = new byte[5][64];

    static {
        art();
        sprites();
        cracks();
        for (int b = 1; b < Blk.N; b++) {
            int[] t = BASE[b * 3 + 1];
            if (t != null) {
                int rs = 0, gs = 0, bs = 0;
                for (int i = 0; i < 64; i++) {
                    rs += (t[i] >> 16) & 255;
                    gs += (t[i] >> 8) & 255;
                    bs += t[i] & 255;
                }
                AVG[b] = (rs >> 6) << 16 | (gs >> 6) << 8 | (bs >> 6);
            }
        }
    }

    /** Таблицы текселов по уровням. */
    final int[][] lv = new int[NL][];
    final int[] flat = new int[NL * FL];
    /** Уровень таблицы по (тень * 4 + свет лампы). */
    final int[] lvm = new int[12];
    /** Средние цвета граней по уровням (для flat). */
    private final int[] avg = new int[NL * Blk.N * FACES];
    /** Жители под текущий свет. */
    final int[] spr = new int[4 * 64];
    /** Цвет тумана и неба для текущего света; небо - 40 строк над горизонтом. */
    int fog;
    final int[] sky = new int[41];
    /** Цвет облаков и свет дня, под которые собраны таблицы. */
    int cloud, light;
    private int built = -1, builtSky = -1, builtLamp = -1;
    /** Что ещё пересобрать (биты 0-2 - тени неба, 3-5 - лампы, 6 - туман и средние цвета) и под что. */
    private int need, nLight, nMist;
    private boolean nWater;

    Tex() {
        for (int k = 0; k < NL; k++) {
            lv[k] = new int[TL];
        }
    }

    /** Таблицы ещё пересобираются по частям (кадр нужен и без перемен в виде). */
    boolean busy() {
        return need != 0;
    }

    /**
     * Собрать таблицы под свет дня (0..256, ступенями по 16), воду у глаз и утренний туман 0..3.
     * Обычный шаг света дня (на 16, без нырка) пересобирается по частям - по уровню за кадр, потом
     * туман: иначе на телефоне был бы рывок ~30 мс раз в несколько секунд на закате. Нырок и скачки
     * времени - сразу (кроме таблиц ламп при нырке - они следом по частям).
     */
    void prepare(int light, boolean water, int mist) {
        int l = (light >> 4) << 4;
        if (l < 16) {
            l = 16;
        }
        int key = (l >> 4) * 8 + mist * 2 + (water ? 1 : 0);
        if (key != built) {
            boolean first = built < 0;
            boolean step = !first && mist == nMist && water == nWater && (l - nLight == 16 || nLight - l == 16);
            built = key;
            nLight = l;
            nMist = mist;
            nWater = water;
            int w = water ? 1 : 0;
            if (builtLamp != w) {
                builtLamp = w;
                need |= 7 << 3;
            }
            int sk = (l >> 4) * 2 + w;
            if (builtSky != sk) {
                builtSky = sk;
                need |= 7;
            }
            need |= 64;
            if (!step) {
                for (int k = 0; k < (first ? NL : 3); k++) {
                    if ((need & (1 << k)) != 0) {
                        build(k);
                    }
                }
                colors();
                return;
            }
        }
        // по части за кадр: тени неба, лампы, в конце туман и средние цвета
        for (int k = 0; k < NL; k++) {
            if ((need & (1 << k)) != 0) {
                build(k);
                return;
            }
        }
        if (need != 0) {
            colors();
        }
    }

    private void build(int k) {
        need = (need & ~(1 << k)) | 64;   // после уровня - пересчитать средние цвета
        if (k < 3) {
            level(k, nLight * DARK[k] >> 8, nWater, false);
        } else {
            level(k, LAMP[k - 2], nWater, true);
        }
    }

    /** Туман, небо, облака, средние цвета дальних граней, выбор уровня, жители - под nLight. */
    private void colors() {
        need = need & 63;
        int l = nLight, mist = nMist;
        boolean water = nWater;
        light = l;
        int dayFog = 0xB4CCE4, nightFog = 0x1A2238, dayTop = 0x4A80D0, nightTop = 0x060A1C;
        int t = (256 - l) * 256 / 166;
        if (t > 256) {
            t = 256;
        }
        fog = mix(dayFog, nightFog, t);
        int top = mix(dayTop, nightTop, t);
        if (mist > 0) {
            fog = mix(fog, mul(0xD4D8DC, l + 40), mist * 64);
            top = mix(top, fog, mist * 50);
        }
        if (water) {
            fog = mul(0x1C5488, l);
            top = fog;
        }
        cloud = mix(mul(0xF4F6FA, l), fog, 40);
        for (int k = 0; k <= 40; k++) {
            sky[k] = mix(fog, top, k * 256 / 40);
        }
        int fr = (fog >> 16) & 255, fg = (fog >> 8) & 255, fb = fog & 255;
        final int[] fl = flat, av = avg;
        final int nf = Blk.N * FACES;
        for (int k = 0; k < NL; k++) {
            int fk = k * FL, ak = k * nf;
            for (int i = 0; i < nf; i++) {
                int a = av[ak + i];
                int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
                int fo = fk + i * NF;
                for (int q = 0; q < NF; q++) {
                    int tq = q << 4;
                    int inv = 256 - tq;
                    fl[fo + q] = ((ar * inv + fr * tq) >> 8) << 16
                            | ((ag * inv + fg * tq) >> 8) << 8
                            | ((ab * inv + fb * tq) >> 8);
                }
            }
        }
        // какой уровень ярче: тень неба или лампа
        for (int s = 0; s < 3; s++) {
            int sb = l * DARK[s] >> 8;
            lvm[s * 4] = s;
            for (int li = 1; li < 4; li++) {
                lvm[s * 4 + li] = LAMP[li] > sb ? 2 + li : s;
            }
        }
        // жители: мшарики - под свет дня, сумраки светятся сами (глаза)
        for (int f = 0; f < 4; f++) {
            for (int i = 0; i < 64; i++) {
                int c = SPR[f][i];
                if (c != 0 && f < 2) {
                    c = mul(c, l) | 0x010101;   // не путать с прозрачным 0
                }
                if (c != 0 && water) {
                    c = tint(c) | 0x010101;
                }
                spr[f * 64 + i] = c;
            }
        }
    }

    /** Таблица уровня k с яркостью br; lamp - тёплый оттенок. */
    private void level(int k, int br, boolean water, boolean lamp) {
        final int[] tex = lv[k];
        final int[] av = avg;
        final int ak = k * Blk.N * FACES;
        for (int b = 0; b < Blk.N; b++) {
            boolean em = Blk.emits(b);
            int lb = em ? 256 : br;
            boolean doWarm = lamp && !em;
            for (int f = 0; f < FACES; f++) {
                int[] src = BASE[b * 3 + (f == FTOP ? 0 : 1)];
                if (src == null) {
                    continue;
                }
                int o = (b * FACES + f) * 64;
                int s = SIDE[f] * lb >> 8;
                int rs = 0, gs = 0, bs = 0;
                if (f == FTOP) {
                    for (int i = 0; i < 64; i++) {
                        int c = src[i];
                        int r = ((c >> 16) & 255) * s >> 8;
                        int g = ((c >> 8) & 255) * s >> 8;
                        int bl = (c & 255) * s >> 8;
                        if (doWarm) {
                            g = g * 232 >> 8;
                            bl = bl * 176 >> 8;
                        }
                        if (water) {
                            r = r * 110 >> 8;
                            g = g * 190 >> 8;
                            bl = (bl * 230 >> 8) + 24;
                            if (bl > 255) {
                                bl = 255;
                            }
                        }
                        rs += r;
                        gs += g;
                        bs += bl;
                        tex[o + i] = r << 16 | g << 8 | bl;
                    }
                } else {
                    for (int v = 0; v < 8; v++) {
                        int sv = v * 8, tv = o + 7 - v;
                        for (int u = 0; u < 8; u++) {
                            int c = src[sv + u];
                            int r = ((c >> 16) & 255) * s >> 8;
                            int g = ((c >> 8) & 255) * s >> 8;
                            int bl = (c & 255) * s >> 8;
                            if (doWarm) {
                                g = g * 232 >> 8;
                                bl = bl * 176 >> 8;
                            }
                            if (water) {
                                r = r * 110 >> 8;
                                g = g * 190 >> 8;
                                bl = (bl * 230 >> 8) + 24;
                                if (bl > 255) {
                                    bl = 255;
                                }
                            }
                            rs += r;
                            gs += g;
                            bs += bl;
                            tex[tv + u * 8] = r << 16 | g << 8 | bl;
                        }
                    }
                }
                av[ak + b * FACES + f] = (rs >> 6) << 16 | (gs >> 6) << 8 | (bs >> 6);
            }
        }
    }

    /** Свет лампы - тёплый: синего меньше. */
    private static int warm(int c) {
        int g = ((c >> 8) & 255) * 232 >> 8;
        int b = (c & 255) * 176 >> 8;
        return (c & 0xFF0000) | g << 8 | b;
    }

    /** Под водой: красный гаснет, зелёный слабее, синий остаётся. */
    private static int tint(int c) {
        int r = ((c >> 16) & 255) * 110 >> 8;
        int g = ((c >> 8) & 255) * 190 >> 8;
        int b = (c & 255) * 230 >> 8;
        return r << 16 | g << 8 | (b + 24 > 255 ? 255 : b + 24);
    }

    static int mix(int a, int b, int t) {
        int r = (((a >> 16) & 255) * (256 - t) + ((b >> 16) & 255) * t) >> 8;
        int g = (((a >> 8) & 255) * (256 - t) + ((b >> 8) & 255) * t) >> 8;
        int bl = ((a & 255) * (256 - t) + (b & 255) * t) >> 8;
        return r << 16 | g << 8 | bl;
    }

    static int mul(int c, int s) {
        int r = ((c >> 16) & 255) * s >> 8;
        int g = ((c >> 8) & 255) * s >> 8;
        int b = (c & 255) * s >> 8;
        return (r > 255 ? 255 : r) << 16 | (g > 255 ? 255 : g) << 8 | (b > 255 ? 255 : b);
    }

    // ================================================================ рисунки 8x8

    private static Noise.Rng r;

    private static int jit(int c, int d) {
        return mul(c, 256 - d + r.next(2 * d + 1));
    }

    private static int[] fill(int c, int d) {
        int[] p = new int[64];
        for (int i = 0; i < 64; i++) {
            p[i] = jit(c, d);
        }
        return p;
    }

    private static void specks(int[] p, int c, int n) {
        for (int i = 0; i < n; i++) {
            p[r.next(64)] = c;
        }
    }

    /** n пятен 2x2 цвета c с бликом hi. */
    private static void clumps(int[] p, int c, int hi, int n) {
        for (int i = 0; i < n; i++) {
            int x = r.next(7), y = r.next(7);
            p[y * 8 + x] = hi;
            p[y * 8 + x + 1] = c;
            p[y * 8 + x + 8] = c;
            p[y * 8 + x + 9] = mul(c, 200);
        }
    }

    /** Верхние строки рисунка other поверх p: ровно rows строк и неровная бахрома ниже. */
    private static int[] cap(int[] p, int[] other, int rows) {
        int[] o = new int[64];
        System.arraycopy(p, 0, o, 0, 64);
        for (int x = 0; x < 8; x++) {
            int h = rows + (r.next(3) == 0 ? 1 : 0);
            for (int y = 0; y < h; y++) {
                o[y * 8 + x] = other[y * 8 + x];
            }
        }
        return o;
    }

    private static void set3(int b, int[] top, int[] side, int[] bot) {
        BASE[b * 3] = top;
        BASE[b * 3 + 1] = side;
        BASE[b * 3 + 2] = bot;
    }

    private static void art() {
        r = new Noise.Rng(20261126);
        int[] dirt = fill(0x8C5E36, 22);
        specks(dirt, 0x6A4426, 9);
        specks(dirt, 0xA87C50, 5);
        set3(Blk.DIRT, dirt, dirt, dirt);

        int[] grass = fill(0x5EA63C, 20);
        specks(grass, 0x3E7C28, 10);
        specks(grass, 0x8AC85A, 6);
        set3(Blk.GRASS, grass, cap(dirt, grass, 2), dirt);

        int[] stone = fill(0x8C8C92, 14);
        for (int i = 0; i < 3; i++) {
            int x = r.next(6), y = r.next(7);
            stone[y * 8 + x] = 0x66666C;
            stone[y * 8 + x + 1] = 0x6E6E74;
            stone[(y + 1) * 8 + x + 2] = 0x707076;
        }
        specks(stone, 0xA6A6AC, 6);
        set3(Blk.STONE, stone, stone, stone);

        int[] sand = fill(0xDCCA8C, 10);
        specks(sand, 0xC2AE72, 8);
        specks(sand, 0xF0E2AC, 5);
        set3(Blk.SAND, sand, sand, sand);

        int[] water = fill(0x2C62B4, 8);
        for (int x = 0; x < 8; x++) {
            if (x != 3 && x != 4) {
                water[8 + x] = 0x5088D2;
            }
            if (x < 2 || x > 5) {
                water[40 + x] = 0x4A82CC;
            }
        }
        set3(Blk.WATER, water, water, water);

        int[] bark = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                bark[y * 8 + x] = jit((x & 1) == 0 ^ (y == 3 && x > 3) ? 0x6E4828 : 0x553719, 12);
            }
        }
        bark[2 * 8 + 5] = 0x3C2410;
        bark[6 * 8 + 2] = 0x3C2410;
        int[] rings = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int dx = 2 * x - 7, dy = 2 * y - 7;
                int d = Math.max(Math.abs(dx), Math.abs(dy));
                rings[y * 8 + x] = d >= 7 ? 0x553719 : d == 3 ? 0x92703E : jit(0xC8A064, 8);
            }
        }
        set3(Blk.LOG, rings, bark, rings);

        int[] leaves = fill(0x3A8A2E, 24);
        specks(leaves, 0x205218, 12);
        specks(leaves, 0x5EB24A, 8);
        set3(Blk.LEAVES, leaves, leaves, leaves);

        int[] planks = fill(0xBA8A50, 10);
        for (int x = 0; x < 8; x++) {
            planks[3 * 8 + x] = 0x7A5430;
            planks[7 * 8 + x] = 0x7A5430;
        }
        for (int y = 0; y < 3; y++) {
            planks[y * 8 + 2] = 0x8E6438;
            planks[(y + 4) * 8 + 6] = 0x8E6438;
        }
        specks(planks, 0xA27646, 5);
        set3(Blk.PLANKS, planks, planks, planks);

        int[] brick = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean mortar = y == 3 || y == 7 || (y < 3 ? x == 0 : x == 4);
                brick[y * 8 + x] = mortar ? jit(0xCAC0AE, 6) : jit(0xAC4430, 16);
            }
        }
        set3(Blk.BRICK, brick, brick, brick);

        int[] coal = copy(stone);
        clumps(coal, 0x26262C, 0x4A4A52, 3);
        set3(Blk.COAL, coal, coal, coal);

        int[] copper = copy(stone);
        clumps(copper, 0xD27434, 0xF4A462, 3);
        specks(copper, 0x48A888, 2);
        set3(Blk.COPPER, copper, copper, copper);

        int[] gem = copy(stone);
        clumps(gem, 0x38C8D8, 0xC8FCFF, 3);
        set3(Blk.GEM, gem, gem, gem);

        int[] bed = fill(0x4C4C54, 30);
        specks(bed, 0x1E1E24, 14);
        set3(Blk.BEDROCK, bed, bed, bed);

        int[] glow = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean edge = x == 0 || y == 0 || x == 7 || y == 7;
                boolean cross = x == 3 || x == 4 || y == 3 || y == 4;
                glow[y * 8 + x] = edge ? 0xC8962C : cross ? 0xFFF6C0 : jit(0xF6CE58, 10);
            }
        }
        set3(Blk.GLOW, glow, glow, glow);

        int[] snow = fill(0xEEF2FA, 6);
        specks(snow, 0xD2DCEC, 6);
        set3(Blk.SNOW, snow, cap(dirt, snow, 2), dirt);

        // ---- вторая «Твердь»: галька, верстак, лампа, росток, чаша и огонь маяка (после старых -
        // старые рисунки не меняются)
        int[] gravel = fill(0x7A746A, 12);
        for (int i = 0; i < 8; i++) {
            int x = r.next(7), y = r.next(7);
            int c = i % 3 == 0 ? 0xA8A092 : i % 3 == 1 ? 0x646058 : 0x94806A;
            gravel[y * 8 + x] = mul(c, 300);
            gravel[y * 8 + x + 1] = c;
            gravel[(y + 1) * 8 + x] = c;
            gravel[(y + 1) * 8 + x + 1] = mul(c, 170);
        }
        set3(Blk.GRAVEL, gravel, gravel, gravel);

        // верстак: сверху доски с пилой, молотком и тисками; сбоку - ножки и перекладина
        int[] bt = copy(planks);
        for (int x = 1; x < 6; x++) {
            bt[8 + x] = 0xC4C8D0;
            bt[16 + x] = (x & 1) == 0 ? 0x7C8088 : 0xA0A4AC;
        }
        bt[16 + 6] = 0x5A2E14;
        bt[16 + 7] = 0x5A2E14;
        bt[40 + 1] = 0x6C6C74;
        bt[40 + 2] = 0x6C6C74;
        bt[48 + 2] = 0x5A2E14;
        bt[56 + 2] = 0x5A2E14;
        for (int y = 5; y < 7; y++) {
            bt[y * 8 + 5] = 0x34343C;
            bt[y * 8 + 6] = 0x50505A;
        }
        int[] bs = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean leg = x < 2 || x > 5;
                int c = y < 2 ? planks[y * 8 + x] : leg || y == 5 ? jit(0x9C7040, 10) : jit(0x2A1C10, 8);
                bs[y * 8 + x] = c;
            }
        }
        for (int x = 0; x < 8; x++) {
            bs[8 + x] = 0x6A4828;
        }
        set3(Blk.BENCH, bt, bs, bs);

        // лампа: тёмная деревянная рамка, внутри - тёплое стекло с ярким огоньком
        int[] lamp = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int c;
                if (x == 0 || x == 7 || y == 0 || y == 7) {
                    c = jit(0x4A3018, 10);
                } else if (y == 1) {
                    c = 0x6E4A28;
                } else {
                    int d = Math.abs(2 * x - 7) + Math.abs(2 * y - 9);
                    c = d <= 2 ? 0xFFF8D0 : d <= 5 ? 0xFFD460 : 0xE89A34;
                }
                lamp[y * 8 + x] = c;
            }
        }
        int[] lampTop = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean edge = x == 0 || x == 7 || y == 0 || y == 7;
                boolean hole = x >= 3 && x <= 4 && y >= 3 && y <= 4;
                lampTop[y * 8 + x] = edge ? 0x4A3018 : hole ? 0xFFE890 : jit(0x6E4A28, 8);
            }
        }
        set3(Blk.LAMP, lampTop, lamp, lampTop);

        // росток: молодой куст - светлая листва, стебель, внизу земля
        int[] sp = fill(0x72C04A, 22);
        specks(sp, 0x4A9030, 10);
        specks(sp, 0xA0E070, 6);
        int[] sps = copy(sp);
        for (int x = 0; x < 8; x++) {
            sps[48 + x] = dirt[48 + x];
            sps[56 + x] = dirt[56 + x];
        }
        sps[32 + 3] = 0x7A5430;
        sps[40 + 3] = 0x7A5430;
        sps[40 + 4] = 0x6A4626;
        set3(Blk.SPROUT, sp, sps, dirt);

        // чаша маяка: тёмный тёсаный камень с золотым поясом; сверху - золотое кольцо и пустая чаша
        int[] bowl = fill(0x6A6662, 12);
        for (int x = 0; x < 8; x++) {
            bowl[8 + x] = r.next(3) == 0 ? 0xF8D870 : 0xD0A034;
            bowl[16 + x] = 0x9C7422;
            bowl[40 + x] = mul(bowl[40 + x], 180);
        }
        int[] bowlTop = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int d = Math.max(Math.abs(2 * x - 7), Math.abs(2 * y - 7));
                bowlTop[y * 8 + x] = d >= 7 ? jit(0x6A6662, 10) : d >= 5 ? (r.next(3) == 0 ? 0xF8D870 : 0xD0A034) : 0x1E1814;
            }
        }
        set3(Blk.BOWL, bowlTop, bowl, bowl);

        // огонь маяка: языки пламени - белое ядро, жёлтое, оранжевое, красные кончики
        int[] fire = new int[64];
        for (int x = 0; x < 8; x++) {
            int hgt = 4 + r.next(4);
            for (int y = 0; y < 8; y++) {
                int up = 7 - y;
                int c;
                if (up > hgt) {
                    c = 0xC02810;
                } else if (up == hgt) {
                    c = 0xE85A18;
                } else {
                    int d = Math.abs(2 * x - 7) + up;
                    c = d < 4 ? 0xFFF8E0 : d < 7 ? 0xFFD040 : 0xFF8C20;
                }
                fire[y * 8 + x] = c;
            }
        }
        int[] fireTop = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int d = Math.abs(2 * x - 7) + Math.abs(2 * y - 7);
                fireTop[y * 8 + x] = d < 5 ? 0xFFFCE8 : d < 9 ? 0xFFD848 : 0xFF8C20;
            }
        }
        set3(Blk.FIRE, fireTop, fire, fire);
        r = null;
    }

    /** Жители 8x8: мшарик (сидит, прыгает) и сумрак (2 кадра мерцания). */
    private static void sprites() {
        String[] art = {
            // мшарик сидит
            "..XXXX.." + ".XXXXXX." + "XWbXWbXX" + "XXXXXXXX" + "XXXmmXXX" + "XXXXXXXX" + ".XXXXXX." + ".f....f.",
            // мшарик в прыжке
            ".X.XX.X." + "..XXXX.." + "XWbXWbXX" + "XXXXXXXX" + "XXXmmXXX" + "XXXXXXXX" + ".XXXXXX." + "........",
            // сумрак
            "..SSS..." + ".SsssS.." + "SsEsEsS." + "SssssssS" + ".SsssssS" + ".SsssS.." + "S.Ss.Ss." + "..S...S.",
            // сумрак, второй кадр: глаза ярче, хвосты сдвинуты
            "...SSS.." + "..SsssS." + ".SsFsFsS" + "SssssssS" + "SssssssS" + "..SsssS." + ".sS.sS.S" + ".S...S..",
        };
        Noise.Rng q = new Noise.Rng(777);
        for (int f = 0; f < 4; f++) {
            int[] o = new int[64];
            String a = art[f];
            for (int i = 0; i < 64; i++) {
                int y = i >> 3;
                int c;
                switch (a.charAt(i)) {
                    case 'X': c = mul(y < 3 ? 0x7CC058 : y < 5 ? 0x5CA040 : 0x3E7C2C, 236 + q.next(40)); break;
                    case 'W': c = 0xF0F0E8; break;
                    case 'b': c = 0x101010; break;
                    case 'm': c = 0x2E5A20; break;
                    case 'f': c = 0x6A4A2A; break;
                    case 'S': c = 0x6A5A8A; break;
                    case 's': c = mul(0x3A2E4E, 230 + q.next(50)); break;
                    case 'E': c = 0xFFD860; break;
                    case 'F': c = 0xFFF0A0; break;
                    default: c = 0;
                }
                o[i] = c;
            }
            SPR[f] = o;
            // непрозрачные отрезки по столбцам, снизу вверх
            for (int u = 0; u < 8; u++) {
                int k = 0, v = 0;
                while (v < 8 && k < 3) {
                    while (v < 8 && o[(7 - v) * 8 + u] == 0) {
                        v++;
                    }
                    int v0 = v;
                    while (v < 8 && o[(7 - v) * 8 + u] != 0) {
                        v++;
                    }
                    if (v > v0) {
                        RUNS[(f * 8 + u) * 3 + k++] = v0 | v << 8;
                    }
                }
            }
        }
    }

    /**
     * Трещины: ломаные линии из середины к краям; стадия k - первые точки (по стадиям 4, 9, 15, 22).
     * Точки - (x, y) клеток 8x8 строкой цифр.
     */
    private static void cracks() {
        String pts = "34" + "43" + "25" + "53" + "62" + "26" + "32" + "45" + "71" + "17" + "21" + "56" + "24"
                + "14" + "20" + "57" + "67" + "03" + "65" + "75" + "70" + "16";
        int[] upto = {0, 4, 9, 15, 22};
        for (int k = 1; k <= 4; k++) {
            for (int i = 0; i < upto[k]; i++) {
                int x = pts.charAt(i * 2) - '0', y = pts.charAt(i * 2 + 1) - '0';
                CRACK[k][y * 8 + x] = 1;
            }
        }
    }

    private static int[] copy(int[] p) {
        int[] o = new int[64];
        System.arraycopy(p, 0, o, 0, 64);
        return o;
    }

    // ================================================================ значки панели

    /**
     * Значок блока 14x14: кубик в изометрии (верх, левый и правый бок разной яркости),
     * вне кубика - 0 (прозрачно). Текселы берутся обратным отображением каждого пикселя.
     */
    static int[] icon(int b) {
        int[] o = new int[14 * 14];
        int[] top = BASE[b * 3], side = BASE[b * 3 + 1];
        int lt = 256, ll = 214, lr = 160;
        for (int py = 0; py < 14; py++) {
            for (int px = 0; px < 14; px++) {
                int x = 2 * px + 1, y = 2 * py + 1;     // центр пикселя в полупикселях
                int c = 0;
                int s = x - 14 + 2 * y, t = 14 - x + 2 * y;   // верх: 0..28
                if (s >= 0 && s < 28 && t >= 0 && t < 28) {
                    c = mul(top[(t * 8 / 28) * 8 + s * 8 / 28], lt);
                } else if (x < 14) {
                    int ss = 2 * x, tt = 2 * y - 14 - x;
                    if (tt >= 0 && tt < 28) {
                        c = mul(side[(tt * 8 / 28) * 8 + ss * 8 / 28], ll);
                    }
                } else {
                    int ss = 2 * (x - 14), tt = 2 * y + x - 42;
                    if (tt >= 0 && tt < 28) {
                        c = mul(side[(tt * 8 / 28) * 8 + ss * 8 / 28], lr);
                    }
                }
                o[py * 14 + px] = c == 0 ? 0 : c | 0xFF000000;
            }
        }
        return o;
    }

    // ================================================================ значки вещей и рука

    /** Значок любой вещи 14x14 (ARGB, 0 - прозрачно): блок - кубиком, остальное - рисунком. */
    static int[] item(int id) {
        if (id > 0 && id < Blk.N) {
            return icon(id);
        }
        int[] o = new int[14 * 14];
        switch (id) {
            case Blk.COALI:
                blob(o, 7, 8, 5, 0x2A2A30, 0x6A6A78);
                dot(o, 5, 9, 0x50505C);
                dot(o, 9, 10, 0x18181C);
                break;
            case Blk.CUI:
                blob(o, 7, 8, 5, 0xB8642A, 0xF4B070);
                dot(o, 9, 10, 0x48A888);
                dot(o, 4, 9, 0x48A888);
                break;
            case Blk.GEMI:
                for (int y = 1; y < 13; y++) {
                    for (int x = 1; x < 13; x++) {
                        int d = Math.abs(2 * x - 13) + Math.abs(2 * y - 13) * 4 / 5;
                        if (d <= 11) {
                            dot(o, x, y, x < 7 ? (y < 7 ? 0xA8F4FF : 0x38C8D8) : (y < 7 ? 0x38C8D8 : 0x1E8CA8));
                        }
                    }
                }
                dot(o, 5, 4, 0xFFFFFF);
                dot(o, 4, 5, 0xFFFFFF);
                break;
            case Blk.CHOP:
                stick(o, 2, 12, 9, 5);
                for (int y = 1; y < 8; y++) {
                    for (int x = 7; x < 13; x++) {
                        if (x - 7 + Math.abs(y - 4) <= 5) {
                            dot(o, x, y, x == 12 || y == 1 || y == 7 ? 0x56565C : (x + y & 3) == 0 ? 0xA8A8B0 : 0x8C8C92);
                        }
                    }
                }
                dot(o, 8, 6, 0xC8B070);
                dot(o, 9, 6, 0xC8B070);
                break;
            case Blk.PICK:
                stick(o, 2, 12, 8, 6);
                line(o, 2, 4, 7, 2, 0xD27434);
                line(o, 7, 2, 12, 5, 0xD27434);
                line(o, 2, 5, 7, 3, 0x9C4E1E);
                line(o, 7, 3, 12, 6, 0x9C4E1E);
                dot(o, 7, 2, 0xF4A462);
                dot(o, 6, 2, 0xF4A462);
                break;
            case Blk.DRILL:
                stick(o, 2, 12, 6, 8);
                line(o, 6, 8, 10, 4, 0xB87040);
                line(o, 7, 8, 11, 4, 0x8A5028);
                line(o, 10, 4, 12, 1, 0x38C8D8);
                line(o, 11, 4, 13, 2, 0x1E8CA8);
                dot(o, 12, 2, 0xE0FFFF);
                break;
            default:
        }
        return o;
    }

    private static void dot(int[] o, int x, int y, int c) {
        if (x >= 0 && y >= 0 && x < 14 && y < 14) {
            o[y * 14 + x] = c | 0xFF000000;
        }
    }

    private static void line(int[] o, int x0, int y0, int x1, int y1, int c) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int k = 0; k <= n; k++) {
            dot(o, x0 + (n == 0 ? 0 : (x1 - x0) * k / n), y0 + (n == 0 ? 0 : (y1 - y0) * k / n), c);
        }
    }

    /** Деревянная рукоять в 2 пикселя. */
    private static void stick(int[] o, int x0, int y0, int x1, int y1) {
        line(o, x0, y0, x1, y1, 0x9A6A38);
        line(o, x0 + 1, y0, x1 + 1, y1, 0x6A4422);
    }

    /** Круглый комок с бликом слева сверху. */
    private static void blob(int[] o, int cx, int cy, int rad, int c, int hi) {
        for (int y = cy - rad; y <= cy + rad; y++) {
            for (int x = cx - rad; x <= cx + rad; x++) {
                int d = (x - cx) * (x - cx) + (y - cy) * (y - cy) * 3 / 2;
                if (d <= rad * rad) {
                    int e = (x - cx + 2) * (x - cx + 2) + (y - cy + 2) * (y - cy + 2);
                    dot(o, x, y, e <= 3 ? hi : d >= rad * rad - 4 ? mul(c, 170) : c);
                }
            }
        }
    }

    /** Рука в правом нижнем углу (W x H, ARGB): кулак и рукав снизу. */
    static final int HAND_W = 30, HAND_H = 34;

    static int[] hand() {
        int[] o = new int[HAND_W * HAND_H];
        for (int y = 0; y < HAND_H; y++) {
            for (int x = 0; x < HAND_W; x++) {
                int c = 0;
                if (y >= 10 && y < 21 && x >= 6 && x < 19) {
                    // кулак: пальцы - полосы, сверху светлее
                    c = y == 10 ? 0xF0C094 : (y == 13 || y == 16) && x < 16 ? 0xB07850 : x == 6 ? 0xB88058 : 0xE0A878;
                    if (x >= 16 && y >= 14 && y < 19) {
                        c = 0xEAB488;   // большой палец
                    }
                }
                int ax = 11 + (y - 18) * 8 / 16;   // рука уходит вправо вниз
                if (y >= 18 && x >= ax && x < ax + 11) {
                    c = y >= 27 ? (y == 27 ? 0x2C3C4E : 0x46607A) : x == ax ? 0xB88058 : 0xD89C6C;
                }
                o[y * HAND_W + x] = c == 0 ? 0 : c | 0xFF000000;
            }
        }
        return o;
    }
}
