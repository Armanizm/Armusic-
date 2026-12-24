package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v24.5: the pure parts of the 3D look. */
public class V245DepthTest {
    @Test public void leanTowardFinger() {
        float[] c = Depth.lean(50, 50, 100, 100, 10f);
        assertEquals(0f, c[0], 1e-4); assertEquals(0f, c[1], 1e-4);
        float[] tr = Depth.lean(100, 0, 100, 100, 10f);   // top-right corner
        assertEquals(-10f, tr[0], 1e-4); assertEquals(-10f, tr[1], 1e-4);
        float[] out = Depth.lean(500, 500, 100, 100, 6f); // clamped
        assertEquals(6f, out[0], 1e-4); assertEquals(-6f, out[1], 1e-4);
        assertArrayEquals(new float[]{0f, 0f}, Depth.lean(1, 1, 0, 0, 10f), 0f);
    }

    @Test public void levels() {
        assertEquals(0f, Depth.maxLean(Feel.OFF), 0f);
        assertTrue(Depth.maxLean(Feel.LIVELY) > Depth.maxLean(Feel.SUBTLE));
    }

    @Test public void tiltIsBoundedAndCalmAtReadingAngle() {
        float[] calm = Depth.tiltFromGravity(0f, 6.5f, 9f);
        assertEquals(0f, calm[0], 1e-4); assertEquals(0f, calm[1], 1e-4);
        float[] far = Depth.tiltFromGravity(50f, -50f, 9f);
        assertTrue(Math.abs(far[0]) <= 9f && Math.abs(far[1]) <= 9f);
        assertEquals(5f, Depth.smoothStep(0f, 10f, 0.5f), 1e-4);
    }

    @Test public void monogram() {
        assertEquals("B", Depth.monoLetter("bichareh ensan"));
        assertEquals("خ", Depth.monoLetter("  «خیالت»"));
        assertEquals("♪", Depth.monoLetter("   "));
        assertEquals("♪", Depth.monoLetter(null));
        assertArrayEquals(Depth.monoColors("Radio Navahang"), Depth.monoColors("Radio Navahang"));
    }
}
