package games.rogue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Vector;

/**
 * Состояние похода и все правила: ходы героя, бой, предметы, ИИ чудищ, сохранение.
 * Экрана не знает - его можно гонять в тестах и ботом без телефона.
 * Каждое действие героя, тратящее ход, заканчивается endTurn(): яд/лечение, поле зрения,
 * карта расстояний, ходы чудищ, появление новых чудищ.
 */
final class World {
    static final int MAX_INV = 10, FOV_R = 6, SMELL = 8, LOG_MAX = 40;
    /** Старый формат сохранения 'ROG1' (читается и переводится в новый). */
    static final int MAGIC = 0x524F4731;
    /** Новый формат: 'ROGV' + байт версии. */
    static final int MAGIC_V = 0x524F4756, VERSION = 2;

    /** Происхождение героя: открываются между походами (см. Top.unlocked). */
    static final String[] CLS = {"Странник", "Ратник", "Знахарка", "Лазутчик"};
    static final String[] CLS_DESC = {
        "нож, стёганка, живая вода",
        "топор, кожанка, +4 ОЗ, без зелий",
        "две живых воды, знает все зелья, -2 ОЗ",
        "нож +1, кольцо тени, свиток переноса, -2 ОЗ",
    };

    /** События хода для экрана (вспышки, числа урона): вид, x, y, значение. Не сохраняются. */
    static final int EV_HIT = 1, EV_HURT = 2, EV_MISS = 3, EV_KILL = 4, EV_HEAL = 5, EV_SHOT = 6, EV_BOLT = 7;
    final int[] ev = new int[64];
    int evN;

    final int seed;
    final Rng rng;
    Level lv;
    int depth, turn;
    /** Происхождение и день «похода дня» (0 - обычный поход). */
    int cls, day;
    // герой
    int hx, hy, hp, maxHp, lvl = 1, xp, str, gold, poison, sleep, detect, kills;
    Item weapon, armor, ring;
    /** Ходов с надетым кольцом (для опознания). */
    int ringTurns;
    final Vector inv = new Vector();
    /** Биты опознанных подвидов зелий, свитков и колец. */
    int knownP, knownS, knownR;
    /** Подвид зелья -> индекс цвета; подвид свитка -> надпись; кольца -> материал. Из зерна игры. */
    final int[] pColor = new int[6];
    final String[] sLabel = new String[7];
    final int[] rMat = new int[5];
    boolean dead, won;
    String cause = "";
    /** Журнал сообщений (последние LOG_MAX) и общее число сообщений за игру. */
    final Vector log = new Vector();
    int logTotal;

    private static final String[] SYL = {"КА", "РУ", "ЗО", "МИ", "ТЭ", "ЛУ", "ФА", "ЁН", "ГРО", "ШИ",
        "БУ", "ЯЛ", "ПЕ", "ДОР", "ВУ", "НИ", "ХА", "СТО"};

    World(int seed) {
        this.seed = seed;
        rng = new Rng(seed * 31 + 7);
        Rng r = new Rng(seed ^ 0x5EED1234);
        for (int i = 0; i < 6; i++) {
            pColor[i] = i;
        }
        for (int i = 5; i > 0; i--) {
            int j = r.nextInt(i + 1), t = pColor[i];
            pColor[i] = pColor[j];
            pColor[j] = t;
        }
        for (int i = 0; i < 7; i++) {
            String s;
            boolean dup;
            do {
                StringBuffer b = new StringBuffer();
                int k = r.range(2, 3);
                for (int j = 0; j < k; j++) {
                    b.append(SYL[r.nextInt(SYL.length)]);
                }
                s = b.toString();
                dup = false;
                for (int j = 0; j < i; j++) {
                    dup |= sLabel[j].equals(s);
                }
            } while (dup);
            sLabel[i] = s;
        }
        // материалы колец - после зелий и свитков, чтобы старые походы опознавались как раньше
        for (int i = 0; i < 5; i++) {
            rMat[i] = i;
        }
        for (int i = 4; i > 0; i--) {
            int j = r.nextInt(i + 1), t = rMat[i];
            rMat[i] = rMat[j];
            rMat[j] = t;
        }
    }

    /** Новый поход странника. */
    static World newGame(int seed) {
        return newGame(seed, 0);
    }

    /** Новый поход: снаряжение по происхождению, первая глубина. */
    static World newGame(int seed, int cls) {
        World w = new World(seed);
        w.cls = cls;
        w.hp = w.maxHp = cls == 1 ? 24 : cls >= 2 ? 18 : 20;
        w.weapon = new Item(Item.WEAPON, cls == 1 ? 2 : 0);
        if (cls == 3) {
            w.weapon.plus = 1;
        }
        w.armor = new Item(Item.ARMOR, cls == 1 ? 1 : 0);
        w.inv.addElement(w.weapon);
        w.inv.addElement(w.armor);
        if (cls != 1) {
            Item p = new Item(Item.POTION, 0);
            p.num = cls == 2 ? 2 : 1;
            w.inv.addElement(p);
            w.knownP = cls == 2 ? 63 : 1;
        }
        if (cls == 3) {
            w.ring = new Item(Item.RING, Item.SHADOW);
            w.inv.addElement(w.ring);
            w.knownR = 1 << Item.SHADOW;
            w.inv.addElement(new Item(Item.SCROLL, 1));
            w.knownS = 2;
        }
        w.enter(1);
        w.msg("Найдите цвет папоротника на 10-й глубине!");
        return w;
    }

    void enter(int d) {
        depth = d;
        lv = new Level();
        Gen.make(lv, Gen.levelSeed(seed, d), d);
        hx = lv.startX;
        hy = lv.startY;
        see();
        lv.distMap(hx, hy);
    }

