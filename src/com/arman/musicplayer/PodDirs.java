package com.arman.musicplayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v22.8: more podcast sources that need no key.
 *  1) fyyd.de directory: search (finds many Persian shows Apple misses) and "hot right now" per language.
 *  2) OPML: bring subscriptions over from Castbox, Podcast Addict, AntennaPod, Pocket Casts..., and take them back out.
 */
final class PodDirs {
    private PodDirs() { }

    static List<MainActivity.Ent> fyydSearch(String q) {
        try { return parseFyyd(MainActivity.get("https://api.fyyd.de/0.2/search/podcast?count=20&term=" + MainActivity.enc(q))); }
        catch (Exception x) { AppLog.w("fyyd search", x); return new ArrayList<>(); }
    }

    /** Shows that are popular right now in one language ("fa", "en"...). */
    static List<MainActivity.Ent> fyydHot(String lang) {
        try { return parseFyyd(MainActivity.get("https://api.fyyd.de/0.2/feature/podcast/hot?count=20&language=" + MainActivity.enc(lang))); }
        catch (Exception x) { AppLog.w("fyyd hot", x); return new ArrayList<>(); }
    }

    static List<MainActivity.Ent> parseFyyd(String json) throws Exception {
        List<MainActivity.Ent> out = new ArrayList<>();
        JSONArray a = new JSONObject(json).optJSONArray("data");
        if (a == null) return out;
        for (int i = 0; i < a.length() && out.size() < 20; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String feed = o.optString("xmlURL", "");
            String title = o.optString("title", "").trim();
            if (!feed.startsWith("http") || title.isEmpty()) continue;
            MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Podcast"; e.id = feed;
            e.name = title; e.sub = o.optString("author", "");
            String img = o.optString("smallImageURL", "");
            if (img.isEmpty()) img = o.optString("imgURL", "");
            e.art = img.startsWith("http") ? img : null;
            out.add(e);
        }
        return out;
    }

    // ---------- OPML ----------

    static final Pattern OUTLINE = Pattern.compile("<outline\\b([^>]*)>", Pattern.CASE_INSENSITIVE);

    /** Every feed in an OPML file (outline elements with an xmlUrl), name taken from text or title. */
    static List<MainActivity.Ent> parseOpml(String xml) {
        List<MainActivity.Ent> out = new ArrayList<>();
        if (xml == null) return out;
        java.util.Set<String> seen = new java.util.HashSet<>();
        Matcher m = OUTLINE.matcher(xml);
        while (m.find()) {
            String attrs = m.group(1);
            String feed = attr(attrs, "xmlUrl");
            if (feed == null || !feed.trim().startsWith("http")) continue;
            feed = feed.trim();
            if (!seen.add(PersianPods.key(feed))) continue;
            String name = attr(attrs, "text");
            if (name == null || name.trim().isEmpty()) name = attr(attrs, "title");
            MainActivity.Ent e = new MainActivity.Ent(); e.kind = 1; e.src = "Podcast"; e.id = feed;
            e.name = name == null || name.trim().isEmpty() ? feed : name.trim(); e.sub = "";
            String img = attr(attrs, "imageUrl");
            e.art = img != null && img.startsWith("http") ? img : null;
            out.add(e);
        }
        return out;
    }

    static String attr(String attrs, String name) {
        Matcher m = Pattern.compile("(?i)\\b" + name + "\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").matcher(attrs);
        if (!m.find()) return null;
        return unesc(m.group(2) != null ? m.group(2) : m.group(3));
    }

    static String unesc(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&");
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String buildOpml(List<MainActivity.Ent> pods) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n  <head><title>Armusic podcasts</title></head>\n  <body>\n");
        for (MainActivity.Ent e : pods) {
            if (e.id == null || e.id.isEmpty()) continue;
            String n = esc(e.name == null ? e.id : e.name);
            sb.append("    <outline type=\"rss\" text=\"").append(n).append("\" title=\"").append(n)
              .append("\" xmlUrl=\"").append(esc(e.id)).append("\"");
            if (e.art != null) sb.append(" imageUrl=\"").append(esc(e.art)).append("\"");
            sb.append("/>\n");
        }
        sb.append("  </body>\n</opml>\n");
        return sb.toString();
    }
}
