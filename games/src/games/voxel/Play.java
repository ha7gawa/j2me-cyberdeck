package games.voxel;

/**
 * Логика «Тверди» без экрана: игрок (тело-коробка с тяжестью), взгляд, прицел, ломать/ставить,
 * сутки, сумка и задания («Поход»), живой мир (Life), жители (Mobs), частицы.
 * Шаг логики - 50 мс (20 в секунду), от скорости рисования не зависит.
 *
 * Два режима: «Песочница» (как первая «Твердь»: блоков сколько угодно, ломается сразу) и
 * «Поход» (quest): блоки ломаются не сразу (держать 5, по блоку идут трещины), падают в сумку,
 * ставятся из сумки; инструменты ускоряют слом; задания ведут к огню старого маяка.
 *
 * Единицы: 1 блок = 256 (8 бит дроби). Угол поворота - 1024 на оборот (Mth).
 * Оси: x - вправо (восток), z - вперёд (север), y - вверх.
 */
final class Play {
    // клавиши (биты)
    static final int K_FWD = 1, K_BACK = 2, K_SL = 4, K_SR = 8, K_TL = 16, K_TR = 32, K_LU = 64, K_LD = 128,
            K_JUMP = 256, K_BREAK = 512, K_PLACE = 1024;

    static final int TICK_MS = 50;
    /** Половина ширины тела, рост, высота глаз. */
    static final int HW = 77, HT = 448, EYE = 397;
    static final int WALK = 44, SWIM = 24;
    static final int GRAV = 13, JUMP = 92, FALL_MAX = 200;
    static final int WGRAV = 3, WFALL_MAX = 40, WUP = 34;
    /** Дальность прицела в блоках (8 бит дроби). */
    static final int REACH = 5 * 256 + 128;
    /** Взгляд вверх-вниз: сдвиг горизонта в пикселях низкого разрешения. */
    static final int LOOK_MAX = 44;
    /** Сутки в шагах (8 минут): день 3,5 мин, закат, ночь 3 мин, рассвет. */
    static final int DAY = 9600;
    /** С какого времени начинается ночь (для «успел до ночи»). */
    static final int NIGHT = DAY * 28 / 64;
    /** Повтор «ломать/ставить» при удержании, шагов. */
    static final int REPEAT = 5;
    /** Озноб от сумрака, шагов (15 с). */
    static final int CHILL = 300;
    /** Частицы: сколько одновременно. */
    static final int PN = 16;

    final World w;
    /** Режим «Поход» (иначе песочница). */
    final boolean quest;
    final Inv inv = new Inv();
    /** Панель песочницы (меняется в «Вещах») и её версия. */
    final int[] hot = new int[8];
    int hotVer;
    /** Экономия батареи: не больше 15 кадров в секунду. */
    boolean eco;
    final Quest q = new Quest();
    final Life life;
    final Mobs mobs;
    private final Noise.Rng rnd;

    /** Ноги игрока (центр низа коробки). */
    int x, y, z;
    int vy;
    boolean onGround, inWater, eyeWater;
    int yaw, look;
    int sel;
    int time, day;
    /** Сколько шагов подряд держится поворот (разгон). */
    private int turnHeld, breakT, placeT;

    /** Прицел: блок (hit) и клетка, куда встанет новый (put); hit = false - пусто. */
    boolean hit;
    int hx, hy, hz, px, py, pz;

    /** Слом в «Походе»: клетка, сколько шагов уже, сколько нужно (0 - не сломать). */
    int digIdx = -1, dig, digNeed;
    /** Озноб: шагов осталось. */
    int chill;
    /** Счёт для итогов. */
    int broken, placed, crafted, played;
    /** Взмах руки (шагов осталось) и шаги ходьбы (покачивание). */
    int swing, bob;
    /** Только что выполнено всё (экран итогов). */
    boolean justWon;
    /** Заголовок задания вверху экрана: сколько шагов ещё показывать. */
    int bannerT;

    /** Заголовок задания (строка собирается только при перемене шага или счёта, не каждый кадр). */
    private String bannerS;
    private int bannerKey = -1;

    String banner() {
        int k = q.stage * 128 + (q.done() ? 0 : q.c[q.stage]);
        if (k != bannerKey) {
            bannerKey = k;
            bannerS = q.done() ? "" : Quest.TITLE[q.stage] + q.progress();
        }
        return bannerS;
    }

    /** Сообщение над панелью и сколько шагов его показывать. */
    String msg;
    int msgT;

