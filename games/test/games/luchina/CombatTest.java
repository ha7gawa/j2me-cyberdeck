package games.luchina;

/**
 * Бой: правила выносливости, окно неуязвимости переката, устойчивость и оглушение, окна замаха
 * врагов (удар только в действии, предупреждение за 0.44 с), отвод и добивание, удар в спину,
 * блок и слом защиты, щит и тяжёлый удар, буфер нажатий, перекат из восстановления, стоп-кадр.
 */
public class CombatTest {
    /** Ходок один во дворе у вала (запад - стена): (4.4, 20) смотрит на восток. */
    static Sim lone() {
        Sim s = new Sim();
        SelfCheck.calm(s, -1);
        s.pl.x = 4 * 256 + 110;
        s.pl.z = 20 * 256 + 128;
        s.pl.y = 0;
        s.pl.hd = 16384;
        s.camYaw = 16384;
        s.snapCamera();
        return s;
    }

    /** Враг вида type в d (u) к востоку от ходока, смотрит на него, в бою. */
    static Actor foe(Sim s, int type, int d) {
        int k = SelfCheck.find(s, type);
        Actor e = s.en[k];
        e.set(Actor.S_IDLE);
        e.hp = e.hpMax = Defs.HP[type];
        e.poise = Defs.POISE[type];
        e.homeX = e.x = s.pl.x + d;
        e.homeZ = e.z = s.pl.z;
        e.y = 0;
        e.hd = e.homeHd = 49152;
        e.ai = Actor.AI_FIGHT;
        e.cool = 1000;     // сам не бьёт - удары задаёт тест
        e.deadT = 0;
        s.noAi = true;
        return e;
    }

    static int st(Sim s) {
        return s.pl.st16 >> 4;
    }

    public static void main(String[] a) {
        stamina();
        iframes();
        poise();
        telegraphs();
        deflect();
        backstab();
        guard();
        input();
        hitstop();
        T.done("CombatTest");
    }

