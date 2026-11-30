package sprav;

import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.StringItem;

/** Инструменты и самопроверки, которые запускаются прямо на телефоне. */
final class Tools {

    static final String[] NAMES = {
        "ChaCha20: тест RFC 8439",
        "ChaCha20: скорость",
        "AES: тест FIPS-197",
        "AES: скорость",
        "AES: таблица S-box",
        "Кузнечик: тест RFC 7801",
        "Магма: тест RFC 8891",
        "ГОСТ: скорость",
        "Poly1305: тест RFC 8439",
        "ChaCha20-Poly1305: шифр и подделка",
        "SHA-256 и HMAC: тест и скорость",
        "Стрибог: тест RFC 6986",
        "PBKDF2 и HKDF: тест и время",
        "Диффи-Хеллман 2048: обмен ключами",
        "RSA-2048: проверка подписи",
        "RSA-2048: подпись (около минуты)",
        "X25519: обмен ключами",
        "Ed25519: подпись и проверка",
        "Сертификаты X.509: разбор и цепочка",
        "Случайные числа: взлом java.util.Random",
        "Случайные числа: энтропия с клавиш",
        "TLS 1.3: рукопожатие из RFC 8448",
        "Сторонний канал: PIN по времени",
        "Сторонний канал: ключ по шагам степени",
        "SHA-3 и SHAKE: тест и скорость",
        "scrypt, Argon2, BLAKE2b: тест и время",
        "ГОСТ: имитовставка и MGM",
        "AES: режимы ECB, CBC, CTR на картинке",
        "AES-CBC: атака оракула дополнения",
        "Графика: цвет, смешивание, 8 цветов",
        "Графика: линии и заливка",
        "Графика: спрайты",
        "Графика: 3D - каркас и z-буфер",
        "Графика: 3D через M3G (если есть)",
        "Графика: лучи, ray marching, path tracing",
        "Графика: анимация и кости",
        "Переполнение буфера: модель стека",
        "Графика: шум Перлина и текстуры",
        "Проверка интернета (HTTP)",
    };

    static final int NOISE = 37;

    /** Экраны трассировки и анимации - тоже Canvas, их открывает Main. */
    static final int RT = 34;
    static final int ANIM = 35;

    /** Первый пункт графики; пункты GFX0..GFX0+3 - экраны GfxCanvas, их открывает Main. */
    static final int GFX0 = 29;

    /** Картинка режимов AES - тоже Canvas, его открывает Main. */
    static final int MODES = 27;

    /** Этот пункт - не Form, а экран EntropyCanvas; его открывает Main. */
    static final int ENTROPY = 20;

    private static final String RFC8439_BLOCK =
            "10f1e7e4d13b5915500fdd1fa32071c4"
          + "c7d1f4c733c068030422aa9ac3d46c4e"
          + "d2826446079faa0914c2d705d98b02a2"
          + "b5129cd1de164eb9cbd083e8a2503c4e";

    private Tools() {
    }

    static Form run(int i) {
        switch (i) {
            case 0:
                return chachaVector();
            case 1:
                return chachaSpeed();
            case 2:
                return aesVector();
            case 3:
                return aesSpeed();
            case 4:
                return aesSbox();
            case 5:
                return kuzVector();
            case 6:
                return magmaVector();
            case 7:
                return gostSpeed();
            case 8:
                return polyVector();
            case 9:
                return aeadCheck();
            case 10:
                return shaCheck();
            case 11:
                return streebogCheck();
            case 12:
                return kdfCheck();
            case 13:
                return dhCheck();
            case 14:
                return rsaVerify();
            case 15:
                return rsaSign();
            case 16:
                return x25519Check();
            case 17:
                return ed25519Check();
            case 18:
                return certCheck();
            case 19:
                return randomBreak();
            case 21:
                return tls13Check();
            case 22:
                return pinTiming();
            case 23:
                return expTiming();
            case 24:
                return sha3Check();
            case 25:
                return pwCheck();
            case 26:
                return gostModes();
            case 36:
                return stackForm();
            case 38:
                return netForm();
            default:
                return paddingAttack();
        }
    }

    private static Form netForm() {
        Form f = new Form("Интернет");
        f.append(new StringItem(null, NetCheck.run()));
        return f;
    }

    private static Form stackForm() {
        Form f = new Form("Модель стека");
        f.append(new StringItem("Функция: ", "struct { char name[8]; int is_admin; } u; strcpy(u.name, ввод);\n\n"));
        f.append(new StringItem(null, StackSim.demo()));
        f.append(new StringItem("Вывод: ", "strcpy пишет, пока не кончится строка. Длинный ввод "
                + "портит соседние переменные, а дальше - адрес возврата."));
        return f;
    }

    private static String okBad(boolean b) {
        return b ? "верно" : "ОШИБКА";
    }

    private static Form sha3Check() {
        Form f = new Form("SHA-3");
        StringBuffer sb = new StringBuffer();
        byte[] abc = {'a', 'b', 'c'};
        byte[] h = Sha3.sha3_256(abc, 0, 3);
        sb.append("SHA3-256(\"abc\") = ").append(hex(h, 0, 8)).append("... ")
          .append(okBad(hex(h, 0, 32).equals(
                  "3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532"))).append('\n');
        Sha3 sh = Sha3.shake128();
        byte[] o = new byte[32];
        sh.squeeze(o, 0, 32);
        sb.append("SHAKE128(\"\", 32) = ").append(hex(o, 0, 8)).append("... ")
          .append(okBad(hex(o, 0, 32).equals(
                  "7f9c2ba4e88f827d616045507605853ed73b8093f6efbc88eb1a6eacfa66ef26"))).append('\n');
        // длинный выход SHAKE: любое число байт из одной губки
        Sha3 sh2 = Sha3.shake256();
        sh2.update(abc, 0, 3);
        byte[] lng = new byte[1000];
        sh2.squeeze(lng, 0, 1000);
        sb.append("SHAKE256(\"abc\"): 1000 байт, последние ").append(hex(lng, 992, 8)).append('\n');
        f.append(new StringItem("Тесты FIPS 202:\n", sb.toString()));
        byte[] d = new byte[16384];
        long t0 = System.currentTimeMillis();
        Sha3.sha3_256(d, 0, d.length);
        long t1 = System.currentTimeMillis();
        Sha256.hash(d, 0, d.length);
        long t2 = System.currentTimeMillis();
        Blake2b.hash(d, 32);
        long t3 = System.currentTimeMillis();
        f.append(new StringItem("Скорость (16 КБ):\n", "SHA3-256: " + rate(d.length, t1 - t0)
                + "\nSHA-256: " + rate(d.length, t2 - t1)
                + "\nBLAKE2b: " + rate(d.length, t3 - t2) + "\n"));
        f.append(new StringItem("Вывод: ", "Keccak работает с 64-битными словами; на 32-битном "
                + "телефоне это дороже, чем SHA-256 на 32-битных."));
        return f;
    }