    /** Частицы: место (8 бит), скорость, жизнь, цвет; вид 0 - крошки, 1 - пузырь. */
    final int[] fx = new int[PN], fy = new int[PN], fz = new int[PN], fvx = new int[PN], fvy = new int[PN],
            fvz = new int[PN], ft = new int[PN], fc = new int[PN], fk = new int[PN];

    Play(World w) {
        this(w, false);
    }

    Play(World w, boolean quest) {
        this.w = w;
        this.quest = quest;
        rnd = new Noise.Rng(w.seed ^ 0x51ED270B);
        life = new Life(this);
        mobs = new Mobs(this);
        System.arraycopy(Blk.HOT, 0, hot, 0, 8);
        int[] s = Gen.spawn(w);
        x = (s[0] << 8) + 128;
        y = s[1] << 8;
        z = (s[2] << 8) + 128;
        yaw = 0;
        look = 6;
        time = quest ? DAY * 5 / 64 : DAY / 8;
        if (quest) {
            bannerT = 100;
        }
        senses();
        aim();
    }

    void say(String s) {
        msg = s;
        msgT = 30;
    }

    int eyeY() {
        return y + EYE;
    }

    // ------------------------------------------------------------------ шаг

    void tick(int keys) {
        played++;
        if (++time >= DAY) {
            time = 0;
            day++;
        }
        if (msgT > 0) {
            msgT--;
        }
        if (bannerT > 0) {
            bannerT--;
        }
        if (chill > 0) {
            chill--;
        }
        if (swing > 0) {
            swing--;
        }
        // поворот с разгоном: первые шаги медленно - можно довернуть точно
        int turn = ((keys & K_TR) != 0 ? 1 : 0) - ((keys & K_TL) != 0 ? 1 : 0);
        if (turn != 0) {
            turnHeld++;
            int rate = turnHeld < 3 ? 8 : turnHeld < 8 ? 16 : 24;
            int sens = games.Prefs.turnSens;
            if (sens != 100) {
                rate = rate * sens / 100;
                if (rate < 2) {
                    rate = 2;
                }
            }
            yaw = (yaw + turn * rate) & (Mth.ANG - 1);
        } else {
            turnHeld = 0;
        }
        if ((keys & K_LU) != 0) {
            look = Math.max(-LOOK_MAX, look - 4);
        }
        if ((keys & K_LD) != 0) {
            look = Math.min(LOOK_MAX, look + 4);
        }
        move(keys);
        aim();
        if (quest) {
            digTick(keys);
        } else {
            // песочница: сразу при нажатии, при удержании - раз в REPEAT шагов
            if ((keys & K_BREAK) != 0) {
                if (breakT == 0) {
                    breakBlock();
                }
                breakT = (breakT + 1) % REPEAT;
            } else {
                breakT = 0;
            }
        }
        if ((keys & K_PLACE) != 0) {
            if (placeT == 0) {
                placeBlock();
            }
            placeT = (placeT + 1) % REPEAT;
        } else {
            placeT = 0;
        }
        life.tick();
        mobs.tick();
        fxTick();
        if (quest && q.advance()) {
            if (q.done()) {
                justWon = true;
                say("Маяк горит!");
            } else {
                say("Готово! Дальше: " + Quest.TITLE[q.stage]);
                bannerT = 100;
            }
        }
    }

    /** Слом в «Походе»: держать 5 на блоке; по трещинам видно, сколько осталось. */
    private void digTick(int keys) {
        if ((keys & K_BREAK) == 0 || !hit) {
            digIdx = -1;
            dig = 0;
            return;
        }
        int i = World.idx(hx, hy, hz);
        if (i != digIdx) {
            digIdx = i;
            dig = 0;
            int v = w.get(hx, hy, hz);
            int m = Blk.MAT[v];
            digNeed = m == Blk.M_NEVER ? 0 : Inv.TICKS[inv.tool()][m];
            if (chill > 0) {
                digNeed *= 2;
            }
            if (digNeed == 0) {
                say(m == Blk.M_ORE ? "Медь берёт только рубило и лучше" : m == Blk.M_GEM ? "Самоцвет берёт только кайло"
                        : v == Blk.BEDROCK ? "Основу не сломать" : "Это не сломать");
            }
        }
        if (digNeed == 0) {
            return;
        }
        if ((played & 3) == 0) {
            swing = 3;
        }
        if (++dig >= digNeed) {
            if (breakBlock()) {
                digIdx = -1;
                dig = 0;
            } else {
                dig = digNeed;
            }
        }
    }

