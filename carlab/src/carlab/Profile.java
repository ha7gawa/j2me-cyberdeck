package carlab;

import java.io.OutputStream;
import java.util.Calendar;
import java.util.Enumeration;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.io.file.FileSystemRegistry;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Подробная самопроверка и поэтапный профилировщик «АвтоЛаб» (CarLab).
 * Измеряет на реальной Nokia 3109c каждый этап 3D-кадра (небо, 3D-пол, очистка Z-буфера,
 * периметр, блоки/манекены, 3D-машина, drawRGB, сравнение fillConvexZ vs fillConvex) и физику,
 * проверяет инварианты физики и сохраняет полный отчёт на карту памяти (E:/carlab_test_*.txt).
 */
final class Profile {

    static final String VERSION = "0.3.2";

    private Profile() {
    }

    static String run(boolean saveFile) {
        StringBuffer full = new StringBuffer();
        StringBuffer ui = new StringBuffer();
        long tAll = System.currentTimeMillis();

        full.append("CarLab ").append(VERSION).append(" — самопроверка и профиль\n");
        full.append("Дата: ").append(stamp()).append('\n');
        String plat = null;
        try {
            plat = System.getProperty("microedition.platform");
        } catch (Throwable e) {
            // ignore
        }
        Runtime rt = Runtime.getRuntime();
        full.append("Платформа: ").append(plat != null ? plat : "?").append('\n');
        full.append("Память: свободно ").append(rt.freeMemory() / 1024)
            .append(" / ").append(rt.totalMemory() / 1024).append(" КБ\n\n");

        // 1. Самопроверки вычислений, Z-буфера, отсечения и кольцевых буферов (0 new)
        int ok = 0, fail = 0;
        full.append("=== 1. ВЫЧИСЛЕНИЯ, Z-БУФЕР И КОЛЬЦЕВЫЕ БУФЕРЫ ===\n");
        {
            // 1a. Тригонометрия, корень, 16.16 mul/div
            int maxTrigErr = 0;
            boolean symOk = true;
            for (int i = 0; i < 32; i++) {
                int a = i << 27;
                int sn = Mth.sin(a), cs = Mth.cos(a);
                int sum = Mth.mul(sn, sn) + Mth.mul(cs, cs);
                int err = Mth.abs(sum - Mth.ONE);
                if (err > maxTrigErr) maxTrigErr = err;
                if (i > 0 && i < 16) {
                    if (Mth.abs(Mth.sin(-a) + sn) > 4 || Mth.abs(Mth.cos(-a) - cs) > 4) symOk = false;
                }
            }
            boolean sqrtOk = Mth.isqrt(0) == 0 && Mth.isqrt(Mth.ONE) == 256
                && Mth.isqrt(1000000L) == 1000L && Mth.isqrt(1L << 28) == 16384L;
            boolean mdOk = Mth.mul(3 * Mth.ONE, -5 * Mth.ONE) == -15 * Mth.ONE
                && Mth.div(15 * Mth.ONE, 3 * Mth.ONE) == 5 * Mth.ONE
                && Mth.mul(Mth.ONE / 2, Mth.ONE / 2) == Mth.ONE / 4;
            boolean bMath = maxTrigErr <= 128 && symOk && sqrtOk && mdOk;
            if (bMath) ok++; else fail++;
            full.append(bMath ? "OK   " : "FAIL ").append("Математика Mth: max|sin2+cos2-1|=")
                .append(maxTrigErr).append("/65536, isqrt=").append(sqrtOk).append(", mul/div=").append(mdOk).append('\n');

            // 1b. Z-буфер int[] + эпоха кадра (дальний<->ближний + переполнение за 8 эпох)
            View chkV = new View();
            boolean bZ = chkV.selfCheckZBuf();
            if (bZ) ok++; else fail++;
            full.append(bZ ? "OK   " : "FAIL ").append("Z-буфер (int[] + эпоха): перекрытие в 2 порядках + 8 эпох\n");

            // 1c. Отсечение zNear (чистый int без long, стена 60 м за камерой)
            boolean bClip = chkV.selfCheckNearClip();
            if (bClip) ok++; else fail++;
            full.append(bClip ? "OK   " : "FAIL ").append("Отсечение zNear (int): стена 60 м без взрыва полигона\n");

            // 1d. Кольцевые буферы (следы 96 + искры 24) и отсутствие утечек/new в горячем цикле
            CarSim rb = new CarSim();
            rb.loadArena(1);
            for (int i = 0; i < 150; i++) {
                rb.addSkid(i * Mth.ONE, -i * Mth.ONE, 0x202020);
            }
            for (int i = 0; i < 8; i++) {
                rb.emitTestHit(i * Mth.ONE, 0);
            }
            boolean ringOk = rb.skCount == CarSim.MAX_SKID && rb.skHead == (150 % CarSim.MAX_SKID)
                && rb.spNext == ((8 * 5) % CarSim.MAX_SPARK);
            // Прогрев + замер freeMemory до/после 300 шагов step + 15 кадров render (0 new!)
            chkV.resetCam(rb);
            chkV.camMode = View.CAM_CHASE;
            rb.step(CarSim.K_GAS);
            chkV.render(rb);
            long memBefore = rt.freeMemory();
            for (int i = 0; i < 300; i++) rb.step(CarSim.K_GAS | ((i & 32) != 0 ? CarSim.K_RIGHT : 0));
            for (int i = 0; i < 15; i++) chkV.render(rb);
            long memAfter = rt.freeMemory();
            long memDelta = memBefore - memAfter;
            boolean allocOk = ringOk && memDelta <= 2048; // 0 байт на KVM (небольшой допуск на JIT ПК)
            if (allocOk) ok++; else fail++;
            full.append(allocOk ? "OK   " : "FAIL ").append("Кольц.буферы (sk=").append(rb.skCount)
                .append("/").append(CarSim.MAX_SKID).append(", spNext=").append(rb.spNext)
                .append(") + 0 new: dMem=").append(memDelta).append(" Б\n");
        }

        // 2. Проверки физики (функциональные инварианты)
        full.append("\n=== 2. ПРОВЕРКИ ФИЗИКИ ===\n");
        {
            CarSim s1 = new CarSim(), s2 = new CarSim();
            s1.loadArena(3); s2.loadArena(3);
            for (int i = 0; i < 150; i++) {
                s1.step(CarSim.K_GAS);
                s2.step(CarSim.K_GAS);
            }
            boolean b1 = s1.kmh() > 70 && s1.crc() == s2.crc();
            if (b1) ok++; else fail++;
            full.append(b1 ? "OK   " : "FAIL ").append("Разгон + детерминизм: ")
                .append(s1.kmh()).append(" км/ч, CRC=").append(Integer.toHexString(s1.crc())).append('\n');

            // Проверка отсутствия отскока при bouncePct=0
            CarSim w = new CarSim();
            w.loadArena(1);
            w.x = 12 * Mth.ONE; w.z = -40 * Mth.ONE; w.hd = 0x40000000; w.u = 16 * Mth.ONE;
            int minVx = 0;
            for (int i = 0; i < 20; i++) {
                w.step(0);
                if (w.totalHits > 0 && w.vx < minVx) minVx = w.vx;
            }
            boolean b2 = w.bouncePct == 0 && w.totalHits > 0 && minVx > -(Mth.ONE / 2);
            if (b2) ok++; else fail++;
            full.append(b2 ? "OK   " : "FAIL ").append("Стена (bounce=0): ударов=").append(w.totalHits)
                .append(", minVx=").append(fmt10(minVx * 10L / Mth.ONE, 10)).append(" м/с\n");

            // Проверка пробуксовки на льду
            CarSim ice = new CarSim();
            ice.loadArena(3);
            ice.drive = CarSim.RWD;
            ice.x = 24 * Mth.ONE; ice.z = -50 * Mth.ONE;
            boolean hadSpin = false;
            for (int i = 0; i < 30; i++) {
                ice.step(CarSim.K_GAS);
                if (ice.spinR && ice.gripR < 50) hadSpin = true;
            }
            if (hadSpin) ok++; else fail++;
            full.append(hadSpin ? "OK   " : "FAIL ").append("Пробуксовка на льду (RWD): spinR=")
                .append(ice.spinR).append(", gripR=").append(ice.gripR).append("%\n");

            // Проверка заноса RWD + ручник
            CarSim dr = new CarSim();
            dr.loadArena(0); dr.drive = CarSim.RWD;
            for (int i = 0; i < 60; i++) dr.step(CarSim.K_GAS);
            int maxSlip = 0;
            for (int i = 0; i < 40; i++) {
                dr.step(CarSim.K_GAS | CarSim.K_RIGHT | CarSim.K_HAND);
                if (dr.slipDeg() > maxSlip) maxSlip = dr.slipDeg();
            }
            boolean b4 = maxSlip > 15;
            if (b4) ok++; else fail++;
            full.append(b4 ? "OK   " : "FAIL ").append("Дрифт RWD+ручник: maxSlip=")
                .append(maxSlip).append(" град.\n");
        }

        // 3. Скорость физики (3 режима коллизии + чистая езда без ударов)
        full.append("\n=== 3. СКОРОСТЬ ФИЗИКИ (1500 шагов) ===\n");
        int steps = 1500;
        int crcObb = 0;
        {
            CarSim idle = new CarSim();
            idle.loadArena(3);
            long t0 = System.currentTimeMillis();
            for (int i = 0; i < steps; i++) idle.step(CarSim.K_GAS);
            long dt = System.currentTimeMillis() - t0;
            full.append("OBB без ударов: ").append(dt * 1000L / steps).append(" мкс/шаг (")
                .append(dt).append(" мс)\n");
        }
        for (int cm = 0; cm < 3; cm++) {
            CarSim ts = new CarSim();
            ts.loadArena(1);
            ts.collMode = cm;
            long t0 = System.currentTimeMillis();
            for (int i = 0; i < steps; i++) {
                int in = CarSim.K_GAS | ((i / 60) % 2 == 0 ? CarSim.K_RIGHT : CarSim.K_LEFT);
                ts.step(in);
            }
            long dt = System.currentTimeMillis() - t0;
            int us = (int) (dt * 1000L / steps);
            String sn = cm == 0 ? "OBB" : cm == 1 ? "Круг" : "Телеп";
            full.append(sn).append(" (Коридор): ").append(us).append(" мкс/шаг, ударов=")
                .append(ts.totalHits).append(" (").append(dt).append(" мс)\n");
            if (cm == 0) {
                crcObb = ts.crc();
                ui.append("OBB: ").append(us).append(" мкс (").append(ts.totalHits).append(")\n");
            }
        }

        // 4. Полные кадры рендера (Коридор, Овал, Капот, Сверху) + подсчёт полигонов и пикселей
        full.append("\n=== 4. ПОЛНЫЙ КАДР РЕНДЕРА (40 кадров) ===\n");
        int frames = 40;
        CarSim sCor = new CarSim();
        sCor.loadArena(1);
        for (int i = 0; i < 40; i++) sCor.step(CarSim.K_GAS | CarSim.K_RIGHT);
        View rv = new View();
        rv.resetCam(sCor);
        rv.camMode = View.CAM_CHASE;
        // Один прогон со счётчиками пикселей
        rv.profOn = true;
        rv.render(sCor);
        int corPolys = rv.lastPolys, corClip = rv.lastClipped, corPT = rv.lastPixTest, corPD = rv.lastPixDraw;
        rv.profOn = false;
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) rv.render(sCor);
        long dtCor = System.currentTimeMillis() - t0;
        full.append("3D Коридор: ").append(fmt10(dtCor, frames)).append(" мс/к (")
            .append(fpsStr(dtCor, frames)).append(") | мн=").append(corPolys)
            .append(", clip=").append(corClip).append(", Z-пикс тест=").append(corPT)
            .append(", запис=").append(corPD).append('\n');
        ui.append("3D Корид: ").append(fmt10(dtCor, frames)).append(" мс (").append(fpsStr(dtCor, frames)).append(")\n");

