package games.voxel;

import java.util.Hashtable;

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Панель и надписи прямо в кадре (int[]), без drawString в игре: drawString на телефоне
 * стоит ~1,6 мс. Надпись один раз рисуется шрифтом телефона в картинку, из неё берётся
 * маска (1 - буква, 2 - тёмная обводка), дальше маска копируется в кадр.
 * Панель внизу (16 строк): 8 слотов по 16 пикселей, в каждом кубик-значок 14x14 и (в «Походе»)
 * число штук мелкими цифрами 3x5 (свой шрифт). Панель пересобирается только при перемене.
 * Здесь же рука с вещью, стрелка к маяку, номер слоя, заголовок задания, иней от озноба.
 */
final class Hud {
    static final int PH = 16, PY = Render.VH;
    /** Цифры 3x5 (по 3 бита на строку, сверху вниз) и знак «вниз». */
    private static final int[] DIG = {
        0x7B6F, 0x2C97, 0x73E7, 0x73CF, 0x5BC9, 0x79CF, 0x79EF, 0x7292, 0x7BEF, 0x7BCF, 0x24BA,
    };

    final int[] panel = new int[Render.MAX_SW * PH];
    private int panelKey = -1;
    private final int[][] icons = new int[Blk.ITEMS][];
    private final int[] handImg = Tex.hand();
    /** Рука с вещью под текущий свет: CW x CH, начало руки в (HX, HY). */
    static final int HX = 6, HY = 14, CW = Tex.HAND_W + HX, CH = Tex.HAND_H + HY;
    private final int[] comp = new int[CW * CH];
    private final int[] handL = new int[CH], handR = new int[CH];
    private int compKey = -1;
    private final Hashtable masks = new Hashtable();
    private Font font;

    /** Значок вещи 14x14 (кэш). */
    int[] icon(int id) {
        if (icons[id] == null) {
            icons[id] = Tex.item(id);
        }
        return icons[id];
    }

    /** Нарисовать панель (кэш - перерисовка только при смене слота, содержимого или ширины). */
    void panel(int[] fb, Play p) {
        panel(fb, p, Render.SW, Render.VH);
    }

    void panel(int[] fb, Play p, int sw, int vh) {
        int key = (p.sel + (p.quest ? p.inv.version * 8 + 4 : p.hotVer * 8)) * 2 + (sw == Render.SW ? 0 : 1);
        if (key != panelKey) {
            buildPanel(p, sw);
            panelKey = key;
        }
        System.arraycopy(panel, 0, fb, vh * sw, sw * PH);
    }

    private void buildPanel(Play p, int sw) {
        int len = sw * PH;
        for (int i = 0; i < len; i++) {
            panel[i] = 0x14181E;
        }
        int cellW = sw / 8;
        int ix = (cellW - 14) / 2;
        for (int s = 0; s < 8; s++) {
            int x0 = s * cellW;
            boolean on = s == p.sel;
            int frame = on ? 0xFFD040 : 0x3A4450;
            for (int k = 0; k < cellW; k++) {
                if (on || (k > 0 && k < cellW - 1)) {
                    panel[x0 + k] = frame;
                    panel[15 * sw + x0 + k] = frame;
                }
            }
            for (int k = 0; k < 16; k++) {
                if (on || (k > 0 && k < 15)) {
                    panel[k * sw + x0] = frame;
                    panel[k * sw + x0 + cellW - 1] = frame;
                }
            }
            if (on) {
                for (int y = 1; y < 15; y++) {
                    for (int x = 1; x < cellW - 1; x++) {
                        panel[y * sw + x0 + x] = 0x34404C;
                    }
                }
            }
            int id = p.quest ? p.inv.id[s] : p.hot[s];
            if (id == 0) {
                continue;
            }
            blit(panel, sw, icon(id), x0 + ix, 1, 256);
            if (p.quest && !Blk.tool(id)) {
                number(panel, sw, x0 + cellW - 1, 10, p.inv.n[s]);
            }
        }
    }

    /** Значок 14x14 в массив шириной sw (br - яркость из 256). */
    static void blit(int[] dst, int sw, int[] ic, int x0, int y0, int br) {
        for (int y = 0; y < 14; y++) {
            for (int x = 0; x < 14; x++) {
                int c = ic[y * 14 + x];
                if (c != 0) {
                    dst[(y + y0) * sw + x0 + x] = br == 256 ? c & 0xFFFFFF : Tex.mul(c, br);
                }
            }
        }
    }

