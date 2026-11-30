package games.rogue;

/**
 * Пиксельные картинки 8x8, нарисованные строками: один символ - одна точка, '.' - прозрачно.
 * Буква - цвет из палитры PAL/RGB; 'X' подменяется цветом (зелья, кольца, одежда героя);
 * цифры 1-9 в клетках - цвета оформления уровня (THEME), так одна кладка служит всем глубинам.
 *
 * Картинки сразу превращаются в массивы точек int[64] (ARGB, 0 - прозрачно) - они копируются в
 * кадр без drawImage. Для каждой есть копии по освещённости: 0-3 - от героя к краю поля зрения
 * (100/90/81/72 %), 4 - «память» (тускло и в синеву), 5 - тёплый свет факела.
 */
final class Art {
    static final String PAL = "kwlhdrRoyYnNsgGbBcpPmevAXSDFfCqjMuULOKTtZziIa";
    static final int[] RGB = {
        0x000000, 0xFFFFFF, 0xC8C8C8, 0x8C8C8C, 0x505050, 0xE83030, 0x901818, 0xFF9020,
        0xFFE040, 0xB08020, 0x9A6430, 0x5E3C1C, 0xF0C498, 0x50D040, 0x287A28, 0x4878FF,
        0x243C90, 0x60E8F0, 0xC060F0, 0x683090, 0xF090B0, 0xC8D8A8, 0xF0E0B0, 0xB0A088,
        0xFF00FF, 0x847660, 0x463C30, 0x3E3832, 0x4E463E, 0x2C2824, 0x3A3530, 0x14100C,
        0x4A3A22, 0x6A5634, 0x2E2416, 0xE04818, 0xFFB040, 0x6A1C0C, 0x40E8C8, 0xD0E8D8,
        0x9A3AC0, 0x5A2878, 0x707880, 0xA8B0B8, 0xFF5050,
    };

    /**
     * Цвета оформлений: 1-3 стена (свет, середина, шов), 4-6 пол (основа, тень, блик),
     * 7-8 коридор, 9 - примета (мох, кристалл, кость, угли).
     */
    static final int[][] THEME = {
        {0xB0A088, 0x847660, 0x463C30, 0x3E3832, 0x343029, 0x4E463E, 0x2C2824, 0x1E1A16, 0x5C6A3C},
        {0x8CA070, 0x5E7048, 0x2E3820, 0x34402A, 0x2A3422, 0x445236, 0x2A3022, 0x1C2216, 0x7AB048},
        {0x8A86B0, 0x5C5884, 0x2C2A44, 0x2A2838, 0x22202E, 0x363448, 0x24222E, 0x18161F, 0x60E8F0},
        {0xB4B8BC, 0x7C8288, 0x363A40, 0x383A3C, 0x2C2E30, 0x484A4C, 0x2A2C2E, 0x1C1E20, 0xF0ECDC},
        {0xA0604C, 0x703C30, 0x341A16, 0x3A2420, 0x2E1C18, 0x4A2E28, 0x2E1C18, 0x1E1210, 0xFF7020},
        {0x9C88B4, 0x6A5486, 0x30243E, 0x2E2638, 0x241E2C, 0x3C3248, 0x261F2E, 0x18141E, 0x50E060},
    };

    // клетки (индексы в TILE)
    static final int T_WALL = 0, T_TORCH = 3, T_FLOOR = 4, T_CORR = 7, T_DOOR = 9, T_ODOOR = 10, T_STAIRS = 11,
        T_MUD = 12, T_LAVA = 13, T_SHROOM = 15, TCOUNT = 16;

