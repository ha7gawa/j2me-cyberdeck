// Визуальный пример из Справочника: «Алгоритмы 2» и «Подземелье»
// Генерация лабиринта (DFS на стеке int[]) + живая волна кратчайшего пути (BFS).
// Клавиша 5 (или центр) — новый лабиринт.
import javax.microedition.midlet.*;
import javax.microedition.lcdui.*;
import java.util.Random;

public class MazeView extends MIDlet implements CommandListener {
    MazeBoard board;
    Command exit = new Command("Выход", Command.EXIT, 1);

    protected void startApp() {
        if (board == null) {
            board = new MazeBoard();
            board.addCommand(exit);
            board.setCommandListener(this);
            new Thread(board).start();
        }
        Display.getDisplay(this).setCurrent(board);
    }

    protected void pauseApp() { }

    protected void destroyApp(boolean u) {
        if (board != null) {
            board.running = false;
        }
    }

    public void commandAction(Command c, Displayable d) {
        destroyApp(true);
        notifyDestroyed();
    }
}

class MazeBoard extends Canvas implements Runnable {
    static final int MW = 15, MH = 17, N = MW * MH;
    volatile boolean running = true;
    byte[] cell = new byte[N];   // 1=стена, 0=пол, 2=посещено BFS, 3=путь
    int[] prev = new int[N];
    int[] q = new int[N];
    int qh, qt, pathLen;
    boolean solved;
    Random rnd = new Random();

    MazeBoard() {
        genMaze();
    }

    synchronized void genMaze() {
        for (int i = 0; i < N; i++) {
            cell[i] = 1;
            prev[i] = -1;
        }
        // Итеративный DFS на стеке int[]
        int[] st = new int[N];
        int top = 0;
        int start = 1 * MW + 1;
        cell[start] = 0;
        st[top++] = start;
        int[] dx = {2, -2, 0, 0};
        int[] dy = {0, 0, 2, -2};
        int[] dirs = new int[4];
        while (top > 0) {
            int cur = st[top - 1];
            int cx = cur % MW, cy = cur / MW;
            int cnt = 0;
            for (int d = 0; d < 4; d++) {
                int nx = cx + dx[d], ny = cy + dy[d];
                if (nx > 0 && nx < MW - 1 && ny > 0 && ny < MH - 1 && cell[ny * MW + nx] == 1) {
                    dirs[cnt++] = d;
                }
            }
            if (cnt == 0) {
                top--;
            } else {
                int d = dirs[(rnd.nextInt() >>> 1) % cnt];
                int nx = cx + dx[d], ny = cy + dy[d];
                cell[(cy + dy[d] / 2) * MW + (cx + dx[d] / 2)] = 0;
                int ni = ny * MW + nx;
                cell[ni] = 0;
                st[top++] = ni;
            }
        }
        // Старт BFS из (1,1) к цели (MW-2, MH-2)
        qh = 0;
        qt = 0;
        solved = false;
        pathLen = 0;
        q[qt++] = start;
        cell[start] = 2;
    }

    synchronized void stepBfs() {
        if (solved || qh >= qt) {
            return;
        }
        int goal = (MH - 2) * MW + (MW - 2);
        int[] dx = {1, -1, 0, 0};
        int[] dy = {0, 0, 1, -1};
        int batch = 3;
        while (batch-- > 0 && qh < qt && !solved) {
            int cur = q[qh++];
            if (cur == goal) {
                solved = true;
                int p = goal;
                while (p != -1) {
                    cell[p] = 3;
                    pathLen++;
                    p = prev[p];
                }
                return;
            }
            int cx = cur % MW, cy = cur / MW;
            for (int d = 0; d < 4; d++) {
                int nx = cx + dx[d], ny = cy + dy[d];
                if (nx >= 0 && nx < MW && ny >= 0 && ny < MH) {
                    int ni = ny * MW + nx;
                    if (cell[ni] == 0) {
                        cell[ni] = 2;
                        prev[ni] = cur;
                        q[qt++] = ni;
                    }
                }
            }
        }
    }

    protected void keyPressed(int k) {
        if (k == Canvas.KEY_NUM5 || getGameAction(k) == Canvas.FIRE) {
            genMaze();
        }
    }

    public void run() {
        while (running) {
            stepBfs();
            repaint();
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
            }
        }
    }

    protected synchronized void paint(Graphics g) {
        int W = getWidth(), H = getHeight();
        g.setColor(0x0D1424);
        g.fillRect(0, 0, W, H);
        int cs = 8;
        int ox = (W - MW * cs) / 2;
        int oy = 14;
        for (int y = 0; y < MH; y++) {
            for (int x = 0; x < MW; x++) {
                int v = cell[y * MW + x];
                if (v == 1) {
                    g.setColor(0x203860);
                } else if (v == 2) {
                    g.setColor(0x186080);
                } else if (v == 3) {
                    g.setColor(0xFFD000);
                } else {
                    g.setColor(0x08101E);
                }
                g.fillRect(ox + x * cs, oy + y * cs, cs - 1, cs - 1);
            }
        }
        g.setColor(0xFFFFFF);
        String msg = solved ? "BFS путь: " + pathLen + " (5:нов)" : "Волна BFS... (5:нов)";
        g.drawString(msg, 2, 1, Graphics.TOP | Graphics.LEFT);
    }
}
