package com.arman.musicplayer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

/** v26.3: moved out of PlayerService unchanged. v19.0: only this app may send play/pause/next/previous/stop. */
final class Control {
    private Control() {}

    /** The service is exported (Media3 controllers and Android Auto need that), so any app could send it these
     *  actions. Every intent the app builds carries a random per-install token; others are ignored. */
    static final String EXTRA_TOKEN = "com.arman.musicplayer.CONTROL_TOKEN";
    private static volatile String tok;

    /** This install's control token (128 random bits, kept in the never-backed-up "keys" prefs). */
    static String token(Context c) {
        String t = tok;
        if (t != null) return t;
        synchronized (Control.class) {
            if (tok != null) return tok;
            SharedPreferences sp = c.getApplicationContext().getSharedPreferences("keys", Context.MODE_PRIVATE);
            t = sp.getString("svcTok", null);
            if (t == null || t.length() < 32) {
                byte[] b = new byte[16];
                new java.security.SecureRandom().nextBytes(b);
                StringBuilder x = new StringBuilder();
                for (byte v : b) x.append(String.format(java.util.Locale.US, "%02x", v));
                t = x.toString();
                sp.edit().putString("svcTok", t).apply();
            }
            tok = t;
            return t;
        }
    }

    /** An intent for one of the control actions, with the token. */
    static Intent control(Context c, String action) {
        return new Intent(c, PlayerService.class).setAction(action).putExtra(EXTRA_TOKEN, token(c));
    }

    static boolean isControl(String a) {
        return PlayerService.A_PLAY.equals(a) || PlayerService.A_TOGGLE.equals(a) || PlayerService.A_NEXT.equals(a) || PlayerService.A_PREV.equals(a) || PlayerService.A_STOP.equals(a);
    }

    /** Pure: does the intent's token match? Constant-time compare. */
    static boolean tokenMatches(String given, String mine) {
        if (given == null || mine == null) return false;
        return java.security.MessageDigest.isEqual(given.getBytes(java.nio.charset.StandardCharsets.UTF_8), mine.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static boolean trusted(Context c, Intent i) {
        try { return tokenMatches(i.getStringExtra(EXTRA_TOKEN), token(c)); } catch (Throwable e) { return false; }   // a malformed extra
    }

    public static void send(Context c, String action) {
        Intent it = control(c, action);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(it); else c.startService(it);
        } catch (Throwable e) { AppLog.w("service send " + action, e); }   // v16.1: a background start refusal must not crash the app
    }
}
