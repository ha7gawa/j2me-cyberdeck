package games.rpg;

import java.util.Random;

/**
 * Пошаговый бой. Сначала каждый бодрствующий герой получает приказ (CHOOSE),
 * потом раунд идёт по очереди ловкости (ACT): каждый вызов next() - одно действие и одно сообщение.
 * Бойцы пронумерованы: 0..2 - герои, 3..5 - враги. Логика не знает об экране и детерминирована
 * при заданном Random.
 *
 * Связки отряда: удар по спящему врагу - «сонный удар» (+50%, враг просыпается); удар по врагу,
 * которого в этом раунде уже бил другой герой, - «связка» (+20%); враг с меткой Ратко не
 * уворачивается и получает +25%; наговор Агнии - атака друга +30%; заслон Мирона - одиночные
 * удары врагов по друзьям достаются ему (и на четверть слабее).
 */
final class Battle {
    static final int CHOOSE = 0, ACT = 1, WIN = 2, LOSE = 3, FLED = 4;
    static final int C_ATTACK = 0, C_SKILL = 1, C_ITEM = 2, C_DEFEND = 3, C_RUN = 4;
    /** Подсостояния меню приказов. */
    static final int U_MAIN = 0, U_SKILL = 1, U_ITEM = 2, U_ENEMY = 3, U_ALLY = 4;
    /** Виды всплывающих чисел и слов над бойцом. */
    static final int FX_DMG = 1, FX_HEAL = 2, FX_MISS = 3, FX_SLEEP = 4, FX_POIS = 5, FX_ROOT = 6, FX_STEAL = 7,
        FX_BUFF = 8, FX_MARK = 9, FX_GUARD = 10, FX_FLED = 11, FX_MP = 12;
    /** Что показать анимацией (поле anim): удар, выстрел, молот, размах, град, лечение, сон, ... */
    static final int A_NONE = 0, A_HIT = 1, A_SHOT = 2, A_SMASH = 3, A_SWEEP = 4, A_RAIN = 5, A_HEAL = 6,
        A_SLEEP = 7, A_GUARD = 8, A_BUFF = 9, A_MARK = 10, A_EHIT = 11, A_EALL = 12, A_EYE = 13, A_BURST = 14,
        A_COLD = 15, A_ITEM = 16;
    private static final int RUN = 9;

    final Party p;
    final Random rnd;
    final int n;
    final int[] et;
    final int[] ehp;
    /** Предел жизни врага с учётом сложности и круга. */
    final int[] emax;
    final int[] esleep;
    /** Метка Ратко: сколько раундов ещё держится. */
    final int[] emark;
    /** Сколько монет утащил вор (вернутся, если его одолеть). */
    final int[] estole;
    /** Свои ходы врага (Шишига удирает на 3-м). */
    final int[] eturn;
    /** Сколько раз героями бит в этом раунде (для связки). */
    final int[] ehits;
    final boolean[] efled;
    final String[] ename;
    final boolean canRun;
    final boolean cave;
    final int[] hsleep = new int[3];
    final int[] hroot = new int[3];
    final int[] hbuff = new int[3];
    final boolean[] hpois = new boolean[3];
    final boolean[] hdef = new boolean[3];
    /** Заслон Мирона действует в этом раунде. */
    boolean guard;
    /** Проценты: жизнь и атака врагов, награда. */
    final int hpPct, atkPct, gainPct;

    int state;
    int actor;
    final int[] cmd = new int[3];
    final int[] arg = new int[3];
    final int[] tgt = new int[3];

    // меню приказов
    int ui;
    int cur;
    final int[] list = new int[12];
    int listN;
    String tip;

    // ход раунда
    private final int[] order = new int[7];
    private final int[] sp = new int[7];
    private int ordN, ordI;
    private boolean endDone;
    int round;
    String msg = "";
    /** Всплывающие числа: значение и вид для каждого бойца (0 - нет). */
    final int[] fxv = new int[6];
    final int[] fxk = new int[6];
    /** Анимация последнего действия: кто (0..5), что (A_*), в кого (0..5, -1 - во всех). */
    int animSrc = -1, anim, animTgt = -1;
    private int bossTurn;
    private boolean bossHealed;
    private final StringBuffer ex = new StringBuffer();

    // итоги
    int xpGain, goldGain;
    final String[] res = new String[12];
    int resN;

