package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.List;
import org.junit.Test;

/** v20.3: the Settings redesign as a plan: page order, groups, where moved items landed, language search words. */
public class SettingsLayoutTest {

    @Test public void pagesInTheApprovedOrder() {
        assertArrayEquals(new String[]{"Playback", "Sound", "Appearance", "Library", "Online", "Backup & help", "Advanced"}, SettingsLayout.PAGES);
        assertEquals(SettingsLayout.PAGES.length, SettingsLayout.PAGE_SUBS.length);
        assertEquals(SettingsLayout.PAGES.length, SettingsLayout.SECTIONS.length);
        assertEquals(SettingsLayout.PAGES.length, SetUi.ICONS.length);
    }

    @Test public void everyItemOnceAndNoLanguageCard() {
        List<String> ids = SettingsLayout.allIds();
        assertEquals("an id is listed twice", ids.size(), new HashSet<>(ids).size());
        assertFalse(ids.contains("lang"));
        assertFalse(ids.contains("coverTint"));      // merged into coverColors
        assertFalse(ids.contains("artColors"));
        assertTrue(ids.contains("coverColors"));
    }

    @Test public void itemsSitWhereThePlanPutThem() {
        assertEquals(SettingsLayout.PLAY, SettingsLayout.pageOf("resume"));
        assertEquals(SettingsLayout.PLAY, SettingsLayout.pageOf("floatPlayer"));
        assertEquals(SettingsLayout.SOUND, SettingsLayout.pageOf("eq10"));         // was under Player
        assertEquals(SettingsLayout.SOUND, SettingsLayout.pageOf("rgMode"));
        assertEquals(SettingsLayout.SOUND, SettingsLayout.pageOf("normVol"));
        assertEquals(SettingsLayout.LOOK, SettingsLayout.pageOf("font"));
        assertEquals(SettingsLayout.LIBRARY, SettingsLayout.pageOf("hiddenDirs"));
        assertEquals(SettingsLayout.ONLINE, SettingsLayout.pageOf("offlineCache"));
        assertEquals(SettingsLayout.HELP, SettingsLayout.pageOf("setupGuide"));    // was inside Show / hide sections
        assertEquals(SettingsLayout.HELP, SettingsLayout.pageOf("reportProblem"));
        for (String adv : new String[]{"resumeLong", "preamp", "glassClear", "lyrBlur", "visCycle", "bgVis", "navReset", "splash",
                "wallpaper", "clearFavs", "audd", "floatMic", "backupKeys", "errorReport", "phoneTools"})
            assertEquals(adv, SettingsLayout.ADVANCED, SettingsLayout.pageOf(adv));
        assertEquals(-1, SettingsLayout.pageOf("nothing"));
    }

    @Test public void groupsPerPage() {
        // first card of each page and its first item, as approved
        assertEquals("Playback", SettingsLayout.SECTIONS[SettingsLayout.PLAY][0][0]);
        assertEquals("resume", SettingsLayout.SECTIONS[SettingsLayout.PLAY][0][1]);
        assertEquals("eq10", SettingsLayout.SECTIONS[SettingsLayout.SOUND][0][1]);
        assertEquals("Colour & font", SettingsLayout.SECTIONS[SettingsLayout.LOOK][0][0]);
        assertEquals("theme", SettingsLayout.SECTIONS[SettingsLayout.LOOK][0][1]);
        assertEquals(4, SettingsLayout.SECTIONS[SettingsLayout.PLAY].length);
        assertEquals(5, SettingsLayout.SECTIONS[SettingsLayout.LOOK].length);
        assertEquals(3, SettingsLayout.SECTIONS[SettingsLayout.HELP].length);
        int play = 0;
        for (String[] s : SettingsLayout.SECTIONS[SettingsLayout.PLAY]) play += s.length - 1;
        assertEquals(12, play);
    }

    @Test public void languageWordsFindTheToggle() {
        for (String q : new String[]{"language", "Lang", "زبان", "زبا", "فارسی", "english", "EN | فا"})
            assertTrue(q, SettingsLayout.isLanguageQuery(q));
        for (String q : new String[]{"", "x", "crossfade", "تم", "volume"})
            assertFalse(q, SettingsLayout.isLanguageQuery(q));
    }
}
