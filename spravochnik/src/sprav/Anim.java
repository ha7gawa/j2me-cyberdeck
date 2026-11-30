package sprav;

/**
 * Математика анимации в 16.16: сглаживание, сплайны, atan2, кости, скиннинг,
 * обратная кинематика, частицы. Код главы «Анимация и кости».
 * Углы - 0..1023 на оборот (как в Fx).
 */
final class Anim {

    static final int ONE = Fx.ONE;

    private Anim() {
    }

    static int mul(int a, int b) {
        return (int) (((long) a * b) >> 16);
    }

    /** Линейная интерполяция a + (b - a) * t, t в 16.16. */
    static int lerp(int a, int b, int t) {
        return a + mul(b - a, t);
    }

    /** Плавный старт и остановка: 3t^2 - 2t^3. */
    static int smooth(int t) {
        return mul(mul(t, t), 3 * ONE - 2 * t);
    }

    /**
     * Сплайн Катмулла-Рома: кривая проходит через p1 и p2, касательные берутся
     * по соседям p0 и p3. Значение при t (16.16) между p1 и p2.
     */
    static int catmull(int p0, int p1, int p2, int p3, int t) {
        int t2 = mul(t, t);
        int t3 = mul(t2, t);
        long v = 2L * p1
            + mul(p2 - p0, t)
            + mul(2 * p0 - 5 * p1 + 4 * p2 - p3, t2)
            + mul(3 * p1 - p0 - 3 * p2 + p3, t3);
        return (int) (v / 2);
    }

    /**
     * atan2(y, x) -> угол 0..1023. В CLDC нет Math.atan2, поэтому многочлен для atan(z), |z| <= 1:
     * z (0.99987 - 0.33030 z^2 + 0.18014 z^4 - 0.08513 z^6 + 0.02084 z^8), ошибка ~1e-5 радиана;
     * остальные углы - через симметрии. Итог округляется до ближайшей единицы угла.
     */
    static int atan2(int y, int x) {
        if (x == 0 && y == 0) {
            return 0;
        }
        int ax = Math.abs(x);
        int ay = Math.abs(y);
        boolean swap = ay > ax;
        int z = swap ? (int) (((long) ax << 16) / ay) : (int) (((long) ay << 16) / ax);   // 0..1
        int z2 = mul(z, z);
        int pz = 1365;                                        // коэффициенты в 16.16, схема Горнера
        pz = mul(pz, z2) - 5579;
        pz = mul(pz, z2) + 11806;
        pz = mul(pz, z2) - 21646;
        pz = mul(pz, z2) + 65527;
        int a = mul(z, pz);                                   // радианы 16.16
        if (swap) {
            a = 102944 - a;                                   // pi/2 - a
        }
        if (x < 0) {
            a = 205887 - a;                                   // pi - a
        }
        if (y < 0) {
            a = -a;
        }
        // радианы -> 1024 на оборот с округлением: a * 1024 / (2 pi)
        long num = (long) a * 1024;
        int u = (int) ((num + (num >= 0 ? 205887 : -205887)) / 411775);
        return u & (Fx.ANGLES - 1);
    }

    /** Длина 2D-вектора в 16.16. */
    static int len(int x, int y) {
        return (int) Fx.isqrt((long) x * x + (long) y * y);
    }

    // ---------- кости ----------

    /**
     * Прямая кинематика цепочки: кость i начинается в конце родителя parent[i]
     * (или в (rootX, rootY)) и повёрнута на local[i] относительно родителя.
     * Выход: мировые углы ang[i], начала (sx, sy) и концы (ex, ey) в 16.16.
     */
    static void forward(int[] parent, int[] length, int[] local, int rootX, int rootY,
                        int[] ang, int[] sx, int[] sy, int[] ex, int[] ey) {
        for (int i = 0; i < parent.length; i++) {
            int p = parent[i];
            int a = p < 0 ? local[i] : ang[p] + local[i];
            ang[i] = a;
            sx[i] = p < 0 ? rootX : ex[p];
            sy[i] = p < 0 ? rootY : ey[p];
            ex[i] = sx[i] + mul(length[i], Fx.cos(a));
            ey[i] = sy[i] + mul(length[i], Fx.sin(a));
        }
    }