    /** Число мелкими цифрами с тёмной обводкой; xr - правый край. */
    static void number(int[] dst, int sw, int xr, int y0, int v) {
        int n = v >= 10 ? 2 : 1;
        int x0 = xr - n * 4 + 1;
        for (int i = 0; i < n; i++) {
            int d = n == 2 && i == 0 ? v / 10 % 10 : v % 10;
            glyph(dst, sw, x0 + i * 4, y0, DIG[d], 0xFFFFFF);
        }
    }

    /** Знак 3x5 с тёмной обводкой. */
    static void glyph(int[] dst, int sw, int x0, int y0, int bits, int color) {
        for (int y = -1; y <= 5; y++) {
            for (int x = -1; x <= 3; x++) {
                int xx = x0 + x, yy = y0 + y;
                if (xx < 0 || xx >= sw || yy < 0 || (yy + 1) * sw > dst.length) {
                    continue;
                }
                if (on(bits, x, y)) {
                    dst[yy * sw + xx] = color;
                } else if (on(bits, x - 1, y) || on(bits, x + 1, y) || on(bits, x, y - 1) || on(bits, x, y + 1)) {
                    dst[yy * sw + xx] = 0x101010;
                }
            }
        }
    }

    private static boolean on(int bits, int x, int y) {
        return x >= 0 && x < 3 && y >= 0 && y < 5 && (bits >> ((4 - y) * 3 + 2 - x) & 1) != 0;
    }

    /** Рука в правом нижнем углу вида, с вещью из слота (или лучшим инструментом); br - свет 0..256. */
    void hand(int[] fb, Play p, int br) {
        hand(fb, p, br, Render.SW, Render.VH);
    }

    void hand(int[] fb, Play p, int br, int sw, int vh) {
        int item = p.selected();
        if (p.quest && !Blk.placeable(item) && !Blk.tool(item)) {
            int t = p.inv.tool();
            item = t == 0 ? 0 : Blk.CHOP + t - 1;
        }
        int key = (item * 512 + br) * 2 + (p.eyeWater ? 1 : 0);
        if (key != compKey) {
            compKey = key;
            buildHand(item, br, p.eyeWater);
        }
        // покачивание при ходьбе и взмах при сломе/постройке
        int sinB = Mth.sin(p.bob * 64);
        int bx = (sinB * 3) >> 16;
        int by;
        if (p.swing > 0) {
            by = p.swing * 3;
        } else {
            int s2 = (sinB * 2) >> 16;
            by = s2 < 0 ? -s2 : s2;
        }
        int x0 = sw - Tex.HAND_W - 2 + bx - HX, y0 = vh - Tex.HAND_H + 6 + by - HY;
        final int[] c = comp, hl = handL, hr = handR;
        int yStart = y0 < 0 ? -y0 : 0;
        int yEnd = y0 + CH > vh ? vh - y0 : CH;
        for (int y = yStart; y < yEnd; y++) {
            int xl = hl[y], xr = hr[y];
            if (xl >= xr) {
                continue;
            }
            if (x0 + xl < 0) {
                xl = -x0;
            }
            if (x0 + xr > sw) {
                xr = sw - x0;
            }
            int o = (y0 + y) * sw + x0, q = y * CW;
            for (int x = xl; x < xr; x++) {
                int v = c[q + x];
                if (v != 0) {
                    fb[o + x] = v;
                }
            }
        }
    }

