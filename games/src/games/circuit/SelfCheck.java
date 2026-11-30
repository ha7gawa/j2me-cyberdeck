package games.circuit;

import games.Crc;

/**
 * Самопроверка «Схемы»: прогоняет симулятор на реальных решениях всех 14 уровней кампании
 * (вентили, мосты CROSS, последовательная логика DFF, 2-бит счётчик ШИМ), проверяет детектор
 * КЗ, защиту от комбинационных петель и сериализацию прогресса.
 */
public final class SelfCheck {

    private SelfCheck() {
    }

    public static String run() {
        Circuit c = new Circuit();
        Progress prog = new Progress();

        // 1. Пустая плата НЕ должна проходить ни один уровень кампании
        for (int i = 0; i < Levels.CAMPAIGN_COUNT; i++) {
            c.loadLevel(Levels.ALL[i], true);
            if (c.runTest()) {
                throw new RuntimeException("Пустая плата прошла уровень " + (i + 1));
            }
        }

        // 2. Решаем и проверяем все 14 уровней кампании!
        solve01Not(c);
        verify(c, 0, prog);

        solve02And(c);
        verify(c, 1, prog);

        solve03Or(c);
        verify(c, 2, prog);

        solve04Xor(c);
        verify(c, 3, prog);

        solve05Mux(c);
        verify(c, 4, prog);

        solve06HalfAdder(c);
        verify(c, 5, prog);

        solve07Majority(c);
        verify(c, 6, prog);

        solve08Decoder(c);
        verify(c, 7, prog);

        solve09Delay(c);
        verify(c, 8, prog);

        solve10EdgeDetector(c);
        verify(c, 9, prog);

        solve11Divider2(c);
        verify(c, 10, prog);

        solve12Pwm25(c);
        verify(c, 11, prog);

        solve13Parity(c);
        verify(c, 12, prog);

        solve14MiniAlu(c);
        verify(c, 13, prog);

        // 3. Проверка детектора КЗ (VCC + вход IN0=0 на одном проводе)
        c.loadLevel(Levels.ALL[0], true);
        wireH(c, 0, 5, 3);
        c.setCell(2, 2, Circuit.T_VCC, Circuit.DIR_D);
        c.resetSim();
        if (!c.hasShort || !c.hasError) {
            throw new RuntimeException("КЗ не обнаружено");
        }

        // 4. Проверка комбинационного цикла (NOT в кольце без DFF) — без зависания!
        c.loadLevel(Levels.ALL[0], true);
        c.setCell(4, 3, Circuit.T_NOT, Circuit.DIR_R);
        c.setCell(5, 3, Circuit.T_WIRE, 0);
        c.setCell(5, 2, Circuit.T_WIRE, 0);
        c.setCell(4, 2, Circuit.T_WIRE, 0);
        c.setCell(3, 2, Circuit.T_WIRE, 0);
        c.setCell(3, 3, Circuit.T_WIRE, 0);
        c.propagate();
        if (!c.hasLoop || !c.hasError) {
            throw new RuntimeException("Комбинационный цикл не обнаружен");
        }

        // 5. Проверка Песочницы (ручные тумблеры + NAND как инвертор)
        c.loadLevel(Levels.ALL[Levels.SANDBOX], true);
        wireH(c, 0, 3, 1);
        c.setCell(4, 1, Circuit.T_NAND, Circuit.DIR_R);
        wireH(c, 5, 9, 1);
        c.setCell(9, 2, Circuit.T_WIRE, 0);
        c.manualIn[0] = 0;
        c.resetSim();
        if (c.outVal[0] != Circuit.SIG_HIGH) {
            throw new RuntimeException("Песочница NAND(0) != 1");
        }
        c.toggleManualIn(0);
        if (c.outVal[0] != Circuit.SIG_LOW) {
            throw new RuntimeException("Песочница NAND(1) != 0");
        }

        // 6. Проверка сериализации Progress + плат
        byte[] raw;
        try {
            raw = prog.toBytes();
        } catch (Exception e) {
            throw new RuntimeException("Ошибка сохранения: " + e);
        }
        Progress prog2 = new Progress();
        if (!prog2.fromBytes(raw)) {
            throw new RuntimeException("Ошибка загрузки Progress");
        }
        if (prog2.solvedCount() != Levels.CAMPAIGN_COUNT || prog2.totalStars() != prog.totalStars()) {
            throw new RuntimeException("Потеря прогресса при загрузке");
        }
        // Перепроверим восстановленную плату ШИМ 25% (уровень 12)
        c.loadLevel(Levels.ALL[11], true);
        prog2.restoreBoard(11, c);
        if (!c.runTest()) {
            throw new RuntimeException("Восстановленная плата ШИМ 25% не прошла тест");
        }

        return "OK: 14/14 ур., " + prog.totalStars() + "/42 зв., КЗ+цикл+DFF, " + Crc.of(raw);
    }

