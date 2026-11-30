package games.circuit;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Печатная плата 10x8, симулятор цифровой электроники (комбинационная + DFF),
 * детектор короткого замыкания и генерации, буфер осциллографа и тестер уровней.
 * 0 float, 0 new в simulateTick(), propagate() и runTest()!
 */
final class Circuit {

    static final int W = 10;
    static final int H = 8;
    static final int N = W * H; // 80 ячеек
    static final int MAX_NODES = N * 2; // 160 узлов (CROSS имеет гор. и верт. узлы)

    // Типы элементов
    static final byte T_EMPTY = 0;
    static final byte T_WIRE = 1;
    static final byte T_CROSS = 2;
    static final byte T_VCC = 3;
    static final byte T_NOT = 4;
    static final byte T_AND = 5;
    static final byte T_OR = 6;
    static final byte T_XOR = 7;
    static final byte T_NAND = 8;
    static final byte T_DFF = 9;
    static final int TYPE_COUNT = 10;

    // Направления (0=вправо, 1=вниз, 2=влево, 3=вверх)
    static final int DIR_R = 0;
    static final int DIR_D = 1;
    static final int DIR_L = 2;
    static final int DIR_U = 3;

    static final int[] DX = {1, 0, -1, 0};
    static final int[] DY = {0, 1, 0, -1};

    // Уровни сигнала
    static final byte SIG_NONE = -1; // не подключено (Z)
    static final byte SIG_LOW = 0;   // LOW (0)
    static final byte SIG_HIGH = 1;  // HIGH (1)
    static final byte SIG_ERR = 2;   // КЗ / цикл / конфликт

    static final int HIST = 16; // длина окна осциллографа
    private static final int MAX_ITER = 24;

    // Состояние платы
    final byte[] type = new byte[N];
    final byte[] dir = new byte[N];

    // Топология цепей (пересчитывается только при изменении платы)
    final int[] netId = new int[MAX_NODES];
    private final int[] bfsQ = new int[MAX_NODES];
    int netCount;
    private boolean netsDirty = true;

    // Состояние симуляции (все массивы выделены один раз)
    final byte[] netVal = new byte[MAX_NODES];
    final byte[] gateOut = new byte[N];
    private final byte[] gateNew = new byte[N];
    final byte[] dffQ = new byte[N];
    private final byte[] dffNext = new byte[N];

    // Входы / выходы платы
    final byte[] inVal = new byte[3];
    final byte[] outVal = new byte[2];
    final byte[] manualIn = new byte[3]; // тумблеры в Песочнице
    boolean hasError;
    boolean hasShort;
    boolean hasLoop;

    // История осциллографа (кольцевой или линейный буфер до HIST тактов)
    final byte[][] histIn = new byte[3][HIST];
    final byte[][] histOut = new byte[2][HIST];
    final byte[][] histGoal = new byte[2][HIST];
    final byte[] histErr = new byte[HIST];
    int histLen;
    int tick;

    // Результаты проверки уровня
    boolean testDone;
    boolean testPassed;
    int failTick = -1;
    int failPin = -1;
    int gateCount;
    int wireCount;

    Levels.Level level = Levels.ALL[0];

    Circuit() {
        loadLevel(Levels.ALL[0], true);
    }

    /** Является ли элемент активным вентилем / источником (идёт в зачёт минимума элементов). */
    static boolean isActiveGate(int t) {
        return t >= T_VCC && t <= T_DFF;
    }

    /** Принимает ли элемент сигнал на входы с 3 сторон (все кроме выхода). */
    static boolean isMultiInput(int t) {
        return t == T_AND || t == T_OR || t == T_XOR || t == T_NAND;
    }

    /** Имеет ли элемент 1 вход (с тыльной стороны backSide) и 1 выход (outSide). */
    static boolean isSingleInput(int t) {
        return t == T_NOT || t == T_DFF;
    }

    /** Является ли элемент драйвером (выдаёт сигнал на outSide). */
    static boolean isDriver(int t) {
        return t >= T_VCC && t <= T_DFF;
    }

