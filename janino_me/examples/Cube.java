// Вращающийся куб: фиксированная точка 16.16,
// таблица синусов, перспектива x' = f*x/z.
// Глава справочника «Математика 3D».
// Клавиши: 5 - пауза, 2/8 - ближе/дальше.
import javax.microedition.midlet.*;
import javax.microedition.lcdui.*;

public class Cube extends MIDlet
    implements CommandListener {
  View v = new View();
  Command exit =
    new Command("Выход", Command.EXIT, 1);

  protected void startApp() {
    v.addCommand(exit);
    v.setCommandListener(this);
    Display.getDisplay(this).setCurrent(v);
    new Thread(v).start();
  }

  protected void pauseApp() {}

  protected void destroyApp(boolean u) {
    v.stop = true;
  }

  public void commandAction(Command c,
      Displayable d) {
    destroyApp(true);
    notifyDestroyed();
  }
}

class View extends Canvas implements Runnable {
  static final int ONE = 65536;
  int[] sin = new int[256];
  // 8 вершин куба и 12 рёбер (пары вершин)
  int[] vx = {-1, 1, 1, -1, -1, 1, 1, -1};
  int[] vy = {-1, -1, 1, 1, -1, -1, 1, 1};
  int[] vz = {-1, -1, -1, -1, 1, 1, 1, 1};
  int[] ed = {0,1, 1,2, 2,3, 3,0, 4,5, 5,6,
              6,7, 7,4, 0,4, 1,5, 2,6, 3,7};
  int[] sx = new int[8], sy = new int[8];
  int ax, ay, dist = 4 * ONE;
  boolean stop, pause;
  int frames;
  long t0;

  View() {
    for (int i = 0; i < 256; i++) {
      double a = i * 2 * Math.PI / 256;
      sin[i] = (int) (Math.sin(a) * ONE);
    }
  }

  int mul(int a, int b) {
    return (int) (((long) a * b) >> 16);
  }

  public void run() {
    t0 = System.currentTimeMillis();
    while (!stop) {
      if (!pause) {
        ax = (ax + 2) & 255;
        ay = (ay + 3) & 255;
      }
      project();
      repaint();
      serviceRepaints();
      frames++;
    }
  }

  void project() {
    int sa = sin[ax], ca = sin[(ax + 64) & 255];
    int sb = sin[ay], cb = sin[(ay + 64) & 255];
    int f = getWidth() * 3 / 4;
    for (int i = 0; i < 8; i++) {
      int x = vx[i] * ONE, y = vy[i] * ONE;
      int z = vz[i] * ONE;
      // поворот вокруг X
      int y1 = mul(y, ca) - mul(z, sa);
      int z1 = mul(y, sa) + mul(z, ca);
      // поворот вокруг Y
      int x2 = mul(x, cb) + mul(z1, sb);
      int z2 = mul(z1, cb) - mul(x, sb) + dist;
      // перспектива
      sx[i] = getWidth() / 2
        + (int) ((long) x2 * f / z2);
      sy[i] = getHeight() / 2
        - (int) ((long) y1 * f / z2);
    }
  }

  protected void paint(Graphics g) {
    g.setColor(0x101830);
    g.fillRect(0, 0, getWidth(), getHeight());
    g.setColor(0x80FF80);
    for (int e = 0; e < 24; e += 2) {
      int a = ed[e], b = ed[e + 1];
      g.drawLine(sx[a], sy[a], sx[b], sy[b]);
    }
    long dt = System.currentTimeMillis() - t0;
    g.setColor(0xFFFFFF);
    g.drawString((dt > 0 ? frames * 1000 / dt : 0)
      + " к/с", 1, 1, Graphics.TOP | Graphics.LEFT);
  }

  protected void keyPressed(int k) {
    if (k == KEY_NUM5) pause = !pause;
    if (k == KEY_NUM2 && dist > 2 * ONE)
      dist -= ONE / 2;
    if (k == KEY_NUM8) dist += ONE / 2;
  }
}
