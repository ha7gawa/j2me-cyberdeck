package games.luchina;

/**
 * Гибель и искры: искры остаются там, где пал; дошёл - вернул; погиб раньше - сгорели; гибель
 * без искр сжигает прежние; подъём у последнего светца; враги встают, побеждённый хозяин - нет;
 * отдых у светца лечит, наполняет живицу и сохраняет.
 */
public class DeathTest {
    static Sim at(int x2, int z2) {
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        s.pl.x = x2 * 128;
        s.pl.z = z2 * 128;
        s.pl.y = s.w.floorAt(s.pl.x, s.pl.z);
        s.step(0, 0);
        return s;
    }

    static void dieNow(Sim s) {
        s.debugHurt(100000);
        int ev = 0;
        for (int i = 0; i < 60; i++) {
            s.step(0, 0);
            ev |= s.events;
            s.events = 0;
        }
        T.check("гибель: через 2 с событие экрана гибели", (ev & Sim.EV_DIED) != 0);
    }

    public static void main(String[] a) {
        // первая гибель с искрами
        Sim s = at(24, 40);
        s.sparks = 300;
        int dx = s.pl.x, dz = s.pl.z;
        dieNow(s);
        T.check("искры (300) лежат там, где пал", s.dropOn && s.dropAmt == 300 && s.dropX == dx && s.dropZ == dz
            && s.sparks == 0);
        s.revive();
        T.check("подъём у последнего светца (у ворот), здоровье и живица полные", s.pl.alive()
            && s.pl.hp == s.pl.hpMax && s.flasks == s.flasksMax && Mth.abs(s.pl.x - (World.REST_X[0] * 256 + 128)) < 300);
        // дойти - вернуть
        s.pl.x = dx + 600;
        s.pl.z = dz;
        s.camYaw = 49152;
        for (int i = 0; i < 40 && s.dropOn; i++) {
            s.step(Sim.K_UP, 0);
        }
        T.check("дошёл до места гибели - искры вернулись", !s.dropOn && s.sparks == 300 && s.msg != null
            && s.msg.startsWith("Искры вернулись"));
        // погиб раньше, чем дошёл - прежние сгорели
        s.sparks = 120;
        dieNow(s);
        s.revive();
        s.sparks = 55;
        s.pl.x = 12 * 256;
        s.pl.z = 20 * 256;
        s.pl.y = 0;
        dieNow(s);
        T.check("вторая гибель до возврата: прежние 120 сгорели, на новом месте 55", s.lost == 120 && s.dropOn
            && s.dropAmt == 55 && s.dropX == 12 * 256);
        // гибель без искр - прежние тоже сгорают
        s.revive();
        dieNow(s);
        T.check("гибель без искр: прежние сгорели, новых нет", !s.dropOn && s.lost == 55);
        T.check("счётчик гибелей", s.deaths == 4, "" + s.deaths);
        // враги встают при гибели, побеждённый хозяин - нет
        s = new Sim();
        Actor e = s.en[0];
        e.hp = 0;
        e.set(Actor.S_DEAD);
        s.bossDead = 1;
        s.resetEnemies();
        s.revive();
        T.check("после гибели враги снова на местах", e.alive() && e.hp == e.hpMax && e.x == e.homeX);
        T.check("побеждённый Звонарь не встаёт", !s.en[s.bossIdx[0]].alive());
        // гибель в бою с хозяином арены: он снова цел и ждёт
        s = SelfCheck.boss(0);
        Actor b = s.bossActor();
        T.check("вошёл в завесу - бой", s.boss == 0 && b.ai == Actor.AI_FIGHT);
        b.hp = 300;
        b.phase = 1;
        dieNow(s);
        s.revive();
        T.check("гибель в бою: Звонарь снова цел, ждёт, фаза сначала", s.boss == -1 && b.hp == b.hpMax
            && b.phase == 0 && b.ai == Actor.AI_IDLE);
        T.check("завеса снова горит - войти заново можно", s.w.fogOn[0]);
        // отдых у светца
        s = at(11, 7);
        s.flasks = 0;
        s.pl.hp = 10;
        s.en[0].hp = 0;
        s.en[0].set(Actor.S_DEAD);
        s.peace = false;
        T.check("у светца подсказка «зажечь»", s.prompt == Sim.P_LIGHT);
        s.step(Sim.K_ATK, Sim.K_ATK);
        T.check("отдых: светец зажжён, здоровье и живица полные, сохранение, меню", s.litMask == 1
            && s.pl.hp == s.pl.hpMax && s.flasks == s.flasksMax && (s.events & (Sim.EV_REST | Sim.EV_SAVE))
            == (Sim.EV_REST | Sim.EV_SAVE));
        T.check("отдых: враги встали", s.en[0].alive());
        s.events = 0;
        s.step(0, 0);
        T.check("второй раз - «отдохнуть»", s.prompt == Sim.P_REST);
        // рядом враг в бою - не до отдыха
        Actor f = s.en[2];
        f.x = s.pl.x + 600;
        f.z = s.pl.z;
        f.ai = Actor.AI_FIGHT;
        s.step(Sim.K_ATK, Sim.K_ATK);
        T.check("рядом враг в бою - отдыха нет", (s.events & Sim.EV_REST) == 0 && "Не до отдыха: рядом враг".equals(s.msg));
        // развитие у светца
        s = new Sim();
        s.sparks = 1000;
        int c0 = s.nextCost();
        T.check("уровень 0: цена 60 искр", c0 == 60);
        s.levelUp(0);
        s.levelUp(1);
        s.levelUp(2);
        T.check("три ступени: здоровье +14, выносливость +8, урон +7%", s.hpMax() == 134 && s.stMax() == 98
            && s.playerDmg(100) == 107 && s.sparks == 1000 - 60 - 88 - 122, s.sparks + "");
        s.sparks = 10;
        T.check("искр мало - ступени нет", !s.levelUp(0) && s.lv[0] == 1);
        s.flint = 1;
        T.check("кремень: тесак +1 (+12% урона)", s.sharpen(0) && s.playerDmg(100) == 119 && s.flint == 0);
        T.check("без кремня не заточить", !s.sharpen(0));
        T.check("не найденное оружие не взять", !s.equip(3));
        T.done("DeathTest");
    }
}