    private static void verify(Circuit c, int lvId, Progress prog) {
        if (!c.runTest()) {
            throw new RuntimeException("Уровень " + (lvId + 1) + " не пройден (такт "
                    + c.failTick + ", пин " + c.failPin + ", err=" + c.hasError + ")");
        }
        prog.recordWin(lvId, c.gateCount, c.wireCount);
        prog.storeBoard(lvId, c);
    }

    private static void wireH(Circuit c, int x0, int x1, int y) {
        for (int x = x0; x <= x1; x++) {
            c.setCell(x, y, Circuit.T_WIRE, 0);
        }
    }

    private static void wireV(Circuit c, int x, int y0, int y1) {
        for (int y = y0; y <= y1; y++) {
            c.setCell(x, y, Circuit.T_WIRE, 0);
        }
    }

    // --- 14 проверенных инженерных решений ---

    private static void solve01Not(Circuit c) {
        c.loadLevel(Levels.ALL[0], true);
        wireH(c, 0, 3, 3);
        c.setCell(4, 3, Circuit.T_NOT, Circuit.DIR_R);
        wireH(c, 5, 9, 3);
    }

    private static void solve02And(Circuit c) {
        c.loadLevel(Levels.ALL[1], true);
        wireH(c, 0, 4, 2);
        wireH(c, 0, 4, 4);
        c.setCell(4, 3, Circuit.T_AND, Circuit.DIR_R);
        wireH(c, 5, 9, 3);
    }

    private static void solve03Or(Circuit c) {
        c.loadLevel(Levels.ALL[2], true);
        wireH(c, 0, 4, 2);
        wireH(c, 0, 4, 4);
        c.setCell(4, 3, Circuit.T_OR, Circuit.DIR_R);
        wireH(c, 5, 9, 3);
    }

    private static void solve04Xor(Circuit c) {
        c.loadLevel(Levels.ALL[3], true);
        wireH(c, 0, 4, 2);
        wireH(c, 0, 4, 4);
        c.setCell(4, 3, Circuit.T_XOR, Circuit.DIR_R);
        wireH(c, 5, 9, 3);
    }

    private static void solve05Mux(Circuit c) {
        // D0(0,1), D1(0,3), SL(0,5) -> O0(9,3)
        // O0 = (D0 & !SL) | (D1 & SL)
        c.loadLevel(Levels.ALL[4], true);
        // D0 -> (0,1),(1,1) -> слева в (2,1) AND(R)
        wireH(c, 0, 1, 1);
        c.setCell(2, 1, Circuit.T_AND, Circuit.DIR_R);
        // SL -> (0..4,5) -> слева в (5,5) AND(R), ветка вверх x=2 -> (2,3)CROSS(V) -> (2,2) NOT(U) -> снизу в (2,1) AND(R)
        wireH(c, 0, 4, 5);
        c.setCell(2, 4, Circuit.T_WIRE, 0);
        c.setCell(2, 3, Circuit.T_CROSS, 0);
        c.setCell(2, 2, Circuit.T_NOT, Circuit.DIR_U);
        // D1 -> (0,3),(1,3),(2,3)CROSS(H),(3..5,3),(5,4) -> сверху в (5,5) AND(R)
        wireH(c, 0, 1, 3);
        wireH(c, 3, 5, 3);
        c.setCell(5, 4, Circuit.T_WIRE, 0);
        c.setCell(5, 5, Circuit.T_AND, Circuit.DIR_R);
        // Объединяем в (7,3) OR(R) -> O0(9,3)
        wireH(c, 3, 7, 1);
        c.setCell(7, 2, Circuit.T_WIRE, 0);
        wireH(c, 6, 7, 5);
        c.setCell(7, 4, Circuit.T_WIRE, 0);
        c.setCell(7, 3, Circuit.T_OR, Circuit.DIR_R);
        wireH(c, 8, 9, 3);
    }

