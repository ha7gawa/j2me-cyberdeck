package jmec.ui;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.Vector;

import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.midlet.MIDlet;

import jmec.JmeCompiler;
import jmec.ProjectBuilder;
import jmevm.Vm;
import jmevm.VmHost;

/**
 * JME Javac: компилятор Java на телефоне.
 * Исходники хранятся в RMS (без вопросов о доступе),
 * на карту пишется только готовый jar в выбранную папку.
 */
public class JavacMidlet extends MIDlet implements CommandListener, CodeView.Host {

    static final String VERSION = "0.7.7";

    private final Command cOpen = new Command("Открыть", Command.ITEM, 1);
    private final Command cBack = new Command("Назад", Command.BACK, 2);
    private final Command cExit = new Command("Выход", Command.EXIT, 9);
    private final Command cRun = new Command("Запустить", Command.SCREEN, 0);
    private final Command cBuild = new Command("Собрать jar", Command.SCREEN, 1);
    private final Command cNewFile = new Command("Новый файл", Command.SCREEN, 3);
    private final Command cDelete = new Command("Удалить файл", Command.SCREEN, 4);
    private final Command cSave = new Command("Сохранить", Command.OK, 1);
    private final Command cGoErr = new Command("К ошибке", Command.OK, 1);
    private String errFile;              // где ошибка компиляции: файл, строка, текст
    private int errLine;
    private String errText;
    private final Command cExpand = new Command("Развернуть", Command.SCREEN, 2);
    private final Command cInsert = new Command("Вставить шаблон", Command.SCREEN, 3);
    private Snippets snippets;
    private List snippetList;
    private int editCaret;
    private final Command cOk = new Command("OK", Command.OK, 1);
    private final Command cChoose = new Command("Выбрать эту", Command.OK, 1);
    private final Command cYes = new Command("Да, удалить", Command.OK, 1);

    private Display display;
    private JmeCompiler compiler;
    private Vm vm;
    private Object running;
    private ByteArrayOutputStream vmOut;

    private List mainList;
    private Vector projectNames = new Vector();
    private List projectList;
    private String project;
    private Vector projectFiles = new Vector();
    private TextBox editor;
    private Store.Entry editing;
    private CodeView codeView;
    private int fragFrom;               // правится кусок строк [fragFrom, fragTo) файла
    private int fragTo;
    private static int editLimit;
    private TextBox nameBox;
    private boolean nameIsProject;
    private List folderList;
    private String folderUrl;
    private Vector folderItems = new Vector();
    private List confirm;
    private List exampleGroups;
    private List examples;
    private int exampleGroup;

    private static final String[] EXAMPLE_GROUPS = {
        "Блоки: алгоритмы и числа",
        "Блоки: крипто, биты, сжатие",
        "Блоки: графика и игры",
        "Код Java: из Справочника",
        "Код Java: уроки и проекты",
    };

