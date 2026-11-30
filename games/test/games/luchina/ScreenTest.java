package games.luchina;

import java.awt.image.BufferedImage;

import javax.microedition.lcdui.Canvas;

/**
 * Снимки экрана настоящей игры (128x160, цвета RGB565): титул, крепость, бой с захватом и замахом,
 * перекат, светец с уровнем, бой с хозяином арены, гибель и искры, короткий путь, справка.
 */
public class ScreenTest {
    static String dir;

    static void snap(LuchinaGame g, String name, String what) {
        BufferedImage im = T.shot(g);
        T.save(im, dir, name);
        int c = T.colors(im, 0, 0, 128, 160);
        T.check("снимок " + name + ": " + what, c > (name.startsWith("help") || name.equals("status") ? 3 : 12),
            c + " цветов");
    }

    /** Ходок в точке (в половинах метра), курс и камера. */
    static void put(Sim s, int x2, int z2, int hd) {
        s.pl.x = x2 * 128;
        s.pl.z = z2 * 128;
        s.pl.y = s.w.floorAt(s.pl.x, s.pl.z);
        s.pl.hd = hd;
        s.pl.set(Actor.S_IDLE);
        s.camYaw = hd;
        s.snapCamera();
    }

    public static void main(String[] a) {
        dir = a.length > 0 ? a[0] : "png";
        LuchinaGame g = T.game();
        // титул (с показом)
        g.sim.tick = 140;
        snap(g, "title", "титул");
        // новая игра
        T.tap(g, -5);
        Sim s = g.sim;
        SelfCheck.calm(s, -1);
        // крепость: зал казарм с факелами
        put(s, 73, 31, 32768);
        s.region = World.R_BARRACKS;
        for (int i = 0; i < 6; i++) {
            s.step(Sim.K_UP, 0);
        }
        s.msgT = 0;
        g.ui.hud(s);
        snap(g, "fortress", "казармы");
        // бой: захват, замах с предупреждением
        g.sim = SelfCheck.scene(1);
        s = g.sim;
        g.state = LuchinaGame.ST_PLAY;
        snap(g, "combat", "бой: захват и замах");
        // перекат
        g.sim = SelfCheck.duel(Defs.SPEAR);
        s = g.sim;
        s.step(0, Sim.K_LOCK);
        Actor e = s.en[s.lock];
        for (int i = 0; i < 300 && !(e.state == Actor.S_WIND && e.wind - e.t < 4); i++) {
            s.step(0, 0);
        }
        s.step(Sim.K_ROLL | Sim.K_RIGHT, Sim.K_ROLL | Sim.K_RIGHT);
        for (int i = 0; i < 3; i++) {
            s.step(0, 0);
        }
        snap(g, "roll", "перекат под укол");
        // светец: отдых и уровень
        g.sim = new Sim();
        s = g.sim;
        SelfCheck.calm(s, -1);
        s.sparks = 420;
        put(s, 69, 45, 0);
        s.step(0, 0);
        s.step(Sim.K_ATK, Sim.K_ATK);
        g.state = LuchinaGame.ST_PLAY;
        g.tick();
        T.check("отдых открыл меню светца", g.state == LuchinaGame.ST_REST);
        T.tap(g, -5);
        T.check("«Раздуть пламя» - уровень", g.state == LuchinaGame.ST_LEVEL);
        T.tap(g, Canvas.KEY_NUM5);
        snap(g, "rest", "светец и уровень");
        // хозяин арены: Звонарь, вторая фаза, набат
        g.sim = SelfCheck.boss(0);
        s = g.sim;
        SelfCheck.strong(s);
        Actor b = s.bossActor();
        b.hp = b.hpMax / 2 + 20;
        Pilot p = new Pilot();
        for (int i = 0; i < 4000 && !(s.ringOn && s.ringR > 500); i++) {
            int in = p.input(s);
            s.step(in & 0xFFFF, in >>> 16);
            s.events = 0;
        }
        g.state = LuchinaGame.ST_PLAY;
        snap(g, "boss", "Звонарь бьёт в набат");
        // гибель: экран и искры на земле
        g.sim = new Sim();
        s = g.sim;
        SelfCheck.calm(s, -1);
        put(s, 30, 44, 0);
        s.sparks = 365;
        s.debugHurt(9999);
        g.state = LuchinaGame.ST_PLAY;
        for (int i = 0; i < 60; i++) {
            g.tick();
        }
        T.check("гибель - экран гибели", g.state == LuchinaGame.ST_DEAD);
        for (int i = 0; i < 40; i++) {
            g.tick();
        }
        snap(g, "death", "лучина погасла");
        T.tap(g, Canvas.KEY_NUM5);
        T.check("5 - снова у светца", g.state == LuchinaGame.ST_PLAY && s.pl.alive());
        put(s, 26, 39, 0);
        s.step(0, 0);
        snap(g, "drop", "искры ждут на месте гибели");
        // короткий путь: решётка ворот изнутри, у ворота
        g.sim = new Sim();
        s = g.sim;
        SelfCheck.calm(s, -1);
        put(s, 29, 28, 32768 - 9000);
        s.step(0, 0);
        snap(g, "shortcut", "решётка ворот изнутри и ворот");
        // справка
        g.state = LuchinaGame.ST_PLAY;
        g.press(-7);
        T.check("пауза", g.state == LuchinaGame.ST_PAUSE);
        for (int i = 0; i < 4; i++) {
            T.tap(g, Canvas.KEY_NUM8);
        }
        T.tap(g, Canvas.KEY_NUM5);
        T.check("справка", g.state == LuchinaGame.ST_HELP);
        snap(g, "help", "справка: управление");
        T.tap(g, Canvas.KEY_NUM6);
        snap(g, "help2", "справка: бой");
        // пауза и состояние
        T.tap(g, Canvas.KEY_NUM5);
        snap(g, "pause", "пауза");
        g.state = LuchinaGame.ST_PLAY;
        g.press(-6);
        snap(g, "status", "состояние");
        T.done("ScreenTest");
    }
}
