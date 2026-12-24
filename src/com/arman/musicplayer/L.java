package com.arman.musicplayer;

/**
 * v17.6: debug-level log for exceptions that are caught and deliberately ignored (formerly empty catch blocks).
 * Tag "Armusic". Logs only where it happened and the exception class: never messages, paths, URLs or other user data.
 * Flow is unchanged: callers keep ignoring the exception after logging it.
 */
final class L {
    private L() {}
    static final String TAG = "Armusic";

    /** The text that is logged; pure so it can be unit-tested. */
    static String line(String where, Throwable t) {
        return (where == null ? "?" : where) + ": " + (t == null ? "null" : t.getClass().getSimpleName());
    }

    static void d(String where, Throwable t) {
        android.util.Log.d(TAG, line(where, t));
    }
}
