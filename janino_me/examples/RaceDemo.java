// Пример из Справочника: «Операционная система» (гонка данных vs synchronized)
// Два потока увеличивают счётчики по N раз одновременно.
public class RaceDemo {

    static int badCount = 0;
    static int goodCount = 0;
    static final Object lock = new Object();

    static void runTest(final int n, final boolean sync) throws Exception {
        Runnable task = new Runnable() {
            public void run() {
                for (int i = 0; i < n; i++) {
                    if (sync) {
                        synchronized (lock) {
                            goodCount++;
                        }
                    } else {
                        badCount++;
                    }
                }
            }
        };
        Thread t1 = new Thread(task);
        Thread t2 = new Thread(task);
        t1.start();
        t2.start();
        t1.join();
        t2.join();
    }

    public static void main(String[] args) throws Exception {
        int n = 2000;
        badCount = 0;
        goodCount = 0;
        runTest(n, false);
        runTest(n, true);
        int expect = n * 2;
        System.out.println("Ожидалось:    " + expect);
        System.out.println("Без защиты:   " + badCount + (badCount < expect ? " (потеряно " + (expect - badCount) + "!)" : " (повезло)"));
        System.out.println("synchronized: " + goodCount + (goodCount == expect ? " (ТОЧНО!)" : " (ошибка)"));
    }
}
