package com.arman.musicplayer;

/** v17.2: one visual scale for corners and list artwork (dp). Rounder, Gramophone-like. */
final class Ui {
    private Ui() {}
    /** Small badges and tags. */
    static final float SMALL = 8f;
    /** List art, grid art, chips, inputs, row highlights, tiles. */
    static final float MEDIUM = 14f;
    /** Cards, sheets, dialogs, toasts, big covers. */
    static final float LARGE = 24f;
    /** Buttons, segments, bars: fully rounded (GradientDrawable clamps to half the short side). */
    static final float PILL = 999f;
    /** Art size in every song / album / artist list row. */
    static final int ROW_ART = 52;
    /** Vertical padding of every song list row, so rows share one height. */
    static final int ROW_PAD_V = 8;   // v17.3: 7 -> 8, on the 4 dp grid
    /** Corner of grid art. */
    static final float GRID_ART = MEDIUM;

    // ---- v17.3: type scale (sp, so the phone's font size setting still applies) ----
    /** Badges, tiny meta. */
    static final float TEXT_CAPTION = 11f;
    /** Secondary lines: artist / album / duration, hints, chips. */
    static final float TEXT_SMALL = 12.5f;
    /** Normal body text, pills, section labels. */
    static final float TEXT_BODY = 14f;
    /** List row titles, setting titles, inputs, dialog buttons. */
    static final float TEXT_LEAD = 15f;
    /** Card and section headings, big tiles. */
    static final float TEXT_SUBTITLE = 17f;
    /** Page and sheet titles, Now Playing song title, Drive mode times. */
    static final float TEXT_TITLE = 21f;
    /** Hero titles (artist, greeting, settings page). Bigger hero numbers (clock, timer, big header) keep their own size. */
    static final float TEXT_DISPLAY = 26f;
    /** All steps, smallest first. */
    static final float[] TEXT_STEPS = {TEXT_CAPTION, TEXT_SMALL, TEXT_BODY, TEXT_LEAD, TEXT_SUBTITLE, TEXT_TITLE, TEXT_DISPLAY};

    // ---- weights (Fonts maps them to Vazirmatn Regular / Medium / Bold, or the phone's sans-serif) ----
    static final int W_REGULAR = 400;
    static final int W_MEDIUM = 500;
    static final int W_BOLD = 700;

    // ---- spacing grid (dp), 4 dp steps ----
    static final int XS = 4;
    static final int S = 8;
    static final int M = 12;
    static final int L = 16;
    static final int XL = 24;

    // ---- icon sizes (dp); play/pause buttons may be larger ----
    static final int ICON_S = 18;
    static final int ICON_M = 24;
    static final int ICON_L = 32;

    // ---- v17.6: touch targets ----
    /** Minimum touch area (dp) of anything tappable. Smaller icons/chips keep their look; the hit area grows invisibly. */
    static final int TOUCH_MIN = 48;

    /**
     * Hit rectangle [l, t, r, b] grown evenly around a view's own rectangle so each side is at least {@code min},
     * then kept inside its container (0..cw, 0..ch). Sizes already at or above {@code min} are left as they are.
     */
    static int[] touchRect(int l, int t, int r, int b, int min, int cw, int ch) {
        int w = r - l, h = b - t;
        int ex = Math.max(0, min - w), ey = Math.max(0, min - h);
        int nl = l - ex / 2, nr = r + (ex - ex / 2), nt = t - ey / 2, nb = b + (ey - ey / 2);
        return new int[]{Math.max(0, nl), Math.max(0, nt), Math.min(cw, nr), Math.min(ch, nb)};
    }

    /** Nearest step of the type scale (ties go to the larger step, so nothing shrinks on a tie). */
    static float textStep(float sp) {
        float best = TEXT_STEPS[0];
        for (float s : TEXT_STEPS) if (Math.abs(s - sp) <= Math.abs(best - sp)) best = s;
        return best;
    }

    /** Nearest multiple of 4 dp (ties round up); 0 stays 0, anything positive is at least 4. */
    static int grid(int dp) {
        if (dp <= 0) return 0;
        int g = Math.round(dp / 4f) * 4;
        return Math.max(g, 4);
    }

    /** Radius that makes a square of this size a circle (artists, round icon buttons). */
    static float circle(float sizeDp) { return sizeDp / 2f; }
}
