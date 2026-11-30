package games.rpg;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import games.Crc;

/**
 * Всё, что сохраняется: герои, сумка, монеты, ход сказа, где стоит отряд.
 * Характеристики не хранятся, а считаются из уровня и снаряжения.
 */
final class Party {
    /** Версия сохранения: 1 - первая (68 байт), 2 - сложность, новый круг, оберег и контрольная сумма. */
    static final int VERSION = 2;

    final boolean[] has = new boolean[3];
    final int[] lv = new int[3];
    final int[] xp = new int[3];
    final int[] hp = new int[3];
    final int[] mp = new int[3];
    final int[] wpn = new int[3];
    final int[] arm = new int[3];
    final int[] items = new int[Data.N_ITEMS];
    int gold;
    /** Этап сказа 0..5 (см. Story) и битовые флаги (сундуки). */
    int stage;
    int flags;
    int map, x, y, dir;
    /** Счётчики для финала и проверки баланса. */
    int steps, battles;
    /** Сложность 0..2 (Data.DIFF_*), новый круг (0 - первое прохождение), кто носит оберег (-1 никто). */
    int diff = 1, ngp, charm = -1;
    /** Бит флагов - настройка «Экономия» (формат сохранения тот же, версия 2). */
    static final int F_ECO = 1 << 15;

    Party() {
        for (int h = 0; h < 3; h++) {
            lv[h] = 1;
        }
    }

    // ---------- Характеристики ----------
    private int stat(int h, int i) {
        return Data.BASE[h][i] + Data.GROW[h][i] * (lv[h] - 1);
    }

    int maxHp(int h) {
        return stat(h, 0);
    }

    int maxMp(int h) {
        return stat(h, 1);
    }

    int atk(int h) {
        return stat(h, 2) + Data.WPN_ATK[h][wpn[h]];
    }

    int def(int h) {
        return stat(h, 3) + Data.ARM_DEF[arm[h]];
    }

    int agi(int h) {
        return stat(h, 4);
    }

    boolean alive(int h) {
        return has[h] && hp[h] > 0;
    }

    int aliveCount() {
        int n = 0;
        for (int h = 0; h < 3; h++) {
            if (alive(h)) {
                n++;
            }
        }
        return n;
    }

    int size() {
        int n = 0;
        for (int h = 0; h < 3; h++) {
            if (has[h]) {
                n++;
            }
        }
        return n;
    }

    /** Герой входит в отряд на уровне Мирона (на новом круге - не ниже своего прошлого), полный сил. */
    void join(int h) {
        has[h] = true;
        if (h != 0 && lv[h] < lv[0]) {
            lv[h] = lv[0];
            xp[h] = Data.xpFor(lv[h]);
        }
        hp[h] = maxHp(h);
        mp[h] = maxMp(h);
    }

    void restoreAll() {
        for (int h = 0; h < 3; h++) {
            if (has[h]) {
                hp[h] = maxHp(h);
                mp[h] = maxMp(h);
            }
        }
    }

    /** Добавить опыт; вернуть число новых уровней. Прибавка жизни/духа сразу идёт и в текущие. */
    int addXp(int h, int n) {
        xp[h] += n;
        int got = 0;
        while (lv[h] < Data.MAX_LV && xp[h] >= Data.xpFor(lv[h] + 1)) {
            lv[h]++;
            got++;
            hp[h] += Data.GROW[h][0];
            mp[h] += Data.GROW[h][1];
        }
        return got;
    }

    /** Умение s уже выучено героем? */
    boolean knows(int h, int s) {
        return Data.SK_HERO[s] == h && lv[h] >= Data.SK_LV[s];
    }

    // ---------- Монеты и сумка ----------
    boolean buy(int price) {
        if (gold < price) {
            return false;
        }
        gold -= price;
        return true;
    }

    /** Продать одну штуку предмета; false - нечего продавать. */
    boolean sell(int it) {
        if (items[it] <= 0 || Data.IT_SELL[it] <= 0) {
            return false;
        }
        items[it]--;
        gold += Data.IT_SELL[it];
        return true;
    }

    /**
     * Применить предмет к герою вне боя или в бою (яд снимает бой, тут только числа).
     * Возвращает величину эффекта или -1, если применить нельзя (предмета нет, герой пал и т.п.).
     */
    int use(int it, int h) {
        if (items[it] <= 0 || !has[h]) {
            return -1;
        }
        int v;
        if (it == Data.IT_POTION) {
            if (hp[h] <= 0 || hp[h] >= maxHp(h)) {
                return -1;
            }
            v = Math.min(35, maxHp(h) - hp[h]);
            hp[h] += v;
        } else if (it == Data.IT_HONEY) {
            if (hp[h] <= 0 || mp[h] >= maxMp(h)) {
                return -1;
            }
            v = Math.min(12, maxMp(h) - mp[h]);
            mp[h] += v;
        } else if (it == Data.IT_WATER) {
            if (hp[h] > 0) {
                return -1;
            }
            v = maxHp(h) / 2;
            hp[h] = v;
        } else if (it == Data.IT_CHARM) {
            // оберег не тратится: переходит к герою h
            if (charm == h) {
                return -1;
            }
            charm = h;
            return 0;
        } else {
            return -1;
        }
        items[it]--;
        return v;
    }

