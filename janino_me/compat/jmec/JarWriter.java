package jmec;

import java.io.ByteArrayOutputStream;

/**
 * Пишет ZIP/JAR в память. Файлы хранятся без сжатия (метод STORED):
 * так проще, а для маленьких мидлетов размер почти не важен.
 * Формат: локальный заголовок + данные для каждого файла,
 * затем центральный каталог и запись его конца.
 */
public final class JarWriter {

    private static final int[] CRC = new int[256];

    static {
        for (int n = 0; n < 256; n++) {
            int c = n;
            for (int k = 0; k < 8; k++) {
                c = (c & 1) != 0 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1;
            }
            CRC[n] = c;
        }
    }

    /** CRC-32 как в ZIP (полином 0xEDB88320, отражённый). */
    public static int crc32(byte[] b, int off, int len) {
        int c = 0xFFFFFFFF;
        for (int i = 0; i < len; i++) {
            c = CRC[(c ^ b[off + i]) & 0xFF] ^ (c >>> 8);
        }
        return ~c;
    }

    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private final ByteArrayOutputStream dir = new ByteArrayOutputStream();
    private int count;

    // Фиксированная дата 2026-01-01 00:00 в формате DOS.
    private static final int DOS_TIME = 0;
    private static final int DOS_DATE = ((2026 - 1980) << 9) | (1 << 5) | 1;

    public void add(String name, byte[] content) {
        byte[] nm = utf8(name);
        int crc = crc32(content, 0, content.length);
        int offset = data.size();

        le32(data, 0x04034b50);        // локальный заголовок
        le16(data, 10);                // версия для распаковки 1.0
        le16(data, 0x0800);            // флаг: имя в UTF-8
        le16(data, 0);                 // метод STORED
        le16(data, DOS_TIME);
        le16(data, DOS_DATE);
        le32(data, crc);
        le32(data, content.length);    // сжатый размер
        le32(data, content.length);    // исходный размер
        le16(data, nm.length);
        le16(data, 0);                 // длина extra
        data.write(nm, 0, nm.length);
        data.write(content, 0, content.length);

        le32(dir, 0x02014b50);         // запись центрального каталога
        le16(dir, 20);                 // создано: версия 2.0
        le16(dir, 10);
        le16(dir, 0x0800);
        le16(dir, 0);
        le16(dir, DOS_TIME);
        le16(dir, DOS_DATE);
        le32(dir, crc);
        le32(dir, content.length);
        le32(dir, content.length);
        le16(dir, nm.length);
        le16(dir, 0);                  // extra
        le16(dir, 0);                  // комментарий
        le16(dir, 0);                  // номер диска
        le16(dir, 0);                  // внутренние атрибуты
        le32(dir, 0);                  // внешние атрибуты
        le32(dir, offset);
        dir.write(nm, 0, nm.length);
        count++;
    }

    public byte[] finish() {
        int dirOffset = data.size();
        byte[] d = dir.toByteArray();
        data.write(d, 0, d.length);
        le32(data, 0x06054b50);        // конец центрального каталога
        le16(data, 0);
        le16(data, 0);
        le16(data, count);
        le16(data, count);
        le32(data, d.length);
        le32(data, dirOffset);
        le16(data, 0);                 // длина комментария
        return data.toByteArray();
    }

    static byte[] utf8(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s.getBytes();
        }
    }

    private static void le16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >>> 8) & 0xFF);
    }

    private static void le32(ByteArrayOutputStream o, int v) {
        le16(o, v);
        le16(o, v >>> 16);
    }
}
