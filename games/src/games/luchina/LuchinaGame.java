package games.luchina;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.media.Manager;

import games.Game;
import games.GameHost;
import games.Main;

/**
 * «Лучина: пепельный острог» - бой от третьего лица на выносливости в разорённом остроге.
 * Экран, цикл, клавиши, меню. Правила - Sim, картинка - Rend, надписи поверх - Ui.
 *
 * Батарея:
 *   бой - до 25 кадров/с (с «Экономией» - 15);
 *   ходок стоит в тихом месте (никто не дерётся, ничего не едет) 3 с - 4 кадра/с (мерцают факелы),
 *   30 с - кадры стоят совсем, поток спит до нажатия;
 *   меню, справка, гибель - кадр только по нажатию (панель - частичным выводом на экран);
 *   игра скрыта - поток спит в wait(), пока её не покажут.
 */
public final class LuchinaGame extends Canvas implements Game, Runnable, Main.Init {
    static final int W = Rend.W, H = Rend.H;
    static final int ST_TITLE = 0, ST_PLAY = 1, ST_PAUSE = 2, ST_EQUIP = 3, ST_LEVEL = 4, ST_REST = 5, ST_TRAVEL = 6,
        ST_SHARP = 7, ST_OPT = 8, ST_HELP = 9, ST_STATUS = 10, ST_DEAD = 11, ST_END = 12, ST_NEWQ = 13, ST_BOON = 14;
    /** Шаг игры, интервалы кадров: бой, «Экономия», тишина, показ на титуле (мс). */
    static final int TICK_MS = 40, P_PLAY = 40, P_ECO = 66, P_QUIET = 250, P_DEMO = 125;
    /** Тишина: через сколько шагов реже кадры, через сколько - совсем стоп. */
    static final int QUIET_SLOW = 75, QUIET_STOP = 750;
    /** Показ на титуле - 20 с, потом стоит. */
    static final int DEMO_IDLE = 500;
    /** Для тестов: без звука. */
    static boolean mute;

    private final Object lock = new Object();
    private GameHost host;
    private volatile boolean running;
    Thread loop;
    volatile boolean waiting;
    boolean hidden;

    Sim sim;
    Rend rend;
    Txt txt;
    Ui ui;
    Store store;

    int state = ST_TITLE;
    int sel, page;
    private int back;
    /** Удерживаемые клавиши и нажатые с прошлого шага. */
    int held, tapped;
    boolean needRender = true;
    /** Обновить только панель (частичный вывод). */
    boolean partial;
    private boolean bgDone;
    int frames, blits, partials;
    int idle;
    private int deadK;
    private boolean hasSave;
    private boolean soundBroken;
    private int pendingSfx;

    public LuchinaGame() {
    }

    public void init(GameHost h) {
        host = h;
        setFullScreenMode(true);
        store = Store.create();
        store.loadSettings();
        sim = new Sim();
        sim.autoCam = store.autoCam;
        rend = new Rend(sim.w);
        txt = new Txt(rend.fb);
        ui = new Ui(txt, rend);
        hasSave = Store.exists();
        title();
    }

    // ================= жизнь =================

    public void start() {
        running = true;
        loop = new Thread(this);
        loop.start();
    }

    public void stop() {
        synchronized (lock) {
            running = false;
            if (state != ST_TITLE && !sim.tower) {
                store.save(sim);
            }
            lock.notifyAll();
        }
    }

    /** Мс между кадрами; 0 - кадры не нужны (экран стоит до нажатия). */
    int period() {
        if (hidden) {
            return 0;
        }
        switch (state) {
            case ST_PLAY:
                if (sim.quietT >= QUIET_STOP) {
                    return 0;
                }
                if (sim.quietT >= QUIET_SLOW) {
                    return P_QUIET;
                }
                return store.eco ? P_ECO : P_PLAY;
            case ST_TITLE:
                return idle < DEMO_IDLE ? P_DEMO : 0;
            case ST_DEAD:
                return deadK < 30 ? P_DEMO : 0;
            default:
                return 0;
        }
    }

