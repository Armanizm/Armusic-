package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v24.9: scroll bend stays small and settles. */
public class V249BendTest {
    @Test public void cappedByLevel() {
        float a = 0f;
        for (int i = 0; i < 50; i++) a = Depth.bendAngle(a, 400f, 2f, Feel.LIVELY);
        assertTrue(a <= 7.0001f && a >= -7.0001f);
        float b = 0f;
        for (int i = 0; i < 50; i++) b = Depth.bendAngle(b, 400f, 2f, Feel.SUBTLE);
        assertTrue(Math.abs(b) <= 3.5001f);
        assertTrue(Math.abs(a) > Math.abs(b));
    }

    @Test public void directionFollowsScroll() {
        assertTrue(Depth.bendAngle(0f, 50f, 2f, Feel.LIVELY) < 0f);
        assertTrue(Depth.bendAngle(0f, -50f, 2f, Feel.LIVELY) > 0f);
    }

    @Test public void stillListSettlesAndOffIsFlat() {
        float a = 5f;
        for (int i = 0; i < 30; i++) a = Depth.bendAngle(a, 0f, 2f, Feel.LIVELY);
        assertEquals(0f, a, 0.01f);
        assertEquals(0f, Depth.bendAngle(5f, 300f, 2f, Feel.OFF), 0f);
    }
}
