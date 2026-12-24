package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v27.1: direct tests for helpers in classes that had none (control token, search match, time of day,
 *  sheet settle, splash easing, colour mixing, breathing visualizer, cover tint). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class V270HelpersTest {

    @Test public void controlToken() {
        assertTrue(Control.tokenMatches("abc123", "abc123"));
        assertFalse(Control.tokenMatches("abc124", "abc123"));
        assertFalse(Control.tokenMatches(null, "abc123"));
        assertFalse(Control.tokenMatches("abc123", null));
        assertFalse(Control.tokenMatches("", "abc123"));
        assertTrue(Control.isControl(PlayerService.A_NEXT));
        assertFalse(Control.isControl("com.evil.DELETE"));
        assertFalse(Control.isControl(null));
    }

    @Test public void searchMatchesBothWays() {
        assertTrue(SearchScreen.matches("Googoosh", "goo"));
        assertTrue(SearchScreen.matches("Moein", "MOEIN live"));
        assertTrue(SearchScreen.matches("گوگوش", "گوگوش"));
        assertFalse(SearchScreen.matches("Ebi", "Dariush"));
    }

    @Test public void partsOfTheDay() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        int[][] cases = {{5, 0}, {11, 0}, {12, 1}, {16, 1}, {17, 2}, {21, 2}, {22, 3}, {2, 3}};
        for (int[] c : cases) {
            k.set(2026, java.util.Calendar.DECEMBER, 15, c[0], 10, 0);
            assertEquals("hour " + c[0], c[1], Learn.tod(k.getTimeInMillis()));
        }
    }

    @Test public void sheetSettleStaysQuickButVisible() {
        assertEquals(140, PlayerSheet.Sheet.settleMs(10f, 99999f, 3f));
        assertEquals(320, PlayerSheet.Sheet.settleMs(5000f, 0f, 3f));
        long mid = PlayerSheet.Sheet.settleMs(900f, 0f, 3f);
        assertTrue(mid >= 140 && mid <= 320);
    }

    @Test public void splashEasing() {
        assertEquals(0f, LaunchSplash.Splash.easeOut(0f), 1e-6);
        assertEquals(1f, LaunchSplash.Splash.easeOut(1f), 1e-6);
        assertEquals(1f, LaunchSplash.Splash.easeOut(3f), 1e-6);
        assertTrue(LaunchSplash.Splash.easeOut(0.5f) > 0.5f);   // eases out: fast start
    }

    @Test public void colourMixing() {
        assertEquals(0xFF000000, VisualizerView.mix(0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, VisualizerView.mix(0xFF000000, 0xFFFFFFFF, 1f));
        assertEquals(0xFF7F7F7F, VisualizerView.mix(0xFF000000, 0xFFFFFFFF, 0.5f));
        assertEquals(0x80123456, GlassDeck.alpha(0xFF123456, 0x80));
        assertEquals(0xFF123456, GlassDeck.alpha(0x00123456, 999));
        assertEquals(0x00123456, GlassDeck.alpha(0xFF123456, -5));
        int g = ColorUtil.blend(0xFF000000, 0xFFFFFFFF, 0.5f);
        assertEquals(127, android.graphics.Color.red(g));
    }

    @Test public void breathingCycle() {
        boolean[] in = new boolean[1];
        assertEquals(0f, VisualizerView.breath(0, in), 1e-4);
        assertTrue(in[0]);
        assertEquals(1f, VisualizerView.breath(4000, in), 1e-4);   // top of the inhale
        assertFalse(in[0]);
        assertEquals(0f, VisualizerView.breath(10000, in), 1e-4);  // a full 10 s cycle
        assertEquals(VisualizerView.breath(2000, null), VisualizerView.breath(12000, null), 1e-4);
    }

    @Test public void coverTintStaysReadable() {
        float[] h = new float[3];
        android.graphics.Color.colorToHSV(ArtTint.tune(0xFF101010, false, 0f), h);
        assertTrue(h[2] >= 0.8f - 1e-3);
        assertTrue(h[1] >= 0.55f - 1e-3);
        android.graphics.Color.colorToHSV(ArtTint.tune(0xFFFFFFFF, true, 0f), h);
        assertTrue(h[2] <= 0.8f + 1e-3);
    }

    @Test public void sleepTimerFadeAndExtend() {
        assertEquals(1f, SleepTimer.level(60000), 0f);
        assertEquals(1f, SleepTimer.level(20000), 0f);
        assertEquals(0.5f, SleepTimer.level(10000), 1e-6);
        assertEquals(0f, SleepTimer.level(0), 0f);
        assertEquals(0f, SleepTimer.level(-5), 0f);
        assertTrue(SleepTimer.extend(15000, true));
        assertFalse("still phone fades", SleepTimer.extend(15000, false));
        assertFalse("not near the end yet", SleepTimer.extend(60000, true));
    }

    @Test public void savedQueuesDelegates() {
        java.util.List<PlayerService.Track> a = new java.util.ArrayList<>();
        assertTrue(PlayerService.sameList(a, new java.util.ArrayList<>()));
        assertTrue(RecentQueues.sameList(a, a));
    }

    @Test public void playCountRules() {
        assertEquals(60000, PlayCount.need(true, 200000));
        assertEquals(30000, PlayCount.need(false, 240000));
        assertEquals(20000, PlayCount.need(false, 40000));
        assertEquals(30000, PlayCount.need(false, 0));   // unknown length
        assertFalse("short songs are not cached", PlayCount.cacheDue(50000, 49000));
        assertFalse(PlayCount.cacheDue(200000, 170000));
        assertTrue(PlayCount.cacheDue(200000, 181000));
        assertTrue(PlayCount.flushDue(30000, true));
        assertFalse(PlayCount.flushDue(29900, true));
        assertTrue("pause writes what was heard", PlayCount.flushDue(100, false));
        assertFalse(PlayCount.flushDue(0, false));
    }

    @Test public void gaplessRules() {
        assertTrue(Gapless.allowed(true, 0, 0, false, -1, false, 5, true));
        assertFalse("off", Gapless.allowed(false, 0, 0, false, -1, false, 5, true));
        assertFalse("crossfade wins", Gapless.allowed(true, 4, 0, false, -1, false, 5, true));
        assertFalse("repeat one", Gapless.allowed(true, 0, 1, false, -1, false, 5, true));
        assertTrue("repeat all is fine", Gapless.allowed(true, 0, 2, false, -1, false, 5, true));
        assertFalse("stop after song", Gapless.allowed(true, 0, 0, true, -1, false, 5, true));
        assertFalse("A-B loop", Gapless.allowed(true, 0, 0, false, 1000, false, 5, true));
        assertFalse("radio", Gapless.allowed(true, 0, 0, false, -1, true, 5, true));
        assertFalse("one song", Gapless.allowed(true, 0, 0, false, -1, false, 1, true));
        assertFalse("not ready", Gapless.allowed(true, 0, 0, false, -1, false, 5, false));
        assertFalse(Gapless.staleFor(true, 0, 0, false, -1, true));
        assertTrue("queue moved", Gapless.staleFor(true, 0, 0, false, -1, false));
        assertTrue("crossfade turned on", Gapless.staleFor(true, 3, 0, false, -1, true));
        assertTrue("gapless turned off", Gapless.staleFor(false, 0, 0, false, -1, true));
    }
}