    void loadLevel(Levels.Level lv, boolean clearBoard) {
        level = lv;
        if (clearBoard) {
            clear();
        } else {
            netsDirty = true;
            recountParts();
            resetSim();
        }
    }

    void clear() {
        for (int i = 0; i < N; i++) {
            type[i] = T_EMPTY;
            dir[i] = DIR_R;
        }
        netsDirty = true;
        recountParts();
        resetSim();
    }

    void setCell(int x, int y, int t, int d) {
        if (x < 0 || x >= W || y < 0 || y >= H) {
            return;
        }
        int idx = y * W + x;
        type[idx] = (byte) t;
        dir[idx] = (byte) (d & 3);
        netsDirty = true;
        testDone = false;
        testPassed = false;
        recountParts();
        propagate();
        recordCurrentAtLast();
    }

    void rotateCell(int x, int y) {
        if (x < 0 || x >= W || y < 0 || y >= H) {
            return;
        }
        int idx = y * W + x;
        if (type[idx] == T_EMPTY || type[idx] == T_WIRE || type[idx] == T_CROSS) {
            return;
        }
        dir[idx] = (byte) ((dir[idx] + 1) & 3);
        netsDirty = true;
        testDone = false;
        testPassed = false;
        propagate();
        recordCurrentAtLast();
    }

    void toggleManualIn(int pin) {
        if (pin < 0 || pin >= 3) {
            return;
        }
        manualIn[pin] = (byte) (manualIn[pin] == 0 ? 1 : 0);
        if (level.sandbox) {
            inVal[pin] = manualIn[pin];
            propagate();
            recordCurrentAtLast();
        }
    }

    void recountParts() {
        int g = 0;
        int w = 0;
        for (int i = 0; i < N; i++) {
            int t = type[i];
            if (isActiveGate(t)) {
                g++;
            } else if (t == T_WIRE || t == T_CROSS) {
                w++;
            }
        }
        gateCount = g;
        wireCount = w;
    }

    /** Индекс входного пина в строке y (0..2) или -1. */
    int inputPinAtRow(int y) {
        int[] rows = level.inRow;
        for (int i = 0; i < rows.length; i++) {
            if (rows[i] == y) {
                return i;
            }
        }
        return -1;
    }

    /** Индекс выходного пина в строке y (0..1) или -1. */
    int outputPinAtRow(int y) {
        int[] rows = level.outRow;
        for (int i = 0; i < rows.length; i++) {
            if (rows[i] == y) {
                return i;
            }
        }
        return -1;
    }

    /** Перестроить связные цепи (проводники и изолированные мосты CROSS) без выделения памяти. */
    void rebuildNets() {
        if (!netsDirty) {
            return;
        }
        netsDirty = false;
        for (int i = 0; i < MAX_NODES; i++) {
            netId[i] = -1;
        }
        netCount = 0;
        for (int u = 0; u < MAX_NODES; u++) {
            if (netId[u] >= 0) {
                continue;
            }
            int cell = u < N ? u : u - N;
            int t = type[cell];
            if (u < N) {
                if (t != T_WIRE && t != T_CROSS) {
                    continue;
                }
            } else {
                if (t != T_CROSS) {
                    continue;
                }
            }
            int id = netCount++;
            int head = 0;
            int tail = 0;
            netId[u] = id;
            bfsQ[tail++] = u;
            while (head < tail) {
                int cur = bfsQ[head++];
                int c = cur < N ? cur : cur - N;
                int ct = type[c];
                int cx = c % W;
                int cy = c / W;
                boolean vertOnly = cur >= N; // вертикальная ветка CROSS
                boolean horizOnly = (cur < N && ct == T_CROSS);
                for (int d = 0; d < 4; d++) {
                    if (horizOnly && (d == DIR_U || d == DIR_D)) {
                        continue;
                    }
                    if (vertOnly && (d == DIR_L || d == DIR_R)) {
                        continue;
                    }
                    int nx = cx + DX[d];
                    int ny = cy + DY[d];
                    if (nx < 0 || nx >= W || ny < 0 || ny >= H) {
                        continue;
                    }
                    int nc = ny * W + nx;
                    int nt = type[nc];
                    int nextNode = -1;
                    if (nt == T_WIRE) {
                        nextNode = nc;
                    } else if (nt == T_CROSS) {
                        nextNode = (d == DIR_L || d == DIR_R) ? nc : (N + nc);
                    }
                    if (nextNode >= 0 && netId[nextNode] < 0) {
                        netId[nextNode] = id;
                        bfsQ[tail++] = nextNode;
                    }
                }
            }
        }
    }