    Battle(Party p, int[] group, Random rnd, boolean canRun, boolean cave) {
        this.p = p;
        this.rnd = rnd;
        this.canRun = canRun;
        this.cave = cave;
        int c = Math.min(p.ngp, Data.NGP_MAX);
        hpPct = Data.DIFF_HP[p.diff] * (100 + Data.NGP_HP * c) / 100;
        atkPct = Data.DIFF_ATK[p.diff] * (100 + Data.NGP_ATK * c) / 100;
        gainPct = Data.DIFF_GAIN[p.diff] * (100 + Data.NGP_GAIN * c) / 100;
        n = group.length;
        et = new int[n];
        ehp = new int[n];
        emax = new int[n];
        esleep = new int[n];
        emark = new int[n];
        estole = new int[n];
        eturn = new int[n];
        ehits = new int[n];
        efled = new boolean[n];
        ename = new String[n];
        for (int i = 0; i < n; i++) {
            et[i] = group[i];
            emax[i] = Math.max(1, Data.EN_HP[group[i]] * hpPct / 100);
            ehp[i] = emax[i];
        }
        // одинаковым врагам - буквы: Волк А, Волк Б
        for (int i = 0; i < n; i++) {
            int same = 0, idx = 0;
            for (int j = 0; j < n; j++) {
                if (et[j] == et[i]) {
                    if (j < i) {
                        idx++;
                    }
                    same++;
                }
            }
            ename[i] = same > 1 ? Data.EN_NAME[et[i]] + " " + (char) ('А' + idx) : Data.EN_NAME[et[i]];
        }
        round = 0;
        startChoose();
    }

    // ---------- Общее ----------
    int rand(int k) {
        return k <= 1 ? 0 : (rnd.nextInt() >>> 1) % k;
    }

    boolean enemyAlive(int i) {
        return i >= 0 && i < n && ehp[i] > 0;
    }

    int enemiesAlive() {
        int c = 0;
        for (int i = 0; i < n; i++) {
            if (ehp[i] > 0) {
                c++;
            }
        }
        return c;
    }

    int eatk(int i) {
        return Data.EN_ATK[et[i]] * atkPct / 100;
    }

    private boolean canAct(int h) {
        return p.alive(h) && hsleep[h] == 0 && hroot[h] == 0;
    }

    private String hn(int h) {
        return Data.HERO[h];
    }

    private static String fem(int h, String m, String f) {
        return h == 1 ? f : m;
    }

    // ---------- Выбор приказов ----------
    private void startChoose() {
        state = CHOOSE;
        ui = U_MAIN;
        cur = 0;
        actor = nextActor(-1);
        if (actor < 0) {
            beginRound(false);
        }
    }

    private int nextActor(int from) {
        for (int h = from + 1; h < 3; h++) {
            if (canAct(h)) {
                return h;
            }
        }
        return -1;
    }

    /** Отдать приказ текущему герою (так же ходит бот в тестах). */
    void pick(int c, int a, int t) {
        if (state != CHOOSE || actor < 0) {
            return;
        }
        if (c == C_RUN) {
            beginRound(true);
            return;
        }
        cmd[actor] = c;
        arg[actor] = a;
        tgt[actor] = t;
        int nx = nextActor(actor);
        ui = U_MAIN;
        cur = 0;
        if (nx < 0) {
            beginRound(false);
        } else {
            actor = nx;
        }
    }

    /** Вернуться к предыдущему герою. */
    void undo() {
        for (int h = actor - 1; h >= 0; h--) {
            if (canAct(h)) {
                actor = h;
                ui = U_MAIN;
                cur = 0;
                return;
            }
        }
    }

    /** Список умений, доступных герою. */
    int skillList(int h) {
        listN = 0;
        for (int s = 0; s < Data.SK_NAME.length; s++) {
            if (p.knows(h, s)) {
                list[listN++] = s;
            }
        }
        return listN;
    }

    int itemList() {
        listN = 0;
        for (int i = 0; i <= Data.IT_WATER; i++) {
            if (p.items[i] > 0) {
                list[listN++] = i;
            }
        }
        return listN;
    }

    int firstEnemy() {
        for (int i = 0; i < n; i++) {
            if (ehp[i] > 0) {
                return i;
            }
        }
        return 0;
    }

