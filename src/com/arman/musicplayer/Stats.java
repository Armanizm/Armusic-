package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Local listening history: play counts, last played, listening time per day. Stays on the phone. */
public class Stats {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("stats", Context.MODE_PRIVATE); }

    static JSONObject obj(Context c, String k) {
        // v11.0: the big blobs live in the SQLite store (Store.java); small values stay in prefs
        try { return new JSONObject(Store.moved("stats", k) ? Store.get(c, "stats/" + k, "{}") : p(c).getString(k, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** v20.4: the stored text of a blob (cheap change check for caches; "{}" when empty). */
    static String raw(Context c, String k) {
        try { return Store.moved("stats", k) ? Store.get(c, "stats/" + k, "{}") : p(c).getString(k, "{}"); } catch (Exception e) { return "{}"; }
    }

    static void put(Context c, String k, String v) {
        if (Store.moved("stats", k)) Store.put(c, "stats/" + k, v); else p(c).edit().putString(k, v).apply();
    }

    /** 0 night (0-6), 1 morning (6-12), 2 afternoon (12-18), 3 evening (18-24). */
    static int bucket(long ms) { java.util.Calendar c = java.util.Calendar.getInstance(); c.setTimeInMillis(ms); return c.get(java.util.Calendar.HOUR_OF_DAY) / 6; }
    static final String[] BUCKETS = {"Late night", "Morning", "Afternoon", "Evening"};
    static String day(long ms) { return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(ms)); }

    public static synchronized void countPlay(Context c, PlayerService.Track t) {
        if (t == null || t.uri == null) return;
        try {
            JSONObject counts = obj(c, "counts"), last = obj(c, "last"), artists = obj(c, "artists");
            counts.put(t.uri, counts.optInt(t.uri) + 1);
            if (!t.live) {   // v8.4: when in the day he plays it
                JSONObject hours = obj(c, "hours");
                JSONArray hb = hours.optJSONArray(t.uri);
                if (hb == null) { hb = new JSONArray(); for (int i = 0; i < 4; i++) hb.put(0); }
                int b = bucket(System.currentTimeMillis());
                hb.put(b, hb.optInt(b) + 1);
                hours.put(t.uri, hb);
                if (hours.toString().length() < 300000) put(c, "hours", hours.toString());
            }
            last.put(t.uri, System.currentTimeMillis());
            logDay(c, t);
            String a = t.artist == null || t.artist.isEmpty() ? "" : t.artist;
            if (!a.isEmpty() && !t.live) artists.put(a, artists.optInt(a) + 1);
            // v6.8: songs he plays one after another are linked (co-listening; works for any language)
            String prev = p(c).getString("prevUri", null);
            long prevAt = p(c).getLong("prevAt", 0);
            if (prev != null && !prev.equals(t.uri) && !t.live && System.currentTimeMillis() - prevAt < 20 * 60000L) {
                JSONObject pairs = obj(c, "pairs");
                link(pairs, prev, t.uri); link(pairs, t.uri, prev);
                if (pairs.toString().length() < 400000) put(c, "pairs", pairs.toString());
            }
            if (!t.live) p(c).edit().putString("prevUri", t.uri).putLong("prevAt", System.currentTimeMillis()).apply();
            put(c, "counts", counts.toString()); put(c, "last", last.toString()); put(c, "artists", artists.toString());
            p(c).edit().putInt("total", p(c).getInt("total", 0) + 1).apply();
        } catch (Exception e) { AppLog.w(c, "Stats.countPlay", e); }
    }

    /** v9.1: per-day plays for the weekly recap (last 15 days kept). */
    static void logDay(Context c, PlayerService.Track t) {
        try {
            JSONObject log = obj(c, "dlog");
            String d = day(System.currentTimeMillis());
            JSONObject e = log.optJSONObject(d);
            if (e == null) {
                e = new JSONObject(); e.put("s", new JSONObject()); e.put("a", new JSONObject()); e.put("n", new JSONObject());
                JSONArray b = new JSONArray(); for (int i = 0; i < 4; i++) b.put(0); e.put("b", b);
                log.put(d, e);
            }
            JSONObject s = e.getJSONObject("s");
            s.put(t.uri, s.optInt(t.uri) + 1);
            e.getJSONObject("n").put(t.uri, t.title + (t.artist == null || t.artist.isEmpty() ? "" : " — " + t.artist));
            if (t.artist != null && !t.artist.isEmpty() && !t.live) { JSONObject a = e.getJSONObject("a"); a.put(t.artist, a.optInt(t.artist) + 1); }
            JSONArray b = e.getJSONArray("b"); int k = bucket(System.currentTimeMillis()); b.put(k, b.optInt(k) + 1);
            while (log.length() > 15) {
                java.util.Iterator<String> it = log.keys(); String oldest = null;
                while (it.hasNext()) { String x = it.next(); if (oldest == null || x.compareTo(oldest) < 0) oldest = x; }
                log.remove(oldest);
            }
            put(c, "dlog", log.toString());
        } catch (Exception ignored) { AppLog.w("Stats/logDay", ignored); }
    }

    /** Sums the last 7 days: [songs map, names map, artists map, buckets[4], plays]. */
    static Object[] week(Context c) {
        JSONObject log = obj(c, "dlog");
        java.util.Map<String, Integer> s = new java.util.HashMap<>(), a = new java.util.HashMap<>();
        java.util.Map<String, String> n = new java.util.HashMap<>();
        int[] b = new int[4]; int plays = 0;
        long now = System.currentTimeMillis();
        for (int i = 0; i < 7; i++) {
            JSONObject e = log.optJSONObject(day(now - i * 86400000L));
            if (e == null) continue;
            JSONObject ss = e.optJSONObject("s"), aa = e.optJSONObject("a"), nn = e.optJSONObject("n");
            JSONArray bb = e.optJSONArray("b");
            if (ss != null) { java.util.Iterator<String> it = ss.keys(); while (it.hasNext()) { String k = it.next(); int v = ss.optInt(k); s.put(k, (s.containsKey(k) ? s.get(k) : 0) + v); plays += v; } }
            if (aa != null) { java.util.Iterator<String> it = aa.keys(); while (it.hasNext()) { String k = it.next(); a.put(k, (a.containsKey(k) ? a.get(k) : 0) + aa.optInt(k)); } }
            if (nn != null) { java.util.Iterator<String> it = nn.keys(); while (it.hasNext()) { String k = it.next(); n.put(k, nn.optString(k)); } }
            if (bb != null) for (int q = 0; q < 4; q++) b[q] += bb.optInt(q);
        }
        return new Object[]{s, n, a, b, plays};
    }

    static void link(JSONObject pairs, String a, String b) throws Exception {
        JSONObject m = pairs.optJSONObject(a);
        if (m == null) { m = new JSONObject(); pairs.put(a, m); }
        m.put(b, m.optInt(b) + 1);
    }

    public static synchronized void addTime(Context c, long ms) {
        if (ms <= 0) return;
        try {
            JSONObject days = obj(c, "days");
            String d = day(System.currentTimeMillis());
            days.put(d, days.optLong(d) + ms);
            if (days.length() > 60) {
                java.util.Iterator<String> it = days.keys();
                String oldest = null;
                while (it.hasNext()) { String k = it.next(); if (oldest == null || k.compareTo(oldest) < 0) oldest = k; }
                if (oldest != null) days.remove(oldest);
            }
            put(c, "days", days.toString());
        } catch (Exception ignored) { AppLog.w("Stats/addTime", ignored); }
    }

    public static int count(JSONObject counts, PlayerService.Track t) { return t.uri == null ? 0 : counts.optInt(t.uri); }

    public static void clear(Context c) { p(c).edit().clear().apply(); Store.clearPrefix(c, "stats"); }
}
