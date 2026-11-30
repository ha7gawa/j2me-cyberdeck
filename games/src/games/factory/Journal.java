package games.factory;

import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Экраны «Цеха» поверх карты: Журнал (Цели, Заказы, Рынок, Наука, Колония), выбор новой карты и
 * перелёт. Всё рисуется в картинку-кэш FactoryGame.scr и только когда что-то изменилось (клавиша):
 * мир в это время стоит, так что в кадре - один drawImage, а drawString - лишь при перерисовке.
 */
final class Journal {
    static final int T_GOALS = 0, T_ORDERS = 1, T_MARKET = 2, T_TECH = 3, T_COLONY = 4, NT = 5;
    static final String[] TABS = {"Цели и склад", "Заказы", "Рынок", "Наука", "Колония"};
    static final int TL = Graphics.TOP | Graphics.LEFT, TR = Graphics.TOP | Graphics.RIGHT,
        TC = Graphics.TOP | Graphics.HCENTER;
    /** Цвета мини-карты по местности. */
    static final int[] MINI = {0x3E6030, 0x9CAAC4, 0xD07838, 0x18181C, 0xB0A898, 0x6E6A62, 0x24548E};
    /** Продаём и покупаем по стольку штук. */
    static final int LOT = 10;

    final FactoryGame g;
    int tab;
    final int[] sel = new int[NT];
    /** Строка, с которой показан список (прокрутка); для Целей - постранично. */
    int top;
    // выбор новой карты
    int mapSel;
    boolean mapInfo;
    private Image mini;
    private int miniFor = -1;
    private long miniSeed;
    // перелёт
    int[] offers = new int[0];
    int fsel;
    // строки текстовых вкладок и какие строки можно выбрать
    private final Vector lines = new Vector();
    private final int[] pick = new int[8];
    private int npick;

    Journal(FactoryGame g) {
        this.g = g;
    }

    void open(int t) {
        tab = t;
        top = 0;
    }

    // ================= клавиши =================

    /** Клавиша в Журнале. */
    void key(int k, int act) {
        World w = g.w;
        if (act == Canvas.LEFT || act == Canvas.RIGHT) {
            tab = (tab + (act == Canvas.LEFT ? NT - 1 : 1)) % NT;
            top = 0;
            return;
        }
        if (k == -7 || k == -6 || k == Canvas.KEY_STAR || k == Canvas.KEY_POUND) {
            g.screen = FactoryGame.S_PLAY;
            return;
        }
        int n = count();
        if (tab == T_GOALS) {
            if (act == Canvas.UP) {
                top = Math.max(0, top - (rows() - 1));
            } else if (act == Canvas.DOWN) {
                top = Math.min(Math.max(0, lines.size() - rows()), top + rows() - 1);
            } else if (act == Canvas.FIRE) {
                g.screen = FactoryGame.S_PLAY;
            }
            return;
        }
        if (act == Canvas.UP && n > 0) {
            sel[tab] = (sel[tab] + n - 1) % n;
            return;
        }
        if (act == Canvas.DOWN && n > 0) {
            sel[tab] = (sel[tab] + 1) % n;
            return;
        }
        int s = n > 0 ? Math.min(sel[tab], n - 1) : -1;
        Trade tr = w.trade;
        switch (tab) {
            case T_ORDERS:
                if (s < 0) {
                    return;
                }
                if (s < tr.na) {
                    if (k == Canvas.KEY_NUM9) {
                        tr.fail(s);
                        g.say("Заказ брошен");
                    }
                } else if (act == Canvas.FIRE) {
                    if (tr.accept(s - tr.na)) {
                        g.say("Заказ принят");
                        sel[tab] = tr.na - 1;
                    } else {
                        g.say("Два заказа - больше нельзя");
                    }
                }
                return;
            case T_MARKET: {
                int item = s + 1;
                if (act == Canvas.FIRE) {
                    int got = tr.sell(item, LOT);
                    g.say(got > 0 ? "Продано: +" + got + "м" : "На складе пусто");
                } else if (k == Canvas.KEY_NUM0) {
                    int got = tr.buy(item, LOT);
                    g.say(got > 0 ? "Куплено " + got + " " + World.ISHORT[item]
                        : item == World.I_MOTOR ? "Моторы не продают" : "Не хватает денег");
                }
                return;
            }
            case T_TECH:
                if (act == Canvas.FIRE) {
                    if (Tech.closed(w.tech, s)) {
                        g.say("Этот путь закрыт");
                    } else if ((w.tech & (1 << s)) != 0) {
                        g.say("Уже изучено");
                    } else if (!Tech.can(w.tech, s)) {
                        g.say("Сначала ступень выше");
                    } else if (tr.research(s)) {
                        g.say("Изучено: " + Tech.NAME[s]);
                    } else {
                        g.say("Не хватает денег");
                    }
                }
                return;
            case T_COLONY:
                if (act != Canvas.FIRE || s < 0) {
                    return;
                }
                if (s == 0) {
                    if (w.canFly()) {
                        openFlight();
                    } else {
                        g.say("Нужно: все цели и репутация " + Trade.FLY_REP);
                    }
                } else {
                    Blueprint b = g.meta.lib[s - 1];
                    if (b != null) {
                        g.takeBlueprint(b);
                    }
                }
                return;
            default:
                return;
        }
    }

