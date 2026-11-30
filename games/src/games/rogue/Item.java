package games.rogue;

/**
 * Вещь: вид (kind), подвид (sub - индекс в таблицах), количество (num: золото или стопка
 * зелий/свитков), заточка (plus) и место на полу (x, y; в сумке не используется).
 */
final class Item {
    static final int GOLD = 0, POTION = 1, SCROLL = 2, WEAPON = 3, ARMOR = 4, FLOWER = 5, RING = 6, NEEDLE = 7;

    static final String[] WNAME = {"Нож", "Кистень", "Топор", "Булава", "Меч", "Секира"};
    static final int[] WMIN = {1, 2, 2, 3, 3, 4};
    static final int[] WMAX = {4, 5, 7, 7, 9, 11};
    static final int[] WDEPTH = {1, 2, 3, 4, 6, 8};

    static final String[] ANAME = {"Стёганка", "Кожанка", "Кольчуга", "Колонтарь", "Латы"};
    static final int[] AVAL = {1, 2, 3, 4, 6};
    static final int[] ADEPTH = {1, 2, 4, 6, 8};

    /** Зелья: опознанное имя, краткое действие, частота. */
    static final String[] PNAME = {"Живая вода", "Зелье силы", "Зелье крепости", "Яд",
        "Сонное зелье", "Зелье зоркости"};
    static final String[] PDESC = {"лечит раны и яд", "навсегда +1 сила", "+4 к здоровью",
        "отравляет", "усыпляет", "чуять всех чудищ"};
    static final int[] PW = {35, 8, 12, 15, 12, 18};
    /** Цвета неопознанных зелий: прилагательное и цвет на экране. */
    static final String[] PCOLOR = {"Алое", "Синее", "Зелёное", "Жёлтое", "Бурое", "Мутное"};
    static final int[] PRGB = {0xE02828, 0x3060FF, 0x30C040, 0xF0D020, 0x986030, 0xA0A8B0};

    static final String[] SNAME = {"Свиток карты", "Свиток переноса", "Свиток страха",
        "Свиток опознания", "Свиток заточки", "Свиток грозы", "Свиток оберега"};
    static final String[] SDESC = {"план уровня", "прыжок вдаль", "пугает чудищ",
        "опознаёт вещи", "оружие +1", "молнии в чудищ", "доспех +1, снимает порчу"};
    static final int[] SW = {18, 15, 12, 15, 12, 12, 12};

    /**
     * Кольца: опознаются надетыми (сразу или через RING_ID ходов) или свитком опознания.
     * Кольцо тяжести - с порчей: не снимается, пока не прочитан свиток оберега.
     */
    static final String[] RNAME = {"Кольцо живы", "Кольцо зоркости", "Кольцо мощи", "Кольцо тени",
        "Кольцо тяжести"};
    static final String[] RDESC = {"раны заживают вдвое быстрее", "видно на 2 клетки дальше",
        "+2 к урону", "чудища чуют и слышат хуже", "-2 к атаке, не снять"};
    static final String[] RMAT = {"Медное", "Костяное", "Янтарное", "Серебряное", "Железное"};
    static final int[] RRGB = {0xD08040, 0xE8E0C8, 0xF0A020, 0xC8D0E0, 0x8890A0};
    static final int REGEN = 0, SIGHT = 1, MIGHT = 2, SHADOW = 3, CURSE = 4, RING_ID = 60;

    int kind, sub, num = 1, plus, x, y;

    Item(int kind, int sub) {
        this.kind = kind;
        this.sub = sub;
    }

    /** Зелья и свитки одного подвида складываются в стопку. */
    boolean stacks(Item o) {
        return (kind == POTION || kind == SCROLL) && o.kind == kind && o.sub == sub;
    }
}
