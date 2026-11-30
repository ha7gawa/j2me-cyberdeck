package games.orbit;

import games.Crc;

/**
 * Автоматическая самопроверка «Орбиты»:
 * 1) Стабильность гравитации 16.16 (круговая орбита + манёвр Гомана + предсказание Ap/Pe).
 * 2) 3D-проекция станций, пиратов, астероидов, планеты, backface culling и плоское освещение.
 * 3) Торговля, апгрейды, заправка/ремонт, контракты (доставка + орбита Ap/Pe).
 * 4) Космический бой (лазеры, урон пирату, взрыв, подбор трофея).
 * 5) Сериализация и восстановление прогресса (Store.encode/decode).
 */
public final class SelfCheck {
    private SelfCheck() {
    }

    public static String run() {
        String orb = testOrbit();
        String v3d = test3D();
        String eco = testEconomy();
        String comb = testCombat();
        String sav = testSave();
        return "OK orb=" + orb + " 3d=" + v3d + " eco=" + eco + " comb=" + comb + " save=" + sav;
    }

    /** Проверка честной 2D-гравитации 16.16 (50 Гц) и предсказания Ap/Pe. */
    private static String testOrbit() {
        World w = new World();
        // Ставим на точную круговую орбиту r = 120
        int r0 = 120;
        w.px = r0 * Fx.ONE;
        w.py = 0;
        w.pz = 0;
        int vCirc = Fx.sqrtFx(Fx.div(World.GM * Fx.ONE, r0 * Fx.ONE));
        w.vx = 0;
        w.vy = vCirc;
        w.vz = 0;
        w.pirSpawnTimer = 999999; // отключаем случайный спавн в гравитационном тесте
        w.predictOrbit();

        int h = 0xFFFFFFFF;
        int minR = r0 * Fx.ONE;
        int maxR = r0 * Fx.ONE;
        // 1 полный оборот = ~2500 шагов (50 с)
        for (int i = 0; i < 2500; i++) {
            w.step(0);
            int r = Fx.hypot2(w.px, w.py);
            if (r < minR) {
                minR = r;
            }
            if (r > maxR) {
                maxR = r;
            }
            if (i % 250 == 249) {
                int[] s = w.snapshot();
                h = Crc.ints(h, s, 0, s.length);
            }
        }
        int driftMin = Fx.abs((minR >> Fx.SHIFT) - r0);
        int driftMax = Fx.abs((maxR >> Fx.SHIFT) - r0);
        if (driftMin > 2 || driftMax > 2) {
            throw new RuntimeException("Orbit drift too high: min=" + (minR >> Fx.SHIFT)
                    + " max=" + (maxR >> Fx.SHIFT));
        }

        // Гомановский импульс по курсу (+2.6 u/s -> апогей поднимается к ~210 км)
        w.yaw = Fx.atan2(w.vy, w.vx);
        w.vx += Fx.mul(2 * Fx.ONE + (Fx.ONE * 6 / 10), Fx.cos(w.yaw));
        w.vy += Fx.mul(2 * Fx.ONE + (Fx.ONE * 6 / 10), Fx.sin(w.yaw));
        w.predictOrbit();
        if (w.predCrash || w.predAp < 130 || w.predPe < 65) {
            throw new RuntimeException("Bad Hohmann prediction: Ap=" + w.predAp + " Pe=" + w.predPe);
        }
        int peakR = 0;
        for (int i = 0; i < 2200; i++) {
            w.step(0);
            int r = Fx.hypot2(w.px, w.py) >> Fx.SHIFT;
            if (r > peakR) {
                peakR = r;
            }
        }
        if (peakR < 170) {
            throw new RuntimeException("Transfer failed to climb: peakR=" + peakR);
        }
        return Crc.text(h, 10);
    }

    /** Проверка 3D-проекции (Кориолис + пират + астероид + планета), culling и освещения. */
    private static String test3D() {
        World w = new World();
        View3D v = new View3D();
        // Смотрим на станцию Заря-1 с 25 км, рядом ставим пирата и астероид
        w.placeNearStation(0, -12);
        w.pirAlive[0] = true;
        w.pirX[0] = w.px + Fx.mul(30 * Fx.ONE, Fx.cos(w.yaw));
        w.pirY[0] = w.py + Fx.mul(30 * Fx.ONE, Fx.sin(w.yaw));
        w.pirZ[0] = 2 * Fx.ONE;
        w.pirYaw[0] = (w.yaw + 300) & Fx.ANG_MASK;

        w.astAlive[0] = true;
        w.astX[0] = w.px + Fx.mul(45 * Fx.ONE, Fx.cos(w.yaw + 25));
        w.astY[0] = w.py + Fx.mul(45 * Fx.ONE, Fx.sin(w.yaw + 25));
        w.astZ[0] = -3 * Fx.ONE;

        v.buildScene(w);
        if (v.triCnt < 12) {
            throw new RuntimeException("Too few 3D triangles projected: " + v.triCnt);
        }
        if (v.culledCnt < 10) {
            throw new RuntimeException("Backface culling inactive: culled=" + v.culledCnt);
        }
        // Проверка порядка художника (triZ не возрастает)
        for (int i = 1; i < v.triCnt; i++) {
            if (v.triZ[v.triOrd[i - 1]] < v.triZ[v.triOrd[i]]) {
                throw new RuntimeException("Painter sort broken at " + i);
            }
        }
        return v.sceneCrc();
    }

