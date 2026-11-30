package games.luchina;

/**
 * Всё, что поверх 3D: полосы здоровья и выносливости, живица, искры, метка захвата, вспышка
 * замаха, полоса хозяина арены, подсказки; панели меню, экран гибели, справка. Рисует прямо в
 * массив кадра через Txt (в бою - только из кэша надписей).
 */
final class Ui {
    static final int W = Rend.W, H = Rend.H;
    static final int C_TEXT = 0xE8E0D0, C_DIM = 0x9A9284, C_SEL = 0xFFB848, C_BAD = 0xE05040, C_GOOD = 0x80D070,
        C_PANEL = 0x16120E, C_EDGE = 0x6A5034, C_SPARK = 0xFFC860;

    final Txt t;
    final Rend r;
    /** Здоровье «тенью» (жёлтая полоса потерянного догоняет). */
    private int ghost = -1;

    Ui(Txt t, Rend r) {
        this.t = t;
        this.r = r;
    }

    /** Заготовить надписи боя (чтобы в бою не было drawString). */
    void warm() {
        for (int i = 1; i < Sim.PROMPT.length; i++) {
            t.warm(Sim.PROMPT[i], Txt.SMALL);
        }
        for (int i = 1; i < Sim.HINT.length; i++) {
            t.warm(Sim.HINT[i], Txt.BOLD);
        }
        for (int i = 1; i < World.REGION.length; i++) {
            t.warm(World.REGION[i], Txt.BOLD);
        }
        t.warm(Defs.NAME[Defs.BELLMAN], Txt.SMALL);
        t.warm(Defs.NAME[Defs.MISTRESS], Txt.SMALL);
        t.warm("5 - добить", Txt.BOLD);
        t.warm("5 - в спину", Txt.BOLD);
        String[] m = {"Звонарь бьёт в набат!", "Хозяйка сыплет рудой!", "Живица кончилась", "Не до отдыха: рядом враг",
            "Звонарь", "Рудная Хозяйка", "Кузня", "Штольня", "Стражи Кузни", "Прорыв! Вперёд!", "Вторая искра!",
            "Волна 2/2", "Волна 2/3", "Волна 3/3", "З.", "В."};
        for (int i = 0; i < m.length; i++) {
            t.warm(m[i], Txt.BOLD);
        }
        t.warm("З.", Txt.SMALL);
        t.warm("В.", Txt.SMALL);
        t.warm("Стражи Кузни", Txt.SMALL);
        for (int i = 1; i < Sim.TMOD_NAME.length; i++) {
            t.warm(Sim.TMOD_NAME[i] + Defs.NAME[Defs.BELLMAN], Txt.SMALL);
            t.warm(Sim.TMOD_NAME[i] + Defs.NAME[Defs.MISTRESS], Txt.SMALL);
            t.warm(Sim.TMOD_DUAL[i] + "Стражи", Txt.SMALL);
            t.warm(Sim.TMOD_DUAL[i] + "Стражи", Txt.BOLD);
        }
    }

    // ================= бой =================

    private int lastRegion;
    private int regionT;

