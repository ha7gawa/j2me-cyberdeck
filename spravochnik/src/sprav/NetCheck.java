package sprav;

import java.io.InputStream;

import javax.microedition.io.Connector;
import javax.microedition.io.HttpConnection;
import javax.microedition.io.SocketConnection;

/**
 * Проверка мобильного интернета из Java: несколько простых запросов по HTTP (не HTTPS -
 * современный TLS телефону не по силам). Показывает код ответа, время и начало ответа.
 * Телефон спросит разрешение на выход в сеть - ответить «Да».
 */
final class NetCheck {

    static final String[] URLS = {
        "http://detectportal.firefox.com/success.txt",     // ответ: success
        "http://connectivitycheck.gstatic.com/generate_204", // ответ: 204 без тела
        "http://example.com/",                              // обычная страница
        "https://example.com/",                             // HTTPS: сервер ещё принимает TLS 1.0
        "https://tls-v1-0.badssl.com:1010/",                // HTTPS: тестовый сервер только с TLS 1.0
    };

    private NetCheck() {
    }

    /** Один запрос: строка с результатом для экрана и журнала. */
    static String probe(String url) {
        StringBuffer sb = new StringBuffer();
        sb.append(url).append('\n');
        HttpConnection c = null;
        InputStream in = null;
        long t0 = System.currentTimeMillis();
        try {
            c = (HttpConnection) Connector.open(url);
            c.setRequestMethod(HttpConnection.GET);
            c.setRequestProperty("User-Agent", "Spravochnik/Nokia3109");
            int code = c.getResponseCode();                 // здесь соединение и запрос
            long t1 = System.currentTimeMillis();
            sb.append("  код ").append(code).append(' ').append(c.getResponseMessage())
              .append(", ответ через ").append(t1 - t0).append(" мс\n");
            in = c.openInputStream();
            byte[] buf = new byte[256];
            int total = 0;
            StringBuffer head = new StringBuffer();
            int n;
            while ((n = in.read(buf)) > 0) {
                for (int i = 0; i < n && head.length() < 60; i++) {
                    int ch = buf[i] & 0xFF;
                    head.append(ch >= 32 && ch < 127 ? (char) ch : ' ');
                }
                total += n;
                if (total > 32768) {
                    break;                                  // хватит для проверки
                }
            }
            long t2 = System.currentTimeMillis();
            sb.append("  получено ").append(total).append(" байт за ").append(t2 - t0).append(" мс");
            if (t2 > t1 && total > 0) {
                sb.append(" (").append(total * 8 / Math.max(1, (int) (t2 - t1))).append(" кбит/с)");
            }
            sb.append('\n');
            if (head.length() > 0) {
                sb.append("  начало: ").append(head.toString().trim()).append('\n');
            }
        } catch (SecurityException e) {
            sb.append("  ЗАПРЕЩЕНО: не дано разрешение на сеть (").append(e.getMessage()).append(")\n");
        } catch (Throwable e) {
            sb.append("  ОШИБКА через ").append(System.currentTimeMillis() - t0).append(" мс: ")
              .append(e.toString()).append('\n');
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
                if (c != null) {
                    c.close();
                }
            } catch (Throwable e) {
                // закрываем молча
            }
        }
        return sb.toString();
    }

    /** Сырой TCP: подключиться к порту и прочитать первую строку (приветствие SSH и т.п.). */
    static String socketProbe(String hostPort, String send) {
        StringBuffer sb = new StringBuffer();
        sb.append("socket://").append(hostPort).append('\n');
        SocketConnection c = null;
        InputStream in = null;
        java.io.OutputStream out = null;
        long t0 = System.currentTimeMillis();
        try {
            c = (SocketConnection) Connector.open("socket://" + hostPort);
            long t1 = System.currentTimeMillis();
            sb.append("  соединение за ").append(t1 - t0).append(" мс\n");
            if (send != null && send.length() == 0) {
                sb.append("  порт открыт, соединение принято\n");
                return sb.toString();
            }
            if (send != null) {
                out = c.openOutputStream();
                out.write(send.getBytes());
                out.flush();
            }
            in = c.openInputStream();
            StringBuffer line = new StringBuffer();
            int ch;
            while ((ch = in.read()) >= 0 && ch != '\n' && line.length() < 60) {
                if (ch >= 32 && ch < 127) {
                    line.append((char) ch);
                }
            }
            sb.append("  ответ через ").append(System.currentTimeMillis() - t0).append(" мс: ")
              .append(line.toString()).append('\n');
        } catch (SecurityException e) {
            sb.append("  ЗАПРЕЩЕНО через ").append(System.currentTimeMillis() - t0).append(" мс: ")
              .append(e.toString()).append('\n');
        } catch (Throwable e) {
            sb.append("  ОШИБКА через ").append(System.currentTimeMillis() - t0).append(" мс: ")
              .append(e.toString()).append('\n');
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
                if (out != null) {
                    out.close();
                }
                if (c != null) {
                    c.close();
                }
            } catch (Throwable e) {
                // закрываем молча
            }
        }
        return sb.toString();
    }

    static String run() {
        StringBuffer sb = new StringBuffer();
        int ok = 0;
        int okHttps = 0;
        int nHttps = 0;
        for (int i = 0; i < URLS.length; i++) {
            String r = probe(URLS[i]);
            boolean https = URLS[i].startsWith("https:");
            if (https) {
                nHttps++;
            }
            if (r.indexOf("  код 2") >= 0) {
                if (https) {
                    okHttps++;
                } else {
                    ok++;
                }
            }
            sb.append(r).append('\n');
        }
        String ssh = socketProbe("github.com:22", null);
        String raw = socketProbe("example.com:80", "HEAD / HTTP/1.0\r\nHost: example.com\r\n\r\n");
        String tls = socketProbe("example.com:443", "");
        String gw = socketProbe(GwUi.DEFAULT_ADDR, "");    // свой шлюз на Raspberry Pi
        sb.append(ssh).append('\n').append(raw).append('\n').append(tls).append('\n')
          .append("Шлюз на Pi:\n").append(gw).append('\n');
        int sockOk = (ssh.indexOf("SSH-") >= 0 ? 1 : 0) + (raw.indexOf("HTTP/") >= 0 ? 1 : 0)
                + (tls.indexOf("порт открыт") >= 0 ? 1 : 0);
        sb.insert(0, "Итог: HTTP " + ok + " из " + (URLS.length - nHttps) + ", HTTPS " + okHttps
                + " из " + nHttps + ", TCP " + sockOk + " из 3 (22, 80, 443)\n\n");
        if (ok == 0) {
            sb.append("Подсказки: проверь точку доступа (APN) в Настройки > Конфигурация, "
                    + "сделай её стандартной и включи во всех приложениях; "
                    + "проверь, что у SIM подключена передача данных и есть значок G. "
                    + "Глава «Связь и интернет на Nokia 3109».\n");
        }
        return sb.toString();
    }
}
