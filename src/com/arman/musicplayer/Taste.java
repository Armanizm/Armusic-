package com.arman.musicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * v6.7: learns his taste on the phone. Plays, favorites and quick skips give each song and artist a score;
 * Deezer (no key) fills in what the tags lack: each artist's genres and related artists, cached in prefs "taste".
 */
public class Taste {
    static final String DZ = "https://api.deezer.com/";

    static SharedPreferences p(Context c) { return c.getSharedPreferences("taste", Context.MODE_PRIVATE); }

    static String key(String artist) { return artist == null ? "" : artist.trim().toLowerCase(java.util.Locale.ROOT); }

    static boolean junkArtist(String a) {
        String k = key(a);
        return k.isEmpty() || k.equals("<unknown>") || k.equals("unknown") || k.equals("unknown artist") || k.equals("various artists");
    }

    /** Skip within the first 30 s of a song longer than a minute counts against it. */
    public static synchronized void countSkip(Context c, PlayerService.Track t, int posMs, int durMs) {
        if (posMs < 1500) return;   // rapid next-next-next while browsing isn't a verdict
        if (isOnline(t) && posMs < Math.min(10000, Math.max(5000, durMs / 3))) onlineSignal(c, t, -1);
        if (t == null || t.uri == null || t.live || durMs < 60000 || posMs > 30000) return;
        try {
            JSONObject s = Stats.obj(c, "skips");
            s.put(t.uri, s.optInt(t.uri) + 1);
            Stats.put(c, "skips", s.toString());
        } catch (Exception x11) { AppLog.w("Taste", x11); }
    }

    // ---------------------------------------------------------------- online listening + blocks (v8.3)
    static boolean isOnline(PlayerService.Track t) {
        return t != null && !t.live && t.uri != null && t.uri.startsWith("http") && t.path == null
                && !"Podcast".equals(t.source) && !"Audiobook".equals(t.source) && !"Radio".equals(t.source);
    }
    static JSONObject online(Context c) { try { return new JSONObject(p(c).getString("online", "{}")); } catch (Exception e) { return new JSONObject(); } }

    /** Online plays, hearts and skips teach the taste too, by artist. */
    public static synchronized void onlineSignal(Context c, PlayerService.Track t, double d) {
        if (!isOnline(t) || junkArtist(t.artist)) return;
        try {
            JSONObject all = online(c);
            String k = key(t.artist);
            JSONObject o = all.optJSONObject(k);
            if (o == null) { o = new JSONObject(); o.put("n", t.artist); }
            if (t.title != null && !o.has("t")) o.put("t", t.title);
            o.put("s", Math.max(-10, Math.min(40, o.optDouble("s", 0) + d)));
            if (d > 0) o.put("p", o.optInt("p") + 1);
            o.put("l", System.currentTimeMillis());
            all.put(k, o);
            p(c).edit().putString("online", all.toString()).apply();
        } catch (Exception x11) { AppLog.w("Taste", x11); }
    }

    static Set<String> blockSet(Context c, String which) {
        Set<String> out = new HashSet<>();
        try { JSONArray a = new JSONArray(p(c).getString(which, "[]")); for (int i = 0; i < a.length(); i++) out.add(a.optString(i)); } catch (Exception x11) { AppLog.w("Taste", x11); }
        return out;
    }
    /** which = "blockA" (artist keys) or "blockT" (tags). Returns true when now blocked. */
    static synchronized boolean toggleBlock(Context c, String which, String v) {
        Set<String> s = blockSet(c, which);
        boolean now = !s.remove(v);
        if (now) s.add(v);
        p(c).edit().putString(which, new JSONArray(s).toString()).apply();
        return now;
    }
    static List<PlayerService.Track> allowed(Context c, List<PlayerService.Track> in) {
        Set<String> ba = blockSet(c, "blockA");
        List<PlayerService.Track> out = new ArrayList<>();
        for (PlayerService.Track t : in) if (ba.isEmpty() || (!ba.contains(key(t.artist)) && !ba.contains(key(firstArtist(t.artist == null ? "" : t.artist))))) out.add(t);
        return dedupe(out, null);
    }

    /** v10.0: one song once, whichever source it came from. A copy on his phone always wins over an online one. */
    static List<PlayerService.Track> dedupe(List<PlayerService.Track> in, Map<String, PlayerService.Track> local) {
        List<PlayerService.Track> out = new ArrayList<>();
        Map<String, Integer> at = new HashMap<>();
        Set<String> uris = new HashSet<>();
        for (PlayerService.Track t : in) {
            if (t == null) continue;
            if (t.live || t.uri == null) { out.add(t); continue; }
            if (!uris.add(t.uri)) continue;
            String id = songId(t.artist, t.title);
            boolean ok = id.length() > 3 && !id.endsWith("|");
            PlayerService.Track use = t;
            if (ok && local != null && !isLocal(t)) { PlayerService.Track l = local.get(id); if (l != null) use = l; }
            if (!ok) { out.add(use); continue; }
            Integer prev = at.get(id);
            if (prev == null) { at.put(id, out.size()); out.add(use); }
            else if (!isLocal(out.get(prev)) && isLocal(use)) out.set(prev, use);
        }
        return out;
    }

    static boolean isLocal(PlayerService.Track t) {
        return t != null && !t.live && t.uri != null && (t.path != null || t.uri.startsWith("content:") || t.uri.startsWith("file:"));
    }

    static volatile Map<String, PlayerService.Track> localIdx = new HashMap<>();
    static volatile int localIdxN = -1;
    static Map<String, PlayerService.Track> localIndex(List<PlayerService.Track> lib) {
        if (lib.size() == localIdxN) return localIdx;
        Map<String, PlayerService.Track> m = new HashMap<>();
        for (PlayerService.Track t : lib) {
            if (t.uri == null || t.live || !isLocal(t)) continue;
            String id = songId(t.artist, t.title);
            if (id.length() > 3 && !id.endsWith("|") && !m.containsKey(id)) m.put(id, t);
        }
        localIdx = m; localIdxN = lib.size();
        return m;
    }

    // ---------------------------------------------------------------- scores
    static class Model {
        final Map<String, Double> song = new HashMap<>();     // uri -> affinity
        final Map<String, Double> artist = new HashMap<>();   // artist key -> affinity
        final Map<String, Double> genre = new HashMap<>();    // genre -> weight
        final Map<String, Double> near = new HashMap<>();     // artist key -> "fans also like" closeness
        double maxArtist = 1;
        int signals;
    }