    /** Сколько пунктов можно выбрать на вкладке. */
    int count() {
        World w = g.w;
        switch (tab) {
            case T_ORDERS:
                return w.trade.na + w.trade.no;
            case T_MARKET:
                return World.NI - 1;
            case T_TECH:
                return Tech.NT;
            case T_COLONY:
                return 1 + g.meta.libSlots();
            default:
                return 0;
        }
    }

    private int rows() {
        return (g.sh - y0() - g.fh - 2) / g.fh;
    }

    private int y0() {
        return g.fh + 6;
    }

    void openFlight() {
        offers = g.meta.offers(g.w);
        fsel = 0;
        g.screen = FactoryGame.S_FLIGHT;
    }

    /** Пунктов перелёта: улучшения и (если есть чертёж в руке) чертёж. */
    int flightCount() {
        return offers.length + (g.clip != null ? 1 : 0);
    }

    void flightKey(int k, int act) {
        int n = flightCount();
        if (act == Canvas.UP) {
            fsel = (fsel + n - 1) % n;
        } else if (act == Canvas.DOWN) {
            fsel = (fsel + 1) % n;
        } else if (act == Canvas.FIRE) {
            g.fly(fsel < offers.length ? offers[fsel] : -1);
        } else if (k == -7 || k == -6) {
            g.screen = FactoryGame.S_JOURNAL;
        }
    }

    void mapKey(int k, int act) {
        if (act == Canvas.LEFT || act == Canvas.UP) {
            mapSel = (mapSel + Colony.NC - 1) % Colony.NC;
        } else if (act == Canvas.RIGHT || act == Canvas.DOWN) {
            mapSel = (mapSel + 1) % Colony.NC;
        } else if (k == Canvas.KEY_NUM0) {
            mapInfo = !mapInfo;
        } else if (act == Canvas.FIRE) {
            g.startColony(mapSel);
        } else if (k == -7 || k == -6) {
            g.leaveMapChoice();
        }
    }

    // ================= рисование =================

    /** Полный экран текущего режима (Журнал, выбор карты, перелёт) - в картинку-кэш. */
    void paint(Graphics gr) {
        gr.setColor(FactoryGame.C_BAR);
        gr.fillRect(0, 0, g.sw, g.sh);
        if (g.screen == FactoryGame.S_NEWMAP) {
            paintMap(gr);
        } else if (g.screen == FactoryGame.S_FLIGHT) {
            paintFlight(gr);
        } else {
            header(gr, TABS[tab], true);
            switch (tab) {
                case T_GOALS:
                    goalLines();
                    paintLines(gr, -1);
                    footer(gr, "4 6 - вкладки");
                    break;
                case T_ORDERS:
                    paintOrders(gr);
                    break;
                case T_MARKET:
                    paintMarket(gr);
                    break;
                case T_TECH:
                    paintTech(gr);
                    break;
                default:
                    colonyLines();
                    paintLines(gr, pick[Math.min(sel[tab], npick - 1)]);
                    footer(gr, sel[tab] == 0 ? (g.w.canFly() ? "5 - улететь" : "Перелёт ещё рано")
                        : "5 - взять чертёж");
                    break;
            }
        }
    }

