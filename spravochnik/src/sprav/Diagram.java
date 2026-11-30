package sprav;

import java.util.Vector;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Векторные диаграммы для «Справочника» без PNG: рисуются из компактного текстового
 * блока «!diag <вид> <заголовок> ... !end» прямо в Image под текущую ширину экрана
 * (128 в книжном, 160 в альбомном) и палитру (светлая / тёмная Aurora Night).
 *
 * Поддерживаемые виды:
 *   bar    - горизонтальная гистограмма:      «подпись|число» или «подпись|число|текст»
 *   barlog - гистограмма с лог-шкалой (для разбросов 100..15000): тот же формат
 *   flow   - блок-схема / конвейер:           «шаг» или «левый :: правый» (2 ветви)
 *   chart  - ГОСТ блок-схема алгоритма:       (Начало/Конец), [Шаг], /Ввод/, <Условие?>|Нет, ^loop
 *   tree   - дерево / иерархия:               глубина задаётся ведущими точками (., .., ...)
 *   table  - таблица сравнения:               1-я строка шапка «A|B|C», дальше строки
 *   seq    - диаграмма последовательности:    1-я строка «A|B» или «A|B|C», дальше «->|текст»,
 *                                             «<-|текст», «<->|текст» или «1->3|текст»
 *   bits   - раскладка полей/байтов/памяти:   строки «имя:вес|имя:вес» (вес по умолч. 1)
 *   plot   - график ломаной по точкам:        1-я «осьX|осьY», 2-я «x1:y1|...», опц. 3-я (2-я кривая)
 *   wave   - временная диаграмма сигналов:    строки «имя|010110...» (0,1,x,=)
 *   pinout - двухрядная распиновка контактов: строки «левый:тег|правый:тег» (p,g,i,s,u,d)
 *   mem    - вертикальная карта памяти/стека: строки «адрес|область|тег» (!,w,g,b,p,m)
 *   net    - слои нейросети со связями:       1-я «Вход:3|Скрыт:4|Выход:2», опц. 2-я подпись
 */
final class Diagram {

    private static final int[] PAL_L = {
        0x2563EB, 0x16A34A, 0xD97706, 0xDC2626, 0x7C3AED, 0x0891B2
    };
    private static final int[] PAL_D = {
        0x60A5FA, 0x4ADE80, 0xFBBF24, 0xF87171, 0xC084FC, 0x22D3EE
    };
    private static final int[] FILL_L = {
        0xDBEAFE, 0xDCFCE7, 0xFEF3C7, 0xFEE2E2, 0xEDE9FE, 0xCFFAFE
    };
    private static final int[] FILL_D = {
        0x1B2E4E, 0x153528, 0x3B2B14, 0x3E1C22, 0x2D1F4A, 0x13333D
    };

    private Diagram() {
    }

    /** Отрисовать диаграмму из spec (строки разделены '\n') шириной w пикселей. */
    static Image render(String spec, int w, boolean dark) {
        if (w < 64) {
            w = 64;
        }
        try {
            Vector lines = split(spec, '\n');
            if (lines.size() == 0) {
                return null;
            }
            String head = ((String) lines.elementAt(0)).trim();
            int sp = head.indexOf(' ');
            String kind = sp < 0 ? head : head.substring(0, sp).trim();
            String title = sp < 0 ? "" : head.substring(sp + 1).trim();
            Vector body = new Vector();
            for (int i = 1; i < lines.size(); i++) {
                String s = ((String) lines.elementAt(i)).trim();
                if (s.length() > 0) {
                    body.addElement(s);
                }
            }
            if (kind.equals("bar") || kind.equals("barlog")) {
                return drawBar(title, body, w, dark, kind.equals("barlog"));
            }
            if (kind.equals("flow")) {
                return drawFlow(title, body, w, dark);
            }
            if (kind.equals("chart")) {
                return drawChart(title, body, w, dark);
            }
            if (kind.equals("tree")) {
                return drawTree(title, body, w, dark);
            }
            if (kind.equals("table")) {
                return drawTable(title, body, w, dark);
            }
            if (kind.equals("seq")) {
                return drawSeq(title, body, w, dark);
            }
            if (kind.equals("bits")) {
                return drawBits(title, body, w, dark);
            }
            if (kind.equals("plot")) {
                return drawPlot(title, body, w, dark);
            }
            if (kind.equals("wave")) {
                return drawWave(title, body, w, dark);
            }
            if (kind.equals("pinout")) {
                return drawPinout(title, body, w, dark);
            }
            if (kind.equals("mem")) {
                return drawMem(title, body, w, dark);
            }
            if (kind.equals("net")) {
                return drawNet(title, body, w, dark);
            }
            return drawFlow(title.length() > 0 ? title : kind, body, w, dark);
        } catch (Throwable e) {
            return null;
        }
    }

    // ---------- общие цвета, рамка и утилиты ----------

    private static int cBg(boolean d) { return d ? 0x131E33 : 0xF7F9FC; }
    private static int cFrame(boolean d) { return d ? 0x31466B : 0xCBD5E1; }
    private static int cText(boolean d) { return d ? 0xE2E8F0 : 0x111827; }
    private static int cMuted(boolean d) { return d ? 0x94A3B8 : 0x475569; }
    private static int cGrid(boolean d) { return d ? 0x22324F : 0xE2E8F0; }
    private static int cTitleBg(boolean d) { return d ? 0x1B2942 : 0xE8EEF6; }
    private static int cAcc(boolean d, int i) { return (d ? PAL_D : PAL_L)[i % PAL_L.length]; }
    private static int cFill(boolean d, int i) { return (d ? FILL_D : FILL_L)[i % FILL_L.length]; }

    private static Font small() {
        return Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    }

    private static Font smallBold() {
        return Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
    }

    private static int headerH(String title, Font fb) {
        return title.length() > 0 ? fb.getHeight() + 4 : 3;
    }

