package games.rogue;

/**
 * Поле зрения: рекурсивное затенение (recursive shadowcasting). Круг вокруг героя делится на
 * 8 октантов; в каждом строки просматриваются от героя наружу, а стены отбрасывают «тени» -
 * интервалы наклонов, которые дальше не просматриваются. Каждая клетка проверяется не больше
 * одного раза на октант.
 *
 * Наклоны - дроби с положительным знаменателем (числитель, знаменатель), сравниваются
 * перекрёстным умножением: ни float (на телефоне ~0,85 мкс за действие), ни деления.
 */
final class Fov {
    /** Множители xx, xy, yx, yy для 8 октантов. */
    private static final int[] M = {
        1, 0, 0, -1, -1, 0, 0, 1,
        0, 1, -1, 0, 0, -1, 1, 0,
        0, 1, 1, 0, 0, -1, -1, 0,
        1, 0, 0, 1, -1, 0, 0, -1,
    };

    private Fov() {
    }

    /** Заполнить L.vis видимыми из (x,y) клетками в радиусе r; они же попадают в память L.seen. */
    static void compute(Level L, int x, int y, int r) {
        compute(L, x, y, r, r);
    }

    /**
     * Видимость с двумя радиусами: до r видно всё, от r до far - только освещённые клетки
     * (L.lit, грибы в грибницах). Видимое заносится в память.
     */
    static void compute(Level L, int x, int y, int r, int far) {
        byte[] v = L.vis;
        for (int i = 0; i < Level.N; i++) {
            v[i] = 0;
        }
        if (L.inside(x, y)) {
            v[y * Level.W + x] = 1;
        }
        for (int o = 0; o < 8; o++) {
            cast(L, x, y, 1, 1, 1, 0, 1, far, M[o], M[8 + o], M[16 + o], M[24 + o]);
        }
        // память и тьма за радиусом r: только квадрат вокруг героя
        int r2 = r * r + r;
        byte[] seen = L.seen, lit = L.lit;
        int x0 = Math.max(0, x - far), x1 = Math.min(Level.W - 1, x + far);
        int y0 = Math.max(0, y - far), y1 = Math.min(Level.H - 1, y + far);
        for (int yy = y0; yy <= y1; yy++) {
            int dy = yy - y, o = yy * Level.W;
            for (int xx = x0; xx <= x1; xx++) {
                int i = o + xx;
                if (v[i] == 0) {
                    continue;
                }
                int dx = xx - x;
                if (far > r && dx * dx + dy * dy >= r2 && lit[i] == 0) {
                    v[i] = 0;
                    continue;
                }
                seen[i] = 1;
            }
        }
    }

    /**
     * Строки j = row..r одного октанта. start = sn/sd, end = en/ed - наклоны (1 - диагональ,
     * 0 - ось), в пределах которых ещё есть свет. Встретив стену, продолжаем рекурсивно за ней с
     * суженным интервалом. Наклоны краёв клетки (dx, -j): левый (1-2dx)/(2j-1), правый (-1-2dx)/(2j+1).
     */
    private static void cast(Level L, int cx, int cy, int row, int sn, int sd, int en, int ed, int r,
            int xx, int xy, int yx, int yy) {
        if (sn * ed < en * sd) {
            return;
        }
        int r2 = r * r + r;
        int nsn = 0, nsd = 1;
        byte[] vis = L.vis;
        for (int j = row; j <= r; j++) {
            int dx = -j - 1, dy = -j;
            boolean blocked = false;
            int ld = 2 * j - 1, rd = 2 * j + 1;
            while (dx <= 0) {
                dx++;
                int X = cx + dx * xx + dy * xy, Y = cy + dx * yx + dy * yy;
                int ln = 1 - 2 * dx, rn = -1 - 2 * dx;
                // start < rs: клетка правее света
                if (sn * rd < rn * sd) {
                    continue;
                }
                // end > ls: клетка левее света - строка кончилась
                if (en * ld > ln * ed) {
                    break;
                }
                boolean in = X >= 0 && Y >= 0 && X < Level.W && Y < Level.H;
                if (in && dx * dx + dy * dy < r2) {
                    vis[Y * Level.W + X] = 1;
                }
                boolean wall = !in || !Level.walkT(L.t[Y * Level.W + X]);
                if (blocked) {
                    if (wall) {
                        nsn = rn;
                        nsd = rd;
                        continue;
                    }
                    blocked = false;
                    sn = nsn;
                    sd = nsd;
                } else if (wall && j < r) {
                    blocked = true;
                    cast(L, cx, cy, j + 1, sn, sd, ln, ld, r, xx, xy, yx, yy);
                    nsn = rn;
                    nsd = rd;
                }
            }
            if (blocked) {
                break;
            }
        }
    }
}