    /** Шапка: название, стрелки вкладок, точки, деньги справа. */
    private void header(Graphics gr, String title, boolean tabs) {
        int sw = g.sw, fh = g.fh;
        gr.setColor(0x2A3440);
        gr.fillRect(0, 0, sw, fh + 3);
        int x = 4;
        if (tabs) {
            arrow(gr, 4, fh / 2 + 1, 3);
            x = 9;
        }
        gr.setFont(g.fb);
        gr.setColor(FactoryGame.C_ACC);
        gr.drawString(title, x, 1, TL);
        int tw = g.fb.stringWidth(title);
        if (tabs) {
            arrow(gr, x + tw + 4, fh / 2 + 1, 1);
            for (int k = 0; k < NT; k++) {
                gr.setColor(k == tab ? FactoryGame.C_ACC : 0x4A5462);
                gr.fillRect(sw / 2 - NT * 3 + k * 6, fh + 1, 4, 1);
            }
        }
        if (g.w != null && g.screen != FactoryGame.S_NEWMAP) {
            gr.setFont(g.f);
            gr.setColor(FactoryGame.C_GOOD);
            gr.drawString(g.w.trade.money + "м", sw - 2, 1, TR);
        }
        gr.setFont(g.f);
    }

    private void footer(Graphics gr, String s) {
        int y = g.sh - g.fh - 1;
        gr.setColor(0x2A3440);
        gr.fillRect(0, y - 1, g.sw, g.fh + 2);
        gr.setFont(g.f);
        gr.setColor(FactoryGame.C_DIM);
        gr.drawString(s, 3, y, TL);
    }

    private static void arrow(Graphics gr, int x, int y, int d) {
        gr.setColor(FactoryGame.C_ACC);
        if (d == 3) {
            gr.fillTriangle(x - 2, y, x + 1, y - 3, x + 1, y + 3);
        } else {
            gr.fillTriangle(x + 2, y, x - 1, y - 3, x - 1, y + 3);
        }
    }

    /** Строка списка; первый символ: '#' заголовок, 1 белый, 2 тусклый, 3 зелёный, 4 красный. */
    private void paintLines(Graphics gr, int selLine) {
        int fh = g.fh, y0 = y0(), page = rows();
        if (selLine >= 0) {
            if (selLine < top + 1) {
                top = Math.max(0, selLine - 1);
            } else if (selLine >= top + page - 1) {
                top = Math.min(selLine - page + 2, Math.max(0, lines.size() - page));
            }
        }
        top = Math.max(0, Math.min(top, Math.max(0, lines.size() - page)));
        int y = y0;
        for (int k = top; k < lines.size() && k < top + page; k++) {
            String s = (String) lines.elementAt(k);
            if (k == selLine) {
                gr.setColor(0x3A4A60);
                gr.fillRect(1, y - 1, g.sw - 6, fh + 1);
            }
            line(gr, s, 4, y);
            y += fh;
        }
        if (lines.size() > page) {
            int th = page * fh;
            int bh = Math.max(6, th * page / lines.size());
            int by = y0 + (th - bh) * top / Math.max(1, lines.size() - page);
            gr.setColor(0x2A3440);
            gr.fillRect(g.sw - 3, y0, 2, th);
            gr.setColor(FactoryGame.C_EDGE);
            gr.fillRect(g.sw - 3, by, 2, bh);
        }
    }

    private void line(Graphics gr, String s, int x, int y) {
        int col = FactoryGame.C_TEXT, from = 0;
        if (s.length() > 0) {
            char c0 = s.charAt(0);
            if (c0 == '#') {
                gr.setFont(g.fb);
                gr.setColor(FactoryGame.C_ACC);
                gr.drawSubstring(s, 1, s.length() - 1, x, y, TL);
                gr.setFont(g.f);
                return;
            }
            if (c0 < ' ') {
                col = c0 == 1 ? 0xFFFFFF : c0 == 2 ? FactoryGame.C_DIM : c0 == 3 ? FactoryGame.C_GOOD
                    : FactoryGame.C_BAD;
                from = 1;
            }
        }
        gr.setColor(col);
        gr.drawSubstring(s, from, s.length() - from, x, y, TL);
    }

