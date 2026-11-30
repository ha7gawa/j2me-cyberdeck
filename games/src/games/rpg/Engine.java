package games.rpg;

import java.util.Random;

import javax.microedition.lcdui.Font;

import games.Save;

/**
 * Вся логика игры без рисования: режимы (заставка, карта, разговор, меню, лавка, бой...),
 * ходьба по карте, очередь команд сценок, сохранение. RpgGame только передаёт клавиши
 * и рисует то, что лежит в полях. Тесты гоняют Engine без экрана.
 */
final class Engine {
    // клавиши
    static final int K_UP = 1, K_DOWN = 2, K_LEFT = 3, K_RIGHT = 4, K_OK = 5, K_BACK = 6, K_MENU = 7;
    // режимы
    static final int M_TITLE = 0, M_MAP = 1, M_TALK = 2, M_MENU = 3, M_STATUS = 4, M_ITEMS = 5, M_SHOP = 6,
        M_BATTLE = 7, M_OVER = 8, M_END = 9, M_HELP = 10, M_ASK = 11, M_DIFF = 12;
    // команды сценок
    static final int OP_SAY = 1, OP_BATTLE = 2, OP_SHOP = 3, OP_INN = 4, OP_JOIN = 5, OP_STAGE = 6, OP_GIVE = 7,
        OP_GOLD = 8, OP_HEAL = 9, OP_END = 10, OP_FLAG = 11, OP_CHOICE = 12;
    static final String KEY = "rpg";
    static final int STEP = 4;
    static final int WAIT = 22;
    static final String[] MENU = {"Герои", "Предметы", "Сохранить", "Помощь", "Экономия", "Выйти в меню"};
    /** Пункт «Экономия»: без тихих анимаций и промежуточных кадров шага. */
    static final int MENU_ECO = 4;
    /** Экономия включена (хранится битом Party.F_ECO в флагах сохранения). */
    boolean eco;
    /** Пункты заставки. */
    static final int T_NEW = 0, T_CONT = 1, T_NGP = 2;
    static final String[] TITLE = {"Новая игра", "Продолжить", "Новая игра+"};
    static final String[] YN = {"Да", "Нет"};

    final Font font;
    final int textW;
    final Random rnd;
    Party p;
    Battle bt;
    int mode;
    int tick;

    // ходьба
    int anim;
    int frame;
    int held;
    int sinceBattle;
    int banner;
    int flash;

    // очередь сценки: пары (команда, аргумент)
    private final int[] q = new int[64];
    private int qn, qi;

    // разговор
    String who;
    final String[] lines = new String[16];
    int nLines;
    int page;
    static final int PAGE = 3;

    // меню и экраны
    int cur;
    int top;
    int sub;
    int sel;
    int backMode;
    String toast;
    int toastT;
    int innPrice;
    /** Вопрос: 0 - постой (Да/Нет), 1 - награда Овсея. */
    int askKind;
    String[] askOpt = YN;
    /** Пункты заставки (номера T_*) и их число. */
    final int[] titleOpt = new int[3];
    int titleN;
    /** Сложность выбирается для новой игры (false) или нового круга (true). */
    boolean diffNgp;
    /** Сохранение есть, но не читается (чужая версия или битое). */
    boolean saveBad;
    /** Последнее сохранение - пройденный сказ: можно начать новый круг. */
    boolean ngpReady;
    /** Житель, с которым говорили, и куда он смотрит (поворачивается к герою). */
    int faceNpc = -1, faceDir;
    final int[] shop = new int[12];
    int shopN;

    // бой
    int btWait;
    int resI;

    boolean hasSave;
    byte[] lastSave;
    /** Игрок выбрал «Выйти в меню». */
    boolean quit;
    /** Курсор выбора героя в «Предметах». */
    int hc;

    Engine(Font font, int textW, long seed) {
        this.font = font;
        this.textW = textW;
        rnd = new Random(seed);
        lastSave = Save.load(KEY);
        checkSave();
        Party l = Party.load(lastSave);
        eco = l != null && (l.flags & Party.F_ECO) != 0;
        mode = M_TITLE;
    }

    /** Что показать на заставке: есть ли сохранение, читается ли, пройден ли сказ. */
    void checkSave() {
        Party l = Party.load(lastSave);
        hasSave = l != null;
        saveBad = lastSave != null && l == null;
        ngpReady = l != null && l.stage >= 5;
        titleN = 0;
        titleOpt[titleN++] = T_NEW;
        if (hasSave) {
            titleOpt[titleN++] = T_CONT;
        }
        if (ngpReady) {
            titleOpt[titleN++] = T_NGP;
        }
    }

