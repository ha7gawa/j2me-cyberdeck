package games.rpg;

/**
 * Бот для безэкранного прохождения: ходит по карте поиском в ширину, говорит с жителями,
 * листает разговоры, ходит в лавку и воюет простыми правилами.
 */
final class Bot {
    final Engine e;
    int fights, wins, deaths, runs, steps;
    int maxRounds;
    boolean log;

    Bot(Engine e) {
        this.e = e;
    }

    // ---------- Прогон режимов до карты ----------
    void pump() {
        for (int guard = 0; guard < 100000; guard++) {
            int m = e.mode;
            if (m == Engine.M_TALK) {
                e.key(Engine.K_OK);
            } else if (m == Engine.M_ASK) {
                e.key(Engine.K_OK);
            } else if (m == Engine.M_BATTLE) {
                fight();
            } else if (m == Engine.M_OVER) {
                deaths++;
                if (log) {
                    System.out.println("  ... отряд пал, возврат к сохранению");
                }
                e.key(Engine.K_OK);
            } else if (m == Engine.M_SHOP) {
                shopping();
            } else {
                return;
            }
        }
        throw new RuntimeException("pump завис в режиме " + e.mode);
    }

    // ---------- Бой ----------
    void fight() {
        fights++;
        int rounds = 0;
        Battle b = e.bt;
        boolean boss = false;
        for (int i = 0; i < b.n; i++) {
            boss |= b.et[i] == Data.BOSS;
        }
        while (e.mode == Engine.M_BATTLE) {
            b = e.bt;
            if (b.state == Battle.CHOOSE) {
                rounds = Math.max(rounds, b.round);
                order(b, boss);
            } else {
                int st = b.state;
                e.battleAdvance();
                if (st == Battle.WIN && e.bt == null) {
                    wins++;
                } else if (st == Battle.FLED && e.bt == null) {
                    runs++;
                }
            }
        }
        maxRounds = Math.max(maxRounds, rounds);
    }

    private int weakestEnemy(Battle b) {
        int best = -1;
        for (int i = 0; i < b.n; i++) {
            if (b.ehp[i] > 0 && (best < 0 || b.ehp[i] < b.ehp[best])) {
                best = i;
            }
        }
        return best;
    }

    private void order(Battle b, boolean boss) {
        Party p = e.p;
        int h = b.actor;
        int t = boss ? weakestEnemy(b) : weakestEnemy(b);
        int alive = b.enemiesAlive();
        // павший союзник - живая вода
        for (int a = 0; a < 3; a++) {
            if (p.has[a] && p.hp[a] == 0 && p.items[Data.IT_WATER] > 0) {
                b.pick(Battle.C_ITEM, Data.IT_WATER, a);
                return;
            }
        }
        // лечение
        int low = -1;
        for (int a = 0; a < 3; a++) {
            if (p.alive(a) && p.hp[a] * 100 < p.maxHp(a) * 45 && (low < 0 || p.hp[a] < p.hp[low])) {
                low = a;
            }
        }
        if (low >= 0) {
            if (h == 1 && p.mp[1] >= Data.SK_MP[2]) {
                b.pick(Battle.C_SKILL, 2, low);
                return;
            }
            if ((low == h || p.size() == 1 || !p.alive(1) || p.mp[1] < 3) && p.items[Data.IT_POTION] > 0) {
                b.pick(Battle.C_ITEM, Data.IT_POTION, low);
                return;
            }
        }
        if (h == 0) {
            if (p.knows(0, 1) && alive >= 2 && p.mp[0] >= Data.SK_MP[1]) {
                b.pick(Battle.C_SKILL, 1, 0);
            } else if (p.mp[0] >= Data.SK_MP[0] && (boss || b.ehp[t] > 15)) {
                b.pick(Battle.C_SKILL, 0, t);
            } else {
                b.pick(Battle.C_ATTACK, 0, t);
            }
        } else if (h == 1) {
            if (boss && p.mp[1] >= 12 && p.knows(1, 4) && hurt(p) >= 2) {
                b.pick(Battle.C_SKILL, 4, 0);
            } else if (!boss && alive >= 3 && p.knows(1, 3) && p.mp[1] >= 10) {
                b.pick(Battle.C_SKILL, 3, 0);
            } else {
                b.pick(Battle.C_ATTACK, 0, t);
            }
        } else {
            if (p.knows(2, 6) && alive >= 2 && p.mp[2] >= Data.SK_MP[6]) {
                b.pick(Battle.C_SKILL, 6, 0);
            } else if (p.mp[2] >= Data.SK_MP[5] && (boss || b.ehp[t] > 20)) {
                b.pick(Battle.C_SKILL, 5, t);
            } else {
                b.pick(Battle.C_ATTACK, 0, t);
            }
        }
    }

    private int hurt(Party p) {
        int c = 0;
        for (int a = 0; a < 3; a++) {
            if (p.alive(a) && p.hp[a] * 100 < p.maxHp(a) * 70) {
                c++;
            }
        }
        return c;
    }

    // ---------- Лавка ----------
    int potionsWanted = 5;

