package jmec.ui;

import java.util.Vector;

/**
 * Текст программы по строкам: глубина скобок, выбор куска для правки (метод под курсором),
 * замена куска, поиск. Поле ввода телефона вмещает около 5000 символов, поэтому большие файлы
 * правятся кусками. Чистая логика - проверяется тестом на ПК.
 */
final class CodeText {

    final String[] lines;
    /** Глубина фигурных скобок в начале каждой строки (без скобок в строках и комментариях). */
    final int[] depth;
    /** Начинается ли строка внутри многострочного комментария. */
    final boolean[] inComment;

    CodeText(String text) {
        Vector v = new Vector();
        int p = 0;
        while (true) {
            int e = text.indexOf('\n', p);
            if (e < 0) {
                v.addElement(strip(text.substring(p)));
                break;
            }
            v.addElement(strip(text.substring(p, e)));
            p = e + 1;
        }
        lines = new String[v.size()];
        v.copyInto(lines);
        depth = new int[lines.length + 1];
        inComment = new boolean[lines.length + 1];
        int d = 0;
        boolean com = false;
        for (int i = 0; i < lines.length; i++) {
            depth[i] = d;
            inComment[i] = com;
            String s = lines[i];
            int n = s.length();
            for (int k = 0; k < n; k++) {
                char c = s.charAt(k);
                if (com) {
                    if (c == '*' && k + 1 < n && s.charAt(k + 1) == '/') {
                        com = false;
                        k++;
                    }
                } else if (c == '/' && k + 1 < n && s.charAt(k + 1) == '/') {
                    break;
                } else if (c == '/' && k + 1 < n && s.charAt(k + 1) == '*') {
                    com = true;
                    k++;
                } else if (c == '"' || c == '\'') {
                    k++;
                    while (k < n && s.charAt(k) != c) {
                        if (s.charAt(k) == '\\') {
                            k++;
                        }
                        k++;
                    }
                } else if (c == '{') {
                    d++;
                } else if (c == '}') {
                    d--;
                }
            }
        }
        depth[lines.length] = d;
        inComment[lines.length] = com;
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (depth[i] == 1 && !inComment[i] && t.length() > 0 && !t.startsWith("}") && !t.startsWith("*")) {
                int sp = 0;
                while (sp < lines[i].length() && lines[i].charAt(sp) == ' ') {
                    sp++;
                }
                if (sp >= 2 && sp <= 8) {
                    unit = sp;
                }
                break;
            }
        }
    }

    private static String strip(String s) {
        return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
    }

    int size() {
        return lines.length;
    }

    /** Символов в строках [a, b) вместе с переводами строк. */
    int chars(int a, int b) {
        int n = 0;
        for (int i = a; i < b; i++) {
            n += lines[i].length() + 1;
        }
        return n;
    }

    private boolean blank(int i) {
        return lines[i].trim().length() == 0;
    }

    /**
     * Кусок для правки вокруг строки line: [начало, конец).
     * Сначала - член класса целиком (метод, поле, вложенный класс) с комментарием над ним;
     * если он больше limit символов - строки вокруг курсора, сколько влезет.
     */
    int[] fragment(int line, int limit) {
        int n = lines.length;
        if (line < 0) {
            line = 0;
        }
        if (line >= n) {
            line = n - 1;
        }
        // член класса: начинается со строки глубины <= 1, тело - строки глубже
        int s = line;
        while (s > 0 && depth[s] > 1) {
            s--;
        }
        int e = s + 1;
        while (e < n && depth[e] > 1) {
            e++;
        }
        if (e <= line) {
            e = line + 1;
        }
        // захватить комментарий и аннотации прямо над ним
        while (s > 0 && depth[s - 1] <= 1 && !blank(s - 1) && isCommentLine(s - 1)) {
            s--;
        }
        if (depth[s] == 0 && s == line && e == s + 1 && line + 1 < n) {
            // заголовок класса: сам по себе бесполезен - возьмём строки вокруг
            return window(line, limit);
        }
        if (chars(s, e) <= limit) {
            return new int[] {s, e};
        }
        return window(line, limit);
    }

    private boolean isCommentLine(int i) {
        String t = lines[i].trim();
        return inComment[i] || t.startsWith("//") || t.startsWith("/*") || t.startsWith("*") || t.startsWith("@");
    }

    /** Строки вокруг line, пока помещаются в limit: чуть больше вниз, чем вверх. */
    int[] window(int line, int limit) {
        int s = line;
        int e = line + 1;
        int used = chars(s, e);
        boolean grew = true;
        while (grew) {
            grew = false;
            if (e < lines.length && used + lines[e].length() + 1 <= limit) {
                used += lines[e].length() + 1;
                e++;
                grew = true;
            }
            if (e < lines.length && used + lines[e].length() + 1 <= limit) {
                used += lines[e].length() + 1;
                e++;
            }
            if (s > 0 && used + lines[s - 1].length() + 1 <= limit) {
                s--;
                used += lines[s].length() + 1;
                grew = true;
            }
        }
        return new int[] {s, e};
    }

    /** Текст строк [a, b) без последнего перевода строки. */
    String join(int a, int b) {
        StringBuffer sb = new StringBuffer();
        for (int i = a; i < b; i++) {
            if (i > a) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString();
    }

    /** Весь текст, где строки [a, b) заменены на piece. */
    String replace(int a, int b, String piece) {
        StringBuffer sb = new StringBuffer();
        if (a > 0) {
            sb.append(join(0, a)).append('\n');
        }
        sb.append(piece);
        if (b < lines.length) {
            sb.append('\n').append(join(b, lines.length));
        }
        return sb.toString();
    }

    // ---------- отступы по скобкам ----------

    static final int UNIT = 4;

    /** Шаг отступа этого файла: по первой строке с кодом внутри класса (2-8 пробелов), иначе 4. */
    int unit = UNIT;

    /** Строка без комментария // в конце (кавычки учитываются). */
    static String code(String s) {
        int n = s.length();
        for (int k = 0; k < n; k++) {
            char c = s.charAt(k);
            if (c == '"' || c == '\'') {
                k++;
                while (k < n && s.charAt(k) != c) {
                    if (s.charAt(k) == '\\') {
                        k++;
                    }
                    k++;
                }
            } else if (c == '/' && k + 1 < n && (s.charAt(k + 1) == '/' || s.charAt(k + 1) == '*')) {
                return s.substring(0, k);
            }
        }
        return s;
    }

    private static boolean isCase(String t) {
        return t.startsWith("case ") || t.startsWith("default:") || t.startsWith("default :");
    }

    /** Внутри ветки case: выше на той же глубине есть case/default раньше, чем начало блока. */
    private boolean inCase(int i) {
        int d = depth[i];
        for (int k = i - 1; k >= 0; k--) {
            if (depth[k] < d) {
                return false;
            }
            if (depth[k] == d && !inComment[k] && isCase(lines[k].trim())) {
                return true;
            }
        }
        return false;
    }

    private static boolean ended(String p) {
        char last = p.charAt(p.length() - 1);
        return last == ';' || last == '{' || last == '}' || last == ':' || p.startsWith("@");
    }

    /** Сколько круглых скобок открыто от начала оператора до конца строки k включительно. */
    private int openParens(int k) {
        int sum = 0;
        int j = k;
        while (j >= 0) {
            String t = code(lines[j]);
            for (int c = 0; c < t.length(); c++) {
                if (t.charAt(c) == '(') {
                    sum++;
                } else if (t.charAt(c) == ')') {
                    sum--;
                }
            }
            int p = prevCode(j);
            if (p < 0 || depth[p] != depth[k] || ended(code(lines[p]).trim())) {
                break;
            }
            j = p;
        }
        return sum;
    }

    /** Предыдущая строка с кодом (не пустая и не комментарий) или -1. */
    private int prevCode(int i) {
        for (int k = i - 1; k >= 0; k--) {
            if (inComment[k]) {
                continue;
            }
            String t = code(lines[k]).trim();
            if (t.length() > 0) {
                return k;
            }
        }
        return -1;
    }

    /**
     * Отступ для строки t (без пробелов в начале), стоящей на месте i: глубина скобок до неё,
     * минус шаг, если она начинается с «}», плюс шаг внутри case, +2 шага для продолжения
     * выражения, +1 после if/for/while/else без фигурной скобки.
     */
    String indentOf(int i, String t) {
        int d = depth[i];
        if (t.startsWith("}")) {
            d--;
        } else if (!isCase(t) && inCase(i)) {
            d++;
        }
        int extra = 0;
        int k = prevCode(i);
        if (k >= 0 && !t.startsWith("{") && !t.startsWith("}")) {
            String p = code(lines[k]).trim();
            char last = p.charAt(p.length() - 1);
            boolean ended = last == ';' || last == '{' || last == '}' || last == ':' || p.startsWith("@");
            if (!ended && depth[k] == depth[i]) {
                boolean head = p.startsWith("if ") || p.startsWith("if(") || p.startsWith("for ")
                        || p.startsWith("for(") || p.startsWith("while ") || p.startsWith("while(")
                        || p.equals("else") || p.startsWith("else if");
                if (head && last == ')' || p.equals("else")) {
                    extra = unit;
                } else if (last == ',' && openParens(k) <= 0) {
                    extra = 0;                  // список в { }: элементы друг под другом
                } else {
                    extra = 2 * unit;           // продолжение выражения или аргументов
                }
            }
        }
        int n = Math.max(0, d) * unit + extra;
        StringBuffer sb = new StringBuffer();
        for (int s = 0; s < n; s++) {
            sb.append(' ');
        }
        return sb.toString();
    }

    /**
     * Заменить строки [a, b) набранными строками. Строка, начатая с пробела, остаётся как есть
     * (ручной отступ); остальным отступ ставится сам по скобкам. Возвращает новый текст.
     */
    String edit(int a, int b, String[] typed) {
        int n = lines.length - (b - a) + typed.length;
        String[] out = new String[n];
        boolean[] auto = new boolean[n];
        int k = 0;
        for (int i = 0; i < a; i++) {
            out[k++] = lines[i];
        }
        for (int i = 0; i < typed.length; i++) {
            String s = strip(typed[i]);
            boolean manual = s.length() > 0 && (s.charAt(0) == ' ' || s.charAt(0) == '\t');
            auto[k] = !manual;
            out[k++] = manual ? s : s.trim();
        }
        for (int i = b; i < lines.length; i++) {
            out[k++] = lines[i];
        }
        String text = joinAll(out);
        if (typed.length == 0) {
            return text;
        }
        // глубина скобок считается по новому тексту, отступы на неё не влияют
        CodeText ct = new CodeText(text);
        ct.unit = unit;                  // шаг - от исходного файла
        for (int i = a; i < a + typed.length; i++) {
            if (auto[i] && out[i].length() > 0 && !ct.inComment[i]) {
                out[i] = ct.indentOf(i, out[i]) + out[i];
            }
        }
        return joinAll(out);
    }

    /** Весь файл с отступами по скобкам (строки внутри /* ... *&#47; не трогаются). */
    String reindent() {
        String[] out = new String[lines.length];
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            out[i] = inComment[i] ? lines[i] : t.length() == 0 ? "" : indentOf(i, t) + t;
        }
        return joinAll(out);
    }

    private static String joinAll(String[] a) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(a[i]);
        }
        return sb.toString();
    }

    /** Следующая строка после from (по кругу), где есть what без учёта регистра; -1 - нет. */
    int find(String what, int from) {
        String w = what.toLowerCase();
        int n = lines.length;
        for (int k = 1; k <= n; k++) {
            int i = (from + k) % n;
            if (lines[i].toLowerCase().indexOf(w) >= 0) {
                return i;
            }
        }
        return -1;
    }
}