    // ---------- Цели ----------

    void goalLines() {
        World w = g.w;
        Vector v = lines;
        v.removeAllElements();
        v.addElement("#Цели " + Math.min(w.lvl, World.NG) + " из " + World.NG);
        for (int gl = 0; gl < World.NG; gl++) {
            String n = (gl + 1) + ". " + World.GNAME[gl];
            if (gl < w.lvl) {
                v.addElement("\u0003" + n + " - есть");
            } else if (gl == w.lvl) {
                v.addElement("\u0001" + n);
                int[] req = World.GOAL[gl];
                for (int j = 0; j < 2; j++) {
                    if (req[j * 2] != 0) {
                        v.addElement("   " + World.INAME[req[j * 2]] + ": " + w.gp[j] + "/" + w.goalNeed(gl, j));
                    }
                }
                g.wrapInto("\u0002   Награда: " + World.GOPEN[gl], v, g.sw - 10);
            } else {
                v.addElement("\u0002" + n);
            }
        }
        v.addElement("#Склад Базы");
        boolean any = false;
        for (int k = 1; k < World.NI; k++) {
            if (w.stock[k] > 0) {
                v.addElement(World.INAME[k] + ": " + w.stock[k]);
                any = true;
            }
        }
        if (!any) {
            v.addElement("\u0002пусто");
        }
        v.addElement("#Цены");
        for (int t = 0; t < FactoryGame.TOOLS.length; t++) {
            int b = FactoryGame.TOOLS[t];
            v.addElement((w.unlocked(b) ? "" : "\u0002") + World.BNAME[b] + ": " + FactoryGame.cost(w, b));
        }
    }

    // ---------- Заказы ----------

    private void paintOrders(Graphics gr) {
        World w = g.w;
        Trade tr = w.trade;
        int fh = g.fh, sw = g.sw;
        int y = y0();
        gr.setColor(FactoryGame.C_DIM);
        gr.drawString("Репутация " + tr.rep + " · сделано " + tr.done, 3, y, TL);
        y += fh + 1;
        int n = tr.na + tr.no;
        int s = n > 0 ? Math.min(sel[tab], n - 1) : -1;
        int rh = fh + 3;
        int bottom = g.sh - fh * 2 - 4;
        // прокрутка: выбранная строка видна (строк немного, считаем просто)
        int first = 0;
        int fit = Math.max(1, (bottom - y - fh) / rh);
        if (s >= fit) {
            first = s - fit + 1;
        }
        StringBuffer sb = new StringBuffer();
        for (int j = first; j < n; j++) {
            boolean act = j < tr.na;
            if (j == 0 && act || j == tr.na) {
                if (y + fh > bottom) {
                    break;
                }
                gr.setColor(FactoryGame.C_EDGE);
                gr.drawString(act ? "Действуют " + tr.na + "/" + Trade.MA : "Предлагают", 3, y, TL);
                y += fh;
            }
            if (y + rh > bottom + 2) {
                break;
            }
            int q = act ? j : j - tr.na;
            int item = act ? tr.ai[q] : tr.oi[q];
            if (j == s) {
                gr.setColor(0x3A4A60);
                gr.fillRect(1, y - 1, sw - 2, rh);
            }
            gr.drawImage(Art.item[item], 3, y + (fh - 6) / 2, TL);
            sb.setLength(0);
            sb.append(World.ISHORT[item]).append(' ');
            if (act) {
                sb.append(tr.ag[q]).append('/');
            }
            sb.append(act ? tr.an[q] : tr.on[q]);
            gr.setColor(j == s ? 0xFFFFFF : FactoryGame.C_TEXT);
            gr.drawString(sb.toString(), 12, y, TL);
            int left = act ? tr.ae[q] - w.tick : tr.ot[q];
            String tm = time(left);
            gr.setColor(act && left < 60 * World.TPS ? FactoryGame.C_BAD : FactoryGame.C_DIM);
            gr.drawString(tm, sw * 3 / 4 - 4, y, TR);
            gr.setColor(FactoryGame.C_GOOD);
            gr.drawString("+" + (act ? tr.ap[q] : tr.op[q]), sw - 3, y, TR);
            if (act) {
                gr.setColor(0x101418);
                gr.fillRect(12, y + fh, sw - 16, 2);
                gr.setColor(FactoryGame.C_ACC);
                gr.fillRect(12, y + fh, (sw - 16) * tr.ag[q] / Math.max(1, tr.an[q]), 2);
            }
            y += rh;
        }
        if (n == 0) {
            gr.setColor(FactoryGame.C_DIM);
            gr.drawString("Заказов пока нет", 3, y, TL);
        }
        // подробно о выбранном
        int dy = g.sh - fh * 2 - 2;
        gr.setColor(FactoryGame.C_PANEL);
        gr.fillRect(0, dy - 1, sw, fh + 1);
        if (s >= 0) {
            boolean act = s < tr.na;
            int q = act ? s : s - tr.na;
            int item = act ? tr.ai[q] : tr.oi[q];
            gr.setColor(FactoryGame.C_TEXT);
            gr.drawString(World.INAME[item] + ", реп. +" + (act ? tr.arp[q] : tr.orp[q]
                * (w.has(Tech.TRUST) ? 2 : 1)), 3, dy, TL);
            footer(gr, act ? "9 - бросить (реп. -" + (tr.arp[q] / 2 + 2) + ")"
                : tr.na < Trade.MA ? "5 - взять заказ" : "Уже 2 заказа");
        } else {
            footer(gr, "Новые - каждые 20 с");
        }
    }

