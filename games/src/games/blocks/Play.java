package games.blocks;

/**
 * Вся логика игры без экрана: игрок, копание, установка, вещи, время суток, тени и ползуны,
 * жар глубин, задания, маяк. Один вызов tick(keys) = один шаг (~60 мс). Нажатия-события
 * (поставить, прицел, слот) вызываются отдельными методами. Всё детерминировано: тесты гоняют
 * её без телефона.
 */
final class Play {
    /** Физика в долях (16 = 1 px): шаг, гравитация, прыжок, предел падения, лазание. */
    static final int WALK = 24, G = 16, JUMP = 84, MAXF = 112, CLIMB = 20, MOB_WALK = 12, CRAWL = 10;
    /** Длина суток в тиках (~5 минут). */
    static final int DAY = 4800;
    static final int HP_MAX = 10, HOT = 7;
    static final int K_LEFT = 1, K_RIGHT = 2, K_UP = 4, K_DOWN = 8, K_ACT = 16;
    /** Жар: на сколько строк над дном начинается жаркий пласт, предел, рост без плаща и в плаще. */
    static final int HOT_ROWS = 12, HEAT_MAX = 600, HEAT_UP = 3, HEAT_UP_CLOAK = 1, HEAT_DOWN = 6, BURN_EVERY = 25;
    /** Тени: 3 места; ползуны: 2 места (тела ниже - лезут в ход высотой в клетку). */
    static final int SHADOWS = 3, MOBS = 5;
    /** Ползуны: с какой глубины, как часто пробуют появиться, свет, на котором сгорают. */
    static final int CRAWL_DEPTH = 8, CRAWL_EVERY = 90, CRAWL_BURN = 3;
    /** Радиус (в клетках), где горящий маяк не пускает теней. */
    static final int BEACON_R = 20;

    /** Прицелы: вверх, вверх-вперёд, вперёд (голова), вперёд (ноги), вниз-вперёд, вниз. */
    static final int AIM_UP = 0, AIM_UPF = 1, AIM_FH = 2, AIM_FL = 3, AIM_DF = 4, AIM_DOWN = 5;
    /** Смещение цели от клетки ног (dx умножается на направление взгляда). */
    static final int[] AIM_DX = {0, 1, 1, 1, 1, 0};
    static final int[] AIM_DY = {-2, -2, -1, 0, 1, 1};
    /** Шаг «дальше», если ближняя клетка пуста. */
    static final int[] AIM_SX = {0, 1, 1, 1, 1, 0};
    static final int[] AIM_SY = {-1, -1, 0, 0, 1, 1};

    /** Сообщения внизу экрана. */
    static final String M_TIER = "Нужна кирка получше";
    static final String M_HARD = "Это не разбить";
    static final String M_EMPTY = "Нечего ставить";
    static final String M_BUSY = "Место занято";
    static final String M_SELF = "Мешает тело";
    static final String M_DEAD = "Очнулся у входа";
    static final String M_LOST = "Половина руды потеряна";
    static final String M_NIGHT = "Ночь: тени вышли";
    static final String M_HOT = "Жарко! Пласт жара";
    static final String M_BURN = "Жар обжигает!";
    static final String M_SKY = "Маяку нужно небо";
    /** Руда, половина которой теряется при гибели. */
    static final int[] LOSE = {Blocks.COPPER, Blocks.IRON, Blocks.GEM, Blocks.EMBER_I};

    final World w;
    final Body p = new Body(96, 224);
    final int[] inv = new int[Blocks.N];
    final int[] hot = new int[HOT];
    int sel;
    int time;
    int hp = HP_MAX;
    int facing = 1;
    int aim = AIM_FL;
    int spawnX, spawnY;
    /** Самая высокая точка в текущем полёте (для урона от падения). */
    int fallTop;

    /** Копание: цель, прогресс, сколько нужно. */
    int digX = -1, digY = -1, digProg, digNeed;
    /** Цель прицела после findTarget(). */
    int tgtX, tgtY;

