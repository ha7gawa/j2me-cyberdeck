package jmevm;

import java.io.InputStream;
import java.io.PrintStream;
import java.util.Enumeration;
import java.util.Hashtable;

/**
 * JME VM: интерпретатор байт-кода JVM, написанный на Java ME.
 * Выполняет классы, которые JME Javac собрал прямо на телефоне,
 * без установки: устанавливать .jar неподписанной программе нельзя.
 * Вызовы классов телефона идут через сгенерированный мост (Bridge).
 */
public final class Vm {

    private final Hashtable classBytes = new Hashtable();   // имя -> byte[]
    private final Hashtable classes = new Hashtable();      // имя -> VmClass
    private final Hashtable hostClassCache = new Hashtable();
    private static Hashtable hostTypes;                     // имя -> String[]{super, ifaces...}

    /** Сюда идёт System.out и System.err программы пользователя. */
    public PrintStream out;

    /** Программа-хозяин (JME Javac): MIDlet, выход, ошибки. */
    public VmHost host;

    /** Результат callback, если у объекта нет такого метода. */
    static final Object NO_METHOD = new Object();

    private final Gil gil = new Gil();

    // регистры возврата из exec(); защищены gil
    int ri;
    long rl;
    Object ro;

    public Vm(PrintStream out) {
        this.out = out;
    }

    // ================= MIDlet и обратные вызовы =================

    /** Создать объект MIDlet программы и вызвать startApp(). */
    public Object startMidlet(String cls) throws Throwable {
        gil.acquire();
        VmObject o;
        try {
            VmClass c = load(cls.replace('.', '/'));
            if (c == null) {
                throw new RuntimeException("Нет класса " + cls);
            }
            if (!isAssignable(c, "javax/microedition/midlet/MIDlet")) {
                throw new RuntimeException(cls + " не наследует MIDlet");
            }
            initClass(c);
            o = new VmObject(c, this);
            VmMethod init = c.findOwn("<init>", "()V");
            if (init == null) {
                throw new RuntimeException("У " + cls + " нет конструктора без параметров");
            }
            int[] li = new int[Math.max(init.maxLocals, 1)];
            Object[] lo = new Object[li.length];
            lo[0] = o;
            exec(init, li, lo);
        } finally {
            gil.release();
        }
        callback(o, "startApp()V", Peers.a0());
        return o;
    }

    /** Наследует ли класс программы MIDlet. */
    public boolean isMidlet(String cls) throws Exception {
        VmClass c = load(cls.replace('.', '/'));
        return c != null && isAssignable(c, "javax/microedition/midlet/MIDlet");
    }

    /** Понятное описание исключения программы. */
    public static String describe(Throwable t) {
        if (t instanceof VmThrow) {
            Object e = ((VmThrow) t).exc;
            return "Исключение программы: " + String.valueOf(e);
        }
        return t.toString();
    }

    public void destroyMidlet(Object midlet) {
        if (midlet instanceof VmObject) {
            callback((VmObject) midlet, "destroyApp(Z)V", Peers.a1(new Integer(1)));
        }
    }

    /**
     * Вызов метода программы из телефона (paint, keyPressed, run...).
     * NO_METHOD, если класс этот метод не определил. Исключения
     * уходят в host.error(), чтобы не уронить JME Javac.
     */
    Object callback(VmObject o, String key, Object[] args) {
        VmMethod m = (VmMethod) o.cls.vtable.get(key);
        if (m == null) {
            return NO_METHOD;
        }
        gil.acquire();
        try {
            int[] li = new int[Math.max(m.maxLocals, m.argSlots + 1)];
            Object[] lo = new Object[li.length];
            lo[0] = o;
            int p = 1;
            for (int i = 0; i < m.args.length; i++) {
                Object a = args[i];
                p = putBoxed(m.args[i], m.args[i] == 'A' ? toVm(a) : a, li, lo, p);
            }
            exec(m, li, lo);
            return boxResult(m.ret);
        } catch (Throwable t) {
            if (host != null) {
                host.error(t);
            } else {
                t.printStackTrace();
            }
            return null;
        } finally {
            gil.release();
        }
    }

    /**
     * Вызов API. Блокировка отпускается только на ждущих вызовах (sleep,
     * wait, serviceRepaints, setCurrent): иначе потоки перебрасывали бы
     * управление друг другу на каждом g.setColor() и т.п.
     */
    private Object callBridge(int id, Object t, Object[] a) throws Throwable {
        if (id >= blocking.length || !blocking[id]) {
            return Bridge.call(id, t, a);
        }
        int depth = gil.releaseAll();
        try {
            return Bridge.call(id, t, a);
        } finally {
            gil.restore(depth);
        }
    }

    /** Объект API, который на самом деле посредник объекта программы. */
    static Object toVm(Object o) {
        return o instanceof VmPeer ? ((VmPeer) o).vmObject() : o;
    }

    /** Посредник для класса API, от которого наследует класс программы. */
    private Object makePeer(String owner, VmObject v, Object[] a) throws Throwable {
        if (owner.equals("javax/microedition/midlet/MIDlet")) {
            if (host == null) {
                throw new RuntimeException("MIDlet можно запускать только из JME Javac");
            }
            return host.midlet();
        }
        if (owner.equals("javax/microedition/lcdui/Canvas")) {
            return new VmCanvas(v);
        }
        if (owner.equals("javax/microedition/lcdui/game/GameCanvas")) {
            return new VmGameCanvas(v, ((Integer) a[0]).intValue() != 0);
        }
        if (owner.equals("java/lang/Thread")) {
            Runnable r = null;
            String name = null;
            for (int i = 0; i < a.length; i++) {
                if (a[i] instanceof Runnable) {
                    r = (Runnable) a[i];
                } else if (a[i] instanceof String) {
                    name = (String) a[i];
                }
            }
            return r != null ? new VmThread(v, r, name) : new VmThread(v, name);
        }
        if (owner.equals("java/util/TimerTask")) {
            return new VmTimerTask(v);
        }
        return null;
    }

    public void addClass(String name, byte[] bytes) {
        classBytes.put(name.replace('.', '/'), bytes);
    }

    // ================= запуск =================

    /** Вызов статического метода; аргументы и результат упакованы (Integer и т.п.). */
    public Object runStatic(String cls, String name, String desc, Object[] args) throws Throwable {
        VmClass c = load(cls.replace('.', '/'));
        if (c == null) {
            throw new RuntimeException("Нет класса " + cls);
        }
        initClass(c);
        VmMethod m = c.findOwn(name, desc);
        if (m == null || !m.isStatic()) {
            throw new RuntimeException("Нет метода " + cls + "." + name + desc);
        }
        int[] li = new int[Math.max(m.maxLocals, m.argSlots)];
        Object[] lo = new Object[li.length];
        int p = 0;
        for (int i = 0; i < m.args.length; i++) {
            p = putBoxed(m.args[i], args[i], li, lo, p);
        }
        gil.acquire();
        try {
            exec(m, li, lo);
            return boxResult(m.ret);
        } finally {
            gil.release();
        }
    }

    public void runMain(String cls) throws Throwable {
        runStatic(cls, "main", "([Ljava/lang/String;)V", new Object[] {new String[0]});
    }

    // ================= загрузка и связывание =================

    boolean isUser(String name) {
        return classBytes.containsKey(name) || classes.containsKey(name);
    }

    VmClass load(String name) throws Exception {
        VmClass c = (VmClass) classes.get(name);
        if (c != null) {
            return c;
        }
        byte[] b = (byte[]) classBytes.get(name);
        if (b == null) {
            return null;
        }
        c = VmClass.parse(b);
        classes.put(name, c);
        link(c);
        return c;
    }

    private void link(VmClass c) throws Exception {
        if (c.superName != null && isUser(c.superName)) {
            c.superClass = load(c.superName);
            c.hostSuper = c.superClass.hostSuper;
            c.nI = c.superClass.nI;
            c.nO = c.superClass.nO;
        } else {
            c.hostSuper = c.superName == null ? "java/lang/Object" : c.superName;
        }
        int si = 0;
        int so = 0;
        for (int i = 0; i < c.fields.length; i++) {
            VmField f = c.fields[i];
            if (f.isStatic()) {
                if (f.kind == 'A') {
                    f.slot = so++;
                } else {
                    f.slot = si;
                    si += Desc.slots(f.kind);
                }
            } else {
                if (f.kind == 'A') {
                    f.slot = c.nO++;
                } else {
                    f.slot = c.nI;
                    c.nI += Desc.slots(f.kind);
                }
            }
        }
        c.sI = new int[si];
        c.sO = new Object[so];
        c.vtable = new Hashtable();
        if (c.superClass != null) {
            for (Enumeration e = c.superClass.vtable.keys(); e.hasMoreElements();) {
                Object k = e.nextElement();
                c.vtable.put(k, c.superClass.vtable.get(k));
            }
        }
        for (int i = 0; i < c.methods.length; i++) {
            VmMethod m = c.methods[i];
            if (!m.isStatic() && !m.name.equals("<init>") && !m.isAbstract()) {
                c.vtable.put(m.name + m.desc, m);
            }
        }
        c.linked = true;
    }

