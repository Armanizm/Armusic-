package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;

/**
 * v23.3: radio stations that stopped answering while the phone was online are hidden from station lists
 * for a day, so the same dead link isn't offered again and again. Kept in the small "deadst" prefs file.
 */
final class DeadStations {
    private DeadStations() {}

    static final long HIDE_MS = 24L * 3600 * 1000;
    static final int CAP = 300;
    private static final Map<String, Long> dead = new HashMap<>();
    private static volatile SharedPreferences sp;

    static void init(Context c) {
        if (sp != null) return;
        try {
            SharedPreferences p = c.getApplicationContext().getSharedPreferences("deadst", Context.MODE_PRIVATE);
            long now = System.currentTimeMillis();
            synchronized (dead) {
                for (Map.Entry<String, ?> e : p.getAll().entrySet())
                    if (e.getValue() instanceof Long && now - (Long) e.getValue() < HIDE_MS) dead.put(e.getKey(), (Long) e.getValue());
            }
            sp = p;
        } catch (Throwable t) { AppLog.w("DeadStations.init", t); }
    }

    static void mark(Context c, String uri) {
        if (uri == null) return;
        init(c);
        long now = System.currentTimeMillis();
        synchronized (dead) {
            put(dead, uri, now);
            try {
                SharedPreferences.Editor e = sp.edit().clear();
                for (Map.Entry<String, Long> x : dead.entrySet()) e.putLong(x.getKey(), x.getValue());
                e.apply();
            } catch (Throwable t) { AppLog.w("DeadStations.mark", t); }
        }
    }

    /** Pure rule, tested: drop expired entries and the oldest past the cap. */
    static void put(Map<String, Long> m, String uri, long now) {
        m.entrySet().removeIf(x -> now - x.getValue() >= HIDE_MS);
        m.put(uri, now);
        while (m.size() > CAP) {
            String old = null; long t = Long.MAX_VALUE;
            for (Map.Entry<String, Long> x : m.entrySet()) if (x.getValue() < t) { t = x.getValue(); old = x.getKey(); }
            m.remove(old);
        }
    }

    static boolean isDead(String uri) {
        if (uri == null) return false;
        synchronized (dead) {
            Long t = dead.get(uri);
            return t != null && System.currentTimeMillis() - t < HIDE_MS;
        }
    }

    static void forget(String uri) {
        if (uri == null) return;
        synchronized (dead) {
            if (dead.remove(uri) == null) return;
            try { if (sp != null) sp.edit().remove(uri).apply(); } catch (Throwable t) { AppLog.w("DeadStations.forget", t); }
        }
    }
}
