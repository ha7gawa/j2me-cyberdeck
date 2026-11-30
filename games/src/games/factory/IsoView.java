package games.factory;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Изометрический вид «Цеха» (2:1) с поворотом на 90 градусов. Мир тот же; меняется только
 * рисование и то, куда двигает курсор джойстик.
 *
 * Поворот rot (0..3, по часовой): клетка (x, y) переходит в повёрнутые оси (u, v):
 * 0: (x, y), 1: (47 - y, x), 2: (47 - x, 47 - y), 3: (y, 47 - x). Направление d -> (d + rot) & 3.
 * На экране ромб клетки (u, v) лежит в X = (u - v) * 12, Y = (u + v) * 6 (левый верхний угол
 * рамки 24x12). Рисуем по диагоналям s = u + v от дальней к ближней: всё, что ближе к зрителю,
 * рисуется позже и закрывает то, что дальше, - здания с высотой перекрываются правильно.
 *
 * Земля (плоская, не меняется) рисуется в отдельную картинку-кэш и перерисовывается только при
 * сдвиге камеры или повороте; в кадре это один drawImage, поверх - здания, предметы, курсор.
 */
final class IsoView {
    static final int W1 = World.W - 1;
    /** Сдвиг по X, чтобы у всех клеток X был >= 0. */
    static final int OX = W1 * 12;
    private static final int TL = Graphics.TOP | Graphics.LEFT;

    World w;
    int rot;
    int camX, camY;
    /** Окно карты на экране. */
    int sw = 128, mapY, mapH;

    private Image cache;
    /** Сколько ромбов земли нарисовано при последней перерисовке кэша (для оценки скорости). */
    int groundCalls;
    private final int[] xy = new int[2];
    private int cX = Integer.MIN_VALUE, cY, cRot, cW, cH;
    private World cWorld;
    /** Версия местности в кэше: иссякшая жила становится землёй (World.terVer). */
    private int cTer;

    IsoView() {
    }

    // ---------- повороты ----------

    int u(int x, int y) {
        switch (rot) {
            case 1:
                return W1 - y;
            case 2:
                return W1 - x;
            case 3:
                return y;
            default:
                return x;
        }
    }

    int v(int x, int y) {
        switch (rot) {
            case 1:
                return x;
            case 2:
                return W1 - y;
            case 3:
                return W1 - x;
            default:
                return y;
        }
    }

    /** Клетка мира по повёрнутым (u, v): x - в [0], y - в [1]. */
    void world(int u, int v, int[] out) {
        switch (rot) {
            case 1:
                out[0] = v;
                out[1] = W1 - u;
                break;
            case 2:
                out[0] = W1 - u;
                out[1] = W1 - v;
                break;
            case 3:
                out[0] = W1 - v;
                out[1] = u;
                break;
            default:
                out[0] = u;
                out[1] = v;
                break;
        }
    }

    /** Экранный X рамки клетки (левый край ромба). */
    int sx(int x, int y) {
        return (u(x, y) - v(x, y)) * 12 + OX - camX;
    }

    /** Экранный Y рамки клетки (верх ромба на уровне земли). */
    int sy(int x, int y) {
        return (u(x, y) + v(x, y)) * 6 - camY + mapY;
    }

    /** Высота того, что стоит на клетке (для курсора и плашек). */
    int heightAt(int i) {
        int b = w.bt[i];
        if (b != 0) {
            return IsoArt.HB[b];
        }
        if (w.ter[i] == World.T_ROCK) {
            return IsoArt.HR[rockKind(i)];
        }
        return 0;
    }

    private static int rockKind(int i) {
        return ((i * 7) >> 2) & 1;
    }

    /** Камера держит курсор в средней части окна; center - сразу по центру. */
    void follow(int cx, int cy, boolean center) {
        int px = (u(cx, cy) - v(cx, cy)) * 12 + OX + 12;
        int py = (u(cx, cy) + v(cx, cy)) * 6 + 6;
        if (center) {
            camX = px - sw / 2;
            camY = py - mapH / 2;
            return;
        }
        int mx = 36, my = 30;
        if (px - camX < mx) {
            camX = px - mx;
        } else if (px - camX > sw - mx) {
            camX = px - sw + mx;
        }
        if (py - camY < my) {
            camY = py - my;
        } else if (py - camY > mapH - my + 8) {
            camY = py - mapH + my - 8;
        }
    }

