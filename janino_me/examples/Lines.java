// Своя линия Брезенхэма и окружность методом
// средней точки, пиксели - через fillRect 1x1.
// Глава справочника «Линии и заливка».
// Клавиши: 5 - следующая картинка.
import javax.microedition.midlet.*;
import javax.microedition.lcdui.*;

public class Lines extends MIDlet
    implements CommandListener {
  Plot p = new Plot();
  Command exit =
    new Command("Выход", Command.EXIT, 1);

  protected void startApp() {
    p.addCommand(exit);
    p.setCommandListener(this);
    Display.getDisplay(this).setCurrent(p);
  }

  protected void pauseApp() {}

  protected void destroyApp(boolean u) {}

  public void commandAction(Command c,
      Displayable d) {
    notifyDestroyed();
  }
}

class Plot extends Canvas {
  int mode;
  int count;
  Graphics g;

  void set(int x, int y) {
    g.fillRect(x, y, 1, 1);
    count++;
  }

  // только сложения и сравнения
  void line(int x0, int y0, int x1, int y1) {
    int dx = Math.abs(x1 - x0);
    int dy = -Math.abs(y1 - y0);
    int sx = x0 < x1 ? 1 : -1;
    int sy = y0 < y1 ? 1 : -1;
    int err = dx + dy;
    while (true) {
      set(x0, y0);
      if (x0 == x1 && y0 == y1) break;
      int e2 = 2 * err;
      if (e2 >= dy) { err += dy; x0 += sx; }
      if (e2 <= dx) { err += dx; y0 += sy; }
    }
  }

  // 1/8 окружности, остальное - симметрия
  void circle(int cx, int cy, int r) {
    int x = r, y = 0, d = 1 - r;
    while (x >= y) {
      set(cx + x, cy + y); set(cx - x, cy + y);
      set(cx + x, cy - y); set(cx - x, cy - y);
      set(cx + y, cy + x); set(cx - y, cy + x);
      set(cx + y, cy - x); set(cx - y, cy - x);
      y++;
      if (d < 0) d += 2 * y + 1;
      else { x--; d += 2 * (y - x) + 1; }
    }
  }

  protected void paint(Graphics gr) {
    g = gr;
    int w = getWidth(), h = getHeight();
    g.setColor(0x000000);
    g.fillRect(0, 0, w, h);
    count = 0;
    long t0 = System.currentTimeMillis();
    if (mode == 0) {
      // веер линий из центра
      for (int i = 0; i <= 16; i++) {
        g.setColor(0x40FF40 + i * 0x0C0000);
        line(w / 2, h / 2, i * (w - 1) / 16, 0);
        line(w / 2, h / 2, i * (w - 1) / 16, h - 1);
      }
    } else {
      for (int r = 4; r < w / 2; r += 6) {
        g.setColor(0xFFFF00 - r * 0x040000);
        circle(w / 2, h / 2, r);
      }
    }
    long ms = System.currentTimeMillis() - t0;
    g.setColor(0xFFFFFF);
    g.drawString(count + " пикс., " + ms + " мс",
      1, 1, Graphics.TOP | Graphics.LEFT);
  }

  protected void keyPressed(int k) {
    mode = 1 - mode;
    repaint();
  }
}
