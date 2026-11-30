package jme.lang;

/** В CLDC 1.1 этого класса нет. Бросается при разборе испорченного .class. */
public class ClassFormatError extends Error {
    public ClassFormatError() {
    }

    public ClassFormatError(String message) {
        super(message);
    }
}
