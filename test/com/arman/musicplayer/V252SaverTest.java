package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v25.2: effects ease off when the phone needs it. */
public class V252SaverTest {
    @Test public void phoneState() {
        assertEquals(Depth.SAVE, Depth.stateOf(true, false, 80, false));
        assertEquals(Depth.SAVE, Depth.stateOf(false, true, 80, true));
        assertEquals(Depth.LOW, Depth.stateOf(false, false, 15, false));
        assertEquals(Depth.OK, Depth.stateOf(false, false, 15, true));
        assertEquals(Depth.OK, Depth.stateOf(false, false, -1, false));
        assertEquals(Depth.OK, Depth.stateOf(false, false, 21, false));
    }

    @Test public void caps() {
        assertEquals(Feel.OFF, Depth.capFor(Feel.LIVELY, Depth.SAVE));
        assertEquals(Feel.SUBTLE, Depth.capFor(Feel.LIVELY, Depth.LOW));
        assertEquals(Feel.OFF, Depth.capFor(Feel.OFF, Depth.LOW));
        assertEquals(Feel.LIVELY, Depth.capFor(Feel.LIVELY, Depth.OK));
    }
}
