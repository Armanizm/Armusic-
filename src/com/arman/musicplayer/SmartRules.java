package com.arman.musicplayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v20.1 rule-based smart playlists. A rule list is "field + condition + value" rows joined by ALL or ANY, with a sort
 * and a limit. Built-in ones (Most played, Recently added, Not played lately, Never played, This year's music) always exist;
 * the user's own are saved in Store "ui/smartLists". Evaluation is pure (unit-tested) and also feeds Android Auto.
 */
final class SmartRules {
    // fields
    static final String PLAYS = "plays", LAST = "lastPlayed", ADDED = "added", YEAR = "year", GENRE = "genre", FOLDER = "folder",
            ARTIST = "artist", ALBUM = "album", FAV = "favorite", MINUTES = "minutes";
    static final String[] FIELDS = {PLAYS, LAST, ADDED, YEAR, GENRE, FOLDER, ARTIST, ALBUM, FAV, MINUTES};
    static final String[] FIELD_LABELS = {"Times played", "Last played (days ago)", "Added (days ago)", "Year", "Genre", "Folder",
            "Artist", "Album", "Favorite", "Length (minutes)"};
    // conditions
    static final String GT = "gt", LT = "lt", EQ = "eq", HAS = "has", IS = "is", NOT = "not";
    static final String[] NUM_OPS = {GT, LT, EQ}, TEXT_OPS = {HAS, IS, NOT}, FAV_OPS = {IS};
    // sorts
    static final String[] SORTS = {"plays", "added", "lastPlayed", "leastRecent", "year", "title", "album", "random"};
    static final String[] SORT_LABELS = {"Most played first", "Newest first", "Recently played first", "Longest unplayed first",
            "Oldest year first", "Title", "Album order", "Shuffled (new order each day)"};

    static final class Cond {
        String field, op, value;
        Cond(String f, String o, String v) { field = f; op = o; value = v == null ? "" : v; }
        // v20.4 (M2): the value normalized once per condition, not once per song (recomputed if the value is edited)
        private String nvOf, nv; private String[] nw;
        String nv() { prep(); return nv; }
        String[] nw() { prep(); return nw; }
        private void prep() { String v = value; if (nv == null || nvOf != v) { nw = SearchNorm.words(v); nv = SearchNorm.norm(v); nvOf = v; } }
    }

    static final class Rule {
        String name = "";
        boolean any = false, builtin = false;
        final List<Cond> conds = new ArrayList<>();
        int limit = 0;           // 0 = no limit
        String sort = "title";
        Rule add(String f, String o, String v) { conds.add(new Cond(f, o, v)); return this; }
    }

    /** What a rule is checked against. */
    static final class Ctx {
        List<PlayerService.Track> lib = new ArrayList<>();
        Map<String, Integer> counts = new HashMap<>();
        Map<String, Long> last = new HashMap<>();
        Set<String> favs = new HashSet<>();
        long now = System.currentTimeMillis();
        long seed = 0;   // shuffled sort: one order per day

        int plays(PlayerService.Track t) { Integer n = counts.get(t.uri); return n == null ? 0 : n; }
        long last(PlayerService.Track t) { Long n = last.get(t.uri); return n == null ? 0 : n; }

        static Ctx of(List<PlayerService.Track> lib, JSONObject counts, JSONObject last, List<PlayerService.Track> favs, long now) {
            Ctx c = new Ctx();
            c.lib = lib; c.now = now;
            c.seed = now / 86_400_000L;
            for (PlayerService.Track t : lib) {
                if (t.uri == null) continue;
                if (counts != null && counts.has(t.uri)) c.counts.put(t.uri, counts.optInt(t.uri));
                if (last != null && last.has(t.uri)) c.last.put(t.uri, last.optLong(t.uri));
            }
            if (favs != null) for (PlayerService.Track f : favs) if (f.uri != null) c.favs.add(f.uri);
            return c;
        }
    }

    private SmartRules() { }

    static boolean numeric(String field) {
        return PLAYS.equals(field) || LAST.equals(field) || ADDED.equals(field) || YEAR.equals(field) || MINUTES.equals(field);
    }

    static String[] opsFor(String field) { return FAV.equals(field) ? FAV_OPS : numeric(field) ? NUM_OPS : TEXT_OPS; }

    static String opLabel(String field, String op) {
        if (FAV.equals(field)) return "is";
        switch (op) {
            case GT: return LAST.equals(field) || ADDED.equals(field) ? "more than" : "at least";
            case LT: return LAST.equals(field) || ADDED.equals(field) ? "less than" : "at most";
            case EQ: return "exactly";
            case HAS: return "contains";
            case IS: return "is";
            default: return "is not";
        }
    }

    static long num(String v) {
        int n = AlbumModel.num(v == null ? "" : v.trim());
        return n;
    }

    /** One condition against one song. Numbers: "at least" / "at most" are inclusive; days count from [now]. */
    static boolean test(Cond c, PlayerService.Track t, Ctx x) {
        long day = 86_400_000L;
        switch (c.field) {
            case PLAYS: return cmp(x.plays(t), c.op, num(c.value));
            case LAST: {
                long l = x.last(t);
                long ago = l <= 0 ? Long.MAX_VALUE / 4 : (x.now - l) / day;   // never played = very long ago
                if (GT.equals(c.op)) return ago > num(c.value);
                if (LT.equals(c.op)) return l > 0 && ago < num(c.value);
                return l > 0 && ago == num(c.value);
            }
            case ADDED: {
                if (t.dateAdded <= 0) return false;
                long ago = (x.now / 1000 - t.dateAdded) / 86_400L;   // MediaStore dateAdded is in seconds
                if (GT.equals(c.op)) return ago > num(c.value);
                if (LT.equals(c.op)) return ago < num(c.value);
                return ago == num(c.value);
            }
            case YEAR: return t.year > 0 && cmp(t.year, c.op, num(c.value));
            case MINUTES: return t.duration > 0 && cmp(t.duration / 60000, c.op, num(c.value));
            case FAV: return x.favs.contains(t.uri) == !isNo(c.value);
            default: {
                String[] tf = SearchNorm.fields(t);   // v20.4: cached normalized title/artist/album/album artist/genre
                String nf = GENRE.equals(c.field) ? tf[4] : FOLDER.equals(c.field) ? SearchNorm.norm(t.folder) : ARTIST.equals(c.field)
                        ? (tf[1] + " " + tf[3]).trim() : ALBUM.equals(c.field) ? tf[2] : "";
                String nv = c.nv();
                if (nv.isEmpty()) return !NOT.equals(c.op);
                boolean has;
                if (IS.equals(c.op) || NOT.equals(c.op)) {
                    has = nf.equals(nv);
                    if (!has && ARTIST.equals(c.field)) has = tf[1].equals(nv) || tf[3].equals(nv);
                    if (!has && FOLDER.equals(c.field)) has = SearchNorm.norm(t.folder == null ? "" : t.folder.substring(t.folder.lastIndexOf('/') + 1)).equals(nv);
                } else has = SearchNorm.matches(c.nw(), nf);
                return NOT.equals(c.op) != has;
            }
        }
    }

    /** "no", "false", "0", «نه», «خیر» -> true (a Favorite rule asking for non-favourites). */
    static boolean isNo(String v) { return SearchNorm.norm(v).matches("no|false|0|نه|خیر"); }

    static boolean cmp(long a, String op, long b) {
        if (GT.equals(op)) return a >= b;
        if (LT.equals(op)) return a <= b;
        return a == b;
    }

    static boolean matches(Rule r, PlayerService.Track t, Ctx x) {
        if (r.conds.isEmpty()) return true;
        for (Cond c : r.conds) {
            boolean ok = test(c, t, x);
            if (r.any && ok) return true;
            if (!r.any && !ok) return false;
        }
        return !r.any;
    }

    /** The songs of a smart playlist, sorted and limited. Live (radio) items never count. */
    static List<PlayerService.Track> eval(Rule r, Ctx x) {
        List<PlayerService.Track> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (PlayerService.Track t : x.lib) if (t != null && !t.live && t.uri != null && seen.add(t.uri) && matches(r, t, x)) out.add(t);
        Comparator<PlayerService.Track> title = SortKey.TITLE_ORDER;   // v20.4 Persian alphabet
        switch (r.sort == null ? "title" : r.sort) {
            case "plays": Collections.sort(out, (a, b) -> { int c = Integer.compare(x.plays(b), x.plays(a)); return c != 0 ? c : title.compare(a, b); }); break;
            case "added": Collections.sort(out, (a, b) -> { int c = Long.compare(b.dateAdded, a.dateAdded); return c != 0 ? c : title.compare(a, b); }); break;
            case "lastPlayed": Collections.sort(out, (a, b) -> { int c = Long.compare(x.last(b), x.last(a)); return c != 0 ? c : title.compare(a, b); }); break;
            case "leastRecent": Collections.sort(out, (a, b) -> { int c = Long.compare(x.last(a), x.last(b)); return c != 0 ? c : title.compare(a, b); }); break;
            case "year": Collections.sort(out, AlbumModel.ARTIST_ORDER); break;
            case "album": Collections.sort(out, (a, b) -> { int c = SortKey.ALBUM_NAME_ORDER.compare(a, b); return c != 0 ? c : AlbumModel.ALBUM_ORDER.compare(a, b); }); break;
            case "random": Collections.sort(out, title); Collections.shuffle(out, new java.util.Random(x.seed * 31 + r.name.hashCode())); break;
            default: Collections.sort(out, title);
        }
        if (r.limit > 0 && out.size() > r.limit) return new ArrayList<>(out.subList(0, r.limit));
        return out;
    }

    // ---------- built-in lists ----------
    /** v20.5: the Solar Hijri year of a moment. The year turns at Nowruz, taken as 21 March (20 March in some years,
     *  so that one day may count as the old year). Pure. */
    static int solarYear(long ms) {
        java.util.Calendar cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tehran"));
        cal.setTimeInMillis(ms);
        int gy = cal.get(java.util.Calendar.YEAR), m = cal.get(java.util.Calendar.MONTH), d = cal.get(java.util.Calendar.DAY_OF_MONTH);
        boolean after = m > java.util.Calendar.MARCH || m == java.util.Calendar.MARCH && d >= 21;
        return after ? gy - 621 : gy - 622;
    }

    static List<Rule> builtins(long now) {
        List<Rule> l = new ArrayList<>();
        Rule r = new Rule(); r.name = "Most played"; r.builtin = true; r.sort = "plays"; r.limit = 50; r.add(PLAYS, GT, "1"); l.add(r);
        r = new Rule(); r.name = "Recently added"; r.builtin = true; r.sort = "added"; r.limit = 100; r.add(ADDED, LT, "30"); l.add(r);
        r = new Rule(); r.name = "Not played lately"; r.builtin = true; r.sort = "leastRecent"; r.limit = 100; r.add(PLAYS, GT, "1").add(LAST, GT, "30"); l.add(r);
        r = new Rule(); r.name = "Never played"; r.builtin = true; r.sort = "random"; r.limit = 100; r.add(PLAYS, EQ, "0"); l.add(r);
        int y = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        if (now > 0) { java.util.Calendar cal = java.util.Calendar.getInstance(); cal.setTimeInMillis(now); y = cal.get(java.util.Calendar.YEAR); }
        // v20.5 (L2): Persian tags often carry the Solar Hijri year (1405), so either year counts
        r = new Rule(); r.name = "This year's music"; r.builtin = true; r.sort = "added"; r.any = true;
        r.add(YEAR, EQ, String.valueOf(y)).add(YEAR, EQ, String.valueOf(solarYear(now > 0 ? now : System.currentTimeMillis()))); l.add(r);
        return l;
    }

    // ---------- storage ----------
    static JSONArray toJson(List<Rule> rules) {
        JSONArray a = new JSONArray();
        try {
            for (Rule r : rules) {
                if (r.builtin) continue;
                JSONObject o = new JSONObject();
                o.put("name", r.name); o.put("any", r.any); o.put("limit", r.limit); o.put("sort", r.sort);
                JSONArray cs = new JSONArray();
                for (Cond c : r.conds) cs.put(new JSONObject().put("f", c.field).put("o", c.op).put("v", c.value));
                o.put("conds", cs);
                a.put(o);
            }
        } catch (Exception e) { AppLog.w("SmartRules/toJson", e); }
        return a;
    }

    static List<Rule> fromJson(String json) {
        List<Rule> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json == null || json.isEmpty() ? "[]" : json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Rule r = new Rule();
                r.name = o.optString("name"); r.any = o.optBoolean("any"); r.limit = o.optInt("limit"); r.sort = o.optString("sort", "title");
                JSONArray cs = o.optJSONArray("conds");
                for (int k = 0; cs != null && k < cs.length(); k++) {
                    JSONObject c = cs.getJSONObject(k);
                    String f = c.optString("f"), op = c.optString("o");
                    if (java.util.Arrays.asList(FIELDS).contains(f)) r.add(f, op, c.optString("v"));
                }
                if (!r.name.isEmpty()) out.add(r);
            }
        } catch (Exception e) { AppLog.w("SmartRules/fromJson", e); }
        return out;
    }

    static final String KEY = "ui/smartLists";

    /** Built-ins first, then the user's own lists. */
    static List<Rule> all(android.content.Context c) {
        List<Rule> l = builtins(System.currentTimeMillis());
        l.addAll(fromJson(Store.get(c, KEY, "[]")));
        return l;
    }

    static void saveUser(android.content.Context c, List<Rule> all) { Store.put(c, KEY, toJson(all).toString()); }

    static Rule find(List<Rule> l, String name) {
        for (Rule r : l) if (r.name.equals(name)) return r;
        return null;
    }

    /** Adds or replaces a user list by name (built-in names are refused: returns false). */
    static boolean upsert(List<Rule> all, Rule r) {
        Rule old = find(all, r.name);
        if (old != null && old.builtin) return false;
        if (old != null) all.set(all.indexOf(old), r); else all.add(r);
        return true;
    }

    /** One readable line per rule, for the list subtitle (English; Tr translates the pieces it knows). */
    static String describe(Rule r) {
        StringBuilder b = new StringBuilder();
        for (Cond c : r.conds) {
            if (b.length() > 0) b.append(r.any ? " / " : " + ");
            int fi = java.util.Arrays.asList(FIELDS).indexOf(c.field);
            String v = FAV.equals(c.field) ? (isNo(c.value) ? "No" : "Yes") : c.value;
            b.append(Tr.t(fi >= 0 ? FIELD_LABELS[fi] : c.field)).append(' ').append(Tr.t(opLabel(c.field, c.op))).append(' ')
                    .append(Tr.on ? Tr.faDigits(Tr.t(v)) : v);
        }
        return b.toString();
    }
}
