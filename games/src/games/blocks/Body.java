package games.blocks;

/**
 * Тело с физикой (игрок или существо). Координаты в «долях»: 16 долей = 1 пиксель,
 * 128 долей = 1 клетка (8 px). x, y - левый верхний угол прямоугольника bw x bh.
 * Движение по осям отдельно; за тик скорость меньше клетки, поэтому сквозь блоки не проскочить.
 */
final class Body {
    static final int TS = 128;

    int x, y, vx, vy;
    final int bw, bh;
    boolean onGround, onLadder;
    /** Последний шаг по x упёрся в стену. */
    boolean blocked;
    boolean alive = true;

    Body(int bw, int bh) {
        this.bw = bw;
        this.bh = bh;
    }

    /** Пересекает ли прямоугольник в (nx, ny) твёрдый блок. */
    boolean hits(World w, int nx, int ny) {
        int x0 = nx >> 7;
        int x1 = (nx + bw - 1) >> 7;
        int y0 = ny >> 7;
        int y1 = (ny + bh - 1) >> 7;
        for (int tx = x0; tx <= x1; tx++) {
            for (int ty = y0; ty <= y1; ty++) {
                if (w.solid(tx, ty)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Касается ли тело блока вида b. */
    boolean touches(World w, int b) {
        int x0 = x >> 7;
        int x1 = (x + bw - 1) >> 7;
        int y0 = y >> 7;
        int y1 = (y + bh - 1) >> 7;
        for (int tx = x0; tx <= x1; tx++) {
            for (int ty = y0; ty <= y1; ty++) {
                if (w.get(tx, ty) == b) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Пересекает ли тело клетку (tx, ty). */
    boolean inTile(int tx, int ty) {
        return (x >> 7) <= tx && ((x + bw - 1) >> 7) >= tx && (y >> 7) <= ty && ((y + bh - 1) >> 7) >= ty;
    }

    /** Пересекаются ли два тела. */
    boolean overlaps(Body o) {
        return x < o.x + o.bw && o.x < x + bw && y < o.y + o.bh && o.y < y + bh;
    }

    /**
     * Сдвиг по x. Упёрлись в ступеньку высотой в одну клетку, стоя на земле, и над ней
     * есть место - тело само поднимается на неё (без прыжка).
     */
    void moveX(World w, int dx) {
        blocked = false;
        if (dx == 0) {
            return;
        }
        int nx = x + dx;
        if (!hits(w, nx, y)) {
            x = nx;
            return;
        }
        if (onGround) {
            int ny = ((y + bh - 1) >> 7) * TS - bh;
            if (y - ny <= TS && !hits(w, nx, ny) && !hits(w, x, ny)) {
                x = nx;
                y = ny;
                return;
            }
        }
        if (dx > 0) {
            x = ((nx + bw - 1) >> 7) * TS - bw;
        } else {
            x = ((nx >> 7) + 1) * TS;
        }
        vx = 0;
        blocked = true;
    }

    /** Сдвиг по y; при ударе о пол или потолок прижимается к краю клетки. */
    void moveY(World w, int dy) {
        if (dy != 0) {
            int ny = y + dy;
            if (!hits(w, x, ny)) {
                y = ny;
            } else {
                if (dy > 0) {
                    y = ((ny + bh - 1) >> 7) * TS - bh;
                } else {
                    y = ((ny >> 7) + 1) * TS;
                }
                vy = 0;
            }
        }
        onGround = hits(w, x, y + 1);
    }

    /** Колонна центра тела. */
    int col() {
        return (x + bw / 2) >> 7;
    }

    /** Строка, в которой стоят ноги (нижний пиксель тела). */
    int feet() {
        return (y + bh - 1) >> 7;
    }
}
