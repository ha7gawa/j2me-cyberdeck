package sprav;

/**
 * Кто кормит читалку текстом и отвечает на её софт-клавиши. Справочник (Main) отдаёт главы книги,
 * приложение «Сеть» - страницы сайтов от шлюза.
 */
interface ReaderHost {

    /** Текст главы ch в разметке справочника (# ## - > ```). */
    String chapterText(int ch) throws Exception;

    /** Левая софт-клавиша. */
    void readerMenu();

    /** Правая софт-клавиша. */
    void closeReader();

    /** Клавиша 9. */
    void showOutline();

    /**
     * Картинка для метки «!img ref подпись» или null, пока её нет. Если её ещё нет, хозяин может
     * начать загрузку и потом вызвать ReadView.imagesChanged().
     */
    javax.microedition.lcdui.Image image(String ref);
}