    public void run() {
        long last = System.currentTimeMillis();
        long acc = 0, lastFrame = 0;
        while (running) {
            boolean draw, part;
            int per;
            long t0;
            int sfx;
            synchronized (lock) {
                while (running && (hidden || (period() == 0 && !needRender && !partial))) {
                    waiting = true;
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        waiting = false;
                        return;
                    }
                    waiting = false;
                    last = System.currentTimeMillis();
                    acc = 0;
                }
                if (!running) {
                    return;
                }
                t0 = System.currentTimeMillis();
                per = period();
                if (per > 0) {
                    acc += t0 - last;
                    if (acc > 5 * TICK_MS) {
                        acc = 5 * TICK_MS;
                    }
                    while (acc >= TICK_MS) {
                        tick();
                        acc -= TICK_MS;
                    }
                } else {
                    acc = 0;
                }
                last = t0;
                draw = needRender || (per > 0 && t0 - lastFrame >= per - 2);
                part = !draw && partial;
                if (draw) {
                    frame();
                    lastFrame = t0;
                } else if (part) {
                    framePartial();
                }
                sfx = pendingSfx;
                pendingSfx = 0;
            }
            if (draw) {
                blits++;
                repaint();
                serviceRepaints();
            } else if (part) {
                partials++;
                repaint(ui.px, ui.py, ui.pw, ui.ph);
                serviceRepaints();
            }
            if (sfx != 0) {
                sound(sfx);
            }
            if (per > 0) {
                long dt = System.currentTimeMillis() - t0;
                synchronized (lock) {
                    if (running && !needRender) {
                        try {
                            lock.wait(Math.max(2, per - dt));
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            }
        }
    }

    protected void hideNotify() {
        synchronized (lock) {
            held = 0;
            tapped = 0;
            hidden = true;
            if (state == ST_PLAY) {
                pause();
            }
        }
    }

    protected void showNotify() {
        synchronized (lock) {
            hidden = false;
            needRender = true;
            bgDone = false;
            lock.notifyAll();
        }
    }

    protected void paint(Graphics g) {
        synchronized (lock) {
            if (needRender) {
                frame();
            }
            g.drawRGB(rend.fb, 0, W, (getWidth() - W) / 2, (getHeight() - H) / 2, W, H, false);
        }
    }

    // ================= шаг и кадр =================

    /** Шаг игры (в бою). */
    void tick() {
        if (state == ST_TITLE) {
            idle++;
            sim.tick++;
            return;
        }
        if (state == ST_DEAD) {
            deadK++;
            return;
        }
        if (state != ST_PLAY) {
            return;
        }
        sim.step(held, tapped);
        tapped = 0;
        pendingSfx |= sim.sfx;
        sim.sfx = 0;
        int ev = sim.events;
        sim.events = 0;
        if ((ev & Sim.EV_SAVE) != 0 && !sim.tower) {
            store.autoCam = sim.autoCam;
            store.save(sim);
        }
        if ((ev & Sim.EV_DIED) != 0) {
            if (sim.tower) {
                store.recordTower(sim.towerFloor);
            }
            state = ST_DEAD;
            deadK = 0;
            needRender = true;
        } else if ((ev & Sim.EV_BOON) != 0) {
            held = 0;
            menu(ST_BOON, 0);
        } else if ((ev & Sim.EV_END) != 0) {
            menu(ST_END, 0);
        } else if ((ev & Sim.EV_REST) != 0) {
            held = 0;
            menu(ST_REST, 0);
        }
    }

    /** Нарисовать кадр нынешнего состояния. */
    void frame() {
        frames++;
        needRender = false;
        partial = false;
        switch (state) {
            case ST_TITLE:
                titleFrame();
                return;
            case ST_PLAY:
                rend.render(sim);
                ui.hud(sim);
                return;
            case ST_DEAD:
                rend.render(sim);
                ui.death(sim, deadK, store.towerBest);
                return;
            case ST_HELP:
                help();
                return;
            case ST_STATUS:
                status();
                return;
            default:
                // меню поверх тёмного кадра: фон рисуется один раз, дальше только панель
                ui.low = state == ST_REST || state == ST_LEVEL || state == ST_SHARP || state == ST_TRAVEL;
                if (!bgDone) {
                    rend.render(sim);
                    txt.shade(0, 0, W, H, !ui.low);
                    bgDone = true;
                }
                menuPanel();
        }
    }

    private void framePartial() {
        partial = false;
        frames++;
        menuPanel();
    }

    // ================= титул =================

    private static final String[] TITLE_NEW = {"Новая игра", "Башня Пепла", "Справка", "Настройки", "Выход"};
    private static final String[] TITLE_CONT = {"Продолжить", "Новая игра", "Башня Пепла", "Справка", "Настройки",
        "Выход"};

    void title() {
        state = ST_TITLE;
        sel = 0;
        idle = 0;
        hasSave = Store.exists();
        needRender = true;
    }

    private void titleFrame() {
        // камера медленно покачивается у ворот острога: решётка, факелы, частокол, месяц
        Sim s = sim;
        int a = Mth.sin(s.tick * 260) * 3000 >> 16;
        s.camYaw = (a - 1500) & 0xFFFF;
        s.camX = 13 * 256 + (Mth.sin(s.tick * 130) * 200 >> 16);
        s.camZ = 4 * 256 + 128;
        s.camY = 420;
        int keep = s.litMask;
        s.litMask |= 1;
        s.pl.x = -20 * 256;             // ходока на титуле нет (и его лучины)
        rend.render(s);
        s.litMask = keep;
        txt.shade(0, 0, W, 44, false);
        txt.text("ЛУЧИНА", Txt.BIG, W / 2, 6, 0xF4C878, 1);
        txt.text("пепельный острог", Txt.SMALL, W / 2, 26, 0xC8B090, 1);
        String[] it = hasSave ? TITLE_CONT : TITLE_NEW;
        int lh = txt.lineH(Txt.SMALL) + 2;
        int y = H - it.length * lh - 4;
        txt.shade(18, y - 3, W - 36, it.length * lh + 4, false);
        for (int i = 0; i < it.length; i++) {
            boolean on = i == sel;
            txt.text(it[i], Txt.SMALL, W / 2, y + i * lh, on ? Ui.C_SEL : Ui.C_TEXT, 1);
            if (on) {
                txt.fill(24, y + i * lh + 4, 3, 3, Ui.C_SEL);
                txt.fill(W - 27, y + i * lh + 4, 3, 3, Ui.C_SEL);
            }
        }
    }

    private boolean titleKey(int k) {
        String[] it = hasSave ? TITLE_CONT : TITLE_NEW;
        int n = nav(k);
        if (n == -1) {
            sel = (sel + it.length - 1) % it.length;
        } else if (n == 1) {
            sel = (sel + 1) % it.length;
        } else if (n == 2) {
            String c = it[sel];
            if (c == TITLE_CONT[0]) {
                sim.newGame();
                if (!store.load(sim)) {
                    sim.newGame();
                }
                sim.autoCam = store.autoCam;
                play();
            } else if (c == TITLE_NEW[0]) {
                if (hasSave) {
                    menu(ST_NEWQ, 1);
                    back = ST_TITLE;
                } else {
                    startNew();
                }
            } else if (c == TITLE_NEW[1]) {
                startTower();
            } else if (c == TITLE_NEW[2]) {
                back = ST_TITLE;
                page = 0;
                state = ST_HELP;
            } else if (c == TITLE_NEW[3]) {
                back = ST_TITLE;
                menu(ST_OPT, 0);
            } else {
                return true;
            }
        }
        return false;
    }

    void startTower() {
        sim.startTower((int) (System.currentTimeMillis() ^ (store.towerRuns * 7919 + 13)));
        sim.autoCam = store.autoCam;
        play();
    }

    private void startNew() {
        sim.newGame();
        sim.autoCam = store.autoCam;
        store.save(sim);
        hasSave = true;
        play();
    }

    void play() {
        state = ST_PLAY;
        held = 0;
        tapped = 0;
        sim.quietT = 0;
        ui.warm();
        needRender = true;
    }

    void pause() {
        menu(ST_PAUSE, 0);
    }

    /** Открыть меню st: фон рисуется заново один раз. */
    void menu(int st, int s) {
        state = st;
        sel = s;
        bgDone = false;
        needRender = true;
        held = 0;
        tapped = 0;
    }

    // ================= клавиши =================

    /** Клавиша -> бит боя (сначала цифры: 2/4/6/8/5 у телефона ещё и «игровые действия»). */
    int bits(int k) {
        switch (k) {
            case Canvas.KEY_NUM2:
                return Sim.K_UP;
            case Canvas.KEY_NUM8:
                return Sim.K_DOWN;
            case Canvas.KEY_NUM4:
                return Sim.K_LEFT;
            case Canvas.KEY_NUM6:
                return Sim.K_RIGHT;
            case Canvas.KEY_NUM5:
                return Sim.K_ATK;
            case Canvas.KEY_NUM3:
                return Sim.K_HEAVY;
            case Canvas.KEY_NUM0:
                return Sim.K_ROLL;
            case Canvas.KEY_NUM1:
                return Sim.K_HEAL;
            case Canvas.KEY_NUM7:
                return Sim.K_CAML;
            case Canvas.KEY_NUM9:
                return Sim.K_CAMR;
            case Canvas.KEY_STAR:
                return Sim.K_LOCK;
            case Canvas.KEY_POUND:
                return Sim.K_BLOCK;
            case -1:
                return Sim.K_UP;
            case -2:
                return Sim.K_DOWN;
            case -3:
                return Sim.K_CAML;
            case -4:
                return Sim.K_CAMR;
            case -5:
                return Sim.K_ATK;
            default:
                break;
        }
        if (k < 0 && k != -6 && k != -7) {
            try {
                switch (getGameAction(k)) {
                    case UP:
                        return Sim.K_UP;
                    case DOWN:
                        return Sim.K_DOWN;
                    case LEFT:
                        return Sim.K_CAML;
                    case RIGHT:
                        return Sim.K_CAMR;
                    case FIRE:
                        return Sim.K_ATK;
                    default:
                        break;
                }
            } catch (Throwable e) {
                // неизвестный код
            }
        }
        return 0;
    }

    /** Меню: -1 вверх, 1 вниз, 2 выбрать, 3 назад, 4 влево, 5 вправо, 0 - другое. */
    int nav(int k) {
        if (k == Canvas.KEY_NUM2 || k == -1) {
            return -1;
        }
        if (k == Canvas.KEY_NUM8 || k == -2) {
            return 1;
        }
        if (k == Canvas.KEY_NUM5 || k == -5 || k == -6) {
            return 2;
        }
        if (k == -7 || k == Canvas.KEY_STAR) {
            return 3;
        }
        if (k == Canvas.KEY_NUM4 || k == -3) {
            return 4;
        }
        if (k == Canvas.KEY_NUM6 || k == -4) {
            return 5;
        }
        if (k < 0) {
            try {
                int g = getGameAction(k);
                return g == UP ? -1 : g == DOWN ? 1 : g == FIRE ? 2 : g == LEFT ? 4 : g == RIGHT ? 5 : 0;
            } catch (Throwable e) {
                return 0;
            }
        }
        return 0;
    }

    protected void keyPressed(int k) {
        boolean exit = false;
        synchronized (lock) {
            idle = 0;
            sim.quietT = 0;
            switch (state) {
                case ST_PLAY:
                    if (k == -7) {
                        pause();
                    } else if (k == -6) {
                        state = ST_STATUS;
                        needRender = true;
                    } else {
                        int b = bits(k);
                        held |= b;
                        tapped |= b;
                    }
                    break;
                case ST_TITLE:
                    exit = titleKey(k);
                    needRender = true;
                    break;
                case ST_DEAD:
                    if (deadK >= 20) {
                        if (sim.tower && nav(k) == 3) {
                            title();
                        } else if (nav(k) == 2 || k == Canvas.KEY_NUM0) {
                            if (sim.tower) {
                                startTower();
                            } else {
                                sim.revive();
                                store.save(sim);
                                play();
                            }
                        }
                    }
                    break;
                case ST_HELP: {
                    int n = nav(k);
                    if (n == 1 || n == 5) {
                        page = (page + 1) % HELP.length;
                    } else if (n == -1 || n == 4) {
                        page = (page + HELP.length - 1) % HELP.length;
                    } else if (n == 2 || n == 3) {
                        leave();
                    }
                    needRender = true;
                    break;
                }
                case ST_STATUS:
                    state = ST_PLAY;
                    needRender = true;
                    break;
                default:
                    exit = menuKey(k);
            }
            lock.notifyAll();
        }
        if (exit && host != null) {
            host.exitGame();
        }
    }

    protected void keyRepeated(int k) {
        synchronized (lock) {
            if (state != ST_PLAY && state != ST_DEAD) {
                int n = nav(k);
                if (n == -1 || n == 1) {
                    keyPressed(k);
                }
            }
        }
    }

    protected void keyReleased(int k) {
        synchronized (lock) {
            held &= ~bits(k);
        }
    }

    /** Вернуться из справки/настроек туда, откуда пришли. */
    private void leave() {
        if (back == ST_TITLE) {
            title();
        } else {
            menu(ST_PAUSE, back == ST_PAUSE ? 4 : 0);
        }
    }

    // ================= меню =================

    private static final String[] PAUSE = {"Продолжить", "Снаряжение", "Состояние", "Настройки", "Справка", "Выйти в меню"};
    private static final String[] REST = {"Раздуть пламя (уровень)", "Заточить оружие", "Перенестись", "Встать"};
    private final String[] items = new String[8];

    private void menuPanel() {
        Sim s = sim;
        switch (state) {
            case ST_PAUSE:
                ui.panel("Пауза", PAUSE, PAUSE.length, sel, Defs.WEAPON[s.weapon] + upgText(s.weapon));
                return;
            case ST_REST:
                ui.panel(World.REST_NAME[s.rest], REST, REST.length, sel, "Живица: " + s.flasks + "  Искры: "
                    + s.sparks);
                return;
            case ST_LEVEL: {
                String[] nm = {"Здоровье", "Выносливость", "Сила"};
                for (int i = 0; i < 3; i++) {
                    items[i] = nm[i] + ": " + s.lv[i];
                }
                items[3] = "Назад";
                ui.panel("Уровень " + s.level(), items, 4, sel, "Цена: " + s.nextCost() + "  есть: " + s.sparks);
                return;
            }
            case ST_EQUIP: {
                for (int i = 0; i < 4; i++) {
                    items[i] = (s.weapons & (1 << i)) != 0 ? (i == s.weapon ? "* " : "  ") + Defs.WEAPON[i] + upgText(i)
                        : "  - не найдено -";
                }
                items[4] = "Назад";
                String foot = sel < 4 && (s.weapons & (1 << sel)) != 0 ? Defs.WEAPON_INFO[sel]
                    : "Живица " + s.flasks + "/" + s.flasksMax + ", кремень " + s.flint;
                ui.panel("Снаряжение", items, 5, sel, foot);
                return;
            }
            case ST_SHARP: {
                for (int i = 0; i < 4; i++) {
                    items[i] = (s.weapons & (1 << i)) != 0 ? Defs.WEAPON[i] + upgText(i) : "  -";
                }
                items[4] = "Назад";
                ui.panel("Заточка (кремень: " + s.flint + ")", items, 5, sel, "+12% урона за ступень, до +3");
                return;
            }
            case ST_TRAVEL: {
                for (int i = 0; i < 3; i++) {
                    items[i] = (s.litMask & (1 << i)) != 0 ? World.REST_NAME[i] : "  - не зажжён -";
                }
                items[3] = "Назад";
                ui.panel("Перенестись", items, 4, sel, null);
                return;
            }
            case ST_OPT: {
                items[0] = "Экономия: " + (store.eco ? "да (15 к/с)" : "нет");
                items[1] = "Камера сама: " + (s.autoCam ? "да" : "нет");
                items[2] = "Звук: " + (store.sound ? "да" : "нет");
                items[3] = "Свет: " + (rend.smooth ? "плавный" : "пиксель");
                items[4] = "Назад";
                ui.panel("Настройки", items, 5, sel, null);
                return;
            }
            case ST_NEWQ: {
                items[0] = "Да, начать заново";
                items[1] = "Нет";
                ui.panel("Стереть сохранение?", items, 2, sel, null);
                return;
            }
            case ST_END: {
                items[0] = "Дальше";
                ui.panel("Острог затих", items, 1, 0, "Гибелей: " + s.deaths + ", уровень " + s.level());
                return;
            }
            case ST_BOON: {
                boolean nextBoss = ((s.towerFloor + 1) % 3) == 0;
                for (int i = 0; i < 3; i++) {
                    int b = s.offer[i];
                    items[i] = Sim.BOON_NAME[b] + (s.boon[b] > 0 ? " +" + s.boon[b] : "");
                }
                String title;
                if (nextBoss) {
                    int bk = (((s.towerFloor + 1) / 3) - 1) % 3;
                    title = "Дальше: " + (bk == 0 ? "Звонарь" : bk == 1 ? "Стражи" : "Хозяйка");
                } else {
                    int h = s.offerHall[sel];
                    title = "Зал " + s.towerFloor + " -> "
                        + (h == Sim.TH_ROUTE ? "Поход" : h == Sim.TH_ELITE ? "Элита" : h == Sim.TH_REST ? "Светец" : "Зал");
                }
                ui.panel(title, items, 3, sel, Sim.BOON_DESC[s.offer[sel]]);
                return;
            }
            default:
        }
    }

    private String upgText(int w) {
        int u = sim.upg[w];
        return u > 0 ? " +" + u : "";
    }

    private int menuSize() {
        switch (state) {
            case ST_PAUSE:
                return PAUSE.length;
            case ST_REST:
                return REST.length;
            case ST_LEVEL:
            case ST_TRAVEL:
                return 4;
            case ST_OPT:
            case ST_EQUIP:
            case ST_SHARP:
                return 5;
            case ST_NEWQ:
                return 2;
            case ST_BOON:
                return 3;
            default:
                return 1;
        }
    }

    /** Нажатие в меню; true - выйти из игры. */
    private boolean menuKey(int k) {
        int n = nav(k);
        int sz = menuSize();
        if (n == -1 || n == 1) {
            sel = (sel + sz + n) % sz;
            partial = true;
            return false;
        }
        if (n == 3) {
            // назад
            switch (state) {
                case ST_PAUSE:
                case ST_REST:
                case ST_END:
                    play();
                    break;
                case ST_LEVEL:
                case ST_SHARP:
                case ST_TRAVEL:
                    menu(ST_REST, state == ST_LEVEL ? 0 : state == ST_SHARP ? 1 : 2);
                    break;
                case ST_OPT:
                case ST_NEWQ:
                    leave();
                    break;
                case ST_BOON:
                    break;
                default:
                    menu(ST_PAUSE, 0);
            }
            return false;
        }
        if (n != 2) {
            return false;
        }
        Sim s = sim;
        partial = true;
        switch (state) {
            case ST_PAUSE:
                switch (sel) {
                    case 0:
                        play();
                        break;
                    case 1:
                        menu(ST_EQUIP, s.weapon);
                        break;
                    case 2:
                        state = ST_STATUS;
                        needRender = true;
                        break;
                    case 3:
                        back = ST_PAUSE;
                        menu(ST_OPT, 0);
                        break;
                    case 4:
                        back = ST_PAUSE;
                        page = 0;
                        state = ST_HELP;
                        needRender = true;
                        break;
                    default:
                        if (!s.tower) {
                            store.save(s);
                        }
                        return true;
                }
                break;
            case ST_REST:
                if (sel == 0) {
                    menu(ST_LEVEL, 0);
                } else if (sel == 1) {
                    menu(ST_SHARP, s.weapon);
                } else if (sel == 2) {
                    menu(ST_TRAVEL, s.rest);
                } else {
                    play();
                }
                break;
            case ST_LEVEL:
                if (sel == 3) {
                    menu(ST_REST, 0);
                } else if (s.levelUp(sel)) {
                    store.save(s);
                }
                break;
            case ST_EQUIP:
                if (sel == 4) {
                    menu(ST_PAUSE, 1);
                } else {
                    s.equip(sel);
                }
                break;
            case ST_SHARP:
                if (sel == 4) {
                    menu(ST_REST, 1);
                } else if (s.sharpen(sel)) {
                    store.save(s);
                }
                break;
            case ST_TRAVEL:
                if (sel == 3) {
                    menu(ST_REST, 2);
                } else if (s.travel(sel)) {
                    store.save(s);
                    menu(ST_REST, 0);
                }
                break;
            case ST_OPT:
                if (sel == 0) {
                    store.eco = !store.eco;
                } else if (sel == 1) {
                    s.autoCam = !s.autoCam;
                    store.autoCam = s.autoCam;
                } else if (sel == 2) {
                    store.sound = !store.sound;
                } else if (sel == 3) {
                    rend.smooth = !rend.smooth;
                    Rend.smoothOpt = rend.smooth;
                    bgDone = false;
                    partial = false;
                    needRender = true;
                } else {
                    leave();
                }
                if (sel < 3 && back != ST_TITLE && !s.tower) {
                    store.save(s);
                }
                break;
            case ST_BOON:
                s.pickBoon(sel);
                play();
                break;
            case ST_NEWQ:
                if (sel == 0) {
                    startNew();
                } else {
                    title();
                }
                break;
            case ST_END:
                play();
                break;
            default:
        }
        return false;
    }

    // ================= справка и состояние =================

    static final String[][] HELP = {
        {">Управление", "2 8 4 6 - идти", "  (от камеры)", "7 9 - камера,", "джойстик <> - камера,",
            "  в захвате - шаг вбок", "5 - удар (держать / 3", "  - тяжёлый)", "0 - перекат", "  без стрелки - отскок"},
        {">Управление (2)", "# - блок", "  вовремя - отвод", "* - захват цели,", "  ещё * - другая",
            "1 - живица (лечит)", "5 у светца, ворот,", "  двери - действие", "Лев. софт - состояние",
            "Прав. софт - меню"},
        {">Бой", "Удар, перекат, блок", "тратят выносливость", "(зелёная полоса).", "Стоишь - копится.",
            "Перекат: 0.36 с", "  неуязвимости.", "После удара враг", "  открыт - бей."},
        {">Замах врага", "Оружие светится", "  жёлтым - замах.", "Белая вспышка и", "  звук - удар через",
            "  полсекунды.", "Красный - только", "  перекатом, блок", "  не держит."},
        {">Отвод и добивание", "# за 0.3 с до удара -", "  отвод: ни урона,", "  ни траты.",
            "Пепельник открыт:", "  5 - добить (x3).", "Сзади к спокойному:", "  5 - в спину (x3,", "  засапожник x5)."},
        {">Светцы и искры", "Враги дают искры.", "5 у светца: отдых,", "  живица, сохранение;",
            "  враги встают.", "У светца: уровень,", "  заточка, перенос.", "Пал - искры там.", "  Дойди - вернёшь,",
            "  пади снова - сгорят."},
        {">Острог", "Каменный Яр сгорел", "в Пепельную ночь.", "Набат держит павших", "на ногах.",
            "Звонарь - за завесой", "на звоннице, под ним", "штольня и Хозяйка.", "Решётку и засов", "открывают изнутри."},
    };

    private void help() {
        ui.page(HELP[page][0].substring(1) + "  " + (page + 1) + "/" + HELP.length, tail(HELP[page]), 0,
            "4/6 листать, 5 - назад");
    }

    private static String[] tail(String[] a) {
        String[] r = new String[a.length - 1];
        System.arraycopy(a, 1, r, 0, r.length);
        return r;
    }

    private void status() {
        Sim s = sim;
        Actor p = s.pl;
        String[] l = {
            ">Уровень " + s.level() + ", искры " + s.sparks,
            "Здоровье " + p.hp + "/" + p.hpMax + " (" + s.lv[0] + ")",
            "Выносливость " + s.stMax() + " (" + s.lv[1] + ")",
            "Сила " + s.lv[2] + ": урон +" + (Defs.STR_PCT * s.lv[2]) + "%",
            "Оружие: " + Defs.WEAPON[s.weapon] + upgText(s.weapon),
            "Живица " + s.flasks + "/" + s.flasksMax + ", кремень " + s.flint,
            ">" + World.REGION[s.region],
            "Светец: " + World.REST_NAME[s.rest],
            s.dropOn ? "Искры ждут: " + s.dropAmt : "Потерянных искр нет",
            "Гибелей: " + s.deaths,
            ((s.bossDead & 1) != 0 ? "Звонарь повержен" : "Звонарь ждёт"),
        };
        ui.page("Состояние", l, 0, "любая клавиша - назад");
    }

    // ================= звук =================

    /** Короткие тоны: предупреждение о замахе, попадание, боль, блок, отвод, светец, гибель. */
    private void sound(int sfx) {
        if (mute || soundBroken || !store.sound) {
            return;
        }
        int note, ms;
        if ((sfx & Sim.SFX_DIE) != 0) {
            note = 38;
            ms = 500;
        } else if ((sfx & Sim.SFX_PARRY) != 0) {
            note = 91;
            ms = 70;
        } else if ((sfx & Sim.SFX_WARN) != 0) {
            note = 86;
            ms = 50;
        } else if ((sfx & Sim.SFX_HURT) != 0) {
            note = 43;
            ms = 90;
        } else if ((sfx & Sim.SFX_HIT) != 0) {
            note = 52;
            ms = 40;
        } else if ((sfx & Sim.SFX_GUARD) != 0) {
            note = 64;
            ms = 40;
        } else if ((sfx & Sim.SFX_REST) != 0) {
            note = 72;
            ms = 250;
        } else {
            note = 45;
            ms = 300;
        }
        try {
            Manager.playTone(note, ms, 60);
        } catch (Throwable e) {
            soundBroken = true;
        }
    }
}
