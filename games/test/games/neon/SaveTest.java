package games.neon;

import java.util.Hashtable;
import java.util.Random;

import games.Crc;

/**
 * Запись карьеры: туда и обратно - те же байты; мусор, обрезки, порченые байты, чужая версия -
 * чистая карьера без исключений; числа вне пределов (при верном CRC) - обрезаются; игра стартует
 * с испорченной записью.
 */
public class SaveTest {
    public static void main(String[] a) {
        Career c = new Career();
        c.money = 12345;
        c.rep = 321;
        c.owned[1] = true;
        c.car = 1;
        c.own[1][Tune.P_ENGINE] = 2;
        c.lv[1][Tune.P_ENGINE] = 1;
        c.own[1][Tune.P_TYRES] = 1 | 8;
        c.lv[1][Tune.P_TYRES] = 3;
        c.col[1][Tune.C_GLOW] = 4;
        c.place[3] = 2;
        c.score[2] = 17000;
        c.bosses = 1;
        c.races = 9;
        c.wins = 4;
        c.eco = true;
        byte[] b = c.toBytes();
        Career d = new Career();
        T.check("туда и обратно: прочиталось", d.fromBytes(b));
        T.check("туда и обратно: те же байты", Crc.of(d.toBytes()).equals(Crc.of(b)), b.length + " байт");
        T.check("туда и обратно: деньги, машина, детали, окраска, места, настройки", d.money == 12345 && d.car == 1
            && d.lv[1][Tune.P_TYRES] == 3 && d.col[1][Tune.C_GLOW] == 4 && d.place[3] == 2 && d.score[2] == 17000 && d.eco);
        // мусор
        Random rnd = new Random(7);
        int bad = 0, ex = 0;
        for (int k = 0; k < 2000; k++) {
            byte[] g;
            int kind = k % 4;
            if (kind == 0) {
                g = new byte[rnd.nextInt(200)];
                rnd.nextBytes(g);
            } else if (kind == 1) {
                g = new byte[rnd.nextInt(b.length)];
                System.arraycopy(b, 0, g, 0, g.length);
            } else {
                g = (byte[]) b.clone();
                int n = 1 + rnd.nextInt(kind == 2 ? 1 : 6);
                for (int q = 0; q < n; q++) {
                    g[rnd.nextInt(g.length)] ^= (byte) (1 << rnd.nextInt(8));
                }
            }
            Career e = new Career();
            try {
                if (!e.fromBytes(g)) {
                    bad++;
                    if (e.money != 1500 || e.car != 0 || !e.owned[0] || e.owned[1]) {
                        ex++;
                    }
                }
            } catch (Throwable t) {
                ex++;
            }
        }
        T.check("2000 испорченных записей: ни одного исключения, испорченные - чистая карьера", ex == 0 && bad >= 1990,
            "отвергнуто " + bad);
        // числа вне пределов при верном CRC
        byte[] raw = c.toBytes();
        byte[] body = new byte[raw.length - 4];
        System.arraycopy(raw, 0, body, 0, body.length);
        body[6] = (byte) 0x7F;          // деньги: старший байт - очень много
        body[14] = 9;                   // машина 9
        body[19] = 50;                  // уровень мотора купленный - 50
        byte[] fixed = withCrc(body);
        Career f = new Career();
        boolean ok = f.fromBytes(fixed);
        T.check("числа вне пределов обрезаются, машина - своя", ok && f.money <= 9999999 && f.car >= 0 && f.car < Tune.NC
            && f.owned[f.car] && f.own[0][Tune.P_ENGINE] <= 3, "деньги " + f.money + ", машина " + f.car);
        byte[] ver = (byte[]) body.clone();
        ver[5] = 9;
        T.check("чужая версия - чистая карьера", !new Career().fromBytes(withCrc(ver)));
        // игра стартует с мусором в RMS
        Career.mem = new Hashtable();
        Career.mem.put(Career.KEY, new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13});
        NeonGame g = new NeonGame();
        g.init(T.HOST);
        T.check("игра с мусором в RMS стартует с чистой карьерой", g.career.money == 1500 && g.state == NeonGame.S_TITLE);
        g.career.money = 777;
        g.career.save();
        NeonGame h = new NeonGame();
        h.init(T.HOST);
        T.check("после записи игра читает свою карьеру", h.career.money == 777);
        T.done("SaveTest");
    }

    static byte[] withCrc(byte[] body) {
        int crc = ~Crc.bytes(0xFFFFFFFF, body, 0, body.length);
        byte[] r = new byte[body.length + 4];
        System.arraycopy(body, 0, r, 0, body.length);
        r[body.length] = (byte) (crc >>> 24);
        r[body.length + 1] = (byte) (crc >>> 16);
        r[body.length + 2] = (byte) (crc >>> 8);
        r[body.length + 3] = (byte) crc;
        return r;
    }
}
