package games.luchina;

/**
 * Мир «Лучины»: сетка клеток 1x1 м, у каждой - высота пола (единица u = 1/256 м), материал, свет
 * (тёплый от факелов и холодный от рудных жил), область и флаги. Стены - те же клетки, только
 * высокие: мир - карта высот без нависаний (это и для столкновений, и для отсечения невидимого
 * лучами). Строится кодом при запуске, всегда одинаково.
 *
 * Подвижное: решётки и двери (высота клетки «закрыто/открыто»), подъёмник (высота платформы и
 * двери шахты на двух уровнях), пепельные завесы у арен.
 */
final class World {
    /** Размер карты в клетках. */
    static final int MW = 56, MH = 48;
    /** Метр в единицах мира, клетка. */
    static final int M = 256;
    /** Наибольший шаг вверх (0.53 м): ступени по 0.5 м, ящики и бочки выше - препятствия. */
    static final int STEP = 136;
    /** Высота скалы по умолчанию (6 м). */
    static final int CLIFF = 6 * M;

    // материалы
    static final int ROCK = 0, STONE = 1, WOOD = 2, MUD = 3, COBBLE = 4, PLANK = 5, CAVE = 6, IRON = 7,
        RUBBLE = 8, HEARTH = 9, ORE = 10, GRASS = 11, BELL = 12, STAIR = 13;
    /** Базовые цвета материалов (до света и дымки). */
    static final int[] MAT = {
        0x605850, 0x7E7C78, 0x745032, 0x504434, 0x666460, 0x765C3E, 0x4A4644, 0x363A46,
        0x5E5850, 0xA84E1E, 0x3E5A72, 0x405034, 0x706862, 0x846442,
    };

    // флаги клеток
    /** Клетка не рисуется сама (решётка, дверь - рисуются предметом). */
    static final int F_HIDE = 1;
    /** Пепельная завеса (не пройти, пока не войдёшь через неё клавишей 5). */
    static final int F_FOG = 2;

    // области
    static final int R_NONE = 0, R_ROAD = 1, R_YARD = 2, R_BARRACKS = 3, R_FORGE = 4, R_BELFRY = 5, R_DESCENT = 6,
        R_MINE = 7, R_ORE = 8;
    static final String[] REGION = {"", "Подъезд к острогу", "Острожный двор", "Казармы", "Кузня", "Звонничный двор",
        "Спуск", "Штольня", "Рудный зал"};
    /** Под землёй (тёмный фон вместо ночного неба). */
    static boolean underground(int r) {
        return r == R_DESCENT || r == R_MINE || r == R_ORE;
    }

    final int[] h = new int[MW * MH];
    final byte[] mat = new byte[MW * MH];
    final byte[] reg = new byte[MW * MH];
    final byte[] flag = new byte[MW * MH];
    /** Свет клетки: тёплый и холодный (0..255), затенение у стен и углов (AO, 170..255). */
    final byte[] lw = new byte[MW * MH], lc = new byte[MW * MH], ao = new byte[MW * MH];

    // ---------------- светцы, предметы, враги, свет ----------------

    /** Светцы (места отдыха): клетка x, z и названия. */
    static final int[] REST_X = {5, 34, 35}, REST_Z = {4, 23, 33};
    static final String[] REST_NAME = {"Светец у ворот", "Светец в кузне", "Светец в штольне"};

    /** Предметы: вид, клетка. Виды: 0..3 - оружие (номер), 4 - кремень, 5 - живица (+1 заряд). */
    static final int IT_FLINT = 4, IT_FLASK = 5;
    static final int[] ITEM_KIND = {1, 2, 3, 4, 4, 4, 5, 5};
    static final int[] ITEM_X = {25, 49, 45, 43, 24, 45, 2, 36};
    static final int[] ITEM_Z = {7, 11, 25, 16, 32, 42, 30, 42};
    // (живица у провала - на краю, не на дне)