    static double songScore(JSONObject counts, JSONObject skips, JSONObject last, Set<String> fav, PlayerService.Track t, long now) {
        // v8.5: every song he keeps offline is already "his taste" (base 1). Plays and hearts lift it;
        // each skip fades it gently (x0.85) instead of wiping it out. "Not for me" (+5 skips) pushes it under.
        int plays = counts.optInt(t.uri), sk = skips.optInt(t.uri);
        double s = 1 + Math.sqrt(plays) * 1.5 + (fav.contains(t.uri) ? 5 : 0);
        long lp = last.optLong(t.uri);
        if (lp > 0) { double days = (now - lp) / 86400000.0; s += 1.5 * Math.exp(-days / 21); }
        s *= Math.pow(0.85, sk);
        if (sk >= 8 && plays < sk) s = -1;
        return s;
    }

    static Model build(Context c, List<PlayerService.Track> lib, List<PlayerService.Track> favs) {
        Model m = new Model();
        blockedTags = blockSet(c, "blockT");
        JSONObject counts = Stats.obj(c, "counts"), skips = Stats.obj(c, "skips"), last = Stats.obj(c, "last");
        Set<String> fav = new HashSet<>();
        for (PlayerService.Track t : favs) fav.add(t.uri);
        long now = System.currentTimeMillis();
        Map<String, Integer> nSongs = new HashMap<>();
        for (PlayerService.Track t : lib) {
            if (t.live || t.uri == null) continue;
            if (!junkArtist(t.artist)) { String k0 = key(t.artist); nSongs.put(k0, (nSongs.containsKey(k0) ? nSongs.get(k0) : 0) + 1); }
            double s = songScore(counts, skips, last, fav, t, now);
            m.song.put(t.uri, s);
            if (counts.optInt(t.uri) > 0 || fav.contains(t.uri) || skips.optInt(t.uri) > 0) m.signals++;
            if (junkArtist(t.artist)) continue;
            String k = key(t.artist);
            Double cur = m.artist.get(k);
            m.artist.put(k, (cur == null ? 0 : cur) + s);
        }
        // v8.6: many songs by one artist count, but by sqrt, so one big discography doesn't drown everything
        for (Map.Entry<String, Double> e : m.artist.entrySet()) {
            Integer n = nSongs.get(e.getKey());
            if (n != null && n > 1) e.setValue(e.getValue() / Math.sqrt(n) * (1 + Math.log(n) * 0.5));
        }
        // online listening and online hearts
        JSONObject on = online(c);
        for (java.util.Iterator<String> it = on.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject o = on.optJSONObject(k);
            if (o == null) continue;
            double s = o.optDouble("s", 0);
            Double cur = m.artist.get(k);
            m.artist.put(k, (cur == null ? 0 : cur) + s);
            m.signals += Math.min(5, Math.abs((int) s));
        }
        Set<String> libUris = new HashSet<>();
        for (PlayerService.Track t : lib) if (t.uri != null) libUris.add(t.uri);
        for (PlayerService.Track t : favs) {
            if (t.uri == null || libUris.contains(t.uri) || t.live || junkArtist(t.artist)) continue;
            String k = key(t.artist);
            Double cur = m.artist.get(k);
            m.artist.put(k, (cur == null ? 0 : cur) + 5);
            m.signals++;
        }
        Set<String> blocked = blockSet(c, "blockA");
        for (String b : blocked) { m.artist.remove(b); }
        for (double v : m.artist.values()) m.maxArtist = Math.max(m.maxArtist, v);
        JSONObject cache = cache(c);
        for (Map.Entry<String, Double> e : m.artist.entrySet()) {
            if (e.getValue() <= 0) continue;
            JSONObject a = cache.optJSONObject(e.getKey());
            if (a == null) continue;
            double w = e.getValue() / m.maxArtist;
            JSONArray g = a.optJSONArray("genres");
            if (g != null) for (int i = 0; i < g.length(); i++) {
                String gn = g.optString(i);
                Double cur = m.genre.get(gn);
                m.genre.put(gn, (cur == null ? 0 : cur) + w);
            }
            JSONArray r = rel(a);
            if (r != null) for (int i = 0; i < r.length(); i++) {
                String rk = key(r.optString(i));
                double cl = w * (1 - i / (double) Math.max(1, r.length()) * 0.6);
                Double cur = m.near.get(rk);
                m.near.put(rk, Math.max(cur == null ? 0 : cur, cl));
            }
        }
        double gmax = 0;
        for (double v : m.genre.values()) gmax = Math.max(gmax, v);
        if (gmax > 0) for (Map.Entry<String, Double> e : m.genre.entrySet()) e.setValue(e.getValue() / gmax);
        for (String b : blocked) m.near.remove(b);
        if (!blocked.isEmpty()) for (PlayerService.Track t : lib) if (blocked.contains(key(t.artist))) m.song.put(t.uri, -100.0);
        return m;
    }

    static double genreMatch(JSONObject cache, Map<String, Double> genre, String artist) {
        JSONObject a = cache.optJSONObject(key(artist));
        if (a == null) return 0;
        JSONArray g = a.optJSONArray("genres");
        if (g == null) return 0;
        double best = 0;
        for (int i = 0; i < g.length(); i++) { Double v = genre.get(g.optString(i)); if (v != null) best = Math.max(best, v); }
        return best;
    }

