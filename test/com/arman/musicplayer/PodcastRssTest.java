package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.kxml2.io.KXmlParser;
import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/** v16.6: podcast RSS feed -> episodes (same parser settings as the app: no namespace processing). */
public class PodcastRssTest {

    static final String FEED = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<rss version=\"2.0\" xmlns:itunes=\"http://www.itunes.com/dtds/podcast-1.0.dtd\" xmlns:content=\"http://purl.org/rss/1.0/modules/content/\">\n"
            + "<channel><title>Show</title><itunes:image href=\"https://img/channel.jpg\"/>\n"
            + "<item><title> Episode 1 </title><pubDate>Tue, 08 Dec 2026 10:00:00 GMT</pubDate>"
            + "<itunes:duration>1:02:03</itunes:duration><description>short</description>"
            + "<content:encoded><![CDATA[<p>Long notes &amp; links</p>]]></content:encoded>"
            + "<enclosure url=\"https://cdn/ep1.mp3\" type=\"audio/mpeg\" length=\"1\"/></item>\n"
            + "<item><title>Video only</title><enclosure url=\"https://cdn/v.mp4\" type=\"video/mp4\"/></item>\n"
            + "<item><enclosure url=\"https://cdn/untitled.mp3\" type=\"audio/mpeg\"/></item>\n"
            + "<item><title>Episode 2</title><itunes:duration>300</itunes:duration><itunes:image href=\"https://img/ep2.jpg\"/>"
            + "<pubDate>not a date</pubDate><enclosure url=\"https://cdn/ep2.m4a\"/></item>\n"
            + "<item><title>Episode 3</title><enclosure url=\"https://cdn/ep3.mp3\" type=\"audio/mpeg\"/></item>\n"
            + "</channel></rss>";

    static MainActivity.Ent show(String art) {
        MainActivity.Ent e = new MainActivity.Ent();
        e.name = "My Show"; e.art = art; e.id = "https://feed";
        return e;
    }

    static List<PlayerService.Track> parse(MainActivity.Ent e, int max) throws Exception {
        XmlPullParser x = new KXmlParser();
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        x.setInput(new StringReader(FEED));
        List<PlayerService.Track> out = new ArrayList<>();
        MainActivity.parseEpisodes(x, e, max, out);
        return out;
    }

    @Test public void audioEpisodesWithTitleOnly() throws Exception {
        List<PlayerService.Track> l = parse(show(null), 200);
        assertEquals(3, l.size());
        assertEquals("Episode 1", l.get(0).title);
        assertEquals("Episode 2", l.get(1).title);   // no type attribute counts as audio
        assertEquals("Episode 3", l.get(2).title);
    }

    @Test public void episodeDetails() throws Exception {
        PlayerService.Track t = parse(show(null), 200).get(0);
        assertEquals("https://cdn/ep1.mp3", t.uri);
        assertEquals("https://cdn/ep1.mp3", t.downloadUrl);
        assertEquals(3_723_000, t.duration);
        assertEquals("8 Dec 2026 • 62:03", t.subtitle);
        assertEquals(ZonedDateTime.parse("2026-12-08T10:00:00Z").toInstant().toEpochMilli(), t.dateAdded);
        assertEquals("<p>Long notes &amp; links</p>", t.desc);   // full show notes win over the short description
        assertEquals("My Show", t.artist);
        assertEquals("Podcast", t.source);
    }

    @Test public void coverArtOrder() throws Exception {
        List<PlayerService.Track> l = parse(show(null), 200);
        assertEquals("https://img/channel.jpg", l.get(0).art);   // channel image when the show has none
        assertEquals("https://img/ep2.jpg", l.get(1).art);       // the episode's own image first
        assertEquals("https://img/show.jpg", parse(show("https://img/show.jpg"), 200).get(0).art);
    }

    @Test public void badDateAndMissingDuration() throws Exception {
        List<PlayerService.Track> l = parse(show(null), 200);
        assertEquals("5:00", l.get(1).subtitle);
        assertEquals(0, l.get(1).dateAdded);
        assertEquals("My Show", l.get(2).subtitle);   // no date, no duration
        assertNull(l.get(2).desc);
    }

    @Test public void stopsAtMax() throws Exception {
        assertEquals(2, parse(show(null), 2).size());
    }
}
