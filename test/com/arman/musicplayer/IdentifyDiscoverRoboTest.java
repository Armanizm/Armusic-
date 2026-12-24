package com.arman.musicplayer;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/**
 * v27.9: IdentifyScreen (523 lines) and DiscoverScreen (395) had only the open-and-back smoke test.
 * These cover their pure rules and the result, history, SomaFM and Discover lists on the real activity.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class IdentifyDiscoverRoboTest {
    final ScreensSmokeRoboTest h = new ScreensSmokeRoboTest();

    @After public void tearDown() { h.tearDown(); }

    static String allText(View v) {
        StringBuilder b = new StringBuilder();
        if (v instanceof TextView) b.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) b.append(allText(((ViewGroup) v).getChildAt(i)));
        return b.toString();
    }

    // ---------- pure rules ----------

    @Test public void idErrMessages() {
        assertTrue(IdentifyScreen.idErr(new IllegalStateException("901")).contains("free searches are used up"));
        assertTrue(IdentifyScreen.idErr(new IllegalStateException("900")).contains("isn't valid"));
        assertTrue(IdentifyScreen.idErr(new IllegalStateException("x")).contains("had a problem"));
        assertEquals("Couldn't read this file", IdentifyScreen.idErr(new java.io.IOException("decode")));
        assertTrue(IdentifyScreen.idErr(new java.io.IOException("timeout")).contains("didn't answer in time"));
        assertTrue(IdentifyScreen.idErr(new java.net.SocketTimeoutException()).contains("didn't answer in time"));
        assertTrue(IdentifyScreen.idErr(new java.io.IOException("reset")).startsWith("No connection to the recognition service"));
        assertTrue(IdentifyScreen.idErr(new java.net.UnknownHostException("api.audd.io")).startsWith("No connection"));
        assertTrue("filtered network", IdentifyScreen.idErr(new java.io.IOException("blocked")).contains("couldn't be reached from this network"));
        assertTrue(IdentifyScreen.idErr(new java.io.IOException("http 403")).contains("couldn't be reached from this network"));
        assertTrue(IdentifyScreen.idErr(new org.json.JSONException("x")).contains("couldn't be reached from this network"));
        assertTrue(IdentifyScreen.idErr(new Identify.MicException(Identify.MicException.SILENT)).startsWith("Didn't hear anything"));
        assertTrue(IdentifyScreen.idErr(new Identify.MicException(Identify.MicException.BUSY)).startsWith("Couldn't open the microphone"));
        assertTrue(IdentifyScreen.idErr(new SecurityException()).startsWith("Microphone access"));
    }

    static PlayerService.Track local(String title, String artist) {
        PlayerService.Track t = new PlayerService.Track(title, artist, "content://media/external/audio/media/7", false);
        t.artist = artist;
        return t;
    }

    @Test public void peakFindsLoudestSample() {
        assertEquals(0, Identify.peak(new byte[400], 400));
        byte[] p = new byte[8];
        p[2] = (byte) 0x10; p[3] = 0x27;            // +10000
        p[6] = (byte) 0x00; p[7] = (byte) 0x80;     // -32768
        assertEquals(32768, Identify.peak(p, 8));
        assertEquals("length is honoured", 10000, Identify.peak(p, 6));
        assertTrue(Identify.peak(new byte[]{30, 0}, 2) < Identify.SILENT_PEAK);
    }

    @Test public void persianIdentifyMessages() {
        Tr.on = true;
        try {
            for (String m : new String[]{
                    Identify.errText(new Identify.MicException(Identify.MicException.SILENT)),
                    Identify.errText(new Identify.MicException(Identify.MicException.BUSY)),
                    Identify.errText(new java.io.IOException("blocked")),
                    Identify.errText(new java.io.IOException("x")) })
                assertNotEquals(m, m, Tr.t(m));
        } finally { Tr.on = false; }
    }

    @Test public void needsNameRules() {
        assertTrue(IdentifyScreen.needsName(local("Track 07", "Ebi")));
        assertTrue(IdentifyScreen.needsName(local("AUD-2023-01", "Ebi")));
        assertTrue(IdentifyScreen.needsName(local("voice_12", "Ebi")));
        assertTrue(IdentifyScreen.needsName(local("0123 45", "Ebi")));
        assertTrue(IdentifyScreen.needsName(local("Gole Yakh", "Unknown artist")));
        assertTrue(IdentifyScreen.needsName(local("Gole Yakh", "  ")));
        assertFalse(IdentifyScreen.needsName(local("Gole Yakh", "Kourosh Yaghmaei")));
        assertFalse("titles that only start with a word", IdentifyScreen.needsName(local("Trackside", "Ebi")));
        PlayerService.Track online = new PlayerService.Track("Track 1", "x", "https://a.b/c.mp3", false);
        assertFalse("only songs on the phone", IdentifyScreen.needsName(online));
    }

    @Test public void somaScorePrefersAmbientAndHisPlays() throws Exception {
        DiscoverScreen d = new DiscoverScreen(null);
        JSONObject ambient = new JSONObject().put("id", "drone").put("genre", "ambient|space").put("listeners", 100);
        JSONObject metal = new JSONObject().put("id", "metal").put("genre", "metal").put("listeners", 5000);
        JSONObject plays = new JSONObject();
        assertTrue(d.somaScore(ambient, plays) > d.somaScore(metal, plays));
        double before = d.somaScore(ambient, plays);
        plays.put("drone", 9);
        assertEquals(before + 6, d.somaScore(ambient, plays), 1e-9);
        JSONObject empty = new JSONObject();
        assertEquals(0, d.somaScore(empty, plays), 1e-9);
    }

    @Test public void weekKeyIsLastSaturday() throws Exception {
        String k = DiscoverScreen.weekKey();
        Calendar c = Calendar.getInstance();
        c.setTime(new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).parse(k));
        assertEquals(Calendar.SATURDAY, c.get(Calendar.DAY_OF_WEEK));
        long days = (System.currentTimeMillis() - c.getTimeInMillis()) / 86400000L;
        assertTrue("within the last week: " + days, days >= 0 && days < 7);
    }

    // ---------- on the real activity ----------

    @Test public void idResultShowsButtonsItHas() throws Exception {
        MainActivity ma = h.start("en");
        ma.identifyScreen.openIdentify(); h.idle();
        assertNotNull(ma.idResult);
        JSONObject r = new JSONObject().put("title", "Gole Yakh").put("artist", "Kourosh Yaghmaei").put("album", "Back from the Brink");
        ma.identifyScreen.showIdResult(r, false); h.idle();
        String s = allText(ma.idResult);
        assertTrue(s, s.contains("Gole Yakh") && s.contains("Back from the Brink") && s.contains("Find full song") && s.contains("Songs like this"));
        assertFalse("no preview link given", s.contains("Preview"));
        assertFalse("no song link given", s.contains("Open in other apps"));
        r.put("song_link", "https://lis.tn/x").put("deezer", new JSONObject().put("preview", "https://cdn/p.mp3"));
        ma.identifyScreen.showIdResult(r, false); h.idle();
        s = allText(ma.idResult);
        assertTrue(s, s.contains("Open in other apps") && s.contains("Preview"));
        assertEquals("one card at a time", 1, ma.idResult.getChildCount());
    }

    @Test public void freshResultGoesIntoHistory() throws Exception {
        MainActivity ma = h.start("en");
        ma.prefs.edit().remove("identHist").commit();
        ma.identifyScreen.openIdentify(); h.idle();
        assertEquals(0, ma.idHistory.getChildCount());
        JSONObject r = new JSONObject().put("title", "Sultans of Swing").put("artist", "Dire Straits");
        ma.identifyScreen.showIdResult(r, true); h.idle();
        String s = allText(ma.idHistory);
        assertTrue(s, s.contains("Your finds") && s.contains("Sultans of Swing"));
        ma.handleBack(); h.idle();
    }

    @Test public void historyInPersian() throws Exception {
        MainActivity ma = h.start("fa");
        JSONArray hist = new JSONArray().put(new JSONObject().put("title", "Gole Yakh").put("artist", "Kourosh").put("at", System.currentTimeMillis() - 3600000));
        ma.prefs.edit().putString("identHist", hist.toString()).commit();
        ma.identifyScreen.openIdentify(); h.idle();
        String s = allText(ma.idHistory);
        assertTrue(s, s.contains("Gole Yakh"));
        assertFalse("section title translated: " + s, s.contains("Your finds"));
        ma.prefs.edit().putString("identHist", "not json").commit();
        ma.identifyScreen.renderIdHistory();   // a broken history never crashes
    }

    @Test public void somaListAndEmpty() throws Exception {
        MainActivity ma = h.start("en");
        LinearLayout host = new LinearLayout(ma);
        ma.discoverScreen.renderSoma(host, null);
        assertTrue(allText(host).contains("Couldn't reach SomaFM"));
        JSONArray arr = new JSONArray()
                .put(new JSONObject().put("id", "groovesalad").put("title", "Groove Salad").put("genre", "ambient|electronica").put("description", "chill").put("listeners", 900))
                .put(new JSONObject().put("id", "metal").put("title", "Metal Detector").put("genre", "metal").put("listeners", 50));
        ma.discoverScreen.renderSoma(host, arr); h.idle();
        String s = allText(host);
        assertTrue(s, s.contains("Groove Salad"));
        assertFalse(s, s.contains("Couldn't reach SomaFM"));
        if (s.contains("Metal Detector")) assertTrue("ambient first", s.indexOf("Groove Salad") < s.indexOf("Metal Detector"));
    }

    @Test public void discoverListsAndOpens() {
        MainActivity ma = h.start("en");
        List<PlayerService.Track> some = new ArrayList<>(ma.lib.allLocal.subList(0, 5));
        ma.discoverScreen.showDiscover(some); h.idle();
        ma.handleBack(); h.idle();
        ma.discoverScreen.showDiscover(new ArrayList<>()); h.idle();
        ma.handleBack(); h.idle();
        List<String> bad = new ArrayList<>();
        Runnable[] opens = {
                () -> ma.discoverScreen.openDiscover(false), () -> ma.discoverScreen.openSoma(),
                () -> ma.discoverScreen.openReleaseRadar(), () -> ma.discoverScreen.openMoodMix(0),
                () -> ma.discoverScreen.openSimilar(ma.lib.allLocal.get(0)), () -> ma.browseFeed.openAllGenres(),
                () -> ma.browseFeed.openGenre("Jazz", "jazz") };
        for (int i = 0; i < opens.length; i++) {
            try { opens[i].run(); h.idle(); ma.handleBack(); h.idle(); } catch (Throwable t) { bad.add(i + ": " + t); }
        }
        assertTrue(bad.toString(), bad.isEmpty());
        assertFalse(ma.isFinishing());
    }
}
