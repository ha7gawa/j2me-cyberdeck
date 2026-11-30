package games.rogue;

import java.util.Arrays;

/** Генератор уровней: детерминизм, связность, замкнутость комнат, размещение чудищ и вещей. */
public class GenTest {
    static Level gen(int seed, int depth) {
        Level L = new Level();
        Gen.make(L, seed, depth);
        return L;
    }

    static String sig(Level L) {
        StringBuilder b = new StringBuilder(new String(L.t, java.nio.charset.StandardCharsets.ISO_8859_1));
        b.append('|').append(L.startX).append(',').append(L.startY).append('|').append(L.stairX).append(',').append(L.stairY);
        for (int i = 0; i < L.mons.size(); i++) {
            Monster m = (Monster) L.mons.elementAt(i);
            b.append("|m").append(m.type).append(',').append(m.x).append(',').append(m.y).append(',').append(m.asleep);
        }
        for (int i = 0; i < L.items.size(); i++) {
            Item it = (Item) L.items.elementAt(i);
            b.append("|i").append(it.kind).append(',').append(it.sub).append(',').append(it.num).append(',')
                .append(it.plus).append(',').append(it.x).append(',').append(it.y);
        }
        return b.toString();
    }

    public static void main(String[] a) {
        // 1. одно зерно - один уровень
        boolean same = true;
        for (int s = 1; s <= 20; s++) {
            for (int d = 1; d <= 10; d++) {
                same &= sig(gen(s, d)).equals(sig(gen(s, d)));
            }
        }
        T.check("одинаковое зерно -> одинаковый уровень (20 зёрен x 10 глубин)", same);

        // 2. разные зёрна - разные уровни
        int diff = 0;
        for (int s = 1; s <= 50; s++) {
            if (!Arrays.equals(gen(s, 1).t, gen(s + 1000, 1).t)) {
                diff++;
            }
        }
        T.check("разные зёрна -> разные уровни (" + diff + "/50)", diff == 50);

        // 3. уровни в целом: 200 зёрен x 10 глубин
        int bad = 0, badClosed = 0, badBorder = 0, badStairs = 0, badMon = 0, badItem = 0, badDoor = 0, badBoss = 0;
        int rooms = 0, monsTotal = 0, itemsTotal = 0, badTheme = 0, mud = 0, lava = 0;
        int[][] themes = new int[11][6];
        long t0 = System.nanoTime();
        int levels = 0;
        for (int s = 0; s < 200; s++) {
            for (int d = 1; d <= 10; d++) {
                int seed = Gen.levelSeed(s * 7 + 3, d);
                Level L = gen(seed, d);
                levels++;
                themes[d][L.theme]++;
                L.distMap(L.startX, L.startY);
                for (int i = 0; i < Level.N; i++) {
                    int c = L.t[i];
                    int x = i % Level.W, y = i / Level.W;
                    // жар чудищам непроходим - его клетки в карте расстояний FAR, это нормально
                    if ((Level.walkT(c) || c == Level.DOOR) && c != Level.LAVA && L.dist[i] == Level.FAR) {
                        bad++;
                    }
                    if (c == Level.MUD && L.theme != Level.T_BOG || c == Level.LAVA && L.theme != Level.T_EMBER) {
                        badTheme++;
                    }
                    if (c == Level.MUD) {
                        mud++;
                    }
                    if (c == Level.LAVA) {
                        lava++;
                        for (int k = 0; k < 8; k++) {
                            if (Level.isDoor(L.at(x + Level.DX[k], y + Level.DY[k]))) {
                                badTheme++;
                            }
                        }
                    }
                    if (Level.walkT(c) || c == Level.DOOR) {
                        if (x == 0 || y == 0 || x == Level.W - 1 || y == Level.H - 1) {
                            badBorder++;
                        }
                    }
                    if (c == Level.FLOOR || c == Level.STAIRS) {
                        for (int k = 0; k < 8; k++) {
                            if (L.at(x + Level.DX[k], y + Level.DY[k]) == Level.ROCK) {
                                badClosed++;
                            }
                        }
                    }
                    if (Level.isDoor(c)) {
                        boolean h = L.at(x - 1, y) == Level.WALL && L.at(x + 1, y) == Level.WALL;
                        boolean v = L.at(x, y - 1) == Level.WALL && L.at(x, y + 1) == Level.WALL;
                        boolean h2 = !Level.walkT(L.at(x - 1, y)) && !Level.walkT(L.at(x + 1, y));
                        boolean v2 = !Level.walkT(L.at(x, y - 1)) && !Level.walkT(L.at(x, y + 1));
                        if (!(h || v || h2 || v2)) {
                            badDoor++;
                        }
                    }
                }
                if (L.at(L.startX, L.startY) != Level.FLOOR) {
                    bad++;
                }
                if (d < 10) {
                    if (L.at(L.stairX, L.stairY) != Level.STAIRS
                            || L.dist[L.stairY * Level.W + L.stairX] == Level.FAR
                            || (L.stairX == L.startX && L.stairY == L.startY)) {
                        badStairs++;
                    }
                } else {
                    boolean boss = false, flower = false;
                    for (int i = 0; i < L.mons.size(); i++) {
                        Monster m = (Monster) L.mons.elementAt(i);
                        boss |= m.type == Monster.KOSCHEI && L.dist[m.y * Level.W + m.x] != Level.FAR;
                    }
                    for (int i = 0; i < L.items.size(); i++) {
                        Item it = (Item) L.items.elementAt(i);
                        flower |= it.kind == Item.FLOWER && L.dist[it.y * Level.W + it.x] != Level.FAR;
                    }
                    if (!boss || !flower || L.stairX >= 0) {
                        badBoss++;
                    }
                }
                for (int i = 0; i < L.mons.size(); i++) {
                    Monster m = (Monster) L.mons.elementAt(i);
                    if (!L.walk(m.x, m.y) || (m.x == L.startX && m.y == L.startY)
                            || Math.max(Math.abs(m.x - L.startX), Math.abs(m.y - L.startY)) < 2) {
                        badMon++;
                    }
                    for (int j = 0; j < i; j++) {
                        Monster o = (Monster) L.mons.elementAt(j);
                        if (o.x == m.x && o.y == m.y) {
                            badMon++;
                        }
                    }
                    if (m.type != Monster.KOSCHEI && (Monster.MIND[m.type] > d || Monster.MAXD[m.type] < d)) {
                        badMon++;
                    }
                }
                for (int i = 0; i < L.items.size(); i++) {
                    Item it = (Item) L.items.elementAt(i);
                    if (L.at(it.x, it.y) != Level.FLOOR) {
                        badItem++;
                    }
                }
                monsTotal += L.mons.size();
                itemsTotal += L.items.size();
                int fl = 0;
                for (int i = 0; i < Level.N; i++) {
                    if (L.t[i] == Level.FLOOR) {
                        fl++;
                    }
                }
                rooms += fl;
            }
        }
        long ms = (System.nanoTime() - t0) / 1000000;
        T.check("все клетки пола/коридоров/дверей достижимы от старта (" + levels + " уровней), старт на полу", bad == 0);
        T.check("лестница есть, достижима и не на старте (глубины 1-9)", badStairs == 0);
        T.check("на 10-й глубине Кощей и цвет папоротника достижимы, лестницы нет", badBoss == 0);
        T.check("комнаты замкнуты: у пола нет соседей-толщи", badClosed == 0);
        T.check("на краю карты нет проходимых клеток", badBorder == 0);
        T.check("двери стоят в проёмах стен", badDoor == 0);
        T.check("чудища на полу, не на старте, не друг на друге, по глубине", badMon == 0);
        T.check("вещи лежат на полу", badItem == 0);
        boolean th = true;
        StringBuilder tb = new StringBuilder();
        for (int d = 1; d <= 10; d++) {
            th &= d > 2 || themes[d][Level.T_HALLS] == 200;
            th &= d < 10 || themes[d][Level.T_KOSCHEI] == 200;
            th &= d >= 6 || themes[d][Level.T_EMBER] == 0;
            if (d >= 3 && d <= 9) {
                for (int t = 0; t < (d >= 6 ? 5 : 4); t++) {
                    th &= themes[d][t] > 15;
                }
            }
            tb.append(' ').append(d).append(':');
            for (int t = 0; t < 6; t++) {
                tb.append(themes[d][t]).append(t < 5 ? "/" : "");
            }
        }
        System.out.println("     оформления по глубинам (палаты/топи/грибницы/курганы/пекло/царство):" + tb);
        T.check("оформления: 1-2 палаты, 10 - царство Кощея, пекло с 6-й, на 3-9 все встречаются", th);
        T.check("топь только в топях, жар только в пекле и не у дверей (топи " + mud + ", жара " + lava + " клеток)",
            badTheme == 0 && mud > 0 && lava > 0);
        System.out.println("     в среднем: клеток пола " + rooms / levels + ", чудищ " + (monsTotal * 10 / levels) / 10.0
            + ", вещей " + (itemsTotal * 10 / levels) / 10.0 + ", генерация " + (ms * 1000 / levels) + " мкс/уровень на ПК");
        T.done("GenTest");
    }
}
