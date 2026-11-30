package jmevm;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Item;
import javax.microedition.lcdui.ItemCommandListener;
import javax.microedition.lcdui.ItemStateListener;
import javax.microedition.lcdui.game.GameCanvas;

/**
 * Посредники между телефоном и программой в JME VM. Телефон вызывает
 * их методы (paint, keyPressed, commandAction, run...), они передают
 * вызов в машину, если класс пользователя такой метод определил.
 */
interface VmPeer {
    /** Объект программы, которому принадлежит посредник. */
    VmObject vmObject();

    /** Особые методы (например защищённый GameCanvas.getGraphics). */
    Object special(String key, Object[] args) throws Throwable;
}

final class Peers {
    static final Object NOT_HANDLED = new Object();

    private Peers() {
    }

    static Object[] a0() {
        return new Object[0];
    }

    static Object[] a1(Object x) {
        return new Object[] {x};
    }

    static Object[] a2(Object x, Object y) {
        return new Object[] {x, y};
    }

    static Integer i(int v) {
        return new Integer(v);
    }
}

final class VmCanvas extends Canvas implements VmPeer {
    private final VmObject o;

    VmCanvas(VmObject o) {
        this.o = o;
    }

    public VmObject vmObject() {
        return o;
    }

    public Object special(String key, Object[] a) {
        return Peers.NOT_HANDLED;
    }

    protected void paint(Graphics g) {
        o.vm.callback(o, "paint(Ljavax/microedition/lcdui/Graphics;)V", Peers.a1(g));
    }

    protected void keyPressed(int k) {
        o.vm.callback(o, "keyPressed(I)V", Peers.a1(Peers.i(k)));
    }

    protected void keyReleased(int k) {
        o.vm.callback(o, "keyReleased(I)V", Peers.a1(Peers.i(k)));
    }

    protected void keyRepeated(int k) {
        o.vm.callback(o, "keyRepeated(I)V", Peers.a1(Peers.i(k)));
    }

    protected void pointerPressed(int x, int y) {
        o.vm.callback(o, "pointerPressed(II)V", Peers.a2(Peers.i(x), Peers.i(y)));
    }

    protected void pointerReleased(int x, int y) {
        o.vm.callback(o, "pointerReleased(II)V", Peers.a2(Peers.i(x), Peers.i(y)));
    }

    protected void pointerDragged(int x, int y) {
        o.vm.callback(o, "pointerDragged(II)V", Peers.a2(Peers.i(x), Peers.i(y)));
    }

    protected void showNotify() {
        o.vm.callback(o, "showNotify()V", Peers.a0());
    }

    protected void hideNotify() {
        o.vm.callback(o, "hideNotify()V", Peers.a0());
    }

    protected void sizeChanged(int w, int h) {
        o.vm.callback(o, "sizeChanged(II)V", Peers.a2(Peers.i(w), Peers.i(h)));
    }
}

final class VmGameCanvas extends GameCanvas implements VmPeer {
    private final VmObject o;

    VmGameCanvas(VmObject o, boolean suppressKeyEvents) {
        super(suppressKeyEvents);
        this.o = o;
    }

    public VmObject vmObject() {
        return o;
    }

    public Object special(String key, Object[] a) {
        if (key.equals("getGraphics()Ljavax/microedition/lcdui/Graphics;")) {
            return getGraphics();
        }
        return Peers.NOT_HANDLED;
    }

    public void paint(Graphics g) {
        if (o.vm.callback(o, "paint(Ljavax/microedition/lcdui/Graphics;)V", Peers.a1(g)) == Vm.NO_METHOD) {
            super.paint(g);
        }
    }

    protected void keyPressed(int k) {
        o.vm.callback(o, "keyPressed(I)V", Peers.a1(Peers.i(k)));
    }

    protected void keyReleased(int k) {
        o.vm.callback(o, "keyReleased(I)V", Peers.a1(Peers.i(k)));
    }

