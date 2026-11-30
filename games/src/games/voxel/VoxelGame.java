package games.voxel;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.game.Sprite;

import games.GameHost;

/**
 * «Твердь»: остров из кубов, вид из глаз. Ходить, добывать, мастерить, строить, зажечь маяк.
 * Этот класс - экран, клавиши и меню. Логика - Play, мир - World/Gen, рисование - Render
 * (лучи по столбцам в int[], один drawRGB на кадр), панель и надписи - Hud, сохранение - Codec.
 *
 * Поток игры: шаг логики раз в 50 мс; кадр - только если что-то поменялось в виде (камера,
 * мир, сумка, надписи, жители и частицы рядом) или раз в секунду (свет дня, облака). На паузе,
 * в меню и когда телефон увёл игру в фон, поток спит в wait() и просыпается только от клавиши.
 * «Экономия» - не больше 15 кадров в секунду. Если кадр рисуется дольше 50 мс, за кадр делается
 * до 3 шагов (мир идёт с той же скоростью, кадров меньше). Клавиши и шаг синхронизированы по lock.
 */
public final class VoxelGame extends Canvas implements games.Game, games.Main.Init, Runnable {
    static final int S_LOAD = 0, S_GAME = 1, S_PAUSE = 2, S_HELP = 3, S_NEW = 4, S_INV = 5, S_QUEST = 6, S_STORY = 7;
    static final int TL = Graphics.TOP | Graphics.LEFT;
    static final int M_CONT = 0, M_QUEST = 1, M_SAVE = 2, M_HELP = 3, M_SET = 4, M_ECO = 5, M_FPS = 6, M_NEW = 7, M_EXIT = 8;
    static final int MENU_N = 9;
    /** Блоки для панели песочницы (всё, что можно поставить, кроме огня маяка). */
    static final int[] PAL;

    static {
        int n = 0;
        int[] t = new int[Blk.N];
        for (int b = 1; b < Blk.N; b++) {
            if (Blk.placeable(b) && b != Blk.FIRE) {
                t[n++] = b;
            }
        }
        PAL = new int[n];
        System.arraycopy(t, 0, PAL, 0, n);
    }

    /** Текст помощи: '|' - новый абзац, '@' в начале - заголовок. */
    static final String HELP =
        "ТВЕРДЬ - остров из кубов. Добывай, мастери, строй и зажги старый маяк.||"
        + "@КЛАВИШИ|"
        + "2 / 8 - вперёд / назад|"
        + "4 / 6 - шаг влево / вправо|"
        + "джойстик влево-вправо или 7 / 9 - поворот|"
        + "джойстик вверх-вниз - взгляд вверх / вниз|"
        + "* - смотреть прямо|"
        + "# - прыжок; в воде - всплыть|"
        + "5 или центр - ломать (держать)|"
        + "0 - поставить блок из слота|"
        + "1 / 3 - слот панели: назад / вперёд|"
        + "левая софт - Вещи и мастерская|"
        + "правая софт - меню||"
        + "@ПОХОД|"
        + "Держи 5 на блоке - по нему пойдут трещины, потом он упадёт в сумку. "
        + "Руками долго, рубило, кайло и бур - быстрее; медь берёт только рубило, самоцвет - кайло. "
        + "Лучший инструмент из сумки берётся сам.|"
        + "Сумка - 16 ячеек по 32 штуки, первые 8 - панель внизу. 0 ставит блок из выбранного слота.|"
        + "Доски и верстак делаются где угодно, остальное - стоя у верстака.|"
        + "Задания - в меню. Последнее: огонь в чашу маяка на самой высокой горе.||"
        + "@ВЕЩИ (левая софт)|"
        + "Сверху сумка, снизу рецепты. Джойстик - выбор, 5 на ячейке - взять, 5 на другой - поменять "
        + "местами; 0 дважды - выбросить. 5 на рецепте - сделать.||"
        + "@МИР|"
        + "Остров 48x48, высота 24, вокруг море. Сутки - 8 минут. Ночью бродят сумраки: они не "
        + "заходят в свет ламп, а коснувшись - морозят (ходишь и ломаешь медленнее).|"
        + "Песок и галька падают. Вода затекает в ямы рядом. Росток из листвы через пару минут "
        + "станет деревом. Дёрн зарастает землю. На рассвете бывает туман.|"
        + "Мшарики - мирные зверьки, убегают.||"
        + "@ПЕСОЧНИЦА|"
        + "Блоков сколько угодно, ломаются сразу. В «Вещах» - любой блок в слот панели.||"
        + "@МЕНЮ|"
        + "Экономия - не больше 15 кадров в секунду. Кадры/с - счётчик вверху.|"
        + "Мир сохраняется при выходе и пунктом «Сохранить».";

    static final String INTRO =
        "На самой высокой горе острова стоит старый маяк. Огонь в нём погас, и корабли проходят мимо.||"
        + "Добудь дерево и камень, сделай инструменты, спустись к глубокой руде, найди самоцвет "
        + "и зажги маяк.||"
        + "До ночи сделай лампу: в темноте бродят сумраки.||"
        + "Левая софт - вещи, правая - меню и задания.||"
        + "5 - начать";

    /** Замок клавиш, шага и рисования (тесты берут его, чтобы трогать мир из своего потока). */
    final Object lock = new Object();
    private GameHost host;
    private volatile boolean running;
    Thread thread;

