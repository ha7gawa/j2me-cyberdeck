package games.luchina;

/**
 * Существа из коробок с плоской заливкой и простой анимацией по ключевым позам: каждая часть
 * (туловище, голова, руки, ноги, оружие, щит) поворачивается вокруг своего шарнира. Рамки частей -
 * матрицы 3x3 (2^14 = 1) в осях камеры, коробка - центр и три оси с полуразмерами.
 * Двуногие (ходок, пепельники, хозяева арен) и четвероногие (пёс, шмыга).
 */
final class Body {
    private Body() {
    }

    static final int ONE = 16384;

    // части двуногого
    static final int P_ROOT = 0, P_TORSO = 1, P_HEAD = 2, P_ARMR = 3, P_ARML = 4, P_LEGR = 5, P_LEGL = 6, P_WPN = 7,
        P_OFF = 8;
    /** Цвета: одежда, штаны/ноги, кожа/голова, оружие, отделка (капюшон, щит), свечение. */
    static final int C_CLOTH = 0, C_LEGS = 1, C_HEAD = 2, C_WPN = 3, C_TRIM = 4, C_GLOW = 5;

    /** Шарниры двуногого (u, в осях модели; ступни - 0, вперёд +z): родитель и смещение. */
    static final int[] JOINT_PARENT = {-1, P_ROOT, P_TORSO, P_TORSO, P_TORSO, P_ROOT, P_ROOT, P_ARMR, P_ARML};
    static final int[] JOINT = {
        0, 0, 0,        // корень
        0, 236, 0,      // бёдра
        0, 154, 0,      // шея
        60, 140, 0,     // правое плечо
        -60, 140, 0,    // левое плечо
        30, 236, 0,     // правое бедро
        -30, 236, 0,    // левое бедро
        0, -128, 4,     // кисть правой
        0, -100, 10,    // кисть левой (щит)
    };
    /** Коробки двуногого: часть, центр (x, y, z), полуразмеры, цвет. */
    static final int[] HUMAN = {
        P_TORSO, 0, 77, 0, 50, 77, 28, C_CLOTH,
        P_HEAD, 0, 30, 2, 27, 34, 27, C_HEAD,
        P_ARMR, 0, -58, 0, 18, 70, 18, C_TRIM,
        P_ARML, 0, -58, 0, 18, 70, 18, C_TRIM,
        P_LEGR, 0, -116, 0, 21, 118, 23, C_LEGS,
        P_LEGL, 0, -116, 0, 21, 118, 23, C_LEGS,
    };
    /** Свечение у пояса (лучина ходока, руда Хозяйки). */
    static final int[] GLOW = {P_TORSO, -36, 20, 26, 10, 12, 8, C_GLOW};
    /** Щит на левой руке. */
    static final int[] SHIELDBOX = {P_OFF, 0, -10, 30, 46, 56, 7, C_TRIM};
    /** Капюшон / шлем поверх головы (чуть больше головы, сдвинут назад). */
    static final int[] HOOD = {P_HEAD, 0, 42, -6, 30, 26, 26, C_TRIM};

