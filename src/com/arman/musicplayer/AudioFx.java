package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

/**
 * v11.0 sound extras for PlayerService, kept in their own file:
 *  - Even out volume: a per-song gain (gentle, ±6 dB) from the song's measured loudness
 *  - Skip silence at start: where the music really begins in local songs
 *  - Reverb presets (PresetReverb as an aux effect)
 *  - Smart crossfade length from both songs' energy
 *  - Sleep timer stillness: keep playing while the phone is moving
 * Per-song results live in SongCache (FX slot) as uri -> "leadMs,dbFS" (v18.9; prefs "fx2" before).
 */
final class AudioFx {
    private AudioFx() {}

    static SharedPreferences ui(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE); }

    static boolean normOn(Context c) { return ui(c).getBoolean("normVol", true); }
    static boolean skipOn(Context c) { return ui(c).getBoolean("skipSilence", false); }

    static final double TARGET_DB = -17;   // average loudness songs are nudged toward
    static final double MAX_DB = 6;
    /** v18.9: the estimate comes from the opening only, so it may lift a song by at most +2 dB (cuts up to -6 dB). */
    static final double MAX_UP_DB = 2;

    /** {leadMs, dbFS} measured from the start of the song, or null. */
    static double[] start(Context c, String uri) {
        String s = SongCache.get(c, SongCache.FX, uri);
        if (s == null) return null;
        try { String[] a = s.split(","); return new double[]{Double.parseDouble(a[0]), Double.parseDouble(a[1])}; } catch (Exception e) { return null; }
    }

    /** Loudness of a song in dBFS: the full Sound analysis (middle of the song) when there is one, else the start measurement. */
    static double loudDb(Context c, String uri) {
        double[] v = Sound.get(c, uri);
        if (v != null && v[0] > 0.001 && v[0] < 0.999) return v[0] * 37 - 45;   // inverse of Sound.features energy
        double[] st = start(c, uri);
        return st != null && st[1] > -80 ? st[1] : Double.NaN;
    }

    /** Gain in dB to apply, clamped to -6..+2 dB (v18.9; was ±6) and softened (only 70% of the way to the target). 0 when unknown or off. */
    static double gainDb(Context c, PlayerService.Track t) {
        if (t == null || t.live || t.uri == null || !normOn(c) || !PlayerService.isLocalUri(t.uri)) return 0;
        if ("Podcast".equals(t.source) || "Audiobook".equals(t.source)) return 0;
        double db = loudDb(c, t.uri);
        if (Double.isNaN(db)) return 0;
        return estimateDb(db);
    }

    /** Pure: the gentle gain for a measured loudness [db] (dBFS). */
    static double estimateDb(double db) {
        if (Double.isNaN(db)) return 0;
        double g = (TARGET_DB - db) * 0.7;
        return Math.max(-MAX_DB, Math.min(MAX_UP_DB, g));
    }

    static volatile boolean measuring = false;

    /** Measures where the music starts and how loud the opening is, in the background, once per song. */
    static void measure(Context ctx, final PlayerService.Track t, final Runnable done) {
        if (t == null || t.uri == null || !t.uri.startsWith("content:") || t.live) return;
        final Context c = ctx.getApplicationContext();
        if (SongCache.has(c, SongCache.FX, t.uri) || measuring) return;
        measuring = true;
        Thread th = AppExecutors.newThread(() -> {
            try {
                float[][] r = Sound.decode(c, Uri.parse(t.uri), 0, 15);   // durMs 0 = from the very start
                String v = "0,-99";
                if (r != null) {
                    int got = (int) r[1][0], sr = (int) r[1][1];
                    int hop = Math.max(1, sr / 50);
                    int lead = -1; double sum = 0; long cnt = 0;
                    for (int i = 0; i + hop <= got; i += hop) {
                        double s = 0;
                        for (int k = i; k < i + hop; k++) s += r[0][k] * r[0][k];
                        double rms = Math.sqrt(s / hop);
                        if (lead < 0 && rms > 0.0035) lead = i;   // about -49 dBFS
                        if (lead >= 0) { sum += s; cnt += hop; }
                    }
                    int leadMs = lead < 0 ? (got >= sr * 14 ? 15000 : 0) : (int) (lead * 1000L / sr);
                    double db = cnt > 0 ? 20 * Math.log10(Math.sqrt(sum / cnt) + 1e-9) : -99;
                    v = leadMs + "," + Math.round(db * 10) / 10.0;
                }
                SongCache.put(c, SongCache.FX, t.uri, v);
                if (done != null) done.run();
            } catch (Throwable e) {
                SongCache.put(c, SongCache.FX, t.uri, "0,-99");
                AppLog.w(c, "AudioFx.measure", e);
            } finally { measuring = false; }
        }, "armusic-measure");
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    /** Where to start a local song to skip a silent intro, or 0 (only when the silence is over 1.5 s). */
    static int skipTo(Context c, PlayerService.Track t) {
        if (t == null || t.live || t.uri == null || !skipOn(c) || !PlayerService.isLocalUri(t.uri)) return 0;
        if ("Podcast".equals(t.source) || "Audiobook".equals(t.source)) return 0;
        double[] st = start(c, t.uri);
        if (st == null || st[0] <= 1500 || st[0] >= 15000) return 0;
        return (int) Math.max(0, st[0] - 250);   // keep a breath before the first note
    }

    // ------------------------------------------------------------ reverb
    static final String[] REVERBS = {"Off", "Small room", "Medium hall", "Large hall", "Plate"};
    static final short[] REVERB_PRESETS = {
            android.media.audiofx.PresetReverb.PRESET_NONE, android.media.audiofx.PresetReverb.PRESET_SMALLROOM,
            android.media.audiofx.PresetReverb.PRESET_MEDIUMHALL, android.media.audiofx.PresetReverb.PRESET_LARGEHALL,
            android.media.audiofx.PresetReverb.PRESET_PLATE};
    static final float REVERB_SEND = 0.85f;

    static int reverbPref(Context c) { return c.getSharedPreferences("fx", Context.MODE_PRIVATE).getInt("reverb", 0); }

    // ------------------------------------------------------------ smart crossfade
    /** Crossfade length for this pair: calm/low-energy songs blend longer (up to 1.5x), loud/high-energy shorter (0.6x). */
    static int smartFadeMs(Context c, int baseMs, PlayerService.Track a, PlayerService.Track b) {
        if (baseMs <= 0) return 0;
        double e = 0; int n = 0; double calm = 0;
        for (PlayerService.Track t : new PlayerService.Track[]{a, b}) {
            if (t == null || t.uri == null) continue;
            double[] v = Sound.get(c, t.uri);
            if (v == null) continue;
            e += v[0] * 0.6 + v[3] * 0.4;   // loudness and beat strength
            calm += v[4];
            n++;
        }
        if (n == 0) return baseMs;
        return fadeCurve(baseMs, e / n, calm / n);
    }

    /** v16.6 (same maths, pure for tests): crossfade length from the songs' mean energy and calm (0..1 each). */
    static int fadeCurve(int baseMs, double e, double calm) {
        double x = (e - 0.25) / (0.75 - 0.25);          // 0 = soft and still, 1 = loud and driving
        x = Math.max(0, Math.min(1, x - (calm - 0.5) * 0.3));
        double f = 1.5 - x * 0.9;                        // 1.5x .. 0.6x
        return (int) Math.round(baseMs * Math.max(0.6, Math.min(1.5, f)));
    }

    // ------------------------------------------------------------ sleep timer stillness
    static boolean moveOn(Context c) { return ui(c).getBoolean("sleepMove", false); }

    static final class Stillness implements android.hardware.SensorEventListener {
        android.hardware.SensorManager sm;
        volatile long lastMove = 0;
        float lx, ly, lz; boolean has;
        boolean on;

        void start(Context c, android.os.Handler h) {
            if (on) return;
            try {
                sm = (android.hardware.SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
                android.hardware.Sensor acc = sm == null ? null : sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
                if (acc == null) return;
                has = false; lastMove = 0;
                sm.registerListener(this, acc, android.hardware.SensorManager.SENSOR_DELAY_NORMAL, h);
                on = true;
            } catch (Throwable e) { AppLog.w(c, "Stillness start", e); }
        }

        void stop() {
            if (!on) return;
            try { sm.unregisterListener(this); } catch (Throwable ignored) { AppLog.w("AudioFx/stop", ignored); }
            on = false;
        }

        /** Moved within the last [ms]. */
        boolean movedWithin(long ms) { return lastMove > 0 && System.currentTimeMillis() - lastMove < ms; }

        @Override public void onSensorChanged(android.hardware.SensorEvent e) {
            float x = e.values[0], y = e.values[1], z = e.values[2];
            if (has) {
                float d = Math.abs(x - lx) + Math.abs(y - ly) + Math.abs(z - lz);
                if (d > 1.6f) lastMove = System.currentTimeMillis();   // a step, turning over, picking it up
            }
            lx = x; ly = y; lz = z; has = true;
        }

        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) {}
    }
}