    void hud(Sim s) {
        Actor p = s.pl;
        // здоровье
        int hw = 36 + p.hpMax / 4;
        if (hw > 104) {
            hw = 104;
        }
        if (ghost < p.hp || ghost > p.hpMax) {
            ghost = p.hp;
        } else if (ghost > p.hp) {
            ghost -= 1 + (ghost - p.hp) / 12;
        }
        bar(3, 3, hw, 5, p.hp, ghost, p.hpMax, 0xC42A1C, 0xE8B040);
        // выносливость
        int sm = s.stMax();
        int sw = 26 + sm / 3;
        if (sw > 92) {
            sw = 92;
        }
        int st = p.st16 >> 4;
        bar(3, 10, sw, 3, st < 0 ? 0 : st, 0, sm, st < 0 ? 0x7A2A20 : 0x46B050, 0);
        // искры или зал/волна Башни: справа вверху
        if (s.tower) {
            int nw = t.num(s.towerFloor, W - 4, 3, C_SEL, 2);
            t.plain("З.", Txt.SMALL, W - 6 - nw, 2, C_DIM, 2);
            int aw = t.num(s.towerAlive, W - 4, 12, C_BAD, 2);
            if (s.towerWaves > 1) {
                int vw = t.num(s.towerWaves, W - 10 - aw, 12, C_DIM, 2);
                t.fill(W - 12 - aw - vw, 15, 2, 1, C_DIM);
                t.num(s.towerWave, W - 14 - aw - vw, 12, C_TEXT, 2);
            }
            compass(s);
        } else {
            int nw = t.num(s.sparks, W - 4, 3, C_SPARK, 2);
            spark(W - 10 - nw, 6, (s.tick & 4) != 0 ? 0xFFE090 : 0xFF9A30);
        }
        // живица: слева внизу
        flask(4, H - 13);
        t.num(s.flasks, 13, H - 10, s.flasks > 0 ? 0xF0C060 : C_DIM, 0);
        // метка захвата цели и мини-полоса здоровья обычного врага
        if (s.lock >= 0) {
            Actor e = s.en[s.lock];
            int hgt = 300 * Defs.SCALE[e.type] >> 4;
            if (r.project(e.x, e.y + hgt, e.z)) {
                boolean wind = e.state == Actor.S_WIND;
                diamond(r.psx, r.psy, wind ? ((s.tick & 2) != 0 ? 0xFF4030 : 0xFFB040) : 0xF0F0F0);
            }
            if ((Defs.PROPS[e.type] & Defs.BOSS) == 0 && e.hp < e.hpMax) {
                int top = 460 * Defs.SCALE[e.type] >> 4;
                if (r.project(e.x, e.y + top, e.z)) {
                    int bx = r.psx - 12, by = r.psy - 6;
                    if (bx >= 2 && bx + 24 < W - 2 && by >= 16 && by < H - 18) {
                        bar(bx, by, 24, 2, e.hp, 0, e.hpMax, 0xC83020, 0);
                    }
                }
            }
        }
        // вспышка за 0.44 с до удара: звёздочка над головой
        for (int i = 0; i < s.nen; i++) {
            Actor e = s.en[i];
            if (e.cue > 0 && e.alive()) {
                int hgt = 520 * Defs.SCALE[e.type] >> 4;
                if (r.project(e.x, e.y + hgt, e.z)) {
                    star(r.psx, r.psy, (Defs.at(e.atk, Defs.FLAGS) & Defs.RED) != 0 ? 0xFF5030 : 0xFFFFFF);
                }
            }
        }
        // хозяин арены (сдвинут правее значка живицы, чтобы не перекрывать счётчик)
        Actor b = s.bossActor();
        if (b != null && b.alive()) {
            int bw = 98;
            int x = 25;
            String bn = (s.tower && s.towerMod > 0 ? Sim.TMOD_NAME[s.towerMod] : "") + Defs.NAME[b.type];
            t.text(bn, Txt.SMALL, x, H - 22, C_TEXT, 0);
            bar(x, H - 9, bw, 4, b.hp, 0, b.hpMax, 0xA02818, 0);
        } else if (s.tower && s.towerDualHp() > 0) {
            int bw = 98;
            int x = 25;
            String bn = (s.towerMod > 0 ? Sim.TMOD_DUAL[s.towerMod] : "") + "Стражи";
            t.text(bn, Txt.SMALL, x, H - 22, C_TEXT, 0);
            bar(x, H - 9, bw, 4, s.towerDualHp(), 0, s.towerDualHpMax(), 0xB8341C, 0);
        }
        // область: название при входе
        if (s.region != lastRegion && s.region != 0) {
            lastRegion = s.region;
            regionT = 60;
        }
        int midY = 22;
        if (regionT > 0) {
            regionT--;
            t.text(World.REGION[lastRegion], Txt.BOLD, W / 2, midY, 0xD8C8A0, 1);
            midY += 14;
        }
        if (s.msgT > 0 && s.msg != null) {
            t.text(s.msg, Txt.BOLD, W / 2, midY, C_TEXT, 1);
        }
        if (s.hintT > 0 && s.hint > 0) {
            int c = s.hint == Sim.H_GBREAK ? C_BAD : s.hint == Sim.H_DODGE ? 0xA8C8E8 : C_SEL;
            t.text(Sim.HINT[s.hint], Txt.BOLD, W / 2, 96, c, 1);
        }
        if (s.crit != 0) {
            t.text(s.crit == 1 ? "5 - добить" : "5 - в спину", Txt.BOLD, W / 2, 110, 0xFFE070, 1);
        } else if (s.prompt != Sim.P_NONE) {
            String pr = Sim.PROMPT[s.prompt];
            int w = t.width(pr, Txt.SMALL);
            t.shade(W / 2 - w / 2 - 3, 122, w + 6, t.lineH(Txt.SMALL) + 2, false);
            t.plain(pr, Txt.SMALL, W / 2, 123, 0xF0D8A0, 1);
        }
    }

    /** Полоса: рамка, «тень» потерянного, значение. */
    void bar(int x, int y, int w, int h, int v, int gv, int max, int col, int gcol) {
        t.fill(x - 1, y - 1, w + 2, h + 2, 0x0A0806);
        t.fill(x, y, w, h, 0x2A201A);
        if (max <= 0) {
            return;
        }
        if (gv > v && gcol != 0) {
            t.fill(x, y, w * gv / max, h, gcol);
        }
        int f = w * (v < 0 ? 0 : v) / max;
        t.fill(x, y, f, h, col);
        if (h > 3) {
            t.fill(x, y, f, 1, Mth.shade(col, 330));
        }
    }