    private static void solve06HalfAdder(Circuit c) {
        // A(0,2), B(0,5) -> S(9,2)=A^B, C(9,5)=A&B
        c.loadLevel(Levels.ALL[5], true);
        wireH(c, 0, 5, 2);
        c.setCell(4, 2, Circuit.T_CROSS, 0);
        wireH(c, 0, 5, 5);
        c.setCell(2, 5, Circuit.T_CROSS, 0);
        // Ветка A вниз через (2,5)CROSS(V) -> ряд 7 -> снизу в (6,5) AND(R)
        wireV(c, 2, 3, 4);
        wireV(c, 2, 6, 7);
        wireH(c, 2, 6, 7);
        c.setCell(6, 6, Circuit.T_WIRE, 0);
        // Ветка B вверх через (4,2)CROSS(V) -> ряд 0 -> сверху в (6,2) XOR(R)
        wireV(c, 4, 3, 4);
        wireV(c, 4, 0, 1);
        wireH(c, 4, 6, 0);
        c.setCell(6, 1, Circuit.T_WIRE, 0);
        // Вентили и выходы
        c.setCell(6, 2, Circuit.T_XOR, Circuit.DIR_R);
        c.setCell(6, 5, Circuit.T_AND, Circuit.DIR_R);
        wireH(c, 7, 9, 2);
        wireH(c, 7, 9, 5);
    }

    private static void solve07Majority(Circuit c) {
        // S0(0,1), S1(0,3), S2(0,5) -> O0(9,3) = (S0 & S1) | (S2 & (S0 | S1))
        c.loadLevel(Levels.ALL[6], true);
        // S0: (0,1)->(0..5,0)->сверху в (5,1) AND(R), и вниз (2,1),(2,2),(2,3)CROSS(V),(2,4)->слева в (3,4) OR(D)
        c.setCell(0, 1, Circuit.T_WIRE, 0);
        wireH(c, 0, 5, 0);
        wireV(c, 2, 1, 4);
        c.setCell(2, 3, Circuit.T_CROSS, 0);
        // S1: (0,3),(1,3),(2,3)CROSS(H),(3,3),(4,3),(5,3),(5,2)->снизу в (5,1) AND(R) и сверху в (3,4) OR(D)
        wireH(c, 0, 1, 3);
        wireH(c, 3, 5, 3);
        c.setCell(5, 2, Circuit.T_WIRE, 0);
        // (5,1) = S0 & S1; (3,4) OR(D) = S0 | S1 -> (3,5),(4,5) -> слева в (5,5) AND(R)
        c.setCell(5, 1, Circuit.T_AND, Circuit.DIR_R);
        c.setCell(3, 4, Circuit.T_OR, Circuit.DIR_D);
        wireH(c, 3, 4, 5);
        // S2: (0,5),(0,6),(0..5,7),(5,6) -> снизу в (5,5) AND(R)
        wireV(c, 0, 5, 7);
        wireH(c, 0, 5, 7);
        c.setCell(5, 6, Circuit.T_WIRE, 0);
        c.setCell(5, 5, Circuit.T_AND, Circuit.DIR_R);
        // Объединяем в (7,3) OR(R) -> O0(9,3)
        wireH(c, 6, 7, 1);
        c.setCell(7, 2, Circuit.T_WIRE, 0);
        wireH(c, 6, 7, 5);
        c.setCell(7, 4, Circuit.T_WIRE, 0);
        c.setCell(7, 3, Circuit.T_OR, Circuit.DIR_R);
        wireH(c, 8, 9, 3);
    }

