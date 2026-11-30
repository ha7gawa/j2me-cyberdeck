package games.voxel;

/**
 * Жители острова - не больше 4, рисуются плоскими картинками (как спрайты), считаются раз в шаг:
 *  - мшарик (днём, до 2): мохнатый зелёный комок, прыгает по дёрну, убегает, если подойти ближе
 *    3 блоков; безвреден. Уходит к ночи и если игрок далеко;
 *  - сумрак (ночью, до 2): тёмный клочок тумана с огоньками глаз. Плывёт к игроку медленнее шага,
 *    сквозь стены не проходит и в свет ламп не заходит; в ярком свете и на рассвете тает.
 *    Коснулся - игрок «озяб» на 15 секунд (ходит и ломает медленнее).
 * Положение - 8 бит дроби, как у игрока. Ничего не создаётся во время игры (массивы заранее).
 */
final class Mobs {
    static final int MAX = 4, CRITTER = 1, SHADE = 2;
    static final int C_SPEED = 14, S_SPEED = 10;
    static final int S_LIFE = 1600;
    /** Подскок мшарика по шагам (8 бит дроби). */
    private static final int[] HOP = {0, 30, 52, 60, 52, 30, 0, 0};

    final int[] kind = new int[MAX], x = new int[MAX], y = new int[MAX], z = new int[MAX];
    final int[] sx = new int[MAX], sz = new int[MAX], t = new int[MAX], age = new int[MAX];
    private final Play p;
    private final World w;
    private final Noise.Rng r;
    private int clock;

    Mobs(Play p) {
        this.p = p;
        this.w = p.w;
        r = new Noise.Rng(w.seed ^ 0x1F83D9AB);
    }

    int count(int k) {
        int n = 0;
        for (int i = 0; i < MAX; i++) {
            if (kind[i] == k) {
                n++;
            }
        }
        return n;
    }

    private int free() {
        for (int i = 0; i < MAX; i++) {
            if (kind[i] == 0) {
                return i;
            }
        }
        return -1;
    }

    void clear() {
        for (int i = 0; i < MAX; i++) {
            kind[i] = 0;
        }
    }

    void tick() {
        clock++;
        int day = p.daylight();
        if (clock % 40 == 0) {
            if (day >= 200 && count(CRITTER) < 2) {
                spawnCritter();
            } else if (day <= 120 && count(SHADE) < 2) {
                spawnShade();
            }
        }
        for (int i = 0; i < MAX; i++) {
            if (kind[i] == CRITTER) {
                critter(i, day);
            } else if (kind[i] == SHADE) {
                shade(i, day);
            }
        }
    }

    /** Мшарик - на дёрне в 6-14 блоках от игрока. */
    void spawnCritter() {
        int i = free();
        int a = r.next(Mth.ANG), d = 6 + r.next(9);
        int cx = (p.x >> 8) + (Mth.sin(a) * d >> 16), cz = (p.z >> 8) + (Mth.cos(a) * d >> 16);
        if (i < 0 || cx < 2 || cz < 2 || cx >= World.W - 2 || cz >= World.D - 2) {
            return;
        }
        int ty = w.top[cx * World.D + cz];
        if (ty <= World.SEA || ty >= World.H || w.get(cx, ty - 1, cz) != Blk.GRASS) {
            return;
        }
        put(i, CRITTER, cx, ty, cz);
    }

    /** Сумрак - в тёмной пустой клетке над землёй в 9-13 блоках от игрока. */
    void spawnShade() {
        int i = free();
        int a = r.next(Mth.ANG), d = 9 + r.next(5);
        int cx = (p.x >> 8) + (Mth.sin(a) * d >> 16), cz = (p.z >> 8) + (Mth.cos(a) * d >> 16);
        if (i < 0 || !World.inside(cx, cz)) {
            return;
        }
        int ty = w.top[cx * World.D + cz] + 1;
        if (ty < World.SEA || ty >= World.H || w.light(cx, ty, cz) > 0 || w.get(cx, ty, cz) != Blk.AIR) {
            return;
        }
        put(i, SHADE, cx, ty, cz);
        y[i] += 64;
    }

    void put(int i, int k, int cx, int cy, int cz) {
        kind[i] = k;
        x[i] = (cx << 8) + 128;
        y[i] = cy << 8;
        z[i] = (cz << 8) + 128;
        sx[i] = 0;
        sz[i] = 0;
        t[i] = 0;
        age[i] = 0;
    }

