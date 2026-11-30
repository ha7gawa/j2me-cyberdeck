package games.factory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

import games.Game;
import games.GameHost;
import games.Main;
import games.Save;

/**
 * «Цех»: экран, клавиши и цикл. Вся логика мира - в World (и Trade), экраны Журнала - в Journal;
 * здесь управление курсором, меню и рисование видимой части карты.
 */
public final class FactoryGame extends Canvas implements Game, Main.Init, Runnable {
    static final int TS = Art.TS;
    static final String KEY = "factory";
    static final int TICK_MS = 1000 / World.TPS;
    /**
     * Самый короткий проход цикла, мс: вид сверху - 50 (20 к/с), изометрия и 3D - 33 (30 к/с),
     * «Экономия» - 66 (15 к/с). Кадр рисуется, только когда на экране что-то поменялось (тик мира,
     * мигание курсора, клавиша, сообщение, камера); дым 3D - не чаще 15 к/с; заставка - 10 к/с.
     * Мир от этого не зависит: тики идут по часам с шагом TICK_MS.
     */
    static final int PASS_TOP = 50, PASS_VIEW = 33, PASS_ECO = 66, PASS_ANIM = 66, PASS_TITLE = 100;
    /** Шаг счётчика frame (мигание, заставка), мс - не зависит от частоты кадров. */
    static final int FRAME_MS = 50;

    static final int S_TITLE = 0, S_PLAY = 1, S_PAUSE = 2, S_HELP = 4, S_RECIPE = 5, S_WIN = 6, S_JOURNAL = 7,
        S_NEWMAP = 8, S_FLIGHT = 9, S_CTRL = 10;
    /** Что можно строить, в порядке перебора клавишами 1/3; за ними - «Чертёж». */
    static final int[] TOOLS = {World.B_BELT, World.B_DRILL, World.B_FURNACE, World.B_CHEST, World.B_ASM,
        World.B_SPLIT, World.B_CROSS, World.B_GEN, World.B_SOLAR, World.B_BATT, World.B_POLE, World.B_CTRL};
    static final int TOOL_BP = 12, NTOOLS = 13;
    // «Вид» - запасной путь, если телефон не отдаёт игре левую софт-клавишу
    static final String[] MENU = {"Продолжить", "Вид", "Журнал", "Помощь", "Экономия", "Новая колония",
        "Сохранить и выйти"};
    static final int M_NEW = 5;
    static final String[] VIEW_NAMES = {"сверху", "изометрия", "3D"};
    static final String[] DIRS = {"вверх", "вправо", "вниз", "влево"};
    /** В изометрии - стороны света (север показывает значок в углу): коротко и не зависит от поворота. */
    static final String[] DIRS_ISO = {"север", "восток", "юг", "запад"};
    static final String[] SPEED = {"", "x1", "x2", "", "x4"};
    /** Части цены для нижней строки, заготовленные заранее: [обычные/типовые][здание][часть]. */
    static final String[][][] COSTS = new String[2][World.COST.length][2];

    static {
        for (int s = 0; s < 2; s++) {
            int[][] tab = s == 0 ? World.COST : World.COST2;
            for (int t = 0; t < tab.length; t++) {
                for (int j = 0; j < 2; j++) {
                    int[] c = tab[t];
                    COSTS[s][t][j] = c[j * 2 + 1] + World.ISHORT[c[j * 2]];
                }
            }
        }
    }

    // цвета интерфейса
    static final int C_BAR = 0x161A20, C_TEXT = 0xE8E8E0, C_DIM = 0x9098A0, C_ACC = 0xF0C040, C_BAD = 0xFF6050,
        C_GOOD = 0x70E070, C_PANEL = 0x22282F, C_EDGE = 0x5A6472;
    static final int TL = Graphics.TOP | Graphics.LEFT;

    GameHost host;
    World w;
    /** Колонии: наследие, архив чертежей, выбор карт, настройка «Экономия». */
    Colony meta = new Colony();
    final Journal journal = new Journal(this);
    Font f, fb, fl;
    int fh, mapY, mapH, sw = 128, sh = 160;

    int cx, cy;
    private int camX, camY;
    int tool;
    int bdir = 1;
    int speed = 1;
    int screen = S_TITLE;
    boolean info;
    private boolean hadSave;
    int menuSel, recSel, ctrlSel;
    private boolean confirmNew;
    private int scroll;
    private Vector help;
    /** Клетка, где только что положен конвейер: следующий соседний повернёт его к себе. */
    private int lastBelt = -1;
    /** Чертёж в руке и первый угол выделения (-1 - нет). */
    Blueprint clip;
    int mark = -1;
    private String toast;
    private final Vector banner = new Vector();
    private long bannerEnd;
    private long toastEnd;
    private int seenMsg, seenEv;

    // кэш текстов (пересчёт раз в тик, а не каждый кадр)
    private int cacheTick = -1, cacheCur = -1, cacheStamp = -1, stamp;
    private String goalLine = "", tileLine = "";
    private boolean topBad;
    private final Vector infoLines = new Vector();
    private int infoVer, bannerVer;

    // повтор клавиш
    private int held;
    private long heldAt, repAt;

    private volatile boolean running;
    private World savedWorld;
    private int savedTick, savedStamp, savedView;
    /** Счётчик для мигания и анимации заставки: шаг FRAME_MS по часам, а не по проходам цикла. */
    private int frame;
    /** Часы анимации 3D (дым, покачивание), мс; стоят на паузе, в меню и в «Экономии». */
    int animMs;

    // виды: сверху, изометрия с поворотом, 3D
    static final int V_TOP = 0, V_ISO = 1, V_3D = 2;
    static final String[] VNAME = {"Вид сверху", "Изометрия: * - поворот", "3D: 2468 курсор, 5 строить"};
    static final String[] ZOOM_NAME = {"близко", "средне", "далеко"};
    int view;
    final IsoView iso = new IsoView();
    View3D v3;
    /** M3G-рисовальщик (только если в телефоне есть M3G и игрок его включил клавишей 0). */
    private Scene3D m3g;
    boolean useM3g, autoOrbit;
    /** Зажатая клавиша камеры в 3D (джойстик) и время последнего шага камеры. */
    private int camHeld;
    private long camAt;
    // частота кадров для новых видов
    private int fpsN, fps;
    private long fpsT;
    int lastFrameMs;

    // ---- цикл и экономия батареи ----
    /** Что-то поменялось от клавиши - перерисовать при первой возможности. */
    boolean dirty = true;
    /** Решение step(): рисовать сейчас. */
    boolean paintReq;
    /** Игра свёрнута (звонок, другое окно): цикл спит в wait(). */
    boolean hidden;
    private long t0, animPrev;
    private int prevScreen = -1;
    // что видно на последнем кадре
    private int pTick = -1, pBlink = -1, pToast = -1, pBanner = -1, pHint = -1;
    long lastPaint = Long.MIN_VALUE / 2;
    /** Сколько раз вызван paint (тесты экономии). */
    int paints;

    public FactoryGame() {
    }

