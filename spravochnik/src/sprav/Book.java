package sprav;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Enumeration;
import java.util.Vector;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.io.file.FileSystemRegistry;

/**
 * Оглавление справочника из /book/index.txt (UTF-8).
 * Формат:
 *   # комментарий
 *   = Название раздела
 *   имя_файла|Название главы
 * Главы лежат в /book/имя_файла.txt.
 */
public final class Book {

    /** Адрес файла книги на карте или null для встроенной книги. */
    String url;
    String bookTitle = "Справочник";
    String about = "";
    int contentStart;
    final Vector chOff = new Vector(); // Integer
    final Vector chLen = new Vector(); // Integer
    final Vector chSec = new Vector(); // Integer (-1 для распакованных .txt)

    /** 1-байтовая таблица кириллицы и типографики для компактной упаковки глав (0x80..0xD1). */
    private static final String C1 =
        "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
        + "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"
        + "«»—–…×№°±≈≤≥≠→←↔";
    /** Словарные токены (0xD2..0xFE), загружаемые из строк «D|...» в pack.idx. */
    private String[] dict;

    final Vector secTitle = new Vector();   // String
    final Vector secFirst = new Vector();   // Integer: первая глава
    final Vector secCount = new Vector();   // Integer
    final Vector chTitle = new Vector();    // String
    final Vector chFile = new Vector();     // String

    int chapters() {
        return chTitle.size();
    }

    String title(int ch) {
        return (String) chTitle.elementAt(ch);
    }

    String file(int ch) {
        return (String) chFile.elementAt(ch);
    }

    int sections() {
        return secTitle.size();
    }

    String secName(int s) {
        return (String) secTitle.elementAt(s);
    }

    int first(int s) {
        return ((Integer) secFirst.elementAt(s)).intValue();
    }

    int count(int s) {
        return ((Integer) secCount.elementAt(s)).intValue();
    }

    static Book load() throws IOException {
        if (Book.class.getResourceAsStream("/book/pack.idx") != null) {
            return loadPacked();
        }
        Book b = new Book();
        String t = readRes("/book/index.txt");
        int pos = 0;
        int n = t.length();
        while (pos < n) {
            int e = t.indexOf('\n', pos);
            if (e < 0) {
                e = n;
            }
            String line = t.substring(pos, e).trim();
            pos = e + 1;
            if (line.length() == 0 || line.charAt(0) == '#') {
                continue;
            }
            if (line.charAt(0) == '=') {
                b.secTitle.addElement(line.substring(1).trim());
                b.secFirst.addElement(new Integer(b.chTitle.size()));
                b.secCount.addElement(new Integer(0));
                continue;
            }
            int bar = line.indexOf('|');
            if (bar < 0 || b.secTitle.size() == 0) {
                continue;
            }
            b.chFile.addElement(line.substring(0, bar).trim());
            b.chTitle.addElement(line.substring(bar + 1).trim());
            b.chSec.addElement(new Integer(-1));
            b.chOff.addElement(new Integer(0));
            b.chLen.addElement(new Integer(0));
            int last = b.secCount.size() - 1;
            int c = ((Integer) b.secCount.elementAt(last)).intValue();
            b.secCount.setElementAt(new Integer(c + 1), last);
        }
        return b;
    }

    /** Упакованный встроенный справочник: /book/pack.idx + /book/s0.b..sN.b (C1+BPE45, общий словарь Deflate). */
    private static Book loadPacked() throws IOException {
        Book b = new Book();
        Vector dv = new Vector();
        String t = readRes("/book/pack.idx");
        int pos = 0;
        int n = t.length();
        while (pos < n) {
            int e = t.indexOf('\n', pos);
            if (e < 0) {
                e = n;
            }
            String raw = t.substring(pos, e);
            if (raw.length() > 0 && raw.charAt(raw.length() - 1) == '\r') {
                raw = raw.substring(0, raw.length() - 1);
            }
            pos = e + 1;
            if (raw.startsWith("D|")) {
                dv.addElement(unescapeDict(raw.substring(2)));
                continue;
            }
            String line = raw.trim();
            if (line.length() == 0 || line.charAt(0) == '#') {
                continue;
            }
            if (line.charAt(0) == '=') {
                b.secTitle.addElement(line.substring(1).trim());
                b.secFirst.addElement(new Integer(b.chTitle.size()));
                b.secCount.addElement(new Integer(0));
                continue;
            }
            if (b.secTitle.size() == 0) {
                continue;
            }
            int p1 = line.indexOf('|');
            int p2 = p1 < 0 ? -1 : line.indexOf('|', p1 + 1);
            int p3 = p2 < 0 ? -1 : line.indexOf('|', p2 + 1);
            int p4 = p3 < 0 ? -1 : line.indexOf('|', p3 + 1);
            if (p4 < 0) {
                continue;
            }
            b.chFile.addElement(line.substring(0, p1).trim());
            b.chSec.addElement(new Integer(Integer.parseInt(line.substring(p1 + 1, p2))));
            b.chOff.addElement(new Integer(Integer.parseInt(line.substring(p2 + 1, p3))));
            b.chLen.addElement(new Integer(Integer.parseInt(line.substring(p3 + 1, p4))));
            b.chTitle.addElement(line.substring(p4 + 1).trim());
            int last = b.secCount.size() - 1;
            int c = ((Integer) b.secCount.elementAt(last)).intValue();
            b.secCount.setElementAt(new Integer(c + 1), last);
        }
        if (dv.size() > 0) {
            b.dict = new String[dv.size()];
            for (int i = 0; i < dv.size(); i++) {
                b.dict[i] = (String) dv.elementAt(i);
            }
        }
        return b;
    }

