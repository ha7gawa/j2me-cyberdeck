package games.circuit;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Отрисовка печатной платы 10x8, вентилей, живых сигналов, мини-осциллографа,
 * полноэкранного логического анализатора и всех экранов меню на 128x160.
 * 0 float, 0 new в paint() — все строки и таблицы подготовлены заранее!
 */
final class Renderer {

    static final int TL = Graphics.TOP | Graphics.LEFT;

    // Палитра (высокий контраст для TFT 128x160)
    static final int C_BG = 0x0B1218;
    static final int C_BAR = 0x131D27;
    static final int C_BAR_LINE = 0x2C4054;
    static final int C_PCB = 0x0D2419;
    static final int C_PCB_DOT = 0x1E4633;
    static final int C_PCB_EDGE = 0x487258;
    static final int C_PANEL = 0x17222D;
    static final int C_SEL = 0x24425E;

    static final int C_TEXT = 0xE8F0F4;
    static final int C_DIM = 0x8698A8;
    static final int C_ACC = 0xF4C844;
    static final int C_GOOD = 0x38FF70;
    static final int C_BAD = 0xFF4040;

    // Уровни сигнала
    static final int C_SIG_HI = 0x34F868;
    static final int C_SIG_HI_CORE = 0xB8FFCA;
    static final int C_SIG_LO = 0x2C6494;
    static final int C_SIG_NONE = 0x3E5248;
    static final int C_SIG_ERR1 = 0xFF3434;
    static final int C_SIG_ERR2 = 0xFF9830;

    static final int C_IC_BG = 0x1D2732;
    static final int C_IC_EDGE = 0x86A2BA;
    static final int C_SCOPE_BG = 0x060D13;
    static final int C_SCOPE_GRID = 0x132432;

    // Геометрия платы на 128x160
    static final int CELL = 10;
    static final int BOARD_X = 14;
    static final int BOARD_Y = 13;
    static final int BOARD_W = Circuit.W * CELL; // 100
    static final int BOARD_H = Circuit.H * CELL; // 80

    // Предзаготовленные названия инструментов (индекс = тип 0..9, 0 = ластик)
    static final String[] TOOL_NAMES = {
        "ЛАСТИК", "ПРОВОД", "МОСТ", "VCC +1", "NOT", "AND", "OR", "XOR", "NAND", "DFF"
    };
    static final String[] TOOL_SHORT = {
        "СТЕР", "ПРВ", "МСТ", "VCC", "NOT", "AND", "OR", "XOR", "NND", "DFF"
    };
    static final String[] DIR_NAMES = {">", "v", "<", "^"};
    static final String[] TITLE_ITEMS = {
        "Играть", "Уровни", "Песочница", "Управление", "Выход"
    };
    static final String[] HELP_P0 = {
        "2/4/6/8, джойст: курсор",
        "5 / Fire: поставить",
        "1 / 3: выбор детали",
        "7: поворот на 90 град.",
        "9: стереть ячейку",
        "0: плата <-> осцилл.",
        "*: +1 такт CLK (шаг)",
        "#: проверка схемы",
        "Лев.софт: меню"
    };
    static final String[] HELP_P1 = {
        "ПРОВОД: авто-связь",
        "МОСТ: гор. и верт. отд.",
        "NOT: инверсия (тыл->вых)",
        "DFF: сдвиг на 1 такт",
        "AND/OR/XOR/NAND:",
        " до 3 входов (кроме вых)",
        "VCC: всегда 1 (HIGH)",
        "Зелён=1, Синий=0,",
        "Красный=КЗ или цикл!"
    };
    static final String[] LEVEL_TAGS = new String[Levels.TOTAL];
    static final String[] LEVEL_LIST_LABELS = new String[Levels.TOTAL];
    static final String[] NUM_STR = new String[100];

    static {
        for (int i = 0; i < NUM_STR.length; i++) {
            NUM_STR[i] = Integer.toString(i);
        }
        for (int i = 0; i < Levels.TOTAL; i++) {
            Levels.Level lv = Levels.ALL[i];
            if (lv.sandbox) {
                LEVEL_TAGS[i] = "ПЕСОЧНИЦА";
                LEVEL_LIST_LABELS[i] = "Песочница";
            } else {
                String n = (i + 1 < 10 ? "0" : "") + (i + 1);
                LEVEL_TAGS[i] = n + ":" + lv.shortName;
                LEVEL_LIST_LABELS[i] = n + ". " + lv.shortName;
            }
        }
    }

    // Компактный 3x5 пиксельный шрифт (15 бит: строка 0 в битах 14..12 .. строка 4 в битах 2..0)
    private static final String GLYPH_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ+-/:!=><.?";
    private static final int[] GLYPH_BITS = {
        0x7B6F, // 0: 111 101 101 101 111
        0x2627, // 1: 010 110 010 010 111
        0x73E7, // 2: 111 001 111 100 111
        0x739F, // 3: 111 001 111 001 111
        0x5BE9, // 4: 101 101 111 001 001
        0x7CF7, // 5: 111 100 111 001 111
        0x7CEF, // 6: 111 100 111 101 111
        0x7292, // 7: 111 001 010 010 010
        0x7BEF, // 8: 111 101 111 101 111
        0x7BF7, // 9: 111 101 111 001 111
        0x2BED, // A: 010 101 111 101 101
        0x6BEF, // B: 110 101 110 101 110 (approx 0x6BEE)
        0x7C47, // C: 111 100 100 100 111
        0x6B6E, // D: 110 101 101 101 110
        0x7CE7, // E: 111 100 111 100 111
        0x7CE4, // F: 111 100 111 100 100
        0x7C6F, // G: 111 100 101 101 111
        0x5BED, // H: 101 101 111 101 101
        0x7247, // I: 111 010 010 010 111
        0x124E, // J: 001 001 001 101 110 -> 0x125E
        0x5B6D, // K: 101 101 110 101 101
        0x4927, // L: 100 100 100 100 111
        0x5FED, // M: 101 111 111 101 101
        0x7B6D, // N: 111 101 101 101 101
        0x2B6A, // O: 010 101 101 101 010
        0x7BE4, // P: 111 101 111 100 100
        0x2B6B, // Q: 010 101 101 101 011
        0x6BED, // R: 110 101 110 101 101
        0x7CF7, // S: 111 100 111 001 111
        0x7249, // T: 111 010 010 010 010
        0x5B6F, // U: 101 101 101 101 111
        0x5B6A, // V: 101 101 101 101 010
        0x5B7D, // W: 101 101 111 111 101
        0x5AEA, // X: 101 101 010 101 101 -> 0x5AED
        0x5AE9, // Y: 101 101 010 010 010 -> 0x5A92
        0x72A7, // Z: 111 001 010 100 111
        0x02E2, // +: 000 010 111 010 000
        0x00E0, // -: 000 000 111 000 000
        0x12A4, // /: 001 001 010 100 100
        0x0404, // :: 000 010 000 010 000 -> 0x0202
        0x2492, // !: 010 010 010 000 010 -> 0x2482
        0x0707, // =: 000 111 000 111 000 -> 0x0E1C
        0x4224, // >: 100 010 001 010 100 -> 0x4454
        0x1484, // <: 001 010 100 010 001 -> 0x1511
        0x0002, // .: 000 000 000 000 010
        0x7282  // ?: 111 001 010 000 010
    };

