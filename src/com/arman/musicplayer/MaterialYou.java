package com.arman.musicplayer;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

/**
 * v17.4: the «رنگ والپیپر» / Wallpaper (Material You) theme. On Android 12+ the phone's dynamic colours
 * (system_accent1/3, system_neutral1/2 tonal palettes, read from the wallpaper) are mapped onto the app's theme
 * roles, following the phone's dark / light mode. Older Android doesn't show the option (and falls back to the
 * default theme if the pref is set anyway). {@link #map} is pure so the JVM tests can check its contrast.
 */
final class MaterialYou {
    private MaterialYou() { }

    /** Theme name, also the THEMES row label and the Tr key. */
    static final String NAME = "Wallpaper (Material You)";
    /** Tone steps of each system palette, in resource order: 0 (white) .. 1000 (black). */
    static final int T0 = 0, T10 = 1, T50 = 2, T100 = 3, T200 = 4, T300 = 5, T400 = 6, T500 = 7, T600 = 8, T700 = 9, T800 = 10, T900 = 11, T1000 = 12;

    static boolean available() { return Build.VERSION.SDK_INT >= 31; }

    /**
     * A THEMES row {name, accent, accent2, bg, card, card2, text, sub, onAccent} from the tonal palettes
     * (13 tones each, T0..T1000). Every text / accent role is then pushed to the app's contrast floors.
     */
    static Object[] map(int[] a1, int[] a3, int[] n1, int[] n2, boolean dark) {
        int bg, card, card2, txt, sub, acc, acc2, on;
        if (dark) {
            bg = n1[T900]; card = n1[T800]; card2 = n2[T700];
            txt = n1[T50]; sub = n2[T200]; acc = a1[T200]; acc2 = a3[T200]; on = a1[T800];
        } else {
            bg = n1[T50]; card = n1[T10]; card2 = n2[T100];
            txt = n1[T900]; sub = n2[T700]; acc = a1[T600]; acc2 = a3[T600]; on = a1[T0];
        }
        bg |= 0xFF000000; card |= 0xFF000000; card2 |= 0xFF000000;
        txt = Palette.ensure(txt | 0xFF000000, Palette.BODY, bg, card, card2);
        sub = Palette.ensure(sub | 0xFF000000, Palette.BODY, bg, card);
        sub = Palette.ensure(sub, Palette.SECONDARY, card2);
        acc = Palette.ensure(acc | 0xFF000000, Palette.SECONDARY, bg, card);
        acc2 = Palette.ensure(acc2 | 0xFF000000, Palette.SECONDARY, bg);
        on = Palette.ensure(on | 0xFF000000, Palette.BODY, acc);
        return new Object[]{NAME, acc, acc2, bg, card, card2, txt, sub, on};
    }

    /** The phone's dark mode (the app follows it for this theme). */
    static boolean phoneDark(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** The current wallpaper palette as a THEMES row, or null below Android 12 / on any failure. */
    static Object[] read(Context c) {
        if (!available() || c == null) return null;
        try {
            return map(tones(c, A1), tones(c, A3), tones(c, N1), tones(c, N2), phoneDark(c));
        } catch (Throwable t) { AppLog.w("material you", t); return null; }
    }

    /** A stamp of a row's colours, so a wallpaper / dark-mode change can be noticed on resume. */
    static int stamp(Object[] row) {
        if (row == null) return 0;
        int h = 17;
        for (int i = 1; i < row.length; i++) h = h * 31 + (int) row[i];
        return h;
    }

    private static int[] tones(Context c, int[] ids) {
        int[] out = new int[ids.length];
        for (int i = 0; i < ids.length; i++) out[i] = c.getColor(ids[i]);
        return out;
    }

    @android.annotation.TargetApi(31)
    private static final int[] A1 = {android.R.color.system_accent1_0, android.R.color.system_accent1_10, android.R.color.system_accent1_50, android.R.color.system_accent1_100,
            android.R.color.system_accent1_200, android.R.color.system_accent1_300, android.R.color.system_accent1_400, android.R.color.system_accent1_500,
            android.R.color.system_accent1_600, android.R.color.system_accent1_700, android.R.color.system_accent1_800, android.R.color.system_accent1_900, android.R.color.system_accent1_1000};
    @android.annotation.TargetApi(31)
    private static final int[] A3 = {android.R.color.system_accent3_0, android.R.color.system_accent3_10, android.R.color.system_accent3_50, android.R.color.system_accent3_100,
            android.R.color.system_accent3_200, android.R.color.system_accent3_300, android.R.color.system_accent3_400, android.R.color.system_accent3_500,
            android.R.color.system_accent3_600, android.R.color.system_accent3_700, android.R.color.system_accent3_800, android.R.color.system_accent3_900, android.R.color.system_accent3_1000};
    @android.annotation.TargetApi(31)
    private static final int[] N1 = {android.R.color.system_neutral1_0, android.R.color.system_neutral1_10, android.R.color.system_neutral1_50, android.R.color.system_neutral1_100,
            android.R.color.system_neutral1_200, android.R.color.system_neutral1_300, android.R.color.system_neutral1_400, android.R.color.system_neutral1_500,
            android.R.color.system_neutral1_600, android.R.color.system_neutral1_700, android.R.color.system_neutral1_800, android.R.color.system_neutral1_900, android.R.color.system_neutral1_1000};
    @android.annotation.TargetApi(31)
    private static final int[] N2 = {android.R.color.system_neutral2_0, android.R.color.system_neutral2_10, android.R.color.system_neutral2_50, android.R.color.system_neutral2_100,
            android.R.color.system_neutral2_200, android.R.color.system_neutral2_300, android.R.color.system_neutral2_400, android.R.color.system_neutral2_500,
            android.R.color.system_neutral2_600, android.R.color.system_neutral2_700, android.R.color.system_neutral2_800, android.R.color.system_neutral2_900, android.R.color.system_neutral2_1000};
}
