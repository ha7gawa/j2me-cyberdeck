package jmec.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import javax.imageio.ImageIO;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

/** Снимки настоящих холстов (через подмену lcdui на ПК): конструктор, параметры, фишки, сетки. */
public class ShotTest {
    static int n;
    static String dir;

    static void shot(Canvas c, String name) throws Exception {
        BufferedImage im = new BufferedImage(128, 160, BufferedImage.TYPE_INT_RGB);
        c.paintTo(new Graphics(im));
        ImageIO.write(im, "png", new File(dir, String.format("%02d_%s.png", ++n, name)));
    }

    static int find(Blocks b, String type) {
        for (int i = 0; i < b.size(); i++) if (b.get(i).type.equals(type)) return i;
        return -1;
    }

    public static void main(String[] a) throws Exception {
        dir = a[1];
        String blk = new String(Files.readAllBytes(Paths.get(a[0], "BlkBall.blk")), "UTF-8");
        BlockEditor ed = new BlockEditor(null, null, "BlkBall", blk);
        java.lang.reflect.Field fp = BlockEditor.class.getDeclaredField("prog");
        fp.setAccessible(true);
        Blocks prog = (Blocks) fp.get(ed);
        java.lang.reflect.Field fc = BlockEditor.class.getDeclaredField("canvas");
        fc.setAccessible(true);
        BlockCanvas bc = (BlockCanvas) fc.get(ed);

        bc.select(1);
        shot(bc, "blocks_top");
        int iff = find(prog, "if");
        bc.select(iff);
        shot(bc, "blocks_if");
        bc.press(Canvas.KEY_NUM3);
        shot(bc, "palette_inside");
        bc.press(-7);

        int circ = find(prog, "circle");
        shot(new ParamCanvas(ed, "circle", prog.get(circ).p, false), "params_circle");
        shot(new ParamCanvas(ed, "rect", new String[] {"x - 8", "y - 8", "16", "", "0xFF0000"}, false), "params_rect_empty");
        shot(new ParamCanvas(ed, "text", prog.get(find(prog, "text")).p, false), "params_text");

        ExprCanvas.Done sink = new ExprCanvas.Done() { public void exprDone(String v) { System.out.println("done: " + v); } };
        ExprCanvas ec = new ExprCanvas(ed, "Если: условие", 0xFFAB19, prog.get(iff).p[0], ExprCanvas.M_EXPR, sink);
        shot(ec, "expr_cond");
        ExprCanvas e2 = new ExprCanvas(ed, "Если: условие", 0xFFAB19, "", ExprCanvas.M_EXPR, sink);
        e2.press(Canvas.KEY_POUND);
        shot(e2, "grid_names");
        e2.press(Canvas.KEY_NUM5);          // W? нет: первая страница - W H frame key x y dx dy, 5 - x
        e2.press(Canvas.KEY_STAR);
        shot(e2, "grid_ops1");
        e2.press(Canvas.KEY_NUM7);          // <
        e2.press(Canvas.KEY_NUM1);
        e2.press(Canvas.KEY_NUM2);          // 12
        e2.press(Canvas.KEY_STAR);
        e2.press(Canvas.KEY_POUND);
        shot(e2, "grid_ops2");
        e2.press(Canvas.KEY_NUM5);          // ||
        shot(e2, "expr_incomplete");
        e2.press(Canvas.KEY_POUND);
        e2.press(Canvas.KEY_NUM9);          // rnd
        e2.press(Canvas.KEY_NUM0);
        e2.press(Canvas.KEY_STAR); e2.press(Canvas.KEY_POUND); e2.press(Canvas.KEY_NUM6);   // ,
        e2.press(Canvas.KEY_POUND); e2.press(Canvas.KEY_NUM1);                               // W
        e2.press(Canvas.KEY_STAR); e2.press(Canvas.KEY_NUM9);                                // )
        shot(e2, "expr_long");
        e2.press(-6);                        // Готово
        ExprCanvas e3 = new ExprCanvas(ed, "Круг: цвет", 0x4C97FF, "", ExprCanvas.M_COLOR, sink);
        shot(e3, "grid_color");
        ExprCanvas e4 = new ExprCanvas(ed, "Переменная: имя", 0x40B84A, "", ExprCanvas.M_NAME, sink);
        shot(e4, "grid_varname");
        ExprCanvas e5 = new ExprCanvas(ed, "Если: условие", 0xFFAB19, "x < (W -", ExprCanvas.M_EXPR, sink);
        shot(e5, "expr_errors");
        // просмотр кода: Змейка (больше поля ввода телефона), курсор в методе draw
        String snake = new String(Files.readAllBytes(Paths.get(a[0], "Snake.java")), "UTF-8").replace("\r", "");
        CodeView.Host nop = new CodeView.Host() {
            public void codeBack(CodeView v) { }
            public void codeEdit(CodeView v, int from, int to) { System.out.println("edit " + (from + 1) + "-" + to); }
            public void codeChanged(CodeView v, String t) { }
            public void codeRun(CodeView v) { }
        };
        CodeView cv = new CodeView(null, nop, "Snake.java", snake, true);
        cv.goTo(new CodeText(snake).find("void draw(", 0) + 4);
        shot(cv, "code_snake");
        cv.goTo(0);
        shot(cv, "code_top");
        cv.markLine(20);
        cv.press(-4);
        shot(cv, "code_mark_scrolled");
        // режимы просмотра, как в Справочнике: масштаб, поворот, тёмная тема
        CodeView cz = new CodeView(null, nop, "Snake.java", snake, true);
        cz.goTo(new CodeText(snake).find("void draw(", 0) + 4);
        cz.press(Canvas.KEY_STAR);
        shot(cz, "code_75");
        cz.press(Canvas.KEY_STAR);
        shot(cz, "code_50");
        cz.press(Canvas.KEY_POUND);
        cz.press(Canvas.KEY_POUND);
        cz.press(Canvas.KEY_POUND);
        shot(cz, "code_medium");
        cz.press(Canvas.KEY_STAR);
        cz.press(Canvas.KEY_NUM7);
        shot(cz, "code_rot_left");
        cz.press(Canvas.KEY_NUM7);
        shot(cz, "code_rot_right");
        cz.press(Canvas.KEY_NUM7);
        java.lang.reflect.Field fd = CodeView.class.getDeclaredField("dark");
        fd.setAccessible(true);
        fd.setBoolean(null, true);
        cz.press(Canvas.KEY_NUM3);
        shot(cz, "code_dark_next_method");
        fd.setBoolean(null, false);
        System.out.println("shots: " + n);
    }
}
