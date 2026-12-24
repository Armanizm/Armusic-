package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * v23.2: the 5-second position tick goes to its own tiny prefs file ("respos") instead of rewriting the
 * big "ui" file, which also holds the saved queue (up to 300 songs) and dozens of settings.
 * The queue in "ui" is rewritten only when it changes. Readers prefer the tick when it belongs to the
 * same song the "ui" file saved; otherwise they fall back to the old "resPos" key.
 */
final class ResumePos {
    private ResumePos() {}

    static final String FILE = "respos";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    static void write(Context c, String uri, int posMs) {
        try { prefs(c).edit().putString("uri", uri == null ? "" : uri).putInt("pos", Math.max(0, posMs)).apply(); }
        catch (Throwable t) { AppLog.w("ResumePos.write", t); }
    }

    /** Pure rule, tested: the tick wins only for the same song. */
    static int pick(String savedUri, int uiPos, String tickUri, int tickPos, boolean hasTick) {
        if (hasTick && savedUri != null && savedUri.equals(tickUri)) return Math.max(0, tickPos);
        return Math.max(0, uiPos);
    }

    static int read(SharedPreferences ui, SharedPreferences pos, String savedUri) {
        int uiPos = ui == null ? 0 : ui.getInt("resPos", 0);
        if (pos == null) return Math.max(0, uiPos);
        return pick(savedUri, uiPos, pos.getString("uri", null), pos.getInt("pos", 0), pos.contains("pos"));
    }

    static int read(Context c, String savedUri) {
        return read(c.getSharedPreferences("ui", Context.MODE_PRIVATE), prefs(c), savedUri);
    }
}