    /** Клавиши в режиме выбора: 1-4 стрелки, 5 - да, 6 - назад. */
    void key(int k) {
        if (state != CHOOSE) {
            return;
        }
        tip = null;
        if (ui == U_MAIN) {
            if (k == 1) {
                cur = (cur + 4) % 5;
            } else if (k == 2) {
                cur = (cur + 1) % 5;
            } else if (k == 3 && cur >= 3) {
                cur -= 3;
            } else if (k == 4 && cur < 3) {
                cur = Math.min(4, cur + 3);
            } else if (k == 6) {
                undo();
            } else if (k == 5) {
                if (cur == C_ATTACK) {
                    ui = U_ENEMY;
                    fromSkill = false;
                    cur = firstEnemy();
                } else if (cur == C_SKILL) {
                    if (skillList(actor) > 0) {
                        ui = U_SKILL;
                        cur = 0;
                    } else {
                        tip = "Умений пока нет";
                    }
                } else if (cur == C_ITEM) {
                    if (itemList() > 0) {
                        ui = U_ITEM;
                        cur = 0;
                    } else {
                        tip = "Сумка пуста";
                    }
                } else if (cur == C_DEFEND) {
                    pick(C_DEFEND, 0, 0);
                } else if (canRun) {
                    pick(C_RUN, 0, 0);
                } else {
                    tip = "Не убежать!";
                }
            }
        } else if (ui == U_SKILL || ui == U_ITEM) {
            if (k == 1) {
                cur = (cur + listN - 1) % listN;
            } else if (k == 2) {
                cur = (cur + 1) % listN;
            } else if (k == 6) {
                cur = ui == U_SKILL ? C_SKILL : C_ITEM;
                ui = U_MAIN;
            } else if (k == 5) {
                int v = list[cur];
                if (ui == U_ITEM) {
                    arg[actor] = v;
                    cmd[actor] = C_ITEM;
                    ui = U_ALLY;
                    cur = actor;
                } else if (p.mp[actor] < Data.SK_MP[v]) {
                    tip = "Мало духа";
                } else {
                    int kind = Data.SK_KIND[v];
                    cmd[actor] = C_SKILL;
                    arg[actor] = v;
                    if (kind == Data.SK_HIT || kind == Data.SK_PIERCE || kind == Data.SK_MARK) {
                        ui = U_ENEMY;
                        fromSkill = true;
                        cur = firstEnemy();
                    } else if (kind == Data.SK_HEAL || kind == Data.SK_BUFF) {
                        ui = U_ALLY;
                        cur = kind == Data.SK_BUFF && actor != 0 && p.alive(0) ? 0 : actor;
                    } else {
                        pick(C_SKILL, v, 0);
                    }
                }
            }
        } else if (ui == U_ENEMY) {
            if (k >= 1 && k <= 4) {
                int d = (k == 1 || k == 3) ? n - 1 : 1;
                for (int i = 0; i < n; i++) {
                    cur = (cur + d) % n;
                    if (ehp[cur] > 0) {
                        break;
                    }
                }
            } else if (k == 6) {
                ui = fromSkill ? U_SKILL : U_MAIN;
                cur = 0;
            } else if (k == 5) {
                if (cur < n && ehp[cur] > 0) {
                    pick(fromSkill ? C_SKILL : C_ATTACK, fromSkill ? arg[actor] : 0, cur);
                }
            }
        } else if (ui == U_ALLY) {
            if (k >= 1 && k <= 4) {
                int d = (k == 1 || k == 3) ? 2 : 1;
                for (int i = 0; i < 3; i++) {
                    cur = (cur + d) % 3;
                    if (p.has[cur]) {
                        break;
                    }
                }
            } else if (k == 6) {
                ui = cmd[actor] == C_ITEM ? U_ITEM : U_SKILL;
                cur = 0;
            } else if (k == 5) {
                pick(cmd[actor], arg[actor], cur);
            }
        }
    }

    /** Выбор цели врага пришёл из меню умений (а не из «Атаки»). */
    private boolean fromSkill;

