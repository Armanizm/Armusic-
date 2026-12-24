package com.arman.musicplayer;

import android.content.Context;

/**
 * v26.3: the two "hands-free" helpers moved out of PlayerService unchanged: play when headphones or a Bluetooth
 * headset connect (Settings › auto-play), and shake the phone to skip. Both only run while turned on.
 */
final class Hands {
    private final PlayerService s;
    private boolean armed;
    private android.media.AudioDeviceCallback deviceCb;
    private android.hardware.SensorManager sm;
    private android.hardware.SensorEventListener shakeL;
    private long lastShake;

    Hands(PlayerService s) { this.s = s; }

    static boolean isHeadphone(int type) {
        return type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                || type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == 22 /* USB headset */
                || type == 26 /* BLE headset */ || type == 27 /* BLE speaker */;
    }

    /** Pure: a jolt of [g] (in g) at [now] counts as a skip shake when strong enough and not right after the last one. */
    static boolean isShake(double g, long now, long last) { return g > 2.7 && now - last > 1500; }

    void watchDevices() {
        try {
            deviceCb = new android.media.AudioDeviceCallback() {
                @Override public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] added) {
                    if (!armed) return;   // the devices already there when the service starts don't count
                    if (!s.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("autoPlayHp", false)) return;
                    boolean hp = false;
                    for (android.media.AudioDeviceInfo d : added) if (d.isSink() && isHeadphone(d.getType())) hp = true;
                    if (!hp || s.isPlaying() || PlayerService.current() == null) return;
                    s.h.postDelayed(() -> { if (!s.isPlaying() && PlayerService.current() != null) s.toggleIfPaused(true); }, 1200);
                }
            };
            s.am.registerAudioDeviceCallback(deviceCb, s.h);
            s.h.postDelayed(() -> armed = true, 2000);
        } catch (Throwable e) { AppLog.w("Hands/watchDevices", e); }
    }

    void updateShake() {
        boolean want = s.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("shake", false) && s.isPlaying();
        try {
            if (want && shakeL == null) {
                sm = (android.hardware.SensorManager) s.getSystemService(Context.SENSOR_SERVICE);
                android.hardware.Sensor acc = sm == null ? null : sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
                if (acc == null) return;
                shakeL = new android.hardware.SensorEventListener() {
                    @Override public void onSensorChanged(android.hardware.SensorEvent e) {
                        float x = e.values[0], y = e.values[1], z = e.values[2];
                        double g = Math.sqrt(x * x + y * y + z * z) / 9.81;
                        long now = System.currentTimeMillis();
                        if (isShake(g, now, lastShake)) { lastShake = now; s.h.post(() -> s.next(true)); }
                    }
                    @Override public void onAccuracyChanged(android.hardware.Sensor x, int a) {}
                };
                sm.registerListener(shakeL, acc, android.hardware.SensorManager.SENSOR_DELAY_UI, s.h);
            } else if (!want && shakeL != null) {
                sm.unregisterListener(shakeL);
                shakeL = null;
            }
        } catch (Throwable e) { AppLog.w("Hands/updateShake", e); }
    }

    void stop() {
        try { if (deviceCb != null) s.am.unregisterAudioDeviceCallback(deviceCb); } catch (Throwable e) { AppLog.w("Hands/stop", e); }
        deviceCb = null;
        try { if (shakeL != null && sm != null) sm.unregisterListener(shakeL); } catch (Throwable e) { AppLog.w("Hands/stop#2", e); }
        shakeL = null;
    }
}