    private static int floorDiv(int a, int b) {
        return a >= 0 ? a / b : -((-a + b - 1) / b);
    }

    // ---------- земля ----------

    private void groundLayer() {
        if (cache == null || cWorld != w || cX != camX || cY != camY || cRot != rot || cW != sw || cH != mapH
                || cTer != w.terVer) {
            if (cache == null || cW != sw || cH != mapH) {
                cache = Image.createImage(sw, mapH);
            }
            cX = camX;
            cY = camY;
            cRot = rot;
            cW = sw;
            cH = mapH;
            cWorld = w;
            cTer = w.terVer;
            Graphics g = cache.getGraphics();
            groundCalls = 0;
            g.setColor(0x0C1018);
            g.fillRect(0, 0, sw, mapH);
            int s0 = Math.max(0, floorDiv(camY - 12, 6)), s1 = Math.min(W1 * 2, floorDiv(camY + mapH, 6) + 1);
            int d0 = Math.max(-W1, floorDiv(camX - OX - 24, 12)), d1 = Math.min(W1, floorDiv(camX - OX + sw, 12) + 1);
            int[] xy = this.xy;
            byte[] ter = w.ter;
            for (int s = s0; s <= s1; s++) {
                for (int d = d0; d <= d1; d++) {
                    if (((s + d) & 1) != 0) {
                        continue;
                    }
                    int u = (s + d) >> 1, v = (s - d) >> 1;
                    if (u < 0 || v < 0 || u > W1 || v > W1) {
                        continue;
                    }
                    world(u, v, xy);
                    int x = xy[0], y = xy[1];
                    int t = ter[y * World.W + x];
                    int X = d * 12 + OX - camX, Y = s * 6 - camY;
                    g.drawImage(IsoArt.ground[t == 0 && ((x * 7 + y * 13) & 3) == 0 ? 7 : t], X, Y, TL);
                    groundCalls++;
                    // передний край карты - земляной срез
                    if (v == W1) {
                        g.drawImage(IsoArt.edgeL, X, Y, TL);
                    }
                    if (u == W1) {
                        g.drawImage(IsoArt.edgeR, X, Y, TL);
                    }
                }
            }
        }
    }

    // ---------- кадр ----------

