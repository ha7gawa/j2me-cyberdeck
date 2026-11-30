package games.orbit;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

import games.Game;
import games.GameHost;
import games.Main;

/**
 * «Орбита: космосим 3D» — орбитальный космосим (Elite 3D + KSP орбитальная карта).
 * Экран 128x160, MIDP 2.0 / CLDC 1.1, 0 float, 0 new в рабочем цикле.
 */
public final class OrbitGame extends Canvas implements Game, Main.Init, Runnable {
    static final int W = 128;
    static final int H = 160;

    static final int S_TITLE = 0;
    static final int S_FLY = 1;
    static final int S_STATION = 2;
    static final int S_MENU = 3;
    static final int S_HELP = 4;

    // Вкладки меню станции
    static final int TAB_MARKET = 0;
    static final int TAB_YARD = 1;
    static final int TAB_SERVICE = 2;
    static final int TAB_CONTRACTS = 3;

    private static final int FRAME_MS = 35; // ~28 FPS в полёте
    private static final int DEMO_MS = 80;  // ~12 FPS на титульном экране

    private final Object lock = new Object();
    private GameHost host;
    private volatile boolean running;
    private boolean hidden;
    private boolean needRender = true;

    final World world = new World();
    final View3D view3d = new View3D();
    final MapView mapView = new MapView();

    private int state = S_TITLE;
    private int sel;
    private int stTab;
    private int helpPage;
    private int held;
    private int tapped;
    private boolean hasSave;
    private int demoIdle;