    /** Враги: вид (Defs), клетка, курс (в восьмушках оборота). Последние два - хозяева арен. */
    static final int[] SPAWN = {
        // подъезд
        Defs.DOG, 8, 6, 2, Defs.DOG, 17, 4, 6, Defs.ASH, 24, 4, 6,
        // казармы
        Defs.ASH, 35, 4, 4, Defs.SPEAR, 36, 12, 4, Defs.SHIELD, 39, 15, 4, Defs.BRUTE, 42, 10, 6,
        Defs.SLING, 31, 15, 2, Defs.ASH, 48, 12, 6,
        // кузня
        Defs.ASH, 36, 23, 2, Defs.BRUTE, 44, 22, 6, Defs.SPEAR, 40, 24, 4,
        // двор
        Defs.ASH, 10, 15, 0, Defs.ASH, 20, 25, 4, Defs.SHIELD, 12, 28, 4, Defs.SPEAR, 22, 30, 6, Defs.SLING, 2, 20, 2,
        Defs.DOG, 8, 24, 2,
        // штольня
        Defs.CRAWL, 38, 40, 2, Defs.CRAWL, 41, 39, 6, Defs.CRAWL, 43, 41, 4, Defs.CRAWL, 36, 39, 2, Defs.BRUTE, 44, 40, 6,
        Defs.SPEAR, 41, 33, 6, Defs.ASH, 39, 31, 0, Defs.ASH, 44, 32, 4,
        // хозяева арен
        Defs.BELLMAN, 15, 40, 4, Defs.MISTRESS, 51, 39, 6,
    };

    /** Свет: клетка x, z, сила 0..255, радиус в клетках, 1 - холодный (руда). */
    static final int[] LIGHTS = {
        5, 4, 210, 4, 0, 11, 8, 180, 4, 0, 14, 8, 180, 4, 0, 25, 5, 150, 4, 0,
        33, 3, 160, 4, 0, 37, 9, 170, 4, 0, 37, 16, 160, 4, 0, 43, 13, 170, 4, 0, 48, 10, 150, 3, 0,
        34, 23, 210, 4, 0, 41, 25, 255, 5, 0, 45, 21, 140, 3, 0,
        13, 12, 170, 4, 0, 5, 18, 150, 4, 0, 14, 30, 160, 4, 0, 24, 20, 150, 4, 0, 24, 13, 140, 3, 0, 10, 24, 120, 3, 0,
        8, 37, 170, 4, 0, 22, 37, 170, 4, 0, 10, 45, 150, 4, 0, 20, 45, 150, 4, 0,
        30, 44, 140, 3, 0, 35, 45, 130, 3, 0,
        42, 42, 200, 5, 1, 35, 33, 210, 4, 0, 40, 31, 160, 4, 1, 44, 32, 150, 3, 1,
        48, 34, 180, 5, 1, 53, 43, 180, 5, 1, 48, 43, 150, 4, 0, 53, 34, 150, 4, 0,
    };

    // ---------------- решётки, двери, подъёмник, завесы ----------------

    /** Ворота: 2 клетки (x, z, x, z), откуда открывать (0 - решётка изнутри двора, 1 - засов со двора, 2 - сама после Звонаря). */
    static final int[] GATE = {12, 10, 13, 10, 26, 24, 26, 25, 25, 44, 25, 45};
    static final int GATES = 3;
    /** Высота закрытой решётки/двери над полом. */
    static final int GATE_H = 3 * M;
    final boolean[] gateOpen = new boolean[GATES];

    /** Подъёмник: платформа (44..45, 28..29), дверь шахты наверху z=27, внизу z=30. */
    static final int EL_X = 44, EL_Z0 = 28, EL_TOPDOOR = 27, EL_BOTDOOR = 30;
    static final int EL_TOP = 0, EL_BOT = -6 * M;
    /** Высота платформы сейчас, куда едет (0 - стоит), включён ли ворот. */
    int elH = EL_BOT, elDir;
    boolean elOn;

    /** Завесы: 2 клетки, направление входа (dx, dz), хозяин арены (номер в SPAWN с конца: 0, 1). */
    static final int[] FOG = {14, 35, 15, 35, 0, 1, 46, 39, 46, 40, 1, 0};
    /** Завеса горит (хозяин жив). */
    final boolean[] fogOn = {true, true};

    World() {
        build();
        applyDynamic();
        light();
    }

    static int idx(int x, int z) {
        return z * MW + x;
    }

