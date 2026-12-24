package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * v18.6: Armusic's own 10-band graphic equalizer (31 Hz .. 16 kHz, ±12 dB, pre-amp), independent of the phone's
 * system EQ. Pure logic lives here (state, presets, RBJ biquad math, headroom, serialization) so it is unit-tested;
 * the sound itself is shaped by {@link EqProcessor} inside ExoPlayer. On the MediaPlayer fallback the gains are
 * mapped onto the phone's android.media.audiofx.Equalizer bands (best effort, PlayerService.eqSync).
 */
final class Eq10 {
    static final int[] FREQS = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final String[] LABELS = {"31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"};
    static final int N = FREQS.length;
    static final float MAX_DB = 12f;
    /** One-octave bands: Q = sqrt(2) gives a -3 dB bandwidth of about one octave, so neighbours overlap smoothly. */
    static final double Q = Math.sqrt(2);

    /** Immutable snapshot, swapped atomically: the audio thread reads {@link #cur} once per buffer. */
    static final class State {
        final boolean on;
        final float pre;        // pre-amp, dB
        final float[] g;        // band gains, dB
        State(boolean on, float pre, float[] g) {
            this.on = on;
            this.pre = clamp(pre);
            this.g = new float[N];
            for (int i = 0; i < N; i++) this.g[i] = g != null && i < g.length ? clamp(g[i]) : 0f;
        }
        State withOn(boolean o) { return new State(o, pre, g); }
        State withPre(float p) { return new State(on, p, g); }
        State withBand(int b, float db) { float[] n = g.clone(); n[b] = db; return new State(on, pre, n); }
        State withGains(float[] n) { return new State(on, pre, n); }
        /** True when the processor can pass audio through untouched (off, or every gain at 0 dB). */
        boolean identity() {
            if (!on) return true;
            if (pre != 0f) return false;
            for (float v : g) if (v != 0f) return false;
            return true;
        }
    }

    static volatile State cur = new State(false, 0f, null);

    static float clamp(float db) { return Float.isNaN(db) ? 0f : Math.max(-MAX_DB, Math.min(MAX_DB, db)); }

    /** Automatic headroom: minus the largest positive band gain, so a boosted band cannot push a full-scale song over 0 dBFS. */
    static float headroomDb(float[] g) {
        float m = 0f;
        for (float v : g) if (v > m) m = v;
        return -m;
    }

    /** Broadband gain applied with the filters: pre-amp + automatic headroom. */
    static float outGainDb(State s) { return s.on ? s.pre + headroomDb(s.g) : 0f; }

    /**
     * RBJ Audio EQ Cookbook peaking filter, normalised by a0: {b0, b1, b2, a1, a2}.
     * Bands at or above 0.45 x sample rate (e.g. 16 kHz at 22.05 kHz) are left flat.
     */
    static double[] peaking(double f0, double fs, double q, double db) {
        if (db == 0 || f0 >= 0.45 * fs) return new double[]{1, 0, 0, 0, 0};
        double a = Math.pow(10, db / 40.0);
        double w0 = 2 * Math.PI * f0 / fs;
        double cs = Math.cos(w0), alpha = Math.sin(w0) / (2 * q);
        double a0 = 1 + alpha / a;
        return new double[]{(1 + alpha * a) / a0, (-2 * cs) / a0, (1 - alpha * a) / a0, (-2 * cs) / a0, (1 - alpha / a) / a0};
    }