    private static void solve08Decoder(Circuit c) {
        // A0(0,2), EN(0,5) -> C0(9,2)=EN&!A0, C1(9,5)=EN&A0
        c.loadLevel(Levels.ALL[7], true);
        // Как полусумматор, только A0 перед верхним AND проходит через NOT(R) в (5,2)!
        wireH(c, 0, 4, 2);
        c.setCell(4, 2, Circuit.T_CROSS, 0);
        c.setCell(5, 2, Circuit.T_NOT, Circuit.DIR_R);
        wireH(c, 0, 5, 5);
        c.setCell(2, 5, Circuit.T_CROSS, 0);
        // Ветка A0 вниз через (2,5)CROSS(V) -> ряд 7 -> снизу в (6,5) AND(R)
        wireV(c, 2, 3, 4);
        wireV(c, 2, 6, 7);
        wireH(c, 2, 6, 7);
        c.setCell(6, 6, Circuit.T_WIRE, 0);
        // Ветка EN вверх через (4,2)CROSS(V) -> ряд 0 -> сверху в (6,2) AND(R)
        wireV(c, 4, 3, 4);
        wireV(c, 4, 0, 1);
        wireH(c, 4, 6, 0);
        c.setCell(6, 1, Circuit.T_WIRE, 0);
        // Выходные AND
        c.setCell(6, 2, Circuit.T_AND, Circuit.DIR_R);
        c.setCell(6, 5, Circuit.T_AND, Circuit.DIR_R);
        wireH(c, 7, 9, 2);
        wireH(c, 7, 9, 5);
    }

    private static void solve09Delay(Circuit c) {
        c.loadLevel(Levels.ALL[8], true);
        wireH(c, 0, 3, 3);
        c.setCell(4, 3, Circuit.T_DFF, Circuit.DIR_R);
        wireH(c, 5, 9, 3);
    }

    private static void solve10EdgeDetector(Circuit c) {
        // BT(0,3) -> ED(9,3) = BT & !DFF(BT)
        c.loadLevel(Levels.ALL[9], true);
        // Верхняя ветка BT: (0,3),(1,3),(1,2),(1,1)..(6,1),(6,2) -> сверху в (6,3) AND(R)
        wireH(c, 0, 1, 3);
        wireV(c, 1, 1, 2);
        wireH(c, 1, 6, 1);
        c.setCell(6, 2, Circuit.T_WIRE, 0);
        // Нижняя ветка: (1,4),(1,5),(2,5) -> (3,5) DFF(R) -> (4,5) NOT(R) -> (5,5),(6,5),(6,4) -> снизу в (6,3) AND(R)
        wireV(c, 1, 4, 5);
        c.setCell(2, 5, Circuit.T_WIRE, 0);
        c.setCell(3, 5, Circuit.T_DFF, Circuit.DIR_R);
        c.setCell(4, 5, Circuit.T_NOT, Circuit.DIR_R);
        wireH(c, 5, 6, 5);
        c.setCell(6, 4, Circuit.T_WIRE, 0);
        c.setCell(6, 3, Circuit.T_AND, Circuit.DIR_R);
        wireH(c, 7, 9, 3);
    }

    private static void solve11Divider2(Circuit c) {
        // T-триггер: DFF(R) в (4,3), выход вправо к O0(9,3), обратная связь сверху через NOT(L) в (4,1)!
        c.loadLevel(Levels.ALL[10], true);
        c.setCell(4, 3, Circuit.T_DFF, Circuit.DIR_R);
        wireH(c, 5, 9, 3);
        wireV(c, 5, 1, 2);
        c.setCell(4, 1, Circuit.T_NOT, Circuit.DIR_L);
        wireV(c, 3, 1, 3);
    }

