package sprav;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Клиент шлюза: рукопожатие Noise IK и команды поверх потоков. Потоки даёт
 * SocketConnection на телефоне или java.net.Socket в тесте на ПК.
 * Кадр: 2 байта длины (big-endian) + сообщение Noise.
 */
final class GwClient {

    static final byte[] PROLOGUE = NoiseIK.ascii("nokia3109-gw-1");

    private final DataInputStream in;
    private final DataOutputStream out;
    private NoiseIK noise;
    long handshakeMs;

    GwClient(DataInputStream in, DataOutputStream out) {
        this.in = in;
        this.out = out;
    }

    private void send(byte[] b) throws IOException {
        out.writeShort(b.length);
        if (b.length <= 2048) {
            out.write(b);
            out.flush();
            return;
        }
        // большой кусок (запись голоса) - по 1 КБ, чтобы было видно, сколько ушло
        for (int off = 0; off < b.length; off += 1024) {
            int k = Math.min(1024, b.length - off);
            out.write(b, off, k);
            out.flush();
            sent = off + k;
            if (onFrame != null) {
                onFrame.run();
            }
        }
    }

    // ---- ход текущего запроса (для полосы загрузки) ----
    /** Сколько байт ответа пришло; сколько всего (-1 - шлюз не сказал). */
    volatile int got;
    volatile int total = -1;
    /** Сколько байт запроса ушло из скольких. */
    volatile int sent;
    volatile int sendTotal;
    /** Когда запрос ушёл и когда пришёл первый кусок ответа. */
    volatile long askedAt;
    volatile long firstAt;
    /** Шлюз понимает «P » - присылает размер ответа первым кадром. Старый шлюз - нет. */
    boolean sizes = true;
    private static final byte[] P_ = {'P', ' '};

    private byte[] recv() throws IOException {
        int n = in.readUnsignedShort();
        byte[] b = new byte[n];
        in.readFully(b);
        return b;
    }

    /**
     * Рукопожатие. myPriv - статический ключ телефона, serverPub - ключ шлюза, eph - 32 случайных байта,
     * hello - нагрузка первого сообщения (например «ENROLL 12345678») или null.
     * Возвращает ответ шлюза: OK или ENROLLED. Чужой телефон шлюз молча отключает - тогда исключение.
     */
    String handshake(byte[] myPriv, byte[] serverPub, byte[] eph, String hello) throws IOException {
        return handshake(myPriv, null, serverPub, eph, null, null, null, hello);
    }

    /** С заранее посчитанными sPub, ePub, es, ss (любое может быть null). */
    String handshake(byte[] myPriv, byte[] myPub, byte[] serverPub, byte[] eph, byte[] ePub, byte[] es,
                     byte[] ss, String hello) throws IOException {
        long t0 = System.currentTimeMillis();
        noise = new NoiseIK(true, myPriv, myPub, serverPub, PROLOGUE);
        byte[] p = new byte[0];
        if (hello != null) {
            p = hello.getBytes("UTF-8");
        }
        send(noise.writeHandshake(p, eph, ePub, es, ss));
        byte[] reply;
        try {
            reply = recv();
        } catch (java.io.EOFException e) {
            throw new SecurityException("шлюз закрыл соединение: телефон не зарегистрирован или код неверный");
        }
        byte[] st = noise.readHandshake(reply);    // подделка или чужой шлюз - SecurityException
        handshakeMs = System.currentTimeMillis() - t0;
        return new String(st, "UTF-8");
    }

    /** Команда со сжатием: шлюз отвечает zlib, телефон распаковывает (Inflate). */
    synchronized byte[] callZ(String cmd) throws IOException {
        byte[] z = call("Z " + cmd);
        lastWire = z.length;
        return Inflate.zlib(z);
    }

    /** Сколько байт реально пришло по сети в последнем callZ. */
    int lastWire;

    /** Команда и ответ целиком (шлюз шлёт куски и пустой кадр в конце). */
    synchronized byte[] call(String cmd) throws IOException {
        byte[] c;
        try {
            c = cmd.getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            c = cmd.getBytes();
        }
        return callRaw(c);
    }

    /** Команда байтами: строка-заголовок, перевод строки и двоичные данные (кусок записи). */
    /** Вызывается на каждый пришедший кусок ответа: сторож видит, что данные идут. */
    Runnable onFrame;

