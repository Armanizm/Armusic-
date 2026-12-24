package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** v25.7: CUE sheets, genre EQ, EQ share codes, playlist collage, widget tint, bulk lyrics matching. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 34, shadows = NoNativeSqliteShadow.class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
public class V257FeaturesTest {
    static final String CUE = "PERFORMER \"Shajarian\"\nTITLE \"Album\"\nFILE \"Album.flac\" WAVE\n"
            + "  TRACK 01 AUDIO\n    TITLE \"One\"\n    INDEX 00 00:00:00\n    INDEX 01 00:00:00\n"
            + "  TRACK 02 AUDIO\n    TITLE \"Two\"\n    PERFORMER \"Guest\"\n    INDEX 01 04:30:37\n"
            + "  TRACK 03 AUDIO\n    TITLE \"Three\"\n    INDEX 01 09:01:00\n";

    @Test public void cueParses() {
        List<Chapters.Ch> l = Cue.parse(CUE, "/Music/Album.flac");
        assertEquals(3, l.size());
        assertEquals(0, l.get(0).ms);
        assertEquals(270_000 + 37 * 1000 / 75, l.get(1).ms);
        assertEquals("Guest – Two", l.get(1).title);
        assertEquals("Three", l.get(2).title);
        assertEquals(-1, Cue.index("1:70:00"));
    }

    @Test public void cueOtherFileIgnored() {
        String two = CUE + "FILE \"Other.flac\" WAVE\n  TRACK 04 AUDIO\n    INDEX 01 00:00:00\n";
        assertTrue(Cue.parse(two, "x/Nope.flac").isEmpty());
        assertEquals(3, Cue.parse(two, "x/album.FLAC").size());
        assertTrue(Cue.parse("garbage", null).isEmpty());
    }

    @Test public void genreCurve() {
        assertNull(GenreEq.curve(null));
        assertNull(GenreEq.curve("Unknown"));
        assertNotNull(GenreEq.curve("Hip-Hop"));
        assertNotNull(GenreEq.curve("پاپ"));
        double[] c = GenreEq.curve("Rock");
        assertEquals(c[0], GenreEq.at(c, 30), 1e-9);
        assertEquals(c[4], GenreEq.at(c, 20000), 1e-9);
        assertEquals(1500, GenreEq.level(1400, c, 60, -1500, 1500));
    }

    @Test public void eqCodeRoundTrip() {
        String code = EqShare.encode(new float[]{3f, 1.5f, 0f, -1f, 2f}, 200);
        assertEquals("ARMEQ1:+3,+1.5,0,-1,+2;b200", code);
        float[] b = EqShare.decodeBands("look: " + code + " enjoy");
        assertArrayEquals(new float[]{3f, 1.5f, 0f, -1f, 2f}, b, 1e-6f);
        assertEquals(200, EqShare.decodeBass(code));
        assertNull(EqShare.decodeBands("hello"));
        assertNull(EqShare.decodeBands("ARMEQ1:+99,0,0"));
        float[] r = EqShare.resample(new float[]{0f, 10f}, 3);
        assertEquals(5f, r[1], 1e-6f);
    }

    @Test public void collage() {
        List<PlayerService.Track> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) { PlayerService.Track t = new PlayerService.Track("t" + i, "", "u" + i, false); t.art = "a" + i; l.add(t); }
        assertEquals("a0", ImageLoader.collageSrc(l));
        PlayerService.Track t = new PlayerService.Track("t", "", "u", false); t.art = "a3"; l.add(t);
        assertTrue(ImageLoader.collageSrc(l).startsWith(ImageLoader.COLLAGE));
        assertNull(ImageLoader.collageSrc(new ArrayList<>()));
    }

    @Test public void widgetShadeIsDark() {
        int c = PlayerWidget.shade(0xFFFFFFFF);
        assertTrue(((c >> 16) & 0xFF) < 0x80);
        assertEquals(0xFF19191E, PlayerWidget.tint(null));
    }

    @Test public void bulkLyricsOnlyExact() throws Exception {
        JSONObject ok = new JSONObject().put("duration", 200).put("syncedLyrics", "[00:01.00]hi").put("plainLyrics", "hi");
        assertNotNull(BulkLyrics.fromAnswer(ok, 201_000));
        assertNull(BulkLyrics.fromAnswer(ok, 230_000));
        assertNull(BulkLyrics.fromAnswer(new JSONObject().put("duration", 200), 200_000));
    }

    @Test public void persian() {
        for (String k : new String[]{"Tracks in this file", "Match the genre", "Share EQ code", "Get lyrics for all songs"})
            assertTrue(k, Tr.fa().containsKey(k));
    }
}
