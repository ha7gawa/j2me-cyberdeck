package sprav;

import java.util.Vector;
import javax.microedition.lcdui.Alert;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Choice;
import javax.microedition.lcdui.ChoiceGroup;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Gauge;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.Item;
import javax.microedition.lcdui.ItemStateListener;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.midlet.MIDlet;

/** Справочник: меню, оглавление, библиотека, закладки, инструменты. */
public final class Main extends MIDlet implements CommandListener, ItemStateListener, ReaderHost {

    private static final int A_CONTINUE = 0;
    private static final int A_TOC = 1;
    private static final int A_LIBRARY = 2;
    private static final int A_MARKS = 3;
    private static final int A_TOOLS = 4;
    private static final int A_EXIT = 5;
    private static final int A_SELFTEST = 6;
    private static final int A_SEARCH = 7;
    private static final int A_VIEW = 8;

    private static final String[] FONT_NAMES = {"мелкий", "средний", "крупный"};
    private static final String[] ORIENT_NAMES = {
        "книжный", "альбом, телефон влево", "альбом, телефон вправо"};

    Display display;
    /** Текущая книга: встроенный справочник или книга с карты. */
    Book book;
    /** Встроенная книга: справочник или, в приложении одной книги, сама книга. */
    private Book builtin;
    /** Приложение одной книги: без справочника, библиотеки и инструментов. */
    private boolean single;
    private ReadView reader;

    private List menu;
    private int[] menuActions;
    private List sections;
    private List chapters;
    private int curSection;
    private List library;
    private Vector libraryUrls;
    private List marks;
    private List rmenu;
    private List tools;
    private List outline;
    private Vector outlineBlocks;
    // экран «Вид и яркость» (ползунки подсветки и шрифта)
    private Form viewForm;
    private Gauge gLight;
    private Gauge gFont;
    private StringItem fontSample;
    private ChoiceGroup gOpts;
    private boolean viewFromReader;

    private final Command back = new Command("Назад", Command.BACK, 1);
    private final Command del = new Command("Удалить", Command.ITEM, 2);
    private final Command saveLog = new Command("Журнал в файл", Command.SCREEN, 2);
    private final Command clearLog = new Command("Очистить журнал", Command.SCREEN, 3);

    protected void startApp() {
        if (display != null) {
            return;
        }
        display = Display.getDisplay(this);
        Store.load();
        Light.load();
        Light.apply();
        try {
            builtin = Book.load();
        } catch (Exception e) {
            // Нет встроенного справочника: это приложение одной книги.
            Vector b = Book.bundled();
            try {
                if (b.size() == 0) {
                    throw e;
                }
                builtin = Book.loadCard((String) b.elementAt(0));
                single = true;
            } catch (Exception e2) {
                Alert a = new Alert("Ошибка", "Книга не загружена: " + e2,
                        null, AlertType.ERROR);
                a.setTimeout(Alert.FOREVER);
                display.setCurrent(a);
                return;
            }
        }
        book = builtin;
        boolean onBuiltin = Store.lastBook.length() == 0
                || (builtin.url != null && builtin.url.equals(Store.lastBook));
        if (onBuiltin && Store.lastChapter >= builtin.chapters()) {
            Store.lastChapter = -1;
        }
        reader = new ReadView(this);
        showMenu();
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
        rememberPosition();
        Light.restore();
    }

    // ---------- книги ----------

    private String bookKey() {
        return book.url == null ? "" : book.url;
    }

    /** Переключиться на книгу по ключу: "" встроенная, иначе адрес файла. */
    private boolean switchBook(String key) {
        if (key.length() == 0 || (builtin.url != null && builtin.url.equals(key))) {
            book = builtin;
            return true;
        }
        if (book.url != null && book.url.equals(key)) {
            return true;
        }
        try {
            book = Book.loadCard(key);
            return true;
        } catch (Throwable e) {
            error("Книга не открылась: " + e.getMessage(), null);
            return false;
        }
    }

    private static String shortName(String url) {
        String s = url.substring(url.lastIndexOf('/') + 1);
        return s.endsWith(".txt") || s.endsWith(".spb") ? s.substring(0, s.length() - 4) : s;
    }