    private static Form pwCheck() {
        Form f = new Form("scrypt и Argon2");
        StringBuffer sb = new StringBuffer();
        byte[] abc = {'a', 'b', 'c'};
        byte[] b2 = Blake2b.hash(abc, 64);
        sb.append("BLAKE2b-512(\"abc\") RFC 7693: ").append(okBad(hex(b2, 0, 64).equals(
                "ba80a53f981c4d0d6a2797b69f12f6e94c212f14685ac4b74b12bb6fdbffa2d1"
              + "7d87c5392aab792dc252d5de4533cc9518d38aa8dbf1925ab92386edd4009923"))).append('\n');
        long t0 = System.currentTimeMillis();
        byte[] sc = Scrypt.derive(new byte[0], new byte[0], 16, 1, 1, 64);
        long t1 = System.currentTimeMillis();
        sb.append("scrypt RFC 7914 (N=16): ").append(okBad(hex(sc, 0, 64).equals(
                "77d6576238657b203b19ca42c18a0497f16b4844e3074ae8dfdffa3fede21442"
              + "fcd0069ded0948f8326a753a0fc81f17e8d3e0fb2e0d3628cf35e20c38d18906")))
          .append(", ").append(t1 - t0).append(" мс\n");
        byte[] pwd = new byte[32];
        byte[] salt = new byte[16];
        byte[] sec = new byte[8];
        byte[] ad = new byte[12];
        for (int i = 0; i < 32; i++) {
            pwd[i] = 1;
            if (i < 16) {
                salt[i] = 2;
            }
            if (i < 8) {
                sec[i] = 3;
            }
            if (i < 12) {
                ad[i] = 4;
            }
        }
        t0 = System.currentTimeMillis();
        byte[] a2 = Argon2.hash(Argon2.ID, pwd, salt, sec, ad, 32, 3, 4, 32);
        t1 = System.currentTimeMillis();
        sb.append("Argon2id RFC 9106 (32 КиБ, 3 прохода): ").append(okBad(hex(a2, 0, 32).equals(
                "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659")))
          .append(", ").append(t1 - t0).append(" мс\n");
        f.append(new StringItem("Тесты:\n", sb.toString()));
        byte[] pw = {'n', 'o', 'k', 'i', 'a', '3', '1', '0', '9'};
        System.gc();
        long free0 = Runtime.getRuntime().freeMemory();
        t0 = System.currentTimeMillis();
        Scrypt.derive(pw, salt, 1024, 1, 1, 32);
        t1 = System.currentTimeMillis();
        Argon2.hash(Argon2.ID, pw, salt, null, null, 128, 1, 1, 32);
        long t2 = System.currentTimeMillis();
        f.append(new StringItem("Один пароль на телефоне:\n", "scrypt N=1024, r=1 (128 КБ): "
                + (t1 - t0) + " мс\nArgon2id 128 КиБ, 1 проход: " + (t2 - t1) + " мс\n"
                + "свободно памяти до: " + free0 / 1024 + " КБ\n"));
        f.append(new StringItem("Вывод: ", "время и память на один пароль - это и цена для "
                + "атакующего на каждую попытку. Сервер берёт 64 МБ и больше."));
        return f;
    }

    private static Form gostModes() {
        Form f = new Form("ГОСТ: MAC и MGM");
        StringBuffer sb = new StringBuffer();
        GostModes.Cipher k = GostModes.kuznechik(unhex(
                "8899aabbccddeeff0011223344556677fedcba98765432100123456789abcdef"));
        byte[] mk = unhex("1122334455667700ffeeddccbbaa998800112233445566778899aabbcceeff0a"
                + "112233445566778899aabbcceeff0a002233445566778899aabbcceeff0a0011");
        long t0 = System.currentTimeMillis();
        byte[] tk = GostModes.mac(k, mk, 8);
        long t1 = System.currentTimeMillis();
        sb.append("Кузнечик: ").append(hex(tk, 0, 8)).append(' ')
          .append(okBad(hex(tk, 0, 8).equals("336f4d296059fbe3"))).append(", ")
          .append(t1 - t0).append(" мс\n");
        GostModes.Cipher m = GostModes.magma(unhex(
                "ffeeddccbbaa99887766554433221100f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff"));
        byte[] tm = GostModes.mac(m, unhex(
                "92def06b3c130a59db54c704f8189d204a98fb2e67a8024c8912409b17b57e41"), 4);
        sb.append("Магма: ").append(hex(tm, 0, 4)).append(' ')
          .append(okBad(hex(tm, 0, 4).equals("154e7210"))).append('\n');
        f.append(new StringItem("Имитовставка ГОСТ Р 34.13-2015:\n", sb.toString()));
        sb = new StringBuffer();
        byte[] icn = unhex("1122334455667700ffeeddccbbaa9988");
        byte[] a = unhex("0202020202020202010101010101010104040404040404040303030303030303"
                + "ea0505050505050505");
        byte[] p = unhex("1122334455667700ffeeddccbbaa998800112233445566778899aabbcceeff0a"
                + "112233445566778899aabbcceeff0a002233445566778899aabbcceeff0a0011aabbcc");
        t0 = System.currentTimeMillis();
        byte[] sealed = GostModes.mgmSeal(k, icn, a, p, 16);
        t1 = System.currentTimeMillis();
        sb.append("Кузнечик, пример 1: тег ").append(hex(sealed, p.length, 4)).append("... ")
          .append(okBad(hex(sealed, p.length, 16).equals("cf5d656f40c34f5c46e8bb0e29fcdb4c")
                  && hex(sealed, 0, 4).equals("a9757b81"))).append(", ").append(t1 - t0).append(" мс\n");
        byte[] back = GostModes.mgmOpen(k, icn, a, sealed, 16);
        sb.append("расшифровка: ").append(okBad(back != null && hex(back, 0, back.length)
                .equals(hex(p, 0, p.length)))).append('\n');
        sealed[3] ^= 1;
        sb.append("испорченный шифртекст: ")
          .append(GostModes.mgmOpen(k, icn, a, sealed, 16) == null ? "отвергнут" : "ПРИНЯТ").append('\n');
        GostModes.Cipher m2 = GostModes.magma(unhex(
                "99aabbccddeeff0011223344556677fedcba98765432100123456789abcdef88"));
        byte[] s2 = GostModes.mgmSeal(m2, unhex("0077665544332211"), new byte[0],
                unhex("22334455667700ff"), 8);
        sb.append("Магма, пример 2: ").append(okBad(hex(s2, 0, 16)
                .equals("6a95e1426b259d4e334ee270450bec9e"))).append('\n');
        f.append(new StringItem("MGM, RFC 9058:\n", sb.toString()));
        return f;
    }