    int hurtCd, regen, atkCd, leafCount;
    /** Существа: 0..2 - тени (6x11 px), 3..4 - ползуны (6x7 px). */
    final Body[] mobs = new Body[MOBS];
    final int[] mobHp = new int[MOBS];
    final Rng rng;
    /** Шаг анимации ходьбы. */
    int walkStep;

    /** Жар 0..HEAT_MAX и отсчёт ожога. */
    int heat, burn;
    /** Задание (0..Quest.QN) и счётчик для «поставь»/«прогони». */
    int quest, qProg;
    /** Подсветка выполненного задания (шагов). */
    int questFlash;
    /** Итоги: разбито блоков, самая большая глубина. */
    int dug, maxDepth;
    /** Маяк зажжён (клетка) или -1. */
    int beaconX = -1, beaconY;
    /** Победа была. */
    boolean won;
    /** Настройка «Экономия»: без мелкой анимации и не больше ~8 кадров в секунду. */
    boolean saver;
    /** Растут при каждой новой подсказке и каждом изменении вещей (по ним видно, что пора рисовать). */
    int msgSeq, invSeq;

    /** Свет вокруг экрана: и для рисования, и для правил (ползуны боятся света). */
    final Light light = new Light(View.BW + 2 * Light.MARGIN, View.BH + 2 * Light.MARGIN);
    final Fx fx = new Fx();

    /** Подсказка над панелью (вторая строка - если есть) и сколько шагов её показывать. */
    String msg, msg2;
    int msgT;

    Play(World w) {
        this.w = w;
        rng = new Rng(w.seed ^ 0x51ED);
        for (int i = 0; i < MOBS; i++) {
            mobs[i] = i < SHADOWS ? new Body(96, 176) : new Body(96, 112);
            mobs[i].alive = false;
        }
        int sx = Gen.spawnX(w);
        int sy = w.surf[sx];
        // над поверхностью точки появления: ноги на верхней твёрдой клетке
        while (sy > 0 && w.solid(sx, sy - 1)) {
            sy--;
        }
        spawnX = sx * Body.TS + (Body.TS - p.bw) / 2;
        spawnY = sy * Body.TS - p.bh;
        p.x = spawnX;
        p.y = spawnY;
        fallTop = p.y;
        time = DAY * 4 / 100;
    }

    // ---------------------------------------------------------------- время суток

    /** Доля суток 0..99. */
    int phase() {
        return (time % DAY) * 100 / DAY;
    }

    /** Уровень света неба: день 7, ночь 3, сумерки и рассвет - плавно, по одному уровню. */
    int skyLevel() {
        int ph = phase();
        if (ph < 45) {
            return 7;
        }
        if (ph < 57) {
            return 7 - (ph - 45) / 3;
        }
        if (ph < 90) {
            return 3;
        }
        return 3 + (ph - 90) / 2 > 7 ? 7 : 3 + (ph - 90) / 2;
    }

    /** Ночь - время теней. */
    boolean night() {
        int ph = phase();
        return ph >= 57 && ph < 92;
    }

    // ---------------------------------------------------------------- камера и свет

    /** Левый край экрана в пикселях мира: игрок в центре, но не за краями мира. */
    int camX() {
        int c = ((p.x + p.bw / 2) >> 4) - View.SW / 2;
        int m = w.w * 8 - View.SW;
        return c < 0 ? 0 : c > m ? m : c;
    }

    int camY() {
        int c = ((p.y + p.bh / 2) >> 4) - View.VH / 2;
        int m = w.h * 8 - View.VH;
        return c < 0 ? 0 : c > m ? m : c;
    }

    /** Свет для экрана вокруг игрока (пересчёт - только если что-то изменилось). */
    Light lit() {
        light.ensure(w, skyLevel(), camX() >> 3, camY() >> 3, View.BW, View.BH);
        return light;
    }

    /** Радиус «огонька» игрока: с каской шире. */
    int glow() {
        return inv[Blocks.HELMET] > 0 ? 6 : 4;
    }

    /** Глубина ног под поверхностью (в клетках, может быть < 0 на холме). */
    int depth() {
        int cx = p.col();
        return p.feet() - w.surf[cx < 0 ? 0 : cx >= w.w ? w.w - 1 : cx];
    }

