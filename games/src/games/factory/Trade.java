package games.factory;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Рынок и заказы «Цеха»: деньги (монеты), репутация, плавающие цены и контракты со сроками.
 * Часть мира: всё детерминировано (свой генератор случайных чисел, состояние пишется в сохранение),
 * обновляется раз в секунду игрового времени - тик не дорожает.
 */
final class Trade {
    /** Базовые цены предметов (монет за штуку при множителе 100%). */
    static final int[] BASE = {0, 2, 2, 2, 2, 6, 6, 5, 16, 4, 30, 90};
    /** Темп «одной линии», шт/мин: из него считается размер заказа. */
    static final int[] RATE = {0, 30, 30, 30, 30, 30, 30, 30, 30, 80, 20, 12};
    /** Предложений не больше MO, действующих заказов не больше MA. */
    static final int MO = 5, MA = 2;
    /** Множитель цены, %: границы и шаг насыщения за 10 проданных (купленных) штук. */
    static final int FMIN = 50, FMAX = 200, SAT = 4;
    /** Репутация для перелёта и её предел. */
    static final int FLY_REP = 25, REP_MAX = 100;
    /** Новое предложение через 20 с, старейшее уходит раз в 2 минуты. */
    static final int OFFER_GAP = 160, ROTATE = 960;

    final World w;
    int money, rep;
    long rng;
    /** Множитель цены и его «норма», к которой цена возвращается, %. */
    final int[] f = new int[World.NI], tgt = new int[World.NI];
    // предложения: предмет, сколько, срок в тиках, плата, репутация
    final int[] oi = new int[MO], on = new int[MO], ot = new int[MO], op = new int[MO], orp = new int[MO];
    int no;
    // действующие: предмет, сколько, сколько привезено, тик конца срока, плата, репутация
    final int[] ai = new int[MA], an = new int[MA], ag = new int[MA], ae = new int[MA], ap = new int[MA],
        arp = new int[MA];
    int na;
    int nextOffer, rotateAt;
    /** Итоги колонии: выполнено, сорвано, заработано на заказах. */
    int done, failed, earned;
    private final int[] pool = new int[12];

    Trade(World w) {
        this.w = w;
    }

    /** Следующее случайное 0..n-1 (линейный конгруэнтный, как java.util.Random, но с доступным состоянием). */
    int rnd(int n) {
        rng = (rng * 0x5DEECE66DL + 0xBL) & ((1L << 48) - 1);
        return (int) ((rng >>> 17) % n);
    }

    /** Начало колонии: цены, деньги и репутация от наследия, первые предложения. */
    void init() {
        rng = (w.seed ^ 0x2545F4914F6CDD1DL ^ (w.mods * 0x9E3779B1L)) & ((1L << 48) - 1);
        for (int k = 1; k < World.NI; k++) {
            tgt[k] = 100;
        }
        if ((w.mods & World.M_COPPER) != 0) {
            tgt[World.I_IRON_ORE] = 140;
            tgt[World.I_IRON] = 140;
            tgt[World.I_GEAR] = 125;
            tgt[World.I_COPPER_ORE] = 70;
            tgt[World.I_COPPER] = 70;
            tgt[World.I_WIRE] = 80;
        }
        if ((w.mods & World.M_DROUGHT) != 0) {
            tgt[World.I_COAL] = 160;
        }
        for (int k = 1; k < World.NI; k++) {
            f[k] = clamp(tgt[k] - 20 + rnd(41));
        }
        money = 300 * w.perk[World.P_CASH];
        rep = 8 * w.perk[World.P_REP];
        no = 0;
        na = 0;
        done = 0;
        failed = 0;
        earned = 0;
        while (no < maxOffers()) {
            addOffer();
        }
        nextOffer = w.tick + OFFER_GAP;
        rotateAt = w.tick + ROTATE;
    }

    int maxOffers() {
        return Math.min(MO, 3 + w.perk[World.P_LINKS] + ((w.mods & World.M_BOOM) != 0 ? 1 : 0));
    }

    static int clamp(int v) {
        return v < FMIN ? FMIN : v > FMAX ? FMAX : v;
    }

    // ================= цены =================

    /** Сколько платят за штуку при продаже. */
    int price(int k) {
        int pct = 100 + (w.has(Tech.BOURSE) ? 25 : 0) + (k >= World.I_CIRCUIT && w.has(Tech.EXPORT) ? 100 : 0);
        return Math.max(1, BASE[k] * f[k] * pct / 10000);
    }

    /** Цена покупки штуки (моторы не продаются никому, кроме вас: 0). */
    int buyPrice(int k) {
        if (k == World.I_MOTOR) {
            return 0;
        }
        int pct = w.has(Tech.BOURSE) ? 80 : 100;
        return Math.max(2, BASE[k] * f[k] * 3 / 2 * pct / 10000);
    }

