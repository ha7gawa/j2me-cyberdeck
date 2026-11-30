package sprav;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Труба через шлюз: после команды «TCP host port» соединение со шлюзом - просто поток байтов
 * до host:port, каждый кусок в своём зашифрованном кадре Noise. Пустой кадр - конец.
 * Чтение и запись можно вести из разных потоков: у направлений свои ключи и счётчики.
 */
final class GwPipe {
    private final GwClient c;
    private final Object wlock = new Object();
    private byte[] buf = new byte[0];
    private int pos;
    private boolean eof;
    /** Сколько байт прошло (для экрана). */
    volatile long inBytes;
    volatile long outBytes;

    /** Закрыть сокет (ставит тот, кто открыл соединение). */
    Runnable closer;

    GwPipe(GwClient c) {
        this.c = c;
    }

    /** Сказать «конец» и закрыть соединение. */
    void close() {
        try {
            c.pipeSend(new byte[0], 0, 0);
        } catch (Throwable e) {
            // уже закрыто
        }
        if (closer != null) {
            closer.run();
        }
    }

    /** Открыть трубу к host:port. Ответ шлюза не OK - исключение с его текстом. */
    static GwPipe open(GwClient c, String host, int port) throws IOException {
        byte[] r = c.call("TCP " + host + " " + port);
        String s;
        try {
            s = new String(r, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            s = new String(r);
        }
        if (!s.equals("OK")) {
            throw new IOException(s.startsWith("ERR ") ? s.substring(4) : s);
        }
        return new GwPipe(c);
    }

    final InputStream in = new InputStream() {
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            while (pos >= buf.length) {
                if (eof) {
                    return -1;
                }
                buf = c.pipeRecv();
                pos = 0;
                if (buf.length == 0) {
                    eof = true;
                }
            }
            int n = Math.min(len, buf.length - pos);
            System.arraycopy(buf, pos, b, off, n);
            pos += n;
            inBytes += n;
            return n;
        }

        public int available() {
            return buf.length - pos;
        }
    };

    /** Запись копится до flush() - тогда уходит кадрами до 4000 байт. */
    final OutputStream out = new OutputStream() {
        private byte[] ob = new byte[512];
        private int on;

        public void write(int b) throws IOException {
            write(new byte[] {(byte) b}, 0, 1);
        }

        public void write(byte[] b, int off, int len) throws IOException {
            synchronized (wlock) {
                if (on + len > ob.length) {
                    byte[] x = new byte[Math.max(ob.length * 2, on + len)];
                    System.arraycopy(ob, 0, x, 0, on);
                    ob = x;
                }
                System.arraycopy(b, off, ob, on, len);
                on += len;
            }
        }

        public void flush() throws IOException {
            synchronized (wlock) {
                int off = 0;
                while (off < on) {
                    int k = Math.min(4000, on - off);
                    c.pipeSend(ob, off, k);
                    off += k;
                }
                outBytes += on;
                on = 0;
                if (ob.length > 8192) {
                    ob = new byte[512];
                }
            }
        }

        public void close() throws IOException {
            flush();
            c.pipeSend(new byte[0], 0, 0);
        }
    };
}
