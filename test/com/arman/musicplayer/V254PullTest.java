package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v25.4: Now Playing tips back as you pull it down. */
public class V254PullTest {
    @Test public void tilt() {
        assertEquals(0f, Depth.pullTilt(0, 1000, Feel.LIVELY), 0.001f);
        assertEquals(7f, Depth.pullTilt(250, 1000, Feel.LIVELY), 0.001f);
        assertEquals(14f, Depth.pullTilt(900, 1000, Feel.LIVELY), 0.001f);
        assertEquals(7f, Depth.pullTilt(900, 1000, Feel.SUBTLE), 0.001f);
        assertEquals(0f, Depth.pullTilt(500, 1000, Feel.OFF), 0.001f);
    }

    @Test public void scale() {
        assertEquals(1f, Depth.pullScale(-5, 1000, Feel.LIVELY), 0.001f);
        assertEquals(0.92f, Depth.pullScale(800, 1000, Feel.LIVELY), 0.001f);
        assertEquals(0.96f, Depth.pullScale(800, 1000, Feel.SUBTLE), 0.001f);
        assertEquals(1f, Depth.pullScale(800, 0, Feel.LIVELY), 0.001f);
    }
}
