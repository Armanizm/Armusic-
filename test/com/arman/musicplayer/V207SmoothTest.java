package com.arman.musicplayer;

import org.junit.Test;
import static org.junit.Assert.*;

/** v20.7: background glow frame pacing (Library stutter on 120 Hz QHD phones). */
public class V207SmoothTest {
    @Test public void glowRestsWhileListMoves() {
        assertEquals(-1, AuroraView.nextFrameDelay(true, true, 2));
        assertEquals(-1, AuroraView.nextFrameDelay(false, false, 2));
    }

    @Test public void glowAboutThirtyFps() {
        assertEquals(AuroraView.FRAME_MS - 3, AuroraView.nextFrameDelay(true, false, 3));
        assertEquals(0, AuroraView.nextFrameDelay(true, false, 50));   // a slow frame: next one right away, never negative
        assertTrue(AuroraView.FRAME_MS >= 30 && AuroraView.FRAME_MS <= 40);
    }

    @Test public void nowPlayingHintOnlyFirstTimes() {
        assertTrue(NowPlayingUi.hintWanted(0, false));
        assertTrue(NowPlayingUi.hintWanted(2, false));
        assertFalse(NowPlayingUi.hintWanted(3, false));
        assertFalse(NowPlayingUi.hintWanted(0, true));   // landscape two-pane never had room for it
    }
}
