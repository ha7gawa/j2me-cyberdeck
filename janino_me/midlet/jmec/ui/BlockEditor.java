package jmec.ui;

import javax.microedition.lcdui.ChoiceGroup;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;

import java.util.Vector;

/**
 * Конструктор: программа собирается из блоков, набирать нужно только числа и короткие выражения.
 * Два вида: холст с цветными блоками (BlockCanvas, по умолчанию) и простой список (запасной).
 * Блоки хранятся в файле <проект>.blk, при запуске превращаются в <проект>.java.
 */
final class BlockEditor implements CommandListener {

    /** Куда отдать набранный на T9 текст (null - отмена). */
    interface TextTarget {
        void textEntered(String s);
    }

    /** Последняя сгенерированная программа: по ней ошибка компиляции переводится в блок. */
    static Blocks lastBlocks;
    static String lastProject;
    /** Выбранный вид запоминается на время работы программы. */
    private static boolean listMode;

    private final JavacMidlet midlet;
    private final Display display;
    private final String project;
    private final Blocks prog;
    private final BlockCanvas canvas;

    private List list;
    private List types;
    private List menu;
    private Form form;
    private TextBox code;
    private Form help;
    private TextBox textBox;
    private TextTarget textTarget;
    private boolean addInside;
    private int addAt;                   // к какому блоку добавляем
    private int editIndex = -1;          // -1: добавляем новый, иначе правим этот
    private String formType;
    private TextField[] fields;
    private ChoiceGroup[] choices;
    private int[] typeMap;               // строка списка типов -> индекс в Blocks.TYPES

    private final Command cEdit = new Command("Изменить", Command.ITEM, 1);
    private final Command cInside = new Command("Добавить внутрь", Command.SCREEN, 2);
    private final Command cAfter = new Command("Добавить после", Command.SCREEN, 3);
    private final Command cDel = new Command("Удалить", Command.SCREEN, 4);
    private final Command cUp = new Command("Вверх", Command.SCREEN, 5);
    private final Command cDown = new Command("Вниз", Command.SCREEN, 6);
    private final Command cRun = new Command("Запустить", Command.SCREEN, 7);
    private final Command cJava = new Command("Код Java", Command.SCREEN, 8);
    private final Command cView = new Command("Вид блоками", Command.SCREEN, 9);
    private final Command cBack = new Command("Назад", Command.BACK, 1);
    private final Command cOk = new Command("OK", Command.OK, 1);

    private static final String[] MENU = {
        "Изменить блок", "Добавить после", "Добавить внутрь", "Удалить", "Запустить", "Код Java",
        "Вид списком", "Клавиши", "Выйти к проекту",
    };

    BlockEditor(JavacMidlet midlet, Display display, String project, String text) {
        this.midlet = midlet;
        this.display = display;
        this.project = project;
        this.prog = Blocks.load(text);
        this.canvas = new BlockCanvas(this, prog);
    }

    void show(int select) {
        if (listMode) {
            showList(select);
        } else {
            canvas.select(select);
            display.setCurrent(canvas);
        }
    }

    private int current() {
        return listMode ? list.getSelectedIndex() : canvas.sel;
    }

    private Displayable screen() {
        return listMode ? (Displayable) list : canvas;
    }

    private void showList(int select) {
        list = new List(project + (prog.game ? " (холст)" : " (текст)"), List.IMPLICIT);
        for (int i = 0; i < prog.size(); i++) {
            list.append(prog.label(i), null);
        }
        if (select >= 0 && select < prog.size()) {
            list.setSelectedIndex(select, true);
        }
        list.setSelectCommand(cEdit);
        list.addCommand(cInside);
        list.addCommand(cAfter);
        list.addCommand(cDel);
        list.addCommand(cUp);
        list.addCommand(cDown);
        list.addCommand(cRun);
        list.addCommand(cJava);
        list.addCommand(cView);
        list.addCommand(cBack);
        list.setCommandListener(this);
        display.setCurrent(list);
    }

