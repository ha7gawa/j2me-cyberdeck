// Mesh-сети и P2P: Managed Flooding, Kademlia XOR DHT, ReplayWindow и DTN Gossip.
// Запускается в JME Javac (CLDC 1.1 / JME VM) без зависимостей и float.
public class MeshDht {

    // --- 1. Кольцевой Seen-кэш для Managed Flooding ---
    static class SeenCache {
        int[] ids;
        int pos;

        SeenCache(int size) {
            ids = new int[size];
            for (int i = 0; i < size; i++) {
                ids[i] = -1;
            }
        }

        boolean checkAndMark(int key) {
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] == key) {
                    return true;
                }
            }
            ids[pos] = key;
            pos = (pos + 1) % ids.length;
            return false;
        }
    }

    // --- 2. Окно защиты от повторов (32-битная маска, как в WireGuard/Mesh) ---
    static class ReplayWindow {
        int maxSeq = -1;
        int mask = 0;

        boolean accept(int seq) {
            if (seq < 0) {
                return false;
            }
            if (seq > maxSeq) {
                int shift = seq - maxSeq;
                mask = (shift >= 32) ? 1 : ((mask << shift) | 1);
                maxSeq = seq;
                return true;
            }
            int d = maxSeq - seq;
            if (d >= 32) {
                return false;
            }
            int bit = 1 << d;
            if ((mask & bit) != 0) {
                return false;
            }
            mask |= bit;
            return true;
        }
    }

    // --- 3. DTN Store-and-Forward: хранилище бандлов узла ---
    static class DtnNode {
        String name;
        int[] bId = new int[8];
        int[] bTtl = new int[8];
        String[] bMsg = new String[8];
        int cnt;

        DtnNode(String name) {
            this.name = name;
        }

        boolean has(int id) {
            for (int i = 0; i < cnt; i++) {
                if (bId[i] == id) {
                    return true;
                }
            }
            return false;
        }

        void put(int id, int ttl, String msg) {
            if (has(id) || ttl <= 0 || cnt >= bId.length) {
                return;
            }
            bId[cnt] = id;
            bTtl[cnt] = ttl;
            bMsg[cnt] = msg;
            cnt++;
        }

        // Anti-Entropy синхронизация при встрече двух узлов
        int syncWith(DtnNode peer) {
            int sent = 0;
            for (int i = 0; i < cnt; i++) {
                if (!peer.has(bId[i]) && bTtl[i] > 1) {
                    peer.put(bId[i], bTtl[i] - 1, bMsg[i]);
                    sent++;
                }
            }
            return sent;
        }
    }

    // --- 4. Симуляция Managed Flooding на графе из 8 узлов ---
    static void demoFlood(int downNode) {
        int[][] adj = {
            {1, 2},       // 0
            {0, 3, 4},    // 1
            {0, 4, 5},    // 2
            {1, 6},       // 3
            {1, 2, 6, 7}, // 4
            {2, 7},       // 5
            {3, 4, 7},    // 6
            {4, 5, 6}     // 7
        };
        int n = adj.length;
        SeenCache[] seen = new SeenCache[n];
        for (int i = 0; i < n; i++) {
            seen[i] = new SeenCache(8);
        }
        int[] qNode = new int[32];
        int[] qTtl = new int[32];
        int[] qHop = new int[32];
        int qh = 0, qt = 0, tx = 0, deliveredHop = -1;

        int pktKey = 0x0042;
        seen[0].checkAndMark(pktKey);
        qNode[qt] = 0;
        qTtl[qt] = 4;
        qHop[qt] = 0;
        qt++;

        while (qh < qt) {
            int u = qNode[qh];
            int ttl = qTtl[qh];
            int hop = qHop[qh];
            qh++;
            if (u == downNode) {
                continue;
            }
            if (u == 7) {
                if (deliveredHop < 0) {
                    deliveredHop = hop;
                }
                continue;
            }
            if (ttl <= 0) {
                continue;
            }
            tx++;
            int[] nb = adj[u];
            for (int i = 0; i < nb.length; i++) {
                int v = nb[i];
                if (v == downNode) {
                    continue;
                }
                if (!seen[v].checkAndMark(pktKey)) {
                    qNode[qt] = v;
                    qTtl[qt] = ttl - 1;
                    qHop[qt] = hop + 1;
                    qt++;
                }
            }
        }
        System.out.println("Flood (выключен " + downNode + "): дост=" + (deliveredHop >= 0)
            + " хопов=" + deliveredHop + " передач=" + tx);
    }

    // --- 5. Kademlia XOR-метрика и поиск ближайшего узла ---
    static String hex4(int v) {
        String h = "0123456789ABCDEF";
        return "" + h.charAt((v >> 12) & 15) + h.charAt((v >> 8) & 15)
            + h.charAt((v >> 4) & 15) + h.charAt(v & 15);
    }

    static void demoKademlia() {
        int[] peers = {0x1A04, 0x1A70, 0x2F11, 0x5C08, 0xA419, 0xE102, 0xE710, 0xE712};
        int target = 0xE712;
        int cur = 0x1A04;
        System.out.println("Kademlia поиск " + hex4(cur) + " -> " + hex4(target) + ":");
        for (int step = 1; step <= 4; step++) {
            int best = cur;
            int bestDist = cur ^ target;
            for (int i = 0; i < peers.length; i++) {
                int d = peers[i] ^ target;
                // Имитируем сужение префикса (минимум 1 шаг за итерацию)
                if (d < bestDist && (step > 1 || (peers[i] & 0xF000) == 0xE000)) {
                    if (step == 1 && peers[i] == target) {
                        continue; // сначала находим соседа в том же бакете
                    }
                    best = peers[i];
                    bestDist = d;
                }
            }
            System.out.println("  хоп " + step + ": " + hex4(best) + " (XOR=" + hex4(bestDist) + ")");
            cur = best;
            if (cur == target) {
                break;
            }
        }
    }

    public static void main(String[] args) {
        System.out.println("=== 1. Managed Flooding ===");
        demoFlood(-1);
        demoFlood(4);

        System.out.println("=== 2. Kademlia XOR DHT ===");
        demoKademlia();

        System.out.println("=== 3. ReplayWindow (anti-replay) ===");
        ReplayWindow rw = new ReplayWindow();
        int[] seqs = {10, 12, 11, 12, 10, 50, 15, 49};
        for (int i = 0; i < seqs.length; i++) {
            System.out.println("  seq=" + seqs[i] + " -> " + (rw.accept(seqs[i]) ? "OK" : "DROP"));
        }

        System.out.println("=== 4. DTN Gossip (Store-and-Forward) ===");
        DtnNode a = new DtnNode("A");
        DtnNode b = new DtnNode("B-курьер");
        DtnNode c = new DtnNode("C");
        a.put(701, 4, "SOS: связь через курьера");
        int s1 = a.syncWith(b);
        System.out.println("  A<->B встреча: передано " + s1 + " бандл(ов)");
        int s2 = b.syncWith(c);
        System.out.println("  B<->C встреча: передано " + s2 + " бандл(ов)");
        if (c.cnt > 0) {
            System.out.println("  C получил: [" + c.bId[0] + "] " + c.bMsg[0] + " (TTL=" + c.bTtl[0] + ")");
        }
    }
}