    /** Проверка торговли, апгрейдов, сервиса и контрактов. */
    private static String testEconomy() {
        World w = new World();
        w.credits = 500;
        // Стыковка на Пояс-3 (дешёвая Руда), покупка 4 ед.
        w.dockAt(2);
        int buyCr = w.credits;
        for (int i = 0; i < 4; i++) {
            if (!w.buyGood(0)) {
                throw new RuntimeException("Failed to buy ore at station 2");
            }
        }
        int spent = buyCr - w.credits;
        // Продажа на Заря-1 (дорогая Руда)
        w.dockAt(0);
        int beforeSell = w.credits;
        for (int i = 0; i < 4; i++) {
            if (!w.sellGood(0)) {
                throw new RuntimeException("Failed to sell ore at station 0");
            }
        }
        int earned = w.credits - beforeSell;
        if (earned <= spent) {
            throw new RuntimeException("Trade unprofitable: spent=" + spent + " earned=" + earned);
        }

        // Апгрейд двигателя и трюма
        int cap0 = w.cargoCap();
        if (!w.buyUpgrade(World.U_CARGO) || w.cargoCap() <= cap0) {
            throw new RuntimeException("Cargo upgrade failed");
        }
        // Ремонт и заправка
        w.hull = 70;
        w.fuel = 40 * Fx.ONE;
        if (!w.repair() || w.hull != w.maxHull) {
            throw new RuntimeException("Repair failed");
        }
        if (!w.refuel() || (w.fuel >> Fx.SHIFT) != w.maxFuel()) {
            throw new RuntimeException("Refuel failed");
        }

        // Орбитальный контракт Ap/Pe
        w.misType = World.M_ORBIT;
        w.misApMin = 150;
        w.misPeMin = 60;
        w.misReward = 200;
        w.undock();
        // Поднимаем апогей
        w.vx += Fx.mul(3 * Fx.ONE, Fx.cos(w.yaw));
        w.vy += Fx.mul(3 * Fx.ONE, Fx.sin(w.yaw));
        w.predictOrbit();
        int crBefore = w.credits;
        for (int i = 0; i < 120; i++) {
            w.step(0);
        }
        if (w.misType != World.M_NONE || w.credits != crBefore + 200) {
            throw new RuntimeException("Orbit contract failed: Ap=" + w.predAp + " Pe=" + w.predPe);
        }
        return "+" + (earned - spent) + "c";
    }

    /** Проверка боя: стрельба лазером, уничтожение пирата, подбор трофея. */
    private static String testCombat() {
        World w = new World();
        w.pirSpawnTimer = 999999;
        w.pirAlive[0] = true;
        w.pirX[0] = w.px + Fx.mul(35 * Fx.ONE, Fx.cos(w.yaw));
        w.pirY[0] = w.py + Fx.mul(35 * Fx.ONE, Fx.sin(w.yaw));
        w.pirZ[0] = w.pz;
        w.pirVx[0] = w.vx;
        w.pirVy[0] = w.vy;
        w.pirHp[0] = 40;
        w.pirMaxHp[0] = 40;
        w.pirBounty[0] = 90;

        int cr0 = w.credits;
        for (int i = 0; i < 80 && w.pirAlive[0]; i++) {
            // Доворачиваем точно на пирата и стреляем
            w.yaw = Fx.atan2(w.pirY[0] - w.py, w.pirX[0] - w.px);
            w.pitch = 0;
            w.step(World.K_FIRE);
        }
        if (w.pirAlive[0] || w.piratesKilled < 1 || w.credits < cr0 + 90) {
            throw new RuntimeException("Pirate combat failed: alive=" + w.pirAlive[0] + " hp=" + w.pirHp[0]);
        }
        // Проверяем, что выпал контейнер, и подбираем его
        int ci = -1;
        for (int i = 0; i < World.CRATE_N; i++) {
            if (w.crateAlive[i]) {
                ci = i;
                break;
            }
        }
        if (ci < 0) {
            throw new RuntimeException("No loot crate spawned");
        }
        int cargo0 = w.cargoUsed();
        w.crateX[ci] = w.px;
        w.crateY[ci] = w.py;
        w.crateZ[ci] = w.pz;
        w.step(0);
        if (w.crateAlive[ci] || w.cargoUsed() != cargo0 + 1) {
            throw new RuntimeException("Crate pickup failed");
        }
        return "kills=" + w.piratesKilled;
    }

    /** Проверка бинарной сериализации сохранения. */
    private static String testSave() {
        World w1 = new World();
        w1.credits = 777;
        w1.upg[World.U_ENG] = 3;
        w1.upg[World.U_LAS] = 2;
        w1.cargo[0] = 3;
        w1.cargo[4] = 2;
        w1.missionsDone = 5;
        w1.piratesKilled = 9;
        byte[] b1 = Store.encode(w1);
        if (b1 == null || b1.length < 32) {
            throw new RuntimeException("Encode failed");
        }
        World w2 = new World();
        if (!Store.decode(w2, b1)) {
            throw new RuntimeException("Decode failed");
        }
        byte[] b2 = Store.encode(w2);
        String c1 = Crc.of(b1);
        String c2 = Crc.of(b2);
        if (!c1.equals(c2) || w2.credits != 777 || w2.upg[World.U_ENG] != 3 || w2.cargo[4] != 2) {
            throw new RuntimeException("Save roundtrip mismatch: " + c1 + " vs " + c2);
        }
        return c1;
    }

    public static void main(String[] args) {
        System.out.println(run());
    }
}
