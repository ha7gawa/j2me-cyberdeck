package games.rpg;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

import games.Game;
import games.GameHost;
import games.Main;

/**
 * «Сказ о Жар-цвете» - пошаговое приключение. Этот класс - только экран и клавиши:
 * поток раз в 30 мс; на чётных кадрах зовёт Engine.tick() (логика идёт шагом 60 мс), на нечётных
 * рисует промежуточный кадр шага по карте и анимации боя - ходьба идёт по 2 пикселя за кадр.
 * Перерисовка - только если что-то движется или изменилось.
 *
 * Скорость: надписи - картинки из Txt (drawString только при первом показе строки), числа - из
 * картинок цифр, карта - вырезки кольцевого буфера MapView, фон боя и заставки - готовые картинки.
 * Строки в кадре не собираются.
 * Вся логика - в Engine/Battle/Party/Story, их проверяют тесты без телефона.
 */
public final class RpgGame extends Canvas implements Game, Main.Init, Runnable {
    static final int W = 128, H = 160;
    /** Ширина окна меню паузы. */
    static final int MENU_W = 98;
    // цвета рамок
    static final int C_BOX = 0x182040, C_EDGE = 0xE0D098, C_EDGE2 = 0x485A88, C_TEXT = 0xF8F8F0,
        C_GOLD = 0xF8D850, C_DIM = 0x98A0B8, C_SEL = 0x34488A, C_GREEN = 0xA8E0A0, C_MP = 0x88B8FF,
        C_RED = 0xF06060;
    private static final int P = Txt.PLAIN, B = Txt.BOLD, L = Graphics.LEFT, R = Graphics.RIGHT,
        C = Graphics.HCENTER, TL = Graphics.TOP | Graphics.LEFT;

    private GameHost host;
    Engine e;
    private Font f;
    private int lh;
    private volatile boolean running;
    Thread thread;
    private boolean dirty = true;
    /** Экран скрыт (звонок, сворачивание): поток спит в wait(). */
    private volatile boolean hidden;
    /** Поток сейчас ждёт в wait() (для проверки). */
    volatile boolean waiting;
    /** Будильник для wait(): ставится нажатием, показом экрана, остановкой. */
    private final Object lock = new Object();
    private boolean wake;
    /** Время последнего нажатия: через idleMs без нажатий тихие анимации останавливаются. */
    private long lastInput;
    /** Сколько кадров запросил поток и сколько раз он просыпался (для проверки экономии). */
    volatile int repaints, loops;
    /** Тихие анимации гаснут через столько мс без нажатий (тест ставит меньше). */
    static int idleMs = 30000;
    /** Кадр активного движения (ходьба, анимация боя), тихой анимации (~6,7 кадра/с), ответ «ждать». */
    static final int FAST = 30, SLOW = 60, IDLE = 150, WAIT = -1;
    /** Промежуточный кадр (между тиками логики): 0 или 1. */
    int sub;
    private MapView mv;
    private Image titleBg;
    private final Txt.Wrap wMsg = new Txt.Wrap(), wPage = new Txt.Wrap(), wSk = new Txt.Wrap(),
        wInfo = new Txt.Wrap();
    private static final String[] TABS = {"Купить", "Продать", "Уйти"};
    private static final String SHOP_HELLO = "Марфа: «Выбирай, что по душе. Старое продашь - монеты будут.»";
    private static final String OVER = "Лихо хохочет в темноте... Но сказ ещё не окончен.";
    /** Имена говорящих по номеру портрета (Art.face). */
    private static final String[] FACES = {"Мирон", "Агния", "Ратко", "Фрол", "Марфа", "Ульяна", "Степан",
        "Егор", "Дарья", "Петька", "Овсей", "Лихо"};
    private String faceWho;
    private int faceIdx = -1;
    /** Строка умений героя на экране «Герои» - собирается, только когда сменился герой или уровень. */
    private String skillStr;
    private int skillKey = -1;
    /** Подсказка о клетке лавки - собирается при смене товара. */
    private String shopInfo;
    private int shopKey = -1;

    public RpgGame() {
    }

