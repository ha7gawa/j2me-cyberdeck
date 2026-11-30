package games.neon;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Hashtable;

import games.Crc;
import games.Save;
import games.racecore.CarSpec;
import games.racecore.Mth;

/**
 * Карьера: деньги и уважение, три района (Порт, Центр, Эстакада), в каждом четыре заезда и
 * «хозяин района». Порядок: в районе две победы - открывается хозяин; победа над хозяином и
 * уважение - открывается следующий район. Гараж: машины, детали (купленный уровень и
 * поставленный), окраска. Настройки. Всё это - одна запись RMS «neon».
 *
 * Запись: «NEON», версия, данные, CRC-32 данных. Чужая версия, обрезанная или испорченная запись
 * (CRC не сходится, числа вне пределов) - начать с нуля, ничего не падает (SaveTest).
 */
final class Career {
    static final String KEY = "neon";
    static final int MAGIC = 0x4E454F4E, VER = 1;
    /** Для тестов: вместо RMS - таблица в памяти. */
    static Hashtable mem;

    // ---------------- заезды ----------------
    static final int EV_PER = 5, NEV = City.ND * EV_PER;
    /** Заезд района: кольцо, спринт, дрифт, драг, хозяин. */
    static final int E_CIRCUIT = 0, E_SPRINT = 1, E_DRIFT = 2, E_DRAG = 3, E_BOSS = 4;
    static final String[] ENAME = {"Кольцо", "Спринт", "Дрифт", "Драг", "Хозяин района"};
    /** Соперники районов (свои имена) и хозяева. */
    static final String[][] RIVALS = {{"Гвоздь", "Ржавый", "Чайка"}, {"Лиса", "Пиксель", "Мотыль"}, {"Кедр", "Гром", "Зима"}};
    static final String[] BOSS = {"Штиль", "Сирин", "Магистр"};
    /** Деньги за 1-е место по районам; уважение за 1-е. */
    static final int[] MONEY = {800, 1800, 3500}, REP = {25, 50, 90};
    /** Уважение, чтобы открыть район (и победа над хозяином прошлого). */
    static final int[] NEED_REP = {0, 100, 300};
    /** Дрифт: очки на бронзу, серебро, золото по районам. */
    static final int[][] DRIFT_T = {{3000, 10000, 20000}, {6000, 16000, 30000}, {5000, 14000, 26000}};

    static int district(int ev) {
        return ev / EV_PER;
    }

    static int kind(int ev) {
        return ev % EV_PER;
    }

    /** Режим заезда события. */
    static int mode(int ev) {
        int k = kind(ev);
        if (k == E_BOSS) {
            return district(ev) == City.CENTER ? Race.SPRINT : Race.CIRCUIT;
        }
        return k == E_CIRCUIT ? Race.CIRCUIT : k == E_SPRINT ? Race.SPRINT : k == E_DRIFT ? Race.DRIFT : Race.DRAG;
    }

    static int layout(int ev) {
        int m = mode(ev);
        return m == Race.SPRINT ? City.SPRINT : m == Race.DRAG ? City.STRIP : City.LOOP;
    }

    /** Название: «Порт: Кольцо». */
    static String evName(int ev) {
        return City.DNAME[district(ev)] + ": " + ENAME[kind(ev)];
    }

    // ---------------- состояние ----------------
    int money, rep;
    int car;
    boolean[] owned = new boolean[Tune.NC];
    /** Купленный уровень детали (шины - биты купленных комплектов) и поставленный. */
    int[][] own = new int[Tune.NC][Tune.NP], lv = new int[Tune.NC][Tune.NP];
    int[][] col = new int[Tune.NC][Tune.NCOL];
    /** Лучшее место в заезде (0 - не ездил, 1..4) и лучший счёт дрифта. */
    int[] place = new int[NEV], score = new int[NEV];
    int bosses;
    int races, wins;
    boolean autoGas, autoShift, eco;

    Career() {
        reset();
    }

