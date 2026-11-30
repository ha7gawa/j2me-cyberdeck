package games.luchina;

import java.awt.image.BufferedImage;
import java.util.Hashtable;

import javax.microedition.lcdui.Canvas;

/**
 * Проверки режима «Башня Пепла»: старт с титула, волны врагов, выбор 1 из 3 даров, босс на 3-м
 * зале с модификатором, рекорд в отдельном ключе RMS (не портит сюжетное сохранение), снимки x3.
 */
public class TowerTest {
    public static void main(String[] args) {
        String dir = args.length > 0 ? args[0] : "png";
        Store.mem = new Hashtable();
        LuchinaGame g = T.game();

        // Сюжетное сохранение сначала запишем, чтобы проверить, что Башня его не портит
        Sim camp = new Sim();
        camp.sparks = 777;
        g.store.save(camp);

        // Запуск Башни с титула (на титуле с сохранением пункт 2 = «Башня Пепла»)
        g.title();
        T.tap(g, Canvas.KEY_NUM8);
        T.tap(g, Canvas.KEY_NUM8);
        T.tap(g, Canvas.KEY_NUM5);
        T.check("Башня запускается с титула", g.state == LuchinaGame.ST_PLAY && g.sim.tower && g.sim.towerFloor == 1
            && g.sim.towerAlive >= 2, "state=" + g.state + " floor=" + g.sim.towerFloor + " alive=" + g.sim.towerAlive);

        Sim s = g.sim;
        s.startTower(12345);
        s.step(0, Sim.K_LOCK);
        BufferedImage im1 = T.shot(g);
        T.save(im1, dir, "tower_01_hall1");
        T.check("снимок зала 1 не пуст", T.colors(im1, 0, 0, 128, 160) > 15);

        // Убьём все волны 1-го зала -> должен открыться выбор 1 из 3 даров (ST_BOON)
        int wavesCleared = 0;
        for (int guard = 0; guard < 5 && g.state == LuchinaGame.ST_PLAY; guard++) {
            for (int i = 0; i < s.nen; i++) {
                if (s.en[i].alive()) {
                    s.en[i].hp = 1;
                    s.en[i].x = s.pl.x + (s.pl.fx() * 200 >> 16);
                    s.en[i].z = s.pl.z + (s.pl.fz() * 200 >> 16);
                    s.en[i].y = s.pl.y;
                }
            }
            for (int k = 0; k < 25; k++) {
                g.held = Sim.K_ATK;
                g.tapped = k == 0 ? Sim.K_ATK : 0;
                g.tick();
            }
            g.held = 0;
            wavesCleared++;
            for (int k = 0; k < 40 && g.state == LuchinaGame.ST_PLAY && s.towerAlive == 0; k++) {
                g.tick();
            }
        }
        T.check("зал 1 состоит из 2 волн", wavesCleared == 2, "waves=" + wavesCleared);
        T.check("очистка зала открывает выбор дара (ST_BOON)", g.state == LuchinaGame.ST_BOON,
            "state=" + g.state + " alive=" + s.towerAlive);
        T.check("три разных дара", s.offer[0] != s.offer[1] && s.offer[1] != s.offer[2] && s.offer[0] != s.offer[2]);

        BufferedImage im2 = T.shot(g);
        T.save(im2, dir, "tower_02_boons");

        int chosen = s.offer[1];
        T.tap(g, Canvas.KEY_NUM8);
        T.tap(g, Canvas.KEY_NUM5);
        T.check("выбор дара переводит на зал 2 (сквозной поход) и применяет дар",
            g.state == LuchinaGame.ST_PLAY && s.towerFloor == 2 && s.boon[chosen] == 1 && s.towerAlive >= 2
                && s.towerHall == Sim.TH_ROUTE,
            "floor=" + s.towerFloor + " boon=" + s.boon[chosen] + " hall=" + s.towerHall);

        // Проверить все залы 1..12: ни один враг или босс не спавнится на крыше, колодце или стене!
        for (int fl = 1; fl <= 12; fl++) {
            s.towerNextHall = fl == 4 ? Sim.TH_ELITE : fl == 5 ? Sim.TH_ROUTE : fl == 7 ? Sim.TH_REST : Sim.TH_STD;
            s.startTowerFloor(fl);
            int baseH = s.pl.y;
            T.check("зал " + fl + " игрок на ровном полу", !s.w.blocked(s.pl.x, s.pl.z, baseH, Defs.RAD[Defs.PLAYER]));
            int live = 0;
            for (int i = 0; i < s.nen; i++) {
                Actor e = s.en[i];
                if (e.alive()) {
                    live++;
                    T.check("зал " + fl + " враг " + Defs.NAME[e.type] + " на одном уровне с игроком (не на крыше!)",
                        e.y == baseH && !s.w.blocked(e.x, e.z, baseH, Defs.RAD[e.type]),
                        "ey=" + e.y + " py=" + baseH + " cx=" + (e.x >> 8) + " cz=" + (e.z >> 8));
                }
            }
            T.check("зал " + fl + " есть враги", live == s.towerAlive && live >= 1, "live=" + live);
        }

        // Проверить 6-й зал: парный босс Стражи Кузни
        s.startTowerFloor(6);
        T.check("зал 6 - парный босс Стражи Кузни", s.towerBoss1 >= 0 && s.towerBoss2 >= 0
            && s.towerDualHp() > 400 && s.towerAlive == 2, "hp=" + s.towerDualHp());
        T.save(T.shot(g), dir, "tower_05_dualboss");

        // Проверить 9-й зал: Рудная Хозяйка
        s.startTowerFloor(9);
        T.check("зал 9 - Рудная Хозяйка на полу", s.bossActor() != null && s.bossActor().type == Defs.MISTRESS
            && s.bossActor().y == s.pl.y);

        // Проверить дар «Вторая искра» (спасает 1 раз от смертельного удара)
        s.boon[Sim.BN_REVIVE] = 1;
        s.debugHurt(5000);
        T.check("дар Вторая искра спасает от гибели", s.pl.alive() && s.pl.hp > 0 && s.boon[Sim.BN_REVIVE] == 0,
            "hp=" + s.pl.hp);

        // Проверить 3-й зал: босс Звонарь с модификатором и на полу двора (не на 7м крыше!)
        s.startTowerFloor(3);
        Actor b = s.bossActor();
        T.check("зал 3 - босс Звонарь на полу с модификатором", b != null && b.alive() && b.y == s.pl.y
            && s.towerMod >= 1 && s.towerMod <= 3 && s.towerAlive == 1,
            "mod=" + s.towerMod + " by=" + (b != null ? b.y : -1) + " py=" + s.pl.y);
        BufferedImage im3 = T.shot(g);
        T.save(im3, dir, "tower_03_boss");

        // Гибель в Башне: записывает рекорд в luchina_tower и НЕ трогает сюжетные искры 777
        s.debugHurt(99999);
        for (int k = 0; k < 60; k++) {
            g.tick();
        }
        T.check("гибель в Башне открывает экран гибели и сохраняет рекорд 3",
            g.state == LuchinaGame.ST_DEAD && g.store.towerBest == 3 && g.store.towerRuns == 1,
            "best=" + g.store.towerBest + " runs=" + g.store.towerRuns);
        BufferedImage im4 = T.shot(g);
        T.save(im4, dir, "tower_04_dead");

        Sim checkCamp = new Sim();
        T.check("сюжетное сохранение не пострадало (sparks == 777)", g.store.load(checkCamp) && checkCamp.sparks == 777,
            "sparks=" + checkCamp.sparks);

        T.done("luchina tower");
    }
}
