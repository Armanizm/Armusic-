package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** v25.9 hidden-error areas, v26.0 finglish search and folder helpers. */
public class V260Test {

    static boolean hit(String q, String title) {
        return SearchNorm.matches(SearchNorm.words(q), SearchNorm.norm(title));
    }

    @Test public void finglishFindsPersian() {
        assertTrue(hit("salam", "سلام"));
        assertTrue(hit("khoshgel", "خوشگل"));
        assertTrue(hit("dooset daram", "دوستت دارم"));
        assertTrue(hit("سلام", "Salam"));
        assertFalse(hit("salam", "خداحافظ"));
        assertFalse(hit("ab", "آب"));          // too short to guess
        assertFalse(hit("slm", "solemn"));      // same script never guesses by sound
    }

    @Test public void skeleton() {
        assertEquals(SearchNorm.skel("khaneh"), SearchNorm.skel("خانه"));
        assertEquals("slm", SearchNorm.skel("salam"));
    }

    @Test public void areas() throws Exception {
        long now = 10L * 86400000L;
        JSONArray log = new JSONArray();
        log.put(new JSONObject().put("t", now - 1000).put("l", "W").put("m", "LyricsScreen/save: X").put("x", 3));
        log.put(new JSONObject().put("t", now - 2000).put("l", "W").put("m", "Folders/tags: Y"));
        log.put(new JSONObject().put("t", now - 9L * 86400000L).put("l", "W").put("m", "Old/one: Z"));
        log.put(new JSONObject().put("t", now - 10).put("l", "I").put("m", "info"));
        java.util.List<String[]> top = AppLog.topAreas(log, now, 3);
        assertEquals(2, top.size());
        assertEquals("LyricsScreen", top.get(0)[0]);
        assertEquals("3", top.get(0)[1]);
    }

    @Test public void folderHelpers() {
        assertArrayEquals(new String[]{"Gole Sangam", "Banan"}, Folders.fromName("Banan - Gole Sangam.mp3"));
        assertEquals("song", Folders.fromName("song.flac")[0]);
        assertTrue(Folders.isAudio(null, "a.OPUS"));
        assertFalse(Folders.isAudio("image/jpeg", "a.jpg"));
    }

    @Test public void framePace() {
        assertEquals(8, FramePace.waitFor(8));    // 120 Hz: wait for the next 60 Hz slot
        assertEquals(0, FramePace.waitFor(16));   // 60 Hz: draw on the next frame
        assertEquals(0, FramePace.waitFor(14));
    }

    @Test public void coverLanes() {
        assertTrue(ImageLoader.isWeb("https://x/y.jpg"));
        assertFalse(ImageLoader.isWeb("embed:content://media/1"));
        assertFalse(ImageLoader.isWeb(null));
        assertNotSame(ImageLoader.LOCAL, ImageLoader.WEB);
        assertTrue(ImageLoader.LOCAL.busy.get() >= 0);
    }

    @Test public void internalMark() {
        assertTrue(Internal.matches("abc", "abc"));
        assertFalse(Internal.matches(null, "abc"));
        assertFalse(Internal.matches("", ""));
        assertFalse(Internal.matches("x", "abc"));
    }

    @Test public void sysEqWithoutEffects() {
        SysEq f = new SysEq(null);   // phone without effects: nothing may throw
        f.sync();
        f.genre(null);
        f.saveBand((short) 0, (short) 0);
        f.release();
        assertNull(f.eq);
    }

    @Test public void shakeRule() {
        assertTrue(Hands.isShake(3.0, 5000, 0));
        assertFalse(Hands.isShake(2.0, 5000, 0));       // too gentle
        assertFalse(Hands.isShake(3.0, 5000, 4000));    // too soon after the last skip
        assertTrue(Hands.isHeadphone(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP));
        assertFalse(Hands.isHeadphone(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER));
    }

    @Test public void mixRamps() {
        assertEquals(0.5f, Mix.rampFraction(150, Mix.GAIN_RAMP_MS), 1e-6);
        assertEquals(1f, Mix.rampFraction(10, 0), 1e-6);
        assertEquals(0.8f, Mix.rampValue(0.6f, 1f, 0.5f), 1e-6);
        assertEquals(PlayerService.GAIN_RAMP_MS, Mix.GAIN_RAMP_MS);
    }

    @Test public void startupLine() {
        assertEquals("startup 900 ms (setup 100, screens 200, player 300, first frame 300)",
                Boot.startupLine(1000, 1100, 1300, 1600, 1900));
    }

    @Test public void idleTimerRules() {
        long t0 = 5_000_000L;
        assertEquals(PlayerService.IDLE_STOP_MS, Idle.STOP_MS);
        assertTrue(Idle.due(t0, t0 + Idle.STOP_MS, false, false, false));
        assertFalse(Idle.due(t0, t0 + Idle.STOP_MS - 1, false, false, false));
        assertFalse(Idle.due(t0, t0 + Idle.STOP_MS * 2, false, true, false));
        assertTrue(Idle.keepForeground(false, true, false, false, false));
        assertFalse(Idle.keepForeground(false, false, false, false, false));
    }

    @Test public void crossfadeRules() {
        assertEquals(0f, Crossfade.progress(1000, 1000, 4000, 6000), 1e-6);
        assertEquals(0.5f, Crossfade.progress(3000, 1000, 4000, 6000), 1e-6);   // smart length wins
        assertEquals(0.5f, Crossfade.progress(4000, 1000, 0, 6000), 1e-6);      // falls back to the setting
        assertEquals(1f, Crossfade.progress(99_000, 1000, 4000, 6000), 1e-6);
        assertTrue(Crossfade.due(200_000, 196_000, 5000));
        assertFalse(Crossfade.due(200_000, 190_000, 5000));
        assertFalse("too short to fade", Crossfade.due(9000, 8000, 5000));
        assertTrue(Crossfade.allowed(false, 0, -1, 5, false));
        assertFalse("radio", Crossfade.allowed(true, 0, -1, 5, false));
        assertFalse("repeat one", Crossfade.allowed(false, 1, -1, 5, false));
        assertFalse("A-B loop", Crossfade.allowed(false, 0, 1000, 5, false));
        assertFalse("one song", Crossfade.allowed(false, 0, -1, 1, false));
        assertFalse("stop after this song", Crossfade.allowed(false, 0, -1, 5, true));
    }

    @Test public void shelfEdgeHandsSwipeToSegments() {
        float slop = 16f;
        assertTrue("at its right end, finger left", OnlineSwipe.edgeHandOff(-40, 5, slop, false, true, false));
        assertFalse("can still scroll that way", OnlineSwipe.edgeHandOff(-40, 5, slop, true, true, false));
        assertTrue("at its start, finger right", OnlineSwipe.edgeHandOff(40, 5, slop, true, false, false));
        assertFalse("too small", OnlineSwipe.edgeHandOff(-10, 0, slop, false, true, false));
        assertFalse("mostly vertical", OnlineSwipe.edgeHandOff(-40, 30, slop, false, false, false));
        assertFalse("never a slider", OnlineSwipe.edgeHandOff(-40, 0, slop, false, false, true));
    }
}
