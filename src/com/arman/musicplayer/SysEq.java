package com.arman.musicplayer;

import android.content.SharedPreferences;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Virtualizer;

/**
 * v26.3: the phone's own sound effects (Equalizer, bass boost, 3D surround) and the genre curve, moved out of
 * PlayerService unchanged so the service is smaller and this part can be tested on its own.
 * The service still owns volume boost, reverb and the song gain.
 */
final class SysEq {
    private final PlayerService s;
    Equalizer eq;
    BassBoost bass;
    Virtualizer virt;
    private boolean mapped;    // v18.6: eq bands currently hold the mapped app EQ, not the user's system EQ
    private boolean genreOn;   // v25.7: genre curve currently on top of the user's bands

    SysEq(PlayerService s) { this.s = s; }

    private SharedPreferences prefs() { return s.prefs(); }

    void setup(int sessionId) {
        try {
            eq = new Equalizer(0, sessionId);
            SharedPreferences p = prefs();
            int preset = p.getInt("preset", -1);
            if (preset >= 0 && preset < eq.getNumberOfPresets()) eq.usePreset((short) preset);
            else for (short b = 0; b < eq.getNumberOfBands(); b++)
                eq.setBandLevel(b, (short) p.getInt("band" + b, 0));
            sync();
        } catch (Throwable e) { AppLog.w(s, "Equalizer", e); PlayerService.rel(eq); eq = null; }
        try {
            bass = new BassBoost(0, sessionId);
            bass.setStrength((short) prefs().getInt("bass", 0));
            bass.setEnabled(prefs().getInt("bass", 0) > 0);
        } catch (Throwable e) { AppLog.w(s, "BassBoost", e); PlayerService.rel(bass); bass = null; }
        try {
            virt = new Virtualizer(0, sessionId);
            virt.setStrength((short) prefs().getInt("virt", 0));
            virt.setEnabled(prefs().getInt("virt", 0) > 0);
        } catch (Throwable e) { AppLog.w(s, "Virtualizer", e); PlayerService.rel(virt); virt = null; }
    }

    /** v7.3: the equalizer only sits in the sound path when it actually changes something. A flat but enabled EQ
     *  (plus always-on bass/virtualizer at 0) still runs DSP on every sample, which on some phones adds crackle. */
    void sync() {
        if (eq == null) return;
        try {
            // v18.6: while the app's own 10-band EQ is on, the phone's Equalizer stays out of the ExoPlayer path
            // (no double EQ). On the MediaPlayer fallback the app bands are mapped onto it instead (best effort).
            Eq10.State a = Eq10.cur;
            if (a.on) {
                Xp p = s.mp;
                if (p != null && p.onFallback()) {
                    short[] r = eq.getBandLevelRange();
                    boolean any = false;
                    for (short b = 0; b < eq.getNumberOfBands(); b++) {
                        int mb = Math.round((a.g[Eq10.nearestBand(eq.getCenterFreq(b) / 1000.0)] + a.pre) * 100);
                        mb = Math.max(r[0], Math.min(r[1], mb));
                        eq.setBandLevel(b, (short) mb);
                        any |= mb != 0;
                    }
                    mapped = true;
                    eq.setEnabled(any);
                } else eq.setEnabled(false);
                return;
            }
            if (mapped) {   // back from the mapped app EQ: restore the user's own system EQ bands
                mapped = false;
                for (short b = 0; b < eq.getNumberOfBands(); b++) eq.setBandLevel(b, (short) prefs().getInt("band" + b, 0));
            }
            boolean flat = true;
            for (short b = 0; b < eq.getNumberOfBands(); b++) if (eq.getBandLevel(b) != 0) { flat = false; break; }
            eq.setEnabled(prefs().getBoolean("eqOn", true) && !flat);
        } catch (Throwable ignored) { AppLog.w("SysEq/sync", ignored); }
    }

    /** v25.7: genre curve on top of the user's bands while [t] plays (GenreEq); the user's bands come back when off. */
    void genre(PlayerService.Track t) {
        if (eq == null || mapped) return;
        try {
            double[] c = prefs().getBoolean("genreEq", false) && t != null && !t.live ? GenreEq.curve(t.genre) : null;
            if (c == null) {
                if (!genreOn) return;
                genreOn = false;
                for (short b = 0; b < eq.getNumberOfBands(); b++) eq.setBandLevel(b, (short) prefs().getInt("band" + b, 0));
                sync();
                return;
            }
            short[] r = eq.getBandLevelRange();
            for (short b = 0; b < eq.getNumberOfBands(); b++)
                eq.setBandLevel(b, GenreEq.level(prefs().getInt("band" + b, 0), c, eq.getCenterFreq(b) / 1000.0, r[0], r[1]));
            genreOn = true;
            eq.setEnabled(prefs().getBoolean("eqOn", true));
        } catch (Throwable e) { AppLog.w("SysEq/genre", e); }
    }

    /** v25.8: the output changed and its own bands were loaded: lay the genre curve on them again. */
    void outputChanged(PlayerService.Track t) {
        if (EqPerOutput.switchEq(s, eq)) { sync(); genreOn = false; genre(t); }
    }

    void saveBand(short band, short level) {
        if (eq == null) return;
        genreOn = false;
        try { eq.setBandLevel(band, level); } catch (Throwable ignored) { AppLog.w("SysEq/saveBand", ignored); }
        prefs().edit().putInt("band" + band, level).putInt("preset", -1).apply();
        sync();
    }

    void usePreset(short preset) {
        if (eq == null) return;
        try { eq.usePreset(preset); } catch (Throwable ignored) { AppLog.w("SysEq/usePreset", ignored); }
        SharedPreferences.Editor e = prefs().edit().putInt("preset", preset);
        for (short b = 0; b < eq.getNumberOfBands(); b++) e.putInt("band" + b, eq.getBandLevel(b));
        e.apply();
        sync();
    }

    void setEnabled(boolean on) {
        prefs().edit().putBoolean("eqOn", on).apply();
        sync();
    }

    void setBass(int v) {
        if (bass != null) try { bass.setStrength((short) v); bass.setEnabled(v > 0); } catch (Throwable ignored) { AppLog.w("SysEq/setBass", ignored); }
        prefs().edit().putInt("bass", v).apply();
    }

    void setVirt(int v) {
        if (virt != null) try { virt.setStrength((short) v); virt.setEnabled(v > 0); } catch (Throwable ignored) { AppLog.w("SysEq/setVirt", ignored); }
        prefs().edit().putInt("virt", v).apply();
    }

    /** Each effect released on its own, so one failing release never leaks the others (v22.1). */
    void release() {
        PlayerService.rel(eq); PlayerService.rel(bass); PlayerService.rel(virt);
        eq = null; bass = null; virt = null;
    }
}
