package com.arman.musicplayer;

import static org.junit.Assert.*;
import org.junit.Test;

/** v23.9: the second Icy connection only opens when the player brought no title itself. */
public class IcyFallbackTest {
    @Test public void fallbackRules() {
        assertTrue(PlayerService.needIcyFallback("http://a/s", true, true, null));
        assertTrue(PlayerService.needIcyFallback("http://a/s", true, true, "http://b/other"));
        assertFalse(PlayerService.needIcyFallback("http://a/s", true, true, "http://a/s"));
        assertFalse(PlayerService.needIcyFallback("http://a/s", true, false, null));
        assertFalse(PlayerService.needIcyFallback("http://a/s", false, true, null));
        assertFalse(PlayerService.needIcyFallback(null, true, true, null));
    }
    @Test public void stopIfOnlyMatching() {
        Icy.stopIf("http://not-running");   // no crash, nothing running
        Icy.stopIf(null);
    }
}
