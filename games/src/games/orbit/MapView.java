package games.orbit;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Орбитальная карта в стиле KSP (128x160, 0 float, 0 new в paint()):
 * - планета в центре, 4 орбитальные станции на своих орбитах;
 * - предсказанная траектория точками (Ap, Pe, сближение для манёвра Гомана);
 * - переключение масштаба (Система / Корабль) и ускорение времени x1 / x4 / x16.
 */
final class MapView {
    static final int W = 128;
    static final int H = 160;
    static final int TOP_H = 14;
    static final int BOT_H = 26;
    static final int MAP_CY = TOP_H + (H - TOP_H - BOT_H) / 2;
    static final int MAP_CX = W / 2;

    /** false = вся система (r до 480), true = крупный план вокруг корабля. */
    boolean localZoom;

    private final char[] cbuf = new char[48];
    private Font smallFont;

    void paint(Graphics g, World w) {
        if (smallFont == null) {
            smallFont = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        }
        g.setClip(0, 0, W, H);
        g.setColor(0x030712);
        g.fillRect(0, 0, W, H);

        // Параметры проекции карты (в км на пиксель -> храним как scaleQ8 = пикселей на 256 км)
        // Вся система: 470 км -> 56 пикс -> scaleQ8 = 56 * 256 / 470 = 30
        // Крупный план: 120 км -> 56 пикс -> scaleQ8 = 120
        int scaleQ8 = localZoom ? 116 : 30;
        int camX = localZoom ? w.px : 0;
        int camY = localZoom ? w.py : 0;

        g.setClip(0, TOP_H, W, H - TOP_H - BOT_H);

        // 1. Опорные круговые орбиты станций
        int pcx = mapX(0, camX, scaleQ8);
        int pcy = mapY(0, camY, scaleQ8);
        for (int i = 0; i < World.ST_N; i++) {
            int sr = (World.ST_RAD[i] * scaleQ8) >> 8;
            if (sr > 2 && sr < 500) {
                g.setColor(w.target == i ? 0x284A68 : 0x122238);
                g.drawArc(pcx - sr, pcy - sr, sr * 2, sr * 2, 0, 360);
            }
        }

        // 2. Центральная планета и атмосфера
        int pr = (World.R_PLANET * scaleQ8) >> 8;
        if (pr < 4) {
            pr = 4;
        }
        g.setColor(0x1858A8);
        g.fillArc(pcx - pr, pcy - pr, pr * 2, pr * 2, 0, 360);
        g.setColor(0x50C8FF);
        g.drawArc(pcx - pr, pcy - pr, pr * 2, pr * 2, 0, 360);
        int ar = ((World.R_PLANET + 7) * scaleQ8) >> 8;
        if (ar > pr) {
            g.setColor(0x204868);
            g.drawArc(pcx - ar, pcy - ar, ar * 2, ar * 2, 0, 360);
        }

        // 3. Предсказанная траектория орбиты точками (KSP!)
        int trajCol = w.predCrash ? 0xFF4848 : 0x38E8C8;
        g.setColor(trajCol);
        int prevX = mapX(w.px, camX, scaleQ8);
        int prevY = mapY(w.py, camY, scaleQ8);
        for (int i = 0; i < w.predLen; i++) {
            int nx = mapX(w.predX[i], camX, scaleQ8);
            int ny = mapY(w.predY[i], camY, scaleQ8);
            if ((i & 1) == 0) {
                g.drawLine(prevX, prevY, nx, ny);
            } else {
                g.fillRect(nx, ny, 2, 2);
            }
            prevX = nx;
            prevY = ny;
        }

        // 4. Маркеры Ap (апогей) и Pe (перигей)
        g.setFont(smallFont);
        int apSx = mapX(w.apX, camX, scaleQ8);
        int apSy = mapY(w.apY, camY, scaleQ8);
        g.setColor(0xFFE040);
        g.fillRect(apSx - 2, apSy - 2, 4, 4);
        cbuf[0] = 'A';
        cbuf[1] = 'p';
        g.drawChars(cbuf, 0, 2, apSx + 3, apSy - 5, Graphics.TOP | Graphics.LEFT);

        int peSx = mapX(w.peX, camX, scaleQ8);
        int peSy = mapY(w.peY, camY, scaleQ8);
        g.setColor(w.predCrash ? 0xFF3030 : 0xFF8830);
        g.fillRect(peSx - 2, peSy - 2, 4, 4);
        cbuf[0] = 'P';
        cbuf[1] = 'e';
        g.drawChars(cbuf, 0, 2, peSx + 3, peSy - 5, Graphics.TOP | Graphics.LEFT);

        // 5. Точка сближения со станцией-целью (Гоман!)
        if (w.target < World.ST_N && w.encDist < 65) {
            int ex = mapX(w.encX, camX, scaleQ8);
            int ey = mapY(w.encY, camY, scaleQ8);
            int stx = mapX(w.encStX, camX, scaleQ8);
            int sty = mapY(w.encStY, camY, scaleQ8);
            g.setColor(w.encDist < 28 ? 0x50FF70 : 0xFF50FF);
            g.drawLine(ex, ey, stx, sty);
            g.drawLine(ex - 3, ey - 3, ex + 3, ey + 3);
            g.drawLine(ex - 3, ey + 3, ex + 3, ey - 3);
        }

        // 6. Астероиды (точки)
        g.setColor(0x686460);
        for (int i = 0; i < World.AST_N; i++) {
            if (w.astAlive[i]) {
                int ax = mapX(w.astX[i], camX, scaleQ8);
                int ay = mapY(w.astY[i], camY, scaleQ8);
                g.fillRect(ax, ay, 2, 2);
            }
        }

        // 7. Станции
        for (int i = 0; i < World.ST_N; i++) {
            int sx = mapX(w.stX[i], camX, scaleQ8);
            int sy = mapY(w.stY[i], camY, scaleQ8);
            g.setColor(World.ST_COL[i]);
            g.fillRect(sx - 2, sy - 2, 5, 5);
            if (w.target == i) {
                g.setColor(0xFFFFFF);
                g.drawRect(sx - 4, sy - 4, 8, 8);
            }
            cbuf[0] = (char) ('1' + i);
            g.drawChars(cbuf, 0, 1, sx + 4, sy - 5, Graphics.TOP | Graphics.LEFT);
        }

        // 8. Пираты (красные треугольники)
        for (int i = 0; i < World.PIR_N; i++) {
            if (w.pirAlive[i]) {
                int sx = mapX(w.pirX[i], camX, scaleQ8);
                int sy = mapY(w.pirY[i], camY, scaleQ8);
                g.setColor(0xFF4040);
                g.fillTriangle(sx, sy - 3, sx - 3, sy + 2, sx + 3, sy + 2);
                if (w.target == World.ST_N + i) {
                    g.setColor(0xFFFFFF);
                    g.drawRect(sx - 4, sy - 4, 8, 8);
                }
            }
        }

        // 9. Корабль игрока: стрелка носа + зелёный вектор скорости + пламя тяги
        int px = mapX(w.px, camX, scaleQ8);
        int py = mapY(w.py, camY, scaleQ8);
        // Вектор скорости (проград)
        int spd = Fx.hypot2(w.vx, w.vy);
        if (spd > Fx.ONE / 2) {
            int vxPx = (int) (((long) w.vx * 11) / spd);
            int vyPx = -(int) (((long) w.vy * 11) / spd);
            g.setColor(0x40FF70);
            g.drawLine(px, py, px + vxPx, py + vyPx);
        }
        // Нос корабля
        int nx = (Fx.cos(w.yaw) * 6) >> Fx.SHIFT;
        int ny = -(Fx.sin(w.yaw) * 6) >> Fx.SHIFT;
        int lx = (Fx.cos(w.yaw + 360) * 4) >> Fx.SHIFT;
        int ly = -(Fx.sin(w.yaw + 360) * 4) >> Fx.SHIFT;
        int rx = (Fx.cos(w.yaw - 360) * 4) >> Fx.SHIFT;
        int ry = -(Fx.sin(w.yaw - 360) * 4) >> Fx.SHIFT;
        g.setColor(0xFFFFFF);
        g.fillTriangle(px + nx, py + ny, px + lx, py + ly, px + rx, py + ry);
        if (w.burning) {
            g.setColor(0xFF9020);
            g.drawLine(px, py, px - nx, py - ny);
        }

        // 10. Верхняя и нижняя панели HUD карты
        g.setClip(0, 0, W, H);
        drawTopHud(g, w);
        drawBottomHud(g, w);
        if (w.bannerT > 0 && w.banner != null) {
            int len = Fx.putStr(cbuf, 0, w.banner);
            if (w.bannerHasVal) {
                len = Fx.putInt(cbuf, len, w.bannerVal);
                if (w.bannerSuffix != null) {
                    len = Fx.putStr(cbuf, len, w.bannerSuffix);
                }
            }
            g.setColor(0x08101C);
            g.fillRect(2, H - BOT_H - 13, W - 4, 12);
            g.setColor(w.bannerCol);
            g.drawRect(2, H - BOT_H - 13, W - 5, 11);
            g.drawChars(cbuf, 0, len, W / 2, H - BOT_H - 13, Graphics.TOP | Graphics.HCENTER);
        }
    }

