package jme.lang;

/**
 * Методы java.lang.Character, которых нет в CLDC 1.1.
 * Буквой считаются латиница и всё начиная с U+00C0, кроме знаков
 * умножения и деления: так в идентификаторах работает и кириллица.
 */
public final class Chars {

    private Chars() {
    }

    public static boolean isLetter(char c) {
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
            return true;
        }
        if (c == 0xAA || c == 0xB5 || c == 0xBA) {
            return true;
        }
        return c >= 0xC0 && c != 0xD7 && c != 0xF7 && !isWhitespace(c) && c != 0xFEFF;
    }

    public static boolean isWhitespace(char c) {
        switch (c) {
            case ' ':
            case '\t':
            case '\n':
            case 0x0B:
            case '\f':
            case '\r':
            case 0x1C:
            case 0x1D:
            case 0x1E:
            case 0x1F:
            case 0x2028:
            case 0x2029:
                return true;
            default:
                return c >= 0x2000 && c <= 0x200A && c != 0x2007;
        }
    }

    public static boolean isJavaIdentifierStart(char c) {
        return isLetter(c) || c == '_' || c == '$';
    }

    public static boolean isJavaIdentifierPart(char c) {
        return isJavaIdentifierStart(c) || (c >= '0' && c <= '9')
            || (c >= 0 && c <= 8) || (c >= 0x0E && c <= 0x1B) || c == 0x7F;
    }
}