    /** Собрать руку с вещью (вещь сзади, рука спереди) под свет br и воду. */
    private void buildHand(int item, int br, boolean water) {
        for (int i = 0; i < comp.length; i++) {
            comp[i] = 0;
        }
        if (item != 0) {
            int[] ic = icon(item);
            boolean tool = Blk.tool(item);
            int sc = tool ? 2 : 1;
            int ix = tool ? 0 : HX + 8, iy = tool ? 0 : HY;
            for (int y = 0; y < 14 * sc; y++) {
                for (int x = 0; x < 14 * sc; x++) {
                    int v = ic[(y / sc) * 14 + x / sc];
                    if (v != 0 && iy + y < CH && ix + x < CW) {
                        comp[(iy + y) * CW + ix + x] = v;
                    }
                }
            }
        }
        for (int y = 0; y < Tex.HAND_H; y++) {
            for (int x = 0; x < Tex.HAND_W; x++) {
                int v = handImg[y * Tex.HAND_W + x];
                if (v != 0) {
                    comp[(y + HY) * CW + x + HX] = v;
                }
            }
        }
        for (int y = 0; y < CH; y++) {
            int l = CW, r = 0, q = y * CW;
            for (int x = 0; x < CW; x++) {
                int v = comp[q + x];
                if (v != 0) {
                    v = Tex.mul(v, br);
                    if (water) {
                        v = Tex.mix(v, 0x1C5488, 110);
                    }
                    comp[q + x] = v | 0x010101;
                    if (x < l) {
                        l = x;
                    }
                    r = x + 1;
                }
            }
            handL[y] = l;
            handR[y] = r;
        }
    }

    /** Стрелка к маяку вверху справа (16 направлений) и номер слоя под ногами. */
    void compass(int[] fb, Play p) {
        compass(fb, p, Render.SW);
    }

    void compass(int[] fb, Play p, int sw) {
        if (p.quest && !p.q.done() && (p.q.stage == Quest.COPPER || p.q.stage == Quest.GEM)) {
            // слой под ногами: «вниз» и число
            glyph(fb, sw, sw - 14, 3, DIG[10], 0xFFE080);
            number(fb, sw, sw - 2, 3, (p.y >> 8) & 31);
        }
        if (!p.quest || p.q.stage != Quest.BEACON || p.w.bx < 0) {
            return;
        }
        int dx = (p.w.bx << 8) + 128 - p.x, dz = (p.w.bz << 8) + 128 - p.z;
        int best = 0;
        long bd = Long.MIN_VALUE;
        for (int k = 0; k < 16; k++) {
            int a = p.yaw + k * 64;
            long d = (long) dx * Mth.sin(a) + (long) dz * Mth.cos(a);
            if (d > bd) {
                bd = d;
                best = k;
            }
        }
        // стрелка: от центра (cx, cy) в направлении best (0 - вперёд = вверх на экране)
        int cx = sw - 10, cy = 11;
        int ax = Mth.sin(best * 64), ay = -Mth.cos(best * 64);
        for (int r = -6; r <= 6; r++) {
            for (int q = -6; q <= 6; q++) {
                fb[(cy + r) * sw + cx + q] = (fb[(cy + r) * sw + cx + q] >> 1) & 0x7F7F7F;
            }
        }
        for (int t = -5; t <= 5; t++) {
            int px = cx + (ax * t >> 16), py = cy + (ay * t >> 16);
            fb[py * sw + px] = 0xFFD040;
            fb[py * sw + px + 1] = 0xFFD040;
        }
        // наконечник: две короткие линии назад-вбок от острия
        int tx = cx + (ax * 5 >> 16), ty = cy + (ay * 5 >> 16);
        for (int t = 1; t <= 3; t++) {
            int lx = tx - ((ax + ay) * t >> 16), ly = ty - ((ay - ax) * t >> 16);
            int rx = tx - ((ax - ay) * t >> 16), ry = ty - ((ay + ax) * t >> 16);
            fb[ly * sw + lx] = 0xFFFFFF;
            fb[ry * sw + rx] = 0xFFFFFF;
        }
    }

    /** Иней по краям, пока игрок озяб: рамка в 4 пикселя (у края - вполовину, дальше - на четверть). */
    void frost(int[] fb) {
        frost(fb, Render.SW, Render.VH);
    }