    /** Top genres he listens to, for the mix's subtitle. */
    static List<String> topGenres(Model m, int n) {
        List<Map.Entry<String, Double>> l = new ArrayList<>(m.genre.entrySet());
        Collections.sort(l, (a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size() && out.size() < n; i++) out.add(l.get(i).getKey());
        return out;
    }

    // ---------------------------------------------------------------- v6.9 mood tags (works without good artist tags)
    /** keyword (lower-case, matched as a word start) -> mood tag. Order doesn't matter; a song can get several. */
    static final String[][] LEX = {
            {"meditat", "meditation"}, {"mindful", "meditation"}, {"zen", "meditation"}, {"chakra", "meditation"}, {"reiki", "meditation"},
            {"mantra", "meditation"}, {"om ", "meditation"}, {"tibet", "singing bowls"}, {"singing bowl", "singing bowls"}, {"bowls", "singing bowls"},
            {"focus", "focus"}, {"concentrat", "focus"}, {"study", "focus"}, {"studying", "focus"}, {"work", "focus"}, {"productiv", "focus"}, {"deep work", "focus"},
            {"sleep", "sleep"}, {"insomnia", "sleep"}, {"lullab", "sleep"}, {"dream", "dreamy"}, {"relax", "relax"}, {"calm", "relax"}, {"stress", "relax"}, {"anxiety", "relax"}, {"peace", "relax"}, {"serene", "relax"}, {"tranquil", "relax"},
            {"heal", "healing"}, {"solfeggio", "healing"}, {"hz", "frequency"}, {"432", "frequency"}, {"528", "frequency"}, {"963", "frequency"}, {"639", "frequency"}, {"396", "frequency"}, {"417", "frequency"}, {"741", "frequency"}, {"852", "frequency"},
            {"binaural", "binaural"}, {"isochronic", "binaural"}, {"theta", "brainwaves"}, {"alpha wave", "brainwaves"}, {"delta wave", "brainwaves"}, {"gamma", "brainwaves"}, {"brainwave", "brainwaves"}, {"beta wave", "brainwaves"},
            {"psychedel", "psychedelic"}, {"psy", "psychedelic"}, {"trip", "psychedelic"}, {"dmt", "psychedelic"}, {"ayahuasca", "psychedelic"}, {"lsd", "psychedelic"}, {"shaman", "shamanic"}, {"tribal", "shamanic"},
            {"psytrance", "psytrance"}, {"goa", "psytrance"}, {"psybient", "psybient"}, {"psydub", "psybient"}, {"psychill", "psybient"}, {"chillout", "chill"}, {"chill", "chill"}, {"downtempo", "downtempo"}, {"dub", "dub"},
            {"ambient", "ambient"}, {"drone", "drone"}, {"dark ambient", "dark ambient"}, {"dark", "dark"}, {"space", "space"}, {"cosmic", "space"}, {"galax", "space"}, {"nebula", "space"}, {"astral", "space"}, {"universe", "space"}, {"stars", "space"}, {"orbit", "space"},
            {"ethereal", "ethereal"}, {"atmospher", "ethereal"}, {"celestial", "ethereal"}, {"angel", "ethereal"},
            {"rain", "nature"}, {"ocean", "nature"}, {"wave", "nature"}, {"forest", "nature"}, {"bird", "nature"}, {"river", "nature"}, {"stream", "nature"}, {"thunder", "nature"}, {"wind", "nature"}, {"nature", "nature"}, {"water", "nature"}, {"fire", "nature"},
            {"piano", "piano"}, {"flute", "flute"}, {"handpan", "handpan"}, {"hang drum", "handpan"}, {"guitar", "guitar"}, {"cello", "strings"}, {"violin", "strings"}, {"strings", "strings"}, {"choir", "choir"},
            {"neoclassic", "neoclassical"}, {"classical", "neoclassical"}, {"cinematic", "cinematic"}, {"epic", "cinematic"}, {"soundtrack", "cinematic"}, {"ost", "cinematic"},
            {"lofi", "lofi"}, {"lo-fi", "lofi"}, {"lo fi", "lofi"}, {"synthwave", "synthwave"}, {"retrowave", "synthwave"}, {"techno", "techno"}, {"trance", "trance"}, {"house", "house"}, {"electronic", "electronic"}, {"idm", "electronic"},
            {"post-rock", "post-rock"}, {"post rock", "post-rock"}, {"new age", "new age"}, {"newage", "new age"}, {"world", "world"}, {"oriental", "world"}, {"indian", "world"}, {"sitar", "world"}, {"didgeridoo", "shamanic"},
            {"yoga", "yoga"}, {"breath", "breathing"}, {"pranayama", "breathing"}, {"spa ", "relax"}, {"massage", "relax"},
            {"808", "beats"}, {"beat", "beats"}, {"bass", "bass"}, {"instrumental", "instrumental"}, {"karaoke", "instrumental"}};

    static String fileName(PlayerService.Track t) {
        if (t.path == null) return "";
        String n = t.path.substring(t.path.lastIndexOf('/') + 1);
        int d = n.lastIndexOf('.');
        return d > 0 ? n.substring(0, d) : n;
    }

    /** Mood tags from the song's own words: title, album, artist and file name (never the folder). */
    static Set<String> moods(PlayerService.Track t) {
        String txt = " " + ((t.title == null ? "" : t.title) + " " + (t.album == null ? "" : t.album) + " " + (t.artist == null ? "" : t.artist) + " " + fileName(t))
                .toLowerCase(java.util.Locale.ROOT).replaceAll("[_\\-.()\\[\\]|,]+", " ") + " ";
        Set<String> out = new HashSet<>();
        for (String[] e : LEX) {
            String k = e[0];
            int i = txt.indexOf(k);
            while (i >= 0) {
                char before = i == 0 ? ' ' : txt.charAt(i - 1);
                if (!Character.isLetter(before) || Character.isDigit(k.charAt(0))) { out.add(e[1]); break; }
                i = txt.indexOf(k, i + 1);
            }
        }
        if (t.duration >= 15 * 60000L) out.add("long-form");
        return out;
    }

    /** Every tag a song carries: its own mood words + its artist's MusicBrainz tags + specific Deezer genres. */
    static Map<String, Double> tags(JSONObject cache, PlayerService.Track t) {
        Map<String, Double> out = new HashMap<>();
        for (String m : moods(t)) out.put(m, 1.0);
        JSONObject a = junkArtist(t.artist) ? null : cache.optJSONObject(key(t.artist));
        if (a != null) {
            JSONArray mb = a.optJSONArray("mb");
            if (mb != null) for (int i = 0; i < mb.length(); i++) { String g = mb.optString(i); if (!out.containsKey(g)) out.put(g, 0.8 - i * 0.05); }
            JSONArray g = a.optJSONArray("genres");
            if (g != null) for (int i = 0; i < g.length(); i++) { String gn = g.optString(i).toLowerCase(java.util.Locale.ROOT); if (!broad(g.optString(i)) && !out.containsKey(gn)) out.put(gn, 0.4); }
        }
        return out;
    }

    /** Weighted overlap of two tag sets, 0..1. Generic tags count less. */
    static double overlap(Map<String, Double> a, Map<String, Double> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        double inter = 0, ua = 0, ub = 0;
        for (Map.Entry<String, Double> e : a.entrySet()) { double w = e.getValue() * idf(e.getKey()); ua += w; Double o = b.get(e.getKey()); if (o != null) inter += Math.min(w, o * idf(e.getKey())); }
        for (Map.Entry<String, Double> e : b.entrySet()) ub += e.getValue() * idf(e.getKey());
        return inter / Math.max(1e-6, Math.min(ua, ub) * 0.5 + Math.max(ua, ub) * 0.5);
    }

    static double idf(String tag) {
        switch (tag) { case "ambient": case "instrumental": case "electronic": case "chill": case "relax": case "long-form": case "beats": return 0.45; default: return 1; }
    }

    /** His taste as a tag profile: tags of songs he loves, weighted by how much. */
    static volatile Set<String> blockedTags = new HashSet<>();
    static Map<String, Double> profile(JSONObject cache, Model m, List<PlayerService.Track> lib) {
        Map<String, Double> prof = new HashMap<>();
        for (PlayerService.Track t : lib) {
            Double s = m.song.get(t.uri);
            if (s == null || s <= 0.3) continue;
            for (Map.Entry<String, Double> e : tags(cache, t).entrySet()) {
                Double cur = prof.get(e.getKey());
                prof.put(e.getKey(), (cur == null ? 0 : cur) + e.getValue() * Math.min(s, 10));
            }
        }
        Set<String> libKeys = new HashSet<>();
        for (PlayerService.Track t : lib) libKeys.add(key(t.artist));
        for (Map.Entry<String, Double> e : m.artist.entrySet()) {
            if (e.getValue() <= 0) continue;
            JSONObject a = cache.optJSONObject(e.getKey());
            if (a == null) continue;
            JSONArray mb = a.optJSONArray("mb");
            if (libKeys.contains(e.getKey()) || mb == null) continue;     // library artists are already counted song by song
            for (int i = 0; i < mb.length(); i++) {
                String g = mb.optString(i);
                Double cur = prof.get(g);
                prof.put(g, (cur == null ? 0 : cur) + (0.8 - i * 0.05) * Math.min(e.getValue(), 10));
            }
        }
        for (String b : blockedTags) prof.remove(b);
        double mx = 0;
        for (double v : prof.values()) mx = Math.max(mx, v);
        if (mx > 0) for (Map.Entry<String, Double> e : prof.entrySet()) e.setValue(e.getValue() / mx);
        return prof;
    }

    /** Top tags of his taste, for the mix's note. */
    static List<String> topTags(Map<String, Double> prof, int n) {
        List<Map.Entry<String, Double>> l = new ArrayList<>(prof.entrySet());
        Collections.sort(l, (a, b) -> Double.compare(b.getValue() * idf(b.getKey()), a.getValue() * idf(a.getKey())));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size() && out.size() < n; i++) out.add(l.get(i).getKey());
        return out;
    }

