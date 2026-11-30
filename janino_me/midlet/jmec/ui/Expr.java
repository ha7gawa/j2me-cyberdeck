package jmec.ui;

import java.util.Vector;

/**
 * Выражение как ряд фишек: число, имя, знак, скобка, функция, текст в кавычках.
 * Разбор строки в фишки, склейка обратно и проверка с понятными сообщениями.
 * Чистая логика без экрана - проверяется тестом на ПК.
 */
final class Expr {

    static final int NUM = 0;
    static final int VAR = 1;
    static final int OP = 2;
    static final int LP = 3;
    static final int RP = 4;
    static final int COMMA = 5;
    static final int FN = 6;
    static final int STR = 7;

    /** Одна фишка. */
    static final class Tok {
        int kind;
        String text;

        Tok(int kind, String text) {
            this.kind = kind;
            this.text = text;
        }
    }

    static final String[] OPS2 = {"==", "!=", "<=", ">=", "&&", "||"};
    static final String OPS1 = "+-*/%<>!";

    private static boolean letter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_';
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    /** Строка -> фишки. null, если в строке есть то, что фишками не выразить (тогда правка текстом). */
    static Vector parse(String s) {
        Vector v = new Vector();
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t') {
                i++;
            } else if (digit(c)) {
                int j = i + 1;
                if (c == '0' && j < n && (s.charAt(j) == 'x' || s.charAt(j) == 'X')) {
                    j++;
                    while (j < n && (digit(s.charAt(j)) || "abcdefABCDEF".indexOf(s.charAt(j)) >= 0)) {
                        j++;
                    }
                } else {
                    while (j < n && digit(s.charAt(j))) {
                        j++;
                    }
                }
                if (j < n && letter(s.charAt(j))) {
                    return null;                    // 12abc
                }
                v.addElement(new Tok(NUM, s.substring(i, j)));
                i = j;
            } else if (letter(c)) {
                int j = i + 1;
                while (j < n && (letter(s.charAt(j)) || digit(s.charAt(j)) || s.charAt(j) == '.')) {
                    j++;
                }
                String id = s.substring(i, j);
                int k = j;
                while (k < n && s.charAt(k) == ' ') {
                    k++;
                }
                v.addElement(new Tok(k < n && s.charAt(k) == '(' ? FN : VAR, id));
                i = j;
            } else if (c == '"') {
                int j = i + 1;
                while (j < n && s.charAt(j) != '"') {
                    if (s.charAt(j) == '\\') {
                        j++;
                    }
                    j++;
                }
                if (j >= n) {
                    return null;                    // кавычка не закрыта
                }
                v.addElement(new Tok(STR, s.substring(i, j + 1)));
                i = j + 1;
            } else if (c == '(') {
                v.addElement(new Tok(LP, "("));
                i++;
            } else if (c == ')') {
                v.addElement(new Tok(RP, ")"));
                i++;
            } else if (c == ',') {
                v.addElement(new Tok(COMMA, ","));
                i++;
            } else {
                String two = i + 1 < n ? s.substring(i, i + 2) : "";
                boolean found = false;
                for (int k = 0; k < OPS2.length; k++) {
                    if (OPS2[k].equals(two)) {
                        v.addElement(new Tok(OP, two));
                        i += 2;
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    if (OPS1.indexOf(c) < 0) {
                        return null;                // ; = [ ] ? : и прочее
                    }
                    v.addElement(new Tok(OP, String.valueOf(c)));
                    i++;
                }
            }
        }
        return v;
    }

    /** Ждём ли мы перед фишкой at число/имя (а не знак). Нужно, чтобы отличить унарный минус. */
    static boolean operandExpected(Vector v, int at) {
        if (at == 0) {
            return true;
        }
        Tok p = (Tok) v.elementAt(at - 1);
        return p.kind == OP || p.kind == LP || p.kind == COMMA || p.kind == FN;
    }

    /** Фишки -> строка Java: x < 6 || x > W - 6, rnd(0, 10), -dx. */
    static String join(Vector v) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < v.size(); i++) {
            Tok t = (Tok) v.elementAt(i);
            if (i > 0) {
                Tok p = (Tok) v.elementAt(i - 1);
                boolean prevUnary = p.kind == OP && (p.text.equals("-") || p.text.equals("!"))
                        && operandExpected(v, i - 1);
                boolean glue = p.kind == LP || p.kind == FN || t.kind == RP || t.kind == COMMA || prevUnary
                        || t.kind == LP && p.kind != OP && p.kind != COMMA;
                if (!glue) {
                    s.append(' ');
                }
            }
            s.append(t.text);
        }
        return s.toString();
    }

    private static String q(Tok t) {
        return "«" + t.text + "»";
    }

    /** Проверка: null - всё верно, иначе сообщение (одно или два через \n). */
    static String check(Vector v) {
        if (v.size() == 0) {
            return "пусто: набери число или выбери имя";
        }
        boolean operand = true;              // ждём число/имя
        boolean[] fnStack = new boolean[32];
        int depth = 0;
        for (int i = 0; i < v.size(); i++) {
            Tok t = (Tok) v.elementAt(i);
            Tok p = i > 0 ? (Tok) v.elementAt(i - 1) : null;
            if (operand) {
                if (t.kind == NUM || t.kind == VAR || t.kind == STR) {
                    operand = false;
                } else if (t.kind == FN) {
                    if (i + 1 >= v.size() || ((Tok) v.elementAt(i + 1)).kind != LP) {
                        return "после " + q(t) + " нужна «(»";
                    }
                } else if (t.kind == LP) {
                    if (depth == fnStack.length) {
                        return "слишком много скобок";
                    }
                    fnStack[depth++] = p != null && p.kind == FN;
                } else if (t.kind == OP && (t.text.equals("-") || t.text.equals("!"))) {
                    // унарный минус или «не»: ждём дальше число/имя
                } else if (t.kind == RP && p != null && p.kind == LP && depth > 0 && fnStack[depth - 1]) {
                    depth--;                     // f() без аргументов
                    operand = false;
                } else {
                    return p == null ? "в начале не может быть " + q(t)
                            : "после " + q(p) + " нужно\nчисло или имя";
                }
            } else {
                if (t.kind == OP && !t.text.equals("!")) {
                    operand = true;
                } else if (t.kind == RP) {
                    if (depth == 0) {
                        return "лишняя «)»";
                    }
                    depth--;
                } else if (t.kind == COMMA) {
                    if (depth == 0 || !fnStack[depth - 1]) {
                        return "запятая - только\nв rnd(a, b)";
                    }
                    operand = true;
                } else {
                    return "между " + q(p) + " и " + q(t) + "\nнужен знак";
                }
            }
        }
        String err = null;
        if (operand) {
            err = "после " + q((Tok) v.lastElement()) + " нужно\nчисло или имя";
        }
        if (depth > 0) {
            err = (err == null ? "" : err + "\n") + "не закрыта «(»";
        }
        return err;
    }

    static final String[] RESERVED = {
        "if", "else", "while", "for", "do", "int", "long", "char", "byte", "short", "boolean", "float", "double",
        "new", "class", "return", "true", "false", "null", "this", "void", "static", "final", "public", "private",
        "W", "H", "frame", "key", "g", "rnd", "tone", "pause", "keys",
    };

    /** Имя переменной: латиница, цифры (не первой), «_». null - годится, иначе почему нет. */
    static String checkName(String s) {
        if (s.length() == 0) {
            return "имя пустое";
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!letter(c) && !digit(c)) {
                return c > 127 ? "имя - только латиница" : "в имени нельзя «" + c + "»";
            }
        }
        if (!letter(s.charAt(0))) {
            return "имя начинается с буквы";
        }
        for (int i = 0; i < RESERVED.length; i++) {
            if (RESERVED[i].equals(s)) {
                return "«" + s + "» занято";
            }
        }
        return null;
    }

    /** Текст для фишки-строки: в кавычках, с экранированием " и \. */
    static String quote(String s) {
        StringBuffer b = new StringBuffer("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') {
                b.append('\\');
            }
            b.append(c);
        }
        return b.append('"').toString();
    }
}
