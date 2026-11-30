package games.rpg;

/**
 * Карты: строки по одному символу на клетку 16x16, переходы и жители.
 * Символы клеток:
 *  . трава   , цветы   _ тропа   T дерево   b куст   ~ вода   = мост
 *  ^ крыша   # сруб    D дверь   F плетень  o колодец  S камень Жар-цвета  k прилавок
 *  r скала   p столб   Q родник  X стена пещеры  : пол пещеры  c кристалл  x кости
 *  E вход в пещеру   U выход из пещеры   q родник в пещере   h улей
 */
final class World {
    private World() {
    }

    static final int VILLAGE = 0, FOREST = 1, CAVE = 2;
    static final String[] NAME = {"Заречье", "Тёмный лес", "Пещера Лиха"};
    /** Все символы клеток по порядку - индекс картинки в Art. */
    static final String TILES = "._,Tb~=^#DFoSkrpQX:cxEUqh";
    /** Непроходимые клетки. */
    static final String SOLID = "Tb~^#DFoSkrpQXcqh";
    /** Шанс встречи на шаг, % (на тропе вдвое меньше). */
    static final int[] ENC = {0, 9, 11};

    static final String[][] MAP = {
        {
            "TTTTTTTTTTTTTTTT",
            "Tb^^^^.,..^^^^bT",
            "T.##D#....#D##.T",
            "T...__...,__...T",
            "T,...______....T",
            "T......o_..,...T",
            "T,.....S_......T",
            "T...._____..,..T",
            "T.^^^^._..^^^^.T",
            "T.#D##._..##D#.T",
            "T..___.__..._..T",
            "Tkk....__......T",
            "TFFFFFF__FFFFFFT",
            "TTTTTTT__TTTTTTT",
        }, {
            "TTTTTTTTTT__TTTTTTTTTT",
            "TTT,..TTTT__.TTTT,..TT",
            "T.....TT..__...T.....T",
            "T.,....b..__........bT",
            "T.^^^.....__..,....T.T",
            "T.#D#..p..__.........T",
            "T..___________....b..T",
            "T.Q.......__.___....,T",
            "TT..b.....__...__...TT",
            "T,.....T..__.....____T",
            "T..T......__.....,...T",
            "TT.....b..__....b...TT",
            "T,........__.........T",
            "~~~~~~~~~~==~~~~~~~~~~",
            "Th....,...__....,....T",
            "TTh..b....__......b.TT",
            "TTT.......__.......TTT",
            "TTTTTTTTTT_TTTTTTTTTTT",
            "TTTTTTTTT._.TTTTTTTTTT",
            "TTTTTTTTrr_rrTTTTTTTTT",
            "TTTTTTTrrrErrrTTTTTTTT",
            "TTTTTTTTTTTTTTTTTTTTTT",
        }, {
            "XXXXXXXXXXXXXXXX",
            "XXXXX::::::XXXXX",
            "XXXX:c::::::cXXX",
            "XXXX:::::::::XXX",
            "XXXXX:::x:::XXXX",
            "XXXXXXX:::XXXXXX",
            "XX::::::::XXXXXX",
            "XX:XXXXXXXXX:::X",
            "XX:XXX:::::X:c:X",
            "XX::::::q::X:::X",
            "XXXXX::::::::::X",
            "XXXXX:XXXXXXX:XX",
            "X::::::XXXX:::XX",
            "X:c:XX:XXXX:x:XX",
            "X::::X:::::::XXX",
            "XXXXXX::XXXXXXXX",
            "XXXXXX::XXXXXXXX",
            "XXXXXXUUXXXXXXXX",
        }};

    /** Переходы: карта, x, y -> карта, x, y, куда смотреть (0 вниз, 1 вверх, 2 влево, 3 вправо). */
    static final int[][] EXIT = {
        {VILLAGE, 7, 13, FOREST, 10, 1, 0},
        {VILLAGE, 8, 13, FOREST, 11, 1, 0},
        {FOREST, 10, 0, VILLAGE, 7, 12, 1},
        {FOREST, 11, 0, VILLAGE, 8, 12, 1},
        {FOREST, 10, 20, CAVE, 6, 16, 1},
        {CAVE, 6, 17, FOREST, 10, 19, 0},
        {CAVE, 7, 17, FOREST, 10, 19, 0},
    };

    /** Облик жителя на карте. 0..9 - люди (Art.PEOPLE), дальше - особые. */
    static final int L_WOLF = 10, L_LIKHO = 11, L_ROCK = 12, L_CHEST = 13, L_OPEN = 14, L_OVSEY = 15, L_NEST = 16,
        L_NONE = -1;
    /** Сколько обликов (Art.look). */
    static final int LOOKS = 17;

