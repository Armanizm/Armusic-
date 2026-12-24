package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v24.8: cube turn direction follows reading direction. */
public class V248CubeTest {
    @Test public void forwardComesFromTheRightInEnglish() {
        float[] s = Depth.cubeStart(true, false, Feel.LIVELY);
        assertTrue(s[0] < 0); assertTrue(s[1] > 0); assertEquals(1f, s[2], 0f);
    }

    @Test public void persianMirrors() {
        float[] en = Depth.cubeStart(true, false, Feel.SUBTLE), fa = Depth.cubeStart(true, true, Feel.SUBTLE);
        assertEquals(-en[0], fa[0], 1e-4); assertEquals(-en[1], fa[1], 1e-4);
        float[] back = Depth.cubeStart(false, false, Feel.SUBTLE);
        assertEquals(fa[0], back[0], 1e-4);
    }

    @Test public void offDoesNothing() {
        float[] s = Depth.cubeStart(true, true, Feel.OFF);
        assertEquals(0f, s[0], 0f); assertEquals(0f, s[1], 0f);
        assertTrue(Math.abs(Depth.cubeStart(true, false, Feel.LIVELY)[0]) > Math.abs(Depth.cubeStart(true, false, Feel.SUBTLE)[0]));
    }
}