    /**
     * Нарисовать окно карты. cx, cy - курсор; ghost - что строить (0 - ничего), gdir - его
     * направление в мире, ok - можно ли строить, blink - мигание, frame - кадр анимации.
     * Возвращает число вызовов drawImage (для оценки скорости).
     */
    int paint(Graphics g, int cx, int cy, int ghost, int gdir, boolean ok, boolean blink, int curCol) {
        groundLayer();
        g.drawImage(cache, 0, mapY, TL);
        int calls = 1;
        int s0 = Math.max(0, floorDiv(camY - 12, 6));
        int s1 = Math.min(W1 * 2, floorDiv(camY + mapH + IsoArt.HMAX, 6) + 1);
        int d0 = Math.max(-W1, floorDiv(camX - OX - 24, 12)), d1 = Math.min(W1, floorDiv(camX - OX + sw, 12) + 1);
        int anim = w.tick & 1, slow = (w.tick >> 1) & 1;
        byte[] bt = w.bt, ter = w.ter, dir = w.dir;
        int[] xy = this.xy;
        int ci = cy * World.W + cx;
        // База: наименьшие повёрнутые координаты её клеток
        int hu = Math.min(u(w.hubX, w.hubY), u(w.hubX + 1, w.hubY + 1));
        int hv = Math.min(v(w.hubX, w.hubY), v(w.hubX + 1, w.hubY + 1));
        for (int s = s0; s <= s1; s++) {
            for (int d = d0; d <= d1; d++) {
                if (((s + d) & 1) != 0) {
                    continue;
                }
                int u = (s + d) >> 1, v = (s - d) >> 1;
                if (u < 0 || v < 0 || u > W1 || v > W1) {
                    continue;
                }
                world(u, v, xy);
                int i = xy[1] * World.W + xy[0];
                int b = bt[i];
                int X = d * 12 + OX - camX, Y = s * 6 - camY + mapY;
                if (i == ci && ghost != 0 && blink) {
                    // призрак здания - в общем порядке, чтобы его закрывало то, что ближе
                    int h = IsoArt.HB[ghost];
                    g.drawImage(IsoArt.building(ghost, (gdir + rot) & 3, 0), X, Y - h, TL);
                    calls++;
                    if (ghost != World.B_SPLIT && ghost != World.B_CROSS
                            && (ghost < World.B_GEN || ghost > World.B_POLE)) {
                        arrow(g, X + 12, Y + 6 - h, (gdir + rot) & 3, FactoryGame.C_ACC);
                    }
                    continue;
                }
                if (b == 0) {
                    if (ter[i] == World.T_ROCK) {
                        int k = rockKind(i);
                        g.drawImage(IsoArt.rock[k], X, Y - IsoArt.HR[k], TL);
                        calls++;
                    }
                    continue;
                }
                if (b == World.B_HUB) {
                    int q = (v - hv) * 2 + (u - hu);
                    g.drawImage(IsoArt.hub[q], X, Y - IsoArt.HB[b], TL);
                    calls++;
                    continue;
                }
                int fr;
                if (b == World.B_BELT) {
                    fr = anim;
                } else if (b == World.B_FURNACE) {
                    fr = w.rc[i] > 0 && w.a[i] > 0 && !w.outFull(i) ? 1 : 0;
                } else if (b == World.B_GEN || b == World.B_SOLAR || b == World.B_CTRL) {
                    fr = w.mp[i] > 0 ? 1 : 0;
                } else {
                    fr = w.mp[i] > 0 ? slow : 0;
                }
                int h = IsoArt.HB[b];
                g.drawImage(IsoArt.building(b, (dir[i] + rot) & 3, fr), X, Y - h, TL);
                calls++;
                calls += contents(g, i, b, X, Y, h);
            }
        }
        // провода энергосети (если на карте есть энергосеть)
        if (w.hasPower() && w.nWires > 0) {
            g.setColor(0xE8C840);
            for (int k = 0; k < w.nWires; k++) {
                int a = w.wireA[k], b2 = w.wireB[k];
                int ax = sx(a % World.W, a / World.W) + 12;
                int ay = sy(a % World.W, a / World.W) + 6 - IsoArt.HB[w.bt[a]];
                int bx = sx(b2 % World.W, b2 / World.W) + 12;
                int by = sy(b2 % World.W, b2 / World.W) + 6 - IsoArt.HB[w.bt[b2]];
                g.drawLine(ax, ay, bx, by);
            }
        }
        // рамка курсора - поверх всего, чтобы была видна и за высоким зданием
        int X = sx(cx, cy), Y = sy(cx, cy);
        diamond(g, X, Y - (ghost != 0 ? 0 : heightAt(ci)), curCol);
        return calls;
    }

    /** Предмет на конвейере, значок рецепта, полоска хода, красная точка. */
    private int contents(Graphics g, int i, int b, int X, int Y, int h) {
        int cxp = X + 12, cyp = Y + 6 - h;  // центр верха
        int calls = 0;
        switch (b) {
            case World.B_BELT: {
                int k = w.it[i];
                if (k == 0) {
                    return 0;
                }
                int p = w.pr[i], dx, dy;
                if (p < 2) {
                    int e = w.rc[i];
                    dx = -World.DX[e] * (6 - p * 3);
                    dy = -World.DY[e] * (6 - p * 3);
                } else {
                    int d = w.dir[i];
                    dx = World.DX[d] * (p - 2) * 3;
                    dy = World.DY[d] * (p - 2) * 3;
                }
                // смещение в текселях -> повёрнутые оси -> экран (тексель u = 1 px вправо и 1/2 px вниз)
                int du, dv;
                switch (rot) {
                    case 1:
                        du = -dy;
                        dv = dx;
                        break;
                    case 2:
                        du = -dx;
                        dv = -dy;
                        break;
                    case 3:
                        du = dy;
                        dv = -dx;
                        break;
                    default:
                        du = dx;
                        dv = dy;
                        break;
                }
                g.drawImage(Art.item[k], cxp + du - dv - 3, cyp + ((du + dv) >> 1) - 5, TL);
                return 1;
            }
            case World.B_SPLIT:
            case World.B_CROSS:
                if (w.it[i] != 0) {
                    g.drawImage(Art.item[w.it[i]], cxp - 3, cyp - 5, TL);
                    return 1;
                }
                return 0;
            case World.B_CHEST:
                if (w.o[i] > 0) {
                    g.drawImage(Art.item[w.ok[i]], cxp - 3, cyp - 4, TL);
                    calls++;
                }
                break;
            case World.B_ASM:
                g.drawImage(Art.item[World.REC[w.rc[i]][4]], cxp - 3, cyp - 3, TL);
                calls++;
                break;
            default:
                break;
        }
        int mp = w.mp[i];
        int top = Y - h - 1;
        if (mp > 0) {
            int len = mp * 8 / w.cycle(i);
            g.setColor(0x101010);
            g.fillRect(X + 8, top - 2, 8, 2);
            g.setColor(FactoryGame.C_GOOD);
            g.fillRect(X + 8, top - 2, len, 2);
        }
        if (w.outFull(i)) {
            g.setColor(0x000000);
            g.fillRect(X + 17, top - 4, 4, 4);
            g.setColor(FactoryGame.C_BAD);
            g.fillRect(X + 18, top - 3, 2, 2);
        }
        return calls;
    }