    void initClass(VmClass c) throws Throwable {
        if (c.initStarted) {
            return;
        }
        c.initStarted = true;
        if (c.superClass != null) {
            initClass(c.superClass);
        }
        for (int i = 0; i < c.fields.length; i++) {
            VmField f = c.fields[i];
            if (f.isStatic() && f.constIndex != 0) {
                int k = f.constIndex;
                switch (c.tag[k]) {
                    case 3:
                    case 4:
                        c.sI[f.slot] = c.cpA[k];
                        break;
                    case 5:
                    case 6:
                        putLong(c.sI, f.slot, c.cpL[k]);
                        break;
                    case 8:
                        c.sO[f.slot] = c.utf[c.cpA[k]];
                        break;
                    default:
                        break;
                }
            }
        }
        VmMethod clinit = c.findOwn("<clinit>", "()V");
        if (clinit != null) {
            exec(clinit, new int[clinit.maxLocals], new Object[clinit.maxLocals]);
        }
    }

    // ================= мост к API телефона =================

    /**
     * Таблица моста: отсортированные String.hashCode() ключей и номера.
     * 11 КБ вместо ~200 КБ строк в Hashtable. Генератор проверяет,
     * что хеши всех ключей различны.
     */
    private static int[] bridgeHash;
    private static int[] bridgeId;
    /** Вызовы API, которые могут ждать другой поток: на них блокировка отпускается. */
    private static boolean[] blocking;

    private static final String[] BLOCKING = {
        "java/lang/Thread.sleep(J)V",
        "java/lang/Thread.yield()V",
        "java/lang/Thread.join()V",
        "java/lang/Object.wait()V",
        "java/lang/Object.wait(J)V",
        "java/lang/Object.wait(JI)V",
        "javax/microedition/lcdui/Canvas.serviceRepaints()V",
        "javax/microedition/lcdui/Display.setCurrent(Ljavax/microedition/lcdui/Displayable;)V",
        "javax/microedition/lcdui/Display.setCurrent(Ljavax/microedition/lcdui/Alert;"
            + "Ljavax/microedition/lcdui/Displayable;)V",
        "javax/microedition/lcdui/Display.setCurrentItem(Ljavax/microedition/lcdui/Item;)V",
    };

    private static synchronized void loadTables() throws Exception {
        if (bridgeHash != null) {
            return;
        }
        java.io.DataInputStream in = new java.io.DataInputStream(Vm.class.getResourceAsStream("/vm/bridge.bin"));
        int n = in.readInt();
        int[] h = new int[n];
        int[] id = new int[n];
        int max = 0;
        for (int i = 0; i < n; i++) {
            h[i] = in.readInt();
            id[i] = in.readInt();
            if (id[i] > max) {
                max = id[i];
            }
        }
        in.close();
        Hashtable t = new Hashtable(200);
        readLines("/vm/types.txt", t, false);
        hostTypes = t;
        bridgeId = id;
        bridgeHash = h;
        boolean[] b = new boolean[max + 1];
        for (int i = 0; i < BLOCKING.length; i++) {
            int k = lookup(BLOCKING[i]);
            if (k >= 0) {
                b[k] = true;
            }
        }
        blocking = b;
    }

