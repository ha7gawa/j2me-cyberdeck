// Примеры из Справочника: «Алгоритмы 2» (CLDC 1.1 / JME Javac)
// BFS на сетке, Дейкстра на плоских массивах, рюкзак 0/1 и решето Эратосфена.
public class AlgGraph {

    static int bfsGrid(byte[] grid, int w, int h, int sx, int sy, int tx, int ty) {
        int n = w * h;
        int[] dist = new int[n];
        for (int i = 0; i < n; i++) {
            dist[i] = -1;
        }
        int[] q = new int[n];
        int qh = 0, qt = 0;
        int st = sy * w + sx, goal = ty * w + tx;
        dist[st] = 0;
        q[qt++] = st;
        int[] dx = {1, -1, 0, 0};
        int[] dy = {0, 0, 1, -1};
        while (qh < qt) {
            int cur = q[qh++];
            if (cur == goal) {
                return dist[cur];
            }
            int cx = cur % w, cy = cur / w;
            for (int d = 0; d < 4; d++) {
                int nx = cx + dx[d], ny = cy + dy[d];
                if (nx < 0 || nx >= w || ny < 0 || ny >= h) {
                    continue;
                }
                int ni = ny * w + nx;
                if (grid[ni] == 0 && dist[ni] == -1) {
                    dist[ni] = dist[cur] + 1;
                    q[qt++] = ni;
                }
            }
        }
        return -1;
    }

    static void addEdge(int[] head, int[] to, int[] nxt, int[] w, int ec, int u, int v, int wt) {
        to[ec] = v;
        w[ec] = wt;
        nxt[ec] = head[u];
        head[u] = ec;
    }

    static void dijkstra(int n, int[] head, int[] to, int[] nxt, int[] w, int start, int[] dist) {
        final int INF = 0x3fffffff;
        boolean[] vis = new boolean[n];
        for (int i = 0; i < n; i++) {
            dist[i] = INF;
        }
        dist[start] = 0;
        for (int step = 0; step < n; step++) {
            int u = -1;
            for (int i = 0; i < n; i++) {
                if (!vis[i] && (u < 0 || dist[i] < dist[u])) {
                    u = i;
                }
            }
            if (u < 0 || dist[u] == INF) {
                break;
            }
            vis[u] = true;
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e], nd = dist[u] + w[e];
                if (nd < dist[v]) {
                    dist[v] = nd;
                }
            }
        }
    }

    static int knapsack(int[] wt, int[] val, int n, int W) {
        int[] dp = new int[W + 1];
        for (int i = 0; i < n; i++) {
            for (int c = W; c >= wt[i]; c--) {
                int cand = dp[c - wt[i]] + val[i];
                if (cand > dp[c]) {
                    dp[c] = cand;
                }
            }
        }
        return dp[W];
    }

    static boolean[] sieve(int n) {
        boolean[] comp = new boolean[n + 1];
        comp[0] = true;
        comp[1] = true;
        for (int p = 2; p * p <= n; p++) {
            if (!comp[p]) {
                for (int m = p * p; m <= n; m += p) {
                    comp[m] = true;
                }
            }
        }
        return comp;
    }

    public static void main(String[] args) {
        // 1. BFS на лабиринте 5x5 (0=пол, 1=стена)
        byte[] map = {
            0, 1, 0, 0, 0,
            0, 1, 0, 1, 0,
            0, 0, 0, 1, 0,
            1, 1, 0, 1, 0,
            0, 0, 0, 0, 0
        };
        System.out.println("BFS (0,0)->(4,0): " + bfsGrid(map, 5, 5, 0, 0, 4, 0) + " шагов");

        // 2. Дейкстра из трассировки главы: A=0, B=1, C=2, D=3
        int[] head = {-1, -1, -1, -1};
        int[] to = new int[5], nxt = new int[5], w = new int[5];
        addEdge(head, to, nxt, w, 0, 0, 1, 4);
        addEdge(head, to, nxt, w, 1, 0, 2, 1);
        addEdge(head, to, nxt, w, 2, 2, 1, 2);
        addEdge(head, to, nxt, w, 3, 1, 3, 1);
        addEdge(head, to, nxt, w, 4, 2, 3, 5);
        int[] dist = new int[4];
        dijkstra(4, head, to, nxt, w, 0, dist);
        System.out.println("Дейкстра от A: A=" + dist[0] + " B=" + dist[1] + " C=" + dist[2] + " D=" + dist[3]);

        // 3. Рюкзак 0/1 (задача 3 главы: ответ 16)
        int[] wt = {2, 3, 4};
        int[] val = {6, 10, 12};
        System.out.println("Рюкзак W=5: макс цена = " + knapsack(wt, val, 3, 5));

        // 4. Решето Эратосфена до 50
        boolean[] comp = sieve(50);
        int cnt = 0;
        for (int i = 2; i <= 50; i++) {
            if (!comp[i]) {
                cnt++;
            }
        }
        System.out.println("Простых до 50 (решето): " + cnt);
    }
}
