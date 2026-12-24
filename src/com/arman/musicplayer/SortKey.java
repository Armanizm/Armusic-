package com.arman.musicplayer;

import java.util.Comparator;

/**
 * v20.4 Persian alphabetical order, pure (no Android).
 * <p>
 * {@code compareToIgnoreCase} sorts by code point, so پ چ ژ ک گ ی (U+067E…U+06CC) landed after و and «یار» went to the
 * end. A sort key is built from {@link SearchNorm#norm} (Arabic ي/ك folded, marks and ZWNJ dropped, digits unified) and each
 * letter is mapped to its rank in the Persian alphabet:
 * ء ا ب پ ت ث ج چ ح خ د ذ ر ز ژ س ش ص ض ط ظ ع غ ف ق ک گ ل م ن و ه ی.
 * Order of scripts: space, digits, Persian letters, Latin letters, everything else (a Persian-first app).
 * Keys are cached on the Track / Album (built once per scan, off the main thread).
 */
final class SortKey {
    private SortKey() { }

    static final String FA = "\u0621\u0627\u0628\u067E\u062A\u062B\u062C\u0686\u062D\u062E\u062F\u0630\u0631\u0632\u0698\u0633\u0634\u0635\u0636\u0637\u0638\u0639\u063A\u0641\u0642\u06A9\u06AF\u0644\u0645\u0646\u0648\u0647\u06CC";

    /** The sort key of a name; never null. Equal keys mean "same name for sorting" (then the raw text breaks the tie). */
    static String of(String s) {
        String n = SearchNorm.norm(s);
        StringBuilder b = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) b.append(rank(n.charAt(i)));
        return b.toString();
    }

    static char rank(char c) {
        if (c == ' ') return '\u0001';
        if (c >= '0' && c <= '9') return (char) (0x0010 + (c - '0'));
        int fa = FA.indexOf(c);
        if (fa >= 0) return (char) (0x0100 + fa);
        if (c >= 'a' && c <= 'z') return (char) (0x0200 + (c - 'a'));
        return (char) Math.min(0xFFFF, 0x0300 + c);
    }

    static int compare(String a, String b) {
        int r = of(a).compareTo(of(b));
        return r != 0 ? r : AlbumModel.safe(a).compareTo(AlbumModel.safe(b));
    }

    // ---------- cached keys ----------
    static final int TITLE = 0, ARTIST = 1, ALBUM = 2;

    /** Cached key of a song field (title / artist / album). */
    static String track(PlayerService.Track t, int field) {
        String[] k = t.sk;
        if (k == null) { k = new String[]{of(t.title), of(t.artist), of(t.album)}; t.sk = k; }
        return k[field];
    }

    static String group(MainActivity.Album a) {
        String k = a.sk;
        if (k == null || a.skOf != a.name) { k = of(a.name); a.skOf = a.name; a.sk = k; }   // a renamed playlist gets a new key
        return k;
    }

    /** Fills every cache a search or sort needs (call on a background thread after a scan). */
    static void warm(Iterable<PlayerService.Track> songs) {
        for (PlayerService.Track t : songs) { track(t, TITLE); SearchNorm.fields(t); }
    }

    static Comparator<PlayerService.Track> byTrack(final int field) {
        return (a, b) -> {
            int r = track(a, field).compareTo(track(b, field));
            if (r != 0) return r;
            String x = field == TITLE ? a.title : field == ARTIST ? a.artist : a.album;
            String y = field == TITLE ? b.title : field == ARTIST ? b.artist : b.album;
            return AlbumModel.safe(x).compareTo(AlbumModel.safe(y));
        };
    }

    static final Comparator<PlayerService.Track> TITLE_ORDER = byTrack(TITLE);
    static final Comparator<PlayerService.Track> ALBUM_NAME_ORDER = byTrack(ALBUM);
    static final Comparator<PlayerService.Track> ARTIST_NAME_ORDER = byTrack(ARTIST);

    static final Comparator<MainActivity.Album> GROUP_ORDER = (x, y) -> {
        int r = group(x).compareTo(group(y));
        return r != 0 ? r : AlbumModel.safe(x.name).compareTo(AlbumModel.safe(y.name));
    };
}