    void reset() {
        money = 1500;
        rep = 0;
        car = Tune.KOMETA;
        for (int c = 0; c < Tune.NC; c++) {
            owned[c] = c == Tune.KOMETA;
            for (int p = 0; p < Tune.NP; p++) {
                own[c][p] = p == Tune.P_TYRES ? 1 : 0;
                lv[c][p] = 0;
            }
            col[c][Tune.C_BODY] = c == 0 ? 3 : c == 1 ? 2 : 0;
            col[c][Tune.C_RIMS] = 1;
            col[c][Tune.C_GLOW] = 0;
            col[c][Tune.C_DECAL] = 0;
            col[c][Tune.C_DCOL] = 0;
        }
        for (int i = 0; i < NEV; i++) {
            place[i] = 0;
            score[i] = 0;
        }
        bosses = 0;
        races = 0;
        wins = 0;
        autoGas = false;
        autoShift = false;
        eco = false;
    }

    // ---------------- открытия ----------------

    boolean districtOpen(int d) {
        return d == 0 || ((bosses & (1 << (d - 1))) != 0 && rep >= NEED_REP[d]);
    }

    /** Побед в обычных заездах района. */
    int winsIn(int d) {
        int w = 0;
        for (int k = 0; k < E_BOSS; k++) {
            if (place[d * EV_PER + k] == 1) {
                w++;
            }
        }
        return w;
    }

    boolean open(int ev) {
        int d = district(ev);
        return districtOpen(d) && (kind(ev) != E_BOSS || winsIn(d) >= 2);
    }

    // ---------------- гараж ----------------

    CarSpec spec() {
        return Tune.spec(car, lv[car], col[car]);
    }

    /** Купить или поставить уровень level детали part у текущей машины. Ответ: 0 - нет денег/нельзя, 1 - поставлено, 2 - куплено. */
    int setPart(int part, int level) {
        int c = car;
        if (level < 0 || level > Tune.MAXLV[part]) {
            return 0;
        }
        if (part == Tune.P_TYRES) {
            if ((own[c][part] & (1 << level)) != 0) {
                lv[c][part] = level;
                return 1;
            }
            int price = Tune.cost(c, part, level);
            if (money < price) {
                return 0;
            }
            money -= price;
            own[c][part] |= 1 << level;
            lv[c][part] = level;
            return 2;
        }
        if (level <= own[c][part]) {
            lv[c][part] = level;
            return 1;
        }
        if (level != own[c][part] + 1) {
            return 0;
        }
        int price = Tune.cost(c, part, level);
        if (money < price) {
            return 0;
        }
        money -= price;
        own[c][part] = level;
        lv[c][part] = level;
        return 2;
    }

    /** Цена шага: что стоит поставить level (0 - уже куплено). */
    int priceOf(int part, int level) {
        int c = car;
        if (part == Tune.P_TYRES) {
            return (own[c][part] & (1 << level)) != 0 ? 0 : Tune.cost(c, part, level);
        }
        return level <= own[c][part] ? 0 : Tune.cost(c, part, level);
    }

    /** Купить/выбрать машину. Ответ как у setPart. */
    int pickCar(int c) {
        if (owned[c]) {
            car = c;
            return 1;
        }
        if (money < Tune.PRICE[c]) {
            return 0;
        }
        money -= Tune.PRICE[c];
        owned[c] = true;
        car = c;
        return 2;
    }

    // ---------------- заезд ----------------

    /** Уровень деталей соперников по району (хозяин - на 1 выше, не больше 3). */
    static int rivalLv(int ev, boolean boss) {
        int d = district(ev);
        return Math.min(3, d + (boss ? 1 : 0) + (d > 0 ? 1 : 0) - (d == 0 && !boss ? 0 : 0));
    }

    /** Машина соперника: модель, детали, окраска. */
    static CarSpec rivalSpec(int ev, int k, boolean boss) {
        int d = district(ev);
        int model = boss ? (d == 0 ? Tune.PULSAR : Tune.TAIFUN) : (d + k) % Tune.NC;
        if (d == 0 && !boss) {
            model = k == 1 ? Tune.PULSAR : Tune.KOMETA;
        }
        int l = rivalLv(ev, boss);
        int[] lvs = {l, l, l, Math.min(2, l), l, l, 0};
        int[] cl = {(k * 3 + d * 2 + 1) % Tune.BODY.length, (k + d) % Tune.RIMS.length, 1 + (k + d) % 5,
            (k + d) % 5, (k + 2) % Tune.DECAL_C.length};
        if (boss) {
            cl[Tune.C_BODY] = 1;
            cl[Tune.C_GLOW] = 1 + d;
            cl[Tune.C_DECAL] = 2 + d % 3;
            cl[Tune.C_DCOL] = 2 + d;
        }
        return Tune.spec(model, lvs, cl);
    }