    /** Тики в «м:сс». */
    static String time(int ticks) {
        int s = Math.max(0, ticks) / World.TPS;
        int ss = s % 60;
        return (s / 60) + (ss < 10 ? ":0" : ":") + ss;
    }

    // ---------- Рынок ----------

    private void paintMarket(Graphics gr) {
        World w = g.w;
        Trade tr = w.trade;
        int fh = g.fh, sw = g.sw;
        int y = y0();
        int cSell = 64, cBuy = 94;
        gr.setColor(FactoryGame.C_EDGE);
        gr.drawString("по " + LOT, 3, y, TL);
        gr.drawString("прод.", cSell, y, TR);
        gr.drawString("куп.", cBuy, y, TR);
        gr.drawString("склад", sw - 3, y, TR);
        y += fh;
        int n = World.NI - 1;
        int s = Math.min(sel[tab], n - 1);
        int bottom = g.sh - fh * 2 - 3;
        int fit = Math.max(1, (bottom - y) / fh);
        int first = Math.max(0, Math.min(s - fit / 2, n - fit));
        for (int j = first; j < n && y + fh <= bottom + 1; j++) {
            int k = j + 1;
            if (j == s) {
                gr.setColor(0x3A4A60);
                gr.fillRect(1, y - 1, sw - 2, fh + 1);
            }
            gr.drawImage(Art.item[k], 3, y + (fh - 6) / 2, TL);
            gr.setColor(j == s ? 0xFFFFFF : FactoryGame.C_TEXT);
            gr.drawString(World.ISHORT[k], 12, y, TL);
            gr.drawString(String.valueOf(tr.price(k)), cSell, y, TR);
            // стрелка: цена выше нормы - продавать выгодно (вверх, зелёная), ниже - красная вниз
            int dv = tr.f[k] - tr.tgt[k];
            if (dv > 8 || dv < -8) {
                int ax = cSell + 4, ay = y + fh / 2;
                gr.setColor(dv > 0 ? FactoryGame.C_GOOD : FactoryGame.C_BAD);
                if (dv > 0) {
                    gr.fillTriangle(ax, ay - 3, ax - 3, ay + 1, ax + 3, ay + 1);
                } else {
                    gr.fillTriangle(ax, ay + 3, ax - 3, ay - 1, ax + 3, ay - 1);
                }
            }
            int bp = tr.buyPrice(k);
            gr.setColor(FactoryGame.C_DIM);
            gr.drawString(bp > 0 ? String.valueOf(bp) : "-", cBuy, y, TR);
            gr.setColor(w.stock[k] > 0 ? FactoryGame.C_TEXT : FactoryGame.C_DIM);
            gr.drawString(String.valueOf(w.stock[k]), sw - 3, y, TR);
            y += fh;
        }
        int dy = g.sh - fh * 2 - 2;
        gr.setColor(FactoryGame.C_PANEL);
        gr.fillRect(0, dy - 1, sw, fh + 1);
        int k = s + 1;
        gr.setColor(FactoryGame.C_TEXT);
        gr.drawString(World.INAME[k] + ": " + tr.f[k] + "%", 3, dy, TL);
        footer(gr, "5 - продать, 0 - купить");
    }

