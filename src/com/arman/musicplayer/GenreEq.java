package com.arman.musicplayer;

import java.util.Locale;

/**
 * v25.7: a light EQ curve picked from the song's genre tag, added on top of the user's own bands while it plays.
 * Off by default (Equalizer › Match the genre). Nothing is saved: the user's bands come back when it's off or
 * the song has no known genre.
 */
final class GenreEq {
    private GenreEq() {}

    static final double[] HZ = {60, 250, 1000, 4000, 12000};

    /** dB at 60 Hz, 250 Hz, 1 kHz, 4 kHz, 12 kHz for a genre, or null when the genre isn't known. Pure. */
    static double[] curve(String genre) {
        if (genre == null) return null;
        String g = genre.toLowerCase(Locale.ROOT);
        if (g.contains("metal")) return new double[]{3, 1, -1, 2, 3};
        if (g.contains("hip") || g.contains("rap") || g.contains("trap")) return new double[]{4, 2, -1, 1, 1};
        if (g.contains("electro") || g.contains("dance") || g.contains("house") || g.contains("techno") || g.contains("edm")) return new double[]{4, 1, 0, 1, 3};
        if (g.contains("rock")) return new double[]{3, 1, -1, 2, 2};
        if (g.contains("classical") || g.contains("orchestra") || g.contains("کلاسیک")) return new double[]{0, 0, 0, 1, 2};
        if (g.contains("jazz") || g.contains("blues") || g.contains("soul")) return new double[]{2, 1, 0, 1, 2};
        if (g.contains("acoustic") || g.contains("folk") || g.contains("country") || g.contains("سنتی") || g.contains("traditional")) return new double[]{1, 1, 1, 2, 1};
        if (g.contains("pop") || g.contains("پاپ")) return new double[]{1, 1, 0, 1, 2};
        if (g.contains("speech") || g.contains("spoken") || g.contains("podcast") || g.contains("audiobook")) return new double[]{-3, 0, 2, 2, -1};
        return null;
    }

    /** dB of [c] at [hz], interpolated on a log scale. Pure. */
    static double at(double[] c, double hz) {
        if (hz <= HZ[0]) return c[0];
        for (int i = 1; i < HZ.length; i++) if (hz <= HZ[i]) {
            double t = (Math.log(hz) - Math.log(HZ[i - 1])) / (Math.log(HZ[i]) - Math.log(HZ[i - 1]));
            return c[i - 1] + (c[i] - c[i - 1]) * t;
        }
        return c[c.length - 1];
    }

    /** Band level (millibels) = the user's own + the curve, kept inside the EQ's range. Pure. */
    static short level(int own, double[] c, double hz, int min, int max) {
        int v = own + (int) Math.round(at(c, hz) * 100);
        return (short) Math.max(min, Math.min(max, v));
    }
}
