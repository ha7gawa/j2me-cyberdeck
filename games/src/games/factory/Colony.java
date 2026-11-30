package games.factory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Random;

/**
 * Колонии - то, что переживает карту (отдельная запись RMS «factory_meta»).
 * Колония, выполнившая цели и набравшая репутацию, улетает на новую карту и берёт с собой одно:
 * улучшение (наследие) или чертёж. Наследие копится от колонии к колонии; цели каждой следующей
 * колонии на 25% больше (до x2). Новая карта выбирается из трёх: зерно + модификаторы.
 */
final class Colony {
    static final String KEY = "factory_meta";
    static final int MAGIC = 0x43454d31;
    static final int VERSION = 1;
    /** Кандидатов на выбор новой карты; строк истории; мест для чертежей не больше. */
    static final int NC = 3, NH = 5, LIB = 3;

    static final String[] PNAME = {"Запасы", "Капитал", "Наладка буров", "Имя на рынке", "Связи", "Архив",
        "Учёные", "Сборщик с собой"};
    static final String[] PDESC = {"Старт: +40 ЖП +20 Кр", "Старт: +300 монет", "Бур на 1 тик быстрее",
        "Старт: +8 репутации", "+1 предложение заказа", "+1 место в архиве", "Наука на 20% дешевле",
        "Сборщик открыт сразу"};
    static final int[] PMAX = {3, 3, 2, 2, 1, 2, 2, 1};

    /** Сколько колоний улетело, брошено, сколько заказов выполнено за все колонии. */
    int flights, abandoned, contracts;
    final byte[] perk = new byte[World.NP];
    final Blueprint[] lib = new Blueprint[LIB];
    /** Ждём выбора новой карты (после перелёта, сброса или в самом начале). */
    boolean choosing = true;
    /** Зерно для следующего набора кандидатов. */
    long nextSeed = 20261126L;
    /** Экономия батареи: до 15 к/с, без дыма и мигания. */
    boolean eco;
    // кандидаты
    final long[] cs = new long[NC];
    final int[] cm = new int[NC];
    // история: модификаторы, минут игры, заказов, улетела ли (1) или брошена (0)
    final int[] hMods = new int[NH], hMin = new int[NH], hCon = new int[NH], hFly = new int[NH];
    int hn;

    Colony() {
        roll();
    }

    int libSlots() {
        return Math.min(LIB, 1 + perk[World.P_ARCH]);
    }

    /** Новый набор кандидатов. Первая колония всегда может выбрать карту без модификаторов. */
    void roll() {
        Random r = new Random(nextSeed);
        for (int c = 0; c < NC; c++) {
            cs[c] = r.nextLong() & 0x7FFFFFFFL;
            int m = 0;
            if (flights == 0 && c == 1) {
                // Вторая карта в самом начале всегда предлагает «Энергосеть», чтобы её сразу можно было попробовать
                m = World.M_POWER;
            } else {
                int n = flights == 0 && c == 0 ? 0 : 1 + (r.nextInt(3) == 0 ? 1 : 0);
                for (int k = 0; k < n; k++) {
                    int b = 1 << r.nextInt(World.NM);
                    // острова и тесное плато вместе не бывают: оба задают форму суши
                    if ((b == World.M_ISLANDS && (m & World.M_TIGHT) != 0)
                            || (b == World.M_TIGHT && (m & World.M_ISLANDS) != 0)) {
                        b = World.M_STORMS;
                    }
                    m |= b;
                }
            }
            cm[c] = m;
        }
        nextSeed = r.nextLong();
    }

    /** Высадить колонию на кандидата c. */
    World start(int c) {
        choosing = false;
        return new World(cs[c], cm[c], flights, perk);
    }

    /** Что предложить при перелёте: 2 + риск карты (до 4) разных улучшений, ещё не на пределе. */
    int[] offers(World w) {
        int want = 2 + Math.min(2, World.risk(w.mods));
        Random r = new Random(nextSeed ^ (flights * 7919L) ^ w.seed);
        int[] tmp = new int[World.NP];
        int n = 0;
        for (int k = 0; k < World.NP; k++) {
            if (perk[k] < PMAX[k]) {
                tmp[n++] = k;
            }
        }
        // перемешать и взять первые
        for (int k = n - 1; k > 0; k--) {
            int j = r.nextInt(k + 1), t = tmp[k];
            tmp[k] = tmp[j];
            tmp[j] = t;
        }
        int[] res = new int[Math.min(want, n)];
        System.arraycopy(tmp, 0, res, 0, res.length);
        return res;
    }

