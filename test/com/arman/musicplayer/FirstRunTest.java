package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** v20.0 first-run guide rules and the auto-rescan debounce. */
public class FirstRunTest {
    @Test public void shownOnceOnFreshInstallOnly() {
        assertEquals(0, FirstRun.startStep(false, false, -1));   // fresh install
        assertEquals(-1, FirstRun.startStep(true, false, -1));   // already seen or skipped
        assertEquals(-1, FirstRun.startStep(false, true, -1));   // an update of an existing install
        assertEquals(1, FirstRun.startStep(true, false, 1));     // reopened after the language switch inside it
        assertEquals(-1, FirstRun.startStep(true, false, 7));
    }

    @Test public void voiceAndSystemFoldersStartUnticked() {
        assertTrue(FirstRun.suggestHidden("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202312"));
        assertTrue(FirstRun.suggestHidden("/storage/emulated/0/MIUI/sound_recorder/call_rec"));
        assertTrue(FirstRun.suggestHidden("/storage/emulated/0/Recordings"));
        assertTrue(FirstRun.suggestHidden("/storage/emulated/0/Notifications"));
        assertFalse(FirstRun.suggestHidden("/storage/emulated/0/Music/Ebi"));
        assertFalse(FirstRun.suggestHidden("/storage/emulated/0/Download/Telegram/Telegram Audio"));
        assertFalse(FirstRun.suggestHidden(null));
    }

    @Test public void simpleKeepsOnlyRadioOfTheOptionalSections() {
        Map<String, Boolean> s = FirstRun.preset(true), f = FirstRun.preset(false);
        assertEquals(Sections.KEYS.length, s.size());
        for (String k : Sections.KEYS) {
            assertEquals(Sections.RADIO.equals(k), s.get(k));
            assertTrue(f.get(k));
        }
        Map<String, Object> prefs = new HashMap<>();
        assertFalse(FirstRun.looksSimple(prefs));                      // defaults = everything on
        for (Map.Entry<String, Boolean> e : s.entrySet()) prefs.put(Sections.pref(e.getKey()), e.getValue());
        assertTrue(FirstRun.looksSimple(prefs));
    }

    @Test public void folderChoicesIncludeHiddenOnes() {
        MainActivity.Album a = new MainActivity.Album(); a.artist = "/m/A";
        List<String> c = FirstRun.folderChoices(Arrays.asList(a), new LinkedHashSet<>(Arrays.asList("/m/Hidden", "/m/A")));
        assertEquals(Arrays.asList("/m/A", "/m/Hidden"), c);
    }

    @Test public void stepLabelBothLanguages() {
        Tr.on = false;
        assertEquals("Step 2 of 3", FirstRun.stepLabel(1));
        Tr.on = true;
        try { assertEquals("مرحله‌ی ۲ از ۳", FirstRun.stepLabel(1)); } finally { Tr.on = false; }
    }

    @Test public void rescanIsDebounced() {
        LibraryWatch.Gate g = new LibraryWatch.Gate();
        assertEquals(1000 + LibraryWatch.Gate.DELAY, g.dueAt(1000));        // first change: just the quiet delay
        g.ran(20000);
        assertEquals(20000 + LibraryWatch.Gate.MIN_GAP, g.dueAt(20500));   // a change right after a scan waits for the gap
        assertEquals(60000 + LibraryWatch.Gate.DELAY, g.dueAt(60000));      // later changes wait only for the quiet delay
    }

    @Test public void signatureIgnoresOrderButSeesChanges() {
        long a = LibraryWatch.Gate.sig(LibraryWatch.Gate.sig(0, 1, 100), 2, 200);
        long b = LibraryWatch.Gate.sig(LibraryWatch.Gate.sig(0, 2, 200), 1, 100);
        assertEquals(a, b);
        assertNotEquals(a, LibraryWatch.Gate.sig(LibraryWatch.Gate.sig(0, 1, 100), 2, 201));   // a tag edit
        assertNotEquals(a, LibraryWatch.Gate.sig(0, 1, 100));                                   // a removed song
    }
}