    private final Font fSmall = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    private final Font fBold = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);

    public OrbitGame() {
    }

    public void init(GameHost h) {
        host = h;
        setFullScreenMode(true);
        hasSave = Store.hasSave();
        world.reset();
        state = S_TITLE;
        sel = 0;
        demoIdle = 0;
        needRender = true;
    }

    public void start() {
        running = true;
        new Thread(this).start();
    }

    public void stop() {
        synchronized (lock) {
            running = false;
            if (state == S_FLY || state == S_STATION || state == S_MENU) {
                Store.save(world);
            }
            lock.notifyAll();
        }
    }

    protected void hideNotify() {
        synchronized (lock) {
            held = 0;
            tapped = 0;
            hidden = true;
            if (state == S_FLY) {
                state = S_MENU;
                sel = 0;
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

    private int period() {
        if (hidden) {
            return 0;
        }
        if (state == S_FLY) {
            return FRAME_MS;
        }
        if (state == S_TITLE && demoIdle < 300) {
            return DEMO_MS;
        }
        return 0;
    }

    public void run() {
        long last = System.currentTimeMillis();
        long acc = 0;
        while (running) {
            boolean draw = false;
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
                if (state == S_FLY) {
                    acc += t0 - last;
                    if (acc > 5 * World.STEP_MS) {
                        acc = 5 * World.STEP_MS;
                    }
                    while (acc >= World.STEP_MS) {
                        int k = held | tapped;
                        tapped = 0;
                        int reps = world.mapMode ? world.warp : 1;
                        for (int r = 0; r < reps && !world.docked; r++) {
                            world.step(r == 0 ? k : (held & (World.K_LEFT | World.K_RIGHT | World.K_UP | World.K_DOWN)));
                        }
                        if (world.docked) {
                            state = S_STATION;
                            stTab = TAB_MARKET;
                            sel = 0;
                            held = 0;
                            tapped = 0;
                            Store.save(world);
                            break;
                        }
                        acc -= World.STEP_MS;
                    }
                    needRender = true;
                } else if (state == S_TITLE && per > 0) {
                    // Вращаем станцию на фоне титульного экрана
                    demoIdle++;
                    world.stSpin[0] = (world.stSpin[0] + 3) & Fx.ANG_MASK;
                    world.yaw = (world.yaw + 1) & Fx.ANG_MASK;
                    needRender = true;
                }
                last = t0;
                if (needRender) {
                    needRender = false;
                    draw = true;
                }
            }
            if (draw) {
                repaint();
                serviceRepaints();
            }
            if (per > 0) {
                long dt = System.currentTimeMillis() - t0;
                long sl = per - dt;
                if (sl < 4) {
                    sl = 4;
                }
                try {
                    Thread.sleep(sl);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    // ==================== Клавиши ====================

    private int flyBits(int k) {
        switch (k) {
            case -3: case KEY_NUM4: return World.K_LEFT;
            case -4: case KEY_NUM6: return World.K_RIGHT;
            case -1: case KEY_NUM2: return World.K_UP;
            case -2: case KEY_NUM8: return World.K_DOWN;
            case -5: case KEY_NUM5: return World.K_FIRE;
            case KEY_NUM1: return World.K_THR_UP;
            case KEY_NUM3: return World.K_THR_DN;
            case KEY_NUM7: return World.K_SAS;
            default:
        }
        if (k < -7) {
            try {
                switch (getGameAction(k)) {
                    case LEFT: return World.K_LEFT;
                    case RIGHT: return World.K_RIGHT;
                    case UP: return World.K_UP;
                    case DOWN: return World.K_DOWN;
                    case FIRE: return World.K_FIRE;
                    default:
                }
            } catch (Exception e) {
                // неизвестный код
            }
        }
        return 0;
    }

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
            demoIdle = 0;
            switch (state) {
                case S_TITLE:
                    exit = titleKey(k);
                    break;
                case S_FLY:
                    flyKey(k);
                    break;
                case S_STATION:
                    stationKey(k);
                    break;
                case S_MENU:
                    exit = menuKey(k);
                    break;
                case S_HELP:
                    helpKey(k);
                    break;
                default:
            }
            lock.notifyAll();
        }
        if (exit && host != null) {
            host.exitGame();
        }
    }

    protected void keyReleased(int k) {
        synchronized (lock) {
            held &= ~flyBits(k);
        }
    }

    protected void keyRepeated(int k) {
        synchronized (lock) {
            if (state == S_STATION || state == S_MENU || state == S_TITLE) {
                int n = nav(k);
                if (n == -1 || n == 1) {
                    keyPressed(k);
                }
            }
        }
    }

    private boolean titleKey(int k) {
        int n = nav(k);
        int cnt = hasSave ? 4 : 3;
        if (n == -1 || n == 1) {
            sel = (sel + n + cnt) % cnt;
        } else if (n == 2) {
            int idx = hasSave ? sel : sel + 1;
            if (idx == 0) {
                if (!Store.load(world)) {
                    world.reset();
                }
                state = world.docked ? S_STATION : S_FLY;
                stTab = TAB_MARKET;
                sel = 0;
                held = 0;
                tapped = 0;
            } else if (idx == 1) {
                world.reset();
                state = S_FLY;
                held = 0;
                tapped = 0;
            } else if (idx == 2) {
                helpPage = 0;
                state = S_HELP;
            } else {
                return true;
            }
        } else if (n == 3) {
            return true;
        }
        return false;
    }

    private void flyKey(int k) {
        if (k == -6 || k == -7) {
            held = 0;
            tapped = 0;
            state = S_MENU;
            sel = 0;
            return;
        }
        if (k == KEY_NUM0) {
            world.mapMode = !world.mapMode;
            if (!world.mapMode) {
                world.warp = 1;
            } else {
                world.predictOrbit();
            }
            return;
        }
        if (k == KEY_NUM9) {
            world.cycleTarget();
            return;
        }
        if (k == KEY_STAR) {
            if (world.mapMode) {
                world.warp = world.warp == 1 ? 4 : (world.warp == 4 ? 16 : 1);
            } else {
                // В 3D кокпите '*' тоже переключает на карту x4 для удобства!
                world.mapMode = true;
                world.warp = 4;
                world.predictOrbit();
            }
            return;
        }
        if (k == KEY_POUND) {
            held = 0;
            tapped = 0;
            helpPage = 0;
            state = S_HELP;
            return;
        }
        // Клавиша 5 / Fire: стыковка у станции, зум на карте или лазер в 3D
        if (k == KEY_NUM5 || k == -5) {
            if (world.dockableStation() >= 0 && world.target < World.ST_N) {
                if (world.tryDock()) {
                    state = S_STATION;
                    stTab = TAB_MARKET;
                    sel = 0;
                    held = 0;
                    tapped = 0;
                    Store.save(world);
                    return;
                }
            }
            if (world.mapMode) {
                mapView.localZoom = !mapView.localZoom;
                return;
            }
        }
        int b = flyBits(k);
        held |= b;
        tapped |= b;
    }

    private void stationKey(int k) {
        int n = nav(k);
        if (k == KEY_NUM0 || k == -7) {
            // Быстрый взлёт со станции
            world.undock();
            Store.save(world);
            state = S_FLY;
            held = 0;
            tapped = 0;
            return;
        }
        // 4/6 в шапке или * / # переключают вкладки
        if (k == KEY_STAR) {
            stTab = (stTab + 3) % 4;
            sel = 0;
            return;
        }
        if (k == KEY_POUND) {
            stTab = (stTab + 1) % 4;
            sel = 0;
            return;
        }
        int items = stTab == TAB_MARKET ? World.GOOD_N + 1
                : (stTab == TAB_YARD ? World.UPG_N + 1
                : (stTab == TAB_SERVICE ? 4 : 4));
        if (n == -1 || n == 1) {
            sel = (sel + n + items) % items;
        } else if (stTab == TAB_MARKET && sel < World.GOOD_N && (n == 4 || n == 5 || n == 2)) {
            if (n == 4) {
                if (!world.sellGood(sel)) {
                    world.showBanner("НЕТ ТОВАРА В ТРЮМЕ", 0xFF8060, 45);
                }
            } else {
                if (!world.buyGood(sel)) {
                    world.showBanner("НЕТ МЕСТА ИЛИ КРЕДИТОВ", 0xFF8060, 45);
                }
            }
        } else if (n == 4 || n == 5) {
            stTab = (stTab + (n == 4 ? 3 : 1)) % 4;
            sel = 0;
        } else if (n == 2) {
            if (sel == items - 1) {
                // Последний пункт на любой вкладке — Взлёт!
                world.undock();
                Store.save(world);
                state = S_FLY;
                held = 0;
                tapped = 0;
                return;
            }
            if (stTab == TAB_YARD) {
                if (world.buyUpgrade(sel)) {
                    world.showBanner("УЛУЧШЕНИЕ УСТАНОВЛЕНО!", 0x50FF70, 60);
                    Store.save(world);
                } else {
                    world.showBanner("НЕ ХВАТАЕТ КРЕДИТОВ", 0xFF8060, 50);
                }
            } else if (stTab == TAB_SERVICE) {
                if (sel == 0) {
                    if (world.refuel()) {
                        world.showBanner("БАК ЗАПРАВЛЕН", 0x50FF70, 50);
                    }
                } else if (sel == 1) {
                    if (world.repair()) {
                        world.showBanner("КОРПУС ОТРЕМОНТИРОВАН", 0x50FF70, 50);
                    }
                } else if (sel == 2) {
                    Store.save(world);
                    hasSave = true;
                    world.showBanner("ИГРА СОХРАНЕНА", 0x60F8FF, 60);
                }
            } else if (stTab == TAB_CONTRACTS) {
                if (world.misType != World.M_NONE) {
                    world.showBanner("УЖЕ ЕСТЬ КОНТРАКТ!", 0xFFD040, 50);
                } else if (world.acceptOffer(sel)) {
                    world.showBanner("КОНТРАКТ ПРИНЯТ!", 0x50FF70, 60);
                    Store.save(world);
                }
            }
        }
    }

    private boolean menuKey(int k) {
        int n = nav(k);
        int items = 6;
        if (n == -1 || n == 1) {
            sel = (sel + n + items) % items;
        } else if (n == 3) {
            state = S_FLY;
        } else if (n == 2) {
            switch (sel) {
                case 0: // Продолжить
                    state = S_FLY;
                    break;
                case 1: // Стыковка
                    if (world.tryDock()) {
                        state = S_STATION;
                        stTab = TAB_MARKET;
                        sel = 0;
                        Store.save(world);
                    } else {
                        state = S_FLY;
                    }
                    break;
                case 2: // Переключить Карта / 3D
                    world.mapMode = !world.mapMode;
                    if (!world.mapMode) {
                        world.warp = 1;
                    } else {
                        world.predictOrbit();
                    }
                    state = S_FLY;
                    break;
                case 3: // Сохранить
                    Store.save(world);
                    hasSave = true;
                    world.showBanner("СОХРАНЕНО В RMS", 0x60F8FF, 70);
                    state = S_FLY;
                    break;
                case 4: // Помощь
                    helpPage = 0;
                    state = S_HELP;
                    break;
                default: // Выход в сборник
                    Store.save(world);
                    return true;
            }
        }
        return false;
    }

    private void helpKey(int k) {
        int n = nav(k);
        if (n == 4 || n == -1) {
            helpPage = (helpPage + 2) % 3;
        } else if (n == 5 || n == 1 || n == 2) {
            if (helpPage < 2 && n != 3) {
                helpPage++;
            } else {
                state = world.tick > 0 ? S_FLY : S_TITLE;
            }
        } else if (n == 3 || k == KEY_POUND) {
            state = world.tick > 0 ? S_FLY : S_TITLE;
        }
    }

    // ==================== Отрисовка ====================

    protected void paint(Graphics g) {
        synchronized (lock) {
            int ox = (getWidth() - W) / 2;
            int oy = (getHeight() - H) / 2;
            if (ox != 0 || oy != 0) {
                g.setColor(0x000000);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.translate(ox, oy);
            }
            switch (state) {
                case S_TITLE:
                    paintTitle(g);
                    break;
                case S_FLY:
                    if (world.mapMode) {
                        mapView.paint(g, world);
                    } else {
                        view3d.paint(g, world, false);
                    }
                    break;
                case S_STATION:
                    paintStation(g);
                    break;
                case S_MENU:
                    if (world.mapMode) {
                        mapView.paint(g, world);
                    } else {
                        view3d.paint(g, world, false);
                    }
                    paintMenu(g);
                    break;
                case S_HELP:
                    paintHelp(g);
                    break;
                default:
            }
            if (ox != 0 || oy != 0) {
                g.translate(-ox, -oy);
            }
        }
    }

    private void paintTitle(Graphics g) {
        view3d.paint(g, world, true);
        g.setColor(0x060C18);
        g.fillRect(0, 114, W, H - 114);
        g.setColor(0x3070A8);
        g.drawLine(0, 114, W, 114);

        g.setFont(fBold);
        g.setColor(0x60F0FF);
        g.drawString("ОРБИТА", W / 2, 6, Graphics.TOP | Graphics.HCENTER);
        g.setFont(fSmall);
        g.setColor(0xB0D8F0);
        g.drawString("КОСМОСИМ 3D", W / 2, 20, Graphics.TOP | Graphics.HCENTER);

        String[] items = hasSave
                ? new String[] {"Продолжить", "Новый полёт", "Управление", "Выход"}
                : new String[] {"Новый полёт", "Управление", "Выход"};
        int y = hasSave ? 116 : 120;
        for (int i = 0; i < items.length; i++) {
            if (i == sel) {
                g.setColor(0x184878);
                g.fillRect(10, y, W - 20, 11);
                g.setColor(0xFFE050);
            } else {
                g.setColor(0xC0D0E0);
            }
            g.drawString(items[i], W / 2, y, Graphics.TOP | Graphics.HCENTER);
            y += 11;
        }
    }

    private void paintStation(Graphics g) {
        g.setClip(0, 0, W, H);
        g.setColor(0x08101C);
        g.fillRect(0, 0, W, H);

        // Шапка станции
        g.setColor(0x10243C);
        g.fillRect(0, 0, W, 24);
        g.setFont(fBold);
        g.setColor(World.ST_COL[world.dockedSt]);
        g.drawString(World.ST_NAME[world.dockedSt] + " (" + World.ST_ROLE[world.dockedSt] + ")",
                2, 1, Graphics.TOP | Graphics.LEFT);
        g.setFont(fSmall);
        g.setColor(0xFFE050);
        g.drawString(world.credits + " CR  Гр:" + world.cargoUsed() + "/" + world.cargoCap(),
                2, 12, Graphics.TOP | Graphics.LEFT);

        // Вкладки (* / # или 4/6)
        String[] tabs = {"Рын", "Верф", "Серв", "Конт"};
        for (int i = 0; i < 4; i++) {
            int tx = i * 32;
            g.setColor(i == stTab ? 0x205888 : 0x0C1A2A);
            g.fillRect(tx, 24, 31, 12);
            g.setColor(i == stTab ? 0xFFFFFF : 0x7898B8);
            g.drawString(tabs[i], tx + 15, 25, Graphics.TOP | Graphics.HCENTER);
        }
        g.setColor(0x306898);
        g.drawLine(0, 36, W, 36);

        int y = 40;
        if (stTab == TAB_MARKET) {
            g.setColor(0x7898B8);
            g.drawString("4:Продать  5/6:Купить", 2, y, Graphics.TOP | Graphics.LEFT);
            y += 12;
            for (int i = 0; i < World.GOOD_N; i++) {
                boolean s = (sel == i);
                if (s) {
                    g.setColor(0x183C60);
                    g.fillRect(1, y, W - 2, 14);
                }
                int pr = world.prices[world.dockedSt][i];
                int base = World.BASE_PRICE[i];
                g.setColor(s ? 0xFFFFFF : 0xC0D4E8);
                g.drawString(World.GOOD_NAME[i], 3, y + 1, Graphics.TOP | Graphics.LEFT);
                // Цвет цены: зелёный = дёшево (выгодно купить), жёлтый = дорого (выгодно продать)
                g.setColor(pr < base * 85 / 100 ? 0x50FF70 : (pr > base * 120 / 100 ? 0xFFE040 : 0xA0B8CC));
                g.drawString(pr + "c", 74, y + 1, Graphics.TOP | Graphics.LEFT);
                g.setColor(world.cargo[i] > 0 ? 0x60F0FF : 0x506880);
                g.drawString("[" + world.cargo[i] + "]", W - 3, y + 1, Graphics.TOP | Graphics.RIGHT);
                y += 15;
            }
            drawStationLaunchBtn(g, y + 2, sel == World.GOOD_N);
        } else if (stTab == TAB_YARD) {
            for (int i = 0; i < World.UPG_N; i++) {
                boolean s = (sel == i);
                if (s) {
                    g.setColor(0x183C60);
                    g.fillRect(1, y, W - 2, 16);
                }
                int lv = world.upg[i];
                g.setColor(s ? 0xFFFFFF : 0xC0D4E8);
                g.drawString(World.UPG_NAME[i] + " ур." + lv, 3, y + 2, Graphics.TOP | Graphics.LEFT);
                if (lv < World.UPG_MAX) {
                    int cost = World.UPG_COST[i][lv];
                    g.setColor(world.credits >= cost ? 0xFFE040 : 0xFF6050);
                    g.drawString(cost + "c", W - 3, y + 2, Graphics.TOP | Graphics.RIGHT);
                } else {
                    g.setColor(0x50FF70);
                    g.drawString("MAX", W - 3, y + 2, Graphics.TOP | Graphics.RIGHT);
                }
                y += 17;
            }
            drawStationLaunchBtn(g, y + 2, sel == World.UPG_N);
        } else if (stTab == TAB_SERVICE) {
            String[] srv = {
                "Заправка (" + (world.fuel >> Fx.SHIFT) + "/" + world.maxFuel() + ") " + world.refuelCost() + "c",
                "Ремонт (" + world.hull + "/" + world.maxHull + ") " + world.repairCost() + "c",
                "Сохранить прогресс"
            };
            for (int i = 0; i < 3; i++) {
                boolean s = (sel == i);
                if (s) {
                    g.setColor(0x183C60);
                    g.fillRect(1, y, W - 2, 16);
                }
                g.setColor(s ? 0xFFFFFF : 0xC0D4E8);
                g.drawString(srv[i], 4, y + 2, Graphics.TOP | Graphics.LEFT);
                y += 18;
            }
            g.setColor(0x80A8C8);
            g.drawString("Сбито пиратов: " + world.piratesKilled, 4, y + 4, Graphics.TOP | Graphics.LEFT);
            g.drawString("Миссий: " + world.missionsDone, 4, y + 16, Graphics.TOP | Graphics.LEFT);
            drawStationLaunchBtn(g, y + 32, sel == 3);
        } else {
            // Контракты
            if (world.misType != World.M_NONE) {
                g.setColor(0x102820);
                g.fillRect(2, y, W - 4, 24);
                g.setColor(0x50FF80);
                g.drawString("АКТИВЕН (" + world.misReward + "c):", 4, y + 1, Graphics.TOP | Graphics.LEFT);
                g.setColor(0xE0FFE8);
                g.drawString(activeMissionText(), 4, y + 12, Graphics.TOP | Graphics.LEFT);
                y += 27;
            }
            for (int i = 0; i < 3; i++) {
                boolean s = (sel == i);
                if (s) {
                    g.setColor(0x183C60);
                    g.fillRect(1, y, W - 2, 22);
                }
                g.setColor(s ? 0xFFE050 : 0xB8D0E8);
                g.drawString(offerTitle(i), 3, y + 1, Graphics.TOP | Graphics.LEFT);
                g.setColor(0x80C8A0);
                g.drawString(offerDesc(i) + " +" + world.offReward[i] + "c", 3, y + 11, Graphics.TOP | Graphics.LEFT);
                y += 23;
            }
            drawStationLaunchBtn(g, H - 28, sel == 3);
        }

        // Нижняя строка
        g.setColor(0x0E1C2E);
        g.fillRect(0, H - 12, W, 12);
        g.setColor(0x78A0C0);
        g.drawString("*/#:Вкл", 2, H - 11, Graphics.TOP | Graphics.LEFT);
        g.drawString("Назад:Взлёт", W - 2, H - 11, Graphics.TOP | Graphics.RIGHT);

        if (world.bannerT > 0 && world.banner != null) {
            g.setColor(0x08101C);
            g.fillRect(2, H - 26, W - 4, 12);
            g.setColor(world.bannerCol);
            g.drawRect(2, H - 26, W - 5, 11);
            g.drawString(world.banner, W / 2, H - 25, Graphics.TOP | Graphics.HCENTER);
        }
    }

    private void drawStationLaunchBtn(Graphics g, int y, boolean selected) {
        if (y > H - 26) {
            y = H - 26;
        }
        g.setColor(selected ? 0x207040 : 0x102820);
        g.fillRect(18, y, W - 36, 13);
        g.setColor(selected ? 0xFFFFFF : 0x60E090);
        g.drawString(">> ВЗЛЁТ <<", W / 2, y + 1, Graphics.TOP | Graphics.HCENTER);
    }

    private String activeMissionText() {
        if (world.misType == World.M_DELIVER) {
            return World.GOOD_NAME[world.misGood] + " x" + world.misNeed + " -> " + World.ST_NAME[world.misTargetSt];
        }
        if (world.misType == World.M_BOUNTY) {
            return "Пираты: " + world.misDone + "/" + world.misNeed;
        }
        return "Орбита Ap>" + world.misApMin + " Pe>" + world.misPeMin;
    }

    private String offerTitle(int i) {
        if (world.offType[i] == World.M_DELIVER) {
            return "Доставка -> " + World.ST_NAME[world.offTargetSt[i]];
        }
        if (world.offType[i] == World.M_BOUNTY) {
            return "Охота на пирата";
        }
        return "Орбита Ap/Pe";
    }

    private String offerDesc(int i) {
        if (world.offType[i] == World.M_DELIVER) {
            return World.GOOD_NAME[world.offGood[i]] + " x" + world.offNeed[i];
        }
        if (world.offType[i] == World.M_BOUNTY) {
            return "Сбить: " + world.offNeed[i];
        }
        return "Ap>" + world.offApMin[i] + " Pe>" + world.offPeMin[i];
    }

    private void paintMenu(Graphics g) {
        g.setColor(0x0A1628);
        g.fillRect(14, 24, W - 28, 108);
        g.setColor(0x4090D0);
        g.drawRect(14, 24, W - 29, 107);
        g.setFont(fBold);
        g.setColor(0x60F0FF);
        g.drawString("МЕНЮ", W / 2, 28, Graphics.TOP | Graphics.HCENTER);

        String[] items = {
            "Продолжить",
            "Стыковка",
            world.mapMode ? "3D Кокпит" : "Орбит. карта",
            "Сохранить",
            "Управление",
            "Выход"
        };
        g.setFont(fSmall);
        int y = 44;
        for (int i = 0; i < items.length; i++) {
            if (i == sel) {
                g.setColor(0x205888);
                g.fillRect(18, y, W - 36, 13);
                g.setColor(0xFFE050);
            } else {
                g.setColor(0xC8D8E8);
            }
            g.drawString(items[i], W / 2, y + 1, Graphics.TOP | Graphics.HCENTER);
            y += 14;
        }
    }

    private void paintHelp(Graphics g) {
        g.setClip(0, 0, W, H);
        g.setColor(0x060D1A);
        g.fillRect(0, 0, W, H);
        g.setFont(fBold);
        g.setColor(0x60F0FF);
        g.drawString("УПРАВЛЕНИЕ (" + (helpPage + 1) + "/3)", W / 2, 4, Graphics.TOP | Graphics.HCENTER);
        g.setFont(fSmall);
        g.setColor(0xD0E4F8);

        String[] lines;
        if (helpPage == 0) {
            lines = new String[] {
                "4/6: Поворот",
                "2/8: Тангаж (3D) или",
                "  Газ/Тормоз (Карта)",
                "1/3: Тяга + / -",
                "5: Лазер / Стыковка",
                "7: SAS (выровнять V",
                "  или ретроград)",
                "9: Сменить цель",
                "0: 3D <-> Карта",
                "*: Ускорение x1/4/16"
            };
        } else if (helpPage == 1) {
            lines = new String[] {
                "ОРБИТА И ГОМАН:",
                "На карте (0) видна",
                "орбита: Ap (высшая)",
                "и Pe (низшая) точки.",
                "Газ по курсу (зелён.)",
                "поднимает противоп.",
                "сторону орбиты!",
                "Тормоз (8) опускает.",
                "Крестик X — точка",
                "сближения со станцией."
            };
        } else {
            lines = new String[] {
                "СТЫКОВКА И БОЙ:",
                "Подлети к станции",
                "ближе 32 км, нажми",
                "7 (SAS) для сброса V,",
                "затем 5 — Стыковка!",
                "Пояс-3: дешёвая Руда,",
                "Заря-1: Чипы и Мед.",
                "Пиратов сбивай 5,",
                "собирай контейнеры!",
                "Удачи, пилот!"
            };
        }
        int y = 20;
        for (int i = 0; i < lines.length; i++) {
            g.drawString(lines[i], 4, y, Graphics.TOP | Graphics.LEFT);
            y += 12;
        }
        g.setColor(0xFFE050);
        g.drawString("4/6:Стр   Назад:Выход", W / 2, H - 13, Graphics.TOP | Graphics.HCENTER);
    }
}
