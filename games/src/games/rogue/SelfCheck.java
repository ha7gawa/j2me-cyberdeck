package games.rogue;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

import games.Crc;

/** Самопроверка «Подземелья»: новый поход и 60 шагов по кругу (ИИ, бой, случайность) - как на ПК. */
public final class SelfCheck {
    private SelfCheck() {
    }

    public static String fingerprint() {
        World w = World.newGame(4242);
        String a = Crc.of(w.toBytes());
        int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, -1}};
        for (int i = 0; i < 60; i++) {
            w.move(dirs[i % dirs.length][0], dirs[i % dirs.length][1]);
        }
        return a + " " + Crc.of(w.toBytes());
    }

    /**
     * Скорость: тот же поход после 60 шагов. n раз собирается кадр после хода (поле, сообщения,
     * строка состояния) и n кадров анимации (факелы, жар, эффекты) - в картинку через drawRGB, как
     * на экране. Плюс ход мира (зрение, карта расстояний, ИИ). Сохранения не трогает.
     * Ответ: мс на кадр и сколько раз за кадр вызван drawString (0 - всё из кэша масок).
     * К этому телефон добавляет ~12 мс на repaint+serviceRepaints.
     */
    public static String speed(int n) {
        RogueGame g = new RogueGame();
        g.init(null);
        World w = World.newGame(4242);
        int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, -1}};
        for (int i = 0; i < 60; i++) {
            w.move(dirs[i % dirs.length][0], dirs[i % dirs.length][1]);
        }
        int before = w.logTotal;
        w.evN = 0;
        w.move(1, 0);
        g.w = w;
        g.state = RogueGame.S_PLAY;
        g.msgUpdate(before);
        g.view.takeEvents(w, g.anim);
        Image im = Image.createImage(View.W, View.H);
        Graphics gr = im.getGraphics();
        // прогрев: маски надписей попадают в кэш
        g.compose();
        int ds0 = Txt.calls;
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            g.compose();
        }
        long full = System.currentTimeMillis() - t0;
        t0 = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            g.anim++;
            g.animFrame();
        }
        long an = System.currentTimeMillis() - t0;
        int ds = Txt.calls - ds0;
        t0 = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            gr.drawRGB(g.view.fb, 0, View.W, 0, 0, View.W, View.H, false);
        }
        long out = System.currentTimeMillis() - t0;
        World c = World.fromBytes(w.toBytes());
        c.hp = c.maxHp = 30000;
        t0 = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            c.endTurn();
        }
        long turn = System.currentTimeMillis() - t0;
        return "сборка кадра после хода " + ms(full, n) + " мс, кадр анимации " + ms(an, n) + " мс, вывод drawRGB "
            + ms(out, n) + " мс, drawString " + ds / (2 * n) + "/кадр, ход мира " + ms(turn, n) + " мс";
    }

    /** Миллисекунды на раз с одним знаком после запятой (без float). */
    private static String ms(long t, int n) {
        long v = t * 10 / n;
        return v / 10 + "," + v % 10;
    }
}