    private void critter(int i, int day) {
        age[i]++;
        int dx = x[i] - p.x, dz = z[i] - p.z;
        int m = Math.max(Math.abs(dx), Math.abs(dz));
        if (day < 150 || m > 22 << 8) {
            kind[i] = 0;
            return;
        }
        if (--t[i] <= 0) {
            if (m < 3 << 8) {
                // убегает: прочь от игрока
                sx[i] = dx * C_SPEED * 3 / 2 / (m + 1);
                sz[i] = dz * C_SPEED * 3 / 2 / (m + 1);
                t[i] = 12;
            } else if (r.next(3) == 0) {
                sx[i] = 0;
                sz[i] = 0;
                t[i] = 15 + r.next(30);
            } else {
                int a = r.next(Mth.ANG);
                sx[i] = Mth.sin(a) * C_SPEED >> 16;
                sz[i] = Mth.cos(a) * C_SPEED >> 16;
                t[i] = 15 + r.next(30);
            }
        }
        if (sx[i] == 0 && sz[i] == 0) {
            return;
        }
        int nx = x[i] + sx[i], nz = z[i] + sz[i];
        int cx = nx >> 8, cz = nz >> 8, fy = y[i] >> 8;
        if (cx < 1 || cz < 1 || cx >= World.W - 1 || cz >= World.D - 1) {
            t[i] = 0;
            return;
        }
        int ny;
        if (Blk.solid(w.get(cx, fy, cz))) {
            ny = fy + 1;      // ступенька вверх
        } else if (Blk.solid(w.get(cx, fy - 1, cz))) {
            ny = fy;
        } else if (Blk.solid(w.get(cx, fy - 2, cz))) {
            ny = fy - 1;      // ступенька вниз
        } else {
            t[i] = 0;         // обрыв - не прыгает
            return;
        }
        if (Blk.solid(w.get(cx, ny, cz)) || w.get(cx, ny, cz) == Blk.WATER || Blk.solid(w.get(cx, ny + 1, cz))
                || w.get(cx, ny - 1, cz) == Blk.WATER) {
            t[i] = 0;
            return;
        }
        x[i] = nx;
        z[i] = nz;
        y[i] = ny << 8;
    }

    private void shade(int i, int day) {
        age[i]++;
        int cx = x[i] >> 8, cy = y[i] >> 8, cz = z[i] >> 8;
        if (day > 150 || age[i] > S_LIFE || w.light(cx, cy, cz) >= 2) {
            kind[i] = 0;          // тает на свету и на рассвете
            p.puff(x[i], y[i], z[i], 0x302838);
            return;
        }
        int dx = p.x - x[i], dy = p.y + 256 - y[i], dz = p.z - z[i];
        if (Math.abs(dx) < 150 && Math.abs(dz) < 150 && y[i] > p.y - 96 && y[i] < p.y + Play.HT + 64) {
            kind[i] = 0;
            p.touched();
            return;
        }
        int m = Math.max(Math.max(Math.abs(dx), Math.abs(dz)), Math.abs(dy)) + 1;
        int mx = dx * S_SPEED / m, my = dy * S_SPEED / m, mz = dz * S_SPEED / m;
        if (!tryMove(i, mx, my, mz) && !tryMove(i, mx, 0, 0) && !tryMove(i, 0, 0, mz)) {
            tryMove(i, 0, S_SPEED, 0);   // упёрся - вверх
        }
    }

    /** Сдвинуть сумрака, если там не твёрдо и не светло. */
    private boolean tryMove(int i, int mx, int my, int mz) {
        if (mx == 0 && my == 0 && mz == 0) {
            return false;
        }
        int nx = x[i] + mx, ny = y[i] + my, nz = z[i] + mz;
        int cx = nx >> 8, cy = ny >> 8, cz = nz >> 8;
        if (!World.inside(cx, cz) || cy < 1 || cy >= World.H - 1 || Blk.solid(w.get(cx, cy, cz))
                || w.light(cx, cy, cz) > 0) {
            return false;
        }
        x[i] = nx;
        y[i] = ny;
        z[i] = nz;
        return true;
    }

    // ------------------------------------------------------------------ для рисования

    /** Кадр картинки (Tex.SPR): мшарик 0-1, сумрак 2-3. */
    int frame(int i) {
        if (kind[i] == CRITTER) {
            return (sx[i] != 0 || sz[i] != 0) && (age[i] & 4) != 0 ? 1 : 0;
        }
        return 2 + ((age[i] >> 3) & 1);
    }

    /** Низ картинки по высоте (8 бит дроби). */
    int bottom(int i) {
        if (kind[i] == CRITTER) {
            return y[i] + ((sx[i] != 0 || sz[i] != 0) ? HOP[age[i] & 7] : 0);
        }
        return y[i] - 100 + ((age[i] >> 2) & 3) * 8;
    }

    static int width(int k) {
        return k == CRITTER ? 150 : 200;
    }

    static int height(int k) {
        return k == CRITTER ? 136 : 220;
    }
}