    // ---------- Текст ----------
    /** Разбить текст по словам на строки шириной не больше w пикселей. */
    int wrap(String s, String[] out, int w) {
        int n = 0, start = 0, len = s.length();
        while (start < len && n < out.length) {
            while (start < len && s.charAt(start) == ' ') {
                start++;
            }
            if (start >= len) {
                break;
            }
            int fit = -1, i = start;
            while (true) {
                int sp = s.indexOf(' ', i);
                if (sp < 0) {
                    sp = len;
                }
                if (fit >= 0 && font.stringWidth(s.substring(start, sp)) > w) {
                    break;
                }
                fit = sp;
                if (sp >= len) {
                    break;
                }
                i = sp + 1;
            }
            out[n++] = s.substring(start, fit);
            start = fit;
        }
        return n;
    }

    void say(String name, String text) {
        who = name;
        nLines = wrap(text, lines, textW);
        page = 0;
        mode = M_TALK;
    }

    private void sayText(String s) {
        int bar = s.indexOf('|');
        say(bar <= 0 ? null : s.substring(0, bar), s.substring(bar + 1));
    }

    void note(String s) {
        toast = s;
        toastT = 30;
    }

    // ---------- Очередь сценки ----------
    void push(int op, int arg) {
        if (qn + 2 <= q.length) {
            q[qn++] = op;
            q[qn++] = arg;
        }
    }

    /** Выполнять команды, пока не встретится та, что ждёт игрока (текст, бой, лавка...). */
    void run() {
        while (qi < qn) {
            int op = q[qi++], a = q[qi++];
            if (op == OP_SAY) {
                sayText(Story.T[a]);
                return;
            } else if (op == OP_BATTLE) {
                startBattle(Data.FIXED[a], false);
                return;
            } else if (op == OP_SHOP) {
                mode = M_SHOP;
                sub = 0;
                cur = 0;
                return;
            } else if (op == OP_INN) {
                innPrice = a;
                askKind = 0;
                askOpt = YN;
                mode = M_ASK;
                cur = 0;
                return;
            } else if (op == OP_JOIN) {
                p.join(a);
                say(null, Data.HERO[a] + (a == 1 ? " вступила" : " вступил") + " в отряд!");
                return;
            } else if (op == OP_STAGE) {
                p.stage = a;
            } else if (op == OP_GIVE) {
                int it = a / 100, c = a % 100;
                p.items[it] += c;
                say(null, "Получено: " + Data.IT_NAME[it] + (c > 1 ? " x" + c : "") + ".");
                return;
            } else if (op == OP_GOLD) {
                p.gold += a;
                say(null, "Получено монет: " + a + ".");
                return;
            } else if (op == OP_HEAL) {
                p.restoreAll();
            } else if (op == OP_FLAG) {
                p.flags |= 1 << a;
            } else if (op == OP_CHOICE) {
                askKind = 1;
                askOpt = Story.CHOICE;
                mode = M_ASK;
                cur = 0;
                return;
            } else if (op == OP_END) {
                qn = 0;
                qi = 0;
                saveGame();
                mode = M_END;
                page = 0;
                return;
            }
        }
        qn = 0;
        qi = 0;
        mode = M_MAP;
    }

    boolean busy() {
        return qi < qn;
    }

    // ---------- Игра ----------
    void newGame() {
        newGame(1);
    }

    /** Новая игра со сложностью d (0..2). */
    void newGame(int d) {
        start(new Party(), d);
    }

    /**
     * Новый круг: уровни, опыт и снаряжение героев, предметы и половина монет переходят из пройденного
     * сказа; оберег и побочный сказ - заново. Враги на круге крепче (Data.NGP_*).
     */
    boolean newGamePlus(int d) {
        Party l = Party.load(lastSave);
        if (l == null || l.stage < 5) {
            return false;
        }
        Party q = new Party();
        for (int h = 0; h < 3; h++) {
            q.lv[h] = l.lv[h];
            q.xp[h] = l.xp[h];
            q.wpn[h] = l.wpn[h];
            q.arm[h] = l.arm[h];
        }
        for (int i = 0; i < Data.N_ITEMS; i++) {
            q.items[i] = l.items[i];
        }
        q.items[Data.IT_CHARM] = 0;
        q.ngp = l.ngp + 1;
        q.gold = l.gold / 2;
        start(q, d);
        return true;
    }