    private void save() {
        try {
            Store.save(project, project + ".blk", prog.save());
            Store.save(project, project + ".java", prog.toJava(project));
            lastBlocks = prog;
            lastProject = project;
        } catch (Exception e) {
            midlet.message("Ошибка", "Не сохранилось: " + e, screen());
        }
    }

    // ---------- вызовы с холстов ----------

    void setScreen(Displayable d) {
        display.setCurrent(d);
    }

    Vector varNames() {
        return prog.vars();
    }

    boolean isGame() {
        return prog.game;
    }

    /** Отмена добавления или правки блока. */
    void cancelForm() {
        int back = editIndex >= 0 ? editIndex : addAt;
        editIndex = -1;
        show(back);
    }

    void askText(String title, String init, int max, TextTarget target) {
        textTarget = target;
        textBox = new TextBox(title, init, max, TextField.ANY);
        textBox.addCommand(cOk);
        textBox.addCommand(cBack);
        textBox.setCommandListener(this);
        display.setCurrent(textBox);
    }

    void changed() {
        save();
    }

    void leave() {
        save();
        midlet.openProject(project);
    }

    void runNow() {
        save();
        midlet.runBlocks(project);
    }

    void showMenu() {
        menu = new List("Меню", List.IMPLICIT, MENU, null);
        menu.addCommand(cBack);
        menu.setCommandListener(this);
        display.setCurrent(menu);
    }

    void editBlock(int sel) {
        if (sel < 0 || prog.get(sel).depth == 0) {
            return;                      // у разделов нет параметров
        }
        Blocks.Block b = prog.get(sel);
        if (Blocks.paramNames(b.type).length == 0) {
            return;
        }
        editIndex = sel;
        showForm(b.type, b.p);
    }

    void addBlock(int sel, String type, boolean inside) {
        addInside = inside;
        addAt = sel;
        editIndex = -1;
        showForm(type, null);
    }

    // ---------- добавление ----------

    boolean allowed(String type) {
        if (prog.game) {
            return !type.equals("print");
        }
        return !(type.equals("keyif") || type.equals("clear") || type.equals("rect") || type.equals("circle")
                || type.equals("line") || type.equals("text") || type.equals("tone"));
    }

    /** Добавление из вида списком: тип выбирается из общего списка. */
    private void chooseType(boolean inside) {
        int sel = current();
        if (sel < 0) {
            return;
        }
        if (inside && !Blocks.isContainer(prog.get(sel).type)) {
            midlet.message("Конструктор", "Внутрь можно добавлять только в разделы и блоки "
                    + "«если», «иначе», «повторить», «пока», «если зажата». Выбери «Добавить после».", screen());
            return;
        }
        if (!listMode) {
            canvas.openPalette(inside);
            display.setCurrent(canvas);
            return;
        }
        addInside = inside;
        addAt = sel;
        editIndex = -1;
        types = new List(inside ? "Добавить внутрь" : "Добавить после", List.IMPLICIT);
        typeMap = new int[Blocks.TYPES.length];
        int n = 0;
        for (int i = 0; i < Blocks.TYPES.length; i++) {
            if (allowed(Blocks.TYPES[i][0])) {
                types.append(Blocks.TYPES[i][1], null);
                typeMap[n++] = i;
            }
        }
        types.addCommand(cBack);
        types.setCommandListener(this);
        display.setCurrent(types);
    }

    /** Параметры блока: холст с фишками. old - текущие значения при правке. */
    private void showForm(String type, String[] old) {
        formType = type;
        if (Blocks.paramNames(type).length == 0) {
            commitValues(new String[0]);
            return;
        }
        new ParamCanvas(this, type, old, editIndex < 0).start();
    }

