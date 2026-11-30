package carlab;

/**
 * 4 испытательных полигона для АвтоЛаб: границы, бетонные блоки (AABB), зоны покрытий
 * и динамические объекты (машина-манекен и бочки/конусы для проверки импульсных столкновений).
 * Все координаты - в метрах 16.16.
 */
public final class Arena {
    public static final int ONE = Mth.ONE;
    public static final int S_ASPHALT = 0, S_GRAVEL = 1, S_SNOW = 2, S_ICE = 3;
    public static final String[] SNAME = {"Асфальт", "Гравий", "Снег", "Лёд"};
    public static final String[] NAME = {"Дрифт-плац", "Краш-коридор", "Овал-кольцо", "4 покрытия"};
    public static final int COUNT = 4;

    public static final int MAX_OBS = 16;
    public static final int MAX_DYN = 8;

    public int id;
    /** Внешние стены полигона [minX..maxX] x [minZ..maxZ]. */
    public int minX, maxX, minZ, maxZ;
    /** Стартовая позиция и курс машины игрока. */
    public int startX, startZ, startHd;

    /** Статические AABB-препятствия (стены, колонны, блоки). */
    public int nObs;
    public final int[] ox0 = new int[MAX_OBS], oz0 = new int[MAX_OBS];
    public final int[] ox1 = new int[MAX_OBS], oz1 = new int[MAX_OBS];
    public final int[] oCol = new int[MAX_OBS], oH = new int[MAX_OBS];

    /** Динамические объекты (0 - конус/бочка, 1 - машина-манекен). */
    public int nDyn;
    public final int[] dx = new int[MAX_DYN], dz = new int[MAX_DYN];
    public final int[] dvx = new int[MAX_DYN], dvz = new int[MAX_DYN];
    public final int[] dhd = new int[MAX_DYN], dr = new int[MAX_DYN];
    public final int[] drad = new int[MAX_DYN], dInvM = new int[MAX_DYN]; // 1/массы относительно игрока (16.16)
    public final int[] dKind = new int[MAX_DYN], dCol = new int[MAX_DYN];

    public Arena() {
        load(0);
    }

    public void load(int arenaId) {
        id = ((arenaId % COUNT) + COUNT) % COUNT;
        nObs = 0;
        nDyn = 0;
        if (id == 0) {
            // 0: Дрифт-плац 84x84 м — просторный асфальт, ледяной круг в центре, колонны и бочки
            minX = -42 * ONE;
            maxX = 42 * ONE;
            minZ = -42 * ONE;
            maxZ = 42 * ONE;
            startX = -24 * ONE;
            startZ = -26 * ONE;
            startHd = 0;
            addObs(-16, -6, -12, 6, 0xC85838, 22);
            addObs(12, -6, 16, 6, 0xC85838, 22);
            addObs(-6, 22, 6, 26, 0x9098A4, 18);
            addObs(-6, -26, 6, -22, 0x9098A4, 18);
            addObs(-32, 18, -26, 24, 0xB89038, 26);
            addObs(26, -24, 32, -18, 0xB89038, 26);
            // Конусы для «восьмёрки» и манекен (стартовая прямая x=-24 свободна!)
            addDyn(0, 12, 0, 0xFF7020);
            addDyn(0, -12, 0, 0xFF7020);
            addDyn(-18, 12, 0, 0xFF7020);
            addDyn(24, 6, 0, 0xFF7020);
            addDyn(24, -4, 1, 0x3888E0);
        } else if (id == 1) {
            // 1: Краш-коридор — узкий полигон для проверки касательных, угловых и лобовых ударов
            minX = -16 * ONE;
            maxX = 16 * ONE;
            minZ = -70 * ONE;
            maxZ = 70 * ONE;
            startX = 0;
            startZ = -56 * ONE;
            startHd = 0;
            // Шикана из бетонных блоков
            addObs(-16, -28, -2, -23, 0xD05038, 20);
            addObs(2, -8, 16, -3, 0xD05038, 20);
            addObs(-16, 14, -1, 19, 0xD05038, 20);
            addObs(-4, 38, 4, 44, 0xC8A030, 26);
            // Машины-манекены и бочки
            addDyn(4, -38, 1, 0x30A868);
            addDyn(-5, 3, 1, 0xD04880);
            addDyn(6, 28, 0, 0xFF7020);
            addDyn(8, 28, 0, 0xFF7020);
            addDyn(-6, 54, 0, 0xFF7020);
            addDyn(6, 54, 0, 0xFF7020);
        } else if (id == 2) {
            // 2: Овал-кольцо — скоростная петля с центральным островом и отбойниками
            minX = -44 * ONE;
            maxX = 44 * ONE;
            minZ = -56 * ONE;
            maxZ = 56 * ONE;
            startX = -28 * ONE;
            startZ = -20 * ONE;
            startHd = 0;
            // Центральный остров (три блока)
            addObs(-14, -30, 14, 30, 0x526A46, 24);
            // Угловые отбойники (срезают углы)
            addObs(-44, 46, -34, 56, 0xB85038, 18);
            addObs(34, 46, 44, 56, 0xB85038, 18);
            addObs(-44, -56, -34, -46, 0xB85038, 18);
            addObs(34, -56, 44, -46, 0xB85038, 18);
            // Машина-соперник и конусы апекса
            addDyn(-24, 16, 1, 0xE0A020);
            addDyn(28, 0, 1, 0x3890E0);
            addDyn(-18, 34, 0, 0xFF7020);
            addDyn(18, -34, 0, 0xFF7020);
        } else {
            // 3: 4 покрытия рядом (асфальт / гравий / снег / лёд) — замер 0-100 и торможения
            minX = -32 * ONE;
            maxX = 32 * ONE;
            minZ = -72 * ONE;
            maxZ = 72 * ONE;
            startX = -24 * ONE;
            startZ = -60 * ONE;
            startHd = 0;
            // Разделительные тумбы в конце полос (на отметке +55м)
            addObs(-17, 50, -15, 56, 0xD0B030, 18);
            addObs(-1, 50, 1, 56, 0xD0B030, 18);
            addObs(15, 50, 17, 56, 0xD0B030, 18);
            addDyn(-24, 40, 0, 0xFF7020);
            addDyn(-8, 40, 0, 0xFF7020);
            addDyn(8, 40, 0, 0xFF7020);
            addDyn(24, 40, 0, 0xFF7020);
        }
    }

