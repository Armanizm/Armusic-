package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** v18.8: crash file rotation (last 3, pending marker) and the plain-text problem report. */
public class ProblemReportTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void keepsOnlyNewestThree() throws Exception {
        File d = new File(tmp.getRoot(), "crashes");
        for (int i = 1; i <= 5; i++) CrashStore.record(d, 1000L * i, "t" + i, "trace " + i, false);
        List<CrashStore.Crash> l = CrashStore.list(d);
        assertEquals(3, l.size());
        assertEquals(5000L, l.get(0).time);
        assertEquals("t5", l.get(0).thread);
        assertEquals("trace 5", l.get(0).trace);
        assertEquals(3000L, l.get(2).time);
        assertEquals(3, CrashStore.files(d).size());
    }

    @Test public void sameMillisecondDoesNotOverwrite() {
        File d = new File(tmp.getRoot(), "c");
        CrashStore.record(d, 42, "a", "one", false);
        CrashStore.record(d, 42, "b", "two", false);
        List<CrashStore.Crash> l = CrashStore.list(d);
        assertEquals(2, l.size());
        assertEquals("two", l.get(0).trace);
    }

    @Test public void fatalCrashLeavesPendingMarker() {
        File d = new File(tmp.getRoot(), "p");
        CrashStore.record(d, 1, "bg", "x", false);
        assertFalse(CrashStore.pending(d));
        CrashStore.record(d, 2, "main", "y", true);
        assertTrue(CrashStore.pending(d));
        CrashStore.clearPending(d);
        assertFalse(CrashStore.pending(d));
        assertEquals("the marker is not counted as a crash", 2, CrashStore.list(d).size());
    }

    @Test public void longTraceIsCut() {
        File d = new File(tmp.getRoot(), "l");
        StringBuilder b = new StringBuilder();
        while (b.length() < CrashStore.MAX_TRACE + 500) b.append("at x.y.z(Foo.java:1)\n");
        CrashStore.record(d, 7, "main", b.toString(), true);
        assertTrue(CrashStore.list(d).get(0).trace.length() <= CrashStore.MAX_TRACE + 20);
    }

    @Test public void reportHasEverything() {
        List<CrashStore.Crash> c = new ArrayList<>();
        c.add(new CrashStore.Crash(0L, "main", "java.lang.IllegalStateException: boom\n\tat A.b(A.java:3)"));
        String r = ProblemReport.build("18.8 (147)", "Samsung SM-A515F", "14 (API 34)", "Persian", "  پخش قطع شد  ",
                c, "2026-12-09 10:00:00  W  net", java.util.TimeZone.getTimeZone("UTC"));
        assertTrue(r.contains("App: Armusic 18.8 (147)"));
        assertTrue(r.contains("Phone: Samsung SM-A515F"));
        assertTrue(r.contains("Android: 14 (API 34)"));
        assertTrue(r.contains("Language: Persian"));
        assertTrue(r.contains("What happened:\nپخش قطع شد\n"));
        assertTrue(r.contains("Crashes saved: 1"));
        assertTrue(r.contains("1970-01-01 00:00:00 +0000"));
        assertTrue(r.contains("IllegalStateException: boom"));
        assertTrue(r.contains("W  net"));
    }

    @Test public void emptyPartsAreNamed() {
        String r = ProblemReport.build(null, "", "x", "English", " ", null, null, null);
        assertTrue(r.contains("App: Armusic ?"));
        assertTrue(r.contains("(no description)"));
        assertTrue(r.contains("Crashes saved: 0"));
        assertTrue(r.contains("(empty)"));
    }

    @Test public void logIsCappedAt200Lines() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 250; i++) b.append("line ").append(i).append('\n');
        String l = ProblemReport.lastLines(b.toString(), ProblemReport.MAX_LOG_LINES);
        assertTrue(l.startsWith("line 0\n"));
        assertTrue(l.contains("line 199\n"));
        assertFalse(l.contains("line 200\n"));
        assertTrue(l.endsWith("(50 older lines left out)"));
    }

    @Test public void longReportGoesAsFile() {
        assertTrue(ProblemReport.inline("short"));
        StringBuilder b = new StringBuilder();
        while (b.length() <= ProblemReport.INLINE_MAX) b.append("x");
        assertFalse(ProblemReport.inline(b.toString()));
        String cap = ProblemReport.caption("18.8", "Pixel 8", "");
        assertTrue(cap.contains("(no description)") && cap.contains("attached file") && cap.length() < 4000);
    }
}
