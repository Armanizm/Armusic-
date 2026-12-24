package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** v25.6: App health page logic. */
public class V256HealthTest {
    @Test public void verdict() {
        assertEquals(AppHealth.GOOD, AppHealth.verdict(0, 0));
        assertEquals(AppHealth.WATCH, AppHealth.verdict(1, 0));
        assertEquals(AppHealth.WATCH, AppHealth.verdict(0, 2));
        assertEquals(AppHealth.ATTENTION, AppHealth.verdict(2, 0));
        assertEquals(AppHealth.ATTENTION, AppHealth.verdict(0, 3));
    }

    @Test public void countsOnlyThisWeek() {
        long now = 10_000_000_000L;
        List<CrashStore.Crash> l = new ArrayList<>();
        l.add(new CrashStore.Crash(now - 1000, "main", "x"));
        l.add(new CrashStore.Crash(now - 2000, "main (freeze)", "y"));
        l.add(new CrashStore.Crash(now - AppHealth.WEEK_MS - 1, "main", "old"));
        int[] c = AppHealth.countWeek(l, now);
        assertEquals(1, c[0]); assertEquals(1, c[1]);
        assertArrayEquals(new int[]{0, 0}, AppHealth.countWeek(null, now));
    }

    @Test public void reasons() {
        assertEquals("Off (your choice)", AppHealth.effectsReason(Feel.OFF, Depth.SAVE, Feel.LIVELY));
        assertTrue(AppHealth.effectsReason(Feel.LIVELY, Depth.SAVE, Feel.LIVELY).startsWith("Paused"));
        assertTrue(AppHealth.effectsReason(Feel.LIVELY, Depth.OK, Feel.SUBTLE).startsWith("Softer for"));
        assertEquals("Softer: battery is low", AppHealth.effectsReason(Feel.LIVELY, Depth.LOW, Feel.LIVELY));
        assertEquals("Subtle, running normally", AppHealth.effectsReason(Feel.SUBTLE, Depth.LOW, Feel.LIVELY));
    }

    @Test public void persian() {
        for (String k : new String[]{"App health", "Everything looks good", "Reload covers", "Lively, running normally"})
            assertTrue(k, Tr.fa().containsKey(k));
    }
}