    /** Те же параметры старой формой: всё набирается на T9 (клавиша * на холсте параметров). */
    void textForm(String type, String[] old) {
        formType = type;
        String[] names = Blocks.paramNames(type);
        fields = null;
        choices = null;
        int t = Blocks.typeIndex(type);
        form = new Form(Blocks.TYPES[t][1]);
        fields = new TextField[names.length];
        choices = new ChoiceGroup[names.length];
        for (int i = 0; i < names.length; i++) {
            String v = old != null && i < old.length ? old[i] : "";
            if (names[i].equals("цвет")) {
                ChoiceGroup cg = new ChoiceGroup("Цвет", ChoiceGroup.POPUP);
                int found = -1;
                for (int k = 0; k < Blocks.COLORS.length; k++) {
                    cg.append(Blocks.COLORS[k][1], null);
                    if (Blocks.COLORS[k][0].equalsIgnoreCase(v)) {
                        found = k;
                    }
                }
                cg.append("другой (вписать ниже)", null);
                cg.setSelectedIndex(found >= 0 ? found : (v.length() == 0 ? 1 : Blocks.COLORS.length), true);
                choices[i] = cg;
                form.append(cg);
                fields[i] = new TextField("или цвет/выражение", found >= 0 ? "" : v, 60, TextField.ANY);
                form.append(fields[i]);
            } else if (names[i].equals("клавиша")) {
                ChoiceGroup cg = new ChoiceGroup("Клавиша", ChoiceGroup.POPUP, Blocks.KEY_NAMES, null);
                for (int k = 0; k < Blocks.KEYS.length; k++) {
                    if (Blocks.KEYS[k].equals(v)) {
                        cg.setSelectedIndex(k, true);
                    }
                }
                choices[i] = cg;
                form.append(cg);
            } else {
                fields[i] = new TextField(names[i], v, 120, TextField.ANY);
                form.append(fields[i]);
            }
        }
        form.append(new StringItem("Подсказка: ", hint()));
        form.addCommand(cOk);
        form.addCommand(cBack);
        form.setCommandListener(this);
        display.setCurrent(form);
    }

    private String hint() {
        StringBuffer s = new StringBuffer();
        s.append("переменные - целые числа. Есть: ");
        if (prog.game) {
            s.append("W, H (размер экрана), frame (номер кадра), key (код клавиши), ");
        }
        s.append("rnd(a, b) - случайное. Знаки: + - * / % < > == != && ||. Текст - в кавычках \"...\".");
        return s.toString();
    }

