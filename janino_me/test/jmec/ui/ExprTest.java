package jmec.ui;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Vector;

import jmec.JmeCompiler;
import jmevm.Utf8Out;
import jmevm.Vm;

/** Фишки: разбор, склейка, проверка; примеры, пересобранные из фишек, компилируются и работают так же. */
public class ExprTest {
    static int ok, bad;

    static void check(String w, boolean c) {
        if (c) ok++; else bad++;
        System.out.println((c ? "OK   " : "FAIL ") + w);
    }

    static String rt(String s) {
        Vector v = Expr.parse(s);
        return v == null ? null : Expr.join(v);
    }

    static String err(String s) {
        Vector v = Expr.parse(s);
        return v == null ? "PARSE-NULL" : Expr.check(v);
    }

    /** Фишки, как их собрал бы человек на телефоне. */
    static Vector toks(Object... a) {
        Vector v = new Vector();
        for (int i = 0; i < a.length; i += 2) v.addElement(new Expr.Tok((Integer) a[i], (String) a[i + 1]));
        return v;
    }

    static String run(String name, String java) throws Throwable {
        JmeCompiler.Output[] out = new JmeCompiler().compileProject(new String[] {name + ".java"}, new String[] {java});
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        Vm vm = new Vm(new Utf8Out(bo));
        for (int i = 0; i < out.length; i++) vm.addClass(out[i].className, out[i].bytes);
        if (!vm.isMidlet(name)) {
            vm.runMain(name);
        }
        vm.out.flush();
        return new String(bo.toByteArray(), "UTF-8");
    }