    private void addObs(int x0m, int z0m, int x1m, int z1m, int col, int h) {
        if (nObs >= MAX_OBS) {
            return;
        }
        int i = nObs++;
        ox0[i] = x0m * ONE;
        oz0[i] = z0m * ONE;
        ox1[i] = x1m * ONE;
        oz1[i] = z1m * ONE;
        oCol[i] = col;
        oH[i] = h;
    }

    private void addDyn(int xm, int zm, int kind, int col) {
        if (nDyn >= MAX_DYN) {
            return;
        }
        int i = nDyn++;
        dx[i] = xm * ONE;
        dz[i] = zm * ONE;
        dvx[i] = 0;
        dvz[i] = 0;
        dhd[i] = 0;
        dr[i] = 0;
        dKind[i] = kind;
        dCol[i] = col;
        if (kind == 0) {
            // Бочка/конус: радиус 0.7 м, лёгкая (invM = 3.0)
            drad[i] = (ONE * 7) / 10;
            dInvM[i] = 3 * ONE;
        } else {
            // Машина-манекен: радиус 1.65 м, такая же масса (invM = 1.0)
            drad[i] = (ONE * 165) / 100;
            dInvM[i] = ONE;
        }
    }

    /** Тип покрытия в точке (x, z). */
    public int surfAt(int x, int z) {
        if (id == 0) {
            // Центральный ледяной круг R=13 м, южная полоса гравия
            int mx = x >> 8, mz = z >> 8;
            if (mx * mx + mz * mz < 13 * 256 * 13 * 256) {
                return S_ICE;
            }
            if (z > 28 * ONE) {
                return S_GRAVEL;
            }
            return S_ASPHALT;
        }
        if (id == 1) {
            if (z > 24 * ONE && z < 48 * ONE) {
                return S_GRAVEL;
            }
            return S_ASPHALT;
        }
        if (id == 2) {
            // Правая прямая — гравий, левая — асфальт
            return x > 14 * ONE ? S_GRAVEL : S_ASPHALT;
        }
        // 4 параллельные полосы по X
        if (x < -16 * ONE) {
            return S_ASPHALT;
        }
        if (x < 0) {
            return S_GRAVEL;
        }
        if (x < 16 * ONE) {
            return S_SNOW;
        }
        return S_ICE;
    }
}
