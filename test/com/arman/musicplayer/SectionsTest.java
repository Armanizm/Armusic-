package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** v16.7: Settings › Show / hide sections. */
public class SectionsTest {

    @Test public void everythingOnByDefault() {
        Map<String, Object> empty = new HashMap<>();
        for (String k : Sections.KEYS) {
            assertTrue(k, Sections.defaultOn(k));
            assertTrue(k, Sections.on(empty, k));
            assertTrue(k, Sections.on((Map<String, ?>) null, k));
        }
        assertEquals(Sections.KEYS.length, Sections.TITLES.length);
        assertEquals(Sections.KEYS.length, Sections.SUBS.length);
    }

    @Test public void coreAreasCanNeverBeHidden() {
        Map<String, Object> p = new HashMap<>();
        for (String core : new String[]{"library", "nowplaying", "queue", "settings", "lyrics"}) {
            p.put(Sections.pref(core), false);
            assertFalse(Sections.optional(core));
            assertTrue(Sections.on(p, core));
        }
        assertTrue(Sections.on(p, null));
    }

    @Test public void hiddenSwitchIsRead() {
        Map<String, Object> p = new HashMap<>();
        p.put(Sections.pref(Sections.DRIVE), false);
        p.put(Sections.pref(Sections.STATS), true);
        p.put(Sections.pref(Sections.RADIO), "junk");   // wrong type -> default
        assertFalse(Sections.on(p, Sections.DRIVE));
        assertTrue(Sections.on(p, Sections.STATS));
        assertTrue(Sections.on(p, Sections.RADIO));
    }

    @Test public void switchesSurviveBackup() throws Exception {
        Map<String, Object> ui = new HashMap<>();
        ui.put(Sections.pref(Sections.FOCUS), false);
        ui.put(Sections.pref(Sections.ONLINE), false);
        ui.put("theme", 3);
        SettingsBackupTest.MapEditor ed = new SettingsBackupTest.MapEditor();
        BackupIo.restorePrefs(new JSONObject(BackupIo.prefsJson(ui).toString()), ed);
        assertFalse(Sections.on(ed.m, Sections.FOCUS));
        assertFalse(Sections.on(ed.m, Sections.ONLINE));
        assertTrue(Sections.on(ed.m, Sections.RADIO));
    }

    @Test public void onlineModeFallsBackToFirstVisible() {
        assertEquals(2, Sections.onlineMode(new boolean[]{true, true, true, true}, 2));
        assertEquals(1, Sections.onlineMode(new boolean[]{false, true, true, true}, 0));
        assertEquals(3, Sections.onlineMode(new boolean[]{false, false, false, true}, 2));
        assertEquals(-1, Sections.onlineMode(new boolean[]{false, false, false, false}, 0));
        assertEquals(Sections.ONLINE, Sections.ONLINE_MODES[0]);
        assertEquals(Sections.RADIO, Sections.ONLINE_MODES[1]);
        assertEquals(Sections.SPOKEN, Sections.ONLINE_MODES[2]);
        assertEquals(Sections.FOCUS, Sections.ONLINE_MODES[3]);
    }

    @Test public void entryPointMapping() {
        assertEquals(Sections.STATS, Sections.forSmartChip(0));
        assertEquals(Sections.STATS, Sections.forSmartChip(24));
        assertEquals(Sections.TASTE, Sections.forSmartChip(20));
        assertEquals(Sections.TASTE, Sections.forSmartChip(22));
        assertEquals(Sections.DISCOVER, Sections.forSmartChip(6));
        assertEquals(Sections.DISCOVER, Sections.forSmartChip(15));
        for (int lib : new int[]{1, 2, 3, 4, 5, 8, 9, 25, 26}) assertNull("chip " + lib, Sections.forSmartChip(lib));
        assertEquals(Sections.IDENTIFY, Sections.forFeedCard(6));
        assertEquals(Sections.RADIO, Sections.forFeedCard(3));
        assertEquals(Sections.TASTE, Sections.forFeedCard(5));
        assertEquals(Sections.IDENTIFY, Sections.forTrackItem(24));
        assertEquals(Sections.DISCOVER, Sections.forTrackItem(20));
        assertEquals(Sections.DISCOVER, Sections.forTrackItem(22));
        for (int main : MenuSplit.MAIN) assertNull(Sections.forTrackItem(main));
        for (int ctx : MenuSplit.CONTEXT) assertNull(Sections.forTrackItem(ctx));
        assertEquals(Sections.FOCUS, Sections.forShortcut("focus"));
        assertEquals(Sections.SPOKEN, Sections.forShortcut("podcasts"));
        assertNull(Sections.forShortcut("identify_now"));   // quick tile keeps working
        assertNull(Sections.forShortcut("favorites"));
        assertNull(Sections.forShortcut("shuffle"));
    }
}