    /** Радиус зрения: в грибницах темно (4), кольцо зоркости +2. */
    int fovR() {
        return (lv.theme == Level.T_CAVE ? 4 : FOV_R) + (wearing(Item.SIGHT) ? 2 : 0);
    }

    /** Пересчитать поле зрения (в грибницах освещённое видно до 8 клеток). */
    void see() {
        int r = fovR();
        Fov.compute(lv, hx, hy, r, lv.theme == Level.T_CAVE ? Math.max(r, 8) : r);
    }

    boolean wearing(int sub) {
        return ring != null && ring.sub == sub;
    }

    void msg(String s) {
        log.addElement(s);
        logTotal++;
        if (log.size() > LOG_MAX) {
            log.removeElementAt(0);
        }
    }

    /** Событие для экрана; переполнение не страшно - просто без вспышки. */
    void ev(int kind, int x, int y, int v) {
        if (evN < ev.length - 4) {
            ev[evN++] = kind;
            ev[evN++] = x;
            ev[evN++] = y;
            ev[evN++] = v;
        }
    }

    // ---------------- названия ----------------

    boolean known(Item it) {
        return it.kind == Item.POTION ? (knownP & (1 << it.sub)) != 0
            : it.kind == Item.SCROLL ? (knownS & (1 << it.sub)) != 0
            : it.kind == Item.RING ? (knownR & (1 << it.sub)) != 0 : true;
    }

    String name(Item it) {
        String s;
        switch (it.kind) {
            case Item.GOLD:
                return it.num + " золотых";
            case Item.POTION:
                s = known(it) ? Item.PNAME[it.sub] : Item.PCOLOR[pColor[it.sub]] + " зелье";
                break;
            case Item.SCROLL:
                s = known(it) ? Item.SNAME[it.sub] : "Свиток «" + sLabel[it.sub] + "»";
                break;
            case Item.WEAPON:
                s = Item.WNAME[it.sub] + plus(it.plus);
                break;
            case Item.ARMOR:
                s = Item.ANAME[it.sub] + plus(it.plus);
                break;
            case Item.RING:
                return known(it) ? Item.RNAME[it.sub] : Item.RMAT[rMat[it.sub]] + " кольцо";
            case Item.NEEDLE:
                return "Кощеева игла";
            default:
                return "Цвет папоротника";
        }
        return it.num > 1 ? s + " x" + it.num : s;
    }

    private static String plus(int p) {
        return p > 0 ? " +" + p : p < 0 ? " " + p : "";
    }

    /** Короткое описание для сумки. */
    String desc(Item it) {
        switch (it.kind) {
            case Item.POTION:
                return known(it) ? Item.PDESC[it.sub] : "не опознано";
            case Item.SCROLL:
                return known(it) ? Item.SDESC[it.sub] : "не опознано";
            case Item.WEAPON:
                return "урон " + (Item.WMIN[it.sub] + it.plus) + "-" + (Item.WMAX[it.sub] + it.plus)
                    + (it == weapon ? ", в руках" : "");
            case Item.ARMOR:
                return "защита " + (Item.AVAL[it.sub] + it.plus) + (it == armor ? ", надето" : "");
            case Item.RING:
                return (known(it) ? Item.RDESC[it.sub] : "не опознано") + (it == ring ? ", надето" : "");
            case Item.NEEDLE:
                return "сломать при Кощее";
            default:
                return "";
        }
    }

    /** «Живая вода» -> «живая вода» (Character.toLowerCase в CLDC не знает кириллицу). */
    static String lowerFirst(String s) {
        char c = s.charAt(0);
        if (c >= 'А' && c <= 'Я') {
            c = (char) (c + 32);
        } else if (c == 'Ё') {
            c = 'ё';
        }
        return c + s.substring(1);
    }

    // ---------------- бой ----------------

    /** Шанс попасть в процентах: 55 + 5 * (атака - защита), от 10 до 95. */
    static int hitChance(int att, int def) {
        int c = 55 + 5 * (att - def);
        return c < 10 ? 10 : c > 95 ? 95 : c;
    }

    int heroAtt() {
        return lvl + str + (weapon != null ? weapon.plus : 0) - (wearing(Item.CURSE) ? 2 : 0);
    }

    int heroArmor() {
        return armor != null ? Item.AVAL[armor.sub] + armor.plus : 0;
    }

    int dmgMin() {
        return (weapon != null ? Item.WMIN[weapon.sub] + weapon.plus : 1) + str + lvl / 3 + (wearing(Item.MIGHT) ? 2 : 0);
    }

    int dmgMax() {
        return (weapon != null ? Item.WMAX[weapon.sub] + weapon.plus : 2) + str + lvl / 3 + (wearing(Item.MIGHT) ? 2 : 0);
    }

    /** Броня поглощает 0..броня/2 урона. */
    int absorb(int armour) {
        return armour > 1 ? rng.nextInt(armour / 2 + 1) : 0;
    }

    void heroAttack(Monster m) {
        m.asleep = false;
        if (m.hidden) {
            m.hidden = false;
            msg("Вы натыкаетесь на " + Monster.ACC[m.type] + "!");
        }
        int roll = rng.nextInt(100);
        if (roll >= hitChance(heroAtt(), Monster.DEF[m.type])) {
            msg("Вы промахиваетесь.");
            ev(EV_MISS, m.x, m.y, 0);
            return;
        }
        int d = rng.range(dmgMin(), dmgMax()) - absorb(Monster.DEF[m.type]);
        boolean crit = roll < 5;
        if (crit) {
            d *= 2;
        }
        if (d < 1) {
            d = 1;
        }
        m.hp -= d;
        ev(EV_HIT, m.x, m.y, d);
        if (m.hp <= 0) {
            msg("Вы убили " + Monster.ACC[m.type] + "!");
            kill(m);
        } else {
            msg((crit ? "Вы сокрушаете " : "Вы бьёте ") + Monster.ACC[m.type] + ": -" + d + ".");
            if (m.has(Monster.SPLIT)) {
                split(m);
            }
        }
    }