    /** Сбросить симуляцию к такту 0 (все DFF обнулены). */
    void resetSim() {
        rebuildNets();
        tick = 0;
        histLen = 0;
        testDone = false;
        testPassed = false;
        failTick = -1;
        failPin = -1;
        for (int i = 0; i < N; i++) {
            dffQ[i] = SIG_LOW;
            dffNext[i] = SIG_LOW;
            gateOut[i] = SIG_LOW;
        }
        applyInputsForTick(0);
        propagate();
        pushHistory();
    }

    /** Сделать 1 такт вперёд (защёлкнуть DFF, сменить входы, пересчитать схему, записать в осциллограф). */
    void stepTick() {
        rebuildNets();
        // 1. Защёлкнуть D-триггеры с установившихся значений предыдущего такта
        for (int i = 0; i < N; i++) {
            if (type[i] == T_DFF) {
                byte d = dffNext[i];
                dffQ[i] = (d == SIG_HIGH) ? SIG_HIGH : SIG_LOW;
            }
        }
        tick++;
        int vecTick = level.sandbox ? 0 : (tick % level.ticks);
        if (!level.sandbox && tick >= level.ticks) {
            // Зацикливание на 0 в живом режиме: сбрасываем DFF на границе цикла, чтобы цикл повторялся чисто
            tick = 0;
            for (int i = 0; i < N; i++) {
                dffQ[i] = SIG_LOW;
            }
            vecTick = 0;
        }
        applyInputsForTick(vecTick);
        propagate();
        pushHistory();
    }

    /** Полная проверка уровня по всем тактам с начала (tick = 0 .. level.ticks - 1). */
    boolean runTest() {
        if (level.sandbox) {
            resetSim();
            testDone = true;
            testPassed = !hasError;
            return testPassed;
        }
        rebuildNets();
        tick = 0;
        histLen = 0;
        testDone = true;
        testPassed = true;
        failTick = -1;
        failPin = -1;
        for (int i = 0; i < N; i++) {
            dffQ[i] = SIG_LOW;
            dffNext[i] = SIG_LOW;
            gateOut[i] = SIG_LOW;
        }
        int total = level.ticks;
        for (int t = 0; t < total; t++) {
            if (t > 0) {
                for (int i = 0; i < N; i++) {
                    if (type[i] == T_DFF) {
                        byte d = dffNext[i];
                        dffQ[i] = (d == SIG_HIGH) ? SIG_HIGH : SIG_LOW;
                    }
                }
            }
            tick = t;
            applyInputsForTick(t);
            propagate();
            pushHistory();
            if (hasError && testPassed) {
                testPassed = false;
                failTick = t;
                failPin = -1;
            }
            for (int p = 0; p < level.numOut; p++) {
                int exp = level.expectedOut(p, t);
                if (outVal[p] != exp) {
                    if (testPassed) {
                        testPassed = false;
                        failTick = t;
                        failPin = p;
                    }
                }
            }
        }
        return testPassed;
    }

    private void applyInputsForTick(int t) {
        if (level.sandbox) {
            for (int p = 0; p < 3; p++) {
                inVal[p] = manualIn[p];
            }
        } else {
            for (int p = 0; p < 3; p++) {
                inVal[p] = (byte) (p < level.numIn ? level.expectedIn(p, t) : 0);
            }
        }
    }

