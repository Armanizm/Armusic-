package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** v17.1 empty and loading states: tints on all 9 themes, skeleton numbers per Animations level, Library state choice, Persian strings. */
public class EmptyKitTest {

    @Test public void iconTintKeepsAccentAtReducedAlpha() {
        assertEquals(0x8CFF4F6D, EmptyKit.iconTint(0xFFFF4F6D));
        assertEquals(0x8C123456, EmptyKit.iconTint(0x00123456));
    }

    /** The tinted icon and the skeleton bars both show on every theme's page colour, Light included. */
    @Test public void visibleOnAllThemes() {
        assertEquals(10, MainActivity.THEMES.length);
        for (Object[] t : MainActivity.THEMES) {
            int accent = (int) t[1], bg = (int) t[3] | 0xFF000000, txt = (int) t[6];
            boolean light = Palette.isLight(bg);
            int icon = EmptyKit.iconTint(accent, bg);
            double ci = Feel.contrast(Feel.blend(icon | 0xFF000000, icon >>> 24, bg), bg);
            assertTrue(t[0] + " icon contrast " + ci, ci >= 3.0);   // v17.4: was 1.7 (Purple Haze 1.76)
            int bar = EmptyKit.barColor(txt, light);
            double cb = Feel.contrast(Feel.blend(bar | 0xFF000000, bar >>> 24, bg), bg);
            assertTrue(t[0] + " bar contrast " + cb, cb >= 1.1 && cb <= 2.0);
        }
    }

    @Test public void skeletonRowsAndWidths() {
        assertEquals(3, EmptyKit.clampRows(0));
        assertEquals(4, EmptyKit.clampRows(EmptyKit.ROWS_DEFAULT));
        assertEquals(5, EmptyKit.clampRows(99));
        for (int i = 0; i < 5; i++) {
            assertTrue(EmptyKit.titleFrac(i) > 0.3f && EmptyKit.titleFrac(i) < 1f);
            assertTrue(EmptyKit.subFrac(i) > 0.2f && EmptyKit.subFrac(i) < EmptyKit.titleFrac(i) + 0.3f);
        }
    }

    @Test public void shimmerFollowsAnimationLevel() {
        assertEquals(0, EmptyKit.shimmerMs(Feel.OFF));
        assertEquals(1f, EmptyKit.shimmerLow(Feel.OFF), 0f);
        assertTrue(EmptyKit.shimmerMs(Feel.SUBTLE) > EmptyKit.shimmerMs(Feel.LIVELY));
        assertTrue(EmptyKit.shimmerLow(Feel.SUBTLE) > EmptyKit.shimmerLow(Feel.LIVELY));
        assertTrue(EmptyKit.shimmerLow(Feel.LIVELY) >= 0.3f);
    }

    @Test public void libraryStateChoice() {
        // tab, favsEmpty, playlistsEmpty, localEmpty, hasPerm, query, shownEmpty
        assertEquals(EmptyKit.LIB_NO_FAVS, EmptyKit.libraryState(1, true, false, false, true, false, true));
        assertEquals(EmptyKit.LIB_NO_PLAYLISTS, EmptyKit.libraryState(2, false, true, true, true, false, true));
        assertEquals(EmptyKit.LIB_NO_MUSIC, EmptyKit.libraryState(0, false, false, true, true, false, true));
        assertEquals(EmptyKit.LIB_NO_MUSIC, EmptyKit.libraryState(4, false, false, true, true, true, true));
        assertEquals(EmptyKit.LIB_KEEP, EmptyKit.libraryState(0, false, false, true, false, false, true));
        assertEquals(EmptyKit.LIB_NO_MATCH, EmptyKit.libraryState(0, false, false, false, true, true, true));
        assertEquals(EmptyKit.LIB_NO_MATCH, EmptyKit.libraryState(1, false, false, false, true, true, true));
        assertEquals(EmptyKit.LIB_HIDE, EmptyKit.libraryState(0, false, false, false, true, true, false));
        assertEquals(EmptyKit.LIB_HIDE, EmptyKit.libraryState(3, false, false, false, true, false, true));
        assertEquals(EmptyKit.LIB_HIDE, EmptyKit.libraryState(1, false, false, true, false, false, false));
    }

    @Test public void persianForEveryNewLine() {
        String[] keys = {"Allow access to your audio files to see your music here", "Allow access",
                "No favorites yet. Tap the heart on the player to add songs and stations", "No playlists yet. Use ⋮ → Add to playlist on any song",
                "No music found on this phone yet", "Nothing in your library matches that", "Search online", "No results. Try a different spelling",
                "Queue is empty. Play something!", "Shuffle all", "Rescan music", "Rescanning your music", "No lyrics found for this song.",
                "Search lyrics", "Nothing found. Try other words.", "Loading…"};
        for (String k : keys) assertNotNull(k, Tr.fa().get(k));
    }
}
