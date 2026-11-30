package games.orbit;

/**
 * 3D-модели в целочисленных координатах (-256..+256) для рендера в стиле Elite:
 * станция Кориолис, орбитальный форпост, истребитель пиратов, астероид, контейнер груза.
 * Все грани заданы треугольниками (CCW снаружи) для backface culling и плоского освещения.
 */
final class Mesh {
    final short[] vx;
    final short[] vy;
    final short[] vz;
    final byte[] fa;
    final byte[] fb;
    final byte[] fc;
    final int[] fcol;
    final boolean wireframe;
    final int wireCol;

    static final Mesh CORIOLIS = makeCoriolis();
    static final Mesh OUTPOST = makeOutpost();
    static final Mesh PIRATE = makePirate();
    static final Mesh ASTEROID = makeAsteroid();
    static final Mesh CRATE = makeCrate();

    private Mesh(short[] vx, short[] vy, short[] vz, byte[] fa, byte[] fb, byte[] fc,
            int[] fcol, boolean wireframe, int wireCol) {
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.fa = fa;
        this.fb = fb;
        this.fc = fc;
        this.fcol = fcol;
        this.wireframe = wireframe;
        this.wireCol = wireCol;
    }

    /**
     * Классическая станция Кориолис (кубооктаэдр: 12 вершин, 20 треугольников + шлюз спереди).
     * Вершины кубооктаэдра - перестановки (+-200, +-200, 0).
     */
    private static Mesh makeCoriolis() {
        final short s = 200;
        final short m = -200;
        short[] vx = {
            s,  s,  m,  m,   // 0..3: z=0 (+x+y, +x-y, -x-y, -x+y)
            s,  m,  m,  s,   // 4..7: y=0 (+x+z, -x+z, -x-z, +x-z)
            0,  0,  0,  0,   // 8..11: x=0 (+y+z, -y+z, -y-z, +y-z)
            60, -60, -60, 60 // 12..15: передний стыковочный шлюз на грани +z (немного вынесен)
        };
        short[] vy = {
            s,  m,  m,  s,
            0,  0,  0,  0,
            s,  m,  m,  s,
            24, 24, -24, -24
        };
        short[] vz = {
            0,  0,  0,  0,
            s,  s,  m,  m,
            s,  s,  m,  m,
            210, 210, 210, 210
        };
        // 6 квадратных граней (по 2 треугольника = 12) + 8 угловых треугольников + 2 шлюза = 22 грани.
        // Порядок вершин выбран так, чтобы нормаль (b-a)x(c-a) смотрела наружу.
        int[][] tris = {
            // +Z квадрат (4, 8, 5, 9)
            {4, 8, 5}, {4, 5, 9},
            // -Z квадрат (6, 11, 7, 10)
            {6, 11, 7}, {6, 7, 10},
            // +X квадрат (0, 7, 1, 4)
            {0, 7, 1}, {0, 1, 4},
            // -X квадрат (2, 6, 3, 5)
            {2, 6, 3}, {2, 3, 5},
            // +Y квадрат (0, 8, 3, 11)
            {0, 8, 3}, {0, 3, 11},
            // -Y квадрат (1, 10, 2, 9)
            {1, 10, 2}, {1, 2, 9},
            // 8 угловых треугольников
            {0, 4, 8},
            {1, 9, 4},
            {2, 5, 9},
            {3, 8, 5},
            {0, 11, 7},
            {1, 7, 10},
            {2, 10, 6},
            {3, 6, 11},
            // Светящийся стыковочный шлюз на +Z
            {12, 13, 14}, {12, 14, 15}
        };
        int cMain = 0x90A8C0;
        int cTrim = 0x607890;
        int cDock = 0x20F8FF;
        int[] cols = new int[tris.length];
        for (int i = 0; i < 12; i++) {
            cols[i] = cMain;
        }
        for (int i = 12; i < 20; i++) {
            cols[i] = cTrim;
        }
        cols[20] = cDock;
        cols[21] = cDock;
        return build(vx, vy, vz, tris, cols, true, 0xD0F0FF);
    }

    /**
     * Орбитальный форпост: шестигранный модуль + две широкие солнечные панели.
     */
    private static Mesh makeOutpost() {
        short[] vx = {
            // Переднее кольцо z=+90 (0..5)
            110, 55, -55, -110, -55, 55,
            // Заднее кольцо z=-90 (6..11)
            110, 55, -55, -110, -55, 55,
            // Левая и правая солнечные панели (12..19)
            120, 260, 260, 120,
            -120, -260, -260, -120
        };
        short[] vy = {
            0, 95, 95, 0, -95, -95,
            0, 95, 95, 0, -95, -95,
            35, 35, -35, -35,
            35, 35, -35, -35
        };
        short[] vz = {
            90, 90, 90, 90, 90, 90,
            -90, -90, -90, -90, -90, -90,
            0, 0, 0, 0,
            0, 0, 0, 0
        };
        int[][] tris = {
            // Передняя крышка (+Z)
            {0, 1, 2}, {0, 2, 3}, {0, 3, 4}, {0, 4, 5},
            // Задняя крышка (-Z)
            {6, 8, 7}, {6, 9, 8}, {6, 10, 9}, {6, 11, 10},
            // Бока призмы (6 граней -> 12 треугольников)
            {0, 6, 7}, {0, 7, 1},
            {1, 7, 8}, {1, 8, 2},
            {2, 8, 9}, {2, 9, 3},
            {3, 9, 10}, {3, 10, 4},
            {4, 10, 11}, {4, 11, 5},
            {5, 11, 6}, {5, 6, 0},
            // Солнечные панели (двусторонние)
            {12, 13, 14}, {12, 14, 15},
            {12, 14, 13}, {12, 15, 14},
            {16, 18, 17}, {16, 19, 18},
            {16, 17, 18}, {16, 18, 19}
        };
        int[] cols = new int[tris.length];
        for (int i = 0; i < 8; i++) {
            cols[i] = 0xE0A050;
        }
        for (int i = 8; i < 20; i++) {
            cols[i] = 0xA88060;
        }
        for (int i = 20; i < tris.length; i++) {
            cols[i] = 0x3080E0;
        }
        return build(vx, vy, vz, tris, cols, true, 0xFFE0A0);
    }

