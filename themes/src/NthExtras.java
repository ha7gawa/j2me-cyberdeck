import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Дополнительные элементы темы NTH 2.0 для NthBuild: мелодии (tones),
 * анимации включения и выключения (startup, shutdown), фон набора номера
 * (menu_item number_entry) и анимации открытия/закрытия (transformation_open,
 * transformation_close).
 *
 * Имена элементов и атрибутов, их порядок и формат взяты из байткода
 * Theme Studio 2.2 (themes.jar, HandsetThemeSpec):
 * - THEME_XML_ELEMENTS: colors, menu_item, wallpaper, screensaver, background,
 *   calendar_bg, radio_audio_bg, softkey_bg, wait_graphics, highlight, tones,
 *   startup, shutdown, transformation_open, transformation_close;
 * - startup/shutdown/transformation_*: main_display_graphics,
 *   second_display_graphics (второй, внешний экран раскладушки), tone, duration;
 * - tones: ringtone, msg_alert, cal_alert;
 * - XmlElement.getXmlString: элемент без заданных атрибутов не пишется,
 *   duration = 0 не пишется (IntegerItem.getValue).
 * Значения - имена файлов в корне архива; одинаковое имя - один файл.
 *
 * Пределы duration: startup/shutdown 1..65535 мс (SU_DURATION_MIN/MAX),
 * transformation 1000..10000 мс (TRANS_DURATION_MIN/MAX, TransformationInteger).
 * transformation_* - это анимация открытия/закрытия раскладушки или слайдера
 * («Flip/Slide Open Animation»), а не анимация меню; на моноблоке 3109c её
 * нечему запускать.
 *
 * Параметры командной строки (после стиля), вида ключ=значение:
 *   name=Aurora Night 9        имя темы
 *   anim=aurora                сгенерировать an_startup.gif и an_shutdown.gif
 *   startup=файл.gif           картинка или анимация включения
 *   startup_tone=файл.mid      мелодия включения
 *   startup_dur=8000           длительность, мс
 *   shutdown=..., shutdown_tone=..., shutdown_dur=...
 *   ringtone=..., msg_alert=..., cal_alert=...
 *   number_entry=aurora|файл.png   фон экрана набора номера
 *   open=файл|startup|shutdown, open_tone=..., open_dur=...
 *   close=файл|startup|shutdown, close_tone=..., close_dur=...
 */
public class NthExtras {

    /** Полноэкранная анимация: файл картинки, мелодия, длительность (мс, 0 - не задана). */
    static final class Anim {
        String img;
        String tone;
        int dur;
    }

    String name;
    final Anim startup = new Anim();
    final Anim shutdown = new Anim();
    final Anim open = new Anim();
    final Anim close = new Anim();
    String ringtone;
    String msgAlert;
    String calAlert;
    String numberEntryBg;
    String screensaver;
    /** Файлы для архива: имя в архиве - содержимое. */
    final Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();

    /** Есть ли хоть один дополнительный элемент. */
    boolean any() {
        return startup.img != null || shutdown.img != null || open.img != null
                || close.img != null || ringtone != null || msgAlert != null
                || calAlert != null || numberEntryBg != null || screensaver != null;
    }

    /** Добавить файл под его собственным именем; одно имя - одно содержимое. */
    String addFile(String path) throws Exception {
        File f = new File(path);
        return put(f.getName(), Files.readAllBytes(f.toPath()));
    }

    String put(String name, byte[] data) {
        byte[] old = files.get(name);
        if (old != null && !Arrays.equals(old, data)) {
            throw new IllegalArgumentException("разные файлы с одним именем: " + name);
        }
        files.put(name, data);
        return name;
    }

    static int ms(String v, int min, int max, String key) {
        int d = Integer.parseInt(v);
        if (d < min || d > max) {
            throw new IllegalArgumentException(key + "=" + d + ": допустимо " + min + ".." + max + " мс");
        }
        return d;
    }

    /** Картинка для open/close: файл или ссылка на уже заданную startup/shutdown. */
    String image(String v) throws Exception {
        if (v.equals("startup")) {
            return need(startup.img, "startup");
        }
        if (v.equals("shutdown")) {
            return need(shutdown.img, "shutdown");
        }
        return addFile(v);
    }

    static String need(String v, String what) {
        if (v == null) {
            throw new IllegalArgumentException("сначала задайте " + what);
        }
        return v;
    }

