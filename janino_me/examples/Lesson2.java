// Урок 2: классы, объекты, наследование, интерфейсы, исключения, коллекции, потоки.
// Глава справочника «Java: классы и объекты».
import java.util.Hashtable;
import java.util.Vector;

public class Lesson2 {

    public static void main(String[] args) throws Exception {
        // --- 1. класс и объекты ---
        Point p = new Point(3, 4);
        Point q = new Point(3, 4);
        System.out.println("1. p = " + p + ", длина " + p.length());
        System.out.println("   p == q: " + (p == q) + ", p.equals(q): " + p.equals(q));
        System.out.println("   создано точек: " + Point.count);

        // --- 2. наследование и полиморфизм ---
        Shape[] shapes = {new Circle(1), new Rect(2, 3), new Square(2)};
        for (int i = 0; i < shapes.length; i++) {
            System.out.println("2. " + shapes[i].name() + ": площадь " + shapes[i].area());
        }

        // --- 3. интерфейс ---
        Sounding[] zoo = {new Dog(), new Cat()};
        for (int i = 0; i < zoo.length; i++) {
            System.out.println("3. " + zoo[i].sound());
        }
        Sounding robot = new Sounding() {       // анонимный класс
            public String sound() {
                return "бип";
            }
        };
        System.out.println("   робот: " + robot.sound());

        // --- 4. исключения ---
        try {
            withdraw(100, 150);
        } catch (NotEnoughMoney e) {
            System.out.println("4. ошибка: " + e.getMessage());
        } finally {
            System.out.println("   finally выполняется всегда");
        }
        try {
            Object o = null;
            o.toString();
        } catch (NullPointerException e) {
            System.out.println("   NullPointerException: обращение к null");
        }

        // --- 5. коллекции ---
        Vector list = new Vector();
        list.addElement("чай");
        list.addElement("кофе");
        list.addElement("какао");
        list.removeElementAt(1);
        System.out.print("5. Vector:");
        for (int i = 0; i < list.size(); i++) {
            System.out.print(" " + (String) list.elementAt(i));   // приведение: в Vector лежит Object
        }
        System.out.println();
        Hashtable prices = new Hashtable();
        prices.put("чай", new Integer(300));
        prices.put("кофе", new Integer(600));
        int total = ((Integer) prices.get("чай")).intValue() + ((Integer) prices.get("кофе")).intValue();
        System.out.println("   Hashtable: чай + кофе = " + total + ", есть ли сок: " + prices.containsKey("сок"));

        // --- 6. потоки ---
        Counter c = new Counter();
        Thread t1 = new Thread(c);
        Thread t2 = new Thread(c);
        t1.start();
        t2.start();
        t1.join();                   // дождаться окончания
        t2.join();
        System.out.println("6. два потока по 1000: " + c.value);

        // --- 7. вложенный класс со ссылкой на внешний ---
        Bank bank = new Bank("Сбережения");
        Bank.Account acc = bank.open(500);
        System.out.println("7. " + acc.describe());
    }

    static void withdraw(int balance, int sum) throws NotEnoughMoney {
        if (sum > balance) {
            throw new NotEnoughMoney("нужно " + sum + ", есть " + balance);
        }
    }
}

class Point {
    static int count;                // общий для всех объектов класса
    final int x;
    final int y;

    Point(int x, int y) {            // конструктор
        this.x = x;
        this.y = y;
        count++;
    }

    double length() {
        return Math.sqrt(x * x + y * y);
    }

    public boolean equals(Object o) {
        if (!(o instanceof Point)) {
            return false;
        }
        Point p = (Point) o;
        return x == p.x && y == p.y;
    }

    public int hashCode() {
        return 31 * x + y;
    }

    public String toString() {
        return "(" + x + ", " + y + ")";
    }
}

abstract class Shape {
    abstract double area();

    String name() {
        return "фигура";
    }
}

class Circle extends Shape {
    final double r;

    Circle(double r) {
        this.r = r;
    }

    double area() {
        return 3.14159 * r * r;
    }

    String name() {
        return "круг";
    }
}

class Rect extends Shape {
    final double w;
    final double h;

    Rect(double w, double h) {
        this.w = w;
        this.h = h;
    }

    double area() {
        return w * h;
    }

    String name() {
        return "прямоугольник";
    }
}

class Square extends Rect {
    Square(double side) {
        super(side, side);           // вызов конструктора родителя
    }

    String name() {
        return "квадрат (" + super.name() + ")";
    }
}

interface Sounding {
    String sound();
}

class Dog implements Sounding {
    public String sound() {
        return "гав";
    }
}

class Cat implements Sounding {
    public String sound() {
        return "мяу";
    }
}

class NotEnoughMoney extends Exception {
    NotEnoughMoney(String msg) {
        super(msg);
    }
}

class Counter implements Runnable {
    int value;

    public void run() {
        for (int i = 0; i < 1000; i++) {
            add();
        }
    }

    synchronized void add() {        // без synchronized на настоящей Java можно потерять прибавления
        value++;
    }
}

class Bank {
    final String title;
    int opened;

    Bank(String title) {
        this.title = title;
    }

    Account open(int sum) {
        opened++;
        return new Account(sum);
    }

    class Account {                  // внутренний класс видит поля Bank
        final int balance;

        Account(int balance) {
            this.balance = balance;
        }

        String describe() {
            return "счёт в банке «" + title + "», " + balance + " руб., счетов открыто: " + opened;
        }
    }
}
