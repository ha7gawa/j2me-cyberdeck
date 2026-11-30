package sprav;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Замеры скорости на телефоне (для сравнения «до» и «после» оптимизаций):
 * распаковка страницы, шифр канала, хеш, отрисовка читалки. Проверки всегда OK,
 * кроме неверного результата распаковки; цифры - в отчёте.
 */
final class SpeedTests {

    private SpeedTests() {
    }

    /** 6 КБ настоящего текста (глава 91 справочника), сжатые zlib на ПК. */
    static final String PAGE_Z = "789c95585d6b1be915bed7af3824c5b1411ad94ab71f4e71ba174bbb2c4d4d2f7b91449626b68856129a7152c3522c693776"
            + "b06ad729ed42619b2e2db4e09b91acb1c7923c06fd8273fe5139e7bcf3a19145d98b85ac35ef7bbe9ef39ce7bc0f01ff8b13"
            + "3ac56bc05bf4e07765a7b563b7db07b05ddb040c71401d9c500faf30c0217a788b01fab95c7caa0078478718e2251da28753"
            + "9ca2078d66cdb15fecbeb55a07f75d4b47e8d321fa6ad4a77378d67c5d2b3fb35dc090ba38a6433a116b3e75813ae8e10d75"
            + "e90456f11227e8f14f30bb880e6d020ed838f5f09a2f4edf4fc7eae76cb266017e8b23f4a9437d767b8c1e8e23ef877222a0"
            + "2ef5f34047d4c5303e0b12d9405c1397f280779105f4f08e7ad4a1ae9e06f4f11243f924a40e4ef9187faa3f5e518f0e3925"
            + "38c9039f965b2e31e01bc403f5c6d3cf6ff97fe8046f80bae8e3047dfa1a43bc050ce4b4a64abf9d6040c75a1fc051149195"
            + "cbe15f38ec282abe84ab49ddcd5c01fe586c70165fecbe2da68b56d0ac732d17cb9b4f9fda7d6bd59bbb9ccf54684fe4662b"
            + "fec8b1db6fecb6f5da3637fbec37a7046f25381c73a6e9284e397ab0fab80438d0d2b34df1434bff93f575bee788838840d2"
            + "c51027d4c731873814948c4cc6dead65fda9d46b76c3752cf70f2e7b1e638e41c6d933ee98242f2b11deb2fbf44da636fc63"
            + "d6a0dd6837ebf5c8de506e9ca2af376802421c41c69247ef30c00056b5fbe89cbab0b10e38c5006fa947dd35aeee074ea8de"
            + "3015a74674c2c809f08affcef0b9e3e4e02d9dd12975a94367da95d2e2771882e3ec0175a23beea8cfdf097e3cc08091657e"
            + "d6e60b049e3dce186cd7ac5ceee143c07fcef788e031ae672ef7f2e5cb5c6bb76db7a0507e050fd26013743c902f72f85789"
            + "bd0f260521b729cc2e5a07ee5eb3f11816ce41a9b45e2acd260c884c9b5a801f4d6b869cf65b4e47d4b0ef39fb9cbeef99de"
            + "e838edb5b4ee21378838e53850a8bb8d167c0512805834ee7e9426e7961a99d6a38eb0e68910c299b9c22dd7ea5028ad2f76"
            + "8eb9e7c35cff48dd30903bc3c4e70e8e61b55e735cbba14ee4a58e742467c204b75eaa91f2ecd138d51d8b68650b6cd7a7ee"
            + "9a12178ee2bb18a401232658c018e3983ff5617651f9b20a3b8f7e0fdb9ffeea33d800cbb21e41610b7efac9cfd761e7c0b5"
            + "9dd9c400e563963a716ce0f1ba56af43e1153c78beb4dc0f72956a2a89b0b202ab8de6de7e0bfe0f42606b0b0c5795b65636"
            + "e01750acda6f8a8dfd7a1d56d64c15be9564fa38e5247938562e957c48a803ce97723d93a7a066c0a9c75b985d2cf77a36e1"
            + "fe79aed5fa46721664494b09372e9c05782e13ec39c4799122dde048884070ca5ed13b99691deee23c703553659202dfa4bb"
            + "49a9824d2baf2b2242250b3feabe3f718cec13073714fe0d807a38a0be58a72e0e31a4539073cc40ec020674ca8d28c963f5"
            + "c0f63dbc52b8043ca74ff846a647ad1a06b0c227a251ab4daa39e600d838cfd50e9de535b04b1c31be590e44131043f4e998"
            + "fa9c01be3a53ea8298d6a63c8a08976971c81e4a6418d2310638e09233e38d985d259799a996864d215b0075fe2a2ad0500d"
            + "b0b7f793a769883fe3502a906e73a31e8409d25ae3920e45e6b09fdbb55cce80846fcede21b33bb945865ca6a7a92332a19b"
            + "220c1384720033da54a40bcf0c45a8b02a47fd5ea70b4f730651012aed66c32defe86186f57524659870622e5c8dbe2bd4a1"
            + "b415a7f309d895bd263cfa65dbde69365da854e147bffeed6f3e9bebf5e2bed32eeed41ac51fd6ed8fd6e0abd8bd4244dd59"
            + "e167fc4bdc331ffecbc84b6e8c24ca826d5a6224ecabe22fe933ea8189249e8f0ba35de730fb10f7619a99bd94cc4e8aba28"
            + "77e68fd18908d8bef275ac63a2cec621a4d48f05f81fb96bc0ed34128a13906a34731747e9c9f2ef7da550bd63f2975e3004"
            + "cc478209337055f96080d7f03390ac7c4d8716e0877829d884d9c5b2f4b17ad12ba8376349cd4d27b146f36a6401fe5d6d28"
            + "a499f73cc52653411e96a92b2186117af2cb270aeb3b19ec218e99b47a782932d38875ed83b85d59893014a6d252da1074b6"
            + "b97893c4beb16e4c4f184cd16416df8d34ce8043c92750aa8eac24d68ddf2af686f31ab747a79ba9c4c7742551eba5cc32fc"
            + "017b7a25e5e2743fe312c3e75fe4397619182c8f8fb56669518c539656ff309414ad33991da690ed1e93c1b92692e42cd3ee"
            + "aad5966d62f128d5068c13194b23e36222fdefdf44702821ca3c8817d55533e432310939f3943fe735315ab92eb5c9956838"
            + "24a3fd2558334bf9af89d510a7bcb07ebc6f87942cfd906eac356aaef622ff2b0314c99b34567ae556852cc91c325ee83d06"
            + "a9f4e4330bd7425767e0c6cb9aa70c64016b7cdd0ee6cb9fda12557be802a7d851cfd959c39866c33e4b04427a5d8eeb28c3"
            + "3f795e3051c7fa429c9d17bc62cf080efe4506e9509b581a5cd217632265737e8f4c9cb000bf5fbef3ca9415c9c6708fa72f"
            + "53fdb5a9c98d205d7ed2a60ca4416f748d9b87a041bbe802f9d6a34e245ba9afa22166e494c71223339f2e7e2635b10a8897"
            + "22e19a68fb0818e2fa38e4f3b62e5a24d942b4bcd4a7631689f7738a89581a9eb56d4f16b7ef1245bc5d1346e00e618f9871"
            + "decbe66f867641d7d70c1e936d887af9d835ce061b9ad09905f86f91d31328da6ea5e8387bfc5ff545a5d97855dbb5aac58d"
            + "f5827496c57f91bd6e6e2b65b686d9c576d971de36dbd54ff7dd3dbbe1d62a65b7d66c40a3399b707e66175fec543f6fb876"
            + "bb5c716b6fec7b3e330f415cc52938fbd52638078e6b7f5971ebd0b61db7dc763944a10343ee46a04b591219937abbc2a1ee"
            + "19d954dcf796159825d25f14d4a2ee06a90725eab30a56d8b108ec19b8c42564a9c462da67324cd74475192366ae5232c93c"
            + "d9af7ceac076ed498c34289560d571f6d6746f62f85c252d125b635e913661388877665193672023753735b1e5960bfbad6a"
            + "d9b5992b537fda6d97ab76f486701df7bb30109d16347cd35a117d25ac9292cc31f823d99ccb6d588c611cc65538370f7843"
            + "5d9cba183c8556adb1bbec0dc6ca95acd43beddc13c653d05795559e1396ec359c7d1e1edf490b17968c482bf7d802fc5bb2"
            + "de6ca64462f40a62548a6c454b9e054295a373dae469dab8d99c27f2e4259c10eacb5352f5d460350f7d11903a09ef78f7c1"
            + "4e5e37749a0638316a47c84b9f426fd266183c51bbc8221da5f7c7a237b32f30ba31311c9650976cba73afb2d113d3b227c3"
            + "ff01b91ed0e9";
    static final String PAGE_SHA = "15dacecab489b453c0a3382c712189dbf7b0f2b80aa85d5387ea9813bd07be9f";

