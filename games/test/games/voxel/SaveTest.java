package games.voxel;

import java.util.Arrays;
import java.util.Random;

/**
 * Сохранение: круг сохранить - загрузить, размер, части по 30000 байт, битые данные, без RMS;
 * «Поход» (сумка, задания, ростки, итоги, экономия) и переход со старой записи TVD1.
 */
public class SaveTest {
    /** Настоящая запись первой «Тверди» (TVD1, 490 байт): правки лучом и светокамень на (5, 20, 5). */
    static final String OLD_TVD1 =
        ""
        + "5456443100000c2500000bb80000178000000a000000178003e41403000001caffffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffff23ff010effffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffff81ff010318ff0102ffffffffffffffff9bff0108ffffffffffffffffffff"
        + "ffffffffffffefff0109ffffffffffffffff6aff010016ff0200ffffffffffffffffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff08ff";

    static byte[] hex(String h) {
        byte[] d = new byte[h.length() / 2];
        for (int i = 0; i < d.length; i++) {
            d[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        }
        return d;
    }

    public static void main(String[] a) {
        World w = Gen.make(4242);
        Play p = new Play(w);
        byte[] clean = Codec.encode(p);
        System.out.println("нетронутый мир: " + clean.length + " байт");
        Check.t("нетронутый мир сохраняется меньше чем в 1 КБ", clean.length < 1024);

        // поиграть: копать вниз и вперёд, ходить, ставить
        p.look = Play.LOOK_MAX;
        for (int i = 0; i < 300; i++) {
            int k = Play.K_BREAK | (i % 60 < 30 ? Play.K_FWD : Play.K_TR);
            p.tick(k);
        }
        p.look = 10;
        for (int i = 0; i < 8; i++) {
            p.sel = i;
            p.tick(Play.K_PLACE | Play.K_TL);
            p.tick(0);
        }
        for (int x = 5; x < 40; x++) {
            w.set(x, 20, 30, Blk.BRICK);
        }
        p.yaw = 345;
        p.look = -17;
        p.sel = 5;
        byte[] d = Codec.encode(p);
        System.out.println("после игры: " + d.length + " байт");
        Play r = Codec.decode(d);
        Check.t("загрузка удалась", r != null);
        Check.t("мир после загрузки совпадает до клетки", r != null && Arrays.equals(r.w.b, w.b));
        Check.t("пометки изменений совпадают", r != null && Arrays.equals(r.w.mod, w.mod));
        Check.t("высоты столбцов пересчитаны", r != null && Arrays.equals(r.w.top, w.top) && Arrays.equals(r.w.floor, w.floor)
                && r.w.maxH == w.maxH);
        Check.t("положение, взгляд, слот, время совпадают", r != null && r.x == p.x && r.y == p.y && r.z == p.z
                && r.yaw == p.yaw && r.look == p.look && r.sel == p.sel && r.time == p.time && r.w.seed == 4242);
        Check.t("одна запись <= 30 КБ", Codec.split(d, Codec.PART).length == 1 && d.length <= Codec.PART);
        byte[] again = Codec.encode(r);
        Check.t("загруженное сохраняется в те же байты", Arrays.equals(again, d));

        // худший случай: весь мир перемешан случайно
        Random rnd = new Random(1);
        for (int i = 0; i < w.b.length; i++) {
            w.b[i] = (byte) rnd.nextInt(Blk.N);
            w.mod[i >> 3] |= (byte) (1 << (i & 7));
        }
        w.columns();
        byte[] big = Codec.encode(p);
        byte[][] parts = Codec.split(big, Codec.PART);
        boolean small = true;
        for (int i = 0; i < parts.length; i++) {
            small &= parts[i].length <= Codec.PART;
        }
        System.out.println("худший случай: " + big.length + " байт, частей " + parts.length);
        Check.t("худший случай режется на части по <= 30000 байт и влезает в RMS (< 120 КБ)",
                parts.length >= 2 && small && big.length < 120 * 1024);
        Play r2 = Codec.decode(Codec.join(parts));
        Check.t("из частей мир собирается без потерь", r2 != null && Arrays.equals(r2.w.b, w.b));

        // битые данные
        Check.t("чужие байты не грузятся", Codec.decode(new byte[] {1, 2, 3, 4, 5}) == null);
        byte[] cut = new byte[d.length - 7];
        System.arraycopy(d, 0, cut, 0, cut.length);
        Check.t("обрезанная запись не грузится", Codec.decode(cut) == null);
        byte[] bad = (byte[]) d.clone();
        bad[bad.length - 1] = (byte) 200;
        Check.t("неверный id блока не грузится", Codec.decode(bad) == null);
        byte[] longer = new byte[d.length + 3];
        System.arraycopy(d, 0, longer, 0, d.length);
        Check.t("лишние байты в конце - не грузится", Codec.decode(longer) == null);

        // без RMS (на ПК) сохранение не роняет игру
        boolean thrown = false;
        try {
            Codec.save(p);
            Check.t("без хранилища загрузки нет", Codec.load() == null);
            Codec.erase();
        } catch (Throwable e) {
            thrown = true;
        }
        Check.t("без хранилища сохранение не падает", !thrown);

        // «Поход»: сумка, задания, ростки, лампа, итоги - круг сохранения
        Play q = new Play(Gen.make(777), true);
        q.inv.add(Blk.LOG, 5);
        q.inv.add(Blk.CHOP, 1);
        q.inv.add(Blk.CUI, 33);
        q.inv.add(Blk.LAMP, 2);
        q.q.c[Quest.LOGS] = 3;
        q.q.c[Quest.BENCH] = 1;
        q.q.advance();
        q.q.early = true;
        q.day = 3;
        q.time = 5000;
        q.eco = true;
        q.chill = 100;
        q.broken = 11;
        q.placed = 7;
        q.crafted = 4;
        q.sel = 5;
        int sx = q.x >> 8, sz = q.z >> 8, sy = q.y >> 8;
        q.change(sx + 2, sy, sz + 2, Blk.SPROUT);
        q.life.addSprout(sx + 2, sy, sz + 2);
        q.life.grow[0] = 1234;
        q.change(sx - 2, sy, sz, Blk.LAMP);
        byte[] dq = Codec.encode(q);
        System.out.println("«Поход» после игры: " + dq.length + " байт");
        Play rq = Codec.decode(dq);
        Check.t("«Поход» загружается", rq != null && rq.quest);
        Check.t("сумка та же (ячейки и числа)", rq != null && Arrays.equals(rq.inv.id, q.inv.id) && Arrays.equals(rq.inv.n, q.inv.n)
                && rq.inv.count(Blk.CUI) == 33);
        Check.t("задания: шаг, счётчики, «до ночи»", rq != null && rq.q.stage == 2 && Arrays.equals(rq.q.c, q.q.c) && rq.q.early);
        Check.t("день, время, экономия, озноб, итоги, слот", rq != null && rq.day == 3 && rq.time == 5000 && rq.eco
                && rq.chill == 100 && rq.broken == 11 && rq.placed == 7 && rq.crafted == 4 && rq.sel == 5);
        Check.t("росток со своим сроком", rq != null && rq.life.nSprout == 1 && rq.life.grow[0] == 1234
                && rq.w.get(sx + 2, sy, sz + 2) == Blk.SPROUT);
        Check.t("свет лампы после загрузки тот же", rq != null && Arrays.equals(rq.w.lit, q.w.lit)
                && rq.w.light(sx - 1, sy, sz) == 3);
        Check.t("загруженный «Поход» сохраняется в те же байты", rq != null && Arrays.equals(Codec.encode(rq), dq));

        // битые записи TVD2 - не грузятся и не роняют игру
        int base = 4 + 4 + 1 + 1 + 4 + 2 + 12 + 2 + 1 + 1 + 8;   // до сумки
        Check.t("неверный id вещи", Codec.decode(poke(dq, base, 47)) == null);
        Check.t("инструментов больше 1 в ячейке", Codec.decode(poke(poke(dq, base, Blk.PICK), base + 1, 2)) == null);
        Check.t("пустая ячейка с числом", Codec.decode(poke(poke(dq, base + 30, 0), base + 31, 5)) == null);
        Check.t("шаг заданий больше 8", Codec.decode(poke(dq, base + 32, 9)) == null);
        Check.t("неверная версия генератора", Codec.decode(poke(dq, 8, 7)) == null);
        Check.t("неверный блок в панели песочницы", Codec.decode(poke(dq, 4 + 4 + 1 + 1 + 4 + 2 + 12 + 2 + 1 + 1, Blk.BEDROCK)) == null);
        boolean crash = false;
        java.util.Random rr = new java.util.Random(5);
        for (int i = 0; i < 300; i++) {
            byte[] z = (byte[]) dq.clone();
            z[rr.nextInt(z.length)] = (byte) rr.nextInt(256);
            try {
                Codec.decode(z);
            } catch (Throwable e) {
                crash = true;
            }
        }
        Check.t("300 записей с одним случайным байтом - без падений", !crash);

        // старая запись TVD1: песочница на старом генераторе, мир тот же до клетки
        Check.t("старый генератор (версия 1) не изменился", games.Crc.of(Gen.make(SelfCheck.SEED, 1).b).equals("35947e6d/55296"));
        byte[] old = hex(OLD_TVD1);
        Play m = Codec.decode(old);
        Check.t("TVD1 загружается", m != null);
        Check.t("TVD1 - песочница на генераторе 1", m != null && !m.quest && m.w.gen == 1 && m.w.bx < 0);
        Check.t("TVD1: мир тот же до клетки (433bc71c)", m != null && games.Crc.of(m.w.b).equals("433bc71c/55296"));
        Check.t("TVD1: игрок, взгляд, слот на месте; время дня то же (3000 из 4800 -> 6000 из 9600)",
                m != null && m.x == 6016 && m.y == 2560 && m.z == 6016 && m.yaw == 996 && m.look == 20 && m.sel == 3
                && m.time == 6000);
        Check.t("TVD1: светокамень светит после загрузки", m != null && m.w.light(5, 19, 5) == 3);
        byte[] re = m == null ? null : Codec.encode(m);
        Play m2 = re == null ? null : Codec.decode(re);
        Check.t("пересохранение: уже TVD2, генератор 1 и мир сохраняются",
                m2 != null && m2.w.gen == 1 && Arrays.equals(m2.w.b, m.w.b) && re[3] == '2');
        byte[] oldCut = new byte[old.length - 1];
        System.arraycopy(old, 0, oldCut, 0, oldCut.length);
        Check.t("обрезанная TVD1 не грузится", Codec.decode(oldCut) == null);
        Check.done("SaveTest");
    }

    static byte[] poke(byte[] d, int i, int v) {
        byte[] o = (byte[]) d.clone();
        o[i] = (byte) v;
        return o;
    }
}
