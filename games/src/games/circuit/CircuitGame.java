package games.circuit;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

import games.Game;
import games.GameHost;
import games.Main;

/**
 * «Схема: логика и MCU» — инженерная головоломка цифровой электроники для Nokia 3109c (128x160).
 * MIDP 2.0 / CLDC 1.1, 0 float, 0 new в paint() и шаге симуляции.
 */
public final class CircuitGame extends Canvas implements Game, Main.Init, Runnable {

    // Экраны игры
    private static final int S_TITLE = 0;
    private static final int S_PLAY = 1;
    private static final int S_SCOPE = 2;
    private static final int S_MENU = 3;
    private static final int S_LEVELS = 4;
    private static final int S_HINT = 5;
    private static final int S_WIN = 6;
    private static final int S_HELP = 7;

    // Порядок инструментов при переборе клавишами 1 / 3
    private static final int[] TOOL_ORDER = {
        Circuit.T_WIRE,
        Circuit.T_CROSS,
        Circuit.T_NOT,
        Circuit.T_AND,
        Circuit.T_OR,
        Circuit.T_XOR,
        Circuit.T_NAND,
        Circuit.T_DFF,
        Circuit.T_VCC,
        Circuit.T_EMPTY
    };

    private static final String[] MENU_ITEMS = {
        "К плате",
        "Задание / Подсказка",
        "Проверить схему (#)",
        "Пуск / Пауза CLK",
        "Сброс такта (t=0)",
        "Выбор уровня",
        "Песочница",
        "Очистить плату",
        "Управление",
        "Сохранить и выйти"
    };

    private static final int SIM_STEP_MS = 450;
    private static final int FRAME_MS = 120;

    private GameHost host;
    private Renderer r;
    private Circuit circuit;
    private Progress progress;

    private int sw = 128;
    private int sh = 160;
    private int screen = S_TITLE;
    private int prevScreen = S_PLAY;
    private int titleSel;
    private int menuSel;
    private int levelSel;
    private int helpPage;
    private boolean showHint;
    private int lastEarned;

    // Состояние редактора платы
    private int cx = 2;
    private int cy = 3;
    private int toolIdx;
    private int bdir = Circuit.DIR_R;
    private boolean runningSim = true;

    // Тост-сообщения
    private String toast;
    private long toastEnd;

    // Повтор навигации
    private int heldAct;
    private long heldAt;
    private long repAt;

    // Поток цикла и экономия батареи
    private volatile boolean running;
    private boolean hidden;
    private boolean dirty = true;
    private int frame;
    private long t0;
    private long simNextAt;

    public CircuitGame() {
    }

    public void init(GameHost h) {
        host = h;
        setFullScreenMode(true);
        sw = getWidth();
        sh = getHeight();
        if (sw < 64) {
            sw = 128;
        }
        if (sh < 64) {
            sh = 160;
        }
        r = new Renderer();
        circuit = new Circuit();
        progress = new Progress();
        progress.load();
        openLevel(progress.currentLevel, false);
        screen = S_TITLE;
    }

    public void start() {
        running = true;
        new Thread(this).start();
    }

    public void stop() {
        running = false;
        synchronized (this) {
            notifyAll();
        }
        saveAll();
    }

    private void saveAll() {
        if (progress != null && circuit != null) {
            progress.storeBoard(circuit.level.id, circuit);
            progress.save();
        }
    }

    private void openLevel(int id, boolean showBrief) {
        if (id < 0 || id >= Levels.TOTAL) {
            id = 0;
        }
        // Сохранить текущую плату перед переключением
        if (circuit != null && progress != null) {
            progress.storeBoard(circuit.level.id, circuit);
        }
        progress.currentLevel = id;
        Levels.Level lv = Levels.ALL[id];
        circuit.loadLevel(lv, true);
        progress.restoreBoard(id, circuit);
        cx = 2;
        cy = lv.numIn > 0 ? lv.inRow[0] : (lv.numOut > 0 ? lv.outRow[0] : 3);
        runningSim = true;
        simNextAt = System.currentTimeMillis() + SIM_STEP_MS;
        toast = null;
        showHint = false;
        if (showBrief) {
            screen = S_HINT;
            prevScreen = S_PLAY;
        } else {
            screen = S_PLAY;
        }
    }