    /** Примеры по разделам: имя проекта и пояснение. Тексты лежат в jar: /examples/Имя.{blk,java} */
    private static final String[][][] EXAMPLES = {
        {
            {"BlkText", "Квадраты и сумма (вводный)"},
            {"BlkGcd", "Евклид: НОД и НОК"},
            {"BlkExtGcd", "Расш. Евклид: обратный mod"},
            {"BlkPow", "Быстрая степень mod m"},
            {"BlkBin", "Двоичный поиск за 10 шагов"},
            {"BlkPrime", "Простые числа и множители"},
            {"BlkFib", "ДП: лесенка и Фибоначчи"},
            {"BlkSqrt", "Корень Ньютона и фикс. точка"},
            {"BlkProb", "Монте-Карло: оценка Пи"},
            {"BlkBayes", "Байес: парадокс теста 99%"},
            {"BlkPercep", "Нейрон: обучение AND"},
        },
        {
            {"BlkBits", "Биты числа и степень двойки"},
            {"BlkDiffie", "Диффи-Хеллман: общий ключ"},
            {"BlkRsa", "Учебный RSA: шифр/расшифр"},
            {"BlkLcg", "Генератор LCG и его период"},
            {"BlkHash", "Полиномиальный хеш и коллизия"},
            {"BlkRle", "Сжатие RLE: серии тайлов"},
        },
        {
            {"BlkBall", "Мяч со звуком"},
            {"BlkMove", "Квадрат на стрелках"},
            {"BlkGrav", "Физика: гравитация и прыжок"},
            {"BlkSpring", "Физика: пружина и инерция"},
            {"BlkLine", "Сетка и вращающийся луч"},
            {"BlkBres", "Брезенхэм по клеткам 8x8"},
            {"BlkChaos", "Фрактал: треугольник Серпин."},
            {"BlkBar", "График: живая гистограмма"},
            {"BlkPong", "Игра: Пинг-понг"},
            {"BlkWave", "Анимация: бегущая волна"},
        },
        {
            {"AlgSort", "Алгоритмы 1: поиск и сортировки"},
            {"StructDemo", "Структуры: стек, FIFO, куча"},
            {"AlgGraph", "Алгоритмы 2: BFS, Дейкстра, ДП"},
            {"MazeView", "Лабиринт DFS + волна BFS"},
            {"RleDemo", "Сжатие: PackBits RLE encode/decode"},
            {"HuffDemo", "Сжатие: Хаффман + LZ77"},
            {"XorNet", "ИИ: нейросеть XOR (backprop)"},
            {"RaceDemo", "ОС: гонка потоков и synchronized"},
            {"MeshDht", "Mesh: Flooding, Kademlia, DTN"},
            {"MeshSim", "Mesh-симулятор: волна и обход"},
        },
        {
            {"Lesson1", "Урок 1: основы Java"},
            {"Lesson2", "Урок 2: классы и объекты"},
            {"Snake", "Игра: змейка"},
            {"Demo", "Графика: квадрат и FPS"},
            {"ChaCha", "ChaCha20: проверка RFC"},
            {"AEAD", "ChaCha20-Poly1305"},
            {"Sha256", "SHA-256 и HMAC"},
            {"Streebog", "Стрибог: проверка RFC"},
            {"AES", "AES: проверка FIPS-197"},
            {"Kuznechik", "Кузнечик: проверка RFC"},
            {"Magma", "Магма: проверка RFC"},
            {"Fractal", "Фрактал Мандельброта"},
            {"Lines", "Графика: Брезенхэм и окружность"},
            {"Cube", "Графика: 3D-куб"},
            {"Bench", "Тест скорости"},
        },
    };

    private void showExampleGroups() {
        exampleGroups = new List("Примеры", List.IMPLICIT);
        for (int i = 0; i < EXAMPLE_GROUPS.length; i++) {
            exampleGroups.append(EXAMPLE_GROUPS[i] + " (" + EXAMPLES[i].length + ")", null);
        }
        if (exampleGroup >= 0 && exampleGroup < EXAMPLE_GROUPS.length) {
            exampleGroups.setSelectedIndex(exampleGroup, true);
        }
        exampleGroups.setSelectCommand(cOpen);
        exampleGroups.addCommand(cBack);
        exampleGroups.setCommandListener(this);
        display.setCurrent(exampleGroups);
    }

    private void showExamples(int group) {
        if (group < 0 || group >= EXAMPLES.length) {
            return;
        }
        exampleGroup = group;
        examples = new List(EXAMPLE_GROUPS[group], List.IMPLICIT);
        String[][] items = EXAMPLES[group];
        for (int i = 0; i < items.length; i++) {
            examples.append(items[i][1], null);
        }
        examples.setSelectCommand(cOpen);
        examples.addCommand(cBack);
        examples.setCommandListener(this);
        display.setCurrent(examples);
    }

    private void onExample(int group, int i) {
        if (group < 0 || group >= EXAMPLES.length || i < 0 || i >= EXAMPLES[group].length) {
            return;
        }
        String name = EXAMPLES[group][i][0];
        try {
            if (name.startsWith("Blk")) {
                String blk = resourceText("/examples/" + name + ".blk");
                Store.save(name, name + ".blk", blk);
                Store.save(name, name + ".java", Blocks.load(blk).toJava(name));
                project = name;
                new BlockEditor(this, display, name, blk).show(1);
                return;
            }
            String text = name.equals("Demo") ? Templates.canvasDemo("Demo") : resourceText("/examples/" + name + ".java");
            Store.save(name, name + ".java", text);
            showProject(name);
        } catch (Exception e) {
            message("Ошибка", "Пример не создан: " + e, mainList);
        }
    }