    private static void solve12Pwm25(Circuit c) {
        // 2-битный счётчик (Q0, Q1) + AND -> O0(9,3):
        // Q0: DFF0(R) в (3,1), обратная связь (4,1),(4,0) -> (3,0) NOT(L) -> (2,0),(2,1) -> D0!
        // Q0 -> (4..7,1),(7,2) -> сверху в (7,3) AND(R); ветка (5,2),(5,3),(4,3),(3,3),(2,3),(2,4) -> сверху в (2,5) XOR(R)
        // Q1: (2,5) XOR(R) -> (3,5) DFF1(R) -> (4..7,5),(7,4) -> снизу в (7,3) AND(R); обратная связь (4,6),(4,7),(3,7),(2,7),(2,6)
        c.loadLevel(Levels.ALL[11], true);
        // Q0 T-триггер
        c.setCell(3, 1, Circuit.T_DFF, Circuit.DIR_R);
        wireH(c, 4, 7, 1);
        c.setCell(7, 2, Circuit.T_WIRE, 0);
        c.setCell(4, 0, Circuit.T_WIRE, 0);
        c.setCell(3, 0, Circuit.T_NOT, Circuit.DIR_L);
        wireV(c, 2, 0, 1);
        // Ветка Q0 в XOR(2,5)
        c.setCell(5, 2, Circuit.T_WIRE, 0);
        wireH(c, 2, 5, 3);
        c.setCell(2, 4, Circuit.T_WIRE, 0);
        // Q1 триггер с XOR(Q1, Q0)
        c.setCell(2, 5, Circuit.T_XOR, Circuit.DIR_R);
        c.setCell(3, 5, Circuit.T_DFF, Circuit.DIR_R);
        wireH(c, 4, 7, 5);
        c.setCell(7, 4, Circuit.T_WIRE, 0);
        wireV(c, 4, 6, 7);
        wireH(c, 2, 4, 7);
        c.setCell(2, 6, Circuit.T_WIRE, 0);
        // Выход PW = Q0 & Q1 в (7,3) AND(R) -> O0(9,3)
        c.setCell(7, 3, Circuit.T_AND, Circuit.DIR_R);
        wireH(c, 8, 9, 3);
    }

    private static void solve13Parity(Circuit c) {
        // D0(0,1), D1(0,3), D2(0,5) -> PR(9,3) = D0 ^ D1 ^ D2 (1 трёхвходовый XOR!)
        c.loadLevel(Levels.ALL[12], true);
        wireH(c, 0, 4, 1);
        c.setCell(4, 2, Circuit.T_WIRE, 0);
        wireH(c, 0, 3, 3);
        wireH(c, 0, 4, 5);
        c.setCell(4, 4, Circuit.T_WIRE, 0);
        c.setCell(4, 3, Circuit.T_XOR, Circuit.DIR_R);
        wireH(c, 5, 9, 3);
    }

    private static void solve14MiniAlu(Circuit c) {
        // B0(0,1), B1(0,3), OP(0,5) -> Y0(9,2)=B0^OP, Y1(9,5)=B1^OP
        // Чётные ряды 0, 2, 4, 6 полностью разведены (нечётные 1, 3, 5 — изоляция)!
        c.loadLevel(Levels.ALL[13], true);
        // B0 -> ряд 0 (0..6) -> сверху в (6,1) XOR(R) -> (7,1),(8,1),(8,2),(9,2)
        c.setCell(0, 1, Circuit.T_WIRE, 0);
        wireH(c, 0, 6, 0);
        c.setCell(6, 1, Circuit.T_XOR, Circuit.DIR_R);
        wireH(c, 7, 8, 1);
        wireH(c, 8, 9, 2);
        // B1 -> (0,3),(1,3),(1,4),(2,4),(3,4)CROSS(H),(4..6,4) -> сверху в (6,5) XOR(R) -> (7..9,5)
        wireH(c, 0, 1, 3);
        wireH(c, 1, 2, 4);
        c.setCell(3, 4, Circuit.T_CROSS, 0);
        wireH(c, 4, 6, 4);
        c.setCell(6, 5, Circuit.T_XOR, Circuit.DIR_R);
        wireH(c, 7, 9, 5);
        // OP -> ряд 6 (0..6) -> снизу в (6,5) XOR(R), ветка вверх по x=3 через (3,4)CROSS(V) -> ряд 2 (3..6) -> снизу в (6,1) XOR(R)
        c.setCell(0, 5, Circuit.T_WIRE, 0);
        wireH(c, 0, 6, 6);
        c.setCell(3, 5, Circuit.T_WIRE, 0);
        c.setCell(3, 3, Circuit.T_WIRE, 0);
        wireH(c, 3, 6, 2);
    }
}