    static final String[] TILE = {
        // 0 стена: кладка
        "11113111" + "22223222" + "22223222" + "33333333" + "13111111" + "23222222" + "23222222" + "33333333",
        // 1 стена с трещиной
        "11113111" + "22232222" + "22322223" + "33333333" + "13111311" + "23223222" + "23232222" + "33333333",
        // 2 стена с приметой (мох, кристаллы, кости, угли)
        "11113111" + "29223222" + "99923229" + "33933333" + "13111111" + "23222922" + "23229992" + "33333933",
        // 3 стена с факелом (держатель; пламя - отдельно, оно движется)
        "11113111" + "22223222" + "22223222" + "33333333" + "131hh111" + "232dd222" + "2322d222" + "33333333",
        // 4 пол
        "44444444" + "44644444" + "44444454" + "44444444" + "44445444" + "46444444" + "44444444" + "44444464",
        // 5 пол: плита с трещиной
        "45444444" + "44544464" + "44454444" + "44445444" + "64444544" + "44444454" + "44464444" + "44444444",
        // 6 пол: камешки
        "44444444" + "44464444" + "44656444" + "44464444" + "44444464" + "44444656" + "45444464" + "44444444",
        // 7 коридор
        "77777777" + "78777777" + "77777877" + "77777777" + "77877777" + "77777787" + "77777777" + "78777777",
        // 8 коридор
        "77777777" + "77787777" + "77777777" + "87777777" + "77777778" + "77777777" + "77787777" + "77777777",
        // 9 закрытая дверь
        "33333333" + "3nnNnnN3" + "3nnNnnN3" + "3nnNnnN3" + "3nnNnyN3" + "3nnNnnN3" + "3nnNnnN3" + "33333333",
        // 10 открытая дверь
        "33333333" + "N4444443" + "N4444443" + "N4444543" + "N4444443" + "N4544443" + "N4444443" + "N4444443",
        // 11 лестница вниз
        "yyyyyyyy" + "YYYYYYYY" + "jyyyyyyj" + "jYYYYYYj" + "jjyyyyjj" + "jjYYYYjj" + "jjjyyjjj" + "jjjjjjjj",
        // 12 топь
        "MMMuMMMM" + "MUMMMMuM" + "MMMMUMMM" + "uMMMhMMM" + "MMMuMMUM" + "MUMMMMMM" + "MMhMMuMM" + "MuMMUMMM",
        // 13 жар, кадр 1
        "LLKLLLOL" + "LOLLKLLL" + "KLLOLLLK" + "LLLLLOLL" + "LOLKLLLL" + "LLLLOLKL" + "KLOLLLLL" + "LLLLKLOL",
        // 14 жар, кадр 2
        "LOLLKLLL" + "LLLOLLKL" + "LKLLLOLL" + "OLLLKLLL" + "LLOLLLLO" + "KLLLLOLL" + "LLLKLLOL" + "OLLLLLKL",
        // 15 светящийся гриб на полу
        "44444444" + "444TT444" + "44TTTT44" + "444tt444" + "444tt444" + "44444T44" + "4444TTT4" + "44444t44",
    };

    /** Пламя факела 4x4, три кадра (рисуется поверх держателя). */
    static final String[] FLAME = {
        ".y.." + ".yo." + "oyoo" + ".ro.",
        "..y." + ".oy." + ".oyo" + ".or.",
        ".y.." + "oyy." + ".yoo" + "..r.",
    };

    // картинки существ и вещей (индексы в SPR)
    static final int HERO = 0, MON = 1, GOLD = 20, POTION = 21, SCROLL = 22, WEAPON = 23, ARMOR_SOFT = 29,
        ARMOR_MAIL = 30, FLOWER = 31, RING = 32, NEEDLE = 33, COUNT = 34;

