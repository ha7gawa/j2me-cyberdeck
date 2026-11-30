package jmevm;

/**
 * Экземпляр класса пользователя. Поля лежат в fi (числа) и fo (ссылки).
 * peer - настоящий объект телефона, если класс наследует класс API
 * (например Exception): ему уходят унаследованные методы API.
 */
public final class VmObject {
    final VmClass cls;
    final Vm vm;
    final int[] fi;
    final Object[] fo;
    Object peer;
    VmListener listener;    // адаптер для CommandListener, Runnable и т.п.

    VmObject(VmClass cls, Vm vm) {
        this.cls = cls;
        this.vm = vm;
        this.fi = new int[cls.nI];
        this.fo = new Object[cls.nO];
    }

    /** Чтобы StringBuffer.append(obj) и т.п. видели toString() пользователя. */
    public String toString() {
        Object r = vm.callObjectMethod(this, "toString()Ljava/lang/String;", null);
        return r != null ? (String) r : cls.name.replace('/', '.') + "@" + Integer.toHexString(System.identityHashCode(this));
    }

    public boolean equals(Object o) {
        Object r = vm.callObjectMethod(this, "equals(Ljava/lang/Object;)Z", o);
        return r != null ? ((Integer) r).intValue() != 0 : this == o;
    }

    public int hashCode() {
        Object r = vm.callObjectMethod(this, "hashCode()I", null);
        return r != null ? ((Integer) r).intValue() : System.identityHashCode(this);
    }
}

/** Объект API, созданный инструкцией new, но ещё без вызова конструктора. */
final class Uninit {
    final String cls;

    Uninit(String cls) {
        this.cls = cls;
    }
}

/** Исключение пользователя (объект VmObject), летящее через интерпретатор. */
final class VmThrow extends RuntimeException {
    final Object exc;

    VmThrow(Object exc) {
        super(String.valueOf(exc));
        this.exc = exc;
    }
}

/** Ошибка связывания в программе пользователя (в CLDC нет NoSuchMethodError и т.п.). */
final class VmError extends Error {
    VmError(String message) {
        super(message);
    }
}
