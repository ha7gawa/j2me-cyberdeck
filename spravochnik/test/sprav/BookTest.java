package sprav;

import java.io.PrintStream;

public class BookTest {
    public static void main(String[] a) throws Exception {
        PrintStream out = new PrintStream(System.out, true, "UTF-8");
        Book b = Book.load();
        for (int s = 0; s < b.sections(); s++) {
            out.println("[" + b.secName(s) + "] chapters=" + b.count(s));
            for (int i = 0; i < b.count(s); i++) {
                int ch = b.first(s) + i;
                String txt = b.chapterText(ch);
                int fences = 0;
                int p = 0;
                while ((p = txt.indexOf("```", p)) >= 0) { fences++; p += 3; }
                out.println("  " + b.file(ch) + " | " + b.title(ch)
                        + " | chars=" + txt.length() + " | code fences=" + fences
                        + (fences % 2 == 0 ? " ok" : " UNBALANCED"));
            }
        }
    }
}