    static final String[] SPR = {
        // 0 герой (X - одежда, цвет по происхождению)
        "..rrr..l" + ".rrrrr.l" + "..sss..l" + ".XXXXXYY" + "s.XXX.s." + "..XXX..." + "..X.X..." + ".NN.NN..",
        // 1 крыса
        "........" + "........" + "....hh.." + "..hhhhh." + ".hhhhhrh" + "mhhhhhhk" + "m.h.h..." + ".m......",
        // 2 анчутка
        "h......h" + ".hPPPPh." + ".PrPPrP." + "..PPPP.." + ".PPPPPP." + "P.PPPP.P" + "..P..P.p" + ".PP..PPp",
        // 3 кикимора
        "..gggg.." + ".gGeeGg." + ".GkeekG." + "g.eeee.g" + "G.nnnn.G" + ".ennnne." + "..nnnn.." + ".nn..nn.",
        // 4 болотник
        "..g..g.." + "..gGGg.." + ".gGyGyg." + ".gGGGGg." + "gGGkkGGg" + "gGgGGgGg" + ".GGGGGG." + "NNNNNNNN",
        // 5 домовой
        "..NNNN.." + ".NssssN." + ".skssks." + ".llllll." + "rrllllrr" + "r.llll.r" + "..rrrr.." + ".NN..NN.",
        // 6 леший
        "G.gGg.G." + "GgGgGgGG" + ".GnnnnG." + ".nynnyn." + "N.nnnn.N" + ".NnnnnN." + "..n..n.." + ".NN..NN.",
        // 7 полудница
        "..yyy..." + ".yyssy.." + ".ysssy.l" + "..www..l" + ".wwwwwsl" + "w.www.l." + ".wwwww.." + "wwwwwww.",
        // 8 упырь
        "..eeee.." + ".eeeeee." + ".ereere." + ".eekkee." + "RRRRRRRR" + "R.RRRR.R" + "e.RRRR.e" + "..R..R..",
        // 9 водяной
        ".b.bb.b." + "..bbbb.." + ".bwbbwb." + ".bbbbbb." + "bGGGGGGb" + "b.GGGG.b" + "..bbbb.." + ".cc..cc.",
        // 10 огненный змей
        ".....ooo" + "....okoo" + "....oo.r" + "...oo..." + "..oyo..." + ".oyo..oo" + ".oo.oyo." + "..ooo...",
        // 11 волколак
        "d.....d." + "dh...hd." + "hhhhhhh." + "hrhhhrh." + "hhhkhhh." + ".hwwwh.." + "dhhhhhd." + "d.h.h.d.",
        // 12 лихо одноглазое
        ".NNNNNN." + "NnnnnnnN" + "NnwwwwnN" + "NnwkkwnN" + "NnwwwwnN" + "NnnnnnnN" + ".nRRRRn." + ".nn..nn.",
        // 13 моровая дева
        "..PPPP.." + ".PeeeeP." + ".PkeekP." + "g.PeeP.g" + ".PPPPPP." + "gPpPPpPg" + ".PPPPPP." + "PPPPPPPP",
        // 14 Кощей
        ".y.y.y.." + ".yyyyy.." + ".wkwkw.." + ".wwwww.." + "RRwkwRRl" + "RRRRRRRl" + "R.RRR.Rl" + "RRRRRRRl",
        // 15 шиш: крикун с разинутым ртом
        "h......h" + "hd....dh" + ".dddddd." + ".dadda.d" + ".dkkkkd." + "..dkkd.." + ".dd..dd." + "d......d",
        // 16 игоша: бледный дух с большими глазами
        "...cc..." + "..cwwc.." + ".cwkwkc." + ".cwwwwc." + "..cwwc.." + ".cwwwwc." + "c.cwwc.c" + "..c..c..",
        // 17 бука: тёмный ком с жёлтыми глазами
        "..NNNN.." + ".NnnnnN." + "NnynnynN" + "NnnnnnnN" + "NnwnnwnN" + ".NnnnnN." + ".NN..NN." + "........",
        // 18 истукан: каменный идол с красными глазами
        "..IIII.." + ".IiiiiI." + ".IrIIrI." + ".IiiiiI." + ".IiddiI." + ".IiiiiI." + "..IiiI.." + ".IIIIII.",
        // 19 мара: лиловая тень
        "..ZZZ..." + ".ZwZwZ.." + ".ZZZZZ.." + "..zZZz.." + ".zZZZZz." + "zZzZzZz." + ".z.z.z.z" + "z.z.z...",
        // 20 золото
        "........" + "........" + "....yy.." + "..yyYy.." + ".yYyyyy." + "yyyyYyyy" + "YyYyyYyY" + "........",
        // 21 зелье (X - цвет)
        "...NN..." + "...ll..." + "...ll..." + "..lXXl.." + ".lXXXXl." + ".lXwXXl." + ".lXXXXl." + "..llll..",
        // 22 свиток
        "........" + "YvvvvvvY" + ".vhhhhv." + ".vvvvvv." + ".vhhhvv." + ".vvvvvv." + "YvvvvvvY" + "........",
        // 23 нож
        "........" + "......l." + ".....lw." + "....lw.." + "...lw..." + "..N....." + ".N......" + "........",
        // 24 кистень
        ".....hh." + "....hlhh" + "....hhh." + "...h...." + "..N....." + ".N......" + "N......." + "........",
        // 25 топор
        "..lll..." + ".lwllN.." + ".llllN.." + "..lllN.." + ".....N.." + ".....N.." + ".....N.." + ".....N..",
        // 26 булава
        "...h...." + "..hlh..." + ".hlwlh.." + "..hlh..." + "...h...." + "...N...." + "...N...." + "...N....",
        // 27 меч
        ".......w" + "......wl" + ".....wl." + "....wl.." + ".Y.wl..." + "..Yl...." + ".NYY...." + "N.......",
        // 28 секира
        "..lll..." + ".lwllN.." + "lwlllN.." + "lllllN.." + ".lll.N.." + ".....N.." + ".....N.." + ".....N..",
        // 29 мягкий доспех
        ".nn..nn." + "nnnnnnnn" + "nnNnnNnn" + ".nnnnnn." + ".nNnnNn." + ".nnnnnn." + ".nNnnNn." + ".nnnnnn.",
        // 30 кольчуга
        ".hh..hh." + "hlhlhlhh" + "hhlhlhlh" + ".lhlhlh." + ".hlhlhl." + ".lhlhlh." + ".hlhlhl." + ".hhhhhh.",
        // 31 цвет папоротника
        ".y.y.y.." + "..ror..." + ".royor.." + "..ror..." + "y..G..y." + "..GGG..." + ".G.G.G.." + "...G....",
        // 32 кольцо (X - металл)
        "........" + "...ww..." + "..XcwX.." + ".XX..XX." + ".X....X." + ".XX..XX." + "..XXXX.." + "........",
        // 33 Кощеева игла
        "......lw" + ".....lwl" + "....lwl." + "...lwl.." + "..lwl..." + ".gwl...." + "ggl....." + "gg......",
    };

