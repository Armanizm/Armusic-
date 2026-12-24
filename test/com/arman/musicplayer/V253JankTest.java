package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v25.3: stutter guard steps effects down. */
public class V253JankTest {
    @Test public void slowFrames() {
        assertFalse(JankGuard.isSlow(16_000_000L, 60f));
        assertTrue(JankGuard.isSlow(40_000_000L, 60f));
        assertFalse(JankGuard.isSlow(20_000_000L, 120f));   // v26.0: 120 Hz frames are judged by the 60 Hz rule
        assertFalse(JankGuard.isSlow(30_000_000L, 0f));
    }

    @Test public void steps() {
        assertEquals(-1, JankGuard.nextCap(Feel.LIVELY, 10, 90));
        assertEquals(Feel.SUBTLE, JankGuard.nextCap(Feel.LIVELY, 31, 90));
        assertEquals(-1, JankGuard.nextCap(Feel.LIVELY, 30, 90));
        assertEquals(-1, JankGuard.nextCap(Feel.SUBTLE, 90, 90));   // v26.0: never switches effects fully off
        assertEquals(-1, JankGuard.nextCap(Feel.OFF, 90, 90));
        assertEquals(-1, JankGuard.nextCap(Feel.LIVELY, 0, 0));
    }

    @Test public void capDefaultsLively() { assertEquals(Feel.LIVELY, JankGuard.cap()); }
}
