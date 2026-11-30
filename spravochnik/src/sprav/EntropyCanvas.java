package sprav;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Сбор энтропии с клавиш (глава «Случайные числа»).
 * Фоновый поток непрерывно увеличивает счётчик; при нажатии берётся,
 * сколько «тиков» прошло с прошлого нажатия. Младшие биты этого числа
 * зависят от дрожания пальца и планировщика потоков - их не угадать.
 * Всё (тики, время, код клавиши) смешивается в SHA-256.
 */
final class EntropyCanvas extends Canvas implements Runnable {

    static final int NEED = 64;                 // ~2 бита на нажатие -> около 128 бит

    private final Sha256 pool = new Sha256();
    private volatile long ticks;
    private volatile boolean running = true;
    private long lastTicks;
    private int presses;
    private long lastDelta;
    private String keyHex;
    /** Готовые 32 байта после NEED нажатий (null - ещё не готово). Нужны экрану «Шлюз». */
    volatile byte[] result;

    EntropyCanvas() {
        Thread t = new Thread(this);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public void run() {
        int k = 0;
        while (running) {
            ticks++;
            if (++k == 4096) {
                k = 0;
                Thread.yield();                 // не мешать интерфейсу
            }
        }
    }

    void stop() {
        running = false;
    }

    protected void hideNotify() {
        if (keyHex != null) {
            running = false;
        }
    }

    private void feed(long v) {
        byte[] b = new byte[8];
        for (int i = 0; i < 8; i++) {
            b[i] = (byte) (v >>> (8 * i));
        }
        pool.update(b, 0, 8);
    }

    protected void keyPressed(int code) {
        if (keyHex != null) {
            return;
        }
        long t = ticks;
        lastDelta = t - lastTicks;
        lastTicks = t;
        feed(lastDelta);
        feed(System.currentTimeMillis());
        feed(code);
        presses++;
        if (presses >= NEED) {
            byte[] seed = pool.digest();
            Drbg d = new Drbg(seed);
            byte[] key = d.generate(32);
            result = key;
            keyHex = Hex.hex(key, 0, 16) + "\n" + Hex.hex(key, 16, 16);
            running = false;
        }
        repaint();
    }

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        g.setColor(0x0a1428);
        g.fillRect(0, 0, w, h);
        Font f = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        g.setFont(f);
        int lh = f.getHeight();
        int y = 2;
        g.setColor(0x9fd0ff);
        if (keyHex == null) {
            g.drawString("Жми любые клавиши", 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh;
            g.drawString("неровно, вразнобой.", 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh + 4;
            g.setColor(0x1f3c66);
            g.fillRect(2, y, w - 4, 10);
            g.setColor(0x40e0a0);
            g.fillRect(2, y, (w - 4) * presses / NEED, 10);
            y += 14;
            g.setColor(0xffffff);
            g.drawString(presses + " из " + NEED, 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh;
            g.drawString("тиков: " + lastDelta, 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh;
            g.drawString("младшие 8 бит: " + Integer.toBinaryString((int) (lastDelta & 0xFF) | 0x100).substring(1),
                    2, y, Graphics.TOP | Graphics.LEFT);
        } else {
            g.drawString("Готово: 64 нажатия", 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh;
            g.drawString("SHA-256 -> ChaCha20:", 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh + 2;
            g.setColor(0x40e0a0);
            int nl = keyHex.indexOf('\n');
            g.drawString(keyHex.substring(0, nl), 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh;
            g.drawString(keyHex.substring(nl + 1), 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh + 4;
            g.setColor(0xffffff);
            g.drawString("Это 256-битный ключ.", 2, y, Graphics.TOP | Graphics.LEFT);
            y += lh;
            g.drawString("Повтори - будет другой.", 2, y, Graphics.TOP | Graphics.LEFT);
        }
    }
}