    // ---------- Раунд ----------
    private void beginRound(boolean run) {
        state = ACT;
        round++;
        ordN = 0;
        ordI = 0;
        endDone = false;
        for (int i = 0; i < n; i++) {
            ehits[i] = 0;
        }
        for (int h = 0; h < 3; h++) {
            hdef[h] = !run && canAct(h) && cmd[h] == C_DEFEND;
        }
        // заслон держится весь раунд, дух тратится сразу
        guard = !run && canAct(0) && cmd[0] == C_SKILL && arg[0] == 7 && p.mp[0] >= Data.SK_MP[7];
        if (guard) {
            p.mp[0] -= Data.SK_MP[7];
        }
        if (run) {
            order[ordN++] = RUN;
        } else {
            for (int h = 0; h < 3; h++) {
                if (p.alive(h)) {
                    order[ordN++] = h;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            if (ehp[i] > 0) {
                order[ordN++] = 3 + i;
                if (et[i] == Data.BOSS) {
                    order[ordN++] = 3 + i; // Лихо ходит дважды за раунд
                }
            }
        }
        // скорость = ловкость + случайная прибавка; сортировка вставками по убыванию
        for (int i = 0; i < ordN; i++) {
            int c = order[i];
            int a = c == RUN ? 999 : c < 3 ? p.agi(c) : Data.EN_AGI[et[c - 3]];
            sp[i] = a + rand(a / 4 + 3);
        }
        for (int i = 1; i < ordN; i++) {
            int c = order[i], s = sp[i], j = i - 1;
            while (j >= 0 && sp[j] < s) {
                order[j + 1] = order[j];
                sp[j + 1] = sp[j];
                j--;
            }
            order[j + 1] = c;
            sp[j + 1] = s;
        }
    }

    private void clearFx() {
        for (int i = 0; i < 6; i++) {
            fxv[i] = 0;
            fxk[i] = 0;
        }
        animSrc = -1;
        anim = A_NONE;
        animTgt = -1;
        ex.setLength(0);
    }

    private void setAnim(int src, int a, int t) {
        animSrc = src;
        anim = a;
        animTgt = t;
    }

    /**
     * Следующее действие раунда. true - есть новое сообщение msg;
     * false - раунд закончился, снова выбор приказов (или бой окончен).
     */
    boolean next() {
        if (state != ACT) {
            return false;
        }
        clearFx();
        while (ordI < ordN) {
            int c = order[ordI++];
            boolean said = c == RUN ? doRun() : c < 3 ? heroAct(c) : enemyAct(c - 3);
            if (said) {
                if (ex.length() > 0) {
                    msg = msg + ex.toString();
                }
                check();
                return true;
            }
        }
        if (!endDone) {
            endDone = true;
            if (roundEnd()) {
                check();
                return true;
            }
        }
        for (int h = 0; h < 3; h++) {
            hdef[h] = false;
            if (hsleep[h] > 0 && p.alive(h)) {
                hsleep[h]--;
            }
            if (hroot[h] > 0) {
                hroot[h]--;
            }
            if (hbuff[h] > 0) {
                hbuff[h]--;
            }
        }
        for (int i = 0; i < n; i++) {
            if (emark[i] > 0) {
                emark[i]--;
            }
        }
        guard = false;
        startChoose();
        return false;
    }

    private void check() {
        if (state != ACT) {
            return;
        }
        if (enemiesAlive() == 0) {
            state = WIN;
            reward();
        } else if (p.aliveCount() == 0) {
            state = LOSE;
        }
    }

    private boolean doRun() {
        int ha = 0, hc = 0, ea = 0;
        for (int h = 0; h < 3; h++) {
            if (p.alive(h)) {
                ha += p.agi(h);
                hc++;
            }
        }
        for (int i = 0; i < n; i++) {
            if (ehp[i] > 0) {
                ea = Math.max(ea, Data.EN_AGI[et[i]]);
            }
        }
        int ch = 55 + (ha / Math.max(1, hc) - ea) * 3;
        ch = Math.max(25, Math.min(95, ch));
        if (rand(100) < ch) {
            msg = "Отряд убежал!";
            state = FLED;
            clearStatus();
        } else {
            msg = "Убежать не вышло!";
        }
        return true;
    }

    /** Урон: (атака*сила/100 - защита/2) * (88..112)%, не меньше 1. Крит 1/16 - без защиты *1.5. */
    int damage(int atk, int def, int pow, boolean pierce, boolean canCrit) {
        int a = atk * pow / 100;
        if (canCrit && rand(16) == 0) {
            lastCrit = true;
            return Math.max(1, a * 3 / 2);
        }
        lastCrit = false;
        int raw = pierce ? a : a - def / 2;
        if (raw < 1) {
            raw = 1;
        }
        int d = raw * (88 + rand(25)) / 100;
        return d < 1 ? 1 : d;
    }

    boolean lastCrit;

    /** Атака героя с наговором. */
    int heroAtk(int h) {
        int a = p.atk(h);
        return hbuff[h] > 0 ? a * (100 + Data.SK_POW[8]) / 100 : a;
    }

    /**
     * Удар героя h по врагу t силой pow со всеми связками: сонный удар, метка, связка.
     * Возвращает урон; приписки к сообщению - в ex.
     */
    private int heroHit(int h, int t, int pow, boolean pierce, boolean crit) {
        int d = damage(heroAtk(h), Data.EN_DEF[et[t]], pow, pierce, crit);
        if (esleep[t] > 0) {
            d = d * 3 / 2;
            esleep[t] = 0;
            ex.append(" Сонный удар!");
        }
        if (emark[t] > 0) {
            d = d * 5 / 4;
        }
        if (ehits[t] > 0) {
            d = d * 6 / 5;
            ex.append(" Связка!");
        }
        ehits[t]++;
        hitEnemy(t, d);
        return d;
    }

    private void hitEnemy(int i, int d) {
        ehp[i] = Math.max(0, ehp[i] - d);
        fxv[3 + i] = d;
        fxk[3 + i] = FX_DMG;
        if (ehp[i] == 0) {
            died(i);
        }
    }

    /** Враг повержен: вор отдаёт монеты, Огнёвка лопается огнём по всем героям. */
    private void died(int i) {
        esleep[i] = 0;
        emark[i] = 0;
        if (estole[i] > 0) {
            p.gold += estole[i];
            ex.append(" Монеты вернулись: ").append(estole[i]).append('.');
            estole[i] = 0;
        }
        if (Data.EN_SP[et[i]] == Data.SP_BURST) {
            int k = 0;
            for (int h = 0; h < 3; h++) {
                if (p.alive(h)) {
                    hitHero(h, damage(eatk(i), p.def(h), 60, false, false));
                    k++;
                }
            }
            if (k > 0) {
                ex.append(" Огнёвка лопается жаром!");
                if (anim == A_NONE || animSrc < 3) {
                    animSrc = 3 + i;
                }
                anim = A_BURST;
                animTgt = -1;
            }
        }
    }

    void hitHero(int h, int d) {
        if (hdef[h]) {
            d = Math.max(1, d / 2);
        }
        p.hp[h] = Math.max(0, p.hp[h] - d);
        fxv[h] = d;
        fxk[h] = FX_DMG;
        if (p.hp[h] == 0) {
            hsleep[h] = 0;
            hroot[h] = 0;
            hpois[h] = false;
            hbuff[h] = 0;
            if (h == 0) {
                guard = false; // павший не держит заслон
            }
        } else if (hsleep[h] > 0 && rand(2) == 0) {
            hsleep[h] = 0;
        }
    }

    private int retarget(int t) {
        return enemyAlive(t) ? t : firstEnemy();
    }

    private String fell(int i) {
        return ehp[i] == 0 && !efled[i] ? " " + ename[i] + (femEn(et[i]) ? " повержена." : " повержен.") : "";
    }

    /** Враг женского рода (для окончаний). */
    static boolean femEn(int t) {
        return t == 1 || t == 2 || t == Data.SHISHIGA || t == Data.OGNEVKA || t == Data.BOLSHUHA;
    }

    private boolean heroAct(int h) {
        if (!p.alive(h)) {
            return false;
        }
        if (hsleep[h] > 0) {
            msg = hn(h) + fem(h, " спит.", " спит.");
            return true;
        }
        if (hroot[h] > 0) {
            fxk[h] = FX_ROOT;
            msg = hn(h) + fem(h, " опутан корнями.", " опутана корнями.");
            return true;
        }
        int c = cmd[h];
        if (c == C_DEFEND) {
            msg = hn(h) + " в защите.";
            return true;
        }
        if (c == C_ATTACK) {
            int t = retarget(tgt[h]);
            int miss = 4 + Data.EN_AGI[et[t]] - p.agi(h);
            if (emark[t] == 0 && esleep[t] == 0 && rand(100) < Math.max(2, Math.min(20, miss))) {
                fxk[3 + t] = FX_MISS;
                setAnim(h, A_HIT, 3 + t);
                msg = hn(h) + fem(h, " промахнулся.", " промахнулась.");
                return true;
            }
            setAnim(h, h == 2 ? A_SHOT : A_HIT, 3 + t);
            int d = heroHit(h, t, 100, false, true);
            msg = hn(h) + (lastCrit ? ": меткий удар! " : " бьёт: ") + ename[t] + " -" + d + "." + fell(t);
            return true;
        }
        if (c == C_SKILL) {
            int s = arg[h];
            int kind = Data.SK_KIND[s];
            String head = hn(h) + ": " + Data.SK_NAME[s] + "!";
            if (kind == Data.SK_GUARD) {
                // дух списан в начале раунда
                fxk[0] = FX_GUARD;
                setAnim(0, A_GUARD, 0);
                msg = guard ? head + " Мирон прикрывает друзей." : hn(h) + ": заслон не вышел.";
                return true;
            }
            if (p.mp[h] < Data.SK_MP[s]) {
                msg = hn(h) + ": мало духа.";
                return true;
            }
            p.mp[h] -= Data.SK_MP[s];
            if (kind == Data.SK_HIT || kind == Data.SK_PIERCE) {
                int t = retarget(tgt[h]);
                setAnim(h, kind == Data.SK_PIERCE ? A_SHOT : A_SMASH, 3 + t);
                int d = heroHit(h, t, Data.SK_POW[s], kind == Data.SK_PIERCE, false);
                msg = head + " " + ename[t] + " -" + d + "." + fell(t);
            } else if (kind == Data.SK_MARK) {
                int t = retarget(tgt[h]);
                emark[t] = Data.SK_POW[s] + 1; // этот раунд не считается
                fxk[3 + t] = FX_MARK;
                setAnim(h, A_MARK, 3 + t);
                msg = head + " " + ename[t] + " открыт для удара.";
            } else if (kind == Data.SK_HIT_ALL) {
                setAnim(h, h == 2 ? A_RAIN : A_SWEEP, -1);
                int k = 0;
                for (int i = 0; i < n; i++) {
                    if (ehp[i] > 0) {
                        heroHitAll(h, i, Data.SK_POW[s]);
                        if (ehp[i] == 0) {
                            k++;
                        }
                    }
                }
                msg = head + (k > 0 ? " Повержено: " + k + "." : "");
            } else if (kind == Data.SK_SLEEP_ALL) {
                setAnim(h, A_SLEEP, -1);
                int k = 0;
                for (int i = 0; i < n; i++) {
                    if (ehp[i] > 0) {
                        int ch = et[i] == Data.BOSS ? 20 : Data.SK_POW[s];
                        if (rand(100) < ch) {
                            esleep[i] = 2 + rand(2);
                            fxk[3 + i] = FX_SLEEP;
                            k++;
                        } else {
                            fxk[3 + i] = FX_MISS;
                        }
                    }
                }
                msg = head + (k > 0 ? " Уснули: " + k + "." : " Никто не уснул.");
            } else if (kind == Data.SK_BUFF) {
                int t = tgt[h];
                if (!p.alive(t)) {
                    msg = head + " Но " + hn(t) + fem(t, " пал.", " пала.");
                    p.mp[h] += Data.SK_MP[s];
                    return true;
                }
                hbuff[t] = Data.BUFF_ROUNDS + 1;
                fxk[t] = FX_BUFF;
                setAnim(h, A_BUFF, t);
                msg = head + " " + hn(t) + ": сила +" + Data.SK_POW[s] + "%.";
            } else {
                int base = Data.SK_POW[s] + 4 * p.lv[h];
                if (kind == Data.SK_HEAL) {
                    int t = tgt[h];
                    if (!p.alive(t)) {
                        msg = head + " Но " + hn(t) + fem(t, " пал.", " пала.");
                        p.mp[h] += Data.SK_MP[s];
                        return true;
                    }
                    setAnim(h, A_HEAL, t);
                    heal(t, base);
                    msg = head + " " + hn(t) + " +" + fxv[t] + ".";
                } else {
                    setAnim(h, A_HEAL, -1);
                    for (int t = 0; t < 3; t++) {
                        if (p.alive(t)) {
                            heal(t, base);
                        }
                    }
                    msg = head + " Раны затянулись.";
                }
            }
            return true;
        }
        // предмет
        int it = arg[h], t = tgt[h];
        int v = p.use(it, t);
        if (v < 0) {
            msg = hn(h) + ": " + Data.IT_NAME[it] + " не помог.";
        } else {
            if (it == Data.IT_POTION) {
                hpois[t] = false;
            }
            fxv[t] = v;
            fxk[t] = it == Data.IT_HONEY ? FX_MP : FX_HEAL;
            setAnim(h, A_ITEM, t);
            msg = hn(h) + ": " + Data.IT_NAME[it] + ". " + hn(t) + " +" + v + ".";
        }
        return true;
    }

    /** Удар по всем: сонный удар и метка действуют, связка - нет. */
    private void heroHitAll(int h, int i, int pow) {
        int d = damage(heroAtk(h), Data.EN_DEF[et[i]], pow, false, false);
        if (esleep[i] > 0) {
            d = d * 3 / 2;
            esleep[i] = 0;
        }
        if (emark[i] > 0) {
            d = d * 5 / 4;
        }
        hitEnemy(i, d);
    }

    private void heal(int t, int v) {
        v = Math.min(v, p.maxHp(t) - p.hp[t]);
        p.hp[t] += v;
        hpois[t] = false;
        fxv[t] = v;
        fxk[t] = FX_HEAL;
    }

    /** Случайный живой герой; у Мирона двойной вес - он впереди. На «Былине» часто - самый раненый. */
    private int randomHero() {
        if (p.diff == 2 && rand(100) < 40) {
            return weakestRatio();
        }
        int w = 0;
        for (int h = 0; h < 3; h++) {
            if (p.alive(h)) {
                w += h == 0 ? 2 : 1;
            }
        }
        int r = rand(w);
        for (int h = 0; h < 3; h++) {
            if (p.alive(h)) {
                r -= h == 0 ? 2 : 1;
                if (r < 0) {
                    return h;
                }
            }
        }
        return 0;
    }

    private int weakestHero() {
        int best = -1;
        for (int h = 0; h < 3; h++) {
            if (p.alive(h) && (best < 0 || p.hp[h] < p.hp[best])) {
                best = h;
            }
        }
        return best;
    }

    private int weakestRatio() {
        int best = -1;
        for (int h = 0; h < 3; h++) {
            if (p.alive(h) && (best < 0 || p.hp[h] * p.maxHp(best) < p.hp[best] * p.maxHp(h))) {
                best = h;
            }
        }
        return best;
    }

    /** Заслон: одиночный удар по другу h достаётся Мирону. */
    private int cover(int h) {
        if (guard && h != 0 && p.alive(0) && hsleep[0] == 0) {
            ex.append(" Мирон закрыл собой ").append(h == 1 ? "Агнию." : "Ратко.");
            return 0;
        }
        return h;
    }

    /** Одиночный удар врага i по герою h силой pow (с заслоном: Мирону на четверть слабее). */
    private int enemyHit(int i, int h, int pow) {
        int t = cover(h);
        int d = damage(eatk(i), p.def(t), pow, false, false);
        if (t != h) {
            d = Math.max(1, d * 3 / 4);
        }
        hitHero(t, d);
        setAnim(3 + i, A_EHIT, t);
        return t;
    }

    private boolean enemyAct(int i) {
        if (ehp[i] <= 0) {
            return false;
        }
        String me = ename[i];
        if (esleep[i] > 0) {
            esleep[i]--;
            msg = me + (esleep[i] == 0 ? " просыпается." : " спит.");
            return true;
        }
        int t = et[i];
        int sp = Data.EN_SP[t];
        if (sp == Data.SP_BOSS) {
            return bossAct(i);
        }
        eturn[i]++;
        // вор с добычей удирает, если его не держит метка
        if (t == Data.SHISHIGA && eturn[i] >= Data.FLEE_TURN && estole[i] > 0 && emark[i] == 0) {
            efled[i] = true;
            ehp[i] = 0;
            fxk[3 + i] = FX_FLED;
            fxv[3 + i] = estole[i];
            msg = me + " удрала с монетами: " + estole[i] + "!";
            estole[i] = 0;
            return true;
        }
        boolean special = sp != Data.SP_NONE && sp != Data.SP_BURST && rand(100) < Data.EN_SPP[t];
        if (special && sp == Data.SP_ALL) {
            for (int h = 0; h < 3; h++) {
                if (p.alive(h)) {
                    hitHero(h, damage(eatk(i), p.def(h), 70, false, false));
                }
            }
            setAnim(3 + i, A_EALL, -1);
            msg = me + ": натиск на всех!";
            return true;
        }
        int h = randomHero();
        if (special && (sp == Data.SP_SLEEP || sp == Data.SP_ROOT)) {
            boolean root = sp == Data.SP_ROOT;
            setAnim(3 + i, A_EYE, h);
            if (p.charm == h) {
                fxk[h] = FX_MISS;
                msg = me + (root ? ": корни... " : " шепчет... ") + "Оберег хранит " + (h == 1 ? "Агнию." : h == 0 ? "Мирона." : "Ратко.");
            } else if (root && hroot[h] == 0) {
                hroot[h] = 2;
                fxk[h] = FX_ROOT;
                msg = me + ": корни опутали " + (h == 1 ? "Агнию." : h == 0 ? "Мирона." : "Ратко.");
            } else if (!root && hsleep[h] == 0 && rand(100) < 60) {
                hsleep[h] = 2 + rand(2);
                fxk[h] = FX_SLEEP;
                msg = me + " шепчет... " + hn(h) + fem(h, " уснул.", " уснула.");
            } else {
                fxk[h] = FX_MISS;
                msg = me + (root ? ": корни... мимо." : " шепчет... без толку.");
            }
            return true;
        }
        int miss = 4 + p.agi(h) - Data.EN_AGI[t];
        if (rand(100) < Math.max(2, Math.min(20, miss))) {
            fxk[h] = FX_MISS;
            setAnim(3 + i, A_EHIT, h);
            msg = me + (femEn(t) ? " промахнулась." : " промахнулся.");
            return true;
        }
        h = enemyHit(i, h, 100);
        StringBuffer sb = new StringBuffer(me);
        sb.append(" бьёт: ").append(hn(h)).append(" -").append(fxv[h]).append('.');
        if (special && sp == Data.SP_POISON && p.hp[h] > 0 && !hpois[h]) {
            hpois[h] = true;
            sb.append(" Яд!");
        } else if (special && sp == Data.SP_DRAIN) {
            int hv = fxv[h] / 2;
            ehp[i] = Math.min(emax[i], ehp[i] + hv);
            sb.append(" Пьёт кровь.");
        } else if (special && sp == Data.SP_STEAL && p.gold > 0) {
            int g = Math.min(p.gold, t == Data.BOLSHUHA ? 8 + rand(8) : 4 + rand(5));
            p.gold -= g;
            estole[i] += g;
            fxk[3 + i] = FX_STEAL;
            fxv[3 + i] = g;
            sb.append(" Утащено монет: ").append(g).append('.');
        }
        if (p.hp[h] == 0) {
            sb.append(' ').append(hn(h)).append(fem(h, " пал.", " пала."));
        }
        msg = sb.toString();
        return true;
    }

    /**
     * Лихо: каждый 4-й ход - дурной глаз (сон), на новом круге каждый 5-й - стужа (урон и минус дух),
     * раз за бой лечится, иначе дубина по всем или удар по слабому.
     */
    private boolean bossAct(int i) {
        bossTurn++;
        int atk = eatk(i);
        if (bossTurn % 4 == 3) {
            int k = 0;
            for (int h = 0; h < 3; h++) {
                if (p.alive(h) && hsleep[h] == 0 && p.charm != h && rand(100) < 40) {
                    hsleep[h] = 2;
                    fxk[h] = FX_SLEEP;
                    k++;
                }
            }
            setAnim(3 + i, A_EYE, -1);
            msg = "Лихо: дурной глаз!" + (k > 0 ? " Уснули: " + k + "." : " Устояли.");
        } else if (p.ngp > 0 && bossTurn % 5 == 4) {
            for (int h = 0; h < 3; h++) {
                if (p.alive(h)) {
                    hitHero(h, damage(atk, p.def(h), 55, false, false));
                    p.mp[h] = Math.max(0, p.mp[h] - 3);
                }
            }
            setAnim(3 + i, A_COLD, -1);
            msg = "Лихо: стужа! Дух стынет.";
        } else if (!bossHealed && ehp[i] * 100 < emax[i] * 35) {
            bossHealed = true;
            int hv = 90 * hpPct / 100;
            ehp[i] += hv;
            fxv[3 + i] = hv;
            fxk[3 + i] = FX_HEAL;
            msg = "Лихо глотает тьму и крепнет.";
        } else if (rand(100) < 35) {
            for (int h = 0; h < 3; h++) {
                if (p.alive(h)) {
                    hitHero(h, damage(atk, p.def(h), 72, false, false));
                }
            }
            setAnim(3 + i, A_EALL, -1);
            msg = "Лихо машет дубиной по всем!";
        } else {
            int h = weakestHero();
            int t = cover(h);
            int d = damage(atk, p.def(t), 112, false, false);
            if (t != h) {
                d = Math.max(1, d * 3 / 4);
            }
            hitHero(t, d);
            setAnim(3 + i, A_EHIT, t);
            msg = "Лихо бьёт: " + hn(t) + " -" + fxv[t] + "." + (p.hp[t] == 0 ? " " + hn(t) + fem(t, " пал.", " пала.") : "");
        }
        return true;
    }

    /** Конец раунда: яд жжёт героев, Пнище отращивает жизнь. */
    private boolean roundEnd() {
        StringBuffer sb = null;
        for (int h = 0; h < 3; h++) {
            if (hpois[h] && p.alive(h)) {
                int d = Math.max(1, p.maxHp(h) / 12);
                d = Math.min(d, p.hp[h] - 1);
                if (d > 0) {
                    p.hp[h] -= d;
                    fxv[h] = d;
                    fxk[h] = FX_POIS;
                    if (sb == null) {
                        sb = new StringBuffer("Яд жжёт:");
                    }
                    sb.append(' ').append(hn(h)).append(" -").append(d);
                }
            }
        }
        if (sb != null) {
            sb.append('.');
        }
        for (int i = 0; i < n; i++) {
            if (ehp[i] > 0 && et[i] == Data.PNISCHE && ehp[i] < emax[i]) {
                int hv = Math.min(emax[i] - ehp[i], Data.REGEN * hpPct / 100);
                ehp[i] += hv;
                fxv[3 + i] = hv;
                fxk[3 + i] = FX_HEAL;
                if (sb == null) {
                    sb = new StringBuffer();
                } else {
                    sb.append(' ');
                }
                sb.append(ename[i]).append(" пускает корни: +").append(hv).append('.');
            }
        }
        if (sb == null) {
            return false;
        }
        msg = sb.toString();
        return true;
    }

    private void clearStatus() {
        for (int h = 0; h < 3; h++) {
            hsleep[h] = 0;
            hroot[h] = 0;
            hbuff[h] = 0;
            hpois[h] = false;
            hdef[h] = false;
        }
        guard = false;
    }

    private void reward() {
        clearStatus();
        xpGain = 0;
        goldGain = 0;
        resN = 0;
        int fled = 0;
        for (int i = 0; i < n; i++) {
            if (efled[i]) {
                fled++;
                continue;
            }
            xpGain += Data.EN_XP[et[i]];
            goldGain += Data.EN_GOLD[et[i]];
        }
        xpGain = xpGain * gainPct / 100;
        goldGain = goldGain * gainPct / 100;
        goldGain += rand(goldGain / 4 + 1);
        p.gold += goldGain;
        res[resN++] = "Победа! Опыт +" + xpGain + ", монет +" + goldGain + "." + (fled > 0 ? " Удрало: " + fled + "." : "");
        for (int i = 0; i < n && resN < res.length - 3; i++) {
            int d = Data.EN_DROP[et[i]];
            if (!efled[i] && d >= 0 && rand(100) < Data.EN_DROPP[et[i]]) {
                p.items[d]++;
                res[resN++] = "Добыча: " + Data.IT_NAME[d] + ".";
            }
        }
        for (int h = 0; h < 3; h++) {
            if (!p.alive(h)) {
                continue;
            }
            int was = p.lv[h];
            if (p.addXp(h, xpGain) > 0 && resN < res.length) {
                StringBuffer sb = new StringBuffer(hn(h));
                sb.append(": уровень ").append(p.lv[h]).append('!');
                for (int s = 0; s < Data.SK_NAME.length; s++) {
                    if (Data.SK_HERO[s] == h && Data.SK_LV[s] > was && Data.SK_LV[s] <= p.lv[h]) {
                        sb.append(" Умение: ").append(Data.SK_NAME[s]).append('.');
                    }
                }
                res[resN++] = sb.toString();
            }
        }
    }
}
