package jmevm;

import javax.microedition.midlet.MIDlet;

/** Что машине нужно от программы, внутри которой она работает (JME Javac). */
public interface VmHost {
    /** Настоящий MIDlet: ему уходят Display.getDisplay(this) и т.п. */
    MIDlet midlet();

    /** Программа вызвала notifyDestroyed(): вернуться в редактор. */
    void exit();

    /** Необработанное исключение в обратном вызове или потоке программы. */
    void error(Throwable t);
}
