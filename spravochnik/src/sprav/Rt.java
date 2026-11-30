package sprav;

/**
 * Трассировка лучей, ray marching и path tracing в фиксированной точке 16.16.
 * Код глав «Трассировка лучей», «Ray marching» и «Path tracing».
 * Векторы - тройки int в массивах; временные массивы свои у каждого объекта,
 * чтобы в цикле по пикселям не было new (сборка мусора на телефоне - паузы).
 */
final class Rt {

    static final int ONE = Fx.ONE;

    static int mul(int a, int b) {
        return (int) (((long) a * b) >> 16);
    }

    static int dot(int[] a, int ao, int[] b, int bo) {
        return (int) (((long) a[ao] * b[bo] + (long) a[ao + 1] * b[bo + 1] + (long) a[ao + 2] * b[bo + 2]) >> 16);
    }

    /** sqrt для 16.16. */
    static int sqrt(int v) {
        return v <= 0 ? 0 : (int) Fx.isqrt((long) v << 16);
    }

    static void norm(int[] a, int o) {
        long l2 = (long) a[o] * a[o] + (long) a[o + 1] * a[o + 1] + (long) a[o + 2] * a[o + 2];
        long l = Fx.isqrt(l2);
        if (l == 0) {
            return;
        }
        a[o] = (int) (((long) a[o] << 16) / l);
        a[o + 1] = (int) (((long) a[o + 1] << 16) / l);
        a[o + 2] = (int) (((long) a[o + 2] << 16) / l);
    }

    // ---------- сцена для трассировки и path tracing ----------

    /** Сферы: x, y, z, радиус (16.16), цвет 0xRRGGBB, отражение 0..256, свечение 0..256. */
    final int[] sph;
    final int ns;
    /** Плоскость пола y = floorY, шахматка. */
    int floorY = -ONE;
    boolean floor = true;
    /** Свет-точка для Уиттеда. */
    int[] lightPos = {-3 * ONE, 5 * ONE, -4 * ONE};

    Rt(int[] spheres) {
        sph = spheres;
        ns = spheres.length / 7;
    }

    /** Сцена 1: три шара на шахматном полу. */
    static Rt demoScene() {
        return new Rt(new int[] {
            0, 0, 3 * ONE, ONE, 0xD04030, 64, 0,
            -2 * ONE, -ONE / 2, 4 * ONE, ONE / 2, 0x30A050, 0, 0,
            2 * ONE, -ONE / 4, 5 * ONE, 3 * ONE / 4, 0xE0E0E0, 200, 0,
        });
    }

    /** Сцена для path tracing: шары и светящийся шар-лампа сверху. */
    static Rt ptScene() {
        Rt r = new Rt(new int[] {
            0, 4 * ONE, 4 * ONE, 3 * ONE / 2, 0xFFFFFF, 0, 256 * 6,     // лампа
            -ONE, 0, 4 * ONE, ONE, 0xE04030, 0, 0,
            ONE + ONE / 4, -ONE / 2, 3 * ONE + ONE / 2, ONE / 2, 0x40C060, 0, 0,
        });
        return r;
    }

    // рабочие массивы
    private final int[] hp = new int[3];
    private final int[] hn = new int[3];
    private final int[] tmp = new int[6];
    int hitObj;
    int hitT;

    /**
     * Ближайшее пересечение луча o + t*d (d единичный) со сценой. Возвращает t или -1.
     * hitObj: номер сферы или -1 для пола. Точка и нормаль - в hp, hn.
     */
    int intersect(int[] o, int oo, int[] d, int dO) {
        int best = Integer.MAX_VALUE;
        hitObj = -2;
        for (int i = 0; i < ns; i++) {
            int k = 7 * i;
            int ocx = o[oo] - sph[k], ocy = o[oo + 1] - sph[k + 1], ocz = o[oo + 2] - sph[k + 2];
            // b = oc . d, c = oc . oc - r^2, дискриминант b^2 - c
            long b = ((long) ocx * d[dO] + (long) ocy * d[dO + 1] + (long) ocz * d[dO + 2]) >> 16;
            long c = (((long) ocx * ocx + (long) ocy * ocy + (long) ocz * ocz) >> 16)
                    - (((long) sph[k + 3] * sph[k + 3]) >> 16);
            long disc = ((b * b) >> 16) - c;
            if (disc < 0) {
                continue;
            }
            long s = Fx.isqrt(disc << 16);
            long t = -b - s;
            if (t < ONE / 256) {
                t = -b + s;                 // изнутри шара
            }
            if (t > ONE / 256 && t < best) {
                best = (int) t;
                hitObj = i;
            }
        }
        if (floor && d[dO + 1] < 0) {
            long t = ((long) (floorY - o[oo + 1]) << 16) / d[dO + 1];
            if (t > ONE / 256 && t < best && t < 40L * ONE) {
                best = (int) t;
                hitObj = -1;
            }
        }
        if (hitObj == -2) {
            return -1;
        }
        hitT = best;
        for (int a = 0; a < 3; a++) {
            hp[a] = o[oo + a] + mul(d[dO + a], best);
        }
        if (hitObj >= 0) {
            int k = 7 * hitObj;
            for (int a = 0; a < 3; a++) {
                hn[a] = hp[a] - sph[k + a];
            }
            norm(hn, 0);
        } else {
            hn[0] = 0;
            hn[1] = ONE;
            hn[2] = 0;
        }
        return best;
    }

