// Урок 1: типы, операторы, условия, циклы, массивы, строки, методы.
// Глава справочника «Java с нуля». Запусти и сравни вывод с главой.
public class Lesson1 {

    public static void main(String[] args) {
        // --- 1. переменные и типы ---
        int a = 7;
        int b = 2;
        System.out.println("1. a/b = " + a / b + ", a%b = " + a % b);
        System.out.println("   7.0/2 = " + 7.0 / 2);
        int big = 2147483647;
        System.out.println("   int max + 1 = " + (big + 1));
        long lb = 2147483647L;
        System.out.println("   long: " + (lb + 1));
        char c = 'A';
        System.out.println("   'A' + 2 = " + (c + 2) + ", (char) ('A' + 2) = " + (char) (c + 2));
        double d = 0.1 + 0.2;
        System.out.println("   0.1 + 0.2 = " + d);
        System.out.println("   (int) 3.99 = " + (int) 3.99);

        // --- 2. условия ---
        int t = 25;
        if (t > 30) {
            System.out.println("2. жарко");
        } else if (t > 15) {
            System.out.println("2. тепло");
        } else {
            System.out.println("2. холодно");
        }
        int day = 6;
        switch (day) {
            case 6:
            case 7:
                System.out.println("   выходной");
                break;
            default:
                System.out.println("   рабочий день");
        }
        String sign = t >= 0 ? "плюс" : "минус";
        System.out.println("   знак: " + sign);

        // --- 3. циклы ---
        int sum = 0;
        for (int i = 1; i <= 100; i++) {
            sum += i;
        }
        System.out.println("3. сумма 1..100 = " + sum);
        int n = 27;
        int steps = 0;
        while (n != 1) {                 // гипотеза Коллатца
            n = n % 2 == 0 ? n / 2 : 3 * n + 1;
            steps++;
        }
        System.out.println("   27 доходит до 1 за " + steps + " шагов");
        for (int i = 0; i < 10; i++) {
            if (i == 3) {
                continue;                // пропустить 3
            }
            if (i == 6) {
                break;                   // выйти на 6
            }
            System.out.print(i + " ");
        }
        System.out.println();

        // --- 4. массивы ---
        int[] marks = {5, 3, 4, 5, 2};
        int best = marks[0];
        for (int i = 1; i < marks.length; i++) {
            if (marks[i] > best) {
                best = marks[i];
            }
        }
        System.out.println("4. оценок " + marks.length + ", лучшая " + best);
        int[][] grid = new int[3][4];    // 3 строки по 4
        grid[1][2] = 9;
        System.out.println("   grid[1][2] = " + grid[1][2] + ", grid[0][0] = " + grid[0][0]);
        int[] copy = marks;              // не копия, а та же ссылка!
        copy[0] = 1;
        System.out.println("   marks[0] после copy[0] = 1: " + marks[0]);
        try {
            marks[5] = 0;
        } catch (ArrayIndexOutOfBoundsException e) {
            System.out.println("   за границей массива: исключение");
        }

        // --- 5. строки ---
        String s = "Nokia 3109";
        System.out.println("5. длина " + s.length() + ", символ 0: " + s.charAt(0)
                + ", с 6: " + s.substring(6) + ", индекс '3': " + s.indexOf('3'));
        System.out.println("   " + s.toUpperCase() + " / " + s.toLowerCase());
        String x = new String("abc");
        String y = "abc";
        System.out.println("   x == y: " + (x == y) + ", x.equals(y): " + x.equals(y));
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < 5; i++) {
            sb.append(i).append(',');
        }
        sb.setLength(sb.length() - 1);
        System.out.println("   StringBuffer: " + sb.toString());
        System.out.println("   число из строки: " + (Integer.parseInt("42") + 1));

        // --- 6. методы ---
        System.out.println("6. square(9) = " + square(9) + ", fact(10) = " + fact(10));
        System.out.println("   gcd(84, 36) = " + gcd(84, 36) + ", isPrime(97) = " + isPrime(97));
        int[] arr = {3, 1, 2};
        reverse(arr);
        System.out.println("   после reverse: " + arr[0] + " " + arr[1] + " " + arr[2]);
    }

    static int square(int x) {
        return x * x;
    }

    static long fact(int n) {            // рекурсия: метод вызывает сам себя
        return n <= 1 ? 1 : n * fact(n - 1);
    }

    static int gcd(int a, int b) {       // алгоритм Евклида
        while (b != 0) {
            int r = a % b;
            a = b;
            b = r;
        }
        return a;
    }

    static boolean isPrime(int n) {
        if (n < 2) {
            return false;
        }
        for (int i = 2; i * i <= n; i++) {
            if (n % i == 0) {
                return false;
            }
        }
        return true;
    }

    static void reverse(int[] a) {       // массив передаётся ссылкой - меняется оригинал
        for (int i = 0, j = a.length - 1; i < j; i++, j--) {
            int tmp = a[i];
            a[i] = a[j];
            a[j] = tmp;
        }
    }
}
