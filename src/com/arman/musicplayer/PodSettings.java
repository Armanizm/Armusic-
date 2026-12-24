package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * v24.2: settings for one podcast: its own speed, and how much to skip at the start (intro) and end (outro)
 * of every episode. Keyed by the show's name (an episode's album). 0 = use the normal setting / skip nothing.
 */
final class PodSettings {
    private PodSettings() {}

    static final float[] SPEEDS = {0f, 0.8f, 1f, 1.2f, 1.5f, 1.8f, 2f};
    static final int[] INTROS = {0, 10, 15, 20, 30, 45, 60, 90, 120};
    static final int[] OUTROS = {0, 10, 15, 20, 30, 45, 60, 90};

    static SharedPreferences p(Context c) { return c.getSharedPreferences("podset", Context.MODE_PRIVATE); }

    static String key(PlayerService.Track t) {
        if (t == null || !"Podcast".equals(t.source)) return null;
        String k = t.album != null && !t.album.isEmpty() ? t.album : t.artist;
        return k == null || k.isEmpty() ? null : k.trim().toLowerCase(java.util.Locale.ROOT);
    }
    static String key(String show) { return show == null || show.trim().isEmpty() ? null : show.trim().toLowerCase(java.util.Locale.ROOT); }

    static float speed(Context c, String k) { return k == null ? 0f : p(c).getFloat("s:" + k, 0f); }
    static int introSec(Context c, String k) { return k == null ? 0 : p(c).getInt("i:" + k, 0); }
    static int outroSec(Context c, String k) { return k == null ? 0 : p(c).getInt("o:" + k, 0); }

    static void set(Context c, String k, float speed, int intro, int outro) {
        if (k == null) return;
        SharedPreferences.Editor e = p(c).edit();
        if (speed > 0) e.putFloat("s:" + k, speed); else e.remove("s:" + k);
        if (intro > 0) e.putInt("i:" + k, intro); else e.remove("i:" + k);
        if (outro > 0) e.putInt("o:" + k, outro); else e.remove("o:" + k);
        e.apply();
    }

    /** Where a fresh episode should start: past the intro, unless the episode is too short for that. */
    static int introStart(int introSec, long durMs) {
        long ms = introSec * 1000L;
        if (ms <= 0) return 0;
        if (durMs > 0 && ms > durMs / 3) return 0;
        return (int) ms;
    }

    /** Has playback reached the outro of an episode [durMs] long? */
    static boolean inOutro(int outroSec, long pos, long durMs) {
        if (outroSec <= 0 || durMs <= 0 || durMs < outroSec * 3000L) return false;
        return pos >= durMs - outroSec * 1000L;
    }
}