    /** Цвет одежды героя по происхождению. */
    static final int[] CLS_RGB = {0x4878FF, 0xC83C28, 0x40B040, 0x606870};

    private Art() {
    }

    /** Цвет «по памяти»: яркость, приглушённая и сдвинутая в синеву. */
    static int dim(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        int l = (r * 3 + g * 6 + b) / 10;
        int v = l * 45 / 100;
        return (v + 10) << 16 | (v + 14) << 8 | (v + 34);
    }

    /**
     * Множители каналов (из 256) по освещённости: 0 - у героя, тепло и ярко; 1 - чуть теплее
     * обычного; 2 - ровный свет; 3 - край зрения, прохладнее и темнее; 5 - факел, теплее всего.
     */
    private static final int[] MR = {290, 262, 224, 182, 0, 306}, MG = {268, 248, 220, 186, 0, 272},
        MB = {236, 228, 214, 196, 0, 214};

    /** Цвет при освещённости lev (0-5, см. описание класса). */
    static int light(int c, int lev) {
        if (lev == 4) {
            return dim(c);
        }
        int r = Math.min(255, ((c >> 16) & 255) * MR[lev] >> 8);
        int g = Math.min(255, ((c >> 8) & 255) * MG[lev] >> 8);
        int b = Math.min(255, (c & 255) * MB[lev] >> 8);
        return r << 16 | g << 8 | b;
    }

    /** Точки картинки: ARGB, прозрачное - 0; th - оформление для цифр, xcol - цвет 'X'. */
    static int[] px(String p, int xcol, int th, int lev) {
        int[] out = new int[64];
        int[] slot = THEME[th];
        for (int i = 0; i < 64; i++) {
            char ch = p.charAt(i);
            if (ch == '.') {
                continue;
            }
            int c = ch >= '1' && ch <= '9' ? slot[ch - '1'] : ch == 'X' ? xcol : RGB[PAL.indexOf(ch)];
            out[i] = 0xFF000000 | light(c, lev);
        }
        return out;
    }

    /** Все шесть освещённостей одной картинки. */
    static int[][] levels(String p, int xcol, int th) {
        int[][] r = new int[6][];
        for (int l = 0; l < 6; l++) {
            r[l] = px(p, xcol, th, l);
        }
        return r;
    }

    /** Пламя: 16 точек кадра f. */
    static int[] flame(int f) {
        int[] out = new int[16];
        String p = FLAME[f];
        for (int i = 0; i < 16; i++) {
            char ch = p.charAt(i);
            if (ch != '.') {
                out[i] = 0xFF000000 | RGB[PAL.indexOf(ch)];
            }
        }
        return out;
    }
}