    /** Broad Deezer genres say almost nothing on their own (half the world is "Pop"). */
    static boolean broad(String g) { return g == null || g.equals("Pop") || g.startsWith("Genre ") || g.equals("Films/Games") || g.equals("Kids"); }

    /** How closely [artist] is tied to the artists he likes: their "fans also like" lists, both directions. */
    static double kin(JSONObject cache, Model m, String artist) {
        String k = key(artist);
        double near = m.near.containsKey(k) ? m.near.get(k) : 0;
        JSONObject a = cache.optJSONObject(k);
        double back = 0;
        if (a != null) {
            JSONArray r = rel(a);
            if (r != null) for (int i = 0; i < r.length(); i++) {
                Double w = m.artist.get(key(r.optString(i)));
                if (w != null && w > 0) back = Math.max(back, w / m.maxArtist * (1 - i * 0.03));
            }
        }
        return Math.max(near, back * 0.9);
    }

    static double specificGenre(JSONObject cache, Map<String, Double> genre, String artist) {
        JSONObject a = cache.optJSONObject(key(artist));
        if (a == null) return 0;
        JSONArray g = a.optJSONArray("genres");
        if (g == null) return 0;
        double best = 0;
        for (int i = 0; i < g.length(); i++) { String gn = g.optString(i); if (broad(gn)) continue; Double v = genre.get(gn); if (v != null) best = Math.max(best, v); }
        return best;
    }

    /** Co-listening: songs he played right after (or before) songs he loves. */
    static Map<String, Double> coListen(Context c, Model m) {
        JSONObject pairs = Stats.obj(c, "pairs");
        Map<String, Double> out = new HashMap<>();
        java.util.Iterator<String> it = pairs.keys();
        while (it.hasNext()) {
            String a = it.next();
            Double sa = m.song.get(a);
            if (sa == null || sa <= 0) continue;
            JSONObject l = pairs.optJSONObject(a);
            if (l == null) continue;
            java.util.Iterator<String> it2 = l.keys();
            while (it2.hasNext()) {
                String b = it2.next();
                double v = Math.min(3, l.optInt(b)) * Math.min(1, sa / 6);
                Double cur = out.get(b);
                out.put(b, (cur == null ? 0 : cur) + v);
            }
        }
        return out;
    }

    /**
     * v6.8 mix of up to 30: a third songs he loves, the rest only songs with real evidence: played after songs he loves,
     * by artists he likes, or by artists linked to them on Deezer ("fans also like", both directions). No random filler.
     */
    /** Share of a song's plays that fell in this part of the day (0..1), or -1 with no history. */
    static double hourShare(JSONObject hours, String uri, int b) {
        JSONArray a = hours.optJSONArray(uri);
        if (a == null) return -1;
        int tot = 0; for (int i = 0; i < 4; i++) tot += a.optInt(i);
        return tot == 0 ? -1 : a.optInt(b) / (double) tot;
    }

    /** His sound in one part of the day: tags of songs played then. */
    static Map<String, Double> hourProfile(Context c, JSONObject cache, List<PlayerService.Track> lib, int b) {
        JSONObject hours = Stats.obj(c, "hours");
        Map<String, Double> prof = new HashMap<>();
        for (PlayerService.Track t : lib) {
            JSONArray a = hours.optJSONArray(t.uri);
            if (a == null || a.optInt(b) == 0) continue;
            for (Map.Entry<String, Double> e : tags(cache, t).entrySet()) {
                if (blockedTags.contains(e.getKey())) continue;
                Double cur = prof.get(e.getKey());
                prof.put(e.getKey(), (cur == null ? 0 : cur) + e.getValue() * Math.sqrt(a.optInt(b)));
            }
        }
        double mx = 0;
        for (double v : prof.values()) mx = Math.max(mx, v);
        if (mx > 0) for (Map.Entry<String, Double> e : prof.entrySet()) e.setValue(e.getValue() / mx);
        return prof;
    }

    static int hourSignals(Context c, int b) {
        JSONObject hours = Stats.obj(c, "hours");
        int n = 0;
        for (java.util.Iterator<String> it = hours.keys(); it.hasNext(); ) { JSONArray a = hours.optJSONArray(it.next()); if (a != null) n += a.optInt(b); }
        return n;
    }

