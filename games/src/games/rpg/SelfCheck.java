package games.rpg;

import java.util.Random;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

import games.Crc;

/**
 * Самопроверка «Сказа»: отпечаток сохранения (версия 2 и перенос версии 1) и боя с постоянным зерном
 * (связки, новые враги, сложность, новый круг), а также скорость кадра на телефоне.
 */
public final class SelfCheck {
    private SelfCheck() {
    }

    /** Отряд с заданными полями - одинаковый на ПК и телефоне. */
    static Party sample() {
        Party p = new Party();
        p.join(0);
        p.join(1);
        p.join(2);
        p.addXp(0, 300);
        p.addXp(1, 250);
        p.addXp(2, 250);
        p.restoreAll();
        p.wpn[0] = 2;
        p.arm[0] = 1;
        p.arm[1] = 1;
        p.wpn[2] = 1;
        p.items[Data.IT_POTION] = 5;
        p.items[Data.IT_WATER] = 1;
        p.items[Data.IT_CHARM] = 1;
        p.charm = 1;
        p.gold = 321;
        p.stage = 3;
        p.flags = 0x13;
        p.map = World.FOREST;
        p.x = 10;
        p.y = 12;
        p.dir = 2;
        p.steps = 777;
        p.battles = 33;
        p.diff = 2;
        p.ngp = 1;
        return p;
    }

    /** Байты сохранения первой версии (68 байт) - как писала старая игра. */
    static byte[] v1() {
        byte[] b = new byte[68];
        int i = 0;
        b[i++] = 1;   // версия
        b[i++] = 2;   // этап
        i += 4;       // флаги
        b[i + 2] = 0;
        b[i + 3] = 77; // монеты
        i += 4;
        b[i++] = 1;   // лес
        b[i++] = 4;
        b[i++] = 9;
        b[i++] = 0;
        b[i + 3] = 50; // шаги
        i += 4;
        b[i + 1] = 6; // бои
        i += 2;
        b[i + 1] = 2; // зелья
        i += 12;
        for (int h = 0; h < 3; h++) {
            b[i++] = (byte) (h < 2 ? 1 : 0);
            b[i++] = 3;
            b[i + 3] = 55;
            i += 4;
            b[i + 1] = 30;
            i += 2;
            b[i + 1] = 5;
            i += 2;
            b[i++] = (byte) (h == 0 ? 1 : 0);
            b[i++] = 0;
        }
        return b;
    }

    public static String fingerprint() throws Exception {
        // 1) сохранение: запись -> чтение -> запись даёт те же байты; первая версия переносится
        byte[] a = sample().save();
        Party q = Party.load(a);
        if (q == null) {
            throw new Exception("сохранение не загрузилось");
        }
        byte[] b = q.save();
        String ca = Crc.of(a);
        if (!ca.equals(Crc.of(b))) {
            throw new Exception("после загрузки байты другие");
        }
        Party old = Party.load(v1());
        if (old == null || old.diff != 1 || old.ngp != 0 || old.charm != -1 || old.gold != 77) {
            throw new Exception("старое сохранение не перенеслось");
        }
        byte[] bad = new byte[a.length];
        System.arraycopy(a, 0, bad, 0, a.length);
        bad[9] ^= 1;
        if (Party.load(bad) != null) {
            throw new Exception("битое сохранение принято");
        }
        // 2) бой: шишиги и пнище, связки, заслон, метка - все числа по шагам
        int c = Crc.bytes(0xFFFFFFFF, old.save(), 0, old.save().length);
        int[] st = new int[16];
        int count = 0;
        Party p = sample();
        Random rnd = new Random(20261126L);
        int[][] groups = {{Data.SHISHIGA, Data.PNISCHE, Data.SHISHIGA}, {Data.OGNEVKA, 4}, {Data.BOSS}};
        for (int gi = 0; gi < groups.length; gi++) {
            p.restoreAll();
            Battle bt = new Battle(p, groups[gi], rnd, false, gi > 0);
            for (int step = 0; step < 400 && (bt.state == Battle.CHOOSE || bt.state == Battle.ACT); step++) {
                if (bt.state == Battle.CHOOSE) {
                    int h = bt.actor, t = bt.firstEnemy();
                    if (h == 0) {
                        bt.pick(bt.round % 3 == 1 ? Battle.C_SKILL : Battle.C_ATTACK, 7, t);
                    } else if (h == 1) {
                        bt.pick(Battle.C_SKILL, bt.round % 2 == 0 ? 8 : 3, 0);
                    } else {
                        bt.pick(Battle.C_SKILL, bt.round % 2 == 1 ? 9 : 5, t);
                    }
                } else {
                    bt.next();
                }
                int k = 0;
                for (int i = 0; i < bt.n; i++) {
                    st[k++] = bt.ehp[i];
                }
                for (int h = 0; h < 3; h++) {
                    st[k++] = p.hp[h];
                    st[k++] = p.mp[h];
                }
                st[k++] = p.gold;
                st[k++] = bt.state;
                c = Crc.ints(c, st, 0, k);
                count += k;
            }
        }
        return ca + " " + Crc.text(c, count);
    }

