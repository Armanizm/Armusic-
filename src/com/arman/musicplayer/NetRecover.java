package com.arman.musicplayer;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

/**
 * v22.8: radio and online songs that lose the connection come back by themselves.
 * A network error on an online item is retried a few times with growing gaps (2, 4, 8, 16, 30, 30 s),
 * and straight away when Android says a network is back. Local files and real "no such file" errors are not retried.
 */
final class NetRecover {
    private NetRecover() {}

    static final int MAX_TRIES = 6;
    /** v23.3: a station failing while the phone is online is most likely down itself: give up sooner. */
    static final int MAX_TRIES_ONLINE_LIVE = 3;
    static final int IO_FILE_NOT_FOUND = 2005, PARSE_CONTAINER_UNSUPPORTED = 3003, PARSE_MANIFEST_UNSUPPORTED = 3004;

    /** v23.3: a live station that is gone for good (online, and the server says no or sends nothing playable). */
    static boolean stationGone(int code, boolean live, boolean online) {
        if (!live || !online) return false;
        return code == IO_FILE_NOT_FOUND || code == PARSE_CONTAINER_UNSUPPORTED || code == PARSE_MANIFEST_UNSUPPORTED;
    }

    /** v23.3: same as retryable, but a live station with a working network gets fewer tries. */
    static boolean retryable(int code, String uri, boolean live, int tries, boolean online) {
        if (live && online && tries >= MAX_TRIES_ONLINE_LIVE) return false;
        return retryable(code, uri, live, tries);
    }

    // Media3 PlaybackException codes (kept as numbers so the unit test needs no Android player)
    static final int IO_UNSPECIFIED = 2000, IO_CONN_FAILED = 2001, IO_CONN_TIMEOUT = 2002, IO_BAD_HTTP = 2004, TIMEOUT = 1003;

    /** True when this error on this item is worth another try once the connection is back. */
    static boolean retryable(int code, String uri, boolean live, int tries) {
        if (tries >= MAX_TRIES || uri == null || !(uri.startsWith("http://") || uri.startsWith("https://"))) return false;
        if (code == IO_CONN_FAILED || code == IO_CONN_TIMEOUT || code == TIMEOUT || code == IO_UNSPECIFIED) return true;
        return live && code == IO_BAD_HTTP;   // stations often answer 503 for a moment while restarting
    }

    /** Gap before try number {@code tries} (0-based): 2 s, 4 s, 8 s, 16 s, then 30 s. */
    static long delayMs(int tries) {
        long d = 2000L << Math.max(0, Math.min(tries, 4));
        return Math.min(d, 30000L);
    }

    /** True when the phone has a network that reaches the internet (true when it can't tell, so we still try). */
    static boolean online(Context c) {
        try { return online((ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE)); }
        catch (Throwable t) { return true; }
    }

    static boolean online(ConnectivityManager cm) {
        try {
            if (cm == null) return true;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            return nc == null || nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable t) { return true; }
    }
}
