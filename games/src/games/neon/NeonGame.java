package games.neon;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

import games.Game;
import games.GameHost;
import games.Main;
import games.racecore.CarSpec;
import games.racecore.Hud;
import games.racecore.Mth;
import games.racecore.Surf;

/**
 * «Неонград» - ночные уличные гонки: экран, клавиши, цикл. Заезд - Race (шаг 1/50 с), город -
 * City, 3D - View, надписи и цифры поверх - Hud (в тот же массив кадра), карьера и гараж - Career.
 *
 * Цикл бережёт батарею (как «Ралли»):
 *   заезд - до 33 кадров/с, с «Экономией» - 20;
 *   титул (за меню едет показ) - 10 кадров/с, через 20 с без нажатий показ замирает;
 *   карта, гараж, пауза, итоги, настройки, помощь - кадр только по нажатию, поток спит в wait();
 *   там, где меняется только полоса экрана (пункт меню, панель гаража), - перерисовка и вывод
 *   только этой полосы: repaint(x, y, w, h) на телефоне ~0.6 мс + 0.07 мс на строку вместо 12 мс;
 *   игра скрыта - поток спит.
 */
public final class NeonGame extends Canvas implements Game, Main.Init, Runnable {
    static final int S_TITLE = 0, S_MAP = 1, S_GARAGE = 2, S_COUNT = 3, S_RACE = 4, S_PAUSE = 5, S_FINISH = 6,
        S_RESULT = 7, S_OPT = 8, S_HELP = 9;
    static final int W = View.W, H = View.H;
    static final int C_TEXT = 0xFFFFFF, C_DIM = 0xA8B0C8, C_YEL = 0xFFE040, C_GOOD = 0x60FF70, C_BAD = 0xFF5050,
        C_SEL = 0xD0208C, C_CYAN = 0x30E8FF, C_PANEL = 0x0C0A18, C_NITRO = 0x3070FF;
    static final int DEMO_IDLE = 20 * Car.HZ;
    static final int P_RACE = 30, P_ECO = 50, P_DEMO = 100;

    private final Object lock = new Object();
    private GameHost host;
    private volatile boolean running;
    boolean hidden;

    final View view = new View();
    final Hud hud = new Hud(view.fb);
    final Career career = new Career();

    int state = S_TITLE;
    Race race;
    /** Событие карьеры текущего заезда. */
    int ev;
    int sel, dist, tab;
    int held, tapped;
    /** Нужен кадр; только полоса строк [py0, py1) (без 3D). */
    boolean needRender = true, partial;
    int py0, py1;
    /** Выведено на экран: полос - строк всего (для теста батареи). */
    int count, finishWait, idle;
    int frames, blits, bandRows;
    /** Сообщение заезда. */
    private String msg;
    private int msgT, msgCol;
    /** Итог заезда: место, деньги. */
    int resPlace, resMoney, resRep;
    boolean resNew;
    // гараж
    private City gCity;
    private Car gCar;
    private int gPrev = -1;
    private int[] gStat, gStat0;
    private final java.util.Hashtable perf = new java.util.Hashtable();
    private City strip;
    // карта трассы (мини)
    private int[] mapX, mapY;
    private int mapN, mapW, mapH;
    private int confirm;

    public NeonGame() {
    }

    public void init(GameHost h) {
        host = h;
        setFullScreenMode(true);
        career.load();
        title();
    }

    // ================= жизнь =================

    public void start() {
        running = true;
        new Thread(this).start();
    }

    public void stop() {
        synchronized (lock) {
            running = false;
            career.save();
            lock.notifyAll();
        }
    }

    int period() {
        if (hidden) {
            return 0;
        }
        switch (state) {
            case S_COUNT:
            case S_RACE:
                return career.eco ? P_ECO : P_RACE;
            case S_FINISH:
                return finishWait > 0 ? (career.eco ? P_ECO : P_RACE) : 0;
            case S_TITLE:
                return idle < DEMO_IDLE ? P_DEMO : 0;
            default:
                return 0;
        }
    }

