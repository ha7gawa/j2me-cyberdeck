package jmec.ui;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Vector;

/**
 * Шаблоны кода из /snippets.txt. Формат:
 *   == Название | сокращение
 *   текст шаблона (до следующей строки ==)
 * Чтобы на T9 не набирать конструкции целиком.
 */
final class Snippets {

    final Vector names = new Vector();
    final Vector abbrevs = new Vector();
    final Vector bodies = new Vector();

    static Snippets load() throws Exception {
        InputStream in = Snippets.class.getResourceAsStream("/snippets.txt");
        if (in == null) {
            throw new RuntimeException("нет /snippets.txt");
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[512];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        in.close();
        String text = new String(bo.toByteArray(), "UTF-8");
        Snippets s = new Snippets();
        StringBuffer body = null;
        int p = 0;
        while (p < text.length()) {
            int e = text.indexOf('\n', p);
            if (e < 0) {
                e = text.length();
            }
            String line = text.substring(p, e);
            p = e + 1;
            if (line.startsWith("== ")) {
                if (body != null) {
                    s.bodies.addElement(body.toString());
                }
                String head = line.substring(3);
                int bar = head.indexOf('|');
                s.names.addElement(bar < 0 ? head.trim() : head.substring(0, bar).trim());
                s.abbrevs.addElement(bar < 0 ? "" : head.substring(bar + 1).trim());
                body = new StringBuffer();
            } else if (body != null) {
                body.append(line).append('\n');
            }
        }
        if (body != null) {
            s.bodies.addElement(body.toString());
        }
        return s;
    }

    /** Текст шаблона по сокращению или null. */
    String byAbbrev(String a) {
        for (int i = 0; i < abbrevs.size(); i++) {
            if (a.equals(abbrevs.elementAt(i))) {
                return (String) bodies.elementAt(i);
            }
        }
        return null;
    }

    /** Отступ строки, в которой стоит позиция pos: шаблон вставляется с тем же отступом. */
    static String indentAt(String text, int pos) {
        int ls = text.lastIndexOf('\n', pos - 1) + 1;
        int i = ls;
        while (i < text.length() && i < pos && text.charAt(i) == ' ') {
            i++;
        }
        return text.substring(ls, i);
    }

    /** Добавить отступ ко всем строкам шаблона, кроме первой; убрать последний перевод строки. */
    static String indent(String body, String ind) {
        if (body.endsWith("\n")) {
            body = body.substring(0, body.length() - 1);
        }
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            sb.append(c);
            if (c == '\n') {
                sb.append(ind);
            }
        }
        return sb.toString();
    }
}
