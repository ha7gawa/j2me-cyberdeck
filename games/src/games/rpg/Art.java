package games.rpg;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Все картинки игры рисуются кодом один раз при запуске (или при первой надобности):
 * клетки карты - примитивами Graphics на изменяемых Image 16x16, к ним - накладки с прозрачностью
 * (кромка травы у тропы, пена у берега, тень под деревом и стеной), вода - в два кадра;
 * люди - по частям (голова, волосы, одежда, ноги) в массив пикселей с прозрачностью и тенью у ног;
 * портреты 32x32 - лицо, волосы, приметы и плечи по той же таблице; враги - из строк-рисунков 16x16
 * (символ = цвет), с обводкой и целым увеличением в 2-3 раза для боя; фон боя - по виду места.
 */
final class Art {
    private Art() {
    }

    static Image[] tile;
    /** Вторая трава и второй пол пещеры (чтобы не было «обоев»), второй кадр воды. */
    static Image grass2, floor2, water2;
    /** Накладки: кромка травы [сторона 0 верх, 1 низ, 2 лево, 3 право], пена [сторона], тень сверху. */
    static Image[] edge, foam;
    static Image shade;
    /** Мирон: [направление*3 + кадр], кадры: стоит, шаг, шаг другой ногой. */
    static Image[] hero;
    /** Жители 0..9 (лицом вниз) и особые облики 10..16 (волк, Лихо, валун, сундук, открытый сундук, Овсей, гнездо). */
    static Image[] look;
    /** Жители, повёрнутые к герою: [облик*4 + направление], рисуются при первом разговоре. */
    private static Image[] turned;
    /** Портреты 32x32: 0..9 люди, 10 Овсей, 11 Лихо. */
    static Image[] face;
    /** Враги для боя (увеличенные), по номеру врага в Data. */
    static Image[] enemy;
    /** Значки состояний 5x5: сон, яд, корни, наговор, заслон, оберег, метка. */
    static Image[] icon;
    static final int I_SLEEP = 0, I_POIS = 1, I_ROOT = 2, I_BUFF = 3, I_GUARD = 4, I_CHARM = 5, I_MARK = 6;
    /** Фоны боя по виду (0 лес, 1 пещера, 2 гнездо, 3 логово Лиха) для высоты поля bgH. */
    private static final Image[] bg = new Image[4];
    private static int bgH;

