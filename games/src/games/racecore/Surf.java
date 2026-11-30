package games.racecore;

/**
 * Покрытия: сцепление, форма шины, сопротивление качению, цвета. Числа 16.16.
 *
 * MU - пик сцепления (доля веса, которую шина может отдать силой);
 * PEAK - угол увода (рад), при котором сила максимальна: на рыхлом пик позже и шире;
 * SLIDE - доля силы в полном скольжении (за пиком сила падает до неё): на асфальте спад резкий
 * (машина «срывается»), на гравии и снегу пологий - машина едет боком и управляется газом;
 * ROLL - сопротивление качению (доля веса): трава и сугроб тормозят сами.
 * Общие для всех гонок ядра (ралли, городская): трассы выбирают покрытия из этого списка.
 */
public final class Surf {
    public static final int ASPHALT = 0, GRAVEL = 1, MUD = 2, SNOW = 3, ICE = 4, GRASS = 5, DRIFT = 6, N = 7;

    public static final String[] NAME = {"асфальт", "гравий", "грязь", "снег", "лёд", "трава", "сугроб"};

    private static final int K = 655;   // 0.01 в 16.16 (с округлением вниз)

    public static final int[] MU = {100 * K + 36, 68 * K, 48 * K, 40 * K, 16 * K, 55 * K, 32 * K};
    public static final int[] PEAK = {10 * K, 16 * K, 18 * K, 16 * K, 10 * K, 18 * K, 18 * K};
    public static final int[] SLIDE = {70 * K, 86 * K, 85 * K, 90 * K, 85 * K, 80 * K, 85 * K};
    public static final int[] ROLL = {(15 * K) / 10, 3 * K, 7 * K, (35 * K) / 10, (12 * K) / 10, 11 * K, 18 * K};

    /** Цвет дороги (две полосы для ощущения скорости) по покрытию. */
    public static final int[] COL_A = {0x5A5C60, 0x9C8460, 0x5C4630, 0xE6ECF4, 0xB4D4EC, 0x4E7E36, 0xF4F8FC};
    public static final int[] COL_B = {0x55575B, 0x927A56, 0x54402C, 0xDCE4EE, 0xA8CCE8, 0x48762F, 0xEAF0F8};
    /** Колея / разметка (рисуется только вблизи). */
    public static final int[] COL_RUT = {0xE8E8E0, 0x7E6848, 0x46341F, 0xC4CCD8, 0x98BCDA, 0x3E6A2A, 0xD8E0EC};

    private Surf() {
    }
}
