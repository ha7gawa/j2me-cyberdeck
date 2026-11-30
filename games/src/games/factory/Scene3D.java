package games.factory;

import javax.microedition.lcdui.Graphics;

/**
 * Чем рисовать 3D-вид: свой растеризатор (View3D, есть всегда) или M3G (M3gView - создаётся
 * через Class.forName и только если в телефоне есть javax.microedition.m3g.Graphics3D).
 * Через этот интерфейс FactoryGame не ссылается на классы M3G напрямую: без M3G они просто
 * никогда не загружаются.
 */
interface Scene3D {
    /** Кадр макета вокруг клетки (tx, ty) в окно экрана (x, y, v.w, v.h). cur - цвет рамки курсора. */
    void draw(Graphics g, View3D v, World w, int tx, int ty, int x, int y, int cur);
}
