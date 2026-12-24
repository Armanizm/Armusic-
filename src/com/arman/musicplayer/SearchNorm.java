package com.arman.musicplayer;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v20.0 Persian-aware library search, pure (no Android).
 * <ul>
 *   <li>Arabic ي ى ئ → ی, ك → ک, ة → ه, ۀ → ه‌ی, أ إ آ ٱ → ا, ؤ → و</li>
 *   <li>diacritics (Arabic harakat, Latin accents) and tatweel removed</li>
 *   <li>ZWNJ and punctuation count as a space; a word typed without its ZWNJ or space still matches</li>
 *   <li>Persian, Arabic and Latin digits are the same digit; case does not matter</li>
 *   <li>every word of the query must match (AND), in any field and any order</li>
 * </ul>
 * Ranking: exact field > field starts with the query > a word starts with it > it appears inside a word;
 * title counts more than artist, artist more than album.
 */
final class SearchNorm {
    private SearchNorm() { }

    /** Normalized text: one space between words, lower case, no marks. Never null. */
    static String norm(String s) {
        if (s == null || s.isEmpty()) return "";
        if (s.indexOf('\u06C0') >= 0 || s.indexOf('\u0654') >= 0)   // ۀ (ezafe) is the same as ه‌ی
            s = s.replace("\u06C0", "\u0647\u200C\u06CC").replace("\u0647\u0654", "\u0647\u200C\u06CC").replace("\u06D5\u0654", "\u0647\u200C\u06CC");
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(d.length());
        boolean space = true;
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            int type = Character.getType(c);
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || c == '\u0640') continue;   // harakat, accents, tatweel
            if (c == '\u200B' || c == '\u200D' || c == '\u200E' || c == '\u200F' || c == '\uFEFF') continue;           // invisible joiners / marks
            c = fold(c);
            if (Character.isLetterOrDigit(c)) { b.append(c); space = false; }
            else if (!space) { b.append(' '); space = true; }                                                         // ZWNJ, spaces, punctuation
        }
        int n = b.length();
        if (n > 0 && b.charAt(n - 1) == ' ') b.setLength(n - 1);
        return b.toString();
    }

    static char fold(char c) {
        switch (c) {
            case '\u064A': case '\u0649': case '\u0626': case '\u06CC': return '\u06CC';   // ي ى ئ ی
            case '\u0643': case '\u06A9': return '\u06A9';                                 // ك ک
            case '\u0629': case '\u06C0': case '\u06C1': case '\u06D5': return '\u0647';   // ة ۀ ہ ە → ه
            case '\u0623': case '\u0625': case '\u0622': case '\u0671': return '\u0627';   // أ إ آ ٱ → ا (NFD usually did this already)
            case '\u0624': return '\u0648';                                                // ؤ → و
            case '\u200C': return ' ';                                                     // ZWNJ
        }
        if (c >= '\u06F0' && c <= '\u06F9') return (char) ('0' + (c - '\u06F0'));
        if (c >= '\u0660' && c <= '\u0669') return (char) ('0' + (c - '\u0660'));
        if (c < 128) return Character.toLowerCase(c);
        String l = String.valueOf(c).toLowerCase(Locale.ROOT);
        return l.length() == 1 ? l.charAt(0) : c;
    }

    /** Query words (normalized, AND-matched). */
    static String[] words(String q) {
        String n = norm(q);
        return n.isEmpty() ? new String[0] : n.split(" ");
    }

    static String compact(String n) { return n.replace(" ", ""); }

    // ---------- scoring ----------
    static final int NONE = 0;

    /** How well one query word matches one normalized field: 0 none, 1 inside, 2 compact match, 3 word start, 4 field start, 5 exact. */
    static int wordScore(String word, String field) {
        if (field.isEmpty() || word.isEmpty()) return NONE;
        if (field.equals(word)) return 5;
        if (field.startsWith(word)) return 4;
        int at = field.indexOf(word);
        while (at > 0) {
            if (field.charAt(at - 1) == ' ') return 3;
            at = field.indexOf(word, at + 1);
        }
        if (field.contains(word)) return 1;
        return compact(field).contains(word) ? 2 : NONE;
    }

    /**
     * Score of a query against weighted normalized fields; 0 when some word matches nowhere.
     * Also matches a query typed without spaces / ZWNJ against a field that has them (and the reverse).
     */
    static int score(String[] words, String[] fields, int[] weights) {
        if (words.length == 0) return 1;
        int total = 0;
        for (String w : words) {
            int best = 0;
            for (int f = 0; f < fields.length; f++) {
                int s = wordScore(w, fields[f]);
                if (s > 0) best = Math.max(best, s * weights[f]);
            }
            if (best == 0) best = finglishBest(w, fields, weights);   // v26.0: "salam" finds «سلام», and the reverse
            if (best == 0) return 0;
            total += best;
        }
        // whole query bonus: the phrase itself (ignoring spaces) starts or equals a field
        String phrase = compact(String.join(" ", words));
        for (int f = 0; f < fields.length; f++) {
            String c = compact(fields[f]);
            if (c.equals(phrase)) total += 6 * weights[f];
            else if (c.startsWith(phrase)) total += 3 * weights[f];
        }
        return total;
    }

    // ---------- v26.0 finglish: Persian typed in Latin letters (and Latin names typed in Persian) ----------
    static boolean persian(String s) {
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c >= '\u0600' && c <= '\u06FF') return true; }
        return false;
    }

    /**
     * A sound skeleton both scripts share: consonants only, similar sounds folded together.
     * "khoshgel" and «خوشگل» both give "xSgl"; "salam" and «سلام» give "slm".
     */
    static String skel(String s) {
        StringBuilder b = new StringBuilder(s.length());
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i), nx = i + 1 < n ? s.charAt(i + 1) : 0;
            boolean end = i + 1 >= n || s.charAt(i + 1) == ' ';
            switch (c) {
                case 'k': if (nx == 'h') { b.append('x'); i++; } else b.append('k'); break;
                case 's': if (nx == 'h') { b.append('S'); i++; } else b.append('s'); break;
                case 'c': if (nx == 'h') { b.append('c'); i++; } else b.append('k'); break;
                case 'g': if (nx == 'h') { b.append('q'); i++; } else b.append('g'); break;
                case 'z': if (nx == 'h') i++; b.append('z'); break;
                case 'h': if (!end || b.length() == 0) b.append('h'); break;   // a final h is usually the silent «ه»
                case 'q': b.append('q'); break;
                case 'x': b.append('x'); break;
                case 'a': case 'e': case 'i': case 'o': case 'u': case 'y': case 'v': case 'w': case '\'': case ' ': break;
                case 'b': case 'p': case 't': case 'j': case 'd': case 'r': case 'f': case 'l': case 'm': case 'n': b.append(c); break;
                // Persian
                case '\u0628': b.append('b'); break;            case '\u067E': b.append('p'); break;
                case '\u062A': case '\u0637': b.append('t'); break;
                case '\u062B': case '\u0633': case '\u0635': b.append('s'); break;
                case '\u062C': b.append('j'); break;            case '\u0686': b.append('c'); break;
                case '\u062D': b.append('h'); break;
                case '\u0647': if (!end || b.length() == 0) b.append('h'); break;
                case '\u062E': b.append('x'); break;            case '\u062F': b.append('d'); break;
                case '\u0630': case '\u0632': case '\u0636': case '\u0638': case '\u0698': b.append('z'); break;
                case '\u0631': b.append('r'); break;            case '\u0634': b.append('S'); break;
                case '\u063A': case '\u0642': b.append('q'); break;
                case '\u0641': b.append('f'); break;            case '\u06A9': b.append('k'); break;
                case '\u06AF': b.append('g'); break;            case '\u0644': b.append('l'); break;
                case '\u0645': b.append('m'); break;            case '\u0646': b.append('n'); break;
                default:
                    if (c >= '0' && c <= '9') b.append(c);
                    // ا آ ع ء و ی and anything else: no consonant of their own here
            }
        }
        return b.toString();
    }

    /** A query word that failed normally, tried by sound against fields written in the other script. */
    static int finglishBest(String w, String[] fields, int[] weights) {
        boolean wp = persian(w);
        String ws = null;
        int best = 0;
        for (int f = 0; f < fields.length; f++) {
            String fl = fields[f];
            if (fl.isEmpty() || persian(fl) == wp) continue;   // same script: the normal match already decided
            if (ws == null) { ws = skel(w); if (ws.length() < 3) return 0; }
            String fs = skel(fl);
            int s = fs.startsWith(ws) ? 2 : fs.contains(ws) ? 1 : 0;
            if (s > 0) best = Math.max(best, s * weights[f]);
        }
        return best;
    }

    /** True when every word appears somewhere (the filter used by the library lists). */
    static boolean matches(String[] words, String... normFields) {
        if (words.length == 0) return true;
        int[] w = new int[normFields.length];
        java.util.Arrays.fill(w, 1);
        return score(words, normFields, w) > 0;
    }

    // ---------- tracks ----------
    static final int[] TRACK_WEIGHTS = {3, 2, 1, 1, 1};

    /** Normalized fields of a song: title, artist, album, album artist, genre (cached on the track). */
    static String[] fields(PlayerService.Track t) {
        String[] f = t.nf;
        if (f != null && t.nk != null) return f;
        String k = t.nk;
        if (k == null) {
            k = norm(t.title) + "\n" + norm(t.artist) + "\n" + norm(t.album) + "\n" + norm(t.albumArtist) + "\n" + norm(t.genre);
            t.nk = k;
        }
        f = k.split("\n", -1);   // v20.4: split once, not on every keystroke
        t.nf = f;
        return f;
    }

    /** v20.4: normalized group name / sub-line, cached on the group (recomputed only when the text changes). */
    static String groupName(MainActivity.Album a) {
        if (a.nName == null || a.nNameOf != a.name) { a.nName = norm(a.name); a.nNameOf = a.name; }
        return a.nName;
    }

    static String groupSub(MainActivity.Album a) {
        if (a.nSub == null || a.nSubOf != a.artist) { a.nSub = norm(a.artist); a.nSubOf = a.artist; }
        return a.nSub;
    }

    static int scoreGroup(String[] words, MainActivity.Album a, boolean useSub) {
        return score(words, new String[]{groupName(a), useSub ? groupSub(a) : ""}, new int[]{3, 1});
    }

    static int score(String[] words, PlayerService.Track t) { return score(words, fields(t), TRACK_WEIGHTS); }

    /** Songs that match every word, best first; ties keep the incoming order (the user's sort). */
    static List<PlayerService.Track> rankTracks(List<PlayerService.Track> in, String query) {
        String[] w = words(query);
        List<PlayerService.Track> out = new ArrayList<>();
        if (w.length == 0) { out.addAll(in); return out; }
        final List<int[]> sc = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            int s = score(w, in.get(i));
            if (s > 0) sc.add(new int[]{s, i});
        }
        java.util.Collections.sort(sc, (a, b) -> a[0] != b[0] ? Integer.compare(b[0], a[0]) : Integer.compare(a[1], b[1]));
        for (int[] p : sc) out.add(in.get(p[1]));
        return out;
    }

    /** A group (album, artist, folder, playlist): name counts most, then its artist / path. */
    static int scoreGroup(String[] words, String name, String sub) {
        return score(words, new String[]{norm(name), norm(sub)}, new int[]{3, 1});
    }

    static List<MainActivity.Album> rankGroups(List<MainActivity.Album> in, String query, boolean useSub) {
        String[] w = words(query);
        List<MainActivity.Album> out = new ArrayList<>();
        if (w.length == 0) { out.addAll(in); return out; }
        List<int[]> sc = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            MainActivity.Album a = in.get(i);
            int s = scoreGroup(w, a, useSub);
            if (s > 0) sc.add(new int[]{s, i});
        }
        java.util.Collections.sort(sc, (a, b) -> a[0] != b[0] ? Integer.compare(b[0], a[0]) : Integer.compare(a[1], b[1]));
        for (int[] p : sc) out.add(in.get(p[1]));
        return out;
    }
}
