package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** v21.7: keeps the last good contents of each online shelf, so a shelf whose source fails
 *  (no network, filtering) shows what it had last time instead of staying empty. */
final class ShelfCache {
    private ShelfCache() { }
    static final long MAX_AGE_MS = 14L * 24 * 3600 * 1000;

    static SharedPreferences p(Context c) { return c.getSharedPreferences("shelves", Context.MODE_PRIVATE); }

    static void save(Context c, String key, List<MainActivity.Ent> l) {
        if (c == null || l == null || l.isEmpty()) return;
        String j = toJson(l);
        if (j == null) return;
        p(c).edit().putString(key, j).putLong(key + "#t", System.currentTimeMillis()).apply();
    }

    static List<MainActivity.Ent> load(Context c, String key) {
        List<MainActivity.Ent> out = new ArrayList<>();
        if (c == null) return out;
        try {
            SharedPreferences sp = p(c);
            if (System.currentTimeMillis() - sp.getLong(key + "#t", 0) > MAX_AGE_MS) return out;
            String j = sp.getString(key, null);
            if (j != null) out = fromJson(j);
        } catch (Exception x) { AppLog.w("ShelfCache.load", x); }
        return out;
    }

    /** Ents carrying preset tracks aren't kept (their tracks would go stale). */
    static String toJson(List<MainActivity.Ent> l) {
        try {
            JSONArray a = new JSONArray();
            for (MainActivity.Ent e : l) {
                if (e == null || e.tracks != null || e.id == null) continue;
                a.put(new JSONObject().put("k", e.kind).put("src", e.src == null ? "" : e.src).put("id", e.id)
                        .put("n", e.name == null ? "" : e.name).put("s", e.sub == null ? "" : e.sub).put("a", e.art == null ? "" : e.art));
            }
            return a.length() == 0 ? null : a.toString();
        } catch (Exception x) { return null; }
    }

    static List<MainActivity.Ent> fromJson(String s) throws Exception {
        List<MainActivity.Ent> out = new ArrayList<>();
        JSONArray a = new JSONArray(s);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            MainActivity.Ent e = new MainActivity.Ent();
            e.kind = o.optInt("k"); e.src = emptyNull(o.optString("src")); e.id = o.optString("id");
            e.name = o.optString("n"); e.sub = o.optString("s"); e.art = emptyNull(o.optString("a"));
            out.add(e);
        }
        return out;
    }

    static String emptyNull(String s) { return s == null || s.isEmpty() ? null : s; }
}