    public void run() {
        long last = System.currentTimeMillis();
        long acc = 0, lastFrame = 0;
        while (running) {
            boolean draw;
            boolean part;
            int y0, y1;
            int per;
            long t0;
            synchronized (lock) {
                while (running && (hidden || (period() == 0 && !needRender))) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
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
                    if (acc > 5 * Car.STEP_MS) {
                        acc = 5 * Car.STEP_MS;
                    }
                    while (acc >= Car.STEP_MS) {
                        tick();
                        acc -= Car.STEP_MS;
                    }
                } else {
                    acc = 0;
                }
                last = t0;
                draw = needRender || (per > 0 && t0 - lastFrame >= per - 2);
                part = partial && per == 0;
                y0 = py0;
                y1 = py1;
                if (draw) {
                    frame();
                    lastFrame = t0;
                }
            }
            if (draw) {
                blits++;
                int ox = (getWidth() - W) / 2, oy = (getHeight() - H) / 2;
                if (part) {
                    bandRows += y1 - y0;
                    repaint(ox, oy + y0, W, y1 - y0);
                } else {
                    bandRows += H;
                    repaint();
                }
                serviceRepaints();
            }
            if (per > 0) {
                long dt = System.currentTimeMillis() - t0;
                try {
                    Thread.sleep(Math.max(2, per - dt));
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    protected void hideNotify() {
        synchronized (lock) {
            held = 0;
            tapped = 0;
            hidden = true;
            if (state == S_RACE || state == S_COUNT) {
                pause();
            }
        }
    }

    protected void showNotify() {
        synchronized (lock) {
            hidden = false;
            full();
            lock.notifyAll();
        }
    }

    protected void paint(Graphics g) {
        synchronized (lock) {
            if (needRender) {
                frame();
            }
            int ox = (getWidth() - W) / 2, oy = (getHeight() - H) / 2;
            int cy = g.getClipY() - oy, chh = g.getClipHeight();
            if (cy > 0 || chh < H) {
                // частичный вывод: только строки полосы
                int a = Math.max(0, cy), b = Math.min(H, cy + chh);
                if (b > a) {
                    g.drawRGB(view.fb, a * W, W, ox, oy + a, W, b - a, false);
                }
            } else {
                g.drawRGB(view.fb, 0, W, ox, oy, W, H, false);
            }
        }
    }

    /** Нужен весь кадр. */
    void full() {
        needRender = true;
        partial = false;
    }

    /** Нужна только полоса строк [a, b) (панель без 3D). */
    void band(int a, int b) {
        if (needRender && !partial) {
            return;
        }
        if (needRender) {
            py0 = Math.min(py0, a);
            py1 = Math.max(py1, b);
        } else {
            needRender = true;
            partial = true;
            py0 = a;
            py1 = b;
        }
    }

    // ================= экраны =================

    /** Титул: показ - соперники центра едут по кольцу. */
    void title() {
        state = S_TITLE;
        sel = 0;
        demo();
        idle = 0;
        full();
    }

    private void demo() {
        City t = new City(City.CENTER, City.LOOP);
        view.setCity(t);
        Car[] rv = new Car[3];
        Ai[] ai = new Ai[3];
        for (int k = 0; k < 3; k++) {
            rv[k] = new Car(t, Career.rivalSpec(City.CENTER * Career.EV_PER, k, false), k + 1);
            rv[k].glow = Tune.GLOW[1 + k];
            ai[k] = new Ai(40000 + k * 1500);
        }
        CarSpec ps = career.spec();
        Car p = new Car(t, ps, 0);
        p.glow = Tune.GLOW[career.col[career.car][Tune.C_GLOW]];
        race = new Race(t, Race.CIRCUIT, p, rv, ai, false);
        demoAi = new Ai(42000);
        demoAi.band = false;
        makeMap(t);
        view.resetCam();
        for (int i = 0; i < 40; i++) {
            view.follow(p);
        }
    }

    private Ai demoAi;

    void map() {
        state = S_MAP;
        if (!career.districtOpen(dist)) {
            dist = 0;
        }
        full();
    }

    void garage() {
        state = S_GARAGE;
        tab = 0;
        sel = career.car;
        gPrev = -1;
        if (gCity == null) {
            gCity = new City(City.CENTER, City.SPRINT);
        }
        view.setCity(gCity);
        gCar = null;
        showCar();
        full();
    }

    /** Машина гаража на улице центра у вывески; камера спереди-сбоку. */
    private void showCar() {
        int c = tab == 0 ? sel : career.car;
        int[] l = career.lv[c], cl = career.col[c];
        gCar = new Car(gCity, Tune.spec(c, l, cl), 0);
        gCar.glow = Tune.GLOW[cl[Tune.C_GLOW]];
        gCar.put(gCity.start + 36, 0);
        view.showroom(gCar, -0x22000000);
    }

    /** Новый заезд события ev. */
    void startRace(int e) {
        ev = e;
        race = career.makeRace(e);
        race.cars[0].phys = Car.playerPhys;
        view.setCity(race.t);
        makeMap(race.t);
        held = 0;
        tapped = 0;
        count = 0;
        msgT = 0;
        state = S_COUNT;
        warmLabels();
        view.resetCam();
        for (int i = 0; i < 40; i++) {
            view.follow(race.cars[0]);
        }
        full();
    }

    void pause() {
        state = S_PAUSE;
        sel = 0;
        full();
    }

    // ================= шаг =================

    void tick() {
        if (period() > 0) {
            needRender = true;
            partial = false;
        }
        view.tick++;
        switch (state) {
            case S_TITLE: {
                if (idle >= DEMO_IDLE) {
                    return;
                }
                idle++;
                Race r = race;
                if (r.over || r.steps > 60 * Car.HZ) {
                    demo();
                    return;
                }
                r.step(demoAi.input(r.cars[0], r));
                view.follow(r.cars[0]);
                return;
            }
            case S_COUNT:
                count++;
                race.countStep(held | tapped);
                tapped = 0;
                view.follow(race.cars[0]);
                if (count >= 3 * Car.HZ) {
                    state = S_RACE;
                    race.go();
                    say(M_GO, C_GOOD);
                }
                return;
            case S_RACE:
                raceStep();
                return;
            case S_FINISH:
                if (finishWait > 0) {
                    Car p = race.cars[0];
                    race.step(demoAi == null ? 0 : demoAi.input(p, race) & ~(Car.K_NITRO | Car.K_RESET));
                    view.follow(p);
                    if (--finishWait == 0) {
                        results();
                    }
                }
                return;
            default:
        }
    }

    /** Клавиши шага: «газ сам» (как в «Ралли»), драг - газ всегда, касания - только нажатием. */
    int input() {
        int in = (held & ~(Car.K_UP | Car.K_DOWN | Car.K_NITRO | Car.K_RESET)) | tapped;
        tapped = 0;
        Car c = race.cars[0];
        if (race.mode == Race.DRAG) {
            in |= Car.K_GAS;
            in &= ~Car.K_BRAKE;
        } else {
            in &= ~(Car.K_UP | Car.K_DOWN);
            if (career.autoGas && (in & Car.K_BRAKE) == 0
                    && Mth.abs(c.alphaR) <= Mth.mul(Mth.mul(Surf.PEAK[c.surf], c.sp.rearPeak), Mth.ONE * 3 / 2)) {
                in |= Car.K_GAS;
            }
        }
        return in;
    }

    private void raceStep() {
        Race r = race;
        int in = input();
        int lap = r.lap;
        Car p = r.cars[0];
        int bt = p.bottles;
        int lost = r.drift.lostT, bank = r.drift.bankT;
        r.step(in);
        view.follow(p);
        if (msgT > 0) {
            msgT--;
        }
        if (p.hit > 3 * Mth.ONE || p.bump == 2) {
            say(M_HIT, C_BAD);
        }
        if (p.bottles < bt) {
            say(M_NITRO, C_CYAN);
        }
        if (r.lap != lap && r.lap < r.t.laps) {
            say(r.lap == r.t.laps - 1 ? M_LAST : M_LAP, C_YEL);
        }
        if (r.mode == Race.DRIFT) {
            if (r.drift.lostT > lost) {
                say(M_LOST, C_BAD);
            } else if (r.drift.bankT > bank) {
                say(M_BANK, C_GOOD);
            }
        }
        if (r.over) {
            state = S_FINISH;
            finishWait = 2 * Car.HZ;
            if (demoAi == null) {
                demoAi = new Ai(42000);
            }
            demoAi.band = false;
            say(r.cars[0].finished || r.mode == Race.DRIFT ? M_FIN : M_TIME, C_YEL);
        }
    }

    void say(String m, int col) {
        msg = m;
        msgT = Car.HZ * 3 / 2;
        msgCol = col;
    }

    /** Итоги: место, деньги, уважение, запись. */
    void results() {
        Race r = race;
        resPlace = career.placeOf(ev, r);
        int old = career.place[ev];
        resRep = Career.repFor(ev, resPlace);
        resMoney = career.award(ev, resPlace, r.mode == Race.DRIFT ? r.drift.total : 0);
        resNew = old == 0 || resPlace < old;
        career.save();
        state = S_RESULT;
        sel = 0;
        full();
    }

    // ================= клавиши =================

    int bits(int k) {
        boolean drag = race != null && race.mode == Race.DRAG && (state == S_RACE || state == S_COUNT);
        switch (k) {
            case KEY_NUM4: return Car.K_LEFT;
            case KEY_NUM6: return Car.K_RIGHT;
            case KEY_NUM2: return drag ? Car.K_GAS | Car.K_UP : Car.K_GAS;
            case KEY_NUM8: return drag ? Car.K_DOWN : Car.K_BRAKE;
            case KEY_NUM5: case KEY_NUM0: return drag ? Car.K_NITRO : Car.K_HAND;
            case KEY_NUM1: return drag ? Car.K_LEFT : Car.K_LEFT | Car.K_GAS;
            case KEY_NUM3: return drag ? Car.K_RIGHT : Car.K_RIGHT | Car.K_GAS;
            case KEY_NUM7: return Car.K_LEFT | (drag ? 0 : Car.K_HAND);
            case KEY_NUM9: return Car.K_RIGHT | (drag ? 0 : Car.K_HAND);
            case KEY_POUND: return drag ? Car.K_UP : Car.K_NITRO;
            case -3: return Car.K_LEFT;
            case -4: return Car.K_RIGHT;
            case -1: return drag ? Car.K_GAS | Car.K_UP : Car.K_GAS;
            case -2: return drag ? Car.K_DOWN : Car.K_BRAKE;
            case -5: return drag ? Car.K_NITRO : Car.K_HAND;
            default:
        }
        if (k < -7) {
            try {
                switch (getGameAction(k)) {
                    case LEFT: return Car.K_LEFT;
                    case RIGHT: return Car.K_RIGHT;
                    case UP: return drag ? Car.K_GAS | Car.K_UP : Car.K_GAS;
                    case DOWN: return drag ? Car.K_DOWN : Car.K_BRAKE;
                    case FIRE: return drag ? Car.K_NITRO : Car.K_HAND;
                    default:
                }
            } catch (Exception e) {
                // неизвестный код
            }
        }
        return 0;
    }

    /** Меню: -1 вверх, 1 вниз, 2 выбрать, 3 назад, 4/5 влево/вправо, 6/7 - вкладка назад/вперёд (1/3). */
    int nav(int k) {
        switch (k) {
            case -1: case KEY_NUM2: return -1;
            case -2: case KEY_NUM8: return 1;
            case -5: case -6: case KEY_NUM5: return 2;
            case -7: return 3;
            case -3: case KEY_NUM4: return 4;
            case -4: case KEY_NUM6: return 5;
            case KEY_NUM1: case KEY_STAR: return 6;
            case KEY_NUM3: case KEY_POUND: return 7;
            default:
        }
        if (k < -7) {
            try {
                switch (getGameAction(k)) {
                    case UP: return -1;
                    case DOWN: return 1;
                    case FIRE: return 2;
                    case LEFT: return 4;
                    case RIGHT: return 5;
                    default:
                }
            } catch (Exception e) {
                // неизвестный код
            }
        }
        return 0;
    }

    protected void keyPressed(int k) {
        boolean exit = false;
        synchronized (lock) {
            idle = 0;
            switch (state) {
                case S_COUNT:
                case S_RACE:
                    if (k == -7 || k == -6) {
                        pause();
                    } else if (k == KEY_STAR) {
                        if (state == S_RACE) {
                            tapped |= Car.K_RESET;
                        }
                    } else {
                        int b = bits(k);
                        held |= b;
                        tapped |= b;
                    }
                    break;
                case S_TITLE:
                    exit = titleKey(k);
                    break;
                case S_MAP:
                    mapKey(k);
                    break;
                case S_GARAGE:
                    garageKey(k);
                    break;
                case S_OPT:
                    optKey(k);
                    break;
                case S_PAUSE:
                    exit = pauseKey(k);
                    break;
                case S_RESULT:
                    resultKey(k);
                    break;
                case S_HELP:
                    title();
                    sel = 3;
                    break;
                default:
            }
            lock.notifyAll();
        }
        if (exit && host != null) {
            host.exitGame();
        }
    }

    protected void keyRepeated(int k) {
        synchronized (lock) {
            if (state == S_MAP || state == S_GARAGE || state == S_OPT || state == S_PAUSE || state == S_RESULT
                    || state == S_TITLE) {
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

    static final String[] TITLE_MENU = {"Карьера", "Гараж", "Настройки", "Как играть", "Выход"};

    /** Строки меню титула (для полосы). */
    private int menuTop(int n) {
        return H - n * (hud.lineH(Hud.BOLD) + 2) - 4;
    }

    private boolean titleKey(int k) {
        int n = nav(k);
        int cnt = TITLE_MENU.length;
        if (n == -1 || n == 1) {
            sel = (sel + n + cnt) % cnt;
            if (period() == 0) {
                band(menuTop(cnt) - 2, H);
            } else {
                full();
            }
        } else if (n == 2) {
            switch (sel) {
                case 0:
                    map();
                    break;
                case 1:
                    garage();
                    break;
                case 2:
                    state = S_OPT;
                    sel = 0;
                    confirm = 0;
                    full();
                    break;
                case 3:
                    state = S_HELP;
                    full();
                    break;
                default:
                    return true;
            }
        } else if (n == 3) {
            return true;
        } else {
            full();
        }
        return false;
    }

    /** Полоса панели карты. */
    static final int MAP_PANEL = 66;

    private void mapKey(int k) {
        int n = nav(k);
        if (n == 4 || n == 5) {
            dist = (dist + (n == 4 ? City.ND - 1 : 1)) % City.ND;
            sel = 0;
            full();
        } else if (n == -1 || n == 1) {
            sel = (sel + n + Career.EV_PER) % Career.EV_PER;
            band(MAP_PANEL, H);
        } else if (n == 2) {
            int e = dist * Career.EV_PER + sel;
            if (career.open(e)) {
                startRace(e);
            } else {
                band(MAP_PANEL, H);
            }
        } else if (n == 3) {
            title();
        } else if (n == 6 || n == 7) {
            garage();
        }
    }

    /** Панель гаража (без 3D): строки GPANEL..H. */
    static final int GPANEL = 80, GSHIFT = 22;

    private void garageKey(int k) {
        int n = nav(k);
        if (n == 6 || n == 7) {
            tab = (tab + (n == 6 ? 2 : 1)) % 3;
            sel = tab == 0 ? career.car : 0;
            prev = career.lv[career.car][0];
            gPrev = -1;
            showCar();
            full();
            return;
        }
        if (n == 3) {
            career.save();
            map();
            return;
        }
        int c = career.car;
        if (tab == 0) {
            if (n == -1 || n == 1 || n == 4 || n == 5) {
                sel = (sel + (n == -1 || n == 4 ? Tune.NC - 1 : 1)) % Tune.NC;
                showCar();
                full();
            } else if (n == 2) {
                int r = career.pickCar(sel);
                say(r == 0 ? M_NOMONEY : r == 2 ? M_BOUGHT : M_PICKED, r == 0 ? C_BAD : C_GOOD);
                career.save();
                full();
            }
        } else if (tab == 1) {
            if (n == -1 || n == 1) {
                sel = (sel + n + Tune.NP) % Tune.NP;
                prev = career.lv[c][sel];
                band(GPANEL, H);
            } else if (n == 4 || n == 5) {
                int mx = Tune.MAXLV[sel];
                prev = Mth.clamp(prev + (n == 4 ? -1 : 1), 0, mx);
                band(GPANEL, H);
            } else if (n == 2) {
                int r = career.setPart(sel, prev);
                say(r == 0 ? M_NOMONEY : r == 2 ? M_BOUGHT : M_FITTED, r == 0 ? C_BAD : C_GOOD);
                career.save();
                showCar();
                full();
            }
        } else {
            if (n == -1 || n == 1) {
                sel = (sel + n + Tune.NCOL) % Tune.NCOL;
                band(GPANEL, H);
            } else if (n == 4 || n == 5 || n == 2) {
                int m = Tune.NCHOICE[sel];
                int[] cl = career.col[c];
                cl[sel] = (cl[sel] + (n == 4 ? m - 1 : 1)) % m;
                showCar();
                full();
            }
        }
    }

    /** Уровень детали, который сейчас смотрят (тюнинг). */
    int prev;

    static final int O_GAS = 0, O_SHIFT = 1, O_ECO = 2, O_PHYS = 3, O_NEW = 4, O_BACK = 5;

    private void optKey(int k) {
        int n = nav(k);
        if (n == -1 || n == 1) {
            sel = (sel + n + 6) % 6;
            confirm = 0;
            band(20, 140);
        } else if (n == 2 || n == 4 || n == 5) {
            if (sel == O_GAS) {
                career.autoGas = !career.autoGas;
            } else if (sel == O_SHIFT) {
                career.autoShift = !career.autoShift;
            } else if (sel == O_ECO) {
                career.eco = !career.eco;
            } else if (sel == O_PHYS) {
                Car.playerPhys = (Car.playerPhys + (n == 4 ? Car.PHYS_N - 1 : 1)) % Car.PHYS_N;
            } else if (sel == O_NEW && n == 2) {
                if (++confirm >= 2) {
                    boolean g = career.autoGas, s = career.autoShift, e = career.eco;
                    career.reset();
                    career.autoGas = g;
                    career.autoShift = s;
                    career.eco = e;
                    confirm = 0;
                }
            } else if (n == 2) {
                n = 3;
            }
            career.save();
            band(20, 145);
        }
        if (n == 3) {
            title();
            sel = 2;
        }
    }

    private String[] pauseItems() {
        return new String[] {"Продолжить", "Заново", "На карту", "Физика: " + Car.PHYS_NAME[Car.playerPhys], "Выход"};
    }

    private boolean pauseKey(int k) {
        int n = nav(k);
        if (n == -1 || n == 1) {
            sel = (sel + n + 5) % 5;
            band(42, 138);
        } else if (n == 3) {
            resume();
        } else if (sel == 3 && (n == 2 || n == 4 || n == 5)) {
            Car.playerPhys = (Car.playerPhys + (n == 4 ? Car.PHYS_N - 1 : 1)) % Car.PHYS_N;
            race.cars[0].phys = Car.playerPhys;
            band(42, 138);
        } else if (n == 2) {
            switch (sel) {
                case 0:
                    resume();
                    break;
                case 1:
                    startRace(ev);
                    break;
                case 2:
                    map();
                    break;
                default:
                    return true;
            }
        }
        return false;
    }

    private void resume() {
        held = 0;
        tapped = 0;
        state = race.steps == 0 ? S_COUNT : S_RACE;
        full();
    }

    static final String[] RES_MENU = {"На карту", "Ещё раз", "Гараж"};

    private void resultKey(int k) {
        int n = nav(k);
        if (n == -1 || n == 1) {
            sel = (sel + n + 3) % 3;
            band(H - 3 * (hud.lineH(Hud.BOLD) + 3) - 6, H);
        } else if (n == 2) {
            if (sel == 0) {
                map();
            } else if (sel == 1) {
                startRace(ev);
            } else {
                garage();
            }
        } else if (n == 3) {
            map();
        }
    }

    // ================= надписи =================

    private static final String KMH = "км/ч", M_GO = "Марш!", M_HIT = "Удар!", M_NITRO = "НИТРО", M_LAP = "Круг",
        M_LAST = "Последний круг", M_FIN = "Финиш!", M_TIME = "Время вышло", M_LOST = "Комбо сгорело",
        M_BANK = "В копилку!", M_PERF = "Идеально!", M_EARLY = "Рано", M_LATE = "Поздно", M_LGOOD = "Отличный старт",
        M_LBOG = "Провал на старте", M_LSPIN = "Пробуксовка", M_NOMONEY = "Не хватает денег", M_BOUGHT = "Куплено",
        M_PICKED = "Выбрано", M_FITTED = "Поставлено", M_SCORE = "очки", M_DRIFT = "ДРИФТ", M_GEAR = "передача";
    private static final String[] RACE_LABELS = {KMH, M_GO, M_HIT, M_NITRO, M_LAP, M_LAST, M_FIN, M_TIME, M_LOST, M_BANK,
        M_PERF, M_EARLY, M_LATE, M_LGOOD, M_LBOG, M_LSPIN, M_SCORE, M_DRIFT, M_GEAR, "x", "/", "КРУГ"};

    /** Надписи заезда - заранее, во время отсчёта не нужен drawString. */
    void warmLabels() {
        for (int i = 0; i < RACE_LABELS.length; i++) {
            hud.warm(RACE_LABELS[i], Hud.BOLD);
            hud.warm(RACE_LABELS[i], Hud.SMALL);
        }
        hud.warm(M_FIN, Hud.BIG);
        hud.warm(race.t.title(), Hud.BOLD);
        hud.warm(Career.evName(ev), Hud.BOLD);
    }

    // ================= кадр =================

    void frame() {
        boolean part = partial;
        needRender = false;
        partial = false;
        frames++;
        if (part) {
            paintBand();
            return;
        }
        switch (state) {
            case S_TITLE:
                view.render(race);
                paintTitle();
                break;
            case S_MAP:
                paintMap();
                break;
            case S_GARAGE:
                paintGarage();
                break;
            case S_COUNT:
                view.render(race);
                paintRace();
                paintCount();
                break;
            case S_RACE:
                view.render(race);
                paintRace();
                break;
            case S_FINISH:
                view.render(race);
                paintRace();
                hud.text(M_FIN, Hud.BIG, W / 2, 44, C_YEL, 1);
                break;
            case S_PAUSE:
                view.render(race);
                paintPause();
                break;
            case S_RESULT:
                paintResult();
                break;
            case S_OPT:
                paintOpt();
                break;
            case S_HELP:
                paintHelp();
                break;
            default:
        }
    }

    /** Только панель (непрозрачная): меню, список гаража, панель карты. */
    private void paintBand() {
        switch (state) {
            case S_TITLE:
                titleMenu();
                break;
            case S_MAP:
                mapPanel();
                break;
            case S_GARAGE:
                garagePanel();
                break;
            case S_PAUSE:
                pauseMenu();
                break;
            case S_RESULT:
                resultMenu();
                break;
            case S_OPT:
                optMenu();
                break;
            default:
                frame();
        }
    }

    // ---------------- заезд ----------------

    private void paintRace() {
        Hud u = hud;
        Race r = race;
        Car c = r.cars[0];
        // место и круг
        if (r.mode != Race.DRIFT) {
            int pl = r.over ? r.place(0) : r.place(0);
            u.drawNumber(pl, 3, 2, 2, pl == 1 ? C_YEL : C_TEXT, false);
            u.text("/", Hud.BOLD, 15, 4, C_DIM, 0);
            u.drawNumber(r.nc, 21, 7, 1, C_DIM, false);
        }
        if (r.t.layout == City.LOOP && r.mode != Race.DRIFT) {
            u.text("КРУГ", Hud.SMALL, 3, 18, C_DIM, 0);
            u.drawNumber(r.lapShown(), 30, 20, 1, C_TEXT, false);
            u.text("/", Hud.SMALL, 37, 18, C_DIM, 0);
            u.drawNumber(r.t.laps, 42, 20, 1, C_TEXT, false);
        }
        // время
        int tm = r.mode == Race.DRIFT ? Math.max(0, Race.DRIFT_STEPS - r.steps) : r.steps;
        u.drawTime(tm, false, W - 3, 3, 1, r.mode == Race.DRIFT && tm < 10 * Car.HZ ? C_BAD : C_TEXT, true);
        if (r.mode != Race.DRAG) {
            drawMap(W - mapW - 3, 13);
        }
        // скорость
        int kw = u.textWidth(KMH, Hud.SMALL);
        u.text(KMH, Hud.SMALL, W - 2, H - u.lineH(Hud.SMALL), C_TEXT, 2);
        u.drawNumber(c.kmh(), W - 4 - kw, H - 16, 2, C_TEXT, true);
        if (r.mode == Race.DRAG) {
            dragBar(c);
        } else {
            tacho(c, 2, H - 11);
        }
        // нитро: баллоны и горящий
        nitroHud(c);
        if (r.mode == Race.DRIFT) {
            driftHud();
        }
        // сообщения
        if (r.mode == Race.DRAG) {
            if (r.shiftT > 0) {
                int g = r.shiftGrade;
                u.text(g == Race.PERFECT ? M_PERF : g == Race.EARLY ? M_EARLY : M_LATE, Hud.BOLD, W / 2, 34,
                    g == Race.PERFECT ? C_GOOD : C_BAD, 1);
            } else if (r.launchT > 0) {
                int g = r.launch;
                u.text(g == Race.GOOD ? M_LGOOD : g == Race.BOG ? M_LBOG : M_LSPIN, Hud.BOLD, W / 2, 34,
                    g == Race.GOOD ? C_GOOD : C_BAD, 1);
            }
        }
        if (msgT > 0 && msg != null) {
            u.text(msg, Hud.BOLD, W / 2, 98, msgCol, 1);
            if (msg == M_LAP) {
                int w = u.textWidth(msg, Hud.BOLD);
                u.drawNumber(r.lapShown(), W / 2 + w / 2 + 3, 101, 1, msgCol, false);
            }
        }
    }

    /** Нитро: баллоны квадратиками, горящий - полоса и «линии скорости» по краям. */
    private void nitroHud(Car c) {
        Hud u = hud;
        int y = H - 22;
        for (int k = 0; k < c.bottles; k++) {
            u.fill(3 + k * 6, y, 4, 5, C_NITRO);
            u.fill(4 + k * 6, y + 1, 2, 2, 0xA0C0FF);
        }
        if (c.burning()) {
            int w = 40 * c.nitroT / Car.NITRO_STEPS;
            u.fill(3 + c.bottles * 6, y + 1, w, 3, C_CYAN);
            int[] f = view.fb;
            int ph = view.tick;
            for (int k = 0; k < 7; k++) {
                int yy = 30 + ((k * 23 + ph * 9) % 90);
                int len = 6 + (k * 5) % 9;
                int xl = (k * 7) % 10, xr = W - 1 - (k * 11) % 10;
                for (int q = 0; q < len && yy + q < H; q++) {
                    f[(yy + q) * W + xl] = 0xB0D0FF;
                    f[(yy + q) * W + xr] = 0xB0D0FF;
                }
            }
        }
    }

    /** Передача и обороты: цифра и полоска 40 пикселей (последние 15% - красные). */
    private void tacho(Car c, int x, int y) {
        Hud u = hud;
        CarSpec sp = c.sp;
        u.drawNumber(c.gear + 1, x + 1, y, 1, C_YEL, false);
        int bx = x + 9, bw = 40;
        int v = Mth.clamp(c.rpm * bw / (sp.red + 200), 0, bw);
        int redAt = bw * 85 / 100;
        u.fill(bx, y + 2, bw, 3, 0x303040);
        u.fill(bx, y + 2, Math.min(v, redAt), 3, C_TEXT);
        if (v > redAt) {
            u.fill(bx + redAt, y + 2, v - redAt, 3, C_BAD);
        }
    }

    /** Драг: большая полоса оборотов с зелёным окном переключения (до старта - окно старта). */
    private void dragBar(Car c) {
        Hud u = hud;
        CarSpec sp = c.sp;
        int x = 22, y = H - 30, bw = W - 30, bh = 7;
        int red = sp.red + 200;
        u.drawNumber(c.gear + 1, 3, y - 4, 2, C_YEL, false);
        u.fill(x - 1, y - 1, bw + 2, bh + 2, 0x101018);
        u.fill(x, y, bw, bh, 0x282838);
        boolean pre = state == S_COUNT;
        int lo = pre ? bw * Race.LAUNCH_LO / 100 * sp.red / red : bw * sp.red / red * Race.SHIFT_LO / 100;
        int hi = pre ? bw * Race.LAUNCH_HI / 100 * sp.red / red : bw * sp.red / red * Race.SHIFT_HI / 100;
        u.fill(x + lo, y, hi - lo, bh, 0x1E6A2A);
        int rl = bw * sp.red / red;
        u.fill(x + rl, y, bw - rl, bh, 0x6A1E1E);
        int v = Mth.clamp(c.rpm * bw / red, 0, bw);
        boolean inWin = v >= lo && v <= hi;
        u.fill(x, y + 2, v, bh - 4, inWin ? C_GOOD : v > hi ? C_BAD : C_TEXT);
        u.fill(x + v - 1, y - 2, 2, bh + 4, C_YEL);
    }

    private void driftHud() {
        Hud u = hud;
        Drift d = race.drift;
        u.text(M_DRIFT, Hud.SMALL, 3, 3, C_CYAN, 0);
        u.drawNumber(d.total, 3, 14, 2, C_TEXT, false);
        if (d.pending > 0) {
            u.drawNumber(d.pending, W / 2 - 4, 36, 1, C_YEL, true);
            u.text("x", Hud.BOLD, W / 2 + 1, 33, d.mult > 1 ? C_CYAN : C_DIM, 0);
            u.drawNumber(d.mult, W / 2 + 9, 36, 1, d.mult > 1 ? C_CYAN : C_DIM, false);
            // шкала до следующего множителя
            int ph = d.chain % Drift.MULT_EVERY;
            if (d.mult < Drift.MULT_MAX) {
                u.fill(W / 2 - 20, 45, 40, 2, 0x303040);
                u.fill(W / 2 - 20, 45, ph * 40 / Drift.MULT_EVERY, 2, C_CYAN);
            }
        }
        if (d.on) {
            u.drawNumber(d.deg, W - 4, H - 30, 1, C_CYAN, true);
        }
    }

    private void paintCount() {
        Race r = race;
        int left = 3 * Car.HZ - count;
        int d = (left + Car.HZ - 1) / Car.HZ;
        hud.text(Career.evName(ev), Hud.BOLD, W / 2, 22, C_TEXT, 1);
        if (r.mode == Race.DRAG) {
            // «ёлка»: три жёлтых по секундам, потом зелёный
            for (int k = 0; k < 3; k++) {
                boolean on = 3 - k >= d && left > 0;
                circle(W / 2, 46 + k * 12, 4, on ? 0xFFC020 : 0x3A3020);
            }
            hud.text("держи 2 - обороты", Hud.SMALL, W / 2, 84, C_DIM, 1);
        } else {
            hud.drawNumber(d, W / 2 + 7, 37, 4, d == 1 ? C_GOOD : C_YEL, true);
        }
    }

    private void circle(int cx, int cy, int r, int col) {
        int[] f = view.fb;
        for (int y = -r; y <= r; y++) {
            for (int x = -r; x <= r; x++) {
                if (x * x + y * y <= r * r + 1) {
                    int xx = cx + x, yy = cy + y;
                    if (xx >= 0 && xx < W && yy >= 0 && yy < H) {
                        f[yy * W + xx] = col;
                    }
                }
            }
        }
    }

    // ---------------- титул ----------------

    private void paintTitle() {
        Hud u = hud;
        u.shade(0, 0, W, 34);
        u.text("НЕОНГРАД", Hud.BIG, W / 2 + 1, 4, C_SEL, 1);
        u.text("НЕОНГРАД", Hud.BIG, W / 2, 3, 0xFF7AD8, 1);
        u.text("ночные уличные гонки", Hud.SMALL, W / 2, 20, C_CYAN, 1);
        titleMenu();
    }

    private void titleMenu() {
        int n = TITLE_MENU.length;
        int lh = hud.lineH(Hud.BOLD) + 2;
        int y0 = menuTop(n);
        hud.fill(0, y0 - 2, W, H - y0 + 2, C_PANEL);
        hud.fill(0, y0 - 3, W, 1, C_SEL);
        for (int i = 0; i < n; i++) {
            int y = y0 + i * lh;
            if (i == sel) {
                hud.fill(10, y - 1, W - 20, lh, C_SEL);
            }
            hud.text(TITLE_MENU[i], Hud.BOLD, W / 2, y, i == sel ? C_TEXT : C_DIM, 1);
        }
    }

    // ---------------- карта ----------------

    /** Районы на карте: прямоугольник x, y, w, h; цвет. */
    private static final int[][] DBOX = {{4, 34, 38, 28}, {45, 17, 38, 28}, {86, 30, 38, 28}};
    private static final int[] DCOL = {0xFF9030, 0xD040FF, 0x30C0FF};

    private void paintMap() {
        Hud u = hud;
        int[] f = view.fb;
        // ночная карта: тёмная земля, вода у порта, сетка улиц
        for (int i = 0; i < W * MAP_PANEL; i++) {
            f[i] = 0x0A0C16;
        }
        for (int y = 50; y < MAP_PANEL; y++) {
            for (int x = 0; x < 30 - (y - 50); x++) {
                f[y * W + x] = 0x0C1A34;
            }
        }
        for (int y = 14; y < MAP_PANEL; y += 6) {
            u.fill(0, y, W, 1, 0x161A2A);
        }
        for (int x = 3; x < W; x += 7) {
            u.fill(x, 14, 1, MAP_PANEL - 14, 0x161A2A);
        }
        for (int d = 0; d < City.ND; d++) {
            int[] b = DBOX[d];
            boolean op = career.districtOpen(d);
            int c = op ? DCOL[d] : 0x404454;
            int fillC = Mth.shade(c, d == dist ? 70 : 30);
            u.fill(b[0], b[1], b[2], b[3], fillC);
            u.fill(b[0], b[1], b[2], 1, c);
            u.fill(b[0], b[1] + b[3] - 1, b[2], 1, c);
            u.fill(b[0], b[1], 1, b[3], c);
            u.fill(b[0] + b[2] - 1, b[1], 1, b[3], c);
            u.text(City.DNAME[d], Hud.SMALL, b[0] + b[2] / 2, b[1] + 2, op ? C_TEXT : C_DIM, 1);
            // значки заездов: квадраты (пройден - цвет места), хозяин - ромб
            for (int k = 0; k < Career.EV_PER; k++) {
                int e = d * Career.EV_PER + k;
                int x = b[0] + 5 + k * ((b[2] - 10) / 4), y = b[1] + b[3] - 9;
                int pl = career.place[e];
                int mc = !career.open(e) ? 0x303040 : pl == 1 ? C_YEL : pl == 2 ? 0xC8C8D8 : pl == 3 ? 0xC07840
                    : 0x6870A0;
                u.fill(x - 1, y - 1, 5, 5, 0x05050A);
                u.fill(x, y, 3, 3, mc);
                if (k == Career.E_BOSS) {
                    u.fill(x + 1, y - 2, 1, 1, mc);
                    u.fill(x + 1, y + 3, 1, 1, mc);
                }
            }
            if (!op) {
                // замок
                int lx = b[0] + b[2] / 2 - 3, ly = b[1] + 13;
                u.fill(lx, ly + 3, 7, 5, 0x8088A0);
                u.fill(lx + 1, ly, 1, 3, 0x8088A0);
                u.fill(lx + 5, ly, 1, 3, 0x8088A0);
                u.fill(lx + 1, ly, 5, 1, 0x8088A0);
            }
        }
        // шапка: деньги и уважение
        u.fill(0, 0, W, 13, 0x05050A);
        u.text("КАРТА", Hud.BOLD, 2, 0, C_SEL, 0);
        moneyRep(W - 2, 2);
        mapPanel();
    }

    /** Деньги и уважение в правом углу (цифрами). */
    private void moneyRep(int xr, int y) {
        Hud u = hud;
        int w = u.drawNumber(career.rep, xr, y + 1, 1, C_CYAN, true);
        u.fill(xr - w - 6, y + 2, 3, 3, C_CYAN);
        int w2 = u.drawNumber(career.money, xr - w - 10, y + 1, 1, C_YEL, true);
        u.text("р", Hud.SMALL, xr - w - 10 - w2 - 2, y - 1, C_YEL, 2);
    }

    private void mapPanel() {
        Hud u = hud;
        int y = MAP_PANEL;
        u.fill(0, y, W, H - y, C_PANEL);
        u.fill(0, y, W, 1, DCOL[dist]);
        boolean op = career.districtOpen(dist);
        u.text(City.DNAME[dist], Hud.BOLD, 3, y + 1, DCOL[dist], 0);
        u.text("4/6 - район", Hud.SMALL, W - 3, y + 2, C_DIM, 2);
        int lh = u.lineH(Hud.SMALL);
        y += u.lineH(Hud.BOLD) + 1;
        if (!op) {
            u.text("Закрыт. Нужно:", Hud.SMALL, 4, y, C_BAD, 0);
            y += lh;
            u.text("победа над «" + Career.BOSS[dist - 1] + "»", Hud.SMALL, 8, y, C_TEXT, 0);
            y += lh;
            u.text("уважение", Hud.SMALL, 8, y, C_TEXT, 0);
            u.drawNumber(Career.NEED_REP[dist], 60, y + 2, 1, C_CYAN, false);
            return;
        }
        for (int k = 0; k < Career.EV_PER; k++) {
            int e = dist * Career.EV_PER + k;
            boolean o = career.open(e);
            if (k == sel) {
                u.fill(0, y - 1, W, lh, C_SEL);
            }
            u.text(Career.ENAME[k], Hud.SMALL, 4, y, o ? C_TEXT : C_DIM, 0);
            int pl = career.place[e];
            if (!o) {
                u.text("2 победы", Hud.SMALL, W - 3, y, C_DIM, 2);
            } else if (k == Career.E_DRIFT && career.score[e] > 0) {
                u.drawNumber(career.score[e], W - 3, y + 2, 1, C_YEL, true);
            } else if (pl > 0) {
                int mc = pl == 1 ? C_YEL : pl == 2 ? 0xC8C8D8 : pl == 3 ? 0xD08850 : C_DIM;
                u.fill(W - 18, y + 4, 5, 5, mc);
                u.drawNumber(pl, W - 4, y + 3, 1, mc, true);
            }
            y += lh;
        }
        // о выбранном: приз, соперник
        int e = dist * Career.EV_PER + sel;
        u.text("приз", Hud.SMALL, 4, y + 1, C_DIM, 0);
        u.drawNumber(Career.moneyFor(e, 1), 50, y + 3, 1, C_YEL, true);
        if (Career.kind(e) == Career.E_BOSS) {
            u.text("«" + Career.BOSS[dist] + "»", Hud.SMALL, W - 3, y + 1, C_BAD, 2);
        } else if (Career.kind(e) == Career.E_DRIFT) {
            u.drawNumber(Career.DRIFT_T[dist][2], W - 3, y + 3, 1, C_CYAN, true);
        } else {
            u.text(Race.MODE[Career.mode(e)], Hud.SMALL, W - 3, y + 1, C_CYAN, 2);
        }
    }

    // ---------------- гараж ----------------

    static final String[] TABS = {"Машины", "Тюнинг", "Цвет"};
    static final String[] DRIVE = {"передний", "задний", "полный"};

    private void paintGarage() {
        view.renderCars(new Car[] {gCar}, 1, null, false);
        // камера гаража выше крыши - машина ниже середины; экран стоит, поэтому кадр просто
        // сдвигается на 22 строки вверх (одно копирование), низ закрывает панель
        System.arraycopy(view.fb, GSHIFT * W, view.fb, 0, (H - GSHIFT) * W);
        Hud u = hud;
        u.fill(0, 0, W, 12, 0x05050A);
        int x = 2;
        for (int i = 0; i < 3; i++) {
            int w = u.textWidth(TABS[i], Hud.SMALL);
            if (i == tab) {
                u.fill(x - 1, 0, w + 3, 12, C_SEL);
            }
            u.text(TABS[i], Hud.SMALL, x, 0, i == tab ? C_TEXT : C_DIM, 0);
            x += w + 5;
        }
        int c = tab == 0 ? sel : career.car;
        u.text(Tune.NAME[c], Hud.BOLD, 3, 14, C_TEXT, 0);
        CarSpec s = Tune.spec(c, career.lv[c], career.col[c]);
        u.text(Tune.KIND[c] + ", " + DRIVE[s.drive], Hud.SMALL, 3, 26, C_DIM, 0);
        garagePanel();
    }

    /** Замеры машины: 0-100 (шагов), макс. скорость, сцепление (сотые g). С кэшем по набору деталей. */
    int[] stats(int car, int[] lv) {
        int key = car;
        for (int p = 0; p < Tune.NP; p++) {
            key = key * 5 + lv[p];
        }
        Integer k = new Integer(key);
        int[] r = (int[]) perf.get(k);
        if (r == null) {
            if (strip == null) {
                strip = new City(City.HIGHWAY, City.STRIP);
            }
            CarSpec s = Tune.spec(car, lv, career.col[car]);
            int[] ac = Tune.accel(s, strip);
            r = new int[] {ac[0], Tune.top(s), Tune.gripG(s), Tune.BOTTLES[lv[Tune.P_NITRO]], ac[1]};
            perf.put(k, r);
        }
        return r;
    }

    private void garagePanel() {
        Hud u = hud;
        int y = GPANEL;
        u.fill(0, y, W, H - y, C_PANEL);
        u.fill(0, y, W, 1, C_SEL);
        int lh = u.lineH(Hud.SMALL);
        int c = tab == 0 ? sel : career.car;
        int[] cur = stats(c, career.lv[c]);
        int[] nw = cur;
        if (tab == 1) {
            int[] l = new int[Tune.NP];
            System.arraycopy(career.lv[c], 0, l, 0, Tune.NP);
            l[sel] = prev;
            nw = stats(c, l);
        }
        // замеры: 0-100, макс, сцепление (лучше - зелёным, хуже - красным); справа деньги, нитро, уважение
        int sy = y + 1;
        u.text("0-100", Hud.SMALL, 3, sy, C_DIM, 0);
        u.drawSeconds(nw[0], 62, sy + 2, 1, nw[0] < cur[0] ? C_GOOD : nw[0] > cur[0] ? C_BAD : C_TEXT, true);
        u.text("с", Hud.SMALL, 64, sy, C_DIM, 0);
        int w2 = u.drawNumber(career.money, W - 3, sy + 2, 1, C_YEL, true);
        u.text("р", Hud.SMALL, W - 5 - w2, sy, C_YEL, 2);
        sy += lh;
        u.text("макс", Hud.SMALL, 3, sy, C_DIM, 0);
        u.drawNumber(nw[1], 50, sy + 2, 1, nw[1] > cur[1] ? C_GOOD : nw[1] < cur[1] ? C_BAD : C_TEXT, true);
        u.text(KMH, Hud.SMALL, 52, sy, C_DIM, 0);
        for (int k = 0; k < nw[3]; k++) {
            u.fill(W - 7 - k * 6, sy + 3, 4, 6, C_NITRO);
        }
        sy += lh;
        u.text("сцепл.", Hud.SMALL, 3, sy, C_DIM, 0);
        int g = nw[2];
        int gc = g > cur[2] ? C_GOOD : g < cur[2] ? C_BAD : C_TEXT;
        u.drawNumber(g / 100, 44, sy + 2, 1, gc, true);
        u.fill(46, sy + 8, 1, 1, gc);
        u.drawNumber(g % 100 / 10, 48, sy + 2, 1, gc, false);
        u.drawNumber(g % 10, 54, sy + 2, 1, gc, false);
        u.text("g", Hud.SMALL, 61, sy, C_DIM, 0);
        u.text("160", Hud.SMALL, 76, sy, C_DIM, 0);
        u.drawSeconds(nw[4], W - 3, sy + 2, 1, nw[4] < cur[4] ? C_GOOD : nw[4] > cur[4] ? C_BAD : C_TEXT, true);
        int ly = y + 3 * lh + 3;
        u.fill(0, ly - 2, W, 1, 0x302848);
        int rh = (H - ly) / 3;
        if (tab == 0) {
            for (int k = 0; k < Tune.NC; k++) {
                int yy = ly + k * rh;
                if (k == sel) {
                    u.fill(0, yy - 1, W, rh, C_SEL);
                }
                u.text(Tune.NAME[k], Hud.SMALL, 4, yy, C_TEXT, 0);
                if (career.car == k) {
                    u.text("твоя", Hud.SMALL, W - 3, yy, C_GOOD, 2);
                } else if (career.owned[k]) {
                    u.text("есть", Hud.SMALL, W - 3, yy, C_TEXT, 2);
                } else {
                    u.drawNumber(Tune.PRICE[k], W - 3, yy + 2, 1, career.money >= Tune.PRICE[k] ? C_YEL : C_BAD, true);
                }
            }
        } else if (tab == 1) {
            int first = Mth.clamp(sel - 1, 0, Tune.NP - 3);
            for (int k = first; k < first + 3; k++) {
                int yy = ly + (k - first) * rh;
                int cl = career.lv[c][k];
                if (k == sel) {
                    u.fill(0, yy - 1, W, rh, C_SEL);
                }
                u.text(Tune.PART[k], Hud.SMALL, 4, yy, C_TEXT, 0);
                int show = k == sel ? prev : cl;
                if (k == Tune.P_TYRES) {
                    u.text(Tune.TYRES[show], Hud.SMALL, 66, yy, k == sel && show != cl ? C_YEL : C_DIM, 0);
                } else if (k == Tune.P_DRIVE) {
                    u.text(show == 0 ? "свой" : c == Tune.TAIFUN ? "задний" : "полный", Hud.SMALL, 66, yy,
                        k == sel && show != cl ? C_YEL : C_DIM, 0);
                } else {
                    for (int q = 0; q < 3; q++) {
                        int col = q < Math.min(cl, show) ? C_CYAN : q < show ? C_YEL : q < career.own[c][k] ? 0x406080
                            : 0x303040;
                        u.fill(68 + q * 6, yy + 3, 4, 6, col);
                    }
                }
                if (k == sel && prev != cl) {
                    int pr = career.priceOf(k, prev);
                    if (pr > 0) {
                        u.drawNumber(pr, W - 3, yy + 2, 1, career.money >= pr ? C_YEL : C_BAD, true);
                    } else {
                        u.text("есть", Hud.SMALL, W - 3, yy, C_TEXT, 2);
                    }
                }
            }
        } else {
            int[] cl = career.col[c];
            String[][] names = {Tune.BODY_N, Tune.RIMS_N, Tune.GLOW_N, Tune.DECAL_N, Tune.DECAL_CN};
            String[] what = {"Кузов", "Диски", "Подсветка", "Рисунок", "Цвет рис."};
            int first = Mth.clamp(sel - 1, 0, Tune.NCOL - 3);
            for (int k = first; k < first + 3; k++) {
                int yy = ly + (k - first) * rh;
                if (k == sel) {
                    u.fill(0, yy - 1, W, rh, C_SEL);
                }
                u.text(what[k], Hud.SMALL, 4, yy, C_TEXT, 0);
                u.text(names[k][cl[k]], Hud.SMALL, W - 14, yy, C_TEXT, 2);
                int sw = k == 0 ? Tune.BODY[cl[k]] : k == 1 ? Tune.RIMS[cl[k]] : k == 2 ? Tune.GLOW[cl[k]]
                    : k == 4 ? Tune.DECAL_C[cl[k]] : 0x808080;
                u.fill(W - 11, yy + 1, 8, 7, sw);
            }
        }
        if (msgT > 0 && state == S_GARAGE && msg != null) {
            u.text(msg, Hud.BOLD, W / 2, y - 14, msgCol, 1);
            msgT = 0;
        }
    }

    // ---------------- пауза, итоги, настройки, помощь ----------------

    private void menu(String title, String[] items, int y0) {
        Hud u = hud;
        int lh = u.lineH(Hud.BOLD) + 3;
        u.fill(8, y0 - 3, W - 16, items.length * lh + u.lineH(Hud.BIG) + 12, C_PANEL);
        u.text(title, Hud.BIG, W / 2, y0, C_SEL, 1);
        int y = y0 + u.lineH(Hud.BIG) + 6;
        for (int i = 0; i < items.length; i++) {
            if (i == sel) {
                u.fill(14, y - 2, W - 28, lh, C_SEL);
            }
            u.text(items[i], Hud.BOLD, W / 2, y, C_TEXT, 1);
            y += lh;
        }
    }

    private void paintPause() {
        hud.shade(0, 0, W, H);
        hud.drawTime(race.steps, false, 3, 3, 1, C_TEXT, false);
        pauseMenu();
        hud.text("* - на дорогу", Hud.SMALL, W / 2, H - hud.lineH(Hud.SMALL) - 2, C_DIM, 1);
    }

    private void pauseMenu() {
        menu("Пауза", pauseItems(), 26);
    }

    private void paintResult() {
        Hud u = hud;
        Race r = race;
        view.render(r);
        u.shade(0, 0, W, H);
        u.shade(0, 0, W, H);
        u.text(Career.evName(ev), Hud.BOLD, W / 2, 2, C_DIM, 1);
        int y = 16;
        if (r.mode == Race.DRIFT) {
            u.drawNumber(r.drift.total, W / 2, y, 2, C_YEL, false);
            u.text(M_SCORE, Hud.SMALL, W / 2 - 4, y + 1, C_DIM, 2);
            y += 18;
            String medal = resPlace == 1 ? "золото" : resPlace == 2 ? "серебро" : resPlace == 3 ? "бронза" : "мало очков";
            u.text(medal, Hud.BOLD, W / 2, y, resPlace <= 3 ? C_GOOD : C_BAD, 1);
            y += 14;
            u.text("лучшая цепочка", Hud.SMALL, 6, y, C_DIM, 0);
            u.drawNumber(r.drift.best, W - 6, y + 2, 1, C_TEXT, true);
        } else {
            boolean fin = r.cars[0].finished;
            if (fin) {
                u.drawNumber(resPlace, W / 2 - 4, y, 4, resPlace == 1 ? C_YEL : C_TEXT, true);
                u.text("место", Hud.BOLD, W / 2, y + 12, C_TEXT, 0);
            } else {
                u.text("не доехал", Hud.BIG, W / 2, y + 6, C_BAD, 1);
            }
            y += 32;
            u.text("время", Hud.SMALL, 6, y, C_DIM, 0);
            u.drawTime(fin ? r.cars[0].finishStep : r.steps, false, W - 6, y + 2, 1, C_TEXT, true);
            y += 11;
            if (r.mode == Race.DRAG) {
                u.text("идеальных переключений", Hud.SMALL, 6, y, C_DIM, 0);
                u.drawNumber(r.perfects, W - 6, y + 2, 1, C_GOOD, true);
            } else if (r.bestLap > 0) {
                u.text("лучший круг", Hud.SMALL, 6, y, C_DIM, 0);
                u.drawTime(r.bestLap, false, W - 6, y + 2, 1, C_TEXT, true);
            }
        }
        y += 12;
        u.text("деньги", Hud.SMALL, 6, y, C_DIM, 0);
        u.drawNumber(resMoney, W - 6, y + 2, 1, C_YEL, true);
        y += 11;
        u.text("уважение", Hud.SMALL, 6, y, C_DIM, 0);
        u.drawNumber(resRep, W - 6, y + 2, 1, C_CYAN, true);
        if (Career.kind(ev) == Career.E_BOSS && resPlace == 1) {
            y += 11;
            u.text("Хозяин района побеждён!", Hud.SMALL, W / 2, y, C_GOOD, 1);
        }
        resultMenu();
    }

    private void resultMenu() {
        Hud u = hud;
        int lh = u.lineH(Hud.BOLD) + 3;
        int y = H - RES_MENU.length * lh - 4;
        u.fill(0, y - 3, W, H - y + 3, C_PANEL);
        for (int i = 0; i < RES_MENU.length; i++) {
            if (i == sel) {
                u.fill(14, y - 2, W - 28, lh, C_SEL);
            }
            u.text(RES_MENU[i], Hud.BOLD, W / 2, y, C_TEXT, 1);
            y += lh;
        }
    }

    private void paintOpt() {
        view.render(race);
        hud.shade(0, 0, W, H);
        optMenu();
        hud.text("Экономия - 20 кадров/с", Hud.SMALL, W / 2, H - 2 * hud.lineH(Hud.SMALL) - 2, C_DIM, 1);
        hud.text("в заезде, батарея дольше", Hud.SMALL, W / 2, H - hud.lineH(Hud.SMALL) - 2, C_DIM, 1);
    }

    private void optMenu() {
        String[] it = {"Газ: " + (career.autoGas ? "сам" : "клавишей"),
            "Драг: " + (career.autoShift ? "автомат" : "ручная"), "Экономия: " + (career.eco ? "да" : "нет"),
            "Физика: " + Car.PHYS_NAME[Car.playerPhys], confirm > 0 ? "Точно? 5 - да" : "Новая карьера", "Назад"};
        menu("Настройки", it, 12);
    }

    static final String[] HELP = {
        "#Руль 4/6, газ 2", "тормоз 8, стоя - назад", "#Ручник 5/0, нитро #", "1/3 газ+руль, 7/9 ручник",
        "#* - на дорогу", "#Драг: 2/# - выше", "8 - ниже, 5 - нитро", "зелёное окно - идеально",
        "#Дрифт: угол x скорость",
        "удар - комбо сгорает", "#Гараж: 1/3 - вкладки",
    };

    private void paintHelp() {
        Hud u = hud;
        int[] f = view.fb;
        for (int i = 0; i < f.length; i++) {
            f[i] = C_PANEL;
        }
        int lh = u.lineH(Hud.SMALL);
        int y = 2;
        for (int i = 0; i < HELP.length; i++) {
            String s = HELP[i];
            if (s.charAt(0) == '#') {
                u.text(s.substring(1), Hud.BOLD, 3, y, C_YEL, 0);
            } else {
                u.text(s, Hud.SMALL, 6, y, C_TEXT, 0);
            }
            y += lh + 1;
        }
    }

    // ---------------- мини-карта ----------------

    private void makeMap(City t) {
        int n = t.layout == City.LOOP ? t.L : t.finish + 1;
        int off = t.layout == City.LOOP ? City.PRE : 0;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = off; i < off + n; i++) {
            minX = Math.min(minX, t.px[i]);
            maxX = Math.max(maxX, t.px[i]);
            minZ = Math.min(minZ, t.pz[i]);
            maxZ = Math.max(maxZ, t.pz[i]);
        }
        int box = 28;
        int sx = (maxX - minX >> 16) + 1, sz = (maxZ - minZ >> 16) + 1;
        int s = Math.max(sx, sz);
        mapW = sx * box / s + 1;
        mapH = sz * box / s + 1;
        mapN = (n + 1) / 2;
        mapX = new int[mapN];
        mapY = new int[mapN];
        mapOff = off;
        for (int k = 0; k < mapN; k++) {
            int i = Math.min(off + n - 1, off + k * 2);
            mapX[k] = ((t.px[i] - minX) >> 16) * box / s;
            mapY[k] = mapH - 1 - ((t.pz[i] - minZ) >> 16) * box / s;
        }
    }

    private int mapOff;

    private void drawMap(int x0, int y0) {
        int[] f = view.fb;
        for (int k = 0; k < mapN; k++) {
            int x = x0 + mapX[k], y = y0 + mapY[k];
            if (x >= 0 && x < W && y >= 0 && y < H) {
                f[y * W + x] = 0xC0C0D8;
            }
        }
        Race r = race;
        for (int k = r.nc - 1; k >= 0; k--) {
            Car c = r.cars[k];
            int j = r.t.layout == City.LOOP ? r.t.jOf(c.idx) : c.idx;
            int m = Mth.clamp(j / 2, 0, mapN - 1);
            hud.fill(x0 + mapX[m] - 1, y0 + mapY[m] - 1, 3, 3, k == 0 ? C_YEL : Mth.shade(c.sp.colors[0], 300));
        }
    }
}