    private void fill(int x0, int z0, int x1, int z1, int h8, int m, int r) {
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                int i = z * MW + x;
                h[i] = h8 * 32;
                mat[i] = (byte) m;
                if (r >= 0) {
                    reg[i] = (byte) r;
                }
            }
        }
    }

    /** Карта: подъезд, ворота, двор с валом, казармы, кузня, звонница, спуск, штольня, рудный зал. */
    private void build() {
        for (int i = 0; i < h.length; i++) {
            h[i] = CLIFF;
            mat[i] = ROCK;
        }
        // --- подъезд (юг) ---
        fill(1, 1, 27, 8, 0, MUD, R_ROAD);
        fill(1, 1, 7, 2, 0, GRASS, R_ROAD);
        fill(18, 7, 22, 8, 0, GRASS, R_ROAD);
        fill(28, 3, 30, 5, 0, RUBBLE, R_ROAD);       // пролом в частоколе к казармам
        fill(9, 6, 10, 6, 9, PLANK, -1);             // телега
        fill(19, 2, 19, 3, 8, PLANK, -1);
        fill(23, 6, 23, 6, 6, WOOD, -1);             // бочки
        fill(24, 7, 24, 7, 6, WOOD, -1);
        fill(1, 9, 27, 10, 36, WOOD, -1);            // частокол
        // --- двор ---
        fill(4, 11, 25, 33, 0, COBBLE, R_YARD);
        fill(1, 11, 3, 33, 20, STONE, R_YARD);       // вал (по верху ходят)
        fill(7, 31, 7, 32, 4, STAIR, R_YARD);
        fill(6, 31, 6, 32, 8, STAIR, R_YARD);
        fill(5, 31, 5, 32, 12, STAIR, R_YARD);
        fill(4, 31, 4, 32, 16, STAIR, R_YARD);
        fill(15, 22, 16, 23, 8, STONE, -1);          // колодец
        fill(19, 15, 22, 18, 28, STONE, -1);         // разрушенная изба
        fill(8, 16, 9, 16, 8, PLANK, -1);            // воз
        fill(23, 28, 24, 28, 6, WOOD, -1);
        fill(10, 9, 15, 12, 40, STONE, -1);          // надвратные башни
        fill(12, 9, 13, 12, 0, COBBLE, R_YARD);      // проезд
        fill(26, 9, 30, 33, 40, STONE, -1);          // восточная стена двора
        fill(1, 34, 25, 35, 40, STONE, -1);          // северная стена
        fill(14, 34, 15, 35, 0, COBBLE, R_BELFRY);   // проход к звоннице (завеса)
        fill(26, 24, 31, 25, 0, COBBLE, R_FORGE);    // проход двор - кузня
        // --- казармы ---
        fill(29, 2, 40, 6, 0, MUD, R_BARRACKS);
        fill(30, 7, 45, 18, 36, STONE, -1);
        fill(31, 8, 44, 17, 0, PLANK, R_BARRACKS);
        fill(35, 7, 36, 7, 0, PLANK, R_BARRACKS);
        fill(34, 11, 34, 11, 36, STONE, -1);
        fill(34, 14, 34, 14, 36, STONE, -1);
        fill(41, 11, 41, 11, 36, STONE, -1);
        fill(41, 14, 41, 14, 36, STONE, -1);
        fill(31, 9, 32, 9, 4, STAIR, R_BARRACKS);    // лестница на галерею
        fill(31, 10, 32, 10, 8, STAIR, R_BARRACKS);
        fill(31, 11, 32, 11, 12, STAIR, R_BARRACKS);
        fill(31, 12, 32, 12, 16, STAIR, R_BARRACKS);
        fill(31, 13, 32, 17, 20, PLANK, R_BARRACKS); // галерея
        fill(26, 16, 30, 17, 20, PLANK, R_BARRACKS); // уступ над двором (спрыгнуть)
        fill(46, 8, 51, 14, 36, STONE, -1);          // оружейная
        fill(46, 9, 50, 13, 2, PLANK, R_BARRACKS);
        fill(45, 11, 45, 11, 0, PLANK, R_BARRACKS);
        // --- кузня ---
        fill(31, 19, 47, 28, 40, STONE, -1);
        fill(32, 21, 46, 26, 0, STONE, R_FORGE);
        fill(38, 18, 39, 20, 0, STONE, R_FORGE);     // дверь из казарм
        fill(31, 24, 31, 25, 0, COBBLE, R_FORGE);
        fill(40, 26, 42, 26, 8, HEARTH, -1);         // горн
        fill(37, 23, 37, 23, 6, IRON, -1);           // наковальня
        fill(44, 27, 45, 27, 0, STONE, R_FORGE);     // дверь шахты наверху
        fill(44, 28, 45, 29, 0, IRON, R_FORGE);      // платформа подъёмника
        fill(44, 30, 45, 30, -48, CAVE, R_MINE);     // дверь шахты внизу
        // --- звонница ---
        fill(6, 36, 24, 46, 0, COBBLE, R_BELFRY);
        fill(13, 42, 16, 45, 56, BELL, -1);
        fill(8, 38, 8, 38, 40, STONE, -1);
        fill(22, 38, 22, 38, 40, STONE, -1);
        fill(8, 44, 8, 44, 40, STONE, -1);
        fill(22, 44, 22, 44, 40, STONE, -1);
        fill(25, 44, 25, 45, 0, COBBLE, R_DESCENT);  // решётка спуска
        for (int i = 0; i < 12; i++) {
            fill(26 + i, 44, 26 + i, 45, -4 * (i + 1), STAIR, R_DESCENT);
        }
        // --- штольня ---
        fill(36, 43, 37, 43, -48, CAVE, R_MINE);
        fill(34, 38, 45, 42, -48, CAVE, R_MINE);     // первый зал
        fill(37, 40, 37, 40, -40, ROCK, -1);
        fill(43, 39, 43, 39, -44, ROCK, -1);
        fill(34, 41, 35, 42, -112, CAVE, R_MINE);    // провал
        fill(37, 36, 38, 37, -48, CAVE, R_MINE);
        fill(34, 31, 43, 35, -48, CAVE, R_MINE);     // второй зал (светец)
        fill(44, 31, 45, 33, -48, CAVE, R_MINE);     // к подъёмнику
        fill(46, 39, 46, 40, -48, CAVE, R_ORE);      // завеса
        fill(47, 33, 54, 44, -48, CAVE, R_ORE);      // рудный зал
        fill(49, 36, 49, 36, 8, ROCK, -1);
        fill(52, 41, 52, 41, 8, ROCK, -1);
        // рудные жилы на стенах у холодных огней
        oreAround(42, 42);
        oreAround(40, 31);
        oreAround(48, 34);
        oreAround(53, 43);
        oreAround(44, 32);
        // скрытые клетки: решётки, двери, завесы
        for (int g = 0; g < GATES; g++) {
            for (int k = 0; k < 2; k++) {
                int i = idx(GATE[g * 4 + k * 2], GATE[g * 4 + k * 2 + 1]);
                flag[i] |= F_HIDE;
                mat[i] = IRON;
            }
        }
        for (int f = 0; f < 2; f++) {
            for (int k = 0; k < 2; k++) {
                flag[idx(FOG[f * 6 + k * 2], FOG[f * 6 + k * 2 + 1])] |= F_FOG;
            }
        }
        // область скал - по ближайшей открытой клетке (для фона и тумана)
        for (int z = 0; z < MH; z++) {
            for (int x = 0; x < MW; x++) {
                int i = idx(x, z);
                if (reg[i] == 0) {
                    reg[i] = (byte) nearReg(x, z);
                }
            }
        }
    }

    private void oreAround(int cx, int cz) {
        for (int z = cz - 2; z <= cz + 2; z++) {
            for (int x = cx - 2; x <= cx + 2; x++) {
                if (x >= 0 && z >= 0 && x < MW && z < MH && h[idx(x, z)] >= 0 && mat[idx(x, z)] == ROCK) {
                    mat[idx(x, z)] = ORE;
                }
            }
        }
    }

    private int nearReg(int x, int z) {
        for (int r = 1; r < 4; r++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    int xx = x + dx, zz = z + dz;
                    if (xx >= 0 && zz >= 0 && xx < MW && zz < MH && reg[idx(xx, zz)] != 0) {
                        return reg[idx(xx, zz)];
                    }
                }
            }
        }
        return R_ROAD;
    }

    /** Высоты подвижных клеток по состоянию ворот, подъёмника и завес. */
    void applyDynamic() {
        for (int g = 0; g < GATES; g++) {
            for (int k = 0; k < 2; k++) {
                int i = idx(GATE[g * 4 + k * 2], GATE[g * 4 + k * 2 + 1]);
                h[i] = gateOpen[g] ? 0 : GATE_H;
            }
        }
        for (int dz = 0; dz < 2; dz++) {
            for (int dx = 0; dx < 2; dx++) {
                h[idx(EL_X + dx, EL_Z0 + dz)] = elH;
            }
            // двери шахты: открыта та, у которой стоит платформа
            h[idx(EL_X + dz, EL_TOPDOOR)] = elDir == 0 && elH == EL_TOP ? 0 : 40 * 32;
            h[idx(EL_X + dz, EL_BOTDOOR)] = elDir == 0 && elH == EL_BOT ? EL_BOT : 40 * 32;
        }
    }

    /** Свет по клеткам: каждый огонь светит в радиусе, если между ним и клеткой нет стены. */
    private void light() {
        int[] w = new int[MW * MH], c = new int[MW * MH];
        for (int l = 0; l < LIGHTS.length; l += 5) {
            int lx = LIGHTS[l], lz = LIGHTS[l + 1], s = LIGHTS[l + 2], r = LIGHTS[l + 3];
            boolean cold = LIGHTS[l + 4] != 0;
            int ly = h[idx(lx, lz)] + 2 * M;
            int rr = r * r * 16;
            for (int z = lz - r; z <= lz + r; z++) {
                for (int x = lx - r; x <= lx + r; x++) {
                    if (x < 0 || z < 0 || x >= MW || z >= MH) {
                        continue;
                    }
                    int dx = (x - lx) * 4, dz = (z - lz) * 4;
                    int d2 = dx * dx + dz * dz;
                    if (d2 > rr) {
                        continue;
                    }
                    int i = idx(x, z);
                    // открытая клетка рядом со стеной освещает её грань: стене свет не нужен
                    int fy = h[i];
                    if (fy > ly) {
                        continue;
                    }
                    if (!clear(lx * M + 128, lz * M + 128, ly, x * M + 128, z * M + 128, fy + M)) {
                        continue;
                    }
                    int k = 256 - d2 * 256 / rr;
                    int v = s * k >> 8;
                    if (cold) {
                        c[i] += v;
                    } else {
                        w[i] += v;
                    }
                }
            }
        }
        for (int i = 0; i < w.length; i++) {
            lw[i] = (byte) (w[i] > 255 ? 255 : w[i]);
            lc[i] = (byte) (c[i] > 255 ? 255 : c[i]);
        }
        // запечённое контактное затенение пола у стен и в углах (0 мс в кадре)
        for (int z = 0; z < MH; z++) {
            for (int x = 0; x < MW; x++) {
                int i = z * MW + x;
                int hh = h[i];
                int occ = 0;
                if (hc(x - 1, z) > hh + STEP) occ += 20;
                if (hc(x + 1, z) > hh + STEP) occ += 20;
                if (hc(x, z - 1) > hh + STEP) occ += 20;
                if (hc(x, z + 1) > hh + STEP) occ += 20;
                if (hc(x - 1, z - 1) > hh + STEP) occ += 8;
                if (hc(x + 1, z - 1) > hh + STEP) occ += 8;
                if (hc(x - 1, z + 1) > hh + STEP) occ += 8;
                if (hc(x + 1, z + 1) > hh + STEP) occ += 8;
                if (occ > 76) occ = 76;
                ao[i] = (byte) (255 - occ);
            }
        }
    }

    // ---------------- запросы ----------------

    /** Высота клетки (за краем - скала). */
    int hc(int cx, int cz) {
        if (cx < 0 || cz < 0 || cx >= MW || cz >= MH) {
            return CLIFF;
        }
        return h[cz * MW + cx];
    }

    /** Пол под точкой (u). */
    int floorAt(int x, int z) {
        return hc(x >> 8, z >> 8);
    }

    int regionAt(int x, int z) {
        int cx = x >> 8, cz = z >> 8;
        if (cx < 0 || cz < 0 || cx >= MW || cz >= MH) {
            return R_NONE;
        }
        return reg[cz * MW + cx];
    }

    /** Нельзя стоять: круг радиуса r (квадрат) задевает клетку выше y + STEP или горящую завесу. */
    boolean blocked(int x, int z, int y, int r) {
        int x0 = (x - r) >> 8, x1 = (x + r) >> 8, z0 = (z - r) >> 8, z1 = (z + r) >> 8;
        int lim = y + STEP;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                if (cx < 0 || cz < 0 || cx >= MW || cz >= MH) {
                    return true;
                }
                int i = cz * MW + cx;
                if (h[i] > lim) {
                    return true;
                }
                if ((flag[i] & F_FOG) != 0 && fogOn[fogOf(cx, cz)]) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Пол под кругом: самая высокая клетка, которую он задевает (не выше y + STEP). */
    int standH(int x, int z, int y, int r) {
        int x0 = (x - r) >> 8, x1 = (x + r) >> 8, z0 = (z - r) >> 8, z1 = (z + r) >> 8;
        int lim = y + STEP, best = Integer.MIN_VALUE;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                int v = hc(cx, cz);
                if (v <= lim && v > best) {
                    best = v;
                }
            }
        }
        return best == Integer.MIN_VALUE ? floorAt(x, z) : best;
    }

    /** Под кругом есть провал глубже drop (враги к краю не подходят). */
    boolean ledge(int x, int z, int y, int r, int drop) {
        int x0 = (x - r) >> 8, x1 = (x + r) >> 8, z0 = (z - r) >> 8, z1 = (z + r) >> 8;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                if (hc(cx, cz) < y - drop) {
                    return true;
                }
            }
        }
        return false;
    }

    int fogOf(int cx, int cz) {
        return cx >= 40 ? 1 : 0;
    }

    /**
     * Прямая видимость от (x0, y0, z0) до (x1, y1, z1): шагами по 1/4 м, клетка выше линии - стена.
     * Для света, глаз врагов и камеры.
     */
    boolean clear(int x0, int z0, int y0, int x1, int z1, int y1) {
        int dx = x1 - x0, dz = z1 - z0, dy = y1 - y0;
        int n = (Mth.abs(dx) + Mth.abs(dz)) >> 6;
        if (n < 1) {
            n = 1;
        }
        int pc = -1;
        for (int k = 1; k < n; k++) {
            int x = x0 + dx * k / n, z = z0 + dz * k / n;
            int c = (z >> 8) * MW + (x >> 8);
            if (c == pc) {
                continue;
            }
            pc = c;
            if (x < 0 || z < 0 || (x >> 8) >= MW || (z >> 8) >= MH) {
                return false;
            }
            int y = y0 + dy * k / n;
            if (h[c] > y) {
                return false;
            }
        }
        return true;
    }

    /** Подъёмник: в пути - сдвинуть платформу (u за шаг); вернуть true, если доехал. */
    boolean elevatorStep(int v) {
        if (elDir == 0) {
            return false;
        }
        elH += elDir * v;
        boolean done = false;
        if (elDir > 0 && elH >= EL_TOP) {
            elH = EL_TOP;
            done = true;
        } else if (elDir < 0 && elH <= EL_BOT) {
            elH = EL_BOT;
            done = true;
        }
        if (done) {
            elDir = 0;
        }
        applyDynamic();
        return done;
    }

    /** На платформе ли точка. */
    static boolean onLift(int x, int z) {
        int cx = x >> 8, cz = z >> 8;
        return cx >= EL_X && cx <= EL_X + 1 && cz >= EL_Z0 && cz <= EL_Z0 + 1;
    }

    /** Отпечаток карты (высоты, материалы, свет). */
    int crc(int c) {
        c = games.Crc.ints(c, h, 0, h.length);
        c = games.Crc.bytes(c, mat, 0, mat.length);
        c = games.Crc.bytes(c, lw, 0, lw.length);
        return games.Crc.bytes(c, lc, 0, lc.length);
    }
}
