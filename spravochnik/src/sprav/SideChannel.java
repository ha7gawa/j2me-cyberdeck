package sprav;

/**
 * Демонстрации атак по сторонним каналам из главы «Атаки по сторонним каналам».
 * 1) Подбор PIN по времени проверки: сравнение с ранним выходом против сравнения
 *    за постоянное время.
 * 2) Восстановление показателя степени по длительности шагов «квадрат и умножение»
 *    против лестницы Монтгомери с условным обменом.
 */
final class SideChannel {

    /** Источник времени. На телефоне - миллисекунды, тест на ПК подставляет свой. */
    static class Clock {
        long now() {
            return System.currentTimeMillis();
        }
    }

    static Clock clock = new Clock();

    static int sink;

    private SideChannel() {
    }

    /** Нагрузка: n шагов линейного генератора. Имитирует медленную проверку символа. */
    static void burn(int n) {
        int x = sink;
        for (int i = 0; i < n; i++) {
            x = x * 1103515245 + 12345;
        }
        sink = x;
    }

    /** Шаг таймера: через сколько единиц меняется показание часов. */
    static long granularity() {
        long best = Long.MAX_VALUE;
        for (int k = 0; k < 3; k++) {
            long a = clock.now();
            long b;
            while ((b = clock.now()) == a) {
                // ждём смены показания
            }
            long c;
            while ((c = clock.now()) == b) {
                // и ещё одной
            }
            if (c - b < best) {
                best = c - b;
            }
        }
        return best;
    }

    // ---------- 1. PIN ----------

    /** Наивная проверка: выходит на первом несовпадении. */
    static boolean naiveCheck(byte[] secret, byte[] guess, int work) {
        for (int i = 0; i < secret.length; i++) {
            burn(work);                             // проверка одного символа
            if (secret[i] != guess[i]) {
                return false;                       // ранний выход - утечка
            }
        }
        return true;
    }

    /** Проверка за постоянное время: всегда все символы, без ветвлений по данным. */
    static boolean constCheck(byte[] secret, byte[] guess, int work) {
        int d = 0;
        for (int i = 0; i < secret.length; i++) {
            burn(work);
            d |= secret[i] ^ guess[i];
        }
        return d == 0;
    }

    /** Время reps проверок, лучшее из tries попыток (минимум отсекает помехи). */
    static long measure(byte[] secret, byte[] guess, int work, int reps, int tries, boolean naive) {
        long best = Long.MAX_VALUE;
        for (int t = 0; t < tries; t++) {
            long t0 = clock.now();
            for (int r = 0; r < reps; r++) {
                if (naive) {
                    naiveCheck(secret, guess, work);
                } else {
                    constCheck(secret, guess, work);
                }
            }
            long dt = clock.now() - t0;
            if (dt < best) {
                best = dt;
            }
        }
        return best;
    }

    /**
     * Атака: по одной позиции перебираем цифры, берём самую медленную.
     * first - сюда пишутся времена 10 цифр для первой позиции.
     * Возвращает угаданный PIN (цифры 0..9).
     */
    static byte[] attackPin(byte[] secret, int work, int reps, int tries, boolean naive, long[] first) {
        int n = secret.length;
        byte[] known = new byte[n];
        byte[] guess = new byte[n];
        for (int pos = 0; pos < n; pos++) {
            long bestT = -1;
            int bestD = 0;
            if (pos == n - 1) {
                // последняя цифра по времени не видна: верная и неверная проверяют все символы.
                // Зато верный PIN просто пускает внутрь - перебираем 10 вариантов.
                System.arraycopy(known, 0, guess, 0, pos);
                for (int d = 0; d < 10; d++) {
                    guess[pos] = (byte) d;
                    if (naive ? naiveCheck(secret, guess, 0) : constCheck(secret, guess, 0)) {
                        bestD = d;
                    }
                }
                known[pos] = (byte) bestD;
                break;
            }
            // замеры по кругу: цифры 0..9, потом снова 0..9 и т.д. Медленный дрейф скорости
            // (нагрев, частота процессора) так ложится на все цифры поровну.
            long[] t = new long[10];
            System.arraycopy(known, 0, guess, 0, pos);
            for (int i = pos + 1; i < n; i++) {
                guess[i] = 0;
            }
            for (int round = 0; round < tries; round++) {
                for (int d = 0; d < 10; d++) {
                    guess[pos] = (byte) d;
                    long x = measure(secret, guess, work, reps, 1, naive);
                    if (round == 0 || x < t[d]) {
                        t[d] = x;
                    }
                }
            }
            for (int d = 0; d < 10; d++) {
                if (pos == 0 && first != null) {
                    first[d] = t[d];
                }
                if (t[d] > bestT) {
                    bestT = t[d];
                    bestD = d;
                }
            }
            known[pos] = (byte) bestD;
        }
        return known;
    }

    /** Сколько шагов burn укладывается в одну единицу часов. */
    static int burnPerTick() {
        int n = 1000;
        while (true) {
            long t0 = clock.now();
            burn(n);
            long dt = clock.now() - t0;
            if (dt >= 50 || n > (1 << 28)) {
                return (int) Math.max(1, n / Math.max(1, dt));
            }
            n *= 2;
        }
    }

