package games.luchina;

/**
 * Существо: ходок или враг. Только данные и мелкие помощники - правила в Sim.
 * Позиция в u (1/256 м), курс - 16 бит на оборот.
 */
final class Actor {
    // состояния
    static final int S_IDLE = 0, S_MOVE = 1, S_WIND = 2, S_ACT = 3, S_REC = 4, S_ROLL = 5, S_HOP = 6, S_BLOCK = 7,
        S_FLINCH = 8, S_STAGGER = 9, S_OPEN = 10, S_DEAD = 11, S_HEAL = 12, S_RIPOSTE = 13, S_VICTIM = 14,
        S_FALL = 15, S_USE = 16;
    // поведение врага
    static final int AI_IDLE = 0, AI_FIGHT = 1, AI_RETURN = 2;

    int type;
    int x, z, y, vy;
    /** Курс тела и куда смотрит (поворот к цели). */
    int hd;
    int hp, hpMax;
    /** Выносливость в 16-х и пауза до восстановления (только ходок). */
    int st16, stMax16, stWait;
    /** Устойчивость и шаги до её восстановления. */
    int poise, poiseWait;
    int state, t;
    /** Удар: номер (у врага - в Defs.ATK, у ходока - оружие), тяжёлый ли, длительности фаз. */
    int atk;
    boolean heavy;
    int wind, act, rec;
    /** Номер удара для «уже попал» (каждый удар бьёт цель один раз). */
    int swing;
    int hitBy;
    /** Вспышка от попадания (шаги), сломана ли защита щитом. */
    int flash;
    // враг
    int ai, cool, strafe, phase, combo;
    int homeX, homeZ, homeHd;
    int seeWait;
    /** Номер в списке появления (для «убит» и хозяев арен). */
    int spawn;
    /** Куда прыгает / цель удара по месту (u). */
    int aimX, aimZ;
    /** Сколько шагов мёртв (для анимации и исчезновения). */
    int deadT;
    /** Шаг анимации ходьбы (растёт с пройденным путём). */
    int walk;
    /** Высота, с которой начал падать. */
    int fallFrom;
    /** Оружие в руке (у ходока - номер оружия, для позы удара). */
    int wpn;
    /** Предупреждение об ударе: шагов вспышки (за 0.44 с до удара). */
    int cue;
    /** Сколько ударов начал (хозяйка прыгает каждым четвёртым). */
    int count;
    /** Прошлая нарисованная поза (для короткой склейки переходов) и есть ли она. */
    final int[] last = new int[Body.NA];
    boolean hasLast;
    int lastState;
    int lastTick = -1, lastT, lastCurState;

    Actor(int type) {
        this.type = type;
    }

    boolean alive() {
        return state != S_DEAD;
    }

    /** Неуязвим (перекат, отскок, добивание). */
    boolean iframes() {
        if (state == S_ROLL) {
            return t >= Defs.ROLL_I0 && t <= Defs.ROLL_I1;
        }
        if (state == S_HOP) {
            return t >= Defs.HOP_I0 && t <= Defs.HOP_I1;
        }
        return state == S_RIPOSTE;
    }

    /** Занят: нельзя начать новое действие. */
    boolean busy() {
        return state != S_IDLE && state != S_MOVE && state != S_BLOCK;
    }

    void set(int s) {
        state = s;
        t = 0;
    }

    int stamina() {
        return st16 >> 4;
    }

    /** Вперёд по курсу (16.16). */
    int fx() {
        return Mth.sin(hd);
    }

    int fz() {
        return Mth.cos(hd);
    }

    /** Состояние для отпечатка. */
    void dump(int[] o, int k) {
        o[k] = type;
        o[k + 1] = x;
        o[k + 2] = z;
        o[k + 3] = y;
        o[k + 4] = hd;
        o[k + 5] = hp;
        o[k + 6] = st16;
        o[k + 7] = poise;
        o[k + 8] = state;
        o[k + 9] = t;
        o[k + 10] = atk;
        o[k + 11] = phase;
    }

    static final int DUMP = 12;
}
