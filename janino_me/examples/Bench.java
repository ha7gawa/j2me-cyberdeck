// Тест скорости: то же самое JME Javac выполняет
// напрямую на Java телефона и сравнивает время.
public class Bench {

  public static int work(int n) {
    int h = 0;
    int[] a = new int[64];
    for (int i = 0; i < n; i++) {
      h = h * 31 + i;
      h ^= h >>> 7;
      a[i & 63] += h;
    }
    for (int i = 0; i < 64; i++) h += a[i];
    return h;
  }

  public static void main(String[] args) {
    long t0 = System.currentTimeMillis();
    int r = work(20000);
    long dt = System.currentTimeMillis() - t0;
    System.out.println("Результат " + r);
    System.out.println("20000 повторов: " + dt + " мс");
  }
}