        CarSim sOv = new CarSim();
        sOv.loadArena(2);
        sOv.x = -19 * Mth.ONE; sOv.z = 5 * Mth.ONE; sOv.hd = 0x10000000;
        rv.resetCam(sOv);
        rv.camMode = View.CAM_CHASE;
        rv.profOn = true;
        rv.render(sOv);
        int ovPolys = rv.lastPolys, ovClip = rv.lastClipped, ovPT = rv.lastPixTest, ovPD = rv.lastPixDraw;
        rv.profOn = false;
        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) rv.render(sOv);
        long dtOv = System.currentTimeMillis() - t0;
        full.append("3D Овал:    ").append(fmt10(dtOv, frames)).append(" мс/к (")
            .append(fpsStr(dtOv, frames)).append(") | мн=").append(ovPolys)
            .append(", clip=").append(ovClip).append(", Z-пикс тест=").append(ovPT)
            .append(", запис=").append(ovPD).append('\n');
        ui.append("3D Овал:  ").append(fmt10(dtOv, frames)).append(" мс (").append(fpsStr(dtOv, frames)).append(")\n");

        rv.camMode = View.CAM_HOOD;
        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) rv.render(sCor);
        long dtHood = System.currentTimeMillis() - t0;
        full.append("3D Капот:   ").append(fmt10(dtHood, frames)).append(" мс/к (")
            .append(fpsStr(dtHood, frames)).append(")\n");

        rv.camMode = View.CAM_TOP;
        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) rv.render(sCor);
        long dtTop = System.currentTimeMillis() - t0;
        full.append("2D Сверху:  ").append(fmt10(dtTop, frames)).append(" мс/к (")
            .append(fpsStr(dtTop, frames)).append(")\n");
        ui.append("Сверху:   ").append(fmt10(dtTop, frames)).append(" мс\n");

        // 5. ПОЭТАПНЫЙ ПРОФИЛЬ 3D-КАДРА (на Коридоре: где именно сидит каждая миллисекунда!)
        full.append("\n=== 5. РАЗБОР 3D-КАДРА ПО ЭТАПАМ (Коридор, 40x) ===\n");
        rv.resetCam(sCor);
        rv.camMode = View.CAM_CHASE;
        rv.profSetupCam(sCor);

        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) rv.profSky();
        long dtSky = System.currentTimeMillis() - t0;

        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) rv.profGround(sCor.arena);
        long dtGnd = System.currentTimeMillis() - t0;

        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) rv.profZClear();
        long dtZcl = System.currentTimeMillis() - t0;

        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) { rv.profZClear(); rv.profPerim(sCor.arena); }
        long dtPer = System.currentTimeMillis() - t0 - dtZcl;
        if (dtPer < 0) dtPer = 0;

        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) { rv.profZClear(); rv.profWorldObjects(sCor.arena); }
        long dtObj = System.currentTimeMillis() - t0 - dtZcl;
        if (dtObj < 0) dtObj = 0;

        t0 = System.currentTimeMillis();
        for (int k = 0; k < frames; k++) { rv.profZClear(); rv.profPlayerCar(sCor); }
        long dtCar = System.currentTimeMillis() - t0 - dtZcl;
        if (dtCar < 0) dtCar = 0;

        // 5. Микротест drawRGB + сравнение fillConvexZ vs fillConvex
        long dtRgb = -1;
        try {
            Image im = Image.createImage(View.W, View.H);
            Graphics gg = im.getGraphics();
            t0 = System.currentTimeMillis();
            for (int k = 0; k < frames; k++) {
                gg.drawRGB(rv.fb, 0, View.W, 0, 0, View.W, View.H, false);
            }
            dtRgb = System.currentTimeMillis() - t0;
        } catch (Throwable e) {
            // ignore
        }

        rv.profZClear();
        t0 = System.currentTimeMillis();
        rv.profFillBench(false, 200);
        long dtFlat = System.currentTimeMillis() - t0;

        rv.profZClear();
        t0 = System.currentTimeMillis();
        rv.profFillBench(true, 200);
        long dtZBuf = System.currentTimeMillis() - t0;

        t0 = System.currentTimeMillis();
        rv.profFillBenchReject(200);
        long dtZRej = System.currentTimeMillis() - t0;

        full.append("  1) Небо (fillRow):       ").append(fmt10(dtSky, frames)).append(" мс\n");
        full.append("  2) 3D-пол (2/4px):       ").append(fmt10(dtGnd, frames)).append(" мс\n");
        full.append("  3) Очистка Z (эпоха):    ").append(fmt10(dtZcl, frames)).append(" мс\n");
        full.append("  4) Периметр (32 стены):  ").append(fmt10(dtPer, frames)).append(" мс\n");
        full.append("  5) Блоки+конусы+манек.:  ").append(fmt10(dtObj, frames)).append(" мс\n");
        full.append("  6) 3D-машина игрока:     ").append(fmt10(dtCar, frames)).append(" мс\n");
        if (dtRgb >= 0) {
            full.append("  7) drawRGB(128x119):     ").append(fmt10(dtRgb, frames)).append(" мс\n");
        }
        full.append("\n=== 6. МИКРОТЕСТ ЗАЛИВКИ (200x полигон 76x62) ===\n");
        full.append("  fillConvex  (без Z):     ").append(dtFlat).append(" мс\n");
        full.append("  fillConvexZ (int запись):").append(dtZBuf).append(" мс\n");
        full.append("  fillConvexZ (early-Z):   ").append(dtZRej).append(" мс\n");
        full.append("\nИТОГ: ").append(ok).append(" OK, ").append(fail).append(" FAIL | CRC OBB=")
            .append(Integer.toHexString(crcObb)).append(" | время замера ")
            .append(System.currentTimeMillis() - tAll).append(" мс\n");

        ui.append("Пол:").append(fmt10(dtGnd, frames)).append(" Z:").append(fmt10(dtZcl, frames))
          .append(" Пер:").append(fmt10(dtPer, frames)).append('\n');
        ui.append("Объ:").append(fmt10(dtObj, frames)).append(" Маш:").append(fmt10(dtCar, frames)).append('\n');
        if (dtRgb >= 0) {
            ui.append("RGB:").append(fmt10(dtRgb, frames)).append(" | ")
              .append(ok).append("OK/").append(fail).append("F\n");
        }

        if (saveFile) {
            String saved = saveReport(full.toString());
            ui.append(saved).append('\n');
        }
        ui.append("CRC: ").append(Integer.toHexString(crcObb));
        lastFullReport = full.toString();
        return ui.toString();
    }

    static String lastFullReport = "";

    private static String saveReport(String text) {
        try {
            String root = cardRoot();
            if (root == null) {
                return "Карта: не найдена";
            }
            String fname = "carlab_test_" + fileStamp() + ".txt";
            String url = root + fname;
            byte[] data;
            try {
                data = text.getBytes("UTF-8");
            } catch (Throwable e) {
                data = text.getBytes();
            }
            FileConnection fc = (FileConnection) Connector.open(url, Connector.READ_WRITE);
            try {
                if (fc.exists()) {
                    fc.truncate(0);
                } else {
                    fc.create();
                }
                OutputStream out = fc.openOutputStream();
                try {
                    for (int done = 0; done < data.length; done += 512) {
                        out.write(data, done, Math.min(512, data.length - done));
                        out.flush();
                    }
                } finally {
                    out.close();
                }
            } finally {
                fc.close();
            }
            return "Отчёт: " + fname;
        } catch (Throwable e) {
            return "Отчёт не сохр: " + e.getClass().getName();
        }
    }

    private static String cardRoot() {
        String best = null;
        try {
            Enumeration en = FileSystemRegistry.listRoots();
            while (en.hasMoreElements()) {
                String r = (String) en.nextElement();
                if (best == null || !(r.startsWith("C:") || r.startsWith("c:"))) {
                    best = r;
                }
            }
        } catch (Throwable e) {
            return null;
        }
        return best == null ? null : "file:///" + best;
    }

    static String fmt10(long ms, int n) {
        long t10 = (ms * 10L + (ms >= 0 ? n / 2 : -n / 2)) / n;
        boolean neg = t10 < 0;
        if (neg) t10 = -t10;
        return (neg ? "-" : "") + (t10 / 10) + "." + (t10 % 10);
    }

    private static String fpsStr(long ms, int n) {
        if (ms <= 0) return ">999к/с";
        long fps = (n * 1000L) / ms;
        return fps + "к/с";
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private static String stamp() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.DAY_OF_MONTH) + "." + two(c.get(Calendar.MONTH) + 1) + "." + c.get(Calendar.YEAR) + " "
                + two(c.get(Calendar.HOUR_OF_DAY)) + ":" + two(c.get(Calendar.MINUTE));
    }

    private static String fileStamp() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) + two(c.get(Calendar.MONTH) + 1) + two(c.get(Calendar.DAY_OF_MONTH)) + "_"
                + two(c.get(Calendar.HOUR_OF_DAY)) + two(c.get(Calendar.MINUTE));
    }
}
