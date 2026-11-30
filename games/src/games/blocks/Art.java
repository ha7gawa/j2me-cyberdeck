package games.blocks;

import javax.microedition.lcdui.Image;

/**
 * Вся графика рисуется кодом при старте: текстуры 8x8 (int[64] RGB) в двух вариантах (второй -
 * другой узор или второй кадр анимации), затенённые копии на 7 уровней света (тени с лёгкой
 * синевой), фон пещеры трёх пластов, значки 16x16 (удвоение пикселей), спрайты из строк-«трафаретов»,
 * дальние горы и холмы для неба. Генератор шума текстур с постоянным зерном - картинка всегда одна.
 */
final class Art {
    /** Множитель яркости по уровню света 0..7 (из 256). */
    static final int[] SHADE = {0, 60, 92, 124, 156, 190, 224, 256};
    /** Пласты фона пещер: у поверхности (земля), камень, жаркий пласт. */
    static final int BANDS = 3;

    /** blk[id][L] - блок при свете L (1..7); для накладных - с прозрачностью. */
    final Image[][] blk = new Image[Blocks.NB][];
    /** Второй вариант блока (узор или кадр анимации); у кого его нет - тот же, что blk. */
    final Image[][] alt = new Image[Blocks.NB][];
    /** Фон пещеры по пластам и уровням света. */
    final Image[][] wall = new Image[BANDS][];
    /** Значки 16x16 и 8x8 для панели, вещей и крафта. */
    final Image[] icon = new Image[Blocks.N];
    final Image[] icon8 = new Image[Blocks.N];
    /** Игрок: [снаряжение: бит 1 каска, бит 2 нагрудник][взгляд 0 вправо / 1 влево][кадр 0..1]. */
    final Image[][][] hero = new Image[4][2][2];
    final Image[] shade = new Image[2];
    /** Ползун: [взгляд][кадр]. */
    final Image[][] crawler = new Image[2][2];
    final Image heart, heartHalf, heartEmpty;
    /** Солнце, луна; значки верхней строки: солнце, луна, глубина, жар, задание. */
    final Image sun, moon, iSun, iMoon, iDepth, iHeat, iQuest;
    /** Основной и тёмный цвет блока (частицы, кромки). */
    final int[] base = new int[Blocks.NB], dark = new int[Blocks.NB];
    /** Кромки: светлая (верх открыт) и тень (низ открыт) по блоку и уровню света. */
    final int[][] rim = new int[Blocks.NB][8], edge = new int[Blocks.NB][8];
    /** Тень у стыка фона пещеры с блоком, по уровню света. */
    final int[] ao = new int[8];
    /** Профили гор (дальние) и холмов (ближние): высота в пикселях на столбец 0..127, по кругу. */
    final int[] far = new int[128], near = new int[128];

    private Rng r;