    /** Релаксация комбинационной части схемы до установившегося состояния (0 new). */
    void propagate() {
        rebuildNets();
        hasError = false;
        hasShort = false;
        hasLoop = false;

        // Детерминированное начальное состояние выходов вентилей
        for (int i = 0; i < N; i++) {
            int t = type[i];
            if (t == T_VCC) {
                gateOut[i] = SIG_HIGH;
            } else if (t == T_DFF) {
                gateOut[i] = dffQ[i];
            } else {
                gateOut[i] = SIG_LOW;
            }
        }

        boolean converged = false;
        for (int iter = 0; iter < MAX_ITER; iter++) {
            computeNets();
            boolean changed = false;
            for (int i = 0; i < N; i++) {
                int t = type[i];
                if (t == T_NOT || isMultiInput(t)) {
                    byte v = evalGate(i, t);
                    gateNew[i] = v;
                    if (v != gateOut[i]) {
                        changed = true;
                    }
                } else {
                    gateNew[i] = gateOut[i];
                }
            }
            for (int i = 0; i < N; i++) {
                gateOut[i] = gateNew[i];
            }
            if (!changed) {
                converged = true;
                break;
            }
        }

        if (!converged) {
            // Обнаружен комбинационный цикл (например, кольцо NOT -> NOT)
            hasLoop = true;
            hasError = true;
            computeNets();
            for (int i = 0; i < N; i++) {
                int t = type[i];
                if (t == T_NOT || isMultiInput(t)) {
                    byte v = evalGate(i, t);
                    if (v != gateOut[i]) {
                        gateOut[i] = SIG_ERR;
                    }
                }
            }
            computeNets();
            // Один проход распространения ERR
            for (int i = 0; i < N; i++) {
                int t = type[i];
                if (t == T_NOT || isMultiInput(t)) {
                    byte v = evalGate(i, t);
                    if (v == SIG_ERR) {
                        gateOut[i] = SIG_ERR;
                    }
                }
            }
        }

        computeNets();

        // Проверка ошибок в цепях и вентилях
        for (int k = 0; k < netCount; k++) {
            if (netVal[k] == SIG_ERR) {
                hasError = true;
            }
        }
        for (int i = 0; i < N; i++) {
            int t = type[i];
            if (isDriver(t) && gateOut[i] == SIG_ERR) {
                hasError = true;
            }
            if (t == T_DFF) {
                int back = (dir[i] + 2) & 3;
                byte d = readSide(i % W, i / W, back);
                if (d == SIG_ERR) {
                    hasError = true;
                    dffNext[i] = SIG_LOW;
                } else {
                    dffNext[i] = (d == SIG_HIGH) ? SIG_HIGH : SIG_LOW;
                }
            }
        }

        // Вычисляем выходные пины справа
        for (int p = 0; p < 2; p++) {
            outVal[p] = SIG_NONE;
        }
        for (int p = 0; p < level.numOut; p++) {
            int row = level.outRow[p];
            int c = row * W + (W - 1);
            int ct = type[c];
            if (ct == T_WIRE || ct == T_CROSS) {
                int nid = netId[c];
                outVal[p] = nid >= 0 ? netVal[nid] : SIG_NONE;
            } else if (isDriver(ct) && dir[c] == DIR_R) {
                outVal[p] = gateOut[c];
            } else {
                outVal[p] = SIG_NONE;
            }
        }
    }

    private void computeNets() {
        for (int k = 0; k < netCount; k++) {
            netVal[k] = SIG_NONE;
        }
        // Входные пины слева
        for (int p = 0; p < level.numIn; p++) {
            int c = level.inRow[p] * W;
            int ct = type[c];
            if (ct == T_WIRE || ct == T_CROSS) {
                int nid = netId[c];
                if (nid >= 0) {
                    driveNet(nid, inVal[p]);
                }
            }
        }
        // Выходы активных компонентов
        for (int i = 0; i < N; i++) {
            int t = type[i];
            if (!isDriver(t)) {
                continue;
            }
            int d = dir[i];
            int nx = (i % W) + DX[d];
            int ny = (i / W) + DY[d];
            if (nx < 0 || nx >= W || ny < 0 || ny >= H) {
                continue;
            }
            int nc = ny * W + nx;
            int nt = type[nc];
            int nid = -1;
            if (nt == T_WIRE) {
                nid = netId[nc];
            } else if (nt == T_CROSS) {
                nid = (d == DIR_L || d == DIR_R) ? netId[nc] : netId[N + nc];
            }
            if (nid >= 0) {
                driveNet(nid, gateOut[i]);
            }
        }
    }

