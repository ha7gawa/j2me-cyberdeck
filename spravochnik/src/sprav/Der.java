package sprav;

import java.util.Vector;

/**
 * Разбор ASN.1 DER: каждый элемент - тег, длина, значение (TLV).
 * Код из главы «Сертификаты X.509». Только то, что нужно для X.509:
 * однобайтовые теги, длины до 4 байт.
 */
public final class Der {

    public static final int BOOLEAN = 0x01;
    public static final int INTEGER = 0x02;
    public static final int BIT_STRING = 0x03;
    public static final int OCTET_STRING = 0x04;
    public static final int OID = 0x06;
    public static final int UTF8 = 0x0c;
    public static final int PRINTABLE = 0x13;
    public static final int IA5 = 0x16;
    public static final int UTC_TIME = 0x17;
    public static final int GEN_TIME = 0x18;
    public static final int SEQUENCE = 0x30;
    public static final int SET = 0x31;

    final byte[] b;
    /** Начало элемента (байт тега), начало значения, конец (не включая). */
    final int start;
    final int valStart;
    final int end;
    final int tag;

    private Der(byte[] b, int start) {
        this.b = b;
        this.start = start;
        tag = b[start] & 0xFF;
        if ((tag & 0x1F) == 0x1F) {
            throw new IllegalArgumentException("DER: многобайтовый тег не поддерживается");
        }
        int p = start + 1;
        int len = b[p++] & 0xFF;
        if (len >= 0x80) {                      // длинная форма: 0x8N и N байт длины
            int n = len & 0x7F;
            if (n == 0 || n > 4) {
                throw new IllegalArgumentException("DER: длина " + n + " байт");
            }
            len = 0;
            for (int i = 0; i < n; i++) {
                len = (len << 8) | (b[p++] & 0xFF);
            }
        }
        valStart = p;
        end = p + len;
        if (len < 0 || end > b.length) {
            throw new IllegalArgumentException("DER: элемент выходит за границу данных");
        }
    }

    public static Der parse(byte[] b) {
        return new Der(b, 0);
    }

    public int length() {
        return end - valStart;
    }

    /** Вложенные элементы (для SEQUENCE, SET, [n] с конструкцией). */
    public Vector children() {
        Vector v = new Vector();
        int p = valStart;
        while (p < end) {
            Der c = new Der(b, p);
            if (c.end > end) {
                throw new IllegalArgumentException("DER: вложенный элемент шире родителя");
            }
            v.addElement(c);
            p = c.end;
        }
        return v;
    }

    public Der child(int i) {
        return (Der) children().elementAt(i);
    }

    /** Байты значения. */
    public byte[] value() {
        byte[] r = new byte[length()];
        System.arraycopy(b, valStart, r, 0, r.length);
        return r;
    }

    /** Элемент целиком: тег, длина и значение (то, что подписывают). */
    public byte[] whole() {
        byte[] r = new byte[end - start];
        System.arraycopy(b, start, r, 0, r.length);
        return r;
    }

    /** OID в точечной записи: первые два числа в одном байте 40*a + b, дальше по 7 бит. */
    public String oid() {
        StringBuffer sb = new StringBuffer();
        long v = 0;
        boolean first = true;
        for (int p = valStart; p < end; p++) {
            v = (v << 7) | (b[p] & 0x7F);
            if ((b[p] & 0x80) == 0) {
                if (first) {
                    int a = v < 80 ? (int) (v / 40) : 2;
                    sb.append(a).append('.').append(v - 40L * a);
                    first = false;
                } else {
                    sb.append('.').append(v);
                }
                v = 0;
            }
        }
        return sb.toString();
    }

    /** Строки: UTF8String, PrintableString, IA5String. */
    public String string() {
        try {
            return new String(b, valStart, length(), "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return new String(b, valStart, length());
        }
    }

    /** Время как число ГГГГММДДччммсс (UTCTime: годы 50-99 - это 19xx). */
    public long time() {
        String s = string();
        if (tag == UTC_TIME) {
            int yy = Integer.parseInt(s.substring(0, 2));
            s = (yy < 50 ? "20" : "19") + s;
        }
        return Long.parseLong(s.substring(0, 14));
    }

    /** BIT STRING без первого байта (число неиспользованных бит). */
    public byte[] bits() {
        byte[] r = new byte[length() - 1];
        System.arraycopy(b, valStart + 1, r, 0, r.length);
        return r;
    }
}
