package games.circuit;

/**
 * Кампания из 14 инженерных уровней цифровой электроники + режим Песочницы.
 * Все тестовые векторы заданы битовыми масками (0 float, минимум памяти).
 */
final class Levels {

    static final int CAMPAIGN_COUNT = 14;
    static final int SANDBOX = 14;
    static final int TOTAL = 15;
    static final int MAX_TICKS = 16;

    /** Описание одного уровня / режима. */
    static final class Level {
        final int id;
        final String shortName;
        final String title;
        final int numIn;
        final int numOut;
        final int[] inRow;
        final int[] outRow;
        final String[] inName;
        final String[] outName;
        final int ticks;
        final int[] inMask;
        final int[] outMask;
        final int parGold;
        final int parSilver;
        final boolean sequential;
        final boolean sandbox;
        final String[] brief;
        final String[] hint;

        Level(int id, String shortName, String title,
              int[] inRow, String[] inName, int[] outRow, String[] outName,
              int ticks, int[] inMask, int[] outMask,
              int parGold, int parSilver, boolean sequential, boolean sandbox,
              String[] brief, String[] hint) {
            this.id = id;
            this.shortName = shortName;
            this.title = title;
            this.numIn = inRow.length;
            this.numOut = outRow.length;
            this.inRow = inRow;
            this.outRow = outRow;
            this.inName = inName;
            this.outName = outName;
            this.ticks = ticks;
            this.inMask = inMask;
            this.outMask = outMask;
            this.parGold = parGold;
            this.parSilver = parSilver;
            this.sequential = sequential;
            this.sandbox = sandbox;
            this.brief = brief;
            this.hint = hint;
        }

        int expectedIn(int pin, int tick) {
            if (pin < 0 || pin >= numIn) {
                return 0;
            }
            return (inMask[pin] >> tick) & 1;
        }

        int expectedOut(int pin, int tick) {
            if (pin < 0 || pin >= numOut) {
                return 0;
            }
            return (outMask[pin] >> tick) & 1;
        }
    }

    static final Level[] ALL = new Level[TOTAL];

