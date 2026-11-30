package sprav;

import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;

/**
 * Запись голоса, показ видео и работа с файлами на карте памяти (JSR-135 + JSR-75).
 * Реализация (TgMediaImpl) есть только в NokiaChat; GwUi находит её по имени класса.
 */
interface TgMedia {

    /** Чем кончилась запись: data == null - отменили или не вышло (why - почему). */
    interface Recorded {
        void recorded(byte[] data, String type, int secs, String why);
    }

    /** Результат выбора файла: url == null - отмена. */
    interface FilePicked {
        void picked(String url, String name, long size);
    }

    /** Потоковое чтение файла с телефона (одно открытие FileConnection на всю отправку). */
    interface FileReader {
        int read(byte[] buf) throws Exception;
        void close();
    }

    /** Потоковая запись на карту памяти кусками по 512 байт (одно открытие FileConnection). */
    interface FileWriter {
        void write(byte[] buf, int off, int len) throws Exception;
        String path();
        void close();
    }

    /** Записать голос с микрофона (не дольше maxSecs) и отдать результат в done. */
    void record(Display display, int maxSecs, Recorded done);

    /** Что телефон сообщает о записи и каким способом получилось. */
    String info();

    /** Показать видео на весь экран; любая клавиша - стоп и back.run(). */
    void playVideo(Display display, byte[] buf, int off, int len, String type, Runnable back) throws Exception;

    /** Открыть выбор файла (карта памяти и память телефона, в т.ч. «Записи» диктофона). */
    void pickFile(Display display, Displayable backScreen, FilePicked done);

    /** Открыть выбранный файл для потокового чтения кусками. */
    FileReader openRead(String url) throws Exception;

    /** Создать файл на карте памяти в папке Downloads/ (или в корне карты) для потоковой записи. */
    FileWriter openCardSave(String fileName) throws Exception;

    /** Создать файл на карте памяти в указанной подпапке (например, Books или Downloads). */
    FileWriter openCardSave(String subDir, String fileName) throws Exception;
}