    int colorOf(int obj) {
        if (obj >= 0) {
            return sph[7 * obj + 4];
        }
        int cx = (hp[0] >> 16) + (hp[0] < 0 ? -1 : 0);       // floor, без Math.floor
        int cz = (hp[2] >> 16) + (hp[2] < 0 ? -1 : 0);
        return ((cx + cz) & 1) == 0 ? 0xD0D0D0 : 0x303030;
    }

    // ---------- Уиттед: тени и отражения ----------

    private final int[] ray = new int[6 * 4];   // по уровню отражения: o(3), d(3)

    /** Цвет луча 0xRRGGBB, глубина отражений depth. */
    int whitted(int[] o, int oo, int[] d, int dO, int depth) {
        if (intersect(o, oo, d, dO) < 0) {
            int t = d[dO + 1] > 0 ? d[dO + 1] : 0;            // небо: градиент
            return mixc(0xB0D0FF, 0x3060C0, t >> 8);
        }
        int obj = hitObj;
        int base = colorOf(obj);
        int px = hp[0], py = hp[1], pz = hp[2];
        int nx = hn[0], ny = hn[1], nz = hn[2];
        // свет: направление на лампу
        int[] l = tmp;
        l[0] = lightPos[0] - px;
        l[1] = lightPos[1] - py;
        l[2] = lightPos[2] - pz;
        norm(l, 0);
        int diff = (int) (((long) nx * l[0] + (long) ny * l[1] + (long) nz * l[2]) >> 16);
        if (diff < 0) {
            diff = 0;
        }
        // тень: луч из точки к лампе
        if (diff > 0) {
            l[3] = px + (nx >> 8);
            l[4] = py + (ny >> 8);
            l[5] = pz + (nz >> 8);
            if (intersect(l, 3, l, 0) >= 0) {
                diff = 0;
            }
        }
        int k = 13107 + mul(diff, 52429);                    // 0,2 фон + 0,8 рассеянный
        int c = scale(base, k);
        int refl = obj >= 0 ? sph[7 * obj + 5] : 40;
        if (refl > 0 && depth > 0) {
            // r = d - 2 (d . n) n
            int dn = (int) (((long) d[dO] * nx + (long) d[dO + 1] * ny + (long) d[dO + 2] * nz) >> 16);
            int[] r = ray;                                   // свой кусок массива на каждый уровень
            int ro = 6 * (depth & 3);
            r[ro] = px + (nx >> 8);
            r[ro + 1] = py + (ny >> 8);
            r[ro + 2] = pz + (nz >> 8);
            r[ro + 3] = d[dO] - 2 * mul(dn, nx);
            r[ro + 4] = d[dO + 1] - 2 * mul(dn, ny);
            r[ro + 5] = d[dO + 2] - 2 * mul(dn, nz);
            int rc = whitted(r, ro, r, ro + 3, depth - 1);
            c = mixc(c, rc, refl);
        }
        return c;
    }