    private void start(Party np, int d) {
        p = np;
        p.diff = d;
        if (eco) {
            p.flags |= Party.F_ECO;
        }
        p.join(0);
        p.map = World.VILLAGE;
        p.x = 3;
        p.y = 10;
        p.dir = 0;
        p.gold += 10;
        qn = 0;
        qi = 0;
        bt = null;
        sinceBattle = 0;
        banner = 40;
        faceNpc = -1;
        Story.intro(this);
        run();
    }

    boolean continueGame() {
        Party l = Party.load(lastSave);
        if (l == null) {
            return false;
        }
        p = l;
        eco = (p.flags & Party.F_ECO) != 0;
        qn = 0;
        qi = 0;
        bt = null;
        mode = M_MAP;
        banner = 40;
        sinceBattle = 0;
        return true;
    }

    boolean saveGame() {
        if (p == null) {
            return false;
        }
        lastSave = p.save();
        checkSave();
        return Save.store(KEY, lastSave);
    }

    /** Можно ли сохранить при выходе: не в бою, не на заставке и не на экране гибели. */
    boolean canAutosave() {
        return p != null && mode != M_TITLE && mode != M_BATTLE && mode != M_OVER && mode != M_END;
    }

    int npcAt(int m, int x, int y) {
        for (int i = 0; i < World.NPC.length; i++) {
            int[] n = World.NPC[i];
            if (n[0] == m && n[1] == x && n[2] == y && Story.visible(i, p)) {
                return i;
            }
        }
        return -1;
    }

    /** Шаг в сторону d (0 вниз, 1 вверх, 2 влево, 3 вправо). true - отряд сдвинулся. */
    boolean tryMove(int d) {
        p.dir = d;
        int nx = p.x + World.DX[d], ny = p.y + World.DY[d];
        int ex = World.exitAt(p.map, nx, ny);
        if (ex >= 0 && Story.blockExit(this, ex)) {
            run();
            return false;
        }
        if (ex < 0 && (World.solid(World.tile(p.map, nx, ny)) || npcAt(p.map, nx, ny) >= 0)) {
            return false;
        }
        p.x = nx;
        p.y = ny;
        p.steps++;
        anim = STEP;
        frame ^= 1;
        if (ex >= 0) {
            int[] e = World.EXIT[ex];
            p.map = e[3];
            p.x = e[4];
            p.y = e[5];
            p.dir = e[6];
            anim = 0;
            banner = 40;
            sinceBattle = 0;
            return true;
        }
        sinceBattle++;
        int rate = World.ENC[p.map];
        if (World.tile(p.map, p.x, p.y) == '_') {
            rate /= 2;
        }
        if (rate > 0 && sinceBattle > 4 && (rnd.nextInt() >>> 1) % 100 < rate) {
            int[][] g = p.map == World.CAVE ? Data.CAVE : Data.FOREST;
            int cnt = p.map == World.FOREST && p.stage < 2 ? Data.EARLY : g.length;
            startBattle(g[(rnd.nextInt() >>> 1) % cnt], true);
        }
        return true;
    }

    /** Говорить с тем, кто стоит впереди. */
    boolean interact() {
        int fx = p.x + World.DX[p.dir], fy = p.y + World.DY[p.dir];
        int id = npcAt(p.map, fx, fy);
        if (id < 0 && World.tile(p.map, fx, fy) == 'k') {
            id = 4; // через прилавок - к Марфе
        }
        if (id < 0) {
            return false;
        }
        faceNpc = id;
        faceDir = p.dir == 0 ? 1 : p.dir == 1 ? 0 : p.dir == 2 ? 3 : 2;
        Story.talk(this, id);
        return true;
    }

    void startBattle(int[] group, boolean canRun) {
        bt = new Battle(p, group, rnd, canRun, p.map == World.CAVE);
        p.battles++;
        mode = M_BATTLE;
        btWait = 0;
        resI = -1;
        flash = 8;
        held = 0;
    }