    /** Продать до n штук со склада. Вернуть выручку. Цена падает от насыщения. */
    int sell(int k, int n) {
        n = Math.min(n, w.stock[k]);
        if (k <= 0 || k >= World.NI || n <= 0) {
            return 0;
        }
        int gain = n * price(k);
        w.stock[k] -= n;
        money += gain;
        f[k] = clamp(f[k] - Math.max(1, n * SAT / 10));
        return gain;
    }

    /** Купить до n штук на склад, сколько хватит денег. Вернуть купленное. Цена растёт. */
    int buy(int k, int n) {
        int p = k > 0 && k < World.NI ? buyPrice(k) : 0;
        if (p == 0) {
            return 0;
        }
        n = Math.min(n, money / p);
        if (n <= 0) {
            return 0;
        }
        money -= n * p;
        w.stock[k] += n;
        f[k] = clamp(f[k] + Math.max(1, n * SAT / 10));
        return n;
    }

    /** Колебание цен (раз в 32 с): шаг случайный, плюс возврат к норме. */
    void drift() {
        int vol = (w.mods & World.M_BOOM) != 0 ? 20 : 10;
        for (int k = 1; k < World.NI; k++) {
            f[k] = clamp(f[k] + rnd(vol * 2 + 1) - vol + (tgt[k] - f[k]) / 8);
        }
    }

    // ================= заказы =================

    /** Новое предложение: предмет из открытых, размер от репутации, срок 3-8 минут. */
    void addOffer() {
        if (no >= MO) {
            return;
        }
        int lvl = w.lvl, n = 0;
        int[] p = pool;
        p[n++] = World.I_IRON;
        p[n++] = World.I_BRICK;
        p[n++] = World.I_COPPER;
        if (w.unlocked(World.B_ASM)) {
            p[n++] = World.I_GEAR;
            p[n++] = World.I_WIRE;
        }
        if (lvl >= 3) {
            p[n++] = World.I_CIRCUIT;
            p[n++] = World.I_CIRCUIT;
        }
        if (lvl >= 4) {
            p[n++] = World.I_MOTOR;
            p[n++] = World.I_MOTOR;
        }
        if ((w.mods & World.M_COPPER) != 0) {
            p[n++] = World.I_WIRE;
        }
        // одинаковые предложения подряд неинтересны: до трёх попыток взять другой предмет
        int k = p[rnd(n)];
        for (int tr = 0; tr < 3 && offered(k); tr++) {
            k = p[rnd(n)];
        }
        int lines = 1 + rnd(2) + rep / 30;
        int min = 3 + rnd(6);
        int amt = RATE[k] * lines * min / 2;
        amt = Math.max(10, (amt + 4) / 5 * 5);
        int time = min * 60 * World.TPS * (w.has(Tech.TRUST) ? 150 : 100) / 100;
        int bonus = 100 + 10 * World.risk(w.mods) + ((w.mods & World.M_BOOM) != 0 ? 30 : 0);
        int pay = amt * BASE[k] * (150 + rnd(101)) / 100 * bonus / 100;
        oi[no] = k;
        on[no] = amt;
        ot[no] = time;
        op[no] = pay;
        orp[no] = 3 + 2 * lines;
        no++;
    }

    private boolean offered(int k) {
        for (int j = 0; j < no; j++) {
            if (oi[j] == k) {
                return true;
            }
        }
        return false;
    }

    /** Взять предложение j: оно становится заказом со сроком от текущего тика. */
    boolean accept(int j) {
        if (j < 0 || j >= no || na >= MA) {
            return false;
        }
        ai[na] = oi[j];
        an[na] = on[j];
        ag[na] = 0;
        ae[na] = w.tick + ot[j];
        ap[na] = op[j];
        arp[na] = orp[j] * (w.has(Tech.TRUST) ? 2 : 1);
        na++;
        dropOffer(j);
        nextOffer = Math.max(nextOffer, w.tick + OFFER_GAP);
        return true;
    }

    private void dropOffer(int j) {
        no--;
        for (int q = j; q < no; q++) {
            oi[q] = oi[q + 1];
            on[q] = on[q + 1];
            ot[q] = ot[q + 1];
            op[q] = op[q + 1];
            orp[q] = orp[q + 1];
        }
    }

    private void dropActive(int j) {
        na--;
        for (int q = j; q < na; q++) {
            ai[q] = ai[q + 1];
            an[q] = an[q + 1];
            ag[q] = ag[q + 1];
            ae[q] = ae[q + 1];
            ap[q] = ap[q + 1];
            arp[q] = arp[q + 1];
        }
    }