    private static Form paddingAttack() {
        Form f = new Form("Оракул дополнения");
        java.util.Random rnd = new java.util.Random(System.currentTimeMillis());
        byte[] key = new byte[16];
        byte[] iv = new byte[16];
        for (int i = 0; i < 16; i++) {
            key[i] = (byte) rnd.nextInt();
            iv[i] = (byte) rnd.nextInt();
        }
        byte[] msg;
        try {
            msg = "Пароль от сервера: correct horse".getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            msg = "server password: correct horse".getBytes();
        }
        PaddingOracle srv = new PaddingOracle(key);
        byte[] ct = srv.encrypt(iv, msg);
        f.append(new StringItem("Шифртекст: ", ct.length + " байт, " + ct.length / 16
                + " блоков; ключа у атакующего нет\n"));
        long t0 = System.currentTimeMillis();
        byte[] got = srv.attack(iv, ct);
        long t1 = System.currentTimeMillis();
        String text;
        try {
            text = got == null ? "не вышло" : new String(got, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            text = new String(got);
        }
        f.append(new StringItem("Расшифровано без ключа:\n", text + "\n"));
        f.append(new StringItem("Вопросов к серверу: ", srv.queries + " (в среднем ~128 на байт), "
                + (t1 - t0) + " мс\n"));
        PaddingOracle fixed = new PaddingOracle(key);
        byte[] mk = new byte[32];
        for (int i = 0; i < 32; i++) {
            mk[i] = (byte) rnd.nextInt();
        }
        fixed.enableEtm(mk);
        byte[] ct2 = fixed.encrypt(iv, msg);
        byte[] got2 = fixed.attack(iv, ct2);
        f.append(new StringItem("Сервер с encrypt-then-MAC: ", got2 == null
                ? "атака не удалась: все " + fixed.queries + " подделок отвергнуты до расшифровки\n"
                : "ОШИБКА: атака прошла\n"));
        f.append(new StringItem("Вывод: ", "один бит ответа «дополнение верное» раскрывает всё "
                + "сообщение. Нужен AEAD или MAC поверх шифртекста."));
        return f;
    }

    private static String digits(byte[] d) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < d.length; i++) {
            sb.append((char) ('0' + d[i]));
        }
        return sb.toString();
    }

    private static Form pinTiming() {
        Form f = new Form("PIN по времени");
        java.util.Random rnd = new java.util.Random(System.currentTimeMillis());
        byte[] pin = new byte[6];
        for (int i = 0; i < pin.length; i++) {
            pin[i] = (byte) ((rnd.nextInt() >>> 1) % 10);
        }
        long g = SideChannel.granularity();
        int work = Math.max(1, SideChannel.burnPerTick() / 2);     // символ ~ полтика
        long gap = Math.max(10, 4 * g);                              // разница на символ
        int reps = (int) (2 * gap);
        f.append(new StringItem("Таймер: ", "шаг " + g + " мс; проверка символа ~0,5 мс, "
                + reps + " проверок на замер\n"));
        long[] first = new long[10];
        long t0 = System.currentTimeMillis();
        byte[] got = SideChannel.attackPin(pin, work, reps, 5, true, first);
        long t1 = System.currentTimeMillis();
        StringBuffer sb = new StringBuffer();
        for (int d = 0; d < 10; d++) {
            sb.append(d).append(':').append(first[d]).append(d == 4 ? "\n" : "  ");
        }
        f.append(new StringItem("Замеры первой цифры, мс:\n", sb.toString() + "\n"));
        f.append(new StringItem("Ранний выход: ", "PIN " + digits(pin) + ", найден "
                + digits(got) + ", " + SideChannel.matches(pin, got) + " из 6 ("
                + (t1 - t0) / 1000 + " с, 60 попыток вместо миллиона)\n"));
        byte[] got2 = SideChannel.attackPin(pin, work, reps, 5, false, null);
        f.append(new StringItem("Постоянное время: ", "найден " + digits(got2) + ", "
                + SideChannel.matches(pin, got2) + " из 6 (случайно угадывается ~0,6)\n"));
        f.append(new StringItem("Вывод: ", "время ответа выдаёт, сколько символов совпало. "
                + "Секреты сравнивают без раннего выхода."));
        return f;
    }

    private static String bits(byte[] b, int n) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < n; i++) {
            sb.append(b[i >>> 3] >>> (7 - (i & 7)) & 1);
        }
        return sb.toString();
    }

    private static Form expTiming() {
        Form f = new Form("Ключ по шагам");
        byte[] nb = unhex(AsymVectors.RSA_N);
        int limbs = nb.length / 4;
        BigNat.Mod m = new BigNat.Mod(BigNat.fromBytes(nb, limbs));
        int[] base = BigNat.fromBytes(unhex(AsymVectors.DH_A), limbs);
        java.util.Random rnd = new java.util.Random(System.currentTimeMillis());
        byte[] exp = new byte[16];                                  // 128 бит «ключа»
        for (int i = 0; i < exp.length; i++) {
            exp[i] = (byte) rnd.nextInt();
        }
        exp[0] |= (byte) 0x80;
        int nbits = exp.length * 8;
        long g = SideChannel.granularity();
        int[] t = new int[limbs];
        long t0 = SideChannel.clock.now();
        for (int i = 0; i < 20; i++) {
            m.mul(base, base, t);
        }
        long t20 = Math.max(1, SideChannel.clock.now() - t0);
        int reps = (int) Math.min(200, Math.max(1, (4 * g * 20 + t20 - 1) / t20));
        f.append(new StringItem("Умножение 2048 бит: ", (t20 / 20) + " мс; шаг таймера " + g
                + " мс; повтор операций: " + reps + "\n"));
        int[] ref = m.pow(base, exp);
        int[][] res = new int[1][];
        long[] dur = SideChannel.trace(m, base, exp, reps, 3, false, res);   // 3 трассы, минимум
        int[] r1 = res[0];
        byte[] got = SideChannel.bitsFromTrace(dur, nbits);
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < 16; i++) {
            sb.append(dur[i]).append(' ');
        }
        f.append(new StringItem("Ключ, первые 32 бита:\n", bits(exp, 32) + "\n"));
        f.append(new StringItem("Длительность первых 16 шагов, мс:\n", sb.toString() + "\n"));
        f.append(new StringItem("Квадрат и умножение: ", "из трассы "
                + bits(got, 32) + "..., верно " + SideChannel.sameBits(exp, got, nbits)
                + " из " + nbits + " бит"
                + (BigNat.cmp(r1, ref, limbs) == 0 ? "" : " (ОШИБКА результата)") + "\n"));
        long[] dur2 = SideChannel.trace(m, base, exp, reps, 3, true, res);
        int[] r2 = res[0];
        byte[] got2 = SideChannel.bitsFromTrace(dur2, nbits);
        f.append(new StringItem("Лестница Монтгомери: ", "верно "
                + SideChannel.sameBits(exp, got2, nbits) + " из " + nbits
                + " бит (случайно ~" + nbits / 2 + ")"
                + (BigNat.cmp(r2, ref, limbs) == 0 ? ", результат совпал" : " (ОШИБКА результата)")
                + "\n"));
        f.append(new StringItem("Вывод: ", "ветвление по биту ключа видно по времени и питанию. "
                + "Лестница делает одно и то же на каждом бите."));
        return f;
    }

    private static String hsName(int type) {
        switch (type) {
            case 8: return "EncryptedExtensions";
            case 11: return "Certificate";
            case 15: return "CertificateVerify";
            case 20: return "Finished";
            default: return "тип " + type;
        }
    }

    /**
     * Рукопожатие TLS 1.3 из RFC 8448 по шагам нашим кодом: X25519, расписание
     * ключей на HKDF, расшифровка пакета сервера AES-128-GCM, проверка Finished.
     */
    private static Form tls13Check() {
        Form f = new Form("TLS 1.3");
        StringBuffer sb = new StringBuffer();
        long t0 = System.currentTimeMillis();
        byte[] ch = unhex(TlsVectors.CLIENT_HELLO);
        byte[] sh = unhex(TlsVectors.SERVER_HELLO);
        byte[] ecdhe = X25519.agree(unhex(TlsVectors.CLIENT_PRIV), unhex(TlsVectors.SERVER_PUB));
        long t1 = System.currentTimeMillis();
        sb.append("1. X25519: общий секрет ").append(hex(ecdhe, 0, 4)).append("... (")
          .append(t1 - t0).append(" мс)\n");
        byte[] helloHash = Tls13.hash(Tls13.concat(ch, sh));
        byte[][] s = Tls13.handshakeSecrets(ecdhe, helloHash);
        byte[][] sk = Tls13.trafficKeys(s[2]);
        long t2 = System.currentTimeMillis();
        sb.append("2. HKDF: секреты рукопожатия, ключ сервера ").append(hex(sk[0], 0, 4)).append("... (")
          .append(t2 - t1).append(" мс)\n");
        byte[] plain = Tls13.openRecord(sk[0], sk[1], 0, unhex(TlsVectors.SERVER_HS_RECORD));
        long t3 = System.currentTimeMillis();
        if (plain == null) {
            sb.append("3. AES-GCM: тег НЕ сошёлся\n");
            f.append(new StringItem("Итог: ", "ОШИБКА"));
            f.append(new StringItem("Шаги:\n", sb.toString()));
            return f;
        }
        sb.append("3. AES-GCM: пакет сервера расшифрован, ").append(plain.length).append(" байт (")
          .append(t3 - t2).append(" мс)\n");
        // разбор сообщений: тип (1 байт), длина (3 байта), тело
        byte[] transcript = Tls13.concat(ch, sh);
        byte[] finBody = null;
        byte[] beforeFin = null;
        int p = 0;
        int end = plain.length - 1;                 // последний байт - тип записи
        sb.append("   внутри:");
        while (p + 4 <= end) {
            int type = plain[p] & 0xFF;
            int len = ((plain[p + 1] & 0xFF) << 16) | ((plain[p + 2] & 0xFF) << 8) | (plain[p + 3] & 0xFF);
            byte[] msg = new byte[4 + len];
            System.arraycopy(plain, p, msg, 0, msg.length);
            sb.append(' ').append(hsName(type));
            if (type == 20) {
                beforeFin = transcript;
                finBody = new byte[len];
                System.arraycopy(msg, 4, finBody, 0, len);
            }
            transcript = Tls13.concat(transcript, msg);
            p += 4 + len;
        }
        sb.append('\n');
        boolean finOk = finBody != null
                && hex(Tls13.finished(s[2], Tls13.hash(beforeFin)), 0, 32).equals(hex(finBody, 0, 32));
        sb.append("4. Finished сервера: ").append(finOk ? "ВЕРЕН" : "НЕ СОШЁЛСЯ").append('\n');
        byte[] thFin = Tls13.hash(transcript);
        byte[] cap = Tls13.deriveSecret(s[3], "c ap traffic", thFin);
        byte[] sap = Tls13.deriveSecret(s[3], "s ap traffic", thFin);
        boolean apOk = hex(cap, 0, 32).equals(TlsVectors.C_AP_TRAFFIC)
                && hex(sap, 0, 32).equals(TlsVectors.S_AP_TRAFFIC);
        sb.append("5. Секреты прикладного трафика: ").append(apOk ? "КАК В RFC" : "ОШИБКА").append('\n');
        byte[][] ck = Tls13.trafficKeys(cap);
        byte[] app = Tls13.openRecord(ck[0], ck[1], 0, unhex(TlsVectors.CLIENT_APP_RECORD));
        sb.append("6. Данные клиента: ").append(app == null ? "НЕ РАСШИФРОВАНЫ"
                : (app.length - 1) + " байт расшифровано").append('\n');
        long t4 = System.currentTimeMillis();
        boolean all = finOk && apOk && app != null;
        f.append(new StringItem("Итог: ", all ? "РУКОПОЖАТИЕ ПРОЙДЕНО" : "ЕСТЬ ОШИБКИ"));
        f.append(new StringItem("Шаги:\n", sb.toString()));
        f.append(new StringItem("Всего: ", (t4 - t0) + " мс"));
        return f;
    }

    /** Предсказание java.util.Random по двум числам (перебор 65 536 вариантов). */
    private static Form randomBreak() {
        Form f = new Form("Взлом Random");
        java.util.Random rnd = new java.util.Random();     // зерно нам не известно
        int a = rnd.nextInt();
        int b = rnd.nextInt();
        long t0 = System.currentTimeMillis();
        long state = RandomBreak.recover(a, b);
        long dt = System.currentTimeMillis() - t0;
        f.append(new StringItem("Два числа от Random: ", a + ", " + b));
        if (state < 0) {
            f.append(new StringItem("Итог: ", "состояние не найдено"));
            return f;
        }
        f.append(new StringItem("Перебор: ", "65 536 вариантов, " + dt + " мс"));
        long[] st = {state};
        StringBuffer sb = new StringBuffer();
        int hits = 0;
        for (int i = 0; i < 5; i++) {
            int guess = RandomBreak.next(st);
            int real = rnd.nextInt();
            if (guess == real) {
                hits++;
            }
            sb.append(guess).append(guess == real ? "  = верно\n" : "  != " + real + "\n");
        }
        f.append(new StringItem("Предсказание:\n", sb.toString()));
        f.append(new StringItem("Итог: ", hits + " из 5 угадано"));
        f.append(new StringItem("Вывод: ", "java.util.Random нельзя использовать для ключей, "
                + "паролей, nonce и соли: по двум выходам видно всё будущее."));
        return f;
    }

    /** Текущее время телефона в UTC как ГГГГММДДччммсс. */
    static long nowUtc() {
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT"));
        c.setTime(new java.util.Date());
        return c.get(java.util.Calendar.YEAR) * 10000000000L
            + (c.get(java.util.Calendar.MONTH) + 1) * 100000000L
            + c.get(java.util.Calendar.DAY_OF_MONTH) * 1000000L
            + c.get(java.util.Calendar.HOUR_OF_DAY) * 10000L
            + c.get(java.util.Calendar.MINUTE) * 100L
            + c.get(java.util.Calendar.SECOND);
    }

    /** Две цепочки из CertVectors: разбор полей, проверка по часам телефона, подделка. */
    private static Form certCheck() {
        Form f = new Form("Сертификаты");
        long now = nowUtc();
        f.append(new StringItem("Часы телефона (UTC): ", String.valueOf(now)));
        String[][] chains = {
            {CertVectors.RSA_CA, CertVectors.LEAF1, "RSA-2048 -> Ed25519"},
            {CertVectors.ED_CA, CertVectors.LEAF2, "Ed25519 -> Ed25519"},
        };
        for (int k = 0; k < chains.length; k++) {
            long t0 = System.currentTimeMillis();
            X509 root = X509.parse(unhex(chains[k][0]));
            byte[] leafDer = unhex(chains[k][1]);
            X509 leaf = X509.parse(leafDer);
            java.util.Vector log = X509.validate(leaf, root, now, "nokia3109.example");
            long dt = System.currentTimeMillis() - t0;
            StringBuffer sb = new StringBuffer();
            sb.append("Кому: ").append(leaf.subject).append('\n');
            sb.append("Кто выдал: ").append(leaf.issuer).append('\n');
            sb.append("Срок: ").append(leaf.notBefore / 1000000).append(" - ").append(leaf.notAfter / 1000000).append('\n');
            sb.append("Имена: ").append(leaf.altNames.toString()).append('\n');
            for (int i = 0; i < log.size(); i++) {
                sb.append(log.elementAt(i)).append('\n');
            }
            leafDer[leafDer.length - 80] ^= 1;      // один байт у конца: подпись или расширения
            boolean rej = !X509.parse(leafDer).signedBy(root);
            sb.append(rej ? "Подделка отвергнута" : "ПОДДЕЛКА ПРИНЯТА!").append('\n');
            sb.append("Время: ").append(dt).append(" мс");
            f.append(new StringItem(chains[k][2] + ":\n", sb.toString()));
        }
        if (now < 20200101000000L) {
            f.append(new StringItem("Внимание: ", "часы телефона показывают дату раньше 2020 года, "
                    + "поэтому срок действия не проходит. Поставь правильную дату в настройках: "
                    + "проверка сертификатов зависит от часов."));
        }
        return f;
    }

    /** RFC 8032, раздел 7.1, TEST 1: пустое сообщение. Плюс своя подпись и подделка. */
    private static Form ed25519Check() {
        Form f = new Form("Ed25519");
        byte[] sk = unhex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60");
        String pkWant = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
        String sigWant = "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b";
        byte[] empty = new byte[0];
        long t0 = System.currentTimeMillis();
        byte[] pk = Ed25519.publicKey(sk);
        long t1 = System.currentTimeMillis();
        byte[] sig = Ed25519.sign(sk, empty);
        long t2 = System.currentTimeMillis();
        boolean ok = Ed25519.verify(pk, empty, sig);
        long t3 = System.currentTimeMillis();
        boolean pkOk = hex(pk, 0, 32).equals(pkWant);
        boolean sigOk = hex(sig, 0, 64).equals(sigWant);
        byte[] msg;
        try {
            msg = "Справочник Nokia 3109".getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            msg = new byte[1];
        }
        byte[] s2 = Ed25519.sign(sk, msg);
        boolean ok2 = Ed25519.verify(pk, msg, s2);
        s2[40] ^= 1;
        boolean rej = !Ed25519.verify(pk, msg, s2);
        f.append(new StringItem("Открытый ключ: ", pkOk ? "КАК В RFC 8032" : "ОШИБКА"));
        f.append(new StringItem("Подпись: ", sigOk ? "КАК В RFC 8032" : "ОШИБКА"));
        f.append(new StringItem("Проверка: ", ok && ok2 ? "ВЕРНА" : "НЕ ПРИНЯТА"));
        f.append(new StringItem("Подделка (1 бит): ", rej ? "ОТВЕРГНУТА" : "ПРИНЯТА!"));
        f.append(new StringItem("Открытый ключ: ", (t1 - t0) + " мс"));
        f.append(new StringItem("Подпись: ", (t2 - t1) + " мс"));
        f.append(new StringItem("Проверка: ", (t3 - t2) + " мс"));
        f.append(new StringItem("Сравни: ", "RSA-2048: подпись 20 с, проверка 0,3 с. "
                + "У Ed25519 подпись короче (64 байта против 256) и стойкость выше."));
        return f;
    }

    /** RFC 7748, раздел 6.1: ключи Алисы и Боба и их общий секрет. */
    private static Form x25519Check() {
        Form f = new Form("X25519");
        byte[] a = unhex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a");
        byte[] b = unhex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb");
        long t0 = System.currentTimeMillis();
        byte[] pa = X25519.publicKey(a);
        long t1 = System.currentTimeMillis();
        byte[] pb = X25519.publicKey(b);
        byte[] ka = X25519.scalarMult(a, pb);
        byte[] kb = X25519.scalarMult(b, pa);
        long t2 = System.currentTimeMillis();
        boolean pubOk = hex(pa, 0, 32).equals("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
                && hex(pb, 0, 32).equals("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f");
        boolean kOk = hex(ka, 0, 32).equals("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")
                && hex(kb, 0, 32).equals(hex(ka, 0, 32));
        f.append(new StringItem("Открытые ключи: ", pubOk ? "КАК В RFC 7748" : "ОШИБКА"));
        f.append(new StringItem("Общий секрет: ", kOk ? "РАВЕН У ОБОИХ И КАК В RFC" : "ОШИБКА"));
        f.append(new StringItem("Секрет (начало):\n", hex(ka, 0, 16)));
        f.append(new StringItem("Один открытый ключ: ", (t1 - t0) + " мс"));
        f.append(new StringItem("Весь обмен (4 умножения точки): ", (t2 - t0) + " мс"));
        f.append(new StringItem("Сравни: ", "Диффи-Хеллман 2048 в соседнем пункте. "
                + "Стойкость X25519 около 128 бит - выше, чем у DH 2048 (около 112 бит), "
                + "а числа в 8 раз короче."));
        return f;
    }

    /** Алиса и Боб в группе 14 (RFC 3526); ожидание посчитано pow() в Python. */
    private static Form dhCheck() {
        Form f = new Form("Диффи-Хеллман");
        byte[] a = unhex(AsymVectors.DH_A);
        byte[] b = unhex(AsymVectors.DH_B);
        long t0 = System.currentTimeMillis();
        byte[] pa = Dh.publicKey(a);
        long t1 = System.currentTimeMillis();
        byte[] pb = Dh.publicKey(b);
        byte[] sa = Dh.shared(pb, a);
        byte[] sb = Dh.shared(pa, b);
        long t2 = System.currentTimeMillis();
        boolean same = hex(sa, 0, 256).equals(hex(sb, 0, 256));
        boolean ok = hex(sa, 0, 256).equals(AsymVectors.DH_SHARED);
        f.append(new StringItem("Секреты Алисы и Боба: ", same ? "РАВНЫ" : "РАЗНЫЕ"));
        f.append(new StringItem("С эталоном: ", ok ? "СОВПАДАЕТ" : "ОШИБКА"));
        f.append(new StringItem("Общий секрет (начало):\n", hex(sa, 0, 16)));
        f.append(new StringItem("Один открытый ключ: ", (t1 - t0) + " мс"));
        f.append(new StringItem("Всё (4 возведения в степень): ", (t2 - t0) + " мс"));
        f.append(new StringItem("Дальше: ", "секрет не используют как ключ напрямую, из него выводят ключи через HKDF."));
        return f;
    }

    /** Проверка подписи, сделанной OpenSSL: e = 65537, это 17 умножений. */
    private static Form rsaVerify() {
        Form f = new Form("RSA: проверка");
        byte[] n = unhex(AsymVectors.RSA_N);
        byte[] e = unhex(AsymVectors.RSA_E);
        byte[] msg = unhex(AsymVectors.RSA_MSG);
        byte[] sig = unhex(AsymVectors.RSA_SIG);
        long t0 = System.currentTimeMillis();
        boolean ok = Rsa.verify(n, e, msg, sig);
        long dt = System.currentTimeMillis() - t0;
        sig[100] ^= 1;
        boolean rej = !Rsa.verify(n, e, msg, sig);
        try {
            f.append(new StringItem("Сообщение: ", new String(msg, "UTF-8")));
        } catch (java.io.UnsupportedEncodingException ex) {
            // не важно
        }
        f.append(new StringItem("Подпись OpenSSL: ", ok ? "ВЕРНА" : "НЕ ПРИНЯТА"));
        f.append(new StringItem("Испорченная подпись: ", rej ? "ОТВЕРГНУТА" : "ПРИНЯТА!"));
        f.append(new StringItem("Время проверки: ", dt + " мс"));
        f.append(new StringItem("Ключ: ", "учебный, опубликован в справочнике. Только для проверки кода."));
        return f;
    }

    /** Подпись закрытым ключом: d 2048 бит, около 3000 умножений по модулю. */
    private static Form rsaSign() {
        Form f = new Form("RSA: подпись");
        byte[] n = unhex(AsymVectors.RSA_N);
        byte[] d = unhex(AsymVectors.RSA_D);
        byte[] msg = unhex(AsymVectors.RSA_MSG);
        long t0 = System.currentTimeMillis();
        byte[] sig = Rsa.sign(n, d, msg);
        long dt = System.currentTimeMillis() - t0;
        boolean ok = hex(sig, 0, sig.length).equals(AsymVectors.RSA_SIG);
        f.append(new StringItem("Подпись: ", ok ? "ТОЧНО КАК У OPENSSL" : "ОТЛИЧАЕТСЯ"));
        f.append(new StringItem("Время подписи: ", dt + " мс"));
        f.append(new StringItem("Почему так долго: ", "закрытый показатель d длиной 2048 бит: "
                + "около 2048 возведений в квадрат и 1000 умножений чисел по 2048 бит. "
                + "Проверка с e = 65537 - всего 17 умножений. Китайская теорема об остатках "
                + "ускорила бы подпись примерно в 4 раза."));
        return f;
    }

    /**
     * PBKDF2: ожидание посчитано hashlib.pbkdf2_hmac. HKDF: пример 1 из
     * RFC 5869 (то же значение выдаёт openssl kdf).
     */
    private static Form kdfCheck() {
        Form f = new Form("PBKDF2 и HKDF");
        try {
            long t0 = System.currentTimeMillis();
            byte[] dk = Kdf.pbkdf2("password".getBytes("UTF-8"), "salt".getBytes("UTF-8"), 1000, 32);
            long dt = System.currentTimeMillis() - t0;
            boolean pb = hex(dk, 0, 32).equals("632c2812e46d4604102ba7618e9d6d7d2f8128f6266b4a03264d2a0460b7dcb3");
            f.append(new StringItem("PBKDF2, 1000 итераций: ", pb ? "OK" : "ОШИБКА"));
            f.append(new StringItem("Время на телефоне: ", dt + " мс"));
            f.append(new StringItem("Перебор: ", "одна проверка пароля здесь стоит " + dt
                    + " мс. Современная видеокарта проверяет такие пароли порядка"
                    + " миллионов в секунду, поэтому в реальных системах итераций сотни тысяч."));
        } catch (java.io.UnsupportedEncodingException e) {
            f.append("UTF-8 не поддерживается");
            return f;
        }
        byte[] ikm = new byte[22];
        for (int i = 0; i < 22; i++) {
            ikm[i] = 0x0b;
        }
        byte[] salt = new byte[13];
        for (int i = 0; i < 13; i++) {
            salt[i] = (byte) i;
        }
        byte[] info = new byte[10];
        for (int i = 0; i < 10; i++) {
            info[i] = (byte) (0xf0 + i);
        }
        byte[] okm = Kdf.hkdf(salt, ikm, info, 42);
        boolean hk = hex(okm, 0, 42).equals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56"
                + "ecc4c5bf34007208d5b887185865");
        f.append(new StringItem("HKDF, RFC 5869 #1: ", hk ? "OK" : "ОШИБКА"));
        return f;
    }

    /**
     * Пример 1 из RFC 6986: 63 цифры «0123456789...». Хеши здесь в порядке
     * байтов памяти; в RFC те же числа записаны задом наперёд.
     */
    private static Form streebogCheck() {
        Form f = new Form("Стрибог RFC 6986");
        byte[] m = new byte[63];
        for (int i = 0; i < 63; i++) {
            m[i] = (byte) ('0' + i % 10);
        }
        long t0 = System.currentTimeMillis();
        String h512 = hex(Streebog.hash(512, m, 0, 63), 0, 64);
        String h256 = hex(Streebog.hash(256, m, 0, 63), 0, 32);
        long dt = System.currentTimeMillis() - t0;
        boolean ok512 = h512.equals("1b54d01a4af5b9d5cc3d86d68d285462b19abc2475222f35c085122be4ba1ffa"
                + "00ad30f8767b3a82384c6574f024c311e2a481332b08ef7f41797891c1646f48");
        boolean ok256 = h256.equals("9d151eefd8590b89daa6ba6cb74af9275dd051026bb149a452fd84e5e57b5500");
        f.append(new StringItem("Сообщение: ", new String(m)));
        f.append(new StringItem("512 бит: ", ok512 ? "СОВПАДАЕТ" : "ОШИБКА"));
        f.append(new StringItem("256 бит: ", ok256 ? "СОВПАДАЕТ" : "ОШИБКА"));
        f.append(new StringItem("256 бит, как в памяти:\n", h256.substring(0, 32) + "\n" + h256.substring(32)));
        f.append(new StringItem("Время двух хешей: ", dt + " мс"));
        byte[] big = new byte[4096];
        t0 = System.currentTimeMillis();
        Streebog.hash(256, big, 0, big.length);
        f.append(new StringItem("4 КБ (256 бит): ", (System.currentTimeMillis() - t0) + " мс"));
        return f;
    }

    /** Значения посчитаны hashlib/hmac Python; HMAC - пример 1 из RFC 4231. */
    private static Form shaCheck() {
        Form f = new Form("SHA-256 и HMAC");
        String[][] v = {
            {"", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"},
            {"abc", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"},
            {"Справочник Nokia 3109", "3f4e3f76a82b378a478fe6a54c4e445aa44ddea0dea0847a39f4a920d84b6a6b"},
        };
        boolean all = true;
        try {
            for (int i = 0; i < v.length; i++) {
                byte[] m = v[i][0].getBytes("UTF-8");
                String got = hex(Sha256.hash(m, 0, m.length), 0, 32);
                boolean ok = got.equals(v[i][1]);
                all = all && ok;
                f.append(new StringItem("\"" + v[i][0] + "\": ", ok ? "OK" : "ОШИБКА"));
            }
            byte[] key = new byte[20];
            for (int i = 0; i < 20; i++) {
                key[i] = 0x0b;
            }
            byte[] data = "Hi There".getBytes("UTF-8");
            boolean hm = hex(Sha256.hmac(key, data, 0, data.length), 0, 32)
                    .equals("b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7");
            all = all && hm;
            f.append(new StringItem("HMAC RFC 4231 #1: ", hm ? "OK" : "ОШИБКА"));
        } catch (java.io.UnsupportedEncodingException e) {
            f.append("UTF-8 не поддерживается");
            return f;
        }
        byte[] big = new byte[16384];
        long t0 = System.currentTimeMillis();
        Sha256.hash(big, 0, big.length);
        long dt = System.currentTimeMillis() - t0;
        if (dt == 0) {
            dt = 1;
        }
        f.append(new StringItem("Итог: ", all ? "ВСЁ СОВПАДАЕТ" : "ЕСТЬ ОШИБКИ"));
        f.append(new StringItem("Скорость: ", "16 КБ за " + dt + " мс, " + (16384L * 1000 / dt / 1024) + " КБ/с"));
        return f;
    }

    /** RFC 8439, раздел 2.5.2: ключ, сообщение 34 байта и тег. */
    private static Form polyVector() {
        Form f = new Form("Poly1305 RFC 8439");
        byte[] key = unhex("85d6be7857556d337f4452fe42d506a80103808afb0db2fd4abff6af4149f51b");
        byte[] msg = unhex("43727970746f6772617068696320466f72756d2052657365617263682047726f7570");
        long t0 = System.currentTimeMillis();
        byte[] tag = Poly1305.mac(key, msg, 0, msg.length);
        long dt = System.currentTimeMillis() - t0;
        boolean ok = hex(tag, 0, 16).equals("a8061dc1305136c6c22b8baf0c0127a9");
        f.append(new StringItem("Итог: ", ok ? "СОВПАДАЕТ с RFC" : "ОШИБКА"));
        f.append(new StringItem("Сообщение: ", new String(msg)));
        f.append(new StringItem("Тег:\n", hex(tag, 0, 8) + "\n" + hex(tag, 8, 8)));
        byte[] big = new byte[4096];
        t0 = System.currentTimeMillis();
        Poly1305.mac(key, big, 0, big.length);
        long bt = System.currentTimeMillis() - t0;
        f.append(new StringItem("Время: ", dt + " мс; 4 КБ за " + bt + " мс"));
        return f;
    }

    /**
     * Свой вектор (ожидание посчитано эталоном, проверенным по RFC 8439):
     * шифрование, расшифровка и попытка подделать один бит.
     */
    private static Form aeadCheck() {
        Form f = new Form("ChaCha20-Poly1305");
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) {
            key[i] = (byte) i;
        }
        byte[] nonce = unhex("070000004041424344454647");
        byte[] aad;
        byte[] pt;
        try {
            aad = "Nokia 3109".getBytes("UTF-8");
            pt = "Привет, справочник!".getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            f.append("UTF-8 не поддерживается");
            return f;
        }
        long t0 = System.currentTimeMillis();
        byte[] sealed = ChaChaPoly.seal(key, nonce, aad, pt);
        byte[] back = ChaChaPoly.open(key, nonce, aad, sealed);
        long dt = System.currentTimeMillis() - t0;
        String ct = hex(sealed, 0, sealed.length - 16);
        String tag = hex(sealed, sealed.length - 16, 16);
        boolean ok = ct.equals("9973a0a2c1f9bc72495c9cb55a529c2e45566c57e848fa78c8d629e7879e7c421215ab")
                && tag.equals("077284aad55e1c3112f74191a5a644f4");
        boolean roundTrip = back != null && hex(back, 0, back.length).equals(hex(pt, 0, pt.length));
        byte[] forged = new byte[sealed.length];     // в CLDC у массивов нет clone()
        System.arraycopy(sealed, 0, forged, 0, sealed.length);
        forged[3] ^= 1;
        boolean rejected = ChaChaPoly.open(key, nonce, aad, forged) == null;
        f.append(new StringItem("Шифр и тег: ", ok ? "СОВПАДАЮТ с эталоном" : "ОШИБКА"));
        f.append(new StringItem("Расшифровка: ", roundTrip ? "OK" : "ОШИБКА"));
        f.append(new StringItem("Подделка (1 бит): ", rejected ? "ОТВЕРГНУТА" : "ПРОПУЩЕНА!"));
        try {
            f.append(new StringItem("Текст: ", back == null ? "-" : new String(back, "UTF-8")));
        } catch (java.io.UnsupportedEncodingException e) {
            // уже проверено выше
        }
        f.append(new StringItem("Тег:\n", tag.substring(0, 16) + "\n" + tag.substring(16)));
        f.append(new StringItem("Время: ", dt + " мс"));
        return f;
    }

    static String hex(byte[] b, int off, int n) {
        StringBuffer sb = new StringBuffer(n * 2);
        for (int i = 0; i < n; i++) {
            int v = b[off + i] & 0xff;
            sb.append("0123456789abcdef".charAt(v >>> 4));
            sb.append("0123456789abcdef".charAt(v & 15));
        }
        return sb.toString();
    }

    private static byte[] rfcKey() {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) {
            key[i] = (byte) i;
        }
        return key;
    }

    private static byte[] rfcNonce() {
        return new byte[] {0, 0, 0, 9, 0, 0, 0, 0x4a, 0, 0, 0, 0};
    }

    private static Form chachaVector() {
        Form f = new Form("ChaCha20 RFC 8439");
        byte[] out = new byte[64];
        long t0 = System.currentTimeMillis();
        ChaCha20.block(rfcKey(), 1, rfcNonce(), out);
        long dt = System.currentTimeMillis() - t0;
        String got = hex(out, 0, 64);
        boolean ok = got.equals(RFC8439_BLOCK);
        f.append(new StringItem("Итог: ", ok ? "СОВПАДАЕТ с RFC" : "ОШИБКА"));
        f.append(new StringItem("Ключ: ", "00 01 02 ... 1f"));
        f.append(new StringItem("Nonce: ", "000000090000004a00000000"));
        f.append(new StringItem("Счётчик: ", "1"));
        StringBuffer lines = new StringBuffer();
        for (int i = 0; i < 64; i += 8) {
            lines.append(hex(out, i, 8)).append('\n');
        }
        f.append(new StringItem("Блок:\n", lines.toString()));
        f.append(new StringItem("Время: ", dt + " мс"));
        return f;
    }

    private static Form chachaSpeed() {
        Form f = new Form("ChaCha20 скорость");
        byte[] buf = new byte[16384];
        long t0 = System.currentTimeMillis();
        ChaCha20.xor(rfcKey(), 1, rfcNonce(), buf, 0, buf.length);
        long dt = System.currentTimeMillis() - t0;
        if (dt == 0) {
            dt = 1;
        }
        long kbs = buf.length * 1000L / dt / 1024;
        f.append(new StringItem("Объём: ", "16 КБ"));
        f.append(new StringItem("Время: ", dt + " мс"));
        f.append(new StringItem("Скорость: ", kbs + " КБ/с"));
        f.append(new StringItem("Для сравнения: ",
                "EDGE на практике даёт 10-25 КБ/с. "
                + (kbs > 25 ? "Шифрование быстрее сети."
                            : "Шифрование медленнее сети.")));
        return f;
    }

    private static final String[] AES_KEYS = {
        "000102030405060708090a0b0c0d0e0f",
        "000102030405060708090a0b0c0d0e0f1011121314151617",
        "000102030405060708090a0b0c0d0e0f"
            + "101112131415161718191a1b1c1d1e1f",
    };

    private static final String[] AES_CT = {
        "69c4e0d86a7b0430d8cdb78070b4c55a",
        "dda97ca4864cdfe06eaf70a0ec0d7191",
        "8ea2b7ca516745bfeafc49904b496089",
    };

    static byte[] unhex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        }
        return b;
    }

    private static Form aesVector() {
        Form f = new Form("AES FIPS-197");
        byte[] pt = unhex("00112233445566778899aabbccddeeff");
        boolean all = true;
        StringBuffer sb = new StringBuffer();
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < 3; k++) {
            byte[] w = AES.expand(unhex(AES_KEYS[k]));
            byte[] ct = new byte[16];
            byte[] back = new byte[16];
            AES.encrypt(w, pt, ct);
            AES.decrypt(w, ct, back);
            boolean e = hex(ct, 0, 16).equals(AES_CT[k]);
            boolean d = hex(back, 0, 16).equals(hex(pt, 0, 16));
            all = all && e && d;
            sb.append("AES-").append(AES_KEYS[k].length() * 4).append(": ")
              .append(e ? "шифр OK" : "шифр ОШИБКА").append(", ")
              .append(d ? "расш. OK" : "расш. ОШИБКА").append('\n')
              .append(hex(ct, 0, 8)).append('\n')
              .append(hex(ct, 8, 8)).append('\n');
        }
        long dt = System.currentTimeMillis() - t0;
        f.append(new StringItem("Итог: ", all ? "СОВПАДАЕТ с FIPS-197" : "ОШИБКА"));
        f.append(new StringItem("Текст: ", "00112233...eeff"));
        f.append(new StringItem("Ключ: ", "00 01 02 ... (16, 24, 32 байта)"));
        f.append(new StringItem("Шифртексты:\n", sb.toString()));
        f.append(new StringItem("Время: ", dt + " мс"));
        return f;
    }

    private static Form aesSpeed() {
        Form f = new Form("AES скорость");
        byte[] w = AES.expand(unhex(AES_KEYS[0]));
        byte[] buf = new byte[4096];
        long t0 = System.currentTimeMillis();
        for (int off = 0; off < buf.length; off += 16) {
            byte[] blk = new byte[16];
            System.arraycopy(buf, off, blk, 0, 16);
            AES.encrypt(w, blk, blk);
            System.arraycopy(blk, 0, buf, off, 16);
        }
        long dt = System.currentTimeMillis() - t0;
        if (dt == 0) {
            dt = 1;
        }
        long bs = buf.length * 1000L / dt;
        f.append(new StringItem("Объём: ", "4 КБ, AES-128"));
        f.append(new StringItem("Время: ", dt + " мс"));
        f.append(new StringItem("Скорость: ", bs / 1024 + "." + (bs % 1024) * 10 / 1024 + " КБ/с"));
        f.append(new StringItem("Почему медленно: ",
                "учебный код умножает в поле GF(2^8) циклом. "
                + "Быстрые версии берут готовые таблицы, "
                + "но тогда появляется утечка через кэш. "
                + "Сравни с ChaCha20 в соседнем пункте."));
        return f;
    }

    private static Form aesSbox() {
        Form f = new Form("AES S-box");
        long t0 = System.currentTimeMillis();
        int check = 0;
        for (int i = 0; i < 256; i++) {
            check = check * 31 + (AES.SBOX[i] & 0xff);
        }
        StringBuffer sb = new StringBuffer();
        for (int r = 0; r < 16; r++) {
            sb.append("0123456789abcdef".charAt(r)).append(": ");
            sb.append(hex(AES.SBOX, 16 * r, 8)).append('\n');
            sb.append("   ").append(hex(AES.SBOX, 16 * r + 8, 8)).append('\n');
        }
        long dt = System.currentTimeMillis() - t0;
        boolean ok = (AES.SBOX[0] & 0xff) == 0x63 && (AES.SBOX[0x53] & 0xff) == 0xed
                && (AES.INV[0x63] & 0xff) == 0;
        f.append(new StringItem("Проверка: ", ok ? "S(00)=63, S(53)=ed: OK" : "ОШИБКА"));
        f.append(new StringItem("Как читать: ",
                "строка это старшая цифра байта, позиция в строке младшая. "
                + "Таблица вычислена на телефоне: обратный элемент в GF(2^8) "
                + "и аффинное преобразование."));
        f.append(new StringItem("S-box:\n", sb.toString()));
        f.append(new StringItem("Контрольная сумма: ", Integer.toHexString(check)));
        f.append(new StringItem("Время вывода: ", dt + " мс"));
        return f;
    }

    private static final String KUZ_KEY =
            "8899aabbccddeeff0011223344556677fedcba98765432100123456789abcdef";
    private static final String KUZ_PT = "1122334455667700ffeeddccbbaa9988";
    private static final String KUZ_CT = "7f679d90bebc24305a468d42b9d4edcd";
    private static final String MAGMA_KEY =
            "ffeeddccbbaa99887766554433221100f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff";
    private static final String MAGMA_PT = "fedcba9876543210";
    private static final String MAGMA_CT = "4ee901e5c2d8ca3d";

    private static Form kuzVector() {
        Form f = new Form("Кузнечик RFC 7801");
        long t0 = System.currentTimeMillis();
        byte[][] k = Kuznechik.expand(unhex(KUZ_KEY));
        long t1 = System.currentTimeMillis();
        byte[] ct = new byte[16];
        Kuznechik.encrypt(k, unhex(KUZ_PT), ct);
        byte[] back = new byte[16];
        Kuznechik.decrypt(k, ct, back);
        long t2 = System.currentTimeMillis();
        boolean keysOk = hex(k[9], 0, 16).equals("72e9dd7416bcf45b755dbaa88e4a4043");
        boolean e = hex(ct, 0, 16).equals(KUZ_CT);
        boolean d = hex(back, 0, 16).equals(KUZ_PT);
        f.append(new StringItem("Итог: ", keysOk && e && d ? "СОВПАДАЕТ с RFC" : "ОШИБКА"));
        f.append(new StringItem("Ключи раундов: ", keysOk ? "K_10 OK" : "K_10 ОШИБКА"));
        f.append(new StringItem("Шифрование: ", e ? "OK" : "ОШИБКА"));
        f.append(new StringItem("Расшифровка: ", d ? "OK" : "ОШИБКА"));
        f.append(new StringItem("Шифртекст:\n", hex(ct, 0, 8) + "\n" + hex(ct, 8, 8)));
        f.append(new StringItem("Расписание ключа: ", (t1 - t0) + " мс"));
        f.append(new StringItem("Блок туда и обратно: ", (t2 - t1) + " мс"));
        return f;
    }

    private static Form magmaVector() {
        Form f = new Form("Магма RFC 8891");
        int[] k = Magma.expand(unhex(MAGMA_KEY));
        long t0 = System.currentTimeMillis();
        byte[] ct = new byte[8];
        Magma.encrypt(k, unhex(MAGMA_PT), ct);
        byte[] back = new byte[8];
        Magma.decrypt(k, ct, back);
        long dt = System.currentTimeMillis() - t0;
        boolean t = Magma.t(0xfdb97531) == 0x2a196f34;
        boolean g = Magma.g(0x87654321, 0xfedcba98) == 0xfdcbc20c;
        boolean e = hex(ct, 0, 8).equals(MAGMA_CT);
        boolean d = hex(back, 0, 8).equals(MAGMA_PT);
        f.append(new StringItem("Итог: ", t && g && e && d ? "СОВПАДАЕТ с RFC" : "ОШИБКА"));
        f.append(new StringItem("t(fdb97531): ", t ? "2a196f34 OK" : "ОШИБКА"));
        f.append(new StringItem("g[87654321](fedcba98): ", g ? "fdcbc20c OK" : "ОШИБКА"));
        f.append(new StringItem("Шифрование: ", e ? "OK" : "ОШИБКА"));
        f.append(new StringItem("Расшифровка: ", d ? "OK" : "ОШИБКА"));
        f.append(new StringItem("Шифртекст: ", hex(ct, 0, 8)));
        f.append(new StringItem("Время: ", dt + " мс"));
        return f;
    }

    private static String rate(int bytes, long ms) {
        if (ms == 0) {
            ms = 1;
        }
        long bs = bytes * 1000L / ms;
        return bs / 1024 + "." + (bs % 1024) * 10 / 1024 + " КБ/с (" + ms + " мс)";
    }

    private static Form gostSpeed() {
        Form f = new Form("ГОСТ скорость");
        byte[][] kk = Kuznechik.expand(unhex(KUZ_KEY));
        byte[] blk = new byte[16];
        long t0 = System.currentTimeMillis();
        for (int n = 0; n < 64; n++) {
            Kuznechik.encrypt(kk, blk, blk);
        }
        long kms = System.currentTimeMillis() - t0;
        int[] mk = Magma.expand(unhex(MAGMA_KEY));
        byte[] b8 = new byte[8];
        t0 = System.currentTimeMillis();
        for (int n = 0; n < 512; n++) {
            Magma.encrypt(mk, b8, b8);
        }
        long mms = System.currentTimeMillis() - t0;
        f.append(new StringItem("Кузнечик, 1 КБ: ", rate(1024, kms)));
        f.append(new StringItem("Магма, 4 КБ: ", rate(4096, mms)));
        f.append(new StringItem("Пояснение: ",
                "учебный Кузнечик делает 16 шагов R на раунд, это 256 обращений "
                + "к таблице умножения. Быстрые версии сводят раунд к 16 таблицам "
                + "по 4 КБ (всего 64 КБ). Магма работает с 32-битными словами "
                + "и на этом процессоре заметно быстрее."));
        return f;
    }
}