    private static int mapX(int wx, int camX, int scaleQ8) {
        return MAP_CX + (int) ((((long) (wx - camX)) * scaleQ8) >> 24);
    }

    private static int mapY(int wy, int camY, int scaleQ8) {
        return MAP_CY - (int) ((((long) (wy - camY)) * scaleQ8) >> 24);
    }

    private void drawTopHud(Graphics g, World w) {
        g.setFont(smallFont);
        g.setColor(0x0A1424);
        g.fillRect(0, 0, W, TOP_H);
        g.setColor(0x285078);
        g.drawLine(0, TOP_H - 1, W, TOP_H - 1);

        // Слева: Ap / Pe
        int len = Fx.putStr(cbuf, 0, "Ap:");
        len = Fx.putInt(cbuf, len, w.predAp);
        len = Fx.putStr(cbuf, len, " Pe:");
        len = Fx.putInt(cbuf, len, w.predPe);
        g.setColor(w.predCrash ? 0xFF5050 : 0xFFE060);
        g.drawChars(cbuf, 0, len, 2, 1, Graphics.TOP | Graphics.LEFT);

        // Справа: ускорение времени x1/x4/x16
        len = Fx.putStr(cbuf, 0, "x");
        len = Fx.putInt(cbuf, len, w.warp);
        g.setColor(w.warp > 1 ? 0x60FF80 : 0x90B8D8);
        g.drawChars(cbuf, 0, len, W - 2, 1, Graphics.TOP | Graphics.RIGHT);
    }