    /** Собрать заезд события ev: город, игрок и соперники. */
    Race makeRace(int ev) {
        int d = district(ev);
        int m = mode(ev);
        boolean boss = kind(ev) == E_BOSS;
        City t = new City(d, layout(ev));
        Car p = new Car(t, spec(), 0);
        p.nitro(Tune.BOTTLES[lv[car][Tune.P_NITRO]], Tune.NITRO_A[lv[car][Tune.P_NITRO]]);
        p.glow = Tune.GLOW[col[car][Tune.C_GLOW]];
        p.name = "Ты";
        int nr = m == Race.DRIFT ? 0 : m == Race.DRAG ? 1 : boss ? 2 : m == Race.SPRINT ? 2 : 3;
        Car[] rv = new Car[nr];
        Ai[] ai = new Ai[nr];
        for (int k = 0; k < nr; k++) {
            boolean b = boss && k == 0;
            CarSpec s = rivalSpec(ev, k, b);
            Car c = new Car(t, s, k + 1);
            int l = rivalLv(ev, b);
            c.nitro(Tune.BOTTLES[l], Tune.NITRO_A[l]);
            c.glow = Tune.GLOW[1 + (k + d) % 5];
            c.name = b ? BOSS[d] : RIVALS[d][k % 3];
            rv[k] = c;
            Ai a = new Ai(b ? 47186 + d * 1300 : 39322 + d * 1311 + k * 655);   // 0.72.. / 0.60..
            a.shiftPct = b ? 92 : 86 + 2 * d;
            ai[k] = a;
        }
        Race r = new Race(t, m, p, rv, ai, m == Race.SPRINT);
        if (m == Race.DRAG) {
            p.manual = !autoShift;
        }
        return r;
    }

    /** Итог места в событии: деньги и уважение (дрифт - место по порогам очков). */
    int placeOf(int ev, Race r) {
        if (r.mode == Race.DRIFT) {
            int[] tg = DRIFT_T[district(ev)];
            int s = r.drift.total;
            return s >= tg[2] ? 1 : s >= tg[1] ? 2 : s >= tg[0] ? 3 : 4;
        }
        return r.cars[0].finished ? r.place(0) : r.nc + 1;
    }

    static int moneyFor(int ev, int pl) {
        int m = MONEY[district(ev)] * (kind(ev) == E_BOSS ? 5 : 2) / 2;
        return pl == 1 ? m : pl == 2 ? m / 2 : pl == 3 ? m / 4 : 0;
    }

    static int repFor(int ev, int pl) {
        int r = REP[district(ev)] * (kind(ev) == E_BOSS ? 2 : 1);
        return pl == 1 ? r : pl == 2 ? r / 2 : pl == 3 ? r / 5 : 0;
    }

    /** Записать итог: деньги, уважение, лучшее место, хозяин. Ответ - выигранные деньги. */
    int award(int ev, int pl, int driftScore) {
        int got = moneyFor(ev, pl);
        money += got;
        rep += repFor(ev, pl);
        races++;
        if (pl == 1) {
            wins++;
            if (kind(ev) == E_BOSS) {
                bosses |= 1 << district(ev);
            }
        }
        if (pl >= 1 && pl <= 4 && (place[ev] == 0 || pl < place[ev])) {
            place[ev] = pl;
        }
        if (driftScore > score[ev]) {
            score[ev] = driftScore;
        }
        money = Mth.clamp(money, 0, 9999999);
        rep = Mth.clamp(rep, 0, 99999);
        return got;
    }

    // ---------------- запись ----------------

    static byte[] get(String k) {
        if (mem != null) {
            return (byte[]) mem.get(k);
        }
        return Save.load(k);
    }

    static boolean put(String k, byte[] b) {
        if (mem != null) {
            mem.put(k, b);
            return true;
        }
        return Save.store(k, b);
    }

