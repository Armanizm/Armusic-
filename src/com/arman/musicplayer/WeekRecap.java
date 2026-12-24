package com.arman.musicplayer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.arman.musicplayer.MainActivity.SUB;
import static com.arman.musicplayer.MainActivity.TXT;
import static com.arman.musicplayer.MainActivity.WC;
import static com.arman.musicplayer.MainActivity.MP;

/** Your week: a short recap of what was played in the last 7 days. (Moved from V12 in v17.9, code unchanged.) */
final class WeekRecap {
    private WeekRecap() {}

    // ---------------- 8. weekly recap ----------------
    static void weekRecap(final MainActivity a) {
        try {
            JSONObject log = Stats.obj(a, "dlog"), days = Stats.obj(a, "days");
            long now = System.currentTimeMillis(), dayMs = 86400000L;
            long thisWeek = 0, lastWeek = 0;
            for (int i = 0; i < 14; i++) { long v = days.optLong(Stats.day(now - i * dayMs)); if (i < 7) thisWeek += v; else lastWeek += v; }
            Map<String, Integer> songs = new HashMap<>(), artists = new HashMap<>();
            Map<String, String> names = new HashMap<>();
            int[] buckets = new int[4];
            Set<String> earlier = new HashSet<>();
            for (int i = 0; i < 15; i++) {
                JSONObject e = log.optJSONObject(Stats.day(now - i * dayMs));
                if (e == null) continue;
                JSONObject s = e.optJSONObject("s"), ar = e.optJSONObject("a"), nm = e.optJSONObject("n");
                JSONArray b = e.optJSONArray("b");
                if (i >= 7) { if (s != null) for (java.util.Iterator<String> it = s.keys(); it.hasNext(); ) earlier.add(it.next()); continue; }
                if (s != null) for (java.util.Iterator<String> it = s.keys(); it.hasNext(); ) { String k = it.next(); songs.put(k,
                        songs.containsKey(k) ? songs.get(k) + s.optInt(k) : s.optInt(k)); }
                if (ar != null) for (java.util.Iterator<String> it = ar.keys(); it.hasNext(); ) { String k = it.next(); artists.put(k,
                        artists.containsKey(k) ? artists.get(k) + ar.optInt(k) : ar.optInt(k)); }
                if (nm != null) for (java.util.Iterator<String> it = nm.keys(); it.hasNext(); ) { String k = it.next(); names.put(k, nm.optString(k)); }
                if (b != null) for (int k = 0; k < 4; k++) buckets[k] += b.optInt(k);
            }
            int newOnes = 0; for (String k : songs.keySet()) if (!earlier.contains(k)) newOnes++;
            int bb = 0; for (int k = 1; k < 4; k++) if (buckets[k] > buckets[bb]) bb = k;
            StringBuilder sb = new StringBuilder();
            sb.append(Tr.t("Listening time")).append(": ").append(mins(thisWeek));
            if (lastWeek > 0) { long ch = Math.round((thisWeek - lastWeek) * 100.0 / lastWeek); sb.append(" (").append(ch >= 0 ? "+" :
                    "").append(ch).append("%)"); }
            sb.append("\n").append(Tr.t("Songs played")).append(": ").append(songs.size());
            sb.append("\n").append(Tr.t("New to you this week")).append(": ").append(newOnes);
            if (buckets[bb] > 0) sb.append("\n").append(Tr.t("You listened most")).append(": ").append(Tr.t(Stats.BUCKETS[bb]));
            List<String> ta = top(artists, 5);
            if (!ta.isEmpty()) { sb.append("\n\n").append(Tr.t("Top artists")).append("\n"); for (String s : ta) sb.append("• ").append(s).append("\n"); }
            List<String> ts = top(songs, 5);
            if (!ts.isEmpty()) { sb.append("\n").append(Tr.t("Top songs")).append("\n"); for (String s :
                    ts) sb.append("• ").append(names.containsKey(s) ? names.get(s) : s).append("\n"); }
            if (songs.isEmpty()) sb.append("\n\n").append(Tr.t("Play some music this week and your recap fills in."));
            a.new SBuilder(a).setTitle(Tr.t("Your week")).setMessage(sb.toString().trim()).setPositiveButton("OK", null).show();
        } catch (Throwable t) { AppLog.w("weekRecap", t); a.toast("Couldn't build the recap"); }
    }

    static String mins(long ms) { long m = ms / 60000; return m >= 60 ? (m / 60) + " h " + (m % 60) + " min" : m + " min"; }

    static List<String> top(final Map<String, Integer> m, int n) {
        List<String> k = new ArrayList<>(m.keySet());
        java.util.Collections.sort(k, (x, y) -> m.get(y) - m.get(x));
        return k.subList(0, Math.min(n, k.size()));
    }
}