    // ---------------------------------------------------------------- шаг

    void tick(int keys) {
        time++;
        if (msgT > 0) {
            msgT--;
        }
        if (hurtCd > 0) {
            hurtCd--;
        }
        if (atkCd > 0) {
            atkCd--;
        }
        if (questFlash > 0) {
            questFlash--;
        }
        if (hp < HP_MAX && ++regen >= 120) {
            regen = 0;
            hp++;
        }
        if (time % DAY == DAY * 57 / 100) {
            say(M_NIGHT);
        }
        movePlayer(keys);
        if ((keys & K_ACT) != 0) {
            act();
        } else {
            digProg = 0;
            digX = -1;
        }
        int d = depth();
        if (d > maxDepth) {
            maxDepth = d;
        }
        heat();
        mobs();
        if ((time & 3) == 0) {
            Quest.check(this);
        }
        fx.step();
    }

    /** Жаркий пласт у дна: жар растёт (в плаще втрое медленнее), на пределе - ожоги. */
    private void heat() {
        if (p.feet() >= w.h - HOT_ROWS) {
            if (heat == 0) {
                say(M_HOT);
            }
            heat += inv[Blocks.CLOAK] > 0 ? HEAT_UP_CLOAK : HEAT_UP;
            if (heat >= HEAT_MAX) {
                heat = HEAT_MAX;
                if (++burn >= BURN_EVERY) {
                    burn = 0;
                    say(M_BURN);
                    damage(1, false);
                }
            }
            if ((time & 7) == 0) {
                fx.puff(p.x + p.bw / 2, p.y + p.bh - 32, Fx.SPARK, Blocks.EMBER);
            }
        } else if (heat > 0) {
            heat = heat > HEAT_DOWN ? heat - HEAT_DOWN : 0;
            burn = 0;
        }
    }

    private void movePlayer(int keys) {
        Body b = p;
        int dir = 0;
        if ((keys & K_LEFT) != 0) {
            dir--;
        }
        if ((keys & K_RIGHT) != 0) {
            dir++;
        }
        if (dir != 0) {
            facing = dir;
            walkStep++;
        }
        b.vx = dir * WALK;
        b.onLadder = b.touches(w, Blocks.LADDER);
        if (b.onLadder) {
            b.vy = (keys & K_UP) != 0 ? -CLIMB : (keys & K_DOWN) != 0 ? CLIMB : 0;
            fallTop = b.y;
        } else {
            if ((keys & K_UP) != 0 && b.onGround) {
                b.vy = -JUMP;
            }
            b.vy += G;
            if (b.vy > MAXF) {
                b.vy = MAXF;
            }
        }
        boolean was = b.onGround;
        b.moveX(w, b.vx);
        b.moveY(w, b.vy);
        if (b.onGround) {
            if (!was && !b.onLadder) {
                int d = (b.y - fallTop) >> 7;
                if (d > 3) {
                    damage(d - 3, false);
                }
            }
            fallTop = b.y;
        } else if (b.y < fallTop || b.onLadder) {
            fallTop = b.y;
        }
    }

    // ---------------------------------------------------------------- прицел и копание

    /** Найти клетку прицела: ближняя, а если она пустая - следующая по тому же направлению. */
    void findTarget() {
        int cx = p.col();
        int fy = p.feet();
        int x = cx + AIM_DX[aim] * facing;
        int y = fy + AIM_DY[aim];
        if (w.get(x, y) == Blocks.AIR) {
            int x2 = x + AIM_SX[aim] * facing;
            int y2 = y + AIM_SY[aim];
            if (w.get(x2, y2) != Blocks.AIR) {
                x = x2;
                y = y2;
            } else if (aim == AIM_FL || aim == AIM_FH) {
                // «вперёд»: если на выбранной высоте пусто, копать соседнюю (ноги/голова) -
                // так, держа 5 и шагая, прокапывается ход высотой в две клетки
                int y3 = fy + (aim == AIM_FL ? -1 : 0);
                if (w.get(cx + facing, y3) != Blocks.AIR) {
                    x = cx + facing;
                    y = y3;
                }
            }
        }
        tgtX = x;
        tgtY = y;
    }

