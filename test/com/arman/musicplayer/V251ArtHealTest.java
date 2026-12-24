package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;

/** v25.1: covers that vanished come back without restarting the app. */
public class V251ArtHealTest {
    @Test public void missingMarksExpire() {
        long t = 1_000_000L;
        assertTrue(ImageLoader.stillMissing("embed:content://x", t, t + 60_000));
        assertFalse(ImageLoader.stillMissing("embed:content://x", t, t + ImageLoader.MISSING_LOCAL_MS + 1));
        assertTrue(ImageLoader.stillMissing("https://a/b.jpg", t, t + 30_000));
        assertFalse(ImageLoader.stillMissing("https://a/b.jpg", t, t + ImageLoader.MISSING_WEB_MS + 1));
        assertFalse("clock went back", ImageLoader.stillMissing("embed:x", t, t - 5));
    }

    @Test public void stuckOnlyWhenAllThreadsHangLong() {
        long now = 10_000_000L;
        assertTrue(ImageLoader.stuck(3, 3, now - ImageLoader.STUCK_MS - 1, now));
        assertFalse(ImageLoader.stuck(2, 3, now - 999_999, now));
        assertFalse(ImageLoader.stuck(3, 3, now - 1_000, now));
    }
}