    void frost(int[] fb, int sw, int h) {
        // верхние 2 и нижние 2 строки: сплошь сильный иней
        for (int y = 0; y < 2; y++) {
            int o = y * sw, o2 = (h - 1 - y) * sw;
            for (int x = 0; x < sw; x++) {
                fb[o + x] = ((fb[o + x] >> 1) & 0x7F7F7F) + 0x647480;
                fb[o2 + x] = ((fb[o2 + x] >> 1) & 0x7F7F7F) + 0x647480;
            }
        }
        // строки 2..3 и h-4..h-3: углы сильные, середина - на четверть
        for (int y = 2; y < 4; y++) {
            int o = y * sw, o2 = (h - 1 - y) * sw;
            for (int x = 0; x < 2; x++) {
                fb[o + x] = ((fb[o + x] >> 1) & 0x7F7F7F) + 0x647480;
                fb[o + sw - 1 - x] = ((fb[o + sw - 1 - x] >> 1) & 0x7F7F7F) + 0x647480;
                fb[o2 + x] = ((fb[o2 + x] >> 1) & 0x7F7F7F) + 0x647480;
                fb[o2 + sw - 1 - x] = ((fb[o2 + sw - 1 - x] >> 1) & 0x7F7F7F) + 0x647480;
            }
            for (int x = 2; x < sw - 2; x++) {
                fb[o + x] = ((fb[o + x] >> 2) & 0x3F3F3F) * 3 + 0x323A40;
                fb[o2 + x] = ((fb[o2 + x] >> 2) & 0x3F3F3F) * 3 + 0x323A40;
            }
        }
        // боковые полосы по 4 пикселя
        for (int y = 4; y < h - 4; y++) {
            int o = y * sw;
            fb[o] = ((fb[o] >> 1) & 0x7F7F7F) + 0x647480;
            fb[o + 1] = ((fb[o + 1] >> 1) & 0x7F7F7F) + 0x647480;
            fb[o + 2] = ((fb[o + 2] >> 2) & 0x3F3F3F) * 3 + 0x323A40;
            fb[o + 3] = ((fb[o + 3] >> 2) & 0x3F3F3F) * 3 + 0x323A40;
            int r = o + sw - 4;
            fb[r] = ((fb[r] >> 2) & 0x3F3F3F) * 3 + 0x323A40;
            fb[r + 1] = ((fb[r + 1] >> 2) & 0x3F3F3F) * 3 + 0x323A40;
            fb[r + 2] = ((fb[r + 2] >> 1) & 0x7F7F7F) + 0x647480;
            fb[r + 3] = ((fb[r + 3] >> 1) & 0x7F7F7F) + 0x647480;
        }
    }

    /** Маска надписи: [0] = ширина, [1] = высота, дальше по строкам 0/1/2. */
    byte[] mask(String s) {
        byte[] m = (byte[]) masks.get(s);
        if (m != null) {
            return m;
        }
        if (font == null) {
            font = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        }
        int w = font.stringWidth(s) + 2, h = font.getHeight() + 2;
        if (w > Render.SW) {
            w = Render.SW;
        }
        Image im = Image.createImage(w, h);
        Graphics g = im.getGraphics();
        g.setColor(0);
        g.fillRect(0, 0, w, h);
        g.setFont(font);
        g.setColor(0xFFFFFF);
        g.drawString(s, 1, 1, Graphics.TOP | Graphics.LEFT);
        int[] px = new int[w * h];
        im.getRGB(px, 0, w, 0, 0, w, h);
        m = new byte[2 + w * h];
        m[0] = (byte) w;
        m[1] = (byte) h;
        for (int i = 0; i < w * h; i++) {
            m[2 + i] = (byte) (((px[i] >> 8) & 255) > 120 ? 1 : 0);
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (m[2 + y * w + x] != 0) {
                    continue;
                }
                boolean near = false;
                for (int dy = -1; dy <= 1 && !near; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx >= 0 && yy >= 0 && xx < w && yy < h && m[2 + yy * w + xx] == 1) {
                            near = true;
                            break;
                        }
                    }
                }
                if (near) {
                    m[2 + y * w + x] = 2;
                }
            }
        }
        if (masks.size() > 10) {
            masks.clear();
        }
        masks.put(s, m);
        return m;
    }

    /** Надпись в кадр: x - центр (center) или левый край, y - верх. */
    void text(int[] fb, String s, int x, int y, boolean center, int color) {
        text(fb, s, x, y, center, color, Render.SW, Render.SH);
    }

    void text(int[] fb, String s, int x, int y, boolean center, int color, int sw, int sh) {
        byte[] m = mask(s);
        int w = m[0] & 255, h = m[1] & 255;
        if (center) {
            x -= w / 2;
        }
        for (int j = 0; j < h; j++) {
            int yy = y + j;
            if (yy < 0 || yy >= sh) {
                continue;
            }
            int o = yy * sw;
            for (int i = 0; i < w; i++) {
                int xx = x + i;
                int k = m[2 + j * w + i];
                if (k != 0 && xx >= 0 && xx < sw) {
                    fb[o + xx] = k == 1 ? color : 0x101010;
                }
            }
        }
    }
}
