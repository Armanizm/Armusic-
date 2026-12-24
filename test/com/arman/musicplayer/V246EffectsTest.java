package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v24.6: spark paths of the like burst. */
public class V246EffectsTest {
    @Test public void sparksStartAtCenterAndFlyOut() {
        float[] s0 = Depth.sparkAt(0, 8, 0f, 100f);
        assertEquals(0f, s0[0], 1e-3); assertEquals(0f, s0[1], 1e-3);
        float[] up = Depth.sparkAt(0, 8, 1f, 100f);          // first spark goes up
        assertTrue(up[1] < 0);
        float[] right = Depth.sparkAt(2, 8, 0.5f, 100f);     // a quarter turn later: to the right
        assertTrue(right[0] > 0);
    }

    @Test public void sparksFallAtTheEnd() {
        float[] side = Depth.sparkAt(2, 8, 1f, 100f);
        assertTrue("gravity pulls it down", side[1] > 0);
        assertNotNull(Depth.sparkAt(0, 0, 0.5f, 10f));       // n = 0 is safe
    }
}