    protected void keyRepeated(int k) {
        o.vm.callback(o, "keyRepeated(I)V", Peers.a1(Peers.i(k)));
    }

    protected void showNotify() {
        o.vm.callback(o, "showNotify()V", Peers.a0());
    }

    protected void hideNotify() {
        o.vm.callback(o, "hideNotify()V", Peers.a0());
    }

    protected void sizeChanged(int w, int h) {
        o.vm.callback(o, "sizeChanged(II)V", Peers.a2(Peers.i(w), Peers.i(h)));
    }
}

final class VmThread extends Thread implements VmPeer {
    private final VmObject o;

    VmThread(VmObject o, Runnable r, String name) {
        super(r == null ? null : r, name == null ? "vm" : name);
        this.o = o;
    }

    VmThread(VmObject o, String name) {
        super(name == null ? "vm" : name);
        this.o = o;
    }

    public VmObject vmObject() {
        return o;
    }

    public Object special(String key, Object[] a) {
        return Peers.NOT_HANDLED;
    }

    public void run() {
        if (o.vm.callback(o, "run()V", Peers.a0()) == Vm.NO_METHOD) {
            super.run();
        }
    }
}

final class VmTimerTask extends java.util.TimerTask implements VmPeer {
    private final VmObject o;

    VmTimerTask(VmObject o) {
        this.o = o;
    }

    public VmObject vmObject() {
        return o;
    }

    public Object special(String key, Object[] a) {
        return Peers.NOT_HANDLED;
    }

    public void run() {
        o.vm.callback(o, "run()V", Peers.a0());
    }
}

/** Слушатели и Runnable: объект пользователя, реализующий интерфейс API. */
final class VmListener implements VmPeer, CommandListener, ItemStateListener, ItemCommandListener, Runnable {
    private final VmObject o;

    VmListener(VmObject o) {
        this.o = o;
    }

    public VmObject vmObject() {
        return o;
    }

    public Object special(String key, Object[] a) {
        return Peers.NOT_HANDLED;
    }

    public void commandAction(Command c, Displayable d) {
        o.vm.callback(o, "commandAction(Ljavax/microedition/lcdui/Command;Ljavax/microedition/lcdui/Displayable;)V",
                Peers.a2(c, d));
    }

    public void commandAction(Command c, Item i) {
        o.vm.callback(o, "commandAction(Ljavax/microedition/lcdui/Command;Ljavax/microedition/lcdui/Item;)V",
                Peers.a2(c, i));
    }

    public void itemStateChanged(Item i) {
        o.vm.callback(o, "itemStateChanged(Ljavax/microedition/lcdui/Item;)V", Peers.a1(i));
    }

    public void run() {
        o.vm.callback(o, "run()V", Peers.a0());
    }
}

/**
 * Глобальная блокировка машины: в один момент интерпретирует один поток.
 * На время вызовов API (sleep, repaint...) отпускается, иначе игровой
 * цикл с Thread.sleep не дал бы телефону вызвать paint.
 */
final class Gil {
    private Thread owner;
    private int count;
    private int waiters;    // будим потоки, только если кто-то ждёт

    private void await(Thread me) {
        while (owner != null && owner != me) {
            waiters++;
            try {
                wait();
            } catch (InterruptedException e) {
                // ждём дальше
            } finally {
                waiters--;
            }
        }
    }

    synchronized void acquire() {
        Thread me = Thread.currentThread();
        await(me);
        owner = me;
        count++;
    }

    synchronized void release() {
        if (--count == 0) {
            owner = null;
            if (waiters > 0) {
                notifyAll();
            }
        }
    }

    /** Отпустить полностью перед ждущим вызовом API; вернуть глубину для restore. */
    synchronized int releaseAll() {
        int c = count;
        count = 0;
        owner = null;
        if (waiters > 0) {
            notifyAll();
        }
        return c;
    }

    synchronized void restore(int c) {
        Thread me = Thread.currentThread();
        await(me);
        owner = me;
        count = c;
    }
}
