package sprav;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.PrintStream;
import java.io.RandomAccessFile;

/** Проверка формата книги на компьютере: тот же разбор оглавления, что на телефоне. */
public class CardBookTest {
    public static void main(String[] a) throws Exception {
        PrintStream out = new PrintStream(System.out, true, "UTF-8");
        for (int f = 0; f < a.length; f++) {
            // читаем заголовок тем же способом, что и loadCard
            FileInputStream is = new FileInputStream(a[f]);
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            int last4 = 0;
            while (true) {
                int c = is.read();
                head.write(c);
                last4 = (last4 << 8) | c;
                if (last4 == 0x0A454E44) {
                    head.write(is.read());
                    break;
                }
            }
            is.close();
            Book b = Book.fromHeader(head.toByteArray(), a[f]);
            out.println(b.bookTitle + " | sections=" + b.sections() + " chapters=" + b.chapters()
                    + " contentStart=" + b.contentStart);
            RandomAccessFile raf = new RandomAccessFile(a[f], "r");
            int bad = 0;
            for (int ch = 0; ch < b.chapters(); ch++) {
                int off = ((Integer) b.chOff.elementAt(ch)).intValue();
                int len = ((Integer) b.chLen.elementAt(ch)).intValue();
                byte[] buf = new byte[len];
                raf.seek(b.contentStart + (long) off);
                raf.readFully(buf);
                String t = new String(buf, "UTF-8");
                boolean ok = t.startsWith("# ");
                if (!ok) {
                    bad++;
                }
                if (ch < 3 || !ok) {
                    out.println("  " + b.title(ch) + " -> " + t.substring(0, Math.min(50, t.indexOf('\n') > 0 ? t.indexOf('\n') : t.length())) + (ok ? "" : "  BAD"));
                }
            }
            out.println("  chapters not starting with '# ': " + bad);
            raf.close();
        }
    }
}