    private void spark(int x, int y, int c) {
        t.fill(x - 1, y, 3, 1, c);
        t.fill(x, y - 1, 1, 3, c);
        t.fill(x, y, 1, 1, 0xFFFFFF);
    }

    private void flask(int x, int y) {
        t.fill(x + 2, y, 3, 2, 0x6A4A2A);
        t.fill(x + 1, y + 2, 5, 1, 0x0A0806);
        t.fill(x, y + 3, 7, 6, 0x0A0806);
        t.fill(x + 1, y + 3, 5, 5, 0xD89030);
        t.fill(x + 2, y + 4, 1, 2, 0xFFE0A0);
    }

    private void diamond(int cx, int cy, int c) {
        for (int k = 0; k <= 4; k++) {
            plot(cx - 4 + k, cy - k, c);
            plot(cx - 4 + k, cy + k, c);
            plot(cx + 4 - k, cy - k, c);
            plot(cx + 4 - k, cy + k, c);
        }
        plot(cx, cy, c);
    }

    private void star(int cx, int cy, int c) {
        for (int k = -3; k <= 3; k++) {
            plot(cx + k, cy, c);
            plot(cx, cy + k, c);
        }
        plot(cx - 1, cy - 1, c);
        plot(cx + 1, cy + 1, c);
        plot(cx - 1, cy + 1, c);
        plot(cx + 1, cy - 1, c);
    }

    private void plot(int x, int y, int c) {
        if (x >= 0 && y >= 0 && x < W && y < H) {
            t.fb[y * W + x] = c;
        }
    }