    static {
        // Поправим пару сложных битовых масок точно по сетке 3x5
        GLYPH_BITS[GLYPH_CHARS.indexOf('B')] = g35(6, 5, 6, 5, 6);
        GLYPH_BITS[GLYPH_CHARS.indexOf('J')] = g35(1, 1, 1, 5, 6);
        GLYPH_BITS[GLYPH_CHARS.indexOf('X')] = g35(5, 5, 2, 5, 5);
        GLYPH_BITS[GLYPH_CHARS.indexOf('Y')] = g35(5, 5, 2, 2, 2);
        GLYPH_BITS[GLYPH_CHARS.indexOf(':')] = g35(0, 2, 0, 2, 0);
        GLYPH_BITS[GLYPH_CHARS.indexOf('!')] = g35(2, 2, 2, 0, 2);
        GLYPH_BITS[GLYPH_CHARS.indexOf('=')] = g35(0, 7, 0, 7, 0);
        GLYPH_BITS[GLYPH_CHARS.indexOf('>')] = g35(4, 2, 1, 2, 4);
        GLYPH_BITS[GLYPH_CHARS.indexOf('<')] = g35(1, 2, 4, 2, 1);
    }

    private static int g35(int r0, int r1, int r2, int r3, int r4) {
        return (r0 << 12) | (r1 << 9) | (r2 << 6) | (r3 << 3) | r4;
    }

    Font f;
    Font fb;
    Font fl;
    int fh;

