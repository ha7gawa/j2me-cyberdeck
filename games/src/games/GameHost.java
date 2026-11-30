package games;

import javax.microedition.lcdui.Display;

/** Что меню даёт игре. */
public interface GameHost {
    /** Вернуться в меню (игра перед этим уже сохранилась; меню вызовет stop()). */
    void exitGame();

    /** Экран - чтобы показать TextBox/List и вернуться. */
    Display display();
}
