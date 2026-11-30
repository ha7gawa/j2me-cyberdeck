// Пример из Справочника: «Нейросети» (CLDC 1.1 / JME Javac)
// Двухслойная нейросеть 2->3->1 с backprop учит XOR без Math.exp!
public class XorNet {

    // Гладкая CLDC-сигмоида (softsign): f(x) = 0.5 + 0.5 * x / (1 + |x|)
    static double act(double x) {
        return 0.5 + 0.5 * x / (1.0 + Math.abs(x));
    }

    static double dact(double x) {
        double d = 1.0 + Math.abs(x);
        return 0.5 / (d * d);
    }

    public static void main(String[] args) {
        double[][] w1 = {{1.2, -1.1}, {-1.0, 1.3}, {0.8, 0.7}};
        double[] b1 = {-0.3, -0.3, -0.5};
        double[] w2 = {1.1, 1.2, -0.9};
        double b2 = -0.2;

        double[][] X = {{0, 0}, {0, 1}, {1, 0}, {1, 1}};
        double[] Y = {0, 1, 1, 0};
        double lr = 0.8;

        double[] z1 = new double[3];
        double[] a1 = new double[3];

        for (int ep = 0; ep <= 600; ep++) {
            double loss = 0.0;
            for (int p = 0; p < 4; p++) {
                double x0 = X[p][0], x1 = X[p][1];
                for (int j = 0; j < 3; j++) {
                    z1[j] = w1[j][0] * x0 + w1[j][1] * x1 + b1[j];
                    a1[j] = act(z1[j]);
                }
                double z2 = w2[0] * a1[0] + w2[1] * a1[1] + w2[2] * a1[2] + b2;
                double out = act(z2);
                double err = Y[p] - out;
                loss += err * err;

                double d2 = err * dact(z2);
                for (int j = 0; j < 3; j++) {
                    double d1 = d2 * w2[j] * dact(z1[j]);
                    w2[j] += lr * d2 * a1[j];
                    w1[j][0] += lr * d1 * x0;
                    w1[j][1] += lr * d1 * x1;
                    b1[j] += lr * d1;
                }
                b2 += lr * d2;
            }
            if (ep == 0 || ep == 200 || ep == 600) {
                System.out.println("Эпоха " + ep + ": MSE*1000 = " + (int) (loss * 250.0));
            }
        }

        System.out.println("Проверка XOR (в %):");
        for (int p = 0; p < 4; p++) {
            for (int j = 0; j < 3; j++) {
                a1[j] = act(w1[j][0] * X[p][0] + w1[j][1] * X[p][1] + b1[j]);
            }
            double out = act(w2[0] * a1[0] + w2[1] * a1[1] + w2[2] * a1[2] + b2);
            System.out.println("  " + (int) X[p][0] + " XOR " + (int) X[p][1] + " -> " + (int) (out * 100.0 + 0.5) + "%");
        }
    }
}
