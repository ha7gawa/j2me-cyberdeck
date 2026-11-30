package games.blocks;

/**
 * Освещение в прямоугольной области вокруг экрана, уровни 0..7.
 * Источники: небо (все клетки выше первой непрозрачной в столбце), светящиеся блоки и тусклое
 * свечение (2) нижней половины жаркого пласта у дна.
 * Распространение - «волна по уровням»: для L = 7..1 проходим область и от каждой клетки
 * с уровнем L даём соседям L-1 (листва и вход в камень стоят дороже). Каждая клетка получает
 * окончательный уровень, когда до неё доходит волна - очередь не нужна, память не выделяется.
 * Пересчёт только когда изменился мир, уровень неба или экран ушёл к краю области.
 */
final class Light {
    static final int MAX = 7;
    /** Запас вокруг экрана: свет дальше MAX клеток экрана не достанет. */
    static final int MARGIN = 10;

    final int rw, rh;
    final byte[] lv;
    private final byte[] bk;
    int x0, y0;
    int stampVersion = -1, stampSky = -1;
    /** Счётчик пересчётов (для тестов и отладки). */
    int computes;

    Light(int rw, int rh) {
        this.rw = rw;
        this.rh = rh;
        lv = new byte[rw * rh];
        bk = new byte[rw * rh];
    }

    /** Область для экрана (vx, vy, vw, vh в клетках) - пересчитать, если нужно. */
    void ensure(World w, int sky, int vx, int vy, int vw, int vh) {
        boolean inside = vx - x0 >= MAX && vy - y0 >= MAX
                && x0 + rw - (vx + vw) >= MAX && y0 + rh - (vy + vh) >= MAX;
        if (!inside || stampVersion != w.version || stampSky != sky) {
            int nx = inside ? x0 : vx - (rw - vw) / 2;
            int ny = inside ? y0 : vy - (rh - vh) / 2;
            compute(w, sky, nx, ny);
        }
    }

    /** Уровень света в клетке мира (вне области - 0). */
    int at(int x, int y) {
        int i = x - x0;
        int j = y - y0;
        if (i < 0 || j < 0 || i >= rw || j >= rh) {
            return 0;
        }
        return lv[i * rh + j];
    }

    void compute(World w, int sky, int nx, int ny) {
        computes++;
        x0 = nx;
        y0 = ny;
        stampVersion = w.version;
        stampSky = sky;
        byte[] l = lv;
        byte[] b = bk;
        int k = 0;
        int hot = w.h - Play.HOT_ROWS / 2;
        for (int i = 0; i < rw; i++) {
            int x = x0 + i;
            int sh = x >= 0 && x < w.w ? w.skyH[x] : 0;
            for (int j = 0; j < rh; j++) {
                int y = y0 + j;
                int id = w.get(x, y);
                b[k] = (byte) id;
                int v = Blocks.EMIT[id];
                if (y < sh && sky > v) {
                    v = sky;
                }
                // нижняя половина жаркого пласта слабо светится сама (раскалённый камень)
                if (y >= hot && v < 2 && id != Blocks.BEDROCK) {
                    v = 2;
                }
                l[k] = (byte) v;
                k++;
            }
        }
        int h = rh;
        for (int lev = MAX; lev > 0; lev--) {
            k = 0;
            for (int i = 0; i < rw; i++) {
                for (int j = 0; j < h; j++, k++) {
                    if (l[k] != lev) {
                        continue;
                    }
                    int id = b[k];
                    // тёмный камень передаёт свет только камню (затухание в толще), не в пустоты за ним
                    boolean dense = Blocks.OPAQUE[id] != 0 && Blocks.EMIT[id] == 0;
                    if (j > 0) {
                        spread(k - 1, lev, dense);
                    }
                    if (j < h - 1) {
                        spread(k + 1, lev, dense);
                    }
                    if (i > 0) {
                        spread(k - h, lev, dense);
                    }
                    if (i < rw - 1) {
                        spread(k + h, lev, dense);
                    }
                }
            }
        }
    }

    private void spread(int n, int lev, boolean dense) {
        int id = bk[n];
        int v;
        if (Blocks.OPAQUE[id] != 0) {
            v = lev - (dense ? 2 : 1);
        } else {
            if (dense) {
                return;
            }
            v = lev - (id == Blocks.LEAVES ? 2 : 1);
        }
        if (v > lv[n]) {
            lv[n] = (byte) v;
        }
    }
}