    static List<PlayerService.Track> mix(Context c, Model m, List<PlayerService.Track> lib, long seed) { return mix(c, m, lib, seed, -1); }

    /** bucket >= 0: "Right now" mix, leaning on what he plays at this time of day. */
    /** v8.9: why each song landed in the last mix (uri -> reason). */
    static final Map<String, String> why = new java.util.concurrent.ConcurrentHashMap<>();

    static List<PlayerService.Track> mix(Context c, Model m, List<PlayerService.Track> lib, long seed, int bucket) {
        JSONObject cache = cache(c), counts = Stats.obj(c, "counts"), skips = Stats.obj(c, "skips");
        JSONObject hours = bucket >= 0 ? Stats.obj(c, "hours") : null;
        Map<String, Double> co = coListen(c, m);
        Map<String, Double> prof = profile(cache, m, lib);
        final double[] sp = Sound.profile(c, m.song);   // v9.3: how his music actually sounds
        if (bucket >= 0) {
            Map<String, Double> hp = hourProfile(c, cache, lib, bucket);
            if (!hp.isEmpty()) {   // 70% this time of day, 30% overall
                Map<String, Double> mixP = new HashMap<>();
                for (Map.Entry<String, Double> e : prof.entrySet()) mixP.put(e.getKey(), e.getValue() * 0.3);
                for (Map.Entry<String, Double> e : hp.entrySet()) { Double cur = mixP.get(e.getKey()); mixP.put(e.getKey(), (cur == null ? 0 : cur) + e.getValue() * 0.7); }
                prof = mixP;
            }
        }
        Random r = new Random(seed);
        boolean nightOrDay = bucket >= 0;
        List<PlayerService.Track> loved = new ArrayList<>(), disc = new ArrayList<>();
        final Map<PlayerService.Track, Double> sc = new HashMap<>();
        for (PlayerService.Track t : lib) {
            if (t.live || t.uri == null) continue;
            if (skips.optInt(t.uri) >= 3 && counts.optInt(t.uri) < 3) continue;
            double own = m.song.containsKey(t.uri) ? m.song.get(t.uri) : 0;
            if (own < -1) continue;
            String k = key(t.artist);
            double art = junkArtist(t.artist) ? 0 : (m.artist.containsKey(k) ? Math.max(0, m.artist.get(k)) / m.maxArtist : 0);
            double kn = junkArtist(t.artist) ? 0 : kin(cache, m, t.artist);
            double cl = co.containsKey(t.uri) ? Math.min(1.5, co.get(t.uri) / 3) : 0;
            double gen = specificGenre(cache, m.genre, t.artist);
            double hs = hours == null ? -1 : hourShare(hours, t.uri, bucket);
            if (hours != null && hs >= 0 && hs < 0.1 && counts.optInt(t.uri) >= 4) continue;   // never his song at this hour
            double hb = hs < 0 ? 0 : hs * 3;
            if (own >= 4) {
                sc.put(t, own + r.nextDouble() * 3 + hb * 2); if (hours == null || hs != 0) loved.add(t);
                why.put(t.uri, hb >= 1.5 ? (nightOrDay ? "You often play it at this time" : "One of your favorites") : "One of your favorites");
                continue;
            }
            Map<String, Double> ttags = tags(cache, t);
            double tg = overlap(prof, ttags);
            double snd = sp == null ? 0 : Sound.sim(sp, Sound.get(c, t.uri)) * 3;
            double ev = cl * 4 + art * 2 + kn * 3 + gen * 0.5 + tg * (hours == null ? 5 : 7) + hb + snd;
            if (ev < 1.2) continue;   // no evidence he'd like it: leave it out
            // v8.9: remember the strongest reason, shown under the song
            double[] parts = {cl * 4, art * 2, kn * 3, tg * (hours == null ? 5 : 7), hb, snd};
            int bi = 0; for (int q = 1; q < parts.length; q++) if (parts[q] > parts[bi]) bi = q;
            String reason;
            if (bi == 0) reason = "Often played with songs you love";
            else if (bi == 1) reason = "Because you like " + t.artist;
            else if (bi == 2) reason = "Close to artists you like";
            else if (bi == 3) {
                String best = null; double bv = 0;
                for (Map.Entry<String, Double> e : ttags.entrySet()) {
                    Double pv = prof.get(e.getKey());
                    if (pv != null && pv * e.getValue() > bv) { bv = pv * e.getValue(); best = e.getKey(); }
                }
                reason = best == null ? "Matches your taste" : "Matches your taste: " + best;
            } else if (bi == 5) reason = "Sounds like the music you love";
            else reason = "You often play it at this time";
            why.put(t.uri, reason);
            sc.put(t, ev + r.nextDouble() * 0.5 + (counts.optInt(t.uri) == 0 ? 0.3 : 0));
            disc.add(t);
        }
        Collections.sort(loved, (a, b) -> Double.compare(sc.get(b), sc.get(a)));
        Collections.sort(disc, (a, b) -> Double.compare(sc.get(b), sc.get(a)));
        List<PlayerService.Track> out = new ArrayList<>();
        Map<String, Integer> per = new HashMap<>();
        int li = 0, di = 0;
        final int fam = Learn.familiar(c);   // v10.0: familiar <-> discovery slider
        int lovedOut = 0;
        while (out.size() < 30 && (li < loved.size() || di < disc.size())) {
            PlayerService.Track pick;
            boolean wantLoved = lovedOut * 100 < (out.size() + 1) * fam;
            if (wantLoved && li < loved.size()) pick = loved.get(li++);
            else if (di < disc.size()) pick = disc.get(di++);
            else pick = loved.get(li++);
            String k = key(pick.artist);
            int n = per.containsKey(k) ? per.get(k) : 0;
            if (!junkArtist(pick.artist) && n >= 3) continue;
            per.put(k, n + 1);
            if (loved.contains(pick)) lovedOut++;
            out.add(pick);
        }
        Collections.shuffle(out, r);
        return out;
    }

