package com.arman.musicplayer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * v26.2: a private mark on intents the app sends to itself (the Identify tile, the floating mic). The app's main
 * screen can be opened by any app, so "start listening right away" is only honoured when it carries this mark;
 * from anywhere else it just opens Identify and waits for a tap. Kept in the "keys" file, which is never backed up.
 */
final class Internal {
    private Internal() { }
    static final String EXTRA = "armusic_token";

    static String token(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("keys", Context.MODE_PRIVATE);
        String t = p.getString("internal_token", null);
        if (t == null) { t = java.util.UUID.randomUUID().toString(); p.edit().putString("internal_token", t).apply(); }
        return t;
    }

    static Intent mark(Context c, Intent i) { return i.putExtra(EXTRA, token(c)); }

    static boolean isOurs(Context c, Intent i) {
        try { return matches(i.getStringExtra(EXTRA), token(c)); } catch (Throwable t) { return false; }
    }

    /** Pure. */
    static boolean matches(String got, String expected) { return got != null && expected != null && !got.isEmpty() && got.equals(expected); }
}