    /** Игоша делится: половина здоровья уходит в новую на соседнюю свободную клетку. */
    private void split(Monster m) {
        if (m.hp < 4 || lv.mons.size() >= 16) {
            return;
        }
        for (int k = 0; k < 8; k++) {
            int nx = m.x + Level.DX[k], ny = m.y + Level.DY[k];
            if (lv.mwalk(nx, ny) && lv.monAt(nx, ny) == null && (nx != hx || ny != hy)) {
                Monster c = new Monster(m.type, nx, ny);
                c.hp = m.hp / 2;
                m.hp -= c.hp;
                lv.mons.addElement(c);
                msg(Monster.NAME[m.type] + " делится надвое!");
                return;
            }
        }
    }

    private void hurtHero(Monster m, int d, String verb) {
        hp -= d;
        msg(Monster.NAME[m.type] + " " + verb + ": -" + d + ".");
        ev(EV_HURT, hx, hy, d);
        if (hp <= 0) {
            die(Monster.NAME[m.type]);
        }
    }

    void hitHero(Monster m) {
        boolean surprise = m.hidden;
        if (surprise) {
            m.hidden = false;
            msg(Monster.NAME[m.type] + " выскакивает из тени!");
        }
        int roll = rng.nextInt(100);
        if (roll >= hitChance(Monster.ATT[m.type], heroArmor())) {
            msg(Monster.NAME[m.type] + " промахивается.");
            ev(EV_MISS, hx, hy, 0);
            return;
        }
        int d = rng.range(Monster.DMIN[m.type], Monster.DMAX[m.type]) - absorb(heroArmor());
        if (roll < 5 || surprise) {
            d *= 2;
        }
        if (d < 1) {
            d = 1;
        }
        hurtHero(m, d, "бьёт вас");
        if (dead) {
            return;
        }
        if (m.has(Monster.DRAIN)) {
            m.hp = Math.min(m.maxHp, m.hp + d);
        }
        if (m.has(Monster.POISON) && rng.chance(40)) {
            poison += rng.range(3, 6);
            msg("Вас отравили!");
        }
        if (m.has(Monster.WITHER) && maxHp > 10 && rng.chance(30)) {
            maxHp--;
            if (hp > maxHp) {
                hp = maxHp;
            }
            msg(Monster.NAME[m.type] + " тянет из вас силы!");
        }
        if (m.has(Monster.THIEF) && gold > 0) {
            int g = Math.min(gold, rng.range(10, 10 + 15 * depth));
            gold -= g;
            m.stolen += g;
            msg(Monster.NAME[m.type] + " крадёт " + g + " золотых!");
            int p = randomFloor(false, 6);
            if (p >= 0) {
                m.x = Level.PX[p];
                m.y = Level.PY[p];
            }
        }
    }

    void shoot(Monster m) {
        String v = Monster.SHOT[m.type];
        ev(EV_SHOT, m.x, m.y, 0);
        if (rng.nextInt(100) >= hitChance(Monster.ATT[m.type], heroArmor())) {
            msg(Monster.NAME[m.type] + " " + v + " - мимо.");
            ev(EV_MISS, hx, hy, 0);
            return;
        }
        int d = rng.range(Monster.DMIN[m.type], Monster.DMAX[m.type]) - absorb(heroArmor());
        hurtHero(m, d < 1 ? 1 : d, v);
    }

    boolean hasNeedle() {
        for (int i = 0; i < inv.size(); i++) {
            if (((Item) inv.elementAt(i)).kind == Item.NEEDLE) {
                return true;
            }
        }
        return false;
    }

    void kill(Monster m) {
        // Кощей без иглы рассыпается и встаёт снова (один раз)
        if (m.has(Monster.BOSS) && m.lives > 0 && !hasNeedle()) {
            m.lives--;
            m.hp = m.maxHp / 2;
            int p = randomFloor(false, 6);
            if (p >= 0) {
                m.x = Level.PX[p];
                m.y = Level.PY[p];
            }
            msg("Кощей рассыпается прахом... и встаёт снова! Смерть его - в игле.");
            ev(EV_KILL, m.x, m.y, 0);
            return;
        }
        lv.mons.removeElement(m);
        kills++;
        ev(EV_KILL, m.x, m.y, 0);
        Item drop = null;
        if (m.stolen > 0) {
            drop = new Item(Item.GOLD, 0);
            drop.num = m.stolen;
        } else if (!m.has(Monster.BOSS) && rng.chance(18)) {
            drop = Gen.randomItem(rng, depth);
        }
        if (drop != null) {
            drop.x = m.x;
            drop.y = m.y;
            lv.items.addElement(drop);
        }
        gainXp(Monster.XP[m.type]);
    }

    /** Опыт (всего) для перехода с уровня l на l+1: 20, 60, 120, 200, 300, 420, ... */
    static int xpNeed(int l) {
        return 10 * l * (l + 1);
    }

    void gainXp(int n) {
        xp += n;
        while (xp >= xpNeed(lvl) && lvl < 20) {
            lvl++;
            int add = rng.range(4, 7);
            maxHp += add;
            hp += add;
            msg("Новый уровень: " + lvl + "!");
        }
    }

    void die(String why) {
        hp = 0;
        dead = true;
        cause = why;
        msg("Вы погибли...");
    }