    /** Songs like [seed]: played around it, same artist, and Deezer-linked artists. Broad genres alone never count. */
    static List<PlayerService.Track> similar(Context c, Model m, List<PlayerService.Track> lib, PlayerService.Track seed) {
        JSONObject cache = cache(c), skips = Stats.obj(c, "skips");
        JSONObject pairs = Stats.obj(c, "pairs").optJSONObject(seed.uri);
        String sk = key(seed.artist);
        JSONObject sa = cache.optJSONObject(sk);
        Set<String> sg = new HashSet<>();
        List<String> rel = new ArrayList<>();
        if (sa != null) {
            JSONArray g = sa.optJSONArray("genres");
            if (g != null) for (int i = 0; i < g.length(); i++) if (!broad(g.optString(i))) sg.add(g.optString(i));
            JSONArray rr = rel(sa);
            if (rr != null) for (int i = 0; i < rr.length(); i++) rel.add(key(rr.optString(i)));
        }
        final Map<PlayerService.Track, Double> sc = new HashMap<>();
        List<PlayerService.Track> out = new ArrayList<>();
        Map<String, Double> seedTags = tags(cache, seed);
        final double[] sv = Sound.get(c, seed.uri);
        for (PlayerService.Track t : lib) {
            if (t.live || t.uri == null || t.uri.equals(seed.uri)) continue;
            if (skips.optInt(t.uri) >= 4) continue;
            double tg = overlap(seedTags, tags(cache, t));
            String k = key(t.artist);
            double s = 0;
            if (pairs != null) s += Math.min(3, pairs.optInt(t.uri)) * 2;
            if (!junkArtist(seed.artist) && k.equals(sk)) s += 3;
            int ri = rel.indexOf(k);
            if (ri >= 0) s += 4 - ri * 0.1;
            JSONObject a = cache.optJSONObject(k);
            if (a != null) {
                JSONArray rr = rel(a);   // the other way round: that artist lists the seed's artist
                if (rr != null) for (int i = 0; i < rr.length(); i++) if (key(rr.optString(i)).equals(sk)) { s += 3.5 - i * 0.08; break; }
                JSONArray g = a.optJSONArray("genres");
                int shared = 0;
                if (g != null && s > 0) for (int i = 0; i < g.length(); i++) if (sg.contains(g.optString(i))) shared++;
                s += Math.min(2, shared) * 0.6;
            }
            s += tg * 6;
            if (sv != null) s += Sound.sim(sv, Sound.get(c, t.uri)) * 4;
            if (seed.duration > 0 && t.duration > 0) { double ratio = Math.min(seed.duration, t.duration) / (double) Math.max(seed.duration, t.duration); s += ratio * 0.6; }
            if (s < 2) continue;
            double own = m.song.containsKey(t.uri) ? m.song.get(t.uri) : 0;
            s += Math.max(-2, Math.min(2, own * 0.25));
            sc.put(t, s); out.add(t);
        }
        Collections.sort(out, (a, b) -> Double.compare(sc.get(b), sc.get(a)));
        Map<String, Integer> per = new HashMap<>();
        List<PlayerService.Track> res = new ArrayList<>();
        for (PlayerService.Track t : out) {
            String k = key(t.artist);
            int n = per.containsKey(k) ? per.get(k) : 0;
            if (n >= 5) continue;
            per.put(k, n + 1);
            res.add(t);
            if (res.size() >= 40) break;
        }
        return res;
    }

    /** "Not for me": counts as several quick skips, so it drops out of mixes. */
    static void dislike(Context c, PlayerService.Track t) {
        if (t == null || t.uri == null) return;
        try {
            JSONObject s = Stats.obj(c, "skips");
            s.put(t.uri, s.optInt(t.uri) + 5);
            Stats.put(c, "skips", s.toString());
        } catch (Exception x11) { AppLog.w("Taste", x11); }
        onlineSignal(c, t, -4);
    }

