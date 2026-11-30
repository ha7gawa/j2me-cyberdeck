package games.rpg;

import java.awt.image.BufferedImage;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Скорость и отпечатки: SelfCheck.speed (то же, что телефон покажет в самопроверке), отпечаток
 * повторяется, а в устоявшемся кадре карты, разговора, меню и боя нет ни одного drawString.
 */
public class RpgSpeedTest {
    /** Graphics подмены, считающий вызовы drawString. */
    static class CG extends Graphics {
        int ds;

        CG(BufferedImage b) {
            super(b);
        }

        public void drawString(String s, int x, int y, int a) {
            ds++;
            super.drawString(s, x, y, a);
        }
    }

    public static void main(String[] args) throws Exception {
        String fp = SelfCheck.fingerprint();
        System.out.println("  отпечаток: " + fp);
        Check.ok("отпечаток повторяется", fp.equals(SelfCheck.fingerprint()));
        String sp = SelfCheck.speed(20);
        System.out.println("  скорость: " + sp);
        Check.ok("самопроверка скорости отвечает", sp.startsWith("карта "));
        // устоявшиеся кадры: drawString не зовётся ни разу
        RpgGame g = new RpgGame();
        g.init(null);
        Engine e = g.e;
        e.newGame(1);
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        Party p = e.p;
        p.join(1);
        p.join(2);
        e.banner = 0;
        CG cg = new CG(new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB));
        int[] modes = {Engine.M_MAP, Engine.M_MENU, Engine.M_STATUS, Engine.M_ITEMS, Engine.M_TITLE};
        String[] names = {"карта", "меню", "герои", "предметы", "заставка"};
        for (int i = 0; i < modes.length; i++) {
            e.mode = modes[i];
            for (int k = 0; k < 3; k++) {
                g.paintTo(cg);
            }
            cg.ds = 0;
            for (int k = 0; k < 10; k++) {
                e.tick();
                g.paintTo(cg);
            }
            Check.eq(names[i] + ": drawString за 10 кадров", 0, cg.ds);
        }
        e.mode = Engine.M_MAP;
        p.x = 3;
        p.y = 4;
        p.dir = 1;
        e.interact();
        g.paintTo(cg);
        cg.ds = 0;
        for (int k = 0; k < 10; k++) {
            e.tick();
            g.paintTo(cg);
        }
        Check.eq("разговор: drawString за 10 кадров", 0, cg.ds);
        while (e.mode == Engine.M_TALK) {
            e.key(Engine.K_OK);
        }
        e.startBattle(new int[] {0, 1, 0}, true);
        e.flash = 0;
        g.paintTo(cg);
        cg.ds = 0;
        for (int k = 0; k < 10; k++) {
            e.tick();
            g.sub = k & 1;
            g.paintTo(cg);
        }
        Check.eq("бой, выбор приказа: drawString за 10 кадров", 0, cg.ds);
        e.bt.pick(Battle.C_ATTACK, 0, 0);
        e.bt.pick(Battle.C_ATTACK, 0, 1);
        e.bt.pick(Battle.C_ATTACK, 0, 2);
        e.battleAdvance();
        e.btWait = 0;
        g.paintTo(cg);
        cg.ds = 0;
        for (int k = 0; k < 12; k++) {
            e.btWait = k / 2;
            g.sub = k & 1;
            g.paintTo(cg);
        }
        Check.eq("бой, анимация удара: drawString за 12 кадров", 0, cg.ds);
        // текст в кэше не держит больше бюджета
        Check.ok("кэш надписей в пределах", Txt.BUDGET <= 30000);
        // картинка-буфер карты: клетки рисуются в буфер один раз
        MapView mv = new MapView();
        Image im = Image.createImage(128, 160);
        Graphics gr = im.getGraphics();
        mv.draw(gr, 0, 0, 0, 0);
        int first = mv.drawn;
        for (int k = 0; k <= 16; k++) {
            mv.draw(gr, 0, k, 0, 0);
        }
        Check.ok("буфер карты: 99 клеток сразу, при сдвиге на клетку - только новый столбец (" + first + ", +"
            + (mv.drawn - first) + ")", first == 99 && mv.drawn - first == 11);
        Check.done("RpgSpeedTest");
    }
}
