package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** v17.0 page / overlay transitions: durations per level, easing, slide distance and RTL direction. */
public class MotionTest {

    @Test public void offIsInstantSubtleAndLivelyInRange() {
        assertEquals(0, Feel.pageEnterMs(Feel.OFF));
        assertEquals(0, Feel.pageExitMs(Feel.OFF));
        assertTrue(Feel.pageEnterMs(Feel.SUBTLE) >= 200 && Feel.pageEnterMs(Feel.SUBTLE) <= 250);
        assertTrue(Feel.pageExitMs(Feel.SUBTLE) >= 200 && Feel.pageExitMs(Feel.SUBTLE) <= 250);
        assertTrue(Feel.pageEnterMs(Feel.LIVELY) > Feel.pageEnterMs(Feel.SUBTLE));
        assertTrue(Feel.pageExitMs(Feel.LIVELY) > Feel.pageExitMs(Feel.SUBTLE));
        // the phone's "Remove animations" means Off, so instant
        assertEquals(0, Feel.pageEnterMs(Feel.effective(Feel.LIVELY, 0f)));
    }

    @Test public void overshootOnlyLivelyEnter() {
        assertEquals(0f, Feel.pageOvershoot(Feel.OFF, true), 0f);
        assertEquals(0f, Feel.pageOvershoot(Feel.SUBTLE, true), 0f);
        assertEquals(0f, Feel.pageOvershoot(Feel.SUBTLE, false), 0f);
        assertEquals(0f, Feel.pageOvershoot(Feel.LIVELY, false), 0f);
        float os = Feel.pageOvershoot(Feel.LIVELY, true);
        assertTrue(os > 0f && os <= 1.5f);   // gentle
    }

    @Test public void slideDistanceQuarterCappedAt96dp() {
        assertEquals(75, Feel.slideDistance(300, 1f));       // quarter of a narrow width
        assertEquals(288, Feel.slideDistance(1440, 3f));     // 96 dp at xxhdpi
        assertEquals(288, Feel.slideDistance(2400, 3f));     // landscape: still the cap
        assertEquals(288, Feel.slideDistance(0, 3f));        // not laid out yet: the cap
        assertEquals(96, Feel.slideDistance(-1, 0f));
    }

    @Test public void directionFollowsLayoutOrPersian() {
        assertFalse(Feel.rtl(false, false));
        assertTrue(Feel.rtl(true, false));
        assertTrue(Feel.rtl(false, true));
        assertEquals(1, Feel.endSign(false));
        assertEquals(-1, Feel.endSign(true));
    }

    @Test public void forwardEntersFromEndBackExitsToward() {
        // English: end = right (+); Persian: end = left (-)
        assertEquals(100f, Feel.sideX(100, false, true, 1f), 0.001f);
        assertEquals(-100f, Feel.sideX(100, true, true, 1f), 0.001f);
        // the page below steps toward the start side, a third as far
        assertEquals(-100f / 3f, Feel.sideX(100, false, false, Feel.UNDER), 0.001f);
        assertEquals(100f / 3f, Feel.sideX(100, true, false, Feel.UNDER), 0.001f);
    }

    @Test public void alphaCurvesStartAndEndClean() {
        for (boolean cross : new boolean[]{false, true}) {
            assertEquals(0f, Feel.alphaIn(0f, cross), 0f);
            assertEquals(1f, Feel.alphaIn(1f, cross), 0f);
            assertEquals(1f, Feel.alphaOut(0f, cross), 0f);
            assertEquals(0f, Feel.alphaOut(1f, cross), 0f);
            assertEquals(1f, Feel.alphaIn(5f, cross), 0f);     // clamped
            assertEquals(0f, Feel.alphaOut(-1f, cross) - 1f, 0f);
        }
        assertEquals(0f, Feel.alphaIn(0.3f, true), 0f);        // cross: waits for the old page to fade
        assertEquals(0f, Feel.alphaOut(0.4f, true), 0f);       // cross: old page gone by 40 %
        float prev = -1f;
        for (int i = 0; i <= 20; i++) { float a = Feel.alphaIn(i / 20f, false); assertTrue(a >= prev); prev = a; }
    }
}