    /** Показать следующее сообщение боя (по таймеру или по клавише). */
    void battleAdvance() {
        btWait = 0;
        int s = bt.state;
        if (s == Battle.ACT) {
            bt.next();
        } else if (s == Battle.WIN) {
            resI++;
            if (resI >= bt.resN) {
                bt = null;
                sinceBattle = 0;
                run();
            }
        } else if (s == Battle.LOSE) {
            mode = M_OVER;
            bt = null;
            qn = 0;
            qi = 0;
        } else if (s == Battle.FLED) {
            bt = null;
            sinceBattle = 0;
            qn = 0;
            qi = 0;
            mode = M_MAP;
        }
    }

    /** После гибели: загрузить сохранение, все живы, половина монет пропала. */
    void revive() {
        if (!continueGame()) {
            newGame();
            return;
        }
        p.restoreAll();
        int loss = p.gold / Data.DIFF_LOSS[p.diff];
        p.gold -= loss;
        note(loss > 0 ? "Пропало монет: " + loss : "Отряд снова в пути");
    }

    // ---------- Лавка ----------
    /** Список товаров: 0..2 - припасы, 100+h - оружие герою h, 200+h - доспех. */
    void fillShop() {
        shopN = 0;
        int maxT = p.stage >= 3 ? (p.ngp > 0 ? 3 : 2) : 1;
        if (sub == 1) {
            for (int i = 0; i <= Data.IT_WATER; i++) {
                shop[shopN++] = i;
            }
            for (int h = 0; h < 3; h++) {
                if (p.has[h] && p.wpn[h] < maxT) {
                    shop[shopN++] = 100 + h;
                }
            }
            for (int h = 0; h < 3; h++) {
                if (p.has[h] && p.arm[h] < maxT) {
                    shop[shopN++] = 200 + h;
                }
            }
        } else {
            for (int i = 0; i < Data.N_ITEMS; i++) {
                if (p.items[i] > 0 && Data.IT_SELL[i] > 0) {
                    shop[shopN++] = i;
                }
            }
        }
        if (cur >= shopN) {
            cur = Math.max(0, shopN - 1);
        }
    }

    String shopName(int c) {
        if (c >= 200) {
            return Data.ARM[p.arm[c - 200] + 1];
        }
        if (c >= 100) {
            return Data.WPN[c - 100][p.wpn[c - 100] + 1];
        }
        return Data.IT_NAME[c];
    }

    int shopPrice(int c) {
        if (c >= 200) {
            return Data.ARM_PRICE[p.arm[c - 200] + 1];
        }
        if (c >= 100) {
            return Data.WPN_PRICE[p.wpn[c - 100] + 1];
        }
        return sub == 1 ? Data.IT_BUY[c] : Data.IT_SELL[c];
    }

    String shopInfo(int c) {
        if (c >= 200) {
            return Data.HERO[c - 200] + ": защита +" + (Data.ARM_DEF[p.arm[c - 200] + 1] - Data.ARM_DEF[p.arm[c - 200]]);
        }
        if (c >= 100) {
            int h = c - 100;
            return Data.HERO[h] + ": атака +" + (Data.WPN_ATK[h][p.wpn[h] + 1] - Data.WPN_ATK[h][p.wpn[h]]);
        }
        return sub == 1 ? Data.IT_INFO[c] : "В сумке: " + p.items[c];
    }

    /** Купить товар c. true - куплено. */
    boolean buy(int c) {
        int price = shopPrice(c);
        if (!p.buy(price)) {
            note("Не хватает монет");
            return false;
        }
        String name = shopName(c);
        if (c >= 200) {
            p.arm[c - 200]++;
        } else if (c >= 100) {
            p.wpn[c - 100]++;
        } else {
            p.items[c]++;
        }
        note("Куплено: " + name);
        fillShop();
        return true;
    }

