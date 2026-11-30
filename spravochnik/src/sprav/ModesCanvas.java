package sprav;

import java.util.Random;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Режимы AES на картинке: исходная, ECB, CBC, CTR. Пиксели (4 байта ARGB) шифруются
 * как обычные данные, шифртекст снова показывается как пиксели. В ECB одинаковые
 * блоки дают одинаковый шифртекст - контуры видны. Код из главы «Режимы AES и оракул дополнения».
 */
final class ModesCanvas extends Canvas implements Runnable {

    static final int W = 64;

    private static final String[] NAMES = {
        "Исходная картинка",
        "ECB: контуры видны",
        "CBC: шум",
        "CTR: шум",
    };

    private final int[][] pics = new int[4][];
    private int mode;
    private Image shown;
    private volatile String status = "Рисую и шифрую...";

    ModesCanvas() {
        new Thread(this).start();
    }

    /** Своя картинка: крупные однотонные области, на них ECB и попадается. */
    static int[] draw() {
        Image img = Image.createImage(W, W);
        Graphics g = img.getGraphics();
        g.setColor(0xFFFFFF);
        g.fillRect(0, 0, W, W);
        g.setColor(0x2050C0);                   // корпус телефона
        g.fillRoundRect(16, 2, 32, 60, 10, 10);
        g.setColor(0xA0D0A0);                   // экран
        g.fillRect(21, 8, 22, 18);
        g.setColor(0x000000);
        g.drawLine(24, 20, 30, 12);             // «график» на экране
        g.drawLine(30, 12, 34, 17);
        g.drawLine(34, 17, 40, 10);
        g.setColor(0xF0F0F0);                   // клавиши 3 x 4
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 3; c++) {
                g.fillRect(21 + c * 8, 31 + r * 7, 6, 5);
            }
        }
        g.setColor(0xE04020);                   // ключ слева
        g.fillArc(1, 40, 12, 12, 0, 360);
        g.fillRect(6, 24, 3, 18);
        g.fillRect(9, 26, 4, 3);
        g.fillRect(9, 31, 3, 3);
        int[] rgb = new int[W * W];
        img.getRGB(rgb, 0, W, 0, 0, W, W);
        return rgb;
    }

    static byte[] toBytes(int[] rgb) {
        byte[] b = new byte[rgb.length * 4];
        for (int i = 0; i < rgb.length; i++) {
            int v = rgb[i];
            b[4 * i] = (byte) (v >>> 24);
            b[4 * i + 1] = (byte) (v >>> 16);
            b[4 * i + 2] = (byte) (v >>> 8);
            b[4 * i + 3] = (byte) v;
        }
        return b;
    }

    static int[] toPixels(byte[] b) {
        int[] rgb = new int[b.length / 4];
        for (int i = 0; i < rgb.length; i++) {
            rgb[i] = 0xFF000000 | (b[4 * i + 1] & 0xFF) << 16 | (b[4 * i + 2] & 0xFF) << 8
                    | (b[4 * i + 3] & 0xFF);
        }
        return rgb;
    }

    /** ECB: каждый блок отдельно. */
    static byte[] ecb(byte[] w, byte[] d) {
        byte[] out = new byte[d.length];
        byte[] blk = new byte[16];
        byte[] o = new byte[16];
        for (int p = 0; p < d.length; p += 16) {
            System.arraycopy(d, p, blk, 0, 16);
            AES.encrypt(w, blk, o);
            System.arraycopy(o, 0, out, p, 16);
        }
        return out;
    }

    /** CBC: перед шифрованием блок XOR-ится с предыдущим шифртекстом. */
    static byte[] cbc(byte[] w, byte[] iv, byte[] d) {
        byte[] out = new byte[d.length];
        byte[] prev = new byte[16];
        System.arraycopy(iv, 0, prev, 0, 16);
        byte[] blk = new byte[16];
        for (int p = 0; p < d.length; p += 16) {
            for (int i = 0; i < 16; i++) {
                blk[i] = (byte) (d[p + i] ^ prev[i]);
            }
            AES.encrypt(w, blk, prev);
            System.arraycopy(prev, 0, out, p, 16);
        }
        return out;
    }

    /** CTR: XOR с AES(nonce || счётчик). */
    static byte[] ctr(byte[] w, byte[] nonce, byte[] d) {
        byte[] out = new byte[d.length];
        byte[] cb = new byte[16];
        System.arraycopy(nonce, 0, cb, 0, 12);
        byte[] ks = new byte[16];
        int n = 0;
        for (int p = 0; p < d.length; p += 16) {
            cb[12] = (byte) (n >>> 24);
            cb[13] = (byte) (n >>> 16);
            cb[14] = (byte) (n >>> 8);
            cb[15] = (byte) n;
            n++;
            AES.encrypt(w, cb, ks);
            for (int i = 0; i < 16 && p + i < d.length; i++) {
                out[p + i] = (byte) (d[p + i] ^ ks[i]);
            }
        }
        return out;
    }

    public void run() {
        try {
            int[] rgb = draw();
            pics[0] = rgb;
            byte[] d = toBytes(rgb);
            Random rnd = new Random(System.currentTimeMillis());
            byte[] key = new byte[16];
            byte[] iv = new byte[16];
            for (int i = 0; i < 16; i++) {
                key[i] = (byte) rnd.nextInt();
                iv[i] = (byte) rnd.nextInt();
            }
            byte[] w = AES.expand(key);
            long t0 = System.currentTimeMillis();
            pics[1] = toPixels(ecb(w, d));
            pics[2] = toPixels(cbc(w, iv, d));
            pics[3] = toPixels(ctr(w, iv, d));
            long dt = System.currentTimeMillis() - t0;
            status = "3 x " + d.length / 1024 + " КБ за " + dt + " мс";
            ResultLog.add("AES: режимы на картинке", "ECB, CBC, CTR по " + d.length
                    + " байт: всего " + dt + " мс\n");
            show(0);
        } catch (Throwable e) {
            status = "Ошибка: " + e;
            repaint();
        }
    }

    private void show(int m) {
        mode = m;
        int[] src = pics[m];
        if (src == null) {
            return;
        }
        // растянуть на свободное место ближайшим пикселем (на экране 128 x ~140)
        int fh = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL).getHeight();
        int sw = Math.max(W, Math.min(getWidth(), 2 * W));
        int sh = Math.max(W / 2, Math.min(getHeight() - 2 * fh - 2, 2 * W));
        int[] big = new int[sw * sh];
        for (int y = 0; y < sh; y++) {
            int sy = y * W / sh;
            for (int x = 0; x < sw; x++) {
                big[y * sw + x] = src[sy * W + x * W / sw];
            }
        }
        shown = Image.createRGBImage(big, sw, sh, false);
        repaint();
    }

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        g.setColor(0x000000);
        g.fillRect(0, 0, w, h);
        Font f = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        g.setFont(f);
        g.setColor(0xFFFFFF);
        if (shown != null) {
            g.drawImage(shown, w / 2, 0, Graphics.TOP | Graphics.HCENTER);
            g.drawString((mode + 1) + "/4 " + NAMES[mode], 2, h - 2 * f.getHeight(),
                    Graphics.TOP | Graphics.LEFT);
            g.drawString("<  >  " + status, 2, h - f.getHeight(), Graphics.TOP | Graphics.LEFT);
        } else {
            g.drawString(status, 2, 2, Graphics.TOP | Graphics.LEFT);
        }
    }

    protected void keyPressed(int key) {
        if (pics[3] == null) {
            return;
        }
        int a = getGameAction(key);
        if (a == RIGHT || a == DOWN || key == KEY_NUM6) {
            show((mode + 1) % 4);
        } else if (a == LEFT || a == UP || key == KEY_NUM4) {
            show((mode + 3) % 4);
        }
    }
}