    Art() {
        for (int b = 1; b < Blocks.NB; b++) {
            int[] px = tex(b, 0);
            int[] px2 = Blocks.ANIM[b] != 0 || b == Blocks.STONE || b == Blocks.DIRT || b == Blocks.GRASS ? tex(b, 1) : null;
            boolean alpha = Blocks.OVERLAY[b] != 0;
            blk[b] = new Image[8];
            alt[b] = px2 == null ? blk[b] : new Image[8];
            for (int l = 1; l <= 7; l++) {
                blk[b][l] = Image.createRGBImage(shaded(px, l), 8, 8, alpha);
                if (px2 != null) {
                    alt[b][l] = Image.createRGBImage(shaded(px2, l), 8, 8, alpha);
                }
            }
            icon8[b] = blk[b][7];
            icon[b] = Image.createRGBImage(dbl(px), 16, 16, alpha);
            int bc = avg(px);
            base[b] = bc;
            dark[b] = mul(bc, 150);
            for (int l = 1; l <= 7; l++) {
                rim[b][l] = mul(light(bc), SHADE[l]) & 0xFFFFFF;
                edge[b][l] = mul(bc, SHADE[l] * 140 >> 8) & 0xFFFFFF;
            }
        }
        for (int k = 0; k < BANDS; k++) {
            int[] wp = tex(-1 - k, 0);
            wall[k] = new Image[8];
            for (int l = 1; l <= 7; l++) {
                wall[k][l] = Image.createRGBImage(shaded(wp, l), 8, 8, false);
            }
        }
        for (int l = 1; l <= 7; l++) {
            ao[l] = mul(0x2A2420, SHADE[l]) & 0xFFFFFF;
        }
        for (int id = Blocks.STICK; id < Blocks.N; id++) {
            int[] px = item(id);
            icon8[id] = Image.createRGBImage(px, 8, 8, true);
            icon[id] = Image.createRGBImage(dbl(px), 16, 16, true);
        }
        for (int g = 0; g < 4; g++) {
            for (int f = 0; f < 2; f++) {
                int[] h = sprite(HERO, f, 8, 14, HERO_PAL);
                gear(h, g);
                hero[g][0][f] = Image.createRGBImage(h, 8, 14, true);
                hero[g][1][f] = Image.createRGBImage(flip(h, 8, 14), 8, 14, true);
            }
        }
        for (int f = 0; f < 2; f++) {
            shade[f] = Image.createRGBImage(sprite(SHADOW, f, 8, 12, SHADOW_PAL), 8, 12, true);
            int[] c = sprite(CRAWLER, f, 8, 7, CRAWLER_PAL);
            crawler[0][f] = Image.createRGBImage(c, 8, 7, true);
            crawler[1][f] = Image.createRGBImage(flip(c, 8, 7), 8, 7, true);
        }
        heart = Image.createRGBImage(sprite(HEART, 0, 7, 6, HEART_PAL), 7, 6, true);
        heartHalf = Image.createRGBImage(sprite(HEART, 1, 7, 6, HEART_PAL), 7, 6, true);
        heartEmpty = Image.createRGBImage(sprite(HEART, 2, 7, 6, HEART_PAL), 7, 6, true);
        sun = Image.createRGBImage(disc(13, 0xFFF0A0, 0xFFC840, 0), 13, 13, true);
        moon = Image.createRGBImage(disc(9, 0xF0F4FF, 0xC8D0E8, 3), 9, 9, true);
        iSun = Image.createRGBImage(sprite(ICONS, 0, 7, 7, ICON_PAL), 7, 7, true);
        iMoon = Image.createRGBImage(sprite(ICONS, 1, 7, 7, ICON_PAL), 7, 7, true);
        iDepth = Image.createRGBImage(sprite(ICONS, 2, 7, 7, ICON_PAL), 7, 7, true);
        iHeat = Image.createRGBImage(sprite(ICONS, 3, 7, 7, ICON_PAL), 7, 7, true);
        iQuest = Image.createRGBImage(sprite(ICONS, 4, 7, 7, ICON_PAL), 7, 7, true);
        profile(far, 16, 30, 12, 4101);
        profile(near, 8, 14, 8, 977);
    }

    // ---------------------------------------------------------------- пиксельные помощники

    static int mul(int c, int s) {
        int a = c & 0xFF000000;
        int rr = ((c >> 16) & 255) * s >> 8;
        int gg = ((c >> 8) & 255) * s >> 8;
        int bb = (c & 255) * s >> 8;
        return a | rr << 16 | gg << 8 | bb;
    }

    /** Осветлить цвет на ~40%. */
    static int light(int c) {
        int rr = (c >> 16) & 255;
        int gg = (c >> 8) & 255;
        int bb = c & 255;
        rr += (255 - rr) * 100 >> 8;
        gg += (255 - gg) * 100 >> 8;
        bb += (255 - bb) * 100 >> 8;
        return rr << 16 | gg << 8 | bb;
    }

    /** Смесь цветов a и b, f из 256. */
    static int lerp(int a, int b, int f) {
        int rr = ((a >> 16) & 255) + ((((b >> 16) & 255) - ((a >> 16) & 255)) * f >> 8);
        int gg = ((a >> 8) & 255) + ((((b >> 8) & 255) - ((a >> 8) & 255)) * f >> 8);
        int bb = (a & 255) + (((b & 255) - (a & 255)) * f >> 8);
        return rr << 16 | gg << 8 | bb;
    }

