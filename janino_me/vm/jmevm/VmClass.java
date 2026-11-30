package jmevm;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Hashtable;

/**
 * Класс пользователя, прочитанный из .class. Константы, поля, методы.
 * Поля экземпляра раскладываются по двум массивам: int[] (числа; long и
 * double занимают по две ячейки) и Object[] (ссылки).
 */
final class VmClass {

    static final int ACC_STATIC = 0x0008;
    static final int ACC_INTERFACE = 0x0200;
    static final int ACC_ABSTRACT = 0x0400;

    String name;
    String superName;
    String[] ifaces;
    int access;

    // пул констант
    byte[] tag;
    int[] cpA;          // int/float биты; индекс для Class/String; class/nameType для ссылок
    int[] cpB;          // второй индекс для ссылок и NameAndType
    long[] cpL;         // long/double биты
    String[] utf;
    Object[] resolved;  // кэш разрешённых ссылок по индексу пула

    VmField[] fields;
    VmMethod[] methods;

    // связывание
    VmClass superClass;     // null, если предок - класс телефона
    String hostSuper;       // ближайший предок из API телефона
    int nI;                 // ячеек int у экземпляра, вместе с предками
    int nO;                 // ячеек Object у экземпляра
    int[] sI;               // статические поля
    Object[] sO;
    Hashtable vtable;       // "имя дескриптор" -> VmMethod, с унаследованными
    boolean linked;
    boolean initStarted;

    static VmClass parse(byte[] b) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
        if (in.readInt() != 0xCAFEBABE) {
            throw new IOException("not a class file");
        }
        in.readUnsignedShort();
        in.readUnsignedShort();
        VmClass c = new VmClass();
        int n = in.readUnsignedShort();
        c.tag = new byte[n];
        c.cpA = new int[n];
        c.cpB = new int[n];
        c.cpL = new long[n];
        c.utf = new String[n];
        c.resolved = new Object[n];
        for (int i = 1; i < n; i++) {
            int t = in.readUnsignedByte();
            c.tag[i] = (byte) t;
            switch (t) {
                case 1:
                    c.utf[i] = in.readUTF();
                    break;
                case 3:
                case 4:
                    c.cpA[i] = in.readInt();
                    break;
                case 5:
                case 6:
                    c.cpL[i] = in.readLong();
                    i++;
                    break;
                case 7:
                case 8:
                    c.cpA[i] = in.readUnsignedShort();
                    break;
                case 9:
                case 10:
                case 11:
                case 12:
                    c.cpA[i] = in.readUnsignedShort();
                    c.cpB[i] = in.readUnsignedShort();
                    break;
                default:
                    throw new IOException("constant pool tag " + t);
            }
        }
        c.access = in.readUnsignedShort();
        c.name = c.className(in.readUnsignedShort());
        int sup = in.readUnsignedShort();
        c.superName = sup == 0 ? null : c.className(sup);
        c.ifaces = new String[in.readUnsignedShort()];
        for (int i = 0; i < c.ifaces.length; i++) {
            c.ifaces[i] = c.className(in.readUnsignedShort());
        }
        c.fields = new VmField[in.readUnsignedShort()];
        for (int i = 0; i < c.fields.length; i++) {
            VmField f = new VmField();
            f.access = in.readUnsignedShort();
            f.name = c.utf[in.readUnsignedShort()];
            f.desc = c.utf[in.readUnsignedShort()];
            f.kind = Desc.kind(f.desc.charAt(0));
            int na = in.readUnsignedShort();
            for (int k = 0; k < na; k++) {
                String an = c.utf[in.readUnsignedShort()];
                int len = in.readInt();
                if (an.equals("ConstantValue")) {
                    f.constIndex = in.readUnsignedShort();
                } else {
                    in.skipBytes(len);
                }
            }
            c.fields[i] = f;
        }
        c.methods = new VmMethod[in.readUnsignedShort()];
        for (int i = 0; i < c.methods.length; i++) {
            VmMethod m = new VmMethod();
            m.owner = c;
            m.access = in.readUnsignedShort();
            m.name = c.utf[in.readUnsignedShort()];
            m.desc = c.utf[in.readUnsignedShort()];
            Desc.fill(m.desc, m);
            int na = in.readUnsignedShort();
            for (int k = 0; k < na; k++) {
                String an = c.utf[in.readUnsignedShort()];
                int len = in.readInt();
                if (an.equals("Code")) {
                    m.maxStack = in.readUnsignedShort();
                    m.maxLocals = in.readUnsignedShort();
                    m.code = new byte[in.readInt()];
                    in.readFully(m.code);
                    int ne = in.readUnsignedShort();
                    m.ex = new int[ne * 4];
                    for (int e = 0; e < ne * 4; e++) {
                        m.ex[e] = in.readUnsignedShort();
                    }
                    int ca = in.readUnsignedShort();
                    for (int a = 0; a < ca; a++) {
                        in.readUnsignedShort();
                        in.skipBytes(in.readInt());
                    }
                } else {
                    in.skipBytes(len);
                }
            }
            c.methods[i] = m;
        }
        return c;
    }

    String className(int cpIndex) {
        return utf[cpA[cpIndex]];
    }

    boolean isInterface() {
        return (access & ACC_INTERFACE) != 0;
    }

    VmMethod findOwn(String name, String desc) {
        for (int i = 0; i < methods.length; i++) {
            if (methods[i].name.equals(name) && methods[i].desc.equals(desc)) {
                return methods[i];
            }
        }
        return null;
    }

    VmField findOwnField(String name) {
        for (int i = 0; i < fields.length; i++) {
            if (fields[i].name.equals(name)) {
                return fields[i];
            }
        }
        return null;
    }
}