    private static String unescapeDict(String s) {
        int n = s.length();
        StringBuffer sb = new StringBuffer(n);
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < n) {
                char nx = s.charAt(++i);
                if (nx == 'n') {
                    sb.append('\n');
                } else if (nx == 'r') {
                    sb.append('\r');
                } else {
                    sb.append(nx);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Текст главы: из JAR (упакованный C1 или .txt) либо с карты памяти. */
    String chapterText(int ch) throws IOException {
        if (url == null) {
            int sec = ch < chSec.size() ? ((Integer) chSec.elementAt(ch)).intValue() : -1;
            if (sec >= 0) {
                int off = ((Integer) chOff.elementAt(ch)).intValue();
                int len = ((Integer) chLen.elementAt(ch)).intValue();
                return decodeC1(readSlice("/book/s" + sec + ".b", off, len), dict);
            }
            return readRes("/book/" + file(ch) + ".txt");
        }
        int off = ((Integer) chOff.elementAt(ch)).intValue();
        int len = ((Integer) chLen.elementAt(ch)).intValue();
        Object[] conn = new Object[1];
        InputStream is = null;
        try {
            is = open(url, conn);
            long need = contentStart + (long) off;
            while (need > 0) {
                long k = is.skip(need);
                if (k <= 0) {
                    if (is.read() < 0) {
                        throw new IOException("файл короче оглавления");
                    }
                    k = 1;
                }
                need -= k;
            }
            byte[] b = new byte[len];
            int got = 0;
            while (got < len) {
                int k = is.read(b, got, len - got);
                if (k < 0) {
                    throw new IOException("файл обрезан");
                }
                got += k;
            }
            return new String(b, "UTF-8");
        } finally {
            close(is, conn);
        }
    }

    /** Префикс книг, встроенных в программу: они читаются без разрешений. */
    static final String RES = "res:";

    /** Открывает книгу: ресурс программы (res:/...) или файл (file:///...). */
    private static InputStream open(String url, Object[] conn) throws IOException {
        if (url.startsWith(RES)) {
            InputStream is = Book.class.getResourceAsStream(url.substring(RES.length()));
            if (is == null) {
                throw new IOException("нет ресурса " + url);
            }
            return is;
        }
        FileConnection fc = (FileConnection) Connector.open(url, Connector.READ);
        conn[0] = fc;
        return fc.openInputStream();
    }

    private static void close(InputStream is, Object[] conn) {
        try {
            if (is != null) {
                is.close();
            }
        } catch (IOException e) {
            // ignore
        }
        try {
            if (conn[0] != null) {
                ((FileConnection) conn[0]).close();
            }
        } catch (IOException e) {
            // ignore
        }
    }

    /** Книги внутри программы: список в /books/list.txt. */
    static Vector bundled() {
        Vector v = new Vector();
        try {
            String t = readRes("/books/list.txt");
            int pos = 0;
            while (pos < t.length()) {
                int e = t.indexOf('\n', pos);
                if (e < 0) {
                    e = t.length();
                }
                String name = t.substring(pos, e).trim();
                pos = e + 1;
                if (name.length() > 0) {
                    v.addElement(RES + "/books/" + name);
                }
            }
        } catch (IOException e) {
            // встроенных книг нет
        }
        return v;
    }

    /**
     * Книга одним файлом (формат SPRAVBOOK 1): оглавление со смещениями
     * глав, строка END, затем главы. Адрес: res:/... или file:///...
     */
    static Book loadCard(String url) throws IOException {
        Object[] conn = new Object[1];
        InputStream is = null;
        ByteArrayOutputStream head = new ByteArrayOutputStream(2048);
        try {
            is = open(url, conn);
            // читаем до строки "END\n", не дальше 64 КБ
            int last4 = 0;
            while (true) {
                int c = is.read();
                if (c < 0 || head.size() > 65536) {
                    throw new IOException("не книга справочника");
                }
                head.write(c);
                last4 = (last4 << 8) | c;
                if (last4 == 0x0A454E44 && head.size() > 4) {
                    // ...\nEND прочитано, нужен ещё \n
                    int nl = is.read();
                    head.write(nl);
                    break;
                }
            }
        } finally {
            close(is, conn);
        }
        return fromHeader(head.toByteArray(), url);
    }

    /** Разбор оглавления книги (байты до строки END включительно). */
    static Book fromHeader(byte[] hb, String url) throws IOException {
        String h = new String(hb, "UTF-8");
        if (!h.startsWith("SPRAVBOOK 1")) {
            throw new IOException("неизвестный формат");
        }
        Book b = new Book();
        b.url = url;
        b.contentStart = hb.length;
        int pos = 0;
        int n = h.length();
        while (pos < n) {
            int e = h.indexOf('\n', pos);
            if (e < 0) {
                e = n;
            }
            String line = h.substring(pos, e);
            pos = e + 1;
            if (line.startsWith("T|")) {
                b.bookTitle = line.substring(2);
            } else if (line.startsWith("A|")) {
                b.about = line.substring(2);
            } else if (line.startsWith("S|")) {
                b.secTitle.addElement(line.substring(2));
                b.secFirst.addElement(new Integer(b.chTitle.size()));
                b.secCount.addElement(new Integer(0));
            } else if (line.startsWith("C|") && b.secTitle.size() > 0) {
                int p1 = line.indexOf('|', 2);
                int p2 = line.indexOf('|', p1 + 1);
                b.chOff.addElement(new Integer(Integer.parseInt(line.substring(2, p1))));
                b.chLen.addElement(new Integer(Integer.parseInt(line.substring(p1 + 1, p2))));
                b.chTitle.addElement(line.substring(p2 + 1));
                b.chFile.addElement("");
                int last = b.secCount.size() - 1;
                int c = ((Integer) b.secCount.elementAt(last)).intValue();
                b.secCount.setElementAt(new Integer(c + 1), last);
            }
        }
        return b;
    }

    /**
     * Ищет файлы книг *.spb в папке Books на карте памяти (сначала E:/, потом остальные диски).
     * Если на карте книги найдены, системный диск C:/ не трогаем — меньше запросов доступа
     * и нет риска получить SecurityException на C:/Books/ до проверки карты.
     */
    static Vector findBooks() {
        Vector found = new Vector();
        Vector roots = new Vector();
        try {
            Enumeration en = FileSystemRegistry.listRoots();
            while (en.hasMoreElements()) {
                String r = (String) en.nextElement();
                if (r.startsWith("C:") || r.startsWith("c:")) {
                    roots.addElement(r);
                } else {
                    roots.insertElementAt(r, 0);
                }
            }
        } catch (Throwable e) {
            // нет доступа к списку дисков — попробуем карту напрямую
        }
        String mc = System.getProperty("fileconn.dir.memorycard");
        if (mc != null && mc.startsWith("file:///")) {
            String mr = mc.substring(8);
            if (!mr.endsWith("/")) {
                mr = mr + "/";
            }
            if (!roots.contains(mr)) {
                roots.insertElementAt(mr, 0);
            }
        }
        for (int i = 0; i < roots.size(); i++) {
            String root = (String) roots.elementAt(i);
            boolean isC = root.startsWith("C:") || root.startsWith("c:");
            if (isC && found.size() > 0) {
                break;
            }
            try {
                scanDir("file:///" + root + "Books/", found, 0);
            } catch (SecurityException e) {
                if (!isC) {
                    break; // пользователь запретил доступ к карте: прекращаем сразу
                }
            } catch (Exception e) {
                // диск недоступен
            }
        }
        return found;
    }

    private static void scanDir(String dir, Vector found, int depth) {
        Vector subdirs = new Vector();
        FileConnection fc = null;
        try {
            fc = (FileConnection) Connector.open(dir, Connector.READ);
            if (fc.exists() && fc.isDirectory()) {
                Enumeration e = fc.list();
                while (e.hasMoreElements()) {
                    String name = (String) e.nextElement();
                    if (name.endsWith("/")) {
                        if (depth > 0) {
                            subdirs.addElement(dir + name);
                        }
                    } else if (name.toLowerCase().endsWith(".spb")
                            && !found.contains(dir + name)) {
                        found.addElement(dir + name);
                    }
                }
            }
        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            // диск недоступен или папки нет
        } finally {
            if (fc != null) {
                try {
                    fc.close();
                } catch (Exception e) {
                    // ignore
                }
            }
        }
        for (int i = 0; i < subdirs.size(); i++) {
            scanDir((String) subdirs.elementAt(i), found, depth - 1);
        }
    }

    /** Прочитать len байт со смещения off из ресурса JAR. */
    private static byte[] readSlice(String path, int off, int len) throws IOException {
        InputStream is = Book.class.getResourceAsStream(path);
        if (is == null) {
            throw new IOException("нет файла " + path);
        }
        try {
            long need = off;
            while (need > 0) {
                long k = is.skip(need);
                if (k <= 0) {
                    if (is.read() < 0) {
                        throw new IOException("файл короче оглавления");
                    }
                    k = 1;
                }
                need -= k;
            }
            byte[] b = new byte[len];
            int got = 0;
            while (got < len) {
                int k = is.read(b, got, len - got);
                if (k < 0) {
                    throw new IOException("файл обрезан");
                }
                got += k;
            }
            return b;
        } finally {
            try {
                is.close();
            } catch (IOException e) {
                // ignore
            }
        }
    }

    /** Декодировать 1-байтовую кириллицу C1 (без словаря) в строку. */
    static String decodeC1(byte[] b) {
        return decodeC1(b, null);
    }

    /** Декодировать 1-байтовую кириллицу C1 + словарные токены 0xD2..0xFE в строку без потерь. */
    static String decodeC1(byte[] b, String[] dict) {
        int n = b.length;
        int cap = dict != null ? (n + (n >> 1) + 64) : n;
        char[] out = new char[cap];
        int k = 0;
        int i = 0;
        int clen = C1.length();
        int dlen = dict != null ? dict.length : 0;
        while (i < n) {
            int v = b[i++] & 0xFF;
            if (v < 0x80) {
                if (k >= out.length) {
                    char[] nx = new char[out.length + (out.length >> 1) + 64];
                    System.arraycopy(out, 0, nx, 0, k);
                    out = nx;
                }
                out[k++] = (char) v;
            } else if (v == 0xFF && i + 1 < n) {
                int hi = b[i++] & 0xFF;
                int lo = b[i++] & 0xFF;
                if (k >= out.length) {
                    char[] nx = new char[out.length + (out.length >> 1) + 64];
                    System.arraycopy(out, 0, nx, 0, k);
                    out = nx;
                }
                out[k++] = (char) ((hi << 8) | lo);
            } else {
                int idx = v - 0x80;
                if (idx >= 0 && idx < clen) {
                    if (k >= out.length) {
                        char[] nx = new char[out.length + (out.length >> 1) + 64];
                        System.arraycopy(out, 0, nx, 0, k);
                        out = nx;
                    }
                    out[k++] = C1.charAt(idx);
                } else {
                    int ti = idx - clen;
                    if (ti >= 0 && ti < dlen) {
                        String tok = dict[ti];
                        int tl = tok.length();
                        if (k + tl > out.length) {
                            char[] nx = new char[out.length + (out.length >> 1) + tl + 64];
                            System.arraycopy(out, 0, nx, 0, k);
                            out = nx;
                        }
                        tok.getChars(0, tl, out, k);
                        k += tl;
                    } else {
                        if (k >= out.length) {
                            char[] nx = new char[out.length + (out.length >> 1) + 64];
                            System.arraycopy(out, 0, nx, 0, k);
                            out = nx;
                        }
                        out[k++] = '?';
                    }
                }
            }
        }
        return new String(out, 0, k);
    }

    /** Читает ресурс из JAR как текст UTF-8. */
    static String readRes(String path) throws IOException {
        InputStream is = Book.class.getResourceAsStream(path);
        if (is == null) {
            throw new IOException("нет файла " + path);
        }
        InputStreamReader r = new InputStreamReader(is, "UTF-8");
        StringBuffer sb = new StringBuffer(4096);
        char[] buf = new char[512];
        try {
            int k;
            while ((k = r.read(buf, 0, buf.length)) > 0) {
                sb.append(buf, 0, k);
            }
        } finally {
            r.close();
        }
        if (sb.length() > 0 && sb.charAt(0) == '﻿') {
            sb.deleteCharAt(0);
        }
        return sb.toString();
    }
}
