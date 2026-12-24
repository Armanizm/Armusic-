package com.arman.musicplayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v17.7: pure logic behind the batch review of "Songs on your phone without a name" (Identify).
 * No Android calls here, so it is covered by JVM tests (TagFixPlanTest).
 *
 * Before 17.7 every recognised song had its own "Save tags" button, a confirm dialog and, on Android 11+,
 * its own system write-permission dialog (MediaStore.createWriteRequest with one uri). Now all songs are
 * looked up first, the user ticks the ones to fix in one list, and one write request covers them all.
 */
final class TagFixPlan {
    private TagFixPlan() {}

    /** Score at or above which a match is ticked by default. */
    static final int CONFIDENT = 60;
    /** Field order used everywhere (same order as Id3Writer.map and TagEditor.requestEdit). */
    static final String[] FIELDS = {"Title", "Artist", "Album", "Year", "Genre"};

    /** One looked-up song. {@code track} is the app's own Track object (kept opaque so this class stays pure). */
    static final class Proposal {
        Object track;
        String uri;
        final String[] cur = {"", "", "", "", ""};
        final String[] neu = {"", "", "", "", ""};
        String cover;          // artwork url from the lookup, display only (the old feature never wrote covers)
        int score;
        boolean selected;
        boolean expanded;
        String error;          // set when writing failed
    }

    /** One changed field for the expanded row. */
    static final class Change {
        final int field; final String from, to;
        Change(int field, String from, String to) { this.field = field; this.from = from; this.to = to; }
    }

    static String clean(String s) {
        if (s == null) return "";
        s = s.trim();
        String l = s.toLowerCase(Locale.ROOT);
        if (l.equals("<unknown>") || l.startsWith("unknown artist") || l.startsWith("unknown album") || l.equals("unknown")) return "";
        return s;
    }

    /** Build a proposal from an AudD "result" object (the same fields the old per-song dialog used). */
    static Proposal fromAudd(Object track, String uri, String curTitle, String curArtist, String curAlbum, JSONObject r) {
        Proposal p = new Proposal();
        p.track = track; p.uri = uri;
        p.cur[0] = clean(curTitle); p.cur[1] = clean(curArtist); p.cur[2] = clean(curAlbum);
        if (r == null) return p;
        p.neu[0] = r.optString("title", "").trim();
        p.neu[1] = r.optString("artist", "").trim();
        p.neu[2] = r.optString("album", "").trim();
        String rd = r.optString("release_date", "");
        p.neu[3] = rd.length() >= 4 && rd.substring(0, 4).matches("\\d{4}") ? rd.substring(0, 4) : "";
        String genre = "";
        JSONObject am = r.optJSONObject("apple_music");
        if (am != null) {
            JSONArray g = am.optJSONArray("genreNames");
            if (g != null && g.length() > 0) genre = g.optString(0, "");
            JSONObject art = am.optJSONObject("artwork");
            if (art != null) {
                String u = art.optString("url", "");
                if (u.startsWith("http")) p.cover = u.replace("{w}", "200").replace("{h}", "200");
            }
        }
        if ("Music".equals(genre)) genre = "";
        p.neu[4] = genre.trim();
        if (p.cover == null) {
            JSONObject sp = r.optJSONObject("spotify");
            JSONObject al = sp == null ? null : sp.optJSONObject("album");
            JSONArray im = al == null ? null : al.optJSONArray("images");
            if (im != null && im.length() > 0) {
                JSONObject last = im.optJSONObject(im.length() - 1);
                String u = last == null ? "" : last.optString("url", "");
                if (u.startsWith("http")) p.cover = u;
            }
        }
        boolean catalogue = am != null || r.optJSONObject("spotify") != null || r.optJSONObject("deezer") != null;
        p.score = score(p.neu[0], p.neu[1], p.neu[2], rd, catalogue, p.cur[0]);
        p.selected = defaultSelected(p);
        return p;
    }

    /**
     * AudD gives no confidence number, so this is a heuristic 0..100:
     * title+artist 50, album 10, a catalogue entry (Apple Music / Spotify / Deezer) 25, a release date 5,
     * the old title or file name sharing a word with the new title 10.
     */
    static int score(String title, String artist, String album, String releaseDate, boolean catalogue, String oldTitle) {
        if (title == null || title.trim().isEmpty() || artist == null || artist.trim().isEmpty()) return 0;
        int s = 50;
        if (album != null && !album.trim().isEmpty()) s += 10;
        if (catalogue) s += 25;
        if (releaseDate != null && releaseDate.length() >= 4) s += 5;
        if (sharesWord(oldTitle, title)) s += 10;
        return Math.min(100, s);
    }

