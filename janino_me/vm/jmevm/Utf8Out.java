package jmevm;

import java.io.OutputStream;
import java.io.PrintStream;

/**
 * System.out программы пользователя. Обычный PrintStream в CLDC переводит текст в байты
 * кодировкой телефона по умолчанию (на Nokia 3109 - без кириллицы), и русские буквы
 * становятся «?». Здесь текст всегда кодируется в UTF-8 вручную - от настроек телефона
 * это не зависит.
 */
public final class Utf8Out extends PrintStream {

    public Utf8Out(OutputStream out) {
        super(out);
    }

    /** UTF-8: до U+007F - 1 байт, до U+07FF - 2, остальное (BMP) - 3. Кириллица - 2 байта. */
    static byte[] encode(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            n += c < 0x80 ? 1 : c < 0x800 ? 2 : 3;
        }
        byte[] b = new byte[n];
        int k = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x80) {
                b[k++] = (byte) c;
            } else if (c < 0x800) {
                b[k++] = (byte) (0xC0 | c >> 6);
                b[k++] = (byte) (0x80 | c & 0x3F);
            } else {
                b[k++] = (byte) (0xE0 | c >> 12);
                b[k++] = (byte) (0x80 | c >> 6 & 0x3F);
                b[k++] = (byte) (0x80 | c & 0x3F);
            }
        }
        return b;
    }

    private void text(String s) {
        byte[] b = encode(s == null ? "null" : s);
        write(b, 0, b.length);
    }

    public void print(String s) {
        text(s);
    }

    public void print(char c) {
        text(String.valueOf(c));
    }

    public void print(char[] s) {
        text(new String(s));
    }

    public void print(Object o) {
        text(String.valueOf(o));
    }

    // числа и логические - тоже сюда: весь вывод идёт одним путём, без чужого буфера
    public void print(boolean v) {
        text(String.valueOf(v));
    }

    public void print(int v) {
        text(String.valueOf(v));
    }

    public void print(long v) {
        text(String.valueOf(v));
    }

    public void print(float v) {
        text(String.valueOf(v));
    }

    public void print(double v) {
        text(String.valueOf(v));
    }

    public void println(boolean v) {
        println(String.valueOf(v));
    }

    public void println(int v) {
        println(String.valueOf(v));
    }

    public void println(long v) {
        println(String.valueOf(v));
    }

    public void println(float v) {
        println(String.valueOf(v));
    }

    public void println(double v) {
        println(String.valueOf(v));
    }

    public void println() {
        write('\n');
    }

    public void println(String s) {
        text(s);
        write('\n');
    }

    public void println(char c) {
        text(String.valueOf(c));
        write('\n');
    }

    public void println(char[] s) {
        text(new String(s));
        write('\n');
    }

    public void println(Object o) {
        text(String.valueOf(o));
        write('\n');
    }
}
