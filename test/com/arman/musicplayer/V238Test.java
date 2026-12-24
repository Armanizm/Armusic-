package com.arman.musicplayer;

import static org.junit.Assert.*;
import java.util.Map;
import org.junit.Test;

/** v23.8: bounded lyrics cache and wallpaper frame pacing. */
public class V238Test {
    @Test public void lruKeepsNewest() {
        Map<String, String> m = MainActivity.lruMap(3);
        m.put("a", "1"); m.put("b", "2"); m.put("c", "3");
        m.get("a");             // a is now the most recent
        m.put("d", "4");        // b goes
        assertEquals(3, m.size());
        assertFalse(m.containsKey("b"));
        assertTrue(m.containsKey("a"));
    }
    @Test public void wallpaperPacing() {
        assertEquals(33, ArmusicWallpaper.frameDelay(true, false));
        assertEquals(66, ArmusicWallpaper.frameDelay(false, false));
        assertEquals(132, ArmusicWallpaper.frameDelay(false, true));
    }
}