    private void driveNet(int nid, byte sig) {
        if (sig == SIG_NONE) {
            return;
        }
        byte cur = netVal[nid];
        if (cur == SIG_NONE) {
            netVal[nid] = sig;
        } else if (cur != sig) {
            netVal[nid] = SIG_ERR;
            hasShort = true;
            hasError = true;
        }
    }

    /** Прочитать сигнал, входящий в ячейку (x, y) со стороны side (0=R,1=D,2=L,3=U). */
    byte readSide(int x, int y, int side) {
        if (x == 0 && side == DIR_L) {
            int p = inputPinAtRow(y);
            if (p >= 0) {
                return inVal[p];
            }
            return SIG_NONE;
        }
        int nx = x + DX[side];
        int ny = y + DY[side];
        if (nx < 0 || nx >= W || ny < 0 || ny >= H) {
            return SIG_NONE;
        }
        int nc = ny * W + nx;
        int nt = type[nc];
        if (nt == T_WIRE) {
            int nid = netId[nc];
            return nid >= 0 ? netVal[nid] : SIG_NONE;
        }
        if (nt == T_CROSS) {
            int nid = (side == DIR_L || side == DIR_R) ? netId[nc] : netId[N + nc];
            return nid >= 0 ? netVal[nid] : SIG_NONE;
        }
        if (isDriver(nt) && dir[nc] == ((side + 2) & 3)) {
            return gateOut[nc];
        }
        return SIG_NONE;
    }

    private byte evalGate(int idx, int t) {
        int x = idx % W;
        int y = idx / W;
        int d = dir[idx];
        int back = (d + 2) & 3;
        if (t == T_NOT) {
            byte a = readSide(x, y, back);
            if (a == SIG_ERR) {
                return SIG_ERR;
            }
            return (a == SIG_HIGH) ? SIG_LOW : SIG_HIGH;
        }
        // 2/3-входовые вентили: читаем все 3 стороны кроме выхода
        int cnt = 0;
        int andAcc = 1;
        int orAcc = 0;
        int xorAcc = 0;
        for (int s = 0; s < 4; s++) {
            if (s == d) {
                continue;
            }
            byte v = readSide(x, y, s);
            if (v == SIG_ERR) {
                return SIG_ERR;
            }
            if (v != SIG_NONE) {
                int b = (v == SIG_HIGH) ? 1 : 0;
                cnt++;
                andAcc &= b;
                orAcc |= b;
                xorAcc ^= b;
            }
        }
        if (t == T_AND) {
            return (cnt >= 2 && andAcc == 1) ? SIG_HIGH : SIG_LOW;
        }
        if (t == T_OR) {
            return (cnt >= 1 && orAcc == 1) ? SIG_HIGH : SIG_LOW;
        }
        if (t == T_XOR) {
            return (cnt >= 1 && xorAcc == 1) ? SIG_HIGH : SIG_LOW;
        }
        if (t == T_NAND) {
            if (cnt == 0) {
                return SIG_HIGH;
            }
            return (andAcc == 1) ? SIG_LOW : SIG_HIGH;
        }
        return SIG_LOW;
    }

    /** Уровень сигнала проводника в ячейке (для CROSS: horiz=true -> гор., false -> верт.). */
    byte wireSignal(int idx, boolean horiz) {
        int t = type[idx];
        if (t == T_WIRE) {
            int nid = netId[idx];
            return nid >= 0 ? netVal[nid] : SIG_NONE;
        }
        if (t == T_CROSS) {
            int nid = horiz ? netId[idx] : netId[N + idx];
            return nid >= 0 ? netVal[nid] : SIG_NONE;
        }
        return SIG_NONE;
    }