    /** Стадия трещин 0..4 на блоке под прицелом. */
    int crack() {
        if (!quest || digNeed <= 0 || dig <= 0 || !hit || digIdx != World.idx(hx, hy, hz)) {
            return 0;
        }
        int s = dig * 5 / (digNeed + 1);
        return s > 4 ? 4 : s;
    }

    /** Ходьба, прыжок, тяжесть, вода. */
    void move(int keys) {
        inWater = w.get(x >> 8, (y + 128) >> 8, z >> 8) == Blk.WATER;
        int fw = ((keys & K_FWD) != 0 ? 1 : 0) - ((keys & K_BACK) != 0 ? 1 : 0);
        int st = ((keys & K_SR) != 0 ? 1 : 0) - ((keys & K_SL) != 0 ? 1 : 0);
        int sp = inWater ? SWIM : WALK;
        if (chill > 0) {
            sp = sp * 5 >> 3;
        }
        if (fw != 0 && st != 0) {
            sp = sp * 181 >> 8;   // по диагонали не быстрее
        }
        int s = Mth.sin(yaw), c = Mth.cos(yaw);
        // вперёд = (sin, cos), вправо = (cos, -sin)
        int dx = (fw * s + st * c) * sp >> 16;
        int dz = (fw * c - st * s) * sp >> 16;
        boolean blocked = false;
        if (dx != 0) {
            blocked |= !moveX(dx);
        }
        if (dz != 0) {
            blocked |= !moveZ(dz);
        }
        if ((fw != 0 || st != 0) && onGround) {
            bob++;
        }
        // автопрыжок: упёрлись идя вперёд в ступеньку высотой в блок (на суше или выплывая на берег!)
        boolean waterClimb = false;
        if (blocked && fw > 0) {
            if (onGround && !inWater && stepFree(dx, dz)) {
                vy = JUMP;
            } else if (inWater) {
                int sx = dx > 0 ? 40 : dx < 0 ? -40 : 0;
                int sz = dz > 0 ? 40 : dz < 0 ? -40 : 0;
                int bankY = (((y + 128) >> 8) + 1) << 8;
                if (!hits(x + sx, bankY + 8, z + sz) && !hits(x, bankY + 8, z)) {
                    vy = JUMP;
                    waterClimb = true;
                } else if (!hits(x, y + WUP, z)) {
                    vy = WUP;
                    waterClimb = true;
                }
            }
        }
        if (inWater) {
            boolean nearTop = w.get(x >> 8, (y + 256) >> 8, z >> 8) != Blk.WATER;
            if ((keys & K_JUMP) != 0) {
                vy = nearTop ? JUMP : WUP;
            } else if (waterClimb) {
                // уже задали vy для всплытия / выхода на берег
            } else if (fw > 0 && look < -4) {
                vy = Math.max(vy, WUP);
            } else if (fw != 0 && look <= 8 && vy < 0) {
                vy = Math.min(0, vy + WGRAV); // при плавании вперёд не тонем ко дну
            } else {
                vy = Math.max(-WFALL_MAX, vy - WGRAV);
            }
        } else {
            if ((keys & K_JUMP) != 0 && onGround) {
                vy = JUMP;
            }
            vy = Math.max(-FALL_MAX, vy - GRAV);
        }
        moveY(vy);
        senses();
    }

    /** Обновить «в воде» и «глаза под водой» по текущему положению. */
    void senses() {
        inWater = w.get(x >> 8, (y + 128) >> 8, z >> 8) == Blk.WATER;
        eyeWater = w.get(x >> 8, (y + EYE) >> 8, z >> 8) == Blk.WATER;
    }

    /** Свободно ли место для тела на блок выше, сдвинутое по направлению движения. */
    private boolean stepFree(int dx, int dz) {
        int sx = dx > 0 ? 40 : dx < 0 ? -40 : 0;
        int sz = dz > 0 ? 40 : dz < 0 ? -40 : 0;
        return !hits(x + sx, y + 256 + 8, z + sz) && !hits(x, y + 256 + 8, z);
    }

