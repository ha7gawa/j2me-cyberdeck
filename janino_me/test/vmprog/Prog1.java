import java.util.Hashtable;
import java.util.Vector;

/**
 * Тестовая программа для JME VM. Работает и на обычной Java, и на CLDC:
 * вывод на обеих машинах должен совпасть строка в строку.
 */
public class Prog1 {

    static int counter = 7;
    static final String GREETING = "Привет";
    static long big;
    static double half = 0.5;

    static {
        big = 1L << 40;
        counter += 3;
    }

    interface Shape {
        int area();

        String name();
    }

    abstract static class Base implements Shape {
        protected int id;

        Base(int id) {
            this.id = id;
        }

        public String name() {
            return "shape#" + id;
        }

        public String toString() {
            return name() + "(" + area() + ")";
        }
    }

    static class Rect extends Base {
        int w;
        int h;

        Rect(int id, int w, int h) {
            super(id);
            this.w = w;
            this.h = h;
        }

        public int area() {
            return w * h;
        }
    }

    static class Square extends Rect {
        Square(int id, int s) {
            super(id, s, s);
        }

        public String name() {
            return "square#" + id;
        }
    }

    static class MyException extends Exception {
        int code;

        MyException(String msg, int code) {
            super(msg);
            this.code = code;
        }
    }

    class Inner {
        int twice() {
            return counter * 2;
        }
    }

    int instField = 5;

    static int rotl(int v, int n) {
        return (v << n) | (v >>> (32 - n));
    }

    static long fact(int n) {
        return n <= 1 ? 1 : n * fact(n - 1);
    }

    static int fib(int n) {
        int a = 0;
        int b = 1;
        for (int i = 0; i < n; i++) {
            int t = a + b;
            a = b;
            b = t;
        }
        return a;
    }

    static String day(int d) {
        switch (d) {
            case 1: return "пн";
            case 2: return "вт";
            case 3: return "ср";
            case 7: return "вс";
            default: return "?";
        }
    }

    static String sparse(int v) {
        switch (v) {
            case -100: return "минус сто";
            case 0: return "ноль";
            case 1000: return "тысяча";
            case 99999: return "много";
            default: return "другое";
        }
    }

    static void check(int x) throws MyException {
        if (x > 10) {
            throw new MyException("слишком много: " + x, x);
        }
    }

    static int withFinally(int x) {
        int r = 0;
        try {
            if (x == 0) {
                return -1;
            }
            r = 100 / x;
        } catch (ArithmeticException e) {
            r = -2;
        } finally {
            counter++;
        }
        return r;
    }

