package games.factory;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Картинки «Цеха», нарисованные кодом один раз при запуске.
 * Здание рисуется «выходом вверх» на фоне цвета-ключа (пурпурный), затем пиксели читаются getRGB,
 * ключ становится прозрачным, а три других направления получаются поворотом массива пикселей.
 */
final class Art {
    static final int TS = 12, IS = 6;
    private static final int KEY = 0xFF00FF;

    /** Местность: 0..6 по World.T_*, 7 - второй вариант земли. */
    static Image[] ter;
    /** Конвейер: направление*2 + кадр. */
    static Image[] belt;
    /** Бур, печь, сборщик: направление*2 + кадр (1 - работает). */
    static Image[] drill, furnace, asm;
    static Image[] chest;
    static Image split, cross, hub;
    /** Энергосеть и контроллер: ТЭЦ (2 кадра), Солнце (2), Батарея, ЛЭП, Контроллер (4 напр x 2). */
    static Image[] gen, solar, ctrl;
    static Image batt, pole;
    /** Предметы 6x6. */
    static Image[] item;
    private static boolean ready;

    private Art() {
    }

    static synchronized void init() {
        if (ready) {
            return;
        }
        ter = new Image[8];
        for (int t = 0; t < 8; t++) {
            Image im = Image.createImage(TS, TS);
            paintTerrain(im.getGraphics(), t);
            ter[t] = im;
        }
        belt = new Image[8];
        drill = new Image[8];
        furnace = new Image[8];
        asm = new Image[8];
        for (int f = 0; f < 2; f++) {
            fill4(belt, f, 2, World.B_BELT);
            fill4(drill, f, 2, World.B_DRILL);
            fill4(furnace, f, 2, World.B_FURNACE);
            fill4(asm, f, 2, World.B_ASM);
        }
        chest = new Image[4];
        fill4(chest, 0, 1, World.B_CHEST);
        split = Image.createRGBImage(grab(World.B_SPLIT, 0), TS, TS, true);
        cross = Image.createRGBImage(grab(World.B_CROSS, 0), TS, TS, true);
        gen = new Image[2];
        solar = new Image[2];
        for (int f = 0; f < 2; f++) {
            gen[f] = Image.createRGBImage(grab(World.B_GEN, f), TS, TS, true);
            solar[f] = Image.createRGBImage(grab(World.B_SOLAR, f), TS, TS, true);
        }
        batt = Image.createRGBImage(grab(World.B_BATT, 0), TS, TS, true);
        pole = Image.createRGBImage(grab(World.B_POLE, 0), TS, TS, true);
        ctrl = new Image[8];
        for (int f = 0; f < 2; f++) {
            fill4(ctrl, f, 2, World.B_CTRL);
        }
        hub = Image.createImage(TS * 2, TS * 2);
        paintHub(hub.getGraphics());
        item = new Image[World.NI];
        for (int k = 1; k < World.NI; k++) {
            Image im = Image.createImage(IS, IS);
            Graphics g = im.getGraphics();
            g.setColor(KEY);
            g.fillRect(0, 0, IS, IS);
            paintItem(g, k);
            item[k] = Image.createRGBImage(key(im, IS), IS, IS, true);
        }
        ready = true;
    }

    /** Картинка здания для направления d (неповорачиваемые - одна на все). */
    static Image building(int type, int d, int frame) {
        switch (type) {
            case World.B_BELT:
                return belt[d * 2 + frame];
            case World.B_DRILL:
                return drill[d * 2 + frame];
            case World.B_FURNACE:
                return furnace[d * 2 + frame];
            case World.B_ASM:
                return asm[d * 2 + frame];
            case World.B_CHEST:
                return chest[d];
            case World.B_SPLIT:
                return split;
            case World.B_CROSS:
                return cross;
            case World.B_GEN:
                return gen[frame & 1];
            case World.B_SOLAR:
                return solar[frame & 1];
            case World.B_BATT:
                return batt;
            case World.B_POLE:
                return pole;
            case World.B_CTRL:
                return ctrl[d * 2 + (frame & 1)];
            default:
                return null;
        }
    }

    private static void fill4(Image[] dst, int frame, int frames, int type) {
        int[] p = grab(type, frame);
        for (int d = 0; d < 4; d++) {
            dst[d * frames + frame] = Image.createRGBImage(p, TS, TS, true);
            p = rot(p);
        }
    }

    private static int[] grab(int type, int frame) {
        Image im = Image.createImage(TS, TS);
        Graphics g = im.getGraphics();
        g.setColor(KEY);
        g.fillRect(0, 0, TS, TS);
        paintBuilding(g, type, frame);
        return key(im, TS);
    }

