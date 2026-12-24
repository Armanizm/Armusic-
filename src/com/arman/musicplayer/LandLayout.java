package com.arman.musicplayer;

/**
 * v16.8: landscape / tablet sizing rules. Pure arithmetic (no Android calls), so the JVM tests cover it;
 * {@link Rotation} applies the results to views.
 */
final class LandLayout {
    private LandLayout() { }

    /** Settings › Interface › Screen rotation ("ui" prefs, int). 0 = Auto (follow the phone), 1 = Portrait only. */
    static final String PREF = "rotation";
    static final int AUTO = 0, PORTRAIT_ONLY = 1;

    // ActivityInfo.SCREEN_ORIENTATION_* values (compile-time constants, copied so this class stays Android-free)
    static final int OR_UNSPECIFIED = -1, OR_PORTRAIT = 1;

    /** Requested orientation for the activity. Drive mode always follows the phone's auto-rotate. */
    static int orientationFor(int pref, boolean driveOpen) {
        if (driveOpen) return OR_UNSPECIFIED;
        return pref == PORTRAIT_ONLY ? OR_PORTRAIT : OR_UNSPECIFIED;
    }

    /** Short landscape screen (phones turned sideways): header, mini player and bar get compact. */
    static boolean compactHeight(boolean landscape, int screenHeightDp) {
        return landscape && screenHeightDp > 0 && screenHeightDp < 500;
    }

    /** Now Playing splits into cover (left) + controls (right) when the window is wider than tall and wide enough. */
    static boolean npTwoPane(boolean landscape, int screenWidthDp, int screenHeightDp) {
        return landscape && screenWidthDp >= 480 && screenWidthDp > screenHeightDp;
    }

    /**
     * Columns for a stretching grid: as many cells of at least minCellDp as fit, with spacingDp between them,
     * never fewer than minCols (2 keeps every phone in portrait exactly as before) or more than maxCols.
     */
    static int gridColumns(int widthDp, int minCellDp, int spacingDp, int minCols, int maxCols) {
        if (widthDp <= 0 || minCellDp <= 0) return minCols;
        int n = (widthDp + Math.max(0, spacingDp)) / (minCellDp + Math.max(0, spacingDp));
        return Math.max(minCols, Math.min(maxCols, n));
    }

    /** Album grid: cells of at least 150 dp, 12 dp apart, 2..6 columns. */
    static int albumColumns(int widthDp) { return gridColumns(widthDp, 150, 12, 2, 6); }

    /**
     * Width for dialogs and bottom sheets. -1 = leave as before (narrow screens, i.e. every phone in portrait);
     * otherwise at most maxDp, centred, with marginDp kept free on each side.
     */
    static int sheetWidthDp(int screenWidthDp, int maxDp, int marginDp) {
        if (screenWidthDp < 600) return -1;
        return Math.max(280, Math.min(maxDp, screenWidthDp - 2 * marginDp));
    }

    static int sheetWidthDp(int screenWidthDp) { return sheetWidthDp(screenWidthDp, 560, 16); }

    /**
     * Side of the square cover in the two-pane Now Playing: as tall as the pane allows, but never more than
     * maxFrac of the width, so the controls keep the larger half.
     */
    static int coverSide(int availW, int availH, float maxFrac) {
        if (availW <= 0 || availH <= 0) return 0;
        return Math.max(0, Math.min(availH, (int) (availW * maxFrac)));
    }

    /** Height of a big fixed-height drawing (e.g. Breathe circle) on a short screen: at most maxDp, leaving reserveDp. */
    static int fitHeightDp(int maxDp, int screenHeightDp, int reserveDp, int minDp) {
        if (screenHeightDp <= 0) return maxDp;
        return Math.max(minDp, Math.min(maxDp, screenHeightDp - reserveDp));
    }
}
