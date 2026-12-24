package com.arman.musicplayer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v20.5 «کتابخانه‌ی امن» (H2): favourites, playlists, saved queues, the resume queue and play stats point at songs by
 * their MediaStore uri (content://…/audio/media/<id>). After "clear data + restore", a new phone or a MediaStore
 * rebuild the ids change and all of it pointed at nothing. Now every stored song also carries its file path, and
 * stats keep a small uri → path index (only played / favourite songs) that goes into the backup. After each library
 * scan, entries whose uri is gone are moved to the song they really are: same full path → same path under the
 * storage root (another SD card / user) → same file name with the same length (±2 s).
 *
 * The first scan after the update also back-fills paths into the stored lists (one-time migration).
 */
final class Relink {
    static final String INDEX = "stats/uriPaths";   // {uri: "path|durationMs"}
    static final String PENDING = "relinkPending", MIGRATED = "relinkV205";

    private Relink() { }

    /** Path below the storage root: "/storage/emulated/0/Music/a.mp3" → "music/a.mp3" (lower case). */
    static String rel(String path) {
        if (path == null) return null;
        String p = path.replace('\\', '/');
        String low = p.toLowerCase(Locale.ROOT);
        int k = -1;
        if (low.startsWith("/storage/emulated/")) { int s = low.indexOf('/', 18); k = s; }
        else if (low.startsWith("/storage/")) { int s = low.indexOf('/', 9); k = s; }
        return k > 0 && k < low.length() - 1 ? low.substring(k + 1) : low;
    }

    static String fileName(String path) {
        if (path == null) return null;
        String p = path.replace('\\', '/');
        return p.substring(p.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
    }

    /** Lookup tables over the songs on the phone now. */
    static final class Index {
        final Map<String, PlayerService.Track> uris = new HashMap<>();   // uri → song (present now)
        final Map<String, PlayerService.Track> byPath = new HashMap<>(), byRel = new HashMap<>();
        final Map<String, List<PlayerService.Track>> byFile = new HashMap<>();
        Index(List<PlayerService.Track> local) {
            for (PlayerService.Track t : local) {
                if (t.uri == null) continue;
                uris.put(t.uri, t);
                if (t.path == null) continue;
                byPath.put(t.path.toLowerCase(Locale.ROOT), t);
                byRel.put(rel(t.path), t);
                String f = fileName(t.path);
                List<PlayerService.Track> l = byFile.get(f);
                if (l == null) { l = new java.util.ArrayList<>(); byFile.put(f, l); }
                l.add(t);
            }
        }
        boolean has(String uri) { return uri != null && uris.containsKey(uri); }

        /** The song now on the phone for a stored (uri, path, duration), or null when it isn't here. */
        PlayerService.Track find(String path, long dur) {
            if (path == null || path.isEmpty()) return null;
            PlayerService.Track t = byPath.get(path.toLowerCase(Locale.ROOT));
            if (t == null) t = byRel.get(rel(path));
            if (t == null) {
                List<PlayerService.Track> l = byFile.get(fileName(path));
                if (l != null) for (PlayerService.Track c : l)
                    if (l.size() == 1 && dur <= 0 || dur > 0 && Math.abs(c.duration - dur) <= 2000) { t = c; break; }
            }
            return t;
        }
    }

    /** Pure: rewrites a stored track array. Fills in missing paths for songs still here; moves gone uris to the
     *  song they are now. Returns the new JSON text, or null when nothing changed. [moves] collects old → new uri. */
    static String fixTracks(String json, Index ix, Map<String, String> oldPaths, Map<String, String> moves) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONArray a = new JSONArray(json);
            if (!fixArray(a, ix, oldPaths, moves)) return null;
            return a.toString();
        } catch (Exception e) { AppLog.w("Relink/fixTracks", e); return null; }
    }

    static boolean fixArray(JSONArray a, Index ix, Map<String, String> oldPaths, Map<String, String> moves) throws org.json.JSONException {
        boolean ch = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optBoolean("live")) continue;
            String uri = o.optString("uri", "");
            if (!uri.startsWith("content:")) continue;
            String path = o.optString("path", "");
            if (path.isEmpty() && oldPaths != null && oldPaths.containsKey(uri)) path = pathOf(oldPaths.get(uri));
            if (ix.has(uri)) {
                if (o.optString("path", "").isEmpty()) {   // migration: remember where the file is
                    PlayerService.Track here = ix.uris.get(uri);
                    if (here != null && here.path != null) { o.put("path", here.path); ch = true; }
                }
                continue;
            }
            PlayerService.Track t = ix.find(path, o.optLong("dur"));
            if (t == null) continue;
            o.put("uri", t.uri); o.put("path", t.path);
            if (o.has("art") && t.art != null) o.put("art", t.art);
            moves.put(uri, t.uri);
            ch = true;
        }
        return ch;
    }

    static String pathOf(String entry) { if (entry == null) return ""; int k = entry.lastIndexOf('|'); return k >= 0 ? entry.substring(0, k) : entry; }
    static long durOf(String entry) { try { int k = entry.lastIndexOf('|'); return k >= 0 ? Long.parseLong(entry.substring(k + 1)) : 0; } catch (Exception e) { return 0; } }

    /** Pure: old → new uri for every indexed song whose uri is gone but whose file is still here. */
    static Map<String, String> movesFromIndex(Map<String, String> oldPaths, Index ix) {
        Map<String, String> m = new HashMap<>();
        for (Map.Entry<String, String> e : oldPaths.entrySet()) {
            if (ix.has(e.getKey())) continue;
            PlayerService.Track t = ix.find(pathOf(e.getValue()), durOf(e.getValue()));
            if (t != null) m.put(e.getKey(), t.uri);
        }
        return m;
    }

    /** Pure: renames keys of a {uri: …} object; when two old uris land on one song their numbers add up. */
    static String renameKeys(String json, Map<String, String> moves, boolean nested) {
        if (json == null || moves.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            boolean ch = renameIn(o, moves);
            if (nested) for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                JSONObject in = o.optJSONObject(it.next());
                if (in != null && renameIn(in, moves)) ch = true;
            }
            return ch ? o.toString() : null;
        } catch (Exception e) { AppLog.w("Relink/renameKeys", e); return null; }
    }

    static boolean renameIn(JSONObject o, Map<String, String> moves) throws org.json.JSONException {
        boolean ch = false;
        for (Map.Entry<String, String> m : moves.entrySet()) {
            if (!o.has(m.getKey()) || m.getKey().equals(m.getValue())) continue;
            Object v = o.remove(m.getKey());
            Object have = o.opt(m.getValue());
            if (have == null) o.put(m.getValue(), v);
            else if (v instanceof Number && have instanceof Number) {
                if (v instanceof Long || have instanceof Long) o.put(m.getValue(), Math.max(((Number) v).longValue(), ((Number) have).longValue()));
                else o.put(m.getValue(), ((Number) v).intValue() + ((Number) have).intValue());
            }
            ch = true;
        }
        return ch;
    }

    /** Pure: the dlog (per-day) object: song counts "s" and names "n" are keyed by uri inside each day. */
    static String renameDlog(String json, Map<String, String> moves) {
        if (json == null || moves.isEmpty()) return null;
        try {
            JSONObject log = new JSONObject(json);
            boolean ch = false;
            for (Iterator<String> it = log.keys(); it.hasNext(); ) {
                JSONObject d = log.optJSONObject(it.next());
                if (d == null) continue;
                JSONObject s = d.optJSONObject("s"), n = d.optJSONObject("n");
                if (s != null && renameIn(s, moves)) ch = true;
                if (n != null && renameIn(n, moves)) ch = true;
            }
            return ch ? log.toString() : null;
        } catch (Exception e) { AppLog.w("Relink/renameDlog", e); return null; }
    }

    static Map<String, String> readIndex(String json) {
        Map<String, String> m = new HashMap<>();
        try { JSONObject o = new JSONObject(json == null || json.isEmpty() ? "{}" : json); for (Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); m.put(k, o.optString(k)); } }
        catch (Exception e) { AppLog.w("Relink/readIndex", e); }
        return m;
    }

    /** Pure: the new index: kept entries for songs that are not here (they may come back), plus every played or
     *  favourite song on the phone now, with its path and length. Capped at 6000 entries. */
    static String buildIndex(Map<String, String> old, Map<String, String> moves, java.util.Set<String> keep, List<PlayerService.Track> local) {
        JSONObject o = new JSONObject();
        try {
            for (PlayerService.Track t : local) if (t.uri != null && t.path != null && keep.contains(t.uri)) o.put(t.uri, t.path + "|" + t.duration);
            for (Map.Entry<String, String> e : old.entrySet()) {
                if (o.length() >= 6000) break;
                if (!o.has(e.getKey()) && !moves.containsKey(e.getKey()) && keep.contains(e.getKey())) o.put(e.getKey(), e.getValue());
            }
        } catch (Exception e) { AppLog.w("Relink/buildIndex", e); }
        return o.toString();
    }

    /** Runs after a library scan, on a background thread. Cheap when nothing needs moving. */
    static int run(Context c, List<PlayerService.Track> local, android.content.SharedPreferences prefs) {
        if (local == null || local.isEmpty()) return 0;
        Index ix = new Index(local);
        Map<String, String> oldPaths = readIndex(Store.get(c, INDEX, "{}"));
        boolean pending = prefs.getBoolean(PENDING, false), migrate = !prefs.getBoolean(MIGRATED, false);
        Map<String, String> moves = movesFromIndex(oldPaths, ix);
        int moved = 0;
        // stored track lists
        String[] lists = {"ui/favs"};
        if (pending || migrate || !moves.isEmpty() || anyGone(c, ix)) {
            for (String k : lists) { String v = fixTracks(Store.get(c, k, "[]"), ix, oldPaths, moves); if (v != null) Store.put(c, k, v); }
            String pl = fixWrapped(Store.get(c, "ui/playlists", "[]"), ix, oldPaths, moves); if (pl != null) Store.put(c, "ui/playlists", pl);
            String nq = fixWrapped(Store.get(c, SavedQueues.KEY, "[]"), ix, oldPaths, moves); if (nq != null) Store.put(c, SavedQueues.KEY, nq);
            android.content.SharedPreferences ui = c.getSharedPreferences("ui", Context.MODE_PRIVATE);
            String rq = fixTracks(ui.getString("resQueue", "[]"), ix, oldPaths, moves);
            if (rq != null) ui.edit().putString("resQueue", rq).apply();
        }
        moved = moves.size();
        if (!moves.isEmpty()) {
            for (String k : new String[]{"counts", "last", "hours", "skips"}) { String v = renameKeys(Stats.raw(c, k), moves, false); if (v != null) Stats.put(c, k, v); }
            String pr = renameKeys(Stats.raw(c, "pairs"), moves, true); if (pr != null) Stats.put(c, "pairs", pr);
            String dl = renameDlog(Stats.raw(c, "dlog"), moves); if (dl != null) Stats.put(c, "dlog", dl);
        }
        // fresh index: played or favourite songs
        java.util.Set<String> keep = new java.util.HashSet<>();
        try { JSONObject cnt = new JSONObject(Stats.raw(c, "counts")); for (Iterator<String> it = cnt.keys(); it.hasNext(); ) keep.add(it.next()); } catch (Exception e) { AppLog.w("Relink/keep", e); }
        for (PlayerService.Track t : PlayerService.tracksFromJson(Store.get(c, "ui/favs", "[]"))) if (t.uri != null) keep.add(t.uri);
        String idx = buildIndex(oldPaths, moves, keep, local);
        if (!idx.equals(Store.get(c, INDEX, "{}"))) Store.put(c, INDEX, idx);
        prefs.edit().putBoolean(PENDING, false).putBoolean(MIGRATED, true).apply();
        return moved;
    }

    /** True when a favourite points at a song that is not on the phone (cheap trigger for the slower pass). */
    static boolean anyGone(Context c, Index ix) {
        for (PlayerService.Track t : PlayerService.tracksFromJson(Store.get(c, "ui/favs", "[]")))
            if (!t.live && t.uri != null && t.uri.startsWith("content:") && !ix.has(t.uri)) return true;
        return false;
    }

    /** Pure: playlists / named queues: [{name, tracks:[…]}, …]. */
    static String fixWrapped(String json, Index ix, Map<String, String> oldPaths, Map<String, String> moves) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONArray a = new JSONArray(json);
            boolean ch = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                JSONArray t = o == null ? null : o.optJSONArray("tracks");
                if (t != null && fixArray(t, ix, oldPaths, moves)) ch = true;
            }
            return ch ? a.toString() : null;
        } catch (Exception e) { AppLog.w("Relink/fixWrapped", e); return null; }
    }
}
