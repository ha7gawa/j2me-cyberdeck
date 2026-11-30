package jme.lang;

/**
 * Замена java.lang.ClassNotFoundException: в CLDC нет конструктора
 * с причиной и метода getException(), а Janino ими пользуется.
 */
public class ClassNotFoundException extends Exception {

    private final Throwable cause;

    public ClassNotFoundException(String message) {
        this(message, null);
    }

    public ClassNotFoundException(String message, Throwable cause) {
        super(cause == null ? message : message + ": " + cause.toString());
        this.cause = cause;
    }

    public Throwable getException() {
        return cause;
    }
}