    byte[] toBytes() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(MAGIC);
            o.writeShort(VER);
            o.writeInt(money);
            o.writeInt(rep);
            o.writeByte(car);
            o.writeByte(Tune.NC);
            o.writeByte(Tune.NP);
            o.writeByte(Tune.NCOL);
            for (int c = 0; c < Tune.NC; c++) {
                o.writeBoolean(owned[c]);
                for (int p = 0; p < Tune.NP; p++) {
                    o.writeByte(own[c][p]);
                    o.writeByte(lv[c][p]);
                }
                for (int k = 0; k < Tune.NCOL; k++) {
                    o.writeByte(col[c][k]);
                }
            }
            o.writeByte(NEV);
            for (int i = 0; i < NEV; i++) {
                o.writeByte(place[i]);
                o.writeInt(score[i]);
            }
            o.writeByte(bosses);
            o.writeInt(races);
            o.writeInt(wins);
            o.writeByte((autoGas ? 1 : 0) | (autoShift ? 2 : 0) | (eco ? 4 : 0));
            byte[] b = bo.toByteArray();
            int crc = ~Crc.bytes(0xFFFFFFFF, b, 0, b.length);
            o.writeInt(crc);
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    /** Прочитать; при любой ошибке - false и чистая карьера. */
    boolean fromBytes(byte[] b) {
        if (b == null || b.length < 12) {
            reset();
            return false;
        }
        try {
            int crc = ~Crc.bytes(0xFFFFFFFF, b, 0, b.length - 4);
            int want = ((b[b.length - 4] & 255) << 24) | ((b[b.length - 3] & 255) << 16) | ((b[b.length - 2] & 255) << 8)
                | (b[b.length - 1] & 255);
            if (crc != want) {
                reset();
                return false;
            }
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b, 0, b.length - 4));
            if (in.readInt() != MAGIC || in.readShort() != VER) {
                reset();
                return false;
            }
            Career n = new Career();
            n.money = Mth.clamp(in.readInt(), 0, 9999999);
            n.rep = Mth.clamp(in.readInt(), 0, 99999);
            n.car = in.readByte();
            if (in.readByte() != Tune.NC || in.readByte() != Tune.NP || in.readByte() != Tune.NCOL) {
                throw new Exception("размеры");
            }
            for (int c = 0; c < Tune.NC; c++) {
                n.owned[c] = in.readBoolean();
                for (int p = 0; p < Tune.NP; p++) {
                    int ow = in.readByte(), l = in.readByte();
                    if (p == Tune.P_TYRES) {
                        ow = (ow & 15) | 1;
                        l = Mth.clamp(l, 0, 3);
                        if ((ow & (1 << l)) == 0) {
                            l = 0;
                        }
                    } else {
                        ow = Mth.clamp(ow, 0, Tune.MAXLV[p]);
                        l = Mth.clamp(l, 0, ow);
                    }
                    n.own[c][p] = ow;
                    n.lv[c][p] = l;
                }
                for (int k = 0; k < Tune.NCOL; k++) {
                    n.col[c][k] = Mth.clamp(in.readByte(), 0, Tune.NCHOICE[k] - 1);
                }
            }
            n.owned[Tune.KOMETA] = true;
            if (n.car < 0 || n.car >= Tune.NC || !n.owned[n.car]) {
                n.car = Tune.KOMETA;
            }
            if (in.readByte() != NEV) {
                throw new Exception("заезды");
            }
            for (int i = 0; i < NEV; i++) {
                n.place[i] = Mth.clamp(in.readByte(), 0, 4);
                n.score[i] = Mth.clamp(in.readInt(), 0, 99999999);
            }
            n.bosses = in.readByte() & 7;
            n.races = Math.max(0, in.readInt());
            n.wins = Mth.clamp(in.readInt(), 0, n.races);
            int f = in.readByte();
            n.autoGas = (f & 1) != 0;
            n.autoShift = (f & 2) != 0;
            n.eco = (f & 4) != 0;
            copy(n);
            return true;
        } catch (Exception e) {
            reset();
            return false;
        }
    }

    private void copy(Career n) {
        money = n.money;
        rep = n.rep;
        car = n.car;
        owned = n.owned;
        own = n.own;
        lv = n.lv;
        col = n.col;
        place = n.place;
        score = n.score;
        bosses = n.bosses;
        races = n.races;
        wins = n.wins;
        autoGas = n.autoGas;
        autoShift = n.autoShift;
        eco = n.eco;
    }

    void load() {
        fromBytes(get(KEY));
    }

    boolean save() {
        byte[] b = toBytes();
        return b != null && put(KEY, b);
    }
}