    static int matches(byte[] a, byte[] b) {
        int k = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == b[i]) {
                k++;
            }
        }
        return k;
    }

    // ---------- 2. Показатель степени ----------

    /** mul, повторённый reps раз: лишние повторы пишут в черновик, результат тот же. */
    private static void mulRep(BigNat.Mod m, int[] a, int[] b, int[] out, int[] scratch, int reps) {
        for (int r = 1; r < reps; r++) {
            m.mul(a, b, scratch);
        }
        m.mul(a, b, out);
    }

    /**
     * «Квадрат и умножение» слева направо, как в BigNat.Mod.pow, с записью длительности
     * каждого бита в dur. Возвращает base^exp mod n.
     */
    static int[] powTraced(BigNat.Mod m, int[] base, byte[] exp, int reps, long[] dur) {
        int s = m.limbs();
        int[] b = new int[s];
        System.arraycopy(base, 0, b, 0, Math.min(s, base.length));
        m.mul(b, m.r2, b);
        int[] one = new int[s];
        one[0] = 1;
        int[] acc = new int[s];
        m.mul(one, m.r2, acc);
        int[] tmp = new int[s];
        int k = 0;
        for (int i = 0; i < exp.length; i++) {
            for (int bit = 7; bit >= 0; bit--) {
                long t0 = clock.now();
                mulRep(m, acc, acc, acc, tmp, reps);          // квадрат всегда
                if ((exp[i] >>> bit & 1) != 0) {
                    mulRep(m, acc, b, acc, tmp, reps);        // умножение только для 1
                }
                dur[k++] = clock.now() - t0;
            }
        }
        m.mul(acc, one, acc);
        return acc;
    }

    /** Обменять a и b, если bit = 1, без ветвления: маска из бита. */
    static void cswap(int[] a, int[] b, int bit) {
        int mask = -bit;
        for (int i = 0; i < a.length; i++) {
            int t = (a[i] ^ b[i]) & mask;
            a[i] ^= t;
            b[i] ^= t;
        }
    }

    /**
     * Лестница Монтгомери: на каждый бит ровно одно умножение и один квадрат,
     * выбор регистров - условным обменом. Инвариант: R1 = R0 * base.
     */
    static int[] powLadder(BigNat.Mod m, int[] base, byte[] exp, int reps, long[] dur) {
        int s = m.limbs();
        int[] one = new int[s];
        one[0] = 1;
        int[] r0 = new int[s];
        m.mul(one, m.r2, r0);                               // 1 в форме Монтгомери
        int[] r1 = new int[s];
        System.arraycopy(base, 0, r1, 0, Math.min(s, base.length));
        m.mul(r1, m.r2, r1);                                // base в форме Монтгомери
        int[] tmp = new int[s];
        int k = 0;
        for (int i = 0; i < exp.length; i++) {
            for (int bit = 7; bit >= 0; bit--) {
                int e = exp[i] >>> bit & 1;
                long t0 = clock.now();
                cswap(r0, r1, e);
                mulRep(m, r0, r1, r1, tmp, reps);           // R1 = R0 * R1
                mulRep(m, r0, r0, r0, tmp, reps);           // R0 = R0^2
                cswap(r0, r1, e);
                if (dur != null) {
                    dur[k++] = clock.now() - t0;
                }
            }
        }
        m.mul(r0, one, r0);
        return r0;
    }

    /**
     * Атакующий: длинный шаг (квадрат + умножение) = 1, короткий = 0.
     * Порог - посередине между 10-м и 90-м процентилями: редкие выбросы
     * (сборка мусора, прерывания) его не сдвигают.
     */
    static byte[] bitsFromTrace(long[] dur, int nbits) {
        long[] sorted = new long[nbits];
        System.arraycopy(dur, 0, sorted, 0, nbits);
        for (int i = 1; i < nbits; i++) {                   // вставками: n небольшое
            long v = sorted[i];
            int j = i - 1;
            while (j >= 0 && sorted[j] > v) {
                sorted[j + 1] = sorted[j];
                j--;
            }
            sorted[j + 1] = v;
        }
        long lo = sorted[nbits / 10];
        long hi = sorted[nbits - 1 - nbits / 10];
        long thr2 = lo + hi;                                // сравниваем 2*dur с lo + hi
        byte[] out = new byte[(nbits + 7) / 8];
        for (int i = 0; i < nbits; i++) {
            if (2 * dur[i] > thr2) {
                out[i >>> 3] |= (byte) (0x80 >>> (i & 7));
            }
        }
        return out;
    }

    /**
     * Снять трассу tries раз и взять для каждого бита наименьшую длительность:
     * помехи только удлиняют шаги. ladder - лестница вместо «квадрат и умножение».
     * res - сюда кладётся результат возведения (для проверки).
     */
    static long[] trace(BigNat.Mod m, int[] base, byte[] exp, int reps, int tries,
                        boolean ladder, int[][] res) {
        int nbits = exp.length * 8;
        long[] best = new long[nbits];
        long[] d = new long[nbits];
        for (int t = 0; t < tries; t++) {
            res[0] = ladder ? powLadder(m, base, exp, reps, d) : powTraced(m, base, exp, reps, d);
            for (int i = 0; i < nbits; i++) {
                if (t == 0 || d[i] < best[i]) {
                    best[i] = d[i];
                }
            }
        }
        return best;
    }

    static int sameBits(byte[] a, byte[] b, int nbits) {
        int k = 0;
        for (int i = 0; i < nbits; i++) {
            int x = a[i >>> 3] >>> (7 - (i & 7)) & 1;
            int y = b[i >>> 3] >>> (7 - (i & 7)) & 1;
            if (x == y) {
                k++;
            }
        }
        return k;
    }

    /** Время одного умножения по модулю в единицах часов (по 20 умножениям), не меньше 0. */
    static long mulTime(BigNat.Mod m, int[] x) {
        int[] t = new int[m.limbs()];
        long t0 = clock.now();
        for (int i = 0; i < 20; i++) {
            m.mul(x, x, t);
        }
        return (clock.now() - t0) / 20;
    }
}