    static boolean sharesWord(String a, String b) {
        if (a == null || b == null) return false;
        String[] wa = a.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        String lb = " " + b.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        for (String w : wa) if (w.length() >= 3 && !w.matches("\\d+") && lb.contains(" " + w + " ")) return true;
        return false;
    }

    static boolean matched(Proposal p) { return p != null && !p.neu[0].isEmpty() && !p.neu[1].isEmpty(); }

    /** Ticked by default only for a confident match that actually changes something. */
    static boolean defaultSelected(Proposal p) { return matched(p) && p.score >= CONFIDENT && !diff(p).isEmpty(); }

    /** Fields the fix would change. An empty proposed value keeps the current one, so it is no change. */
    static List<Change> diff(Proposal p) {
        List<Change> out = new ArrayList<>();
        if (p == null) return out;
        for (int i = 0; i < FIELDS.length; i++) {
            String to = p.neu[i] == null ? "" : p.neu[i].trim();
            String from = p.cur[i] == null ? "" : p.cur[i].trim();
            if (!to.isEmpty() && !to.equals(from)) out.add(new Change(i, from, to));
        }
        return out;
    }

    /** The five values handed to the tag writer: the new value, or the current one when nothing was found. */
    static String[] values(Proposal p) {
        String[] v = new String[5];
        for (int i = 0; i < 5; i++) v[i] = p.neu[i] == null || p.neu[i].trim().isEmpty() ? (p.cur[i] == null ? "" : p.cur[i]) : p.neu[i].trim();
        return v;
    }

    static int countSelected(List<Proposal> list) { int n = 0; for (Proposal p : list) if (p.selected) n++; return n; }

    /** Select all / none: only rows with a real change can be ticked. */
    static void selectAll(List<Proposal> list, boolean on) { for (Proposal p : list) p.selected = on && matched(p) && !diff(p).isEmpty(); }

    static List<Proposal> selected(List<Proposal> list) { List<Proposal> o = new ArrayList<>(); for (Proposal p : list) if (p.selected) o.add(p); return o; }

    /** How many songs one run looks up: the old limit (5 on the shared free AudD key, 40 with the user's own token). */
    static int lookupLimit(boolean ownToken, int candidates) { return Math.max(0, Math.min(ownToken ? 40 : 5, candidates)); }

    /** Split into groups of {@code size} (lookups go group by group so Cancel is checked often). */
    static <T> List<List<T>> batches(List<T> list, int size) {
        List<List<T>> out = new ArrayList<>();
        if (list == null || size <= 0) return out;
        for (int i = 0; i < list.size(); i += size) out.add(new ArrayList<>(list.subList(i, Math.min(list.size(), i + size))));
        return out;
    }

    /** Western digits to Persian digits when the UI is Persian. */
    static String num(long n, boolean fa) {
        String s = String.valueOf(n);
        if (!fa) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) b.append(c >= '0' && c <= '9' ? (char) ('۰' + (c - '0')) : c);
        return b.toString();
    }

    static String progress(int done, int total, boolean fa) {
        return fa ? "در حال بررسی " + num(done, fa) + " از " + num(total, fa) + "…" : "Checking " + done + " of " + total + "…";
    }

    static String applyLabel(int n, boolean fa) {
        return fa ? "اعمال روی " + num(n, fa) + " آهنگ" : "Apply to " + n + (n == 1 ? " song" : " songs");
    }

    static String selectedLabel(int sel, int total, boolean fa) {
        return fa ? num(sel, fa) + " از " + num(total, fa) + " انتخاب شده" : sel + " of " + total + " selected";
    }

    static String summary(int ok, int failed, boolean fa) {
        if (fa) return num(ok, fa) + " آهنگ اصلاح شد" + (failed > 0 ? "، " + num(failed, fa) + " خطا" : "");
        return ok + (ok == 1 ? " song" : " songs") + " fixed" + (failed > 0 ? ", " + failed + (failed == 1 ? " error" : " errors") : "");
    }
}