    /** Разбор параметров ключ=значение начиная с args[from]. */
    static NthExtras parse(String[] args, int from) throws Exception {
        NthExtras e = new NthExtras();
        for (int i = from; i < args.length; i++) {
            int eq = args[i].indexOf('=');
            if (eq < 0) {
                throw new IllegalArgumentException("ожидался ключ=значение: " + args[i]);
            }
            String k = args[i].substring(0, eq);
            String v = args[i].substring(eq + 1);
            switch (k) {
                case "name": e.name = v; break;
                case "anim":
                    if (!v.equals("aurora")) {
                        throw new IllegalArgumentException("anim: известна только aurora");
                    }
                    e.startup.img = e.put("an_startup.gif", AuroraBoot.gif(AuroraBoot.startupFrames()));
                    e.shutdown.img = e.put("an_shutdown.gif", AuroraBoot.gif(AuroraBoot.shutdownFrames()));
                    break;
                case "startup": e.startup.img = e.addFile(v); break;
                case "startup_tone": e.startup.tone = e.addFile(v); break;
                case "startup_dur": e.startup.dur = ms(v, 1, 65535, k); break;
                case "shutdown": e.shutdown.img = e.addFile(v); break;
                case "shutdown_tone": e.shutdown.tone = e.addFile(v); break;
                case "shutdown_dur": e.shutdown.dur = ms(v, 1, 65535, k); break;
                case "ringtone": e.ringtone = e.addFile(v); break;
                case "msg_alert": e.msgAlert = e.addFile(v); break;
                case "cal_alert": e.calAlert = e.addFile(v); break;
                case "number_entry":
                    e.numberEntryBg = v.equals("aurora")
                            ? e.put("an_numentry.png", NthBuild.enc(AuroraBoot.numberEntryBg(), "png"))
                            : e.addFile(v);
                    break;
                case "screensaver": e.screensaver = e.addFile(v); break;
                case "open": e.open.img = e.image(v); break;
                case "open_tone": e.open.tone = e.addFile(v); break;
                case "open_dur": e.open.dur = ms(v, 1000, 10000, k); break;
                case "close": e.close.img = e.image(v); break;
                case "close_tone": e.close.tone = e.addFile(v); break;
                case "close_dur": e.close.dur = ms(v, 1000, 10000, k); break;
                default: throw new IllegalArgumentException("неизвестный ключ: " + k);
            }
        }
        // User's Guide TS 2.2, стр. 25: мелодия включения/выключения требует картинку
        if (e.startup.tone != null && e.startup.img == null
                || e.shutdown.tone != null && e.shutdown.img == null) {
            throw new IllegalArgumentException("startup_tone/shutdown_tone без картинки startup/shutdown");
        }
        return e;
    }

    static String xml(String s) {
        return s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /**
     * Элемент в формате Theme Studio (XmlElement.getXmlString): каждый атрибут
     * с новой строки через два таба, в конце « />»; без атрибутов - ничего.
     */
    static void element(StringBuilder x, String tag, String... kv) {
        StringBuilder e = new StringBuilder("\t<").append(tag);
        boolean any = false;
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] != null) {
                e.append("\n\t\t").append(kv[i]).append("=\"").append(xml(kv[i + 1])).append('"');
                any = true;
            }
        }
        if (any) {
            x.append(e).append(" />\n");
        }
    }

    static void anim(StringBuilder x, String tag, Anim a) {
        element(x, tag, "main_display_graphics", a.img, "tone", a.tone,
                "duration", a.dur == 0 ? null : Integer.toString(a.dur));
    }

    /** Дописать menu_item number_entry (после остальных menu_item). */
    void appendMenuItems(StringBuilder x) {
        if (numberEntryBg != null) {
            x.append("\t<menu_item\n\t\titem_id=\"number_entry\"\n\t\tapp_specific_bg=\"")
             .append(xml(numberEntryBg)).append("\" />\n");
        }
    }

    /** Дописать tones, startup, shutdown, transformation_* (после highlight). */
    void appendElements(StringBuilder x) {
        element(x, "tones", "ringtone", ringtone, "msg_alert", msgAlert, "cal_alert", calAlert);
        anim(x, "startup", startup);
        anim(x, "shutdown", shutdown);
        anim(x, "transformation_open", open);
        anim(x, "transformation_close", close);
    }
}
