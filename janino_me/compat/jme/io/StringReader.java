package jme.io;

import java.io.IOException;
import java.io.Reader;

/** В CLDC 1.1 нет StringReader. Нужен, чтобы компилировать текст из памяти. */
public class StringReader extends Reader {

    private String s;
    private int pos;

    public StringReader(String s) {
        this.s = s;
    }

    public int read() throws IOException {
        ensureOpen();
        return pos < s.length() ? s.charAt(pos++) : -1;
    }

    public int read(char[] buf, int off, int len) throws IOException {
        ensureOpen();
        if (len == 0) {
            return 0;
        }
        if (pos >= s.length()) {
            return -1;
        }
        int n = Math.min(len, s.length() - pos);
        s.getChars(pos, pos + n, buf, off);
        pos += n;
        return n;
    }

    public void close() {
        s = null;
    }

    private void ensureOpen() throws IOException {
        if (s == null) {
            throw new IOException("closed");
        }
    }
}