    Play play;
    Render render;
    Hud hud;
    int screen = S_LOAD;
    int held, tapped;
    int menuSel, helpTop;
    boolean showFps;
    private String[] helpLines, storyLines, questHint;
    private int helpLinesW;
    private int questHintFor = -1;
    private String storyTitle;
    private boolean saved, dirty, hidden;
    private int frames, fps;
    private long fpsT;
    private String fpsText = "";
    /** Время последнего кадра 3D, мс (для счётчика). */
    int frameMs;
    /** Нарисовано кадров и пройдено шагов (для замера экономии). */
    int drawn, stepped;
    private int lastKey, ecoAcc, lastPanelKey = -1;
    private boolean fullRepaint = true;
    private Image rotBuf;
    private long lastFrame;
    // экран «Вещи»
    int invCur, invMark = -1, invTop, dropArm = -1;
    private final int[] cell = new int[16 * 16];
    private final int[] row = new int[124 * 16];
    private final Font font = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    private final Font bold = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
    private final int fh = font.getHeight();

    public VoxelGame() {
        setFullScreenMode(true);
    }

    public void init(GameHost host) {
        this.host = host;
    }

    public void start() {
        running = true;
        thread = new Thread(this);
        thread.start();
    }

    public void stop() {
        running = false;
        synchronized (lock) {
            lock.notifyAll();
            if (play != null && !saved) {
                Codec.save(play);
                saved = true;
            }
        }
    }

    /** Подготовить игру (мир уже есть) - для тестов и для run(). */
    void setup(Play p) {
        if (render == null) {
            render = new Render();
            hud = new Hud();
        }
        play = p;
        screen = S_GAME;
        saved = false;
        held = 0;
        tapped = 0;
        questHintFor = -1;
        frame();
        lastFrame = 0;
        lastPanelKey = -1;
        fullRepaint = true;
        dirty = true;
    }

    /** Новая игра: «Поход» с рассказом или песочница. */
    void newGame(boolean quest) {
        setup(new Play(Gen.make((int) System.currentTimeMillis()), quest));
        if (quest) {
            story("Старый маяк", INTRO);
        } else {
            play.say("Песочница: строй что хочешь");
        }
    }