    public static void main(String[] args) {
        System.out.println("== числа");
        int a = 123456789;
        int b = -987;
        System.out.println(a + b);
        System.out.println(a * b);
        System.out.println(a / b);
        System.out.println(a % b);
        System.out.println(b >> 3);
        System.out.println(b >>> 28);
        System.out.println(rotl(0x12345678, 8));
        long la = 1234567890123L;
        long lb = -77L;
        System.out.println(la * lb);
        System.out.println(la / lb);
        System.out.println(la % lb);
        System.out.println(la >>> 7);
        System.out.println(la << 3);
        System.out.println(fact(20));
        System.out.println(big + counter);
        float fa = 3.75f;
        float fb = -0.5f;
        System.out.println(fa * fb + fa / fb);
        double da = Math.sqrt(2.0);
        System.out.println(da * da);
        System.out.println(half + 1.25);
        System.out.println((int) 7.9 + (int) -7.9);
        System.out.println((long) 1e18);
        System.out.println((byte) 300);
        System.out.println((char) ('A' + 2));
        System.out.println((short) 70000);
        System.out.println(Integer.MAX_VALUE + 1);
        System.out.println(fa > fb ? "больше" : "меньше");
        System.out.println(Math.abs(-5) + Math.max(3, 9) + Math.min(2L, 8L));

        System.out.println("== циклы и switch");
        System.out.println(fib(30));
        int sum = 0;
        for (int i = 0; i < 100; i++) {
            if (i % 3 == 0) {
                continue;
            }
            if (i > 90) {
                break;
            }
            sum += i;
        }
        System.out.println(sum);
        int w = 0;
        int k = 1;
        while (k < 1000) {
            k *= 3;
            w++;
        }
        do {
            w += 10;
        } while (w < 30);
        System.out.println(w + " " + k);
        for (int d = 0; d <= 8; d++) {
            System.out.print(day(d) + " ");
        }
        System.out.println();
        System.out.println(sparse(-100) + "," + sparse(0) + "," + sparse(1000) + "," + sparse(5) + "," + sparse(99999));

        System.out.println("== массивы");
        int[] arr = {5, 3, 9, 1, 7};
        for (int i = 0; i < arr.length; i++) {
            for (int j = 0; j < arr.length - 1 - i; j++) {
                if (arr[j] > arr[j + 1]) {
                    int t = arr[j];
                    arr[j] = arr[j + 1];
                    arr[j + 1] = t;
                }
            }
        }
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < arr.length; i++) {
            sb.append(arr[i]).append(i < arr.length - 1 ? "," : "");
        }
        System.out.println(sb.toString());
        int[][] grid = new int[3][4];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 4; j++) {
                grid[i][j] = i * 10 + j;
            }
        }
        System.out.println(grid[2][3] + grid[1][0] + grid.length + grid[0].length);
        byte[] bytes = new byte[4];
        bytes[0] = (byte) 200;
        bytes[1] = 100;
        System.out.println((bytes[0] & 0xFF) + bytes[1]);
        char[] cs = {'J', 'a', 'v', 'a'};
        System.out.println(new String(cs) + cs.length);
        boolean[] flags = new boolean[3];
        flags[1] = true;
        System.out.println(flags[0] + " " + flags[1]);
        long[] longs = {1L, 2L, 3L};
        longs[2] = longs[0] + longs[1] * 1000000000000L;
        System.out.println(longs[2]);
        double[] ds = new double[2];
        ds[1] = 2.5;
        System.out.println(ds[0] + ds[1]);
        String[] words = {"один", "два", "три"};
        System.out.println(words[1] + words.length);
        Object[] objs = new Object[2];
        objs[0] = "x";
        System.out.println(objs[1] == null);

        System.out.println("== строки");
        String s = GREETING + ", мир";
        System.out.println(s.length() + " " + s.toUpperCase() + " " + s.indexOf("мир"));
        System.out.println(s.substring(8) + s.charAt(0) + s.endsWith("мир"));
        System.out.println(Integer.parseInt("-42") * 2 + Integer.toHexString(255));
        System.out.println("abc".compareTo("abd") + " " + "Test".equals("Test"));
        System.out.println(String.valueOf(3.5) + 'c' + 1 + 2L + true);

        System.out.println("== объекты");
        Shape[] shapes = {new Rect(1, 3, 4), new Square(2, 5), new Shape() {
            public int area() {
                return 42;
            }

            public String name() {
                return "аноним";
            }
        }};
        int total = 0;
        for (int i = 0; i < shapes.length; i++) {
            total += shapes[i].area();
            System.out.println(shapes[i].name() + " " + shapes[i].area());
        }
        System.out.println(total);
        System.out.println(shapes[0] + " | " + shapes[1]);
        System.out.println(shapes[1] instanceof Rect);
        System.out.println(shapes[0] instanceof Square);
        System.out.println(shapes[2] instanceof Base);
        Base bb = (Base) shapes[1];
        System.out.println(bb.id);
        Prog1 p = new Prog1();
        Prog1.Inner in = p.new Inner();
        System.out.println(in.twice() + p.instField);

        System.out.println("== исключения");
        try {
            check(5);
            check(50);
            System.out.println("не должно печататься");
        } catch (MyException e) {
            System.out.println("поймано: " + e.getMessage() + " код " + e.code);
        }
        System.out.println(withFinally(4) + " " + withFinally(0) + " " + counter);
        try {
            int[] small = new int[2];
            small[5] = 1;
        } catch (ArrayIndexOutOfBoundsException e) {
            System.out.println("индекс за границей");
        }
        try {
            Object o = "строка";
            Integer bad = (Integer) o;
            System.out.println(bad);
        } catch (ClassCastException e) {
            System.out.println("неверное приведение");
        }
        try {
            String nul = null;
            nul.length();
        } catch (NullPointerException e) {
            System.out.println("null");
        }
        try {
            throw new IllegalArgumentException("плохой аргумент");
        } catch (RuntimeException e) {
            System.out.println(e.getMessage());
        }

        System.out.println("== коллекции");
        Vector v = new Vector();
        v.addElement("a");
        v.addElement(new Rect(9, 2, 2));
        v.addElement(new Integer(77));
        for (int i = 0; i < v.size(); i++) {
            System.out.println(v.elementAt(i));
        }
        Hashtable h = new Hashtable();
        h.put("ключ", new Square(3, 3));
        System.out.println(h.get("ключ"));
        System.out.println(h.containsKey("нет"));
        System.out.println("== конец");
    }
}
