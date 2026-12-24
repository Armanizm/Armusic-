package com.arman.musicplayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** v21.6: more Persian podcast sources.
 *  1) A hand-picked list of well-known Persian shows, found by name in the Apple Podcasts directory (cached 7 days).
 *  2) gpodder.net search (free, no key) merged into podcast search results. */
final class PersianPods {
    private PersianPods() { }

    /** Show names as they appear in the directory; the first result whose name shares a word is taken. */
    static final String[] CURATED = {
            "چنل بی", "رادیو مرز", "بی پلاس", "رخ", "رادیو راه", "رادیو دال", "طبقه 16", "رادیو چهرازی",
            "پادگپ", "پادکست دیالوگ", "پادکست هفت", "تاریکخانه تاریخ", "تاریخ از بیخ", "شب‌های روانشناسی",
            "بوک‌کست", "داستان شب", "رادیو جادی", "گزیده پادکست فارسی"
    };
    static final long CACHE_MS = 7L * 24 * 3600 * 1000;
    static final String KEY = "faPodsCache", KEY_T = "faPodsCacheT";

    static boolean persian(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c >= 0x0600 && c <= 0x06FF) return true; }
        return false;
    }

    /** Loose match: the found title contains the wanted name or a word of 3+ letters from it. */
    static boolean nameMatches(String want, String got) {
        if (want == null || got == null) return false;
        String w = norm(want), g = norm(got);
        if (g.contains(w)) return true;
        for (String p : w.split(" ")) if (p.length() >= 3 && !p.equals("رادیو") && !p.equals("پادکست") && g.contains(p)) return true;
        return false;
    }

    static String norm(String s) {
        return s.replace('\u200c', ' ').replace('ي', 'ی').replace('ك', 'ک').replaceAll("[\\s\\-|:]+", " ").trim().toLowerCase(java.util.Locale.ROOT);
    }

    static List<MainActivity.Ent> curated(MainActivity ma) {
        try {
            long t = ma.prefs.getLong(KEY_T, 0);
            String c = ma.prefs.getString(KEY, null);
            if (c != null && System.currentTimeMillis() - t < CACHE_MS) {
                List<MainActivity.Ent> l = fromJson(c);
                if (l.size() >= 5) return l;
            }
        } catch (Throwable x) { AppLog.w("faPods cache", x); }
        List<MainActivity.Ent> out = new ArrayList<>();
        ExecutorService ex = Executors.newFixedThreadPool(4);
        try {
            List<Future<MainActivity.Ent>> fs = new ArrayList<>();
            for (String n : CURATED) fs.add(ex.submit(() -> {
                List<MainActivity.Ent> r = ma.spokenScreen.itunesPodcasts("https://itunes.apple.com/search?media=podcast&limit=3&term=" + MainActivity.enc(n));
                for (MainActivity.Ent e : r) if (nameMatches(n, e.name)) return e;
                return null;
            }));
            Set<String> seen = new HashSet<>();
            for (Future<MainActivity.Ent> f : fs) {
                try { MainActivity.Ent e = f.get(25, TimeUnit.SECONDS); if (e != null && seen.add(e.id)) out.add(e); }
                catch (Exception x) { AppLog.w("faPods one", x); }
            }
        } finally { ex.shutdownNow(); }
        if (out.size() >= 5) ma.prefs.edit().putString(KEY, toJson(out)).putLong(KEY_T, System.currentTimeMillis()).apply();
        return out;
    }

    /** gpodder.net directory search; feeds are RSS, same as Apple's. */
    static List<MainActivity.Ent> gpodder(String q) {
        List<MainActivity.Ent> out = new ArrayList<>();
        try { out = parseGpodder(MainActivity.get("https://gpodder.net/search.json?q=" + MainActivity.enc(q))); }
        catch (Exception x) { AppLog.w("gpodder", x); }
        return out;
    }

    static List<MainActivity.Ent> parseGpodder(String json) throws Exception {
        List<MainActivity.Ent> out = new ArrayList<>();
        JSONArray a = new JSONArray(json);
        for (int i = 0; i < a.length() && out.size() < 20; i++) {
            JSONObject o = a.getJSONObject(i);
            String url = o.optString("url", "");
            if (url.isEmpty()) continue;
            MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Podcast"; e.id = url;
            e.name = o.optString("title", ""); e.sub = o.optString("author", "");
            String img = o.optString("scaled_logo_url", o.optString("logo_url", ""));
            e.art = img.isEmpty() ? null : img;
            if (!e.name.isEmpty()) out.add(e);
        }
        return out;
    }

    /** Adds b's shows to a unless a already has the same feed or title. */
    static List<MainActivity.Ent> merge(List<MainActivity.Ent> a, List<MainActivity.Ent> b) {
        List<MainActivity.Ent> out = new ArrayList<>(a);
        Set<String> seen = new HashSet<>();
        for (MainActivity.Ent e : a) { seen.add(key(e.id)); seen.add(norm(String.valueOf(e.name))); }
        for (MainActivity.Ent e : b) if (seen.add(key(e.id)) && seen.add(norm(String.valueOf(e.name)))) out.add(e);
        return out;
    }

    static String key(String feed) {
        if (feed == null) return "";
        return feed.replaceFirst("^https?://", "").replaceAll("/+$", "").toLowerCase(java.util.Locale.ROOT);
    }

    static String toJson(List<MainActivity.Ent> l) {
        JSONArray a = new JSONArray();
        try { for (MainActivity.Ent e : l) a.put(new JSONObject().put("id", e.id).put("n", e.name).put("s", e.sub).put("a", e.art == null ? "" : e.art)); }
        catch (Exception x) { AppLog.w("PersianPods.toJson", x); }
        return a.toString();
    }

    static List<MainActivity.Ent> fromJson(String s) throws Exception {
        List<MainActivity.Ent> out = new ArrayList<>();
        JSONArray a = new JSONArray(s);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Podcast";
            e.id = o.optString("id"); e.name = o.optString("n"); e.sub = o.optString("s");
            String art = o.optString("a", ""); e.art = art.isEmpty() ? null : art;
            out.add(e);
        }
        return out;
    }
}
