package jme.util;

import java.util.NoSuchElementException;

/** Простой разбор строки на части по символам-разделителям (как в J2SE). */
public class StringTokenizer {

    private final String s;
    private final String delims;
    private int pos;

    public StringTokenizer(String s, String delims) {
        this.s = s;
        this.delims = delims;
    }

    public StringTokenizer(String s) {
        this(s, " \t\n\r\f");
    }

    private boolean isDelim(char c) {
        return delims.indexOf(c) >= 0;
    }

    private void skip() {
        while (pos < s.length() && isDelim(s.charAt(pos))) {
            pos++;
        }
    }

    public boolean hasMoreTokens() {
        skip();
        return pos < s.length();
    }

    public String nextToken() {
        skip();
        if (pos >= s.length()) {
            throw new NoSuchElementException();
        }
        int start = pos;
        while (pos < s.length() && !isDelim(s.charAt(pos))) {
            pos++;
        }
        return s.substring(start, pos);
    }

    public int countTokens() {
        int save = pos;
        int n = 0;
        while (hasMoreTokens()) {
            nextToken();
            n++;
        }
        pos = save;
        return n;
    }
}
