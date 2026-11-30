package games.blocks;

/** Физика тела: падение и приземление, стены, прыжок, ступенька, лестница, урон от падения. */
public class PhysicsTest {
    public static void main(String[] a) {
        // падение на пол из воздуха
        World w = Check.flat(32, 32, 20);
        Play p = new Play(w);
        Check.put(p, 10, 14);
        for (int i = 0; i < 60; i++) {
            p.tick(0);
        }
        Check.t("падает и встаёт ровно на пол (низ тела = верх строки 20)", p.p.y + p.p.bh == 20 * Body.TS && p.p.onGround);
        Check.t("не внутри блока после приземления", !p.p.hits(w, p.p.x, p.p.y));

        // без туннелирования: падение с большой высоты на пол толщиной 1 клетка
        World t = new World(16, 64);
        for (int x = 0; x < 16; x++) {
            t.t[x * 64 + 60] = Blocks.STONE;
        }
        t.recalcSky();
        t.orig = t.t.clone();
        Play q = new Play(t);
        Check.put(q, 8, 2);
        q.hp = 1000;
        int maxV = 0;
        for (int i = 0; i < 200; i++) {
            q.tick(0);
            maxV = Math.max(maxV, q.p.vy);
        }
        Check.t("предельная скорость падения меньше клетки за тик (" + maxV + " < 128)", maxV < Body.TS);
        Check.t("тонкий пол не пробит при падении с 58 клеток", q.p.y + q.p.bh == 60 * Body.TS);

        // стена в две клетки останавливает
        World s = Check.flat(32, 32, 20);
        s.set(14, 19, Blocks.STONE);
        s.set(14, 18, Blocks.STONE);
        Play r = new Play(s);
        Check.put(r, 10, 20);
        r.tick(0);
        for (int i = 0; i < 80; i++) {
            r.tick(Play.K_RIGHT);
        }
        Check.t("стена в 2 клетки: тело упирается и не проходит", r.p.x + r.p.bw == 14 * Body.TS);

        // прыжок: высота между 1 и 2 клетками
        Play j = new Play(Check.flat(32, 32, 20));
        Check.put(j, 10, 20);
        j.tick(0);
        int y0 = j.p.y;
        int top = y0;
        j.tick(Play.K_UP);
        for (int i = 0; i < 30; i++) {
            j.tick(0);
            top = Math.min(top, j.p.y);
        }
        int hpx = (y0 - top) / 16;
        Check.t("прыжок выше 1 клетки и ниже 2 (" + hpx + " px)", hpx > 8 && hpx < 16);
        Check.t("после прыжка снова на земле", j.p.onGround && j.p.y == y0);

        // ступенька в 1 клетку: проходится сама
        World st = Check.flat(32, 32, 20);
        for (int x = 14; x < 32; x++) {
            st.set(x, 19, Blocks.STONE);
        }
        Play u = new Play(st);
        Check.put(u, 10, 20);
        u.tick(0);
        for (int i = 0; i < 60; i++) {
            u.tick(Play.K_RIGHT);
        }
        Check.t("на ступеньку в 1 клетку забирается сам", u.p.y + u.p.bh == 19 * Body.TS && u.p.x > 15 * Body.TS);

        // потолок: прыжок под низкой крышей не застревает в блоке
        World c = Check.flat(32, 32, 20);
        for (int x = 0; x < 32; x++) {
            c.set(x, 17, Blocks.STONE);
        }
        Play v = new Play(c);
        Check.put(v, 10, 20);
        v.tick(0);
        v.tick(Play.K_UP);
        boolean inside = false;
        for (int i = 0; i < 20; i++) {
            v.tick(0);
            inside |= v.p.hits(c, v.p.x, v.p.y);
        }
        Check.t("удар головой о потолок: не застревает", !inside && v.p.onGround);

        // лестница: без гравитации, вверх по «2»
        World l = Check.flat(32, 32, 20);
        for (int y = 12; y < 20; y++) {
            l.set(10, y, Blocks.LADDER);
        }
        Play m = new Play(l);
        Check.put(m, 10, 20);
        m.tick(0);
        int ly = m.p.y;
        for (int i = 0; i < 40; i++) {
            m.tick(Play.K_UP);
        }
        Check.t("лестница: «2» поднимает", m.p.y < ly - 4 * Body.TS && m.p.onLadder);
        int hy = m.p.y;
        for (int i = 0; i < 20; i++) {
            m.tick(0);
        }
        Check.t("на лестнице без клавиш висит на месте", m.p.y == hy);

        // урон от падения
        Play f = new Play(Check.flat(32, 40, 30));
        Check.put(f, 10, 20);
        f.tick(0);
        int hp0 = f.hp;
        for (int i = 0; i < 60; i++) {
            f.tick(0);
        }
        Check.t("падение на 10 клеток ранит (" + hp0 + " -> " + f.hp + ")", f.hp == hp0 - 7);
        Play g = new Play(Check.flat(32, 40, 30));
        Check.put(g, 10, 27);
        for (int i = 0; i < 60; i++) {
            g.tick(0);
        }
        Check.t("падение на 3 клетки не ранит", g.hp == Play.HP_MAX);
        Check.done("PhysicsTest");
    }
}
