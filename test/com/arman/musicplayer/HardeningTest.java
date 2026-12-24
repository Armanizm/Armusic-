package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** v19.0 hardening: report scrubbing, background-crash marker, EQ bypass note, accessibility seek steps. */
public class HardeningTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void pathsAndLinksAreScrubbed() {
        String in = "W PlayerService: FileNotFoundException /storage/emulated/0/Music/Googoosh/Do Panjereh.mp3: open failed: ENOENT\n"
                + "W Rg.tags: java.io.IOException /sdcard/Download/My Mix (live).flac (No such file)\n"
                + "W art: content://media/external/audio/media/1234?x=1 failed\n"
                + "W net: https://radio.example.ir/stream.mp3?token=abc timed out\n"
                + "W cast: file:///storage/emulated/0/Podcasts/ep 1.mp3\n"
                + "  at com.arman.musicplayer.Rg.read(Rg.java:210)";
        String out = ProblemReport.scrubLinks(in);
        assertFalse(out, out.contains("Googoosh"));
        assertFalse(out, out.contains("Do Panjereh"));
        assertFalse(out, out.contains("My Mix"));
        assertFalse(out, out.contains("media/1234"));
        assertFalse(out, out.contains("radio.example.ir"));
        assertFalse(out, out.contains("token=abc"));
        assertFalse(out, out.contains("ep 1"));
        assertTrue(out, out.contains("FileNotFoundException <path>: open failed: ENOENT"));
        assertTrue(out, out.contains("IOException <path> (No such file)"));
        assertTrue(out, out.contains("<content-uri> failed"));
        assertTrue(out, out.contains("<url> timed out"));
        assertTrue(out, out.contains("<file-uri>"));
        assertTrue(out, out.contains("at com.arman.musicplayer.Rg.read(Rg.java:210)"));   // stack frames untouched
    }

    @Test public void libraryNamesAreScrubbedAsWholeWords() {
        List<PlayerService.Track> lib = new ArrayList<>();
        PlayerService.Track t = new PlayerService.Track("Bahar Bahar", "Sima Bina", "content://m/1", false);
        t.artist = "Sima Bina"; t.album = "Avaz-e Mahalli"; t.folder = "/storage/emulated/0/Music/Folk Songs";
        lib.add(t);
        PlayerService.Track u = new PlayerService.Track("Play", "", "content://m/2", false);   // a common word: kept
        lib.add(u);
        Map<String, String> names = ProblemReport.namesOf(lib);
        String out = ProblemReport.scrubNames("I Couldn't play Bahar Bahar by Sima Bina from Avaz-e Mahalli in Folk Songs. Play failed. Bahar Bahars", names);
        assertTrue(out, out.contains("play <song> by <artist> from <album> in <folder>."));
        assertTrue(out, out.contains("Play failed"));
        assertTrue(out, out.contains("Bahar Bahars"));   // not a whole-word match
        assertEquals("", ProblemReport.scrubNames(null, names));
        assertEquals("abc", ProblemReport.scrubNames("abc", new HashMap<>()));
    }

    @Test public void reportScrubsTracesAndLogButKeepsTheDescription() {
        List<CrashStore.Crash> cs = new ArrayList<>();
        cs.add(new CrashStore.Crash(1_700_000_000_000L, "armusic-io-1",
                "java.io.FileNotFoundException: /storage/emulated/0/Music/Secret Album/01.mp3: open failed"));
        Map<String, String> names = new HashMap<>();
        names.put("Secret Album", ProblemReport.P_ALBUM);
        String r = ProblemReport.build("19.0 (149)", "Xiaomi POCO", "15 (API 35)", "Persian", "Secret Album stopped",
                cs, "W x: https://api.example.com/a?b=c", java.util.TimeZone.getTimeZone("UTC"), names);
        assertTrue(r, r.contains("Secret Album stopped"));                       // the user's own words, as written
        assertTrue(r, r.contains("FileNotFoundException: <path>: open failed"));
        assertTrue(r, r.contains("W x: <url>"));
        assertFalse(r, r.contains("api.example.com"));
        assertTrue(ProblemReport.previewText(r, "cap").equals(r) || r.length() > ProblemReport.INLINE_MAX);
    }

    @Test public void longReportPreviewShowsCaptionAndFile() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 800; i++) b.append("line ").append(i).append('\n');
        String r = b.toString();
        String p = ProblemReport.previewText(r, "the caption");
        assertTrue(p.contains("the caption"));
        assertTrue(p.endsWith(r));
    }

    @Test public void backgroundCrashMarksTheNextLaunch() throws Exception {
        File d = tmp.newFolder("crashes");
        CrashStore.record(d, 1000, "armusic-io-2", "boom", false);
        assertFalse(CrashStore.pending(d));
        CrashStore.markBackground(d, 1000);
        assertTrue(CrashStore.pending(d));
        assertTrue(CrashStore.pendingBackground(d));
        assertEquals(1, CrashStore.list(d).size());
    }

    @Test public void closingCrashMarkerIsNotReplacedByABackgroundOne() throws Exception {
        File d = tmp.newFolder("crashes2");
        CrashStore.record(d, 2000, "main", "fatal", true);
        CrashStore.markBackground(d, 2001);
        assertTrue(CrashStore.pending(d));
        assertFalse(CrashStore.pendingBackground(d));
        CrashStore.clearPending(d);
        assertFalse(CrashStore.pendingBackground(d));
    }

    @Test public void eqBypassNote() {
        assertTrue(EqProcessor.noteDue(true, androidx.media3.common.C.ENCODING_PCM_24BIT));
        assertTrue(EqProcessor.noteDue(true, androidx.media3.common.C.ENCODING_PCM_32BIT));
        assertFalse(EqProcessor.noteDue(false, androidx.media3.common.C.ENCODING_PCM_24BIT));
        assertFalse(EqProcessor.noteDue(true, 0));
    }

    @Test public void accessibilitySeekSteps() {
        assertEquals(0.55f, A11y.step(0.5f, true), 1e-6);
        assertEquals(0.45f, A11y.step(0.5f, false), 1e-6);
        assertEquals(1f, A11y.step(0.98f, true), 1e-6);
        assertEquals(0f, A11y.step(0.01f, false), 1e-6);
    }
}
