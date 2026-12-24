package com.arman.musicplayer;

import static org.junit.Assert.*;

import org.junit.Test;
import org.kxml2.io.KXmlParser;
import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** v24.2: chapters, per-podcast skipping, wake-up alarm times, recording names, headphone curves. */
public class V242FeaturesTest {

    @Test public void timestampsInNotes() {
        String notes = "<p>Today:</p><p>00:00 Intro<br>05:30 - The news<br>1:02:03 Questions</p>";
        List<Chapters.Ch> l = Chapters.fromText(notes);
        assertEquals(3, l.size());
        assertEquals(0, l.get(0).ms);
        assertEquals("The news", l.get(1).title);
        assertEquals(3723000, l.get(2).ms);
        assertTrue(Chapters.fromText("Only 12:30 one stamp and 13:00 two").isEmpty());
        assertTrue(Chapters.fromText(null).isEmpty());
    }

    @Test public void persianDigitsAndTrailingTimes() {
        List<Chapters.Ch> l = Chapters.fromText("مقدمه - ۰۰:۰۰\nبخش اول - ۱۰:۲۰\nبخش دوم - ۲۵:۰۵");
        assertEquals(3, l.size());
        assertEquals(620000, l.get(1).ms);
        assertEquals("بخش دوم", l.get(2).title);
    }

    @Test public void jsonChaptersAndEncoding() {
        String j = "{\"version\":\"1.2.0\",\"chapters\":[{\"startTime\":0,\"title\":\"Start\"},{\"startTime\":90.5,\"title\":\"Main\"},{\"startTime\":120,\"title\":\"Hidden\",\"toc\":false},{\"startTime\":300,\"title\":\"End\"}]}";
        List<Chapters.Ch> l = Chapters.fromJson(j);
        assertEquals(3, l.size());
        assertEquals(90500, l.get(1).ms);
        List<Chapters.Ch> back = Chapters.decode(Chapters.encode(l));
        assertEquals(3, back.size());
        assertEquals("End", back.get(2).title);
        assertEquals(1, Chapters.indexAt(l, 100000));
        assertEquals(-1, Chapters.indexAt(Chapters.decode("5000\tA\n9000\tB\n"), 1000));
        assertNull(Chapters.encode(new ArrayList<>()));
        assertEquals(3723000, Chapters.parseTime("01:02:03"));
        assertEquals(75000, Chapters.parseTime("75"));
        assertEquals(-1, Chapters.parseTime("x"));
    }

    @Test public void feedChapters() throws Exception {
        String feed = "<rss><channel><title>S</title>"
                + "<item><title>E1</title><podcast:chapters url=\"https://c/e1.json\" type=\"application/json+chapters\"/>"
                + "<psc:chapters><psc:chapter start=\"00:00:00\" title=\"Hi\"/><psc:chapter start=\"00:10:00.5\" title=\"Topic\"/></psc:chapters>"
                + "<enclosure url=\"https://a/e1.mp3\" type=\"audio/mpeg\"/></item>"
                + "<item><title>E2</title><description>0:00 A\n2:00 B\n4:00 C</description><enclosure url=\"https://a/e2.mp3\"/></item>"
                + "</channel></rss>";
        XmlPullParser x = new KXmlParser();
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        x.setInput(new StringReader(feed));
        List<PlayerService.Track> out = new ArrayList<>();
        MainActivity.Ent e = new MainActivity.Ent(); e.name = "S"; e.id = "https://feed";
        MainActivity.parseEpisodes(x, e, 10, out);
        assertEquals(2, out.size());
        assertEquals("https://c/e1.json", out.get(0).chapUrl);
        assertEquals(2, Chapters.decode(out.get(0).chapIn).size());
        assertEquals(600500, Chapters.decode(out.get(0).chapIn).get(1).ms);
        assertEquals(3, Chapters.decode(out.get(1).chapIn).size());
        // kept across a save / restore of the queue
        PlayerService.Track r = TrackJson.fromJson(TrackJson.toJson(out).toString()).get(0);
        assertEquals("https://c/e1.json", r.chapUrl);
        assertEquals(out.get(0).chapIn, r.chapIn);
    }

    @Test public void introOutro() {
        assertEquals(30000, PodSettings.introStart(30, 3600000));
        assertEquals(0, PodSettings.introStart(60, 120000));   // too short an episode
        assertEquals(0, PodSettings.introStart(0, 3600000));
        assertTrue(PodSettings.inOutro(30, 3571000, 3600000));
        assertFalse(PodSettings.inOutro(30, 3500000, 3600000));
        assertFalse(PodSettings.inOutro(30, 50000, 60000));     // short episode: never
        assertFalse(PodSettings.inOutro(0, 3599000, 3600000));
        PlayerService.Track t = new PlayerService.Track("e", "s", "u", false);
        t.source = "Podcast"; t.album = " My Show ";
        assertEquals("my show", PodSettings.key(t));
        t.source = "Local";
        assertNull(PodSettings.key(t));
    }

    @Test public void alarmNextTime() {
        TimeZone tz = TimeZone.getTimeZone("Asia/Tehran");
        Calendar c = Calendar.getInstance(tz);
        c.set(2026, Calendar.DECEMBER, 14, 19, 0, 0); c.set(Calendar.MILLISECOND, 0);   // a Monday, 19:00
        long now = c.getTimeInMillis();
        Calendar n = Calendar.getInstance(tz);
        n.setTimeInMillis(RadioAlarm.next(now, 7, 30, 0, tz));
        assertEquals(15, n.get(Calendar.DAY_OF_MONTH)); assertEquals(7, n.get(Calendar.HOUR_OF_DAY)); assertEquals(30, n.get(Calendar.MINUTE));
        n.setTimeInMillis(RadioAlarm.next(now, 20, 0, 0, tz));
        assertEquals(14, n.get(Calendar.DAY_OF_MONTH));
        int sat = 1 << (Calendar.SATURDAY - 1);
        n.setTimeInMillis(RadioAlarm.next(now, 7, 0, sat, tz));
        assertEquals(Calendar.SATURDAY, n.get(Calendar.DAY_OF_WEEK));
        assertEquals(19, n.get(Calendar.DAY_OF_MONTH));
    }

    @Test public void recordingNames() {
        assertEquals("mp3", RadioRecorder.ext("audio/mpeg", "http://s/live"));
        assertEquals("aac", RadioRecorder.ext("audio/aacp", "http://s/live"));
        assertEquals("ogg", RadioRecorder.ext("application/ogg", "http://s/x"));
        assertNull(RadioRecorder.ext("application/vnd.apple.mpegurl", "http://s/a.m3u8"));
        assertEquals("Radio Javan Live", RadioRecorder.safe("Radio Javan / Live"));
        assertEquals("Radio", RadioRecorder.safe(null));
    }

    @Test public void headphoneCurves() {
        assertTrue(HeadphoneEq.MODELS.size() >= 25);
        for (java.util.Map.Entry<String, float[]> e : HeadphoneEq.MODELS.entrySet()) {
            assertEquals(e.getKey(), Eq10.N, e.getValue().length);
            for (float v : e.getValue()) assertTrue(e.getKey(), v >= -12 && v <= 12);
        }
        assertTrue(HeadphoneEq.isModel("#Sony WH-1000XM4"));
        assertFalse(HeadphoneEq.isModel("Flat"));
    }
}
