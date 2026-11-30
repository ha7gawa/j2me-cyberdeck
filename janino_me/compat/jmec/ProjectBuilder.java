package jmec;

/**
 * Собирает проект: исходники -> классы -> jar с манифестом в памяти.
 * Главный класс проекта должен называться как проект и наследовать MIDlet.
 */
public final class ProjectBuilder {

    /** Итог сборки: jar или текст ошибки. */
    public static final class Result {
        public byte[] jar;
        public String error;
        public final StringBuffer log = new StringBuffer();
        public int classes;
        public long compileMs;
    }

    private ProjectBuilder() {
    }

    public static boolean isIdentifier(String s) {
        if (s == null || s.length() == 0 || !jme.lang.Chars.isJavaIdentifierStart(s.charAt(0))) {
            return false;
        }
        for (int i = 1; i < s.length(); i++) {
            if (!jme.lang.Chars.isJavaIdentifierPart(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public static String manifest(String project, String mainClass, String version) {
        return "Manifest-Version: 1.0\r\n"
            + "MIDlet-1: " + project + ",," + mainClass + "\r\n"
            + "MIDlet-Name: " + project + "\r\n"
            + "MIDlet-Vendor: JME Javac\r\n"
            + "MIDlet-Version: " + version + "\r\n"
            + "MicroEdition-Configuration: CLDC-1.1\r\n"
            + "MicroEdition-Profile: MIDP-2.0\r\n";
    }

    public static Result build(JmeCompiler compiler, String project, String[] names, String[] sources) {
        Result r = new Result();
        try {
            long t0 = System.currentTimeMillis();
            JmeCompiler.Output[] out = compiler.compileProject(names, sources);
            r.compileMs = System.currentTimeMillis() - t0;
            r.classes = out.length;
            boolean hasMain = false;
            JarWriter jw = new JarWriter();
            jw.add("META-INF/MANIFEST.MF", JarWriter.utf8(manifest(project, project, "1.0.0")));
            for (int i = 0; i < out.length; i++) {
                String path = out[i].className.replace('.', '/') + ".class";
                jw.add(path, out[i].bytes);
                r.log.append(path).append(": ").append(out[i].bytes.length).append(" Б\n");
                if (out[i].className.equals(project)) {
                    hasMain = true;
                }
            }
            if (!hasMain) {
                r.error = "Нет класса " + project + ". Главный класс должен называться как проект.";
                return r;
            }
            r.jar = jw.finish();
        } catch (OutOfMemoryError e) {
            r.error = "Не хватило памяти.";
        } catch (Throwable e) {
            r.error = describe(e);
        }
        return r;
    }

    /** Сообщения компилятора уже содержат файл, строку и столбец. */
    public static String describe(Throwable e) {
        String m = e.getMessage();
        if (m == null || m.length() == 0) {
            return e.toString();
        }
        // instanceof, а не имя класса: ProGuard имена переименовывает.
        if (e instanceof org.codehaus.janino.CompileException
                || e instanceof org.codehaus.janino.Scanner.LocatedException) {
            return m;
        }
        return e.toString();
    }
}