    Renderer() {
        f = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        fb = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        fl = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_MEDIUM);
        fh = f.getHeight();
    }

    static int sigColor(int sig, boolean blink) {
        if (sig == Circuit.SIG_HIGH) {
            return C_SIG_HI;
        }
        if (sig == Circuit.SIG_LOW) {
            return C_SIG_LO;
        }
        if (sig == Circuit.SIG_ERR) {
            return blink ? C_SIG_ERR1 : C_SIG_ERR2;
        }
        return C_SIG_NONE;
    }

    /** Нарисовать строку 3x5 пиксельным шрифтом (0 new). */
    static void drawTiny(Graphics g, String s, int x, int y, int col) {
        g.setColor(col);
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            if (ch >= 'a' && ch <= 'z') {
                ch = (char) (ch - 32);
            }
            int idx = GLYPH_CHARS.indexOf(ch);
            if (idx >= 0) {
                int bits = GLYPH_BITS[idx];
                int gx = x + i * 4;
                for (int r = 0; r < 5; r++) {
                    int row = (bits >> ((4 - r) * 3)) & 7;
                    if ((row & 4) != 0) {
                        g.fillRect(gx, y + r, 1, 1);
                    }
                    if ((row & 2) != 0) {
                        g.fillRect(gx + 1, y + r, 1, 1);
                    }
                    if ((row & 1) != 0) {
                        g.fillRect(gx + 2, y + r, 1, 1);
                    }
                }
            }
        }
    }

    /** Нарисовать неотрицательное целое число (0..999) пиксельным шрифтом без new String. */
    static void drawTinyInt(Graphics g, int val, int x, int y, int col) {
        if (val < 0) {
            drawTiny(g, "-", x, y, col);
            return;
        }
        if (val >= 100) {
            drawTinyDigit(g, (val / 100) % 10, x, y, col);
            drawTinyDigit(g, (val / 10) % 10, x + 4, y, col);
            drawTinyDigit(g, val % 10, x + 8, y, col);
        } else if (val >= 10) {
            drawTinyDigit(g, val / 10, x, y, col);
            drawTinyDigit(g, val % 10, x + 4, y, col);
        } else {
            drawTinyDigit(g, val, x, y, col);
        }
    }

    private static void drawTinyDigit(Graphics g, int d, int x, int y, int col) {
        g.setColor(col);
        int bits = GLYPH_BITS[d];
        for (int r = 0; r < 5; r++) {
            int row = (bits >> ((4 - r) * 3)) & 7;
            if ((row & 4) != 0) {
                g.fillRect(x, y + r, 1, 1);
            }
            if ((row & 2) != 0) {
                g.fillRect(x + 1, y + r, 1, 1);
            }
            if ((row & 1) != 0) {
                g.fillRect(x + 2, y + r, 1, 1);
            }
        }
    }

    // ==================== ЗАСТАВКА ====================

    void paintTitle(Graphics g, int sw, int sh, int frame, Progress prog, int sel) {
        g.setColor(C_BG);
        g.fillRect(0, 0, sw, sh);

        // Декоративный фон печатной платы с бегущими импульсами
        g.setColor(0x10281E);
        for (int x = 8; x < sw; x += 12) {
            g.drawLine(x, 0, x, sh);
        }
        for (int y = 8; y < sh; y += 12) {
            g.drawLine(0, y, sw, y);
        }
        // Анимированная дорожка и волна осциллографа наверху
        int phase = (frame >> 1) & 15;
        g.setColor(C_SCOPE_BG);
        g.fillRect(6, 42, sw - 12, 28);
        g.setColor(C_PCB_EDGE);
        g.drawRect(6, 42, sw - 13, 27);
        int wx = 10;
        for (int t = 0; t < 13; t++) {
            int bit = ((0x2D96 >> ((t + phase) & 15)) & 1);
            int nextBit = ((0x2D96 >> ((t + 1 + phase) & 15)) & 1);
            int y1 = bit == 1 ? 47 : 56;
            int y2 = nextBit == 1 ? 47 : 56;
            g.setColor(bit == 1 ? C_SIG_HI : C_SIG_LO);
            g.drawLine(wx, y1, wx + 8, y1);
            if (y1 != y2) {
                g.drawLine(wx + 8, y1, wx + 8, y2);
            }
            // Вторая волна (CLK)
            int ck = ((t + phase) & 1);
            int cy1 = ck == 1 ? 61 : 66;
            int cy2 = ck == 1 ? 66 : 61;
            g.setColor(C_ACC);
            g.drawLine(wx, cy1, wx + 8, cy1);
            g.drawLine(wx + 8, cy1, wx + 8, cy2);
            wx += 8;
        }

        // Заголовок
        g.setFont(fl);
        g.setColor(C_GOOD);
        g.drawString("СХЕМА", sw / 2, 8, Graphics.TOP | Graphics.HCENTER);
        g.setFont(f);
        g.setColor(C_ACC);
        g.drawString("логика и MCU", sw / 2, 26, Graphics.TOP | Graphics.HCENTER);

        // Меню заставки
        int my = 76;
        int ih = 13;
        for (int i = 0; i < TITLE_ITEMS.length; i++) {
            int y = my + i * ih;
            if (i == sel) {
                g.setColor(C_SEL);
                g.fillRect(14, y, sw - 28, ih - 1);
                g.setColor(C_ACC);
                g.drawRect(14, y, sw - 29, ih - 2);
                g.setColor(C_TEXT);
            } else {
                g.setColor(C_DIM);
            }
            g.drawString(TITLE_ITEMS[i], sw / 2, y + 1, Graphics.TOP | Graphics.HCENTER);
        }

        // Прогресс внизу
        g.setColor(C_BAR);
        g.fillRect(0, sh - 13, sw, 13);
        drawTiny(g, "LVL:", 6, sh - 9, C_DIM);
        drawTinyInt(g, prog.solvedCount(), 24, sh - 9, C_GOOD);
        drawTiny(g, "/14", 33, sh - 9, C_DIM);
        drawTiny(g, "STAR:", 64, sh - 9, C_DIM);
        drawTinyInt(g, prog.totalStars(), 86, sh - 9, C_ACC);
        drawTiny(g, "/42", 95, sh - 9, C_DIM);
    }

    // ==================== ГЛАВНЫЙ ЭКРАН ПЛАТЫ ====================

    void paintBoardScreen(Graphics g, int sw, int sh, Circuit c,
                          int cx, int cy, int tool, int bdir,
                          boolean runningSim, int frame, String toast) {
        boolean blink = ((frame >> 2) & 1) == 0;
        g.setColor(C_BG);
        g.fillRect(0, 0, sw, sh);

        // 1. Верхняя полоса (0..11)
        g.setColor(C_BAR);
        g.fillRect(0, 0, sw, 12);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, 11, sw, 11);
        g.setFont(f);
        g.setColor(C_TEXT);
        g.drawString(LEVEL_TAGS[c.level.id], 2, 0, TL);

        // Счётчик вентилей и статус симуляции справа
        drawTiny(g, "G:", 76, 3, C_DIM);
        drawTinyInt(g, c.gateCount, 85, 3, C_ACC);
        if (c.hasError) {
            g.setColor(blink ? C_SIG_ERR1 : 0x601010);
            g.fillRect(102, 1, 25, 9);
            drawTiny(g, "ERR", 107, 3, C_TEXT);
        } else if (c.testDone && c.testPassed) {
            g.setColor(0x165A2C);
            g.fillRect(102, 1, 25, 9);
            drawTiny(g, "OK!", 108, 3, C_GOOD);
        } else if (runningSim) {
            g.setColor(0x143D28);
            g.fillRect(102, 1, 25, 9);
            drawTiny(g, "RUN", 107, 3, C_GOOD);
        } else {
            g.setColor(0x28303A);
            g.fillRect(102, 1, 25, 9);
            drawTiny(g, "STP", 107, 3, C_ACC);
        }

        // 2. Печатная плата 10x8 (BOARD_X=14, BOARD_Y=13, 100x80)
        g.setColor(C_PCB);
        g.fillRect(BOARD_X, BOARD_Y, BOARD_W, BOARD_H);
        g.setColor(C_PCB_EDGE);
        g.drawRect(BOARD_X - 1, BOARD_Y - 1, BOARD_W + 1, BOARD_H + 1);

        // Сетка точек на текстолите
        g.setColor(C_PCB_DOT);
        for (int y = 0; y < Circuit.H; y++) {
            int py = BOARD_Y + y * CELL + 5;
            for (int x = 0; x < Circuit.W; x++) {
                g.fillRect(BOARD_X + x * CELL + 5, py, 1, 1);
            }
        }

        // Входные клеммы слева (x = 0..13)
        Levels.Level lv = c.level;
        for (int p = 0; p < lv.numIn; p++) {
            int row = lv.inRow[p];
            int py = BOARD_Y + row * CELL;
            byte sig = c.inVal[p];
            int sc = sigColor(sig, blink);
            boolean focused = (cx < 0 && cy == row);
            g.setColor(focused ? C_SEL : 0x16222C);
            g.fillRect(0, py, 12, CELL - 1);
            g.setColor(focused ? C_ACC : sc);
            g.drawRect(0, py, 11, CELL - 2);
            drawTiny(g, lv.inName[p], 2, py + 2, sig == Circuit.SIG_HIGH ? C_GOOD : C_TEXT);
            // Медный вывод к плате
            g.setColor(sc);
            g.fillRect(12, py + 4, 2, 2);
        }

        // Выходные клеммы справа (x = 114..127)
        int vecTick = lv.sandbox ? 0 : (c.tick % lv.ticks);
        for (int p = 0; p < lv.numOut; p++) {
            int row = lv.outRow[p];
            int py = BOARD_Y + row * CELL;
            byte sig = c.outVal[p];
            int sc = sigColor(sig, blink);
            g.setColor(0x16222C);
            g.fillRect(116, py, 12, CELL - 1);
            // Подсветка совпадения/ошибки на рамке клеммы
            int border = sc;
            if (!lv.sandbox) {
                int exp = lv.expectedOut(p, vecTick);
                if (sig == exp) {
                    border = C_GOOD;
                } else {
                    border = C_BAD;
                }
            }
            g.setColor(border);
            g.drawRect(116, py, 11, CELL - 2);
            drawTiny(g, lv.outName[p], 118, py + 2, sig == Circuit.SIG_HIGH ? C_GOOD : C_TEXT);
            g.setColor(sc);
            g.fillRect(114, py + 4, 2, 2);
        }

        // Ячейки платы
        for (int y = 0; y < Circuit.H; y++) {
            for (int x = 0; x < Circuit.W; x++) {
                int idx = y * Circuit.W + x;
                int t = c.type[idx];
                if (t != Circuit.T_EMPTY) {
                    drawCell(g, c, x, y, idx, t, BOARD_X + x * CELL, BOARD_Y + y * CELL, blink);
                }
            }
        }

        // Курсор на плате
        if (cx >= 0) {
            int kx = BOARD_X + cx * CELL;
            int ky = BOARD_Y + cy * CELL;
            int curCol = blink ? C_ACC : 0xFFFFFF;
            g.setColor(curCol);
            // Уголки курсора (не закрывают содержимое ячейки!)
            g.drawLine(kx, ky, kx + 2, ky);
            g.drawLine(kx, ky, kx, ky + 2);
            g.drawLine(kx + 9, ky, kx + 7, ky);
            g.drawLine(kx + 9, ky, kx + 9, ky + 2);
            g.drawLine(kx, ky + 9, kx + 2, ky + 9);
            g.drawLine(kx, ky + 9, kx, ky + 7);
            g.drawLine(kx + 9, ky + 9, kx + 7, ky + 9);
            g.drawLine(kx + 9, ky + 9, kx + 9, ky + 7);
            // Если ячейка пуста и выбран направленный элемент — маленькая стрелка направления
            if (c.type[cy * Circuit.W + cx] == Circuit.T_EMPTY && tool >= Circuit.T_VCC) {
                int ax = kx + 4 + Circuit.DX[bdir] * 3;
                int ay = ky + 4 + Circuit.DY[bdir] * 3;
                g.setColor(C_ACC);
                g.fillRect(ax, ay, 2, 2);
            }
        }

        // 3. Мини-осциллограф (y = 94..132, высота 39px)
        paintMiniScope(g, sw, c, 94, 39, blink);

        // 4. Панель инструмента или тост-сообщение (y = 133..146, высота 14px)
        g.setColor(C_BAR);
        g.fillRect(0, 133, sw, 14);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, 133, sw, 133);
        if (toast != null) {
            g.setFont(f);
            g.setColor(C_ACC);
            g.drawString(toast, sw / 2, 135, Graphics.TOP | Graphics.HCENTER);
        } else {
            // Иконка выбранного инструмента
            drawToolIcon(g, tool, bdir, 2, 135);
            g.setFont(f);
            g.setColor(C_TEXT);
            g.drawString(TOOL_NAMES[tool], 15, 134, TL);
            if (tool >= Circuit.T_VCC) {
                drawTiny(g, DIR_NAMES[bdir], 66, 138, C_ACC);
            }
            drawTiny(g, "1/3", 82, 138, C_DIM);
            drawTiny(g, "7:R", 98, 138, C_DIM);
            drawTiny(g, "9:X", 114, 138, C_DIM);
        }

        // 5. Нижняя полоса софт-клавиш (y = 147..159, высота 13px)
        g.setColor(0x0D141C);
        g.fillRect(0, 147, sw, 13);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, 147, sw, 147);
        g.setFont(f);
        g.setColor(C_TEXT);
        g.drawString("Меню", 2, 148, TL);
        drawTiny(g, "*:T #:TST", 41, 152, C_ACC);
        g.drawString("Осц", sw - 2, 148, Graphics.TOP | Graphics.RIGHT);
    }

    /** Отрисовка одной ячейки платы (10x10). */
    private void drawCell(Graphics g, Circuit c, int x, int y, int idx, int t, int px, int py, boolean blink) {
        if (t == Circuit.T_WIRE) {
            byte sig = c.wireSignal(idx, true);
            int col = sigColor(sig, blink);
            g.setColor(col);
            boolean r = c.wireConnects(x, y, Circuit.DIR_R);
            boolean d = c.wireConnects(x, y, Circuit.DIR_D);
            boolean l = c.wireConnects(x, y, Circuit.DIR_L);
            boolean u = c.wireConnects(x, y, Circuit.DIR_U);
            if (r) {
                g.fillRect(px + 4, py + 4, 6, 2);
            }
            if (l) {
                g.fillRect(px, py + 4, 6, 2);
            }
            if (d) {
                g.fillRect(px + 4, py + 4, 2, 6);
            }
            if (u) {
                g.fillRect(px + 4, py, 2, 6);
            }
            // Контактная площадка в центре (если перекрёсток, угол или одиночка)
            int deg = (r ? 1 : 0) + (d ? 1 : 0) + (l ? 1 : 0) + (u ? 1 : 0);
            if (deg == 0 || deg >= 3 || (deg == 2 && !((l && r) || (u && d)))) {
                g.fillRect(px + 3, py + 3, 4, 4);
                if (sig == Circuit.SIG_HIGH) {
                    g.setColor(C_SIG_HI_CORE);
                    g.fillRect(px + 4, py + 4, 2, 2);
                }
            }
            return;
        }
        if (t == Circuit.T_CROSS) {
            byte sh = c.wireSignal(idx, true);
            byte sv = c.wireSignal(idx, false);
            // Горизонтальная дорожка (под мостом)
            g.setColor(sigColor(sh, blink));
            g.fillRect(px, py + 4, 10, 2);
            // Изоляция в центре
            g.setColor(C_PCB);
            g.fillRect(px + 3, py + 3, 4, 4);
            // Вертикальный мост поверх
            g.setColor(sigColor(sv, blink));
            g.fillRect(px + 4, py, 2, 10);
            g.drawLine(px + 3, py + 3, px + 3, py + 6);
            g.drawLine(px + 6, py + 3, px + 6, py + 6);
            return;
        }

        // Активные элементы (VCC, NOT, AND, OR, XOR, NAND, DFF)
        int d = c.dir[idx];
        byte outSig = c.gateOut[idx];
        int outCol = sigColor(outSig, blink);

        // Входные выводы (подсвечиваются по сигналу подключённого соседа)
        if (Circuit.isSingleInput(t)) {
            int back = (d + 2) & 3;
            byte inSig = c.readSide(x, y, back);
            drawPinStub(g, px, py, back, inSig != Circuit.SIG_NONE ? sigColor(inSig, blink) : C_DIM);
        } else if (Circuit.isMultiInput(t)) {
            for (int s = 0; s < 4; s++) {
                if (s == d) {
                    continue;
                }
                if (c.gateInputConnected(x, y, s)) {
                    drawPinStub(g, px, py, s, sigColor(c.readSide(x, y, s), blink));
                }
            }
        }
        // Выходной вывод
        drawPinStub(g, px, py, d, outCol);

        // Корпус элемента (внутри px+1..px+8, py+1..py+8)
        drawGateBody(g, t, d, px, py, outSig, t == Circuit.T_DFF ? c.dffQ[idx] : outSig, blink);
    }

    private void drawPinStub(Graphics g, int px, int py, int side, int col) {
        g.setColor(col);
        if (side == Circuit.DIR_R) {
            g.fillRect(px + 8, py + 4, 2, 2);
        } else if (side == Circuit.DIR_L) {
            g.fillRect(px, py + 4, 2, 2);
        } else if (side == Circuit.DIR_D) {
            g.fillRect(px + 4, py + 8, 2, 2);
        } else {
            g.fillRect(px + 4, py, 2, 2);
        }
    }

    private void drawGateBody(Graphics g, int t, int d, int px, int py, byte outSig, byte stateBit, boolean blink) {
        int edge = (outSig == Circuit.SIG_ERR) ? (blink ? C_SIG_ERR1 : C_SIG_ERR2)
                : (outSig == Circuit.SIG_HIGH ? C_SIG_HI : C_IC_EDGE);
        g.setColor(t == Circuit.T_VCC ? 0x3D2E08 : C_IC_BG);
        g.fillRect(px + 1, py + 1, 8, 8);
        g.setColor(t == Circuit.T_VCC ? C_ACC : edge);
        g.drawRect(px + 1, py + 1, 7, 7);

        // Указатель направления выхода (маленький маркер у выходной грани)
        int mx = px + 4 + Circuit.DX[d] * 3;
        int my = py + 4 + Circuit.DY[d] * 3;

        if (t == Circuit.T_VCC) {
            // "+1" / высокий потенциал
            g.setColor(C_ACC);
            g.fillRect(px + 4, py + 3, 2, 4);
            g.fillRect(px + 3, py + 4, 4, 2);
            return;
        }
        if (t == Circuit.T_NOT) {
            // Инвертор: символ "!" + пузырёк инверсии на выходе
            g.setColor(C_TEXT);
            g.fillRect(px + 4, py + 3, 2, 3);
            g.fillRect(px + 4, py + 7, 2, 1);
            g.setColor(C_ACC);
            g.fillRect(mx, my, 2, 2);
            return;
        }
        if (t == Circuit.T_AND) {
            // "&" — чёткий знак AND
            g.setColor(0x70D8FF);
            g.fillRect(px + 3, py + 3, 3, 1);
            g.fillRect(px + 3, py + 4, 1, 3);
            g.fillRect(px + 6, py + 4, 1, 2);
            g.fillRect(px + 4, py + 6, 2, 1);
            g.setColor(edge);
            g.fillRect(mx, my, 2, 2);
            return;
        }
        if (t == Circuit.T_OR) {
            // "|1" / знак OR (стрелка/дуга)
            g.setColor(0xFFA848);
            g.fillRect(px + 3, py + 3, 1, 4);
            g.fillRect(px + 4, py + 3, 2, 1);
            g.fillRect(px + 6, py + 4, 1, 2);
            g.fillRect(px + 4, py + 6, 2, 1);
            g.setColor(edge);
            g.fillRect(mx, my, 2, 2);
            return;
        }
        if (t == Circuit.T_XOR) {
            // "^" / "=" (исключающее ИЛИ — яркий циановый X)
            g.setColor(0x50F0FF);
            g.fillRect(px + 3, py + 3, 1, 1);
            g.fillRect(px + 6, py + 3, 1, 1);
            g.fillRect(px + 4, py + 4, 2, 2);
            g.fillRect(px + 3, py + 6, 1, 1);
            g.fillRect(px + 6, py + 6, 1, 1);
            g.setColor(edge);
            g.fillRect(mx, my, 2, 2);
            return;
        }
        if (t == Circuit.T_NAND) {
            // Фиолетовый корпус + пузырёк инверсии на выходе
            g.setColor(0xD888FF);
            g.fillRect(px + 3, py + 3, 1, 4);
            g.fillRect(px + 4, py + 4, 1, 1);
            g.fillRect(px + 5, py + 5, 1, 1);
            g.fillRect(px + 6, py + 3, 1, 4);
            g.setColor(C_ACC);
            g.fillRect(mx, my, 2, 2);
            return;
        }
        if (t == Circuit.T_DFF) {
            // D-триггер: золотая окантовка тактового входа + живой светодиод памяти Q (0/1)
            g.setColor(C_ACC);
            g.drawRect(px + 1, py + 1, 7, 7);
            g.setColor(stateBit == Circuit.SIG_HIGH ? C_SIG_HI : 0x204868);
            g.fillRect(px + 3, py + 3, 4, 4);
            if (stateBit == Circuit.SIG_HIGH) {
                g.setColor(C_SIG_HI_CORE);
                g.fillRect(px + 4, py + 4, 2, 2);
            }
            g.setColor(C_ACC);
            g.fillRect(mx, my, 2, 2);
        }
    }

    private void drawToolIcon(Graphics g, int tool, int bdir, int px, int py) {
        g.setColor(C_PCB);
        g.fillRect(px, py, 10, 10);
        g.setColor(C_PCB_EDGE);
        g.drawRect(px, py, 9, 9);
        if (tool == Circuit.T_EMPTY) {
            g.setColor(C_BAD);
            g.drawLine(px + 2, py + 2, px + 7, py + 7);
            g.drawLine(px + 7, py + 2, px + 2, py + 7);
        } else if (tool == Circuit.T_WIRE) {
            g.setColor(C_SIG_HI);
            g.fillRect(px + 1, py + 4, 8, 2);
            g.fillRect(px + 4, py + 1, 2, 8);
        } else if (tool == Circuit.T_CROSS) {
            g.setColor(C_SIG_LO);
            g.fillRect(px + 1, py + 4, 8, 2);
            g.setColor(C_PCB);
            g.fillRect(px + 3, py + 3, 4, 4);
            g.setColor(C_SIG_HI);
            g.fillRect(px + 4, py + 1, 2, 8);
        } else {
            drawGateBody(g, tool, bdir, px, py, Circuit.SIG_LOW, Circuit.SIG_LOW, false);
        }
    }

    // ==================== МИНИ-ОСЦИЛЛОГРАФ (ВНИЗУ ПЛАТЫ) ====================

    private void paintMiniScope(Graphics g, int sw, Circuit c, int sy, int sh, boolean blink) {
        g.setColor(C_SCOPE_BG);
        g.fillRect(0, sy, sw, sh);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, sy, sw, sy);

        Levels.Level lv = c.level;
        int nTicks = lv.sandbox ? Circuit.HIST : lv.ticks;
        int x0 = 16;
        int availW = sw - x0 - 4; // 108px
        int stepW = availW / nTicks; // 108/8=13, 108/12=9, 108/16=6
        if (stepW < 5) {
            stepW = 5;
        }
        if (stepW > 12) {
            stepW = 12;
        }

        // Вертикальная сетка тактов
        g.setColor(C_SCOPE_GRID);
        for (int t = 0; t <= nTicks; t++) {
            int gx = x0 + t * stepW;
            g.drawLine(gx, sy + 1, gx, sy + sh - 1);
        }

        // Выбираем до 4 дорожек для мини-осциллографа:
        // если 0 входов (делитель/ШИМ): CLK, OUT0, GOAL0
        // если 1 выход: IN0, (IN1 или IN2), OUT0, GOAL0
        // если 2 выхода: IN0, IN1, OUT0 (+GOAL), OUT1 (+GOAL)
        int laneH = 9;
        int y = sy + 2;
        if (lv.numIn == 0) {
            drawClkLane(g, x0, y, stepW, nTicks, c.histLen, laneH);
            y += laneH;
            drawOutLane(g, lv.outName[0], x0, y, stepW, nTicks, c, 0, laneH, false, blink);
            y += laneH;
            drawGoalLane(g, "GL", x0, y, stepW, nTicks, lv, 0, laneH);
        } else if (lv.numOut == 1) {
            drawInLane(g, lv.inName[0], x0, y, stepW, nTicks, c, 0, laneH);
            y += laneH;
            if (lv.numIn >= 2) {
                int p2 = lv.numIn >= 3 ? 2 : 1;
                drawInLane(g, lv.inName[p2], x0, y, stepW, nTicks, c, p2, laneH);
                y += laneH;
            }
            drawOutLane(g, lv.outName[0], x0, y, stepW, nTicks, c, 0, laneH, false, blink);
            y += laneH;
            if (!lv.sandbox) {
                drawGoalLane(g, "GL", x0, y, stepW, nTicks, lv, 0, laneH);
            }
        } else {
            drawInLane(g, lv.inName[0], x0, y, stepW, nTicks, c, 0, laneH);
            y += laneH;
            if (lv.numIn >= 2) {
                drawInLane(g, lv.inName[1], x0, y, stepW, nTicks, c, 1, laneH);
                y += laneH;
            }
            drawOutLane(g, lv.outName[0], x0, y, stepW, nTicks, c, 0, laneH, !lv.sandbox, blink);
            y += laneH;
            drawOutLane(g, lv.outName[1], x0, y, stepW, nTicks, c, 1, laneH, !lv.sandbox, blink);
        }

        // Маркер текущего последнего такта
        if (c.histLen > 0) {
            int cur = c.histLen - 1;
            if (cur >= nTicks) {
                cur = nTicks - 1;
            }
            int mx = x0 + cur * stepW + stepW / 2;
            g.setColor(0xFFFFFF);
            g.drawLine(mx, sy + 1, mx, sy + 2);
        }
    }

    private void drawClkLane(Graphics g, int x0, int y, int stepW, int nTicks, int histLen, int h) {
        drawTiny(g, "CK", 2, y + 1, C_ACC);
        int yHi = y + 1;
        int yLo = y + h - 3;
        g.setColor(C_ACC);
        int half = stepW / 2;
        if (half < 2) {
            half = 2;
        }
        for (int t = 0; t < nTicks; t++) {
            int gx = x0 + t * stepW;
            g.setColor(t < histLen ? C_ACC : 0x4A3C18);
            g.drawLine(gx, yLo, gx, yHi);
            g.drawLine(gx, yHi, gx + half, yHi);
            g.drawLine(gx + half, yHi, gx + half, yLo);
            g.drawLine(gx + half, yLo, gx + stepW, yLo);
        }
    }

    private void drawInLane(Graphics g, String name, int x0, int y, int stepW, int nTicks,
                            Circuit c, int pin, int h) {
        drawTiny(g, name, 2, y + 1, 0x70C8FF);
        int yHi = y + 1;
        int yLo = y + h - 3;
        int prevY = -1;
        for (int t = 0; t < nTicks; t++) {
            int gx = x0 + t * stepW;
            int val;
            boolean live = t < c.histLen;
            if (live) {
                val = c.histIn[pin][t];
            } else if (!c.level.sandbox) {
                val = c.level.expectedIn(pin, t);
            } else {
                continue;
            }
            int wy = (val == 1) ? yHi : yLo;
            g.setColor(live ? (val == 1 ? 0x58D0FF : 0x245678) : 0x1A3446);
            if (prevY >= 0 && prevY != wy) {
                g.drawLine(gx, prevY, gx, wy);
            }
            g.drawLine(gx, wy, gx + stepW, wy);
            prevY = wy;
        }
    }

    private void drawGoalLane(Graphics g, String name, int x0, int y, int stepW, int nTicks,
                              Levels.Level lv, int pin, int h) {
        drawTiny(g, name, 2, y + 1, C_ACC);
        int yHi = y + 1;
        int yLo = y + h - 3;
        int prevY = -1;
        g.setColor(C_ACC);
        for (int t = 0; t < nTicks; t++) {
            int gx = x0 + t * stepW;
            int val = lv.expectedOut(pin, t);
            int wy = (val == 1) ? yHi : yLo;
            if (prevY >= 0 && prevY != wy) {
                g.drawLine(gx, prevY, gx, wy);
            }
            g.drawLine(gx, wy, gx + stepW, wy);
            prevY = wy;
        }
    }

    private void drawOutLane(Graphics g, String name, int x0, int y, int stepW, int nTicks,
                             Circuit c, int pin, int h, boolean overlayGoal, boolean blink) {
        drawTiny(g, name, 2, y + 1, C_GOOD);
        int yHi = y + 1;
        int yLo = y + h - 3;
        int prevY = -1;
        int lim = c.histLen < nTicks ? c.histLen : nTicks;
        for (int t = 0; t < nTicks; t++) {
            int gx = x0 + t * stepW;
            if (overlayGoal && !c.level.sandbox) {
                int exp = c.level.expectedOut(pin, t);
                int ey = (exp == 1) ? yHi : yLo;
                g.setColor(0x705818);
                g.drawLine(gx + 1, ey, gx + stepW - 1, ey);
            }
            if (t >= lim) {
                continue;
            }
            byte sig = c.histOut[pin][t];
            byte goal = c.histGoal[pin][t];
            boolean bad = (c.histErr[t] != 0) || (goal >= 0 && sig != goal);
            if (bad) {
                g.setColor(0x521218);
                g.fillRect(gx + 1, y, stepW - 1, h - 1);
            }
            if (sig == Circuit.SIG_NONE) {
                g.setColor(C_BAD);
                int ym = (yHi + yLo) >> 1;
                g.drawLine(gx + 1, ym, gx + stepW - 1, ym);
                prevY = -1;
                continue;
            }
            int wy = (sig == Circuit.SIG_HIGH) ? yHi : yLo;
            g.setColor(bad ? (blink ? C_SIG_ERR1 : C_SIG_ERR2) : (sig == Circuit.SIG_HIGH ? C_SIG_HI : C_SIG_LO));
            if (prevY >= 0 && prevY != wy) {
                g.drawLine(gx, prevY, gx, wy);
            }
            g.drawLine(gx, wy, gx + stepW, wy);
            prevY = wy;
        }
    }

    // ==================== ПОЛНОЭКРАННЫЙ ОСЦИЛЛОГРАФ (КЛАВИША 0) ====================

    void paintFullScope(Graphics g, int sw, int sh, Circuit c, boolean runningSim, int frame, String toast) {
        boolean blink = ((frame >> 2) & 1) == 0;
        g.setColor(C_SCOPE_BG);
        g.fillRect(0, 0, sw, sh);

        // Верхняя полоса
        g.setColor(C_BAR);
        g.fillRect(0, 0, sw, 13);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, 12, sw, 12);
        g.setFont(f);
        g.setColor(C_ACC);
        g.drawString("ОСЦИЛЛОГРАФ", 2, 1, TL);
        drawTiny(g, "T:", 86, 4, C_DIM);
        drawTinyInt(g, c.tick, 95, 4, C_TEXT);
        drawTiny(g, runningSim ? "RUN" : "STP", 110, 4, runningSim ? C_GOOD : C_ACC);

        Levels.Level lv = c.level;
        int nTicks = lv.sandbox ? Circuit.HIST : lv.ticks;
        int x0 = 18;
        int availW = sw - x0 - 4; // 106px
        int stepW = availW / nTicks;
        if (stepW < 6) {
            stepW = 6;
        }
        if (stepW > 13) {
            stepW = 13;
        }

        // Линейка номеров тактов сверху
        int rulerY = 15;
        g.setColor(C_SCOPE_GRID);
        for (int t = 0; t <= nTicks; t++) {
            int gx = x0 + t * stepW;
            g.drawLine(gx, rulerY + 6, gx, 131);
            if (t < nTicks && (stepW >= 8 || (t & 1) == 0)) {
                drawTinyInt(g, t, gx + 1, rulerY, C_DIM);
            }
        }

        int y = 23;
        // 1. Дорожка CLK
        drawClkLane(g, x0, y, stepW, nTicks, c.histLen, 12);
        y += 14;

        // 2. Все входы уровня
        int inH = lv.numIn >= 3 ? 12 : 14;
        for (int p = 0; p < lv.numIn; p++) {
            drawInLane(g, lv.inName[p], x0, y, stepW, nTicks, c, p, inH);
            y += inH + 2;
        }

        // Разделитель входов и выходов
        g.setColor(C_BAR_LINE);
        g.drawLine(2, y, sw - 2, y);
        y += 3;

        // 3. Все выходы + эталоны GOAL
        int outH = lv.numOut >= 2 ? 12 : 16;
        for (int p = 0; p < lv.numOut; p++) {
            drawOutLane(g, lv.outName[p], x0, y, stepW, nTicks, c, p, outH, false, blink);
            y += outH + 1;
            if (!lv.sandbox) {
                drawGoalLane(g, p == 0 ? "G0" : "G1", x0, y, stepW, nTicks, lv, p, outH - 2);
                y += outH + 1;
            }
        }

        // Инфо-строка (y = 132..146)
        g.setColor(C_BAR);
        g.fillRect(0, 132, sw, 15);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, 132, sw, 132);
        if (toast != null) {
            g.setFont(f);
            g.setColor(C_ACC);
            g.drawString(toast, sw / 2, 134, Graphics.TOP | Graphics.HCENTER);
        } else if (lv.sandbox) {
            drawTiny(g, "1:I0=", 4, 137, C_DIM);
            drawTinyInt(g, c.manualIn[0], 25, 137, c.manualIn[0] == 1 ? C_GOOD : C_TEXT);
            drawTiny(g, "2:I1=", 38, 137, C_DIM);
            drawTinyInt(g, c.manualIn[1], 59, 137, c.manualIn[1] == 1 ? C_GOOD : C_TEXT);
            drawTiny(g, "3:I2=", 72, 137, C_DIM);
            drawTinyInt(g, c.manualIn[2], 93, 137, c.manualIn[2] == 1 ? C_GOOD : C_TEXT);
        } else if (c.testDone) {
            g.setFont(f);
            if (c.testPassed) {
                g.setColor(C_GOOD);
                g.drawString("ВСЕ ТАКТЫ ВЕРНЫ!", sw / 2, 134, Graphics.TOP | Graphics.HCENTER);
            } else {
                g.setColor(C_BAD);
                g.drawString("ОШИБКА НА ТАКТЕ:", 4, 134, TL);
                drawTinyInt(g, c.failTick < 0 ? 0 : c.failTick, 108, 137, C_ACC);
            }
        } else {
            drawTiny(g, "5:RUN/STP *:STEP #:TEST", 8, 137, C_DIM);
        }

        // Нижняя софт-панель
        g.setColor(0x0D141C);
        g.fillRect(0, 147, sw, 13);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, 147, sw, 147);
        g.setFont(f);
        g.setColor(C_TEXT);
        g.drawString("Меню", 2, 148, TL);
        g.drawString("0:Плата", sw - 2, 148, Graphics.TOP | Graphics.RIGHT);
    }

    // ==================== МЕНЮ, УРОВНИ, ПОДСКАЗКА, ПОБЕДА, ПОМОЩЬ ====================

    void paintMenu(Graphics g, int sw, int sh, String[] items, int sel) {
        g.setColor(C_BG);
        g.fillRect(0, 0, sw, sh);
        drawHeader(g, sw, "МЕНЮ СХЕМЫ");
        g.setFont(f);
        int y0 = 18;
        int ih = 14;
        for (int i = 0; i < items.length; i++) {
            int y = y0 + i * ih;
            if (i == sel) {
                g.setColor(C_SEL);
                g.fillRect(4, y, sw - 8, ih - 1);
                g.setColor(C_ACC);
                g.drawRect(4, y, sw - 9, ih - 2);
                g.setColor(C_TEXT);
            } else {
                g.setColor(C_DIM);
            }
            g.drawString(items[i], 9, y + 1, TL);
        }
        drawSoftBar(g, sw, sh, "Выбор", "Назад");
    }

    void paintLevels(Graphics g, int sw, int sh, Progress prog, int sel) {
        g.setColor(C_BG);
        g.fillRect(0, 0, sw, sh);
        drawHeader(g, sw, "УРОВНИ (14+ПЕС)");
        g.setFont(f);
        int visible = 8;
        int ih = 15;
        int start = sel - 3;
        if (start < 0) {
            start = 0;
        }
        if (start > Levels.TOTAL - visible) {
            start = Levels.TOTAL - visible;
        }
        for (int i = 0; i < visible; i++) {
            int idx = start + i;
            int y = 16 + i * ih;
            if (idx == sel) {
                g.setColor(C_SEL);
                g.fillRect(2, y, sw - 4, ih - 1);
                g.setColor(C_ACC);
                g.drawRect(2, y, sw - 5, ih - 2);
            }
            g.setColor(idx == sel ? C_TEXT : (prog.stars[idx] > 0 ? C_GOOD : C_DIM));
            g.drawString(LEVEL_LIST_LABELS[idx], 6, y + 1, TL);
            // Звёзды и рекорд вентилей справа
            if (idx < Levels.CAMPAIGN_COUNT) {
                int st = prog.stars[idx];
                for (int s = 0; s < 3; s++) {
                    g.setColor(s < st ? C_ACC : 0x2A3844);
                    g.fillRect(92 + s * 6, y + 4, 4, 4);
                }
                if (prog.bestGates[idx] > 0) {
                    drawTinyInt(g, prog.bestGates[idx], 112, y + 4, C_GOOD);
                }
            } else {
                drawTiny(g, "FREE", 98, y + 4, C_ACC);
            }
        }
        drawSoftBar(g, sw, sh, "Открыть", "Назад");
    }

    void paintHint(Graphics g, int sw, int sh, Levels.Level lv, boolean showHint) {
        g.setColor(C_BG);
        g.fillRect(0, 0, sw, sh);
        drawHeader(g, sw, showHint ? "ПОДСКАЗКА" : "ЗАДАНИЕ");
        g.setFont(fb);
        g.setColor(C_ACC);
        g.drawString(lv.title, 4, 16, TL);

        g.setFont(f);
        g.setColor(C_TEXT);
        String[] lines = showHint ? lv.hint : lv.brief;
        int y = 32;
        for (int i = 0; i < lines.length; i++) {
            g.drawString(lines[i], 4, y, TL);
            y += fh + 2;
        }

        if (!lv.sandbox) {
            int py = sh - 28;
            g.setColor(C_PANEL);
            g.fillRect(4, py, sw - 8, 13);
            drawTiny(g, "GOLD<=", 8, py + 4, C_ACC);
            drawTinyInt(g, lv.parGold, 36, py + 4, C_GOOD);
            drawTiny(g, "SILV<=", 58, py + 4, C_DIM);
            drawTinyInt(g, lv.parSilver, 86, py + 4, C_TEXT);
        }
        drawSoftBar(g, sw, sh, showHint ? "Задание" : "Подсказка", "К плате");
    }

    void paintWin(Graphics g, int sw, int sh, Levels.Level lv, int gates, int wires, int earned) {
        g.setColor(C_BG);
        g.fillRect(0, 0, sw, sh);
        drawHeader(g, sw, "СХЕМА РАБОТАЕТ!");

        g.setFont(fb);
        g.setColor(C_GOOD);
        g.drawString(lv.title, sw / 2, 18, Graphics.TOP | Graphics.HCENTER);

        // 3 крупные медали / звёзды
        for (int s = 0; s < 3; s++) {
            int sx = 30 + s * 28;
            int sy = 38;
            boolean lit = s < earned;
            g.setColor(lit ? C_ACC : 0x24303C);
            g.fillRect(sx + 4, sy, 6, 14);
            g.fillRect(sx, sy + 4, 14, 6);
            g.fillRect(sx + 2, sy + 2, 10, 10);
            if (lit) {
                g.setColor(0xFFF4B0);
                g.fillRect(sx + 5, sy + 5, 4, 4);
            }
        }

        g.setFont(f);
        g.setColor(C_TEXT);
        g.drawString(earned == 3 ? "Золото! Идеально!" : (earned == 2 ? "Серебро! Отлично!" : "Бронза! Схема верна"),
                sw / 2, 60, Graphics.TOP | Graphics.HCENTER);

        // Таблица метрик
        g.setColor(C_PANEL);
        g.fillRect(8, 78, sw - 16, 48);
        g.setColor(C_BAR_LINE);
        g.drawRect(8, 78, sw - 17, 47);

        g.setColor(C_DIM);
        g.drawString("Вентили:", 14, 83, TL);
        drawTinyInt(g, gates, 88, 86, gates <= lv.parGold ? C_GOOD : C_ACC);
        drawTiny(g, "(PAR ", 98, 86, C_DIM);
        drawTinyInt(g, lv.parGold, 118, 86, C_ACC);

        g.setColor(C_DIM);
        g.drawString("Провода:", 14, 98, TL);
        drawTinyInt(g, wires, 88, 101, C_TEXT);

        g.setColor(C_DIM);
        g.drawString("Такты:", 14, 113, TL);
        drawTinyInt(g, lv.ticks, 88, 116, C_GOOD);
        drawTiny(g, "/OK", 98, 116, C_GOOD);

        drawSoftBar(g, sw, sh, lv.id + 1 < Levels.CAMPAIGN_COUNT ? "Далее" : "Уровни", "Улучшить");
    }

    void paintHelp(Graphics g, int sw, int sh, int page) {
        g.setColor(C_BG);
        g.fillRect(0, 0, sw, sh);
        drawHeader(g, sw, page == 0 ? "УПРАВЛЕНИЕ (1/2)" : "ЭЛЕМЕНТЫ (2/2)");
        g.setFont(f);
        g.setColor(C_TEXT);
        String[] lines = page == 0 ? HELP_P0 : HELP_P1;
        int y = 17;
        for (int i = 0; i < lines.length; i++) {
            g.drawString(lines[i], 3, y, TL);
            y += fh + 1;
        }
        drawSoftBar(g, sw, sh, page == 0 ? "Стр. 2" : "Стр. 1", "Назад");
    }

    private void drawHeader(Graphics g, int sw, String title) {
        g.setColor(C_BAR);
        g.fillRect(0, 0, sw, 13);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, 12, sw, 12);
        g.setFont(fb);
        g.setColor(C_ACC);
        g.drawString(title, sw / 2, 1, Graphics.TOP | Graphics.HCENTER);
    }

    private void drawSoftBar(Graphics g, int sw, int sh, String left, String right) {
        g.setColor(0x0D141C);
        g.fillRect(0, sh - 13, sw, 13);
        g.setColor(C_BAR_LINE);
        g.drawLine(0, sh - 13, sw, sh - 13);
        g.setFont(f);
        g.setColor(C_TEXT);
        if (left != null) {
            g.drawString(left, 3, sh - 12, TL);
        }
        if (right != null) {
            g.drawString(right, sw - 3, sh - 12, Graphics.TOP | Graphics.RIGHT);
        }
    }
}