    /** Жители и предметы: карта, x, y, облик. Номер строки = номер для Story.talk. */
    static final int[][] NPC = {
        {VILLAGE, 3, 3, 3},      // 0 Фрол
        {VILLAGE, 12, 3, 5},     // 1 Ульяна
        {VILLAGE, 2, 10, 7},     // 2 Егор
        {VILLAGE, 13, 10, 8},    // 3 Дарья
        {VILLAGE, 3, 11, 4},     // 4 Марфа
        {VILLAGE, 9, 11, 6},     // 5 Степан
        {VILLAGE, 11, 6, 9},     // 6 Петька
        {VILLAGE, 7, 6, L_NONE}, // 7 камень
        {VILLAGE, 7, 5, L_NONE}, // 8 колодец
        {FOREST, 3, 6, 1},       // 9 Агния
        {FOREST, 2, 7, L_NONE},  // 10 родник
        {FOREST, 7, 5, L_NONE},  // 11 столб
        {FOREST, 18, 9, 2},      // 12 Ратко
        {FOREST, 18, 8, L_WOLF}, // 13 волки
        {FOREST, 19, 9, L_WOLF}, // 14
        {FOREST, 18, 10, L_WOLF}, // 15
        {FOREST, 10, 17, L_ROCK}, // 16 валун
        {FOREST, 1, 9, L_CHEST}, // 17 сундук (флаг 0)
        {FOREST, 19, 14, L_CHEST}, // 18 сундук (флаг 1)
        {CAVE, 8, 9, L_NONE},    // 19 родник
        {CAVE, 8, 2, L_LIKHO},   // 20 Лихо
        {CAVE, 1, 13, L_CHEST},  // 21 сундук (флаг 2)
        {CAVE, 14, 8, L_CHEST},  // 22 сундук (флаг 3)
        {FOREST, 3, 14, L_OVSEY}, // 23 пасечник Овсей (побочный сказ)
        {FOREST, 16, 16, L_NEST}, // 24 гнездо шишиг
    };

    static final int[] DX = {0, 0, -1, 1};
    static final int[] DY = {1, -1, 0, 0};

    /** Карты номерами картинок клеток (индекс в TILES): считаются один раз, чтобы не искать символ в каждом кадре. */
    private static byte[][] idx;

    /** Номер картинки клетки (за краем - дерево или стена). */
    static int tileIdx(int m, int x, int y) {
        if (idx == null) {
            idx = new byte[MAP.length][];
            for (int k = 0; k < MAP.length; k++) {
                int w = w(k), h = h(k);
                byte[] b = new byte[w * h];
                for (int j = 0; j < h; j++) {
                    for (int i = 0; i < w; i++) {
                        b[j * w + i] = (byte) Math.max(0, TILES.indexOf(MAP[k][j].charAt(i)));
                    }
                }
                idx[k] = b;
            }
        }
        int w = MAP[m][0].length();
        if (x < 0 || y < 0 || x >= w || y >= MAP[m].length) {
            return m == CAVE ? T_WALL : T_TREE;
        }
        return idx[m][y * w + x];
    }

    /** Номера некоторых клеток в TILES. */
    static final int T_GRASS = 0, T_PATH = 1, T_FLOWERS = 2, T_TREE = 3, T_BUSH = 4, T_WATER = 5, T_BRIDGE = 6,
        T_ROOF = 7, T_LOG = 8, T_DOOR = 9, T_FENCE = 10, T_WALL = 17, T_FLOOR = 18, T_EXITU = 22, T_SPRING2 = 23;

    static int w(int m) {
        return MAP[m][0].length();
    }

    static int h(int m) {
        return MAP[m].length;
    }

    /** Клетка; за краем - дерево (в пещере - стена). */
    static char tile(int m, int x, int y) {
        if (x < 0 || y < 0 || y >= MAP[m].length || x >= MAP[m][0].length()) {
            return m == CAVE ? 'X' : 'T';
        }
        return MAP[m][y].charAt(x);
    }

    static boolean solid(char c) {
        return SOLID.indexOf(c) >= 0;
    }

    static int exitAt(int m, int x, int y) {
        for (int i = 0; i < EXIT.length; i++) {
            int[] e = EXIT[i];
            if (e[0] == m && e[1] == x && e[2] == y) {
                return i;
            }
        }
        return -1;
    }
}