    /** Пересекает ли тело с ногами в (ax, ay, az) твёрдые блоки или край острова. */
    boolean hits(int ax, int ay, int az) {
        int x0 = (ax - HW) >> 8, x1 = (ax + HW - 1) >> 8;
        int z0 = (az - HW) >> 8, z1 = (az + HW - 1) >> 8;
        int y0 = ay >> 8, y1 = (ay + HT - 1) >> 8;
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                if (!World.inside(bx, bz)) {
                    return true;   // невидимая стена по краю острова
                }
                for (int by = y0; by <= y1; by++) {
                    if (Blk.solid(w.get(bx, by, bz))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Клетка задевает тело игрока. */
    boolean inBody(int cx, int cy, int cz) {
        int x0 = (x - HW) >> 8, x1 = (x + HW - 1) >> 8, z0 = (z - HW) >> 8, z1 = (z + HW - 1) >> 8;
        int y0 = y >> 8, y1 = (y + HT - 1) >> 8;
        return cx >= x0 && cx <= x1 && cz >= z0 && cz <= z1 && cy >= y0 && cy <= y1;
    }

    private boolean moveX(int d) {
        int nx = x + d;
        if (!hits(nx, y, z)) {
            x = nx;
            return true;
        }
        nx = d > 0 ? (((nx + HW) >> 8) << 8) - HW : ((((nx - HW) >> 8) + 1) << 8) + HW;
        if ((d > 0 ? nx > x : nx < x) && !hits(nx, y, z)) {
            x = nx;
        }
        return false;
    }

    private boolean moveZ(int d) {
        int nz = z + d;
        if (!hits(x, y, nz)) {
            z = nz;
            return true;
        }
        nz = d > 0 ? (((nz + HW) >> 8) << 8) - HW : ((((nz - HW) >> 8) + 1) << 8) + HW;
        if ((d > 0 ? nz > z : nz < z) && !hits(x, y, nz)) {
            z = nz;
        }
        return false;
    }

    private void moveY(int d) {
        onGround = false;
        if (d == 0) {
            onGround = hits(x, y - 1, z);
            return;
        }
        int ny = y + d;
        if (!hits(x, ny, z)) {
            y = ny;
            if (y < -512) {
                y = (World.H + 2) << 8;   // провалиться нельзя, но на всякий случай
            }
            return;
        }
        if (d < 0) {
            ny = ((ny >> 8) + 1) << 8;
            onGround = true;
        } else {
            ny = (((ny + HT) >> 8) << 8) - HT;
        }
        if (!hits(x, ny, z) && (d < 0 ? ny <= y : ny >= y)) {
            y = ny;
        }
        vy = 0;
    }

    // ------------------------------------------------------------------ прицел

    /**
     * Луч из глаз по центру экрана (по клеткам, как DDA в рисовании): первый блок, который можно
     * задеть, и клетка перед ним (куда встанет новый блок). Направление совпадает с перекрестием:
     * вперёд по горизонтали 1, вверх -look/F (взгляд - сдвиг горизонта, как при рисовании).
     */
    void aim() {
        int dx = Mth.sin(yaw), dz = Mth.cos(yaw);
        int dy = -(look << 16) / Render.F;
        int ex = x, ey = eyeY(), ez = z;
        // длина направления (16.16) - чтобы дальность считалась по прямой
        int len = Mth.sqrt((int) (((long) dx * dx + (long) dy * dy + (long) dz * dz) >> 16)) << 8;
        // предел по параметру луча t (12 бит дроби): REACH блоков / длина
        int tMax = (int) (((long) REACH << 20) / len);
        int bx = ex >> 8, by = ey >> 8, bz = ez >> 8;
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        int ddx = delta(dx), ddy = delta(dy), ddz = delta(dz);
        int tx = first(ex, dx, ddx), ty = first(ey, dy, ddy), tz = first(ez, dz, ddz);
        int lx = bx, ly = by, lz = bz;
        hit = false;
        for (int n = 0; n < 24; n++) {
            int t;
            lx = bx;
            ly = by;
            lz = bz;
            if (tx <= ty && tx <= tz) {
                t = tx;
                bx += sx;
                tx += ddx;
            } else if (ty <= tz) {
                t = ty;
                by += sy;
                ty += ddy;
            } else {
                t = tz;
                bz += sz;
                tz += ddz;
            }
            if (t > tMax || by < 0 || by >= World.H) {
                return;
            }
            if (!World.inside(bx, bz)) {
                return;
            }
            if (Blk.pickable(w.get(bx, by, bz))) {
                hit = true;
                hx = bx;
                hy = by;
                hz = bz;
                px = lx;
                py = ly;
                pz = lz;
                return;
            }
        }
    }

    /** Шаг параметра t (12 бит) на один блок по оси с направлением d (16.16). */
    private static int delta(int d) {
        int a = Math.abs(d);
        return a < 64 ? 1 << 22 : (1 << 28) / a;
    }

    /** t до первой границы клетки. */
    private static int first(int e, int d, int dd) {
        int f = e & 255;
        return d > 0 ? (256 - f) * dd >> 8 : f * dd >> 8;
    }

    // ------------------------------------------------------------------ правка мира

    /** Вещь в выбранном слоте панели (0 - пусто). */
    int selected() {
        return quest ? inv.id[sel] : hot[sel];
    }

    /** Поменять клетку мира: пометки и высоты (World.set), свет, осыпание, вода (Life). */
    void change(int cx, int cy, int cz, int v) {
        if (!World.inside(cx, cz) || cy < 0 || cy >= World.H) {
            return;
        }
        int old = w.get(cx, cy, cz);
        w.set(cx, cy, cz, v);
        life.changed(cx, cy, cz, old, v);
    }

    boolean breakBlock() {
        if (!hit) {
            return false;
        }
        int v = w.get(hx, hy, hz);
        if (v == Blk.BEDROCK) {
            say("Основу не сломать");
            return false;
        }
        if (v == Blk.BOWL || v == Blk.FIRE) {
            say(v == Blk.BOWL ? "Чашу маяка не сломать" : "Огонь маяка не погасить");
            return false;
        }
        if (quest) {
            int d = v == Blk.LEAVES ? (rnd.next(3) == 0 ? Blk.SPROUT : 0) : Blk.drop(v);
            if (d != 0) {
                if (!inv.add(d, 1)) {
                    say("Сумка полна");
                    return false;
                }
                got(d);
            }
        }
        change(hx, hy, hz, Blk.AIR);
        puff((hx << 8) + 128, (hy << 8) + 128, (hz << 8) + 128, Tex.AVG[v]);
        broken++;
        swing = 4;
        aim();
        return true;
    }

    /** Вещь попала в сумку (для заданий). */
    private void got(int item) {
        if (item == Blk.LOG) {
            q.add(Quest.LOGS);
        } else if (item == Blk.CUI) {
            q.add(Quest.COPPER);
        } else if (item == Blk.GEMI) {
            q.add(Quest.GEM);
        }
    }

    boolean placeBlock() {
        if (!hit) {
            return false;
        }
        if (py < 0 || py >= World.H || !World.inside(px, pz)) {
            return false;
        }
        int v = w.get(px, py, pz);
        if (v != Blk.AIR && v != Blk.WATER) {
            return false;
        }
        int item = selected();
        if (!Blk.placeable(item)) {
            if (quest) {
                say(item == 0 ? "Слот пуст" : Blk.NAME[item] + " - не ставится");
            }
            return false;
        }
        // не в своё тело
        if (inBody(px, py, pz)) {
            say("Тут стоишь ты");
            return false;
        }
        int under = w.get(px, py - 1, pz);
        if (item == Blk.FIRE && under != Blk.BOWL) {
            say("Огонь ставится только в чашу маяка");
            return false;
        }
        if (item == Blk.SPROUT && under != Blk.GRASS && under != Blk.DIRT) {
            say("Ростку нужна земля");
            return false;
        }
        change(px, py, pz, item);
        if (quest) {
            inv.takeSlot(sel);
        }
        placed++;
        swing = 4;
        if (item == Blk.SPROUT) {
            life.addSprout(px, py, pz);
        } else if (item == Blk.BENCH) {
            q.add(Quest.BENCH);
        } else if (item == Blk.LAMP && w.top[px * World.D + pz] > py + 1) {
            if (q.stage <= Quest.SHELTER && q.c[Quest.SHELTER] == 0 && day == 0 && time < NIGHT) {
                q.early = true;
            }
            q.add(Quest.SHELTER);
        } else if (item == Blk.FIRE) {
            q.add(Quest.BEACON);
        }
        aim();
        return true;
    }

    /** Есть ли верстак рядом (в кубе 7x5x7 вокруг игрока). */
    boolean benchNear() {
        int cx = x >> 8, cy = (y >> 8) + 1, cz = z >> 8;
        for (int bx = cx - 3; bx <= cx + 3; bx++) {
            for (int bz = cz - 3; bz <= cz + 3; bz++) {
                for (int by = cy - 2; by <= cy + 2; by++) {
                    if (w.get(bx, by, bz) == Blk.BENCH) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Сделать вещь по рецепту r: 0 - готово (см. Inv.craft). */
    int craft(int r) {
        int res = inv.craft(r, benchNear());
        int out = Inv.REC[r][0];
        if (res == 0) {
            crafted++;
            if (out == Blk.CHOP) {
                q.add(Quest.CHOP);
            } else if (out == Blk.PICK) {
                q.add(Quest.PICK);
            }
            say("Сделано: " + Blk.NAME[out]);
        } else {
            say(res == 1 ? "Не хватает вещей" : res == 2 ? "Нужен верстак рядом" : "Сумка полна");
        }
        return res;
    }

    /** Падающий блок рассыпался о игрока: в «Походе» - в сумку. */
    void catchFalling(int b) {
        if (quest) {
            inv.add(Blk.drop(b), 1);
        }
    }

    /** Сумрак коснулся игрока. */
    void touched() {
        puff(x, y + 300, z, 0x302838);
        if (quest) {
            chill = CHILL;
            say("Сумрак коснулся - ты озяб");
        }
    }

    void selectNext(int d) {
        int n = Inv.HOTBAR;
        sel = (sel + n + d) % n;
        int it = selected();
        say(it == 0 ? "Пусто" : Blk.NAME[it]);
    }

    // ------------------------------------------------------------------ частицы

    /** Облачко крошек цвета c из точки (8 бит дроби). */
    void puff(int cx, int cy, int cz, int c) {
        int k = 0;
        for (int i = 0; i < PN && k < 8; i++) {
            if (ft[i] > 0) {
                continue;
            }
            fx[i] = cx;
            fy[i] = cy;
            fz[i] = cz;
            fvx[i] = rnd.next(41) - 20;
            fvy[i] = 10 + rnd.next(30);
            fvz[i] = rnd.next(41) - 20;
            ft[i] = 8 + rnd.next(6);
            fc[i] = Tex.mul(c, (k & 1) == 0 ? 110 + rnd.next(40) : 300 + rnd.next(60));   // тёмные и светлые
            fk[i] = 0;
            k++;
        }
    }

    boolean fxAlive() {
        for (int i = 0; i < PN; i++) {
            if (ft[i] > 0) {
                return true;
            }
        }
        return false;
    }

    private void fxTick() {
        for (int i = 0; i < PN; i++) {
            if (ft[i] <= 0) {
                continue;
            }
            ft[i]--;
            fx[i] += fvx[i];
            fy[i] += fvy[i];
            fz[i] += fvz[i];
            if (fk[i] == 0) {
                fvy[i] -= 8;
            } else if (w.get(fx[i] >> 8, fy[i] >> 8, fz[i] >> 8) != Blk.WATER) {
                ft[i] = 0;   // пузырь вышел из воды
            }
        }
        // пузыри у лица под водой
        if (eyeWater && played % 7 == 0) {
            for (int i = 0; i < PN; i++) {
                if (ft[i] <= 0) {
                    fx[i] = x + (Mth.sin(yaw) * 160 >> 16) + rnd.next(81) - 40;
                    fy[i] = eyeY() - 60;
                    fz[i] = z + (Mth.cos(yaw) * 160 >> 16) + rnd.next(81) - 40;
                    fvx[i] = rnd.next(5) - 2;
                    fvy[i] = 12;
                    fvz[i] = rnd.next(5) - 2;
                    ft[i] = 20;
                    fc[i] = 0xC8E8FF;
                    fk[i] = 1;
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------ сутки

    /** Свет дня 0..256: день - полный, ночь - 90, рассвет и закат - плавно. */
    int daylight() {
        int t = time * 64 / DAY;   // 0..63: 0-27 день, 28-35 закат, 36-59 ночь, 60-63 рассвет
        if (t < 28) {
            return 256;
        }
        if (t < 36) {
            return 256 - (t - 28) * 166 / 8;
        }
        if (t < 60) {
            return 90;
        }
        return 90 + (t - 60) * 166 / 4;
    }

    /** Утренний туман 0..3: на рассвете и сразу после; первое утро и каждое третье - ясные. */
    int mist() {
        if (eyeWater) {
            return 0;
        }
        int t = time * 64 / DAY;
        int m = t >= 60 ? 3 : t >= 57 ? t - 56 : t < 3 ? 3 - t / 2 : t < 6 ? 1 : 0;
        int morning = t >= 57 ? day + 1 : day;   // утро какого дня
        return m == 0 || morning % 3 == 0 ? 0 : m;
    }
}
