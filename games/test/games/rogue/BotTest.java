package games.rogue;

import java.util.Arrays;
import java.util.Hashtable;

/** Бот играет без экрана на многих зёрнах: проверка баланса и отсутствия зависаний. */
public class BotTest {
    public static void main(String[] a) {
        int games = 200;
        int[] hist = new int[11];
        int wins = 0, stuck = 0, sumDepth = 0, sumLvl = 0, sumTurns = 0;
        Hashtable causes = new Hashtable();
        long t0 = System.currentTimeMillis();
        for (int s = 1; s <= games; s++) {
            World w = World.newGame(s * 7919);
            Bot b = new Bot(w);
            int d = b.run(30000);
            if (!w.dead && !w.won) {
                stuck++;
            }
            if (w.won) {
                wins++;
            }
            hist[d]++;
            sumDepth += d;
            sumLvl += w.lvl;
            sumTurns += w.turn;
            String c = w.won ? "победа" : w.dead ? w.cause : "не закончил";
            Integer n = (Integer) causes.get(c);
            causes.put(c, n == null ? 1 : n + 1);
        }
        long ms = System.currentTimeMillis() - t0;
        StringBuilder h = new StringBuilder();
        for (int i = 1; i <= 10; i++) {
            h.append(" ").append(i).append(":").append(hist[i]);
        }
        System.out.println("     глубина (сколько походов кончилось на ней):" + h);
        System.out.println("     средняя глубина " + (sumDepth * 10 / games) / 10.0 + ", средний уровень героя "
            + (sumLvl * 10 / games) / 10.0 + ", средне ходов " + sumTurns / games + ", побед " + wins + "/" + games
            + ", время " + ms + " мс");
        System.out.println("     причины: " + causes);
        T.check("бот доигрывает каждый поход до конца (смерть или победа)", stuck == 0);
        T.check("баланс: бот в среднем доходит глубже 2-й (" + (sumDepth * 10 / games) / 10.0 + ")", sumDepth > games * 2);
        T.check("баланс: игра не тривиальна - бот побеждает не чаще чем в 25% походов", wins * 4 <= games);
        int deep = 0;
        for (int i = 5; i <= 10; i++) {
            deep += hist[i];
        }
        T.check("баланс: хотя бы 10% походов бота доходят до 5-й глубины (" + deep + ")", deep * 10 >= games);

        // повтор: то же зерно - тот же поход
        World x = World.newGame(777), y = World.newGame(777);
        new Bot(x).run(3000);
        new Bot(y).run(3000);
        T.check("бот на одном зерне играет одинаково (детерминизм всей игры)", Arrays.equals(x.toBytes(), y.toBytes()));
        T.done("BotTest");
    }
}