    public void init(GameHost h) {
        host = h;
        setFullScreenMode(true);
        f = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        fb = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        fl = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_LARGE);
        fh = f.getHeight();
        layout();
        Art.init();
        meta = Colony.load(Save.load(Colony.KEY));
        restore(Save.load(KEY));
        // есть карта - продолжаем её (и сохранения до 0.5, где колоний не было); нет - выбор карты
        meta.choosing = w == null;
        screen = S_TITLE;
    }

    /** Состояние из байтов сохранения (null - ничего); при мусоре w остаётся null. */
    void restore(byte[] data) {
        if (data != null) {
            try {
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
                World lw = World.load(in);
                cx = in.readByte();
                cy = in.readByte();
                tool = in.readByte();
                bdir = in.readByte() & 3;
                speed = in.readByte();
                if (tool < 0 || tool >= NTOOLS) {
                    tool = 0;
                }
                if (speed != 1 && speed != 2 && speed != 4) {
                    speed = 1;
                }
                // вид и поворот дописаны в версии 0.3.0 - в старых сохранениях их нет
                view = V_TOP;
                iso.rot = 0;
                if (in.available() >= 2) {
                    int vw = in.readByte();
                    iso.rot = in.readByte() & 3;
                    view = vw >= V_TOP && vw <= V_3D ? vw : V_TOP;
                }
                // 0.5: расширение экрана - чертёж в руке
                clip = null;
                if (in.available() >= 1 && in.readByte() == 1 && in.readBoolean()) {
                    clip = Blueprint.load(in);
                }
                w = lw;
                hadSave = true;
                seenMsg = w.msgSeq;
                seenEv = w.evSeq;
                clampCursor();
                follow(true);
            } catch (Throwable e) {
                w = null;
            }
        }
    }

    private void layout() {
        sw = getWidth();
        sh = getHeight();
        mapY = fh + 1;
        mapH = sh - mapY - (fh * 2 + 3);
        iso.sw = sw;
        iso.mapY = mapY;
        iso.mapH = mapH;
    }

    /** Новая карта с зерном seed без модификаторов (тесты передают своё). */
    void newGame(long seed) {
        meta.choosing = false;
        setup(new World(seed));
    }

    /** Подготовить экран к новому миру. */
    private void setup(World nw) {
        w = nw;
        cx = w.hubX - 2;
        cy = w.hubY;
        tool = 0;
        bdir = 1;
        speed = 1;
        info = false;
        lastBelt = -1;
        clip = null;
        mark = -1;
        seenMsg = 0;
        seenEv = w.evSeq;
        stamp++;
        follow(true);
    }

    /** Высадить колонию на выбранную карту (после перелёта или вместо брошенной). */
    void startColony(int c) {
        World old = w;
        boolean after = meta.choosing;
        World nw = meta.start(c);
        if (!after && old != null) {
            meta.abandon(old);
        }
        setup(nw);
        saveMeta();
        save();
        screen = S_PLAY;
        intro();
    }

    /** Улететь: улучшение p (или -1 - чертёж в руке), старая карта стирается, выбор новой. */
    void fly(int p) {
        meta.fly(w, p, p < 0 ? clip : null);
        Save.delete(KEY);
        w = null;
        savedWorld = null;
        clip = null;
        mark = -1;
        saveMeta();
        journal.mapSel = 0;
        journal.mapInfo = false;
        screen = S_NEWMAP;
    }

    /** Назад с выбора карты: к паузе, если карта есть; иначе - в меню сборника. */
    void leaveMapChoice() {
        if (w != null && !meta.choosing) {
            screen = S_PAUSE;
            return;
        }
        saveMeta();
        running = false;
        if (host != null) {
            host.exitGame();
        }
    }

    /** Взять чертёж из архива в руку. */
    void takeBlueprint(Blueprint b) {
        clip = b;
        mark = -1;
        tool = TOOL_BP;
        screen = S_PLAY;
        say("Чертёж: 5 - поставить");
    }

    /** Для тестов: подставить готовый мир. */
    void setWorld(World nw, int x, int y) {
        w = nw;
        cx = x;
        cy = y;
        seenMsg = w.msgSeq;
        seenEv = w.evSeq;
        meta.choosing = false;
        stamp++;
        follow(true);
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
        save();
    }

    synchronized boolean saveMeta() {
        try {
            return Save.store(Colony.KEY, meta.save());
        } catch (Throwable e) {
            return false;
        }
    }

    synchronized boolean save() {
        int vs = view * 4 + iso.rot;
        if (w == null || (w == savedWorld && w.tick == savedTick && stamp == savedStamp && vs == savedView)) {
            return w != null;
        }
        try {
            boolean ok = Save.store(KEY, state());
            if (ok) {
                savedWorld = w;
                savedTick = w.tick;
                savedStamp = stamp;
                savedView = vs;
            }
            return ok;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Байты сохранения: мир, экран (курсор, здание, направление, скорость, вид, поворот), чертёж. */
    byte[] state() throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        w.save(out);
        out.writeByte(cx);
        out.writeByte(cy);
        out.writeByte(tool);
        out.writeByte(bdir);
        out.writeByte(speed);
        out.writeByte(view);
        out.writeByte(iso.rot);
        out.writeByte(1);
        out.writeBoolean(clip != null);
        if (clip != null) {
            clip.save(out);
        }
        out.flush();
        return bo.toByteArray();
    }

    // ================= цикл =================

    /** Время, до которого мир уже отсчитан тиками. */
    long tickAt;

    /**
     * Тики по часам: сколько целых TICK_MS прошло с tickAt - столько и тиков (не больше 3 за проход,
     * после долгой паузы мир не «догоняет» рывком). Частота кадров на темп мира не влияет.
     */
    void clock(long now) {
        int n = 0;
        while (now - tickAt >= TICK_MS && n < 3) {
            for (int s = 0; s < speed; s++) {
                w.tick();
            }
            tickAt += TICK_MS;
            n++;
        }
        if (now - tickAt > TICK_MS * 3) {
            tickAt = now;
        }
    }

    /**
     * Один проход цикла (под замком): тики, повтор клавиш, камера; решить, рисовать ли (paintReq),
     * и вернуть, сколько спать, мс; -1 - спать до клавиши (notify). Экраны без движения (меню,
     * Журнал, помощь, выбор карты) не рисуются вовсе, пока ничего не нажато.
     */
    int step(long now) {
        if (t0 == 0) {
            t0 = now;
        }
        frame = (int) ((now - t0) / FRAME_MS);
        if (hidden) {
            prevScreen = -1;
            return -1;
        }
        boolean eco = meta.eco;
        int toastOn = toast != null && now < toastEnd ? 1 : 0;
        if (screen == S_PLAY && w != null) {
            if (prevScreen != S_PLAY) {
                tickAt = now;
                camAt = now;
                animPrev = now;
            }
            prevScreen = S_PLAY;
            clock(now);
            if (w.msgSeq != seenMsg) {
                seenMsg = w.msgSeq;
                goalDone();
            }
            if (w.evSeq != seenEv) {
                seenEv = w.evSeq;
                say(w.ev);
                toastOn = 1;
            }
            boolean moving = false;
            if (held != 0) {
                moving = true;
                if (now - heldAt > 280 && now - repAt > 80) {
                    repAt = now;
                    move(held);
                    dirty = true;
                }
            }
            if (view == V_3D) {
                moving |= camStep(now);
            }
            long da = now - animPrev;
            animPrev = now;
            if (!eco) {
                animMs += da > 200 ? 200 : (int) da;
            }
            int blink = !eco && (frame >> 2) % 3 == 2 ? 1 : 0;
            int bannerOn = bannerEnd > 0 && now < bannerEnd ? 1 : 0;
            int hint = view == V_3D ? (int) (now / 2500) : 0;
            boolean anim = view == V_3D && !eco;
            int minPass = eco ? PASS_ECO : view == V_TOP ? PASS_TOP : PASS_VIEW;
            if (anim && !moving && !autoOrbit) {
                // камера стоит: дым и тики - не чаще 15 к/с
                minPass = PASS_ANIM;
            }
            boolean change = dirty || moving || w.tick != pTick || blink != pBlink || toastOn != pToast
                || bannerOn != pBanner || hint != pHint;
            if ((change && (dirty || now - lastPaint >= minPass)) || (anim && now - lastPaint >= PASS_ANIM)) {
                paintReq = true;
                dirty = false;
                lastPaint = now;
                pTick = w.tick;
                pBlink = blink;
                pToast = toastOn;
                pBanner = bannerOn;
                pHint = hint;
            }
            // когда проснуться: следующий тик, смена мигания, конец сообщения, движение
            long next = tickAt + TICK_MS;
            if (!eco) {
                next = Math.min(next, t0 + ((frame >> 2) + 1) * 4L * FRAME_MS);
            }
            if (toastOn != 0) {
                next = Math.min(next, toastEnd);
            }
            if (bannerOn != 0) {
                next = Math.min(next, bannerEnd);
            }
            if (view == V_3D) {
                next = Math.min(next, (now / 2500 + 1) * 2500);
            }
            if (moving || (view == V_3D && autoOrbit)) {
                next = Math.min(next, lastPaint + minPass);
            }
            if (anim) {
                next = Math.min(next, lastPaint + PASS_ANIM);
            }
            if (change && !paintReq) {
                next = Math.min(next, lastPaint + minPass);
            }
            return (int) Math.max(2, next - now);
        }
        // мир стоит
        tickAt = now;
        if (prevScreen != screen) {
            prevScreen = screen;
            dirty = true;
        }
        if (toastOn != pToast) {
            pToast = toastOn;
            dirty = true;
        }
        if (screen == S_TITLE && !eco) {
            paintReq = true;
            dirty = false;
            lastPaint = now;
            return PASS_TITLE;
        }
        if (dirty) {
            paintReq = true;
            dirty = false;
            lastPaint = now;
        }
        return toastOn != 0 ? (int) Math.max(2, toastEnd - now) : -1;
    }

    public void run() {
        while (running) {
            long now = System.currentTimeMillis();
            int wait;
            boolean p;
            synchronized (this) {
                wait = step(now);
                p = paintReq;
                paintReq = false;
            }
            if (p) {
                // Частичная перерисовка окна карты/3D экономит ~3.4 мс/кадр на дисплее Nokia 3109c,
                // когда верхняя и нижняя полосы не менялись!
                boolean mapOnly = false;
                synchronized (this) {
                    if (screen == S_PLAY && w != null && !info && (bannerEnd == 0 || now >= bannerEnd)
                            && barTop != null && barBot != null) {
                        refresh();
                        if (barsClean(now)) {
                            mapOnly = true;
                        }
                    }
                }
                if (mapOnly) {
                    repaint(0, mapY, sw, mapH);
                } else {
                    repaint();
                }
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
                    if (wait < 0) {
                        wait();
                    } else {
                        long left = wait - (System.currentTimeMillis() - now);
                        wait(left < 2 ? 2 : left);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** Телефон закрыл экран игры (звонок, другое окно) - встать на паузу и уснуть. */
    protected void hideNotify() {
        synchronized (this) {
            held = 0;
            camHeld = 0;
            hidden = true;
            if (screen == S_PLAY) {
                screen = S_PAUSE;
                menuSel = 0;
                confirmNew = false;
            }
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

    // ================= клавиши =================

    protected void keyPressed(int k) {
        synchronized (this) {
            onKey(k);
            dirty = true;
            scrValid = false;
            notifyAll();
        }
    }

    protected void keyReleased(int k) {
        held = 0;
        camHeld = 0;
    }

    /** 3D: зажатый джойстик крутит и наклоняет камеру (по времени, а не по кадрам), 5 - автовращение. */
    boolean camStep(long now) {
        long dt = now - camAt;
        camAt = now;
        View3D v = v3;
        if (v == null || (camHeld == 0 && !autoOrbit)) {
            return false;
        }
        if (dt <= 0 || dt > 300) {
            return true;
        }
        int d = (int) dt;
        if (camHeld == LEFT) {
            v.yaw += d * 200 / 1000;
        } else if (camHeld == RIGHT) {
            v.yaw -= d * 200 / 1000;
        } else if (camHeld == UP) {
            v.pitch = Math.min(View3D.PITCH_MAX, v.pitch + d * 110 / 1000);
        } else if (camHeld == DOWN) {
            v.pitch = Math.max(View3D.PITCH_MIN, v.pitch - d * 110 / 1000);
        } else if (autoOrbit) {
            v.yaw += d * 48 / 1000;
        }
        v.yaw &= View3D.ANG - 1;
        return true;
    }

    /** Название направления d (в мире) так, как его видно на экране в текущем виде. */
    String dirName(int d) {
        return view == V_ISO ? DIRS_ISO[d & 3] : DIRS[(d + vr()) & 3];
    }

    /** Поворот вида: к направлению в мире прибавить vr() - получится направление на экране. */
    int vr() {
        if (view == V_ISO) {
            return iso.rot;
        }
        if (view == V_3D && v3 != null) {
            return (4 - (((v3.yaw + View3D.ANG / 8) >> 8) & 3)) & 3;
        }
        return 0;
    }

    /** Следующий вид: сверху - изометрия - 3D. */
    void cycleView() {
        view = (view + 1) % 3;
        held = 0;
        camHeld = 0;
        stamp++;
        if (view == V_ISO) {
            iso.w = w;
            iso.follow(cx, cy, true);
        } else if (view == V_TOP) {
            follow(true);
        }
        fpsN = 0;
        fpsT = 0;
        say(VNAME[view]);
    }

    /** Клавиши 3D-вида: джойстик крутит/наклоняет камеру, 2468 двигают курсор, 5 строит, * - зум. */
    private boolean key3D(int k) {
        View3D v = v3;
        if (v == null) {
            return false;
        }
        switch (k) {
            case KEY_NUM2:
            case KEY_NUM4:
            case KEY_NUM6:
            case KEY_NUM8: {
                // цифры двигают курсор (точку стройки) - в сторону, куда смотрит камера
                int act = k == KEY_NUM2 ? UP : k == KEY_NUM8 ? DOWN : k == KEY_NUM4 ? LEFT : RIGHT;
                move(act);
                held = act;
                heldAt = System.currentTimeMillis();
                repAt = heldAt;
                return true;
            }
            case KEY_NUM5:
                fireKey();
                return true;
            case KEY_STAR:
                v.zoom = (v.zoom + 1) % View3D.ZOOMS;
                say("Масштаб: " + ZOOM_NAME[v.zoom]);
                return true;
            default:
                break;
        }
        if (k < 0 && k >= -5) {
            int act = action(k);
            if (act == FIRE) {
                fireKey();
                return true;
            }
            if (act != 0) {
                camHeld = act;
                camAt = System.currentTimeMillis();
                // короткое нажатие - сразу заметный шаг
                if (act == LEFT) {
                    v.yaw += 24;
                } else if (act == RIGHT) {
                    v.yaw -= 24;
                } else if (act == UP) {
                    v.pitch = Math.min(View3D.PITCH_MAX, v.pitch + 12);
                } else {
                    v.pitch = Math.max(View3D.PITCH_MIN, v.pitch - 12);
                }
                v.yaw &= View3D.ANG - 1;
                stamp++;
                return true;
            }
        }
        return false;
    }

    /** 0 в 3D: свой рисовальщик или M3G. M3G-класс грузится по имени, только если M3G есть. */
    private void toggleM3g() {
        if (useM3g) {
            useM3g = false;
            say("3D: свой рисовальщик");
            return;
        }
        if (m3g == null) {
            try {
                Class.forName("javax.microedition.m3g.Graphics3D");
                m3g = (Scene3D) Class.forName("games.factory.M3gView").newInstance();
            } catch (Throwable e) {
                say("M3G нет - свой рисовальщик");
                return;
            }
        }
        useM3g = true;
        say("3D: M3G");
    }

    protected void keyRepeated(int k) {
        // повтор делаем сами в цикле: одинаково на всех телефонах
    }

    /** Направление по клавише: 2/4/6/8/5 и джойстик. */
    private int action(int k) {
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

    void onKey(int k) {
        int act = action(k);
        boolean soft = k == -6 || k == -7;
        switch (screen) {
            case S_TITLE:
                if (act == FIRE || soft) {
                    if (w == null || meta.choosing) {
                        meta.choosing = true;
                        journal.mapSel = 0;
                        screen = S_NEWMAP;
                        return;
                    }
                    screen = S_PLAY;
                    if (w.tick == 0 && w.nlist == 0) {
                        intro();
                    }
                }
                return;
            case S_WIN:
                if (act == FIRE || soft || k == KEY_NUM0) {
                    screen = S_PLAY;
                }
                return;
            case S_PAUSE:
                pauseKey(k, act, soft);
                return;
            case S_HELP:
                if (act == UP) {
                    scroll = Math.max(0, scroll - (pageLines() - 1));
                } else if (act == DOWN) {
                    scroll = Math.min(Math.max(0, help.size() - pageLines()), scroll + pageLines() - 1);
                } else {
                    screen = S_PLAY;
                }
                return;
            case S_RECIPE:
                recipeKey(k, act, soft);
                return;
            case S_CTRL:
                ctrlKey(k, act, soft);
                return;
            case S_JOURNAL:
                journal.key(k, act);
                return;
            case S_NEWMAP:
                journal.mapKey(k, act);
                return;
            case S_FLIGHT:
                journal.flightKey(k, act);
                return;
            default:
                break;
        }
        if (bannerEnd == Long.MAX_VALUE) {
            bannerEnd = 0; // вступление убирается первой клавишей и больше ничего не делает
            return;
        }
        if (k == -6) {
            cycleView();
            return;
        }
        if (soft) {
            screen = S_PAUSE;
            menuSel = 0;
            confirmNew = false;
            held = 0;
            camHeld = 0;
            return;
        }
        if (view == V_3D && key3D(k)) {
            return;
        }
        if (view == V_ISO && k == KEY_STAR) {
            iso.rot = (iso.rot + 1) & 3;
            iso.follow(cx, cy, true);
            stamp++;
            say("Поворот " + iso.rot * 90 + " гр.");
            return;
        }
        switch (k) {
            case KEY_NUM1:
                cycleTool(-1);
                return;
            case KEY_NUM3:
                cycleTool(1);
                return;
            case KEY_NUM7:
                rotateKey();
                return;
            case KEY_NUM9:
                demolishKey();
                return;
            case KEY_NUM0:
                info = !info;
                stamp++;
                return;
            case KEY_STAR:
                openJournal(Journal.T_GOALS);
                return;
            case KEY_POUND:
                speed = speed == 1 ? 2 : speed == 2 ? 4 : 1;
                say("Скорость x" + speed);
                return;
            default:
                break;
        }
        if (act == UP || act == DOWN || act == LEFT || act == RIGHT) {
            move(act);
            held = act;
            heldAt = System.currentTimeMillis();
            repAt = heldAt;
        } else if (act == FIRE) {
            fireKey();
        }
    }

    /** Журнал на вкладке t (мир стоит, пока он открыт). */
    void openJournal(int t) {
        journal.open(t);
        held = 0;
        camHeld = 0;
        screen = S_JOURNAL;
    }

    private void move(int act) {
        int d = act == UP ? 0 : act == RIGHT ? 1 : act == DOWN ? 2 : 3;
        // джойстик - по экрану: в повёрнутом виде «вверх» - это другое направление в мире
        d = (d - vr()) & 3;
        cx += World.DX[d];
        cy += World.DY[d];
        clampCursor();
        follow(false);
    }

    private void clampCursor() {
        cx = Math.max(0, Math.min(World.W - 1, cx));
        cy = Math.max(0, Math.min(World.H - 1, cy));
    }

    /** Камера держит курсор не ближе двух клеток к краю окна карты. */
    private void follow(boolean center) {
        int px = cx * TS, py = cy * TS;
        if (center) {
            camX = px - sw / 2 + TS / 2;
            camY = py - mapH / 2 + TS / 2;
        } else {
            if (px < camX + TS * 2) {
                camX = px - TS * 2;
            } else if (px + TS > camX + sw - TS * 2) {
                camX = px + TS - sw + TS * 2;
            }
            if (py < camY + TS * 2) {
                camY = py - TS * 2;
            } else if (py + TS > camY + mapH - TS * 2) {
                camY = py + TS - mapH + TS * 2;
            }
        }
        camX = Math.max(0, Math.min(World.W * TS - sw, camX));
        camY = Math.max(0, Math.min(World.H * TS - mapH, camY));
        iso.w = w;
        if (view == V_ISO) {
            iso.follow(cx, cy, center);
        }
    }

    /** Выбранное здание (0 - в руке чертёж). */
    int toolType() {
        return tool < TOOLS.length ? TOOLS[tool] : 0;
    }

    private void cycleTool(int s) {
        for (int k = 1; k <= NTOOLS; k++) {
            int t = (tool + s * k + NTOOLS * 2) % NTOOLS;
            if (t == TOOL_BP || w.unlocked(TOOLS[t])) {
                tool = t;
                break;
            }
        }
        lastBelt = -1;
        mark = -1;
    }

    private void rotateKey() {
        lastBelt = -1;
        if (tool == TOOL_BP && clip != null) {
            clip = clip.rotate();
            stamp++;
            return;
        }
        int t = w.building(cx, cy);
        if (t != 0 && t != World.B_HUB && t != World.B_SPLIT && t != World.B_CROSS
                && (t < World.B_GEN || t > World.B_POLE)) {
            bdir = (w.dirAt(cx, cy) + 1) & 3;
            w.rotate(cx, cy, bdir);
        } else {
            bdir = (bdir + 1) & 3;
        }
        stamp++;
    }

    private void demolishKey() {
        lastBelt = -1;
        if (tool == TOOL_BP && (clip != null || mark >= 0)) {
            clip = null;
            mark = -1;
            say("Чертёж убран");
            stamp++;
            return;
        }
        int t = w.building(cx, cy);
        if (t == World.B_HUB) {
            say("Базу снести нельзя");
        } else if (w.demolish(cx, cy)) {
            say("Снесено, всё на склад");
        }
        stamp++;
    }

    /** 5 с чертежом в руке: первый угол, второй угол (снять), поставить. */
    private void blueprintKey() {
        int i = cy * World.W + cx;
        if (clip != null) {
            int n = clip.paste(w, cx, cy);
            say("Поставлено " + n + " из " + clip.count());
        } else if (mark < 0) {
            mark = i;
            say("Второй угол - 5 (до 10x10)");
        } else {
            clip = Blueprint.copy(w, mark % World.W, mark / World.W, cx, cy);
            mark = -1;
            say(clip != null ? "Чертёж снят: " + clip.count() + " зданий" : "Там нет зданий");
        }
    }

    private void fireKey() {
        stamp++;
        if (tool == TOOL_BP) {
            blueprintKey();
            return;
        }
        int t = w.building(cx, cy);
        int i = cy * World.W + cx;
        if (t == World.B_ASM) {
            screen = S_RECIPE;
            recSel = w.recipeAt(cx, cy);
            return;
        }
        if (t == World.B_CTRL) {
            screen = S_CTRL;
            ctrlSel = 0;
            return;
        }
        if (t == World.B_HUB) {
            info = true;
            return;
        }
        if (t != 0) {
            rotateKey();
            return;
        }
        int type = TOOLS[tool];
        int d = bdir;
        // прокладка: новый конвейер рядом с только что положенным - тот поворачивается к новому
        if (type == World.B_BELT && lastBelt >= 0 && w.bt[lastBelt] == World.B_BELT) {
            int lx = lastBelt % World.W, ly = lastBelt / World.W;
            for (int k = 0; k < 4; k++) {
                if (lx + World.DX[k] == cx && ly + World.DY[k] == cy) {
                    d = k;
                }
            }
        }
        int e = w.place(cx, cy, type, d);
        if (e == World.OK) {
            if (d != bdir) {
                w.rotate(lastBelt % World.W, lastBelt / World.W, d);
                bdir = d;
            }
            lastBelt = type == World.B_BELT ? i : -1;
        } else {
            lastBelt = -1;
            say(error(e, type, i));
        }
    }

    private String error(int e, int type, int i) {
        switch (e) {
            case World.E_BUSY:
                return "Клетка занята";
            case World.E_TERRAIN:
                return w.ter[i] == World.T_WATER && (w.mods & World.M_ISLANDS) != 0 ? "На воду - только конвейер"
                    : "Здесь строить нельзя";
            case World.E_ORE:
                return "Бур ставится на руду";
            case World.E_LOCKED:
                return "Ещё закрыто";
            case World.E_COST: {
                int m = w.missing(type);
                return m == 0 ? "Сваи: нужен 1 Кр" : "Не хватает: " + World.INAME[m];
            }
            default:
                return "Нельзя";
        }
    }

    /** Подсказка в начале новой карты. */
    void intro() {
        banner.removeAllElements();
        banner.addElement("#Колония " + (w.colony + 1));
        if (w.mods != 0) {
            wrapInto(Journal.mods(w.mods), banner, sw - 20);
        }
        wrapInto(w.colony == 0 ? "Руду и уголь - в печь, пластины - на Базу. 1 и 3 - здание, 5 - строить, "
            + "* - журнал." : "* - журнал: заказы, рынок, наука.", banner, sw - 20);
        banner.addElement("#любая клавиша");
        bannerEnd = Long.MAX_VALUE; // висит до первой клавиши
        bannerVer++;
    }

    /** Цель выполнена: плашка над картой на 4 с, после последней цели - экран победы. */
    void goalDone() {
        banner.removeAllElements();
        banner.addElement("#Цель выполнена!");
        wrapInto(w.msg, banner, sw - 20);
        bannerEnd = System.currentTimeMillis() + 4000;
        bannerVer++;
        stamp++;
        if (w.won() && w.msgSeq == World.NG) {
            screen = S_WIN;
        }
    }

    void say(String s) {
        toast = s;
        toastEnd = System.currentTimeMillis() + 2500;
    }

    /** Сообщение ещё показывается (Журнал пишет его вместо подсказки). */
    String toastNow() {
        return toast != null && System.currentTimeMillis() < toastEnd ? toast : null;
    }

    private void pauseKey(int k, int act, boolean soft) {
        int mlen = view == V_3D ? MENU.length + 1 : MENU.length;
        if (act == UP) {
            menuSel = (menuSel + mlen - 1) % mlen;
            confirmNew = false;
        } else if (act == DOWN) {
            menuSel = (menuSel + 1) % mlen;
            confirmNew = false;
        } else if (k == -7) {
            screen = S_PLAY;
        } else if (act == FIRE || k == -6) {
            if (view == V_3D && menuSel == MENU.length) {
                toggleM3g();
                screen = S_PLAY;
                return;
            }
            switch (menuSel) {
                case 0:
                    screen = S_PLAY;
                    break;
                case 1:
                    cycleView();
                    screen = S_PLAY;
                    break;
                case 2:
                    openJournal(Journal.T_ORDERS);
                    break;
                case 3:
                    openHelp();
                    break;
                case 4:
                    meta.eco = !meta.eco;
                    saveMeta();
                    break;
                case M_NEW:
                    if (confirmNew) {
                        journal.mapSel = 0;
                        journal.mapInfo = false;
                        screen = S_NEWMAP;
                    } else {
                        confirmNew = true;
                    }
                    break;
                default:
                    save();
                    saveMeta();
                    running = false;
                    if (host != null) {
                        host.exitGame();
                    }
                    break;
            }
        }
    }

    private void recipeKey(int k, int act, boolean soft) {
        if (act == UP) {
            recSel = (recSel + World.NR - 1) % World.NR;
        } else if (act == DOWN) {
            recSel = (recSel + 1) % World.NR;
        } else if (act == FIRE) {
            if (!w.recipeOpen(recSel)) {
                say("Рецепт ещё закрыт");
                return;
            }
            if (w.recipeAt(cx, cy) != recSel) {
                w.setRecipe(cx, cy, recSel);
                say("Рецепт: " + World.RNAME[recSel]);
            }
            screen = S_PLAY;
        } else {
            screen = S_PLAY;
        }
        stamp++;
    }

    /** Клавиши редактора программы контроллера: 2/8 - строка, 4/6 - значение, 5/прав. - готово. */
    private void ctrlKey(int k, int act, boolean soft) {
        int i = cy * World.W + cx;
        if (w.bt[i] != World.B_CTRL) {
            screen = S_PLAY;
            return;
        }
        int cond = w.it[i], item = w.a[i], thr = w.b[i], outAct = w.rc[i];
        if (act == UP) {
            ctrlSel = (ctrlSel + 3) & 3;
        } else if (act == DOWN) {
            ctrlSel = (ctrlSel + 1) & 3;
        } else if (act == LEFT || act == RIGHT) {
            int d = act == RIGHT ? 1 : -1;
            if (ctrlSel == 0) {
                cond = (cond + d + World.NC) % World.NC;
            } else if (ctrlSel == 1) {
                item = 1 + ((item - 1 + d + (World.NI - 1)) % (World.NI - 1));
            } else if (ctrlSel == 2) {
                thr = 1 + ((thr - 1 + d + 20) % 20);
            } else {
                outAct ^= 1;
            }
            w.setCtrl(cx, cy, cond, item, thr, outAct);
        } else {
            say("Логика: " + w.ctrlRule(i));
            screen = S_PLAY;
        }
        stamp++;
    }

    private int pageLines() {
        return (sh - fh - 8) / fh;
    }

    // ================= тексты экранов =================

    static final String HELP = "#Как играть\n"
        + "Добывайте руду бурами, плавьте её в печах, делайте детали в сборщиках и везите всё конвейерами "
        + "на Базу - большое здание в центре. Со склада Базы платится стройка. Выполняйте цели: "
        + "открываются новые здания и рецепты. Берите заказы, торгуйте, изучайте науку - и улетайте "
        + "колонией на новую карту.\n"
        + "#Клавиши\n"
        + "2 4 6 8, джойстик - курсор (держать - быстро)\n"
        + "5 - построить. На здании - повернуть, на сборщике - выбрать рецепт\n"
        + "1 и 3 - выбор здания (последний - чертёж)\n"
        + "7 - повернуть\n"
        + "9 - снести (цена и груз вернутся)\n"
        + "0 - сведения о клетке\n"
        + "* - журнал (в изометрии - поворот, журнал - из меню)\n"
        + "# - скорость x1, x2, x4\n"
        + "Правая клавиша - меню\n"
        + "Левая клавиша - вид: сверху, изометрия, 3D\n"
        + "#Журнал\n"
        + "Пять вкладок, 4 и 6 - листать вкладки, 2 и 8 - пункты. Пока журнал открыт, цех стоит.\n"
        + "Цели и склад - что делать дальше и что есть.\n"
        + "Заказы - заказчик хочет столько-то штук за столько-то минут. 5 - взять (не больше двух). "
        + "Пока заказ действует, привезённые на Базу штуки уходят заказчику, а не на склад. Успел - "
        + "монеты и репутация, не успел - репутация падает. 9 - бросить заказ.\n"
        + "Рынок - цены плавают каждые полминуты. 5 - продать 10 штук со склада, 0 - купить 10. "
        + "Чем больше продаёте одного, тем он дешевле. Стрелка - цена выше или ниже обычной.\n"
        + "Наука - шесть ступеней, на каждой два пути, взять можно только один: второй закрывается. "
        + "Платится монетами.\n"
        + "Колония - готовность к перелёту, наследие, чертежи, история.\n"
        + "#Колонии\n"
        + "Колония, выполнившая все 5 целей и набравшая репутацию 25, может улететь. С собой - одно: "
        + "улучшение (наследие, оно остаётся навсегда) или чертёж в руке. Новая карта выбирается из "
        + "трёх, у каждой свои особенности: бедные недра, острова, засуха, бури... Чем выше риск, тем "
        + "щедрее заказы и богаче выбор при следующем перелёте. Цели каждой следующей колонии больше.\n"
        + "#Чертёж\n"
        + "Последний пункт в выборе зданий. 5 - первый угол, 5 - второй угол: здания в прямоугольнике "
        + "(до 10x10) сняты. Дальше 5 ставит копию (курсор - левый верхний угол) по обычным ценам, "
        + "7 - повернуть, 9 - убрать. Рамка видна в виде сверху.\n"
        + "#Виды\n"
        + "Изометрия - карта наискосок, здания с высотой. * - повернуть на 90 градусов. Джойстик "
        + "двигает курсор по экрану: вверх - вверх-вправо, вправо - вниз-вправо. Стрелка в углу "
        + "показывает, где север карты; выходы зданий в сведениях - по сторонам света. Строить "
        + "можно так же, как сверху. Журнал - через меню.\n"
        + "3D - полноценная стройка в объёме! Джойстик - вращать и наклонять камеру, "
        + "2 4 6 8 - двигать курсор по карте, 5 - строить или настроить, 1 и 3 - выбор здания, "
        + "7 - повернуть, 9 - снести, 0 - сведения, * - масштаб, # - скорость. "
        + "Сменить свой 3D на M3G можно через меню паузы (правая клавиша).\n"
        + "#Здания\n"
        + "Конвейер - везёт предметы по стрелке, клетка за 0,5 с. Кладите подряд: новый конвейер "
        + "поворачивает предыдущий к себе, так легко делать повороты.\n"
        + "Бур - только на руде, раз в 2 с выдаёт кусок вперёд.\n"
        + "Печь - руда и уголь дают пластину, камень - кирпич. Уголь - на 4 плавки. "
        + "Берёт с любой стороны, выдаёт вперёд.\n"
        + "Сборщик - делает деталь по рецепту (5 - сменить).\n"
        + "Ящик - копит до 50 штук одного вида и выдаёт вперёд.\n"
        + "Развилка - раздаёт предметы по очереди во все стороны, кроме входа.\n"
        + "Перекрёсток - два потока проходят насквозь, не смешиваясь.\n"
        + "#Рецепты\n"
        + "Шестерня: 2 ЖП\n"
        + "Провод: 1 МП - 2 провода\n"
        + "Схема: 1 ЖП и 3 провода\n"
        + "Мотор: 2 шестерни и схема\n"
        + "#Сокращения\n"
        + "ЖР, МР - железная и медная руда, Уг - уголь, Км - камень, ЖП, МП - пластины, Кр - кирпич, "
        + "Шс - шестерня, Пр - провод, Сх - схема, Мт - мотор, м - монеты.\n"
        + "#Экономия\n"
        + "Пункт меню «Экономия»: не больше 15 кадров в секунду, курсор не мигает, дым в 3D стоит. "
        + "Меню и журнал рисуются только по нажатию в любом режиме.\n"
        + "#Советы\n"
        + "Бур можно ставить вплотную к печи - руда пойдёт сразу в неё, уголь тоже. "
        + "Если выход занят, здание ждёт: предметы не пропадают. Красная точка - выход забит. "
        + "Игра сохраняется при выходе.";

    private void openHelp() {
        if (help == null) {
            help = new Vector();
            wrapInto(HELP, help, sw - 10);
        }
        scroll = 0;
        screen = S_HELP;
    }

    static String cost(World w, int type) {
        int[] c = w.cost[type];
        String s = c[1] + World.ISHORT[c[0]];
        if (c[2] != 0) {
            s += " " + c[3] + World.ISHORT[c[2]];
        }
        return s;
    }

    /** Разбить текст на строки по ширине. '#' в начале абзаца - заголовок. */
    void wrapInto(String s, Vector out, int width) {
        int p = 0;
        while (p <= s.length()) {
            int e = s.indexOf('\n', p);
            if (e < 0) {
                e = s.length();
            }
            String par = s.substring(p, e);
            if (par.startsWith("#")) {
                out.addElement(par);
            } else {
                String pre = "";
                if (par.length() > 0 && par.charAt(0) < ' ') {
                    pre = par.substring(0, 1);
                    par = par.substring(1);
                }
                // отступ продолжения - только у строк-списков вида «клавиша - что делает»
                int dash = par.indexOf(" - ");
                String indent = dash >= 0 && dash < 22 ? "  " : "";
                String line = "";
                int q = 0;
                while (q < par.length()) {
                    int sp = par.indexOf(' ', q);
                    if (sp < 0) {
                        sp = par.length();
                    }
                    String word = par.substring(q, sp);
                    String cand = line.length() == 0 ? word : line + " " + word;
                    if (line.length() > 0 && f.stringWidth(cand) > width) {
                        out.addElement(pre + line);
                        line = indent + word;
                    } else {
                        line = cand;
                    }
                    q = sp + 1;
                }
                out.addElement(pre + line);
            }
            p = e + 1;
        }
    }

    /** Пересчитать строки состояния, если сменился тик, клетка под курсором или что-то построено. */
    private void refresh() {
        int cur = cy * World.W + cx;
        if (cacheTick == w.tick && cacheCur == cur && cacheStamp == stamp) {
            return;
        }
        cacheTick = w.tick;
        cacheCur = cur;
        cacheStamp = stamp;
        // верхняя строка: буря, заказ (через раз по 4 с) или цель
        Trade tr = w.trade;
        topBad = false;
        if (w.storm()) {
            goalLine = "Буря! Буры стоят " + Journal.time(w.stormEnd - w.tick);
            topBad = true;
        } else if (w.hasPower() && (w.pwrPct < 100 || ((w.tick >> 5) & 1) == 1 && tr.na == 0)) {
            String dn = w.isNight() ? "Ночь" : "День";
            goalLine = w.pwrSup + "/" + w.pwrDem + "кВт " + dn + (w.battCap > 0 ? " " + w.battPct + "%" : "");
            topBad = w.pwrPct < 100;
        } else if (tr.na > 0 && ((w.tick >> 5) & 1) == 1) {
            int j = (w.tick >> 6) % tr.na;
            goalLine = "Заказ " + World.ISHORT[tr.ai[j]] + " " + tr.ag[j] + "/" + tr.an[j] + " "
                + Journal.time(tr.ae[j] - w.tick);
            topBad = tr.ae[j] - w.tick < 60 * World.TPS;
        } else if (w.lvl < World.NG) {
            int[] req = World.GOAL[w.lvl];
            StringBuffer sb = new StringBuffer();
            sb.append(w.lvl + 1).append(')');
            for (int j = 0; j < 2; j++) {
                if (req[j * 2] != 0) {
                    sb.append(' ').append(World.ISHORT[req[j * 2]]).append(' ').append(w.gp[j]).append('/')
                        .append(w.goalNeed(w.lvl, j));
                }
            }
            goalLine = sb.toString();
        } else if (!w.canFly()) {
            goalLine = "Для перелёта: реп. " + tr.rep + "/" + Trade.FLY_REP;
        } else {
            goalLine = "Готовы к перелёту! Мт " + w.delivered[World.I_MOTOR];
        }
        infoLines.removeAllElements();
        describe(cur, infoLines);
        infoVer++;
        int b = w.bt[cur];
        if (b == 0) {
            int tr2 = w.ter[cur];
            tileLine = World.TNAME[tr2] + (tr2 >= World.T_ROCK ? (tr2 == World.T_WATER && (w.mods
                & World.M_ISLANDS) != 0 ? " - на сваях" : " - нельзя") : tr2 > 0 ? " - для бура" : "");
        } else {
            tileLine = World.BNAME[b] + ": " + infoLines.elementAt(1);
        }
    }

    /** Описание клетки: первая строка - заголовок, вторая - самое важное (идёт в нижнюю строку). */
    private void describe(int i, Vector v) {
        int t = w.bt[i];
        int[] s = w.stock;
        switch (t) {
            case 0: {
                int tr = w.ter[i];
                v.addElement(World.TNAME[tr]);
                v.addElement(tr >= World.T_ROCK ? "строить нельзя" : tr == 0 ? "можно строить"
                    : "ставьте сюда бур");
                if (w.ore != null && tr >= World.T_IRON && tr <= World.T_STONE) {
                    v.addElement("В жиле: " + w.ore[i]);
                }
                break;
            }
            case World.B_BELT:
            case World.B_SPLIT:
            case World.B_CROSS:
                v.addElement(t == World.B_BELT ? "Конвейер, " + dirName(w.dir[i]) : World.BNAME[t]);
                v.addElement(w.it[i] != 0 ? World.ISHORT[w.it[i]] : "пусто");
                if (w.it[i] != 0) {
                    v.addElement(World.INAME[w.it[i]]);
                }
                break;
            case World.B_DRILL:
                v.addElement("Бур, выход " + dirName(w.dir[i]));
                if (w.exhausted(i)) {
                    v.addElement("жила иссякла");
                    v.addElement("Перенесите бур (9 - снести)");
                } else {
                    v.addElement(World.ISHORT[w.ter[i]] + " " + w.o[i] + "/" + World.DRILL_OUT + "  " + pct(i));
                    v.addElement("Добывает: " + World.INAME[w.ter[i]]);
                    if (w.ore != null) {
                        v.addElement("В жиле осталось: " + w.ore[i]);
                    }
                    if (w.storm()) {
                        v.addElement("Буря - стоит");
                    }
                }
                break;
            case World.B_FURNACE: {
                v.addElement("Печь, выход " + dirName(w.dir[i]));
                StringBuffer sb = new StringBuffer();
                sb.append(w.a[i] > 0 ? World.ISHORT[w.it[i]] : "руда").append(' ').append(w.a[i]);
                sb.append(" Уг ").append(w.b[i]).append(" > ");
                sb.append(w.o[i] > 0 ? World.ISHORT[w.ok[i]] : "").append(w.o[i]);
                v.addElement(sb.toString());
                v.addElement("Заряд угля: " + w.rc[i] + " плавки");
                v.addElement("Ход: " + pct(i));
                break;
            }
            case World.B_ASM: {
                int r = w.rc[i];
                int[] rec = World.REC[r];
                v.addElement("Сборщик: " + World.RNAME[r]);
                StringBuffer sb = new StringBuffer();
                sb.append(World.ISHORT[rec[0]]).append(' ').append(w.a[i]).append('/').append(w.ra[r]);
                if (rec[2] != 0) {
                    sb.append(' ').append(World.ISHORT[rec[2]]).append(' ').append(w.b[i]).append('/')
                        .append(w.rb[r]);
                }
                sb.append(" > ").append(w.o[i]);
                v.addElement(sb.toString());
                v.addElement("Выход " + dirName(w.dir[i]) + ", ход " + pct(i));
                v.addElement("5 - сменить рецепт");
                break;
            }
            case World.B_CHEST:
                v.addElement("Ящик, выход " + dirName(w.dir[i]));
                v.addElement(w.o[i] > 0 ? World.ISHORT[w.ok[i]] + " " + w.o[i] + "/" + World.CHEST_CAP : "пусто");
                break;
            case World.B_GEN:
                v.addElement("ТЭЦ (уголь -> ток)");
                v.addElement((w.mp[i] > 0 ? "+" + World.GEN_KW + "кВт" : "стоит") + " Уг " + w.b[i]);
                v.addElement(w.pwr[i] == 0 ? "Нет ЛЭП до Базы!" : w.halted[i] != 0 ? "Остановлена контроллером"
                    : "Топливо: " + (w.rc[i] / World.TPS) + " с");
                break;
            case World.B_SOLAR:
                v.addElement("Солнечная панель");
                v.addElement("+" + (World.SOLAR_KW * w.sunPct() / 100) + "кВт (" + (w.isNight() ? "ночь" : "день") + ")");
                v.addElement(w.pwr[i] == 0 ? "Нет ЛЭП до Базы!" : "Солнце: " + w.sunPct() + "%");
                break;
            case World.B_BATT:
                v.addElement("Аккумулятор");
                v.addElement("Заряд " + w.battPct + "% (" + (w.battCharge / 100) + "/" + (w.battCap / 100) + ")");
                v.addElement(w.pwr[i] == 0 ? "Нет ЛЭП до Базы!" : "Питает цех ночью и в бурю");
                break;
            case World.B_POLE:
                v.addElement("Опора ЛЭП");
                v.addElement(w.pwr[i] == 2 ? "В сети (радиус 5)" : "Не подключена к Базе");
                v.addElement("Связь с Базой/ЛЭП до 7 кл.");
                break;
            case World.B_CTRL:
                v.addElement("Контроллер -> " + dirName(w.dir[i]));
                v.addElement(w.ctrlRule(i));
                v.addElement("Сигнал: " + (w.mp[i] > 0 ? "ПУСК" : "СТОП"));
                v.addElement("5 - настроить правило");
                break;
            default:
                v.addElement("База - склад");
                v.addElement(w.trade.money + "м, репутация " + w.trade.rep);
                for (int k = 1; k < World.NI; k += 2) {
                    String l = World.ISHORT[k] + " " + s[k];
                    if (k + 1 < World.NI) {
                        l += "\t" + World.ISHORT[k + 1] + " " + s[k + 1];
                    }
                    v.addElement(l);
                }
                break;
        }
    }

    private String pct(int i) {
        return (w.mp[i] * 100 / w.cycle(i)) + "%";
    }

    // ================= рисование =================

    protected void paint(Graphics g) {
        synchronized (this) {
            paints++;
            if (sw != getWidth() || sh != getHeight()) {
                layout();
                follow(false);
                scrValid = false;
                ovlKind = -1;
            }
            g.setFont(f);
            switch (screen) {
                case S_TITLE:
                    paintTitle(g);
                    return;
                case S_HELP:
                case S_JOURNAL:
                case S_NEWMAP:
                case S_FLIGHT:
                    paintScreen(g);
                    return;
                default:
                    break;
            }
            if (w == null) {
                return;
            }
            refresh();
            long ts = System.currentTimeMillis();
            if (view == V_ISO) {
                paintIso(g);
            } else if (view == V_3D) {
                paint3D(g);
            } else {
                paintMap(g);
            }
            long t1 = System.currentTimeMillis();
            lastFrameMs = (int) (t1 - ts);
            if (fpsT == 0) {
                fpsT = t1;
                fpsN = 0;
            } else if (++fpsN >= 30 || t1 - fpsT >= 1000) {
                fps = (int) (fpsN * 1000 / Math.max(1, t1 - fpsT));
                fpsT = t1;
                fpsN = 0;
            }
            if (g.getClipY() < mapY || g.getClipY() + g.getClipHeight() > mapY + mapH) {
                paintBars(g);
            }
            if (info && screen == S_PLAY) {
                paintInfo(g);
            } else if (bannerEnd > 0 && System.currentTimeMillis() < bannerEnd) {
                paintBanner(g);
            }
            if (screen == S_PAUSE) {
                paintMenu(g);
            } else if (screen == S_RECIPE) {
                paintRecipes(g);
            } else if (screen == S_CTRL) {
                paintCtrl(g);
            } else if (screen == S_WIN) {
                paintWin(g);
            }
        }
    }

    // Полноэкранные экраны (помощь, журнал, выбор карты, перелёт) рисуются в картинку scr только после
    // клавиши или смены сообщения; в остальных кадрах - один drawImage, ни одного drawString.
    private Image scr;
    private Graphics scrG;
    /** Картинка scr соответствует экрану (сбрасывается клавишей и сменой сообщения). */
    boolean scrValid;
    private int scrFor = -1;
    private String scrToast;

    private void paintScreen(Graphics g) {
        if (scr == null || scr.getWidth() != sw || scr.getHeight() != sh) {
            scr = Image.createImage(sw, sh);
            scrG = scr.getGraphics();
            scrValid = false;
        }
        String tn = screen == S_HELP ? null : toastNow();
        if (!scrValid || scrFor != screen || tn != scrToast) {
            scrG.setClip(0, 0, sw, sh);
            scrG.setFont(f);
            if (screen == S_HELP) {
                paintLines(scrG, "Помощь", help);
            } else {
                journal.paint(scrG);
            }
            if (tn != null) {
                // сообщение - в нижней строке поверх подсказки
                scrG.setColor(0x2A3440);
                scrG.fillRect(0, sh - fh - 2, sw, fh + 2);
                scrG.setColor(C_ACC);
                scrG.drawString(tn, 3, sh - fh - 1, TL);
            }
            scrValid = true;
            scrFor = screen;
            scrToast = tn;
        }
        g.drawImage(scr, 0, 0, TL);
    }

    // Панели поверх карты (меню, рецепты, сведения, плашка, победа) - тоже в картинку ovl: карта под
    // ними меняется каждый тик, а текст панели - только когда меняется её содержимое.
    private Image ovl;
    private Graphics ovlG;
    private int ovlKind = -1, ovlA, ovlB;

    /** Графика для перерисовки панели (kind, a, b) или null - в картинке уже она. */
    private Graphics overlay(int kind, int a, int b) {
        if (ovl == null || ovl.getWidth() != sw || ovl.getHeight() != sh) {
            ovl = Image.createImage(sw, sh);
            ovlG = ovl.getGraphics();
            ovlKind = -1;
        }
        if (kind == ovlKind && a == ovlA && b == ovlB) {
            return null;
        }
        ovlKind = kind;
        ovlA = a;
        ovlB = b;
        ovlG.setClip(0, 0, sw, sh);
        ovlG.setFont(f);
        return ovlG;
    }

    /** Вывести панель из картинки ovl: прямоугольник рамки на тех же координатах. */
    private void blit(Graphics g, int x, int y, int pw, int ph) {
        g.setClip(x - 1, y - 1, pw + 2, ph + 2);
        g.drawImage(ovl, 0, 0, TL);
        g.setClip(0, 0, sw, sh);
    }

    private void paintMap(Graphics g) {
        g.setClip(0, mapY, sw, mapH);
        int tx0 = camX / TS, ty0 = camY / TS;
        int ox = -(camX % TS), oy = mapY - camY % TS;
        int cols = (sw - ox + TS - 1) / TS, rows = (mapY + mapH - oy + TS - 1) / TS;
        int anim = w.tick & 1, slow = (w.tick >> 1) & 1;
        byte[] bt = w.bt, ter = w.ter, dir = w.dir;
        // 1) местность и здания
        for (int r = 0; r < rows; r++) {
            int y = ty0 + r;
            if (y >= World.H) {
                break;
            }
            for (int c = 0; c < cols; c++) {
                int x = tx0 + c;
                if (x >= World.W) {
                    break;
                }
                int i = y * World.W + x;
                int px = ox + c * TS, py = oy + r * TS;
                int t = ter[i];
                g.drawImage(Art.ter[t == 0 && ((x * 7 + y * 13) & 3) == 0 ? 7 : t], px, py, TL);
                int b = bt[i];
                if (b == 0 || b == World.B_HUB) {
                    continue;
                }
                int fr;
                if (b == World.B_BELT) {
                    fr = anim;
                } else if (b == World.B_FURNACE) {
                    fr = w.rc[i] > 0 && w.a[i] > 0 && !w.outFull(i) ? 1 : 0;
                } else if (b == World.B_GEN || b == World.B_SOLAR || b == World.B_CTRL) {
                    fr = w.mp[i] > 0 ? 1 : 0;
                } else {
                    fr = w.mp[i] > 0 ? slow : 0;
                }
                g.drawImage(Art.building(b, dir[i], fr), px, py, TL);
            }
        }
        g.drawImage(Art.hub, w.hubX * TS - camX, mapY + w.hubY * TS - camY, TL);
        // провода энергосети поверх зданий
        if (w.hasPower() && w.nWires > 0) {
            g.setColor(0xE8C840);
            for (int k = 0; k < w.nWires; k++) {
                int a2 = w.wireA[k], b2 = w.wireB[k];
                int ax = (a2 % World.W) * TS + (w.bt[a2] == World.B_HUB ? TS : 6) - camX;
                int ay = mapY + (a2 / World.W) * TS + (w.bt[a2] == World.B_HUB ? TS : 6) - camY;
                int bx = (b2 % World.W) * TS + 6 - camX;
                int by = mapY + (b2 / World.W) * TS + 6 - camY;
                g.drawLine(ax, ay, bx, by);
            }
        }
        // 2) предметы и индикаторы - поверх, чтобы предмет на стыке клеток не перекрывался соседом
        for (int r = 0; r < rows; r++) {
            int y = ty0 + r;
            if (y >= World.H) {
                break;
            }
            for (int c = 0; c < cols; c++) {
                int x = tx0 + c;
                if (x >= World.W) {
                    break;
                }
                int i = y * World.W + x;
                int b = bt[i];
                if (b == 0 || b == World.B_HUB) {
                    continue;
                }
                int px = ox + c * TS, py = oy + r * TS;
                paintContents(g, i, b, px, py);
            }
        }
        // 3) курсор
        int px = cx * TS - camX, py = mapY + cy * TS - camY;
        boolean blink = meta.eco || (frame >> 2) % 3 != 2;
        int b = w.building(cx, cy);
        int col;
        if (tool == TOOL_BP) {
            col = C_ACC;
            paintBlueprint(g, px, py, blink);
        } else if (b == 0) {
            int e = w.check(cx, cy, TOOLS[tool]);
            col = e == World.OK ? C_GOOD : C_BAD;
            if (blink && e != World.E_TERRAIN) {
                g.drawImage(Art.building(TOOLS[tool], bdir, 0), px, py, TL);
                if (TOOLS[tool] != World.B_SPLIT && TOOLS[tool] != World.B_CROSS
                        && (TOOLS[tool] < World.B_GEN || TOOLS[tool] > World.B_POLE)) {
                    arrow(g, px + 6 + World.DX[bdir] * 3, py + 6 + World.DY[bdir] * 3, bdir, C_ACC);
                }
            }
        } else {
            col = blink ? 0xFFFFFF : C_ACC;
        }
        g.setColor(0x000000);
        g.drawRect(px - 2, py - 2, TS + 3, TS + 3);
        g.setColor(col);
        g.drawRect(px - 1, py - 1, TS + 1, TS + 1);
        g.setClip(0, 0, sw, sh);
    }

    /** Вид сверху: рамка выделения или призрак чертежа у курсора. */
    private void paintBlueprint(Graphics g, int px, int py, boolean blink) {
        if (clip != null) {
            if (blink) {
                for (int y = 0; y < clip.h; y++) {
                    for (int x = 0; x < clip.w; x++) {
                        int t = clip.t[y * clip.w + x];
                        if (t != 0) {
                            g.drawImage(Art.building(t, clip.d[y * clip.w + x], 0), px + x * TS, py + y * TS, TL);
                        }
                    }
                }
            }
            g.setColor(C_ACC);
            g.drawRect(px, py, clip.w * TS - 1, clip.h * TS - 1);
        } else if (mark >= 0) {
            int mx = mark % World.W, my = mark / World.W;
            int x0 = Math.min(mx, cx), y0 = Math.min(my, cy);
            int x1 = Math.min(Math.max(mx, cx), x0 + Blueprint.MAX - 1);
            int y1 = Math.min(Math.max(my, cy), y0 + Blueprint.MAX - 1);
            g.setColor(C_ACC);
            g.drawRect(x0 * TS - camX, mapY + y0 * TS - camY, (x1 - x0 + 1) * TS - 1, (y1 - y0 + 1) * TS - 1);
        }
    }

    /** Изометрия: курсор, призрак здания и рамка - как в виде сверху, рисует IsoView. */
    private void paintIso(Graphics g) {
        IsoArt.init();  // картинки изометрии - только когда она понадобилась (~60 КБ)
        iso.w = w;
        g.setClip(0, mapY, sw, mapH);
        boolean blink = meta.eco || (frame >> 2) % 3 != 2;
        int b = w.building(cx, cy);
        int col, ghost = 0;
        boolean ok = false;
        if (tool == TOOL_BP) {
            col = C_ACC;
        } else if (b == 0) {
            int e = w.check(cx, cy, TOOLS[tool]);
            ok = e == World.OK;
            col = ok ? C_GOOD : C_BAD;
            if (e != World.E_TERRAIN) {
                ghost = TOOLS[tool];
            }
        } else {
            col = blink ? 0xFFFFFF : C_ACC;
        }
        iso.paint(g, cx, cy, ghost, bdir, ok, blink, col);
        // стрелка севера: куда в этом повороте смотрит верх карты
        IsoView.compass(g, sw - 21, mapY + 2, iso.rot, C_ACC);
        g.setClip(0, 0, sw, sh);
    }

    private void ensure3D() {
        if (v3 == null || v3.w != sw || v3.h != mapH) {
            View3D o = v3;
            v3 = new View3D(sw, mapH);
            if (o != null) {
                v3.yaw = o.yaw;
                v3.pitch = o.pitch;
                v3.zoom = o.zoom;
            }
        }
    }

    /** 3D: макет вокруг курсора - своим растеризатором или через M3G, с призраком строящегося здания. */
    private void paint3D(Graphics g) {
        ensure3D();
        boolean blink = meta.eco || (frame >> 2) % 3 != 2;
        int b = w.building(cx, cy);
        int col, ghost = 0;
        boolean ok = false;
        v3.bpW = 0;
        v3.bpH = 0;
        if (tool == TOOL_BP) {
            col = C_ACC;
            if (clip != null) {
                v3.bpX = 0;
                v3.bpY = 0;
                v3.bpW = clip.w;
                v3.bpH = clip.h;
            } else if (mark >= 0) {
                int mx = mark % World.W, my = mark / World.W;
                int x0 = Math.min(mx, cx), y0 = Math.min(my, cy);
                int x1 = Math.min(Math.max(mx, cx), x0 + Blueprint.MAX - 1);
                int y1 = Math.min(Math.max(my, cy), y0 + Blueprint.MAX - 1);
                v3.bpX = x0 - cx;
                v3.bpY = y0 - cy;
                v3.bpW = x1 - x0 + 1;
                v3.bpH = y1 - y0 + 1;
            }
        } else if (b == 0) {
            int e = w.check(cx, cy, TOOLS[tool]);
            ok = e == World.OK;
            col = ok ? C_GOOD : C_BAD;
            if (blink && e != World.E_TERRAIN) {
                ghost = TOOLS[tool];
            }
        } else {
            col = blink ? 0xFFFFFF : C_ACC;
        }
        v3.ghostType = ghost;
        v3.ghostDir = bdir;
        v3.ghostOk = ok;
        g.setClip(0, mapY, sw, mapH);
        Scene3D s = useM3g && m3g != null ? m3g : (Scene3D) v3;
        v3.anim = animMs;
        try {
            s.draw(g, v3, w, cx, cy, 0, mapY, col);
        } catch (Throwable e) {
            if (s == v3) {
                throw new RuntimeException(e.toString());
            }
            // M3G подвёл - дальше свой рисовальщик
            useM3g = false;
            m3g = null;
            say("M3G: " + e);
            g.setClip(0, mapY, sw, mapH);
            v3.draw(g, v3, w, cx, cy, 0, mapY, col);
        }
        g.setClip(0, 0, sw, sh);
    }

    private void arrow(Graphics g, int x, int y, int d, int col) {
        g.setColor(col);
        switch (d) {
            case 0:
                g.fillTriangle(x, y - 3, x - 3, y, x + 3, y);
                break;
            case 1:
                g.fillTriangle(x + 3, y, x, y - 3, x, y + 3);
                break;
            case 2:
                g.fillTriangle(x, y + 3, x - 3, y, x + 3, y);
                break;
            default:
                g.fillTriangle(x - 3, y, x, y - 3, x, y + 3);
                break;
        }
    }

    private void paintContents(Graphics g, int i, int b, int px, int py) {
        switch (b) {
            case World.B_BELT: {
                int k = w.it[i];
                if (k == 0) {
                    return;
                }
                int p = w.pr[i], dx, dy;
                if (p < 2) {
                    int e = w.rc[i];
                    dx = -World.DX[e] * (6 - p * 3);
                    dy = -World.DY[e] * (6 - p * 3);
                } else {
                    int d = w.dir[i];
                    dx = World.DX[d] * (p - 2) * 3;
                    dy = World.DY[d] * (p - 2) * 3;
                }
                g.drawImage(Art.item[k], px + 3 + dx, py + 3 + dy, TL);
                return;
            }
            case World.B_SPLIT:
            case World.B_CROSS:
                if (w.it[i] != 0) {
                    g.drawImage(Art.item[w.it[i]], px + 3, py + 3, TL);
                }
                return;
            case World.B_CHEST:
                if (w.o[i] > 0) {
                    g.drawImage(Art.item[w.ok[i]], px + 3, py + 4, TL);
                }
                break;
            case World.B_ASM:
                g.drawImage(Art.item[World.REC[w.rc[i]][4]], px + 3, py + 3, TL);
                break;
            case World.B_BATT: {
                int len = w.battPct * 8 / 100;
                g.setColor(0x101010);
                g.fillRect(px + 2, py + TS - 3, 8, 2);
                g.setColor(w.battPct < 25 ? C_BAD : w.battPct < 60 ? C_ACC : C_GOOD);
                g.fillRect(px + 2, py + TS - 3, len, 2);
                return;
            }
            case World.B_GEN:
            case World.B_SOLAR:
            case World.B_POLE:
            case World.B_CTRL:
                return;
            default:
                break;
        }
        int mp = w.mp[i];
        if (mp > 0) {
            int len = Math.min(8, mp * 8 / w.cycle(i));
            g.setColor(0x101010);
            g.fillRect(px + 2, py + TS - 2, 8, 2);
            g.setColor(C_GOOD);
            g.fillRect(px + 2, py + TS - 2, len, 2);
        }
        if (w.outFull(i) || w.exhausted(i) || (w.hasPower() && World.needsPower(b) && w.pwr[i] == 0) || w.halted[i] != 0) {
            g.setColor(0x000000);
            g.fillRect(px + 8, py + 1, 4, 4);
            int dotCol = w.exhausted(i) ? 0x808890 : (w.hasPower() && w.pwr[i] == 0) ? C_ACC
                : w.halted[i] != 0 ? 0x40C8FF : C_BAD;
            g.setColor(dotCol);
            g.fillRect(px + 9, py + 2, 2, 2);
        }
    }

    // Полосы сверху и снизу рисуются в картинки и перерисовываются, только когда меняется то, что
    // на них написано: drawString на телефоне ~1,6 мс за строку, а в полосах их 4-6 на кадр.
    private Image barTop, barBot;
    private Graphics barTopG, barBotG;
    // что сейчас нарисовано в картинках
    private String kGoal, kLine;
    private int kTop = -1, kBot = -1, kBotH;

    /** Проверка, совпадают ли текущие строки верхней и нижней полос с уже нарисованными картинками. */
    private boolean barsClean(long now) {
        int fs = speed > 1 ? -1 - speed : (view == V_ISO || view == V_3D) && fps > 0 ? Math.min(fps, FPS.length - 1) : -1;
        int keyTop = ((fs + 6) * 4 + view) * 2 + (topBad ? 1 : 0);
        if (keyTop != kTop || !goalLine.equals(kGoal)) {
            return false;
        }
        boolean toastOn = toast != null && now < toastEnd;
        String line;
        int keyBot;
        if (tool == TOOL_BP) {
            line = toastOn ? toast : bpHint();
            keyBot = 500 + (clip != null ? clip.need(w, World.I_IRON) * 2 + (clip.need(w, World.I_IRON)
                <= w.stock[World.I_IRON] ? 1 : 0) : 0) * 4 + view;
        } else {
            line = toastOn ? toast : tileLine;
            int type = TOOLS[tool];
            int[] c = w.cost[type];
            int okc = (w.stock[c[0]] >= c[1] ? 1 : 0) | (w.stock[c[2]] >= c[3] ? 2 : 0);
            keyBot = 1000 + (((type * 4 + ((bdir + vr()) & 3)) * 4 + okc) * 4 + view) * 2 + (w.cost == World.COST2
                ? 1 : 0);
        }
        keyBot = keyBot * 2 + (toastOn ? 1 : 0);
        return keyBot == kBot && line.equals(kLine);
    }

    private void paintBars(Graphics g) {
        int y0 = mapY + mapH;
        int bh = sh - y0;
        if (barTop == null || barTop.getWidth() != sw || barTop.getHeight() != mapY || kBotH != bh) {
            barTop = Image.createImage(sw, Math.max(1, mapY));
            barTopG = barTop.getGraphics();
            barBot = Image.createImage(sw, Math.max(1, bh));
            barBotG = barBot.getGraphics();
            kBotH = bh;
            kTop = -1;
            kBot = -1;
        }
        // верх: цель (заказ, буря), скорость или кадры в секунду
        int fs = speed > 1 ? -1 - speed : (view == V_ISO || view == V_3D) && fps > 0 ? Math.min(fps, FPS.length - 1) : -1;
        int keyTop = ((fs + 6) * 4 + view) * 2 + (topBad ? 1 : 0);
        if (keyTop != kTop || !goalLine.equals(kGoal)) {
            barTopG.setClip(0, 0, sw, mapY);
            paintTop(barTopG);
            kTop = keyTop;
            kGoal = goalLine;
        }
        g.drawImage(barTop, 0, 0, TL);
        // низ: выбранное здание и цена (во всех видах, включая 3D); строка о клетке или сообщение
        String line;
        boolean toastOn = toast != null && System.currentTimeMillis() < toastEnd;
        int keyBot;
        if (tool == TOOL_BP) {
            line = toastOn ? toast : bpHint();
            keyBot = 500 + (clip != null ? clip.need(w, World.I_IRON) * 2 + (clip.need(w, World.I_IRON)
                <= w.stock[World.I_IRON] ? 1 : 0) : 0) * 4 + view;
        } else {
            line = toastOn ? toast : tileLine;
            int type = TOOLS[tool];
            int[] c = w.cost[type];
            int okc = (w.stock[c[0]] >= c[1] ? 1 : 0) | (w.stock[c[2]] >= c[3] ? 2 : 0);
            keyBot = 1000 + (((type * 4 + ((bdir + vr()) & 3)) * 4 + okc) * 4 + view) * 2 + (w.cost == World.COST2
                ? 1 : 0);
        }
        keyBot = keyBot * 2 + (toastOn ? 1 : 0);
        if (keyBot != kBot || !line.equals(kLine)) {
            barBotG.setClip(0, 0, sw, bh);
            barBotG.translate(0, -y0);
            paintBottom(barBotG, y0, line, toastOn);
            barBotG.translate(0, y0);
            kBot = keyBot;
            kLine = line;
        }
        g.drawImage(barBot, 0, y0, TL);
    }

    private String bpHint() {
        if (clip != null) {
            return "5 ставить, 7 поворот, 9 убрать";
        }
        return mark >= 0 ? "5 - второй угол (до 10x10)" : "5 - первый угол чертежа";
    }

    /** Верхняя полоса (рисуется в картинку barTop). */
    private void paintTop(Graphics g) {
        g.setFont(f);
        g.setColor(C_BAR);
        g.fillRect(0, 0, sw, mapY);
        g.setColor(topBad ? C_BAD : C_ACC);
        g.drawString(goalLine, 2, 0, TL);
        if (speed > 1) {
            g.setColor(C_BAD);
            g.drawString(SPEED[speed], sw - 2, 0, Graphics.TOP | Graphics.RIGHT);
        } else if ((view == V_ISO || view == V_3D) && fps > 0) {
            // кадров в секунду - чтобы на телефоне было видно, как тянет изометрия и 3D
            String fs = FPS[Math.min(fps, FPS.length - 1)];
            if (f.stringWidth(goalLine) + f.stringWidth(fs) + 8 < sw) {
                g.setColor(C_DIM);
                g.drawString(fs, sw - 2, 0, Graphics.TOP | Graphics.RIGHT);
            }
        }
    }

    /** Нижняя полоса от строки y0 (рисуется в картинку barBot со сдвигом). */
    private void paintBottom(Graphics g, int y0, String line, boolean toastOn) {
        g.setFont(f);
        // низ: выбранное здание с ценой и строка о клетке под курсором
        g.setColor(C_BAR);
        g.fillRect(0, y0, sw, sh - y0);
        g.setColor(C_EDGE);
        g.drawLine(0, y0, sw, y0);
        if (tool == TOOL_BP) {
            g.setColor(C_ACC);
            g.drawRect(3, y0 + 3, 9, 9);
            g.drawLine(3, y0 + 7, 12, y0 + 7);
            g.drawLine(7, y0 + 3, 7, y0 + 12);
            g.setFont(fb);
            g.setColor(C_TEXT);
            g.drawString("Чертёж", 17, y0 + 1, TL);
            g.setFont(f);
            if (clip != null) {
                int need = clip.need(w, World.I_IRON);
                g.setColor(need <= w.stock[World.I_IRON] ? C_GOOD : C_BAD);
                g.drawString(clip.w + "x" + clip.h + " " + need + "ЖП", sw - 2, y0 + 1,
                    Graphics.TOP | Graphics.RIGHT);
            }
        } else {
            int type = TOOLS[tool];
            g.drawImage(Art.ter[0], 2, y0 + 2, TL);
            g.drawImage(Art.building(type, (bdir + vr()) & 3, 0), 2, y0 + 2, TL);
            g.setFont(fb);
            g.setColor(C_TEXT);
            g.drawString(World.BNAME[type], 17, y0 + 1, TL);
            g.setFont(f);
            int[] c = w.cost[type];
            String[][] costs = COSTS[w.cost == World.COST2 ? 1 : 0];
            int x = sw - 2;
            for (int j = 1; j >= 0; j--) {
                if (c[j * 2] == 0) {
                    continue;
                }
                String s = costs[type][j];
                g.setColor(w.stock[c[j * 2]] >= c[j * 2 + 1] ? C_GOOD : C_BAD);
                g.drawString(s, x, y0 + 1, Graphics.TOP | Graphics.RIGHT);
                x -= f.stringWidth(s) + 3;
            }
        }
        g.setColor(toastOn ? C_ACC : C_DIM);
        g.drawString(line, 2, y0 + fh + 2, TL);
    }

    /** Подписи частоты кадров, заготовленные заранее (без строк в каждом кадре). */
    static final String[] FPS = new String[31];
    static final String[] HINT3D = {"Джойстик - камера", "2 4 6 8 - точка обзора", "1 3 - дальше, ближе",
        "5 - автовращение", "0 - M3G или свой", "Левая - другой вид"};

    static {
        for (int k = 0; k < FPS.length; k++) {
            FPS[k] = k + " к/с";
        }
    }

    /** Низ экрана в 3D: чем рисуем, кадры в секунду, подсказка или сообщение. */
    private void paintBars3D(Graphics g, int y0, String line, boolean toastOn) {
        g.setFont(fb);
        g.setColor(C_TEXT);
        g.drawString(useM3g ? "3D: M3G" : "3D: свой", 2, y0 + 1, TL);
        g.setFont(f);
        g.setColor(C_GOOD);
        if (fps > 0) {
            // первую секунду после входа в 3D кадры ещё не сосчитаны
            g.drawString(FPS[Math.min(fps, FPS.length - 1)], sw - 2, y0 + 1, Graphics.TOP | Graphics.RIGHT);
        }
        g.setColor(toastOn ? C_ACC : C_DIM);
        g.drawString(line, 2, y0 + fh + 2, TL);
    }

    private void panel(Graphics g, int x, int y, int pw, int ph) {
        g.setColor(0x000000);
        g.fillRect(x - 1, y - 1, pw + 2, ph + 2);
        g.setColor(C_PANEL);
        g.fillRect(x, y, pw, ph);
        g.setColor(C_EDGE);
        g.drawRect(x, y, pw - 1, ph - 1);
    }

    private void paintInfo(Graphics g) {
        int n = infoLines.size();
        int ph = n * fh + 6;
        int py = overlayY(ph);
        Graphics o = overlay(1, infoVer, py);
        if (o != null) {
            panel(o, 3, py, sw - 6, ph);
            for (int k = 0; k < n; k++) {
                String s = (String) infoLines.elementAt(k);
                o.setFont(k == 0 ? fb : f);
                o.setColor(k == 0 ? C_ACC : C_TEXT);
                int tab = s.indexOf('\t');
                if (tab >= 0) {
                    o.drawSubstring(s, 0, tab, 8, py + 3 + k * fh, TL);
                    o.drawSubstring(s, tab + 1, s.length() - tab - 1, sw / 2 + 4, py + 3 + k * fh, TL);
                } else {
                    o.drawString(s, 8, py + 3 + k * fh, TL);
                }
            }
            o.setFont(f);
        }
        blit(g, 3, py, sw - 6, ph);
    }

    /** Где поставить плашку высотой ph: верх карты, низ карты, под курсором, над ним - лишь бы не на курсоре. */
    private int overlayY(int ph) {
        int top = mapY + cy * TS - camY, ch = TS;
        if (view == V_ISO) {
            int hh = iso.heightAt(cy * World.W + cx);
            top = iso.sy(cx, cy) - hh;
            ch = 12 + hh;
        } else if (view == V_3D) {
            top = mapY + mapH / 2 - 14;
            ch = 28;
        }
        int py = mapY + 2;
        if (py + ph + 2 > top) {
            py = mapY + mapH - ph - 2;
            if (py < top + ch + 2) {
                py = top + ch + 3;
                if (py + ph > sh) {
                    py = top - ph - 3;
                    if (py < 0) {
                        py = mapY + 2;
                    }
                }
            }
        }
        return py;
    }

    private void paintBanner(Graphics g) {
        int n = banner.size(), ph = n * fh + 6;
        int py = overlayY(ph);
        Graphics o = overlay(2, bannerVer, py);
        if (o != null) {
            panel(o, 6, py, sw - 12, ph);
            for (int k = 0; k < n; k++) {
                String s = (String) banner.elementAt(k);
                boolean head = s.startsWith("#");
                o.setFont(head ? fb : f);
                o.setColor(head ? C_GOOD : C_TEXT);
                int from = head ? 1 : 0;
                o.drawSubstring(s, from, s.length() - from, sw / 2, py + 3 + k * fh, Graphics.TOP | Graphics.HCENTER);
            }
            o.setFont(f);
        }
        blit(g, 6, py, sw - 12, ph);
    }

    private void paintMenu(Graphics g) {
        int mlen = view == V_3D ? MENU.length + 1 : MENU.length;
        int ph = (mlen + 1) * (fh + 2) + 8;
        int py = (sh - ph) / 2;
        Graphics o = overlay(3, ((menuSel * 2 + (confirmNew ? 1 : 0)) * 8 + view * 2 + (meta.eco ? 1 : 0)) * 2
            + (useM3g ? 1 : 0), py);
        if (o != null) {
            panel(o, 8, py, sw - 16, ph);
            o.setFont(fb);
            o.setColor(C_ACC);
            o.drawString("Пауза", sw / 2, py + 3, Graphics.TOP | Graphics.HCENTER);
            o.setFont(f);
            for (int k = 0; k < mlen; k++) {
                int y = py + 5 + (k + 1) * (fh + 2);
                String s = k == MENU.length ? (useM3g ? "3D: M3G" : "3D: свой")
                    : k == M_NEW && confirmNew ? "Бросить? 5 - да"
                    : k == 1 ? "Вид: " + VIEW_NAMES[view] : k == 4 ? (meta.eco ? "Экономия: вкл" : "Экономия: выкл")
                    : MENU[k];
                if (k == menuSel) {
                    o.setColor(0x3A4A60);
                    o.fillRect(11, y - 1, sw - 22, fh + 2);
                    arrow(o, 16, y + fh / 2, 1, C_ACC);
                    o.setColor(0xFFFFFF);
                } else {
                    o.setColor(C_TEXT);
                }
                o.drawString(s, 22, y, TL);
            }
        }
        blit(g, 8, py, sw - 16, ph);
    }

    private void paintRecipes(Graphics g) {
        int rh = fh * 2 + 2;
        int ph = World.NR * rh + fh + 8;
        int py = (sh - ph) / 2;
        Graphics o = overlay(4, recSel, (w.lvl * 4096 + w.tech) * 2 + w.perk[World.P_ASM]);
        if (o != null) {
            panel(o, 4, py, sw - 8, ph);
            o.setFont(fb);
            o.setColor(C_ACC);
            o.drawString("Рецепт сборщика", sw / 2, py + 3, Graphics.TOP | Graphics.HCENTER);
            o.setFont(f);
            for (int r = 0; r < World.NR; r++) {
                int y = py + fh + 5 + r * rh;
                boolean open = w.recipeOpen(r);
                if (r == recSel) {
                    o.setColor(0x3A4A60);
                    o.fillRect(6, y, sw - 12, rh - 1);
                }
                int[] rec = World.REC[r];
                o.drawImage(Art.item[rec[4]], 9, y + 3, TL);
                o.setColor(open ? (r == recSel ? 0xFFFFFF : C_TEXT) : C_DIM);
                o.drawString(World.RNAME[r], 19, y, TL);
                StringBuffer sb = new StringBuffer();
                if (open) {
                    int ds = w.rt[r] * 10 / World.TPS;
                    sb.append(ds / 10);
                    if (ds % 10 != 0) {
                        sb.append(',').append(ds % 10);
                    }
                    sb.append(" с");
                } else {
                    sb.append("закрыт");
                }
                o.setColor(open ? C_DIM : C_BAD);
                o.drawString(sb.toString(), sw - 8, y, Graphics.TOP | Graphics.RIGHT);
                sb.setLength(0);
                sb.append(w.ra[r]).append(World.ISHORT[rec[0]]);
                if (rec[2] != 0) {
                    sb.append(" + ").append(w.rb[r]).append(World.ISHORT[rec[2]]);
                }
                sb.append(" = ").append(w.ro[r]).append(World.ISHORT[rec[4]]);
                o.setColor(C_DIM);
                o.drawString(sb.toString(), 19, y + fh, TL);
            }
        }
        blit(g, 4, py, sw - 8, ph);
    }

    /** Редактор программы контроллера поверх карты. */
    private void paintCtrl(Graphics g) {
        int i = cy * World.W + cx;
        int cond = w.it[i], item = w.a[i], thr = w.b[i], outAct = w.rc[i];
        int rh = fh + 2;
        int ph = 6 * rh + 10;
        int py = (sh - ph) / 2;
        int key = (((cond * 16 + item) * 32 + thr) * 2 + outAct) * 4 + ctrlSel;
        Graphics o = overlay(6, key, py);
        if (o != null) {
            panel(o, 4, py, sw - 8, ph);
            o.setFont(fb);
            o.setColor(C_ACC);
            o.drawString("Контроллер", sw / 2, py + 3, Graphics.TOP | Graphics.HCENTER);
            o.setFont(f);
            boolean useItem = cond == World.C_GT || cond == World.C_LT;
            boolean useThr = cond <= World.C_BGT;
            String[] rows = {
                "Усл: " + World.CNAME[cond],
                "Вещь: " + (useItem ? World.ISHORT[item] : "-"),
                "Порог: " + (!useThr ? "-" : useItem ? String.valueOf(thr * 10) : (thr * 5) + "%"),
                "Сигн: " + (outAct == 0 ? "СТОП" : "ПУСК"),
            };
            for (int r = 0; r < 4; r++) {
                int y = py + rh + 4 + r * rh;
                if (r == ctrlSel) {
                    o.setColor(0x3A4A60);
                    o.fillRect(6, y - 1, sw - 12, rh);
                    o.setColor(0xFFFFFF);
                } else {
                    o.setColor(C_TEXT);
                }
                o.drawString(rows[r], 10, y, TL);
                if (r == ctrlSel) {
                    o.setColor(C_ACC);
                    o.drawString("<4/6>", sw - 8, y, Graphics.TOP | Graphics.RIGHT);
                }
            }
            o.setFont(fb);
            o.setColor(C_GOOD);
            o.drawString(w.ctrlRule(i), sw / 2, py + 5 * rh + 5, Graphics.TOP | Graphics.HCENTER);
        }
        blit(g, 4, py, sw - 8, ph);
    }

    private void paintWin(Graphics g) {
        int ph = fl.getHeight() + fh * 4 + 14;
        int py = mapY + 6;
        Graphics o = overlay(5, w.canFly() ? 1 : 0, py);
        if (o != null) {
            panel(o, 6, py, sw - 12, ph);
            o.setFont(fl);
            o.setColor(C_ACC);
            o.drawString("Цех запущен!", sw / 2, py + 4, Graphics.TOP | Graphics.HCENTER);
            o.setFont(f);
            o.setColor(C_TEXT);
            int y = py + 6 + fl.getHeight();
            o.drawString("Все цели выполнены.", sw / 2, y, Graphics.TOP | Graphics.HCENTER);
            if (w.canFly()) {
                o.drawString("Колония может лететь:", sw / 2, y + fh, Graphics.TOP | Graphics.HCENTER);
                o.drawString("* - журнал, Колония", sw / 2, y + fh * 2, Graphics.TOP | Graphics.HCENTER);
            } else {
                o.drawString("Для перелёта нужна", sw / 2, y + fh, Graphics.TOP | Graphics.HCENTER);
                o.drawString("репутация " + Trade.FLY_REP + " (заказы)", sw / 2, y + fh * 2,
                    Graphics.TOP | Graphics.HCENTER);
            }
            o.setColor(C_GOOD);
            o.drawString("5 - дальше", sw / 2, py + ph - fh - 2, Graphics.TOP | Graphics.HCENTER);
        }
        blit(g, 6, py, sw - 12, ph);
    }

    private void paintLines(Graphics g, String title, Vector lines) {
        g.setColor(C_BAR);
        g.fillRect(0, 0, sw, sh);
        g.setColor(0x2A3440);
        g.fillRect(0, 0, sw, fh + 3);
        g.setFont(fb);
        g.setColor(C_ACC);
        g.drawString(title, 4, 1, TL);
        g.setFont(f);
        int page = pageLines();
        int y = fh + 5;
        for (int k = scroll; k < lines.size() && k < scroll + page; k++) {
            String s = (String) lines.elementAt(k);
            int col = C_TEXT, from = 0;
            if (s.length() > 0) {
                char c0 = s.charAt(0);
                if (c0 == '#') {
                    g.setFont(fb);
                    g.setColor(C_ACC);
                    g.drawSubstring(s, 1, s.length() - 1, 4, y, TL);
                    g.setFont(f);
                    y += fh;
                    continue;
                }
                if (c0 < ' ') {
                    col = c0 == 1 ? 0xFFFFFF : c0 == 2 ? C_DIM : C_GOOD;
                    from = 1;
                }
            }
            g.setColor(col);
            g.drawSubstring(s, from, s.length() - from, 4, y, TL);
            y += fh;
        }
        // полоса прокрутки
        if (lines.size() > page) {
            int th = sh - fh - 6;
            int bh = Math.max(6, th * page / lines.size());
            int by = fh + 4 + (th - bh) * scroll / Math.max(1, lines.size() - page);
            g.setColor(0x2A3440);
            g.fillRect(sw - 3, fh + 4, 2, th);
            g.setColor(C_EDGE);
            g.fillRect(sw - 3, by, 2, bh);
        }
    }

    private void paintTitle(Graphics g) {
        g.setColor(0x10141A);
        g.fillRect(0, 0, sw, sh);
        // заводская улица: земля, конвейер с едущими предметами, бур, печь и база
        int gy = 64;
        for (int x = 0; x < sw; x += TS) {
            g.drawImage(Art.ter[(x / TS) % 3 == 0 ? 7 : 0], x, gy - TS, TL);
            g.drawImage(Art.ter[0], x, gy, TL);
            g.drawImage(Art.ter[7], x, gy + TS, TL);
        }
        g.drawImage(Art.ter[World.T_IRON], 0, gy, TL);
        g.drawImage(Art.drill[2 + ((frame >> 2) & 1)], 0, gy, TL);
        g.drawImage(Art.furnace[3], TS, gy, TL);
        for (int x = TS * 2; x < sw - TS * 2; x += TS) {
            g.drawImage(Art.belt[2 + ((frame >> 1) & 1)], x, gy, TL);
        }
        g.drawImage(Art.hub, sw - TS * 2, gy - TS / 2, TL);
        int span = sw - TS * 4;
        for (int k = 0; k < 4; k++) {
            int x = TS * 2 + ((frame * 3 / 2 + k * span / 4) % span);
            g.drawImage(Art.item[k % 2 == 0 ? World.I_IRON : World.I_GEAR], x, gy + 3, TL);
        }
        // надписи - один раз в картинку, в кадре только drawImage
        if (titleText == null || titleFor != titleKey()) {
            titleText = textImage();
            titleFor = titleKey();
        }
        g.drawImage(titleText, 0, 0, TL);
    }

    private Image titleText;
    private int titleFor = -1;

    private int titleKey() {
        return (meta.flights * 4 + (w == null || meta.choosing ? 2 : 0) + (hadSave ? 1 : 0)) * 2 + (meta.eco ? 1 : 0);
    }

    /** Надписи заставки на прозрачном фоне (пиксели с ключевым цветом становятся прозрачными). */
    private Image textImage() {
        Image im = Image.createImage(sw, sh);
        Graphics g = im.getGraphics();
        g.setColor(0xFF00FF);
        g.fillRect(0, 0, sw, sh);
        g.setFont(fl);
        g.setColor(0x000000);
        g.drawString("ЦЕХ", sw / 2 + 1, 13, Graphics.TOP | Graphics.HCENTER);
        g.setColor(C_ACC);
        g.drawString("ЦЕХ", sw / 2, 12, Graphics.TOP | Graphics.HCENTER);
        g.setFont(f);
        g.setColor(C_DIM);
        g.drawString("заводы и конвейеры", sw / 2, 14 + fl.getHeight(), Graphics.TOP | Graphics.HCENTER);
        int y = 64 + TS * 2 + 10;
        g.setColor(C_TEXT);
        boolean choose = w == null || meta.choosing;
        if (meta.flights > 0 || choose) {
            g.drawString(choose ? "Колония " + (meta.flights + 1) + " ждёт" : "Колония " + (w.colony + 1),
                sw / 2, y, Graphics.TOP | Graphics.HCENTER);
            g.drawString(choose ? "выбора карты" : "улетело: " + meta.flights, sw / 2, y + fh,
                Graphics.TOP | Graphics.HCENTER);
        } else {
            g.drawString("Руда - печь - сборщик -", sw / 2, y, Graphics.TOP | Graphics.HCENTER);
            g.drawString("конвейером на Базу", sw / 2, y + fh, Graphics.TOP | Graphics.HCENTER);
        }
        g.setColor(C_GOOD);
        g.setFont(fb);
        g.drawString(choose ? "5 - выбрать карту" : hadSave ? "5 - продолжить" : "5 - начать", sw / 2,
            sh - fh * 2 - 4, Graphics.TOP | Graphics.HCENTER);
        g.setFont(f);
        g.setColor(C_DIM);
        g.drawString("меню - правая клавиша", sw / 2, sh - fh - 2, Graphics.TOP | Graphics.HCENTER);
        int[] px = new int[sw * sh];
        im.getRGB(px, 0, sw, 0, 0, sw, sh);
        for (int k = 0; k < px.length; k++) {
            int c = px[k];
            // пурпур в 5-6-5: красный и синий в максимуме, зелёный почти ноль
            if ((c & 0xF80000) == 0xF80000 && (c & 0xF8) == 0xF8 && (c & 0xFC00) == 0) {
                px[k] = 0;
            } else {
                px[k] = c | 0xFF000000;
            }
        }
        return Image.createRGBImage(px, sw, sh, true);
    }
}
