package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** v16.8: landscape / large-screen sizing rules ({@link LandLayout}). */
public class LandLayoutTest {

    @Test public void phonesInPortraitKeepTwoAlbumColumns() {
        // content width of common phones in portrait (screen minus the library's 2 x 16 dp padding)
        for (int w : new int[]{288, 328, 360, 379, 380, 393, 411, 443}) assertEquals("w=" + w, 2, LandLayout.albumColumns(w));
        assertEquals(2, LandLayout.albumColumns(0));    // not measured yet
        assertEquals(2, LandLayout.albumColumns(-5));
    }

    @Test public void widerScreensGetMoreColumns() {
        assertEquals(3, LandLayout.albumColumns(500));
        assertEquals(4, LandLayout.albumColumns(768));   // tablet in portrait
        assertEquals(5, LandLayout.albumColumns(880));   // phone sideways (e.g. ~986 dp minus insets and padding)
        assertEquals(6, LandLayout.albumColumns(1200));
        assertEquals(6, LandLayout.albumColumns(4000));  // capped
    }

    @Test public void gridColumnsArithmetic() {
        // n cells of c with n-1 gaps of s fit when n*c + (n-1)*s <= w
        assertEquals(3, LandLayout.gridColumns(474, 150, 12, 1, 10));   // 3*150 + 2*12 = 474 exactly
        assertEquals(2, LandLayout.gridColumns(473, 150, 12, 1, 10));
        assertEquals(1, LandLayout.gridColumns(100, 150, 12, 1, 10));
        assertEquals(2, LandLayout.gridColumns(100, 150, 12, 2, 10));   // floor
        assertEquals(4, LandLayout.gridColumns(5000, 150, 12, 2, 4));   // ceiling
        assertEquals(2, LandLayout.gridColumns(500, 0, 12, 2, 6));      // bad cell size -> minimum
    }

    @Test public void sheetsStayFullWidthOnPhonesInPortrait() {
        for (int w : new int[]{320, 360, 393, 411, 443, 599}) assertEquals(-1, LandLayout.sheetWidthDp(w));
    }

    @Test public void sheetsAreCappedAndCentredWhenWide() {
        assertEquals(560, LandLayout.sheetWidthDp(986));   // phone sideways
        assertEquals(560, LandLayout.sheetWidthDp(800));   // tablet portrait
        assertEquals(568, LandLayout.sheetWidthDp(600, 600, 16));   // margins kept free
        assertEquals(280, LandLayout.sheetWidthDp(600, 200, 16));   // never narrower than 280
    }

    @Test public void compactOnlyForShortLandscape() {
        assertTrue(LandLayout.compactHeight(true, 393));
        assertTrue(LandLayout.compactHeight(true, 443));
        assertFalse(LandLayout.compactHeight(true, 800));   // tablet sideways: normal sizes
        assertFalse(LandLayout.compactHeight(false, 443));
        assertFalse(LandLayout.compactHeight(true, 0));
    }

    @Test public void nowPlayingTwoPaneOnlyWhenWide() {
        assertTrue(LandLayout.npTwoPane(true, 986, 443));
        assertTrue(LandLayout.npTwoPane(true, 1280, 800));
        assertFalse(LandLayout.npTwoPane(false, 443, 986));
        assertFalse(LandLayout.npTwoPane(false, 800, 1280));   // tablet portrait: the single column, as before
        assertFalse(LandLayout.npTwoPane(true, 470, 400));     // tiny split-screen window
    }

    @Test public void coverSizedToHeightButAtMostHalfTheWidth() {
        assertEquals(1100, LandLayout.coverSide(1356, 1100, 1f));
        assertEquals(500, LandLayout.coverSide(500, 1100, 1f));
        assertEquals(400, LandLayout.coverSide(1000, 1100, 0.4f));
        assertEquals(0, LandLayout.coverSide(0, 500, 1f));
        assertEquals(0, LandLayout.coverSide(500, -3, 1f));
    }

    @Test public void orientationSetting() {
        assertEquals(LandLayout.OR_UNSPECIFIED, LandLayout.orientationFor(LandLayout.AUTO, false));
        assertEquals(LandLayout.OR_PORTRAIT, LandLayout.orientationFor(LandLayout.PORTRAIT_ONLY, false));
        // Drive mode may always rotate
        assertEquals(LandLayout.OR_UNSPECIFIED, LandLayout.orientationFor(LandLayout.PORTRAIT_ONLY, true));
        assertEquals(LandLayout.OR_UNSPECIFIED, LandLayout.orientationFor(LandLayout.AUTO, true));
        // unknown stored values fall back to Auto
        assertEquals(LandLayout.OR_UNSPECIFIED, LandLayout.orientationFor(7, false));
        // the copied constants match android.content.pm.ActivityInfo
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, LandLayout.OR_UNSPECIFIED);
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, LandLayout.OR_PORTRAIT);
    }

    @Test public void fitHeight() {
        assertEquals(283, LandLayout.fitHeightDp(340, 393, 110, 200));
        assertEquals(340, LandLayout.fitHeightDp(340, 900, 110, 200));
        assertEquals(200, LandLayout.fitHeightDp(340, 250, 110, 200));
        assertEquals(340, LandLayout.fitHeightDp(340, 0, 110, 200));
    }

    @Test public void rotationSettingSurvivesBackup() throws Exception {
        java.util.Map<String, Object> prefs = new java.util.HashMap<>();
        prefs.put(LandLayout.PREF, LandLayout.PORTRAIT_ONLY);
        org.json.JSONObject o = BackupIo.prefsJson(prefs);
        assertTrue(o.has(LandLayout.PREF));
        assertEquals("i", o.getJSONObject(LandLayout.PREF).getString("t"));
        assertEquals(LandLayout.PORTRAIT_ONLY, o.getJSONObject(LandLayout.PREF).getInt("v"));
    }
}
