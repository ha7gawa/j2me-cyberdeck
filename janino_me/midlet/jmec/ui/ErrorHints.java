package jmec.ui;

/**
 * Сообщения компилятора по-русски с подсказкой, где искать. Тексты собраны на типичных
 * ошибках: пропущенная «;», неизвестное имя, = вместо ==, незакрытая кавычка и т.п.
 */
final class ErrorHints {

    private ErrorHints() {
    }

    /** Текст в n-х кавычках "..." (с нуля) или "". */
    static String quoted(String s, int n) {
        int p = 0;
        for (int i = 0; i <= n; i++) {
            int a = s.indexOf('"', p);
            if (a < 0) {
                return "";
            }
            int b = s.indexOf('"', a + 1);
            if (b < 0) {
                return "";
            }
            if (i == n) {
                return s.substring(a + 1, b);
            }
            p = b + 1;
        }
        return "";
    }

    /** java.lang.String -> String. */
    private static String simple(String t) {
        int d = t.lastIndexOf('.');
        return d >= 0 ? t.substring(d + 1) : t;
    }

    static String explain(String m) {
        String q0 = quoted(m, 0);
        if (m.startsWith("Operator \";\" expected")) {
            return "нет «;» - часто её забыли в конце предыдущей строки";
        }
        if (m.startsWith("Operator \"") && m.indexOf("expected") > 0) {
            return "здесь нужна «" + q0 + "» - проверь скобки и знаки";
        }
        if (m.indexOf("is not an rvalue") >= 0 || m.startsWith("Unknown variable or type")) {
            return "«" + q0 + "» - неизвестное имя: не объявлена или опечатка (регистр важен)";
        }
        if (m.startsWith("Assignment conversion not possible")) {
            return "нельзя положить " + simple(q0) + " в " + simple(quoted(m, 1))
                    + (quoted(m, 1).equals("int") && q0.endsWith("String") ? " (число из текста: Integer.parseInt)" : "");
        }
        if (m.indexOf("has no method named") >= 0) {
            return "у " + simple(q0) + " нет метода " + quoted(m, 1) + " (опечатка? метод объявлен?)";
        }
        if (m.startsWith("Not a boolean expression") || m.startsWith("Boolean expression expected")) {
            return "в условии нужно да/нет - может, = вместо ==?";
        }
        if (m.startsWith("No applicable constructor/method found")) {
            return "метод не принимает такие аргументы (" + simple(q0) + ")";
        }
        if (m.startsWith("Redefinition of local variable")) {
            return "переменная " + q0 + " уже объявлена выше";
        }
        if (m.indexOf("EOF in") >= 0 && m.indexOf("literal") > 0) {
            return "не закрыта кавычка \" или ' (ищи выше)";
        }
        if (m.startsWith("Method must not return a value")) {
            return "метод void ничего не возвращает - убери значение после return";
        }
        if (m.startsWith("Method must return a value")) {
            return "метод должен вернуть значение: return ...;";
        }
        if (m.startsWith("Cannot determine simple type name")) {
            return "неизвестный тип " + q0 + " (опечатка? нужен import?)";
        }
        if (m.startsWith("Unexpected token \"}\" in class")) {
            return "лишняя «}» - проверь пары скобок";
        }
        if (m.startsWith("Unexpected token") && m.indexOf("in primary") > 0) {
            return "здесь не может быть «" + q0 + "» - пропущено число или имя";
        }
        if (m.startsWith("Identifier expected")) {
            return "ожидалось имя - может, не хватает «}» выше";
        }
        if (m.indexOf("Non-identical definition of IClass") >= 0) {
            return "неизвестный тип - проверь регистр: String, а не string";
        }
        if (m.startsWith("Statement is unreachable")) {
            return "строка никогда не выполнится (стоит после return/break)";
        }
        if (m.startsWith("Incompatible expression types")) {
            return "несовместимые типы в выражении";
        }
        if (m.startsWith("Duplicate")) {
            return "повтор: " + m;
        }
        return m;
    }
}
