package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

/** v23.5: the service tick slows to once a second only when nothing needs the fast one. */
public class TickDelayTest {
    @Test public void delays() {
        assertEquals(1000, PlayerService.tickDelay(false, false, false, false));
        assertEquals(100, PlayerService.tickDelay(true, false, false, false));
        assertEquals(100, PlayerService.tickDelay(false, true, false, false));
        assertEquals(100, PlayerService.tickDelay(false, false, true, false));
        assertEquals(100, PlayerService.tickDelay(false, false, false, true));
    }
}