    // ---------- Наука ----------

    private void paintTech(Graphics gr) {
        World w = g.w;
        int fh = g.fh, sw = g.sw;
        int y = y0();
        int rh = fh, bw = (sw - 16) / 2;
        int s = Math.min(sel[tab], Tech.NT - 1);
        for (int t = 0; t < Tech.TIERS; t++) {
            gr.setColor(Tech.tierDone(w.tech, t) ? FactoryGame.C_GOOD : FactoryGame.C_DIM);
            gr.drawString(String.valueOf(t + 1), 3, y, TL);
            for (int v = 0; v < 2; v++) {
                int b = t * 2 + v;
                int x = 11 + v * (bw + 3);
                boolean has = (w.tech & (1 << b)) != 0, closed = Tech.closed(w.tech, b);
                boolean can = Tech.can(w.tech, b);
                int bg, fg;
                if (has) {
                    bg = 0x2E6A3A;
                    fg = 0xFFFFFF;
                } else if (closed) {
                    bg = 0x1A1E24;
                    fg = 0x505862;
                } else if (can) {
                    bg = 0x2A3440;
                    fg = w.trade.money >= w.trade.techCost(b) ? FactoryGame.C_ACC : FactoryGame.C_TEXT;
                } else {
                    bg = 0x20262E;
                    fg = FactoryGame.C_DIM;
                }
                gr.setColor(bg);
                gr.fillRect(x, y, bw, rh - 1);
                if (b == s) {
                    gr.setColor(0xFFFFFF);
                    gr.drawRect(x, y, bw - 1, rh - 2);
                }
                gr.setColor(fg);
                gr.drawString(Tech.SHORT[b], x + bw / 2, y, TC);
                if (closed) {
                    gr.setColor(0x505862);
                    gr.drawLine(x + 2, y + rh / 2, x + bw - 3, y + rh / 2);
                }
            }
            // развилка: черта между вариантами
            gr.setColor(FactoryGame.C_EDGE);
            gr.drawLine(11 + bw, y + rh / 2, 13 + bw, y + rh / 2);
            y += rh;
        }
        // подробно о выбранном
        y += 2;
        gr.setColor(FactoryGame.C_PANEL);
        gr.fillRect(0, y - 1, sw, g.sh - y + 1);
        gr.setFont(g.fb);
        gr.setColor(FactoryGame.C_ACC);
        gr.drawString(Tech.NAME[s], 3, y, TL);
        gr.setFont(g.f);
        y += fh;
        Vector v = new Vector();
        g.wrapInto(Tech.DESC[s], v, sw - 6);
        int room = (g.sh - y) / fh - 1;
        for (int k = 0; k < v.size() && k < room; k++) {
            gr.setColor(FactoryGame.C_TEXT);
            gr.drawString((String) v.elementAt(k), 3, y, TL);
            y += fh;
        }
        String st;
        int col = FactoryGame.C_DIM;
        if ((w.tech & (1 << s)) != 0) {
            st = "Изучено";
            col = FactoryGame.C_GOOD;
        } else if (Tech.closed(w.tech, s)) {
            st = "Закрыто: выбран " + Tech.SHORT[s ^ 1];
        } else if (!Tech.can(w.tech, s)) {
            st = "Сначала ступень " + (s >> 1);
        } else {
            int c = w.trade.techCost(s);
            st = "5 - изучить за " + c + "м";
            col = w.trade.money >= c ? FactoryGame.C_GOOD : FactoryGame.C_BAD;
        }
        gr.setColor(col);
        gr.drawString(st, 3, g.sh - fh - 1, TL);
    }