    int score() {
        return gold + 100 * depth + xp + (won ? 5000 : 0);
    }

    // ---------------- действия героя (true - ход потрачен) ----------------

    boolean move(int dx, int dy) {
        if (dead || won) {
            return false;
        }
        int nx = hx + dx, ny = hy + dy;
        if (!lv.canStep(hx, hy, dx, dy)) {
            msg("В дверь - только прямо.");
            return false;
        }
        Monster m = lv.monAt(nx, ny);
        if (m != null) {
            heroAttack(m);
            endTurn();
            return true;
        }
        int c = lv.at(nx, ny);
        if (c == Level.DOOR) {
            lv.t[ny * Level.W + nx] = Level.ODOOR;
            msg("Вы открываете дверь.");
            endTurn();
            return true;
        }
        if (!Level.walkT(c)) {
            return false;
        }
        hx = nx;
        hy = ny;
        Item it = lv.itemAt(hx, hy);
        if (it != null && it.kind == Item.GOLD) {
            gold += it.num;
            lv.items.removeElement(it);
            msg("Золото: +" + it.num + ".");
            it = lv.itemAt(hx, hy);
        }
        if (it != null) {
            msg("Здесь: " + name(it) + ". (5 - взять)");
        }
        if (c == Level.STAIRS) {
            msg("Лестница вниз. (# - спуск)");
        }
        if (c == Level.MUD) {
            // топь: шаг стоит два хода
            endTurn();
            if (dead) {
                return true;
            }
        }
        endTurn();
        return true;
    }

    /** Клавиша 5: взять вещь, если она под ногами, иначе ждать ход. */
    boolean pickupOrWait() {
        if (dead || won) {
            return false;
        }
        Item it = lv.itemAt(hx, hy);
        if (it == null) {
            endTurn();
            return true;
        }
        return pickup(it);
    }

    boolean pickup(Item it) {
        if (it.kind == Item.FLOWER) {
            lv.items.removeElement(it);
            won = true;
            cause = "победа";
            msg("Вы сорвали цвет папоротника! Победа!");
            return true;
        }
        if (it.kind == Item.GOLD) {
            gold += it.num;
            lv.items.removeElement(it);
            msg("Золото: +" + it.num + ".");
            endTurn();
            return true;
        }
        Item st = null;
        for (int i = 0; i < inv.size(); i++) {
            Item o = (Item) inv.elementAt(i);
            if (o.stacks(it)) {
                st = o;
            }
        }
        if (st == null && inv.size() >= MAX_INV) {
            msg("Сумка полна.");
            return false;
        }
        lv.items.removeElement(it);
        if (st != null) {
            st.num += it.num;
        } else {
            inv.addElement(it);
        }
        msg("Вы берёте: " + name(it) + ".");
        if (it.kind == Item.NEEDLE) {
            msg("В игле - смерть Кощея. Сломайте её у него на глазах.");
        }
        endTurn();
        return true;
    }

    boolean descend() {
        if (dead || won) {
            return false;
        }
        if (lv.at(hx, hy) != Level.STAIRS) {
            msg("Здесь нет лестницы.");
            return false;
        }
        enter(depth + 1);
        if (depth == Gen.LAST) {
            msg(hasNeedle() ? "Глубина 10. Логово Кощея! Игла при вас." : "Глубина 10. Логово Кощея!");
        } else {
            msg("Глубина " + depth + ": " + Gen.THEME[lv.theme] + ".");
            String h = HINT[lv.theme];
            if (h != null) {
                msg(h);
            }
        }
        return true;
    }

    private static final String[] HINT = {
        null, "Топь вязкая: шаг в неё стоит двух ходов.", "Темно: вдали видно лишь у светящихся грибов.",
        "Тихо... здесь многие спят. Золота вдвое.", "Жар обжигает - не наступайте.", null,
    };

    boolean monsterInView() {
        for (int i = 0; i < lv.mons.size(); i++) {
            Monster m = (Monster) lv.mons.elementAt(i);
            if (!m.hidden && lv.isVis(m.x, m.y)) {
                return true;
            }
        }
        return false;
    }

    /** Отдых: ждать, пока не вылечимся, не появится враг или не пройдёт 200 ходов. */
    int rest() {
        int n = 0;
        while (n < 200 && !dead && (hp < maxHp || poison > 0) && !monsterInView()) {
            endTurn();
            n++;
        }
        if (n == 0) {
            msg(monsterInView() ? "Рядом враги - не до отдыха!" : "Вы и так полны сил.");
        } else if (!dead) {
            msg(monsterInView() ? "Отдых прерван: враг!" : "Вы отдохнули (" + n + " ходов).");
        }
        return n;
    }

    private void consume(Item it) {
        it.num--;
        if (it.num <= 0) {
            inv.removeElement(it);
            if (weapon == it) {
                weapon = null;
            }
            if (armor == it) {
                armor = null;
            }
        }
    }

    boolean use(Item it) {
        if (dead || won || !inv.contains(it)) {
            return false;
        }
        switch (it.kind) {
            case Item.POTION:
                quaff(it);
                break;
            case Item.SCROLL:
                read(it);
                break;
            case Item.WEAPON:
                if (weapon == it) {
                    msg("Уже в руках.");
                    return false;
                }
                weapon = it;
                msg("В руках: " + name(it) + ".");
                break;
            case Item.ARMOR:
                if (armor == it) {
                    msg("Уже надето.");
                    return false;
                }
                armor = it;
                msg("Надето: " + name(it) + ".");
                break;
            case Item.RING:
                if (!wearRing(it)) {
                    return false;
                }
                break;
            case Item.NEEDLE:
                if (!breakNeedle(it)) {
                    return false;
                }
                break;
            default:
                return false;
        }
        endTurn();
        return true;
    }

