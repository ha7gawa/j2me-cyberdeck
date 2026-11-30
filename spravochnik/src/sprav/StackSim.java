package sprav;

/**
 * Модель кадра стека 32-битной программы на C для главы «Уязвимости памяти».
 * Байты кадра снизу вверх: name[8], is_admin (4), [канарейка (4)], сохранённый
 * указатель кадра (4), адрес возврата (4). strcpy копирует строку и ноль без проверки длины.
 * Числа - little-endian, как на x86 и ARM.
 */
final class StackSim {

    final boolean canary;
    final byte[] mem;
    final int offAdmin = 8;
    final int offCanary;
    final int offFp;
    final int offRet;
    final int canaryValue;

    StackSim(boolean canary, int canaryValue) {
        this.canary = canary;
        this.canaryValue = canaryValue;
        offCanary = canary ? 12 : -1;
        offFp = canary ? 16 : 12;
        offRet = offFp + 4;
        mem = new byte[offRet + 4 + 8];                 // и немного кадра вызывающей функции
        put(offAdmin, 0);
        if (canary) {
            put(offCanary, canaryValue);
        }
        put(offFp, 0x0012FF80);
        put(offRet, 0x00401A2C);                         // настоящий адрес возврата в main
        put(offRet + 4, 0x11111111);
        put(offRet + 8, 0x22222222);
    }

    void put(int off, int v) {
        for (int i = 0; i < 4; i++) {
            mem[off + i] = (byte) (v >>> (8 * i));
        }
    }

    int get(int off) {
        int v = 0;
        for (int i = 3; i >= 0; i--) {
            v = (v << 8) | (mem[off + i] & 0xFF);
        }
        return v;
    }

    /** strcpy(name, s): байты строки и завершающий 0 подряд, сколько бы их ни было. */
    void strcpy(String s) {
        for (int i = 0; i < s.length() && i < mem.length; i++) {
            mem[i] = (byte) s.charAt(i);
        }
        if (s.length() < mem.length) {
            mem[s.length()] = 0;
        }
    }

    static String hex8(int v) {
        String h = Integer.toHexString(v);
        while (h.length() < 8) {
            h = "0" + h;
        }
        return "0x" + h;
    }

    /** Кадр сверху вниз, как его рисуют в учебниках. */
    String dump() {
        StringBuffer sb = new StringBuffer();
        sb.append("+").append(offRet).append(" адрес возврата ").append(hex8(get(offRet))).append('\n');
        sb.append("+").append(offFp).append(" сохр. кадр    ").append(hex8(get(offFp))).append('\n');
        if (canary) {
            sb.append("+").append(offCanary).append(" канарейка     ").append(hex8(get(offCanary))).append('\n');
        }
        sb.append("+8 is_admin      ").append(hex8(get(offAdmin))).append('\n');
        sb.append("+0 name: ");
        for (int i = 0; i < 8; i++) {
            int c = mem[i] & 0xFF;
            sb.append(c >= 32 && c < 127 ? String.valueOf((char) c) : ".");
        }
        sb.append('\n');
        return sb.toString();
    }

    /** Что произойдёт при выходе из функции. */
    String verdict() {
        if (canary && get(offCanary) != canaryValue) {
            return "канарейка испорчена: *** stack smashing detected ***, программа остановлена";
        }
        int ret = get(offRet);
        if (ret != 0x00401A2C) {
            return "ret прыгнет по адресу " + hex8(ret) + " - его выбрал атакующий";
        }
        int adm = get(offAdmin);
        return adm != 0 ? "is_admin = " + adm + " - доступ администратора без пароля"
                : "всё в порядке, вернёмся в main";
    }

    static String demo() {
        StringBuffer sb = new StringBuffer();
        String[] inputs = {"alice", "AAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAAAAAAAA"};
        boolean[] can = {false, false, false, true};
        for (int k = 0; k < inputs.length; k++) {
            StackSim s = new StackSim(can[k], 0x5AC3E19F);
            s.strcpy(inputs[k]);
            sb.append(k + 1).append(". ввод ").append(inputs[k].length()).append(" симв.")
              .append(can[k] ? ", канарейка вкл." : "").append(":\n").append(s.dump())
              .append("=> ").append(s.verdict()).append("\n\n");
        }
        return sb.toString();
    }
}