    /** Перелёт: взять улучшение p (или -1 и чертёж bp), записать историю, новый набор карт. */
    void fly(World w, int p, Blueprint bp) {
        if (p >= 0 && p < World.NP && perk[p] < PMAX[p]) {
            perk[p]++;
        } else if (bp != null) {
            keep(bp);
        }
        history(w, 1);
        flights++;
        choosing = true;
        roll();
    }

    /** Бросить колонию: ничего не увозится. */
    void abandon(World w) {
        if (w != null) {
            history(w, 0);
            abandoned++;
        }
        choosing = true;
        roll();
    }

    /** Положить чертёж в архив: если мест нет - вытесняется самый старый. */
    void keep(Blueprint bp) {
        int slots = libSlots();
        for (int k = 0; k < slots; k++) {
            if (lib[k] == null) {
                lib[k] = bp;
                return;
            }
        }
        for (int k = 0; k < slots - 1; k++) {
            lib[k] = lib[k + 1];
        }
        lib[slots - 1] = bp;
    }

    private void history(World w, int fly) {
        contracts += w.trade.done;
        System.arraycopy(hMods, 0, hMods, 1, NH - 1);
        System.arraycopy(hMin, 0, hMin, 1, NH - 1);
        System.arraycopy(hCon, 0, hCon, 1, NH - 1);
        System.arraycopy(hFly, 0, hFly, 1, NH - 1);
        hMods[0] = w.mods;
        hMin[0] = w.tick / (World.TPS * 60);
        hCon[0] = w.trade.done;
        hFly[0] = fly;
        hn = Math.min(NH, hn + 1);
    }

    // ================= сохранение =================

    byte[] save() throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        out.writeInt(MAGIC);
        out.writeByte(VERSION);
        out.writeShort(flights);
        out.writeShort(abandoned);
        out.writeInt(contracts);
        out.write(perk, 0, World.NP);
        out.writeBoolean(choosing);
        out.writeLong(nextSeed);
        out.writeBoolean(eco);
        for (int c = 0; c < NC; c++) {
            out.writeLong(cs[c]);
            out.writeInt(cm[c]);
        }
        out.writeByte(hn);
        for (int k = 0; k < hn; k++) {
            out.writeInt(hMods[k]);
            out.writeShort(hMin[k]);
            out.writeShort(hCon[k]);
            out.writeByte(hFly[k]);
        }
        for (int k = 0; k < LIB; k++) {
            out.writeBoolean(lib[k] != null);
            if (lib[k] != null) {
                lib[k].save(out);
            }
        }
        out.flush();
        return bo.toByteArray();
    }

    /** Из байтов; null или мусор - новый профиль (колонии начинаются с первой). */
    static Colony load(byte[] data) {
        Colony c = new Colony();
        if (data == null) {
            return c;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            if (in.readInt() != MAGIC) {
                return new Colony();
            }
            int ver = in.readUnsignedByte();
            if (ver < 1 || ver > VERSION) {
                return new Colony();
            }
            c.flights = in.readShort();
            c.abandoned = in.readShort();
            c.contracts = in.readInt();
            in.readFully(c.perk);
            for (int k = 0; k < World.NP; k++) {
                if (c.perk[k] < 0 || c.perk[k] > PMAX[k]) {
                    return new Colony();
                }
            }
            c.choosing = in.readBoolean();
            c.nextSeed = in.readLong();
            c.eco = in.readBoolean();
            for (int k = 0; k < NC; k++) {
                c.cs[k] = in.readLong();
                c.cm[k] = in.readInt() & ((1 << World.NM) - 1);
            }
            c.hn = Math.min(NH, in.readUnsignedByte());
            for (int k = 0; k < c.hn; k++) {
                c.hMods[k] = in.readInt();
                c.hMin[k] = in.readShort();
                c.hCon[k] = in.readShort();
                c.hFly[k] = in.readByte();
            }
            for (int k = 0; k < LIB; k++) {
                if (in.readBoolean()) {
                    c.lib[k] = Blueprint.load(in);
                }
            }
            return c;
        } catch (Throwable e) {
            return new Colony();
        }
    }
}
