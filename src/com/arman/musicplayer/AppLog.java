package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * v11.0: a tiny log of problems the app caught and kept going after (last 50, with time),
 * kept in prefs "crash" next to the background-crash record from v10.0 ("last", "n").
 * Shown in Settings > Error report so he can copy or share it.
 */
final class AppLog {
    private AppLog() {}

    @android.annotation.SuppressLint("StaticFieldLeak")   // v17.5: init() stores the application context only
    static volatile Context app;
    static final int MAX = 50;

    static void init(Context c) { if (c != null) app = c.getApplicationContext(); }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("crash", Context.MODE_PRIVATE); }

    /** A swallowed exception: where it happened and what it was. */
    static final java.util.HashMap<String, Long> lastW = new java.util.HashMap<>();
    static void w(Context c, String where, Throwable e) {
        long now = System.currentTimeMillis();   // v11.2: a busy loop can't flood the report or the disk
        synchronized (lastW) {
            Long t = lastW.get(where);
            if (t != null && now - t < 30000) return;
            lastW.put(where, now);
        }
        if (isOom(e)) freeMemory();
        final Context cc = c;
        final String msg = where + ": " + (e == null ? "?" : e.getClass().getSimpleName() + " " + String.valueOf(e.getMessage()));
        // v26.3: written on its own thread. Before, every caught problem parsed and rewrote the log on the
        // thread that hit it, often the main thread, which could stutter a scroll right when something went wrong.
        try { WRITER.execute(() -> add(cc, "W", msg, e)); } catch (Throwable x) { add(cc, "W", msg, e); }
    }

    private static final java.util.concurrent.ExecutorService WRITER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "applog");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** Pure: is this (or what caused it) the phone running out of memory? */
    static boolean isOom(Throwable e) {
        for (int i = 0; e != null && i < 8; i++, e = e.getCause()) if (e instanceof OutOfMemoryError) return true;
        return false;
    }

    private static volatile long lastFree;
    /** v26.3: a caught out-of-memory drops the older cached covers right away, so the next screens have room instead of
     *  failing too. At most every 10 s. */
    static void freeMemory() {
        long now = System.currentTimeMillis();
        if (now - lastFree < 10000) return;
        lastFree = now;
        // older covers go, the ones on screen stay
        try { ImageLoader.trim(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW); } catch (Throwable ignored) { /* best effort */ }
    }

    static void w(String where, Throwable e) { w(app, where, e); }

    static void i(Context c, String msg) { add(c, "I", msg, null); }

    static synchronized void add(Context c, String level, String msg, Throwable e) {
        if (c == null) c = app;
        if (c == null) return;
        try {
            SharedPreferences sp = p(c);
            JSONArray a;
            try { a = new JSONArray(sp.getString("log", "[]")); } catch (Exception x) { a = new JSONArray(); }
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("l", level);
            String m = msg == null ? "" : msg;
            if (e != null && "W".equals(level)) {
                StackTraceElement[] st = e.getStackTrace();
                if (st != null && st.length > 0) m += " @ " + st[0].getClassName().replace("com.arman.musicplayer.", "") + "." + st[0].getMethodName() + ":" + st[0].getLineNumber();
            }
            o.put("m", m.length() > 400 ? m.substring(0, 400) : m);
            // the same message again within a minute just bumps a counter
            JSONObject last = a.length() > 0 ? a.optJSONObject(a.length() - 1) : null;
            if (last != null && last.optString("m").equals(o.optString("m")) && o.optLong("t") - last.optLong("t") < 60000) {
                last.put("x", last.optInt("x", 1) + 1);
            } else a.put(o);
            JSONArray out = new JSONArray();
            for (int i = Math.max(0, a.length() - MAX); i < a.length(); i++) out.put(a.get(i));
            sp.edit().putString("log", out.toString()).apply();
        } catch (Throwable ignored) { /* logging must never break the app */ }
    }

    /** Everything, newest first, as plain text for the report page and for sharing. */
    static String text(Context c) {
        StringBuilder sb = new StringBuilder();
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US);
        SharedPreferences sp = p(c);
        String last = sp.getString("last", null);
        if (last != null) {
            int n = sp.getInt("n", 0);
            String body = last;
            try {
                int sp1 = last.indexOf(' ');
                long t = Long.parseLong(last.substring(0, sp1));
                body = f.format(new java.util.Date(t)) + " " + last.substring(sp1 + 1);
            } catch (Exception ignored) { L.d("AppLog/text", ignored); }
            sb.append("Background crashes caught: ").append(n).append("\nLast one: ").append(body).append("\n\n");
        }
        try {
            JSONArray a = new JSONArray(sp.getString("log", "[]"));
            for (int i = a.length() - 1; i >= 0; i--) {
                JSONObject o = a.getJSONObject(i);
                sb.append(f.format(new java.util.Date(o.optLong("t")))).append("  ").append(o.optString("l")).append("  ").append(o.optString("m"));
                if (o.optInt("x", 1) > 1) sb.append("  (x").append(o.optInt("x")).append(")");
                sb.append('\n');
            }
        } catch (Exception ignored) { L.d("AppLog/text#2", ignored); }
        return sb.toString().trim();
    }

    static int count(Context c) {
        try { return new JSONArray(p(c).getString("log", "[]")).length() + (p(c).contains("last") ? 1 : 0); } catch (Exception e) { return 0; }
    }

    /** v25.9: which parts of the app quietly caught errors in the last 7 days, most first (area, count). */
    static java.util.List<String[]> topAreas(JSONArray log, long now, int n) {
        java.util.LinkedHashMap<String, Integer> m = new java.util.LinkedHashMap<>();
        if (log != null) for (int i = 0; i < log.length(); i++) {
            JSONObject o = log.optJSONObject(i);
            if (o == null || !"W".equals(o.optString("l")) || now - o.optLong("t") > 7L * 86400000L) continue;
            String msg = o.optString("m");
            int cut = msg.length();
            for (char ch : new char[]{'/', ':', '#', ' '}) { int k = msg.indexOf(ch); if (k > 0 && k < cut) cut = k; }
            String area = msg.substring(0, cut).trim();
            if (area.isEmpty()) area = "?";
            Integer was = m.get(area);
            m.put(area, (was == null ? 0 : was) + Math.max(1, o.optInt("x", 1)));
        }
        java.util.ArrayList<java.util.Map.Entry<String, Integer>> es = new java.util.ArrayList<>(m.entrySet());
        java.util.Collections.sort(es, (x, y) -> y.getValue() - x.getValue());
        java.util.ArrayList<String[]> out = new java.util.ArrayList<>();
        for (int i = 0; i < es.size() && i < n; i++) out.add(new String[]{es.get(i).getKey(), String.valueOf(es.get(i).getValue())});
        return out;
    }

    static java.util.List<String[]> topAreas(Context c, int n) {
        try { return topAreas(new JSONArray(p(c).getString("log", "[]")), System.currentTimeMillis(), n); }
        catch (Exception e) { return new java.util.ArrayList<>(); }
    }

    static void clear(Context c) { p(c).edit().clear().apply(); }
}
