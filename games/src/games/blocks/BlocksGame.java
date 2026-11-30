package games.blocks;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

import games.GameHost;

/**
 * «Недра»: мир из блоков сбоку. Копать, собирать, делать вещи, строить.
 * Этот класс - только экран и клавиши: логика в Play, рисование мира в View,
 * генерация в Gen, свет в Light, сохранение в Codec.
 * Поток игры: шаг логики + перерисовка каждые ~60 мс. Клавиши и шаг синхронизированы по lock.
 */
public final class BlocksGame extends Canvas implements games.Game, games.Main.Init, Runnable {
    static final int S_LOAD = 0, S_GAME = 1, S_PAUSE = 2, S_CRAFT = 3, S_INV = 4, S_HELP = 5, S_NEW = 6,
            S_QUEST = 7, S_WIN = 8;
    static final int TICK_MS = 60;
    static final int TL = Graphics.TOP | Graphics.LEFT;

    static final String M_HINT = "Меню: правая софт";
    static final String M_LOCKED = "Откроется заданием";
    static final String M_OWNED = "Уже есть";
    static final String[] MENU = {"Продолжить", "Задания", "Крафт", "Вещи", "Помощь", "Новый мир", "Экономия: нет",
        "Сохранить и выйти"};
    /** Пункт «Экономия» в меню и его подпись во включённом виде. */
    static final int M_SAVER = 6;
    static final String SAVER_ON = "Экономия: да";
    /** Без нажатий столько шагов (~30 с) - и мелкая анимация замирает. */
    static final int IDLE_ANIM = 500;
    /** Шаг мелкой анимации (мерцание, звёзды, луч): раз в 3 шага логики, ~5,5 кадра в секунду. */
    static final int ANIM_TICKS = 3;

    /** Текст помощи: '|' - новый абзац, '#' в начале - заголовок. */
    static final String HELP =
        "НЕДРА - мир из блоков сбоку. Копай, собирай, делай вещи, строй. Цель - зажечь маяк.||"
        + "#КЛАВИШИ|"
        + "4 6 - идти|"
        + "2 - прыжок; лезть вверх|"
        + "8 - прицел вниз и назад; лезть вниз|"
        + "1 3 - прицел выше / ниже|"
        + "5 держать - копать, бить врага|"
        + "7 - поставить блок из слота|"
        + "* # - выбрать слот|"
        + "9 - крафт|"
        + "0 или левая софт - вещи|"
        + "правая софт - меню||"
        + "#ПРИЦЕЛ|"
        + "Жёлтая рамка - что копается. Серая - куда встанет блок. "
        + "Если рядом пусто, копается следующая клетка.||"
        + "#С ЧЕГО НАЧАТЬ|"
        + "Ствол рукой - доски - палки - деревянная кирка. "
        + "Она берёт камень и уголь. Уголь и палка - факелы.|"
        + "8 камней - печь. Поставь её: рядом с печью руда плавится в слитки, "
        + "песок в стекло, глина в кирпич.|"
        + "Медь и железо - каменной киркой, самоцветы и жаровик у дна - железной.||"
        + "#ЗАДАНИЯ|"
        + "В меню - список заданий. За каждое - вещи или новый рецепт: каска, нагрудник, "
        + "огнеупорный плащ, маяк. Снаряжение работает само, пока лежит в вещах.||"
        + "#ОПАСНОСТИ|"
        + "Ночью у поверхности бродят тени. Днём и у маяка они тают.|"
        + "Глубже 8 клеток в темноте выползают ползуны. Свет факела их сжигает - "
        + "освещай ходы.|"
        + "У самого дна - пласт жара. Полоска жара растёт, на пределе жжёт. "
        + "Плащ замедляет жар втрое. Наверху остываешь.|"
        + "Падение выше 4 клеток ранит. Гибель - возврат к входу и потеря половины руды.||"
        + "#МАЯК|"
        + "Из жар-камня, самоцветов, стекла и железа. Поставь под открытым небом - "
        + "это победа, а тени у маяка больше не появляются.||"
        + "Мир сохраняется при выходе.";