    private void error(String text, Displayable next) {
        Alert a = new Alert("Ошибка", text, null, AlertType.ERROR);
        a.setTimeout(Alert.FOREVER);
        if (next == null) {
            showMenu();
            next = menu;
        }
        display.setCurrent(a, next);
    }

    // ---------- главное меню ----------

    void showMenu() {
        menu = new List(single ? builtin.bookTitle : "Справочник", List.IMPLICIT);
        int[] acts = new int[9];
        int k = 0;
        if (Store.lastChapter >= 0) {
            boolean onBuiltin = Store.lastBook.length() == 0
                    || (builtin.url != null && builtin.url.equals(Store.lastBook));
            String what = onBuiltin && Store.lastChapter < builtin.chapters()
                    ? builtin.title(Store.lastChapter)
                    : shortName(Store.lastBook);
            menu.append("Продолжить: " + what, null);
            acts[k++] = A_CONTINUE;
        }
        menu.append(single ? "Оглавление" : "Справочник", null);
        acts[k++] = A_TOC;
        menu.append("Поиск по тексту", null);
        acts[k++] = A_SEARCH;
        if (!single) {
            menu.append("Книги на карте", null);
            acts[k++] = A_LIBRARY;
        }
        menu.append("Закладки (" + Store.bmLabel.size() + ")", null);
        acts[k++] = A_MARKS;
        menu.append("Вид и яркость (" + Light.level + "%)", null);
        acts[k++] = A_VIEW;
        if (!single) {
            menu.append("Инструменты", null);
            acts[k++] = A_TOOLS;
        }
        if (!single) {
            menu.append("Самопроверка", null);
            acts[k++] = A_SELFTEST;
        }
        menu.append("Выход", null);
        acts[k++] = A_EXIT;
        menuActions = acts;
        menu.setCommandListener(this);
        display.setCurrent(menu);
    }

    private void menuAction(int a) {
        switch (a) {
            case A_CONTINUE:
                if (switchBook(Store.lastBook)) {
                    if (Store.lastChapter < book.chapters()) {
                        openChapter(Store.lastChapter, Store.lastBlock);
                    } else {
                        showSections();
                    }
                }
                break;
            case A_TOC:
                book = builtin;
                showSections();
                break;
            case A_SEARCH:
                askSearch();
                break;
            case A_LIBRARY:
                showLibrary();
                break;
            case A_MARKS:
                showMarks();
                break;
            case A_VIEW:
                showViewSettings(false);
                break;
            case A_TOOLS:
                showTools();
                break;
            case A_SELFTEST: {
                SelfTest t = new SelfTest("Spravochnik", getAppProperty("MIDlet-Version"), display, menu);
                SelfTests.addCrypto(t);
                SpeedTests.add(t, true);
                SelfTests.addBook(t, builtin);
                t.addRms();
                t.addCardFile();
                t.start();
                break;
            }
            default:
                rememberPosition();
                Light.restore();
                notifyDestroyed();
                break;
        }
    }

    // ---------- библиотека ----------

    /**
     * Список книг берётся из памяти программы. Диски обходятся только
     * при первом запуске и по пункту «Искать книги заново», потому что
     * каждое обращение к файлам может вызвать вопрос о разрешении.
     */
    private void showLibrary() {
        // встроенные книги читаются без вопросов о разрешении,
        // книги с карты добавляются только после явного поиска
        libraryUrls = Book.bundled();
        for (int i = 0; i < Store.library.size(); i++) {
            Object u = Store.library.elementAt(i);
            if (!libraryUrls.contains(u)) {
                libraryUrls.addElement(u);
            }
        }
        library = new List("Библиотека", List.IMPLICIT);
        for (int i = 0; i < libraryUrls.size(); i++) {
            String u = (String) libraryUrls.elementAt(i);
            library.append((u.startsWith(Book.RES) ? "" : "[карта] ") + shortName(u), null);
        }
        library.append("[Искать книги на карте]", null);
        library.addCommand(back);
        library.setCommandListener(this);
        display.setCurrent(library);
    }