    /** Порча: кольцо тяжести (plus 0) не снять; свиток оберега ставит plus = 1. */
    boolean cursed() {
        return ring != null && ring.sub == Item.CURSE && ring.plus == 0;
    }

    /** Надеть кольцо или снять надетое. false - ход не потрачен. */
    private boolean wearRing(Item it) {
        if (ring == it) {
            if (cursed()) {
                msg("Кольцо не снимается - на нём порча!");
                return false;
            }
            ring = null;
            msg("Вы снимаете кольцо.");
            return true;
        }
        if (cursed()) {
            msg("Порченое кольцо не даёт надеть другое.");
            return false;
        }
        ring = it;
        ringTurns = 0;
        msg("Надето: " + name(it) + ".");
        int s = it.sub;
        if (s == Item.SIGHT || s == Item.MIGHT || s == Item.CURSE) {
            if ((knownR & (1 << s)) == 0) {
                knownR |= 1 << s;
                msg(s == Item.CURSE ? "Кольцо сжало палец! Это кольцо тяжести." : "Это " + lowerFirst(Item.RNAME[s]) + "!");
            }
        }
        if (s == Item.SIGHT) {
            see();
        }
        return true;
    }

    private boolean breakNeedle(Item it) {
        Monster k = null;
        for (int i = 0; i < lv.mons.size(); i++) {
            Monster m = (Monster) lv.mons.elementAt(i);
            if (m.has(Monster.BOSS) && lv.isVis(m.x, m.y)) {
                k = m;
            }
        }
        if (k == null) {
            msg("Кощея не видно - рано ломать иглу.");
            return false;
        }
        consume(it);
        k.lives = 0;
        k.hp -= 50;
        ev(EV_BOLT, k.x, k.y, 50);
        msg("Вы ломаете иглу! Кощей корчится: -50.");
        if (k.hp <= 0) {
            msg("Кощей гибнет!");
            kill(k);
        }
        return true;
    }

    private void quaff(Item it) {
        int s = it.sub;
        if ((knownP & (1 << s)) == 0) {
            knownP |= 1 << s;
            msg("Это " + lowerFirst(Item.PNAME[s]) + "!");
        }
        consume(it);
        switch (s) {
            case 0:
                hp = Math.min(maxHp, hp + Math.max(15, maxHp / 2));
                poison = 0;
                ev(EV_HEAL, hx, hy, 0);
                msg("Раны затягиваются.");
                break;
            case 1:
                str++;
                msg("Сила наполняет вас.");
                break;
            case 2:
                maxHp += 4;
                hp += 4;
                msg("Вы стали крепче.");
                break;
            case 3:
                poison += 8;
                msg("Вам дурно...");
                break;
            case 4:
                sleep = 5;
                msg("Вас клонит в сон...");
                break;
            default:
                detect = 40;
                msg("Вы чуете всех чудищ.");
        }
    }

    private void read(Item it) {
        int s = it.sub;
        if ((knownS & (1 << s)) == 0) {
            knownS |= 1 << s;
            msg("Это " + lowerFirst(Item.SNAME[s]) + "!");
        }
        consume(it);
        switch (s) {
            case 0:
                for (int i = 0; i < Level.N; i++) {
                    if (lv.t[i] != Level.ROCK) {
                        lv.seen[i] = 1;
                    }
                }
                msg("Вам открылся план уровня.");
                break;
            case 1: {
                int p = randomFloor(true, 8);
                if (p >= 0) {
                    hx = Level.PX[p];
                    hy = Level.PY[p];
                }
                see();
                msg("Вас перенесло!");
                break;
            }
            case 2: {
                int c = 0;
                for (int i = 0; i < lv.mons.size(); i++) {
                    Monster m = (Monster) lv.mons.elementAt(i);
                    if (lv.isVis(m.x, m.y) && !m.has(Monster.BOSS)) {
                        m.fear = 15;
                        m.asleep = false;
                        c++;
                    }
                }
                msg(c > 0 ? "Чудища в ужасе бегут!" : "Никого не напугали.");
                break;
            }
            case 3:
                for (int i = 0; i < inv.size(); i++) {
                    Item o = (Item) inv.elementAt(i);
                    if (o.kind == Item.POTION) {
                        knownP |= 1 << o.sub;
                    } else if (o.kind == Item.SCROLL) {
                        knownS |= 1 << o.sub;
                    } else if (o.kind == Item.RING) {
                        knownR |= 1 << o.sub;
                    }
                }
                msg("Вы узнали свои вещи.");
                break;
            case 4:
                if (weapon != null) {
                    weapon.plus++;
                    msg("Оружие стало острее.");
                } else {
                    msg("Нечего точить.");
                }
                break;
            case 5: {
                int c = 0;
                for (int i = lv.mons.size() - 1; i >= 0; i--) {
                    Monster m = (Monster) lv.mons.elementAt(i);
                    if (lv.isVis(m.x, m.y)) {
                        c++;
                        m.asleep = false;
                        m.hidden = false;
                        int d = rng.range(8, 16);
                        m.hp -= d;
                        ev(EV_BOLT, m.x, m.y, d);
                        if (m.hp <= 0) {
                            msg(Monster.NAME[m.type] + " гибнет.");
                            kill(m);
                        }
                    }
                }
                msg(c > 0 ? "Гром и молнии!" : "Гром грянул впустую.");
                break;
            }
            default:
                if (armor != null) {
                    armor.plus++;
                    msg("Доспех стал крепче.");
                } else {
                    msg("Нечего укреплять.");
                }
                if (cursed()) {
                    ring.plus = 1;
                    msg("Порча спала с кольца.");
                }
        }
    }