    /** Компас-стрелка в Башне: указывает на ближайшего живого врага, если он сбоку/сзади или в соседней зоне. */
    private void compass(Sim s) {
        Actor p = s.pl;
        Actor best = null;
        int bestD = Integer.MAX_VALUE;
        for (int i = 0; i < s.nen; i++) {
            Actor e = s.en[i];
            if (!e.alive()) {
                continue;
            }
            int d = Mth.abs(e.x - p.x) + Mth.abs(e.z - p.z);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        if (best == null) {
            return;
        }
        int da = Mth.dang(Mth.angle(best.x - p.x, best.z - p.z), s.camYaw);
        int col = (s.tick & 8) != 0 ? C_SEL : C_BAD;
        int cy = H / 2;
        if (da > 135 * Defs.DEG || da < -135 * Defs.DEG) {
            // за спиной - стрелка вниз по центру
            int cx = W / 2, by = H - 15;
            for (int k = 0; k < 4; k++) {
                t.fill(cx - 3 + k, by + k, 7 - k * 2, 1, col);
            }
        } else if (da < -32 * Defs.DEG) {
            // слева
            for (int k = 0; k < 4; k++) {
                t.fill(3 + k, cy - k, 1, 1 + k * 2, col);
            }
        } else if (da > 32 * Defs.DEG) {
            // справа
            for (int k = 0; k < 4; k++) {
                t.fill(W - 4 - k, cy - k, 1, 1 + k * 2, col);
            }
        } else if (bestD > 7 * 256) {
            // далеко впереди (другая комната) - метка вверх
            int cx = W / 2;
            for (int k = 0; k < 4; k++) {
                t.fill(cx - k, 15 + k, 1 + k * 2, 1, col);
            }
        }
    }

    // ================= панели =================

    /** Прямоугольник последней панели (для частичного вывода на экран). */
    int px, py, pw, ph;

    /** Панель внизу экрана (у светца: огонь виден над меню). */
    boolean low;

    /** Панель-список: заголовок, пункты, выбранный, подпись внизу (может быть null). */
    void panel(String title, String[] items, int n, int sel, String foot) {
        int lh = t.lineH(Txt.SMALL) + 1;
        int h = 18 + n * lh + (foot != null ? lh + 4 : 2);
        int w = 116;
        int x = (W - w) / 2, y = low ? H - h - 3 : (H - h) / 2;
        box(x, y, w, h);
        t.plain(title, Txt.BOLD, W / 2, y + 3, 0xF0C070, 1);
        int yy = y + 17;
        for (int i = 0; i < n; i++) {
            if (i == sel) {
                t.fill(x + 3, yy - 1, w - 6, lh, 0x4A3018);
                t.fill(x + 3, yy - 1, 2, lh, C_SEL);
            }
            t.plain(items[i], Txt.SMALL, x + 9, yy, i == sel ? 0xFFF0D0 : C_TEXT, 0);
            yy += lh;
        }
        if (foot != null) {
            t.plain(foot, Txt.SMALL, W / 2, yy + 3, C_DIM, 1);
        }
    }

    void box(int x, int y, int w, int h) {
        t.fill(x, y, w, h, C_PANEL);
        t.frame(x, y, w, h, C_EDGE);
        t.fill(x + 1, y + 1, w - 2, 1, 0x2A2018);
        px = x;
        py = y;
        pw = w;
        ph = h;
    }

    /** Строки текста на панели во весь экран (справка, состояние). */
    void page(String title, String[] lines, int foot1, String foot) {
        t.fill(0, 0, W, H, 0x0E0B08);
        t.fill(0, 0, W, 15, 0x2A1E12);
        t.plain(title, Txt.BOLD, W / 2, 2, 0xF0C070, 1);
        int lh = t.lineH(Txt.SMALL);
        int y = 18;
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i];
            int c = C_TEXT;
            if (s.length() > 0 && s.charAt(0) == '>') {
                s = s.substring(1);
                c = 0xF0C878;
            }
            // по словам в ширину экрана (шрифт телефона уже, чем на ПК, - считаем по нему)
            while (s.length() > 0 && y < H - 2 * lh) {
                String part = s;
                if (t.fontWidth(s, Txt.SMALL) > W - 6) {
                    int cut = s.length();
                    while (cut > 1 && t.fontWidth(s.substring(0, cut), Txt.SMALL) > W - 6) {
                        int sp = s.lastIndexOf(' ', cut - 1);
                        cut = sp > 0 ? sp : cut - 1;
                    }
                    part = s.substring(0, cut);
                }
                t.plain(part, Txt.SMALL, 3, y, c, 0);
                y += lh;
                s = s.substring(part.length()).trim();
                if (s.length() > 0) {
                    s = "  " + s;
                }
            }
        }
        if (foot != null) {
            t.plain(foot, Txt.SMALL, W / 2, H - lh - 1, C_DIM, 1);
        }
        px = 0;
        py = 0;
        pw = W;
        ph = H;
    }

    // ================= гибель и титул =================

    /** Кадр становится пеплом: серо-бурый и темнее. */
    void ash() {
        int[] f = t.fb;
        for (int i = 0; i < f.length; i++) {
            int c = f[i];
            int g = (((c >> 16) & 0xFF) + ((c >> 7) & 0x1FE) + (c & 0xFF)) >> 3;
            f[i] = (g * 9 >> 3) << 16 | g << 8 | (g * 6 >> 3);
        }
    }

    /** Экран гибели: погасшая лучина с дымком и где остались искры (или итог Башни). */
    void death(Sim s, int k, int towerBest) {
        ash();
        int cx = W / 2, top = 46;
        // лучина: щепка, кончик гаснет, дым вьётся вверх
        t.fill(cx - 1, top, 2, 34, 0x8A6A44);
        t.fill(cx - 1, top + 30, 2, 4, 0x4A3A28);
        int ember = k < 12 ? 0xFF8030 : k < 24 ? 0x902818 : 0x3A2A22;
        t.fill(cx - 1, top - 2, 2, 3, ember);
        for (int i = 0; i < 9; i++) {
            int yy = top - 5 - i * 3 - (k % 3);
            int xx = cx + ((Mth.sin((i * 9000 + k * 2000) & 0xFFFF) * 3) >> 16);
            int g = 0x80 - i * 10;
            if (yy > 2) {
                t.fill(xx, yy, 1 + (i > 4 ? 1 : 0), 2, g << 16 | g << 8 | g);
            }
        }
        t.text("Лучина погасла", Txt.BIG, cx, 88, 0xE8C898, 1);
        int y = 112;
        if (s.tower) {
            t.text("Башня: зал " + s.towerFloor + " (убито " + s.towerKills + ")", Txt.SMALL, cx, y, C_SEL, 1);
            t.text("Рекорд: зал " + Math.max(towerBest, s.towerFloor), Txt.SMALL, cx, y + 11, C_SPARK, 1);
            t.text("5 - снова, прав. - меню", Txt.SMALL, cx, H - 14, C_TEXT, 1);
        } else {
            if (s.dropOn) {
                t.text("Искры (" + s.dropAmt + ") остались", Txt.SMALL, cx, y, C_SPARK, 1);
                t.text("там, где ты пал", Txt.SMALL, cx, y + 11, C_SPARK, 1);
            } else {
                t.text("Искр с собой не было", Txt.SMALL, cx, y, C_DIM, 1);
            }
            t.text("5 - зажечь у светца", Txt.SMALL, cx, H - 14, C_TEXT, 1);
        }
    }
}
