package com.nokia.mid.ui;

/** Заглушка Nokia UI API для компиляции (настоящий класс - в телефоне). */
public class DeviceControl {
    public static void setLights(int num, int level) {
        throw new RuntimeException("stub");
    }

    public static void flashLights(long duration) {
        throw new RuntimeException("stub");
    }

    public static void startVibra(int freq, long duration) {
        throw new RuntimeException("stub");
    }

    public static void stopVibra() {
        throw new RuntimeException("stub");
    }
}