    /** Пиксели картинки; цвет-ключ - прозрачный. Сравнение по 5-6-5 битам: экран 65K. */
    private static int[] key(Image im, int s) {
        int[] p = new int[s * s];
        im.getRGB(p, 0, s, 0, 0, s, s);
        for (int i = 0; i < p.length; i++) {
            p[i] = (p[i] & 0xF8FCF8) == 0xF800F8 ? 0 : (p[i] | 0xFF000000);
        }
        return p;
    }

    /** Поворот на 90 градусов по часовой: верх становится правой стороной. */
    private static int[] rot(int[] p) {
        int[] q = new int[TS * TS];
        for (int y = 0; y < TS; y++) {
            for (int x = 0; x < TS; x++) {
                q[x * TS + (TS - 1 - y)] = p[y * TS + x];
            }
        }
        return q;
    }

    private static void px(Graphics g, int c, int x, int y) {
        g.setColor(c);
        g.fillRect(x, y, 1, 1);
    }

    private static void rect(Graphics g, int c, int x, int y, int w, int h) {
        g.setColor(c);
        g.fillRect(x, y, w, h);
    }

    private static final int[] ORE_C = {0, 0x8C9CB8, 0xC8743A, 0x1C1C20, 0xA49C8C};
    private static final int[] ORE_L = {0, 0xD0DCEC, 0xF8B070, 0x5A5A66, 0xD4CCC0};

    private static void paintTerrain(Graphics g, int t) {
        switch (t) {
            case World.T_ROCK:
                rect(g, 0x34362F, 0, 0, TS, TS);
                g.setColor(0x6A675E);
                g.fillRoundRect(1, 1, 10, 10, 6, 6);
                g.setColor(0x8E8A80);
                g.fillRoundRect(2, 2, 6, 4, 3, 3);
                g.setColor(0x45433D);
                g.drawLine(6, 6, 9, 9);
                g.drawLine(4, 8, 6, 6);
                break;
            case World.T_WATER:
                rect(g, 0x24548E, 0, 0, TS, TS);
                g.setColor(0x4C7EBC);
                g.drawLine(1, 3, 3, 2);
                g.drawLine(3, 2, 5, 3);
                g.drawLine(6, 8, 8, 7);
                g.drawLine(8, 7, 10, 8);
                break;
            case 0:
            case 7:
                rect(g, 0x3A5A2A, 0, 0, TS, TS);
                if (t == 0) {
                    px(g, 0x4A6E36, 2, 3);
                    px(g, 0x4A6E36, 8, 8);
                    px(g, 0x2E4A22, 6, 1);
                    px(g, 0x2E4A22, 3, 9);
                } else {
                    px(g, 0x4A6E36, 9, 2);
                    px(g, 0x4A6E36, 3, 6);
                    px(g, 0x4A6E36, 4, 6);
                    px(g, 0x2E4A22, 7, 10);
                }
                break;
            default: {
                // месторождение: тёмная земля и куски руды
                rect(g, 0x4A4130, 0, 0, TS, TS);
                int c = ORE_C[t], l = ORE_L[t];
                rect(g, c, 1, 1, 4, 3);
                rect(g, c, 7, 2, 3, 3);
                rect(g, c, 2, 7, 3, 3);
                rect(g, c, 7, 7, 4, 4);
                px(g, l, 1, 1);
                px(g, l, 7, 2);
                px(g, l, 2, 7);
                px(g, l, 7, 7);
                px(g, l, 8, 7);
                break;
            }
        }
    }

    /** Лоток выхода у верхнего края. */
    private static void chute(Graphics g) {
        rect(g, 0x202226, 4, 0, 4, 2);
        rect(g, 0xF0E070, 5, 0, 2, 1);
    }