    // ---------- Клавиши ----------
    void key(int k) {
        switch (mode) {
            case M_TITLE:
                keyTitle(k);
                break;
            case M_MAP:
                keyMap(k);
                break;
            case M_TALK:
                if (k == K_OK || k == K_BACK || k == K_MENU) {
                    if ((page + 1) * PAGE < nLines) {
                        page++;
                    } else {
                        run();
                    }
                }
                break;
            case M_ASK:
                if (k == K_UP || k == K_DOWN || k == K_LEFT || k == K_RIGHT) {
                    cur ^= 1;
                } else if (askKind == 1) {
                    if (k == K_OK) {
                        choose(cur);
                    }
                } else if (k == K_OK || k == K_BACK) {
                    if (k == K_OK && cur == 0) {
                        if (p.buy(innPrice)) {
                            p.restoreAll();
                            sayText(Story.T[13]);
                        } else {
                            sayText(Story.T[14]);
                        }
                    } else {
                        run();
                    }
                }
                break;
            case M_MENU:
                if (k == K_UP) {
                    cur = (cur + MENU.length - 1) % MENU.length;
                } else if (k == K_DOWN) {
                    cur = (cur + 1) % MENU.length;
                } else if (k == K_BACK || k == K_MENU) {
                    mode = M_MAP;
                } else if (k == K_OK) {
                    menuPick(cur);
                }
                break;
            case M_STATUS:
                if (k == K_LEFT || k == K_RIGHT || k == K_UP || k == K_DOWN) {
                    int d = (k == K_LEFT || k == K_UP) ? 2 : 1;
                    for (int i = 0; i < 3; i++) {
                        sel = (sel + d) % 3;
                        if (p.has[sel]) {
                            break;
                        }
                    }
                } else if (k == K_BACK || k == K_OK || k == K_MENU) {
                    back();
                }
                break;
            case M_ITEMS:
                keyItems(k);
                break;
            case M_HELP:
                if (k == K_OK || k == K_RIGHT || k == K_DOWN) {
                    if (++page >= Story.HELP.length) {
                        back();
                    }
                } else if (k == K_LEFT || k == K_UP) {
                    page = Math.max(0, page - 1);
                } else if (k == K_BACK || k == K_MENU) {
                    back();
                }
                break;
            case M_SHOP:
                keyShop(k);
                break;
            case M_BATTLE:
                if (flash > 0) {
                    return;
                }
                if (bt.state == Battle.CHOOSE) {
                    bt.key(k == K_MENU ? K_OK : k);
                    if (bt.state == Battle.ACT) {
                        battleAdvance();
                    }
                } else if (k == K_OK || k == K_BACK || k == K_MENU) {
                    battleAdvance();
                }
                break;
            case M_OVER:
                if (k == K_OK) {
                    revive();
                }
                break;
            case M_END:
                if (k == K_OK) {
                    if (++page > Story.END.length) {
                        mode = M_TITLE;
                        cur = 0;
                        p = null;
                    }
                }
                break;
            case M_DIFF:
                if (k == K_UP) {
                    cur = (cur + 2) % 3;
                } else if (k == K_DOWN) {
                    cur = (cur + 1) % 3;
                } else if (k == K_BACK || k == K_MENU) {
                    mode = M_TITLE;
                    cur = 0;
                } else if (k == K_OK) {
                    if (!diffNgp || !newGamePlus(cur)) {
                        newGame(cur);
                    }
                }
                break;
            default:
                break;
        }
    }

    private void back() {
        mode = backMode;
    }

    private void keyTitle(int k) {
        int n = titleN;
        if (k == K_UP) {
            cur = (cur + n - 1) % n;
        } else if (k == K_DOWN) {
            cur = (cur + 1) % n;
        } else if (k == K_OK) {
            int o = titleOpt[Math.min(cur, n - 1)];
            if (o == T_CONT && continueGame()) {
                return;
            }
            diffNgp = o == T_NGP;
            mode = M_DIFF;
            cur = 1;
        }
    }

    /** Награда Овсея: 0 - оберег (надевается на Мирона, если ни на ком нет), 1 - мёд и монеты. */
    private void choose(int c) {
        if (c == 0) {
            p.items[Data.IT_CHARM]++;
            if (p.charm < 0) {
                p.charm = 0;
            }
            say(null, "Получено: Оберег. " + Story.T[53].substring(1));
        } else {
            p.items[Data.IT_HONEY] += 4;
            p.gold += 80;
            say(null, "Получено: Мёд x4 и 80 монет.");
        }
    }

    private void keyMap(int k) {
        if (anim > 0) {
            return;
        }
        if (k >= K_UP && k <= K_RIGHT) {
            tryMove(k == K_DOWN ? 0 : k == K_UP ? 1 : k == K_LEFT ? 2 : 3);
        } else if (k == K_OK) {
            interact();
        } else if (k == K_BACK) {
            mode = M_MENU;
            cur = 0;
        } else if (k == K_MENU) {
            openStatus(M_MAP);
        }
    }

    private void openStatus(int from) {
        backMode = from;
        sel = 0;
        mode = M_STATUS;
    }

