package com.arman.musicplayer;

import static org.junit.Assert.*;
import org.junit.Test;

public class TouchTargetTest {
    @Test public void minIs48() { assertEquals(48, Ui.TOUCH_MIN); }

    @Test public void smallIconGrowsEvenlyTo48() {
        int[] r = Ui.touchRect(100, 100, 124, 124, 48, 1000, 1000);   // 24 x 24 icon
        assertArrayEquals(new int[]{88, 88, 136, 136}, r);
    }

    @Test public void oddGrowthKeepsFullSize() {
        int[] r = Ui.touchRect(10, 10, 41, 40, 48, 1000, 1000);   // 31 x 30
        assertEquals(48, r[2] - r[0]);
        assertEquals(48, r[3] - r[1]);
    }

    @Test public void bigViewUnchanged() {
        assertArrayEquals(new int[]{0, 0, 200, 60}, Ui.touchRect(0, 0, 200, 60, 48, 500, 500));
    }

    @Test public void clampedToContainer() {
        int[] r = Ui.touchRect(0, 4, 32, 36, 48, 300, 40);   // chip at the edge of a 40-high strip
        assertArrayEquals(new int[]{0, 0, 40, 40}, r);
    }

    @Test public void onlyShortSideGrows() {
        int[] r = Ui.touchRect(0, 100, 120, 132, 48, 500, 500);   // wide 32-high chip
        assertArrayEquals(new int[]{0, 92, 120, 140}, r);
    }

    @Test public void logLineHasNoMessage() {
        assertEquals("X:1: IllegalStateException", L.line("X:1", new IllegalStateException("secret /path/song.mp3")));
        assertEquals("?: null", L.line(null, null));
    }
}