    private static void paintBuilding(Graphics g, int type, int f) {
        switch (type) {
            case World.B_BELT: {
                rect(g, 0x34373C, 0, 0, TS, TS);
                rect(g, 0x767C86, 0, 0, 1, TS);
                rect(g, 0x767C86, TS - 1, 0, 1, TS);
                rect(g, 0x26282C, 1, 0, 1, TS);
                rect(g, 0x26282C, TS - 2, 0, 1, TS);
                g.setColor(0x5C626C);
                for (int y = f == 0 ? 3 : 0; y < TS; y += 6) {
                    g.drawLine(3, y + 2, 5, y);
                    g.drawLine(6, y, 8, y + 2);
                }
                break;
            }
            case World.B_DRILL:
                g.setColor(0x5A4010);
                g.fillRoundRect(1, 2, 10, 10, 4, 4);
                g.setColor(0xD09A28);
                g.fillRoundRect(2, 3, 8, 8, 3, 3);
                g.setColor(0x404040);
                g.fillArc(3, 4, 6, 6, 0, 360);
                g.setColor(0xB8B8B8);
                if (f == 0) {
                    g.drawLine(4, 7, 7, 7);
                    g.drawLine(6, 5, 6, 8);
                } else {
                    g.drawLine(4, 5, 7, 8);
                    g.drawLine(4, 8, 7, 5);
                }
                chute(g);
                break;
            case World.B_FURNACE:
                rect(g, 0x4A1C12, 1, 1, 10, 11);
                rect(g, 0x8A3A26, 2, 2, 8, 9);
                g.setColor(0x5A2418);
                g.drawLine(2, 4, 9, 4);
                g.drawLine(5, 2, 5, 3);
                rect(g, f == 0 ? 0x2A1410 : 0xFF8A20, 3, 6, 6, 4);
                if (f == 1) {
                    rect(g, 0xFFE060, 4, 8, 4, 2);
                }
                chute(g);
                break;
            case World.B_CHEST:
                rect(g, 0x4A2E12, 1, 2, 10, 10);
                rect(g, 0x9A6630, 2, 3, 8, 8);
                rect(g, 0x5A3A18, 2, 6, 8, 1);
                rect(g, 0x707070, 3, 3, 1, 8);
                rect(g, 0x707070, 8, 3, 1, 8);
                rect(g, 0xE0C040, 5, 5, 2, 3);
                chute(g);
                break;
            case World.B_ASM:
                g.setColor(0x1E2E4E);
                g.fillRoundRect(0, 1, 12, 11, 4, 4);
                g.setColor(0x4A6EA2);
                g.fillRoundRect(1, 2, 10, 9, 3, 3);
                rect(g, 0x24344E, 3, 3, 6, 6);
                px(g, f == 1 ? 0x70FF70 : 0x1A3A1A, 2, 9);
                px(g, f == 1 ? 0x70FF70 : 0x1A3A1A, 9, 9);
                chute(g);
                break;
            case World.B_SPLIT:
                g.setColor(0x3A2A5A);
                g.fillRoundRect(1, 1, 10, 10, 4, 4);
                g.setColor(0x7A64AA);
                g.fillRoundRect(2, 2, 8, 8, 3, 3);
                g.setColor(0xF0E8FF);
                g.fillTriangle(6, 0, 3, 3, 8, 3);
                g.fillTriangle(6, 11, 3, 8, 8, 8);
                g.fillTriangle(0, 6, 3, 3, 3, 8);
                g.fillTriangle(11, 6, 8, 3, 8, 8);
                rect(g, 0x3A2A5A, 5, 5, 2, 2);
                break;
            case World.B_CROSS:
                rect(g, 0x34373C, 3, 0, 6, TS);
                rect(g, 0x34373C, 0, 3, TS, 6);
                rect(g, 0x767C86, 2, 0, 1, 3);
                rect(g, 0x767C86, 9, 0, 1, 3);
                rect(g, 0x767C86, 2, 9, 1, 3);
                rect(g, 0x767C86, 9, 9, 1, 3);
                rect(g, 0x767C86, 0, 2, 3, 1);
                rect(g, 0x767C86, 0, 9, 3, 1);
                rect(g, 0x767C86, 9, 2, 3, 1);
                rect(g, 0x767C86, 9, 9, 3, 1);
                rect(g, 0x5C626C, 4, 4, 4, 4);
                break;
            case World.B_GEN:
                // ТЭЦ: тёмный стальной корпус, медная катушка, горящая топка
                rect(g, 0x262A30, 1, 1, 10, 10);
                rect(g, 0x5A606A, 2, 2, 8, 8);
                rect(g, 0xC87430, 3, 3, 6, 3);
                rect(g, f == 1 ? 0xFFE040 : 0x3A2418, 3, 7, 6, 2);
                px(g, f == 1 ? 0xFFFFFF : 0x806040, 5, 7);
                break;
            case World.B_SOLAR:
                // Солнечная панель: сине-голубые ячейки с серебряной сеткой
                rect(g, 0x606874, 1, 1, 10, 10);
                rect(g, f == 1 ? 0x2068C8 : 0x16386A, 2, 2, 8, 8);
                g.setColor(f == 1 ? 0x70B8F8 : 0x3A5880);
                g.drawLine(2, 5, 9, 5);
                g.drawLine(2, 8, 9, 8);
                g.drawLine(5, 2, 5, 9);
                g.drawLine(8, 2, 8, 9);
                break;
            case World.B_BATT:
                // Аккумулятор: зелёный блок с клеммами + / -
                rect(g, 0x202826, 1, 2, 10, 9);
                rect(g, 0x3C524C, 2, 3, 8, 7);
                rect(g, 0xE0C040, 3, 1, 2, 2);
                rect(g, 0x90A0B0, 7, 1, 2, 2);
                rect(g, 0x30C860, 3, 5, 6, 3);
                break;
            case World.B_POLE:
                // Опора ЛЭП: крестовина и медный изолятор
                rect(g, 0x5A626C, 5, 2, 2, 9);
                rect(g, 0x808A96, 2, 4, 8, 2);
                px(g, 0xF8D848, 2, 3);
                px(g, 0xF8D848, 9, 3);
                px(g, 0xF8D848, 5, 1);
                break;
            case World.B_CTRL:
                // Программируемый контроллер: тёмная плата, стрелка к цели, светодиод
                rect(g, 0x182A24, 1, 2, 10, 9);
                rect(g, 0x2A5E4A, 2, 3, 8, 7);
                rect(g, 0x101816, 4, 4, 4, 4);
                px(g, f == 1 ? 0x40FF70 : 0xFF4840, 5, 5);
                px(g, f == 1 ? 0x40FF70 : 0xFF4840, 6, 5);
                chute(g);
                break;
            default:
                break;
        }
    }