    /**
     * Обратная кинематика двух костей (плечо l1, предплечье l2) по теореме косинусов:
     * найти углы, чтобы кисть оказалась в (tx, ty) относительно плеча.
     * out[0] - угол плеча, out[1] - угол локтя (относительно плеча). Возвращает true,
     * если цель достижима (иначе рука вытягивается к ней).
     */
    static boolean ik2(int l1, int l2, int tx, int ty, int[] out) {
        int d = len(tx, ty);
        boolean reach = true;
        if (d > l1 + l2 - ONE / 64) {
            d = l1 + l2 - ONE / 64;
            reach = false;
        }
        if (d < Math.abs(l1 - l2) + ONE / 64) {
            d = Math.abs(l1 - l2) + ONE / 64;
            reach = false;
        }
        // угол в локте: cos(e) = (d^2 - l1^2 - l2^2) / (2 l1 l2)
        long num = (((long) d * d) >> 16) - (((long) l1 * l1) >> 16) - (((long) l2 * l2) >> 16);
        int cosE = (int) ((num << 16) / (2L * mul(l1, l2)));
        int e = acos(cosE);
        // угол плеча: направление на цель минус угол треугольника при плече
        int k1 = l1 + mul(l2, Fx.cos(e));
        int k2 = mul(l2, Fx.sin(e));
        out[0] = (atan2(ty, tx) - atan2(k2, k1)) & (Fx.ANGLES - 1);
        out[1] = e;
        return reach;
    }

    /** acos(c), c в 16.16 от -1 до 1 -> угол 0..512 (через atan2(sqrt(1 - c^2), c)). */
    static int acos(int c) {
        if (c > ONE) {
            c = ONE;
        }
        if (c < -ONE) {
            c = -ONE;
        }
        int s = (int) Fx.isqrt(((long) ONE * ONE) - (long) c * c);
        return atan2(s, c);
    }

    // ---------- скиннинг ----------

    /**
     * Линейное смешивание (linear blend skinning) для руки из двух костей вдоль оси x
     * в позе привязки: кость 1 от (0,0) длины l1, кость 2 от (l1, 0).
     * Вершина (bx, by) в позе привязки; w2 - вес второй кости (16.16).
     * Текущие углы a1 (плечо) и a2 (локоть, относительно плеча); начало (ox, oy).
     */
    static void skin(int bx, int by, int w2, int l1, int a1, int a2, int ox, int oy, int[] out) {
        int c1 = Fx.cos(a1), s1 = Fx.sin(a1);
        // вершина, как её двигает кость 1
        int x1 = ox + mul(bx, c1) - mul(by, s1);
        int y1 = oy + mul(bx, s1) + mul(by, c1);
        // как её двигает кость 2: в локальных координатах кости 2 это (bx - l1, by)
        int jx = ox + mul(l1, c1);
        int jy = oy + mul(l1, s1);
        int c2 = Fx.cos(a1 + a2), s2 = Fx.sin(a1 + a2);
        int lx = bx - l1;
        int x2 = jx + mul(lx, c2) - mul(by, s2);
        int y2 = jy + mul(lx, s2) + mul(by, c2);
        out[0] = lerp(x1, x2, w2);
        out[1] = lerp(y1, y2, w2);
    }

    /** Вес второй кости: плавно от 0 до 1 на участке ширины 2*band вокруг сустава. */
    static int weight(int bx, int l1, int band) {
        if (band <= 0) {
            return bx >= l1 ? ONE : 0;                        // жёстко: вершина у одной кости
        }
        int t = (int) (((long) (bx - (l1 - band)) << 16) / (2 * band));
        if (t < 0) {
            t = 0;
        }
        if (t > ONE) {
            t = ONE;
        }
        return smooth(t);
    }

    // ---------- частицы (Верле) ----------

    /**
     * Шаг Верле: новая = 2*сейчас - прошлая + ускорение * dt^2. Скорость не хранится,
     * она «спрятана» в разнице позиций; отскок от пола - отражение с потерей энергии.
     * p: x, y, px, py по 4 числа на частицу (16.16).
     */
    static void verlet(int[] p, int n, int gravity, int floorY) {
        for (int i = 0; i < n; i++) {
            int k = 4 * i;
            int x = p[k], y = p[k + 1];
            int vx = x - p[k + 2];
            int vy = y - p[k + 3] + gravity;
            p[k + 2] = x;
            p[k + 3] = y;
            p[k] = x + vx;
            p[k + 1] = y + vy;
            if (p[k + 1] > floorY) {                          // отскок: скорость вверх с потерей 40%
                p[k + 1] = floorY;
                p[k + 3] = floorY + mul(vy, ONE * 6 / 10);
            }
        }
    }
}
