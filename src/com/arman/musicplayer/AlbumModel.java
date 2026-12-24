package com.arman.musicplayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v20.0 album correctness, pure (no Android): disc / track numbers, album artist, compilations ("Various Artists"),
 * year, and the order songs play in inside an album, an artist and a folder. LibraryLoader fills the fields from
 * MediaStore and calls {@link #group} to build the Albums / Artists / Folders lists.
 */
final class AlbumModel {
    /** Canonical key of the compilation artist (the visible label is localized by {@link #variousLabel}). */
    static final String VARIOUS = "Various Artists";

    private AlbumModel() { }

    static String variousLabel(boolean fa) { return fa ? "هنرمندان مختلف" : VARIOUS; }

    /** MediaStore TRACK holds disc × 1000 + track. */
    static int discOf(int raw) { return raw > 0 ? raw / 1000 : 0; }
    static int trackOf(int raw) { return raw > 0 ? raw % 1000 : 0; }

    /** "3", "03", "3/12", " 3 of 12" -> 3; anything else -> 0. Persian / Arabic digits count too. */
    static int num(String s) {
        if (s == null) return 0;
        int n = 0, digits = 0;
        for (int i = 0; i < s.length(); i++) {
            int d = digit(s.charAt(i));
            if (d >= 0) { if (digits < 6) n = n * 10 + d; digits++; }
            else if (digits > 0) break;
            else if (!Character.isWhitespace(s.charAt(i))) return 0;
        }
        return n;
    }

    static int digit(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= '\u06F0' && c <= '\u06F9') return c - '\u06F0';
        if (c >= '\u0660' && c <= '\u0669') return c - '\u0660';
        return -1;
    }

    /** Year from a tag value ("1999", "1999-05-01", "۱۳۹۸"); 0 when it is not a plausible year. */
    static int year(String s) {
        if (s == null) return 0;
        int y = num(s.trim());
        return plausibleYear(y) ? y : 0;
    }

    static boolean plausibleYear(int y) { return (y >= 1900 && y <= 2100) || (y >= 1280 && y <= 1480); }   // Gregorian or Solar Hijri

    /** Fallback track number from a file name: "03 - Song.mp3", "1-04 Song.flac" (disc 1, track 4), "07. Song". */
    static int[] fromFileName(String path) {
        if (path == null) return new int[]{0, 0};
        String n = path.substring(path.lastIndexOf('/') + 1);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})[-.](\\d{1,3})[ ._\\-]").matcher(n);
        if (m.find()) return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
        m = java.util.regex.Pattern.compile("^(\\d{1,3})(?:\\s*[-._)]\\s*|\\s+)\\D").matcher(n);
        if (m.find()) { int t = Integer.parseInt(m.group(1)); if (t > 0 && t < 200) return new int[]{0, t}; }
        return new int[]{0, 0};
    }

    static boolean real(String s) {
        if (s == null) return false;
        String t = s.trim();
        return !t.isEmpty() && !t.equals("<unknown>") && !t.equalsIgnoreCase("Unknown artist");
    }

    /** Tag spellings of a compilation artist. */
    static boolean isVarious(String s) {
        if (s == null) return false;
        String k = SearchNorm.norm(s);
        return k.equals("various artists") || k.equals("various") || k.equals("va") || k.equals("v a")
                || k.equals("هنرمندان مختلف") || k.equals("خوانندگان مختلف") || k.equals("مختلف") || k.equals("compilation");
    }

    /** The main artist of "A feat. B", "A ft B", "A & B", "A, B", "A x B"; used to tell a compilation from one artist's album. */
    static String primary(String artist) {
        if (artist == null) return "";
        String a = artist.toLowerCase(Locale.ROOT);
        a = a.replaceAll("\\s*[(\\[]\\s*(feat|ft|featuring|with)\\b.*$", "");
        a = a.split("\\s+(feat\\.?|ft\\.?|featuring|with|x|vs\\.?)\\s+|\\s*[&,;/،]\\s*", 2)[0];
        return SearchNorm.norm(a);
    }

    /** Album order: disc, then track (songs without a number go after numbered ones), then title. */
    static final Comparator<PlayerService.Track> ALBUM_ORDER = (a, b) -> {
        int r = Integer.compare(a.disc, b.disc);
        if (r != 0) return r;
        int ta = a.track > 0 ? a.track : Integer.MAX_VALUE, tb = b.track > 0 ? b.track : Integer.MAX_VALUE;
        r = Integer.compare(ta, tb);
        if (r != 0) return r;
        return SortKey.TITLE_ORDER.compare(a, b);   // v20.4 Persian alphabet
    };

    /** Artist page: oldest album first (albums without a year last), then album name, then album order. */
    static final Comparator<PlayerService.Track> ARTIST_ORDER = (a, b) -> {
        int ya = a.year > 0 ? a.year : Integer.MAX_VALUE, yb = b.year > 0 ? b.year : Integer.MAX_VALUE;
        int r = Integer.compare(ya, yb);
        if (r != 0) return r;
        r = SortKey.ALBUM_NAME_ORDER.compare(a, b);
        return r != 0 ? r : ALBUM_ORDER.compare(a, b);
    };

    static final Comparator<PlayerService.Track> TITLE_ORDER = (a, b) -> SortKey.TITLE_ORDER.compare(a, b);

    /** A folder that holds one album plays in album order; a mixed folder (downloads, singles) stays A→Z by title. */
    static boolean oneAlbum(List<PlayerService.Track> l) {
        String k = null;
        for (PlayerService.Track t : l) {
            String a = LibraryLoader.albumKey(t);
            if (k == null) k = a; else if (!k.equals(a)) return false;
        }
        return true;
    }

    static String safe(String s) { return s == null ? "" : s; }

    /**
     * The artist an album is shown under. A tagged album artist wins (the most common one); otherwise one artist's album
     * keeps that artist, and an album whose songs come from several artists, none with more than half of them, is a compilation.
     */
    static String albumArtist(List<PlayerService.Track> tracks, boolean fa) {
        if (tracks == null || tracks.isEmpty()) return "";
        Map<String, Integer> tagged = new LinkedHashMap<>();
        for (PlayerService.Track t : tracks) if (real(t.albumArtist)) tagged.merge(t.albumArtist.trim(), 1, Integer::sum);
        if (!tagged.isEmpty()) {
            String best = top(tagged);
            return isVarious(best) ? variousLabel(fa) : best;
        }
        Map<String, Integer> prim = new LinkedHashMap<>();
        Map<String, String> shown = new HashMap<>();
        for (PlayerService.Track t : tracks) {
            String p = primary(t.artist);
            prim.merge(p, 1, Integer::sum);
            if (!shown.containsKey(p)) shown.put(p, t.artist);
        }
        String best = top(prim);
        if (prim.size() >= 2 && prim.get(best) * 2 <= tracks.size()) return variousLabel(fa);
        // one artist (maybe with guests): show the plain name if a song carries it alone
        for (PlayerService.Track t : tracks) if (primary(t.artist).equals(best) && SearchNorm.norm(t.artist).equals(best)) return t.artist;
        return shown.get(best);
    }

    static boolean isCompilationLabel(String s) { return VARIOUS.equals(s) || variousLabel(true).equals(s); }

    /** The Artists-list group of a song: its album artist when one is tagged (and is not "Various"), else its own artist. */
    static String artistGroup(PlayerService.Track t) {
        if (t == null) return "";
        if (real(t.albumArtist) && !isVarious(t.albumArtist)) return t.albumArtist.trim();
        return t.artist == null ? "" : t.artist;
    }

    /**
     * v20.4: the key an artist is grouped by: "Shajarian" and "shajarian", or «شجریان» typed with Arabic ي, are one artist.
     * The list shows the most common spelling ({@link #group}).
     */
    static String artistKey(PlayerService.Track t) {
        String g = artistGroup(t);
        String k = SearchNorm.norm(g);
        return k.isEmpty() ? g : k;
    }

    /** Most common year of an album, 0 if none. */
    static int albumYear(List<PlayerService.Track> tracks) {
        Map<Integer, Integer> c = new HashMap<>();
        for (PlayerService.Track t : tracks) if (t.year > 0) c.merge(t.year, 1, Integer::sum);
        int best = 0, n = 0;
        for (Map.Entry<Integer, Integer> e : c.entrySet()) if (e.getValue() > n || (e.getValue() == n && e.getKey() < best)) { best = e.getKey(); n = e.getValue(); }
        return best;
    }

    static String albumGenre(List<PlayerService.Track> tracks) {
        Map<String, Integer> c = new LinkedHashMap<>();
        for (PlayerService.Track t : tracks) if (t.genre != null && !t.genre.trim().isEmpty()) c.merge(t.genre.trim(), 1, Integer::sum);
        return c.isEmpty() ? "" : top(c);
    }

    private static <K> K top(Map<K, Integer> m) {
        K best = null; int n = -1;
        for (Map.Entry<K, Integer> e : m.entrySet()) if (e.getValue() > n) { best = e.getKey(); n = e.getValue(); }
        return best;
    }

    /** The three grouped lists of a scan. */
    static final class Lib {
        final List<MainActivity.Album> albums = new ArrayList<>(), artists = new ArrayList<>(), folders = new ArrayList<>();
    }

    /**
     * Groups a scanned song list (any order). Album songs are in disc → track order, artist songs by year → album → track,
     * a one-album folder in album order, a mixed folder by title. Lists are sorted by name.
     */
    static Lib group(List<PlayerService.Track> list, boolean fa) {
        Map<String, MainActivity.Album> al = new LinkedHashMap<>(), ar = new LinkedHashMap<>(), fo = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> spell = new HashMap<>();   // v20.4: artist key -> spellings seen
        for (PlayerService.Track t : list) {
            String k = LibraryLoader.albumKey(t);
            MainActivity.Album a = al.get(k);
            if (a == null) { a = new MainActivity.Album(); a.key = k; a.name = t.album; a.artist = t.artist; al.put(k, a); }
            a.tracks.add(t);
            String rk = artistKey(t);
            MainActivity.Album r = ar.get(rk);
            if (r == null) { r = new MainActivity.Album(); r.key = rk; r.name = artistGroup(t); ar.put(rk, r); spell.put(rk, new LinkedHashMap<>()); }
            r.tracks.add(t);
            spell.get(rk).merge(artistGroup(t), 1, Integer::sum);
            String f = t.folder == null ? "Unknown folder" : t.folder;
            MainActivity.Album d = fo.get(f);
            if (d == null) { d = new MainActivity.Album(); d.key = "dir:" + f; d.name = f.substring(f.lastIndexOf('/') + 1); d.artist = f; fo.put(f, d); }
            d.tracks.add(t);
        }
        Lib out = new Lib();
        for (MainActivity.Album a : al.values()) {
            java.util.Collections.sort(a.tracks, ALBUM_ORDER);
            a.artist = albumArtist(a.tracks, fa);
            a.year = albumYear(a.tracks);
            a.genre = albumGenre(a.tracks);
            a.art = LibraryLoader.groupArt(a.tracks);
            out.albums.add(a);
        }
        for (MainActivity.Album r : ar.values()) {
            r.name = top(spell.get(r.key));   // the most common spelling (first seen wins a tie)
            java.util.Collections.sort(r.tracks, ARTIST_ORDER);
            r.art = LibraryLoader.groupArt(r.tracks);
            out.artists.add(r);
        }
        for (MainActivity.Album d : fo.values()) {
            java.util.Collections.sort(d.tracks, oneAlbum(d.tracks) ? ALBUM_ORDER : TITLE_ORDER);
            d.art = LibraryLoader.groupArt(d.tracks);
            out.folders.add(d);
        }
        Comparator<MainActivity.Album> byName = SortKey.GROUP_ORDER;   // v20.4 Persian alphabet
        java.util.Collections.sort(out.albums, byName);
        java.util.Collections.sort(out.artists, byName);
        java.util.Collections.sort(out.folders, byName);
        return out;
    }
}
