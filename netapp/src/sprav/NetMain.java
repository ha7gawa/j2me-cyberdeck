package sprav;

import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.midlet.MIDlet;

/** NokiaNet: encrypted web browser over the Noise IK gateway and connectivity tester. */
public final class NetMain extends MIDlet implements CommandListener {

    private Display display;
    private GwUi gw;

    private GwUi gw() {
        if (gw == null) {
            gw = new GwUi(display, new Runnable() {
                public void run() {
                    showMenu();
                }
            });
        }
        return gw;
    }

    private List menu;
    private final Command exit = new Command("Выход", Command.EXIT, 1);
    private final Command back = new Command("Назад", Command.BACK, 1);

    protected void startApp() {
        if (display == null) {
            display = Display.getDisplay(this);
            Store.load();
        }
        showMenu();
    }

    void showMenu() {
        if (menu == null) {
            menu = new List("Сеть", List.IMPLICIT);
            menu.append("Шлюз на Raspberry Pi", null);
            menu.append("Проверка интернета", null);
            menu.append("Самопроверка", null);
            menu.append("О программе", null);
            menu.addCommand(exit);
            menu.setCommandListener(this);
        }
        display.setCurrent(menu);
    }

    public void commandAction(Command c, Displayable d) {
        if (c == exit) {
            notifyDestroyed();
            return;
        }
        if (d != menu) {
            showMenu();
            return;
        }
        int i = menu.getSelectedIndex();
        if (i == 0) {
            gw().show();
        } else if (i == 2) {
            SelfTest t = new SelfTest("NokiaNet", getAppProperty("MIDlet-Version"), display, menu);
            SelfTests.addCrypto(t);
            SpeedTests.add(t, true);
            t.addRms();
            t.addCardFile();
            SelfTests.addGateway(t, gw(), false);
            t.start();
        } else if (i == 1) {
            final Form wait = new Form("Интернет");
            wait.append("Проверяю...\nТелефон спросит разрешение на сеть - ответь «Да».");
            display.setCurrent(wait);
            new Thread() {
                public void run() {
                    Form f = new Form("Интернет");
                    f.append(new StringItem(null, NetCheck.run()));
                    f.addCommand(back);
                    f.setCommandListener(NetMain.this);
                    display.setCurrent(f);
                }
            }.start();
        } else {
            Form f = new Form("О программе");
            f.append("NokiaNet (j2me-cyberdeck).\n\n"
                    + "Шлюз: защищённый канал до Raspberry Pi / Linux по протоколу "
                    + "Noise IK (X25519, ChaCha20-Poly1305, SHA-256) со сжатием zlib.");
            f.addCommand(back);
            f.setCommandListener(this);
            display.setCurrent(f);
        }
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean u) {
    }
}
