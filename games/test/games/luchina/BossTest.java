package games.luchina;

/**
 * Хозяева арен: завеса (не пройти, вход по 5, назад - только победив), бой ботом до конца с обеими
 * фазами (набат-волна у Звонаря, рудный град и прыжок у Хозяйки), после победы завеса гаснет,
 * решётка спуска поднимается, после второй - конец игры. Замахи хозяев читаемые (красные дольше).
 */
public class BossTest {
    public static void main(String[] a) {
        // завеса
        Sim s = new Sim();
        SelfCheck.calm(s, s.bossIdx[0]);
        s.pl.x = 15 * 256;
        s.pl.z = 33 * 256;
        s.pl.y = 0;
        s.camYaw = 0;
        for (int i = 0; i < 60; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("сквозь завесу не пройти", s.pl.z < 35 * 256, "z " + s.pl.z / 256.0);
        T.check("у завесы подсказка «шагнуть»", s.prompt == Sim.P_FOG);
        Actor b = s.en[s.bossIdx[0]];
        T.check("Звонарь ждёт, пока не войдёшь", b.ai == Actor.AI_IDLE);
        s.step(Sim.K_ATK, Sim.K_ATK);
        T.check("5 - внутри арены, бой начался", s.pl.z > 36 * 256 && s.boss == 0 && b.ai == Actor.AI_FIGHT);
        s.camYaw = 32768;
        for (int i = 0; i < 40; i++) {
            s.step(Sim.K_UP, 0);
            s.pl.hp = s.pl.hpMax;
        }
        T.check("назад через завесу не уйти", s.pl.z >= 36 * 256, "z " + s.pl.z / 256.0);
        // бой ботом: обе фазы
        for (int bi = 0; bi < 2; bi++) {
            for (int style = 0; style < 2; style++) {
                s = SelfCheck.boss(bi);
                SelfCheck.strong(s);
                b = s.bossActor();
                Pilot p = new Pilot();
                p.style = style;
                int phaseAt = -1, specials = 0, leaps = 0, rings = 0, shards = 0;
                int ev = 0;
                int i = 0;
                for (; i < 9000 && b.alive() && s.pl.alive(); i++) {
                    int in = p.input(s);
                    s.step(in & 0xFFFF, in >>> 16);
                    ev |= s.events;
                    s.events = 0;
                    if (b.phase == 1 && phaseAt < 0) {
                        phaseAt = i;
                    }
                    if (b.state == Actor.S_WIND && b.t == 1) {
                        if (b.atk == Defs.B1_RING) {
                            rings++;
                        } else if (b.atk == Defs.B2_SHARDS) {
                            shards++;
                        } else if (b.atk == Defs.B2_LEAP) {
                            leaps++;
                        }
                    }
                }
                String nm = Defs.NAME[b.type] + (style == 0 ? " (перекаты)" : " (отводы)");
                T.check(nm + ": побеждён за " + (i / 25) + " с", !b.alive() && s.pl.alive(), "hp ходока " + s.pl.hp);
                T.check(nm + ": вторая фаза с половины здоровья", phaseAt > 0);
                if (bi == 0) {
                    T.check(nm + ": во второй фазе бьёт в набат (волна)", rings >= 1, rings + " раз");
                    T.check(nm + ": после победы завеса погасла, решётка спуска поднялась", !s.w.fogOn[0]
                        && s.w.gateOpen[2] && (s.bossDead & 1) != 0);
                } else {
                    T.check(nm + ": прыгает и сыплет рудой", leaps >= 1 && shards >= 1, leaps + " прыжков, " + shards
                        + " градов");
                    T.check(nm + ": после победы - конец игры", (ev & Sim.EV_END) != 0 && (s.bossDead & 2) != 0);
                }
                specials += rings + shards;
                T.check(nm + ": бот получал удары или уходил от них", s.dodged + s.deflects > 5);
            }
        }
        // после победы завеса пропускает
        s = SelfCheck.boss(0);
        Actor bb = s.bossActor();
        T.walk(s, 0, 20);     // шагнул в завесу - доиграть шаг
        bb.hp = 1;
        s.pl.x = bb.x;
        s.pl.z = bb.z - 300;
        s.pl.hd = 0;
        s.noAi = true;
        s.step(Sim.K_ATK, Sim.K_ATK);
        T.walk(s, 0, 20);
        T.check("добит - событие сохранения, завеса прозрачна", !bb.alive() && !s.w.fogOn[0]);
        s.pl.x = 15 * 256;
        s.pl.z = 36 * 256 + 128;
        s.camYaw = 32768;
        s.noAi = false;
        for (int i = 0; i < 40; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("назад со звонницы свободно", s.pl.z < 34 * 256, "z " + s.pl.z / 256.0);
        // замахи: красные (только перекатом) - не короче 0.64 с
        int minRed = 99;
        for (int ai = Defs.B1_SLAM; ai <= Defs.B2_SHARDS; ai++) {
            if ((Defs.at(ai, Defs.FLAGS) & Defs.RED) != 0) {
                minRed = Math.min(minRed, Defs.at(ai, Defs.WIND));
            }
        }
        T.check("красные замахи хозяев >= 16 шагов (0.64 с)", minRed >= 16, minRed + "");
        T.done("BossTest");
    }
}
