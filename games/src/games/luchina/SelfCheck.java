package games.luchina;

import games.Crc;

/**
 * Самопроверка «Лучины»: бой, мир и картинка считаются только целыми числами, поэтому на телефоне
 * отпечатки должны совпасть с ПК бит в бит. Плюс скорость кадра.
 */
public final class SelfCheck {
    private SelfCheck() {
    }

    // ================= сцены =================

    /** Все обычные враги «спят» навсегда (для маршрута и поединков один на один). */
    static void calm(Sim s, int keep) {
        s.peace = true;
        for (int i = 0; i < s.nen; i++) {
            if (i == keep) {
                continue;
            }
            Actor e = s.en[i];
            e.set(Actor.S_DEAD);
            e.deadT = 1000;
            e.hp = 0;
        }
    }

    /** Номер первого врага вида type. */
    static int find(Sim s, int type) {
        for (int i = 0; i < s.nen; i++) {
            if (s.en[i].type == type) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Поединок во дворе: ходок в (10.5, 19.5) смотрит на север, враг вида type в 3 м перед ним,
     * все остальные спят.
     */
    static Sim duel(int type) {
        Sim s = new Sim();
        int k = find(s, type);
        calm(s, k);
        Actor e = s.en[k];
        e.homeX = e.x = 10 * 256 + 128;
        e.homeZ = e.z = 22 * 256 + 128;
        e.y = 0;
        e.hd = e.homeHd = 32768;
        e.ai = Actor.AI_FIGHT;
        e.cool = 10;
        Actor p = s.pl;
        p.x = 10 * 256 + 128;
        p.z = 19 * 256 + 128;
        p.y = 0;
        p.hd = 0;
        s.camYaw = 0;
        s.snapCamera();
        return s;
    }

    /** Арена хозяина b (0 - Звонарь, 1 - Хозяйка): ходок у завесы, входит, обычные враги спят. */
    static Sim boss(int b) {
        Sim s = new Sim();
        calm(s, s.bossIdx[b]);
        if (b == 1) {
            s.bossDead = 1;
            s.w.fogOn[0] = false;
            s.w.gateOpen[2] = true;
            s.w.applyDynamic();
        }
        Actor p = s.pl;
        int cx = (World.FOG[b * 6] + World.FOG[b * 6 + 2]) * 128 + 128;
        int cz = (World.FOG[b * 6 + 1] + World.FOG[b * 6 + 3]) * 128 + 128;
        p.x = cx - World.FOG[b * 6 + 4] * 300;
        p.z = cz - World.FOG[b * 6 + 5] * 300;
        p.y = s.w.floorAt(p.x, p.z);
        p.hd = Mth.angle(World.FOG[b * 6 + 4], World.FOG[b * 6 + 5]);
        s.camYaw = p.hd;
        s.snapCamera();
        s.step(0, 0);
        s.step(Sim.K_ATK, Sim.K_ATK);     // шагнуть в завесу
        s.step(0, 0);
        return s;
    }

    /** n шагов с ботом; отпечаток состояния каждые every шагов. */
    static int run(Sim s, Pilot pi, int n, int every, int crc) {
        for (int i = 0; i < n; i++) {
            int in = pi.input(s);
            s.step(in & 0xFFFF, in >>> 16);
            s.events = 0;
            if (every > 0 && i % every == every - 1) {
                crc = crc(crc, s);
            }
        }
        return crc;
    }

    static int crc(int c, Sim s) {
        int[] st = s.state();
        return Crc.ints(c, st, 0, st.length);
    }

    /** Сильный ходок для боя с хозяином арены: ступени и кистень +3. */
    static void strong(Sim s) {
        s.lv[0] = 12;
        s.lv[1] = 12;
        s.lv[2] = 14;
        s.weapons = 15;
        s.weapon = 0;
        s.upg[0] = 3;
        s.flasksMax = 5;
        s.flasks = 5;
        s.pl.hpMax = s.hpMax();
        s.pl.hp = s.pl.hpMax;
        s.pl.stMax16 = s.stMax() << 4;
        s.pl.st16 = s.pl.stMax16;
    }

    /** Бой с хозяином арены до победы (или гибели, или max шагов); вернуть шагов. */
    static int bossFight(Sim s, Pilot pi, int max) {
        Actor b = s.bossActor();
        int i = 0;
        for (; i < max && b != null && b.alive() && s.pl.alive(); i++) {
            int in = pi.input(s);
            s.step(in & 0xFFFF, in >>> 16);
            s.events = 0;
        }
        return i;
    }

    // ================= отпечатки =================

    /**
     * Бой: 400 шагов против пепельника (бот уходит перекатами), 400 - против щитника (бот
     * отводит удары), бой со Звонарём до победы (сильный ходок, перекаты).
     */
    public static String combat() {
        StringBuffer sb = new StringBuffer();
        Sim s = duel(Defs.ASH);
        Pilot p = new Pilot();
        int c = run(s, p, 400, 25, 0xFFFFFFFF);
        sb.append(Crc.text(c, 16 * s.state().length * 4)).append(' ');
        s = duel(Defs.SHIELD);
        p = new Pilot();
        p.style = 1;
        c = run(s, p, 400, 25, 0xFFFFFFFF);
        sb.append(Crc.text(c, 16 * s.state().length * 4)).append(' ');
        s = boss(0);
        strong(s);
        p = new Pilot();
        int n = bossFight(s, p, 6000);
        c = crc(0xFFFFFFFF, s);
        sb.append(Crc.text(c, s.state().length * 4)).append(' ').append(n);
        return sb.toString();
    }

    /** Маршрут: действие, клетка x2 (x, z в половинах метра). */
    static final int GO = 0, USE = 1, DIE = 2, REVIVE = 3, LEVEL = 4;
    static final int[] ROUTE = {
        // от первого светца: отдохнуть, на восток (мимо телеги), пролом, казармы, кузня - второй светец
        USE, 11, 7, GO, 16, 7, GO, 24, 9, GO, 55, 9, GO, 59, 9, GO, 71, 9, GO, 71, 15, GO, 72, 20, GO, 75, 26,
        GO, 78, 35, GO, 78, 39, GO, 78, 44, GO, 69, 45, USE, 69, 45,
        // к засову из коридора (заперто), назад, на галерею, уступ, вниз во двор
        GO, 66, 50, GO, 63, 50, GO, 56, 50, USE, 56, 50, GO, 63, 50, GO, 67, 50, GO, 78, 43, GO, 78, 38, GO, 78, 34,
        GO, 73, 25, GO, 72, 19, GO, 67, 17, GO, 64, 17, GO, 64, 19, GO, 64, 27, GO, 64, 34, GO, 58, 34, GO, 53, 34,
        GO, 50, 34, GO, 48, 34,
        // двор: ворот решётки, засов изнутри
        GO, 48, 27, GO, 29, 27, USE, 29, 27, GO, 34, 40, GO, 50, 50, USE, 50, 50,
        // гибель, светец в кузне, назад за искрами через открытый засов
        DIE, 0, 0, REVIVE, 0, 0, GO, 66, 50, GO, 63, 50, GO, 54, 50, GO, 49, 50, GO, 47, 50,
        // снова к светцу: отдых, уровень
        GO, 56, 50, GO, 63, 50, GO, 67, 50, GO, 69, 45, USE, 69, 45, LEVEL, 0, 0,
    };

    /** Последний прогон маршрута (для тестов): ходок и шаги, на которых случились события. */
    static Sim lastWorld;
    static int[] milestones = new int[ROUTE.length / 3];
    static int[] posX = new int[ROUTE.length / 3], posZ = new int[ROUTE.length / 3], posY = new int[ROUTE.length / 3];

    /**
     * Мир: маршрут по ROUTE ботом (ходьба по точкам с настоящими столкновениями): светцы, засов
     * с чужой стороны, спуск с уступа, решётка и засов изнутри, гибель, возврат искр, уровень.
     */
    public static String world() {
        Sim s = new Sim();
        calm(s, -1);
        s.autoCam = false;
        s.sparks = 640;
        int c = 0xFFFFFFFF;
        int k = 0;
        int guard = 0;
        int steps = ROUTE.length / 3;
        while (k < steps && guard < 20000) {
            int op = ROUTE[k * 3], x = ROUTE[k * 3 + 1] * 128, z = ROUTE[k * 3 + 2] * 128;
            guard++;
            if (op == GO) {
                int keys = Pilot.walk(s, x, z);
                if (keys == 0 || stuckAt(s, x, z)) {
                    milestones[k] = s.tick;
                    posX[k] = s.pl.x;
                    posZ[k] = s.pl.z;
                    posY[k] = s.pl.y;
                    k++;
                    c = crc(c, s);
                    continue;
                }
                s.step(keys, 0);
            } else if (op == USE) {
                s.step(0, 0);
                s.step(Sim.K_ATK, Sim.K_ATK);
                s.step(0, 0);
                for (int i = 0; i < 20; i++) {
                    s.step(0, 0);
                }
                milestones[k] = s.tick;
                posX[k] = s.pl.x;
                posZ[k] = s.pl.z;
                posY[k] = s.pl.y;
                k++;
                c = crc(c, s);
            } else if (op == DIE) {
                s.debugHurt(100000);
                for (int i = 0; i < 60; i++) {
                    s.step(0, 0);
                }
                milestones[k] = s.tick;
                posX[k] = s.pl.x;
                posZ[k] = s.pl.z;
                posY[k] = s.pl.y;
                k++;
                c = crc(c, s);
            } else if (op == REVIVE) {
                s.revive();
                s.step(0, 0);
                milestones[k] = s.tick;
                posX[k] = s.pl.x;
                posZ[k] = s.pl.z;
                posY[k] = s.pl.y;
                k++;
                c = crc(c, s);
            } else {
                s.levelUp(0);
                s.levelUp(2);
                milestones[k] = s.tick;
                posX[k] = s.pl.x;
                posZ[k] = s.pl.z;
                posY[k] = s.pl.y;
                k++;
                c = crc(c, s);
            }
            s.events = 0;
        }
        lastWorld = s;
        return Crc.text(c, steps * s.state().length * 4) + " " + s.tick + " " + k;
    }

    private static int stuckX, stuckZ, stuckN;

    /** Ходок упёрся (10 шагов на месте) - точку считать пройденной (её проверят тесты). */
    private static boolean stuckAt(Sim s, int x, int z) {
        if (s.pl.x == stuckX && s.pl.z == stuckZ) {
            stuckN++;
        } else {
            stuckN = 0;
            stuckX = s.pl.x;
            stuckZ = s.pl.z;
        }
        if (stuckN > 30 && s.pl.vy == 0) {
            stuckN = 0;
            return true;
        }
        return false;
    }

    // ================= картинка =================

    /** Сцена кадра k: 0 - первый светец, 1 - бой во дворе с захватом и замахом, 2 - рудный зал. */
    static Sim scene(int k) {
        if (k == 0) {
            Sim s = new Sim();
            calm(s, -1);
            for (int i = 0; i < 30; i++) {
                s.step(i < 12 ? Sim.K_UP : 0, 0);
            }
            return s;
        }
        if (k == 1) {
            Sim s = duel(Defs.ASH);
            s.step(0, Sim.K_LOCK);
            Actor e = s.en[s.lock >= 0 ? s.lock : 0];
            for (int i = 0; i < 300 && !(e.state == Actor.S_WIND && e.cue > 0); i++) {
                s.step(0, 0);
            }
            return s;
        }
        Sim s = boss(1);
        Pilot p = new Pilot();
        run(s, p, 90, 0, 0);
        return s;
    }

    /** Отпечатки трёх кадров 3D (без надписей - шрифты телефона и ПК разные). */
    public static String render() {
        StringBuffer sb = new StringBuffer();
        for (int k = 0; k < 3; k++) {
            Sim s = scene(k);
            Rend r = new Rend(s.w);
            r.render(s);
            if (k > 0) {
                sb.append(' ');
            }
            sb.append(r.crc());
        }
        return sb.toString();
    }

    /** Скорость: n кадров боя во дворе (шаг игры + 3D + полосы и надписи из кэша). */
    public static String speed(int n) {
        return speedMode(n, true);
    }

    /** Скорость в пиксельном режиме света (для сравнения с плавным 2D-Гуро). */
    public static String speedPixel(int n) {
        return speedMode(n, false);
    }

    /** Проверка залов 1..9 Башни Пепла: все враги и боссы на ровном полу, Звонарь/Стражи/Хозяйка живы. */
    public static String tower() throws Exception {
        Sim s = new Sim();
        s.startTower(12345);
        int totalEn = 0;
        for (int fl = 1; fl <= 9; fl++) {
            s.towerNextHall = fl == 2 ? Sim.TH_ROUTE : fl == 4 ? Sim.TH_ELITE : fl == 7 ? Sim.TH_REST : Sim.TH_STD;
            s.startTowerFloor(fl);
            int baseH = s.pl.y;
            if (s.w.blocked(s.pl.x, s.pl.z, baseH, Defs.RAD[Defs.PLAYER])) {
                throw new Exception("зал " + fl + ": игрок застрял");
            }
            int live = 0;
            for (int i = 0; i < s.nen; i++) {
                Actor e = s.en[i];
                if (e.alive()) {
                    live++;
                    if (e.y != baseH || s.w.blocked(e.x, e.z, baseH, Defs.RAD[e.type])) {
                        throw new Exception("зал " + fl + " враг " + Defs.NAME[e.type] + " y=" + e.y + " != " + baseH);
                    }
                }
            }
            if (live != s.towerAlive || live < 1) {
                throw new Exception("зал " + fl + ": live=" + live + " alive=" + s.towerAlive);
            }
            if (fl == 3 && (s.bossActor() == null || s.bossActor().type != Defs.BELLMAN || s.bossActor().y != baseH)) {
                throw new Exception("зал 3: Звонарь не на полу арены");
            }
            if (fl == 6 && (s.towerDualHp() <= 0 || live != 2)) {
                throw new Exception("зал 6: нет Стражей Кузни");
            }
            if (fl == 9 && (s.bossActor() == null || s.bossActor().type != Defs.MISTRESS || s.bossActor().y != baseH)) {
                throw new Exception("зал 9: Хозяйка не на полу арены");
            }
            totalEn += live;
        }
        return "9 залов OK (Звонарь/Стражи/Хозяйка, " + totalEn + " врагов на ровном полу)";
    }

    private static String speedMode(int n, boolean smooth) {
        Sim s = scene(1);
        Rend r = new Rend(s.w);
        r.smooth = smooth;
        Txt t = new Txt(r.fb);
        Ui u = new Ui(t, r);
        u.warm();
        Pilot p = new Pilot();
        long polys = 0, px = 0, cells = 0;
        r.render(s);
        u.hud(s);
        int[] pr = new int[4];
        r.prof = pr;
        int hudMs = 0, maxF = 0;
        System.gc();
        Runtime rt = Runtime.getRuntime();
        long m0 = rt.freeMemory();
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < n; k++) {
            long fk = System.currentTimeMillis();
            int in = p.input(s);
            s.step(in & 0xFFFF, in >>> 16);
            s.events = 0;
            r.render(s);
            long th = System.currentTimeMillis();
            u.hud(s);
            hudMs += (int) (System.currentTimeMillis() - th);
            int fd = (int) (System.currentTimeMillis() - fk);
            if (fd > maxF) {
                maxF = fd;
            }
            polys += r.polys;
            px += r.pixels;
            cells += r.cells;
        }
        long dt = System.currentTimeMillis() - t0;
        long dMem = m0 - rt.freeMemory();
        r.prof = null;
        return (dt / n) + " мс/кадр (пик " + maxF + "; фон " + (pr[0] / n) + "/луч " + (pr[1] / n) + "/мир "
            + (pr[2] / n) + "/fx " + (pr[3] / n) + "/hud " + (hudMs / n) + "), " + (polys / n) + " мн., "
            + (px / n) + " пикс., " + (cells / n) + " кл., dMem " + (dMem > 0 ? dMem : 0) + "Б";
    }
}
