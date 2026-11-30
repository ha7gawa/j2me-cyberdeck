package games.blocks;

/**
 * Частицы: обломки при разрушении блока, пыль при копании, искры жара, дым растаявших тварей.
 * Только для вида: на правила не влияют, свой генератор. Кольцо из N частиц без выделения памяти;
 * координаты мира в долях (16 = 1 px), как у тел.
 */
final class Fx {
    static final int N = 40;
    /** Виды: обломок (падает), искра (всплывает), дым (всплывает и тает). */
    static final int DEBRIS = 0, SPARK = 1, SMOKE = 2;

    final int[] x = new int[N], y = new int[N], vx = new int[N], vy = new int[N];
    /** Сколько шагов осталось жить (0 - нет частицы). */
    final int[] life = new int[N];
    /** Вид частицы и id блока (цвет берёт рисование). */
    final int[] kind = new int[N], blk = new int[N];
    private int next;
    private int s = 0x2545F491;
    /** Живых частиц (для рисования - не обходить пустое кольцо). */
    int alive;

    private int rnd(int n) {
        s = s * 1103515245 + 12345;
        return ((s >>> 8) & 0xFFFF) % n;
    }

    /** Одна частица в точке (px, py) в долях. */
    void add(int px, int py, int k, int b, int pvx, int pvy, int t) {
        int i = next;
        if (++next == N) {
            next = 0;
        }
        if (life[i] == 0) {
            alive++;
        }
        x[i] = px;
        y[i] = py;
        vx[i] = pvx;
        vy[i] = pvy;
        kind[i] = k;
        blk[i] = b;
        life[i] = t;
    }

    /** Блок (tx, ty) разлетелся: n обломков из его клетки. */
    void burst(int tx, int ty, int b, int n) {
        for (int k = 0; k < n; k++) {
            add(tx * Body.TS + 16 + rnd(96), ty * Body.TS + 16 + rnd(96), DEBRIS, b,
                    rnd(65) - 32, -24 - rnd(48), 10 + rnd(8));
        }
    }

    /** Пылинка от копания с грани блока. */
    void dust(int tx, int ty, int b) {
        add(tx * Body.TS + rnd(128), ty * Body.TS + rnd(128), DEBRIS, b, rnd(17) - 8, -8 - rnd(16), 5 + rnd(4));
    }

    /** Искра жара или дым у точки (px, py). */
    void puff(int px, int py, int k, int b) {
        add(px + rnd(96) - 48, py + rnd(64), k, b, rnd(9) - 4, -4 - rnd(8), 12 + rnd(10));
    }

    void step() {
        if (alive == 0) {
            return;
        }
        for (int i = 0; i < N; i++) {
            if (life[i] == 0) {
                continue;
            }
            if (--life[i] == 0) {
                alive--;
                continue;
            }
            if (kind[i] == DEBRIS) {
                vy[i] += 8;
            }
            x[i] += vx[i];
            y[i] += vy[i];
        }
    }
}
