package games.voxel;

/**
 * Таблица блоков и вещей «Тверди». Блок в мире - один байт (id 0..N-1). Вещь в сумке - тот же id
 * для блоков, а у вещей, которые не ставятся (уголь, медь, самоцвет, инструменты), id от 32.
 * Свойства - массивы по id.
 */
final class Blk {
    static final int AIR = 0, GRASS = 1, DIRT = 2, STONE = 3, SAND = 4, WATER = 5, LOG = 6, LEAVES = 7,
            PLANKS = 8, BRICK = 9, COAL = 10, COPPER = 11, GEM = 12, BEDROCK = 13, GLOW = 14, SNOW = 15,
            GRAVEL = 16, BENCH = 17, LAMP = 18, SPROUT = 19, BOWL = 20, FIRE = 21;
    /** Число видов блоков. */
    static final int N = 22;
    /** Вещи, которые не ставятся: материалы и инструменты. */
    static final int COALI = 32, CUI = 33, GEMI = 34, CHOP = 40, PICK = 41, DRILL = 42;
    /** Размер пространства id вещей. */
    static final int ITEMS = 48;

    static final String[] NAME = new String[ITEMS];

    static {
        String[] b = {
            "Пусто", "Дёрн", "Земля", "Камень", "Песок", "Вода", "Бревно", "Листва",
            "Доски", "Кирпич", "Угольная жила", "Медная жила", "Самоцветная жила", "Основа", "Светокамень", "Снег",
            "Галька", "Верстак", "Лампа", "Росток", "Чаша маяка", "Огонь маяка",
        };
        System.arraycopy(b, 0, NAME, 0, b.length);
        NAME[COALI] = "Уголь";
        NAME[CUI] = "Медь";
        NAME[GEMI] = "Самоцвет";
        NAME[CHOP] = "Рубило";
        NAME[PICK] = "Кайло";
        NAME[DRILL] = "Бур";
    }

    /** Панель песочницы (8 слотов, без счёта). */
    static final int[] HOT = {STONE, DIRT, PLANKS, BRICK, SAND, LOG, LEAVES, GLOW};

    /** Материал для скорости слома: мягкое, дерево, камень, руда, самоцвет, не ломается. */
    static final int M_SOFT = 0, M_WOOD = 1, M_STONE = 2, M_ORE = 3, M_GEM = 4, M_NEVER = 5;
    static final byte[] MAT = {
        M_NEVER, M_SOFT, M_SOFT, M_STONE, M_SOFT, M_NEVER, M_WOOD, M_SOFT,
        M_WOOD, M_STONE, M_STONE, M_ORE, M_GEM, M_NEVER, M_STONE, M_SOFT,
        M_SOFT, M_WOOD, M_WOOD, M_SOFT, M_NEVER, M_NEVER,
    };

    private Blk() {
    }

    /** Твёрдый: тело не проходит (вода и воздух - проходят). */
    static boolean solid(int b) {
        return b != AIR && b != WATER;
    }

    /** Луч прицела задевает блок (воду и воздух пролетает). */
    static boolean pickable(int b) {
        return b != AIR && b != WATER;
    }

    /** Светит сам: лампа, светокамень, огонь маяка (светят ночью и не темнеют в тени). */
    static boolean emits(int b) {
        return b == GLOW || b == LAMP || b == FIRE;
    }

    /** Сыпется вниз, если под ним пусто или вода. */
    static boolean falls(int b) {
        return b == SAND || b == GRAVEL;
    }

    /** Вещь - блок, который можно поставить. */
    static boolean placeable(int id) {
        return id > 0 && id < N && id != WATER && id != BEDROCK && id != BOWL;
    }

    static boolean tool(int id) {
        return id >= CHOP && id <= DRILL;
    }

    /** Что падает в сумку при сломе (0 - ничего; листва - отдельно: росток через раз). */
    static int drop(int b) {
        switch (b) {
            case GRASS: return DIRT;
            case COAL: return COALI;
            case COPPER: return CUI;
            case GEM: return GEMI;
            case LEAVES: return 0;
            default:
        }
        return MAT[b] == M_NEVER ? 0 : b;
    }
}