    /** Рамка-ромб клетки: чёрный контур снаружи, цветной внутри. */
    static void diamond(Graphics g, int X, int Y, int col) {
        g.setColor(0x000000);
        g.drawLine(X, Y + 5, X + 10, Y);
        g.drawLine(X + 13, Y, X + 23, Y + 5);
        g.drawLine(X + 23, Y + 6, X + 13, Y + 11);
        g.drawLine(X + 10, Y + 11, X, Y + 6);
        g.setColor(col);
        g.drawLine(X + 1, Y + 5, X + 11, Y);
        g.drawLine(X + 12, Y, X + 22, Y + 5);
        g.drawLine(X + 22, Y + 6, X + 12, Y + 11);
        g.drawLine(X + 11, Y + 11, X + 1, Y + 6);
    }

    /** Стрелка выхода от центра (x, y) в экранном направлении dd (0 - вправо-вверх, по часовой). */
    static void arrow(Graphics g, int x, int y, int dd, int col) {
        arrow(g, x, y, dd, col, 9, 3);
    }

    /** То же с длиной: острие на len, основание на base от центра. */
    static void arrow(Graphics g, int x, int y, int dd, int col, int len, int base) {
        // направление на экране (2sx, sy), перпендикуляр к нему (-sy, 2sx)
        int sx = dd == 0 || dd == 1 ? 1 : -1, sy = dd == 1 || dd == 2 ? 1 : -1;
        int tx = x + len * sx, ty = y + (len * sy) / 2;
        int bx = x + base * sx, by = y + (base * sy) / 2;
        int px = -sy * 2, py = sx * 4;
        if (len - base < 6) {
            px = -sy;
            py = sx * 2;
        }
        g.setColor(0x000000);
        g.fillTriangle(tx + sx, ty + sy, bx + px + sx, by + py, bx - px - sx, by - py);
        g.setColor(col);
        g.fillTriangle(tx, ty, bx + px, by + py, bx - px, by - py);
    }

    /** Вершины ромба значка по часовой, начиная с верхней: ребро k - север при повороте k. */
    private static final int[] CEX = {8, 16, 8, 0, 8}, CEY = {0, 4, 8, 4, 0};

    /**
     * Значок поворота: маленький ромб-карта, её северный край - жёлтый. При повороте 0 север -
     * правое верхнее ребро (туда же смотрит «вверх» джойстика).
     */
    static void compass(Graphics g, int x, int y, int rot, int col) {
        int[] ex = CEX, ey = CEY;
        g.setColor(0x000000);
        g.fillRect(x, y, 19, 11);
        int ax = x + 1, ay = y + 1;
        g.setColor(0x3A5A2A);
        g.fillTriangle(ax + 8, ay, ax + 16, ay + 4, ax, ay + 4);
        g.fillTriangle(ax + 8, ay + 8, ax + 16, ay + 4, ax, ay + 4);
        for (int k = 0; k < 4; k++) {
            boolean north = k == (rot & 3);
            g.setColor(north ? col : FactoryGame.C_EDGE);
            g.drawLine(ax + ex[k], ay + ey[k], ax + ex[k + 1], ay + ey[k + 1]);
            if (north) {
                int dy = k == 0 || k == 3 ? 1 : -1;
                g.drawLine(ax + ex[k], ay + ey[k] + dy, ax + ex[k + 1], ay + ey[k + 1] + dy);
            }
        }
    }
}
