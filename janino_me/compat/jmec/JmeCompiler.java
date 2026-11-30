package jmec;

import java.io.IOException;
import java.io.Reader;

import jme.io.StringReader;
import jme.util.HashMap;
import jme.util.HashSet;
import jme.util.Iterator;
import jme.util.Set;

import org.codehaus.janino.DebuggingInformation;
import org.codehaus.janino.IClassLoader;
import org.codehaus.janino.Java;
import org.codehaus.janino.JavaSourceIClassLoader;
import org.codehaus.janino.Parser;
import org.codehaus.janino.ResourceFinderIClassLoader;
import org.codehaus.janino.Scanner;
import org.codehaus.janino.UnitCompiler;
import org.codehaus.janino.util.ClassFile;
import org.codehaus.janino.util.resource.MapResourceFinder;

/**
 * Вход в компилятор. Стандартные классы берутся из заглушек /api/*.clazz,
 * исходники проекта передаются строками (они хранятся в RMS, не на карте).
 */
public final class JmeCompiler {

    private final IClassLoader apiLoader;

    public JmeCompiler() {
        this.apiLoader = new ResourceFinderIClassLoader(new ApiResourceFinder("/api/"), null);
    }

    /** Результат: имя класса и байты .class (без StackMap). */
    public static final class Output {
        public final String className;
        public final byte[] bytes;

        Output(String className, byte[] bytes) {
            this.className = className;
            this.bytes = bytes;
        }
    }

    /** Один файл без соседей. */
    public Output[] compile(String fileName, String source) throws Exception {
        return compile(fileName, new StringReader(source));
    }

    public Output[] compile(String fileName, Reader source) throws Exception {
        Java.CompilationUnit cu;
        try {
            cu = new Parser(new Scanner(fileName, source)).parseCompilationUnit();
        } finally {
            try {
                source.close();
            } catch (IOException e) {
                // не важно
            }
        }
        ClassFile[] cfs = new UnitCompiler(cu, apiLoader).compileUnit(
                DebuggingInformation.DEFAULT_DEBUGGING_INFORMATION);
        return toOutput(cfs, new jme.util.ArrayList()).toArrayOut();
    }

    /**
     * Проект из нескольких файлов. names: пути вида "Main.java" или
     * "pkg/Util.java" (как у файла класса pkg.Util). Классы из соседних
     * файлов находятся автоматически.
     */
    public Output[] compileProject(String[] names, String[] sources) throws Exception {
        HashMap byName = new HashMap();
        for (int i = 0; i < names.length; i++) {
            byName.put(names[i], sources[i].getBytes("UTF-8"));
        }
        Set unitCompilers = new HashSet();
        JavaSourceIClassLoader loader = new JavaSourceIClassLoader(
                new MapResourceFinder(byName), "UTF-8", unitCompilers, apiLoader);

        // Разобрать все файлы. Некоторые мог уже разобрать загрузчик,
        // когда один файл ссылался на другой: такие не дублируем.
        for (int i = 0; i < names.length; i++) {
            if (findUnit(unitCompilers, names[i]) != null) {
                continue;
            }
            Java.CompilationUnit cu = new Parser(new Scanner(names[i],
                    new StringReader(sources[i]))).parseCompilationUnit();
            unitCompilers.add(new UnitCompiler(cu, loader));
        }

        // Компилировать, пока не останется необработанных единиц.
        OutList out = new OutList();
        Set done = new HashSet();
        for (;;) {
            UnitCompiler next = null;
            for (Iterator it = unitCompilers.iterator(); it.hasNext();) {
                UnitCompiler uc = (UnitCompiler) it.next();
                if (!done.contains(uc)) {
                    next = uc;
                    break;
                }
            }
            if (next == null) {
                break;
            }
            done.add(next);
            toOutput(next.compileUnit(DebuggingInformation.DEFAULT_DEBUGGING_INFORMATION), out);
        }
        return out.toArrayOut();
    }

    private static UnitCompiler findUnit(Set ucs, String fileName) {
        for (Iterator it = ucs.iterator(); it.hasNext();) {
            UnitCompiler uc = (UnitCompiler) it.next();
            String fn = uc.getCompilationUnit().optionalFileName;
            if (fn != null && (fn.equals(fileName) || fn.endsWith("/" + fileName))) {
                return uc;
            }
        }
        return null;
    }

    private static OutList toOutput(ClassFile[] cfs, jme.util.ArrayList into) {
        OutList l = into instanceof OutList ? (OutList) into : new OutList();
        for (int i = 0; i < cfs.length; i++) {
            l.add(new Output(cfs[i].getThisClassName(), cfs[i].toByteArray()));
        }
        return l;
    }

    static final class OutList extends jme.util.ArrayList {
        Output[] toArrayOut() {
            return (Output[]) toArray(new Output[size()]);
        }
    }
}