    private static void paintHub(Graphics g) {
        int s = TS * 2;
        rect(g, 0x3A5A2A, 0, 0, s, s);
        rect(g, 0x1E2228, 0, 0, s, s);
        rect(g, 0x55606E, 1, 1, s - 2, s - 2);
        rect(g, 0x3C4550, 3, 3, s - 6, s - 6);
        g.setColor(0x4A5560);
        for (int y = 5; y < s - 4; y += 3) {
            g.drawLine(4, y, s - 5, y);
        }
        g.setColor(0x1E2228);
        g.fillArc(6, 6, 12, 12, 0, 360);
        g.setColor(0xE8B830);
        g.fillArc(7, 7, 10, 10, 0, 360);
        g.setColor(0x7A5A10);
        g.fillArc(10, 10, 4, 4, 0, 360);
        // приёмные окна со всех сторон
        g.setColor(0x101216);
        g.fillRect(4, 0, 4, 2);
        g.fillRect(16, 0, 4, 2);
        g.fillRect(4, s - 2, 4, 2);
        g.fillRect(16, s - 2, 4, 2);
        g.fillRect(0, 4, 2, 4);
        g.fillRect(0, 16, 2, 4);
        g.fillRect(s - 2, 4, 2, 4);
        g.fillRect(s - 2, 16, 2, 4);
    }

    private static void paintItem(Graphics g, int k) {
        switch (k) {
            case World.I_IRON:
            case World.I_COPPER: {
                int c = k == World.I_IRON ? 0xC8D0DC : 0xF08C4C;
                rect(g, k == World.I_IRON ? 0x5A6270 : 0x7A3A18, 0, 0, 6, 6);
                rect(g, c, 0, 0, 5, 5);
                px(g, 0xFFFFFF, 1, 1);
                break;
            }
            case World.I_BRICK:
                rect(g, 0x5A1A10, 0, 1, 6, 5);
                rect(g, 0xC0482E, 0, 1, 5, 4);
                rect(g, 0x7A2A1A, 0, 3, 5, 1);
                break;
            case World.I_GEAR:
                rect(g, 0x9AA0A8, 2, 0, 2, 6);
                rect(g, 0x9AA0A8, 0, 2, 6, 2);
                rect(g, 0x9AA0A8, 1, 1, 4, 4);
                rect(g, 0x30343A, 2, 2, 2, 2);
                break;
            case World.I_WIRE:
                rect(g, 0x5A3A10, 0, 0, 6, 6);
                g.setColor(0xF8C040);
                g.drawLine(0, 1, 5, 1);
                g.drawLine(0, 3, 5, 3);
                g.drawLine(0, 5, 5, 5);
                break;
            case World.I_CIRCUIT:
                rect(g, 0x0E3A14, 0, 0, 6, 6);
                rect(g, 0x2EA040, 0, 0, 5, 5);
                px(g, 0xF8E040, 1, 1);
                px(g, 0xF8E040, 3, 3);
                px(g, 0xF8E040, 3, 1);
                break;
            case World.I_MOTOR:
                rect(g, 0x10204A, 0, 0, 5, 6);
                rect(g, 0x3C64D0, 0, 1, 4, 4);
                rect(g, 0xC8C8C8, 4, 2, 2, 2);
                px(g, 0x9CB4F0, 1, 1);
                break;
            default: {
                // руда, уголь, камень - бесформенный кусок
                boolean coal = k == World.I_COAL;
                int edge = coal ? 0x9A9AAA : 0x2A2620;
                rect(g, edge, 1, 0, 4, 6);
                rect(g, edge, 0, 1, 6, 4);
                rect(g, coal ? 0x101014 : ORE_C[k], 1, 1, 4, 4);
                px(g, ORE_L[k], 1, 1);
                px(g, ORE_L[k], 2, 1);
                break;
            }
        }
    }
}