    static {
        // 1. Провод и инвертор (NOT)
        ALL[0] = new Level(
            0, "Инвертор", "1. Инвертор (NOT)",
            new int[]{3}, new String[]{"I0"},
            new int[]{3}, new String[]{"O0"},
            8,
            new int[]{bits("01011001")},
            new int[]{bits("10100110")},
            1, 2, false, false,
            new String[]{
                "Инвертируйте вход I0:",
                "когда I0=0 -> O0=1,",
                "когда I0=1 -> O0=0.",
                "Поставьте элемент NOT",
                "и соедините проводом."
            },
            new String[]{
                "Таблица истинности:",
                "I0=0 -> O0=1",
                "I0=1 -> O0=0",
                "Идея: I0 -[NOT]-> O0.",
                "1/3 выбор, 5 ставить."
            }
        );

        // 2. Защита запуска (AND)
        ALL[1] = new Level(
            1, "Защита", "2. Защита (AND)",
            new int[]{2, 4}, new String[]{"I0", "I1"},
            new int[]{3}, new String[]{"O0"},
            8,
            new int[]{bits("00111100"), bits("01010110")},
            new int[]{bits("00010100")},
            1, 2, false, false,
            new String[]{
                "Пуск станка (O0=1),",
                "только если включены",
                "ОБА датчика: I0 и I1."
            },
            new String[]{
                "Таблица (AND):",
                "0,0->0  0,1->0",
                "1,0->0  1,1->1",
                "Поставьте AND в ряд 3,",
                "подведите I0 сверху,",
                "I1 снизу -> выход O0."
            }
        );

        // 3. Аварийная тревога (OR)
        ALL[2] = new Level(
            2, "Тревога", "3. Тревога (OR)",
            new int[]{2, 4}, new String[]{"I0", "I1"},
            new int[]{3}, new String[]{"O0"},
            8,
            new int[]{bits("00110100"), bits("01010010")},
            new int[]{bits("01110110")},
            1, 2, false, false,
            new String[]{
                "Сирена (O0=1) звучит,",
                "если сработал ХОТЯ БЫ",
                "один датчик (I0 или I1)."
            },
            new String[]{
                "Таблица (OR):",
                "0,0->0  0,1->1",
                "1,0->1  1,1->1",
                "Подведите I0 и I1 к",
                "элементу OR -> O0."
            }
        );

        // 4. Компаратор несовпадения (XOR)
        ALL[3] = new Level(
            3, "Компарат.", "4. Компаратор (XOR)",
            new int[]{2, 4}, new String[]{"I0", "I1"},
            new int[]{3}, new String[]{"O0"},
            8,
            new int[]{bits("00110110"), bits("01011100")},
            new int[]{bits("01101010")},
            1, 4, false, false,
            new String[]{
                "Контроль расхождения:",
                "O0=1, когда входы I0",
                "и I1 НЕ равны друг другу."
            },
            new String[]{
                "Таблица (XOR):",
                "0,0->0  0,1->1",
                "1,0->1  1,1->0",
                "Можно 1 элементом XOR",
                "или из 4 NAND (классика)."
            }
        );

        // 5. Мультиплексор 2->1 (MUX)
        ALL[4] = new Level(
            4, "MUX 2->1", "5. Мультиплексор",
            new int[]{1, 3, 5}, new String[]{"D0", "D1", "SL"},
            new int[]{3}, new String[]{"O0"},
            8,
            new int[]{bits("01010101"), bits("00110011"), bits("00001111")},
            new int[]{bits("01010011")},
            4, 6, false, false,
            new String[]{
                "Выбор канала по SL:",
                "если SL=0 -> O0 = D0,",
                "если SL=1 -> O0 = D1."
            },
            new String[]{
                "Формула MUX:",
                "O0 = (D0 & !SL)",
                "   | (D1 &  SL)",
                "Нужны: 1 NOT, 2 AND,",
                "1 OR (всего 4 вентиля)."
            }
        );

        // 6. Полусумматор (Half Adder)
        ALL[5] = new Level(
            5, "Полусумм.", "6. Полусумматор",
            new int[]{2, 5}, new String[]{"A", "B"},
            new int[]{2, 5}, new String[]{"S", "C"},
            8,
            new int[]{bits("00111100"), bits("01011010")},
            new int[]{bits("01100110"), bits("00011000")},
            2, 4, false, false,
            new String[]{
                "Основа АЛУ процессора!",
                "Сложите биты A и B:",
                "S (O0) = сумма (младш.),",
                "C (O1) = перенос."
            },
            new String[]{
                "Таблица сложения:",
                "0+0=00  0+1=01",
                "1+0=01  1+1=10 (C=1,S=0)",
                "S = A XOR B",
                "C = A AND B",
                "Используйте мост CROSS!"
            }
        );

        // 7. Мажоритарное голосование (2 из 3)
        ALL[6] = new Level(
            6, "2 из 3", "7. Голосование 2/3",
            new int[]{1, 3, 5}, new String[]{"S0", "S1", "S2"},
            new int[]{3}, new String[]{"O0"},
            8,
            new int[]{bits("01010101"), bits("00110011"), bits("00001111")},
            new int[]{bits("00010111")},
            4, 6, false, false,
            new String[]{
                "Тройное резервирование:",
                "O0=1, если минимум 2",
                "из 3 датчиков равны 1."
            },
            new String[]{
                "Формула мажоритария:",
                "O0 = (S0&S1)|(S1&S2)",
                "   | (S0&S2)",
                "3 AND + один OR",
                "(у OR до 3 входов!)."
            }
        );

        // 8. Дешифратор 2-в-2 (адресация периферии MCU)
        ALL[7] = new Level(
            7, "Дешифр.", "8. Дешифратор MCU",
            new int[]{2, 5}, new String[]{"A0", "EN"},
            new int[]{2, 5}, new String[]{"C0", "C1"},
            8,
            new int[]{bits("01010011"), bits("00111010")},
            new int[]{bits("00101000"), bits("00010010")},
            3, 5, false, false,
            new String[]{
                "Выбор чипа на шине:",
                "EN=0 -> C0=0, C1=0.",
                "EN=1, A0=0 -> C0=1.",
                "EN=1, A0=1 -> C1=1."
            },
            new String[]{
                "Логика Chip Select:",
                "C0 = EN AND (NOT A0)",
                "C1 = EN AND A0",
                "Нужны: 1 NOT, 2 AND",
                "и разветвление шин."
            }
        );

        // 9. Задержка сигнала (DFF — 1 такт)
        ALL[8] = new Level(
            8, "Задержка", "9. Задержка (DFF)",
            new int[]{3}, new String[]{"D"},
            new int[]{3}, new String[]{"Q"},
            12,
            new int[]{bits("011010011100")},
            new int[]{bits("001101001110")},
            1, 2, true, false,
            new String[]{
                "Синхронизация по CLK:",
                "выход Q должен повторять",
                "вход D с задержкой в",
                "ровно 1 такт (Q(0)=0)."
            },
            new String[]{
                "D-триггер (DFF) хранит",
                "значение входа D до",
                "следующего такта CLK.",
                "Идея: D -[DFF]-> Q.",
                "Жмите * для шага такта!"
            }
        );

        // 10. Детектор переднего фронта (Rising Edge)
        ALL[9] = new Level(
            9, "Фронт 0>1", "10. Детектор фронта",
            new int[]{3}, new String[]{"BT"},
            new int[]{3}, new String[]{"ED"},
            12,
            new int[]{bits("011101001101")},
            new int[]{bits("010001001001")},
            3, 5, true, false,
            new String[]{
                "Кнопка без автоповтора!",
                "ED=1 на 1 такт ТОЛЬКО",
                "в момент перехода BT",
                "из 0 в 1 (передн. фронт)."
            },
            new String[]{
                "Сравните BT сейчас и",
                "BT на прошлом такте:",
                "ED = BT AND !DFF(BT)",
                "Разветвите BT: прямо в",
                "AND и через DFF->NOT."
            }
        );

        // 11. Делитель частоты на 2 (T-триггер)
        ALL[10] = new Level(
            10, "Делит./2", "11. Делитель /2",
            new int[0], new String[0],
            new int[]{3}, new String[]{"F2"},
            12,
            new int[0],
            new int[]{bits("010101010101")},
            2, 4, true, false,
            new String[]{
                "Соберите T-триггер:",
                "выход F2 переключается",
                "каждый такт CLK:",
                "0, 1, 0, 1, 0, 1..."
            },
            new String[]{
                "Обратная связь DFF!",
                "Выход Q подайте на F2",
                "и через NOT верните",
                "на вход D того же DFF.",
                "Q(0)=0 -> D=1 -> Q(1)=1!"
            }
        );

        // 12. ШИМ-генератор 25% (PWM из 2-бит счётчика)
        ALL[11] = new Level(
            11, "ШИМ 25%", "12. ШИМ 25% (PWM)",
            new int[0], new String[0],
            new int[]{3}, new String[]{"PW"},
            12,
            new int[0],
            new int[]{bits("000100010001")},
            5, 8, true, false,
            new String[]{
                "Генератор импульсов:",
                "1 такт HIGH из каждых 4:",
                "0,0,0,1, 0,0,0,1...",
                "(2-битный счётчик CLK)."
            },
            new String[]{
                "Счётчик (Q1,Q0): 00..11",
                "Бит0: D0 = NOT Q0",
                "Бит1: D1 = Q1 XOR Q0",
                "Выход: PW = Q1 AND Q0",
                "На 3-м такте (11) PW=1!"
            }
        );

        // 13. Контроль чётности 3 бит (UART Parity)
        ALL[12] = new Level(
            12, "Чётность", "13. Чётность UART",
            new int[]{1, 3, 5}, new String[]{"D0", "D1", "D2"},
            new int[]{3}, new String[]{"PR"},
            8,
            new int[]{bits("01010101"), bits("00110011"), bits("00001111")},
            new int[]{bits("01101001")},
            2, 4, false, false,
            new String[]{
                "Контрольный бит UART:",
                "PR=1, если среди D0..D2",
                "НЕЧЁТНОЕ число единиц",
                "(1 или 3 единицы)."
            },
            new String[]{
                "Формула чётности:",
                "PR = D0 XOR D1 XOR D2.",
                "Два каскадных XOR",
                "(или 1 трёхвходовый XOR",
                "для рекорда в 1 элемент!)."
            }
        );

        // 14. 2-битный управляемый инвертор / мини-АЛУ
        ALL[13] = new Level(
            13, "Мини-АЛУ", "14. Мини-АЛУ 2-бит",
            new int[]{1, 3, 5}, new String[]{"B0", "B1", "OP"},
            new int[]{2, 5}, new String[]{"Y0", "Y1"},
            8,
            new int[]{bits("01010101"), bits("00110011"), bits("00001111")},
            new int[]{bits("01011010"), bits("00111100")},
            2, 6, false, false,
            new String[]{
                "Управляемый инвертор:",
                "OP=0: пропустить B0,B1.",
                "OP=1: инвертировать оба",
                "бита (для вычитания АЛУ)."
            },
            new String[]{
                "Свойство XOR:",
                "X XOR 0 = X (как есть)",
                "X XOR 1 = !X (инверсия)",
                "Идея: Y0 = B0 XOR OP,",
                "Y1 = B1 XOR OP!"
            }
        );

        // 15. Песочница (Sandbox)
        ALL[14] = new Level(
            14, "Песочн.", "Песочница (свободно)",
            new int[]{1, 3, 5}, new String[]{"I0", "I1", "I2"},
            new int[]{2, 5}, new String[]{"O0", "O1"},
            12,
            new int[]{0, 0, 0},
            new int[]{0, 0},
            0, 0, true, true,
            new String[]{
                "Свободная макетная плата!",
                "Собирайте любые схемы,",
                "счётчики и генераторы.",
                "Переключайте I0..I2:",
                "влево к клеммам + 5,",
                "или 1/2/3 в осциллографе!"
            },
            new String[]{
                "В Песочнице:",
                "*: +1 такт CLK",
                "#: сменить тумблеры",
                "0: большой осциллограф",
                "   (там 1/2/3 = I0/I1/I2)."
            }
        );
    }

    private Levels() {
    }

    /** Бит t в числе = 1, если символ s.charAt(t) == '1'. */
    private static int bits(String s) {
        int m = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '1') {
                m |= (1 << i);
            }
        }
        return m;
    }
}