    static void stamina() {
        Sim s = lone();
        int full = st(s);
        T.check("выносливость в начале - полная (90)", full == Defs.ST0, "" + full);
        T.press(s, Sim.K_ATK);
        T.check("лёгкий удар тесаком стоит 18", full - st(s) == 18, "" + (full - st(s)));
        int before = st(s);
        T.walk(s, 0, 8);
        T.check("во время удара выносливость не копится", st(s) == before, before + " -> " + st(s));
        T.walk(s, 0, 40);
        T.check("после удара и паузы 12 шагов копится снова", st(s) > before, before + " -> " + st(s));
        T.walk(s, 0, 100);
        T.check("копится до полной", st(s) == full);
        // скорость: от 0 до полной без действий
        s.pl.st16 = 0;
        s.pl.stWait = 0;
        int n = 0;
        while (st(s) < full && n < 500) {
            s.step(0, 0);
            n++;
        }
        T.check("с нуля до полной ~2.2 с (55 шагов)", n >= 50 && n <= 60, n + " шагов");
        // блок: в 5 раз медленнее
        s.pl.st16 = 0;
        s.step(Sim.K_BLOCK, Sim.K_BLOCK);
        int b0 = s.pl.st16;
        T.walk(s, Sim.K_BLOCK, 10);
        int gainBlock = s.pl.st16 - b0;
        s.step(0, 0);
        int f0 = s.pl.st16;
        T.walk(s, 0, 10);
        int gainFree = s.pl.st16 - f0;
        T.check("под блоком выносливость идёт в 5 раз медленнее", gainBlock * 5 <= gainFree + 10 && gainBlock > 0,
            gainBlock + " против " + gainFree);
        // перекат и тяжёлый
        T.walk(s, 0, 100);
        T.press(s, Sim.K_ROLL | Sim.K_UP);
        T.check("перекат стоит 20", full - st(s) == 20, "" + (full - st(s)));
        T.walk(s, 0, 100);
        T.press(s, Sim.K_HEAVY);
        T.check("тяжёлый (3) стоит 30", full - st(s) == 30, "" + (full - st(s)));
        T.check("тяжёлый: замах 17 шагов", s.pl.heavy && s.pl.wind == 17);
        // удержание 5 - тяжёлый
        T.walk(s, 0, 100);
        T.press(s, Sim.K_ATK);
        T.walk(s, Sim.K_ATK, 8);
        T.check("держать 5 дольше 0.28 с - удар становится тяжёлым", s.pl.heavy && full - st(s) == 30,
            "тяжёлый " + s.pl.heavy + ", цена " + (full - st(s)));
        T.walk(s, 0, 100);
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 2);
        T.check("короткое 5 - лёгкий", !s.pl.heavy && s.pl.wind == 9);
        // без выносливости не ударить и не перекатиться
        T.walk(s, 0, 100);
        s.pl.st16 = 0;
        s.pl.stWait = 10;
        T.press(s, Sim.K_ATK);
        T.check("без выносливости удара нет", s.pl.state != Actor.S_WIND);
        T.press(s, Sim.K_ROLL | Sim.K_UP);
        T.check("без выносливости переката нет", s.pl.state != Actor.S_ROLL);
        // выносливость может уйти в минус (последний удар доступен), но не ниже -20
        T.walk(s, 0, 200);
        for (int i = 0; i < 12; i++) {
            T.press(s, Sim.K_ATK);
            T.walk(s, 0, 25);
        }
        T.check("ниже -20 не уходит", s.pl.st16 >= -(20 << 4));
    }

    /** Перекат у стены (ходок не сдвигается): по какому шагу переката пришёлся удар. */
    static void iframes() {
        int dodgedFrom = 99, dodgedTo = -99;
        int hitCount = 0;
        for (int k = -4; k <= 16; k++) {
            Sim s = lone();
            s.pl.hd = 49152;      // смотрит на запад, в вал
            Actor e = foe(s, Defs.ASH, 300);
            s.startAtk(e, Defs.A_CUT);
            // удар (первый шаг действия) - на шаге wind + 1 после начала; перекат - за k шагов до
            int hitAt = e.wind + 1;
            int hp0 = s.pl.hp;
            for (int i = 0; i < hitAt + 6; i++) {
                int keys = i == hitAt - k ? Sim.K_ROLL | Sim.K_DOWN : 0;
                s.step(keys, keys);
            }
            boolean dodged = s.pl.hp == hp0;
            if (dodged) {
                dodgedFrom = Math.min(dodgedFrom, k);
                dodgedTo = Math.max(dodgedTo, k);
            } else {
                hitCount++;
            }
        }
        int win = dodgedTo - dodgedFrom + 1;
        T.check("перекат у стены: удар проходит мимо ровно 9 шагов окна (0.36 с)", win == Defs.ROLL_I1 - Defs.ROLL_I0 + 1,
            "окно " + dodgedFrom + ".." + dodgedTo + " шагов до удара, попаданий " + hitCount);
        Actor p = new Actor(Defs.PLAYER);
        p.set(Actor.S_ROLL);
        int n = 0;
        for (int t = 0; t < Defs.ROLL_T; t++) {
            p.t = t;
            n += p.iframes() ? 1 : 0;
        }
        T.check("неуязвимость - шаги 1..9 переката из 15", n == 9 && !iAt(p, 0) && iAt(p, 1) && iAt(p, 9) && !iAt(p, 10));
        p.set(Actor.S_HOP);
        n = 0;
        for (int t = 0; t < Defs.HOP_T; t++) {
            p.t = t;
            n += p.iframes() ? 1 : 0;
        }
        T.check("отскок назад: 4 шага неуязвимости", n == 4);
        // перекат уводит из-под удара и в открытом поле: длина 3+ м
        Sim s = lone();
        s.pl.x = 12 * 256;
        int x0 = s.pl.x;
        T.press(s, Sim.K_ROLL | Sim.K_UP);
        T.walk(s, 0, Defs.ROLL_T);
        T.check("перекат: ~3.3 м за 0.6 с", s.pl.x - x0 > 760 && s.pl.x - x0 < 900, (s.pl.x - x0) / 256.0 + " м");
    }

    static boolean iAt(Actor p, int t) {
        p.t = t;
        return p.iframes();
    }

    static void poise() {
        // пепельник: устойчивость 25, тесак 14 за удар - второй удар оглушает
        Sim s = lone();
        Actor e = foe(s, Defs.ASH, 250);
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 30);
        T.check("первый удар: пепельник вздрогнул, не оглушён", e.hp == 60 - 22 && e.poise == 25 - 14,
            "hp " + e.hp + ", устойчивость " + e.poise);
        T.press(s, Sim.K_ATK);
        int stag = 0;
        for (int i = 0; i < 20; i++) {
            s.step(0, 0);
            if (e.state == Actor.S_STAGGER) {
                stag++;
            }
        }
        T.check("второй удар ломает устойчивость - оглушение", stag > 0 && e.poise == 25, "шагов оглушения " + stag);
        // бугай: на замахе лёгкие удары не сбивают (держит удар), устойчивость 90
        s = lone();
        e = foe(s, Defs.BRUTE, 330);
        s.startAtk(e, Defs.A_SLAM);
        e.wind = 200;       // долгий замах, чтобы успеть ударить
        int hits = 0;
        boolean kept = true;
        for (int i = 0; i < 6; i++) {
            T.press(s, Sim.K_ATK);
            T.walk(s, 0, 24);
            hits++;
            kept &= e.state == Actor.S_WIND;
        }
        T.check("бугай: 6 лёгких ударов в замахе - не сбит (броня)", kept, "состояние " + e.state);
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 12);
        T.check("бугай: седьмой удар ломает устойчивость 90 - оглушён", e.state == Actor.S_STAGGER,
            "состояние " + e.state + ", устойчивость " + e.poise);
        // устойчивость восстанавливается через 3 с
        s = lone();
        e = foe(s, Defs.BRUTE, 330);
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 30);
        int p1 = e.poise;
        T.walk(s, 0, 80);
        T.check("устойчивость возвращается через 3 с без ударов", p1 < 90 && e.poise == 90, p1 + " -> " + e.poise);
        // ходок вздрагивает от удара, но тяжёлый удар в действии держит
        s = lone();
        e = foe(s, Defs.ASH, 250);
        s.startAtk(e, Defs.A_CUT);
        T.walk(s, 0, e.wind + 2);
        T.check("ходок под ударом вздрагивает", s.pl.state == Actor.S_FLINCH && s.pl.hp == 120 - 22,
            "hp " + s.pl.hp);
        s = lone();
        e = foe(s, Defs.BRUTE, 330);
        T.press(s, Sim.K_HEAVY);
        T.walk(s, 0, 16);
        s.startAtk(e, Defs.A_SWEEP);
        e.wind = 1;
        T.walk(s, 0, 2);
        T.check("тяжёлый удар в действии не прерывается", s.pl.heavy && (s.pl.state == Actor.S_ACT
            || s.pl.state == Actor.S_REC) && s.pl.hp < 120, "состояние " + s.pl.state + " hp " + s.pl.hp);
    }

    /** Каждый удар каждого врага: урон только в действии, замах не короче 0.32 с, предупреждение. */
    static void telegraphs() {
        int[] types = {Defs.ASH, Defs.SHIELD, Defs.SPEAR, Defs.BRUTE, Defs.CRAWL, Defs.DOG, Defs.BELLMAN, Defs.MISTRESS};
        boolean allOk = true;
        StringBuffer sb = new StringBuffer();
        int minWind = 99, minRec = 99, minWarn = 99;
        for (int ti = 0; ti < types.length; ti++) {
            int ty = types[ti];
            int[] atks = Defs.ATKS[ty];
            for (int ai = 0; ai < atks.length; ai++) {
                int atk = atks[ai];
                int kind = Defs.at(atk, Defs.KIND);
                if (kind == Defs.K_PROJ) {
                    continue;
                }
                Sim s = lone();
                s.pl.x = 12 * 256;
                Actor e = foe(s, ty, Defs.RAD[ty] + 150);
                if (kind == Defs.K_WAVE) {
                    e.x = s.pl.x + 600;
                }
                s.startAtk(e, atk);
                int w = e.wind;
                int hurtAt = -1, cueAt = -1;
                for (int i = 1; i <= w + e.act + 4; i++) {
                    int hp = s.pl.hp;
                    s.step(0, 0);
                    if (e.cue > 0 && cueAt < 0) {
                        cueAt = i;
                    }
                    if (s.pl.hp < hp && hurtAt < 0) {
                        hurtAt = i;
                    }
                }
                boolean ok = hurtAt > w && cueAt > 0 && cueAt <= w;
                minWind = Math.min(minWind, w);
                minRec = Math.min(minRec, Defs.at(atk, Defs.REC));
                if (cueAt > 0 && hurtAt > 0) {
                    minWarn = Math.min(minWarn, hurtAt - cueAt);
                }
                if (!ok) {
                    allOk = false;
                    sb.append(Defs.NAME[ty]).append('#').append(atk).append(" замах ").append(w).append(" удар на ")
                        .append(hurtAt).append(" знак на ").append(cueAt).append("; ");
                }
            }
        }
        T.check("удары врагов: урон только после замаха, предупреждение до удара", allOk, sb.toString());
        T.check("самый короткий замах врага >= 8 шагов (0.32 с)", minWind >= 8, minWind + " шагов");
        T.check("восстановление после удара (окно для ответа) >= 12 шагов", minRec >= 12, minRec + " шагов");
        T.check("предупреждение за 8+ шагов до урона (у долгих замахов - 11+)", minWarn >= 8, minWarn + " шагов");
    }

    static void deflect() {
        // отвод: # за k шагов до удара
        int okFrom = 99, okTo = -1;
        for (int k = 1; k <= 12; k++) {
            Sim s = lone();
            s.pl.x = 12 * 256;
            Actor e = foe(s, Defs.ASH, 250);
            s.startAtk(e, Defs.A_CUT);
            int hitAt = e.wind + 1;
            for (int i = 0; i < hitAt + 4; i++) {
                boolean down = i >= hitAt - k;
                s.step(down ? Sim.K_BLOCK : 0, i == hitAt - k ? Sim.K_BLOCK : 0);
            }
            if (s.parried == 1) {
                okFrom = Math.min(okFrom, k);
                okTo = Math.max(okTo, k);
            }
        }
        T.check("отвод: # за 1..8 шагов (до 0.32 с) до удара открывает пепельника", okFrom == 1 && okTo == 8,
            okFrom + ".." + okTo);
        // поздний блок: обычный - малый урон и трата выносливости
        Sim s = lone();
        s.pl.x = 12 * 256;
        Actor e = foe(s, Defs.ASH, 250);
        s.startAtk(e, Defs.A_CUT);
        int hitAt = e.wind + 1;
        for (int i = 0; i < hitAt + 4; i++) {
            s.step(i >= hitAt - 11 ? Sim.K_BLOCK : 0, i == hitAt - 11 ? Sim.K_BLOCK : 0);
        }
        T.check("блок поднят рано: удар принят, урон 20% (4), выносливость -27.5", s.blocked == 1 && s.pl.hp == 116
            && s.pl.st16 == 90 * 16 - 22 * Defs.BLOCK_ST16, "hp " + s.pl.hp + " выносл. " + st(s));
        // добивание после отбива
        s = lone();
        s.pl.x = 12 * 256;
        e = foe(s, Defs.ASH, 250);
        s.startAtk(e, Defs.A_CUT);
        hitAt = e.wind + 1;
        for (int i = 0; i < hitAt + 2; i++) {
            s.step(i >= hitAt - 3 ? Sim.K_BLOCK : 0, i == hitAt - 3 ? Sim.K_BLOCK : 0);
        }
        T.check("отбитый пепельник открыт", e.state == Actor.S_OPEN && s.hint == Sim.H_PARRY);
        s.step(0, 0);
        s.step(0, 0);
        T.check("подсказка «5 - добить»", s.crit == 1);
        T.press(s, Sim.K_ATK);
        T.check("5 - добивание, ходок неуязвим", s.pl.state == Actor.S_RIPOSTE && s.pl.iframes());
        T.walk(s, 0, 15);
        T.check("добивание тесаком x3 убивает пепельника (66 > 60)", !e.alive() && s.ripostes == 1, "hp " + e.hp);
        // хозяин арены не открывается, но отвод бьёт по его устойчивости
        s = lone();
        s.pl.x = 12 * 256;
        e = foe(s, Defs.BELLMAN, 330);
        s.startAtk(e, Defs.B1_SWEEP);
        hitAt = e.wind + 1;
        int p0 = e.poise;
        for (int i = 0; i < hitAt + 4; i++) {
            s.step(i >= hitAt - 2 ? Sim.K_BLOCK : 0, i == hitAt - 2 ? Sim.K_BLOCK : 0);
        }
        T.check("отвод удара Звонаря: без урона, его устойчивость -25", s.deflects == 1 && s.pl.hp == 120
            && e.poise == p0 - Defs.DEFLECT_POISE && e.state != Actor.S_OPEN, "hp " + s.pl.hp + ", уст. " + e.poise);
        // красный удар блоком не держится
        s = lone();
        s.pl.x = 12 * 256;
        e = foe(s, Defs.BRUTE, 330);
        s.startAtk(e, Defs.A_SLAM);
        hitAt = e.wind + 1;
        for (int i = 0; i < hitAt + 5; i++) {
            s.step(i >= hitAt - 2 ? Sim.K_BLOCK : 0, i == hitAt - 2 ? Sim.K_BLOCK : 0);
        }
        T.check("красный замах (удар по месту): блок и отвод не спасают", s.pl.hp == 120 - 48, "hp " + s.pl.hp);
    }

    static void backstab() {
        Sim s = lone();
        s.pl.x = 12 * 256;
        Actor e = foe(s, Defs.ASH, 250);
        e.ai = Actor.AI_IDLE;
        e.hd = 16384;          // смотрит от ходока (на восток)
        s.pl.hd = 16384;
        s.step(0, 0);
        s.step(0, 0);
        T.check("за спиной спокойного врага - подсказка «5 - в спину»", s.crit == 2);
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 15);
        T.check("удар в спину x3: пепельник повержен", !e.alive() && s.backstabs == 1);
        // спереди - обычный удар
        s = lone();
        s.pl.x = 12 * 256;
        e = foe(s, Defs.ASH, 250);
        e.ai = Actor.AI_IDLE;
        s.step(0, 0);
        s.step(0, 0);
        T.check("спереди удара в спину нет", s.crit == 0);
        // засапожник: x5
        s = lone();
        s.pl.x = 12 * 256;
        s.weapons = 3;
        s.weapon = 1;
        e = foe(s, Defs.SPEAR, 250);
        e.ai = Actor.AI_IDLE;
        e.hd = 16384;
        s.step(0, 0);
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 15);
        T.check("засапожник в спину x5 (70 урона)", e.hp == 70 - 70 || !e.alive(), "hp " + e.hp);
    }

    static void guard() {
        // слом защиты: мало выносливости, сильный удар в блок
        Sim s = lone();
        s.pl.x = 12 * 256;
        Actor e = foe(s, Defs.BRUTE, 330);
        s.startAtk(e, Defs.A_SWEEP);
        int hitAt = e.wind + 1;
        for (int i = 0; i < hitAt + 3; i++) {
            if (i == hitAt - 2) {
                s.pl.st16 = 30 << 4;
            }
            s.step(i >= hitAt - 12 ? Sim.K_BLOCK : 0, i == hitAt - 12 ? Sim.K_BLOCK : 0);
        }
        T.check("блок без выносливости ломается: ходок шатается, урон половина", s.pl.state == Actor.S_STAGGER
            && s.pl.hp == 120 - 19 && s.hint == Sim.H_GBREAK, "состояние " + s.pl.state + " hp " + s.pl.hp);
        // щит: лёгкий отскакивает, тяжёлый ломает стойку
        s = lone();
        s.pl.x = 12 * 256;
        e = foe(s, Defs.SHIELD, 260);
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 14);
        T.check("лёгкий удар в щит: отскок, урона нет", e.hp == 85 && s.pl.state != Actor.S_ACT, "hp " + e.hp);
        T.walk(s, 0, 40);
        T.press(s, Sim.K_HEAVY);
        T.walk(s, 0, 22);
        T.check("тяжёлый удар ломает стойку щитника (оглушён, половина урона)", e.state == Actor.S_STAGGER
            && e.hp == 85 - 20, "состояние " + e.state + " hp " + e.hp);
    }

    static void input() {
        // буфер: 5 во время восстановления - следующий удар сам
        Sim s = lone();
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 16);
        T.check("идёт восстановление", s.pl.state == Actor.S_REC);
        T.press(s, Sim.K_ATK);
        int n = 0;
        while (s.pl.state != Actor.S_WIND && n < 20) {
            s.step(0, 0);
            n++;
        }
        T.check("нажатие в восстановлении не теряется (буфер 0.32 с)", s.pl.state == Actor.S_WIND, n + " шагов");
        // перекат прерывает вторую половину восстановления
        s = lone();
        s.pl.x = 12 * 256;
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 9 + 3 + 6);
        T.press(s, Sim.K_ROLL | Sim.K_UP);
        T.check("перекат из второй половины восстановления - сразу", s.pl.state == Actor.S_ROLL);
        s = lone();
        s.pl.x = 12 * 256;
        T.press(s, Sim.K_ATK);
        T.walk(s, 0, 9 + 3 + 1);
        T.press(s, Sim.K_ROLL | Sim.K_UP);
        T.check("из первой половины - только в буфер", s.pl.state == Actor.S_REC);
        // живица: 30 шагов, лечит на 16-м
        s = lone();
        s.pl.hp = 30;
        T.press(s, Sim.K_HEAL);
        T.walk(s, 0, 14);
        T.check("живица ещё не подействовала", s.pl.hp == 30 && s.flasks == 2);
        T.walk(s, 0, 3);
        T.check("живица: +45% здоровья", s.pl.hp == 30 + 54, "hp " + s.pl.hp);
        // захват цели и смена
        s = lone();
        s.pl.x = 12 * 256;
        Actor e1 = foe(s, Defs.ASH, 500);
        Actor e2 = foe(s, Defs.SPEAR, 500);
        e2.z += 400;
        T.press(s, Sim.K_LOCK);
        int l1 = s.lock;
        T.press(s, Sim.K_LOCK);
        int l2 = s.lock;
        T.press(s, Sim.K_LOCK);
        T.check("* - захват, ещё * - другая цель, ещё - снова первая", l1 >= 0 && l2 >= 0 && l1 != l2 && s.lock == l1,
            l1 + " " + l2 + " " + s.lock);
        T.walk(s, 0, 20);
        int want = Mth.angle(s.en[s.lock].x - s.pl.x, s.en[s.lock].z - s.pl.z);
        T.check("в захвате камера смотрит на цель", Mth.abs(Mth.dang(want, s.camYaw)) < 6 * Defs.DEG);
        e1.hp = 1;
        T.check("цели две", e1.alive() && e2.alive());
    }

    static void hitstop() {
        Sim s = lone();
        s.pl.x = 12 * 256;
        Actor e = foe(s, Defs.ASH, 250);
        T.press(s, Sim.K_ATK);
        int n = 0;
        while (s.stop == 0 && n < 20) {
            s.step(0, 0);
            n++;
        }
        T.check("попадание ходока - стоп-кадр 2 шага (0.08 с)", s.stop == Defs.STOP_L && s.stopV == e);
        int et = e.t, pt = s.pl.t;
        s.step(0, 0);
        T.check("в стоп-кадре мир стоит", e.t == et && s.pl.t == pt);
        s.step(0, 0);
        s.step(0, 0);
        T.check("после стоп-кадра идёт дальше", s.pl.t > pt);
    }
}
