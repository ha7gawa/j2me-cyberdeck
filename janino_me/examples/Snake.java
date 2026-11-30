// Змейка: GameCanvas, игровой цикл в потоке, клавиши, рекорд в RMS.
// Глава справочника «Змейка шаг за шагом». Клавиши: стрелки или 2/4/6/8, 5 - заново.
import java.util.Random;
import javax.microedition.lcdui.*;
import javax.microedition.lcdui.game.GameCanvas;
import javax.microedition.midlet.MIDlet;
import javax.microedition.rms.RecordStore;

public class Snake extends MIDlet implements CommandListener {
    Board board;
    Command exit = new Command("Выход", Command.EXIT, 1);

    protected void startApp() {
        if (board == null) {
            board = new Board();
            board.addCommand(exit);
            board.setCommandListener(this);
            new Thread(board).start();
        }
        Display.getDisplay(this).setCurrent(board);
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean u) {
        board.running = false;
    }

    public void commandAction(Command c, Displayable d) {
        destroyApp(true);
        notifyDestroyed();
    }
}

// Правила игры - без графики, чтобы их можно было проверить отдельно.
class Field {
    static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;
    final int w, h;
    int[] xs, ys;          // тело змеи: кольцевой буфер координат
    int head, len;         // индекс головы в буфере, длина
    int dir = RIGHT;
    int nextDir = RIGHT;
    int foodX, foodY;
    int score;
    boolean dead;
    Random rnd;

    Field(int w, int h, long seed) {
        this.w = w;
        this.h = h;
        xs = new int[w * h];
        ys = new int[w * h];
        rnd = new Random(seed);
        reset();
    }

    void reset() {
        len = 3;
        head = 2;
        for (int i = 0; i < 3; i++) {            // змея из 3 клеток в середине, головой вправо
            xs[i] = w / 2 - 2 + i;
            ys[i] = h / 2;
        }
        dir = RIGHT;
        nextDir = RIGHT;
        score = 0;
        dead = false;
        placeFood();
    }

    // клетка i-я от головы (0 - голова)
    int bodyX(int i) {
        return xs[(head - i + xs.length) % xs.length];
    }

    int bodyY(int i) {
        return ys[(head - i + ys.length) % ys.length];
    }

    boolean occupied(int x, int y) {
        for (int i = 0; i < len; i++) {
            if (bodyX(i) == x && bodyY(i) == y) {
                return true;
            }
        }
        return false;
    }

    void placeFood() {
        do {
            foodX = (rnd.nextInt() >>> 1) % w;
            foodY = (rnd.nextInt() >>> 1) % h;
        } while (occupied(foodX, foodY));
    }

    // поворот назад запрещён: змея не может развернуться в себя
    void turn(int d) {
        if ((d + 2) % 4 != dir) {
            nextDir = d;
        }
    }

    // один шаг игры; возвращает true, если съела еду
    boolean step() {
        if (dead) {
            return false;
        }
        dir = nextDir;
        int x = bodyX(0);
        int y = bodyY(0);
        if (dir == UP) y--;
        if (dir == DOWN) y++;
        if (dir == LEFT) x--;
        if (dir == RIGHT) x++;
        boolean eat = x == foodX && y == foodY;
        // хвост уходит, если не съели: в него можно наступить
        int tailX = bodyX(len - 1);
        int tailY = bodyY(len - 1);
        boolean hitSelf = occupied(x, y) && !(x == tailX && y == tailY && !eat);
        if (x < 0 || y < 0 || x >= w || y >= h || hitSelf) {
            dead = true;
            return false;
        }
        head = (head + 1) % xs.length;
        xs[head] = x;
        ys[head] = y;
        if (eat) {
            len++;
            score += 10;
            if (len < w * h) {
                placeFood();
            }
        }
        return eat;
    }
}

class Board extends GameCanvas implements Runnable {
    static final int CELL = 6;
    volatile boolean running = true;
    Field f;
    int best;

    Board() {
        super(true);
        f = new Field(getWidth() / CELL, (getHeight() - 12) / CELL, System.currentTimeMillis());
        best = loadBest();
    }

    public void run() {
        Graphics g = getGraphics();
        int delay = 200;
        while (running) {
            long t0 = System.currentTimeMillis();
            int k = getKeyStates();
            if ((k & UP_PRESSED) != 0) f.turn(Field.UP);
            if ((k & DOWN_PRESSED) != 0) f.turn(Field.DOWN);
            if ((k & LEFT_PRESSED) != 0) f.turn(Field.LEFT);
            if ((k & RIGHT_PRESSED) != 0) f.turn(Field.RIGHT);
            if (f.dead) {
                if ((k & FIRE_PRESSED) != 0) {
                    f.reset();
                    delay = 200;
                }
            } else if (f.step()) {
                delay = Math.max(60, delay - 5);         // каждая еда ускоряет
            }
            if (f.dead && f.score > best) {
                best = f.score;
                saveBest(best);
            }
            draw(g);
            flushGraphics();
            long dt = System.currentTimeMillis() - t0;
            try {
                Thread.sleep(Math.max(10, delay - dt));
            } catch (InterruptedException e) {
                // дальше
            }
        }
    }

    void draw(Graphics g) {
        int w = getWidth(), h = getHeight();
        g.setColor(0x102010);
        g.fillRect(0, 0, w, h);
        g.setColor(0x305030);
        g.drawRect(0, 0, f.w * CELL - 1, f.h * CELL - 1);
        g.setColor(0xFF4020);
        g.fillArc(f.foodX * CELL, f.foodY * CELL, CELL, CELL, 0, 360);
        for (int i = f.len - 1; i >= 0; i--) {
            g.setColor(i == 0 ? 0xC0FF60 : 0x60C030);
            g.fillRect(f.bodyX(i) * CELL, f.bodyY(i) * CELL, CELL - 1, CELL - 1);
        }
        g.setColor(0xFFFFFF);
        g.drawString("Очки " + f.score + "  рекорд " + best, 1, h - 12, Graphics.TOP | Graphics.LEFT);
        if (f.dead) {
            g.drawString("Конец! 5 - заново", w / 2, h / 2, Graphics.BASELINE | Graphics.HCENTER);
        }
    }

    int loadBest() {
        try {
            RecordStore rs = RecordStore.openRecordStore("snake", true);
            int v = 0;
            if (rs.getNumRecords() > 0) {
                byte[] b = rs.getRecord(1);
                v = ((b[0] & 0xFF) << 8) | (b[1] & 0xFF);
            }
            rs.closeRecordStore();
            return v;
        } catch (Exception e) {
            return 0;
        }
    }

    void saveBest(int v) {
        try {
            RecordStore rs = RecordStore.openRecordStore("snake", true);
            byte[] b = {(byte) (v >> 8), (byte) v};
            if (rs.getNumRecords() == 0) {
                rs.addRecord(b, 0, 2);
            } else {
                rs.setRecord(1, b, 0, 2);
            }
            rs.closeRecordStore();
        } catch (Exception e) {
            // рекорд не сохранился - не страшно
        }
    }
}