    /** Номер в мосте по полному ключу "класс.имяДескриптор" или -1. */
    private static int lookup(String key) {
        int h = key.hashCode();
        int lo = 0;
        int hi = bridgeHash.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int v = bridgeHash[mid];
            if (v < h) {
                lo = mid + 1;
            } else if (v > h) {
                hi = mid - 1;
            } else {
                return bridgeId[mid];
            }
        }
        return -1;
    }

    private static void readLines(String res, Hashtable into, boolean bridgeFormat) throws Exception {
        InputStream in = Vm.class.getResourceAsStream(res);
        if (in == null) {
            throw new RuntimeException("Нет ресурса " + res);
        }
        StringBuffer line = new StringBuffer(120);
        int ch;
        do {
            ch = in.read();
            if (ch == '\n' || ch == -1) {
                if (line.length() > 0) {
                    String s = line.toString();
                    if (bridgeFormat) {
                        int a = s.indexOf(' ');
                        int b = s.lastIndexOf(' ');
                        into.put(s.substring(0, a), new Integer(Integer.parseInt(s.substring(b + 1))));
                    } else {
                        into.put(firstWord(s), split(s));
                    }
                    line.setLength(0);
                }
            } else {
                line.append((char) ch);   // файлы ASCII
            }
        } while (ch != -1);
        in.close();
    }

    private static String firstWord(String s) {
        int a = s.indexOf(' ');
        return a < 0 ? s : s.substring(0, a);
    }

    private static String[] split(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == ' ') {
                n++;
            }
        }
        String[] r = new String[n];   // без первого слова: super, затем интерфейсы
        int p = s.indexOf(' ') + 1;
        for (int i = 0; i < n; i++) {
            int q = s.indexOf(' ', p);
            r[i] = q < 0 ? s.substring(p) : s.substring(p, q);
            p = q + 1;
        }
        return r;
    }

    /** Номер метода API: ищем в классе и его предках/интерфейсах. -1 если нет. */
    static int hostFind(String cls, String member) throws Exception {
        loadTables();
        while (cls != null) {
            int id = lookup(cls + "." + member);
            if (id >= 0) {
                return id;
            }
            String[] t = (String[]) hostTypes.get(cls);
            if (t == null) {
                return -1;
            }
            for (int i = 1; i < t.length; i++) {
                int r = hostFind(t[i], member);
                if (r >= 0) {
                    return r;
                }
            }
            cls = "-".equals(t[0]) ? null : t[0];
        }
        return -1;
    }

    static boolean hostAssignable(String cls, String target) {
        if (cls == null) {
            return false;
        }
        if (cls.equals(target) || target.equals("java/lang/Object")) {
            return true;
        }
        try {
            loadTables();
        } catch (Exception e) {
            return false;
        }
        String[] t = (String[]) hostTypes.get(cls);
        if (t == null) {
            return false;
        }
        for (int i = 1; i < t.length; i++) {
            if (hostAssignable(t[i], target)) {
                return true;
            }
        }
        return !"-".equals(t[0]) && hostAssignable(t[0], target);
    }

    private Class hostClass(String name) {
        Class c = (Class) hostClassCache.get(name);
        if (c == null) {
            try {
                c = Class.forName(name.replace('/', '.'));
            } catch (ClassNotFoundException e) {
                return null;
            }
            hostClassCache.put(name, c);
        }
        return c;
    }

    // ================= типы =================

    boolean isAssignable(VmClass c, String target) {
        for (VmClass k = c; k != null; k = k.superClass) {
            if (k.name.equals(target)) {
                return true;
            }
            for (int i = 0; i < k.ifaces.length; i++) {
                if (ifaceAssignable(k.ifaces[i], target)) {
                    return true;
                }
            }
        }
        return hostAssignable(c.hostSuper, target);
    }

    private boolean ifaceAssignable(String iface, String target) {
        if (iface.equals(target)) {
            return true;
        }
        if (isUser(iface)) {
            try {
                VmClass ic = load(iface);
                for (int i = 0; i < ic.ifaces.length; i++) {
                    if (ifaceAssignable(ic.ifaces[i], target)) {
                        return true;
                    }
                }
            } catch (Exception e) {
                return false;
            }
            return false;
        }
        return hostAssignable(iface, target);
    }

    boolean instanceOf(Object o, String cn) {
        if (o == null) {
            return false;
        }
        if (cn.charAt(0) == '[') {
            switch (cn.charAt(1)) {
                case 'I':
                    return o instanceof int[];
                case 'B':
                    return o instanceof byte[];
                case 'Z':
                    return o instanceof boolean[];
                case 'C':
                    return o instanceof char[];
                case 'S':
                    return o instanceof short[];
                case 'J':
                    return o instanceof long[];
                case 'F':
                    return o instanceof float[];
                case 'D':
                    return o instanceof double[];
                default:
                    return o instanceof Object[];
            }
        }
        if (o instanceof VmObject) {
            VmObject v = (VmObject) o;
            if (isAssignable(v.cls, cn)) {
                return true;
            }
            if (v.peer != null && !isUser(cn)) {
                Class hc = hostClass(cn);
                return hc != null && hc.isInstance(v.peer);
            }
            return cn.equals("java/lang/Object");
        }
        if (isUser(cn)) {
            return false;
        }
        Class hc = hostClass(cn);
        return hc != null && hc.isInstance(o);
    }

    // ================= ссылки из пула констант =================

    private MRef mref(VmClass c, int idx) {
        MRef r = (MRef) c.resolved[idx];
        if (r == null) {
            r = new MRef();
            r.owner = c.className(c.cpA[idx]);
            int nt = c.cpB[idx];
            r.name = c.utf[c.cpA[nt]];
            r.desc = c.utf[c.cpB[nt]];
            r.key = r.name + r.desc;
            Desc.fill(r.desc, r);
            c.resolved[idx] = r;
        }
        return r;
    }

    private FRef fref(VmClass c, int idx, boolean isStatic) throws Throwable {
        FRef r = (FRef) c.resolved[idx];
        if (r != null) {
            return r;
        }
        String owner = c.className(c.cpA[idx]);
        int nt = c.cpB[idx];
        String name = c.utf[c.cpA[nt]];
        String desc = c.utf[c.cpB[nt]];
        r = new FRef();
        r.kind = Desc.kind(desc.charAt(0));
        if (isUser(owner)) {
            for (VmClass k = load(owner); k != null; k = k.superClass) {
                VmField f = k.findOwnField(name);
                if (f != null && f.isStatic() == isStatic) {
                    r.owner = k;
                    r.slot = f.slot;
                    break;
                }
            }
            if (r.owner == null) {
                // статическое поле из интерфейса пользователя
                VmClass k = load(owner);
                VmField f = findIfaceField(k, name);
                if (f == null) {
                    throw new VmError("Нет поля: " + owner + "." + name);
                }
                r.owner = f == null ? null : ownerOf(k, f);
                r.slot = f.slot;
            }
        } else {
            if (!isStatic) {
                throw new RuntimeException("Поле экземпляра API не поддерживается: " + owner + "." + name);
            }
            if (owner.equals("java/lang/System") && (name.equals("out") || name.equals("err"))) {
                r.hostId = -2;
            } else {
                r.hostId = hostFind(owner, name + ":" + desc);
                if (r.hostId < 0) {
                    throw new VmError("Нет поля: " + owner + "." + name);
                }
            }
        }
        c.resolved[idx] = r;
        return r;
    }

    private VmField findIfaceField(VmClass k, String name) throws Exception {
        for (VmClass x = k; x != null; x = x.superClass) {
            for (int i = 0; i < x.ifaces.length; i++) {
                if (isUser(x.ifaces[i])) {
                    VmClass ic = load(x.ifaces[i]);
                    VmField f = ic.findOwnField(name);
                    if (f != null) {
                        return f;
                    }
                    f = findIfaceField(ic, name);
                    if (f != null) {
                        return f;
                    }
                }
            }
        }
        return null;
    }

    private VmClass ownerOf(VmClass start, VmField f) throws Exception {
        for (Enumeration e = classes.elements(); e.hasMoreElements();) {
            VmClass c = (VmClass) e.nextElement();
            for (int i = 0; i < c.fields.length; i++) {
                if (c.fields[i] == f) {
                    return c;
                }
            }
        }
        return start;
    }

    // ================= вызовы =================

    /** Метод пользователя в цепочке классов, начиная с owner. */
    private VmMethod findInChain(String owner, String name, String desc) throws Exception {
        for (VmClass k = load(owner); k != null; k = k.superClass) {
            VmMethod m = k.findOwn(name, desc);
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    /** Вызов метода пользователя: аргументы уже на стеке с позиции base. */
    private int callVm(VmMethod m, int[] si, Object[] so, int base, int n) throws Throwable {
        if (m.code == null) {
            throw new VmError("Абстрактный метод: " + m.owner.name + "." + m.name);
        }
        int size = m.maxLocals > n ? m.maxLocals : n;
        int[] li = new int[size];
        Object[] lo = new Object[size];
        System.arraycopy(si, base, li, 0, n);
        System.arraycopy(so, base, lo, 0, n);
        exec(m, li, lo);
        return pushResult(m.ret, si, so, base);
    }

    private int pushResult(char ret, int[] si, Object[] so, int sp) {
        switch (ret) {
            case 'V':
                return sp;
            case 'J':
            case 'D':
                putLong(si, sp, rl);
                so[sp] = null;
                so[sp + 1] = null;
                return sp + 2;
            case 'A':
                so[sp] = ro;
                return sp + 1;
            default:
                si[sp] = ri;
                so[sp] = null;
                return sp + 1;
        }
    }

    /** Аргументы для моста: упаковка из ячеек стека. */
    private Object[] boxArgs(MRef r, int[] si, Object[] so, int p) {
        char[] kinds = r.args;
        Object[] a = new Object[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            switch (kinds[i]) {
                case 'J':
                    a[i] = new Long(getLong(si, p));
                    p += 2;
                    break;
                case 'D':
                    a[i] = new Double(Double.longBitsToDouble(getLong(si, p)));
                    p += 2;
                    break;
                case 'F':
                    a[i] = new Float(Float.intBitsToFloat(si[p++]));
                    break;
                case 'A':
                    a[i] = toHost(so[p++], r.argTypes[i]);
                    break;
                default:
                    a[i] = new Integer(si[p++]);
                    break;
            }
        }
        return a;
    }

    /**
     * Как отдать объект программы в API, где ожидается тип type:
     * как Object - сам объект (его toString/equals уйдут в машину);
     * если подходит посредник (Canvas, Thread...) - посредника;
     * если ожидается слушатель или Runnable - адаптер.
     */
    Object toHost(Object o, String type) {
        if (!(o instanceof VmObject)) {
            return o;
        }
        VmObject v = (VmObject) o;
        if (type == null || type.equals("java/lang/Object")) {
            return v;
        }
        // Слушатель, который реализует сам класс программы, важнее посредника:
        // посредник мидлета - это JME Javac, и он тоже CommandListener.
        if (isListenerType(type) && isAssignable(v.cls, type)) {
            if (v.listener == null) {
                v.listener = new VmListener(v);
            }
            return v.listener;
        }
        if (v.peer != null) {
            Class hc = type.charAt(0) == '[' ? null : hostClass(type);
            if (hc != null && hc.isInstance(v.peer)) {
                return v.peer;
            }
        }
        if (isListenerType(type)) {
            if (v.listener == null) {
                v.listener = new VmListener(v);
            }
            return v.listener;
        }
        return v.peer != null ? v.peer : v;
    }

    private static boolean isListenerType(String type) {
        return type.equals("javax/microedition/lcdui/CommandListener")
            || type.equals("javax/microedition/lcdui/ItemStateListener")
            || type.equals("javax/microedition/lcdui/ItemCommandListener")
            || type.equals("java/lang/Runnable");
    }

    /** Для aastore в массивы API. */
    static Object toHost(Object o) {
        if (o instanceof VmObject && ((VmObject) o).peer != null) {
            return ((VmObject) o).peer;
        }
        return o;
    }

    /** Результат моста -> регистры возврата. */
    private void setResult(char ret, Object res) {
        switch (ret) {
            case 'V':
                break;
            case 'J':
                rl = ((Long) res).longValue();
                break;
            case 'D':
                rl = Double.doubleToLongBits(((Double) res).doubleValue());
                break;
            case 'F':
                ri = Float.floatToIntBits(((Float) res).floatValue());
                break;
            case 'A':
                ro = toVm(res);
                break;
            default:
                ri = ((Integer) res).intValue();
                break;
        }
    }

    private int callHost(int id, Object target, MRef r, int[] si, Object[] so, int base, int argStart)
            throws Throwable {
        Object res = callBridge(id, target, boxArgs(r, si, so, argStart));
        setResult(r.ret, res);
        return pushResult(r.ret, si, so, base);
    }

    private int invoke(int op, VmClass cls, int idx, int[] si, Object[] so, int sp, int[] li, Object[] lo)
            throws Throwable {
        MRef r = mref(cls, idx);
        if (op == 0xb8) {   // invokestatic
            int base = sp - r.argSlots;
            if (r.direct == null && r.hostId < 0) {
                if (isUser(r.owner)) {
                    r.direct = findInChain(r.owner, r.name, r.desc);
                }
                if (r.direct == null) {
                    r.hostId = hostFind(isUser(r.owner) ? load(r.owner).hostSuper : r.owner, r.key);
                    if (r.hostId < 0) {
                        throw new VmError("Нет метода: " + r.owner + "." + r.key);
                    }
                }
            }
            if (r.direct != null) {
                initClass(r.direct.owner);
                return callVm(r.direct, si, so, base, r.argSlots);
            }
            return callHost(r.hostId, null, r, si, so, base, base);
        }
        int n = r.argSlots + 1;
        int base = sp - n;
        Object recv = so[base];
        if (recv == null) {
            throw new NullPointerException(r.owner + "." + r.name);
        }
        if (op == 0xb7) {   // invokespecial
            if (r.name.equals("<init>")) {
                if (recv instanceof Uninit) {
                    int id = hostFind(r.owner, r.key);
                    if (id < 0) {
                        throw new VmError("Нет метода: " + "конструктор " + r.owner + r.desc);
                    }
                    Object made = callBridge(id, null, boxArgs(r, si, so, base + 1));
                    for (int i = 0; i < base; i++) {
                        if (so[i] == recv) {
                            so[i] = made;
                        }
                    }
                    for (int i = 0; i < lo.length; i++) {
                        if (lo[i] == recv) {
                            lo[i] = made;
                        }
                    }
                    return base;
                }
                if (isUser(r.owner)) {
                    VmMethod m = load(r.owner).findOwn(r.name, r.desc);
                    return callVm(m, si, so, base, n);
                }
                if (!r.owner.equals("java/lang/Object")) {
                    Object[] a = boxArgs(r, si, so, base + 1);
                    Object peer = makePeer(r.owner, (VmObject) recv, a);
                    if (peer == null) {
                        int id = hostFind(r.owner, r.key);
                        if (id < 0) {
                            throw new RuntimeException("Наследование от " + r.owner.replace('/', '.')
                                    + " пока не поддерживается");
                        }
                        peer = callBridge(id, null, a);
                    }
                    ((VmObject) recv).peer = peer;
                }
                return base;
            }
            if (isUser(r.owner)) {
                VmMethod m = findInChain(r.owner, r.name, r.desc);
                if (m != null) {
                    return callVm(m, si, so, base, n);
                }
            }
            return hostOnObject(recv, r, si, so, base);
        }
        // invokevirtual, invokeinterface
        if (recv instanceof VmObject) {
            VmMethod m = (VmMethod) ((VmObject) recv).cls.vtable.get(r.key);
            if (m != null) {
                return callVm(m, si, so, base, n);
            }
        }
        return hostOnObject(recv, r, si, so, base);
    }

    /** Метод API у объекта: настоящего, peer пользователя или Object у VmObject. */
    private int hostOnObject(Object recv, MRef r, int[] si, Object[] so, int base) throws Throwable {
        if (recv instanceof VmObject) {
            VmObject v = (VmObject) recv;
            if (v.peer == null) {
                setResult(r.ret, objectMethod(v, r.key, r.args.length > 0 ? so[base + 1] : null));
                return pushResult(r.ret, si, so, base);
            }
            if (v.peer instanceof VmPeer) {
                Object res = ((VmPeer) v.peer).special(r.key, null);
                if (res != Peers.NOT_HANDLED) {
                    setResult(r.ret, res);
                    return pushResult(r.ret, si, so, base);
                }
            }
            if (host != null && v.peer == host.midlet()) {
                // мидлет программы живёт внутри JME Javac: выход - назад в редактор
                if (r.key.equals("notifyDestroyed()V")) {
                    host.exit();
                    return base;
                }
                if (r.key.equals("notifyPaused()V") || r.key.equals("resumeRequest()V")) {
                    return base;
                }
                if (r.key.equals("getAppProperty(Ljava/lang/String;)Ljava/lang/String;")) {
                    ro = null;
                    return pushResult('A', si, so, base);
                }
            }
            int id;
            if (r.peerId >= 0 && v.cls.hostSuper.equals(r.peerSuper)) {
                id = r.peerId;
            } else {
                id = hostFind(v.cls.hostSuper, r.key);
                if (id < 0) {
                    throw new VmError("Нет метода: " + v.cls.name + "." + r.key);
                }
                r.peerSuper = v.cls.hostSuper;
                r.peerId = id;
            }
            return callHost(id, v.peer, r, si, so, base, base + 1);
        }
        if (r.hostId < 0) {
            String owner = isUser(r.owner) ? "java/lang/Object" : r.owner;
            r.hostId = hostFind(owner, r.key);
            if (r.hostId < 0) {
                throw new VmError("Нет метода: " + r.owner + "." + r.key);
            }
        }
        return callHost(r.hostId, recv, r, si, so, base, base + 1);
    }

    /** Методы java.lang.Object у объекта без peer. */
    private Object objectMethod(VmObject v, String key, Object arg) {
        if (key.equals("toString()Ljava/lang/String;")) {
            return v.cls.name.replace('/', '.') + "@" + Integer.toHexString(System.identityHashCode(v));
        }
        if (key.equals("hashCode()I")) {
            return new Integer(System.identityHashCode(v));
        }
        if (key.equals("equals(Ljava/lang/Object;)Z")) {
            return new Integer(v == arg ? 1 : 0);
        }
        if (key.equals("notify()V") || key.equals("notifyAll()V") || key.equals("wait()V")) {
            return null;
        }
        throw new VmError("Нет метода: " + v.cls.name + "." + key);
    }

    /** Для VmObject.toString/equals/hashCode: метод пользователя или null. */
    Object callObjectMethod(VmObject o, String key, Object arg) {
        VmMethod m = (VmMethod) o.cls.vtable.get(key);
        if (m == null) {
            if (o.peer != null) {
                if (key.startsWith("toString")) {
                    return o.peer.toString();
                }
            }
            return null;
        }
        gil.acquire();
        try {
            int[] li = new int[Math.max(m.maxLocals, 2)];
            Object[] lo = new Object[li.length];
            lo[0] = o;
            lo[1] = arg;
            exec(m, li, lo);
            return boxResult(m.ret);
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException(t.toString());
        } finally {
            gil.release();
        }
    }

    private Object boxResult(char ret) {
        switch (ret) {
            case 'V':
                return null;
            case 'J':
                return new Long(rl);
            case 'D':
                return new Double(Double.longBitsToDouble(rl));
            case 'F':
                return new Float(Float.intBitsToFloat(ri));
            case 'A':
                return ro;
            default:
                return new Integer(ri);
        }
    }

    private static int putBoxed(char k, Object v, int[] li, Object[] lo, int p) {
        switch (k) {
            case 'J':
                putLong(li, p, ((Long) v).longValue());
                return p + 2;
            case 'D':
                putLong(li, p, Double.doubleToLongBits(((Double) v).doubleValue()));
                return p + 2;
            case 'F':
                li[p] = Float.floatToIntBits(((Float) v).floatValue());
                return p + 1;
            case 'A':
                lo[p] = v;
                return p + 1;
            default:
                li[p] = ((Integer) v).intValue();
                return p + 1;
        }
    }

    // ================= массивы =================

    static int arrayLength(Object a) {
        if (a instanceof Object[]) {
            return ((Object[]) a).length;
        }
        if (a instanceof int[]) {
            return ((int[]) a).length;
        }
        if (a instanceof byte[]) {
            return ((byte[]) a).length;
        }
        if (a instanceof char[]) {
            return ((char[]) a).length;
        }
        if (a instanceof boolean[]) {
            return ((boolean[]) a).length;
        }
        if (a instanceof short[]) {
            return ((short[]) a).length;
        }
        if (a instanceof long[]) {
            return ((long[]) a).length;
        }
        if (a instanceof float[]) {
            return ((float[]) a).length;
        }
        if (a instanceof double[]) {
            return ((double[]) a).length;
        }
        if (a == null) {
            throw new NullPointerException("arraylength");
        }
        throw new RuntimeException("arraylength: не массив");
    }

    private Object newRefArray(String cls, int n) {
        if (n < 0) {
            throw new NegativeArraySizeException();
        }
        if (cls.charAt(0) != '[' && !isUser(cls)) {
            Object[] a = Bridge.newArray(cls, n);
            if (a != null) {
                return a;
            }
        }
        return new Object[n];
    }

    /** Массив по дескриптору элемента: "I", "Ljava/lang/String;", "[I"... */
    private Object newArrayOf(String elem, int n) {
        switch (elem.charAt(0)) {
            case 'I':
                return new int[n];
            case 'B':
                return new byte[n];
            case 'Z':
                return new boolean[n];
            case 'C':
                return new char[n];
            case 'S':
                return new short[n];
            case 'J':
                return new long[n];
            case 'F':
                return new float[n];
            case 'D':
                return new double[n];
            case 'L':
                return newRefArray(elem.substring(1, elem.length() - 1), n);
            default:
                return new Object[n];
        }
    }

    private Object multiArray(String desc, int[] dims, int level) {
        String elem = desc.substring(level + 1);
        if (level == dims.length - 1) {
            return newArrayOf(elem, dims[level]);
        }
        Object[] a = new Object[dims[level]];
        for (int i = 0; i < a.length; i++) {
            a[i] = multiArray(desc, dims, level + 1);
        }
        return a;
    }

    // ================= числа =================

    static long getLong(int[] a, int i) {
        return ((long) a[i] << 32) | (a[i + 1] & 0xFFFFFFFFL);
    }

    static void putLong(int[] a, int i, long v) {
        a[i] = (int) (v >>> 32);
        a[i + 1] = (int) v;
    }

    private static double getD(int[] a, int i) {
        return Double.longBitsToDouble(getLong(a, i));
    }

    private static void putD(int[] a, int i, double v) {
        putLong(a, i, Double.doubleToLongBits(v));
    }

    private static float getF(int[] a, int i) {
        return Float.intBitsToFloat(a[i]);
    }

    private static int s16(byte[] c, int p) {
        return (short) (((c[p] & 0xFF) << 8) | (c[p + 1] & 0xFF));
    }

    private static int u16(byte[] c, int p) {
        return ((c[p] & 0xFF) << 8) | (c[p + 1] & 0xFF);
    }

    private static int s32(byte[] c, int p) {
        return ((c[p] & 0xFF) << 24) | ((c[p + 1] & 0xFF) << 16) | ((c[p + 2] & 0xFF) << 8) | (c[p + 3] & 0xFF);
    }

    private static int fcmp(float a, float b, int nan) {
        return a > b ? 1 : a == b ? 0 : a < b ? -1 : nan;
    }

    private static int dcmp(double a, double b, int nan) {
        return a > b ? 1 : a == b ? 0 : a < b ? -1 : nan;
    }

    // ================= исключения =================

    private int findHandler(VmMethod m, int pc, Object exc) throws Exception {
        int[] ex = m.ex;
        for (int i = 0; i < ex.length; i += 4) {
            if (pc >= ex[i] && pc < ex[i + 1]) {
                int t = ex[i + 3];
                if (t == 0 || instanceOf(exc, m.owner.className(t))) {
                    return ex[i + 2];
                }
            }
        }
        return -1;
    }

    // ================= интерпретатор =================
    //
    // Числа живут только в si/li, ссылки только в so/lo: каждая инструкция
    // трогает один массив. Адрес возврата jsr кладётся в so как Integer.
    // Смещения переходов разбираются прямо на месте, без вызова функций.
    // Адрес инструкции для поиска обработчика исключения - это pc:
    // ни одна инструкция не сдвигает pc до того, как может бросить исключение.

    void exec(VmMethod m, int[] li, Object[] lo) throws Throwable {
        final VmClass cls = m.owner;
        final byte[] code = m.code;
        final int[] si = new int[m.maxStack + 1];
        final Object[] so = new Object[m.maxStack + 1];
        int sp = 0;
        int pc = 0;
        for (;;) {
            try {
                for (;;) {
                    switch (code[pc] & 0xFF) {
                        case 0x00: // nop
                            pc++;
                            break;
                        case 0x01: // aconst_null
                            so[sp++] = null;
                            pc++;
                            break;
                        case 0x02: si[sp++] = -1; pc++; break;
                        case 0x03: si[sp++] = 0; pc++; break;
                        case 0x04: si[sp++] = 1; pc++; break;
                        case 0x05: si[sp++] = 2; pc++; break;
                        case 0x06: si[sp++] = 3; pc++; break;
                        case 0x07: si[sp++] = 4; pc++; break;
                        case 0x08: si[sp++] = 5; pc++; break;
                        case 0x09: si[sp] = 0; si[sp + 1] = 0; sp += 2; pc++; break; // lconst_0
                        case 0x0a: si[sp] = 0; si[sp + 1] = 1; sp += 2; pc++; break; // lconst_1
                        case 0x0b: si[sp++] = Float.floatToIntBits(0f); pc++; break;
                        case 0x0c: si[sp++] = Float.floatToIntBits(1f); pc++; break;
                        case 0x0d: si[sp++] = Float.floatToIntBits(2f); pc++; break;
                        case 0x0e: putD(si, sp, 0.0); sp += 2; pc++; break;
                        case 0x0f: putD(si, sp, 1.0); sp += 2; pc++; break;
                        case 0x10: // bipush
                            si[sp++] = code[pc + 1];
                            pc += 2;
                            break;
                        case 0x11: // sipush
                            si[sp++] = (code[pc + 1] << 8) | (code[pc + 2] & 0xFF);
                            pc += 3;
                            break;
                        case 0x12: case 0x13: { // ldc, ldc_w
                            int k;
                            int len;
                            if ((code[pc] & 0xFF) == 0x12) {
                                k = code[pc + 1] & 0xFF;
                                len = 2;
                            } else {
                                k = ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF);
                                len = 3;
                            }
                            switch (cls.tag[k]) {
                                case 3:
                                case 4:
                                    si[sp++] = cls.cpA[k];
                                    break;
                                case 8:
                                    so[sp++] = cls.utf[cls.cpA[k]];
                                    break;
                                default:
                                    throw new RuntimeException("ldc: тег " + cls.tag[k]);
                            }
                            pc += len;
                            break;
                        }
                        case 0x14: { // ldc2_w
                            putLong(si, sp, cls.cpL[((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF)]);
                            sp += 2;
                            pc += 3;
                            break;
                        }
                        case 0x15: case 0x17: // iload, fload
                            si[sp++] = li[code[pc + 1] & 0xFF];
                            pc += 2;
                            break;
                        case 0x19: // aload
                            so[sp++] = lo[code[pc + 1] & 0xFF];
                            pc += 2;
                            break;
                        case 0x16: case 0x18: { // lload, dload
                            int k = code[pc + 1] & 0xFF;
                            si[sp] = li[k];
                            si[sp + 1] = li[k + 1];
                            sp += 2;
                            pc += 2;
                            break;
                        }
                        case 0x1a: case 0x22: si[sp++] = li[0]; pc++; break; // iload_0, fload_0
                        case 0x1b: case 0x23: si[sp++] = li[1]; pc++; break;
                        case 0x1c: case 0x24: si[sp++] = li[2]; pc++; break;
                        case 0x1d: case 0x25: si[sp++] = li[3]; pc++; break;
                        case 0x2a: so[sp++] = lo[0]; pc++; break; // aload_0
                        case 0x2b: so[sp++] = lo[1]; pc++; break;
                        case 0x2c: so[sp++] = lo[2]; pc++; break;
                        case 0x2d: so[sp++] = lo[3]; pc++; break;
                        case 0x1e: case 0x1f: case 0x20: case 0x21: // lload_n
                        case 0x26: case 0x27: case 0x28: case 0x29: { // dload_n
                            int k = ((code[pc] & 0xFF) - 0x1e) & 3;
                            si[sp] = li[k];
                            si[sp + 1] = li[k + 1];
                            sp += 2;
                            pc++;
                            break;
                        }
                        case 0x2e: // iaload
                            sp--;
                            si[sp - 1] = ((int[]) so[sp - 1])[si[sp]];
                            pc++;
                            break;
                        case 0x2f: // laload
                            putLong(si, sp - 2, ((long[]) so[sp - 2])[si[sp - 1]]);
                            pc++;
                            break;
                        case 0x30: // faload
                            sp--;
                            si[sp - 1] = Float.floatToIntBits(((float[]) so[sp - 1])[si[sp]]);
                            pc++;
                            break;
                        case 0x31: // daload
                            putD(si, sp - 2, ((double[]) so[sp - 2])[si[sp - 1]]);
                            pc++;
                            break;
                        case 0x32: { // aaload
                            sp--;
                            Object[] a = (Object[]) so[sp - 1];
                            if (a == null) {
                                throw new NullPointerException();
                            }
                            so[sp - 1] = a[si[sp]];
                            pc++;
                            break;
                        }
                        case 0x33: { // baload
                            sp--;
                            Object a = so[sp - 1];
                            int i = si[sp];
                            si[sp - 1] = a instanceof byte[] ? ((byte[]) a)[i] : (((boolean[]) a)[i] ? 1 : 0);
                            pc++;
                            break;
                        }
                        case 0x34: // caload
                            sp--;
                            si[sp - 1] = ((char[]) so[sp - 1])[si[sp]];
                            pc++;
                            break;
                        case 0x35: // saload
                            sp--;
                            si[sp - 1] = ((short[]) so[sp - 1])[si[sp]];
                            pc++;
                            break;
                        case 0x36: case 0x38: // istore, fstore
                            li[code[pc + 1] & 0xFF] = si[--sp];
                            pc += 2;
                            break;
                        case 0x3a: { // astore
                            int k = code[pc + 1] & 0xFF;
                            lo[k] = so[--sp];
                            so[sp] = null;
                            pc += 2;
                            break;
                        }
                        case 0x37: case 0x39: { // lstore, dstore
                            int k = code[pc + 1] & 0xFF;
                            sp -= 2;
                            li[k] = si[sp];
                            li[k + 1] = si[sp + 1];
                            pc += 2;
                            break;
                        }
                        case 0x3b: case 0x43: li[0] = si[--sp]; pc++; break; // istore_0, fstore_0
                        case 0x3c: case 0x44: li[1] = si[--sp]; pc++; break;
                        case 0x3d: case 0x45: li[2] = si[--sp]; pc++; break;
                        case 0x3e: case 0x46: li[3] = si[--sp]; pc++; break;
                        case 0x4b: lo[0] = so[--sp]; so[sp] = null; pc++; break; // astore_0
                        case 0x4c: lo[1] = so[--sp]; so[sp] = null; pc++; break;
                        case 0x4d: lo[2] = so[--sp]; so[sp] = null; pc++; break;
                        case 0x4e: lo[3] = so[--sp]; so[sp] = null; pc++; break;
                        case 0x3f: case 0x40: case 0x41: case 0x42: // lstore_n
                        case 0x47: case 0x48: case 0x49: case 0x4a: { // dstore_n
                            int k = ((code[pc] & 0xFF) - 0x3f) & 3;
                            sp -= 2;
                            li[k] = si[sp];
                            li[k + 1] = si[sp + 1];
                            pc++;
                            break;
                        }
                        case 0x4f: // iastore
                            sp -= 3;
                            ((int[]) so[sp])[si[sp + 1]] = si[sp + 2];
                            so[sp] = null;
                            pc++;
                            break;
                        case 0x50: // lastore
                            sp -= 4;
                            ((long[]) so[sp])[si[sp + 1]] = getLong(si, sp + 2);
                            so[sp] = null;
                            pc++;
                            break;
                        case 0x51: // fastore
                            sp -= 3;
                            ((float[]) so[sp])[si[sp + 1]] = getF(si, sp + 2);
                            so[sp] = null;
                            pc++;
                            break;
                        case 0x52: // dastore
                            sp -= 4;
                            ((double[]) so[sp])[si[sp + 1]] = getD(si, sp + 2);
                            so[sp] = null;
                            pc++;
                            break;
                        case 0x53: { // aastore
                            sp -= 3;
                            Object[] a = (Object[]) so[sp];
                            Object v = so[sp + 2];
                            if (v instanceof VmObject && a.getClass() != Object[].class) {
                                v = toHost(v);
                            }
                            a[si[sp + 1]] = v;
                            so[sp] = null;
                            so[sp + 2] = null;
                            pc++;
                            break;
                        }
                        case 0x54: { // bastore
                            sp -= 3;
                            Object a = so[sp];
                            if (a instanceof byte[]) {
                                ((byte[]) a)[si[sp + 1]] = (byte) si[sp + 2];
                            } else {
                                ((boolean[]) a)[si[sp + 1]] = (si[sp + 2] & 1) != 0;
                            }
                            so[sp] = null;
                            pc++;
                            break;
                        }
                        case 0x55: // castore
                            sp -= 3;
                            ((char[]) so[sp])[si[sp + 1]] = (char) si[sp + 2];
                            so[sp] = null;
                            pc++;
                            break;
                        case 0x56: // sastore
                            sp -= 3;
                            ((short[]) so[sp])[si[sp + 1]] = (short) si[sp + 2];
                            so[sp] = null;
                            pc++;
                            break;
                        case 0x57: // pop
                            so[--sp] = null;
                            pc++;
                            break;
                        case 0x58: // pop2
                            sp -= 2;
                            so[sp] = null;
                            so[sp + 1] = null;
                            pc++;
                            break;
                        case 0x59: // dup
                            si[sp] = si[sp - 1];
                            so[sp] = so[sp - 1];
                            sp++;
                            pc++;
                            break;
                        case 0x5a: // dup_x1: ..b a -> ..a b a
                            si[sp] = si[sp - 1];
                            so[sp] = so[sp - 1];
                            si[sp - 1] = si[sp - 2];
                            so[sp - 1] = so[sp - 2];
                            si[sp - 2] = si[sp];
                            so[sp - 2] = so[sp];
                            sp++;
                            pc++;
                            break;
                        case 0x5b: // dup_x2: ..c b a -> ..a c b a
                            si[sp] = si[sp - 1];
                            so[sp] = so[sp - 1];
                            si[sp - 1] = si[sp - 2];
                            so[sp - 1] = so[sp - 2];
                            si[sp - 2] = si[sp - 3];
                            so[sp - 2] = so[sp - 3];
                            si[sp - 3] = si[sp];
                            so[sp - 3] = so[sp];
                            sp++;
                            pc++;
                            break;
                        case 0x5c: // dup2
                            si[sp] = si[sp - 2];
                            so[sp] = so[sp - 2];
                            si[sp + 1] = si[sp - 1];
                            so[sp + 1] = so[sp - 1];
                            sp += 2;
                            pc++;
                            break;
                        case 0x5d: { // dup2_x1: ..c b a -> ..b a c b a
                            for (int i = 0; i < 3; i++) {
                                si[sp + 1 - i] = si[sp - 1 - i];
                                so[sp + 1 - i] = so[sp - 1 - i];
                            }
                            si[sp - 3] = si[sp];
                            so[sp - 3] = so[sp];
                            si[sp - 2] = si[sp + 1];
                            so[sp - 2] = so[sp + 1];
                            sp += 2;
                            pc++;
                            break;
                        }
                        case 0x5e: { // dup2_x2: ..d c b a -> ..b a d c b a
                            for (int i = 0; i < 4; i++) {
                                si[sp + 1 - i] = si[sp - 1 - i];
                                so[sp + 1 - i] = so[sp - 1 - i];
                            }
                            si[sp - 4] = si[sp];
                            so[sp - 4] = so[sp];
                            si[sp - 3] = si[sp + 1];
                            so[sp - 3] = so[sp + 1];
                            sp += 2;
                            pc++;
                            break;
                        }
                        case 0x5f: { // swap
                            int ti = si[sp - 1];
                            Object to = so[sp - 1];
                            si[sp - 1] = si[sp - 2];
                            so[sp - 1] = so[sp - 2];
                            si[sp - 2] = ti;
                            so[sp - 2] = to;
                            pc++;
                            break;
                        }
                        case 0x60: sp--; si[sp - 1] += si[sp]; pc++; break; // iadd
                        case 0x64: sp--; si[sp - 1] -= si[sp]; pc++; break; // isub
                        case 0x68: sp--; si[sp - 1] *= si[sp]; pc++; break; // imul
                        case 0x6c: sp--; si[sp - 1] /= si[sp]; pc++; break; // idiv
                        case 0x70: sp--; si[sp - 1] %= si[sp]; pc++; break; // irem
                        case 0x74: si[sp - 1] = -si[sp - 1]; pc++; break;   // ineg
                        case 0x78: sp--; si[sp - 1] <<= si[sp]; pc++; break; // ishl
                        case 0x7a: sp--; si[sp - 1] >>= si[sp]; pc++; break; // ishr
                        case 0x7c: sp--; si[sp - 1] >>>= si[sp]; pc++; break; // iushr
                        case 0x7e: sp--; si[sp - 1] &= si[sp]; pc++; break; // iand
                        case 0x80: sp--; si[sp - 1] |= si[sp]; pc++; break; // ior
                        case 0x82: sp--; si[sp - 1] ^= si[sp]; pc++; break; // ixor
                        case 0x61: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) + getLong(si, sp)); pc++; break;
                        case 0x65: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) - getLong(si, sp)); pc++; break;
                        case 0x69: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) * getLong(si, sp)); pc++; break;
                        case 0x6d: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) / getLong(si, sp)); pc++; break;
                        case 0x71: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) % getLong(si, sp)); pc++; break;
                        case 0x7f: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) & getLong(si, sp)); pc++; break;
                        case 0x81: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) | getLong(si, sp)); pc++; break;
                        case 0x83: sp -= 2; putLong(si, sp - 2, getLong(si, sp - 2) ^ getLong(si, sp)); pc++; break;
                        case 0x75: putLong(si, sp - 2, -getLong(si, sp - 2)); pc++; break; // lneg
                        case 0x79: sp--; putLong(si, sp - 2, getLong(si, sp - 2) << si[sp]); pc++; break;  // lshl
                        case 0x7b: sp--; putLong(si, sp - 2, getLong(si, sp - 2) >> si[sp]); pc++; break;  // lshr
                        case 0x7d: sp--; putLong(si, sp - 2, getLong(si, sp - 2) >>> si[sp]); pc++; break; // lushr
                        case 0x62: sp--; si[sp - 1] = Float.floatToIntBits(getF(si, sp - 1) + getF(si, sp)); pc++; break;
                        case 0x66: sp--; si[sp - 1] = Float.floatToIntBits(getF(si, sp - 1) - getF(si, sp)); pc++; break;
                        case 0x6a: sp--; si[sp - 1] = Float.floatToIntBits(getF(si, sp - 1) * getF(si, sp)); pc++; break;
                        case 0x6e: sp--; si[sp - 1] = Float.floatToIntBits(getF(si, sp - 1) / getF(si, sp)); pc++; break;
                        case 0x72: sp--; si[sp - 1] = Float.floatToIntBits(getF(si, sp - 1) % getF(si, sp)); pc++; break;
                        case 0x76: si[sp - 1] = Float.floatToIntBits(-getF(si, sp - 1)); pc++; break; // fneg
                        case 0x63: sp -= 2; putD(si, sp - 2, getD(si, sp - 2) + getD(si, sp)); pc++; break;
                        case 0x67: sp -= 2; putD(si, sp - 2, getD(si, sp - 2) - getD(si, sp)); pc++; break;
                        case 0x6b: sp -= 2; putD(si, sp - 2, getD(si, sp - 2) * getD(si, sp)); pc++; break;
                        case 0x6f: sp -= 2; putD(si, sp - 2, getD(si, sp - 2) / getD(si, sp)); pc++; break;
                        case 0x73: sp -= 2; putD(si, sp - 2, getD(si, sp - 2) % getD(si, sp)); pc++; break;
                        case 0x77: putD(si, sp - 2, -getD(si, sp - 2)); pc++; break; // dneg
                        case 0x84: // iinc
                            li[code[pc + 1] & 0xFF] += code[pc + 2];
                            pc += 3;
                            break;
                        case 0x85: // i2l
                            putLong(si, sp - 1, si[sp - 1]);
                            sp++;
                            pc++;
                            break;
                        case 0x86: si[sp - 1] = Float.floatToIntBits(si[sp - 1]); pc++; break; // i2f
                        case 0x87: putD(si, sp - 1, si[sp - 1]); sp++; pc++; break; // i2d
                        case 0x88: sp--; si[sp - 1] = (int) getLong(si, sp - 1); pc++; break; // l2i
                        case 0x89: { // l2f
                            float v = getLong(si, sp - 2);
                            sp--;
                            si[sp - 1] = Float.floatToIntBits(v);
                            pc++;
                            break;
                        }
                        case 0x8a: putD(si, sp - 2, getLong(si, sp - 2)); pc++; break; // l2d
                        case 0x8b: si[sp - 1] = (int) getF(si, sp - 1); pc++; break; // f2i
                        case 0x8c: putLong(si, sp - 1, (long) getF(si, sp - 1)); sp++; pc++; break; // f2l
                        case 0x8d: putD(si, sp - 1, getF(si, sp - 1)); sp++; pc++; break; // f2d
                        case 0x8e: { // d2i
                            int v = (int) getD(si, sp - 2);
                            sp--;
                            si[sp - 1] = v;
                            pc++;
                            break;
                        }
                        case 0x8f: putLong(si, sp - 2, (long) getD(si, sp - 2)); pc++; break; // d2l
                        case 0x90: { // d2f
                            float v = (float) getD(si, sp - 2);
                            sp--;
                            si[sp - 1] = Float.floatToIntBits(v);
                            pc++;
                            break;
                        }
                        case 0x91: si[sp - 1] = (byte) si[sp - 1]; pc++; break;  // i2b
                        case 0x92: si[sp - 1] = (char) si[sp - 1]; pc++; break;  // i2c
                        case 0x93: si[sp - 1] = (short) si[sp - 1]; pc++; break; // i2s
                        case 0x94: { // lcmp
                            long b = getLong(si, sp - 2);
                            long a = getLong(si, sp - 4);
                            sp -= 3;
                            si[sp - 1] = a > b ? 1 : a == b ? 0 : -1;
                            pc++;
                            break;
                        }
                        case 0x95: sp--; si[sp - 1] = fcmp(getF(si, sp - 1), getF(si, sp), -1); pc++; break;
                        case 0x96: sp--; si[sp - 1] = fcmp(getF(si, sp - 1), getF(si, sp), 1); pc++; break;
                        case 0x97: case 0x98: { // dcmpl dcmpg
                            double b = getD(si, sp - 2);
                            double a = getD(si, sp - 4);
                            int nan = (code[pc] & 0xFF) == 0x97 ? -1 : 1;
                            sp -= 3;
                            si[sp - 1] = dcmp(a, b, nan);
                            pc++;
                            break;
                        }
                        // условные переходы: смещение = (code[pc+1] << 8) | code[pc+2]
                        case 0x99: pc += si[--sp] == 0 ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0x9a: pc += si[--sp] != 0 ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0x9b: pc += si[--sp] < 0 ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0x9c: pc += si[--sp] >= 0 ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0x9d: pc += si[--sp] > 0 ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0x9e: pc += si[--sp] <= 0 ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0x9f: sp -= 2; pc += si[sp] == si[sp + 1] ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0xa0: sp -= 2; pc += si[sp] != si[sp + 1] ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0xa1: sp -= 2; pc += si[sp] < si[sp + 1] ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0xa2: sp -= 2; pc += si[sp] >= si[sp + 1] ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0xa3: sp -= 2; pc += si[sp] > si[sp + 1] ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0xa4: sp -= 2; pc += si[sp] <= si[sp + 1] ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3; break;
                        case 0xa5: case 0xa6: { // if_acmpeq, if_acmpne
                            sp -= 2;
                            boolean eq = so[sp] == so[sp + 1];
                            so[sp] = null;
                            so[sp + 1] = null;
                            pc += (eq == ((code[pc] & 0xFF) == 0xa5)) ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3;
                            break;
                        }
                        case 0xa7: // goto
                            pc += (code[pc + 1] << 8) | (code[pc + 2] & 0xFF);
                            break;
                        case 0xa8: // jsr: адрес возврата - объект в стеке ссылок
                            so[sp++] = new Integer(pc + 3);
                            pc += (code[pc + 1] << 8) | (code[pc + 2] & 0xFF);
                            break;
                        case 0xa9: // ret
                            pc = ((Integer) lo[code[pc + 1] & 0xFF]).intValue();
                            break;
                        case 0xaa: { // tableswitch
                            int p = (pc + 4) & ~3;
                            int v = si[--sp];
                            int lowV = s32(code, p + 4);
                            int highV = s32(code, p + 8);
                            pc += (v < lowV || v > highV) ? s32(code, p) : s32(code, p + 12 + 4 * (v - lowV));
                            break;
                        }
                        case 0xab: { // lookupswitch
                            int p = (pc + 4) & ~3;
                            int v = si[--sp];
                            int n = s32(code, p + 4);
                            int off = s32(code, p);
                            for (int i = 0; i < n; i++) {
                                if (s32(code, p + 8 + 8 * i) == v) {
                                    off = s32(code, p + 12 + 8 * i);
                                    break;
                                }
                            }
                            pc += off;
                            break;
                        }
                        case 0xac: case 0xae: // ireturn, freturn
                            ri = si[sp - 1];
                            return;
                        case 0xad: case 0xaf: // lreturn, dreturn
                            rl = getLong(si, sp - 2);
                            return;
                        case 0xb0: // areturn
                            ro = so[sp - 1];
                            return;
                        case 0xb1: // return
                            return;
                        case 0xb2: { // getstatic
                            FRef f = fref(cls, ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF), true);
                            if (f.hostId == -2) {
                                so[sp++] = out;
                            } else if (f.hostId >= 0) {
                                setResult(f.kind, callBridge(f.hostId, null, null));
                                sp = pushResult(f.kind, si, so, sp);
                            } else {
                                VmClass o = f.owner;
                                if (!o.initStarted) {
                                    initClass(o);
                                }
                                if (f.kind == 'A') {
                                    so[sp++] = o.sO[f.slot];
                                } else {
                                    si[sp++] = o.sI[f.slot];
                                    if (f.kind == 'J' || f.kind == 'D') {
                                        si[sp++] = o.sI[f.slot + 1];
                                    }
                                }
                            }
                            pc += 3;
                            break;
                        }
                        case 0xb3: { // putstatic
                            FRef f = fref(cls, ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF), true);
                            if (f.hostId != -1) {
                                throw new RuntimeException("Запись в статическое поле API не поддерживается");
                            }
                            VmClass o = f.owner;
                            if (!o.initStarted) {
                                initClass(o);
                            }
                            if (f.kind == 'A') {
                                o.sO[f.slot] = so[--sp];
                                so[sp] = null;
                            } else if (f.kind == 'J' || f.kind == 'D') {
                                sp -= 2;
                                o.sI[f.slot] = si[sp];
                                o.sI[f.slot + 1] = si[sp + 1];
                            } else {
                                o.sI[f.slot] = si[--sp];
                            }
                            pc += 3;
                            break;
                        }
                        case 0xb4: { // getfield
                            FRef f = fref(cls, ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF), false);
                            VmObject o = (VmObject) so[sp - 1];
                            if (o == null) {
                                throw new NullPointerException("getfield");
                            }
                            if (f.kind == 'A') {
                                so[sp - 1] = o.fo[f.slot];
                            } else {
                                so[sp - 1] = null;
                                si[sp - 1] = o.fi[f.slot];
                                if (f.kind == 'J' || f.kind == 'D') {
                                    si[sp++] = o.fi[f.slot + 1];
                                }
                            }
                            pc += 3;
                            break;
                        }
                        case 0xb5: { // putfield
                            FRef f = fref(cls, ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF), false);
                            if (f.kind == 'A') {
                                sp -= 2;
                                ((VmObject) so[sp]).fo[f.slot] = so[sp + 1];
                                so[sp + 1] = null;
                            } else if (f.kind == 'J' || f.kind == 'D') {
                                sp -= 3;
                                VmObject o = (VmObject) so[sp];
                                o.fi[f.slot] = si[sp + 1];
                                o.fi[f.slot + 1] = si[sp + 2];
                            } else {
                                sp -= 2;
                                ((VmObject) so[sp]).fi[f.slot] = si[sp + 1];
                            }
                            so[sp] = null;
                            pc += 3;
                            break;
                        }
                        case 0xb6: case 0xb7: case 0xb8: // invokevirtual, invokespecial, invokestatic
                            sp = invoke(code[pc] & 0xFF, cls, ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF),
                                    si, so, sp, li, lo);
                            pc += 3;
                            break;
                        case 0xb9: // invokeinterface
                            sp = invoke(0xb9, cls, ((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF),
                                    si, so, sp, li, lo);
                            pc += 5;
                            break;
                        case 0xbb: { // new
                            String cn = cls.className(((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF));
                            if (isUser(cn)) {
                                VmClass c = load(cn);
                                initClass(c);
                                so[sp++] = new VmObject(c, this);
                            } else {
                                so[sp++] = new Uninit(cn);
                            }
                            pc += 3;
                            break;
                        }
                        case 0xbc: { // newarray
                            int n = si[sp - 1];
                            if (n < 0) {
                                throw new NegativeArraySizeException();
                            }
                            Object a;
                            switch (code[pc + 1]) {
                                case 4: a = new boolean[n]; break;
                                case 5: a = new char[n]; break;
                                case 6: a = new float[n]; break;
                                case 7: a = new double[n]; break;
                                case 8: a = new byte[n]; break;
                                case 9: a = new short[n]; break;
                                case 10: a = new int[n]; break;
                                default: a = new long[n]; break;
                            }
                            so[sp - 1] = a;
                            pc += 2;
                            break;
                        }
                        case 0xbd: // anewarray
                            so[sp - 1] = newRefArray(cls.className(((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF)),
                                    si[sp - 1]);
                            pc += 3;
                            break;
                        case 0xbe: // arraylength
                            si[sp - 1] = arrayLength(so[sp - 1]);
                            so[sp - 1] = null;
                            pc++;
                            break;
                        case 0xbf: { // athrow
                            Object e = so[sp - 1];
                            if (e == null) {
                                throw new NullPointerException("throw null");
                            }
                            if (e instanceof Throwable) {
                                throw (Throwable) e;
                            }
                            throw new VmThrow(e);
                        }
                        case 0xc0: { // checkcast
                            Object o = so[sp - 1];
                            if (o != null) {
                                String cn = cls.className(((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF));
                                if (!instanceOf(o, cn)) {
                                    throw new ClassCastException(cn.replace('/', '.'));
                                }
                            }
                            pc += 3;
                            break;
                        }
                        case 0xc1: { // instanceof
                            Object o = so[sp - 1];
                            si[sp - 1] = instanceOf(o, cls.className(((code[pc + 1] & 0xFF) << 8)
                                    | (code[pc + 2] & 0xFF))) ? 1 : 0;
                            so[sp - 1] = null;
                            pc += 3;
                            break;
                        }
                        case 0xc2: case 0xc3: // monitorenter, monitorexit
                            so[--sp] = null;
                            pc++;
                            break;
                        case 0xc4: { // wide
                            int wop = code[pc + 1] & 0xFF;
                            int k = ((code[pc + 2] & 0xFF) << 8) | (code[pc + 3] & 0xFF);
                            switch (wop) {
                                case 0x15: case 0x17:
                                    si[sp++] = li[k];
                                    break;
                                case 0x19:
                                    so[sp++] = lo[k];
                                    break;
                                case 0x16: case 0x18:
                                    si[sp] = li[k];
                                    si[sp + 1] = li[k + 1];
                                    sp += 2;
                                    break;
                                case 0x36: case 0x38:
                                    li[k] = si[--sp];
                                    break;
                                case 0x3a:
                                    lo[k] = so[--sp];
                                    so[sp] = null;
                                    break;
                                case 0x37: case 0x39:
                                    sp -= 2;
                                    li[k] = si[sp];
                                    li[k + 1] = si[sp + 1];
                                    break;
                                case 0x84:
                                    li[k] += (code[pc + 4] << 8) | (code[pc + 5] & 0xFF);
                                    pc += 2;
                                    break;
                                case 0xa9:
                                    pc = ((Integer) lo[k]).intValue() - 4;
                                    break;
                                default:
                                    throw new RuntimeException("wide " + wop);
                            }
                            pc += 4;
                            break;
                        }
                        case 0xc5: { // multianewarray
                            String desc = cls.className(((code[pc + 1] & 0xFF) << 8) | (code[pc + 2] & 0xFF));
                            int dims = code[pc + 3] & 0xFF;
                            int[] d = new int[dims];
                            for (int i = 0; i < dims; i++) {
                                d[i] = si[sp - dims + i];
                                if (d[i] < 0) {
                                    throw new NegativeArraySizeException();
                                }
                            }
                            sp -= dims;
                            so[sp++] = multiArray(desc, d, 0);
                            pc += 4;
                            break;
                        }
                        case 0xc6: { // ifnull
                            Object o = so[--sp];
                            so[sp] = null;
                            pc += o == null ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3;
                            break;
                        }
                        case 0xc7: { // ifnonnull
                            Object o = so[--sp];
                            so[sp] = null;
                            pc += o != null ? (code[pc + 1] << 8) | (code[pc + 2] & 0xFF) : 3;
                            break;
                        }
                        case 0xc8: // goto_w
                            pc += s32(code, pc + 1);
                            break;
                        case 0xc9: // jsr_w
                            so[sp++] = new Integer(pc + 5);
                            pc += s32(code, pc + 1);
                            break;
                        default:
                            throw new RuntimeException("неизвестная инструкция " + (code[pc] & 0xFF) + " в "
                                    + cls.name + "." + m.name);
                    }
                }
            } catch (Throwable t) {
                Object exc = t instanceof VmThrow ? ((VmThrow) t).exc : t;
                int h = findHandler(m, pc, exc);
                if (h < 0) {
                    throw t;
                }
                for (int i = 0; i < so.length; i++) {
                    so[i] = null;
                }
                so[0] = exc;
                sp = 1;
                pc = h;
            }
        }
    }
}