    /** Оружие в кисти: коробки по длине вниз от кисти (в осях кисти; поворот оружия - отдельный угол). */
    static final int W_BLADE = 0, W_KNIFE = 1, W_SPEAR = 2, W_FLAIL = 3, W_AXE = 4, W_CLUB = 5, W_SLING = 6, W_BELL = 7,
        W_PICK = 8, W_NONE = 9;
    static final int[][] WBOX = {
        {0, -100, 0, 6, 96, 3, 0, 0, 2, 0, 16, 5},           // тесак: клинок + перекрестье
        {0, -50, 0, 5, 44, 3, 0, 0, 0, 0, 0, 0},              // засапожник
        {0, -230, 0, 5, 260, 5, 0, -480, 0, 9, 34, 4},        // рогатина: древко + наконечник
        {0, -60, 0, 5, 60, 5, 0, -150, 0, 22, 22, 22},        // кистень: рукоять + гиря
        {0, -90, 0, 5, 90, 5, 0, -160, 12, 4, 26, 22},        // топор
        {0, -120, 0, 12, 120, 12, 0, -220, 0, 22, 34, 22},    // дубина
        {0, -40, 0, 3, 40, 3, 0, 0, 0, 0, 0, 0},              // праща
        {0, -200, 0, 9, 210, 9, 0, -420, 0, 58, 46, 46},      // било Звонаря: древко + колокольная голова
        {0, -260, 0, 6, 300, 6, 0, -560, 0, 8, 60, 12},       // кирка-копьё Хозяйки
        {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
    };

    // ---------------- позы ----------------
    /** Углы позы (16 бит): туловище наклон, поворот; голова; правая рука вперёд, вбок; левая вперёд, вбок; ноги; оружие; всё тело наклон; присед (u). */
    static final int A_TP = 0, A_TY = 1, A_HP = 2, A_RP = 3, A_RR = 4, A_LP = 5, A_LR = 6, A_GR = 7, A_GL = 8, A_WP = 9,
        A_BP = 10, A_DROP = 11, NA = 12;

    private static final int D = Defs.DEG;
    // ключевые позы (градусы и u)
    static final int[] IDLE = {4, 0, 0, 14, 8, 10, -8, 0, 0, 70, 0, 0};
    static final int[] WALK_A = {8, 6, 0, -22, 8, 26, -8, 30, -30, 70, 0, 0};
    static final int[] WALK_B = {8, -6, 0, 26, 8, -22, -8, -30, 30, 70, 0, 0};
    static final int[] CUT_W = {-4, -30, 0, 165, 25, 20, -10, 10, -10, 30, 0, 0};
    static final int[] CUT_A = {22, 28, 0, 40, -5, 10, -12, -14, 18, 10, 0, 0};
    static final int[] THR_W = {-8, -34, 0, 70, 6, 40, -10, 12, -16, 90, 0, 0};
    static final int[] THR_A = {18, 20, 0, 92, 0, 60, -6, -10, 24, 90, 0, 0};
    static final int[] SLAM_W = {-14, 0, -6, 190, 8, 190, -8, 6, -6, 10, 0, 0};
    static final int[] SLAM_A = {34, 0, 10, 40, 4, 40, -4, -12, 20, 15, 0, -20};
    static final int[] SWP_W = {0, -65, 0, 90, 70, 30, -20, 10, -10, 85, 0, 0};
    static final int[] SWP_A = {12, 60, 0, 90, -40, 20, -10, -10, 14, 85, 0, 0};
    static final int[] STOMP_W = {-8, 0, 0, 60, 40, 60, -40, 70, 0, 70, 0, 0};
    static final int[] STOMP_A = {10, 0, 0, 40, 40, 40, -40, 0, 0, 70, 0, -30};
    static final int[] THROW_W = {-6, -30, 0, 200, 20, 40, -10, 10, -10, 0, 0, 0};
    static final int[] THROW_A = {16, 25, 0, 70, 10, 20, -10, -10, 16, 0, 0, 0};
    static final int[] BLOCK = {6, 12, 0, 80, -24, 60, -10, 8, -8, 155, 0, 0};
    static final int[] HIT = {-20, 8, -16, 30, 30, 20, -30, -8, 10, 40, 0, 0};
    static final int[] STAG = {-30, 0, -20, 50, 75, 50, -75, -14, 14, 10, 0, -10};
    static final int[] DEAD = {0, 0, 10, 160, 30, 160, -30, 0, 0, 40, -88, -200};
    static final int[] HEAL = {10, 0, 14, 14, 8, 150, -40, 0, 0, 70, 0, 0};
    static final int[] ROLL = {55, 0, 35, 110, -15, 110, 15, 110, 110, 30, 0, -80};
    static final int[] KNEEL = {30, 0, 30, 20, 30, 20, -30, 80, 30, 40, 0, -110};
    static final int[] FALL = {0, 0, -10, 150, 40, 150, -40, 20, -20, 40, 0, 0};
    static final int[] USE = {14, 0, 10, 80, 0, 10, -8, 0, 0, 40, 0, 0};
    static final int[] LEAP = {-20, 0, -10, 200, 10, 200, -10, 60, 60, 10, 0, 0};

    /** Поза = a + (b - a) * k / 256 (k - доля, 0..256; больше 256 - перелёт). */
    static void lerp(int[] a, int[] b, int k, int[] out) {
        for (int i = 0; i < NA - 1; i++) {
            out[i] = (a[i] + (b[i] - a[i]) * k / 256) * D;
        }
        out[A_DROP] = a[A_DROP] + (b[A_DROP] - a[A_DROP]) * k / 256;
    }

    /**
     * Поза с разной долей для тела (туловище, голова, ноги), рук и оружия: в замахе оружие идёт
     * первым, в ударе бёдра и плечи ведут руку, клинок догоняет последним (на шаг позже).
     */
    static void lerp3(int[] a, int[] b, int kb, int ka, int kw, int[] out) {
        for (int i = 0; i < NA - 1; i++) {
            int k = i == A_WP ? kw : i >= A_RP && i <= A_LR ? ka : kb;
            out[i] = (a[i] + (b[i] - a[i]) * k / 256) * D;
        }
        out[A_DROP] = a[A_DROP] + (b[A_DROP] - a[A_DROP]) * kb / 256;
    }

    /** Плавный разгон и торможение: 3k^2 - 2k^3 (k = 0..256). */
    static int ease(int k) {
        if (k <= 0) {
            return 0;
        }
        if (k >= 256) {
            return 256;
        }
        return (k * k * (768 - 2 * k)) >> 16;
    }

    /** Доля k*mul/256 по шагам t из n, не больше 256. */
    static int part(int t, int n, int mul) {
        int k = t * mul / (n > 0 ? n : 1);
        return k > 256 ? 256 : k;
    }

    /** Ключевые позы удара: замах и действие. */
    static int[] windPose(int kind) {
        switch (kind) {
            case Defs.K_THRUST:
                return THR_W;
            case Defs.K_SLAM:
            case Defs.K_WAVE:
                return SLAM_W;
            case Defs.K_STOMP:
                return STOMP_W;
            case Defs.K_PROJ:
                return THROW_W;
            case Defs.K_LEAP:
                return KNEEL;
            default:
                return CUT_W;
        }
    }

    static int[] actPose(int kind) {
        switch (kind) {
            case Defs.K_THRUST:
                return THR_A;
            case Defs.K_SLAM:
            case Defs.K_WAVE:
                return SLAM_A;
            case Defs.K_STOMP:
                return STOMP_A;
            case Defs.K_PROJ:
                return THROW_A;
            case Defs.K_LEAP:
                return LEAP;
            default:
                return CUT_A;
        }
    }

    /** Вид удара для позы: у ходока - по оружию и тяжести, у врага - по удару. */
    static int kindOf(Actor a) {
        int k = Defs.at(a.atk, Defs.KIND);
        if (a.atk == Defs.A_SWEEP || a.atk == Defs.B1_SWEEP || a.atk == Defs.B2_SWEEP) {
            return 100;     // мах вбок
        }
        return k;
    }

    /** Поза существа в этот шаг. */
    static void pose(Actor a, int tick, int[] out) {
        int t = a.t;
        switch (a.state) {
            case Actor.S_MOVE: {
                // шаг: фаза по пройденному пути, 1 цикл на 1.4 м
                int ph = (a.walk % 360) * 65536 / 360;
                int s = Mth.sin(ph);
                lerp(WALK_A, WALK_B, 128 + (s >> 9), out);
                out[A_DROP] = -Mth.abs(s) >> 13;
                return;
            }
            case Actor.S_WIND: {
                int kind = a.type == Defs.PLAYER ? kindOfPlayer(a) : kindOf(a);
                int[] w = kind == 100 ? SWP_W : windPose(kind);
                // замах: оружие в верхней точке к 3/4 замаха и «висит» там; тело - к концу
                lerp3(IDLE, w, ease(part(t, a.wind, 256)), ease(part(t, a.wind, 300)), ease(part(t, a.wind, 340)),
                    out);
                if (a.type != Defs.PLAYER && a.atk == Defs.B1_RING) {
                    // набат: било поднято и дрожит
                    out[A_RP] += (t & 2) != 0 ? 6 * D : -6 * D;
                }
                return;
            }
            case Actor.S_ACT: {
                int kind = a.type == Defs.PLAYER ? kindOfPlayer(a) : kindOf(a);
                int[] w = kind == 100 ? SWP_W : windPose(kind);
                int[] b = kind == 100 ? SWP_A : actPose(kind);
                if (kind == Defs.K_WAVE) {
                    // волна: удары билом о землю
                    lerp(w, b, (t & 4) != 0 ? 256 : 120, out);
                    return;
                }
                // удар: бёдра на шаг впереди руки, клинок на шаг позади (кнут)
                lerp3(w, b, part(t + 2, a.act, 256), part(t + 1, a.act, 256), part(t, a.act, 256), out);
                return;
            }
            case Actor.S_REC: {
                int kind = a.type == Defs.PLAYER ? kindOfPlayer(a) : kindOf(a);
                int[] w = kind == 100 ? SWP_W : windPose(kind);
                int[] b = kind == 100 ? SWP_A : actPose(kind);
                int third = a.rec / 3 + 1;
                if (t < third) {
                    // перелёт за точку удара и возврат (тяжёлое оружие перелетает дальше)
                    int over = Mth.sin(t * 32768 / third) * (a.heavy || a.type == Defs.BRUTE ? 70 : 40) >> 16;
                    lerp(w, b, 256 + over, out);
                } else {
                    lerp(b, IDLE, ease(part(t - third, a.rec - third, 256)), out);
                }
                return;
            }
            case Actor.S_ROLL: {
                // плавный кувырок 360 градусов без скачка: нырок -> оборот -> подъём
                if (t < 2) {
                    lerp(IDLE, ROLL, part(t, 2, 256), out);
                    out[A_BP] = t * 25 * D;
                } else if (t < 11) {
                    lerp(ROLL, ROLL, 0, out);
                    int ek = ease(part(t - 2, 9, 256));
                    out[A_BP] = (50 * D + (ek * (310 * D) >> 8)) & 0xFFFF;
                    int dip = Mth.sin((t - 2) * 32768 / 9) * 20 >> 16;
                    out[A_DROP] = ROLL[A_DROP] - dip;
                } else {
                    lerp(ROLL, IDLE, ease(part(t - 11, Defs.ROLL_T - 11, 256)), out);
                    out[A_BP] = 0;
                }
                return;
            }
            case Actor.S_HOP:
                lerp(IDLE, HIT, t < 5 ? t * 50 : 250 - (t - 5) * 50, out);
                return;
            case Actor.S_BLOCK:
                lerp(IDLE, BLOCK, t < 3 ? t * 85 : 256, out);
                return;
            case Actor.S_FLINCH:
                lerp(HIT, IDLE, t * 28 > 256 ? 256 : t * 28, out);
                return;
            case Actor.S_STAGGER:
            case Actor.S_OPEN:
                lerp(STAG, STAG, 0, out);
                out[A_TP] += Mth.sin(tick * 3000) >> 12;
                return;
            case Actor.S_VICTIM:
                lerp(STAG, KNEEL, t * 20 > 256 ? 256 : t * 20, out);
                return;
            case Actor.S_DEAD: {
                int k = a.deadT * 22;
                lerp(STAG, DEAD, k > 256 ? 256 : k, out);
                return;
            }
            case Actor.S_HEAL:
                lerp(IDLE, HEAL, t < 8 ? t * 32 : t > 24 ? 256 - (t - 24) * 40 : 256, out);
                return;
            case Actor.S_RIPOSTE:
                lerp(t < 10 ? THR_W : THR_A, t < 10 ? THR_A : IDLE, t < 10 ? t * 25 : (t - 10) * 13, out);
                return;
            case Actor.S_FALL:
                lerp(FALL, FALL, 0, out);
                return;
            case Actor.S_USE:
                lerp(IDLE, USE, t < 8 ? t * 32 : 256 - (t - 8) * 32, out);
                return;
            default: {
                lerp(IDLE, IDLE, 0, out);
                // дыхание
                out[A_TP] += Mth.sin(tick * 1600 + a.spawn * 9000) >> 13;
            }
        }
    }

    static int kindOfPlayer(Actor a) {
        int w = a.wpn;
        if (w == 2) {
            return Defs.K_THRUST;
        }
        if (a.heavy) {
            return w == 1 ? Defs.K_THRUST : Defs.K_SLAM;
        }
        return w == 3 ? 100 : Defs.K_SWING;
    }

    // ---------------- четвероногие ----------------
    /** Части четвероногого: корень, тело, голова, 4 ноги. */
    static final int Q_BODY = 1, Q_HEAD = 2;
    static final int[] QJOINT = {
        0, 0, 0,
        0, 150, 0,
        0, 170, 120,
        34, 130, 90, -34, 130, 90, 34, 130, -90, -34, 130, -90,
    };
    static final int[] QUAD = {
        Q_BODY, 0, 0, 0, 44, 40, 130, C_CLOTH,
        Q_HEAD, 0, 4, 44, 30, 28, 46, C_HEAD,
        3, 0, -66, 0, 13, 66, 13, C_LEGS,
        4, 0, -66, 0, 13, 66, 13, C_LEGS,
        5, 0, -66, 0, 13, 66, 13, C_LEGS,
        6, 0, -66, 0, 13, 66, 13, C_LEGS,
    };

    // ---------------- цвета по видам ----------------
    /** Цвета: одежда, ноги, голова, оружие, отделка, свечение. */
    static final int[][] COL = {
        {0xA4482A, 0x3E2E22, 0x7A3A28, 0xC8CCD6, 0x5E2A1C, 0xFFB848},     // ходок: охряный плащ, тёмные рукава/капюшон, лучина
        {0xB0ACA0, 0x5C544C, 0xD2CCC0, 0x866448, 0x746C66, 0x000000},     // пепельник: бледно-пепельный
        {0xA29E94, 0x524A42, 0xC6C0B2, 0x84807A, 0x825C36, 0x000000},     // щитник
        {0x949088, 0x4C443E, 0xC0BAAE, 0xA2865E, 0x625E58, 0x000000},     // копейщик
        {0xA49A8C, 0x5C5248, 0xCCC4B4, 0x645240, 0x726658, 0x000000},     // пращник
        {0x827468, 0x463A32, 0xA6988A, 0x644E38, 0x5E5044, 0x000000},     // бугай
        {0xA8A294, 0x7C766A, 0xC8C0B0, 0, 0, 0x000000},                   // шмыга
        {0x544232, 0x3A2C20, 0x68523C, 0, 0, 0x000000},                   // пёс
        {0x74608E, 0x423654, 0x423850, 0xC8A854, 0x56466E, 0xFF8840},     // Звонарь: лиловая ряса, бронзовое било
        {0x526E8C, 0x303E50, 0x647E9E, 0x94A6B8, 0x3C4E64, 0x68C8FF},     // Рудная Хозяйка
    };
    static final int[] WPN = {W_BLADE, W_BLADE, W_AXE, W_SPEAR, W_SLING, W_CLUB, W_NONE, W_NONE, W_BELL, W_PICK};
    static final boolean[] HOODED = {true, false, true, true, true, false, false, false, true, true};
    static final int[] PLAYER_WPN = {W_BLADE, W_KNIFE, W_SPEAR, W_FLAIL};
}