    private void drawBottomHud(Graphics g, World w) {
        int y0 = H - BOT_H;
        g.setFont(smallFont);
        g.setColor(0x0A1424);
        g.fillRect(0, y0, W, BOT_H);
        g.setColor(0x285078);
        g.drawLine(0, y0, W, y0);

        // Строка 1: цель, дистанция, сближение или dV
        int len = 0;
        if (w.target < World.ST_N) {
            len = Fx.putStr(cbuf, 0, World.ST_NAME[w.target]);
            len = Fx.putStr(cbuf, len, " ");
            len = Fx.putInt(cbuf, len, w.distToStation(w.target));
            len = Fx.putStr(cbuf, len, "к Сб:");
            len = Fx.putInt(cbuf, len, w.encDist > 999 ? 999 : w.encDist);
            g.setColor(World.ST_COL[w.target]);
        } else {
            len = Fx.putStr(cbuf, 0, "Пират V:");
            len = Fx.putFx1(cbuf, len, w.curSpeed);
            g.setColor(0xFF5858);
        }
        g.drawChars(cbuf, 0, len, 2, y0 + 2, Graphics.TOP | Graphics.LEFT);

        // Строка 2: Топливо, статус стыковки или подписи кнопок
        int dockSt = w.dockableStation();
        if (dockSt >= 0) {
            len = Fx.putStr(cbuf, 0, "[5]СТЫК ");
            len = Fx.putStr(cbuf, len, World.ST_NAME[dockSt]);
            g.setColor(0x50FF70);
            g.drawChars(cbuf, 0, len, 2, y0 + 14, Graphics.TOP | Graphics.LEFT);
        } else {
            len = Fx.putStr(cbuf, 0, "Т:");
            len = Fx.putInt(cbuf, len, w.fuel >> Fx.SHIFT);
            len = Fx.putStr(cbuf, len, " *Уск 5:");
            len = Fx.putStr(cbuf, len, localZoom ? "Сис" : "Зум");
            g.setColor(0x90B8D8);
            g.drawChars(cbuf, 0, len, 2, y0 + 14, Graphics.TOP | Graphics.LEFT);
        }
        len = Fx.putStr(cbuf, 0, "0:3D");
        g.setColor(0x60E8FF);
        g.drawChars(cbuf, 0, len, W - 2, y0 + 14, Graphics.TOP | Graphics.RIGHT);
    }
}
