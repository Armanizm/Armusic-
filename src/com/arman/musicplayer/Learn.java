package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v10.0 taste learning extras, kept out of MainActivity:
 *  - accuracy meter: how many suggested songs he keeps vs skips, per week
 *  - listening profiles: what he plays while focusing, falling asleep, or normally
 *  - familiar <-> discovery balance for mixes
 *  - session mood for autoplay
 */
public final class Learn {
    private Learn() {}

    static SharedPreferences p(Context c) { return c.getSharedPreferences("learn", Context.MODE_PRIVATE); }

    static JSONObject obj(Context c, String k) {
        try { return new JSONObject(p(c).getString(k, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    // ------------------------------------------------------------ profiles
    static final String[] MODES = {"normal", "focus", "sleep"};

    /** What he's doing right now, judged from the app: focus timer running, or a sleep timer set. */
    static String mode() {
        try {
            if (Pomodoro.running && !Pomodoro.onBreak) return "focus";
            if (PlayerSettings.sleepAt > 0 || PlayerSettings.sleepEndOfSong) return "sleep";
        } catch (Throwable ignored) { AppLog.w("Learn/mode", ignored); }
        return "normal";
    }

    static void bump(Context c, String key, String uri, int d) {
        try {
            JSONObject o = obj(c, key);
            o.put(uri, o.optInt(uri) + d);
            if (o.length() > 4000) return;
            p(c).edit().putString(key, o.toString()).apply();
        } catch (Exception ignored) { AppLog.w("Learn/bump", ignored); }
    }

    /** Called when a song counts as played. */
    static synchronized void onPlay(Context c, PlayerService.Track t) {
        if (t == null || t.uri == null || t.live) return;
        String m = mode();
        bump(c, "play_" + m, t.uri, 1);
        if (wasSuggested(t)) acc(c, true);
        todPlay(c, t.uri);
    }

    // ------------------------------------------------------------ v11.0 time of day
    /** Parts of his day: 0 morning 5-12, 1 afternoon 12-17, 2 evening 17-22, 3 night 22-5. */
    static final String[] TOD = {"Morning", "Afternoon", "Evening", "Night"};

    static int tod(long ms) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(ms);
        int h = cal.get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 5 && h < 12 ? 0 : h >= 12 && h < 17 ? 1 : h >= 17 && h < 22 ? 2 : 3;
    }

    /** Plays per part of day, by song: prefs learn/tod {uri: [m, a, e, n]}. */
    static void todPlay(Context c, String uri) {
        try {
            JSONObject o = obj(c, "tod");
            JSONArray a = o.optJSONArray(uri);
            if (a == null) { a = new JSONArray(); for (int i = 0; i < 4; i++) a.put(0); }
            int b = tod(System.currentTimeMillis());
            a.put(b, a.optInt(b) + 1);
            o.put(uri, a);
            String js = o.toString();
            if (js.length() < 300000) p(c).edit().putString("tod", js).apply();
        } catch (Exception e) { AppLog.w(c, "Learn.todPlay", e); }
    }

    /** Share of a song's plays that fell in part [b], or -1 if never played. */
    static double todShare(JSONObject tod, String uri, int b) {
        JSONArray a = tod.optJSONArray(uri);
        if (a == null) return -1;
        int tot = 0; for (int i = 0; i < 4; i++) tot += a.optInt(i);
        return tot == 0 ? -1 : a.optInt(b) / (double) tot;
    }

    /** Called when he skips a song early. */
    static synchronized void onSkip(Context c, PlayerService.Track t, int posMs) {
        if (t == null || t.uri == null || t.live || posMs > 30000) return;
        bump(c, "skip_" + mode(), t.uri, 1);
        if (wasSuggested(t)) acc(c, false);
    }

    /** How a song fits a profile: plays there minus skips there, -3..+3. */
    static double fit(JSONObject plays, JSONObject skips, String uri) {
        double v = plays.optInt(uri) - skips.optInt(uri) * 1.5;
        return Math.max(-3, Math.min(3, v));
    }

    static int modeSignals(Context c, String m) { return obj(c, "play_" + m).length() + obj(c, "skip_" + m).length(); }

    // ------------------------------------------------------------ accuracy meter
    static boolean wasSuggested(PlayerService.Track t) {
        return Taste.why.containsKey(t.uri) || (t.desc != null && t.desc.startsWith("Autoplay"));
    }

    static String week(long ms) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(ms);
        return cal.get(java.util.Calendar.YEAR) + "-" + cal.get(java.util.Calendar.WEEK_OF_YEAR);
    }

    static void acc(Context c, boolean kept) {
        try {
            JSONObject a = obj(c, "acc");
            String w = week(System.currentTimeMillis());
            JSONArray v = a.optJSONArray(w);
            if (v == null) { v = new JSONArray(); v.put(0); v.put(0); }
            v.put(kept ? 0 : 1, v.optInt(kept ? 0 : 1) + 1);
            a.put(w, v);
            if (a.length() > 12) {   // keep 12 weeks
                List<String> ks = new ArrayList<>();
                for (java.util.Iterator<String> it = a.keys(); it.hasNext(); ) ks.add(it.next());
                Collections.sort(ks);
                for (int i = 0; i < ks.size() - 12; i++) a.remove(ks.get(i));
            }
            p(c).edit().putString("acc", a.toString()).apply();
        } catch (Exception ignored) { AppLog.w("Learn/acc", ignored); }
    }

    /** {kept, skipped} for the week [weeksAgo] back. */
    static int[] accWeek(Context c, int weeksAgo) {
        JSONArray v = obj(c, "acc").optJSONArray(week(System.currentTimeMillis() - weeksAgo * 7L * 86400000L));
        return v == null ? new int[]{0, 0} : new int[]{v.optInt(0), v.optInt(1)};
    }

    /** Percent kept, or -1 with too little to judge. */
    static int pct(int[] v) { int n = v[0] + v[1]; return n < 5 ? -1 : Math.round(100f * v[0] / n); }

    // ------------------------------------------------------------ familiar <-> discovery
    /** 0 = all new discoveries, 100 = only songs he already loves. Default 34 (one in three). */
    static int familiar(Context c) { return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("familiar", 34); }

    // ------------------------------------------------------------ session mood
    /** Average sound of the local songs he just played, or null. */
    static double[] sessionSound(Context c, List<PlayerService.Track> recent) {
        double[] sum = null; int n = 0;
        for (PlayerService.Track t : recent) {
            if (t == null || t.uri == null) continue;
            double[] s = Sound.get(c, t.uri);
            if (s == null) continue;
            if (sum == null) sum = new double[s.length];
            for (int i = 0; i < s.length && i < sum.length; i++) sum[i] += s[i];
            n++;
        }
        if (sum == null || n == 0) return null;
        for (int i = 0; i < sum.length; i++) sum[i] /= n;
        return sum;
    }

    /** Tags the session shares, strongest first (used to search online for more of the same). */
    static List<String> sessionTags(Context c, List<PlayerService.Track> recent, int n) {
        JSONObject cache = Taste.cache(c);
        Map<String, Double> sum = new HashMap<>();
        for (PlayerService.Track t : recent) {
            if (t == null) continue;
            for (Map.Entry<String, Double> e : Taste.tags(cache, t).entrySet()) {
                Double cur = sum.get(e.getKey());
                sum.put(e.getKey(), (cur == null ? 0 : cur) + e.getValue());
            }
        }
        return Taste.topTags(sum, n);
    }

    /** Re-rank candidates: closer to the session's sound and to the current profile first. Stable for ties. */
    static List<PlayerService.Track> rankForSession(Context c, List<PlayerService.Track> cands, List<PlayerService.Track> recent) {
        final double[] ss = sessionSound(c, recent);
        String m = mode();
        final JSONObject mp = obj(c, "play_" + m), ms = obj(c, "skip_" + m);
        final Map<PlayerService.Track, Double> sc = new HashMap<>();
        for (int i = 0; i < cands.size(); i++) {
            PlayerService.Track t = cands.get(i);
            double v = -i * 0.05;   // keep the original order as a tie-breaker
            if (ss != null && t.uri != null) v += Sound.sim(ss, Sound.get(c, t.uri)) * 3;
            if (!"normal".equals(m) && t.uri != null) v += fit(mp, ms, t.uri) * 0.6;
            sc.put(t, v);
        }
        List<PlayerService.Track> out = new ArrayList<>(cands);
        Collections.sort(out, (a, b) -> Double.compare(sc.get(b), sc.get(a)));
        return out;
    }
}
