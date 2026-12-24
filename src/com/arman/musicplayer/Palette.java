package com.arman.musicplayer;

/**
 * v17.4: pure colour maths for theme palettes (no Android calls, so the JVM tests can check every theme).
 * Contrast follows WCAG 2.x: body text >= 4.5:1, secondary text and icons >= 3:1.
 */
final class Palette {
    private Palette() { }

    static final double BODY = 4.5, SECONDARY = 3.0;

    /** A light page colour (dark text goes on it). */
    static boolean isLight(int bg) { return Feel.luminance(bg | 0xFF000000) > 0.4; }

    /** Lowest contrast of fg against every background. */
    static double minContrast(int fg, int... bgs) {
        double m = Double.MAX_VALUE;
        for (int b : bgs) m = Math.min(m, Feel.contrast(fg | 0xFF000000, b | 0xFF000000));
        return m;
    }

    /**
     * fg nudged toward black or white (whichever gets there in fewer small steps; on a tie the side away from the
     * first background) until it reaches {@code min} against every background. A colour that already passes is
     * returned unchanged (alpha kept); if neither side gets there the better of pure black / white is used.
     */
    static int ensure(int fg, double min, int... bgs) {
        if (bgs.length == 0 || minContrast(fg, bgs) >= min) return fg;
        int base = fg | 0xFF000000;
        int first = isLight(bgs[0]) ? 0xFF000000 : 0xFFFFFFFF, second = first == 0xFF000000 ? 0xFFFFFFFF : 0xFF000000;
        for (int step = 1; step <= 20; step++) {
            for (int target : new int[]{first, second}) {
                int out = Feel.blend(target, step * 255 / 20, base);
                if (minContrast(out, bgs) >= min) return (out & 0x00FFFFFF) | (fg & 0xFF000000);
            }
        }
        int best = minContrast(0xFF000000, bgs) >= minContrast(0xFFFFFFFF, bgs) ? 0xFF000000 : 0xFFFFFFFF;
        return (best & 0x00FFFFFF) | (fg & 0xFF000000);
    }

    /** Smallest alpha (at least {@code from}) at which fg over bg reaches {@code min}; 255 if none does. */
    static int alphaFor(int fg, int bg, int from, double min) {
        for (int a = from; a < 255; a++)
            if (Feel.contrast(Feel.blend(fg | 0xFF000000, a, bg | 0xFF000000), bg | 0xFF000000) >= min) return a;
        return 255;
    }
}