    boolean drop(Item it) {
        if (dead || won || !inv.contains(it)) {
            return false;
        }
        if (it == ring && cursed()) {
            msg("Кольцо не снимается - на нём порча!");
            return false;
        }
        inv.removeElement(it);
        if (weapon == it) {
            weapon = null;
        }
        if (armor == it) {
            armor = null;
        }
        if (ring == it) {
            ring = null;
        }
        it.x = hx;
        it.y = hy;
        lv.items.addElement(it);
        msg("Вы бросаете: " + name(it) + ".");
        endTurn();
        return true;
    }

    // ---------------- ход мира ----------------

    void endTurn() {
        for (;;) {
            turn++;
            tick();
            if (dead || sleep <= 0) {
                return;
            }
            sleep--;
            if (sleep == 0) {
                msg("Вы просыпаетесь.");
            }
        }
    }

    private void tick() {
        if (poison > 0) {
            poison--;
            hp--;
            if (hp <= 0) {
                die("яд");
                return;
            }
        } else if (hp < maxHp && turn % Math.max(wearing(Item.REGEN) ? 2 : 3, (12 - lvl) / (wearing(Item.REGEN) ? 2 : 1)) == 0) {
            hp++;
        }
        if (lv.at(hx, hy) == Level.LAVA) {
            int d = rng.range(4, 8);
            hp -= d;
            msg("Жар жжёт: -" + d + ".");
            ev(EV_HURT, hx, hy, d);
            if (hp <= 0) {
                die("жар");
                return;
            }
        }
        if (detect > 0) {
            detect--;
        }
        if (ring != null && (knownR & (1 << ring.sub)) == 0 && ++ringTurns >= Item.RING_ID) {
            knownR |= 1 << ring.sub;
            msg("Вы поняли: это " + lowerFirst(Item.RNAME[ring.sub]) + ".");
        }
        see();
        lv.distMap(hx, hy);
        for (int i = 0; i < lv.mons.size() && !dead; i++) {
            Monster m = (Monster) lv.mons.elementAt(i);
            if (m.has(Monster.REGEN) && m.hp < m.maxHp && turn % 3 == 0) {
                m.hp++;
            }
            if (m.has(Monster.SLOW) && (turn & 1) != 0) {
                continue;
            }
            act(m);
            if (m.has(Monster.FAST) && !dead) {
                act(m);
            }
        }
        if (turn % 90 == 0 && lv.mons.size() < 12) {
            int p = randomFloor(false, 10);
            if (p >= 0) {
                Monster m = new Monster(Gen.randomType(rng, depth, lv.theme), Level.PX[p], Level.PY[p]);
                m.asleep = rng.chance(30);
                lv.mons.addElement(m);
            }
        }
        see();
    }

    /** ИИ одного чудища на один шаг. */
    void act(Monster m) {
        Level L = lv;
        int idx = m.y * Level.W + m.x;
        boolean seen = L.vis[idx] != 0;
        int cheb = Math.max(Math.abs(m.x - hx), Math.abs(m.y - hy));
        boolean shadow = wearing(Item.SHADOW);
        if (m.hidden) {
            // засада: ждёт, пока герой не окажется рядом
            if (cheb <= 1) {
                m.asleep = false;
                hitHero(m);
            }
            return;
        }
        if (m.asleep) {
            if (seen && rng.chance((cheb <= 2 ? 50 : 20) / (shadow ? 3 : 1))) {
                m.asleep = false;
                msg(Monster.NAME[m.type] + " просыпается.");
            }
            return;
        }
        if (m.cool > 0) {
            m.cool--;
        }
        if (m.has(Monster.ALARM) && seen && m.cool == 0) {
            shriek(m);
            return;
        }
        if (m.has(Monster.PHASE)) {
            phase(m, cheb);
            return;
        }
        int d = L.dist[idx];
        boolean adj = cheb == 1 && L.canStep(m.x, m.y, hx - m.x, hy - m.y);
        boolean flee = m.fear > 0 || m.stolen > 0 || (m.has(Monster.FLEE) && m.hp * 3 < m.maxHp);
        if (m.fear > 0) {
            m.fear--;
        }
        if (m.hunt > 0) {
            m.hunt--;
        }
        if (flee && !m.has(Monster.STILL)) {
            if (!step(m, d, true) && adj) {
                hitHero(m);
            }
            return;
        }
        if (adj) {
            hitHero(m);
            return;
        }
        int shootPct = m.has(Monster.STILL) ? 60 : 50;
        if (m.has(Monster.RANGED) && seen && cheb <= FOV_R && lineClear(m.x, m.y, hx, hy) && rng.chance(shootPct)) {
            shoot(m);
            return;
        }
        if (m.has(Monster.STILL)) {
            return;
        }
        if (seen || d <= (shadow ? SMELL / 2 : SMELL) || (m.hunt > 0 && d != Level.FAR)) {
            step(m, d, false);
            return;
        }
        if (!m.has(Monster.BOSS)) {
            wander(m);
        }
    }

    /** Крик шиша: все в 12 клетках просыпаются и идут на героя 25 ходов. */
    private void shriek(Monster s) {
        s.cool = 15;
        int n = 0;
        for (int i = 0; i < lv.mons.size(); i++) {
            Monster o = (Monster) lv.mons.elementAt(i);
            if (o != s && Math.max(Math.abs(o.x - s.x), Math.abs(o.y - s.y)) <= 12) {
                o.asleep = false;
                o.hunt = 25;
                n++;
            }
        }
        msg(Monster.NAME[s.type] + " визжит!" + (n > 0 ? " Чудища сбегаются." : ""));
        ev(EV_SHOT, s.x, s.y, 0);
    }

