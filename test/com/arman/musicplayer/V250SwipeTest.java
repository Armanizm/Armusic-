package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v25.0: swiping between Online segments. */
public class V250SwipeTest {
    private static final boolean[] ALL = {true, true, true, true};

    @Test public void leftSwipeGoesForwardInEnglish() {
        assertEquals(1, OnlineSwipe.target(ALL, 0, -200f, false));
        assertEquals(0, OnlineSwipe.target(ALL, 1, 200f, false));
        assertEquals(-1, OnlineSwipe.target(ALL, 3, -200f, false));
        assertEquals(-1, OnlineSwipe.target(ALL, 0, 200f, false));
    }

    @Test public void persianIsMirrored() {
        assertEquals(1, OnlineSwipe.target(ALL, 0, 200f, true));
        assertEquals(-1, OnlineSwipe.target(ALL, 0, -200f, true));
    }

    @Test public void skipsHiddenSegments() {
        boolean[] v = {true, false, false, true};
        assertEquals(3, OnlineSwipe.target(v, 0, -150f, false));
        assertEquals(0, OnlineSwipe.target(v, 3, 150f, false));
        assertEquals(-1, OnlineSwipe.target(v, 0, 0f, false));
    }

    @Test public void swipeNeedsAClearSidewaysMove() {
        assertTrue(OnlineSwipe.isSwipe(60f, 10f, 16f));
        assertFalse(OnlineSwipe.isSwipe(20f, 2f, 16f));
        assertFalse(OnlineSwipe.isSwipe(60f, 40f, 16f));
    }

    @Test public void commitByDistanceOrFlick() {
        assertTrue(OnlineSwipe.commits(-300f, 0f, 400f, 2.75f));   // ~109 dp of 400
        assertFalse(OnlineSwipe.commits(-100f, 0f, 400f, 2.75f));
        assertTrue(OnlineSwipe.commits(-100f, -900f, 400f, 2.75f));
        assertFalse(OnlineSwipe.commits(-100f, 900f, 400f, 2.75f));   // flick the other way
    }

    @Test public void leanIsCapped() {
        assertEquals(22f, Math.abs(OnlineSwipe.followAngle(-5000f, 1000f, Feel.LIVELY)), 1e-4);
        assertEquals(12f, Math.abs(OnlineSwipe.followAngle(5000f, 1000f, Feel.SUBTLE)), 1e-4);
        assertTrue(OnlineSwipe.followAngle(-100f, 1000f, Feel.LIVELY) > 0f);
    }
}