    /**
     * Скорость кадра: n кадров ходьбы по селу (с промежуточными) и n кадров боя с анимацией -
     * в картинку 128x160, после разогрева. Ответ: мс на кадр (без ~12 мс показа на экране) и сколько
     * раз за кадр звался drawString (должно быть 0: все надписи уже в кэше картинок).
     */
    public static String speed(int n) {
        RpgGame g = new RpgGame();
        g.init(null);
        Engine e = g.e;
        e.newGame(1);
        for (int i = 0; i < 20 && e.mode != Engine.M_MAP; i++) {
            e.key(Engine.K_OK);
        }
        Party p = e.p;
        p.join(1);
        p.join(2);
        p.addXp(0, 140);
        p.restoreAll();
        p.stage = 3;
        e.banner = 0;
        Image im = Image.createImage(RpgGame.W, RpgGame.H);
        Graphics gr = im.getGraphics();
        // карта: ходьба туда-обратно по селу
        for (int k = 0; k < 2 * n + 8; k++) {
            if (k == 8) {
                Txt.calls = 0;
            }
            if (e.anim == 0) {
                p.x = (k & 16) == 0 ? 7 : 8;
                p.y = 8;
                e.tryMove((k & 16) == 0 ? 3 : 2);
                e.sinceBattle = 0;
            }
            if ((k & 1) == 0) {
                e.tick();
            }
            g.sub = k & 1;
            if (k == 8) {
                tMap = System.currentTimeMillis();
            }
            g.paint(gr);
        }
        long dMap = System.currentTimeMillis() - tMap;
        int dsMap = Txt.calls;
        // бой: три героя, три врага, сообщения с анимацией
        p.map = World.FOREST;
        e.startBattle(new int[] {Data.SHISHIGA, Data.PNISCHE, 0}, true);
        e.flash = 0;
        Battle b = e.bt;
        long t0 = 0;
        int ds0 = 0;
        for (int k = 0; k < n + 8; k++) {
            if (k == 8) {
                ds0 = Txt.calls;
                t0 = System.currentTimeMillis();
            }
            if (b.state == Battle.CHOOSE) {
                b.pick(Battle.C_ATTACK, 0, b.firstEnemy());
            } else if (k % 6 == 5) {
                e.battleAdvance();
                if (e.bt == null) {
                    e.startBattle(new int[] {Data.SHISHIGA, Data.PNISCHE, 0}, true);
                    e.flash = 0;
                }
                b = e.bt;
            }
            e.btWait = (k % 6) * 2;
            g.sub = k & 1;
            g.paint(gr);
        }
        long dB = System.currentTimeMillis() - t0;
        int dsB = Txt.calls - ds0;
        int frames = 2 * n + n;
        return "карта " + (dMap / (2 * n)) + " мс, бой " + (dB / n) + " мс/кадр (+12 мс показ), drawString "
            + (dsMap + dsB) + " на " + frames + " кадров";
    }

    private static long tMap;
}
