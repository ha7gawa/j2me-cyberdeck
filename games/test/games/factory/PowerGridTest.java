package games.factory;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;

import javax.imageio.ImageIO;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;

/**
 * Проверки «Цеха» 0.6: энергосеть (день/ночь, солнце, батарея, ТЭЦ, ЛЭП), программируемый
 * контроллер (правила СТОП/ПУСК), сохранение формата 3 и снимки x3 (вид сверху, изометрия, 3D,
 * редактор контроллера).
 */
public class PowerGridTest {
    static int passed, failed;
    static File dir, big;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("OK   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + (detail == null ? "" : " : " + detail));
        }
    }

    static void check(String name, boolean ok) {
        check(name, ok, null);
    }

    static class Host implements games.GameHost {
        public void exitGame() {
        }

        public Display display() {
            return null;
        }
    }

    static void shot(FactoryGame g, String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        g.paintTo(new Graphics(im));
        ImageIO.write(im, "png", new File(dir, name + ".png"));
        BufferedImage x3 = new BufferedImage(128 * 3, 160 * 3, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 160 * 3; y++) {
            for (int x = 0; x < 128 * 3; x++) {
                x3.setRGB(x, y, im.getRGB(x / 3, y / 3));
            }
        }
        ImageIO.write(x3, "png", new File(big, name + ".png"));
        System.out.println("     снимок " + name);
    }

    static World flatPower() {
        World w = new World(20261129L, World.M_POWER, 0, null);
        for (int y = 0; y < World.H; y++) {
            for (int x = 0; x < World.W; x++) {
                w.setTerrain(x, y, World.T_GROUND);
            }
        }
        for (int k = 1; k < World.NI; k++) {
            w.stock[k] = 500;
        }
        w.lvl = 4;
        return w;
    }

    public static void main(String[] args) throws Exception {
        dir = new File(args.length > 0 ? args[0] : ".");
        dir.mkdirs();
        big = new File(dir, "x3");
        big.mkdirs();

        // 1. Покрытие ЛЭП и дальний бур без питания
        World w = flatPower();
        int hx = w.hubX, hy = w.hubY;
        int fx = hx + 12, fy = hy;
        w.setTerrain(fx, fy, World.T_IRON);
        check("постройка дальнего бура", w.place(fx, fy, World.B_DRILL, 1) == World.OK);
        for (int i = 0; i < 40; i++) {
            w.tick();
        }
        check("дальний бур без ЛЭП стоит", w.o[fy * World.W + fx] == 0 && !w.isPowered(fy * World.W + fx));
        check("опора ЛЭП 1", w.place(hx + 6, hy, World.B_POLE, 0) == World.OK);
        check("опора ЛЭП 2", w.place(hx + 11, hy, World.B_POLE, 0) == World.OK);
        for (int i = 0; i < 40; i++) {
            w.tick();
        }
        check("после протяжки ЛЭП бур заработал", w.o[fy * World.W + fx] > 0 && w.isPowered(fy * World.W + fx),
            "out=" + w.o[fy * World.W + fx] + " wires=" + w.nWires);

        // 2. Солнце днём, заряд батареи и разряд ночью + резервная ТЭЦ через контроллер
        World p = flatPower();
        int px = p.hubX, py = p.hubY;
        // 5 буров = 50 кВт (больше 30 кВт Базы -> нужны солнце/батареи/ТЭЦ)
        for (int k = 0; k < 5; k++) {
            p.setTerrain(px - 4, py - 2 + k, World.T_IRON);
            p.place(px - 4, py - 2 + k, World.B_DRILL, 1);
            for (int bx = px - 3; bx < px; bx++) {
                p.place(bx, py - 2 + k, World.B_BELT, 1);
            }
        }
        p.place(px + 3, py, World.B_POLE, 0);
        p.place(px + 4, py - 1, World.B_SOLAR, 0);
        p.place(px + 4, py, World.B_SOLAR, 0);
        p.place(px + 3, py + 1, World.B_BATT, 0);
        // Резервная ТЭЦ + угольный бур + контроллер «Заряд < 50% -> ПУСК»
        p.setTerrain(px + 3, py + 3, World.T_COAL);
        p.place(px + 3, py + 3, World.B_DRILL, 1);
        p.place(px + 4, py + 3, World.B_GEN, 0);
        p.place(px + 4, py + 4, World.B_CTRL, 0);
        p.setCtrl(px + 4, py + 4, World.C_BLT, World.I_IRON, 10, 1); // Заряд < 50% -> ПУСК

        for (int t = 0; t < 400; t++) {
            p.tick();
        }
        int dayBatt = p.battCharge;
        int daySup = p.pwrSup;
        check("днём солнце питает цех и заряжает батарею", dayBatt > 1000 && daySup >= 80 && !p.isNight(),
            "batt=" + dayBatt + " sup=" + daySup);

        // Прокрутить до ночи (тик 620)
        while (p.tick < 620) {
            p.tick();
        }
        check("ночью солнце = 0%, батарея держит сеть", p.isNight() && p.sunPct() == 0 && p.pwrPct == 100,
            "sun=" + p.sunPct() + " pct=" + p.pwrPct + " batt=" + p.battPct + "%");

        // 3. Контроллер «ЕСЛИ ЖП > 100 -> СТОП» на обычной карте
        World c = new World(7);
        for (int y = 0; y < World.H; y++) {
            for (int x = 0; x < World.W; x++) {
                c.setTerrain(x, y, World.T_GROUND);
            }
        }
        c.stock[World.I_IRON] = 200;
        c.stock[World.I_BRICK] = 100;
        c.setTerrain(c.hubX - 3, c.hubY, World.T_IRON);
        c.place(c.hubX - 3, c.hubY, World.B_DRILL, 1);
        c.place(c.hubX - 3, c.hubY + 1, World.B_CTRL, 0); // смотрит вверх в бур, правило по умолч. ЖП>100->СТОП
        for (int t = 0; t < 40; t++) {
            c.tick();
        }
        check("контроллер остановил бур при ЖП > 100", c.o[c.hubY * World.W + c.hubX - 3] == 0
            && c.halted[c.hubY * World.W + c.hubX - 3] == 1);
        c.stock[World.I_IRON] = 50;
        for (int t = 0; t < 40; t++) {
            c.tick();
        }
        check("контроллер запустил бур при ЖП <= 100", c.o[c.hubY * World.W + c.hubX - 3] > 0
            && c.halted[c.hubY * World.W + c.hubX - 3] == 0);

        // 4. Сохранение/загрузка формата 3
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        p.save(new DataOutputStream(bo));
        World p2 = World.load(new DataInputStream(new ByteArrayInputStream(bo.toByteArray())));
        check("сохранение/загрузка энергосети и батареи", p2.hasPower() && p2.battCharge == p.battCharge
            && p2.nWires == p.nWires && p2.bt[(py + 4) * World.W + (px + 4)] == World.B_CTRL,
            "batt=" + p2.battCharge + "/" + p.battCharge + " wires=" + p2.nWires);

        // 5. Снимки экранов (сверху, изометрия, 3D, редактор контроллера)
        FactoryGame g = new FactoryGame();
        g.init(new Host());
        g.setWorld(p, px + 4, py + 4);
        g.screen = FactoryGame.S_PLAY;
        g.view = FactoryGame.V_TOP;
        shot(g, "power_01_top");
        // Открыть редактор контроллера клавишей 5
        g.press(-5);
        g.release(-5);
        check("5 на контроллере открывает редактор", g.screen == FactoryGame.S_CTRL);
        shot(g, "power_02_ctrl_ui");
        g.press(-5);
        g.release(-5);
        check("5 закрывает редактор контроллера", g.screen == FactoryGame.S_PLAY);
        g.setWorld(p, px + 2, py + 1);
        g.cycleView(); // изометрия
        shot(g, "power_03_iso");
        g.cycleView(); // 3D
        shot(g, "power_04_3d");

        String fp = SelfCheck.power();
        System.out.println("     SelfCheck.power() = " + fp);
        check("SelfCheck.power() детерминирован", fp.equals(SelfCheck.power()));

        System.out.println("factory power: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