    public void run() {
        if (play == null) {
            repaint();
            serviceRepaints();
            Play p = Codec.load();
            synchronized (lock) {
                if (p == null) {
                    newGame(true);
                } else {
                    setup(p);
                    p.say("Меню: правая софт");
                }
            }
        }
        long next = System.currentTimeMillis();
        fpsT = next;
        while (running) {
            boolean draw = false;
            long wait = 0;
            synchronized (lock) {
                // пауза, меню, фон: спать до клавиши (ни шагов, ни кадров)
                while (running && !dirty && (hidden || screen != S_GAME)) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                    next = System.currentTimeMillis();
                }
                if (!running) {
                    break;
                }
                long now = System.currentTimeMillis();
                if (screen == S_GAME && !hidden) {
                    int n = 0;
                    while (now >= next && n < 3) {
                        step();
                        next += Play.TICK_MS;
                        n++;
                    }
                    if (now - next > 250) {
                        next = now;
                    }
                    if (play.justWon) {
                        play.justWon = false;
                        win();
                        draw = true;
                    } else if (n > 0 && needFrame(now)) {
                        frame();
                        draw = true;
                    }
                    wait = next - now;
                } else {
                    draw = dirty;
                }
                dirty = false;
            }
            if (draw) {
                boolean part = false;
                synchronized (lock) {
                    if (screen == S_GAME && play != null && !fullRepaint && games.Prefs.orient == 0) {
                        int pk = play.sel + (play.quest ? play.inv.version * 8 + 4 : play.hotVer * 8);
                        if (pk == lastPanelKey) {
                            part = true;
                        } else {
                            lastPanelKey = pk;
                        }
                    } else if (screen == S_GAME && play != null) {
                        lastPanelKey = play.sel + (play.quest ? play.inv.version * 8 + 4 : play.hotVer * 8);
                        fullRepaint = false;
                    } else {
                        fullRepaint = true;
                    }
                }
                if (part) {
                    repaint(0, 0, Render.SW, Render.VH);
                } else {
                    repaint();
                }
                serviceRepaints();
                frames++;
            }
            long now = System.currentTimeMillis();
            if (now - fpsT >= 1000) {
                fps = (int) (frames * 1000 / (now - fpsT));
                frames = 0;
                fpsT = now;
                if (showFps) {
                    fpsText = fps + " к/с, кадр " + frameMs + " мс";   // раз в секунду - строка и маска
                }
            }
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /**
     * Нужен ли кадр: вид поменялся (ключ вида) или прошла секунда (свет дня, облака); в «Экономии» -
     * не больше 3 кадров на 4 шага (15 в секунду).
     */
    boolean needFrame(long now) {
        if (play.eco) {
            ecoAcc += 3;
            if (ecoAcc < 4) {
                return false;
            }
            ecoAcc -= 4;
        }
        int key = viewKey();
        if (key == lastKey && now - lastFrame < 1000 && !render.tex.busy()) {
            return false;
        }
        lastKey = key;
        lastFrame = now;
        return true;
    }

    /** Отпечаток всего, что видно на экране, кроме медленного (свет дня и облака - раз в секунду). */
    int viewKey() {
        Play p = play;
        int h = p.x;
        h = h * 31 + p.y;
        h = h * 31 + p.z;
        h = h * 31 + p.yaw;
        h = h * 31 + p.look;
        h = h * 31 + p.w.version;
        h = h * 31 + p.inv.version + p.hotVer * 7 + p.sel * 131;
        h = h * 31 + (p.msgT > 0 && p.msg != null ? p.msg.hashCode() : 0);
        h = h * 31 + (p.bannerT > 0 ? 1 : 0) + p.q.stage * 2;
        h = h * 31 + p.crack() + (p.hit ? World.idx(p.hx, p.hy, p.hz) * 5 : 0);
        h = h * 31 + (p.daylight() >> 4) + p.mist() * 17;
        h = h * 31 + p.swing + (p.chill > 0 ? 1 : 0) + (showFps ? fps * 3 + frameMs * 1000 : 0);
        if (p.fxAlive()) {
            h = h * 31 + p.played;
        }
        // жители, которых видно в последнем кадре, шевелятся - кадр каждый шаг; спрятанный за стеной или
        // за спиной - не в счёт (вышел из-за угла - кадр не позже чем через секунду)
        Mobs m = p.mobs;
        int seen = render.seen;
        for (int i = 0; i < Mobs.MAX; i++) {
            if (m.kind[i] != 0 && (seen & (1 << i)) != 0) {
                h = h * 31 + m.x[i] + m.y[i] * 7 + m.z[i] * 13 + m.age[i];
            } else if ((seen & (1 << i)) != 0) {
                h = h * 31 + i;   // исчез из кадра
            }
        }
        return h;
    }

    /** Шаг логики. */
    void step() {
        synchronized (lock) {
            if (screen == S_GAME && play != null) {
                play.tick(held | tapped);
                tapped = 0;
                saved = false;
                stepped++;
            }
        }
    }

    /** Собрать кадр в render.fb: 3D, растяжение, частицы, рука, прицел, панель, надписи. */
    void frame() {
        if (play == null) {
            return;
        }
        long t = System.currentTimeMillis();
        Play p = play;
        Render r = render;
        r.setLandscape(games.Prefs.orient != 0);
        r.render3d(p);
        r.expand();
        r.particles(p);
        int li = p.w.light(p.x >> 8, p.eyeY() >> 8, p.z >> 8);
        int br = r.tex.light;
        int sh = p.w.top[World.inside(p.x >> 8, p.z >> 8) ? (p.x >> 8) * World.D + (p.z >> 8) : 0] - (p.eyeY() >> 8);
        br = br * (sh <= 0 ? 256 : sh <= Render.SHALLOW ? Tex.DARK[1] : Tex.DARK[2]) >> 8;
        if (Tex.LAMP[li] > br) {
            br = Tex.LAMP[li];
        }
        hud.hand(r.fb, p, br, r.scrW, r.vh);
        r.crosshair();
        if (p.chill > 0) {
            hud.frost(r.fb, r.scrW, r.vh);
        }
        hud.panel(r.fb, p, r.scrW, r.vh);
        hud.compass(r.fb, p, r.scrW);
        if (p.quest && p.bannerT > 0 && !p.q.done()) {
            hud.text(r.fb, p.banner(), r.scrW / 2, 2, true, 0xFFE080, r.scrW, r.scrH);
        }
        if (p.msgT > 0 && p.msg != null) {
            hud.text(r.fb, p.msg, r.scrW / 2, r.vh - fh - 4, true, 0xFFF0A0, r.scrW, r.scrH);
        }
        frameMs = (int) (System.currentTimeMillis() - t);
        if (showFps) {
            hud.text(r.fb, fpsText, 2, 1, false, 0xFFFFFF, r.scrW, r.scrH);
        }
        drawn++;
    }

    protected void hideNotify() {
        synchronized (lock) {
            held = 0;
            hidden = true;
            if (screen == S_GAME) {
                screen = S_PAUSE;
                menuSel = 0;
            }
            dirty = true;
            lock.notifyAll();
        }
    }

    protected void showNotify() {
        synchronized (lock) {
            hidden = false;
            fullRepaint = true;
            dirty = true;
            lock.notifyAll();
        }
    }

    // ---------------------------------------------------------------- клавиши

    /** Клавиша -> бит управления (0 - не управление). Сначала цифры, потом джойстик. */
    static int bit(int k) {
        switch (k) {
            case KEY_NUM2: return Play.K_FWD;
            case KEY_NUM8: return Play.K_BACK;
            case KEY_NUM4: return Play.K_SL;
            case KEY_NUM6: return Play.K_SR;
            case KEY_NUM7: return Play.K_TL;
            case KEY_NUM9: return Play.K_TR;
            case KEY_NUM5: return Play.K_BREAK;
            case KEY_NUM0: return Play.K_PLACE;
            case KEY_POUND: return Play.K_JUMP;
            case -1: return Play.K_LU;
            case -2: return Play.K_LD;
            case -3: return Play.K_TL;
            case -4: return Play.K_TR;
            case -5: return Play.K_BREAK;
            default:
        }
        return 0;
    }

    /** Бит для других телефонов: стрелки с иными кодами - через игровое действие. */
    private int bitAny(int k) {
        int b = bit(k);
        if (b == 0 && k < -7) {
            try {
                switch (getGameAction(k)) {
                    case LEFT: return Play.K_TL;
                    case RIGHT: return Play.K_TR;
                    case UP: return Play.K_LU;
                    case DOWN: return Play.K_LD;
                    case FIRE: return Play.K_BREAK;
                    default:
                }
            } catch (Exception e) {
                // неизвестный код
            }
        }
        return b;
    }

    /** Меню: вверх/вниз/влево/вправо/выбор (джойстик и 2/8/4/6/5). */
    private static final int M_UP = 1, M_DOWN = 2, M_OK = 3, M_LEFT = 4, M_RIGHT = 5;

    private int menuKey(int k, int b) {
        if (k == KEY_NUM2 || b == Play.K_LU) {
            return M_UP;
        }
        if (k == KEY_NUM8 || b == Play.K_LD) {
            return M_DOWN;
        }
        if (k == KEY_NUM4 || k == -3 || (b == Play.K_TL && k != KEY_NUM7)) {
            return M_LEFT;
        }
        if (k == KEY_NUM6 || k == -4 || (b == Play.K_TR && k != KEY_NUM9)) {
            return M_RIGHT;
        }
        if (b == Play.K_BREAK || k == -6) {
            return M_OK;
        }
        return 0;
    }

    /** Поворот клавиш направлений (джойстик и 2/8/4/6) под альбомную ориентацию экрана. */
    private static int rotKey(int k) {
        int or = games.Prefs.orient;
        if (or == 0) {
            return k;
        }
        if (or == 1) { // телефон повёрнут влево: физич. верх -> влево, право -> вверх
            switch (k) {
                case -1: return -3;
                case -2: return -4;
                case -3: return -2;
                case -4: return -1;
                case KEY_NUM2: return KEY_NUM4;
                case KEY_NUM8: return KEY_NUM6;
                case KEY_NUM4: return KEY_NUM8;
                case KEY_NUM6: return KEY_NUM2;
                default: return k;
            }
        }
        // телефон повёрнут вправо: физич. верх -> вправо, лево -> вверх
        switch (k) {
            case -1: return -4;
            case -2: return -3;
            case -3: return -1;
            case -4: return -2;
            case KEY_NUM2: return KEY_NUM6;
            case KEY_NUM8: return KEY_NUM4;
            case KEY_NUM4: return KEY_NUM2;
            case KEY_NUM6: return KEY_NUM8;
            default: return k;
        }
    }

    protected void keyPressed(int k) {
        k = rotKey(k);
        boolean exit = false;
        boolean openPrefs = false;
        synchronized (lock) {
            if (play == null) {
                return;
            }
            int b = bitAny(k);
            dirty = true;
            lock.notifyAll();
            switch (screen) {
                case S_GAME:
                    held |= b;
                    tapped |= b;
                    gameKey(k);
                    break;
                case S_PAUSE: {
                    int pr = pauseKey(k, menuKey(k, b));
                    exit = pr == 1;
                    openPrefs = pr == 2;
                    break;
                }
                case S_HELP:
                case S_QUEST: {
                    int m = menuKey(k, b);
                    if (m == M_UP) {
                        helpTop = helpTop > 0 ? helpTop - 1 : 0;
                    } else if (m == M_DOWN) {
                        helpTop++;
                    } else {
                        screen = screen == S_QUEST && k == -6 ? S_GAME : S_PAUSE;
                    }
                    break;
                }
                case S_STORY: {
                    int m = menuKey(k, b);
                    if (m == M_UP) {
                        helpTop = helpTop > 0 ? helpTop - 1 : 0;
                    } else if (m == M_DOWN) {
                        helpTop++;
                    } else if (m == M_OK || k == -7) {
                        screen = S_GAME;
                    }
                    break;
                }
                case S_INV:
                    invKey(k, menuKey(k, b));
                    break;
                case S_NEW:
                    if (menuKey(k, b) == M_OK || k == KEY_NUM0) {
                        Codec.erase();
                        newGame(k != KEY_NUM0);
                    } else {
                        screen = S_PAUSE;
                    }
                    break;
                default:
            }
        }
        if (openPrefs && host != null) {
            games.Prefs.show(host.display(), this, new Runnable() {
                public void run() {
                    synchronized (lock) {
                        helpLines = null;
                        questHintFor = -1;
                        fullRepaint = true;
                        lastKey = 0;
                        frame();
                        dirty = true;
                        lock.notifyAll();
                    }
                }
            });
            return;
        }
        if (exit && host != null) {
            host.exitGame();
        }
    }

    protected void keyRepeated(int k) {
        int rk = rotKey(k);
        synchronized (lock) {
            if (screen == S_HELP || screen == S_PAUSE || screen == S_QUEST || screen == S_INV || screen == S_STORY) {
                int m = menuKey(rk, bitAny(rk));
                if (m != 0 && m != M_OK) {
                    keyPressed(k);
                }
            }
            // в игре повтор не нужен: удержание видно по held
        }
    }

    protected void keyReleased(int k) {
        k = rotKey(k);
        synchronized (lock) {
            held &= ~bitAny(k);
        }
    }

    private void gameKey(int k) {
        Play p = play;
        switch (k) {
            case KEY_NUM1: p.selectNext(-1); break;
            case KEY_NUM3: p.selectNext(1); break;
            case KEY_STAR: p.look = 0; break;
            case -6:
                screen = S_INV;
                invCur = p.quest ? p.sel : 0;
                invMark = -1;
                dropArm = -1;
                invTop = 0;
                held = 0;
                tapped = 0;
                break;
            case -7:
                screen = S_PAUSE;
                menuSel = 0;
                held = 0;
                tapped = 0;
                break;
            default:
        }
    }

    /** 0 - остаться, 1 - выход, 2 - открыть нативный экран настроек. */
    private int pauseKey(int k, int m) {
        if (m == M_UP) {
            menuSel = (menuSel + MENU_N - 1) % MENU_N;
        } else if (m == M_DOWN) {
            menuSel = (menuSel + 1) % MENU_N;
        } else if (k == -7) {
            screen = S_GAME;
        } else if (m == M_OK) {
            switch (menuSel) {
                case M_CONT:
                    screen = S_GAME;
                    break;
                case M_QUEST:
                    screen = S_QUEST;
                    helpTop = 0;
                    break;
                case M_SAVE:
                    saved = Codec.save(play);
                    play.say(saved ? "Сохранено" : "Не сохранилось");
                    screen = S_GAME;
                    break;
                case M_HELP:
                    screen = S_HELP;
                    helpTop = 0;
                    break;
                case M_SET:
                    return 2;
                case M_ECO:
                    play.eco = !play.eco;
                    break;
                case M_FPS:
                    showFps = !showFps;
                    fpsText = "";
                    break;
                case M_NEW:
                    screen = S_NEW;
                    break;
                default:
                    saved = Codec.save(play);
                    return 1;
            }
        }
        return 0;
    }

    /** Экран «Вещи»: ячейки 0..15 (в песочнице - палитра), дальше рецепты. */
    private void invKey(int k, int m) {
        Play p = play;
        int cells = p.quest ? Inv.SLOTS : PAL.length;
        int last = p.quest ? cells + Inv.REC.length - 1 : cells - 1;
        if (k == -6 || k == -7) {
            screen = S_GAME;
            frame();
            return;
        }
        if (k == KEY_NUM0 && p.quest && invCur < cells) {
            if (p.inv.id[invCur] == 0) {
                return;
            }
            if (dropArm == invCur) {
                p.inv.clear(invCur);
                p.say("Выброшено");
                dropArm = -1;
            } else {
                dropArm = invCur;
                p.say("0 ещё раз - выбросить");
            }
            return;
        }
        dropArm = -1;
        if (m == M_LEFT && invCur < cells) {
            invCur = invCur % 8 == 0 ? Math.min(invCur + 7, cells - 1) : invCur - 1;
        } else if (m == M_RIGHT && invCur < cells) {
            invCur = invCur % 8 == 7 || invCur + 1 >= cells ? invCur - invCur % 8 : invCur + 1;
        } else if (m == M_UP) {
            if (invCur >= cells) {
                invCur = invCur == cells ? cells - 8 + 0 : invCur - 1;
            } else if (invCur >= 8) {
                invCur -= 8;
            }
        } else if (m == M_DOWN) {
            if (invCur >= cells) {
                invCur = Math.min(invCur + 1, last);
            } else if (invCur + 8 < cells) {
                invCur += 8;
            } else if (p.quest) {
                invCur = cells;
            }
        } else if (m == M_OK) {
            if (!p.quest) {
                p.hot[p.sel] = PAL[invCur];
                p.hotVer++;
                p.say(Blk.NAME[PAL[invCur]] + " - в слот " + (p.sel + 1));
            } else if (invCur < cells) {
                if (invMark < 0) {
                    invMark = p.inv.id[invCur] != 0 ? invCur : -1;
                } else {
                    if (invMark != invCur) {
                        p.inv.swap(invMark, invCur);
                    }
                    invMark = -1;
                }
            } else {
                p.craft(invCur - cells);
            }
        }
        if (p.quest) {
            int r = invCur - cells;
            int visRec = render != null && render.scrH < 140 ? 3 : 5;
            if (r >= 0) {
                if (r < invTop) {
                    invTop = r;
                } else if (r >= invTop + visRec) {
                    invTop = r - visRec + 1;
                }
            }
        }
    }

    // ---------------------------------------------------------------- экраны

    /** Показать рассказ (вступление, итоги). */
    void story(String title, String text) {
        storyTitle = title;
        storyLines = wrap(text, 120);
        screen = S_STORY;
        helpTop = 0;
        dirty = true;
    }

    /** Маяк зажжён: итоги. */
    void win() {
        Play p = play;
        int min = p.played / 1200, sec = p.played / 20 % 60;
        story("Маяк горит!", "Огонь на вершине снова виден с моря. Корабли повернули к острову.||"
                + "Дней на острове: " + (p.day + 1) + "|"
                + "Время в игре: " + min + " мин " + sec + " с|"
                + "Добыто блоков: " + p.broken + "|"
                + "Поставлено: " + p.placed + "|"
                + "Сделано вещей: " + p.crafted + "|"
                + (p.q.early ? "Укрытие с лампой - до первой ночи!|" : "")
                + "|Остров твой - строй дальше.||5 - играть");
    }

    protected void paint(Graphics g) {
        synchronized (lock) {
            if (play == null || render == null) {
                g.setClip(0, 0, getWidth(), getHeight());
                g.setColor(0x10141A);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setFont(bold);
                g.setColor(0x9CD070);
                g.drawString("ТВЕРДЬ", 64, 60, Graphics.TOP | Graphics.HCENTER);
                g.setFont(font);
                g.setColor(0xC0C8D0);
                g.drawString("Создаю остров...", 64, 64 + fh, Graphics.TOP | Graphics.HCENTER);
                return;
            }
            int or = games.Prefs.orient;
            if (or == 0) {
                int clipBot = g.getClipY() + g.getClipHeight();
                if (screen == S_GAME && clipBot <= Render.VH) {
                    g.drawRGB(render.fb, 0, Render.SW, 0, 0, Render.SW, Render.VH, false);
                    return;
                }
                g.setClip(0, 0, getWidth(), getHeight());
                g.drawRGB(render.fb, 0, Render.SW, 0, 0, Render.SW, Render.SH, false);
                drawOverlay(g);
            } else if (screen == S_GAME) {
                g.setClip(0, 0, getWidth(), getHeight());
                g.drawRGB(render.rotated(or), 0, Render.SW, 0, 0, Render.SW, Render.SH, false);
            } else {
                if (rotBuf == null) {
                    rotBuf = Image.createImage(160, 128);
                }
                Graphics rg = rotBuf.getGraphics();
                rg.setClip(0, 0, 160, 128);
                rg.drawRGB(render.fb, 0, 160, 0, 0, 160, 128, false);
                drawOverlay(rg);
                g.setClip(0, 0, getWidth(), getHeight());
                g.drawRegion(rotBuf, 0, 0, 160, 128,
                        or == 1 ? Sprite.TRANS_ROT90 : Sprite.TRANS_ROT270, 0, 0, TL);
            }
        }
    }

    private void drawOverlay(Graphics g) {
        switch (screen) {
            case S_PAUSE: drawPause(g); break;
            case S_HELP: drawText(g, "Помощь", helpLines(), true); break;
            case S_NEW: drawNew(g); break;
            case S_INV: drawInv(g); break;
            case S_QUEST: drawQuest(g); break;
            case S_STORY: drawText(g, storyTitle, storyLines, true); break;
            default:
        }
    }

    private String[] helpLines() {
        int w = render.scrW - 6;
        if (helpLines == null || helpLinesW != w) {
            helpLines = wrap(HELP, w);
            helpLinesW = w;
        }
        return helpLines;
    }

    private void panel(Graphics g, int x, int y, int w, int h) {
        g.setColor(0x14181E);
        g.fillRect(x, y, w, h);
        g.setColor(0x6A7A8A);
        g.drawRect(x, y, w - 1, h - 1);
    }

    String menuLabel(int i) {
        switch (i) {
            case M_CONT: return "Продолжить";
            case M_QUEST: return "Задания";
            case M_SAVE: return "Сохранить";
            case M_HELP: return "Помощь";
            case M_SET: return "Настройки";
            case M_ECO: return "Экономия: " + (play.eco ? "да" : "нет");
            case M_FPS: return "Кадры/с: " + (showFps ? "да" : "нет");
            case M_NEW: return "Новый мир";
            default: return "Выход";
        }
    }

    private void drawPause(Graphics g) {
        int sw = render.scrW, sh = render.scrH;
        int rh = fh + (sh < 140 ? 1 : 3);
        int hdr = fh + 3;
        int vis = (sh - hdr - 3) / rh;
        if (vis > MENU_N) {
            vis = MENU_N;
        }
        int h = vis * rh + hdr + 3;
        int pw = sw - 20;
        int x0 = (sw - pw) / 2;
        int y0 = (sh - h) / 2;
        if (y0 < 0) {
            y0 = 0;
        }
        int top = 0;
        if (vis < MENU_N) {
            top = menuSel - vis / 2;
            if (top < 0) {
                top = 0;
            }
            if (top > MENU_N - vis) {
                top = MENU_N - vis;
            }
        }
        panel(g, x0, y0, pw, h);
        g.setFont(bold);
        g.setColor(0x9CD070);
        g.drawString("Пауза", sw / 2, y0 + 1, Graphics.TOP | Graphics.HCENTER);
        g.setFont(font);
        int y = y0 + hdr;
        for (int k = 0; k < vis; k++) {
            int i = top + k;
            if (i == menuSel) {
                g.setColor(0x3C6E9A);
                g.fillRect(x0 + 2, y, pw - 4, rh);
            }
            g.setColor(i == menuSel ? 0xFFFFFF : 0xC8D0D8);
            g.drawString(menuLabel(i), x0 + 8, y, TL);
            y += rh;
        }
    }

    private void drawNew(Graphics g) {
        int sw = render.scrW, vh = render.vh;
        int h = fh * 5 + 10;
        int y0 = (vh - h) / 2;
        if (y0 < 0) {
            y0 = 0;
        }
        int pw = sw - 8;
        panel(g, 4, y0, pw, h);
        g.setFont(bold);
        g.setColor(0xFF8060);
        g.drawString("Новый остров?", sw / 2, y0 + 4, Graphics.TOP | Graphics.HCENTER);
        g.setFont(font);
        g.setColor(0xE0E0E0);
        g.drawString("Этот мир сотрётся.", sw / 2, y0 + 6 + fh, Graphics.TOP | Graphics.HCENTER);
        g.setColor(0xFFE080);
        g.drawString("5 - поход (задания)", sw / 2, y0 + 6 + fh * 2, Graphics.TOP | Graphics.HCENTER);
        g.drawString("0 - песочница", sw / 2, y0 + 6 + fh * 3, Graphics.TOP | Graphics.HCENTER);
        g.setColor(0xA0A8B0);
        g.drawString("другая - отмена", sw / 2, y0 + 6 + fh * 4, Graphics.TOP | Graphics.HCENTER);
    }

    /** Текстовый экран с прокруткой: '@' - заголовок абзаца. */
    private void drawText(Graphics g, String title, String[] lines, boolean scroll) {
        int sw = render.scrW, sh = render.scrH;
        g.setColor(0x14181E);
        g.fillRect(0, 0, sw, sh);
        g.setColor(0x2A3A4C);
        g.fillRect(0, 0, sw, fh + 2);
        g.setFont(bold);
        g.setColor(0x9CD070);
        g.drawString(title, 3, 1, TL);
        g.setFont(font);
        int top = fh + 4;
        int rows = (sh - top) / fh;
        int max = lines.length - rows;
        if (!scroll || max <= 0) {
            helpTop = 0;
        } else if (helpTop > max) {
            helpTop = max;
        }
        if (scroll && max > 0) {
            g.setColor(0x909AA4);
            g.drawString(helpTop < max ? "2/8 v" : "2/8", sw - 3, 1, Graphics.TOP | Graphics.RIGHT);
        }
        for (int i = 0; i < rows && helpTop + i < lines.length; i++) {
            String s = lines[helpTop + i];
            if (s.length() > 0 && s.charAt(0) == '@') {
                g.setColor(0x9CD070);
                g.drawString(s.substring(1), 3, top + i * fh, TL);
            } else {
                g.setColor(0xE0E4E8);
                g.drawString(s, 3, top + i * fh, TL);
            }
        }
    }

    private void drawQuest(Graphics g) {
        Play p = play;
        int sw = render.scrW, sh = render.scrH;
        g.setColor(0x14181E);
        g.fillRect(0, 0, sw, sh);
        g.setColor(0x2A3A4C);
        g.fillRect(0, 0, sw, fh + 2);
        g.setFont(bold);
        g.setColor(0x9CD070);
        g.drawString("Задания", 3, 1, TL);
        g.setFont(font);
        g.setColor(0x909AA4);
        int t = p.time * 64 / Play.DAY;
        String when = t < 4 ? "утро" : t < 24 ? "день" : t < 36 ? "вечер" : t < 60 ? "ночь" : "рассвет";
        g.drawString("день " + (p.day + 1) + ", " + when, sw - 3, 1, Graphics.TOP | Graphics.RIGHT);
        int y = fh + 4;
        if (!p.quest) {
            g.setColor(0xE0E4E8);
            g.drawString("Песочница: заданий нет.", 3, y, TL);
            g.drawString("Строй что хочешь.", 3, y + fh, TL);
            return;
        }
        if (questHintFor != p.q.stage) {
            questHintFor = p.q.stage;
            questHint = p.q.done() ? wrap("Маяк горит - остров снова виден с моря. Строй дальше!", sw - 10)
                    : wrap(Quest.HINT[p.q.stage], sw - 10);
        }
        int lineN = Quest.N + questHint.length;
        int rows = (sh - y) / fh;
        if (helpTop > lineN - rows) {
            helpTop = Math.max(0, lineN - rows);
        }
        int li = 0;
        for (int i = 0; i < Quest.N; i++) {
            li = line(g, li, y, rows, i < p.q.stage ? 0x80D070 : i == p.q.stage ? 0xFFE080 : 0x6A7480,
                    (i < p.q.stage ? "+ " : i == p.q.stage ? "> " : "- ") + Quest.TITLE[i]
                    + (i == p.q.stage ? p.q.progress() : ""));
            if (i == p.q.stage || (p.q.done() && i == Quest.N - 1)) {
                for (int k = 0; k < questHint.length; k++) {
                    li = line(g, li, y, rows, 0xD0D8E0, "   " + questHint[k]);
                }
            }
        }
    }

    /** Строка li списка с прокруткой helpTop; вернуть следующую. */
    private int line(Graphics g, int li, int y, int rows, int color, String s) {
        int r = li - helpTop;
        if (r >= 0 && r < rows) {
            g.setColor(color);
            g.drawString(s, 3, y + r * fh, TL);
        }
        return li + 1;
    }

    /** Ячейка 16x16 с вещью и числом -> в cell. */
    private void slotCell(int id, int n, int bg, boolean dim) {
        for (int i = 0; i < 256; i++) {
            cell[i] = bg;
        }
        if (id != 0) {
            Hud.blit(cell, 16, hud.icon(id), 1, 1, dim ? 110 : 256);
            if (n > 0 && !Blk.tool(id)) {
                Hud.number(cell, 16, 15, 10, n);
            }
        }
    }

    private void drawInv(Graphics g) {
        Play p = play;
        boolean q = p.quest;
        int cells = q ? Inv.SLOTS : PAL.length;
        int sw = render.scrW, vh = render.vh;
        int xOff = (sw - 128) / 2;
        g.setColor(0x14181E);
        g.fillRect(0, 0, sw, vh);
        g.setColor(0x2A3A4C);
        g.fillRect(0, 0, sw, fh + 1);
        g.setFont(bold);
        g.setColor(0x9CD070);
        g.drawString(q ? "Вещи" : "Блоки", 3, 0, TL);
        g.setFont(font);
        boolean bench = q && p.benchNear();
        g.setColor(bench ? 0x80D070 : 0x8A94A0);
        g.drawString(q ? (bench ? "верстак рядом" : "нет верстака") : "в слот " + (p.sel + 1), sw - 3, 0,
                Graphics.TOP | Graphics.RIGHT);
        int y0 = fh + 2;
        for (int i = 0; i < cells; i++) {
            int x = xOff + (i % 8) * 16, y = y0 + (i / 8) * 16;
            int id = q ? p.inv.id[i] : PAL[i];
            slotCell(id, q ? p.inv.n[i] : 0, i < 8 && q ? 0x232B34 : 0x1C222A, false);
            g.drawRGB(cell, 0, 16, x, y, 16, 16, false);
            g.setColor(0x3A4450);
            g.drawRect(x, y, 15, 15);
            if (i == invMark) {
                g.setColor(0x40D0FF);
                g.drawRect(x, y, 15, 15);
                g.drawRect(x + 1, y + 1, 13, 13);
            }
            if (i == invCur) {
                g.setColor(0xFFD040);
                g.drawRect(x, y, 15, 15);
            }
        }
        int yi = y0 + ((cells + 7) / 8) * 16 + 1;
        // строка о выбранном
        String info;
        if (invCur < cells) {
            int id = q ? p.inv.id[invCur] : PAL[invCur];
            info = id == 0 ? "пусто" : Blk.NAME[id] + (q && !Blk.tool(id) ? " x" + p.inv.n[invCur] : "");
            if (dropArm == invCur) {
                info = "0 ещё раз - выбросить";
            }
        } else {
            int[] r = Inv.REC[invCur - cells];
            info = Blk.NAME[r[0]] + (r[1] > 1 ? " x" + r[1] : "") + (r[2] != 0 && !bench ? " (у верстака)" : "");
        }
        g.setColor(0xFFF0A0);
        g.drawString(info, 3, yi, TL);
        if (!q) {
            g.setColor(0xA0A8B0);
            g.drawString("5 - блок в слот панели", 3, yi + fh + 2, TL);
            g.drawString("1/3 в игре - слот", 3, yi + 2 * fh + 2, TL);
            return;
        }
        // рецепты: значок вещи, число, «=», что нужно
        int ry = yi + fh + 1;
        int maxRec = (vh - ry) / 17;
        if (maxRec < 1) {
            maxRec = 1;
        }
        if (maxRec > 5) {
            maxRec = 5;
        }
        for (int k = 0; k < maxRec && invTop + k < Inv.REC.length; k++) {
            int ri = invTop + k;
            int[] r = Inv.REC[ri];
            boolean can = p.inv.has(ri) && (r[2] == 0 || bench);
            int bg = invCur == cells + ri ? 0x34404C : 0x1C222A;
            for (int i = 0; i < row.length; i++) {
                row[i] = bg;
            }
            int br = can ? 256 : 100;
            Hud.blit(row, 124, hud.icon(r[0]), 1, 1, br);
            if (r[1] > 1) {
                Hud.number(row, 124, 22, 10, r[1]);
            }
            for (int yy = 6; yy < 9; yy++) {
                for (int xx = 25; xx < 30; xx++) {
                    row[yy * 124 + xx] = yy == 7 ? bg : can ? 0xC0C8D0 : 0x606870;
                }
            }
            for (int j = 0; j < 3; j++) {
                int id = r[3 + j * 2];
                if (id == 0) {
                    break;
                }
                int x = 33 + j * 24;
                Hud.blit(row, 124, hud.icon(id), x, 1, can || p.inv.count(id) >= r[4 + j * 2] ? 256 : 100);
                Hud.number(row, 124, x + 20, 9, r[4 + j * 2]);
            }
            if (r[2] != 0) {
                Hud.blit(row, 124, hud.icon(Blk.BENCH), 108, 1, bench ? 200 : 80);
            }
            g.drawRGB(row, 0, 124, xOff + 2, ry, 124, 16, false);
            if (invCur == cells + ri) {
                g.setColor(0xFFD040);
                g.drawRect(xOff + 1, ry - 1, 125, 17);
            }
            ry += 17;
        }
        if (invTop + maxRec < Inv.REC.length) {
            g.setColor(0x8A94A0);
            g.drawString("...", sw - 10, ry - 8, TL);
        }
    }

    /** Перенос по словам в ширину w; '|' - новый абзац. */
    String[] wrap(String text, int w) {
        java.util.Vector out = new java.util.Vector();
        int start = 0;
        while (start <= text.length()) {
            int end = text.indexOf('|', start);
            if (end < 0) {
                end = text.length();
            }
            String para = text.substring(start, end);
            if (para.length() == 0) {
                out.addElement(para);
            }
            int i = 0;
            while (i < para.length()) {
                int last = -1;
                int lineEnd = i;
                while (lineEnd < para.length()) {
                    int sp = para.indexOf(' ', lineEnd + 1);
                    int cand = sp < 0 ? para.length() : sp;
                    if (font.stringWidth(para.substring(i, cand)) > w && last >= 0) {
                        break;
                    }
                    last = cand;
                    lineEnd = cand;
                    if (sp < 0) {
                        break;
                    }
                }
                if (last < 0) {
                    last = para.length();
                }
                out.addElement(para.substring(i, last));
                i = last;
                while (i < para.length() && para.charAt(i) == ' ') {
                    i++;
                }
            }
            start = end + 1;
        }
        String[] r = new String[out.size()];
        out.copyInto(r);
        return r;
    }
}