    static void add(SelfTest t, boolean reader) {
        t.add("Скорость: распаковка страницы 6 КБ", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] z = SelfTest.unhex(PAGE_Z);
                byte[] d = Inflate.zlib(z);
                SelfTest.eq("длина", String.valueOf(d.length), "5999");
                SelfTest.eq("sha256", SelfTest.hex(Sha256.hash(d, 0, d.length)), PAGE_SHA);
                long t0 = System.currentTimeMillis();
                for (int i = 0; i < 3; i++) {
                    Inflate.zlib(z);
                }
                long ms = (System.currentTimeMillis() - t0) / 3;
                return ms + " мс на страницу, " + (ms > 0 ? 5999 * 1000 / 1024 / ms : 0) + " КБ/с";
            }
        });
        t.add("Скорость: шифр канала ChaCha20-Poly1305", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] key = new byte[32];
                byte[] nonce = new byte[12];
                byte[] pt = new byte[8192];
                long t0 = System.currentTimeMillis();
                for (int i = 0; i < 2; i++) {
                    ChaChaPoly.seal(key, nonce, new byte[0], pt);
                }
                long ms = System.currentTimeMillis() - t0;
                return (ms > 0 ? 16 * 1000 / ms : 0) + " КБ/с";
            }
        });
        t.add("Скорость: SHA-256", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] m = new byte[16384];
                long t0 = System.currentTimeMillis();
                Sha256.hash(m, 0, m.length);
                long ms = System.currentTimeMillis() - t0;
                return (ms > 0 ? 16 * 1000 / ms : 0) + " КБ/с";
            }
        });
        if (reader) {
            t.add("Скорость: читалка (страница, строка, поворот, масштаб)", new SelfTest.Case() {
                public String run() throws Exception {
                    return readerSpeed();
                }
            });
            t.add("Скорость: векторные диаграммы (wave/pinout/mem/net/plot)", new SelfTest.Case() {
                public String run() throws Exception {
                    return diagramSpeed();
                }
            });
        }
    }

    static String diagramSpeed() throws Exception {
        String[] specs = {
            "wave SPI\nCS|10000001\nCLK|00101010\nMOSI|00110010",
            "pinout Pi GPIO\n1 3V3:p|2 5V:p\n3 SDA:i|6 GND:g\n11 GP17:d|8 TXD:u",
            "mem Стек\n+0x20|RIP|!\n+0x10|Канарейка|w\n+0x00|buf[16]|b",
            "net MLP\nВх:3|С1:4|С2:4|Вых:2\nReLU -> Softmax",
            "plot x^2 и 2x\nx|y\n-2:4|-1:1|0:0|1:1|2:4\n-2:-4|-1:-2|0:0|1:2|2:4"
        };
        long t0 = System.currentTimeMillis();
        int n = 0;
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < specs.length; i++) {
                Image im = Diagram.render(specs[i], 122, k == 1);
                if (im == null || im.getWidth() != 122) {
                    throw new Exception("diagram render failed: " + i);
                }
                n++;
            }
        }
        long ms = System.currentTimeMillis() - t0;
        return ms + " мс за " + n + " схем (~" + (ms / n) + " мс/схема)";
    }

    static String readerSpeed() throws Exception {
        byte[] d = Inflate.zlib(SelfTest.unhex(PAGE_Z));
        final String text = new String(d, "UTF-8");
        ReadView v = new ReadView(new ReaderHost() {
            public String chapterText(int ch) {
                return text;
            }

            public void readerMenu() {
            }

            public void closeReader() {
            }

            public void showOutline() {
            }

            public Image image(String ref) {
                return null;
            }
        });
        int o = Store.orient;
        int z = Store.zoom;
        Image img = Image.createImage(128, 160);
        Graphics g = img.getGraphics();
        StringBuffer r = new StringBuffer();
        try {
            Store.orient = 0;
            Store.zoom = 100;
            ReadView.slowWrap = true;
            long t0 = System.currentTimeMillis();
            v.open(0, 0);
            v.paint(g);
            r.append("открыть: как было ").append(System.currentTimeMillis() - t0).append(" мс");
            ReadView.slowWrap = false;
            t0 = System.currentTimeMillis();
            v.open(0, 0);
            v.paint(g);
            r.append(", быстро ").append(System.currentTimeMillis() - t0).append(" мс (")
             .append(v.fastWidthsOk() ? "суммы ширин сходятся" : "шрифт не сложился - старый способ").append(')');
            r.append(", страница ").append(time(v, g, 0, 5)).append(" мс");
            v.cacheOff = true;
            r.append(", строка вниз: как было ").append(time(v, g, 1, 10)).append(" мс");
            v.cacheOff = false;
            v.paint(g);
            r.append(", с кэшем ").append(time(v, g, 1, 10)).append(" мс");
            long t1 = System.currentTimeMillis();
            for (int i = 0; i < 20; i++) {
                v.scrollPx(4);
                v.paint(g);
            }
            r.append(", плавно 4 пикс./кадр ").append((System.currentTimeMillis() - t1) / 20).append(" мс");
            r.append(" (целиком ").append(v.fullRenders).append(", полосой ").append(v.stripRenders).append(')');
            Store.orient = 1;
            v.cacheOff = true;
            v.paint(g);
            r.append(", поворот: как было ").append(time(v, g, 1, 5)).append(" мс");
            v.cacheOff = false;
            v.paint(g);
            r.append(", с кэшем ").append(time(v, g, 1, 5)).append(" мс");
            Store.orient = 0;
            Store.zoom = 50;
            v.paint(g);
            r.append(", 50% ").append(time(v, g, 1, 3)).append(" мс");
            Store.zoom = 200;
            v.paint(g);
            r.append(", 200% ").append(time(v, g, 0, 3)).append(" мс");
        } finally {
            Store.orient = o;
            Store.zoom = z;
        }
        return r.toString();
    }

    /** мс на перерисовку; scroll - на сколько строк листать перед каждой. */
    private static long time(ReadView v, Graphics g, int scroll, int n) {
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            if (scroll != 0) {
                v.scrollLines(scroll);
            }
            v.paint(g);
        }
        return (System.currentTimeMillis() - t0) / n;
    }
}
