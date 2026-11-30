// Интерактивный симулятор Mesh-сети на 128x160 (CLDC 1.1 / JME Javac).
// Показывает Managed Flooding с Seen-кэшем и обход вышедших из строя узлов (и режим AODV/BFS).
// Клавиши: 4/6 или влево/вправо - выбор узла, 5/Fire - вкл/выкл узел,
//          * или 1 - отправить пакет 0->7, # или 3 - режим FLOOD / ROUTE.
import javax.microedition.midlet.*;
import javax.microedition.lcdui.*;

public class MeshSim extends MIDlet implements CommandListener {
    MeshCanvas canvas;
    Command exit = new Command("Выход", Command.EXIT, 1);

    protected void startApp() {
        if (canvas == null) {
            canvas = new MeshCanvas();
            canvas.addCommand(exit);
            canvas.setCommandListener(this);
            new Thread(canvas).start();
        }
        Display.getDisplay(this).setCurrent(canvas);
    }

    protected void pauseApp() { }

    protected void destroyApp(boolean u) {
        if (canvas != null) {
            canvas.running = false;
        }
    }

    public void commandAction(Command c, Displayable d) {
        destroyApp(true);
        notifyDestroyed();
    }
}

class MeshCanvas extends Canvas implements Runnable {
    static final int N = 8;
    // Координаты 8 узлов для экрана 128x160
    static final int[] NX = {16, 44, 44, 76, 70, 76, 102, 112};
    static final int[] NY = {76, 42, 110, 32, 76, 120, 50, 88};
    static final int[][] ADJ = {
        {1, 2},       // 0 (SRC)
        {0, 3, 4},    // 1
        {0, 4, 5},    // 2
        {1, 6},       // 3
        {1, 2, 6, 7}, // 4
        {2, 7},       // 5
        {3, 4, 7},    // 6
        {4, 5, 6}     // 7 (DST)
    };

    volatile boolean running = true;
    boolean[] alive = new boolean[N];
    int[] state = new int[N];      // 0=покой, 1=получил, 2=передаёт, 3=маршрут
    int[] prev = new int[N];
    int[] curWave = new int[N];
    int[] nextWave = new int[N];
    int curCnt, nextCnt;
    int sel = 4;                   // выбранный узел (1..6 можно отключать)
    int ttl = 5, txCount = 0, hops = 0;
    boolean routeMode = false;     // false=FLOOD, true=ROUTE (BFS)
    boolean active = false;
    boolean delivered = false;
    int animTick = 0;
    int txFrom = -1;
    int[] txMask = new int[N];     // ребро-вспышка на текущем шаге

    MeshCanvas() {
        for (int i = 0; i < N; i++) {
            alive[i] = true;
        }
        startPacket();
    }

    synchronized void startPacket() {
        for (int i = 0; i < N; i++) {
            state[i] = 0;
            prev[i] = -1;
            txMask[i] = 0;
        }
        curCnt = 0;
        nextCnt = 0;
        txCount = 0;
        hops = 0;
        ttl = 5;
        delivered = false;
        active = true;
        animTick = 0;
        txFrom = -1;
        state[0] = 2;
        curWave[curCnt++] = 0;
    }

    synchronized void stepSim() {
        if (!active) {
            return;
        }
        animTick++;
        if (animTick < 6) {
            return;
        }
        animTick = 0;
        for (int i = 0; i < N; i++) {
            txMask[i] = 0;
            if (state[i] == 2) {
                state[i] = 1;
            }
        }
        if (curCnt == 0 || ttl <= 0) {
            active = false;
            return;
        }
        nextCnt = 0;
        hops++;
        ttl--;
        for (int c = 0; c < curCnt; c++) {
            int u = curWave[c];
            if (!alive[u]) {
                continue;
            }
            if (u == 7) {
                continue;
            }
            txCount++;
            int[] nb = ADJ[u];
            for (int i = 0; i < nb.length; i++) {
                int v = nb[i];
                if (!alive[v]) {
                    continue;
                }
                txMask[u] |= (1 << v);
                if (state[v] == 0) {
                    state[v] = 2;
                    prev[v] = u;
                    if (v == 7) {
                        delivered = true;
                    } else {
                        nextWave[nextCnt++] = v;
                    }
                }
            }
        }
        // Если включён режим ROUTE и цель достигнута - подсветить кратчайший путь
        if (delivered && routeMode) {
            int p = 7;
            while (p != -1) {
                state[p] = 3;
                p = prev[p];
            }
            active = false;
            return;
        }
        if (delivered && nextCnt == 0) {
            active = false;
            return;
        }
        for (int i = 0; i < nextCnt; i++) {
            curWave[i] = nextWave[i];
        }
        curCnt = nextCnt;
        if (curCnt == 0) {
            active = false;
        }
    }

