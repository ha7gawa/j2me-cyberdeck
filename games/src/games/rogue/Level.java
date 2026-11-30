package games.rogue;

import java.util.Vector;

/**
 * Один уровень подземелья: клетки 40x30 (байт на клетку), память героя (seen), текущая
 * видимость (vis), карта расстояний до героя (dist), чудища и вещи на полу.
 */
final class Level {
    static final int W = 40, H = 30, N = W * H;
    /**
     * Виды клеток. ROCK - сплошная толща (никогда не видна), WALL - стена комнаты.
     * MUD - топь (герою шаг в неё стоит два хода), LAVA - жар (жжёт героя, чудища обходят).
     */
    static final byte ROCK = 0, WALL = 1, FLOOR = 2, CORR = 3, DOOR = 4, ODOOR = 5, STAIRS = 6, MUD = 7, LAVA = 8;
    /** Оформление уровня (см. Gen.THEME): палаты, топи, грибницы, курганы, пекло, царство Кощея. */
    static final int T_HALLS = 0, T_BOG = 1, T_CAVE = 2, T_BARROW = 3, T_EMBER = 4, T_KOSCHEI = 5;
    /** Координаты клетки по индексу: без деления в поиске в ширину (деление на телефоне ~0,4 мкс). */
    static final byte[] PX = new byte[1200], PY = new byte[1200];

    static {
        for (int i = 0; i < 1200; i++) {
            PX[i] = (byte) (i % 40);
            PY[i] = (byte) (i / 40);
        }
    }
    static final int FAR = 9999;
    /** 8 направлений: сначала прямые, потом косые (порядок важен для детерминизма ИИ). */
    static final int[] DX = {0, 1, 0, -1, 1, 1, -1, -1};
    static final int[] DY = {-1, 0, 1, 0, -1, 1, 1, -1};

    final byte[] t = new byte[N];
    final byte[] seen = new byte[N];
    final byte[] vis = new byte[N];
    final int[] dist = new int[N];
    /** Свет грибов (только грибницы): 1 - клетка освещена, видна издали. Выводится из клеток. */
    final byte[] lit = new byte[N];
    private final int[] q = new int[N];
    final Vector mons = new Vector();
    final Vector items = new Vector();
    int depth, theme, startX, startY, stairX = -1, stairY = -1;

    int at(int x, int y) {
        return x < 0 || y < 0 || x >= W || y >= H ? ROCK : t[y * W + x];
    }

    /** Можно стоять и смотреть насквозь: пол, коридор, открытая дверь, лестница. */
    static boolean walkT(int c) {
        return c == FLOOR || c == CORR || c == ODOOR || c == STAIRS || c == MUD || c == LAVA;
    }

    static boolean isDoor(int c) {
        return c == DOOR || c == ODOOR;
    }

    boolean walk(int x, int y) {
        return walkT(at(x, y));
    }

    /** Проходимо для чудищ (закрытую дверь они открывают, жар обходят). */
    boolean mwalk(int x, int y) {
        int c = at(x, y);
        return (walkT(c) || c == DOOR) && c != LAVA;
    }

    /**
     * Узор клетки 0..255 из координат (без случайности: одинаков после загрузки). По нему
     * выбираются вид стены (трещины, мох, факел) и пола, грибы.
     */
    static int hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return (h ^ (h >>> 16)) & 255;
    }

    /** На стене факел: стена над полом (видна грань) и узор подходит. В грибницах факелов нет. */
    boolean torch(int x, int y) {
        return theme != T_CAVE && at(x, y) == WALL && at(x, y + 1) == FLOOR && hash(x, y) < 40;
    }

    /** Светящийся гриб на полу грибниц. */
    boolean shroom(int x, int y) {
        return theme == T_CAVE && at(x, y) == FLOOR && hash(x, y) < 22 && (x != stairX || y != stairY);
    }

    /** Пересчитать свет грибов: клетки в 2 шагах от гриба. */
    void light() {
        for (int i = 0; i < N; i++) {
            lit[i] = 0;
        }
        if (theme != T_CAVE) {
            return;
        }
        for (int y = 1; y < H - 1; y++) {
            for (int x = 1; x < W - 1; x++) {
                if (!shroom(x, y)) {
                    continue;
                }
                for (int yy = y - 2; yy <= y + 2; yy++) {
                    for (int xx = x - 2; xx <= x + 2; xx++) {
                        if (inside(xx, yy)) {
                            lit[yy * W + xx] = 1;
                        }
                    }
                }
            }
        }
    }

    /** Свет проходит. */
    boolean clear(int x, int y) {
        return walkT(at(x, y));
    }

    boolean inside(int x, int y) {
        return x >= 0 && y >= 0 && x < W && y < H;
    }

    /** Косой шаг в дверь или из двери запрещён - и герою, и чудищам. */
    boolean canStep(int x, int y, int dx, int dy) {
        return dx == 0 || dy == 0 || !(isDoor(at(x, y)) || isDoor(at(x + dx, y + dy)));
    }

    Monster monAt(int x, int y) {
        for (int i = 0; i < mons.size(); i++) {
            Monster m = (Monster) mons.elementAt(i);
            if (m.x == x && m.y == y) {
                return m;
            }
        }
        return null;
    }

    /** Верхняя (последняя положенная) вещь на клетке. */
    Item itemAt(int x, int y) {
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = (Item) items.elementAt(i);
            if (it.x == x && it.y == y) {
                return it;
            }
        }
        return null;
    }

    boolean isVis(int x, int y) {
        return inside(x, y) && vis[y * W + x] != 0;
    }

    /** Сдвиг индекса клетки для 8 направлений DX/DY. */
    private static final int[] OFF = {-W, 1, W, -1, 1 - W, 1 + W, W - 1, -1 - W};
    private static final int[] FARS = new int[N];

    static {
        for (int i = 0; i < N; i++) {
            FARS[i] = FAR;
        }
    }

    /**
     * Карта расстояний: поиск в ширину от (x0,y0) по клеткам, проходимым для чудищ, 8 направлений
     * с запретом косых шагов через двери. dist[i] - число шагов, FAR - недостижимо.
     * Без вызовов методов в цикле (на телефоне вызов ~0,5 мкс, а соседей тут тысячи): клетки
     * читаются из массива напрямую, сдвиги индекса - из OFF, заливка FAR - одной копией.
     */
    void distMap(int x0, int y0) {
        int[] dist = this.dist, q = this.q;
        byte[] t = this.t;
        System.arraycopy(FARS, 0, dist, 0, N);
        int head = 0, tail = 0;
        int p0 = y0 * W + x0;
        dist[p0] = 0;
        q[tail++] = p0;
        while (head < tail) {
            int p = q[head++];
            int d = dist[p] + 1, pc = t[p], px = PX[p];
            boolean pdoor = pc == DOOR || pc == ODOOR;
            for (int k = 0; k < 8; k++) {
                int np = p + OFF[k];
                if (np < 0 || np >= N || dist[np] != FAR) {
                    continue;
                }
                int c = t[np];
                if (c != FLOOR && c != CORR && c != ODOOR && c != STAIRS && c != MUD && c != DOOR) {
                    continue;
                }
                // косо - не в дверь и не из двери; и не через край строки
                if (k >= 4 && (pdoor || c == DOOR || c == ODOOR)) {
                    continue;
                }
                int dx = PX[np] - px;
                if (dx > 1 || dx < -1) {
                    continue;
                }
                dist[np] = d;
                q[tail++] = np;
            }
        }
    }
}
