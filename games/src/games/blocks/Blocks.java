package games.blocks;

/**
 * Таблицы блоков и предметов «Недр».
 * Блок в мире - один байт (id 0..23). Предметы, которые нельзя поставить, - id 32..44.
 * Все свойства - массивы по id: так быстрее и меньше классов, чем объект на каждый блок.
 */
final class Blocks {
    static final int AIR = 0, GRASS = 1, DIRT = 2, STONE = 3, SAND = 4, CLAY = 5, LOG = 6, LEAVES = 7,
            PLANKS = 8, COAL = 9, COPPER = 10, IRON = 11, CRYSTAL = 12, BEDROCK = 13, TORCH = 14,
            LADDER = 15, FURNACE = 16, GLASS = 17, BRICK = 18, GLOW = 19, LANTERN = 20,
            EMBER = 21, MOSS = 22, BEACON = 23;
    /** Число видов блоков. */
    static final int NB = 24;
    /** Блоков в формате сохранения версии 1 (до жаровика, мха и маяка). */
    static final int NB_V1 = 21;

    static final int STICK = 32, COAL_I = 33, GEM = 34, IRON_BAR = 35, COPPER_BAR = 36,
            PICK_WOOD = 37, PICK_STONE = 38, PICK_IRON = 39, DRILL = 40,
            EMBER_I = 41, HELMET = 42, ARMOR = 43, CLOAK = 44;
    /** Размер таблиц по id предмета. */
    static final int N = 45;
    /** Предметов в формате сохранения версии 1. */
    static final int N_V1 = 41;

    static final String[] NAME = {
        "Пусто", "Дёрн", "Земля", "Камень", "Песок", "Глина", "Ствол", "Листва", "Доски",
        "Угольная жила", "Медная руда", "Железная руда", "Самоцветная жила", "Основа", "Факел",
        "Лестница", "Печь", "Стекло", "Кирпич", "Светокамень", "Фонарь",
        "Жаровик", "Светомох", "Маяк",
        null, null, null, null, null, null, null, null,
        "Палка", "Уголь", "Самоцвет", "Железо", "Медь",
        "Деревянная кирка", "Каменная кирка", "Железная кирка", "Самоцветный бур",
        "Жар-камень", "Шахтёрская каска", "Нагрудник", "Плащ от жара",
    };

    //                                 0  1  2  3  4  5  6  7  8  9 10 11 12 13 14 15 16 17 18 19 20 21 22 23
    /** Твёрдый: тело не проходит. */
    static final byte[] SOLID = {      0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 0, 1, 0, 1};
    /** Непрозрачный: задерживает свет и небо. */
    static final byte[] OPAQUE = {     0, 1, 1, 1, 1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0};
    /** Свечение 0..7. */
    static final byte[] EMIT = {       0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 0, 6, 0, 3, 0, 0, 6, 7, 3, 2, 7};
    /** Время копания рукой в тиках; 0 - не копается. */
    static final byte[] HARD = {       0, 8, 7, 30, 6, 9, 16, 3, 14, 34, 40, 44, 56, 0, 1, 5, 30, 4, 34, 8, 4, 60, 2, 20};
    /** Какая кирка нужна: 0 - рука, 1 - деревянная, 2 - каменная, 3 - железная. */
    static final byte[] TIER = {       0, 0, 0, 1, 0, 0, 0, 0, 0, 1, 2, 2, 3, 0, 0, 0, 1, 0, 1, 0, 0, 3, 0, 1};
    /** Рисуется поверх фона (не закрывает клетку целиком). */
    static final byte[] OVERLAY = {    0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 1, 0, 0, 1, 0, 1, 1};
    /** Светится сам: рисуется ярко в любой темноте. */
    static final byte[] BRIGHT = {     0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 1, 1, 1, 1};
    /** Второй кадр анимации: факел, фонарь и печь мерцают, мох, жаровик и маяк переливаются. */
    static final byte[] ANIM = {       0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 1, 1, 1, 1};

    /** Скорость копания по уровню инструмента (10 = рука). */
    static final int[] SPEED = {10, 20, 30, 50, 80};

    private Blocks() {
    }

    static boolean solid(int b) {
        return b < NB && SOLID[b] != 0;
    }

    static boolean opaque(int b) {
        return b < NB && OPAQUE[b] != 0;
    }

    /** Что выпадает при разрушении (0 - ничего; листва решается отдельно). */
    static int drop(int b) {
        switch (b) {
            case GRASS: return DIRT;
            case COAL: return COAL_I;
            case CRYSTAL: return GEM;
            case EMBER: return EMBER_I;
            case LEAVES: return 0;
            default: return b;
        }
    }

    /** Уровень инструмента для предмета-кирки, иначе 0. */
    static int toolTier(int id) {
        switch (id) {
            case PICK_WOOD: return 1;
            case PICK_STONE: return 2;
            case PICK_IRON: return 3;
            case DRILL: return 4;
            default: return 0;
        }
    }

    /** Снаряжение: работает само, пока лежит в вещах. */
    static boolean gear(int id) {
        return id >= HELMET && id <= CLOAK;
    }

    /** Тиков на разрушение блока b инструментом уровня tier. */
    static int digTicks(int b, int tier) {
        int s = SPEED[tier];
        int t = (HARD[b] * 10 + s - 1) / s;
        return t < 1 ? 1 : t;
    }

    /** Можно ли поставить предмет как блок. */
    static boolean placeable(int id) {
        return id > 0 && id < NB && id != BEDROCK;
    }
}