    /** Мара идёт к герою напрямик, сквозь стены (но не за край карты). */
    private void phase(Monster m, int cheb) {
        if (cheb == 1) {
            hitHero(m);
            return;
        }
        if (cheb > 12) {
            return;
        }
        int dx = hx > m.x ? 1 : hx < m.x ? -1 : 0, dy = hy > m.y ? 1 : hy < m.y ? -1 : 0;
        int nx = m.x + dx, ny = m.y + dy;
        if (nx > 0 && ny > 0 && nx < Level.W - 1 && ny < Level.H - 1 && lv.monAt(nx, ny) == null) {
            m.x = nx;
            m.y = ny;
        }
    }

    /**
     * Шаг по карте расстояний: к герою - на соседа с наименьшим dist (меньше текущего),
     * от героя - с наибольшим (больше текущего). Занятые клетки пропускаются.
     */
    private boolean step(Monster m, int d, boolean away) {
        int best = -1, bv = d;
        for (int k = 0; k < 8; k++) {
            int nx = m.x + Level.DX[k], ny = m.y + Level.DY[k];
            if (!lv.inside(nx, ny) || !lv.canStep(m.x, m.y, Level.DX[k], Level.DY[k])) {
                continue;
            }
            int v = lv.dist[ny * Level.W + nx];
            if (v == Level.FAR || (nx == hx && ny == hy) || lv.monAt(nx, ny) != null) {
                continue;
            }
            if (away ? v > bv : v < bv) {
                bv = v;
                best = k;
            }
        }
        if (best < 0) {
            return false;
        }
        return tryMove(m, Level.DX[best], Level.DY[best]);
    }

    private boolean tryMove(Monster m, int dx, int dy) {
        int nx = m.x + dx, ny = m.y + dy;
        if (!lv.mwalk(nx, ny) || !lv.canStep(m.x, m.y, dx, dy) || lv.monAt(nx, ny) != null
                || (nx == hx && ny == hy)) {
            return false;
        }
        int i = ny * Level.W + nx;
        if (lv.t[i] == Level.DOOR) {
            lv.t[i] = Level.ODOOR;
        }
        m.x = nx;
        m.y = ny;
        return true;
    }

    private void wander(Monster m) {
        if ((m.dx == 0 && m.dy == 0) || rng.chance(15) || !tryMove(m, m.dx, m.dy)) {
            for (int k = 0; k < 4; k++) {
                int dir = rng.nextInt(8);
                if (tryMove(m, Level.DX[dir], Level.DY[dir])) {
                    m.dx = Level.DX[dir];
                    m.dy = Level.DY[dir];
                    return;
                }
            }
            m.dx = 0;
            m.dy = 0;
        }
    }