/** Поле класса пользователя. */
final class VmField {
    int access;
    String name;
    String desc;
    char kind;
    int slot;
    int constIndex;

    boolean isStatic() {
        return (access & VmClass.ACC_STATIC) != 0;
    }
}

/** Метод класса пользователя. */
final class VmMethod {
    VmClass owner;
    int access;
    String name;
    String desc;
    int maxStack;
    int maxLocals;
    byte[] code;
    int[] ex;           // start, end, handler, catchType по 4 числа
    char[] args;        // вид каждого аргумента: I J F D A
    int argSlots;       // ячеек под аргументы (без this)
    char ret;           // I J F D A V

    boolean isStatic() {
        return (access & VmClass.ACC_STATIC) != 0;
    }

    boolean isAbstract() {
        return (access & VmClass.ACC_ABSTRACT) != 0;
    }
}

/** Разбор дескрипторов. */
final class Desc {
    private Desc() {
    }

    /** Вид значения: I (int, boolean, byte, char, short), J, F, D, A (ссылка), V. */
    static char kind(char c) {
        switch (c) {
            case 'J':
            case 'F':
            case 'D':
            case 'V':
                return c;
            case 'L':
            case '[':
                return 'A';
            default:
                return 'I';
        }
    }

    static int slots(char kind) {
        return kind == 'J' || kind == 'D' ? 2 : 1;
    }

    /** Заполняет вид аргументов и возврата. Работает и для MRef. */
    static void fill(String desc, Object target) {
        char[] tmp = new char[desc.length()];
        String[] types = new String[desc.length()];
        int n = 0;
        int slots = 0;
        int p = 1;
        while (desc.charAt(p) != ')') {
            int st = p;
            char c = desc.charAt(p);
            char k = kind(c);
            while (desc.charAt(p) == '[') {
                p++;
            }
            if (desc.charAt(p) == 'L') {
                p = desc.indexOf(';', p);
            }
            p++;
            if (k == 'A') {
                // "java/lang/String" для класса, "[I" и т.п. для массива
                types[n] = c == 'L' ? desc.substring(st + 1, p - 1) : desc.substring(st, p);
            }
            tmp[n++] = k;
            slots += slots(k);
        }
        char[] args = new char[n];
        System.arraycopy(tmp, 0, args, 0, n);
        String[] argTypes = new String[n];
        System.arraycopy(types, 0, argTypes, 0, n);
        char ret = kind(desc.charAt(p + 1));
        if (target instanceof VmMethod) {
            VmMethod m = (VmMethod) target;
            m.args = args;
            m.argSlots = slots;
            m.ret = ret;
        } else {
            MRef r = (MRef) target;
            r.args = args;
            r.argTypes = argTypes;
            r.argSlots = slots;
            r.ret = ret;
        }
    }
}

/** Разрешённая ссылка на метод из пула констант. */
final class MRef {
    String owner;
    String name;
    String desc;
    String key;         // "имя дескриптор" для vtable
    char[] args;
    String[] argTypes;  // имя класса для ссылочных аргументов, иначе null
    int argSlots;
    char ret;
    VmMethod direct;    // для static/special в классе пользователя
    int hostId = -1;    // номер в мосте, если метод из API телефона
    String hostOwner;   // для поиска в API при вызове через объект API
    String peerSuper;   // кэш: для объекта программы с этим предком API ...
    int peerId = -1;    // ... номер метода в мосте
}

/** Разрешённая ссылка на поле. */
final class FRef {
    VmClass owner;      // класс пользователя, где лежит поле (для static)
    int slot;
    char kind;
    int hostId = -1;    // статическое поле API
}