    /** Затенение на уровень l: темнее - и чуть синее (холодная тень, тёплый свет факелов). */
    static int[] shaded(int[] px, int l) {
        int[] o = new int[px.length];
        int s = SHADE[l];
        int cb = (256 - s) * 20 >> 8;
        int cg = (256 - s) * 6 >> 8;
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            if ((c >>> 24) == 0) {
                continue;
            }
            int rr = ((c >> 16) & 255) * s >> 8;
            int gg = (((c >> 8) & 255) * s >> 8) + cg;
            int bb = ((c & 255) * s >> 8) + cb;
            o[i] = (c & 0xFF000000) | rr << 16 | gg << 8 | (bb > 255 ? 255 : bb);
        }
        return o;
    }

    static int avg(int[] px) {
        int rr = 0, gg = 0, bb = 0, n = 0;
        for (int i = 0; i < px.length; i++) {
            if ((px[i] >>> 24) != 0) {
                rr += (px[i] >> 16) & 255;
                gg += (px[i] >> 8) & 255;
                bb += px[i] & 255;
                n++;
            }
        }
        return n == 0 ? 0x808080 : (rr / n) << 16 | (gg / n) << 8 | bb / n;
    }

    static int[] dbl(int[] px) {
        int[] o = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                o[y * 16 + x] = px[(y >> 1) * 8 + (x >> 1)];
            }
        }
        return o;
    }

    static int[] flip(int[] px, int w, int h) {
        int[] o = new int[px.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                o[y * w + x] = px[y * w + w - 1 - x];
            }
        }
        return o;
    }

    /** Круг диаметра d с ореолом; cut > 0 - серп (вырезан круг, сдвинутый на cut). */
    static int[] disc(int d, int c0, int c1, int cut) {
        int[] p = new int[d * d];
        int rr = d * d / 4;
        int core = (d - 4) * (d - 4) / 4;
        for (int y = 0; y < d; y++) {
            for (int x = 0; x < d; x++) {
                int dx = 2 * x - d + 1, dy = 2 * y - d + 1;
                int q = (dx * dx + dy * dy) / 4;
                if (cut > 0) {
                    int ex = dx + 2 * cut, ey = dy - cut;
                    if (q <= rr && (ex * ex + ey * ey) / 4 > rr * 2 / 3) {
                        p[y * d + x] = 0xFF000000 | (q < core ? c0 : c1);
                    }
                } else if (q <= core) {
                    p[y * d + x] = 0xFF000000 | c0;
                } else if (q <= rr) {
                    p[y * d + x] = ((x + y) & 1) == 0 ? 0xFF000000 | c1 : 0;
                }
            }
        }
        return p;
    }

    /** Цвет с небольшим случайным разбросом яркости. */
    private int jit(int c, int d) {
        return mul(c, 256 - d + r.next(2 * d + 1)) | 0xFF000000;
    }

    private void fill(int[] p, int c, int d) {
        for (int i = 0; i < 64; i++) {
            p[i] = jit(c, d);
        }
    }

    /** n крапинок цвета c. */
    private void specks(int[] p, int c, int n) {
        for (int i = 0; i < n; i++) {
            p[r.next(64)] = c | 0xFF000000;
        }
    }

    private static void px(int[] p, int x, int y, int c) {
        p[(y & 7) * 8 + (x & 7)] = c | 0xFF000000;
    }

    private static void hline(int[] p, int y, int x0, int x1, int c) {
        for (int x = x0; x <= x1; x++) {
            px(p, x, y, c);
        }
    }

    private static void vline(int[] p, int x, int y0, int y1, int c) {
        for (int y = y0; y <= y1; y++) {
            px(p, x, y, c);
        }
    }

    /** Камешки: n пятнышек 2x1..2x2, светлый верх и тёмный низ - объём. */
    private void pebbles(int[] p, int hi, int lo, int n) {
        for (int i = 0; i < n; i++) {
            int x = r.next(7);
            int y = r.next(7);
            px(p, x, y, hi);
            px(p, x + 1, y, hi);
            px(p, x, y + 1, lo);
            px(p, x + 1, y + 1, lo);
        }
    }

    /** Комочки руды: n пятен с тёмной каймой снизу-справа и бликом. */
    private void ore(int[] p, int c, int hi, int n) {
        for (int i = 0; i < n; i++) {
            int x = 1 + r.next(5);
            int y = 1 + r.next(5);
            int d = mul(c, 150);
            px(p, x + 2, y + 1, d);
            px(p, x + 1, y + 2, d);
            px(p, x + 2, y + 2, mul(c, 110));
            px(p, x, y, c);
            px(p, x + 1, y, c);
            px(p, x, y + 1, c);
            px(p, x + 1, y + 1, c);
            px(p, x, y, hi);
        }
    }

    /** Рамка с объёмом: светлый верх-лево, тёмный низ-право. */
    private static void bevel(int[] p, int hi, int lo) {
        hline(p, 0, 0, 7, hi);
        vline(p, 0, 0, 7, hi);
        hline(p, 7, 0, 7, lo);
        vline(p, 7, 1, 7, lo);
    }

    // ---------------------------------------------------------------- текстуры блоков

    /** Текстура 8x8 блока b (-1..-3 - фон пещеры по пластам), v - вариант (второй кадр). */
    int[] tex(int b, int v) {
        r = new Rng(1000 + b * 77 + v * 5003);
        int[] p = new int[64];
        switch (b) {
            case -1:
                fill(p, 0x5A4638, 14);
                specks(p, 0x44342A, 10);
                pebbles(p, 0x6E5A4A, 0x3A2C22, 2);
                break;
            case -2:
                fill(p, 0x4E4E58, 10);
                hline(p, 3, 0, 7, 0x3A3A44);
                hline(p, 7, 0, 7, 0x3A3A44);
                vline(p, 2, 0, 2, 0x3A3A44);
                vline(p, 6, 4, 6, 0x3A3A44);
                hline(p, 0, 0, 1, 0x60606C);
                hline(p, 4, 3, 5, 0x60606C);
                specks(p, 0x42424C, 6);
                break;
            case -3:
                fill(p, 0x4A2C26, 14);
                specks(p, 0x34201C, 10);
                px(p, 1, 2, 0x8A3A1C);
                px(p, 2, 3, 0xA04A20);
                px(p, 5, 5, 0x8A3A1C);
                px(p, 6, 6, 0x7A3218);
                break;
            case Blocks.GRASS:
                dirt(p);
                hline(p, 0, 0, 7, 0x6CC848);
                for (int x = 0; x < 8; x++) {
                    px(p, x, 1, ((x + v) & 1) == 0 ? 0x4CA22F : 0x58B238);
                    if (r.next(3) == 0) {
                        px(p, x, 2, 0x3E8A28);
                        if (r.next(2) == 0) {
                            px(p, x, 3, 0x347A22);
                        }
                    }
                }
                px(p, 2 + v, 0, 0x9CE070);
                px(p, 6 - v, 0, 0x9CE070);
                break;
            case Blocks.DIRT:
                dirt(p);
                break;
            case Blocks.STONE:
                stone(p);
                break;
            case Blocks.SAND:
                fill(p, 0xE2CE8A, 8);
                hline(p, 2, 1, 4, 0xF0E0A8);
                hline(p, 5, 3, 7, 0xF0E0A8);
                hline(p, 3, 0, 2, 0xCDB474);
                hline(p, 6, 4, 6, 0xCDB474);
                specks(p, 0xBCA060, 4);
                break;
            case Blocks.CLAY:
                fill(p, 0x98A2B2, 6);
                hline(p, 2, 0, 7, 0xAEB8C6);
                hline(p, 5, 0, 7, 0xAEB8C6);
                hline(p, 3, 0, 7, 0x8892A2);
                hline(p, 6, 0, 7, 0x8892A2);
                specks(p, 0x7E8898, 4);
                break;
            case Blocks.LOG:
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        int c = (x == 0 || x == 7) ? 0x4A2E1A : (x == 2 || x == 5) ? 0x5E3E22 : 0x7A5230;
                        p[y * 8 + x] = jit(c, 12);
                    }
                }
                px(p, 3, 2, 0x4E321C);
                px(p, 4, 5, 0x4E321C);
                px(p, 4, 1, 0x96683C);
                px(p, 3, 6, 0x96683C);
                break;
            case Blocks.LEAVES:
                fill(p, 0x37822A, 14);
                pebbles(p, 0x5CB044, 0x2A6A1E, 4);
                specks(p, 0x1C5014, 6);
                specks(p, 0x7CCC5A, 3);
                break;
            case Blocks.PLANKS:
                fill(p, 0xC08A4E, 8);
                hline(p, 3, 0, 7, 0x8A5E30);
                hline(p, 7, 0, 7, 0x8A5E30);
                hline(p, 0, 0, 7, 0xD8A468);
                hline(p, 4, 0, 7, 0xD8A468);
                vline(p, 2, 0, 2, 0x8A5E30);
                vline(p, 6, 4, 6, 0x8A5E30);
                px(p, 4, 1, 0x6A4422);
                px(p, 1, 5, 0x6A4422);
                break;
            case Blocks.COAL:
                stone(p);
                ore(p, 0x22222A, 0x6A6A78, 3);
                break;
            case Blocks.COPPER:
                stone(p);
                ore(p, 0xD87A38, 0xFFC090, 3);
                px(p, 1, 6, 0x4CC0A0);
                px(p, 6, 2, 0x4CC0A0);
                break;
            case Blocks.IRON:
                stone(p);
                ore(p, 0xC89A80, 0xF8E0D0, 3);
                break;
            case Blocks.CRYSTAL:
                stone(p);
                gem(p, 2, 1, 0xC040E8, 0xA0F8FF);
                gem(p, 5, 4, 0xC040E8, 0xFFFFFF);
                break;
            case Blocks.EMBER:
                // тёмный базальт с жаркими прожилками; во втором кадре накал переходит
                fill(p, 0x3A2420, 12);
                stamp(p, EMBER_PAT, v == 0 ? EMBER_PAL0 : EMBER_PAL1);
                break;
            case Blocks.BEDROCK:
                fill(p, 0x34343C, 24);
                for (int i = 0; i < 8; i++) {
                    px(p, i, (i * 3) & 7, 0x18181C);
                    px(p, i, (i * 3 + 4) & 7, 0x50505C);
                }
                break;
            case Blocks.TORCH:
                vline(p, 3, 3, 7, 0x8A5A2A);
                vline(p, 4, 3, 7, 0x6A4220);
                px(p, 3, 2, 0xFFE070);
                px(p, 4, 2, 0xFFFFC0);
                if (v == 0) {
                    px(p, 3, 1, 0xFF9020);
                    px(p, 4, 1, 0xFFD040);
                    px(p, 4, 0, 0xFF7010);
                } else {
                    px(p, 4, 1, 0xFF9020);
                    px(p, 3, 1, 0xFFD040);
                    px(p, 3, 0, 0xFF7010);
                    px(p, 5, 2, 0xFF9020);
                }
                break;
            case Blocks.LADDER:
                vline(p, 1, 0, 7, 0x8E6034);
                vline(p, 6, 0, 7, 0x8E6034);
                hline(p, 1, 2, 5, 0xC08A4E);
                hline(p, 4, 2, 5, 0xC08A4E);
                hline(p, 7, 2, 5, 0xC08A4E);
                hline(p, 2, 2, 5, 0x6A4422);
                hline(p, 5, 2, 5, 0x6A4422);
                break;
            case Blocks.FURNACE:
                stone(p);
                bevel(p, 0xA8A8B0, 0x4A4A52);
                hline(p, 3, 1, 6, 0x5A5A60);
                hline(p, 4, 2, 5, 0x181818);
                hline(p, 5, 2, 5, 0x181818);
                hline(p, 6, 2, 5, 0x181818);
                px(p, 2 + v, 5, 0xF08020);
                px(p, 3, 6, 0xFFC040);
                px(p, 4 - v, 6, 0xF08020);
                px(p, 5 - v, 5, 0xE06010);
                px(p, 4, 5, v == 0 ? 0xFFE080 : 0xFF9030);
                break;
            case Blocks.GLASS:
                hline(p, 0, 0, 7, 0xC8F0FF);
                hline(p, 7, 0, 7, 0x8AC0DC);
                vline(p, 0, 0, 7, 0xC8F0FF);
                vline(p, 7, 0, 7, 0x8AC0DC);
                px(p, 2, 2, 0xFFFFFF);
                px(p, 3, 3, 0xE8FAFF);
                px(p, 5, 2, 0xE8FAFF);
                px(p, 4, 5, 0xE8FAFF);
                break;
            case Blocks.BRICK:
                fill(p, 0xA84432, 10);
                hline(p, 3, 0, 7, 0xD8CCB8);
                hline(p, 7, 0, 7, 0xD8CCB8);
                vline(p, 3, 0, 2, 0xD8CCB8);
                vline(p, 7, 4, 6, 0xD8CCB8);
                hline(p, 0, 0, 2, 0xC8604A);
                hline(p, 0, 4, 6, 0xC8604A);
                hline(p, 4, 0, 6, 0xC8604A);
                hline(p, 2, 0, 2, 0x7E3024);
                hline(p, 6, 0, 6, 0x7E3024);
                break;
            case Blocks.GLOW:
                fill(p, 0xF0D468, 10);
                bevel(p, 0xFFF4C0, 0xC09A40);
                px(p, 3, 3, 0xFFFFF0);
                px(p, 4, 4, 0xFFFFF0);
                px(p, 3, 4, 0xFFF0B0);
                px(p, 4, 3, 0xFFF0B0);
                break;
            case Blocks.LANTERN:
                hline(p, 0, 3, 4, 0x3A2A1A);
                hline(p, 1, 2, 5, 0x6A4A2A);
                for (int y = 2; y <= 5; y++) {
                    px(p, 1, y, 0x6A4A2A);
                    px(p, 6, y, 0x6A4A2A);
                    hline(p, y, 2, 5, y == 3 || y == 4 ? (v == 0 ? 0xFFF4B0 : 0xFFE890) : 0xFFD860);
                }
                hline(p, 6, 1, 6, 0x6A4A2A);
                break;
            case Blocks.MOSS:
                // нити светомха свисают со свода; второй кадр - светятся другие кончики
                for (int x = 0; x < 8; x++) {
                    int len = MOSS_LEN[x];
                    if (len == 0) {
                        continue;
                    }
                    for (int y = 0; y < len; y++) {
                        px(p, x, y, y == 0 ? 0x1E6A50 : 0x2E9070);
                    }
                    px(p, x, len, ((x + v) % 3) == 0 ? 0xD0FFF0 : 0x6CE8B8);
                }
                break;
            case Blocks.BEACON:
                hline(p, 7, 0, 7, 0x505A64);
                hline(p, 6, 1, 6, 0x8A96A2);
                hline(p, 5, 2, 5, 0x6A7682);
                vline(p, 2, 2, 4, 0x8A96A2);
                vline(p, 5, 2, 4, 0x6A7682);
                hline(p, 1, 2, 5, 0x8A96A2);
                hline(p, 2, 3, 4, v == 0 ? 0xA0F8FF : 0xFFFFFF);
                hline(p, 3, 3, 4, v == 0 ? 0xFFFFFF : 0xA0F8FF);
                hline(p, 4, 3, 4, 0x70D8F0);
                px(p, 3, 0, 0xC8FFFF);
                px(p, 4, 0, 0xC8FFFF);
                break;
            default:
                fill(p, 0xFF00FF, 0);
        }
        return p;
    }

    static final String EMBER_PAT = "..r....." + ".roo..r." + "..oyo.o." + "...oWo.." + "..r.oyr." + ".ro..or." + "ryo...r." + ".r......";
    static final String EMBER_PAL0 = "r7A2A18oE06018yFFB030WFFF0A0";
    static final String EMBER_PAL1 = "r8A3018oFF9030yFFE070WFFFFD0";

    /** Наложить трафарет 8x8 поверх текстуры ('.' - не трогать). */
    private static void stamp(int[] p, String pat, String pal) {
        int[] q = sprite(new String[] {pat}, 0, 8, 8, pal);
        for (int i = 0; i < 64; i++) {
            if (q[i] != 0) {
                p[i] = q[i];
            }
        }
    }

    /** Длины нитей светомха по столбцам (0 - нет нити). */
    private static final int[] MOSS_LEN = {2, 0, 5, 3, 0, 6, 1, 3};

    private void dirt(int[] p) {
        fill(p, 0x86582F, 12);
        specks(p, 0x64401F, 8);
        pebbles(p, 0xA48060, 0x584030, 1);
        specks(p, 0x9E6C3E, 4);
    }

    private void stone(int[] p) {
        fill(p, 0x8A8A92, 8);
        pebbles(p, 0xA4A4AE, 0x6A6A74, 2);
        specks(p, 0x707078, 5);
        int x = r.next(6);
        px(p, x, 4, 0x606068);
        px(p, x + 1, 5, 0x606068);
        px(p, x + 2, 5, 0x606068);
    }

    /** Кристалл-ромбик с центром (x, y). */
    private static void gem(int[] p, int x, int y, int c, int hi) {
        px(p, x, y - 1, hi);
        px(p, x - 1, y, c);
        px(p, x, y, hi);
        px(p, x + 1, y, c);
        px(p, x, y + 1, mul(c, 160));
        px(p, x + 1, y + 1, mul(c, 120));
    }

    // ---------------------------------------------------------------- предметы и спрайты

    static final String[] ITEM = {
        // палка
        "........" + "......w." + ".....w.." + "....w..." + "...w...." + "..w....." + ".w......" + "........",
        // уголь
        "........" + "..kkk..." + ".kgkkk.." + ".kkkkgk." + ".kkgkkk." + "..kkkk.." + "...kk..." + "........",
        // самоцвет
        "........" + "..cmmm.." + ".cmmmmm." + "mmmmmmmm" + ".mmmmmm." + "..mmmm.." + "...mm..." + "........",
        // железный слиток
        "........" + "........" + "..hhhh.." + ".hiiiih." + "iiiiiiii" + "dddddddd" + "........" + "........",
        // медный слиток
        "........" + "........" + "..hhhh.." + ".hiiiih." + "iiiiiiii" + "dddddddd" + "........" + "........",
        // кирки (головка H цвета ступени, рукоять s)
        "..HHH..." + "....HH.." + "....sHH." + "...s..H." + "..s...H." + ".s......" + "s......." + "........",
        "..HHH..." + "....HH.." + "....sHH." + "...s..H." + "..s...H." + ".s......" + "s......." + "........",
        "..HHH..." + "....HH.." + "....sHH." + "...s..H." + "..s...H." + ".s......" + "s......." + "........",
        // бур
        "......mc" + ".....mmm" + "....mmm." + "...Imm.." + "..III..." + ".sSI...." + "sS......" + "s.......",
        // жар-камень
        "........" + "...ee..." + "..eyye.." + ".eyYYye." + ".eyYYye." + "..eyye.." + "...ee..." + "........",
        // шахтёрская каска с фонариком
        "........" + "..aaaa.." + ".aaaaaL." + ".aAaaaLL" + "aaaaaaa." + "bbbbbbbb" + "........" + "........",
        // нагрудник
        "........" + ".II..II." + ".IIIIII." + "IIJIIJII" + ".IIIIII." + ".IJIIJI." + ".IIIIII." + "........",
        // огнеупорный плащ
        "........" + "..rrrr.." + ".rRRRRr." + ".rRRRRr." + "rRRRRRRr" + "rRRRRRRr" + "rrRrrRrr" + "........",
    };

    int[] item(int id) {
        int k = id - Blocks.STICK;
        String s = ITEM[k];
        int head = id == Blocks.PICK_WOOD ? 0xC08A4E : id == Blocks.PICK_STONE ? 0x9A9AA2 : 0xE4E4EE;
        int bar = id == Blocks.COPPER_BAR ? 0xE08A48 : 0xC8C8D2;
        int[] p = new int[64];
        for (int i = 0; i < 64; i++) {
            int c;
            switch (s.charAt(i)) {
                case 'w': c = 0xA87440; break;
                case 's': c = 0x8A5A2A; break;
                case 'S': c = 0x6A4220; break;
                case 'k': c = 0x26262C; break;
                case 'g': c = 0x6A6A78; break;
                case 'm': c = 0xD050F0; break;
                case 'c': c = 0x9CF8FF; break;
                case 'H': c = head; break;
                case 'I': c = 0xB0B0BC; break;
                case 'J': c = 0x70707C; break;
                case 'h': c = light(bar); break;
                case 'i': c = bar; break;
                case 'd': c = mul(bar, 160); break;
                case 'e': c = 0xB83A18; break;
                case 'y': c = 0xF08A20; break;
                case 'Y': c = 0xFFE890; break;
                case 'a': c = 0xE8B830; break;
                case 'A': c = 0xFFE890; break;
                case 'b': c = 0x8A6A20; break;
                case 'L': c = 0xFFFFC0; break;
                case 'r': c = 0x8A2A1C; break;
                case 'R': c = 0xC8462A; break;
                default: c = -1;
            }
            p[i] = c == -1 ? 0 : (c | 0xFF000000);
        }
        return p;
    }

    /** Игрок 8x14, смотрит вправо; два кадра ног. */
    static final String[] HERO = {
        "..hhhh.." + ".hhhhhh." + ".hhssks." + ".hsssss." + "..ssss.." + "..cccc.." + ".cccccc."
            + ".cdcccs." + ".cdcccc." + "..yyyy.." + "..pppp.." + "..p..p.." + "..p..p.." + ".bb..bb.",
        "..hhhh.." + ".hhhhhh." + ".hhssks." + ".hsssss." + "..ssss.." + "..cccc.." + ".cccccc."
            + ".cdcccs." + ".cdcccc." + "..yyyy.." + "..pppp.." + ".pp..p.." + ".p...pp." + "bb....bb",
    };
    static final String HERO_PAL = "h3A2416sF0C090k202020c2E80C0d1E5A8AyC8A040p4A3E34b2A1E16";

    /** Снаряжение на спрайте: каска (жёлтая, с фонариком спереди), нагрудник (сталь). */
    static void gear(int[] h, int g) {
        if ((g & 1) != 0) {
            for (int i = 0; i < 16; i++) {
                if (h[i] != 0) {
                    h[i] = 0xFFE8B830;
                }
            }
            h[1 * 8 + 1] = 0xFFFFE890;
            h[1 * 8 + 6] = 0xFFFFFFC0;
            h[1 * 8 + 7] = 0xFFFFF4A0;
        }
        if ((g & 2) != 0) {
            for (int i = 5 * 8; i < 9 * 8; i++) {
                if (h[i] == 0xFF2E80C0) {
                    h[i] = 0xFFB0B4C0;
                } else if (h[i] == 0xFF1E5A8A) {
                    h[i] = 0xFF70747E;
                }
            }
        }
    }

    /** Тень 8x12: тёмный сгусток с жёлтыми глазами; два кадра «колыхания». */
    static final String[] SHADOW = {
        "...mm..." + "..mmmm.." + ".mmmmmm." + ".mYmmYm." + ".mmmmmm." + "mmMmmMmm" + "mmmmmmmm"
            + ".mmmmmm." + ".mMmmMm." + "mm.mm.mm" + "m..mm..m" + "........",
        "...mm..." + "..mmmm.." + ".mmmmmm." + ".mYmmYm." + ".mmmmmm." + "mmMmmMmm" + "mmmmmmmm"
            + ".mmmmmm." + ".mMmmMm." + ".mm.mm.m" + "..m..m.." + "........",
    };
    static final String SHADOW_PAL = "m4A2C68M2E1A44YFFE040";

    /** Ползун 8x7: бледная многоножка с красными глазами; два кадра лапок. */
    static final String[] CRAWLER = {
        "........" + "..oooo.." + ".oOOOOoR" + "oOOoOOOo" + "oooooooo" + ".l.l.l.l" + "l.l.l.l.",
        "........" + "..oooo.." + ".oOOOOoR" + "oOOoOOOo" + "oooooooo" + "l.l.l.l." + ".l.l.l.l",
    };
    static final String CRAWLER_PAL = "oA898A8OC8C0C8RFF3A30l6A5E6A";

    static final String[] HEART = {
        ".RR.RR." + "RWRRRRR" + "RRRRRRR" + ".RRRRR." + "..RRR.." + "...R...",
        ".RR.DD." + "RWRRDDD" + "RRRRDDD" + ".RRRDD." + "..RRD.." + "...R...",
        ".DD.DD." + "DDDDDDD" + "DDDDDDD" + ".DDDDD." + "..DDD.." + "...D...",
    };
    static final String HEART_PAL = "RE83040D4A2A2EWFFB0A0";

    /** Значки 7x7: солнце, луна, глубина (кирка вниз), жар (огонь), задание (флажок). */
    static final String[] ICONS = {
        "...y..." + ".y.y.y." + "..yYy.." + "yyYYYyy" + "..yYy.." + ".y.y.y." + "...y...",
        "..mmm.." + ".mm...." + "mm....." + "mm....." + "mm....." + ".mm...." + "..mmm..",
        "...w..." + "...w..." + "...w..." + "wwwwwww" + ".wwwww." + "..www.." + "...w...",
        "...r..." + "..rr..." + "..ror.." + ".roor.." + ".roOor." + "rroOorr" + ".rrrrr.",
        ".f....." + ".fFFFF." + ".fFFFF." + ".fFF..." + ".f....." + ".f....." + "fff....",
    };
    static final String ICON_PAL = "yFFD040YFFF8C0mE0E4F0wE8ECF0rE04818oFFA030OFFF080F60D070fC8A070";

    /** Трафарет → пиксели. Палитра - строка «буква + 6 hex-цифр». */
    static int[] sprite(String[] frames, int f, int w, int h, String pal) {
        String s = frames[f];
        int[] p = new int[w * h];
        for (int i = 0; i < w * h; i++) {
            char ch = s.charAt(i);
            if (ch == '.') {
                continue;
            }
            int k = 0;
            while (k < pal.length() && pal.charAt(k) != ch) {
                k += 7;
            }
            if (k >= pal.length()) {
                continue;
            }
            p[i] = 0xFF000000 | Integer.parseInt(pal.substring(k + 1, k + 7), 16);
        }
        return p;
    }

    /** Профиль хребта по кругу из 128 столбцов: узлы через step, высота base..base+amp. */
    static void profile(int[] h, int step, int amp, int base, int seed) {
        int n = h.length / step;
        for (int x = 0; x < h.length; x++) {
            int i = x / step;
            int t = Noise.smooth((x - i * step) * 256 / step);
            int a = Noise.v(i % n, 0, seed);
            int b = Noise.v((i + 1) % n, 0, seed);
            int fine = Noise.v(x, 1, seed) & 3;
            h[x] = base + ((a + ((b - a) * t >> 8)) * amp >> 8) + (fine == 0 ? 1 : 0);
        }
    }
}
