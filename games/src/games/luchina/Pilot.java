package games.luchina;

/**
 * Бот-ходок для самопроверки и тестов: дерётся по правилам игрока (перекат под замах, отвод,
 * удар в окно восстановления, добивание, живица) и ходит по точкам. Решает только по тому, что
 * видно на экране (замах врага, расстояние), всё целыми числами - бой повторяется бит в бит.
 */
final class Pilot {
    /** Как защищаться: 0 - перекатом, 1 - отводом (#) там, где можно, 2 - блоком, 3 - никак (жадный). */
    int style;
    /** Точки маршрута (u) и номер текущей. */
    int[] route;
    int wp;
    private int prevHeld;
    private int blockHold;

    /** Клавиши этого шага: держит - в младших 16 битах, нажал - в старших. */
    int input(Sim s) {
        Actor p = s.pl;
        if (!p.alive()) {
            return 0;
        }
        int held = 0, tap = 0;
        Actor e = target(s);
        if (e != null && s.lock < 0 && (s.tick & 7) == 0) {
            tap |= Sim.K_LOCK;
        }
        if (e != null) {
            int dx = e.x - p.x, dz = e.z - p.z;
            int d = Mth.len(dx, dz);
            int wl = Defs.WL[s.weapon * Defs.WW + Defs.W_REACH];
            int left = e.state == Actor.S_WIND ? e.wind - e.t : 99;
            int reach = e.state == Actor.S_WIND ? Defs.at(e.atk, Defs.REACH) + Defs.at(e.atk, Defs.CIRC) : 0;
            int kind = e.state == Actor.S_WIND ? Defs.at(e.atk, Defs.KIND) : -1;
            boolean far = kind == Defs.K_PROJ || kind == Defs.K_WAVE || kind == Defs.K_LEAP;
            boolean threat = e.state == Actor.S_WIND && (far || d < reach + Defs.RAD[e.type] + 500);
            boolean red = e.state == Actor.S_WIND && (Defs.at(e.atk, Defs.FLAGS) & Defs.RED) != 0;
            if (blockHold > 0) {
                blockHold--;
                held |= Sim.K_BLOCK;
            }
            // защита: за 1-2 шага до удара
            if (threat && !p.busy() && style != 3) {
                if (kind == Defs.K_WAVE) {
                    // волна: перекат - когда кольцо подходит (ниже)
                    held |= 0;
                } else if (style == 1 && !red && left <= 2) {
                    held |= Sim.K_BLOCK;
                    if ((prevHeld & Sim.K_BLOCK) == 0) {
                        tap |= Sim.K_BLOCK;
                    }
                    blockHold = 6;
                } else if (style == 2 && !red && left <= 4) {
                    held |= Sim.K_BLOCK;
                    if ((prevHeld & Sim.K_BLOCK) == 0) {
                        tap |= Sim.K_BLOCK;
                    }
                    blockHold = 10;
                } else if (left <= 2 && p.st16 > 0) {
                    tap |= Sim.K_ROLL;
                    held |= Sim.K_LEFT;     // вбок от удара
                }
            }
            if (s.ringOn && !p.busy() && Mth.abs(Mth.len(p.x - s.ringX, p.z - s.ringZ) - s.ringR) < 330
                    && s.ringR < Mth.len(p.x - s.ringX, p.z - s.ringZ)) {
                tap |= Sim.K_ROLL;
                held |= Sim.K_UP;
            }
            if ((held & Sim.K_BLOCK) == 0 && (tap & Sim.K_ROLL) == 0 && !p.busy()) {
                boolean open = e.state == Actor.S_REC || e.state == Actor.S_OPEN || e.state == Actor.S_STAGGER
                    || e.state == Actor.S_FLINCH || e.state == Actor.S_IDLE && e.cool > 6 || e.state == Actor.S_VICTIM;
                int cost = Defs.WL[s.weapon * Defs.WW + Defs.W_ST] << 4;
                if (p.hp * 10 < p.hpMax * 4 && s.flasks > 0 && (d > 700 || e.state == Actor.S_REC) && !threat) {
                    tap |= Sim.K_HEAL;
                } else if (s.crit != 0) {
                    tap |= Sim.K_ATK;
                } else if (open && d < wl + Defs.RAD[e.type] + 40 && p.st16 >= cost && !threat) {
                    tap |= Sim.K_ATK;
                } else if (e.type == Defs.SHIELD && (e.state == Actor.S_IDLE || e.state == Actor.S_MOVE)
                        && d < wl + Defs.RAD[e.type] + 40 && p.st16 >= cost * 2 && !threat) {
                    tap |= Sim.K_HEAVY;     // щит пробивает только тяжёлый
                } else if (style == 3 && d < wl + Defs.RAD[e.type] + 40 && p.st16 >= cost) {
                    tap |= Sim.K_ATK;       // жадный: бьёт, когда может
                } else if (d > wl + Defs.RAD[e.type] - 40 && !threat) {
                    held |= Sim.K_UP;
                } else if (p.st16 < cost && d < 600) {
                    held |= Sim.K_DOWN;     // отойти и отдышаться
                }
            }
        } else if (route != null && wp < route.length / 2) {
            held |= walk(s, route[wp * 2], route[wp * 2 + 1]);
            if (held == 0) {
                wp++;
            }
        }
        prevHeld = held;
        return held | tap << 16;
    }

    /** Ближайший живой враг, который дерётся (или цель захвата). */
    Actor target(Sim s) {
        if (s.lock >= 0 && s.en[s.lock].alive()) {
            return s.en[s.lock];
        }
        Actor best = null;
        int bd = 9 * 256;
        for (int i = 0; i < s.nen; i++) {
            Actor e = s.en[i];
            if (!e.alive() || e.ai != Actor.AI_FIGHT) {
                continue;
            }
            int d = Mth.abs(e.x - s.pl.x) + Mth.abs(e.z - s.pl.z);
            if (d < bd) {
                bd = d;
                best = e;
            }
        }
        return best;
    }

    /** Клавиши шага к точке (x, z) относительно камеры; 0 - дошёл. */
    static int walk(Sim s, int x, int z) {
        Actor p = s.pl;
        int dx = x - p.x, dz = z - p.z;
        if (Mth.abs(dx) < 70 && Mth.abs(dz) < 70) {
            return 0;
        }
        int a = Mth.dang(Mth.angle(dx, dz), s.camYaw);
        // ближайшее из 8 направлений
        int k = ((a + 65536 + 4096) & 0xFFFF) / 8192;
        return KEYS8[k & 7];
    }

    private static final int[] KEYS8 = {Sim.K_UP, Sim.K_UP | Sim.K_RIGHT, Sim.K_RIGHT, Sim.K_DOWN | Sim.K_RIGHT,
        Sim.K_DOWN, Sim.K_DOWN | Sim.K_LEFT, Sim.K_LEFT, Sim.K_UP | Sim.K_LEFT};
}
