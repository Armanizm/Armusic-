package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v24.7: cover flow and 3D page turn math. */
public class V247Depth3DTest {
    @Test public void middleCardFacesYou() {
        float[] m = Depth.flowAt(0f, Feel.LIVELY);
        assertEquals(0f, m[0], 1e-4); assertEquals(1f, m[1], 1e-4);
    }

    @Test public void sideCardsTurnAndShrink() {
        float[] r = Depth.flowAt(1f, Feel.LIVELY), l = Depth.flowAt(-1f, Feel.LIVELY);
        assertEquals(-r[0], l[0], 1e-4);
        assertTrue(r[1] < 1f);
        float[] far = Depth.flowAt(9f, Feel.SUBTLE);
        assertEquals(Depth.flowAt(1f, Feel.SUBTLE)[0], far[0], 1e-4);   // clamped
        assertArrayEquals(new float[]{0f, 1f}, Depth.flowAt(0.7f, Feel.OFF), 0f);
    }

    @Test public void pageTurn() {
        assertArrayEquals(new float[]{0f, 1f}, Depth.pageTurn(0f, Feel.LIVELY), 1e-4f);
        assertTrue(Depth.pageTurn(1f, Feel.LIVELY)[0] > Depth.pageTurn(1f, Feel.SUBTLE)[0]);
        assertArrayEquals(new float[]{0f, 1f}, Depth.pageTurn(1f, Feel.OFF), 0f);
    }

    @Test public void baseDefaults() {
        assertArrayEquals(new float[]{0f, 1f}, Depth.base(null), 0f);
    }
}