    // ---------------- presets ----------------
    static final LinkedHashMap<String, float[]> PRESETS = new LinkedHashMap<>();
    static {
        PRESETS.put("Flat", new float[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        PRESETS.put("Bass boost", new float[]{6, 5, 4, 2, 0, 0, 0, 0, 0, 0});
        PRESETS.put("Treble boost", new float[]{0, 0, 0, 0, 0, 1, 2, 4, 5, 6});
        PRESETS.put("Vocal", new float[]{-2, -2, -1, 0, 2, 3, 3, 2, 0, -1});
        PRESETS.put("Rock", new float[]{4, 3, 2, 0, -1, -1, 1, 3, 4, 4});
        PRESETS.put("Pop", new float[]{-1, 0, 2, 3, 3, 1, 0, -1, -1, -1});
        PRESETS.put("Classical", new float[]{3, 2, 1, 0, 0, 0, -1, -1, 1, 2});
        // tar / setar / vocals: a mild lift around 1-4 kHz, nothing else touched much
        PRESETS.put("Persian traditional", new float[]{0, 0, 0, 0, 1, 2, 3, 3, 1, 0});
    }

    /** "pre;g0,g1,...,g9" with one decimal. */
    static String serialize(float pre, float[] g) {
        StringBuilder b = new StringBuilder(fmt(pre)).append(';');
        for (int i = 0; i < N; i++) { if (i > 0) b.append(','); b.append(fmt(i < g.length ? g[i] : 0f)); }
        return b.toString();
    }

    static String fmt(float v) {
        float r = Math.round(clamp(v) * 10f) / 10f;
        return r == (int) r ? Integer.toString((int) r) : Float.toString(r);
    }

    /** Parses {@link #serialize}; returns {pre, g0..g9} clamped, or null when malformed. */
    static float[] parse(String s) {
        if (s == null) return null;
        int semi = s.indexOf(';');
        if (semi < 0) return null;
        String[] parts = s.substring(semi + 1).split(",");
        if (parts.length != N) return null;
        float[] r = new float[N + 1];
        try {
            r[0] = clamp(Float.parseFloat(s.substring(0, semi).trim()));
            for (int i = 0; i < N; i++) r[i + 1] = clamp(Float.parseFloat(parts[i].trim()));
        } catch (NumberFormatException e) { return null; }
        return r;
    }

    /** Custom presets, one per line: name=pre;g0,...,g9 (the name is everything before the last '='). */
    static String serializeCustom(Map<String, float[]> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, float[]> e : m.entrySet()) {
            float[] v = e.getValue();
            float[] g = new float[N];
            System.arraycopy(v, 1, g, 0, N);
            b.append(cleanName(e.getKey())).append('=').append(serialize(v[0], g)).append('\n');
        }
        return b.toString();
    }

    static LinkedHashMap<String, float[]> parseCustom(String s) {
        LinkedHashMap<String, float[]> m = new LinkedHashMap<>();
        if (s == null) return m;
        for (String line : s.split("\n")) {
            int eq = line.lastIndexOf('=');
            if (eq <= 0) continue;
            float[] v = parse(line.substring(eq + 1));
            if (v != null) m.put(line.substring(0, eq), v);
        }
        return m;
    }

    static String cleanName(String n) {
        String s = n == null ? "" : n.replace('\n', ' ').replace('\r', ' ').replace("=", "").trim();
        return s.length() > 40 ? s.substring(0, 40) : s;
    }

    // ---------------- persistence ----------------
    static SharedPreferences p(Context c) { return c.getSharedPreferences("eq10", Context.MODE_PRIVATE); }

    /** v20.6 (N3): 24/32-bit songs go through the EQ too (default on). Off = they pass untouched, as before 20.6.
     *  Takes effect from the next song (the audio format is chosen when a song starts). */
    static volatile boolean hiRes = true;
    static final String HI_RES = "hiRes";

    static void setHiRes(Context c, boolean on) { hiRes = on; p(c).edit().putBoolean(HI_RES, on).apply(); }

    static void load(Context c) {
        SharedPreferences p = p(c);
        hiRes = p.getBoolean(HI_RES, true);
        float[] v = parse(p.getString("v", null));
        float[] g = new float[N];
        if (v != null) System.arraycopy(v, 1, g, 0, N);
        cur = new State(p.getBoolean("on", false), v != null ? v[0] : 0f, g);
    }

    /** Applies a new state now (the processor ramps to it) and saves it. */
    static void set(Context c, State s, String presetName) {
        cur = s;
        SharedPreferences.Editor e = p(c).edit().putBoolean("on", s.on).putString("v", serialize(s.pre, s.g));
        if (presetName != null) e.putString("sel", presetName);
        e.apply();
        syncFallback();
    }

    static String selected(Context c) { return p(c).getString("sel", "Flat"); }
    static LinkedHashMap<String, float[]> custom(Context c) { return parseCustom(p(c).getString("custom", "")); }
    static void saveCustom(Context c, Map<String, float[]> m) { p(c).edit().putString("custom", serializeCustom(m)).apply(); }

    /** The MediaPlayer fallback cannot use EqProcessor: PlayerService maps the bands onto the system Equalizer. */
    static void syncFallback() {
        final PlayerService s = PlayerService.inst;
        if (s == null) return;
        try { new android.os.Handler(android.os.Looper.getMainLooper()).post(s::eqSync); }
        catch (Throwable t) { AppLog.w("Eq10 sync", t); }
    }

    /** Nearest app band (log-frequency distance) to a device band centre in Hz. */
    static int nearestBand(double hz) {
        int best = 0; double bd = Double.MAX_VALUE;
        for (int i = 0; i < N; i++) {
            double d = Math.abs(Math.log(Math.max(1, hz) / FREQS[i]));
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    private Eq10() {}
}