    private String resourceText(String path) throws Exception {
        InputStream in = getClass().getResourceAsStream(path);
        if (in == null) {
            throw new RuntimeException("нет " + path);
        }
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[512];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    /** Один и тот же код: в JME VM и напрямую на Java телефона. */
    private void speedTest() {
        message("Тест скорости", "Компилирую и считаю, это займёт несколько секунд...", mainList);
        compiler = null;   // второй компилятор в памяти не поместится
        System.gc();
        new Thread() {
            public void run() {
                StringBuffer sb = new StringBuffer();
                try {
                    String src = resourceText("/examples/Bench.java");
                    JmeCompiler.Output[] out = new JmeCompiler().compileProject(
                            new String[] {"Bench.java"}, new String[] {src});
                    System.gc();
                    Vm v = new Vm(new PrintStream(new ByteArrayOutputStream()));
                    for (int k = 0; k < out.length; k++) {
                        v.addClass(out[k].className, out[k].bytes);
                    }
                    int n = 20000;
                    long t0 = System.currentTimeMillis();
                    int rv = ((Integer) v.runStatic("Bench", "work", "(I)I",
                            new Object[] {new Integer(n)})).intValue();
                    long tv = System.currentTimeMillis() - t0;
                    t0 = System.currentTimeMillis();
                    int rn = NativeBench.work(n);
                    long tn = System.currentTimeMillis() - t0;
                    if (tn == 0) {
                        tn = 1;
                    }
                    sb.append("Bench.work(").append(n).append(")\n\n");
                    sb.append("JME VM: ").append(tv).append(" мс\n");
                    sb.append("Java телефона: ").append(tn).append(" мс\n");
                    sb.append("Результаты ").append(rv == rn ? "совпали" : "РАЗНЫЕ: " + rv + " / " + rn).append("\n\n");
                    sb.append("Машина медленнее примерно в ").append(tv / tn).append(" раз.");
                } catch (Throwable e) {
                    sb.append("Ошибка: ").append(Vm.describe(e));
                }
                message("Тест скорости", sb.toString(), mainList);
            }
        }.start();
    }
    private Store.Entry toDelete;
    private Form msg;
    private Displayable msgBack;

    protected void startApp() {
        if (display == null) {
            display = Display.getDisplay(this);
            showMain();
        }
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
    }

    // ---------------- экраны ----------------

    private void showMain() {
        mainList = new List("JME Javac " + VERSION, List.IMPLICIT);
        try {
            projectNames = Store.projects();
        } catch (Exception e) {
            projectNames = new Vector();
        }
        for (int i = 0; i < projectNames.size(); i++) {
            mainList.append((String) projectNames.elementAt(i), null);
        }
        mainList.append("+ Новый проект", null);
        mainList.append("+ Программа из блоков", null);
        mainList.append("+ Примеры", null);
        mainList.append("Тест скорости машины", null);
        mainList.append("Самопроверка", null);
        String out = Store.getSetting("out");
        mainList.append("Папка для jar: " + (out == null ? "не выбрана" : shortUrl(out)), null);
        mainList.append("О программе", null);
        mainList.setSelectCommand(cOpen);
        mainList.addCommand(cExit);
        mainList.setCommandListener(this);
        display.setCurrent(mainList);
    }

    private void showProject(String name) {
        project = name;
        projectList = new List(name, List.IMPLICIT);
        try {
            projectFiles = Store.files(name);
        } catch (Exception e) {
            projectFiles = new Vector();
        }
        for (int i = 0; i < projectFiles.size(); i++) {
            projectList.append(((Store.Entry) projectFiles.elementAt(i)).file, null);
        }
        projectList.setSelectCommand(cOpen);
        projectList.addCommand(cRun);
        projectList.addCommand(cBuild);
        projectList.addCommand(cNewFile);
        projectList.addCommand(cDelete);
        projectList.addCommand(cBack);
        projectList.setCommandListener(this);
        display.setCurrent(projectList);
    }

    private void showEditor(Store.Entry e) {
        if (e.file.endsWith(".blk")) {
            new BlockEditor(this, display, project, e.text).show(1);
            return;
        }
        editing = e;
        // код любой длины - в просмотре; правка кусками (поле ввода телефона ~5000 символов)
        codeView = new CodeView(display, this, e.file, e.text, true);
        display.setCurrent(codeView);
    }

    /** Сколько символов можно дать полю ввода, оставив запас на дописывание. */
    static int editLimit() {
        if (editLimit == 0) {
            int max = new TextBox("", "", 20000, TextField.ANY).getMaxSize();
            editLimit = Math.max(500, Math.min(max, 20000) - Math.max(300, max / 8));
        }
        return editLimit;
    }

    public void codeBack(CodeView v) {
        showProject(project);
    }

    /** «File A.java, Line 3, Column 13: текст» -> errFile, errLine, errText. */
    private boolean parseError(String desc) {
        int f = desc.indexOf("File ");
        int l = desc.indexOf(", Line ");
        if (f < 0 || l < f) {
            return false;
        }
        int e = l + 7;
        while (e < desc.length() && Character.isDigit(desc.charAt(e))) {
            e++;
        }
        try {
            errLine = Integer.parseInt(desc.substring(l + 7, e));
        } catch (NumberFormatException ex) {
            return false;
        }
        errFile = desc.substring(f + 5, l);
        int colon = desc.indexOf(": ", e);
        String col = "";
        int c = desc.indexOf("Column ", e);
        if (c >= 0 && (colon < 0 || c < colon)) {
            int ce = c + 7;
            while (ce < desc.length() && Character.isDigit(desc.charAt(ce))) {
                ce++;
            }
            col = "кол. " + desc.substring(c + 7, ce) + ": ";
        }
        errText = col + ErrorHints.explain(colon >= 0 ? desc.substring(colon + 2) : desc);
        return true;
    }

    /** Открыть файл с ошибкой на её строке. */
    private void openError() {
        for (int i = 0; i < projectFiles.size(); i++) {
            Store.Entry e = (Store.Entry) projectFiles.elementAt(i);
            if (e.file.equals(errFile)) {
                editing = e;
                codeView = new CodeView(display, this, e.file, e.text, true);
                codeView.markLine(errLine - 1, errText);
                display.setCurrent(codeView);
                return;
            }
        }
        message("Ошибка", "Файл " + errFile + " не найден в проекте.", projectList);
    }

    public void codeRun(CodeView v) {
        showProject(project);           // обновить список файлов (projectFiles) и запустить
        runProject();
    }

    public void codeChanged(CodeView v, String text) {
        try {
            Store.save(project, editing.file, text);
            editing.text = text;
        } catch (Exception e) {
            message("Ошибка", "Не сохранилось: " + e, v);
        }
    }

    public void codeEdit(CodeView v, int from, int to) {
        fragFrom = from;
        fragTo = to;
        String piece = v.code.join(from, to);
        String head = from == 0 && to == v.code.size() ? editing.file
                : editing.file + " " + (from + 1) + "-" + to;
        editor = new TextBox(head, "", 20000, TextField.ANY);
        try {
            editor.setString(piece);
        } catch (IllegalArgumentException ex) {
            message("Ошибка", "Кусок больше поля ввода телефона (" + editor.getMaxSize() + " символов).", v);
            return;
        }
        editor.addCommand(cSave);
        editor.addCommand(cExpand);
        editor.addCommand(cInsert);
        editor.addCommand(cBack);
        editor.setCommandListener(this);
        display.setCurrent(editor);
    }

    private boolean loadSnippets() {
        if (snippets == null) {
            try {
                snippets = Snippets.load();
            } catch (Exception e) {
                message("Ошибка", "Шаблоны не загрузились: " + e, editor);
                return false;
            }
        }
        return true;
    }

    /** Список шаблонов: название и сокращение. */
    private void showSnippets() {
        if (!loadSnippets()) {
            return;
        }
        editCaret = editor.getCaretPosition();
        snippetList = new List("Шаблоны", List.IMPLICIT);
        for (int i = 0; i < snippets.names.size(); i++) {
            String a = (String) snippets.abbrevs.elementAt(i);
            snippetList.append(snippets.names.elementAt(i) + (a.length() > 0 ? " (" + a + ")" : ""), null);
        }
        snippetList.setSelectCommand(cOpen);
        snippetList.addCommand(cBack);
        snippetList.setCommandListener(this);
        display.setCurrent(snippetList);
    }

    /** Вставить текст в позицию pos редактора с отступом текущей строки. */
    private void insertAt(String body, int pos, int removeBefore) {
        String text = editor.getString();
        String ind = Snippets.indentAt(text, pos - removeBefore);
        String ins = Snippets.indent(body, ind);
        try {
            if (removeBefore > 0) {
                editor.delete(pos - removeBefore, removeBefore);
            }
            editor.insert(ins, pos - removeBefore);
        } catch (IllegalArgumentException e) {
            message("Ошибка", "Не помещается: поле ввода до " + editor.getMaxSize() + " символов.", editor);
            return;
        }
        display.setCurrent(editor);
    }

    /** Слово перед курсором -> шаблон с этим сокращением. */
    private void expandAbbrev() {
        if (!loadSnippets()) {
            return;
        }
        String text = editor.getString();
        int pos = editor.getCaretPosition();
        int s = pos;
        while (s > 0 && Character.isLowerCase(text.charAt(s - 1))) {
            s--;
        }
        String word = text.substring(s, pos);
        String body = word.length() == 0 ? null : snippets.byAbbrev(word);
        if (body == null) {
            StringBuffer sb = new StringBuffer("Перед курсором нет известного сокращения");
            sb.append(word.length() > 0 ? " («" + word + "»)" : "").append(".\n\nСокращения:\n");
            for (int i = 0; i < snippets.abbrevs.size(); i++) {
                String a = (String) snippets.abbrevs.elementAt(i);
                if (a.length() > 0) {
                    sb.append(a).append(" - ").append(snippets.names.elementAt(i)).append('\n');
                }
            }
            message("Развернуть", sb.toString(), editor);
            return;
        }
        insertAt(body, pos, pos - s);
    }

    private List blockKind;
    private boolean blockGame;
    private boolean nameIsBlocks;

    private void chooseBlockKind() {
        blockKind = new List("Программа из блоков", List.IMPLICIT);
        blockKind.append("Холст: рисунок, анимация, игра", null);
        blockKind.append("Текст: вычисления и печать", null);
        blockKind.addCommand(cBack);
        blockKind.setCommandListener(this);
        display.setCurrent(blockKind);
    }

    /** Открыть проект (для конструктора). */
    void openProject(String name) {
        showProject(name);
    }

    /** Запуск программы из блоков: .java уже сохранён конструктором. */
    void runBlocks(String name) {
        showProject(name);
        runProject();
    }

    private void askName(boolean forProject) {
        nameIsBlocks = false;
        nameIsProject = forProject;
        nameBox = new TextBox(forProject ? "Имя проекта (класс)" : "Имя класса", "", 40, TextField.ANY);
        nameBox.addCommand(cOk);
        nameBox.addCommand(cBack);
        nameBox.setCommandListener(this);
        display.setCurrent(nameBox);
    }

    private void showFolders(String url) {
        Vector items;
        try {
            items = url == null ? Card.roots() : Card.folders(url);
        } catch (Card.Failure f) {
            message("Нет доступа", f.getMessage(), mainList);
            return;
        }
        folderUrl = url;
        folderItems = items;
        folderList = new List(url == null ? "Диски" : shortUrl(url), List.IMPLICIT);
        if (url != null) {
            folderList.append("..", null);
        }
        for (int i = 0; i < items.size(); i++) {
            String s = (String) items.elementAt(i);
            folderList.append(url == null ? shortUrl(s) : s, null);
        }
        folderList.setSelectCommand(cOpen);
        if (url != null) {
            folderList.addCommand(cChoose);
        }
        folderList.addCommand(cBack);
        folderList.setCommandListener(this);
        display.setCurrent(folderList);
    }

    void message(String title, String text, Displayable back) {
        msg = new Form(title);
        msg.append(new StringItem(null, text));
        msgBack = back;
        msg.addCommand(cBack);
        msg.setCommandListener(this);
        display.setCurrent(msg);
    }

    // ---------------- команды ----------------

    public void commandAction(Command c, Displayable d) {
        if (d == blockKind) {
            if (c == cBack) {
                showMain();
            } else {
                blockGame = blockKind.getSelectedIndex() == 0;
                askName(true);
                nameIsBlocks = true;
                nameBox.setTitle("Имя программы (латиницей)");
            }
            return;
        }
        if (c == cExit) {
            notifyDestroyed();
            return;
        }
        if (d == msg && c == cGoErr) {
            openError();
            return;
        }
        if (d == msg) {
            if (msgBack == mainList) {
                showMain();
            } else if (msgBack == projectList && project != null) {
                showProject(project);
            } else {
                display.setCurrent(msgBack);
            }
        } else if (d == mainList) {
            onMain(mainList.getSelectedIndex());
        } else if (d == exampleGroups) {
            if (c == cBack) {
                showMain();
            } else {
                showExamples(exampleGroups.getSelectedIndex());
            }
        } else if (d == examples) {
            if (c == cBack) {
                showExampleGroups();
            } else {
                onExample(exampleGroup, examples.getSelectedIndex());
            }
        } else if (d == projectList) {
            onProject(c);
        } else if (d == snippetList) {
            if (c == cBack) {
                display.setCurrent(editor);
            } else {
                int i = snippetList.getSelectedIndex();
                if (i >= 0) {
                    insertAt((String) snippets.bodies.elementAt(i), editCaret, 0);
                }
            }
        } else if (d == editor && c == cExpand) {
            expandAbbrev();
        } else if (d == editor && c == cInsert) {
            showSnippets();
        } else if (d == editor) {
            if (c == cSave) {
                try {
                    String text = codeView.code.replace(fragFrom, fragTo, editor.getString());
                    codeView.pushUndo(codeView.code.join(0, codeView.code.size()));
                    Store.save(project, editing.file, text);
                    editing.text = text;
                    codeView.setText(text);
                    display.setCurrent(codeView);
                } catch (Exception e) {
                    message("Ошибка", "Не сохранилось: " + e, editor);
                }
            } else {
                display.setCurrent(codeView);   // без сохранения: кусок как был
            }
        } else if (d == nameBox) {
            onName(c);
        } else if (d == folderList) {
            onFolder(c);
        } else if (d == confirm) {
            if (c == cYes && toDelete != null) {
                try {
                    Store.delete(toDelete.id);
                } catch (Exception e) {
                    // показать список заново всё равно
                }
            }
            showProject(project);
        }
    }

    private void onMain(int i) {
        int n = projectNames.size();
        if (i < 0) {
            return;
        }
        if (i < n) {
            showProject((String) projectNames.elementAt(i));
        } else if (i == n) {
            askName(true);
        } else if (i == n + 1) {
            chooseBlockKind();
        } else if (i == n + 2) {
            showExampleGroups();
        } else if (i == n + 3) {
            speedTest();
        } else if (i == n + 4) {
            SelfTest t = new SelfTest("JmeJavac", getAppProperty("MIDlet-Version"), display, mainList);
            JavacSelfTests.add(t);
            t.addRms();
            t.addCardFile();
            t.start();
        } else if (i == n + 5) {
            showFolders(null);
        } else {
            message("О программе", aboutText(), mainList);
        }
    }

    /** Какие имена файлов телефон разрешает создавать в папке для jar. */
    private void probeWrite() {
        final String out = Store.getSetting("out");
        if (out == null) {
            message("Проверка записи", "Сначала выбери папку для jar.", mainList);
            return;
        }
        message("Проверка записи", "Пробую создать файлы в " + shortUrl(out)
                + ".\nТелефон спросит разрешение несколько раз: отвечай «Да».", mainList);
        new Thread() {
            public void run() {
                // Создавать .jar/.jad нельзя (проверено). Проверяем переименование.
                String[] targets = {"test.jar", "test.jad"};
                StringBuffer sb = new StringBuffer("Папка: " + shortUrl(out) + "\n\n");
                for (int i = 0; i < targets.length; i++) {
                    String err = Card.probeRename(out, "test.ja_", targets[i]);
                    sb.append("test.ja_ -> ").append(targets[i]).append(": ")
                      .append(err == null ? "ПОЛУЧИЛОСЬ" : "нельзя\n  " + err).append('\n');
                }
                sb.append("\nТестовые файлы сразу удалены.");
                message("Проверка записи", sb.toString(), mainList);
            }
        }.start();
    }

    private void onProject(Command c) {
        int i = projectList.getSelectedIndex();
        if (c == cBack) {
            showMain();
        } else if (c == cNewFile) {
            askName(false);
        } else if (c == cRun) {
            runProject();
        } else if (c == cBuild) {
            build();
        } else if (c == cDelete) {
            if (i < 0) {
                return;
            }
            toDelete = (Store.Entry) projectFiles.elementAt(i);
            confirm = new List("Удалить " + toDelete.file + "?", List.IMPLICIT);
            confirm.append("Нет", null);
            confirm.addCommand(cYes);
            confirm.addCommand(cBack);
            confirm.setCommandListener(this);
            display.setCurrent(confirm);
        } else if (i >= 0) {
            showEditor((Store.Entry) projectFiles.elementAt(i));
        }
    }

    private void onName(Command c) {
        if (c != cOk) {
            if (nameIsProject) {
                showMain();
            } else {
                showProject(project);
            }
            return;
        }
        String name = nameBox.getString().trim();
        if (name.endsWith(".java")) {
            name = name.substring(0, name.length() - 5);
        }
        if (!ProjectBuilder.isIdentifier(name)) {
            message("Имя", "Нужно имя класса Java: латинские буквы, цифры, _ ; "
                    + "первым не может быть цифра. Например Hello.", nameBox);
            return;
        }
        try {
            if (nameIsBlocks) {
                Blocks b = blockGame ? Blocks.newGame() : Blocks.newText();
                Store.save(name, name + ".blk", b.save());
                Store.save(name, name + ".java", b.toJava(name));
                project = name;
                new BlockEditor(this, display, name, b.save()).show(1);
            } else if (nameIsProject) {
                Store.save(name, name + ".java", Templates.midlet(name));
                showProject(name);
            } else {
                Store.save(project, name + ".java", Templates.plainClass(name));
                showProject(project);
            }
        } catch (Exception e) {
            message("Ошибка", "Не сохранилось: " + e, mainList);
        }
    }

    private void onFolder(Command c) {
        if (c == cBack) {
            showMain();
            return;
        }
        if (c == cChoose) {
            try {
                Store.setSetting("out", folderUrl);
            } catch (Exception e) {
                message("Ошибка", "Не сохранилась настройка: " + e, mainList);
                return;
            }
            message("Папка выбрана", "Готовые jar будут записываться в\n" + shortUrl(folderUrl)
                    + "\n\nПри записи телефон спросит разрешение: ответь «Да».", mainList);
            return;
        }
        int i = folderList.getSelectedIndex();
        if (i < 0) {
            return;
        }
        if (folderUrl != null && i == 0) {
            showFolders(parent(folderUrl));
            return;
        }
        String item = (String) folderItems.elementAt(folderUrl == null ? i : i - 1);
        showFolders(folderUrl == null ? item : folderUrl + item);
    }

    // ---------------- запуск в JME VM ----------------

    private void runProject() {
        final String name = project;
        final Vector files = projectFiles;
        message("Запуск", "Компилирую " + name + "...", projectList);
        new Thread() {
            public void run() {
                runProgram(name, files);
            }
        }.start();
    }

    private void runProgram(String name, Vector files) {
        JmeCompiler.Output[] out;
        long t0 = System.currentTimeMillis();
        try {
            if (compiler == null) {
                compiler = new JmeCompiler();
            }
            java.util.Vector jf = new java.util.Vector();
            for (int i = 0; i < files.size(); i++) {
                if (((Store.Entry) files.elementAt(i)).file.endsWith(".java")) {
                    jf.addElement(files.elementAt(i));         // .blk - не Java, его не компилируем
                }
            }
            String[] names = new String[jf.size()];
            String[] texts = new String[jf.size()];
            for (int i = 0; i < names.length; i++) {
                Store.Entry e = (Store.Entry) jf.elementAt(i);
                names[i] = e.file;
                texts[i] = e.text;
            }
            out = compiler.compileProject(names, texts);
        } catch (OutOfMemoryError e) {
            compiler = null;
            message("Ошибка", "Не хватило памяти при компиляции.", projectList);
            return;
        } catch (Throwable e) {
            compiler = null;
            String desc = ProjectBuilder.describe(e);
            if (name.equals(BlockEditor.lastProject)) {
                String blk = BlockEditor.blameBlock(desc);
                if (blk != null) {
                    desc = "Ошибка в блоке:\n" + blk + "\n\n" + desc;
                }
            }
            if (parseError(desc)) {
                message("Ошибка компиляции", errFile + ", строка " + errLine + ", " + errText
                        + "\n\n«К ошибке» - открыть файл на этой строке.\n\nКомпилятор: " + desc, projectList);
                msg.addCommand(cGoErr);
            } else {
                message("Ошибка компиляции", desc, projectList);
            }
            return;
        }
        long t1 = System.currentTimeMillis();
        // компилятор держит около мегабайта: программе память нужнее
        compiler = null;
        System.gc();
        vmOut = new ByteArrayOutputStream();
        vm = new Vm(new jmevm.Utf8Out(vmOut));   // свой поток: кириллица всегда в UTF-8
        vm.host = new Host();
        for (int i = 0; i < out.length; i++) {
            vm.addClass(out[i].className, out[i].bytes);
        }
        try {
            if (vm.isMidlet(name)) {
                running = vm.startMidlet(name);
            } else {
                vm.runMain(name);
                finish("Программа завершилась", "Компиляция " + (t1 - t0) + " мс, выполнение "
                        + (System.currentTimeMillis() - t1) + " мс.");
            }
        } catch (Throwable e) {
            finish("Ошибка в программе", Vm.describe(e));
        }
    }

    /** Показать итог работы программы и её вывод System.out. */
    private void finish(String title, String text) {
        StringBuffer sb = new StringBuffer(text);
        if (vmOut != null && vm != null) {
            vm.out.flush();
            String printed;
            try {
                printed = new String(vmOut.toByteArray(), "UTF-8");
            } catch (Exception e) {
                printed = new String(vmOut.toByteArray());
            }
            if (printed.length() > 0) {
                sb.append("\n\nВывод:\n").append(printed);
            }
        }
        Runtime rt = Runtime.getRuntime();
        long busy = rt.freeMemory();
        // программа выгружается: её классы и объекты больше не нужны
        running = null;
        vm = null;
        vmOut = null;
        System.gc();
        sb.append("\n\nПамять: свободно ").append(rt.freeMemory() / 1024).append(" из ")
          .append(rt.totalMemory() / 1024).append(" КБ (при работе программы было ")
          .append(busy / 1024).append(" КБ)");
        message(title, sb.toString(), projectList);
    }

    /** Связь машины с JME Javac. */
    private final class Host implements VmHost {
        public MIDlet midlet() {
            return JavacMidlet.this;
        }

        public void exit() {
            finish("Программа завершена", "MIDlet вызвал notifyDestroyed().");
        }

        public void error(Throwable t) {
            finish("Ошибка в программе", Vm.describe(t));
        }
    }

    // ---------------- сборка ----------------

    private void build() {
        final String out = Store.getSetting("out");
        if (out == null) {
            message("Папка для jar", "Сначала выбери папку для готовых jar: "
                    + "главное меню, пункт «Папка для jar». Лучше создать её "
                    + "заранее через Галерею на карте памяти.", mainList);
            return;
        }
        final String name = project;
        final Vector files = projectFiles;
        message("Сборка", "Компилирую " + name + "...", projectList);
        new Thread() {
            public void run() {
                message("Сборка " + name, runBuild(name, files, out), projectList);
            }
        }.start();
    }

    private String runBuild(String name, Vector files, String out) {
        StringBuffer sb = new StringBuffer();
        Runtime rt = Runtime.getRuntime();
        try {
            if (compiler == null) {
                long t = System.currentTimeMillis();
                compiler = new JmeCompiler();
                sb.append("Запуск компилятора: ").append(System.currentTimeMillis() - t).append(" мс\n");
            }
            java.util.Vector jf = new java.util.Vector();
            for (int i = 0; i < files.size(); i++) {
                if (((Store.Entry) files.elementAt(i)).file.endsWith(".java")) {
                    jf.addElement(files.elementAt(i));         // .blk - не Java, его не компилируем
                }
            }
            String[] names = new String[jf.size()];
            String[] texts = new String[jf.size()];
            for (int i = 0; i < names.length; i++) {
                Store.Entry e = (Store.Entry) jf.elementAt(i);
                names[i] = e.file;
                texts[i] = e.text;
            }
            ProjectBuilder.Result r = ProjectBuilder.build(compiler, name, names, texts);
            if (r.error != null) {
                // после ошибки компилятор мог остаться в неясном состоянии
                compiler = null;
                return sb.append("ОШИБКА\n").append(r.error).toString();
            }
            sb.append("Компиляция: ").append(r.compileMs).append(" мс, классов ").append(r.classes).append('\n');
            sb.append(r.log);
            // Неподписанной программе Nokia не даёт создавать .jar и .jad
            // ("Invalid name"), поэтому архив пишется как .ja_.
            String url = out + name + ".ja_";
            Card.write(url, r.jar);
            sb.append("\nЗаписано: ").append(shortUrl(url)).append(" (").append(r.jar.length).append(" Б)\n");
            sb.append("\nТелефон не даёт программам создавать .jar, поэтому файл назван .ja_. "
                    + "Переименуй его в Галерее в ").append(name).append(".jar и установи.\n"
                    + "Классы ещё не преверифицированы: код с if и циклами телефон может не принять.");
        } catch (Card.Failure f) {
            sb.append("\n").append(f.getMessage());
        } catch (OutOfMemoryError e) {
            compiler = null;
            sb.append("\nНе хватило памяти.");
        } catch (Throwable e) {
            compiler = null;
            sb.append("\nОшибка: ").append(e.toString());
        }
        System.gc();
        sb.append("\nПамять: свободно ").append(rt.freeMemory() / 1024).append(" из ")
          .append(rt.totalMemory() / 1024).append(" КБ");
        return sb.toString();
    }

    // ---------------- разное ----------------

    static String shortUrl(String url) {
        return url.startsWith("file:///") ? url.substring(8) : url;
    }

    static String parent(String url) {
        String s = url.substring(0, url.length() - 1);
        int i = s.lastIndexOf('/');
        String p = s.substring(0, i + 1);
        return p.length() <= "file:///".length() ? null : p;
    }

    private String aboutText() {
        StringBuffer sb = new StringBuffer();
        sb.append("JME Javac ").append(VERSION).append("\nКомпилятор Java прямо на телефоне.\n\n");
        sb.append("Исходники хранятся внутри программы. Готовый jar пишется в выбранную папку.\n");
        sb.append("Главный класс проекта называется как проект и наследует MIDlet.\n\n");
        sb.append("Основан на Janino 2.4.5 (Arno Unkrig), перенесён на CLDC 1.1.\n\n");
        try {
            InputStream is = getClass().getResourceAsStream("/LICENSE-janino.txt");
            if (is != null) {
                int ch;
                while ((ch = is.read()) != -1) {
                    sb.append((char) ch);
                }
                is.close();
            }
        } catch (Exception e) {
            sb.append("(лицензия не прочиталась)");
        }
        return sb.toString();
    }
}