    private void say(String msg) {
        toast = msg;
        toastEnd = System.currentTimeMillis() + 1800;
        dirty = true;
    }

    public void run() {
        while (running) {
            long now = System.currentTimeMillis();
            boolean needPaint = false;
            int waitMs = -1;
            synchronized (this) {
                if (t0 == 0) {
                    t0 = now;
                }
                if (hidden) {
                    waitMs = -1;
                } else {
                    int nf = (int) ((now - t0) / FRAME_MS);
                    if (nf != frame) {
                        frame = nf;
                        if (screen == S_TITLE || screen == S_PLAY || screen == S_SCOPE) {
                            dirty = true;
                        }
                    }
                    if (toast != null && now >= toastEnd) {
                        toast = null;
                        dirty = true;
                    }
                    if (screen == S_PLAY && heldAct != 0) {
                        if (now - heldAt > 280 && now - repAt > 85) {
                            repAt = now;
                            moveCursor(heldAct);
                            dirty = true;
                        }
                    }
                    if ((screen == S_PLAY || screen == S_SCOPE) && runningSim) {
                        if (now >= simNextAt) {
                            circuit.stepTick();
                            simNextAt = now + SIM_STEP_MS;
                            dirty = true;
                        }
                    }
                    if (dirty) {
                        needPaint = true;
                        dirty = false;
                    }
                    if (screen == S_TITLE) {
                        waitMs = FRAME_MS;
                    } else if (screen == S_PLAY || screen == S_SCOPE) {
                        waitMs = heldAct != 0 ? 50 : FRAME_MS;
                    } else if (toast != null) {
                        long left = toastEnd - now;
                        waitMs = left > 10 ? (int) left : 10;
                    } else {
                        waitMs = -1;
                    }
                }
            }
            if (needPaint) {
                repaint();
                serviceRepaints();
            }
            synchronized (this) {
                if (!running) {
                    return;
                }
                if (dirty) {
                    continue;
                }
                try {
                    if (waitMs < 0) {
                        wait();
                    } else {
                        long left = waitMs - (System.currentTimeMillis() - now);
                        wait(left < 10 ? 10 : left);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    protected void hideNotify() {
        synchronized (this) {
            heldAct = 0;
            hidden = true;
            notifyAll();
        }
    }

    protected void showNotify() {
        synchronized (this) {
            hidden = false;
            dirty = true;
            notifyAll();
        }
    }

    protected void sizeChanged(int w, int h) {
        sw = w;
        sh = h;
        dirty = true;
    }

    protected void paint(Graphics g) {
        if (r == null || circuit == null) {
            return;
        }
        synchronized (this) {
            switch (screen) {
                case S_TITLE:
                    r.paintTitle(g, sw, sh, frame, progress, titleSel);
                    break;
                case S_PLAY:
                    r.paintBoardScreen(g, sw, sh, circuit, cx, cy, TOOL_ORDER[toolIdx], bdir,
                            runningSim, frame, toast);
                    break;
                case S_SCOPE:
                    r.paintFullScope(g, sw, sh, circuit, runningSim, frame, toast);
                    break;
                case S_MENU:
                    r.paintMenu(g, sw, sh, MENU_ITEMS, menuSel);
                    break;
                case S_LEVELS:
                    r.paintLevels(g, sw, sh, progress, levelSel);
                    break;
                case S_HINT:
                    r.paintHint(g, sw, sh, circuit.level, showHint);
                    break;
                case S_WIN:
                    r.paintWin(g, sw, sh, circuit.level, circuit.gateCount, circuit.wireCount, lastEarned);
                    break;
                case S_HELP:
                    r.paintHelp(g, sw, sh, helpPage);
                    break;
                default:
                    break;
            }
        }
    }

    // ==================== КЛАВИШИ ====================

    private int keyAction(int k) {
        switch (k) {
            case KEY_NUM2:
                return UP;
            case KEY_NUM8:
                return DOWN;
            case KEY_NUM4:
                return LEFT;
            case KEY_NUM6:
                return RIGHT;
            case KEY_NUM5:
                return FIRE;
            default:
                break;
        }
        if (k < 0 && k >= -5) {
            try {
                return getGameAction(k);
            } catch (Throwable e) {
                return 0;
            }
        }
        return 0;
    }

    protected void keyPressed(int k) {
        synchronized (this) {
            onKey(k);
            dirty = true;
            notifyAll();
        }
    }

    protected void keyReleased(int k) {
        synchronized (this) {
            heldAct = 0;
        }
    }

    protected void keyRepeated(int k) {
        // Повтор обрабатывается равномерно в run()
    }

    private void onKey(int k) {
        int act = keyAction(k);
        boolean leftSoft = (k == -6);
        boolean rightSoft = (k == -7);

        switch (screen) {
            case S_TITLE:
                onTitleKey(act, leftSoft, rightSoft);
                return;
            case S_PLAY:
                onPlayKey(k, act, leftSoft, rightSoft);
                return;
            case S_SCOPE:
                onScopeKey(k, act, leftSoft, rightSoft);
                return;
            case S_MENU:
                onMenuKey(act, leftSoft, rightSoft);
                return;
            case S_LEVELS:
                onLevelsKey(act, leftSoft, rightSoft);
                return;
            case S_HINT:
                onHintKey(act, leftSoft, rightSoft);
                return;
            case S_WIN:
                onWinKey(act, leftSoft, rightSoft);
                return;
            case S_HELP:
                onHelpKey(act, leftSoft, rightSoft);
                return;
            default:
                return;
        }
    }

    private void onTitleKey(int act, boolean leftSoft, boolean rightSoft) {
        if (act == UP) {
            titleSel = (titleSel + Renderer.TITLE_ITEMS.length - 1) % Renderer.TITLE_ITEMS.length;
        } else if (act == DOWN) {
            titleSel = (titleSel + 1) % Renderer.TITLE_ITEMS.length;
        } else if (rightSoft) {
            exitToHost();
        } else if (act == FIRE || leftSoft) {
            if (titleSel == 0) {
                openLevel(progress.currentLevel, !progress.hasBoard[progress.currentLevel]);
            } else if (titleSel == 1) {
                levelSel = progress.currentLevel;
                prevScreen = S_TITLE;
                screen = S_LEVELS;
            } else if (titleSel == 2) {
                openLevel(Levels.SANDBOX, false);
                say("Песочница: тумблеры слева");
            } else if (titleSel == 3) {
                helpPage = 0;
                prevScreen = S_TITLE;
                screen = S_HELP;
            } else {
                exitToHost();
            }
        }
    }

    private void onPlayKey(int k, int act, boolean leftSoft, boolean rightSoft) {
        if (leftSoft) {
            prevScreen = S_PLAY;
            menuSel = 0;
            screen = S_MENU;
            return;
        }
        if (rightSoft || k == KEY_NUM0) {
            screen = S_SCOPE;
            return;
        }
        if (act == UP || act == DOWN || act == LEFT || act == RIGHT) {
            moveCursor(act);
            heldAct = act;
            heldAt = System.currentTimeMillis();
            repAt = heldAt;
            return;
        }
        if (act == FIRE) {
            placeOrToggle();
            return;
        }
        if (k == KEY_NUM1) {
            toolIdx = (toolIdx + TOOL_ORDER.length - 1) % TOOL_ORDER.length;
            toast = null;
            return;
        }
        if (k == KEY_NUM3) {
            toolIdx = (toolIdx + 1) % TOOL_ORDER.length;
            toast = null;
            return;
        }
        if (k == KEY_NUM7) {
            if (cx >= 0) {
                int curType = circuit.type[cy * Circuit.W + cx];
                if (curType >= Circuit.T_VCC) {
                    circuit.rotateCell(cx, cy);
                    bdir = circuit.dir[cy * Circuit.W + cx];
                } else {
                    bdir = (bdir + 1) & 3;
                }
            } else {
                bdir = (bdir + 1) & 3;
            }
            return;
        }
        if (k == KEY_NUM9) {
            if (cx >= 0) {
                circuit.setCell(cx, cy, Circuit.T_EMPTY, bdir);
            }
            return;
        }
        if (k == KEY_STAR) {
            runningSim = false;
            circuit.stepTick();
            say("Шаг: такт " + circuit.tick);
            return;
        }
        if (k == KEY_POUND) {
            if (circuit.level.sandbox) {
                // В Песочнице # быстро перебирает комбинацию входов 000..111
                int v = (circuit.manualIn[0] & 1) | ((circuit.manualIn[1] & 1) << 1) | ((circuit.manualIn[2] & 1) << 2);
                v = (v + 1) & 7;
                circuit.manualIn[0] = (byte) (v & 1);
                circuit.manualIn[1] = (byte) ((v >> 1) & 1);
                circuit.manualIn[2] = (byte) ((v >> 2) & 1);
                circuit.inVal[0] = circuit.manualIn[0];
                circuit.inVal[1] = circuit.manualIn[1];
                circuit.inVal[2] = circuit.manualIn[2];
                circuit.propagate();
                say("Входы: " + circuit.manualIn[0] + circuit.manualIn[1] + circuit.manualIn[2]);
            } else {
                runLevelCheck();
            }
        }
    }

    private void moveCursor(int act) {
        if (act == LEFT) {
            if (cx > 0) {
                cx--;
            } else if (cx == 0 && circuit.level.sandbox) {
                // Переход на панель тумблеров слева в Песочнице
                cx = -1;
                cy = nearestInputRow(cy);
            }
        } else if (act == RIGHT) {
            if (cx < Circuit.W - 1) {
                cx++;
            }
        } else if (act == UP) {
            if (cx < 0) {
                cy = prevInputRow(cy);
            } else if (cy > 0) {
                cy--;
            }
        } else if (act == DOWN) {
            if (cx < 0) {
                cy = nextInputRow(cy);
            } else if (cy < Circuit.H - 1) {
                cy++;
            }
        }
    }

    private int nearestInputRow(int y) {
        int[] rows = circuit.level.inRow;
        int best = rows[0];
        int bd = 99;
        for (int i = 0; i < rows.length; i++) {
            int d = rows[i] - y;
            if (d < 0) {
                d = -d;
            }
            if (d < bd) {
                bd = d;
                best = rows[i];
            }
        }
        return best;
    }

    private int prevInputRow(int y) {
        int[] rows = circuit.level.inRow;
        for (int i = rows.length - 1; i >= 0; i--) {
            if (rows[i] < y) {
                return rows[i];
            }
        }
        return rows[rows.length - 1];
    }

    private int nextInputRow(int y) {
        int[] rows = circuit.level.inRow;
        for (int i = 0; i < rows.length; i++) {
            if (rows[i] > y) {
                return rows[i];
            }
        }
        return rows[0];
    }

    private void placeOrToggle() {
        if (cx < 0) {
            int p = circuit.inputPinAtRow(cy);
            if (p >= 0) {
                circuit.toggleManualIn(p);
            }
            return;
        }
        int tool = TOOL_ORDER[toolIdx];
        int idx = cy * Circuit.W + cx;
        int cur = circuit.type[idx];
        if (tool == Circuit.T_EMPTY) {
            circuit.setCell(cx, cy, Circuit.T_EMPTY, bdir);
        } else if (cur == tool && (tool == Circuit.T_WIRE || tool == Circuit.T_CROSS)) {
            // Повторное нажатие 5 на провод/мост снимает его (удобно одной кнопкой!)
            circuit.setCell(cx, cy, Circuit.T_EMPTY, bdir);
        } else if (cur == tool && tool >= Circuit.T_VCC) {
            // Повторное нажатие 5 на тот же вентиль поворачивает его на 90°!
            circuit.rotateCell(cx, cy);
            bdir = circuit.dir[idx];
        } else {
            circuit.setCell(cx, cy, tool, bdir);
        }
        if (circuit.hasShort) {
            say("КЗ на плате!");
        } else if (circuit.hasLoop) {
            say("Петля обратной связи!");
        }
    }

    private void onScopeKey(int k, int act, boolean leftSoft, boolean rightSoft) {
        if (leftSoft) {
            prevScreen = S_SCOPE;
            menuSel = 0;
            screen = S_MENU;
            return;
        }
        if (rightSoft || k == KEY_NUM0) {
            screen = S_PLAY;
            return;
        }
        if (act == FIRE) {
            runningSim = !runningSim;
            simNextAt = System.currentTimeMillis() + SIM_STEP_MS;
            say(runningSim ? "CLK: Пуск" : "CLK: Пауза");
            return;
        }
        if (k == KEY_STAR) {
            runningSim = false;
            circuit.stepTick();
            return;
        }
        if (k == KEY_POUND) {
            if (!circuit.level.sandbox) {
                runLevelCheck();
            } else {
                circuit.resetSim();
                say("Сброс тактов");
            }
            return;
        }
        // В Песочнице клавиши 1/2/3 — ручные тумблеры I0/I1/I2 прямо на осциллографе!
        if (circuit.level.sandbox) {
            if (k == KEY_NUM1) {
                circuit.toggleManualIn(0);
            } else if (k == KEY_NUM2) {
                circuit.toggleManualIn(1);
            } else if (k == KEY_NUM3) {
                circuit.toggleManualIn(2);
            }
        }
    }

    private void runLevelCheck() {
        runningSim = false;
        boolean ok = circuit.runTest();
        if (ok) {
            lastEarned = progress.recordWin(circuit.level.id, circuit.gateCount, circuit.wireCount);
            saveAll();
            screen = S_WIN;
        } else if (circuit.hasShort) {
            say("Ошибка: КЗ на такте " + circuit.failTick);
        } else if (circuit.hasLoop) {
            say("Ошибка: цикл на такте " + circuit.failTick);
        } else {
            say("Расхождение: такт " + circuit.failTick);
        }
    }

    private void onMenuKey(int act, boolean leftSoft, boolean rightSoft) {
        if (act == UP) {
            menuSel = (menuSel + MENU_ITEMS.length - 1) % MENU_ITEMS.length;
        } else if (act == DOWN) {
            menuSel = (menuSel + 1) % MENU_ITEMS.length;
        } else if (rightSoft) {
            screen = prevScreen;
        } else if (act == FIRE || leftSoft) {
            switch (menuSel) {
                case 0:
                    screen = prevScreen;
                    break;
                case 1:
                    showHint = false;
                    screen = S_HINT;
                    break;
                case 2:
                    screen = S_PLAY;
                    runLevelCheck();
                    break;
                case 3:
                    runningSim = !runningSim;
                    simNextAt = System.currentTimeMillis() + SIM_STEP_MS;
                    screen = prevScreen;
                    say(runningSim ? "CLK: Пуск" : "CLK: Пауза");
                    break;
                case 4:
                    circuit.resetSim();
                    screen = prevScreen;
                    say("Симуляция сброшена");
                    break;
                case 5:
                    levelSel = circuit.level.id;
                    prevScreen = S_PLAY;
                    screen = S_LEVELS;
                    break;
                case 6:
                    openLevel(Levels.SANDBOX, false);
                    say("Песочница открыта");
                    break;
                case 7:
                    circuit.clear();
                    screen = S_PLAY;
                    say("Плата очищена");
                    break;
                case 8:
                    helpPage = 0;
                    prevScreen = S_PLAY;
                    screen = S_HELP;
                    break;
                case 9:
                    exitToHost();
                    break;
                default:
                    break;
            }
        }
    }

    private void onLevelsKey(int act, boolean leftSoft, boolean rightSoft) {
        if (act == UP) {
            levelSel = (levelSel + Levels.TOTAL - 1) % Levels.TOTAL;
        } else if (act == DOWN) {
            levelSel = (levelSel + 1) % Levels.TOTAL;
        } else if (rightSoft) {
            screen = prevScreen;
        } else if (act == FIRE || leftSoft) {
            openLevel(levelSel, levelSel < Levels.CAMPAIGN_COUNT && !progress.hasBoard[levelSel]);
        }
    }

    private void onHintKey(int act, boolean leftSoft, boolean rightSoft) {
        if (leftSoft || act == LEFT || act == RIGHT) {
            showHint = !showHint;
        } else if (rightSoft || act == FIRE) {
            screen = S_PLAY;
        }
    }

    private void onWinKey(int act, boolean leftSoft, boolean rightSoft) {
        if (rightSoft) {
            screen = S_PLAY;
        } else if (act == FIRE || leftSoft) {
            int next = circuit.level.id + 1;
            if (next < Levels.CAMPAIGN_COUNT) {
                openLevel(next, !progress.hasBoard[next]);
            } else {
                levelSel = 0;
                prevScreen = S_PLAY;
                screen = S_LEVELS;
            }
        }
    }

    private void onHelpKey(int act, boolean leftSoft, boolean rightSoft) {
        if (leftSoft || act == LEFT || act == RIGHT) {
            helpPage = 1 - helpPage;
        } else if (rightSoft || act == FIRE) {
            screen = prevScreen;
        }
    }

    private void exitToHost() {
        saveAll();
        running = false;
        if (host != null) {
            host.exitGame();
        }
    }
}