    public void init(GameHost host) {
        this.host = host;
        setFullScreenMode(true);
        f = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        Font fb = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        Font fl = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_LARGE);
        Txt.init(f, fb, fl);
        lh = f.getHeight();
        Art.init();
        mv = new MapView();
        e = new Engine(f, W - 14, System.currentTimeMillis());
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        hidden = false;
        thread = new Thread(this);
        thread.start();
    }

    public void stop() {
        running = false;
        wakeUp();
        if (e != null) {
            synchronized (e) {
                if (e.canAutosave()) {
                    e.saveGame();
                }
            }
        }
    }

    /**
     * Поток кадров с экономией. Три режима:
     * - движение (шаг, анимация боя, ход раунда, сообщение-тост, въезд в бой): кадр 30 мс - чётные с тиком
     *   логики, нечётные промежуточные (в «Экономии» - только тики раз в 60 мс);
     * - тихая анимация (вода, звёзды заставки, стрелка разговора, курсор боя): тик и кадр раз в 150 мс,
     *   только первые idleMs (30 с) после нажатия и только без «Экономии»;
     * - иначе (меню, «Герои», лавка, стоящая карта после 30 с, скрытый экран) - wait() до нажатия
     *   или показа экрана. Таймеров нет.
     */
    public void run() {
        lastInput = System.currentTimeMillis();
        while (running) {
            long t0 = System.currentTimeMillis();
            loops++;
            boolean quit;
            boolean need;
            int delay;
            synchronized (e) {
                delay = plan(t0);
                need = needPaint;
                quit = e.quit;
            }
            if (quit) {
                running = false;
                host.exitGame();
                return;
            }
            if (need) {
                repaints++;
                repaint();
                serviceRepaints();
            }
            if (delay == WAIT) {
                synchronized (lock) {
                    waiting = true;
                    try {
                        while (running && !wake) {
                            lock.wait();
                        }
                    } catch (InterruptedException ex) {
                        return;
                    } finally {
                        waiting = false;
                    }
                    wake = false;
                }
                continue;
            }
            long dt = System.currentTimeMillis() - t0;
            try {
                Thread.sleep(Math.max(5, delay - dt));
            } catch (InterruptedException ex) {
                return;
            }
        }
    }

    private boolean half, needPaint;

    /**
     * Один шаг потока (вызывается под замком e): тик логики, нужен ли кадр (needPaint) и через сколько мс
     * следующий шаг (WAIT - ждать нажатия). Вынесено отдельно, чтобы тест мог проверить решения.
     */
    int plan(long now) {
        needPaint = false;
        if (hidden) {
            return WAIT;
        }
        boolean eco = e.eco;
        int m = e.mode;
        boolean was = active();
        if (was) {
            if (!half || eco) {
                e.tick();
                sub = 0;
                Battle b = e.bt;
                // перерисовать, если двигалось до тика или движется после (последний кадр шага тоже нужен)
                needPaint = dirty || m != e.mode || e.anim > 0 || was && m == Engine.M_MAP || e.toastT > 0
                    || e.banner > 0 || e.flash > 0 || b != null && b.state != Battle.CHOOSE && e.btWait <= 14
                    || !active();
                half = !eco;
            } else {
                sub = 1;
                Battle b = e.bt;
                needPaint = e.mode == Engine.M_MAP && e.anim > 0
                    || e.mode == Engine.M_BATTLE && b != null && b.state != Battle.CHOOSE && e.btWait < 8;
                half = false;
            }
            dirty = false;
            return eco ? SLOW : FAST;
        }
        half = false;
        if (!eco && idleAnim() && now - lastInput < idleMs) {
            e.tick();
            sub = 0;
            needPaint = true;
            dirty = false;
            return IDLE;
        }
        needPaint = dirty || m != e.mode;
        dirty = false;
        return WAIT;
    }

    /** Что-то движется или идёт само: шаг, зажатая стрелка, тост, вывеска места, въезд в бой, ход раунда. */
    private boolean active() {
        Battle b = e.bt;
        return e.anim > 0 || e.held != 0 && e.mode == Engine.M_MAP || e.toastT > 0 || e.banner > 0
            || e.mode == Engine.M_BATTLE && (e.flash > 0 || b != null && b.state != Battle.CHOOSE);
    }

    /** Экран с тихой анимацией: карта (вода), заставка, сложность, разговор, конец, выбор приказа в бою. */
    private boolean idleAnim() {
        int m = e.mode;
        return m == Engine.M_MAP || m == Engine.M_TITLE || m == Engine.M_DIFF || m == Engine.M_TALK
            || m == Engine.M_ASK || m == Engine.M_END || m == Engine.M_BATTLE;
    }

    /** Разбудить поток (нажатие, показ экрана, остановка). */
    private void wakeUp() {
        synchronized (lock) {
            wake = true;
            lock.notify();
        }
    }

    /** Звонок или сворачивание: отпустить «зажатую» стрелку, поток уходит в wait(). */
    protected void hideNotify() {
        hidden = true;
        if (e != null) {
            e.held = 0;
        }
    }

    /** Экран снова виден: перерисовать и продолжить. */
    protected void showNotify() {
        hidden = false;
        lastInput = System.currentTimeMillis();
        dirty = true;
        wakeUp();
    }

    // ---------- Клавиши ----------
    private int map(int code) {
        if (code == -6) {
            return Engine.K_MENU;
        }
        if (code == -7) {
            return Engine.K_BACK;
        }
        int a = 0;
        try {
            a = getGameAction(code);
        } catch (Exception ex) {
            a = 0;
        }
        switch (a) {
            case UP:
                return Engine.K_UP;
            case DOWN:
                return Engine.K_DOWN;
            case LEFT:
                return Engine.K_LEFT;
            case RIGHT:
                return Engine.K_RIGHT;
            case FIRE:
                return Engine.K_OK;
            default:
                return 0;
        }
    }

    protected void keyPressed(int code) {
        int k = map(code);
        if (k == 0) {
            return;
        }
        synchronized (e) {
            e.key(k);
            // зажатая стрелка ведёт только по карте (в меню она не должна потом «увести» героя)
            if (k <= Engine.K_RIGHT && e.mode == Engine.M_MAP) {
                e.held = k;
            }
            dirty = true;
            sub = 0;
        }
        lastInput = System.currentTimeMillis();
        wakeUp();
        repaint();
    }

    protected void keyReleased(int code) {
        int k = map(code);
        synchronized (e) {
            if (k == e.held) {
                e.held = 0;
            }
        }
    }

    protected void keyRepeated(int code) {
        int k = map(code);
        if (k >= Engine.K_UP && k <= Engine.K_RIGHT && e.mode != Engine.M_MAP) {
            keyPressed(code);
        }
    }

    // ---------- Рисование ----------
    protected void paint(Graphics g) {
        synchronized (e) {
            g.setClip(0, 0, W, H);
            switch (e.mode) {
                case Engine.M_TITLE:
                    drawTitle(g);
                    break;
                case Engine.M_DIFF:
                    drawDiff(g);
                    break;
                case Engine.M_BATTLE:
                    if (e.flash > 0) {
                        drawMap(g);
                        // въезд в бой: полосы сходятся к середине
                        int s = (8 - e.flash) * 10 + sub * 5;
                        g.setColor(0x000000);
                        for (int y = 0; y < H; y += 8) {
                            g.fillRect(((y >> 3) & 1) == 0 ? 0 : W - s * 2, y, s * 2, 4);
                            g.fillRect(((y >> 3) & 1) == 0 ? W - s * 2 : 0, y + 4, s * 2, 4);
                        }
                    } else {
                        drawBattle(g);
                    }
                    break;
                case Engine.M_STATUS:
                    drawStatus(g);
                    break;
                case Engine.M_ITEMS:
                    drawItems(g);
                    break;
                case Engine.M_HELP:
                    drawPages(g, "Помощь", Story.HELP, e.page, "5 - дальше");
                    break;
                case Engine.M_SHOP:
                    drawShop(g);
                    break;
                case Engine.M_OVER:
                    drawOver(g);
                    break;
                case Engine.M_END:
                    drawEnd(g);
                    break;
                default:
                    drawMap(g);
                    if (e.mode == Engine.M_TALK || e.mode == Engine.M_ASK) {
                        drawTalk(g);
                    } else if (e.mode == Engine.M_MENU) {
                        drawMenu(g);
                    }
                    break;
            }
            if (e.toastT > 0 && e.toast != null && e.mode != Engine.M_BATTLE) {
                Image im = Txt.image(e.toast, P, C_GOLD);
                int w = im.getWidth() + 10;
                box(g, (W - w) / 2, 2, w, lh + 4);
                g.drawImage(im, (W - im.getWidth()) / 2, 4, TL);
            }
        }
    }

    /** Окно: тёмно-синий фон и двойная рамка со скруглёнными углами. */
    void box(Graphics g, int x, int y, int w, int h) {
        g.setColor(C_BOX);
        g.fillRect(x + 1, y + 1, w - 2, h - 2);
        g.setColor(0x223058);
        g.fillRect(x + 2, y + 2, w - 4, 2);
        g.setColor(C_EDGE);
        g.drawLine(x + 1, y, x + w - 2, y);
        g.drawLine(x + 1, y + h - 1, x + w - 2, y + h - 1);
        g.drawLine(x, y + 1, x, y + h - 2);
        g.drawLine(x + w - 1, y + 1, x + w - 1, y + h - 2);
        g.setColor(C_EDGE2);
        g.drawRect(x + 1, y + 1, w - 3, h - 3);
    }

    private void text(Graphics g, String s, int x, int y, int c) {
        Txt.draw(g, s, x, y, P, c, L);
    }

    private void bold(Graphics g, String s, int x, int y, int c) {
        Txt.draw(g, s, x, y, B, c, L);
    }

    private void right(Graphics g, String s, int x, int y, int c) {
        Txt.draw(g, s, x, y, P, c, R);
    }

    /** Полоска: тёмная подложка, цвет по доле (жизнь: зелёный, жёлтый, красный), блик сверху. */
    private void bar(Graphics g, int x, int y, int w, int h, int v, int max, int c) {
        g.setColor(0x101018);
        g.fillRect(x, y, w, h);
        int fw = max <= 0 ? 0 : w * Math.max(0, v) / max;
        if (c == 0) {
            c = v * 4 <= max ? 0xE04040 : v * 2 <= max ? 0xE0C040 : 0x50C050;
        }
        g.setColor(c);
        g.fillRect(x, y, fw, h);
        if (h > 1 && fw > 0) {
            g.setColor(0xFFFFFF);
            g.fillRect(x, y, fw, 1);
            g.setColor(c);
            g.fillRect(x + 1, y, Math.max(0, fw - 2), 1);
        }
    }

    /** Указатель-треугольник вправо. */
    private void arrow(Graphics g, int x, int y, int c) {
        g.setColor(c);
        g.fillTriangle(x, y, x, y + 6, x + 3, y + 3);
    }

    private void selRow(Graphics g, int x, int y, int w) {
        g.setColor(C_SEL);
        g.fillRect(x, y, w, lh);
        g.setColor(0x4A60A8);
        g.fillRect(x, y, w, 1);
    }

    // ---------- Карта ----------
    void drawMap(Graphics g) {
        Party p = e.p;
        int m = p.map;
        int a = e.anim;
        int off = a > 0 ? a * 16 / Engine.STEP - sub * 2 : 0;
        int hx = p.x * 16 - World.DX[p.dir] * off, hy = p.y * 16 - World.DY[p.dir] * off;
        int mw = World.w(m) * 16, mh = World.h(m) * 16;
        int cx = Math.max(0, Math.min(mw - W, hx + 8 - W / 2));
        int cy = Math.max(0, Math.min(mh - H, hy + 8 - H / 2));
        mv.draw(g, m, cx, cy, (e.tick >> 3) & 1);
        if (m == World.VILLAGE && p.stage >= 5) {
            flower(g, 7 * 16 - cx + 8, 6 * 16 - cy + 7, 4 + (e.tick / 3) % 2);
        }
        for (int i = 0; i < World.NPC.length; i++) {
            int[] n = World.NPC[i];
            if (n[0] != m || n[3] < 0) {
                continue;
            }
            int sx = n[1] * 16 - cx, sy = n[2] * 16 - cy;
            if (sx > -16 && sx < W && sy > -16 && sy < H && Story.visible(i, p)) {
                int l = Story.look(i, p);
                g.drawImage(i == e.faceNpc ? Art.lookDir(l, e.faceDir) : Art.look[l], sx, sy, TL);
            }
        }
        int fr = a >= 2 || a == 1 && sub == 0 ? 1 + e.frame : 0;
        g.drawImage(Art.hero[p.dir * 3 + fr], hx - cx, hy - cy, TL);
        if (e.banner > 0 && e.mode == Engine.M_MAP) {
            Image im = Txt.image(World.NAME[m], B | Txt.SHADOW, C_GOLD);
            int w = im.getWidth() + 14;
            box(g, (W - w) / 2, H - lh - 10, w, lh + 6);
            g.drawImage(im, (W - im.getWidth()) / 2, H - lh - 7, TL);
        }
    }

    /** Синус и косинус через каждые 30 градусов, в сотых: считаются один раз, а не на каждом кадре. */
    private static final int[] SN = new int[12], CS = new int[12];

    static {
        for (int i = 0; i < 12; i++) {
            SN[i] = (int) (Math.sin(Math.toRadians(i * 30)) * 100);
            CS[i] = (int) (Math.cos(Math.toRadians(i * 30)) * 100);
        }
    }

    /** Точка на окружности: угол k*30 градусов, радиус rr; результат в pt[0..1]. */
    private final int[] pt = new int[2];

    private int[] at(int x, int y, int k, int rr) {
        k = (k % 12 + 12) % 12;
        pt[0] = x + CS[k] * rr / 100;
        pt[1] = y - SN[k] * rr / 100;
        return pt;
    }

    /** Лепесток-треугольник: кончик под углом ai*30 на радиусе rr, основание - на +-30 градусов, радиус base. */
    private void petal(Graphics g, int x, int y, int ai, int rr, int base) {
        int[] q = at(x, y, ai, rr);
        int tx = q[0], ty = q[1];
        q = at(x, y, ai - 1, base);
        int ax = q[0], ay = q[1];
        q = at(x, y, ai + 1, base);
        g.fillTriangle(tx, ty, ax, ay, q[0], q[1]);
    }

    /** Жар-цвет: шесть огненных лепестков-язычков, между ними жёлтые, в середине - светлая серёдка. */
    private void flower(Graphics g, int x, int y, int r) {
        if (r >= 6) {
            g.setColor(0x4A1A24);
            g.fillArc(x - r * 2, y - r * 2, r * 4, r * 4, 0, 360);
        }
        g.setColor(0xE83018);
        for (int k = 0; k < 6; k++) {
            petal(g, x, y, k * 2, r * 2, r);
        }
        g.setColor(0xF8A020);
        for (int k = 0; k < 6; k++) {
            petal(g, x, y, k * 2 + 1, r * 3 / 2, r * 2 / 3);
        }
        g.setColor(0xF8C030);
        g.fillArc(x - r * 2 / 3, y - r * 2 / 3, r * 4 / 3, r * 4 / 3, 0, 360);
        g.setColor(0xFFF8B0);
        g.fillArc(x - r / 3, y - r / 3, r * 2 / 3 + 1, r * 2 / 3 + 1, 0, 360);
    }

    /** Номер портрета говорящего (или -1): ищется, только когда сменился говорящий. */
    private int faceOf(String who) {
        if (who != faceWho) {
            faceWho = who;
            faceIdx = -1;
            for (int i = 0; who != null && i < FACES.length; i++) {
                if (FACES[i].equals(who)) {
                    faceIdx = i;
                }
            }
        }
        return faceIdx;
    }

    void drawTalk(Graphics g) {
        int bh = Engine.PAGE * lh + 8;
        int y = H - bh - 2;
        box(g, 2, y, W - 4, bh);
        if (e.who != null) {
            int fi = faceOf(e.who);
            int nx = 4;
            if (fi >= 0) {
                box(g, 3, y - 37, 36, 36);
                g.setColor(fi == 11 ? 0x301018 : 0x2C3C6C);
                g.fillRect(5, y - 35, 32, 32);
                g.drawImage(Art.face[fi], 5, y - 35, TL);
                nx = 41;
            }
            Image nm = Txt.image(e.who, B, C_GOLD);
            int w = nm.getWidth() + 10;
            box(g, nx, y - lh - 3, w, lh + 4);
            g.drawImage(nm, nx + 5, y - lh - 1, TL);
        }
        for (int i = 0; i < Engine.PAGE; i++) {
            int li = e.page * Engine.PAGE + i;
            if (li < e.nLines) {
                text(g, e.lines[li], 7, y + 4 + i * lh, C_TEXT);
            }
        }
        if (e.mode == Engine.M_ASK) {
            String[] o = e.askOpt;
            int w = Math.max(Txt.image(o[0], P, C_TEXT).getWidth(), Txt.image(o[1], P, C_TEXT).getWidth()) + 22;
            int bx = W - w - 4, by = y - 2 * lh - 10;
            box(g, bx, by, w, 2 * lh + 8);
            for (int i = 0; i < 2; i++) {
                if (e.cur == i) {
                    selRow(g, bx + 3, by + 4 + i * lh, w - 6);
                }
                text(g, o[i], bx + 14, by + 4 + i * lh, e.cur == i ? C_GOLD : C_TEXT);
            }
            arrow(g, bx + 6, by + 4 + e.cur * lh + (lh - 7) / 2, C_GOLD);
        } else if ((e.tick / 6) % 2 == 0) {
            g.setColor(C_GOLD);
            int ax = W - 12, ay = H - 10;
            g.fillTriangle(ax, ay, ax + 6, ay, ax + 3, ay + 4);
        }
    }

    void drawMenu(Graphics g) {
        int w = MENU_W, x = W - w - 2, n = Engine.MENU.length;
        box(g, x, 2, w, n * lh + 8);
        for (int i = 0; i < n; i++) {
            if (i == e.cur) {
                selRow(g, x + 3, 6 + i * lh, w - 6);
            }
            text(g, Engine.MENU[i], x + 12, 6 + i * lh, i == e.cur ? C_GOLD : C_TEXT);
            if (i == Engine.MENU_ECO) {
                // флажок: пустой - выключена, с зелёной серединой - включена
                int bx = x + w - 13, by = 6 + i * lh + (lh - 7) / 2;
                g.setColor(C_EDGE);
                g.drawRect(bx, by, 6, 6);
                if (e.eco) {
                    g.setColor(0x60D060);
                    g.fillRect(bx + 2, by + 2, 3, 3);
                }
            }
        }
        arrow(g, x + 5, 6 + e.cur * lh + (lh - 7) / 2, C_GOLD);
        // место, монеты, сложность и круг
        Party p = e.p;
        int by = H - 3 * lh - 10;
        box(g, 2, by, 86, 3 * lh + 8);
        text(g, World.NAME[p.map], 7, by + 4, C_DIM);
        Txt.num(g, "Монеты: ", p.gold, null, 7, by + 4 + lh, P, C_GOLD, L);
        int w2 = Txt.draw(g, Data.DIFF_NAME[p.diff], 7, by + 4 + 2 * lh, P, C_TEXT, L);
        if (p.ngp > 0) {
            Txt.num(g, ", круг ", p.ngp + 1, null, 7 + w2, by + 4 + 2 * lh, P, C_TEXT, L);
        }
    }

    // ---------- Герои ----------
    void drawStatus(Graphics g) {
        Party p = e.p;
        int h = e.sel;
        g.setColor(C_BOX);
        g.fillRect(0, 0, W, H);
        box(g, 0, 0, W, H);
        g.setColor(0x283460);
        g.fillRect(4, 4, 36, 36);
        g.setColor(0x34447A);
        g.fillRect(4, 4, 36, 12);
        g.drawImage(Art.face[h], 6, 6, TL);
        bold(g, Data.HERO[h], 44, 4, C_GOLD);
        int w = Txt.draw(g, Data.ROLE[h], 44, 4 + lh, P, C_TEXT, L);
        Txt.num(g, ", ур. ", p.lv[h], null, 44 + w, 4 + lh, P, C_TEXT, L);
        if (p.size() > 1) {
            Txt.num(g, "<  ", count(h) + 1, null, 44, 4 + 2 * lh, P, C_DIM, L);
            Txt.num(g, "/", p.size(), "  >", 44 + Txt.width("<  0", P), 4 + 2 * lh, P, C_DIM, L);
        }
        int y = 42;
        text(g, "Жизнь", 5, y, C_DIM);
        frac(g, p.hp[h], p.maxHp(h), W - 5, y, C_TEXT);
        bar(g, 5, y + lh, W - 10, 3, p.hp[h], p.maxHp(h), 0);
        y += lh + 4;
        text(g, "Дух", 5, y, C_DIM);
        frac(g, p.mp[h], p.maxMp(h), W - 5, y, C_TEXT);
        bar(g, 5, y + lh, W - 10, 3, p.mp[h], p.maxMp(h), 0x4890F0);
        y += lh + 5;
        int x = 5 + Txt.num(g, "Атк ", p.atk(h), null, 5, y, P, C_TEXT, L);
        x += Txt.num(g, "  Защ ", p.def(h), null, x, y, P, C_TEXT, L);
        Txt.num(g, "  Лов ", p.agi(h), null, x, y, P, C_TEXT, L);
        y += lh;
        int need = p.lv[h] >= Data.MAX_LV ? 0 : Data.xpFor(p.lv[h] + 1) - p.xp[h];
        x = 5 + Txt.num(g, "Опыт ", p.xp[h], null, 5, y, P, C_TEXT, L);
        if (need > 0) {
            Txt.num(g, ", ещё ", need, null, x, y, P, C_TEXT, L);
        }
        y += lh;
        text(g, Data.WPN[h][p.wpn[h]], 5, y, C_GOLD);
        y += lh;
        text(g, Data.ARM[p.arm[h]], 5, y, C_GOLD);
        if (p.charm == h) {
            g.drawImage(Art.icon[Art.I_CHARM], W - 12, y + (lh - 5) / 2, TL);
            right(g, "оберег", W - 14, y, 0xF0A0D0);
        }
        y += lh;
        int key = h * 100 + p.lv[h];
        if (key != skillKey) {
            StringBuffer sb = new StringBuffer();
            for (int s = 0; s < Data.SK_NAME.length; s++) {
                if (p.knows(h, s)) {
                    sb.append(sb.length() > 0 ? ", " : "").append(Data.SK_NAME[s]);
                }
            }
            skillStr = sb.toString();
            skillKey = key;
        }
        int n = wSk.of(e, skillStr, W - 10);
        for (int i = 0; i < n && y + lh <= H - 2; i++) {
            text(g, wSk.line[i], 5, y, C_GREEN);
            y += lh;
        }
    }

    /** «a/b» по правому краю x. */
    private void frac(Graphics g, int a, int b, int x, int y, int c) {
        x -= Txt.num(g, "/", b, null, x, y, P, c, R);
        Txt.num(g, null, a, null, x, y, P, c, R);
    }

    private int count(int h) {
        int c = 0;
        for (int i = 0; i < h; i++) {
            if (e.p.has[i]) {
                c++;
            }
        }
        return c;
    }

    private void header(Graphics g, String title) {
        g.setColor(C_BOX);
        g.fillRect(0, 0, W, H);
        box(g, 0, 0, W, lh + 6);
        bold(g, title, 5, 3, C_GOLD);
    }

    void drawItems(Graphics g) {
        Party p = e.p;
        header(g, "Предметы");
        Txt.num(g, null, p.gold, " мон.", W - 5, 3, P, C_GOLD, R);
        int n = e.itemCount();
        int y0 = lh + 9;
        box(g, 0, y0 - 2, W, H - y0 + 2);
        if (n == 0) {
            text(g, "Сумка пуста.", 8, y0 + 4, C_DIM);
            return;
        }
        int rows = (H - y0 - lh - 12) / lh;
        int sel = Math.min(e.sel, n - 1);
        int top = Math.max(0, Math.min(sel - rows + 1, n - rows));
        top = Math.max(0, Math.min(top, sel));
        for (int r = 0; r < rows && top + r < n; r++) {
            int i = top + r, it = e.shop[i], y = y0 + 3 + r * lh;
            if (i == sel) {
                selRow(g, 3, y, W - 6);
                arrow(g, 5, y + (lh - 7) / 2, C_GOLD);
            }
            boolean use = it <= Data.IT_WATER || it == Data.IT_CHARM;
            text(g, Data.IT_NAME[it], 12, y, use ? C_TEXT : C_DIM);
            Txt.num(g, "x", p.items[it], null, W - 6, y, P, C_TEXT, R);
        }
        g.setColor(C_EDGE2);
        g.drawLine(3, H - lh - 7, W - 4, H - lh - 7);
        int it = e.shop[sel];
        if (it == Data.IT_CHARM && p.charm >= 0) {
            text(g, "Носит:", 6, H - lh - 4, C_GREEN);
            right(g, Data.HERO[p.charm], W - 6, H - lh - 4, 0xF0A0D0);
        } else {
            text(g, Data.IT_INFO[it], 6, H - lh - 4, C_GREEN);
        }
        if (e.sub == 1) {
            partyPick(g, e.hc);
        }
    }

    /** Окошко выбора героя: имя, жизнь, дух. */
    private void partyPick(Graphics g, int c) {
        Party p = e.p;
        int w = 112, x = (W - w) / 2, hgt = p.size() * lh + 8, y = (H - hgt) / 2;
        box(g, x, y, w, hgt);
        int r = 0;
        for (int h = 0; h < 3; h++) {
            if (!p.has[h]) {
                continue;
            }
            int yy = y + 4 + r * lh;
            if (h == c) {
                selRow(g, x + 3, yy, w - 6);
                arrow(g, x + 5, yy + (lh - 7) / 2, C_GOLD);
            }
            text(g, Data.HERO[h], x + 12, yy, p.hp[h] > 0 ? C_TEXT : 0xE05050);
            if (p.charm == h) {
                g.drawImage(Art.icon[Art.I_CHARM], x + 50, yy + (lh - 5) / 2, TL);
            }
            Txt.num(g, null, p.hp[h], null, x + w - 30, yy, P, p.hp[h] * 4 < p.maxHp(h) ? C_RED : C_TEXT, R);
            Txt.num(g, null, p.mp[h], null, x + w - 6, yy, P, C_MP, R);
            r++;
        }
    }

    void drawPages(Graphics g, String title, String[] pages, int pg, String foot) {
        pg = Math.max(0, Math.min(pg, pages.length - 1));
        header(g, title);
        frac(g, pg + 1, pages.length, W - 5, 3, C_GOLD);
        int n = wPage.of(e, pages[pg], W - 12);
        for (int i = 0; i < n; i++) {
            text(g, wPage.line[i], 6, lh + 12 + i * lh, C_TEXT);
        }
        text(g, foot, 6, H - lh - 4, C_DIM);
    }

    void drawShop(Graphics g) {
        Party p = e.p;
        header(g, "Лавка Марфы");
        Txt.num(g, null, p.gold, " мон.", W - 5, 3, P, C_GOLD, R);
        int ty = lh + 8, tw = W / 3;
        int act = e.sub == 0 ? e.cur : e.sub - 1;
        for (int i = 0; i < 3; i++) {
            if (i == act) {
                g.setColor(e.sub == 0 ? C_SEL : 0x2A3050);
                g.fillRect(i * tw + 1, ty, tw - 2, lh + 2);
            }
            Txt.draw(g, TABS[i], i * tw + tw / 2, ty + 1, P, i == act ? C_GOLD : C_DIM, C);
        }
        int y0 = ty + lh + 4;
        box(g, 0, y0, W, H - y0);
        if (e.sub == 0) {
            int n = wPage.of(e, SHOP_HELLO, W - 12);
            for (int i = 0; i < n; i++) {
                text(g, wPage.line[i], 6, y0 + 5 + i * lh, C_TEXT);
            }
            return;
        }
        e.fillShop();
        if (e.shopN == 0) {
            text(g, "Продать нечего.", 8, y0 + 5, C_DIM);
            return;
        }
        int rows = (H - y0 - lh - 12) / lh;
        int cur = e.cur;
        int top = Math.max(0, Math.min(cur - rows / 2, e.shopN - rows));
        for (int r = 0; r < rows && top + r < e.shopN; r++) {
            int i = top + r, c = e.shop[i], y = y0 + 4 + r * lh;
            if (i == cur) {
                selRow(g, 3, y, W - 6);
                arrow(g, 5, y + (lh - 7) / 2, C_GOLD);
            }
            int price = e.shopPrice(c);
            boolean ok = e.sub == 2 || price <= p.gold;
            text(g, e.shopName(c), 12, y, ok ? C_TEXT : C_DIM);
            int pw = Txt.num(g, null, price, null, W - 6, y, P, ok ? C_GOLD : C_DIM, R);
            if (c >= 100) {
                right(g, Data.HERO[c % 100], W - 10 - pw, y, C_DIM);
            }
        }
        g.setColor(C_EDGE2);
        g.drawLine(3, H - lh - 7, W - 4, H - lh - 7);
        int c = e.shop[cur];
        int key = (e.sub * 1000 + c) * 64 + (c >= 200 ? p.arm[c - 200] : c >= 100 ? p.wpn[c - 100] : p.items[c]);
        if (key != shopKey) {
            shopInfo = e.shopInfo(c);
            shopKey = key;
        }
        text(g, shopInfo, 6, H - lh - 4, C_GREEN);
    }

    // ---------- Бой ----------
    private static final String[] CMD = {"Атака", "Умение", "Предмет", "Защита", "Бежать"};

    /** Время анимации текущего действия в полукадрах (30 мс). */
    private int at() {
        return e.btWait * 2 + sub;
    }

    void drawBattle(Graphics g) {
        Battle b = e.bt;
        Party p = e.p;
        int stripH = 2 * lh + 6;
        int boxH = 4 * lh + 8;
        int fy = stripH, fh = H - boxH - stripH;
        int t = at();
        boolean choose = b.state == Battle.CHOOSE;
        boolean resPage = b.state == Battle.WIN && e.resI >= 0;
        if (resPage) {
            t = 99;
        }
        boolean anim = !choose && !resPage;
        // встряска поля при ударе по всем
        int shake = anim && (b.anim == Battle.A_EALL || b.anim == Battle.A_BURST || b.anim == Battle.A_COLD) && t < 8
            ? ((t & 2) == 0 ? 2 : -2) : 0;
        boolean boss = b.n == 1 && b.et[0] == Data.BOSS;
        int kind = boss ? 3 : b.cave ? 1 : (b.n == 3 && b.et[0] == Data.BOLSHUHA) ? 2 : 0;
        g.setClip(0, fy, W, fh);
        g.drawImage(Art.battleBg(kind, fh), shake, fy, TL);
        // враги
        int n = b.n;
        int slot = W / n;
        int cur = choose && b.ui == Battle.U_ENEMY ? b.cur : -1;
        for (int i = 0; i < n; i++) {
            Image im = Art.enemy[b.et[i]];
            int iw = im.getWidth(), ih = im.getHeight();
            int cx = slot * i + slot / 2 + shake;
            int iy = fy + fh - 10 - ih;
            int k = b.fxk[3 + i];
            int dx = 0, dy = 0;
            if (choose && b.ehp[i] > 0) {
                dy = ((e.tick >> 2) + i) & 1; // дыхание
            }
            if (anim && b.animSrc == 3 + i && t < 6) {
                dy += t < 3 ? t * 2 : (6 - t) * 2; // выпад вперёд
            }
            if (anim && k == Battle.FX_DMG && t < 8 && b.ehp[i] > 0) {
                dx = (t & 2) == 0 ? 2 : -2; // дрожь от удара
            }
            if (b.ehp[i] > 0) {
                g.drawImage(im, cx - iw / 2 + dx, iy + dy, TL);
            } else if (anim && k == Battle.FX_DMG && t < 12) {
                // повержен: уходит в землю
                int vis = ih * (12 - t) / 12;
                g.setClip(0, fy, W, iy + ih - fy);
                g.drawImage(im, cx - iw / 2, iy + ih - vis, TL);
                g.setClip(0, fy, W, fh);
            } else if (anim && k == Battle.FX_FLED && t < 12) {
                g.drawImage(im, cx - iw / 2 + t * 6, iy, TL); // удирает вправо
            }
            if (b.ehp[i] > 0) {
                if (b.et[i] == Data.BOSS) {
                    // глаз Лиха тлеет
                    g.setColor((e.tick & 4) == 0 ? 0xF83010 : 0xC01808);
                    g.fillRect(cx - iw / 2 + 21 + dx, iy + dy + 15, 6, 3);
                }
                if (b.esleep[i] > 0) {
                    int zy = iy - 6 - ((e.tick >> 1) & 3);
                    g.drawImage(Art.icon[Art.I_SLEEP], cx + 6, zy, TL);
                    g.drawImage(Art.icon[Art.I_SLEEP], cx + 11, zy - 4, TL);
                }
                if (b.emark[i] > 0) {
                    g.setColor(0xF05040);
                    g.drawArc(cx - 9, iy + ih / 2 - 9 + dy, 18, 18, 0, 360);
                    g.drawLine(cx, iy + ih / 2 - 12 + dy, cx, iy + ih / 2 - 6 + dy);
                    g.drawLine(cx - 12, iy + ih / 2 + dy, cx - 6, iy + ih / 2 + dy);
                }
            }
            if (i == cur) {
                g.setColor(C_GOLD);
                int ay = iy - 8 + ((e.tick / 3) % 2);
                g.fillTriangle(cx - 4, ay, cx + 4, ay, cx, ay + 5);
            }
        }
        if (anim) {
            effect(g, b, t, fy, fh, slot, stripH);
            for (int i = 0; i < n; i++) {
                int k = b.fxk[3 + i];
                if (k != 0) {
                    Image im = Art.enemy[b.et[i]];
                    int cx = slot * i + slot / 2;
                    int iy = fy + fh - 10 - im.getHeight();
                    fx(g, k, b.fxv[3 + i], cx, Math.max(fy + 1, iy - lh - 2 - Math.min(t, 12) / 2));
                }
            }
        }
        g.setClip(0, 0, W, H);
        // отряд
        g.setColor(C_BOX);
        g.fillRect(0, 0, W, stripH);
        int cw = W / 3;
        for (int h = 0; h < 3; h++) {
            int x = h * cw;
            if (!p.has[h]) {
                continue;
            }
            boolean act = choose && b.actor == h;
            boolean pick = choose && b.ui == Battle.U_ALLY && b.cur == h;
            if (act || pick) {
                g.setColor(pick ? 0x6A4A20 : C_SEL);
                g.fillRect(x + 1, 1, cw - 2, stripH - 2);
            }
            int k = b.fxk[h];
            int jx = 0;
            if (anim && k == Battle.FX_DMG && t < 8) {
                g.setColor((t & 2) == 0 ? 0xA02020 : 0x702030);
                g.fillRect(x + 1, 1, cw - 2, stripH - 2);
                jx = (t & 2) == 0 ? 1 : -1;
            }
            if (anim && b.anim == Battle.A_COLD && t < 10) {
                g.setColor(0x305078);
                g.fillRect(x + 1, 1, cw - 2, stripH - 2);
            }
            int nc = p.hp[h] == 0 ? 0xE05050 : C_TEXT;
            Txt.draw(g, Data.HERO[h], x + 3 + jx, 2, act ? B : P, act ? C_GOLD : nc, L);
            int hc = p.hp[h] * 4 < p.maxHp(h) ? C_RED : C_TEXT;
            Txt.num(g, null, p.hp[h], null, x + 3 + jx, 2 + lh, P, hc, L);
            Txt.num(g, null, p.mp[h], null, x + cw - 3 + jx, 2 + lh, P, C_MP, R);
            bar(g, x + 3, stripH - 4, cw - 6, 2, p.hp[h], p.maxHp(h), 0);
            bar(g, x + 3, stripH - 2, cw - 6, 1, p.mp[h], p.maxMp(h), 0x4890F0);
        }
        g.setColor(C_EDGE2);
        g.drawLine(0, stripH - 1, W, stripH - 1);
        // значки состояний - под полосой, у левого края колонки героя
        for (int h = 0; h < 3; h++) {
            if (p.alive(h)) {
                int ix = h * cw + 2;
                ix = icon(g, b.hsleep[h] > 0, Art.I_SLEEP, ix, stripH + 1);
                ix = icon(g, b.hpois[h], Art.I_POIS, ix, stripH + 1);
                ix = icon(g, b.hroot[h] > 0, Art.I_ROOT, ix, stripH + 1);
                ix = icon(g, b.hbuff[h] > 0, Art.I_BUFF, ix, stripH + 1);
                ix = icon(g, h == 0 && b.guard, Art.I_GUARD, ix, stripH + 1);
                icon(g, p.charm == h, Art.I_CHARM, ix, stripH + 1);
            }
        }
        if (anim) {
            for (int h = 0; h < 3; h++) {
                int k = b.fxk[h];
                if (k != 0 && p.has[h]) {
                    fx(g, k == Battle.FX_DMG ? -1 : k, b.fxv[h], h * cw + cw / 2, stripH + 2 + Math.min(t, 8) / 2);
                }
            }
        }
        // нижнее окно
        int by = H - boxH;
        box(g, 0, by, W, boxH);
        int ty = by + 4;
        if (choose) {
            drawOrders(g, b, ty);
        } else {
            String s = b.state == Battle.WIN && e.resI >= 0 && e.resI < b.resN ? b.res[e.resI] : b.msg;
            int ln = wMsg.of(e, s, W - 12);
            for (int i = 0; i < ln && i < 4; i++) {
                text(g, wMsg.line[i], 6, ty + i * lh, C_TEXT);
            }
        }
    }

    /** Значок состояния на тёмной плашке, если on; возвращает x следующего. */
    private int icon(Graphics g, boolean on, int i, int x, int y) {
        if (!on) {
            return x;
        }
        g.setColor(0x101020);
        g.fillRect(x, y, 7, 7);
        g.drawImage(Art.icon[i], x + 1, y + 1, TL);
        return x + 8;
    }

    /** Анимация действия поверх поля: удары, выстрелы, лечение, сон, метка... t - полукадры. */
    private void effect(Graphics g, Battle b, int t, int fy, int fh, int slot, int stripH) {
        int a = b.anim;
        int tg = b.animTgt;
        int cw = W / 3;
        int ex = 0, ey = 0;
        if (tg >= 3) {
            Image im = Art.enemy[b.et[tg - 3]];
            ex = slot * (tg - 3) + slot / 2;
            ey = fy + fh - 10 - im.getHeight() / 2;
        }
        int src = b.animSrc;
        int sx = src >= 0 && src < 3 ? src * cw + cw / 2 : ex;
        if (a == Battle.A_HIT && tg >= 3 && t < 6) {
            g.setColor(0xFFFFFF);
            int o = t * 3;
            g.drawLine(ex - 12 + o, ey - 10, ex - 2 + o, ey + 10);
            g.drawLine(ex - 9 + o, ey - 10, ex + 1 + o, ey + 10);
            g.setColor(0xF8E080);
            g.drawLine(ex - 6 + o, ey - 10, ex + 4 + o, ey + 10);
        } else if (a == Battle.A_SMASH && tg >= 3 && t < 10) {
            int r = 4 + t * 2;
            g.setColor(t < 3 ? 0xFFFFFF : 0xF8D040);
            for (int k = 0; k < 12; k += 2) {
                int[] q = at(ex, ey, k, r);
                g.drawLine(ex + (q[0] - ex) / 3, ey + (q[1] - ey) / 3, q[0], q[1]);
            }
            if (t < 3) {
                g.fillArc(ex - 5, ey - 5, 10, 10, 0, 360);
            }
        } else if ((a == Battle.A_SHOT || a == Battle.A_MARK) && tg >= 3) {
            if (t < 6) {
                int x = sx + (ex - sx) * t / 6, y = stripH + (ey - stripH) * t / 6;
                int x2 = sx + (ex - sx) * (t + 1) / 6, y2 = stripH + (ey - stripH) * (t + 1) / 6;
                g.setColor(0xD8C8A0);
                g.drawLine(x, y, x2, y2);
                g.setColor(a == Battle.A_MARK ? 0xF05040 : 0xFFFFFF);
                g.fillRect(x2 - 1, y2 - 1, 3, 3);
            } else if (t < 12) {
                if (a == Battle.A_MARK) {
                    int r = 22 - (t - 6) * 2;
                    g.setColor(0xF05040);
                    g.drawArc(ex - r, ey - r, r * 2, r * 2, 0, 360);
                } else {
                    g.setColor(0xF8E080);
                    int r = (t - 6) * 2;
                    g.drawLine(ex - r, ey - r, ex - r / 2, ey - r / 2);
                    g.drawLine(ex + r, ey - r, ex + r / 2, ey - r / 2);
                    g.drawLine(ex - r, ey + r, ex - r / 2, ey + r / 2);
                    g.drawLine(ex + r, ey + r, ex + r / 2, ey + r / 2);
                }
            }
        } else if (a == Battle.A_SWEEP && t < 10) {
            int x = t * 16 - 20, y = fy + fh - 34;
            g.setColor(0xFFFFFF);
            g.fillRect(x, y, 24, 2);
            g.setColor(0xA0C0F0);
            g.fillRect(x - 16, y + 2, 32, 1);
            g.fillRect(x - 8, y - 1, 20, 1);
        } else if (a == Battle.A_RAIN && t < 12) {
            g.setColor(0xE8D8B0);
            for (int i = 0; i < b.n; i++) {
                int cx = slot * i + slot / 2;
                for (int k = 0; k < 3; k++) {
                    int yy = fy + t * 5 - k * 9 - 4;
                    int xx = cx - 8 + k * 8;
                    if (yy > fy && yy < fy + fh - 12) {
                        g.drawLine(xx, yy, xx, yy + 6);
                        g.fillRect(xx - 1, yy + 6, 3, 1);
                    }
                }
            }
        } else if (a == Battle.A_SLEEP && t < 12) {
            for (int i = 0; i < b.n; i++) {
                if (b.fxk[3 + i] == Battle.FX_SLEEP) {
                    int cx = slot * i + slot / 2;
                    int yy = fy + fh - 30 - t * 2;
                    g.drawImage(Art.icon[Art.I_SLEEP], cx - 8 + (t & 3), yy, TL);
                    g.drawImage(Art.icon[Art.I_SLEEP], cx + 4 - (t & 3), yy - 8, TL);
                }
            }
        } else if (a == Battle.A_EYE && t < 10) {
            g.setColor(0xD02020);
            int r = 6 + t * 5;
            int cx = src >= 3 ? slot * (src - 3) + slot / 2 : W / 2;
            g.drawArc(cx - r, fy + fh / 2 - r, r * 2, r * 2, 0, 360);
            g.setColor(0x801020);
            g.drawArc(cx - r + 4, fy + fh / 2 - r + 4, r * 2 - 8, r * 2 - 8, 0, 360);
        } else if (a == Battle.A_BURST && t < 10) {
            int cx = src >= 3 ? slot * (src - 3) + slot / 2 : W / 2;
            int cy = fy + fh - 24;
            int r = 4 + t * 4;
            g.setColor(0xF08020);
            g.fillArc(cx - r, cy - r, r * 2, r * 2, 0, 360);
            g.setColor(0xF8E060);
            g.fillArc(cx - r / 2, cy - r / 2, r, r, 0, 360);
        } else if (a == Battle.A_COLD && t < 14) {
            g.setColor(0xE0F0FF);
            for (int k = 0; k < 14; k++) {
                int x = (k * 37 + t * 3) & 127;
                int y = fy + ((k * 23 + t * 6) % fh);
                g.fillRect(x, y, 2, 2);
            }
        }
        // на героях: лечение, наговор, заслон, предмет
        if ((a == Battle.A_HEAL || a == Battle.A_ITEM || a == Battle.A_BUFF) && t < 14) {
            int col = a == Battle.A_BUFF ? 0xF8D850 : 0x70F070;
            g.setColor(col);
            for (int h = 0; h < 3; h++) {
                if (tg == h || tg < 0 && a == Battle.A_HEAL && e.p.alive(h)) {
                    int x = h * cw + cw / 2;
                    for (int k = 0; k < 3; k++) {
                        int yy = fy + 14 - ((t * 2 + k * 6) % 16);
                        int xx = x - 10 + k * 10;
                        g.fillRect(xx - 1, yy, 3, 1);
                        g.fillRect(xx, yy - 1, 1, 3);
                    }
                }
            }
        } else if (a == Battle.A_GUARD && t < 12) {
            g.setColor((t & 2) == 0 ? 0xC0C8D8 : 0x7080A0);
            g.drawRect(1, fy, cw * 3 - 3, 3);
            g.drawImage(Art.icon[Art.I_GUARD], cw / 2 - 2, fy + 4, TL);
        }
    }

    /** Всплывающее число или слово над целью (k = -1 - урон по герою). Без строк в кадре. */
    private void fx(Graphics g, int k, int v, int cx, int y) {
        int st = B | Txt.SHADOW;
        if (k == Battle.FX_DMG) {
            Txt.num(g, null, v, null, cx, y, st, 0xFFE040, C);
        } else if (k < 0) {
            Txt.num(g, "-", v, null, cx, y, st, 0xFF7060, C);
        } else if (k == Battle.FX_HEAL) {
            Txt.num(g, "+", v, null, cx, y, st, 0x70F070, C);
        } else if (k == Battle.FX_MP) {
            Txt.num(g, "+", v, null, cx, y, st, C_MP, C);
        } else if (k == Battle.FX_MISS) {
            Txt.draw(g, "мимо", cx, y, st, 0xD0D0D0, C);
        } else if (k == Battle.FX_SLEEP) {
            Txt.draw(g, "сон", cx, y, st, 0xB0C8FF, C);
        } else if (k == Battle.FX_ROOT) {
            Txt.draw(g, "корни", cx, y, st, 0xD09050, C);
        } else if (k == Battle.FX_STEAL) {
            Txt.num(g, "-", v, " мон.", cx, y, st, C_GOLD, C);
        } else if (k == Battle.FX_FLED) {
            Txt.draw(g, "удрала!", cx, y, st, C_GOLD, C);
        } else if (k == Battle.FX_BUFF) {
            Txt.draw(g, "сила!", cx, y, st, C_GOLD, C);
        } else if (k == Battle.FX_MARK) {
            Txt.draw(g, "метка", cx, y, st, 0xF07060, C);
        } else if (k == Battle.FX_GUARD) {
            Txt.draw(g, "заслон", cx, y, st, 0xC0C8D8, C);
        } else {
            Txt.num(g, "яд ", v, null, cx, y, st, 0x90E070, C);
        }
    }

    private void drawOrders(Graphics g, Battle b, int ty) {
        Party p = e.p;
        int a = b.actor;
        if (b.ui == Battle.U_MAIN) {
            Txt.draw(g, Data.HERO[a], 6, ty, B, C_GOLD, L);
            if (b.tip != null) {
                right(g, b.tip, W - 6, ty, 0xF08080);
            }
            for (int i = 0; i < 5; i++) {
                int x = i < 3 ? 14 : 72, y = ty + lh * (1 + i % 3);
                boolean dis = i == Battle.C_RUN && !b.canRun;
                if (i == b.cur) {
                    selRow(g, x - 10, y, 54);
                    arrow(g, x - 8, y + (lh - 7) / 2, C_GOLD);
                }
                text(g, CMD[i], x, y, dis ? C_DIM : i == b.cur ? C_GOLD : C_TEXT);
            }
        } else if (b.ui == Battle.U_SKILL || b.ui == Battle.U_ITEM) {
            boolean sk = b.ui == Battle.U_SKILL;
            // сверху - что делает выбранное (дух героя виден в полосе отряда)
            if (b.tip != null) {
                text(g, b.tip, 6, ty, 0xF08080);
            } else {
                int v = b.list[Math.min(b.cur, b.listN - 1)];
                text(g, sk ? Data.SK_INFO[v] : Data.IT_INFO[v], 6, ty, C_GREEN);
            }
            int top = Math.max(0, Math.min(b.cur - 1, b.listN - 3));
            for (int r = 0; r < 3 && top + r < b.listN; r++) {
                int i = top + r, v = b.list[i], y = ty + lh * (1 + r);
                if (i == b.cur) {
                    selRow(g, 3, y, W - 6);
                    arrow(g, 5, y + (lh - 7) / 2, C_GOLD);
                }
                boolean ok = !sk || p.mp[a] >= Data.SK_MP[v];
                text(g, sk ? Data.SK_NAME[v] : Data.IT_NAME[v], 12, y, ok ? C_TEXT : C_DIM);
                if (sk) {
                    Txt.num(g, null, Data.SK_MP[v], null, W - 6, y, P, C_MP, R);
                } else {
                    Txt.num(g, "x", p.items[v], null, W - 6, y, P, C_TEXT, R);
                }
            }
        } else if (b.ui == Battle.U_ENEMY) {
            int i = b.cur;
            bold(g, "Цель:", 6, ty, C_GOLD);
            frac(g, b.ehp[i], b.emax[i], W - 6, ty, C_TEXT);
            text(g, b.ename[i], 6, ty + lh, C_TEXT);
            bar(g, 6, ty + 2 * lh + 1, W - 12, 3, b.ehp[i], b.emax[i], 0xE04848);
            // подсказка о связке: что даст удар по этой цели
            String hint = b.esleep[i] > 0 ? "спит: удар +50%" : b.emark[i] > 0 ? "метка: +25%, без промаха"
                : focus(b, i) ? "связка: +20%" : "4/6 - другой, 5 - бить";
            text(g, hint, 6, ty + 3 * lh - 2, b.esleep[i] > 0 || b.emark[i] > 0 || focus(b, i) ? C_GREEN : C_DIM);
        } else {
            bold(g, "На кого?", 6, ty, C_GOLD);
            int h = b.cur;
            text(g, Data.HERO[h], 6, ty + lh, C_TEXT);
            frac(g, p.hp[h], p.maxHp(h), W - 6, ty + lh, C_TEXT);
            text(g, "4/6 - другой, 5 - да", 6, ty + 3 * lh - 2, C_DIM);
        }
    }

    /** Цель i уже выбрана для удара кем-то из героев раньше в этом раунде. */
    private boolean focus(Battle b, int i) {
        for (int h = 0; h < b.actor; h++) {
            if (e.p.alive(h) && b.tgt[h] == i && (b.cmd[h] == Battle.C_ATTACK || b.cmd[h] == Battle.C_SKILL
                && (Data.SK_KIND[b.arg[h]] == Data.SK_HIT || Data.SK_KIND[b.arg[h]] == Data.SK_PIERCE))) {
                return true;
            }
        }
        return false;
    }

    // ---------- Заставка, сложность, гибель, конец ----------
    private void sky(Graphics g, int top, int bot) {
        for (int y = 0; y < H; y += 8) {
            g.setColor(Art.mix(top, bot, y, H));
            g.fillRect(0, y, W, 8);
        }
    }

    private static final int[] STARS = {10, 12, 30, 40, 52, 8, 70, 30, 95, 14, 115, 44, 20, 60, 108, 70, 60, 22, 84, 52};

    /** Фон заставки (небо, звёзды, лес, надпись) - картинка, рисуется один раз. */
    private Image titleBg() {
        if (titleBg == null) {
            titleBg = Image.createImage(W, H);
            Graphics g = titleBg.getGraphics();
            sky(g, 0x080C28, 0x34203A);
            g.setColor(0x7080A0);
            for (int i = 0; i < STARS.length; i += 2) {
                g.fillRect(STARS[i], STARS[i + 1], 1, 1);
            }
            g.setColor(0x182418);
            for (int x = -4; x < W; x += 10) {
                g.fillTriangle(x, H - 34, x + 14, H - 34, x + 7, H - 58 - (x * 5 % 11));
            }
            g.setColor(0x101A14);
            for (int x = -8; x < W; x += 12) {
                g.fillTriangle(x, H - 28, x + 16, H - 28, x + 8, H - 52 - (x * 7 % 13));
            }
            g.fillRect(0, H - 28, W, 28);
            Txt.draw(g, "СКАЗ", W / 2, 12, Txt.BIG | Txt.SHADOW, C_GOLD, C);
            Txt.draw(g, "о Жар-цвете", W / 2, 12 + Txt.fl.getHeight(), P | Txt.SHADOW, 0xF0C080, C);
        }
        return titleBg;
    }

    void drawTitle(Graphics g) {
        g.drawImage(titleBg(), 0, 0, TL);
        g.setColor(0xF0F0D0);
        for (int i = 0; i < STARS.length; i += 2) {
            if ((e.tick / 4 + i) % 7 == 0) {
                g.fillRect(STARS[i] - 1, STARS[i + 1], 3, 1);
                g.fillRect(STARS[i], STARS[i + 1] - 1, 1, 3);
            }
        }
        int r = 12 + (e.tick / 5) % 2;
        flower(g, W / 2, 76, r);
        int n = e.titleN;
        int y = H - 6 - n * lh;
        for (int i = 0; i < n; i++) {
            boolean s = i == e.cur;
            if (s) {
                g.setColor(C_SEL);
                g.fillRect(20, y + i * lh, W - 40, lh);
            }
            Txt.draw(g, Engine.TITLE[e.titleOpt[i]], W / 2, y + i * lh, P | Txt.SHADOW, s ? C_GOLD : C_DIM, C);
        }
        if (e.saveBad) {
            Txt.draw(g, "Сохранение не читается", W / 2, y - lh - 2, P | Txt.SHADOW, 0xE08080, C);
        }
    }

    void drawDiff(Graphics g) {
        g.drawImage(titleBg(), 0, 0, TL);
        int y0 = 44;
        box(g, 6, y0, W - 12, H - y0 - 6);
        if (e.diffNgp) {
            Party l = Party.load(e.lastSave);
            Txt.num(g, "Новый круг: ", l == null ? 2 : l.ngp + 2, null, 12, y0 + 4, B, C_GOLD, L);
        } else {
            bold(g, "Сложность", 12, y0 + 4, C_GOLD);
        }
        int y = y0 + 6 + lh;
        for (int i = 0; i < 3; i++) {
            if (i == e.cur) {
                selRow(g, 9, y + i * lh, W - 18);
                arrow(g, 11, y + i * lh + (lh - 7) / 2, C_GOLD);
            }
            text(g, Data.DIFF_NAME[i], 20, y + i * lh, i == e.cur ? C_GOLD : C_TEXT);
        }
        y += 3 * lh + 4;
        g.setColor(C_EDGE2);
        g.drawLine(10, y - 2, W - 11, y - 2);
        int n = wInfo.of(e, Data.DIFF_INFO[Math.min(2, Math.max(0, e.cur))], W - 26);
        for (int i = 0; i < n; i++) {
            text(g, wInfo.line[i], 12, y + i * lh, C_GREEN);
        }
    }

    void drawOver(Graphics g) {
        sky(g, 0x000000, 0x400810);
        Txt.draw(g, "Отряд пал", W / 2, 40, Txt.BIG | Txt.SHADOW, 0xE04040, C);
        int n = wPage.of(e, OVER, W - 16);
        for (int i = 0; i < n; i++) {
            Txt.draw(g, wPage.line[i], W / 2, 70 + i * lh, P, C_TEXT, C);
        }
        Txt.draw(g, "5 - к сохранению", W / 2, H - lh - 8, P, C_DIM, C);
    }

    void drawEnd(Graphics g) {
        sky(g, 0x3A2A50, 0xF0A050);
        flower(g, W / 2, 26, 9 + (e.tick / 5) % 2);
        int pg = e.page;
        if (pg < Story.END.length) {
            int n = wPage.of(e, Story.END[pg], W - 16);
            box(g, 4, 52, W - 8, n * lh + 10);
            for (int i = 0; i < n; i++) {
                text(g, wPage.line[i], 9, 57 + i * lh, C_TEXT);
            }
            Txt.draw(g, "5 - дальше", W / 2, H - lh - 4, P, 0x302010, C);
            return;
        }
        Txt.draw(g, "Конец", W / 2, 46, Txt.BIG, 0x401808, C);
        Party p = e.p;
        box(g, 10, 72, W - 20, 5 * lh + 10);
        Txt.num(g, "Уровень Мирона: ", p.lv[0], null, 16, 77, P, C_TEXT, L);
        Txt.num(g, "Боёв: ", p.battles, null, 16, 77 + lh, P, C_TEXT, L);
        Txt.num(g, "Шагов: ", p.steps, null, 16, 77 + 2 * lh, P, C_TEXT, L);
        text(g, Data.DIFF_NAME[p.diff], 16, 77 + 3 * lh, C_GOLD);
        Txt.num(g, "Круг ", p.ngp + 1, null, W - 16, 77 + 3 * lh, P, C_GOLD, R);
        text(g, "Дальше - новый круг", 16, 77 + 4 * lh, C_GREEN);
        Txt.draw(g, "5 - на заставку", W / 2, H - lh - 4, P, 0x302010, C);
    }
}
