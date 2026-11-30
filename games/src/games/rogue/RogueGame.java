package games.rogue;

import java.util.Calendar;
import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

import games.Game;
import games.GameHost;
import games.Main;

/**
 * «Подземелье» - пошаговый рогалик. Этот класс - только экран и клавиши; правила - в World.
 *
 * Кадр собирается в массив View.fb и выводится одним drawRGB. Целиком кадр собирается только
 * после нажатия (ход, меню); между нажатиями поток анимации раз в 80-160 мс просит перерисовку,
 * и тогда обновляются лишь пламя факелов, жар и эффекты ударов. Текст - готовые маски (Txt), так
 * что drawString вызывается только для новой, ещё не виданной строки.
 *
 * Экраны: меню (титул/пауза/действия/вещь/вид похода), игра, сумка, текст (помощь/журнал/
 * рекорды), карта уровня, итог похода, выбор героя, ввод зерна.
 */
public final class RogueGame extends Canvas implements Game, Main.Init, Runnable {
    static final int S_MENU = 0, S_PLAY = 1, S_INV = 2, S_TEXT = 3, S_MAP = 4, S_END = 5, S_CLASS = 6, S_SEED = 7;
    /** Что под меню: титульная картинка или игра. */
    static final int BG_TITLE = 0, BG_PLAY = 1, BG_INV = 2;
    // действия пунктов меню
    static final int A_CONT = 1, A_NEW = 2, A_TOP = 3, A_HELP = 4, A_EXIT = 5, A_RESUME = 6, A_SAVEEXIT = 7,
        A_PICK = 8, A_DOWN = 9, A_WAIT = 10, A_REST = 11, A_INV = 12, A_MAP = 13, A_LOG = 14, A_USE = 15,
        A_DROP = 16, A_BACK = 17, A_YES = 18, A_RANDOM = 19, A_DAILY = 20, A_SEED = 21, A_ECO = 22;
    /** Через сколько мс без клавиш затихают факелы и титул (поток засыпает до клавиши). */
    static int idleMs = 30000;
    /** Шаг тихой анимации (факелы, жар, титул) ~6 кадров/с и эффектов ударов ~12 кадров/с. */
    static final int IDLE_STEP = 160, FX_STEP = 80;

    /** Направления для цифр 1..9 (5 - не направление). */
    private static final int[] KDX = {-1, 0, 1, -1, 0, 1, -1, 0, 1};
    private static final int[] KDY = {-1, -1, -1, 0, 0, 0, 1, 1, 1};
    static final int W = View.W, H = View.H;

    private GameHost host;
    World w;
    int state;
    View view;
    private int fh;

    // кадр: dirty - собрать целиком; anim - номер кадра анимации (растёт в потоке)
    volatile int anim;
    private volatile boolean animReq, running, dirty;
    /**
     * Экономия: shown - экран игры виден (hideNotify/showNotify); lastInput - время последней
     * клавиши; waiting - поток спит в wait() (для тестов и самопроверки); sig - замок ожидания.
     */
    volatile boolean shown = true, waiting;
    private volatile long lastInput;
    private final Object sig = new Object();
    /** Поток анимации (для тестов: жив ли). */
    Thread loop;
    private int shownAnim = -1;
    private boolean composed;

    // меню
    private String menuTitle;
    private final String[] menuText = new String[8];
    private final int[] menuAct = new int[8];
    private int menuN, menuSel, menuBg;
    // текстовый экран
    private String textTitle;
    private final Vector text = new Vector();
    private int textTop;
    private boolean textToTitle;
    // сумка
    int invSel;
    // сообщения над картой: до 4 строк, new - выпали за последний ход
    private final String[] ml = new String[4];
    private final boolean[] mNew = new boolean[4];
    private int mCount;
    // новый поход: зерно, день (0 - не поход дня), выбранное происхождение
    int runSeed, runDay, clsSel;
    private final int[] seedDig = new int[6];
    private int seedLen;
    // итог
    private Top top;
    private int rank = -1, endScore, endSeed, endDay, endOpen;
    private boolean endWon;
    private String endCause = "";
    private int endDepth, endLvl, endTurns, endKills;

    public RogueGame() {
    }

    public void init(GameHost h) {
        host = h;
        setFullScreenMode(true);
        Txt.init();
        fh = Txt.fh;
        view = new View();
        Top.loadMeta();
        titleMenu();
    }

    public void start() {
        running = true;
        shown = true;
        lastInput = System.currentTimeMillis();
        loop = new Thread(this);
        loop.start();
        repaint();
    }

    /** Выход в меню сборника или закрытие: живой поход сохраняется, поток кончается. */
    public void stop() {
        running = false;
        wake();
        saveRun();
    }

    /**
     * Что сейчас просит анимации: шаг в мс или 0 - ничего (поток уснёт в wait()).
     * Эффекты удара доигрываются всегда (они от клавиши и короткие); факелы, жар и титул - только
     * пока экран виден, нет «Экономии» и клавишу жали не позже idleMs назад.
     */
    int animStep() {
        if (!shown || !composed || !running) {
            return 0;
        }
        boolean play = state == S_PLAY && w != null;
        if (play && view.fxLive(anim)) {
            return FX_STEP;
        }
        if (Top.eco || System.currentTimeMillis() - lastInput >= idleMs) {
            return 0;
        }
        if (play ? view.animating(anim) : state == S_MENU && menuBg == BG_TITLE) {
            return IDLE_STEP;
        }
        return 0;
    }

    /** Разбудить поток (клавиша, экран снова виден, кадр собран, выход). */
    void wake() {
        synchronized (sig) {
            sig.notifyAll();
        }
    }