    private void menuPick(int i) {
        if (i == 0) {
            openStatus(M_MENU);
        } else if (i == 1) {
            backMode = M_MENU;
            mode = M_ITEMS;
            sel = 0;
            sub = 0;
            top = 0;
        } else if (i == 2) {
            note(saveGame() ? "Сохранено" : "Не сохранилось!");
        } else if (i == 3) {
            backMode = M_MENU;
            mode = M_HELP;
            page = 0;
        } else if (i == MENU_ECO) {
            eco = !eco;
            p.flags = eco ? p.flags | Party.F_ECO : p.flags & ~Party.F_ECO;
            note(eco ? "Экономия: вкл" : "Экономия: выкл");
        } else {
            quit = true; // RpgGame увидит и выйдет в меню сборника
        }
    }

    /** Предметы в сумке (только те, что есть), sel - курсор, sub=1 - выбор героя. */
    int itemCount() {
        shopN = 0;
        for (int i = 0; i < Data.N_ITEMS; i++) {
            if (p.items[i] > 0) {
                shop[shopN++] = i;
            }
        }
        return shopN;
    }

    private void keyItems(int k) {
        int n = itemCount();
        if (sub == 0) {
            if (n == 0) {
                if (k == K_OK || k == K_BACK || k == K_MENU) {
                    back();
                }
                return;
            }
            if (sel >= n) {
                sel = n - 1;
            }
            if (k == K_UP) {
                sel = (sel + n - 1) % n;
            } else if (k == K_DOWN) {
                sel = (sel + 1) % n;
            } else if (k == K_BACK || k == K_MENU) {
                back();
            } else if (k == K_OK) {
                if (shop[sel] <= Data.IT_WATER || shop[sel] == Data.IT_CHARM) {
                    sub = 1;
                    hc = 0;
                } else {
                    note("Это на продажу");
                }
            }
        } else {
            if (k == K_UP || k == K_DOWN || k == K_LEFT || k == K_RIGHT) {
                int d = (k == K_UP || k == K_LEFT) ? 2 : 1;
                for (int i = 0; i < 3; i++) {
                    hc = (hc + d) % 3;
                    if (p.has[hc]) {
                        break;
                    }
                }
            } else if (k == K_BACK || k == K_MENU) {
                sub = 0;
            } else if (k == K_OK) {
                int it = shop[sel];
                int v = p.use(it, hc);
                note(v < 0 ? "Не подействует" : it == Data.IT_CHARM ? "Оберег у: " + Data.HERO[hc] : Data.HERO[hc] + " +" + v);
                if (itemCount() == 0 || p.items[it] == 0) {
                    sub = 0;
                }
            }
        }
    }

    private void keyShop(int k) {
        if (sub == 0) {
            if (k == K_UP || k == K_LEFT) {
                cur = (cur + 2) % 3;
            } else if (k == K_DOWN || k == K_RIGHT) {
                cur = (cur + 1) % 3;
            } else if (k == K_BACK || (k == K_OK && cur == 2)) {
                run();
            } else if (k == K_OK) {
                sub = cur + 1;
                cur = 0;
                top = 0;
                fillShop();
            }
            return;
        }
        fillShop();
        if (k == K_BACK || k == K_MENU) {
            cur = sub - 1;
            sub = 0;
        } else if (shopN == 0) {
            return;
        } else if (k == K_UP) {
            cur = (cur + shopN - 1) % shopN;
        } else if (k == K_DOWN) {
            cur = (cur + 1) % shopN;
        } else if (k == K_OK) {
            int c = shop[cur];
            if (sub == 1) {
                buy(c);
            } else if (p.sell(c)) {
                note("Продано: " + Data.IT_NAME[c]);
                fillShop();
            }
        }
    }

    /** Кадр (~60 мс): анимация шага, удержание клавиш, таймеры боя. */
    void tick() {
        tick++;
        if (toastT > 0) {
            toastT--;
        }
        if (banner > 0) {
            banner--;
        }
        if (mode == M_MAP) {
            if (anim > 0) {
                anim--;
            }
            if (anim == 0 && held != 0 && mode == M_MAP) {
                keyMap(held);
            }
        } else if (mode == M_BATTLE) {
            if (flash > 0) {
                flash--;
            } else if (bt != null && bt.state != Battle.CHOOSE) {
                if (++btWait >= WAIT) {
                    battleAdvance();
                }
            }
        }
    }
}
