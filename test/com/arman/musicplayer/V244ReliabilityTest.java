package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v24.4: load guard and freeze watchdog decisions. */
public class V244ReliabilityTest {
    @Test public void loadLimits() {
        assertEquals(PlayerService.LOAD_LOCAL_MS, PlayerService.loadLimitMs(false, "content://media/external/audio/media/5"));
        assertEquals(PlayerService.LOAD_ONLINE_MS, PlayerService.loadLimitMs(false, "https://x.org/a.mp3"));
        assertEquals(PlayerService.LOAD_ONLINE_MS, PlayerService.loadLimitMs(true, "http://radio/stream"));
        assertEquals(PlayerService.LOAD_LOCAL_MS, PlayerService.loadLimitMs(false, null));
    }

    @Test public void stuckActions() {
        assertEquals(2, PlayerService.loadStuckAction(false, 0, true));   // local: skip
        assertEquals(2, PlayerService.loadStuckAction(false, 0, false));
        assertEquals(0, PlayerService.loadStuckAction(true, 0, false));   // offline: wait for the network
        assertEquals(1, PlayerService.loadStuckAction(true, 0, true));
        assertEquals(1, PlayerService.loadStuckAction(true, 1, true));
        assertEquals(2, PlayerService.loadStuckAction(true, 2, true));    // gave it two more tries
    }

    @Test public void freezeDetection() {
        assertFalse(MainWatchdog.frozen(10_000, 9_000, false));
        assertTrue(MainWatchdog.frozen(15_000, 9_000, false));
        assertFalse(MainWatchdog.frozen(15_000, 9_000, true));   // once per freeze
        assertFalse(MainWatchdog.frozen(15_000, 0, false));
    }
}
