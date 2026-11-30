package games.luchina;

/** Разработка: как идут поединки и бой с хозяевами арен. */
public class Dev3 {
    static void duel(int type, int style, int n) {
        Sim s = SelfCheck.duel(type);
        Pilot p = new Pilot();
        p.style = style;
        Actor e = s.en[SelfCheck.find(s, type)];
        int i = 0;
        for (; i < n && e.alive() && s.pl.alive(); i++) {
            int in = p.input(s);
            s.step(in & 0xFFFF, in >>> 16);
            s.events = 0;
        }
        System.out.println(Defs.NAME[type] + " style " + style + ": ticks " + i + " pl hp " + s.pl.hp + " st "
            + (s.pl.st16 >> 4) + " en hp " + e.hp + " state " + e.state + " dodged " + s.dodged + " parried "
            + s.parried + " deflects " + s.deflects + " blocked " + s.blocked + " ripostes " + s.ripostes + " bs "
            + s.backstabs + " flasks " + s.flasks);
    }

    public static void main(String[] a) {
        for (int t = 1; t <= 7; t++) {
            for (int st = 0; st < 3; st++) {
                duel(t, st, 3000);
            }
        }
        for (int b = 0; b < 2; b++) {
            for (int st = 0; st < 2; st++) {
                Sim s = SelfCheck.boss(b);
                SelfCheck.strong(s);
                Pilot p = new Pilot();
                p.style = st;
                Actor bo = s.bossActor();
                int ph = -1, phaseAt = -1;
                int i = 0;
                for (; i < 9000 && bo != null && bo.alive() && s.pl.alive(); i++) {
                    int in = p.input(s);
                    s.step(in & 0xFFFF, in >>> 16);
                    s.events = 0;
                    if (bo.phase != ph) {
                        ph = bo.phase;
                        phaseAt = i;
                    }
                }
                System.out.println("boss " + b + " style " + st + ": ticks " + i + " boss hp " + (bo == null ? -1 : bo.hp)
                    + " phase " + ph + " at " + phaseAt + " pl hp " + s.pl.hp + " flasks " + s.flasks + " dodged "
                    + s.dodged + " deflects " + s.deflects + " bossDead " + s.bossDead + " fog " + s.w.fogOn[b]);
            }
        }
    }
}