    /**
     * Пиратский истребитель-клин в стиле Elite Cobra / Viper (нос по +Z!).
     */
    private static Mesh makePirate() {
        short[] vx = {
              0,   // 0: острый нос
             75,   // 1: правое плечо
            -75,   // 2: левое плечо
            210,   // 3: кончик правого крыла
           -210,   // 4: кончик левого крыла
              0,   // 5: верхний гребень кабины
             90,   // 6: правый кормовой угол
            -90,   // 7: левый кормовой угол
              0    // 8: киль/низ кормы
        };
        short[] vy = {
              0,
             18,
             18,
            -12,
            -12,
             68,
             26,
             26,
            -42
        };
        short[] vz = {
            240,
             40,
             40,
           -130,
           -130,
            -50,
           -165,
           -165,
           -150
        };
        int[][] tris = {
            // Верхняя броня
            {0, 5, 1}, {0, 2, 5},
            {1, 5, 6}, {2, 7, 5},
            {5, 7, 6},
            // Крылья верх
            {0, 1, 3}, {1, 6, 3},
            {0, 4, 2}, {2, 4, 7},
            // Брюхо
            {0, 3, 8}, {0, 8, 4},
            {3, 6, 8}, {4, 8, 7},
            // Корма и сопло
            {6, 7, 8}
        };
        int[] cols = {
            0xE04030, 0xE04030,
            0xC03028, 0xC03028,
            0x70E0FF, // фонарь кабины
            0xB03830, 0x902828,
            0xB03830, 0x902828,
            0x802020, 0x802020,
            0x702020, 0x702020,
            0xFF9020  // сопло двигателя
        };
        return build(vx, vy, vz, tris, cols, true, 0xFF8866);
    }

    /** Неровный астероид (выпуклый 8-гранный октаэдр со смещёнными вершинами). */
    private static Mesh makeAsteroid() {
        short[] vx = { 15, -10,  195,  -20, -185,   25};
        short[] vy = {185, -175,  25,   35,  -20,  -15};
        short[] vz = { 10,  -15,  15,  190,  -10, -180};
        int[][] tris = {
            {0, 2, 3}, {0, 3, 4}, {0, 4, 5}, {0, 5, 2},
            {1, 3, 2}, {1, 4, 3}, {1, 5, 4}, {1, 2, 5}
        };
        int[] cols = {
            0x9A9086, 0x888078, 0xA09488, 0x847A72,
            0x7E746C, 0x92887E, 0x7A7068, 0x8C8278
        };
        return build(vx, vy, vz, tris, cols, false, 0);
    }

    /** Грузовой контейнер (трофей после пирата). */
    private static Mesh makeCrate() {
        final short s = 95;
        final short m = -95;
        short[] vx = { s,  m,  m,  s,  s,  m,  m,  s};
        short[] vy = { s,  s,  m,  m,  s,  s,  m,  m};
        short[] vz = { s,  s,  s,  s,  m,  m,  m,  m};
        int[][] tris = {
            {0, 1, 2}, {0, 2, 3},
            {4, 6, 5}, {4, 7, 6},
            {0, 3, 7}, {0, 7, 4},
            {1, 5, 6}, {1, 6, 2},
            {0, 4, 5}, {0, 5, 1},
            {3, 2, 6}, {3, 6, 7}
        };
        int[] cols = new int[12];
        for (int i = 0; i < 12; i++) {
            cols[i] = (i < 4) ? 0xFFE030 : 0xD0A020;
        }
        return build(vx, vy, vz, tris, cols, true, 0xFFF8A0);
    }

    private static Mesh build(short[] vx, short[] vy, short[] vz, int[][] tris, int[] cols,
            boolean wire, int wireCol) {
        int n = tris.length;
        byte[] fa = new byte[n];
        byte[] fb = new byte[n];
        byte[] fc = new byte[n];
        for (int i = 0; i < n; i++) {
            int a = tris[i][0];
            int b = tris[i][1];
            int c = tris[i][2];
            // Проверяем ориентацию по центроиду (для выпуклых тел нормаль должна смотреть от (0,0,0))
            long ax = vx[a], ay = vy[a], az = vz[a];
            long bx = vx[b] - ax, by = vy[b] - ay, bz = vz[b] - az;
            long cx = vx[c] - ax, cy = vy[c] - ay, cz = vz[c] - az;
            long nx = by * cz - bz * cy;
            long ny = bz * cx - bx * cz;
            long nz = bx * cy - by * cx;
            long mx = vx[a] + vx[b] + vx[c];
            long my = vy[a] + vy[b] + vy[c];
            long mz = vz[a] + vz[b] + vz[c];
            if (nx * mx + ny * my + nz * mz < 0) {
                int tmp = b;
                b = c;
                c = tmp;
            }
            fa[i] = (byte) a;
            fb[i] = (byte) b;
            fc[i] = (byte) c;
        }
        return new Mesh(vx, vy, vz, fa, fb, fc, cols, wire, wireCol);
    }
}
