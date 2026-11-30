package games.rogue;

/**
 * Генератор уровня. Детерминирован: одно зерно - один и тот же уровень (клетки, чудища, вещи).
 * 1) Комнаты ставятся случайно, между их стенами - хотя бы одна клетка толщи.
 * 2) Комнаты соединяются деревом кратчайших связей (алгоритм Прима по расстоянию центров)
 *    плюс 1-2 лишних связи для петель. Коридор ищется поиском в ширину по толще от двери
 *    к двери и не может пройти сквозь чужую стену - стены остаются целыми.
 * 3) Проверка связности заливкой; если что-то недостижимо - уровень строится заново.
 */
final class Gen {
    static final int MAXR = 12;
    static final int LAST = 10;
    /** Глубина с Кощеевой иглой. */
    static final int NEEDLE_DEPTH = 9;
    /** Названия оформлений уровня (индекс - Level.T_*). */
    static final String[] THEME = {"Палаты", "Топи", "Грибницы", "Курганы", "Пекло", "Кощеево царство"};
    /** Любимцы оформлений: эти чудища попадаются в 3 раза чаще. */
    private static final int[][] FAV = {
        {4, 5}, {2, 3, 8, 15}, {0, 16, 18, 4}, {14, 7, 17, 18}, {9, 6, 17, 10}, {},
    };

    private Gen() {
    }

    /** Зерно уровня из зерна игры и глубины. */
    static int levelSeed(int seed, int depth) {
        return seed * 1000003 + depth * 7919 + 0x51ED;
    }

    /** Оформление глубины: 1-2 - палаты, 10 - царство Кощея, между ними - по зерну (пекло с 6-й). */
    static int theme(int seed, int depth) {
        if (depth <= 2) {
            return Level.T_HALLS;
        }
        if (depth >= LAST) {
            return Level.T_KOSCHEI;
        }
        return new Rng(seed ^ 0x7E3A).nextInt(depth >= 6 ? 5 : 4);
    }

    static void make(Level L, int seed, int depth) {
        Rng r = new Rng(seed);
        L.theme = theme(seed, depth);
        int[] x1 = new int[MAXR], y1 = new int[MAXR], x2 = new int[MAXR], y2 = new int[MAXR];
        int[] prev = new int[Level.N];
        int[] q = new int[Level.N];
        L.depth = depth;
        for (;;) {
            L.mons.removeAllElements();
            L.items.removeAllElements();
            int n = rooms(L, r, x1, y1, x2, y2);
            if (n < 4) {
                continue;
            }
            if (connectAll(L, r, n, x1, y1, x2, y2, prev, q) && finish(L, r, n, x1, y1, x2, y2, depth)) {
                decorate(L, r, n, x1, y1, x2, y2);
                L.light();
                return;
            }
        }
    }

    private static int rooms(Level L, Rng r, int[] x1, int[] y1, int[] x2, int[] y2) {
        byte[] t = L.t;
        for (int i = 0; i < Level.N; i++) {
            t[i] = Level.ROCK;
            L.seen[i] = 0;
            L.vis[i] = 0;
        }
        int want = r.range(6, 10), n = 0;
        for (int a = 0; a < 300 && n < want; a++) {
            int w = r.range(3, 8), h = r.range(3, 5);
            // внутренность ax..bx, стена на 1 шире; стена не ближе 2 к краю карты
            int ax = r.range(3, Level.W - 3 - w), ay = r.range(3, Level.H - 3 - h);
            int bx = ax + w - 1, by = ay + h - 1;
            boolean ok = true;
            for (int i = 0; i < n && ok; i++) {
                if (ax - 2 <= x2[i] + 1 && bx + 2 >= x1[i] - 1 && ay - 2 <= y2[i] + 1 && by + 2 >= y1[i] - 1) {
                    ok = false;
                }
            }
            if (!ok) {
                continue;
            }
            x1[n] = ax;
            y1[n] = ay;
            x2[n] = bx;
            y2[n] = by;
            n++;
        }
        for (int i = 0; i < n; i++) {
            for (int y = y1[i] - 1; y <= y2[i] + 1; y++) {
                for (int x = x1[i] - 1; x <= x2[i] + 1; x++) {
                    boolean in = x >= x1[i] && x <= x2[i] && y >= y1[i] && y <= y2[i];
                    t[y * Level.W + x] = in ? Level.FLOOR : Level.WALL;
                }
            }
        }
        return n;
    }