    private void emptyLibrary() {
        Alert a = new Alert("Библиотека",
                "На карте книг не найдено. Файлы *.spb копируй в папку Books "
                + "на карте памяти (E:/Books/). Если ответил «Нет» на вопрос "
                + "о доступе к файлам, поиск остановился.",
                null, AlertType.INFO);
        a.setTimeout(Alert.FOREVER);
        showLibrary();
        display.setCurrent(a, library);
    }

    private void rescanLibrary() {
        Vector found = Book.findBooks();
        Store.library.removeAllElements();
        for (int i = 0; i < found.size(); i++) {
            Store.library.addElement(found.elementAt(i));
        }
        Store.save();
    }

    // ---------- оглавление ----------

    private void showSections() {
        sections = new List(book.url == null ? "Справочник" : book.bookTitle,
                List.IMPLICIT);
        for (int s = 0; s < book.sections(); s++) {
            sections.append(book.secName(s) + " (" + book.count(s) + ")", null);
        }
        sections.addCommand(back);
        sections.setCommandListener(this);
        display.setCurrent(sections);
    }

    private void showChapters(int s) {
        curSection = s;
        chapters = new List(book.secName(s), List.IMPLICIT);
        for (int i = 0; i < book.count(s); i++) {
            chapters.append(book.title(book.first(s) + i), null);
        }
        chapters.addCommand(back);
        chapters.setCommandListener(this);
        display.setCurrent(chapters);
    }

    void openChapter(int ch, int block) {
        reader.open(ch, block);
        Store.lastBook = bookKey();
        Store.lastChapter = ch;
        Store.lastBlock = block;
        Store.save();
        display.setCurrent(reader);
    }

    private void rememberPosition() {
        if (reader != null && reader.chapter >= 0) {
            Store.lastBook = bookKey();
            Store.lastChapter = reader.chapter;
            Store.lastBlock = reader.topBlock();
            Store.save();
        }
    }

    /** Правая софт-клавиша в режиме чтения. */
    public String chapterText(int ch) throws Exception {
        return book.chapterText(ch);
    }

    public void closeReader() {
        rememberPosition();
        int ch = reader.chapter;
        for (int s = 0; s < book.sections(); s++) {
            if (ch >= book.first(s) && ch < book.first(s) + book.count(s)) {
                showChapters(s);
                chapters.setSelectedIndex(ch - book.first(s), true);
                return;
            }
        }
        showMenu();
    }

    // ---------- меню чтения ----------

    public void readerMenu() {
        rememberPosition();
        rmenu = new List(book.title(reader.chapter), List.IMPLICIT);
        rmenu.append("Читать дальше", null);
        rmenu.append("Закладка здесь", null);
        rmenu.append("Вид и яркость (" + Light.level + "%, " + FONT_NAMES[Store.fontSize] + ")", null);
        rmenu.append("Экран: " + ORIENT_NAMES[Store.orient], null);
        rmenu.append("Карта главы (7)", null);
        rmenu.append("Содержание главы (9)", null);
        rmenu.append("Следующая глава", null);
        rmenu.append("Предыдущая глава", null);
        rmenu.append("В начало главы (0)", null);
        rmenu.append("Главное меню", null);
        rmenu.addCommand(back);
        rmenu.setCommandListener(this);
        display.setCurrent(rmenu);
    }

    private void readerMenuAction(int i) {
        int ch = reader.chapter;
        switch (i) {
            case 1:
                String prefix = book.url == null ? "" : book.bookTitle + ", ";
                Store.addBookmark(bookKey(), ch, reader.topBlock(),
                        prefix + book.title(ch) + ": " + reader.topSnippet());
                toast("Закладка добавлена");
                return;
            case 2:
                showViewSettings(true);
                return;
            case 3:
                reader.changeOrient((Store.orient + 1) % 3);
                readerMenu();
                return;
            case 4:
                display.setCurrent(reader);
                reader.toggleMap();
                return;
            case 5:
                showOutline();
                return;
            case 6:
                if (ch + 1 < book.chapters()) {
                    openChapter(ch + 1, 0);
                    return;
                }
                break;
            case 7:
                if (ch > 0) {
                    openChapter(ch - 1, 0);
                    return;
                }
                break;
            case 8:
                reader.goTop();
                break;
            case 9:
                showMenu();
                return;
            default:
                break;
        }
        display.setCurrent(reader);
    }

