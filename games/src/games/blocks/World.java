package games.blocks;

/**
 * Мир: сетка блоков byte[] по столбцам (индекс x*h + y, y растёт вниз).
 * 256x64 = 16 КБ. Столбцами - потому что генерация, небо и сжатие идут по столбцам.
 */
final class World {
    static final int W = 256, H = 64;

    final int w, h;
    /** Блоки. */
    final byte[] t;
    /** Мир сразу после генерации: сохраняется только отличие от него. */
    byte[] orig;
    /** Верх земли при генерации (первая твёрдая клетка столбца): выше - фон неба, ниже - фон пещеры. */
    final int[] surf;
    /** Первая непрозрачная клетка сверху в каждом столбце: всё выше освещено небом. */
    final int[] skyH;
    int seed;
    /** Растёт при каждом изменении: по нему свет и картинка знают, что пора пересчитать. */
    int version;

    World(int w, int h) {
        this.w = w;
        this.h = h;
        t = new byte[w * h];
        surf = new int[w];
        skyH = new int[w];
        for (int x = 0; x < w; x++) {
            skyH[x] = h;
        }
    }

    /** Блок; за боками и дном - Основа (нельзя выйти), выше верха - воздух. */
    int get(int x, int y) {
        if (x < 0 || x >= w || y >= h) {
            return Blocks.BEDROCK;
        }
        if (y < 0) {
            return Blocks.AIR;
        }
        return t[x * h + y];
    }

    boolean solid(int x, int y) {
        return Blocks.solid(get(x, y));
    }

    /** Поставить блок (вне мира - ничего) и обновить высоту неба в столбце. */
    void set(int x, int y, int b) {
        if (x < 0 || x >= w || y < 0 || y >= h) {
            return;
        }
        t[x * h + y] = (byte) b;
        version++;
        if (Blocks.opaque(b)) {
            if (y < skyH[x]) {
                skyH[x] = y;
            }
        } else if (y == skyH[x]) {
            skyCol(x);
        }
    }

    /** Пересчитать высоту неба одного столбца. */
    void skyCol(int x) {
        int y = 0;
        int base = x * h;
        while (y < h && !Blocks.opaque(t[base + y])) {
            y++;
        }
        skyH[x] = y;
    }

    void recalcSky() {
        for (int x = 0; x < w; x++) {
            skyCol(x);
        }
    }
}