    private void commitForm() {
        String[] names = Blocks.paramNames(formType);
        String[] vals = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            if (choices != null && choices[i] != null && names[i].equals("клавиша")) {
                vals[i] = Blocks.KEYS[choices[i].getSelectedIndex()];
            } else if (choices != null && choices[i] != null) {
                int k = choices[i].getSelectedIndex();
                String typed = fields[i].getString().trim();
                vals[i] = k < Blocks.COLORS.length && typed.length() == 0 ? Blocks.COLORS[k][0] : typed;
            } else {
                vals[i] = fields[i].getString().trim();
            }
            if (vals[i].length() == 0 && !names[i].equals("текст")) {
                midlet.message("Конструктор", "Заполни поле «" + names[i] + "».", form);
                return;
            }
        }
        commitValues(vals);
    }

    /** Поставить блок с этими параметрами: правка выбранного или новый (после / внутрь). */
    void commitValues(String[] vals) {
        int at;
        if (editIndex >= 0) {
            prog.get(editIndex).p = vals;
            at = editIndex;
            editIndex = -1;
        } else {
            at = addInside ? prog.insertInside(addAt, formType, vals) : prog.insertAfter(addAt, formType, vals);
        }
        save();
        show(at);
    }

    // ---------- код и справка ----------

    private void showJava() {
        save();
        // только просмотр: код целиком, сколько бы его ни было (поле ввода телефона ~5000 символов)
        display.setCurrent(new CodeView(display, new CodeView.Host() {
            public void codeBack(CodeView v) {
                show(current());
            }

            public void codeEdit(CodeView v, int from, int to) {
            }

            public void codeChanged(CodeView v, String text) {
            }

            public void codeRun(CodeView v) {
            }
        }, project + ".java", prog.toJava(project), false));
    }

    private void showHelp() {
        help = new Form("Клавиши");
        help.append("2/8 или стрелки - выбрать блок\n"
                + "5 - изменить параметры\n"
                + "1 - добавить после выбранного\n"
                + "3 - добавить внутрь (в раздел или скобку)\n"
                + "0 - взять блок и нести (2/8), 0 - положить\n"
                + "7 два раза - удалить с вложенными\n"
                + "# - запустить\n"
                + "левая - меню, правая - выйти к проекту\n\n"
                + "В палитре: 4/6 - разделы, 2/8 - блок, 5 - взять, правая - отмена.");
        help.addCommand(cBack);
        help.setCommandListener(this);
        display.setCurrent(help);
    }

    /** Перевести ошибку компиляции («... Line 37, Column 12 ...») в подпись блока. */
    static String blameBlock(String error) {
        if (lastBlocks == null || lastBlocks.lineToBlock == null) {
            return null;
        }
        int p = error.indexOf("Line ");
        if (p < 0) {
            return null;
        }
        int e = p + 5;
        while (e < error.length() && Character.isDigit(error.charAt(e))) {
            e++;
        }
        try {
            int line = Integer.parseInt(error.substring(p + 5, e)) - 1;
            if (line >= 0 && line < lastBlocks.lineToBlock.length && lastBlocks.lineToBlock[line] >= 0) {
                return lastBlocks.label(lastBlocks.lineToBlock[line]).trim();
            }
        } catch (NumberFormatException ex) {
            return null;
        }
        return null;
    }

    // ---------- события ----------

    private void menuAction(int i) {
        int sel = canvas.sel;
        switch (i) {
            case 0:
                show(sel);
                editBlock(sel);
                break;
            case 1:
                chooseType(false);
                break;
            case 2:
                chooseType(true);
                break;
            case 3:
                if (prog.delete(sel)) {
                    save();
                }
                show(sel - 1);
                break;
            case 4:
                runNow();
                break;
            case 5:
                showJava();
                break;
            case 6:
                listMode = true;
                showList(sel);
                break;
            case 7:
                showHelp();
                break;
            default:
                leave();
        }
    }

    public void commandAction(Command c, Displayable d) {
        if (d == textBox) {
            TextTarget t = textTarget;
            textTarget = null;
            t.textEntered(c == cOk ? textBox.getString() : null);
            return;
        }
        if (d == menu) {
            if (c == cBack) {
                show(canvas.sel);
            } else {
                menuAction(menu.getSelectedIndex());
            }
        } else if (d == list) {
            int sel = list.getSelectedIndex();
            if (c == cBack) {
                leave();
            } else if (c == cEdit || c == List.SELECT_COMMAND) {
                editBlock(sel);
            } else if (c == cInside) {
                chooseType(true);
            } else if (c == cAfter) {
                chooseType(false);
            } else if (c == cDel && sel >= 0) {
                if (prog.delete(sel)) {
                    save();
                }
                show(Math.max(0, sel - 1));
            } else if ((c == cUp || c == cDown) && sel >= 0) {
                int n = prog.move(sel, c == cUp);
                save();
                show(n);
            } else if (c == cRun) {
                runNow();
            } else if (c == cJava) {
                showJava();
            } else if (c == cView) {
                listMode = false;
                show(sel);
            }
        } else if (d == types) {
            if (c == cBack) {
                show(addAt);
            } else {
                showForm(Blocks.TYPES[typeMap[types.getSelectedIndex()]][0], null);
            }
        } else if (d == form) {
            if (c == cOk) {
                commitForm();
            } else {
                cancelForm();
            }
        } else {
            show(current());
        }
    }
}