    // ---------------------------------------------------------------- Deezer lookups (cached)
    static JSONObject cache(Context c) {
        try { return new JSONObject(Store.get(c, "taste/artists4", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static boolean known(JSONObject cache, String artist) {
        JSONObject a = cache.optJSONObject(key(artist));
        return a != null && System.currentTimeMillis() - a.optLong("t") < 60L * 86400000L;
    }

    /** Looks up genres and related artists for up to [max] artists not cached yet, most-liked first. Network; call off the UI thread. */
    static int learn(Context c, List<String> artistsByPriority, Map<String, String> sampleTitle, int max) {
        JSONObject cache = cache(c);
        int done = 0;
        Set<String> seen = new HashSet<>();
        for (String name : artistsByPriority) {
            if (done >= max) break;
            String k = key(name);
            if (junkArtist(name) || !seen.add(k) || known(cache, name)) continue;
            try {
                JSONObject a = new JSONObject();
                a.put("t", System.currentTimeMillis());
                long id = resolve(firstArtist(name), sampleTitle == null ? null : sampleTitle.get(k));
                if (id > 0) {
                    JSONArray genres = new JSONArray();
                    Set<String> gs = new HashSet<>();
                    JSONArray albums = new JSONObject(MainActivity.get(DZ + "artist/" + id + "/albums?limit=3")).optJSONArray("data");
                    if (albums != null) for (int i = 0; i < albums.length(); i++) {
                        int gid = albums.getJSONObject(i).optInt("genre_id", -1);
                        String gn = genreName(gid);
                        if (gn != null && gs.add(gn)) genres.put(gn);
                    }
                    a.put("genres", genres);
                    JSONArray rel = new JSONObject(MainActivity.get(DZ + "artist/" + id + "/related?limit=20")).optJSONArray("data");
                    JSONArray names = new JSONArray();
                    if (rel != null) for (int i = 0; i < rel.length(); i++) names.put(rel.getJSONObject(i).optString("name"));
                    a.put("related", names);
                    a.put("id", id);
                }
                try { musicBrainz(firstArtist(name), a); } catch (Exception x11) { AppLog.w("Taste", x11); }
                if (a.has("mbid")) try { JSONArray lb = listenBrainz(a.getString("mbid")); if (lb != null) a.put("lb", lb); } catch (Exception x11) { AppLog.w("Taste", x11); }
                try { lastFm(c, firstArtist(name), a); } catch (Exception x11) { AppLog.w("Taste", x11); }   // v10.0: optional Last.fm key
                cache.put(k, a);
                done++;
            } catch (Exception e) { break; }   // offline or blocked: try again next time
        }
        if (done > 0) { Store.put(c, "taste/artists4", cache.toString()); p(c).edit().remove("artists").remove("artists3").apply(); }
        return done;
    }

    /** Finds the artist on Deezer through one of his songs (works far better for Persian names), else by name with a match check. */
    static long resolve(String artist, String title) throws Exception {
        if (title != null && !title.trim().isEmpty()) {
            JSONArray d = new JSONObject(MainActivity.get(DZ + "search?limit=5&q=" + MainActivity.enc(artist + " " + title))).optJSONArray("data");
            if (d != null) for (int i = 0; i < d.length(); i++) {
                JSONObject ar = d.getJSONObject(i).optJSONObject("artist");
                if (ar != null && close(ar.optString("name"), artist)) return ar.optLong("id");
            }
        }
        JSONArray hits = new JSONObject(MainActivity.get(DZ + "search/artist?limit=5&q=" + MainActivity.enc(artist))).optJSONArray("data");
        if (hits != null) for (int i = 0; i < hits.length(); i++)
            if (close(hits.getJSONObject(i).optString("name"), artist)) return hits.getJSONObject(i).optLong("id");
        return -1;   // not sure it's the same person: better nothing than a wrong match
    }

    static long mbLast;

    /** MusicBrainz artist tags (community, fine-grained: dark ambient, psybient, drone…). Free, no key; at most 1 request a second. */
    static void musicBrainz(String artist, JSONObject into) throws Exception {
        long wait = 1100 - (System.currentTimeMillis() - mbLast);
        if (wait > 0) Thread.sleep(wait);
        mbLast = System.currentTimeMillis();
        String q = MainActivity.enc("artist:\"" + artist.replace("\"", "") + "\"");
        JSONArray arr = new JSONObject(MainActivity.get("https://musicbrainz.org/ws/2/artist/?fmt=json&limit=3&query=" + q)).optJSONArray("artists");
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject a = arr.getJSONObject(i);
            if (!close(a.optString("name"), artist)) continue;
            if (a.has("id")) into.put("mbid", a.getString("id"));
            JSONArray tg = a.optJSONArray("tags");
            if (tg == null) { into.put("mb", new JSONArray()); return; }
            List<JSONObject> l = new ArrayList<>();
            for (int j = 0; j < tg.length(); j++) l.add(tg.getJSONObject(j));
            Collections.sort(l, (x, y) -> Integer.compare(y.optInt("count"), x.optInt("count")));
            JSONArray out = new JSONArray();
            for (JSONObject o : l) { String n = o.optString("name").toLowerCase(java.util.Locale.ROOT); if (n.length() > 1 && n.length() < 30 && out.length() < 8) out.put(n); }
            into.put("mb", out);
            return;
        }
    }

    /** v10.0: with a Last.fm key, add its listener tags and "similar artists" (both are built from real listening). */
    static void lastFm(Context c, String artist, JSONObject into) throws Exception {
        String key = c.getSharedPreferences("keys", Context.MODE_PRIVATE).getString("lastfm", "").trim();
        if (key.isEmpty()) return;
        String base = "https://ws.audioscrobbler.com/2.0/?format=json&autocorrect=1&api_key=" + MainActivity.enc(key) + "&artist=" + MainActivity.enc(artist);
        JSONObject tt = new JSONObject(MainActivity.get(base + "&method=artist.gettoptags")).optJSONObject("toptags");
        JSONArray tg = tt == null ? null : tt.optJSONArray("tag");
        if (tg != null) {
            JSONArray mb = into.optJSONArray("mb");
            if (mb == null) mb = new JSONArray();
            Set<String> have = new HashSet<>();
            for (int i = 0; i < mb.length(); i++) have.add(mb.optString(i));
            for (int i = 0; i < tg.length() && mb.length() < 12; i++) {
                JSONObject o = tg.optJSONObject(i);
                if (o == null || o.optInt("count") < 10) continue;
                String n = o.optString("name").toLowerCase(java.util.Locale.ROOT).trim();
                if (n.length() > 1 && n.length() < 30 && !n.equals("seen live") && have.add(n)) mb.put(n);
            }
            into.put("mb", mb);
        }
        JSONObject sa = new JSONObject(MainActivity.get(base + "&method=artist.getsimilar&limit=20")).optJSONObject("similarartists");
        JSONArray ar = sa == null ? null : sa.optJSONArray("artist");
        if (ar != null) {
            JSONArray rel = into.optJSONArray("related");
            if (rel == null) rel = new JSONArray();
            Set<String> have = new HashSet<>();
            for (int i = 0; i < rel.length(); i++) have.add(key(rel.optString(i)));
            for (int i = 0; i < ar.length() && rel.length() < 35; i++) {
                String n = ar.optJSONObject(i) == null ? "" : ar.optJSONObject(i).optString("name");
                if (!n.isEmpty() && have.add(key(n))) rel.put(n);
            }
            into.put("related", rel);
        }
        into.put("lf", 1);
    }

    static final String LB = "https://labs.api.listenbrainz.org/similar-artists/json?algorithm=session_based_days_7500_session_300_contribution_5_threshold_10_limit_100_filter_True_skip_30&artist_mbids=";

    /** ListenBrainz similar artists: built from what listeners actually play back to back (like Spotify's "fans also like"). Free, no key. */
    static JSONArray listenBrainz(String mbid) throws Exception {
        String body = MainActivity.get(LB + MainActivity.enc(mbid));
        if (body == null) return null;
        body = body.trim();
        JSONArray arr;
        if (body.startsWith("[")) arr = new JSONArray(body);
        else { JSONObject o = new JSONObject(body); arr = o.optJSONArray("data"); if (arr == null) arr = o.optJSONArray("payload"); }
        if (arr == null) return null;
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length() && out.length() < 25; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String n = o.optString("name", o.optString("artist_name"));
            if (!n.isEmpty()) out.put(n);
        }
        return out;
    }

    /** Related artists, best first: ListenBrainz (real listening) interleaved with Deezer's list, no duplicates. */
    static JSONArray rel(JSONObject a) {
        if (a == null) return null;
        JSONArray lb = a.optJSONArray("lb"), dz = a.optJSONArray("related");
        if (lb == null || lb.length() == 0) return dz;
        if (dz == null || dz.length() == 0) return lb;
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        int n = Math.max(lb.length(), dz.length());
        for (int i = 0; i < n; i++) {
            if (i < lb.length() && seen.add(key(lb.optString(i)))) out.put(lb.optString(i));
            if (i < dz.length() && seen.add(key(dz.optString(i)))) out.put(dz.optString(i));
        }
        return out;
    }

    static String norm(String s) { return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", ""); }

    /** Song identity that ignores versions: "(Remastered)", "- Live", "[Edit]"… */
    static String songId(String artist, String title) {
        String t = title == null ? "" : title.replaceAll("(?i)\\s*[\\(\\[][^\\)\\]]*(remaster|live|edit|version|mix|mono|stereo|deluxe|bonus)[^\\)\\]]*[\\)\\]]", "")
                .replaceAll("(?i)\\s+-\\s+(live|remaster(ed)?|radio edit|single version).*$", "");
        return norm(firstArtist(artist == null ? "" : artist)) + "|" + norm(t);
    }

    /** Stuff that shows up in online searches but isn't music he'd want. */
    static final java.util.regex.Pattern JUNK = java.util.regex.Pattern.compile(
            "(?i)\\b(podcast|episode|ep\\.? ?\\d+ ?[-:]|interview|tutorial|sample pack|loop kit|type beat|nightcore|8d audio|sped up|slowed|ringtone|reaction|talk|lecture|audiobook|sermon|news)\\b");
    static boolean junkTrack(PlayerService.Track t) {
        if (t == null || t.title == null || t.title.trim().isEmpty()) return true;
        if (JUNK.matcher(t.title).find()) return true;
        if (t.duration > 0 && t.duration < 60000 && !"Deezer".equals(t.source)) return true;
        return t.duration > 3 * 3600000L;
    }

    static boolean close(String a, String b) {
        String x = norm(a), y = norm(b);
        return !x.isEmpty() && !y.isEmpty() && (x.equals(y) || (Math.min(x.length(), y.length()) >= 4 && (x.contains(y) || y.contains(x))));
    }

    static String firstArtist(String a) {
        String s = a.split("(?i)\\s+(feat\\.?|ft\\.?|featuring|&|x)\\s+|,|;|/")[0].trim();
        return s.isEmpty() ? a : s;
    }

    /** Deezer genre ids (stable list from api.deezer.com/genre). */
    static String genreName(int id) {
        switch (id) {
            case 132: return "Pop"; case 116: return "Rap/Hip Hop"; case 122: return "Reggaeton"; case 152: return "Rock";
            case 113: return "Dance"; case 165: return "R&B"; case 85: return "Alternative"; case 186: return "Christian";
            case 106: return "Electro"; case 466: return "Folk"; case 144: return "Reggae"; case 129: return "Jazz";
            case 52: return "French"; case 84: return "Country"; case 98: return "Classical"; case 173: return "Films/Games";
            case 464: return "Metal"; case 169: return "Soul & Funk"; case 2: return "African"; case 12: return "Arabic";
            case 16: return "Asian"; case 153: return "Blues"; case 75: return "Brazilian"; case 81: return "Indian";
            case 95: return "Kids"; case 197: return "Latin"; case 457: return "Audiobooks"; case 67: return "Salsa";
            case 65: return "Traditional Mexicano"; case 0: return null;
            default: return id > 0 ? "Genre " + id : null;
        }
    }

    /** New artists for Discover Weekly: linked (ListenBrainz + Deezer) to the artists he likes, and not in his library. Best first. */
    static List<String> discoverArtists(Context c, Model m, int n) {
        JSONObject cache = cache(c);
        Map<String, Double> score = new HashMap<>();
        Map<String, String> display = new HashMap<>();
        Set<String> blockedA = blockSet(c, "blockA");
        for (Map.Entry<String, Double> e : m.artist.entrySet()) {
            if (e.getValue() <= 0 || m.maxArtist <= 0) continue;
            JSONArray r = rel(cache.optJSONObject(e.getKey()));
            if (r == null) continue;
            double w = e.getValue() / m.maxArtist;
            for (int i = 0; i < r.length(); i++) {
                String name = r.optString(i), k = key(name);
                if (k.isEmpty() || m.artist.containsKey(k) || junkArtist(name) || blockedA.contains(k)) continue;
                double add = w * (1 - i / (double) Math.max(1, r.length()) * 0.7);
                Double cur = score.get(k);
                score.put(k, (cur == null ? 0 : cur) + add);   // linked to several of his artists = stronger
                display.put(k, name);
            }
        }
        List<Map.Entry<String, Double>> l = new ArrayList<>(score.entrySet());
        Collections.sort(l, (a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Double> e : l) { if (out.size() >= n) break; out.add(display.get(e.getKey())); }
        return out;
    }

    static final String[] MOOD_NAMES = {"Focus mix", "Sleep mix", "Meditate mix", "Psychedelic mix", "Space mix"};
    static final String[][] MOOD_TAGS = {
            {"focus", "binaural", "brainwaves", "lofi", "piano", "instrumental", "neoclassical", "post-rock", "ambient", "downtempo", "electronic"},
            {"sleep", "relax", "drone", "nature", "healing", "frequency", "long-form", "singing bowls", "ambient", "dreamy", "piano"},
            {"meditation", "singing bowls", "healing", "frequency", "yoga", "breathing", "shamanic", "handpan", "flute", "new age", "world"},
            {"psychedelic", "psybient", "psytrance", "shamanic", "space", "dub", "downtempo", "trance", "psychill"},
            {"space", "ethereal", "dark ambient", "drone", "cinematic", "ambient", "dark"}};

    /** Songs from his library that carry a mood's tags, weighted a little by how much he likes them. Up to 60. */
    static List<PlayerService.Track> moodMix(Context c, Model m, List<PlayerService.Track> lib, int mood, long seed) {
        JSONObject cache = cache(c), skips = Stats.obj(c, "skips");
        String[] want = MOOD_TAGS[mood];
        java.util.Random r = new java.util.Random(seed + mood * 7919L);
        String prof = mood == 0 ? "focus" : mood == 1 ? "sleep" : null;
        final JSONObject mp = prof == null ? null : Learn.obj(c, "play_" + prof), ms = prof == null ? null : Learn.obj(c, "skip_" + prof);
        List<Object[]> sc = new ArrayList<>();
        for (PlayerService.Track t : lib) {
            if (t.uri == null || skips.optInt(t.uri) >= 5) continue;
            Map<String, Double> tg = tags(cache, t);
            double s = 0;
            if (mp != null && mp.optInt(t.uri) >= 2 && ms.optInt(t.uri) == 0) s += 0.8;   // played in this mode, never skipped
            for (int i = 0; i < want.length; i++) {
                Double w = tg.get(want[i]);
                if (w != null) s += w * (i < 3 ? 1.6 : 1.0);
            }
            if (s <= 0) continue;
            Double like = m.song.get(t.uri);
            s *= 1 + Math.max(-0.5, Math.min(1.0, like == null ? 0 : like * 0.15));
            if (mp != null) s *= 1 + Learn.fit(mp, ms, t.uri) * 0.2;   // v10.0: his own focus / sleep profile
            s *= 0.8 + r.nextDouble() * 0.4;   // a fresh order each day
            sc.add(new Object[]{s, t});
        }
        Collections.sort(sc, (a, b) -> Double.compare((Double) b[0], (Double) a[0]));
        List<PlayerService.Track> out = new ArrayList<>();
        for (Object[] o : sc) { if (out.size() >= 60) break; out.add((PlayerService.Track) o[1]); }
        return out;
    }
}