    /** Прямая Брезенхэма: все промежуточные клетки прозрачны и свободны от чудищ. */
    boolean lineClear(int x0, int y0, int x1, int y1) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy, x = x0, y = y0;
        for (;;) {
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
            if (x == x1 && y == y1) {
                return true;
            }
            if (!lv.clear(x, y) || lv.monAt(x, y) != null) {
                return false;
            }
        }
    }

    /**
     * Случайная свободная клетка пола: forHero - не ближе minDist шагов от героя;
     * иначе - ещё и вне поля зрения. -1 если не нашлось.
     */
    int randomFloor(boolean forHero, int minDist) {
        for (int k = 0; k < 300; k++) {
            int x = rng.nextInt(Level.W), y = rng.nextInt(Level.H), i = y * Level.W + x;
            if (lv.t[i] != Level.FLOOR || lv.monAt(x, y) != null || (x == hx && y == hy)) {
                continue;
            }
            if (Math.max(Math.abs(x - hx), Math.abs(y - hy)) < minDist) {
                continue;
            }
            if (!forHero && lv.vis[i] != 0) {
                continue;
            }
            return i;
        }
        return -1;
    }

    // ---------------- сохранение ----------------

    byte[] toBytes() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            write(new DataOutputStream(bo));
            return bo.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private static void writeItem(DataOutputStream o, Item it) throws IOException {
        o.writeByte(it.kind);
        o.writeByte(it.sub);
        o.writeShort(it.num);
        o.writeByte(it.plus);
    }

    private static Item readItem(DataInputStream in) throws IOException {
        Item it = new Item(in.readByte(), in.readByte());
        it.num = in.readShort();
        it.plus = in.readByte();
        if (it.kind < 0 || it.kind > Item.NEEDLE || it.sub < 0 || it.sub > 6) {
            throw new IOException("вещь");
        }
        return it;
    }

    /** Формат 2 (см. doc/rogue.md, §11). */
    void write(DataOutputStream o) throws IOException {
        o.writeInt(MAGIC_V);
        o.writeByte(VERSION);
        o.writeInt(seed);
        o.writeInt(rng.s);
        o.writeByte(depth);
        o.writeInt(turn);
        o.writeByte(cls);
        o.writeInt(day);
        o.writeByte(hx);
        o.writeByte(hy);
        o.writeShort(hp);
        o.writeShort(maxHp);
        o.writeByte(lvl);
        o.writeInt(xp);
        o.writeByte(str);
        o.writeInt(gold);
        o.writeShort(poison);
        o.writeShort(sleep);
        o.writeShort(detect);
        o.writeShort(kills);
        o.writeInt(knownP);
        o.writeInt(knownS);
        o.writeByte(knownR);
        o.writeShort(ringTurns);
        o.writeByte(inv.size());
        for (int i = 0; i < inv.size(); i++) {
            writeItem(o, (Item) inv.elementAt(i));
        }
        o.writeByte(inv.indexOf(weapon));
        o.writeByte(inv.indexOf(armor));
        o.writeByte(inv.indexOf(ring));
        o.writeByte(lv.theme);
        o.write(lv.t);
        o.write(lv.seen);
        o.writeByte(lv.stairX);
        o.writeByte(lv.stairY);
        o.writeByte(lv.mons.size());
        for (int i = 0; i < lv.mons.size(); i++) {
            Monster m = (Monster) lv.mons.elementAt(i);
            o.writeByte(m.type);
            o.writeByte(m.x);
            o.writeByte(m.y);
            o.writeShort(m.hp);
            o.writeShort(m.maxHp);
            o.writeBoolean(m.asleep);
            o.writeByte(m.fear);
            o.writeShort(m.stolen);
            o.writeByte(m.dx);
            o.writeByte(m.dy);
            o.writeBoolean(m.hidden);
            o.writeByte(m.hunt);
            o.writeByte(m.cool);
            o.writeByte(m.lives);
        }
        o.writeByte(lv.items.size());
        for (int i = 0; i < lv.items.size(); i++) {
            Item it = (Item) lv.items.elementAt(i);
            writeItem(o, it);
            o.writeByte(it.x);
            o.writeByte(it.y);
        }
        o.writeByte(log.size());
        for (int i = 0; i < log.size(); i++) {
            o.writeUTF((String) log.elementAt(i));
        }
        o.writeInt(logTotal);
    }

    /** Версия записи: 1 - старая 'ROG1', 2 - текущая, -1 - не наша или новее игры. */
    static int version(byte[] b) {
        if (b == null || b.length < 5) {
            return -1;
        }
        int m = (b[0] & 255) << 24 | (b[1] & 255) << 16 | (b[2] & 255) << 8 | (b[3] & 255);
        return m == MAGIC ? 1 : m == MAGIC_V && b[4] == VERSION ? VERSION : -1;
    }

    /**
     * Восстановить поход из байтов; null - испорчено, чужое или новее игры. Старый формат 1
     * переводится: уровень - палаты, происхождение - странник, колец нет.
     */
    static World fromBytes(byte[] b) {
        int v = version(b);
        if (v < 0) {
            return null;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            in.readInt();
            if (v >= 2) {
                in.readByte();
            }
            World w = new World(in.readInt());
            w.rng.s = in.readInt();
            w.depth = in.readByte();
            w.turn = in.readInt();
            if (v >= 2) {
                w.cls = in.readByte();
                w.day = in.readInt();
                if (w.cls < 0 || w.cls >= CLS.length) {
                    return null;
                }
            }
            w.hx = in.readByte();
            w.hy = in.readByte();
            w.hp = in.readShort();
            w.maxHp = in.readShort();
            if (w.hp <= 0 || w.depth < 1 || w.depth > Gen.LAST) {
                return null; // мёртвых не сохраняют - запись испорчена
            }
            w.lvl = in.readByte();
            w.xp = in.readInt();
            w.str = in.readByte();
            w.gold = in.readInt();
            w.poison = in.readShort();
            w.sleep = in.readShort();
            w.detect = in.readShort();
            w.kills = in.readShort();
            w.knownP = in.readInt();
            w.knownS = in.readInt();
            if (v >= 2) {
                w.knownR = in.readByte();
                w.ringTurns = in.readShort();
            }
            int n = in.readByte();
            for (int i = 0; i < n; i++) {
                w.inv.addElement(readItem(in));
            }
            int wi = in.readByte(), ai = in.readByte(), ri = v >= 2 ? in.readByte() : -1;
            w.weapon = wi >= 0 ? (Item) w.inv.elementAt(wi) : null;
            w.armor = ai >= 0 ? (Item) w.inv.elementAt(ai) : null;
            w.ring = ri >= 0 ? (Item) w.inv.elementAt(ri) : null;
            Level L = new Level();
            L.depth = w.depth;
            L.theme = v >= 2 ? in.readByte() : Level.T_HALLS;
            if (L.theme < 0 || L.theme > Level.T_KOSCHEI) {
                return null;
            }
            in.readFully(L.t);
            in.readFully(L.seen);
            L.stairX = in.readByte();
            L.stairY = in.readByte();
            n = in.readByte();
            for (int i = 0; i < n; i++) {
                int type = in.readByte();
                if (type < 0 || type >= Monster.TYPES) {
                    return null;
                }
                Monster m = new Monster(type, in.readByte(), in.readByte());
                m.hp = in.readShort();
                m.maxHp = in.readShort();
                m.asleep = in.readBoolean();
                m.fear = in.readByte();
                m.stolen = in.readShort();
                m.dx = in.readByte();
                m.dy = in.readByte();
                if (v >= 2) {
                    m.hidden = in.readBoolean();
                    m.hunt = in.readByte();
                    m.cool = in.readByte();
                    m.lives = in.readByte();
                }
                L.mons.addElement(m);
            }
            n = in.readByte();
            for (int i = 0; i < n; i++) {
                Item it = readItem(in);
                it.x = in.readByte();
                it.y = in.readByte();
                L.items.addElement(it);
            }
            n = in.readByte();
            for (int i = 0; i < n; i++) {
                w.log.addElement(in.readUTF());
            }
            w.logTotal = in.readInt();
            if (!L.inside(w.hx, w.hy)) {
                return null;
            }
            L.startX = w.hx;
            L.startY = w.hy;
            L.light();
            w.lv = L;
            w.see();
            L.distMap(w.hx, w.hy);
            return w;
        } catch (Exception e) {
            return null;
        }
    }
}