    public static void main(String[] a) throws Throwable {
        // 1. склейка: как в Java, без лишних пробелов у скобок и унарного минуса
        String[][] same = {
            {"x < 6 || x > W - 6", "x < 6 || x > W - 6"},
            {"x<6||x>W-6", "x < 6 || x > W - 6"},
            {"-dx", "-dx"},
            {"x - -3", "x - -3"},
            {"rnd(0, 0xFFFFFF)", "rnd(0, 0xFFFFFF)"},
            {"rnd( 1 ,6 )*2", "rnd(1, 6) * 2"},
            {"(a + b) * (c - 1)", "(a + b) * (c - 1)"},
            {"!(x > 3) && y != 0", "!(x > 3) && y != 0"},
            {"\"Счёт: \" + score", "\"Счёт: \" + score"},
            {"\"a\\\"b\" + 1", "\"a\\\"b\" + 1"},
            {"key == Canvas.KEY_NUM5", "key == Canvas.KEY_NUM5"},
            {"n % 2 == 0", "n % 2 == 0"},
            {"n + \" * \" + n + \" = \" + n * n", "n + \" * \" + n + \" = \" + n * n"},
        };
        for (int i = 0; i < same.length; i++) {
            String r = rt(same[i][0]);
            check("склейка " + same[i][0] + " -> " + r, same[i][1].equals(r));
        }
        // 2. что фишками не выразить - null (правка текстом)
        String[] raw = {"x = 3", "a[1]", "c ? 1 : 2", "\"не закрыта", "12abc", "x; y"};
        for (int i = 0; i < raw.length; i++) {
            check("не фишки: " + raw[i], Expr.parse(raw[i]) == null);
        }
        // 3. проверка: верные - null
        String[] good = {"x < 6 || x > W - 6", "-dx", "rnd(0, 10)", "!(x > 3)", "\"a\" + 1", "((1))", "-(-x)",
            "0x203040", "f()"};
        for (int i = 0; i < good.length; i++) {
            String e = err(good[i]);
            check("верно: " + good[i] + (e == null ? "" : " [" + e + "]"), e == null);
        }
        // 4. ошибки и их тексты
        String[][] badE = {
            {"x <", "после «<» нужно\nчисло или имя"},
            {"x < (W -", "после «-» нужно\nчисло или имя\nне закрыта «(»"},
            {"x y", "между «x» и «y»\nнужен знак"},
            {"3 4", "между «3» и «4»\nнужен знак"},
            {"x)", "лишняя «)»"},
            {"* 3", "в начале не может быть «*»"},
            {"x, 3", "запятая - только\nв rnd(a, b)"},
            {"(x, 3)", "запятая - только\nв rnd(a, b)"},
            {"", "пусто: набери число или выбери имя"},
            {"(x + 1", "не закрыта «(»"},
            {"x ! 3", "между «x» и «!»\nнужен знак"},
        };
        for (int i = 0; i < badE.length; i++) {
            String e = err(badE[i][0]);
            check("ошибка в «" + badE[i][0] + "»: " + String.valueOf(e).replace('\n', '|'), badE[i][1].equals(e));
        }
        check("rnd без скобки", Expr.check(toks(Expr.FN, "rnd", Expr.OP, "+", Expr.NUM, "1")).equals("после «rnd» нужна «(»"));
        // фишки, собранные как на телефоне: x < 6 || x > W - 6
        Vector cond = toks(Expr.VAR, "x", Expr.OP, "<", Expr.NUM, "6", Expr.OP, "||", Expr.VAR, "x", Expr.OP, ">",
                Expr.VAR, "W", Expr.OP, "-", Expr.NUM, "6");
        check("фишки с телефона -> " + Expr.join(cond), Expr.join(cond).equals("x < 6 || x > W - 6") && Expr.check(cond) == null);
        Vector call = toks(Expr.FN, "rnd", Expr.LP, "(", Expr.NUM, "0", Expr.COMMA, ",", Expr.VAR, "W", Expr.RP, ")");
        check("rnd из сетки -> " + Expr.join(call), Expr.join(call).equals("rnd(0, W)") && Expr.check(call) == null);
        // 5. имена
        check("имя score", Expr.checkName("score") == null);
        check("имя x2", Expr.checkName("x2") == null);
        check("имя кириллицей", "имя - только латиница".equals(Expr.checkName("счёт")));
        check("имя с цифры", "имя начинается с буквы".equals(Expr.checkName("2x")));
        check("имя занято", "«int» занято".equals(Expr.checkName("int")));
        check("W занято", "«W» занято".equals(Expr.checkName("W")));
        check("кавычки в строке", Expr.quote("a\"b\\c").equals("\"a\\\"b\\\\c\""));

        // 6. примеры: каждое поле -> фишки -> обратно; программа компилируется, текстовая печатает то же
        String[] ex = {"BlkBall", "BlkMove", "BlkText"};
        for (int k = 0; k < ex.length; k++) {
            String blk = new String(Files.readAllBytes(Paths.get(a[0], ex[k] + ".blk")), "UTF-8");
            Blocks orig = Blocks.load(blk);
            Blocks re = Blocks.load(blk);
            int fields = 0;
            int unparsed = 0;
            for (int i = 0; i < re.size(); i++) {
                Blocks.Block b = re.get(i);
                String[] names = Blocks.paramNames(b.type);
                for (int j = 0; j < b.p.length && j < names.length; j++) {
                    int kind = ParamCanvas.kindOf(b.type, names[j]);
                    if (kind == ParamCanvas.K_EXPR || kind == ParamCanvas.K_COLOR) {
                        Vector v = Expr.parse(b.p[j]);
                        if (v == null) { unparsed++; continue; }
                        if (Expr.check(v) != null) System.out.println("  проверка: " + b.p[j] + " -> " + Expr.check(v));
                        b.p[j] = Expr.join(v);
                        fields++;
                    }
                }
            }
            check(ex[k] + ": все " + fields + " полей разобраны в фишки и верны", unparsed == 0);
            String o1 = run(ex[k], orig.toJava(ex[k]));
            String o2 = run(ex[k], re.toJava(ex[k]));
            check(ex[k] + ": из фишек компилируется, вывод тот же (" + o2.split("\n").length + " строк)", o1.equals(o2));
        }
        System.out.println(bad == 0 ? "ALL EXPR OK (" + ok + " checks)" : "SOME FAILED: " + bad);
    }
}