    protected synchronized void keyPressed(int k) {
        int ga = getGameAction(k);
        if (k == Canvas.KEY_NUM4 || ga == Canvas.LEFT || k == Canvas.KEY_NUM2 || ga == Canvas.UP) {
            sel = (sel == 1) ? 6 : (sel - 1);
        } else if (k == Canvas.KEY_NUM6 || ga == Canvas.RIGHT || k == Canvas.KEY_NUM8 || ga == Canvas.DOWN) {
            sel = (sel == 6) ? 1 : (sel + 1);
        } else if (k == Canvas.KEY_NUM5 || ga == Canvas.FIRE) {
            alive[sel] = !alive[sel];
            startPacket();
        } else if (k == Canvas.KEY_STAR || k == Canvas.KEY_NUM1) {
            startPacket();
        } else if (k == Canvas.KEY_POUND || k == Canvas.KEY_NUM3) {
            routeMode = !routeMode;
            startPacket();
        }
        repaint();
    }

    public void run() {
        while (running) {
            stepSim();
            repaint();
            try {
                Thread.sleep(90);
            } catch (InterruptedException e) {
            }
        }
    }

    protected synchronized void paint(Graphics g) {
        int w = getWidth(), h = getHeight();
        g.setColor(0x0B1320);
        g.fillRect(0, 0, w, h);

        // Заголовок
        g.setColor(0x16263E);
        g.fillRect(0, 0, w, 14);
        g.setColor(0x70E0FF);
        String mode = routeMode ? "ROUTE" : "FLOOD";
        g.drawString(mode + " TX:" + txCount + " H:" + hops, 2, 1, Graphics.TOP | Graphics.LEFT);

        // Связи графа
        for (int u = 0; u < N; u++) {
            int[] nb = ADJ[u];
            for (int i = 0; i < nb.length; i++) {
                int v = nb[i];
                if (v <= u) {
                    continue;
                }
                boolean linkAlive = alive[u] && alive[v];
                boolean onRoute = routeMode && state[u] == 3 && state[v] == 3
                    && (prev[u] == v || prev[v] == u);
                boolean firing = ((txMask[u] & (1 << v)) != 0) || ((txMask[v] & (1 << u)) != 0);
                if (!linkAlive) {
                    g.setColor(0x281820);
                } else if (onRoute) {
                    g.setColor(0xFFD000);
                } else if (firing) {
                    g.setColor(0x40FF90);
                } else {
                    g.setColor(0x2A4468);
                }
                g.drawLine(NX[u], NY[u], NX[v], NY[v]);
            }
        }

        // Узлы
        for (int i = 0; i < N; i++) {
            int x = NX[i], y = NY[i];
            if (!alive[i]) {
                g.setColor(0x702020);
            } else if (state[i] == 3) {
                g.setColor(0xFFD000);
            } else if (state[i] == 2) {
                g.setColor(0x40FF80);
            } else if (state[i] == 1) {
                g.setColor(0x2088CC);
            } else {
                g.setColor(0x3A5070);
            }
            g.fillArc(x - 8, y - 8, 16, 16, 0, 360);
            if (i == sel) {
                g.setColor(0xFFFFFF);
                g.drawArc(x - 10, y - 10, 20, 20, 0, 360);
            }
            if (state[i] == 2 && active) {
                int r = 10 + animTick * 2;
                g.setColor(0x40FF80);
                g.drawArc(x - r, y - r, r * 2, r * 2, 0, 360);
            }
            g.setColor(alive[i] ? 0x081018 : 0xFF8080);
            String lbl = (i == 0) ? "S" : (i == 7 ? "D" : String.valueOf(i));
            g.drawString(lbl, x - 3, y - 5, Graphics.TOP | Graphics.LEFT);
        }

        // Статус внизу
        g.setColor(0x16263E);
        g.fillRect(0, h - 26, w, 26);
        String st;
        if (active) {
            g.setColor(0x80FFB0);
            st = "Волна... Узел " + sel + (alive[sel] ? ":ON" : ":OFF");
        } else if (delivered) {
            g.setColor(0xFFD000);
            st = "ДОСТАВЛЕНО! Уз." + sel + (alive[sel] ? ":ON" : ":OFF");
        } else {
            g.setColor(0xFF6060);
            st = "РАЗРЫВ СЕТИ! Уз." + sel + ":OFF";
        }
        g.drawString(st, 2, h - 25, Graphics.TOP | Graphics.LEFT);
        g.setColor(0xA0B8D0);
        g.drawString("4/6:выб 5:сбой *:шл #:реж", 2, h - 13, Graphics.TOP | Graphics.LEFT);
    }
}
