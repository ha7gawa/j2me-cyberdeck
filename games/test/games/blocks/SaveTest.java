package games.blocks;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Arrays;
import java.util.Random;

/** Сохранение: круг сохранить → загрузить, размер записей, разбиение на части, битые данные. */
public class SaveTest {
    public static void main(String[] a) {
        World w = Gen.make(4242);
        Play p = new Play(w);
        byte[] clean = Codec.encode(p);
        System.out.println("нетронутый мир: " + clean.length + " байт");
        Check.t("нетронутый мир сохраняется меньше чем в 1 КБ", clean.length < 1024);

        // поиграть: копать, ставить, крафт, время
        p.inv[Blocks.PICK_STONE] = 1;
        p.aim = Play.AIM_DOWN;
        for (int i = 0; i < 400; i++) {
            p.tick(Play.K_ACT | (i % 120 < 60 ? Play.K_RIGHT : 0));
        }
        p.give(Blocks.TORCH, 5);
        p.sel = 1;
        p.aim = Play.AIM_FH;
        p.hot[1] = Blocks.TORCH;
        p.place();
        p.give(Blocks.GEM, 3);
        p.hp = 7;
        for (int x = 10; x < 60; x++) {
            w.set(x, 5, Blocks.BRICK);
        }
        byte[] d = Codec.encode(p);
        System.out.println("после игры: " + d.length + " байт");
        Play r = Codec.decode(d);
        Check.t("загрузка удалась", r != null);
        Check.t("мир после загрузки совпадает до блока", r != null && Arrays.equals(r.w.t, w.t));
        Check.t("вещи, панель, слот совпадают", r != null && Arrays.equals(r.inv, p.inv) && Arrays.equals(r.hot, p.hot)
                && r.sel == p.sel);
        Check.t("положение, время, здоровье, прицел совпадают", r != null && r.p.x == p.p.x && r.p.y == p.p.y
                && r.time == p.time && r.hp == 7 && r.aim == p.aim && r.facing == p.facing);
        Check.t("высоты неба пересчитаны", r != null && Arrays.equals(r.w.skyH, w.skyH));
        Check.t("одна запись <= 30 КБ", Codec.split(d, Codec.PART).length == 1 && d.length <= Codec.PART);

        // худший случай: весь мир перемешан случайно
        Random rnd = new Random(1);
        for (int i = 0; i < w.t.length; i++) {
            w.t[i] = (byte) (1 + rnd.nextInt(Blocks.NB - 1));
        }
        w.recalcSky();
        byte[] big = Codec.encode(p);
        byte[][] parts = Codec.split(big, Codec.PART);
        boolean small = true;
        for (int i = 0; i < parts.length; i++) {
            small &= parts[i].length <= Codec.PART;
        }
        System.out.println("худший случай: " + big.length + " байт, частей " + parts.length);
        Check.t("худший случай режется на части по <= 30000 байт", parts.length >= 2 && small);
        Play r2 = Codec.decode(Codec.join(parts));
        Check.t("из частей мир собирается без потерь", r2 != null && Arrays.equals(r2.w.t, w.t));

        // битые данные
        Check.t("чужие байты не грузятся", Codec.decode(new byte[] {1, 2, 3, 4, 5}) == null);
        byte[] cut = new byte[d.length - 7];
        System.arraycopy(d, 0, cut, 0, cut.length);
        Check.t("обрезанная запись не грузится", Codec.decode(cut) == null);
        byte[] bad = d.clone();
        bad[bad.length - 1] = (byte) 200;
        Check.t("неверный id блока в записи не грузится", Codec.decode(bad) == null);

        // версия 2: задания, жар, итоги, маяк сохраняются
        Play v = new Play(Gen.make(777));
        v.quest = 6;
        v.qProg = 2;
        v.heat = 321;
        v.dug = 4567;
        v.maxDepth = 33;
        v.won = true;
        v.beaconX = 140;
        v.beaconY = 19;
        v.inv[Blocks.CLOAK] = 1;
        v.inv[Blocks.EMBER_I] = 7;
        Play rv = Codec.decode(Codec.encode(v));
        Check.t("версия 2: задание, жар, итоги, маяк, новые предметы", rv != null && rv.quest == 6 && rv.qProg == 2
                && rv.heat == 321 && rv.dug == 4567 && rv.maxDepth == 33 && rv.won && rv.beaconX == 140
                && rv.beaconY == 19 && rv.inv[Blocks.CLOAK] == 1 && rv.inv[Blocks.EMBER_I] == 7);
        byte[] e2 = Codec.encode(v);
        Check.t("запись версии 2 начинается с NDR2 и номера версии", e2[0] == 'N' && e2[1] == 'D' && e2[2] == 'R'
                && e2[3] == '2' && e2[4] == Codec.VERSION);
        byte[] future = e2.clone();
        future[4] = (byte) (Codec.VERSION + 1);
        Check.t("запись из будущей версии отклоняется, без падения", Codec.decode(future) == null);

        // версия 1 (до заданий): мир по старой генерации, разница поверх нового мира
        World old = Gen.make(4242, World.W, World.H, false);
        for (int y = old.surf[100]; y < old.surf[100] + 10; y++) {
            old.t[100 * old.h + y] = Blocks.AIR;
        }
        old.t[101 * old.h + old.surf[101] - 1] = Blocks.BRICK;
        byte[] v1 = v1record(4242, Codec.diffRle(old.t, old.orig), new int[] {Blocks.PICK_STONE, 1, Blocks.COPPER, 6,
            Blocks.TORCH, 12});
        Play m = Codec.decode(v1);
        boolean same = m != null;
        World fresh = Gen.make(4242);
        for (int i = 0; same && i < old.t.length; i++) {
            int b2 = m.w.t[i];
            same = b2 == old.t[i] || (old.t[i] == old.orig[i] && b2 == fresh.t[i]);
        }
        Check.t("запись версии 1 грузится: выкопанное и построенное на месте", same
                && m.w.get(100, old.surf[100] + 3) == Blocks.AIR && m.w.get(101, old.surf[101] - 1) == Blocks.BRICK);
        Check.t("версия 1: вещи целы, начальные задания засчитаны (есть каменная кирка)", m != null
                && m.inv[Blocks.COPPER] == 6 && m.inv[Blocks.TORCH] >= 12 && m.quest >= 4 && m.heat == 0);
        int embers = 0;
        for (int i = 0; m != null && i < m.w.t.length; i++) {
            embers += m.w.t[i] == Blocks.EMBER ? 1 : 0;
        }
        Check.t("версия 1: в нетронутых местах появился жаровик (" + embers + ")", embers > 0);
        Check.t("версия 1 с предметом из версии 2 отклоняется", Codec.decode(v1record(4242, Codec.diffRle(old.t, old.orig),
                new int[] {Blocks.CLOAK, 1})) == null);
        byte[] rleBad = Codec.diffRle(old.t, old.orig);
        rleBad[rleBad.length - 1] = (byte) Blocks.MOSS;
        Check.t("версия 1 с блоком из версии 2 отклоняется", Codec.decode(v1record(4242, rleBad, new int[0])) == null);

        // без RMS (на ПК) сохранение не роняет игру
        boolean thrown = false;
        try {
            Codec.save(p);
            Check.t("без хранилища загрузки нет", Codec.load() == null);
        } catch (Throwable e) {
            thrown = true;
        }
        Check.t("без хранилища сохранение не падает", !thrown);
        Check.done("SaveTest");
    }

    /** Запись в формате версии 1 ("NDR1"), как её писала прежняя игра. inv - пары (id, сколько). */
    static byte[] v1record(int seed, byte[] rle, int[] inv) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(0x4E445231);
            o.writeInt(seed);
            o.writeInt(1234);
            o.writeInt(128 * 128 + 16);
            o.writeInt(10 * 128);
            o.writeInt(128 * 128 + 16);
            o.writeInt(10 * 128);
            o.writeByte(8);
            o.writeByte(1);
            o.writeByte(Play.AIM_FL);
            o.writeByte(0);
            o.writeInt(5);
            for (int i = 0; i < Play.HOT; i++) {
                o.writeByte(i == 0 && inv.length > 0 ? inv[0] : 0);
            }
            o.writeByte(inv.length / 2);
            for (int i = 0; i < inv.length; i += 2) {
                o.writeByte(inv[i]);
                o.writeShort(inv[i + 1]);
            }
            o.writeInt(rle.length);
            o.write(rle);
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }
}
