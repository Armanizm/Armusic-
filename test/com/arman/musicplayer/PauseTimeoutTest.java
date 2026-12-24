package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v18.1: on pause PlayerService leaves the foreground (notification kept) and stops after 10 paused minutes. */
public class PauseTimeoutTest {
    static final long T0 = 1_000_000L, TEN = PlayerService.IDLE_STOP_MS;

    @Test public void foregroundOnlyWhilePlayingOrInAHandOver() {
        assertFalse("plain pause detaches", PlayerService.keepForeground(false, false, false, false, false));
        assertTrue(PlayerService.keepForeground(true, false, false, false, false));
        assertTrue("loading a song", PlayerService.keepForeground(false, true, false, false, false));
        assertTrue("smooth pause / crossfade still running", PlayerService.keepForeground(false, false, true, false, false));
        assertTrue("paused by a call, resumes by itself", PlayerService.keepForeground(false, false, false, true, false));
        assertTrue("Focus break paused the music", PlayerService.keepForeground(false, false, false, false, true));
    }

    @Test public void stopsOnlyAfterTenPausedMinutes() {
        assertEquals(10 * 60_000L, TEN);
        assertFalse(PlayerService.idleStopDue(T0, T0 + TEN - 1, false, false, false));
        assertTrue(PlayerService.idleStopDue(T0, T0 + TEN, false, false, false));
        assertTrue(PlayerService.idleStopDue(T0, T0 + TEN * 3, false, false, false));
        assertFalse("not idle at all", PlayerService.idleStopDue(0, T0 + TEN * 3, false, false, false));
    }

    @Test public void neverStopsWhilePlayingOrInSleepTimerOrFocusFlows() {
        long late = T0 + TEN * 2;
        assertFalse("foreground / playing again", PlayerService.idleStopDue(T0, late, true, false, false));
        assertFalse("sleep timer set", PlayerService.idleStopDue(T0, late, false, true, false));
        assertFalse("Focus (Pomodoro) running", PlayerService.idleStopDue(T0, late, false, false, true));
    }
}
