package sprav;

/**
 * Проверки для Справочника, NokiaNet и NokiaChat. Ожидаемые ответы посчитаны независимо:
 * hashlib, cryptography и zlib на Raspberry Pi (а не нашим же кодом).
 */
final class SelfTests {

    private SelfTests() {
    }

    /** Текст для AEAD (как RFC 8439 2.8.2, но без апострофа - так посчитано на Pi). */
    static final String SUNSCREEN = "Ladies and Gentlemen of the class of 99: If I could offer you only one tip "
            + "for the future, sunscreen would be it.";

    /** Криптография и сжатие - всё, на чём держится канал до шлюза. */
    static void addCrypto(SelfTest t) {
        t.add("SHA-256 \"abc\" (FIPS 180-2)", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] m = SelfTest.utf8("abc");
                SelfTest.eq("хеш", SelfTest.hex(Sha256.hash(m, 0, m.length)),
                        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
                return null;
            }
        });
        t.add("SHA-256 1 КБ", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] m = new byte[1024];
                for (int i = 0; i < m.length; i++) {
                    m[i] = (byte) i;
                }
                SelfTest.eq("хеш", SelfTest.hex(Sha256.hash(m, 0, m.length)),
                        "785b0751fc2c53dc14a4ce3d800e69ef9ce1009eb327ccf458afe09c242c26c9");
                return null;
            }
        });
        t.add("HMAC-SHA256 (RFC 4231, случай 1)", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] k = new byte[20];
                for (int i = 0; i < 20; i++) {
                    k[i] = 0x0b;
                }
                byte[] m = SelfTest.utf8("Hi There");
                SelfTest.eq("hmac", SelfTest.hex(Sha256.hmac(k, m, 0, m.length)),
                        "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7");
                return null;
            }
        });
        t.add("ChaCha20-Poly1305: шифр и проверка", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] key = new byte[32];
                for (int i = 0; i < 32; i++) {
                    key[i] = (byte) (0x80 + i);
                }
                byte[] nonce = SelfTest.unhex("070000004041424344454647");
                byte[] aad = SelfTest.unhex("50515253c0c1c2c3c4c5c6c7");
                byte[] pt = SelfTest.utf8(SUNSCREEN);
                byte[] sealed = ChaChaPoly.seal(key, nonce, aad, pt);
                SelfTest.eq("шифр+метка", SelfTest.hex(sealed),
                        "d31a8d34648e60db7b86afbc53ef7ec2a4aded51296e08fea9e2b5a736ee62d63dbea45e8cb767119893d42fb3fb3187"
                        + "0068d64ed10f0b2a1284fca06498743790c8e4302c7cced8851afea52114490ce6be61a2e9d7749342cc8cd84e2acaa"
                        + "c2ee3defbc01c6287fc7e9627818b8f563bceb63a7517d181b5e37cc221f549c4ef");
                byte[] back = ChaChaPoly.open(key, nonce, aad, sealed);
                SelfTest.check("расшифровка не совпала", back != null && new String(back, "UTF-8").equals(SUNSCREEN));
                sealed[5] ^= 1;
                SelfTest.check("подделка не замечена", ChaChaPoly.open(key, nonce, aad, sealed) == null);
                return null;
            }
        });
        t.add("X25519 (RFC 7748) и открытый ключ", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] k = SelfTest.unhex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4");
                byte[] u = SelfTest.unhex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c");
                long t0 = System.currentTimeMillis();
                SelfTest.eq("общий секрет", SelfTest.hex(X25519.scalarMult(k, u)),
                        "c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552");
                long one = System.currentTimeMillis() - t0;
                byte[] k2 = new byte[32];
                for (int i = 0; i < 32; i++) {
                    k2[i] = (byte) (i + 1);
                }
                SelfTest.eq("открытый ключ", SelfTest.hex(X25519.publicKey(k2)),
                        "07a37cbc142093c8b755dc1b10e86cb426374ad16aa853ed0bdfc0b2b86d1c7c");
                return "одно умножение " + one + " мс";
            }
        });
        t.add("Распаковка zlib (Inflate)", new SelfTest.Case() {
            public String run() throws Exception {
                byte[] z = SelfTest.unhex("78daf3cbcfce4c54303634b054b8d87861c3853d17f65dd87fb101486ebab01548efba"
                        + "b041c16f54cda89a5135a36a46d5d05d0d0099d44266");
                byte[] d = Inflate.zlib(z);
                SelfTest.eq("длина", String.valueOf(d.length), "1440");
                SelfTest.eq("sha256", SelfTest.hex(Sha256.hash(d, 0, d.length)),
                        "c7a8611adedc4fa6bf8560eb6b00f1efde3ecb6be6ffd4dda9dac4cd01892292");
                return null;
            }
        });
    }

    /** Справочник: каждая глава встроенной книги открывается и не пустая. */
    static void addBook(SelfTest t, final Book book) {
        t.add("Главы справочника открываются", new SelfTest.Case() {
            public String run() throws Exception {
                int n = book.chapters();
                SelfTest.check("в книге нет глав", n > 0);
                long bytes = 0;
                for (int i = 0; i < n; i++) {
                    String s = book.chapterText(i);
                    SelfTest.check("пустая глава " + (i + 1) + ": " + book.title(i), s != null && s.length() > 20);
                    bytes += s.length();
                }
                return n + " глав, " + bytes / 1024 + " К символов";
            }
        });
    }

    /** NokiaNet / NokiaChat: связь со шлюзом; для чатов - ещё бот. В конце соединение закрывается. */
    static void addGateway(SelfTest t, final GwUi ui, final boolean chat) {
        addGatewayChecks(t, ui, chat);
        t.add("Шлюз: закрыть соединение", new SelfTest.Case() {
            public String run() throws Exception {
                ui.closeAfterTest();
                return null;
            }
        });
    }

    private static void addGatewayChecks(SelfTest t, final GwUi ui, final boolean chat) {
        t.add("Шлюз: PING", new SelfTest.Case() {
            public String run() throws Exception {
                String r = ui.selfTestCall("PING");
                SelfTest.check("ответ: " + r, r.startsWith("PONG"));
                SelfTest.check("шлюз не сообщает размер ответа (нет полосы загрузки)", ui.sizesKnown());
                return r + ", размер заранее: да";
            }
        });
        if (chat) {
            t.add("Шлюз: бот Telegram (TG CHATS)", new SelfTest.Case() {
                public String run() throws Exception {
                    String r = ui.selfTestCall("TG CHATS");
                    SelfTest.check("ответ: " + r, r.startsWith("OK"));
                    int n = 0;
                    for (int i = 0; i < r.length(); i++) {
                        if (r.charAt(i) == '\n') {
                            n++;
                        }
                    }
                    return r.substring(0, r.indexOf('\n') < 0 ? r.length() : r.indexOf('\n')) + ", чатов " + n;
                }
            });
        }
    }
}