    /** Лучшая кирка в вещах. */
    int tier() {
        for (int id = Blocks.DRILL; id >= Blocks.PICK_WOOD; id--) {
            if (inv[id] > 0) {
                return Blocks.toolTier(id);
            }
        }
        return 0;
    }

    /** Удержание «5»: удар по существу в прицеле или копание. */
    void act() {
        findTarget();
        for (int i = 0; i < MOBS; i++) {
            Body m = mobs[i];
            if (m.alive && (m.inTile(tgtX, tgtY) || m.inTile(p.col() + AIM_DX[aim] * facing, p.feet() + AIM_DY[aim]))) {
                if (atkCd == 0) {
                    atkCd = 6;
                    mobHp[i] -= 1 + tier() / 2;
                    m.vx = facing * 64;
                    m.vy = -48;
                    if (mobHp[i] <= 0) {
                        vanish(i);
                        if (i < SHADOWS) {
                            give(Blocks.COAL_I, 1);
                        }
                        Quest.event(this, Quest.KILL, 0);
                    }
                }
                digProg = 0;
                return;
            }
        }
        int b = w.get(tgtX, tgtY);
        if (b == Blocks.AIR) {
            digX = -1;
            digProg = 0;
            return;
        }
        if (tgtX != digX || tgtY != digY) {
            digX = tgtX;
            digY = tgtY;
            digProg = 0;
            if (Blocks.HARD[b] == 0) {
                say(M_HARD);
                digNeed = 0;
                return;
            }
            if (tier() < Blocks.TIER[b]) {
                say(M_TIER);
                digNeed = 0;
                return;
            }
            digNeed = Blocks.digTicks(b, tier());
        }
        if (digNeed == 0) {
            return;
        }
        digProg++;
        if ((digProg & 3) == 1) {
            fx.dust(tgtX, tgtY, b);
        }
        if (digProg >= digNeed) {
            breakBlock(tgtX, tgtY);
            digX = -1;
            digProg = 0;
        }
    }

    /** Разрушить блок: добыча в вещи, обломки, песок сверху осыпается. */
    void breakBlock(int x, int y) {
        int b = w.get(x, y);
        w.set(x, y, Blocks.AIR);
        dug++;
        fx.burst(x, y, b, 8);
        if (b == Blocks.BEACON && x == beaconX && y == beaconY) {
            beaconX = -1;
        }
        int d = Blocks.drop(b);
        if (b == Blocks.LEAVES && ++leafCount % 3 == 0) {
            d = Blocks.STICK;
        }
        if (d != 0) {
            give(d, 1);
        }
        settle(x, y - 1);
    }

    /** Песок в (x, y) и над ним падает, пока под ним пусто. */
    void settle(int x, int y) {
        while (w.get(x, y) == Blocks.SAND && w.get(x, y + 1) == Blocks.AIR && !p.inTile(x, y + 1)) {
            int yy = y;
            // падает до опоры, но не в клетку с телом игрока (иначе он застрянет в песке)
            while (w.get(x, yy + 1) == Blocks.AIR && !p.inTile(x, yy + 1)) {
                yy++;
            }
            w.set(x, y, Blocks.AIR);
            w.set(x, yy, Blocks.SAND);
            y--;
        }
    }