    /**
     * Поток анимации. Пока есть что оживлять - кадр раз в animStep() мс. Когда нечего (пошаговая
     * игра стоит, меню, пауза, экран скрыт, 30 с без клавиш, «Экономия») - спит в wait() без
     * опроса и без таймеров, пока его не разбудят клавиша, showNotify, новая сборка кадра или stop().
     */
    public void run() {
        while (running) {
            int step = animStep();
            if (step == 0) {
                synchronized (sig) {
                    if (running && animStep() == 0) {
                        waiting = true;
                        try {
                            sig.wait();
                        } catch (InterruptedException e) {
                            return;
                        } finally {
                            waiting = false;
                        }
                    }
                }
                continue;
            }
            anim++;
            animReq = true;
            repaint();
            serviceRepaints();
            try {
                Thread.sleep(step);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    void saveRun() {
        if (w != null && !w.dead && !w.won) {
            byte[] b = w.toBytes();
            if (b != null) {
                Top.put(Top.RUN, b);
            }
        }
    }

    void newGame(int seed) {
        newGame(seed, 0, 0);
    }

    void newGame(int seed, int cls, int day) {
        w = World.newGame(seed, cls);
        w.day = day;
        if (day > 0) {
            w.msg("Поход дня: у всех сегодня одно подземелье.");
        }
        Top.put(Top.RUN, w.toBytes());
        state = S_PLAY;
        msgUpdate(w.logTotal - 1);
    }

    /** Случайное зерно похода 0..999999 (его видно на карте и в итоге - можно поделиться). */
    static int randomSeed() {
        int s = (int) System.currentTimeMillis() ^ 0x1F3A5C;
        return (s & 0x7FFFFFFF) % 1000000;
    }

    /** Номер сегодняшнего дня (дни с 1970 года). */
    static int today() {
        return (int) (System.currentTimeMillis() / 86400000L);
    }

    /** Зерно похода дня: одинаково у всех в этот день. */
    static int dailySeed(int day) {
        return (new Rng(day * 7919 + 2024).next() >>> 1) % 1000000;
    }

    static String seedText(int s) {
        String t = String.valueOf(s);
        while (t.length() < 6) {
            t = "0" + t;
        }
        return t;
    }

    /** «26.11» для похода дня. */
    static String dayText(int day) {
        Calendar c = Calendar.getInstance();
        c.setTime(new java.util.Date(day * 86400000L + 43200000L));
        int d = c.get(Calendar.DAY_OF_MONTH), m = c.get(Calendar.MONTH) + 1;
        return (d < 10 ? "0" : "") + d + "." + (m < 10 ? "0" : "") + m;
    }

    // ---------------- меню ----------------

    private void menu(String title, int bg) {
        menuTitle = title;
        menuN = 0;
        menuSel = 0;
        menuBg = bg;
        state = S_MENU;
    }

    private void add(String s, int a) {
        menuText[menuN] = s;
        menuAct[menuN++] = a;
    }

    void titleMenu() {
        menu(null, BG_TITLE);
        if (Top.get(Top.RUN) != null) {
            add("Продолжить", A_CONT);
        }
        add("Новый поход", A_NEW);
        add("Рекорды", A_TOP);
        add("Помощь", A_HELP);
        add("Выход", A_EXIT);
    }

    private void kindMenu() {
        menu("Какой поход?", BG_TITLE);
        add("Случайный", A_RANDOM);
        int d = today();
        add(Top.dDay == d && Top.dScore > 0 ? "Поход дня (" + Top.dScore + ")" : "Поход дня", A_DAILY);
        add("По зерну", A_SEED);
        add("Назад", A_BACK);
    }

    private void pauseMenu() {
        menu("Пауза", BG_PLAY);
        add("Продолжить", A_RESUME);
        add("Помощь", A_HELP);
        add("Рекорды", A_TOP);
        add(Top.eco ? "Экономия: вкл" : "Экономия: выкл", A_ECO);
        add("Сохранить и выйти", A_SAVEEXIT);
    }

    private void ctxMenu() {
        menu("Действия", BG_PLAY);
        if (w.lv.itemAt(w.hx, w.hy) != null) {
            add("Взять", A_PICK);
        }
        if (w.lv.at(w.hx, w.hy) == Level.STAIRS) {
            add("Спуститься", A_DOWN);
        }
        add("Ждать ход", A_WAIT);
        add("Отдых", A_REST);
        add("Сумка", A_INV);
        add("Карта уровня", A_MAP);
        add("Журнал", A_LOG);
    }

    private void itemMenu() {
        Item it = (Item) w.inv.elementAt(invSel);
        menu(w.name(it), BG_INV);
        String use = it.kind == Item.POTION ? "Выпить" : it.kind == Item.SCROLL ? "Прочитать"
            : it.kind == Item.WEAPON ? "Взять в руки" : it.kind == Item.NEEDLE ? "Сломать"
            : it == w.ring ? "Снять" : "Надеть";
        if (!(it == w.weapon || it == w.armor)) {
            add(use, A_USE);
        }
        add("Бросить", A_DROP);
        add("Назад", A_BACK);
    }

    /** Выбор героя (если открыто больше одного происхождения), иначе - сразу в поход. */
    private void chooseClass(int seed, int day) {
        runSeed = seed;
        runDay = day;
        if (Top.open == 1) {
            newGame(seed, 0, day);
            return;
        }
        clsSel = 0;
        state = S_CLASS;
    }

    private void choose(int a) {
        int before = w != null ? w.logTotal : 0;
        if (w != null) {
            w.evN = 0;
        }
        switch (a) {
            case A_CONT: {
                World x = World.fromBytes(Top.get(Top.RUN));
                if (x == null) {
                    // испорчено или новее игры: не падать, а убрать и начать с меню
                    Top.del(Top.RUN);
                    titleMenu();
                    return;
                }
                w = x;
                state = S_PLAY;
                w.msg("С возвращением! Глубина " + w.depth + ".");
                msgUpdate(w.logTotal - 1);
                return;
            }
            case A_NEW:
                if (Top.get(Top.RUN) != null && menuBg == BG_TITLE && menuTitle == null) {
                    menu("Старый поход пропадёт", BG_TITLE);
                    add("Начать заново", A_YES);
                    add("Нет", A_BACK);
                    return;
                }
                kindMenu();
                return;
            case A_YES:
                Top.del(Top.RUN);
                kindMenu();
                return;
            case A_RANDOM:
                chooseClass(randomSeed(), 0);
                return;
            case A_DAILY: {
                int d = today();
                chooseClass(dailySeed(d), d);
                return;
            }
            case A_SEED:
                seedLen = 0;
                state = S_SEED;
                return;
            case A_TOP:
                showTop(state == S_MENU && menuBg == BG_TITLE);
                return;
            case A_HELP:
                showHelp(menuBg == BG_TITLE);
                return;
            case A_EXIT:
                host.exitGame();
                return;
            case A_RESUME:
                state = S_PLAY;
                return;
            case A_ECO: {
                // «Экономия»: без факелов и титула, только эффекты ударов; хранится в летописи
                Top.loadMeta();
                Top.eco = !Top.eco;
                Top.saveMeta();
                int sel = menuSel;
                pauseMenu();
                menuSel = sel;
                return;
            }
            case A_SAVEEXIT:
                saveRun();
                w = null;
                titleMenu();
                host.exitGame();
                return;
            case A_PICK:
                state = S_PLAY;
                w.pickupOrWait();
                break;
            case A_DOWN:
                state = S_PLAY;
                descend();
                break;
            case A_WAIT:
                state = S_PLAY;
                w.endTurn();
                break;
            case A_REST:
                state = S_PLAY;
                w.rest();
                break;
            case A_INV:
                openInv();
                return;
            case A_MAP:
                state = S_MAP;
                return;
            case A_LOG:
                showLog();
                return;
            case A_USE:
                state = S_PLAY;
                w.use((Item) w.inv.elementAt(invSel));
                break;
            case A_DROP:
                state = S_PLAY;
                w.drop((Item) w.inv.elementAt(invSel));
                break;
            case A_BACK:
                if (menuBg == BG_INV) {
                    state = S_INV;
                } else {
                    titleMenu();
                }
                return;
            default:
                return;
        }
        after(before);
    }

    // ---------------- клавиши ----------------

    protected void keyPressed(int k) {
        lastInput = System.currentTimeMillis();
        key(k);
        dirty = true;
        repaint();
        if (waiting) {
            wake();
        }
    }

    /** Удержание клавиши: идти дальше, пока никого не видно. */
    protected void keyRepeated(int k) {
        if (state == S_PLAY && dir(k) >= 0 && !w.monsterInView()) {
            lastInput = System.currentTimeMillis();
            key(k);
            dirty = true;
            repaint();
        }
    }

    /** Телефон вернул экран (после звонка): кадр собрать заново. */
    protected void showNotify() {
        dirty = true;
        shown = true;
        lastInput = System.currentTimeMillis();
        wake();
    }

    /** Экран закрыт (звонок, другое окно): анимация замирает, поток спит в wait(). */
    protected void hideNotify() {
        shown = false;
    }

    /** Индекс 0..8 направления (без 4 = «5») или -1. Цифры проверяются раньше игровых действий. */
    private int dir(int k) {
        if (k >= '1' && k <= '9' && k != '5') {
            return k - '1';
        }
        switch (k) {
            case -1:
                return 1;
            case -2:
                return 7;
            case -3:
                return 3;
            case -4:
                return 5;
            default:
                break;
        }
        if (k < 0 || k == '0' || k == '5' || k == '*' || k == '#') {
            return -1;
        }
        switch (getGameAction(k)) {
            case UP:
                return 1;
            case DOWN:
                return 7;
            case LEFT:
                return 3;
            case RIGHT:
                return 5;
            default:
                return -1;
        }
    }

    private boolean isUp(int k) {
        return k == -1 || k == '2';
    }

    private boolean isDown(int k) {
        return k == -2 || k == '8';
    }

    private boolean isOk(int k) {
        return k == -5 || k == '5' || k == -6;
    }

    void key(int k) {
        switch (state) {
            case S_MENU:
                if (isUp(k)) {
                    menuSel = (menuSel + menuN - 1) % menuN;
                } else if (isDown(k)) {
                    menuSel = (menuSel + 1) % menuN;
                } else if (isOk(k)) {
                    choose(menuAct[menuSel]);
                } else if (k == -7) {
                    if (menuBg == BG_PLAY) {
                        state = S_PLAY;
                    } else if (menuBg == BG_INV) {
                        state = S_INV;
                    } else if (menuTitle != null) {
                        titleMenu();
                    }
                }
                return;
            case S_PLAY:
                keyPlay(k);
                return;
            case S_INV:
                if (w.inv.size() > 0 && isUp(k)) {
                    invSel = (invSel + w.inv.size() - 1) % w.inv.size();
                } else if (w.inv.size() > 0 && isDown(k)) {
                    invSel = (invSel + 1) % w.inv.size();
                } else if (isOk(k) && w.inv.size() > 0) {
                    itemMenu();
                } else if (k == -7 || k == '0' || isOk(k)) {
                    state = S_PLAY;
                }
                return;
            case S_TEXT: {
                int page = textRows();
                if (isUp(k)) {
                    textTop = Math.max(0, textTop - (page - 1));
                } else if (isDown(k)) {
                    textTop = Math.max(0, Math.min(text.size() - page, textTop + page - 1));
                } else if (isOk(k) || k == -7 || k == '*' || k == '0') {
                    if (textToTitle) {
                        titleMenu();
                    } else {
                        state = S_PLAY;
                    }
                }
                return;
            }
            case S_MAP:
                state = S_PLAY;
                return;
            case S_CLASS:
                if (isUp(k)) {
                    clsSel = (clsSel + World.CLS.length - 1) % World.CLS.length;
                } else if (isDown(k)) {
                    clsSel = (clsSel + 1) % World.CLS.length;
                } else if (isOk(k)) {
                    if ((Top.open & (1 << clsSel)) != 0) {
                        newGame(runSeed, clsSel, runDay);
                    }
                } else if (k == -7) {
                    kindMenu();
                }
                return;
            case S_SEED:
                if (k >= '0' && k <= '9') {
                    if (seedLen < 6) {
                        seedDig[seedLen++] = k - '0';
                    }
                } else if (k == '*' || k == -3) {
                    if (seedLen > 0) {
                        seedLen--;
                    }
                } else if ((k == -5 || k == -6) && seedLen > 0) {
                    int s = 0;
                    for (int i = 0; i < seedLen; i++) {
                        s = s * 10 + seedDig[i];
                    }
                    chooseClass(s, 0);
                } else if (k == -7) {
                    kindMenu();
                }
                return;
            default:
                if (isOk(k) || k == -7) {
                    titleMenu();
                }
        }
    }

    private void keyPlay(int k) {
        int before = w.logTotal;
        w.evN = 0;
        int d = dir(k);
        if (d >= 0) {
            w.move(KDX[d], KDY[d]);
        } else if (k == '5' || k == -5) {
            w.pickupOrWait();
        } else if (k == '0') {
            openInv();
            return;
        } else if (k == '*') {
            showLog();
            return;
        } else if (k == '#') {
            descend();
        } else if (k == -6) {
            ctxMenu();
            return;
        } else if (k == -7) {
            pauseMenu();
            return;
        } else if (getGameAction(k) == FIRE) {
            w.pickupOrWait();
        } else {
            return;
        }
        after(before);
    }

    private void descend() {
        if (w.descend()) {
            saveRun();
        }
    }

    /** После хода: новые сообщения, эффекты и проверка конца похода. */
    private void after(int before) {
        msgUpdate(before);
        view.takeEvents(w, anim);
        if (w.dead || w.won) {
            finish();
        }
    }

    /** Конец похода: стереть сохранение (смерть окончательна), записать рекорд и летопись. */
    void finish() {
        Top.del(Top.RUN);
        endWon = w.won;
        endScore = w.score();
        endCause = w.cause;
        endDepth = w.depth;
        endLvl = w.lvl;
        endTurns = w.turn;
        endKills = w.kills;
        endSeed = w.seed;
        endDay = w.day;
        top = Top.load();
        rank = top.add(endScore, endDepth, endLvl, endWon ? "победа" : endCause, w.seed);
        top.save();
        endOpen = Top.record(w);
        state = S_END;
    }

    private void openInv() {
        if (invSel >= w.inv.size()) {
            invSel = Math.max(0, w.inv.size() - 1);
        }
        state = S_INV;
    }

    // ---------------- тексты ----------------

    /** Перенос по словам в ширину px. */
    void wrap(String s, int px, Vector out) {
        int start = 0, n = s.length();
        while (start < n) {
            int end = start, lastSp = -1, sum = 0;
            while (end < n) {
                char c = s.charAt(end);
                int cw = Txt.small.charWidth(c);
                if (c == '\n' || sum + cw > px) {
                    break;
                }
                if (c == ' ') {
                    lastSp = end;
                }
                sum += cw;
                end++;
            }
            if (end < n && s.charAt(end) != '\n' && lastSp > start) {
                end = lastSp;
            }
            if (end == start && end < n && s.charAt(end) != '\n') {
                end++;
            }
            out.addElement(s.substring(start, end));
            start = end;
            if (start < n && (s.charAt(start) == ' ' || s.charAt(start) == '\n')) {
                start++;
            }
        }
    }

    private void showText(String title, boolean toTitle) {
        textTitle = title;
        textTop = 0;
        textToTitle = toTitle;
        state = S_TEXT;
    }

    static final String HELP =
        "Цель: спуститься на 10-ю глубину, одолеть Кощея и сорвать цвет папоротника.\n"
        + "Смерть окончательна - поход пропадает, остаётся только рекорд.\n"
        + " \nКлавиши\n"
        + "2 4 6 8 и стрелки - идти; шаг на врага - удар.\n"
        + "1 3 7 9 - наискосок.\n"
        + "5 - взять вещь или ждать ход.\n"
        + "0 - сумка, * - журнал, # - спуск по лестнице.\n"
        + "Левая софт - действия (отдых, карта), правая - пауза.\n"
        + "Держите клавишу, чтобы идти, пока враг не покажется.\n"
        + " \nПоходы\n"
        + "Случайный - новое зерно. Поход дня - одно подземелье для всех в этот день. "
        + "По зерну - введите 6 цифр, чтобы повторить чужой поход (зерно - на карте и в итоге).\n"
        + "Новые герои открываются успехами в прошлых походах.\n"
        + " \nГлубины\n"
        + "Палаты - факелы и двери. Топи - шаг в топь стоит двух ходов. Грибницы - темно, "
        + "вдали видно лишь у светящихся грибов. Курганы - многие спят, золота вдвое. "
        + "Пекло - жар жжёт, чудища его обходят.\n"
        + " \nСоветы\n"
        + "В дверь и из двери ходят только прямо.\n"
        + "Зелья, свитки и кольца неизвестны, пока их не попробуешь. Одно кольцо - с порчей: "
        + "не снимется без свитка оберега.\n"
        + "Шиш визжит и созывает всех - бейте его первым. Игоша делится от ударов. "
        + "Бука прячется до последнего шага. Истукан стреляет, но не ходит. Мара идёт сквозь стены.\n"
        + "Смерть Кощея - в игле: она лежит на 9-й глубине. Без неё Кощей встаёт снова.";

    private static boolean isHead(String s) {
        return s.equals("Клавиши") || s.equals("Советы") || s.equals("Походы") || s.equals("Глубины")
            || s.equals("Летопись");
    }

    private void showHelp(boolean toTitle) {
        text.removeAllElements();
        wrap(HELP, W - 8, text);
        showText("Помощь", toTitle);
    }

    private void showLog() {
        text.removeAllElements();
        Vector tmp = new Vector();
        for (int i = 0; i < w.log.size(); i++) {
            // продолжение сообщения - с отступом, чтобы было видно, где начинается следующее
            tmp.removeAllElements();
            wrap((String) w.log.elementAt(i), W - 12, tmp);
            for (int j = 0; j < tmp.size(); j++) {
                text.addElement(j == 0 ? tmp.elementAt(0) : "  " + tmp.elementAt(j));
            }
        }
        showText("Журнал", false);
        textTop = Math.max(0, text.size() - textRows());
    }

    private void showTop(boolean toTitle) {
        text.removeAllElements();
        Top t = Top.load();
        if (t.n == 0) {
            text.addElement("Пока пусто.");
        }
        for (int i = 0; i < t.n; i++) {
            line((i + 1) + ". " + t.score[i] + " очк., гл." + t.depth[i] + ", ур." + t.lvl[i]);
            line("    " + t.who[i]);
            if (t.seed[i] >= 0) {
                line("    зерно " + seedText(t.seed[i]));
            }
        }
        Top.loadMeta();
        text.addElement(" ");
        text.addElement("Летопись");
        line("Походов " + Top.runs + ", побед " + Top.wins + ".");
        line("Глубже всего: " + Top.best + ".");
        line("Убито чудищ: " + Top.slain + ".");
        int d = today();
        if (Top.dDay == d && Top.dScore > 0) {
            line("Поход дня " + dayText(d) + ": " + Top.dScore + " очк., гл." + Top.dDepth + ".");
        }
        for (int i = 1; i < World.CLS.length; i++) {
            line(World.CLS[i] + ": " + ((Top.open & (1 << i)) != 0 ? "открыт" : Top.NEED[i]));
        }
        showText("Рекорды", toTitle);
    }

    /** Строка текстового экрана; длинная переносится с отступом. */
    private void line(String s) {
        Vector tmp = new Vector();
        wrap(s, W - 8, tmp);
        for (int j = 0; j < tmp.size(); j++) {
            text.addElement(j == 0 ? tmp.elementAt(0) : "  " + tmp.elementAt(j));
        }
    }

    private int textRows() {
        return (H - fh - 4) / fh;
    }

    /** Обновить строки над картой; before - logTotal до хода. */
    void msgUpdate(int before) {
        int fresh = w.logTotal - before;
        int n = w.log.size();
        int from = Math.max(0, n - Math.max(3, Math.min(fresh, 6)));
        Vector lines = new Vector();
        int firstNew = Integer.MAX_VALUE;
        for (int i = from; i < n; i++) {
            if (n - i <= fresh && firstNew == Integer.MAX_VALUE) {
                firstNew = lines.size();
            }
            wrap((String) w.log.elementAt(i), W - 4, lines);
        }
        int newLines = Math.max(0, lines.size() - firstNew);
        int show = Math.max(2, Math.min(4, newLines));
        mCount = Math.min(show, lines.size());
        int off = lines.size() - mCount;
        for (int i = 0; i < mCount; i++) {
            ml[i] = (String) lines.elementAt(off + i);
            mNew[i] = off + i >= firstNew;
        }
    }

    // ---------------- рисование ----------------

    protected void paint(Graphics g) {
        // клавиша (dirty) всегда собирает кадр целиком, даже если поток успел попросить анимацию
        boolean animOnly = animReq && !dirty && composed;
        animReq = false;
        if (animOnly) {
            if (anim != shownAnim) {
                animFrame();
            }
        } else {
            dirty = false;
            compose();
        }
        g.drawRGB(view.fb, 0, W, 0, 0, W, H, false);
    }

    /** Кадр анимации поверх собранного (поле или титул). */
    void animFrame() {
        shownAnim = anim;
        if (state == S_PLAY && w != null) {
            view.animate(w, anim);
        } else if (state == S_MENU && menuBg == BG_TITLE) {
            titleTorches();
        }
    }

    /** Собрать кадр целиком. */
    void compose() {
        View v = view;
        Txt.clipY0 = 0;
        Txt.clipY1 = H;
        v.fill(0, 0, W, H, 0);
        switch (state) {
            case S_MENU:
                if (menuBg == BG_TITLE) {
                    paintTitle();
                } else if (menuBg == BG_INV) {
                    paintInv();
                } else {
                    paintPlay();
                }
                paintMenu();
                break;
            case S_PLAY:
                paintPlay();
                break;
            case S_INV:
                paintInv();
                break;
            case S_TEXT:
                paintText();
                break;
            case S_MAP:
                paintMap();
                break;
            case S_CLASS:
                paintClass();
                break;
            case S_SEED:
                paintSeed();
                break;
            default:
                paintEnd();
        }
        composed = true;
        shownAnim = anim;
        if (waiting) {
            wake(); // после клавиши: вдруг снова есть что оживлять
        }
    }

    private int txt(String s, int kind, int x, int y, int col, int align) {
        return Txt.draw(view.fb, s, kind, x, y, col, align, -1);
    }

    private int txtSh(String s, int kind, int x, int y, int col, int align, int sh) {
        return Txt.draw(view.fb, s, kind, x, y, col, align, sh);
    }

    /** Заголовок экрана: полоса с золотистой надписью. */
    private void header(String s) {
        view.grad(0, 0, W, fh + 3, 0x4A3A20, 0x241A10);
        view.fill(0, fh + 2, W, 1, 0x806A40);
        txtSh(s, Txt.BOLD, W / 2, 1, 0xFFD070, 1, 0x100800);
    }

    private void paintTitle() {
        View v = view;
        v.grad(0, 0, W, H, 0x0C0A12, 0x1E1622);
        v.setTheme(Level.T_HALLS);
        // свод: ряд кладки и неровный край
        titleWall(0, W);
        int bh = Txt.big.getHeight();
        txtSh("ПОДЗЕМЕЛЬЕ", Txt.BIG, W / 2 + 1, 19, 0x401808, 1, -1);
        txtSh("ПОДЗЕМЕЛЬЕ", Txt.BIG, W / 2, 18, 0xFFA030, 1, 0x200800);
        int y = 22 + bh;
        v.blitBig(v.spr[Art.MON + 5][1], 6, y, 3);
        v.blitBig(v.hero[0], W / 2 - 12, y + 4, 3);
        v.blitBig(v.spr[Art.MON + Monster.KOSCHEI][1], W - 30, y, 3);
        v.grad(0, y + 26, W, 4, 0x5A4A38, 0x2A2018);
        int menuTop = H - (menuN * (fh + 2) + 8 + (menuTitle != null ? fh + 2 : 0)) - 4;
        if (y + 32 + fh <= menuTop) {
            txtSh("за цветом папоротника", Txt.SMALL, W / 2, y + 32, 0xA098B0, 1, 0x000000);
        }
        titleTorches();
    }

    /** Кладка свода титула (2 ряда клеток) и неровный край под ней. */
    private void titleWall(int x0, int x1) {
        View v = view;
        for (int x = x0 & ~7; x < x1; x += 8) {
            v.cellPx((x >> 3) % 3 == 1 ? 1 : (x >> 3) % 5 == 3 ? 2 : 0, 2, x, 0);
            v.cellPx((x >> 3) % 4 == 2 ? 1 : 0, 3, x, 8);
            int d = (x * 37) % 11;
            v.fill(x, 16, 8, d >> 1, 0x2A2430);
        }
    }

    /** Факелы титула по краям свода: их клетки и пламя (это же - кадр анимации). */
    private void titleTorches() {
        View v = view;
        for (int k = 0; k < 2; k++) {
            int x = k == 0 ? 8 : W - 16;
            v.cellPx(0, 2, x, 0);
            v.cellPx(Art.T_TORCH, 5, x, 8);
            v.flame((anim + k) % 3, x, 4, 2);
        }
    }

    private void paintMenu() {
        View v = view;
        int rowH = fh + 2;
        int bw = W - 8, n = menuN + (menuTitle != null ? 1 : 0);
        int bh = n * rowH + 8;
        int by = menuBg == BG_TITLE ? H - bh - 4 : (H - bh) / 2;
        int bx = 4;
        v.fill(bx + 2, by + 2, bw, bh, 0x000000);
        v.grad(bx, by, bw, bh, 0x241E34, 0x14101C);
        v.frame(bx, by, bw, bh, 0xA08850);
        v.frame(bx + 1, by + 1, bw - 2, bh - 2, 0x3A2E1C);
        int y = by + 4;
        if (menuTitle != null) {
            txtSh(cut(menuTitle, bw - 8, Txt.BOLD), Txt.BOLD, W / 2, y + 1, 0xFFD070, 1, 0x100800);
            y += rowH;
        }
        for (int i = 0; i < menuN; i++) {
            int col = 0xC0B8A8;
            if (i == menuSel) {
                v.grad(bx + 3, y, bw - 6, rowH, 0x8A6428, 0x50381A);
                col = 0xFFFFFF;
            }
            txtSh(cut(menuText[i], bw - 8, Txt.SMALL), Txt.SMALL, W / 2, y + 1, col, 1, i == menuSel ? 0x301800 : -1);
            y += rowH;
        }
    }

    /** Обрезать строку по ширине (с многоточием). */
    private String cut(String s, int px, int kind) {
        javax.microedition.lcdui.Font f = Txt.font(kind);
        if (f.stringWidth(s) <= px) {
            return s;
        }
        int n = s.length(), sum = f.stringWidth(s) + f.stringWidth("..");
        while (n > 1 && sum > px) {
            n--;
            sum -= f.charWidth(s.charAt(n));
        }
        return s.substring(0, n) + "..";
    }

    private void paintPlay() {
        View v = view;
        v.layout(w, fh);
        v.map(w, anim);
        // сообщения: больше двух строк - поверх карты, если не закрывают героя
        int heroY = v.mapY + (w.hy - v.camY) * 8;
        int n = mCount, first = 0;
        if (n > 2 && heroY < n * fh + 1) {
            first = n - 2;
            n = 2;
        }
        int h = Math.max(n, 2) * fh;
        v.band(0, h, 0x1A2438, 0x101828, 0);
        v.fill(0, h, W, 1, n > 2 ? 0x5070A0 : 0x283850);
        v.panelBottom = h + 1;
        int top = n < 2 ? (2 - n) * fh : 0;
        for (int i = 0; i < n; i++) {
            txt(ml[first + i], Txt.SMALL, 2, top + i * fh, mNew[first + i] ? 0xFFFFFF : 0x8890A0, 0);
        }
        v.status(w);
        // эффекты текущего кадра
        Txt.clipY0 = Math.max(v.mapY, v.panelBottom);
        Txt.clipY1 = v.mapY + v.rows * 8;
        v.effects(w, anim);
        Txt.clipY0 = 0;
        Txt.clipY1 = H;
    }

    private void paintInv() {
        View v = view;
        v.grad(0, 0, W, H, 0x12121E, 0x0A0A12);
        v.grad(0, 0, W, fh + 3, 0x4A3A20, 0x241A10);
        v.fill(0, fh + 2, W, 1, 0x806A40);
        txtSh("Сумка " + w.inv.size() + "/" + World.MAX_INV, Txt.BOLD, 2, 1, 0xFFD070, 0, 0x100800);
        int gw = Txt.numWidth(w.gold, 1);
        Txt.num(v.fb, w.gold, W - 3 - gw, 5, 1, 0xFFE860, 0x100800);
        v.icon(3, W - 12 - gw, 4, 0xFFD040);
        int rowH = Math.max(fh, 10);
        int y0 = fh + 4, bottom = H - 2 * fh - 3;
        int rows = (bottom - y0) / rowH;
        int first = Math.max(0, Math.min(invSel - rows / 2, w.inv.size() - rows));
        if (w.inv.size() == 0) {
            txt("Пусто.", Txt.SMALL, 4, y0, 0x8890A0, 0);
        }
        for (int r = 0; r < rows && first + r < w.inv.size(); r++) {
            int i = first + r;
            Item it = (Item) w.inv.elementAt(i);
            int y = y0 + r * rowH;
            if (i == invSel) {
                v.grad(0, y, W, rowH, 0x6A5226, 0x3A2A14);
            }
            v.blit(v.itemPx(w, it, 0), 2, y + (rowH - 8) / 2);
            boolean eq = it == w.weapon || it == w.armor || it == w.ring;
            txt(cut(w.name(it), W - 14, Txt.SMALL), Txt.SMALL, 13, y, eq ? 0xFFE040 : i == invSel ? 0xFFFFFF : 0xC8C0B0, 0);
        }
        v.grad(0, bottom, W, H - bottom, 0x2A2218, 0x14100C);
        v.fill(0, bottom, W, 1, 0x6A5638);
        if (w.inv.size() > 0) {
            txt(w.desc((Item) w.inv.elementAt(invSel)), Txt.SMALL, 2, bottom + 2, 0xA0D0FF, 0);
        }
        txt("атк " + w.heroAtt() + " урон " + w.dmgMin() + "-" + w.dmgMax() + " защ " + w.heroArmor(),
            Txt.SMALL, 2, bottom + 2 + fh, 0xC0B8A8, 0);
    }

    private void paintText() {
        View v = view;
        v.grad(0, 0, W, H, 0x12121E, 0x0A0A12);
        header(textTitle);
        int rows = textRows();
        for (int i = 0; i < rows && textTop + i < text.size(); i++) {
            String s = (String) text.elementAt(textTop + i);
            txt(s, isHead(s) ? Txt.BOLD : Txt.SMALL, 3, fh + 3 + i * fh, isHead(s) ? 0xFFA030 : 0xD8D0C0, 0);
        }
        // полоса прокрутки
        if (text.size() > rows) {
            int th = H - fh - 4;
            int bh = Math.max(6, th * rows / text.size());
            int by = fh + 3 + (th - bh) * textTop / Math.max(1, text.size() - rows);
            v.fill(W - 2, fh + 3, 2, th, 0x403828);
            v.fill(W - 2, by, 2, bh, 0xA08850);
        }
    }

    private void paintMap() {
        View v = view;
        Level L = w.lv;
        v.fill(0, 0, W, H, 0x08080C);
        header("Глубина " + w.depth + ": " + Gen.THEME[L.theme]);
        int s = 3, ox = (W - Level.W * s) / 2, oy = fh + 5;
        v.frame(ox - 1, oy - 1, Level.W * s + 2, Level.H * s + 2, 0x403420);
        int[] th = Art.THEME[L.theme];
        for (int y = 0; y < Level.H; y++) {
            for (int x = 0; x < Level.W; x++) {
                int i = y * Level.W + x;
                if (L.seen[i] == 0) {
                    continue;
                }
                int c;
                switch (L.t[i]) {
                    case Level.WALL:
                        c = th[0];
                        break;
                    case Level.FLOOR:
                        c = th[5];
                        break;
                    case Level.CORR:
                        c = th[6];
                        break;
                    case Level.DOOR:
                    case Level.ODOOR:
                        c = 0xB07030;
                        break;
                    case Level.STAIRS:
                        c = 0xFFE040;
                        break;
                    case Level.MUD:
                        c = 0x6A5634;
                        break;
                    case Level.LAVA:
                        c = 0xE04818;
                        break;
                    default:
                        continue;
                }
                v.fill(ox + x * s, oy + y * s, s, s, c);
            }
        }
        for (int k = 0; k < L.items.size(); k++) {
            Item it = (Item) L.items.elementAt(k);
            if (L.seen[it.y * Level.W + it.x] != 0) {
                v.fill(ox + it.x * s + 1, oy + it.y * s + 1, 1, 1, it.kind == Item.NEEDLE ? 0xFFFFFF : 0x60E8F0);
            }
        }
        for (int k = 0; k < L.mons.size(); k++) {
            Monster m = (Monster) L.mons.elementAt(k);
            if (View.showMon(w, m)) {
                v.fill(ox + m.x * s, oy + m.y * s, s, s, 0xFF3030);
            }
        }
        v.fill(ox + w.hx * s - 1, oy + w.hy * s - 1, s + 2, s + 2, 0xFFFFFF);
        v.fill(ox + w.hx * s, oy + w.hy * s, s, s, 0x3080FF);
        int y = oy + Level.H * s + 4;
        txt(cut("Ход " + w.turn + ", убито " + w.kills, W - 6, Txt.SMALL), Txt.SMALL, 4, y, 0xC0B8A8, 0);
        txt(cut((w.day > 0 ? "День " + dayText(w.day) : World.CLS[w.cls]) + ", зерно " + seedText(w.seed), W - 6,
            Txt.SMALL), Txt.SMALL, 4, y + fh, 0x9890A0, 0);
    }

    private void paintEnd() {
        View v = view;
        v.grad(0, 0, W, H, endWon ? 0x2A2010 : 0x2A0C0C, endWon ? 0x100C04 : 0x0C0404);
        int bh = Txt.big.getHeight();
        txtSh(endWon ? "ПОБЕДА!" : "ВЫ ПОГИБЛИ", Txt.BIG, W / 2, 2, endWon ? 0xFFD040 : 0xE83030, 1, 0x000000);
        int y = 3 + bh;
        txt(cut(endWon ? "Цвет папоротника ваш!" : "Погубил: " + endCause, W - 4, Txt.SMALL), Txt.SMALL, W / 2, y,
            0xD8D0C0, 1);
        y += fh;
        txt(cut("Гл. " + endDepth + ", ур. " + endLvl + ", убито " + endKills, W - 4, Txt.SMALL), Txt.SMALL, W / 2, y,
            0xA098A0, 1);
        y += fh;
        txt(cut((endDay > 0 ? "День " + dayText(endDay) : "Ходов " + endTurns) + ", зерно " + seedText(endSeed),
            W - 4, Txt.SMALL), Txt.SMALL, W / 2, y, 0x8880A0, 1);
        y += fh;
        txtSh("Очки: " + endScore, Txt.BOLD, W / 2, y, 0xFFE040, 1, 0x201000);
        y += fh + 3;
        if (endOpen != 0) {
            for (int i = 1; i < World.CLS.length; i++) {
                if ((endOpen & (1 << i)) != 0) {
                    txtSh("Открыт герой: " + World.CLS[i] + "!", Txt.BOLD, W / 2, y, 0x80FF80, 1, 0x002000);
                    y += fh;
                }
            }
        }
        v.fill(4, y - 2, W - 8, 1, 0x604830);
        for (int i = 0; i < top.n && y + fh <= H - fh; i++) {
            int col = 0x9890A0;
            if (i == rank) {
                v.grad(0, y, W, fh, 0x604818, 0x302008);
                col = 0xFFFFFF;
            }
            txt((i + 1) + ".", Txt.SMALL, 3, y, col, 0);
            txt(String.valueOf(top.score[i]), Txt.SMALL, 46, y, col, 2);
            txt(cut("гл." + top.depth[i] + " " + top.who[i], W - 52, Txt.SMALL), Txt.SMALL, 50, y, col, 0);
            y += fh;
        }
        txt("5 - в меню", Txt.SMALL, W / 2, H - fh, 0x706860, 1);
    }

    private void paintClass() {
        View v = view;
        v.grad(0, 0, W, H, 0x14101E, 0x0A080E);
        header(runDay > 0 ? "Поход дня " + dayText(runDay) : "Зерно " + seedText(runSeed));
        txt("Кто идёт в поход?", Txt.SMALL, W / 2, fh + 5, 0xA098B0, 1);
        int rowH = 20, y0 = 2 * fh + 8;
        for (int i = 0; i < World.CLS.length; i++) {
            int y = y0 + i * rowH;
            boolean open = (Top.open & (1 << i)) != 0;
            if (i == clsSel) {
                v.grad(2, y, W - 4, rowH - 2, 0x6A5226, 0x3A2A14);
                v.frame(2, y, W - 4, rowH - 2, 0xA08850);
            }
            // закрытый - тусклый силуэт «по памяти»
            v.blitBig(open ? v.hero[i] : Art.px(Art.SPR[Art.HERO], Art.CLS_RGB[i], 0, 4), 6, y + 1, 2);
            txt(World.CLS[i], Txt.BOLD, 26, y + (rowH - 2 - fh) / 2, open ? (i == clsSel ? 0xFFFFFF : 0xD8D0C0) : 0x686070, 0);
        }
        int y = y0 + World.CLS.length * rowH + 2;
        v.fill(4, y - 1, W - 8, 1, 0x604830);
        boolean open = (Top.open & (1 << clsSel)) != 0;
        Vector lines = new Vector();
        wrap(open ? World.CLS_DESC[clsSel] : "Откроется: " + Top.NEED[clsSel], W - 8, lines);
        for (int i = 0; i < lines.size() && y + fh <= H; i++) {
            txt((String) lines.elementAt(i), Txt.SMALL, 4, y, open ? 0xA0D0FF : 0xC08060, 0);
            y += fh;
        }
    }

    private void paintSeed() {
        View v = view;
        v.grad(0, 0, W, H, 0x14101E, 0x0A080E);
        header("Поход по зерну");
        txt("Введите до 6 цифр:", Txt.SMALL, W / 2, fh + 8, 0xC0B8A8, 1);
        int sc = 3, cw = 4 * sc, x0 = (W - 6 * cw + sc) / 2, y = 2 * fh + 18;
        v.fill(x0 - 4, y - 4, 6 * cw + 5, 5 * sc + 8, 0x241E34);
        v.frame(x0 - 4, y - 4, 6 * cw + 5, 5 * sc + 8, 0xA08850);
        for (int i = 0; i < 6; i++) {
            int x = x0 + i * cw;
            if (i < seedLen) {
                Txt.glyph(v.fb, seedDig[i], x, y, sc, 0xFFE060, 0x302000);
            } else {
                v.fill(x, y + 5 * sc - 2, 3 * sc, 2, i == seedLen ? 0xFFD070 : 0x605040);
            }
        }
        y += 5 * sc + 12;
        txt("* - стереть", Txt.SMALL, W / 2, y, 0x9890A0, 1);
        txt("центр джойстика -", Txt.SMALL, W / 2, y + fh, 0x9890A0, 1);
        txt("в поход", Txt.SMALL, W / 2, y + 2 * fh, 0x9890A0, 1);
        txt("правая софт - назад", Txt.SMALL, W / 2, y + 3 * fh, 0x9890A0, 1);
    }
}