    private final Object lock = new Object();
    private GameHost host;
    private volatile boolean running;
    Thread thread;

    Play play;
    View view;
    int screen = S_LOAD;
    /** Удерживаемые клавиши и нажатые с прошлого шага (короткое нажатие не теряется). */
    int held, tapped;
    int menuSel, craftSel, craftTop, invSel, helpTop, questTop;
    private String[] helpLines;
    private boolean[] helpHead;
    private final int[] invIds = new int[Blocks.N];
    private int invN;
    private boolean saved;
    /** Победа уже показана (экран поздравления - один раз). */
    private boolean winSeen;
    /**
     * Экономия батареи: hidden - игра не на экране (поток спит в wait()); dirty - нужен кадр
     * (нажатие, показ, смена экрана); pending - в игре что-то видимо изменилось. Кадр
     * рисуется, только если dirty или pending.
     */
    private boolean hidden, dirty = true, pending;
    /** Отпечаток видимого состояния последнего кадра; шагов без нажатий; счётчик анимации. */
    private int lastStamp, idle, animTick;
    /** Для тестов и замеров: кадров запрошено, проходов цикла, раз поток уснул в wait(). */
    int frames, loops, waits;
    private final int fh = Txt.FH;

    public BlocksGame() {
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

    /** Подготовить игру без потока (загрузка уже сделана) - для тестов и для run(). */
    void setup(Play p) {
        if (view == null) {
            view = new View(new Art());
        }
        play = p;
        screen = S_GAME;
        saved = false;
        winSeen = p.won;
        dirty = true;
        idle = 0;
    }

    public void run() {
        if (play == null) {
            repaint();
            Play p = Codec.load();
            if (p == null) {
                p = new Play(Gen.make((int) System.currentTimeMillis()));
                p.say(M_HINT);
            }
            synchronized (lock) {
                setup(p);
            }
        }
        while (running) {
            long t0 = System.currentTimeMillis();
            // не на экране или в меню без нажатий - поток спит в wait(), пока его не разбудят
            // (showNotify, клавиша, stop): ни шагов, ни кадров, ни опроса по таймеру
            synchronized (lock) {
                while (running && (hidden || (screen != S_GAME && !dirty))) {
                    waits++;
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
            if (!running) {
                return;
            }
            loops++;
            step();
            if (takeFrame()) {
                repaint();
                serviceRepaints();
            }
            if (screen == S_GAME) {
                long dt = System.currentTimeMillis() - t0;
                try {
                    Thread.sleep(dt < TICK_MS - 10 ? TICK_MS - dt : 10);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /**
     * Нужен ли кадр сейчас (и снять отметку). В игре - только если видимое изменилось; при
     * «Экономии» - не чаще чем на каждом втором шаге (~8 кадров в секунду).
     */
    boolean takeFrame() {
        synchronized (lock) {
            if (!dirty && !pending) {
                return false;
            }
            if (!dirty && screen == S_GAME && play != null && play.saver && (play.time & 1) != 0) {
                return false;
            }
            dirty = false;
            pending = false;
            frames++;
            return true;
        }
    }

    /** Один шаг логики (в меню мир стоит). */
    void step() {
        synchronized (lock) {
            if (screen == S_GAME && play != null) {
                int keys = held | tapped;
                play.tick(keys);
                tapped = 0;
                saved = false;
                if (keys != 0) {
                    idle = 0;
                } else if (idle < IDLE_ANIM) {
                    idle++;
                }
                if (play.won && !winSeen) {
                    winSeen = true;
                    screen = S_WIN;
                    held = 0;
                    dirty = true;
                }
                // мелкая анимация: ~5,5 шага в секунду, пока недавно были нажатия и нет «Экономии»
                if (!play.saver && idle < IDLE_ANIM && ++animTick >= ANIM_TICKS) {
                    animTick = 0;
                    view.animStep++;
                }
                int st = view.stamp(play);
                if (st != lastStamp) {
                    lastStamp = st;
                    pending = true;
                }
            }
        }
    }

    protected void hideNotify() {
        synchronized (lock) {
            held = 0;
            hidden = true;
            if (screen == S_GAME) {
                screen = S_PAUSE;
                menuSel = 0;
            }
        }
    }

    protected void showNotify() {
        synchronized (lock) {
            hidden = false;
            dirty = true;
            lock.notifyAll();
        }
    }

    // ---------------------------------------------------------------- клавиши

    /** Клавиша → бит движения (0 - не движение). */
    private int bit(int k) {
        switch (k) {
            case -3: case KEY_NUM4: return Play.K_LEFT;
            case -4: case KEY_NUM6: return Play.K_RIGHT;
            case -1: case KEY_NUM2: return Play.K_UP;
            case -2: case KEY_NUM8: return Play.K_DOWN;
            case -5: case KEY_NUM5: return Play.K_ACT;
            default:
        }
        // другие телефоны: стрелки с иными кодами - через игровое действие
        if (k < -7) {
            try {
                switch (getGameAction(k)) {
                    case LEFT: return Play.K_LEFT;
                    case RIGHT: return Play.K_RIGHT;
                    case UP: return Play.K_UP;
                    case DOWN: return Play.K_DOWN;
                    case FIRE: return Play.K_ACT;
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
            if (play == null) {
                return;
            }
            int b = bit(k);
            dirty = true;
            idle = 0;
            lock.notifyAll();
            switch (screen) {
                case S_GAME:
                    held |= b;
                    tapped |= b;
                    gameKey(k, b);
                    break;
                case S_PAUSE:
                    exit = pauseKey(k, b);
                    break;
                case S_CRAFT:
                    craftKey(k, b);
                    break;
                case S_INV:
                    invKey(k, b);
                    break;
                case S_HELP:
                    helpKey(k, b);
                    break;
                case S_QUEST:
                    questKey(k, b);
                    break;
                case S_WIN:
                    if (b == Play.K_ACT || k == -6 || k == -7) {
                        screen = S_GAME;
                    }
                    break;
                case S_NEW:
                    if (b == Play.K_ACT) {
                        Codec.erase();
                        setup(new Play(Gen.make((int) System.currentTimeMillis())));
                    } else {
                        screen = S_PAUSE;
                    }
                    break;
                default:
            }
        }
        if (exit && host != null) {
            host.exitGame();
        }
    }

    protected void keyRepeated(int k) {
        synchronized (lock) {
            int b = bit(k);
            if (screen != S_GAME && screen != S_NEW && screen != S_WIN && (b == Play.K_UP || b == Play.K_DOWN
                    || ((b == Play.K_LEFT || b == Play.K_RIGHT) && screen == S_INV))) {
                keyPressed(k);
            }
        }
    }

    protected void keyReleased(int k) {
        synchronized (lock) {
            held &= ~bit(k);
        }
    }

    private void gameKey(int k, int b) {
        Play p = play;
        if (b == Play.K_DOWN && !p.p.onLadder) {
            p.toggleDown();
        }
        switch (k) {
            case KEY_NUM1: p.rotateAim(-1); break;
            case KEY_NUM3: p.rotateAim(1); break;
            case KEY_NUM7: p.place(); break;
            case KEY_STAR: p.selectNext(-1); break;
            case KEY_POUND: p.selectNext(1); break;
            case KEY_NUM9: openCraft(); break;
            case KEY_NUM0: case -6: openInv(); break;
            case -7:
                screen = S_PAUSE;
                menuSel = 0;
                held = 0;
                break;
            default:
        }
    }

    private boolean pauseKey(int k, int b) {
        if (b == Play.K_UP) {
            menuSel = (menuSel + MENU.length - 1) % MENU.length;
        } else if (b == Play.K_DOWN) {
            menuSel = (menuSel + 1) % MENU.length;
        } else if (k == -7) {
            screen = S_GAME;
        } else if (b == Play.K_ACT || k == -6) {
            switch (menuSel) {
                case 0: screen = S_GAME; break;
                case 1:
                    screen = S_QUEST;
                    questTop = -1;
                    break;
                case 2: openCraft(); break;
                case 3: openInv(); break;
                case 4:
                    screen = S_HELP;
                    helpTop = 0;
                    break;
                case 5: screen = S_NEW; break;
                case M_SAVER:
                    play.saver = !play.saver;
                    saved = false;
                    break;
                default:
                    Codec.save(play);
                    saved = true;
                    return true;
            }
        }
        return false;
    }

    void openCraft() {
        screen = S_CRAFT;
        held = 0;
    }

    void openInv() {
        screen = S_INV;
        held = 0;
        invSel = 0;
        // по умолчанию курсор на предмете выбранного слота
        listInv();
        for (int i = 0; i < invN; i++) {
            if (invIds[i] == play.hot[play.sel]) {
                invSel = i;
            }
        }
    }

    private void listInv() {
        invN = 0;
        for (int id = 1; id < Blocks.N; id++) {
            if (play.inv[id] > 0) {
                invIds[invN++] = id;
            }
        }
        if (invSel >= invN) {
            invSel = invN > 0 ? invN - 1 : 0;
        }
    }

    private void craftKey(int k, int b) {
        int n = Craft.R.length;
        if (b == Play.K_UP) {
            craftSel = (craftSel + n - 1) % n;
        } else if (b == Play.K_DOWN) {
            craftSel = (craftSel + 1) % n;
        } else if (b == Play.K_ACT) {
            int[] q = Craft.R[craftSel];
            if (Craft.make(play, craftSel)) {
                play.say("+" + q[1] + " " + Blocks.NAME[q[0]]);
            } else if (!Craft.open(play, craftSel)) {
                play.say(M_LOCKED);
            } else if (Craft.owned(play, craftSel)) {
                play.say(M_OWNED);
            } else if (!Craft.hasItems(play.inv, craftSel)) {
                play.say("Мало материалов");
            } else {
                play.say("Нужна печь рядом");
            }
        } else if (k == -7 || k == KEY_NUM9 || k == KEY_NUM0) {
            screen = S_GAME;
        }
    }

    private void invKey(int k, int b) {
        listInv();
        if (b == Play.K_LEFT) {
            invSel = invSel > 0 ? invSel - 1 : invSel;
        } else if (b == Play.K_RIGHT) {
            invSel = invSel < invN - 1 ? invSel + 1 : invSel;
        } else if (b == Play.K_UP) {
            invSel = invSel >= 6 ? invSel - 6 : invSel;
        } else if (b == Play.K_DOWN) {
            invSel = invSel + 6 < invN ? invSel + 6 : invSel;
        } else if (b == Play.K_ACT && invN > 0) {
            int id = invIds[invSel];
            if (Blocks.placeable(id)) {
                play.assign(id);
                play.say(Blocks.NAME[id] + " - в слот " + (play.sel + 1));
            } else {
                play.say("Это не ставится");
            }
        } else if (k == KEY_STAR) {
            play.sel = (play.sel + Play.HOT - 1) % Play.HOT;
        } else if (k == KEY_POUND) {
            play.sel = (play.sel + 1) % Play.HOT;
        } else if (k == -7 || k == KEY_NUM0 || k == -6) {
            screen = S_GAME;
        }
    }

    private void questKey(int k, int b) {
        if (b == Play.K_UP) {
            questTop = questTop > 0 ? questTop - 1 : 0;
        } else if (b == Play.K_DOWN) {
            questTop = (questTop < 0 ? 0 : questTop) + 1;
        } else {
            screen = S_PAUSE;
        }
    }

    private void helpKey(int k, int b) {
        if (b == Play.K_UP) {
            helpTop = helpTop > 0 ? helpTop - 1 : 0;
        } else if (b == Play.K_DOWN) {
            helpTop++;
        } else {
            screen = S_PAUSE;
        }
    }

    // ---------------------------------------------------------------- рисование
    // Все надписи - через Txt: строка рисуется шрифтом один раз в картинку, дальше только
    // drawImage; числа - своими цифрами 3x5. В кадре (игра и любое меню) drawString нет.

    /** Что даёт снаряжение (строка подсказки в вещах). */
    static final String[] GEAR_HINT = {"огонёк шире: 6 клеток", "урон от врагов -1", "жар втрое медленнее"};

    protected void paint(Graphics g) {
        synchronized (lock) {
            g.setClip(0, 0, getWidth(), getHeight());
            if (play == null || view == null) {
                g.setColor(0x10141A);
                g.fillRect(0, 0, getWidth(), getHeight());
                Txt.draw(g, "НЕДРА", 64, 60, Txt.CENTER, 0xF0D060, 1);
                Txt.draw(g, "Создаю мир...", 64, 64 + fh, Txt.CENTER, 0xC0C8D0, 0);
                return;
            }
            view.toast = screen == S_GAME;
            view.draw(g, play);
            switch (screen) {
                case S_PAUSE: drawPause(g); break;
                case S_CRAFT: drawCraft(g); break;
                case S_INV: drawInv(g); break;
                case S_HELP: drawHelp(g); break;
                case S_NEW: drawNew(g); break;
                case S_QUEST: drawQuests(g); break;
                case S_WIN: drawWin(g); break;
                default:
            }
        }
    }

    private void panel(Graphics g, int x, int y, int w, int h) {
        g.setColor(0x14181E);
        g.fillRect(x, y, w, h);
        g.setColor(0x6A7A8A);
        g.drawRect(x, y, w - 1, h - 1);
        g.setColor(0x2E3640);
        g.drawRect(x + 1, y + 1, w - 3, h - 3);
    }

    /** Полоса заголовка во всю ширину. */
    private void title(Graphics g, String s, String right, int rc) {
        g.setColor(0x2A3A4C);
        g.fillRect(0, 0, 128, fh + 2);
        g.setColor(0x3E5468);
        g.fillRect(0, fh + 2, 128, 1);
        Txt.draw(g, s, 3, 1, Txt.LEFT, 0xF0D060, 1);
        if (right != null) {
            Txt.draw(g, right, 125, 1, Txt.RIGHT, rc, 0);
        }
    }

    /** Замочек 6x7: рецепт ещё закрыт. */
    private static void lock(Graphics g, int x, int y, int c) {
        g.setColor(c);
        g.drawRect(x + 1, y, 3, 3);
        g.fillRect(x, y + 3, 6, 4);
    }

    private void drawPause(Graphics g) {
        int rh = fh + 2;
        int h = MENU.length * rh + fh * 2 + 12;
        int y0 = (160 - h) / 2;
        panel(g, 2, y0, 124, h);
        Txt.draw(g, "Пауза", 64, y0 + 3, Txt.CENTER, 0xF0D060, 1);
        int y = y0 + fh + 6;
        for (int i = 0; i < MENU.length; i++) {
            if (i == menuSel) {
                g.setColor(0x3C6E9A);
                g.fillRect(4, y, 120, rh);
            }
            Txt.draw(g, i == M_SAVER && play.saver ? SAVER_ON : MENU[i], 8, y + 1, Txt.LEFT,
                    i == menuSel ? 0xFFFFFF : 0xC8D0D8, 0);
            y += rh;
        }
        g.setColor(0x3A4450);
        g.fillRect(6, y + 2, 116, 1);
        g.drawImage(view.art.iQuest, 6, y + 4 + (fh - 7) / 2, Txt.TL);
        Play p = play;
        Txt.draw(g, p.quest < Quest.QN ? Quest.TEXT[p.quest] : M_ALL, 16, y + 4, Txt.LEFT, 0xB8C4D0, 0);
    }

    static final String M_ALL = "Все задания выполнены";

    private void drawNew(Graphics g) {
        int h = fh * 4 + 10;
        int y0 = (View.VH - h) / 2;
        panel(g, 2, y0, 124, h);
        Txt.draw(g, "Новый мир?", 64, y0 + 4, Txt.CENTER, 0xFF8060, 1);
        Txt.draw(g, "Этот мир сотрётся.", 64, y0 + 6 + fh, Txt.CENTER, 0xE0E0E0, 0);
        Txt.draw(g, "5 - да", 64, y0 + 6 + fh * 2, Txt.CENTER, 0xE0E0E0, 0);
        Txt.draw(g, "другая - нет", 64, y0 + 6 + fh * 3, Txt.CENTER, 0xE0E0E0, 0);
    }

    private void drawCraft(Graphics g) {
        Play p = play;
        boolean furnace = p.nearFurnace();
        g.setColor(0x14181E);
        g.fillRect(0, 0, 128, 160);
        title(g, "Крафт", furnace ? "печь рядом" : "печи нет", furnace ? 0x80E080 : 0x909090);
        int top = fh + 4;
        int detail = fh * 4 + 5;
        int rh = fh + 6 > 18 ? fh + 6 : 18;
        int rows = (160 - top - detail) / rh;
        int n = Craft.R.length;
        if (craftSel < craftTop) {
            craftTop = craftSel;
        }
        if (craftSel >= craftTop + rows) {
            craftTop = craftSel - rows + 1;
        }
        for (int i = 0; i < rows && craftTop + i < n; i++) {
            int r = craftTop + i;
            int[] q = Craft.R[r];
            int y = top + i * rh;
            boolean open = Craft.open(p, r);
            boolean ok = Craft.can(p, r);
            if (r == craftSel) {
                g.setColor(0x3C6E9A);
                g.fillRect(0, y, 128, rh);
            }
            g.drawImage(view.art.icon[q[0]], 2, y + (rh - 16) / 2, Txt.TL);
            Txt.draw(g, Blocks.NAME[q[0]], 21, y + (rh - fh) / 2, Txt.LEFT, ok ? 0xFFFFFF : 0x8A9098, 0);
            int rx = 126;
            if (!open) {
                lock(g, 118, y + (rh - 7) / 2, 0xC8A050);
                continue;
            } else if (Craft.owned(p, r)) {
                g.setColor(0x80E080);
                g.fillRect(119, y + rh / 2, 2, 2);
                g.fillRect(121, y + rh / 2 + 2, 2, 2);
                g.fillRect(123, y + rh / 2 - 2, 2, 4);
                rx = 116;
            } else if (q[1] > 1) {
                rx -= Txt.times(g, q[1], rx, y + (rh - fh) / 2, ok ? Txt.YELLOW : Txt.GREY) + 2;
            }
            if (q[2] != 0) {
                g.drawImage(view.art.icon8[Blocks.FURNACE], rx - 8, y + (rh - 8) / 2, Txt.TL);
            }
        }
        // прокрутка
        if (n > rows) {
            int lh = rows * rh;
            g.setColor(0x6A7A8A);
            g.fillRect(126, top + craftTop * lh / n, 2, rows * lh / n);
        }
        // что нужно для выбранного
        int y = 160 - detail;
        g.setColor(0x6A7A8A);
        g.drawLine(0, y, 127, y);
        y += 3;
        int[] q = Craft.R[craftSel];
        if (!Craft.open(p, craftSel)) {
            Txt.draw(g, "Откроет задание:", 3, y, Txt.LEFT, 0x909AA4, 0);
            Txt.draw(g, Quest.TEXT[Craft.LOCK[craftSel]], 3, y + fh, Txt.LEFT, 0xF0D060, 0);
        } else {
            for (int i = 3; i < q.length; i += 2) {
                int id = q[i];
                boolean enough = p.inv[id] >= q[i + 1];
                g.drawImage(view.art.icon8[id], 3, y + (fh - 8) / 2, Txt.TL);
                Txt.draw(g, Blocks.NAME[id], 14, y, Txt.LEFT, 0xD8DEE4, 0);
                Txt.frac(g, p.inv[id], q[i + 1], 126, y, true, enough ? Txt.GREEN : Txt.RED);
                y += fh;
            }
        }
        if (p.msgT > 0 && p.msg != null && screen == S_CRAFT) {
            Txt.draw(g, p.msg, 64, 160 - detail - fh - 1, Txt.CENTER, 0xFFF0A0, 2);
        }
    }

    private void drawInv(Graphics g) {
        Play p = play;
        listInv();
        g.setColor(0x14181E);
        g.fillRect(0, 0, 128, View.VH);
        title(g, "Вещи", null, 0);
        int sw = Txt.frac(g, p.sel + 1, Play.HOT, 125, 1, true, 0xC8D0D8);
        Txt.draw(g, "слот", 122 - sw, 1, Txt.RIGHT, 0xC8D0D8, 0);
        int top = fh + 5;
        int cell = 20;
        int info = fh * 2 + 2;
        int rows = (View.VH - top - info) / cell;
        int selRow = invSel / 6;
        int firstRow = selRow >= rows ? selRow - rows + 1 : 0;
        for (int i = firstRow * 6; i < invN && i < (firstRow + rows) * 6; i++) {
            int x = 4 + (i % 6) * cell;
            int y = top + (i / 6 - firstRow) * cell;
            int id = invIds[i];
            g.setColor(0x2C323C);
            g.fillRect(x, y, cell - 2, cell - 2);
            g.drawImage(view.art.icon[id], x + 1, y + 1, Txt.TL);
            if (p.inv[id] > 1) {
                Txt.num(g, p.inv[id], x + cell - 2, y + cell - fh, true, Txt.WHITE);
            }
            if (i == invSel) {
                g.setColor(0xFFD040);
                g.drawRect(x - 1, y - 1, cell - 1, cell - 1);
            }
        }
        int y = View.VH - info;
        g.setColor(0x6A7A8A);
        g.drawLine(0, y, 127, y);
        if (invN == 0) {
            Txt.draw(g, "Пусто. Копай!", 4, y + 2, Txt.LEFT, 0xC8D0D8, 0);
        } else {
            int id = invIds[invSel];
            int w = Txt.draw(g, Blocks.NAME[id], 4, y + 2, Txt.LEFT, 0xFFFFFF, 0);
            Txt.plain(g, p.inv[id], 4 + w + 4, y + 2, false, 0xFFFFFF);
            String hint = Blocks.placeable(id) ? "5 - в слот, */# - слот" : Blocks.toolTier(id) > 0 ? "кирка: работает сама"
                    : Blocks.gear(id) ? GEAR_HINT[id - Blocks.HELMET] : "для крафта";
            Txt.draw(g, hint, 4, y + 2 + fh, Txt.LEFT, 0x909AA4, 0);
        }
        if (p.msgT > 0 && p.msg != null) {
            Txt.draw(g, p.msg, 64, y - fh - 1, Txt.CENTER, 0xFFF0A0, 2);
        }
    }

    private void drawHelp(Graphics g) {
        if (helpLines == null) {
            helpLines = wrap(HELP, 122);
            helpHead = new boolean[helpLines.length];
            for (int i = 0; i < helpLines.length; i++) {
                if (helpLines[i].length() > 0 && helpLines[i].charAt(0) == '#') {
                    helpLines[i] = helpLines[i].substring(1);
                    helpHead[i] = true;
                }
            }
        }
        g.setColor(0x14181E);
        g.fillRect(0, 0, 128, 160);
        title(g, "Помощь", "2/8", 0x909AA4);
        int top = fh + 4;
        int rows = (160 - top) / fh;
        int max = helpLines.length - rows;
        if (helpTop > max) {
            helpTop = max < 0 ? 0 : max;
        }
        for (int i = 0; i < rows && helpTop + i < helpLines.length; i++) {
            String s = helpLines[helpTop + i];
            if (helpHead[helpTop + i]) {
                Txt.draw(g, s, 3, top + i * fh, Txt.LEFT, 0xF0D060, 1);
            } else if (s.length() > 0) {
                Txt.draw(g, s, 3, top + i * fh, Txt.LEFT, 0xE0E4E8, 0);
            }
        }
    }

    private void drawQuests(Graphics g) {
        Play p = play;
        g.setColor(0x14181E);
        g.fillRect(0, 0, 128, 160);
        title(g, "Задания", null, 0);
        Txt.frac(g, p.quest, Quest.QN, 125, 1, true, 0xC8D0D8);
        int rh = fh + 3;
        int top = fh + 5;
        int foot = fh * 2 + 6;
        int rows = (160 - top - foot) / rh;
        int max = Quest.QN - rows;
        if (max < 0) {
            max = 0;
        }
        if (questTop < 0) {
            questTop = p.quest - rows + 2;
        }
        if (questTop > max) {
            questTop = max;
        }
        if (questTop < 0) {
            questTop = 0;
        }
        for (int i = 0; i < rows && questTop + i < Quest.QN; i++) {
            int q = questTop + i;
            int y = top + i * rh;
            int col;
            if (q < p.quest) {
                g.setColor(0x70C070);
                g.fillRect(3, y + rh / 2, 2, 2);
                g.fillRect(5, y + rh / 2 + 2, 2, 2);
                g.fillRect(7, y + rh / 2 - 2, 2, 4);
                g.fillRect(9, y + rh / 2 - 4, 2, 2);
                col = 0x80A880;
            } else if (q == p.quest) {
                g.setColor(0x2A3A4C);
                g.fillRect(0, y, 128, rh);
                g.drawImage(view.art.iQuest, 3, y + (rh - 7) / 2, Txt.TL);
                col = 0xFFFFFF;
            } else {
                col = 0x687078;
            }
            Txt.draw(g, Quest.TEXT[q], 14, y + 1, Txt.LEFT, col, 0);
        }
        int y = 160 - foot;
        g.setColor(0x6A7A8A);
        g.drawLine(0, y, 127, y);
        if (p.quest < Quest.QN) {
            Txt.draw(g, "Награда:", 3, y + 3, Txt.LEFT, 0x909AA4, 0);
            Txt.frac(g, Quest.progress(p, p.quest), Quest.Q[p.quest][2], 125, y + 3, true, Txt.YELLOW);
            Txt.draw(g, Quest.PRIZE[p.quest], 3, y + 3 + fh, Txt.LEFT, 0xF0D060, 0);
        } else {
            Txt.draw(g, M_ALL, 3, y + 3, Txt.LEFT, 0x9CF8FF, 0);
        }
    }

    private void drawWin(Graphics g) {
        Play p = play;
        int h = fh * 7 + 14;
        int y0 = (160 - h) / 2;
        panel(g, 2, y0, 124, h);
        Txt.draw(g, "Маяк зажжён!", 64, y0 + 4, Txt.CENTER, 0x9CF8FF, 1);
        int y = y0 + 6 + fh;
        Txt.draw(g, "Тени к нему не идут.", 64, y, Txt.CENTER, 0xE0E0E0, 0);
        y += fh + 3;
        statLine(g, "Дней в недрах:", p.time / Play.DAY + 1, y);
        statLine(g, "Разбито блоков:", p.dug, y + fh);
        statLine(g, "Глубже всего:", p.maxDepth, y + fh * 2);
        Txt.draw(g, "5 - копать дальше", 64, y + fh * 3 + 4, Txt.CENTER, 0xF0D060, 0);
    }

    private void statLine(Graphics g, String s, int v, int y) {
        Txt.draw(g, s, 8, y, Txt.LEFT, 0xB8C4D0, 0);
        Txt.plain(g, v, 120, y, true, Txt.YELLOW);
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
                int lineEnd = i;
                int last = -1;
                while (lineEnd < para.length()) {
                    int sp = para.indexOf(' ', lineEnd + 1);
                    int cand = sp < 0 ? para.length() : sp;
                    if (Txt.F.stringWidth(para.substring(i, cand)) > w && last >= 0) {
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