    /** Предмет приехал на Базу: если его ждёт заказ - отгрузить. true - забран заказом. */
    boolean take(int k) {
        for (int j = 0; j < na; j++) {
            if (ai[j] == k && ag[j] < an[j]) {
                if (++ag[j] >= an[j]) {
                    complete(j);
                }
                return true;
            }
        }
        return false;
    }

    private void complete(int j) {
        money += ap[j];
        earned += ap[j];
        rep = Math.min(REP_MAX, rep + arp[j]);
        done++;
        w.event("Заказ выполнен: +" + ap[j] + "м");
        dropActive(j);
        w.noteFly();
    }

    /** Отказаться от заказа (или срок вышел): штраф репутации. */
    void fail(int j) {
        if (j < 0 || j >= na) {
            return;
        }
        int pen = arp[j] / 2 + 2;
        rep = Math.max(0, rep - pen);
        failed++;
        w.event("Заказ сорван: репутация -" + pen);
        dropActive(j);
    }

    /** Раз в секунду: сроки заказов, новые предложения, колебание цен. */
    void second(int t) {
        for (int j = na - 1; j >= 0; j--) {
            if (t >= ae[j]) {
                fail(j);
            }
        }
        if (t >= rotateAt) {
            if (no > 0) {
                dropOffer(0);
            }
            rotateAt = t + ROTATE;
            nextOffer = Math.min(nextOffer, t + OFFER_GAP / 2);
        }
        if (no < maxOffers() && t >= nextOffer) {
            addOffer();
            nextOffer = t + OFFER_GAP;
            if (no == 1) {
                w.event("Новый заказ - Журнал");
            }
        }
        if ((t & 255) == 0) {
            drift();
        }
    }

    /** Цена исследования с учётом наследия «Учёные». */
    int techCost(int bit) {
        return Tech.COST[bit >> 1] * (100 - 20 * w.perk[World.P_SCI]) / 100;
    }

    /** Изучить: проверка правил дерева и денег. true - изучено. */
    boolean research(int bit) {
        if (!Tech.can(w.tech, bit) || money < techCost(bit)) {
            return false;
        }
        money -= techCost(bit);
        w.tech |= 1 << bit;
        w.recompute();
        return true;
    }

    // ================= сохранение =================

    void save(DataOutputStream out) throws IOException {
        out.writeInt(money);
        out.writeShort(rep);
        out.writeLong(rng);
        for (int k = 1; k < World.NI; k++) {
            out.writeByte(f[k]);
            out.writeByte(tgt[k]);
        }
        out.writeByte(no);
        for (int j = 0; j < no; j++) {
            out.writeByte(oi[j]);
            out.writeShort(on[j]);
            out.writeInt(ot[j]);
            out.writeInt(op[j]);
            out.writeByte(orp[j]);
        }
        out.writeByte(na);
        for (int j = 0; j < na; j++) {
            out.writeByte(ai[j]);
            out.writeShort(an[j]);
            out.writeShort(ag[j]);
            out.writeInt(ae[j]);
            out.writeInt(ap[j]);
            out.writeByte(arp[j]);
        }
        out.writeInt(nextOffer);
        out.writeInt(rotateAt);
        out.writeShort(done);
        out.writeShort(failed);
        out.writeInt(earned);
    }

    void load(DataInputStream in) throws IOException {
        money = in.readInt();
        rep = in.readShort();
        rng = in.readLong() & ((1L << 48) - 1);
        for (int k = 1; k < World.NI; k++) {
            f[k] = clamp(in.readUnsignedByte());
            tgt[k] = clamp(in.readUnsignedByte());
        }
        no = in.readUnsignedByte();
        if (no > MO || money < 0 || rep < 0 || rep > REP_MAX) {
            throw new IOException("торговля");
        }
        for (int j = 0; j < no; j++) {
            oi[j] = item(in.readUnsignedByte());
            on[j] = in.readShort();
            ot[j] = in.readInt();
            op[j] = in.readInt();
            orp[j] = in.readUnsignedByte();
        }
        na = in.readUnsignedByte();
        if (na > MA) {
            throw new IOException("заказы");
        }
        for (int j = 0; j < na; j++) {
            ai[j] = item(in.readUnsignedByte());
            an[j] = in.readShort();
            ag[j] = in.readShort();
            ae[j] = in.readInt();
            ap[j] = in.readInt();
            arp[j] = in.readUnsignedByte();
        }
        nextOffer = in.readInt();
        rotateAt = in.readInt();
        done = in.readShort();
        failed = in.readShort();
        earned = in.readInt();
    }

    private static int item(int k) throws IOException {
        if (k < 1 || k >= World.NI) {
            throw new IOException("предмет");
        }
        return k;
    }
}