    // ---------- экран «Вид и яркость» (ползунки) ----------

    private static Font sampleFont(int sz) {
        int[] sizes = {Font.SIZE_SMALL, Font.SIZE_MEDIUM, Font.SIZE_LARGE};
        if (sz < 0) {
            sz = 0;
        } else if (sz > 2) {
            sz = 2;
        }
        return Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, sizes[sz]);
    }

    private void showViewSettings(boolean fromReader) {
        viewFromReader = fromReader;
        viewForm = new Form("Вид и яркость");
        gLight = new Gauge(Light.name(), true, Light.LEVELS.length - 1, Light.index());
        gFont = new Gauge("Шрифт: " + FONT_NAMES[Store.fontSize], true, 2, Store.fontSize);
        fontSample = new StringItem(null, "АаБбВв 123 — образец");
        fontSample.setFont(sampleFont(Store.fontSize));
        gOpts = new ChoiceGroup("Чтение", Choice.MULTIPLE);
        gOpts.append("Тёмное оформление", null);
        gOpts.append("Плавная прокрутка", null);
        gOpts.setSelectedIndex(0, Store.dark);
        gOpts.setSelectedIndex(1, Store.smooth);
        viewForm.append(gLight);
        viewForm.append(gFont);
        viewForm.append(fontSample);
        viewForm.append(gOpts);
        viewForm.addCommand(back);
        viewForm.setCommandListener(this);
        viewForm.setItemStateListener(this);
        display.setCurrent(viewForm);
    }

    public void itemStateChanged(Item item) {
        if (item == gLight) {
            Light.setIndex(gLight.getValue());
            gLight.setLabel(Light.name());
        } else if (item == gFont) {
            int sz = gFont.getValue();
            if (sz < 0) {
                sz = 0;
            } else if (sz > 2) {
                sz = 2;
            }
            gFont.setLabel("Шрифт: " + FONT_NAMES[sz]);
            fontSample.setFont(sampleFont(sz));
            if (reader != null && reader.chapter >= 0) {
                reader.changeFont(sz);
            } else {
                Store.fontSize = sz;
                Store.save();
            }
        } else if (item == gOpts) {
            boolean dk = gOpts.isSelected(0);
            boolean sm = gOpts.isSelected(1);
            Store.smooth = sm;
            if (reader != null && reader.chapter >= 0) {
                reader.setDark(dk);
            } else {
                Store.dark = dk;
                Store.save();
            }
        }
    }

    // ---------- содержание главы ----------

    public Image image(String ref) {
        return null;                    // в главах книги картинок пока нет
    }

    public void showOutline() {
        outlineBlocks = reader.headings();
        outline = new List(book.title(reader.chapter), List.IMPLICIT);
        for (int i = 0; i < outlineBlocks.size(); i++) {
            Object[] h = (Object[]) outlineBlocks.elementAt(i);
            outline.append((String) h[0], null);
        }
        outline.addCommand(back);
        outline.setCommandListener(this);
        display.setCurrent(outline);
    }

    private void toast(String text) {
        toast2(text, reader);
    }

    private void toast2(String text, Displayable next) {
        Alert a = new Alert(null, text, null, AlertType.CONFIRMATION);
        a.setTimeout(1200);
        display.setCurrent(a, next);
    }

    // ---------- закладки ----------

    private void showMarks() {
        marks = new List("Закладки", List.IMPLICIT);
        for (int i = 0; i < Store.bmLabel.size(); i++) {
            marks.append((String) Store.bmLabel.elementAt(i), null);
        }
        if (Store.bmLabel.size() > 0) {
            marks.addCommand(del);
        }
        marks.addCommand(back);
        marks.setCommandListener(this);
        display.setCurrent(marks);
    }

    // ---------- инструменты ----------

    private void showTools() {
        int logged = ResultLog.count();
        tools = new List(logged > 0 ? "Инструменты (в журнале " + logged + ")" : "Инструменты",
                List.IMPLICIT);
        for (int i = 0; i < Tools.NAMES.length; i++) {
            tools.append(Tools.NAMES[i], null);
        }
        tools.addCommand(back);
        tools.addCommand(saveLog);
        tools.addCommand(clearLog);
        tools.setCommandListener(this);
        display.setCurrent(tools);
    }

    /** Журнал результатов - текстовым файлом на карту (папка Reports). */
    private void saveLogFile() {
        Form wait = new Form("Журнал");
        wait.append("Записываю...\nТелефон спросит разрешение на запись - ответь «Да».");
        display.setCurrent(wait);
        new Thread() {
            public void run() {
                Form f = new Form("Журнал");
                try {
                    int n = ResultLog.count();
                    if (n == 0) {
                        f.append("Журнал пуст: сначала запусти инструменты.");
                    } else {
                        String head = "Справочник, журнал инструментов\nПлатформа: "
                                + System.getProperty("microedition.platform") + "\n"
                                + "Память: свободно " + Runtime.getRuntime().freeMemory() / 1024
                                + " из " + Runtime.getRuntime().totalMemory() / 1024 + " КБ\n\n";
                        String url = Report.save(Report.name("sprav"), head + ResultLog.dump());
                        ResultLog.clear();
                        f.append("Записано результатов: " + n + "\n" + url
                                + "\n\nЖурнал очищен.");
                    }
                } catch (Throwable e) {
                    f.append("Не удалось записать: " + e.toString()
                            + "\nЖурнал сохранён, можно попробовать ещё раз.");
                }
                f.addCommand(back);
                f.setCommandListener(Main.this);
                display.setCurrent(f);
            }
        }.start();
    }

    /** Инструмент считается в отдельном потоке: RSA и Диффи-Хеллман идут десятки секунд. */
    private void runTool(final int i) {
        if (i == Tools.RT || i == Tools.ANIM || i == Tools.NOISE) {
            javax.microedition.lcdui.Canvas c = i == Tools.RT
                ? (javax.microedition.lcdui.Canvas) new RtCanvas()
                : i == Tools.ANIM ? (javax.microedition.lcdui.Canvas) new AnimCanvas() : new NoiseCanvas();
            c.addCommand(back);
            c.setCommandListener(this);
            display.setCurrent(c);
            return;
        }
        if (i == Tools.GFX0 + 4) {              // M3G: только если телефон его умеет
            Displayable c;
            try {
                Class.forName("javax.microedition.m3g.Graphics3D");
                c = (Displayable) Class.forName("sprav.M3gCanvas").newInstance();
            } catch (Throwable e) {
                Form f = new Form("M3G");
                f.append("M3G (JSR-184) на этом телефоне недоступен:\n" + e.toString());
                ResultLog.add("Графика: 3D через M3G", "недоступен: " + e.toString() + "\n");
                c = f;
            }
            c.addCommand(back);
            c.setCommandListener(this);
            display.setCurrent(c);
            return;
        }
        if (i >= Tools.GFX0 && i < Tools.GFX0 + 4) {   // живые демонстрации графики
            GfxCanvas c = new GfxCanvas(i - Tools.GFX0);
            c.addCommand(back);
            c.setCommandListener(this);
            display.setCurrent(c);
            return;
        }
        if (i == Tools.MODES) {                 // картинка режимов AES
            ModesCanvas c = new ModesCanvas();
            c.addCommand(back);
            c.setCommandListener(this);
            display.setCurrent(c);
            return;
        }
        if (i == Tools.ENTROPY) {               // интерактивный экран, а не Form
            EntropyCanvas c = new EntropyCanvas();
            c.addCommand(back);
            c.setCommandListener(this);
            display.setCurrent(c);
            return;
        }
        Form wait = new Form("Инструменты");
        wait.append("Считаю...\nRSA и Диффи-Хеллман на этом телефоне считаются до минуты.");
        display.setCurrent(wait);
        new Thread() {
            public void run() {
                Form f;
                try {
                    f = Tools.run(i);
                } catch (Throwable e) {
                    f = new Form("Ошибка");
                    f.append(e.toString());
                }
                ResultLog.add(Tools.NAMES[i], ResultLog.formText(f));   // для отчёта на ПК
                f.addCommand(back);
                f.setCommandListener(Main.this);
                display.setCurrent(f);
            }
        }.start();
    }

    // ---------- события ----------

    // ---------- поиск по тексту ----------
    // Все главы текущей книги по очереди, без учёта регистра (своё приведение: в CLDC
    // toLowerCase знает только латиницу). Результаты появляются по мере поиска.

    private TextBox searchBox;
    private List results;
    private final Vector resBook = new Vector();
    private final Vector resCh = new Vector();
    private final Vector resNth = new Vector();
    private final Command cSearchAll = new Command("Везде (+карта)", Command.SCREEN, 2);
    private String lastQuery = "";
    private volatile boolean searching;

    private void askSearch() {
        searchBox = new TextBox("Что искать", lastQuery, 60, TextField.ANY);
        searchBox.addCommand(new Command("Искать", Command.OK, 1));
        if (!single) {
            searchBox.addCommand(cSearchAll);
        }
        searchBox.addCommand(new Command("Назад", Command.BACK, 1));
        searchBox.setCommandListener(this);
        display.setCurrent(searchBox);
    }

    static String lower(String s) {
        return ReadView.lower(s);
    }

    private void runSearch(final String q, final boolean allBooks) {
        lastQuery = q;
        final String ql = lower(q.trim());
        if (ql.length() < 2) {
            askSearch();
            return;
        }
        final Book bk = allBooks ? builtin : (book != null ? book : builtin);
        final String bkKey = allBooks ? "" : bookKey();
        results = new List("Поиск...", List.IMPLICIT);
        results.addCommand(new Command("Назад", Command.BACK, 1));
        results.setCommandListener(this);
        resBook.removeAllElements();
        resCh.removeAllElements();
        resNth.removeAllElements();
        display.setCurrent(results);
        searching = true;
        new Thread() {
            public void run() {
                int found = searchIn(bk, bkKey, allBooks ? "" : null, ql, 0);
                if (allBooks && searching && found < 80) {
                    Vector urls = Store.library;
                    if (urls.size() == 0) {
                        results.setTitle("Ищу книги на карте...");
                        Vector f = Book.findBooks();
                        if (f.size() > 0) {
                            Store.library.removeAllElements();
                            for (int i = 0; i < f.size(); i++) {
                                Store.library.addElement(f.elementAt(i));
                            }
                            Store.save();
                        }
                        urls = Store.library;
                    }
                    for (int bi = 0; bi < urls.size() && searching && found < 80; bi++) {
                        String u = (String) urls.elementAt(bi);
                        if (builtin.url != null && builtin.url.equals(u)) {
                            continue;
                        }
                        String tag = shortName(u);
                        results.setTitle("Открываю " + tag + "...");
                        try {
                            Book cb = Book.loadCard(u);
                            found = searchIn(cb, u, tag, ql, found);
                        } catch (Throwable e) {
                            // битая или недоступная книга - пропустить
                        }
                    }
                }
                if (found == 0) {
                    results.append("Ничего не найдено: «" + q + "»", null);
                }
                results.setTitle((found >= 80 ? "Первые 80: " : "Найдено " + found + ": ") + q);
                searching = false;
            }
        }.start();
    }

    private int searchIn(Book bk, String key, String tag, String ql, int found) {
        int n = bk.chapters();
        String head = tag != null && tag.length() > 0 ? "[" + tag + "] " : "";
        for (int ch = 0; ch < n && searching && found < 80; ch++) {
            results.setTitle((tag != null && tag.length() > 0 ? tag + " " : "Поиск ") + (ch + 1) + "/" + n + ": "
                + found);
            String t;
            try {
                t = bk.chapterText(ch);
            } catch (Throwable e) {
                continue;
            }
            String tl = lower(t);
            int p = tl.indexOf(ql);
            int nth = 0;
            while (p >= 0 && nth < 5 && found < 80) {
                int a = Math.max(0, p - 14);
                int e = Math.min(t.length(), p + ql.length() + 22);
                String ctx = t.substring(a, e).replace('\n', ' ').replace('#', ' ').trim();
                results.append(head + bk.title(ch) + ": ..." + ctx + "...", null);
                resBook.addElement(key);
                resCh.addElement(new Integer(ch));
                resNth.addElement(new Integer(nth));
                found++;
                nth++;
                p = tl.indexOf(ql, p + ql.length());
            }
        }
        return found;
    }

    public void commandAction(Command c, Displayable d) {
        boolean sel = c == List.SELECT_COMMAND;
        if (d == viewForm) {
            if (viewFromReader && reader != null && reader.chapter >= 0) {
                display.setCurrent(reader);
            } else {
                showMenu();
            }
            return;
        }
        if (d == searchBox) {
            if (c.getCommandType() == Command.OK) {
                runSearch(searchBox.getString(), false);
            } else if (c == cSearchAll) {
                runSearch(searchBox.getString(), true);
            } else {
                showMenu();
            }
            return;
        }
        if (d == results) {
            int i = results.getSelectedIndex();
            if (sel && i >= 0 && i < resCh.size()) {
                searching = false;
                String bkKey = (String) resBook.elementAt(i);
                int ch = ((Integer) resCh.elementAt(i)).intValue();
                int nth = ((Integer) resNth.elementAt(i)).intValue();
                if (switchBook(bkKey)) {
                    openChapter(ch, 0);
                    reader.findText(lower(lastQuery.trim()), nth);
                }
            } else if (!sel) {
                searching = false;
                showMenu();
            }
            return;
        }
        if (d == menu) {
            if (sel) {
                menuAction(menuActions[menu.getSelectedIndex()]);
            }
        } else if (d == library) {
            int i = library.getSelectedIndex();
            if (sel && i >= libraryUrls.size()) {
                rescanLibrary();
                if (Store.library.size() == 0) {
                    emptyLibrary();
                } else {
                    showLibrary();
                    toast2("Найдено книг: " + Store.library.size(), library);
                }
            } else if (sel && i >= 0) {
                if (switchBook((String) libraryUrls.elementAt(i))) {
                    showSections();
                }
            } else {
                showMenu();
            }
        } else if (d == sections) {
            if (sel) {
                showChapters(sections.getSelectedIndex());
            } else {
                showMenu();
            }
        } else if (d == chapters) {
            if (sel) {
                openChapter(book.first(curSection) + chapters.getSelectedIndex(), 0);
            } else {
                showSections();
                sections.setSelectedIndex(curSection, true);
            }
        } else if (d == marks) {
            int i = marks.getSelectedIndex();
            if (sel && i >= 0) {
                if (switchBook((String) Store.bmBook.elementAt(i))) {
                    int ch = ((Integer) Store.bmChapter.elementAt(i)).intValue();
                    if (ch < book.chapters()) {
                        openChapter(ch, ((Integer) Store.bmBlock.elementAt(i)).intValue());
                    }
                }
            } else if (c == del && i >= 0) {
                Store.removeBookmark(i);
                showMarks();
            } else if (c == back) {
                showMenu();
            }
        } else if (d == rmenu) {
            if (sel) {
                readerMenuAction(rmenu.getSelectedIndex());
            } else {
                display.setCurrent(reader);
            }
        } else if (d == outline) {
            int i = outline.getSelectedIndex();
            if (sel && i >= 0) {
                Object[] h = (Object[]) outlineBlocks.elementAt(i);
                reader.jumpBlock(((Integer) h[1]).intValue());
            }
            display.setCurrent(reader);
        } else if (d == tools) {
            if (sel) {
                runTool(tools.getSelectedIndex());
            } else if (c == saveLog) {
                saveLogFile();
            } else if (c == clearLog) {
                ResultLog.clear();
                showTools();
            } else {
                showMenu();
            }
        } else if (d.getClass().getName().equals("sprav.M3gCanvas")) {
            ((M3gCanvas) d).stop();
            showTools();
        } else if (d instanceof RtCanvas) {
            ((RtCanvas) d).stop();
            showTools();
        } else if (d instanceof NoiseCanvas) {
            ((NoiseCanvas) d).stop();
            showTools();
        } else if (d instanceof AnimCanvas) {
            ((AnimCanvas) d).stop();
            showTools();
        } else if (d instanceof GfxCanvas) {
            ((GfxCanvas) d).stop();             // поток стоп, итоги в журнал
            showTools();
        } else if (d instanceof ModesCanvas) {
            showTools();
        } else if (d instanceof EntropyCanvas) {
            ((EntropyCanvas) d).stop();         // остановить фоновый счётчик
            showTools();
        } else if (d instanceof Form) {
            showTools();
        }
    }
}
