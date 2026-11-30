package games;

/** Кто добавляет проверки в самопроверку. Main создаёт GameSelfTests по имени класса,
 *  чтобы проверку одной игры (check.sh) можно было собрать без остальных игр. */
public interface SelfTestSource {
    void addTo(SelfTest t);
}