    // ---------- Сохранение ----------
    /**
     * Версия 2: версия, этап, флаги, монеты, место, шаги, бои, число предметов и предметы, 3 героя,
     * сложность, круг, оберег, CRC-32 всех байтов перед ней.
     */
    byte[] save() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeByte(VERSION);
            o.writeByte(stage);
            o.writeInt(flags);
            o.writeInt(gold);
            o.writeByte(map);
            o.writeByte(x);
            o.writeByte(y);
            o.writeByte(dir);
            o.writeInt(steps);
            o.writeShort(battles);
            o.writeByte(Data.N_ITEMS);
            for (int i = 0; i < Data.N_ITEMS; i++) {
                o.writeShort(items[i]);
            }
            for (int h = 0; h < 3; h++) {
                o.writeBoolean(has[h]);
                o.writeByte(lv[h]);
                o.writeInt(xp[h]);
                o.writeShort(hp[h]);
                o.writeShort(mp[h]);
                o.writeByte(wpn[h]);
                o.writeByte(arm[h]);
            }
            o.writeByte(diff);
            o.writeByte(ngp);
            o.writeByte(charm);
            o.flush();
            byte[] b = bo.toByteArray();
            o.writeInt(Crc.bytes(0xFFFFFFFF, b, 0, b.length));
            o.flush();
            return bo.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Прочитать сохранение версии 1 (переносится: сложность «Сказ», первый круг, без оберега) или 2.
     * null - пусто, чужая версия, битые байты или значения вне пределов. Никогда не бросает.
     */
    static Party load(byte[] b) {
        if (b == null || b.length < 2) {
            return null;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            int ver = in.readByte();
            if (ver != 1 && ver != VERSION) {
                return null;
            }
            if (ver == 2) {
                int n = b.length - 4;
                int c = ((b[n] & 255) << 24) | ((b[n + 1] & 255) << 16) | ((b[n + 2] & 255) << 8) | (b[n + 3] & 255);
                if (n < 1 || c != Crc.bytes(0xFFFFFFFF, b, 0, n)) {
                    return null;
                }
            }
            Party p = new Party();
            p.stage = in.readByte();
            p.flags = in.readInt();
            p.gold = in.readInt();
            p.map = in.readByte();
            p.x = in.readByte();
            p.y = in.readByte();
            p.dir = in.readByte();
            p.steps = in.readInt();
            p.battles = in.readShort();
            int ni = ver == 1 ? Data.N_ITEMS_V1 : in.readByte();
            if (ni < 0 || ni > Data.N_ITEMS) {
                return null;
            }
            for (int i = 0; i < ni; i++) {
                p.items[i] = in.readShort();
            }
            for (int h = 0; h < 3; h++) {
                p.has[h] = in.readBoolean();
                p.lv[h] = in.readByte();
                p.xp[h] = in.readInt();
                p.hp[h] = in.readShort();
                p.mp[h] = in.readShort();
                p.wpn[h] = in.readByte();
                p.arm[h] = in.readByte();
            }
            if (ver == 2) {
                p.diff = in.readByte();
                p.ngp = in.readByte();
                p.charm = in.readByte();
            }
            return p.valid(ver == 1 ? 2 : 3) ? p : null;
        } catch (Throwable e) {
            return null;
        }
    }

    /** Значения в пределах (иначе сохранение битое); жизнь и дух подрезаются до предела. */
    private boolean valid(int maxGear) {
        if (stage < 0 || stage > 5 || gold < 0 || map < 0 || map > 2 || dir < 0 || dir > 3 || diff < 0 || diff > 2
            || ngp < 0 || ngp > 99 || charm < -1 || charm > 2 || !has[0] || steps < 0 || battles < 0) {
            return false;
        }
        if (x < 0 || y < 0 || x >= World.w(map) || y >= World.h(map)) {
            return false;
        }
        for (int i = 0; i < Data.N_ITEMS; i++) {
            if (items[i] < 0) {
                return false;
            }
        }
        for (int h = 0; h < 3; h++) {
            if (lv[h] < 1 || lv[h] > Data.MAX_LV || xp[h] < 0 || wpn[h] < 0 || wpn[h] > maxGear || arm[h] < 0
                || arm[h] > maxGear) {
                return false;
            }
            hp[h] = Math.max(0, Math.min(hp[h], maxHp(h)));
            mp[h] = Math.max(0, Math.min(mp[h], maxMp(h)));
        }
        if (hp[0] == 0 && aliveCount() == 0) {
            hp[0] = 1;
        }
        return true;
    }
}
