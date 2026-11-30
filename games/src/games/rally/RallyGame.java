package games.rally;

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
 * «Ралли» - экран, клавиши, цикл. Физика - Car (шаг 1/50 с, ядро games.racecore.Vehicle), трасса -
 * Track, 3D - View, всё поверх 3D - Hud (в тот же массив кадра).
 *
 * Цикл бережёт батарею: шаги физики идут по часам (не больше 5 за кадр: на медленном кадре игра
 * замедляется, но не «прыгает»), а кадры - только когда что-то меняется:
 *   заезд - до 33 кадров/с (с «Экономией» - 20);
 *   титул (за меню катается автопилот) - 10 кадров/с, через 20 с без нажатий показ замирает;
 *   пауза, помощь, итоги, выбор машины - кадр только по нажатию, поток спит в wait();
 *   игра скрыта (звонок, другое приложение) - поток спит в wait(), пока её снова не покажут.
 *
 * Экраны: выбор этапа, выбор машины, настройки, отсчёт, заезд, пауза, финиш, помощь.
 */
public final class RallyGame extends Canvas implements Game, Main.Init, Runnable {
    static final int S_TITLE = 0, S_COUNT = 1, S_RACE = 2, S_PAUSE = 3, S_FINISH = 4, S_HELP = 5, S_CAR = 6, S_OPT = 7;
    /** Самый длинный заезд, который пишется в призрак: 5 минут. */
    static final int MAX_STEPS = 5 * 60 * Car.HZ;
    static final int W = View.W, H = View.H;
    /** Цвета надписей. */
    static final int C_TEXT = 0xFFFFFF, C_DIM = 0xB0B8C0, C_YEL = 0xFFE040, C_GOOD = 0x60FF70, C_BAD = 0xFF6050,
        C_SEL = 0xE8641E;
    /** Титул без нажатий: показ живёт 20 с (в шагах физики), потом замирает. */
    static final int DEMO_IDLE = 20 * Car.HZ;
    /** Интервал кадров (мс): заезд, заезд с «Экономией», титул с показом. */
    static final int P_RACE = 30, P_ECO = 50, P_DEMO = 100;

    private final Object lock = new Object();
    private GameHost host;
    private volatile boolean running;
    /** Игра не на экране (hideNotify): поток спит. */
    boolean hidden;

    final View view = new View();
    final Hud hud = new Hud(view.fb);
    final Store store = new Store();

    int state = S_TITLE;
    Track track;
    Car car, ghost;
    private byte[] ghostIn;
    final byte[] rec = new byte[MAX_STEPS];
    int recN;
    private final Pilot pilot = new Pilot();
    int stage;
    int sel;
    /** Удерживаемые клавиши и нажатые с прошлого шага (короткое нажатие не теряется). */
    int held, tapped;
    boolean needRender = true;
    int count;
    private int finishWait;
    // события для экрана
    private int popT, popCp, popDiff;
    private boolean popHas;
    private String msg;
    private int msgT, msgSec;
    boolean newBest;
    private int demoWait;
    /** Шагов титула без нажатий. */
    int idle;
    /** Счётчики для проверки цикла: нарисовано кадров, выведено на экран. */
    int frames, blits;
    // карта этапа
    private int[] mapX, mapY;
    private int mapN, mapW, mapH;

    public RallyGame() {
    }

    public void init(GameHost h) {
        host = h;
        setFullScreenMode(true);
        store.load();
        stage = 0;
        title();
    }

    /** Выбранная машина. */
    int carType() {
        return store.car;
    }

    // ================= жизнь =================

    public void start() {
        running = true;
        new Thread(this).start();
    }

    public void stop() {
        synchronized (lock) {
            running = false;
            store.save();
            lock.notifyAll();
        }
    }

