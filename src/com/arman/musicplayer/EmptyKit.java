package com.arman.musicplayer;

/**
 * v17.1 empty and loading states: pure numbers and choices (no Android calls), so the JVM tests can check them.
 * The views themselves are built by {@link PageKit#emptyState} and {@link PageKit#skeleton}.
 */
final class EmptyKit {
    private EmptyKit() { }

    /** Empty-state icon size (dp) and the accent alpha it is tinted with. */
    static final int ICON_DP = 56, ICON_ALPHA = 0x8C;
    /** Rows in the loading skeleton: the default, and the hard limits. */
    static final int ROWS_DEFAULT = 4, ROWS_MIN = 3, ROWS_MAX = 5;

    /** The accent at reduced alpha (keeps its own colour, ignores the accent's alpha). */
    static int iconTint(int accent) { return (accent & 0x00FFFFFF) | (ICON_ALPHA << 24); }

    /** v17.4: the tint on a given page colour, stronger (and if need be lighter / darker) until it reads at 3:1. */
    static int iconTint(int accent, int bg) {
        int c = Palette.ensure(accent | 0xFF000000, Palette.SECONDARY, bg);
        int a = Palette.alphaFor(c, bg, ICON_ALPHA, Palette.SECONDARY);
        return (c & 0x00FFFFFF) | (a << 24);
    }

    /** Skeleton bar colour: the text colour at low alpha, so it reads on light and dark themes alike. */
    // v20.7: dark themes 0x1F -> 0x2E; on Purple Haze / Material You behind the moving glow the bars were invisible,
    // so "Your sound" looked like an empty section while it loaded.
    static int barColor(int text, boolean light) { return (text & 0x00FFFFFF) | ((light ? 0x1A : 0x2E) << 24); }

    static int clampRows(int n) { return Math.max(ROWS_MIN, Math.min(ROWS_MAX, n)); }

    /** Width of row i's title bar as a fraction of the row, varied so the rows don't look stamped. */
    static float titleFrac(int i) {
        float[] f = {0.86f, 0.64f, 0.78f, 0.56f, 0.72f};
        return f[Math.abs(i) % f.length];
    }
    static float subFrac(int i) { return titleFrac(i + 2) * 0.6f; }

    /** One shimmer pulse (ms) at the Animations level; Off means a still skeleton. */
    static long shimmerMs(int level) { return level == Feel.OFF ? 0 : level == Feel.LIVELY ? 650 : 900; }
    /** Lowest alpha the skeleton fades to during a pulse. */
    static float shimmerLow(int level) { return level == Feel.OFF ? 1f : level == Feel.LIVELY ? 0.4f : 0.55f; }

    // ---- which state the Library shows ----
    static final int LIB_HIDE = 0, LIB_KEEP = 1, LIB_NO_FAVS = 2, LIB_NO_PLAYLISTS = 3, LIB_NO_MUSIC = 4, LIB_NO_MATCH = 5;

    /**
     * @param tab 0 Songs, 1 Favorites, 2 Playlists, 3 Albums, 4 Artists, 5 Folders
     * @param shownEmpty the current tab's filtered list is empty
     * The no-permission message is set when the permission answer comes back, so with no access and no songs
     * this keeps whatever is showing ({@link #LIB_KEEP}), as before.
     */
    static int libraryState(int tab, boolean favsEmpty, boolean playlistsEmpty, boolean localEmpty, boolean hasPerm, boolean query, boolean shownEmpty) {
        if (tab == 1 && favsEmpty) return LIB_NO_FAVS;
        if (tab == 2 && playlistsEmpty) return LIB_NO_PLAYLISTS;
        if (tab != 1 && tab != 2 && localEmpty) return hasPerm ? LIB_NO_MUSIC : LIB_KEEP;
        if (query && shownEmpty) return LIB_NO_MATCH;
        return LIB_HIDE;
    }
}