    private static boolean connectAll(Level L, Rng r, int n, int[] x1, int[] y1, int[] x2, int[] y2,
            int[] prev, int[] q) {
        boolean[] in = new boolean[n];
        in[0] = true;
        for (int k = 1; k < n; k++) {
            int bi = -1, bj = -1, bd = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                if (!in[i]) {
                    continue;
                }
                for (int j = 0; j < n; j++) {
                    if (in[j]) {
                        continue;
                    }
                    int d = Math.abs(x1[i] + x2[i] - x1[j] - x2[j]) + Math.abs(y1[i] + y2[i] - y1[j] - y2[j]);
                    if (d < bd) {
                        bd = d;
                        bi = i;
                        bj = j;
                    }
                }
            }
            if (!connect(L, r, bi, bj, x1, y1, x2, y2, prev, q)) {
                return false;
            }
            in[bj] = true;
        }
        int extra = r.range(1, 2);
        for (int e = 0; e < extra; e++) {
            int i = r.nextInt(n), j = r.nextInt(n);
            if (i != j) {
                connect(L, r, i, j, x1, y1, x2, y2, prev, q);
            }
        }
        return true;
    }

    /** Сторона комнаты a, обращённая к комнате b: 0 - север, 1 - восток, 2 - юг, 3 - запад. */
    private static int side(int a, int b, int[] x1, int[] y1, int[] x2, int[] y2) {
        int dx = x1[b] + x2[b] - x1[a] - x2[a], dy = y1[b] + y2[b] - y1[a] - y2[a];
        if (Math.abs(dx) > Math.abs(dy)) {
            return dx > 0 ? 1 : 3;
        }
        return dy > 0 ? 2 : 0;
    }

    /** Выбрать место двери; d[0..3] = дверь x,y и клетка снаружи x,y. */
    private static void door(Level L, Rng r, int a, int s, int[] x1, int[] y1, int[] x2, int[] y2, int[] d) {
        int x, y;
        if (s == 0 || s == 2) {
            x = r.range(x1[a], x2[a]);
            y = s == 0 ? y1[a] - 1 : y2[a] + 1;
            // рядом уже есть дверь - используем её, двух дверей бок о бок не бывает
            if (Level.isDoor(L.at(x - 1, y))) {
                x--;
            } else if (Level.isDoor(L.at(x + 1, y))) {
                x++;
            }
        } else {
            y = r.range(y1[a], y2[a]);
            x = s == 3 ? x1[a] - 1 : x2[a] + 1;
            if (Level.isDoor(L.at(x, y - 1))) {
                y--;
            } else if (Level.isDoor(L.at(x, y + 1))) {
                y++;
            }
        }
        d[0] = x;
        d[1] = y;
        d[2] = s == 1 ? x + 1 : s == 3 ? x - 1 : x;
        d[3] = s == 0 ? y - 1 : s == 2 ? y + 1 : y;
    }

    private static boolean dig(int c) {
        return c == Level.ROCK || c == Level.CORR;
    }

    private static boolean connect(Level L, Rng r, int a, int b, int[] x1, int[] y1, int[] x2, int[] y2,
            int[] prev, int[] q) {
        int[] da = new int[4], db = new int[4];
        for (int tries = 0; tries < 8; tries++) {
            int sa = tries < 4 ? side(a, b, x1, y1, x2, y2) : r.nextInt(4);
            int sb = tries < 4 ? side(b, a, x1, y1, x2, y2) : r.nextInt(4);
            door(L, r, a, sa, x1, y1, x2, y2, da);
            door(L, r, b, sb, x1, y1, x2, y2, db);
            int s = da[3] * Level.W + da[2], e = db[3] * Level.W + db[2];
            if (!dig(L.t[s]) || !dig(L.t[e])) {
                continue;
            }
            // поиск в ширину по толще и уже прорытым коридорам, 4 направления
            for (int i = 0; i < Level.N; i++) {
                prev[i] = -2;
            }
            int head = 0, tail = 0;
            prev[s] = -1;
            q[tail++] = s;
            boolean found = s == e;
            while (head < tail && !found) {
                int p = q[head++];
                int px = Level.PX[p], py = Level.PY[p];
                for (int k = 0; k < 4; k++) {
                    int nx = px + Level.DX[k], ny = py + Level.DY[k];
                    if (nx < 1 || ny < 1 || nx > Level.W - 2 || ny > Level.H - 2) {
                        continue;
                    }
                    int np = ny * Level.W + nx;
                    if (prev[np] != -2 || !dig(L.t[np])) {
                        continue;
                    }
                    prev[np] = p;
                    q[tail++] = np;
                    if (np == e) {
                        found = true;
                        break;
                    }
                }
            }
            if (!found) {
                continue;
            }
            for (int p = e; p >= 0; p = prev[p]) {
                L.t[p] = Level.CORR;
            }
            setDoor(L, r, da[0], da[1]);
            setDoor(L, r, db[0], db[1]);
            return true;
        }
        return false;
    }

    private static void setDoor(Level L, Rng r, int x, int y) {
        int i = y * Level.W + x;
        if (!Level.isDoor(L.t[i])) {
            L.t[i] = r.chance(35) ? Level.DOOR : Level.ODOOR;
        }
    }

    private static boolean finish(Level L, Rng r, int n, int[] x1, int[] y1, int[] x2, int[] y2, int depth) {
        L.startX = r.range(x1[0], x2[0]);
        L.startY = r.range(y1[0], y2[0]);
        L.distMap(L.startX, L.startY);
        for (int i = 0; i < Level.N; i++) {
            int c = L.t[i];
            if ((Level.walkT(c) || c == Level.DOOR) && L.dist[i] == Level.FAR) {
                return false;
            }
        }
        // самая дальняя комната - для лестницы (или логова Кощея)
        int far = 1, fd = -1;
        for (int i = 1; i < n; i++) {
            int cx = (x1[i] + x2[i]) / 2, cy = (y1[i] + y2[i]) / 2;
            int d = L.dist[cy * Level.W + cx];
            if (d > fd) {
                fd = d;
                far = i;
            }
        }
        L.stairX = -1;
        L.stairY = -1;
        if (depth < LAST) {
            L.stairX = r.range(x1[far], x2[far]);
            L.stairY = r.range(y1[far], y2[far]);
            L.t[L.stairY * Level.W + L.stairX] = Level.STAIRS;
        } else {
            int cx = (x1[far] + x2[far]) / 2, cy = (y1[far] + y2[far]) / 2;
            Item f = new Item(Item.FLOWER, 0);
            f.x = cx;
            f.y = cy;
            L.items.addElement(f);
            Monster k = new Monster(Monster.KOSCHEI, cx, cy);
            L.mons.addElement(k);
        }
        // чудища - не в первой комнате
        int nm = 2 + depth / 2 + r.nextInt(3);
        for (int i = 0; i < nm; i++) {
            int ri = 1 + r.nextInt(n - 1);
            int x = r.range(x1[ri], x2[ri]), y = r.range(y1[ri], y2[ri]);
            if (L.monAt(x, y) != null) {
                continue;
            }
            Monster m = new Monster(randomType(r, depth, L.theme), x, y);
            m.asleep = r.chance(L.theme == Level.T_BARROW ? 80 : 50);
            L.mons.addElement(m);
        }
        // вещи и золото - где угодно, но не на лестнице и не друг на друге
        int ni = 3 + r.nextInt(3) + (L.theme == Level.T_CAVE ? 2 : 0), ng = 2 + r.nextInt(2);
        for (int i = 0; i < ni + ng; i++) {
            int ri = r.nextInt(n);
            int x = r.range(x1[ri], x2[ri]), y = r.range(y1[ri], y2[ri]);
            if (L.itemAt(x, y) != null || L.at(x, y) != Level.FLOOR) {
                continue;
            }
            Item it;
            if (i < ni) {
                it = randomItem(r, depth);
            } else {
                it = new Item(Item.GOLD, 0);
                it.num = r.range(5, 15 + depth * 8) * (L.theme == Level.T_BARROW ? 2 : 1);
            }
            it.x = x;
            it.y = y;
            L.items.addElement(it);
        }
        // Кощеева игла: в комнате не стартовой и не дальней, под охраной спящего лиха
        if (depth == NEEDLE_DEPTH) {
            for (int a = 0; a < 50; a++) {
                int ri = 1 + r.nextInt(n - 1);
                if (ri == far && n > 2) {
                    continue;
                }
                int x = r.range(x1[ri], x2[ri]), y = r.range(y1[ri], y2[ri]);
                if (L.itemAt(x, y) != null || L.at(x, y) != Level.FLOOR || L.monAt(x, y) != null) {
                    continue;
                }
                Item it = new Item(Item.NEEDLE, 0);
                it.x = x;
                it.y = y;
                L.items.addElement(it);
                int gx = x + (x < x2[ri] ? 1 : -1);
                if (L.at(gx, y) == Level.FLOOR && L.monAt(gx, y) == null) {
                    Monster g = new Monster(11, gx, y);
                    g.asleep = true;
                    L.mons.addElement(g);
                }
                break;
            }
        }
        return true;
    }

    /**
     * Оформление после проверки связности: топь в топях, озёрца жара в пекле. Жар чудищам
     * непроходим, поэтому после каждого озерца связность проверяется заново; если что-то
     * отрезано - озерцо убирается.
     */
    private static void decorate(Level L, Rng r, int n, int[] x1, int[] y1, int[] x2, int[] y2) {
        int th = L.theme;
        if (th != Level.T_BOG && th != Level.T_EMBER) {
            return;
        }
        byte put = th == Level.T_BOG ? Level.MUD : Level.LAVA;
        int[] cells = new int[9];
        for (int ri = 1; ri < n; ri++) {
            int blobs = th == Level.T_BOG ? r.range(1, 2) : r.nextInt(2);
            for (int b = 0; b < blobs; b++) {
                int cx = r.range(x1[ri], x2[ri]), cy = r.range(y1[ri], y2[ri]);
                int k = 0;
                for (int y = cy - 1; y <= cy + 1; y++) {
                    for (int x = cx - 1; x <= cx + 1; x++) {
                        if (!r.chance(70) || L.at(x, y) != Level.FLOOR || L.itemAt(x, y) != null
                                || L.monAt(x, y) != null || nearDoor(L, x, y)) {
                            continue;
                        }
                        cells[k++] = y * Level.W + x;
                        L.t[y * Level.W + x] = put;
                    }
                }
                if (put == Level.LAVA && k > 0 && !connected(L)) {
                    for (int i = 0; i < k; i++) {
                        L.t[cells[i]] = Level.FLOOR;
                    }
                }
            }
        }
    }

    /** Рядом дверь или лестница - там топь и жар не кладём. */
    private static boolean nearDoor(Level L, int x, int y) {
        for (int k = 0; k < 8; k++) {
            int c = L.at(x + Level.DX[k], y + Level.DY[k]);
            if (Level.isDoor(c) || c == Level.STAIRS) {
                return true;
            }
        }
        return false;
    }

    /** Всё проходимое (кроме жара) достижимо от старта. */
    private static boolean connected(Level L) {
        L.distMap(L.startX, L.startY);
        for (int i = 0; i < Level.N; i++) {
            int c = L.t[i];
            if ((Level.walkT(c) || c == Level.DOOR) && c != Level.LAVA && L.dist[i] == Level.FAR) {
                return false;
            }
        }
        return true;
    }

    /** Случайное чудище, подходящее для глубины; любимцы оформления - втрое чаще. */
    static int randomType(Rng r, int depth, int theme) {
        int[] fav = FAV[theme];
        int sum = 0;
        for (int i = 0; i < Monster.TYPES; i++) {
            sum += weight(i, depth, fav);
        }
        int k = r.nextInt(sum);
        for (int i = 0; i < Monster.TYPES; i++) {
            k -= weight(i, depth, fav);
            if (k < 0) {
                return i;
            }
        }
        return 0;
    }

    private static int weight(int i, int depth, int[] fav) {
        if (Monster.MIND[i] > depth || Monster.MAXD[i] < depth) {
            return 0;
        }
        for (int j = 0; j < fav.length; j++) {
            if (fav[j] == i) {
                return 3;
            }
        }
        return 1;
    }

    /** Случайная вещь для глубины (не золото). */
    static Item randomItem(Rng r, int depth) {
        int k = r.nextInt(100);
        Item it;
        if (k < 35) {
            it = new Item(Item.POTION, r.pick(Item.PW));
        } else if (k < 62) {
            it = new Item(Item.SCROLL, r.pick(Item.SW));
        } else if (k < 70) {
            it = new Item(Item.RING, r.nextInt(5));
        } else if (k < 85) {
            it = new Item(Item.WEAPON, pickDepth(r, Item.WDEPTH, depth));
            it.plus = plus(r);
        } else {
            it = new Item(Item.ARMOR, pickDepth(r, Item.ADEPTH, depth));
            it.plus = plus(r);
        }
        return it;
    }

    private static int pickDepth(Rng r, int[] need, int depth) {
        int c = 0;
        while (c < need.length && need[c] <= depth + 1) {
            c++;
        }
        // чаще - лучшее из доступного
        int a = r.nextInt(c), b = r.nextInt(c);
        return Math.max(a, b);
    }

    private static int plus(Rng r) {
        int v = r.nextInt(100);
        return v < 6 ? 2 : v < 22 ? 1 : 0;
    }
}
