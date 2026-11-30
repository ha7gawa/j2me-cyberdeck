package games.luchina;

/**
 * Поведение врагов: замечают спереди и вблизи со спины, не видят сквозь стены, догоняют, копейщик
 * держит дистанцию укола, пращник отходит и стреляет, щитник прикрывается, у обрыва останавливаются,
 * уходят домой, если увести далеко, отскакивают от замаха и наказывают промах, не слипаются.
 */
public class AiTest {
    /** Один враг вида type в клетке (x, z) курсом hd, остальные спят; ходок в (px, pz). */
    static Sim one(int type, int x2, int z2, int hd, int px2, int pz2) {
        Sim s = new Sim();
        int k = SelfCheck.find(s, type);
        SelfCheck.calm(s, k);
        Actor e = s.en[k];
        e.homeX = e.x = x2 * 128;
        e.homeZ = e.z = z2 * 128;
        e.y = s.w.floorAt(e.x, e.z);
        e.hd = e.homeHd = hd;
        e.ai = Actor.AI_IDLE;
        s.pl.x = px2 * 128;
        s.pl.z = pz2 * 128;
        s.pl.y = s.w.floorAt(s.pl.x, s.pl.z);
        return s;
    }

    static Actor foe(Sim s) {
        for (int i = 0; i < s.nen; i++) {
            if (s.en[i].alive()) {
                return s.en[i];
            }
        }
        return null;
    }

    static int dist(Sim s, Actor e) {
        return Mth.len(e.x - s.pl.x, e.z - s.pl.z);
    }

