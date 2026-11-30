package games;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.List;
import javax.microedition.midlet.MIDlet;

/**
 * Сборник игр: меню, запуск игры, возврат. Каждая игра - отдельный пакет games.*,
 * класс создаётся по имени (Class.forName), чтобы недописанная игра не ломала остальные.
 */
public final class Main extends MIDlet implements CommandListener, GameHost {

    /** Название в меню, класс игры (конструктор с GameHost через init). */
    static final String[][] GAMES = {
        {"Цех: заводы и конвейеры", "games.factory.FactoryGame"},
        {"Недра: копать и строить", "games.blocks.BlocksGame"},
        {"Подземелье: рогалик", "games.rogue.RogueGame"},
        {"Сказ: пошаговое приключение", "games.rpg.RpgGame"},
        {"Твердь: остров из кубов", "games.voxel.VoxelGame"},
        {"Ралли: гравий и снег", "games.rally.RallyGame"},
        {"Неонград: ночные гонки", "games.neon.NeonGame"},
        {"Лучина: пепельный острог", "games.luchina.LuchinaGame"},
        {"Орбита: космосим 3D", "games.orbit.OrbitGame"},
        {"Схема: логика и MCU", "games.circuit.CircuitGame"},
    };

    private Display display;
    private List menu;
    private Game current;
    private final Command cExit = new Command("Выход", Command.EXIT, 1);
    private final Command cBack = new Command("Назад", Command.BACK, 1);

    protected void startApp() {
        if (display == null) {
            display = Display.getDisplay(this);
            Light.load();
            Prefs.load();
            Light.apply();
            menu = new List("Игры", List.IMPLICIT);
            for (int i = 0; i < GAMES.length; i++) {
                menu.append(GAMES[i][0], null);
            }
            menu.append("Самопроверка", null);
            menu.append("Об играх", null);
            menu.append(Prefs.summary(), null);
            menu.addCommand(cExit);
            menu.setCommandListener(this);
        }
        if (current == null) {
            display.setCurrent(menu);
        }
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
        if (current != null) {
            current.stop();
            current = null;
        }
        Light.restore();
    }

    public Display display() {
        return display;
    }

    public void exitGame() {
        if (current != null) {
            current.stop();
            current = null;
        }
        menu.set(GAMES.length + 2, Prefs.summary(), null);
        display.setCurrent(menu);
    }

    private void launch(int i) {
        try {
            Class c = Class.forName(GAMES[i][1]);
            Object o = c.newInstance();
            ((Init) o).init(this);
            current = (Game) o;
            display.setCurrent((Canvas) o);
            Light.apply();
            current.start();
        } catch (Throwable e) {
            Form f = new Form("Не запустилось");
            f.append(GAMES[i][0] + ":\n" + e);
            f.addCommand(cBack);
            f.setCommandListener(this);
            display.setCurrent(f);
        }
    }

    public void commandAction(Command c, Displayable d) {
        if (c == cExit) {
            destroyApp(true);
            notifyDestroyed();
        } else if (c == cBack) {
            display.setCurrent(menu);
        } else if (d == menu) {
            int i = menu.getSelectedIndex();
            if (i == GAMES.length + 2) {
                Prefs.show(display, menu, new Runnable() {
                    public void run() {
                        menu.set(GAMES.length + 2, Prefs.summary(), null);
                    }
                });
            } else if (i < GAMES.length) {
                launch(i);
            } else if (i == GAMES.length) {
                SelfTest t = new SelfTest("Games", getAppProperty("MIDlet-Version"), display, menu);
                try {
                    ((SelfTestSource) Class.forName("games.GameSelfTests").newInstance()).addTo(t);
                } catch (Throwable e) {
                    // без проверок игр - останутся общие
                }
                t.addBlitBench();
                t.addRms();
                t.addCardFile();
                t.start();
            } else {
                Form f = new Form("Об играх");
                f.append("Небольшие игры для Nokia 3109: фабрика с конвейерами (вид сверху, изометрия, 3D), "
                        + "мир из блоков, рогалик, пошаговое приключение, остров из кубов от первого лица, "
                        + "ралли, ночные гонки с физикой OBB, Лучина, 3D-космосим Орбита и головоломка логических схем. "
                        + "Всё рисуется кодом, без картинок. Игры сохраняются сами.");
                f.addCommand(cBack);
                f.setCommandListener(this);
                display.setCurrent(f);
            }
        }
    }

    /** Игра создаётся без аргументов (Class.newInstance), меню передаёт себя сюда. */
    public interface Init {
        void init(GameHost host);
    }
}