    /** «7»: поставить выбранный блок в ближнюю клетку прицела. */
    boolean place() {
        int id = hot[sel];
        if (id == 0 || inv[id] <= 0 || !Blocks.placeable(id)) {
            say(M_EMPTY);
            return false;
        }
        int x = p.col() + AIM_DX[aim] * facing;
        int y = p.feet() + AIM_DY[aim];
        if (w.get(x, y) != Blocks.AIR) {
            say(M_BUSY);
            return false;
        }
        if (Blocks.solid(id)) {
            if (p.inTile(x, y)) {
                say(M_SELF);
                return false;
            }
            for (int i = 0; i < MOBS; i++) {
                if (mobs[i].alive && mobs[i].inTile(x, y)) {
                    say(M_BUSY);
                    return false;
                }
            }
        }
        w.set(x, y, id);
        inv[id]--;
        invSeq++;
        Quest.event(this, Quest.PLACE, id);
        if (id == Blocks.SAND) {
            settle(x, y);
        }
        if (id == Blocks.BEACON) {
            if (w.skyH[x] > y) {
                beaconX = x;
                beaconY = y;
            } else {
                say(M_SKY);
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- вещи

    /** Добавить предмет; новый вид занимает первый пустой слот панели. */
    void give(int id, int n) {
        invSeq++;
        boolean had = inv[id] > 0;
        inv[id] += n;
        if (inv[id] > 999) {
            inv[id] = 999;
        }
        if (!had && Blocks.placeable(id)) {
            for (int i = 0; i < HOT; i++) {
                if (hot[i] == id) {
                    return;
                }
            }
            for (int i = 0; i < HOT; i++) {
                if (hot[i] == 0 || inv[hot[i]] == 0) {
                    hot[i] = id;
                    return;
                }
            }
        }
    }

    /** Положить предмет id в выбранный слот (из экрана вещей). */
    void assign(int id) {
        for (int i = 0; i < HOT; i++) {
            if (hot[i] == id) {
                hot[i] = hot[sel];
            }
        }
        hot[sel] = id;
    }

    void selectNext(int d) {
        sel = (sel + d + HOT) % HOT;
        int id = hot[sel];
        if (id != 0) {
            say(Blocks.NAME[id]);
        }
    }

    void rotateAim(int d) {
        aim += d;
        if (aim < AIM_UP) {
            aim = AIM_UP;
        }
        if (aim > AIM_DOWN) {
            aim = AIM_DOWN;
        }
        digX = -1;
    }

    /** «8» не на лестнице: прицел вниз, повторно - обратно вперёд. */
    void toggleDown() {
        aim = aim == AIM_DOWN ? AIM_FL : AIM_DOWN;
        digX = -1;
    }

    /** Печь в квадрате 7x7 вокруг игрока. */
    boolean nearFurnace() {
        int cx = p.col();
        int cy = p.feet();
        for (int x = cx - 3; x <= cx + 3; x++) {
            for (int y = cy - 4; y <= cy + 3; y++) {
                if (w.get(x, y) == Blocks.FURNACE) {
                    return true;
                }
            }
        }
        return false;
    }

    void say(String s) {
        msgSeq++;
        msg = s;
        msg2 = null;
        msgT = 40;
    }

    // ---------------------------------------------------------------- здоровье и существа

    /** Урон; от существ нагрудник снимает 1 (но не меньше 1). Гибель - к точке появления. */
    void damage(int n, boolean mob) {
        if (mob && inv[Blocks.ARMOR] > 0 && n > 1) {
            n--;
        }
        hp -= n;
        hurtCd = 20;
        regen = 0;
        if (hp <= 0) {
            hp = HP_MAX;
            p.x = spawnX;
            p.y = spawnY;
            p.vx = 0;
            p.vy = 0;
            fallTop = p.y;
            heat = 0;
            boolean lost = false;
            invSeq++;
            for (int i = 0; i < LOSE.length; i++) {
                int k = inv[LOSE[i]] >> 1;
                inv[LOSE[i]] -= k;
                lost |= k > 0;
            }
            say(M_DEAD);
            if (lost) {
                msg2 = M_LOST;
            }
        }
    }

    /** Существо i исчезает облачком дыма. */
    private void vanish(int i) {
        Body m = mobs[i];
        m.alive = false;
        for (int k = 0; k < 5; k++) {
            fx.puff(m.x + m.bw / 2, m.y + m.bh / 2, Fx.SMOKE, i < SHADOWS ? 0 : 1);
        }
    }

    /** Близко ли (по x) к горящему маяку клетка x. */
    boolean nearBeacon(int x) {
        return beaconX >= 0 && x - beaconX < BEACON_R && beaconX - x < BEACON_R;
    }

    /**
     * Тени: ночью у поверхности появляются за краем экрана (до трёх), идут к игроку, ступеньки
     * берут сами, стену перепрыгивают. Касание - 2 урона. Днём и у маяка тают.
     * Ползуны: в тёмных ходах глубже 8 клеток (до двух); сгорают на свету от 3.
     */
    void mobs() {
        boolean dark = night();
        Light l = null;
        for (int i = 0; i < MOBS; i++) {
            Body m = mobs[i];
            if (!m.alive) {
                continue;
            }
            int dx = p.x - m.x;
            boolean shadow = i < SHADOWS;
            if (shadow) {
                if (!dark || dx > 40 * Body.TS || dx < -40 * Body.TS || nearBeacon(m.col())) {
                    vanish(i);
                    continue;
                }
            } else {
                if (l == null) {
                    l = lit();
                }
                if (dx > 24 * Body.TS || dx < -24 * Body.TS || depth() < 4) {
                    m.alive = false;
                    continue;
                }
                if (l.at(m.col(), (m.y + m.bh / 2) >> 7) >= CRAWL_BURN) {
                    vanish(i);
                    continue;
                }
            }
            int sp = shadow ? MOB_WALK : CRAWL;
            int want = dx > 64 ? sp : dx < -64 ? -sp : 0;
            // после удара скорость гаснет постепенно
            if (m.vx > sp || m.vx < -sp) {
                m.vx = m.vx * 3 / 4;
            } else {
                m.vx = want;
            }
            if (m.blocked && m.onGround) {
                m.vy = -JUMP;
            }
            m.vy += G;
            if (m.vy > MAXF) {
                m.vy = MAXF;
            }
            m.moveX(w, m.vx);
            m.moveY(w, m.vy);
            if (m.overlaps(p) && hurtCd == 0) {
                damage(2, true);
                p.vy = -48;
            }
        }
        if (dark && time % 60 == 0) {
            spawnMob();
        }
        if (time % CRAWL_EVERY == 0 && depth() >= CRAWL_DEPTH) {
            spawnCrawler();
        }
    }

    /** Попытка выпустить тень на поверхности в 11..16 клетках от игрока. */
    void spawnMob() {
        int cx = p.col();
        if (p.feet() > w.surf[cx < 0 ? 0 : cx >= w.w ? w.w - 1 : cx] + 8 || nearBeacon(cx)) {
            return;
        }
        for (int i = 0; i < SHADOWS; i++) {
            if (!mobs[i].alive) {
                int side = rng.next(2) == 0 ? -1 : 1;
                int x = cx + side * (11 + rng.next(6));
                if (x < 1 || x >= w.w - 1) {
                    return;
                }
                int y = w.skyH[x];
                if (y < 2 || w.get(x, y - 1) != Blocks.AIR || w.get(x, y - 2) != Blocks.AIR) {
                    return;
                }
                Body m = mobs[i];
                m.x = x * Body.TS + 16;
                m.y = y * Body.TS - m.bh;
                m.vx = 0;
                m.vy = 0;
                m.alive = true;
                mobHp[i] = 3;
                return;
            }
        }
    }

    /** Попытка выпустить ползуна в тёмной клетке хода в 7..12 клетках от игрока. */
    void spawnCrawler() {
        int i = SHADOWS;
        while (i < MOBS && mobs[i].alive) {
            i++;
        }
        if (i == MOBS) {
            return;
        }
        Light l = lit();
        int cx = p.col();
        int fy = p.feet();
        int x = cx + (rng.next(2) == 0 ? -1 : 1) * (7 + rng.next(6));
        for (int y = fy - 4; y <= fy + 4; y++) {
            if (w.get(x, y) == Blocks.AIR && w.solid(x, y + 1) && l.at(x, y) == 0) {
                Body m = mobs[i];
                m.x = x * Body.TS + 16;
                m.y = (y + 1) * Body.TS - m.bh;
                m.vx = 0;
                m.vy = 0;
                m.alive = true;
                mobHp[i] = 2;
                return;
            }
        }
    }
}
