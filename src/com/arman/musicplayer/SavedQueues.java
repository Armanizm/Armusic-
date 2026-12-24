package com.arman.musicplayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * v20.1 saved named queues (Musicolet-style): save the queue under a name, switch back to it later, delete it.
 * Up to {@link #MAX}; saving one more drops the oldest, saving under an existing name replaces it.
 * Stored in Store "ui/savedQueues" like the resume queue (tracks as JSON), so they survive restarts and backups.
 */
final class SavedQueues {
    static final int MAX = 10;
    static final String KEY = "ui/namedQueues";   // (prefs "savedQueues" is the automatic history of earlier queues)

    static final class Q {
        String name;
        long at;
        int index;
        final List<PlayerService.Track> tracks = new ArrayList<>();
    }

    private SavedQueues() { }

    static List<Q> parse(String json) {
        List<Q> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json == null || json.isEmpty() ? "[]" : json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Q q = new Q();
                q.name = o.optString("name"); q.at = o.optLong("at"); q.index = o.optInt("index");
                JSONArray t = o.optJSONArray("tracks");
                q.tracks.addAll(PlayerService.tracksFromJson(t == null ? "[]" : t.toString()));
                if (!q.name.isEmpty() && !q.tracks.isEmpty()) out.add(q);
            }
        } catch (Exception e) { AppLog.w("SavedQueues/parse", e); }
        return out;
    }

    static String json(List<Q> l) {
        JSONArray a = new JSONArray();
        try {
            for (Q q : l) {
                JSONObject o = new JSONObject();
                o.put("name", q.name); o.put("at", q.at); o.put("index", q.index);
                o.put("tracks", PlayerService.tracksToJson(q.tracks));
                a.put(o);
            }
        } catch (Exception e) { AppLog.w("SavedQueues/json", e); }
        return a.toString();
    }

    /** Pure: the list after saving [tracks] as [name] at [now]; newest first. Returns the same list object. */
    static List<Q> save(List<Q> l, String name, List<PlayerService.Track> tracks, int index, long now) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || tracks == null || tracks.isEmpty()) return l;
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).name.equalsIgnoreCase(n)) l.remove(i);
        Q q = new Q();
        q.name = n; q.at = now; q.index = Math.max(0, Math.min(index, tracks.size() - 1));
        q.tracks.addAll(tracks);
        l.add(0, q);
        while (l.size() > MAX) {   // drop the oldest
            int old = 0;
            for (int i = 1; i < l.size(); i++) if (l.get(i).at < l.get(old).at) old = i;
            l.remove(old);
        }
        return l;
    }

    static boolean delete(List<Q> l, String name) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).name.equals(name)) { l.remove(i); return true; }
        return false;
    }

    /** A free default name: "Queue 1", "Queue 2", … */
    static String nextName(List<Q> l, String base) {
        for (int n = 1; ; n++) {
            String c = base + " " + n;
            boolean used = false;
            for (Q q : l) if (q.name.equalsIgnoreCase(c)) { used = true; break; }
            if (!used) return c;
        }
    }

    static List<Q> load(android.content.Context c) { return parse(Store.get(c, KEY, "[]")); }
    static void store(android.content.Context c, List<Q> l) { Store.put(c, KEY, json(l)); }
}
