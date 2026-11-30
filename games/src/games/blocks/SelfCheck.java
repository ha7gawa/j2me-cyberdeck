package games.blocks;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

import games.Crc;

/** Самопроверка «Недр»: мир 256x64 по зерну - те же клетки, что на ПК; скорость кадра. */
public final class SelfCheck {
    private SelfCheck() {
    }

    public static String fingerprint() {
        World w = Gen.make(3109);
        return Crc.of(w.t);
    }

    /**
     * Скорость: n кадров ходьбы по поверхности (шаг логики + полный кадр в картинку) и n кадров
     * меню крафта с листанием. В ответе - мс на кадр без показа на экран (repaint ещё ~12 мс),
     * сколько клеток буфера перерисовано за кадр и сколько настоящих drawString за кадр
     * (после прогрева должно быть 0: надписи - из кэша картинок).
     */
    public static String speed(int n) {
        BlocksGame g = new BlocksGame();
        Play p = new Play(Gen.make(3109));
        g.setup(p);
        p.time = Play.DAY * 20 / 100;
        int[] ids = {Blocks.DIRT, Blocks.STONE, Blocks.TORCH, Blocks.PLANKS, Blocks.LADDER, Blocks.GLASS, Blocks.BRICK};
        for (int i = 0; i < ids.length; i++) {
            p.give(ids[i], 12 + i * 7);
        }
        p.give(Blocks.PICK_STONE, 1);
        Image im = Image.createImage(View.SW, View.SH);
        Graphics gr = im.getGraphics();
        for (int i = 0; i < 12; i++) {
            p.tick(Play.K_RIGHT);
            g.paint(gr);
        }
        int c0 = Txt.calls, k0 = g.view.tiles;
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            p.tick(i % 40 < 20 ? Play.K_RIGHT : Play.K_LEFT);
            g.paint(gr);
        }
        long dt = System.currentTimeMillis() - t0;
        int ds = Txt.calls - c0, tl = g.view.tiles - k0;
        g.screen = BlocksGame.S_CRAFT;
        for (int i = 0; i < Craft.R.length; i++) {
            g.craftSel = i;
            g.paint(gr);
        }
        int c1 = Txt.calls;
        long t1 = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            g.craftSel = (i >> 1) % Craft.R.length;
            g.paint(gr);
        }
        long dm = System.currentTimeMillis() - t1;
        int dsm = Txt.calls - c1;
        g.screen = BlocksGame.S_GAME;
        return d1(dt, n) + " мс/кадр игры (" + (tl / n) + " клеток), крафт " + d1(dm, n) + " мс; drawString/кадр "
            + d1(ds, n) + " и " + d1(dsm, n);
    }

    /** v/n с одним знаком после точки. */
    private static String d1(long v, int n) {
        long t = v * 10 / n;
        return (t / 10) + "." + (t % 10);
    }
}
