package sprav;

import javax.microedition.lcdui.Display;
import javax.microedition.midlet.MIDlet;

/**
 * NokiaChat: Telegram and AI chat client over an encrypted Noise IK gateway.
 */
public final class ChatMain extends MIDlet {

    private Display display;
    private GwUi ui;

    protected void startApp() {
        if (display == null) {
            display = Display.getDisplay(this);
            Store.load();
            GwUi.appVersion = getAppProperty("MIDlet-Version");
            ui = new GwUi(display, new Runnable() {
                public void run() {
                    notifyDestroyed();
                }
            }, true);
        }
        ui.show();
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
    }
}
