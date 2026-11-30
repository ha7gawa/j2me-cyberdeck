package games.luchina;

import java.util.Hashtable;
import java.util.Random;

/**
 * Сохранение: туда и обратно без потерь; мусор, обрезки, чужая версия, испорченный байт, числа вне
 * пределов - не загружаются и ничего не роняют (новая игра); настройки переживают перезапуск.
 */
public class SaveTest {
    /** Состояние развития (без положения врагов и камеры). */
    static String prog(Sim s) {
        return s.sparks + " " + s.lv[0] + s.lv[1] + s.lv[2] + " " + s.flasksMax + " " + s.flint + " " + s.weapons + " "
            + s.weapon + " " + s.upg[0] + s.upg[1] + s.upg[2] + s.upg[3] + " " + s.litMask + " " + s.rest + " " + s.items
            + " " + s.bossDead + " " + s.deaths + " " + s.dropOn + s.dropX + "," + s.dropZ + "," + s.dropY + ","
            + s.dropAmt + " " + s.w.gateOpen[0] + s.w.gateOpen[1] + s.w.gateOpen[2] + s.w.elOn + s.w.elH + " "
            + s.w.fogOn[0] + s.w.fogOn[1] + " " + s.tick;
    }

    public static void main(String[] a) {
        Store.mem = new Hashtable();
        Sim s = new Sim();
        s.sparks = 4321;
        s.lv[0] = 3;
        s.lv[1] = 2;
        s.lv[2] = 5;
        s.flasksMax = 4;
        s.flint = 2;
        s.weapons = 0x0B;
        s.weapon = 3;
        s.upg[3] = 2;
        s.litMask = 3;
        s.rest = 1;
        s.items = 0x55;
        s.bossDead = 1;
        s.deaths = 7;
        s.dropOn = true;
        s.dropX = 3000;
        s.dropZ = 5000;
        s.dropY = 0;
        s.dropAmt = 900;
        s.w.gateOpen[0] = true;
        s.w.gateOpen[2] = true;
        s.w.elOn = true;
        s.w.elH = World.EL_TOP;
        s.w.fogOn[0] = false;
        s.tick = 12345;
        Store st = Store.create();
        st.eco = true;
        st.sound = false;
        byte[] b = st.pack(s);
        T.check("запись небольшая (< 120 байт)", b != null && b.length < 120, b.length + " байт");
        Sim s2 = new Sim();
        Store st2 = Store.create();
        T.check("загрузилось", st2.unpack(b, s2));
        T.check("всё развитие на месте", prog(s).equals(prog(s2)), prog(s2));
        T.check("настройки на месте", st2.eco && !st2.sound && st2.autoCam);
        T.check("ходок у светца сохранения (в кузне)", Mth.abs(s2.pl.x - (World.REST_X[1] * 256 + 128)) < 300);
        T.check("решётка открыта, подъёмник наверху (высоты клеток)", s2.w.hc(12, 10) == 0 && s2.w.hc(44, 28) == 0);
        T.check("Звонарь не встал", !s2.en[s2.bossIdx[0]].alive());
        // мусор
        Random r = new Random(3);
        int bad = 0;
        for (int i = 0; i < 3000; i++) {
            byte[] g = new byte[r.nextInt(150)];
            r.nextBytes(g);
            if (i % 3 == 0 && g.length > 5) {
                g[0] = 'L';
                g[1] = 'U';
                g[2] = 'C';
                g[3] = 0;
                g[4] = 1;
            }
            try {
                if (Store.create().unpack(g, new Sim())) {
                    bad++;
                }
            } catch (Throwable e) {
                bad += 1000;
            }
        }
        T.check("3000 записей-мусора: ни одна не принята, ни одного исключения", bad == 0, "" + bad);
        // обрезки
        bad = 0;
        for (int n = 0; n < b.length; n++) {
            byte[] c = new byte[n];
            System.arraycopy(b, 0, c, 0, n);
            if (Store.create().unpack(c, new Sim())) {
                bad++;
            }
        }
        T.check("обрезанная запись (любой длины) не принимается", bad == 0);
        // любой байт испорчен
        bad = 0;
        for (int k = 0; k < b.length; k++) {
            byte[] c = (byte[]) b.clone();
            c[k] ^= 0x10;
            Sim t = new Sim();
            String before = prog(t);
            if (Store.create().unpack(c, t) || !prog(t).equals(before)) {
                bad++;
            }
        }
        T.check("испорченный байт в любом месте - отказ, игра не тронута", bad == 0, bad + "");
        // чужая версия
        byte[] v = (byte[]) b.clone();
        v[4] = 2;
        T.check("другая версия - не наша запись", !Store.create().unpack(v, new Sim()));
        // правильная CRC, но числа вне пределов
        Sim w = new Sim();
        w.weapons = 0;
        T.check("числа вне пределов (нет тесака) - отказ", !Store.create().unpack(Store.create().pack(w), new Sim()));
        w = new Sim();
        w.rest = 2;
        w.litMask = 4;
        w.lv[0] = 99;
        T.check("ступень 99 - отказ", !Store.create().unpack(Store.create().pack(w), new Sim()));
        // через RMS-заглушку: сохранить, проверить «есть»
        Store.mem = new Hashtable();
        T.check("пусто - сохранения нет", !Store.exists());
        Store.write(new byte[] {1, 2, 3});
        T.check("мусор в хранилище - «сохранения нет»", !Store.exists());
        T.check("сохранение пишется", st.save(s) && Store.exists());
        Store st3 = Store.create();
        st3.loadSettings();
        T.check("настройки читаются отдельно (на титуле)", st3.eco && !st3.sound);
        // игра: мусор в хранилище - титул без «Продолжить», новая игра идёт
        Store.mem = new Hashtable();
        Store.write(new byte[] {'L', 'U', 'C', 0, 1, 0, 0, 0, 9, 1, 2});
        LuchinaGame g = new LuchinaGame();
        LuchinaGame.mute = true;
        g.init(T.HOST);
        g.frame();
        T.check("игра с мусором в хранилище стартует (титул)", g.state == LuchinaGame.ST_TITLE);
        T.tap(g, -5);
        T.check("первый пункт - новая игра", g.state == LuchinaGame.ST_PLAY && g.sim.sparks == 0);
        T.check("и сразу записала годное сохранение", Store.exists());
        T.done("SaveTest");
    }
}
