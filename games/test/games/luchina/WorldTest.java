package games.luchina;

import java.util.Random;

/**
 * Мир: сквозь стены не пройти, камера всегда внутри комнаты (не в стене и стена её не отделяет),
 * короткие пути открываются только со своей стороны, подъёмник, уступ в одну сторону, падение,
 * связность карты, свет, маршрут бота (светцы, засов, гибель, искры, уровень).
 */
public class WorldTest {
    public static void main(String[] a) {
        collision();
        camera();
        shortcuts();
        lift();
        falls();
        connectivity();
        lights();
        route();
        T.done("WorldTest");
    }

    /** Ходок не стоит в стене: ни одна задетая клетка не выше ног + шаг. */
    static boolean legal(Sim s) {
        Actor p = s.pl;
        int r = Defs.RAD[0];
        for (int cz = (p.z - r) >> 8; cz <= (p.z + r) >> 8; cz++) {
            for (int cx = (p.x - r) >> 8; cx <= (p.x + r) >> 8; cx++) {
                if (s.w.hc(cx, cz) > p.y + World.STEP) {
                    return false;
                }
            }
        }
        return true;
    }

    static void collision() {
        Random rnd = new Random(7);
        int bad = 0, steps = 0, moved = 0;
        int[] keys = {Sim.K_UP, Sim.K_DOWN, Sim.K_LEFT, Sim.K_RIGHT, Sim.K_UP | Sim.K_RIGHT, Sim.K_UP | Sim.K_LEFT,
            Sim.K_ROLL | Sim.K_UP, Sim.K_CAML, Sim.K_CAMR};
        for (int run = 0; run < 12; run++) {
            Sim s = new Sim();
            SelfCheck.calm(s, -1);
            s.w.gateOpen[0] = s.w.gateOpen[1] = true;
            s.w.applyDynamic();
            s.respawnAt(run % 2 == 0 ? 0 : 1);
            if (run >= 2) {
                // с разных мест: двор, казармы, кузня
                int[][] at = {{12, 20}, {38, 12}, {40, 23}, {20, 40}, {10, 5}, {16, 30}, {5, 4}, {35, 3}, {24, 25},
                    {42, 15}};
                s.pl.x = at[run - 2][0] * 256 + 128;
                s.pl.z = at[run - 2][1] * 256 + 128;
                s.pl.y = s.w.floorAt(s.pl.x, s.pl.z);
            }
            int k = 0;
            for (int i = 0; i < 2500; i++) {
                if (i % 20 == 0) {
                    k = keys[rnd.nextInt(keys.length)];
                }
                int x0 = s.pl.x, z0 = s.pl.z;
                s.step(k, (k & Sim.K_ROLL) != 0 && i % 20 == 0 ? Sim.K_ROLL : 0);
                s.events = 0;
                if (s.pl.state == Actor.S_DEAD) {
                    s.revive();
                }
                steps++;
                if (s.pl.x != x0 || s.pl.z != z0) {
                    moved++;
                }
                if (!legal(s) && s.pl.vy == 0) {
                    bad++;
                }
            }
        }
        T.check("случайные прогулки 30000 шагов: ходок ни разу не в стене", bad == 0, bad + " нарушений, сдвигов " + moved);
        // упереться в стену: позиция не проходит её
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        s.pl.x = 4 * 256 + 128;
        s.pl.z = 20 * 256 + 128;
        s.camYaw = 49152;     // смотрим на запад, в вал
        for (int i = 0; i < 60; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("в вал 2.5 м не войти (держится у края)", s.pl.x >= 4 * 256 + Defs.RAD[0] && s.pl.y == 0,
            "x " + s.pl.x / 256.0);
        // закрытая решётка снаружи
        s = new Sim();
        SelfCheck.calm(s, -1);
        s.pl.x = 13 * 256;
        s.pl.z = 8 * 256;
        s.camYaw = 0;
        for (int i = 0; i < 60; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("сквозь закрытую решётку ворот не пройти", s.pl.z < 10 * 256, "z " + s.pl.z / 256.0);
        s.w.gateOpen[0] = true;
        s.w.applyDynamic();
        for (int i = 0; i < 60; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("открытая - проход во двор", s.pl.z > 11 * 256, "z " + s.pl.z / 256.0);
    }

    /** Камера: точка свободна (зазор от стен и пола) и стена не стоит между ней и головой ходока. */
    static void camera() {
        Random rnd = new Random(11);
        int bad = 0, tests = 0, sep = 0;
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        for (int i = 0; i < 6000; i++) {
            int x = rnd.nextInt(World.MW * 256), z = rnd.nextInt(World.MH * 256);
            int f = s.w.floorAt(x, z);
            if (f > 3 * 256 || f < -7 * 256) {
                continue;
            }
            s.pl.x = x;
            s.pl.z = z;
            s.pl.y = f;
            if (!legal(s)) {
                continue;
            }
            s.camYaw = rnd.nextInt(65536);
            s.snapCamera();
            tests++;
            if (!s.camFree(s.camX, s.camZ, s.camY)) {
                bad++;
            }
            if (!s.w.clear(s.pl.x, s.pl.z, s.pl.y + Sim.CAM_EYE, s.camX, s.camZ, s.camY)) {
                sep++;
            }
        }
        T.check("камера в 6000 случайных местах и поворотах: не в стене", bad == 0 && tests > 2000, bad + " из " + tests);
        T.check("и стена не отделяет её от ходока", sep == 0, sep + " из " + tests);
        // упёрся спиной в стену - камера подходит ближе, но остаётся снаружи стены
        s.pl.x = 4 * 256 + 80;
        s.pl.z = 20 * 256 + 128;
        s.pl.y = 0;
        s.camYaw = 16384;
        s.snapCamera();
        T.check("спиной к валу: камера ближе обычного и свободна", s.camDist < Sim.CAM_DIST
            && s.camFree(s.camX, s.camZ, s.camY), "расстояние " + s.camDist / 256.0 + " м");
        // плавно отходит назад, а подходит сразу
        s.camYaw = 49152;
        s.placeCamera(false);
        int d1 = s.camDist;
        s.placeCamera(false);
        T.check("камера отходит плавно (не скачком)", s.camDist - d1 <= 24 && s.camDist > d1, d1 + " -> " + s.camDist);
    }

    static void shortcuts() {
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        // решётка: снаружи - подсказка «осмотреть», не открывается
        put(s, 13 * 256, 8 * 256 + 160, 0);
        s.step(0, 0);
        T.check("решётка снаружи: 5 - только осмотреть", s.prompt == Sim.P_GATE_OUT);
        T.press(s, Sim.K_ATK);
        T.check("снаружи не открыть", !s.w.gateOpen[0] && "Решётку поднимают изнутри".equals(s.msg));
        put(s, 14 * 256 + 128, 13 * 256 + 128, 0);
        s.step(0, 0);
        T.check("изнутри у ворота: подсказка", s.prompt == Sim.P_WINCH);
        T.press(s, Sim.K_ATK);
        T.check("ворот поднимает решётку навсегда", s.w.gateOpen[0] && s.w.hc(12, 10) == 0);
        // засов кузни
        put(s, 28 * 256, 25 * 256, 0);
        s.step(0, 0);
        T.press(s, Sim.K_ATK);
        T.check("засов из коридора не открыть", !s.w.gateOpen[1] && s.prompt == Sim.P_BAR_OUT);
        put(s, 25 * 256, 24 * 256 + 128, 0);
        s.step(0, 0);
        T.press(s, Sim.K_ATK);
        T.check("со двора - открыт", s.w.gateOpen[1] && s.w.hc(26, 24) == 0);
        // решётка спуска - только после Звонаря
        put(s, 24 * 256 + 128, 45 * 256, 0);
        s.step(0, 0);
        T.press(s, Sim.K_ATK);
        T.check("решётка спуска закрыта, пока жив Звонарь", !s.w.gateOpen[2] && s.w.hc(25, 44) > 0);
    }

    static void put(Sim s, int x, int z, int hd) {
        s.pl.x = x;
        s.pl.z = z;
        s.pl.y = s.w.floorAt(x, z);
        s.pl.hd = hd;
        s.pl.set(Actor.S_IDLE);
        s.step(0, 0);
    }

    static void lift() {
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        T.check("подъёмник в начале внизу, ворот выключен", s.w.elH == World.EL_BOT && !s.w.elOn);
        // сверху: дверь шахты закрыта (стена), позвать нельзя
        put(s, 45 * 256, 26 * 256 + 100, 0);
        s.step(0, 0);
        T.check("наверху дверь шахты закрыта стеной", s.w.hc(44, 27) > 2 * 256);
        T.check("наверху подсказка «позвать»", s.prompt == Sim.P_CALL);
        T.press(s, Sim.K_ATK);
        T.check("сверху не включить: ворот внизу", s.w.elDir == 0 && !s.w.elOn);
        for (int i = 0; i < 30; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("наверху в шахту не упасть", s.pl.y == 0 && s.pl.z < 27 * 256, "z " + s.pl.z / 256.0);
        // снизу: зайти на платформу и включить
        put(s, 45 * 256, 31 * 256 + 128, 32768);
        s.camYaw = 32768;
        for (int i = 0; i < 40; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("снизу зашёл на платформу", World.onLift(s.pl.x, s.pl.z) && s.pl.y == World.EL_BOT,
            s.pl.x / 256.0 + "," + s.pl.z / 256.0 + " y " + s.pl.y / 256.0);
        s.step(0, 0);
        T.check("на платформе подсказка «подъёмник»", s.prompt == Sim.P_LIFT);
        T.press(s, Sim.K_ATK);
        T.check("ворот ожил, едем вверх", s.w.elOn && s.w.elDir == 1);
        boolean doorsShut = true;
        int n = 0;
        while (s.w.elDir != 0 && n < 200) {
            s.step(0, 0);
            n++;
            if (s.w.elDir != 0) {
                doorsShut &= s.w.hc(44, 27) > 2 * 256 && s.w.hc(44, 30) > 2 * 256;
            }
        }
        T.check("подъём 6 м за ~4 с, ходок едет с платформой", s.w.elH == World.EL_TOP && s.pl.y == 0 && n > 90
            && n < 110, n + " шагов, y " + s.pl.y);
        T.check("в пути обе двери шахты закрыты", doorsShut);
        T.check("наверху открыта верхняя дверь, нижняя - стена", s.w.hc(44, 27) == 0 && s.w.hc(44, 30) > 2 * 256);
        // уйти в кузню, позвать вниз и обратно
        s.camYaw = 0;
        for (int i = 0; i < 30; i++) {
            s.step(Sim.K_DOWN, 0);
        }
        T.check("сошёл в кузню", s.pl.z < 27 * 256 && s.pl.y == 0, "z " + s.pl.z / 256.0);
        put(s, 45 * 256, 26 * 256 + 100, 0);
        s.w.elDir = -1;
        s.w.applyDynamic();
        while (s.w.elDir != 0) {
            s.step(0, 0);
        }
        s.step(0, 0);
        T.check("подъёмник внизу - сверху подсказка «позвать»", s.prompt == Sim.P_CALL);
        T.press(s, Sim.K_ATK);
        T.check("теперь позвать можно", s.w.elDir == 1);
    }

    static void falls() {
        // с вала (2.5 м) - без урона
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        put(s, 3 * 256 + 128, 20 * 256 + 128, 16384);
        T.check("на валу высота 2.5 м", s.pl.y == 640);
        s.camYaw = 16384;
        for (int i = 0; i < 40; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("спрыгнул с вала 2.5 м без урона", s.pl.y == 0 && s.pl.hp == s.pl.hpMax, "hp " + s.pl.hp);
        // назад на вал не залезть
        s.camYaw = 49152;
        for (int i = 0; i < 40; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("на вал без лестницы не залезть", s.pl.y == 0);
        // провал в штольне - гибель, искры у края
        s = new Sim();
        SelfCheck.calm(s, -1);
        s.bossDead = 1;
        put(s, 36 * 256 + 128, 40 * 256 + 128, 0);
        s.sparks = 77;
        s.camYaw = 0;
        for (int i = 0; i < 80 && s.pl.alive(); i++) {
            s.step(Sim.K_UP | Sim.K_LEFT, 0);
        }
        T.check("в провал (8 м) - гибель", !s.pl.alive());
        T.check("искры остались у края, а не на дне", s.dropOn && s.dropAmt == 77 && s.dropY == -6 * 256
            && s.w.standH(s.dropX, s.dropZ, s.dropY, Defs.RAD[0]) == -6 * 256, "y " + s.dropY / 256.0);
    }

    /** Поиск в ширину по клеткам с шагом вверх до STEP и любым шагом вниз. */
    static boolean[] reach(Sim s, int sx, int sz, boolean fogOpen) {
        World w = s.w;
        boolean[] seen = new boolean[World.MW * World.MH];
        int[] q = new int[World.MW * World.MH];
        int qh = 0, qt = 0;
        q[qt++] = World.idx(sx, sz);
        seen[q[0]] = true;
        int[] dx = {1, -1, 0, 0}, dz = {0, 0, 1, -1};
        while (qh < qt) {
            int c = q[qh++];
            int cx = c % World.MW, cz = c / World.MW;
            for (int k = 0; k < 4; k++) {
                int nx = cx + dx[k], nz = cz + dz[k];
                if (nx < 0 || nz < 0 || nx >= World.MW || nz >= World.MH) {
                    continue;
                }
                int n = World.idx(nx, nz);
                if (seen[n] || w.h[n] > w.h[c] + World.STEP || w.h[c] - w.h[n] > Defs.FALL_DEAD) {
                    continue;
                }
                if ((w.flag[n] & World.F_FOG) != 0 && !fogOpen) {
                    continue;
                }
                seen[n] = true;
                q[qt++] = n;
            }
        }
        return seen;
    }

    static void connectivity() {
        Sim s = new Sim();
        boolean[] r = reach(s, 5, 3, false);
        T.check("от первого светца без ключей: кузня (светец 2) и двор (спуском с уступа)",
            r[World.idx(34, 22)] && r[World.idx(12, 20)]);
        T.check("без победы над Звонарём штольни не достичь", !r[World.idx(36, 32)] && !r[World.idx(50, 40)]);
        T.check("вал - только по лестнице двора", r[World.idx(2, 25)]);
        boolean[] back = reach(s, 12, 20, false);
        T.check("со двора к первому светцу без решётки не вернуться", !back[World.idx(5, 4)]);
        s.w.gateOpen[0] = true;
        s.w.applyDynamic();
        back = reach(s, 12, 20, false);
        T.check("решётка открыта - двор и подъезд связаны", back[World.idx(5, 4)]);
        s.w.gateOpen[2] = true;
        s.w.applyDynamic();
        r = reach(s, 5, 3, true);
        T.check("после Звонаря (завеса, решётка спуска): штольня, светец 3 и рудный зал", r[World.idx(35, 32)]
            && r[World.idx(50, 40)]);
        // все предметы достижимы
        boolean items = true;
        for (int i = 0; i < World.ITEM_KIND.length; i++) {
            items &= r[World.idx(World.ITEM_X[i], World.ITEM_Z[i])];
        }
        T.check("все 8 находок достижимы", items);
        int open = 0;
        for (int i = 0; i < r.length; i++) {
            open += r[i] ? 1 : 0;
        }
        T.check("мир компактный: 600..1700 открытых клеток (карта 56x48)", open > 600 && open < 1700, open + " клеток");
    }

    static void lights() {
        Sim s = new Sim();
        World w = s.w;
        boolean lit = true;
        for (int r = 0; r < 3; r++) {
            lit &= (w.lw[World.idx(World.REST_X[r], World.REST_Z[r])] & 0xFF) > 150;
        }
        T.check("у светцов светло (тёплый свет > 150)", lit);
        T.check("у рудных жил холодный свет", (w.lc[World.idx(42, 42)] & 0xFF) > 150);
        int dark = 0, open = 0;
        for (int i = 0; i < w.h.length; i++) {
            if (w.h[i] <= 0) {
                open++;
                if ((w.lw[i] & 0xFF) + (w.lc[i] & 0xFF) < 20) {
                    dark++;
                }
            }
        }
        T.check("между огнями темно (треть открытых клеток без света)", dark * 4 > open, dark + " из " + open);
        // свет не проходит сквозь стены: за стеной казарм у факела зала темно
        T.check("свет не сквозь стену", (w.lw[World.idx(37, 9)] & 0xFF) > 100 && (w.lw[World.idx(37, 5)] & 0xFF) < 60,
            (w.lw[World.idx(37, 9)] & 0xFF) + " / " + (w.lw[World.idx(37, 5)] & 0xFF));
    }

    static void route() {
        String f1 = SelfCheck.world();
        Sim s = SelfCheck.lastWorld;
        T.check("маршрут: зажжены светцы у ворот и в кузне", s.litMask == 3);
        T.check("маршрут: решётка и засов открыты изнутри", s.w.gateOpen[0] && s.w.gateOpen[1]);
        T.check("маршрут: одна гибель, искры подобраны", s.deaths == 1 && !s.dropOn && s.lost == 0);
        T.check("маршрут: две ступени куплены (60 + 88 искр)", s.lv[0] == 1 && s.lv[2] == 1 && s.sparks == 640 - 148);
        T.check("маршрут: ни одна точка не пропущена (не застрял)", stuckFree(), "");
        T.check("маршрут повторяется бит в бит", f1.equals(SelfCheck.world()), f1);
    }

    static boolean stuckFree() {
        int[] m = SelfCheck.milestones;
        int[] r = SelfCheck.ROUTE;
        for (int k = 0; k < m.length; k++) {
            if (r[k * 3] == SelfCheck.GO) {
                int x = r[k * 3 + 1] * 128, z = r[k * 3 + 2] * 128;
                if (Math.abs(SelfCheck.posX[k] - x) > 120 || Math.abs(SelfCheck.posZ[k] - z) > 120) {
                    return false;
                }
            }
        }
        return true;
    }
}