    synchronized byte[] callRaw(byte[] c) throws IOException {
        boolean ask = sizes;
        byte[] msg = ask ? NoiseIK.cat(P_, c) : c;
        got = 0;
        total = -1;
        sent = 0;
        sendTotal = msg.length;
        firstAt = 0;
        askedAt = System.currentTimeMillis();
        send(noise.send.encrypt(new byte[0], msg));
        sent = msg.length;
        byte[] acc = null;
        int n = 0;
        boolean first = true;
        boolean header = false;
        while (true) {
            byte[] pt = noise.recv.decrypt(new byte[0], recv());
            if (pt == null) {
                throw new SecurityException("шлюз: подделанный ответ");
            }
            if (firstAt == 0) {
                firstAt = System.currentTimeMillis();
            }
            if (first && ask && pt.length > 1 && pt[0] == '#') {
                // размер ответа: буфер сразу нужной длины, без склеек и лишних копий
                int t = 0;
                for (int i = 1; i < pt.length && t < 100000000; i++) {
                    t = t * 10 + (pt[i] - '0');
                }
                total = t;
                if (t > 0 && t <= 4000000) {
                    acc = new byte[t];
                }
                header = true;
                first = false;
                if (onFrame != null) {
                    onFrame.run();
                }
                continue;
            }
            first = false;
            if (pt.length == 0) {
                break;
            }
            if (acc == null || n + pt.length > acc.length) {
                int cap = acc == null ? 4096 : acc.length * 2;
                while (cap < n + pt.length) {
                    cap *= 2;
                }
                byte[] b = new byte[cap];
                if (acc != null) {
                    System.arraycopy(acc, 0, b, 0, n);
                }
                acc = b;
            }
            System.arraycopy(pt, 0, acc, n, pt.length);
            n += pt.length;
            got = n;
            if (onFrame != null) {
                onFrame.run();
            }
        }
        if (ask && !header) {
            sizes = false;              // старый шлюз не понял «P » - повторить по-старому
            return callRaw(c);
        }
        if (acc == null) {
            return new byte[0];
        }
        if (acc.length == n) {
            return acc;
        }
        byte[] r = new byte[n];
        System.arraycopy(acc, 0, r, 0, n);
        return r;
    }

    /** Строка о ходе запроса: «Получено 12 из 48 КБ, 3,1 КБ/с, ещё ~11 с». */
    String progressLine() {
        long now = System.currentTimeMillis();
        int st = sendTotal;
        int sn = sent;
        int g = got;
        int t = total;
        if (st > 4096 && sn < st) {
            return "Отправлено " + kb(sn) + " из " + kb(st) + " КБ";
        }
        if (g == 0 && t < 0) {
            return "Жду ответ шлюза: " + (askedAt > 0 ? (now - askedAt) / 1000 : 0) + " с";
        }
        StringBuffer sb = new StringBuffer("Получено ").append(kb(g));
        if (t >= 0) {
            sb.append(" из ").append(kb(t));
        }
        sb.append(" КБ");
        long dt = now - firstAt;
        if (firstAt > 0 && dt > 1500 && g > 0) {
            long bps = g * 1000L / dt;
            sb.append(", ").append(kb((int) bps)).append(" КБ/с");
            if (t > g && bps > 0) {
                sb.append(", ещё ~").append((t - g) / bps + 1).append(" с");
            }
        }
        return sb.toString();
    }

    /** Процент готовности или -1, если неизвестно. */
    int percent() {
        int st = sendTotal;
        if (st > 4096 && sent < st) {
            return (int) (sent * 100L / st);
        }
        int t = total;
        if (t > 0) {
            return (int) (got * 100L / t);
        }
        return t == 0 ? 100 : -1;
    }

    // ---- труба (после «TCP host port», см. GwPipe): кадры байтов в обе стороны ----

    /** Кусок в трубу; пустой - «я закончил». Не synchronized: чтение идёт параллельно. */
    void pipeSend(byte[] b, int off, int len) throws IOException {
        byte[] p = new byte[len];
        System.arraycopy(b, off, p, 0, len);
        byte[] ct = noise.send.encrypt(new byte[0], p);
        synchronized (out) {
            out.writeShort(ct.length);
            out.write(ct);
            out.flush();
        }
    }

    /** Следующий кусок из трубы; пустой - другая сторона закрыла. */
    byte[] pipeRecv() throws IOException {
        byte[] pt = noise.recv.decrypt(new byte[0], recv());
        if (pt == null) {
            throw new SecurityException("шлюз: подделанный кадр в трубе");
        }
        return pt;
    }

    /** Килобайты: до 10 КБ с одной цифрой после запятой. */
    static String kb(int b) {
        if (b < 10240) {
            int d = b * 10 / 1024;
            return d / 10 + "," + d % 10;
        }
        return String.valueOf(b / 1024);
    }
}
