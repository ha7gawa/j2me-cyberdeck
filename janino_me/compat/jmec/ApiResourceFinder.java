package jmec;

import java.io.IOException;
import java.io.InputStream;

import org.codehaus.janino.util.resource.Resource;
import org.codehaus.janino.util.resource.ResourceFinder;

/**
 * Находит описания стандартных классов телефона (java.lang.Object,
 * javax.microedition.midlet.MIDlet ...) внутри своего jar.
 * CLDC запрещает читать ресурсы с расширением .class, поэтому
 * заглушки лежат как /api/java/lang/Object.clazz.
 */
public class ApiResourceFinder extends ResourceFinder {

    private final String prefix;

    public ApiResourceFinder(String prefix) {
        this.prefix = prefix;
    }

    public Resource findResource(String resourceName) {
        if (!resourceName.endsWith(".class")) {
            return null;
        }
        final String path = prefix + resourceName.substring(0, resourceName.length() - 6) + ".clazz";
        InputStream probe = getClass().getResourceAsStream(path);
        if (probe == null) {
            return null;
        }
        try {
            probe.close();
        } catch (IOException e) {
            // не важно
        }
        return new Resource() {
            public InputStream open() throws IOException {
                InputStream is = ApiResourceFinder.class.getResourceAsStream(path);
                if (is == null) {
                    throw new IOException("resource vanished: " + path);
                }
                return is;
            }

            public String getFileName() {
                return path;
            }

            public long lastModified() {
                return 0;
            }
        };
    }
}
