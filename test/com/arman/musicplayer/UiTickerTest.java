package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** v27.8: the mini progress bar width never overflows or goes negative. */
public class UiTickerTest {
    @Test public void progressWidth() {
        assertEquals(0, UiTicker.progressWidth(300, 0f));
        assertEquals(150, UiTicker.progressWidth(300, 0.5f));
        assertEquals(300, UiTicker.progressWidth(300, 1f));
        assertEquals("position past the end", 300, UiTicker.progressWidth(300, 1.4f));
        assertEquals(0, UiTicker.progressWidth(300, -0.2f));
        assertEquals(0, UiTicker.progressWidth(300, Float.NaN));
        assertEquals("not laid out yet", 0, UiTicker.progressWidth(0, 0.5f));
    }
}