    void shopping() {
        Party p = e.p;
        e.sub = 2;
        e.cur = 0;
        e.fillShop();
        // продать добычу
        for (int it = Data.IT_HIDE; it < Data.N_ITEMS; it++) {
            while (p.items[it] > 0 && Data.IT_SELL[it] > 0) {
                p.sell(it);
            }
        }
        e.sub = 1;
        e.fillShop();
        boolean any = true;
        while (any) {
            any = false;
            e.fillShop();
            // сначала снаряжение: оружие Мирона, доспехи, оружие остальных
            int[] pref = {100, 200, 202, 102, 201, 101};
            for (int k = 0; k < pref.length; k++) {
                for (int i = 0; i < e.shopN; i++) {
                    if (e.shop[i] == pref[k] && e.shopPrice(pref[k]) <= p.gold - 24) {
                        e.buy(pref[k]);
                        any = true;
                        break;
                    }
                }
                if (any) {
                    break;
                }
            }
        }
        while (p.items[Data.IT_POTION] < potionsWanted && p.gold >= Data.IT_BUY[Data.IT_POTION]) {
            e.buy(Data.IT_POTION);
        }
        if (p.items[Data.IT_WATER] < 1 && p.gold >= Data.IT_BUY[Data.IT_WATER] + 20) {
            e.buy(Data.IT_WATER);
        }
        e.sub = 0;
        e.cur = 2;
        e.key(Engine.K_OK); // «Уйти»
    }

    // ---------- Ходьба ----------
    /** Клетка проходима для поиска: не стена, нет жителя, не чужой переход. */
    boolean free(int m, int x, int y, int tx, int ty) {
        if (x < 0 || y < 0 || x >= World.w(m) || y >= World.h(m)) {
            return false;
        }
        if (World.exitAt(m, x, y) >= 0) {
            return x == tx && y == ty;
        }
        return !World.solid(World.tile(m, x, y)) && e.npcAt(m, x, y) < 0;
    }

    /** Путь поиском в ширину: массив направлений или null. */
    int[] path(int m, int sx, int sy, int tx, int ty) {
        int w = World.w(m), h = World.h(m);
        int[] from = new int[w * h];
        for (int i = 0; i < from.length; i++) {
            from[i] = -1;
        }
        int[] qu = new int[w * h];
        int qh = 0, qt = 0;
        from[sy * w + sx] = sy * w + sx;
        qu[qt++] = sy * w + sx;
        while (qh < qt) {
            int c = qu[qh++];
            int cx = c % w, cy = c / w;
            if (cx == tx && cy == ty) {
                break;
            }
            for (int d = 0; d < 4; d++) {
                int nx = cx + World.DX[d], ny = cy + World.DY[d];
                if (free(m, nx, ny, tx, ty) && from[ny * w + nx] < 0) {
                    from[ny * w + nx] = c;
                    qu[qt++] = ny * w + nx;
                }
            }
        }
        int t = ty * w + tx;
        if (tx < 0 || ty < 0 || tx >= w || ty >= h || from[t] < 0) {
            return null;
        }
        int n = 0;
        for (int c = t; c != sy * w + sx; c = from[c]) {
            n++;
        }
        int[] dirs = new int[n];
        int i = n;
        for (int c = t; c != sy * w + sx; c = from[c]) {
            int pc = from[c];
            int dx = c % w - pc % w, dy = c / w - pc / w;
            dirs[--i] = dy > 0 ? 0 : dy < 0 ? 1 : dx < 0 ? 2 : 3;
        }
        return dirs;
    }

    /** Дойти до клетки на текущей карте; бои по дороге - сами собой. */
    boolean walkTo(int tx, int ty) {
        for (int tries = 0; tries < 40; tries++) {
            Party p = e.p;
            if (p.x == tx && p.y == ty) {
                return true;
            }
            int m = p.map;
            int[] dirs = path(m, p.x, p.y, tx, ty);
            if (dirs == null) {
                return false;
            }
            for (int i = 0; i < dirs.length; i++) {
                int ox = p.x, oy = p.y, om = p.map;
                e.tryMove(dirs[i]);
                e.anim = 0;
                steps++;
                pump();
                p = e.p;
                if (p.map != om) {
                    return true;
                }
                if (p.x == ox && p.y == oy) {
                    break; // упёрлись - заново искать путь
                }
            }
        }
        return e.p.x == tx && e.p.y == ty;
    }

    /** Перейти на соседнюю карту по первому подходящему переходу. */
    boolean goMap(int target) {
        for (int guard = 0; guard < 4 && e.p.map != target; guard++) {
            int m = e.p.map;
            int next = target > m ? m + 1 : m - 1;
            boolean moved = false;
            for (int i = 0; i < World.EXIT.length && !moved; i++) {
                int[] x = World.EXIT[i];
                if (x[0] == m && x[3] == next) {
                    walkTo(x[1], x[2]);
                    moved = e.p.map == next;
                }
            }
            if (!moved) {
                return false;
            }
        }
        return e.p.map == target;
    }

    /** Подойти к жителю, повернуться и заговорить. */
    boolean talk(int id) {
        int[] n = World.NPC[id];
        if (!goMap(n[0])) {
            return false;
        }
        for (int d = 0; d < 4; d++) {
            int sx = n[1] - World.DX[d], sy = n[2] - World.DY[d];
            if (free(n[0], sx, sy, -1, -1) || (e.p.x == sx && e.p.y == sy)) {
                if (walkTo(sx, sy) && e.p.map == n[0]) {
                    e.p.dir = d;
                    boolean r = e.interact();
                    pump();
                    return r;
                }
            }
        }
        return false;
    }

    /** Бродить туда-сюда между двумя клетками, пока не выполнится условие уровня. */
    void grind(int ax, int ay, int bx, int by, int level, int springId) {
        int guard = 0;
        while (e.p.lv[0] < level && guard++ < 400) {
            walkTo(ax, ay);
            walkTo(bx, by);
            Party p = e.p;
            int hurt = 0;
            for (int h = 0; h < 3; h++) {
                if (p.has[h] && p.hp[h] * 2 < p.maxHp(h)) {
                    hurt++;
                }
            }
            if (hurt > 0 || p.mp[0] < 3) {
                talk(springId);
            }
        }
    }
}
