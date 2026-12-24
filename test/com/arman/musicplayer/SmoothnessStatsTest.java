package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.After;
import org.junit.Test;

/** v27.7: App health's smoothness by place and cover counters. */
public class SmoothnessStatsTest {
    @After public void clean() { CoverStats.reset(); }

    @Test public void worstPlaceFirstAndSmallSamplesIgnored() {
        FrameStats f = new FrameStats();
        for (int i = 0; i < 200; i++) f.add("Library", i % 10 == 0);        // 10%
        for (int i = 0; i < 200; i++) f.add("Now playing", i % 4 == 0);     // 25%
        for (int i = 0; i < 50; i++) f.add("Settings", true);               // too few to judge
        for (int i = 0; i < 300; i++) f.add("Queue", false);                // smooth: not listed
        List<String[]> w = f.worst(3);
        assertEquals(2, w.size());
        assertEquals("Now playing", w.get(0)[0]);
        assertEquals("25%", w.get(0)[1]);
        assertEquals("Library", w.get(1)[0]);
        assertEquals(750, f.frames);
        f.add(null, false);
        assertEquals(751, f.frames);
        f.reset();
        assertEquals(0, f.frames);
        assertTrue(f.worst(3).isEmpty());
    }

    @Test public void pctRules() {
        assertEquals(-1, FrameStats.pct(0, 0));
        assertEquals(33, FrameStats.pct(1, 3));
        assertEquals(-1, CoverStats.instantPct(0, 0));
        assertEquals(75, CoverStats.instantPct(4, 3));
        assertEquals(100, CoverStats.instantPct(2, 5));
        assertEquals(0, CoverStats.avgLate(500, 0));
        assertEquals(250, CoverStats.avgLate(500, 2));
    }

    @Test public void coverCounters() {
        CoverStats.reset();
        CoverStats.late(100); CoverStats.late(900); CoverStats.late(-5);
        assertEquals(3, CoverStats.late.get());
        assertEquals(1, CoverStats.slow.get());
        assertEquals(900, CoverStats.worstMs.get());
        assertEquals(1000, CoverStats.lateMsTotal.get());
        CoverStats.keptOnRebind(); CoverStats.stale();
        assertEquals(1, CoverStats.kept.get());
        assertEquals(1, CoverStats.stale.get());
    }
}