    static void init() {
        if (tile != null) {
            return;
        }
        tile = new Image[World.TILES.length()];
        for (int i = 0; i < tile.length; i++) {
            tile[i] = tileImage(World.TILES.charAt(i), 0);
        }
        grass2 = tileImage('.', 1);
        floor2 = tileImage(':', 1);
        water2 = tileImage('~', 1);
        edge = new Image[4];
        foam = new Image[4];
        for (int d = 0; d < 4; d++) {
            edge[d] = Image.createRGBImage(side(d, 0), 16, 16, true);
            foam[d] = Image.createRGBImage(side(d, 1), 16, 16, true);
        }
        int[] sh = new int[256];
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 16; x++) {
                if (((x + y) & 1) == 0 || y == 0) {
                    sh[y * 16 + x] = 0xFF101814;
                }
            }
        }
        shade = Image.createRGBImage(sh, 16, 16, true);
        hero = new Image[12];
        for (int d = 0; d < 4; d++) {
            for (int f = 0; f < 3; f++) {
                int[] px = person(0, d == 3 ? 2 : d, f == 2 && d >= 2 ? 0 : f == 0 ? 0 : 1);
                if (d == 3 || (f == 2 && d < 2)) {
                    mirror(px, 16, 16);
                }
                feetShadow(px);
                hero[d * 3 + f] = Image.createRGBImage(px, 16, 16, true);
            }
        }
        look = new Image[World.LOOKS];
        turned = new Image[World.LOOKS * 4];
        for (int i = 0; i < 10; i++) {
            look[i] = personImage(i, 0);
        }
        look[World.L_OVSEY] = personImage(10, 0);
        look[World.L_WOLF] = Image.createRGBImage(sprite(0, 0), 16, 16, true);
        look[World.L_LIKHO] = Image.createRGBImage(sprite(6, 0), 16, 16, true);
        look[World.L_ROCK] = Image.createRGBImage(thing(0), 16, 16, true);
        look[World.L_CHEST] = Image.createRGBImage(thing(1), 16, 16, true);
        look[World.L_OPEN] = Image.createRGBImage(thing(2), 16, 16, true);
        look[World.L_NEST] = Image.createRGBImage(thing(3), 16, 16, true);
        face = new Image[12];
        for (int i = 0; i < 11; i++) {
            face[i] = Image.createRGBImage(portrait(i), 32, 32, true);
        }
        face[11] = Image.createRGBImage(likho(), 32, 32, true);
        enemy = new Image[Data.EN_NAME.length];
        for (int i = 0; i < enemy.length; i++) {
            int s = Data.EN_SCALE[i];
            enemy[i] = Image.createRGBImage(scale(sprite(Data.EN_ART[i], Data.EN_TINT[i]), 16, 16, s),
                16 * s, 16 * s, true);
        }
        icon = new Image[ICONS.length];
        for (int i = 0; i < icon.length; i++) {
            icon[i] = Image.createRGBImage(pattern(ICONS[i], ICON_COL[i], 5), 5, 5, true);
        }
    }

    private static Image personImage(int who, int dir) {
        int[] px = person(who, dir == 3 ? 2 : dir, 0);
        if (dir == 3) {
            mirror(px, 16, 16);
        }
        feetShadow(px);
        return Image.createRGBImage(px, 16, 16, true);
    }

    /** Облик жителя, смотрящего в сторону dir (люди и Овсей поворачиваются, остальные - нет). */
    static Image lookDir(int l, int dir) {
        if (dir == 0 || l < 0 || (l >= 10 && l != World.L_OVSEY)) {
            return look[l];
        }
        Image im = turned[l * 4 + dir];
        if (im == null) {
            im = personImage(l == World.L_OVSEY ? 10 : l, dir);
            turned[l * 4 + dir] = im;
        }
        return im;
    }

    // ---------- Клетки ----------
    private static void rect(Graphics g, int c, int x, int y, int w, int h) {
        g.setColor(c);
        g.fillRect(x, y, w, h);
    }

    private static void dots(Graphics g, int c, int[] t) {
        g.setColor(c);
        for (int i = 0; i < t.length; i += 2) {
            g.fillRect(t[i], t[i + 1], 1, 1);
        }
    }

    private static void grass(Graphics g, int v) {
        rect(g, 0x4CA040, 0, 0, 16, 16);
        g.setColor(0x3A8A32);
        int[] t = v == 0 ? new int[] {2, 3, 9, 1, 12, 7, 5, 10, 1, 13, 10, 13}
            : new int[] {4, 2, 13, 3, 8, 8, 2, 11, 12, 12, 6, 14};
        for (int i = 0; i < t.length; i += 2) {
            g.drawLine(t[i], t[i + 1], t[i], t[i + 1] + 1);
            g.drawLine(t[i] + 1, t[i + 1] - 1, t[i] + 1, t[i + 1]);
        }
        dots(g, 0x68B850, v == 0 ? new int[] {6, 5, 14, 10, 3, 8, 9, 14} : new int[] {10, 6, 1, 5, 7, 12, 14, 15});
    }

    private static void floor(Graphics g, int v) {
        rect(g, 0x6A5E50, 0, 0, 16, 16);
        g.setColor(0x584C40);
        int[] t = v == 0 ? new int[] {2, 2, 9, 4, 13, 1, 5, 9, 12, 11, 3, 14, 8, 13}
            : new int[] {4, 1, 11, 6, 1, 8, 7, 11, 13, 14, 9, 2};
        for (int i = 0; i < t.length; i += 2) {
            g.fillRect(t[i], t[i + 1], 2, 1);
        }
        dots(g, 0x7E7262, v == 0 ? new int[] {2, 1, 9, 3, 5, 8, 12, 10} : new int[] {4, 0, 11, 5, 7, 10, 13, 13});
    }

    private static void rock(Graphics g) {
        rect(g, 0x6E6A60, 0, 0, 16, 16);
        rect(g, 0x8C887C, 1, 1, 7, 5);
        rect(g, 0x8C887C, 9, 8, 6, 5);
        rect(g, 0xA8A498, 1, 1, 7, 1);
        rect(g, 0xA8A498, 9, 8, 6, 1);
        g.setColor(0x4C4840);
        g.drawLine(0, 7, 8, 7);
        g.drawLine(8, 0, 8, 7);
        g.drawLine(3, 15, 9, 13);
        g.drawLine(15, 6, 9, 7);
    }

    private static void ring(Graphics g, boolean cave) {
        if (cave) {
            floor(g, 0);
        } else {
            grass(g, 0);
        }
        g.setColor(0x6A6A70);
        g.fillArc(1, 2, 14, 13, 0, 360);
        g.setColor(0xA8A8B0);
        g.fillArc(1, 2, 14, 12, 0, 360);
        g.setColor(0x2E7AC0);
        g.fillArc(3, 4, 10, 9, 0, 360);
        g.setColor(0x50B0F0);
        g.fillArc(4, 5, 8, 6, 0, 360);
        rect(g, 0xF8F8F8, 6, 6, 2, 1);
        rect(g, 0xF8F8F8, 9, 9, 1, 1);
    }

    private static void water(Graphics g, int v) {
        rect(g, 0x2860C0, 0, 0, 16, 16);
        rect(g, 0x2458B4, 0, 8, 16, 8);
        g.setColor(0x5A94E0);
        int o = v * 2;
        g.drawLine(1 + o, 3, 5 + o, 3);
        g.drawLine(9 - o, 7, 13 - o, 7);
        g.drawLine(3 + o, 12, 7 + o, 12);
        g.drawLine(11 - o, 14, 14 - o, 14);
        dots(g, 0xB0D0F8, new int[] {3 + o, 2, 11 - o, 6, 5 + o, 11});
    }

    private static Image tileImage(char c, int v) {
        Image im = Image.createImage(16, 16);
        Graphics g = im.getGraphics();
        if (c == '.') {
            grass(g, v);
        } else if (c == ':') {
            floor(g, v);
        } else if (c == '~') {
            water(g, v);
        } else {
            drawTile(g, c);
        }
        return im;
    }

    private static void drawTile(Graphics g, char c) {
        switch (c) {
            case ',':
                grass(g, 1);
                rect(g, 0x2E7A2A, 3, 6, 1, 2);
                rect(g, 0xE04040, 2, 4, 3, 2);
                rect(g, 0xF8A0A0, 3, 4, 1, 1);
                rect(g, 0x2E7A2A, 11, 10, 1, 2);
                rect(g, 0xF0E040, 10, 8, 3, 2);
                rect(g, 0xF8F8F8, 6, 12, 2, 2);
                rect(g, 0x8060E0, 12, 2, 2, 2);
                break;
            case '_':
                rect(g, 0xC8A46C, 0, 0, 16, 16);
                g.setColor(0xA88850);
                g.fillRect(3, 4, 2, 1);
                g.fillRect(11, 2, 2, 1);
                g.fillRect(8, 10, 2, 1);
                g.fillRect(2, 13, 2, 1);
                g.fillRect(13, 12, 1, 1);
                dots(g, 0xDCBC88, new int[] {4, 3, 12, 1, 9, 9, 3, 12, 14, 7, 6, 7});
                break;
            case 'T':
                grass(g, 0);
                g.setColor(0x2E6A28);
                g.fillArc(2, 10, 13, 6, 0, 360);
                rect(g, 0x5A3418, 6, 10, 4, 6);
                rect(g, 0x7A4A24, 6, 10, 1, 6);
                g.setColor(0x14481E);
                g.fillArc(0, 0, 16, 13, 0, 360);
                g.setColor(0x1E6A2A);
                g.fillArc(1, 0, 13, 11, 0, 360);
                g.setColor(0x2E8A3A);
                g.fillArc(3, 1, 8, 6, 0, 360);
                dots(g, 0x4AA84A, new int[] {5, 2, 7, 3, 4, 4, 9, 2});
                dots(g, 0x0E3818, new int[] {12, 8, 10, 10, 3, 9});
                break;
            case 'b':
                grass(g, 1);
                g.setColor(0x1A5420);
                g.fillArc(1, 4, 14, 12, 0, 360);
                g.setColor(0x256E2C);
                g.fillArc(1, 3, 13, 11, 0, 360);
                g.setColor(0x3A903E);
                g.fillArc(4, 5, 6, 5, 0, 360);
                rect(g, 0xD02828, 10, 9, 2, 2);
                rect(g, 0xD02828, 5, 11, 2, 2);
                rect(g, 0xF8A0A0, 10, 9, 1, 1);
                break;
            case '=':
                rect(g, 0x2860C0, 0, 0, 16, 16);
                rect(g, 0x9A6A3A, 2, 0, 12, 16);
                g.setColor(0x6A4420);
                for (int y = 3; y < 16; y += 4) {
                    g.drawLine(2, y, 13, y);
                }
                g.setColor(0xB8844C);
                for (int y = 0; y < 16; y += 4) {
                    g.drawLine(2, y, 13, y);
                }
                rect(g, 0x5A3418, 1, 0, 1, 16);
                rect(g, 0x5A3418, 14, 0, 1, 16);
                break;
            case '^':
                rect(g, 0xA03828, 0, 0, 16, 16);
                g.setColor(0x702018);
                for (int y = 3; y < 16; y += 4) {
                    g.drawLine(0, y, 15, y);
                    int o = (y / 4) % 2 == 0 ? 0 : 4;
                    for (int x = o; x < 16; x += 8) {
                        g.drawLine(x, y - 3, x, y);
                    }
                }
                g.setColor(0xC05038);
                for (int y = 0; y < 16; y += 4) {
                    g.drawLine(0, y, 15, y);
                }
                break;
            case '#':
            case 'D':
                rect(g, 0x8A5A2A, 0, 0, 16, 16);
                g.setColor(0x5A3A1A);
                for (int y = 3; y < 16; y += 4) {
                    g.drawLine(0, y, 15, y);
                }
                g.setColor(0xA8743C);
                for (int y = 0; y < 16; y += 4) {
                    g.drawLine(0, y, 15, y);
                }
                if (c == 'D') {
                    rect(g, 0x3A2010, 3, 1, 10, 15);
                    rect(g, 0x5A3418, 4, 2, 8, 14);
                    rect(g, 0x6A4220, 4, 2, 3, 14);
                    g.setColor(0x3A2010);
                    g.drawLine(8, 2, 8, 15);
                    rect(g, 0xE0C040, 10, 9, 1, 2);
                } else {
                    // окошко
                    rect(g, 0x3A2010, 5, 5, 6, 6);
                    rect(g, 0xF0D070, 6, 6, 4, 4);
                    rect(g, 0x3A2010, 7, 6, 1, 4);
                    rect(g, 0x3A2010, 6, 8, 4, 1);
                }
                break;
            case 'F':
                grass(g, 0);
                rect(g, 0x8A6A3A, 0, 6, 16, 2);
                rect(g, 0x8A6A3A, 0, 11, 16, 2);
                rect(g, 0xA88850, 0, 6, 16, 1);
                g.setColor(0x6A4A22);
                for (int x = 2; x < 16; x += 5) {
                    g.fillRect(x, 3, 2, 12);
                    g.fillRect(x, 2, 1, 1);
                }
                break;
            case 'o':
                rect(g, 0xC8A46C, 0, 0, 16, 16);
                g.setColor(0x5A5A60);
                g.fillArc(1, 3, 14, 13, 0, 360);
                g.setColor(0x9A9AA0);
                g.fillArc(1, 2, 14, 12, 0, 360);
                g.setColor(0x1E3A58);
                g.fillArc(4, 5, 8, 7, 0, 360);
                g.setColor(0x9CC8E8);
                g.fillArc(5, 6, 5, 4, 0, 360);
                rect(g, 0x6A4420, 0, 7, 16, 2);
                rect(g, 0x9A6A3A, 0, 7, 16, 1);
                break;
            case 'S':
                rect(g, 0xC8A46C, 0, 0, 16, 16);
                g.setColor(0x4A4A4C);
                g.fillArc(1, 5, 14, 11, 0, 360);
                g.setColor(0x7E7E80);
                g.fillArc(1, 4, 14, 10, 0, 360);
                g.setColor(0xA8A8AA);
                g.fillArc(3, 5, 8, 4, 0, 360);
                g.setColor(0x3A3434);
                g.fillArc(5, 7, 6, 3, 0, 360);
                // резной знак
                dots(g, 0x4A4448, new int[] {4, 11, 5, 12, 6, 11, 10, 11, 11, 12, 12, 11});
                break;
            case 'k':
                grass(g, 0);
                rect(g, 0x9A6A3A, 0, 7, 16, 9);
                rect(g, 0xB88850, 0, 7, 16, 2);
                rect(g, 0x6A4420, 0, 15, 16, 1);
                for (int x = 0; x < 16; x += 4) {
                    rect(g, (x / 4) % 2 == 0 ? 0xD03030 : 0xF0F0F0, x, 0, 4, 4);
                }
                rect(g, 0x802020, 0, 4, 16, 1);
                rect(g, 0xE04030, 2, 5, 3, 2);
                rect(g, 0xE0B040, 7, 5, 3, 2);
                rect(g, 0x60B040, 12, 5, 2, 2);
                break;
            case 'r':
                rock(g);
                break;
            case 'p':
                grass(g, 1);
                rect(g, 0x4A2E14, 7, 6, 2, 10);
                rect(g, 0xA87A40, 1, 2, 14, 6);
                rect(g, 0xC89A58, 1, 2, 14, 1);
                g.setColor(0x5A3418);
                g.drawRect(1, 2, 13, 5);
                g.drawLine(3, 4, 11, 4);
                g.drawLine(3, 6, 9, 6);
                break;
            case 'Q':
                ring(g, false);
                break;
            case 'q':
                ring(g, true);
                break;
            case 'X':
                rect(g, 0x3A3028, 0, 0, 16, 16);
                rect(g, 0x54483A, 1, 1, 8, 6);
                rect(g, 0x54483A, 6, 9, 9, 5);
                rect(g, 0x6A5C4A, 1, 1, 8, 1);
                rect(g, 0x6A5C4A, 6, 9, 9, 1);
                g.setColor(0x221A14);
                g.drawLine(0, 8, 15, 8);
                g.drawLine(10, 0, 10, 8);
                g.drawLine(4, 8, 4, 15);
                break;
            case 'c':
                floor(g, 1);
                g.setColor(0x2A6878);
                g.fillTriangle(2, 15, 6, 1, 9, 15);
                g.setColor(0x60D0E8);
                g.fillTriangle(3, 15, 6, 2, 8, 15);
                g.setColor(0xA070E0);
                g.fillTriangle(8, 15, 11, 5, 14, 15);
                g.setColor(0xD8F8FF);
                g.drawLine(5, 5, 5, 12);
                rect(g, 0xF8F8FF, 11, 7, 1, 1);
                break;
            case 'x':
                floor(g, 0);
                g.setColor(0xE0DCC8);
                g.drawLine(3, 11, 11, 7);
                g.fillRect(2, 10, 2, 2);
                g.fillRect(11, 6, 2, 2);
                g.fillArc(9, 11, 5, 4, 0, 360);
                rect(g, 0x3A3428, 10, 12, 1, 1);
                rect(g, 0x3A3428, 12, 12, 1, 1);
                break;
            case 'E':
                rock(g);
                g.setColor(0x100C08);
                g.fillArc(2, 2, 12, 12, 0, 180);
                g.fillRect(2, 8, 12, 8);
                g.setColor(0x2A2018);
                g.fillRect(4, 10, 8, 6);
                break;
            case 'U':
                floor(g, 0);
                rect(g, 0xB8AC90, 2, 0, 12, 16);
                rect(g, 0xF0E8C8, 4, 0, 8, 16);
                rect(g, 0xFFFFF0, 6, 0, 4, 8);
                break;
            case 'h':
                grass(g, 1);
                g.setColor(0x2E6A28);
                g.fillArc(2, 12, 12, 4, 0, 360);
                g.setColor(0x9A7030);
                g.fillArc(2, 2, 12, 13, 0, 180);
                g.fillRect(2, 8, 12, 6);
                g.setColor(0xD8B050);
                for (int y = 4; y < 14; y += 3) {
                    g.drawLine(3, y, 12, y);
                }
                rect(g, 0x3A2410, 7, 10, 3, 3);
                dots(g, 0xF8D020, new int[] {13, 4, 1, 6, 14, 8});
                break;
            default:
                rect(g, 0xFF00FF, 0, 0, 16, 16);
                break;
        }
    }

    /**
     * Накладка у края клетки со стороны d (0 верх, 1 низ, 2 лево, 3 право):
     * kind 0 - неровная кромка травы (на тропе), kind 1 - пена и мель (на воде).
     */
    private static int[] side(int d, int kind) {
        int[] px = new int[256];
        for (int i = 0; i < 16; i++) {
            int depth = kind == 0 ? 1 + ((i * 7 + 3) % 5 == 0 ? 1 : 0) + ((i * 3) % 7 == 0 ? 1 : 0) : 2;
            for (int k = 0; k < depth; k++) {
                int c;
                if (kind == 0) {
                    c = k == depth - 1 ? 0xFF3A8A32 : 0xFF4CA040;
                } else {
                    c = k == 0 ? ((i & 1) == 0 ? 0xFFD8ECF8 : 0xFF8CC0F0) : ((i & 3) == 1 ? 0xFFB8D8F8 : 0xFF4A84D0);
                }
                int x, y;
                if (d == 0) {
                    x = i;
                    y = k;
                } else if (d == 1) {
                    x = i;
                    y = 15 - k;
                } else if (d == 2) {
                    x = k;
                    y = i;
                } else {
                    x = 15 - k;
                    y = i;
                }
                px[y * 16 + x] = c;
            }
        }
        return px;
    }

    // ---------- Люди ----------
    /** Кожа, волосы (или платок/шлем), верх, низ, приметы. */
    private static final int[][] PEOPLE = {
        {0xF0C090, 0x6A3A1A, 0xC03030, 0x3A3A6A, 0},          // Мирон
        {0xF4C8A0, 0xE8C050, 0x30A050, 0x30A050, 1 | 64},    // Агния: сарафан, коса
        {0xE0B080, 0x2A2018, 0x7A5A30, 0x4A4A3A, 128},       // Ратко: капюшон
        {0xF0C8A0, 0xE8E8E8, 0x8A8AA0, 0x8A8AA0, 1 | 2},     // Фрол: долгий кафтан, борода
        {0xF0C090, 0xD03030, 0x3050B0, 0x3050B0, 1 | 4},     // Марфа: платок
        {0xF0C8A0, 0xF0F0F0, 0x8A5030, 0x8A5030, 1 | 4},     // Ульяна
        {0xE8B888, 0xA0A0A8, 0xB03020, 0x3A3030, 2 | 8},     // Степан: шлем
        {0xE0A878, 0x202020, 0x6A6A6A, 0x3A3030, 2 | 32},    // Егор: фартук
        {0xF0C090, 0xE0B030, 0x8040A0, 0x8040A0, 1 | 4},     // Дарья
        {0xF0C090, 0xE08A30, 0xF0F0F0, 0x5A5AAA, 16},        // Петька
        {0xE8B890, 0xD0D0C8, 0xD8C890, 0x6A5A3A, 2 | 256},   // Овсей: борода, соломенная шляпа
    };

    private static void fill(int[] px, int c, int x0, int y0, int x1, int y1) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                px[y * 16 + x] = c;
            }
        }
    }

    private static int shade(int c) {
        return 0xFF000000 | ((c >> 1) & 0x7F7F7F) + ((c >> 2) & 0x3F3F3F);
    }

    private static int light(int c) {
        return 0xFF000000 | (((c & 0xFEFEFE) >> 1) + 0x7F7F7F & 0xFFFFFF);
    }

    /** Тень у ног: точки через одну под фигурой (чётко на любой земле). */
    private static void feetShadow(int[] px) {
        for (int x = 3; x <= 12; x++) {
            if ((x & 1) == 0 && px[15 * 16 + x] == 0) {
                px[15 * 16 + x] = 0xFF141410;
            }
        }
    }

    /** Человечек 16x16: dir 0 вниз, 1 вверх, 2 влево; step 0 - стоит, 1 - шаг. */
    static int[] person(int who, int dir, int step) {
        int[] d = PEOPLE[who];
        int skin = 0xFF000000 | d[0], hair = 0xFF000000 | d[1], top = 0xFF000000 | d[2];
        int bot = 0xFF000000 | d[3], st = d[4];
        int shoe = 0xFF302018, eye = 0xFF201810;
        int[] px = new int[256];
        boolean skirt = (st & 1) != 0;
        // ноги / подол
        if (skirt) {
            fill(px, bot, 4, 12, 11, 13);
            fill(px, shade(bot), 4, 13, 11, 13);
            if (step == 0) {
                fill(px, shoe, 5, 14, 6, 14);
                fill(px, shoe, 9, 14, 10, 14);
            } else {
                fill(px, shoe, 5, 14, 6, 14);
            }
        } else if (dir == 2) {
            if (step == 0) {
                fill(px, bot, 6, 12, 9, 13);
                fill(px, shoe, 5, 14, 9, 14);
            } else {
                fill(px, bot, 5, 12, 6, 13);
                fill(px, bot, 9, 12, 10, 13);
                fill(px, shoe, 4, 14, 6, 14);
                fill(px, shoe, 9, 14, 11, 14);
            }
        } else {
            fill(px, bot, 5, 12, 6, step == 0 ? 13 : 12);
            fill(px, bot, 9, 12, 10, 13);
            fill(px, shoe, 5, step == 0 ? 14 : 13, 6, step == 0 ? 14 : 13);
            fill(px, shoe, 9, 14, 10, 14);
        }
        // туловище и руки (правый бок темнее - свет слева сверху)
        if (dir == 2) {
            fill(px, top, 5, 8, 10, 11);
            fill(px, light(top), 5, 8, 5, 10);
            int ax = step == 0 ? 7 : 6;
            fill(px, shade(top), ax, 8, ax + 1, 10);
            fill(px, skin, ax, 11, ax + 1, 11);
        } else {
            fill(px, top, 4, 8, 11, 11);
            fill(px, shade(top), 9, 8, 11, 11);
            fill(px, top, 3, 8, 3, 10);
            fill(px, shade(top), 12, 8, 12, 10);
            fill(px, skin, 3, 11, 3, 11);
            fill(px, skin, 12, 11, 12, 11);
            fill(px, shade(top), 4, 11, 11, 11);
            fill(px, 0xFF5A3A1A, 4, 10, 11, 10); // пояс
        }
        if ((st & 32) != 0 && dir != 1) {
            fill(px, 0xFF7A4A2A, dir == 2 ? 4 : 5, 9, dir == 2 ? 6 : 10, 13);
        }
        // голова
        boolean helmet = (st & 8) != 0, scarf = (st & 4) != 0, hood = (st & 128) != 0, hat = (st & 256) != 0;
        int hc = hood ? 0xFF3A6A3A : hair;
        if (dir == 1) {
            fill(px, helmet ? 0xFF4A2A10 : hc, 4, 1, 11, 7);
        } else if (dir == 0) {
            fill(px, skin, 5, 3, 10, 7);
            fill(px, shade(skin), 10, 3, 10, 7);
            fill(px, hc, 4, 1, 11, 2);
            fill(px, light(hc), 5, 1, 7, 1);
            fill(px, hc, 4, 3, 4, (scarf || hood) ? 7 : 5);
            fill(px, hc, 11, 3, 11, (scarf || hood) ? 7 : 5);
            px[5 * 16 + 6] = eye;
            px[5 * 16 + 9] = eye;
        } else {
            fill(px, skin, 4, 3, 8, 7);
            fill(px, hc, 4, 1, 11, 2);
            fill(px, hc, 8, 3, 11, (scarf || hood) ? 7 : 6);
            px[5 * 16 + 5] = eye;
        }
        if (helmet) {
            fill(px, hair, 4, 1, 11, 2);
            fill(px, light(hair), 5, 1, 6, 1);
            fill(px, hair, 7, 0, 8, 0);
            fill(px, shade(hair), 4, 3, 11, 3);
        }
        if (hat) {
            fill(px, 0xFFD8B860, 2, 2, 13, 2);
            fill(px, 0xFFB89040, 5, 0, 10, 1);
            fill(px, 0xFF8A6A30, 5, 1, 10, 1);
        }
        if ((st & 64) != 0 && dir != 0) {
            fill(px, hair, dir == 1 ? 7 : 10, 7, dir == 1 ? 8 : 11, 10);
        }
        if ((st & 2) != 0 && dir != 1) {
            int bc = helmet ? 0xFF6A3A1A : hair;
            fill(px, bc, dir == 2 ? 4 : 5, 6, dir == 2 ? 7 : 10, 8);
            fill(px, bc, dir == 2 ? 4 : 6, 9, dir == 2 ? 6 : 9, 9);
            if (dir == 0) {
                px[5 * 16 + 6] = eye;
                px[5 * 16 + 9] = eye;
            }
        }
        if ((st & 16) != 0) {
            // ребёнок: сдвинуть всё на 2 вниз, выкинув часть туловища
            int[] c = new int[256];
            for (int y = 0; y < 16; y++) {
                int sy = y < 2 ? -1 : y < 12 ? y - 2 : y;
                if (sy >= 0 && !(y >= 10 && y < 12)) {
                    System.arraycopy(px, sy * 16, c, y * 16, 16);
                }
            }
            fill(c, top, 4, 10, 11, 11);
            px = c;
        }
        outline(px, 16, 16);
        return px;
    }

    // ---------- Портреты ----------
    private static void put(int[] px, int x, int y, int c) {
        if (x >= 0 && x < 32 && y >= 0 && y < 32) {
            px[y * 32 + x] = c;
        }
    }

    private static void box32(int[] px, int c, int x0, int y0, int x1, int y1) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                put(px, x, y, c);
            }
        }
    }

    /** Точка (x, y) внутри эллипса с центром (cx, cy) и полуосями rx, ry (всё целое). */
    private static boolean in(int x, int y, int cx, int cy, int rx, int ry) {
        int dx = x - cx, dy = y - cy;
        return dx * dx * ry * ry + dy * dy * rx * rx <= rx * rx * ry * ry;
    }

    /** Портрет 32x32 по таблице PEOPLE: плечи, шея, лицо со светом слева, глаза, волосы и приметы. */
    static int[] portrait(int who) {
        int[] d = PEOPLE[who];
        int skin = 0xFF000000 | d[0], hair = 0xFF000000 | d[1], top = 0xFF000000 | d[2], st = d[4];
        boolean helmet = (st & 8) != 0, scarf = (st & 4) != 0, hood = (st & 128) != 0, hat = (st & 256) != 0;
        boolean beard = (st & 2) != 0, braid = (st & 64) != 0, child = (st & 16) != 0, woman = (st & 1) != 0 && !beard;
        int[] px = new int[1024];
        int hy = child ? 15 : 13, ry = child ? 8 : 9, rx = child ? 6 : 7;
        // капюшон или платок - позади головы
        if (hood || scarf) {
            int hcol = hood ? 0xFF3A6A3A : hair;
            for (int y = 0; y < 26; y++) {
                for (int x = 0; x < 32; x++) {
                    if (in(x, y, 16, hy + 1, rx + 3, ry + 3)) {
                        put(px, x, y, x > 19 ? shade(hcol) : hcol);
                    }
                }
            }
        }
        // плечи
        for (int y = 23; y < 32; y++) {
            int hw = Math.min(15, 9 + (y - 23));
            for (int x = 16 - hw; x <= 15 + hw; x++) {
                put(px, x, y, x > 21 ? shade(top) : x < 10 ? light(top) : top);
            }
        }
        // шея и ворот
        box32(px, shade(skin), 13, hy + ry - 3, 18, 25);
        for (int y = 24; y < 28; y++) {
            for (int x = 14 + (y - 24) / 2; x <= 17 - (y - 24) / 2; x++) {
                put(px, x, y, skin);
            }
        }
        if ((st & 32) != 0) {
            box32(px, 0xFF7A4A2A, 11, 27, 20, 31);
            box32(px, 0xFF5A3418, 11, 27, 20, 27);
        }
        // лицо
        for (int y = hy - ry; y <= hy + ry; y++) {
            for (int x = 16 - rx; x <= 16 + rx; x++) {
                if (in(x, y, 16, hy, rx, ry)) {
                    put(px, x, y, x >= 20 ? shade(skin) : skin);
                }
            }
        }
        put(px, 16 - rx - 1, hy, skin);
        put(px, 16 - rx - 1, hy + 1, shade(skin));
        put(px, 16 + rx + 1, hy, shade(skin));
        put(px, 16 + rx + 1, hy + 1, shade(skin));
        // глаза, брови, нос, рот
        int ey = hy;
        int eye = 0xFF201810;
        put(px, 12, ey, 0xFFF8F8F0);
        put(px, 13, ey, eye);
        put(px, 14, ey, eye);
        put(px, 18, ey, eye);
        put(px, 19, ey, eye);
        put(px, 20, ey, 0xFFF8F8F0);
        put(px, 13, ey - 1, 0xFFFFFFFF);
        put(px, 18, ey - 1, 0xFFFFFFFF);
        int brow = beard && !helmet ? hair : shade(hair);
        box32(px, brow, 12, ey - 2, 14, ey - 2);
        box32(px, brow, 18, ey - 2, 20, ey - 2);
        put(px, 16, ey + 2, shade(skin));
        put(px, 16, ey + 3, shade(skin));
        put(px, 17, ey + 3, shade(shade(skin)));
        box32(px, 0xFFA84848, 14, ey + 5, 18, ey + 5);
        if (woman || child) {
            put(px, 12, ey + 3, 0xFFF09080);
            put(px, 20, ey + 3, 0xFFE08070);
        }
        if (child) {
            put(px, 12, ey + 2, 0xFFC08050);
            put(px, 14, ey + 3, 0xFFC08050);
            put(px, 19, ey + 2, 0xFFC08050);
        }
        // борода
        if (beard) {
            int bc = helmet ? 0xFF6A3A1A : hair;
            for (int y = ey + 3; y <= hy + ry + 3; y++) {
                for (int x = 16 - rx; x <= 16 + rx; x++) {
                    if (in(x, y, 16, ey + 3, rx, ry - 1) && !(y == ey + 5 && x >= 14 && x <= 18)) {
                        put(px, x, y, x >= 20 ? shade(bc) : bc);
                    }
                }
            }
            box32(px, bc, 12, ey + 4, 20, ey + 4);
            box32(px, 0xFF7A3A3A, 15, ey + 5, 17, ey + 5);
        }
        // волосы, шлем, платок, капюшон, шляпа
        if (helmet) {
            for (int y = hy - ry - 2; y <= hy - 3; y++) {
                for (int x = 16 - rx - 1; x <= 16 + rx + 1; x++) {
                    if (in(x, y, 16, hy - 3, rx + 1, ry - 1)) {
                        put(px, x, y, x < 14 ? 0xFFD0D0D8 : x > 19 ? 0xFF707078 : hair);
                    }
                }
            }
            box32(px, 0xFF606068, 16 - rx - 1, hy - 3, 16 + rx + 1, hy - 3);
            box32(px, hair, 16, hy - 3, 16, hy + 1);
            put(px, 16, hy - ry - 3, 0xFF606068);
        } else if (scarf || hood) {
            int hcol = hood ? 0xFF3A6A3A : hair;
            for (int y = hy - ry - 1; y <= hy + 2; y++) {
                for (int x = 16 - rx - 2; x <= 16 + rx + 2; x++) {
                    boolean cap = in(x, y, 16, hy - 2, rx + 2, ry);
                    boolean face = in(x, y, 16, hy + 1, rx - 1, ry - 2);
                    if (cap && (!face || y < hy - ry + 4)) {
                        put(px, x, y, x > 19 ? shade(hcol) : hcol);
                    }
                }
            }
            if (scarf) {
                // узор и узел под подбородком
                for (int x = 11; x < 22; x += 3) {
                    put(px, x, hy - ry + 1, 0xFFF8F0E0);
                }
                box32(px, hcol, 14, hy + ry, 18, hy + ry + 2);
                put(px, 13, hy + ry + 3, hcol);
                put(px, 19, hy + ry + 3, hcol);
            }
        } else {
            for (int y = hy - ry - 1; y <= hy + 1; y++) {
                for (int x = 16 - rx - 1; x <= 16 + rx + 1; x++) {
                    boolean cap = in(x, y, 16, hy - 1, rx + 1, ry);
                    boolean face = in(x, y, 16, hy + 2, rx - 1, ry - 1);
                    boolean side = (x <= 16 - rx + 1 || x >= 16 + rx - 1) && y <= hy - 1;
                    if (cap && (!face || side || y < hy - ry + 4)) {
                        put(px, x, y, x > 19 ? shade(hair) : hair);
                    }
                }
            }
            box32(px, light(hair), 12, hy - ry, 14, hy - ry);
            put(px, 11, hy - ry + 1, light(hair));
            if (braid) {
                for (int y = hy; y < 31; y++) {
                    int x = 22 + ((y >> 1) & 1);
                    put(px, x, y, (y & 3) == 0 ? shade(hair) : hair);
                    put(px, x + 1, y, shade(hair));
                }
                put(px, 23, 31, 0xFFD03030);
            }
        }
        if (hat) {
            box32(px, 0xFFD8B860, 5, hy - ry + 1, 26, hy - ry + 2);
            box32(px, 0xFFB89040, 5, hy - ry + 2, 26, hy - ry + 2);
            for (int y = hy - ry - 5; y <= hy - ry; y++) {
                box32(px, y == hy - ry - 1 ? 0xFF8A6A30 : 0xFFC8A050, 10, y, 21, y);
            }
        }
        outline32(px);
        return px;
    }

    /** Портрет Лиха: серо-лиловое лицо, один огромный глаз, космы, зубастая ухмылка. */
    static int[] likho() {
        int[] px = new int[1024];
        int sk = 0xFF8A8AA0, dk = 0xFF5A5A70, hr = 0xFF2A2030;
        for (int y = 22; y < 32; y++) {
            for (int x = 4; x < 28; x++) {
                put(px, x, y, x > 20 ? 0xFF3A2A20 : 0xFF5A4030);
            }
        }
        for (int y = 2; y < 28; y++) {
            for (int x = 3; x < 29; x++) {
                if (in(x, y, 16, 14, 11, 12)) {
                    put(px, x, y, x > 21 ? dk : sk);
                }
            }
        }
        // космы
        for (int x = 3; x < 29; x += 3) {
            int h = 4 + ((x * 5) % 4);
            box32(px, hr, x, 0, x + 1, h);
            put(px, x + 2, h - 1, hr);
        }
        box32(px, hr, 4, 2, 27, 5);
        // глаз
        for (int y = 6; y < 19; y++) {
            for (int x = 8; x < 25; x++) {
                if (in(x, y, 16, 12, 7, 5)) {
                    put(px, x, y, 0xFFF0E8C8);
                }
                if (in(x, y, 16, 12, 4, 4)) {
                    put(px, x, y, 0xFFD02820);
                }
                if (in(x, y, 16, 12, 2, 2)) {
                    put(px, x, y, 0xFF180808);
                }
            }
        }
        put(px, 14, 10, 0xFFFFFFFF);
        box32(px, 0xFF2A2030, 8, 6, 24, 6);
        // ухмылка
        box32(px, 0xFF301018, 9, 21, 23, 23);
        for (int x = 10; x < 23; x += 2) {
            put(px, x, 21, 0xFFF0F0E0);
            put(px, x + 1, 23, 0xFFF0F0E0);
        }
        outline32(px);
        return px;
    }

    private static void outline32(int[] px) {
        outline(px, 32, 32);
    }

    // ---------- Враги ----------
    private static final String[][] EN = {
        { // 0 волк
            "................",
            "................",
            "..d..d..........",
            "..dd.dd.........",
            "..ddddd.........",
            ".ddyddd.......dd",
            "kdddddd......dd.",
            ".wwddddddddddd..",
            "...ddddddddddd..",
            "....dllldddddd..",
            "....dlllllddd...",
            "....dd.dd.dd.d..",
            "....dd.dd.dd.dd.",
            "...dd..dd..d..d.",
            "...kk.kk..kk.kk.",
            "................",
        }, { // 1 поганка
            "................",
            ".....rrrrrr.....",
            "...rrrrwwrrrr...",
            "..rrwwrrrrrrrr..",
            ".rrrwwrrrrrwwrr.",
            ".rrrrrrrrrrwwrr.",
            "rrwwrrrrrrrrrrrr",
            "rrwwrrrrrwwrrrrr",
            ".rrrrrrrrrrrrrr.",
            "....tttttttt....",
            "....tktttktt....",
            "....tttttttt....",
            "....ttkkkktt....",
            "....tttttttt....",
            "...tttttttttt...",
            "..GGGG....GGGG..",
        }, { // 2 кикимора
            ".....DDDDDD.....",
            "...DDGGGGGGDD...",
            "..DGGGGGGGGGGD..",
            "..DGmmmmmmmmGD..",
            ".DGmkymmmykmGGD.",
            ".DGmmmmmmmmmmGD.",
            ".DGmmmkkkkmmmGD.",
            "DG.mmmmmmmmm.GD.",
            "DG..nnnnnnn..GD.",
            "D..mnnnnnnnnm.D.",
            "..mm.nnnnnnn.mm.",
            "..m..nnnnnnn..m.",
            ".....nnnnnnn....",
            "......nn.nn.....",
            "......nn.nn.....",
            ".....mmm.mmm....",
        }, { // 3 нетопырь
            "................",
            "................",
            "................",
            "p.....p..p.....p",
            "pp....pppp....pp",
            "ppp..pPPPPp..ppp",
            "pppppPrPPrPppppp",
            "ppppppPPPPpppppp",
            "pppp.pPwwPp.pppp",
            "ppp..pPPPPp..ppp",
            "pp...ppPPpp...pp",
            "p.....pppp.....p",
            ".......pp.......",
            "................",
            "................",
            "................",
        }, { // 4 камнеед
            "................",
            "................",
            ".....gggggg.....",
            "...ggllllllgg...",
            "..gglllggggggg..",
            ".gglllgggggggdg.",
            ".gggyygggyygddg.",
            ".gggykgggkygddg.",
            "ggggggggggggggdg",
            "gggkkkkkkkkkggdg",
            "gggkwkwkwkwkkgdg",
            "ggggkkkkkkkkggdg",
            ".ggggggggggggdg.",
            ".dggggddddgggdd.",
            "..ddd......ddd..",
            "................",
        }, { // 5 морок
            "......cccc......",
            "....cccccccc....",
            "...cccwwwwccc...",
            "..ccwwwwwwwwcc..",
            "..cwwkkwwkkwwc..",
            "..cwwkkwwkkwwc..",
            "..cwwwwwwwwwwc..",
            "..cwwwkkkkwwwc..",
            "..ccwwwkkwwwcc..",
            "...cwwwwwwwwc...",
            "..ccwwwwwwwwcc..",
            ".ccwwwwwwwwwwcc.",
            ".cwwwwwwwwwwwwc.",
            "..cwwcwwwcwwwc..",
            "...cc.cwc.cwc...",
            "........c...c...",
        }, { // 6 Лихо
            "....mmmmmmmm....",
            "..mmmmmmmmmmmm..",
            ".mmmmmmmmmmmmmm.",
            ".mmmmwwwwwwmmmm.",
            "mmmmwwrrrrwwmmmm",
            "mmmwwrrkkrrwwmmm",
            "mmmmwwrrrrwwmmmm",
            ".mmmmwwwwwwmmmm.",
            ".mmmmmmmmmmmmmm.",
            "..mmkwkwkwkwkm..",
            "..mmmkkkkkkmmm..",
            "nnn.mmmmmmmm.nnn",
            "nnnnnnnnnnnnnnnn",
            "mnnnnnnnnnnnnnnm",
            "mm.nnnnnnnnnn.mm",
            "...nnn....nnn...",
        }, { // 7 шишига: лохматая, ушастая, с мешком
            "................",
            "..b..........b..",
            "..bb........bb..",
            "..bBbbbbbbbbBb..",
            "...bbbbbbbbbb...",
            "...bbyybbyybb...",
            "...bbykbbkybb...",
            "....bbbbbbbb....",
            "....bbwkkwbb....",
            "..ssbbbbbbbbb...",
            ".ssssbBbbBbbbb..",
            ".ssssbbbbbbb.b..",
            "..ss..bbbbbb....",
            "......bb..bb....",
            ".....BBB..BBB...",
            "................",
        }, { // 8 пнище: пень с глазами и корнями
            "...G........G...",
            "...GG..BB..GG...",
            "....G.BBBB.G....",
            "...BBsssssBB....",
            "..BbssbbbssbB...",
            "..BbsbsssbsbB...",
            "..BbssbbbssbB...",
            "..BbbsssssbbB...",
            "..BbbbbbbbbbB...",
            "..BbykbbbykbB...",
            "..BbbbbbbbbbB...",
            "..BbbkkkkkbbB...",
            "..BbbwbbbwbbB...",
            ".BBbBbbbBbbBBB..",
            "BB.BB.BB.BB..BB.",
            "B...B..B..B...B.",
        }, { // 9 огнёвка: ящерка с огненным гребнем
            "................",
            ".........y......",
            "........yoy..y..",
            "......y.yoyy.oy.",
            ".....yoyoroyoro.",
            "....rrroooorrro.",
            "...roooooooooor.",
            "..rokyooooooooor",
            ".roooooooooooorr",
            "rrooooooooooorr.",
            ".rrrroooorrrr...",
            "...ro.ro.ro.ro..",
            "...rr.rr.rr.rr..",
            "..............rr",
            "...............r",
            "................",
        }};

    private static final String PAL = "kwdlgyrtGDmnpPcbBso";
    private static final int[] COL = {0x181010, 0xF8F8F8, 0x6A6A74, 0xB8B8C4, 0x8A8478, 0xF0D020, 0xD02828,
        0xE8D8B0, 0x3A9A3A, 0x1E5A22, 0x8A9A6A, 0x6A4628, 0x6A3A8A, 0xA070C8, 0x5AA0D0, 0x8A5A2A, 0x4A3018,
        0xC8A050, 0xF08020};
    /** Тёмная перекраска (вожак, большуха): d, l, y, b, B. */
    private static final int[] DARK = {0x181010, 0xF8F8F8, 0x4A3424, 0x9A7A5A, 0x8A8478, 0xF03020, 0xD02828,
        0xE8D8B0, 0x3A9A3A, 0x1E5A22, 0x8A9A6A, 0x6A4628, 0x6A3A8A, 0xA070C8, 0x5AA0D0, 0x5A2E3A, 0x2A1420,
        0xE0C060, 0xF08020};

    /** Число рисунков врагов (для проверки строк в тестах). */
    static String[] enemyRows(int i) {
        return EN[i];
    }

    static int enemyArts() {
        return EN.length;
    }

    static int[] sprite(int art, int tint) {
        String[] rows = EN[art];
        int[] pal = tint == 1 ? DARK : COL;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            String r = rows[y];
            for (int x = 0; x < 16 && x < r.length(); x++) {
                int k = PAL.indexOf(r.charAt(x));
                if (k >= 0) {
                    px[y * 16 + x] = 0xFF000000 | pal[k];
                }
            }
        }
        outline(px, 16, 16);
        return px;
    }

    /** Валун (0), сундук (1), открытый сундук (2), гнездо шишиг (3). */
    private static int[] thing(int t) {
        int[] px = new int[256];
        if (t == 0) {
            fill(px, 0xFF7A7670, 2, 4, 13, 13);
            fill(px, 0xFF7A7670, 3, 3, 12, 14);
            fill(px, 0xFF7A7670, 1, 6, 14, 11);
            fill(px, 0xFFA8A49C, 4, 4, 8, 6);
            fill(px, 0xFF56524C, 3, 12, 13, 14);
            fill(px, 0xFF56524C, 10, 7, 10, 10);
        } else if (t == 3) {
            fill(px, 0xFF5A3A1A, 1, 8, 14, 14);
            fill(px, 0xFF5A3A1A, 3, 5, 12, 8);
            fill(px, 0xFF8A6A3A, 2, 8, 13, 9);
            fill(px, 0xFF8A6A3A, 4, 5, 11, 5);
            for (int x = 1; x < 15; x += 3) {
                fill(px, 0xFF3A2410, x, 10 + (x & 1), x + 1, 10 + (x & 1));
                fill(px, 0xFFA88050, x + 1, 12, x + 1, 13);
            }
            fill(px, 0xFF100808, 6, 9, 9, 11);
            px[10 * 16 + 6] = 0xFFF0D020;
            px[10 * 16 + 9] = 0xFFF0D020;
        } else {
            fill(px, 0xFF8A5424, 2, 7, 13, 14);
            fill(px, 0xFF5A3414, 2, 10, 13, 10);
            if (t == 1) {
                fill(px, 0xFFA06830, 2, 4, 13, 9);
                fill(px, 0xFFC08040, 3, 4, 12, 4);
                fill(px, 0xFFE0C040, 7, 8, 8, 11);
            } else {
                fill(px, 0xFF2A1A0A, 3, 7, 12, 9);
                fill(px, 0xFFA06830, 2, 2, 13, 5);
            }
            fill(px, 0xFFE0C040, 2, 6, 13, 6);
        }
        feetShadow(px);
        outline(px, 16, 16);
        return px;
    }

    // ---------- Значки ----------
    private static final String[][] ICONS = {
        {"xxxx.", "..x..", ".x...", "xxxx.", "....."},   // сон
        {"..x..", ".xxx.", "xxxxx", "xxxxx", ".xxx."},   // яд
        {"x.x.x", ".xxx.", "..x..", ".x.x.", "x...x"},   // корни
        {"..x..", ".xxx.", "x.x.x", "..x..", "..x.."},   // наговор
        {"xxxxx", "xxxxx", "xxxxx", ".xxx.", "..x.."},   // заслон
        {".xxx.", "x...x", "x...x", ".xxx.", "..x.."},   // оберег
        {"x...x", ".x.x.", "..x..", ".x.x.", "x...x"},   // метка
    };
    private static final int[] ICON_COL = {0xFFB0C8FF, 0xFF90E070, 0xFFC08040, 0xFFF8D850, 0xFFC0C8D8, 0xFFF0A0D0,
        0xFFF05040};

    private static int[] pattern(String[] rows, int col, int w) {
        int[] px = new int[w * rows.length];
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < w; x++) {
                if (rows[y].charAt(x) == 'x') {
                    px[y * w + x] = col;
                }
            }
        }
        return px;
    }

    // ---------- Фон боя ----------
    /** Фон боя 128 x h: 0 лес, 1 пещера, 2 гнездо (закат), 3 логово Лиха. Рисуется один раз на вид. */
    static Image battleBg(int kind, int h) {
        if (bgH != h) {
            for (int i = 0; i < 4; i++) {
                bg[i] = null;
            }
            bgH = h;
        }
        if (bg[kind] != null) {
            return bg[kind];
        }
        // в памяти держим один фон (~23 КБ): прошлые отдаём сборщику
        for (int i = 0; i < 4; i++) {
            bg[i] = null;
        }
        int w = RpgGame.W;
        Image im = Image.createImage(w, Math.max(1, h));
        Graphics g = im.getGraphics();
        boolean cave = kind == 1 || kind == 3;
        int top = kind == 0 ? 0x18344A : kind == 2 ? 0x3A2448 : kind == 1 ? 0x120E0A : 0x1A0608;
        int bot = kind == 0 ? 0x5A8A8A : kind == 2 ? 0xD07040 : kind == 1 ? 0x2E241C : 0x6A1A14;
        int bands = 12;
        for (int i = 0; i < bands; i++) {
            int y0 = h * i / bands, y1 = h * (i + 1) / bands;
            g.setColor(mix(top, bot, i, bands - 1));
            g.fillRect(0, y0, w, y1 - y0);
            // сглаживание стыка точками через одну
            if (i > 0) {
                g.setColor(mix(top, bot, i - 1, bands - 1));
                for (int x = (i & 1); x < w; x += 2) {
                    g.fillRect(x, y0, 1, 1);
                }
            }
        }
        if (!cave) {
            if (kind == 0) {
                g.setColor(0xF0F0D8);
                g.fillArc(96, 6, 10, 10, 0, 360);
                g.setColor(0x18344A);
                g.fillArc(99, 5, 10, 10, 0, 360);
            } else {
                g.setColor(0xF8C060);
                g.fillArc(52, h - 40, 24, 24, 0, 360);
            }
            g.setColor(kind == 0 ? 0x1E3E40 : 0x4A2A3A);
            for (int x = -10; x < w; x += 9) {
                int th = 18 + ((x * 7) & 15);
                g.fillTriangle(x, h - 14, x + 12, h - 14, x + 6, h - 14 - th);
            }
            g.setColor(kind == 0 ? 0x14301E : 0x2A1A22);
            for (int x = -6; x < w; x += 14) {
                int th = 26 + ((x * 5) & 15);
                g.fillTriangle(x, h - 12, x + 16, h - 12, x + 8, h - 12 - th);
                g.fillRect(x + 7, h - 14, 2, 4);
            }
            g.setColor(kind == 0 ? 0x3A7A34 : 0x5A4A2A);
            g.fillRect(0, h - 14, w, 14);
            g.setColor(kind == 0 ? 0x5A9A44 : 0x7A6A3A);
            g.fillRect(0, h - 14, w, 1);
            g.setColor(kind == 0 ? 0x2E6A2A : 0x3A2A18);
            for (int x = 3; x < w; x += 7) {
                g.fillRect(x, h - 11 + (x & 3), 2, 1);
                g.fillRect(x + 1, h - 12 + (x & 3), 1, 1);
            }
            if (kind == 2) {
                g.setColor(0x8A6A3A);
                for (int x = 6; x < w; x += 11) {
                    g.drawLine(x, h - 6, x + 6, h - 9);
                }
            }
        } else {
            g.setColor(kind == 1 ? 0x2A2018 : 0x2A0C0C);
            for (int x = 0; x < w; x += 16) {
                g.fillRect(x + 2, 8 + (x & 15), 10, 6);
                g.fillRect(x + 8, 22 + ((x >> 2) & 7), 7, 5);
            }
            g.setColor(kind == 1 ? 0x3A2E24 : 0x4A1A18);
            for (int x = 0; x < w; x += 16) {
                g.fillTriangle(x, 0, x + 12, 0, x + 6, 8 + (x / 16 % 3) * 4);
            }
            g.setColor(kind == 1 ? 0x4A3E32 : 0x5A2A20);
            g.fillRect(0, h - 14, w, 14);
            g.setColor(kind == 1 ? 0x5E5242 : 0x7A3A28);
            g.fillRect(0, h - 14, w, 1);
            g.setColor(kind == 1 ? 0x3A2E24 : 0x3A1410);
            for (int x = 2; x < w; x += 9) {
                g.fillRect(x, h - 9 + (x & 3), 3, 2);
            }
            if (kind == 1) {
                g.setColor(0x60D0E8);
                g.fillTriangle(10, h - 14, 13, h - 24, 16, h - 14);
                g.setColor(0xA070E0);
                g.fillTriangle(112, h - 14, 115, h - 22, 118, h - 14);
            } else {
                g.setColor(0xF06030);
                for (int x = 4; x < w; x += 24) {
                    g.fillRect(x, h - 2, 6, 1);
                }
            }
        }
        bg[kind] = im;
        return im;
    }

    /** Цвет между a (k=0) и b (k=n) - целыми числами. */
    static int mix(int a, int b, int k, int n) {
        int r = ((a >> 16) * (n - k) + (b >> 16) * k) / n;
        int gg = (((a >> 8) & 255) * (n - k) + ((b >> 8) & 255) * k) / n;
        int bb = ((a & 255) * (n - k) + (b & 255) * k) / n;
        return r << 16 | gg << 8 | bb;
    }

    // ---------- Обработка пикселей ----------
    /** Тёмная обводка вокруг непрозрачных пикселей - фигура не теряется на любом фоне. */
    static void outline(int[] px, int w, int h) {
        int ol = 0xFF1A1410;
        int[] src = new int[px.length];
        System.arraycopy(px, 0, src, 0, px.length);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (src[y * w + x] != 0) {
                    continue;
                }
                if ((x > 0 && src[y * w + x - 1] != 0) || (x < w - 1 && src[y * w + x + 1] != 0)
                        || (y > 0 && src[(y - 1) * w + x] != 0) || (y < h - 1 && src[(y + 1) * w + x] != 0)) {
                    px[y * w + x] = ol;
                }
            }
        }
    }

    static void mirror(int[] px, int w, int h) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w / 2; x++) {
                int a = y * w + x, b = y * w + w - 1 - x;
                int t = px[a];
                px[a] = px[b];
                px[b] = t;
            }
        }
    }

    static int[] scale(int[] px, int w, int h, int s) {
        int[] o = new int[w * h * s * s];
        int ow = w * s;
        for (int y = 0; y < h * s; y++) {
            for (int x = 0; x < ow; x++) {
                o[y * ow + x] = px[(y / s) * w + x / s];
            }
        }
        return o;
    }
}
