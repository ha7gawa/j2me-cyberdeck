package sprav;

import javax.microedition.rms.RecordStore;

/**
 * Яркость подсветки (Nokia UI API: DeviceControl.setLights) - главный расход батареи.
 * Уровень запоминается в RMS; если телефон сам вернул яркость (после нажатия клавиши),
 * touch() выставит её снова, но не чаще раза в 3 секунды. При выходе - restore() на 100%.
 */
final class Light {

    private Light() {
    }

    static final int[] LEVELS = {1, 3, 5, 10, 15, 20, 25, 30, 40, 50, 60, 70, 80, 90, 100};
    static int level = 100;
    private static long last;
    private static boolean loaded;

    static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            RecordStore rs = RecordStore.openRecordStore("light", true);
            if (rs.getNumRecords() > 0) {
                byte[] b = rs.getRecord(1);
                if (b != null && b.length > 0 && (b[0] & 255) >= 1 && (b[0] & 255) <= 100) {
                    level = b[0] & 255;
                }
            }
            rs.closeRecordStore();
        } catch (Throwable e) {
            // нет памяти - яркость обычная
        }
    }

    private static void save() {
        try {
            RecordStore rs = RecordStore.openRecordStore("light", true);
            byte[] b = {(byte) level};
            if (rs.getNumRecords() == 0) {
                rs.addRecord(b, 0, 1);
            } else {
                rs.setRecord(1, b, 0, 1);
            }
            rs.closeRecordStore();
        } catch (Throwable e) {
            // не сохранилось - до выхода
        }
    }

    /** Выставить текущий уровень (если подсветка приглушена). */
    static void apply() {
        last = System.currentTimeMillis();
        try {
            com.nokia.mid.ui.DeviceControl.setLights(0, level);
        } catch (Throwable e) {
            // нет Nokia UI API - ничего
        }
    }

    /** Нажатие клавиши: телефон мог вернуть яркость - выставить снова (раз в 3 с). */
    static void touch() {
        if (level < 100 && System.currentTimeMillis() - last > 3000) {
            apply();
        }
    }

    /** Ближайший индекс в LEVELS для ползунка. */
    static int index() {
        int best = LEVELS.length - 1;
        int bd = 999;
        for (int i = 0; i < LEVELS.length; i++) {
            int d = LEVELS[i] - level;
            if (d < 0) {
                d = -d;
            }
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    /** Установить уровень по индексу ползунка, сохранить и сразу применить. */
    static void setIndex(int i) {
        if (i < 0) {
            i = 0;
        } else if (i >= LEVELS.length) {
            i = LEVELS.length - 1;
        }
        level = LEVELS[i];
        save();
        apply();
    }

    /** Следующий уровень по кругу (для быстрого переключения). */
    static void next() {
        int k = index();
        level = LEVELS[(k + LEVELS.length - 1) % LEVELS.length];
        save();
        apply();
    }

    static String name() {
        return "Подсветка: " + level + "%";
    }

    /** Выход из программы: обычная яркость. */
    static void restore() {
        if (level < 100) {
            try {
                com.nokia.mid.ui.DeviceControl.setLights(0, 100);
            } catch (Throwable e) {
                // ничего
            }
        }
    }
}