    /**
     * Сколько мс между кадрами в этом состоянии; 0 - кадры не нужны (экран стоит до нажатия).
     */
    int period() {
        if (hidden) {
            return 0;
        }
        switch (state) {
            case S_COUNT:
            case S_RACE:
                return store.eco ? P_ECO : P_RACE;
            case S_FINISH:
                return finishWait > 0 ? P_RACE : 0;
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
            int per;
            long t0;
            synchronized (lock) {
                // экран стоит или игра скрыта - спать до нажатия / показа (без опроса по таймеру)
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
                if (draw) {
                    frame();
                    lastFrame = t0;
                }
            }
            if (draw) {
                blits++;
                repaint();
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
            needRender = true;
            lock.notifyAll();
        }
    }

    protected void paint(Graphics g) {
        synchronized (lock) {
            if (needRender) {
                frame();
            }
            g.drawRGB(view.fb, 0, W, (getWidth() - W) / 2, (getHeight() - H) / 2, W, H, false);
        }
    }

    // ================= этапы =================

    /** Построить этап (трасса, вид, карта). */
    void loadStage(int s) {
        stage = s;
        track = new Track(s);
        view.setTrack(track);
        makeMap();
    }

    /** Титульный экран: выбор этапа, автопилот катается по выбранному на выбранной машине. */
    void title() {
        state = S_TITLE;
        sel = stage;
        loadStage(stage);
        car = new Car(track, carType());
        ghost = null;
        demoWait = 0;
        idle = 0;
        view.follow(car);
        needRender = true;
    }

    /** Экран выбора машины: машина стоит на старте этапа, камера сбоку-спереди. */
    void carScreen() {
        state = S_CAR;
        if (track == null || track.stage != stage) {
            loadStage(stage);
        }
        car = new Car(track, carType());
        car.place(track.start + 20);        // в 80 м от старта: позади тоже дорога, а не её начало
        ghost = null;
        view.showroom(car);
        needRender = true;
    }

    /** Новый заезд выбранного этапа: машина на старте, призрак (если есть), отсчёт 3 с. */
    void newRun() {
        if (track == null || track.stage != stage) {
            loadStage(stage);
        }
        int ct = carType();
        car = new Car(track, ct);
        car.phys = Car.playerPhys;
        ghostIn = store.ghostOn ? Store.loadGhost(stage, ct) : null;
        ghost = ghostIn != null ? new Car(track, ct) : null;
        recN = 0;
        ghostStep = 0;
        held = 0;
        tapped = 0;
        count = 0;
        popT = 0;
        msgT = 0;
        newBest = false;
        state = S_COUNT;
        warmLabels();
        view.follow(car);
        for (int i = 0; i < 30; i++) {
            view.follow(car);   // камера сразу на месте
        }
        needRender = true;
    }

    /** Надписи заезда - заранее (шрифтом телефона ~1.6 мс каждая): в заезде они только копируются. */
    private void warmLabels() {
        Hud u = hud;
        for (int k = 0; k < track.nn; k++) {
            u.warm(track.nT[k], Hud.BOLD);
        }
        for (int s = 0; s < Surf.N; s++) {
            u.warm(Surf.NAME[s], Hud.SMALL);
        }
        for (int k = 0; k < RACE_LABELS.length; k++) {
            u.warm(RACE_LABELS[k], Hud.BOLD);
        }
        u.warm(KMH, Hud.SMALL);
        u.warm(FINISH, Hud.BIG);
        u.warm(track.name, Hud.BOLD);
    }

    private static final String KMH = "км/ч", FINISH = "Финиш!", M_GO = "Марш!", M_HIT = "Удар!", M_PEN = "+5 с",
        M_AIR = "Полёт";
    private static final String[] CP = {"КП1", "КП2"};
    private static final String[] RACE_LABELS = {M_GO, M_HIT, M_PEN, M_AIR, CP[0], CP[1]};

    void pause() {
        state = S_PAUSE;
        sel = 0;
        needRender = true;
    }

    // ================= шаг =================

    /** Один шаг 1/50 с. */
    void tick() {
        if (period() > 0) {
            needRender = true;       // неподвижные экраны перерисовываются только по клавише
        }
        switch (state) {
            case S_TITLE:
                if (idle >= DEMO_IDLE) {
                    return;           // показ замер: батарея важнее
                }
                idle++;
                if (car.finished) {
                    car.step(Car.K_BRAKE);
                    if (++demoWait > 100) {
                        car = new Car(track, carType());
                        demoWait = 0;
                    }
                } else {
                    car.step(pilot.input(car));
                }
                view.follow(car);
                return;
            case S_COUNT:
                count++;
                tapped = 0;
                view.follow(car);
                if (count >= 3 * Car.HZ) {
                    state = S_RACE;
                    msg = M_GO;
                    msgT = Car.HZ;
                    msgSec = -1;
                }
                return;
            case S_RACE:
                race();
                return;
            case S_FINISH:
                if (finishWait > 0) {
                    car.step(pilot.input(car));       // выбег: рулит автопилот и тормозит
                    stepGhost();
                    view.follow(car);
                    if (--finishWait == 0) {
                        sel = 0;
                        needRender = true;
                    }
                }
                return;
            default:
        }
    }

    /**
     * Клавиши шага. «Газ сам»: газ нажат всегда, кроме тормоза, и отпускается, когда зад уходит
     * в занос дальше полутора пиков увода (иначе полный газ на снегу крутил бы машину).
     * Решение принимается здесь, до записи - призрак повторяет уже готовые нажатия.
     */
    private int input() {
        int in = held | tapped;
        tapped = 0;
        if (store.autoGas && (in & Car.K_BRAKE) == 0
                && Mth.abs(car.alphaR) <= Mth.mul(Mth.mul(Surf.PEAK[car.surf], car.sp.rearPeak), Mth.ONE * 3 / 2)) {
            in |= Car.K_GAS;
        }
        return in;
    }

    /** Призрак: шаг с записанными нажатиями лучшего заезда (запись кончилась - тормозит). */
    private void stepGhost() {
        if (ghost != null) {
            ghost.step(ghostStep < ghostIn.length ? ghostIn[ghostStep++] : Car.K_BRAKE);
        }
    }

    private int ghostStep;

    private void race() {
        int in = input();
        if (recN < MAX_STEPS) {
            rec[recN++] = (byte) in;
        }
        int cp = car.nextCp;
        car.step(in);
        stepGhost();
        view.follow(car);
        // события
        if (car.nextCp != cp) {
            popCp = cp;
            popT = 2 * Car.HZ;
            int b = store.split[car.type][stage][cp];
            popHas = b > 0;
            popDiff = car.splits[cp] - b;
        }
        if (popT > 0) {
            popT--;
        }
        if (msgT > 0) {
            msgT--;
        }
        if (car.hit > 3 * Mth.ONE) {
            msg = M_HIT;
            msgT = Car.HZ;
            msgSec = -1;
        }
        if ((in & Car.K_RESET) != 0) {
            msg = M_PEN;
            msgT = Car.HZ * 3 / 2;
            msgSec = -1;
        }
        if (car.landing > 0 && car.airSteps > 15) {
            msg = M_AIR;
            msgSec = car.airSteps;     // секунды - цифрами (без новой строки и drawString)
            msgT = Car.HZ;
        }
        if (car.finished) {
            finish();
        }
    }

    private void finish() {
        state = S_FINISH;
        finishWait = 2 * Car.HZ;
        int t = car.time();
        int ct = car.type;
        int b = store.best[ct][stage];
        newBest = b == 0 || t < b;
        if (newBest) {
            store.best[ct][stage] = t;
            store.split[ct][stage][0] = car.splits[0];
            store.split[ct][stage][1] = car.splits[1];
            if (recN < MAX_STEPS) {
                Store.saveGhost(stage, ct, rec, recN);
            }
        }
        store.save();
        sel = 0;
    }

    // ================= клавиши =================

    /** Клавиша -> биты управления машиной. */
    int bits(int k) {
        switch (k) {
            case -3: case KEY_NUM4: return Car.K_LEFT;
            case -4: case KEY_NUM6: return Car.K_RIGHT;
            case -1: case KEY_NUM2: return Car.K_GAS;
            case -2: case KEY_NUM8: return Car.K_BRAKE;
            case -5: case KEY_NUM5: case KEY_NUM0: return Car.K_HAND;
            case KEY_NUM1: return Car.K_LEFT | Car.K_GAS;
            case KEY_NUM3: return Car.K_RIGHT | Car.K_GAS;
            case KEY_NUM7: return Car.K_LEFT | Car.K_HAND;
            case KEY_NUM9: return Car.K_RIGHT | Car.K_HAND;
            default:
        }
        if (k < -7) {
            try {
                switch (getGameAction(k)) {
                    case LEFT: return Car.K_LEFT;
                    case RIGHT: return Car.K_RIGHT;
                    case UP: return Car.K_GAS;
                    case DOWN: return Car.K_BRAKE;
                    case FIRE: return Car.K_HAND;
                    default:
                }
            } catch (Exception e) {
                // неизвестный код
            }
        }
        return 0;
    }

    /** Навигация в меню: -1 вверх, 1 вниз, 2 выбрать, 3 назад, 4/5 влево/вправо, 0 - ничего. */
    private int nav(int k) {
        switch (k) {
            case -1: case KEY_NUM2: return -1;
            case -2: case KEY_NUM8: return 1;
            case -5: case -6: case KEY_NUM5: return 2;
            case -7: return 3;
            case -3: case KEY_NUM4: return 4;
            case -4: case KEY_NUM6: return 5;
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
            needRender = true;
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
                case S_CAR:
                    carKey(k);
                    break;
                case S_OPT:
                    optKey(k);
                    break;
                case S_PAUSE:
                    exit = pauseKey(k);
                    break;
                case S_FINISH:
                    if (finishWait <= 0) {
                        exit = finishKey(k);
                    }
                    break;
                case S_HELP:
                    title();
                    sel = I_HELP + Track.count();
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
            if (state == S_TITLE || state == S_PAUSE || state == S_FINISH || state == S_CAR || state == S_OPT) {
                int n = nav(k);
                if (n == -1 || n == 1 || (state == S_CAR && (n == 4 || n == 5))) {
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

    /** Пункты титула после этапов: машина, настройки, помощь, выход. */
    static final int I_CAR = 0, I_OPT = 1, I_HELP = 2, I_EXIT = 3;
    /** Пункты настроек: газ, призрак, экономия, физика, назад. */
    static final int O_GAS = 0, O_GHOST = 1, O_ECO = 2, O_PHYS = 3, O_BACK = 4;

    int titleItems() {
        return Track.count() + 4;
    }

    private boolean titleKey(int k) {
        int n = nav(k);
        int cnt = titleItems();
        int ns = Track.count();
        int it = sel - ns;
        if (n == -1 || n == 1) {
            sel = (sel + n + cnt) % cnt;
            if (sel < ns && sel != stage) {
                stage = sel;
                title();
                sel = stage;
            }
        } else if (it == I_CAR && (n == 4 || n == 5)) {
            store.car = (store.car + (n == 4 ? Cars.N - 1 : 1)) % Cars.N;
            store.save();
            title();
            sel = ns + I_CAR;
        } else if (n == 2) {
            if (sel < ns) {
                stage = sel;
                newRun();
            } else if (it == I_CAR) {
                carScreen();
            } else if (it == I_OPT) {
                state = S_OPT;
                sel = 0;
            } else if (it == I_HELP) {
                state = S_HELP;
            } else {
                return true;
            }
        } else if (n == 3) {
            return true;
        }
        return false;
    }

    /** Выбор машины: 4/6 (и 2/8) - другая машина, 5 - взять и на титул, правая софт - назад. */
    private void carKey(int k) {
        int n = nav(k);
        if (n == 4 || n == -1 || n == 5 || n == 1) {
            store.car = (store.car + (n == 4 || n == -1 ? Cars.N - 1 : 1)) % Cars.N;
            carScreen();
        } else if (n == 2 || n == 3) {
            store.save();
            title();
            sel = Track.count() + I_CAR;
        }
    }

    /** Настройки: 2/8 - пункт, 5 или 4/6 - переключить, правая софт или «Назад» - на титул. */
    private void optKey(int k) {
        int n = nav(k);
        if (n == -1 || n == 1) {
            sel = (sel + n + 5) % 5;
        } else if (n == 2 || n == 4 || n == 5) {
            if (sel == O_GAS) {
                store.autoGas = !store.autoGas;
            } else if (sel == O_GHOST) {
                store.ghostOn = !store.ghostOn;
            } else if (sel == O_ECO) {
                store.eco = !store.eco;
            } else if (sel == O_PHYS) {
                Car.playerPhys = (Car.playerPhys + (n == 4 ? Car.PHYS_N - 1 : 1)) % Car.PHYS_N;
            } else if (n == 2) {
                n = 3;
            }
            store.save();
        }
        if (n == 3) {
            title();
            sel = Track.count() + I_OPT;
        }
    }

    private boolean pauseKey(int k) {
        int n = nav(k);
        if (n == -1 || n == 1) {
            sel = (sel + n + 5) % 5;
        } else if (n == 3) {
            resume();
        } else if (sel == 3 && (n == 2 || n == 4 || n == 5)) {
            Car.playerPhys = (Car.playerPhys + (n == 4 ? Car.PHYS_N - 1 : 1)) % Car.PHYS_N;
            car.phys = Car.playerPhys;
        } else if (n == 2) {
            switch (sel) {
                case 0:
                    resume();
                    break;
                case 1:
                    newRun();
                    break;
                case 2:
                    title();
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
        state = car.steps == 0 && !car.finished && recN == 0 ? S_COUNT : S_RACE;
    }

    private boolean finishKey(int k) {
        int n = nav(k);
        if (n == -1 || n == 1) {
            sel = (sel + n + 3) % 3;
        } else if (n == 2) {
            if (sel == 0) {
                newRun();
            } else if (sel == 1) {
                title();
            } else {
                return true;
            }
        } else if (n == 3) {
            title();
        }
        return false;
    }

    // ================= кадр =================

    /** Нарисовать кадр в массив (3D и всё поверх). */
    void frame() {
        needRender = false;
        frames++;
        view.render(car, state == S_TITLE || state == S_CAR ? null : ghost);
        switch (state) {
            case S_TITLE:
                paintTitle();
                break;
            case S_CAR:
                paintCar();
                break;
            case S_OPT:
                paintOpt();
                break;
            case S_COUNT:
                paintRace();
                paintCount();
                break;
            case S_RACE:
                paintRace();
                break;
            case S_PAUSE:
                paintPause();
                break;
            case S_FINISH:
                if (finishWait > 0) {
                    paintRace();
                    hud.text(FINISH, Hud.BIG, W / 2, 40, C_YEL, 1);
                } else {
                    paintFinish();
                }
                break;
            case S_HELP:
                paintHelp();
                break;
            default:
        }
    }

    private void paintRace() {
        Hud u = hud;
        Car c = car;
        // время и лучшее
        u.drawTime(c.time(), false, 2, 2, 1, C_TEXT, false);
        int b = store.best[c.type][stage];
        if (b > 0) {
            u.drawTime(b, false, 2, 11, 1, C_DIM, false);
        }
        // отсечка: время и разница с лучшей
        if (popT > 0) {
            int y = 24;
            u.text(CP[popCp], Hud.BOLD, 30, y, C_TEXT, 2);
            int w = u.drawTime(c.splits[popCp], false, 34, y + 2, 1, C_TEXT, false);
            if (popHas) {
                u.drawTime(popDiff, true, 34 + w + 6, y + 2, 1, popDiff <= 0 ? C_GOOD : C_BAD, false);
            }
        }
        // штурман
        int nk = track.noteAhead(c.idx);
        if (nk >= 0 && state == S_RACE) {
            int g = track.nG[nk];
            String s = track.nT[nk];
            int tw = u.textWidth(s, Hud.BOLD);
            int x0 = (W - tw) / 2;
            if (g != 0) {
                x0 += 6;
                u.arrow(x0 - 9, 46, g < 0 ? -1 : 1, C_YEL);
            }
            u.text(s, Hud.BOLD, x0, 40, C_YEL, 0);
        }
        // скорость
        int kw = u.textWidth(KMH, Hud.SMALL);
        u.text(KMH, Hud.SMALL, W - 2, H - u.lineH(Hud.SMALL), C_TEXT, 2);
        u.drawNumber(c.kmh(), W - 4 - kw, H - 16, 2, C_TEXT, true);
        // передача и обороты: цифра и полоска (красная - у отсечки)
        tacho(c, 2, H - u.lineH(Hud.SMALL) - 9);
        // покрытие
        int s = c.surf;
        u.text(Surf.NAME[s], Hud.SMALL, 2, H - u.lineH(Hud.SMALL), s == Surf.ICE ? 0x90D0FF
            : s >= Surf.GRASS ? C_BAD : C_TEXT, 0);
        // карта и полоса пути
        drawMap(W - mapW - 2, 2, c, ghost, false);
        progress(c);
        // сообщения
        if (msgT > 0 && msg != null) {
            int col = msg == M_HIT || msg == M_PEN ? C_BAD : C_TEXT;
            if (msgSec >= 0) {
                int w = u.textWidth(msg, Hud.BOLD) + 4 + 22;
                int x = u.text(msg, Hud.BOLD, (W - w) / 2, 112, col, 0);
                u.drawSeconds(msgSec, (W - w) / 2 + x + 4, 115, 1, col, false);
            } else {
                u.text(msg, Hud.BOLD, W / 2, 112, col, 1);
            }
        }
    }

    /** Тахометр: передача цифрой, обороты полоской 36 пикселей (последние 15% - красные). */
    private void tacho(Car c, int x, int y) {
        Hud u = hud;
        CarSpec sp = c.sp;
        u.drawNumber(c.gear + 1, x + 1, y, 1, C_YEL, false);
        int bx = x + 9, bw = 36;
        int v = Mth.clamp(c.rpm * bw / sp.red, 0, bw);
        int redAt = bw * 85 / 100;
        u.fill(bx, y + 2, bw, 3, 0x303030);
        u.fill(bx, y + 2, Math.min(v, redAt), 3, C_TEXT);
        if (v > redAt) {
            u.fill(bx + redAt, y + 2, v - redAt, 3, C_BAD);
        }
    }

    private void progress(Car c) {
        Track t = track;
        int x = W - 4, y0 = 2 + mapH + 6, y1 = H - 24;
        int len = t.finish - t.start;
        hud.fill(x, y0, 2, y1 - y0, 0x303030);
        int p = Mth.clamp((c.idx - t.start) * (y1 - y0) / len, 0, y1 - y0);
        hud.fill(x, y1 - p, 2, p, C_SEL);
        for (int k = 0; k < t.cps.length; k++) {
            int yy = y1 - (t.cps[k] - t.start) * (y1 - y0) / len;
            hud.fill(x - 2, yy, 6, 1, C_TEXT);
        }
        if (ghost != null) {
            int g = Mth.clamp((ghost.idx - t.start) * (y1 - y0) / len, 0, y1 - y0);
            hud.fill(x - 1, y1 - g - 1, 4, 3, 0x80D0FF);
        }
        hud.fill(x - 1, y1 - p - 1, 4, 3, C_YEL);
    }

    private void paintCount() {
        int left = 3 * Car.HZ - count;
        int d = (left + Car.HZ - 1) / Car.HZ;
        hud.text(track.name, Hud.BOLD, W / 2, 22, C_TEXT, 1);
        hud.drawNumber(d, W / 2 + 7, 37, 4, d == 1 ? C_GOOD : C_YEL, true);
    }

    private void paintTitle() {
        Hud u = hud;
        u.shade(0, 0, W, 30);
        u.text("РАЛЛИ", Hud.BIG, 4, 1, C_YEL, 0);
        u.text("спецучастки", Hud.SMALL, 5, 17, C_DIM, 0);
        drawMap(W - mapW - 2, 2, car, null, true);
        int lh = u.lineH(Hud.SMALL) + 1;
        int ns = Track.count();
        int cnt = titleItems();
        int y0 = H - cnt * lh - 2;
        u.shade(0, y0 - 14, W, H - y0 + 14);
        Track t = track;
        u.text((t.meters / 100) / 10 + "." + (t.meters / 100) % 10 + " км, " + Track.KIND[t.stage], Hud.SMALL, 3,
            y0 - 13, C_DIM, 0);
        int ct = carType();
        for (int i = 0; i < cnt; i++) {
            int y = y0 + i * lh;
            if (i == sel) {
                u.fill(0, y - 1, W, lh, C_SEL);
            }
            String s;
            int it = i - ns;
            if (i < ns) {
                s = Track.NAMES[i];
                int bt = store.best[ct][i];
                if (bt > 0) {
                    u.text(Hud.timeText(bt), Hud.SMALL, W - 3, y, i == sel ? C_TEXT : C_YEL, 2);
                }
            } else if (it == I_CAR) {
                s = "Машина: " + Cars.ALL[ct].name;
            } else if (it == I_OPT) {
                s = "Настройки";
            } else if (it == I_HELP) {
                s = "Как играть";
            } else {
                s = "Выход";
            }
            u.text(s, i < ns ? Hud.BOLD : Hud.SMALL, 4, y, C_TEXT, 0);
        }
    }

    /** Настройки поверх затемнённого титула. */
    private void paintOpt() {
        hud.shade(0, 0, W, H);
        String[] it = {"Газ: " + (store.autoGas ? "сам" : "клавишей"), "Призрак: " + (store.ghostOn ? "есть" : "нет"),
            "Экономия: " + (store.eco ? "да" : "нет"), "Физика: " + Car.PHYS_NAME[Car.playerPhys], "Назад"};
        menu("Настройки", it, 12);
        hud.text("Экономия - 20 кадров/с", Hud.SMALL, W / 2, H - 2 * hud.lineH(Hud.SMALL) - 2, C_DIM, 1);
        hud.text("в заезде, батарея дольше", Hud.SMALL, W / 2, H - hud.lineH(Hud.SMALL) - 2, C_DIM, 1);
    }

    /** Выбор машины: имя, кузов и привод, замеры разгона, стрелки. */
    private void paintCar() {
        Hud u = hud;
        int ct = carType();
        CarSpec sp = Cars.ALL[ct];
        int sh = u.lineH(Hud.SMALL);
        u.shade(0, 0, W, 19 + 2 * sh);
        u.text(sp.name, Hud.BIG, W / 2, 1, C_YEL, 1);
        u.text(sp.kind, Hud.SMALL, W / 2, 18, C_TEXT, 1);
        u.text(sp.driveName(), Hud.SMALL, W / 2, 18 + sh, C_TEXT, 1);
        u.arrow(8, 60, -1, C_YEL);
        u.arrow(W - 9, 60, 1, C_YEL);
        int lh = u.lineH(Hud.SMALL) + 1;
        int y = H - 4 * lh - 4;
        u.shade(0, y - 3, W, H - y + 3);
        u.text("0-100, асфальт", Hud.SMALL, 4, y, C_DIM, 0);
        u.drawSeconds(Cars.A100[ct] / 2, W - 4, y + 2, 1, C_TEXT, true);
        y += lh;
        u.text("0-50, снег", Hud.SMALL, 4, y, C_DIM, 0);
        u.drawSeconds(Cars.S50[ct] / 2, W - 4, y + 2, 1, C_TEXT, true);
        y += lh;
        u.text(Cars.NOTE[ct], Hud.SMALL, 4, y, C_TEXT, 0);
        y += lh;
        u.text("4/6 - машина, 5 - взять", Hud.SMALL, W / 2, y, C_DIM, 1);
        for (int i = 0; i < Cars.N; i++) {
            u.fill(W / 2 - 13 + i * 10, 21 + 2 * sh, 6, 3, i == ct ? C_SEL : 0x505050);
        }
    }

    private void menu(String title, String[] items, int y0) {
        Hud u = hud;
        int lh = u.lineH(Hud.BOLD) + 3;
        u.text(title, Hud.BIG, W / 2, y0, C_YEL, 1);
        int y = y0 + u.lineH(Hud.BIG) + 6;
        for (int i = 0; i < items.length; i++) {
            if (i == sel) {
                u.fill(14, y - 2, W - 28, lh, C_SEL);
            }
            u.text(items[i], Hud.BOLD, W / 2, y, C_TEXT, 1);
            y += lh;
        }
    }

    private static final String[] PAUSE = {"Продолжить", "Заново", "Выбор этапа", "Выход"};
    private static final String[] FIN = {"Ещё раз", "Выбор этапа", "Выход"};

    private void paintPause() {
        hud.shade(0, 0, W, H);
        drawMap(W - mapW - 2, 2, car, ghost, true);
        hud.drawTime(car.time(), false, 3, 3, 1, C_TEXT, false);
        String[] p = {"Продолжить", "Заново", "Выбор этапа", "Физика: " + Car.PHYS_NAME[Car.playerPhys], "Выход"};
        menu("Пауза", p, 26);
        hud.text("* - на дорогу (+5 с)", Hud.SMALL, W / 2, H - hud.lineH(Hud.SMALL) - 2, C_DIM, 1);
    }

    private void paintFinish() {
        Hud u = hud;
        u.shade(0, 0, W, H);
        u.text(track.name + ", " + Cars.ALL[car.type].name, Hud.BOLD, W / 2, 3, C_DIM, 1);
        int t = car.time();
        u.drawTime(t, false, W / 2 + 34, 18, 2, C_TEXT, true);
        int lh = u.lineH(Hud.SMALL) + 1;
        int y = 36;
        int[] sp = store.split[car.type][stage];
        if (newBest) {
            u.text("Лучшее время!", Hud.BOLD, W / 2, y, C_GOOD, 1);
        } else {
            u.text("Лучшее", Hud.SMALL, 8, y, C_DIM, 0);
            u.drawTime(store.best[car.type][stage], false, W - 8, y + 2, 1, C_DIM, true);
        }
        y += lh + 2;
        for (int k = 0; k < 2; k++) {
            u.text(CP[k], Hud.SMALL, 8, y, C_TEXT, 0);
            if (!newBest && sp[k] > 0) {
                int d = car.splits[k] - sp[k];
                u.drawTime(d, true, W - 8, y + 2, 1, d <= 0 ? C_GOOD : C_BAD, true);
            }
            u.drawTime(car.splits[k], false, 80, y + 2, 1, C_TEXT, true);
            y += lh;
        }
        if (car.penalty > 0) {
            u.text("штраф", Hud.SMALL, 8, y, C_BAD, 0);
            u.drawSeconds(car.penalty, W - 8, y + 2, 1, C_BAD, true);
            y += lh;
        }
        u.text("дольше всего в полёте", Hud.SMALL, 8, y, C_DIM, 0);
        u.drawSeconds(car.maxAir, W - 8, y + 2 + lh, 1, C_TEXT, true);
        menuAt(FIN, y + 2 * lh + 4);
    }

    private void menuAt(String[] items, int y) {
        Hud u = hud;
        int lh = u.lineH(Hud.BOLD) + 3;
        for (int i = 0; i < items.length; i++) {
            if (i == sel) {
                u.fill(14, y - 2, W - 28, lh, C_SEL);
            }
            u.text(items[i], Hud.BOLD, W / 2, y, C_TEXT, 1);
            y += lh;
        }
    }

    static final String[] HELP = {
        "#Руль: 4 и 6", "дольше держишь - круче", "#Газ 2, тормоз 8", "стоя 8 - задний ход",
        "«газ сам» - жми руль", "#Ручник: 5 или 0", "7 и 9 - ручник с рулём", "1 и 3 - газ с рулём",
        "#* - на дорогу, +5 с", "#Пауза - правая софт",
    };

    private void paintHelp() {
        Hud u = hud;
        u.shade(0, 0, W, H);
        int lh = u.lineH(Hud.SMALL);
        int y = 2;
        for (int i = 0; i < HELP.length; i++) {
            String s = HELP[i];
            if (s.charAt(0) == '#') {
                u.text(s.substring(1), Hud.BOLD, 3, y, C_YEL, 0);
            } else {
                u.text(s, Hud.SMALL, 6, y, C_TEXT, 0);
            }
            y += lh;
        }
    }

    // ================= карта этапа =================

    private void makeMap() {
        Track t = track;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = 0; i <= t.end; i++) {
            minX = Math.min(minX, t.px[i]);
            maxX = Math.max(maxX, t.px[i]);
            minZ = Math.min(minZ, t.pz[i]);
            maxZ = Math.max(maxZ, t.pz[i]);
        }
        int box = 30;
        int sx = (maxX - minX >> 16) + 1, sz = (maxZ - minZ >> 16) + 1;
        int s = Math.max(sx, sz);
        mapW = sx * box / s + 1;
        mapH = sz * box / s + 1;
        mapN = (t.end + 2) / 2;
        mapX = new int[mapN];
        mapY = new int[mapN];
        for (int k = 0; k < mapN; k++) {
            int i = Math.min(t.end, k * 2);
            mapX[k] = ((t.px[i] - minX) >> 16) * box / s;
            mapY[k] = mapH - 1 - ((t.pz[i] - minZ) >> 16) * box / s;
        }
    }

    /** Карта этапа в (x0, y0): линия трассы, старт и финиш, игрок (жёлтый) и призрак (голубой). */
    private void drawMap(int x0, int y0, Car c, Car g, boolean back) {
        int[] f = view.fb;
        if (back) {
            hud.shade(x0 - 2, y0 - 2, mapW + 4, mapH + 4);
        }
        for (int k = 0; k < mapN; k++) {
            int x = x0 + mapX[k], y = y0 + mapY[k];
            if (x >= 0 && x < W && y >= 0 && y < H) {
                f[y * W + x] = 0xE0E0E0;
            }
        }
        dot(x0, y0, track.start, 0x60FF70);
        dot(x0, y0, track.finish, 0xFF5040);
        if (g != null) {
            dot(x0, y0, g.idx, 0x80D0FF);
        }
        if (c != null) {
            dot(x0, y0, c.idx, C_YEL);
        }
    }

    private void dot(int x0, int y0, int idx, int col) {
        int k = Math.min(mapN - 1, idx / 2);
        hud.fill(x0 + mapX[k] - 1, y0 + mapY[k] - 1, 3, 3, col);
    }
}