    public static void main(String[] a) {
        // спереди замечает
        Sim s = one(Defs.ASH, 24, 50, 32768, 24, 40);
        Actor e = foe(s);
        T.walk(s, 0, 12);
        T.check("пепельник видит ходока спереди за 5 м", e.ai == Actor.AI_FIGHT);
        // спиной - не замечает издали, вблизи - замечает
        s = one(Defs.ASH, 24, 50, 0, 24, 40);
        e = foe(s);
        T.walk(s, 0, 30);
        T.check("спиной к ходоку за 5 м - не видит", e.ai == Actor.AI_IDLE);
        s.pl.z = 23 * 256;
        T.walk(s, 0, 12);
        T.check("подошёл со спины ближе 3 м - заметил", e.ai == Actor.AI_FIGHT);
        // сквозь избу не видит
        s = one(Defs.ASH, 47, 33, 49152, 35, 33);
        e = foe(s);
        T.walk(s, 0, 40);
        T.check("за избой (стена 3.5 м) в 6 м - не видит", e.ai == Actor.AI_IDLE);
        // догоняет и бьёт
        s = one(Defs.ASH, 24, 50, 32768, 24, 36);
        e = foe(s);
        int hp0 = s.pl.hp;
        int d0 = dist(s, e);
        T.walk(s, 0, 150);
        T.check("догнал и ударил", dist(s, e) < d0 - 400 && s.pl.hp < hp0, (dist(s, e) / 256.0) + " м, hp " + s.pl.hp);
        // копейщик держит дистанцию укола
        s = one(Defs.SPEAR, 24, 54, 32768, 24, 40);
        e = foe(s);
        e.ai = Actor.AI_FIGHT;
        s.pl.hp = 100000;
        int minD = 99999, sumD = 0, n = 0;
        for (int i = 0; i < 400; i++) {
            s.step(0, 0);
            if (i > 100) {
                minD = Math.min(minD, dist(s, e));
                sumD += dist(s, e);
                n++;
            }
        }
        T.check("копейщик стоит на длине копья (в среднем 1.6-3.2 м, не вплотную)", sumD / n > 400 && sumD / n < 820
            && minD > 250, "среднее " + (sumD / n / 256.0) + ", ближе всего " + (minD / 256.0));
        // пращник: отходит, если подойти, и бросает камни издали
        s = one(Defs.SLING, 24, 54, 32768, 24, 40);
        e = foe(s);
        e.ai = Actor.AI_FIGHT;
        s.pl.hp = 100000;
        boolean threw = false;
        for (int i = 0; i < 200; i++) {
            s.step(0, 0);
            for (int k = 0; k < Sim.MAXP; k++) {
                threw |= s.prLife[k] > 0;
            }
        }
        T.check("пращник бросает камни с 7 м", threw && s.pl.hp < 100000, "hp " + s.pl.hp);
        s.pl.x = e.x;
        s.pl.z = e.z - 400;
        int dd0 = dist(s, e);
        T.walk(s, 0, 40);
        T.check("пращник отходит, когда ходок рядом", dist(s, e) > dd0 + 100, dd0 / 256.0 + " -> " + dist(s, e) / 256.0);
        // щитник: спереди прикрыт
        s = one(Defs.SHIELD, 24, 44, 32768, 24, 41);
        e = foe(s);
        e.ai = Actor.AI_FIGHT;
        e.cool = 200;
        s.noAi = true;
        s.pl.hd = 0;
        s.step(Sim.K_ATK, Sim.K_ATK);
        T.walk(s, 0, 15);
        T.check("щитник спереди: лёгкий удар в щит", e.hp == e.hpMax);
        s.noAi = false;
        // у обрыва: стрелок на галерее не спрыгивает за ходоком
        s = one(Defs.SLING, 63, 31, 16384, 70, 31);
        e = foe(s);
        int y0 = e.y;
        e.ai = Actor.AI_FIGHT;
        s.pl.hp = 100000;
        T.walk(s, 0, 300);
        T.check("пращник на галерее (2.5 м) не сходит с края", e.y == y0 && y0 == 640, "y " + e.y / 256.0);
        // увели далеко - уходит домой и лечится
        s = one(Defs.ASH, 13, 52, 16384, 15, 52);
        e = foe(s);
        e.ai = Actor.AI_FIGHT;
        e.hp = 20;
        e.x = e.homeX + 17 * 256;
        T.walk(s, 0, 2);
        T.check("дальше 16 м от дома - уходит", e.ai == Actor.AI_RETURN);
        s.pl.x = 5 * 256;
        s.pl.z = 3 * 256;
        T.walk(s, 0, 900);
        T.check("вернулся домой здоровым и спокойным", e.ai == Actor.AI_IDLE && e.hp == e.hpMax
            && Mth.abs(e.x - e.homeX) < 60, "ai " + e.ai + " hp " + e.hp + " dx " + (e.x - e.homeX));
        // отскок от замаха и наказание промаха - видно за серию
        int hops = 0, punish = 0;
        for (int r = 0; r < 40; r++) {
            s = one(Defs.ASH, 24, 44, 32768, 24, 40);
            e = foe(s);
            e.ai = Actor.AI_FIGHT;
            e.cool = 30;
            s.rng = 1234 + r * 7919;
            s.pl.hd = 0;
            s.step(Sim.K_ATK, Sim.K_ATK);
            boolean hop = false;
            for (int i = 0; i < 40; i++) {
                s.step(0, 0);
                hop |= e.state == Actor.S_HOP;
                if (s.pl.state == Actor.S_REC && e.state == Actor.S_WIND && !hop) {
                    punish++;
                    break;
                }
            }
            hops += hop ? 1 : 0;
        }
        T.check("на замах ходока рядом пепельник иногда отскакивает (15%)", hops >= 2 && hops <= 14, hops + " из 40");
        T.check("промах рядом враг наказывает ударом", punish >= 8, punish + " из 40");
        // двое не слипаются
        s = new Sim();
        int k1 = SelfCheck.find(s, Defs.ASH);
        SelfCheck.calm(s, k1);
        Actor a1 = s.en[k1];
        Actor a2 = s.en[SelfCheck.find(s, Defs.SPEAR)];
        a2.set(Actor.S_IDLE);
        a2.hp = a2.hpMax;
        a1.homeX = a1.x = 12 * 256;
        a1.homeZ = a1.z = 20 * 256;
        a2.homeX = a2.x = 12 * 256 + 30;
        a2.homeZ = a2.z = 20 * 256 + 20;
        a1.y = a2.y = 0;
        s.pl.x = 20 * 256;
        s.pl.z = 30 * 256;
        T.walk(s, 0, 20);
        T.check("двое в одной точке расходятся", Mth.len(a1.x - a2.x, a1.z - a2.z) >= Defs.RAD[1] + Defs.RAD[3] - 8);
        // шмыга бросается: укус с рывком
        s = one(Defs.CRAWL, 24, 44, 32768, 24, 40);
        e = foe(s);
        e.ai = Actor.AI_FIGHT;
        e.cool = 0;
        int z0 = e.z;
        int moved = 0;
        for (int i = 0; i < 60; i++) {
            int zz = e.z;
            s.step(0, 0);
            if (e.state == Actor.S_ACT) {
                moved += zz - e.z;
            }
        }
        T.check("шмыга кусает с рывком вперёд", moved > 60, moved + " u");
        T.check("шмыга подошла", z0 - e.z > 100);
        T.done("AiTest");
    }
}