    private static Image makeCard(int w, int h, String title, boolean dark, Font fb) {
        Image im = Image.createImage(w, h);
        Graphics g = im.getGraphics();
        g.setColor(cBg(dark));
        g.fillRect(0, 0, w, h);
        if (title.length() > 0) {
            int hh = headerH(title, fb);
            g.setColor(cTitleBg(dark));
            g.fillRect(1, 1, w - 2, hh - 1);
            g.setColor(cFrame(dark));
            g.drawLine(1, hh, w - 2, hh);
            Font tf = fb.stringWidth(title) <= w - 8 ? fb : small();
            g.setFont(tf);
            g.setColor(cText(dark));
            g.drawString(fit(tf, title, w - 8), 4, 2, Graphics.TOP | Graphics.LEFT);
        }
        g.setColor(cFrame(dark));
        g.drawRect(0, 0, w - 1, h - 1);
        return im;
    }

    private static Vector split(String s, char sep) {
        Vector v = new Vector();
        int p = 0, n = s.length();
        while (p <= n) {
            int q = s.indexOf(sep, p);
            if (q < 0) {
                v.addElement(s.substring(p));
                break;
            }
            v.addElement(s.substring(p, q));
            p = q + 1;
        }
        return v;
    }

    private static int parseInt(String s, int def) {
        s = s.trim();
        int v = 0, sign = 1, i = 0, n = s.length();
        if (n == 0) {
            return def;
        }
        if (s.charAt(0) == '-') {
            sign = -1;
            i = 1;
        }
        boolean any = false;
        for (; i < n; i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                v = v * 10 + (c - '0');
                any = true;
            } else {
                break;
            }
        }
        return any ? v * sign : def;
    }

    /** Приближённый log2 * 16 (только целые числа, для barlog). */
    private static int ilog16(int v) {
        if (v <= 1) {
            return 0;
        }
        int msb = 0;
        int t = v;
        while (t > 1) {
            t >>= 1;
            msb++;
        }
        int base = 1 << msb;
        int frac = ((v - base) << 4) / base;
        return (msb << 4) + frac;
    }

    private static String fit(Font f, String s, int maxW) {
        if (f.stringWidth(s) <= maxW) {
            return s;
        }
        int n = s.length();
        while (n > 1 && f.stringWidth(s.substring(0, n) + ".") > maxW) {
            n--;
        }
        return s.substring(0, n) + ".";
    }

    /** Стрелка горизонтальная от x1 к x2 на высоте y. */
    private static void arrowH(Graphics g, int x1, int x2, int y, boolean left, boolean right) {
        g.drawLine(x1, y, x2, y);
        int lo = x1 < x2 ? x1 : x2;
        int hi = x1 < x2 ? x2 : x1;
        if (right) {
            g.fillTriangle(hi, y, hi - 4, y - 3, hi - 4, y + 3);
        }
        if (left) {
            g.fillTriangle(lo, y, lo + 4, y - 3, lo + 4, y + 3);
        }
    }

    /** Стрелка вертикальная вниз от y1 к y2 по x. */
    private static void arrowDown(Graphics g, int x, int y1, int y2) {
        g.drawLine(x, y1, x, y2 - 1);
        g.fillTriangle(x, y2, x - 3, y2 - 4, x + 3, y2 - 4);
    }

    // ---------- 1. BAR / BARLOG ----------

    private static Image drawBar(String title, Vector body, int w, boolean dark, boolean logScale) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int n = body.size();
        if (n == 0) {
            return null;
        }
        String[] labels = new String[n];
        int[] vals = new int[n];
        String[] vtxt = new String[n];
        int maxV = 1;
        for (int i = 0; i < n; i++) {
            Vector p = split((String) body.elementAt(i), '|');
            labels[i] = p.size() > 0 ? ((String) p.elementAt(0)).trim() : "";
            vals[i] = p.size() > 1 ? parseInt((String) p.elementAt(1), 0) : 0;
            vtxt[i] = p.size() > 2 ? ((String) p.elementAt(2)).trim() : String.valueOf(vals[i]);
            int sc = logScale ? ilog16(vals[i] < 1 ? 1 : vals[i]) : vals[i];
            if (sc > maxV) {
                maxV = sc;
            }
        }
        int hh = headerH(title, fb);
        int rowH = fh + 9;
        int h = hh + 5 + n * rowH;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);
        int y = hh + 4;
        int barMax = w - 10;
        for (int i = 0; i < n; i++) {
            int rw = f.stringWidth(vtxt[i]);
            g.setColor(cText(dark));
            g.drawString(fit(f, labels[i], barMax - rw - 4), 5, y, Graphics.TOP | Graphics.LEFT);
            g.setColor(cMuted(dark));
            g.drawString(vtxt[i], w - 5, y, Graphics.TOP | Graphics.RIGHT);
            int by = y + fh + 1;
            g.setColor(cGrid(dark));
            g.fillRect(5, by, barMax, 6);
            int sc = logScale ? ilog16(vals[i] < 1 ? 1 : vals[i]) : vals[i];
            int bw = maxV > 0 ? (int) ((long) sc * barMax / maxV) : 0;
            if (vals[i] > 0 && bw < 3) {
                bw = 3;
            }
            if (bw > barMax) {
                bw = barMax;
            }
            g.setColor(cAcc(dark, i));
            g.fillRect(5, by, bw, 6);
            y += rowH;
        }
        return im;
    }

    // ---------- 2. FLOW ----------

    private static Image drawFlow(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int n = body.size();
        if (n == 0) {
            return null;
        }
        int hh = headerH(title, fb);
        int boxH = fh + 6;
        int gap = 9;
        int h = hh + 6 + n * boxH + (n - 1) * gap + 4;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);
        int y = hh + 6;
        int cx = w / 2;
        for (int i = 0; i < n; i++) {
            String row = (String) body.elementAt(i);
            int sp = row.indexOf("::");
            if (sp >= 0) {
                String a = row.substring(0, sp).trim();
                String b = row.substring(sp + 2).trim();
                int bw = (w - 14) / 2;
                int x1 = 5, x2 = w - 5 - bw;
                drawBox(g, x1, y, bw, boxH, a, i, dark, f);
                drawBox(g, x2, y, bw, boxH, b, i + 1, dark, f);
                if (i + 1 < n) {
                    g.setColor(cMuted(dark));
                    int ny = y + boxH;
                    int mid = ny + gap / 2;
                    int c1 = x1 + bw / 2, c2 = x2 + bw / 2;
                    g.drawLine(c1, ny, c1, mid);
                    g.drawLine(c2, ny, c2, mid);
                    g.drawLine(c1, mid, c2, mid);
                    arrowDown(g, cx, mid, ny + gap - 1);
                }
            } else {
                int bw = w - 12;
                drawBox(g, 6, y, bw, boxH, row, i, dark, f);
                if (i + 1 < n) {
                    g.setColor(cMuted(dark));
                    String next = (String) body.elementAt(i + 1);
                    int ny = y + boxH;
                    if (next.indexOf("::") >= 0) {
                        int mid = ny + gap / 2;
                        int half = (w - 14) / 2;
                        int c1 = 5 + half / 2, c2 = w - 5 - half + half / 2;
                        g.drawLine(cx, ny, cx, mid);
                        g.drawLine(c1, mid, c2, mid);
                        arrowDown(g, c1, mid, ny + gap - 1);
                        arrowDown(g, c2, mid, ny + gap - 1);
                    } else {
                        arrowDown(g, cx, ny, ny + gap - 1);
                    }
                }
            }
            y += boxH + gap;
        }
        return im;
    }

    private static void drawBox(Graphics g, int x, int y, int w, int h, String txt, int ci, boolean dark, Font f) {
        g.setColor(cFill(dark, ci));
        g.fillRoundRect(x, y, w, h, 4, 4);
        g.setColor(cAcc(dark, ci));
        g.fillRect(x + 1, y + 1, 3, h - 2);
        g.drawRoundRect(x, y, w - 1, h - 1, 4, 4);
        g.setColor(cText(dark));
        String s = fit(f, txt, w - 9);
        int tx = x + 4 + (w - 6 - f.stringWidth(s)) / 2;
        if (tx < x + 6) {
            tx = x + 6;
        }
        g.drawString(s, tx, y + 3, Graphics.TOP | Graphics.LEFT);
    }

    // ---------- 3. SEQ ----------

    private static Image drawSeq(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        if (body.size() < 2) {
            return null;
        }
        Vector actors = split((String) body.elementAt(0), '|');
        int na = actors.size();
        if (na < 2) {
            return null;
        }
        if (na > 3) {
            na = 3;
        }
        int nm = body.size() - 1;
        int hh = headerH(title, fb);
        int actorH = fh + 4;
        int stepH = fh + 8;
        int h = hh + 6 + actorH + 6 + nm * stepH + 6;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        int[] ax = new int[na];
        int aw = (w - 8 - (na - 1) * 4) / na;
        int ay = hh + 5;
        for (int i = 0; i < na; i++) {
            int x = 4 + i * (aw + 4);
            ax[i] = x + aw / 2;
            g.setColor(cFill(dark, i));
            g.fillRoundRect(x, ay, aw, actorH, 3, 3);
            g.setColor(cAcc(dark, i));
            g.drawRoundRect(x, ay, aw - 1, actorH - 1, 3, 3);
            String nmA = fit(f, ((String) actors.elementAt(i)).trim(), aw - 4);
            g.setColor(cText(dark));
            g.drawString(nmA, ax[i], ay + 2, Graphics.TOP | Graphics.HCENTER);
            // пунктирная линия жизни
            g.setColor(cGrid(dark));
            for (int ly = ay + actorH + 2; ly < h - 4; ly += 4) {
                g.drawLine(ax[i], ly, ax[i], ly + 1);
            }
        }

        int y = ay + actorH + 5;
        for (int i = 0; i < nm; i++) {
            String line = (String) body.elementAt(i + 1);
            int p = line.indexOf('|');
            String dir = p < 0 ? "->" : line.substring(0, p).trim();
            String msg = p < 0 ? line : line.substring(p + 1).trim();
            int from = 0, to = na - 1;
            boolean both = false;
            if (dir.equals("<-")) {
                from = na - 1;
                to = 0;
            } else if (dir.equals("<->")) {
                both = true;
            } else if (dir.length() >= 3 && dir.charAt(0) >= '1' && dir.charAt(0) <= '3') {
                int a = dir.charAt(0) - '1';
                int b = dir.charAt(dir.length() - 1) - '1';
                if (a >= 0 && a < na && b >= 0 && b < na && a != b) {
                    from = a;
                    to = b;
                    both = dir.indexOf("<->") >= 0;
                }
            }
            int x1 = ax[from], x2 = ax[to];
            int lo = x1 < x2 ? x1 : x2;
            int hi = x1 < x2 ? x2 : x1;
            int mid = (lo + hi) / 2;
            g.setColor(cText(dark));
            String s = fit(f, msg, w - 10);
            int sw = f.stringWidth(s);
            int tx = mid - sw / 2;
            if (tx < 5) {
                tx = 5;
            }
            if (tx + sw > w - 5) {
                tx = w - 5 - sw;
            }
            g.drawString(s, tx, y, Graphics.TOP | Graphics.LEFT);
            int ly = y + fh + 3;
            g.setColor(cAcc(dark, both ? 2 : (from < to ? 0 : 1)));
            arrowH(g, lo, hi, ly, both || from > to, both || from < to);
            y += stepH;
        }
        return im;
    }

    // ---------- 4. BITS ----------

    private static Image drawBits(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int n = body.size();
        if (n == 0) {
            return null;
        }
        int hh = headerH(title, fb);
        int rowH = fh + 8;
        int gap = 4;
        int h = hh + 6 + n * rowH + (n - 1) * gap + 4;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);
        int y = hh + 6;
        int totalW = w - 10;
        int colorIdx = 0;
        for (int r = 0; r < n; r++) {
            Vector cells = split((String) body.elementAt(r), '|');
            int nc = cells.size();
            String[] names = new String[nc];
            int[] wts = new int[nc];
            int wsum = 0;
            for (int i = 0; i < nc; i++) {
                String c = ((String) cells.elementAt(i)).trim();
                int col = c.lastIndexOf(':');
                if (col > 0) {
                    names[i] = c.substring(0, col).trim();
                    wts[i] = parseInt(c.substring(col + 1), 1);
                } else {
                    names[i] = c;
                    wts[i] = 1;
                }
                if (wts[i] < 1) {
                    wts[i] = 1;
                }
                wsum += wts[i];
            }
            int x = 5;
            int acc = 0;
            for (int i = 0; i < nc; i++) {
                acc += wts[i];
                int nx = i == nc - 1 ? 5 + totalW : 5 + acc * totalW / wsum;
                int cw = nx - x;
                if (cw < 4) {
                    cw = 4;
                }
                g.setColor(cFill(dark, colorIdx));
                g.fillRect(x, y, cw, rowH);
                g.setColor(cAcc(dark, colorIdx));
                g.drawRect(x, y, cw - 1, rowH - 1);
                g.setColor(cText(dark));
                String lbl = fit(f, names[i], cw - 3);
                g.drawString(lbl, x + cw / 2, y + 4, Graphics.TOP | Graphics.HCENTER);
                x = nx;
                colorIdx++;
            }
            y += rowH + gap;
        }
        return im;
    }

    // ---------- 5. PLOT ----------

    private static Image drawPlot(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        if (body.size() < 2) {
            return null;
        }
        Vector axNames = split((String) body.elementAt(0), '|');
        String xName = axNames.size() > 0 ? ((String) axNames.elementAt(0)).trim() : "";
        String yName = axNames.size() > 1 ? ((String) axNames.elementAt(1)).trim() : "";
        Vector pts = split((String) body.elementAt(1), '|');
        int np = pts.size();
        if (np < 2) {
            return null;
        }
        String[] xl = new String[np];
        int[] yv = new int[np];
        int[] yv2 = null;
        int yMin = Integer.MAX_VALUE, yMax = Integer.MIN_VALUE;
        for (int i = 0; i < np; i++) {
            String s = ((String) pts.elementAt(i)).trim();
            int col = s.indexOf(':');
            if (col < 0) {
                xl[i] = String.valueOf(i);
                yv[i] = parseInt(s, 0);
            } else {
                xl[i] = s.substring(0, col).trim();
                yv[i] = parseInt(s.substring(col + 1), 0);
            }
            if (yv[i] < yMin) {
                yMin = yv[i];
            }
            if (yv[i] > yMax) {
                yMax = yv[i];
            }
        }
        if (body.size() >= 3) {
            Vector pts2 = split((String) body.elementAt(2), '|');
            if (pts2.size() == np) {
                yv2 = new int[np];
                for (int i = 0; i < np; i++) {
                    String s = ((String) pts2.elementAt(i)).trim();
                    int col = s.indexOf(':');
                    yv2[i] = parseInt(col < 0 ? s : s.substring(col + 1), 0);
                    if (yv2[i] < yMin) {
                        yMin = yv2[i];
                    }
                    if (yv2[i] > yMax) {
                        yMax = yv2[i];
                    }
                }
            }
        }
        if (yMin > 0 && yMin * 2 < yMax) {
            yMin = 0;
        }
        if (yMax <= yMin) {
            yMax = yMin + 1;
        }
        int hh = headerH(title, fb);
        int plotH = 50;
        int topY = hh + fh + 3;
        int botY = topY + plotH;
        int h = botY + fh + 6;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        String yMaxS = String.valueOf(yMax);
        String yMinS = String.valueOf(yMin);
        int leftW = f.stringWidth(yMaxS);
        int mw = f.stringWidth(yMinS);
        if (mw > leftW) {
            leftW = mw;
        }
        int x0 = leftW + 8;
        int x1 = w - 7;
        int pw = x1 - x0;
        if (pw < 20) {
            return null;
        }
        // подписи осей
        g.setColor(cMuted(dark));
        if (yName.length() > 0) {
            g.drawString(fit(f, yName, w / 2 - 4), 4, hh + 2, Graphics.TOP | Graphics.LEFT);
        }
        if (xName.length() > 0) {
            g.drawString(fit(f, xName, w / 2 - 4), w - 4, hh + 2, Graphics.TOP | Graphics.RIGHT);
        }
        // сетка и оси
        g.setColor(cGrid(dark));
        for (int k = 0; k <= 2; k++) {
            int gy = topY + k * plotH / 2;
            g.drawLine(x0, gy, x1, gy);
        }
        g.setColor(cMuted(dark));
        g.drawLine(x0, topY, x0, botY);
        g.drawLine(x0, botY, x1, botY);
        g.drawString(yMaxS, x0 - 3, topY - fh / 3, Graphics.TOP | Graphics.RIGHT);
        g.drawString(yMinS, x0 - 3, botY - fh + 2, Graphics.TOP | Graphics.RIGHT);

        int[] px = new int[np];
        int[] py = new int[np];
        for (int i = 0; i < np; i++) {
            px[i] = x0 + i * pw / (np - 1);
            py[i] = botY - (int) ((long) (yv[i] - yMin) * plotH / (yMax - yMin));
        }
        // вторая кривая (если задана 3-й строкой)
        if (yv2 != null) {
            int[] py2 = new int[np];
            for (int i = 0; i < np; i++) {
                py2[i] = botY - (int) ((long) (yv2[i] - yMin) * plotH / (yMax - yMin));
            }
            g.setColor(cAcc(dark, 3));
            for (int i = 0; i + 1 < np; i++) {
                g.drawLine(px[i], py2[i], px[i + 1], py2[i + 1]);
                g.drawLine(px[i], py2[i] - 1, px[i + 1], py2[i + 1] - 1);
            }
            for (int i = 0; i < np; i++) {
                g.fillRect(px[i] - 1, py2[i] - 1, 3, 3);
            }
        }
        // основная ломаная (толщина 2px)
        g.setColor(cAcc(dark, 0));
        for (int i = 0; i + 1 < np; i++) {
            g.drawLine(px[i], py[i], px[i + 1], py[i + 1]);
            g.drawLine(px[i], py[i] - 1, px[i + 1], py[i + 1] - 1);
        }
        // точки
        for (int i = 0; i < np; i++) {
            g.setColor(cAcc(dark, 2));
            g.fillRect(px[i] - 2, py[i] - 2, 4, 4);
        }
        // подписи X (первая, средняя, последняя - без наложений)
        g.setColor(cMuted(dark));
        g.drawString(xl[0], x0, botY + 2, Graphics.TOP | Graphics.LEFT);
        if (np >= 3) {
            int mi = np / 2;
            g.drawString(xl[mi], px[mi], botY + 2, Graphics.TOP | Graphics.HCENTER);
        }
        g.drawString(xl[np - 1], x1, botY + 2, Graphics.TOP | Graphics.RIGHT);
        return im;
    }

    // ---------- 6. CHART (ГОСТ блок-схема алгоритма: овал, ромб, параллелограмм, цикл) ----------

    private static Image drawChart(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int rawN = body.size();
        if (rawN == 0) {
            return null;
        }
        // разбор узлов; строка ^loop привязывает обратную дугу цикла от предыдущего узла к последнему ромбу
        int maxNodes = rawN;
        int[] type = new int[maxNodes]; // 0=rect, 1=oval, 2=io, 3=diamond
        String[] mainT = new String[maxNodes];
        String[] sideT = new String[maxNodes];
        int[] loopTo = new int[maxNodes];
        boolean hasLoop = false;
        boolean hasSide = false;
        int n = 0;
        int firstDiamond = -1;
        for (int i = 0; i < rawN; i++) {
            String row = ((String) body.elementAt(i)).trim();
            if (row.startsWith("^")) {
                if (n > 0) {
                    int tgt = parseInt(row.substring(1), -1);
                    if (tgt >= 1 && tgt < n) {
                        loopTo[n - 1] = tgt;
                        hasLoop = true;
                    } else if (firstDiamond >= 0 && firstDiamond < n - 1) {
                        loopTo[n - 1] = firstDiamond + 1;
                        hasLoop = true;
                    }
                }
                continue;
            }
            String side = null;
            int bar = row.indexOf('|');
            if (bar >= 0) {
                side = row.substring(bar + 1).trim();
                row = row.substring(0, bar).trim();
                if (side.length() > 0) {
                    hasSide = true;
                }
            }
            int tp = 0;
            if (row.startsWith("(") && row.endsWith(")") && row.length() >= 2) {
                tp = 1;
                row = row.substring(1, row.length() - 1).trim();
            } else if (row.startsWith("/") && row.endsWith("/") && row.length() >= 2) {
                tp = 2;
                row = row.substring(1, row.length() - 1).trim();
            } else if (row.startsWith("<") && row.endsWith(">") && row.length() >= 2) {
                tp = 3;
                row = row.substring(1, row.length() - 1).trim();
                if (firstDiamond < 0) {
                    firstDiamond = n;
                }
            } else if (row.startsWith("[") && row.endsWith("]") && row.length() >= 2) {
                tp = 0;
                row = row.substring(1, row.length() - 1).trim();
            }
            type[n] = tp;
            mainT[n] = row;
            sideT[n] = side;
            n++;
        }
        if (n == 0) {
            return null;
        }
        int hh = headerH(title, fb);
        int gap = 9;
        int[] nh = new int[n];
        int[] ny = new int[n];
        int y = hh + 6;
        for (int i = 0; i < n; i++) {
            nh[i] = type[i] == 3 ? fh + 12 : fh + 6;
            ny[i] = y;
            y += nh[i] + (i + 1 < n ? gap : 0);
        }
        int h = y + 5;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        int leftPad = hasLoop ? 10 : 5;
        int mainW = hasSide ? (w - leftPad - 4) * 66 / 100 : (w - leftPad - 5);
        int cx = leftPad + mainW / 2;
        int sideX = leftPad + mainW + 6;
        int sideW = w - sideX - 3;
        if (sideW < 26) {
            sideW = 26;
        }

        for (int i = 0; i < n; i++) {
            int top = ny[i], bh = nh[i], midY = top + bh / 2;
            int bx = leftPad;
            if (type[i] == 1) {
                // овал (Начало / Конец)
                int ci = i == 0 ? 1 : 3;
                int ow = mainW - 8;
                int ox = cx - ow / 2;
                g.setColor(cFill(dark, ci));
                g.fillRoundRect(ox, top, ow, bh, bh, bh);
                g.setColor(cAcc(dark, ci));
                g.drawRoundRect(ox, top, ow - 1, bh - 1, bh, bh);
                g.setColor(cText(dark));
                g.drawString(fit(f, mainT[i], ow - 8), cx, top + 3, Graphics.TOP | Graphics.HCENTER);
            } else if (type[i] == 2) {
                // параллелограмм (Ввод / Вывод)
                int sl = 5;
                int x1 = bx + sl, x2 = bx + mainW - 1, x3 = bx + mainW - 1 - sl, x4 = bx;
                g.setColor(cFill(dark, 5));
                g.fillTriangle(x1, top, x2, top, x4, top + bh - 1);
                g.fillTriangle(x2, top, x3, top + bh - 1, x4, top + bh - 1);
                g.setColor(cAcc(dark, 5));
                g.drawLine(x1, top, x2, top);
                g.drawLine(x2, top, x3, top + bh - 1);
                g.drawLine(x3, top + bh - 1, x4, top + bh - 1);
                g.drawLine(x4, top + bh - 1, x1, top);
                g.setColor(cText(dark));
                g.drawString(fit(f, mainT[i], mainW - sl * 2 - 4), cx, top + 3, Graphics.TOP | Graphics.HCENTER);
            } else if (type[i] == 3) {
                // ромб (Условие)
                int rx = bx, rw = mainW;
                int xL = rx, xR = rx + rw - 1, yT = top, yB = top + bh - 1;
                g.setColor(cFill(dark, 2));
                g.fillTriangle(cx, yT, xR, midY, cx, yB);
                g.fillTriangle(cx, yT, xL, midY, cx, yB);
                g.setColor(cAcc(dark, 2));
                g.drawLine(cx, yT, xR, midY);
                g.drawLine(xR, midY, cx, yB);
                g.drawLine(cx, yB, xL, midY);
                g.drawLine(xL, midY, cx, yT);
                g.setColor(cText(dark));
                g.drawString(fit(f, mainT[i], rw - 16), cx, top + (bh - fh) / 2, Graphics.TOP | Graphics.HCENTER);
                // боковая ветка «Нет»
                if (sideT[i] != null && sideT[i].length() > 0) {
                    g.setColor(cAcc(dark, 3));
                    arrowH(g, xR, sideX, midY, false, true);
                    int sh = fh + 6;
                    int sy = midY - sh / 2;
                    g.setColor(cFill(dark, 3));
                    g.fillRoundRect(sideX, sy, sideW, sh, 3, 3);
                    g.setColor(cAcc(dark, 3));
                    g.drawRoundRect(sideX, sy, sideW - 1, sh - 1, 3, 3);
                    g.setColor(cText(dark));
                    g.drawString(fit(f, sideT[i], sideW - 4), sideX + sideW / 2, sy + 3, Graphics.TOP | Graphics.HCENTER);
                }
            } else {
                // прямоугольник (Процесс)
                drawBox(g, bx, top, mainW, bh, mainT[i], 0, dark, f);
            }

            // стрелка вниз к следующему узлу
            if (i + 1 < n) {
                g.setColor(type[i] == 3 ? cAcc(dark, 1) : cMuted(dark));
                arrowDown(g, cx, top + bh, ny[i + 1] - 1);
                if (type[i] == 3) {
                    g.setColor(cAcc(dark, 1));
                    g.drawString("+", cx + 4, top + bh - 1, Graphics.TOP | Graphics.LEFT);
                }
            }

            // обратная стрелка цикла по левому краю вверх к ромбу
            if (loopTo[i] > 0) {
                int tgt = loopTo[i] - 1;
                int lx = 5;
                int yFrom = top + bh / 2;
                int yTo = ny[tgt] + nh[tgt] / 2;
                g.setColor(cAcc(dark, 4));
                g.drawLine(bx, yFrom, lx, yFrom);
                g.drawLine(lx, yFrom, lx, yTo);
                arrowH(g, lx, bx, yTo, false, true);
            }
        }
        return im;
    }

    // ---------- 7. TREE (дерево / иерархия) ----------

    private static Image drawTree(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int n = body.size();
        if (n == 0) {
            return null;
        }
        int[] depth = new int[n];
        String[] labels = new String[n];
        for (int i = 0; i < n; i++) {
            String s = (String) body.elementAt(i);
            int d = 0;
            while (d < s.length() && s.charAt(d) == '.') {
                d++;
            }
            if (d > 4) {
                d = 4;
            }
            depth[i] = d;
            labels[i] = s.substring(d).trim();
        }
        int hh = headerH(title, fb);
        int rowH = fh + 5;
        int h = hh + 6 + n * rowH + 3;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        int stepX = 11;
        int[] lastY = new int[6];
        int y = hh + 5;
        for (int i = 0; i < n; i++) {
            int d = depth[i];
            int midY = y + rowH / 2;
            int nx = 6 + d * stepX;
            if (d > 0) {
                int px = 6 + (d - 1) * stepX + 3;
                g.setColor(cMuted(dark));
                g.drawLine(px, lastY[d - 1], px, midY);
                g.drawLine(px, midY, nx - 1, midY);
            }
            // маркер-узел
            int ci = d;
            if (d == 0) {
                g.setColor(cFill(dark, 0));
                g.fillRoundRect(nx, y, w - nx - 5, rowH - 2, 3, 3);
                g.setColor(cAcc(dark, 0));
                g.drawRoundRect(nx, y, w - nx - 6, rowH - 3, 3, 3);
                g.setColor(cText(dark));
                g.drawString(fit(f, labels[i], w - nx - 12), nx + 4, y + 2, Graphics.TOP | Graphics.LEFT);
            } else {
                g.setColor(cAcc(dark, ci));
                g.fillRect(nx, midY - 2, 5, 5);
                g.setColor(cText(dark));
                g.drawString(fit(f, labels[i], w - nx - 11), nx + 8, y + 2, Graphics.TOP | Graphics.LEFT);
            }
            lastY[d] = d == 0 ? y + rowH - 2 : midY + 2;
            y += rowH;
        }
        return im;
    }

    // ---------- 8. TABLE (компактная таблица сравнения) ----------

    private static Image drawTable(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int nr = body.size();
        if (nr < 2) {
            return null;
        }
        Vector[] rows = new Vector[nr];
        int nc = 0;
        for (int r = 0; r < nr; r++) {
            rows[r] = split((String) body.elementAt(r), '|');
            if (rows[r].size() > nc) {
                nc = rows[r].size();
            }
        }
        if (nc < 2) {
            return null;
        }
        if (nc > 4) {
            nc = 4;
        }
        int hh = headerH(title, fb);
        int rowH = fh + 4;
        int h = hh + 4 + nr * rowH + 4;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();

        int x0 = 4;
        int tw = w - 8;
        int[] colX = new int[nc + 1];
        colX[0] = x0;
        // если 3 колонки — чуть шире первая (подпись)
        if (nc == 3) {
            colX[1] = x0 + tw * 38 / 100;
            colX[2] = x0 + tw * 69 / 100;
            colX[3] = x0 + tw;
        } else {
            for (int c = 1; c <= nc; c++) {
                colX[c] = x0 + c * tw / nc;
            }
        }

        int y = hh + 3;
        for (int r = 0; r < nr; r++) {
            if (r == 0) {
                g.setColor(cFill(dark, 0));
                g.fillRect(x0, y, tw, rowH);
            } else if ((r & 1) == 0) {
                g.setColor(cTitleBg(dark));
                g.fillRect(x0, y, tw, rowH);
            }
            g.setColor(cFrame(dark));
            g.drawLine(x0, y, x0 + tw, y);
            Font rf = r == 0 ? fb : f;
            g.setFont(rf);
            for (int c = 0; c < nc; c++) {
                int cx0 = colX[c], cw = colX[c + 1] - cx0;
                String cell = c < rows[r].size() ? ((String) rows[r].elementAt(c)).trim() : "";
                Font cf = rf.stringWidth(cell) <= cw - 4 ? rf : f;
                g.setFont(cf);
                g.setColor(r == 0 ? cAcc(dark, 0) : (c == 0 ? cMuted(dark) : cText(dark)));
                g.drawString(fit(cf, cell, cw - 4), cx0 + 2, y + 2, Graphics.TOP | Graphics.LEFT);
                if (c > 0) {
                    g.setColor(cGrid(dark));
                    g.drawLine(cx0, y, cx0, y + rowH);
                }
            }
            y += rowH;
        }
        g.setColor(cFrame(dark));
        g.drawRect(x0, hh + 3, tw, nr * rowH);
        return im;
    }

    // ---------- 9. WAVE (временная диаграмма цифровых сигналов: SPI/I2C/UART/PWM) ----------

    private static Image drawWave(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int n = body.size();
        if (n == 0) {
            return null;
        }
        String[] names = new String[n];
        String[] pats = new String[n];
        int maxLen = 1, maxNameW = 0;
        for (int i = 0; i < n; i++) {
            String row = (String) body.elementAt(i);
            int p = row.indexOf('|');
            names[i] = p < 0 ? ("S" + i) : row.substring(0, p).trim();
            pats[i] = p < 0 ? row.trim() : row.substring(p + 1).trim();
            if (pats[i].length() > maxLen) {
                maxLen = pats[i].length();
            }
            int nw = f.stringWidth(names[i]);
            if (nw > maxNameW) {
                maxNameW = nw;
            }
        }
        if (maxNameW > w / 3) {
            maxNameW = w / 3;
        }
        int hh = headerH(title, fb);
        int sigH = fh > 11 ? fh + 3 : 14;
        int gap = 5;
        int h = hh + 6 + n * sigH + (n - 1) * gap + 5;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        int x0 = maxNameW + 8;
        int x1 = w - 5;
        int waveW = x1 - x0;
        if (waveW < 24) {
            return null;
        }
        // лёгкая вертикальная сетка тактов
        g.setColor(cGrid(dark));
        for (int k = 0; k <= maxLen; k++) {
            int gx = x0 + k * waveW / maxLen;
            for (int gy = hh + 4; gy < h - 3; gy += 3) {
                g.drawLine(gx, gy, gx, gy);
            }
        }

        int y = hh + 6;
        for (int i = 0; i < n; i++) {
            int yHi = y + 2;
            int yLo = y + sigH - 3;
            int yMid = (yHi + yLo) / 2;
            g.setColor(cMuted(dark));
            g.drawString(fit(f, names[i], maxNameW + 2), 4, y + (sigH - fh) / 2, Graphics.TOP | Graphics.LEFT);
            String pat = pats[i];
            int len = pat.length();
            int col = cAcc(dark, i);
            int prevLvl = -1; // 0=lo, 1=hi, 2=mid, 3=bus
            for (int k = 0; k < len; k++) {
                char c = pat.charAt(k);
                int sx = x0 + k * waveW / maxLen;
                int ex = x0 + (k + 1) * waveW / maxLen;
                int lvl = (c == '1' || c == 'H' || c == 'h') ? 1
                        : (c == '0' || c == 'L' || c == 'l') ? 0
                        : (c == '=' || c == 'D' || c == 'd') ? 3 : 2;
                g.setColor(col);
                if (prevLvl >= 0 && prevLvl != lvl) {
                    int py = prevLvl == 1 ? yHi : prevLvl == 0 ? yLo : yMid;
                    int cy = lvl == 1 ? yHi : lvl == 0 ? yLo : yMid;
                    if (prevLvl == 3 || lvl == 3) {
                        g.drawLine(sx, yHi, sx, yLo);
                    } else {
                        g.drawLine(sx, py, sx, cy);
                    }
                }
                if (lvl == 1) {
                    g.drawLine(sx, yHi, ex, yHi);
                    g.drawLine(sx, yHi + 1, ex, yHi + 1);
                } else if (lvl == 0) {
                    g.drawLine(sx, yLo, ex, yLo);
                } else if (lvl == 3) {
                    g.setColor(cFill(dark, i));
                    g.fillRect(sx + 1, yHi + 1, ex - sx - 1, yLo - yHi - 1);
                    g.setColor(col);
                    g.drawLine(sx, yHi, ex, yHi);
                    g.drawLine(sx, yLo, ex, yLo);
                    if (prevLvl == 3 && k > 0 && pat.charAt(k - 1) != c) {
                        g.drawLine(sx, yHi, sx, yLo);
                    }
                } else {
                    for (int dx = sx; dx < ex; dx += 3) {
                        g.drawLine(dx, yMid, dx + 1 < ex ? dx + 1 : ex, yMid);
                    }
                }
                prevLvl = lvl;
            }
            y += sigH + gap;
        }
        return im;
    }

    // ---------- 10. PINOUT (двухрядная распиновка колодки GPIO/SPI/I2C/UART) ----------

    private static int tagColor(String tag, boolean dark) {
        if (tag.equals("p") || tag.equals("!")) {
            return cAcc(dark, 3); // питание / опасно (красный)
        }
        if (tag.equals("w")) {
            return cAcc(dark, 2); // янтарный
        }
        if (tag.equals("g") || tag.equals("m")) {
            return cMuted(dark);  // земля / серый
        }
        if (tag.equals("i") || tag.equals("b")) {
            return cAcc(dark, 0); // I2C / синий
        }
        if (tag.equals("s") || tag.equals("v")) {
            return cAcc(dark, 4); // SPI / фиолетовый
        }
        if (tag.equals("u")) {
            return cAcc(dark, 5); // UART / бирюзовый
        }
        return cAcc(dark, 1);     // GPIO / зелёный
    }

    private static Image drawPinout(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int n = body.size();
        if (n == 0) {
            return null;
        }
        int hh = headerH(title, fb);
        int rowH = fh + 4;
        int h = hh + 6 + n * rowH + 4;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        int cx = w / 2;
        int colW = 22;
        int bx0 = cx - colW / 2;
        // корпус колодки по центру
        g.setColor(cTitleBg(dark));
        g.fillRect(bx0, hh + 4, colW, n * rowH + 2);
        g.setColor(cFrame(dark));
        g.drawRect(bx0, hh + 4, colW - 1, n * rowH + 1);

        int lblMax = bx0 - 6;
        int y = hh + 6;
        for (int i = 0; i < n; i++) {
            Vector p = split((String) body.elementAt(i), '|');
            String lRaw = p.size() > 0 ? ((String) p.elementAt(0)).trim() : "";
            String rRaw = p.size() > 1 ? ((String) p.elementAt(1)).trim() : "";
            int lc = lRaw.lastIndexOf(':');
            String lTxt = lc > 0 ? lRaw.substring(0, lc).trim() : lRaw;
            String lTag = lc > 0 ? lRaw.substring(lc + 1).trim() : "d";
            int rc = rRaw.lastIndexOf(':');
            String rTxt = rc > 0 ? rRaw.substring(0, rc).trim() : rRaw;
            String rTag = rc > 0 ? rRaw.substring(rc + 1).trim() : "d";

            int midY = y + rowH / 2;
            int lCol = tagColor(lTag, dark);
            int rCol = tagColor(rTag, dark);
            // левый контакт (нечётный)
            g.setColor(lCol);
            g.fillArc(bx0 + 3, midY - 3, 6, 6, 0, 360);
            g.setColor(cText(dark));
            g.drawString(fit(f, lTxt, lblMax), bx0 - 3, y + 2, Graphics.TOP | Graphics.RIGHT);
            // правый контакт (чётный)
            g.setColor(rCol);
            g.fillArc(bx0 + colW - 9, midY - 3, 6, 6, 0, 360);
            g.setColor(cText(dark));
            g.drawString(fit(f, rTxt, lblMax), bx0 + colW + 3, y + 2, Graphics.TOP | Graphics.LEFT);
            y += rowH;
        }
        return im;
    }

    // ---------- 11. MEM (вертикальная карта памяти / стека / адресного пространства) ----------

    private static Image drawMem(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        int n = body.size();
        if (n == 0) {
            return null;
        }
        String[] addr = new String[n];
        String[] desc = new String[n];
        String[] tag = new String[n];
        int maxAW = 0;
        for (int i = 0; i < n; i++) {
            Vector p = split((String) body.elementAt(i), '|');
            addr[i] = p.size() > 0 ? ((String) p.elementAt(0)).trim() : "";
            desc[i] = p.size() > 1 ? ((String) p.elementAt(1)).trim() : "";
            tag[i] = p.size() > 2 ? ((String) p.elementAt(2)).trim() : "b";
            int aw = f.stringWidth(addr[i]);
            if (aw > maxAW) {
                maxAW = aw;
            }
        }
        if (maxAW > w * 35 / 100) {
            maxAW = w * 35 / 100;
        }
        int hh = headerH(title, fb);
        int rowH = fh + 6;
        int h = hh + 6 + n * rowH + 4;
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        int bx = maxAW > 0 ? maxAW + 8 : 5;
        int bw = w - bx - 5;
        int y = hh + 5;
        for (int i = 0; i < n; i++) {
            int ci = tag[i].equals("!") ? 3 : tag[i].equals("w") ? 2 : tag[i].equals("g") ? 1
                    : tag[i].equals("p") ? 4 : tag[i].equals("u") ? 5 : 0;
            boolean muted = tag[i].equals("m");
            if (addr[i].length() > 0) {
                g.setColor(cMuted(dark));
                g.drawString(fit(f, addr[i], maxAW + 2), bx - 3, y + 3, Graphics.TOP | Graphics.RIGHT);
            }
            g.setColor(muted ? cTitleBg(dark) : cFill(dark, ci));
            g.fillRect(bx, y, bw, rowH - 1);
            g.setColor(muted ? cFrame(dark) : cAcc(dark, ci));
            g.fillRect(bx, y, 3, rowH - 1);
            g.drawRect(bx, y, bw - 1, rowH - 2);
            g.setColor(cText(dark));
            g.drawString(fit(f, desc[i], bw - 8), bx + 6, y + 3, Graphics.TOP | Graphics.LEFT);
            y += rowH;
        }
        return im;
    }

    // ---------- 12. NET (слои нейросети с узлами и синапсами) ----------

    private static Image drawNet(String title, Vector body, int w, boolean dark) {
        Font f = small(), fb = smallBold();
        int fh = f.getHeight();
        if (body.size() == 0) {
            return null;
        }
        Vector layers = split((String) body.elementAt(0), '|');
        int nl = layers.size();
        if (nl < 2) {
            return null;
        }
        if (nl > 5) {
            nl = 5;
        }
        String[] lNames = new String[nl];
        int[] lCnt = new int[nl];
        int maxNodes = 1;
        for (int i = 0; i < nl; i++) {
            String s = ((String) layers.elementAt(i)).trim();
            int c = s.lastIndexOf(':');
            lNames[i] = c > 0 ? s.substring(0, c).trim() : s;
            lCnt[i] = c > 0 ? parseInt(s.substring(c + 1), 3) : 3;
            if (lCnt[i] < 1) {
                lCnt[i] = 1;
            }
            if (lCnt[i] > 6) {
                lCnt[i] = 6;
            }
            if (lCnt[i] > maxNodes) {
                maxNodes = lCnt[i];
            }
        }
        String foot = body.size() > 1 ? ((String) body.elementAt(1)).trim() : "";
        int hh = headerH(title, fb);
        int areaH = maxNodes * 13 + 8;
        if (areaH < 48) {
            areaH = 48;
        }
        int topY = hh + fh + 5;
        int h = topY + areaH + (foot.length() > 0 ? fh + 6 : 4);
        Image im = makeCard(w, h, title, dark, fb);
        Graphics g = im.getGraphics();
        g.setFont(f);

        int[] lx = new int[nl];
        int padX = 14;
        for (int i = 0; i < nl; i++) {
            lx[i] = padX + i * (w - padX * 2) / (nl - 1);
            g.setColor(cMuted(dark));
            g.drawString(fit(f, lNames[i], (w - 8) / nl), lx[i], hh + 2, Graphics.TOP | Graphics.HCENTER);
        }
        int[][] ny = new int[nl][];
        for (int i = 0; i < nl; i++) {
            int cnt = lCnt[i];
            ny[i] = new int[cnt];
            int step = areaH / (cnt + 1);
            for (int k = 0; k < cnt; k++) {
                ny[i][k] = topY + step * (k + 1);
            }
        }
        // связи между соседними слоями
        g.setColor(cGrid(dark));
        for (int i = 0; i + 1 < nl; i++) {
            for (int a = 0; a < lCnt[i]; a++) {
                for (int b = 0; b < lCnt[i + 1]; b++) {
                    g.drawLine(lx[i], ny[i][a], lx[i + 1], ny[i + 1][b]);
                }
            }
        }
        // нейроны (узлы) поверх линий
        for (int i = 0; i < nl; i++) {
            int fill = cFill(dark, i);
            int acc = cAcc(dark, i);
            for (int a = 0; a < lCnt[i]; a++) {
                int cx = lx[i], cy = ny[i][a];
                g.setColor(fill);
                g.fillArc(cx - 4, cy - 4, 9, 9, 0, 360);
                g.setColor(acc);
                g.drawArc(cx - 4, cy - 4, 8, 8, 0, 360);
            }
        }
        if (foot.length() > 0) {
            g.setColor(cText(dark));
            g.drawString(fit(f, foot, w - 10), w / 2, topY + areaH + 1, Graphics.TOP | Graphics.HCENTER);
        }
        return im;
    }
}
