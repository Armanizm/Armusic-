package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Test;

/** v17.9: classes split out of MainActivity / V15 keep the same behaviour as the delegates callers use. */
public class ExtractedClassesTest {
    @After public void restoreDefaultTheme() { MainActivity.applyTheme(0, null); }

    private static int indexOf(String name) {
        for (int i = 0; i < MainActivity.THEMES.length; i++) if (name.equals(MainActivity.THEMES[i][0])) return i;
        return -1;
    }

    @Test public void themeTableIsShared() {
        assertSame(ThemeController.THEMES, MainActivity.THEMES);
        assertEquals(10, MainActivity.THEMES.length);
        assertEquals(9, MainActivity.WALLPAPER);
    }

    @Test public void applyThemeSetsColoursThroughDelegate() {
        int light = indexOf("Light");
        assertTrue(light >= 0);
        MainActivity.applyTheme(light, null);
        assertTrue(MainActivity.LIGHT);
        assertEquals((int) MainActivity.THEMES[light][3], MainActivity.BG);
        assertEquals(0xFFC62A30, MainActivity.DANGER);
        assertFalse(MainActivity.EMBER);

        ThemeController.applyTheme(indexOf("Coral Ember"), null);
        assertTrue(MainActivity.EMBER);
        assertFalse(MainActivity.LIGHT);

        MainActivity.applyTheme(99, null);   // out of range falls back to the default theme
        assertEquals((int) MainActivity.THEMES[0][3], MainActivity.BG);
        assertEquals((int) MainActivity.THEMES[0][1], MainActivity.ACCENT);
        assertEquals(0xFFFF5A5F, MainActivity.DANGER);
    }

    @Test public void lookPrefsClamp() {
        assertEquals(0f, LookPrefs.clamp(-1f), 0f);
        assertEquals(1f, LookPrefs.clamp(2f), 0f);
        assertEquals(0.25f, LookPrefs.clamp(0.25f), 0f);
    }
}
