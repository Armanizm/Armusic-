package com.arman.musicplayer;

/**
 * v16.9 touch feel: pure numbers (no Android calls), so the JVM tests can check them.
 * Settings › Interface › Animations ("ui" prefs, int {@link #PREF_ANIM}): 0 Off, 1 Subtle (default), 2 Lively.
 * Settings › Interface › Haptic feedback ("ui" prefs, boolean {@link #PREF_HAPTIC}, default on).
 * The phone's "Remove animations" (animator duration scale 0) always means Off.
 */
final class Feel {
    private Feel() { }

    static final String PREF_ANIM = "animLevel", PREF_HAPTIC = "haptics";
    static final int OFF = 0, SUBTLE = 1, LIVELY = 2;
    static final int DEFAULT_LEVEL = SUBTLE;

    /** The level actually used: the setting, unless the phone turned animations off. Unknown values are Subtle. */
    static int effective(int pref, float systemAnimatorScale) {
        if (systemAnimatorScale == 0f) return OFF;
        if (pref < OFF || pref > LIVELY) return DEFAULT_LEVEL;
        return pref;
    }

    // ---- press-in (cards, album tiles, large buttons)
    static long pressDownMs(int level) { return level == OFF ? 0 : level == SUBTLE ? 100 : 120; }
    static long pressUpMs(int level) { return level == OFF ? 0 : level == SUBTLE ? 170 : 260; }
    /** Overshoot tension of the spring back; 0 = none (plain deceleration). Lively keeps the old 2.5. */
    static float pressOvershoot(int level) { return level == LIVELY ? 2.5f : 0f; }
    /** Press-in is skipped entirely when animations are off. */
    static boolean pressIn(int level) { return level != OFF; }

    // ---- play / pause icon morph (cross-fade + rotate)
    static long morphMs(int level) { return level == OFF ? 0 : level == SUBTLE ? 180 : 280; }
    /** Degrees the old icon turns away and the new one turns in from. */
    static float morphAngle(int level) { return level == OFF ? 0f : level == SUBTLE ? 45f : 90f; }
    /** How small the icons get mid-morph (1 = no scaling). */
    static float morphMinScale(int level) { return level == LIVELY ? 0.5f : 0.7f; }
    /** The old scale bounce of the whole play button on play/pause is the "Lively" look only. */
    static boolean playBounce(int level) { return level == LIVELY; }

    /**
     * Morph frame at progress t (0..1): {outAlpha, outScale, outAngle, inAlpha, inScale, inAngle}.
     * The old icon fades, shrinks and turns away during the first ~60 %; the new one grows and turns in over the rest.
     */
    static float[] morphFrame(float t, int level) {
        t = Math.max(0f, Math.min(1f, t));
        float min = morphMinScale(level), ang = morphAngle(level);
        float o = Math.min(1f, t / 0.6f);              // 0..1 over the first 60 %
        float i = Math.max(0f, (t - 0.3f) / 0.7f);     // 0..1 over the last 70 % (they overlap = cross-fade)
        return new float[]{
                1f - o, 1f - (1f - min) * o, ang * o,
                i, min + (1f - min) * i, -ang * (1f - i)};
    }

    // ---- heart pop when liked
    static long popMs(int level) { return level == OFF ? 0 : level == SUBTLE ? 200 : 380; }
    /** Subtle: grows to this and settles back (no overshoot). */
    static float popPeak(int level) { return level == SUBTLE ? 1.18f : 1f; }


    // ---- v17.0 page / overlay transitions (Motion)
    /** Enter duration: Subtle 240 ms, Lively a little longer; Off = instant. */
    static long pageEnterMs(int level) { return level == OFF ? 0 : level == SUBTLE ? 240 : 300; }
    /** Exit (back / close) duration: a little shorter than the enter. */
    static long pageExitMs(int level) { return level == OFF ? 0 : level == SUBTLE ? 200 : 240; }
    /** Overshoot tension of the slide: Lively enters only; Subtle and every exit have none. */
    static float pageOvershoot(int level, boolean enter) { return level == LIVELY && enter ? 1.0f : 0f; }
    /** How far a page slides: a quarter of the width, at most 96 dp (px). */
    static int slideDistance(int widthPx, float density) {
        float cap = 96f * (density > 0 ? density : 1f);
        if (widthPx <= 0) return Math.round(cap);
        return Math.round(Math.min(widthPx * 0.25f, cap));
    }
    /** Pages below the moving one move a third as far. */
    static final float UNDER = 1f / 3f;
    /** Reading direction: the view's own layout direction, or the Persian UI (the app root is pinned LTR). */
    static boolean rtl(boolean viewRtl, boolean persianUi) { return viewRtl || persianUi; }
    /** +1 when the "end" side is to the right (LTR), -1 when it is to the left (RTL). */
    static int endSign(boolean rtl) { return rtl ? -1 : 1; }
    /** Signed X offset on the end side (toEnd) or the start side, scaled by frac (1, or UNDER). */
    static float sideX(int distance, boolean rtl, boolean toEnd, float frac) {
        return endSign(rtl) * (toEnd ? 1f : -1f) * distance * frac;
    }
    /** Alpha of an entering view at raw progress t. cross = another page shares the space: fade in after 30 %. */
    static float alphaIn(float t, boolean cross) {
        t = Math.max(0f, Math.min(1f, t));
        if (cross) t = Math.max(0f, (t - 0.3f) / 0.7f);
        return 1f - (1f - t) * (1f - t);   // decelerate
    }
    /** Alpha of a leaving view at raw progress t. cross: gone within the first 40 %. */
    static float alphaOut(float t, boolean cross) {
        t = Math.max(0f, Math.min(1f, t));
        if (cross) t = Math.min(1f, t / 0.4f);
        return 1f - t * t;                   // accelerate
    }

    // ---- ripple colour
    /** WCAG relative luminance of an opaque ARGB colour, 0..1. */
    static double luminance(int c) {
        return 0.2126 * lin((c >> 16) & 0xFF) + 0.7152 * lin((c >> 8) & 0xFF) + 0.0722 * lin(c & 0xFF);
    }
    private static double lin(int v) { double s = v / 255.0; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4); }

    static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** fg at alpha (0..255) over an opaque bg, as an opaque colour. */
    static int blend(int fg, int alpha, int bg) {
        int r = mix((fg >> 16) & 0xFF, (bg >> 16) & 0xFF, alpha), g = mix((fg >> 8) & 0xFF, (bg >> 8) & 0xFF, alpha), b = mix(fg & 0xFF, bg & 0xFF, alpha);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
    private static int mix(int f, int b, int a) { return (f * a + b * (255 - a) + 127) / 255; }

    static final double MIN_PRESSED_CONTRAST = 1.25;

    /**
     * Ripple colour (with alpha) for a press on {@code surface}: the theme accent when it stands out from the surface,
     * otherwise the text colour; the alpha is raised (0x33..0x80) until the pressed area differs clearly from the surface.
     */
    static int rippleColor(int accent, int surface, int text) {
        surface |= 0xFF000000; accent |= 0xFF000000; text |= 0xFF000000;
        int base = contrast(accent, surface) >= 1.6 ? accent : text;
        int alpha = 0x33;
        while (alpha < 0x80 && contrast(blend(base, alpha, surface), surface) < MIN_PRESSED_CONTRAST) alpha += 8;
        return (Math.min(alpha, 0x80) << 24) | (base & 0x00FFFFFF);
    }
}