    /** Визуальное и электрическое соединение провода (x, y) со стороной side. */
    boolean wireConnects(int x, int y, int side) {
        if (x == 0 && side == DIR_L) {
            return inputPinAtRow(y) >= 0;
        }
        if (x == W - 1 && side == DIR_R) {
            return outputPinAtRow(y) >= 0;
        }
        int nx = x + DX[side];
        int ny = y + DY[side];
        if (nx < 0 || nx >= W || ny < 0 || ny >= H) {
            return false;
        }
        int nc = ny * W + nx;
        int nt = type[nc];
        if (nt == T_WIRE || nt == T_CROSS) {
            return true;
        }
        if (nt == T_VCC) {
            return dir[nc] == ((side + 2) & 3);
        }
        if (isSingleInput(nt)) {
            int nd = dir[nc];
            return nd == ((side + 2) & 3) || nd == side;
        }
        if (isMultiInput(nt)) {
            return true;
        }
        return false;
    }

    /** Есть ли физически подключённый вход на стороне side вентиля (x, y). */
    boolean gateInputConnected(int x, int y, int side) {
        if (x == 0 && side == DIR_L) {
            return inputPinAtRow(y) >= 0;
        }
        int nx = x + DX[side];
        int ny = y + DY[side];
        if (nx < 0 || nx >= W || ny < 0 || ny >= H) {
            return false;
        }
        int nc = ny * W + nx;
        int nt = type[nc];
        if (nt == T_WIRE || nt == T_CROSS) {
            return true;
        }
        return isDriver(nt) && dir[nc] == ((side + 2) & 3);
    }

    private void pushHistory() {
        int pos;
        if (histLen < HIST) {
            pos = histLen++;
        } else {
            // Сдвиг влево на 1 такт (без new!)
            for (int k = 0; k < HIST - 1; k++) {
                for (int p = 0; p < 3; p++) {
                    histIn[p][k] = histIn[p][k + 1];
                }
                for (int p = 0; p < 2; p++) {
                    histOut[p][k] = histOut[p][k + 1];
                    histGoal[p][k] = histGoal[p][k + 1];
                }
                histErr[k] = histErr[k + 1];
            }
            pos = HIST - 1;
        }
        writeHistSlot(pos);
    }

    private void recordCurrentAtLast() {
        if (histLen == 0) {
            pushHistory();
        } else {
            writeHistSlot(histLen - 1);
        }
    }

    private void writeHistSlot(int pos) {
        int vecTick = level.sandbox ? 0 : (tick % level.ticks);
        for (int p = 0; p < 3; p++) {
            histIn[p][pos] = inVal[p];
        }
        for (int p = 0; p < 2; p++) {
            histOut[p][pos] = outVal[p];
            histGoal[p][pos] = (byte) (level.sandbox ? -1 : level.expectedOut(p, vecTick));
        }
        histErr[pos] = (byte) (hasError ? 1 : 0);
    }

    /** Компактная сериализация платы: 1 байт на клетку (type в нижних 4 битах, dir в битах 4..5). */
    void saveBoard(DataOutputStream out) throws IOException {
        for (int i = 0; i < N; i++) {
            out.writeByte((type[i] & 0x0F) | ((dir[i] & 3) << 4));
        }
    }

    void loadBoard(DataInputStream in) throws IOException {
        for (int i = 0; i < N; i++) {
            int b = in.readByte() & 0xFF;
            int t = b & 0x0F;
            int d = (b >> 4) & 3;
            type[i] = (byte) (t >= 0 && t < TYPE_COUNT ? t : T_EMPTY);
            dir[i] = (byte) d;
        }
        netsDirty = true;
        recountParts();
        resetSim();
    }

    /** Упаковать плату в массив из N байт (для кэша уровней в Progress). */
    void packTo(byte[] dst) {
        for (int i = 0; i < N; i++) {
            dst[i] = (byte) ((type[i] & 0x0F) | ((dir[i] & 3) << 4));
        }
    }

    void unpackFrom(byte[] src) {
        if (src == null || src.length < N) {
            clear();
            return;
        }
        for (int i = 0; i < N; i++) {
            int b = src[i] & 0xFF;
            int t = b & 0x0F;
            int d = (b >> 4) & 3;
            type[i] = (byte) (t >= 0 && t < TYPE_COUNT ? t : T_EMPTY);
            dir[i] = (byte) d;
        }
        netsDirty = true;
        recountParts();
        resetSim();
    }
}