    static int scale(int c, int k) {
        int r = mul((c >> 16) & 0xFF, k);
        int g = mul((c >> 8) & 0xFF, k);
        int b = mul(c & 0xFF, k);
        return (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    static int mixc(int a, int b, int t) {
        return Raster.mix(a, b, t > 255 ? 255 : t < 0 ? 0 : t);
    }

    /** Луч камеры через пиксель (x, y) экрана w x h: камера в (0, 0.3, -1), смотрит на +z. */
    static void cameraRay(int x, int y, int w, int h, int[] out) {
        out[0] = 0;
        out[1] = ONE * 3 / 10;
        out[2] = -ONE;
        int s = Math.max(w, h);
        out[3] = ((2 * x + 1 - w) << 16) / s;               // [-1, 1]
        out[4] = -((2 * y + 1 - h) << 16) / s;
        out[5] = ONE + ONE / 4;                             // фокус
        norm(out, 3);
    }

    // ---------- ray marching ----------

    int marchSteps;

    /** Расстояние со знаком до сцены: тор + шар, плавно склеенные, и пол. */
    static int sdf(int x, int y, int z) {
        // шар в (0.9, 0, 3) радиуса 0.6
        int dx = x - ONE * 9 / 10, dy = y, dz = z - 3 * ONE;
        int sphere = len3(dx, dy, dz) - ONE * 6 / 10;
        // тор в (-0.5, 0, 3) в плоскости xy (кольцом к камере): R = 0.7, r = 0.25
        int tx = x + ONE / 2, ty = y, tz = z - 3 * ONE;
        int q = len2(tx, ty) - ONE * 7 / 10;
        int torus = len2(q, tz) - ONE / 4;
        int d = smin(sphere, torus, ONE * 3 / 10);
        int fl = y + ONE;                                    // пол y = -1
        return Math.min(d, fl);
    }

    static int len2(int a, int b) {
        return (int) Fx.isqrt((long) a * a + (long) b * b);
    }

    static int len3(int a, int b, int c) {
        return (int) Fx.isqrt((long) a * a + (long) b * b + (long) c * c);
    }

    /** Плавный минимум (Иньиго Килес): склеивает формы, k - ширина шва. */
    static int smin(int a, int b, int k) {
        int h = k - Math.abs(a - b);
        if (h < 0) {
            h = 0;
        }
        h = (int) (((long) h << 16) / k);                    // 0..1
        return Math.min(a, b) - mul(mul(mul(h, h), h), k) / 6;
    }

    /** Шагание по лучу: шаг = расстояние до ближайшей поверхности. Возвращает t или -1. */
    int march(int[] r) {
        int t = 0;
        for (int i = 0; i < 64; i++) {
            int x = r[0] + mul(r[3], t), y = r[1] + mul(r[4], t), z = r[2] + mul(r[5], t);
            int d = sdf(x, y, z);
            marchSteps++;
            if (d < ONE / 512) {
                return t;
            }
            t += d;
            if (t > 20 * ONE) {
                break;
            }
        }
        return -1;
    }

    /** Цвет пикселя для ray marching: нормаль по градиенту, свет, мягкая тень, затенение углов. */
    int marchColor(int[] r) {
        int t = march(r);
        if (t < 0) {
            int s = r[4] > 0 ? r[4] : 0;
            return mixc(0xC0D8F0, 0x405880, s >> 8);
        }
        int x = r[0] + mul(r[3], t), y = r[1] + mul(r[4], t), z = r[2] + mul(r[5], t);
        int e = ONE / 256;
        int[] n = tmp;
        n[0] = sdf(x + e, y, z) - sdf(x - e, y, z);
        n[1] = sdf(x, y + e, z) - sdf(x, y - e, z);
        n[2] = sdf(x, y, z + e) - sdf(x, y, z - e);
        norm(n, 0);
        int lx = -ONE * 5 / 10, ly = ONE * 8 / 10, lz = -ONE * 3 / 10;   // примерно единичный
        int diff = (int) (((long) n[0] * lx + (long) n[1] * ly + (long) n[2] * lz) >> 16);
        if (diff < 0) {
            diff = 0;
        }
        // мягкая тень: насколько близко луч к свету проходит мимо предметов
        int sh = ONE;
        int st = ONE / 32;
        int ox = x + (n[0] >> 6), oy = y + (n[1] >> 6), oz = z + (n[2] >> 6);
        for (int i = 0; i < 24 && st < 6 * ONE; i++) {
            int d = sdf(ox + mul(lx, st), oy + mul(ly, st), oz + mul(lz, st));
            marchSteps++;
            if (d < ONE / 512) {
                sh = 0;
                break;
            }
            int k = (int) (((long) d * 8 << 16) / st);       // 8 * d / t
            if (k < sh) {
                sh = k;
            }
            st += d;
        }
        // затенение углов (ambient occlusion): 4 пробы вдоль нормали
        int ao = 0;
        for (int i = 1; i <= 4; i++) {
            int h = i * ONE / 10;
            int d = sdf(x + mul(n[0], h), y + mul(n[1], h), z + mul(n[2], h));
            ao += (h - d) >> (i - 1);
        }
        int occ = ONE - ao * 3;
        if (occ < 0) {
            occ = 0;
        }
        int base = y < -ONE + ONE / 64
            ? ((((x >> 16) + (z >> 16)) & 1) == 0 ? 0xC8C8C8 : 0x707070)
            : 0xE09040;
        int k = mul(13107 + mul(mul(diff, sh), 52429), occ);
        return scale(base, k);
    }

    // ---------- path tracing ----------

    private int seed = 12345;

    void seed(int s) {
        seed = s;
    }

    /** Случайное 0..65535 (16 бит дроби), линейный конгруэнтный генератор. */
    int rnd() {
        seed = seed * 1103515245 + 12345;
        return (seed >>> 16) & 0xFFFF;
    }

    private final int[] pr = new int[6];
    private final int[] basis = new int[6];

    /**
     * Один путь: накопленная яркость (r, g, b) в 16.16 пишется в acc[ai..ai+2].
     * Диффузные поверхности, выборка по косинусу, до maxBounce отскоков.
     */
    void pathSample(int[] r0, int[] acc, int ai, int maxBounce) {
        int[] r = pr;
        System.arraycopy(r0, 0, r, 0, 6);
        int tr = ONE, tg = ONE, tb = ONE;                    // пропускание пути
        for (int b = 0; b <= maxBounce; b++) {
            if (intersect(r, 0, r, 3) < 0) {
                // небо светит слабо
                acc[ai] += mul(tr, ONE / 10);
                acc[ai + 1] += mul(tg, ONE / 10);
                acc[ai + 2] += mul(tb, ONE * 3 / 20);
                return;
            }
            int obj = hitObj;
            int em = obj >= 0 ? sph[7 * obj + 6] : 0;
            if (em > 0) {
                int e = em << 8;                             // 256 = 1.0
                acc[ai] += mul(tr, e);
                acc[ai + 1] += mul(tg, e);
                acc[ai + 2] += mul(tb, e);
                return;
            }
            int c = colorOf(obj);
            tr = mul(tr, ((c >> 16) & 0xFF) * 257);
            tg = mul(tg, ((c >> 8) & 0xFF) * 257);
            tb = mul(tb, (c & 0xFF) * 257);
            // новое направление: косинусная выборка вокруг нормали
            int nx = hn[0], ny = hn[1], nz = hn[2];
            // базис: u перпендикулярен n
            int ux, uy, uz;
            if (Math.abs(nx) > ONE / 2) {
                ux = -nz; uy = 0; uz = nx;                    // n x (0,1,0)
            } else {
                ux = 0; uy = nz; uz = -ny;                    // n x (1,0,0)
            }
            basis[0] = ux; basis[1] = uy; basis[2] = uz;
            norm(basis, 0);
            ux = basis[0]; uy = basis[1]; uz = basis[2];
            int vx = mul(ny, uz) - mul(nz, uy);
            int vy = mul(nz, ux) - mul(nx, uz);
            int vz = mul(nx, uy) - mul(ny, ux);
            int r1 = rnd();
            int r2 = rnd();
            int phi = r1 >> 6;                               // 0..1023
            int sr = sqrt(r2);
            int cs = mul(Fx.cos(phi), sr), sn = mul(Fx.sin(phi), sr);
            int cz = sqrt(ONE - r2);
            r[0] = hp[0] + (nx >> 8);
            r[1] = hp[1] + (ny >> 8);
            r[2] = hp[2] + (nz >> 8);
            r[3] = mul(ux, cs) + mul(vx, sn) + mul(nx, cz);
            r[4] = mul(uy, cs) + mul(vy, sn) + mul(ny, cz);
            r[5] = mul(uz, cs) + mul(vz, sn) + mul(nz, cz);
            norm(r, 3);
        }
    }

    /** Тональное сжатие и гамма ~2: яркость 16.16 -> 0..255. */
    static int tone(int v) {
        if (v <= 0) {
            return 0;
        }
        int x = (int) (((long) v << 16) / (v + ONE));        // Рейнхард: v / (1 + v)
        int g = sqrt(x);                                     // гамма 2
        int c = g >> 8;
        return c > 255 ? 255 : c;
    }
}