    // ---------- Колония ----------

    private void colonyLines() {
        World w = g.w;
        Colony m = g.meta;
        Vector v = lines;
        v.removeAllElements();
        npick = 0;
        v.addElement("\u0001Колония " + (w.colony + 1) + ", улетело " + m.flights);
        g.wrapInto("\u0002Карта: " + mods(w.mods), v, g.sw - 10);
        v.addElement("#Перелёт");
        v.addElement((w.lvl >= World.NG ? "\u0003" : "\u0004") + " цели " + Math.min(w.lvl, World.NG) + "/"
            + World.NG);
        v.addElement((w.trade.rep >= Trade.FLY_REP ? "\u0003" : "\u0004") + " репутация " + w.trade.rep + "/"
            + Trade.FLY_REP);
        pick[npick++] = v.size();
        v.addElement(w.canFly() ? "\u0003 > Улететь" : "\u0002 > Улететь (рано)");
        v.addElement("#Наследие");
        StringBuffer sb = new StringBuffer();
        for (int k = 0; k < World.NP; k++) {
            if (m.perk[k] > 0) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(Colony.PNAME[k]);
                if (Colony.PMAX[k] > 1) {
                    sb.append(' ').append(m.perk[k]);
                }
            }
        }
        g.wrapInto(sb.length() > 0 ? sb.toString() : "\u0002пока нет", v, g.sw - 10);
        v.addElement("#Чертежи " + libCount() + "/" + m.libSlots());
        for (int k = 0; k < m.libSlots(); k++) {
            Blueprint b = m.lib[k];
            pick[npick++] = v.size();
            v.addElement(b != null ? " " + (k + 1) + ") " + b.w + "x" + b.h + ", зданий " + b.count()
                : "\u0002 " + (k + 1) + ") пусто");
        }
        if (m.hn > 0) {
            v.addElement("#История");
            for (int k = 0; k < m.hn; k++) {
                g.wrapInto("\u0002" + (m.hFly[k] != 0 ? "улетела: " : "брошена: ") + mods(m.hMods[k]) + ", "
                    + m.hMin[k] + " мин, заказов " + m.hCon[k], v, g.sw - 10);
            }
        }
    }

    private int libCount() {
        int n = 0;
        for (int k = 0; k < Colony.LIB; k++) {
            n += g.meta.lib[k] != null ? 1 : 0;
        }
        return n;
    }

    /** Названия модификаторов через запятую. */
    static String mods(int m) {
        if (m == 0) {
            return "обычная";
        }
        StringBuffer sb = new StringBuffer();
        for (int k = 0; k < World.NM; k++) {
            if ((m & (1 << k)) != 0) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(World.MNAME[k]);
            }
        }
        return sb.toString();
    }

    // ---------- выбор карты ----------

    private void paintMap(Graphics gr) {
        Colony m = g.meta;
        int fh = g.fh, sw = g.sw;
        int c = mapSel;
        gr.setColor(0x2A3440);
        gr.fillRect(0, 0, sw, fh + 3);
        arrow(gr, 4, fh / 2 + 1, 3);
        gr.setFont(g.fb);
        gr.setColor(FactoryGame.C_ACC);
        String title = "Карта " + (c + 1) + " из " + Colony.NC;
        gr.drawString(title, 9, 1, TL);
        arrow(gr, 13 + g.fb.stringWidth(title), fh / 2 + 1, 1);
        gr.setFont(g.f);
        int y = fh + 5;
        int mods = m.cm[c];
        if (!mapInfo) {
            miniMap(c);
            gr.drawImage(mini, (sw - 96) / 2, y, TL);
            y += 98;
        } else {
            Vector v = new Vector();
            for (int k = 0; k < World.NM; k++) {
                if ((mods & (1 << k)) != 0) {
                    v.addElement("#" + World.MNAME[k]);
                    g.wrapInto(World.MDESC[k], v, sw - 8);
                }
            }
            if (mods == 0) {
                v.addElement("#Обычная карта");
                g.wrapInto("Все руды рядом с Базой, без сюрпризов.", v, sw - 8);
            }
            int rk = World.risk(mods);
            g.wrapInto("\u0002Колония " + (m.flights + 1) + ": цели +" + 25 * Math.min(m.flights, 4)
                + "%. При перелёте выбор из " + (2 + Math.min(2, rk)) + ".", v, sw - 8);
            for (int k = 0; k < v.size() && y + fh < 98 + fh + 5; k++) {
                line(gr, (String) v.elementAt(k), 4, y);
                y += fh;
            }
            y = fh + 5 + 98;
        }
        gr.setFont(g.fb);
        gr.setColor(mods == 0 ? FactoryGame.C_TEXT : FactoryGame.C_ACC);
        Vector nv = new Vector();
        g.wrapInto(mods(mods), nv, sw - 6);
        for (int k = 0; k < nv.size() && k < 2; k++) {
            gr.drawString((String) nv.elementAt(k), sw / 2, y, TC);
            y += fh;
        }
        gr.setFont(g.f);
        int r = World.risk(mods);
        gr.setColor(FactoryGame.C_DIM);
        gr.drawString("риск " + r + ", заказы +" + (10 * r) + "%", sw / 2, y, TC);
        footer(gr, mapInfo ? "5 высадка, 0 карта" : "5 высадка, 0 подробно");
    }

    /** Мини-карта кандидата c: 2 пикселя на клетку, 96x96; строится один раз на кандидата. */
    private void miniMap(int c) {
        Colony m = g.meta;
        if (mini != null && miniFor == c && miniSeed == m.cs[c] + m.cm[c]) {
            return;
        }
        World w = new World(m.cs[c], m.cm[c], 0, null);
        int[] px = new int[96 * 96];
        for (int y = 0; y < World.H; y++) {
            for (int x = 0; x < World.W; x++) {
                int i = y * World.W + x;
                int col = w.bt[i] == World.B_HUB ? 0xF0C040 : MINI[w.ter[i]];
                int p = y * 2 * 96 + x * 2;
                px[p] = col;
                px[p + 1] = col;
                px[p + 96] = col;
                px[p + 97] = col;
            }
        }
        mini = Image.createRGBImage(px, 96, 96, false);
        miniFor = c;
        miniSeed = m.cs[c] + m.cm[c];
    }

    // ---------- перелёт ----------

    private void paintFlight(Graphics gr) {
        int fh = g.fh, sw = g.sw;
        header(gr, "Перелёт", false);
        int y = fh + 5;
        gr.setColor(FactoryGame.C_TEXT);
        gr.drawString("Увезти с собой одно:", 3, y, TL);
        y += fh + 2;
        int n = flightCount();
        for (int k = 0; k < n; k++) {
            boolean perk = k < offers.length;
            if (k == fsel) {
                gr.setColor(0x3A4A60);
                gr.fillRect(1, y - 1, sw - 2, fh * 2 + 1);
            }
            String name, desc;
            if (perk) {
                int p = offers[k];
                name = Colony.PNAME[p] + " " + g.meta.perk[p] + ">" + (g.meta.perk[p] + 1);
                desc = Colony.PDESC[p];
            } else {
                name = "Чертёж " + g.clip.w + "x" + g.clip.h;
                desc = "зданий " + g.clip.count() + " - в архив";
            }
            gr.setFont(g.fb);
            gr.setColor(k == fsel ? 0xFFFFFF : FactoryGame.C_ACC);
            gr.drawString(name, 5, y, TL);
            gr.setFont(g.f);
            gr.setColor(FactoryGame.C_DIM);
            gr.drawString(desc, 5, y + fh, TL);
            y += fh * 2 + 2;
        }
        footer(gr, "5 - лететь, правая - назад");
    }
}
