package games;

import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Gauge;
import javax.microedition.lcdui.Item;
import javax.microedition.lcdui.ItemStateListener;
import javax.microedition.rms.RecordStore;

/**
 * Общие настройки сборника игр (хранятся в RMS «gprefs») и нативный экран с ползунками:
 * подсветка (1..100%), ориентация экрана (книжная / альбом влево / альбом вправо),
 * дальность прорисовки 3D (10..16 блоков) и чувствительность поворота (50..150%).
 */
public final class Prefs {

    private static final String STORE = "gprefs";
    static final String[] ORIENT_NAMES = {"книжный", "альбом влево", "альбом вправо"};
    static final int[] DISTS = {10, 12, 14, 16};
    static final int[] SENS = {50, 75, 100, 125, 150};

    /** 0 - книжный 128x160, 1 - альбом влево 160x128, 2 - альбом вправо 160x128. */
    public static int orient = 0;
    /** Дальность видимости 3D в блоках (10..16; по умолчанию 16). */
    public static int viewDist = 16;
    /** Чувствительность поворота в % (50..150; по умолчанию 100). */
    public static int turnSens = 100;

    private static boolean loaded;

    private Prefs() {
    }

    public static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, true);
            if (rs.getNumRecords() > 0) {
                byte[] b = rs.getRecord(1);
                if (b != null && b.length >= 3) {
                    int o = b[0] & 255;
                    if (o <= 2) {
                        orient = o;
                    }
                    int d = b[1] & 255;
                    if (d >= 10 && d <= 16) {
                        viewDist = d;
                    }
                    int s = b[2] & 255;
                    if (s >= 50 && s <= 150) {
                        turnSens = s;
                    }
                }
            }
        } catch (Throwable e) {
            // настройки по умолчанию
        } finally {
            if (rs != null) {
                try {
                    rs.closeRecordStore();
                } catch (Throwable e) {
                    // ignore
                }
            }
        }
    }

    public static void save() {
        RecordStore rs = null;
        try {
            byte[] b = {(byte) orient, (byte) viewDist, (byte) turnSens};
            rs = RecordStore.openRecordStore(STORE, true);
            if (rs.getNumRecords() == 0) {
                rs.addRecord(b, 0, b.length);
            } else {
                rs.setRecord(1, b, 0, b.length);
            }
        } catch (Throwable e) {
            // не сохранилось - до выхода
        } finally {
            if (rs != null) {
                try {
                    rs.closeRecordStore();
                } catch (Throwable e) {
                    // ignore
                }
            }
        }
    }

    public static String summary() {
        return "Настройки (" + Light.level + "%, " + ORIENT_NAMES[orient] + ")";
    }

    private static int nearest(int[] arr, int v) {
        int best = arr.length - 1, bd = 999;
        for (int i = 0; i < arr.length; i++) {
            int d = arr[i] - v;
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

    /** Открыть нативный экран настроек с живыми ползунками и вернуться к back через onDone. */
    public static void show(final Display display, final Displayable back, final Runnable onDone) {
        if (display == null) {
            return;
        }
        load();
        Light.load();
        final Form f = new Form("Настройки");
        final Gauge gLight = new Gauge(Light.name(), true, Light.LEVELS.length - 1, Light.index());
        final Gauge gOrient = new Gauge("Экран: " + ORIENT_NAMES[orient], true, 2, orient);
        final Gauge gDist = new Gauge("Дальность 3D: " + viewDist + " бл.", true, DISTS.length - 1,
                nearest(DISTS, viewDist));
        final Gauge gSens = new Gauge("Поворот: " + turnSens + "%", true, SENS.length - 1,
                nearest(SENS, turnSens));
        f.append(gLight);
        f.append(gOrient);
        f.append(gDist);
        f.append(gSens);
        f.append("Альбом (160x128) пока в «Тверди»; джойстик и 2/4/6/8 поворачиваются с экраном.");
        final Command cBack = new Command("Назад", Command.BACK, 1);
        f.addCommand(cBack);
        f.setItemStateListener(new ItemStateListener() {
            public void itemStateChanged(Item item) {
                if (item == gLight) {
                    Light.setIndex(gLight.getValue());
                    gLight.setLabel(Light.name());
                } else if (item == gOrient) {
                    int v = gOrient.getValue();
                    orient = v < 0 ? 0 : v > 2 ? 2 : v;
                    gOrient.setLabel("Экран: " + ORIENT_NAMES[orient]);
                    save();
                } else if (item == gDist) {
                    int v = gDist.getValue();
                    viewDist = DISTS[v < 0 ? 0 : v >= DISTS.length ? DISTS.length - 1 : v];
                    gDist.setLabel("Дальность 3D: " + viewDist + " бл.");
                    save();
                } else if (item == gSens) {
                    int v = gSens.getValue();
                    turnSens = SENS[v < 0 ? 0 : v >= SENS.length ? SENS.length - 1 : v];
                    gSens.setLabel("Поворот: " + turnSens + "%");
                    save();
                }
            }
        });
        f.setCommandListener(new CommandListener() {
            public void commandAction(Command c, Displayable d) {
                if (onDone != null) {
                    onDone.run();
                }
                if (back != null) {
                    display.setCurrent(back);
                }
            }
        });
        display.setCurrent(f);
    }
}
