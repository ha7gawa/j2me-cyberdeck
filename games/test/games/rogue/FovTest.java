package games.rogue;

/** Поле зрения: радиус, стены и двери закрывают обзор, симметрия в открытой комнате. */
public class FovTest {
    public static void main(String[] a) {
        Level L = T.open();
        Fov.compute(L, 20, 15, 6);
        T.check("герой видит свою клетку", L.isVis(20, 15));
        T.check("радиус: (6,0) виден, (7,0) - нет", L.isVis(26, 15) && !L.isVis(27, 15) && L.isVis(14, 15));
        T.check("радиус: (4,4) виден, (5,5) - нет (круг, а не квадрат)", L.isVis(24, 19) && !L.isVis(25, 20));
        int r2 = 6 * 6 + 6, cnt = 0, badR = 0;
        for (int i = 0; i < Level.N; i++) {
            if (L.vis[i] != 0) {
                cnt++;
                int dx = i % Level.W - 20, dy = i / Level.W - 15;
                if (dx * dx + dy * dy >= r2) {
                    badR++;
                }
            }
        }
        T.check("в открытом поле видно ровно всё внутри круга (" + cnt + " клеток)", badR == 0 && cnt == countCircle(6));

        // симметрия в открытой комнате: A видит B <=> B видит A
        boolean sym = true;
        byte[][] v = new byte[Level.N][];
        for (int y = 8; y <= 22; y++) {
            for (int x = 13; x <= 27; x++) {
                Fov.compute(L, x, y, 6);
                v[y * Level.W + x] = L.vis.clone();
            }
        }
        for (int p = 0; p < Level.N; p++) {
            if (v[p] == null) {
                continue;
            }
            for (int q = 0; q < Level.N; q++) {
                if (v[q] != null && v[p][q] != v[q][p]) {
                    sym = false;
                }
            }
        }
        T.check("симметрия в открытой комнате 15x15", sym);

        // стена закрывает обзор
        L = T.open();
        for (int y = 10; y <= 20; y++) {
            T.set(L, 23, y, Level.WALL);
        }
        Fov.compute(L, 20, 15, 6);
        T.check("стена видна, за ней - нет", L.isVis(23, 15) && !L.isVis(24, 15) && !L.isVis(25, 15) && !L.isVis(24, 14));

        // столб отбрасывает тень, соседи столба видны
        L = T.open();
        T.set(L, 22, 15, Level.WALL);
        Fov.compute(L, 20, 15, 6);
        T.check("тень за столбом, рядом с тенью видно", !L.isVis(24, 15) && !L.isVis(25, 15) && L.isVis(24, 13) && L.isVis(23, 17));

        // закрытая дверь в стене закрывает, открытая - нет
        L = T.open();
        for (int y = 1; y < Level.H - 1; y++) {
            T.set(L, 23, y, Level.WALL);
        }
        T.set(L, 23, 15, Level.DOOR);
        Fov.compute(L, 20, 15, 6);
        boolean closed = L.isVis(23, 15) && !L.isVis(24, 15);
        T.set(L, 23, 15, Level.ODOOR);
        Fov.compute(L, 20, 15, 6);
        T.check("закрытая дверь заслоняет, открытая пропускает свет", closed && L.isVis(24, 15) && L.isVis(26, 15));

        // память: увиденное остаётся в seen
        L = T.open();
        Fov.compute(L, 5, 5, 6);
        Fov.compute(L, 30, 20, 6);
        T.check("увиденное запоминается (seen), видимость (vis) - только текущая", L.seen[5 * Level.W + 6] != 0
            && L.vis[5 * Level.W + 6] == 0);

        // на настоящих уровнях: всё видимое - в радиусе и не дальше стены
        int badGen = 0;
        for (int s = 1; s <= 100; s++) {
            Level G = new Level();
            Gen.make(G, s, 1 + s % 10);
            Fov.compute(G, G.startX, G.startY, 6);
            for (int i = 0; i < Level.N; i++) {
                if (G.vis[i] == 0) {
                    continue;
                }
                int dx = i % Level.W - G.startX, dy = i / Level.W - G.startY;
                if (dx * dx + dy * dy >= r2) {
                    badGen++;
                }
                // видимая толща может быть только рядом с прозрачной видимой клеткой
                if (G.t[i] == Level.ROCK) {
                    boolean nb = false;
                    for (int k = 0; k < 8; k++) {
                        int x = i % Level.W + Level.DX[k], y = i / Level.W + Level.DY[k];
                        nb |= G.isVis(x, y) && G.clear(x, y);
                    }
                    if (!nb) {
                        badGen++;
                    }
                }
            }
        }
        T.check("на 100 настоящих уровнях видно только в радиусе и не сквозь толщу", badGen == 0);

        long t0 = System.nanoTime();
        for (int i = 0; i < 2000; i++) {
            Fov.compute(L, 20, 15, 6);
        }
        System.out.println("     поле зрения в открытом поле: " + (System.nanoTime() - t0) / 2000 / 1000 + " мкс на ПК");
        T.done("FovTest");
    }

    static int countCircle(int r) {
        int c = 0;
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dy * dy < r * r + r) {
                    c++;
                }
            }
        }
        return c;
    }
}
