// Множество Мандельброта: рисуется построчно,
// видно, как быстро считает машина.
import javax.microedition.midlet.*;
import javax.microedition.lcdui.*;

public class Fractal extends MIDlet
    implements CommandListener {
  Pic p = new Pic();
  Command exit =
    new Command("Выход", Command.EXIT, 1);

  protected void startApp() {
    p.addCommand(exit);
    p.setCommandListener(this);
    Display.getDisplay(this).setCurrent(p);
    new Thread(p).start();
  }

  protected void pauseApp() {}

  protected void destroyApp(boolean u) {
    p.stop = true;
  }

  public void commandAction(Command c,
      Displayable d) {
    destroyApp(true);
    notifyDestroyed();
  }
}

class Pic extends Canvas implements Runnable {
  Image img;
  int done;
  long ms;
  boolean stop;

  public void run() {
    int w = getWidth(), h = getHeight();
    img = Image.createImage(w, h);
    Graphics g = img.getGraphics();
    long t0 = System.currentTimeMillis();
    // числа с фиксированной точкой: 12 бит дроби
    for (int y = 0; y < h && !stop; y++) {
      for (int x = 0; x < w; x++) {
        int cr = (x - w * 2 / 3) * 3 * 4096 / w;
        int ci = (y - h / 2) * 3 * 4096 / w;
        int zr = 0, zi = 0, n = 0;
        while (n < 24) {
          int r2 = zr * zr >> 12;
          int i2 = zi * zi >> 12;
          if (r2 + i2 > 4 * 4096) break;
          zi = (zr * zi >> 11) + ci;
          zr = r2 - i2 + cr;
          n++;
        }
        int c = n == 24 ? 0
          : (n * 10) << 16 | (n * 6) << 8 | 255 - n * 8;
        g.setColor(c);
        g.drawLine(x, y, x, y);
      }
      done = y + 1;
      ms = System.currentTimeMillis() - t0;
      repaint();
    }
  }

  protected void paint(Graphics g) {
    if (img != null) g.drawImage(img, 0, 0, 0);
    g.setColor(0xFFFFFF);
    g.drawString(done + " строк, " + ms + " мс",
      1, 1, Graphics.TOP | Graphics.LEFT);
  }
}
